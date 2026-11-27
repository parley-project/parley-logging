package us.bringardner.parley.logging.testing;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

/**
 * Keeps what is written to System.out (where ParleyLogger writes) out of the test output, for a test that turns
 * a level on on purpose to run the code that logs at it. {@link #text()} is what was written. Close it
 * (try-with-resources) to put System.out back. System.out is the JVM's, so tests that run in parallel and use
 * this should hold JUnit's {@code Resources.SYSTEM_OUT} lock.
 */
public class QuietOut implements AutoCloseable {

	private final PrintStream previous = System.out;
	private final ByteArrayOutputStream captured = new ByteArrayOutputStream();
	private final PrintStream stream = new PrintStream(captured, true, StandardCharsets.UTF_8);

	public QuietOut() {
		System.setOut(stream);
	}

	/** @return everything written to System.out since this was made */
	public String text() {
		stream.flush();
		return new String(captured.toByteArray(), StandardCharsets.UTF_8);
	}

	/** Puts System.out back. */
	@Override
	public void close() {
		System.setOut(previous);
		stream.close();
	}
}
