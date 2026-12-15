package sq.rogue.rosettadrone;
import org.junit.Test;
import static org.junit.Assert.*;

public class TakeoffRelayWaitTest {
    @Test public void acceptsOnlyLiveFreshCurrentAcknowledgmentOnce() {
        TakeoffRelayWait wait=new TakeoffRelayWait();
        long t=1000;
        wait.start(t,t);
        assertFalse(wait.accept(t-1,t,t));
        assertFalse(wait.accept(t,t-1,t));
        assertFalse(wait.accept(t,t+1,t));
        assertFalse(wait.accept(t,t,t+175_000_000));
        assertTrue(wait.accept(t,t+1,t+2));
        assertFalse(wait.accept(t,t+1,t+3));
    }
    @Test public void timeoutAndCancelDoNotOpenWindow() {
        TakeoffRelayWait wait=new TakeoffRelayWait();
        wait.start(1,1);
        long late=3_000_000_001L;
        assertTrue(wait.expired(late));
        assertFalse(wait.accept(1,late,late));
        wait.start(late,late);
        wait.clear();
        assertFalse(wait.accept(late,late,late));
    }
}
