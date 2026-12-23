# VovaGram Desktop

This branch adds an independent Windows x64 desktop build to the VovaGram project.

## Source

The desktop client is based on AyuGram Desktop and uses its dev branch. It is a separate C++/Qt desktop application, not an attempt to package the Android APK as a Windows executable.

AyuGram's ExteraGram-related icons and other selectable app-icon variants are preserved. The default icon, executable name, Windows file metadata, tray icon, app-data icon files, and visible AyuGram product labels are branded as VovaGram.

## Build

The workflow is .github/workflows/vovagram-desktop.yml. It checks out AyuGram Desktop with its submodules, applies scripts/desktop_brand.py, prepares the Windows x64 dependencies, and builds the Release configuration.

The workflow uses the existing repository Actions secrets TELEGRAM_APP_ID and TELEGRAM_APP_HASH, the same values already used by the Android workflow. They are passed to CMake as environment-sourced parameters and are not written into source files.

The build is published as the VovaGram-Desktop-Windows-x64 Actions artifact. It is a portable ZIP containing VovaGram.exe, runtime files, and upstream license and attribution documents.

Automatic updates are disabled until VovaGram has its own update infrastructure. This prevents a branded build from contacting AyuGram's update channel.

## Separate CI

The desktop workflow runs on the vovagram-desktop branch with its own concurrency group. The Android workflow remains on daungram-material-rework and is not modified by the desktop setup.
