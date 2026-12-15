package sq.rogue.rosettadrone.gestures;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static sq.rogue.rosettadrone.gestures.GesturePreviewModel.ACTION;
import static sq.rogue.rosettadrone.gestures.GesturePreviewModel.Move.*;

public class GesturePreviewModelTest {
    private static final double EPS = 1e-8;

    @Test public void mapsFourDiscreteAirGestures() {
        assertEquals(LEFT, GesturePreviewModel.fromBroadcast(ACTION, "swipe_left", null, null));
        assertEquals(RIGHT, GesturePreviewModel.fromBroadcast(ACTION, "swipe_right", null, 0));
        assertEquals(FORWARD, GesturePreviewModel.fromBroadcast(ACTION, "swipe_up", null, null));
        assertEquals(BACK, GesturePreviewModel.fromBroadcast(ACTION, "swipe_down", null, null));
    }

    @Test public void ignoresOtherEventsAndMalformedPayloads() {
        for (Object gesture : new Object[] { null, 2, "", "test", "index_tap", "dial", "index_drag_away", "swipe_forward" }) {
            assertNull(GesturePreviewModel.fromBroadcast(ACTION, gesture, null, null));
        }
        assertNull(GesturePreviewModel.fromBroadcast("wrong.action", "swipe_up", null, 0));
        assertNull(GesturePreviewModel.fromBroadcast(ACTION, "swipe_up", null, 3));
        assertNull(GesturePreviewModel.fromBroadcast(ACTION, "swipe_up", null, -1));
        assertNull(GesturePreviewModel.fromBroadcast(ACTION, "swipe_up", null, "0"));
    }

    @Test public void turnsTenDegreesWithoutMovingAndWrapsHeading() {
        GesturePreviewModel model = new GesturePreviewModel();
        model.apply(LEFT);
        assertEquals(350, model.heading());
        assertEquals(0, model.eastCm(), EPS);
        assertEquals(0, model.northCm(), EPS);
        model.apply(RIGHT);
        assertEquals(0, model.heading());
        model.apply(RIGHT);
        assertEquals(10, model.heading());
    }

    @Test public void movesTwentyCentimetersAlongCurrentHeadingAndBack() {
        GesturePreviewModel model = new GesturePreviewModel();
        model.apply(FORWARD);
        assertEquals(20, model.northCm(), EPS);
        for (int i = 0; i < 9; i++) model.apply(RIGHT);
        model.apply(FORWARD);
        assertEquals(20, model.eastCm(), EPS);
        assertEquals(20, model.northCm(), EPS);
        assertEquals(90, model.heading());
        model.apply(BACK);
        assertEquals(0, model.eastCm(), EPS);
        assertEquals(20, model.northCm(), EPS);
    }

    @Test public void distinguishesPalmDownFromYawAndRejectsBadMetadata() {
        assertEquals(START, GesturePreviewModel.fromBroadcast(ACTION, "index_double", null, null));
        assertEquals(CLIMB, GesturePreviewModel.fromBroadcast(ACTION, "swipe_right", "down", null));
        assertEquals(DESCEND, GesturePreviewModel.fromBroadcast(ACTION, "swipe_left", "down", null));
        assertEquals(RIGHT, GesturePreviewModel.fromBroadcast(ACTION, "swipe_right", "sideways", null));
        assertEquals(LEFT, GesturePreviewModel.fromBroadcast(ACTION, "swipe_left", "up", null));
        assertEquals(FORWARD, GesturePreviewModel.fromBroadcast(ACTION, "swipe_up", "down", null));
        assertNull(GesturePreviewModel.fromBroadcast(ACTION, "swipe_right", 1, null));
        assertNull(GesturePreviewModel.fromBroadcast(ACTION, "swipe_right", "palm_down", null));
        assertNull(GesturePreviewModel.fromBroadcast(ACTION, "index_double", null, 2));
    }

    @Test public void altitudeRequiresStartAndStopsAtGround() {
        GesturePreviewModel model = new GesturePreviewModel();
        model.apply(CLIMB);
        assertEquals(0, model.heightCm());
        assertFalse(model.started());
        model.apply(START);
        assertTrue(model.started());
        assertEquals(0, model.heightCm());
        model.apply(CLIMB);
        model.apply(START);
        assertEquals(20, model.heightCm());
        model.apply(CLIMB);
        assertEquals(40, model.heightCm());
        model.apply(DESCEND);
        assertEquals(20, model.heightCm());
        model.apply(DESCEND);
        model.apply(DESCEND);
        assertEquals(0, model.heightCm());
        assertEquals(0, model.heading());
        assertEquals(0, model.eastCm(), EPS);
        assertEquals(0, model.northCm(), EPS);
    }

    @Test public void acceptsOnlyTheTwoSliderAxesAndIntegerSteps() {
        assertEquals(GesturePreviewModel.Axis.FORWARD, GesturePreviewModel.sliderAxis(ACTION, "index_left_right", 2));
        assertEquals(GesturePreviewModel.Axis.VERTICAL, GesturePreviewModel.sliderAxis(ACTION, "middle_left_right", -1));
        assertNull(GesturePreviewModel.sliderAxis(ACTION, "index_left_right", "2"));
        assertNull(GesturePreviewModel.sliderAxis(ACTION, "index_left_right", 0));
        assertNull(GesturePreviewModel.sliderAxis(ACTION, "middle_up_down", 2));
        assertNull(GesturePreviewModel.sliderAxis("other.action", "index_left_right", 2));
    }

    @Test public void speedAndTimeBothAffectDistanceAndEventsExpire() {
        GesturePreviewModel m = new GesturePreviewModel();
        GesturePreviewModel.Axis axis = GesturePreviewModel.Axis.FORWARD;
        assertFalse(m.applySlider(axis, 2, 1000));
        m.apply(START);
        assertTrue(m.applySlider(axis, 1, 1000));
        m.advance(1250);
        assertEquals(5, m.northCm(), EPS);
        m.applySlider(axis, 2, 1250);
        assertEquals(40, m.forwardSpeed());
        m.advance(1500);
        assertEquals(15, m.northCm(), EPS);
        m.advance(4000);
        assertEquals(19, m.northCm(), EPS);
        assertEquals(0, m.forwardSpeed());
    }

    @Test public void verticalSliderClampsAndAxesExpireIndependently() {
        GesturePreviewModel m = new GesturePreviewModel();
        m.apply(START);
        m.applySlider(GesturePreviewModel.Axis.VERTICAL, 2, 1000);
        m.apply(RIGHT);
        m.applySlider(GesturePreviewModel.Axis.FORWARD, -1, 1200);
        m.advance(1400);
        assertEquals(14, m.heightCm());
        assertEquals(0, m.verticalSpeed());
        assertEquals(-20, m.forwardSpeed());
        assertTrue(m.eastCm() < 0);
        m.applySlider(GesturePreviewModel.Axis.VERTICAL, Integer.MIN_VALUE, 1400);
        assertEquals(-80, m.verticalSpeed());
        m.advance(1700);
        assertEquals(0, m.heightCm());
        assertFalse(m.slidersMoving());
    }

    @Test public void explicitStopPreventsAnyDeferredDistance() {
        GesturePreviewModel m = new GesturePreviewModel();
        m.apply(START);
        m.applySlider(GesturePreviewModel.Axis.FORWARD, 4, 1000);
        m.advance(1100);
        m.stopSliders();
        m.advance(8000);
        assertEquals(8, m.northCm(), EPS);
        assertFalse(m.slidersMoving());
    }

    @Test public void aNewPreviewStartsAtZero() {
        GesturePreviewModel model = new GesturePreviewModel();
        model.apply(FORWARD);
        model.apply(RIGHT);
        model = new GesturePreviewModel();
        assertEquals(0, model.heading());
        assertEquals(0, model.eastCm(), EPS);
        assertEquals(0, model.northCm(), EPS);
    }
}
