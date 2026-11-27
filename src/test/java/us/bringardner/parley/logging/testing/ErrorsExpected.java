package us.bringardner.parley.logging.testing;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import org.junit.jupiter.api.extension.ExtendWith;

/**
 * Marks a test (or every test of a class) that expects errors to be logged, so they do not show in the test
 * output. While the test runs nothing is logged and nothing reaches {@code System.err}; both are put back when
 * it ends. Use it when the whole test is the error case; use {@link TestLogLevels} and {@link QuietErr}
 * directly to quiet only part of a test.
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target({ ElementType.METHOD, ElementType.TYPE })
@ExtendWith(ErrorsExpectedExtension.class)
public @interface ErrorsExpected {

	/**
	 * Also keep {@code System.out} (where ParleyLogger writes) quiet: for a test that turns a level on on purpose,
	 * to run the code that logs at it, and has nothing else to show on the console.
	 */
	boolean stdout() default false;
}
