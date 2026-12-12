package dev.zyzy.jev.mixin;
import dev.zyzy.jev.city.durability.FoodEndpointQuarantine;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.server.world.ServerEntityManager;
import net.minecraft.world.entity.EntityLike;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
@Mixin(ServerEntityManager.class)
public abstract class FoodResidentLoadQuarantineMixin {
    @Inject(method="addEntity(Lnet/minecraft/world/entity/EntityLike;Z)Z",at=@At("HEAD"),require=1)
    private void jev$foodBeforeTracking(EntityLike entity, boolean existing, CallbackInfoReturnable<Boolean> ci) {
        if (entity instanceof VillagerEntity resident) FoodEndpointQuarantine.beforeResidentExposure(resident);
    }
}
