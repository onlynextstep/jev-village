package dev.zyzy.jev.mixin;
import dev.zyzy.jev.city.durability.FoodInventoryGuard;
import net.minecraft.entity.InventoryOwner;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(InventoryOwner.class)
public interface FoodInventoryPickupGuardMixin {
    @Inject(method="pickUpItem(Lnet/minecraft/entity/mob/MobEntity;Lnet/minecraft/entity/InventoryOwner;Lnet/minecraft/entity/ItemEntity;)V",at=@At("HEAD"),cancellable=true,require=1)
    private static void jev$foodPickup(MobEntity entity,InventoryOwner owner,ItemEntity item,CallbackInfo ci) {
        if (!FoodInventoryGuard.operationAllowed(owner.getInventory())) ci.cancel();
    }
}
