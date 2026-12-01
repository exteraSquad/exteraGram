---
name: gradle
description: Use when changing Gradle build logic, app flavors or variants, ABI filtering, full/lite source-set boundaries, R8/ProGuard keep rules, or code that must survive release shrinking.
---

# Gradle

Read this before changing build logic, variant filtering, flavors, ABI packaging or keep rules, and
before adding code that is reached only by reflection, plugins or hooks.

## Files

| Area                    | Path                                              | Notes                                              |
|-------------------------|---------------------------------------------------|----------------------------------------------------|
| App build logic         | `TMessagesProj/build.gradle`                      | Flavors, build types, variant filtering, packaging |
| Python and plugins SDK  | `TMessagesProj/gradle/extera-python.gradle`       | Chaquopy, SDK build, analyzer download (`full`)    |
| Locale tooling          | `TMessagesProj/gradle/extera-locales.gradle`      | Locale tasks                                       |
| App icon generator      | `TMessagesProj/gradle/extera-appicons.gradle`     | Manual `generateAppIcons`; its output is committed |
| media3 module wiring    | `settings.gradle` (included build)                              | Submodule `TMessagesProj_Modules/media` |
| Keep rules              | `TMessagesProj/proguard-rules.pro`, `proguard-rules-full.pro`, `proguard-rules-lite.pro` | Shared, `full`-only, `lite`-only |
| Baseline profile module | `baselineprofile/build.gradle`                    | Mirrors the app's flavors                          |
| Build task classes      | `buildSrc/`                                       | `GenerateAppIconsTask`                             |

## Flavors and variants

`TMessagesProj/build.gradle` is the source of truth; check it before relying on the summary below.

| Dimension | Flavors                                        | Meaning                    |
|-----------|------------------------------------------------|----------------------------|
| `appType` | `lite`, `full`                                 | Feature and dependency set |
| `minApi`  | `armv7`, `arm64`, `x86`, `x64`, `afat`, `beta` | ABI set and distribution   |

- `full` carries the embedded Python runtime, the hook runtime and the plugin system; `lite` must
  build without any of them. The `plugins-runtime` skill covers that side.
- Code in `src/main` may reference a class that exists only in `src/full` when `src/lite` has a stub
  with the same name and signatures.
- `armv7`, `arm64`, `x86` and `x64` are single-ABI flavors. Unless a requested task name contains
  one of them, only `arm64` and `x64` are created.
- `afat` and `beta` contain `armeabi-v7a` and `arm64-v8a`.
- `full` is disabled for `x86` and `x64`.
- `beta` enables the `debug`, `benchmarkDebug` and `nonMinifiedRelease` build types and has no
  `release`. Every other flavor enables `debug`, `release`, `benchmarkRelease` and
  `nonMinifiedRelease`.
- `variant.packaging.jniLibs.excludes` removes other ABIs' and other flavors' native libraries from
  each variant. Do not replace it with broad packaging options.

## Build logic rules

- When a change affects which variants exist, change `TMessagesProj/build.gradle` and
  `baselineprofile/build.gradle` together.
- Use the `androidComponents` variant APIs for variant-specific behavior.
- `full`-only dependencies stay in `fullImplementation`, the `full` source set or `full`-specific
  build logic.
- A task or hook that depends on a flavor states the flavor and build types it applies to.
- Do not enable more variants than the build already creates; the filtering keeps sync and
  configuration fast.
- Generated assets are registered with `variant.sources.assets.addGeneratedSourceDirectory` on a
  task whose mapped property is an `@OutputDirectory`. A stock `Zip` task configures without an
  error and then never runs, so the asset is missing from the APK. Check with
  `./gradlew :TMessagesProj:merge<Variant>Assets --dry-run`: the producing task has to be listed.
- The fork runs a newer AGP than upstream and uses AGP's built-in Kotlin. A module that applies its
  own Kotlin plugin has to be adapted, not the other way round.

## R8

Release builds run R8 with `-dontoptimize` and `-dontobfuscate`: code is shrunk, and nothing is
optimized or renamed.

Names are stable, existence is not. A class or member that is reached only by reflection, a Python
plugin, a hook or a name lookup has no caller in the app and is removed unless a keep rule covers
it. Put the rule in `proguard-rules.pro`, or in `proguard-rules-full.pro` when the class exists only
in `full`.

## Settled decisions

Each of these was measured and kept. Do not reopen them for APK size or tidiness without new
evidence.

- **`-dontoptimize` stays.** Optimization saves a few MB of dex, and R8 inlines kept methods too.
  The method still exists, so a hook installs without an error and then never fires for the inlined
  call sites.
- **`-keep class org.telegram.tgnet.** { *; }` stays.** Plugins build TL request classes by name at
  runtime, so every one of them has to exist under its own name. Narrowing the rule to `tgnet.tl.**`
  breaks them.
- **`jniLibs { useLegacyPackaging true }` stays.** Uncompressed native libraries work with Chaquopy
  but make the sideloaded APK about 100 MB larger.

## Verification

| Change                        | Check                                                               |
|-------------------------------|---------------------------------------------------------------------|
| Flavor or variant filtering   | Read `androidComponents.beforeVariants` and the `baselineprofile` mirror |
| ABI packaging                 | Read `flavorAbiSets`, the ABI filters and the JNI excludes          |
| Full/lite boundary            | Check `src/full`, `src/lite` and the `src/main` references          |
| Dependency scope              | Confirm `full`-only dependencies do not reach `lite` or shared code |
| Code reached only by name     | Find the keep rule that covers it                                   |
| Generated baseline profile    | The line count proves nothing: a signed-out run also produces a plausible file. In `src/<variant>Release/generated/baselineProfiles/` there must be no `LoginActivity` or `IntroActivity` entries and hundreds for `ChatActivity`, `ProfileActivity` and `ChatMessageCell`. Dex layout optimization is an R8 pass and only applies to minified variants. |
