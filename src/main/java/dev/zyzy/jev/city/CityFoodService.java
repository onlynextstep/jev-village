package dev.zyzy.jev.city;

import dev.zyzy.jev.JevMinecraft;
import dev.zyzy.jev.city.economy.EmeraldAccountRegistryState;
import dev.zyzy.jev.city.economy.EmeraldAccountService;
import net.minecraft.entity.ai.brain.MemoryModuleType;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.village.VillagerProfession;

/** Bounded UUID lookup, no world scan, asynchronous access, cached entities or global society data. */
public final class CityFoodService {
    private CityFoodService() { }
    public static void tick(MinecraftServer server) {
        if(!server.getTickManager().shouldTick()
                || server.getOverworld().getTime()%ResidentFoodState.QUANTUM!=0) return;
        var world=server.getOverworld(); var registry=CityRegistryState.get(world);
        if(!registry.writable() || !registry.claimFoodTick(world.getTime())) return;
        for(var city:registry.all()) {
            if(!city.foodEnabled()) continue;
            for(var entry:city.residents().entrySet()) {
                if(!entry.getValue() || !(world.getEntity(entry.getKey()) instanceof VillagerEntity resident)
                        || !resident.isAlive() || resident.isRemoved() || resident.isBaby()
                        || !city.contains(resident.getBlockPos())) continue;
                var food=((ResidentFoodAccess)resident).jev$foodState();
                if(!food.bind(city.id())) continue;
                food.advance();
                // Sleeping, trading or danger can prevent eating, but do not stop the eligible hunger clock.
                if(canEat(resident)) {
                    var eaten=food.eatMeal(resident.getInventory(),resident.getVillagerData().getProfession()==VillagerProfession.FARMER?1:0,
                            dev.zyzy.jev.city.economy.EmeraldLaborState.publicCargo(world,city.id(),resident.getUuid()));
                    if(!eaten.isEmpty())mealConsumed(world,city.id(),resident,eaten);
                }
                // A successful actual meal above clears the pending clock and this quantum's pulse first.
                float starvationDamage=food.consumeStarvationDamage(world.getDifficulty(),resident.getHealth());
                if(starvationDamage>0F)resident.damage(resident.getDamageSources().starve(),starvationDamage);
                // Membership survives childhood; the original food opportunity enables adults without a growth event.
                // Account failure must never become a prerequisite for the independent food work above.
                try {
                    var accounts=EmeraldAccountRegistryState.lookup(world);
                    if(accounts==null||!accounts.writable()||accounts.personal(resident.getUuid())==null)
                        EmeraldAccountService.registerPersonal(world,city.name(),resident);
                } catch(IllegalArgumentException|IllegalStateException failure) {
                    if(world.getTime()%1200==0)JevMinecraft.LOGGER.warn("Personal account activation unavailable city={} resident={}: {}",
                            city.id(),resident.getUuid(),failure.getMessage());
                }
            }
        }
    }
    /** An already selected private reserve may satisfy this pending meal, never somebody else's cargo. */
    public static net.minecraft.item.ItemStack eatPrivateReserve(VillagerEntity resident,PrivateSeedMeal candidate,dev.zyzy.jev.ai.Action choice){
        if(!(resident.getWorld() instanceof net.minecraft.server.world.ServerWorld world)||!world.getServer().isOnThread()
                ||!world.getTickManager().shouldTick()||world!=world.getServer().getOverworld()
                ||!resident.isAlive()||resident.isRemoved()||resident.isBaby()||resident.isAiDisabled()
                ||resident.getVillagerData().getProfession()!=VillagerProfession.FARMER||candidate==null||!canEat(resident))return net.minecraft.item.ItemStack.EMPTY;
        var registry=CityRegistryState.lookup(world);var city=registry==null||!registry.writable()?null:registry.residentOwner(resident.getUuid());
        var food=((ResidentFoodAccess)resident).jev$foodState();
        if(city==null||!city.foodEnabled()||!Boolean.TRUE.equals(city.residents().get(resident.getUuid()))
                ||world.getEntity(resident.getUuid())!=resident||!city.contains(resident.getBlockPos())||!city.id().equals(food.city()))return net.minecraft.item.ItemStack.EMPTY;
        int cargo=dev.zyzy.jev.city.economy.EmeraldLaborState.publicCargo(world,city.id(),resident.getUuid());
        var eaten=candidate.consume(food,resident.getInventory(),choice,cargo);
        if(!eaten.isEmpty())mealConsumed(world,city.id(),resident,eaten);return eaten;
    }
    private static void mealConsumed(net.minecraft.server.world.ServerWorld world,java.util.UUID city,VillagerEntity resident,net.minecraft.item.ItemStack eaten){
        resident.heal(ResidentFoodState.MEAL_HEAL_HP);
        dev.zyzy.jev.city.economy.EmeraldLaborService.mealConsumed(world,city,resident);
        if(!eaten.isOf(net.minecraft.item.Items.CARROT))CityFoodAudit.nonCarrotMeal(world,city);
    }
    private static boolean canEat(VillagerEntity resident) {
        if (!dev.zyzy.jev.city.durability.FoodInventoryGuard.operationAllowed(resident.getInventory())) return false;
        var brain=resident.getBrain();
        return !resident.isSleeping() && !resident.hasCustomer()
                && !brain.hasMemoryModule(MemoryModuleType.NEAREST_HOSTILE)
                && !brain.hasMemoryModule(MemoryModuleType.HURT_BY)
                && brain.getOptionalRegisteredMemory(MemoryModuleType.HURT_BY_ENTITY)
                    .filter(attacker->attacker.isAlive()&&attacker.squaredDistanceTo(resident)<=36).isEmpty();
    }
}
