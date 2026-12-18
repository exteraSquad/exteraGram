package org.telegram.messenger;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

public final class NotificationCenter {
    public interface NotificationCenterDelegate { void didReceivedNotification(int id, int account, Object... args); }
    public static final int messagesDeleted = 1, replaceMessagesObjects = 2, appDidLogout = 3, messageTranslated = 4, messageTranslating = 5, showBulletin = 6;
    private static final NotificationCenter[] instances = new NotificationCenter[UserConfig.MAX_ACCOUNT_COUNT];
    private static final NotificationCenter global = new NotificationCenter(-1);
    private final int account;
    private final Map<Integer, ArrayList<NotificationCenterDelegate>> observers = new HashMap<>();
    private NotificationCenter(int account) { this.account = account; }
    public static NotificationCenter getInstance(int account) { if (instances[account] == null) instances[account] = new NotificationCenter(account); return instances[account]; }
    public static NotificationCenter getGlobalInstance() { return global; }
    public void addObserver(NotificationCenterDelegate observer, int id) { observers.computeIfAbsent(id, ignored -> new ArrayList<>()).add(observer); }
    public void postNotificationName(int id, Object... args) {
        for (NotificationCenterDelegate observer : observers.getOrDefault(id, new ArrayList<>())) observer.didReceivedNotification(id, account, args);
    }
}
