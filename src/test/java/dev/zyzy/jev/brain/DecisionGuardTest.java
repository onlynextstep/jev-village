package dev.zyzy.jev.brain;

import dev.zyzy.jev.ai.*;
import org.junit.jupiter.api.Test;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class DecisionGuardTest {
    @Test void acceptsFreshMatchingRequest() {
        var guard = new DecisionGuard();
        var o = new Observation(UUID.randomUUID(), 100, 24, 24, UUID.randomUUID(), 5, true, Action.IDLE);
        long token = guard.begin();
        assertTrue(guard.accepts(token, o, 110, o.targetId(), true));
        assertFalse(guard.accepts(token, o, 141, o.targetId(), true));
        assertFalse(guard.accepts(token, o, 99, o.targetId(), true));
        assertFalse(guard.accepts(token, o, 110, UUID.randomUUID(), true));
        assertFalse(guard.accepts(token, o, 110, o.targetId(), false));
        guard.invalidate();
        assertFalse(guard.accepts(token, o, 110, o.targetId(), true));
    }
    @Test void newerRequestSupersedesOlderRequest() {
        var guard = new DecisionGuard();
        var o = new Observation(UUID.randomUUID(), 100, 24, 24, null, 0, false, Action.IDLE);
        long older = guard.begin();
        long newer = guard.begin();
        assertFalse(guard.accepts(older, o, 100, null, true));
        assertTrue(guard.accepts(newer, o, 100, null, true));
    }
}
