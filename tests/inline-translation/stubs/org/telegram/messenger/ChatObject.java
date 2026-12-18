package org.telegram.messenger;

import org.telegram.tgnet.TLRPC;

public final class ChatObject {
    public static boolean isPublic(TLRPC.Chat chat) { return chat != null && chat.publicChat; }
}
