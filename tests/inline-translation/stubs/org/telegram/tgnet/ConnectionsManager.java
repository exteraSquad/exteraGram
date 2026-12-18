package org.telegram.tgnet;

import java.util.ArrayList;

public final class ConnectionsManager {
    public interface Delegate { void run(TLObject response, TLRPC.TL_error error); }
    public static final class Request {
        public TLObject body;
        public Delegate callback;
        public boolean cancelled;
        public void respond(TLObject result) { callback.run(result, null); }
    }
    private static final ConnectionsManager[] instances = new ConnectionsManager[4];
    public final ArrayList<Request> requests = new ArrayList<>();
    public static ConnectionsManager getInstance(int account) { if (instances[account] == null) instances[account] = new ConnectionsManager(); return instances[account]; }
    public int sendRequest(TLObject body, Delegate callback) { Request request = new Request(); request.body = body; request.callback = callback; requests.add(request); return requests.size(); }
    public void cancelRequest(int id, boolean notify) { requests.get(id - 1).cancelled = true; }
    public Request last() { return requests.get(requests.size() - 1); }
}
