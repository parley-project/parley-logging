/**
 * Copyright 1998-2026 Tony Bringardner
 *
 *   Licensed under the Apache License, Version 2.0 (the "License");
 *   you may not use this file except in compliance with the License.
 *   You may obtain a copy of the License at
 *
 *       http://www.apache.org/licenses/LICENSE-2.0
 *
 *   Unless required by applicable law or agreed to in writing, software
 *   distributed under the License is distributed on an "AS IS" BASIS,
 *   WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *   See the License for the specific language governing permissions and
 *   limitations under the License.
 *
 *	@author Tony Bringardner
 */
package us.bringardner.parley.logging;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.text.MessageFormat;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.MissingResourceException;
import java.util.Objects;
import java.util.ResourceBundle;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import us.bringardner.parley.json.PlainJson;


/**
 * Parley's own log writer: a {@link System.Logger} that writes one line an entry
 * ({@code yyyy-MM-dd'T'HH:mm:ss.SSS+HH:MM [thread] LEVEL name - message}, then any stack trace) to System.out,
 * System.err or a log file. {@link ParleyLoggerFinder} makes it the JVM's System.Logger, so that
 * everything that logs through System.Logger (the JDK, libraries, an application) is written here.
 * <p>
 * A {@link LogFilter} set with {@link #setFilter(LogFilter)} decides which entries are written by more than the
 * logger's name.
 * <p>
 * A {@link LogReceiver} added with {@link #addReceiver(LogReceiver)} also gets every entry that is written.
 * <p>
 * With {@value #PROPERTY_LOG_FORMAT} set to json, an entry is one JSON object on a line instead
 * (see {@link #PROPERTY_LOG_FORMAT}), for a log store that indexes fields.
 * <p>
 * It logs nothing of its own into the logging system, so it never logs into itself. Its settings are system properties, read when
 * the logger is made: {@value #PROPERTY_LOG_FILE}, {@value #PROPERTY_LOG_FILE_MAX_SIZE},
 * {@value #PROPERTY_LOG_FILE_COUNT}, {@value #PROPERTY_LOG_FLUSH_INTERVAL} and {@value #PROPERTY_LOG_FORMAT}.
 */
public class ParleyLogger implements System.Logger {

	/** A file to append to, or System.out (the default) or System.err. */
	public static final String PROPERTY_LOG_FILE = "parley.log.file";
	/**
	 * When the log file would grow past this size it is renamed (to logFile.1, the old logFile.1 to logFile.2 ...)
	 * and a new one is started. Bytes, or with a K, M or G suffix ("10M"). The default (0) is no limit.
	 */
	public static final String PROPERTY_LOG_FILE_MAX_SIZE = "parley.log.fileMaxSize";
	/**
	 * How many old log files are kept when {@link #PROPERTY_LOG_FILE_MAX_SIZE} is set, the default is
	 * {@link #DEFAULT_LOG_FILE_COUNT}. With 0 the log file is started again from empty.
	 */
	public static final String PROPERTY_LOG_FILE_COUNT = "parley.log.fileCount";
	public static final int DEFAULT_LOG_FILE_COUNT = 5;
	/**
	 * The time between flushes of a log file, a duration ({@code 500ms}, {@code 1s}). By default (0) every
	 * entry is written to the file as soon as it is logged. With a value (100ms to 1s is typical) entries
	 * are collected and written together, which is several times cheaper for a busy logger; the cost is
	 * that the last entries (up to this long) are lost if the JVM is killed. They are written at a normal exit and
	 * by {@link #closeLogFiles()}. Like the maximum size, the first logger to open a file decides it.
	 */
	public static final String PROPERTY_LOG_FLUSH_INTERVAL = "parley.log.flushInterval";

	/**
	 * How an entry is written: {@value #FORMAT_TEXT} (the default), one line of text, or
	 * {@value #FORMAT_JSON}, one JSON object on a line, so a log store can index its fields without
	 * parsing text. The JSON fields have the Elastic Common Schema's names, in this order:
	 * <ol>
	 * <li>{@code @timestamp}: the time, as in the text form (2026-11-11T06:52:03.123-05:00).</li>
	 * <li>{@code log.level}: ERROR, WARN, INFO, DEBUG or TRACE.</li>
	 * <li>{@code message}: the message.</li>
	 * <li>{@code ecs.version}: {@value #ECS_VERSION}.</li>
	 * <li>{@code log.logger}: the logger's name.</li>
	 * <li>{@code process.thread.name}: the thread that logged.</li>
	 * <li>{@code error.type}, {@code error.message} and {@code error.stack_trace}: an exception's class,
	 *     message (when it has one) and stack trace, when the entry has an exception.</li>
	 * </ol>
	 * @since 2.0.0
	 */
	public static final String PROPERTY_LOG_FORMAT = "parley.log.format";
	public static final String FORMAT_TEXT = "text";
	public static final String FORMAT_JSON = "json";
	/** The version of the Elastic Common Schema the JSON field names are from. */
	public static final String ECS_VERSION = "1.2.0";

	//  DateTimeFormatter is immutable and thread safe, so no locking is required.
	private static final DateTimeFormatter SECOND_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");
	//  "xxx" is the offset from UTC as +HH:MM (+00:00 for UTC)
	private static final DateTimeFormatter OFFSET_FORMAT = DateTimeFormatter.ofPattern("xxx");

	/**
	 * The date, time and offset from UTC for one second, so only the milliseconds are worked out for
	 * each entry. The offset is worked out for each second, so it follows daylight saving time.
	 */
	private static final class Stamp {
		final long second;
		/** "yyyy-MM-dd'T'HH:mm:ss" */
		final String text;
		/** "+HH:MM" */
		final String offset;

		Stamp(long second) {
			this.second = second;
			ZonedDateTime time = ZonedDateTime.ofInstant(Instant.ofEpochSecond(second), ZoneId.systemDefault());
			this.text = SECOND_FORMAT.format(time);
			this.offset = OFFSET_FORMAT.format(time);
		}
	}

	private static volatile Stamp stamp = new Stamp(0);

	/**
	 * Appends the time in ISO 8601 form, "yyyy-MM-dd'T'HH:mm:ss.SSS+HH:MM": the default time zone's
	 * local time with its offset from UTC (2026-11-11T06:52:03.123-05:00).
	 */
	static void appendTimestamp(StringBuilder out, long millis) {
		long second = Math.floorDiv(millis, 1000L);
		Stamp s = stamp;
		if( s.second != second ) {
			s = new Stamp(second);
			stamp = s;
		}
		int ms = (int) Math.floorMod(millis, 1000L);
		out.append(s.text).append('.');
		if( ms < 100 ) {
			out.append('0');
		}
		if( ms < 10 ) {
			out.append('0');
		}
		out.append(ms).append(s.offset);
	}


	private final String name;
	private final Level level;
	private volatile PrintStream _out;
	private volatile PrintStream _err;
	/** True when entries are written as JSON ({@link #PROPERTY_LOG_FORMAT}) */
	private final boolean json;

	/**
	 * A logger that lets everything through (DEBUG), writing where {@value #PROPERTY_LOG_FILE} says.
	 *
	 * @param name the logger's name
	 */
	public ParleyLogger(String name) {
		this(name, Level.DEBUG);
	}

	/**
	 * A logger with a fixed level. Levels come from configuration ({@value ParleyLoggerFinder#PROPERTY_LOG_LEVEL}),
	 * so the finder's loggers read it each time; this level is only for a logger that is made by code.
	 *
	 * @param name  the logger's name
	 * @param level the level it lets through: messages at that level and the levels with a higher severity;
	 *              OFF (or null) lets nothing through
	 */
	public ParleyLogger(String name, Level level) {
		this.name = name == null ? "" : name;
		this.level = level == null ? Level.OFF : level;
		this.json = parseFormat(System.getProperty(PROPERTY_LOG_FORMAT));
		String tmp = System.getProperty(PROPERTY_LOG_FILE);
		if( tmp != null ) {
			tmp = tmp.trim();
			if( tmp.equals("System.err") ) {
				_out = System.err;
				_err = System.err;
			} else if( !tmp.isEmpty() && !tmp.equals("System.out") ) {
				long maxSize = parseSize(System.getProperty(PROPERTY_LOG_FILE_MAX_SIZE));
				int count = parseCount(System.getProperty(PROPERTY_LOG_FILE_COUNT));
				int flushInterval = parseInterval(System.getProperty(PROPERTY_LOG_FLUSH_INTERVAL));
				PrintStream ps = openLogFile(tmp, maxSize, count, flushInterval);
				if( ps != null ) {
					_out = ps;
					_err = ps;
				}
			}
		}
	}

	//  Shared by every ParleyLogger, so a receiver also gets what loggers made later write
	private static final CopyOnWriteArrayList<LogReceiver> receivers = new CopyOnWriteArrayList<>();
	private static volatile LogFilter filter;
	private static volatile boolean filterFailed;
	//  Set while a thread is inside the filter, so what the filter logs is left to the levels
	private static final ThreadLocal<Boolean> filtering = new ThreadLocal<>();
	//  Set while a thread is inside the receivers, so what a receiver logs is not passed back to them
	private static final ThreadLocal<Boolean> receiving = new ThreadLocal<>();
	//  The receivers whose failure has been reported: each is reported once
	private static final Set<LogReceiver> failed = ConcurrentHashMap.newKeySet();

	/**
	 * Pass every entry that any ParleyLogger writes from now on to a receiver, as well as writing it.
	 * Adding a receiver that is already added does nothing.
	 *
	 * @param receiver gets the entries
	 */
	public static void addReceiver(LogReceiver receiver) {
		receivers.addIfAbsent(Objects.requireNonNull(receiver, "receiver"));
	}

	/**
	 * Stop passing entries to a receiver. A receiver that was not added is ignored.
	 *
	 * @param receiver one added with {@link #addReceiver(LogReceiver)}
	 */
	public static void removeReceiver(LogReceiver receiver) {
		receivers.remove(receiver);
		failed.remove(receiver);
	}

	/**
	 * Have a filter decide which entries every ParleyLogger writes, including loggers made later.
	 * There is one at a time.
	 *
	 * @param newFilter the filter, or null for the levels alone
	 */
	public static void setFilter(LogFilter newFilter) {
		filter = newFilter;
		filterFailed = false;
	}

	/** @return the filter, or null */
	public static LogFilter getFilter() {
		return filter;
	}

	/** @return the filter to ask on this thread, or null */
	private static LogFilter currentFilter() {
		LogFilter ret = filter;
		return ret == null || filtering.get() != null ? null : ret;
	}

	private boolean mightWrite(LogFilter f, Level target) {
		if( target == Level.OFF ) {
			return false;
		}
		filtering.set(Boolean.TRUE);
		try {
			return f.mightWrite(target, name);
		} catch (RuntimeException e) {
			filterFailed(e);
			return false;
		} finally {
			filtering.remove();
		}
	}

	/** @return true if an entry that the level or the filter may want is to be written */
	private boolean wanted(LogFilter f, Level target, String msg) {
		if( f == null ) {
			return true;
		}
		Boolean ret = null;
		if( target != Level.OFF ) {
			filtering.set(Boolean.TRUE);
			try {
				ret = f.decide(target, name, Thread.currentThread().getName(), msg);
			} catch (RuntimeException e) {
				filterFailed(e);
			} finally {
				filtering.remove();
			}
		}
		return ret != null ? ret.booleanValue() : levelAllows(target);
	}

	private static void filterFailed(RuntimeException e) {
		if( !filterFailed ) {
			filterFailed = true;
			System.err.println("ParleyLogger: the log filter failed ("+e+"). The levels decide.");
		}
	}

	private void deliver(Level level, String msg, Throwable error) {
		if( receivers.isEmpty() || receiving.get() != null ) {
			return;
		}
		receiving.set(Boolean.TRUE);
		try {
			long time = System.currentTimeMillis();
			String thread = Thread.currentThread().getName();
			for(LogReceiver receiver : receivers) {
				try {
					receiver.receive(time, level, name, thread, msg, error);
				} catch (RuntimeException e) {
					//  Logging must not fail because of a receiver
					if( failed.add(receiver) ) {
						System.err.println("ParleyLogger: a log receiver failed ("+e+"). Entries are still written.");
					}
				}
			}
		} finally {
			receiving.remove();
		}
	}

	@Override
	public String getName() {
		return name;
	}

	/**
	 * @return the level this logger lets through
	 */
	public Level getLevel() {
		return level;
	}

	public PrintStream getOut() {
		PrintStream ret = _out;
		return ret != null ? ret : System.out;
	}

	public void setOut(PrintStream out) {
		_out = out;
	}

	/**
	 * @return the stream used for entries that include a stack trace.
	 * Unless set, this is the same as getOut() so all entries stay in order in one place.
	 */
	public PrintStream getErr() {
		PrintStream ret = _err;
		return ret != null ? ret : getOut();
	}

	public void setErr(PrintStream err) {
		_err = err;
	}

	/**
	 * @param level the level a logger lets through
	 * @param message the level of a message
	 * @return true if a logger at level lets a message at that level through (OFF lets nothing through)
	 */
	public static boolean allows(Level level, Level message) {
		return level != Level.OFF && message != Level.OFF && message.getSeverity() >= level.getSeverity();
	}

	/** @return the name an entry shows for a level: ERROR, WARN, INFO, DEBUG or TRACE */
	static String levelName(Level level) {
		switch (level) {
		case ERROR:
			return "ERROR";
		case WARNING:
			return "WARN";
		case INFO:
			return "INFO";
		case DEBUG:
			return "DEBUG";
		default:
			return "TRACE";
		}
	}

	/**
	 * @return true if the level lets the entry through, or a {@link LogFilter} may want it
	 */
	@Override
	public boolean isLoggable(Level target) {
		if( levelAllows(target) ) {
			return true;
		}
		LogFilter f = currentFilter();
		return f != null && mightWrite(f, target);
	}

	/**
	 * @param target an entry's level
	 * @return true if this logger's level lets it through, whatever a filter says
	 */
	protected boolean levelAllows(Level target) {
		return allows(level, target);
	}

	@Override
	public void log(Level target, ResourceBundle bundle, String msg, Throwable error) {
		//  One read of the filter, so the two questions go to the same one
		LogFilter f = currentFilter();
		if( levelAllows(target) || (f != null && mightWrite(f, target)) ) {
			Level l = target;
			String text = localize(bundle, msg);
			if( !wanted(f, l, text) ) {
				return;
			}
			if( error == null ) {
				logMessage(l, text, l == Level.ERROR ? getErr() : getOut());
			} else {
				logMessage(l, text, error, getErr());
			}
			deliver(l, text, error);
		}
	}

	@Override
	public void log(Level target, ResourceBundle bundle, String format, Object... params) {
		LogFilter f = currentFilter();
		if( levelAllows(target) || (f != null && mightWrite(f, target)) ) {
			Level l = target;
			String text = localize(bundle, format);
			if( params != null && params.length > 0 ) {
				try {
					text = new MessageFormat(text, Locale.getDefault(Locale.Category.FORMAT)).format(params);
				} catch (IllegalArgumentException e) {
					//  Not a valid pattern: the text as it is
				}
			}
			if( !wanted(f, l, text) ) {
				return;
			}
			logMessage(l, text, l == Level.ERROR ? getErr() : getOut());
			deliver(l, text, null);
		}
	}

	private static String localize(ResourceBundle bundle, String msg) {
		if( bundle != null && msg != null ) {
			try {
				return bundle.getString(msg);
			} catch (MissingResourceException | ClassCastException e) {
				//  Not in the bundle: the key is the message
			}
		}
		return msg;
	}

	/** @return true for json, false for text, nothing or an invalid value (which is reported to System.err) */
	private static boolean parseFormat(String value) {
		if( value == null || value.trim().isEmpty() ) {
			return false;
		}
		String tmp = value.trim();
		if( tmp.equalsIgnoreCase(FORMAT_JSON) ) {
			return true;
		}
		if( !tmp.equalsIgnoreCase(FORMAT_TEXT) ) {
			System.err.println("Invalid "+PROPERTY_LOG_FORMAT+" ("+value+"). Using "+FORMAT_TEXT);
		}
		return false;
	}

	private static int parseCount(String value) {
		if( value == null || value.trim().isEmpty() ) {
			return DEFAULT_LOG_FILE_COUNT;
		}
		try {
			return Integer.parseInt(value.trim());
		} catch (NumberFormatException e) {
			System.err.println("Invalid "+PROPERTY_LOG_FILE_COUNT+" ("+value+"). Using "+DEFAULT_LOG_FILE_COUNT);
			return DEFAULT_LOG_FILE_COUNT;
		}
	}

	private static int parseInterval(String value) {
		if( value == null || value.trim().isEmpty() ) {
			return 0;
		}
		try {
			return (int) Math.min(parseMillis(value), Integer.MAX_VALUE);
		} catch (IllegalArgumentException e) {
			System.err.println("Invalid "+PROPERTY_LOG_FLUSH_INTERVAL+" ("+value+"): "+e.getMessage()+". Every entry is written at once.");
			return 0;
		}
	}

	/**
	 * A time as Parley's settings write it: a whole number with {@code ms}, {@code s}, {@code m},
	 * {@code h} or {@code d} ({@code 250ms}, {@code 30s}); a number alone is milliseconds.
	 */
	private static long parseMillis(String value) {
		String v = value.trim();
		int end = 0;
		while( end < v.length() && Character.isDigit(v.charAt(end)) ) {
			end++;
		}
		if( end == 0 ) {
			throw new IllegalArgumentException("not a whole number with ms, s, m, h or d, e.g. 30s");
		}
		long scale;
		switch (v.substring(end).trim().toLowerCase(java.util.Locale.ROOT)) {
		case "":
		case "ms": scale = 1; break;
		case "s": scale = 1000L; break;
		case "m": scale = 60_000L; break;
		case "h": scale = 3_600_000L; break;
		case "d": scale = 86_400_000L; break;
		default: throw new IllegalArgumentException("unknown unit (use ms, s, m, h or d)");
		}
		try {
			return Math.multiplyExact(Long.parseLong(v.substring(0, end)), scale);
		} catch (NumberFormatException | ArithmeticException e) {
			throw new IllegalArgumentException("too long");
		}
	}

	/**
	 * The log file streams that are written by a timer ({@link #PROPERTY_LOG_FLUSH_INTERVAL}). They are plain
	 * PrintStreams: println of a PrintStream subclass takes a slower path (two writes and two locks).
	 */
	private static final java.util.Set<PrintStream> deferredFiles = ConcurrentHashMap.newKeySet();

	private static ScheduledExecutorService flusher;

	/** Flush this stream every interval milliseconds, and when the JVM exits. */
	private static synchronized void scheduleFlush(PrintStream ps, long interval) {
		if( flusher == null ) {
			flusher = Executors.newSingleThreadScheduledExecutor(r -> {
				Thread t = new Thread(r, "ParleyLogger-flush");
				t.setDaemon(true);
				return t;
			});
			Runtime.getRuntime().addShutdownHook(new Thread(() -> {
				for(PrintStream p : logFiles.values()) {
					p.flush();
				}
			}, "ParleyLogger-shutdown"));
		}
		flusher.scheduleWithFixedDelay(ps::flush, interval, interval, TimeUnit.MILLISECONDS);
	}

	//  One PrintStream per log file, shared by all ParleyLoggers, so the file is opened once (in append mode).
	private static final ConcurrentHashMap<String, PrintStream> logFiles = new ConcurrentHashMap<>();
	//  The file streams under those PrintStreams, for closeLogFiles()
	private static final ConcurrentHashMap<String, LogFileStream> logFileStreams = new ConcurrentHashMap<>();

	/**
	 * Flush every log file and close it, so another program can move or delete it (Windows doesn't allow
	 * that while the file is open). Logging can go on: a file is opened again by the next entry written to it.
	 * Call it, for example, before the files are archived, or when the application shuts down.
	 */
	public static void closeLogFiles() {
		for(PrintStream ps : logFiles.values()) {
			ps.flush();
		}
		for(LogFileStream stream : logFileStreams.values()) {
			stream.release();
		}
	}

	/**
	 * Open (or find) the stream for a log file. The first logger to open a file decides its maximum
	 * size and how many old files are kept; loggers that name the same file share the stream.
	 */
	private static PrintStream openLogFile(String fileName, long maxSize, int count, int flushInterval) {
		File file = new File(fileName).getAbsoluteFile();
		String key = file.getPath();
		try {
			key = file.getCanonicalPath();
		} catch (IOException e) {
			// use the absolute path
		}
		PrintStream ret = logFiles.get(key);
		if( ret == null ) {
			synchronized (logFiles) {
				ret = logFiles.get(key);
				if( ret == null ) {
					try {
						File dir = file.getParentFile();
						if( dir != null && !dir.exists() ) {
							dir.mkdirs();
						}
						//  Buffered, and flushed at the end of every log entry (autoflush), so an entry is
						//  written with one write instead of one per line of a stack trace. With a flush
						//  interval the entries are collected and a timer writes them.
						LogFileStream stream = new LogFileStream(file, maxSize, count);
						boolean deferred = flushInterval > 0;
						ret = new PrintStream(new BufferedOutputStream(stream, deferred ? 32768 : 8192), !deferred);
						if( deferred ) {
							deferredFiles.add(ret);
							scheduleFlush(ret, flushInterval);
						}
						logFileStreams.put(key, stream);
						logFiles.put(key, ret);
					} catch (IOException e) {
						System.err.println("Error opening log file "+file+ " e="+e+". Logging to System.out");
						ret = null;
					}
				}
			}
		}
		return ret;
	}

	/**
	 * @param value a size in bytes, or with a K, M or G suffix (an optional B after it is allowed: "10MB")
	 * @return the size in bytes, 0 for null, empty or invalid values
	 */
	public static long parseSize(String value) {
		if( value == null || value.trim().isEmpty() ) {
			return 0;
		}
		String tmp = value.trim().toUpperCase(Locale.ROOT);
		if( tmp.length() > 1 && tmp.endsWith("B") ) {
			tmp = tmp.substring(0, tmp.length()-1).trim();
		}
		long unit = 1;
		if( tmp.endsWith("K") ) {
			unit = 1024;
		} else if( tmp.endsWith("M") ) {
			unit = 1024*1024;
		} else if( tmp.endsWith("G") ) {
			unit = 1024L*1024*1024;
		}
		if( unit > 1 ) {
			tmp = tmp.substring(0, tmp.length()-1).trim();
		}
		try {
			long ret = Long.parseLong(tmp)*unit;
			if( ret >= 0 ) {
				return ret;
			}
		} catch (NumberFormatException e) {
		}
		System.err.println("Invalid "+PROPERTY_LOG_FILE_MAX_SIZE+" ("+value+"). The log file will not be rotated.");
		return 0;
	}

	/**
	 * Appends to a log file, starts a new one when it would grow past the maximum size, and reports
	 * write errors (a full disk, say) on System.err. PrintStream hides them, so before this, log
	 * entries could be lost without any sign.
	 * <p>
	 * At most once every {@link #CHECK_MILLIS} it also checks that the file is still there: if another
	 * program (logrotate, say) has moved or deleted it, a new file is started under the same name.
	 * Before, entries went on being written to the moved (or deleted) file, and the new one stayed empty.
	 */
	public static class LogFileStream extends OutputStream {
		/** How often (milliseconds) a write checks that the file hasn't been moved or deleted. */
		static final long CHECK_MILLIS = 1000;

		private final File file;
		private final long maxSize;
		private final int count;
		//  null when the file isn't open (see release()); the next write opens it
		private FileOutputStream out;
		private long size;
		//  The file system's identity of the open file (null where there isn't one, Windows for example)
		private Object fileKey;
		private long lastCheck;
		//  true from the first failed write until a write works again, so each failure is reported once
		private boolean failing;

		/**
		 * @param file    appended to; its folder must exist
		 * @param maxSize when a write would make the file larger than this it is renamed to file.1 and a new one
		 *                started; 0 for no limit
		 * @param count   how many old files are kept
		 * @throws IOException if the file can't be opened
		 */
		public LogFileStream(File file, long maxSize, int count) throws IOException {
			this.file = file;
			this.maxSize = maxSize;
			this.count = Math.max(count, 0);
			open();
		}

		private void open() throws IOException {
			out = new FileOutputStream(file, true);
			size = file.length();
			fileKey = fileKey();
			lastCheck = System.nanoTime();
		}

		private Object fileKey() {
			try {
				return Files.readAttributes(file.toPath(), BasicFileAttributes.class).fileKey();
			} catch (IOException | RuntimeException e) {
				return null;
			}
		}

		/**
		 * Start a new file if the open one has been moved or deleted (checked at most every CHECK_MILLIS).
		 * A file that was truncated in place (logrotate's copytruncate) is still written to, from its new end.
		 */
		private void checkFile() throws IOException {
			long now = System.nanoTime();
			if( now-lastCheck < CHECK_MILLIS*1_000_000L ) {
				return;
			}
			lastCheck = now;
			Object key = fileKey();
			if( key == null && !file.exists() ) {
				//  Deleted, or moved and not replaced
				reopen();
			} else if( key != null && fileKey != null && !key.equals(fileKey) ) {
				//  Moved, and a new file created under the name
				reopen();
			} else {
				long length = file.length();
				if( length < size ) {
					//  Truncated: count from the new size so rotation by size still works
					size = length;
				}
			}
		}

		private void reopen() throws IOException {
			try {
				out.close();
			} catch (IOException e) {
			}
			out = null;
			open();
		}

		/**
		 * Close the file (see {@link ParleyLogger#closeLogFiles()}); the next write opens it again.
		 */
		synchronized void release() {
			if( out != null ) {
				try {
					out.close();
				} catch (IOException e) {
				}
				out = null;
			}
		}

		@Override
		public synchronized void write(int b) throws IOException {
			write(new byte[] {(byte) b}, 0, 1);
		}

		@Override
		public synchronized void write(byte[] b, int off, int len) throws IOException {
			try {
				if( out == null ) {
					//  Closed by release()
					open();
				} else {
					checkFile();
				}
				if( maxSize > 0 && size > 0 && size+len > maxSize ) {
					rotate();
				}
				out.write(b, off, len);
				size += len;
				if( failing ) {
					failing = false;
					System.err.println("ParleyLogger: writing to "+file+" works again.");
				}
			} catch (IOException e) {
				if( !failing ) {
					failing = true;
					System.err.println("ParleyLogger: can't write to "+file+" ("+e+"). Log entries are being lost.");
				}
				throw e;
			}
		}

		/** file.1 is the newest old file, file.&lt;count&gt; the oldest */
		private File old(int i) {
			return new File(file.getPath()+"."+i);
		}

		private void rotate() throws IOException {
			try {
				out.close();
			} catch (IOException e) {
			}
			try {
				if( count > 0 ) {
					for(int i=count-1; i > 0; i-- ) {
						File from = old(i);
						if( from.exists() ) {
							Files.move(from.toPath(), old(i+1).toPath(), StandardCopyOption.REPLACE_EXISTING);
						}
					}
					Files.move(file.toPath(), old(1).toPath(), StandardCopyOption.REPLACE_EXISTING);
				} else {
					Files.delete(file.toPath());
				}
			} catch (IOException e) {
				System.err.println("ParleyLogger: can't start a new log file, still appending to "+file+" ("+e+")");
				open();
				//  Don't try again until the file has grown by another maxSize
				size = 0;
				return;
			}
			open();
		}

		@Override
		public synchronized void flush() throws IOException {
			if( out != null ) {
				out.flush();
			}
		}

		@Override
		public synchronized void close() throws IOException {
			if( out != null ) {
				out.close();
				out = null;
			}
		}
	}

	protected void logMessage(Level level, String msg, PrintStream out) {
		out.println(json ? formatJson(level, msg, null) : formatMessage(level, msg));
	}

	private void logMessage(Level level, String msg, Throwable error, PrintStream out) {
		if( json ) {
			//  The stack trace is inside the entry: one line, one print
			out.println(formatJson(level, msg, error));
			return;
		}
		String line = formatMessage(level, msg);
		//  One print, so the message and stack trace stay together when several threads are logging
		//  and a log file gets them in one write (printStackTrace writes and flushes every line).
		StringWriter text = new StringWriter();
		PrintWriter pw = new PrintWriter(text);
		pw.println(line);
		error.printStackTrace(pw);
		pw.flush();
		out.print(text.toString());
		if( !deferredFiles.contains(out) ) {
			out.flush();
		}
	}

	private String formatMessage(Level level, String msg) {
		String thread = Thread.currentThread().getName();
		String lvl = levelName(level);
		StringBuilder ret = new StringBuilder(40 + thread.length() + lvl.length() + name.length() + (msg == null ? 4 : msg.length()));
		appendTimestamp(ret, System.currentTimeMillis());
		return ret.append(" [").append(thread).append("] ").append(lvl).append(' ').append(name).append(" - ").append(msg).toString();
	}

	/**
	 * An entry as one JSON object ({@link #PROPERTY_LOG_FORMAT} lists the fields).
	 *
	 * @param error the entry's exception, or null
	 */
	private String formatJson(Level level, String msg, Throwable error) {
		String thread = Thread.currentThread().getName();
		String text = String.valueOf(msg);
		StringBuilder ret = new StringBuilder(160 + thread.length() + name.length() + text.length());
		ret.append("{\"@timestamp\":\"");
		appendTimestamp(ret, System.currentTimeMillis());
		ret.append("\",\"log.level\":\"").append(levelName(level)).append('"');
		appendJsonField(ret, "message", text);
		appendJsonField(ret, "ecs.version", ECS_VERSION);
		appendJsonField(ret, "log.logger", name);
		appendJsonField(ret, "process.thread.name", thread);
		if( error != null ) {
			appendJsonField(ret, "error.type", error.getClass().getName());
			String errorMessage = error.getMessage();
			if( errorMessage != null ) {
				appendJsonField(ret, "error.message", errorMessage);
			}
			StringWriter trace = new StringWriter();
			PrintWriter pw = new PrintWriter(trace);
			error.printStackTrace(pw);
			pw.flush();
			appendJsonField(ret, "error.stack_trace", trace.toString());
		}
		return ret.append('}').toString();
	}

	/** Appends ,"name":"value" (the name is one of ours and needs no escaping; a quote, a backslash and every control character in the value are escaped, so an entry is always one line). */
	private static void appendJsonField(StringBuilder out, String name, String value) {
		out.append(",\"").append(name).append("\":");
		PlainJson.quote(out, value);
	}
}
