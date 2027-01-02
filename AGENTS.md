# AGENTS.md

Repository-wide instructions for coding agents working on exteraGram.

exteraGram is a fork of Telegram for Android. Most of the code is upstream Telegram from
`DrKLO/Telegram`; the fork's own behavior is layered around it. Upstream releases are applied again
and again, so every change to an upstream file is something a later release has to be reconciled
with.

## Project identity

- App module: `TMessagesProj`.
- Gradle namespace: `org.telegram.messenger`.
- Application id: `com.exteragram.messenger`.
- Fork code lives under `com.exteragram.messenger`.
- Upstream Telegram code lives under `org.telegram.*`.

## Build environment

- JDK 17.
- Android Gradle Plugin 9.1, Gradle 9.4.
- Kotlin 2.3, KSP 2.3.
- compile SDK 37, target SDK 36, min SDK 24.
- NDK 29.0.14206865.
- Python 3.11 for the `full` flavor (Chaquopy and the plugins SDK build).

`README.md` describes the setup: the `API_KEYS` file, the signing keystore and the build commands.
`API_KEYS`, `local.properties` and keystores are git-ignored and must stay out of commits.

## Repository layout

| Path                                                    | Purpose                                        | Guidance                                 |
|---------------------------------------------------------|------------------------------------------------|------------------------------------------|
| `TMessagesProj/`                                        | Main Android app module                        | Most changes happen here                 |
| `TMessagesProj/src/main/java/org/telegram/`             | Upstream Telegram code                         | Keep changes small and readable          |
| `TMessagesProj/src/main/java/com/exteragram/messenger/` | Fork features and integration code             | New fork behavior goes here              |
| `TMessagesProj/src/full`, `TMessagesProj/src/lite`      | Flavor-specific code: plugin runtime and stubs | See the `gradle` and `plugins-runtime` skills |
| `TMessagesProj/src/main/res*`                           | Resources and icon-pack overlays               | Keep resource names and qualifiers       |
| `TMessagesProj/jni/`                                    | Native code and third-party trees              | Touch only for native tasks              |
| `TMessagesProj/gradle/`                                 | Fork build logic split out of `build.gradle`   | See the `gradle` skill                   |
| `plugins-pysdk/`                                        | Python plugins SDK, built into `full` assets   | Read `plugins-pysdk/README.md` first     |
| `baselineprofile/`                                      | Baseline Profile generator module              | Generation needs a connected device      |
| `Tools/`                                                | Developer scripts and vendored Maven artifacts | Look for an existing script first        |

Build output and caches (`build/`, `.gradle/`, `.kotlin/`, `.cxx/`) are never edited by hand.
Generated baseline profiles and `res-appicons` change only when they are regenerated on purpose.
The Room schemas in `TMessagesProj/schemas` are written by KSP from the entities.

## Scope

- Do the smallest change that fully does what was asked. Options, refactors, renames, format passes,
  dependency upgrades and version bumps that the task does not ask for are not part of it.
- A problem noticed in unrelated code is reported, not fixed in the same change.
- The closest shipped feature (another preference screen, another cell, another controller) sets the
  level of structure. A change several times the size of its analogue needs a reason.

## Do not change without an explicit request

These exist for licensing, attribution or update integrity:

- the exteraGram notice in fork source files (see "Source file headers");
- the "based on @exteraGram" line in `AppUtils.getVersionText()` that section 1 of
  `ADDITIONAL_TERMS.md` requires, and the package and signature check next to it
  (`EXPECTED_PACKAGE_NAME`, `EXPECTED_SIGNATURE`);
- brand strings marked `translatable="false"`;
- `SdkSignature`, the pinned public key that authenticates over-the-air plugin SDK updates;
- the signing configuration, `API_KEYS` handling, `APP_VERSION_CODE` and `APP_VERSION_NAME` in
  `gradle.properties`, and submodule pins.

## Changing upstream code

A short diff is not the goal. The goal is behavior that is clear, lives where a reader expects it,
and survives the next upstream release.

1. A standalone fork feature goes into `com.exteragram.messenger.*`.
2. Change `org.telegram.*` directly when the behavior belongs to Telegram's own flow, UI state,
   lifecycle or data handling.
3. When a fork change has to live inside an upstream class, keep the upstream side thin. Put the
   logic (calculations, drawing, state, config reads) into a fork class, usually a `*UiHelper` in
   `com.exteragram.messenger.utils.ui` or the feature's own package, and leave only the call site and
   the condition that selects it in the upstream file. Fewer fork lines in upstream files mean fewer
   conflicts and fewer silently reverted changes after an upstream release.
4. A helper must own real logic. Do not add a wrapper that only forwards a call, and do not extract
   a one-line condition into a method: write it inline where it is used.
5. Fixes to upstream's own behavior stay in place, in the upstream file.
6. Do not reformat upstream files, and keep the surrounding Telegram style.

## Task-specific skills

Skills live in `.agents/skills/`. Read the matching skill before changing the area it covers.

| Task                                             | Skill                   |
|--------------------------------------------------|-------------------------|
| `ExteraConfig` options, migrations, backup keys  | `extera-config-options` |
| Settings screens wired to `ExteraConfig`         | `extera-config-options` |
| Gradle logic, flavors, variants, ABI packaging   | `gradle`                |
| R8 shrinking and keep rules                      | `gradle`                |
| Theme keys, `.attheme` assets, icon tinting      | `theming`               |
| Monet themes and accents, icon packs             | `theming`               |
| Plugin runtime, plugin API, hooks, Python SDK    | `plugins-runtime`       |
| Shared code that calls `full`-only plugin APIs   | `plugins-runtime`       |
| Lists, rows, sheets, dialogs, custom drawing, touch | `ui-traps`           |
| Temporary diagnostic logging                     | `debug-logging`         |
| Reading runtime state or tracing calls on a device | `runtime-debug`       |
| Applying an upstream Telegram release            | `upstream-merge`        |
| A regression that appeared after an upstream release | `upstream-merge`    |
| Memory leaks and `.hprof` analysis               | `memory-leaks`          |

## Resources and localization

- Main resources: `TMessagesProj/src/main/res`.
- Icon-pack and feature overlays: `res-solar`, `res-remix`, `res-tabs`.
- `res-appicons`, `AndroidManifest-appicons.xml` and `appicons/GeneratedAppIcons.java` are generated
  by the `generateAppIcons` task from `TMessagesProj/appicons/`. Change the sources there and
  regenerate.
- exteraGram's own strings: `values/extera.xml` (English) and `values-ru/extera.xml` (Russian).

Rules:

- Name resources like their Telegram and exteraGram neighbors.
- Add every new exteraGram string to both the English and the Russian `extera.xml`. The Russian text
  must read as natural Russian, must not be cut short to fit, and should not be longer than the
  English one where that is avoidable.
- exteraGram strings never go into `values/strings.xml`: that file is Telegram's and is translated by
  Telegram.
- Read them with `LocaleController.getString(R.string.Key)`.
  `TMessagesProj/gradle/extera-locales.gradle` copies every `extera.xml` into
  `assets/extera_locales/`, and `LocaleController` loads those files into its language pack.
  `Context.getString` resolves by the system locale and ignores the language chosen in the app.
- `extera.xml` has no `<plurals>`. A counted string is a set of `Key_one`, `Key_two`, `Key_few`,
  `Key_many` and `Key_other` entries, read with `LocaleController.formatPluralString("Key", count)`.
- Brand names and other text that must stay untranslated carry `translatable="false"`.
- `values-*/extera.xml` for other locales come from Crowdin through `Tools/sync_crowdin.sh`. On
  `main` the sync first uploads every string that differs from the baseline of the previous sync
  (kept in `.git/crowdin-baseline`), so a hand-edited translation is sent to Crowdin as approved.
  Deleting a string locally does not delete it in Crowdin. Mechanical fixes belong in
  `Tools/cleanup_crowdin_translations.py`, which every sync applies again.
- Do not remove upstream resources that look unused.
- A settings switch title is a single line with an ellipsis and has about 269dp on a 360dp-wide
  phone. Check long Russian titles against that width instead of trusting the character count.
- Keep the established Russian terms. Pills of the Pill Stack are «виджеты» in Russian strings
  ("Pill Stack" itself is not translated).
- In string resources a bare apostrophe has to be escaped (`\'`). The resource compiler reports an
  unescaped one as "Invalid unicode escape sequence".

## Java, Kotlin and Android style

- Upstream code is mostly Java; fork configuration and newer features are often Kotlin. Match the
  file you are editing: indentation, field order, anonymous classes, null checks, error handling.
  Do not convert a Java file to Kotlin as part of another change.
- There is no project-wide formatter. Do not reformat code, reorder imports or normalize whitespace
  outside the lines you change.
- Prefer direct control flow to abstractions. Telegram code uses plain conditionals, mutable state
  and lifecycle guards; new code should read the same way.
- Add Java interop annotations (`@JvmStatic`, `@JvmField`, `@file:JvmName`, overloads) only when a
  Java caller needs them.
- Avoid `!!` unless a nearby invariant rules out null. Fork helpers called from upstream UI code
  should return a nullable value, not throw.
- Build UI from Telegram's components: `BaseFragment`, `ActionBar`, `RecyclerListView`,
  `UniversalRecyclerView`, `LayoutHelper` and the existing cells. Use `AndroidUtilities.dp`, theme
  keys through `Theme.getColor(...)` with the `Theme.ResourcesProvider` at hand, and existing
  drawables; no raw pixels, raw colors or one-off XML styles.
- Keep work on the right thread. UI, adapters, fragments and `NotificationCenter` observers are
  touched on the UI thread (`AndroidUtilities.runOnUIThread`); I/O, JSON parsing, database work,
  crypto, bitmap processing and plugin calls run on the queue the surrounding code already uses
  (`Utilities.globalQueue`, the storage queue, and so on).
- Before touching UI from delayed work or a network callback, check that the fragment or view is
  still attached and that the account, dialog or adapter state it was started for is still current.
- Use the account-scoped access pattern of the file (`currentAccount`, `UserConfig.selectedAccount`,
  `BaseController` getters). Do not mix global and per-account state.
- Register and unregister `NotificationCenter` observers, callbacks and listeners symmetrically.
- Use Telegram's networking and storage: `ConnectionsManager`, the controllers, the storage queues.
  Do not add standalone HTTP clients, executors or persistence paths without a reason the existing
  ones cannot serve.
- User-visible text comes from string resources. Keep RTL handling where the surrounding code has
  it.
- `TLRPC.*` objects are partially populated server data. Follow the existing null and type checks
  exactly.
- Never call `.isEmpty()` on a `StringBuilder`, `StringBuffer`, `SpannableStringBuilder` or a bare
  `CharSequence`. It resolves to the `CharSequence` default method added in API 35, which D8/R8 does
  not desugar, so it throws `NoSuchMethodError` below Android 15. Use `.length() == 0`.
  `String.isEmpty()` and collection `.isEmpty()` are fine.
- Before writing a method, look for the same logic in upstream and fork code: `AndroidUtilities`,
  `Utilities`, `LayoutHelper`, `Theme`, `com.exteragram.messenger.utils` and the classes next to the
  one you are changing. Search by what the code does (the API calls, constants and fields it
  touches), not only by a guessed name. Extend a nearly fitting implementation instead of cloning
  it.
- Check an upstream helper's signature before replacing a fork implementation with it: argument
  order can be unusual, a method may return a boolean instead of throwing, and an overload that
  takes a `resourcesProvider` may not exist.
- Do not add a dependency or a framework layer for a small convenience.
- Do not store third-party client ids, tokens or secrets in the sources as plain text. Build
  credentials come from `API_KEYS`; a value that has to ship inside the app goes through
  `SealedString` (`Tools/seal_string.py` produces the sealed form).

## Native code

- Native sources are built by `TMessagesProj/jni/CMakeLists.txt`; a new file goes into its target
  there.
- `lite` links `c++_static` and `full` links `c++_shared`. A prebuilt library has to match the STL of
  the flavor it is packaged into.
- Everything is compiled with `-fvisibility=hidden`, and `jni/exports.map` exports only `Java_*`,
  `JNI_OnLoad` and `JNI_OnUnload`. A native method is reachable from Java only under a `Java_…`
  name or through `RegisterNatives`, and a Java method that native code calls by name needs a keep
  rule (see the `gradle` skill).
- Third-party trees and submodules under `jni/` are not edited.

## API traps

Upstream helpers whose behavior differs from what the name or signature suggests:

- `Utilities.clamp(value, max, min)` takes the maximum second. `AndroidUtilities.copyFile` declares
  `IOException` but catches everything and returns `false`.
- `ConnectionsManager` frees a response right after `onComplete` returns. A callback that hands the
  response to another queue sets `response.disableFree = true` first and frees it there.
- `MessagesController.loadFullChat` on a channel costs two requests, and a failed load is not
  remembered. Do not call it from a bind or draw path without your own "already asked" set.
- `MessageObject.isDocument()` is true for round videos, GIFs, video stories and text with a file
  link preview; `isMusic()` also looks into link previews. Use `messageObject.type` to classify.
- `MessagesStorage.isForum` / `isMonoForum` can read SQLite synchronously. On the UI thread use the
  in-memory `MessagesController` variants.
- `TranslateController.getLanguages()` rebuilds and sorts the whole list on every call. For one
  language use the per-code helpers in `TranslatorUtils`.
- `Theme.getCurrentTheme()` returns the day theme chosen in settings, also while the night theme is
  active. Use `Theme.isCurrentThemeDark()` and `Theme.isCurrentThemeMonet()`.
- Every `DispatchQueue` post waits until the queue's looper is prepared. A subclass does its slow
  setup in `onLooperPrepared()`, not before `super.run()`.
- `MessagesStorage` getters that wait on a latch must go through `postOrRunOnStorageQueue`, which
  runs inline on the storage queue. Plugins call them from hooks that already run there.
- Android Studio's "replace with `isEmpty()`" and "redundant suppression" quick fixes are wrong for
  this code base (API 35 `CharSequence.isEmpty()`, deprecated overrides). Do not apply them in bulk.

## Source file headers

New files under `com.exteragram.messenger` and in `plugins-pysdk` start with the notice from the
"Notice for source files" section of `ADDITIONAL_TERMS.md`, formatted like the header of a
neighboring file. Do not add it to upstream files or change upstream headers.

## Comments

Write code without explanatory comments; the surrounding Telegram source has very few. Rationale
that is not obvious from the code (ordering hazards, silent failure modes, why a guard is needed)
goes into the commit message or the pull request description.

## Git

- The working tree may contain changes that are not yours. Do not revert, overwrite or clean files
  you did not change, and leave them out of your commits.
- Commit only when asked to. Work on the current branch; do not create one unless asked.
- Do not push, create tags or rewrite published history unless asked.
- Commit subjects follow Conventional Commits with a scope, for example
  `fix(player): keep lyrics position after seek`.

## Verification

- Building the app takes many minutes. Do not start a Gradle build unless asked to.
- The app has no unit test suite; do not add tests to it. Two parts have their own:
  `python3.11 -m unittest discover -s plugins-pysdk/tests` for the plugins SDK and
  `Tools/inline/run_tests.sh` for the inline calculator. The calculator's tests pin intended behavior
  (a plain space separates numbers, a space next to a currency or unit groups digits); change the
  parser to match them, not the other way round.
- Changed `.java` files can be type-checked in seconds without Gradle, against the intermediates of
  a variant that was built earlier. Compile all touched files together:

  ```
  javac -proc:none -Xlint:all,-options,-path -XDshould-stop.ifError=FLOW -d <tmp dir> -cp "$CP" <files>
  ```

  `$CP` holds, in this order:
  - from `TMessagesProj/build/intermediates/`:
    `javac/<variant>/compile<Variant>JavaWithJavac/classes`,
    `built_in_kotlinc/<variant>/compile<Variant>Kotlin/classes` and
    `compile_r_class_jar/<variant>/generate<Variant>RFile/R.jar`;
  - every `TMessagesProj_Modules/**/build/intermediates/javac/*/*/classes`;
  - every jar under `~/.gradle/caches/*/transforms` and `~/.gradle/caches/modules-2`;
  - `$ANDROID_HOME/platforms/android-37.0/android.jar`.

  Use the JDK 17 `javac` and the most recently built variant. The fork's patched RecyclerView
  classes live in the variant's `classes` directory, so it has to come before the Gradle cache.
  With an incomplete classpath only errors other than "cannot find symbol" mean anything.
- An open IDE can write its own buffer back over a file changed on disk. After a series of edits,
  check the result on disk before reporting the work as done.
- `python3 Tools/check_observers.py --filter <path>` pairs `NotificationCenter` observers, delegates
  and `attach`/`detach` calls in the changed area. The `memory-leaks` skill lists the correct idioms
  it still reports.
- Report what was verified and how. A compile is not a run, and a visual change that was not seen on
  a device is unverified.
