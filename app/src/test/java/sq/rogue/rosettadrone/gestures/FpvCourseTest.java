package sq.rogue.rosettadrone.gestures;

import org.junit.Test;
import static org.junit.Assert.*;
import static sq.rogue.rosettadrone.gestures.FpvCourse.*;

public class FpvCourseTest {
    private static Pt p(double x,double y,double z) { return new Pt(x,y,z); }
    @Test public void gatesRequireCorrectDirectionAltitudeAndOrder() {
        Gate a=GATES[0], rotated=GATES[2];
        assertEquals(.5,a.crossing(p(0,1.8,4),p(0,1.8,6)),1e-8);
        assertTrue(Double.isInfinite(a.crossing(p(0,1.8,6),p(0,1.8,4))));
        assertTrue(Double.isInfinite(a.crossing(p(0,0,4),p(0,0,6))));
        assertTrue(Double.isInfinite(a.crossing(p(1.91,1.8,4),p(1.91,1.8,6))));
        assertEquals(.5,rotated.crossing(p(5,3,17),p(7,3,17)),1e-8);
        Run r=new Run();r.rebase(p(0,2.4,11));
        assertFalse(r.update(p(0,2.4,13),true,100));assertEquals(0,r.next);
    }
    @Test public void aFullTimedLapIsReachableWithoutHittingScenery() {
        Run r=new Run();r.reset();
        assertFalse(r.update(p(0,1.8,0),true,100));
        Pt[] lap={p(0,1.8,6),p(0,2.4,13),p(0,3,17),p(7,3,17),p(17,3.8,17),
                p(21,3.8,17),p(21,3,24),p(21,2,33)};
        long now=200;
        for(Pt a:lap) assertFalse("collision at "+a.x+","+a.y+","+a.z,r.update(a,true,now+=100));
        assertEquals(GATES.length,r.next);assertEquals(0,r.bumps);
        assertEquals(now-100,r.elapsed(now+500));
        r.reset();assertEquals(0,r.next);assertEquals(0,r.elapsed(now));
    }
    @Test public void collisionUsesSweptPathAndRestoresLastCheckpoint() {
        Solid s=new Solid(2,0,-1,3,2,1);
        assertTrue(s.hit(p(0,1,0),p(4,1,0))<.5);
        assertTrue(Double.isInfinite(s.hit(p(0,4,0),p(4,4,0))));
        Run r=new Run(); r.rebase(p(0,1.8,4));
        assertFalse(r.update(p(0,1.8,6),true,100));
        assertTrue(r.update(p(10,1.8,6),true,200));
        assertEquals(1,r.bumps);assertEquals(1,r.next);
        assertEquals(5.65,r.anchor.z,1e-8);
        GesturePreviewModel model=new GesturePreviewModel();
        model.apply(GesturePreviewModel.Move.START);
        model.applySlider(GesturePreviewModel.Axis.FORWARD,2,250);
        model.returnToCheckpoint(r.anchor,r.anchorHeading);
        assertEquals(5.65,model.northCm()*SCALE,1e-8);
        assertTrue(model.started());assertFalse(model.slidersMoving());
    }
    @Test public void changingViewDoesNotAwardGatesOrRequireAnAircraft() {
        Run r=new Run();r.rebase(p(0,1.8,6));
        assertFalse(r.update(p(0,1.8,6),true,100));assertEquals(0,r.next);
        r.rebase(p(0,1.8,4));
        assertFalse(r.update(p(0,1.8,6),false,200));assertEquals(0,r.next);
    }
}
