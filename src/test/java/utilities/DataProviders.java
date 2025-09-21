package utilities;

import java.io.IOException;
import java.util.Objects;

import org.testng.annotations.DataProvider;

/**
 * TestNG DataProviders for test suites.
 * Reads a sheet from an Excel file and returns rows as a 2D Object array.
 */
public final class DataProviders {

//    private static final String DEFAULT_EXCEL_PATH = ".\\testData\\Opencart_LoginData.xlsx";
//    private static final String DEFAULT_SHEET = "Sheet1";

    private DataProviders() {
        // Utility class. Prevent instantiation.
    }

    /**
     * DataProvider that reads login credentials from Excel.
     *
     * @return two-dimensional Object array where each inner array is one data row
     * @throws IOException if the underlying Excel I/O fails
     */
    @DataProvider(name = "LoginData", parallel = false)
    public static Object[][] getLoginData() throws IOException {
        // Resolve path and sheet name
        final String path = ".\\testData\\Opencart_LoginData.xlsx";
        final String sheet = "Sheet1";

        // Validate inputs
        Objects.requireNonNull(path, "Excel path must not be null");
        Objects.requireNonNull(sheet, "Sheet name must not be null");

        // Excel helper
        ExcelUtility xlutil = new ExcelUtility(path);

        // Get total physical rows. ExcelUtility returns 0 if sheet missing.
        int totalRows = xlutil.getRowCount(sheet);
        if (totalRows <= 1) {
            // No data rows. Return empty provider.
            return new Object[0][0];
        }

        // Determine columns: prefer first data row (index 1). Fall back to header row (index 0).
        int totalCols = xlutil.getCellCount(sheet, 1);
        if (totalCols <= 0) {
            totalCols = xlutil.getCellCount(sheet, 0);
        }
        if (totalCols <= 0) {
            // No columns detected. Return empty provider.
            return new Object[0][0];
        }

        // Data rows start from index 1 up to totalRows - 1 inclusive.
        final int dataRowStart = 1;
        final int dataRowCount = Math.max(0, totalRows - dataRowStart);

        // Prepare result array sized to number of data rows and columns.
        Object[][] result = new Object[dataRowCount][totalCols];

        // Populate result. Map Excel row i -> result row index (i - dataRowStart).
        for (int i = dataRowStart; i < totalRows; i++) {
            int resultRow = i - dataRowStart;
            for (int j = 0; j < totalCols; j++) {
                // ExcelUtility returns "" for missing cells. Use that directly.
                String cellValue = xlutil.getCellData(sheet, i, j);
                result[resultRow][j] = cellValue;
            }
        }

        return result;
    }

    // Add more DataProviders here following same pattern.
}
