package dev.zyzy.jev.mixin;

import dev.zyzy.jev.city.CityFoodAudit;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Fixed 1.21.1 Yarn terminal call sites only; merge and successful pickup are internal transfers. */
@Mixin(ItemEntity.class)
public abstract class ItemEntityFoodAuditMixin {
    @Unique private CityFoodAudit.GroundPickupSnapshot jev$beforePlayerPickup;

    @Inject(method = "onPlayerCollision(Lnet/minecraft/entity/player/PlayerEntity;)V", at = @At("HEAD"), require = 1)
    private void jev$beforePlayerPickup(PlayerEntity player, CallbackInfo ci) {
        jev$beforePlayerPickup = CityFoodAudit.beforePlayerPickup((ItemEntity)(Object)this, player);
    }

    @Inject(method = "onPlayerCollision(Lnet/minecraft/entity/player/PlayerEntity;)V", at = @At("RETURN"), require = 1)
    private void jev$afterPlayerPickup(PlayerEntity player, CallbackInfo ci) {
        var before = jev$beforePlayerPickup;
        jev$beforePlayerPickup = null;
        CityFoodAudit.afterPlayerPickup(before, (ItemEntity)(Object)this, player);
    }

    @Redirect(method = "tick()V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/entity/ItemEntity;discard()V", ordinal = 1), require = 1)
    private void jev$observeItemExpiry(ItemEntity item) {
        CityFoodAudit.expiredGroundItem(item, item::discard);
    }

    @Redirect(method = "damage(Lnet/minecraft/entity/damage/DamageSource;F)Z",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/entity/ItemEntity;discard()V"), require = 1)
    private void jev$observeItemDestruction(ItemEntity item) {
        CityFoodAudit.destroyedGroundItem(item, item::discard);
    }
}
