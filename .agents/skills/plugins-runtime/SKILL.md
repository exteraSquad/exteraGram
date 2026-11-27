---
name: plugins-runtime
description: Use when working on exteraGram plugin runtime, the Python plugins SDK in plugins-pysdk, plugin APIs, Python packaging, hooks, or full/lite flavor boundaries involving plugins.
---

# exteraGram Plugins Runtime

Read this before changing the plugin runtime, a plugin-facing API, the Python SDK, Python
packaging, the hook runtime integration, or shared code that calls plugin APIs.

## Source Sets

| Area                 | Path                                                           | Rule                                        |
|----------------------|----------------------------------------------------------------|---------------------------------------------|
| Full runtime         | `TMessagesProj/src/full/java/com/exteragram/messenger/plugins` | Real plugin runtime lives here              |
| Lite stubs           | `TMessagesProj/src/lite/java/com/exteragram/messenger/plugins` | Keep compatible stubs here                  |
| Python assets        | `TMessagesProj/src/main/python`                                | Packaged for full flavor through Gradle     |
| Python Gradle config | `TMessagesProj/gradle/extera-python.gradle`                    | Controls Python packaging                   |
| Python SDK           | `plugins-pysdk/src`                                            | SDK modules and ElyxEngine, shipped to full |
| Python SDK build     | `plugins-pysdk/tools/build_sdk.py`                             | Full variants run it before asset merging   |

## Flavor Rules

The general full/lite source-set boundary and ABI/variant rules are owned by the `gradle` skill;
read it for the shared invariants (no `src/main` reference to `src/full`-only classes without a
matching `src/lite` stub, full-only dependencies stay out of shared code). Plugin-runtime specifics
on top of those:

- `full` carries the embedded Python runtime (Chaquopy), the hook runtime (`hook-core`, LSPlant,
  ShadowHook), the plugin UI and the plugin analyzer, with their native libraries. `hook-core`,
  LSPlant and Chaquopy come from the vendored Maven repository in `Tools/maven`. The analyzer
  library is not part of the build: the app installs it over the air, and a `debug` build bundles a
  local analyzer build through `Tools/bundle_analyzer.py` only when `localAnalyzerDir` is set.
- `lite` must not require Chaquopy, hook runtime classes, full-only native libraries, or full-only
  plugin APIs.
- When adding or changing a plugin API, change both the `src/full` runtime and its `src/lite` stub
  together so the lite build stays compatible.

## Public API

R8 keep rules are owned by the `gradle` skill. Plugin-runtime specifics on top of those:

- Keep public plugin-facing classes stable unless the task explicitly changes plugin ABI.
- The plugin runtime is reflection- and hook-heavy: a class reached only by Python plugins, hooks, or
  name lookup has no in-app caller, so release shrinking can remove it. Make sure a keep rule in
  `proguard-rules.pro` or `proguard-rules-full.pro` covers it.
- Classes outside `com.exteragram.messenger.plugins` are plugin API too: plugins construct the
  fork's UI components, name `org.telegram.tgnet` request classes and read `R` fields at runtime.
  Moving or renaming such a class breaks published plugins.
- Plugins call public methods of fork UI components with arguments no in-app caller would pass (a
  0..1 fraction where an absolute value is expected, out-of-range bounds). Public setters on such
  components clamp their input instead of trusting it. When a crash report names values that exist
  nowhere in the repository, suspect a plugin.
- Hooks run on the thread of the hooked method, including the storage and stage queues. App code
  that a hook can reach must not wait for the queue it is already on.

## Two Plugin Engines

`PluginsController.PluginsEngine` has **two** implementations, and only one is Kotlin:

- `PythonPluginsEngine` (Kotlin, in `src/full`).
- `ElyxEngine` — **written in Python**, in `plugins-pysdk/src/elyxcore/`. It registers itself at
  runtime and implements the interface through Chaquopy `@joverride`.

So **any change to `PluginsEngine`, `Plugin`, or `PluginInstallParams` is a two-implementation
change**, and the compiler checks only the Kotlin one. Adding a method to the interface breaks
`ElyxEngine` **at runtime, not at compile time**. When you touch the engine interface, change the
Python side too (search `plugins-pysdk/src/elyxcore/_plugin_engine.py` for `@joverride`).

## Python SDK

The SDK lives in `plugins-pysdk/` (see its `README.md`). `buildPythonSdk<Variant>` builds it from
source into the variant's assets as `plugins_pysdk/sdk-<abi>.zip` plus `plugins_pysdk/v.txt`; the
runtime unpacks the archive into the app's files directory and appends that directory to `sys.path`.

- The archives hold sourceless `.pyc` files, so the build must run on the Python minor version the
  app embeds. `build_sdk.py` refuses any other.
- Raise `__version__` and `version` in `src/_sdk_version.py` with every SDK change that ships. An SDK
  installed from an over-the-air update is replaced by the APK copy only when the APK is newer.
- Do not set `__beta__` by hand. The build stamps it from the channel: `beta` for the `beta` flavor,
  `stable` for every other one.
- SDK modules run as ordinary Python and have frames of their own. Stack-walking code (`get_caller`,
  `log_utils`, `lifecycle`, `classes`, `SafeModeImporter`) sees them between itself and the plugin,
  with relative `co_filename`s such as `base_plugin.py` and `elyxcore/_plugin.py`.
- Top-level SDK module names are taken in the flat namespace: a plugin id or a pip dependency with
  the same name is rejected, so a new top-level module can collide with a published plugin.
- The runtime also installs signed SDK archives from the update channel. Their format is the one
  `build_sdk.py` produces, and `SdkSignature.kt` pins the signing key. Archives are signed with
  `plugins-pysdk/tools/sign-sdk.sh`; the private key never enters the repository, and the pinned key
  is rotated only as a planned release step.
- `plugins-pysdk/tools/build-stubs-package.sh` generates the `extera-pysdk-stubs` package that plugin
  authors install for completion. It follows the SDK's public signatures, so a renamed or removed
  public name breaks published plugins and their stubs alike.

## Chaquopy Interop Rules

When reading or writing Chaquopy interop in `TMessagesProj/src/full/.../plugins`:

- **`PyObject["x"]` is getattr, not dict access.** `PyObject` extends `AbstractMap` where `get`/`[]`
  is attribute lookup, returning `null` (not throwing) when the attribute is missing, and Python
  `None` also maps to Java `null`. Dict/list contents must go through
  `callAttr("get"/"pop"/"__contains__"/…)`. A `?.` chain on a wrong-shaped access fails silently, so
  these bugs never appear in logs.
- **Don't close attribute-value `PyObject`s; do close `callAttr` results.** Attribute values and
  call results whose Java value is a `Boolean`/`Number`/`Char`/`String` can be process-wide
  singletons handed to every thread; closing one invalidates every other handle to it and then
  throws on the next close. Route every close through `PyObjectUtils.closeSafely` so it can never be
  fatal, and never "fix" an unclosed attribute-read `PyObject` by adding `.use {}`.
- **Plugin ids share one flat module namespace** with the SDK modules and every pip dependency. The
  plugins dir is last on `sys.path`, so **the dependency always wins a name contest and the plugin
  loses** — this is deliberate; don't "fix" the asymmetry and don't namespace plugins under a
  package (it changes `__name__` for every published plugin).

## Python Packaging

- Full flavor uses Chaquopy with Python 3.11.
- Full flavor installs Python packages such as `beautifulsoup4`, `debugpy`, `lxml`, `packaging`,
  `pillow`, `requests`, and `PyYAML`.
- Python executable for packaging can be set with `python.build` in `local.properties` or
  `BUILD_PYTHON`.

## Verification

Choose focused checks based on the touched area:

| Area touched                    | Minimum check                                                    |
|---------------------------------|------------------------------------------------------------------|
| Shared code calling plugin APIs | Inspect both `lite` and `full` availability                      |
| `src/full` plugin runtime       | Check corresponding `src/lite` stubs                             |
| Plugin ABI                      | Inspect public plugin-facing classes and their keep rules        |
| Python packaging                | Inspect `extera-python.gradle` and full-flavor packaging path    |
| Python SDK (`plugins-pysdk`)    | Run `python3.11 -m unittest discover -s plugins-pysdk/tests`     |
| Release-only plugin behavior    | Inspect keep rules in `proguard-rules.pro` and `-full.pro`       |
