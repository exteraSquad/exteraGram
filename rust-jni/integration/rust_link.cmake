# CMake wiring for the Rust JNI staticlib.
#
# Include this from TMessagesProj/jni/CMakeLists.txt after the ${NATIVE_LIB}
# target has been created, and add jni_onload_stub.c in place of jni.c.
# It pulls in the per-ABI libtmessages.a produced by android/build-android.sh.
#
# Force the JNI entry points into the shared library. Linking the archive
# normally lets the linker pull only those members and their dependencies;
# wrapping the entire Rust staticlib in --whole-archive also pulls in its copy
# of compiler-builtins, which conflicts with the other Rust staticlibs here.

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

set(RUST_JNI_EXPORTS
    Java_org_telegram_messenger_Utilities_aesCbcEncryption
    Java_org_telegram_messenger_Utilities_aesCbcEncryptionByteArray
    Java_org_telegram_messenger_Utilities_aesCtrDecryption
    Java_org_telegram_messenger_Utilities_aesCtrDecryptionByteArray
    Java_org_telegram_messenger_Utilities_aesIgeEncryption
    Java_org_telegram_messenger_Utilities_aesIgeEncryptionByteArray
    Java_org_telegram_messenger_Utilities_clearDir
    Java_org_telegram_messenger_Utilities_getDirSize
    Java_org_telegram_messenger_Utilities_getLastUsageFileTime
    Java_org_telegram_messenger_Utilities_pbkdf2
    Java_com_exteragram_messenger_plugins_utils_RustPluginBridge_nativeParseMetadata
    Java_com_exteragram_messenger_plugins_utils_RustPluginBridge_nativeSha256File
    Java_com_exteragram_messenger_plugins_utils_RustPluginBridge_nativeVersion)

foreach(symbol IN LISTS RUST_JNI_EXPORTS)
    target_link_options(${NATIVE_LIB} PRIVATE "-Wl,-u,${symbol}")
endforeach()

target_link_libraries(${NATIVE_LIB} tmessages_rust)
