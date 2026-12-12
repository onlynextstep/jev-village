package dev.zyzy.jev.city.economy;

import dev.zyzy.jev.city.durability.FoodInventoryGuard;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.item.Item;

import java.util.ArrayList;
import java.util.List;

/** Ordinary in-memory payment. The caller owns server-thread, identity and permission checks. */
public final class EmeraldInventoryTransfer {
    private EmeraldInventoryTransfer() {}

    public record Result(boolean transferred, String reason, int emeralds) {}

    /** Prepares both inventories before changing either. Saving uses their normal Minecraft lifecycle. */
    public static Result transfer(Inventory from, Inventory to, int amount) {
        return transferItem(from, to, amount, Items.EMERALD, false);
    }

    /** Actual default carrots for private business seed investment; components are never erased. */
    public static Result transferCarrots(Inventory from, Inventory to, int amount) {
        return transferItem(from, to, amount, Items.CARROT, true);
    }

    private static Result transferItem(Inventory from, Inventory to, int amount, Item item, boolean ordinary) {
        if (amount <= 0) return rejected("invalid-amount");
        if (from == null || to == null || from == to) return rejected("invalid-inventory");
        if (!FoodInventoryGuard.operationAllowed(from, to)) return rejected("inventory-busy");

        List<ItemStack> fromBefore = snapshot(from), toBefore = snapshot(to);
        if (fromBefore == null || toBefore == null) return rejected("invalid-stack");
        long available = fromBefore.stream().filter(stack -> stack.isOf(item)
                        && (!ordinary || ItemStack.areItemsAndComponentsEqual(stack, new ItemStack(item))))
                .mapToLong(ItemStack::getCount).sum();
        if (available < amount) return rejected(item == Items.EMERALD ? "insufficient-emeralds" : "insufficient-carrots");

        List<ItemStack> fromAfter = copy(fromBefore), toAfter = copy(toBefore);
        int remaining = amount;
        for (int slot = 0; slot < fromAfter.size() && remaining > 0; slot++) {
            ItemStack stack = fromAfter.get(slot);
            if (!stack.isOf(item) || ordinary && !ItemStack.areItemsAndComponentsEqual(stack, new ItemStack(item))) continue;
            int moved = Math.min(stack.getCount(), remaining);
            ItemStack payment = stack.copyWithCount(moved);
            if (!insert(to, toAfter, payment)) return rejected("insufficient-capacity");
            stack.decrement(moved);
            if (stack.isEmpty()) fromAfter.set(slot, ItemStack.EMPTY);
            remaining -= moved;
        }

        try {
            writeChanges(from, fromBefore, fromAfter);
            writeChanges(to, toBefore, toAfter);
            from.markDirty();
            to.markDirty();
        } catch (RuntimeException failure) {
            restore(from, fromBefore, fromAfter, failure);
            restore(to, toBefore, toAfter, failure);
            throw failure;
        }
        return new Result(true, "transferred", amount);
    }

    private static Result rejected(String reason) { return new Result(false, reason, 0); }

    private static List<ItemStack> snapshot(Inventory inventory) {
        List<ItemStack> result = new ArrayList<>(inventory.size());
        for (int slot = 0; slot < inventory.size(); slot++) {
            ItemStack stack = inventory.getStack(slot);
            if (stack == null || !stack.isEmpty()
                    && (stack.getCount() <= 0 || stack.getCount() > inventory.getMaxCount(stack))) return null;
            result.add(stack.copy());
        }
        return result;
    }

    private static List<ItemStack> copy(List<ItemStack> stacks) {
        return new ArrayList<>(stacks.stream().map(ItemStack::copy).toList());
    }

    private static boolean insert(Inventory inventory, List<ItemStack> planned, ItemStack payment) {
        // Merge matching components first, then use empty slots. Different coin components stay intact.
        for (int pass = 0; pass < 2 && !payment.isEmpty(); pass++) {
            for (int slot = 0; slot < planned.size() && !payment.isEmpty(); slot++) {
                ItemStack existing = planned.get(slot);
                if (pass == 0 ? existing.isEmpty() || !ItemStack.areItemsAndComponentsEqual(existing, payment)
                        : !existing.isEmpty()) continue;
                if (!inventory.isValid(slot, payment)) continue;
                int space = inventory.getMaxCount(payment) - existing.getCount();
                int moved = Math.min(space, payment.getCount());
                if (moved <= 0) continue;
                if (existing.isEmpty()) planned.set(slot, payment.copyWithCount(moved));
                else existing.increment(moved);
                payment.decrement(moved);
            }
        }
        return payment.isEmpty();
    }

    private static void writeChanges(Inventory inventory, List<ItemStack> before, List<ItemStack> after) {
        for (int slot = 0; slot < before.size(); slot++)
            if (!ItemStack.areEqual(before.get(slot), after.get(slot))) inventory.setStack(slot, after.get(slot).copy());
    }

    private static void restore(Inventory inventory, List<ItemStack> before, List<ItemStack> after,
                                RuntimeException original) {
        for (int slot = 0; slot < before.size(); slot++) {
            if (ItemStack.areEqual(before.get(slot), after.get(slot))) continue;
            try { inventory.setStack(slot, before.get(slot).copy()); }
            catch (RuntimeException restoreFailure) { original.addSuppressed(restoreFailure); }
        }
        try { inventory.markDirty(); }
        catch (RuntimeException restoreFailure) { original.addSuppressed(restoreFailure); }
    }
}
