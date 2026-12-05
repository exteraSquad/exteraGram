# Build the patched Desktop client on Windows

A single build-and-package entry point is available as `build_windows.ps1`; the steps below explain what it runs. It prompts for API credentials locally (the hash prompt is hidden), builds the pinned patched Telegram Desktop x64 target, then creates a ZIP containing the complete Release folder and source/license notices.

Run it from **x64 Native Tools / Developer PowerShell for Visual Studio 2022 or later** at the repository root:

```powershell
.\desktop-port\build_windows.ps1
```

The expected ZIP is `desktop-port/out/unofficial-telegram-desktop-extera-plugin-preview-win-x64.zip`; a `.sha256` file is written beside it. The executable, required companion files, and the build machine's Python 3.11 x64 runtime are bundled under `Telegram Desktop`, so the plugin host doesn't depend on Python being installed on the recipient's PC. CMake writes the API credentials to the local build cache; keep the `.work` folder private.

This is the upstream Telegram Desktop Windows build flow with exteraGram's patch set. It builds from the pinned commit in `upstream.json`.

## Requirements

- Windows 64-bit and Visual Studio 2022 or later with the Desktop C++ workload and Windows 10 SDK 10.0.26100.0.
- Git for Windows (including Git Bash), Python 3.10 on PATH (upstream build tools), plus the Python launcher and Python 3.11 x64 (bundled runtime for Android-derived plugins).
- A Telegram API ID and API hash created for your own application. Do not commit them or send them in chat.

## Prepare source and dependencies

Open **x64 Native Tools Command Prompt for VS 2026**, change to the repository root, and run:

```powershell
$env:TDESKTOP_WINDOWS_BUILD = "1"
bash desktop-port/prepare_upstream.sh
Remove-Item Env:\TDESKTOP_WINDOWS_BUILD
```

The script checks out the pinned upstream, initializes Windows-required submodules (without the Linux-only cppgir submodule), and applies `desktop-port/patches/*.patch`. The worktree is ignored at `desktop-port/.work/tdesktop`.

Then prepare upstream dependencies from the same Visual Studio developer shell:

```bat
cd desktop-port\.work\tdesktop
call Telegram\build\prepare\win.bat
```

## Configure and build

Still in the prepared source tree, configure the x64 target and build it:

```bat
cd Telegram
configure.bat x64 -D TDESKTOP_API_ID=YOUR_API_ID -D TDESKTOP_API_HASH=YOUR_API_HASH -D DESKTOP_APP_DISABLE_AUTOUPDATE=ON
cmake --build ..\out --config Release --target Telegram
```

The upstream output is normally under `desktop-port/.work/tdesktop/out/Release/`. Keep credentials private: the upstream configure step records configuration values in its local build cache, so do not distribute that cache or upload it to Git.

## Plugin prototype

The patch embeds the Python host in the executable and creates the plugin directory under Telegram Desktop's Qt `AppLocalDataLocation`. In Advanced settings, choose **Python plugins (experimental)** and confirm **Open plugin folder**, then install only trusted `.plugin` files there. The Windows package uses its bundled Python 3.11 runtime; `EXTERAGRAM_PYTHON` can override it. For a non-default plugin folder, set `EXTERAGRAM_PLUGIN_DIR` before launching `Telegram.exe`.

## Publish a downloadable GitHub prerelease

The repository workflow `.github/workflows/publish-desktop-preview.yml` builds the ZIP on a GitHub-hosted Windows runner and attaches both the ZIP and SHA-256 file to a prerelease. Before the first run, add repository Actions secrets named `TDESKTOP_API_ID` and `TDESKTOP_API_HASH` in **Settings → Secrets and variables → Actions**. This keeps credentials out of the repository and workflow inputs. The workflow starts automatically for updates to the Desktop port on this branch. For later manual runs (once the workflow is on the default branch), open **Actions → Publish unofficial Desktop preview → Run workflow**. After a successful build, the prerelease appears under **Releases**; the workflow artifact is also available for 14 days.

This build path has not yet been validated on Windows in this workspace. Full Xposed/Java plugin compatibility and a plugin management UI remain out of scope for this first patch.
