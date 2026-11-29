/* icegram additions. Licensed under GPL-3.0-or-later. */
package org.icegram.messenger;

public final class DeletedMessageEntry {
    public final long id;
    public final int accountId;
    public final long dialogId;
    public final int messageId;
    public final int messageDate;
    public final int deletedAt;
    public final long senderId;
    public final String text;
    public final String mediaType;
    public final String mediaPath;

    public DeletedMessageEntry(long id, int accountId, long dialogId, int messageId, int messageDate,
                               int deletedAt, long senderId, String text, String mediaType, String mediaPath) {
        this.id = id;
        this.accountId = accountId;
        this.dialogId = dialogId;
        this.messageId = messageId;
        this.messageDate = messageDate;
        this.deletedAt = deletedAt;
        this.senderId = senderId;
        this.text = text;
        this.mediaType = mediaType;
        this.mediaPath = mediaPath;
    }
}
