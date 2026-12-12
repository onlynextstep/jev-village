package dev.zyzy.jev.city.durability;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.util.List;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.loot.LootTable;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;
import net.minecraft.registry.BuiltinRegistries;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.text.Text;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FoodScatterNativeReadsTest {
    private void run(String method) throws Throwable { MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodScatterNativeReadsTestChecks", method); }
    @Test void persistedReadRetainsNativeNbtBeyondOrdinaryImageNodeBudget() throws Throwable { run("persistedReadRetainsNativeNbtBeyondOrdinaryImageNodeBudget"); }
    @Test void auditedLoadedLootCodecRejectsExtraPoolsCountsAndComponents() throws Throwable { run("auditedLoadedLootCodecRejectsExtraPoolsCountsAndComponents"); }
    @Test void actualLootMustPreserveSingleBarrelAndCopiedName() throws Throwable { run("actualLootMustPreserveSingleBarrelAndCopiedName"); }
}
class FoodScatterNativeReadsTestChecks {
    private static RegistryWrapper.WrapperLookup lookup;
    static void initializeRegistries() { SharedConstants.createGameVersion(); Bootstrap.initialize(); lookup = BuiltinRegistries.createWrapperLookup(); }
    void persistedReadRetainsNativeNbtBeyondOrdinaryImageNodeBudget() throws Exception {
        var nbt = new NbtCompound(); var list = new NbtList();
        for (int i = 0; i < 5000; i++) { var node = new NbtCompound(); node.putInt("value", i); list.add(node); }
        nbt.put("nativePayload", list);
        assertThrows(IllegalArgumentException.class, () -> FoodLegacyNativeReadAccess.encodePersisted(nbt));
        byte[] raw = FoodScatterNativeReads.encodePersisted(nbt);
        assertEquals(nbt, FoodSaveAdmissionBridge.decode(raw));
        assertArrayEquals(raw, FoodSaveAdmissionBridge.encode(FoodSaveAdmissionBridge.decode(raw)));
        assertEquals(0, FoodScatterNativeReads.encodePersisted(null).length);
        var tooLarge = new NbtCompound(); tooLarge.putByteArray("payload", new byte[FoodSaveAdmissionBridge.MAX_SNAPSHOT_BYTES + 1]);
        assertThrows(Exception.class, () -> FoodScatterNativeReads.encodePersisted(tooLarge));
    }
    void auditedLoadedLootCodecRejectsExtraPoolsCountsAndComponents() {
        var approved = FoodScatterLootPreflight.approvedTable(lookup);
        assertTrue(FoodScatterLootPreflight.auditTable(approved, lookup).matches("[0-9a-f]{64}"));
        var json = LootTable.CODEC.encodeStart(lookup.getOps(JsonOps.INSTANCE), approved).getOrThrow().getAsJsonObject();
        var pools = json.getAsJsonArray("pools"); pools.add(pools.get(0).deepCopy());
        var extra = LootTable.CODEC.parse(lookup.getOps(JsonOps.INSTANCE), json).getOrThrow();
        assertThrows(IllegalStateException.class, () -> FoodScatterLootPreflight.auditTable(extra, lookup));
        var quantity = LootTable.CODEC.encodeStart(lookup.getOps(JsonOps.INSTANCE), approved).getOrThrow().getAsJsonObject();
        quantity.getAsJsonArray("pools").get(0).getAsJsonObject().addProperty("rolls", 2.0);
        var doubleLoot = LootTable.CODEC.parse(lookup.getOps(JsonOps.INSTANCE), quantity).getOrThrow();
        assertThrows(IllegalStateException.class, () -> FoodScatterLootPreflight.auditTable(doubleLoot, lookup));
        var components = LootTable.CODEC.encodeStart(lookup.getOps(JsonOps.INSTANCE), approved).getOrThrow().getAsJsonObject();
        components.getAsJsonArray("pools").get(0).getAsJsonObject().getAsJsonArray("entries").get(0).getAsJsonObject()
                .getAsJsonArray("functions").get(0).getAsJsonObject().add("include", JsonParser.parseString("[\"minecraft:custom_name\",\"minecraft:container\"]"));
        var copiedInventory = LootTable.CODEC.parse(lookup.getOps(JsonOps.INSTANCE), components).getOrThrow();
        assertThrows(IllegalStateException.class, () -> FoodScatterLootPreflight.auditTable(copiedInventory, lookup));
        assertThrows(IllegalStateException.class, () -> FoodScatterLootPreflight.auditTable(LootTable.EMPTY, lookup));
    }
    void actualLootMustPreserveSingleBarrelAndCopiedName() {
        var named = new ItemStack(Items.BARREL); named.set(DataComponentTypes.CUSTOM_NAME, Text.literal("original-name"));
        var image = FoodInventoryImage.fromStacks(List.of(named), lookup);
        var audit = new FoodScatterLootPreflight.Audit(1, FoodScatterLootPreflight.auditTable(FoodScatterLootPreflight.approvedTable(lookup), lookup), image);
        audit.requireActual(FoodInventoryImage.fromStacks(List.of(named.copy()), lookup));
        assertThrows(IllegalStateException.class, () -> audit.requireActual(FoodInventoryImage.fromStacks(List.of(new ItemStack(Items.BARREL)), lookup)));
        assertThrows(IllegalStateException.class, () -> audit.requireActual(FoodInventoryImage.fromStacks(List.of(named.copyWithCount(2)), lookup)));
        assertThrows(IllegalStateException.class, () -> audit.requireActual(FoodInventoryImage.fromStacks(List.of(new ItemStack(Items.EMERALD)), lookup)));
    }
}
