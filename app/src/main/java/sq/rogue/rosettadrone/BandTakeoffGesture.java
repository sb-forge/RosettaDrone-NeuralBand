package sq.rogue.rosettadrone;

/** Built-in one-shot gestures carried by the protected Air Gestures relay. */
public enum BandTakeoffGesture {
    INDEX_DOUBLE("Index double tap", "index_double", true),
    SWIPE_UP("Swipe up", "swipe_up", false),
    SWIPE_LEFT("Swipe left", "swipe_left", false),
    SWIPE_RIGHT("Swipe right", "swipe_right", false),
    SWIPE_DOWN("Swipe down", "swipe_down", false),
    INDEX_TAP("Index tap", "index_tap", true),
    INDEX_TRIPLE("Index triple tap", "index_triple", true),
    INDEX_HOLD("Index hold", "index_hold", true),
    MIDDLE_TAP("Middle tap", "middle_tap", true),
    MIDDLE_DOUBLE("Middle double tap", "middle_double", true),
    MIDDLE_TRIPLE("Middle triple tap", "middle_triple", true),
    MIDDLE_HOLD("Middle hold", "middle_hold", true),
    INDEX_DRAG_LEFT("Index drag left", "index_drag_left", true),
    INDEX_DRAG_RIGHT("Index drag right", "index_drag_right", true),
    INDEX_DRAG_TOWARD("Index drag toward", "index_drag_toward", true),
    INDEX_DRAG_AWAY("Index drag away", "index_drag_away", true),
    INDEX_DRAG_UP("Index drag up", "index_drag_up", true),
    INDEX_DRAG_DOWN("Index drag down", "index_drag_down", true),
    MIDDLE_DRAG_LEFT("Middle drag left", "middle_drag_left", true),
    MIDDLE_DRAG_RIGHT("Middle drag right", "middle_drag_right", true),
    MIDDLE_DRAG_TOWARD("Middle drag toward", "middle_drag_toward", true),
    MIDDLE_DRAG_AWAY("Middle drag away", "middle_drag_away", true),
    MIDDLE_DRAG_UP("Middle drag up", "middle_drag_up", true),
    MIDDLE_DRAG_DOWN("Middle drag down", "middle_drag_down", true),
    OFF("Not assigned", null, false);

    public static final String PREFERENCE="pref_band_takeoff_gesture";
    public final String label;
    private final String event;
    private final boolean discrete;
    BandTakeoffGesture(String label,String event,boolean discrete) {
        this.label=label; this.event=event; this.discrete=discrete;
    }
    public String eventId() { return event; }
    public static BandTakeoffGesture stored(String saved) { return from(saved); }
    static BandTakeoffGesture from(String saved) {
        if (saved==null) return INDEX_DOUBLE;
        try { return valueOf(saved); } catch (IllegalArgumentException invalid) { return OFF; }
    }
    static BandTakeoffGesture received(String discrete,String swipe) {
        for (BandTakeoffGesture value:values()) {
            if (value.event!=null && (value.discrete ? swipe==null && value.event.equals(discrete)
                    : discrete==null && value.event.equals(swipe))) return value;
        }
        return OFF;
    }

    static final class Arm {
        static final long WINDOW_NS=10_000_000_000L;
        private long armedAt;
        private BandTakeoffGesture choice=OFF;
        boolean arm(BandTakeoffGesture gesture,long now) {
            clear();
            if (gesture==OFF || now<=0) return false;
            choice=gesture; armedAt=now; return true;
        }
        boolean active() { return choice!=OFF; }
        boolean expired(long now) { return active() && now-armedAt>=WINDOW_NS; }
        boolean consume(BandTakeoffGesture received,long sent,long now) {
            if (!active() || expired(now) || received!=choice || sent<=armedAt || sent>now) return false;
            clear(); return true;
        }
        void clear() {armedAt=0; choice=OFF;}
    }
}
