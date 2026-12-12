package dev.zyzy.jev.ai;

import java.util.UUID;
import java.util.Set;
import dev.zyzy.jev.memory.MemorySnapshot;

/** Captured on the server thread. Contains no mutable Minecraft objects. */
public record Observation(UUID entityId, long tick, float health, float maxHealth,
                          UUID targetId, double targetDistance, boolean targetVisible,
                          Action currentAction, Set<Action> allowedActions, int visibleAllies,
                          boolean recentlyAttacked, MemorySnapshot memory) {
    public Observation {
        memory = java.util.Objects.requireNonNull(memory);
        allowedActions = Set.copyOf(allowedActions);
        if (!allowedActions.contains(Action.IDLE) || visibleAllies < 0 || visibleAllies > 16)
            throw new IllegalArgumentException("Bounded candidates must include IDLE");
    }
    public Observation(UUID entityId, long tick, float health, float maxHealth,
                       UUID targetId, double targetDistance, boolean targetVisible,
                       Action currentAction, Set<Action> allowedActions, int visibleAllies, boolean recentlyAttacked) {
        this(entityId, tick, health, maxHealth, targetId, targetDistance, targetVisible,
                currentAction, allowedActions, visibleAllies, recentlyAttacked, MemorySnapshot.neutral());
    }
    public Observation(UUID entityId, long tick, float health, float maxHealth,
                       UUID targetId, double targetDistance, boolean targetVisible,
                       Action currentAction, Set<Action> allowedActions, int visibleAllies) {
        this(entityId, tick, health, maxHealth, targetId, targetDistance, targetVisible,
                currentAction, allowedActions, visibleAllies, false);
    }
    public Observation(UUID entityId, long tick, float health, float maxHealth,
                       UUID targetId, double targetDistance, boolean targetVisible, Action currentAction) {
        this(entityId, tick, health, maxHealth, targetId, targetDistance, targetVisible,
                currentAction, Action.basicActions(), 0);
    }
    public boolean hasTarget() { return targetId != null; }
}
