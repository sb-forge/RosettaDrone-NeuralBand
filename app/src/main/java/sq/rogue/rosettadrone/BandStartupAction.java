package sq.rogue.rosettadrone;

/** A button label describes exactly the operator-authorized startup action. */
enum BandStartupAction {
    ENABLE("Enable band gestures", false, false),
    UNLOCK_ENABLE("Unlock Safety & enable gestures", true, false),
    ENABLE_ARM("Arm gesture takeoff", false, true),
    UNLOCK_ENABLE_ARM("Unlock Safety & arm band takeoff", true, true);

    final String label;
    final boolean unlocksSafety, armsTakeoff;

    BandStartupAction(String label, boolean unlocksSafety, boolean armsTakeoff) {
        this.label=label;
        this.unlocksSafety=unlocksSafety;
        this.armsTakeoff=armsTakeoff;
    }

    static BandStartupAction forState(boolean locked, boolean unlockPrompt, boolean canCombine) {
        if (canCombine) return locked ? UNLOCK_ENABLE_ARM : ENABLE_ARM;
        return locked && unlockPrompt ? UNLOCK_ENABLE : ENABLE;
    }

    static boolean initialSafetyLocked(boolean liveBandScreen, boolean testMode) {
        return !liveBandScreen && !testMode;
    }
}
