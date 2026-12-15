package sq.rogue.rosettadrone;
import org.junit.Test;
import static org.junit.Assert.*;

public class BandPositionPolicyTest {
    @Test public void acceptsPositionHoldWithoutExtraGpsGate() {
        assertNull(BandPositionPolicy.block("GPS_ATTI", false, false, false));
        assertNull(BandPositionPolicy.block("HOVER", false, false, false));
    }
    @Test public void visionWorksWithoutGps() {
        assertNull(BandPositionPolicy.block("ATTI", true, false, false));
        assertNull(BandPositionPolicy.block("JOYSTICK", true, true, false));
    }
    @Test public void noPositionOrUnknownModeIsBlocked() {
        assertNotNull(BandPositionPolicy.block("ATTI", false, false, false));
        assertNotNull(BandPositionPolicy.block("UNKNOWN", true, false, false));
        assertNotNull(BandPositionPolicy.block("GO_HOME", true, false, false));
    }
    @Test public void joystickNeedsOwnedModeAndPositioning() {
        assertNotNull(BandPositionPolicy.block("JOYSTICK", true, false, true));
        assertNotNull(BandPositionPolicy.block("JOYSTICK", false, true, false));
        assertNull(BandPositionPolicy.block("JOYSTICK", false, true, true));
    }
}
