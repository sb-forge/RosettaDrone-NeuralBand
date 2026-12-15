package sq.rogue.rosettadrone;

/** Distinguishes confirmed-ON neutral-to-stick movement from cleanup. */
final class DjiHandoffEvidence {
    private boolean on, centered, moved, releasing, rcRelease;
    void confirmOn() { if (!releasing) on = true; }
    boolean sample(int lh, int lv, int rh, int rv) {
        if (!on || releasing) return false;
        if (Math.abs(lh) < 70 && Math.abs(lv) < 70 && Math.abs(rh) < 70 && Math.abs(rv) < 70) centered = true;
        if (centered && Math.abs(rh) > 155) moved = true;
        return moved;
    }
    boolean beginRelease(boolean byStick) {
        if (releasing) return false;
        releasing = true;
        rcRelease = byStick && moved;
        return true;
    }
    boolean releasing() { return releasing; }
    boolean rcRelease() { return rcRelease; }
}
