package dev.zyzy.jev.city;

import dev.zyzy.jev.village.VillageChiefService;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.entity.ai.brain.MemoryModuleType;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;
import java.util.UUID;

/** Live server-thread authorization for city orders, distinct from legacy chief assets. */
public final class CityFoodScope {
    private CityFoodScope() { }
    /** City-only leader safety; legacy C order guards remain independent. */
    public static boolean leaderAvailable(VillagerEntity chief) {
        var brain=chief.getBrain();
        return chief.isAlive() && !chief.isRemoved() && !chief.isBaby()
                && !chief.isAiDisabled() && !chief.isSleeping() && !chief.hasCustomer()
                && !brain.hasMemoryModule(MemoryModuleType.NEAREST_HOSTILE)
                && !brain.hasMemoryModule(MemoryModuleType.HURT_BY)
                && brain.getOptionalRegisteredMemory(MemoryModuleType.HURT_BY_ENTITY)
                    .filter(attacker -> attacker.isAlive() && attacker.squaredDistanceTo(chief)<=36).isEmpty();
    }
    public static boolean authorized(ServerWorld world, UUID cityId, UUID leader, VillagerEntity worker,
                                     BlockPos barrel, BlockPos crop) {
        if (!world.getRegistryKey().equals(World.OVERWORLD) || cityId == null || leader == null
                || worker.getWorld() != world || !worker.isAlive() || worker.isRemoved() || worker.isBaby()
                || worker.isAiDisabled() || worker.isSleeping() || worker.hasCustomer()) return false;
        var registry=CityRegistryState.get(world);
        var city=registry.residentOwner(worker.getUuid());
        if (!registry.writable() || city==null || !city.id().equals(cityId) || !city.foodEnabled()
                || !leader.equals(city.leader()) || !Boolean.TRUE.equals(city.residents().get(worker.getUuid()))
                || !city.contains(worker.getBlockPos()) || barrel==null || !city.barrels().contains(barrel)
                || !city.allowsEdit(barrel) || !world.isChunkLoaded(barrel)
                || crop!=null && (!city.carrotPlots().contains(crop) || !city.allowsEdit(crop)
                    || !world.isChunkLoaded(crop))) return false;
        var food=((ResidentFoodAccess)worker).jev$foodState();
        if(!food.writable()||!cityId.equals(food.city()))return false;
        var entity=world.getEntity(leader);
        return entity instanceof VillagerEntity chief && leaderAvailable(chief)
                && !chief.isBaby() && city.contains(chief.getBlockPos())
                && Boolean.TRUE.equals(city.residents().get(leader))
                && chief.getCommandTags().contains(VillageChiefService.CHIEF_TAG);
    }
    /** New typed food production only. The old carrot authorization and contracts keep their meaning. */
    public static boolean authorizedCrop(ServerWorld world, UUID cityId, UUID leader, VillagerEntity worker,
                                         BlockPos barrel, BlockPos crop,CityRegistryState.CropType expected) {
        if(crop==null||expected==null||!authorized(world,cityId,leader,worker,barrel,null))return false;
        var registry=CityRegistryState.get(world);var city=registry.residentOwner(worker.getUuid());
        if(city==null||!city.allowsEdit(crop)||!world.isChunkLoaded(crop)
                ||dev.zyzy.jev.city.economy.EmeraldLaborService.enabled(world,cityId))return false;
        var view=new LoadedBlockView(world);
        var actual=CityRegistryState.CropType.fromLegacyCropName(
                dev.zyzy.jev.village.VillageFarmHarvest.cropName(view.getBlockState(crop)));
        if(actual!=expected||!view.getBlockState(crop.down()).isOf(net.minecraft.block.Blocks.FARMLAND)
                ||!view.complete())return false;
        var plot=registry.cropPlot(cityId,crop);
        if(plot==null||plot.type()!=expected
                ||dev.zyzy.jev.village.VillageFarmState.get(world).ownerOf(crop)!=null)return false;
        var privateProperty=dev.zyzy.jev.city.economy.EmeraldEnterpriseState.lookup(world);
        return privateProperty==null||privateProperty.writable()
                &&privateProperty.facilityOwner(crop)==null&&privateProperty.facilityOwner(barrel)==null;
    }
    /** Missing ray chunks are unknown/blocked; this read never creates chunk tickets. */
    public static boolean visible(ServerWorld world, VillagerEntity observer, BlockPos pos) {
        return visiblePoint(world,observer,Vec3d.ofCenter(pos),pos);
    }
    public static boolean visibleResident(ServerWorld world, VillagerEntity observer, VillagerEntity target) {
        return visiblePoint(world,observer,target.getEyePos(),null);
    }
    private static boolean visiblePoint(ServerWorld world,VillagerEntity observer,Vec3d point,BlockPos target) {
        var view=new LoadedBlockView(world);
        var hit=view.raycast(new RaycastContext(observer.getEyePos(),point,RaycastContext.ShapeType.COLLIDER,
                RaycastContext.FluidHandling.NONE,observer));
        return view.complete() && (hit.getType()==HitResult.Type.MISS
                || target!=null && hit.getType()==HitResult.Type.BLOCK && hit.getBlockPos().equals(target));
    }
}
