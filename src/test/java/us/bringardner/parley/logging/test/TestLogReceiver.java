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
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.lang.System.Logger.Level;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import us.bringardner.parley.logging.LogReceiver;
import us.bringardner.parley.logging.ParleyLogger;
import us.bringardner.parley.logging.testing.QuietErr;

public class TestLogReceiver {

	/** A logger that writes to memory, so a test says nothing on the console */
	private static ParleyLogger logger(String name, ByteArrayOutputStream written) {
		ParleyLogger ret = new ParleyLogger(name, Level.INFO);
		PrintStream out = new PrintStream(written, true);
		ret.setOut(out);
		ret.setErr(out);
		return ret;
	}

	private static LogReceiver into(List<String> entries) {
		return (time, level, logger, thread, message, error) -> entries.add(level+" "+logger+" "+message);
	}

	@Test
	public void getsWhatAnyLoggerWritesUntilRemoved() {
		ByteArrayOutputStream written = new ByteArrayOutputStream();
		ParleyLogger before = logger("before", written);
		List<String> entries = new ArrayList<>();
		LogReceiver receiver = into(entries);
		ParleyLogger.addReceiver(receiver);
		ParleyLogger.addReceiver(receiver);
		try {
			before.log(Level.INFO, "one");
			before.log(Level.DEBUG, "below the level");
			logger("after", written).log(Level.WARNING, "two {0}", "parts");
		} finally {
			ParleyLogger.removeReceiver(receiver);
		}
		before.log(Level.INFO, "removed");
		assertEquals(List.of("INFO before one", "WARNING after two parts"), entries);
		assertTrue(written.toString().contains("removed"));
	}

	@Test
	public void getsTheTimeThreadAndException() {
		Exception thrown = new Exception("boom");
		List<Object> got = new ArrayList<>();
		LogReceiver receiver = (time, level, logger, thread, message, error) -> {
			got.add(time);
			got.add(thread);
			got.add(error);
		};
		long start = System.currentTimeMillis();
		ParleyLogger.addReceiver(receiver);
		try {
			logger("x", new ByteArrayOutputStream()).log(Level.ERROR, "failed", thrown);
		} finally {
			ParleyLogger.removeReceiver(receiver);
		}
		assertTrue((Long) got.get(0) >= start && (Long) got.get(0) <= System.currentTimeMillis());
		assertEquals(Thread.currentThread().getName(), got.get(1));
		assertSame(thrown, got.get(2));
	}

	@Test
	public void aReceiverThatFailsStopsNothingAndIsReportedOnce() {
		ByteArrayOutputStream written = new ByteArrayOutputStream();
		ParleyLogger log = logger("x", written);
		List<String> entries = new ArrayList<>();
		LogReceiver bad = (time, level, logger, thread, message, error) -> {
			throw new IllegalStateException("bad receiver");
		};
		LogReceiver good = into(entries);
		String reported;
		try (QuietErr quiet = new QuietErr()) {
			ParleyLogger.addReceiver(bad);
			ParleyLogger.addReceiver(good);
			try {
				log.log(Level.INFO, "one");
				log.log(Level.INFO, "two");
			} finally {
				ParleyLogger.removeReceiver(bad);
				ParleyLogger.removeReceiver(good);
			}
			reported = quiet.text();
		}
		assertEquals(2, entries.size());
		assertTrue(written.toString().contains("two"));
		assertEquals(reported.indexOf("bad receiver"), reported.lastIndexOf("bad receiver"));
		assertTrue(reported.contains("bad receiver"));
	}

	@Test
	public void whatAReceiverLogsIsWrittenButNotPassedBack() {
		ByteArrayOutputStream written = new ByteArrayOutputStream();
		ParleyLogger log = logger("x", written);
		List<String> entries = new ArrayList<>();
		LogReceiver receiver = (time, level, logger, thread, message, error) -> {
			entries.add(message);
			log.log(Level.INFO, "from the receiver");
		};
		ParleyLogger.addReceiver(receiver);
		try {
			log.log(Level.INFO, "one");
		} finally {
			ParleyLogger.removeReceiver(receiver);
		}
		assertEquals(List.of("one"), entries);
		assertTrue(written.toString().contains("from the receiver"));
	}
}
