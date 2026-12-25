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
 * Decides which entries {@link ParleyLogger}s write, by more than the logger's name: by the thread that logs, or
 * by what the message says. Set one with {@link ParleyLogger#setFilter(LogFilter)}. It can let through an entry
 * the logger's level would drop, and drop one the level would let through.
 * <p>
 * It is asked twice, because {@link System.Logger#isLoggable} is asked before there is a message:
 * {@link #mightWrite} first, then {@link #decide} with the whole entry. It is called on the thread that logs, and
 * several threads may call it at once, so it has to be thread safe and quick. What it logs itself is decided by
 * the levels alone.
 */
public interface LogFilter {

	/**
	 * Could this thread's entry at this level be written, although the logger's level does not let it through?
	 * Saying true only means its message is built and {@link #decide} is asked.
	 *
	 * @param level  the entry's level
	 * @param logger the logger's name
	 * @return true if {@link #decide} may want it
	 */
	boolean mightWrite(System.Logger.Level level, String logger);

	/**
	 * @param level   the entry's level
	 * @param logger  the logger's name
	 * @param thread  the name of the thread that logs
	 * @param message the message, or null
	 * @return TRUE to write the entry, FALSE to drop it, null to leave it to the logger's level
	 */
	Boolean decide(System.Logger.Level level, String logger, String thread, String message);
}
