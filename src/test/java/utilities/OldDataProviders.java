package utilities;

import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.Paths;

import org.testng.annotations.DataProvider;

/**
 * Centralized TestNG data providers. Reads test data from Excel via
 * ExcelUtility.
 */
public final class OldDataProviders {

	private OldDataProviders() {
	} // no instances

	@DataProvider(name = "LoginData")
	public static String[][] getLoginData() throws IOException {
		String relativePath = ".\\testData\\Opencart_LoginData.xlsx";
		Path path = Paths.get(System.getProperty("user.dir")).resolve(relativePath);
		String sheetName = "Sheet1";

		Old2ExcelUtility xlutil = new Old2ExcelUtility(path.toString());
		try {
			int lastRowIndex = xlutil.getRowCount(sheetName); // last row index (0-based)
			if (lastRowIndex < 1) {
				// no data rows (assumes row 0 is header). Return empty array.
				return new String[0][0];
			}

			// Use header row (0) to determine column count. Fall back to first data row if
			// header empty.
			int cols = xlutil.getCellCount(sheetName, 0);
			if (cols == 0) {
				cols = xlutil.getCellCount(sheetName, 1);
				if (cols == 0)
					return new String[0][0];
			}

			int dataRowCount = lastRowIndex; // number of data rows excluding header
			String[][] logindata = new String[dataRowCount][cols];

			// read rows 1..lastRowIndex inclusive and map to array indices
			// 0..dataRowCount-1
			for (int r = 1; r <= lastRowIndex; r++) {
				for (int c = 0; c < cols; c++) {
					logindata[r - 1][c] = xlutil.getCellData(sheetName, r, c);
				}
			}

			return logindata;
		} finally {
//			xlutil.close();
		}
	}

	// Add more @DataProvider methods below following the same pattern.
}
