package dev.zyzy.jev.city.durability;

import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtByteArray;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.BuiltinRegistries;
import net.minecraft.registry.RegistryWrapper;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class FoodEndpointInventoryMirrorTest {
    private void run(String method) throws Throwable {
        MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodEndpointInventoryMirrorTestChecks",method);
    }
    @Test void missingMirrorDoesNotBecomeInventoryOrDurabilityProof() throws Throwable {
        run("missingMirrorDoesNotBecomeInventoryOrDurabilityProof");
    }
    @Test void malformedMirrorPreservesDetachedOriginalBytesAndDeepRawNbt() throws Throwable {
        run("malformedMirrorPreservesDetachedOriginalBytesAndDeepRawNbt");
    }
    @Test void differentComponentsWithEqualCarrotTotalsRefuseRestoreAndPreserveOriginalMirror() throws Throwable {
        run("differentComponentsWithEqualCarrotTotalsRefuseRestoreAndPreserveOriginalMirror");
    }
    @Test void vanillaMergedContentsRestoreOriginalHolesAndSplitStacks() throws Throwable {
        run("vanillaMergedContentsRestoreOriginalHolesAndSplitStacks");
    }
}

class FoodEndpointInventoryMirrorTestChecks {
    private static RegistryWrapper.WrapperLookup lookup;
    static void initializeRegistries() {
        SharedConstants.createGameVersion(); Bootstrap.initialize(); lookup=BuiltinRegistries.createWrapperLookup();
    }
    private FoodEndpointState state() {
        var receipt=FoodEndpointReceipt.create(UUID.randomUUID(),
                new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.RESIDENT,UUID.randomUUID(),
                        "minecraft:overworld",UUID.randomUUID(),UUID.randomUUID(),5,181,3),
                0,UUID.randomUUID(),null,FoodEndpointReceipt.Phase.ANCHOR,
                FoodEndpointReceipt.ZERO_HASH,"a".repeat(64),1);
        return FoodEndpointState.fromNbt(receipt.toNbt());
    }
    private ItemStack marked(int count,String origin) {
        var stack=new ItemStack(Items.CARROT,count);var data=new NbtCompound();data.putString("origin",origin);
        stack.set(DataComponentTypes.CUSTOM_DATA,NbtComponent.of(data));return stack;
    }
    void missingMirrorDoesNotBecomeInventoryOrDurabilityProof() {
        var state=state();var inventory=new SimpleInventory(8);inventory.setStack(4,marked(2,"current"));
        var before=FoodInventoryImage.capture(inventory,lookup);
        state.readInventoryMirror(null);
        assertTrue(state.present());assertFalse(state.hasInventoryEvidence());
        assertEquals("receipt-only-wal-and-save-unverified",state.diagnostic());
        assertTrue(state.restoreLoadedInventory(inventory,lookup)); // No mirror means no slot reordering.
        assertFalse(state.hasInventoryEvidence());assertTrue(before.matches(inventory,lookup));
        assertEquals("receipt-only-wal-and-save-unverified",state.diagnostic());
    }
    void malformedMirrorPreservesDetachedOriginalBytesAndDeepRawNbt() {
        var bytesState=state();var raw=new NbtByteArray(new byte[]{10,0,0,99});
        byte[] original=raw.getByteArray().clone();bytesState.readInventoryMirror(raw);
        raw.getByteArray()[0]=0;
        assertFalse(bytesState.writable());assertTrue(bytesState.hasInventoryEvidence());
        assertArrayEquals(original,((NbtByteArray)bytesState.inventoryMirrorForSave(new SimpleInventory(8),lookup)).getByteArray());
        var saved=(NbtByteArray)bytesState.inventoryMirrorForSave(new SimpleInventory(8),lookup);
        saved.getByteArray()[1]=42;
        assertArrayEquals(original,((NbtByteArray)bytesState.inventoryMirrorForSave(new SimpleInventory(8),lookup)).getByteArray());
        var rawState=state();var malformed=new NbtCompound();var child=new NbtCompound();child.putString("evidence","original");
        malformed.put("nested",child);var expected=malformed.copy();rawState.readInventoryMirror(malformed);
        child.putString("evidence","changed");
        assertFalse(rawState.writable());assertEquals(expected,rawState.inventoryMirrorForSave(new SimpleInventory(8),lookup));
        var returned=(NbtCompound)rawState.inventoryMirrorForSave(new SimpleInventory(8),lookup);
        returned.getCompound("nested").putString("evidence","changed-again");
        assertEquals(expected,rawState.inventoryMirrorForSave(new SimpleInventory(8),lookup));
    }
    void differentComponentsWithEqualCarrotTotalsRefuseRestoreAndPreserveOriginalMirror() {
        var original=new SimpleInventory(8);original.setStack(6,marked(4,"receipt-origin"));
        var mirror=FoodInventoryImage.capture(original,lookup);var state=state();state.readInventoryMirror(new NbtByteArray(mirror.bytes()));
        var current=new SimpleInventory(8);current.setStack(0,marked(4,"other-origin"));
        var before=FoodInventoryImage.capture(current,lookup);
        assertFalse(state.restoreLoadedInventory(current,lookup));assertFalse(state.writable());
        assertEquals("food-endpoint-inventory-contents-conflict",state.diagnostic());
        assertTrue(before.matches(current,lookup));
        assertArrayEquals(mirror.bytes(),((NbtByteArray)state.inventoryMirrorForSave(current,lookup)).getByteArray());
    }
    void vanillaMergedContentsRestoreOriginalHolesAndSplitStacks() {
        var original=new SimpleInventory(8);original.setStack(3,marked(2,"same"));original.setStack(6,marked(4,"same"));
        var mirror=FoodInventoryImage.capture(original,lookup);var state=state();state.readInventoryMirror(new NbtByteArray(mirror.bytes()));
        var loaded=new SimpleInventory(8);loaded.readNbtList(original.toNbtList(lookup),lookup);
        assertEquals(6,loaded.getStack(0).getCount());assertFalse(mirror.matches(loaded,lookup));
        assertTrue(state.restoreLoadedInventory(loaded,lookup));assertTrue(state.writable());
        assertTrue(mirror.matches(loaded,lookup));assertTrue(loaded.getStack(0).isEmpty());
        assertEquals(2,loaded.getStack(3).getCount());assertEquals(4,loaded.getStack(6).getCount());
        assertFalse(state.hasInventoryEvidence()); // Restoration retires the loaded ordering evidence only.
        assertEquals("receipt-only-wal-and-save-unverified",state.diagnostic());
        assertArrayEquals(mirror.bytes(),((NbtByteArray)state.inventoryMirrorForSave(loaded,lookup)).getByteArray());
    }
}
