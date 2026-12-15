package sq.rogue.rosettadrone.gestures;

import android.content.Context;
import android.content.SharedPreferences;
import androidx.appcompat.app.AlertDialog;
import androidx.preference.PreferenceManager;
import sq.rogue.rosettadrone.BandTakeoffGesture;
import sq.rogue.rosettadrone.BandLandingGesture;

/** Shared picker for the actual aircraft, independent of preview and rehearsal. */
public final class BandGestureSettings {
    private BandGestureSettings() {}

    private static SharedPreferences prefs(Context context) {
        return PreferenceManager.getDefaultSharedPreferences(context);
    }

    public static String row(Context context, boolean landing) {
        SharedPreferences p=prefs(context);
        return landing
                ? "Landing gesture · "+BandLandingGesture.stored(p.getString(BandLandingGesture.PREFERENCE,null)).label
                : "Takeoff gesture · "+BandTakeoffGesture.stored(p.getString(BandTakeoffGesture.PREFERENCE,null)).label;
    }

    public static void pick(Context context, boolean landing, Runnable saved) {
        SharedPreferences p=prefs(context);
        String key=landing ? BandLandingGesture.PREFERENCE : BandTakeoffGesture.PREFERENCE;
        Enum<?>[] choices=landing ? BandLandingGesture.values() : BandTakeoffGesture.values();
        String previous=landing ? BandLandingGesture.stored(p.getString(key,null)).name()
                : BandTakeoffGesture.stored(p.getString(key,null)).name();
        String[] labels=new String[choices.length];
        String[] warnings=new String[choices.length];
        int checked=-1;
        for (int i=0;i<choices.length;i++) {
            Enum<?> choice=choices[i];
            if (choice.name().equals(previous)) checked=i;
            if (landing) {
                BandLandingGesture g=(BandLandingGesture)choice;
                labels[i]=g.label;
                warnings[i]=LiveGestureInput.conflictingAction(p.getString(LiveGestureInput.PROFILE_KEY,null),g.eventId(),g.requiredPalm());
            } else {
                BandTakeoffGesture g=(BandTakeoffGesture)choice;
                labels[i]=g.label;
                warnings[i]=LiveGestureInput.conflictingAction(p.getString(LiveGestureInput.PROFILE_KEY,null),g.eventId(),null);
            }
        }
        String[] list=labels.clone();
        for (int i=0;i<list.length;i++) if (warnings[i]!=null) list[i]+=" · also used for "+warnings[i];
        new AlertDialog.Builder(context).setTitle(landing ? "Landing gesture · Aircraft" : "Takeoff gesture · Aircraft")
                .setSingleChoiceItems(list,checked,(d,which)->{
                    d.dismiss();
                    String detail=landing ? "In flight, repeat the gesture within 4 s to confirm landing."
                            : "Works only after arming gesture takeoff on the Drone screen.";
                    if ("OFF".equals(choices[which].name())) detail="This gesture command will be disabled.";
                    if (warnings[which]!=null) detail+="\n\nThis gesture also controls "+warnings[which]+". "
                            +(landing ? "While flying or confirming touchdown, landing takes priority."
                            : "Only during the takeoff arming window does takeoff take priority.");
                    new AlertDialog.Builder(context).setTitle(labels[which]).setMessage(detail)
                            .setNegativeButton("Cancel",null).setPositiveButton("Save",(confirm,w)->{
                                p.edit().putString(key,choices[which].name()).apply();
                                saved.run();
                            }).show();
                }).setNegativeButton("Cancel",null).show();
    }
}
