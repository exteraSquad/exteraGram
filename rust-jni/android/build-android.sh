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

ndk_root="${ANDROID_NDK_HOME:-${ANDROID_NDK_ROOT:-}}"
host_tag="${ANDROID_NDK_HOST_TAG:-}"
if [ -z "$host_tag" ]; then
    case "$(uname -s)" in
        Linux*) host_tag="linux-x86_64" ;;
        Darwin*) host_tag="darwin-x86_64" ;;
        MINGW*|MSYS*|CYGWIN*) host_tag="windows-x86_64" ;;
        *) echo "error: set ANDROID_NDK_HOST_TAG for this host" >&2; exit 1 ;;
    esac
fi
llvm_objcopy="$ndk_root/toolchains/llvm/prebuilt/$host_tag/bin/llvm-objcopy"
if [ ! -x "$llvm_objcopy" ]; then
    echo "error: llvm-objcopy not found: $llvm_objcopy" >&2
    exit 1
fi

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
    # Another Rust staticlib (tlottie) is linked into the same .so and already
    # provides rust_eh_personality. Keep the Rust JNI copy local to its archive.
    "$llvm_objcopy" --localize-symbol=rust_eh_personality \
        "$out/$abi/libtmessages.a"
done

echo "Done. Staged staticlibs in $out/<abi>/libtmessages.a"
