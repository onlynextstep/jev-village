package dev.zyzy.jev.mixin;
import dev.zyzy.jev.city.durability.FoodInventoryGuard;
import net.minecraft.entity.ai.brain.task.BoneMealTask;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.server.world.ServerWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(BoneMealTask.class)
public abstract class FoodBoneMealStartGuardMixin {
    @Inject(method="run(Lnet/minecraft/server/world/ServerWorld;Lnet/minecraft/entity/passive/VillagerEntity;J)V",at=@At("HEAD"),cancellable=true,require=1)
    private void jev$foodStart(ServerWorld world,VillagerEntity villager,long tick,CallbackInfo ci) {
        if (!FoodInventoryGuard.operationAllowed(villager.getInventory())) ci.cancel();
    }
}
