package sq.rogue.rosettadrone;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import dji.common.Stick;
import dji.common.error.DJIError;
import dji.common.flightcontroller.FlightControllerState;
import dji.common.product.Model;
import dji.common.util.CommonCallbacks;
import dji.keysdk.DJIKey;
import dji.keysdk.KeyManager;
import dji.keysdk.RemoteControllerKey;
import dji.keysdk.callback.KeyListener;
import dji.sdk.base.BaseProduct;
import dji.sdk.flightcontroller.FlightController;
import dji.sdk.products.Aircraft;
import dji.sdk.remotecontroller.RemoteController;
import dji.sdk.sdkmanager.DJISDKManager;

/** Props-off ground diagnostic. No motor, takeoff, landing or flight vector calls. */
final class DjiHandoffBench {
    private final Activity host;
    private final Handler main = new Handler(Looper.getMainLooper());
    private Session session;
    private boolean foreground;
    DjiHandoffBench(Activity host) { this.host = host; }
    void resume() { foreground = true; }
    boolean blocksAircraftUse() {
        return session != null && (!session.finished || (session.requestedOn && !session.offConfirmed));
    }
    void pause() { foreground = false; if (session != null) session.close(); }

    boolean rightStickReleaseVerified() {
        // The aircraft must be powered down before refitting props. Keep this local
        // check result through that planned disconnect, but only in this activity instance.
        return session != null && session.finished && session.offConfirmed && session.evidence.rcRelease();
    }

    void open() {
        if (session != null) {
            if (session.dialog.isShowing()) return;
            if (!session.finished || session.attempted) {
                new AlertDialog.Builder(host).setTitle("DJI Mini 2 · RC release check")
                        .setMessage(session.finished ? session.lastStatus : "Cleanup is still in progress. Do not start another check.")
                        .setPositiveButton(android.R.string.ok, null).show();
                return;
            }
        }
        BaseProduct p = DJISDKManager.getInstance().getProduct();
        if (!(p instanceof Aircraft) || p.getModel() != Model.DJI_MINI_2) { unavailable(); return; }
        Session next = new Session((Aircraft) p);
        if (!next.grounded()) { unavailable(); return; }
        session = next;
        next.open();
    }

    private void unavailable() {
        new AlertDialog.Builder(host).setTitle("DJI Mini 2 · RC release check")
                .setMessage("Mini 2 and remote must be connected, aircraft on the ground, and motors OFF. No request sent.")
                .setPositiveButton(android.R.string.ok, null).show();
    }

    private final class Session {
        final Aircraft aircraft;
        final FlightController fc;
        KeyManager keys;
        DJIKey right;
        KeyListener keyListener;
        int rightX, rightY;
        boolean rightKnown;
        final RemoteController rc;
        final DjiHandoffEvidence evidence = new DjiHandoffEvidence();
        AlertDialog dialog;
        boolean attempted, requestedOn, enablePending, closing, finished, listening, offConfirmed;
        int releaseGeneration;
        long enabledDeadline;
        String lastStatus = "No confirmed result.";
        Session(Aircraft a) { aircraft = a; fc = a.getFlightController(); rc = a.getRemoteController(); }
        boolean same() {
            return DJISDKManager.getInstance().getProduct() == aircraft && aircraft.isConnected() && fc != null && fc.isConnected();
        }
        boolean grounded() {
            FlightControllerState state = same() ? fc.getState() : null;
            return state != null && !state.areMotorsOn() && !state.isFlying() && rc != null && rc.isConnected();
        }
        boolean visible() { return foreground && !closing && dialog != null && dialog.isShowing(); }
        void open() {
            dialog = new AlertDialog.Builder(host).setTitle("DJI Mini 2 · RC release check")
                    .setMessage("Ground only. Remove all propellers with power off, reconnect and leave motors OFF. This checks Virtual Stick only; no movement or motor commands are sent. Center both sticks before starting.")
                    .setPositiveButton("Propellers removed · Start", null).setNegativeButton("Close", null).create();
            dialog.setCanceledOnTouchOutside(false);
            dialog.setOnDismissListener(ignored -> close());
            dialog.show();
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> start());
        }
        void show(String status) { lastStatus = status; if (dialog.isShowing()) dialog.setMessage(status); }
        void start() {
            if (attempted || !visible() || !grounded()) return;
            attempted = true;
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
            show("Checking initial Virtual Stick status…");
            main.postDelayed(() -> { if (!requestedOn && !finished) end("Initial status timed out. No enable request was sent."); }, 3500);
            readMode(value -> {
                if (finished || closing) return;
                if (!visible() || !grounded() || !Boolean.FALSE.equals(value)) {
                    end("Start blocked: expected confirmed Virtual Stick OFF, connected remote and motors OFF. No enable request was sent.");
                    return;
                }
                begin();
            });
        }
        void begin() {
            keys = KeyManager.getInstance();
            if (keys == null) { end("DJI KeyManager not available. No request sent."); return; }
            right = RemoteControllerKey.create(RemoteControllerKey.RIGHT_STICK_VALUE);
            keyListener = (old, value) -> {
                if (!(value instanceof Stick)) return;
                Stick v = (Stick)value;
                int x = v.getHorizontalPosition(), y = v.getVerticalPosition();
                main.post(() -> {
                    if (!listening) return;
                    rightKnown = true; rightX = x; rightY = y;
                    stick(0,0,x,y);
                });
            };
            listening = true;
            keys.addListener(right, keyListener);
            Object initial = keys.getValue(right);
            if (initial instanceof Stick) {
                Stick v = (Stick)initial;
                rightKnown = true; rightX = v.getHorizontalPosition(); rightY = v.getVerticalPosition();
            }
            requestedOn = true;
            enablePending = true;
            enabledDeadline = SystemClock.uptimeMillis() + 10000;
            show("Requesting Virtual Stick ON. Keep the sticks centered.");
            main.postAtTime(() -> { if (!finished && !evidence.releasing()) beginRelease(false); }, enabledDeadline);
            main.postDelayed(this::monitor, 100);
            fc.setVirtualStickModeEnabled(true, error -> main.post(() -> {
                enablePending = false;
                if (evidence.releasing() || finished || !visible()) {
                    // A late ON acknowledgement requires another OFF request, never another ON.
                    if (requestedOn) releaseAttempt(++releaseGeneration, 0);
                } else if (error != null) {
                    show("DJI did not acknowledge enable: " + error.getDescription());
                    beginRelease(false);
                } else {
                    readMode(value -> {
                        if (finished || evidence.releasing()) return;
                        if (!grounded() || !Boolean.TRUE.equals(value)) { beginRelease(false); return; }
                        evidence.confirmOn();
                        if (rightKnown) evidence.sample(0,0,rightX,rightY);
                        show("Virtual Stick: ON. Center both sticks, then briefly move the right stick sideways.");
                    });
                }
            }));
        }
        void stick(int lh, int lv, int rh, int rv) {
            if (finished || evidence.releasing()) return;
            if (!visible() || !grounded() || SystemClock.uptimeMillis() >= enabledDeadline) { beginRelease(false); return; }
            if (evidence.sample(lh, lv, rh, rv)) beginRelease(true);
        }
        void monitor() {
            if (finished || evidence.releasing()) return;
            if (!visible() || !grounded()) beginRelease(false);
            else main.postDelayed(this::monitor, 100);
        }
        void close() {
            closing = true;
            if (!requestedOn) end("Closed. No enable request was sent.");
            else if (!finished && !evidence.releasing()) beginRelease(false);
        }
        void beginRelease(boolean byStick) {
            if (!evidence.beginRelease(byStick)) return;
            stopListening();
            show(byStick ? "RC stick detected. Requesting Virtual Stick OFF…" : "Backup: requesting Virtual Stick OFF…");
            releaseAttempt(++releaseGeneration, 0);
        }
        void releaseAttempt(int generation, int attempt) {
            if (generation != releaseGeneration) return;
            if (attempt >= 5) {
                end("Virtual Stick OFF not confirmed. Do not fly with this test build. Power-cycle before normal use.");
                return;
            }
            if (!same()) { main.postDelayed(() -> releaseAttempt(generation, attempt + 1), 1200); return; }
            final boolean[] settled = {false};
            Runnable retry = () -> {
                if (generation != releaseGeneration || settled[0]) return;
                settled[0] = true;
                releaseAttempt(generation, attempt + 1);
            };
            main.postDelayed(retry, 1500);
            fc.setVirtualStickModeEnabled(false, error -> main.post(() -> {
                if (generation != releaseGeneration || settled[0] || error != null || !same()) return;
                readMode(value -> {
                    if (generation != releaseGeneration || settled[0] || !same()) return;
                    if (!enablePending && Boolean.FALSE.equals(value)) {
                        settled[0] = true;
                        offConfirmed = true;
                        end(evidence.rcRelease() ? "PASS · Right-stick key → DJI confirmed Virtual Stick OFF. No motors or flight tested."
                                : "Virtual Stick OFF confirmed by cleanup. RC release was not verified.");
                    }
                });
            }));
        }
        void readMode(java.util.function.Consumer<Boolean> result) {
            fc.getVirtualStickModeEnabled(new CommonCallbacks.CompletionCallbackWith<Boolean>() {
                @Override public void onSuccess(Boolean enabled) { main.post(() -> result.accept(enabled)); }
                @Override public void onFailure(DJIError error) { main.post(() -> result.accept(null)); }
            });
        }
        void stopListening() {
            if (listening) { listening = false; keys.removeListener(keyListener); }
        }
        void end(String status) {
            finished = true;
            stopListening();
            show(status);
        }
    }
}
