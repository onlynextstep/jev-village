package dev.zyzy.jev.mixin;
import dev.zyzy.jev.city.CityFoodSourceScatter;
import net.minecraft.entity.InventoryOwner;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.mob.MobEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(InventoryOwner.class)
public interface FoodScatterItemPickupMixin {
    @Inject(method="pickUpItem(Lnet/minecraft/entity/mob/MobEntity;Lnet/minecraft/entity/InventoryOwner;Lnet/minecraft/entity/ItemEntity;)V",at=@At("HEAD"),cancellable=true,require=1)
    private static void jev$beforeWholeInventoryPickup(MobEntity mob,InventoryOwner owner,ItemEntity item,CallbackInfo ci){if(!CityFoodSourceScatter.beforeItemMutation(item,"inventory-pickup"))ci.cancel();}
}
