package sq.rogue.rosettadrone;

/** Separate bounded flight actions, not Virtual Stick movement commands. */
final class BandFlightAction {
    enum Kind { TAKEOFF, LAND, CONFIRM_LAND }
    enum Result { PROMPT, WAIT, CONFIRMED }
    private static final long EARLIEST = 350_000_000L, WINDOW = 4_000_000_000L;
    private Kind primed;
    private BandLandingGesture binding;
    private long first;

    static Kind resolve(Kind requested, boolean landingConfirmation) {
        return requested==Kind.LAND && landingConfirmation ? Kind.CONFIRM_LAND : requested;
    }
    Result accept(Kind action, BandLandingGesture selected, long sent) {
        if (primed!=action || binding!=selected || sent-first>=WINDOW) {
            primed=action; binding=selected; first=sent; return Result.PROMPT;
        }
        if (sent-first<EARLIEST) return Result.WAIT;
        clear(); return Result.CONFIRMED;
    }
    void expire(long now) { if (primed!=null && now-first>=WINDOW) clear(); }
    void clear() { primed=null; binding=null; first=0; }
}
