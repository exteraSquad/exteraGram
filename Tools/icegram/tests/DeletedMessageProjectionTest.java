/* icegram additions. Licensed under GPL-3.0-or-later. */
package org.icegram.messenger;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;

public final class DeletedMessageProjectionTest {
    public static void main(String[] args) {
        DeletedMessageProjection.Snapshot newest = snapshot(1, 42, 12, 1_200, true, false, false, false);
        DeletedMessageProjection.Snapshot sameDayOlder = snapshot(2, 42, 11, 1_200, false, false, false, false);
        DeletedMessageProjection.Snapshot previousDay = snapshot(3, 42, 10, 1_100, true, false, false, false);
        DeletedMessageProjection.Snapshot otherDialog = snapshot(4, 43, 99, 1_200, true, false, false, false);
        DeletedMessageProjection.Snapshot secret = snapshot(5, 42, 9, 1_200, true, true, false, false);
        DeletedMessageProjection.Snapshot ttl = snapshot(6, 42, 8, 1_200, true, false, true, false);
        DeletedMessageProjection.Snapshot excluded = snapshot(7, 42, 7, 1_200, true, false, false, true);

        ArrayList<DeletedMessageProjection.Snapshot> snapshots = new ArrayList<>(Arrays.asList(
                previousDay, sameDayOlder, newest, newest, otherDialog, secret, ttl, excluded
        ));
        ArrayList<DeletedMessageProjection.Snapshot> selected = DeletedMessageProjection.selectForLoadedRange(
                true, 42, snapshots, 10, 12, 1_100, 1_200, Collections.emptyList());
        check(selected.size() == 3, "duplicate snapshots are removed");
        check(selected.get(0).messageId == 12 && selected.get(1).messageId == 11 && selected.get(2).messageId == 10, "newest-first order is stable");
        check(!selected.get(1).hasSerializedMessage, "legacy text fallback remains representable");
        check(DeletedMessageProjection.selectForLoadedRange(true, 42, snapshots, 10, 12, 1_100, 1_200, Collections.singleton(11)).size() == 2, "existing ids are removed");

        check(DeletedMessageProjection.selectForLoadedRange(false, 42, snapshots, 1, 100, 1_000, 2_000, null).isEmpty(), "disabled option is штатно empty");
        check(DeletedMessageProjection.selectForLoadedRange(true, 43, snapshots, 1, 100, 1_000, 2_000, null).size() == 1, "dialog is part of projection scope");
        check(DeletedMessageProjection.selectForLoadedRange(true, 42, snapshots, 12, 12, 1_300, 1_200, null).size() == 1, "inclusive boundaries are accepted");
        check(DeletedMessageProjection.selectForLoadedRange(true, 42, snapshots, 13, 20, 1_100, 1_100, null).size() == 1, "date boundary can select an id outside the id interval");
        check(DeletedMessageProjection.selectForLoadedRange(true, 42, snapshots, 13, 20, 1_300, 1_400, null).isEmpty(), "outside id and date boundaries are rejected");
        check(!DeletedMessageProjection.isEligible(true, secret, 42), "secret snapshot is rejected");
        check(!DeletedMessageProjection.isEligible(true, ttl, 42), "TTL snapshot is rejected");
        check(!DeletedMessageProjection.isEligible(true, excluded, 42), "excluded dialog snapshot is rejected");
        System.out.println("Deleted-message projection tests passed");
    }

    private static DeletedMessageProjection.Snapshot snapshot(long entryId, long dialogId, int messageId,
                                                               int messageDate, boolean serialized,
                                                               boolean secret, boolean ttl, boolean excluded) {
        return new DeletedMessageProjection.Snapshot(entryId, dialogId, messageId, messageDate,
                serialized, secret, ttl, excluded);
    }

    private static void check(boolean condition, String name) {
        if (!condition) {
            throw new AssertionError(name);
        }
    }
}
