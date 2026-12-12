package dev.zyzy.jev.city.durability;

import java.util.Optional;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.registry.RegistryWrapper;

/** Detached native capacity projection, not a pickup authorization or live mutation.
 * Fixed 1.21.1 Yarn SimpleInventory.addStack first fills compatible existing slots,
 * then the first empty slot. No entity, lease, save proof or financial head is changed.
 */
public final class FoodScatterWholePickup {
    private FoodScatterWholePickup() { }

    /** Returns the exact eight-slot after image only when the entire one-slot cargo
     * fits. Insufficient capacity returns empty; malformed/empty cargo, invalid slot
     * counts or stack limits fail closed. Emerald capacity does not imply that a
     * vanilla villager canGather it or that an economic action was approved.
     */
    public static Optional<FoodInventoryImage> targetAfter(FoodInventoryImage sourceOneSlot,
            FoodInventoryImage targetEightSlots, RegistryWrapper.WrapperLookup lookup) {
        if (sourceOneSlot == null || targetEightSlots == null || lookup == null
                || sourceOneSlot.size() != 1 || targetEightSlots.size() != 8)
            throw invalid();
        var cargo = sourceOneSlot.decodeStacks(lookup).getFirst();
        if (cargo.isEmpty() || cargo.getCount() > cargo.getMaxCount()) throw invalid();
        var detached = new SimpleInventory(8);
        // Validate all eight slots before any mutation; copies have no live owner.
        targetEightSlots.restoreExact(detached, lookup);
        var remainder = detached.addStack(cargo.copy());
        if (!remainder.isEmpty()) return Optional.empty();
        return Optional.of(FoodInventoryImage.capture(detached, lookup));
    }

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("food-scatter-whole-pickup-inventory-invalid");
    }
}
