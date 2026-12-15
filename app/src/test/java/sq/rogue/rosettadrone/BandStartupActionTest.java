package sq.rogue.rosettadrone;

import org.junit.Test;
import static org.junit.Assert.*;

public class BandStartupActionTest {
    @Test public void liveBandScreenStartsWithLockOpenAndOneTakeoffAction() {
        boolean locked = BandStartupAction.initialSafetyLocked(true, false);
        assertFalse(locked);
        assertEquals(BandStartupAction.ENABLE_ARM,BandStartupAction.forState(locked,false,true));
    }

    @Test public void legacyAndTestScreensKeepTheirExistingLockDefaults() {
        assertTrue(BandStartupAction.initialSafetyLocked(false, false));
        assertFalse(BandStartupAction.initialSafetyLocked(false, true));
    }

    @Test public void groundStartupOffersOneExplicitActionRegardlessOfLock() {
        assertEquals(BandStartupAction.UNLOCK_ENABLE_ARM,BandStartupAction.forState(true,false,true));
        assertEquals(BandStartupAction.ENABLE_ARM,BandStartupAction.forState(false,false,true));
    }

    @Test public void withoutGroundStateOrTakeoffGestureKeepOrdinaryEnableFlow() {
        assertEquals(BandStartupAction.ENABLE,BandStartupAction.forState(true,false,false));
        assertEquals(BandStartupAction.UNLOCK_ENABLE,BandStartupAction.forState(true,true,false));
        assertEquals(BandStartupAction.ENABLE,BandStartupAction.forState(false,false,false));
    }
}
