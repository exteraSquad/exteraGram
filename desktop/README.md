# VovaGram Desktop

VovaGram Desktop is an independent Windows x64 client based on AyuGram Desktop. It is built from the upstream C++/Qt source with VovaGram branding and attribution retained.

## Material 3 visual layer

The Windows build applies a VovaGram Material 3 visual system to the native desktop client:

- Blue-based Material You light and dark color schemes.
- Updated surface, text, outline, selection, message and navigation colors.
- Larger, consistent corner radii for buttons, menus, fields, theme previews and settings controls.
- Existing Telegram theme switching and user-imported themes remain available.

The Material 3 adjustments are applied by `scripts/desktop_brand.py` during the Windows workflow to the checked-out AyuGram Desktop source and its `lib_ui` style submodule.

## Build

The workflow is `.github/workflows/vovagram-desktop.yml`. It checks out AyuGram Desktop with its submodules, applies VovaGram branding and Material 3 styles, prepares Windows x64 dependencies, and builds the Release configuration.

Add these repository Actions secrets for Desktop:

- `TELEGRAM_DESKTOP_APP_ID`
- `TELEGRAM_DESKTOP_APP_HASH`

They are read by the Windows workflow and passed to CMake as environment-sourced parameters. They are separate from the Android build's `TELEGRAM_APP_ID` and `TELEGRAM_APP_HASH` secrets.

The workflow packages a portable ZIP named `VovaGram-Windows-x64.zip` containing `VovaGram.exe`, required runtime files, and upstream license and attribution documents. The Actions artifact is named `VovaGram-Desktop-Windows-x64` and is retained for 14 days.

Automatic updates are disabled until VovaGram has its own update infrastructure. The desktop and Android workflows remain separate.
