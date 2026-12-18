package com.exteragram.messenger.translator;

import java.util.ArrayList;
import java.util.List;

import com.exteragram.messenger.translator.core.HttpTranslator;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LanguageDetector;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_iv;

/** Compiles and exercises the production controller against small API stubs. */
public final class InlineTranslationControllerTest {
    private static int checks;
    private static final InlineTranslationController controller = InlineTranslationController.getInstance(0);
    private static final ConnectionsManager network = ConnectionsManager.getInstance(0);

    public static void main(String[] args) {
        telegramRequestAndModelRecreation();
        duplicateRequestsMerge();
        explicitOriginalRejectsLateResponse();
        editedSourceRejectsLateResponse();
        configurationChangeRejectsOldResponse();
        timeoutCancelsTelegramRequest();
        albumUsesCaptionCarrier();
        albumSourceResolutionRejectsAmbiguity();
        sourceVersionsTrackOriginalPayloads();
        canonicalPayloadIgnoresLocalPresentation();
        sourceTextUsesOriginalActiveContent();
        pollSnapshotIsIndependent();
        richTranslationUsesTelegramStructure();
        knownTargetLanguageIsFiltered();
        httpCallbackAppliesFormattedResult();
        staleLocalAliasesPreserveSource();
        choicesSurviveHistoryPressure();
        deletionDropsMessageState();
        logoutClearsAccountState();
        System.out.println("InlineTranslationController: " + checks + " checks passed");
    }

    private static void telegramRequestAndModelRecreation() {
        TLRPC.Message owner = message(100, "original body");
        MessageObject first = new MessageObject(0, -10, 100, "original body");
        first.messageOwner = owner;
        controller.translate(first);
        TLRPC.TL_messages_translateText request = (TLRPC.TL_messages_translateText) network.last().body;
        check(request.flags == 2 && request.text.get(0).text.equals("original body"), "Telegram request uses copied original source text");
        MessageObject rebuilt = new MessageObject(0, -10, 100, "original body");
        rebuilt.messageOwner = message(100, "original body");
        NotificationCenter.getInstance(0).postNotificationName(NotificationCenter.replaceMessagesObjects, -10L, new ArrayList<>(List.of(rebuilt)));
        check(controller.getDisplayMode(rebuilt) == InlineTranslationController.ORIGINAL, "same-content model replacement preserves request state");
        network.last().respond(result("translated body"));
        check(controller.getDisplayMode(rebuilt) == InlineTranslationController.TRANSLATED, "result commits to the rebuilt message identity");
        check(controller.applyTo(rebuilt) && rebuilt.messageOwner.translatedText.text.equals("translated body"), "rebuilt model hydrates translated display field");
    }

    private static void duplicateRequestsMerge() {
        MessageObject message = object(101, "repeat");
        int before = network.requests.size();
        controller.translate(message);
        controller.translate(message);
        check(network.requests.size() == before + 1, "repeated manual requests share a pending translation");
    }

    private static void explicitOriginalRejectsLateResponse() {
        MessageObject message = object(102, "original");
        controller.translate(message);
        ConnectionsManager.Request request = network.last();
        controller.showOriginal(message);
        request.respond(result("too late"));
        check(controller.getDisplayMode(message) == InlineTranslationController.ORIGINAL, "late response cannot undo explicit original choice");
        check(message.messageOwner.translatedText == null, "late result is not written to message model");
    }

    private static void editedSourceRejectsLateResponse() {
        MessageObject message = object(103, "before edit");
        controller.translate(message);
        ConnectionsManager.Request request = network.last();
        message.messageOwner.message = "after edit";
        message.messageOwner.edit_date++;
        check(controller.getDisplayMode(message) == InlineTranslationController.FOLLOW, "edit invalidates the explicit translation generation");
        request.respond(result("obsolete"));
        check(message.messageOwner.translatedText == null, "edited message rejects old translation");
    }

    private static void configurationChangeRejectsOldResponse() {
        MessageObject message = object(104, "switch language");
        controller.translate(message);
        ConnectionsManager.Request request = network.last();
        TranslatorUtils.target = "de";
        InlineTranslationController.onConfigurationChanged();
        check(controller.getDisplayMode(message) == InlineTranslationController.ORIGINAL, "language change returns a manual translation to retry state");
        check(request.cancelled, "configuration change cancels the Telegram request");
        request.respond(result("old language"));
        check(message.messageOwner.translatedText == null, "old-language result is discarded");
        TranslatorUtils.target = "fr";
        InlineTranslationController.onConfigurationChanged();
    }

    private static void timeoutCancelsTelegramRequest() {
        MessageObject message = object(105, "timeout");
        controller.translate(message);
        ConnectionsManager.Request request = network.last();
        AndroidUtilities.firePending();
        check(request.cancelled, "timeout cancels the active Telegram request");
        check(controller.getDisplayMode(message) == InlineTranslationController.ORIGINAL, "timeout keeps the original visible and retryable");
    }

    private static void albumUsesCaptionCarrier() {
        MessageObject first = object(106, "");
        MessageObject caption = object(107, "caption source");
        caption.caption = "visible caption";
        MessageObject.GroupedMessages group = new MessageObject.GroupedMessages();
        group.messages.add(first);
        group.messages.add(caption);
        check(controller.resolve(first, group) == caption, "caption resolution selects the actual group member");
        int before = network.requests.size();
        controller.translate(controller.resolve(first, group));
        TLRPC.TL_messages_translateText request = (TLRPC.TL_messages_translateText) network.last().body;
        check(network.requests.size() == before + 1 && request.text.get(0).text.equals("caption source"), "album request translates its caption carrier source");
    }

    private static void albumSourceResolutionRejectsAmbiguity() {
        MessageObject empty = object(200, "");
        MessageObject first = object(201, "first caption");
        MessageObject second = object(202, "second caption");
        MessageObject.GroupedMessages group = new MessageObject.GroupedMessages();
        group.messages.add(empty);
        group.messages.add(first);
        group.messages.add(second);
        first.caption = "translated display";
        first.translated = true;
        check(controller.resolve(second, group) == second, "selected original caption wins over other captions");
        check(controller.resolve(empty, group) == null, "empty member cannot choose an arbitrary caption in a multi-caption album");
        check(!controller.canTranslate(empty, group), "ambiguous group creates no translate action");
        group.messages.remove(first);
        second.caption = null;
        check(controller.resolve(empty, group) == second, "unique original caption resolves before caption layout exists");
        group.messages.clear();
        group.messages.add(empty);
        group.messages.add(new MessageObject(1, -10, 203, "other account"));
        check(controller.resolve(empty, group) == null, "caption resolver ignores members from another account");
        group.messages.add(new MessageObject(0, -11, 204, "other dialog"));
        check(controller.resolve(empty, group) == null, "caption resolver ignores members from another dialog");
        check(InlineTranslationController.resolveSource(null, group) == null, "missing message has no source");
    }

    private static void sourceVersionsTrackOriginalPayloads() {
        MessageObject message = object(210, "body before");
        String before = InlineTranslationController.sourceVersion(message);
        message.messageOwner.translatedText = text("display output");
        message.messageOwner.translatedToLanguage = "fr";
        message.caption = "translated caption";
        message.translated = true;
        check(before.equals(InlineTranslationController.sourceVersion(message)), "translation output and caption caches do not change source fingerprint");
        message.messageOwner.message = "body after";
        check(!before.equals(InlineTranslationController.sourceVersion(message)), "body edit invalidates source even with unchanged edit_date");
        before = InlineTranslationController.sourceVersion(message);
        TLRPC.MessageEntity entity = new TLRPC.MessageEntity();
        entity.offset = 0; entity.length = 4; entity.url = "https://example.org";
        message.messageOwner.entities.add(entity);
        check(!before.equals(InlineTranslationController.sourceVersion(message)), "entity payload changes source fingerprint");
        before = InlineTranslationController.sourceVersion(message);
        message.messageOwner.summarizedOpen = true;
        check(!before.equals(InlineTranslationController.sourceVersion(message)), "summary-open flag invalidates pending work even before summary arrives");
        message.messageOwner.summaryText = text("first summary");
        before = InlineTranslationController.sourceVersion(message);
        message.messageOwner.summaryText.text = "second summary";
        check(!before.equals(InlineTranslationController.sourceVersion(message)), "summary edits invalidate source");
        message.messageOwner.summarizedOpen = false;
        message.messageOwner.voiceTranscriptionOpen = message.messageOwner.voiceTranscriptionFinal = true;
        message.messageOwner.voiceTranscription = "first transcript";
        before = InlineTranslationController.sourceVersion(message);
        message.messageOwner.voiceTranscription = "second transcript";
        check(!before.equals(InlineTranslationController.sourceVersion(message)), "final transcript edits invalidate source without message edit");
        message.messageOwner.voiceTranscriptionOpen = false;
        message.type = MessageObject.TYPE_ARTICLE;
        message.messageOwner.rich_message = new TL_iv.RichMessage();
        message.messageOwner.rich_message.text = "rich before";
        before = InlineTranslationController.sourceVersion(message);
        message.messageOwner.rich_message.text = "rich after";
        check(!before.equals(InlineTranslationController.sourceVersion(message)), "in-place rich edits change serialized source fingerprint");
    }

    private static void canonicalPayloadIgnoresLocalPresentation() {
        MessageObject first = object(212, "canonical body");
        MessageObject alias = object(212, "canonical body");
        String original = InlineTranslationController.originalPayloadVersion(first);
        alias.messageOwner.summarizedOpen = true;
        alias.messageOwner.summaryText = text("locally generated summary");
        alias.messageOwner.voiceTranscriptionOpen = alias.messageOwner.voiceTranscriptionFinal = true;
        alias.messageOwner.voiceTranscription = "locally generated transcript";
        alias.messageOwner.translatedText = text("translation output");
        check(original.equals(InlineTranslationController.originalPayloadVersion(alias)), "canonical source equality ignores alias-local summary/transcription/open/output state");
        check(!InlineTranslationController.sourceVersion(first).equals(InlineTranslationController.sourceVersion(alias)), "request source fingerprint still tracks active summary/transcription state");
        alias.messageOwner.message = "edited canonical body";
        check(!original.equals(InlineTranslationController.originalPayloadVersion(alias)), "canonical replacement detects body edit even with identical edit_date");
        alias.messageOwner.message = first.messageOwner.message;
        alias.messageOwner.edit_date++;
        check(!original.equals(InlineTranslationController.originalPayloadVersion(alias)), "canonical replacement detects edit timestamp");
        alias.messageOwner.edit_date = first.messageOwner.edit_date;
        TLRPC.MessageEntity entity = new TLRPC.MessageEntity();
        entity.offset = 0; entity.length = 3; entity.url = "https://example.org";
        alias.messageOwner.entities.add(entity);
        check(!original.equals(InlineTranslationController.originalPayloadVersion(alias)), "canonical replacement detects entity payload changes");
        alias.messageOwner.entities.clear();
        alias.type = MessageObject.TYPE_ARTICLE;
        alias.messageOwner.rich_message = new TL_iv.RichMessage();
        alias.messageOwner.rich_message.text = "rich before";
        original = InlineTranslationController.originalPayloadVersion(alias);
        alias.messageOwner.rich_message.text = "rich after";
        check(!original.equals(InlineTranslationController.originalPayloadVersion(alias)), "canonical source detects in-place rich edits independent of open flags");
        MessageObject poll = object(213, "");
        TLRPC.TL_messageMediaPoll media = new TLRPC.TL_messageMediaPoll();
        media.poll.question = text("poll question");
        TLRPC.TL_pollAnswer answer = new TLRPC.TL_pollAnswer();
        answer.text = text("poll answer"); answer.option = new byte[] { 1 };
        media.poll.answers.add(answer);
        poll.messageOwner.media = media;
        original = InlineTranslationController.originalPayloadVersion(poll);
        answer.option[0] = 2;
        check(!original.equals(InlineTranslationController.originalPayloadVersion(poll)), "canonical source detects poll option changes");
        original = InlineTranslationController.originalPayloadVersion(poll);
        media.results.solution = "new solution";
        check(!original.equals(InlineTranslationController.originalPayloadVersion(poll)), "canonical source detects poll solution changes");
        check(InlineTranslationController.originalPayloadVersion(null) == null, "canonical source accepts missing model");
    }

    private static void sourceTextUsesOriginalActiveContent() {
        MessageObject message = object(211, "original body");
        message.caption = "translated display";
        message.messageOwner.translatedText = text("translated body");
        check("original body".equals(InlineTranslationController.sourceText(message)), "language detection reads original body instead of display text");
        message.messageOwner.summarizedOpen = true;
        message.messageOwner.summaryText = text("original summary");
        check("original summary".equals(InlineTranslationController.sourceText(message)), "language detection reads source summary");
        message.messageOwner.summarizedOpen = false;
        message.messageOwner.voiceTranscriptionOpen = message.messageOwner.voiceTranscriptionFinal = true;
        message.messageOwner.voiceTranscription = "original transcript";
        message.messageOwner.translatedVoiceTranscription = text("translated transcript");
        check("original transcript".equals(InlineTranslationController.sourceText(message)), "language detection reads final original transcript");
        message.messageOwner.voiceTranscriptionOpen = false;
        message.extendedMedia = true;
        message.messageOwner.media = new TLRPC.MessageMedia();
        message.messageOwner.media.description = "paid media source";
        check("paid media source".equals(InlineTranslationController.sourceText(message)), "extended media detection reads original description");
        check(InlineTranslationController.sourceVersion(null) == null && InlineTranslationController.sourceText(null) == null, "source helpers accept missing model");
    }

    private static void pollSnapshotIsIndependent() {
        MessageObject message = object(108, "");
        TLRPC.TL_messageMediaPoll media = new TLRPC.TL_messageMediaPoll();
        media.poll.question.text = "original question";
        TLRPC.TL_pollAnswer answer = new TLRPC.TL_pollAnswer();
        answer.text.text = "original answer";
        answer.option = new byte[] { 7 };
        media.poll.answers.add(answer);
        message.messageOwner.media = media;
        controller.translate(message);
        TLRPC.TL_messages_translateText request = (TLRPC.TL_messages_translateText) network.last().body;
        check(request.text.size() == 2 && request.text.get(1).text.equals("original answer"), "poll sends structured question and answer text");
        answer.text.text = "edited answer";
        media.poll.answers.add(new TLRPC.TL_pollAnswer());
        network.last().respond(result("question译", "answer译"));
        check(controller.getDisplayMode(message) == InlineTranslationController.FOLLOW, "mutated poll invalidates its pending snapshot");
        check(message.messageOwner.translatedPoll == null, "stale poll structure is never committed");
    }

    private static void httpCallbackAppliesFormattedResult() {
        MessageObject message = object(109, "formatted source");
        TranslatorUtils.provider = new HttpTranslator();
        controller.translate(message);
        check(FormattedTranslation.sources.get(0).text.equals("formatted source"), "HTTP route uses formatted source snapshot");
        check(FormattedTranslation.account == 0 && FormattedTranslation.dialog == -10 && FormattedTranslation.purpose == 1, "HTTP request carries account, dialog and INLINE purpose");
        FormattedTranslation.callback.onResult(List.of(text("formatted result")), null);
        check(controller.getDisplayMode(message) == InlineTranslationController.TRANSLATED, "formatted HTTP callback commits current result");
        check(controller.applyTo(message) && message.messageOwner.translatedText.text.equals("formatted result"), "HTTP result hydrates display model");
        TranslatorUtils.provider = new com.exteragram.messenger.translator.providers.TelegramTranslator();
    }

    private static void richTranslationUsesTelegramStructure() {
        MessageObject message = object(112, "rich preview");
        message.type = MessageObject.TYPE_ARTICLE;
        message.messageOwner.rich_message = new TL_iv.RichMessage();
        message.messageOwner.rich_message.text = "article source";
        controller.translate(message);
        TLRPC.TL_messages_translateRichMessage request = (TLRPC.TL_messages_translateRichMessage) network.last().body;
        check(request.id.equals(List.of(112)) && request.peer != null, "rich article uses Telegram structured request by message id");
        TL_iv.RichMessage rich = new TL_iv.RichMessage();
        rich.text = "article translation";
        rich.blocks.add(new Object());
        TLRPC.TL_messages_translatedRichMessage response = new TLRPC.TL_messages_translatedRichMessage();
        response.result.add(rich);
        network.last().respond(response);
        check(controller.getDisplayMode(message) == InlineTranslationController.TRANSLATED, "rich response becomes an inline result");
        check(controller.applyTo(message) && message.messageOwner.translatedRichMessage == rich, "rich object is kept structured for rendering");
        controller.showOriginal(message);
        TranslatorUtils.provider = new HttpTranslator();
        int before = network.requests.size();
        check(!controller.canTranslate(message, null), "explicit original does not bypass unsupported HTTP article capability");
        controller.translate(message);
        check(network.requests.size() == before, "HTTP-selected article never silently dispatches to Telegram");
        TranslatorUtils.provider = new com.exteragram.messenger.translator.providers.TelegramTranslator();
        controller.translate(message);
        TLRPC.TL_messages_translatedRichMessage empty = new TLRPC.TL_messages_translatedRichMessage();
        empty.result.add(new TL_iv.RichMessage());
        network.last().respond(empty);
        check(controller.getDisplayMode(message) != InlineTranslationController.TRANSLATED, "empty article blocks preserve original presentation");
        check(!controller.applyTo(message), "empty article is never applied to display");
    }

    private static void knownTargetLanguageIsFiltered() {
        MessageObject message = object(113, "already target language");
        message.messageOwner.originalLanguage = "fr-FR";
        LanguageDetector.next = "fr-FR";
        ProductionLanguageCache.detectMessageLanguage(message, null, null);
        LanguageDetector.next = "en";
        int before = network.requests.size();
        check(!controller.canTranslate(message, null), "same-language source hides the translate action");
        check(network.requests.size() == before, "same-language source creates no network request");
    }

    private static void choicesSurviveHistoryPressure() {
        InlineTranslationController isolated = InlineTranslationController.getInstance(3);
        isolated.cleanup();
        MessageObject original = new MessageObject(3, -30, 1, "original");
        isolated.showOriginal(original);
        MessageObject translated = new MessageObject(3, -30, 2, "source");
        isolated.translate(translated);
        ConnectionsManager.getInstance(3).last().respond(result("translation"));
        for (int id = 3; id <= 505; id++) isolated.showOriginal(new MessageObject(3, -30, id, "message " + id));
        check(isolated.getDisplayMode(original) == InlineTranslationController.ORIGINAL, "history pressure preserves explicit original choice");
        check(isolated.getDisplayMode(translated) == InlineTranslationController.TRANSLATED, "history pressure preserves explicit translated choice");
        isolated.cleanup();
    }

    private static void staleLocalAliasesPreserveSource() {
        MessageObject source = object(124, "same original");
        source.messageOwner.summarizedOpen = true;
        source.messageOwner.summaryText = text("new summary");
        MessageObject stale = object(124, "same original");
        stale.messageOwner.summarizedOpen = true;
        controller.showOriginal(source);
        check(controller.getDisplayMode(stale) == InlineTranslationController.ORIGINAL, "alias without summary preserves original choice");
        controller.translate(source);
        ConnectionsManager.Request summaryRequest = network.last();
        check(controller.isLoading(stale), "stale summary alias cannot cancel authoritative request");
        summaryRequest.respond(result("translated summary"));
        check(controller.getDisplayMode(source) == InlineTranslationController.TRANSLATED, "summary result survives stale alias reads");
        MessageObject changedSummary = object(124, "same original");
        changedSummary.messageOwner.summarizedOpen = true;
        changedSummary.messageOwner.summaryText = text("different summary");
        check(!InlineTranslationController.canCopyTranslationPayload(source, changedSummary), "changed summary alias rejects old payload");
        check(!controller.applyTo(changedSummary), "changed summary alias cannot receive old translation");
        source.messageOwner.summaryText = text("edited summary");
        check(controller.getDisplayMode(source) != InlineTranslationController.TRANSLATED, "real summary edits invalidate old translation");
        source.messageOwner.message = "server-edited original";
        check(controller.getDisplayMode(source) == InlineTranslationController.FOLLOW, "real original edits still reset manual choice with summary open");

        MessageObject voice = object(125, "voice label");
        voice.messageOwner.voiceTranscriptionOpen = true;
        voice.messageOwner.voiceTranscriptionFinal = true;
        voice.messageOwner.voiceTranscription = "new transcript";
        MessageObject staleVoice = object(125, "voice label");
        staleVoice.messageOwner.voiceTranscriptionOpen = true;
        controller.showOriginal(voice);
        check(controller.getDisplayMode(staleVoice) == InlineTranslationController.ORIGINAL, "alias without transcript preserves original choice");
        controller.translate(voice);
        ConnectionsManager.Request voiceRequest = network.last();
        check(controller.isLoading(staleVoice), "stale transcript alias cannot cancel authoritative request");
        voiceRequest.respond(result("translated transcript"));
        check(controller.getDisplayMode(voice) == InlineTranslationController.TRANSLATED, "transcript result survives stale alias reads");
        MessageObject changedVoice = object(125, "voice label");
        changedVoice.messageOwner.voiceTranscriptionOpen = true;
        changedVoice.messageOwner.voiceTranscriptionFinal = true;
        changedVoice.messageOwner.voiceTranscription = "different transcript";
        check(!InlineTranslationController.canCopyTranslationPayload(voice, changedVoice), "changed transcript alias rejects old payload");
        check(!controller.applyTo(changedVoice), "changed transcript alias cannot receive old translation");
        check(InlineTranslationController.canCopyTranslationPayload(voice, staleVoice), "missing transcript alias accepts source hydration");
        voice.messageOwner.voiceTranscriptionId = 7;
        staleVoice.messageOwner.voiceTranscription = voice.messageOwner.voiceTranscription;
        staleVoice.messageOwner.voiceTranscriptionFinal = true;
        staleVoice.messageOwner.voiceTranscriptionId = 8;
        check(!InlineTranslationController.canCopyTranslationPayload(voice, staleVoice), "different transcript identity rejects payload");
        controller.translate(voice);
        ConnectionsManager.Request oldRequest = network.last();
        voice.messageOwner.voiceTranscription = "edited transcript";
        oldRequest.respond(result("stale transcript result"));
        check(controller.getDisplayMode(voice) != InlineTranslationController.TRANSLATED, "real transcript edit rejects in-flight result");
    }

    private static void deletionDropsMessageState() {
        MessageObject message = object(110, "will delete");
        controller.showOriginal(message);
        NotificationCenter.getInstance(0).postNotificationName(NotificationCenter.messagesDeleted, new ArrayList<>(List.of(110)), 0L, false);
        check(controller.getDisplayMode(message) == InlineTranslationController.FOLLOW, "deletion notification removes stored selection");
    }

    private static void logoutClearsAccountState() {
        MessageObject message = object(111, "logout");
        controller.showOriginal(message);
        NotificationCenter.getInstance(0).postNotificationName(NotificationCenter.appDidLogout);
        check(controller.getDisplayMode(message) == InlineTranslationController.FOLLOW, "logout clears all account-scoped inline state");
    }

    private static MessageObject object(int id, String body) { return new MessageObject(0, -10, id, body); }
    private static TLRPC.Message message(int id, String body) { TLRPC.Message message = new TLRPC.Message(); message.id = id; message.message = body; return message; }
    private static TLRPC.TL_textWithEntities text(String value) { TLRPC.TL_textWithEntities text = new TLRPC.TL_textWithEntities(); text.text = value; return text; }
    private static TLObject result(String... values) {
        TLRPC.TL_messages_translateResult result = new TLRPC.TL_messages_translateResult();
        for (String value : values) result.result.add(text(value));
        return result;
    }
    private static void check(boolean condition, String message) {
        ++checks;
        if (!condition) throw new AssertionError(message);
    }
}
