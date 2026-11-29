package org.icegram.messenger.xray;

public final class XrayCheckBudget {
    private static int active;

    private XrayCheckBudget() {}

    public static synchronized Lease acquire() {
        if (active >= 3) return null;
        active++;
        return new Lease();
    }

    public static final class Lease implements AutoCloseable {
        private boolean closed;

        private Lease() {}

        @Override
        public void close() {
            synchronized (XrayCheckBudget.class) {
                if (closed) return;
                closed = true;
                active--;
            }
        }
    }
}
