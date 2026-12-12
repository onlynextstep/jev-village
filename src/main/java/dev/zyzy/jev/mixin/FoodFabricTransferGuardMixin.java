package dev.zyzy.jev.mixin;

import dev.zyzy.jev.city.durability.FoodInventoryGuard;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.fabricmc.fabric.impl.transfer.item.InventoryStorageImpl;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Gate the real backing slot BEFORE canInsert, updateSnapshots and createSnapshot.
 * Fabric's sided wrappers delegate to these concrete methods. Returning zero preserves
 * the surrounding Fabric transaction's normal rollback; no writes or snapshots are suppressed later.
 * Lifecycle prerequisite: the map owner must not acquire a social inventory lease while
 * Transaction.isOpen() (including close/final callbacks) on the owning server thread.
 */
@Mixin(targets="net.fabricmc.fabric.impl.transfer.item.InventorySlotWrapper",remap=false)
public abstract class FoodFabricTransferGuardMixin {
    @Shadow(remap=false) @Final private InventoryStorageImpl storage;

    @Inject(method="insert(Lnet/fabricmc/fabric/api/transfer/v1/item/ItemVariant;JLnet/fabricmc/fabric/api/transfer/v1/transaction/TransactionContext;)J",
            at=@At("HEAD"),cancellable=true,require=1,remap=false)
    private void jev$foodInsert(ItemVariant variant,long amount,TransactionContext transaction,CallbackInfoReturnable<Long> ci) {
        if (!FoodInventoryGuard.operationAllowed(((FoodFabricInventoryStorageAccess)(Object)storage).jev$foodInventory()))
            ci.setReturnValue(0L);
    }

    @Inject(method="extract(Lnet/fabricmc/fabric/api/transfer/v1/item/ItemVariant;JLnet/fabricmc/fabric/api/transfer/v1/transaction/TransactionContext;)J",
            at=@At("HEAD"),cancellable=true,require=1,remap=false)
    private void jev$foodExtract(ItemVariant variant,long amount,TransactionContext transaction,CallbackInfoReturnable<Long> ci) {
        if (!FoodInventoryGuard.operationAllowed(((FoodFabricInventoryStorageAccess)(Object)storage).jev$foodInventory()))
            ci.setReturnValue(0L);
    }
}
