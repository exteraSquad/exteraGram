---
name: memory-leaks
description: Use when investigating a memory leak, heap growth, or lag/jank report that points at retained objects, when analyzing an .hprof dump, or when deciding whether a fragment, view, observer, or animator is actually leaking.
---

# Memory Leaks

Read this before investigating a leak, reading an `.hprof`, or concluding that an object is
retained.

The usual mistake is misattribution: a histogram entry that looks like a leak and is not one, a fix
that frees only part of the retained set, or a search on the Java side for something a Python plugin
holds. Prove retention with the tool before proposing a fix.

## The Tool

`Tools/HprofAnalyze.java` is a single-file program that needs only the JDK:

```
java -Xmx10g Tools/HprofAnalyze.java <dump.hprof> [commands...]
```

`--help` lists every command. The ones that settle most questions:

| Question | Command |
|---|---|
| Is this object actually reachable, or dump garbage? | `--survivors` |
| Who holds this object? (all holders, not one) | `--holders <0xid>` |
| One shortest GC-root path per object | `--paths` |
| Is it multi-held? (dominator is a root) | `--dom` |
| Which plugin hook pins this? | `--hooks` |
| NotificationCenter observers per event/account | `--ncobs` |
| Still-running animators and their callbacks | `--animcb` |
| SharedPreferences key bloat | `--keys` |

Dumps of several hundred MB need the `-Xmx10g`.

## Reading-A-Dump Traps

| Trap | Reality |
|---|---|
| A "finished" fragment in the histogram = a leak | Device dumps are **not GC'd first**, so it may be unreachable. Verify with `--survivors` before believing it; `--freeif` on an unreachable class frees 0 B. |
| `--paths` proved the holder | `--paths` shows **one** shortest path. A multi-held object survives fixing that one holder — confirm every inbound edge with `--holders` before calling the leak closed. |
| Parsing hprof yourself and following every edge | **Drop `referent` edges on `java.lang.ref.Reference` subclasses** — treating them as strong invents fake retention paths and under-reports the real leak. |
| A class tops the histogram, so it leaks | Some are caches or linked-list artifacts (sticker/emoji caches, `android.os.Message` chains). High count ≠ leak. |

## Taxonomy Of Leak Causes

The causes fall into three groups. Tell them apart first: a fix for one frees nothing in the
others.

1. **Plugin holds a JNI global.** A Python plugin keeps a hook param (or its `thisObject`/`args`)
   past the call, so Chaquopy's JNI global on the wrapped Java object never releases. The retained
   set is `this` plus the object arguments of one hooked method — match it with `--hooks`. **Java-side
   changes cannot free a JNI global**; the fix is in the plugin. The fork's hook bridge itself holds
   nothing. See the `plugins-runtime` skill.
2. **Fork-owned Java statics / never-stopped animators.** Static registries that are appended to but
   never pruned, and animators that keep running after their view is gone (their handler ticks a dead
   callback every frame). Pure Java, in fork code, independent of the plugin cluster.
3. **A fork registration that an upstream change turned into a leak.** A fork-added strong `addObserver(this, …)` was
   safe until upstream moved that class onto a **weak** `ObserversGroup`; now nothing removes the
   fork's strong registration. It appears right after an upstream release; see the `upstream-merge` skill and search
   new picks for `createWeakObserversGroup`.

One dump can contain several independent groups of retained objects. Attribute each one separately.

Patterns behind leaks found so far:

- **Listener removed from the wrong `ViewTreeObserver`.** A detached view returns a new, empty
  observer, and a parent's `onDetachedFromWindow` runs after its children are detached. Removing a
  child's listener there does nothing and the listener stays in the window. Remove it in the child's
  own detach, or keep the observer the listener was added to.
- **`removeCallbacks(this::method)` cancels nothing**: each method reference is a new object. Keep
  the `Runnable` in a field.
- **Static callback lists and never-stopped animators** in long-lived classes pin every fragment
  that registered with them.
- **An embedded `ChatActivity` that is not destroyed with its container.**

## Observer-Audit False Positives

`Tools/check_observers.py` pairs `addObserver`/`removeObserver`. Several correct idioms look
unbalanced to it and have to be recognized as such:

- **Self-removing one-shot** — an anonymous delegate calls `removeObserver(this, id)` inside itself,
  often passing the incoming `id` parameter instead of the constant.
- **Account-swap field** — registered on one account, removed on the account a field remembers.
- **Self-typed static field** — registered as a static `instance`, removed as `this`.
- **Permanent by design** — per-account singletons and `static {}` initializers register once and
  never remove.

Also: `NotificationCenter.addObserver` de-duplicates, so a double-add is not itself a leak — only a
missing remove is. Inverted guards (`if (attached) return; attached = false;`) contain a textually
perfect `removeObserver` that never runs — check for those as their own pattern.

## Verification

| Claim | Minimum check |
|---|---|
| "X is leaking" | `--survivors '=java.lang.Void' '<class>@<field>=<value>'` shows the instances are reachable, not dump garbage |
| "Y is the holder" | `--holders <0xid>` on the specific instances lists every inbound edge, not only the one `--paths` picked |
| "The fix is complete" | `--survivors <holder,...> <class>`, dropping the known holders, leaves nothing; confirm on a dump from the fixed build |
