package testBase;

import java.time.Duration;
import java.io.FileReader;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.Properties;
import java.util.concurrent.ThreadLocalRandom;
import java.util.HashMap;
import java.util.Map;

import org.openqa.selenium.WebDriver;
import org.openqa.selenium.chrome.ChromeDriver;
import org.openqa.selenium.chrome.ChromeOptions;
import org.openqa.selenium.edge.EdgeDriver;
import org.openqa.selenium.firefox.FirefoxDriver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Parameters;

import java.awt.Robot;
import java.awt.event.KeyEvent;

/**
 * Hardened BaseClass.
 * - Use headless=true in config.properties to avoid any native Chrome UI.
 * - Otherwise it uses a fresh user-data-dir and aggressive Robot fallback.
 */
public class aaaBaseClass {
    protected WebDriver driver;
    protected Properties p;
    protected final Logger logger = LoggerFactory.getLogger(getClass());

    @BeforeClass
    @Parameters({ "OS", "browser" })
    public void setup(String OS, String browser) throws IOException {
        try (FileReader file = new FileReader("./src/test/resources/config.properties")) {
            p = new Properties();
            p.load(file);
        }

        boolean headless = Boolean.parseBoolean(p.getProperty("headless", "false"));
        logger.info("===== Test setup starting ===== Browser: {} headless: {}", browser, headless);

        switch (browser.toLowerCase()) {
            case "chrome": {
                ChromeOptions options = new ChromeOptions();

                // fresh temporary profile so no signed-in policies or saved prefs
                Path tmpProfile = Files.createTempDirectory("selenium-chrome-profile-");
                options.addArguments("--user-data-dir=" + tmpProfile.toAbsolutePath());

                // disable password manager + related prefs
                Map<String, Object> prefs = new HashMap<>();
                prefs.put("credentials_enable_service", false);
                prefs.put("profile.password_manager_enabled", false);
                prefs.put("password_manager_enabled", false);
                prefs.put("offer_to_save_passwords", false);
                prefs.put("profile.password_manager_google_service_enabled", false);
                prefs.put("sync_disabled", true);
                options.setExperimentalOption("prefs", prefs);

                // hide automation flags
                options.setExperimentalOption("useAutomationExtension", false);
                options.setExperimentalOption("excludeSwitches",
                        java.util.Arrays.asList("enable-automation", "load-extension"));

                // runtime flags aimed at preventing password UI
                options.addArguments(
                        "--no-default-browser-check",
                        "--disable-save-password-bubble",
                        "--disable-password-manager-reauthentication",
                        "--disable-features=PasswordManagerOnboarding,AutofillServerCommunication,TranslateUI,PasswordLeakDetection,PasswordCheck",
                        "--disable-blink-features=AutomationControlled",
                        "--disable-extensions",
                        "--disable-sync"
                );

                if (headless) {
                    // use new headless mode
                    options.addArguments("--headless=new");
                    // keep window-size to mimic normal layout if needed
                    options.addArguments("--window-size=1366,768");
                } else {
                    options.addArguments("--start-maximized");
                }

                driver = new ChromeDriver(options);
                break;
            }

            case "firefox":
                driver = new FirefoxDriver();
                break;

            case "edge":
                driver = new EdgeDriver();
                break;

            default:
                logger.error("Browser {} not supported, falling back to Chrome", browser);
                ChromeOptions fallback = new ChromeOptions();
                fallback.addArguments(headless ? "--headless=new" : "--start-maximized");
                driver = new ChromeDriver(fallback);
                break;
        }

        driver.manage().deleteAllCookies();
        driver.manage().timeouts().implicitlyWait(Duration.ofSeconds(5));
        driver.get(p.getProperty("baseURL"));
        if (!headless) driver.manage().window().maximize();

        // if headless requested then native UI won't appear; otherwise attempt robust dismissal
        if (!headless) aggressiveDismissNativeDialog();

        logger.info("Browser launched at {}", driver.getCurrentUrl());
    }

    @AfterClass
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

    /**
     * Aggressive fallback: repeatedly send ESC then ENTER to close native dialogs.
     * Runs short loop with delays. Fragile but often effective on local agents.
     */
    protected void aggressiveDismissNativeDialog() {
        try {
            Robot r = new Robot();
            // try up to 6 times spaced out
            for (int i = 0; i < 6; i++) {
                Thread.sleep(400); // allow UI to appear
                r.keyPress(KeyEvent.VK_ESCAPE);
                r.keyRelease(KeyEvent.VK_ESCAPE);
                Thread.sleep(200);
                r.keyPress(KeyEvent.VK_ENTER);
                r.keyRelease(KeyEvent.VK_ENTER);
            }
            logger.debug("Aggressive native dialog dismissal attempted (ESC+ENTER loop).");
        } catch (Throwable t) {
            logger.debug("Aggressive native dialog dismissal failed or skipped", t);
        }
    }

    /*
     * ------------------------ Random utilities ------------------------
     */
    public static final class RandomUtils {
        private RandomUtils() {
        }

        private static final String ALPHA = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz";
        private static final String NUMERIC = "0123456789";
        private static final char[] ALPHA_CHARS = ALPHA.toCharArray();
        private static final char[] NUMERIC_CHARS = NUMERIC.toCharArray();

        private static final SecureRandom SECURE_RANDOM = new SecureRandom();
        private static final boolean USE_SECURE_RANDOM = true;

        public static String randomString() {
            return randomAlpha(5);
        }

        public static String randomNumber() {
            return randomNumeric(10);
        }

        public static String randomAlphaNumeric() {
            return randomAlpha(3) + "@" + randomNumeric(3);
        }

        public static String randomAlpha(int length) {
            return generate(ALPHA_CHARS, length);
        }

        public static String randomNumeric(int length) {
            return generate(NUMERIC_CHARS, length);
        }

        public static String randomAlphaNumeric(int letters, int digits, boolean useSeparator) {
            String sep = useSeparator ? "@" : "";
            return generate(ALPHA_CHARS, letters) + sep + generate(NUMERIC_CHARS, digits);
        }

        private static String generate(char[] pool, int length) {
            if (length <= 0)
                return "";
            StringBuilder sb = new StringBuilder(length);
            if (USE_SECURE_RANDOM) {
                int bound = pool.length;
                for (int i = 0; i < length; i++) {
                    sb.append(pool[SECURE_RANDOM.nextInt(bound)]);
                }
            } else {
                int bound = pool.length;
                ThreadLocalRandom rnd = ThreadLocalRandom.current();
                for (int i = 0; i < length; i++) {
                    sb.append(pool[rnd.nextInt(bound)]);
                }
            }
            return sb.toString();
        }
    }
}
