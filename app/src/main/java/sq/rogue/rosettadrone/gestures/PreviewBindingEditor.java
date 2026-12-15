package sq.rogue.rosettadrone.gestures;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.InputType;
import android.widget.*;
import androidx.appcompat.app.AlertDialog;
import androidx.preference.PreferenceManager;
import java.util.ArrayList;
import java.util.Locale;
import java.util.Map;
import java.util.List;

/** A panel rather than a modal dialog during learning, so the preview keeps window focus. */
final class PreviewBindingEditor {
    final LinearLayout panel;
    private final Context context;
    private final String storageKey;
    private final PreviewBindings config;
    private final SharedPreferences preferences;
    private final Runnable done;
    private PreviewBindings.Action selected;
    private PreviewBindings.Event captured;
    private boolean learning;
    private boolean exact;
    private TextView prompt;

    PreviewBindingEditor(Context context, PreviewBindings config, Runnable done) {
        this.context=context; this.config=config; this.done=done;
        storageKey = config.rehearsal() ? "air_rehearsal_binding_config_v1" : PreviewBindings.STORAGE_KEY;
        preferences=PreferenceManager.getDefaultSharedPreferences(context);
        panel=new LinearLayout(context); panel.setOrientation(LinearLayout.VERTICAL);
        String saved=preferences.getString(storageKey,null);
        if(saved!=null) config.load(saved);
    }

    private void save() { preferences.edit().putString(storageKey,config.serialize()).apply(); }
    void open() { showActions(); }
    void cancelListen() { if (learning) { learning=false; captured=null; showAction(); } }

    void receive(PreviewBindings.Event e) {
        if (!learning || captured != null || e == null) return;
        if (selected.slider() != (e.steps != 0)) {
            prompt.setText(selected.slider() ? "That was a discrete gesture. Move a slider or dial instead." :
                    "That was a continuous input. Try a tap, hold, swipe, drawing or sequence.");
            return;
        }
        captured=e; exact=e.palm!=null; showAction();
    }
    int dp(int n) { return Math.round(n*context.getResources().getDisplayMetrics().density); }
    private TextView label(String text, int sp) {
        TextView v=new TextView(context); v.setText(text); v.setTextSize(sp); v.setPadding(0,dp(6),0,dp(6));
        panel.addView(v); return v;
    }
    private void button(String text, Runnable click) {
        Button b=new Button(context); b.setText(text); b.setAllCaps(false); b.setOnClickListener(v -> click.run()); panel.addView(b);
    }
    private String bindings(PreviewBindings.Action a) {
        ArrayList<String> names=new ArrayList<>();
        for (Map.Entry<String,PreviewBindings.Action> entry:config.rules.entrySet())
            if(entry.getValue()==a) names.add(PreviewBindings.label(entry.getKey()));
        return names.isEmpty()?"Not assigned":android.text.TextUtils.join(", ",names);
    }
    private String amount(PreviewBindings.Action a) { return a.max>0 ? " · "+config.value(a)+" "+a.unit : ""; }
    private void showActions() {
        selected=null; captured=null; learning=false;
        panel.removeAllViews();
        label(config.rehearsal() ? "Flight rehearsal controls" : "Gesture controls",24);
        label("Choose a simulator action, then pick a gesture or learn one from Air Gestures. Your settings are saved on this phone.",14);
        button(config.rehearsal() ? "Back to rehearsal" : "Back to simulation",done);
        if (!config.rehearsal()) {
            label("Aircraft · settings only",17);
            button(BandGestureSettings.row(context,false),()->BandGestureSettings.pick(context,false,this::showActions));
            button(BandGestureSettings.row(context,true),()->BandGestureSettings.pick(context,true,this::showActions));
            label("Simulator and shared movement profile",17);
        }
        for(PreviewBindings.Action a:PreviewBindings.Action.values()) {
            if (!config.permits(a)) continue;
            button(a.label+amount(a)+"\n"+bindings(a), () -> { selected=a; showAction(); });
        }
        button("Restore default controls", () -> new AlertDialog.Builder(context).setTitle("Restore default controls?")
                .setMessage("This replaces all learned gestures and values with the defaults.")
                .setNegativeButton("Cancel",null).setPositiveButton("Restore",(d,w)->{config.restore();save();showActions();}).show());
    }
    private void showAction() {
        panel.removeAllViews();
        label(selected.label+amount(selected),22);
        if (learning) {
            if (captured==null) {
                prompt=label(selected.slider()?"Move a slider or dial assigned to Send to automation.":
                        "Perform a gesture assigned to Send to automation.",16);
            } else {
                String key=captured.key(exact);
                label("Captured: "+PreviewBindings.label(key),16);
                if(captured.palm!=null) {
                    CheckBox palm=new CheckBox(context); palm.setText("Only this palm orientation"); palm.setChecked(exact);
                    palm.setOnCheckedChangeListener((b,on)->{exact=on;showAction();}); panel.addView(palm);
                }
                PreviewBindings.Action old=config.rules.get(key);
                if(old!=null && old!=selected) label("Currently assigned to "+old.label+". Saving moves this binding.",14);
                if(!exact && captured.palm!=null) label("Palm-specific bindings still take precedence over a generic binding.",14);
                button("Save gesture",()->{config.bind(captured,selected,exact); save(); learning=false;captured=null;showAction();});
                button("Try another gesture",()->{captured=null;showAction();});
            }
            button("Cancel learning",()->{learning=false;captured=null;showAction();});
            return;
        }
        button("All actions",this::showActions);
        if (selected.slider()) {
            label("Each click away from zero changes speed, not distance. The model keeps moving until you return to zero or release the pinch. Adjust the starting angle in Air Gestures → Drags → Sliders.", 14);
        }
        if(selected.max>0) button(selected.slider() ? "Change speed per click" : "Change value",this::editValue);
        label("Assigned: "+bindings(selected),15);
        button("Choose from list", this::pickFromCatalog);
        button("Learn gesture",()->{learning=true; captured=null; showAction();});
        for (Map.Entry<String,PreviewBindings.Action> e:config.rules.entrySet()) {
            if (e.getValue()!=selected) continue;
            String key=e.getKey();
            button("Remove · "+PreviewBindings.label(key),()->{config.rules.remove(key); save(); showAction();});
        }
    }

    private void pickFromCatalog() {
        List<PreviewGestureCatalog.Entry> entries = PreviewGestureCatalog.matching(selected.slider());
        List<String> groups = new ArrayList<>();
        for (PreviewGestureCatalog.Entry entry : entries) if (!groups.contains(entry.group)) groups.add(entry.group);
        if (!selected.slider()) groups.add("Custom drawing or sequence");
        if (groups.size() == 1) { pickEntry(entries, groups.get(0)); return; }
        new AlertDialog.Builder(context).setTitle("Choose gesture group")
                .setItems(groups.toArray(new String[0]), (d, which) -> {
                    if (which == groups.size() - 1 && !selected.slider()) pickNamedType();
                    else pickEntry(entries, groups.get(which));
                }).setNegativeButton("Cancel", null).show();
    }

    private void pickEntry(List<PreviewGestureCatalog.Entry> all, String group) {
        List<PreviewGestureCatalog.Entry> entries = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (PreviewGestureCatalog.Entry entry : all) if (entry.group.equals(group)) {
            entries.add(entry); names.add(entry.label);
        }
        new AlertDialog.Builder(context).setTitle(group).setItems(names.toArray(new String[0]), (d, which) -> {
            PreviewGestureCatalog.Entry entry = entries.get(which);
            String[] palms = {null, "down", "sideways", "up"};
            String[] labels = {"Any orientation", "Palm down", "Sideways", "Palm up"};
            for (int i = 0; i < palms.length; i++) {
                PreviewBindings.Action old = config.rules.get(entry.event(palms[i]).key(true));
                if (old != null) labels[i] += " · " + old.label;
            }
            new AlertDialog.Builder(context).setTitle(entry.label + " · Palm orientation")
                    .setItems(labels, (p, at) -> confirmChoice(entry.event(palms[at])))
                    .setNegativeButton("Cancel", null).show();
        }).setNegativeButton("Cancel", null).show();
    }

    private void pickNamedType() {
        String[] types = {"Drawing", "Sequence"};
        new AlertDialog.Builder(context).setTitle("Custom drawing or sequence").setItems(types, (d, which) -> {
            EditText input = new EditText(context);
            input.setSingleLine(true);
            input.setHint("Exact name in Air Gestures");
            AlertDialog dialog = new AlertDialog.Builder(context).setTitle(types[which])
                    .setMessage("Enter the name exactly as it appears in Air Gestures, or use Learn gesture instead.")
                    .setView(input).setNegativeButton("Cancel", null).setPositiveButton("Next", null).create();
            dialog.show();
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                PreviewBindings.Event event = PreviewBindings.parse(GesturePreviewModel.ACTION,
                        which == 0 ? "drawing" : "sequence", null, null, input.getText().toString());
                if (event == null) { input.setError("Enter a name (1–200 characters)"); return; }
                dialog.dismiss(); confirmChoice(event);
            });
        }).setNegativeButton("Cancel", null).show();
    }

    private void confirmChoice(PreviewBindings.Event event) {
        String key = event.key(true);
        PreviewBindings.Action old = config.rules.get(key);
        String detail = PreviewBindings.label(key) + " → " + selected.label;
        if (old != null && old != selected) detail += "\n\nSaving moves this binding from " + old.label + ".";
        if (event.palm == null && (config.rules.containsKey(event.base + "@down")
                || config.rules.containsKey(event.base + "@sideways") || config.rules.containsKey(event.base + "@up"))) {
            detail += "\n\nExisting palm-specific bindings still take precedence.";
        }
        new AlertDialog.Builder(context).setTitle("Assign gesture?").setMessage(detail)
                .setNegativeButton("Cancel", null).setPositiveButton("Save", (d, w) -> {
                    if (config.bind(event, selected, true)) save();
                    showAction();
                }).show();
    }

    private void editValue() {
        EditText input=new EditText(context); input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setText(String.valueOf(config.value(selected))); input.selectAll();
        AlertDialog dialog=new AlertDialog.Builder(context).setTitle(selected.label)
                .setMessage(String.format(Locale.getDefault(),"Choose 1–%d %s",selected.max,selected.unit))
                .setView(input).setNegativeButton("Cancel",null).setPositiveButton("Save",null).create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            int n; try { n=Integer.parseInt(input.getText().toString()); } catch(NumberFormatException e) {n=0;}
            if(!config.setValue(selected,n)) {input.setError("Enter a value in range");return;}
            save(); dialog.dismiss(); showAction();
        });
    }
}
