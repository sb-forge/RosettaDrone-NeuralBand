package sq.rogue.rosettadrone;

import android.app.*;
import android.content.*;
import android.os.*;
import android.view.MotionEvent;
import android.widget.Switch;
import android.widget.LinearLayout;
import android.widget.Button;
import android.widget.TextView;
import android.widget.ScrollView;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Opt-in app-private diagnostics. No raw touch coordinates or exception messages. */
public final class DebugJournal {
    private static final int CAP=64*1024;
    private static final ThreadPoolExecutor io=new ThreadPoolExecutor(1,1,0,TimeUnit.MILLISECONDS,
            new ArrayBlockingQueue<>(128),r->new Thread(r,"Rosetta-debug-log"),new ThreadPoolExecutor.DiscardPolicy());
    private static Application app;
    private static File dir;
    private static volatile boolean enabled;
    private static volatile int foreground;
    private static volatile long heartbeat;
    private static volatile String flight="unknown";
    private static Handler main;
    private static final AtomicBoolean pending=new AtomicBoolean();
    private static volatile long lastTap;
    private static final Object disk=new Object();

    static void install(Application context) {
        app=context;
        dir=new File(app.getNoBackupFilesDir(),"diagnostics");
        enabled=app.getSharedPreferences("debug_journal",0).getBoolean("enabled",false);
        main=new Handler(Looper.getMainLooper());
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            private void mark(Activity a,String what){event(a.getClass().getSimpleName()+" "+what);}
            public void onActivityCreated(Activity a,Bundle b){mark(a,"created");}
            public void onActivityStarted(Activity a){foreground++;mark(a,"started");}
            public void onActivityResumed(Activity a){mark(a,"resumed");}
            public void onActivityPaused(Activity a){mark(a,"paused");}
            public void onActivityStopped(Activity a){foreground=Math.max(0,foreground-1);mark(a,"stopped");}
            public void onActivitySaveInstanceState(Activity a,Bundle b){}
            public void onActivityDestroyed(Activity a){mark(a,"destroyed");}
        });
        Thread.UncaughtExceptionHandler previous=Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread,error)->{
            try {
                if (enabled) {
                    StringBuilder report=new StringBuilder("Java crash · "+error.getClass().getName()+" · main="+(thread==main.getLooper().getThread())+" · last DJI "+flight);
                    Throwable cause=error;
                    for (int i=0;cause!=null && i<4;i++,cause=cause.getCause()) {
                        report.append('\n').append(cause.getClass().getName());
                        stack(report,cause.getStackTrace());
                    }
                    append(System.currentTimeMillis(),report.toString());
                }
            } catch (Throwable ignored) {
                // Diagnostics must not replace Android's normal crash handling.
            } finally {
                if (previous!=null) previous.uncaughtException(thread,error);
                else {android.os.Process.killProcess(android.os.Process.myPid());System.exit(10);}
            }
        });
        ScheduledExecutorService watchdog=Executors.newSingleThreadScheduledExecutor(r->new Thread(r,"Rosetta-ui-watchdog"));
        watchdog.scheduleWithFixedDelay(new Runnable() {
            boolean stalled;
            public void run() {
                try {
                    if (!enabled || foreground==0) {stalled=false;return;}
                    if (pending.compareAndSet(false,true)) {
                        heartbeat=SystemClock.uptimeMillis();
                        if (stalled) {event("UI responsive again");stalled=false;}
                        main.post(()->pending.set(false));
                    } else {
                        long delay=SystemClock.uptimeMillis()-heartbeat;
                        if (delay>=2000 && !stalled) {
                            stalled=true;
                            StringBuilder s=new StringBuilder("UI stall >= "+delay+" ms · last DJI "+flight);
                            stack(s,main.getLooper().getThread().getStackTrace());
                            event(s.toString());
                        }
                    }
                } catch (RuntimeException ignored) {}
            }
        },1,1,TimeUnit.SECONDS);
        if (enabled) event("Rosetta "+BuildConfig.VERSION_NAME+" started · Android API "+Build.VERSION.SDK_INT);
    }
    private static void stack(StringBuilder s,StackTraceElement[] frames) {
        for (int i=0;i<frames.length && i<24;i++) s.append("\n  at ").append(frames[i]);
    }
    static boolean enabled() {return enabled;}
    static void flight(String value) {
        if (enabled && !value.equals(flight)) {flight=value;event("DJI "+value);}
    }
    static long touchDown(String screen,MotionEvent event,boolean focus) {
        if (!enabled || (event.getActionMasked()!=MotionEvent.ACTION_DOWN && event.getActionMasked()!=MotionEvent.ACTION_UP
                && event.getActionMasked()!=MotionEvent.ACTION_CANCEL)) return 0;
        long now=SystemClock.uptimeMillis();
        if (event.getActionMasked()==MotionEvent.ACTION_DOWN) lastTap=now;
        if (now-lastTap>60000) return 0;
        event(screen+" touch "+event.getActionMasked()+" received · focus="+focus+" · queued="+Math.max(0,now-event.getEventTime())+" ms");
        return now;
    }
    static void touchDone(String screen,long start,boolean handled) {
        if (start>0) event(screen+" touch dispatched · handled="+handled+" · took="+(SystemClock.uptimeMillis()-start)+" ms");
    }
    static void event(String value) {
        if (!enabled) return;
        long time=System.currentTimeMillis();
        io.execute(()->append(time,value));
    }
    private static void append(long time,String value) {
        if (dir==null) return;
        synchronized (disk) {
            try {
                if (!dir.exists() && !dir.mkdirs()) return;
                File current=new File(dir,"current.log"), previous=new File(dir,"previous.log");
                byte[] entry=(new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS Z",java.util.Locale.US).format(new java.util.Date(time))+" "+value+'\n').getBytes(StandardCharsets.UTF_8);
                if (entry.length>CAP) return;
                if (current.length()+entry.length>CAP && !current.renameTo(previous)) return;
                try (FileOutputStream stream=new FileOutputStream(current,true)) {stream.write(entry);}
            } catch (IOException|RuntimeException ignored) {}
        }
    }
    private static String snapshot() {
        StringBuilder text=new StringBuilder("Rosetta diagnostic report · "+BuildConfig.VERSION_NAME+" · Landing guard diagnostics · Android API "+Build.VERSION.SDK_INT+"\n");
        if (Build.VERSION.SDK_INT>=30) {
            try {
                ActivityManager manager=app.getSystemService(ActivityManager.class);
                for (ApplicationExitInfo exit:manager.getHistoricalProcessExitReasons(app.getPackageName(),0,5)) {
                    text.append("Android process exit: ").append(exitReason(exit.getReason())).append(" · code ")
                        .append(exit.getReason()).append(" · ").append(new java.util.Date(exit.getTimestamp())).append('\n');
                }
            } catch (RuntimeException ignored) {text.append("Android exit history unavailable\n");}
        }
        synchronized (disk) {
            for (String file:new String[]{"previous.log","current.log"}) {
                try (BufferedReader r=new BufferedReader(new InputStreamReader(new FileInputStream(new File(dir,file)),StandardCharsets.UTF_8))) {
                    String line; while ((line=r.readLine())!=null) text.append(line).append('\n');
                } catch (IOException ignored) {}
            }
        }
        return text.toString();
    }
    private static String exitReason(int reason) {
        switch (reason) {
            case ApplicationExitInfo.REASON_CRASH: return "Java crash";
            case ApplicationExitInfo.REASON_CRASH_NATIVE: return "native crash";
            case ApplicationExitInfo.REASON_ANR: return "not responding (ANR)";
            case ApplicationExitInfo.REASON_LOW_MEMORY: return "low memory";
            case ApplicationExitInfo.REASON_USER_REQUESTED: return "user requested";
            default: return "other/unknown";
        }
    }
    public static void showDiagnostics(Activity host) {
        LinearLayout page=new LinearLayout(host);
        page.setOrientation(LinearLayout.VERTICAL);
        addButton(page,"Gesture relay check · offline",()->host.startActivity(new Intent(host,GestureRelayCheckActivity.class)));
        boolean tools=host.getIntent().getBooleanExtra("connection_settings",false);
        if (tools) {
            addButton(page,"DJI Ground Check",()->openTool(host,"ground"));
            addButton(page,"Live Gesture Test",()->openTool(host,"live"));
        } else {
            TextView info=new TextView(host);info.setText(R.string.dji_test_tools_location);page.addView(info);
        }
        Switch enable=new Switch(host);
        enable.setText("Debug logging");enable.setChecked(enabled);
        enable.setOnCheckedChangeListener((view,checked)->{
            enabled=checked;
            app.getSharedPreferences("debug_journal",0).edit().putBoolean("enabled",checked).apply();
            if (checked) {flight="unknown";event("Debug logging enabled");}
        });
        page.addView(enable);
        addButton(page,"View / share debug report",()-> io.execute(()-> {
            String report=snapshot();
            main.post(()-> {
                if (host.isFinishing() || host.isDestroyed()) return;
                ScrollView scroll=new ScrollView(host);
                TextView text=new TextView(host);text.setTextIsSelectable(true);text.setText(report);scroll.addView(text);
                new AlertDialog.Builder(host).setTitle("Debug report").setView(scroll).setNegativeButton("Close",null)
                    .setPositiveButton("Share…",(dialog,which)->host.startActivity(Intent.createChooser(
                            new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,report),"Share debug report"))).show();
            });
        }));
        new AlertDialog.Builder(host).setTitle("Diagnostics").setView(page).setNegativeButton("Close",null).show();
    }
    private static void addButton(LinearLayout page,String title,Runnable run) {
        Button button=new Button(page.getContext());button.setText(title);button.setOnClickListener(v->run.run());page.addView(button);
    }
    private static void openTool(Activity host,String tool) {
        host.setResult(Activity.RESULT_OK,new Intent().putExtra("diagnostics_tool",tool));host.finish();
    }
}
