package sq.rogue.rosettadrone;
import org.junit.Test;
import static org.junit.Assert.*;

public class SwipeFlightPulseTest {
    @Test public void acceptsOnlyOneDirectionAndExpires() {
        SwipeFlightPulse s = new SwipeFlightPulse(); s.start(10);
        s.accept(10, 11, 12, "swipe_left", "up");
        s.accept(10, 13, 14, "swipe_up", "up");
        assertEquals(-.25f, s.lateral(20), 0f); assertEquals(0f, s.forward(20), 0f);
        assertTrue(s.finished(11+SwipeFlightPulse.DURATION_NS));
        assertEquals(0f, s.lateral(11+SwipeFlightPulse.DURATION_NS), 0f);
    }
    @Test public void rejectsWrongSessionStaleFutureAndGroundSpecialGestures() {
        SwipeFlightPulse s = new SwipeFlightPulse(); s.start(10);
        s.accept(9,11,11,"swipe_up","up");
        s.accept(10,11,SliderFlightGate.FRESH_NS+11,"swipe_up","up");
        s.accept(10,12,11,"swipe_up","up");
        s.accept(10,11,11,"swipe_down","down");
        s.accept(10,11,11,"swipe_down",null);
        assertEquals(0f, s.forward(12), 0f);
        assertFalse(s.finished(12));
        s.accept(10,12,12,"swipe_down","up");
        assertEquals(-.25f,s.forward(13),0f);
    }
}
