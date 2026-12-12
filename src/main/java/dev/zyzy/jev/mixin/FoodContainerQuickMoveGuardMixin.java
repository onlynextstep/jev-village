package dev.zyzy.jev.mixin;
import dev.zyzy.jev.city.durability.FoodInventoryGuard;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
@Mixin(GenericContainerScreenHandler.class)
public abstract class FoodContainerQuickMoveGuardMixin {
    @Inject(method="quickMove(Lnet/minecraft/entity/player/PlayerEntity;I)Lnet/minecraft/item/ItemStack;",at=@At("HEAD"),cancellable=true,require=1)
    private void jev$foodMove(PlayerEntity player,int slot,CallbackInfoReturnable<ItemStack> ci) {
        if (!FoodInventoryGuard.operationAllowed(((GenericContainerScreenHandler)(Object)this).getInventory())) ci.setReturnValue(ItemStack.EMPTY);
    }
}
