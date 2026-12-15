package sq.rogue.rosettadrone;

import org.junit.Test;
import static org.junit.Assert.*;

public class DjiMotorBenchTest {
    @Test public void onlyForegroundConnectedGroundedIdleWithKnownVirtualStickOffCanStart() {
        assertTrue(DjiMotorBenchGuard.canStart(true,true,true,true,false,false,false));
        assertFalse(DjiMotorBenchGuard.canStart(false,true,true,true,false,false,false));
        assertFalse(DjiMotorBenchGuard.canStart(true,false,true,true,false,false,false));
        assertFalse(DjiMotorBenchGuard.canStart(true,true,false,true,false,false,false));
        assertFalse(DjiMotorBenchGuard.canStart(true,true,true,false,false,false,false));
        assertFalse(DjiMotorBenchGuard.canStart(true,true,true,true,true,false,false));
        assertFalse(DjiMotorBenchGuard.canStart(true,true,true,true,false,true,false));
        assertFalse(DjiMotorBenchGuard.canStart(true,true,true,true,false,false,true));
        assertFalse(DjiMotorBenchGuard.canStart(true,true,true,true,false,false,null));
    }
    @Test public void startGestureRequiresFreshFrameWithinArmedWindow() {
        long id=1000, now=200_000_000L, end=10_000_001_000L;
        assertTrue(DjiMotorBenchGuard.matchesGesture(id,end,id,now,now,"index_double"));
        assertFalse(DjiMotorBenchGuard.matchesGesture(0,end,0,now,now,"index_double"));
        assertFalse(DjiMotorBenchGuard.matchesGesture(id,end,id+1,now,now,"index_double"));
        assertFalse(DjiMotorBenchGuard.matchesGesture(id,end,id,id,now,"index_double"));
        assertFalse(DjiMotorBenchGuard.matchesGesture(id,end,id,end,end,"index_double"));
        assertFalse(DjiMotorBenchGuard.matchesGesture(id,end,id,now,now,"middle_drag_up"));
    }
}
