package com.exteragram.messenger.translator;

/** Run with javac/java; no Android runtime or test framework is required. */
public final class InlineTranslationStateTest {
    private static int checks;

    public static void main(String[] args) {
        mergesRepeatedClicks();
        rejectsLateResultAfterOriginal();
        rejectsReplacedSourceAndConfiguration();
        rejectsPreviousGenerationOfSameVersion();
        keepsOriginalChoiceAcrossInvalidation();
        invalidatesSuccessfulTranslation();
        failureDoesNotStopNewRequest();
        isolatesMessageStates();
        System.out.println("InlineTranslationState: " + checks + " checks passed");
    }

    private static void mergesRepeatedClicks() {
        InlineTranslationState state = new InlineTranslationState();
        check(state.mode == InlineTranslationState.FOLLOW, "new messages follow chat policy");
        long token = state.begin("body-v1/google/en-fr");
        check(token > 0 && state.loading, "first click starts a request");
        check(state.mode == InlineTranslationState.FOLLOW, "loading does not create an explicit original choice");
        check(state.begin("body-v1/google/en-fr") == -1, "repeated clicks merge the request");
        check(state.generation == token, "merging keeps the active request token");
        check(state.complete(token, "body-v1/google/en-fr"), "merged request can complete");
        check(state.mode == InlineTranslationState.TRANSLATED && !state.loading, "success selects translation");
        check(!state.complete(token, "body-v1/google/en-fr"), "duplicate delivery does not apply twice");
    }

    private static void rejectsLateResultAfterOriginal() {
        InlineTranslationState state = new InlineTranslationState();
        long token = state.begin("caption-v1/yandex/auto-zh");
        state.showOriginal();
        check(!state.isCurrent(token, "caption-v1/yandex/auto-zh"), "show original invalidates in-flight work");
        check(!state.complete(token, "caption-v1/yandex/auto-zh"), "late translation cannot undo original choice");
        check(state.mode == InlineTranslationState.ORIGINAL && !state.loading, "original choice stops loading");
        long next = state.begin("caption-v1/yandex/auto-zh");
        check(state.complete(next, "caption-v1/yandex/auto-zh"), "a later explicit translation can succeed");
    }

    private static void rejectsReplacedSourceAndConfiguration() {
        InlineTranslationState state = new InlineTranslationState();
        String[] versions = {
            "body-v1/google/en-fr", "body-v2/google/en-fr", // message edit
            "body-v2/google/en-de", // target language
            "body-v2/microsoft/en-de", // provider
            "summary-v2/microsoft/en-de" // content kind
        };
        long token = state.begin(versions[0]);
        for (int i = 1; i < versions.length; ++i) {
            long next = state.begin(versions[i]);
            check(next > token, "changed source/configuration obtains a new token");
            check(!state.complete(token, versions[i - 1]), "obsolete response is rejected");
            check(!state.complete(next, versions[i - 1]), "current token cannot use obsolete version");
            check(state.isCurrent(next, versions[i]), "current request survives obsolete callback");
            token = next;
        }
        check(state.complete(token, versions[versions.length - 1]), "only latest configuration completes");
    }

    private static void rejectsPreviousGenerationOfSameVersion() {
        InlineTranslationState state = new InlineTranslationState();
        long oldToken = state.begin("v1");
        state.invalidate();
        long newToken = state.begin("v1");
        check(!state.complete(oldToken, "v1"), "a retry rejects its predecessor even with identical text");
        check(state.complete(newToken, "v1"), "retry accepts its own generation");
    }

    private static void keepsOriginalChoiceAcrossInvalidation() {
        InlineTranslationState state = new InlineTranslationState();
        state.showOriginal();
        state.invalidate();
        check(state.mode == InlineTranslationState.ORIGINAL, "configuration change preserves explicit original");
        check(state.version == null && !state.loading, "invalidation drops request version/loading");
    }

    private static void invalidatesSuccessfulTranslation() {
        InlineTranslationState state = new InlineTranslationState();
        long token = state.begin("v1");
        check(state.complete(token, "v1"), "initial translation completes");
        state.invalidate();
        check(state.mode == InlineTranslationState.FOLLOW, "invalid translated content returns to policy");
        check(!state.complete(token, "v1"), "invalidated success cannot be replayed");
    }

    private static void isolatesMessageStates() {
        InlineTranslationState first = new InlineTranslationState();
        InlineTranslationState second = new InlineTranslationState();
        long firstToken = first.begin("same-source");
        long secondToken = second.begin("same-source");
        first.showOriginal();
        check(second.complete(secondToken, "same-source"), "other message remains independent");
        check(!first.complete(firstToken, "same-source"), "cancelled message stays original");
    }

    private static void failureDoesNotStopNewRequest() {
        InlineTranslationState state = new InlineTranslationState();
        long oldToken = state.begin("v1");
        long newToken = state.begin("v2");
        check(!state.fail(oldToken, "v1"), "obsolete failure cannot stop a newer request");
        check(state.isCurrent(newToken, "v2"), "new request remains loading after old failure");
        check(state.fail(newToken, "v2"), "active failure stops loading");
        check(!state.loading && state.mode == InlineTranslationState.FOLLOW, "failed first translation keeps policy choice");
        state.showOriginal();
        long retryToken = state.begin("v2");
        check(state.fail(retryToken, "v2"), "failure after original can be retried");
        check(state.mode == InlineTranslationState.ORIGINAL, "failed retry preserves explicit original");
    }

    private static void check(boolean condition, String message) {
        ++checks;
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
