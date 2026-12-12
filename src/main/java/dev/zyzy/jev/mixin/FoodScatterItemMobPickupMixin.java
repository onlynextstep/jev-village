package dev.zyzy.jev.mixin;
import dev.zyzy.jev.city.CityFoodSourceScatter;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.mob.MobEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(MobEntity.class)
public abstract class FoodScatterItemMobPickupMixin {
    @Inject(method="loot(Lnet/minecraft/entity/ItemEntity;)V",at=@At("HEAD"),cancellable=true,require=1)
    private void jev$beforeWholeEquipPickup(ItemEntity item,CallbackInfo ci){if(!CityFoodSourceScatter.beforeItemMutation(item,"mob-equipment-pickup"))ci.cancel();}
}
