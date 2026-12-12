package dev.zyzy.jev.mixin;
import dev.zyzy.jev.city.durability.FoodInventoryGuard;
import net.minecraft.block.entity.HopperBlockEntity;
import net.minecraft.block.entity.Hopper;
import net.minecraft.inventory.Inventory;
import net.minecraft.entity.ItemEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;
import net.minecraft.util.math.*;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
@Mixin(HopperBlockEntity.class)
public abstract class FoodHopperOperationGuardMixin {
    @Unique private static final ThreadLocal<Boolean> jev$selectedBusy = new ThreadLocal<>();
    @Shadow private static Inventory getOutputInventory(World world,BlockPos pos,HopperBlockEntity hopper) { throw new AssertionError(); }
    @Inject(method="insert(Lnet/minecraft/world/World;Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/block/entity/HopperBlockEntity;)Z",at=@At("HEAD"),cancellable=true,require=1)
    private static void jev$foodInsert(World world,BlockPos pos,HopperBlockEntity hopper,CallbackInfoReturnable<Boolean> ci) {
        jev$selectedBusy.remove();
        if (!FoodInventoryGuard.operationAllowed(hopper)) ci.setReturnValue(false);
    }
    @Redirect(method="insert(Lnet/minecraft/world/World;Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/block/entity/HopperBlockEntity;)Z",
            at=@At(value="INVOKE",target="Lnet/minecraft/block/entity/HopperBlockEntity;getOutputInventory(Lnet/minecraft/world/World;Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/block/entity/HopperBlockEntity;)Lnet/minecraft/inventory/Inventory;"),require=1)
    private static Inventory jev$foodActualOutput(World world,BlockPos pos,HopperBlockEntity hopper) {
        Inventory selected = getOutputInventory(world,pos,hopper);
        if (!FoodInventoryGuard.operationAllowed(hopper,selected)) jev$selectedBusy.set(true);
        // Fabric treats null as permission to search its own Storage fallback.
        return selected;
    }
    @Inject(method="insert(Lnet/minecraft/world/World;Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/block/entity/HopperBlockEntity;)Z",
            at=@At(value="INVOKE_ASSIGN",target="Lnet/minecraft/block/entity/HopperBlockEntity;getOutputInventory(Lnet/minecraft/world/World;Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/block/entity/HopperBlockEntity;)Lnet/minecraft/inventory/Inventory;"),cancellable=true,require=1)
    private static void jev$foodSelectedOutput(World world,BlockPos pos,HopperBlockEntity hopper,CallbackInfoReturnable<Boolean> ci) {
        boolean busy=Boolean.TRUE.equals(jev$selectedBusy.get()); jev$selectedBusy.remove();
        if (busy) ci.setReturnValue(false);
    }
    @Inject(method="insert(Lnet/minecraft/world/World;Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/block/entity/HopperBlockEntity;)Z",at=@At("RETURN"),require=1)
    private static void jev$foodInsertFinished(World world,BlockPos pos,HopperBlockEntity hopper,CallbackInfoReturnable<Boolean> ci) { jev$selectedBusy.remove(); }
    @Inject(method="extract(Lnet/minecraft/block/entity/Hopper;Lnet/minecraft/inventory/Inventory;ILnet/minecraft/util/math/Direction;)Z",at=@At("HEAD"),cancellable=true,require=1)
    private static void jev$foodExtract(Hopper hopper,Inventory source,int slot,Direction side,CallbackInfoReturnable<Boolean> ci) {
        if (!FoodInventoryGuard.operationAllowed(hopper,source)) ci.setReturnValue(false);
    }
    @Inject(method="extract(Lnet/minecraft/inventory/Inventory;Lnet/minecraft/entity/ItemEntity;)Z",at=@At("HEAD"),cancellable=true,require=1)
    private static void jev$foodGround(Inventory target,ItemEntity item,CallbackInfoReturnable<Boolean> ci) {
        if (!FoodInventoryGuard.operationAllowed(target)) ci.setReturnValue(false);
    }
    @Inject(method="transfer(Lnet/minecraft/inventory/Inventory;Lnet/minecraft/inventory/Inventory;Lnet/minecraft/item/ItemStack;Lnet/minecraft/util/math/Direction;)Lnet/minecraft/item/ItemStack;",at=@At("HEAD"),cancellable=true,require=1)
    private static void jev$foodTransfer(Inventory source,Inventory target,ItemStack stack,Direction side,CallbackInfoReturnable<ItemStack> ci) {
        if (!FoodInventoryGuard.operationAllowed(source,target)) ci.setReturnValue(stack);
    }
    @Inject(method="transfer(Lnet/minecraft/inventory/Inventory;Lnet/minecraft/inventory/Inventory;Lnet/minecraft/item/ItemStack;ILnet/minecraft/util/math/Direction;)Lnet/minecraft/item/ItemStack;",at=@At("HEAD"),cancellable=true,require=1)
    private static void jev$foodSlotTransfer(Inventory source,Inventory target,ItemStack stack,int slot,Direction side,CallbackInfoReturnable<ItemStack> ci) {
        if (!FoodInventoryGuard.operationAllowed(source,target)) ci.setReturnValue(stack);
    }
}
