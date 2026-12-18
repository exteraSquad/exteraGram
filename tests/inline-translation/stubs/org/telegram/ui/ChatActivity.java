package org.telegram.ui;

import org.telegram.messenger.MessageObject;

public final class ChatActivity {
    public static CharSequence getMessageCaption(MessageObject message, MessageObject.GroupedMessages group, int[] id) {
        if (message.caption != null) return message.caption;
        if (group != null) for (MessageObject member : group.messages) if (member.caption != null) { id[0] = member.getId(); return member.caption; }
        return null;
    }
}
