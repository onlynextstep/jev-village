package dev.zyzy.jev.ai;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** A bounded local navigation offer. Choosing a slot does not authorize item transfer. */
public record VillagerChildApproachObservation(UUID entityId, UUID cityId, long tick, float health, float maxHealth,
                                               int carriedCarrots, int needed, List<Candidate> candidates)
        implements VillagerSnapshot {
    public VillagerChildApproachObservation {
        if (entityId == null || cityId == null || tick < 0 || !Float.isFinite(health)
                || !Float.isFinite(maxHealth) || maxHealth <= 0 || health <= 0 || health > maxHealth
                || carriedCarrots < 0 || carriedCarrots > 512 || needed < 1 || needed > 2
                || candidates == null || candidates.isEmpty() || candidates.size() > 4
                || candidates.stream().anyMatch(candidate -> candidate == null))
            throw new IllegalArgumentException("Invalid bounded child approach observation");
        candidates = List.copyOf(candidates);
        for (int index = 0; index < candidates.size(); index++) {
            if (candidates.get(index).slot() != index + 1)
                throw new IllegalArgumentException("Child approach slots must be consecutive and ordered");
        }
    }

    public record Candidate(int slot, String itemId, int count, double distance) {
        public Candidate {
            if (slot < 1 || slot > 4 || !"minecraft:carrot".equals(itemId) || count < 1 || count > 64
                    || !Double.isFinite(distance) || distance < 0 || distance > 16)
                throw new IllegalArgumentException("Invalid bounded child approach candidate");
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
            case 1 -> Action.APPROACH_CHILD_1;
            case 2 -> Action.APPROACH_CHILD_2;
            case 3 -> Action.APPROACH_CHILD_3;
            case 4 -> Action.APPROACH_CHILD_4;
            default -> throw new IllegalArgumentException("Invalid child approach slot");
        };
    }

    /** Zero means an explicit model deferral. A pickup action never grants navigation here. */
    public static int slotForAction(Action action) {
        if (action == null) throw new IllegalArgumentException("Missing child approach action");
        return switch (action) {
            case IDLE -> 0;
            case APPROACH_CHILD_1 -> 1;
            case APPROACH_CHILD_2 -> 2;
            case APPROACH_CHILD_3 -> 3;
            case APPROACH_CHILD_4 -> 4;
            default -> throw new IllegalArgumentException("Not a child approach action");
        };
    }
}
