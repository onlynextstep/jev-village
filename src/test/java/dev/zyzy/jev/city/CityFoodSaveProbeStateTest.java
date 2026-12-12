package dev.zyzy.jev.city;

import dev.zyzy.jev.city.durability.ProbeReceipt;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtString;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Diagnostic-tag tests only; no inventory transfer, save certificate or game acceptance. */
class CityFoodSaveProbeStateTest {
    private final UUID city = new UUID(1, 2), probe = new UUID(3, 4), endpoint = new UUID(5, 6);

    private CityFoodSaveProbeState.Metadata resident() {
        return new CityFoodSaveProbeState.Metadata("resident", city, "minecraft:overworld", endpoint, null, null, null);
    }

    private CityFoodSaveProbeState.Metadata barrel() {
        return new CityFoodSaveProbeState.Metadata("barrel", city, "minecraft:overworld", null, 1036, 181, 6);
    }

    private CityFoodSaveProbeState initialized(CityFoodSaveProbeState.Metadata metadata) {
        var state = new CityFoodSaveProbeState();
        state.apply(state.preview(probe, endpoint, metadata), metadata);
        return state;
    }

    @Test void absenceDoesNotCreateADefaultDiagnosticOrEconomicTag() {
        var state = CityFoodSaveProbeState.fromNbt(null);
        assertFalse(state.present());
        assertTrue(state.writable());
        assertNull(state.receipt());
        assertNull(state.metadata());
        assertEquals("absent", state.diagnostic());
        assertThrows(IllegalStateException.class, state::toNbt);
    }

    @Test void previewDoesNotApplyAReceiptAndRoundTripRetainsItsIdentityAndMetadata() {
        var state = new CityFoodSaveProbeState();
        var first = state.preview(probe, endpoint, resident());
        assertFalse(state.present());
        assertNull(state.receipt());
        state.apply(first, resident());
        var before = state.toNbt();
        var next = state.preview(probe, endpoint, resident());
        assertEquals(before, state.toNbt());
        assertTrue(next.covers(first));
        state.apply(next, resident());
        var restored = CityFoodSaveProbeState.fromNbt(state.toNbt());
        assertTrue(restored.writable());
        assertEquals(next, restored.receipt());
        assertEquals(resident(), restored.metadata());
        assertEquals(state.toNbt(), restored.toNbt());
    }

    @Test void unknownAndCorruptTagsRemainLockedAndPreserveTheirExactRawContents() {
        var unknown = (NbtCompound) initialized(resident()).toNbt();
        unknown.putInt("schema", 99);
        unknown.putString("future-data", "must survive");
        var missing = (NbtCompound) initialized(resident()).toNbt();
        missing.remove("metadata");
        var mismatch = (NbtCompound) initialized(resident()).toNbt();
        mismatch.getCompound("metadata").putString("resident", new UUID(7, 8).toString());
        for (NbtElement original : new NbtElement[]{unknown, missing, mismatch, NbtString.of("broken")}) {
            var state = CityFoodSaveProbeState.fromNbt(original);
            assertTrue(state.present());
            assertFalse(state.writable());
            assertEquals("probe-invalid-preserved", state.diagnostic());
            assertEquals(original, state.toNbt());
            assertThrows(IllegalStateException.class, () -> state.preview(probe, endpoint, resident()));
            assertThrows(IllegalStateException.class, () -> state.apply(
                    new ProbeReceipt(probe, endpoint, 1, UUID.randomUUID()), resident()));
            assertEquals(original, state.toNbt());
        }
    }

    @Test void rejectedRawDataCannotBeChangedThroughCallerOwnedNbtCopies() {
        var original = new NbtCompound();
        original.putInt("schema", 999);
        original.putString("opaque", "original");
        var state = CityFoodSaveProbeState.fromNbt(original);
        var captured = state.toNbt();
        original.putString("opaque", "caller changed");
        ((NbtCompound) state.toNbt()).putString("opaque", "returned copy changed");
        assertEquals(captured, state.toNbt());
    }

    @Test void existingResidentIdentityAndMetadataCannotChangeThroughPreview() {
        var state = initialized(resident());
        var before = state.toNbt();
        assertThrows(IllegalStateException.class, () -> state.preview(UUID.randomUUID(), endpoint, resident()));
        assertThrows(IllegalArgumentException.class, () -> state.preview(probe, UUID.randomUUID(), resident()));
        var otherCity = new CityFoodSaveProbeState.Metadata("resident", UUID.randomUUID(),
                "minecraft:overworld", endpoint, null, null, null);
        var otherDimension = new CityFoodSaveProbeState.Metadata("resident", city,
                "minecraft:the_nether", endpoint, null, null, null);
        assertThrows(IllegalStateException.class, () -> state.preview(probe, endpoint, otherCity));
        assertThrows(IllegalStateException.class, () -> state.preview(probe, endpoint, otherDimension));
        assertEquals(before, state.toNbt());
    }

    @Test void applyCannotBypassScopeChecksOrReplaceAnExistingReceiptWithAForkOrRegression() {
        var state = initialized(barrel());
        var first = state.receipt();
        var second = state.preview(probe, endpoint, barrel());
        state.apply(second, barrel());
        var before = state.toNbt();
        var moved = new CityFoodSaveProbeState.Metadata("barrel", city, "minecraft:overworld", null, 1037, 181, 6);
        assertThrows(IllegalStateException.class, () -> state.apply(second, moved));
        assertThrows(IllegalStateException.class, () -> state.apply(
                new ProbeReceipt(UUID.randomUUID(), endpoint, 1, UUID.randomUUID()), barrel()));
        assertThrows(IllegalStateException.class, () -> state.apply(
                new ProbeReceipt(probe, UUID.randomUUID(), 1, UUID.randomUUID()), barrel()));
        assertThrows(IllegalStateException.class, () -> state.apply(first, barrel()));
        assertThrows(IllegalStateException.class, () -> state.apply(first.append(UUID.randomUUID()), barrel()));
        assertEquals(before, state.toNbt());
    }

    @Test void fullDiagnosticChainRejectsAnotherPreviewWithoutResettingTheEndpoint() {
        var state = initialized(barrel());
        for (int i = 0; i < ProbeReceipt.MAX_ANCESTORS; i++)
            state.apply(state.preview(probe, endpoint, barrel()), barrel());
        var before = state.toNbt();
        assertThrows(IllegalArgumentException.class, () -> state.preview(probe, endpoint, barrel()));
        assertEquals(before, state.toNbt());
        assertEquals(probe, state.receipt().probeId());
        assertEquals(endpoint, state.receipt().endpointId());
        assertEquals(barrel(), state.metadata());
    }

    @Test void serializedDiagnosticIsSeparateFromFoodStateAndCarriesNoInventoryOrEconomicBalance() {
        var state = initialized(resident());
        var tag = (NbtCompound) state.toNbt();
        assertEquals("development-receipt-not-economic", state.diagnostic());
        assertNotEquals("jev_city_food_v1", ProbeReceipt.TAG);
        for (String key : new String[]{"Inventory", "Items", "meals", "pending", "carrots", "amount", "jev_city_food_v1"})
            assertFalse(tag.contains(key), key);
        var food = new ResidentFoodState();
        food.bind(city);
        food.advance();
        var foodBefore = food.toNbt();
        state.apply(state.preview(probe, endpoint, resident()), resident());
        assertEquals(foodBefore, food.toNbt());
    }
}
