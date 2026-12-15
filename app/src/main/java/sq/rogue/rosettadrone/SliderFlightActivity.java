package sq.rogue.rosettadrone;

import android.app.Activity;
import android.content.*;
import android.os.*;
import android.view.WindowManager;
import android.widget.*;
import dji.common.Stick;
import dji.common.error.DJIError;
import dji.common.flightcontroller.*;
import dji.common.flightcontroller.virtualstick.*;
import dji.common.product.Model;
import dji.common.util.CommonCallbacks;
import dji.keysdk.KeyManager;
import dji.keysdk.DJIKey;
import dji.common.remotecontroller.HardwareState;
import dji.keysdk.RemoteControllerKey;
import dji.keysdk.callback.KeyListener;
import dji.sdk.base.BaseProduct;
import dji.sdk.flightcontroller.FlightController;
import dji.sdk.products.Aircraft;
import dji.sdk.remotecontroller.RemoteController;
import dji.sdk.sdkmanager.DJISDKManager;

/** Separate activity: does not start MAVLink, motors, takeoff or landing. Main-thread state machine. */
public final class SliderFlightActivity extends Activity {
    private static final String ROOT = "sq.rogue.rosettadrone";
    private static final String STATE = ROOT + ".SLIDER_STATE";
    private static final String PERM = ROOT + ".permission.WRIST_PREVIEW";
    private static final String AIR = "dev.kb896.airgestures.android11";
    private static final long SESSION_MS = 8500, TELEMETRY_FRESH_MS = 500;
    private enum Phase { IDLE, CHECKING, ENABLING, ACTIVE, RELEASING, DONE, UNKNOWN }
    private final Handler main = new Handler(Looper.getMainLooper());
    private final SliderFlightGate gate = new SliderFlightGate();
    private Phase phase = Phase.IDLE;
    private Aircraft aircraft;
    private FlightController fc;
    private RemoteController rc;
    private FlightControllerState state;
    private long stateAt, rcAt, session, sessionDeadline, nextLease, commandOutstandingAt;
    private boolean rcNeutral, foreground, installed, receiverRegistered, enablePending;
    private int releaseId;
    private TextView status, readiness;
    private int leftX, leftY, rightX, rightY;
    private boolean pausePressed, returnPressed, leftKnown, rightKnown, swipes = true, linkInterrupted;
    private final SwipeFlightPulse swipe = new SwipeFlightPulse();
    private KeyManager keys;
    private final java.util.List<KeyListener> overrideListeners = new java.util.ArrayList<>();
    private RadioGroup selector;
    private Button start, stop, exit, rcProbeButton;
    private RcProbe rcProbe;
    private String cause;

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        int p = (int) (18 * getResources().getDisplayMetrics().density);
        l.setPadding(p,p,p,p);
        TextView title = new TextView(this); title.setTextSize(25); title.setText("DJI Mini 2 · Live gesture test"); l.addView(title);
        TextView help = new TextView(this);
        help.setText("One movement per session. Take off and land with the remote. Use an open area and steady GPS hover. In Air Gestures v14 assign swipes or Index Left/right slider to Send to automation. Moving either remote stick requests release.");
        l.addView(help);
        status = new TextView(this); status.setTextSize(18); l.addView(status);
        selector = new RadioGroup(this);
        RadioButton a = new RadioButton(this); a.setId(android.view.View.generateViewId()); a.setText("Swipes · one short step"); selector.addView(a);
        RadioButton b = new RadioButton(this); b.setId(android.view.View.generateViewId()); b.setText("Slider · forward / back"); selector.addView(b);
        selector.check(a.getId());
        selector.setOnCheckedChangeListener((g,id) -> { if (phase == Phase.IDLE) swipes = id == a.getId(); });
        l.addView(selector);
        start = button(l, "Enable one gesture movement", this::arm);
        stop = button(l, "Release to remote", () -> release("Screen release"));
        button(l, "Check readiness (read-only)", () -> showReadiness(false));
        rcProbeButton = button(l, "Record stick updates (ground only)", this::startRcProbe);
        readiness = new TextView(this); readiness.setTextSize(15); l.addView(readiness);
        exit = button(l, "Exit", this::onBackPressed);
        ScrollView scroll = new ScrollView(this); scroll.addView(l); setContentView(scroll);
        update("Waiting for remote and flight state…");
    }
    private Button button(LinearLayout parent, String label, Runnable action) {
        Button b = new Button(this); b.setText(label); b.setOnClickListener(v -> action.run()); parent.addView(b); return b;
    }
    private void update(String message) {
        status.setText(message);
        start.setEnabled(phase == Phase.IDLE && rcProbe == null);
        for (int i=0; i<selector.getChildCount(); i++) selector.getChildAt(i).setEnabled(phase == Phase.IDLE && rcProbe == null);
        rcProbeButton.setEnabled(phase == Phase.IDLE && rcProbe == null);
        stop.setEnabled(phase == Phase.CHECKING || phase == Phase.ENABLING || phase == Phase.ACTIVE || phase == Phase.UNKNOWN);
        exit.setEnabled(phase == Phase.IDLE || phase == Phase.DONE);
    }
    @Override protected void onResume() {
        super.onResume(); foreground = true;
        if (phase != Phase.IDLE) return;
        BaseProduct product = DJISDKManager.getInstance().getProduct();
        if (!(product instanceof Aircraft) || product.getModel() != Model.DJI_MINI_2) { update("Connect DJI Mini 2 first."); return; }
        aircraft = (Aircraft) product; fc = aircraft.getFlightController(); rc = aircraft.getRemoteController();
        if (!linked() || rc == null || !rc.isConnected()) { update("Connect aircraft and remote first."); return; }
        installed = true;
        linkInterrupted = false;
        rc.setComponentListener(connected -> main.post(() -> {
            if (!installed || connected) return;
            linkInterrupted = true;
            override("Remote disconnected");
        }));
        installKeys();
        fc.setStateCallback(sample -> {
            long at = SystemClock.elapsedRealtime();
            main.post(() -> { if (!installed) return; state = sample; stateAt = at; });
        });
        rc.setHardwareStateCallback(hardware -> {
            Stick a = hardware.getLeftStick(), b = hardware.getRightStick();
            if (a == null || b == null) return;
            long at = SystemClock.elapsedRealtime();
            int lx = a.getHorizontalPosition(), ly = a.getVerticalPosition();
            int rx = b.getHorizontalPosition(), ry = b.getVerticalPosition();
            boolean pause = hardware.getPauseButton() != null && hardware.getPauseButton().isClicked();
            boolean home = hardware.getGoHomeButton() != null && hardware.getGoHomeButton().isClicked();
            boolean neutral = centered(lx, ly) && centered(rx, ry) && !pause && !home;
            main.post(() -> {
                if (!installed) return;
                leftX = lx; leftY = ly; rightX = rx; rightY = ry;
                pausePressed = pause; returnPressed = home;
                rcAt = Math.max(rcAt, at); rcNeutral = neutral; leftKnown = rightKnown = true;
                if (rcProbe != null && at >= rcProbe.started) rcProbe.hardware.record(at, rx, ry);
                if (!neutral && (phase == Phase.CHECKING || phase == Phase.ENABLING || phase == Phase.ACTIVE)) release("Remote input");
            });
        });
        IntentFilter filter = new IntentFilter(STATE);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(frames, filter, PERM, null, Context.RECEIVER_EXPORTED);
        else registerReceiver(frames, filter, PERM, null);
        receiverRegistered = true;
        update("Ready to check. Take off with the remote and stabilize before enabling.");
    }
    private void installKeys() {
        keys = KeyManager.getInstance();
        if (keys == null) return;
        listen(RemoteControllerKey.LEFT_STICK_VALUE, 0);
        listen(RemoteControllerKey.RIGHT_STICK_VALUE, 1);
        listen(RemoteControllerKey.PAUSE_BUTTON, 2);
        listen(RemoteControllerKey.GO_HOME_BUTTON, 3);
    }
    private void listen(String name, int which) {
        DJIKey key = RemoteControllerKey.create(name);
        KeyListener listener = (old, value) -> acceptRemote(which, value, SystemClock.elapsedRealtime());
        keys.addListener(key, listener);
        overrideListeners.add(listener);
        acceptRemote(which, keys.getValue(key), 0);
    }
    private void acceptRemote(int which, Object value, long at) {
        if (which < 2 && value instanceof Stick) {
            Stick stick = (Stick)value;
            int x = stick.getHorizontalPosition(), y = stick.getVerticalPosition();
            main.post(() -> {
                if (!installed || linkInterrupted) return;
                if (which == 0) { leftKnown = true; leftX = x; leftY = y; }
                else { rightKnown = true; rightX = x; rightY = y; }
                rcAt = Math.max(rcAt, at);
                refreshNeutral();
                if (!centered(x,y)) override("Remote stick input");
            });
        } else if (which >= 2 && value instanceof HardwareState.Button) {
            boolean pressed = ((HardwareState.Button)value).isClicked();
            main.post(() -> {
                if (!installed || linkInterrupted) return;
                if (which == 2) pausePressed = pressed; else returnPressed = pressed;
                refreshNeutral();
                if (pressed) override("Remote button input");
            });
        }
    }
    private void refreshNeutral() {
        rcNeutral = leftKnown && rightKnown && centered(leftX,leftY) && centered(rightX,rightY) && !pausePressed && !returnPressed;
    }
    private void override(String reason) {
        if (phase == Phase.CHECKING || phase == Phase.ENABLING || phase == Phase.ACTIVE) release(reason);
    }
    private boolean centered(int x, int y) { return Math.abs(x) < 95 && Math.abs(y) < 95; }
    @Override protected void onPause() {
        foreground = false;
        if (rcProbe != null) rcProbe.finish(false);
        release("Lost foreground");
        if (receiverRegistered) { unregisterReceiver(frames); receiverRegistered = false; }
        if (installed) { installed = false; rc.setHardwareStateCallback(null); rc.setComponentListener(null); fc.setStateCallback(null); }
        if (keys != null) { for (KeyListener listener : overrideListeners) keys.removeListener(listener); overrideListeners.clear(); keys = null; }
        leftKnown = rightKnown = rcNeutral = pausePressed = returnPressed = false;
        state = null; stateAt = rcAt = 0;
        super.onPause();
    }
    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (!focused) release("Lost window focus");
    }
    @Override public void onBackPressed() {
        if (phase == Phase.IDLE || phase == Phase.DONE) super.onBackPressed();
        else release("Exit requested");
    }
    private boolean linked() {
        return fc != null && aircraft != null && DJISDKManager.getInstance().getProduct() == aircraft && aircraft.isConnected() && fc.isConnected();
    }
    private boolean canFly(boolean active) { return flightBlock(active, SystemClock.elapsedRealtime()) == null; }
    private String flightBlock(boolean active, long now) {
        if (!foreground || !hasWindowFocus()) return "Test screen is not in focus";
        if (!linked()) return "Aircraft disconnected";
        if (linkInterrupted || rc == null || !rc.isConnected()) return "Remote disconnected; reopen this screen after reconnecting";
        if (!leftKnown || !rightKnown) return "Waiting for both stick positions";
        if (!rcNeutral) return pausePressed || returnPressed ? "Pause or Return-to-Home button active" : "Sticks not centered per DJI";
        if (stateAt == 0 || state == null) return "No flight telemetry received";
        if (now - stateAt >= TELEMETRY_FRESH_MS) return "Flight telemetry too old (" + (now - stateAt) + " ms)";
        if (!state.isFlying()) return "DJI does not report aircraft in flight";
        if (!state.areMotorsOn()) return "DJI reports motors off";
        if (state.isFailsafeEnabled()) return "DJI reports failsafe";
        if (state.isGoingHome()) return "Return-to-Home is active";
        if (!state.isHomeLocationSet()) return "DJI has not set a home point";
        if (state.isLowerThanBatteryWarningThreshold() || state.isLowerThanSeriousBatteryWarningThreshold()) return "DJI low battery warning";
        if (state.isLandingConfirmationNeeded()) return "DJI is awaiting landing confirmation";
        FlightMode mode = state.getFlightMode();
        boolean gpsMode = mode == FlightMode.GPS_ATTI || mode == FlightMode.HOVER || mode == FlightMode.GPS_BLAKE;
        if (!(gpsMode || (active && mode == FlightMode.JOYSTICK))) return "Unexpected DJI flight mode: " + mode;
        GPSSignalLevel gps = state.getGPSSignalLevel();
        if (!(gps == GPSSignalLevel.LEVEL_3 || gps == GPSSignalLevel.LEVEL_4 || gps == GPSSignalLevel.LEVEL_5)) return "GPS below required level: " + gps;
        LocationCoordinate3D p = state.getAircraftLocation();
        if (p == null || !Float.isFinite(p.getAltitude())) return "Takeoff-relative altitude unavailable";
        if (!(p.getAltitude() >= 2 && p.getAltitude() <= 10)) return "Altitude outside 2–10 m: " + p.getAltitude() + " m";
        if (!active && !(Math.hypot(state.getVelocityX(), state.getVelocityY()) < .5 && Math.abs(state.getVelocityZ()) < .4)) return "Not in steady hover per DJI velocity";
        return null;
    }
    private String showReadiness(boolean active) {
        long now = SystemClock.elapsedRealtime();
        String block = flightBlock(active, now);
        StringBuilder details = new StringBuilder(block == null ? "Flight checks passed at snapshot" : "Blocked: " + block);
        details.append("\nLast stick event: ").append(rcAt == 0 ? "none since opening" : (now - rcAt) + " ms ago");
        if (leftKnown && rightKnown) details.append(" · L(").append(leftX).append(',').append(leftY)
                .append(") R(").append(rightX).append(',').append(rightY).append(')');
        details.append("\nDJI telemetry: ").append(stateAt == 0 ? "none" : (now - stateAt) + " ms old");
        if (state != null) {
            LocationCoordinate3D position = state.getAircraftLocation();
            details.append("\nMode: ").append(state.getFlightMode()).append(" · GPS: ").append(state.getGPSSignalLevel())
                    .append(" · Home set: ").append(state.isHomeLocationSet());
            details.append(String.format(java.util.Locale.US, "\nRelative altitude: %.2f m · speed H: %.2f m/s, V: %.2f m/s",
                    position == null ? Float.NaN : position.getAltitude(),
                    Math.hypot(state.getVelocityX(), state.getVelocityY()), Math.abs(state.getVelocityZ())));
        }
        readiness.setText(details.toString());
        return block;
    }
    private boolean groundForProbe() {
        return foreground && hasWindowFocus() && installed && linked() && rc != null && rc.isConnected()
                && state != null && stateAt != 0 && SystemClock.elapsedRealtime() - stateAt < TELEMETRY_FRESH_MS
                && !state.areMotorsOn() && !state.isFlying();
    }
    private void startRcProbe() {
        if (phase != Phase.IDLE || rcProbe != null) return;
        if (!groundForProbe()) { readiness.setText("Recording requires a connected Mini 2 on the ground with motors OFF."); return; }
        rcProbe = new RcProbe();
        rcProbe.start();
    }
    private static final class RcTrace {
        int count, afterCenter, deflected, centered;
        long last, lastCenter;
        void record(long time, int x, int y) {
            count++;
            last = time;
            if (Math.abs(x) >= 95 || Math.abs(y) >= 95) { deflected++; lastCenter = 0; afterCenter = 0; }
            else {
                centered++;
                if (deflected > 0) {
                    if (lastCenter == 0) lastCenter = time;
                    else if (time - lastCenter >= 600) afterCenter++;
                }
            }
        }
        String describe(long now) {
            return count + " events; deflected " + deflected + ", centered " + centered + "; late centered " + afterCenter
                    + (count > 0 ? "; last " + (now - last) + " ms ago" : "");
        }
    }
    private final class RcProbe {
        final long started = SystemClock.elapsedRealtime();
        final RcTrace hardware = new RcTrace(), key = new RcTrace();
        KeyManager manager;
        KeyListener listener;
        void start() {
            manager = KeyManager.getInstance();
            if (manager != null) {
                listener = (oldValue, value) -> {
                    if (!(value instanceof Stick)) return;
                    Stick stick = (Stick) value;
                    long time = SystemClock.elapsedRealtime();
                    int x = stick.getHorizontalPosition(), y = stick.getVerticalPosition();
                    main.post(() -> { if (rcProbe == this) key.record(time, x, y); });
                };
                manager.addListener(RemoteControllerKey.create(RemoteControllerKey.RIGHT_STICK_VALUE), listener);
            }
            update("Read-only RC recording. No flight commands.");
            tick();
        }
        void tick() {
            if (rcProbe != this) return;
            if (!groundForProbe()) { finish(false); return; }
            long elapsed = SystemClock.elapsedRealtime() - started;
            if (elapsed >= 8000) { finish(true); return; }
            readiness.setText(elapsed < 4000 ? "Move the right stick sideways once and release it now."
                    : "Leave both sticks centered until the result appears.");
            main.postDelayed(this::tick, 200);
        }
        void finish(boolean complete) {
            if (rcProbe != this) return;
            rcProbe = null;
            if (manager != null && listener != null) manager.removeListener(listener);
            update(complete ? "RC recording complete" : "RC recording canceled");
            long now = SystemClock.elapsedRealtime();
            readiness.setText(complete ? "Hardware callback: " + hardware.describe(now)
                    + "\nRight-stick key: " + key.describe(now) : "Keep the aircraft on the ground with motors OFF for recording.");
        }
    }
    private void arm() {
        if (phase != Phase.IDLE || rcProbe != null) return;
        String block = showReadiness(false);
        if (block != null) { update("Blocked: " + block); return; }
        phase = Phase.CHECKING;
        update("Checking initial Virtual Stick status…");
        main.postDelayed(() -> { if (phase == Phase.CHECKING) release("No initial SDK reply"); }, 2000);
        readMode(mode -> {
            if (phase != Phase.CHECKING) return;
            String laterBlock = showReadiness(false);
            if (laterBlock != null) { release("Blocked: " + laterBlock); return; }
            if (!Boolean.FALSE.equals(mode)) { release("Virtual Stick OFF not confirmed"); return; }
            beginEnable();
        });
    }
    private void beginEnable() {
        phase = Phase.ENABLING;
        enablePending = true;
        update("Requesting Virtual Stick…");
        main.postDelayed(() -> { if (phase == Phase.ENABLING) release("Enable timed out"); }, 2000);
        fc.setVirtualStickModeEnabled(true, error -> main.post(() -> {
            enablePending = false;
            if (phase != Phase.ENABLING) { if (phase == Phase.RELEASING || phase == Phase.UNKNOWN) requestOff(++releaseId, 0); return; }
            if (error != null || !canFly(true)) { release(error == null ? "Flight checks changed" : "DJI enable rejected: " + error.getDescription()); return; }
            readMode(value -> {
                if (phase != Phase.ENABLING) return;
                if (!Boolean.TRUE.equals(value) || !canFly(true) || !fc.isVirtualStickControlModeAvailable()) { release("ON not confirmed or control not available"); return; }
                fc.setRollPitchCoordinateSystem(FlightCoordinateSystem.BODY);
                fc.setRollPitchControlMode(RollPitchControlMode.VELOCITY);
                fc.setVerticalControlMode(VerticalControlMode.VELOCITY);
                fc.setYawControlMode(YawControlMode.ANGULAR_VELOCITY);
                session = SystemClock.elapsedRealtimeNanos(); gate.start(session); swipe.start(session);
                sessionDeadline = SystemClock.elapsedRealtime() + SESSION_MS; nextLease = 0;
                phase = Phase.ACTIVE;
                update(swipes ? "ACTIVE · one horizontal swipe (up/down/left/right)" : "ACTIVE · new index pinch, left/right. Limit: 30 cm/s, 2 seconds.");
                tick();
            });
        }));
    }
    private final BroadcastReceiver frames = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (phase != Phase.ACTIVE || !STATE.equals(i.getAction())) return;
            long now = SystemClock.elapsedRealtimeNanos();
            try {
                if (swipes) swipe.accept(i.getLongExtra("session",0), i.getLongExtra("sent_at_ns",0), now,
                        i.getStringExtra("swipe"), i.getStringExtra("palm"));
                else gate.sample(i.getLongExtra("session",0), i.getLongExtra("sent_at_ns",0), now,
                        i.getStringExtra("gesture"), i.getIntExtra("position",0));
            } catch (RuntimeException invalid) { release("Invalid slider frame"); return; }
            if (!swipes && gate.shouldRelease(now)) release("Pinch released, centered or signal expired");
        }
    };
    private void lease(String cmd) { sendBroadcast(new Intent(ROOT + "." + cmd).setPackage(AIR).putExtra("session", session), PERM); }
    private void tick() {
        if (phase != Phase.ACTIVE) return;
        long ms = SystemClock.elapsedRealtime(), ns = SystemClock.elapsedRealtimeNanos();
        if (!canFly(true) || !fc.isVirtualStickControlModeAvailable() || !modes()) { release("Flight or SDK interlock"); return; }
        if (ms >= sessionDeadline || (swipes ? swipe.finished(ns) : gate.shouldRelease(ns))) { release("Movement or input limit"); return; }
        if (ms >= nextLease) { lease("SLIDER_REQUEST"); nextLease = ms + 1000; }
        // BODY velocity: roll is forward/back; pitch is lateral (DJI SDK 4). No vertical/yaw commands.
        if (commandOutstandingAt == 0) {
            commandOutstandingAt = ms;
            fc.sendVirtualStickFlightControlData(new FlightControlData(swipes ? swipe.lateral(ns) : 0, swipes ? swipe.forward(ns) : gate.speed(ns), 0, 0), error -> main.post(() -> {
                commandOutstandingAt = 0;
                if (error != null && phase == Phase.ACTIVE) release("DJI command rejected: " + error.getDescription());
            }));
        } else if (ms - commandOutstandingAt >= 225) {
            release("DJI command acknowledgment timed out");
            return;
        }
        main.postDelayed(this::tick, 75);
    }
    private boolean modes() {
        return fc.getRollPitchCoordinateSystem() == FlightCoordinateSystem.BODY
                && fc.getRollPitchControlMode() == RollPitchControlMode.VELOCITY
                && fc.getVerticalControlMode() == VerticalControlMode.VELOCITY
                && fc.getYawControlMode() == YawControlMode.ANGULAR_VELOCITY;
    }
    private void release(String why) {
        if (phase == Phase.CHECKING) { phase = Phase.DONE; update(why + ". No enable request was sent."); return; }
        if (phase != Phase.ENABLING && phase != Phase.ACTIVE && phase != Phase.UNKNOWN) return;
        cause = why;
        if (session != 0) { lease("SLIDER_STOP"); session = 0; }
        phase = Phase.RELEASING;
        update(why + ". Requesting Virtual Stick OFF…");
        requestOff(++releaseId, 0);
    }
    private void requestOff(int id, int attempt) {
        if (id != releaseId) return;
        if (attempt >= 5) { phase = Phase.UNKNOWN; update("Virtual Stick OFF not confirmed. No new motion is sent. Use the remote; retry Release to remote if connected."); return; }
        final boolean[] done = {false};
        main.postDelayed(() -> { if (id == releaseId && !done[0]) { done[0] = true; requestOff(id, attempt + 1); } }, 900);
        if (!linked()) return;
        fc.setVirtualStickModeEnabled(false, error -> main.post(() -> {
            if (id != releaseId || done[0] || error != null || !linked()) return;
            readMode(value -> {
                if (id != releaseId || done[0] || !linked() || enablePending || !Boolean.FALSE.equals(value)) return;
                done[0] = true; phase = Phase.DONE;
                update(cause + ". DJI confirmed Virtual Stick OFF. Land with the remote.");
            });
        }));
    }
    private void readMode(java.util.function.Consumer<Boolean> cb) {
        fc.getVirtualStickModeEnabled(new CommonCallbacks.CompletionCallbackWith<Boolean>() {
            @Override public void onSuccess(Boolean value) { main.post(() -> cb.accept(value)); }
            @Override public void onFailure(DJIError error) { main.post(() -> cb.accept(null)); }
        });
    }
}
