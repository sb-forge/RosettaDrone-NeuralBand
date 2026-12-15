package sq.rogue.rosettadrone.gestures;
import org.junit.Test;
import static org.junit.Assert.*;
import static sq.rogue.rosettadrone.gestures.PreviewBindings.Action.*;

public class PreviewBindingsTest {
    private PreviewBindings.Event e(String id, String palm, Integer step) {
        return PreviewBindings.parse(GesturePreviewModel.ACTION,id,palm,step,null);
    }
    @Test public void defaultsMatchFormerBindingsAndPalmWins() {
        PreviewBindings c=new PreviewBindings();
        assertEquals(LEFT,c.resolve(e("swipe_left",null,null)));
        assertEquals(DESCEND,c.resolve(e("swipe_left","down",null)));
        assertEquals(WRIST,c.resolve(e("index_hold",null,null)));
        assertEquals(SLIDE_FORWARD,c.resolve(e("index_left_right",null,1)));
        assertNull(c.resolve(e("index_left_right",null,null)));
    }
    @Test public void learnsNewInputsAndCanReassignOrRemove() {
        PreviewBindings c=new PreviewBindings();
        PreviewBindings.Event tap=e("pinky_tap","up",null);
        assertTrue(c.bind(tap,STRAFE_RIGHT,false));
        assertEquals(STRAFE_RIGHT,c.resolve(e("pinky_tap","down",null)));
        assertTrue(c.bind(tap,CLIMB,true));
        assertEquals(CLIMB,c.resolve(tap));
        assertTrue(c.bind(tap,START,true));
        assertEquals(START,c.resolve(tap));
        c.rules.remove(tap.key(true));
        assertEquals(STRAFE_RIGHT,c.resolve(tap));
        assertFalse(c.bind(tap,SLIDE_SIDEWAYS,false));
        assertFalse(c.bind(e("dial",null,2),FORWARD,false));
    }
    @Test public void namedGesturesStayDistinctAndRejectBadExtras() {
        PreviewBindings.Event drawn=PreviewBindings.parse(GesturePreviewModel.ACTION,"drawing",null,null,"M: → / ♥");
        PreviewBindings.Event sequence=PreviewBindings.parse(GesturePreviewModel.ACTION,"sequence",null,null,"M: → / ♥");
        assertNotEquals(drawn.base,sequence.base);
        assertEquals("drawing: M: → / ♥",PreviewBindings.label(drawn.base));
        assertNull(e("drawing",null,null));
        assertNull(e("swipe_left","invalid",null));
        assertNull(PreviewBindings.parse(GesturePreviewModel.ACTION,"dial",null,"5",null));
    }
    @Test public void customAmountsDriveRealSimulatorGeometryNotJustLabels() {
        PreviewBindings c=new PreviewBindings();
        assertTrue(c.setValue(RIGHT,90)); assertTrue(c.setValue(STRAFE_RIGHT,42));
        assertFalse(c.setValue(RIGHT,181)); assertFalse(c.setValue(START,2));
        GesturePreviewModel m=new GesturePreviewModel();
        m.apply(RIGHT,c.value(RIGHT));m.apply(STRAFE_RIGHT,c.value(STRAFE_RIGHT));
        assertEquals(90,m.heading()); assertEquals(-42,m.northCm(),1e-8);assertEquals(0,m.eastCm(),1e-8);
        m.apply(START,0); m.apply(CLIMB,55);m.apply(DESCEND,70);
        assertEquals(0,m.heightCm());
        m.applySlider(GesturePreviewModel.Axis.LATERAL,2,35,1000);m.advance(1250);
        assertEquals(-59.5,m.northCm(),1e-8);assertEquals(70,m.rightSpeed());
        c.restore(); assertEquals(10,c.value(RIGHT));
    }
}
