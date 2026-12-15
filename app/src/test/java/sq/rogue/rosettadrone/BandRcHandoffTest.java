package sq.rogue.rosettadrone;

import org.junit.Test;
import static org.junit.Assert.*;

public class BandRcHandoffTest {
    @Test public void waitsForCenterAndConfirmedReleaseAndFreshTelemetry() {
        BandRcHandoff handoff=new BandRcHandoff();
        assertFalse(handoff.resumeIfReady(true,true,true));
        assertTrue(handoff.pause());
        assertFalse(handoff.pause());
        assertFalse(handoff.resumeIfReady(false,true,true));
        assertFalse(handoff.resumeIfReady(true,false,true));
        assertFalse(handoff.resumeIfReady(true,true,false));
        assertTrue(handoff.paused());
        assertTrue(handoff.resumeIfReady(true,true,true));
        assertFalse(handoff.paused());
        assertFalse(handoff.resumeIfReady(true,true,true));
    }
    @Test public void explicitDisableDoesNotQueueAutomaticResume() {
        BandRcHandoff handoff=new BandRcHandoff();
        handoff.pause(); handoff.clear();
        assertFalse(handoff.resumeIfReady(true,true,true));
    }
}
