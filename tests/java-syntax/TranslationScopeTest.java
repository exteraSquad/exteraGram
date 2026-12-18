package com.exteragram.messenger.translator.core;

public final class TranslationScopeTest {
    private static int checks;

    public static void main(String[] args) {
        int accountA = 97;
        int accountB = 98;
        long dialog = -4242L;
        TranslationScope autoA = new TranslationScope(accountA, dialog, 0);
        TranslationScope inlineA = new TranslationScope(accountA, dialog, 1);
        TranslationScope autoB = new TranslationScope(accountB, dialog, 0);
        check(autoA.matches(accountA, dialog, 0), "exact scope matches");
        check(!autoA.matches(accountB, dialog, 0), "same dialog on another account is isolated");
        check(!inlineA.matches(accountA, dialog, 0), "auto cancellation does not match inline purpose");
        check(autoA.matches(accountA, null, 0), "account-purpose cancellation spans that purpose's dialogs");
        check(autoA.matches(accountA, dialog, null), "account-dialog cancellation spans purposes");
        check(!autoA.matches(null, dialog, 1), "different purpose remains distinct under global dialog selector");
        long priorEpoch = TranslationScope.currentEpoch(accountA);
        TranslationScope.invalidateAccount(accountA);
        check(!autoA.isCurrent(), "account cleanup invalidates old in-flight scope");
        check(new TranslationScope(accountA, dialog, 0).isCurrent(), "new work captures the new account epoch");
        check(autoB.isCurrent(), "cleaning one account preserves another account");
        check(TranslationScope.currentEpoch(accountA) == priorEpoch + 1, "account epoch advances exactly once");
        System.out.println("TranslationScope: " + checks + " assertions passed");
    }

    private static void check(boolean condition, String message) {
        checks++;
        if (!condition) throw new AssertionError(message);
    }
}
