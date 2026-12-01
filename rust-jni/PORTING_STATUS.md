# Porting status — app-owned native → Rust

Scope: the JNI layer only. The Java/Kotlin app and the vendored C/C++ engines
are left untouched. The single shared library `libtmessages.49.so` is produced by
CMake, which compiles the app-owned sources below and links a large set of
vendored static libraries. We replace the **app-owned** sources with Rust, one
file at a time.

Status legend: **Done** (reimplemented + tested) · **Next** · **Planned** ·
**Skip** (out of scope) · **Vendored** (link as-is, not reimplemented).

## App-owned sources (in `TMessagesProj/jni/`)

| Source | Native surface | Status | Depends on | Notes |
|---|---|---|---|---|
| `jni.c` | 10 × `Utilities` (AES IGE/CTR/CBC, PBKDF2, dir size/clear) + `JNI_OnLoad` | **Done** | — | Crypto + FS ported & tested; `JNI_OnLoad` kept in `integration/jni_onload_stub.c`, including the re-enabled `EXTERA_HOOK_EMBEDDED` branch. |
| plugin metadata (`plugins-pysdk/extera_utils/metadata_parser.py`) | `RustPluginBridge.nativeParseMetadata` | **Done** | — | Fast, conservative reimplementation + mtime cache; differential fixtures from the real Python parser. |
| plugin hashing (`SignedArtifact.sha256Hex`) | `RustPluginBridge.nativeSha256File` | **Done** | — | SHA-256 file streaming; `MessageDigest` remains the fallback. |
| `fast-edge.cpp` | edge detector (internal, called by `image.cpp`) | **Next** | — | Pure algorithm; bundle with `image.cpp`. |
| `genann.c` | tiny feed-forward NN (internal, used by OCR) | **Next** | — | Pure C, small; port alongside `secureid_ocr.cpp`. |
| `utilities.cpp` | `readlink`, `readlinkFd`, `setupNativeCrashesListener` | **Next** | breakpad | `readlink*` trivial; crash listener needs breakpad linkage (keep C for now). |
| `image.cpp` | 16 × `Utilities` image helpers (blur, stackBlur, gradients, QR backdrop, alpha ops, `saveProgressiveJpeg`, libyuv scale, …) | Planned | libyuv, libjpeg, fast-edge | Large (≈91 KB); port in slices, starting with blur/average/alpha. |
| `SqliteWrapper.cpp` | `SQLiteDatabase/Cursor/PreparedStatement` JNI | Planned | sqlite3 (vendored C) | Handle contract (`sqlite3*` / `sqlite3_stmt*`) — FFI to bundled sqlite, not a rewrite of sqlite. |
| `audio.c` | `MediaController`, `AudioRecorderNative`, `AudioNoiseSuppressor`, `FfmpegAudioWaveformLoader` | Planned | Opus, FFmpeg, rnnoise | Waveform / opus crop/join + recorder. |
| `webm_encoder.c` | `WebmEncoder` | Planned | libwebm / libvpx | |
| `gifvideo.cpp` | `AnimatedFileNative` (video frame decode) | Planned | FFmpeg | |
| `lottie.cpp` | `RLottieNative` | Planned | rlottie (`tlottie`) | Thin FFI over the vendored rlottie. |
| `ffmpeg_jni.cc` | androidx media3 FFmpeg audio/video decoders | Planned | FFmpeg | Bridges ExoPlayer/Media3 to libav*. |
| `secureid_ocr.cpp` | `MrzRecognizer` (binarize, corners, recognize) | Planned | genann | |
| `TgNetWrapper.cpp` | `registerNativeTgNetFunctions`, `native_test_AuthAuthorization` | Planned | tgnet | Keeps the vendored `tgnet` engine; Rust owns the JNI shim. |
| `tde2e/bridge.cpp` | TDLib end-to-end crypto bridge | Planned | TDLib (`td`) | |
| `vpx_mem_wrapper.c` | libvpx allocator wrappers | Planned | libvpx | Small. |
| `intro/IntroRenderer.c` | `Intro` (onSurface*, textures, draw) | Planned | OpenGL ES / EGL | |
| prisma bridge (`prisma/bridge/*.cpp`) | `PrismaHighlighter` | Planned | prisma engine | |
| `twidget/*` | HTML widget sandbox (`WidgetSandboxNative`, client sources) | Planned | — | Separate `libtwidget.so` + client `twidget_client_sources`. |
| `SensitiveRequestPolicy.cpp`, `SensitiveRequestSwitch.cpp` | internal policy/switch (no direct `Java_` exports) | Planned | — | Audit JNI registration path before porting. |
| `native_crash_handler.cpp` | `com.exteragram.messenger.plugins.utils.NativeCrashHandler.init` | Keep (C) | — | Plugin system is **enabled**; the crash hook stays in C++ and `JNI_OnLoad` still runs the `EXTERA_HOOK_EMBEDDED` branch. |
| `tests.cpp` | native test helpers (`nativeTest*`) | Skip | tgnet | Dev/test only. |

## Vendored engines — link as-is, never reimplemented

These are third-party or upstream-internal engines compiled into the final `.so`.
Reimplementing them is out of scope; the Rust layer calls them over FFI where a
shim is needed.

`td` (TDLib) · `tgnet` · `tgcalls` / `webrtc` / `voip` · FFmpeg (`prebuild` +
`third_party/ffmpeg`) · OpenSSL / BoringSSL · `rlottie` / `tlottie` · `sqlite` ·
`lz4` · `libvpx` · `libdav1d` · `opus` / `opusfile` / `ogg` (xiph) · `libyuv` ·
breakpad · prisma engine · wallet engine.

## Suggested port order

1. **`jni.c`** — done.
2. Pure algorithms & leaf FFI: `fast-edge.cpp`, `genann.c`, `utilities.cpp`
   (`readlink*`), `vpx_mem_wrapper.c`, `SqliteWrapper.cpp`.
3. Image: `image.cpp` (with `fast-edge`), then `secureid_ocr.cpp`.
4. Media: `audio.c`, `webm_encoder.c`, `gifvideo.cpp`, `lottie.cpp`,
   `ffmpeg_jni.cc`.
5. Remaining: `TgNetWrapper.cpp`, `tde2e/bridge.cpp`, prisma bridge, `intro`,
   `twidget`.

Each step keeps the same JNI symbol names so the Java/Kotlin app never changes,
and each step's pure logic gets host-side tests where an independent oracle
exists (OpenSSL, reference algorithms, or fixtures from the C original).
