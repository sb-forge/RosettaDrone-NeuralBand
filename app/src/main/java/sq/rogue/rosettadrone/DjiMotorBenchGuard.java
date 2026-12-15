package sq.rogue.rosettadrone;

/** Fail closed on missing flight state or unknown Virtual Stick mode. */
final class DjiMotorBenchGuard {
    private DjiMotorBenchGuard() {}

    static boolean matchesGesture(long lease,long deadline,long session,long sent,long now,String gesture) {
        return lease>0 && session==lease && now<deadline && sent>=lease && sent<=now
                && now-sent<175_000_000L && "index_double".equals(gesture);
    }

    static boolean canStart(boolean foreground, boolean connected, boolean remote, boolean stateAvailable,
                            boolean flying, boolean motorsOn, Boolean virtualStick) {
        return foreground && connected && remote && stateAvailable && !flying && !motorsOn
                && Boolean.FALSE.equals(virtualStick);
    }
}
