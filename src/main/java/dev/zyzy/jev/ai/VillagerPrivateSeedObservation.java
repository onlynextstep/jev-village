package dev.zyzy.jev.ai;

import dev.zyzy.jev.city.ResidentFoodPlanState;
import dev.zyzy.jev.city.ResidentHungerObservation;
import java.util.*;

/** One private meal choice; the goal is context, never permission to eat. */
public record VillagerPrivateSeedObservation(UUID entityId,long tick,float health,float maxHealth,
        Map<String,Integer> privateReserves,ResidentFoodPlanState.View foodPlan,
        ResidentHungerObservation hunger,boolean ownWorkContinues) implements VillagerSnapshot {
    public VillagerPrivateSeedObservation(UUID entityId,long tick,float health,float maxHealth,
            Map<String,Integer> privateReserves,ResidentFoodPlanState.View foodPlan,ResidentHungerObservation hunger){
        this(entityId,tick,health,maxHealth,privateReserves,foodPlan,hunger,false);
    }
    public VillagerPrivateSeedObservation {
        Objects.requireNonNull(entityId);Objects.requireNonNull(foodPlan);Objects.requireNonNull(hunger);
        privateReserves=Map.copyOf(privateReserves);
        if(tick<0||!Float.isFinite(health)||!Float.isFinite(maxHealth)||health<=0||health>maxHealth
                ||!hunger.pending()||privateReserves.isEmpty()||privateReserves.size()>2
                ||privateReserves.entrySet().stream().anyMatch(e->!Set.of("minecraft:carrot","minecraft:potato").contains(e.getKey())||e.getValue()!=1))
            throw new IllegalArgumentException("private-seed-meal-observation");
    }
    @Override public Action currentAction(){return ownWorkContinues?Action.WORK:Action.IDLE;}
    @Override public Set<Action> allowedActions(){
        var actions=EnumSet.of(Action.KEEP_PRIVATE_RESERVE,Action.IDLE);
        if(privateReserves.containsKey("minecraft:carrot"))actions.add(Action.EAT_PRIVATE_CARROT_RESERVE);
        if(privateReserves.containsKey("minecraft:potato"))actions.add(Action.EAT_PRIVATE_POTATO_RESERVE);
        return Collections.unmodifiableSet(actions);
    }
}
