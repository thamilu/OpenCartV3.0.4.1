package pageObjects;

import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.FindBy;

public class MyAccountPage extends BasePage {

	public MyAccountPage(WebDriver driver) {
		super(driver);
	}
	@FindBy (css="h2:nth-child(1)") WebElement myAccountHeader;
	@FindBy(xpath="(//a[normalize-space()='Logout'])[2]") WebElement linkLogout;
	@FindBy(css=".btn-primary") WebElement btnContinue;
	
	public boolean isMYAccountPageExists() {
		try {
			return myAccountHeader.isDisplayed();
		} catch (Exception e) {
			return false;
		}
	}

	public void clickLogout() {
		linkLogout.click();
	}

	public void clickContinue() {
		btnContinue.click();
	}
}
