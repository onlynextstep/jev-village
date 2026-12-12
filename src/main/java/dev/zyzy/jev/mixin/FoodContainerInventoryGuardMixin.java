package dev.zyzy.jev.mixin;
import dev.zyzy.jev.city.durability.FoodInventoryGuard;
import net.minecraft.block.entity.LockableContainerBlockEntity;
import net.minecraft.block.entity.LootableContainerBlockEntity;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
/** Both override and base entry are guarded before generateLoot or active-stack changes. */
@Mixin({LockableContainerBlockEntity.class,LootableContainerBlockEntity.class})
public abstract class FoodContainerInventoryGuardMixin {
    @Inject(method="setStack(ILnet/minecraft/item/ItemStack;)V",at=@At("HEAD"),require=1)
    private void jev$foodWrite(CallbackInfo ci) { FoodInventoryGuard.requireWritable((Inventory)(Object)this); }
    @Inject(method={"removeStack(II)Lnet/minecraft/item/ItemStack;","removeStack(I)Lnet/minecraft/item/ItemStack;"},at=@At("HEAD"),cancellable=true,require=1)
    private void jev$foodRemove(CallbackInfoReturnable<ItemStack> ci) {
        if (!FoodInventoryGuard.writable((Inventory)(Object)this)) ci.setReturnValue(ItemStack.EMPTY);
    }
}
