package dev.zyzy.jev.ai;

import java.util.Set;
import java.util.UUID;

/** Bounded immutable observation shared by the separate villager decision questions. */
public sealed interface VillagerSnapshot permits VillagerSuccessionObservation, VillagerObservation, VillagerRoutineObservation, VillagerFoodObservation,
        VillagerChildPickupObservation, VillagerChildApproachObservation, VillagerPublicWorkObservation, VillagerBreadObservation, VillagerFoodPlanObservation, VillagerFoodRequestObservation, VillagerPublicContactObservation, VillagerPrivateSeedObservation {
    UUID entityId();
    long tick();
    Action currentAction();
    Set<Action> allowedActions();
}
