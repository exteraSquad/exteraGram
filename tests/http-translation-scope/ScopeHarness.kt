package com.exteragram.messenger.translator

import com.exteragram.messenger.translator.core.*
import okhttp3.*
import org.telegram.messenger.UserConfig
import org.telegram.tgnet.TLRPC
import java.io.IOException
import java.util.PriorityQueue

/** Explicit event ordering with a virtual clock; no sleeps, threads, or live HTTP. */
object TestScheduler {
    var now = 10_000L
    private var sequence = 0L
    private data class Entry(val at: Long, val order: Long, val runnable: Runnable)
    private val global = PriorityQueue<Entry>(compareBy({ it.at }, { it.order }))
    private val ui = ArrayDeque<Runnable>()
    fun postUi(runnable: Runnable) { ui.addLast(runnable) }
    fun postGlobal(runnable: Runnable, delay: Long) { global.add(Entry(now + delay, sequence++, runnable)) }
    fun cancelGlobal(runnable: Runnable) { global.removeIf { it.runnable === runnable } }
    fun runUi(): Int {
        var count = 0
        while (ui.isNotEmpty()) { check(++count < 10_000); ui.removeFirst().run() }
        return count
    }
    fun runGlobal(): Int {
        var count = 0
        while (global.isNotEmpty() && global.peek().at <= now) {
            check(++count < 10_000); global.remove().runnable.run()
        }
        return count
    }
    fun settle() {
        repeat(100) { if (runGlobal() + runUi() == 0) return }
        error("Runnable queues failed to settle")
    }
    fun advance(milliseconds: Long) { now += milliseconds; settle() }
}

private var assertions = 0
private fun expect(value: Boolean, message: String) {
    assertions++
    if (!value) throw AssertionError(message)
}
private class Probe(val label: String) {
    var count = 0
    var values: List<String?>? = null
    var error: TranslationError? = null
    fun accept(values: List<String?>?, error: TranslationError?) {
        expect(count == 0, "$label callback delivered at most once")
        count++; this.values = values; this.error = error
    }
    fun pending() { expect(count == 0, "$label remains pending") }
    fun cancelled() {
        expect(count == 1, "$label has one terminal callback (actual $count)")
        expect(error === TranslationError.Cancelled, "$label must report Cancelled, actual=$error values=$values")
        expect(values == null || values!!.all { it == null }, "$label cancelled output must be empty")
    }
    fun success(vararg originals: String) {
        expect(count == 1, "$label has one successful callback (actual $count)")
        expect(error == null, "$label error=$error")
        expect(values == originals.map { "translated:$it" }, "$label translated values=$values")
    }
}
private object Transport {
    val calls = ArrayList<ControlledCall>()
    private val active = HashMap<String, Int>()
    val peak = HashMap<String, Int>()
    fun begin(call: ControlledCall) {
        val key = call.provider.javaClass.name
        active[key] = (active[key] ?: 0) + 1
        peak[key] = maxOf(peak[key] ?: 0, active[key]!!)
    }
    fun end(call: ControlledCall) {
        val key = call.provider.javaClass.name
        active[key] = (active[key] ?: 0) - 1
    }
    fun pending(): List<ControlledCall> = calls.filter { it.enqueued && !it.terminal }
    fun named(name: String): ControlledCall = calls.single { name in it.request.texts }
    fun has(name: String): Boolean = calls.any { name in it.request.texts }
    fun finishAll() {
        repeat(100) {
            TestScheduler.settle()
            val next = pending().firstOrNull() ?: return
            next.reply()
        }
        error("HTTP calls failed to settle")
    }
}
private class ControlledCall(val provider: ControlledProvider, val request: Request) : Call {
    var enqueued = false
    var terminal = false
    var cancelled = false
    private lateinit var callback: okhttp3.Callback
    override fun enqueue(callback: okhttp3.Callback) {
        check(!enqueued); enqueued = true; this.callback = callback; Transport.begin(this)
    }
    override fun cancel() { cancelled = true }
    override fun isCanceled(): Boolean = cancelled
    fun reply(failure: TranslationError? = null) {
        check(enqueued && !terminal); terminal = true; Transport.end(this)
        // An already received HTTP response may still race cancellation into onResponse.
        callback.onResponse(this, Response(request.texts.map { "translated:$it" }, failure))
    }
    fun failNetwork() {
        check(enqueued && !terminal); terminal = true; Transport.end(this)
        callback.onFailure(this, IOException(if (cancelled) "Canceled" else "transient"))
    }
}
private open class ControlledProvider(concurrency: Int = 2, interval: Long = 0,
    maxTexts: Int = 20) : HttpTranslator() {
    override val supportedLanguages = emptySet<String>()
    override val limits = ProviderLimits(maxTexts, 5_000, 8_000, concurrency, interval, 4, 100, 1_000)
    var beforeBuild: (() -> Unit)? = null
    override val client: OkHttpClient = object : OkHttpClient() {
        override fun newCall(request: Request): Call = ControlledCall(this@ControlledProvider, request).also { Transport.calls.add(it) }
    }
    override fun buildRequest(texts: List<String>, fromLang: String, toLang: String, html: Boolean): Request {
        beforeBuild?.also { beforeBuild = null }?.invoke()
        return Request(texts, html)
    }
    override fun parseResponse(response: Response, expected: Int): ProviderResponse =
        response.failure?.let { ProviderResponse.Failure(it) } ?: ProviderResponse.Success(response.texts)
}
private class OtherProvider : ControlledProvider()
private class RetryProvider : ControlledProvider(concurrency = 1)
private class ChunkProvider : ControlledProvider(maxTexts = 1)
private class IntervalProvider : ControlledProvider(interval = 50)
private fun dispatch(provider: ControlledProvider, account: Int, dialog: Long, purpose: Int,
    text: String, probe: Probe = Probe(text)): Probe {
    TranslationDispatcher.enqueue(provider, account, dialog, purpose, listOf(text), "en", "fr") {
        values, error -> probe.accept(values, error)
    }
    return probe
}
private fun chat(provider: ControlledProvider, account: Int, dialog: Long, purpose: Int,
    text: String, probe: Probe = Probe(text)): Probe {
    ChatTranslator.translate(account, dialog, purpose, listOf(text), "fr", provider, "en", false, false) {
        values, error -> probe.accept(values, error)
    }
    return probe
}
private fun formatted(provider: ControlledProvider, account: Int, dialog: Long, purpose: Int,
    texts: List<String>, probe: Probe = Probe(texts.joinToString())): Probe {
    val sources = texts.map { value -> TLRPC.TL_textWithEntities().apply { text = value } }
    FormattedTranslation.translate(account, dialog, purpose, sources, "en", "fr", provider, false) {
        values, error -> probe.accept(values.map { it?.text }, error)
    }
    return probe
}
private fun formatted(provider: ControlledProvider, account: Int, dialog: Long, purpose: Int,
    text: String): Probe = formatted(provider, account, dialog, purpose, listOf(text))

private fun scopeIdentity() {
    val a = TranslationScope(1, -55L, TranslationPurpose.AUTO)
    val b = TranslationScope(2, -55L, TranslationPurpose.AUTO)
    expect(a.matches(1, -55L, TranslationPurpose.AUTO), "exact scope")
    expect(!a.matches(2, -55L, TranslationPurpose.AUTO), "account isolation")
    expect(!a.matches(1, -55L, TranslationPurpose.INLINE), "purpose isolation")
    expect(a.matches(1, null, null), "account wildcard selectors")
    expect(a.matches(null, -55L, null), "dialog wildcard selectors")
    val epoch = TranslationScope.currentEpoch(1)
    TranslationScope.invalidateAccount(1)
    expect(!a.isCurrent(), "old scope invalidated")
    expect(b.isCurrent(), "other account epoch preserved")
    expect(TranslationScope(1, -55L, TranslationPurpose.AUTO).isCurrent(), "reused account new scope current")
    expect(TranslationScope.currentEpoch(1) == epoch + 1, "epoch incremented once")
}
private fun queuedRunningAccounts() {
    val provider = ControlledProvider()
    val aRun = dispatch(provider, 1, -55, TranslationPurpose.AUTO, "a-run")
    val bRun = dispatch(provider, 2, -55, TranslationPurpose.AUTO, "b-run")
    val aQueue = dispatch(provider, 1, -55, TranslationPurpose.AUTO, "a-queue")
    val bQueue = dispatch(provider, 2, -55, TranslationPurpose.AUTO, "b-queue")
    val inline = dispatch(provider, 1, -55, TranslationPurpose.INLINE, "a-inline")
    val manual = dispatch(provider, 1, -55, TranslationPurpose.MANUAL, "a-manual")
    TestScheduler.settle()
    expect(Transport.pending().size == 2, "provider starts at most two jobs across accounts")
    ChatTranslator.cancelAuto(1, -55); TestScheduler.settle(); aQueue.cancelled()
    expect(Transport.named("a-run").cancelled, "matching running HTTP call canceled")
    expect(!Transport.named("b-run").cancelled, "other account running HTTP call untouched")
    expect(!Transport.has("a-queue"), "matching queued job never built")
    expect(Transport.pending().size == 2, "cancel retains provider slot until HTTP terminal callback")
    aRun.pending(); bRun.pending(); inline.pending(); manual.pending(); bQueue.pending()
    Transport.named("a-run").reply(); TestScheduler.settle(); aRun.cancelled()
    expect(Transport.has("b-queue"), "surviving other-account queued job starts")
    Transport.finishAll()
    bRun.success("b-run"); bQueue.success("b-queue"); inline.success("a-inline"); manual.success("a-manual")
}
private fun purposeIsolation() {
    val provider = ControlledProvider()
    val auto = chat(provider, 1, 55, TranslationPurpose.AUTO, "auto")
    val inline = chat(provider, 1, 55, TranslationPurpose.INLINE, "inline")
    val manual = chat(provider, 1, 55, TranslationPurpose.MANUAL, "manual")
    val otherDialog = chat(provider, 1, 56, TranslationPurpose.AUTO, "other-dialog")
    TestScheduler.settle(); ChatTranslator.cancelAuto(1, 55)
    expect(Transport.named("auto").cancelled, "auto running canceled")
    expect(!Transport.named("inline").cancelled, "inline running survives auto cancellation")
    Transport.named("auto").failNetwork(); Transport.finishAll()
    auto.cancelled(); inline.success("inline"); manual.success("manual"); otherDialog.success("other-dialog")
}
private fun autoAccountDialogs() {
    val provider = ControlledProvider()
    val a1 = formatted(provider, 1, 55, TranslationPurpose.AUTO, "a1")
    val a2 = formatted(provider, 1, 56, TranslationPurpose.AUTO, "a2")
    val b = formatted(provider, 2, 55, TranslationPurpose.AUTO, "b")
    val inline = formatted(provider, 1, 55, TranslationPurpose.INLINE, "inline")
    val manual = formatted(provider, 1, 56, TranslationPurpose.MANUAL, "manual")
    TestScheduler.settle(); ChatTranslator.cancelAutoAccount(1); TestScheduler.settle()
    expect(Transport.named("a1").cancelled && Transport.named("a2").cancelled, "account auto cancels all its dialogs")
    Transport.finishAll()
    a1.cancelled(); a2.cancelled(); b.success("b"); inline.success("inline"); manual.success("manual")
}
private fun accountLifecycle() {
    val provider = ControlledProvider()
    val oldScope = TranslationScope(1, 55, TranslationPurpose.INLINE)
    val otherScope = TranslationScope(2, 55, TranslationPurpose.AUTO)
    val a = (0..2).map { formatted(provider, 1, 55, it, "a-$it") }
    val b = (0..2).map { formatted(provider, 2, 55, it, "b-$it") }
    TestScheduler.settle(); ChatTranslator.cancelAccount(1); TestScheduler.settle()
    expect(!oldScope.isCurrent() && otherScope.isCurrent(), "cleanup invalidates only account epoch")
    Transport.finishAll(); a.forEach { it.cancelled() }
    b.forEachIndexed { index, result -> result.success("b-$index") }
    val fresh = formatted(provider, 1, 55, TranslationPurpose.INLINE, "new-login")
    TestScheduler.settle(); Transport.finishAll(); fresh.success("new-login")
}
private fun globalProviderGate() {
    val providerA = ControlledProvider()
    val providerB = ControlledProvider()
    val independent = OtherProvider()
    val probes = (0 until 8).map { index ->
        dispatch(if (index % 2 == 0) providerA else providerB, index % 3, 55, index % 3, "shared-$index")
    }
    val distinct = (0 until 3).map { dispatch(independent, it, 55, it, "other-$it") }
    TestScheduler.settle()
    expect(Transport.pending().count { it.provider.javaClass == providerA.javaClass } == 2,
        "two instances and all account/purpose combinations share one provider gate")
    expect(Transport.pending().count { it.provider is OtherProvider } == 2, "different provider owns independent gate")
    Transport.finishAll()
    expect(Transport.peak[providerA.javaClass.name] == 2, "global provider peak remains two")
    probes.forEachIndexed { index, probe -> probe.success("shared-$index") }
    distinct.forEachIndexed { index, probe -> probe.success("other-$index") }
}
private fun cancelDuringBuild() {
    val provider = ControlledProvider()
    provider.beforeBuild = { ChatTranslator.cancelAuto(1, 55) }
    val cancelled = dispatch(provider, 1, 55, TranslationPurpose.AUTO, "build-race")
    val survivor = dispatch(provider, 2, 55, TranslationPurpose.AUTO, "build-survivor")
    TestScheduler.settle()
    expect(!Transport.named("build-race").enqueued, "cancellation before call attachment prevents enqueue")
    cancelled.cancelled(); Transport.finishAll(); survivor.success("build-survivor")
}
private fun retryQueueCooldown() {
    val provider = RetryProvider()
    val retrying = dispatch(provider, 1, 55, TranslationPurpose.AUTO, "retry-a")
    val survivor = dispatch(provider, 2, 55, TranslationPurpose.AUTO, "retry-b")
    TestScheduler.settle(); Transport.named("retry-a").reply(TranslationError.RateLimited(100)); TestScheduler.settle()
    expect(!Transport.has("retry-b"), "rate-limit cooldown remains provider-global")
    ChatTranslator.cancelAuto(1, 55); TestScheduler.settle(); retrying.cancelled()
    TestScheduler.advance(99); expect(!Transport.has("retry-b"), "cancel does not reset shared cooldown")
    TestScheduler.advance(1); expect(Transport.has("retry-b"), "other account resumes when cooldown expires")
    Transport.finishAll(); survivor.success("retry-b")
    expect(Transport.calls.count { "retry-a" in it.request.texts } == 1, "canceled retry never reissues HTTP")
}
private fun formattedPreparation() {
    val provider = ControlledProvider()
    val a = formatted(provider, 1, 55, TranslationPurpose.AUTO, "pre-a")
    val b = formatted(provider, 2, 55, TranslationPurpose.AUTO, "pre-b")
    val inline = formatted(provider, 1, 55, TranslationPurpose.INLINE, "pre-inline")
    TestScheduler.runUi() // Jobs exist, background preparation has not run.
    ChatTranslator.cancelAuto(1, 55); TestScheduler.settle()
    expect(!Transport.has("pre-a"), "canceled preparation never reaches real dispatcher")
    a.cancelled(); Transport.finishAll(); b.success("pre-b"); inline.success("pre-inline")
}
private fun formattedFinishUi() {
    val provider = ControlledProvider()
    val a = formatted(provider, 1, 55, TranslationPurpose.AUTO, "finish-a")
    val b = formatted(provider, 2, 55, TranslationPurpose.AUTO, "finish-b")
    TestScheduler.settle(); Transport.named("finish-a").reply()
    TestScheduler.runUi() // Chat completion posts formatted decode on global queue.
    TestScheduler.runGlobal() // Decode queues final formatted UI delivery.
    a.pending(); ChatTranslator.cancelAuto(1, 55); TestScheduler.runUi()
    a.cancelled(); Transport.finishAll(); b.success("finish-b")
}
private fun formattedMultiChunk() {
    val provider = ChunkProvider()
    val a = formatted(provider, 1, 55, TranslationPurpose.AUTO, listOf("chunk-a1", "chunk-a2", "chunk-a3"))
    val b = formatted(provider, 2, 55, TranslationPurpose.AUTO, "chunk-b")
    TestScheduler.settle(); Transport.named("chunk-a1").reply(); TestScheduler.settle()
    expect(Transport.has("chunk-a3"), "real ChatTranslator creates queued chunks")
    ChatTranslator.cancelAuto(1, 55); Transport.finishAll()
    a.cancelled(); b.success("chunk-b"); expect(a.count == 1, "multi-chunk cancellation returns one final result")
}
private fun legacyManualScope() {
    val provider = ControlledProvider()
    TranslatorUtils.current = provider; UserConfig.selectedAccount = 7
    val legacy = Probe("legacy-chat")
    ChatTranslator.translate(55, listOf("legacy-chat"), "fr") { values, error -> legacy.accept(values, error) }
    val legacyDispatcher = Probe("legacy-dispatch")
    TranslationDispatcher.enqueue(provider, 56, listOf("legacy-dispatch"), "en", "fr") {
        values, error -> legacyDispatcher.accept(values, error)
    }
    TestScheduler.settle(); UserConfig.selectedAccount = 8
    ChatTranslator.cancelAutoAccount(7); ChatTranslator.cancelAccount(8)
    expect(Transport.pending().none { it.cancelled }, "legacy APIs capture account at enqueue with manual purpose")
    ChatTranslator.cancelAccount(7)
    expect(Transport.pending().all { it.cancelled }, "original account cleanup cancels legacy jobs")
    Transport.finishAll(); legacy.cancelled(); legacyDispatcher.cancelled()
}
private fun globalCancelAll() {
    val provider = ControlledProvider()
    val other = OtherProvider()
    val probes = (0..2).flatMap { purpose -> (1..2).map { account ->
        formatted(if (account == 1) provider else other, account, 55L + purpose, purpose, "all-$account-$purpose")
    } }
    TestScheduler.settle(); ChatTranslator.cancelAll(); TestScheduler.settle()
    expect(Transport.pending().all { it.cancelled }, "global cancel aborts both provider gates")
    Transport.finishAll(); probes.forEach { it.cancelled() }
}
private fun lateChatCallback() {
    val provider = ControlledProvider()
    val a = chat(provider, 1, 55, TranslationPurpose.AUTO, "late-a")
    val b = chat(provider, 2, 55, TranslationPurpose.AUTO, "late-b")
    TestScheduler.settle()
    Transport.named("late-a").reply() // HTTP done, delivery still queued to UI.
    ChatTranslator.cancelAuto(1, 55); TestScheduler.settle(); a.cancelled()
    Transport.finishAll(); b.success("late-b")
}
private fun cachedChatLifecycle() {
    val provider = ControlledProvider()
    val warm = chat(provider, 1, 55, TranslationPurpose.INLINE, "cache-source")
    TestScheduler.settle(); Transport.finishAll(); warm.success("cache-source")
    val a = chat(provider, 1, 55, TranslationPurpose.INLINE, "cache-source")
    val b = chat(provider, 2, 55, TranslationPurpose.INLINE, "cache-source")
    ChatTranslator.cancelAccount(1); TestScheduler.settle()
    a.cancelled(); b.success("cache-source")
    expect(Transport.calls.size == 1, "case exercises real ChatTranslator cache-hit callback")
}
private fun preRegistrationLifecycle() {
    val provider = ControlledProvider()
    // Background work posts its initial UI registration while cleanup runs on the UI thread.
    val a = formatted(provider, 1, 55, TranslationPurpose.INLINE, "registration-a")
    val b = formatted(provider, 2, 55, TranslationPurpose.INLINE, "registration-b")
    ChatTranslator.cancelAccount(1); TestScheduler.settle()
    expect(!Transport.has("registration-a"), "cleanup must invalidate work posted before initial UI registration")
    a.cancelled(); Transport.finishAll(); b.success("registration-b")
}
private fun providerInterval() {
    val provider = IntervalProvider()
    val a = dispatch(provider, 1, 55, TranslationPurpose.AUTO, "interval-a")
    val b = dispatch(provider, 2, 55, TranslationPurpose.INLINE, "interval-b")
    val c = dispatch(provider, 3, 55, TranslationPurpose.MANUAL, "interval-c")
    TestScheduler.settle()
    expect(Transport.has("interval-a") && !Transport.has("interval-b"), "minimum interval applies across accounts and purposes")
    TestScheduler.advance(49)
    expect(!Transport.has("interval-b"), "no start one millisecond before provider interval")
    TestScheduler.advance(1)
    expect(Transport.has("interval-b"), "next account starts at shared interval")
    ChatTranslator.cancelAuto(1, 55)
    Transport.named("interval-a").reply(); TestScheduler.settle(); a.cancelled()
    TestScheduler.advance(49)
    expect(!Transport.has("interval-c"), "cancellation does not reset provider start interval")
    TestScheduler.advance(1)
    expect(Transport.has("interval-c"), "manual work starts at next provider interval")
    Transport.finishAll(); b.success("interval-b"); c.success("interval-c")
}
private fun lateDispatcherLifecycle() {
    val provider = ControlledProvider()
    val a = dispatch(provider, 1, 55, TranslationPurpose.MANUAL, "dispatcher-late-a")
    val b = dispatch(provider, 2, 55, TranslationPurpose.MANUAL, "dispatcher-late-b")
    TestScheduler.settle(); Transport.named("dispatcher-late-a").reply()
    ChatTranslator.cancelAccount(1); TestScheduler.settle(); a.cancelled()
    Transport.finishAll(); b.success("dispatcher-late-b")
}
private fun preRegistrationCancellation(mode: String) {
    val provider = ControlledProvider()
    val a = formatted(provider, 1, 55, TranslationPurpose.AUTO, "registration-auto")
    val inline = formatted(provider, 1, 55, TranslationPurpose.INLINE, "registration-inline")
    val b = formatted(provider, 2, 55, TranslationPurpose.AUTO, "registration-other-account")
    when (mode) {
        "auto" -> ChatTranslator.cancelAuto(1, 55)
        "auto-account" -> ChatTranslator.cancelAutoAccount(1)
        "all" -> ChatTranslator.cancelAll()
        else -> error("Unknown cancellation mode")
    }
    TestScheduler.settle()
    expect(!Transport.has("registration-auto"), "pre-registration $mode cancellation prevents matching HTTP")
    a.cancelled()
    if (mode == "all") {
        expect(Transport.calls.isEmpty(), "global cancellation prevents all pre-registration HTTP")
        inline.cancelled(); b.cancelled()
    } else {
        Transport.finishAll(); inline.success("registration-inline"); b.success("registration-other-account")
    }
}
fun main(args: Array<String>) {
    val cases: Map<String, () -> Unit> = linkedMapOf(
        "scope_identity" to ::scopeIdentity,
        "queued_running_accounts" to ::queuedRunningAccounts,
        "purpose_isolation" to ::purposeIsolation,
        "auto_account_dialogs" to ::autoAccountDialogs,
        "account_lifecycle" to ::accountLifecycle,
        "global_provider_gate" to ::globalProviderGate,
        "cancel_during_build" to ::cancelDuringBuild,
        "retry_queue_cooldown" to ::retryQueueCooldown,
        "formatted_preparation" to ::formattedPreparation,
        "formatted_finish_ui" to ::formattedFinishUi,
        "formatted_multi_chunk" to ::formattedMultiChunk,
        "legacy_manual_scope" to ::legacyManualScope,
        "global_cancel_all" to ::globalCancelAll,
        "late_chat_callback" to ::lateChatCallback,
        "cached_chat_lifecycle" to ::cachedChatLifecycle,
        "pre_registration_lifecycle" to ::preRegistrationLifecycle,
        "provider_interval" to ::providerInterval,
        "late_dispatcher_lifecycle" to ::lateDispatcherLifecycle,
        "pre_registration_auto" to { preRegistrationCancellation("auto") },
        "pre_registration_auto_account" to { preRegistrationCancellation("auto-account") },
        "pre_registration_global" to { preRegistrationCancellation("all") },
    )
    val name = args.single()
    val test = cases[name] ?: error("Unknown test: $name")
    try {
        test(); expect(Transport.pending().isEmpty(), "all HTTP calls received a terminal callback")
        println("PASS $name assertions=$assertions")
    } catch (failure: Throwable) {
        System.err.println("FAIL $name assertions=$assertions: " + failure.message)
        throw failure
    }
}
