package sq.rogue.rosettadrone.gestures;

/** Learns three independent relative rotation directions, on either wrist. No position estimate. */
final class WristCalibration {
    private double[] neutral;
    private final double[][] axes = new double[3][];
    private int stage;

    enum Pose { READY, NO_SAMPLE, TOO_SMALL, TOO_LARGE, SAME_AXIS, COMPLETE }

    int stage() { return stage; }
    boolean ready() { return stage == 4; }
    void reset() { stage = 0; neutral = null; }

    static boolean validSample(double[] q) { return normalized(q) != null; }

    double[] motion(double[] q, double[] reference) {
        double[] unit = normalized(q);
        double[] origin = neutral != null ? neutral : normalized(reference);
        return unit == null || origin == null ? null : relative(origin, unit);
    }

    Pose quality(double[] q) {
        double[] unit = normalized(q);
        if (unit == null) return Pose.NO_SAMPLE;
        if (ready()) return Pose.COMPLETE;
        if (stage == 0) return Pose.READY;
        double[] v = relative(neutral, unit);
        double size = Math.sqrt(dot(v, v));
        if (size < Math.toRadians(12)) return Pose.TOO_SMALL;
        if (size > Math.toRadians(95)) return Pose.TOO_LARGE;
        for (int i = 0; i < 3; i++) v[i] /= size;
        if (stage == 2 && Math.abs(dot(axes[0], v)) > .90) return Pose.SAME_AXIS;
        if (stage == 3 && Math.abs(dot(axes[0], cross(axes[1], v))) < .35) return Pose.SAME_AXIS;
        return Pose.READY;
    }

    boolean capture(double[] q) {
        if (quality(q) != Pose.READY) return false;
        double[] unit = normalized(q);
        if (stage == 0) neutral = unit;
        else {
            double[] v = relative(neutral, unit);
            double size = Math.sqrt(dot(v, v));
            for (int i = 0; i < 3; i++) v[i] /= size;
            axes[stage - 1] = v;
        }
        stage++;
        return true;
    }

    String encode() {
        if (!ready()) return null;
        StringBuilder out = new StringBuilder("v2");
        for (double[] axis : axes) for (double v : axis) out.append(',').append(v);
        return out.toString();
    }

    static String slotKey(int slot) {
        if (slot != 0 && slot != 1) throw new IllegalArgumentException("Unknown band slot");
        return "band_" + slot;
    }

    static WristCalibration decode(String saved) {
        if (saved == null || saved.length() > 512) return null;
        String[] parts = saved.split(",", -1);
        boolean legacy = parts.length == 14 && "v1".equals(parts[0]);
        if (!legacy && (parts.length != 10 || !"v2".equals(parts[0]))) return null;
        try {
            // Legacy profiles also contain the wizard's reference pose. Validate it, but do not use it as the runtime zero.
            if (legacy) {
                double[] q = new double[4];
                for (int i = 0; i < 4; i++) q[i] = Double.parseDouble(parts[i + 1]);
                if (!validSample(q)) return null;
            }
            WristCalibration result = new WristCalibration();
            int start = legacy ? 5 : 1;
            for (int i = 0; i < 3; i++) {
                double[] axis = new double[3];
                for (int j = 0; j < 3; j++) axis[j] = Double.parseDouble(parts[start + i * 3 + j]);
                double length = Math.sqrt(dot(axis, axis));
                if (!Double.isFinite(length) || Math.abs(length - 1) > 1e-6) return null;
                for (int j = 0; j < 3; j++) axis[j] /= length;
                result.axes[i] = axis;
            }
            double[] a = result.axes[0], b = result.axes[1], c = result.axes[2];
            if (Math.abs(dot(a, b)) > .90 + 1e-9 || Math.abs(dot(a, cross(b, c))) < .35 - 1e-9) return null;
            result.stage = 4;
            return result;
        } catch (NumberFormatException malformed) {
            return null;
        }
    }

    int[] speeds(double[] zero, double[] q, int max, int lateralMax) {
        double[] origin = normalized(zero), unit = normalized(q);
        if (!ready() || origin == null || unit == null) return new int[3];
        double[] v = relative(origin, unit);
        double[] a = axes[0], b = axes[1], c = axes[2];
        double det = dot(a, cross(b, c));
        return new int[] { speed(dot(v, cross(b, c))/det, max), speed(dot(v, cross(c, a))/det, lateralMax), speed(dot(v, cross(a, b))/det, max) };
    }

    private static double[] normalized(double[] q) {
        if (q == null || q.length != 4) return null;
        double norm = Math.sqrt(q[0]*q[0] + q[1]*q[1] + q[2]*q[2] + q[3]*q[3]);
        if (!Double.isFinite(norm) || norm < .8 || norm > 1.2) return null;
        return new double[] { q[0]/norm, q[1]/norm, q[2]/norm, q[3]/norm };
    }

    /** Shortest relative rotation, expressed in the neutral frame as axis times radians. */
    private static double[] relative(double[] a, double[] b) {
        double w = a[0]*b[0]+a[1]*b[1]+a[2]*b[2]+a[3]*b[3];
        double x = a[0]*b[1]-a[1]*b[0]-a[2]*b[3]+a[3]*b[2];
        double y = a[0]*b[2]+a[1]*b[3]-a[2]*b[0]-a[3]*b[1];
        double z = a[0]*b[3]-a[1]*b[2]+a[2]*b[1]-a[3]*b[0];
        double s = Math.sqrt(x*x+y*y+z*z);
        double k = s < 1e-8 ? 0 : (w < 0 ? -1 : 1) * 2 * Math.atan2(s, Math.abs(w)) / s;
        return new double[] { x*k, y*k, z*k };
    }

    private static double dot(double[] a, double[] b) { return a[0]*b[0]+a[1]*b[1]+a[2]*b[2]; }
    private static double[] cross(double[] a, double[] b) {
        return new double[] { a[1]*b[2]-a[2]*b[1], a[2]*b[0]-a[0]*b[2], a[0]*b[1]-a[1]*b[0] };
    }
    private static int speed(double angle, int max) {
        double deg = Math.toDegrees(angle);
        return (int)Math.round(Math.copySign(max * Math.min(1, Math.max(0, (Math.abs(deg)-7)/33)), deg));
    }
}
