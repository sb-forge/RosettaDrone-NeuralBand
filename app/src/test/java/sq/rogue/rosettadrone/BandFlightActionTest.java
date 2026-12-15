package sq.rogue.rosettadrone;

import org.junit.Test;
import static org.junit.Assert.*;
import static sq.rogue.rosettadrone.BandFlightAction.Kind.*;
import static sq.rogue.rosettadrone.BandFlightAction.Result.*;
import static sq.rogue.rosettadrone.BandLandingGesture.*;

public class BandFlightActionTest {
    private static final long MS=1_000_000L;
    private static boolean matches(BandLandingGesture binding,String discrete,String swipe,String palm) {
        return binding.matches(discrete,swipe,palm,BandTakeoffGesture.received(discrete,swipe));
    }
    @Test public void defaultLandingStillRequiresDownwardPalm() {
        assertEquals(SWIPE_DOWN_PALM_DOWN,BandLandingGesture.from(null));
        assertTrue(matches(SWIPE_DOWN_PALM_DOWN,null,"swipe_down","down"));
        assertFalse(matches(SWIPE_DOWN_PALM_DOWN,null,"swipe_down",null));
        assertFalse(matches(SWIPE_DOWN_PALM_DOWN,null,"swipe_down","up"));
        assertFalse(matches(SWIPE_DOWN_PALM_DOWN,null,"swipe_left","down"));
        assertFalse(matches(SWIPE_DOWN_PALM_DOWN,"index_double",null,null));
    }
    @Test public void indexDoubleCanBeAssignedButNotForGroundLanding() {
        assertEquals(INDEX_DOUBLE,BandLandingGesture.from("INDEX_DOUBLE"));
        assertEquals(OFF,BandLandingGesture.from("unknown"));
        assertTrue(matches(INDEX_DOUBLE,"index_double",null,null));
        assertFalse(matches(INDEX_DOUBLE,"index_double","swipe_left",null));
        assertFalse(matches(OFF,"index_double",null,null));
        assertFalse(matches(SWIPE_LEFT,"middle_drag_down",null,"down"));
        assertTrue(matches(SWIPE_LEFT,null,"swipe_left","down"));
        assertFalse(INDEX_DOUBLE.reservesFrame(false,false));
        assertTrue(INDEX_DOUBLE.reservesFrame(true,false));
        assertTrue(INDEX_DOUBLE.reservesFrame(false,true));
        assertFalse(OFF.reservesFrame(true,true));
    }
    @Test public void needsDeliberateAndBoundedRepetition() {
        BandFlightAction gate=new BandFlightAction();
        assertEquals(PROMPT,gate.accept(LAND,INDEX_DOUBLE,100*MS));
        assertEquals(WAIT,gate.accept(LAND,INDEX_DOUBLE,449*MS));
        assertEquals(CONFIRMED,gate.accept(LAND,INDEX_DOUBLE,450*MS));
        assertEquals(PROMPT,gate.accept(LAND,INDEX_DOUBLE,1000*MS));
        assertEquals(PROMPT,gate.accept(LAND,INDEX_DOUBLE,5000*MS));
        gate.clear();
        assertEquals(PROMPT,gate.accept(LAND,INDEX_DOUBLE,5500*MS));
    }
    @Test public void changingGestureCannotFinishExistingPair() {
        BandFlightAction gate=new BandFlightAction();
        assertEquals(PROMPT,gate.accept(LAND,SWIPE_DOWN_PALM_DOWN,100*MS));
        assertEquals(PROMPT,gate.accept(LAND,INDEX_DOUBLE,500*MS));
        assertEquals(CONFIRMED,gate.accept(LAND,INDEX_DOUBLE,1000*MS));
    }
    @Test public void priorLandRequestCannotConfirmTouchdown() {
        BandFlightAction gate=new BandFlightAction();
        assertEquals(LAND,BandFlightAction.resolve(LAND,false));
        assertEquals(CONFIRM_LAND,BandFlightAction.resolve(LAND,true));
        assertEquals(PROMPT,gate.accept(LAND,INDEX_DOUBLE,100*MS));
        assertEquals(PROMPT,gate.accept(CONFIRM_LAND,INDEX_DOUBLE,500*MS));
        assertEquals(CONFIRMED,gate.accept(CONFIRM_LAND,INDEX_DOUBLE,1000*MS));
    }
}
