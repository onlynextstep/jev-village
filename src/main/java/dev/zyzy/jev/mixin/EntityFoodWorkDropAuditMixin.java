package dev.zyzy.jev.mixin;

import dev.zyzy.jev.city.CityFoodAudit;
import net.minecraft.entity.Entity;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Entity.dropStack returns an ItemEntity even when spawn fails; observe the actual spawn boolean. */
@Mixin(Entity.class)
public abstract class EntityFoodWorkDropAuditMixin {
    @Redirect(method="dropStack(Lnet/minecraft/item/ItemStack;F)Lnet/minecraft/entity/ItemEntity;",
            at=@At(value="INVOKE",target="Lnet/minecraft/world/World;spawnEntity(Lnet/minecraft/entity/Entity;)Z"),require=1)
    private boolean jev$observeActualNativeWorkDrop(World world,Entity entity) {
        return CityFoodAudit.spawnNativeFoodWorkDrop(world,entity,()->world.spawnEntity(entity));
    }
}
