package com.exteragram.messenger.translator;

import org.telegram.messenger.MessageObject;
import org.telegram.tgnet.TLRPC;

/** Tests the verbatim ChatActivity copy helper against the real controller guard. */
public final class TranslationPayloadCopyTest {
    private static int checks;
    private static MessageObject object() { return new MessageObject(0, -10, 1, "original"); }
    private static TLRPC.TL_textWithEntities text(String value) {
        TLRPC.TL_textWithEntities result = new TLRPC.TL_textWithEntities();
        result.text = value;
        return result;
    }
    private static MessageObject source() {
        MessageObject value = object();
        value.messageOwner.summaryText = text("summary");
        value.messageOwner.translatedSummaryText = text("translated summary");
        value.messageOwner.translatedSummaryLanguage = "en";
        value.messageOwner.translatedText = text("translated body");
        value.messageOwner.translatedToLanguage = "en";
        value.messageOwner.voiceTranscription = "transcript";
        value.messageOwner.voiceTranscriptionFinal = true;
        value.messageOwner.voiceTranscriptionId = 7;
        value.messageOwner.translatedVoiceTranscription = text("translated transcript");
        value.messageOwner.summarizedOpen = true;
        value.messageOwner.voiceTranscriptionOpen = true;
        return value;
    }
    private static void reject(MessageObject source, MessageObject target, String reason) {
        check(!ProductionTranslationPayloadCopy.run(source, target, false), reason);
        if (target != null && target.messageOwner != null) {
            check(target.translationUpdates == 0 && target.messageOwner.translatedText == null, reason + " never mutates or rebinds target");
        }
    }
    public static void main(String[] args) {
        MessageObject from = source(), target = object();
        check(ProductionTranslationPayloadCopy.run(from, target, false), "missing local sources hydrate");
        check("original".equals(target.messageOwner.message), "original body stays unchanged");
        check(target.messageOwner.summaryText == from.messageOwner.summaryText, "missing summary source hydrates");
        check(target.messageOwner.translatedSummaryText == from.messageOwner.translatedSummaryText, "translated summary stays in summary field");
        check("transcript".equals(target.messageOwner.voiceTranscription) && target.messageOwner.voiceTranscriptionId == 7 && target.messageOwner.voiceTranscriptionFinal, "missing transcript identity hydrates");
        check(target.messageOwner.translatedVoiceTranscription == from.messageOwner.translatedVoiceTranscription, "transcript translation hydrates separately");
        check(!target.messageOwner.summarizedOpen && !target.messageOwner.voiceTranscriptionOpen, "closed target expansion remains closed");
        check(target.translationUpdates == 1 && !target.lastTranslationForce, "visible-cell update force stays false");
        target = object();
        target.messageOwner.summarizedOpen = true;
        target.messageOwner.voiceTranscriptionOpen = true;
        from.messageOwner.summarizedOpen = false;
        from.messageOwner.voiceTranscriptionOpen = false;
        check(ProductionTranslationPayloadCopy.run(from, target, true), "pinned payload copies with forced update");
        check(target.lastTranslationForce && target.messageOwner.summarizedOpen && target.messageOwner.voiceTranscriptionOpen, "open target expansion survives closed source");
        target = source();
        check(ProductionTranslationPayloadCopy.run(from, target, false), "equivalent nonempty local sources accept payload");
        target = object(); target.messageOwner.summaryText = text("new summary");
        reject(from, target, "different nonempty summary rejects stale payload");
        target = object(); target.messageOwner.voiceTranscription = "new transcript"; target.messageOwner.voiceTranscriptionFinal = true;
        reject(from, target, "different nonempty transcript rejects stale payload");
        target = object(); target.messageOwner.voiceTranscription = "transcript";
        reject(from, target, "different transcript completion rejects stale payload");
        target = object(); target.messageOwner.voiceTranscription = "transcript"; target.messageOwner.voiceTranscriptionFinal = true; target.messageOwner.voiceTranscriptionId = 8;
        reject(from, target, "different nonzero transcript identity rejects stale payload");
        target = object(); target.messageOwner.message = "edited original";
        reject(from, target, "edited original rejects payload");
        target = object(); target.messageOwner.edit_date = 9;
        reject(from, target, "edited revision rejects payload");
        reject(from, new MessageObject(1, -10, 1, "original"), "different account rejects payload");
        reject(from, new MessageObject(0, -11, 1, "original"), "different dialog rejects payload");
        reject(from, new MessageObject(0, -10, 2, "original"), "different message rejects payload");
        reject(null, object(), "null source rejected");
        reject(from, null, "null target rejected");
        target = object(); target.messageOwner = null;
        reject(from, target, "missing owner rejected");
        System.out.println("TranslationPayloadCopy: " + checks + " checks passed");
    }
    private static void check(boolean condition, String description) {
        checks++;
        if (!condition) throw new AssertionError(description);
    }
}
