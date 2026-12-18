"""Compile untouched production Kotlin/Java and run deterministic cancellation tests.
Only external dependencies are stubbed. Generated sources/classes use a temporary directory.
"""
from __future__ import annotations
import argparse
import hashlib
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import textwrap

ROOT = Path(__file__).resolve().parents[2]
HERE = Path(__file__).resolve().parent
SOURCE = ROOT / "TMessagesProj/src/main/java/com/exteragram/messenger/translator"
PRODUCTION = [SOURCE / name for name in (
    "core/TranslationScope.java", "core/TranslationDispatcher.kt", "ChatTranslator.kt",
    "FormattedTranslation.kt", "core/HttpTranslator.kt", "core/BaseTranslator.kt",
    "core/ProviderLimits.kt", "core/TranslationError.kt",
)]
CASES = (
    "scope_identity", "queued_running_accounts", "purpose_isolation",
    "auto_account_dialogs", "account_lifecycle", "global_provider_gate",
    "cancel_during_build", "retry_queue_cooldown", "formatted_preparation",
    "formatted_finish_ui", "formatted_multi_chunk", "legacy_manual_scope",
    "global_cancel_all", "late_chat_callback", "cached_chat_lifecycle",
    "pre_registration_lifecycle", "provider_interval", "late_dispatcher_lifecycle",
    "pre_registration_auto", "pre_registration_auto_account", "pre_registration_global",
)
STUBS = {
    "android/os/SystemClock.kt": r'''
        package android.os
        import com.exteragram.messenger.translator.TestScheduler
        object SystemClock { @JvmStatic fun elapsedRealtime(): Long = TestScheduler.now }
    ''',
    "android/text/Html.kt": r'''
        @file:Suppress("UNUSED_PARAMETER")
        package android.text
        import org.xml.sax.XMLReader
        object Html {
            const val FROM_HTML_MODE_LEGACY = 0
            @JvmStatic fun fromHtml(source: String, flags: Int, images: Any?,
                handler: (Boolean, String, Any?, XMLReader) -> Unit): String =
                error("HTML parsing is outside this scope fixture")
        }
    ''',
    "androidx/core/text/HtmlEncode.kt": r'''
        package androidx.core.text
        fun String.htmlEncode(): String = replace("&", "&amp;").replace("<", "&lt;")
            .replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;")
    ''',
    "okhttp3/Transport.kt": r'''
        package okhttp3
        import java.io.Closeable
        import java.io.IOException
        import com.exteragram.messenger.translator.core.TranslationError
        class Request(val texts: List<String>, val html: Boolean)
        class Response(val texts: List<String>, val failure: TranslationError? = null,
            val code: Int = 200) : Closeable {
            fun header(name: String): String? = null
            override fun close() {}
        }
        interface Call {
            fun enqueue(callback: Callback)
            fun cancel()
            fun isCanceled(): Boolean
        }
        interface Callback {
            fun onFailure(call: Call, e: IOException)
            fun onResponse(call: Call, response: Response)
        }
        open class OkHttpClient {
            open fun newCall(request: Request): Call = error("Uncontrolled HTTP call")
        }
    ''',
    "org/telegram/messenger/Runtime.kt": r'''
        @file:Suppress("UNUSED_PARAMETER")
        package org.telegram.messenger
        import com.exteragram.messenger.translator.TestScheduler
        object AndroidUtilities {
            @JvmStatic fun runOnUIThread(runnable: Runnable) = TestScheduler.postUi(runnable)
        }
        class DispatchQueue {
            fun postRunnable(runnable: Runnable) = TestScheduler.postGlobal(runnable, 0)
            fun postRunnable(runnable: Runnable, delay: Long) = TestScheduler.postGlobal(runnable, delay)
            fun cancelRunnable(runnable: Runnable) = TestScheduler.cancelGlobal(runnable)
        }
        object Utilities {
            @JvmField val globalQueue = DispatchQueue()
            @JvmField val random = java.util.Random(0)
        }
        object UserConfig { @JvmField var selectedAccount = 0 }
        object FileLog {
            @JvmStatic fun e(error: Throwable) {}
            @JvmStatic fun d(message: String) {}
        }
        object LocaleController { @JvmStatic fun getString(id: Int): String = "Translation" }
        object R { object string { const val AutomaticTranslation = 1 } }
    ''',
    "org/telegram/tgnet/TLRPC.kt": r'''
        @file:Suppress("UNUSED_PARAMETER")
        package org.telegram.tgnet
        class SerializedData {
            constructor()
            constructor(bytes: ByteArray)
            fun toByteArray(): ByteArray = error("Entity serialization is outside fixture")
            fun readInt32(exception: Boolean): Int = error("Entity serialization is outside fixture")
            fun cleanup() {}
        }
        class TLRPC {
            class TL_textWithEntities {
                var text: String = ""
                var entities: ArrayList<MessageEntity> = ArrayList()
            }
            open class MessageEntity {
                var offset = 0
                var length = 0
                fun serializeToStream(output: SerializedData) { error("Entity serialization is outside fixture") }
                companion object {
                    @JvmStatic fun TLdeserialize(input: SerializedData, constructor: Int,
                        exception: Boolean): MessageEntity = error("Entity serialization is outside fixture")
                }
            }
            class TL_messageEntityBold : MessageEntity()
            class TL_messageEntityItalic : MessageEntity()
            class TL_messageEntityUnderline : MessageEntity()
            class TL_messageEntityStrike : MessageEntity()
            class TL_messageEntitySpoiler : MessageEntity()
            class TL_messageEntityBlockquote : MessageEntity()
            class TL_messageEntityTextUrl : MessageEntity()
            class TL_messageEntityCustomEmoji : MessageEntity() { var document: Any? = null }
        }
    ''',
    "com/exteragram/messenger/utils/network/ExteraHttpClient.kt": r'''
        package com.exteragram.messenger.utils.network
        object ExteraHttpClient { @JvmField val client = okhttp3.OkHttpClient() }
    ''',
    "com/exteragram/messenger/translator/TranslatorUtils.kt": r'''
        package com.exteragram.messenger.translator
        import com.exteragram.messenger.translator.core.BaseTranslator
        import com.exteragram.messenger.translator.core.TranslationError
        import org.telegram.tgnet.TLRPC
        object TranslatorUtils {
            lateinit var current: BaseTranslator
            @JvmStatic fun getCurrentTranslator(): BaseTranslator = current
            @JvmStatic fun primaryLanguageOf(language: String): String? = language.substringBefore('-')
            interface TranslateCallback {
                fun onSuccess(text: String)
                fun onSuccess(text: TLRPC.TL_textWithEntities) {}
                fun onFailed(error: TranslationError)
            }
        }
    ''',
}


def jar(cache: Path, group: str, artifact: str, version: str) -> Path:
    matches = list((cache / group / artifact / version).glob("*/*.jar"))
    if len(matches) != 1:
        raise SystemExit(f"Expected one cached {group}:{artifact}:{version} jar, found {matches}")
    return matches[0]


def digest_sources() -> dict[str, str]:
    return {str(path.relative_to(ROOT)): hashlib.sha256(path.read_bytes()).hexdigest()
            for path in PRODUCTION}


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--case", action="append", choices=CASES, dest="cases")
    parser.add_argument("--repeat", type=int, default=2)
    parser.add_argument("--cache", type=Path,
                        default=Path.home() / ".gradle/caches/modules-2/files-2.1")
    args = parser.parse_args()
    if args.repeat < 1:
        parser.error("--repeat must be positive")
    java, javac = shutil.which("java"), shutil.which("javac")
    if not java or not javac:
        raise SystemExit("JDK java and javac must be available on PATH")
    kotlin = "org.jetbrains.kotlin"
    stdlib = jar(args.cache, kotlin, "kotlin-stdlib", "2.3.20")
    annotations = jar(args.cache, "org.jetbrains", "annotations", "13.0")
    compiler = [jar(args.cache, kotlin, artifact, version) for artifact, version in (
        ("kotlin-compiler-embeddable", "2.3.20"), ("kotlin-stdlib", "2.3.20"),
        ("kotlin-script-runtime", "2.3.20"), ("kotlin-reflect", "1.6.10"),
        ("kotlin-daemon-embeddable", "2.3.20"),
    )] + [jar(args.cache, "org.jetbrains.kotlinx", "kotlinx-coroutines-core-jvm", "1.8.0"), annotations]
    before = digest_sources()
    version = subprocess.run([java, "-version"], capture_output=True, text=True, check=True)
    print(version.stderr.splitlines()[0], flush=True)
    print("Kotlin compiler: 2.3.20; JVM target: 17; real production inputs:", flush=True)
    for path, sha in before.items():
        print(f"  {path} SHA256={sha}", flush=True)
    passed = failed = 0
    try:
        with tempfile.TemporaryDirectory(prefix="exteragram-http-scope-") as temporary:
            temporary = Path(temporary)
            classes = temporary / "classes"
            classes.mkdir()
            stubs = []
            for name, source in STUBS.items():
                path = temporary / "stubs" / name
                path.parent.mkdir(parents=True, exist_ok=True)
                path.write_text(textwrap.dedent(source), encoding="utf-8")
                stubs.append(path)
            subprocess.run([javac, "--release", "17", "-d", str(classes), str(PRODUCTION[0])], check=True)
            runtime_cp = os.pathsep.join(map(str, (classes, stdlib, annotations)))
            command = [java, "-cp", os.pathsep.join(map(str, compiler)),
                       "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler", "-jvm-target", "17",
                       "-no-stdlib", "-no-reflect", "-nowarn", "-classpath", runtime_cp,
                       "-d", str(classes)]
            command += [str(path) for path in PRODUCTION[1:] + stubs + [HERE / "ScopeHarness.kt"]]
            subprocess.run(command, check=True)
            print("COMPILED: 7 untouched production Kotlin files + real TranslationScope.java", flush=True)
            for iteration in range(1, args.repeat + 1):
                for case in args.cases or CASES:
                    result = subprocess.run([java, "-ea", "-cp", runtime_cp,
                        "com.exteragram.messenger.translator.ScopeHarnessKt", case],
                        text=True, capture_output=True)
                    label = result.stdout.strip() or f"FAIL {case} (details on stderr)"
                    print(f"[repeat {iteration}] {label}", flush=True)
                    if result.returncode:
                        failed += 1
                        print(result.stderr.strip(), file=sys.stderr, flush=True)
                    else:
                        passed += 1
    finally:
        if before != digest_sources():
            raise SystemExit("Production sources changed during compilation/testing; rerun against a stable revision")
    print(f"SUMMARY: {passed} passed, {failed} failed; production SHA256 unchanged", flush=True)
    return int(failed != 0)


if __name__ == "__main__":
    raise SystemExit(main())
