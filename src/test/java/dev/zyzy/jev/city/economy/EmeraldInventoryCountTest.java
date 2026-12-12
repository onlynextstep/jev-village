package dev.zyzy.jev.city.economy;

import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.BuiltinRegistries;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.text.Text;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class EmeraldInventoryCountTest {
    private void run(String name) throws Throwable { EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldInventoryCountChecks", name); }
    @Test void actualEmeraldsAcrossSlotsKeepComponentsAndDoNotCountBlocksOrOtherAssets() throws Throwable { run("actualEmeraldsAcrossSlotsKeepComponentsAndDoNotCountBlocksOrOtherAssets"); }
    @Test void loadedEmptyInventoryIsKnownZeroAndEveryQueryObservesCurrentActualStacks() throws Throwable { run("loadedEmptyInventoryIsKnownZeroAndEveryQueryObservesCurrentActualStacks"); }
    @Test void oversizedActualStackIsUnknownAndNeverClampedOrRepaired() throws Throwable { run("oversizedActualStackIsUnknownAndNeverClampedOrRepaired"); }
    @Test void componentMaximumMismatchIsUnknownWithoutChangingTheStack() throws Throwable { run("componentMaximumMismatchIsUnknownWithoutChangingTheStack"); }
    @Test void validComponentStackMaximumStillCountsActualItems() throws Throwable { run("validComponentStackMaximumStillCountsActualItems"); }
    @Test void absentOrUnsupportedInventoryIsUnknownAndNeverZero() throws Throwable { run("absentOrUnsupportedInventoryIsUnknownAndNeverZero"); }
}

class EmeraldInventoryCountChecks {
    private static RegistryWrapper.WrapperLookup lookup;
    static void initializeRegistries() { SharedConstants.createGameVersion(); Bootstrap.initialize(); lookup = BuiltinRegistries.createWrapperLookup(); }
    private ItemStack marked(int count) {
        var stack = new ItemStack(Items.EMERALD, count);
        var data = new NbtCompound(); data.putString("provenance", "test-fixture-existing-coins");
        stack.set(DataComponentTypes.CUSTOM_DATA, NbtComponent.of(data));
        stack.set(DataComponentTypes.CUSTOM_NAME, Text.literal("Existing coin")); return stack;
    }
    void actualEmeraldsAcrossSlotsKeepComponentsAndDoNotCountBlocksOrOtherAssets() {
        var inventory = new SimpleInventory(8);
        inventory.setStack(1, new ItemStack(Items.EMERALD, 2)); inventory.setStack(6, marked(3));
        inventory.setStack(2, new ItemStack(Items.EMERALD_BLOCK, 1));
        inventory.setStack(4, new ItemStack(Items.CARROT, 7)); inventory.setStack(7, new ItemStack(Items.DIAMOND, 4));
        var before = inventory.toNbtList(lookup).copy();
        var stackReferences = List.of(inventory.getStack(1), inventory.getStack(6), inventory.getStack(2), inventory.getStack(4), inventory.getStack(7));
        var result = EmeraldAccountService.countEmeralds(inventory);
        assertTrue(result.known()); assertEquals(5L, result.emeraldCount());
        assertEquals(List.of(new EmeraldAccountService.SlotCount(1,2), new EmeraldAccountService.SlotCount(6,3)), result.slots());
        assertEquals(before, inventory.toNbtList(lookup));
        assertSame(stackReferences.get(0), inventory.getStack(1)); assertSame(stackReferences.get(1), inventory.getStack(6));
        assertSame(stackReferences.get(2), inventory.getStack(2)); assertSame(stackReferences.get(3), inventory.getStack(4)); assertSame(stackReferences.get(4), inventory.getStack(7));
    }
    void loadedEmptyInventoryIsKnownZeroAndEveryQueryObservesCurrentActualStacks() {
        var inventory = new SimpleInventory(8);
        var first = EmeraldAccountService.countEmeralds(inventory);
        assertTrue(first.known()); assertEquals(0L, first.emeraldCount()); assertTrue(first.slots().isEmpty());
        inventory.setStack(0, new ItemStack(Items.EMERALD, 5));
        assertEquals(5L, EmeraldAccountService.countEmeralds(inventory).emeraldCount());
        inventory.getStack(0).decrement(2);
        assertEquals(3L, EmeraldAccountService.countEmeralds(inventory).emeraldCount());
        inventory.setStack(0, new ItemStack(Items.EMERALD_BLOCK, 1));
        assertEquals(0L, EmeraldAccountService.countEmeralds(inventory).emeraldCount());
    }
    void oversizedActualStackIsUnknownAndNeverClampedOrRepaired() {
        var inventory = new SimpleInventory(8); inventory.setStack(0, marked(5));
        // setStack itself clamps; mutate the real stored stack afterwards to create the invalid observation.
        inventory.getStack(0).setCount(65); var before = inventory.toNbtList(lookup).copy();
        var result = EmeraldAccountService.countEmeralds(inventory);
        assertFalse(result.known()); assertNull(result.emeraldCount()); assertFalse(result.reason().isBlank());
        assertEquals(65, inventory.getStack(0).getCount()); assertEquals(before, inventory.toNbtList(lookup));
    }
    void componentMaximumMismatchIsUnknownWithoutChangingTheStack() {
        var inventory = new SimpleInventory(27); inventory.setStack(3, marked(5));
        inventory.getStack(3).set(DataComponentTypes.MAX_STACK_SIZE, 4);
        var before = inventory.toNbtList(lookup).copy(); var result = EmeraldAccountService.countEmeralds(inventory);
        assertFalse(result.known()); assertNull(result.emeraldCount());
        assertEquals(5, inventory.getStack(3).getCount()); assertEquals(4, inventory.getStack(3).getMaxCount());
        assertEquals(before, inventory.toNbtList(lookup));
    }
    void validComponentStackMaximumStillCountsActualItems() {
        var coin = marked(13); coin.set(DataComponentTypes.MAX_STACK_SIZE, 16);
        var inventory = new SimpleInventory(27); inventory.setStack(5, coin);
        var before = inventory.toNbtList(lookup).copy(); var result = EmeraldAccountService.countEmeralds(inventory);
        assertTrue(result.known()); assertEquals(13L, result.emeraldCount());
        assertEquals(List.of(new EmeraldAccountService.SlotCount(5,13)), result.slots()); assertEquals(before, inventory.toNbtList(lookup));
    }
    void absentOrUnsupportedInventoryIsUnknownAndNeverZero() {
        var missing = EmeraldAccountService.countEmeralds(null);
        assertFalse(missing.known()); assertNull(missing.emeraldCount());
        var unsupported = new SimpleInventory(54); unsupported.setStack(0,marked(13));
        var before = unsupported.toNbtList(lookup).copy(); var result = EmeraldAccountService.countEmeralds(unsupported);
        assertFalse(result.known()); assertNull(result.emeraldCount()); assertEquals(before,unsupported.toNbtList(lookup));
    }
}
