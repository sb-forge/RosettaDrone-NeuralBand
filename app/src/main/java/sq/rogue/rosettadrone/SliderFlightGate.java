package sq.rogue.rosettadrone;

/** A single fresh forward/back pulse per explicitly enabled session. Uses monotonic nanoseconds. */
final class SliderFlightGate {
    static final long FRESH_NS = 175_000_000L;
    static final long MOTION_NS = 2_000_000_000L;
    private long session, frame, motion;
    private int position;
    private boolean ended;
    void start(long id) { session = id; frame = motion = 0; position = 0; ended = false; }
    void sample(long id, long sent, long now, String gesture, int detents) {
        if (ended || shouldRelease(now) || id != session || sent < session || sent <= frame || sent > now || now - sent >= FRESH_NS) return;
        if (motion != 0 && (sent - frame >= FRESH_NS || detents == 0 || !"index_left_right".equals(gesture))) {
            ended = true;
            return;
        }
        if (!"index_left_right".equals(gesture)) return;
        frame = sent;
        position = Math.max(-3, Math.min(3, detents));
        if (position != 0 && motion == 0) motion = sent;
    }
    boolean shouldRelease(long now) {
        return ended || (motion != 0 && (now - frame >= FRESH_NS || now - motion >= MOTION_NS));
    }
    float speed(long now) { return !shouldRelease(now) && frame > 0 && now - frame < FRESH_NS ? position * 0.1f : 0f; }
}
