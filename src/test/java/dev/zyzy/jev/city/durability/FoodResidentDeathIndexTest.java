package dev.zyzy.jev.city.durability;

import java.nio.charset.StandardCharsets;
import java.util.*;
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

class FoodResidentDeathIndexTest {
    private void run(String method) throws Throwable { MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodResidentDeathIndexTestChecks", method); }
    @Test void deathPreservesOriginalFinanceAndCurrentConsumedLossOnReplay() throws Throwable { run("deathPreservesOriginalFinanceAndCurrentConsumedLossOnReplay"); }
    @Test void deathIntentRequiresSealedCurrentEndpointAndExactBoundRoute() throws Throwable { run("deathIntentRequiresSealedCurrentEndpointAndExactBoundRoute"); }
    @Test void deathEnvelopeRejectsWrongParentOperationAndWatermark() throws Throwable { run("deathEnvelopeRejectsWrongParentOperationAndWatermark"); }
    @Test void deathCannotReuseGlobalOperationOrAppendDuplicateIntent() throws Throwable { run("deathCannotReuseGlobalOperationOrAppendDuplicateIntent"); }
    @Test void absenceRequiresExactPlanParentRouteUuidAndMonotonicCapture() throws Throwable { run("absenceRequiresExactPlanParentRouteUuidAndMonotonicCapture"); }
    @Test void sealRequiresLatestExactAbsenceAndGateCutCoveringCapture() throws Throwable { run("sealRequiresLatestExactAbsenceAndGateCutCoveringCapture"); }
    @Test void newOwnerMayProveNewAbsenceWithoutRepeatingPersistentSeal() throws Throwable { run("newOwnerMayProveNewAbsenceWithoutRepeatingPersistentSeal"); }
    @Test void deadUuidCannotReceiveBirthBaselineOrPrepare() throws Throwable { run("deadUuidCannotReceiveBirthBaselineOrPrepare"); }
    @Test void loaderDoesNotSuppressWithoutForcedDeathButSuppressesOriginalKnownCopyAfterIntent() throws Throwable { run("loaderDoesNotSuppressWithoutForcedDeathButSuppressesOriginalKnownCopyAfterIntent"); }
    @Test void loaderRejectsForeignIdentityUnknownHeadAndForgedUuidWithoutMutation() throws Throwable { run("loaderRejectsForeignIdentityUnknownHeadAndForgedUuidWithoutMutation"); }
    @Test void loaderRejectsManagedPassengerAndLeavesUnrelatedPassengerTreeUnchanged() throws Throwable { run("loaderRejectsManagedPassengerAndLeavesUnrelatedPassengerTreeUnchanged"); }
    @Test void loaderAcceptsOnlyKnownDirectFinancialAncestorsAndKeepsTerminalHeadOutOfNativeNbt() throws Throwable { run("loaderAcceptsOnlyKnownDirectFinancialAncestorsAndKeepsTerminalHeadOutOfNativeNbt"); }
}

class FoodResidentDeathIndexTestChecks {
    private static RegistryWrapper.WrapperLookup lookup;
    static void initializeRegistries() { SharedConstants.createGameVersion(); Bootstrap.initialize(); lookup = BuiltinRegistries.createWrapperLookup(); }
    private final UUID journal = UUID.randomUUID(), city = UUID.randomUUID();
    private final FoodEndpointReceipt.Identity sourceId = new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.BARREL, city, "minecraft:overworld", UUID.randomUUID(), UUID.randomUUID(), 2, -60, 0);
    private final FoodEndpointReceipt.Identity targetId = new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.RESIDENT, city, "minecraft:overworld", UUID.randomUUID(), UUID.randomUUID(), 0, -60, 1);
    private final FoodEndpointSaveWitness.Route route = new FoodEndpointSaveWitness.Route("minecraft:overworld", "entities", 0, 0);
    private FoodTransactionJournalIndex index = FoodTransactionJournalIndex.replay(new FoodTransactionWal.Loaded(journal, List.of()), lookup);
    private final List<FoodTransactionWal.Frame> frames = new ArrayList<>();
    private FoodEndpointBirth sourceBirth, targetBirth;
    private FoodPickupRecord pickup;
    private FoodTransactionJournalIndex.Transition transition;
    private FoodEndpointRouteHead bound;
    private FoodResidentDeathPlan death;

    private FoodTransactionWal.Frame frame(FoodTransactionWal.Kind kind, UUID operation, UUID parent, byte[] payload) {
        var event = FoodTransactionWal.Event.capture(kind, operation, parent, payload); long sequence = index.sequence() + 1;
        String body = sequence + "|" + kind + "|" + operation + "|" + (parent == null ? "none" : parent) + "|" + event.payload() + "|" + index.headHash();
        String hash = FoodResidentMigrationPlan.digest(body.getBytes(StandardCharsets.US_ASCII));
        return new FoodTransactionWal.Frame(sequence, index.headHash(), hash, event);
    }
    private void append(FoodTransactionWal.Kind kind, UUID operation, UUID parent, byte[] payload) {
        var f = frame(kind, operation, parent, payload); index = index.acceptForced(f, lookup); frames.add(f);
    }
    private void reject(FoodTransactionWal.Kind kind, UUID operation, UUID parent, byte[] payload) {
        var before = index; var f = frame(kind, operation, parent, payload);
        assertThrows(IllegalArgumentException.class, () -> index.acceptForced(f, lookup));
        assertSame(before, index); assertEquals(frames.size(), index.sequence());
    }
    private FoodEndpointReceipt anchor(FoodEndpointReceipt.Identity identity, FoodInventoryImage image) {
        return FoodEndpointReceipt.create(journal, identity, 0, UUID.randomUUID(), null, FoodEndpointReceipt.Phase.ANCHOR,
                FoodEndpointReceipt.ZERO_HASH, image.digest(), index.sequence() + 1);
    }
    private void setup(boolean seal, boolean bind) {
        append(FoodTransactionWal.Kind.OWNER_OPEN, UUID.randomUUID(), null, FoodTransactionJournalIndex.birthOwnerPayload());
        var source = new SimpleInventory(27); source.setStack(3, new ItemStack(Items.CARROT, 7));
        var target = new SimpleInventory(8); target.setStack(7, new ItemStack(Items.WHEAT_SEEDS, 4));
        var sourceImage = FoodInventoryImage.capture(source, lookup); var targetImage = FoodInventoryImage.capture(target, lookup);
        sourceBirth = FoodEndpointBirth.create(journal, sourceId, UUID.randomUUID(), index.sequence() + 1);
        append(FoodTransactionWal.Kind.BIRTH, sourceBirth.operationId(), null, new FoodEndpointBirthRecord(sourceBirth, sourceImage).encode());
        var src = anchor(sourceId, sourceImage); append(FoodTransactionWal.Kind.ANCHOR, src.operationId(), null, new FoodEndpointAnchorRecord(src, sourceImage, sourceBirth).encode());
        targetBirth = FoodEndpointBirth.create(journal, targetId, UUID.randomUUID(), index.sequence() + 1);
        append(FoodTransactionWal.Kind.BIRTH, targetBirth.operationId(), null, new FoodEndpointBirthRecord(targetBirth, targetImage).encode());
        var dst = anchor(targetId, targetImage); append(FoodTransactionWal.Kind.ANCHOR, dst.operationId(), null, new FoodEndpointAnchorRecord(dst, targetImage, targetBirth).encode());
        pickup = FoodPickupRecord.plan(journal, UUID.randomUUID(), UUID.randomUUID(), src, dst, source, target, 2, "jev-test", 31, lookup).orElseThrow();
        append(FoodTransactionWal.Kind.PREPARE, pickup.transactionId(), null, pickup.encode());
        transition = FoodTransactionJournalIndex.Transition.applied(pickup, index.sequence() + 1);
        append(FoodTransactionWal.Kind.COMMIT, pickup.transactionId(), null, transition.encode());
        if (seal) { append(FoodTransactionWal.Kind.APPLIED, pickup.transactionId(), null, transition.encode()); append(FoodTransactionWal.Kind.SEALED, pickup.transactionId(), null, transition.encode()); }
        bound = new FoodEndpointRouteHead(targetBirth, transition.target(), consumed(), targetId.endpointId(), route, 1, UUID.randomUUID(), index.sequence() + 1);
        if (bind) append(FoodTransactionWal.Kind.ROUTE_BOUND, bound.operationId(), null, bound.encode());
    }
    private FoodInventoryImage consumed() {
        var stacks = pickup.targetAfterImage().decodeStacks(lookup); var cargo = stacks.get(pickup.targetSlot());
        stacks.set(pickup.targetSlot(), cargo.copyWithCount(cargo.getCount() - 1)); return FoodInventoryImage.fromStacks(stacks, lookup);
    }
    private NbtCompound node(FoodEndpointReceipt receipt, FoodInventoryImage image, FoodEndpointBirth born, float health) {
        var n = new NbtCompound(); n.putString("id", "minecraft:villager"); n.putUuid("UUID", targetId.endpointId()); n.putFloat("Health", health);
        var pos = new NbtList(); pos.add(NbtDouble.of(0.5)); pos.add(NbtDouble.of(-60)); pos.add(NbtDouble.of(1.5)); n.put("Pos", pos);
        n.put(FoodEndpointReceipt.TAG, receipt.toNbt()); if (born != null) n.put(FoodEndpointBirth.TAG, born.toNbt()); n.putByteArray(FoodEndpointState.INVENTORY_TAG, image.bytes());
        var items = new NbtList(); for (var entry : FoodInventoryImage.readCanonical(image.bytes(), FoodInventoryImage.MAX_BYTES).getList("slots", 10)) {
            var slot = (NbtCompound)entry; if (slot.contains("stack")) items.add(slot.getCompound("stack").copy());
        } n.put("Inventory", items);
        var food = new NbtCompound(); food.putInt("schema", 1); food.putString("city", city.toString()); food.putInt("progress", 40);
        food.putLong("due", 1); food.putLong("meals", 1); food.putLong("missed", 0); food.putBoolean("pending", false); n.put("jev_city_food_v1", food); return n;
    }
    private FoodResidentDeathPlan plan(FoodEndpointRouteHead head, FoodEndpointReceipt before, UUID operation, long sequence) {
        var current = consumed(); var destroyed = FoodEndpointReceipt.create(journal, targetId, before.revision() + 1, operation, before.transactionId(),
                FoodEndpointReceipt.Phase.DESTROYED, before.headHash(), current.digest(), sequence);
        return new FoodResidentDeathPlan(head, before, destroyed, current, operation, 80, sequence,
                FoodResidentMigrationPlan.canonicalResidentNbt(node(before, current, targetBirth, 0)));
    }
    private void prepare() { death = plan(bound, transition.target(), UUID.randomUUID(), index.sequence() + 1);
        append(FoodTransactionWal.Kind.RESIDENT_DEATH_PREPARED, death.operationId(), pickup.transactionId(), death.encode()); }
    private FoodResidentDeathAbsence absence(long capture, String parent) {
        var manifest = new FoodResidentMigrationSaved.AbsenceManifest(route, capture, OrderedSaveAdmission.Kind.SNAPSHOT, 100,
                "b".repeat(64), "c".repeat(64), Set.of(targetId.endpointId()));
        return new FoodResidentDeathAbsence(death.headHash(), death.operationId(), manifest, parent, index.sequence() + 1);
    }
    private FoodResidentDeathAbsence recordAbsence(long capture) { var previous = index.death(targetId.endpointId()).latestAbsence();
        var a = absence(capture, previous == null ? death.headHash() : previous.headHash());
        append(FoodTransactionWal.Kind.RESIDENT_DEATH_ABSENCE, death.operationId(), pickup.transactionId(), a.encode()); return a; }
    private FoodResidentDeathSeal seal(FoodResidentDeathAbsence absence, long cut) {
        var negative = new FoodResidentMigrationSaved.SaveProof(UUID.randomUUID(), UUID.randomUUID(), route,
                absence.manifest().snapshotDigest(), absence.manifest().snapshotDigest(), 1, 2);
        var fence = new FoodResidentMigrationSeal.FenceProof(UUID.randomUUID(), UUID.randomUUID(), route, 3, 2);
        return new FoodResidentDeathSeal(death.headHash(), death.operationId(), absence.headHash(), negative, fence, index.sequence() + 1, cut);
    }
    private void recordSeal(FoodResidentDeathAbsence absence) { var seal = seal(absence, absence.manifest().captureSequence());
        append(FoodTransactionWal.Kind.RESIDENT_DEATH_SEALED, death.operationId(), pickup.transactionId(), seal.encode()); }
    private NbtCompound chunk(NbtCompound target, NbtCompound... others) {
        var n = new NbtCompound(); n.putIntArray("Position", new int[]{0, 0}); var entities = new NbtList(); if (target != null) entities.add(target);
        for (var other : others) entities.add(other); n.put("Entities", entities); return n;
    }
    private NbtCompound other(UUID uuid) { var n = new NbtCompound(); n.putString("id", "minecraft:cow"); n.putUuid("UUID", uuid); return n; }
    private NbtCompound select(NbtCompound chunk) { return FoodResidentRouteLoadSelection.select(route, Optional.of(chunk), Map.of(), index).orElseThrow(); }
    private void rejectLoad(NbtCompound raw) { var original = raw.copy(); byte[] bytes = FoodResidentMigrationPlan.canonicalResidentNbt(raw);
        assertThrows(IllegalArgumentException.class, () -> select(raw)); assertEquals(original, raw); assertArrayEquals(bytes, FoodResidentMigrationPlan.canonicalResidentNbt(raw)); }

    void deathPreservesOriginalFinanceAndCurrentConsumedLossOnReplay() {
        setup(true, true); var sourceBefore = index.endpoint(sourceId.endpointId()); var transaction = index.transaction(pickup.transactionId());
        var prior = index; prepare(); assertNull(prior.death(targetId.endpointId())); var a = recordAbsence(21); recordSeal(a);
        assertEquals(13, index.sequence()); assertEquals(sourceBefore, index.endpoint(sourceId.endpointId())); assertEquals(transaction, index.transaction(pickup.transactionId()));
        assertArrayEquals(bound.encode(), index.routeHead(targetId.endpointId()).encode()); assertEquals(1, index.transactions().size()); assertEquals(0, index.activeCount());
        assertEquals(transition.target(), index.knownHeads().get(transition.target().headHash()).receipt());
        assertEquals(death.destroyed(), index.endpoint(targetId.endpointId()).receipt()); assertArrayEquals(consumed().bytes(), index.endpoint(targetId.endpointId()).image().bytes());
        assertFalse(Arrays.equals(pickup.targetAfterImage().bytes(), death.currentImage().bytes()));
        var replay = FoodTransactionJournalIndex.replay(new FoodTransactionWal.Loaded(journal, frames), lookup);
        assertEquals(index.headHash(), replay.headHash()); assertEquals(index.death(targetId.endpointId()), replay.death(targetId.endpointId()));
        assertEquals(1, FoodInventoryImage.readCanonical(replay.death(targetId.endpointId()).plan().residentNbt(), FoodResidentDeathPlan.MAX_BYTES).getCompound("jev_city_food_v1").getLong("meals"));
    }
    void deathIntentRequiresSealedCurrentEndpointAndExactBoundRoute() {
        setup(true, true); var wrongRoute = new FoodEndpointSaveWitness.Route(route.dimension(), "entities", 1, 0);
        var forged = new FoodEndpointRouteHead(targetBirth, transition.target(), consumed(), targetId.endpointId(), wrongRoute, 1, bound.operationId(), bound.requiredWalSequence());
        var node = node(transition.target(), consumed(), targetBirth, 0); ((NbtList)node.get("Pos")).set(0, NbtDouble.of(16.5)); var op = UUID.randomUUID();
        var bad = new FoodResidentDeathPlan(forged, transition.target(), FoodEndpointReceipt.create(journal, targetId, 2, op, pickup.transactionId(), FoodEndpointReceipt.Phase.DESTROYED,
                transition.target().headHash(), consumed().digest(), 11), consumed(), op, 80, 11, FoodResidentMigrationPlan.canonicalResidentNbt(node));
        reject(FoodTransactionWal.Kind.RESIDENT_DEATH_PREPARED, op, pickup.transactionId(), bad.encode());
        var unknown = FoodEndpointReceipt.create(journal, targetId, 1, UUID.randomUUID(), pickup.transactionId(), FoodEndpointReceipt.Phase.APPLIED,
                transition.target().parentHash(), transition.target().imageHash(), transition.target().requiredWalSequence());
        var unknownPlan = plan(bound, unknown, UUID.randomUUID(), 11); reject(FoodTransactionWal.Kind.RESIDENT_DEATH_PREPARED, unknownPlan.operationId(), pickup.transactionId(), unknownPlan.encode());
        var unsealed = new FoodResidentDeathIndexTestChecks(); unsealed.setup(false, false);
        unsealed.append(FoodTransactionWal.Kind.OWNER_OPEN, UUID.randomUUID(), null, FoodTransactionJournalIndex.birthOwnerPayload());
        var noSeal = unsealed.plan(unsealed.bound, unsealed.transition.target(), UUID.randomUUID(), unsealed.index.sequence() + 1);
        unsealed.reject(FoodTransactionWal.Kind.RESIDENT_DEATH_PREPARED, noSeal.operationId(), unsealed.pickup.transactionId(), noSeal.encode());
        var unbound = new FoodResidentDeathIndexTestChecks(); unbound.setup(true, false);
        unbound.append(FoodTransactionWal.Kind.OWNER_OPEN, UUID.randomUUID(), null, FoodTransactionJournalIndex.birthOwnerPayload());
        var noRoute = unbound.plan(unbound.bound, unbound.transition.target(), UUID.randomUUID(), unbound.index.sequence() + 1);
        unbound.reject(FoodTransactionWal.Kind.RESIDENT_DEATH_PREPARED, noRoute.operationId(), unbound.pickup.transactionId(), noRoute.encode());
    }
    void deathEnvelopeRejectsWrongParentOperationAndWatermark() {
        setup(true, true); var plan = plan(bound, transition.target(), UUID.randomUUID(), 11);
        reject(FoodTransactionWal.Kind.RESIDENT_DEATH_PREPARED, plan.operationId(), null, plan.encode());
        reject(FoodTransactionWal.Kind.RESIDENT_DEATH_PREPARED, plan.operationId(), UUID.randomUUID(), plan.encode());
        reject(FoodTransactionWal.Kind.RESIDENT_DEATH_PREPARED, UUID.randomUUID(), pickup.transactionId(), plan.encode());
        var future = plan(bound, transition.target(), UUID.randomUUID(), 12); reject(FoodTransactionWal.Kind.RESIDENT_DEATH_PREPARED, future.operationId(), pickup.transactionId(), future.encode());
    }
    void deathCannotReuseGlobalOperationOrAppendDuplicateIntent() {
        setup(true, true); var reused = plan(bound, transition.target(), frames.getFirst().event().transactionId(), 11);
        reject(FoodTransactionWal.Kind.RESIDENT_DEATH_PREPARED, reused.operationId(), pickup.transactionId(), reused.encode()); prepare();
        var duplicate = plan(bound, transition.target(), UUID.randomUUID(), 12); reject(FoodTransactionWal.Kind.RESIDENT_DEATH_PREPARED, duplicate.operationId(), pickup.transactionId(), duplicate.encode());
    }
    void absenceRequiresExactPlanParentRouteUuidAndMonotonicCapture() {
        setup(true, true); prepare(); var a = absence(21, death.headHash());
        reject(FoodTransactionWal.Kind.RESIDENT_DEATH_ABSENCE, a.operationId(), UUID.randomUUID(), a.encode());
        for (int mode = 0; mode < 5; mode++) {
            var badRoute = new FoodEndpointSaveWitness.Route(route.dimension(), "entities", 1, 0);
            var m = new FoodResidentMigrationSaved.AbsenceManifest(mode == 0 ? badRoute : route, 21, OrderedSaveAdmission.Kind.SNAPSHOT, 100,
                    "b".repeat(64), "c".repeat(64), Set.of(mode == 1 ? UUID.randomUUID() : targetId.endpointId()));
            var bad = new FoodResidentDeathAbsence(mode == 2 ? "f".repeat(64) : death.headHash(), death.operationId(), m,
                    mode == 3 ? "e".repeat(64) : death.headHash(), mode == 4 ? 13 : 12);
            reject(FoodTransactionWal.Kind.RESIDENT_DEATH_ABSENCE, bad.operationId(), pickup.transactionId(), bad.encode());
        }
        recordAbsence(21); var same = absence(21, index.death(targetId.endpointId()).latestAbsence().headHash());
        reject(FoodTransactionWal.Kind.RESIDENT_DEATH_ABSENCE, same.operationId(), pickup.transactionId(), same.encode());
        var skippedParent = absence(22, death.headHash()); reject(FoodTransactionWal.Kind.RESIDENT_DEATH_ABSENCE, skippedParent.operationId(), pickup.transactionId(), skippedParent.encode());
        recordAbsence(22); assertEquals(2, index.death(targetId.endpointId()).absences().size());
    }
    void sealRequiresLatestExactAbsenceAndGateCutCoveringCapture() {
        setup(true, true); prepare(); var first = recordAbsence(21); var latest = recordAbsence(22);
        var old = seal(first, 22); reject(FoodTransactionWal.Kind.RESIDENT_DEATH_SEALED, old.operationId(), pickup.transactionId(), old.encode());
        var uncovered = seal(latest, 21); reject(FoodTransactionWal.Kind.RESIDENT_DEATH_SEALED, uncovered.operationId(), pickup.transactionId(), uncovered.encode());
        var valid = seal(latest, 22);
        var uncoveredCompatibility = new FoodResidentDeathSeal(valid.planHash(), valid.operationId(), valid.absenceHash(), valid.negative(), valid.fence(), valid.requiredWalSequence());
        reject(FoodTransactionWal.Kind.RESIDENT_DEATH_SEALED, uncoveredCompatibility.operationId(), pickup.transactionId(), uncoveredCompatibility.encode());
        var wrongProof = new FoodResidentMigrationSaved.SaveProof(UUID.randomUUID(), UUID.randomUUID(), route, "d".repeat(64), "d".repeat(64), 1, 2);
        var bad = new FoodResidentDeathSeal(death.headHash(), death.operationId(), latest.headHash(), wrongProof, valid.fence(), valid.requiredWalSequence(), valid.gateCaptureCut());
        reject(FoodTransactionWal.Kind.RESIDENT_DEATH_SEALED, bad.operationId(), pickup.transactionId(), bad.encode());
        reject(FoodTransactionWal.Kind.RESIDENT_DEATH_SEALED, valid.operationId(), null, valid.encode()); recordSeal(latest);
        var duplicate = seal(latest, 22); reject(FoodTransactionWal.Kind.RESIDENT_DEATH_SEALED, duplicate.operationId(), pickup.transactionId(), duplicate.encode());
    }
    void newOwnerMayProveNewAbsenceWithoutRepeatingPersistentSeal() {
        setup(true, true); prepare(); var first = recordAbsence(21); recordSeal(first); var seal = index.death(targetId.endpointId()).seal();
        append(FoodTransactionWal.Kind.OWNER_OPEN, UUID.randomUUID(), null, FoodTransactionJournalIndex.birthOwnerPayload());
        var current = recordAbsence(1); assertEquals(15, index.sequence()); assertEquals(first.headHash(), current.parentHash());
        assertEquals(seal, index.death(targetId.endpointId()).seal()); var duplicate = seal(current, 1);
        reject(FoodTransactionWal.Kind.RESIDENT_DEATH_SEALED, duplicate.operationId(), pickup.transactionId(), duplicate.encode());
        assertEquals(index.headHash(), FoodTransactionJournalIndex.replay(new FoodTransactionWal.Loaded(journal, frames), lookup).headHash());
    }
    void deadUuidCannotReceiveBirthBaselineOrPrepare() {
        setup(true, true); prepare(); var newIdentity = new FoodEndpointReceipt.Identity(targetId.kind(), city, targetId.dimension(), targetId.endpointId(), UUID.randomUUID(), 0, -60, 1);
        var newBirth = FoodEndpointBirth.create(journal, newIdentity, UUID.randomUUID(), 12);
        reject(FoodTransactionWal.Kind.BIRTH, newBirth.operationId(), null, new FoodEndpointBirthRecord(newBirth, consumed()).encode());
        var baseline = FoodEndpointReceipt.create(journal, targetId, death.destroyed().revision() + 1, UUID.randomUUID(), UUID.randomUUID(), FoodEndpointReceipt.Phase.BASELINE,
                death.destroyed().headHash(), consumed().digest(), 12);
        reject(FoodTransactionWal.Kind.ANCHOR, baseline.operationId(), null, new FoodEndpointAnchorRecord(baseline, consumed(), targetBirth).encode());
        var source = new SimpleInventory(27); pickup.sourceAfterImage().restoreExact(source, lookup); var target = new SimpleInventory(8); consumed().restoreExact(target, lookup);
        var next = FoodPickupRecord.plan(journal, UUID.randomUUID(), UUID.randomUUID(), transition.source(), transition.target(), source, target, 1, "jev-test", 32, lookup).orElseThrow();
        reject(FoodTransactionWal.Kind.PREPARE, next.transactionId(), null, next.encode());
    }
    void loaderDoesNotSuppressWithoutForcedDeathButSuppressesOriginalKnownCopyAfterIntent() {
        setup(true, true); var raw = chunk(node(transition.target(), consumed(), targetBirth, 20), other(UUID.randomUUID())); var before = raw.copy();
        var planned = plan(bound, transition.target(), UUID.randomUUID(), 11); assertNull(index.death(targetId.endpointId()));
        assertEquals(raw, select(raw)); assertEquals(before, raw); assertEquals(2, select(raw).getList("Entities", 10).size());
        append(FoodTransactionWal.Kind.RESIDENT_DEATH_PREPARED, planned.operationId(), pickup.transactionId(), planned.encode());
        var selected = select(raw); assertEquals(1, selected.getList("Entities", 10).size()); assertEquals(raw.getList("Entities", 10).get(1), selected.getList("Entities", 10).get(0));
        assertEquals(before, raw); assertEquals(planned.destroyed(), index.endpoint(targetId.endpointId()).receipt()); assertNull(index.death(targetId.endpointId()).latestAbsence());
    }
    void loaderRejectsForeignIdentityUnknownHeadAndForgedUuidWithoutMutation() {
        setup(true, true); prepare();
        for (int mode = 0; mode < 6; mode++) {
            var node = node(transition.target(), consumed(), targetBirth, 20);
            if (mode == 0) node.put(FoodEndpointBirth.TAG, FoodEndpointBirth.create(journal, targetId, UUID.randomUUID(), 4).toNbt());
            if (mode == 1) { var foreign = new FoodEndpointReceipt.Identity(targetId.kind(), city, targetId.dimension(), targetId.endpointId(), UUID.randomUUID(), 0, -60, 1);
                node.put(FoodEndpointReceipt.TAG, FoodEndpointReceipt.create(journal, foreign, 1, UUID.randomUUID(), pickup.transactionId(), FoodEndpointReceipt.Phase.APPLIED, "d".repeat(64), consumed().digest(), 7).toNbt()); }
            if (mode == 2) node.put(FoodEndpointReceipt.TAG, FoodEndpointReceipt.create(UUID.randomUUID(), targetId, 1, UUID.randomUUID(), pickup.transactionId(), FoodEndpointReceipt.Phase.APPLIED, "d".repeat(64), consumed().digest(), 7).toNbt());
            if (mode == 3) node.put(FoodEndpointReceipt.TAG, FoodEndpointReceipt.create(journal, targetId, 1, UUID.randomUUID(), pickup.transactionId(), FoodEndpointReceipt.Phase.APPLIED, "d".repeat(64), consumed().digest(), 7).toNbt());
            if (mode == 4) node.putUuid("UUID", UUID.randomUUID());
            if (mode == 5) node.put("Inventory", new NbtList()); rejectLoad(chunk(node));
        }
    }
    void loaderRejectsManagedPassengerAndLeavesUnrelatedPassengerTreeUnchanged() {
        setup(true, true); prepare(); var old = node(transition.target(), consumed(), targetBirth, 20);
        var vehicle = other(UUID.randomUUID()); var passengers = new NbtList(); passengers.add(old); vehicle.put("Passengers", passengers); rejectLoad(chunk(vehicle));
        var unrelated = other(UUID.randomUUID()); var children = new NbtList(); children.add(other(UUID.randomUUID())); unrelated.put("Passengers", children);
        var raw = chunk(old.copy(), unrelated); var original = raw.copy(); assertEquals(unrelated, select(raw).getList("Entities", 10).getCompound(0)); assertEquals(original, raw);
        old.put("Passengers", new NbtList()); rejectLoad(chunk(old));
    }
    void loaderAcceptsOnlyKnownDirectFinancialAncestorsAndKeepsTerminalHeadOutOfNativeNbt() {
        setup(true, true); prepare(); var ancestor = node(pickup.targetBefore(), pickup.targetBeforeImage(), targetBirth, 20);
        var raw = chunk(ancestor); var original = raw.copy(); assertTrue(select(raw).getList("Entities", 10).isEmpty()); assertEquals(original, raw);
        var terminal = node(death.destroyed(), consumed(), targetBirth, 0); rejectLoad(chunk(terminal));
        var a = recordAbsence(21); recordSeal(a); assertTrue(select(raw).getList("Entities", 10).isEmpty()); assertEquals(original, raw);
    }
}
