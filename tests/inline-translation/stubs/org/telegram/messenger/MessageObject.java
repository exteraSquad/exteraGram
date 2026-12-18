package org.telegram.messenger;

import java.util.ArrayList;
import org.telegram.tgnet.TLRPC;

public final class MessageObject {
    public static final int TYPE_ARTICLE = 24;
    public final int currentAccount;
    public TLRPC.Message messageOwner = new TLRPC.Message();
    public long dialog;
    public int type, contentType;
    public boolean deleted, translated, extendedMedia;
    public CharSequence caption;
    public int translationUpdates;
    public boolean lastTranslationForce;
    public boolean updateTranslation(boolean force) { translationUpdates++; lastTranslationForce = force; return true; }
    public MessageObject(int account, long dialog, int id, String body) { currentAccount = account; this.dialog = dialog; messageOwner.id = id; messageOwner.message = body; }
    public static final class GroupedMessages { public final ArrayList<MessageObject> messages = new ArrayList<>(); }
    public long getDialogId() { return dialog; }
    public int getId() { return messageOwner.id; }
    public boolean hasExtendedMedia() { return extendedMedia; }
    public boolean isPoll() { return messageOwner.media instanceof TLRPC.TL_messageMediaPoll; }
    public boolean isEphemeral() { return false; }
    public boolean isRestrictedMessage;
    public boolean isAnimatedEmoji() { return false; }
    public boolean isDice() { return false; }
    public static TLRPC.MessageMedia getMedia(MessageObject message) { return message.messageOwner.media; }
}
