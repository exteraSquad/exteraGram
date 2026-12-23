<p align="center">
  <img src="TMessagesProj/src/main/res-appicons/mipmap-xxxhdpi/ic_launcher.webp" width="96" alt="vovaGram">
</p>

<h1 align="center">vovaGram</h1>

<p align="center">
  An Android Telegram client focused on Material 3 Expressive and Google Pixel UI.
  Based on @exteraGram and the official Telegram Android sources.
</p>

<p align="center">
  <a href="https://github.com/daun999666/daunGram"><img src="https://img.shields.io/badge/Source-GitHub-blue.svg" alt="Source"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-GPL--3.0-orange.svg" alt="License"></a>
</p>

## What vovaGram adds

- Material 3 / Pixel UI interface work, themes and alternative app icons.
- Python plugins with their own settings and SDK ([`plugins-pysdk`](plugins-pysdk/README.md)).
- Additional interface, navigation, appearance and chat options.

## Editions

| Flavor | What is included | ABIs |
|---|---|---|
| `full` | Python runtime, plugins and method hooking | `armeabi-v7a`, `arm64-v8a` |
| `lite` | Client without Python runtime and plugins | `armeabi-v7a`, `arm64-v8a`, `x86`, `x86_64` |

The second flavor dimension selects the ABI: `armv7`, `arm64`, `x86`, `x64`, or `afat` for a universal ARM build. `beta` is a universal ARM build with beta naming.

## Building locally

### Requirements

- Android Studio with Android Gradle Plugin 9.1 support, or JDK 17 and the command line.
- Android SDK 36 and NDK 29.0.14206865.
- Python 3.11 for the `full` flavor, on `PATH` as `python3.11` or configured as `python.build` in `local.properties`.

### Steps

1. Clone the repository with its submodules:

   ```bash
   git clone --recursive --shallow-submodules https://github.com/daun999666/daunGram.git
   ```

   If you cloned without `--recursive`:

   ```bash
   git submodule update --init --recursive --depth=1
   ```

2. Create a file named `API_KEYS` in the repository root:

   ```
   APP_ID = 123456
   APP_HASH = "abcdef0123456789abcdef0123456789"
   MAPS_V2_API = your-google-maps-key

   SIGNING_KEY_PASSWORD = key-password
   SIGNING_KEY_ALIAS = key-alias
   SIGNING_KEY_STORE_PASSWORD = keystore-password
   ```

   Get your own `APP_ID` and `APP_HASH` at <https://core.telegram.org/api/obtaining_api_id> and a Maps key in the [Google Cloud console](https://console.cloud.google.com/google/maps-apis/credentials). Do not ship builds with someone else's keys.

3. Generate a signing key and save it as `TMessagesProj/config/exteraGram.jks`. This filename is retained for compatibility with the existing build configuration. Debug builds are signed with it too.

4. Build:

   ```bash
   ./gradlew :TMessagesProj:assembleFullArm64Debug
   ```

   The APK appears in `TMessagesProj/build/outputs/apk/`. Other variants follow the same pattern, for example `assembleLiteArm64Release`, `assembleFullAfatRelease`, and `assembleFullBetaDebug`.

A `full` build compiles the plugins SDK from `plugins-pysdk/` and downloads the prebuilt plugin analyzer from GitHub. The analyzer is cached in `Tools/temp` for offline builds.

## Translations

Telegram's own strings come from the [official translations](https://translations.telegram.org/en/android/). vovaGram-specific strings are kept with the Android resources.

## Thanks

- [Telegram for Android](https://github.com/DrKLO/Telegram)
- [Catogram](https://github.com/Catogram/Catogram)
- [Nekogram](https://gitlab.com/Nekogram/Nekogram)
- [OwlGram](https://github.com/OwlGramDev/OwlGram)

## License

[GNU General Public License v3.0 or later](LICENSE), with [additional terms](ADDITIONAL_TERMS.md) covering upstream attribution and branding.

## GitHub Actions build

The workflow `.github/workflows/vovagram-android.yml` builds the **Full arm64 Debug APK** (including the Python plugin runtime) and uploads it as a 14-day Actions artifact.

Add these repository secrets under **Settings → Secrets and variables → Actions**:

- `TELEGRAM_APP_ID` — numeric Telegram application ID.
- `TELEGRAM_APP_HASH` — Telegram application hash.
- `MAPS_V2_API` — optional Google Maps API key.

Get Telegram credentials from <https://my.telegram.org/apps>. Never commit credentials to the repository.

The workflow runs:

```bash
./gradlew :TMessagesProj:assembleFullArm64Debug --stacktrace
```

Gradle dependencies, build state and Android SDK packages are cached between GitHub Actions runs.

Push to `daungram-material-rework` to build automatically. Download `vovaGram-full-arm64-debug` from the completed run's **Artifacts** section.
