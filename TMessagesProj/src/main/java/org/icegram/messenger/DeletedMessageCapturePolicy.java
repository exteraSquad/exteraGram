/* icegram additions. Licensed under GPL-3.0-or-later. */
package org.icegram.messenger;

public final class DeletedMessageCapturePolicy {
    private DeletedMessageCapturePolicy() {
    }

    public static boolean shouldCapture(boolean enabled, long dialogId, boolean localDelete, boolean excluded, boolean secret, boolean ttl) {
        return enabled && !localDelete && dialogId != 0 && !excluded && !secret && !ttl;
    }
}
