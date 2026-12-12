package dev.zyzy.jev.ai;

import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** Immutable server-thread snapshot; no entity, position or Brain reference leaves the thread. */
public record VillagerObservation(UUID entityId, long tick, float health, float maxHealth,
                                  boolean hostileNearby, boolean recentlyHurt,
                                  boolean homeKnown, double homeDistance,
                                  Action currentAction, Set<Action> allowedActions) implements VillagerSnapshot {
    public VillagerObservation {
        Objects.requireNonNull(entityId);
        Objects.requireNonNull(currentAction);
        allowedActions = Set.copyOf(allowedActions);
        if (!Float.isFinite(health) || !Float.isFinite(maxHealth) || maxHealth <= 0
                || currentAction != Action.IDLE && currentAction != Action.FLEE && currentAction != Action.GO_HOME
                || !allowedActions.contains(Action.FLEE)
                || allowedActions.stream().anyMatch(a -> a != Action.FLEE && a != Action.GO_HOME)
                || (allowedActions.contains(Action.GO_HOME) != homeKnown)
                || (homeKnown && (!Double.isFinite(homeDistance) || homeDistance < 0)))
            throw new IllegalArgumentException("Invalid bounded villager observation");
    }

    public boolean inDanger() { return hostileNearby || recentlyHurt; }
}
