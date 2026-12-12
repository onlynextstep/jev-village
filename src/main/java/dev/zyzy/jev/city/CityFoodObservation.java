package dev.zyzy.jev.city;

import dev.zyzy.jev.village.VillageChiefService;
import net.minecraft.block.entity.BarrelBlockEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.Items;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.Vec3d;
import net.minecraft.village.VillagerProfession;
import net.minecraft.world.World;

/** Bounded nearby observations only. No loaded entity/inventory is retained by the returned value. */
public final class CityFoodObservation {
    private CityFoodObservation() { }
    public record Nutrition(int consumableCarrots, boolean pendingMeal) { }
    public record FoodPortions(int consumableFoodPortions, boolean pendingMeal) { }
    /** Direct current local food, never a distant TTL report or a carrot-only subtotal. */
    public static FoodPortions visibleFoodPortions(ServerWorld world, CityRegistryState.City city,
                                                   VillagerEntity chief, VillagerEntity resident) {
        if (city == null || chief == null || resident == null || visibleNutrition(world,city,chief,resident)==null
                || resident.isAiDisabled() || resident.isSleeping() || resident.hasCustomer()
                || !dev.zyzy.jev.city.durability.FoodInventoryGuard.operationAllowed(resident.getInventory())) return null;
        int seed=resident.getVillagerData().getProfession()==VillagerProfession.FARMER?1:0;
        int cargo=dev.zyzy.jev.city.economy.EmeraldLaborState.publicCargo(world,city.id(),resident.getUuid());
        var portions=CityFoodItems.consumable(resident.getInventory(),seed,cargo);
        return portions==null?null:new FoodPortions(portions.total(),((ResidentFoodAccess)resident).jev$foodState().pending());
    }
    /** Same near-visible food facts as the aggregate, without exposing a private wallet. */
    public static Nutrition visibleNutrition(ServerWorld world, CityRegistryState.City city,
                                              VillagerEntity chief, VillagerEntity resident) {
        if(!world.getRegistryKey().equals(World.OVERWORLD)||chief.getWorld()!=world||resident.getWorld()!=world
                ||!CityRegistryState.get(world).writable()||!city.foodEnabled()
                ||!CityFoodScope.leaderAvailable(chief)||!chief.getUuid().equals(city.leader())
                ||!Boolean.TRUE.equals(city.residents().get(chief.getUuid()))
                ||!chief.getCommandTags().contains(VillageChiefService.CHIEF_TAG)||!city.contains(chief.getBlockPos())
                ||!Boolean.TRUE.equals(city.residents().get(resident.getUuid()))
                ||!resident.isAlive()||resident.isRemoved()||resident.isBaby()||!city.contains(resident.getBlockPos())
                ||chief.squaredDistanceTo(resident)>24*24||!CityFoodScope.visibleResident(world,chief,resident)) return null;
        var food=((ResidentFoodAccess)resident).jev$foodState();
        if(!food.writable()||!city.id().equals(food.city()))return null;
        int carrots=boundedCarrots(resident.getInventory(),8);
        if(carrots<0)return null;
        return new Nutrition(Math.max(0,carrots
                -(resident.getVillagerData().getProfession()==VillagerProfession.FARMER?1:0)
                -dev.zyzy.jev.city.economy.EmeraldLaborState.publicCargo(world,city.id(),resident.getUuid())),food.pending());
    }
    public static CityFoodDemand capture(ServerWorld world,CityRegistryState.City city,VillagerEntity chief) {
        return captureEvidence(world,city,chief).demand();
    }
    public record Evidence(CityFoodDemand demand,long expiresTick,int reportedResidents,int unknownStores,
                           Integer adultsWithoutOwnPortion,Integer visibleDueWithoutFood) {
        public Evidence(CityFoodDemand demand,long expiresTick,int reportedResidents,int unknownStores,
                        Integer adultsWithoutOwnPortion) {
            this(demand,expiresTick,reportedResidents,unknownStores,adultsWithoutOwnPortion,null);
        }
        /** Directly seen adults only. Reports and private surplus cannot cover someone else's meal. */
        public java.util.Map<String,Object> localFoodAccess(){
            if(visibleDueWithoutFood==null)return java.util.Map.of();
            return java.util.Map.of("seenDueWithoutFood",visibleDueWithoutFood,
                    "servableFromSeenStock",Math.min(visibleDueWithoutFood,demand.publicFoodPortions()));
        }
        /** One portion per adult. No redistribution of someone else's personal surplus. */
        public Integer nextMealShortfall() {
            if(!demand.complete()||reportedResidents!=0||unknownStores!=0||adultsWithoutOwnPortion==null)return null;
            return Math.max(0,adultsWithoutOwnPortion-demand.publicFoodPortions());
        }
    }
    public static Evidence captureEvidence(ServerWorld world,CityRegistryState.City city,VillagerEntity chief) {
        int adults=0,unknown=0,personal=0,pending=0,stock=0,unknownStores=0;
        int personalPortions=0,stockPortions=0,pendingWithoutOwnMeal=0,withoutOwnPortion=0;
        boolean ownMealAvailabilityKnown=true;
        long expires=world.getTime()>Long.MAX_VALUE-1200?world.getTime():world.getTime()+1200;
        int reported=0;
        long oldest=0;
        boolean complete=world.getRegistryKey().equals(World.OVERWORLD)&&chief.getWorld()==world
                &&CityRegistryState.get(world).writable()&&city.foodEnabled()&&CityFoodScope.leaderAvailable(chief)
                &&!chief.isRemoved()&&!chief.isBaby()&&chief.getUuid().equals(city.leader())
                &&Boolean.TRUE.equals(city.residents().get(chief.getUuid()))&&city.contains(chief.getBlockPos())
                &&chief.getCommandTags().contains(VillageChiefService.CHIEF_TAG);
        if(!complete)return new Evidence(new CityFoodDemand(0,(int)city.living(),0,0,0,false),world.getTime(),0,city.barrels().size(),null);
        for(var entry:city.residents().entrySet()) {
            if(!entry.getValue())continue;
            var entity=world.getEntity(entry.getKey());
            if(!(entity instanceof VillagerEntity resident)||!resident.isAlive()||resident.isRemoved()
                    ||!city.contains(resident.getBlockPos())) {
                CityFoodKnowledge.unavailable(world,city,entry.getKey());unknown++;continue;
            }
            if(chief.squaredDistanceTo(resident)>24*24 || !CityFoodScope.visibleResident(world,chief,resident)) {
                var report=CityFoodKnowledge.latest(world,city,resident.getUuid());
                if(report==null) {unknown++;continue;}
                expires=Math.min(expires,report.expiresTick());reported++;
                oldest=Math.max(oldest,world.getTime()-report.observedTick());
                if(report.adult()) {adults++;personal+=report.consumableCarrots();
                    // TTL reports remain valid aggregate evidence, but are not a current personal meal allocation.
                    ownMealAvailabilityKnown=false;
                    personalPortions+=report.consumableFoodPortions();if(report.pending())pending++;}
                continue;
            }
            if(resident.isBaby())continue;
            var food=((ResidentFoodAccess)resident).jev$foodState();
            int seed=resident.getVillagerData().getProfession()==VillagerProfession.FARMER?1:0;
            int cargo=dev.zyzy.jev.city.economy.EmeraldLaborState.publicCargo(world,city.id(),resident.getUuid());
            var portions=CityFoodItems.consumable(resident.getInventory(),seed,cargo);
            if(!food.writable()||!city.id().equals(food.city())||portions==null) {unknown++;continue;}
            adults++;
            personal+=portions.carrots();
            personalPortions+=portions.total();
            if(portions.total()==0)withoutOwnPortion++;
            if(food.pending()) {pending++;if(portions.total()==0)pendingWithoutOwnMeal++;}
        }
        for(var pos:city.barrels()) {
            if(!city.allowsEdit(pos)||chief.getPos().squaredDistanceTo(Vec3d.ofCenter(pos))>24*24
                    ||!world.isChunkLoaded(pos)||!CityFoodScope.visible(world,chief,pos)) {complete=false;unknownStores++;continue;}
            var entity=new LoadedBlockView(world).getBlockEntity(pos);
            if(!(entity instanceof BarrelBlockEntity barrel)||barrel.getLootTable()!=null) {complete=false;unknownStores++;continue;}
            var portions=CityFoodItems.raw(barrel,27);
            if(portions==null){complete=false;unknownStores++;continue;}
            stock+=portions.carrots();stockPortions+=portions.total();
        }
        return new Evidence(new CityFoodDemand(adults,unknown,stock,personal,pending,complete&&unknown==0,reported,oldest,
                stockPortions,personalPortions,ownMealAvailabilityKnown?pendingWithoutOwnMeal:null),expires,reported,unknownStores,
                complete&&unknown==0&&reported==0?withoutOwnPortion:null,pendingWithoutOwnMeal);
    }
    static int boundedCarrots(Inventory inventory,int expectedSize) {
        if(inventory.size()!=expectedSize)return -1;
        int count=0;
        for(int slot=0;slot<expectedSize;slot++) {
            var stack=inventory.getStack(slot);
            if(!stack.isOf(Items.CARROT))continue;
            if(stack.getCount()<0||stack.getCount()>64)return -1;
            count+=stack.getCount();
        }
        return count;
    }
}
