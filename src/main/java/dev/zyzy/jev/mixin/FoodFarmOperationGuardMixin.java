package dev.zyzy.jev.mixin;
import dev.zyzy.jev.city.durability.FoodInventoryGuard;
import net.minecraft.entity.ai.brain.task.FarmerVillagerTask;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.server.world.ServerWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(FarmerVillagerTask.class)
public abstract class FoodFarmOperationGuardMixin {
    @Inject(method="shouldRun(Lnet/minecraft/server/world/ServerWorld;Lnet/minecraft/entity/passive/VillagerEntity;)Z",at=@At("HEAD"),cancellable=true,require=1)
    private void jev$foodStart(ServerWorld world,VillagerEntity villager,CallbackInfoReturnable<Boolean> ci) {
        if (!FoodInventoryGuard.operationAllowed(villager.getInventory())) ci.setReturnValue(false);
    }
    @Inject(method="keepRunning(Lnet/minecraft/server/world/ServerWorld;Lnet/minecraft/entity/passive/VillagerEntity;J)V",at=@At("HEAD"),cancellable=true,require=1)
    private void jev$foodStep(ServerWorld world,VillagerEntity villager,long time,CallbackInfo ci) {
        if (!FoodInventoryGuard.operationAllowed(villager.getInventory())) ci.cancel();
    }
}
