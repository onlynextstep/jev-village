package dev.zyzy.jev.city;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.server.world.ServerWorld;

/** Read-only personal food facts. Reading never binds, advances, eats or repairs a saved ledger. */
public final class ResidentFoodObservation {
    private ResidentFoodObservation() { }
    /** These are clock-progress conditions; sleep, danger and stock separately constrain eating. */
    public record Eligibility(boolean serverTicking, boolean foodEnabled, boolean registeredLiving,
                              boolean loadedAliveAdult, boolean insideCharter) {
        boolean eligible() {
            return serverTicking && foodEnabled && registeredLiving && loadedAliveAdult && insideCharter;
        }
        Map<String,Object> facts() {
            return Map.of("serverTicking",serverTicking,"foodEnabled",foodEnabled,
                    "registeredLiving",registeredLiving,"loadedAliveAdult",loadedAliveAdult,"insideCharter",insideCharter);
        }
    }

    /** Same world-backed read for operators, workers and buyers; no ledger binding or advancement. */
    public static Map<String,Object> facts(ServerWorld world, UUID expectedCity, VillagerEntity resident) {
        if(!world.getServer().isOnThread())throw new IllegalStateException("food-observation-server-thread-required");
        var cities=CityRegistryState.lookup(world);
        var city=cities!=null&&cities.writable()?cities.residentOwner(resident.getUuid()):null;
        var eligibility=new Eligibility(world.getServer().getTickManager().shouldTick(),
                city!=null&&city.foodEnabled(),city!=null&&Boolean.TRUE.equals(city.residents().get(resident.getUuid())),
                world.getEntity(resident.getUuid())==resident&&resident.isAlive()&&!resident.isRemoved()&&!resident.isBaby(),
                city!=null&&city.contains(resident.getBlockPos()));
        return facts(((ResidentFoodAccess)resident).jev$foodState(),
                city!=null&&city.id().equals(expectedCity)?expectedCity:null,eligibility);
    }

    public static Map<String,Object> facts(ResidentFoodState saved, UUID expectedCity, Eligibility eligibility) {
        String unknown=saved==null?"state-unavailable":!saved.writable()?"invalid-state":
                expectedCity==null?"city-unavailable":saved.city()==null?"unbound":
                !expectedCity.equals(saved.city())?"city-mismatch":!saved.clockHasCapacity()?"clock-capacity":null;
        if(unknown!=null) {
            var unavailable=Map.<String,Object>of("status","unknown","reason",unknown);
            return Map.of("ownFoodHistory",unavailable,"ownMealClock",unavailable);
        }
        if(eligibility==null) {
            var unavailable=Map.<String,Object>of("status","unknown","reason","eligibility-unavailable");
            return Map.of("ownFoodHistory",unavailable,"ownMealClock",unavailable);
        }
        var history=new LinkedHashMap<String,Object>();
        history.put("status","known");history.put("daysDue",saved.due());history.put("meals",saved.meals());
        history.put("missedMeals",saved.missed());history.put("pendingMeal",saved.pending());
        history.put("hungerPhase",saved.hungerPhase());
        history.put("missedMeaning","Historical missed meals are not food debt; at most one current pending portion.");
        var clock=new LinkedHashMap<String,Object>();clock.put("status","known");
        clock.put("intervalEligibleTicks",ResidentFoodState.DAY_TICKS);
        clock.put("samplingQuantumTicks",ResidentFoodState.QUANTUM);clock.put("portionsPerMeal",1);
        clock.put("mealItems",CityFoodItems.FOOD_IDS);clock.put("portionRule",CityFoodItems.PORTION_RULE);
        clock.put("progressEligibleTicks",saved.progress());
        clock.put("eligibleTicksUntilNextDue",ResidentFoodState.DAY_TICKS-saved.progress());
        clock.put("starvationGraceEligibleTicks",ResidentFoodState.STARVATION_GRACE_TICKS);
        clock.put("starvationDamageIntervalEligibleTicks",ResidentFoodState.STARVATION_DAMAGE_INTERVAL_TICKS);
        clock.put("starvationDamageHp",ResidentFoodState.STARVATION_DAMAGE_HP);
        clock.put("actualMealHealHp",ResidentFoodState.MEAL_HEAL_HP);
        clock.put("starvationRules","Continuously pending for 24000 eligible ticks causes the first 1 HP starvation hit, then one every 1200 eligible ticks. Peaceful causes no starvation damage; Easy stops at 10 HP, Normal at 1 HP, Hard can kill. A successfully consumed new meal first clears hunger and heals up to 2 HP; no food is created. Sleep and danger can prevent eating but do not pause eligible hunger progress. Historical missed meals are not back-charged. Actual damage still follows native invulnerability and damage rules.");
        clock.put("advanceEligibleNow",eligibility.eligible());clock.put("currentEligibility",eligibility.facts());
        clock.put("meaning","Remaining ticks require continued eligible food-clock progress, not wall-clock time. Due is not guaranteed consumption.");
        return Map.of("ownFoodHistory",Collections.unmodifiableMap(history),"ownMealClock",Collections.unmodifiableMap(clock));
    }
}
