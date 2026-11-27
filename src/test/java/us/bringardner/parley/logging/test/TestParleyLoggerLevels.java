package us.bringardner.parley.logging.test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import us.bringardner.parley.logging.LogLevel;
import us.bringardner.parley.logging.ParleyLogger;
import us.bringardner.parley.logging.ParleyLoggerFinder;

/** Levels come only from the settings, are read each time, and are strict (NONE silences ERROR too). */
public class TestParleyLoggerLevels {

	private static final String PROP = ParleyLoggerFinder.PROPERTY_LOG_LEVEL;
	private static final String NAME = "us.bringardner.parley.override.A";
	private final String saved = System.getProperty(PROP);

	@AfterEach
	public void restore() {
		if( saved == null ) {
			System.clearProperty(PROP);
		} else {
			System.setProperty(PROP, saved);
		}
		System.clearProperty(ParleyLoggerFinder.levelProperty(NAME));
	}

	private static ParleyLogger parleyLogger(String name) {
		return (ParleyLogger) new ParleyLoggerFinder().getLogger(name, ParleyLoggerFinder.class.getModule());
	}

	@Test
	public void theNameOfALevelSetting() {
		assertEquals("parley.log.level.override.A", ParleyLoggerFinder.levelProperty(NAME));
		assertEquals("parley.log.level.pop3.Pop3Server", ParleyLoggerFinder.levelProperty("us.bringardner.parley.pop3.Pop3Server"));
		assertEquals("parley.log.level.javax.management", ParleyLoggerFinder.levelProperty("javax.management"));
		assertEquals("parley.log.level", ParleyLoggerFinder.levelProperty(null));
	}

	@Test
	public void aSettingIsReadEachTimeAndTheNearestWins() {
		System.setProperty(PROP, "ERROR");
		ParleyLogger logger = parleyLogger(NAME);
		assertEquals(LogLevel.ERROR, logger.getLevel());
		System.setProperty(ParleyLoggerFinder.levelProperty(NAME), "DEBUG");
		assertEquals(LogLevel.DEBUG, logger.getLevel());
		assertTrue(logger.isLoggable(System.Logger.Level.DEBUG));
		System.setProperty(ParleyLoggerFinder.levelProperty(NAME), "WARN");
		assertFalse(logger.isLoggable(System.Logger.Level.INFO));
		//  the setting is gone: the one above it counts again
		System.clearProperty(ParleyLoggerFinder.levelProperty(NAME));
		System.setProperty(PROP, "INFO");
		assertEquals(LogLevel.INFO, logger.getLevel());
	}

	@Test
	public void noneLetsNothingThroughNotEvenErrors() {
		ParleyLogger logger = parleyLogger(NAME);
		assertTrue(logger.isLoggable(System.Logger.Level.ERROR));
		System.setProperty(ParleyLoggerFinder.levelProperty(NAME), "NONE");
		assertFalse(logger.isLoggable(System.Logger.Level.ERROR));
		assertFalse(logger.isLoggable(System.Logger.Level.WARNING));
	}
}
