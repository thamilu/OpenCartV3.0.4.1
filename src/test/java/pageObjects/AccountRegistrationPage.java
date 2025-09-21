package pageObjects;

import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.FindBy;

public class AccountRegistrationPage extends BasePage{

	public AccountRegistrationPage(WebDriver driver) {
		super(driver);
	}
	
	@FindBy(css="#input-firstname") WebElement txtFirstName;
	@FindBy(id="input-lastname") WebElement txtLastName;
	@FindBy(xpath="//input[@id='input-email']") WebElement txtEmail;
	@FindBy(css="#input-telephone") WebElement txtTelephone;
	@FindBy(name="password") WebElement txtPassword;
	@FindBy(css="#input-confirm") WebElement txtConformPass;
	@FindBy(css="input[name='agree']") WebElement chkLisencePolicy;
	@FindBy(xpath="//input[@value='Continue']") WebElement btnContinue;
	@FindBy(css="#content h1") WebElement msgConfirmation;  // Your Account Has Been Created!

	public void setFirstName(String fname) {
		txtFirstName.sendKeys(fname);
	}
	public void setLastName(String lname) {
		txtLastName.sendKeys(lname);
	}
	public void setEmail(String email) {
		txtEmail.sendKeys(email);
		}
	public void setTelephone(String numb) {
		txtTelephone.sendKeys(numb);
	}
	public void setPassword(String pwd) {
		txtPassword.sendKeys(pwd);
	}
	public void setConmPassword(String conPass) {
		txtConformPass.sendKeys(conPass);
	}
	public void setPrivacyPolicy() {
		chkLisencePolicy.click();
//		WebDriverWait mywait = new WebDriverWait(driver, Duration.ofSeconds(10));
//		mywait.until(ExpectedConditions.elementToBeClickable(rdbLisencePolicy)).click();
//		JavascriptExecutor js = (JavascriptExecutor) driver;
//		js.executeScript("arguments[0].scrollIntoView();", rdbLisencePolicy);
//		rdbLisencePolicy.click();
	}
	public void clickContinue() {
		btnContinue.click();
////		WebDriverWait mywait = new WebDriverWait(driver, Duration.ofSeconds(10));
////		mywait.until(ExpectedConditions.elementToBeClickable(btnContinue)).click();
//		JavascriptExecutor js = (JavascriptExecutor) driver;
//		js.executeScript("arguments[0].scrollIntoView();", btnContinue);
//		btnContinue.click();
	}
	public String getconfirmationMSG() {
		try {
			return(msgConfirmation.getText());
		}
		catch(Exception e) {
			return (e.getMessage());
			
		}
	}
}
