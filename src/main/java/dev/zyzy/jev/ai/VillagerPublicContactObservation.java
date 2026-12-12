package dev.zyzy.jev.ai;

import dev.zyzy.jev.city.*;
import java.util.*;

/** Private known institutional address and own facts, never a remote chief/store observation. */
public record VillagerPublicContactObservation(UUID entityId,UUID cityId,long tick,ResidentFoodPlanState.View foodPlan,
        long noticeVersion,long publishedTick,int distance,Map<String,Object> personalFacts) implements VillagerSnapshot {
    public VillagerPublicContactObservation{
        Objects.requireNonNull(entityId);Objects.requireNonNull(cityId);Objects.requireNonNull(foodPlan);
        if(tick<0||noticeVersion<1||publishedTick<0||distance<0||distance>48||foodPlan.goal().equals("UNPLANNED"))throw new IllegalArgumentException("public-contact-observation");
        personalFacts=new dev.zyzy.jev.village.LaborSnapshot(personalFacts,List.of(),List.of()).observation();
    }
    /** Caller must first establish a current legal route; no notice means no candidate or request. */
    public static VillagerPublicContactObservation known(CityRegistryState registry,UUID actor,long tick,
            ResidentFoodPlanState.View plan,Map<String,Object> own,int distance){
        var notice=registry.knownPublicPoint(actor);return notice==null?null:new VillagerPublicContactObservation(actor,notice.city(),tick,plan,notice.version(),notice.publishedTick(),distance,own);
    }
    @Override public Action currentAction(){return Action.IDLE;}
    @Override public Set<Action> allowedActions(){return Set.of(Action.GO_PUBLIC_POINT,Action.IDLE);}
    public VillagerPublicContactObservation at(long now){return new VillagerPublicContactObservation(entityId,cityId,now,foodPlan,noticeVersion,publishedTick,distance,personalFacts);}
}
