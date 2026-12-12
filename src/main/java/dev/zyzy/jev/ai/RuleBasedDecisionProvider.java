package dev.zyzy.jev.ai;

import java.util.concurrent.CompletableFuture;

public final class RuleBasedDecisionProvider implements DecisionProvider {
    public Decision evaluate(Observation o) {
        Action action;
        if (!o.hasTarget()) {
            action = firstAllowed(o, Action.REGROUP, Action.PATROL);
        } else if (requiresRetreat(o)) {
            // Hysteresis prevents oscillation at the retreat threshold.
            action = firstAllowed(o, Action.RETREAT, Action.REGROUP);
        } else if (o.targetVisible() && o.targetDistance() <= 8.0 && o.allowedActions().contains(Action.ATTACK)) {
            action = Action.ATTACK;
        } else {
            // Stable per-entity side selection avoids flickering and splits a local group.
            boolean left = (o.entityId().getLeastSignificantBits() & 1L) == 0;
            action = firstAllowed(o, left ? Action.FLANK_LEFT : Action.FLANK_RIGHT,
                    left ? Action.FLANK_RIGHT : Action.FLANK_LEFT, Action.CHASE);
        }
        return new Decision(action, 1.0, "rule-based");
    }
    public static boolean requiresRetreat(Observation observation) {
        return observation.hasTarget() && (observation.recentlyAttacked()
                || observation.memory().wary()
                || observation.health() <= observation.maxHealth() * 0.30f
                || observation.currentAction() == Action.RETREAT && observation.health() < observation.maxHealth() * 0.50f);
    }

    private static Action firstAllowed(Observation observation, Action... preferences) {
        for (Action action : preferences) if (observation.allowedActions().contains(action)) return action;
        return Action.IDLE; // Observation requires this safe candidate.
    }

    @Override
    public CompletableFuture<Decision> decide(Observation observation) {
        return CompletableFuture.completedFuture(evaluate(observation));
    }
}
