package testCases;



import org.testng.Assert;
import org.testng.annotations.Test;

import pageObjects.AccountRegistrationPage;
import pageObjects.HomePage;
import testBase.BaseClass;
import utilities.RandomUtils;

public class Tc001_AccountRegistrationTest extends BaseClass {

	@Test(groups={"Master","regression"})
	public void verifyAccountRegistration() {
		logger.info("===== Starting Account Registration Test =====");

		// declare here so catch blocks can log the exact values (do not regenerate)
		String firstName = null;
		String lastName = null;
		String email = null;
		String phone = null;
		String password = null;

		try {
			HomePage home = new HomePage(driver);
			logger.debug("Navigating: click My Account");
			home.clickMyacount();
			logger.debug("Clicked My Account");

			logger.debug("Navigating: click Register");
			home.clickRegister();
			logger.debug("Clicked Register");

			AccountRegistrationPage reg = new AccountRegistrationPage(driver);

			// generate test data
			firstName = RandomUtils.randomString().toUpperCase();
			lastName  = RandomUtils.randomString().toUpperCase();
			email     = RandomUtils.randomAlphaNumeric() + "@gmail.com";
			phone     = RandomUtils.randomNumber();
			password  = RandomUtils.randomAlphaNumeric(6, 4, true);

			// log non-sensitive test data only; mask sensitive parts
			logger.info("Test data generated: firstName={}, lastName={}, email={}, phone=****{}", firstName, lastName,
					email, phone.length() > 4 ? phone.substring(phone.length() - 4) : phone);

			// fill form
			reg.setFirstName(firstName);
			reg.setLastName(lastName);
			reg.setEmail(email);
			reg.setTelephone(phone);
			reg.setPassword(password);
			reg.setConmPassword(password);
			reg.setPrivacyPolicy();
			logger.debug("Filled registration form (password masked)");

			reg.clickContinue();
			logger.info("Submitted registration form");

			// verify
			String actualMsg = reg.getconfirmationMSG();
			logger.info("Confirmation message received: {}", actualMsg);

			Assert.assertNotNull(actualMsg, "Confirmation message was null");
			Assert.assertEquals(actualMsg.trim(), "Your Account Has Been Created!",
					"Registration confirmation message mismatch. Actual: " + actualMsg);

			logger.info("===== Account Registration Test finished successfully =====");
		} catch (AssertionError ae) {
			// assertion failures
			logger.error("Assertion failed during account registration: {}", ae.getMessage(), ae);
			logger.info("Used test data: firstName={}, lastName={}, email={}, phone=****{}, password=****(len={})",
					firstName, lastName, email,
					phone == null ? "N/A" : (phone.length() > 4 ? phone.substring(phone.length() - 4) : phone),
					password == null ? 0 : password.length());
			throw ae; // rethrow so TestNG reports the failure
		} catch (Exception e) {
			// unexpected exceptions
			logger.error("Unexpected exception during account registration test", e);
			logger.info("Used test data: firstName={}, lastName={}, email={}, phone=****{}, password=****(len={})",
					firstName, lastName, email,
					phone == null ? "N/A" : (phone.length() > 4 ? phone.substring(phone.length() - 4) : phone),
					password == null ? 0 : password.length());
			Assert.fail("Test failed due to exception: " + e.getMessage());
		} finally {
			logger.info("===== Finished Account Registration Test =====");
		}
	}
}
