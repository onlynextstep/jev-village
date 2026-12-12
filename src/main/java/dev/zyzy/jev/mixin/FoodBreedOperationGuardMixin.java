package dev.zyzy.jev.mixin;
import dev.zyzy.jev.city.durability.FoodInventoryGuard;
import net.minecraft.entity.ai.brain.task.VillagerBreedTask;
import net.minecraft.entity.ai.brain.MemoryModuleType;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.server.world.ServerWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(VillagerBreedTask.class)
public abstract class FoodBreedOperationGuardMixin {
    @Unique private static boolean jev$parentsAvailable(VillagerEntity villager) {
        return FoodInventoryGuard.operationAllowed(villager.getInventory())
            && villager.getBrain().getOptionalRegisteredMemory(MemoryModuleType.BREED_TARGET)
               .filter(e -> e instanceof VillagerEntity v && !FoodInventoryGuard.operationAllowed(v.getInventory())).isEmpty();
    }
    @Inject(method="isReadyToBreed(Lnet/minecraft/entity/passive/VillagerEntity;)Z",at=@At("HEAD"),cancellable=true,require=1)
    private void jev$foodReady(VillagerEntity villager,CallbackInfoReturnable<Boolean> ci) {
        if (!jev$parentsAvailable(villager)) ci.setReturnValue(false);
    }
    @Inject(method="keepRunning(Lnet/minecraft/server/world/ServerWorld;Lnet/minecraft/entity/passive/VillagerEntity;J)V",at=@At("HEAD"),cancellable=true,require=1)
    private void jev$foodBreed(ServerWorld world,VillagerEntity villager,long tick,CallbackInfo ci) {
        if (!jev$parentsAvailable(villager)) ci.cancel();
    }
}
