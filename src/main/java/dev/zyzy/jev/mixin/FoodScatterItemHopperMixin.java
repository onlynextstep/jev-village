package dev.zyzy.jev.mixin;
import dev.zyzy.jev.city.CityFoodSourceScatter;
import net.minecraft.entity.ItemEntity;
import net.minecraft.block.entity.HopperBlockEntity;
import net.minecraft.inventory.Inventory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
@Mixin(HopperBlockEntity.class)
public abstract class FoodScatterItemHopperMixin {
    @Inject(method="extract(Lnet/minecraft/inventory/Inventory;Lnet/minecraft/entity/ItemEntity;)Z",at=@At("HEAD"),cancellable=true,require=1)
    private static void jev$beforeWholeGroundExtraction(Inventory target,ItemEntity item,CallbackInfoReturnable<Boolean> ci){if(!CityFoodSourceScatter.beforeItemMutation(item,"hopper-pickup"))ci.setReturnValue(false);}
}
