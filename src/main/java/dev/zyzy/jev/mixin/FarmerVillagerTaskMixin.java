package dev.zyzy.jev.mixin;

import dev.zyzy.jev.city.CityFoodAudit;
import net.minecraft.block.BlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ai.brain.task.FarmerVillagerTask;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Observes actual vanilla farming; never changes drops, planting, or inventory mutations. */
@Mixin(FarmerVillagerTask.class)
public abstract class FarmerVillagerTaskMixin {
    @Unique private int jev$carrotsBeforeFarming;

    @Inject(method = "keepRunning(Lnet/minecraft/server/world/ServerWorld;Lnet/minecraft/entity/passive/VillagerEntity;J)V",
            at = @At("HEAD"), require = 1)
    private void jev$beforeFarming(ServerWorld world, VillagerEntity farmer, long tick, CallbackInfo ci) {
        jev$carrotsBeforeFarming = CityFoodAudit.enabled(world) ? CityFoodAudit.countCarrots(farmer.getInventory()) : -1;
    }

    @Inject(method = "keepRunning(Lnet/minecraft/server/world/ServerWorld;Lnet/minecraft/entity/passive/VillagerEntity;J)V",
            at = @At("RETURN"), require = 1)
    private void jev$afterFarming(ServerWorld world, VillagerEntity farmer, long tick, CallbackInfo ci) {
        if (CityFoodAudit.enabled(world)) CityFoodAudit.nativeSeeds(world, farmer, jev$carrotsBeforeFarming,
                CityFoodAudit.countCarrots(farmer.getInventory()));
    }

    @Redirect(method = "keepRunning(Lnet/minecraft/server/world/ServerWorld;Lnet/minecraft/entity/passive/VillagerEntity;J)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/server/world/ServerWorld;breakBlock(Lnet/minecraft/util/math/BlockPos;ZLnet/minecraft/entity/Entity;)Z"),
            require = 1)
    private boolean jev$observeHarvest(ServerWorld world, BlockPos pos, boolean drop, Entity breakingEntity,
                                      ServerWorld taskWorld, VillagerEntity farmer, long tick) {
        if (!CityFoodAudit.enabled(world)) return world.breakBlock(pos, drop, breakingEntity);
        return CityFoodAudit.nativeHarvest(world, farmer, pos, () -> world.breakBlock(pos, drop, breakingEntity));
    }

    @Redirect(method = "keepRunning(Lnet/minecraft/server/world/ServerWorld;Lnet/minecraft/entity/passive/VillagerEntity;J)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/server/world/ServerWorld;setBlockState(Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/block/BlockState;)Z"),
            require = 1)
    private boolean jev$observePlant(ServerWorld world, BlockPos pos, BlockState state,
                                    ServerWorld taskWorld, VillagerEntity farmer, long tick) {
        boolean placed = world.setBlockState(pos, state);
        CityFoodAudit.nativePlant(world, farmer, pos, state, placed);
        return placed;
    }
}
