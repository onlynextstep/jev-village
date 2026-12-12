package dev.zyzy.jev.mixin;

import dev.zyzy.jev.city.CityRegistryState;
import dev.zyzy.jev.city.economy.EmeraldLaborService;
import net.minecraft.entity.ai.brain.task.FarmerVillagerTask;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.server.world.ServerWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import net.minecraft.util.math.BlockPos;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

/** Explicit economy opt-in replaces free native farming with accepted finite labor contracts. */
@Mixin(FarmerVillagerTask.class)
public abstract class EmeraldLaborFarmMixin {
    @Shadow private BlockPos currentTarget;
    private static boolean privatePlot(ServerWorld world,BlockPos pos) {
        if(pos==null)return false;
        var state=dev.zyzy.jev.city.economy.EmeraldEnterpriseState.lookup(world);
        return state!=null&&state.all().stream().anyMatch(e->e.crops().contains(pos));
    }
    /** A registered private plot is never an unowned native farming target, even while its business waits. */
    @Inject(method="isSuitableTarget(Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/server/world/ServerWorld;)Z",
            at=@At("HEAD"),cancellable=true,require=1)
    private void jev$privatePlotSelection(BlockPos pos,ServerWorld world,CallbackInfoReturnable<Boolean> ci) {
        if(privatePlot(world,pos))ci.setReturnValue(false);
    }
    private static boolean economic(ServerWorld world,VillagerEntity worker) {
        if (dev.zyzy.jev.city.economy.EmeraldEnterpriseProduction.busy(world,worker.getUuid())) return true;
        var cities=CityRegistryState.lookup(world);var city=cities==null?null:cities.residentOwner(worker.getUuid());
        return city!=null&&EmeraldLaborService.enabled(world,city.id());
    }
    @Inject(method="shouldRun(Lnet/minecraft/server/world/ServerWorld;Lnet/minecraft/entity/passive/VillagerEntity;)Z",at=@At("HEAD"),cancellable=true,require=1)
    private void jev$economicStart(ServerWorld world,VillagerEntity worker,CallbackInfoReturnable<Boolean> ci) {
        if(economic(world,worker))ci.setReturnValue(false);
    }
    @Inject(method="shouldKeepRunning(Lnet/minecraft/server/world/ServerWorld;Lnet/minecraft/entity/passive/VillagerEntity;J)Z",at=@At("HEAD"),cancellable=true,require=1)
    private void jev$economicContinue(ServerWorld world,VillagerEntity worker,long time,CallbackInfoReturnable<Boolean> ci) {
        if(economic(world,worker))ci.setReturnValue(false);
    }
    @Inject(method="keepRunning(Lnet/minecraft/server/world/ServerWorld;Lnet/minecraft/entity/passive/VillagerEntity;J)V",at=@At("HEAD"),cancellable=true,require=1)
    private void jev$economicStep(ServerWorld world,VillagerEntity worker,long time,CallbackInfo ci) {
        if(economic(world,worker))ci.cancel();
        else if(privatePlot(world,currentTarget)){currentTarget=null;ci.cancel();}
    }
}
