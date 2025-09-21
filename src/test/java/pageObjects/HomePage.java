package pageObjects;

import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.FindBy;

public class HomePage extends BasePage {

	public HomePage(WebDriver driver) {
		super(driver);}

@FindBy(xpath="//span[text()='My Account']") WebElement lnkMyaccount;
@FindBy(css=".dropdown-menu-right") WebElement myAccountOptions;
@FindBy(css=".dropdown-menu-right li:first-child") WebElement lnkRegister;
@FindBy(linkText ="Login") WebElement lnkLogin;

public void clickMyacount() {
	lnkMyaccount.click();	
}
public void clickRegister() {
	waitForElementToApper(myAccountOptions);
	lnkRegister.click();
}
public void clickLogin() {
    lnkLogin.click();
}
}
