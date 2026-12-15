package sq.rogue.rosettadrone;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.*;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import dji.common.error.DJIError;
import dji.common.flightcontroller.FlightControllerState;
import dji.common.product.Model;
import dji.common.util.CommonCallbacks;
import dji.sdk.base.BaseProduct;
import dji.sdk.flightcontroller.FlightController;
import dji.sdk.products.Aircraft;
import dji.sdk.sdkmanager.DJISDKManager;

/** A local, opt-in ground motor check. Never enables Virtual Stick or sends takeoff or stick inputs. */
final class DjiMotorBench {
    static final long STOP_AFTER_MS = 8500;
    private final Activity host;
    private final Handler main = new Handler(Looper.getMainLooper());
    private AlertDialog dialog;
    private Aircraft aircraft;
    private FlightController controller;
    private boolean foreground;
    private boolean pending;
    private long gestureLease, gestureDeadline;
    private static final String PREFIX = "sq.rogue.rosettadrone.", PERM = PREFIX + "permission.WRIST_PREVIEW";
    private final BroadcastReceiver frames = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (!(PREFIX+"SLIDER_STATE").equals(i.getAction()) || !visible() || !sameAircraft()) return;
            try {
                if (!DjiMotorBenchGuard.matchesGesture(gestureLease,gestureDeadline,i.getLongExtra("session",0),
                        i.getLongExtra("sent_at_ns",0),SystemClock.elapsedRealtimeNanos(),i.getStringExtra("discrete"))) return;
            } catch (RuntimeException invalid) { disarm(); return; }
            disarm();
            requestStart();
        }
    };
    private boolean attempted;
    private boolean observedOn;
    private boolean terminalOff;
    private boolean fallback;
    private long deadline;
    private String result = "";

    DjiMotorBench(Activity host) { this.host = host; }
    void resume() { foreground = true; }
    void pause() {
        foreground = false;
        disarm();
        if (pending) {
            pending = false;
            show("Start canceled when the app left the foreground. No command was sent.");
        }
        if (attempted && !terminalOff) stop();
    }

    void open() {
        if (dialog != null && dialog.isShowing()) return;
        if (attempted) {
            new AlertDialog.Builder(host).setTitle("DJI Mini 2 · motor bench")
                    .setMessage("One start attempt per session. Last result: " + result)
                    .setPositiveButton(android.R.string.ok, null).show();
            return;
        }
        BaseProduct product = DJISDKManager.getInstance().getProduct();
        aircraft = product instanceof Aircraft && product.getModel() == Model.DJI_MINI_2 ? (Aircraft) product : null;
        controller = aircraft == null ? null : aircraft.getFlightController();
        if (!sameAircraft()) {
            new AlertDialog.Builder(host).setTitle("DJI Mini 2 · motor bench")
                    .setMessage("Connect the Mini 2 and its powered controller first. No command was sent.")
                    .setPositiveButton(android.R.string.ok, null).show();
            return;
        }
        dialog = new AlertDialog.Builder(host).setTitle("DJI Mini 2 · motor bench")
                .setMessage("Remove all propellers with the aircraft powered off. Set it on a flat surface and stay clear. Keep the remote on. After arming, double-tap your index finger within 10 seconds. This test starts the motors, not takeoff. A backup stop is attempted after about 8 seconds.")
                .setPositiveButton("Propellers removed · Arm gesture", null)
                .setNeutralButton("Stop motors", null)
                .setNegativeButton("Close", null).create();
        dialog.setCanceledOnTouchOutside(false);
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> armGesture());
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setEnabled(false);
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> stop());
        dialog.setOnDismissListener(ignored -> {
            disarm();
            pending = false;
            if (attempted && !terminalOff) stop();
        });
    }

    private boolean sameAircraft() {
        return aircraft != null && DJISDKManager.getInstance().getProduct() == aircraft
                && aircraft.isConnected() && controller != null && controller.isConnected();
    }

    private boolean visible() {
        return foreground && dialog!=null && dialog.isShowing() && dialog.getWindow()!=null
                && dialog.getWindow().getDecorView().hasWindowFocus();
    }

    private void armGesture() {
        if (!visible() || !sameAircraft() || attempted || pending || gestureLease!=0) return;
        long id=SystemClock.elapsedRealtimeNanos();
        IntentFilter filter=new IntentFilter(PREFIX+"SLIDER_STATE");
        if (Build.VERSION.SDK_INT>=33) host.registerReceiver(frames,filter,PERM,null,Context.RECEIVER_EXPORTED);
        else host.registerReceiver(frames,filter,PERM,null);
        gestureLease=id; gestureDeadline=id+10_000_000_000L;
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
        show("Armed for 10 seconds · double-tap your index finger. Stay clear.");
        pollGesture(id);
    }
    private void pollGesture(long id) {
        if (gestureLease!=id) return;
        if (!visible() || !sameAircraft() || SystemClock.elapsedRealtimeNanos()>=gestureDeadline) {
            disarm(); show("Gesture start disarmed. No command was sent."); return;
        }
        signal("SLIDER_REQUEST",id);
        main.postDelayed(() -> pollGesture(id),1000);
    }
    private void signal(String action,long id) {
        host.sendBroadcast(new Intent(PREFIX+action).setPackage("dev.kb896.airgestures.android11").putExtra("session",id),PERM);
    }
    private void disarm() {
        if (gestureLease==0) return;
        long id=gestureLease; gestureLease=gestureDeadline=0;
        host.unregisterReceiver(frames);
        signal("SLIDER_STOP",id);
        if (dialog!=null && dialog.isShowing() && !pending && !attempted)
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
    }

    private void requestStart() {
        if (attempted || pending || !foreground) return;
        if (!sameAircraft()) { show("DJI disconnected. No command was sent."); return; }
        pending = true;
        AlertDialog owner = dialog;
        owner.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
        show("Checking Virtual Stick and ground status…");
        main.postDelayed(() -> {
            if (dialog == owner && pending) { pending = false; show("No DJI status response. No command was sent."); }
        }, 4000);
        controller.getVirtualStickModeEnabled(new CommonCallbacks.CompletionCallbackWith<Boolean>() {
            @Override public void onSuccess(Boolean enabled) { main.post(() -> verified(owner, enabled)); }
            @Override public void onFailure(DJIError error) { main.post(() -> verified(owner, null)); }
        });
    }

    private void verified(AlertDialog owner, Boolean virtualStick) {
        if (dialog != owner || !pending) return;
        pending = false;
        boolean connected = sameAircraft();
        FlightControllerState state = connected ? controller.getState() : null;
        boolean remote = connected && aircraft.getRemoteController() != null && aircraft.getRemoteController().isConnected();
        boolean visible = foreground && owner.isShowing() && owner.getWindow() != null
                && owner.getWindow().getDecorView().hasWindowFocus();
        if (MainActivity.bandControlsAircraft() || (state != null && (state.isFailsafeEnabled() || state.isGoingHome()
                || state.isLowerThanSeriousBatteryWarningThreshold()))
                || !DjiMotorBenchGuard.canStart(visible, connected,
                remote, state != null, state != null && state.isFlying(), state != null && state.areMotorsOn(), virtualStick)) {
            show("Start blocked: expected a connected remote, motors OFF, aircraft on the ground, and Virtual Stick OFF. No command was sent.");
            return;
        }
        attempted = true;
        deadline = SystemClock.uptimeMillis() + STOP_AFTER_MS;
        owner.getButton(AlertDialog.BUTTON_NEUTRAL).setEnabled(true);
        show("Motor-start request sent. Watch for Motors: ON, then stop with the remote.");
        main.postAtTime(this::cutoff, deadline);
        main.post(this::observe);
        controller.turnOnMotors(error -> main.post(() -> {
            if (terminalOff) return;
            if (fallback || SystemClock.uptimeMillis() >= deadline) {
                // A late start acknowledgement is not proof of stop. Request a stop again.
                sendStop();
            } else if (error != null) {
                show("DJI start error: " + error.getDescription() + ". No retry.");
            }
        }));
    }

    private void observe() {
        if (terminalOff || !attempted) return;
        FlightControllerState state = sameAircraft() ? controller.getState() : null;
        if (state != null && state.areMotorsOn()) {
            observedOn = true;
            if (!fallback) show("Motors: ON. Stop with the remote now.");
        } else if (state != null && observedOn) {
            terminalOff = true;
            show(fallback ? "Motors: OFF after app stop request. Remote stop not verified."
                    : "Motors: OFF observed before the app backup stop.");
            if (dialog != null && dialog.isShowing()) dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setEnabled(false);
            return;
        }
        if (SystemClock.uptimeMillis() < deadline + 6500) main.postDelayed(this::observe, 100);
        else if (!terminalOff) show("Motor stop was not confirmed by telemetry. Keep clear; use the remote.");
    }

    private void cutoff() { if (!terminalOff && !fallback) stop(); }
    private void stop() {
        if (!attempted || terminalOff) return;
        fallback = true;
        show("App backup stop requested. Keep the remote on and stay clear.");
        sendStop();
    }

    private void sendStop() {
        FlightControllerState state = sameAircraft() ? controller.getState() : null;
        if (state == null || state.isFlying()) {
            show("App could not request a ground stop. Keep clear and use the remote.");
            return;
        }
        controller.turnOffMotors(error -> {
            if (error != null) main.post(() -> {
                if (!terminalOff) show("DJI stop error: " + error.getDescription() + ". Use the remote and stay clear.");
            });
        });
    }

    private void show(String status) {
        result = status;
        if (dialog != null && dialog.isShowing()) dialog.setMessage(status);
    }
}
