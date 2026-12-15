package sq.rogue.rosettadrone;

import org.junit.Test;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import static org.junit.Assert.*;

public class VirtualStickReleaseGuardTest {
    private static final class FakeAdapter implements VirtualStickReleaseGuard.Adapter {
        final List<Boolean> requests = new ArrayList<>();
        final ArrayDeque<VirtualStickReleaseGuard.Result> callbacks = new ArrayDeque<>();
        final ArrayDeque<Runnable> retries = new ArrayDeque<>();
        boolean permitted = true;
        int advanced;
        public boolean mayEnable() { return permitted; }
        public void request(boolean enabled, VirtualStickReleaseGuard.Result result) {
            requests.add(enabled);
            callbacks.addLast(result);
        }
        public void enableAdvancedMode() { advanced++; }
        public void retryLater(Runnable retry) { retries.addLast(retry); }
        void finish(boolean ok) { callbacks.removeFirst().complete(ok); }
        void retry() { retries.removeFirst().run(); }
    }

    @Test public void disableBypassesEnableLockoutAndRetriesOnlyDisable() {
        FakeAdapter a = new FakeAdapter();
        VirtualStickReleaseGuard guard = new VirtualStickReleaseGuard(a);
        a.permitted = false;
        guard.set(true);
        assertTrue(a.requests.isEmpty());
        guard.set(false);
        a.finish(false); a.retry(); a.finish(false); a.retry(); a.finish(false);
        assertEquals(Arrays.asList(false, false, false), a.requests);
        assertTrue(a.retries.isEmpty());
        assertEquals(0, a.advanced);
    }

    @Test public void lateEnableCallbackCannotConfigureAdvancedModeAfterPilotOverride() {
        FakeAdapter a = new FakeAdapter();
        VirtualStickReleaseGuard guard = new VirtualStickReleaseGuard(a);
        guard.set(true);
        a.permitted = false;
        guard.set(false);
        a.finish(true);
        assertEquals(Arrays.asList(true, false), a.requests);
        a.finish(true);
        assertEquals(0, a.advanced);
        assertTrue(a.retries.isEmpty());
    }

    @Test public void queuedEnableRetryIsInvalidatedWhenPilotTakesOver() {
        FakeAdapter a = new FakeAdapter();
        VirtualStickReleaseGuard guard = new VirtualStickReleaseGuard(a);
        guard.set(true);
        a.finish(false);
        a.permitted = false;
        guard.set(false);
        a.finish(true);
        a.retry();
        assertEquals(Arrays.asList(true, false), a.requests);
        assertEquals(0, a.advanced);
    }

    @Test public void normalSuccessfulEnableConfiguresAdvancedMode() {
        FakeAdapter a = new FakeAdapter();
        VirtualStickReleaseGuard guard = new VirtualStickReleaseGuard(a);
        guard.set(true);
        a.finish(true);
        assertEquals(1, a.advanced);
    }
}
