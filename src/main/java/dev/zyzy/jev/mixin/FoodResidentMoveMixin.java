package dev.zyzy.jev.mixin;

import dev.zyzy.jev.city.CityFoodTransactionService;
import net.minecraft.world.entity.EntityLike;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.server.world.ServerWorld;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Minecraft-dev 1.21.1/Yarn: observe after the actual tracking-section move, before a later save. */
@Mixin(targets = "net.minecraft.server.world.ServerEntityManager$Listener")
public abstract class FoodResidentMoveMixin {
    @Shadow @Final private EntityLike entity;

    @Inject(method = "updateEntityPosition()V", at = @At("RETURN"), require = 1)
    private void jev$observeResidentMove(CallbackInfo ci) {
        if (entity instanceof VillagerEntity resident && resident.getWorld() instanceof ServerWorld world)
            CityFoodTransactionService.onResidentMoved(world, resident);
    }
}
