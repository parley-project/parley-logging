package us.bringardner.parley.logging.testing;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

/**
 * Keeps what is written to System.err out of the test output while a test expects it (a server that refuses to
 * start says so on System.err as well as in the log). {@link #text()} is what was written. Close it
 * (try-with-resources) to put System.err back. System.err is the JVM's, so tests that run in parallel and use
 * this should hold JUnit's {@code Resources.SYSTEM_ERR} lock.
 */
public class QuietErr implements AutoCloseable {

	private final PrintStream previous = System.err;
	private final ByteArrayOutputStream captured = new ByteArrayOutputStream();
	private final PrintStream stream = new PrintStream(captured, true, StandardCharsets.UTF_8);

	public QuietErr() {
		System.setErr(stream);
	}

	/** @return everything written to System.err since this was made */
	public String text() {
		stream.flush();
		return new String(captured.toByteArray(), StandardCharsets.UTF_8);
	}

	/** Puts System.err back. */
	@Override
	public void close() {
		System.setErr(previous);
		stream.close();
	}
}
