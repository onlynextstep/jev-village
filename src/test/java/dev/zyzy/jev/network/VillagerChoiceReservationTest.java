package dev.zyzy.jev.network;

import dev.zyzy.jev.brain.VillagerController.RequestKind;
import dev.zyzy.jev.brain.VillagerController.RequestScope;
import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

/** Actual forced ledger + scheduler + production reservation identity gate.
 * Dispatch-start counts below are callbacks, not HTTP or Minecraft IO evidence. */
class VillagerChoiceReservationTest {
    @TempDir Path directory;

    @Test void approachReservationCannotBecomePickupAfterForcedAck() throws Exception {
        var original=scope(UUID.randomUUID(),9,RequestKind.APPROACH);
        try(var run=new Run(directory.resolve("approach-kind.log"),2)) {
            var selected=run.select();
            try(var delay=run.delayWriter()) {
                var ack=run.ledger.reserve((int)selected.requestId());
                assertFalse(ack.isDone());
                delay.release();
                assertNull(run.dispatchAfterAck(selected,ack,original,
                        scope(original.controllerId(),original.generation(),RequestKind.CHILD)));
            }
            assertEquals(0,run.dispatchStarts);
            assertSpentWithoutUsage(run);
        }
        assertRestartKeepsSpent(directory.resolve("approach-kind.log"),2,1);
    }

    @Test void pickupReservationCannotBecomeApproachAfterForcedAck() throws Exception {
        var original=scope(UUID.randomUUID(),10,RequestKind.CHILD);
        try(var run=new Run(directory.resolve("pickup-kind.log"),2)) {
            var selected=run.select();
            var ack=run.ledger.reserve((int)selected.requestId());
            assertNull(run.dispatchAfterAck(selected,ack,original,
                    scope(original.controllerId(),original.generation(),RequestKind.APPROACH)));
            assertEquals(0,run.dispatchStarts);
            assertSpentWithoutUsage(run);
        }
        assertRestartKeepsSpent(directory.resolve("pickup-kind.log"),2,1);
    }

    @Test void changedKindCannotReplaceChildWithFoodAfterDelayedForcedAck() throws Exception {
        var original = scope(UUID.randomUUID(), 7, RequestKind.CHILD);
        try (var run = new Run(directory.resolve("kind.log"), 2)) {
            var selected = run.select();
            try (var delay = run.delayWriter()) {
                var ack = run.ledger.reserve((int) selected.requestId());
                assertFalse(ack.isDone());
                var current = scope(original.controllerId(), original.generation(), RequestKind.FOOD);
                delay.release();
                assertNull(run.dispatchAfterAck(selected, ack, original, current));
            }
            assertEquals(0, run.dispatchStarts);
            assertEquals(0, run.scheduler.snapshot().inFlight());
            assertSpentWithoutUsage(run);
        }
        assertRestartKeepsSpent(directory.resolve("kind.log"), 2, 1);
    }

    @Test void newGenerationCannotUseOldChildReservationEvenWithSameKind() throws Exception {
        var original = scope(UUID.randomUUID(), 11, RequestKind.CHILD);
        try (var run = new Run(directory.resolve("generation.log"), 2)) {
            var selected = run.select();
            try (var delay = run.delayWriter()) {
                var ack = run.ledger.reserve((int) selected.requestId());
                assertFalse(ack.isDone());
                var current = scope(original.controllerId(), 12, RequestKind.CHILD);
                delay.release();
                assertNull(run.dispatchAfterAck(selected, ack, original, current));
            }
            assertEquals(0, run.dispatchStarts);
            assertSpentWithoutUsage(run);
        }
        assertRestartKeepsSpent(directory.resolve("generation.log"), 2, 1);
    }

    @Test void replacementControllerWithSameEntityAndGenerationCannotUseOriginalAck() throws Exception {
        var original = scope(UUID.randomUUID(), 3, RequestKind.CHILD);
        try (var run = new Run(directory.resolve("replacement.log"), 2)) {
            var selected = run.select();
            try (var delay = run.delayWriter()) {
                var ack = run.ledger.reserve((int) selected.requestId());
                assertFalse(ack.isDone());
                var replacement = scope(UUID.randomUUID(), 3, RequestKind.CHILD);
                delay.release();
                assertNull(run.dispatchAfterAck(selected, ack, original, replacement));
            }
            assertEquals(0, run.dispatchStarts);
            assertSpentWithoutUsage(run);
        }
        assertRestartKeepsSpent(directory.resolve("replacement.log"), 2, 1);
    }

    @Test void stoppedCandidateCannotSendOnLateAckAndReserveIsNotRefunded() throws Exception {
        var original = scope(UUID.randomUUID(), 4, RequestKind.CHILD);
        try (var run = new Run(directory.resolve("stop.log"), 1)) {
            var selected = run.select();
            try (var delay = run.delayWriter()) {
                var ack = run.ledger.reserve((int) selected.requestId());
                assertFalse(ack.isDone());
                run.scheduler.unregister(run.entity);
                delay.release();
                assertNull(run.dispatchAfterAck(selected, ack, original, null));
            }
            assertFalse(JevServerService.reservationScopeCurrent(original, null));
            assertEquals(0, run.dispatchStarts);
            assertSpentWithoutUsage(run);
            run.scheduler.register(run.entity);
            assertTrue(run.scheduler.poll(10 * JevScheduler.SECOND, 200).isEmpty());
        }
        assertRestartKeepsSpent(directory.resolve("stop.log"), 1, 1);
    }

    @Test void unchangedScopeCanDispatchFinalAllowanceOnlyAfterForceAndKeepUsageOnRestart() throws Exception {
        var original = scope(UUID.randomUUID(), 8, RequestKind.CHILD);
        try (var run = new Run(directory.resolve("last.log"), 1)) {
            var selected = run.select();
            assertFalse(run.scheduler.snapshot().enabled()); // budget exhausted, original mode remains valid
            JevScheduler.Dispatch fresh;
            try (var delay = run.delayWriter()) {
                var ack = run.ledger.reserve((int) selected.requestId());
                assertFalse(ack.isDone());
                assertEquals(0, run.dispatchStarts);
                delay.release();
                fresh = run.dispatchAfterAck(selected, ack, original, original);
            }
            assertNotNull(fresh);
            assertEquals(1, run.dispatchStarts);
            assertEquals(2 * JevScheduler.SECOND, fresh.startedNanos());
            assertTrue(run.scheduler.complete(fresh, JevScheduler.Outcome.success(7, 3), 3 * JevScheduler.SECOND));
            await(run.ledger.usage((int) fresh.requestId(), 7, 3));
            assertEquals(1, run.ledger.snapshot().usageKnown());
            assertTrue(run.scheduler.poll(10 * JevScheduler.SECOND, 200).isEmpty());
        }
        try (var reopened = new Run(directory.resolve("last.log"), 1)) {
            assertEquals(1, reopened.ledger.snapshot().total());
            assertEquals(7, reopened.ledger.snapshot().inputTokens());
            assertEquals(3, reopened.ledger.snapshot().outputTokens());
            assertEquals(1, reopened.ledger.snapshot().usageKnown());
            assertTrue(reopened.scheduler.poll(0, 0).isEmpty());
        }
    }

    @Test void mixedControllerKindsCannotReuseAckWhileUnchangedPillagerStillDispatches() throws Exception {
        var villager = scope(UUID.randomUUID(), 1, RequestKind.CHILD);
        RequestScope[] expected = {null, villager, null};
        RequestScope[] current = {villager, null, null};
        for (int i = 0; i < expected.length; i++) {
            Path file = directory.resolve("mixed-" + i + ".log");
            try (var run = new Run(file, 1)) {
                var selected = run.select();
                JevScheduler.Dispatch fresh;
                try (var delay = run.delayWriter()) {
                    var ack = run.ledger.reserve((int) selected.requestId());
                    assertFalse(ack.isDone());
                    assertEquals(0, run.dispatchStarts);
                    delay.release();
                    fresh = run.dispatchAfterAck(selected, ack, expected[i], current[i]);
                }
                if (i < 2) {
                    assertNull(fresh);
                    assertEquals(0, run.dispatchStarts);
                    assertEquals(0, run.scheduler.snapshot().inFlight());
                } else {
                    assertNotNull(fresh);
                    assertEquals(1, run.dispatchStarts);
                    assertTrue(run.scheduler.complete(fresh, JevScheduler.Outcome.success(0, 0), 3 * JevScheduler.SECOND));
                }
                assertSpentWithoutUsage(run);
            }
            assertRestartKeepsSpent(file, 1, 1);
        }
    }

    private static RequestScope scope(UUID controller, long generation, RequestKind kind) {
        return new RequestScope(controller, generation, kind);
    }
    private static <T> T await(CompletableFuture<T> future) throws Exception {
        return future.get(5, TimeUnit.SECONDS);
    }
    private static void assertSpentWithoutUsage(Run run) {
        assertEquals(1, run.ledger.snapshot().total());
        assertEquals(1, run.scheduler.snapshot().total());
        assertEquals(0, run.ledger.snapshot().usageKnown());
        assertEquals(0, run.ledger.snapshot().inputTokens());
        assertEquals(0, run.ledger.snapshot().outputTokens());
    }
    private static void assertRestartKeepsSpent(Path file, int budget, int spent) throws Exception {
        try (var reopened = new Run(file, budget)) {
            assertEquals(spent, reopened.ledger.snapshot().total());
            assertEquals(0, reopened.ledger.snapshot().usageKnown());
            var next = reopened.scheduler.poll(10 * JevScheduler.SECOND, 200);
            if (spent == budget) assertTrue(next.isEmpty());
            else assertEquals(spent + 1, next.orElseThrow().requestId());
        }
    }
    private static final class Run implements AutoCloseable {
        final UUID entity = UUID.randomUUID();
        final ApiRunLedger ledger;
        final JevScheduler scheduler;
        int dispatchStarts;
        Run(Path file, int budget) throws Exception {
            ledger = new ApiRunLedger(file, budget, "reservation-test", true);
            var saved = await(ledger.ready());
            await(ledger.intent(true));
            scheduler = new JevScheduler(saved.runId().toString(), saved.budget(), saved.total(),
                    saved.inputTokens(), saved.outputTokens(), null);
            scheduler.register(entity);
            scheduler.setEnabled(true);
        }
        JevScheduler.Dispatch select() { return scheduler.poll(0, 0).orElseThrow(); }
        WriterDelay delayWriter() throws Exception {
            Field field = ApiRunLedger.class.getDeclaredField("writer"); field.setAccessible(true);
            return new WriterDelay((ThreadPoolExecutor) field.get(ledger));
        }
        JevScheduler.Dispatch dispatchAfterAck(JevScheduler.Dispatch selected,
                CompletableFuture<ApiRunLedger.Snapshot> ack, RequestScope expected, RequestScope current) throws Exception {
            // Same actual production primitives as drainReservations, with a bounded callback instead of transport.
            assertEquals(selected.requestId(), await(ack).total());
            var activated = scheduler.activateReserved(selected, 2 * JevScheduler.SECOND, 40);
            if (activated.isEmpty()) return null;
            var fresh = activated.orElseThrow();
            if (!JevServerService.reservationScopeCurrent(expected, current)) {
                scheduler.cancel(fresh); return null;
            }
            dispatchStarts++;
            return fresh;
        }
        @Override public void close() throws Exception {
            scheduler.close(); ledger.close(); await(ledger.closed());
        }
    }
    private static final class WriterDelay implements AutoCloseable {
        final CountDownLatch release = new CountDownLatch(1);
        WriterDelay(ThreadPoolExecutor writer) throws Exception {
            var entered = new CountDownLatch(1);
            writer.execute(() -> {
                entered.countDown();
                try { release.await(5, TimeUnit.SECONDS); }
                catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
            });
            if (!entered.await(5, TimeUnit.SECONDS)) { release(); fail("ledger writer did not reach delay barrier"); }
        }
        void release() { release.countDown(); }
        @Override public void close() { release(); }
    }
}
