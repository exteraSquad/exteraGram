package com.exteragram.messenger.translator;

import java.util.ArrayList;
import java.util.List;
import org.telegram.messenger.LanguageDetector;
import org.telegram.messenger.MessageObject;

/** Exercises the exact cache section extracted from production TranslatorUtils by run.ps1. */
public final class TranslatorLanguageCacheTest {
    private static int checks;

    public static void main(String[] args) {
        cacheIsAccountDialogAndSourceBound();
        staleDetectionCannotFilterEditedMessage();
        lifecycleRejectsLogoutCallbacks();
        albumDetectionUsesOriginalCarrier();
        contentKindChangesInvalidateDetection();
        System.out.println("TranslatorLanguageCache: " + checks + " checks passed");
    }

    private static MessageObject message(int account, long dialog, int id, String body) {
        return new MessageObject(account, dialog, id, body);
    }

    private static void cacheIsAccountDialogAndSourceBound() {
        LanguageDetector.reset();
        MessageObject first = message(0, -100, 1, "original source");
        first.caption = "translated caption";
        first.messageOwner.originalLanguage = "fr";
        check(ProductionLanguageCache.getDetectedLanguage(first) == null, "unversioned originalLanguage cannot seed a source-bound cache");
        List<String> delivered = new ArrayList<>();
        ProductionLanguageCache.detectMessageLanguage(first, null, delivered::add);
        check("original source".equals(LanguageDetector.lastText), "detector receives source payload despite translated caption cache");
        check(delivered.equals(List.of("en")), "current detection delivers its language");
        check("en".equals(ProductionLanguageCache.getDetectedLanguage(first)), "current source retrieves detected language");
        check(ProductionLanguageCache.getDetectedLanguage(message(1, -100, 1, "original source")) == null, "same dialog/id/source in another account has no cached language");
        check(ProductionLanguageCache.getDetectedLanguage(message(0, -101, 1, "original source")) == null, "different dialog has no cached language");
        MessageObject rebuilt = message(0, -100, 1, "original source");
        check("en".equals(ProductionLanguageCache.getDetectedLanguage(rebuilt)), "same-source reconstructed model reuses detection");
        rebuilt.messageOwner.message = "edited source";
        check(ProductionLanguageCache.getDetectedLanguage(rebuilt) == null, "body edit invalidates cached language without edit_date change");
        LanguageDetector.next = "fr";
        ProductionLanguageCache.detectMessageLanguage(rebuilt, null, null);
        check(ProductionLanguageCache.isMessageLanguageRestricted(rebuilt), "new-source target language participates in restriction filtering");
        check(!ProductionLanguageCache.isMessageLanguageRestricted(first), "new-source detection cannot overwrite another source version");
    }

    private static void staleDetectionCannotFilterEditedMessage() {
        LanguageDetector.reset();
        LanguageDetector.defer = true;
        MessageObject message = message(0, -100, 2, "before edit");
        List<String> delivered = new ArrayList<>();
        ProductionLanguageCache.detectMessageLanguage(message, null, delivered::add);
        message.messageOwner.message = "after edit";
        LanguageDetector.successes.get(0).run("fr");
        check(delivered.isEmpty(), "late source detection cannot trigger action filtering callback");
        check(ProductionLanguageCache.getDetectedLanguage(message) == null, "late source detection cannot populate edited-source cache");
        ProductionLanguageCache.detectMessageLanguage(message, null, delivered::add);
        LanguageDetector.successes.get(1).run("en");
        check(delivered.equals(List.of("en")), "new source accepts its own language callback");
        check("en".equals(ProductionLanguageCache.getDetectedLanguage(message)), "new source language is cached");
        ProductionLanguageCache.detectMessageLanguage(message(0, -100, 3, "pending failure"), null, delivered::add);
        MessageObject deleted = message(0, -100, 4, "deleted");
        ProductionLanguageCache.detectMessageLanguage(deleted, null, delivered::add);
        deleted.deleted = true;
        LanguageDetector.failures.get(3).run(new RuntimeException("late failure"));
        check(delivered.equals(List.of("en")), "deleted source rejects delayed error callback");
    }

    private static void lifecycleRejectsLogoutCallbacks() {
        LanguageDetector.reset();
        LanguageDetector.defer = true;
        MessageObject message = message(2, -100, 5, "account session");
        List<String> delivered = new ArrayList<>();
        ProductionLanguageCache.detectMessageLanguage(message, null, delivered::add);
        long before = InlineTranslationController.getInstance(2).getLifecycleGeneration();
        InlineTranslationController.getInstance(2).cleanup();
        check(InlineTranslationController.getInstance(2).getLifecycleGeneration() > before, "cleanup advances account lifecycle");
        LanguageDetector.successes.get(0).run("fr");
        check(delivered.isEmpty() && ProductionLanguageCache.getDetectedLanguage(message) == null, "logout rejects previous-session detection and callback");
        LanguageDetector.defer = false;
        ProductionLanguageCache.detectMessageLanguage(message, null, delivered::add);
        check("en".equals(ProductionLanguageCache.getDetectedLanguage(message)), "new session can detect the same message identity");
        InlineTranslationController.getInstance(1).cleanup();
        check("en".equals(ProductionLanguageCache.getDetectedLanguage(message)), "another account cleanup does not invalidate current cache");
    }

    private static void albumDetectionUsesOriginalCarrier() {
        LanguageDetector.reset();
        MessageObject empty = message(0, -100, 10, "");
        MessageObject carrier = message(0, -100, 11, "original album caption");
        carrier.caption = "translated album caption";
        carrier.translated = true;
        MessageObject.GroupedMessages group = new MessageObject.GroupedMessages();
        group.messages.add(empty);
        group.messages.add(carrier);
        ProductionLanguageCache.detectMessageLanguage(empty, group, null);
        check("original album caption".equals(LanguageDetector.lastText), "album detection uses original carrier rather than translated display caption");
        check("en".equals(ProductionLanguageCache.getDetectedLanguage(empty, group)), "noncarrier cache lookup resolves the same caption source");
        check("en".equals(ProductionLanguageCache.getDetectedLanguage(carrier)), "language is cached on the real source carrier");
        LanguageDetector.defer = true;
        carrier.messageOwner.message = "source before asynchronous edit";
        List<String> delivered = new ArrayList<>();
        ProductionLanguageCache.detectMessageLanguage(empty, group, delivered::add);
        group.messages.add(message(0, -100, 12, "second caption"));
        LanguageDetector.successes.get(0).run("fr");
        check(delivered.isEmpty(), "album becoming ambiguous rejects the old detection callback");
        check(ProductionLanguageCache.getDetectedLanguage(empty, group) == null, "ambiguous album has no implicit source language");
    }

    private static void contentKindChangesInvalidateDetection() {
        LanguageDetector.reset();
        MessageObject message = message(0, -100, 20, "body");
        ProductionLanguageCache.detectMessageLanguage(message, null, null);
        message.messageOwner.summarizedOpen = true;
        message.messageOwner.summaryText = new org.telegram.tgnet.TLRPC.TL_textWithEntities();
        message.messageOwner.summaryText.text = "summary";
        check(ProductionLanguageCache.getDetectedLanguage(message) == null, "summary content kind does not reuse body language");
        ProductionLanguageCache.detectMessageLanguage(message, null, null);
        check("summary".equals(LanguageDetector.lastText), "summary detection uses original summary");
        message.messageOwner.summarizedOpen = false;
        message.messageOwner.voiceTranscriptionOpen = message.messageOwner.voiceTranscriptionFinal = true;
        message.messageOwner.voiceTranscription = "final transcript";
        check(ProductionLanguageCache.getDetectedLanguage(message) == null, "transcript content kind does not reuse summary language");
        ProductionLanguageCache.detectMessageLanguage(message, null, null);
        check("final transcript".equals(LanguageDetector.lastText), "transcription detection uses final original text");
        message.messageOwner.voiceTranscription = "edited final transcript";
        check(ProductionLanguageCache.getDetectedLanguage(message) == null, "transcription revision invalidates language without edit_date");
    }

    private static void check(boolean condition, String message) {
        ++checks;
        if (!condition) throw new AssertionError(message);
    }
}
