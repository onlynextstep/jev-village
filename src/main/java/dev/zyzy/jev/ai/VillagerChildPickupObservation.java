package dev.zyzy.jev.ai;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Local slot labels identify frozen offers; original entity identities stay on the server. */
public record VillagerChildPickupObservation(UUID entityId, UUID cityId, long tick, float health, float maxHealth,
                                             int carriedCarrots, int needed, List<Candidate> candidates)
        implements VillagerSnapshot {
    public VillagerChildPickupObservation {
        if (entityId == null || cityId == null || tick < 0 || !Float.isFinite(health)
                || !Float.isFinite(maxHealth) || maxHealth <= 0 || health <= 0 || health > maxHealth
                || carriedCarrots < 0 || carriedCarrots > 512 || needed < 1 || needed > 2
                || candidates == null || candidates.isEmpty() || candidates.size() > 4
                || candidates.stream().anyMatch(candidate -> candidate == null))
            throw new IllegalArgumentException("Invalid bounded child pickup observation");
        candidates = List.copyOf(candidates);
        for (int index = 0; index < candidates.size(); index++) {
            if (candidates.get(index).slot() != index + 1)
                throw new IllegalArgumentException("Child pickup slots must be consecutive and ordered");
        }
    }

    public record Candidate(int slot, String itemId, int count, double distance) {
        public Candidate {
            if (slot < 1 || slot > 4 || !"minecraft:carrot".equals(itemId) || count < 1 || count > 64
                    || !Double.isFinite(distance) || distance < 0 || distance > 4)
                throw new IllegalArgumentException("Invalid bounded child pickup candidate");
        }
    }

    @Override public Action currentAction() { return Action.IDLE; }
    @Override public Set<Action> allowedActions() {
        EnumSet<Action> result = EnumSet.of(Action.IDLE);
        for (Candidate candidate : candidates) result.add(actionForSlot(candidate.slot()));
        return Set.copyOf(result);
    }

    public static Action actionForSlot(int slot) {
        return switch (slot) {
            case 1 -> Action.PICKUP_CHILD_1;
            case 2 -> Action.PICKUP_CHILD_2;
            case 3 -> Action.PICKUP_CHILD_3;
            case 4 -> Action.PICKUP_CHILD_4;
            default -> throw new IllegalArgumentException("Invalid child pickup slot");
        };
    }

    /** Zero means the model explicitly chose to defer; unrelated actions are invalid. */
    public static int slotForAction(Action action) {
        if (action == null) throw new IllegalArgumentException("Missing child pickup action");
        return switch (action) {
            case IDLE -> 0;
            case PICKUP_CHILD_1 -> 1;
            case PICKUP_CHILD_2 -> 2;
            case PICKUP_CHILD_3 -> 3;
            case PICKUP_CHILD_4 -> 4;
            default -> throw new IllegalArgumentException("Not a child pickup action");
        };
    }
}
