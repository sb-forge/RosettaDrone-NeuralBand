package sq.rogue.rosettadrone.gestures;
import org.junit.Test;
import static org.junit.Assert.*;
import static sq.rogue.rosettadrone.gestures.GesturePreviewModel.Axis.*;

public class HeldSliderTest {
    private GesturePreviewModel started() {
        GesturePreviewModel m=new GesturePreviewModel();
        m.apply(GesturePreviewModel.Move.START);
        return m;
    }
    @Test public void stablePositionKeepsVelocityWithoutNewDetents() {
        GesturePreviewModel m=started();
        for (long t=1000;t<=2500;t+=50) m.setHeldSlider(FORWARD,2,20,t);
        assertEquals(40,m.forwardSpeed()); assertEquals(60,m.northCm(),1e-8);
        m.setHeldSlider(FORWARD,1,20,2550); assertEquals(20,m.forwardSpeed());
        m.setHeldSlider(FORWARD,0,20,2600); assertEquals(0,m.forwardSpeed());
        m.advance(4000); assertEquals(63,m.northCm(),1e-8);
    }
    @Test public void releaseStopsAtOnceAndOppositeDetentsReverse() {
        GesturePreviewModel m=started();
        m.setHeldSlider(VERTICAL,3,20,1000);
        m.setHeldSlider(VERTICAL,-1,20,1200); assertEquals(-20,m.verticalSpeed());
        m.setHeldSlider(null,0,0,1300);
        m.advance(5000); assertEquals(10,m.heightCm()); assertEquals(0,m.verticalSpeed());
    }
    @Test public void missingFramesAndWindowStopDontLatchVelocity() {
        GesturePreviewModel m=started();
        m.setHeldSlider(LATERAL,10,20,1000); assertEquals(80,m.rightSpeed());
        m.advance(5000); assertEquals(18,m.eastCm(),1e-8); assertFalse(m.slidersMoving());
        m.setHeldSlider(LATERAL,-1,20,5000); m.stopSliders(); m.advance(6000);
        assertEquals(18,m.eastCm(),1e-8);
    }
}
