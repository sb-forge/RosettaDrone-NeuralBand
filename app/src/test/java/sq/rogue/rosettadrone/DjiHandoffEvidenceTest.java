package sq.rogue.rosettadrone;
import org.junit.Test;
import static org.junit.Assert.*;

public class DjiHandoffEvidenceTest {
    @Test public void onlyFreshCenteredToRightStickMovementAfterOnCounts() {
        DjiHandoffEvidence e = new DjiHandoffEvidence();
        assertFalse(e.sample(0,0,500,0));
        e.confirmOn();
        assertFalse(e.sample(0,0,500,0));
        assertFalse(e.sample(0,0,0,0));
        assertFalse(e.sample(0,0,30,500));
        assertTrue(e.sample(0,0,-500,0));
        assertTrue(e.beginRelease(true));
        assertTrue(e.rcRelease());
    }
    @Test public void cleanupCantLaterBeReportedAsPilotRelease() {
        DjiHandoffEvidence e = new DjiHandoffEvidence();
        e.confirmOn();
        e.sample(0,0,0,0);
        assertTrue(e.beginRelease(false));
        assertFalse(e.sample(0,0,500,0));
        assertFalse(e.beginRelease(true));
        assertFalse(e.rcRelease());
    }
    @Test public void pilotFlagAloneCannotClaimRelease() {
        DjiHandoffEvidence e = new DjiHandoffEvidence();
        assertTrue(e.beginRelease(true));
        assertFalse(e.rcRelease());
    }
}
