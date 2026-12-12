package dev.zyzy.jev.city.durability;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.CountDownLatch;
import java.io.IOException;
import static org.junit.jupiter.api.Assertions.*;

class FoodTransactionWalTest {
    @TempDir Path directory;
    private static <T> T await(CompletionStage<T> future) throws Exception { return future.toCompletableFuture().get(5, TimeUnit.SECONDS); }
    private static void close(FoodTransactionWal wal) throws Exception { wal.close(); await(wal.closed()); }
    private static FoodTransactionWal.Event event(FoodTransactionWal.Kind kind, UUID tx) {
        return FoodTransactionWal.Event.capture(kind, tx, null, new byte[]{0, 1, 2, (byte)255});
    }
    private static void reject(CompletionStage<?> future) {
        assertThrows(ExecutionException.class, () -> future.toCompletableFuture().get(5, TimeUnit.SECONDS));
    }

    @Test void forcedFramesReopenWithExactIdentityImagesAndChain() throws Exception {
        Path file = directory.resolve("map-a/data/food.wal"); UUID tx = UUID.randomUUID(), journal;
        FoodTransactionWal first = new FoodTransactionWal(file);
        try {
            var loaded = await(first.ready()); journal = loaded.journalId(); assertTrue(loaded.frames().isEmpty());
            var prepared = await(first.append(event(FoodTransactionWal.Kind.PREPARE, tx)));
            var committed = await(first.append(event(FoodTransactionWal.Kind.COMMIT, tx)));
            assertEquals(1, prepared.sequence()); assertEquals(2, committed.sequence());
            assertEquals(prepared.hash(), committed.previousHash());
            assertEquals(committed.hash(), first.snapshot().headHash());
        } finally { close(first); }
        FoodTransactionWal second = new FoodTransactionWal(file);
        try {
            var loaded = await(second.ready()); assertEquals(journal, loaded.journalId());
            assertEquals(2, loaded.frames().size()); assertEquals(tx, loaded.frames().get(1).event().transactionId());
            assertArrayEquals(new byte[]{0, 1, 2, (byte)255}, loaded.frames().get(0).event().payloadBytes());
            assertEquals(3, await(second.append(event(FoodTransactionWal.Kind.APPLIED, tx))).sequence());
            assertThrows(UnsupportedOperationException.class, () -> loaded.frames().clear());
        } finally { close(second); }
    }
    /** Storage roundtrip only: inventory/abandonment legality is checked by the business index tests. */
    @Test void birthAbandonedKindUsesExistingSchemaAndPreservesOldFrameChainOnReopen()throws Exception {
        Path file=directory.resolve("abandoned.wal");UUID birth=UUID.randomUUID(),cancel=UUID.randomUUID();String firstHash,cancelHash;UUID journal;
        FoodTransactionWal first=new FoodTransactionWal(file);
        try {
            journal=await(first.ready()).journalId();
            var original=await(first.append(event(FoodTransactionWal.Kind.BIRTH,birth)));firstHash=original.hash();
            var tombstone=await(first.append(event(FoodTransactionWal.Kind.BIRTH_ABANDONED,cancel)));cancelHash=tombstone.hash();
            assertEquals(firstHash,tombstone.previousHash());assertEquals(2,tombstone.sequence());
        }finally{close(first);}
        byte[] originalBytes=Files.readAllBytes(file);
        FoodTransactionWal second=new FoodTransactionWal(file);
        try {
            var loaded=await(second.ready());assertEquals(journal,loaded.journalId());assertEquals(2,loaded.frames().size());
            assertEquals(FoodTransactionWal.Kind.BIRTH,loaded.frames().getFirst().event().kind());
            assertEquals(FoodTransactionWal.Kind.BIRTH_ABANDONED,loaded.frames().getLast().event().kind());
            assertEquals(cancel,loaded.frames().getLast().event().transactionId());assertEquals(firstHash,loaded.frames().getLast().previousHash());
            assertEquals(cancelHash,second.snapshot().headHash());assertArrayEquals(new byte[]{0,1,2,(byte)255},loaded.frames().getLast().event().payloadBytes());
        }finally{close(second);}
        // Windows enforces the live writer's file lock for independent readers too.
        assertArrayEquals(originalBytes,Files.readAllBytes(file));
    }

    /** Storage compatibility only; this arbitrary payload is deliberately not an owner plan. */
    @Test void cleanupPreparedKindReopensAfterExistingBirthAndAbandonFrames()throws Exception {
        Path file=directory.resolve("cleanup-prepared.wal");UUID cleanup=UUID.randomUUID();String cancelHash,cleanupHash;
        FoodTransactionWal first=new FoodTransactionWal(file);
        try {
            await(first.ready());await(first.append(event(FoodTransactionWal.Kind.BIRTH,UUID.randomUUID())));
            cancelHash=await(first.append(event(FoodTransactionWal.Kind.BIRTH_ABANDONED,UUID.randomUUID()))).hash();
            var prepared=await(first.append(event(FoodTransactionWal.Kind.BIRTH_CLEANUP_PREPARED,cleanup)));
            cleanupHash=prepared.hash();assertEquals(3,prepared.sequence());assertEquals(cancelHash,prepared.previousHash());
        }finally{close(first);}
        byte[] exact=Files.readAllBytes(file);FoodTransactionWal reopened=new FoodTransactionWal(file);
        try {
            var loaded=await(reopened.ready());assertEquals(3,loaded.frames().size());var last=loaded.frames().getLast();
            assertEquals(FoodTransactionWal.Kind.BIRTH_CLEANUP_PREPARED,last.event().kind());
            assertEquals(cleanup,last.event().transactionId());assertEquals(cancelHash,last.previousHash());
            assertEquals(cleanupHash,reopened.snapshot().headHash());assertArrayEquals(new byte[]{0,1,2,(byte)255},last.event().payloadBytes());
        }finally{close(reopened);}
        assertArrayEquals(exact,Files.readAllBytes(file));
    }

    /** Byte storage compatibility only, not a claim that native cancellation was saved. */
    @Test void addressReleaseKindKeepsPriorCleanupFrameOnReopen()throws Exception {
        Path file=directory.resolve("address-release.wal");UUID op=UUID.randomUUID();String cleanupHash,releaseHash;
        FoodTransactionWal first=new FoodTransactionWal(file);
        try {
            await(first.ready());cleanupHash=await(first.append(event(FoodTransactionWal.Kind.BIRTH_CLEANUP_PREPARED,UUID.randomUUID()))).hash();
            var released=await(first.append(event(FoodTransactionWal.Kind.BIRTH_ADDRESS_RELEASED,op)));releaseHash=released.hash();
            assertEquals(cleanupHash,released.previousHash());
        }finally{close(first);}
        byte[] exact=Files.readAllBytes(file);FoodTransactionWal second=new FoodTransactionWal(file);
        try {var loaded=await(second.ready());assertEquals(2,loaded.frames().size());var last=loaded.frames().getLast();
            assertEquals(FoodTransactionWal.Kind.BIRTH_ADDRESS_RELEASED,last.event().kind());assertEquals(op,last.event().transactionId());
            assertEquals(cleanupHash,last.previousHash());assertEquals(releaseHash,second.snapshot().headHash());
        }finally{close(second);}
        assertArrayEquals(exact,Files.readAllBytes(file));
    }

    @Test void partialTailAndChecksumCorruptionArePreservedAndNeverBecomeAnEmptyLog() throws Exception {
        Path file = directory.resolve("partial.wal"); FoodTransactionWal first = new FoodTransactionWal(file);
        try { await(first.ready()); await(first.append(event(FoodTransactionWal.Kind.COMMIT, UUID.randomUUID()))); }
        finally { close(first); }
        byte[] complete = Files.readAllBytes(file);
        for (byte[] damaged : new byte[][]{Arrays.copyOf(complete, complete.length - 4), corrupted(complete)}) {
            Files.write(file, damaged); FoodTransactionWal reopened = new FoodTransactionWal(file);
            try { reject(reopened.ready()); reject(reopened.append(event(FoodTransactionWal.Kind.PREPARE, UUID.randomUUID()))); }
            finally { close(reopened); }
            assertArrayEquals(damaged, Files.readAllBytes(file));
        }
    }
    private static byte[] corrupted(byte[] original) {
        byte[] bytes = original.clone(); bytes[bytes.length - 3] = bytes[bytes.length - 3] == 'a' ? (byte)'b' : (byte)'a'; return bytes;
    }

    @Test void interiorCheckedFramesCannotBeRemovedReorderedOrDuplicated() throws Exception {
        Path file = directory.resolve("chain.wal"); FoodTransactionWal first = new FoodTransactionWal(file);
        try {
            await(first.ready()); UUID tx = UUID.randomUUID();
            await(first.append(event(FoodTransactionWal.Kind.PREPARE, tx)));
            await(first.append(event(FoodTransactionWal.Kind.COMMIT, tx)));
        } finally { close(first); }
        String[] lines = Files.readString(file).split("\n");
        for (String damaged : new String[]{lines[0]+"\n"+lines[2]+"\n", lines[0]+"\n"+lines[2]+"\n"+lines[1]+"\n",
                lines[0]+"\n"+lines[1]+"\n"+lines[1]+"\n"+lines[2]+"\n"}) {
            Files.writeString(file, damaged); FoodTransactionWal reopened = new FoodTransactionWal(file);
            try { reject(reopened.ready()); } finally { close(reopened); }
            assertEquals(damaged, Files.readString(file));
        }
    }

    @Test void completeSuffixRollbackIsOnlyAValidPrefixUntilEndpointWatermarksAreChecked() throws Exception {
        Path file = directory.resolve("prefix.wal"); FoodTransactionWal first = new FoodTransactionWal(file);
        try {
            await(first.ready()); UUID tx = UUID.randomUUID();
            await(first.append(event(FoodTransactionWal.Kind.PREPARE, tx)));
            await(first.append(event(FoodTransactionWal.Kind.COMMIT, tx)));
        } finally { close(first); }
        String[] lines = Files.readString(file).split("\n");
        Files.writeString(file, lines[0]+"\n"+lines[1]+"\n");
        FoodTransactionWal prefix = new FoodTransactionWal(file);
        try {
            assertEquals(1, await(prefix.ready()).frames().size());
            // Storage framing cannot invent a removed suffix. The owner must reject
            // endpoint receipts referring to the now absent COMMIT/sequence 2.
            assertEquals(1, prefix.snapshot().sequence());
        } finally { close(prefix); }
    }

    @Test void concurrentPublishedWatermarksAlwaysMatchOneCompleteForcedFrame() throws Exception {
        Path file = directory.resolve("atomic.wal"); FoodTransactionWal wal = new FoodTransactionWal(file);
        List<FoodTransactionWal.Snapshot> observations = new ArrayList<>();
        try {
            await(wal.ready()); observations.add(wal.snapshot());
            List<CompletableFuture<FoodTransactionWal.Frame>> frames = new ArrayList<>();
            for (int i = 0; i < 120; i++) frames.add(wal.append(event(FoodTransactionWal.Kind.PREPARE, UUID.randomUUID())).toCompletableFuture());
            CompletableFuture<Void> all = CompletableFuture.allOf(frames.toArray(CompletableFuture[]::new));
            while (!all.isDone() && observations.size() < 20_000) {
                observations.add(wal.snapshot()); java.util.concurrent.locks.LockSupport.parkNanos(25_000);
            }
            await(all); observations.add(wal.snapshot());
        } finally { close(wal); }
        String[] lines = Files.readString(file).split("\n");
        long[] boundaries = new long[lines.length]; String[] hashes = new String[lines.length];
        long position = 0;
        for (int i = 0; i < lines.length; i++) {
            position += lines[i].length()+1; boundaries[i] = position;
            hashes[i] = lines[i].substring(lines[i].lastIndexOf('|')+1);
        }
        for (var observed : observations) {
            int ordinal = Math.toIntExact(observed.sequence());
            assertEquals(boundaries[ordinal], observed.bytes());
            assertEquals(hashes[ordinal], observed.headHash());
        }
    }

    @Test void queueFullAndCloseRaceDrainAcceptedFramesWithoutBlockingCallers() throws Exception {
        Path file = directory.resolve("queue.wal"); CountDownLatch started = new CountDownLatch(1), release = new CountDownLatch(1);
        FoodTransactionWal wal = new FoodTransactionWal(file, new FoodTransactionWal.IoFaults() {
            @Override public void beforeAppend(long ordinal) throws IOException {
                if (ordinal == 1) { started.countDown(); pause(release); }
            }
        });
        List<CompletionStage<FoodTransactionWal.Frame>> accepted = new ArrayList<>();
        try {
            await(wal.ready()); accepted.add(wal.append(event(FoodTransactionWal.Kind.PREPARE, UUID.randomUUID())));
            assertTrue(started.await(5, TimeUnit.SECONDS));
            for (int i = 0; i < FoodTransactionWal.QUEUE_CAPACITY; i++)
                accepted.add(wal.append(event(FoodTransactionWal.Kind.PREPARE, UUID.randomUUID())));
            reject(wal.append(event(FoodTransactionWal.Kind.COMMIT, UUID.randomUUID())));
            wal.close(); // Returns while the writer is still held; it cannot wait on disk.
            assertFalse(wal.closed().toCompletableFuture().isDone());
            reject(wal.append(event(FoodTransactionWal.Kind.COMMIT, UUID.randomUUID())));
            release.countDown();
            for (var ack : accepted) await(ack);
            await(wal.closed());
        } finally { release.countDown(); close(wal); }
        FoodTransactionWal reopened = new FoodTransactionWal(file);
        try { assertEquals(FoodTransactionWal.QUEUE_CAPACITY + 1, await(reopened.ready()).frames().size()); }
        finally { close(reopened); }
    }

    @Test void midAppendFailurePoisonsQueuedAcksAndKeepsPartialBytesForRecovery() throws Exception {
        Path file = directory.resolve("mid-write.wal"); CountDownLatch started = new CountDownLatch(1), release = new CountDownLatch(1);
        FoodTransactionWal wal = new FoodTransactionWal(file, new FoodTransactionWal.IoFaults() {
            @Override public void beforeAppend(long ordinal) throws IOException {
                if (ordinal == 1) { started.countDown(); pause(release); }
            }
            @Override public void afterChunk(long ordinal, int written) throws IOException {
                if (ordinal == 1) throw new IOException("test-partial-write");
            }
        });
        long headerBytes;
        try {
            await(wal.ready()); headerBytes = wal.snapshot().bytes();
            var first = wal.append(FoodTransactionWal.Event.capture(FoodTransactionWal.Kind.PREPARE,
                    UUID.randomUUID(), null, new byte[16_384]));
            assertTrue(started.await(5, TimeUnit.SECONDS));
            var second = wal.append(event(FoodTransactionWal.Kind.COMMIT, UUID.randomUUID()));
            release.countDown(); reject(first); reject(second);
            assertEquals("failed", wal.snapshot().status()); assertEquals(0, wal.snapshot().sequence());
            assertEquals(headerBytes, wal.snapshot().bytes());
        } finally { release.countDown(); close(wal); }
        byte[] partial = Files.readAllBytes(file);
        assertTrue(partial.length > headerBytes); assertNotEquals('\n', partial[partial.length-1]);
        FoodTransactionWal reopened = new FoodTransactionWal(file);
        try { reject(reopened.ready()); } finally { close(reopened); }
        assertArrayEquals(partial, Files.readAllBytes(file));
    }

    @Test void forceFailureReportsUnknownAckAndDoesNotDiscardACompleteVisibleFrame() throws Exception {
        Path file = directory.resolve("force-failed.wal"); FoodTransactionWal wal = new FoodTransactionWal(file,
                new FoodTransactionWal.IoFaults() {
                    @Override public void beforeForce(long ordinal) throws IOException {
                        if (ordinal == 1) throw new IOException("test-force-failed");
                    }
                });
        try {
            await(wal.ready()); reject(wal.append(event(FoodTransactionWal.Kind.COMMIT, UUID.randomUUID())));
            assertEquals("failed", wal.snapshot().status()); assertEquals(0, wal.snapshot().sequence());
        } finally { close(wal); }
        // Reopening sees the actual intact bytes, not the caller's missing ACK.
        // Transaction recovery must treat that COMMIT as an obligation, never a refund.
        FoodTransactionWal reopened = new FoodTransactionWal(file);
        try { assertEquals(1, await(reopened.ready()).frames().size()); } finally { close(reopened); }
    }
    private static void pause(CountDownLatch latch) throws IOException {
        try { if (!latch.await(5, TimeUnit.SECONDS)) throw new IOException("test-latch-timeout"); }
        catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); throw new IOException("test-interrupted"); }
    }

    @Test void exclusiveWriterAndIndependentMapsDoNotShareJournalOrRecords() throws Exception {
        Path a = directory.resolve("a/food.wal"), b = directory.resolve("b/food.wal");
        FoodTransactionWal first = new FoodTransactionWal(a), other = new FoodTransactionWal(b);
        FoodTransactionWal occupied = null;
        try {
            UUID firstId = await(first.ready()).journalId(), otherId = await(other.ready()).journalId();
            assertNotEquals(firstId, otherId); occupied = new FoodTransactionWal(a); reject(occupied.ready());
            await(first.append(event(FoodTransactionWal.Kind.PREPARE, UUID.randomUUID())));
            assertEquals(0, other.snapshot().sequence()); assertEquals(1, first.snapshot().sequence());
        } finally { if (occupied != null) close(occupied); close(first); close(other); }
    }

    @Test void immutablePayloadAndByteLimitPreventCallerMutationOrOversizeCapture() {
        byte[] bytes = {1, 2, 3}; UUID tx = UUID.randomUUID();
        var captured = FoodTransactionWal.Event.capture(FoodTransactionWal.Kind.PREPARE, tx, null, bytes);
        bytes[0] = 9; assertArrayEquals(new byte[]{1, 2, 3}, captured.payloadBytes());
        byte[] returned = captured.payloadBytes(); returned[1] = 8;
        assertArrayEquals(new byte[]{1, 2, 3}, captured.payloadBytes());
        assertThrows(IllegalArgumentException.class, () -> FoodTransactionWal.Event.capture(
                FoodTransactionWal.Kind.PREPARE, tx, null, new byte[FoodTransactionWal.MAX_PAYLOAD_BYTES + 1]));
        assertThrows(IllegalArgumentException.class, () -> new FoodTransactionWal.Event(
                FoodTransactionWal.Kind.PREPARE, tx, null, "AQ"));
        assertThrows(IllegalArgumentException.class, () -> eventWithCycle(tx));
    }
    private static FoodTransactionWal.Event eventWithCycle(UUID tx) {
        return FoodTransactionWal.Event.capture(FoodTransactionWal.Kind.TERMINAL_PREPARE, tx, tx, new byte[0]);
    }

    @Test void closeDrainsAlreadyAcceptedFramesAndRejectsNewFramesWithoutRefund() throws Exception {
        Path file = directory.resolve("drain.wal"); FoodTransactionWal wal = new FoodTransactionWal(file);
        await(wal.ready()); var accepted = wal.append(event(FoodTransactionWal.Kind.PREPARE, UUID.randomUUID()));
        wal.close(); reject(wal.append(event(FoodTransactionWal.Kind.COMMIT, UUID.randomUUID())));
        assertEquals(1, await(accepted).sequence()); await(wal.closed());
        FoodTransactionWal reopened = new FoodTransactionWal(file);
        try { assertEquals(1, await(reopened.ready()).frames().size()); } finally { close(reopened); }
    }

    @Test void cancelledAckDoesNotUndoAnAcceptedDurableObligation() throws Exception {
        Path file = directory.resolve("cancel.wal"); FoodTransactionWal wal = new FoodTransactionWal(file);
        await(wal.ready()); var ack = wal.append(event(FoodTransactionWal.Kind.PREPARE, UUID.randomUUID()));
        ack.toCompletableFuture().cancel(false); close(wal);
        FoodTransactionWal reopened = new FoodTransactionWal(file);
        try { assertEquals(1, await(reopened.ready()).frames().size()); } finally { close(reopened); }
    }

    @Test void callersCannotForgeAForceAckByCompletingTheirFutureCopy() throws Exception {
        Path file = directory.resolve("readonly-ack.wal"); CountDownLatch started = new CountDownLatch(1), release = new CountDownLatch(1);
        FoodTransactionWal wal = new FoodTransactionWal(file, new FoodTransactionWal.IoFaults() {
            @Override public void beforeAppend(long ordinal) throws IOException { started.countDown(); pause(release); }
        });
        try {
            await(wal.ready()); var ack = wal.append(event(FoodTransactionWal.Kind.PREPARE, UUID.randomUUID()));
            assertTrue(started.await(5, TimeUnit.SECONDS));
            assertTrue(ack.toCompletableFuture().complete(new FoodTransactionWal.Frame(999, "forged", "forged", null)));
            assertFalse(ack.toCompletableFuture().isDone());
            assertEquals(0, wal.snapshot().sequence());
            release.countDown(); assertEquals(1, await(ack).sequence());
        } finally { release.countDown(); close(wal); }
    }

    @Test void maximumImageFrameRoundTripsBinaryWithoutExceedingFrameBoundary() throws Exception {
        Path file = directory.resolve("max.wal"); byte[] image = new byte[FoodTransactionWal.MAX_PAYLOAD_BYTES];
        Arrays.fill(image, (byte)255); FoodTransactionWal wal = new FoodTransactionWal(file);
        try { await(wal.ready()); await(wal.append(FoodTransactionWal.Event.capture(
                FoodTransactionWal.Kind.PREPARE, UUID.randomUUID(), null, image))); }
        finally { close(wal); }
        assertTrue(Files.readString(file).lines().allMatch(line -> line.length() + 1 <= FoodTransactionWal.MAX_RECORD_BYTES));
        FoodTransactionWal reopened = new FoodTransactionWal(file);
        try { assertArrayEquals(image, await(reopened.ready()).frames().get(0).event().payloadBytes()); }
        finally { close(reopened); }
    }
}
