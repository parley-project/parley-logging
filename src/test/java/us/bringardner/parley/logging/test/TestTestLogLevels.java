package us.bringardner.parley.logging.test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.lang.System.Logger.Level;

import org.junit.jupiter.api.Test;

import us.bringardner.parley.logging.ParleyLoggerFinder;
import us.bringardner.parley.logging.testing.TestLogLevels;
import us.bringardner.parley.logging.testing.TestLogLevels.Scope;

public class TestTestLogLevels {

	private static final String NAME = "us.bringardner.parley.testing.Helper";
	private static final String KEY = ParleyLoggerFinder.levelProperty(NAME);

	@Test
	public void aScopePutsTheSettingBack() {
		assertNull(System.getProperty(KEY));
		try (Scope s = TestLogLevels.set(NAME, Level.OFF)) {
			assertEquals("OFF", System.getProperty(KEY));
			assertEquals(Level.OFF, ParleyLoggerFinder.levelFor(NAME));
		}
		assertNull(System.getProperty(KEY));
	}

	@Test
	public void theOriginalComesBackWhenTheLastScopeCloses() {
		System.setProperty(KEY, "ERROR");
		try {
			Scope a = TestLogLevels.set(NAME, Level.DEBUG);
			Scope b = TestLogLevels.set(NAME, Level.OFF);
			assertEquals("OFF", System.getProperty(KEY));
			a.close();
			a.close();
			assertEquals("OFF", System.getProperty(KEY), "one scope is still open");
			b.close();
			assertEquals("ERROR", System.getProperty(KEY));
		} finally {
			System.clearProperty(KEY);
		}
	}

	@Test
	public void closeAllClosesWhatTheTestLeftOpen() {
		TestLogLevels.set(NAME, Level.INFO);
		TestLogLevels.set("us.bringardner.parley.testing.Other", Level.INFO);
		TestLogLevels.closeAll();
		assertNull(System.getProperty(KEY));
		assertNull(System.getProperty(ParleyLoggerFinder.levelProperty("us.bringardner.parley.testing.Other")));
	}

	@Test
	public void quietErrKeepsWhatIsWrittenAndPutsSystemErrBack() {
		java.io.PrintStream before = System.err;
		try (us.bringardner.parley.logging.testing.QuietErr quiet = new us.bringardner.parley.logging.testing.QuietErr()) {
			System.err.println("expected problem");
			assertEquals("expected problem"+System.lineSeparator(), quiet.text());
		}
		org.junit.jupiter.api.Assertions.assertSame(before, System.err);
	}
}
