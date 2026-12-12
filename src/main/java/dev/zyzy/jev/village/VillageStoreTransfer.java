package dev.zyzy.jev.village;

import net.minecraft.inventory.Inventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;

import java.util.Set;

/** Server-thread-only bounded transfer. It never creates a stack without reducing the source. */
public final class VillageStoreTransfer {
    private static final Set<net.minecraft.item.Item> ACCEPTED = Set.of(
            Items.WHEAT, Items.WHEAT_SEEDS, Items.CARROT, Items.POTATO,
            Items.BEETROOT, Items.BEETROOT_SEEDS, Items.BREAD);

    private VillageStoreTransfer() { }

    public static boolean accepted(ItemStack stack) {
        return !stack.isEmpty() && ACCEPTED.contains(stack.getItem());
    }

    public static int firstCargoSlot(Inventory source) {
        return firstCargoSlot(source, false);
    }

    public static int firstCargoSlot(Inventory source, boolean reservePlantingSeed) {
        for (int slot = 0; slot < source.size(); slot++)
            if (accepted(source.getStack(slot))
                    && !plantingSeed(source.getStack(slot))) return slot;
        for (int slot = 0; slot < source.size(); slot++)
            if (accepted(source.getStack(slot))
                    && (!reservePlantingSeed || !plantingSeed(source.getStack(slot))
                        || source.getStack(slot).getCount() > 1)) return slot;
        return -1;
    }

    public static boolean plantingSeed(ItemStack stack) {
        return stack.isOf(Items.WHEAT_SEEDS) || stack.isOf(Items.BEETROOT_SEEDS)
                || stack.isOf(Items.CARROT) || stack.isOf(Items.POTATO);
    }

    public static boolean hasRoom(Inventory destination, ItemStack cargo) {
        return destinationSlot(destination, cargo) >= 0;
    }

    private static int destinationSlot(Inventory destination, ItemStack cargo) {
        if (!accepted(cargo)) return -1;
        for (int slot = 0; slot < destination.size(); slot++) {
            ItemStack current = destination.getStack(slot);
            if (!current.isEmpty() && ItemStack.areItemsAndComponentsEqual(current, cargo)
                    && current.getCount() < destination.getMaxCount(current)
                    && destination.isValid(slot, cargo)) return slot;
        }
        for (int slot = 0; slot < destination.size(); slot++) {
            if (destination.getStack(slot).isEmpty() && destination.isValid(slot, cargo)) return slot;
        }
        return -1;
    }

    /** Returns the actual amount moved, at most 16. The caller rechecks ownership and distance first. */
    public static int move(Inventory source, int sourceSlot, Inventory destination) {
        return move(source, sourceSlot, destination, 0);
    }

    /** Preserve reserve units in the source when the cargo is needed for planting. */
    public static int move(Inventory source, int sourceSlot, Inventory destination, int reserve) {
        return move(source, sourceSlot, destination, reserve, 16);
    }

    /** A bounded caller may request a smaller parcel; the existing storage action keeps its 16-item limit. */
    public static int move(Inventory source, int sourceSlot, Inventory destination, int reserve, int limit) {
        if (!dev.zyzy.jev.city.durability.FoodInventoryGuard.operationAllowed(source, destination)) return 0;
        if (source == destination || sourceSlot < 0 || sourceSlot >= source.size()) return 0;
        ItemStack cargo = source.getStack(sourceSlot);
        int targetSlot = destinationSlot(destination, cargo);
        if (targetSlot < 0) return 0;
        ItemStack existing = destination.getStack(targetSlot);
        int room = destination.getMaxCount(cargo) - existing.getCount();
        int amount = Math.min(Math.max(0, Math.min(16, limit)),
                Math.min(cargo.getCount() - Math.max(0, reserve), room));
        if (amount <= 0) return 0;
        ItemStack beforeSource = cargo.copy();
        ItemStack beforeTarget = existing.copy();
        ItemStack nextTarget = existing.isEmpty() ? cargo.copyWithCount(amount)
                : existing.copyWithCount(existing.getCount() + amount);
        ItemStack nextSource = cargo.getCount() == amount ? ItemStack.EMPTY
                : cargo.copyWithCount(cargo.getCount() - amount);
        try {
            destination.setStack(targetSlot, nextTarget);
            source.setStack(sourceSlot, nextSource);
            destination.markDirty();
            source.markDirty();
            return amount;
        } catch (RuntimeException failure) {
            destination.setStack(targetSlot, beforeTarget);
            source.setStack(sourceSlot, beforeSource);
            return 0;
        }
    }
}
