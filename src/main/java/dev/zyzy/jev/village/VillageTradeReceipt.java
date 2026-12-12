package dev.zyzy.jev.village;

import net.minecraft.block.entity.BarrelBlockEntity;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.item.ItemStack;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.village.TradeOffer;

import java.util.ArrayList;
import java.util.List;

/** A per-proposal source mark on real barrel items; it never grants or executes a trade. */
final class VillageTradeReceipt {
    private static final String KEY = "jev_trade_receipt";

    private VillageTradeReceipt() { }

    static boolean compatible(BarrelBlockEntity barrel, TradeOffer offer) {
        return marked(barrel, offer, "compatibility-check") != null;
    }

    static boolean mark(ServerWorld world, BlockPos store, TradeOffer offer, String receipt) {
        if (!world.isChunkLoaded(store)
                || !(world.getBlockEntity(store) instanceof BarrelBlockEntity barrel)
                || barrel.getLootTable() != null) return false;
        List<MarkedSlot> marked = marked(barrel, offer, receipt);
        if (marked == null) return false;
        for (MarkedSlot slot : marked) barrel.setStack(slot.index(), slot.stack());
        barrel.markDirty();
        return true;
    }

    static void clear(ServerWorld world, BlockPos store, String receipt) {
        if (!world.isChunkLoaded(store)
                || !(world.getBlockEntity(store) instanceof BarrelBlockEntity barrel)) return;
        boolean changed = false;
        for (int slot = 0; slot < barrel.size(); slot++) {
            ItemStack stack = barrel.getStack(slot);
            if (!has(stack, receipt)) continue;
            ItemStack copy = stack.copy();
            NbtComponent.set(DataComponentTypes.CUSTOM_DATA, copy, nbt -> nbt.remove(KEY));
            barrel.setStack(slot, copy);
            changed = true;
        }
        if (changed) barrel.markDirty();
    }

    /** Recover marks left by an unload or restart when the registered barrel becomes active again. */
    static void clearStale(ServerWorld world, BlockPos store, String activeReceipt) {
        if (!world.isChunkLoaded(store)
                || !(world.getBlockEntity(store) instanceof BarrelBlockEntity barrel)) return;
        boolean changed = false;
        for (int slot = 0; slot < barrel.size(); slot++) {
            ItemStack stack = barrel.getStack(slot);
            NbtComponent data = stack.get(DataComponentTypes.CUSTOM_DATA);
            if (data == null || !data.contains(KEY)) continue;
            if (activeReceipt != null && has(stack, activeReceipt)) continue;
            ItemStack copy = stack.copy();
            NbtComponent.set(DataComponentTypes.CUSTOM_DATA, copy, nbt -> nbt.remove(KEY));
            barrel.setStack(slot, copy);
            changed = true;
        }
        if (changed) barrel.markDirty();
    }

    static boolean has(ItemStack stack, String receipt) {
        if (stack.isEmpty()) return false;
        NbtComponent data = stack.get(DataComponentTypes.CUSTOM_DATA);
        return data != null && receipt.equals(data.copyNbt().getString(KEY));
    }

    private static List<MarkedSlot> marked(BarrelBlockEntity barrel, TradeOffer offer, String receipt) {
        List<MarkedSlot> slots = new ArrayList<>();
        int first = 0, second = 0, union = 0;
        for (int slot = 0; slot < barrel.size(); slot++) {
            ItemStack stack = barrel.getStack(slot);
            boolean firstMatch = offer.getFirstBuyItem().matches(stack);
            boolean secondMatch = offer.getSecondBuyItem().isPresent()
                    && offer.getSecondBuyItem().get().matches(stack);
            if (!firstMatch && !secondMatch) continue;
            ItemStack copy = stack.copy();
            NbtComponent.set(DataComponentTypes.CUSTOM_DATA, copy, nbt -> nbt.putString(KEY, receipt));
            // An offer requiring exact custom data cannot safely carry our source mark.
            if (firstMatch && !offer.getFirstBuyItem().matches(copy)
                    || secondMatch && !offer.getSecondBuyItem().orElseThrow().matches(copy)) return null;
            slots.add(new MarkedSlot(slot, copy));
            if (firstMatch) first += stack.getCount();
            if (secondMatch) second += stack.getCount();
            union += stack.getCount();
        }
        int firstNeeded = offer.getDisplayedFirstBuyItem().getCount();
        int secondNeeded = offer.getDisplayedSecondBuyItem().getCount();
        return first >= firstNeeded && second >= secondNeeded
                && union >= firstNeeded + secondNeeded ? slots : null;
    }

    private record MarkedSlot(int index, ItemStack stack) { }
}
