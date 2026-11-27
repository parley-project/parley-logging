package us.bringardner.parley.logging.test;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import us.bringardner.parley.logging.ParleyLoggerFinder;
import us.bringardner.parley.logging.testing.ErrorsExpected;

/** A marked class is quiet in its {@code @BeforeAll}, its tests and its {@code @AfterAll}. */
@ErrorsExpected
public class TestErrorsExpectedOnAClass {

	private static final String KEY = ParleyLoggerFinder.levelProperty(null);

	@BeforeAll
	public static void quietFromTheStart() {
		assertEquals("OFF", System.getProperty(KEY));
	}

	@Test
	public void everyTestIsQuiet() {
		assertEquals("OFF", System.getProperty(KEY));
	}

	@Test
	public void andTheOthersToo() {
		// the extension that closes a test's own scopes after each test must not undo the class's
		assertEquals("OFF", System.getProperty(KEY));
	}

	@Test
	public void andTheLastOne() {
		assertEquals("OFF", System.getProperty(KEY));
	}

	@AfterAll
	public static void quietUntilTheEnd() {
		assertEquals("OFF", System.getProperty(KEY));
	}
}
