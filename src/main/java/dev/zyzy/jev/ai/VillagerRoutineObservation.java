package dev.zyzy.jev.ai;

import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** No world, entity or POI reference crosses the async boundary. */
public record VillagerRoutineObservation(UUID entityId, long tick, float health, float maxHealth,
                                         Action currentAction, Action scheduledAction,
                                         double siteDistance, Set<Action> allowedActions)
        implements VillagerSnapshot {
    public VillagerRoutineObservation {
        Objects.requireNonNull(entityId);
        Objects.requireNonNull(currentAction);
        Objects.requireNonNull(scheduledAction);
        allowedActions = Set.copyOf(allowedActions);
        if (!Float.isFinite(health) || !Float.isFinite(maxHealth) || maxHealth <= 0
                || scheduledAction != Action.WORK && scheduledAction != Action.GO_HOME
                || currentAction != Action.IDLE && currentAction != Action.WORK && currentAction != Action.GO_HOME
                || !Double.isFinite(siteDistance) || siteDistance <= 0
                || !allowedActions.equals(Set.of(Action.IDLE, scheduledAction)))
            throw new IllegalArgumentException("Invalid bounded villager routine observation");
    }
}
