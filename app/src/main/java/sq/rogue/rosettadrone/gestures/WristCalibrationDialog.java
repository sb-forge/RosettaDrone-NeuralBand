package sq.rogue.rosettadrone.gestures;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.appcompat.app.AlertDialog;
import java.util.Locale;
import sq.rogue.rosettadrone.R;

/** A draft is separate from the saved profile; cancelling never erases a calibration. */
final class WristCalibrationDialog {
    interface Save { void profile(int slot, WristCalibration calibration); }
    private static final int[] STEP = { R.string.wrist_step_neutral, R.string.wrist_step_lift,
            R.string.wrist_step_side, R.string.wrist_step_roll, R.string.wrist_step_complete };
    private final WristCalibration draft = new WristCalibration();
    final AlertDialog window;
    private final Context context;
    private final RotationView graphic;
    private final TextView instruction, reading, feedback;
    private final Save save;
    private int slot = -1;
    private long at;
    private double[] sample, reference;

    WristCalibrationDialog(Context c, Runnable focusChanged, Save save) {
        context = c;
        this.save = save;
        ScrollView scroll = new ScrollView(c);
        LinearLayout body = new LinearLayout(c);
        body.setPadding(dp(20), dp(12), dp(20), dp(4));
        body.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(body);
        instruction = new TextView(c);
        instruction.setTextSize(17);
        instruction.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(instruction);
        LinearLayout columns = new LinearLayout(c);
        for (int label : new int[]{ R.string.wrist_demo, R.string.wrist_live }) {
            TextView title = new TextView(c);
            title.setText(label);
            title.setGravity(android.view.Gravity.CENTER);
            columns.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        }
        columns.setPadding(0, dp(10), 0, 0);
        body.addView(columns);
        graphic = new RotationView(c);
        body.addView(graphic, new LinearLayout.LayoutParams(-1, dp(106)));
        reading = new TextView(c);
        body.addView(reading);
        feedback = new TextView(c);
        feedback.setPadding(0, dp(8), 0, dp(4));
        feedback.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(feedback);
        if (android.os.Build.VERSION.SDK_INT >= 28) body.setAccessibilityPaneTitle(c.getString(R.string.wrist_dialog_title));
        window = new AlertDialog.Builder(c).setTitle(R.string.wrist_dialog_title).setView(scroll)
                .setNegativeButton(android.R.string.cancel, null)
                .setNeutralButton(R.string.wrist_restart, null)
                .setPositiveButton(R.string.wrist_capture, null).create();
        window.setCanceledOnTouchOutside(false);
        scroll.getViewTreeObserver().addOnWindowFocusChangeListener(focused -> focusChanged.run());
        window.setOnShowListener(d -> {
            window.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
                draft.reset(); reference = sample; update();
            });
            window.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> next());
            update();
        });
        update();
    }

    private int dp(int n) { return Math.round(context.getResources().getDisplayMetrics().density * n); }

    void sample(int newSlot, double[] q, long acquired) {
        if (slot != newSlot) {
            slot = newSlot;
            draft.reset(); reference = null;
        }
        sample = q;
        at = acquired;
        if (reference == null) reference = q;
        update();
    }

    void disconnected() { if (sample != null) { sample = null; update(); } }

    private void next() {
        if (sample == null || SystemClock.uptimeMillis() - at > 250L) { disconnected(); return; }
        if (draft.ready()) { save.profile(slot, draft); window.dismiss(); return; }
        draft.capture(sample);
        update();
    }

    private void update() {
        int step = draft.stage();
        set(instruction, step == 4 ? context.getString(STEP[step])
                : context.getString(R.string.wrist_step_number, step + 1, context.getString(STEP[step])));
        double[] motion = draft.motion(sample, reference);
        graphic.step = step;
        graphic.live = motion;
        graphic.invalidate();
        set(reading, motion == null ? context.getString(R.string.wrist_live_off)
                : context.getString(R.string.wrist_live_degrees, slot + 1,
                angle(motion[0]), angle(motion[1]), angle(motion[2])));
        WristCalibration.Pose quality = draft.quality(sample);
        int hint;
        switch (quality) {
            case NO_SAMPLE: hint = R.string.wrist_waiting; break;
            case TOO_SMALL: hint = R.string.wrist_more; break;
            case TOO_LARGE: hint = R.string.wrist_less; break;
            case SAME_AXIS: hint = R.string.wrist_distinct; break;
            case COMPLETE: hint = R.string.wrist_keep; break;
            default: hint = R.string.wrist_hold_capture;
        }
        set(feedback, context.getString(hint));
        Button action = window.getButton(AlertDialog.BUTTON_POSITIVE);
        if (action != null) {
            set(action, context.getString(step == 4 ? R.string.wrist_save : R.string.wrist_capture));
            action.setEnabled(quality == WristCalibration.Pose.READY || quality == WristCalibration.Pose.COMPLETE);
            window.getButton(AlertDialog.BUTTON_NEUTRAL).setEnabled(step > 0);
        }
    }

    private static void set(TextView view, String text) { if (!text.contentEquals(view.getText())) view.setText(text); }
    private static String angle(double radians) { return String.format(Locale.ROOT, "%+d°", Math.round(Math.toDegrees(radians))); }

    /** Left: example arm in neutral coordinates. Right: measured sensor axes, not a reconstruction of the elbow. */
    private static final class RotationView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private static final float[] ORIGIN = {0, 0, 0};
        private static final int[] COLORS = {0xffff7774, 0xff77e29d, 0xff70bcff};
        int step;
        double[] live;

        RotationView(Context c) { super(c); setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO); }

        @Override protected void onDraw(Canvas c) {
            super.onDraw(c);
            float w = getWidth(), h = getHeight(), size = Math.min(w * .24f, h * .71f);
            p.setColor(0xff172332);
            c.drawRoundRect(new RectF(2, 4, w / 2 - 3, h - 4), 12, 12, p);
            c.drawRoundRect(new RectF(w / 2 + 3, 4, w - 2, h - 4), 12, 12, p);
            if (size <= 0) return;
            p.setStrokeWidth(Math.max(2, size * .046f));
            p.setStrokeCap(Paint.Cap.ROUND);
            double amount = .50 * (.5 - .5 * Math.cos(SystemClock.uptimeMillis() * Math.PI / 1050));
            double[] demo = new double[3];
            if (step == 1) demo[0] = -amount;       // lift, viewed from the side
            if (step == 2) demo[1] = amount;        // horizontal sweep, from above
            if (step == 3) demo[2] = amount * 1.6;  // palm roll around the forearm
            float ox = w * .249f, oy = h * .62f;
            arm(c, ox, oy, size, new double[3], 0xff536879);
            arm(c, ox, oy, size, demo, 0xff70d5ff);
            if (live != null) {
                for (int i = 0; i < 3; i++) {
                    float[] axis = new float[3]; axis[i] = .64f;
                    line(c, w * .75f, h * .59f, size, ORIGIN, axis, new double[3], 0xff536879);
                    line(c, w * .75f, h * .59f, size, ORIGIN, axis, live, COLORS[i]);
                }
            } else {
                p.setTextAlign(Paint.Align.CENTER); p.setColor(0xff8da4b6); p.setTextSize(size * .37f);
                c.drawText("—", w * .75f, h * .64f, p);
            }
            if (hasWindowFocus() && step > 0 && step < 4) postInvalidateDelayed(45);
        }

        private void arm(Canvas c, float x, float y, float s, double[] r, int color) {
            float[] wrist = {0, 0, .56f}, knuckles = {0, 0, .93f}, thumb = {0, .22f, .73f};
            line(c, x, y, s, new float[]{0, 0, -.49f}, wrist, r, color);
            line(c, x, y, s, wrist, knuckles, r, color);
            line(c, x, y, s, wrist, thumb, r, color);
            line(c, x, y, s, thumb, new float[]{0, .12f, .88f}, r, color);
        }

        private void line(Canvas c, float x, float y, float s, float[] from, float[] to, double[] r, int color) {
            double[] a = rotate(from, r), b = rotate(to, r);
            p.setColor(color);
            c.drawLine(x + s * (float)(a[0] + .63 * a[2]), y + s * (float)(-.87 * a[1] - .32 * a[2]),
                    x + s * (float)(b[0] + .63 * b[2]), y + s * (float)(-.87 * b[1] - .32 * b[2]), p);
        }

        private static double[] rotate(float[] v, double[] r) {
            double a = Math.sqrt(r[0]*r[0] + r[1]*r[1] + r[2]*r[2]);
            if (a < 1e-8) return new double[]{v[0], v[1], v[2]};
            double x = r[0]/a, y = r[1]/a, z = r[2]/a;
            double co = Math.cos(a), si = Math.sin(a), k = (1-co)*(x*v[0]+y*v[1]+z*v[2]);
            return new double[]{v[0]*co + (y*v[2]-z*v[1])*si + x*k,
                    v[1]*co + (z*v[0]-x*v[2])*si + y*k,
                    v[2]*co + (x*v[1]-y*v[0])*si + z*k};
        }
    }
}
