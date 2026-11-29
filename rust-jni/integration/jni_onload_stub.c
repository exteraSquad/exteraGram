/*
 * Drop-in replacement for the JNI_OnLoad / JNI_OnUnload portion of the former
 * TMessagesProj/jni/jni.c.
 *
 * The ten `org.telegram.messenger.Utilities` natives that used to live in
 * jni.c are now implemented in Rust (see ../crates/tmessages-jni). This file
 * only keeps the JVM-startup plumbing and fans out to the registration
 * routines that still live in C++ (tgnet / video / ffmpeg / voip), exactly as
 * the original did.
 *
 * Wiring: in TMessagesProj/jni/CMakeLists.txt, replace the `jni.c` entry in
 * add_library(${NATIVE_LIB} SHARED ...) with this file.
 *
 * The plugin-hooking branches (EXTERA_HOOK_EMBEDDED) from the original are
 * intentionally omitted: the plugin system is disabled for this rewrite.
 */

#include <jni.h>
#include <stdlib.h>
#include <time.h>

int registerNativeTgNetFunctions(JavaVM *vm, JNIEnv *env);
int videoOnJNILoad(JavaVM *vm, JNIEnv *env);
int tgvoipOnJNILoad(JavaVM *vm, JNIEnv *env);
int ffmpegOnJNILoad(JavaVM *vm, JNIEnv *env);

JNIEXPORT jint JNI_OnLoad(JavaVM *vm, void *reserved) {
    JNIEnv *env = 0;
    srand((unsigned) time(NULL));

    if ((*vm)->GetEnv(vm, (void **) &env, JNI_VERSION_1_6) != JNI_OK) {
        return -1;
    }

    if (videoOnJNILoad(vm, env) != JNI_TRUE) {
        return -1;
    }

    if (registerNativeTgNetFunctions(vm, env) != JNI_TRUE) {
        return -1;
    }

    if (ffmpegOnJNILoad(vm, env) != JNI_TRUE) {
        return -1;
    }

    tgvoipOnJNILoad(vm, env);

    return JNI_VERSION_1_6;
}

JNIEXPORT void JNI_OnUnload(JavaVM *vm, void *reserved) {
}
