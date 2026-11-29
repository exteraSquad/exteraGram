// CMake wiring for the Rust JNI staticlib.
//
// Include this from TMessagesProj/jni/CMakeLists.txt AFTER the ${NATIVE_LIB}
// target has been created, and add `jni_onload_stub.c` in place of `jni.c`.
// It pulls in the per-ABI libtmessages.a produced by android/build-android.sh.
//
// The archive is wrapped in --whole-archive so the `Java_*` entry points (which
// nothing references at link time) are actually emitted into the .so. The
// existing exports.map version script still hides every non-`Java_*` symbol,
// exactly like before, so the Rust runtime symbols stay private.

set(RUST_JNI_DIR "${CMAKE_CURRENT_SOURCE_DIR}/../../rust-jni"
    CACHE PATH "Path to the rust-jni workspace")

set(RUST_JNI_ARCHIVE
    "${RUST_JNI_DIR}/android/prebuilt/${ANDROID_ABI}/libtmessages.a")

if (NOT EXISTS "${RUST_JNI_ARCHIVE}")
    message(FATAL_ERROR
        "Rust JNI archive not found: ${RUST_JNI_ARCHIVE}\n"
        "Run rust-jni/android/build-android.sh first (ABIs: ${ANDROID_ABI}).")
endif()

add_library(tmessages_rust STATIC IMPORTED)
set_target_properties(tmessages_rust PROPERTIES
    IMPORTED_LOCATION "${RUST_JNI_ARCHIVE}")

target_link_libraries(${NATIVE_LIB}
    -Wl,--whole-archive tmessages_rust -Wl,--no-whole-archive)
