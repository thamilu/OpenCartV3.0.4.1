package testCases;

import org.testng.Assert;
import org.testng.annotations.Test;

import pageObjects.HomePage;
import pageObjects.LoginPage;
import pageObjects.MyAccountPage;
import testBase.BaseClass;

public class Tc002_verifyLoginTest extends BaseClass {
	@Test(groups={"Master", "sanity"})
	public void verifyLogin() {
		logger.info("****Starting Tc002_verifyLogin****");
		try {
		HomePage hp = new HomePage(driver);
		hp.clickMyacount();
		hp.clickLogin();
		LoginPage lp = new LoginPage(driver);
		lp.enterEmail(p.getProperty("email"));
		lp.enterPassword(p.getProperty("password"));
		lp.clickLogin();
		MyAccountPage ap = new MyAccountPage(driver);
		boolean targetPage = ap.isMYAccountPageExists();
//		Assert.assertEquals(targetPage, null, "login failed");
		Assert.assertTrue(targetPage);
	} catch (Exception e) {
		Assert.fail();
	}
		logger.info("****Finished Tc002_verifyLogin****");

	}

}
