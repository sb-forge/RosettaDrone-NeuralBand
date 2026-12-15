package sq.rogue.rosettadrone.gestures;

/** Pure on-screen model. No controller, telemetry, service, or aircraft output. */
final class GesturePreviewModel {
    static final String ACTION = "dev.kb896.airgestures.GESTURE";
    static final String ENABLED_KEY = "pref_air_gestures_preview_enabled";
    static final long SLIDER_IDLE_MS = 350; // Air Gestures groups changes over 250 ms.
    private static final int CM_PER_SECOND_PER_STEP = 20;

    static final int WRIST_YAW_DEG_PER_SEC = 90;

    enum Move { LEFT, RIGHT, FORWARD, BACK, START, CLIMB, DESCEND }

    private double heading;
    private double eastCm;
    private double northCm;
    private boolean started;
    private double heightCm;
    private final SliderPulse forwardPulse = new SliderPulse();
    private final SliderPulse lateralPulse = new SliderPulse();
    private final SliderPulse verticalPulse = new SliderPulse();
    private long lastFrame;
    private static final long HELD_FRAME_TIMEOUT_MS = 225;
    private long heldUntil;
    private int heldForward, heldRight, heldVertical;
    private long wristUntil;
    private int wristForward, wristRight, wristUp, wristYaw;

    enum Axis { FORWARD, LATERAL, VERTICAL }

    private static final class SliderPulse {
        int speed;
        long until;

        void set(int steps, int gain, long now) {
            speed = Math.max(-4, Math.min(steps, 4)) * gain;
            until = now + SLIDER_IDLE_MS;
        }

        double advance(long since, long now) {
            double delta = speed * Math.max(0, Math.min(now, until) - since) / 1000.0;
            if (now >= until) speed = 0;
            return delta;
        }
    }

    static Axis sliderAxis(String action, Object gesture, Object steps) {
        if (!ACTION.equals(action) || !(steps instanceof Integer) || (Integer) steps == 0) return null;
        if ("index_left_right".equals(gesture)) return Axis.FORWARD;
        if ("middle_left_right".equals(gesture)) return Axis.VERTICAL;
        return null;
    }

    boolean applySlider(Axis axis, int steps, long now) {
        return applySlider(axis, steps, CM_PER_SECOND_PER_STEP, now);
    }

    boolean applySlider(Axis axis, int steps, int gain, long now) {
        advance(now);
        if (!started || steps == 0) return false;
        if (axis == Axis.FORWARD) forwardPulse.set(steps, gain, now);
        else if (axis == Axis.LATERAL) lateralPulse.set(steps, gain, now);
        else if (axis == Axis.VERTICAL && (steps > 0 || heightCm > 0)) verticalPulse.set(steps, gain, now);
        return true;
    }

    void advance(long now) {
        if (now <= lastFrame) return;
        double dt = Math.max(0, Math.min(now, wristUntil) - lastFrame) / 1000.0;
        double heldDt = Math.max(0, Math.min(now, heldUntil) - lastFrame) / 1000.0;
        // Use the midpoint heading for translation during a turn, then commit the full turn.
        double halfTurn = wristYaw * dt / 2;
        heading = wrapHeading(heading + halfTurn);
        translate(forwardPulse.advance(lastFrame, now) + wristForward * dt + heldForward * heldDt);
        strafe(lateralPulse.advance(lastFrame, now) + wristRight * dt + heldRight * heldDt);
        heading = wrapHeading(heading + halfTurn);
        heightCm = Math.max(0, heightCm + verticalPulse.advance(lastFrame, now) + wristUp * dt + heldVertical * heldDt);
        if (now >= wristUntil) stopWrist();
        if (now >= heldUntil) clearHeldSlider();
        if (heightCm == 0 && verticalPulse.speed < 0) verticalPulse.speed = 0;
        lastFrame = now;
    }

    void setHeldSlider(Axis axis, int position, int gain, long now) {
        advance(now);
        clearHeldSlider();
        if (!started || axis == null || position == 0) return;
        int speed = Math.max(-4, Math.min(4, position)) * gain;
        if (axis == Axis.FORWARD) heldForward = speed;
        else if (axis == Axis.LATERAL) heldRight = speed;
        else heldVertical = speed;
        heldUntil = now + HELD_FRAME_TIMEOUT_MS;
    }

    private void clearHeldSlider() { heldUntil = 0; heldForward = heldRight = heldVertical = 0; }
    void stopSliders() {
        clearHeldSlider();
        forwardPulse.speed = 0;
        lateralPulse.speed = 0;
        verticalPulse.speed = 0;
    }

    void setWrist(int[] axes, boolean turn, long now) {
        advance(now);
        if (!started) return;
        wristForward = axes[0];
        wristRight = turn ? 0 : axes[1];
        wristYaw = turn ? axes[1] : 0;
        wristUp = axes[2];
        wristUntil = now + 250;
    }

    void stopWrist() { wristUntil = 0; wristForward = wristRight = wristUp = wristYaw = 0; }
    int yawSpeed() { return wristYaw; }
    int forwardSpeed() { return forwardPulse.speed + wristForward + heldForward; }
    int rightSpeed() { return lateralPulse.speed + wristRight + heldRight; }
    int verticalSpeed() { return heightCm <= 0 ? Math.max(0, verticalPulse.speed + wristUp + heldVertical) : verticalPulse.speed + wristUp + heldVertical; }
    boolean slidersMoving() { return heldUntil != 0 || forwardPulse.speed != 0 || lateralPulse.speed != 0 || verticalPulse.speed != 0 || wristForward != 0 || wristRight != 0 || wristUp != 0 || wristYaw != 0; }

    static Move fromBroadcast(String action, Object gesture, Object palm, Object steps) {
        if (!ACTION.equals(action) || !(gesture instanceof String)) return null;
        if (steps != null && !Integer.valueOf(0).equals(steps)) return null;
        if (palm != null && !"down".equals(palm) && !"sideways".equals(palm) && !"up".equals(palm)) return null;
        switch ((String) gesture) {
            case "index_double": return Move.START;
            case "swipe_left": return "down".equals(palm) ? Move.DESCEND : Move.LEFT;
            case "swipe_right": return "down".equals(palm) ? Move.CLIMB : Move.RIGHT;
            case "swipe_up": return Move.FORWARD;
            case "swipe_down": return Move.BACK;
            default: return null;
        }
    }

    void apply(Move move) {
        PreviewBindings.Action a = PreviewBindings.Action.valueOf(move.name());
        apply(a, a.initial);
    }

    void apply(PreviewBindings.Action action, int amount) {
        switch (action) {
            case LEFT: heading = wrapHeading(heading - amount); break;
            case RIGHT: heading = wrapHeading(heading + amount); break;
            case FORWARD: translate(amount); break;
            case BACK: translate(-amount); break;
            case STRAFE_LEFT: strafe(-amount); break;
            case STRAFE_RIGHT: strafe(amount); break;
            case START: started = true; break;
            case LAND:
                stopSliders();
                stopWrist();
                heightCm = 0;
                started = false;
                break;
            case CLIMB: if (started) heightCm += amount; break;
            case DESCEND:
                if (started) heightCm = Math.max(0, heightCm - amount);
                if (heightCm == 0 && verticalPulse.speed < 0) verticalPulse.speed = 0;
                break;
            default: break;
        }
    }

    private void strafe(double cm) {
        double radians = Math.toRadians(heading);
        eastCm += cm * Math.cos(radians);
        northCm -= cm * Math.sin(radians);
    }

    private void translate(double cm) {
        double radians = Math.toRadians(heading);
        northCm += cm * Math.cos(radians);
        eastCm += cm * Math.sin(radians);
    }

    private static double wrapHeading(double degrees) {
        double wrapped = degrees % 360;
        return wrapped < 0 ? wrapped + 360 : wrapped;
    }

    int heading() { return (int)Math.round(heading) % 360; }
    void returnToCheckpoint(FpvCourse.Pt p,double heading) {
        stopSliders();stopWrist();
        eastCm=p.x/FpvCourse.SCALE;northCm=p.z/FpvCourse.SCALE;heightCm=p.y/FpvCourse.SCALE;
        this.heading=wrapHeading(heading);
    }
    double eastCm() { return eastCm; }
    double northCm() { return northCm; }
    boolean started() { return started; }
    double altitudeCm() { return heightCm; }
    long heightCm() { return Math.round(heightCm); }
}
