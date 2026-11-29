# FenixGram — Rust JNI layer

This directory is the **from-scratch Rust reimplementation of FenixGram's
app-owned native code**. FenixGram is the exteraGram / Telegram-for-Android
source tree; the native code that used to live in `TMessagesProj/jni/*.{c,cpp,cc}`
is being rebuilt module-by-module in Rust and exposed to the unchanged Java/Kotlin
app through JNI.

The **plugin system is disabled** for this rewrite (the Python/plugin runtimes
and plugin crash hook are out of scope).

> **Status:** Module 1 complete — the whole of `jni.c` (the ten
> `org.telegram.messenger.Utilities` natives) is reimplemented in Rust, built,
> and unit-tested against OpenSSL / an independent oracle. See
> [`PORTING_STATUS.md`](PORTING_STATUS.md) for the full roadmap. This is an
> incremental migration, not a finished replacement of all ~million lines of
> the client.

## What is ported so far (`jni.c` → Rust)

| JNI symbol (`Java_org_telegram_messenger_Utilities_*`) | Rust implementation |
|---|---|
| `aesIgeEncryption` (ByteBuffer) | `aes_modes::ige_encrypt/decrypt` |
| `aesIgeEncryptionByteArray` | `aes_modes::ige_encrypt/decrypt` |
| `aesCtrDecryption` (ByteBuffer) | `aes_modes::ctr128` |
| `aesCtrDecryptionByteArray` | `aes_modes::ctr_seek` |
| `aesCbcEncryption` (ByteBuffer) | `aes_modes::cbc_encrypt/decrypt` |
| `aesCbcEncryptionByteArray` | `aes_modes::cbc_encrypt/decrypt` |
| `pbkdf2` | `crypto::pbkdf2_hmac_sha512` |
| `getDirSize` | `fs_scan::dir_size` |
| `clearDir` | `fs_scan::clear_dir` |
| `getLastUsageFileTime` | `fs_scan::last_usage_file_time` |

`JNI_OnLoad` / `JNI_OnUnload` stay in a small C shim
([`integration/jni_onload_stub.c`](integration/jni_onload_stub.c)) because they
only fan out to the tgnet / video / ffmpeg / voip registration routines that are
still C++. Keeping JVM-startup plumbing in C avoids fragile raw-JVM FFI and
keeps this crate focused on the crypto/FS leaves.

### Fidelity notes

* AES-IGE / CTR / CBC reproduce the exact OpenSSL semantics used in the original
  (`AES_ige_encrypt`, `AES_ctr128_encrypt`, `AES_cbc_encrypt`), including the
  "seekable" CTR variant in `aesCtrDecryptionByteArray` where the low 32 bits of
  the IV encode the absolute 16-byte block index.
* `aesCbcEncryptionByteArray` deliberately **ignores `offset`**, matching the
  original (which always operates from index 0 over `length`).
* PBKDF2 is HMAC-SHA512 with a 64-byte block, matching `PKCS5_PBKDF2_HMAC`.
* Directory scanning reproduces the original document-type filters
  (`music` / `emoji` / `temp` / `other`) and the `.`-prefix skip verbatim.
* Byte-array natives currently copy in/out via `GetByteArrayRegion`. This is
  correct but not zero-copy; a later pass can switch to `GetPrimitiveArrayCritical`.
  Direct `ByteBuffer` natives operate in place on native memory (zero-copy).

## Layout

```
rust-jni/
├── Cargo.toml                     workspace
├── rust-toolchain.toml            pins stable + Android targets
├── crates/tmessages-jni/          the cdylib/staticlib crate
│   ├── src/{lib,aes_modes,crypto,fs_scan,jni_exports}.rs
│   └── tests/{crypto_vectors,fs_scan}.rs
├── integration/
│   ├── jni_onload_stub.c          replaces jni.c in the native build
│   └── rust_link.cmake            links libtmessages.a into libtmessages.49.so
└── android/
    └── build-android.sh           cargo-ndk build → prebuilt/<abi>/libtmessages.a
```

## Host tests

```bash
cd rust-jni
cargo test        # 16 tests: AES-IGE/CTR/CBC vs OpenSSL, PBKDF2 vs OpenSSL, fs scan
```

CTR/CBC/PBKDF2 vectors were generated with OpenSSL 3.5; the IGE vector with
`../tools/ige_oracle.pl`, an independent step-by-step implementation on top of
OpenSSL's AES-256-ECB primitive (OpenSSL has no IGE mode).

## Building for Android

```bash
# one-time
rustup target add aarch64-linux-android armv7-linux-androideabi \
                  x86_64-linux-android i686-linux-android
cargo install cargo-ndk
export ANDROID_NDK_HOME=/path/to/android-ndk

# stage per-ABI staticlibs
./android/build-android.sh
```

`libtmessages.a` is emitted per target and copied to
`android/prebuilt/<abi>/libtmessages.a`.

## Wiring into `TMessagesProj/jni/CMakeLists.txt`

1. In the `add_library(${NATIVE_LIB} SHARED ...)` source list, replace `jni.c`
   with `../rust-jni/integration/jni_onload_stub.c`.
2. After the target is created, `include()` [`integration/rust_link.cmake`]
   (which links the Rust archive with `--whole-archive`, so the `Java_*` entry
   points survive into `libtmessages.49.so`).
3. The existing `exports.map` version script continues to export only `Java_*` /
   `JNI_OnLoad` / `JNI_OnUnload` and hide everything else, so Rust runtime
   symbols stay private.

No Java or Kotlin changes are required: the exported symbol names and parameter
order match the `native` declarations in `org.telegram.messenger.Utilities`
exactly (verified against the original `jni.c`).

## Why this shape

The final shared library, `libtmessages.49.so`, is a single `.so` that links a
large set of vendored static libraries (TDLib, tgnet, tgcalls/WebRTC, FFmpeg,
OpenSSL, RLottie, SQLite, libvpx, …). Those are third-party engines and are
**linked as-is**, not reimplemented. The "app-owned" code is the top-level
`jni/*.c{,pp,cc}` glue and algorithms — that is what this project ports to Rust,
one file at a time, while the vendored engines stay where they are.
