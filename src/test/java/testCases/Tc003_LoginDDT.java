package testCases;

import org.testng.Assert;
import org.testng.annotations.Test;

import pageObjects.HomePage;
import pageObjects.LoginPage;
import pageObjects.MyAccountPage;
import testBase.BaseClass;
import utilities.OldDataProviders;

public class Tc003_LoginDDT extends BaseClass {
	@Test(dataProvider = "LoginData", dataProviderClass = OldDataProviders.class, groups = "Datadriven")
	public void verifyLoginDDT(String email, String password, String exp) {

		logger.info("********** Starting Tc003_LoginDDT **********");
		try {
			
			logger.info("********** LoginDDT 1 **********");
			HomePage hp = new HomePage(driver);
			hp.clickMyacount();
			hp.clickLogin();
			LoginPage lp = new LoginPage(driver);
			lp.enterEmail(email);
			lp.enterPassword(password);
			lp.clickLogin();

			MyAccountPage macc = new MyAccountPage(driver);
			boolean targetPage = macc.isMYAccountPageExists();

			if (exp.equals("Valid")) {
				if (targetPage == true) {

					macc.clickLogout();
					macc.clickContinue();
					logger.info("********** tmc **********");
					Assert.assertTrue(true);
				} else {
					Assert.assertTrue(false);
				}
				if (exp.equals("Invalid")) {
					if (targetPage == true) {
						macc.clickLogout();
						macc.clickContinue();
						Assert.assertTrue(false);
					} else {
						Assert.assertTrue(true);
					}
				}
			}
		} catch (Exception e) {
			Assert.fail();
		}
		logger.info("********** Finished Tc003_LoginDDT **********");

	}

}
