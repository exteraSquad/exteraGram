/* icegram additions. Licensed under GPL-3.0-or-later. */
package org.icegram.messenger;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

public final class DeletedMessageTracker {
    public static final long LOCAL_DELETE_TTL_MS = 10 * 60 * 1000L;

    private static final DeletedMessageTracker INSTANCE = new DeletedMessageTracker();

    private final Map<Key, Long> localDeletes = new HashMap<>();

    private DeletedMessageTracker() {
    }

    public static DeletedMessageTracker getInstance() {
        return INSTANCE;
    }

    public synchronized void markLocalDelete(int accountId, long dialogId, int messageId) {
        markLocalDelete(accountId, dialogId, messageId, System.currentTimeMillis());
    }

    synchronized void markLocalDelete(int accountId, long dialogId, int messageId, long nowMs) {
        pruneExpired(nowMs);
        localDeletes.put(new Key(accountId, dialogId, messageId), nowMs + LOCAL_DELETE_TTL_MS);
    }

    public synchronized boolean consumeLocalDelete(int accountId, long dialogId, int messageId) {
        return consumeLocalDelete(accountId, dialogId, messageId, System.currentTimeMillis());
    }

    synchronized boolean consumeLocalDelete(int accountId, long dialogId, int messageId, long nowMs) {
        pruneExpired(nowMs);
        Long expiresAt = localDeletes.remove(new Key(accountId, dialogId, messageId));
        return expiresAt != null && expiresAt > nowMs;
    }

    private void pruneExpired(long nowMs) {
        Iterator<Map.Entry<Key, Long>> iterator = localDeletes.entrySet().iterator();
        while (iterator.hasNext()) {
            if (iterator.next().getValue() <= nowMs) {
                iterator.remove();
            }
        }
    }

    private static final class Key {
        private final int accountId;
        private final long dialogId;
        private final int messageId;

        private Key(int accountId, long dialogId, int messageId) {
            this.accountId = accountId;
            this.dialogId = dialogId;
            this.messageId = messageId;
        }

        @Override
        public boolean equals(Object other) {
            if (this == other) {
                return true;
            }
            if (!(other instanceof Key)) {
                return false;
            }
            Key key = (Key) other;
            return accountId == key.accountId && dialogId == key.dialogId && messageId == key.messageId;
        }

        @Override
        public int hashCode() {
            int result = accountId;
            result = 31 * result + Long.hashCode(dialogId);
            result = 31 * result + messageId;
            return result;
        }
    }
}
