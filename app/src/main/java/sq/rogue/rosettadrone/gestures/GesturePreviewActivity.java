package sq.rogue.rosettadrone.gestures;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.os.Handler;
import android.os.Looper;
import android.widget.Switch;
import org.json.JSONArray;
import android.view.View;
import android.view.Menu;
import android.view.MenuItem;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.preference.PreferenceManager;

import sq.rogue.rosettadrone.R;
import sq.rogue.rosettadrone.settings.SettingsActivity;

/** The unprotected automation broadcast is deliberately confined to this visual preview. */
public class GesturePreviewActivity extends AppCompatActivity {
    public static final String EXTRA_FROM_CONNECTION="gesture_preview_from_connection";
    private static final int REQUEST_APP_SETTINGS=325;
    private static final int MENU_APP_SETTINGS=1;
    private GesturePreviewModel model = new GesturePreviewModel();
    private boolean listening;
    private TextView status;
    private TextView pose;
    private PreviewScene diagram;
    private FpvScene fpv;
    private final FpvCourse.Run course=new FpvCourse.Run();
    private boolean fpvVisible;
    private boolean courseHudPosted;
    private long bumpUntil;
    private final Runnable courseHud=new Runnable() {
        @Override public void run() {
            courseHudPosted=false;
            if (!fpvVisible || !listening || editing) return;
            showFpv(SystemClock.uptimeMillis());
            scheduleCourseHud();
        }
    };
    private final PreviewBindings simulationBindings = new PreviewBindings();
    private final PreviewBindings rehearsalBindings = new PreviewBindings(true);
    private PreviewBindings bindings = simulationBindings;
    private PreviewBindingEditor simulationEditor;
    private PreviewBindingEditor rehearsalEditor;
    private PreviewBindingEditor editor;
    private ScrollView scroll;
    private LinearLayout simulation;
    private boolean editing;

    private void updateStatus(String message) {
        if (!message.contentEquals(status.getText())) status.setText(message);
    }

    private void editBindings(boolean open) {
        if (open) { stopSliders(); endSlider(); suspendWrist(); editor.open(); }
        else { editor.cancelListen(); }
        editing = open;
        simulation.setVisibility(open ? View.GONE : View.VISIBLE);
        editor.panel.setVisibility(open ? View.VISIBLE : View.GONE);
        scroll.scrollTo(0,0);
        if (!open) { wristHandler.removeCallbacks(subscribe); wristHandler.post(subscribe); }
    }
    private static final String WRIST_PERMISSION = "sq.rogue.rosettadrone.permission.WRIST_PREVIEW";
    private static final String WRIST_POSE = "sq.rogue.rosettadrone.WRIST_POSE";
    private static final String AIR_PACKAGE = "dev.kb896.airgestures.android11";
    private final Handler wristHandler = new Handler(Looper.getMainLooper());
    private WristCalibration calibration = new WristCalibration();
    private WristCalibrationDialog wristWizard;
    private Switch wristSetup;
    private Button capture;
    private TextView wristHint;
    private double[] wristZero;
    private Switch wristTurn;
    private boolean wristActive;
    private double[] quaternion;
    private long quaternionAt;
    private int sampleSlot = -1;
    private long sampleAtNanos;
    private long nextRequest;
    private final Runnable subscribe = new Runnable() {
        @Override public void run() {
            if (!listening || !previewWindowFocused() || editing || !enabled()) return;
            long now = SystemClock.uptimeMillis();
            if (wristWizard == null) {
                beginSlider();
                if (now >= nextSliderRequest) { sliderSignal("SLIDER_REQUEST"); nextSliderRequest = now + 1000; }
            }
            if (wristSetup.isChecked() && now >= nextRequest) { wristSignal("WRIST_REQUEST"); nextRequest = now + 1000; }
            if (quaternion != null && now - quaternionAt > 250) {
                quaternion = null;
                stopWristMode();
                if (wristWizard != null) wristWizard.disconnected();
                showWrist();
            }
            wristHandler.postDelayed(this, 100);
        }
    };

    private void stopWristMode() {
        wristActive = false;
        wristZero = null;
        model.stopWrist();
    }

    private boolean previewWindowFocused() {
        if (wristWizard == null) return hasWindowFocus();
        return wristWizard.window.getWindow() != null && wristWizard.window.getWindow().getDecorView().hasWindowFocus();
    }

    private void restartSubscription() {
        wristHandler.removeCallbacks(subscribe);
        if (listening) wristHandler.post(subscribe);
    }

    private android.content.SharedPreferences wristProfiles() {
        return getSharedPreferences("wrist_calibration", MODE_PRIVATE);
    }

    private void openWristCalibration() {
        if (wristWizard != null) return;
        stopSliders(); endSlider();
        stopWristMode();
        wristWizard = new WristCalibrationDialog(this, this::restartSubscription, (slot, profile) -> {
            if (slot != sampleSlot) return;
            wristProfiles().edit().putString(WristCalibration.slotKey(slot), profile.encode()).apply();
            calibration = profile;
            updateStatus(getString(R.string.wrist_saved));
        });
        wristWizard.window.setOnDismissListener(d -> {
            wristWizard = null;
            showWrist();
            restartSubscription();
        });
        if (quaternion != null && SystemClock.uptimeMillis() - quaternionAt <= 250) {
            wristWizard.sample(sampleSlot, quaternion, quaternionAt);
        }
        wristWizard.window.show();
        restartSubscription();
    }

    private void wristSignal(String action) {
        sendBroadcast(new Intent("sq.rogue.rosettadrone." + action).setPackage(AIR_PACKAGE), WRIST_PERMISSION);
    }

    private void suspendWrist() {
        if (nextRequest != 0) wristSignal("WRIST_STOP");
        nextRequest = 0;
        quaternion = null;
        if (wristWizard != null) wristWizard.disconnected();
        stopWristMode();
        if (wristHint != null) showWrist();
    }

    private void showWrist() {
        boolean on = wristSetup.isChecked();
        wristHint.setVisibility(on ? View.VISIBLE : View.GONE);
        wristTurn.setVisibility(on ? View.VISIBLE : View.GONE);
        capture.setVisibility(on ? View.VISIBLE : View.GONE);
        capture.setText(calibration.ready() ? R.string.wrist_recalibrate : R.string.wrist_dialog_title);
        wristHint.setText(!enabled() ? R.string.wrist_enable_receive : quaternion == null ? R.string.wrist_waiting : !calibration.ready() ? R.string.wrist_calibration :
                wristActive ? R.string.wrist_active : R.string.wrist_hold);
    }

    private static final String SLIDER_STATE = "sq.rogue.rosettadrone.SLIDER_STATE";
    private long sliderSession;
    private long nextSliderRequest;

    private void sliderSignal(String action) {
        sendBroadcast(new Intent("sq.rogue.rosettadrone." + action).setPackage(AIR_PACKAGE)
                .putExtra("session", sliderSession), WRIST_PERMISSION);
    }

    private void beginSlider() {
        if (sliderSession != 0) return;
        sliderSession = SystemClock.elapsedRealtimeNanos();
        nextSliderRequest = 0;
    }

    private void endSlider() {
        if (sliderSession != 0) sliderSignal("SLIDER_STOP");
        sliderSession = nextSliderRequest = 0;
    }

    private static GesturePreviewModel.Axis sliderAxis(PreviewBindings.Action action) {
        if (action == PreviewBindings.Action.SLIDE_FORWARD) return GesturePreviewModel.Axis.FORWARD;
        if (action == PreviewBindings.Action.SLIDE_SIDEWAYS) return GesturePreviewModel.Axis.LATERAL;
        if (action == PreviewBindings.Action.SLIDE_VERTICAL) return GesturePreviewModel.Axis.VERTICAL;
        return null;
    }

    private void receiveHeldSlider(Intent intent) {
        if (!listening || !hasWindowFocus() || editing || !enabled() || sliderSession == 0
                || intent.getLongExtra("session", 0) != sliderSession) return;
        String id = intent.getStringExtra("gesture");
        int pos = intent.getIntExtra("position", 0);
        PreviewBindings.Event e = PreviewBindings.parse(GesturePreviewModel.ACTION, id, intent.getStringExtra("palm"), 1, null);
        PreviewBindings.Action action = bindings.resolve(e);
        GesturePreviewModel.Axis axis = sliderAxis(action);
        model.setHeldSlider(axis, pos, axis == null ? 0 : bindings.value(action), SystemClock.uptimeMillis());
        if (axis != null && pos != 0) updateStatus(model.started() ? action.label : getString(R.string.air_preview_start_first));
        diagram.removeCallbacks(sliderFrame);
        drawSliderFrame();
    }

    private final BroadcastReceiver wristReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (SLIDER_STATE.equals(intent.getAction())) { if (wristWizard == null) receiveHeldSlider(intent); return; }
            if (!WRIST_POSE.equals(intent.getAction()) || !listening || !previewWindowFocused() || editing || !enabled() || !wristSetup.isChecked()) return;
            try {
                int slot = intent.getIntExtra("slot", -1);
                String body = intent.getStringExtra("sample");
                if (slot < 0 || slot > 1 || body == null || body.length() > 350) return;
                JSONArray json = new JSONArray(body);
                if (json.length() != 5) return;
                long now = SystemClock.elapsedRealtimeNanos();
                long at = Math.round(json.getDouble(0) * 1e9);
                if (at <= sampleAtNanos || now < at || now - at > 250_000_000L) return;
                double[] q = { json.getDouble(1), json.getDouble(2), json.getDouble(3), json.getDouble(4) };
                if (!WristCalibration.validSample(q)) return;
                boolean refresh = quaternion == null || slot != sampleSlot;
                if (slot != sampleSlot) {
                    WristCalibration saved = WristCalibration.decode(wristProfiles().getString(WristCalibration.slotKey(slot), null));
                    calibration = saved != null ? saved : new WristCalibration();
                    stopWristMode();
                }
                sampleAtNanos = at; sampleSlot = slot;
                quaternion = q; quaternionAt = SystemClock.uptimeMillis();
                if (refresh) showWrist();
                if (wristWizard != null) { wristWizard.sample(slot, q, quaternionAt); return; }
                if (wristActive) {
                    boolean turn = wristTurn.isChecked();
                    int max = bindings.value(PreviewBindings.Action.WRIST);
                    model.setWrist(calibration.speeds(wristZero, q, max,
                            turn ? GesturePreviewModel.WRIST_YAW_DEG_PER_SEC : max), turn, quaternionAt);
                    diagram.removeCallbacks(sliderFrame);
                    drawSliderFrame();
                }
            } catch (Exception malformed) {
                // Ignore malformed preview frames.
            }
        }
    };

    private final Runnable sliderFrame = this::drawSliderFrame;

    private void drawSliderFrame() {
        if (!listening || !hasWindowFocus() || !enabled()) {
            model.stopSliders();
        } else {
            model.advance(SystemClock.uptimeMillis());
        }
        showPose();
        if (model.slidersMoving()) diagram.postDelayed(sliderFrame, 32);
    }

    private void stopSliders() {
        model.stopSliders();
        if (diagram != null) {
            diagram.removeCallbacks(sliderFrame);
            showPose();
        }
    }

    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (!listening || !hasWindowFocus() || wristWizard != null || !enabled() || intent == null
                    || !GesturePreviewModel.ACTION.equals(intent.getAction())) return;
            PreviewBindings.Event event;
            boolean heldSource;
            try {
                Bundle extras = intent.getExtras();
                if (extras == null) return;
                heldSource = extras.getBoolean("rosetta_held_slider", false);
                event = PreviewBindings.parse(intent.getAction(), extras.get("gesture"), extras.get("palm"),
                        extras.get("steps"), extras.get("name"));
            } catch (RuntimeException invalidExtras) { return; }
            if (editing) { editor.receive(event); return; }
            PreviewBindings.Action action = bindings.resolve(event);
            if (action == null) return;
            long now = SystemClock.uptimeMillis();
            if (action == PreviewBindings.Action.WRIST) {
                if (wristActive) {
                    model.advance(now);
                    stopWristMode();
                    updateStatus(getString(R.string.wrist_mode_off));
                } else if (!wristSetup.isChecked() || !calibration.ready()) {
                    updateStatus(getString(R.string.wrist_needs_setup));
                } else if (quaternion == null || now - quaternionAt > 250L) {
                    updateStatus(getString(R.string.wrist_waiting));
                } else if (!model.started()) {
                    updateStatus(getString(R.string.air_preview_start_first));
                } else {
                    model.advance(now);
                    wristZero = quaternion.clone();
                    wristActive = true;
                    updateStatus(getString(R.string.wrist_zero_set));
                }
                showWrist();
                showPose();
                return;
            }
            if (bindings.rehearsal() && (action == PreviewBindings.Action.START || action == PreviewBindings.Action.LAND)) {
                stopSliders();
                String description = action == PreviewBindings.Action.START ? "Start virtual motors?" : "Simulate automatic landing?";
                new androidx.appcompat.app.AlertDialog.Builder(GesturePreviewActivity.this)
                        .setTitle(description).setMessage("Rehearsal only. No command is sent to the aircraft.")
                        .setNegativeButton("Cancel", null).setPositiveButton("Confirm", (dialog, button) -> {
                            if (!bindings.rehearsal() || !listening || !enabled()) return;
                            model.apply(action, 0);
                            updateStatus(action == PreviewBindings.Action.START ? "Virtual motors started" : "Simulated landing complete");
                            showPose();
                        }).show();
                return;
            }
            int value = bindings.value(action);
            if (action.slider()) {
                if (heldSource) return;
                GesturePreviewModel.Axis axis = sliderAxis(action);
                boolean accepted = model.applySlider(axis, event.steps, value, now);
                updateStatus(accepted ? action.label : getString(R.string.air_preview_start_first));
                diagram.removeCallbacks(sliderFrame);
                drawSliderFrame();
                return;
            }
            model.advance(now);
            double previousHeight = model.altitudeCm();
            model.apply(action, value);
            if ((action == PreviewBindings.Action.CLIMB || action == PreviewBindings.Action.DESCEND) && !model.started()) {
                updateStatus(getString(R.string.air_preview_start_first));
            } else if (action == PreviewBindings.Action.DESCEND && previousHeight == 0) {
                updateStatus("At ground level");
            } else {
                updateStatus(PreviewBindings.label(event.key(true)) + " · " + action.label + (value == 0 ? "" : " " + value + " " + action.unit));
            }
            showPose();
        }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setTitle(R.string.air_preview_screen_title);
        if (getSupportActionBar() != null) getSupportActionBar().setDisplayHomeAsUpEnabled(true);

        scroll = new ScrollView(this);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20), dp(16), dp(20), dp(16));
        LinearLayout shell = new LinearLayout(this);
        shell.setOrientation(LinearLayout.VERTICAL);
        shell.setPadding(dp(12), dp(8), dp(12), dp(8));
        content.setPadding(dp(3), 0, dp(3), dp(8));
        simulation = content;
        simulationEditor = new PreviewBindingEditor(this, simulationBindings, () -> editBindings(false));
        rehearsalEditor = new PreviewBindingEditor(this, rehearsalBindings, () -> editBindings(false));
        editor = simulationEditor;
        shell.addView(simulation);
        shell.addView(simulationEditor.panel);
        shell.addView(rehearsalEditor.panel);
        simulationEditor.panel.setVisibility(View.GONE);
        rehearsalEditor.panel.setVisibility(View.GONE);
        scroll.addView(shell);
        setContentView(scroll);

        TextView instructions = new TextView(this);
        instructions.setText(R.string.air_preview_instructions);
        diagram = new PreviewScene(this);
        fpv = new FpvScene(this);
        LinearLayout views=new LinearLayout(this);
        Button mapView=new Button(this), cameraView=new Button(this);
        mapView.setText("Flight Lab");cameraView.setText("FPV course");
        mapView.setAllCaps(false);cameraView.setAllCaps(false);
        views.addView(mapView,new LinearLayout.LayoutParams(0,-2,1));
        views.addView(cameraView,new LinearLayout.LayoutParams(0,-2,1));
        content.addView(views);
        FrameLayout stage=new FrameLayout(this);
        stage.addView(diagram,new FrameLayout.LayoutParams(-1,-1));
        stage.addView(fpv,new FrameLayout.LayoutParams(-1,-1));
        content.addView(stage,new LinearLayout.LayoutParams(-1,dp(310)));
        fpv.setVisibility(View.GONE);mapView.setEnabled(false);
        View.OnClickListener chooseView = v -> {
            fpvVisible=v==cameraView;
            mapView.setEnabled(fpvVisible);cameraView.setEnabled(!fpvVisible);
            diagram.setVisibility(fpvVisible ? View.GONE : View.VISIBLE);
            fpv.setVisibility(fpvVisible ? View.VISIBLE : View.GONE);
            course.rebase(coursePosition());
            showPose();
        };
        mapView.setOnClickListener(chooseView);cameraView.setOnClickListener(chooseView);
        Switch rehearsal = new Switch(this);
        rehearsal.setText("Flight Rehearsal");
        // Profile choices persist; the mode always starts in ordinary Flight Lab.
        rehearsal.setSaveEnabled(false);
        content.addView(rehearsal);
        TextView rehearsalNote=new TextView(this);
        rehearsalNote.setText(R.string.air_preview_rehearsal_explainer);
        rehearsalNote.setPadding(dp(4),0,dp(4),dp(8));
        content.addView(rehearsalNote);
        LinearLayout controls = new LinearLayout(this);
        Button mappings = new Button(this);
        mappings.setText("Gesture controls");
        mappings.setAllCaps(false);
        mappings.setOnClickListener(v -> editBindings(true));
        controls.addView(mappings, new LinearLayout.LayoutParams(0,-2,1));
        content.addView(controls);
        status = new TextView(this);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        content.addView(status);
        pose = new TextView(this);
        content.addView(pose);
        content.addView(instructions);
        wristSetup = new Switch(this);
        wristSetup.setText(R.string.wrist_enable);
        wristHint = new TextView(this);
        capture = new Button(this);
        content.addView(wristSetup);
        content.addView(wristHint);
        wristTurn = new Switch(this);
        wristTurn.setSaveEnabled(false);
        wristTurn.setChecked(wristProfiles().getBoolean("turn_sideways", false));
        wristTurn.setText(wristTurn.isChecked() ? R.string.wrist_side_turn : R.string.wrist_side_slide);
        wristTurn.setOnCheckedChangeListener((v, turn) -> {
            wristProfiles().edit().putBoolean("turn_sideways", turn).apply();
            wristTurn.setText(turn ? R.string.wrist_side_turn : R.string.wrist_side_slide);
            model.advance(SystemClock.uptimeMillis());
            // Stop the old axis immediately; the next live frame uses the newly selected mode.
            model.stopWrist();
            showPose();
        });
        content.addView(wristTurn);
        content.addView(capture);
        capture.setOnClickListener(v -> openWristCalibration());
        wristSetup.setOnCheckedChangeListener((v, checked) -> {
            if (checked) { wristHandler.removeCallbacks(subscribe); wristHandler.post(subscribe); } else suspendWrist();
            showWrist();
        });
        showWrist();
        rehearsal.setOnCheckedChangeListener((view, checked) -> {
            stopSliders(); endSlider(); suspendWrist();
            bindings = checked ? rehearsalBindings : simulationBindings;
            editor = checked ? rehearsalEditor : simulationEditor;
            mappings.setText(checked ? "Rehearsal controls" : "Gesture controls");
            instructions.setText(checked ? "Simulation only. Start virtual motors before changing height. Middle left/right: climb/descend with the vertical slider." : getString(R.string.air_preview_instructions));
            wristSetup.setVisibility(checked ? View.GONE : View.VISIBLE);
            wristSetup.setChecked(false);
            showWrist();
            model = new GesturePreviewModel();
            course.reset();bumpUntil=0;
            updateStatus(getString(listening && enabled() ? R.string.air_preview_waiting : R.string.air_preview_off));
            showPose();
            wristHandler.removeCallbacks(subscribe);
            wristHandler.post(subscribe);
        });
        Button reset = new Button(this);
        reset.setText(R.string.air_preview_reset);
        reset.setOnClickListener(v -> {
            stopSliders();
            endSlider();
            stopWristMode();
            showWrist();
            model = new GesturePreviewModel();
            course.reset();bumpUntil=0;
            status.setTag(null);
            status.setText(listening && enabled() ? R.string.air_preview_waiting : R.string.air_preview_off);
            showPose();
        });
        reset.setAllCaps(false);
        controls.addView(reset, new LinearLayout.LayoutParams(0,-2,1));
        Switch receiveGestures=new Switch(this);
        receiveGestures.setText(R.string.air_preview_enable);
        receiveGestures.setChecked(enabled());
        receiveGestures.setSaveEnabled(false);
        content.addView(receiveGestures,content.indexOfChild(controls)+1);
        receiveGestures.setOnCheckedChangeListener((view,checked)-> {
            PreferenceManager.getDefaultSharedPreferences(this).edit()
                    .putBoolean(GesturePreviewModel.ENABLED_KEY,checked).apply();
            syncListening();
            showWrist();
        });
        showPose();
    }

    @Override public boolean onCreateOptionsMenu(Menu menu) {
        menu.add(Menu.NONE,MENU_APP_SETTINGS,Menu.NONE,R.string.air_preview_app_settings)
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM);
        return true;
    }

    @Override public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId()!=MENU_APP_SETTINGS) return super.onOptionsItemSelected(item);
        startActivityForResult(new Intent(this,SettingsActivity.class)
                .putExtra("connection_settings",getIntent().getBooleanExtra(EXTRA_FROM_CONNECTION,false)),REQUEST_APP_SETTINGS);
        return true;
    }

    @Override protected void onActivityResult(int requestCode,int resultCode,Intent data) {
        super.onActivityResult(requestCode,resultCode,data);
        if (requestCode==REQUEST_APP_SETTINGS && resultCode==RESULT_OK && data!=null
                && getIntent().getBooleanExtra(EXTRA_FROM_CONNECTION,false)
                && data.hasExtra("diagnostics_tool")) {
            setResult(RESULT_OK,data);
            finish(); // ConnectionActivity still owns the hardware diagnostic flow.
        }
    }

    @Override protected void onResume() {
        super.onResume();
        syncListening();
    }

    private void syncListening() {
        if (enabled() && !listening) {
            IntentFilter filter = new IntentFilter(GesturePreviewModel.ACTION);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED);
            } else {
                registerReceiver(receiver, filter);
            }
            IntentFilter wristFilter = new IntentFilter(WRIST_POSE);
            wristFilter.addAction(SLIDER_STATE);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(wristReceiver, wristFilter, WRIST_PERMISSION, null, Context.RECEIVER_EXPORTED);
            } else {
                registerReceiver(wristReceiver, wristFilter, WRIST_PERMISSION, null);
            }
            listening = true;
            wristHandler.removeCallbacks(subscribe);
            wristHandler.post(subscribe);
        } else if (!enabled() && listening) {
            stopListening();
        }
        status.setText(listening ? R.string.air_preview_waiting : R.string.air_preview_off);
        status.setTag(null);
        showPose();
    }

    @Override protected void onPause() {
        if (editing) editor.cancelListen();
        stopListening();
        if (wristWizard != null) wristWizard.window.dismiss();
        super.onPause();
        wristHandler.removeCallbacks(courseHud);courseHudPosted=false;
    }

    private void stopListening() {
        wristHandler.removeCallbacks(subscribe);
        stopSliders();
        endSlider();
        if (listening) {
            listening = false;
            unregisterReceiver(receiver);
            unregisterReceiver(wristReceiver);
            suspendWrist();
        }
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (wristWizard != null) { restartSubscription(); return; }
        if (!hasFocus) { wristHandler.removeCallbacks(subscribe); stopSliders(); endSlider(); suspendWrist(); }
        else if (wristSetup != null) restartSubscription();
    }

    @Override public void onBackPressed() {
        if (editing) editBindings(false); else super.onBackPressed();
    }

    @Override public boolean onSupportNavigateUp() {
        if (editing) editBindings(false); else finish();
        return true;
    }

    private boolean enabled() {
        return PreferenceManager.getDefaultSharedPreferences(this)
                .getBoolean(GesturePreviewModel.ENABLED_KEY, false);
    }

    private void showPose() {
        long now=SystemClock.uptimeMillis();
        if (fpvVisible && course.update(coursePosition(),model.started(),now)) {
            model.returnToCheckpoint(course.anchor,course.anchorHeading);
            // A held input must be released before it can move after a collision.
            endSlider(); stopWristMode(); showWrist();
            bumpUntil=now+3000;
        }
        pose.setText(getString(R.string.air_preview_pose, model.heading(),
                Math.round(model.eastCm()), Math.round(model.northCm())));
        pose.append("\n" + getString(R.string.air_preview_height, model.heightCm(), getString(
                model.started() ? R.string.air_preview_on : R.string.air_preview_stopped)));
        pose.append("\n" + getString(R.string.air_preview_slider_speed, model.forwardSpeed(), model.rightSpeed(), model.verticalSpeed()));
        if (wristActive && wristTurn.isChecked()) pose.append("\n" + getString(R.string.wrist_turn_speed, model.yawSpeed()));
        if (fpvVisible) {
            showFpv(now);
            scheduleCourseHud();
        } else diagram.show(model);
    }

    private FpvCourse.Pt coursePosition() {
        return new FpvCourse.Pt(model.eastCm()*FpvCourse.SCALE,model.altitudeCm()*FpvCourse.SCALE,
                model.northCm()*FpvCourse.SCALE);
    }
    private void showFpv(long now) {
        fpv.show(model,course,now,!enabled() ? "Enable Receive Air Gestures below"
                : now<bumpUntil ? "Obstacle or boundary · back at checkpoint" : "");
    }
    private void scheduleCourseHud() {
        if (!courseHudPosted && fpvVisible && listening && !editing
                && ((course.startedAt!=0 && course.finishedAt==0) || SystemClock.uptimeMillis()<bumpUntil)) {
            courseHudPosted=true;wristHandler.postDelayed(courseHud,500);
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

}
