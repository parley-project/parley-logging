package us.bringardner.parley.logging.test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.System.Logger.Level;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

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
		assertEquals(System.Logger.Level.ERROR, logger.getLevel());
		System.setProperty(ParleyLoggerFinder.levelProperty(NAME), "DEBUG");
		assertEquals(System.Logger.Level.DEBUG, logger.getLevel());
		assertTrue(logger.isLoggable(System.Logger.Level.DEBUG));
		System.setProperty(ParleyLoggerFinder.levelProperty(NAME), "WARN");
		assertFalse(logger.isLoggable(System.Logger.Level.INFO));
		//  the setting is gone: the one above it counts again
		System.clearProperty(ParleyLoggerFinder.levelProperty(NAME));
		System.setProperty(PROP, "INFO");
		assertEquals(System.Logger.Level.INFO, logger.getLevel());
	}

	@Test
	public void noneLetsNothingThroughNotEvenErrors() {
		ParleyLogger logger = parleyLogger(NAME);
		assertTrue(logger.isLoggable(System.Logger.Level.ERROR));
		System.setProperty(ParleyLoggerFinder.levelProperty(NAME), "NONE");
		assertFalse(logger.isLoggable(System.Logger.Level.ERROR));
		assertFalse(logger.isLoggable(System.Logger.Level.WARNING));
	}

	@Test
	public void theNamesOtherFrameworksUseAreAccepted() {
		Level d = Level.INFO;
		assertEquals(Level.OFF, ParleyLoggerFinder.parseLevel("none", d));
		assertEquals(Level.OFF, ParleyLoggerFinder.parseLevel("OFF", d));
		assertEquals(Level.WARNING, ParleyLoggerFinder.parseLevel("warn", d));
		assertEquals(Level.WARNING, ParleyLoggerFinder.parseLevel("WARNING", d));
		assertEquals(Level.ERROR, ParleyLoggerFinder.parseLevel("severe", d));
		assertEquals(Level.DEBUG, ParleyLoggerFinder.parseLevel("FINE", d));
		assertEquals(Level.TRACE, ParleyLoggerFinder.parseLevel("finest", d));
		assertEquals(Level.ALL, ParleyLoggerFinder.parseLevel("ALL", d));
		assertEquals(d, ParleyLoggerFinder.parseLevel("", d));
		assertEquals(d, ParleyLoggerFinder.parseLevel(null, d));
	}

	@Test
	public void traceIsFinerThanDebug() {
		ParleyLogger debug = new ParleyLogger("t", Level.DEBUG);
		assertTrue(debug.isLoggable(Level.DEBUG));
		assertFalse(debug.isLoggable(Level.TRACE));
		ParleyLogger trace = new ParleyLogger("t", Level.TRACE);
		assertTrue(trace.isLoggable(Level.TRACE));
		assertTrue(new ParleyLogger("t", Level.ALL).isLoggable(Level.TRACE));
		assertFalse(new ParleyLogger("t", Level.OFF).isLoggable(Level.ERROR));
	}
}
