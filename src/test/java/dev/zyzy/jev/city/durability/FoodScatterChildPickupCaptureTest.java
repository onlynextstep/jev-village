package dev.zyzy.jev.city.durability;

import java.io.IOException;
import java.security.MessageDigest;
import java.util.*;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.*;
import net.minecraft.registry.BuiltinRegistries;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.text.Text;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FoodScatterChildPickupCaptureTest {
    private void run(String method) throws Throwable {
        MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodScatterChildPickupCaptureChecks", method);
    }
    @Test void beforeChecksActualRootsAndFullImages() throws Throwable { run("beforeChecksActualRootsAndFullImages"); }
    @Test void sameRouteTargetFirstKeepsSourceAndLaterAbsenceKeepsTarget() throws Throwable { run("sameRouteTargetFirstKeepsSourceAndLaterAbsenceKeepsTarget"); }
    @Test void targetFirstCannotBorrowMissingReducedOrDifferentSource() throws Throwable { run("targetFirstCannotBorrowMissingReducedOrDifferentSource"); }
    @Test void targetAfterRequiresExactComponentsBirthAndEightSlotMirror() throws Throwable { run("targetAfterRequiresExactComponentsBirthAndEightSlotMirror"); }
    @Test void originalRawAndBothCaptureDigestsAreRequired() throws Throwable { run("originalRawAndBothCaptureDigestsAreRequired"); }
    @Test void committedWatermarkAndPinnedRouteAreRequired() throws Throwable { run("committedWatermarkAndPinnedRouteAreRequired"); }
    @Test void deadMalformedOrNonfiniteTargetsCannotReceive() throws Throwable { run("deadMalformedOrNonfiniteTargetsCannotReceive"); }
    @Test void sourceHealthAndPickupDelayRemainActualEligibilityChecks() throws Throwable { run("sourceHealthAndPickupDelayRemainActualEligibilityChecks"); }
    @Test void targetPassengerAndRootWithPassengersCannotReceive() throws Throwable { run("targetPassengerAndRootWithPassengersCannotReceive"); }
    @Test void sourceAbsenceScansWholeTreeAndRejectsOldUuidRevival() throws Throwable { run("sourceAbsenceScansWholeTreeAndRejectsOldUuidRevival"); }
    @Test void sameRouteDeletionOrTargetBeforeCannotStandForSettledAbsence() throws Throwable { run("sameRouteDeletionOrTargetBeforeCannotStandForSettledAbsence"); }
    @Test void differentRouteAbsenceAllowsActualEmptyDeletionAndOrdinaryEntities() throws Throwable { run("differentRouteAbsenceAllowsActualEmptyDeletionAndOrdinaryEntities"); }
    @Test void forgedEmptyKindCannotHideActualNonemptyEntityTree() throws Throwable { run("forgedEmptyKindCannotHideActualNonemptyEntityTree"); }
    @Test void afterRemovalRecoveryAllowsSourceGoneWithFreshBootKey() throws Throwable { run("afterRemovalRecoveryAllowsSourceGoneWithFreshBootKey"); }
    @Test void recoveryRequiresFixedIntentAndItsOriginalTargetSave() throws Throwable { run("recoveryRequiresFixedIntentAndItsOriginalTargetSave"); }
    @Test void recoveryRejectsStaleWatermarkWrongTargetAndPartialSource() throws Throwable { run("recoveryRejectsStaleWatermarkWrongTargetAndPartialSource"); }
    @Test void sealedAuthorityCannotBeUsedAsActiveRecoveryMutation() throws Throwable { run("sealedAuthorityCannotBeUsedAsActiveRecoveryMutation"); }
}

/** Actual MC codecs and typed NBT only. These fixtures do not establish native
 * writes, force, sync, permits, runtime pickup or economic authorization. */
class FoodScatterChildPickupCaptureChecks {
    private static RegistryWrapper.WrapperLookup lookup;
    private static final long COMMIT = 22;
    static void initializeRegistries() {
        SharedConstants.createGameVersion(); Bootstrap.initialize(); lookup = BuiltinRegistries.createWrapperLookup();
    }
    private static FoodInventoryImage image(ItemStack... stacks) {
        return FoodInventoryImage.fromStacks(Arrays.asList(stacks), lookup);
    }
    private static byte[] bytes(NbtCompound n) {
        try { return FoodSaveAdmissionBridge.encodeNative(n); }
        catch (IOException bad) { throw new IllegalArgumentException(bad); }
    }
    private static String admissionDigest(OrderedSaveAdmission.Kind kind, byte[] raw) {
        try {
            var sha = MessageDigest.getInstance("SHA-256"); sha.update((byte) kind.ordinal());
            return HexFormat.of().formatHex(sha.digest(raw));
        } catch (java.security.NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
    }
    private static NbtList pos(double x, double y, double z) {
        var list = new NbtList(); list.add(NbtDouble.of(x)); list.add(NbtDouble.of(y)); list.add(NbtDouble.of(z)); return list;
    }
    private static NbtCompound root(NbtCompound... entities) {
        var n = new NbtCompound(); var list = new NbtList();
        for (var entity : entities) list.add(entity.copy());
        int x = 0, z = 0;
        if (entities.length > 0) {
            var position = entities[0].getList("Pos", 6);
            x = (int) Math.floor(position.getDouble(0)) >> 4;
            z = (int) Math.floor(position.getDouble(2)) >> 4;
        }
        n.putIntArray("Position", new int[]{x, z});
        n.put("Entities", list); return n;
    }
    private static NbtCompound ordinary(UUID uuid, double x) {
        var n = new NbtCompound(); n.putString("id", "minecraft:boat"); n.putUuid("UUID", uuid); n.put("Pos", pos(x, 64, 1.5)); return n;
    }
    private static NbtCompound nativeStack(FoodInventoryImage image, int slot) {
        return FoodInventoryImage.readCanonical(image.bytes(), FoodInventoryImage.MAX_BYTES).getList("slots", 10).getCompound(slot).getCompound("stack").copy();
    }
    private static final class Fixture {
        final UUID journal = UUID.randomUUID(), city = UUID.randomUUID(), scatter = UUID.randomUUID();
        final UUID admission = UUID.randomUUID(), worker = UUID.randomUUID(), witness = UUID.randomUUID();
        final FoodEndpointSaveWitness.Route sourceRoute = new FoodEndpointSaveWitness.Route("minecraft:overworld", "entities", 0, 0), targetRoute;
        final double targetX;
        final FoodInventoryImage sourceImage, targetBeforeImage, targetAfterImage;
        final FoodScatterItemOrigin origin;
        final FoodEndpointReceipt sourceReceipt, targetReceipt;
        final FoodEndpointBirth birth;
        final FoodScatterChildPickupPlan plan;
        final byte[] sourceBeforeRaw, targetBeforeRaw;
        Fixture(boolean sameRoute) {
            targetRoute = sameRoute ? sourceRoute : new FoodEndpointSaveWitness.Route(sourceRoute.dimension(), "entities", 1, 0);
            targetX = sameRoute ? 2.5 : 17.5;
            var cargo = new ItemStack(Items.CARROT, 5); cargo.set(DataComponentTypes.CUSTOM_NAME, Text.literal("original food"));
            sourceImage = image(cargo);
            var slots = new ArrayList<ItemStack>(Collections.nCopies(8, ItemStack.EMPTY));
            slots.set(6, cargo.copyWithCount(60)); slots.set(5, new ItemStack(Items.WHEAT_SEEDS, 3));
            targetBeforeImage = FoodInventoryImage.fromStacks(slots, lookup);
            targetAfterImage = FoodScatterWholePickup.targetAfter(sourceImage, targetBeforeImage, lookup).orElseThrow();
            var barrel = new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.BARREL, city, sourceRoute.dimension(), UUID.randomUUID(), UUID.randomUUID(), 1, 64, 1);
            origin = FoodScatterItemOrigin.provisional(journal, scatter, barrel, "a".repeat(64), FoodScatterItemOrigin.Role.INVENTORY_SPLIT, 1, UUID.randomUUID(), UUID.randomUUID(), sourceRoute, sourceImage.digest()).finalized("b".repeat(64), 10);
            sourceReceipt = FoodEndpointReceipt.create(journal, origin.itemIdentity(1, 64, 1), 0, scatter, null, FoodEndpointReceipt.Phase.ANCHOR, FoodEndpointReceipt.ZERO_HASH, sourceImage.digest(), 10);
            var targetId = new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.RESIDENT, city, sourceRoute.dimension(), UUID.randomUUID(), UUID.randomUUID(), (int) targetX, 64, 1);
            birth = FoodEndpointBirth.create(journal, targetId, UUID.randomUUID(), 2);
            targetReceipt = FoodEndpointReceipt.create(journal, targetId, 1, UUID.randomUUID(), UUID.randomUUID(), FoodEndpointReceipt.Phase.BASELINE, "c".repeat(64), targetBeforeImage.digest(), 12);
            var item = source(); var target = target(targetReceipt, targetBeforeImage);
            sourceBeforeRaw = bytes(sameRoute ? root(item, target) : root(item));
            targetBeforeRaw = sameRoute ? sourceBeforeRaw.clone() : bytes(root(target));
            plan = new FoodScatterChildPickupPlan(UUID.randomUUID(), UUID.randomUUID(), origin, sourceReceipt, sourceImage, image(ItemStack.EMPTY), sourceRoute, 1.5, 64, 1.5, birth, targetReceipt, targetBeforeImage, targetAfterImage, targetRoute, targetX, 64, 1.5, before(key(sourceRoute, sourceBeforeRaw, OrderedSaveAdmission.Kind.SNAPSHOT, 20, 1)), before(key(targetRoute, targetBeforeRaw, OrderedSaveAdmission.Kind.SNAPSHOT, 20, 1)), "jev-test", 1, 21);
            plan.requireNativeLayout(lookup);
        }
        FoodScatterGroupProjection.Scope scope() { return plan.sourceScope(); }
        FoodScatterSaveEvidence.CaptureKey key(FoodEndpointSaveWitness.Route route, byte[] raw, OrderedSaveAdmission.Kind kind, long force, long seq) {
            return new FoodScatterSaveEvidence.CaptureKey(admission, worker, route, seq, kind, raw.length, admissionDigest(kind, raw), FoodEndpointSaveWitness.snapshotDigest(raw), force);
        }
        FoodScatterChildPickupPlan.BeforeCapture before(FoodScatterSaveEvidence.CaptureKey key) {
            return new FoodScatterChildPickupPlan.BeforeCapture(new FoodScatterSaveEvidence.PositiveCapture(witness, UUID.randomUUID(), key, 1, 1), new FoodScatterSaveEvidence.FenceCut(admission, worker, key.route(), 1, 1, key.captureSequence()));
        }
        NbtCompound source() {
            var n = new NbtCompound(); n.putString("id", "minecraft:item"); n.putUuid("UUID", origin.childUuid()); n.put("Pos", pos(1.5, 64, 1.5));
            n.putShort("Health", (short) 5); n.putShort("PickupDelay", (short) 0); n.putShort("Age", (short) 100);
            n.put("Item", nativeStack(sourceImage, 0)); n.put(FoodScatterItemOrigin.TAG, origin.toNbt());
            n.put(FoodEndpointReceipt.TAG, sourceReceipt.toNbt()); n.putByteArray(FoodEndpointState.INVENTORY_TAG, sourceImage.bytes()); return n;
        }
        NbtCompound target(FoodEndpointReceipt receipt, FoodInventoryImage contents) {
            var n = new NbtCompound(); n.putString("id", "minecraft:villager"); n.putUuid("UUID", birth.identity().endpointId()); n.put("Pos", pos(targetX, 64, 1.5));
            n.putFloat("Health", 20); n.putShort("DeathTime", (short) 0); n.put(FoodEndpointReceipt.TAG, receipt.toNbt()); n.put(FoodEndpointBirth.TAG, birth.toNbt()); n.putByteArray(FoodEndpointState.INVENTORY_TAG, contents.bytes());
            var inventory = new NbtList(); var slots = FoodInventoryImage.readCanonical(contents.bytes(), FoodInventoryImage.MAX_BYTES).getList("slots", 10);
            for (var slot : slots) if (((NbtCompound) slot).contains("stack")) inventory.add(((NbtCompound) slot).getCompound("stack").copy());
            n.put("Inventory", inventory); return n;
        }
        NbtCompound afterTarget() { return target(plan.targetAfter(COMMIT), targetAfterImage); }
        FoodEndpointSnapshot.Projection checkTarget(NbtCompound raw) {
            var encoded = bytes(raw); return FoodScatterChildPickupCapture.targetAfter(plan, COMMIT, key(targetRoute, encoded, OrderedSaveAdmission.Kind.SNAPSHOT, COMMIT, 2), encoded, scope());
        }
        FoodEndpointSnapshot.Projection checkAbsent(NbtCompound raw) {
            var encoded = bytes(raw); var kind = raw.getList("Entities", 10).isEmpty() ? OrderedSaveAdmission.Kind.EMPTY_ENTITY_CHUNK : OrderedSaveAdmission.Kind.SNAPSHOT;
            return FoodScatterChildPickupCapture.sourceAbsent(plan, COMMIT, key(sourceRoute, encoded, kind, COMMIT, 3), encoded, scope());
        }
        FoodTransactionJournalIndex.ChildPickup removalAuthority() {
            var committed = FoodScatterChildPickupRecords.Committed.create(plan, COMMIT);
            byte[] mid = bytes(sourceRoute.equals(targetRoute) ? root(source(), afterTarget()) : root(afterTarget()));
            var originalKey = key(targetRoute, mid, OrderedSaveAdmission.Kind.SNAPSHOT, COMMIT, 2);
            var capture = FoodScatterChildPickupRecords.Capture.target(plan, committed, originalKey, committed.headHash(), 23);
            var proof = new FoodScatterSaveEvidence.PositiveCapture(witness, UUID.randomUUID(), originalKey, 2, 2);
            var fence = new FoodScatterSaveEvidence.FenceCut(admission, worker, targetRoute, 2, 2, 2);
            var saved = FoodScatterChildPickupRecords.TargetSaved.create(plan, committed, proof, fence, capture.headHash(), 24);
            var intent = FoodScatterChildPickupRecords.SourceIntent.create(plan, committed, saved, saved.headHash(), 25);
            return new FoodTransactionJournalIndex.ChildPickup(plan, committed, List.of(saved), intent, List.of(), List.of(capture), null, intent.headHash());
        }
        FoodEndpointSnapshot.Projection recover(FoodTransactionJournalIndex.ChildPickup authority, NbtCompound raw, long force) {
            byte[] encoded = bytes(raw);
            // Fresh boot namespaces differ from the immutable original plan's
            // saved proof. The real owner still verifies its current OPEN/cuts.
            var key = new FoodScatterSaveEvidence.CaptureKey(UUID.randomUUID(), UUID.randomUUID(), targetRoute, 1, OrderedSaveAdmission.Kind.SNAPSHOT, encoded.length, admissionDigest(OrderedSaveAdmission.Kind.SNAPSHOT, encoded), FoodEndpointSaveWitness.snapshotDigest(encoded), force);
            return FoodScatterChildPickupCapture.targetAfterRemovalIntent(authority, key, encoded, scope());
        }
    }

    void beforeChecksActualRootsAndFullImages() {
        for (boolean same : new boolean[]{true, false}) {
            var f = new Fixture(same); FoodScatterChildPickupCapture.before(f.plan, f.sourceBeforeRaw, f.targetBeforeRaw, f.scope());
            assertArrayEquals(f.sourceImage.bytes(), f.plan.sourceBeforeImage().bytes());
            assertArrayEquals(f.targetBeforeImage.bytes(), f.plan.targetBeforeImage().bytes());
        }
    }
    void sameRouteTargetFirstKeepsSourceAndLaterAbsenceKeepsTarget() {
        var f = new Fixture(true); var mid = f.checkTarget(root(f.source(), f.afterTarget()));
        assertTrue(mid.entities().contains(f.plan.sourceUuid())); assertTrue(mid.entities().contains(f.plan.targetUuid()));
        assertArrayEquals(f.sourceImage.bytes(), mid.scatterItems().items().get(f.plan.sourceUuid()).image().bytes());
        var settled = f.checkAbsent(root(f.afterTarget()));
        assertFalse(settled.entities().contains(f.plan.sourceUuid()));
        assertArrayEquals(f.targetAfterImage.bytes(), settled.endpoints().getFirst().image().bytes());
    }
    void targetFirstCannotBorrowMissingReducedOrDifferentSource() {
        var f = new Fixture(true); assertThrows(IllegalArgumentException.class, () -> f.checkTarget(root(f.afterTarget())));
        var reduced = f.source(); reduced.getCompound("Item").putInt("count", 4);
        assertThrows(IllegalArgumentException.class, () -> f.checkTarget(root(reduced, f.afterTarget())));
        var wrong = f.source(); wrong.putUuid("UUID", UUID.randomUUID());
        assertThrows(IllegalArgumentException.class, () -> f.checkTarget(root(wrong, f.afterTarget())));
    }
    void targetAfterRequiresExactComponentsBirthAndEightSlotMirror() {
        var f = new Fixture(true); var components = f.afterTarget();
        components.getList("Inventory", 10).getCompound(0).getCompound("components").putString("minecraft:custom_name", "\"forged food\"");
        assertThrows(IllegalArgumentException.class, () -> f.checkTarget(root(f.source(), components)));
        var wrongBirth = f.afterTarget(); wrongBirth.put(FoodEndpointBirth.TAG, FoodEndpointBirth.create(f.journal, f.birth.identity(), UUID.randomUUID(), 2).toNbt());
        assertThrows(IllegalArgumentException.class, () -> f.checkTarget(root(f.source(), wrongBirth)));
        var wrongSlots = f.afterTarget(); wrongSlots.putByteArray(FoodEndpointState.INVENTORY_TAG, FoodInventoryImage.fromStacks(Collections.nCopies(7, ItemStack.EMPTY), lookup).bytes());
        assertThrows(IllegalArgumentException.class, () -> f.checkTarget(root(f.source(), wrongSlots)));
        var missing = f.afterTarget(); missing.remove(FoodEndpointBirth.TAG);
        assertThrows(IllegalArgumentException.class, () -> f.checkTarget(root(f.source(), missing)));
    }
    void originalRawAndBothCaptureDigestsAreRequired() {
        var f = new Fixture(true); byte[] raw = bytes(root(f.source(), f.afterTarget()));
        var key = f.key(f.targetRoute, raw, OrderedSaveAdmission.Kind.SNAPSHOT, COMMIT, 2);
        var badAdmission = new FoodScatterSaveEvidence.CaptureKey(key.admissionSession(), key.workerGeneration(), key.route(), key.captureSequence(), key.kind(), key.byteLength(), "d".repeat(64), key.snapshotDigest(), key.forcedJournalSequence());
        assertThrows(IllegalArgumentException.class, () -> FoodScatterChildPickupCapture.targetAfter(f.plan, COMMIT, badAdmission, raw, f.scope()));
        var badSnapshot = new FoodScatterSaveEvidence.CaptureKey(key.admissionSession(), key.workerGeneration(), key.route(), key.captureSequence(), key.kind(), key.byteLength(), key.admissionDigest(), "e".repeat(64), key.forcedJournalSequence());
        assertThrows(IllegalArgumentException.class, () -> FoodScatterChildPickupCapture.targetAfter(f.plan, COMMIT, badSnapshot, raw, f.scope()));
        var changed = raw.clone(); changed[changed.length - 1] ^= 1;
        assertThrows(IllegalArgumentException.class, () -> FoodScatterChildPickupCapture.targetAfter(f.plan, COMMIT, key, changed, f.scope()));
        assertThrows(IllegalArgumentException.class, () -> FoodScatterChildPickupCapture.targetAfter(f.plan, COMMIT, key, Arrays.copyOf(raw, raw.length - 1), f.scope()));
    }
    void committedWatermarkAndPinnedRouteAreRequired() {
        var f = new Fixture(true); byte[] raw = bytes(root(f.source(), f.afterTarget()));
        assertThrows(IllegalArgumentException.class, () -> FoodScatterChildPickupCapture.targetAfter(f.plan, COMMIT, f.key(f.targetRoute, raw, OrderedSaveAdmission.Kind.SNAPSHOT, COMMIT - 1, 2), raw, f.scope()));
        var wrongRoute = new FoodEndpointSaveWitness.Route(f.sourceRoute.dimension(), "entities", 1, 0);
        assertThrows(IllegalArgumentException.class, () -> FoodScatterChildPickupCapture.targetAfter(f.plan, COMMIT, f.key(wrongRoute, raw, OrderedSaveAdmission.Kind.SNAPSHOT, COMMIT, 2), raw, f.scope()));
        assertThrows(IllegalArgumentException.class, () -> FoodScatterChildPickupCapture.targetAfter(f.plan, f.plan.requiredWalSequence(), f.key(f.targetRoute, raw, OrderedSaveAdmission.Kind.SNAPSHOT, COMMIT, 2), raw, f.scope()));
    }
    void deadMalformedOrNonfiniteTargetsCannotReceive() {
        var f = new Fixture(true);
        for (float health : new float[]{0, -1, Float.NaN, Float.POSITIVE_INFINITY}) {
            var target = f.afterTarget(); target.putFloat("Health", health);
            assertThrows(IllegalArgumentException.class, () -> f.checkTarget(root(f.source(), target)));
        }
        var dying = f.afterTarget(); dying.putShort("DeathTime", (short) 1);
        assertThrows(IllegalArgumentException.class, () -> f.checkTarget(root(f.source(), dying)));
        var malformed = f.afterTarget(); malformed.putInt("Health", 20);
        assertThrows(IllegalArgumentException.class, () -> f.checkTarget(root(f.source(), malformed)));
        var missing = f.afterTarget(); missing.remove("DeathTime");
        assertThrows(IllegalArgumentException.class, () -> f.checkTarget(root(f.source(), missing)));
    }
    void sourceHealthAndPickupDelayRemainActualEligibilityChecks() {
        var f = new Fixture(true);
        for (short health : new short[]{0, -1}) {
            var source = f.source(); source.putShort("Health", health);
            assertThrows(IllegalArgumentException.class, () -> f.checkTarget(root(source, f.afterTarget())));
        }
        for (short delay : new short[]{1, -1, Short.MAX_VALUE}) {
            var source = f.source(); source.putShort("PickupDelay", delay);
            assertThrows(IllegalArgumentException.class, () -> f.checkTarget(root(source, f.afterTarget())));
        }
        var missing = f.source(); missing.remove("PickupDelay");
        assertThrows(IllegalArgumentException.class, () -> f.checkTarget(root(missing, f.afterTarget())));
    }
    void targetPassengerAndRootWithPassengersCannotReceive() {
        var f = new Fixture(true); var vehicle = ordinary(UUID.randomUUID(), 2.5); var passengers = new NbtList(); passengers.add(f.afterTarget()); vehicle.put("Passengers", passengers);
        assertThrows(IllegalArgumentException.class, () -> f.checkTarget(root(f.source(), vehicle)));
        var target = f.afterTarget(); var carried = new NbtList(); carried.add(ordinary(UUID.randomUUID(), 2.5)); target.put("Passengers", carried);
        assertThrows(IllegalArgumentException.class, () -> f.checkTarget(root(f.source(), target)));
    }
    void sourceAbsenceScansWholeTreeAndRejectsOldUuidRevival() {
        for (boolean same : new boolean[]{true, false}) {
            var f = new Fixture(same); var vehicle = ordinary(UUID.randomUUID(), 1.5); var passengers = new NbtList(); passengers.add(f.source()); vehicle.put("Passengers", passengers);
            assertThrows(IllegalArgumentException.class, () -> f.checkAbsent(same ? root(vehicle, f.afterTarget()) : root(vehicle)));
            assertThrows(IllegalArgumentException.class, () -> f.checkAbsent(same ? root(f.source(), f.afterTarget()) : root(f.source())));
            var stripped = f.source(); stripped.remove(FoodScatterItemOrigin.TAG); stripped.remove(FoodEndpointReceipt.TAG); stripped.remove(FoodEndpointState.INVENTORY_TAG);
            assertThrows(IllegalArgumentException.class, () -> f.checkAbsent(same ? root(stripped, f.afterTarget()) : root(stripped)));
        }
    }
    void sameRouteDeletionOrTargetBeforeCannotStandForSettledAbsence() {
        var f = new Fixture(true); byte[] empty = new byte[0];
        assertThrows(IllegalArgumentException.class, () -> FoodScatterChildPickupCapture.sourceAbsent(f.plan, COMMIT, f.key(f.sourceRoute, empty, OrderedSaveAdmission.Kind.DELETION, COMMIT, 3), empty, f.scope()));
        assertThrows(IllegalArgumentException.class, () -> f.checkAbsent(root()));
        assertThrows(IllegalArgumentException.class, () -> f.checkAbsent(root(f.target(f.targetReceipt, f.targetBeforeImage))));
    }
    void differentRouteAbsenceAllowsActualEmptyDeletionAndOrdinaryEntities() {
        var f = new Fixture(false); assertTrue(f.checkAbsent(root()).entities().isEmpty());
        byte[] empty = new byte[0];
        assertTrue(FoodScatterChildPickupCapture.sourceAbsent(f.plan, COMMIT, f.key(f.sourceRoute, empty, OrderedSaveAdmission.Kind.DELETION, COMMIT, 3), empty, f.scope()).entities().isEmpty());
        var ordinary = f.checkAbsent(root(ordinary(UUID.randomUUID(), 1.5))); assertEquals(1, ordinary.entities().size());
        // The target is proved on its own route; absence on a different route
        // must not manufacture or require a second target entity here.
        assertFalse(ordinary.entities().contains(f.plan.targetUuid()));
        assertDoesNotThrow(() -> f.checkTarget(root(f.afterTarget())));
    }
    void forgedEmptyKindCannotHideActualNonemptyEntityTree() {
        var f = new Fixture(false);
        byte[] raw = bytes(root(ordinary(UUID.randomUUID(), 1.5)));
        // Both digests deliberately match these bytes. The rejection must come
        // from native kind/tree semantics, not merely a checksum mismatch.
        var forged = f.key(f.sourceRoute, raw, OrderedSaveAdmission.Kind.EMPTY_ENTITY_CHUNK, COMMIT, 3);
        assertThrows(IllegalArgumentException.class, () -> FoodScatterChildPickupCapture.sourceAbsent(f.plan, COMMIT, forged, raw, f.scope()));
    }
    void afterRemovalRecoveryAllowsSourceGoneWithFreshBootKey() {
        var f = new Fixture(true); var authority = f.removalAuthority();
        var recovered = f.recover(authority, root(f.afterTarget()), 30);
        assertFalse(recovered.entities().contains(f.plan.sourceUuid()));
        assertArrayEquals(f.targetAfterImage.bytes(), recovered.endpoints().getFirst().image().bytes());
        // Source removal is legal only in this explicit fixed-intent branch.
        assertThrows(IllegalArgumentException.class, () -> f.checkTarget(root(f.afterTarget())));
        assertDoesNotThrow(() -> f.recover(authority, root(f.source(), f.afterTarget()), 30));
        var otherRoute = new Fixture(false);
        assertDoesNotThrow(() -> otherRoute.recover(otherRoute.removalAuthority(), root(otherRoute.afterTarget()), 30));
    }
    void recoveryRequiresFixedIntentAndItsOriginalTargetSave() {
        var f = new Fixture(true); var a = f.removalAuthority(); var i = a.sourceIntent();
        var noIntent = new FoodTransactionJournalIndex.ChildPickup(f.plan, a.committed(), a.targetSaves(), null, List.of(), a.captures(), null, a.latestHash());
        assertThrows(IllegalArgumentException.class, () -> f.recover(noIntent, root(f.afterTarget()), 30));
        var noSaved = new FoodTransactionJournalIndex.ChildPickup(f.plan, a.committed(), List.of(), i, List.of(), a.captures(), null, a.latestHash());
        assertThrows(IllegalArgumentException.class, () -> f.recover(noSaved, root(f.afterTarget()), 30));
        var forgedIntents = List.of(
                new FoodScatterChildPickupRecords.SourceIntent(i.transactionId(), i.operationId(), i.planHash(), "f".repeat(64), i.sourceAfter(), i.parentHash(), i.requiredWalSequence()),
                new FoodScatterChildPickupRecords.SourceIntent(i.transactionId(), UUID.randomUUID(), i.planHash(), i.targetSavedHash(), i.sourceAfter(), i.parentHash(), i.requiredWalSequence()),
                new FoodScatterChildPickupRecords.SourceIntent(i.transactionId(), i.operationId(), i.planHash(), i.targetSavedHash(), a.committed().targetAfter(), i.parentHash(), i.requiredWalSequence()));
        for (var forged : forgedIntents) {
            var wrong = new FoodTransactionJournalIndex.ChildPickup(f.plan, a.committed(), a.targetSaves(), forged, List.of(), a.captures(), null, forged.headHash());
            assertThrows(IllegalArgumentException.class, () -> f.recover(wrong, root(f.afterTarget()), 30));
        }
        var forgedCommit = new FoodScatterChildPickupRecords.Committed(f.plan.transactionId(), f.plan.operationId(), f.plan.headHash(), a.committed().sourceAfter(), f.targetReceipt, f.plan.headHash(), COMMIT);
        var bad = new FoodTransactionJournalIndex.ChildPickup(f.plan, forgedCommit, a.targetSaves(), i, List.of(), a.captures(), null, a.latestHash());
        assertThrows(IllegalArgumentException.class, () -> f.recover(bad, root(f.afterTarget()), 30));
    }
    void recoveryRejectsStaleWatermarkWrongTargetAndPartialSource() {
        var f = new Fixture(true); var a = f.removalAuthority();
        assertThrows(IllegalArgumentException.class, () -> f.recover(a, root(f.afterTarget()), a.sourceIntent().requiredWalSequence() - 1));
        assertThrows(IllegalArgumentException.class, () -> f.recover(a, root(f.target(f.targetReceipt, f.targetBeforeImage)), 30));
        var partial = f.source(); partial.getCompound("Item").putInt("count", 4);
        assertThrows(IllegalArgumentException.class, () -> f.recover(a, root(partial, f.afterTarget()), 30));
        var dead = f.afterTarget(); dead.putFloat("Health", 0);
        assertThrows(IllegalArgumentException.class, () -> f.recover(a, root(dead), 30));
    }
    void sealedAuthorityCannotBeUsedAsActiveRecoveryMutation() {
        var f = new Fixture(true); var a = f.removalAuthority(); byte[] raw = bytes(root(f.afterTarget()));
        var key = f.key(f.sourceRoute, raw, OrderedSaveAdmission.Kind.SNAPSHOT, 25, 3);
        var proof = new FoodScatterSaveEvidence.PositiveCapture(f.witness, UUID.randomUUID(), key, 3, 3);
        var fence = new FoodScatterSaveEvidence.FenceCut(f.admission, f.worker, f.sourceRoute, 3, 3, 3);
        var absence = FoodScatterChildPickupRecords.SourceAbsence.create(f.plan, a.sourceIntent(), proof, fence, a.latestHash(), 27);
        var sealed = FoodScatterChildPickupRecords.Sealed.create(f.plan, a.committed(), a.latestTargetSaved(), a.sourceIntent(), absence, absence.headHash(), 28);
        var terminal = new FoodTransactionJournalIndex.ChildPickup(f.plan, a.committed(), a.targetSaves(), a.sourceIntent(), List.of(absence), a.captures(), sealed, sealed.headHash());
        assertThrows(IllegalArgumentException.class, () -> f.recover(terminal, root(f.afterTarget()), 30));
    }
}
