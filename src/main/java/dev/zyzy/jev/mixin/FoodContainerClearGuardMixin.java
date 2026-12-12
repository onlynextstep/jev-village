package dev.zyzy.jev.mixin;
import dev.zyzy.jev.city.durability.FoodInventoryGuard;
import net.minecraft.block.entity.LockableContainerBlockEntity;
import net.minecraft.inventory.Inventory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(LockableContainerBlockEntity.class)
public abstract class FoodContainerClearGuardMixin {
    @Inject(method="clear()V",at=@At("HEAD"),require=1)
    private void jev$foodClear(CallbackInfo ci) { FoodInventoryGuard.requireWritable((Inventory)(Object)this); }
}
