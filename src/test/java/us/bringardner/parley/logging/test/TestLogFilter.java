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
package us.bringardner.parley.logging.test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.lang.System.Logger.Level;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import us.bringardner.parley.logging.LogFilter;
import us.bringardner.parley.logging.ParleyLogger;
import us.bringardner.parley.logging.ParleyLoggerFinder;
import us.bringardner.parley.logging.testing.QuietErr;

public class TestLogFilter {

	private final ByteArrayOutputStream written = new ByteArrayOutputStream();

	@AfterEach
	void removeFilter() {
		ParleyLogger.setFilter(null);
	}

	private ParleyLogger to(ParleyLogger ret) {
		PrintStream out = new PrintStream(written, true);
		ret.setOut(out);
		ret.setErr(out);
		return ret;
	}

	/** Gives messages that start "[Ftp-" everything, and messages that start "[Smtp-" errors only */
	private static final LogFilter BY_SERVER = new LogFilter() {
		@Override
		public boolean mightWrite(Level level, String logger) {
			return true;
		}

		@Override
		public Boolean decide(Level level, String logger, String thread, String message) {
			if (message.startsWith("[Ftp-")) {
				return Boolean.TRUE;
			}
			return message.startsWith("[Smtp-") ? level == Level.ERROR : null;
		}
	};

	@Test
	public void turnsSomeEntriesUpAndOthersDown() {
		ParleyLogger log = to(new ParleyLogger("x", Level.WARNING));
		ParleyLogger.setFilter(BY_SERVER);
		assertTrue(log.isLoggable(Level.DEBUG));
		log.log(Level.DEBUG, "[Ftp-1] ftp debug");
		log.log(Level.WARNING, "[Smtp-1] smtp warning");
		log.log(Level.ERROR, "[Smtp-1] smtp error", new Exception());
		log.log(Level.DEBUG, "other debug");
		log.log(Level.WARNING, "other warning {0}", "formatted");
		String text = written.toString();
		assertTrue(text.contains("ftp debug"));
		assertFalse(text.contains("smtp warning"));
		assertTrue(text.contains("smtp error"));
		assertFalse(text.contains("other debug"));
		assertTrue(text.contains("other warning formatted"));
		ParleyLogger.setFilter(null);
		assertFalse(log.isLoggable(Level.DEBUG));
	}

	@Test
	public void reachesTheFindersParleyLoggers() {
		ParleyLogger log = to((ParleyLogger) new ParleyLoggerFinder().getLogger("us.bringardner.parley.filtertest.A", null));
		ParleyLogger.setFilter(BY_SERVER);
		log.log(Level.DEBUG, "[Ftp-1] from a named logger");
		assertTrue(written.toString().contains("from a named logger"));
	}

	@Test
	public void aFilterThatFailsLeavesItToTheLevelsAndIsReportedOnce() {
		ParleyLogger log = to(new ParleyLogger("x", Level.WARNING));
		String reported;
		try (QuietErr quiet = new QuietErr()) {
			ParleyLogger.setFilter(new LogFilter() {
				@Override
				public boolean mightWrite(Level level, String logger) {
					throw new IllegalStateException("bad filter");
				}

				@Override
				public Boolean decide(Level level, String logger, String thread, String message) {
					throw new IllegalStateException("bad filter");
				}
			});
			log.log(Level.DEBUG, "debug");
			log.log(Level.WARNING, "warning");
			reported = quiet.text();
		}
		assertTrue(written.toString().contains("warning"));
		assertFalse(written.toString().contains("debug"));
		assertEquals(reported.indexOf("bad filter"), reported.lastIndexOf("bad filter"));
		assertTrue(reported.contains("bad filter"));
	}
}
