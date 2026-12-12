package dev.zyzy.jev.city;

import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtString;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ResidentFoodObservationTest {
    private static final UUID CITY=new UUID(1,2);
    private static final ResidentFoodObservation.Eligibility ACTIVE=new ResidentFoodObservation.Eligibility(true,true,true,true,true);
    private static Map<?,?> part(Map<String,Object> facts,String key){return (Map<?,?>)facts.get(key);}
    private static ResidentFoodState saved(long due,long meals,long missed,boolean pending,int progress){
        var tag=new NbtCompound();tag.putInt("schema",1);tag.putString("city",CITY.toString());tag.putInt("progress",progress);
        tag.putLong("due",due);tag.putLong("meals",meals);tag.putLong("missed",missed);tag.putBoolean("pending",pending);
        return ResidentFoodState.fromNbt(tag);
    }
    @Test void existingMealHistoryAndNextDueDistanceAreReadWithoutAdvancingOrBackCharging(){
        var state=saved(3,0,2,true,23980);var before=state.toNbt();
        var facts=ResidentFoodObservation.facts(state,CITY,ACTIVE);var history=part(facts,"ownFoodHistory");var clock=part(facts,"ownMealClock");
        assertEquals(3L,history.get("daysDue"));assertEquals(0L,history.get("meals"));assertEquals(2L,history.get("missedMeals"));
        assertEquals(true,history.get("pendingMeal"));assertTrue(history.get("missedMeaning").toString().contains("not food debt"));
        assertEquals(23980,clock.get("progressEligibleTicks"));assertEquals(20,clock.get("eligibleTicksUntilNextDue"));
        assertEquals(24000,clock.get("intervalEligibleTicks"));assertEquals(20,clock.get("samplingQuantumTicks"));assertEquals(1,clock.get("portionsPerMeal"));
        assertEquals(java.util.List.of("minecraft:carrot","minecraft:potato","minecraft:beetroot","minecraft:bread"),clock.get("mealItems"));
        assertTrue(clock.get("portionRule").toString().contains("not vanilla nutrition"));assertFalse(clock.containsKey("carrotsPerMeal"));
        assertEquals(true,clock.get("advanceEligibleNow"));assertTrue(clock.get("meaning").toString().contains("not wall-clock time"));
        assertEquals(facts,ResidentFoodObservation.facts(state,CITY,ACTIVE));assertEquals(before,state.toNbt());
        assertEquals(facts,ResidentFoodObservation.facts(ResidentFoodState.fromNbt(before),CITY,ACTIVE));
        assertThrows(UnsupportedOperationException.class,()->facts.put("ownMealClock",Map.of()));
        assertThrows(UnsupportedOperationException.class,()->((Map<String,Object>)clock).put("progressEligibleTicks",0));
    }
    @Test void aCurrentPendingPortionIsDistinctFromTheNextFutureDue(){
        var facts=ResidentFoodObservation.facts(saved(1,0,0,true,0),CITY,ACTIVE);
        assertEquals(true,part(facts,"ownFoodHistory").get("pendingMeal"));
        assertEquals(24000,part(facts,"ownMealClock").get("eligibleTicksUntilNextDue"));
    }
    @Test void frozenDisabledAndOutOfCharterEligibilityPauseTheForecastWithoutChangingHistory(){
        var state=saved(2,2,0,false,1200);var before=state.toNbt();
        var active=ResidentFoodObservation.facts(state,CITY,ACTIVE);
        for(var paused:java.util.List.of(new ResidentFoodObservation.Eligibility(false,true,true,true,true),
                new ResidentFoodObservation.Eligibility(true,false,true,true,true),new ResidentFoodObservation.Eligibility(true,true,false,true,true),
                new ResidentFoodObservation.Eligibility(true,true,true,false,true),new ResidentFoodObservation.Eligibility(true,true,true,true,false))){
            var facts=ResidentFoodObservation.facts(state,CITY,paused);
            assertEquals(part(active,"ownFoodHistory"),part(facts,"ownFoodHistory"));assertEquals(false,part(facts,"ownMealClock").get("advanceEligibleNow"));
            assertEquals(22800,part(facts,"ownMealClock").get("eligibleTicksUntilNextDue"));
        }
        assertEquals(before,state.toNbt());
    }
    @Test void unboundRejectedWrongCityAndCapacityNeverBecomeZeroHistoryOrAConcreteForecast(){
        var unbound=new ResidentFoodState();assertUnknown(unbound,CITY,"unbound");assertFalse(unbound.hasState());assertEquals(0,unbound.progress());
        var wrong=saved(2,1,0,true,20);var before=wrong.toNbt();assertUnknown(wrong,UUID.randomUUID(),"city-mismatch");assertEquals(before,wrong.toNbt());
        assertUnknown(wrong,null,"city-unavailable");
        var invalid=NbtString.of("bad");var rejected=ResidentFoodState.fromNbt(invalid);assertUnknown(rejected,CITY,"invalid-state");assertEquals(invalid,rejected.toNbt());
        var full=saved(1_000_000_000L,1_000_000_000L,0,false,20);assertTrue(full.writable());assertFalse(full.clockHasCapacity());
        var capBefore=full.toNbt();assertUnknown(full,CITY,"clock-capacity");assertEquals(capBefore,full.toNbt());
    }
    private static void assertUnknown(ResidentFoodState state,UUID expected,String reason){
        var facts=ResidentFoodObservation.facts(state,expected,ACTIVE);
        for(String field:java.util.List.of("ownFoodHistory","ownMealClock")){
            var part=part(facts,field);assertEquals(Map.of("status","unknown","reason",reason),part);
        }
    }
}
