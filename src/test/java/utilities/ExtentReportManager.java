package utilities;

import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.GraphicsEnvironment;
import java.awt.Toolkit;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.management.ManagementFactory;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import com.fasterxml.jackson.databind.ObjectMapper;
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

import testBase.BaseClass;

/**
 * ExtentReportManager
 *
 * - Generates Extent HTML report
 * - Collects system, JVM, drive, browser, and environment info
 * - Attaches screenshots on failures
 *
 * NOTE: Code that detects remote/docker execution is preserved below
 *       but intentionally commented out. To re-enable container/grid
 *       detection, uncomment the relevant calls in gatherAndGroupSystemInfo()
 *       and the method bodies marked with "REMOTE/DOCKER DETECTION".
 */
public class ExtentReportManager implements ITestListener {

    private static final Logger LOG = LoggerFactory.getLogger(ExtentReportManager.class);

    private static final String REPORT_DATE_FORMAT = "yyyy.MM.dd.HH.mm.ss";
    private static final String REPORT_FILE_PREFIX = "Test-Report-";
    private static final String REPORT_DIR = "reports";
    private static final long MB = 1024L * 1024L;
    private static final long GB = MB * 1024L;
    private static final String NOT_AVAILABLE = "N/A";
    private static final int COMMAND_TIMEOUT_SECONDS = 30;

    private ExtentSparkReporter sparkReporter;
    private ExtentReports extent;
    private String reportFileName;
    private final ThreadLocal<ExtentTest> currentTest = new ThreadLocal<>();

    // Thread pool used for lightweight async operations
    private final ExecutorService executorService = Executors.newFixedThreadPool(2);

    // Grouped maps for structured system info in report
    private final Map<String, String> osGroup = new LinkedHashMap<>();
    private final Map<String, String> hardwareGroup = new LinkedHashMap<>();
    private final Map<String, String> jvmGroup = new LinkedHashMap<>();
    private final Map<String, String> drivesGroup = new LinkedHashMap<>();
    private final Map<String, String> windowsGroup = new LinkedHashMap<>();
    private final Map<String, String> containerGroup = new LinkedHashMap<>();
    private final Map<String, String> remoteGroup = new LinkedHashMap<>();
    private final Map<String, String> browserGroup = new LinkedHashMap<>();
    private final Map<String, String> environmentGroup = new LinkedHashMap<>();
    private final Map<String, String> miscGroup = new LinkedHashMap<>();

    private final Object extentWriteLock = new Object();

    // -------------------- TestNG lifecycle --------------------

    @Override
    public void onStart(ITestContext testContext) {
        try {
            initializeReport();
            configureReporter();
            setStaticSystemInfo(testContext);

            // Async gather and write (non-blocking)
            executorService.submit(() -> {
                try {
                    gatherAndGroupSystemInfo();
                    writeAllGroups();
                } catch (Exception e) {
                    LOG.warn("Async system info gather failed", e);
                }
            });
        } catch (Exception e) {
            LOG.error("Failed to initialize ExtentReportManager", e);
            throw new RuntimeException("ExtentReportManager initialization failed", e);
        }
    }

    @Override
    public void onFinish(ITestContext testContext) {
        try {
            executorService.shutdown();
            if (!executorService.awaitTermination(10, TimeUnit.SECONDS)) {
                executorService.shutdownNow();
            }
        } catch (InterruptedException e) {
            executorService.shutdownNow();
            Thread.currentThread().interrupt();
        }

        try {
            synchronized (extentWriteLock) {
                extent.flush();
            }
            openReportInBrowser();
        } catch (Exception e) {
            LOG.warn("Failed to finalize report", e);
        }
    }

    @Override
    public void onTestStart(ITestResult result) {
        String testName = result.getMethod().getMethodName();
        String className = result.getTestClass().getName();
        ExtentTest test = extent.createTest(className + " :: " + testName);
        try {
            test.assignCategory(result.getMethod().getGroups());
        } catch (Exception e) {
            LOG.debug("Failed to assign test categories", e);
        }
        currentTest.set(test);
    }

    @Override
    public void onTestSuccess(ITestResult result) {
        ExtentTest test = getOrCreateTest(result);
        test.log(Status.PASS, result.getName() + " executed successfully");
    }

    @Override
    public void onTestFailure(ITestResult result) {
        ExtentTest test = getOrCreateTest(result);
        test.log(Status.FAIL, result.getName() + " failed");
        if (result.getThrowable() != null) test.log(Status.INFO, result.getThrowable().getMessage());
        attachScreenshotIfAvailable(result, test);
    }

    @Override
    public void onTestSkipped(ITestResult result) {
        ExtentTest test = getOrCreateTest(result);
        test.log(Status.SKIP, result.getName() + " skipped");
        if (result.getThrowable() != null) test.log(Status.INFO, result.getThrowable().getMessage());
    }

    @Override
    public void onTestFailedButWithinSuccessPercentage(ITestResult result) {
        // no-op
    }

    // -------------------- Report initialization --------------------

    private void initializeReport() {
        String timeStamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern(REPORT_DATE_FORMAT));
        reportFileName = REPORT_FILE_PREFIX + timeStamp + ".html";

        Path reportDir = Paths.get(System.getProperty("user.dir"), REPORT_DIR);
        try {
            Files.createDirectories(reportDir);
        } catch (IOException e) {
            LOG.warn("Could not create report directory: {}", reportDir, e);
        }

        Path reportPath = reportDir.resolve(reportFileName);
        sparkReporter = new ExtentSparkReporter(reportPath.toString());

        LOG.info("Extent report will be generated at: {}", reportPath);
    }

    private void configureReporter() {
        sparkReporter.config().setDocumentTitle("Opencart Automation Report");
        sparkReporter.config().setReportName("Opencart Functional Testing");
        sparkReporter.config().setTheme(Theme.DARK);

        extent = new ExtentReports();
        extent.attachReporter(sparkReporter);
    }

    private void setStaticSystemInfo(ITestContext testContext) {
        putSafely(miscGroup, "Application", "opencart");
        putSafely(miscGroup, "Module", "Admin");
        putSafely(miscGroup, "Sub Module", "Customers");
        putSafely(miscGroup, "User Name", System.getProperty("user.name"));
        putSafely(miscGroup, "Environment", "QA");

        // Extract optional TestNG params
        extractTestNGParameters(testContext);
    }

    private void extractTestNGParameters(ITestContext testContext) {
        try {
            if (testContext != null && testContext.getCurrentXmlTest() != null) {
                String osParam = testContext.getCurrentXmlTest().getParameter("os");
                if (osParam != null) putSafely(miscGroup, "Operating System (param)", osParam);

                String browser = testContext.getCurrentXmlTest().getParameter("browser");
                if (browser != null) putSafely(miscGroup, "Browser", browser);

                List<String> includedGroups = testContext.getCurrentXmlTest().getIncludedGroups();
                if (includedGroups != null && !includedGroups.isEmpty())
                    putSafely(miscGroup, "Groups", includedGroups.toString());
            }
        } catch (Exception e) {
            LOG.debug("Optional TestNG parameters not available", e);
        }
    }

    // -------------------- Helpers --------------------

    private ExtentTest getOrCreateTest(ITestResult result) {
        ExtentTest test = currentTest.get();
        if (test == null) {
            onTestStart(result);
            test = currentTest.get();
        }
        return test;
    }

    private void attachScreenshotIfAvailable(ITestResult result, ExtentTest test) {
        try {
            Object testInstance = result.getInstance();
            BaseClass base = null;
            if (testInstance instanceof BaseClass) base = (BaseClass) testInstance;
            else {
                ITestContext ctx = result.getTestContext();
                Object attr = ctx != null ? ctx.getAttribute("baseClass") : null;
                if (attr instanceof BaseClass) base = (BaseClass) attr;
            }
            if (base != null) {
                String imgPath = base.captureScreen(result.getName());
                if (imgPath != null && !imgPath.trim().isEmpty()) test.addScreenCaptureFromPath(imgPath);
            } else {
                LOG.debug("Skipping screenshot attach; BaseClass instance unavailable.");
            }
        } catch (IOException e) {
            LOG.warn("Unable to attach screenshot for test: {}", result.getName(), e);
        } catch (Exception e) {
            LOG.warn("Unexpected error while capturing screenshot for test: {}", result.getName(), e);
        }
    }

    private void openReportInBrowser() {
        Path reportPath = Paths.get(System.getProperty("user.dir"), REPORT_DIR, reportFileName);
        File reportFile = reportPath.toFile();

        if (reportFile.exists()) {
            if (!GraphicsEnvironment.isHeadless() && Desktop.isDesktopSupported()) {
                try {
                    Desktop.getDesktop().browse(reportFile.toURI());
                } catch (IOException e) {
                    LOG.warn("Unable to open extent report in browser", e);
                    LOG.info("Report available at: {}", reportPath);
                }
            } else {
                LOG.info("Extent report generated at: {}", reportPath);
            }
        } else {
            LOG.warn("Extent report file not found at: {}", reportPath);
        }
    }

    // -------------------- Group management --------------------

    private void putSafely(Map<String, String> group, String key, String value) {
        if (key == null || key.trim().isEmpty()) return;
        group.putIfAbsent(key, value == null ? NOT_AVAILABLE : value);
    }

    private void writeGroup(Map<String, String> group) {
        synchronized (extentWriteLock) {
            group.forEach((key, value) -> {
                try {
                    extent.setSystemInfo(key, value == null ? NOT_AVAILABLE : value);
                } catch (Exception e) {
                    LOG.debug("Failed to write system info for key '{}': {}", key, e.getMessage());
                }
            });
        }
    }

    private void writeAllGroups() {
        writeGroup(osGroup);
        writeGroup(containerGroup);
        writeGroup(remoteGroup);
        writeGroup(hardwareGroup);
        writeGroup(jvmGroup);
        writeGroup(drivesGroup);
        writeGroup(windowsGroup);
        writeGroup(browserGroup);
        writeGroup(environmentGroup);
        writeGroup(miscGroup);
    }

    // -------------------- System info collection --------------------

    private void gatherAndGroupSystemInfo() {
        try {
            // Core info always collected
            collectOSInfo();

            // REMOTE/DOCKER DETECTION:
            // The next two calls detect if the JVM or remote nodes run in containers.
            // They are intentionally commented out. Uncomment to enable detection.
            //
            // collectContainerInfo();         // <-- detect local JVM containerization
            // collectRemoteEnvironmentInfo(); // <-- inspect Selenium Grid / CI / cloud

            collectHardwareInfo();
            collectJVMInfo();
            collectDriveInfo();
            collectBrowserInfo();
            collectEnvironmentInfo();

            String osName = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
            if (osName.contains("windows")) {
                collectWindowsInfo();
            }

            // Optional diagnostics controlled by system property.
            // dumpContainerDiagnostics(); // commented by default

        } catch (Exception e) {
            LOG.warn("Failed to gather complete system info", e);
        }
    }

    // -------------------- OS / Hardware / JVM / Drive collection --------------------

    private void collectOSInfo() {
        String osName = System.getProperty("os.name", "unknown");
        String osVersionRaw = System.getProperty("os.version", "unknown");
        String osArch = System.getProperty("os.arch", "unknown");

        String[] versionParts = parseOSVersion(osVersionRaw);
        String osVersion = versionParts[0];
        String osSubVersion = versionParts[1];

        putSafely(osGroup, "OS Name", osName);
        putSafely(osGroup, "OS Version", osVersion);
        putSafely(osGroup, "OS SubVersion", osSubVersion);
        putSafely(osGroup, "OS Architecture", osArch);
    }

    private String[] parseOSVersion(String osVersionRaw) {
        String osVersion = osVersionRaw;
        String osSubVersion = NOT_AVAILABLE;

        if (osVersionRaw.contains("-")) {
            int dashIndex = osVersionRaw.indexOf('-');
            osVersion = osVersionRaw.substring(0, dashIndex);
            osSubVersion = osVersionRaw.substring(dashIndex + 1);
        } else {
            String[] parts = osVersionRaw.split("[ _]");
            if (parts.length > 1) {
                osVersion = parts[0];
                osSubVersion = parts[1];
            }
        }

        return new String[]{osVersion, osSubVersion};
    }

    private void collectHardwareInfo() {
        // Screen resolution
        String resolution = getScreenResolution();
        putSafely(hardwareGroup, "Screen Resolution", resolution);

        // System metrics using platform MXBean
        collectSystemMetrics();
    }

    private String getScreenResolution() {
        try {
            if (!GraphicsEnvironment.isHeadless()) {
                Dimension dim = Toolkit.getDefaultToolkit().getScreenSize();
                return (int) dim.getWidth() + "x" + (int) dim.getHeight();
            } else {
                return "Headless";
            }
        } catch (Exception e) {
            LOG.debug("Failed to get screen resolution", e);
            return "Unavailable";
        }
    }

    private void collectSystemMetrics() {
        try {
            com.sun.management.OperatingSystemMXBean sunOsBean =
                    ManagementFactory.getPlatformMXBean(com.sun.management.OperatingSystemMXBean.class);

            if (sunOsBean != null) {
                long totalPhys = sunOsBean.getTotalMemorySize();
                long freePhys = sunOsBean.getFreeMemorySize();
                double sysCpu = sunOsBean.getCpuLoad();
                double procCpu = sunOsBean.getProcessCpuLoad();

                putSafely(hardwareGroup, "Physical RAM Installed (GB)",
                        Long.toString(totalPhys / GB));
                putSafely(hardwareGroup, "Physical RAM Free (GB)",
                        Long.toString(freePhys / GB));
                putSafely(hardwareGroup, "System CPU Load",
                        sysCpu >= 0 ? String.format("%.2f%%", sysCpu * 100) : NOT_AVAILABLE);
                putSafely(hardwareGroup, "Process CPU Load",
                        procCpu >= 0 ? String.format("%.2f%%", procCpu * 100) : NOT_AVAILABLE);

                long committedVirtualMemory = sunOsBean.getCommittedVirtualMemorySize();
                if (committedVirtualMemory > 0) {
                    putSafely(hardwareGroup, "Committed Virtual Memory (GB)",
                            Long.toString(committedVirtualMemory / GB));
                }

                long totalSwap = sunOsBean.getTotalSwapSpaceSize();
                long freeSwap = sunOsBean.getFreeSwapSpaceSize();
                if (totalSwap > 0) {
                    putSafely(hardwareGroup, "Total Swap Space (GB)",
                            Long.toString(totalSwap / GB));
                    putSafely(hardwareGroup, "Free Swap Space (GB)",
                            Long.toString(freeSwap / GB));
                }
            }
        } catch (Throwable e) {
            LOG.debug("Platform MXBean not available, using fallback", e);
            collectFallbackSystemMetrics();
        }
    }

    private void collectFallbackSystemMetrics() {
        try {
            java.lang.management.OperatingSystemMXBean osBean = ManagementFactory.getOperatingSystemMXBean();
            double sysLoadAvg = osBean.getSystemLoadAverage();
            putSafely(hardwareGroup, "System Load Average",
                    sysLoadAvg >= 0 ? String.format("%.2f", sysLoadAvg) : NOT_AVAILABLE);
        } catch (Exception e) {
            LOG.debug("Fallback system metrics collection failed", e);
            putSafely(hardwareGroup, "System Load Average", "Unavailable");
        }
    }

    private void collectJVMInfo() {
        Runtime runtime = Runtime.getRuntime();
        long jvmTotal = runtime.totalMemory();
        long jvmFree = runtime.freeMemory();
        long jvmUsed = jvmTotal - jvmFree;
        long jvmMax = runtime.maxMemory();

        putSafely(jvmGroup, "JVM Used Memory (MB)", Long.toString(jvmUsed / MB));
        putSafely(jvmGroup, "JVM Total Memory (MB)", Long.toString(jvmTotal / MB));
        putSafely(jvmGroup, "JVM Max Memory (MB)", Long.toString(jvmMax / MB));
        putSafely(jvmGroup, "Available Processors", Integer.toString(runtime.availableProcessors()));
    }

    private void collectDriveInfo() {
        try {
            String appPath = System.getProperty("user.dir", "");
            Path appRoot = null;
            if (!appPath.isEmpty()) {
                appRoot = Paths.get(appPath).getRoot();
            }
            String appRootLabel = appRoot != null ?
                    appRoot.toString().replace("\\", "/") : null;

            File[] roots = File.listRoots();
            if (roots != null && roots.length > 0) {
                for (File root : roots) {
                    processDriveInfo(root, appRootLabel);
                }
            } else {
                putSafely(drivesGroup, "Drives", "No roots detected");
            }
        } catch (Exception e) {
            LOG.debug("Drive enumeration failed", e);
            putSafely(drivesGroup, "Drives", "Drive enumeration failed");
        }
    }

    private void processDriveInfo(File root, String appRootLabel) {
        try {
            String rootLabel = root.getAbsolutePath().replace("\\", "/");
            long totalSpace = root.getTotalSpace();
            long freeSpace = root.getFreeSpace();

            if (appRootLabel != null && rootLabel.equalsIgnoreCase(appRootLabel)) {
                putSafely(drivesGroup, "Application Installed Drive", rootLabel);
                putSafely(drivesGroup, "Application Drive Total (GB)", Long.toString(totalSpace / GB));
                putSafely(drivesGroup, "Application Drive Free (GB)", Long.toString(freeSpace / GB));
            } else {
                putSafely(drivesGroup, "Drive " + rootLabel + " Total (GB)", Long.toString(totalSpace / GB));
                putSafely(drivesGroup, "Drive " + rootLabel + " Free (GB)", Long.toString(freeSpace / GB));
            }
        } catch (Exception e) {
            LOG.debug("Failed to process drive info for root: {}", root, e);
        }
    }

    // -------------------- Windows specific --------------------

    private void collectWindowsInfo() {
        try {
            String powershellScript = buildWindowsPowerShellScript();
            List<String> command = List.of("powershell.exe", "-NoProfile", "-Command", powershellScript);

            List<String> output = runCommandWithTimeout(command, COMMAND_TIMEOUT_SECONDS);
            if (output.isEmpty()) {
                putSafely(windowsGroup, "Windows PowerShell Info", "Unavailable");
                return;
            }

            processWindowsPowerShellOutput(output);
        } catch (Exception e) {
            LOG.debug("Windows info collection failed", e);
            putSafely(windowsGroup, "Windows Details", "Failed: " + e.getClass().getSimpleName());
        }
    }

    private String buildWindowsPowerShellScript() {
        return "$cs = Get-CimInstance Win32_ComputerSystem;" +
                "$cpu = Get-CimInstance Win32_Processor;" +
                "$os = Get-CimInstance Win32_OperatingSystem;" +
                "$cv = Get-ItemProperty 'HKLM:\\SOFTWARE\\Microsoft\\Windows NT\\CurrentVersion';" +
                "[PSCustomObject]@{" +
                " DeviceName = $cs.Name;" +
                " Manufacturer = $cs.Manufacturer;" +
                " Model = $cs.Model;" +
                " TotalPhysicalMemory = $cs.TotalPhysicalMemory;" +
                " Processor = ($cpu | Select-Object -First 1 -ExpandProperty Name);" +
                " OSCaption = $os.Caption;" +
                " OSVersion = $os.Version;" +
                " OSBuild = $os.BuildNumber;" +
                " OSArchitecture = $os.OSArchitecture;" +
                " ProductName = $cv.ProductName;" +
                " DisplayVersion = $cv.DisplayVersion;" +
                " UBR = $cv.UBR" +
                "} | ConvertTo-Json -Compress";
    }

    private void processWindowsPowerShellOutput(List<String> output) {
        String json = String.join("", output).trim();
        Map<String, String> keyValuePairs = parseJsonOutput(json);
        setWindowsSystemInfo(keyValuePairs);
    }

    private Map<String, String> parseJsonOutput(String json) {
        Map<String, String> result = new HashMap<>();
        if (json == null || json.isEmpty()) return result;
        try {
            ObjectMapper mapper = new ObjectMapper();
            @SuppressWarnings("unchecked")
            Map<String, Object> map = mapper.readValue(json, Map.class);
            for (Map.Entry<String, Object> e : map.entrySet())
                result.put(e.getKey(), e.getValue() == null ? NOT_AVAILABLE : e.getValue().toString());
            return result;
        } catch (Exception ex) {
            LOG.debug("JSON parsing failed, falling back to regex: {}", ex.getMessage());
        }

        Pattern stringPattern = Pattern.compile("\"([^\"]+)\"\\s*:\\s*\"([^\"]*)\"");
        Matcher stringMatcher = stringPattern.matcher(json);
        while (stringMatcher.find()) result.put(stringMatcher.group(1), stringMatcher.group(2));

        Pattern numberPattern = Pattern.compile("\"([^\"]+)\"\\s*:\\s*([0-9]+)");
        Matcher numberMatcher = numberPattern.matcher(json);
        while (numberMatcher.find()) result.putIfAbsent(numberMatcher.group(1), numberMatcher.group(2));

        return result;
    }

    private void setWindowsSystemInfo(Map<String, String> kv) {
        String totalPhysicalMemory = kv.getOrDefault("TotalPhysicalMemory", NOT_AVAILABLE);
        String installedRamStr = calculateInstalledRam(totalPhysicalMemory);

        String osBuild = kv.getOrDefault("OSBuild", NOT_AVAILABLE);
        String ubr = kv.getOrDefault("UBR", "");
        String experience = calculateWindowsExperience(osBuild, ubr, kv);

        putSafely(windowsGroup, "Device Name", kv.getOrDefault("DeviceName", NOT_AVAILABLE));
        putSafely(windowsGroup, "Manufacturer", kv.getOrDefault("Manufacturer", NOT_AVAILABLE));
        putSafely(windowsGroup, "Model", kv.getOrDefault("Model", NOT_AVAILABLE));
        putSafely(windowsGroup, "Processor", kv.getOrDefault("Processor", NOT_AVAILABLE));
        putSafely(hardwareGroup, "Installed RAM (detected)", installedRamStr);
        putSafely(windowsGroup, "OS Caption", kv.getOrDefault("OSCaption", NOT_AVAILABLE));
        putSafely(windowsGroup, "OS Version (win)", kv.getOrDefault("OSVersion", NOT_AVAILABLE));
        putSafely(windowsGroup, "OS Build", osBuild);
        putSafely(windowsGroup, "OS Architecture (win)", kv.getOrDefault("OSArchitecture", NOT_AVAILABLE));
        putSafely(windowsGroup, "Edition/Product Name", kv.getOrDefault("ProductName", NOT_AVAILABLE));
        putSafely(windowsGroup, "Release/Display Version", kv.getOrDefault("DisplayVersion", NOT_AVAILABLE));
        putSafely(windowsGroup, "Experience", experience);
    }

    private String calculateInstalledRam(String totalPhysicalMemory) {
        if (NOT_AVAILABLE.equals(totalPhysicalMemory)) {
            return NOT_AVAILABLE;
        }

        if (totalPhysicalMemory != null && totalPhysicalMemory.matches("\\d+")) {
            try {
                long bytes = Long.parseLong(totalPhysicalMemory);
                return (bytes / GB) + " GB";
            } catch (NumberFormatException e) {
                LOG.debug("Failed to parse physical memory: {}", totalPhysicalMemory, e);
            }
        }

        return totalPhysicalMemory;
    }

    private String calculateWindowsExperience(String osBuild, String ubr, Map<String, String> kv) {
        if (!NOT_AVAILABLE.equals(osBuild) && ubr != null && !ubr.trim().isEmpty()) {
            return "Build " + osBuild + "." + ubr;
        } else if (kv.containsKey("DisplayVersion")) {
            return kv.get("DisplayVersion");
        }
        return NOT_AVAILABLE;
    }

    // -------------------- Command execution helper --------------------

    private List<String> runCommandWithTimeout(List<String> command, int timeoutSeconds) {
        List<String> output = new ArrayList<>();
        AtomicReference<Process> processRef = new AtomicReference<>(null);

        try {
            ProcessBuilder pb = new ProcessBuilder(command);
            pb.redirectErrorStream(true);
            Process proc = pb.start();
            processRef.set(proc);

            Callable<List<String>> readerTask = () -> {
                List<String> lines = new ArrayList<>();
                Process p = processRef.get();
                if (p == null) return lines;
                try (InputStream is = p.getInputStream();
                     InputStreamReader isr = new InputStreamReader(is, StandardCharsets.UTF_8);
                     BufferedReader reader = new BufferedReader(isr)) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        if (!line.trim().isEmpty()) lines.add(line.trim());
                    }
                } catch (IOException e) {
                    LOG.debug("Stream read failed: {}", e.getMessage());
                }
                return lines;
            };

            Future<List<String>> future = executorService.submit(readerTask);
            boolean finished = processRef.get().waitFor(timeoutSeconds, TimeUnit.SECONDS);
            if (!finished) {
                LOG.warn("Command timed out after {} seconds: {}", timeoutSeconds, command);
                processRef.get().destroyForcibly();
            }

            try {
                List<String> lines = future.get(Math.max(1, timeoutSeconds), TimeUnit.SECONDS);
                if (lines != null) output.addAll(lines);
            } catch (Exception e) {
                LOG.debug("Failed to retrieve command output: {}", e.getMessage());
            }

        } catch (Exception e) {
            LOG.debug("Command execution failed: {} -> {}", command, e.getMessage());
        } finally {
            Process p = processRef.get();
            if (p != null && p.isAlive()) p.destroyForcibly();
        }

        return output;
    }

    // -------------------- Container & Remote detection (COMMENTED) --------------------
    //
    // The methods below implement detection for Docker/Kubernetes and
    // also inspection of a Selenium Grid /status endpoint. They are kept
    // for reference. The active detection calls are commented out above.
    //
    // If you need to re-enable remote/docker detection:
    //  1) Uncomment calls in gatherAndGroupSystemInfo()
    //  2) Optionally enable diagnostics with -Dcontainer.diagnostics=true
    //

    /*
    private void collectContainerInfo() {
        // REMOTE/DOCKER DETECTION - disabled
        // Original implementation inspected /.dockerenv, cgroups, env vars.
    }

    private boolean detectDockerEnvironment() {
        // REMOTE/DOCKER DETECTION - disabled (returns false)
        return false;
    }

    private boolean detectKubernetesEnvironment() {
        // REMOTE/DOCKER DETECTION - disabled (returns false)
        return false;
    }

    private boolean detectGenericContainer() {
        // REMOTE/DOCKER DETECTION - disabled (returns false)
        return false;
    }

    private void collectDockerInfo() { /* disabled */ /* }
    private void collectKubernetesInfo() { /* disabled */ /* }
    private String getDockerContainerId() { return null; }
    private void collectContainerHostInfo() { /* disabled */ /* }
    private String detectHostOS() { return null; }
    private String detectContainerRuntime() { return "Unknown"; }
    */

    // -------------------- Remote & CI detection (COMMENTED) --------------------

    /*
    private void collectRemoteEnvironmentInfo() {
        // REMOTE DETECTION - disabled
        // Original implementation checked SSH, CI env vars, cloud indicators
        // and optionally called inspectSeleniumGridForContainers(hubUrl).
    }

    private boolean detectRemoteExecution() {
        // REMOTE DETECTION - disabled (returns false)
        return false;
    }

    private void collectRemoteDetails() { /* disabled */ /* }
    private void detectCICDEnvironment() { /* disabled */ /* }
    private void addCISpecificInfo(String provider) { /* disabled */ /* }
    private void detectCloudProvider() { /* disabled */ /* }
    private void detectCloudFromMetadata() { /* disabled */ /* }
    */

    // -------------------- Selenium Grid inspection (COMMENTED) --------------------

    /*
    private void inspectSeleniumGridForContainers(String hubUrl) {
        // FETCH /status and look for "docker", "container", "kubepod", "image" indicators.
        // Kept for reference. Disabled by default.
    }

    @SuppressWarnings("unchecked")
    private boolean recursiveSearchForContainerKeywords(Object node) {
        // Recursive search in JSON structure - disabled
        return false;
    }
    */

    // -------------------- Browser info & Selenium grid summary --------------------

    private void collectBrowserInfo() {
        try {
            String browser = System.getProperty("browser");
            if (browser != null) putSafely(browserGroup, "Browser", browser);

            String browserVersion = System.getProperty("browser.version");
            if (browserVersion != null) putSafely(browserGroup, "Browser Version", browserVersion);

            String webdriverType = System.getProperty("webdriver.type");
            if (webdriverType != null) putSafely(browserGroup, "WebDriver Type", webdriverType);

            detectWebDriverInfo();
            detectSeleniumGridInfo();
        } catch (Exception e) {
            LOG.debug("Browser info collection failed", e);
        }
    }

    private void detectWebDriverInfo() {
        Map<String, String> driverProps = Map.of(
                "webdriver.chrome.driver", "Chrome Driver Path",
                "webdriver.firefox.driver", "Firefox Driver Path",
                "webdriver.edge.driver", "Edge Driver Path",
                "webdriver.ie.driver", "IE Driver Path",
                "webdriver.safari.driver", "Safari Driver Path"
        );

        driverProps.forEach((prop, label) -> {
            String value = System.getProperty(prop);
            if (value != null) putSafely(browserGroup, label, value);
        });

        String headless = System.getProperty("headless");
        if (headless != null) putSafely(browserGroup, "Headless Mode", headless);
    }

    private void detectSeleniumGridInfo() {
        String hubUrl = System.getProperty("selenium.hub.url");
        String gridUrl = System.getProperty("grid.url");
        String remoteUrl = System.getProperty("remote.url");

        if (hubUrl != null) {
            putSafely(browserGroup, "Selenium Hub URL", hubUrl);
            putSafely(browserGroup, "Execution Mode", "Remote (Selenium Grid)");
        } else if (gridUrl != null) {
            putSafely(browserGroup, "Grid URL", gridUrl);
            putSafely(browserGroup, "Execution Mode", "Remote (Grid)");
        } else if (remoteUrl != null) {
            putSafely(browserGroup, "Remote URL", remoteUrl);
            putSafely(browserGroup, "Execution Mode", "Remote");
        } else {
            putSafely(browserGroup, "Execution Mode", "Local");
        }

        String browserName = System.getProperty("browserName");
        String platform = System.getProperty("platform");
        String platformName = System.getProperty("platformName");

        if (browserName != null) putSafely(browserGroup, "Browser Name (Capability)", browserName);
        if (platform != null) putSafely(browserGroup, "Platform (Capability)", platform);
        else if (platformName != null) putSafely(browserGroup, "Platform Name (Capability)", platformName);
    }

    // -------------------- Environment collection --------------------

    private void collectEnvironmentInfo() {
        try {
            String testEnv = System.getProperty("test.environment");
            String environment = System.getProperty("environment");
            String stage = System.getProperty("stage");

            if (testEnv != null) {
                putSafely(environmentGroup, "Test Environment", testEnv);
            } else if (environment != null) {
                putSafely(environmentGroup, "Environment", environment);
            } else if (stage != null) {
                putSafely(environmentGroup, "Stage", stage);
            } else {
                putSafely(environmentGroup, "Environment", "Not Specified");
            }

            String baseUrl = System.getProperty("base.url");
            String appUrl = System.getProperty("app.url");
            String testUrl = System.getProperty("test.url");

            if (baseUrl != null) {
                putSafely(environmentGroup, "Base URL", baseUrl);
            } else if (appUrl != null) {
                putSafely(environmentGroup, "Application URL", appUrl);
            } else if (testUrl != null) {
                putSafely(environmentGroup, "Test URL", testUrl);
            }

            String dbUrl = System.getProperty("db.url");
            String dbType = System.getProperty("db.type");

            if (dbUrl != null) {
                putSafely(environmentGroup, "Database URL", sanitizeDbUrl(dbUrl));
            }

            if (dbType != null) {
                putSafely(environmentGroup, "Database Type", dbType);
            }

            String apiUrl = System.getProperty("api.url");
            String apiVersion = System.getProperty("api.version");

            if (apiUrl != null) {
                putSafely(environmentGroup, "API URL", apiUrl);
            }

            if (apiVersion != null) {
                putSafely(environmentGroup, "API Version", apiVersion);
            }

            String testDataPath = System.getProperty("test.data.path");
            String configFile = System.getProperty("config.file");

            if (testDataPath != null) {
                putSafely(environmentGroup, "Test Data Path", testDataPath);
            }

            if (configFile != null) {
                putSafely(environmentGroup, "Config File", configFile);
            }

        } catch (Exception e) {
            LOG.debug("Environment info collection failed", e);
        }
    }

    private String sanitizeDbUrl(String dbUrl) {
        if (dbUrl == null) return null;

        try {
            URI uri = new URI(dbUrl);
            if (uri.getUserInfo() != null) {
                URI safe = new URI(uri.getScheme(), "***:***", uri.getHost(), uri.getPort(), uri.getPath(), uri.getQuery(), uri.getFragment());
                return safe.toString();
            }
        } catch (URISyntaxException e) {
            LOG.debug("URI parse failed for db url, falling back to regex mask", e);
        }

        return dbUrl.replaceAll("://[^@/]+@", "://***:***@");
    }

    // -------------------- Diagnostics (COMMENTED) --------------------

    /*
    private void dumpContainerDiagnostics() {
        // Writes diagnostic info to logs for debugging container detection.
        // Disabled by default.
    }
    */

}
