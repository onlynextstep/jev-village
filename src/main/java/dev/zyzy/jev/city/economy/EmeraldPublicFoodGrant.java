package dev.zyzy.jev.city.economy;

import net.minecraft.inventory.Inventory;
import dev.zyzy.jev.city.ResidentFoodPlanState;
import java.util.*;
import static dev.zyzy.jev.city.economy.EmeraldLaborState.FoodGrant;

/** Explicit physical GRANT, not a zero-price sale. Caller validates live scope and both model permissions. */
public final class EmeraldPublicFoodGrant {
    private EmeraldPublicFoodGrant() { }
    public record Result(boolean delivered,boolean duplicate,String reason,int movedCarrots) { }
    /** Complete private recipient snapshot; no world/entity or permission is carried to HTTP. */
    public record Observation(UUID city,boolean remote,int offeredCarrots,int publicCarrots,long ownEmeralds,
            Integer consumableFoodPortions,int plantingReserve,int publicCargo,boolean mealPending,long mealsConsumed,
            Map<String,Object> ownHunger,float healthHp,double distanceToStore,ResidentFoodPlanState personalPlan) { }
    public static Map<String,Object> observation(Observation value){
        var facts=new LinkedHashMap<String,Object>();facts.put("schema","public-food-grant-v1");facts.put("operation","GRANT");
        facts.put("phase",value.remote()?"TRAVEL_CHOICE":"REPLY");facts.put("offeredCarrots",value.offeredCarrots());facts.put("emeraldMovement",0);
        facts.put("publicCarrots",value.publicCarrots());facts.put("ownEmeralds",value.ownEmeralds());
        facts.put("consumableFoodPortions",value.consumableFoodPortions());facts.put("plantingReserve",value.plantingReserve());facts.put("publicCargo",value.publicCargo());
        facts.put("mealPending",value.mealPending());facts.put("mealsConsumed",value.mealsConsumed());facts.put("ownHunger",value.ownHunger());
        facts.put("healthHp",value.healthHp());facts.put("distanceToStore",value.distanceToStore());
        var plan=value.personalPlan();if(value.city().equals(plan.city())){
            var view=plan.view();facts.put("personalFoodPlan",Map.of("goal",view.goal(),"revision",view.revision(),
                    "recentResults",view.recentResults().stream().map(r->Map.of("tick",r.tick(),"action",r.action(),"result",r.result())).toList(),
                    "meaning","Private revisable preference, not permission; choose independently on these concrete terms."));
        }
        return Collections.unmodifiableMap(facts);
    }
    public static Result deliver(EmeraldLaborState state,FoodGrant receipt,Inventory recipient,Inventory publicStore){
        if(state==null||receipt==null||!receipt.outcome().equals("DELIVERED")||!state.enabled(receipt.city()))
            throw new IllegalArgumentException("economy-invalid-food-grant");
        var prior=state.grant(receipt.id());
        if(prior!=null){
            if(!prior.city().equals(receipt.city())||!prior.chief().equals(receipt.chief())||!prior.recipient().equals(receipt.recipient())
                    ||prior.carrots()!=receipt.carrots()||!prior.outcome().equals("DELIVERED"))throw new IllegalArgumentException("economy-grant-id-conflict");
            return new Result(false,true,"duplicate",0);
        }
        var moved=EmeraldInventoryTrade.grant(recipient,publicStore,receipt.carrots());
        if(!moved.delivered())return new Result(false,false,moved.reason(),0);
        state.recordGrant(receipt);return new Result(true,false,"delivered",moved.carrots());
    }
}
