package testBase;

import java.time.Duration;
import java.security.SecureRandom;
//import org.apache.commons.lang3.RandomStringUtils;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.chrome.ChromeDriver;
import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;

public class OldBaseClass {
	public WebDriver driver;
	@BeforeClass
	public void setup() {
	driver=new ChromeDriver();
	driver.manage().deleteAllCookies();
	driver.manage().timeouts().implicitlyWait(Duration.ofSeconds(5));
	driver.get("http://localhost/opencart/upload/");
	driver.manage().window().maximize();
	}
	@AfterClass
    public void tearDown() {
	driver.close();
}
    
//    public String randomeString()
//	{
//		String generatedString=RandomStringUtils.randomAlphabetic(5);
//		
//		return generatedString;
//	}
//	
//	public String randomeNumber()
//	{
//		String generatedString=RandomStringUtils.randomNumeric(10);
//		return generatedString;
//	}
//	
//	public String randomAlphaNumeric()
//	{
//		String str=RandomStringUtils.randomAlphabetic(3);
//		String num=RandomStringUtils.randomNumeric(3);
//		
//		return (str+"@"+num);
//	}

        private static final String ALPHA_NUMERIC_STRING = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";
        private static final String ALPHA_STRING = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz";
        private static final String NUMERIC_STRING = "0123456789";
        
        // SecureRandom for better randomness
        private static final SecureRandom random = new SecureRandom();
        
        public String randomString() {
            return generateRandomString(ALPHA_STRING, 5);  // 5 characters long random string
        }

        public String randomNumber() {
            return generateRandomString(NUMERIC_STRING, 10);  // 10 digits long random number
        }

        public String randomAlphaNumeric() {
            String str = generateRandomString(ALPHA_STRING, 3);  // 3 chars long random string
            String num = generateRandomString(NUMERIC_STRING, 3);  // 3 digits long random number
            return str + "@" + num;
        }

        // Helper method to generate random string based on the character set
        private String generateRandomString(String charSet, int length) {
            StringBuilder sb = new StringBuilder(length);
            for (int i = 0; i < length; i++) {
                int index = random.nextInt(charSet.length());
                sb.append(charSet.charAt(index));
            }
            return sb.toString();
        }
    }


