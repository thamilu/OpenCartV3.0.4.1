
package testBase;

import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.net.URI;
import java.text.SimpleDateFormat;
import java.time.Duration;
import java.util.Date;
import java.util.Properties;

import org.apache.commons.io.FileUtils;
import org.openqa.selenium.OutputType;
import org.openqa.selenium.Platform;
import org.openqa.selenium.TakesScreenshot;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.chrome.ChromeDriver;
import org.openqa.selenium.edge.EdgeDriver;
import org.openqa.selenium.firefox.FirefoxDriver;
import org.openqa.selenium.remote.DesiredCapabilities;
import org.openqa.selenium.remote.RemoteWebDriver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Parameters;

// Optional: add dependency io.github.bonigarcia:webdrivermanager and uncomment the setup line.
// import io.github.bonigarcia.wdm.WebDriverManager;

public class A123BaseClass {
	public static WebDriver driver;
	protected Properties p;
	protected final Logger logger = LoggerFactory.getLogger(getClass());

	@BeforeClass(groups = { "Master", "sanity", "regression" })
	@Parameters({ "OS", "browser" })
	public void setup(String OS, String browser) throws IOException {
		FileReader file = new FileReader("./src//test//resources//config.properties");
		p = new Properties();
		p.load(file);
		logger.info("===== Test setup starting =====");
		if (p.getProperty("execution_env").equalsIgnoreCase("remote")) {
			// Setup for remote execution can be added here
			logger.info("Remote execution setup is not implemented yet.");
			DesiredCapabilities capabilities = new DesiredCapabilities();
			if (OS.equalsIgnoreCase("windows")) {
				capabilities.setPlatform(Platform.WIN11);
			} else if (OS.equalsIgnoreCase("mac")) {
				capabilities.setPlatform(Platform.MAC);
			} else if (OS.equalsIgnoreCase("linux")) {
				capabilities.setPlatform(Platform.LINUX);
			} else {
				logger.error("Unsupported OS: {}", OS);
				throw new IllegalArgumentException("Unsupported OS: " + OS);

			}
			// Set browser in capabilities
			switch (browser.toLowerCase()) {
			case "chrome":
				capabilities.setBrowserName("chrome");
				break;
			case "firefox":
				capabilities.setBrowserName("firefox");
				break;
			case "edge":
				capabilities.setBrowserName("MicrosoftEdge");
				break;
			default:
				logger.error("Browser {} not supported for remote execution, falling back to Chrome", browser);
				capabilities.setBrowserName("chrome");
				break;
			}
			driver = new RemoteWebDriver(URI.create(p.getProperty("remote_url")).toURL(), capabilities);

		}

		if (p.getProperty("execution_env").equalsIgnoreCase("local")) {
			logger.info("Local execution on {} with {}", OS, browser);
			switch (browser.toLowerCase()) {
			case "chrome":
				driver = new ChromeDriver();
				break;
			case "firefox":
				driver = new FirefoxDriver();
				break;
			case "edge":
				driver = new EdgeDriver();
				break;
			default:
				logger.error("Browser {} not supported, falling back to Chrome", browser);
				driver = new ChromeDriver();
				break;
			}
		} else {
			logger.error("Unsupported execution environment: {}", p.getProperty("execution_env"));
			throw new IllegalArgumentException("Unsupported execution environment: " + p.getProperty("execution_env"));
		}

		driver.manage().deleteAllCookies();
		driver.manage().timeouts().implicitlyWait(Duration.ofSeconds(5));
		driver.get(p.getProperty("baseURL")); // Ensure baseURL is defined in config.properties
		driver.manage().window().maximize();
		logger.info("Browser launched at {}", driver.getCurrentUrl());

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
		// Generate timestamp to avoid overwriting
		String timeStamp = new SimpleDateFormat("yyyyMMdd_HHmmss").format(new Date());

		// Take screenshot using WebDriver
		File sourceFile = ((TakesScreenshot) driver).getScreenshotAs(OutputType.FILE); // using webdriver instance from
																						// BaseClass so it should be
																						// static

		// Construct target path
		String screenshotsDir = System.getProperty("user.dir") + File.separator + "screenshots";
		File targetDir = new File(screenshotsDir);
		if (!targetDir.exists() && !targetDir.mkdirs()) {
			throw new IOException("Failed to create screenshot directory: " + screenshotsDir);
		}

		String targetFilePath = screenshotsDir + File.separator + testName + "_" + timeStamp + ".png";
		File targetFile = new File(targetFilePath);

		// Copy file reliably (instead of renameTo)
		FileUtils.copyFile(sourceFile, targetFile);

		return targetFile.getAbsolutePath();
	}
}
