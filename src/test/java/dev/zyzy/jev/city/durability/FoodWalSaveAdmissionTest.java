package dev.zyzy.jev.city.durability;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;

/** Real local WAL ACK integrated with the admission core; not Minecraft storage or a gameplay proof. */
class FoodWalSaveAdmissionTest {
    @TempDir Path directory;
    private static <T> T await(CompletionStage<T> stage) throws Exception {
        return stage.toCompletableFuture().get(5, TimeUnit.SECONDS);
    }
    private static void close(FoodTransactionWal wal) throws Exception { wal.close(); await(wal.closed()); }

    @Test void actualSnapshotSubmissionAndBarrierWaitForTheRealForceAck() throws Exception {
        CountDownLatch atForce = new CountDownLatch(1), releaseForce = new CountDownLatch(1);
        Path journal = directory.resolve("map/data/food.wal"), image = directory.resolve("map/snapshot.bin");
        FoodTransactionWal wal = new FoodTransactionWal(journal, new FoodTransactionWal.IoFaults() {
            @Override public void beforeForce(long ordinal) throws IOException {
                if (ordinal != 1) return;
                atForce.countDown();
                try { if (!releaseForce.await(5, TimeUnit.SECONDS)) throw new IOException("test-force-timeout"); }
                catch (InterruptedException failure) { Thread.currentThread().interrupt(); throw new IOException("test-interrupted"); }
            }
        });
        var owner = new OrderedSaveAdmission.Owner(UUID.randomUUID(), "minecraft:overworld", "test-file");
        var gate = new OrderedSaveAdmission(owner, 8, 1024, Runnable::run);
        AtomicInteger submissions = new AtomicInteger(), syncs = new AtomicInteger();
        try {
            await(wal.ready());
            var pending = gate.submit(new OrderedSaveAdmission.Chunk(0, 0), UUID.randomUUID(),
                    OrderedSaveAdmission.Kind.SNAPSHOT, new byte[]{4, 1}, capture -> wal.append(
                            FoodTransactionWal.Event.capture(FoodTransactionWal.Kind.TERMINAL_PREPARE,
                                    capture.transaction(), null, capture.digest().getBytes(java.nio.charset.StandardCharsets.US_ASCII)))
                            .thenApply(frame -> OrderedSaveAdmission.Permit.forForced(capture, frame.sequence())), capture -> {
                        submissions.incrementAndGet();
                        try { Files.write(image, capture.payload()); return CompletableFuture.completedFuture(null); }
                        catch (IOException failure) { return CompletableFuture.failedFuture(failure); }
                    });
            assertTrue(atForce.await(5, TimeUnit.SECONDS));
            var barrier = gate.barrier(() -> { syncs.incrementAndGet(); return CompletableFuture.completedFuture(null); });
            assertEquals(0, submissions.get()); assertEquals(0, syncs.get());
            assertFalse(Files.exists(image)); assertFalse(barrier.toCompletableFuture().isDone());
            // The frame bytes already exist, but no successful force ACK exists yet.
            assertEquals(0, wal.snapshot().sequence());
            releaseForce.countDown(); await(pending.completion()); await(barrier);
            assertEquals(1, submissions.get()); assertEquals(1, syncs.get());
            assertArrayEquals(new byte[]{4, 1}, Files.readAllBytes(image));
            await(gate.closeAsync(() -> CompletableFuture.completedFuture(null)));
        } finally { releaseForce.countDown(); close(wal); }
        FoodTransactionWal reopened = new FoodTransactionWal(journal);
        try { assertEquals(FoodTransactionWal.Kind.TERMINAL_PREPARE, await(reopened.ready()).frames().get(0).event().kind()); }
        finally { close(reopened); }
    }

    @Test void realForceFailureCannotAuthorizeDeletionOrBeWashedByALaterSync() throws Exception {
        Path journal = directory.resolve("failed/data/food.wal");
        FoodTransactionWal wal = new FoodTransactionWal(journal, new FoodTransactionWal.IoFaults() {
            @Override public void beforeForce(long ordinal) throws IOException {
                if (ordinal == 1) throw new IOException("test-force-failed");
            }
        });
        var gate = new OrderedSaveAdmission(new OrderedSaveAdmission.Owner(UUID.randomUUID(),
                "minecraft:overworld", "test-file"), 8, 1024, Runnable::run);
        AtomicInteger deletions = new AtomicInteger(), syncs = new AtomicInteger();
        try {
            await(wal.ready());
            var pending = gate.submit(new OrderedSaveAdmission.Chunk(0, 0), UUID.randomUUID(),
                    OrderedSaveAdmission.Kind.DELETION, new byte[0], capture -> wal.append(
                            FoodTransactionWal.Event.capture(FoodTransactionWal.Kind.TERMINAL_PREPARE,
                                    capture.transaction(), null, new byte[]{1}))
                            .thenApply(frame -> OrderedSaveAdmission.Permit.forForced(capture, frame.sequence())), capture -> {
                        deletions.incrementAndGet(); return CompletableFuture.completedFuture(null);
                    });
            assertThrows(ExecutionException.class, () -> await(pending.completion()));
            assertThrows(ExecutionException.class, () -> await(gate.barrier(() -> {
                syncs.incrementAndGet(); return CompletableFuture.completedFuture(null);
            })));
            assertEquals(0, deletions.get()); assertEquals(0, syncs.get());
            assertEquals(1, gate.status().retainedCaptures()); assertEquals(1, gate.status().poisonedChunks());
        } finally { close(wal); }
    }
}
