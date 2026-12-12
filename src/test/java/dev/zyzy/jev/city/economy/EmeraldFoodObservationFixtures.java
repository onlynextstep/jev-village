package dev.zyzy.jev.city.economy;

import dev.zyzy.jev.city.ResidentFoodObservation;
import dev.zyzy.jev.city.ResidentFoodState;
import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.NbtCompound;

/** Synthetic saved personal histories for real HTTP serialization checks, never a runtime fixture. */
final class EmeraldFoodObservationFixtures {
    private EmeraldFoodObservationFixtures() { }
    static Map<String,Object> timing(long due,long meals,long missed,boolean pending,int progress){
        var city=UUID.randomUUID();var tag=new NbtCompound();tag.putInt("schema",1);tag.putString("city",city.toString());
        tag.putInt("progress",progress);tag.putLong("due",due);tag.putLong("meals",meals);tag.putLong("missed",missed);tag.putBoolean("pending",pending);
        var saved=ResidentFoodState.fromNbt(tag);
        if(!saved.writable())throw new IllegalArgumentException("invalid-test-history");
        return ResidentFoodObservation.facts(saved,city,new ResidentFoodObservation.Eligibility(true,true,true,true,true));
    }
    static Map<String,Object> fullTiming(){return timing(999_999_999L,999_999_997L,1,true,23980);}
    static void assertWire(com.google.gson.JsonObject state,Map<String,Object> facts){
        for(String key:java.util.List.of("ownFoodHistory","ownMealClock"))
            org.junit.jupiter.api.Assertions.assertEquals(new com.google.gson.Gson().toJsonTree(facts.get(key)),state.get(key));
        if(facts.containsKey("ownCashFlow"))
            org.junit.jupiter.api.Assertions.assertEquals(new com.google.gson.Gson().toJsonTree(facts.get("ownCashFlow")),state.get("ownCashFlow"));
    }
}
