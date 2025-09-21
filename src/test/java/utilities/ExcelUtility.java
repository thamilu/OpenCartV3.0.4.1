package utilities;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Objects;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.xssf.usermodel.XSSFRow;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/**
 * ExcelUtility
 * 
 * A utility class to read/write Excel files (.xlsx) using Apache POI.
 * Provides row count, cell count, read/write cell data, and 
 * cell background color fill operations.
 * 
 * Design principles:
 * - Safe resource handling with try-with-resources
 * - Defensive coding (returns defaults when sheet/row/cell missing)
 * - Uses java.nio.file for modern file handling
 */
public final class ExcelUtility {

    private final Path filePath;                  // Excel file path
    private final DataFormatter formatter = new DataFormatter(); // For consistent string formatting of cell values

    /**
     * Constructor.
     * 
     * @param path Absolute or relative path of the Excel file
     */
    public ExcelUtility(String path) {
        this.filePath = Paths.get(Objects.requireNonNull(path, "path must not be null"));
    }

    /**
     * Returns the total number of rows in a given sheet.
     * @param sheetName Name of the sheet
     * @return Number of rows (0 if sheet not found or empty)
     */
    public int getRowCount(String sheetName) throws IOException {
        try (InputStream in = openIfExists()) {
            if (in == null) return 0;
            try (XSSFWorkbook wb = new XSSFWorkbook(in)) {
                XSSFSheet sheet = wb.getSheet(sheetName);
                if (sheet == null) return 0;
                return sheet.getLastRowNum() + 1; // +1 since getLastRowNum is zero-based
            }
        }
    }

    /**
     * Returns number of cells in a given row of a sheet.
     * @param sheetName Name of the sheet
     * @param rownum Zero-based row index
     * @return Number of cells (0 if sheet/row missing)
     */
    public int getCellCount(String sheetName, int rownum) throws IOException {
        try (InputStream in = openIfExists()) {
            if (in == null) return 0;
            try (XSSFWorkbook wb = new XSSFWorkbook(in)) {
                XSSFSheet sheet = wb.getSheet(sheetName);
                if (sheet == null) return 0;
                XSSFRow row = sheet.getRow(rownum);
                if (row == null) return 0;
                int last = row.getLastCellNum(); // returns -1 if no cells
                return Math.max(0, last);
            }
        }
    }

    /**
     * Reads a cell value as String.
     * If sheet/row/cell missing, returns empty string.
     * 
     * @param sheetName Name of the sheet
     * @param rownum Zero-based row index
     * @param colnum Zero-based column index
     * @return Cell value as string ("" if empty/missing)
     */
    public String getCellData(String sheetName, int rownum, int colnum) throws IOException {
        try (InputStream in = openIfExists()) {
            if (in == null) return "";
            try (XSSFWorkbook wb = new XSSFWorkbook(in)) {
                XSSFSheet sheet = wb.getSheet(sheetName);
                if (sheet == null) return "";
                XSSFRow row = sheet.getRow(rownum);
                if (row == null) return "";
                Cell cell = row.getCell(colnum);
                if (cell == null) return "";
                return formatter.formatCellValue(cell);
            }
        }
    }

    /**
     * Writes string data into a cell.
     * Creates workbook/sheet/row/cell as needed.
     * 
     * @param sheetName Name of the sheet
     * @param rownum Zero-based row index
     * @param colnum Zero-based column index
     * @param data Data to be written (null is treated as "")
     */
    public void setCellData(String sheetName, int rownum, int colnum, String data) throws IOException {
        XSSFWorkbook workbook = loadOrCreateWorkbook();
        try {
            // Create sheet if it does not exist
            XSSFSheet sheet = workbook.getSheet(sheetName);
            if (sheet == null) sheet = workbook.createSheet(sheetName);

            // Create row if it does not exist
            XSSFRow row = sheet.getRow(rownum);
            if (row == null) row = sheet.createRow(rownum);

            // Create cell if it does not exist
            Cell cell = row.getCell(colnum);
            if (cell == null) cell = row.createCell(colnum);

            // Set cell value
            cell.setCellValue(data == null ? "" : data);

            // Write changes to file
            writeWorkbook(workbook);
        } finally {
            workbook.close();
        }
    }

    /**
     * Internal helper to fill a cell with background color.
     * @param sheetName Name of the sheet
     * @param rownum Zero-based row index
     * @param colnum Zero-based column index
     * @param color Apache POI IndexedColors constant
     */
    private void fillColor(String sheetName, int rownum, int colnum, IndexedColors color) throws IOException {
        XSSFWorkbook workbook = loadOrCreateWorkbook();
        try {
            XSSFSheet sheet = workbook.getSheet(sheetName);
            if (sheet == null) sheet = workbook.createSheet(sheetName);

            XSSFRow row = sheet.getRow(rownum);
            if (row == null) row = sheet.createRow(rownum);

            Cell cell = row.getCell(colnum);
            if (cell == null) cell = row.createCell(colnum);

            // Apply new style with requested fill color
            CellStyle style = workbook.createCellStyle();
            style.setFillForegroundColor(color.getIndex());
            style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            cell.setCellStyle(style);

            // Write back changes
            writeWorkbook(workbook);
        } finally {
            workbook.close();
        }
    }

    /**
     * Fills cell with green background.
     */
    public void fillGreenColor(String sheetName, int rownum, int colnum) throws IOException {
        fillColor(sheetName, rownum, colnum, IndexedColors.GREEN);
    }

    /**
     * Fills cell with red background.
     */
    public void fillRedColor(String sheetName, int rownum, int colnum) throws IOException {
        fillColor(sheetName, rownum, colnum, IndexedColors.RED);
    }

    /* ----------------- Helper methods ----------------- */

    /**
     * Opens file input stream only if file exists.
     */
    private InputStream openIfExists() throws IOException {
        if (Files.exists(filePath)) {
            return Files.newInputStream(filePath);
        }
        return null;
    }

    /**
     * Loads existing workbook if file exists, else creates a new workbook.
     */
    private XSSFWorkbook loadOrCreateWorkbook() throws IOException {
        if (Files.exists(filePath)) {
            try (InputStream in = Files.newInputStream(filePath)) {
                return new XSSFWorkbook(in);
            }
        } else {
            return new XSSFWorkbook();
        }
    }

    /**
     * Writes workbook back to disk.
     * Ensures parent directories exist before writing.
     */
    private void writeWorkbook(XSSFWorkbook workbook) throws IOException {
        Path parent = filePath.getParent();
        if (parent != null && !Files.exists(parent)) {
            Files.createDirectories(parent);
        }
        try (OutputStream out = Files.newOutputStream(filePath)) {
            workbook.write(out);
            out.flush();
        }
    }
}
