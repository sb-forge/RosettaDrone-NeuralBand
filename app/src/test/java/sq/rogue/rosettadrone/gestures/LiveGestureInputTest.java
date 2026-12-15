package sq.rogue.rosettadrone.gestures;
import org.junit.Test;
import static org.junit.Assert.*;

public class LiveGestureInputTest {
    private static final long M=1_000_000L, ID=M;
    private LiveGestureInput f=new LiveGestureInput();
    private void send(long ms,String swipe,String slider,String palm,int count) { f.accept(ID,ms*M,ms*M,swipe,slider,palm,count,true); }
    @Test public void twoSeparateSwipesWithoutRearming() {
        f.start(ID,null); send(20,"swipe_up",null,"up",0);
        assertEquals(.25f,f.pending(20*M).forward,0f);
        f.begin(30*M);
        assertNull(f.pending(831*M));
        send(840,"swipe_left",null,"up",0);
        assertEquals(-12.5f,f.pending(841*M).yaw,0f);
    }
    @Test public void excludesReservedAndWristActions() {
        f.start(ID,null);
        send(10,"swipe_down",null,"down",0);
        send(20,"index_double",null,"down",0);
        send(30,null,"index_up_down","up",2);
        send(40,"index_hold",null,"up",0);
        assertNull(f.pending(40*M));
    }
    @Test public void sliderStopsOnStaleDataAndRequiresNewPinch() {
        f.start(ID,null);
        send(20,null,"index_left_right","up",100);
        assertEquals(15f,f.pending(20*M).forward,0f);
        assertNull(f.pending(196*M));
        send(200,null,"index_left_right","up",2);
        assertNull(f.pending(200*M));
        send(210,null,null,null,0);
        send(220,null,"index_left_right","up",-1);
        assertEquals(-.20f,f.pending(221*M).forward,0f);
        send(225,null,null,null,0);
        assertNull(f.pending(225*M));
    }
    @Test public void rejectsOldSessionAndReplay() {
        f.start(ID,null);
        f.accept(ID-1,10*M,10*M,"swipe_up",null,"up",0,true);
        f.accept(ID,11*M,200*M,"swipe_up",null,"up",0,true);
        assertNull(f.pending(200*M));
        send(201,"swipe_up",null,"up",0); f.discard();
        send(201,"swipe_up",null,"up",0);
        assertNull(f.pending(202*M));
    }
    @Test public void palmDownVerticalIsBoundedAndIndependent() {
        f.start(ID,null); send(20,"swipe_right",null,"down",0);
        LiveGestureInput.Output o=f.pending(20*M);
        assertEquals(.25f,o.vertical,0f);
        assertEquals(0f,o.forward,0f); assertEquals(0f,o.lateral,0f); assertEquals(0f,o.yaw,0f);
        f.begin(30*M);
        assertNull(f.pending(830*M));
        send(840,"swipe_left",null,"down",0);
        assertEquals(-.25f,f.pending(840*M).vertical,0f);
    }
    @Test public void cameraOnlyAcceptsFreshSeparateEventsWhenAvailable() {
        f.start(ID,null);
        assertEquals(0f,f.cameraPitch(ID,2*M,200*M,"middle_drag_up",true),0f);
        assertEquals(0f,f.cameraPitch(ID-1,200*M,200*M,"middle_drag_up",true),0f);
        assertEquals(8f,f.cameraPitch(ID,201*M,201*M,"middle_drag_up",true),0f);
        assertEquals(0f,f.cameraPitch(ID,201*M,201*M,"middle_drag_up",true),0f);
        assertEquals(0f,f.cameraPitch(ID,202*M,202*M,"index_double",true),0f);
        assertEquals(0f,f.cameraPitch(ID,203*M,203*M,"middle_drag_down",false),0f);
        assertEquals(-8f,f.cameraPitch(ID,204*M,204*M,"middle_drag_down",true),0f);
        assertNull(f.pending(205*M));
    }
    @Test public void configuredSwipesUseWholeNominalDuration() {
        PreviewBindings p=new PreviewBindings();
        p.setValue(PreviewBindings.Action.FORWARD,40);
        p.setValue(PreviewBindings.Action.LEFT,30);
        f=new LiveGestureInput(p); f.resetLease(ID); send(20,"swipe_up",null,"up",0); f.begin(30*M);
        assertEquals(.25f,f.pending(1629*M).forward,0f);
        assertNull(f.pending(1630*M));
        send(1640,"swipe_left",null,"up",0); f.begin(1650*M);
        assertEquals(-12.5f,f.pending(4049*M).yaw,0f);
        assertNull(f.pending(4050*M));
    }
    @Test public void heldSliderKeepsSpeedAndAdjustsUntilRelease() {
        f.start(ID,null); send(20,null,"index_left_right","up",2);
        for (long ms=70;ms<=5070;ms+=50) {
            send(ms,null,"index_left_right","up",2);
            assertEquals(.4f,f.pending(ms*M).forward,0f);
        }
        send(5120,null,"index_left_right","up",3);
        assertEquals(.6f,f.pending(5120*M).forward,1e-6f);
        send(5170,null,"index_left_right","up",0);
        assertEquals(0f,f.pending(5170*M).forward,0f);
        send(5220,null,"index_left_right","up",-2);
        assertEquals(-.4f,f.pending(5220*M).forward,0f);
        send(5270,null,null,null,0);
        assertNull(f.pending(5270*M));
    }
    @Test public void verticalSliderHoldsAndReleasesWithoutLateralMotion() {
        f.start(ID,null); send(20,null,"middle_left_right","up",2);
        for (long ms=70;ms<=5070;ms+=50) {
            send(ms,null,"middle_left_right","up",2);
            LiveGestureInput.Output o=f.pending(ms*M);
            assertEquals(.4f,o.vertical,0f);
            assertEquals(0f,o.forward,0f); assertEquals(0f,o.lateral,0f); assertEquals(0f,o.yaw,0f);
        }
        send(5120,null,"middle_left_right","up",0);
        assertEquals(0f,f.pending(5120*M).vertical,0f);
        send(5170,null,"middle_left_right","up",-2);
        assertEquals(-.4f,f.pending(5170*M).vertical,0f);
        send(5220,null,"middle_left_right","up",Integer.MIN_VALUE);
        assertEquals(-4f,f.pending(5220*M).vertical,0f);
        assertNull(f.pending(5395*M));
    }
    @Test public void renewedSessionIgnoresOldStickInputEvenIfItsFrameIsFresh() {
        f.start(ID,null); send(20,null,"middle_left_right","up",2);
        long newId=50*M;
        f.discard(); f.start(newId,null);
        f.accept(ID,60*M,60*M,null,"middle_left_right","up",2,true);
        f.accept(newId,49*M,61*M,"swipe_up",null,"up",0,true);
        assertNull(f.pending(61*M));
        f.accept(newId,62*M,62*M,null,"middle_left_right","up",-2,true);
        assertEquals(-.4f,f.pending(62*M).vertical,0f);
    }

    @org.junit.Test public void diagnosticRejectionDoesNotConsumeOrChangeFreshness() {
        LiveGestureInput input=new LiveGestureInput();
        long id=1_000_000_000L, sent=id+10;
        input.start(id,null);
        org.junit.Assert.assertEquals(LiveGestureInput.Rejection.WRONG_SESSION,input.rejection(id-1,sent,sent));
        org.junit.Assert.assertEquals(LiveGestureInput.Rejection.BEFORE_SESSION,input.rejection(id,id-1,sent));
        org.junit.Assert.assertEquals(LiveGestureInput.Rejection.FUTURE,input.rejection(id,sent+1,sent));
        org.junit.Assert.assertEquals(LiveGestureInput.Rejection.STALE,input.rejection(id,sent,sent+175_000_000));
        org.junit.Assert.assertNull(input.rejection(id,sent,sent+174_999_999));
        org.junit.Assert.assertTrue(input.consume(id,sent,sent+174_999_999));
        org.junit.Assert.assertEquals(LiveGestureInput.Rejection.DUPLICATE_OR_REORDERED,input.rejection(id,sent,sent));
    }
}
