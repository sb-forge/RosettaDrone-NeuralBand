package sq.rogue.rosettadrone.gestures;

import java.util.LinkedHashMap;
import java.util.Map;
import org.json.JSONException;
import org.json.JSONObject;
import java.util.Iterator;

/** Maps events to actions in the local preview. Exact palm bindings beat generic bindings. */
final class PreviewBindings {
    static final String STORAGE_KEY = "air_preview_binding_config_v1";

    enum Action {
        START("Start virtual motors", "", 0, 0), WRIST("Toggle wrist control", "cm/s max per axis", 65, 150),
        LAND("Auto-land (rehearsal)", "", 0, 0),
        FORWARD("Forward", "cm", 20, 500), BACK("Backward", "cm", 20, 500),
        STRAFE_LEFT("Slide left", "cm", 20, 500), STRAFE_RIGHT("Slide right", "cm", 20, 500),
        CLIMB("Climb", "cm", 20, 500), DESCEND("Descend", "cm", 20, 500),
        LEFT("Turn left", "°", 10, 180), RIGHT("Turn right", "°", 10, 180),
        SLIDE_FORWARD("Slider · forward / back", "cm/s per click", 20, 75),
        SLIDE_SIDEWAYS("Slider · right / left", "cm/s per click", 20, 75),
        SLIDE_VERTICAL("Slider · up / down", "cm/s per click", 20, 75);
        final String label, unit;
        final int initial, max;
        Action(String label, String unit, int initial, int max) {
            this.label=label; this.unit=unit; this.initial=initial; this.max=max;
        }
        boolean slider() { return name().startsWith("SLIDE_"); }
    }

    static final class Event {
        final String base, palm;
        final int steps;
        Event(String base, String palm, int steps) { this.base=base; this.palm=palm; this.steps=steps; }
        String key(boolean exact) { return base + (exact && palm != null ? "@" + palm : ""); }
    }

    static Event parse(String action, Object gesture, Object palm, Object steps, Object name) {
        if (!GesturePreviewModel.ACTION.equals(action) || !(gesture instanceof String)) return null;
        String id = (String) gesture;
        if (!id.matches("[a-z][a-z0-9_]{0,63}")) return null;
        if (palm != null && !"down".equals(palm) && !"sideways".equals(palm) && !"up".equals(palm)) return null;
        if (steps != null && !(steps instanceof Integer)) return null;
        int n = steps == null ? 0 : (Integer)steps;
        if ("drawing".equals(id) || "sequence".equals(id)) {
            if (!(name instanceof String) || ((String) name).trim().isEmpty() || ((String) name).length() > 200 || n != 0) return null;
            // Hex-encode names so arbitrary user punctuation cannot collide with key delimiters.
            StringBuilder hex = new StringBuilder();
            String value = (String) name;
            for (int i=0; i<value.length(); i++) hex.append(Integer.toHexString(value.charAt(i) + 65536).substring(1));
            id += ":" + hex;
        }
        return new Event((n == 0 ? "gesture/" : "step/") + id, (String)palm, n);
    }

    static String label(String key) {
        int at = key.indexOf('@');
        String base = at < 0 ? key : key.substring(0, at);
        String canonical = PreviewGestureCatalog.label(base);
        if (canonical != null) return canonical + (at < 0 ? "" : " · " + palmLabel(key.substring(at + 1)));
        String id = key.substring(key.indexOf('/')+1).replaceFirst("@", " · palm ");
        int colon = id.indexOf(':');
        if (colon < 0) return id.replace('_',' ');
        StringBuilder value = new StringBuilder(id.substring(0,colon)).append(": ");
        try {
            for (int i=colon+1; i<id.length(); i+=4) value.append((char)Integer.parseInt(id.substring(i,i+4),16));
            return value.toString();
        } catch (RuntimeException corrupt) { return id; }
    }

    private static String palmLabel(String palm) {
        return "sideways".equals(palm) ? "Sideways" : "Palm " + palm;
    }

    final Map<String,Action> rules = new LinkedHashMap<>();
    final Map<Action,Integer> values = new LinkedHashMap<>();
    private final boolean rehearsal;
    PreviewBindings() { this(false); }
    PreviewBindings(boolean rehearsal) { this.rehearsal = rehearsal; restore(); }
    boolean rehearsal() { return rehearsal; }
    boolean permits(Action a) {
        return rehearsal ? a != Action.WRIST && (!a.slider() || a==Action.SLIDE_VERTICAL) : a != Action.LAND;
    }
    void restore() {
        rules.clear(); values.clear();
        rules.put("gesture/index_double", Action.START);
        if (!rehearsal) rules.put("gesture/index_hold", Action.WRIST);
        rules.put("gesture/swipe_up", Action.FORWARD);
        rules.put("gesture/swipe_down", Action.BACK);
        rules.put("gesture/swipe_left", Action.LEFT);
        rules.put("gesture/swipe_right", Action.RIGHT);
        rules.put("gesture/swipe_left@down", Action.DESCEND);
        rules.put("gesture/swipe_right@down", Action.CLIMB);
        if (rehearsal) {
            rules.put("gesture/swipe_down@down", Action.LAND);
            rules.put("step/middle_left_right", Action.SLIDE_VERTICAL);
        } else {
            rules.put("step/index_left_right", Action.SLIDE_FORWARD);
            rules.put("step/middle_left_right", Action.SLIDE_VERTICAL);
        }
    }
    Action resolve(Event e) {
        if (e == null) return null;
        Action a = rules.get(e.key(true));
        return a == null ? rules.get(e.base) : a;
    }
    boolean bind(Event e, Action a, boolean palmSpecific) {
        if (e == null || a == null || !permits(a) || a.slider() != (e.steps != 0)) return false;
        rules.put(e.key(palmSpecific), a);
        return true;
    }
    String serialize() {
        JSONObject out=new JSONObject(), r=new JSONObject(), v=new JSONObject();
        try {
            for(Map.Entry<String,Action> e:rules.entrySet())r.put(e.getKey(),e.getValue().name());
            for(Map.Entry<Action,Integer> e:values.entrySet())v.put(e.getKey().name(),e.getValue());
            out.put("rules",r); out.put("values",v); if (rehearsal) out.put("verticalSlider",true);
        } catch(JSONException impossible) { throw new IllegalStateException(impossible); }
        return out.toString();
    }
    void load(String json) {
        try {
            JSONObject saved=new JSONObject(json), r=saved.getJSONObject("rules"), v=saved.getJSONObject("values");
            Map<String,Action> parsed=new LinkedHashMap<>();
            for(Iterator<String> it=r.keys();it.hasNext();) {
                String key=it.next();
                if(!key.matches("(gesture|step)/[a-z][a-z0-9_]{0,63}(:([a-f0-9]{4}){1,200})?(@(down|sideways|up))?")) continue;
                try {
                    Action a=Action.valueOf(r.getString(key));
                    if(permits(a) && a.slider()==key.startsWith("step/")) parsed.put(key,a);
                } catch(IllegalArgumentException ignored) { /* allow newer settings with unknown actions */ }
            }
            if (rehearsal && !saved.optBoolean("verticalSlider")) parsed.putIfAbsent("step/middle_left_right",Action.SLIDE_VERTICAL);
            rules.clear(); rules.putAll(parsed); values.clear();
            for(Action a:Action.values()) setValue(a,v.optInt(a.name(),0));
        } catch(JSONException ignored) { restore(); }
    }
    int value(Action a) { return values.getOrDefault(a, a.initial); }
    boolean setValue(Action a, int n) {
        if (!permits(a) || a.max == 0 || n < 1 || n > a.max) return false;
        values.put(a,n); return true;
    }
}
