package dev.zyzy.jev.city.economy;

import net.minecraft.inventory.Inventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;

/** Ordinary labor delivers vanilla carrots, never custom-component personal food. */
public final class EmeraldLaborCargo {
    private EmeraldLaborCargo() { }

    /** Economic planting never consumes named or otherwise customized private carrots. */
    public static int seedSlot(Inventory inventory) {
        var ordinary = new ItemStack(Items.CARROT);
        for (int slot = 0; slot < inventory.size(); slot++)
            if (ItemStack.areItemsAndComponentsEqual(inventory.getStack(slot), ordinary)) return slot;
        return -1;
    }

    /** Only default-component carrots can represent an undelivered public parcel or planting seed. */
    public static int defaultCarrots(Inventory inventory) {
        var ordinary = new ItemStack(Items.CARROT);
        int total = 0;
        for (int slot = 0; slot < inventory.size(); slot++) {
            var stack = inventory.getStack(slot);
            if (stack.isOf(Items.CARROT) && (stack.getCount() < 0 || stack.getCount() > 64)) return -1;
            if (ItemStack.areItemsAndComponentsEqual(stack, ordinary)) total += stack.getCount();
        }
        return total;
    }

    /** The saved remaining parcel is public; every other ordinary carrot stays private. */
    public static int deliveryReserve(Inventory inventory,int remaining) {
        int total=defaultCarrots(inventory);
        return remaining<1||remaining>64||total<remaining?-1:total-remaining;
    }
    /** Labor delivery leaves the worker's ordinary planting seed, without reserving a public meal. */
    public static int slotReserve(Inventory inventory, int slot, int privateSeedReserve) {
        if (privateSeedReserve < 0 || slot < 0 || slot >= inventory.size()) return -1;
        var stack = inventory.getStack(slot);
        if (!ItemStack.areItemsAndComponentsEqual(stack, new ItemStack(Items.CARROT))) return -1;
        int total = defaultCarrots(inventory);
        if (total < privateSeedReserve) return -1;
        return Math.max(0, privateSeedReserve - (total - stack.getCount()));
    }

    public static int slot(Inventory inventory, int privateSeedReserve) {
        for (int slot = 0; slot < inventory.size(); slot++) {
            var stack = inventory.getStack(slot);
            int reserve = slotReserve(inventory, slot, privateSeedReserve);
            if (reserve >= 0 && stack.getCount() > reserve) return slot;
        }
        return -1;
    }
}
