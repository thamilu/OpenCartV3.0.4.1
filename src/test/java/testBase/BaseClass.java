package testBase;

import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.text.SimpleDateFormat;
import java.time.Duration;
import java.util.Date;
import java.util.Locale;
import java.util.Properties;

import org.apache.commons.io.FileUtils;
import org.openqa.selenium.Dimension;
import org.openqa.selenium.OutputType;
import org.openqa.selenium.TakesScreenshot;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.chrome.ChromeDriver;
import org.openqa.selenium.chrome.ChromeOptions;
import org.openqa.selenium.edge.EdgeDriver;
import org.openqa.selenium.edge.EdgeOptions;
import org.openqa.selenium.firefox.FirefoxDriver;
import org.openqa.selenium.firefox.FirefoxOptions;
import org.openqa.selenium.remote.RemoteWebDriver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Parameters;

/**
 * BaseClass with improved error handling and retry logic for remote connections
 * Uses java.net.http.HttpClient instead of HttpURLConnection.
 */
public class BaseClass {
	public static WebDriver driver;
	public Properties p;
	protected final Logger logger = LoggerFactory.getLogger(getClass());

	// Configuration constants
	private static final int MAX_RETRY_ATTEMPTS = 3;
	private static final int RETRY_DELAY_SECONDS = 5;
	private static final int CONNECTION_TIMEOUT_SECONDS = 60; // increased
	private static final Duration IMPLICIT_WAIT = Duration.ofSeconds(0); // prefer explicit waits for remote

	// Reusable HttpClient configured with a connect timeout
	private final HttpClient httpClient = HttpClient.newBuilder()
			.connectTimeout(Duration.ofSeconds(5))
			.build();

	@BeforeClass(groups = { "Master", "sanity", "regression" })
	@Parameters({ "OS", "browser" })
	public void setup(String OS, String browser) throws IOException {
		// Load config file
		String cfgPath = ".//src//test//resources//config.properties";
		FileReader file = new FileReader(cfgPath);
		p = new Properties();
		p.load(file);

		logger.info("BASECLASS loaded. execution_env='{}' remote_url='{}' browserParam='{}'",
				p.getProperty("execution_env"), p.getProperty("remote_url"), browser);

		// Normalize execution mode
		String execRaw = p.getProperty("execution_env", "local");
		String exec = execRaw == null ? "local" : execRaw.trim().toLowerCase(Locale.ROOT);
		String remoteUrl = p.getProperty("remote_url");
		String headless = p.getProperty("headless", "false").trim();

		// Initialize driver based on execution mode
		if ("remote".equals(exec)) {
			if (remoteUrl == null || remoteUrl.isBlank()) {
				logger.error("remote_url is missing in config.properties. Falling back to local execution.");
				createLocalDriver(OS, browser, headless);
			} else {
				logger.info("Remote execution on {} with {} via {}", OS, browser, remoteUrl);
				createRemoteDriverWithRetry(OS, browser, remoteUrl, headless);
			}
		} else {
			logger.info("Local execution on {} with {}", OS, browser);
			createLocalDriver(OS, browser, headless);
		}

		// Defensive check
		if (driver == null) {
			throw new IllegalStateException("WebDriver not initialized. Check config.properties and logs.");
		}

		// Common setup
		try {
			driver.manage().deleteAllCookies();
			driver.manage().timeouts().implicitlyWait(IMPLICIT_WAIT);
			driver.manage().timeouts().pageLoadTimeout(Duration.ofSeconds(CONNECTION_TIMEOUT_SECONDS));
			driver.manage().timeouts().scriptTimeout(Duration.ofSeconds(30));
			driver.get(p.getProperty("baseURL"));
			// ensure window size for remote nodes
			try {
				driver.manage().window().setSize(new Dimension(1920, 1080));
			} catch (Exception e) {
				// ignore if remote doesn't support setSize
			}
			driver.manage().window().maximize();
			logger.info("Browser launched at {}", driver.getCurrentUrl());
		} catch (Exception e) {
			logger.error("Error during common driver setup: {}", e.getMessage(), e);
			throw e;
		}
	}

	/**
	 * Create remote driver with retry logic and automatic fallback
	 */
	private void createRemoteDriverWithRetry(String OS, String browser, String remoteUrl, String headless) {
		for (int attempt = 1; attempt <= MAX_RETRY_ATTEMPTS; attempt++) {
			try {
				logger.info("Attempt {} to connect to remote grid", attempt);

				// Verify hub accessibility
				if (!isHubAccessible(remoteUrl)) {
					throw new RuntimeException("Selenium Hub is not accessible at: " + remoteUrl);
				}

				// Check if grid has available slots for the browser
				if (!hasAvailableSlots(remoteUrl, browser)) {
					throw new RuntimeException("No available slots for browser: " + browser);
				}

				createRemoteDriver(OS, browser, remoteUrl, headless);
				logger.info("Successfully connected to remote grid on attempt {}", attempt);
				return;

			} catch (Exception e) {
				logger.error("Failed to create RemoteWebDriver on attempt {}: {}", attempt, e.getMessage(), e);

				if (attempt == MAX_RETRY_ATTEMPTS) {
					logger.warn("All {} attempts failed. Falling back to local execution.", MAX_RETRY_ATTEMPTS);
					try {
						createLocalDriver(OS, browser, headless);
						logger.info("Successfully fell back to local execution");
						return;
					} catch (Exception localException) {
						throw new RuntimeException("Both remote and local driver creation failed", localException);
					}
				}

				try {
					logger.info("Waiting {} seconds before retry...", RETRY_DELAY_SECONDS);
					Thread.sleep(RETRY_DELAY_SECONDS * 1000);
				} catch (InterruptedException ie) {
					Thread.currentThread().interrupt();
					throw new RuntimeException("Interrupted during retry delay", ie);
				}
			}
		}
	}

	/**
	 * Check if grid has available browser slots by reading /status body for browser name
	 */
	private boolean hasAvailableSlots(String remoteUrl, String browser) {
		try {
			String statusUrl = normalizeStatusUrl(remoteUrl);
			String body = httpGetAsString(statusUrl, Duration.ofSeconds(5), Duration.ofSeconds(5));
			if (body == null || body.isBlank()) {
				logger.warn("Empty /status response");
				return false;
			}
			logger.debug("/status response length: {}", body.length());
			// Normalize browser name and check presence
			String normBrowser = (browser == null) ? "" : browser.toLowerCase(Locale.ROOT);
			// map some common names
			if (normBrowser.contains("edge")) normBrowser = "edge";
			if (normBrowser.contains("chrome")) normBrowser = "chrome";
			if (normBrowser.contains("firefox")) normBrowser = "firefox";

			// crude check: look for the browserName in the JSON (case-insensitive)
			if (body.toLowerCase(Locale.ROOT).contains("\"browsername\":\"" + normBrowser)
					|| body.toLowerCase(Locale.ROOT).contains("\"browsername\": \"" + normBrowser)
					|| body.toLowerCase(Locale.ROOT).contains(normBrowser)) {
				logger.info("Grid appears to advertise browser '{}'", normBrowser);
				return true;
			} else {
				logger.warn("Grid /status does not seem to advertise requested browser '{}'", normBrowser);
			}
		} catch (Exception e) {
			logger.warn("Could not check grid slots: {}", e.getMessage());
		}
		return false;
	}

	/**
	 * Check if Selenium Hub is accessible
	 */
	private boolean isHubAccessible(String remoteUrl) {
		try {
			String statusUrl = normalizeStatusUrl(remoteUrl);

			HttpRequest request = HttpRequest.newBuilder()
					.uri(URI.create(statusUrl))
					.timeout(Duration.ofSeconds(5))
					.GET()
					.build();

			HttpResponse<Void> response = httpClient.send(request, HttpResponse.BodyHandlers.discarding());
			int status = response.statusCode();
			logger.info("Hub status check: HTTP {}", status);
			return status == 200;
		} catch (Exception e) {
			logger.warn("Hub accessibility check failed: {}", e.getMessage());
			return false;
		}
	}

	private String normalizeStatusUrl(String remoteUrl) {
		if (remoteUrl == null) {
			return "http://localhost:4444/status";
		}
		// remove trailing /wd/hub if present
		String tmp = remoteUrl;
		if (tmp.endsWith("/wd/hub")) {
			tmp = tmp.substring(0, tmp.length() - "/wd/hub".length());
		}
		if (!tmp.endsWith("/")) tmp = tmp + "/";
		return tmp + "status";
	}

	/**
	 * Perform GET and return body as string using HttpClient.
	 * connectTimeout is set on the HttpRequest via .timeout and on the client via connectTimeout.
	 */
	private String httpGetAsString(String urlString, Duration connectTimeout, Duration readTimeout) throws IOException, InterruptedException {
		HttpRequest request = HttpRequest.newBuilder()
				.uri(URI.create(urlString))
				.timeout(connectTimeout.plus(readTimeout)) // total allowed time for the request
				.GET()
				.build();

		HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
		int rc = response.statusCode();
		if (rc != 200) {
			logger.warn("GET {} returned HTTP {}", urlString, rc);
			return null;
		}
		return response.body();
	}

	/**
	 * Create remote driver with improved browser name handling and stable options
	 */
	private void createRemoteDriver(String OS, String browser, String remoteUrl, String headless) {
		String norm = browser == null ? "" : browser.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");

		try {
			switch (norm) {
			case "chrome": {
				ChromeOptions options = new ChromeOptions();
				options.setCapability("browserName", "chrome");
				options.setCapability("acceptInsecureCerts", true);
				options.addArguments("--no-sandbox");
				options.addArguments("--disable-dev-shm-usage");
				options.addArguments("--disable-gpu");
				options.addArguments("--disable-extensions");
				options.addArguments("--disable-web-security");
				options.addArguments("--remote-allow-origins=*");
				options.addArguments("--disable-features=VizDisplayCompositor");
				options.addArguments("--window-size=1920,1080");
				if ("true".equalsIgnoreCase(headless)) {
					options.addArguments("--headless=new");
				}
				driver = new RemoteWebDriver(URI.create(remoteUrl).toURL(), options);
				break;
			}
			case "firefox": {
				FirefoxOptions options = new FirefoxOptions();
				options.setCapability("browserName", "firefox");
				options.setCapability("acceptInsecureCerts", true);
				options.addArguments("-headless");
				if (!"true".equalsIgnoreCase(headless)) {
					// remove headless default if not requested
					options = new FirefoxOptions();
					options.setCapability("browserName", "firefox");
				}
				driver = new RemoteWebDriver(URI.create(remoteUrl).toURL(), options);
				break;
			}
			case "edge":
			case "microsoftedge":
			case "msedge": {
				EdgeOptions options = new EdgeOptions();
				options.setCapability("browserName", "MicrosoftEdge");
				options.setCapability("acceptInsecureCerts", true);
				options.addArguments("--remote-allow-origins=*");
				options.addArguments("--window-size=1920,1080");
				if ("true".equalsIgnoreCase(headless)) {
					options.addArguments("--headless=new");
				}
				driver = new RemoteWebDriver(URI.create(remoteUrl).toURL(), options);
				break;
			}
			default: {
				logger.warn("Unknown remote browser '{}'. Falling back to chrome.", browser);
				ChromeOptions options = new ChromeOptions();
				options.setCapability("browserName", "chrome");
				options.addArguments("--no-sandbox");
				options.addArguments("--disable-dev-shm-usage");
				options.addArguments("--window-size=1920,1080");
				driver = new RemoteWebDriver(URI.create(remoteUrl).toURL(), options);
				break;
			}
			}

			// Set timeouts for remote driver
			if (driver != null) {
				try {
					driver.manage().timeouts().implicitlyWait(IMPLICIT_WAIT);
					driver.manage().timeouts().pageLoadTimeout(Duration.ofSeconds(CONNECTION_TIMEOUT_SECONDS));
					driver.manage().timeouts().scriptTimeout(Duration.ofSeconds(30));
					// ensure window size
					driver.manage().window().setSize(new Dimension(1920, 1080));
				} catch (Exception e) {
					logger.warn("Could not apply driver timeouts/window size: {}", e.getMessage());
				}
			}

		} catch (Exception e) {
			logger.error("Failed to create RemoteWebDriver: {}", e.getMessage(), e);
			throw new RuntimeException("RemoteWebDriver creation failed", e);
		}
	}

	/**
	 * Create local driver
	 */
	private void createLocalDriver(String OS, String browser, String headless) {
		String norm = browser == null ? "" : browser.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");

		switch (norm) {
		case "chrome": {
			ChromeOptions options = new ChromeOptions();
			if ("true".equalsIgnoreCase(headless))
				options.addArguments("--headless=new");
			options.addArguments("--window-size=1920,1080");
			driver = new ChromeDriver(options);
			break;
		}
		case "firefox": {
			FirefoxOptions options = new FirefoxOptions();
			if ("true".equalsIgnoreCase(headless))
				options.addArguments("-headless");
			driver = new FirefoxDriver(options);
			break;
		}
		case "edge": {
			EdgeOptions options = new EdgeOptions();
			if ("true".equalsIgnoreCase(headless))
				options.addArguments("--headless=new");
			options.addArguments("--window-size=1920,1080");
			driver = new EdgeDriver(options);
			break;
		}
		default: {
			logger.warn("Unknown local browser '{}'. Falling back to Chrome.", browser);
			ChromeOptions options = new ChromeOptions();
			options.addArguments("--window-size=1920,1080");
			driver = new ChromeDriver(options);
			break;
		}
		}
	}

	@AfterClass(groups = { "Master", "sanity", "regression" })
	public void tearDown() {
		try {
			if (driver != null) {
				driver.quit();
				logger.info("Browser closed");
			}
		} catch (Exception e) {
			logger.error("Error closing browser", e);
		}
	}

	public String captureScreen(String testName) throws IOException {
		String timeStamp = new SimpleDateFormat("yyyyMMdd_HHmmss").format(new Date());
		File sourceFile = ((TakesScreenshot) driver).getScreenshotAs(OutputType.FILE);

		String screenshotsDir = System.getProperty("user.dir") + File.separator + "screenshots";
		File targetDir = new File(screenshotsDir);
		if (!targetDir.exists() && !targetDir.mkdirs()) {
			throw new IOException("Failed to create screenshot directory: " + screenshotsDir);
		}

		String targetFilePath = screenshotsDir + File.separator + testName + "_" + timeStamp + ".png";
		File targetFile = new File(targetFilePath);
		FileUtils.copyFile(sourceFile, targetFile);
		return targetFile.getAbsolutePath();
	}
}
