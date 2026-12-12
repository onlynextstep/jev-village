package dev.zyzy.jev.ai;

import dev.zyzy.jev.city.ResidentFoodPlanState;
import java.util.*;

/** Private deliberation; only the selected request kind may later be expressed publicly. */
public record VillagerFoodRequestObservation(UUID entityId, UUID cityId, long tick,
        ResidentFoodPlanState.View foodPlan, Map<String,Object> personalFacts) implements VillagerSnapshot {
    public VillagerFoodRequestObservation {
        Objects.requireNonNull(entityId);Objects.requireNonNull(cityId);Objects.requireNonNull(foodPlan);
        if(tick<0||"UNPLANNED".equals(foodPlan.goal()))throw new IllegalArgumentException("food-request-observation");
        // Reuse the existing bounded JSON-data freezer; the observation never carries live inventories.
        personalFacts=new dev.zyzy.jev.village.LaborSnapshot(personalFacts,List.of(),List.of()).observation();
    }
    @Override public Action currentAction(){return Action.IDLE;}
    @Override public Set<Action> allowedActions(){return Set.of(Action.ASK_PUBLIC,Action.SEEK_WORK,Action.IDLE);}
    public VillagerFoodRequestObservation at(long now){return new VillagerFoodRequestObservation(entityId,cityId,now,foodPlan,personalFacts);}
}
