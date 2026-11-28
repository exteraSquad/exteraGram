/* icegram additions. Licensed under GPL-3.0-or-later. */
package org.icegram.messenger;

import org.icegram.messenger.DeletedMessageCapturePolicy;
import org.icegram.messenger.DeletedMessageTracker;

public final class DeletedMessageCapturePolicyTest {
    public static void main(String[] args) {
        DeletedMessageTracker tracker = DeletedMessageTracker.getInstance();
        tracker.markLocalDelete(0, -100, 7, 1_000L);
        check(tracker.consumeLocalDelete(0, -100, 7, 1_001L), "local delete is recognized");
        check(!DeletedMessageCapturePolicy.shouldCapture(true, -100, true, false, false, false), "local delete is not captured");
        check(DeletedMessageCapturePolicy.shouldCapture(true, -100, false, false, false, false), "external delete is captured");
        check(!DeletedMessageCapturePolicy.shouldCapture(true, 0, false, false, false, false), "empty dialog is excluded");
        check(!DeletedMessageCapturePolicy.shouldCapture(false, -100, false, false, false, false), "disabled option is excluded");
        check(!DeletedMessageCapturePolicy.shouldCapture(true, -100, false, true, false, false), "excluded dialog is excluded");
        check(!DeletedMessageCapturePolicy.shouldCapture(true, -100, false, false, true, false), "secret chat is excluded");
        check(!DeletedMessageCapturePolicy.shouldCapture(true, -100, false, false, false, true), "TTL message is excluded");

        tracker.markLocalDelete(2, 100, 9, 2_000L);
        check(!tracker.consumeLocalDelete(2, 100, 9, 2_000L + DeletedMessageTracker.LOCAL_DELETE_TTL_MS), "local marker expires");
        tracker.markLocalDelete(0, -100, 7, 3_000L);
        check(!tracker.consumeLocalDelete(1, -100, 7, 3_001L), "account is part of local key");
        check(!tracker.consumeLocalDelete(0, -101, 7, 3_001L), "dialog is part of local key");
        check(!tracker.consumeLocalDelete(0, -100, 8, 3_001L), "message is part of local key");
        tracker.markLocalDelete(0, -100, 7);
        check(tracker.consumeLocalDeleteForUpdate(0, 0, 7), "dialog-less update matches local marker");
        tracker.markExternalDelete(0, 0, 11);
        check(tracker.consumeExternalDelete(0, -100, 11), "dialog-less external marker matches loaded dialog");
        tracker.markExternalDelete(0, -100, 12);
        check(!tracker.consumeExternalDelete(1, -100, 12), "external marker is account-scoped");
        System.out.println("Deleted-message policy tests passed");
    }

    private static void check(boolean condition, String name) {
        if (!condition) {
            throw new AssertionError(name);
        }
    }
}
