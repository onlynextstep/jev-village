package dev.zyzy.jev.mixin;

import dev.zyzy.jev.debug.VillagerDebugAccess;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.brain.Brain;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.server.world.ServerWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Coordinate ordinary task writes with approved finite controller navigation; sensors still run. */
@Mixin(Brain.class)
public abstract class EmeraldPurchaseBrainMixin {
    @Inject(method="startTasks(Lnet/minecraft/server/world/ServerWorld;Lnet/minecraft/entity/LivingEntity;)V",
            at=@At("HEAD"),cancellable=true,require=1)
    private void jev$ownedPurchaseStart(ServerWorld world, LivingEntity entity, CallbackInfo ci) {
        if (entity instanceof VillagerEntity) {
            var access = (VillagerDebugAccess)entity;
            if(dev.zyzy.jev.city.NativeWaterSurvival.yieldBrain((VillagerEntity)entity,access::jev$releaseWaterNavigation))return;
            boolean ownedRoute=access.jev$holdPublicContactNavigation()||access.jev$holdChiefSurveyNavigation()||access.jev$holdWoodNavigation();
            if(ownedRoute)access.jev$runOwnedRouteDoors();
            if(ownedRoute||access.jev$holdPurchaseTasks(true))ci.cancel();
        }
    }
    @Inject(method="updateTasks(Lnet/minecraft/server/world/ServerWorld;Lnet/minecraft/entity/LivingEntity;)V",
            at=@At("HEAD"),cancellable=true,require=1)
    private void jev$ownedPurchaseUpdate(ServerWorld world, LivingEntity entity, CallbackInfo ci) {
        if (entity instanceof VillagerEntity) {
            var access = (VillagerDebugAccess)entity;
            if(dev.zyzy.jev.city.NativeWaterSurvival.yieldBrain((VillagerEntity)entity,access::jev$releaseWaterNavigation))return;
            boolean ownedRoute=access.jev$holdPublicContactNavigation()||access.jev$holdChiefSurveyNavigation()||access.jev$holdWoodNavigation();
            if(ownedRoute)access.jev$runOwnedRouteDoors();
            if(ownedRoute||access.jev$holdPurchaseTasks(false))ci.cancel();
        }
    }
}
