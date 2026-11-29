package org.icegram.messenger.xray;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;

import java.util.ArrayList;
import java.util.LinkedHashMap;

final class XrayIpc implements ServiceConnection {
    interface Callback { void complete(Bundle result); }

    private static final class Pending {
        Bundle input;
        Callback callback;
        Runnable timeout;
    }

    private final Context context;
    private final Class<?> service;
    private final boolean keepBound;
    private final Runnable disconnected;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final LinkedHashMap<Integer, Pending> pending = new LinkedHashMap<>();
    private final Messenger receiver = new Messenger(new Handler(Looper.getMainLooper(), message -> {
        finish(message.arg1, message.getData());
        return true;
    }));
    private Messenger remote;
    private boolean bound;
    private int sequence;

    XrayIpc(Context context, Class<?> service, boolean keepBound, Runnable disconnected) {
        this.context = context.getApplicationContext();
        this.service = service;
        this.keepBound = keepBound;
        this.disconnected = disconnected;
    }

    void request(Bundle input, Callback callback) {
        if (service == XrayProbeService.class) {
            input.putString("sensitivity", XrayAutomationSettings.sensitivity());
            input.putLong("freshness", XrayAutomationSettings.interval() * 120_000L);
        }
        if (pending.size() >= 4) { callback.complete(new Bundle()); return; }
        int identifier = ++sequence;
        Pending item = new Pending();
        item.input = input;
        item.callback = callback;
        item.timeout = () -> finish(identifier, new Bundle());
        pending.put(identifier, item);
        handler.postDelayed(item.timeout, 150_000);
        if (remote != null) {
            send(identifier, item);
        } else if (!bound) {
            try {
                bound = context.bindService(new Intent(context, service), this, Context.BIND_AUTO_CREATE | Context.BIND_IMPORTANT);
            } catch (Exception ignored) {
                bound = false;
            }
            if (!bound) failAll();
        }
    }

    private void send(int identifier, Pending item) {
        Message message = Message.obtain(null, 1, identifier, 0);
        message.replyTo = receiver;
        message.setData(item.input);
        try {
            remote.send(message);
        } catch (Exception ignored) {
            finish(identifier, new Bundle());
        }
    }

    private void finish(int identifier, Bundle result) {
        Pending item = pending.remove(identifier);
        if (item == null) return;
        handler.removeCallbacks(item.timeout);
        item.callback.complete(result);
        if (!keepBound && pending.isEmpty()) unbind();
    }

    private void failAll() {
        for (Integer identifier : new ArrayList<>(pending.keySet())) finish(identifier, new Bundle());
    }

    void close() {
        unbind();
        failAll();
    }

    private void unbind() {
        remote = null;
        if (!bound) return;
        bound = false;
        try { context.unbindService(this); } catch (Exception ignored) {}
    }

    @Override
    public void onServiceConnected(ComponentName name, IBinder binder) {
        remote = new Messenger(binder);
        for (Integer identifier : new ArrayList<>(pending.keySet())) {
            Pending item = pending.get(identifier);
            if (item != null) send(identifier, item);
        }
    }

    @Override
    public void onServiceDisconnected(ComponentName name) {
        remote = null;
        failAll();
        if (disconnected != null) disconnected.run();
    }

    @Override
    public void onBindingDied(ComponentName name) { onServiceDisconnected(name); }

    @Override
    public void onNullBinding(ComponentName name) { onServiceDisconnected(name); }
}
