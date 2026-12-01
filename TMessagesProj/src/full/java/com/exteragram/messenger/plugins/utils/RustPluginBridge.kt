/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.plugins.utils

import androidx.annotation.Keep
import org.telegram.messenger.FileLog

/**
 * Bridge to the Rust plugin-runtime fast paths (see `rust-jni/`).
 *
 * These helpers accelerate the Python plugin engine's hot startup work —
 * metadata parsing for every `.py` plugin and SHA-256 verification of fetched
 * SDK archives — without changing the plugin contract. Every method is
 * advisory: it returns `null` on any failure, and callers keep their original
 * JVM/Python implementation as the fallback. That means the app behaves exactly
 * as before even if the native library is missing or a construct is unsupported.
 */
@Keep
object RustPluginBridge {
    private val available: Boolean by lazy {
        try {
            // Already loaded by NativeLoader during ApplicationLoader.onCreate;
            // loadLibrary is idempotent and just resolves the handle here.
            System.loadLibrary("tmessages.49")
            true
        } catch (t: Throwable) {
            FileLog.e("RustPluginBridge unavailable", t)
            false
        }
    }

    @JvmStatic
    external fun nativeParseMetadata(path: String): Array<String>?

    @JvmStatic
    external fun nativeSha256File(path: String): String?

    @JvmStatic
    external fun nativeVersion(): String?

    /** Identifier of the linked Rust layer, or null when it is unavailable. */
    @JvmStatic
    fun version(): String? = if (available) runCatching { nativeVersion() }.getOrNull() else null

    /**
     * Parse plugin metadata in Rust. Returns a flat `[key0, value0, key1, …]`
     * array, or null to request the Python fallback.
     */
    @JvmStatic
    fun parseMetadataFlat(path: String): Array<String>? =
        if (available) runCatching { nativeParseMetadata(path) }.getOrNull() else null

    /** SHA-256 of a file as lowercase hex, or null to use the JVM fallback. */
    @JvmStatic
    fun sha256File(path: String): String? =
        if (available) runCatching { nativeSha256File(path) }.getOrNull() else null
}
