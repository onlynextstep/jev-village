package dev.zyzy.jev.mixin;
import dev.zyzy.jev.city.durability.FoodInventoryGuard;
import net.minecraft.entity.ai.brain.task.FarmerWorkTask;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.GlobalPos;
import net.minecraft.block.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(FarmerWorkTask.class)
public abstract class FoodFarmerWorkGuardMixin {
    @Inject(method="performAdditionalWork(Lnet/minecraft/server/world/ServerWorld;Lnet/minecraft/entity/passive/VillagerEntity;)V",at=@At("HEAD"),cancellable=true,require=1)
    private void jev$foodWork(ServerWorld world,VillagerEntity villager,CallbackInfo ci) {
        if (!FoodInventoryGuard.operationAllowed(villager.getInventory())) ci.cancel();
    }
    @Inject(method="craftAndDropBread(Lnet/minecraft/entity/passive/VillagerEntity;)V",at=@At("HEAD"),cancellable=true,require=1)
    private void jev$foodBread(VillagerEntity villager,CallbackInfo ci) {
        if (!FoodInventoryGuard.operationAllowed(villager.getInventory())) ci.cancel();
    }
    @Inject(method="compostSeeds(Lnet/minecraft/server/world/ServerWorld;Lnet/minecraft/entity/passive/VillagerEntity;Lnet/minecraft/util/math/GlobalPos;Lnet/minecraft/block/BlockState;)V",at=@At("HEAD"),cancellable=true,require=1)
    private void jev$foodCompost(ServerWorld world,VillagerEntity villager,GlobalPos site,BlockState state,CallbackInfo ci) {
        if (!FoodInventoryGuard.operationAllowed(villager.getInventory())) ci.cancel();
    }
}
