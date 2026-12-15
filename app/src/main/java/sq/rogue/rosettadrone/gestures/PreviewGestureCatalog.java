package sq.rogue.rosettadrone.gestures;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Built-in events from the matching Air Gestures v10 Mapping.kt and Mappings.kt. */
final class PreviewGestureCatalog {
    static final class Entry {
        final String group, id, label;
        final boolean continuous;
        Entry(String group, String id, String label, boolean continuous) {
            this.group = group; this.id = id; this.label = label; this.continuous = continuous;
        }
        PreviewBindings.Event event(String palm) {
            return PreviewBindings.parse(GesturePreviewModel.ACTION, id, palm, continuous ? 1 : null, null);
        }
    }

    private static final List<Entry> ENTRIES = create();
    private static List<Entry> create() {
        List<Entry> items = new ArrayList<>();
        add(items, "Thumb swipes", "swipe_up", "Swipe up", false);
        add(items, "Thumb swipes", "swipe_down", "Swipe down", false);
        add(items, "Thumb swipes", "swipe_left", "Swipe left", false);
        add(items, "Thumb swipes", "swipe_right", "Swipe right", false);
        add(items, "Finger taps and holds", "index_tap", "Index tap", false);
        add(items, "Finger taps and holds", "index_double", "Index double tap", false);
        add(items, "Finger taps and holds", "index_triple", "Index triple tap", false);
        add(items, "Finger taps and holds", "index_hold", "Index hold", false);
        add(items, "Finger taps and holds", "middle_tap", "Middle tap", false);
        add(items, "Finger taps and holds", "middle_double", "Middle double tap", false);
        add(items, "Finger taps and holds", "middle_triple", "Middle triple tap", false);
        add(items, "Finger taps and holds", "middle_hold", "Middle hold", false);
        add(items, "Pinch drags", "index_drag_left", "Index drag left", false);
        add(items, "Pinch drags", "index_drag_right", "Index drag right", false);
        add(items, "Pinch drags", "index_drag_toward", "Index drag toward", false);
        add(items, "Pinch drags", "index_drag_away", "Index drag away", false);
        add(items, "Pinch drags", "index_drag_up", "Index drag up", false);
        add(items, "Pinch drags", "index_drag_down", "Index drag down", false);
        add(items, "Pinch drags", "middle_drag_left", "Middle drag left", false);
        add(items, "Pinch drags", "middle_drag_right", "Middle drag right", false);
        add(items, "Pinch drags", "middle_drag_toward", "Middle drag toward", false);
        add(items, "Pinch drags", "middle_drag_away", "Middle drag away", false);
        add(items, "Pinch drags", "middle_drag_up", "Middle drag up", false);
        add(items, "Pinch drags", "middle_drag_down", "Middle drag down", false);
        add(items, "Sliders and dials", "dial", "Index dial", true);
        add(items, "Sliders and dials", "middle_dial", "Middle dial", true);
        for (String finger : new String[]{"Index", "Middle"}) {
            String prefix = finger.equals("Index") ? "index_" : "middle_";
            add(items, "Sliders and dials", prefix + "left_right", finger + " slider · Left/right", true);
            add(items, "Sliders and dials", prefix + "toward_away", finger + " slider · Toward/away", true);
            add(items, "Sliders and dials", prefix + "up_down", finger + " slider · Up/down", true);
        }
        return Collections.unmodifiableList(items);
    }

    private static void add(List<Entry> items, String group, String id, String label, boolean continuous) {
        items.add(new Entry(group, id, label, continuous));
    }

    static List<Entry> matching(boolean continuous) {
        List<Entry> result = new ArrayList<>();
        for (Entry entry : ENTRIES) if (entry.continuous == continuous) result.add(entry);
        return result;
    }

    static String label(String key) {
        for (Entry entry : ENTRIES)
            if (key.equals((entry.continuous ? "step/" : "gesture/") + entry.id)) return entry.label;
        return null;
    }
}
