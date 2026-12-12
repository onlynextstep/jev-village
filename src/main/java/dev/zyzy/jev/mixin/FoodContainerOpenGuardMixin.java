package dev.zyzy.jev.mixin;
import dev.zyzy.jev.city.durability.FoodInventoryGuard;
import net.minecraft.block.entity.LootableContainerBlockEntity;
import net.minecraft.block.entity.LockableContainerBlockEntity;
import net.minecraft.inventory.Inventory;
import net.minecraft.entity.player.*;
import net.minecraft.screen.ScreenHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
@Mixin({LootableContainerBlockEntity.class,LockableContainerBlockEntity.class})
public abstract class FoodContainerOpenGuardMixin {
    @Inject(method="createMenu(ILnet/minecraft/entity/player/PlayerInventory;Lnet/minecraft/entity/player/PlayerEntity;)Lnet/minecraft/screen/ScreenHandler;",at=@At("HEAD"),cancellable=true,require=1)
    private void jev$foodOpen(int syncId,PlayerInventory playerInventory,PlayerEntity player,CallbackInfoReturnable<ScreenHandler> ci) {
        if (!FoodInventoryGuard.operationAllowed((Inventory)(Object)this)) ci.setReturnValue(null);
    }
}
