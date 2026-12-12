package dev.zyzy.jev.ai;
import dev.zyzy.jev.city.ResidentFoodPlanState;
import java.util.*;
/** Personal planning input; selecting a goal cannot execute an action. */
public record VillagerFoodPlanObservation(UUID entityId,long tick,float health,float maxHealth,
 boolean pendingMeal,int personalFoodPortions,Map<String,Integer> carriedMaterials,
 ResidentFoodPlanState.View foodPlan,VillagerChiefFoodContext heardChiefRequest, dev.zyzy.jev.city.ResidentHungerObservation hunger) implements VillagerSnapshot {
    public VillagerFoodPlanObservation(UUID entityId,long tick,float health,float maxHealth,
 boolean pendingMeal,int personalFoodPortions,Map<String,Integer> carriedMaterials,
 ResidentFoodPlanState.View foodPlan,VillagerChiefFoodContext heardChiefRequest) {
        this(entityId,tick,health,maxHealth,pendingMeal,personalFoodPortions,carriedMaterials,foodPlan,heardChiefRequest,null);
    }

 public VillagerFoodPlanObservation {carriedMaterials=Map.copyOf(carriedMaterials);Objects.requireNonNull(entityId);Objects.requireNonNull(foodPlan);if(tick<0||!Float.isFinite(health)||!Float.isFinite(maxHealth)||maxHealth<=0||health<=0||health>maxHealth||personalFoodPortions<0||personalFoodPortions>512||carriedMaterials.size()>8||carriedMaterials.entrySet().stream().anyMatch(e->!e.getKey().matches("minecraft:(carrot|potato|beetroot|bread|wheat|wheat_seeds|beetroot_seeds)")||e.getValue()<0||e.getValue()>512))throw new IllegalArgumentException("food-plan-observation");}
 @Override public Action currentAction(){return Action.IDLE;}
 @Override public Set<Action> allowedActions(){return ResidentFoodPlanState.goals();}

    public VillagerFoodPlanObservation withHunger(dev.zyzy.jev.city.ResidentHungerObservation value) {
        return new VillagerFoodPlanObservation(entityId,tick,health,maxHealth,pendingMeal,personalFoodPortions,carriedMaterials,foodPlan,heardChiefRequest,value);
    }
}
