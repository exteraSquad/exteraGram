package org.icegram.messenger.xray;

import android.app.Service;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public abstract class XrayBoundService extends Service {
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private boolean runtimeReady;
    private Messenger messenger;

    @Override
    public void onCreate() {
        super.onCreate();
        try {
            XrayProcess.configureRuntime();
            runtimeReady = true;
        } catch (Exception ignored) {
            runtimeReady = false;
        }
        messenger = new Messenger(new Handler(Looper.getMainLooper(), request -> {
            if (request.replyTo == null || request.sendingUid != android.os.Process.myUid()) return true;
            int identifier = request.arg1;
            Messenger reply = request.replyTo;
            Bundle input = new Bundle(request.getData());
            executor.execute(() -> {
                Bundle result;
                try {
                    if (!runtimeReady) throw new IllegalStateException("Runtime unavailable");
                    result = handle(input);
                    result.putBoolean("ok", true);
                } catch (Throwable ignored) {
                    result = new Bundle();
                    result.putBoolean("ok", false);
                }
                Message response = Message.obtain(null, 1, identifier, 0);
                response.setData(result);
                try {
                    reply.send(response);
                } catch (Exception ignored) {
                }
            });
            return true;
        }));
    }

    protected abstract Bundle handle(Bundle input) throws Exception;

    @Override
    public IBinder onBind(Intent intent) {
        return messenger.getBinder();
    }

    @Override
    public void onDestroy() {
        executor.shutdownNow();
        super.onDestroy();
        if (XrayProcess.isDedicated()) android.os.Process.killProcess(android.os.Process.myPid());
    }
}
