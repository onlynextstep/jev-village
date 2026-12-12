package dev.zyzy.jev.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.zyzy.jev.city.CityFoodAudit;
import net.minecraft.block.BlockState;
import net.minecraft.entity.ai.brain.task.FarmerWorkTask;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.GlobalPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Fixed 1.21.1 Yarn private native call sites. Original operations still execute exactly once. */
@Mixin(FarmerWorkTask.class)
public abstract class FarmerFoodWorkAuditMixin {
    @WrapOperation(method="performAdditionalWork(Lnet/minecraft/server/world/ServerWorld;Lnet/minecraft/entity/passive/VillagerEntity;)V",
            at=@At(value="INVOKE",target="Lnet/minecraft/entity/ai/brain/task/FarmerWorkTask;craftAndDropBread(Lnet/minecraft/entity/passive/VillagerEntity;)V"),require=1)
    private void jev$observeBread(FarmerWorkTask task,VillagerEntity farmer,Operation<Void> original) {
        if (farmer.getWorld() instanceof ServerWorld world && CityFoodAudit.enabled(world))
            CityFoodAudit.nativeFoodWork(world,farmer,"native-bake",()->original.call(task,farmer));
        else original.call(task,farmer);
    }
    @WrapOperation(method="performAdditionalWork(Lnet/minecraft/server/world/ServerWorld;Lnet/minecraft/entity/passive/VillagerEntity;)V",
            at=@At(value="INVOKE",target="Lnet/minecraft/entity/ai/brain/task/FarmerWorkTask;compostSeeds(Lnet/minecraft/server/world/ServerWorld;Lnet/minecraft/entity/passive/VillagerEntity;Lnet/minecraft/util/math/GlobalPos;Lnet/minecraft/block/BlockState;)V"),require=1)
    private void jev$observeCompost(FarmerWorkTask task,ServerWorld world,VillagerEntity farmer,GlobalPos site,BlockState state,Operation<Void> original) {
        if (CityFoodAudit.enabled(world))
            CityFoodAudit.nativeFoodWork(world,farmer,"native-compost",()->original.call(task,world,farmer,site,state));
        else original.call(task,world,farmer,site,state);
    }
}
