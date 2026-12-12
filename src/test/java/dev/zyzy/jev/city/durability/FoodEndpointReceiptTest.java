package dev.zyzy.jev.city.durability;

import net.minecraft.nbt.NbtCompound;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.UUID;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;

class FoodEndpointReceiptTest {
    private final UUID journal = new UUID(1, 2), city = new UUID(3, 4), endpoint = new UUID(5, 6),
            incarnation = new UUID(7, 8), operation = new UUID(9, 10), tx = new UUID(11, 12);
    private final String image = "a".repeat(64);

    private FoodEndpointReceipt.Identity identity(FoodEndpointReceipt.Kind kind) {
        return new FoodEndpointReceipt.Identity(kind, city, "minecraft:overworld", endpoint, incarnation, -5, 181, 33);
    }
    private FoodEndpointReceipt anchor() {
        return FoodEndpointReceipt.create(journal, identity(FoodEndpointReceipt.Kind.RESIDENT), 0, operation, null,
                FoodEndpointReceipt.Phase.ANCHOR, FoodEndpointReceipt.ZERO_HASH, image, 1);
    }
    private FoodEndpointReceipt child(FoodEndpointReceipt before, long wal) {
        return FoodEndpointReceipt.create(before.journalId(), before.identity(), before.revision() + 1,
                UUID.randomUUID(), tx, FoodEndpointReceipt.Phase.APPLIED, before.headHash(), image, wal);
    }

    @Test void schemaOneCanonicalHashHasAFixedIndependentVector() {
        // Independently calculated from the documented UTF-8/LF fields, including signed coordinates and null tx.
        assertEquals("bbe88be0077af7d003d9b6b23e2a8fcdc1f2b19cd38afeac7a74088f986bb1e6", anchor().headHash());
    }

    @Test void allEndpointKindsAndTerminalPhasesRoundTripWithoutLosingIdentity() {
        for (var kind : FoodEndpointReceipt.Kind.values()) for (var phase : FoodEndpointReceipt.Phase.values()) {
            boolean isAnchor = phase == FoodEndpointReceipt.Phase.ANCHOR;
            var receipt = FoodEndpointReceipt.create(journal, identity(kind), isAnchor ? 0 : 7, operation,
                    isAnchor ? null : tx, phase, isAnchor ? FoodEndpointReceipt.ZERO_HASH : "b".repeat(64), image, 19);
            assertEquals(receipt, FoodEndpointReceipt.fromNbt(receipt.toNbt()));
        }
        assertNotEquals(ProbeReceipt.TAG, FoodEndpointReceipt.TAG);
    }

    @Test void headBindsEveryNormativeFieldAndCannotBeSuppliedAsAnUnverifiedHash() {
        var valid = child(anchor(), 2);
        var mutations = new ArrayList<Consumer<NbtCompound>>();
        mutations.add(n -> n.putUuid("journal", UUID.randomUUID()));
        mutations.add(n -> n.getCompound("identity").putString("kind", "BARREL"));
        mutations.add(n -> n.getCompound("identity").putUuid("city", UUID.randomUUID()));
        mutations.add(n -> n.getCompound("identity").putUuid("endpoint", UUID.randomUUID()));
        mutations.add(n -> n.getCompound("identity").putUuid("incarnation", UUID.randomUUID()));
        for (String coordinate : new String[]{"x", "y", "z"})
            mutations.add(n -> n.getCompound("identity").putInt(coordinate, 57));
        mutations.add(n -> n.putLong("revision", 2));
        mutations.add(n -> n.putUuid("operation", UUID.randomUUID()));
        mutations.add(n -> n.putUuid("transaction", UUID.randomUUID()));
        mutations.add(n -> n.putString("phase", "DESTROYED"));
        mutations.add(n -> n.putString("parentHash", "c".repeat(64)));
        mutations.add(n -> n.putString("imageHash", "d".repeat(64)));
        mutations.add(n -> n.putLong("requiredWalSequence", 3));
        mutations.add(n -> n.putString("headHash", FoodEndpointReceipt.ZERO_HASH));
        for (var mutate : mutations) {
            var tag = valid.toNbt(); mutate.accept(tag);
            assertThrows(IllegalArgumentException.class, () -> FoodEndpointReceipt.fromNbt(tag));
        }
        assertThrows(IllegalArgumentException.class, () -> new FoodEndpointReceipt(valid.journalId(), valid.identity(),
                valid.revision(), valid.operationId(), valid.transactionId(), valid.phase(), valid.parentHash(),
                valid.imageHash(), valid.requiredWalSequence(), FoodEndpointReceipt.ZERO_HASH));
        assertEquals(valid.headHash(), FoodEndpointReceipt.create(valid.journalId(), valid.identity(), valid.revision(),
                valid.operationId(), valid.transactionId(), valid.phase(), valid.parentHash(), valid.imageHash(),
                valid.requiredWalSequence()).headHash());
    }

    @Test void malformedTypesMissingFieldsAndUnknownSchemaFailRatherThanCoercingNumbers() {
        var valid = child(anchor(), 2);
        for (String field : valid.toNbt().getKeys()) {
            var missing = valid.toNbt(); missing.remove(field);
            assertThrows(IllegalArgumentException.class, () -> FoodEndpointReceipt.fromNbt(missing), field);
        }
        var wrongRevision = valid.toNbt(); wrongRevision.putInt("revision", 1);
        var wrongWal = valid.toNbt(); wrongWal.putInt("requiredWalSequence", 2);
        var wrongUuid = valid.toNbt(); wrongUuid.putIntArray("journal", new int[]{1, 2, 3});
        var wrongPosition = valid.toNbt(); wrongPosition.getCompound("identity").putLong("x", -5);
        var future = valid.toNbt(); future.putInt("schema", 2);
        var unknownField = valid.toNbt(); unknownField.putString("unknown", "x");
        var lowercase = valid.toNbt(); lowercase.putString("phase", "applied");
        var uppercaseHash = valid.toNbt(); uppercaseHash.putString("imageHash", "A".repeat(64));
        for (var invalid : new NbtCompound[]{wrongRevision, wrongWal, wrongUuid, wrongPosition, future,
                unknownField, lowercase, uppercaseHash})
            assertThrows(IllegalArgumentException.class, () -> FoodEndpointReceipt.fromNbt(invalid));
    }

    @Test void anchorAndTransactionInvariantsCannotBeBypassedWithARecomputedHead() {
        var identity = identity(FoodEndpointReceipt.Kind.RESIDENT);
        assertThrows(IllegalArgumentException.class, () -> FoodEndpointReceipt.create(journal, identity, 0, operation, tx,
                FoodEndpointReceipt.Phase.ANCHOR, FoodEndpointReceipt.ZERO_HASH, image, 1));
        assertThrows(IllegalArgumentException.class, () -> FoodEndpointReceipt.create(journal, identity, 1, operation, null,
                FoodEndpointReceipt.Phase.APPLIED, image, image, 1));
        assertThrows(IllegalArgumentException.class, () -> FoodEndpointReceipt.create(journal, identity, 0, operation, tx,
                FoodEndpointReceipt.Phase.APPLIED, FoodEndpointReceipt.ZERO_HASH, image, 1));
        assertThrows(IllegalArgumentException.class, () -> FoodEndpointReceipt.create(journal, identity, 0, operation, null,
                FoodEndpointReceipt.Phase.ANCHOR, image, image, 1));
        assertThrows(IllegalArgumentException.class, () -> FoodEndpointReceipt.create(journal, identity, -1, operation, tx,
                FoodEndpointReceipt.Phase.APPLIED, image, image, 1));
        assertThrows(IllegalArgumentException.class, () -> FoodEndpointReceipt.create(journal, identity, 0, operation, null,
                FoodEndpointReceipt.Phase.ANCHOR, FoodEndpointReceipt.ZERO_HASH, image, 0));
        assertThrows(IllegalArgumentException.class, () -> new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.RESIDENT,
                city, "minecraft:the_nether", endpoint, incarnation, -5, 181, 33));
    }

    @Test void higherSequenceDoesNotCoverWrongParentSkippedRevisionOrDifferentIncarnation() {
        var before = anchor();
        assertTrue(child(before, 2).isSuccessorOf(before));
        assertFalse(child(before, 1).isSuccessorOf(before));
        var wrongParent = FoodEndpointReceipt.create(journal, before.identity(), 1, operation, tx,
                FoodEndpointReceipt.Phase.APPLIED, image, image, 1000);
        var skip = FoodEndpointReceipt.create(journal, before.identity(), 2, operation, tx,
                FoodEndpointReceipt.Phase.APPLIED, before.headHash(), image, 1000);
        var replacementIdentity = new FoodEndpointReceipt.Identity(before.identity().kind(), city, "minecraft:overworld",
                endpoint, UUID.randomUUID(), -5, 181, 33);
        var replacement = FoodEndpointReceipt.create(journal, replacementIdentity, 1, operation, tx,
                FoodEndpointReceipt.Phase.APPLIED, before.headHash(), image, 1000);
        var otherJournal = FoodEndpointReceipt.create(UUID.randomUUID(), before.identity(), 1, operation, tx,
                FoodEndpointReceipt.Phase.APPLIED, before.headHash(), image, 1000);
        for (var invalid : new FoodEndpointReceipt[]{wrongParent, skip, replacement, otherJournal})
            assertFalse(invalid.isSuccessorOf(before));
    }

    @Test void maximumRevisionDoesNotWrapIntoAnApparentSuccessor() {
        var last = FoodEndpointReceipt.create(journal, identity(FoodEndpointReceipt.Kind.RESIDENT), Long.MAX_VALUE,
                operation, tx, FoodEndpointReceipt.Phase.DESTROYED, image, image, Long.MAX_VALUE);
        assertFalse(anchor().isSuccessorOf(last));
        assertFalse(last.isSuccessorOf(last));
    }
}
