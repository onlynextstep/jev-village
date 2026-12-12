package dev.zyzy.jev.city.durability;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static dev.zyzy.jev.city.durability.OrderedSaveAdmission.*;

class OrderedSaveAdmissionTest {
    @Test void prefixSyncIgnoresOtherChunkHeldPermitButWaitsExactTargetAck(){
        var queue=admission(8,100);var held=new CompletableFuture<Permit>();
        var source=queue.submit(a,tx,Kind.DELETION,new byte[0],c->held,OrderedSaveAdmissionTest::written);
        var ack=new CompletableFuture<Void>();var destination=queue.submit(b,tx,Kind.SNAPSHOT,new byte[]{2},OrderedSaveAdmissionTest::permit,c->ack);
        var calls=new AtomicInteger();var prefix=queue.barrierPrefix(destination.capture(),()->{calls.incrementAndGet();return CompletableFuture.completedFuture(null);});
        assertFalse(prefix.toCompletableFuture().isDone());assertEquals(0,calls.get());ack.complete(null);succeeds(prefix);
        assertEquals(1,calls.get());assertFalse(source.completion().toCompletableFuture().isDone());
        var full=queue.barrier(()->CompletableFuture.completedFuture(null));assertFalse(full.toCompletableFuture().isDone());
        held.complete(Permit.forForced(source.capture(),1));succeeds(full);
    }
    @Test void prefixWaitsSameChunkPredecessorAndNotAlreadyCapturedSuccessor(){
        var queue=admission(8,100);var ack=new CompletableFuture<Void>();var held=new CompletableFuture<Permit>();
        var first=queue.submit(a,tx,Kind.SNAPSHOT,new byte[]{1},OrderedSaveAdmissionTest::permit,c->ack);
        var target=queue.submit(a,tx,Kind.SNAPSHOT,new byte[]{2},OrderedSaveAdmissionTest::permit,OrderedSaveAdmissionTest::written);
        var successor=queue.submit(a,tx,Kind.SNAPSHOT,new byte[]{3},c->held,OrderedSaveAdmissionTest::written);
        var calls=new AtomicInteger();var prefix=queue.barrierPrefix(target.capture(),()->{calls.incrementAndGet();return CompletableFuture.completedFuture(null);});
        assertFalse(prefix.toCompletableFuture().isDone());ack.complete(null);succeeds(first.completion());succeeds(prefix);
        assertEquals(1,calls.get());assertFalse(successor.completion().toCompletableFuture().isDone());
        held.complete(Permit.forForced(successor.capture(),1));succeeds(successor.completion());
    }
    @Test void completedCapturePrefixRejectsSameOwnerForeignQueueAndClosedQueue(){
        var queue=admission(8,100);var foreign=admission(8,100);
        var capture=queue.submit(a,tx,Kind.SNAPSHOT,new byte[]{1},OrderedSaveAdmissionTest::permit,OrderedSaveAdmissionTest::written);
        succeeds(capture.completion());assertEquals(0,queue.status().retainedCaptures());
        var calls=new AtomicInteger();java.util.function.Supplier<CompletionStage<Void>> sync=()->{calls.incrementAndGet();return CompletableFuture.completedFuture(null);};
        assertEquals(Failure.INVALID_CAPTURE,fails(foreign.barrierPrefix(capture.capture(),sync)));assertEquals(0,calls.get());
        succeeds(queue.barrierPrefix(capture.capture(),sync));assertEquals(1,calls.get());
        succeeds(queue.closeAsync(()->CompletableFuture.completedFuture(null)));
        assertEquals(Failure.CLOSED,fails(queue.barrierPrefix(capture.capture(),sync)));assertEquals(1,calls.get());
    }
    @Test void prefixSyncFailurePoisonsOwnerAndFailedTargetNeverCallsNativeSync(){
        var queue=admission(8,100);var target=queue.submit(a,tx,Kind.SNAPSHOT,new byte[]{1},OrderedSaveAdmissionTest::permit,OrderedSaveAdmissionTest::written);
        assertEquals(Failure.SYNC_FAILED,fails(queue.barrierPrefix(target.capture(),()->CompletableFuture.failedFuture(new IllegalStateException("private")))));
        assertTrue(queue.status().ownerPoisoned());assertEquals(0,queue.status().pendingBarriers());
        var other=admission(8,100);var failed=other.submit(a,tx,Kind.SNAPSHOT,new byte[]{1},OrderedSaveAdmissionTest::permit,c->CompletableFuture.failedFuture(new IllegalStateException()));
        var calls=new AtomicInteger();assertEquals(Failure.CHUNK_POISONED,fails(other.barrierPrefix(failed.capture(),()->{calls.incrementAndGet();return CompletableFuture.completedFuture(null);})));assertEquals(0,calls.get());
    }
    private final Owner owner = new Owner(new UUID(1, 1), "minecraft:overworld", "entities");
    private final Chunk a = new Chunk(0, 0), b = new Chunk(1, 0);
    private final UUID tx = new UUID(2, 2);
    private OrderedSaveAdmission admission(int capacity, long bytes) {
        return new OrderedSaveAdmission(owner, capacity, bytes, Runnable::run);
    }
    private static CompletableFuture<Permit> permit(Capture capture) {
        return CompletableFuture.completedFuture(Permit.forForced(capture, 1));
    }
    private static CompletableFuture<Void> written(Capture capture) {
        return CompletableFuture.completedFuture(null);
    }
    private static void succeeds(CompletionStage<Void> stage) { stage.toCompletableFuture().join(); }
    private static Failure fails(CompletionStage<Void> stage) {
        CompletionException exception = assertThrows(CompletionException.class, () -> succeeds(stage));
        Throwable cause = exception;
        while (!(cause instanceof AdmissionException)) cause = cause.getCause();
        return ((AdmissionException) cause).failure();
    }

    @Test void heldCaptureIsIncludedInBarrierAndSameChunkCannotOvertake() {
        var queue = admission(8, 100);
        var heldPermit = new CompletableFuture<Permit>();
        var firstWrite = new CompletableFuture<Void>();
        var writes = new ArrayList<Long>();
        var first = queue.submit(a, tx, Kind.SNAPSHOT, new byte[]{1}, c -> heldPermit, c -> {
            writes.add(c.sequence()); return firstWrite;
        });
        var second = queue.submit(a, tx, Kind.SNAPSHOT, new byte[]{2}, OrderedSaveAdmissionTest::permit, c -> {
            writes.add(c.sequence()); return written(c);
        });
        AtomicInteger syncs = new AtomicInteger();
        var barrier = queue.barrier(() -> { syncs.incrementAndGet(); return CompletableFuture.completedFuture(null); });
        assertEquals(List.of(), writes);
        assertFalse(barrier.toCompletableFuture().isDone());
        heldPermit.complete(Permit.forForced(first.capture(), 7));
        assertEquals(List.of(1L), writes);
        assertEquals(0, syncs.get());
        firstWrite.complete(null);
        succeeds(first.completion()); succeeds(second.completion()); succeeds(barrier);
        assertEquals(List.of(1L, 2L), writes);
        assertEquals(1, syncs.get());
        assertEquals(0, queue.status().retainedCaptures());
    }

    @Test void failedCapturePoisonsItsChunkRetainsObligationAndCannotBeWashedBySync() {
        var queue = admission(8, 100);
        var failedWrite = new CompletableFuture<Void>();
        var first = queue.submit(a, tx, Kind.SNAPSHOT, new byte[]{1}, OrderedSaveAdmissionTest::permit, c -> failedWrite);
        AtomicInteger successorCalls = new AtomicInteger(), syncs = new AtomicInteger();
        var second = queue.submit(a, tx, Kind.SNAPSHOT, new byte[]{2}, c -> {
            successorCalls.incrementAndGet(); return permit(c);
        }, OrderedSaveAdmissionTest::written);
        failedWrite.completeExceptionally(new IllegalStateException("secret must not escape"));
        assertEquals(Failure.WRITE_FAILED, fails(first.completion()));
        assertEquals(Failure.PREDECESSOR_FAILED, fails(second.completion()));
        assertEquals(0, successorCalls.get());
        assertEquals(Failure.CHUNK_POISONED, fails(queue.submit(a, tx, Kind.SNAPSHOT, new byte[]{3},
                OrderedSaveAdmissionTest::permit, OrderedSaveAdmissionTest::written).completion()));
        succeeds(queue.submit(b, tx, Kind.SNAPSHOT, new byte[]{4},
                OrderedSaveAdmissionTest::permit, OrderedSaveAdmissionTest::written).completion());
        fails(queue.barrier(() -> { syncs.incrementAndGet(); return CompletableFuture.completedFuture(null); }));
        assertEquals(0, syncs.get());
        assertEquals(2, queue.status().retainedCaptures());
        assertEquals(2, queue.status().retainedBytes());
    }

    @Test void permitBindsOwnerChunkTransactionSequenceKindDigestAndForcedAck() {
        for (int wrong = 0; wrong < 7; wrong++) {
            var queue = admission(8, 100);
            int field = wrong;
            AtomicInteger writes = new AtomicInteger();
            var submission = queue.submit(a, tx, Kind.SNAPSHOT, new byte[]{1}, c -> CompletableFuture.completedFuture(
                    new Permit(field == 0 ? new Owner(new UUID(9, 9), owner.dimension(), owner.storageType()) : owner,
                            field == 1 ? b : a, field == 2 ? new UUID(9, 8) : tx,
                            field == 3 ? c.sequence() + 1 : c.sequence(),
                            field == 4 ? Kind.DELETION : c.kind(), field == 5 ? "other" : c.digest(),
                            field == 6 ? 0 : 1)), c -> { writes.incrementAndGet(); return written(c); });
            assertEquals(Failure.PERMIT_MISMATCH, fails(submission.completion()));
            assertEquals(0, writes.get());
        }
    }

    @Test void immutableBytesAndBoundedCapacityRejectBeforeAuthorization() {
        var queue = admission(1, 2);
        var held = new CompletableFuture<Permit>();
        var writing = new CompletableFuture<Void>();
        byte[] source = {1, 2};
        var submission = queue.submit(a, tx, Kind.SNAPSHOT, source, c -> held, c -> {
            assertArrayEquals(new byte[]{1, 2}, c.payload()); return writing;
        });
        source[0] = 9;
        submission.capture().payload()[1] = 9;
        held.complete(Permit.forForced(submission.capture(), 1));
        AtomicInteger authorization = new AtomicInteger();
        assertEquals(Failure.CAPACITY, fails(queue.submit(b, tx, Kind.SNAPSHOT, new byte[]{3}, c -> {
            authorization.incrementAndGet(); return permit(c);
        }, OrderedSaveAdmissionTest::written).completion()));
        assertEquals(0, authorization.get());
        writing.complete(null);
        succeeds(submission.completion());
        assertEquals(Failure.OWNER_POISONED, fails(queue.submit(b, tx, Kind.SNAPSHOT, new byte[]{3},
                OrderedSaveAdmissionTest::permit, OrderedSaveAdmissionTest::written).completion()));
        assertEquals(0, queue.status().retainedBytes());
        assertEquals(Failure.OWNER_POISONED, fails(queue.barrier(() -> {
            fail("capacity-rejected snapshot must not be forgotten by sync"); return null;
        })));
    }

    @Test void emptyChunkAndDeletionRequireExplicitPermitAndCloseDoesNotCancelHeldWork() {
        var invalidNull = admission(8, 100);
        assertEquals(Failure.INVALID_CAPTURE, fails(invalidNull.submit(a, tx, Kind.SNAPSHOT, null,
                OrderedSaveAdmissionTest::permit, OrderedSaveAdmissionTest::written).completion()));
        assertTrue(invalidNull.status().ownerPoisoned());
        var invalidDeletion = admission(8, 100);
        assertEquals(Failure.INVALID_CAPTURE, fails(invalidDeletion.submit(a, tx, Kind.DELETION, new byte[]{1},
                OrderedSaveAdmissionTest::permit, OrderedSaveAdmissionTest::written).completion()));
        assertTrue(invalidDeletion.status().ownerPoisoned());
        var queue = admission(8, 100);
        var held = new CompletableFuture<Permit>();
        AtomicInteger writes = new AtomicInteger(), syncs = new AtomicInteger();
        var deletion = queue.submit(a, tx, Kind.DELETION, new byte[0], c -> held,
                c -> { assertEquals(Kind.DELETION, c.kind()); writes.incrementAndGet(); return written(c); });
        var close = queue.closeAsync(() -> { syncs.incrementAndGet(); return CompletableFuture.completedFuture(null); });
        assertFalse(close.toCompletableFuture().isDone());
        assertFalse(held.isCancelled());
        assertEquals(Failure.CLOSED, fails(queue.submit(b, tx, Kind.EMPTY_ENTITY_CHUNK, new byte[0],
                OrderedSaveAdmissionTest::permit, OrderedSaveAdmissionTest::written).completion()));
        held.complete(Permit.forForced(deletion.capture(), 5));
        succeeds(close); assertEquals(1, writes.get()); assertEquals(1, syncs.get());
        succeeds(queue.closeAsync(() -> { fail("second close must not issue another sync"); return null; }));
    }

    @Test void nativeSyncFailurePoisonsOwnerEvenAfterWriteFuturesCompleted() {
        var queue = admission(8, 100);
        succeeds(queue.submit(a, tx, Kind.SNAPSHOT, new byte[]{1},
                OrderedSaveAdmissionTest::permit, OrderedSaveAdmissionTest::written).completion());
        assertEquals(Failure.SYNC_FAILED, fails(queue.barrier(() ->
                CompletableFuture.failedFuture(new IllegalStateException("raw storage path")))));
        assertTrue(queue.status().ownerPoisoned());
        assertEquals(Failure.OWNER_POISONED, fails(queue.submit(b, tx, Kind.SNAPSHOT, new byte[]{2},
                OrderedSaveAdmissionTest::permit, OrderedSaveAdmissionTest::written).completion()));
        assertEquals(Failure.OWNER_POISONED, fails(queue.barrier(() -> {
            fail("later force must not erase sync failure"); return null;
        })));
    }

    @Test void completionCallbacksCanReadStatusFromAnotherThreadWithoutMonitorInversion() throws Exception {
        for (boolean failWrite : new boolean[]{false, true}) {
            var queue = admission(8, 100);
            var heldWrite = new CompletableFuture<Void>();
            var submission = queue.submit(a, tx, Kind.SNAPSHOT, new byte[]{1},
                    OrderedSaveAdmissionTest::permit, c -> heldWrite);
            var callbackDone = new CompletableFuture<Void>();
            var statusRead = new AtomicBoolean();
            submission.completion().whenComplete((unused, error) -> {
                var concurrentStatus = new CompletableFuture<Status>();
                Thread reader = new Thread(() -> concurrentStatus.complete(queue.status()), "admission-status-test");
                reader.setDaemon(true);
                reader.start();
                try {
                    concurrentStatus.get(1, TimeUnit.SECONDS);
                    statusRead.set(true);
                } catch (Exception blocked) {
                    // The old synchronized finish held the monitor until this callback returned.
                } finally { callbackDone.complete(null); }
            });
            if (failWrite) heldWrite.completeExceptionally(new IllegalStateException());
            else heldWrite.complete(null);
            callbackDone.get(2, TimeUnit.SECONDS);
            assertTrue(statusRead.get(), "completion callback must not hold the admission monitor");
        }
    }

    @Test void barrierCapacityIsBoundedAndOverlappingSuccessCannotWashOwnerSyncFailure() {
        var bounded = admission(1, 100);
        var authorization = new CompletableFuture<Permit>();
        var held = bounded.submit(a, tx, Kind.SNAPSHOT, new byte[]{1}, c -> authorization,
                OrderedSaveAdmissionTest::written);
        var barrier = bounded.barrier(() -> CompletableFuture.completedFuture(null));
        assertEquals(1, bounded.status().pendingBarriers());
        assertEquals(Failure.CAPACITY, fails(bounded.barrier(() -> {
            fail("capacity rejection must not invoke storage"); return null;
        })));
        var close = bounded.closeAsync(() -> CompletableFuture.completedFuture(null));
        authorization.complete(Permit.forForced(held.capture(), 1));
        succeeds(barrier); succeeds(close);
        assertEquals(0, bounded.status().pendingBarriers());

        var queue = admission(8, 100);
        var firstSync = new CompletableFuture<Void>();
        var secondSync = new CompletableFuture<Void>();
        var first = queue.barrier(() -> firstSync);
        var second = queue.barrier(() -> secondSync);
        firstSync.completeExceptionally(new IllegalStateException("private cause"));
        assertEquals(Failure.SYNC_FAILED, fails(first));
        secondSync.complete(null);
        assertEquals(Failure.OWNER_POISONED, fails(second));
    }
}
