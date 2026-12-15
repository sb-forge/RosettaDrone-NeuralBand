package sq.rogue.rosettadrone;

/** A landing binding is independent of takeoff and of the preview profile. */
public enum BandLandingGesture {
    SWIPE_DOWN_PALM_DOWN("Swipe down · Palm down", null),
    INDEX_DOUBLE("Index double tap", BandTakeoffGesture.INDEX_DOUBLE),
    SWIPE_UP("Swipe up", BandTakeoffGesture.SWIPE_UP),
    SWIPE_LEFT("Swipe left", BandTakeoffGesture.SWIPE_LEFT),
    SWIPE_RIGHT("Swipe right", BandTakeoffGesture.SWIPE_RIGHT),
    SWIPE_DOWN(BandTakeoffGesture.SWIPE_DOWN),
    INDEX_TAP(BandTakeoffGesture.INDEX_TAP),
    INDEX_TRIPLE(BandTakeoffGesture.INDEX_TRIPLE),
    INDEX_HOLD(BandTakeoffGesture.INDEX_HOLD),
    MIDDLE_TAP(BandTakeoffGesture.MIDDLE_TAP),
    MIDDLE_DOUBLE(BandTakeoffGesture.MIDDLE_DOUBLE),
    MIDDLE_TRIPLE(BandTakeoffGesture.MIDDLE_TRIPLE),
    MIDDLE_HOLD(BandTakeoffGesture.MIDDLE_HOLD),
    INDEX_DRAG_LEFT(BandTakeoffGesture.INDEX_DRAG_LEFT),
    INDEX_DRAG_RIGHT(BandTakeoffGesture.INDEX_DRAG_RIGHT),
    INDEX_DRAG_TOWARD(BandTakeoffGesture.INDEX_DRAG_TOWARD),
    INDEX_DRAG_AWAY(BandTakeoffGesture.INDEX_DRAG_AWAY),
    INDEX_DRAG_UP(BandTakeoffGesture.INDEX_DRAG_UP),
    INDEX_DRAG_DOWN(BandTakeoffGesture.INDEX_DRAG_DOWN),
    MIDDLE_DRAG_LEFT(BandTakeoffGesture.MIDDLE_DRAG_LEFT),
    MIDDLE_DRAG_RIGHT(BandTakeoffGesture.MIDDLE_DRAG_RIGHT),
    MIDDLE_DRAG_TOWARD(BandTakeoffGesture.MIDDLE_DRAG_TOWARD),
    MIDDLE_DRAG_AWAY(BandTakeoffGesture.MIDDLE_DRAG_AWAY),
    MIDDLE_DRAG_UP(BandTakeoffGesture.MIDDLE_DRAG_UP),
    MIDDLE_DRAG_DOWN(BandTakeoffGesture.MIDDLE_DRAG_DOWN),
    OFF("Not assigned", null);

    public static final String PREFERENCE="pref_band_landing_gesture";
    public final String label;
    private final BandTakeoffGesture event;

    BandLandingGesture(String label, BandTakeoffGesture event) { this.label=label; this.event=event; }
    BandLandingGesture(BandTakeoffGesture event) { this(event.label,event); }
    public String eventId() { return this==SWIPE_DOWN_PALM_DOWN ? "swipe_down" : event==null ? null : event.eventId(); }
    public String requiredPalm() { return this==SWIPE_DOWN_PALM_DOWN ? "down" : null; }
    public static BandLandingGesture stored(String saved) { return from(saved); }
    static BandLandingGesture from(String saved) {
        if (saved==null) return SWIPE_DOWN_PALM_DOWN;
        try { return valueOf(saved); } catch (IllegalArgumentException invalid) { return OFF; }
    }
    boolean matches(String discrete, String swipe, String palm, BandTakeoffGesture frame) {
        if (this==OFF) return false;
        if (this==SWIPE_DOWN_PALM_DOWN) return discrete==null && "swipe_down".equals(swipe) && "down".equals(palm);
        return event==frame;
    }
    boolean reservesFrame(boolean airborne, boolean confirming) { return this!=OFF && (airborne || confirming); }
}
