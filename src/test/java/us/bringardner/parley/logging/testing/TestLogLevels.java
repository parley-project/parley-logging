package us.bringardner.parley.logging.testing;

import java.lang.System.Logger.Level;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.extension.AfterEachCallback;
import org.junit.jupiter.api.extension.ExtensionContext;

import us.bringardner.parley.logging.ParleyLoggerFinder;

/**
 * Changes a log level in a test. ParleyLogger's levels come only from the {@code parley.log.level[.name]}
 * system properties, so a test sets one with {@link #set(String, Level)} and the original comes back when the
 * {@link Scope} is closed. As a JUnit extension (see the README) it closes whatever the test left open, after
 * the test.
 * <p>
 * The properties are shared by the whole JVM. For each one this keeps the original value and how many scopes
 * are open, and puts the original back when the last one closes, so tests that run in parallel and change the
 * same setting do not undo each other (the level during the overlap is the last one set).
 */
public class TestLogLevels implements AfterEachCallback {

	/** What a test changed; close it to put the setting back. */
	public interface Scope extends AutoCloseable {
		@Override
		void close();
	}

	private static final class Setting {
		final String original;
		/** The levels of the scopes still open, in the order opened: the last one is in force */
		final List<Object[]> open = new ArrayList<>();

		Setting(String original) {
			this.original = original;
		}
	}

	private static final Map<String, Setting> settings = new HashMap<>();
	private static final ThreadLocal<List<Scope>> mine = ThreadLocal.withInitial(ArrayList::new);

	/**
	 * @param loggerName the logger's name (usually a class name), or null for every logger
	 * @param level the level it lets through (OFF for nothing)
	 * @return the scope to close when the test is done with the level
	 */
	public static Scope set(String loggerName, Level level) {
		return set(loggerName, level, true);
	}

	/**
	 * Like {@link #set(String, Level)}, but {@link #closeAll()} (so the extension, after each test) leaves it
	 * open: for a level that has to last longer than one test, such as a whole class. The caller closes it.
	 */
	public static Scope setUntilClosed(String loggerName, Level level) {
		return set(loggerName, level, false);
	}

	private static Scope set(String loggerName, Level level, boolean tracked) {
		String key = ParleyLoggerFinder.levelProperty(loggerName);
		Object[] entry = new Object[1];
		synchronized (settings) {
			Setting s = settings.get(key);
			if( s == null ) {
				s = new Setting(System.getProperty(key));
				settings.put(key, s);
			}
			entry[0] = level.name();
			s.open.add(entry);
			System.setProperty(key, level.name());
		}
		Scope ret = new Scope() {
			private boolean closed;

			@Override
			public void close() {
				synchronized (settings) {
					if( closed ) {
						return;
					}
					closed = true;
					Setting s = settings.get(key);
					s.open.remove(entry);
					if( s.open.isEmpty() ) {
						settings.remove(key);
						if( s.original == null ) {
							System.clearProperty(key);
						} else {
							System.setProperty(key, s.original);
						}
					} else {
						// the scope opened last that is still open is back in force
						System.setProperty(key, (String)s.open.get(s.open.size()-1)[0]);
					}
				}
				if( tracked ) {
					mine.get().remove(this);
				}
			}
		};
		if( tracked ) {
			mine.get().add(ret);
		}
		return ret;
	}

	/** Closes every scope this thread opened and did not close. */
	public static void closeAll() {
		for(Scope s : new ArrayList<>(mine.get())) {
			s.close();
		}
		mine.remove();
	}

	@Override
	public void afterEach(ExtensionContext context) {
		closeAll();
	}
}
