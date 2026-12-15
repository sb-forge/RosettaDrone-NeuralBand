package sq.rogue.rosettadrone;

import android.content.*;
import android.os.*;
import android.widget.Button;
import android.widget.TextView;
import androidx.preference.PreferenceManager;
import dji.common.Stick;
import dji.common.error.DJIError;
import dji.common.flightcontroller.*;
import dji.common.flightcontroller.virtualstick.*;
import dji.common.gimbal.Rotation;
import dji.common.gimbal.RotationMode;
import dji.sdk.gimbal.Gimbal;
import dji.common.remotecontroller.HardwareState;
import dji.common.util.CommonCallbacks;
import dji.keysdk.*;
import dji.keysdk.callback.KeyListener;
import dji.sdk.base.BaseProduct;
import dji.sdk.flightcontroller.FlightController;
import dji.sdk.products.Aircraft;
import dji.sdk.remotecontroller.RemoteController;
import dji.sdk.sdkmanager.DJISDKManager;
import java.util.ArrayList;
import java.util.function.Consumer;
import sq.rogue.rosettadrone.gestures.LiveGestureInput;

/** Operates on the existing map/camera screen. DJI authority is acquired only for an accepted gesture. */
final class BandFlightPanel {
    private static final String ROOT="sq.rogue.rosettadrone", STATE=ROOT+".SLIDER_STATE", PERM=ROOT+".permission.WRIST_PREVIEW";
    private static final String AIR="dev.kb896.airgestures.android11";
    private enum Phase { IDLE, CHECK, ENABLE, MOVE, NATIVE_CHECK, NATIVE, RELEASE, UNKNOWN }
    private final MainActivity host;
    private final Button toggle;
    private final TextView label;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final LiveGestureInput input=new LiveGestureInput();
    private final BandRcHandoff rcHandoff=new BandRcHandoff();
    private final BandTakeoffGesture.Arm takeoff=new BandTakeoffGesture.Arm();
    private final Button takeoffButton;
    private final TakeoffRelayWait takeoffRelay=new TakeoffRelayWait();
    private BandTakeoffGesture pendingTakeoff=BandTakeoffGesture.OFF;
    private final BandFlightAction actionGate=new BandFlightAction();
    private BandFlightAction.Kind nativeAction;
    private long nativeAt, nativeDeadline;
    private boolean nativeAccepted, nativeRejected, waitingForConfirmation;
    private final ArrayList<KeyListener> listeners=new ArrayList<>();
    private Phase phase=Phase.IDLE;
    private KeyManager keys;
    private Aircraft aircraft;
    private FlightController fc;
    private RemoteController rc;
    private FlightControllerState flight;
    private long flightAt, lease, gestureLease, nextLease, commandAt;
    private volatile long eventLease;
    private int serial;
    private boolean armed, receiver, leftKnown, rightKnown, leftOk, rightOk, enablePending, sending;
    private String ending;
    private long cameraRequest;
    private boolean cameraPending;
    private boolean confirmUnlock, gpsPositionBeforeMode;
    private BandStartupAction displayedStartup=BandStartupAction.ENABLE;
    private Runnable pendingReturn;
    private long returnDeadline;

    BandFlightPanel(MainActivity host,Button toggle,TextView label,Button takeoffButton) {
        this.host=host; this.toggle=toggle; this.label=label; this.takeoffButton=takeoffButton;
        takeoffButton.setOnClickListener(v -> armTakeoff());
        toggle.setOnClickListener(v -> {
            if (armed || phase!=Phase.IDLE) disable("Gestures switched off");
            else enable(displayedStartup);
        });
        update("Band off · RC control");
    }
    void safetyChanged(boolean locked) {
        if (locked) disable("Safety lock enabled");
        else refreshToggle();
    }
    void telemetry(FlightControllerState state) {
        long at=SystemClock.elapsedRealtime();
        main.post(() -> { if(at>=flightAt) {flight=state; flightAt=at;
            if (state!=null && DebugJournal.enabled()) DebugJournal.flight("mode="+state.getFlightMode()+" airborne="+state.isFlying()+" motors="+state.areMotorsOn());
            if (!armed && phase==Phase.IDLE) refreshToggle();
        } });
    }
    void hardware(HardwareState h) {
        long active=eventLease;
        if(active==0) return;
        Stick l=h.getLeftStick(), r=h.getRightStick();
        boolean pressed=(h.getPauseButton()!=null && h.getPauseButton().isClicked()) || (h.getGoHomeButton()!=null && h.getGoHomeButton().isClicked());
        Boolean ln=l==null?null:neutral(l), rn=r==null?null:neutral(r);
        main.post(() -> { if(active!=lease || !armed) return; if (ln!=null) stick(false,ln); if (rn!=null) stick(true,rn); if(pressed) disable("RC button"); });
    }
    private boolean neutral(Stick s) { return Math.abs(s.getHorizontalPosition())<95 && Math.abs(s.getVerticalPosition())<95; }
    private void update(String s) {
        label.setText(armed && flight!=null && flight.isLowerThanBatteryWarningThreshold()
                && !flight.isLowerThanSeriousBatteryWarningThreshold() ? s+" · Low battery" : s);
        refreshToggle();
        toggle.setEnabled(phase!=Phase.RELEASE || armed);
        updateTakeoffButton();
    }
    private boolean canCombineTakeoff() {
        return flight!=null && SystemClock.elapsedRealtime()-flightAt<500
                && !flight.isFlying() && !flight.areMotorsOn() && selectedTakeoff()!=BandTakeoffGesture.OFF;
    }
    private void refreshToggle() {
        displayedStartup=BandStartupAction.forState(host.bandSafetyLocked(),confirmUnlock,canCombineTakeoff());
        String title=phase==Phase.UNKNOWN ? "Retry band release" : (armed || phase!=Phase.IDLE) ? "Turn band off" : displayedStartup.label;
        if (!title.contentEquals(toggle.getText())) toggle.setText(title);
    }
    private BandTakeoffGesture selectedTakeoff() {
        return BandTakeoffGesture.from(PreferenceManager.getDefaultSharedPreferences(host)
                .getString(BandTakeoffGesture.PREFERENCE,null));
    }
    private void updateTakeoffButton() {
        boolean show=armed && phase==Phase.IDLE && !rcHandoff.paused() && selectedTakeoff()!=BandTakeoffGesture.OFF
                && (takeoff.active() || takeoffRelay.waiting() || (flight!=null && !flight.isFlying() && !flight.areMotorsOn()));
        int visibility=show ? android.view.View.VISIBLE : android.view.View.GONE;
        if (takeoffButton.getVisibility()!=visibility) takeoffButton.setVisibility(visibility);
        String title=(takeoff.active() || takeoffRelay.waiting()) ? "Cancel takeoff arming" : "Arm gesture takeoff";
        if (!title.contentEquals(takeoffButton.getText())) takeoffButton.setText(title);
    }
    private void armTakeoff() {
        if (takeoff.active() || takeoffRelay.waiting()) {cancelTakeoff("cancelled on screen");return;}
        String block=prepareTakeoff();
        if (block!=null) showNativeResult("Band takeoff arm blocked · "+block);
    }
    private String prepareTakeoff() {
        BandTakeoffGesture choice=selectedTakeoff();
        if (phase!=Phase.IDLE || rcHandoff.paused() || choice==BandTakeoffGesture.OFF) return "Band not ready to arm";
        String block=nativeBlock(BandFlightAction.Kind.TAKEOFF);
        if (block!=null) return block;
        long now=SystemClock.elapsedRealtimeNanos();
        actionGate.clear();
        beginGestureLease(now);
        pendingTakeoff=choice;
        takeoffRelay.start(gestureLease,now);
        signal("SLIDER_REQUEST",gestureLease);
        nextLease=SystemClock.elapsedRealtime()+1000;
        DebugJournal.event("Band takeoff · waiting for Air Gestures acknowledgment");
        update("Waiting for Air Gestures · do not gesture yet");
        return null;
    }
    private void confirmTakeoffRelay(long id,long sent,long now) {
        if (!takeoffRelay.accept(id,sent,now)) return;
        BandTakeoffGesture choice=pendingTakeoff;
        pendingTakeoff=BandTakeoffGesture.OFF;
        String block=nativeBlock(BandFlightAction.Kind.TAKEOFF);
        if (phase!=Phase.IDLE || block!=null || selectedTakeoff()!=choice) {
            showNativeResult("Band takeoff arm blocked · "+(block!=null ? block : "state changed"));return;
        }
        if (!takeoff.arm(choice,now)) return;
        DebugJournal.event("Band takeoff armed · "+choice.label);
        update("Clear area · "+choice.label+" once within 10 s to take off");
    }
    private void cancelTakeoff(String why) {
        if (!takeoff.active() && !takeoffRelay.waiting()) return;
        takeoffRelay.clear();
        pendingTakeoff=BandTakeoffGesture.OFF;
        takeoff.clear();
        showNativeResult("Band on · takeoff disarmed · "+why);
    }
    private void enable(BandStartupAction startup) {
        if (startup.armsTakeoff && !canCombineTakeoff()) {update("Band off · waiting for fresh ground state");return;}
        String context=host.bandContextBlock();
        if (!host.hasWindowFocus() || context!=null) {
            confirmUnlock=false;
            update(context!=null ? context : "Return to the flight screen"); return;
        }
        BaseProduct p=DJISDKManager.getInstance().getProduct();
        if (!(p instanceof Aircraft) || !p.isConnected()) { update("Band requires a connected DJI aircraft"); return; }
        aircraft=(Aircraft)p; fc=aircraft.getFlightController(); rc=aircraft.getRemoteController();
        keys=KeyManager.getInstance();
        if(!linked() || keys==null) {update("Band requires DJI and RC connection"); return;}
        boolean wasLocked=host.bandSafetyLocked();
        if (wasLocked && !startup.unlocksSafety) {
            confirmUnlock=true;
            update("Confirm to open Rosetta Safety and enable band control.");
            return;
        }
        confirmUnlock=false;
        if (wasLocked) host.unlockSafetyForBand();
        leftKnown=rightKnown=leftOk=rightOk=false;
        long id=SystemClock.elapsedRealtimeNanos();
        lease=id; eventLease=id; armed=true;
        rcHandoff.clear(); beginGestureLease(id);
        observe(RemoteControllerKey.LEFT_STICK_VALUE,0,id);
        observe(RemoteControllerKey.RIGHT_STICK_VALUE,1,id);
        observe(RemoteControllerKey.PAUSE_BUTTON,2,id);
        observe(RemoteControllerKey.GO_HOME_BUTTON,2,id);
        IntentFilter filter=new IntentFilter(STATE);
        if(Build.VERSION.SDK_INT>=33) host.registerReceiver(frames,filter,PERM,null,Context.RECEIVER_EXPORTED);
        else host.registerReceiver(frames,filter,PERM,null);
        receiver=true;
        if (startup.armsTakeoff) {
            String block=prepareTakeoff();
            if (block!=null) {
                disable(block);
                if (wasLocked) host.lockSafetyAfterBandStartup();
                update("Band off · takeoff arm blocked · "+block);
                return;
            }
        } else update("Band on · use Arm gesture takeoff on the ground");
        heartbeat(id);
    }
    private void observe(String name,int which,long id) {
        DJIKey k=RemoteControllerKey.create(name);
        KeyListener listener=(o,v) -> {
            Boolean ok=v instanceof Stick && which<2 ? neutral((Stick)v) : null;
            boolean pressed=v instanceof HardwareState.Button && which==2 && ((HardwareState.Button)v).isClicked();
            main.post(() -> { if(!armed || id!=lease) return; if(ok!=null) stick(which==1,ok); if(pressed) disable("RC button"); });
        };
        keys.addListener(k,listener); listeners.add(listener);
        Object initial=keys.getValue(k);
        // Cache initializes axes; it is not taken as proof of the RC-aircraft link.
        if(initial instanceof Stick && which<2) {
            boolean ok=neutral((Stick)initial);
            if(which==1){rightKnown=true;rightOk=ok;} else {leftKnown=true;leftOk=ok;}
        }
    }
    private void beginGestureLease(long id) {
        gestureLease=id; nextLease=0;
        input.start(id, PreferenceManager.getDefaultSharedPreferences(host).getString(LiveGestureInput.PROFILE_KEY,null));
    }
    private void stick(boolean right,boolean ok) {
        if(right) {rightKnown=true;rightOk=ok;} else {leftKnown=true;leftOk=ok;}
        if (ok || !rcHandoff.pause()) return;
        DebugJournal.event("Band paused · RC stick · phase="+phase);
        cancelTakeoff("RC stick input");
        signal("SLIDER_STOP",gestureLease);
        actionGate.clear(); input.discard();
        if (phase==Phase.ENABLE || phase==Phase.MOVE) release("RC stick input");
        else if (phase==Phase.CHECK || phase==Phase.NATIVE_CHECK) endCheck("RC stick input");
        else if (phase==Phase.NATIVE) update("RC input · DJI action may continue");
        else if (phase==Phase.IDLE) update("RC control · waiting for centered sticks");
    }
    private boolean linked() {
        return aircraft!=null && DJISDKManager.getInstance().getProduct()==aircraft && aircraft.isConnected()
                && fc!=null && fc.isConnected() && rc!=null && rc.isConnected();
    }
    private boolean gpsPositionMode(FlightMode mode) {
        return mode==FlightMode.GPS_ATTI || mode==FlightMode.HOVER || mode==FlightMode.GPS_BLAKE;
    }
    private String flightBlock(boolean inMode) {
        if(!armed) return "Band is off";
        if(!host.hasWindowFocus()) return "Flight screen lost focus";
        String context=host.bandContextBlock();
        if(context!=null) return context;
        if(host.bandSafetyLocked()) return "Rosetta Safety is locked";
        if(!linked()) return "Aircraft or RC disconnected";
        if(flight==null || SystemClock.elapsedRealtime()-flightAt>=500) return "Waiting for fresh DJI telemetry";
        if(!flight.isFlying() || !flight.areMotorsOn()) return "Take off before moving";
        if(!leftKnown || !rightKnown) return "Waiting for RC stick positions";
        if(!leftOk || !rightOk) return "RC stick active";
        if(flight.isFailsafeEnabled()) return "DJI failsafe active";
        FlightMode m=flight.getFlightMode();
        BatteryThresholdBehavior battery=flight.getBatteryThresholdBehavior();
        if(flight.isLowerThanSeriousBatteryWarningThreshold() || battery==BatteryThresholdBehavior.LAND_IMMEDIATELY) return "Critical battery · use RC";
        if(flight.isGoingHome() || m==FlightMode.GO_HOME || battery==BatteryThresholdBehavior.GO_HOME) return "DJI return-to-home active or requested";
        if(flight.isLandingConfirmationNeeded() || m==FlightMode.AUTO_LANDING || m==FlightMode.ATTI_LANDING
                || m==FlightMode.CONFIRM_LANDING || m==FlightMode.MOTOR_STOP_LANDING) return "DJI landing active";
        String mode=m==null ? "UNKNOWN" : m.name();
        GPSSignalLevel gps=flight.getGPSSignalLevel();
        boolean enoughForHover=gps!=null && gps!=GPSSignalLevel.NONE && gps.ordinal()>=GPSSignalLevel.LEVEL_3.ordinal();
        return BandPositionPolicy.block(mode, flight.isVisionPositioningSensorBeingUsed(), inMode,
                gpsPositionBeforeMode && enoughForHover);
    }
    private void heartbeat(long id) {
        if(!armed || id!=lease) return;
        if(!linked() || !host.hasWindowFocus() || !host.bandAllowed()) {disable("Connection or screen unavailable");return;}
        long now=SystemClock.elapsedRealtime();
        long nowNs=SystemClock.elapsedRealtimeNanos();
        actionGate.expire(nowNs);
        if (takeoff.active() || takeoffRelay.waiting()) {
            String block=nativeBlock(BandFlightAction.Kind.TAKEOFF);
            if (block!=null || phase!=Phase.IDLE) cancelTakeoff(block!=null ? block : "state changed");
            else if (takeoffRelay.expired(nowNs)) cancelTakeoff("Air Gestures not ready · no acknowledgment");
            else if (takeoff.expired(nowNs)) cancelTakeoff("no matching gesture within 10 s");
        }
        updateTakeoffButton();
        if (phase==Phase.NATIVE) monitorNative(now);
        if (!armed || id!=lease) return;
        boolean fresh=flight!=null && now-flightAt<500 && !flight.isFailsafeEnabled();
        if (rcHandoff.resumeIfReady(phase==Phase.IDLE,leftKnown && rightKnown && leftOk && rightOk,fresh)) {
            // v15 rejects a held pinch whose original press predates the new lease.
            beginGestureLease(SystemClock.elapsedRealtimeNanos());
            DebugJournal.event("Band ready after RC · fresh gesture required");
            update("Band on · ready for a new gesture");
        }
        if(!rcHandoff.paused() && now>=nextLease) { signal("SLIDER_REQUEST",gestureLease); nextLease=now+1000; }
        main.postDelayed(() -> heartbeat(id),150);
    }
    private void signal(String action,long id) {
        Intent msg=new Intent(ROOT+"."+action).setPackage(AIR).putExtra("session",id);
        if (takeoffRelay.waiting() && "SLIDER_REQUEST".equals(action)) msg.putExtra("request_ack",true);
        host.sendBroadcast(msg,PERM);
    }
    private final BroadcastReceiver frames=new BroadcastReceiver() {
        @Override public void onReceive(Context c,Intent i) {
            if(!armed || rcHandoff.paused() || !STATE.equals(i.getAction())) return;
            final long now=SystemClock.elapsedRealtimeNanos();
            if (i.getBooleanExtra("relay_ack",false)) {
                confirmTakeoffRelay(i.getLongExtra("session",0),i.getLongExtra("sent_at_ns",0),now);
                return;
            }
            String block=phase==Phase.IDLE ? flightBlock(false) : null;
            boolean start=phase==Phase.IDLE && block==null;
            input.pending(now);
            try {
                long frameLease=i.getLongExtra("session",0), sent=i.getLongExtra("sent_at_ns",0);
                String swipe=i.getStringExtra("swipe"), palm=i.getStringExtra("palm"), discrete=i.getStringExtra("discrete");
                BandTakeoffGesture got=BandTakeoffGesture.received(discrete,swipe);
                boolean takeoffActive=takeoff.active();
                BandLandingGesture selected=selectedLanding();
                boolean landMatch=selected.matches(discrete,swipe,palm,got);
                if (DebugJournal.enabled() && (discrete!=null || swipe!=null)
                        && (takeoffActive || takeoffRelay.waiting() || landMatch || swipe!=null || got==BandTakeoffGesture.INDEX_DOUBLE)) {
                    LiveGestureInput.Rejection rejection=input.rejection(frameLease,sent,now);
                    DebugJournal.event("Band gesture arrived · "+(landMatch ? selected.label : got.label)
                            +" · takeoff armed="+takeoffActive
                            +" · landing matches="+landMatch+" · phase="+phase+" · session check="
                            +(rejection==null ? "accepted" : rejection));
                }
                if (takeoffRelay.waiting()) return; // Early frames never arm, move, or dispatch commands.
                if (takeoffActive) {
                    if (input.consume(frameLease,sent,now) && (discrete!=null || swipe!=null)) {
                        DebugJournal.event("Band takeoff frame · "+(got==BandTakeoffGesture.OFF ? "unmatched" : got.label));
                        if (takeoff.consume(got,sent,now)) {
                            String reason=nativeBlock(BandFlightAction.Kind.TAKEOFF);
                            if (reason!=null) showNativeResult("Band takeoff blocked · "+reason);
                            else requestNative(BandFlightAction.Kind.TAKEOFF,false);
                        }
                    }
                    return;
                }
                BandLandingGesture landing=selected;
                if (flight!=null && landing.reservesFrame(flight.isFlying(),flight.isLandingConfirmationNeeded())
                        && landMatch) {
                    if (input.consume(frameLease,sent,now)) {
                        DebugJournal.event("Band landing gesture · "+landing.label+" · phase="+phase);
                        nativeGesture(landing,sent);
                    }
                    return;
                }
                if (got==BandTakeoffGesture.INDEX_DOUBLE && input.consume(frameLease,sent,now)) {
                    DebugJournal.event("Band index double tap received outside takeoff arm window");
                    if (phase==Phase.IDLE && flight!=null && !flight.isFlying() && !flight.areMotorsOn()
                            && selectedTakeoff()==got) update("Band on · tap Arm gesture takeoff first");
                    return;
                }
                if (i.hasExtra("discrete")) {
                    float pitch=input.cameraPitch(i.getLongExtra("session",0),i.getLongExtra("sent_at_ns",0),now,
                            i.getStringExtra("discrete"),phase==Phase.IDLE && host.hasWindowFocus() && host.bandAllowed()
                                    && linked() && !cameraPending);
                    if (pitch!=0) rotateCamera(pitch);
                    return;
                }
                input.accept(i.getLongExtra("session",0),i.getLongExtra("sent_at_ns",0),now,i.getStringExtra("swipe"),
                        i.getStringExtra("gesture"),i.getStringExtra("palm"),i.getIntExtra("position",0),start);
            } catch(RuntimeException e) {disable("Invalid gesture frame");return;}
            LiveGestureInput.Output o=input.pending(now);
            if(start && o!=null) {actionGate.clear();acquire();}
            else if(block!=null && (i.hasExtra("swipe") || i.hasExtra("gesture"))) update("Band on · "+block);
        }
    };
    private boolean landingMode() {
        FlightMode m=flight.getFlightMode();
        return m==FlightMode.AUTO_LANDING || m==FlightMode.ATTI_LANDING
                || m==FlightMode.CONFIRM_LANDING || m==FlightMode.MOTOR_STOP_LANDING;
    }
    private String nativeBlock(BandFlightAction.Kind action) { return nativeBlock(action,false); }
    private String nativeBlock(BandFlightAction.Kind action, boolean ownLanding) {
        if (!armed || !host.hasWindowFocus() || !host.bandAllowed() || !linked()) return "Flight screen or connection unavailable";
        if (flight==null || SystemClock.elapsedRealtime()-flightAt>=500 || flight.getFlightMode()==null
                || "UNKNOWN".equals(flight.getFlightMode().name())) return "Waiting for fresh DJI flight state";
        if (!leftKnown || !rightKnown || !leftOk || !rightOk) return "RC sticks must be centered";
        boolean failsafeEnabled=flight.isFailsafeEnabled(), goingHome=flight.isGoingHome();
        FlightMode mode=flight.getFlightMode();
        BatteryThresholdBehavior battery=flight.getBatteryThresholdBehavior();
        boolean goHomeMode=mode==FlightMode.GO_HOME, batteryGoHome=battery==BatteryThresholdBehavior.GO_HOME;
        boolean ignoreGoingHome=BandNativeBlockDetails.isOwnTouchdownConfirmation(action,
                ownLanding && nativeAction==BandFlightAction.Kind.LAND && nativeAccepted && flightAt>nativeAt
                        && SystemClock.elapsedRealtime()<nativeDeadline,
                mode==FlightMode.AUTO_LANDING || mode==FlightMode.CONFIRM_LANDING,
                flight.isLandingConfirmationNeeded());
        String djiBlock=BandNativeBlockDetails.describe(failsafeEnabled,goingHome && !ignoreGoingHome,goHomeMode,batteryGoHome);
        if (djiBlock!=null) {
            DebugJournal.event("Band DJI guard blocked · "+action+" · failsafeEnabled="+failsafeEnabled
                    +" · goingHome="+goingHome+" · flightMode="+mode+" · goHomeMode="+goHomeMode
                    +" · batteryThresholdBehavior="+battery+" · batteryGoHome="+batteryGoHome
                    +" · landingConfirmationNeeded="+flight.isLandingConfirmationNeeded()
                    +" · goingHomeFlagIgnoredForOwnTouchdown="+ignoreGoingHome);
            return djiBlock;
        }
        switch (action) {
            case TAKEOFF:
                if (flight.isFlying() || flight.areMotorsOn() || flight.getFlightMode().name().contains("TAKEOFF") || landingMode())
                    return "Takeoff requires idle aircraft on the ground";
                if (flight.isLowerThanBatteryWarningThreshold() || flight.isLowerThanSeriousBatteryWarningThreshold()
                        || flight.getBatteryThresholdBehavior()==BatteryThresholdBehavior.LAND_IMMEDIATELY) return "Battery too low for takeoff";
                return null;
            case LAND:
                if (!flight.isFlying() || !flight.areMotorsOn() || landingMode() || flight.isLandingConfirmationNeeded()
                        || flight.getFlightMode().name().contains("TAKEOFF")) return "Aircraft not ready to start landing";
                return null;
            case CONFIRM_LAND:
                return flight.areMotorsOn() && flight.isLandingConfirmationNeeded() ? null : "DJI is not asking for landing confirmation";
            default: return "Unsupported action";
        }
    }
    private BandLandingGesture selectedLanding() {
        return BandLandingGesture.from(PreferenceManager.getDefaultSharedPreferences(host)
                .getString(BandLandingGesture.PREFERENCE,null));
    }
    private void nativeGesture(BandLandingGesture landing,long sent) {
        BandFlightAction.Kind action=BandFlightAction.resolve(BandFlightAction.Kind.LAND,
                flight!=null && flight.isLandingConfirmationNeeded());
        boolean ownLanding=phase==Phase.NATIVE && nativeAction==BandFlightAction.Kind.LAND;
        if (phase!=Phase.IDLE && !(ownLanding && action==BandFlightAction.Kind.CONFIRM_LAND)) {
            DebugJournal.event("Band landing blocked · phase="+phase);return;
        }
        String block=nativeBlock(action,ownLanding);
        if (block!=null) {DebugJournal.event("Band action blocked: "+block);actionGate.clear();update("Band · "+block);return;}
        switch (actionGate.accept(action,landing,sent)) {
            case PROMPT:
                DebugJournal.event("Band landing · first gesture accepted · "+action);
                update(action==BandFlightAction.Kind.LAND ? "Clear landing area · repeat "+landing.label+" within 4 s"
                        : "DJI requests touchdown confirmation · check surface, then repeat "+landing.label+" within 4 s");
                return;
            case WAIT: DebugJournal.event("Band landing · repeat too soon · "+action);return;
            default: DebugJournal.event("Band landing · repeat accepted · "+action);break;
        }
        requestNative(action,ownLanding);
    }
    private void showNativeResult(String detail) {
        DebugJournal.event(detail);
        update(detail);
    }
    private void requestNative(BandFlightAction.Kind action, boolean ownLanding) {
        if (!ownLanding && !host.claimBandFlight()) {showNativeResult("Band · another flight control is active");return;}
        input.discard();
        int id=++serial;
        phase=Phase.NATIVE_CHECK;
        DebugJournal.event("Band DJI mode check started · "+action);
        update("Band · checking Virtual Stick before "+(action==BandFlightAction.Kind.TAKEOFF ? "takeoff" : "landing"));
        main.postDelayed(() -> {if (id==serial && phase==Phase.NATIVE_CHECK) endCheck("DJI mode check timed out · no request sent");},750);
        readMode(value -> {
            if (id!=serial || phase!=Phase.NATIVE_CHECK) return;
            DebugJournal.event("Band DJI mode check result · "+action+" · Virtual Stick="+value);
            String recheck=nativeBlock(action,ownLanding);
            if (!Boolean.FALSE.equals(value) || recheck!=null) {
                endCheck(recheck!=null ? recheck : "Virtual Stick not confirmed OFF · no request sent");return;
            }
            nativeAction=action;
            phase=Phase.NATIVE;
            nativeAt=SystemClock.elapsedRealtime();
            nativeDeadline=nativeAt+(action==BandFlightAction.Kind.TAKEOFF ? 15000 : 60000);
            nativeAccepted=nativeRejected=waitingForConfirmation=false;
            DebugJournal.event("Band DJI command sent · "+action);
            update(action==BandFlightAction.Kind.TAKEOFF ? "Band · takeoff requested" : "Band · landing requested");
            CommonCallbacks.CompletionCallback cb=error -> main.post(() -> {
                DebugJournal.event("Band DJI callback · "+action+" · "+(error==null ? "success" : error.getDescription()));
                if (id!=serial || phase!=Phase.NATIVE) return;
                nativeAccepted=error==null;
                if (error!=null) {
                    nativeRejected=true;
                    update("Band · DJI reported: "+error.getDescription()+" · checking flight state; no retry");
                }
            });
            switch (action) {
                case TAKEOFF: fc.startTakeoff(cb); break;
                case LAND: fc.startLanding(cb); break;
                case CONFIRM_LAND: fc.confirmLanding(cb); break;
            }
        });
    }
    private void monitorNative(long now) {
        if (flight==null || now-flightAt>=500 || now>=nativeDeadline) {
            disable("DJI action state not confirmed · check aircraft and RC");return;
        }
        if (flightAt<=nativeAt) return;
        if (nativeAction==BandFlightAction.Kind.TAKEOFF) {
            FlightMode mode=flight.getFlightMode();
            if (now-nativeAt>=1000 && flight.isFlying() && flight.areMotorsOn() && mode!=null
                    && BandPositionPolicy.block(mode.name(),flight.isVisionPositioningSensorBeingUsed(),false,false)==null) {
                endCheck("DJI reports airborne · movement ready");return;
            }
        } else {
            if (!flight.isFlying() && !flight.areMotorsOn()) {endCheck("DJI reports landed · motors off");return;}
            if (flight.isLandingConfirmationNeeded() && nativeAction==BandFlightAction.Kind.LAND && !waitingForConfirmation) {
                waitingForConfirmation=true;
                BandLandingGesture landing=selectedLanding();
                update(landing==BandLandingGesture.OFF ? "DJI requests touchdown confirmation · use RC"
                        : "DJI requests touchdown confirmation · check surface, then do "+landing.label+" twice");
            }
        }
        if (nativeRejected && now-nativeAt>=4000 && !landingMode()) disable("DJI action not confirmed · check aircraft and RC");
    }
    private void rotateCamera(float pitch) {
        Gimbal gimbal=aircraft.getGimbal();
        if (gimbal==null || !gimbal.isConnected()) {update("Band on · DJI gimbal unavailable");return;}
        long request=++cameraRequest, owner=gestureLease;
        cameraPending=true;
        main.postDelayed(() -> {if (cameraRequest==request) {cameraPending=false;cameraRequest++;}},2000);
        gimbal.rotate(new Rotation.Builder().mode(RotationMode.RELATIVE_ANGLE).pitch(pitch).time(.5).build(),
                error -> main.post(() -> {
                    if (cameraRequest!=request) return;
                    cameraPending=false;
                    if (armed && !rcHandoff.paused() && gestureLease==owner && phase==Phase.IDLE)
                        update(error==null ? "Band on · camera tilt requested" : "Band on · DJI rejected camera tilt");
                }));
    }
    private void acquire() {
        if(!host.claimBandFlight()) {input.discard();update("Band on · another flight control is active");return;}
        int id=++serial;
        phase=Phase.CHECK; update("Band · checking Virtual Stick");
        main.postDelayed(() -> {if(id==serial && phase==Phase.CHECK) disable("DJI mode check timed out");},750);
        readMode(value -> {
            if(id!=serial || phase!=Phase.CHECK) return;
            if(!Boolean.FALSE.equals(value)) {disable("Virtual Stick not confirmed OFF");return;}
            String block=flightBlock(false);
            if(block!=null) {endCheck(block);return;}
            if(input.pending(SystemClock.elapsedRealtimeNanos())==null) {endCheck("Gesture expired before activation");return;}
            gpsPositionBeforeMode=gpsPositionMode(flight.getFlightMode());
            phase=Phase.ENABLE; enablePending=true;
            main.postDelayed(() -> {if(id==serial && phase==Phase.ENABLE) disable("DJI enable timed out");},1000);
            fc.setVirtualStickModeEnabled(true,error -> main.post(() -> {
                enablePending=false;
                if(id!=serial || phase!=Phase.ENABLE) { if(phase==Phase.RELEASE || phase==Phase.UNKNOWN) releaseMode(++serial,0); return; }
                if(error!=null) {disable("DJI rejected band control");return;}
                readMode(on -> {
                    if(id!=serial || phase!=Phase.ENABLE) return;
                    if(!Boolean.TRUE.equals(on)) {disable("DJI did not confirm Virtual Stick ON");return;}
                    String activeBlock=flightBlock(true);
                    if(activeBlock!=null) {disable(activeBlock);return;}
                    if(!fc.isVirtualStickControlModeAvailable()) {disable("DJI Virtual Stick unavailable");return;}
                    if(input.pending(SystemClock.elapsedRealtimeNanos())==null){release("Gesture expired before activation");return;}
                    fc.setRollPitchCoordinateSystem(FlightCoordinateSystem.BODY);
                    fc.setRollPitchControlMode(RollPitchControlMode.VELOCITY);
                    fc.setVerticalControlMode(VerticalControlMode.VELOCITY);
                    fc.setYawControlMode(YawControlMode.ANGULAR_VELOCITY);
                    input.begin(SystemClock.elapsedRealtimeNanos());
                    phase=Phase.MOVE; sending=false;
                    tick(id);
                });
            }));
        });
    }
    private void tick(int id) {
        if(id!=serial || phase!=Phase.MOVE) return;
        String block=flightBlock(true);
        if ("DJI landing active".equals(block)) {release(block);return;}
        if(block!=null) {disable(block);return;}
        if(!fc.isVirtualStickControlModeAvailable()) {disable("DJI Virtual Stick unavailable");return;}
        if(fc.getRollPitchCoordinateSystem()!=FlightCoordinateSystem.BODY || fc.getRollPitchControlMode()!=RollPitchControlMode.VELOCITY
                || fc.getVerticalControlMode()!=VerticalControlMode.VELOCITY || fc.getYawControlMode()!=YawControlMode.ANGULAR_VELOCITY) {disable("DJI Virtual Stick settings changed");return;}
        LiveGestureInput.Output o=input.pending(SystemClock.elapsedRealtimeNanos());
        if(o==null) {release("Gesture finished");return;}

        long now=SystemClock.elapsedRealtime();
        if(!sending) {
            sending=true; commandAt=now; update("Band · "+o.label);
            fc.sendVirtualStickFlightControlData(new FlightControlData(o.lateral,o.forward,o.yaw,o.vertical),error -> main.post(() -> {
                if(id!=serial || phase!=Phase.MOVE) return;
                sending=false;
                if(error!=null) disable("DJI rejected band movement");
            }));
        } else if(now-commandAt>=225) {disable("DJI movement reply timed out");return;}
        main.postDelayed(() -> tick(id),75);
    }
    void afterRelease(Runnable action) {
        disable("Return-to-home selected");
        if (phase==Phase.IDLE && !MainActivity.bandControlsAircraft()) action.run();
        else if (phase==Phase.RELEASE) { pendingReturn=action; returnDeadline=SystemClock.elapsedRealtime()+2500; }
    }
    void disable(String why) {
        pendingReturn=null; confirmUnlock=false; actionGate.clear(); rcHandoff.clear();
        cancelTakeoff(why);
        if (armed) DebugJournal.event("Band off · "+why);
        if (armed) {
            long id=gestureLease; armed=false; lease=eventLease=gestureLease=0;
            if(receiver) {host.unregisterReceiver(frames);receiver=false;}
            signal("SLIDER_STOP",id);
            if(keys!=null) for(KeyListener l:listeners) keys.removeListener(l);
            listeners.clear(); keys=null;
        }
        input.discard();
        if(phase==Phase.NATIVE) endCheck(why+" · DJI action may continue");
        else if(phase==Phase.CHECK || phase==Phase.NATIVE_CHECK) endCheck(why);
        else if(phase==Phase.ENABLE || phase==Phase.MOVE || phase==Phase.UNKNOWN) release(why);
        else if(phase==Phase.IDLE) update("Band off · "+why);
        else update("Band off · releasing to RC…");
    }
    private void endCheck(String why) {
        ++serial; phase=Phase.IDLE; actionGate.clear(); input.discard();
        DebugJournal.event("Band DJI action/check finished · "+why); host.freeBandFlight();
        update(rcHandoff.paused() ? "RC control · "+why : (armed?"Band on · ":"Band off · ")+why);
    }
    private void release(String why) {
        ending=why; input.discard(); phase=Phase.RELEASE;
        update(why+" · releasing to RC…");
        releaseMode(++serial,0);
    }
    private void releaseMode(int id,int attempt) {
        if(id!=serial) return;
        if(attempt>=5) {
            phase=Phase.UNKNOWN; disableInputOnly(); update("Virtual Stick OFF not confirmed · no band commands"); return;
        }
        phase=Phase.RELEASE;
        boolean[] settled={false};
        main.postDelayed(() -> {if(id==serial && !settled[0]) {settled[0]=true;releaseMode(id,attempt+1);}},900);
        // RC may be disconnected: still try releasing through the same aircraft if reachable.
        if (fc==null || !fc.isConnected() || DJISDKManager.getInstance().getProduct()!=aircraft) return;
        fc.setVirtualStickModeEnabled(false,error -> main.post(() -> {
            if(id!=serial || settled[0] || error!=null) return;
            readMode(value -> {
                if(id!=serial || settled[0] || enablePending || !Boolean.FALSE.equals(value)) return;
                settled[0]=true; phase=Phase.IDLE; host.freeBandFlight();
                update(rcHandoff.paused() ? "RC control · waiting for centered sticks"
                        : (armed?"Band on · ":"Band off · ")+ending+" · DJI OFF");
                Runnable action=pendingReturn; pendingReturn=null;
                if (action!=null && host.hasWindowFocus() && linked() && SystemClock.elapsedRealtime()<returnDeadline) action.run();
            });
        }));
    }
    private void disableInputOnly() {
        Phase previous=phase;
        phase=Phase.RELEASE;
        disable("Band disabled");
        phase=previous;
    }
    private void readMode(Consumer<Boolean> cb) {
        fc.getVirtualStickModeEnabled(new CommonCallbacks.CompletionCallbackWith<Boolean>() {
            @Override public void onSuccess(Boolean v) {main.post(() -> cb.accept(v));}
            @Override public void onFailure(DJIError e) {main.post(() -> cb.accept(null));}
        });
    }
}
