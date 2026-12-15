package sq.rogue.rosettadrone;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import sq.rogue.rosettadrone.gestures.LiveGestureInput;

/** Read-only bench test: no aircraft or SDK references. */
public final class GestureRelayCheckActivity extends AppCompatActivity {
    private static final String ROOT="sq.rogue.rosettadrone.", PERM=ROOT+"permission.WRIST_PREVIEW", STATE=ROOT+"SLIDER_STATE";
    private final Handler main=new Handler(Looper.getMainLooper());
    private final TakeoffRelayWait wait=new TakeoffRelayWait();
    private final LiveGestureInput input=new LiveGestureInput();
    private TextView status;
    private long session, ready, deadline;
    private final Runnable tick=new Runnable() {
        @Override public void run() {
            if(session==0) return;
            long now=SystemClock.elapsedRealtimeNanos();
            if(wait.expired(now)) {finishTest("No acknowledgment from Air Gestures");return;}
            if(ready!=0 && now>=deadline) {finishTest("Air Gestures acknowledged · no matching tap received");return;}
            signal("SLIDER_REQUEST"); main.postDelayed(this,500);
        }
    };
    private final BroadcastReceiver frames=new BroadcastReceiver() {
        @Override public void onReceive(Context c,Intent i) {
            if(session==0 || !hasWindowFocus() || !STATE.equals(i.getAction())) return;
            long now=SystemClock.elapsedRealtimeNanos(), id=i.getLongExtra("session",0), sent=i.getLongExtra("sent_at_ns",0);
            if(i.getBooleanExtra("relay_ack",false)) {
                if(wait.accept(id,sent,now)) {
                    ready=now; deadline=now+10_000_000_000L;
                    show("Air Gestures acknowledged · double tap index within 10 seconds");
                }
                return;
            }
            if(!"index_double".equals(i.getStringExtra("discrete")) || i.hasExtra("swipe")) return;
            LiveGestureInput.Rejection why=input.rejection(id,sent,now);
            if(why!=null || ready==0 || sent<=ready || now>=deadline) {
                show("Double tap ignored · "+(why!=null ? why : "outside test window"));return;
            }
            if(input.consume(id,sent,now)) finishTest("Index double tap received on protected relay · no aircraft command sent");
        }
    };
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);setTitle("Gesture relay check · offline");
        if(getSupportActionBar()!=null) getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);
        int pad=Math.round(20*getResources().getDisplayMetrics().density);panel.setPadding(pad,pad,pad,pad);
        TextView hint=new TextView(this);hint.setText("Leave the drone and RC switched off. Connect only the band. This screen never sends aircraft commands.");panel.addView(hint);
        Button start=new Button(this);start.setText("Start relay check");panel.addView(start);
        status=new TextView(this);status.setText("Ready to check the protected gesture relay.");panel.addView(status);
        start.setOnClickListener(v -> begin());setContentView(panel);
    }
    @Override protected void onResume() {
        super.onResume();IntentFilter filter=new IntentFilter(STATE);
        if(Build.VERSION.SDK_INT>=33) registerReceiver(frames,filter,PERM,null,Context.RECEIVER_EXPORTED);
        else registerReceiver(frames,filter,PERM,null);
    }
    @Override protected void onPause() {stop();unregisterReceiver(frames);super.onPause();}
    @Override public void onWindowFocusChanged(boolean focus) {super.onWindowFocusChanged(focus);if(!focus && session!=0) finishTest("Check stopped · screen lost focus");}
    @Override public boolean onSupportNavigateUp() {finish();return true;}
    private void begin() {
        if(!hasWindowFocus()) return;
        stop();session=SystemClock.elapsedRealtimeNanos();ready=0;deadline=0;
        input.start(session,null);wait.start(session,session);show("Waiting for Air Gestures acknowledgment");tick.run();
    }
    private void stop() {
        if(session!=0) signal("SLIDER_STOP");
        session=ready=deadline=0;wait.clear();main.removeCallbacks(tick);
    }
    private void finishTest(String message) {stop();show(message);}
    private void show(String message) {status.setText(message);DebugJournal.event("Offline relay check · "+message);}
    private void signal(String action) {
        Intent msg=new Intent(ROOT+action).setPackage("dev.kb896.airgestures.android11").putExtra("session",session);
        if(wait.waiting() && "SLIDER_REQUEST".equals(action)) msg.putExtra("request_ack",true);
        sendBroadcast(msg,PERM);
    }
}
