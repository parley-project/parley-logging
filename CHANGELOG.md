# Changelog

## parley-logging 2.0.0 (unreleased)

### Changed (2026-12-31: the rolling log file can be used by others)

- `ParleyLogger.LogFileStream`, the log file that is renamed when it grows too large, is public, with its
  constructor and `ParleyLogger.parseSize`.
### Added (2026-12-25: log receivers)

- **`LogFilter`**, set with `ParleyLogger.setFilter`, decides which entries are written by the thread and message
  as well as the logger name, so one server's entries can be turned up or down. A subclass of `ParleyLogger` that
  changes the level overrides `levelAllows` (it was `isLoggable`).
- **`LogReceiver`**, added with `ParleyLogger.addReceiver`, gets the time, level, logger name, thread, message
  and exception of every entry any `ParleyLogger` writes.

### Changed (2026-12-05: parley-json-api)

- **The JSON form is written with `PlainJson.quote` from parley-json-api** instead of a copy of the escaping code here, so this module has one dependency, parley-json-api (no dependencies of its own, and no JSON implementation is needed at run time). Output is the same except that a backspace and a form feed are written as `\b` and `\f`, the DEL character (U+007F) is no longer escaped, and a lone surrogate is escaped as `\udxxx` (all valid JSON).

### Changed (2026-11-25: independent of parley-core)

- **No dependency on parley-core** (or any other Parley module): `LogLevel` and `LogContext`
  are in this module's package (`us.bringardner.parley.logging`), copies of parley-core's, the flush interval is read by a
  small private parser (`ms/s/m/h/d`, a bare number is milliseconds),
  and the level-name lookup is `ParleyLoggerFinder`'s own. `LogContext` here has its own thread-local: an ID
  set with parley-core's `LogContext` is not seen by this module's `labels.context` field.
- **A level setting is the level**: a logger under `us.bringardner.` gets the nearest `parley.log.level`
  system property's level (INFO means INFO), where it let everything through for `BaseObject` to
  restrict. `ParleyLoggerFinder.PROPERTY_LOG_LEVEL` is the property's name.
- The tests and the benchmark no longer use `BaseObject` or `LogHelper`; the benchmark's `BaseObject...`
  cases are `System.Logger...` ones (`SystemLoggerToParleyLogger` and so on).

### Added (2026-11-11: To-Do 19.8, JSON entries)

- **`parley.log.format=json`**: `ParleyLogger` writes each entry as one JSON object on a line, with
  the Elastic Common Schema's field names (`@timestamp`, `log.level`, `message`, `ecs.version`,
  `log.logger`, `process.thread.name`, and `error.type`, `error.message`, `error.stack_trace` for an
  exception), so a log store can index the fields without parsing text. The thread's `LogContext`
  ID (a session or queue ID) is a field of its own, `labels.context`, taken out of the message
  text. `text`, the default, is unchanged. No new dependency. See the README.

### Added (2026-11-11: To-Do 19.4, the logger benchmark)

- **Logger benchmark** (`mvn -Pbenchmark test`, JMH, test code only): parley-core's benchmark of the
  `ILogger` implementations, brought up to date for logging through `System.Logger`. It compares a
  `ParleyLogger` called directly, a Parley object logging through `BaseObject` and `System.Logger`
  to a `ParleyLogger`, and `java.util.logging`, Log4j 2 and Logback called directly (test
  dependencies only), every entry written at once and batched; a Parley object with Log4j,
  Logback or `java.util.logging` behind `System.Logger` (their bridges, in JVMs of their own);
  and what a debug call costs when no `parley.log.level` is set. See the README.

### Changed (2026-11-11: To-Do 19.5, no application sets a level)

- **`WARN` is every logger's default, Parley's included**: a logger named under `us.bringardner.`
  lets everything through only when a `parley.log.level` system property covers its name (BaseObject
  has decided with it). When none does it lets `WARN` and `ERROR` through, where it let everything
  through before, so an application no longer sets `parley.log.level` at startup to keep DEBUG and
  INFO out. A setting made after the logger was made counts. `ParleyLogger.setLevel` wins.
- A level set only with `BaseObject.setLogLevel`, or a `parley.log.level` only in an object's own
  configuration, no longer shows INFO or DEBUG by itself: the logger holds them back until a
  `parley.log.level` system property covers the object's logger.
- `ParleyLoggerFinder.DEFAULT_LEVEL` is the default; it replaces `DEFAULT_OTHER_LEVEL`, which is removed.

### Changed (2026-11-11: To-Do 19.6)

- **ISO 8601 time stamp**: an entry starts with `yyyy-MM-dd'T'HH:mm:ss.SSS+HH:MM`, the local time with
  its offset from UTC (`2026-11-11T06:52:03.123-05:00`), in place of `MM-dd-yyyy HH:mm:ss.SSS` with no
  zone.

### Added (2026-11-10: To-Do 19.5)

- **New module**: `ParleyLogger` moved here from parley-core (package `us.bringardner.parley.logging`).
  It is now a `System.Logger` and no longer extends `BaseObject`, so it can't log into itself; its
  settings (`parley.log.file`, `parley.log.fileMaxSize`, `parley.log.fileCount`,
  `parley.log.flushInterval`) are system properties.
- **`ParleyLoggerFinder`**: the `System.LoggerFinder` that makes `ParleyLogger` the JVM's
  `System.Logger`. Loggers under `us.bringardner.` let everything through (BaseObject has decided);
  any other logger uses the nearest `parley.log.level` system property, `WARN` when none is set.
