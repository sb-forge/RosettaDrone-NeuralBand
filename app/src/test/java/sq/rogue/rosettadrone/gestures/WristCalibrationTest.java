package sq.rogue.rosettadrone.gestures;
import org.junit.Test;
import static org.junit.Assert.*;
public class WristCalibrationTest {
    private double[] q(int axis, int deg) {
        double[] a = { Math.cos(Math.toRadians(deg/2.0)), 0, 0, 0 };
        a[axis] = Math.sin(Math.toRadians(deg/2.0)); return a;
    }
    @Test public void capturesIndependentAxesAndBothDirections() {
        WristCalibration c = new WristCalibration();
        assertFalse(c.capture(new double[4]));
        assertTrue(c.capture(q(1, 0)));
        assertFalse(c.capture(q(1, 8)));
        assertTrue(c.capture(q(1, 25)));
        assertFalse(c.capture(q(1, -30)));
        assertTrue(c.capture(q(2, 25)));
        assertFalse(c.capture(q(2, 30)));
        assertTrue(c.capture(q(3, 25)));
        assertArrayEquals(new int[]{0,0,0}, c.speeds(q(1, 0), q(1, 5), 65, 65));
        assertArrayEquals(new int[]{65,0,0}, c.speeds(q(1, 0), q(1, 45), 65, 65));
        assertArrayEquals(new int[]{0,-65,0}, c.speeds(q(1, 0), q(2, -45), 65, 65));
        double[] sign = q(3, 45); for(int n=0;n<4;n++) sign[n] = -sign[n];
        assertArrayEquals(new int[]{0,0,65}, c.speeds(q(1, 0), sign, 65, 65));
        c.reset(); assertFalse(c.ready());
    }
    @Test public void savesOnlyCompleteCalibrationAndRestoresAllAxes() {
        WristCalibration c = new WristCalibration();
        c.capture(q(1, 0)); c.capture(q(1, 30)); c.capture(q(2, 30));
        assertNull(c.encode());
        assertTrue(c.capture(q(3, 29)));
        WristCalibration loaded = WristCalibration.decode(c.encode());
        assertNotNull(loaded);
        for (int axis = 1; axis <= 3; axis++) {
            assertArrayEquals(c.speeds(q(1, 0), q(axis, -45), 65, 65), loaded.speeds(q(1, 0), q(axis, -45), 65, 65));
            assertArrayEquals(c.speeds(q(1, 0), q(axis, 45), 65, 65), loaded.speeds(q(1, 0), q(axis, 45), 65, 65));
        }
        assertNotEquals(WristCalibration.slotKey(0), WristCalibration.slotKey(1));
        c.reset(); assertTrue(loaded.ready());
        assertNull(WristCalibration.decode("v2,1.0,0.0,0.0,0.0,1.0,0.0,0.0,0.0,1.0,0.0,0.0,0.0,1.0"));
        assertNull(WristCalibration.decode("v1,1.0,0.0,0.0,0.0,1.0,0.0,0.0,1.0,0.0,0.0,0.0,0.0,1.0"));
        assertNull(WristCalibration.decode("v1,NaN,0.0,0.0,0.0,1.0,0.0,0.0,0.0,1.0,0.0,0.0,0.0,1.0"));
    }
    @Test public void reportsLiveRotationAndWhyAPoseCannotBeCaptured() {
        WristCalibration c = new WristCalibration();
        assertEquals(WristCalibration.Pose.NO_SAMPLE, c.quality(null));
        assertNull(c.motion(null, q(1, 0)));
        assertArrayEquals(new double[]{0, 0, Math.toRadians(-20)}, c.motion(q(3, -20), q(1, 0)), 1e-8);
        assertTrue(c.capture(q(1, 0)));
        assertEquals(WristCalibration.Pose.TOO_SMALL, c.quality(q(1, 8)));
        assertEquals(WristCalibration.Pose.TOO_LARGE, c.quality(q(2, 100)));
        assertTrue(c.capture(q(1, 25)));
        assertEquals(WristCalibration.Pose.SAME_AXIS, c.quality(q(1, -30)));
        assertEquals(WristCalibration.Pose.READY, c.quality(q(2, 30)));
        assertEquals(2, c.stage());
    }
    private static double[] multiply(double[] a, double[] b) {
        return new double[]{
                a[0]*b[0]-a[1]*b[1]-a[2]*b[2]-a[3]*b[3],
                a[0]*b[1]+a[1]*b[0]+a[2]*b[3]-a[3]*b[2],
                a[0]*b[2]-a[1]*b[3]+a[2]*b[0]+a[3]*b[1],
                a[0]*b[3]+a[1]*b[2]-a[2]*b[1]+a[3]*b[0]};
    }

    @Test public void legacyProfileUsesNewZeroAndOnlyStoresAxesWhenSaved() {
        WristCalibration c = WristCalibration.decode("v1,1,0,0,0,1,0,0,0,1,0,0,0,1");
        assertNotNull(c);
        assertEquals(10, c.encode().split(",").length);
        double[] zero = q(3, 73);
        assertArrayEquals(new int[]{0,0,0}, c.speeds(zero, zero, 65, 90));
        assertArrayEquals(new int[]{0,-90,0}, c.speeds(zero, multiply(zero, q(2, -40)), 65, 90));
        assertArrayEquals(new int[]{65,0,0}, c.speeds(zero, multiply(zero, q(1, 40)), 65, 90));
        assertArrayEquals(new int[]{0,0,-65}, c.speeds(zero, multiply(zero, q(3, -40)), 65, 90));
        assertArrayEquals(new int[]{0,0,0}, c.speeds(null, zero, 65, 90));
    }

    @Test public void yawTurnsBothWaysWithoutSlidingAndStopsOnTimeout() {
        GesturePreviewModel m = new GesturePreviewModel();
        m.setWrist(new int[]{0,90,0},true,1000);
        m.advance(1250); assertEquals(0,m.heading());
        m.apply(GesturePreviewModel.Move.START);
        m.setWrist(new int[]{0,-90,0},true,1250);
        assertTrue(m.slidersMoving());
        assertEquals(-90,m.yawSpeed());
        assertEquals(0,m.rightSpeed());
        m.advance(1350); assertEquals(351,m.heading());
        m.advance(2000); assertEquals(338,m.heading());
        assertEquals(0,m.yawSpeed());
        assertFalse(m.slidersMoving());
        m.setWrist(new int[]{0,90,0},true,2000);
        m.advance(2250); assertEquals(0,m.heading());
        assertEquals(0,m.eastCm(),1e-8); assertEquals(0,m.northCm(),1e-8);
        m.setWrist(new int[]{0,65,0},false,2300);
        m.advance(2500); assertEquals(0,m.heading()); assertEquals(13,m.eastCm(),1e-8);
    }

    @Test public void strafeDoesNotChangeHeadingAndExpires() {
        GesturePreviewModel m = new GesturePreviewModel();
        m.setWrist(new int[]{60,40,40},false,1000);
        m.advance(1250); assertEquals(0,m.eastCm(),1e-8);
        m.apply(GesturePreviewModel.Move.START);
        m.setWrist(new int[]{60,40,40},false,1250);
        m.advance(2000);
        assertEquals(10,m.eastCm(),1e-8); assertEquals(15,m.northCm(),1e-8);
        assertEquals(0,m.heading()); assertEquals(10,m.heightCm());
        assertFalse(m.slidersMoving());
        m.setWrist(new int[]{0,50,0},false,2000); m.stopWrist(); m.advance(2500);
        assertEquals(10,m.eastCm(),1e-8);
    }
}
