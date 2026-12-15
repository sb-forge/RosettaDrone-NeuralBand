package sq.rogue.rosettadrone;

/** Serializes mode requests. An obsolete completion must never retry or configure enable. */
final class VirtualStickReleaseGuard {
    interface Result { void complete(boolean ok); }
    interface Adapter {
        boolean mayEnable();
        void request(boolean enabled, Result result);
        void enableAdvancedMode();
        void retryLater(Runnable retry);
    }

    private static final int MAX_ATTEMPTS = 3;
    private final Adapter adapter;
    private Boolean desired;
    private Boolean applied;
    private int generation;
    private long serial;
    private long inFlight;

    VirtualStickReleaseGuard(Adapter adapter) { this.adapter = adapter; }

    synchronized boolean hasOutstandingRequest() { return inFlight != 0; }

    synchronized void set(boolean enabled) {
        if (enabled && !adapter.mayEnable()) return;
        if (desired != null && desired == enabled && (inFlight != 0 || (applied != null && applied == enabled))) return;
        desired = enabled;
        generation++;
        if (inFlight == 0) submit(generation, 1);
    }

    private synchronized void submit(int version, int attempt) {
        if (version != generation || inFlight != 0 || desired == null) return;
        boolean enabled = desired;
        if (enabled && !adapter.mayEnable()) return;
        long requestId = ++serial;
        inFlight = requestId;
        adapter.request(enabled, ok -> complete(requestId, version, attempt, enabled, ok));
    }

    private synchronized void complete(long requestId, int version, int attempt, boolean enabled, boolean ok) {
        if (requestId != inFlight) return;
        inFlight = 0;
        applied = ok ? enabled : null;
        if (version != generation) {
            submit(generation, 1);
            return;
        }
        if (enabled && !adapter.mayEnable()) {
            set(false);
            return;
        }
        if (ok) {
            if (enabled) adapter.enableAdvancedMode();
        } else if (attempt < MAX_ATTEMPTS) {
            adapter.retryLater(() -> submit(version, attempt + 1));
        }
    }
}
