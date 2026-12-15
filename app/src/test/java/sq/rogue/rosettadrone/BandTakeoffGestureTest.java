package sq.rogue.rosettadrone;

import org.junit.Test;
import static org.junit.Assert.*;
import static sq.rogue.rosettadrone.BandTakeoffGesture.*;

public class BandTakeoffGestureTest {
    @Test public void choicesUseSupportedCanonicalFramesOnly() {
        assertEquals(INDEX_DOUBLE, from(null));
        assertEquals(SWIPE_LEFT, from("SWIPE_LEFT"));
        assertEquals(OFF, from("invalid"));
        assertEquals(INDEX_DOUBLE, received("index_double",null));
        assertEquals(SWIPE_LEFT, received(null,"swipe_left"));
        assertEquals(SWIPE_DOWN, received(null,"swipe_down"));
        assertEquals(OFF, received("index_double","swipe_left"));
    }
    @Test public void all24BuiltInsMatchInBothPickersButContinuousFramesDoNot() {
        assertEquals(25,values().length);
        assertEquals(26,BandLandingGesture.values().length);
        for (BandTakeoffGesture g:values()) {
            if (g==OFF) continue;
            String id=g.eventId();
            boolean swipe=id.startsWith("swipe_");
            String discrete=swipe ? null : id, direction=swipe ? id : null;
            assertEquals(g,received(discrete,direction));
            assertEquals(OFF,received(direction,discrete));
            assertTrue(BandLandingGesture.valueOf(g.name()).matches(discrete,direction,"up",g));
            assertFalse(BandLandingGesture.OFF.matches(discrete,direction,"up",g));
        }
        assertEquals(OFF,received("middle_up_down",null));
        assertEquals(OFF,received("dial",null));
        assertTrue(BandLandingGesture.from(null).matches(null,"swipe_down","down",SWIPE_DOWN));
        assertFalse(BandLandingGesture.from(null).matches(null,"swipe_down","up",SWIPE_DOWN));
    }
    @Test public void needsArmingAndOneFreshMatchingGesture() {
        Arm arm=new Arm();
        assertFalse(arm.consume(INDEX_DOUBLE,101,101));
        assertFalse(arm.arm(OFF,100));
        assertTrue(arm.arm(SWIPE_LEFT,100));
        assertFalse(arm.consume(INDEX_DOUBLE,101,101));
        assertFalse(arm.consume(SWIPE_LEFT,100,101));
        assertFalse(arm.consume(SWIPE_LEFT,102,101));
        assertTrue(arm.consume(SWIPE_LEFT,101,101));
        assertFalse(arm.consume(SWIPE_LEFT,102,102));
    }
    @Test public void expiryAndCancellationPreventFiring() {
        Arm arm=new Arm();
        assertTrue(arm.arm(INDEX_DOUBLE,100));
        assertTrue(arm.expired(100+Arm.WINDOW_NS));
        assertFalse(arm.consume(INDEX_DOUBLE,101,100+Arm.WINDOW_NS));
        arm.clear();
        assertFalse(arm.consume(INDEX_DOUBLE,102,102));
    }
}
