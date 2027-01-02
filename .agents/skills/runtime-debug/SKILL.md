---
name: runtime-debug
description: Use when a bug needs facts from a running app - a field's value, which branch ran, who called a method, with what arguments, in what order - and a device or emulator is connected over adb or has a remote debug session open. Reads state and traces Java methods in the live process with Tools/extera_debug.py, without a rebuild. Do not use for release-only or lite-flavor behavior, or when the app cannot be reached either way.
---

# Runtime Debug

`Tools/extera_debug.py` runs Python inside the running app and installs trace hooks on Java methods
through the plugin dev server. Nothing is rebuilt or reinstalled, and nobody has to reproduce the bug
by hand and send a log.

| Situation                                                            | Use                         |
|----------------------------------------------------------------------|-----------------------------|
| A value, a call order or a caller is unknown; a device is attached   | This skill                  |
| The device is not attached, but a remote session is open on it       | This skill, with `--remote` |
| No device and no remote session, or the bug is on someone else's phone | `debug-logging`           |
| `lite` flavor, or plugins safe mode is on                            | `debug-logging`             |
| The code path runs before the plugin engine starts (early app start) | `debug-logging`             |
| Retained objects, heap growth                                        | `memory-leaks`              |

## Transports

The same commands reach the app three ways. The command parser lives in the SDK
(`plugins-pysdk/src/extera_utils/debug_console.py`) and is shared by all of them.

| Transport            | How                                   | Needs                                                        |
|----------------------|---------------------------------------|--------------------------------------------------------------|
| adb (default)        | `extera_debug.py <command>`           | A device on adb                                              |
| Remote session       | `extera_debug.py --remote <command>`  | No adb. A `debug` build on screen with a remote session open |
| Terminal in the app  | Typed on the phone by a person        | Plugins -> Developer Mode -> "Debug Terminal"                |

`--in-app` runs a command over adb the way the terminal and the remote session run it; use it to
check that path, not for normal work.

### Remote session

For debugging while the phone is away from the computer. Commands travel as messages in the private
chat between the developer's account and their bot (`bot.token` in `local.properties`, the bot that
`Tools/send_build.py` uses, through the local Bot API container); the app answers with replies.

- The person opens it on the phone: floating terminal button -> menu -> "Remote Session", with the
  bot's username. It lasts 30 minutes, ends with the app process, and exists only in `debug` builds.
- Pairing is done once: terminal menu -> "Copy Pairing Key", saved as `debug.remote=<key>` in
  `local.properties`. Every command is signed with it; a refused command answers `rejected: ...`.
- "the app did not answer" means no session is open, it expired, or the app is not on screen: in the
  background its connection sleeps. Ask the person; the tool cannot open a session.
- A command is one Telegram message, at most 4096 characters. Long output and screenshots come back
  as files and are read through the Bot API container (`docker`).
- `tap`, `swipe`, `text` and `back` are delivered straight to the app's windows, not through the
  system: they do not reach the keyboard, system dialogs or other apps, a tap outside a popup does
  not close it (use `back`), and `text` needs a focused text field. `screenshot` shows only the
  app's own windows.
- Everything typed in the terminal or sent remotely is listed in the terminal on the phone.
- Closing the session removes the hooks it set. The bot chat is muted while it is open.
- In the terminal `help` lists the commands and `help <command>` its options; text that does not
  start with a command runs as Python, and an `eval` line followed by more lines takes them as code.

## Requirements

- A `full` flavor build, running, with the plugin engine on and safe mode off.
- Settings → Plugins → "Developer Mode" enabled. This starts the dev server; a person has to flip it
  once, the tool cannot.
- `adb devices` shows the device. With several devices pass `-s <serial>` or set `ANDROID_SERIAL`.

```bash
python3 Tools/extera_debug.py ping
```

`{"pong": true}` means it is ready. "the dev server closed the connection" means one of the
requirements above is missing: say which, and ask for it instead of retrying.

## Commands

| Command                       | Does                                                                |
|-------------------------------|---------------------------------------------------------------------|
| `eval '<code>'`               | Runs Python in the app; the value of the last expression is returned |
| `hook <Class.method> [flags]` | Records calls of a Java method, of many methods, or of a place inside one |
| `watch <Class.field>`         | Records every write of a field, with the old and new value and the stack |
| `events [--wait N]`           | Returns calls recorded since the previous `events`                  |
| `hooks`                       | Lists hooks with hit and skip counts, and timing for `--stats` hooks |
| `unhook <id\|all>`            | Removes hooks                                                       |
| `profile start\|stop\|report` | Samples the main thread's stack and shows where its time goes       |
| `instances <Class>`           | Counts live objects of a class                                      |
| `logs [--since S] [--grep R]` | The app's logcat lines on the same clock as events                  |
| `screenshot [path]`           | Saves a PNG of the screen and prints its path                       |
| `find`, `tap`, `swipe`, `text`, `back` | Find views and drive the screen                            |
| `open <target>`               | Opens a chat, a link or a fragment                                  |
| `snippet <name>`              | `fragments`, `views` (view tree of every window), `threads` (all stacks) |
| `reset`                       | Removes hooks, drops events and session variables                   |

Output is JSON on stdout; `print()` output comes first as plain text. A failure goes to stderr with
a non-zero exit code.

## eval

```bash
python3 Tools/extera_debug.py eval 'fragment().getClass().getName()'
```

```bash
python3 Tools/extera_debug.py eval -f /path/to/script.py --depth 2
```

- The namespace persists between calls: variables, imports and functions stay until `reset`.
- Every non-null result is kept as `_1`, `_2`, … and as `_`. Look deeper with the handle
  (`eval 'dump(_3.currentChat, 2)'`) instead of finding the object again. Only the last 32 are kept.
- Preloaded names: `fragment()` (top fragment), `account()`, `messages_controller()`,
  `messages_storage()`, `user_config()`, `find_class(name)`, `jclass(name)`,
  `get_private_field(obj, name)`, `set_private_field`, `get_static_private_field(cls, name)`,
  `dump(obj, depth)`, and the typed wrappers `jint`, `jlong`, `jfloat`, `jdouble`, `jboolean`,
  `jarray`.
- `--thread` picks where the code runs: `ui` (default), `server` (the dev server's own thread),
  `storage`, `stage`, `global`, `search`, `plugins`. UI state is read on `ui`; a stuck UI is
  inspected from `server` (`snippet threads`).
- `--timeout` (10 s) bounds the wait, not the code: after a timeout the code may still be running.
  A timeout on `ui` returns the main thread's stack, which usually names what blocks it.
- `--depth` (0-4) is how many levels of fields a returned Java object shows. Start at 1.

Java from Python (Chaquopy):

- Public members are attributes: `obj.field`, `obj.method()`. Private ones need
  `get_private_field(obj, "name")`.
- Nested classes use `$` in names: `find_class("org.telegram.tgnet.TLRPC$TL_message")`.
- Java `null` is `None`; `String`, boxed numbers and booleans arrive as Python values.
- A Java array or `List` is iterable; use `.size()` / `len(list(arr))`, and `.get(i)` on lists.

## hook

```bash
python3 Tools/extera_debug.py hook org.telegram.ui.ChatActivity.updateBottomOverlay --capture 'this.bottomOverlayChat.getVisibility()' --stack 8 --limit 5
```

```bash
python3 Tools/extera_debug.py events --wait 20
```

| Flag                | Meaning                                                                          |
|---------------------|----------------------------------------------------------------------------------|
| `--params a,b`      | Parameter types of one overload (`int`, `java.lang.String`, `long[]`). Without it every overload is hooked |
| `--capture <path>`  | A value to record, repeatable. Starts with `this`, `argN` or `result`; then field names or `name()` calls without arguments. Read on entry; `after:` in front reads it on exit; `result…` is always read on exit. On a static method `this` is the class, so `this.field` reads a static field |
| `--stack N`         | Record N caller frames                                                           |
| `--depth N`         | Field depth for arguments, result and captures. Default 0: scalars as values, objects as `{"@": class, "id": identity}` |
| `--limit N`         | Stop after N recorded calls (default 20)                                         |
| `--ttl S`           | Stop after S seconds (default 600)                                               |
| `--interval MS`     | Record at most one call per MS milliseconds                                      |
| `--if '<expr>'`     | Python condition over `param`, `this`, `args`; only matching calls are recorded  |
| `--before '<code>'` | Python run on entry; `param.args[0] = jfloat(1.0)` changes an argument, `param.setResult(jint(0))` skips the method |
| `--after '<code>'`  | Python run on exit; `param.setResult(jint(0))` replaces the result               |
| `--no-args`, `--no-result` | Leave them out of the event                                               |

- A primitive written from Python needs its exact Java type: `jint(5)`, `jfloat(1.0)`,
  `jboolean(True)`. A bare `5` as a result is ignored without an error, and a bare `1.0` as a
  `float` argument makes the hooked call throw.
- A constructor is `Class.<init>`. A method the class inherits is hooked where it is declared, for
  every subclass; the answer lists the hooked members, check them.
- An event holds `hook`, `hit`, `method`, `thread`, `time`, `ms` (duration), `this`, `args`,
  `values` (the captures), `result` or `threw`, `stack`, and `seq`.
- `events` returns only what is new since the last call. `--since 0` replays the buffer (last 2000
  events). `--wait N` blocks up to N seconds (60 at most) for the first event.
- `"dropped" > 0` means events were overwritten before they were read: narrow the hook.
- A hook that reached its limit or TTL is removed on the next command; `hooks` still lists it with
  its counts until `unhook` or `reset`.

### Many methods, changes only, timing

| Flag             | Meaning                                                                             |
|------------------|-------------------------------------------------------------------------------------|
| `Class.*`, `Class.on*` | A pattern instead of a method name hooks every matching method the class declares (not inherited ones, not constructors; 300 at most). Shows the order of calls inside one class |
| `--watch <path>` | A value path starting with `this` or `argN`. The call is recorded only when the value differs between entry and exit, with `changes: {path: {from, to}}`. With a pattern this finds which method changed a value |
| `--stats`        | Records no events. `hooks` then shows per method `count`, `total_ms`, `avg_ms`, `max_ms` and a histogram. No limit; ends on `--ttl` or `unhook` |

```bash
python3 Tools/extera_debug.py hook 'org.telegram.ui.Cells.DialogCell.on*' --stats --ttl 30
```

- With `--watch`, a method that calls the method that changed the value is recorded too. In one
  burst the event with the lowest `seq` is the innermost call, the one that made the change.
- `--stats` times are inclusive of callees and of the hook's own cost. Below about 0.05 ms the
  hook dominates: compare methods and runs with each other, do not quote the absolute numbers.

### A place inside a method

`--site` traces one kind of instruction inside the method instead of the method itself (partial
hooks, experimental in the hook library):

| `--site`               | Records                                                                  |
|------------------------|--------------------------------------------------------------------------|
| `write:Class.field`    | Each write of the field in this method: `from`, `to`                     |
| `read:Class.field`     | Each read: `result`                                                      |
| `call:Class.method`    | Each call of that method made from this method: `args`, `result`. `--site-params` picks an overload |
| `return`               | Each return: `result`                                                    |

`--occurrence N` picks one occurrence by its order in the bytecode. One place takes one hook: a
second hook on a site that is already traced is refused as overlapping, remove the first. A site event has `site`,
`member` (the field or callee), `in` (the containing method), `caller` (its `this`), `this` (the
object that owns the field or receives the call). `--capture`, `--watch`, `--if`, `--before` and
`--after` do not apply to sites.

## watch

```bash
python3 Tools/extera_debug.py watch org.telegram.ui.ChatActivity.pinnedMessageView --stack 8
```

Answers "who set this field". It puts a `write:` site into every method and constructor of the
field's class and records each write that changes the value, with `from`, `to`, the method and the
stack.

- Installing searches every method of the class: under a second for a class of 200 methods, about
  two minutes for `ChatActivity` (2,800). `--in 'Class.update*'` narrows where it looks.
- Only writes made by the methods searched are seen. A non-private field written directly from
  another class needs `--in` with that class. Writes through reflection are never seen.
- `--all` also records writes that store the value already there.

## profile

Answers "what inside this method is slow" when the method is too big to guess at.

```bash
python3 Tools/extera_debug.py profile start
```

```bash
python3 Tools/extera_debug.py profile stop
```

```bash
python3 Tools/extera_debug.py profile report --target ChatActivity.createView --depth 5
```

- Run the scenario several times between `start` and `stop`: one sample is about 1.5 ms, so a 30 ms
  method needs five or more repetitions to show its parts. Sampling stops by itself after 120 s.
- `report` can be run again and again on the same samples. `--target` keeps only the time under
  the first frame whose `Class.method` contains the text; without it the tree starts at the looper.
  `--self` ranks the innermost frames. `--min` hides branches below a percent.
- Only the main thread is sampled. Time it spends waiting for RenderThread shows up as
  `HardwareRenderer.nSyncAndDrawFrame`.
- Sampling slows the main thread, so the milliseconds read high (about twice in one comparison).
  Use the profile for shares and for finding the method, then time that method with
  `hook … --stats`.

Frame times come from the system, not from this tool, and are the measure of whether an animation
janks:

```bash
adb shell dumpsys gfxinfo com.exteragram.messenger reset
```

```bash
adb shell dumpsys gfxinfo com.exteragram.messenger
```

`reset`, run the scenario, read "Janky frames" and the percentiles; `framestats` appended to the
second command gives the last 120 frames with per-phase timestamps. Take this baseline with no
hooks and no profiler running, then attribute the slow frames with `--stats` and `profile`. Work
done in a click or a posted runnable before the frame starts appears there as a late frame start,
not inside any phase.

## instances

```bash
python3 Tools/extera_debug.py instances org.telegram.ui.ChatActivity --gc
```

Prints how many objects of the class are alive. `--subclasses` counts subclasses too. `--gc`
collects garbage first, so what is left is still referenced: more `ChatActivity` objects than open
chats after `--gc` is a leak to take to the `memory-leaks` skill.

- Android 12 and later only count. The objects themselves are listed, and kept as a handle, on
  Android 9-11 only. Reach a live object from a root instead: `fragment()`, the fragment stack, the
  view tree, a controller's fields.
- In `eval`: `count_instances(name, subclasses)` and `instances(name, subclasses)`.

## Screen and navigation

| Command                              | Does                                                             |
|--------------------------------------|------------------------------------------------------------------|
| `screenshot [path]`                  | Saves a PNG; pixels of the image are tap coordinates             |
| `find --text <t>` / `--view <class>` | Lists visible views with their centre on screen. Text matches the view's text, content description or accessibility label, any case |
| `tap --text <t>` / `--view <class>`  | Taps the single match; with several it lists them and needs `--index N` |
| `tap X Y`, `tap … --long`            | Taps coordinates; long press                                     |
| `swipe X1 Y1 X2 Y2 [--ms N]`         | Swipes; a slow swipe scrolls without a fling                     |
| `text '<value>'`, `back`             | Types into the focused field; presses back                       |
| `open <dialog id>`                   | Opens the chat: a positive id is a user, a negative one a group or channel, as `getDialogId()` returns it |
| `open <t.me or tg:// link>`          | Opens the link the way a tap on it would                         |
| `open <fragment class>`              | Presents a fragment that has a constructor without arguments     |

- Prefer `tap --text`/`--view` to coordinates read off a screenshot: an image shown to you may be
  scaled, the view's position is exact.
- Much of the UI is drawn by one view without children (a `DialogCell` draws its whole row).
  `find --text` still matches such a row through its accessibility label.
- Opening a chat marks its messages as read, like a person opening it. Use Saved Messages or a chat
  named in the task.
- After `tap`, `open` or `back`, check where you are (`snippet fragments` or `screenshot`) before
  the next step: transitions take a few hundred milliseconds.

## logs

```bash
python3 Tools/extera_debug.py logs --since 30 --grep 'PyObject|Exception' --level W
```

Lines are `<epoch ms> <level> <tag>: <message>`; the timestamp is the same clock as an event's
`time`, so a log line can be placed between two events. Python tracebacks of plugins are under the
tag `PyObject`. `FileLog` lines appear only when logging is enabled in the app (see
`debug-logging`).

## Workflow

1. Read the code and state the question as something observable: "is `X` null when `onResume`
   runs", "who calls `updateVisibility(false)`".
2. Look before hooking: one `eval` often answers it.
3. For order, callers or arguments, add a hook with a small `--limit` and exactly the captures the
   question needs.
4. Trigger the path yourself: `open`, `tap --text`, `swipe`, `back`, or an `eval` that calls the
   method. Ask the person only for what the tool cannot do (a call, a second account).
5. Read the events, then confirm the conclusion against the code. An event shows what happened once,
   not why.
6. `unhook all` when done. Fix the cause in source: hooks and evals change nothing permanently.

## Rules

| Rule       | Requirement                                                                              |
|------------|------------------------------------------------------------------------------------------|
| Hot paths  | On draw, layout, measure, scroll, bind and per-message methods use `--stats`, or `--limit` ≤ 20 or `--interval`, and no `--if`/`--before`/`--after`: Python there takes the interpreter lock on every call and stutters the UI. Filter in the events instead |
| Queues     | A hook runs on the caller's thread. Code in `--before`/`--after`/`--if` must not wait for the queue it runs on (no synchronous `MessagesStorage` getters from the storage queue) |
| Side effects | `eval` runs with the app's full rights on a real account. Read by default. Do not send, delete, log out, change settings or write to the database unless the task is exactly that |
| Privacy    | Do not paste message texts, phone numbers, auth keys or tokens into the answer. Capture ids, flags and counts. A screenshot shows the person's chats: take one when the layout is the question, and do not send it anywhere |
| Cleanup    | `unhook all` before finishing. Hooks also end on their limit and TTL, and when Developer Mode is turned off |
| Scope      | Protected classes cannot be hooked; a refused hook is not something to work around       |
| Evidence   | Quote the event or value that supports a conclusion. No event after a real trigger is a finding too: the method did not run |

## When it does not answer

| Symptom                                  | Cause                                                           |
|------------------------------------------|-----------------------------------------------------------------|
| "the dev server closed the connection"   | App not running, Developer Mode off, safe mode on, or `lite`    |
| `No module named ... debug` / `TraceHook` in the error | The installed build predates this tool; install a current build |
| `class '…' not found`                    | Nested class written with `.` instead of `$`, or a typo         |
| `eval` on `ui` times out                 | The main thread is blocked; run `snippet threads`               |
| A hook has 0 hits after the trigger      | Another overload or an override ran; hook the subclass or drop `--params`. |
