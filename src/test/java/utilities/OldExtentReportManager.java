package utilities;

import java.awt.Desktop;
import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.testng.ITestContext;
import org.testng.ITestListener;
import org.testng.ITestResult;

import com.aventstack.extentreports.ExtentReports;
import com.aventstack.extentreports.ExtentTest;
import com.aventstack.extentreports.Status;
import com.aventstack.extentreports.reporter.ExtentSparkReporter;
import com.aventstack.extentreports.reporter.configuration.Theme;

import testBase.A123BaseClass;

/**
 * ExtentReportManager
 *
 * TestNG listener that manages ExtentReports (Extent v5+).
 * - Uses SLF4J for logging.
 * - Thread-safe ExtentTest handling via ThreadLocal.
 * - Creates a timestamped report under <project>/reports.
 * - Opens report in default browser on finish when supported.
 *
 * Replace logging configuration with your corporate SLF4J binding (logback/slf4j-log4j12) in the build.
 */
public class OldExtentReportManager implements ITestListener {

    // SLF4J logger. Configure SLF4J binding in your project (logback or log4j).
    private static final Logger LOG = LoggerFactory.getLogger(OldExtentReportManager.class);

    // Extent components
    private ExtentSparkReporter sparkReporter;
    private ExtentReports extent;

    // Name of generated report file (populated in onStart)
    private String reportFileName;

    // ThreadLocal holder to avoid test collisions when running tests in parallel
    private final ThreadLocal<ExtentTest> currentTest = new ThreadLocal<>();

    /**
     * Called before any tests are run in this context.
     * Initializes the Extent reporter with configuration and system info.
     */
    @Override
    public void onStart(ITestContext testContext) {
        // Create timestamped report file name
        String timeStamp = new SimpleDateFormat("yyyy.MM.dd.HH.mm.ss").format(new Date());
        reportFileName = "Test-Report-" + timeStamp + ".html";

        // Ensure report directory exists: <project-root>/reports
        Path reportDir = Paths.get(System.getProperty("user.dir"), "reports");
        try {
            reportDir.toFile().mkdirs();
        } catch (SecurityException se) {
            LOG.warn("Could not create report directory: {}", reportDir, se);
        }

        // Initialize ExtentSparkReporter with the report path
        Path reportPath = reportDir.resolve(reportFileName);
        sparkReporter = new ExtentSparkReporter(reportPath.toString());
        sparkReporter.config().setDocumentTitle("Opencart Automation Report");
        sparkReporter.config().setReportName("Opencart Functional Testing");
        sparkReporter.config().setTheme(Theme.DARK);

        // Initialize ExtentReports and attach the Spark reporter
        extent = new ExtentReports();
        extent.attachReporter(sparkReporter);

        // Add static system information useful for debugging and traceability
        extent.setSystemInfo("Application", "opencart");
        extent.setSystemInfo("Module", "Admin");
        extent.setSystemInfo("Sub Module", "Customers");
        extent.setSystemInfo("User Name", System.getProperty("user.name"));
        extent.setSystemInfo("Environment", "QA");

        // Add optional TestNG parameters (if defined in testng.xml)
        try {
            String os = testContext.getCurrentXmlTest().getParameter("os");
            if (os != null) extent.setSystemInfo("Operating System", os);

            String browser = testContext.getCurrentXmlTest().getParameter("browser");
            if (browser != null) extent.setSystemInfo("Browser", browser);

            List<String> includedGroups = testContext.getCurrentXmlTest().getIncludedGroups();
            if (includedGroups != null && !includedGroups.isEmpty()) {
                extent.setSystemInfo("Groups", includedGroups.toString());
            }
        } catch (Exception e) {
            // Defensive: some contexts may not expose these details
            LOG.debug("Optional TestNG parameters not available or failed to read.", e);
        }

        LOG.info("Extent report initialized: {}", reportPath.toString());
    }

    /**
     * Called when an individual test starts.
     * Creates an ExtentTest instance and stores it in ThreadLocal.
     */
    @Override
    public void onTestStart(ITestResult result) {
        String testName = result.getMethod().getMethodName();
        // Use a clear test name that includes class and method
        ExtentTest test = extent.createTest(result.getTestClass().getName() + " :: " + testName);
        try {
            test.assignCategory(result.getMethod().getGroups());
        } catch (Exception ignored) {
            // Some frameworks may return null groups. Not fatal.
        }
        currentTest.set(test);
    }

    /**
     * Called when a test succeeds.
     */
    @Override
    public void onTestSuccess(ITestResult result) {
        // Ensure a test entry exists for this thread
        if (currentTest.get() == null) onTestStart(result);
        currentTest.get().log(Status.PASS, result.getName() + " executed successfully");
    }

    /**
     * Called when a test fails.
     * Attaches the throwable message and a screenshot if available.
     */
    @Override
    public void onTestFailure(ITestResult result) {
        if (currentTest.get() == null) onTestStart(result);

        ExtentTest t = currentTest.get();
        t.log(Status.FAIL, result.getName() + " failed");

        if (result.getThrowable() != null) {
            t.log(Status.INFO, result.getThrowable().getMessage());
        }

        // Attempt to capture and attach screenshot using BaseClass.captureScreen
        try {
            String imgPath = new A123BaseClass().captureScreen(result.getName());
            if (imgPath != null && !imgPath.isEmpty()) {
                t.addScreenCaptureFromPath(imgPath);
            }
        } catch (IOException ioe) {
            LOG.warn("Unable to attach screenshot to report for test {}", result.getName(), ioe);
        } catch (RuntimeException re) {
            // Defensive catch if BaseClass has unexpected behavior
            LOG.warn("Unexpected error while capturing screenshot for {}", result.getName(), re);
        }
    }

    /**
     * Called when a test is skipped.
     */
    @Override
    public void onTestSkipped(ITestResult result) {
        if (currentTest.get() == null) onTestStart(result);
        ExtentTest t = currentTest.get();
        t.log(Status.SKIP, result.getName() + " skipped");
        if (result.getThrowable() != null) {
            t.log(Status.INFO, result.getThrowable().getMessage());
        }
    }

    /**
     * Called after all tests in the context have finished.
     * Flushes the report and attempts to open it in the default browser.
     */
    @Override
    public void onFinish(ITestContext testContext) {
        try {
            extent.flush();
        } catch (Exception e) {
            LOG.warn("Failed to flush extent report", e);
        }

        Path reportPath = Paths.get(System.getProperty("user.dir"), "reports", reportFileName);
        File reportFile = reportPath.toFile();

        // Open report automatically if desktop supported
        if (reportFile.exists() && Desktop.isDesktopSupported()) {
            try {
                Desktop.getDesktop().browse(reportFile.toURI());
            } catch (IOException e) {
                LOG.warn("Unable to open extent report in default browser", e);
            }
        } else {
            LOG.info("Extent report generated at: {}", reportPath.toString());
        }

        // Note: Email functionality intentionally excluded to keep concerns separated.
        // Implement email sending in a dedicated utility if required. Ensure credentials
        // are stored securely and not hard-coded.
    }

    // Unused interface method. Present to satisfy ITestListener contract.
    @Override
    public void onTestFailedButWithinSuccessPercentage(ITestResult result) {
        // No operation required for this project
    }
}
