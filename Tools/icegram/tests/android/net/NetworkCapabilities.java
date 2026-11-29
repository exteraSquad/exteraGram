package android.net;

import java.util.HashSet;

public final class NetworkCapabilities {
    public static final int TRANSPORT_WIFI = 1;
    public static final int TRANSPORT_VPN = 4;
    private final HashSet<Integer> transports = new HashSet<>();

    public NetworkCapabilities addTransportType(int transport) { transports.add(transport); return this; }
    public boolean hasTransport(int transport) { return transports.contains(transport); }
}
