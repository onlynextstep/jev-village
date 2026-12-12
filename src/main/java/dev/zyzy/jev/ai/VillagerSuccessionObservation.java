package dev.zyzy.jev.ai;

import java.util.*;

/** One ordinary Jev question: public invitation OR a fresh physical reading. */
public record VillagerSuccessionObservation(UUID entityId,long tick,Map<String,Object> invitation,
                                           boolean onsite,boolean routeAvailable,float health,float maxHealth,
                                           boolean mealPending) implements VillagerSnapshot {
    public VillagerSuccessionObservation {
        Objects.requireNonNull(entityId);invitation=Collections.unmodifiableMap(new LinkedHashMap<>(invitation));
        if(tick<0||invitation.size()>16||health<0||maxHealth<=0||health>maxHealth)throw new IllegalArgumentException("succession-observation-invalid");
    }
    public Action currentAction(){return Action.IDLE;}
    public Set<Action> allowedActions(){
        var actions=EnumSet.of(Action.IDLE,Action.DECLINE_LEADERSHIP);
        if(onsite)actions.add(Action.ACCEPT_LEADERSHIP);else if(routeAvailable)actions.add(Action.GO_PUBLIC_POINT);
        return Collections.unmodifiableSet(actions);
    }
}
