package dev.zyzy.jev.city.durability;

import java.io.IOException;
import java.nio.file.Path;
import java.util.UUID;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;
import net.minecraft.world.storage.StorageKey;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class FoodSaveObserverTest {
    @TempDir Path root;
    private final Object owner = new Object(), worker = new Object(), storage = new Object();
    private final ChunkPos pos = new ChunkPos(0, 0);
    private final ProbeReceipt first = new ProbeReceipt(new UUID(1, 1), new UUID(2, 2), 1, new UUID(3, 3));

    private FoodSaveObserver.Session open() {
        var session = FoodSaveObserver.openForTest(owner, root.toAbsolutePath());
        FoodSaveObserver.registerForTest(worker, storage, new StorageKey("test", World.OVERWORLD, "entities"), root.resolve("entities"));
        assertTrue(session.watch(first)); return session;
    }
    private NbtCompound snapshot(ProbeReceipt receipt) {
        var nbt = new NbtCompound(); var entities = new NbtList(); var actor = new NbtCompound();
        actor.putString("id", "minecraft:villager"); actor.putUuid("UUID", receipt.endpointId());
        var tag = receipt.toNbt(); var meta = new NbtCompound();
        meta.putString("dimension", "minecraft:overworld"); meta.putString("kind", "resident");
        meta.putString("city", new UUID(9, 9).toString());
        meta.putString("resident", receipt.endpointId().toString()); tag.put("metadata", meta);
        actor.put(ProbeReceipt.TAG, tag); entities.add(actor); nbt.put("Entities", entities); return nbt;
    }
    private void write(ProbeReceipt receipt, boolean success) {
        var context = FoodSaveObserver.beginWrite(worker, pos, snapshot(receipt));
        FoodSaveObserver.endWrite(context, success);
    }
    private long beginSync() { return FoodSaveObserver.barrierStarted(worker, true); }
    private void forceSync() {
        FoodSaveObserver.regionForced(root.resolve("entities/r.0.0.mca"), true);
        FoodSaveObserver.storageSynced(storage);
    }

    @Test void onlyActualMergedHeadAndSuccessfulForceSyncFutureCertifyTheOldMarker() {
        try (var session = open()) {
            var later = first.append(new UUID(4, 4)); assertTrue(session.watch(later));
            write(later, true); assertTrue(session.drain(16).isEmpty());
            long ticket = beginSync(); forceSync(); assertTrue(session.drain(16).isEmpty());
            FoodSaveObserver.barrierCompleted(worker, true, ticket, null);
            var witnesses = session.drain(16); assertEquals(2, witnesses.size());
            assertTrue(witnesses.stream().allMatch(v -> v.result().equals("SYNCED") && v.written().equals(later)));
        }
    }
    @Test void aFailedWriteCannotBeWashedAwayByAnUnrelatedSuccessfulSync() {
        try (var session = open()) {
            write(first, false); long ticket = beginSync(); forceSync();
            FoodSaveObserver.barrierCompleted(worker, true, ticket, null);
            assertTrue(session.drain(16).stream().noneMatch(v -> v.result().equals("SYNCED")));
            write(first.append(new UUID(4, 4)), true); ticket = beginSync(); forceSync();
            FoodSaveObserver.barrierCompleted(worker, true, ticket, null);
            assertTrue(session.drain(16).stream().anyMatch(v -> v.result().equals("SYNCED")));
        }
    }
    @Test void syncFailureAndMissingForceAreNotConfirmation() {
        try (var session = open()) {
            write(first, true); long ticket = beginSync(); FoodSaveObserver.storageSynced(storage);
            FoodSaveObserver.barrierCompleted(worker, true, ticket, null);
            assertTrue(session.drain(16).stream().noneMatch(v -> v.result().equals("SYNCED")));
            ticket = beginSync(); forceSync();
            FoodSaveObserver.barrierCompleted(worker, true, ticket, new IOException("synthetic"));
            assertTrue(session.drain(16).isEmpty());
        }
    }
    @Test void overlappingBarrierFuturesAndAnUnobservedFutureDoNotBorrowAnotherSync() {
        try (var session = open()) {
            write(first, true); long a = beginSync(), b = beginSync(); forceSync();
            FoodSaveObserver.barrierCompleted(worker, true, a, null);
            FoodSaveObserver.barrierCompleted(worker, true, b, null);
            assertTrue(session.drain(16).isEmpty());
            long clean = beginSync(); forceSync(); FoodSaveObserver.barrierCompleted(worker, true, clean, null);
            assertTrue(session.drain(16).stream().anyMatch(v -> v.result().equals("SYNCED")));
        }
    }
    @Test void externalChunkAndDroppedReceiptNeverBecomeSynced() {
        try (var session = open()) {
            var context = FoodSaveObserver.beginWrite(worker, pos, snapshot(first));
            FoodSaveObserver.externalWrite(); FoodSaveObserver.endWrite(context, true);
            long ticket = beginSync(); forceSync(); FoodSaveObserver.barrierCompleted(worker, true, ticket, null);
            assertTrue(session.drain(16).stream().noneMatch(v -> v.result().equals("SYNCED")));
            context = FoodSaveObserver.beginWrite(worker, pos, new NbtCompound()); FoodSaveObserver.endWrite(context, true);
            ticket = beginSync(); forceSync(); FoodSaveObserver.barrierCompleted(worker, true, ticket, null);
            assertTrue(session.drain(16).stream().noneMatch(v -> v.result().equals("SYNCED")));
        }
    }
    @Test void lateWriteCannotCrossTheClosedOwnerSession() {
        var old = open(); var context = FoodSaveObserver.beginWrite(worker, pos, snapshot(first));
        old.close();
        try (var fresh = FoodSaveObserver.openForTest(new Object(), root.toAbsolutePath())) {
            assertTrue(fresh.watch(first)); FoodSaveObserver.endWrite(context, true);
            assertEquals(0, fresh.status().writes()); assertTrue(fresh.drain(16).isEmpty());
        }
    }

    @Test void missingCityMetadataCannotCertifyAReceiptThatLoadingWouldReject() {
        try (var session = open()) {
            var invalid = snapshot(first);
            invalid.getList("Entities", 10).getCompound(0).getCompound(ProbeReceipt.TAG).getCompound("metadata").remove("city");
            var context = FoodSaveObserver.beginWrite(worker, pos, invalid); FoodSaveObserver.endWrite(context, true);
            long ticket = beginSync(); forceSync(); FoodSaveObserver.barrierCompleted(worker, true, ticket, null);
            assertTrue(session.drain(16).stream().noneMatch(v -> v.result().equals("SYNCED")));
        }
    }

    @Test void aForceAfterTheSyncFenceCannotRetroactivelyCertifyThatFence() {
        try (var session = open()) {
            write(first, true); long ticket = beginSync(); FoodSaveObserver.storageSynced(storage);
            FoodSaveObserver.regionForced(root.resolve("entities/r.0.0.mca"), true);
            FoodSaveObserver.barrierCompleted(worker, true, ticket, null);
            assertTrue(session.drain(16).stream().noneMatch(v -> v.result().equals("SYNCED")));
        }
    }

    @Test void watchCapacityStopsNewCertificatesRatherThanEvictingOldObligations() {
        try (var session = open()) {
            for (int i = 0; i < 127; i++) assertTrue(session.watch(new ProbeReceipt(new UUID(10, i),
                    new UUID(11, i), 1, new UUID(12, i))));
            assertFalse(session.watch(new ProbeReceipt(new UUID(20, 20), new UUID(21, 21), 1, new UUID(22, 22))));
            assertEquals(128, session.status().watched()); assertEquals("CAPACITY", session.status().lastResult());
            write(first, true); long ticket = beginSync(); forceSync();
            FoodSaveObserver.barrierCompleted(worker, true, ticket, null);
            assertTrue(session.drain(16).isEmpty());
        }
    }

    @Test void identicalCopiedEndpointIdsInTwoMapRootsDoNotShareSaveEvidence() {
        Object workerB = new Object(), storageB = new Object();
        Path a = root.resolve("a"), b = root.resolve("b");
        try (var mapA = FoodSaveObserver.openForTest(new Object(), a.toAbsolutePath());
             var mapB = FoodSaveObserver.openForTest(new Object(), b.toAbsolutePath())) {
            var key = new StorageKey("same-display-name", World.OVERWORLD, "entities");
            FoodSaveObserver.registerForTest(worker, storage, key, a.resolve("entities"));
            FoodSaveObserver.registerForTest(workerB, storageB, key, b.resolve("entities"));
            assertTrue(mapA.watch(first)); assertTrue(mapB.watch(first)); write(first, true);
            long ticket = beginSync(); FoodSaveObserver.regionForced(a.resolve("entities/r.0.0.mca"), true);
            FoodSaveObserver.storageSynced(storage); FoodSaveObserver.barrierCompleted(worker, true, ticket, null);
            assertTrue(mapA.drain(16).stream().anyMatch(v -> v.result().equals("SYNCED")));
            assertEquals(0, mapB.status().writes()); assertTrue(mapB.drain(16).isEmpty());
        }
    }
}
