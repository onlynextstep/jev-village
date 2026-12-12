package dev.zyzy.jev.mixin;

import dev.zyzy.jev.debug.VillagerDebugAccess;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.brain.LookTarget;
import net.minecraft.entity.ai.brain.task.LookTargetUtil;
import net.minecraft.entity.passive.VillagerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Another villager's social task may issue a walk command to both participants. */
@Mixin(LookTargetUtil.class)
public abstract class EmeraldPurchaseSocialWalkMixin {
    @Inject(method="walkTowards(Lnet/minecraft/entity/LivingEntity;Lnet/minecraft/entity/ai/brain/LookTarget;FI)V",
            at=@At("HEAD"),cancellable=true,require=1)
    private static void jev$respectPurchaseWalk(LivingEntity entity, LookTarget target, float speed,
                                               int completionRange, CallbackInfo ci) {
        if (entity instanceof VillagerEntity) {
            var access = (VillagerDebugAccess)entity;
            if (access.jev$holdPublicContactNavigation() || access.jev$holdChiefSurveyNavigation() || access.jev$holdPurchaseWalk()) ci.cancel();
        }
    }
}
