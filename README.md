# parley-logging

Parley's own log writer, for **applications**: `ParleyLogger`, which writes one line an entry to
`System.out`, `System.err` or a log file (rotated by size), and `ParleyLoggerFinder`, the
`System.LoggerFinder` that makes it the JVM's `System.Logger`.

- Java 11 or later
- Its only dependency is parley-json-api (which has none itself), for writing the JSON form; it compiles and runs without parley-core or any other Parley module and needs no JSON implementation at run time
- Apache License 2.0

Parley's libraries log through parley-core's `BaseObject`, which can write to the JDK's `System.Logger`
(parley-core's `SystemLogger`), as can the JDK and other libraries: the application decides what
writes the messages. An application that includes parley-logging gets
`ParleyLogger`; one that includes another provider (log4j's `log4j-jpl`, SLF4J's
`slf4j-jdk-platform-logging`) gets that; one with none gets java.util.logging.

**Only applications include it, never library code**: a provider takes over all `System.Logger`
output in its JVM, and with two providers the first on the class path wins. The JDK finds a provider
through the system class loader (the class path or module path): a copy in a web application's
`WEB-INF/lib` is not used.

## Getting started

```xml
<dependency>
    <groupId>us.bringardner.parley</groupId>
    <artifactId>parley-logging</artifactId>
    <version>2.0.0-SNAPSHOT</version>
</dependency>
```

Nothing else is needed: `META-INF/services/java.lang.System$LoggerFinder` installs it.

## Levels

No application has to set a level: when no `parley.log.level` system property covers a logger's
name, the logger lets `WARN` and `ERROR` through.

A logger's level is the nearest `parley.log.level` system property that covers its name, `WARN` when
none does. A name under `us.bringardner.parley.` (or `us.bringardner.`) is looked up without that
prefix, so `parley.log.level.pop3` sets every POP3 logger (`parley.log.level.pop3.server.Pop3Server`,
then `parley.log.level.pop3.server`, `parley.log.level.pop3`, then `parley.log.level`); any other name
is used as it is (`parley.log.level.javax.management`, then `parley.log.level.javax`, then
`parley.log.level`), so the JDK's and libraries' DEBUG and TRACE messages don't flood the log.

- A logger named under `us.bringardner.` is Parley's: its settings are looked at each time a message
  arrives, so one made after the logger (a server that loads its properties file when it
  starts) counts.
- Any other logger (the JDK's, JMX's, HttpClient's) is made once per name and reads its settings then.

Levels come only from these settings (a `LogFilter`, below, can decide otherwise): a logger has no `setLevel`. A level is strict, as in Log4j:
`OFF` (or `NONE`) lets nothing through, not even `ERROR`. The values are the `System.Logger.Level` names
(`ALL`, `TRACE`, `DEBUG`, `INFO`, `WARNING`, `ERROR`, `OFF`); `NONE`, `WARN`, `SEVERE`, `FATAL`, `FINE`,
`FINER` and `FINEST` are accepted too. `TRACE` is finer than `DEBUG`.

The logger's level is the only one a `System.Logger` knows. To see a Parley object's INFO or DEBUG
messages when it logs through `System.Logger`, set a `parley.log.level` system property that covers
it (`-Dparley.log.level.pop3=DEBUG`).

## Settings

System properties, read when a logger is made:

| Property | Meaning |
|---|---|
| `parley.log.file` | A file to append to, or `System.out` (the default) or `System.err`. Loggers that name the same file share it. |
| `parley.log.fileMaxSize` | Start a new log file when it would grow past this size: bytes, or with a `K`, `M` or `G` suffix (`10M`). The old file is renamed `<file>.1` (the previous `.1` becomes `.2` and so on). The default is no limit. |
| `parley.log.fileCount` | How many old log files to keep, 5 by default. With 0 the log file is started again from empty. |
| `parley.log.format` | `text` (the default) or `json`: one JSON object on a line for each entry (see JSON entries below). |
| `parley.log.flushInterval` | The time between writes to the log file, a duration (`500ms`). The default is 0: every entry is written as soon as it is logged. With a value (100ms to 1s is typical) entries are collected and written together, which is about ten times cheaper for a busy logger. The last entries (up to that long) are lost if the JVM is killed; they are written at a normal exit and by `ParleyLogger.closeLogFiles()`. |

Entries are `yyyy-MM-dd'T'HH:mm:ss.SSS+HH:MM [thread] LEVEL name - message`, then any stack trace,
written in one piece. The time is ISO 8601: the machine's local time with its offset from UTC
(`2026-11-11T06:52:03.123-05:00`), so logs from machines in different time zones sort and line up. Errors and entries with a stack trace go to the error stream (the file, when there is
one). A message with parameters is formatted with `java.text.MessageFormat`, as `System.Logger`
specifies.

The first logger to open a file decides its size limit. If writing to the log file fails (a full
disk, say), that is reported once on `System.err`, and again when writing works again. If another
program moves or deletes the log file (logrotate, say), a new one is started under the same name
within a second; a file emptied in place (`copytruncate`) is written to from its new end.
`ParleyLogger.closeLogFiles()` flushes and closes all log files so they can be moved (Windows won't
move an open file); the next entry opens the file again.

## Receiving entries

Code in the same JVM can get each entry as it is written, to show it in a page for instance:

```java
LogReceiver receiver = (time, level, logger, thread, message, error) -> entries.add(message);
ParleyLogger.addReceiver(receiver);
// ...
ParleyLogger.removeReceiver(receiver);
```

A receiver gets what every `ParleyLogger` writes, including loggers made after it was added. It only gets
what the levels let through. It is called on the thread that logs, so it has to be thread safe and quick.
What it logs itself is written but not passed back to it, and if it throws, the entry is still written and
the first failure is reported on `System.err`.

## Filtering entries

Levels go by a logger's name. A `LogFilter` can also go by the thread that logs or by the message, to turn
one server up while the others stay as they are:

```java
ParleyLogger.setFilter(new LogFilter() {
    public boolean mightWrite(System.Logger.Level level, String logger) {
        return Thread.currentThread().getName().startsWith("FtpServer");
    }
    public Boolean decide(System.Logger.Level level, String logger, String thread, String message) {
        return thread.startsWith("FtpServer") ? Boolean.TRUE : null; // null: the logger's level decides
    }
});
```

`decide` can also drop an entry the level lets through. There is one filter at a time; `setFilter(null)`
removes it. `mightWrite` is needed because `isLoggable` is asked before there is a message; while it says
true, messages are built that `decide` may then drop.

## JSON entries

With `-Dparley.log.format=json` every entry is one JSON object on one line, so a log store (Elastic,
Loki, CloudWatch and the like) can index its fields without parsing text, and a stack trace stays
inside its entry:

```json
{"@timestamp":"2026-11-11T14:20:03.512-05:00","log.level":"INFO","message":"Login succeeded for tony","ecs.version":"1.2.0","log.logger":"us.bringardner.parley.pop3.server.Pop3Server","process.thread.name":"Pop3Server-12"}
```

The field names are the [Elastic Common Schema](https://www.elastic.co/docs/reference/ecs/logging/intro)'s,
the ones the ECS encoders for Logback and Log4j write, so Parley's entries line up with other
systems' in the same store:

| Field | Value |
|---|---|
| `@timestamp` | The time, as in the text form: local time with its offset from UTC. |
| `log.level` | `ERROR`, `WARN`, `INFO`, `DEBUG` or `TRACE`. |
| `message` | The message. |
| `ecs.version` | The version of the schema the names are from. |
| `log.logger` | The logger's name (for a Parley object, its class). |
| `process.thread.name` | The thread that logged. |
| `error.type`, `error.message`, `error.stack_trace` | An exception's class, its message (when it has one) and its stack trace, when the entry has an exception. |

Every value is a string, and the fields are always in this order. The layout is fixed: an
application that needs other fields or another layout can put Logback or Log4j behind `System.Logger`
in place of parley-logging. A session ID that a Parley object puts in front of its message
(`[Pop3Server-4127] ...`) stays in the message text; there is no field for it, and parley-logging does not
parse it out.

## Building and testing

```bash
mvn verify
```

### Logger benchmark

`LoggerBenchmark` (in `src/test/java`, package `us.bringardner.parley.logging.benchmark`) is a
[JMH](https://github.com/openjdk/jmh) benchmark of what Parley logging costs. It compares:

1. `ParleyLogger`: a `ParleyLogger` called directly, as the `System.Logger` it is.
2. `JavaUtilLogging`, `Log4j`, `Logback`: `java.util.logging`, Log4j 2 and Logback (through SLF4J)
   called directly.
3. `SystemLoggerToParleyLogger`: the JDK's `System.Logger` with a `ParleyLogger` behind it and
   `parley.log.level=INFO`. This is what an application that includes parley-logging does.
4. `SystemLoggerToLog4j`, `SystemLoggerToLogback`, `SystemLoggerToJavaUtilLogging` (the `Via...Benchmark`
   classes): the same `System.Logger` calls with Log4j 2 (its `log4j-jpl` bridge), Logback (SLF4J's
   `slf4j-jdk-platform-logging` bridge) or `java.util.logging` (the JDK's own, when there is no
   provider) behind `System.Logger`: what logging costs in an application that uses that
   logging system.
5. `SystemLoggerNoLevelSet` (`NoLevelSetBenchmark`): `System.Logger` and `ParleyLogger` again with
   no `parley.log.level` set, where the logger holds DEBUG and INFO back and looks at the settings
   for each such message. Only the level check and the debug calls are measured.

It measures level checks, debug calls when debug is off (with a constant message, a concatenated one
and a `Supplier`), info written to a file from one thread and from four, and warn with a stack
trace, every entry written to the file as soon as it is logged. `BatchedLoggerBenchmark` measures the
file-writing cases again with entries collected and written together: `ParleyLogger` with
`parley.log.flushInterval=500ms`, `java.util.logging` with a `FileHandler` that writes every
500 ms (`java.util.logging` has no setting for it), and Log4j and Logback with `immediateFlush` off
(each writes when its 8 KB buffer is full).

A JVM has one `System.Logger` provider, the first the JDK finds, so each benchmark class runs in
JVMs with the provider it needs: the benchmark profile keeps every provider's service file off the
class path (parley-logging's own too) and adds the right one to those JVMs' boot class path
(`target/benchmark/finders`). Log4j, Logback, SLF4J and the two bridges are used by the benchmark
only: Log4j and Logback are test dependencies, and the bridges are unpacked by the benchmark
profile. Run them all with

```bash
mvn -Pbenchmark test
```

It takes about 25 minutes. The benchmark profile builds in `target/benchmark` (apart from Eclipse's
classes) and runs the benchmarks in place of the unit tests; normal builds don't run it. After JMH's
own table it prints how the loggers compare, also saved to `target/benchmark/relative.txt`:

1. Every entry written at once: for each benchmark the fastest logger is 1.00, the others multiples of its time.
2. Batched: the same, among the batched loggers.
3. Batched against every entry written at once: each logger's batched time divided by its own unbatched
   time (0.25 is four times faster batched).

JMH options go in `-Djmh.args` (they replace the default, which also writes
`target/benchmark/logger-benchmark.json`). For example:

```bash
# 3 JVMs per benchmark, for steadier results with an error margin
mvn -Pbenchmark test -Djmh.args="-f 3"
# only the info benchmarks of LoggerBenchmark, 8 threads, two of its loggers
mvn -Pbenchmark test -Djmh.args="\.LoggerBenchmark.info -t 8 -p loggerType=ParleyLogger,Logback"
# only the classes with another logging system behind System.Logger
mvn -Pbenchmark test -Djmh.args="Via"
# JMH's own help
mvn -Pbenchmark test -Djmh.args="-h"
```

Run it from the project folder: the JVMs find their provider's service file by a path relative to
it. `-p loggerType=...` sets the logger of every class that runs, and a class whose JVMs have another
provider than that logger needs fails with a message saying so, so name the class as well (as above).

Results are for comparing loggers, or one version against another, on the same machine and JDK.
Differences under a nanosecond (the debug benchmarks) are within noise unless they hold up with `-f 3`.

## License

Apache License 2.0.

## Tests

parley-logging's test jar (`type` `test-jar`, test scope) holds `TestLogLevels`, for the tests of
modules that log through ParleyLogger. `TestLogLevels.set(loggerName, level)` sets the level setting
for a logger name and returns a `Scope` that puts it back when closed. Register `TestLogLevels` as a JUnit
extension (`META-INF/services/org.junit.jupiter.api.extension.Extension` with
`junit.jupiter.extensions.autodetection.enabled=true`, or `@ExtendWith`) and whatever a test did not
close goes back after the test. Levels are system properties, so they are shared by the JVM: the helper keeps
a count per setting and puts the original back only when the last test that changed it is done, so tests that
run in parallel do not undo each other.

`QuietErr` (same jar) keeps what a test expects on `System.err` out of the output (a server that refuses to
start writes its problems there as well as in the log): `try (QuietErr quiet = new QuietErr()) { ... }`;
`quiet.text()` is what was written.

For a test whose whole point is an error case, put `@ErrorsExpected` (same jar) on the method or class: nothing is
logged and nothing reaches `System.err` while it runs, and both are put back after it. No registration is needed.
A test that turns a level on on purpose, to run the code that logs at it, can add `stdout = true` (`@ErrorsExpected(stdout = true)`)
to keep `System.out`, where ParleyLogger writes, quiet as well.

`LogCapture` (same jar) collects what is logged while a test runs, for a test that checks a log line: `try (LogCapture c = new LogCapture()) { ... c.first("text") }`
gives "LEVEL message". It takes `System.out` (where ParleyLogger writes) and lets INFO through while it is open.
