package sq.rogue.rosettadrone;

/** Acknowledgment only proves that the matching relay session is listening. */
public final class TakeoffRelayWait {
    private static final long TIMEOUT_NS=3_000_000_000L, FRESH_NS=175_000_000L;
    private long session, started;
    public void start(long id,long now) {session=id;started=now;}
    public boolean waiting() {return session>0;}
    public boolean expired(long now) {return waiting() && now-started>=TIMEOUT_NS;}
    public boolean accept(long id,long sent,long now) {
        if (!waiting() || id!=session || expired(now) || sent<started || sent>now || now-sent>=FRESH_NS) return false;
        clear();return true;
    }
    public void clear() {session=started=0;}
}
