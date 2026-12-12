package dev.zyzy.jev.ai;

import org.junit.jupiter.api.Test;
import java.util.Set;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class VillagerObservationTest {
    @Test void onlyVillageDangerActionsCanBeOffered() {
        var id = UUID.randomUUID();
        assertThrows(IllegalArgumentException.class, () -> new VillagerObservation(id, 1, 20, 20,
                true, false, false, Double.NaN, Action.FLEE, Set.of(Action.FLEE, Action.ATTACK)));
        assertThrows(IllegalArgumentException.class, () -> new VillagerObservation(id, 1, 20, 20,
                true, false, false, Double.NaN, Action.FLEE, Set.of(Action.FLEE, Action.GO_HOME)));
        var observation = new VillagerObservation(id, 1, 20, 20,
                true, false, false, Double.NaN, Action.FLEE, Set.of(Action.FLEE));
        assertTrue(observation.inDanger());
        assertFalse(observation.homeKnown());
    }

    @Test void routineObservationNeverOffersCombatOrAnUnvalidatedDestination() {
        UUID id = UUID.randomUUID();
        assertThrows(IllegalArgumentException.class, () -> new VillagerRoutineObservation(id, 3, 20, 20,
                Action.IDLE, Action.WORK, 12, Set.of(Action.IDLE, Action.WORK, Action.ATTACK)));
        assertThrows(IllegalArgumentException.class, () -> new VillagerRoutineObservation(id, 3, 20, 20,
                Action.IDLE, Action.GO_HOME, Double.NaN, Set.of(Action.IDLE, Action.GO_HOME)));
        assertThrows(IllegalArgumentException.class, () -> new VillagerRoutineObservation(id, 3, 20, 20,
                Action.IDLE, Action.WORK, 12, Set.of(Action.IDLE, Action.GO_HOME)));
        assertEquals(Set.of(Action.IDLE, Action.WORK), new VillagerRoutineObservation(id, 3, 20, 20,
                Action.IDLE, Action.WORK, 12, Set.of(Action.IDLE, Action.WORK)).allowedActions());
    }
}
