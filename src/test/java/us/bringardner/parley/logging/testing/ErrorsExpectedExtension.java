package us.bringardner.parley.logging.testing;

import java.lang.System.Logger.Level;

import org.junit.jupiter.api.extension.AfterAllCallback;
import org.junit.jupiter.api.extension.AfterEachCallback;
import org.junit.jupiter.api.extension.BeforeAllCallback;
import org.junit.jupiter.api.extension.BeforeEachCallback;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.ExtensionContext.Namespace;
import org.junit.platform.commons.support.AnnotationSupport;

/**
 * The extension behind {@link ErrorsExpected}. On a class it is quiet from before the class's first
 * {@code @BeforeAll} to after its last {@code @AfterAll} (servers a test class starts and stops itself can log
 * while they stop); on a method, only while that test runs.
 */
public class ErrorsExpectedExtension implements BeforeAllCallback, AfterAllCallback, BeforeEachCallback, AfterEachCallback {

	private static final Namespace NS = Namespace.create(ErrorsExpectedExtension.class);

	private static final class Quiet {
		final TestLogLevels.Scope level = TestLogLevels.setUntilClosed(null, Level.OFF);
		final QuietErr err = new QuietErr();
		final QuietOut out;

		Quiet(boolean stdout) {
			out = stdout ? new QuietOut() : null;
		}

		void close() {
			if( out != null ) {
				out.close();
			}
			err.close();
			level.close();
		}
	}

	@Override
	public void beforeAll(ExtensionContext context) {
		context.getStore(NS).put("quiet", new Quiet(stdout(context.getTestClass())));
	}

	@Override
	public void afterAll(ExtensionContext context) {
		close(context);
	}

	@Override
	public void beforeEach(ExtensionContext context) {
		// A class that is marked is already quiet for all of its tests.
		if( AnnotationSupport.isAnnotated(context.getTestMethod(), ErrorsExpected.class) ) {
			context.getStore(NS).put("quiet", new Quiet(stdout(context.getTestMethod())));
		}
	}

	private static boolean stdout(java.util.Optional<? extends java.lang.reflect.AnnotatedElement> element) {
		return AnnotationSupport.findAnnotation(element, ErrorsExpected.class).map(ErrorsExpected::stdout).orElse(false);
	}

	@Override
	public void afterEach(ExtensionContext context) {
		close(context);
	}

	private static void close(ExtensionContext context) {
		Quiet q = context.getStore(NS).remove("quiet", Quiet.class);
		if( q != null ) {
			q.close();
		}
	}
}
