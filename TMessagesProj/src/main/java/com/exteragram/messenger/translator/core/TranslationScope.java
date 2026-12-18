package com.exteragram.messenger.translator.core;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/** Account/dialog/purpose identity for cancellable HTTP translation work. */
public final class TranslationScope {
    private static final ConcurrentHashMap<Integer, AtomicLong> ACCOUNT_EPOCHS = new ConcurrentHashMap<>();

    public final int account;
    public final long dialogId;
    public final int purpose;
    private final long accountEpoch;

    public TranslationScope(int account, long dialogId, int purpose) {
        this.account = account;
        this.dialogId = dialogId;
        this.purpose = purpose;
        this.accountEpoch = currentEpoch(account);
    }

    public boolean matches(Integer account, Long dialogId, Integer purpose) {
        return (account == null || this.account == account)
                && (dialogId == null || this.dialogId == dialogId)
                && (purpose == null || this.purpose == purpose);
    }

    public boolean belongsToAccount(int account) {
        return this.account == account;
    }

    public boolean isCurrent() {
        return accountEpoch == currentEpoch(account);
    }

    public static long currentEpoch(int account) {
        return ACCOUNT_EPOCHS.computeIfAbsent(account, ignored -> new AtomicLong()).get();
    }

    public static long invalidateAccount(int account) {
        return ACCOUNT_EPOCHS.computeIfAbsent(account, ignored -> new AtomicLong()).incrementAndGet();
    }
}
