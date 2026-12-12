package dev.zyzy.jev.city.durability;

import java.util.Arrays;
import java.util.Set;
import java.util.UUID;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.*;
import net.minecraft.registry.BuiltinRegistries;
import net.minecraft.registry.RegistryWrapper;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FoodResidentDeathCodecTest {
    private void run(String method) throws Throwable { MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodResidentDeathCodecTestChecks", method); }
    @Test void postMealCurrentImageAndCompleteFoodNbtRoundTripWithoutRefund() throws Throwable { run("postMealCurrentImageAndCompleteFoodNbtRoundTripWithoutRefund"); }
    @Test void planOwnsNativeBytesAndHasDeepValueEquality() throws Throwable { run("planOwnsNativeBytesAndHasDeepValueEquality"); }
    @Test void historicalRouteHeadMayRetainOlderReceiptThanCurrentFinance() throws Throwable { run("historicalRouteHeadMayRetainOlderReceiptThanCurrentFinance"); }
    @Test void legacyDeathPreservesOriginAndRejectsAnyBirthReplacement() throws Throwable { run("legacyDeathPreservesOriginAndRejectsAnyBirthReplacement"); }
    @Test void nativeIdentityRouteAndForbiddenTagsRejectWithoutMutation() throws Throwable { run("nativeIdentityRouteAndForbiddenTagsRejectWithoutMutation"); }
    @Test void healthMustBeExactFiniteFloatAtOrBelowZero() throws Throwable { run("healthMustBeExactFiniteFloatAtOrBelowZero"); }
    @Test void actualNativeInventoryMustMatchEverySlotAndComponentInMirror() throws Throwable { run("actualNativeInventoryMustMatchEverySlotAndComponentInMirror"); }
    @Test void destroyedReceiptMustBeExactDirectSuccessorWithCurrentImageAndOriginalTransaction() throws Throwable { run("destroyedReceiptMustBeExactDirectSuccessorWithCurrentImageAndOriginalTransaction"); }
    @Test void foreignJournalOrIncarnationAndInvalidRegistryItemCannotBeAccepted() throws Throwable { run("foreignJournalOrIncarnationAndInvalidRegistryItemCannotBeAccepted"); }
    @Test void strictPlanSchemaTypesKeysAndBoundedPayloadReject() throws Throwable { run("strictPlanSchemaTypesKeysAndBoundedPayloadReject"); }
    @Test void absenceManifestRoundTripsAndRejectsMalformedFields() throws Throwable { run("absenceManifestRoundTripsAndRejectsMalformedFields"); }
    @Test void sealRoundTripsIndependentSessionsButRejectsWrongRouteAndDigest() throws Throwable { run("sealRoundTripsIndependentSessionsButRejectsWrongRouteAndDigest"); }
    @Test void absenceAndSealRequireExactSchemaKeysTypesAndCanonicalBytes() throws Throwable { run("absenceAndSealRequireExactSchemaKeysTypesAndCanonicalBytes"); }
}

class FoodResidentDeathCodecTestChecks {
    private static RegistryWrapper.WrapperLookup lookup;
    static void initializeRegistries() { SharedConstants.createGameVersion(); Bootstrap.initialize(); lookup = BuiltinRegistries.createWrapperLookup(); }
    private final UUID journal = UUID.randomUUID(), transaction = UUID.randomUUID(), binding = UUID.randomUUID(), operation = UUID.randomUUID();
    private final FoodEndpointReceipt.Identity identity = new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.RESIDENT,
            UUID.randomUUID(), "minecraft:overworld", UUID.randomUUID(), UUID.randomUUID(), 0, -60, 1);
    private final FoodEndpointSaveWitness.Route route = new FoodEndpointSaveWitness.Route("minecraft:overworld", "entities", 0, 0);
    private final FoodEndpointBirth birth = FoodEndpointBirth.create(journal, identity, UUID.randomUUID(), 2);
    private FoodInventoryImage image(int count) {
        var inventory = new SimpleInventory(8); inventory.setStack(7, new ItemStack(Items.WHEAT_SEEDS, 4));
        if (count > 0) inventory.setStack(2, new ItemStack(Items.CARROT, count));
        return FoodInventoryImage.capture(inventory, lookup);
    }
    private FoodEndpointReceipt before() { return FoodEndpointReceipt.create(journal, identity, 1, UUID.randomUUID(), transaction,
            FoodEndpointReceipt.Phase.APPLIED, "a".repeat(64), image(2).digest(), 5); }
    private FoodEndpointRouteHead head(FoodEndpointReceipt before) { return new FoodEndpointRouteHead(birth, before, image(2),
            identity.endpointId(), route, 1, binding, 10); }
    private FoodEndpointReceipt destroyed(FoodEndpointReceipt before, FoodInventoryImage image, long sequence) {
        return FoodEndpointReceipt.create(journal, identity, before.revision() + 1, operation, before.transactionId(),
                FoodEndpointReceipt.Phase.DESTROYED, before.headHash(), image.digest(), sequence);
    }
    private NbtCompound resident(FoodEndpointReceipt before, FoodInventoryImage image, FoodEndpointBirth born) {
        var n = new NbtCompound(); n.putString("id", "minecraft:villager"); n.putUuid("UUID", identity.endpointId()); n.putFloat("Health", 0);
        var pos = new NbtList(); pos.add(NbtDouble.of(0.5)); pos.add(NbtDouble.of(-60)); pos.add(NbtDouble.of(1.5)); n.put("Pos", pos);
        n.put(FoodEndpointReceipt.TAG, before.toNbt()); if (born != null) n.put(FoodEndpointBirth.TAG, born.toNbt());
        n.putByteArray(FoodEndpointState.INVENTORY_TAG, image.bytes());
        var items = new NbtList(); for (var entry : FoodInventoryImage.readCanonical(image.bytes(), FoodInventoryImage.MAX_BYTES).getList("slots", 10)) {
            var slot = (NbtCompound) entry; if (slot.contains("stack")) items.add(slot.getCompound("stack").copy());
        } n.put("Inventory", items);
        var food = new NbtCompound(); food.putInt("schema", 1); food.putUuid("city", identity.cityId()); food.putLong("progress", 40);
        food.putLong("due", 2); food.putLong("meals", 1); food.putLong("missed", 0); food.putBoolean("pending", true);
        n.put("jev_city_food_v1", food); return n;
    }
    private byte[] raw(NbtCompound n) { return FoodInventoryImage.canonicalBytes(n, FoodResidentDeathPlan.MAX_BYTES); }
    private FoodResidentDeathPlan plan(FoodEndpointRouteHead head, FoodEndpointReceipt before, FoodInventoryImage image, NbtCompound resident, long sequence) {
        return new FoodResidentDeathPlan(head, before, destroyed(before, image, sequence), image, operation, 42, sequence, raw(resident));
    }
    private FoodResidentDeathPlan plan() { var before = before(); return plan(head(before), before, image(1), resident(before, image(1), birth), 11); }
    private FoodResidentMigrationSaved.AbsenceManifest manifest() {
        return new FoodResidentMigrationSaved.AbsenceManifest(route, 21, OrderedSaveAdmission.Kind.SNAPSHOT, 100,
                "b".repeat(64), "c".repeat(64), Set.of(identity.endpointId()));
    }
    private FoodResidentDeathAbsence absence() { return new FoodResidentDeathAbsence(plan().headHash(), operation, manifest(), "d".repeat(64), 12); }
    private FoodResidentDeathSeal seal() {
        var proof = new FoodResidentMigrationSaved.SaveProof(UUID.randomUUID(), UUID.randomUUID(), route, "c".repeat(64), "c".repeat(64), 1, 2);
        var fence = new FoodResidentMigrationSeal.FenceProof(UUID.randomUUID(), UUID.randomUUID(), route, 3, 21);
        return new FoodResidentDeathSeal("a".repeat(64), operation, "b".repeat(64), proof, fence, 13);
    }
    void postMealCurrentImageAndCompleteFoodNbtRoundTripWithoutRefund() {
        var plan = plan(); assertFalse(Arrays.equals(plan.routeHead().image().bytes(), plan.currentImage().bytes()));
        assertNotEquals(plan.before().imageHash(), plan.currentImage().digest()); assertEquals(plan.currentImage().digest(), plan.destroyed().imageHash());
        var decoded = FoodResidentDeathPlan.decode(plan.encode(), lookup); assertEquals(plan, decoded);
        var node = FoodInventoryImage.readCanonical(decoded.residentNbt(), FoodResidentDeathPlan.MAX_BYTES);
        assertEquals(1, node.getCompound("jev_city_food_v1").getLong("meals")); assertEquals(40, node.getCompound("jev_city_food_v1").getLong("progress"));
        assertEquals(plan.before().transactionId(), plan.destroyed().transactionId());
    }
    void planOwnsNativeBytesAndHasDeepValueEquality() {
        var before = before(); var n = resident(before, image(1), birth); var original = n.copy(); byte[] raw = raw(n);
        var plan = new FoodResidentDeathPlan(head(before), before, destroyed(before, image(1), 11), image(1), operation, 42, 11, raw);
        var copy = FoodResidentDeathPlan.decode(plan.encode(), lookup); Arrays.fill(raw, (byte)0); Arrays.fill(plan.residentNbt(), (byte)0);
        plan.toNbt().getByteArray("residentNbt")[0] = 0; byte[] encoded = plan.encode(); Arrays.fill(encoded, (byte)0);
        assertEquals(plan, copy); assertEquals(plan.hashCode(), copy.hashCode()); assertEquals(plan.headHash(), copy.headHash()); assertEquals(original, n);
    }
    void historicalRouteHeadMayRetainOlderReceiptThanCurrentFinance() {
        var old = before(); var head = head(old);
        var current = FoodEndpointReceipt.create(journal, identity, 3, UUID.randomUUID(), UUID.randomUUID(), FoodEndpointReceipt.Phase.APPLIED,
                "e".repeat(64), image(3).digest(), 27);
        var plan = plan(head, current, image(1), resident(current, image(1), birth), 28);
        var decoded = FoodResidentDeathPlan.decode(plan.encode(), lookup); assertEquals(old, decoded.routeHead().receipt()); assertEquals(current, decoded.before());
    }
    void legacyDeathPreservesOriginAndRejectsAnyBirthReplacement() {
        var before = before(); var origin = new FoodLegacyResidentRouteOrigin(before, route, image(2), 7, "a".repeat(64), "b".repeat(64),
                "c".repeat(64), 1, 1, UUID.randomUUID(), binding, 10);
        var head = new FoodEndpointRouteHead(null, before, image(2), identity.endpointId(), route, 1, binding, 10, origin);
        var node = resident(before, image(1), null); var plan = plan(head, before, image(1), node, 11);
        assertEquals(origin, FoodResidentDeathPlan.decode(plan.encode(), lookup).routeHead().legacyOrigin()); assertNull(plan.routeHead().birth());
        node.put(FoodEndpointBirth.TAG, birth.toNbt()); assertThrows(IllegalArgumentException.class, () -> plan(head, before, image(1), node, 11));
        node.putString(FoodEndpointBirth.TAG, "bad-born"); assertThrows(IllegalArgumentException.class, () -> plan(head, before, image(1), node, 11));
    }
    void nativeIdentityRouteAndForbiddenTagsRejectWithoutMutation() {
        var before = before(); var head = head(before);
        for (int mode = 0; mode < 8; mode++) {
            var node = resident(before, image(1), birth);
            switch (mode) {
                case 0 -> node.putUuid("UUID", UUID.randomUUID());
                case 1 -> node.putString("id", "minecraft:witch");
                case 2 -> node.put(FoodEndpointBirth.TAG, FoodEndpointBirth.create(journal, identity, UUID.randomUUID(), 3).toNbt());
                case 3 -> node.put("Passengers", new NbtList());
                case 4 -> node.putString(FoodResidentMigrationMarker.TAG, "pending-migration");
                case 5 -> node.putString(FoodBirthCancellation.TAG, "cancel");
                case 6 -> ((NbtList)node.get("Pos")).set(0, NbtDouble.of(16.5));
                case 7 -> node.put(FoodEndpointReceipt.TAG, before().toNbt());
            }
            var original = node.copy(); assertThrows(IllegalArgumentException.class, () -> plan(head, before, image(1), node, 11)); assertEquals(original, node);
        }
    }
    void healthMustBeExactFiniteFloatAtOrBelowZero() {
        var before = before(); var head = head(before);
        for (float value : new float[]{1, Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY}) {
            var node = resident(before, image(1), birth); node.putFloat("Health", value);
            assertThrows(IllegalArgumentException.class, () -> plan(head, before, image(1), node, 11));
        }
        var wrong = resident(before, image(1), birth); wrong.putDouble("Health", 0); assertThrows(IllegalArgumentException.class, () -> plan(head, before, image(1), wrong, 11));
        wrong.remove("Health"); assertThrows(IllegalArgumentException.class, () -> plan(head, before, image(1), wrong, 11));
        var valid = resident(before, image(1), birth); valid.putFloat("Health", -1); assertEquals(-1, FoodInventoryImage.readCanonical(plan(head, before, image(1), valid, 11).residentNbt(), FoodResidentDeathPlan.MAX_BYTES).getFloat("Health"));
    }
    void actualNativeInventoryMustMatchEverySlotAndComponentInMirror() {
        var before = before(); var head = head(before);
        for (int mode = 0; mode < 4; mode++) {
            var node = resident(before, image(1), birth);
            if (mode == 0) node.putByteArray(FoodEndpointState.INVENTORY_TAG, image(0).bytes());
            if (mode == 1) node.put("Inventory", new NbtList());
            if (mode == 2) node.getList("Inventory", 10).getCompound(1).putInt("count", 3);
            if (mode == 3) { var components = new NbtCompound(); components.putInt("minecraft:max_stack_size", 16); node.getList("Inventory", 10).getCompound(0).put("components", components); }
            assertThrows(IllegalArgumentException.class, () -> plan(head, before, image(1), node, 11));
        }
    }
    void destroyedReceiptMustBeExactDirectSuccessorWithCurrentImageAndOriginalTransaction() {
        var before = before(); var head = head(before); var image = image(1); var node = raw(resident(before, image, birth));
        for (int mode = 0; mode < 7; mode++) {
            var invalid = FoodEndpointReceipt.create(journal, identity, before.revision() + (mode == 0 ? 2 : 1), mode == 1 ? UUID.randomUUID() : operation,
                    mode == 2 ? UUID.randomUUID() : transaction, mode == 3 ? FoodEndpointReceipt.Phase.CANCELLED : FoodEndpointReceipt.Phase.DESTROYED,
                    mode == 4 ? "f".repeat(64) : before.headHash(), mode == 5 ? image(2).digest() : image.digest(), mode == 6 ? 5 : 11);
            assertThrows(IllegalArgumentException.class, () -> new FoodResidentDeathPlan(head, before, invalid, image, operation, 42, 11, node));
        }
        assertThrows(IllegalArgumentException.class, () -> new FoodResidentDeathPlan(head, before, destroyed(before, image, 10), image, operation, 42, 10, node));
        assertThrows(IllegalArgumentException.class, () -> new FoodResidentDeathPlan(head, before, destroyed(before, image, 11), image, operation, -1, 11, node));
    }
    void strictPlanSchemaTypesKeysAndBoundedPayloadReject() {
        var plan = plan(); for (String field : plan.toNbt().getKeys()) { var tag = plan.toNbt(); tag.remove(field); assertThrows(IllegalArgumentException.class, () -> FoodResidentDeathPlan.fromNbt(tag, lookup)); }
        for (String field : plan.toNbt().getKeys()) { var tag = plan.toNbt(); tag.putString(field, "wrong-type"); assertThrows(IllegalArgumentException.class, () -> FoodResidentDeathPlan.fromNbt(tag, lookup)); }
        var extra = plan.toNbt(); extra.putBoolean("forged", true); assertThrows(IllegalArgumentException.class, () -> FoodResidentDeathPlan.fromNbt(extra, lookup));
        var schema = plan.toNbt(); schema.putInt("schema", 2); assertThrows(IllegalArgumentException.class, () -> FoodResidentDeathPlan.fromNbt(schema, lookup));
        var n = FoodInventoryImage.readCanonical(plan.residentNbt(), FoodResidentDeathPlan.MAX_BYTES); n.putString("oversized", "x".repeat(FoodResidentDeathPlan.MAX_BYTES));
        assertThrows(IllegalArgumentException.class, () -> raw(n));
        byte[] trailing = Arrays.copyOf(plan.encode(), plan.encode().length + 1); assertThrows(IllegalArgumentException.class, () -> FoodResidentDeathPlan.decode(trailing, lookup));
    }
    void foreignJournalOrIncarnationAndInvalidRegistryItemCannotBeAccepted() {
        var before = before(); var head = head(before); var current = image(1); var nativeBytes = raw(resident(before, current, birth));
        var otherIdentity = new FoodEndpointReceipt.Identity(identity.kind(), identity.cityId(), identity.dimension(), identity.endpointId(), UUID.randomUUID(), 0, -60, 1);
        for (boolean foreignJournal : new boolean[]{true, false}) {
            var foreign = FoodEndpointReceipt.create(foreignJournal ? UUID.randomUUID() : journal, foreignJournal ? identity : otherIdentity,
                    before.revision() + 1, operation, transaction, FoodEndpointReceipt.Phase.DESTROYED, before.headHash(), current.digest(), 11);
            assertThrows(IllegalArgumentException.class, () -> new FoodResidentDeathPlan(head, before, foreign, current, operation, 42, 11, nativeBytes));
        }
        // Structural capture is registry-independent; decode must reject a mirrored
        // native item that cannot round-trip through the actual validated MC codec.
        var slots = FoodInventoryImage.readCanonical(current.bytes(), FoodInventoryImage.MAX_BYTES);
        slots.getList("slots", 10).getCompound(2).getCompound("stack").putString("id", "jev:missing_death_test_item");
        var invalidImage = FoodInventoryImage.fromBytes(FoodInventoryImage.canonicalBytes(slots, FoodInventoryImage.MAX_BYTES));
        var node = resident(before, invalidImage, birth); var captured = plan(head, before, invalidImage, node, 11);
        assertThrows(IllegalArgumentException.class, () -> FoodResidentDeathPlan.decode(captured.encode(), lookup));
    }
    void absenceManifestRoundTripsAndRejectsMalformedFields() {
        var absence = absence(); var copy = FoodResidentDeathAbsence.decode(absence.encode()); assertEquals(absence, copy); assertEquals(absence.headHash(), copy.headHash());
        var manifest = absence.toNbt().getCompound("manifest"); manifest.putInt("captureSequence", 21);
        var altered = absence.toNbt(); altered.put("manifest", manifest); assertThrows(IllegalArgumentException.class, () -> FoodResidentDeathAbsence.fromNbt(altered));
        assertThrows(IllegalArgumentException.class, () -> new FoodResidentDeathAbsence("bad", operation, manifest(), "d".repeat(64), 12));
        assertThrows(IllegalArgumentException.class, () -> new FoodResidentDeathAbsence(absence.planHash(), operation, manifest(), "bad", 12));
        assertThrows(IllegalArgumentException.class, () -> new FoodResidentDeathAbsence(absence.planHash(), operation, manifest(), "d".repeat(64), 0));
    }
    void sealRoundTripsIndependentSessionsButRejectsWrongRouteAndDigest() {
        var seal = seal(); assertNotEquals(seal.negative().ownerSession(), seal.fence().session()); assertEquals(seal, FoodResidentDeathSeal.decode(seal.encode()));
        assertEquals(seal.headHash(), FoodResidentDeathSeal.decode(seal.encode()).headHash());
        assertEquals(0, seal.gateCaptureCut());
        var actualCut = new FoodResidentDeathSeal(seal.planHash(), operation, seal.absenceHash(), seal.negative(), seal.fence(), 13, 25);
        assertEquals(25, FoodResidentDeathSeal.decode(actualCut.encode()).gateCaptureCut()); assertNotEquals(seal.headHash(), actualCut.headHash());
        assertThrows(IllegalArgumentException.class, () -> new FoodResidentDeathSeal(seal.planHash(), operation, seal.absenceHash(), seal.negative(), seal.fence(), 13, -1));
        var wrongRoute = new FoodEndpointSaveWitness.Route("minecraft:overworld", "entities", 1, 0);
        var wrongFence = new FoodResidentMigrationSeal.FenceProof(seal.fence().session(), UUID.randomUUID(), wrongRoute, 1, 21);
        assertThrows(IllegalArgumentException.class, () -> new FoodResidentDeathSeal(seal.planHash(), operation, seal.absenceHash(), seal.negative(), wrongFence, 13));
        var mismatch = seal.toNbt(); mismatch.getCompound("negative").putString("submittedDigest", "e".repeat(64));
        assertThrows(IllegalArgumentException.class, () -> FoodResidentDeathSeal.fromNbt(mismatch));
        assertThrows(IllegalArgumentException.class, () -> new FoodResidentDeathSeal(seal.planHash(), operation, "bad", seal.negative(), seal.fence(), 13));
    }
    void absenceAndSealRequireExactSchemaKeysTypesAndCanonicalBytes() {
        var absence = absence(); var seal = seal();
        for (boolean isSeal : new boolean[]{false, true}) {
            var original = isSeal ? seal.toNbt() : absence.toNbt();
            for (String field : original.getKeys()) {
                var missing = original.copy(); missing.remove(field); assertThrows(IllegalArgumentException.class, () -> { if (isSeal) FoodResidentDeathSeal.fromNbt(missing); else FoodResidentDeathAbsence.fromNbt(missing); });
                var wrong = original.copy(); wrong.putByte(field, (byte)1); assertThrows(IllegalArgumentException.class, () -> { if (isSeal) FoodResidentDeathSeal.fromNbt(wrong); else FoodResidentDeathAbsence.fromNbt(wrong); });
            }
            var extra = original.copy(); extra.putBoolean("extra", true); assertThrows(IllegalArgumentException.class, () -> { if (isSeal) FoodResidentDeathSeal.fromNbt(extra); else FoodResidentDeathAbsence.fromNbt(extra); });
            byte[] bytes = isSeal ? seal.encode() : absence.encode(); byte[] trailing = Arrays.copyOf(bytes, bytes.length + 1);
            assertThrows(IllegalArgumentException.class, () -> { if (isSeal) FoodResidentDeathSeal.decode(trailing); else FoodResidentDeathAbsence.decode(trailing); });
        }
    }
}
