package dev.zyzy.jev.mixin;
import dev.zyzy.jev.city.durability.FoodInventoryGuard;
import net.minecraft.entity.ai.brain.task.GatherItemsVillagerTask;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.brain.MemoryModuleType;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.item.Item;
import java.util.Set;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(GatherItemsVillagerTask.class)
public abstract class FoodShareOperationGuardMixin {
    @Inject(method="keepRunning(Lnet/minecraft/server/world/ServerWorld;Lnet/minecraft/entity/passive/VillagerEntity;J)V",at=@At("HEAD"),cancellable=true,require=1)
    private void jev$foodShare(ServerWorld world,VillagerEntity villager,long tick,CallbackInfo ci) {
        var target= villager.getBrain().getOptionalRegisteredMemory(MemoryModuleType.INTERACTION_TARGET);
        if (!FoodInventoryGuard.operationAllowed(villager.getInventory())
            || target.filter(e -> e instanceof VillagerEntity v && !FoodInventoryGuard.operationAllowed(v.getInventory())).isPresent()) ci.cancel();
    }
    @Inject(method="giveHalfOfStack(Lnet/minecraft/entity/passive/VillagerEntity;Ljava/util/Set;Lnet/minecraft/entity/LivingEntity;)V",at=@At("HEAD"),cancellable=true,require=1)
    private static void jev$foodGive(VillagerEntity villager,Set<Item> items,LivingEntity target,CallbackInfo ci) {
        if (!FoodInventoryGuard.operationAllowed(villager.getInventory())
            || target instanceof VillagerEntity v && !FoodInventoryGuard.operationAllowed(v.getInventory())) ci.cancel();
    }
}
