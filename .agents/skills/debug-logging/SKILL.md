---
name: debug-logging
description: Use when asked to add logging, logs or logcat output to diagnose an issue, or after a first fix that did not use logging failed. Do not use on the first attempt at an issue unless logging was requested.
---

# Debug Logging

Temporary instrumentation for a bug that cannot be explained by reading the code: add logs, get a
real log from a device, find the failing condition, fix it, remove the logs.

| Situation                                                | Use this skill |
|----------------------------------------------------------|----------------|
| Logging, logs or logcat output was asked for             | Yes            |
| A first fix without logging was tried and did not help   | Yes            |
| First attempt at an issue, logging was not asked for     | No             |

## Rules

| Rule    | Requirement                                                                                 |
|---------|---------------------------------------------------------------------------------------------|
| API     | Call `FileLog.e(...)` directly                                                              |
| Guard   | Do not wrap temporary logs in `BuildVars.LOGS_ENABLED`; `FileLog` checks it itself          |
| Prefix  | Start every message with `[DebugLogging][<Feature>]` so the lines can be found and removed  |
| Volume  | Cover every plausible path: inputs, branch decisions, state, outputs, failure paths         |
| Context | Log enough values to tell the paths apart: ids, flags, indexes, counts, state names, nulls  |
| Privacy | The log file gets shared. Log identifiers and state, not message text, phone numbers, auth keys, tokens or passwords |
| Cleanup | Remove every temporary log once the fix is confirmed                                        |

## Workflow

1. Read the code and list the execution paths that could produce the bug.
2. Add `FileLog.e(...)` calls at:
    - method entry and exit;
    - branch decisions;
    - callbacks, listeners and other asynchronous boundaries;
    - caught exceptions and fallbacks.
3. Ask for a reproduction with logging enabled (see below) and for the resulting log: logcat output
   captured during the reproduction, or the log file from the device.
4. Reconstruct from the log which path ran and which condition failed. Do not diagnose from the
   instrumentation alone.
5. Fix the cause.
6. If the log does not settle it, add more targeted logs and repeat from step 3.
7. When the fix is confirmed, remove the temporary logs and search the touched files for
   `[DebugLogging]` to make sure none are left.

## Enabling logs

`FileLog.e(String)` returns at once unless `BuildVars.LOGS_ENABLED` is set. The flag mirrors
`ExteraConfig.getLogging()` and is off by default, so without it the reproduction produces an empty
log. To turn it on: Settings, tap the version line at the bottom twice, then "Enable Logs" in the
debug menu.

Log files are written to `Android/data/com.exteragram.messenger/files/logs/` on the device. `adb`
can read that directory without root.

## Reading the log

These lines are normal and are not the bug:

- `HOLE IN CHANNEL … will wait more time`, repeated for every update during the wait.
- `get file path cached null`, a cache hit that debug builds log.
- The same startup line repeated once per account.
- `Invalid resource ID 0x00000000.` in logcat, which comes from the platform.

A stuck UI with no errors in the log is usually a blocked thread, not a loop. `adb shell ps -T` shows
it: a thread in state `S` with no CPU time is waiting.

## Message style

```java
FileLog.e("[DebugLogging][FeatureName] methodName: state=" + state + ", id=" + id);
```

```kotlin
FileLog.e("[DebugLogging][FeatureName] methodName: state=$state, id=$id")
```

Name the method and the values. Messages such as `here` or `called` are useless in a long log.
