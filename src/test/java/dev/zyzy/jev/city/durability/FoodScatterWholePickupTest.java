package dev.zyzy.jev.city.durability;

import java.util.*;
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
import static org.junit.jupiter.api.Assertions.*;

class FoodScatterWholePickupTest {
    private void run(String method) throws Throwable {
        MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodScatterWholePickupChecks", method);
    }
    @Test void wholeCargoExceedsOldTwoItemLimitAndDoesNotMutateOriginalInventories() throws Throwable { run("wholeCargoExceedsOldTwoItemLimitAndDoesNotMutateOriginalInventories"); }
    @Test void nativeExistingSlotsPrecedeAnEarlierEmptySlotAndUseMultipleSlots() throws Throwable { run("nativeExistingSlotsPrecedeAnEarlierEmptySlotAndUseMultipleSlots"); }
    @Test void allComponentsMustMatchBeforeAnExistingStackCanMerge() throws Throwable { run("allComponentsMustMatchBeforeAnExistingStackCanMerge"); }
    @Test void insufficientPartialCapacityDoesNotBecomeAWholePickup() throws Throwable { run("insufficientPartialCapacityDoesNotBecomeAWholePickup"); }
    @Test void fullIncompatibleInventoryCannotManufactureCapacity() throws Throwable { run("fullIncompatibleInventoryCannotManufactureCapacity"); }
    @Test void componentStackLimitAndNonstackableCargoUseActualNativeLimits() throws Throwable { run("componentStackLimitAndNonstackableCargoUseActualNativeLimits"); }
    @Test void emptyWrongSizedOrAbsentInputsFailClosed() throws Throwable { run("emptyWrongSizedOrAbsentInputsFailClosed"); }
    @Test void illegalCargoAndTargetStackCountsAreRejectedBeforeNativeClamping() throws Throwable { run("illegalCargoAndTargetStackCountsAreRejectedBeforeNativeClamping"); }
    @Test void immutableInputAndOutputBytesDoNotBorrowLiveStackComponents() throws Throwable { run("immutableInputAndOutputBytesDoNotBorrowLiveStackComponents"); }
    @Test void allEightSlotsAndComponentConservationHoldAcrossCapacityBoundaries() throws Throwable { run("allEightSlotsAndComponentConservationHoldAcrossCapacityBoundaries"); }
}

/** Executes actual fixed-version MC inventories/codecs, without gameplay Mixins
 * or game/native IO. These checks do not grant a runtime PICKUP capability. */
class FoodScatterWholePickupChecks {
    private static RegistryWrapper.WrapperLookup lookup;
    static void initializeRegistries() {
        SharedConstants.createGameVersion(); Bootstrap.initialize(); lookup = BuiltinRegistries.createWrapperLookup();
    }
    private static FoodInventoryImage image(ItemStack... stacks) {
        return FoodInventoryImage.fromStacks(Arrays.asList(stacks), lookup);
    }
    private static SimpleInventory fullIron() {
        var inventory = new SimpleInventory(8);
        for (int i = 0; i < 8; i++) inventory.setStack(i, new ItemStack(Items.IRON_INGOT, 64));
        return inventory;
    }
    private static ItemStack marked(int count, String name, String provenance) {
        var stack = new ItemStack(Items.EMERALD, count);
        stack.set(DataComponentTypes.CUSTOM_NAME, Text.literal(name));
        var nbt = new NbtCompound(); nbt.putString("provenance", provenance);
        stack.set(DataComponentTypes.CUSTOM_DATA, NbtComponent.of(nbt));
        return stack;
    }
    private static FoodInventoryImage capture(SimpleInventory inventory) {
        return FoodInventoryImage.capture(inventory, lookup);
    }
    private static FoodInventoryImage after(ItemStack cargo, SimpleInventory target) {
        return FoodScatterWholePickup.targetAfter(image(cargo), capture(target), lookup).orElseThrow();
    }

    void wholeCargoExceedsOldTwoItemLimitAndDoesNotMutateOriginalInventories() {
        var source = new SimpleInventory(1); source.setStack(0, new ItemStack(Items.CARROT, 5));
        var target = new SimpleInventory(8); target.setStack(6, new ItemStack(Items.WHEAT_SEEDS, 3));
        var sourceBefore = capture(source); var targetBefore = capture(target);
        var next = FoodScatterWholePickup.targetAfter(sourceBefore, targetBefore, lookup).orElseThrow();
        assertTrue(sourceBefore.matches(source, lookup)); assertTrue(targetBefore.matches(target, lookup));
        target.setStack(0, new ItemStack(Items.CARROT, 5));
        assertArrayEquals(capture(target).bytes(), next.bytes());
        assertEquals(5, source.getStack(0).getCount());
    }

    void nativeExistingSlotsPrecedeAnEarlierEmptySlotAndUseMultipleSlots() {
        var target = fullIron(); target.setStack(0, ItemStack.EMPTY);
        target.setStack(1, new ItemStack(Items.EMERALD, 60)); target.setStack(6, new ItemStack(Items.EMERALD, 60));
        var before = capture(target); var next = after(new ItemStack(Items.EMERALD, 13), target);
        assertTrue(before.matches(target, lookup));
        target.setStack(0, new ItemStack(Items.EMERALD, 5));
        target.setStack(1, new ItemStack(Items.EMERALD, 64)); target.setStack(6, new ItemStack(Items.EMERALD, 64));
        assertArrayEquals(capture(target).bytes(), next.bytes());
        // Thirteen coins span three slots; a one-slot planner is incorrect.
        assertEquals(133, next.decodeStacks(lookup).stream().filter(s -> s.isOf(Items.EMERALD)).mapToInt(ItemStack::getCount).sum());
    }

    void allComponentsMustMatchBeforeAnExistingStackCanMerge() {
        var target = fullIron(); target.setStack(0, marked(60, "coin", "different-source"));
        target.setStack(1, marked(60, "different-name", "source")); target.setStack(3, ItemStack.EMPTY);
        var next = after(marked(13, "coin", "source"), target);
        target.setStack(3, marked(13, "coin", "source"));
        assertArrayEquals(capture(target).bytes(), next.bytes());
        target.setStack(3, ItemStack.EMPTY); // Components cannot create merge capacity.
        target.setStack(3, new ItemStack(Items.IRON_INGOT, 64));
        assertTrue(FoodScatterWholePickup.targetAfter(image(marked(13, "coin", "source")), capture(target), lookup).isEmpty());
    }

    void insufficientPartialCapacityDoesNotBecomeAWholePickup() {
        var target = fullIron(); target.setStack(0, new ItemStack(Items.EMERALD, 52));
        var before = capture(target); var cargo = image(new ItemStack(Items.EMERALD, 13));
        assertTrue(FoodScatterWholePickup.targetAfter(cargo, before, lookup).isEmpty());
        assertTrue(before.matches(target, lookup)); assertEquals(13, cargo.decodeStacks(lookup).getFirst().getCount());
        var nativeRemainder = target.addStack(new ItemStack(Items.EMERALD, 13));
        assertEquals(1, nativeRemainder.getCount()); assertEquals(64, target.getStack(0).getCount());
    }

    void fullIncompatibleInventoryCannotManufactureCapacity() {
        var target = fullIron(); var before = capture(target);
        assertTrue(FoodScatterWholePickup.targetAfter(image(new ItemStack(Items.EMERALD, 13)), before, lookup).isEmpty());
        assertTrue(before.matches(target, lookup));
    }

    void componentStackLimitAndNonstackableCargoUseActualNativeLimits() {
        var target = fullIron(); var limited = marked(13, "limited", "source");
        limited.set(DataComponentTypes.MAX_STACK_SIZE, 16);
        target.setStack(0, limited.copyWithCount(14)); target.setStack(7, ItemStack.EMPTY);
        var next = after(limited, target);
        target.setStack(0, limited.copyWithCount(16)); target.setStack(7, limited.copyWithCount(11));
        assertArrayEquals(capture(target).bytes(), next.bytes());
        var tools = fullIron(); tools.setStack(5, ItemStack.EMPTY);
        var tool = new ItemStack(Items.IRON_SWORD); tool.set(DataComponentTypes.CUSTOM_NAME, Text.literal("original tool"));
        var toolAfter = after(tool, tools); tools.setStack(5, tool.copy());
        assertArrayEquals(capture(tools).bytes(), toolAfter.bytes());
        assertTrue(FoodScatterWholePickup.targetAfter(image(tool), capture(tools), lookup).isEmpty());
    }

    void emptyWrongSizedOrAbsentInputsFailClosed() {
        var source = image(new ItemStack(Items.EMERALD)); var target = capture(new SimpleInventory(8));
        assertThrows(IllegalArgumentException.class, () -> FoodScatterWholePickup.targetAfter(image(ItemStack.EMPTY), target, lookup));
        assertThrows(IllegalArgumentException.class, () -> FoodScatterWholePickup.targetAfter(image(new ItemStack(Items.EMERALD), ItemStack.EMPTY), target, lookup));
        assertThrows(IllegalArgumentException.class, () -> FoodScatterWholePickup.targetAfter(source, capture(new SimpleInventory(7)), lookup));
        assertThrows(IllegalArgumentException.class, () -> FoodScatterWholePickup.targetAfter(source, capture(new SimpleInventory(9)), lookup));
        assertThrows(IllegalArgumentException.class, () -> FoodScatterWholePickup.targetAfter(null, target, lookup));
        assertThrows(IllegalArgumentException.class, () -> FoodScatterWholePickup.targetAfter(source, null, lookup));
        assertThrows(IllegalArgumentException.class, () -> FoodScatterWholePickup.targetAfter(source, target, null));
    }

    void illegalCargoAndTargetStackCountsAreRejectedBeforeNativeClamping() {
        var target = capture(new SimpleInventory(8));
        assertThrows(IllegalArgumentException.class, () -> FoodScatterWholePickup.targetAfter(image(new ItemStack(Items.IRON_SWORD, 2)), target, lookup));
        var oversized = marked(17, "limited", "source"); oversized.set(DataComponentTypes.MAX_STACK_SIZE, 16);
        assertThrows(IllegalArgumentException.class, () -> FoodScatterWholePickup.targetAfter(image(oversized), target, lookup));
        var slots = new ArrayList<ItemStack>(Collections.nCopies(8, ItemStack.EMPTY)); slots.set(7, new ItemStack(Items.IRON_SWORD, 2));
        assertThrows(IllegalArgumentException.class, () -> FoodScatterWholePickup.targetAfter(image(new ItemStack(Items.EMERALD)), FoodInventoryImage.fromStacks(slots, lookup), lookup));
    }

    void immutableInputAndOutputBytesDoNotBorrowLiveStackComponents() {
        var cargo = marked(13, "coin", "source"); var target = new SimpleInventory(8);
        var source = image(cargo); var before = capture(target);
        byte[] sourceBytes = source.bytes(), targetBytes = before.bytes();
        var result = FoodScatterWholePickup.targetAfter(source, before, lookup).orElseThrow();
        cargo.setCount(1); cargo.set(DataComponentTypes.CUSTOM_NAME, Text.literal("changed"));
        var decoded = result.decodeStacks(lookup); decoded.getFirst().setCount(2);
        byte[] returned = result.bytes(); returned[0] = 0;
        assertArrayEquals(sourceBytes, source.bytes()); assertArrayEquals(targetBytes, before.bytes());
        assertArrayEquals(sourceBytes, image(result.decodeStacks(lookup).getFirst()).bytes());
        assertTrue(before.matches(target, lookup));
    }

    void allEightSlotsAndComponentConservationHoldAcrossCapacityBoundaries() {
        for (int compatibleSlot = 0; compatibleSlot < 8; compatibleSlot++) {
            for (int cargoCount : new int[]{1, 13, 64}) {
                var target = fullIron(); target.setStack(compatibleSlot, marked(64 - cargoCount, "coin", "source"));
                // A zero-count stack is actually empty; native still chooses that slot.
                var next = after(marked(cargoCount, "coin", "source"), target);
                target.setStack(compatibleSlot, marked(64, "coin", "source"));
                assertArrayEquals(capture(target).bytes(), next.bytes());
            }
        }
    }
}
