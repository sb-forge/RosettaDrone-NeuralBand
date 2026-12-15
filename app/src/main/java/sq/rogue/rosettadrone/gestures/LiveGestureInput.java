package sq.rogue.rosettadrone.gestures;

/** Resolves the shared Flight Lab profile; never maps wrist, motor start or landing into a flight vector. */
public final class LiveGestureInput {
    public static final String PROFILE_KEY = PreviewBindings.STORAGE_KEY;
    static final long FRESH_NS = 175_000_000L;
    // DJI Mobile SDK roll/pitch velocity range; not a model-specific speed promise.
    private static final float SPEED = .25f, MAX_SLIDE = 15f, MAX_VERTICAL_SLIDE = 4f, YAW = 12.5f;
    private final PreviewBindings profile;
    public LiveGestureInput() { this(new PreviewBindings()); }
    LiveGestureInput(PreviewBindings profile) { this.profile=profile; }
    private long session, frame, end, slideAt;
    private boolean sliding, requireNeutral, started;
    private String source, sourcePalm;
    private Output output;

    public static final class Output {
        public final float forward, lateral, yaw, vertical;
        public final String label;
        Output(float forward, float lateral, float yaw, String label) {
            this(forward,lateral,yaw,0,label);
        }
        Output(float forward, float lateral, float yaw, float vertical, String label) {
            this.forward=forward; this.lateral=lateral; this.yaw=yaw; this.vertical=vertical; this.label=label;
        }
    }

    public void start(long id, String json) {
        profile.restore(); if (json != null) profile.load(json);
        resetLease(id);
    }
    void resetLease(long id) {session=id; frame=0; requireNeutral=false; clear();}
    // Preserve the pinch lock across movement windows, including SDK release/reacquire.
    private void clear() { output=null; end=slideAt=0; source=sourcePalm=null; sliding=started=false; }
    public void discard() { if (sliding) requireNeutral=true; clear(); }
    public void accept(long id, long sent, long now, String swipe, String slider, String palm, int detents, boolean mayStart) {
        if (!consume(id,sent,now)) return;
        if (swipe!=null) {
            if (!mayStart || output!=null || requireNeutral || !swipe.matches("swipe_(up|down|left|right)")) return;
            if ("swipe_down".equals(swipe) && (palm==null || "down".equals(palm))) return;
            PreviewBindings.Action a=resolve(swipe,palm,false);
            if (a==null) return;
            int value=profile.value(a);
            switch (a) {
                case FORWARD: output=new Output(SPEED,0,0,a.label); break;
                case BACK: output=new Output(-SPEED,0,0,a.label); break;
                case STRAFE_LEFT: output=new Output(0,-SPEED,0,a.label); break;
                case STRAFE_RIGHT: output=new Output(0,SPEED,0,a.label); break;
                case LEFT: output=new Output(0,0,-YAW,a.label); break;
                case RIGHT: output=new Output(0,0,YAW,a.label); break;
                case CLIMB: output=new Output(0,0,0,SPEED,a.label); break;
                case DESCEND: output=new Output(0,0,0,-SPEED,a.label); break;
                default: return;
            }
            // Configured amount sets the full nominal pulse, not position feedback.
            end=value * (output.yaw==0 ? 40_000_000L : 80_000_000L);
            slideAt=sent;
            return;
        }
        if (slider==null) {
            requireNeutral=false;
            if (sliding) clear();
            return;
        }
        if (detents==0 && !sliding) return;
        if (output!=null && !sliding) { requireNeutral=true; return; }
        if (!mayStart && !sliding) { requireNeutral=true; return; }
        if (requireNeutral) return;
        PreviewBindings.Action a=resolve(slider,palm,true);
        if (a!=PreviewBindings.Action.SLIDE_FORWARD && a!=PreviewBindings.Action.SLIDE_SIDEWAYS && a!=PreviewBindings.Action.SLIDE_VERTICAL) {
            if (sliding) { clear(); requireNeutral=true; }
            return;
        }
        if (sliding && (!source.equals(slider) || !java.util.Objects.equals(sourcePalm,palm) || now-slideAt>=FRESH_NS)) { clear(); requireNeutral=true; return; }
        // Mobile SDK 4 VerticalControlMode.VELOCITY input range, not a Mini 2 speed guarantee.
        float range=a==PreviewBindings.Action.SLIDE_VERTICAL ? MAX_VERTICAL_SLIDE : MAX_SLIDE;
        float speed=Math.max(-range,Math.min(range,detents*(profile.value(a)/100f)));
        if (!sliding) { source=slider; sourcePalm=palm; }
        sliding=true; slideAt=sent;
        if (a==PreviewBindings.Action.SLIDE_VERTICAL) output=new Output(0,0,0,speed,a.label);
        else output=a==PreviewBindings.Action.SLIDE_FORWARD ? new Output(speed,0,0,a.label) : new Output(0,speed,0,a.label);
    }
    private PreviewBindings.Action resolve(String gesture,String palm,boolean slider) {
        return profile.resolve(PreviewBindings.parse(GesturePreviewModel.ACTION,gesture,palm,slider?1:null,null));
    }
    static String conflictingAction(String json,String gesture,String palm) {
        if (gesture==null) return null;
        if (cameraGesturePitch(gesture)!=0) return "camera tilt";
        if (!gesture.matches("swipe_(up|down|left|right)")) return null;
        LiveGestureInput live=new LiveGestureInput();
        if (json!=null) live.profile.load(json);
        String[] palms=palm==null ? new String[]{null,"up","down","sideways"} : new String[]{palm};
        java.util.Set<String> names=new java.util.LinkedHashSet<>();
        for (String at:palms) {
            if ("swipe_down".equals(gesture) && (at==null || "down".equals(at))) continue;
            PreviewBindings.Action a=live.resolve(gesture,at,false);
            if (a==null) continue;
            switch (a) {
                case FORWARD: case BACK: case STRAFE_LEFT: case STRAFE_RIGHT:
                case LEFT: case RIGHT: case CLIMB: case DESCEND: names.add(a.label); break;
                default: break;
            }
        }
        StringBuilder text=new StringBuilder();
        for (String name:names) {if (text.length()!=0) text.append(" / "); text.append(name);}
        return text.length()==0 ? null : text.toString();
    }
    public Output pending(long now) {
        if (output==null) return null;
        if (sliding ? now-slideAt>=FRESH_NS : started ? now>=end : now-slideAt>=500_000_000L) {
            if (sliding) requireNeutral=true;
            clear();
        }
        return output;
    }
    public enum Rejection { WRONG_SESSION, BEFORE_SESSION, DUPLICATE_OR_REORDERED, FUTURE, STALE }
    public Rejection rejection(long id,long sent,long now) {
        if (id!=session) return Rejection.WRONG_SESSION;
        if (sent<session) return Rejection.BEFORE_SESSION;
        if (sent<=frame) return Rejection.DUPLICATE_OR_REORDERED;
        if (sent>now) return Rejection.FUTURE;
        if (now-sent>=FRESH_NS) return Rejection.STALE;
        return null;
    }
    public boolean consume(long id,long sent,long now) {
        if (rejection(id,sent,now)!=null) return false;
        frame=sent;
        return true;
    }
    public float cameraPitch(long id,long sent,long now,String gesture,boolean available) {
        if (!consume(id,sent,now)) return 0;
        if (!available || output!=null || requireNeutral) return 0;
        return cameraGesturePitch(gesture);
    }
    private static float cameraGesturePitch(String gesture) {
        if ("middle_drag_up".equals(gesture)) return 8;
        if ("middle_drag_down".equals(gesture)) return -8;
        return 0;
    }
    public void begin(long now) { if (output!=null && !sliding && !started) { end+=now; started=true; } }
}
