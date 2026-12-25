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

/**
 * Gets every entry a {@link ParleyLogger} writes, as it is written: to show a log in a page, say. Add one with
 * {@link ParleyLogger#addReceiver(LogReceiver)}.
 * <p>
 * It gets the parts of an entry, not the written line, whatever {@code parley.log.format} and
 * {@code parley.log.file} say. It only gets what a logger lets through: it changes no level.
 * <p>
 * It is called on the thread that logs, and several threads may call it at once, so it has to be thread safe
 * and quick. What it logs itself is written as usual and is not passed to any receiver.
 */
@FunctionalInterface
public interface LogReceiver {

	/**
	 * One entry.
	 *
	 * @param time    when, in milliseconds since 1970 (UTC)
	 * @param level   the entry's level
	 * @param logger  the logger's name
	 * @param thread  the name of the thread that logged
	 * @param message the message, or null
	 * @param error   the exception logged with it, or null
	 */
	void receive(long time, System.Logger.Level level, String logger, String thread, String message, Throwable error);
}
