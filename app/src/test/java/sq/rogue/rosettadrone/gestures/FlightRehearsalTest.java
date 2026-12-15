package sq.rogue.rosettadrone.gestures;

import org.junit.Test;
import static org.junit.Assert.*;
import static sq.rogue.rosettadrone.gestures.PreviewBindings.Action.*;

public class FlightRehearsalTest {
    private static PreviewBindings.Event event(String gesture, String palm) {
        return PreviewBindings.parse(GesturePreviewModel.ACTION, gesture, palm, null, null);
    }

    @Test public void landingDefaultRequiresExactPalmAndNeverChangesOrdinarySimulator() {
        PreviewBindings ordinary = new PreviewBindings();
        PreviewBindings rehearsal = new PreviewBindings(true);
        assertEquals(BACK, rehearsal.resolve(event("swipe_down", null)));
        assertEquals(BACK, rehearsal.resolve(event("swipe_down", "up")));
        assertEquals(BACK, rehearsal.resolve(event("swipe_down", "sideways")));
        assertEquals(LAND, rehearsal.resolve(event("swipe_down", "down")));
        assertEquals(20, rehearsal.value(BACK));
        assertEquals(BACK, ordinary.resolve(event("swipe_down", "down")));
        assertFalse(ordinary.permits(LAND));
        assertFalse(rehearsal.permits(WRIST));
        assertFalse(rehearsal.permits(SLIDE_FORWARD));
        assertTrue(rehearsal.permits(SLIDE_VERTICAL));
        assertEquals(SLIDE_VERTICAL,rehearsal.resolve(PreviewBindings.parse(
                GesturePreviewModel.ACTION,"middle_left_right",null,1,null)));
    }

    @Test public void bindingsAndDistanceAreEditableAndIndependent() {
        PreviewBindings ordinary = new PreviewBindings();
        PreviewBindings rehearsal = new PreviewBindings(true);
        assertTrue(rehearsal.bind(event("swipe_down", "down"), DESCEND, true));
        assertTrue(rehearsal.bind(event("middle_double", null), LAND, false));
        assertTrue(rehearsal.setValue(BACK, 35));
        assertEquals(DESCEND, rehearsal.resolve(event("swipe_down", "down")));
        assertEquals(LAND, rehearsal.resolve(event("middle_double", null)));
        assertEquals(35, rehearsal.value(BACK));
        assertEquals(20, ordinary.value(BACK));
        assertNull(ordinary.resolve(event("middle_double", null)));
        rehearsal.restore();
        assertEquals(LAND, rehearsal.resolve(event("swipe_down", "down")));
    }

    @Test public void simulatedLandingClearsHeightAndVelocityWithoutMovingHorizontally() {
        GesturePreviewModel model = new GesturePreviewModel();
        model.apply(START, 0);
        model.apply(BACK, 20);
        model.apply(CLIMB, 40);
        model.setHeldSlider(GesturePreviewModel.Axis.FORWARD, 2, 20, 1000);
        model.apply(LAND, 0);
        model.advance(2000);
        assertFalse(model.started());
        assertEquals(0, model.heightCm());
        assertEquals(-20, model.northCm(), 0.0001);
        assertFalse(model.slidersMoving());
    }
}
