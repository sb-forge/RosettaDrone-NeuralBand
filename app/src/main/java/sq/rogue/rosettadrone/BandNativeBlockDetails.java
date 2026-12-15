package sq.rogue.rosettadrone;

/** Separate reported DJI states without inferring why the aircraft set them. */
final class BandNativeBlockDetails {
    private BandNativeBlockDetails() {}

    static boolean isOwnTouchdownConfirmation(BandFlightAction.Kind action, boolean ownAcceptedLanding,
                                              boolean autoOrConfirmMode, boolean requestedByDji) {
        return action==BandFlightAction.Kind.CONFIRM_LAND && ownAcceptedLanding && autoOrConfirmMode && requestedByDji;
    }

    static String describe(boolean failsafeEnabled, boolean goingHome,
                           boolean goHomeMode, boolean batteryGoHome) {
        if (!(failsafeEnabled || goingHome || goHomeMode || batteryGoHome)) return null;
        StringBuilder text=new StringBuilder("DJI: ");
        if (failsafeEnabled) append(text,"failsafe flag set");
        if (goingHome) append(text,"return-to-home flag set");
        if (goHomeMode) append(text,"flight mode GO_HOME");
        if (batteryGoHome) append(text,"battery behavior GO_HOME");
        return text.toString();
    }

    private static void append(StringBuilder text,String reason) {
        if (text.length()>5) text.append(" · ");
        text.append(reason);
    }
}
