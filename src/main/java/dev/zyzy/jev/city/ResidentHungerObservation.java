package dev.zyzy.jev.city;

import java.util.Map;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.Difficulty;

/** Immutable physiological facts captured on the server thread; reading grants no action permission. */
public record ResidentHungerObservation(boolean pending, long pendingEligibleTicks,
        long eligibleTicksUntilDamage, Difficulty difficulty) {
    public ResidentHungerObservation {
        if (pendingEligibleTicks < 0 || difficulty == null
                || pending && eligibleTicksUntilDamage < 0
                || !pending && (pendingEligibleTicks != 0 || eligibleTicksUntilDamage != -1))
            throw new IllegalArgumentException("invalid-hunger-observation");
    }
    public static ResidentHungerObservation capture(ServerWorld world, VillagerEntity resident) {
        if (!world.getServer().isOnThread()) throw new IllegalStateException("hunger-observation-server-thread-required");
        var cities=CityRegistryState.lookup(world);
        var city=cities==null||!cities.writable()?null:cities.residentOwner(resident.getUuid());
        var food=((ResidentFoodAccess)resident).jev$foodState();
        if(city==null||!city.foodEnabled()||!Boolean.TRUE.equals(city.residents().get(resident.getUuid()))
                ||world.getEntity(resident.getUuid())!=resident||!resident.isAlive()||resident.isBaby()
                ||!city.contains(resident.getBlockPos())||!food.writable()||!city.id().equals(food.city())) return null;
        return new ResidentHungerObservation(food.pending(),food.starvationTicks(),food.ticksUntilDamage(),world.getDifficulty());
    }
    public Map<String,Object> facts() {
        return Map.of("pending_eligible_ticks",pendingEligibleTicks,
                "damage_clock_eligible_ticks",eligibleTicksUntilDamage,
                "difficulty",difficulty.name(),"starvation_damage_enabled",difficulty!=Difficulty.PEACEFUL,
                "starvation_health_floor",difficulty==Difficulty.EASY?10:difficulty==Difficulty.NORMAL?1:0,
                "starvation_can_kill",difficulty==Difficulty.HARD,
                "grace_eligible_ticks",ResidentFoodState.STARVATION_GRACE_TICKS,
                "damage_interval_eligible_ticks",ResidentFoodState.STARVATION_DAMAGE_INTERVAL_TICKS,
                "damage_hp",ResidentFoodState.STARVATION_DAMAGE_HP,
                "rules","Continuous unmet meals cause real damage after the grace period, then each interval; difficulty limits damage. Clock is eligible game ticks, not wall time; -1 means no current pending meal. Sleeping does not pause hunger. One real consumed meal clears accumulated hunger and restores up to 2 HP; no food, wage or future access is promised.");
    }
}
