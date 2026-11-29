#!/usr/bin/env bash
# Cross-compile the Rust JNI staticlib for Android and stage one libtmessages.a
# per ABI under android/prebuilt/<abi>/, ready for the CMake build to link.
#
# Prerequisites:
#   rustup target add aarch64-linux-android armv7-linux-androideabi \
#                     x86_64-linux-android i686-linux-android
#   cargo install cargo-ndk
#   ANDROID_NDK_HOME (or ANDROID_NDK_ROOT) pointing at NDK r26+ (29.x used upstream)
#
# Usage:
#   ./android/build-android.sh                 # all four ABIs
#   ABIS="arm64-v8a armeabi-v7a" ./android/build-android.sh
set -euo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
cd "$here/.."   # workspace root (rust-jni/)

if [ -z "${ANDROID_NDK_HOME:-}" ] && [ -z "${ANDROID_NDK_ROOT:-}" ]; then
    echo "error: set ANDROID_NDK_HOME (or ANDROID_NDK_ROOT) to your NDK path" >&2
    exit 1
fi

out="$here/prebuilt"
mkdir -p "$out"

declare -A ABI2TRIPLE=(
    [arm64-v8a]=aarch64-linux-android
    [armeabi-v7a]=armv7-linux-androideabi
    [x86]=i686-linux-android
    [x86_64]=x86_64-linux-android
)

ABIS="${ABIS:-arm64-v8a armeabi-v7a x86 x86_64}"

for abi in $ABIS; do
    triple="${ABI2TRIPLE[$abi]:-}"
    if [ -z "$triple" ]; then
        echo "error: unknown ABI '$abi'" >&2
        exit 1
    fi
    echo ">> building $abi ($triple)"
    cargo ndk -t "$abi" build --release --lib
    mkdir -p "$out/$abi"
    cp "target/$triple/release/libtmessages.a" "$out/$abi/libtmessages.a"
done

echo "Done. Staged staticlibs in $out/<abi>/libtmessages.a"
