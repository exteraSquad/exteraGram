package org.telegram.messenger;

import org.telegram.tgnet.TLRPC;

public final class MessagesController {
    private static final MessagesController[] instances = new MessagesController[UserConfig.MAX_ACCOUNT_COUNT];
    private final TranslateController translate = new TranslateController();
    public TLRPC.Chat chat;
    public static MessagesController getInstance(int account) { if (instances[account] == null) instances[account] = new MessagesController(); return instances[account]; }
    public TranslateController getTranslateController() { return translate; }
    public TLRPC.InputPeer getInputPeer(long dialog) { return new TLRPC.InputPeer(); }
    public TLRPC.Chat getChat(long id) { return chat; }
}
