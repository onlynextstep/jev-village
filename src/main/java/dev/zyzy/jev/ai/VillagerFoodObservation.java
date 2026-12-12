package dev.zyzy.jev.ai;

import java.util.Set;
import java.util.UUID;

/** Immutable local report. City UUID stays on the server and is not included in the wire question. */
public record VillagerFoodObservation(UUID entityId, UUID cityId, long tick, float health, float maxHealth,
                                     double barrelDistance, int needed, int visibleCarrots,
                                     String foodItem, int visibleFoodItems, dev.zyzy.jev.city.ResidentFoodPlanState.View foodPlan, dev.zyzy.jev.city.ResidentHungerObservation hunger) implements VillagerSnapshot {
    public VillagerFoodObservation(UUID entityId, UUID cityId, long tick, float health, float maxHealth,
                                     double barrelDistance, int needed, int visibleCarrots,
                                     String foodItem, int visibleFoodItems, dev.zyzy.jev.city.ResidentFoodPlanState.View foodPlan) {
        this(entityId,cityId,tick,health,maxHealth,barrelDistance,needed,visibleCarrots,foodItem,visibleFoodItems,foodPlan,null);
    }

    public VillagerFoodObservation(UUID entityId,UUID cityId,long tick,float health,float maxHealth,
                                   double barrelDistance,int needed,int visibleCarrots,String foodItem,int visibleFoodItems) {
        this(entityId,cityId,tick,health,maxHealth,barrelDistance,needed,visibleCarrots,foodItem,visibleFoodItems,null);
    }
    public VillagerFoodObservation withFoodPlan(dev.zyzy.jev.city.ResidentFoodPlanState.View plan) {
        return new VillagerFoodObservation(entityId,cityId,tick,health,maxHealth,barrelDistance,needed,visibleCarrots,foodItem,visibleFoodItems,plan).withHunger(hunger);
    }
    public VillagerFoodObservation(UUID entityId, UUID cityId, long tick, float health, float maxHealth,
                                   double barrelDistance, int needed, int visibleCarrots) {
        this(entityId, cityId, tick, health, maxHealth, barrelDistance, needed, visibleCarrots,
                "minecraft:carrot", visibleCarrots);
    }
    public VillagerFoodObservation {
        if(entityId==null||cityId==null||tick<0||!Float.isFinite(health)||!Float.isFinite(maxHealth)||maxHealth<=0
                ||health<=0||health>maxHealth||!Double.isFinite(barrelDistance)||barrelDistance<0||barrelDistance>16
                ||foodItem==null||!foodItem.matches("minecraft:(carrot|potato|beetroot|bread)")
                ||needed<1||needed>2||visibleFoodItems<1||visibleFoodItems>1728
                ||!foodItem.equals("minecraft:carrot")&&!foodItem.equals("minecraft:potato")&&needed!=1
                ||visibleCarrots!=(foodItem.equals("minecraft:carrot")?visibleFoodItems:0))
            throw new IllegalArgumentException("Invalid bounded food observation");
    }
    @Override public Action currentAction() {return Action.IDLE;}
    @Override public Set<Action> allowedActions() {return Set.of(Action.IDLE,Action.FETCH_FOOD);}

    public VillagerFoodObservation withHunger(dev.zyzy.jev.city.ResidentHungerObservation value) {
        return new VillagerFoodObservation(entityId,cityId,tick,health,maxHealth,barrelDistance,needed,visibleCarrots,foodItem,visibleFoodItems,foodPlan,value);
    }
}
