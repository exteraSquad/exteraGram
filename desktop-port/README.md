# exteraGram Desktop port workspace

This folder keeps Desktop-port work separate from Android source. The upstream checkout is deliberately not committed into this repository.

## Pinned upstream

`upstream.json` pins Telegram Desktop to a reviewed commit. Prepare a disposable worktree and apply local patches with:

```bash
./desktop-port/prepare_upstream.sh
```

The checkout is created under `desktop-port/.work/` (ignored by Git). Port changes belong in `desktop-port/patches/` as reviewable patches against that pinned commit. Updating upstream is an explicit rebase task, not an automatic floating-branch build.

## Linux build entry point

`build_linux.sh` targets Telegram Desktop's documented Docker build flow for Linux. Install Docker Engine and Poetry first, then run:

```bash
./desktop-port/build_linux.sh
```

The script fetches the pinned source and submodules, asks for the Telegram API ID and (hidden) API hash when they are not already in the environment, prepares the upstream build container, then builds. The script itself does not create a credentials file, but upstream CMake stores configuration in the local build cache—keep `desktop-port/.work/tdesktop/` private. To use environment variables, set `TDESKTOP_API_ID` and `TDESKTOP_API_HASH` only in your local shell. The resulting binary is under `desktop-port/.work/tdesktop/out/`.

The Linux build wrapper is available in `build_linux.sh`; Windows can use `build_windows.ps1` (or the detailed steps in [`BUILD_WINDOWS.md`](BUILD_WINDOWS.md)). The patch set is platform-neutral, but neither Windows nor macOS has been compiled here. It marks the About dialog as an unofficial fork and includes the required exteraGram source attribution link. The build disables upstream auto-updates to prevent the fork from being silently replaced by the official binary; future fork updates must be packaged separately. A successful build at this stage is a patched Telegram Desktop with the first exteraGram plugin hook, not full feature parity.

## Python plugin bridge prototype

`patches/0001-desktop-send-message-plugin-hook.patch` adds a Qt/C++ IPC bridge to Telegram Desktop's normal text send path. The bridge starts the Python host only when it finds plugin files, calls the exteraGram-style `on_send_message_hook`, waits asynchronously (up to five seconds), and then sends the modified text. A plugin can also cancel a send. If Python or a plugin fails, the original text is sent unchanged. The hook currently applies to plain text without formatting tags and maps the active Desktop session to its account index. It does not yet cover captions, edits, media, rich text, or other Android hooks.

`plugin_api.py` and `plugin_host.py` implement the **limited** plugin contract. The compatibility shim reuses the Android SDK names `base_plugin.BasePlugin`, `HookResult`, `HookStrategy`, and `AppEvent` (START/STOP), including the keyword `params=` contract, for simple event plugins. The host accepts trusted `.plugin` / `.py` files. It does not install declared `requirements`/pip packages or implement Android imports; plugins must use the standard library and Desktop subset for now. The app embeds the host and unpacks it at runtime. The send hook receives the actual Desktop account index and a JSON object with `chat_id` and `text`. By default, install plugins under Telegram Desktop's `AppLocalDataLocation/exteragram/plugins`; `EXTERAGRAM_PLUGIN_DIR` overrides the directory. On Windows packages, Python 3.11 x64 (matching the Android plugin SDK's interpreter version) is bundled next to the executable; `EXTERAGRAM_PYTHON` can override it. Linux builds currently use `python3` or `python` from PATH.

Plugins are automatically loaded when their files are present. For the first prototype, manually copy a `.plugin` file into Telegram Desktop's `AppLocalDataLocation/exteragram/plugins`; `EXTERAGRAM_PLUGIN_DIR` can point to a folder you control. The included prefix sample modifies every eligible plain-text send, so do not install it on an account unless you want that behavior. There is not yet a plugin management screen; add/remove files to enable/disable them. Plugin scripts execute arbitrary code with the user's OS permissions. Only install plugins you trust.

```bash
python3 desktop-port/plugin_host.py /path/to/plugins
```

Input line:

```json
{"id":1,"event":"send_message","account":0,"params":{"chat_id":"42","text":"hello"}}
```

A modified result returns the same request id and a replacement `params`; a cancelling hook returns `cancelled: true`. See `examples/prefix_outgoing.plugin` and `tests/test_plugin_host.py`.

Run the host tests with:

```bash
python3 -m unittest discover -s desktop-port/tests
```

### Important compatibility and security limits

- The Qt/C++ send hook is in a patch, but **has not been compiled or exercised inside the GUI client in this environment**. The Python protocol itself is covered by unit tests.
- Compatibility is source-level and limited to `BasePlugin`, the lifecycle callbacks, `add_on_send_message_hook`, and plain-text `on_send_message_hook`. Android Java APIs, Xposed/method hooks, Android UI widgets, Android lifecycle helpers, and classes such as `client_utils` are unavailable and cannot be made binary-compatible with this API.
- Python plugin code is arbitrary code running with the current user's operating-system permissions. The separate process is an isolation boundary from the C++ client, **not a security sandbox**. Only install plugins you trust. A plugin management/trust-warning screen still needs implementation.
- The Linux build wrapper follows upstream's documented Docker flow. Windows/macOS build wrappers and regression tests against a built GUI are not complete. No API credentials or user data are part of this workspace.
