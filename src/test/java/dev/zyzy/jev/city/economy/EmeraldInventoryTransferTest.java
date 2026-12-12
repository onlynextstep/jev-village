package dev.zyzy.jev.city.economy;

import dev.zyzy.jev.city.durability.FoodInventoryGuard;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.BuiltinRegistries;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.text.Text;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class EmeraldInventoryTransferTest {
    private void run(String method) throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldInventoryTransferChecks", method);
    }
    @Test void paymentMergesCompatibleCoinsAndPreservesDifferentComponents() throws Throwable { run("paymentMergesCompatibleCoinsAndPreservesDifferentComponents"); }
    @Test void missingFundsAndInvalidAmountsDoNotChangeEitherInventory() throws Throwable { run("missingFundsAndInvalidAmountsDoNotChangeEitherInventory"); }
    @Test void capacityFailureIncludingPartialFitChangesNothing() throws Throwable { run("capacityFailureIncludingPartialFitChangesNothing"); }
    @Test void existingFoodIsolationIsRespected() throws Throwable { run("existingFoodIsolationIsRespected"); }
    @Test void executionExceptionRestoresBothInventories() throws Throwable { run("executionExceptionRestoresBothInventories"); }
    @Test void enterpriseSeedInvestmentPreservesNamedFoodAndHasNoCashEffect() throws Throwable { run("enterpriseSeedInvestmentPreservesNamedFoodAndHasNoCashEffect"); }
}

class EmeraldInventoryTransferChecks {
    void enterpriseSeedInvestmentPreservesNamedFoodAndHasNoCashEffect() {
        var from=new SimpleInventory(8);var to=new SimpleInventory(2);
        var named=new ItemStack(Items.CARROT,4);named.set(DataComponentTypes.CUSTOM_NAME,Text.literal("private meal"));
        from.setStack(0,named);from.setStack(1,new ItemStack(Items.CARROT,3));from.setStack(2,new ItemStack(Items.EMERALD,7));
        assertFalse(EmeraldInventoryTransfer.transferCarrots(from,to,4).transferred());
        assertTrue(EmeraldInventoryTransfer.transferCarrots(from,to,2).transferred());
        assertEquals(1,from.getStack(1).getCount());assertEquals(4,from.getStack(0).getCount());
        assertEquals(2,to.count(Items.CARROT));assertEquals(7,from.count(Items.EMERALD));assertEquals(0,to.count(Items.EMERALD));
        assertEquals(Text.literal("private meal"),from.getStack(0).get(DataComponentTypes.CUSTOM_NAME));
    }
    private static RegistryWrapper.WrapperLookup lookup;
    static void initializeRegistries() {
        SharedConstants.createGameVersion(); Bootstrap.initialize(); lookup = BuiltinRegistries.createWrapperLookup();
    }
    private ItemStack coin(int count, String name) {
        ItemStack stack = new ItemStack(Items.EMERALD, count);
        if (name != null) stack.set(DataComponentTypes.CUSTOM_NAME, Text.literal(name));
        return stack;
    }

    void paymentMergesCompatibleCoinsAndPreservesDifferentComponents() {
        var from = new SimpleInventory(8); var to = new SimpleInventory(8);
        from.setStack(0, coin(3, "A")); from.setStack(1, coin(4, "B"));
        from.setStack(2, new ItemStack(Items.CARROT, 7)); to.setStack(0, coin(62, "A"));
        var result = EmeraldInventoryTransfer.transfer(from, to, 5);
        assertTrue(result.transferred()); assertEquals(5, result.emeralds());
        assertTrue(from.getStack(0).isEmpty()); assertEquals(2, from.getStack(1).getCount());
        assertEquals(7, from.getStack(2).getCount()); assertEquals(64, to.getStack(0).getCount());
        assertEquals(1, to.getStack(1).getCount()); assertEquals(Text.literal("A"), to.getStack(1).get(DataComponentTypes.CUSTOM_NAME));
        assertEquals(2, to.getStack(2).getCount()); assertEquals(Text.literal("B"), to.getStack(2).get(DataComponentTypes.CUSTOM_NAME));
        assertEquals(69, from.count(Items.EMERALD) + to.count(Items.EMERALD));
    }

    void missingFundsAndInvalidAmountsDoNotChangeEitherInventory() {
        var from = new SimpleInventory(8); var to = new SimpleInventory(8); from.setStack(0, coin(2, null));
        var before = from.toNbtList(lookup).copy(); var targetBefore = to.toNbtList(lookup).copy();
        assertEquals("insufficient-emeralds", EmeraldInventoryTransfer.transfer(from, to, 3).reason());
        assertEquals("invalid-amount", EmeraldInventoryTransfer.transfer(from, to, -1).reason());
        assertEquals("invalid-amount", EmeraldInventoryTransfer.transfer(from, to, 0).reason());
        assertEquals("invalid-inventory", EmeraldInventoryTransfer.transfer(from, from, 1).reason());
        assertEquals(before, from.toNbtList(lookup)); assertEquals(targetBefore, to.toNbtList(lookup));
    }

    void capacityFailureIncludingPartialFitChangesNothing() {
        var from = new SimpleInventory(8); var to = new SimpleInventory(8); from.setStack(0, coin(4, "A"));
        for (int slot = 0; slot < to.size(); slot++) to.setStack(slot, new ItemStack(Items.CARROT, 64));
        to.setStack(0, coin(63, "A"));
        var before = from.toNbtList(lookup).copy(); var targetBefore = to.toNbtList(lookup).copy();
        assertEquals("insufficient-capacity", EmeraldInventoryTransfer.transfer(from, to, 2).reason());
        assertEquals(before, from.toNbtList(lookup)); assertEquals(targetBefore, to.toNbtList(lookup));
        to.setStack(0, coin(63, "B"));
        assertEquals("insufficient-capacity", EmeraldInventoryTransfer.transfer(from, to, 1).reason());
        assertEquals(63, to.getStack(0).getCount()); assertEquals(4, from.getStack(0).getCount());
    }

    void existingFoodIsolationIsRespected() {
        var from = new SimpleInventory(8); var to = new SimpleInventory(8); from.setStack(0, coin(2, null));
        try (var lease = FoodInventoryGuard.acquire(UUID.randomUUID(), UUID.randomUUID(), from)) {
            assertEquals("inventory-busy", EmeraldInventoryTransfer.transfer(from, to, 1).reason());
            assertEquals(2, from.count(Items.EMERALD)); assertTrue(to.isEmpty());
        }
        assertTrue(EmeraldInventoryTransfer.transfer(from, to, 1).transferred());
    }

    void executionExceptionRestoresBothInventories() {
        var from = new SimpleInventory(8); var to = new FailsOnceInventory(); from.setStack(0, coin(3, "A"));
        var before = from.toNbtList(lookup).copy(); var targetBefore = to.toNbtList(lookup).copy();
        to.fail = true;
        assertThrows(IllegalStateException.class, () -> EmeraldInventoryTransfer.transfer(from, to, 2));
        assertEquals(before, from.toNbtList(lookup)); assertEquals(targetBefore, to.toNbtList(lookup));
    }

    private static final class FailsOnceInventory extends SimpleInventory {
        boolean fail;
        FailsOnceInventory() { super(8); }
        @Override public void setStack(int slot, ItemStack stack) {
            super.setStack(slot, stack);
            if (fail) { fail = false; throw new IllegalStateException("test one ordinary execution failure"); }
        }
    }
}
