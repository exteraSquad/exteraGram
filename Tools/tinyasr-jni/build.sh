#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/../.." && pwd)"
OUT_DIR="$REPO_ROOT/TMessagesProj/jniLibs"

if [ -z "${ANDROID_NDK_HOME:-}" ]; then
    if [ -d "${ANDROID_HOME:-}/ndk" ]; then
        ANDROID_NDK_HOME="$(ls -d "${ANDROID_HOME}"/ndk/* 2>/dev/null | sort -V | tail -n 1)"
    fi
fi

: "${ANDROID_NDK_HOME:?Set ANDROID_NDK_HOME to the Android NDK directory}"

TOOLCHAIN="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin"
if [ ! -d "$TOOLCHAIN" ]; then
    TOOLCHAIN="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/darwin-x86_64/bin"
fi

export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$TOOLCHAIN/aarch64-linux-android24-clang"
export CARGO_TARGET_ARMV7_LINUX_ANDROIDEABI_LINKER="$TOOLCHAIN/armv7a-linux-androideabi24-clang"
export CARGO_TARGET_I686_LINUX_ANDROID_LINKER="$TOOLCHAIN/i686-linux-android24-clang"
export CARGO_TARGET_X86_64_LINUX_ANDROID_LINKER="$TOOLCHAIN/x86_64-linux-android24-clang"

export CARGO_TARGET_AARCH64_LINUX_ANDROID_RUSTFLAGS="-C link-arg=-Wl,-z,max-page-size=16384"
export CARGO_TARGET_ARMV7_LINUX_ANDROIDEABI_RUSTFLAGS="-C target-feature=+neon"
export CARGO_TARGET_X86_64_LINUX_ANDROID_RUSTFLAGS="-C link-arg=-Wl,-z,max-page-size=16384"

cd "$SCRIPT_DIR"

cargo build --release --target aarch64-linux-android
echo "arm64 done"

cargo build --release --target armv7-linux-androideabi
echo "armv7 done"

cargo build --release --target i686-linux-android
echo "i686 done"

cargo build --release --target x86_64-linux-android
echo "x86_64 done"

mkdir -p "$OUT_DIR/arm64-v8a" "$OUT_DIR/armeabi-v7a" "$OUT_DIR/x86" "$OUT_DIR/x86_64"

cp target/aarch64-linux-android/release/libetgtinyasr.so "$OUT_DIR/arm64-v8a/libetgtinyasr.so"
cp target/armv7-linux-androideabi/release/libetgtinyasr.so "$OUT_DIR/armeabi-v7a/libetgtinyasr.so"
cp target/i686-linux-android/release/libetgtinyasr.so "$OUT_DIR/x86/libetgtinyasr.so"
cp target/x86_64-linux-android/release/libetgtinyasr.so "$OUT_DIR/x86_64/libetgtinyasr.so"

echo "All targets built successfully"
