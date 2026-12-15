package sq.rogue.rosettadrone;

/** One horizontal pulse. Distance is a nominal command, not measured travel. */
final class SwipeFlightPulse {
    static final long DURATION_NS = 800_000_000L;
    private static final float SPEED = 0.25f;
    private long session, end;
    private float forward, lateral;
    void start(long id) { session = id; end = 0; forward = lateral = 0; }
    void accept(long id, long sent, long now, String gesture, String palm) {
        if (end != 0 || id != session || sent < session || sent > now || now - sent >= SliderFlightGate.FRESH_NS || gesture == null) return;
        // Palm-down down is reserved for landing in rehearsal; never reinterpret it as travel.
        if ("down".equals(palm) || (palm == null && "swipe_down".equals(gesture))) return;
        switch (gesture) {
            case "swipe_up": forward = SPEED; break;
            case "swipe_down": forward = -SPEED; break;
            case "swipe_left": lateral = -SPEED; break;
            case "swipe_right": lateral = SPEED; break;
            default: return;
        }
        end = sent + DURATION_NS;
    }
    boolean finished(long now) { return end != 0 && now >= end; }
    float forward(long now) { return end > now ? forward : 0f; }
    float lateral(long now) { return end > now ? lateral : 0f; }
}
