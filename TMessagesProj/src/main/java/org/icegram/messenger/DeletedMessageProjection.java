/* icegram additions. Licensed under GPL-3.0-or-later. */
package org.icegram.messenger;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class DeletedMessageProjection {
    private DeletedMessageProjection() {
    }

    public static final class Snapshot {
        public final long entryId;
        public final long dialogId;
        public final int messageId;
        public final int messageDate;
        public final boolean hasSerializedMessage;
        public final boolean secret;
        public final boolean ttl;
        public final boolean excluded;

        public Snapshot(long entryId, long dialogId, int messageId, int messageDate,
                        boolean hasSerializedMessage, boolean secret, boolean ttl, boolean excluded) {
            this.entryId = entryId;
            this.dialogId = dialogId;
            this.messageId = messageId;
            this.messageDate = messageDate;
            this.hasSerializedMessage = hasSerializedMessage;
            this.secret = secret;
            this.ttl = ttl;
            this.excluded = excluded;
        }
    }

    private static final Comparator<Snapshot> NEWEST_FIRST = (left, right) -> {
        if (left.messageDate != right.messageDate) {
            return Integer.compare(right.messageDate, left.messageDate);
        }
        if (left.messageId != right.messageId) {
            return Integer.compare(right.messageId, left.messageId);
        }
        return Long.compare(right.entryId, left.entryId);
    };

    public static boolean isEligible(boolean enabled, Snapshot snapshot, long dialogId) {
        return enabled && snapshot != null && dialogId != 0 && snapshot.dialogId == dialogId
                && !snapshot.secret && !snapshot.ttl && !snapshot.excluded;
    }

    public static boolean isInLoadedRange(Snapshot snapshot, int minMessageId, int maxMessageId,
                                          int minDate, int maxDate) {
        if (snapshot == null) {
            return false;
        }
        boolean idMatches = minMessageId <= maxMessageId
                && snapshot.messageId >= minMessageId && snapshot.messageId <= maxMessageId;
        boolean dateMatches = minDate <= maxDate
                && snapshot.messageDate >= minDate && snapshot.messageDate <= maxDate;
        return idMatches || dateMatches;
    }

    public static ArrayList<Snapshot> selectForLoadedRange(boolean enabled, long dialogId,
                                                            Collection<Snapshot> snapshots,
                                                            int minMessageId, int maxMessageId,
                                                            int minDate, int maxDate,
                                                            Collection<Integer> existingMessageIds) {
        ArrayList<Snapshot> result = new ArrayList<>();
        if (!enabled || dialogId == 0 || snapshots == null) {
            return result;
        }
        Set<Integer> existingIds = existingMessageIds == null
                ? Collections.emptySet() : new HashSet<>(existingMessageIds);
        Set<Integer> addedIds = new HashSet<>();
        for (Snapshot snapshot : snapshots) {
            if (!isEligible(enabled, snapshot, dialogId)
                    || !isInLoadedRange(snapshot, minMessageId, maxMessageId, minDate, maxDate)
                    || existingIds.contains(snapshot.messageId)
                    || !addedIds.add(snapshot.messageId)) {
                continue;
            }
            result.add(snapshot);
        }
        result.sort(NEWEST_FIRST);
        return result;
    }

    public static int compareNewestFirst(Snapshot left, Snapshot right) {
        return NEWEST_FIRST.compare(left, right);
    }
}
