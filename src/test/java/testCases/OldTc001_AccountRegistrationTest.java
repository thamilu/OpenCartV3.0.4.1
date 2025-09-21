package testCases;




import org.testng.Assert;
import org.testng.annotations.Test;

import pageObjects.AccountRegistrationPage;
import pageObjects.HomePage;
import testBase.OldBaseClass;
@Test
public class OldTc001_AccountRegistrationTest extends OldBaseClass {
	public void verifyAccountRegistration() {
		HomePage hp=new HomePage(driver);
		hp.clickMyacount();
		hp.clickRegister();	
		AccountRegistrationPage regaccount =new AccountRegistrationPage(driver);
		regaccount.setFirstName(randomString().toUpperCase());
		regaccount.setLastName(randomString().toUpperCase());
		regaccount.setEmail(randomString()+"@gmail.com");
		regaccount.setTelephone(randomNumber());

		String password=randomAlphaNumeric();
		regaccount.setPassword(password);
		regaccount.setConmPassword(password);
		regaccount.setPrivacyPolicy();
		regaccount.clickContinue();
		String confimmsg =regaccount.getconfirmationMSG();
		Assert.assertEquals(confimmsg, "Your Account Has Been Created!");
	}
	

}
