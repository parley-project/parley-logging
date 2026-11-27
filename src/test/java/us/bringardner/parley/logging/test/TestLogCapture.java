package us.bringardner.parley.logging.test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.io.PrintStream;
import java.lang.System.Logger.Level;

import org.junit.jupiter.api.Test;

import us.bringardner.parley.logging.ParleyLogger;
import us.bringardner.parley.logging.testing.LogCapture;

public class TestLogCapture {

	@Test
	public void whatIsLoggedIsCollectedAndSystemOutComesBack() {
		PrintStream before = System.out;
		try (LogCapture capture = new LogCapture()) {
			// a logger made with a level of its own does not look at the setting, so it is made at INFO
			ParleyLogger logger = new ParleyLogger("us.bringardner.parley.test.Capture", Level.INFO);
			logger.log(Level.INFO, "hello there");
			logger.log(Level.DEBUG, "not logged");
			assertEquals("INFO hello there", capture.first("hello"));
			assertEquals(1, capture.containing("there").size());
			assertNull(capture.first("not logged"));
		}
		assertEquals(before, System.out);
	}
}
