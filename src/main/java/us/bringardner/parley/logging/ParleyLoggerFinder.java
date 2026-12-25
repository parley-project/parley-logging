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

import java.lang.System.Logger.Level;
import java.util.ArrayList;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;


/**
 * The System.LoggerFinder that makes {@link ParleyLogger} the JVM's System.Logger. The JDK finds it
 * (META-INF/services) when it is on the application's class path or module path, through the system
 * class loader; a copy in a web application's WEB-INF/lib is not seen.
 * <p>
 * Only applications include parley-logging, never library code: a provider takes over all
 * System.Logger output in its JVM, and with two providers the first on the class path wins.
 * <p>
 * Levels: no application has to set one. A logger's level is the nearest {@value #PROPERTY_LOG_LEVEL}
 * system property that covers its name ({@code parley.log.level.pop3.server.Pop3Server}, then
 * {@code parley.log.level.pop3.server}, {@code parley.log.level.pop3}, then {@code parley.log.level}; a name
 * under {@code us.bringardner.parley.} or {@code us.bringardner.} is looked up without that prefix, other names
 * as they are, so {@code parley.log.level.javax.management} sets JMX's), and {@link #DEFAULT_LEVEL} (WARN)
 * when none is set, so the JDK's and libraries' DEBUG and TRACE messages don't flood the log.
 * <ul>
 * <li>A logger named under {@code us.bringardner.} is Parley's: its settings are looked at each time a message
 * arrives, so one made after the logger (a server that loads its properties file when it starts)
 * counts.</li>
 * <li>Any other logger (the JDK's own, JMX's, HttpClient's ...) is made once per name; its settings are read then.</li>
 * </ul>
 * Levels come only from these settings; a logger has no setLevel.
 * A level is strict, as in Log4j: NONE (OFF) lets nothing through, not even ERROR.
 */
public class ParleyLoggerFinder extends System.LoggerFinder {

	/** The system property (and the start of the names) that set a logger's level, see the class description */
	public static final String PROPERTY_LOG_LEVEL = "parley.log.level";

	/** The loggers named under this are Parley's: their settings are looked at each time. */
	public static final String PARLEY_PREFIX = "us.bringardner.";

	private static final String PARLEY_PACKAGE = "us.bringardner.parley.";

	/**
	 * The level of a logger when no {@value #PROPERTY_LOG_LEVEL} system property covers its name.
	 * @since 2.0.0
	 */
	public static final Level DEFAULT_LEVEL = Level.WARNING;

	private final ConcurrentHashMap<String, ParleyLogger> loggers = new ConcurrentHashMap<>();

	@Override
	public System.Logger getLogger(String name, Module module) {
		String key = name == null ? "" : name;
		ParleyLogger ret = loggers.get(key);
		if( ret == null ) {
			//  Not computeIfAbsent: opening the log file may make the JDK ask for another logger
			ParleyLogger made = key.startsWith(PARLEY_PREFIX)
					? new ParleyNameLogger(key, settingKeys(key))
					: new ParleyLogger(key, levelFor(key));
			ret = loggers.putIfAbsent(key, made);
			if( ret == null ) {
				ret = made;
			}
		}
		return ret;
	}

	/**
	 * @param loggerName a logger's name (usually a class name)
	 * @return the system property that sets the level of the loggers of that name, for example
	 *         {@code parley.log.level.pop3.server.Pop3Server} for {@code us.bringardner.parley.pop3.server.Pop3Server};
	 *         a test sets and clears it to change a level
	 * @since 2.0.0
	 */
	public static String levelProperty(String loggerName) {
		String n = levelName(loggerName);
		return n.isEmpty() ? PROPERTY_LOG_LEVEL : PROPERTY_LOG_LEVEL + "." + n;
	}

	/**
	 * Convert a setting's value to a level (not case sensitive): the System.Logger.Level names (ALL, TRACE,
	 * DEBUG, INFO, WARNING, ERROR, OFF) and the names other logging frameworks use: NONE, WARN, SEVERE, FATAL,
	 * FINE (DEBUG), FINER and FINEST (TRACE).
	 *
	 * @param value        the value, or null
	 * @param defaultLevel returned when value is null, empty or invalid (an invalid value is reported to System.err)
	 * @return the level
	 */
	public static Level parseLevel(String value, Level defaultLevel) {
		if( value == null || value.trim().isEmpty() ) {
			return defaultLevel;
		}
		String tmp = value.trim().toUpperCase(Locale.ROOT);
		switch (tmp) {
		case "NONE":
			return Level.OFF;
		case "WARN":
			return Level.WARNING;
		case "SEVERE":
		case "FATAL":
			return Level.ERROR;
		case "FINE":
			return Level.DEBUG;
		case "FINER":
		case "FINEST":
			return Level.TRACE;
		default:
			try {
				return Level.valueOf(tmp);
			} catch (IllegalArgumentException e) {
				//  Not logged: the level is being worked out for a logger
				System.err.println("Invalid log level (" + value + "). Using " + defaultLevel);
				return defaultLevel;
			}
		}
	}

	/**
	 * @param name a logger's name
	 * @return the level a logger of that name lets through now: the nearest {@value #PROPERTY_LOG_LEVEL}
	 *         system property's level; {@link #DEFAULT_LEVEL} when none is set
	 */
	public static Level levelFor(String name) {
		return parseLevel(nearestSetting(settingKeys(name)), DEFAULT_LEVEL);
	}

	/**
	 * @param loggerName a logger's name (usually a class name), or null
	 * @return the name its level settings are looked up by: without {@code us.bringardner.parley.} (or
	 *         {@code us.bringardner.}), so {@code parley.log.level.pop3} sets every POP3 logger; other names as
	 *         they are; "" for none
	 */
	static String levelName(String loggerName) {
		if( loggerName == null ) {
			return "";
		}
		String n = loggerName.trim();
		if( n.startsWith(PARLEY_PACKAGE) ) {
			return n.substring(PARLEY_PACKAGE.length());
		}
		if( n.startsWith(PARLEY_PREFIX) ) {
			return n.substring(PARLEY_PREFIX.length());
		}
		return n;
	}

	/** The system properties that can set the level of a logger, the nearest first, parley.log.level last. */
	private static String[] settingKeys(String name) {
		ArrayList<String> ret = new ArrayList<>();
		String n = levelName(name);
		while( !n.isEmpty() ) {
			ret.add(PROPERTY_LOG_LEVEL + "." + n);
			int dot = n.lastIndexOf('.');
			n = dot < 0 ? "" : n.substring(0, dot);
		}
		ret.add(PROPERTY_LOG_LEVEL);
		return ret.toArray(new String[0]);
	}

	/** The value of the first of these system properties that is set (not empty); null for none. */
	private static String nearestSetting(String[] keys) {
		for(String key : keys) {
			String v = System.getProperty(key);
			if( v != null && !v.trim().isEmpty() ) {
				return v;
			}
		}
		return null;
	}

	/**
	 * A Parley logger (named under {@value #PARLEY_PREFIX}): its level is the nearest {@value #PROPERTY_LOG_LEVEL}
	 * system property's, looked at each time, and {@link #DEFAULT_LEVEL} when none is set.
	 */
	private static final class ParleyNameLogger extends ParleyLogger {
		private final String[] keys;

		ParleyNameLogger(String name, String[] keys) {
			super(name, Level.DEBUG);
			this.keys = keys;
		}

		@Override
		public Level getLevel() {
			return levelFor(keys);
		}

		@Override
		protected boolean levelAllows(Level target) {
			return allows(levelFor(keys), target);
		}

		private static Level levelFor(String[] keys) {
			return parseLevel(nearestSetting(keys), DEFAULT_LEVEL);
		}
	}
}
