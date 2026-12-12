package dev.zyzy.jev.mixin;
import dev.zyzy.jev.city.durability.FoodInventoryGuard;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.ItemStack;
import java.util.List;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
/** Fallback only: complete operation gates are required before world/other-end effects. */
@Mixin(SimpleInventory.class)
public abstract class FoodSimpleInventoryGuardMixin {
    @Inject(method={"setStack(ILnet/minecraft/item/ItemStack;)V","clear()V","readNbtList(Lnet/minecraft/nbt/NbtList;Lnet/minecraft/registry/RegistryWrapper$WrapperLookup;)V"},at=@At("HEAD"),require=1)
    private void jev$foodWrite(CallbackInfo ci) { FoodInventoryGuard.requireWritable((Inventory)(Object)this); }
    @Inject(method={"removeStack(II)Lnet/minecraft/item/ItemStack;","removeStack(I)Lnet/minecraft/item/ItemStack;","removeItem(Lnet/minecraft/item/Item;I)Lnet/minecraft/item/ItemStack;"},at=@At("HEAD"),cancellable=true,require=1)
    private void jev$foodRemove(CallbackInfoReturnable<ItemStack> ci) {
        if (!FoodInventoryGuard.writable((Inventory)(Object)this)) ci.setReturnValue(ItemStack.EMPTY);
    }
    @Inject(method="addStack(Lnet/minecraft/item/ItemStack;)Lnet/minecraft/item/ItemStack;",at=@At("HEAD"),cancellable=true,require=1)
    private void jev$foodAdd(ItemStack stack,CallbackInfoReturnable<ItemStack> ci) {
        if (!FoodInventoryGuard.writable((Inventory)(Object)this)) ci.setReturnValue(stack.copy());
    }
    @Inject(method="clearToList()Ljava/util/List;",at=@At("HEAD"),cancellable=true,require=1)
    private void jev$foodClearList(CallbackInfoReturnable<List<ItemStack>> ci) {
        if (!FoodInventoryGuard.writable((Inventory)(Object)this)) ci.setReturnValue(List.of());
    }
}
