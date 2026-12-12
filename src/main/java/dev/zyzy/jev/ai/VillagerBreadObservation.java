package dev.zyzy.jev.ai;

import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** Personal facts for one optional batch; concrete inventory and worksite bindings stay on the server. */
public record VillagerBreadObservation(UUID entityId, long tick, float health, float maxHealth,
                                       double siteDistance, int carriedWheat, boolean pendingMeal, VillagerChiefFoodContext heardChiefRequest, dev.zyzy.jev.city.ResidentFoodPlanState.View foodPlan, dev.zyzy.jev.city.ResidentHungerObservation hunger)
        implements VillagerSnapshot {
    public VillagerBreadObservation(UUID entityId, long tick, float health, float maxHealth,
                                       double siteDistance, int carriedWheat, boolean pendingMeal, VillagerChiefFoodContext heardChiefRequest, dev.zyzy.jev.city.ResidentFoodPlanState.View foodPlan) {
        this(entityId,tick,health,maxHealth,siteDistance,carriedWheat,pendingMeal,heardChiefRequest,foodPlan,null);
    }

    public VillagerBreadObservation(UUID entityId,long tick,float health,float maxHealth,double siteDistance,
                                    int carriedWheat,boolean pendingMeal,VillagerChiefFoodContext heardChiefRequest) {
        this(entityId,tick,health,maxHealth,siteDistance,carriedWheat,pendingMeal,heardChiefRequest,null);
    }
    public VillagerBreadObservation withFoodPlan(dev.zyzy.jev.city.ResidentFoodPlanState.View plan) {
        return new VillagerBreadObservation(entityId,tick,health,maxHealth,siteDistance,carriedWheat,pendingMeal,heardChiefRequest,plan).withHunger(hunger);
    }
    public VillagerBreadObservation(UUID entityId, long tick, float health, float maxHealth,
                                    double siteDistance, int carriedWheat, boolean pendingMeal) {
        this(entityId, tick, health, maxHealth, siteDistance, carriedWheat, pendingMeal, null);
    }
    public VillagerBreadObservation withHeardChiefRequest(VillagerChiefFoodContext context) {
        return new VillagerBreadObservation(entityId, tick, health, maxHealth, siteDistance, carriedWheat, pendingMeal, context, foodPlan).withHunger(hunger);
    }
    public VillagerBreadObservation {
        Objects.requireNonNull(entityId);
        if (tick < 0 || !Float.isFinite(health) || !Float.isFinite(maxHealth) || maxHealth <= 0
                || health <= 0 || health > maxHealth || !Double.isFinite(siteDistance) || siteDistance < 0
                || carriedWheat < 3 || carriedWheat > 512)
            throw new IllegalArgumentException("Invalid bounded bread observation");
    }
    @Override public Action currentAction() { return Action.IDLE; }
    @Override public Set<Action> allowedActions() { return Set.of(Action.IDLE, Action.BAKE); }

    public VillagerBreadObservation withHunger(dev.zyzy.jev.city.ResidentHungerObservation value) {
        return new VillagerBreadObservation(entityId,tick,health,maxHealth,siteDistance,carriedWheat,pendingMeal,heardChiefRequest,foodPlan,value);
    }
}
