/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.translator

import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.UserConfig

import com.exteragram.messenger.translator.core.BaseTranslator
import com.exteragram.messenger.translator.core.HttpTranslator
import com.exteragram.messenger.translator.core.ProviderLimits
import com.exteragram.messenger.translator.core.TranslationDispatcher
import com.exteragram.messenger.translator.core.TranslationError
import com.exteragram.messenger.translator.core.TranslationPurpose
import com.exteragram.messenger.translator.core.TranslationScope

object ChatTranslator {

    fun interface Callback {
        fun onResult(results: List<String?>, error: TranslationError?)
    }

    private const val CACHE_LIMIT = 300
    @Volatile
    internal var cacheGeneration = 0L
        private set

    private val cache = object : LinkedHashMap<String, String>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, String>) = size > CACHE_LIMIT
    }

    private class Piece(val messageIndex: Int, val text: String) {
        var translated: String? = null
    }

    private class TranslationJob(val scope: TranslationScope, val callback: Callback) {
        var cancelled = false
        var finished = false
    }

    private val jobsLock = Any()
    private val jobs = HashSet<TranslationJob>()

    private fun cancelJobs(account: Int?, dialogId: Long?, purpose: Int?) {
        synchronized(jobsLock) {
            for (job in jobs) {
                if (job.scope.matches(account, dialogId, purpose)) job.cancelled = true
            }
        }
    }

    private fun finish(job: TranslationJob, results: List<String?>, error: TranslationError?) {
        val cancelled = synchronized(jobsLock) {
            if (job.finished) return
            job.finished = true
            jobs.remove(job)
            job.cancelled || !job.scope.isCurrent()
        }
        job.callback.onResult(if (cancelled) results.map { null } else results, if (cancelled) TranslationError.Cancelled else error)
    }

    @JvmStatic
    fun translate(dialogId: Long, texts: List<String>, toLang: String, callback: Callback) =
        translate(UserConfig.selectedAccount, dialogId, TranslationPurpose.MANUAL, texts, toLang, TranslatorUtils.getCurrentTranslator(), "auto", false, false, cacheGeneration, callback)

    @JvmStatic
    fun translate(dialogId: Long, texts: List<String>, toLang: String, current: BaseTranslator, callback: Callback) =
        translate(UserConfig.selectedAccount, dialogId, TranslationPurpose.MANUAL, texts, toLang, current, "auto", false, false, cacheGeneration, callback)

    internal fun translate(
        dialogId: Long, texts: List<String>, toLang: String, current: BaseTranslator,
        fromLang: String, html: Boolean, priority: Boolean, generation: Long, callback: Callback
    ) = translate(UserConfig.selectedAccount, dialogId, TranslationPurpose.MANUAL, texts, toLang, current, fromLang, html, priority, generation, callback)

    internal fun translate(
        account: Int, dialogId: Long, purpose: Int, texts: List<String>, toLang: String, current: BaseTranslator,
        fromLang: String, html: Boolean, priority: Boolean, generation: Long, callback: Callback
    ) {
        val job = TranslationJob(TranslationScope(account, dialogId, purpose), callback)
        synchronized(jobsLock) { jobs.add(job) }
        if (current !is HttpTranslator) {
            AndroidUtilities.runOnUIThread { finish(job, arrayOfNulls<String>(texts.size).toList(), TranslationError.Fatal) }
            return
        }
        val translator: HttpTranslator = current
        val limits = translator.limits

        val results = arrayOfNulls<String>(texts.size)
        val pieces = ArrayList<Piece>()
        for (i in texts.indices) {
            val text = texts[i]
            if (text.isBlank()) {
                results[i] = text
                continue
            }
            val cached = synchronized(cache) { cache[cacheKey(translator, fromLang, toLang, html, text)] }
            if (cached != null) {
                results[i] = cached
                continue
            }
            for (part in if (html) listOf(text) else split(text, limits.maxCharsPerText)) {
                pieces.add(Piece(i, part))
            }
        }

        if (pieces.isEmpty()) {
            AndroidUtilities.runOnUIThread { finish(job, results.toList(), null) }
            return
        }

        val chunks = chunk(pieces, limits)
        var remaining = chunks.size
        var firstError: TranslationError? = null

        val wasCancelled = synchronized(jobsLock) {
            if (job.cancelled || !job.scope.isCurrent()) {
                true
            } else {
                for (chunk in chunks) {
                    TranslationDispatcher.enqueue(
                        translator, account, dialogId, purpose,
                        chunk.map { it.text },
                        fromLang,
                        toLang,
                        priority,
                        html
                    ) { translated, error ->
                        if (translated != null && translated.size == chunk.size) {
                            for (i in chunk.indices) {
                                chunk[i].translated = translated[i]
                            }
                        } else if (error is TranslationError.Cancelled || firstError == null) {
                            firstError = error ?: TranslationError.Transient
                        }
                        remaining--
                        if (remaining == 0) {
                            assemble(translator, fromLang, toLang, html, texts, pieces, results, generation)
                            finish(job, results.toList(), firstError)
                        }
                    }
                }
                false
            }
        }
        if (wasCancelled) {
            AndroidUtilities.runOnUIThread { finish(job, arrayOfNulls<String>(texts.size).toList(), TranslationError.Cancelled) }
        }
    }

    @JvmStatic
    fun cancelAuto(account: Int, dialogId: Long) {
        cancelJobs(account, dialogId, TranslationPurpose.AUTO)
        FormattedTranslation.cancelScope(account, dialogId, TranslationPurpose.AUTO)
        TranslationDispatcher.cancelScope(account, dialogId, TranslationPurpose.AUTO)
    }

    @JvmStatic
    fun cancelAutoAccount(account: Int) {
        cancelJobs(account, null, TranslationPurpose.AUTO)
        FormattedTranslation.cancelScope(account, null, TranslationPurpose.AUTO)
        TranslationDispatcher.cancelScope(account, null, TranslationPurpose.AUTO)
    }

    @JvmStatic
    fun cancelAccount(account: Int) {
        TranslationScope.invalidateAccount(account)
        cancelJobs(account, null, null)
        FormattedTranslation.cancelScope(account, null, null)
        TranslationDispatcher.cancelScope(account, null, null)
    }

    @JvmStatic
    fun cancel(dialogId: Long) {
        cancelJobs(null, dialogId, null)
        FormattedTranslation.cancel(dialogId)
        TranslationDispatcher.cancel(dialogId)
    }

    @JvmStatic
    fun cancelAll() {
        cancelJobs(null, null, null)
        FormattedTranslation.cancelScope(null, null, null)
        TranslationDispatcher.cancelAll()
    }

    @JvmStatic
    fun clearCache() {
        synchronized(cache) {
            cacheGeneration++
            cache.clear()
        }
    }

    internal fun invalidate(translator: BaseTranslator, fromLang: String, toLang: String, text: String) {
        synchronized(cache) { cache.remove(cacheKey(translator, fromLang, toLang, true, text)) }
    }

    private fun assemble(
        translator: HttpTranslator,
        fromLang: String,
        toLang: String,
        html: Boolean,
        texts: List<String>,
        pieces: List<Piece>,
        results: Array<String?>,
        generation: Long
    ) {
        val joined = StringBuilder()
        var index = 0
        while (index < pieces.size) {
            val messageIndex = pieces[index].messageIndex
            var end = index
            var complete = true
            while (end < pieces.size && pieces[end].messageIndex == messageIndex) {
                if (pieces[end].translated == null) {
                    complete = false
                }
                end++
            }
            if (complete) {
                joined.setLength(0)
                for (i in index until end) {
                    val original = pieces[i].text
                    val translated = pieces[i].translated ?: continue
                    if (html) {
                        joined.append(translated)
                    } else if (original.isBlank()) {
                        joined.append(original)
                    } else {
                        joined.append(original.takeWhile { it.isWhitespace() })
                        joined.append(translated.trim())
                        joined.append(original.takeLastWhile { it.isWhitespace() })
                    }
                }
                val value = joined.toString()
                results[messageIndex] = value
                synchronized(cache) {
                    if (generation == cacheGeneration) {
                        cache[cacheKey(translator, fromLang, toLang, html, texts[messageIndex])] = value
                    }
                }
            }
            index = end
        }
    }

    private fun split(text: String, limit: Int): List<String> {
        if (text.length <= limit) {
            return listOf(text)
        }
        val parts = ArrayList<String>()
        var start = 0
        while (start < text.length) {
            if (text.length - start <= limit) {
                parts.add(text.substring(start))
                break
            }
            val end = start + limit
            var cut = text.lastIndexOf('\n', end - 1)
            if (cut <= start) {
                cut = text.lastIndexOf(' ', end - 1)
            }
            if (cut <= start) {
                cut = end
            } else {
                cut++
            }
            if (cut < text.length && Character.isHighSurrogate(text[cut - 1]) && Character.isLowSurrogate(text[cut])) cut--
            parts.add(text.substring(start, cut))
            start = cut
        }
        return parts
    }

    private fun chunk(pieces: List<Piece>, limits: ProviderLimits): List<List<Piece>> {
        val chunks = ArrayList<List<Piece>>()
        var current = ArrayList<Piece>()
        var chars = 0
        for (piece in pieces) {
            if (current.isNotEmpty() &&
                (current.size >= limits.maxTextsPerRequest || chars + piece.text.length > limits.maxCharsPerRequest)
            ) {
                chunks.add(current)
                current = ArrayList()
                chars = 0
            }
            current.add(piece)
            chars += piece.text.length
        }
        if (current.isNotEmpty()) {
            chunks.add(current)
        }
        return chunks
    }

    private fun cacheKey(translator: BaseTranslator, fromLang: String, toLang: String, html: Boolean, text: String) =
        "${translator.javaClass.simpleName} $fromLang $toLang $html $text"
}