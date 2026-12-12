package dev.zyzy.jev.city.durability;

import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.*;
import net.minecraft.registry.BuiltinRegistries;
import net.minecraft.registry.RegistryWrapper;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class FoodInventoryImageTest {
    @Test void snapshotRetainsEmptySlotsEveryItemComponentAndOwnsItsBytes() throws Throwable { MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodInventoryImageTestChecks", "snapshotRetainsEmptySlotsEveryItemComponentAndOwnsItsBytes"); }
    @Test void canonicalCompoundOrderDoesNotAlterTheDigestEvenForHashCollisionKeys() throws Throwable { MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodInventoryImageTestChecks", "canonicalCompoundOrderDoesNotAlterTheDigestEvenForHashCollisionKeys"); }
    @Test void suppliedBytesRemainIndependentFromValidationStoredImageAndDigest() throws Throwable { MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodInventoryImageTestChecks", "suppliedBytesRemainIndependentFromValidationStoredImageAndDigest"); }
    @Test void registryInvalidOrNormalizedImagesAreRejectedBeforeAnyInventoryMutation() throws Throwable { MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodInventoryImageTestChecks", "registryInvalidOrNormalizedImagesAreRejectedBeforeAnyInventoryMutation"); }
    @Test void vanillaReadNbtMergesSlotsButSlotMirrorMatchesExactComponentMultiset() throws Throwable { MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodInventoryImageTestChecks", "vanillaReadNbtMergesSlotsButSlotMirrorMatchesExactComponentMultiset"); }
    @Test void truncatedTrailingOversizedAndDeepInputsAreRejectedBeforeTheyCanBeRestored() throws Throwable { MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodInventoryImageTestChecks", "truncatedTrailingOversizedAndDeepInputsAreRejectedBeforeTheyCanBeRestored"); }
    @Test void schemaSlotCountAndEmptyMarkersAreStrictAndImageContainsNoFoodClock() throws Throwable { MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodInventoryImageTestChecks", "schemaSlotCountAndEmptyMarkersAreStrictAndImageContainsNoFoodClock"); }
}

class FoodInventoryImageTestChecks {
    private static RegistryWrapper.WrapperLookup lookup;
    static void initializeRegistries() {
        SharedConstants.createGameVersion(); Bootstrap.initialize(); lookup = BuiltinRegistries.createWrapperLookup();
    }
    private ItemStack marked(int count, String value) {
        var stack = new ItemStack(Items.CARROT, count); var data = new NbtCompound(); data.putString("origin", value);
        stack.set(DataComponentTypes.CUSTOM_DATA, NbtComponent.of(data)); return stack;
    }

    void snapshotRetainsEmptySlotsEveryItemComponentAndOwnsItsBytes() {
        var inventory = new SimpleInventory(8); inventory.setStack(5, marked(4, "original"));
        inventory.setStack(7, new ItemStack(Items.WHEAT_SEEDS, 2));
        var image = FoodInventoryImage.capture(inventory, lookup); var bytes = image.bytes();
        assertTrue(image.matches(inventory, lookup)); assertEquals(8, image.size());
        bytes[0] = 0; inventory.getStack(5).decrement(1);
        assertFalse(image.matches(inventory, lookup));
        assertEquals(image.digest(), FoodInventoryImage.fromBytes(image.bytes()).digest());
        image.restoreExact(inventory, lookup);
        assertEquals(4, inventory.getStack(5).getCount()); assertTrue(inventory.getStack(0).isEmpty());
        assertEquals("original", inventory.getStack(5).get(DataComponentTypes.CUSTOM_DATA).copyNbt().getString("origin"));
        assertTrue(image.matches(inventory, lookup));
        var decoded = image.decodeStacks(lookup); decoded.get(5).decrement(3);
        assertTrue(image.matches(inventory, lookup));
    }

    void canonicalCompoundOrderDoesNotAlterTheDigestEvenForHashCollisionKeys() {
        var first = new NbtCompound(); first.putInt("Aa", 1); first.putInt("BB", 2);
        var second = new NbtCompound(); second.putInt("BB", 2); second.putInt("Aa", 1);
        var a = new ItemStack(Items.CARROT, 2); a.set(DataComponentTypes.CUSTOM_DATA,NbtComponent.of(first));
        var b = new ItemStack(Items.CARROT, 2); b.set(DataComponentTypes.CUSTOM_DATA,NbtComponent.of(second));
        assertArrayEquals(FoodInventoryImage.fromStacks(List.of(a),lookup).bytes(),
                FoodInventoryImage.fromStacks(List.of(b),lookup).bytes());
    }

    void suppliedBytesRemainIndependentFromValidationStoredImageAndDigest() {
        var original = FoodInventoryImage.fromStacks(List.of(marked(2,"owned")),lookup);
        var supplied = original.bytes();
        var parsed = FoodInventoryImage.fromBytes(supplied);
        Arrays.fill(supplied,(byte)0);
        assertArrayEquals(original.bytes(),parsed.bytes());
        assertEquals(original.digest(),parsed.digest());
        assertEquals(2,parsed.decodeStacks(lookup).get(0).getCount());
    }

    void registryInvalidOrNormalizedImagesAreRejectedBeforeAnyInventoryMutation() {
        var valid = FoodInventoryImage.fromStacks(List.of(new ItemStack(Items.CARROT,2)),lookup);
        var base = FoodInventoryImage.readCanonical(valid.bytes(),FoodInventoryImage.MAX_BYTES);
        var shortId = base.copy(); stack(shortId).putString("id","carrot");
        var missingItem = base.copy(); stack(missingItem).putString("id","jev:missing_food_item");
        var invalidComponent = base.copy();
        var invalidComponents = new NbtCompound(); invalidComponents.putString("minecraft:custom_data","wrong-type");
        stack(invalidComponent).put("components",invalidComponents);
        var unknownComponent = base.copy();
        var unknownComponents = new NbtCompound(); unknownComponents.putInt("jev:missing_food_component",1);
        stack(unknownComponent).put("components",unknownComponents);
        var overMax = base.copy(); stack(overMax).putInt("count",65);
        for(var raw:new NbtCompound[]{shortId,missingItem,invalidComponent,unknownComponent,overMax}) {
            var image = FoodInventoryImage.fromBytes(FoodInventoryImage.canonicalBytes(raw,FoodInventoryImage.MAX_BYTES));
            var destination = new SimpleInventory(1); destination.setStack(0,marked(7,"untouched"));
            var before = FoodInventoryImage.capture(destination,lookup);
            assertThrows(IllegalArgumentException.class,() -> image.decodeStacks(lookup));
            assertThrows(IllegalArgumentException.class,() -> image.restoreExact(destination,lookup));
            assertTrue(before.matches(destination,lookup));
        }
    }

    private static NbtCompound stack(NbtCompound image) {
        return image.getList("slots",10).getCompound(0).getCompound("stack");
    }

    void vanillaReadNbtMergesSlotsButSlotMirrorMatchesExactComponentMultiset() {
        var original = new SimpleInventory(8); original.setStack(3,marked(2,"same")); original.setStack(6,marked(4,"same"));
        var image = FoodInventoryImage.capture(original,lookup);
        var compacted = new SimpleInventory(8); compacted.readNbtList(original.toNbtList(lookup),lookup);
        assertFalse(image.matches(compacted,lookup)); assertTrue(image.matchesContents(compacted,lookup));
        assertEquals(6,compacted.getStack(0).getCount());
        image.restoreExact(compacted,lookup); assertTrue(image.matches(compacted,lookup));
        compacted.getStack(6).set(DataComponentTypes.CUSTOM_DATA,NbtComponent.of(new NbtCompound()));
        assertFalse(image.matchesContents(compacted,lookup)); // Same carrot count cannot prove component identity.
    }

    void truncatedTrailingOversizedAndDeepInputsAreRejectedBeforeTheyCanBeRestored() {
        var image = FoodInventoryImage.fromStacks(List.of(ItemStack.EMPTY),lookup); var bytes = image.bytes();
        assertThrows(IllegalArgumentException.class,() -> FoodInventoryImage.fromBytes(Arrays.copyOf(bytes,bytes.length-1)));
        assertThrows(IllegalArgumentException.class,() -> FoodInventoryImage.fromBytes(Arrays.copyOf(bytes,bytes.length+1)));
        assertThrows(IllegalArgumentException.class,() -> FoodInventoryImage.fromBytes(new byte[FoodInventoryImage.MAX_BYTES+1]));
        var oversized = marked(1,"x".repeat(FoodInventoryImage.MAX_BYTES));
        assertThrows(IllegalArgumentException.class,() -> FoodInventoryImage.fromStacks(List.of(oversized),lookup));
        var deep = new NbtCompound(); var cursor=deep;
        for(int i=0;i<65;i++){var next=new NbtCompound();cursor.put("next",next);cursor=next;}
        var nested=new ItemStack(Items.CARROT);nested.set(DataComponentTypes.CUSTOM_DATA,NbtComponent.of(deep));
        assertThrows(IllegalArgumentException.class,() -> FoodInventoryImage.fromStacks(List.of(nested),lookup));
    }

    void schemaSlotCountAndEmptyMarkersAreStrictAndImageContainsNoFoodClock() {
        var image=FoodInventoryImage.fromStacks(List.of(ItemStack.EMPTY),lookup);
        var root=FoodInventoryImage.readCanonical(image.bytes(),FoodInventoryImage.MAX_BYTES);
        assertEquals(Set.of("schema","size","slots"),root.getKeys());
        var wrongType=root.copy();wrongType.putLong("size",1);
        var wrongSize=root.copy();wrongSize.putInt("size",2);
        var falseEmpty=root.copy();falseEmpty.getList("slots",10).getCompound(0).putByte("empty",(byte)0);
        var future=root.copy();future.putInt("schema",2);
        for(var malformed:new NbtCompound[]{wrongType,wrongSize,falseEmpty,future})
            assertThrows(IllegalArgumentException.class,() -> FoodInventoryImage.fromBytes(
                    FoodInventoryImage.canonicalBytes(malformed,FoodInventoryImage.MAX_BYTES)));
    }
}
