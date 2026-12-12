package dev.zyzy.jev.city.economy;

import dev.zyzy.jev.village.VillageStoreState;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtString;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class EmeraldPrivateStoreMetadataTest {
    private void run(String name) throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldPrivateStoreMetadataChecks", name);
    }
    @Test void validLegacyStoreStillHasItsActualChiefAndBarrelOwner() throws Throwable { run("validLegacyStoreStillHasItsActualChiefAndBarrelOwner"); }
    @Test void badFieldTypesAreUnknownWithoutDiscardingValidLegacyEntries() throws Throwable { run("badFieldTypesAreUnknownWithoutDiscardingValidLegacyEntries"); }
    @Test void unknownFieldIsUnknownButLegacyChiefOwnershipStillRemains() throws Throwable { run("unknownFieldIsUnknownButLegacyChiefOwnershipStillRemains"); }
    @Test void repeatedChiefIsUnknownWhileLegacyLastPositionWins() throws Throwable { run("repeatedChiefIsUnknownWhileLegacyLastPositionWins"); }
    @Test void repeatedBarrelIsUnknownWhileBothLegacyChiefRecordsRemain() throws Throwable { run("repeatedBarrelIsUnknownWhileBothLegacyChiefRecordsRemain"); }
    @Test void unknownSchemaAndNumericSchemaTypeDoNotChangeLegacyInterpretation() throws Throwable { run("unknownSchemaAndNumericSchemaTypeDoNotChangeLegacyInterpretation"); }
    @Test void oversizedRegistryIsUnknownWhileLegacySixteenEntryLimitRemains() throws Throwable { run("oversizedRegistryIsUnknownWhileLegacySixteenEntryLimitRemains"); }
    @Test void legacyDirtySaveAndReloadCannotWashUnknownEconomicOwnership() throws Throwable { run("legacyDirtySaveAndReloadCannotWashUnknownEconomicOwnership"); }
    @Test void malformedPersistedTaintCannotBeClearedByLegacySave() throws Throwable { run("malformedPersistedTaintCannotBeClearedByLegacySave"); }
}

/** Real 1.21.1 NBT and the actual legacy parser, with no mock world or game operation. */
class EmeraldPrivateStoreMetadataChecks {
    private static final UUID CHIEF = new UUID(801, 802), OTHER = new UUID(803, 804);
    private static final BlockPos POS = new BlockPos(2, -60, 0), NEXT = new BlockPos(3, -60, 0);
    private static final String TAINT = "jev_emerald_ownership_taint_v1";
    static void initializeRegistries() { SharedConstants.createGameVersion(); Bootstrap.initialize(); }
    private NbtCompound entry(UUID chief, BlockPos pos) {
        var entry = new NbtCompound(); entry.putString("chief", chief.toString()); entry.putLong("pos", pos.asLong()); return entry;
    }
    private NbtCompound data(NbtCompound... entries) {
        var data = new NbtCompound(); data.putInt("schema", 1); var list = new NbtList();
        for (var entry : entries) list.add(entry); data.put("stores", list); return data;
    }
    private VillageStoreState read(NbtCompound raw) throws ReflectiveOperationException {
        var original = raw.copy();
        var method = VillageStoreState.class.getDeclaredMethod("fromNbt", NbtCompound.class, RegistryWrapper.WrapperLookup.class);
        method.setAccessible(true); var state = (VillageStoreState) method.invoke(null, raw, null);
        assertEquals(original, raw, "read-only economic diagnostics must not normalize original input");
        assertFalse(state.isDirty(), "strict metadata checks must not schedule a rewrite"); return state;
    }
    private NbtCompound saved(VillageStoreState state) { return state.writeNbt(new NbtCompound(), null); }
    /** Compare old C's schema/stores output separately from the new passive E0 diagnostic. */
    private NbtCompound legacySaved(VillageStoreState state) { var raw = saved(state); raw.remove(TAINT); return raw; }
    private void unknown(VillageStoreState state) {
        assertFalse(state.economicOwnershipKnown()); assertFalse(state.economicDiagnostic().isBlank());
    }
    void validLegacyStoreStillHasItsActualChiefAndBarrelOwner() throws ReflectiveOperationException {
        var raw = data(entry(CHIEF, POS), entry(OTHER, NEXT)); var state = read(raw);
        assertTrue(state.economicOwnershipKnown()); assertEquals("ok", state.economicDiagnostic());
        assertEquals(POS, state.forChief(CHIEF)); assertEquals(CHIEF, state.ownerOf(POS));
        assertEquals(NEXT, state.forChief(OTHER)); assertEquals(OTHER, state.ownerOf(NEXT)); assertEquals(raw, saved(state));
        var empty = read(data()); assertTrue(empty.economicOwnershipKnown()); assertNull(empty.ownerOf(POS));
    }
    void badFieldTypesAreUnknownWithoutDiscardingValidLegacyEntries() throws ReflectiveOperationException {
        var badPos = entry(OTHER, NEXT); badPos.putString("pos", "not-a-long");
        var badChief = entry(OTHER, NEXT); badChief.putLong("chief", 7);
        var missing = entry(OTHER, NEXT); missing.remove("pos");
        for (var bad : new NbtCompound[]{badPos, badChief, missing}) {
            var state = read(data(entry(CHIEF, POS), bad)); unknown(state);
            assertEquals(POS, state.forChief(CHIEF)); assertEquals(CHIEF, state.ownerOf(POS));
            assertNull(state.forChief(OTHER)); assertEquals(data(entry(CHIEF, POS)), legacySaved(state));
        }
        var wrongList = data(); wrongList.put("stores", NbtString.of("not-a-list"));
        var emptyLegacy = read(wrongList); unknown(emptyLegacy); assertEquals(data(), legacySaved(emptyLegacy));
    }
    void unknownFieldIsUnknownButLegacyChiefOwnershipStillRemains() throws ReflectiveOperationException {
        var extra = entry(CHIEF, POS); extra.putString("ownerAlias", OTHER.toString());
        var state = read(data(extra)); unknown(state); assertEquals(POS, state.forChief(CHIEF));
        assertEquals(CHIEF, state.ownerOf(POS)); assertEquals(data(entry(CHIEF, POS)), legacySaved(state));
        // E0's lock does not change old C's explicit registration or its results.
        assertTrue(state.register(OTHER, NEXT)); assertEquals(NEXT, state.forChief(OTHER)); unknown(state);
        assertTrue(state.unregister(OTHER)); assertEquals(data(entry(CHIEF, POS)), legacySaved(state)); unknown(state);
    }
    void repeatedChiefIsUnknownWhileLegacyLastPositionWins() throws ReflectiveOperationException {
        var state = read(data(entry(CHIEF, POS), entry(CHIEF, NEXT))); unknown(state);
        assertEquals(NEXT, state.forChief(CHIEF)); assertNull(state.ownerOf(POS)); assertEquals(CHIEF, state.ownerOf(NEXT));
        assertEquals(data(entry(CHIEF, NEXT)), legacySaved(state));
    }
    void repeatedBarrelIsUnknownWhileBothLegacyChiefRecordsRemain() throws ReflectiveOperationException {
        var raw = data(entry(CHIEF, POS), entry(OTHER, POS)); var state = read(raw); unknown(state);
        assertEquals(POS, state.forChief(CHIEF)); assertEquals(POS, state.forChief(OTHER));
        assertEquals(CHIEF, state.ownerOf(POS)); assertEquals(raw, legacySaved(state));
    }
    void unknownSchemaAndNumericSchemaTypeDoNotChangeLegacyInterpretation() throws ReflectiveOperationException {
        var unknownSchema = data(entry(CHIEF, POS)); unknownSchema.putInt("schema", 2);
        var state = read(unknownSchema); unknown(state); assertNull(state.forChief(CHIEF)); assertEquals(data(), legacySaved(state));
        // Old C's getInt accepts a numeric byte; E0 requires the exact schema field type.
        var numericByte = data(entry(CHIEF, POS)); numericByte.putByte("schema", (byte) 1);
        var permissiveLegacy = read(numericByte); unknown(permissiveLegacy);
        assertEquals(POS, permissiveLegacy.forChief(CHIEF)); assertEquals(data(entry(CHIEF, POS)), legacySaved(permissiveLegacy));
    }
    void oversizedRegistryIsUnknownWhileLegacySixteenEntryLimitRemains() throws ReflectiveOperationException {
        var raw = data(); var rows = raw.getList("stores", 10);
        for (int index = 0; index < 17; index++) rows.add(entry(new UUID(900, index), POS.add(index, 0, 0)));
        var state = read(raw); unknown(state); assertEquals(16, saved(state).getList("stores", 10).size());
        for (int index = 0; index < 16; index++) assertEquals(POS.add(index, 0, 0), state.forChief(new UUID(900, index)));
        assertNull(state.forChief(new UUID(900, 16)));
        assertFalse(state.register(new UUID(999, 1), NEXT.add(30, 0, 0)), "legacy capacity rejection remains in effect");
    }
    void legacyDirtySaveAndReloadCannotWashUnknownEconomicOwnership() throws ReflectiveOperationException {
        var schema = data(entry(CHIEF, POS)); schema.putInt("schema", 2);
        var badStores = data(); badStores.putString("stores", "malformed legacy store list");
        var duplicateChief = data(entry(CHIEF, POS), entry(CHIEF, NEXT));
        var duplicatePosition = data(entry(CHIEF, POS), entry(OTHER, POS));
        for (var raw : new NbtCompound[]{schema, badStores, duplicateChief, duplicatePosition}) {
            var state = read(raw); unknown(state);
            // The legacy authority remains usable, but it cannot erase E0's lack of trustworthy ownership.
            var extraChief = new UUID(910, 911); var extraPos = POS.add(20, 0, 0);
            assertTrue(state.register(extraChief, extraPos)); assertTrue(state.isDirty());
            var written = saved(state); assertTrue(written.contains(TAINT), "unknown ownership needs a persistent diagnostic");
            var original = written.copy(); var restored = read(written); unknown(restored);
            assertEquals(extraPos, restored.forChief(extraChief)); assertEquals(extraChief, restored.ownerOf(extraPos));
            assertEquals(legacySaved(state), legacySaved(restored), "legacy schema/stores and ownership remain unchanged");
            assertEquals(original, saved(restored), "read/rewrite cannot clear or normalize the original diagnostic");
            var repeated = read(saved(restored)); unknown(repeated); assertEquals(original, saved(repeated));
        }
    }
    void malformedPersistedTaintCannotBeClearedByLegacySave() throws ReflectiveOperationException {
        var badSchema = new NbtCompound(); badSchema.putInt("schema", 99); badSchema.putString("reason", "original-unknown-owner");
        for (var taint : new net.minecraft.nbt.NbtElement[]{NbtString.of("untrusted diagnostic type"), badSchema}) {
            var raw = data(entry(CHIEF, POS)); raw.put(TAINT, taint.copy()); var state = read(raw); unknown(state);
            assertEquals(POS, state.forChief(CHIEF)); assertEquals(CHIEF, state.ownerOf(POS));
            assertEquals(taint, saved(state).get(TAINT));
            assertTrue(state.register(OTHER, NEXT)); var written = saved(state);
            assertEquals(taint, written.get(TAINT)); var restored = read(written); unknown(restored);
            assertEquals(NEXT, restored.forChief(OTHER)); assertEquals(taint, saved(restored).get(TAINT));
        }
    }
}
