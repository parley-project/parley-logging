package us.bringardner.parley.logging.test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;

import java.io.PrintStream;

import org.junit.jupiter.api.Test;

import us.bringardner.parley.logging.ParleyLoggerFinder;
import us.bringardner.parley.logging.testing.ErrorsExpected;

public class TestErrorsExpected {

	private static final PrintStream ORIGINAL_ERR = System.err;
	private static final PrintStream ORIGINAL_OUT = System.out;
	private static final String KEY = ParleyLoggerFinder.levelProperty(null);
	private static final String ORIGINAL_LEVEL = System.getProperty(KEY);

	@Test
	@ErrorsExpected
	public void aMarkedTestLogsNothingAndKeepsSystemErrOut() {
		assertEquals("OFF", System.getProperty(KEY));
		assertNotSame(ORIGINAL_ERR, System.err);
		System.err.println("expected, and not shown");
	}

	@Test
	public void anUnmarkedTestIsUntouched() {
		assertEquals(ORIGINAL_LEVEL, System.getProperty(KEY));
		assertEquals(ORIGINAL_ERR, System.err);
	}

	@Test
	@ErrorsExpected(stdout = true)
	public void stdoutIsKeptOutOnlyWhenAsked() {
		assertNotSame(ORIGINAL_OUT, System.out);
	}

	@Test
	@ErrorsExpected
	public void otherwiseStdoutIsLeftAlone() {
		assertEquals(ORIGINAL_OUT, System.out);
	}
}
