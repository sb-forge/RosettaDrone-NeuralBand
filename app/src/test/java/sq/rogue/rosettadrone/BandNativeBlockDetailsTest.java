package sq.rogue.rosettadrone;

import org.junit.Test;
import static org.junit.Assert.*;

public class BandNativeBlockDetailsTest {
    @Test public void blockDecisionMatchesPreviousRuleForAllFlagCombinations() {
        for (int mask=0;mask<16;mask++) {
            boolean failsafe=(mask&1)!=0, goingHome=(mask&2)!=0;
            boolean goHomeMode=(mask&4)!=0, batteryGoHome=(mask&8)!=0;
            assertEquals(failsafe || goingHome || goHomeMode || batteryGoHome,
                    BandNativeBlockDetails.describe(failsafe,goingHome,goHomeMode,batteryGoHome)!=null);
        }
    }

    @Test public void identifiesEachFlagWithoutConflatingItWithOthers() {
        assertEquals("DJI: failsafe flag set",BandNativeBlockDetails.describe(true,false,false,false));
        assertEquals("DJI: return-to-home flag set",BandNativeBlockDetails.describe(false,true,false,false));
        assertEquals("DJI: flight mode GO_HOME",BandNativeBlockDetails.describe(false,false,true,false));
        assertEquals("DJI: battery behavior GO_HOME",BandNativeBlockDetails.describe(false,false,false,true));
        assertEquals("DJI: failsafe flag set · return-to-home flag set · flight mode GO_HOME · battery behavior GO_HOME",
                BandNativeBlockDetails.describe(true,true,true,true));
    }
    @Test public void onlyOwnedDjiRequestedConfirmationInLandingModeQualifies() {
        for (BandFlightAction.Kind action : BandFlightAction.Kind.values()) {
            for (int mask=0;mask<8;mask++) {
                assertEquals(action==BandFlightAction.Kind.CONFIRM_LAND && mask==7,
                        BandNativeBlockDetails.isOwnTouchdownConfirmation(action,(mask&1)!=0,(mask&2)!=0,(mask&4)!=0));
            }
        }
    }
}
