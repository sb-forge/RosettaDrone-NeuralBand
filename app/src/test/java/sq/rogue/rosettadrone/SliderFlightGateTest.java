package sq.rogue.rosettadrone;
import org.junit.Test;
import static org.junit.Assert.*;

public class SliderFlightGateTest {
    private static final long M = 1_000_000L;
    private final SliderFlightGate g = new SliderFlightGate();
    private void sample(long ms, int detents) { g.sample(M, ms*M, ms*M, "index_left_right", detents); }
    @Test public void signedSpeedIsClampedAndZeroEndsRun() {
        g.start(M);
        sample(10, Integer.MAX_VALUE); assertEquals(.3f, g.speed(10*M), .00001f);
        sample(60, -2); assertEquals(-.2f, g.speed(60*M), .00001f);
        sample(80, 0); assertTrue(g.shouldRelease(80*M));
        sample(90, 2); assertEquals(0f, g.speed(90*M), 0);
    }
    @Test public void rejectsWrongSessionStaleFutureAndWrongAxis() {
        g.start(M);
        g.sample(M+1, 10*M, 10*M, "index_left_right", 2);
        g.sample(M, 10*M, 200*M, "index_left_right", 2);
        g.sample(M, 220*M, 200*M, "index_left_right", 2);
        g.sample(M, 200*M, 200*M, "middle_left_right", 2);
        assertEquals(0f, g.speed(200*M), 0);
    }
    @Test public void delayedBatchesOrReplayCannotRenewMotion() {
        g.start(M); sample(10, 2);
        g.sample(M, 10*M, 160*M, "index_left_right", 3);
        assertTrue(g.shouldRelease(185*M));
        sample(190, 2);
        assertEquals(0f, g.speed(190*M), 0);
    }
    @Test public void otherwiseFreshMotionHasAbsoluteTimeout() {
        g.start(M);
        for (long at=10; at<2010; at+=50) sample(at, 2);
        assertEquals(.2f, g.speed(2009*M), .00001f);
        assertTrue(g.shouldRelease(2010*M));
        assertEquals(0f, g.speed(2010*M), 0);
    }
    @Test public void emptyFrameEndsActiveMotion() {
        g.start(M); sample(10, 1);
        g.sample(M, 50*M, 50*M, null, 0);
        assertTrue(g.shouldRelease(50*M));
        assertEquals(0f, g.speed(50*M), 0);
    }
}
