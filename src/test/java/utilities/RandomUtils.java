package utilities;

import java.security.SecureRandom;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Utility class for generating random strings and numbers.
 * 
 * Default mode uses SecureRandom (crypto-safe). You can switch to
 * ThreadLocalRandom for speed if crypto-safety is not required.
 */
public final class RandomUtils {

	private RandomUtils() {
	} // prevent instantiation

	private static final String ALPHA = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz";
	private static final String NUMERIC = "0123456789";
	private static final char[] ALPHA_CHARS = ALPHA.toCharArray();
	private static final char[] NUMERIC_CHARS = NUMERIC.toCharArray();

	// crypto-safe randomness by default
	private static final SecureRandom SECURE_RANDOM = new SecureRandom();
	private static final boolean USE_SECURE_RANDOM = true;

	// --------------------- Convenience methods ---------------------

	/** Returns a random alphabetic string of length 5. */
	public static String randomString() {
		return randomAlpha(5);
	}

	/** Returns a random numeric string of length 10. */
	public static String randomNumber() {
		return randomNumeric(10);
	}

	/** Returns 3 random letters + '@' + 3 random digits. */
	public static String randomAlphaNumeric() {
		return randomAlpha(3)+ randomNumeric(3);
	}

	// --------------------- Flexible APIs ---------------------

	/** Returns a random alphabetic string of given length. */
	public static String randomAlpha(int length) {
		return generate(ALPHA_CHARS, length);
	}

	/** Returns a random numeric string of given length. */
	public static String randomNumeric(int length) {
		return generate(NUMERIC_CHARS, length);
	}

	/**
	 * Returns a string of given number of letters and digits. Example:
	 * randomAlphaNumeric(4, 6, true) -> "AbCd@123456"
	 */
	public static String randomAlphaNumeric(int letters, int digits, boolean useSeparator) {
		String sep = useSeparator ? "@" : "";
		return generate(ALPHA_CHARS, letters) + sep + generate(NUMERIC_CHARS, digits);
	}

	// --------------------- Internal generator ---------------------

	private static String generate(char[] pool, int length) {
		if (length <= 0)
			return "";
		StringBuilder sb = new StringBuilder(length);
		int bound = pool.length;
		if (USE_SECURE_RANDOM) {
			for (int i = 0; i < length; i++) {
				sb.append(pool[SECURE_RANDOM.nextInt(bound)]);
			}
		} else {
			ThreadLocalRandom rnd = ThreadLocalRandom.current();
			for (int i = 0; i < length; i++) {
				sb.append(pool[rnd.nextInt(bound)]);
			}
		}
		return sb.toString();
	}
}
