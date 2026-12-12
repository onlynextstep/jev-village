package dev.zyzy.jev.mixin;

import net.minecraft.inventory.Inventory;
import net.fabricmc.fabric.impl.transfer.item.InventoryStorageImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Fixed Fabric transfer-api-v1 5.4.4 inventory identity, without probing world/RNG again. */
@Mixin(value=InventoryStorageImpl.class,remap=false)
public interface FoodFabricInventoryStorageAccess {
    @Accessor(value="inventory",remap=false)
    Inventory jev$foodInventory();
}
