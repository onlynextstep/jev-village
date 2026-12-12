package dev.zyzy.jev.city.durability;

import java.util.*;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.*;
import net.minecraft.registry.BuiltinRegistries;
import net.minecraft.registry.RegistryWrapper;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FoodActiveResidentDeathCodecTest {
    private void run(String method) throws Throwable { MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodActiveResidentDeathCodecTestChecks", method); }
    @Test void initialAnchorDeathHasExplicitNativeProvenanceWithoutCreatingRouteOrBirth() throws Throwable { run("initialAnchorDeathHasExplicitNativeProvenanceWithoutCreatingRouteOrBirth"); }
    @Test void nativeBaselineBytesAreClonedAndExactlyBoundToActualDigest() throws Throwable { run("nativeBaselineBytesAreClonedAndExactlyBoundToActualDigest"); }
    @Test void provenanceRejectsUnknownWrongTypeMissingAndAdditionalSchemaFields() throws Throwable { run("provenanceRejectsUnknownWrongTypeMissingAndAdditionalSchemaFields"); }
    @Test void baselineRequiresExactLivingRootReceiptBirthAndCompleteInventory() throws Throwable { run("baselineRequiresExactLivingRootReceiptBirthAndCompleteInventory"); }
    @Test void unrelatedLivingTreeDoesNotChangeTheTargetBaselineButDuplicateRootRejects() throws Throwable { run("unrelatedLivingTreeDoesNotChangeTheTargetBaselineButDuplicateRootRejects"); }
    @Test void contextCodecIsCanonicalAndRejectsMalformedStageOutcomeAndSchema() throws Throwable { run("contextCodecIsCanonicalAndRejectsMalformedStageOutcomeAndSchema"); }
    @Test void activePlanPreservesActualCurrentLossFoodAndSeedsInsteadOfPlannedDelivery() throws Throwable { run("activePlanPreservesActualCurrentLossFoodAndSeedsInsteadOfPlannedDelivery"); }
    @Test void activePlanRejectsChangedParentTargetReceiptImageOrDeathOperation() throws Throwable { run("activePlanRejectsChangedParentTargetReceiptImageOrDeathOperation"); }
    @Test void activeSchemaCannotEraseItsProvenanceOrAcceptAClaimedLivingSnapshot() throws Throwable { run("activeSchemaCannotEraseItsProvenanceOrAcceptAClaimedLivingSnapshot"); }
    @Test void sourcePositiveBindsActualFullChunkAndImmutableBytes() throws Throwable { run("sourcePositiveBindsActualFullChunkAndImmutableBytes"); }
    @Test void sourcePositiveRejectsWrongMirrorReceiptDigestAndStorageNamespace() throws Throwable { run("sourcePositiveRejectsWrongMirrorReceiptDigestAndStorageNamespace"); }
    @Test void sourcePositiveCodecRejectsSchemaTypeMissingFieldsAndZeroGateCut() throws Throwable { run("sourcePositiveCodecRejectsSchemaTypeMissingFieldsAndZeroGateCut"); }
    @Test void genericProofAndFenceRejectUnknownSchemaAndInvalidDigestNamespaces() throws Throwable { run("genericProofAndFenceRejectUnknownSchemaAndInvalidDigestNamespaces"); }
}

class FoodActiveResidentDeathCodecTestChecks {
    private static RegistryWrapper.WrapperLookup lookup;
    static void initializeRegistries() { SharedConstants.createGameVersion(); Bootstrap.initialize(); lookup = BuiltinRegistries.createWrapperLookup(); }
    private FoodResidentDeathRouteProvenance provenance(FoodActiveResidentDeathTestFixture f, NbtCompound nativeChunk) {
        byte[] raw = f.canonical(nativeChunk);
        return new FoodResidentDeathRouteProvenance(f.targetBirth, null, f.targetBefore, f.targetBeforeImage,
                f.targetRoute, f.positive(f.targetRoute, raw, UUID.randomUUID()), raw);
    }
    private FoodActiveResidentDeathSourceSaved sourceSaved(FoodActiveResidentDeathTestFixture f, byte[] raw, FoodInventoryImage image) {
        var c = f.death.activeParent();
        return new FoodActiveResidentDeathSourceSaved(f.death.headHash(), f.death.operationId(), c.sourceFinalReceipt(), image,
                f.positive(f.sourceRoute, raw, UUID.randomUUID()),
                new FoodDeathSaveEvidence.FenceProof(UUID.randomUUID(), UUID.randomUUID(), f.sourceRoute, 3, 0),
                7, raw, f.death.headHash(), f.nextSequence());
    }
    void initialAnchorDeathHasExplicitNativeProvenanceWithoutCreatingRouteOrBirth() {
        var f = new FoodActiveResidentDeathTestFixture(lookup, 1); long sequence = f.index.sequence();
        var p = f.plan(f.sourceBefore, f.sourceBeforeImage, f.targetBefore, f.targetBeforeImage);
        assertNull(p.routeHead()); assertEquals(f.targetBefore, p.before()); assertNull(p.before().transactionId());
        assertEquals(f.parent.transactionId(), p.parentTransactionId()); assertEquals(f.parent.transactionId(), p.destroyed().transactionId());
        assertEquals(f.targetBirth, p.birth()); assertNull(p.legacyOrigin()); assertEquals(f.targetRoute, p.route());
        assertEquals(f.targetId.endpointId(), p.rootUuid()); assertNull(f.index.routeHead(f.targetId.endpointId()));
        assertEquals(sequence, f.index.sequence()); assertEquals(2, f.index.births().size());
        assertEquals(2, p.toNbt().getInt("schema")); assertFalse(p.toNbt().contains("routeHead"));
        assertArrayEquals(p.encode(), FoodResidentDeathPlan.decode(p.encode(), lookup).encode());
    }
    void nativeBaselineBytesAreClonedAndExactlyBoundToActualDigest() {
        var f = new FoodActiveResidentDeathTestFixture(lookup, 1); var nativeChunk = f.entityChunk(f.resident(f.targetBefore, f.targetBeforeImage, 20));
        byte[] raw = f.canonical(nativeChunk), expected = raw.clone(); var proof = f.positive(f.targetRoute, raw, UUID.randomUUID());
        var p = new FoodResidentDeathRouteProvenance(f.targetBirth, null, f.targetBefore, f.targetBeforeImage, f.targetRoute, proof, raw);
        raw[0] ^= 1; p.nativeChunk()[0] ^= 1; assertArrayEquals(expected, p.nativeChunk());
        assertEquals(FoodResidentMigrationPlan.digest(expected), p.baseline().snapshotDigest());
        var wrong = new FoodDeathSaveEvidence.PositiveProof(proof.ownerSession(), proof.watchId(), proof.route(), "e".repeat(64), "e".repeat(64), 1, 2);
        assertThrows(IllegalArgumentException.class, () -> new FoodResidentDeathRouteProvenance(f.targetBirth, null, f.targetBefore, f.targetBeforeImage, f.targetRoute, wrong, expected));
    }
    void provenanceRejectsUnknownWrongTypeMissingAndAdditionalSchemaFields() {
        var n = new FoodActiveResidentDeathTestFixture(lookup, 1).provenance().toNbt();
        var unknown = n.copy(); unknown.putInt("schema", 2);
        var typed = n.copy(); typed.putByte("schema", (byte) 1);
        var missing = n.copy(); missing.remove("nativeChunk");
        var extra = n.copy(); extra.putString("balance", "not-a-proof");
        for (var bad : List.of(unknown, typed, missing, extra)) assertThrows(IllegalArgumentException.class, () -> FoodResidentDeathRouteProvenance.fromNbt(bad, lookup));
        assertArrayEquals(n.getByteArray("nativeChunk"), FoodResidentDeathRouteProvenance.fromNbt(n, lookup).nativeChunk());
    }
    void baselineRequiresExactLivingRootReceiptBirthAndCompleteInventory() {
        var f = new FoodActiveResidentDeathTestFixture(lookup, 1); var original = f.resident(f.targetBefore, f.targetBeforeImage, 20);
        var dead = original.copy(); dead.putFloat("Health", 0);
        var wrongRoot = original.copy(); wrongRoot.putUuid("UUID", UUID.randomUUID());
        var noBirth = original.copy(); noBirth.remove(FoodEndpointBirth.TAG);
        var mirror = original.copy(); mirror.putByteArray(FoodEndpointState.INVENTORY_TAG, f.parent.targetAfterImage().bytes());
        var receipt = original.copy(); receipt.put(FoodEndpointReceipt.TAG, f.sourceBefore.toNbt());
        for (var bad : List.of(dead, wrongRoot, noBirth, mirror, receipt)) assertThrows(IllegalArgumentException.class, () -> provenance(f, f.entityChunk(bad)));
        assertEquals(original, f.resident(f.targetBefore, f.targetBeforeImage, 20));
    }
    void unrelatedLivingTreeDoesNotChangeTheTargetBaselineButDuplicateRootRejects() {
        var f = new FoodActiveResidentDeathTestFixture(lookup, 1); var root = f.resident(f.targetBefore, f.targetBeforeImage, 20);
        var unrelated = new NbtCompound(); unrelated.putString("id", "minecraft:cow"); unrelated.putUuid("UUID", UUID.randomUUID());
        var pos = new NbtList(); pos.add(NbtDouble.of(2.5)); pos.add(NbtDouble.of(-60)); pos.add(NbtDouble.of(2.5)); unrelated.put("Pos", pos);
        var withOther = provenance(f, f.entityChunk(root, unrelated)); assertEquals(f.targetBefore, withOther.receipt());
        assertArrayEquals(f.targetBeforeImage.bytes(), withOther.image().bytes());
        assertThrows(IllegalArgumentException.class, () -> provenance(f, f.entityChunk(root, root)));
    }
    void contextCodecIsCanonicalAndRejectsMalformedStageOutcomeAndSchema() {
        var f = new FoodActiveResidentDeathTestFixture(lookup, 1); f.commit();
        var p = f.plan(f.committed.source(), f.parent.sourceAfterImage(), f.targetBefore, f.targetBeforeImage);
        var n = p.activeParent().toNbt();
        assertArrayEquals(f.canonical(n), f.canonical(FoodActiveResidentDeathContext.fromNbt(n, lookup).toNbt()));
        for (int mode = 0; mode < 5; mode++) {
            var bad = n.copy(); switch(mode) {
                case 0 -> bad.putInt("schema", 2); case 1 -> bad.putByte("schema", (byte)1);
                case 2 -> bad.putString("outcome", "DESTROY_DELIVERED"); case 3 -> bad.putString("parentStage", "APPLIED");
                default -> bad.remove("targetObservedImage");
            }
            assertThrows(IllegalArgumentException.class, () -> FoodActiveResidentDeathContext.fromNbt(bad, lookup));
        }
    }
    void activePlanPreservesActualCurrentLossFoodAndSeedsInsteadOfPlannedDelivery() {
        var f = new FoodActiveResidentDeathTestFixture(lookup, 1); f.applied();
        var p = f.plan(f.committed.source(), f.parent.sourceAfterImage(), f.targetBefore, f.targetBeforeImage);
        assertEquals(1, f.count(p.currentImage(), net.minecraft.item.Items.CARROT));
        assertEquals(4, f.count(p.currentImage(), net.minecraft.item.Items.WHEAT_SEEDS));
        assertEquals(2, p.activeParent().unreplayedDestroyedQuantity());
        assertFalse(Arrays.equals(p.currentImage().bytes(), f.parent.targetAfterImage().bytes()));
        var food = p.residentSnapshot().getCompound("jev_city_food_v1"); assertEquals(40, food.getInt("progress")); assertEquals(0, food.getLong("meals")); assertTrue(food.getBoolean("pending"));
        byte[] expected = p.residentNbt(); p.residentNbt()[0] ^= 1; assertArrayEquals(expected, p.residentNbt());
        assertArrayEquals(p.encode(), FoodResidentDeathPlan.decode(p.encode(), lookup).encode());
    }
    void activePlanRejectsChangedParentTargetReceiptImageOrDeathOperation() {
        var f = new FoodActiveResidentDeathTestFixture(lookup, 1); var p = f.plan(f.sourceBefore, f.sourceBeforeImage, f.targetBefore, f.targetBeforeImage);
        var changedImage = p.toNbt(); changedImage.putByteArray("currentImage", f.parent.targetAfterImage().bytes());
        var changedOp = p.toNbt(); changedOp.putUuid("operation", UUID.randomUUID());
        var changedBefore = p.toNbt(); changedBefore.put("before", f.sourceBefore.toNbt());
        for (var n : List.of(changedImage, changedOp, changedBefore)) assertThrows(IllegalArgumentException.class, () -> FoodResidentDeathPlan.fromNbt(n, lookup));
    }
    void activeSchemaCannotEraseItsProvenanceOrAcceptAClaimedLivingSnapshot() {
        var f = new FoodActiveResidentDeathTestFixture(lookup, 1); var p = f.plan(f.sourceBefore, f.sourceBeforeImage, f.targetBefore, f.targetBeforeImage);
        var missing = p.toNbt(); missing.getCompound("activeParent").remove("routeProvenance");
        var living = p.toNbt(); living.putByteArray("residentNbt", FoodResidentDeathPlan.canonicalResidentNbt(f.resident(f.targetBefore, f.targetBeforeImage, 20)));
        var oldSchema = p.toNbt(); oldSchema.putInt("schema", 1);
        for (var n : List.of(missing, living, oldSchema)) assertThrows(IllegalArgumentException.class, () -> FoodResidentDeathPlan.fromNbt(n, lookup));
    }
    void sourcePositiveBindsActualFullChunkAndImmutableBytes() {
        var f = new FoodActiveResidentDeathTestFixture(lookup, 1); f.commit(); f.prepareDeath(f.committed.source(), f.parent.sourceAfterImage(), f.targetBefore, f.targetBeforeImage);
        var c = f.death.activeParent(); byte[] raw = f.canonical(f.sourceChunk(c.sourceFinalReceipt(), c.sourceFinalImage()));
        var s = sourceSaved(f, raw, c.sourceFinalImage()); byte[] expected = raw.clone(); raw[0] ^= 1; s.nativeChunk()[0] ^= 1;
        assertArrayEquals(expected, s.nativeChunk()); assertEquals(FoodResidentMigrationPlan.digest(expected), s.positive().snapshotDigest());
        assertEquals(7, f.count(s.currentImage(), net.minecraft.item.Items.CARROT));
        assertArrayEquals(s.encode(), FoodActiveResidentDeathSourceSaved.decode(s.encode(), lookup).encode());
    }
    void sourcePositiveRejectsWrongMirrorReceiptDigestAndStorageNamespace() {
        var f = new FoodActiveResidentDeathTestFixture(lookup, 1); f.commit(); f.prepareDeath(f.committed.source(), f.parent.sourceAfterImage(), f.targetBefore, f.targetBeforeImage);
        var c = f.death.activeParent(); var chunk = f.sourceChunk(c.sourceFinalReceipt(), c.sourceFinalImage());
        var wrong = chunk.copy(); wrong.getList("block_entities", 10).getCompound(0).putByteArray(FoodEndpointState.INVENTORY_TAG, f.parent.sourceAfterImage().bytes());
        assertThrows(IllegalArgumentException.class, () -> sourceSaved(f, f.canonical(wrong), c.sourceFinalImage()));
        var old = f.sourceChunk(f.committed.source(), f.parent.sourceAfterImage());
        assertThrows(IllegalArgumentException.class, () -> sourceSaved(f, f.canonical(old), c.sourceFinalImage()));
        var good = sourceSaved(f, f.canonical(chunk), c.sourceFinalImage()); var n = good.toNbt(); n.getCompound("positive").putString("snapshotDigest", "b".repeat(64)); n.getCompound("positive").putString("submittedDigest", "b".repeat(64));
        assertThrows(IllegalArgumentException.class, () -> FoodActiveResidentDeathSourceSaved.decode(f.canonical(n), lookup));
        assertThrows(IllegalArgumentException.class, () -> new FoodDeathSaveEvidence.FenceProof(UUID.randomUUID(), UUID.randomUUID(), f.targetRoute, 3, 0));
    }
    void sourcePositiveCodecRejectsSchemaTypeMissingFieldsAndZeroGateCut() {
        var f = new FoodActiveResidentDeathTestFixture(lookup, 1); f.prepareDeath(f.sourceBefore, f.sourceBeforeImage, f.targetBefore, f.targetBeforeImage);
        var c = f.death.activeParent(); var good = sourceSaved(f, f.canonical(f.sourceChunk(c.sourceFinalReceipt(), c.sourceFinalImage())), c.sourceFinalImage());
        for (int mode = 0; mode < 5; mode++) {
            var bad = good.toNbt(); switch(mode) { case 0 -> bad.putInt("schema", 2); case 1 -> bad.putByte("schema", (byte)1); case 2 -> bad.remove("nativeChunk"); case 3 -> bad.putLong("gateCaptureCut", 0); default -> bad.putInt("requiredWalSequence", 9); }
            assertThrows(IllegalArgumentException.class, () -> FoodActiveResidentDeathSourceSaved.decode(f.canonical(bad), lookup));
        }
    }
    void genericProofAndFenceRejectUnknownSchemaAndInvalidDigestNamespaces() {
        var f = new FoodActiveResidentDeathTestFixture(lookup, 1); var p = f.provenance().baseline();
        for(int mode=0; mode<3; mode++) { var n=p.toNbt(); if(mode==0)n.putInt("schema",2); else if(mode==1)n.putByte("schema",(byte)1); else n.remove("watchId"); assertThrows(IllegalArgumentException.class,()->FoodDeathSaveEvidence.PositiveProof.fromNbt(n)); }
        assertThrows(IllegalArgumentException.class, () -> new FoodDeathSaveEvidence.PositiveProof(p.ownerSession(), p.watchId(), p.route(), p.snapshotDigest(), "f".repeat(64), 1, 2));
        var fence = new FoodDeathSaveEvidence.FenceProof(UUID.randomUUID(), UUID.randomUUID(), f.sourceRoute, 2, 0);
        for(int mode=0; mode<3; mode++) { var n=fence.toNbt(); if(mode==0)n.putInt("schema",2); else if(mode==1)n.putByte("schema",(byte)1); else n.remove("workerGeneration"); assertThrows(IllegalArgumentException.class,()->FoodDeathSaveEvidence.FenceProof.fromNbt(n)); }
        assertNotEquals(p.ownerSession(), fence.session(), "Witness and admission sessions are independent namespaces");
    }
}
