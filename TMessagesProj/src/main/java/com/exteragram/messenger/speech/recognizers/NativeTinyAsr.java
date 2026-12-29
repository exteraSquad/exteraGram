/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.speech.recognizers;

import org.telegram.messenger.FileLog;

public final class NativeTinyAsr {
    private static volatile Boolean loaded;

    private NativeTinyAsr() {
    }

    public static synchronized boolean loadLibraries() {
        if (loaded == null) {
            try {
                System.loadLibrary("etgtinyasr");
                loaded = true;
            } catch (Throwable e) {
                FileLog.e(e);
                loaded = false;
            }
        }
        return loaded;
    }

    public static native int pinBigCores();

    public static native long loadModel(String modelPath, String vadPath, String paraPath, int threads);

    public static native void freeModel(long modelPtr);

    public static native long startFile(long modelPtr, String language, int beam);

    public static native void pushFileAudio(long filePtr, float[] pcm, int length);

    public static native void finishFile(long filePtr);

    public static native String nextFileChunk(long filePtr);

    public static native void freeFile(long filePtr);
}
