package us.bringardner.parley.logging.testing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.lang.System.Logger.Level;

import org.junit.jupiter.api.Test;

import us.bringardner.parley.logging.ParleyLoggerFinder;

/** Scopes that overlap put the level of the one still open back, whichever closes first. */
public class TestNestedLogLevels {

	private static final String KEY = ParleyLoggerFinder.levelProperty("nested.test");

	@Test
	public void theInnerScopeClosingPutsTheOuterLevelBack() {
		assertNull(System.getProperty(KEY));
		try (TestLogLevels.Scope outer = TestLogLevels.setUntilClosed("nested.test", Level.OFF)) {
			try (TestLogLevels.Scope inner = TestLogLevels.set("nested.test", Level.INFO)) {
				assertEquals("INFO", System.getProperty(KEY));
			}
			assertEquals("OFF", System.getProperty(KEY));
		}
		assertNull(System.getProperty(KEY));
	}

	@Test
	public void theOuterScopeClosingFirstLeavesTheInnerLevel() {
		TestLogLevels.Scope outer = TestLogLevels.setUntilClosed("nested.test", Level.OFF);
		TestLogLevels.Scope inner = TestLogLevels.setUntilClosed("nested.test", Level.INFO);
		outer.close();
		assertEquals("INFO", System.getProperty(KEY));
		inner.close();
		assertNull(System.getProperty(KEY));
	}
}
