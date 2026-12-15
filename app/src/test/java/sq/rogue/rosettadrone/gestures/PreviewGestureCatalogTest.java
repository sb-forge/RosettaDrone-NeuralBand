package sq.rogue.rosettadrone.gestures;

import java.util.HashSet;
import java.util.Set;
import org.junit.Test;
import static org.junit.Assert.*;
import static sq.rogue.rosettadrone.gestures.PreviewBindings.Action.*;

public class PreviewGestureCatalogTest {
    @Test public void allCatalogEntriesRoundTripWithEveryPalmOption() {
        Set<String> keys = new HashSet<>();
        for (boolean continuous : new boolean[]{false, true}) {
            assertEquals(continuous ? 8 : 24, PreviewGestureCatalog.matching(continuous).size());
            for (PreviewGestureCatalog.Entry entry : PreviewGestureCatalog.matching(continuous)) {
                assertTrue(keys.add(entry.id));
                for (String palm : new String[]{null, "down", "sideways", "up"}) {
                    PreviewBindings.Event event = entry.event(palm);
                    assertNotNull(event);
                    assertEquals(continuous, event.steps != 0);
                    assertEquals(entry.label, PreviewGestureCatalog.label(event.base));
                    assertEquals(palm, event.palm);
                    assertTrue(new PreviewBindings().bind(event, continuous ? SLIDE_SIDEWAYS : STRAFE_LEFT, true));
                }
            }
        }
    }

    @Test public void assigningCatalogPalmMatchesRealBroadcastWithoutReplacingGenericRule() {
        PreviewBindings c = new PreviewBindings();
        for (PreviewGestureCatalog.Entry entry : PreviewGestureCatalog.matching(false)) {
            if (entry.id.equals("swipe_right")) assertTrue(c.bind(entry.event("sideways"), STRAFE_RIGHT, true));
        }
        assertEquals(STRAFE_RIGHT, c.resolve(PreviewBindings.parse(GesturePreviewModel.ACTION, "swipe_right", "sideways", null, null)));
        assertEquals(CLIMB, c.resolve(PreviewBindings.parse(GesturePreviewModel.ACTION, "swipe_right", "down", null, null)));
        assertEquals(RIGHT, c.resolve(PreviewBindings.parse(GesturePreviewModel.ACTION, "swipe_right", null, null, null)));
    }
}
