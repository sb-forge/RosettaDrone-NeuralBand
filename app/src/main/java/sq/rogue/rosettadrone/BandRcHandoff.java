package sq.rogue.rosettadrone;

/** A stick deflection invalidates all band input up to the next safe neutral boundary. */
final class BandRcHandoff {
    private boolean paused;
    boolean pause() {
        if (paused) return false;
        paused=true;
        return true;
    }
    boolean paused() { return paused; }
    boolean resumeIfReady(boolean idle, boolean sticksCentered, boolean freshAircraftState) {
        if (!paused || !idle || !sticksCentered || !freshAircraftState) return false;
        clear();
        return true;
    }
    void clear() { paused=false; }
}
