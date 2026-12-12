package dev.zyzy.jev.city.durability;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtString;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class FoodEndpointStateTest {
    private final UUID journal = new UUID(1, 2), tx = new UUID(3, 4);
    private final FoodEndpointReceipt.Identity identity = new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.BARREL,
            new UUID(5, 6), "minecraft:overworld", new UUID(7, 8), new UUID(9, 10), 5, 181, 3);
    private FoodEndpointReceipt anchor() {
        return FoodEndpointReceipt.create(journal, identity, 0, UUID.randomUUID(), null, FoodEndpointReceipt.Phase.ANCHOR,
                FoodEndpointReceipt.ZERO_HASH, "a".repeat(64), 1);
    }
    private FoodEndpointReceipt child(FoodEndpointReceipt previous, String image) {
        return FoodEndpointReceipt.create(journal, identity, previous.revision()+1, UUID.randomUUID(), tx,
                FoodEndpointReceipt.Phase.APPLIED, previous.headHash(), image, previous.requiredWalSequence()+1);
    }

    @Test void absenceCreatesNoDefaultReceiptAndInitialMutationCannotImportAnUnprovenHead() {
        var state = FoodEndpointState.fromNbt(null);
        assertFalse(state.present()); assertTrue(state.writable()); assertNull(state.receipt());
        assertThrows(IllegalStateException.class, state::toNbt);
        assertThrows(IllegalStateException.class, () -> state.apply(child(anchor(), "b".repeat(64))));
        assertFalse(state.present());
    }

    @Test void loadedValidHeadIsPassiveAndDoesNotClaimTheInventoryStillEqualsItsHistoricalImage() {
        var anchor = anchor(); var applied = child(anchor, "b".repeat(64));
        var state = FoodEndpointState.fromNbt(applied.toNbt());
        assertTrue(state.writable()); assertEquals(applied, state.receipt());
        assertEquals("receipt-only-wal-and-save-unverified", state.diagnostic());
        // Legitimate later consumption can be represented by a different historical image on the next operation.
        var next = child(applied, "c".repeat(64)); state.apply(next);
        assertEquals(next, state.receipt());
        assertEquals(next, FoodEndpointState.fromNbt(state.toNbt()).receipt());
    }

    @Test void directChainOnlyRejectsForkReplayRegressionAndChangedBarrelPositionWithoutMutation() {
        var state = new FoodEndpointState(); var first = anchor(); state.apply(first);
        var second = child(first, "b".repeat(64)); state.apply(second);
        var before = state.toNbt();
        var fork = child(first, "c".repeat(64));
        var movedIdentity = new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.BARREL, identity.cityId(),
                identity.dimension(), identity.endpointId(), identity.incarnation(), 6, 181, 3);
        var moved = FoodEndpointReceipt.create(journal, movedIdentity, 2, UUID.randomUUID(), tx,
                FoodEndpointReceipt.Phase.APPLIED, second.headHash(), "c".repeat(64), 3);
        for (var rejected : new FoodEndpointReceipt[]{first, second, fork, moved}) {
            assertThrows(IllegalStateException.class, () -> state.apply(rejected));
            assertEquals(before, state.toNbt());
        }
    }

    @Test void malformedOrUnknownRawNbtStaysLockedAndIsNeverSilentlyRepaired() {
        var future = anchor().toNbt(); future.putInt("schema", 999);
        var altered = anchor().toNbt(); altered.putString("imageHash", "b".repeat(64));
        for (var raw : new net.minecraft.nbt.NbtElement[]{future, altered, NbtString.of("invalid")}) {
            var state = FoodEndpointState.fromNbt(raw);
            assertTrue(state.present()); assertFalse(state.writable()); assertNull(state.receipt());
            assertEquals(raw, state.toNbt());
            assertThrows(IllegalStateException.class, () -> state.apply(anchor()));
            assertEquals("food-endpoint-invalid-preserved", state.diagnostic());
        }
    }

    @Test void rawAndValidSnapshotsCannotBeChangedThroughCallerOwnedNbt() {
        var raw = new NbtCompound(); raw.putString("future", "original");
        var locked = FoodEndpointState.fromNbt(raw); var original = locked.toNbt();
        raw.putString("future", "changed"); ((NbtCompound)locked.toNbt()).putString("future", "changed again");
        assertEquals(original, locked.toNbt());
        var first = anchor(); var input = first.toNbt(); var valid = FoodEndpointState.fromNbt(input);
        input.putString("imageHash", "e".repeat(64));
        ((NbtCompound)valid.toNbt()).putString("imageHash", "f".repeat(64));
        assertEquals(first.toNbt(), valid.toNbt());
    }
    private FoodEndpointBirth birth() { return FoodEndpointBirth.create(journal, identity, UUID.randomUUID(), 1); }
    @Test void birthIsExplicitIdempotentButCannotMigrateLegacyReceiptOrChangeIncarnation() {
        var state = new FoodEndpointState(); var birth = birth();
        state.applyBirth(birth); state.applyBirth(birth);
        assertTrue(state.birthPresent()); assertTrue(state.hasBirthEvidence()); assertFalse(state.present());
        assertEquals(birth, state.birth()); assertTrue(state.writable());
        assertThrows(IllegalStateException.class, () -> state.applyBirth(birth()));
        var legacy = FoodEndpointState.fromNbt(anchor().toNbt());
        assertThrows(IllegalStateException.class, () -> legacy.applyBirth(birth));
        assertNull(legacy.birth());
        var matching = anchor(); state.apply(matching);
        assertEquals(matching, state.receipt());
    }
    @Test void malformedBirthOwnsAndPreservesRawEvidenceAndLocksFinancialMutation() {
        var raw = new NbtCompound(); raw.putString("future", "original");
        var state = new FoodEndpointState(); state.readBirth(raw); var frozen = state.birthNbtForSave();
        raw.putString("future", "changed"); ((NbtCompound)state.birthNbtForSave()).putString("future", "changed again");
        assertEquals(frozen, state.birthNbtForSave()); assertTrue(state.hasBirthEvidence());
        assertFalse(state.birthWritable()); assertFalse(state.writable()); assertNull(state.birth());
        assertThrows(IllegalStateException.class, () -> state.apply(anchor()));
        assertThrows(IllegalStateException.class, () -> state.applyBirth(birth()));
    }
    @Test void dualTagJournalOrIdentityConflictIsLockedAndBothOriginalTagsSurvive() {
        var head = anchor();
        var otherIdentity = new FoodEndpointReceipt.Identity(identity.kind(), identity.cityId(), identity.dimension(),
            identity.endpointId(), UUID.randomUUID(), identity.x(), identity.y(), identity.z());
        for (var birth : new FoodEndpointBirth[]{FoodEndpointBirth.create(UUID.randomUUID(), identity, UUID.randomUUID(), 1),
                FoodEndpointBirth.create(journal, otherIdentity, UUID.randomUUID(), 1)}) {
            var state = FoodEndpointState.fromNbt(head.toNbt()); var raw = birth.toNbt(); state.readBirth(raw);
            assertFalse(state.writable()); assertEquals(head.toNbt(), state.toNbt()); assertEquals(raw, state.birthNbtForSave());
        }
        var valid = FoodEndpointState.fromNbt(head.toNbt()); valid.readBirth(birth().toNbt());
        assertTrue(valid.writable()); assertTrue(valid.birthPresent());
    }
    @Test void loadedBirthOnlyRequiresMirrorAndReceiptCannotCrossBirthScope() {
        var state = new FoodEndpointState(); state.readBirth(birth().toNbt()); state.readInventoryMirror(null);
        assertFalse(state.writable()); assertEquals("food-endpoint-birth-mirror-missing", state.diagnostic());
        assertNull(state.inventoryMirrorForSave(null, null));
        var fresh = new FoodEndpointState(); fresh.applyBirth(birth());
        var wrong = FoodEndpointReceipt.create(UUID.randomUUID(), identity, 0, UUID.randomUUID(), null,
            FoodEndpointReceipt.Phase.ANCHOR, FoodEndpointReceipt.ZERO_HASH, "a".repeat(64), 2);
        assertThrows(IllegalStateException.class, () -> fresh.apply(wrong)); assertNull(fresh.receipt());
    }

    private FoodBirthCancellation cancellation(FoodEndpointBirth born) {
        return FoodBirthCancellation.create(born, UUID.randomUUID(), UUID.randomUUID(), 4);
    }
    @Test void cleanupChangesOnlyMetadataAndCannotGrantBirthOrFinancialAuthority() {
        var born = birth(); var marker = cancellation(born); var state = new FoodEndpointState(); state.applyBirth(born);
        state.installCancellation(marker); state.installCancellation(marker);
        assertNull(state.birth()); assertFalse(state.birthPresent()); assertFalse(state.present());
        assertEquals(marker, state.cancellation()); assertEquals(born.identity(), state.identity()); assertTrue(state.writable());
        assertThrows(IllegalStateException.class, () -> state.applyBirth(born));
        assertThrows(IllegalStateException.class, () -> state.apply(anchor()));
        assertEquals(marker.toNbt(), state.cancellationNbtForSave());
    }
    @Test void cleanupCannotClearDifferentBirthOrExistingFinancialHead() {
        var born = birth(); var state = new FoodEndpointState(); state.applyBirth(born);
        assertThrows(IllegalStateException.class, () -> state.installCancellation(cancellation(birth())));
        assertEquals(born, state.birth()); assertNull(state.cancellation());
        var financial = FoodEndpointState.fromNbt(anchor().toNbt());
        assertThrows(IllegalStateException.class, () -> financial.installCancellation(cancellation(born)));
        assertTrue(financial.present()); assertNull(financial.cancellation());
    }
    @Test void cancelledAddressMarkerDoesNotClaimThatAnUntaggedObjectWasOriginalBirth() {
        var state = new FoodEndpointState(); var marker = cancellation(birth()); state.installCancellation(marker);
        assertNull(state.birth()); assertFalse(state.present()); assertEquals(marker, state.cancellation());
        assertThrows(IllegalStateException.class, () -> state.installCancellation(cancellation(birth())));
        assertEquals(marker, state.cancellation());
    }
    @Test void malformedCancellationIsOwnedAndPreservedAndNeverFresh() {
        var raw = new NbtCompound(); raw.putString("future", "original");
        var state = new FoodEndpointState(); state.readCancellation(raw); var frozen = state.cancellationNbtForSave();
        raw.putString("future", "changed"); ((NbtCompound)state.cancellationNbtForSave()).putString("future", "again");
        assertEquals(frozen, state.cancellationNbtForSave()); assertTrue(state.hasCancellationEvidence()); assertFalse(state.writable());
        assertThrows(IllegalStateException.class, () -> state.installCancellation(cancellation(birth())));
        assertThrows(IllegalStateException.class, () -> state.applyBirth(birth()));
    }
    @Test void loadedCancellationRequiresMirrorAndRetainsConflictingBirthOrReceipt() {
        var marker = cancellation(birth()); var missing = new FoodEndpointState(); missing.readCancellation(marker.toNbt()); missing.readInventoryMirror(null);
        assertFalse(missing.writable()); assertTrue(missing.hasCancellationEvidence());
        var coexist = new FoodEndpointState(); coexist.applyBirth(marker.birth()); coexist.readCancellation(marker.toNbt());
        assertFalse(coexist.writable()); assertEquals(marker.birth().toNbt(), coexist.birthNbtForSave()); assertEquals(marker.toNbt(), coexist.cancellationNbtForSave());
        var financial = FoodEndpointState.fromNbt(anchor().toNbt()); financial.readCancellation(marker.toNbt());
        assertFalse(financial.writable()); assertTrue(financial.present()); assertEquals(marker.toNbt(), financial.cancellationNbtForSave());
        var reversed = new FoodEndpointState(); reversed.readCancellation(marker.toNbt()); reversed.readBirth(marker.birth().toNbt());
        assertFalse(reversed.writable()); assertEquals(marker.birth().toNbt(), reversed.birthNbtForSave());
    }
    private FoodBirthAddressRelease release(FoodBirthCancellation marker) {
        var n = new NbtCompound(); n.putInt("schema",1); n.putInt("size",27);
        var slots = new net.minecraft.nbt.NbtList();
        for (int i=0;i<27;i++) { var slot=new NbtCompound(); slot.putBoolean("empty",true); slots.add(slot); }
        n.put("slots",slots);
        var image=FoodInventoryImage.fromBytes(FoodInventoryImage.canonicalBytes(n,FoodInventoryImage.MAX_BYTES));
        return new FoodBirthAddressRelease(new FoodBirthCleanupPlan(marker,image,
                new FoodEndpointSaveWitness.Route("minecraft:overworld","chunk",0,0)),UUID.randomUUID(),5);
    }
    private FoodEndpointBirth newBirth(UUID endpoint,UUID incarnation,int x,long sequence) {
        return FoodEndpointBirth.create(journal,new FoodEndpointReceipt.Identity(identity.kind(),identity.cityId(),identity.dimension(),
                endpoint,incarnation,x,identity.y(),identity.z()),UUID.randomUUID(),sequence);
    }
    @Test void releasedMetadataTransitionUsesNewIncarnationAndHasNoFinancialAuthority() {
        var marker=cancellation(birth()); var state=new FoodEndpointState(); state.installCancellation(marker);
        var next=newBirth(UUID.randomUUID(),UUID.randomUUID(),identity.x(),6);
        state.applyBirthAfterRelease(next,release(marker));
        assertEquals(next,state.birth());assertNull(state.cancellation());assertNull(state.receipt());assertTrue(state.writable());
        assertThrows(IllegalStateException.class,()->state.applyBirthAfterRelease(next,release(marker)));
    }
    @Test void releasedTransitionRejectsOtherMarkerAddressSameIncarnationAndOldSequence() {
        var marker=cancellation(birth());var state=new FoodEndpointState();state.installCancellation(marker);var release=release(marker);
        for (var next : new FoodEndpointBirth[]{newBirth(UUID.randomUUID(),identity.incarnation(),identity.x(),6),
                newBirth(UUID.randomUUID(),UUID.randomUUID(),identity.x()+1,6),newBirth(UUID.randomUUID(),UUID.randomUUID(),identity.x(),5)}) {
            assertThrows(IllegalStateException.class,()->state.applyBirthAfterRelease(next,release));
            assertEquals(marker,state.cancellation());assertNull(state.birth());
        }
        assertThrows(IllegalStateException.class,()->state.applyBirthAfterRelease(newBirth(UUID.randomUUID(),UUID.randomUUID(),identity.x(),6),release(cancellation(birth()))));
    }
    @Test void releaseClaimCannotRepairMalformedPassiveEvidenceOrAnAbsentMarker() {
        var marker=cancellation(birth());var next=newBirth(UUID.randomUUID(),UUID.randomUUID(),identity.x(),6);
        var fresh=new FoodEndpointState();assertThrows(IllegalStateException.class,()->fresh.applyBirthAfterRelease(next,release(marker)));
        var raw=new NbtCompound();raw.putString("bad","preserve");var bad=new FoodEndpointState();bad.readCancellation(raw);
        assertThrows(IllegalStateException.class,()->bad.applyBirthAfterRelease(next,release(marker)));
        assertEquals(raw,bad.cancellationNbtForSave());assertNull(bad.birth());
    }
}
