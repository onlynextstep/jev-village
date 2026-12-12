package dev.zyzy.jev.network;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.CRC32;
import static org.junit.jupiter.api.Assertions.*;

class ApiRunLedgerTest {
    @TempDir Path directory;
    private static <T> T await(CompletableFuture<T> future) throws Exception { return future.get(5, TimeUnit.SECONDS); }
    private static void reject(CompletableFuture<?> future) {
        assertThrows(ExecutionException.class, () -> future.get(5, TimeUnit.SECONDS));
    }
    private static void close(ApiRunLedger ledger) throws Exception { ledger.close(); await(ledger.closed()); }
    private ApiRunLedger open(Path path, int budget, boolean initial) { return new ApiRunLedger(path, budget, "jev", initial); }

    @Test void localDefaultIsOnlyWrittenForNewWorlds() throws Exception {
        Path path = directory.resolve("world/jev.log");
        var first = ApiRunLedger.localByDefault(path, 0, "jev");
        try {
            var initial = await(first.ready());
            assertTrue(initial.intentKnown());
            assertFalse(initial.remoteRequired());
            assertEquals(0, initial.total());
            await(first.intent(true));
        } finally { close(first); }
        byte[] before = Files.readAllBytes(path);
        var reopened = ApiRunLedger.localByDefault(path, 0, "jev");
        try {
            assertTrue(await(reopened.ready()).remoteRequired());
        } finally { close(reopened); }
        assertArrayEquals(before, Files.readAllBytes(path));
    }

    private static String checked(String payload) {
        CRC32 crc = new CRC32(); crc.update(payload.getBytes(StandardCharsets.US_ASCII));
        return payload + "|" + String.format(java.util.Locale.ROOT, "%08x", crc.getValue()) + "\n";
    }
    @Test void unlimitedUsagePassesFormer512LimitAndNormallyReopensWithoutReset() throws Exception {
        Path file=directory.resolve("unlimited.log");var ledger=open(file,0,true);java.util.UUID run;
        try {
            run=await(ledger.ready()).runId();await(ledger.intent(true));
            for(int i=1;i<=513;i++)await(ledger.reserve(i));
            assertFalse(ledger.snapshot().exhausted());assertTrue(ledger.snapshot().remaining()>513);
            await(ledger.usage(513,12,3));await(ledger.usage(1,5,2));
        } finally {close(ledger);}
        var reopened=open(file,0,true);
        try {
            var saved=await(reopened.ready());assertEquals(run,saved.runId());assertEquals(0,saved.budget());
            assertEquals(513,saved.total());assertEquals(2,saved.usageKnown());assertEquals(17,saved.inputTokens());assertEquals(5,saved.outputTokens());
            reject(reopened.usage(513,99,99));assertEquals(514,await(reopened.reserve(514)).total());
        } finally {close(reopened);}
        Path finite=directory.resolve("finite.log");var old=open(finite,2,true);
        try{await(old.ready());await(old.intent(true));await(old.reserve(1));}finally{close(old);}
        byte[] before=Files.readAllBytes(finite);var mismatch=open(finite,0,true);
        try{reject(mismatch.ready());assertEquals("ledger-budget-expansion",mismatch.error());}finally{close(mismatch);}
        assertArrayEquals(before,Files.readAllBytes(finite),"unlimited defaults cannot rewrite an archived finite run");
    }

    @Test void forcedReceiptsReopenTheSameRunIntentBudgetAndKnownTokens() throws Exception {
        Path file = directory.resolve("map-a/jev.log");
        ApiRunLedger first = open(file, 3, true);
        ApiRunLedger.Snapshot original;
        try {
            original = await(first.ready());
            assertTrue(original.remoteRequired()); assertFalse(original.intentKnown());
            reject(first.reserve(1));
            assertTrue(await(first.intent(true)).intentKnown());
            var reserved = await(first.reserve(1));
            assertEquals(1, reserved.total()); assertEquals(0, reserved.usageKnown());
            var used = await(first.usage(1, 501, 36));
            assertEquals(501, used.inputTokens()); assertEquals(36, used.outputTokens());
            assertEquals(1, used.usageKnown());
        } finally { close(first); }
        assertTrue(Files.readString(file).contains("|RESERVE|1|"));
        // A contrary environment default is not allowed to rewrite stored intent.
        ApiRunLedger reopened = open(file, 3, false);
        try {
            var state = await(reopened.ready());
            assertEquals(original.runId(), state.runId()); assertEquals(3, state.budget());
            assertEquals(1, state.total()); assertEquals(501, state.inputTokens()); assertEquals(36, state.outputTokens());
            assertTrue(state.remoteRequired()); assertTrue(state.intentKnown());
            assertEquals("none", state.disabledReason()); assertEquals("none", reopened.error());
            assertEquals("ready", reopened.status());
        } finally { close(reopened); }
    }

    @Test void unknownUsageRemainsSpentAcrossRestartAndThereIsNoRefundOrImplicitExpansion() throws Exception {
        Path file = directory.resolve("unknown.log");
        ApiRunLedger first = open(file, 2, false);
        java.util.UUID run;
        try {
            run = await(first.ready()).runId();
            await(first.intent(true)); await(first.reserve(1));
        } finally { close(first); }
        byte[] original = Files.readAllBytes(file);
        ApiRunLedger expanded = open(file, 3, true);
        try { reject(expanded.ready()); assertEquals("failed", expanded.status()); }
        finally { close(expanded); }
        assertArrayEquals(original, Files.readAllBytes(file));
        ApiRunLedger smaller = open(file, 1, false);
        try {
            reject(smaller.ready());
            assertEquals("ledger-budget-mismatch", smaller.error());
            reject(smaller.reserve(2));
        } finally { close(smaller); }
        assertArrayEquals(original, Files.readAllBytes(file));
        ApiRunLedger unchanged = open(file, 2, false);
        try {
            var snapshot = await(unchanged.ready());
            assertEquals(run, snapshot.runId()); assertEquals(2, snapshot.budget());
            assertEquals(1, snapshot.total()); assertEquals(0, snapshot.usageKnown());
            assertEquals(0, snapshot.inputTokens()); assertEquals(0, snapshot.outputTokens());
            reject(unchanged.reserve(1));
            assertEquals(2, await(unchanged.reserve(2)).total());
            reject(unchanged.reserve(3));
        } finally { close(unchanged); }
    }

    @Test void persistentLocalIntentRequiresExplicitAcknowledgementAndCannotReserve() throws Exception {
        Path file = directory.resolve("intent.log");
        ApiRunLedger ledger = open(file, 1, false);
        try {
            assertFalse(await(ledger.ready()).intentKnown());
            reject(ledger.reserve(1));
            var local = await(ledger.intent(false));
            assertFalse(local.remoteRequired()); assertTrue(local.intentKnown());
            reject(ledger.reserve(1));
        } finally { close(ledger); }
        ledger = open(file, 1, true);
        try {
            var saved = await(ledger.ready());
            assertTrue(saved.intentKnown()); assertFalse(saved.remoteRequired());
            reject(ledger.reserve(1));
            await(ledger.intent(true)); assertEquals(1, await(ledger.reserve(1)).total());
        } finally { close(ledger); }
    }

    @Test void duplicateUsageAndUnreservedUsageCannotDoubleCountOrModifyTheFile() throws Exception {
        Path file = directory.resolve("usage.log");
        ApiRunLedger ledger = open(file, 2, true);
        try {
            await(ledger.ready()); await(ledger.intent(true)); await(ledger.reserve(1));
            await(ledger.usage(1, 12, 3));
        } finally { close(ledger); }
        byte[] valid = Files.readAllBytes(file);
        ledger = open(file, 2, true);
        try {
            await(ledger.ready());
            reject(ledger.usage(1, 99, 99)); reject(ledger.usage(2, 99, 99));
            reject(ledger.usage(0, 0, 0)); reject(ledger.usage(1, -1, 0));
            assertEquals(12, ledger.snapshot().inputTokens()); assertEquals(3, ledger.snapshot().outputTokens());
            assertEquals(1, ledger.snapshot().usageKnown());
        } finally { close(ledger); }
        assertArrayEquals(valid, Files.readAllBytes(file));
        ledger = open(file, 2, true);
        try { await(ledger.ready()); reject(ledger.usage(1, 12, 3)); assertEquals(1, ledger.snapshot().usageKnown()); }
        finally { close(ledger); }
    }

    @Test void missingNewlineEmptyExistingFileAndChecksumDamageFailClosedWithoutRepair() throws Exception {
        Path file = directory.resolve("damaged.log");
        ApiRunLedger ledger = open(file, 1, true);
        try { await(ledger.ready()); await(ledger.intent(true)); await(ledger.reserve(1)); }
        finally { close(ledger); }
        byte[] complete = Files.readAllBytes(file);
        byte[][] damaged = { java.util.Arrays.copyOf(complete, complete.length - 1), new byte[0], complete.clone() };
        damaged[2][0] = '9';
        for (byte[] corruption : damaged) {
            Files.write(file, corruption);
            ApiRunLedger broken = open(file, 1, true);
            try { reject(broken.ready()); reject(broken.reserve(1)); assertNotEquals("none", broken.error()); }
            finally { close(broken); }
            assertArrayEquals(corruption, Files.readAllBytes(file));
        }
    }

    @Test void validChecksumDoesNotPermitSequenceForgeryDuplicateUsageOrUnknownSchema() throws Exception {
        Path file = directory.resolve("strict.log");
        ApiRunLedger ledger = open(file, 2, true);
        try { await(ledger.ready()); await(ledger.intent(true)); await(ledger.reserve(1)); await(ledger.usage(1, 3, 4)); }
        finally { close(ledger); }
        String valid = Files.readString(file);
        String header = valid.substring(0, valid.indexOf('\n'));
        String payload = header.substring(0, header.lastIndexOf('|')).replace("|HEADER|1|", "|HEADER|9|");
        for (String damaged : new String[]{valid + checked("9|INTENT|0"),
                valid + checked("4|USAGE|1|3|4"), valid + checked("4|REFUND|1"),
                checked(payload) + valid.substring(valid.indexOf('\n') + 1)}) {
            Files.writeString(file, damaged);
            ApiRunLedger broken = open(file, 2, true);
            try { reject(broken.ready()); }
            finally { close(broken); }
            assertEquals(damaged, Files.readString(file));
        }
    }

    @Test void secondOwnerCannotAcquireTheSameFileAndClosedFutureProvesHandleRelease() throws Exception {
        Path file = directory.resolve("exclusive.log");
        ApiRunLedger owner = open(file, 2, true);
        ApiRunLedger.Snapshot original = await(owner.ready());
        ApiRunLedger contender = open(file, 2, true);
        try { reject(contender.ready()); assertEquals("ledger-lock-occupied", contender.error()); }
        finally { close(contender); }
        await(owner.intent(true)); await(owner.reserve(1)); close(owner);
        ApiRunLedger replacement = open(file, 2, false);
        try { assertEquals(original.runId(), await(replacement.ready()).runId()); assertEquals(1, replacement.snapshot().total()); }
        finally { close(replacement); }
    }

    @Test void disableReasonsAreRestrictedPersistedAndCannotBeUndoneByIntent() throws Exception {
        Path file = directory.resolve("disabled.log");
        ApiRunLedger ledger = open(file, 2, true);
        try {
            await(ledger.ready()); await(ledger.intent(true)); await(ledger.reserve(1));
            reject(ledger.disable("arbitrary-response-body"));
            assertEquals("AUTHENTICATION", await(ledger.disable("AUTHENTICATION")).disabledReason());
            await(ledger.intent(false)); await(ledger.intent(true)); reject(ledger.reserve(2));
            // A legitimate in-flight response can still report tokens after transport disable.
            assertEquals(1, await(ledger.usage(1, 9, 2)).usageKnown());
        } finally { close(ledger); }
        ledger = open(file, 2, true);
        try {
            var state = await(ledger.ready()); assertEquals("AUTHENTICATION", state.disabledReason());
            reject(ledger.reserve(2)); assertEquals(1, state.total());
        } finally { close(ledger); }
    }

    @Test void tokenOverflowCannotAppendAnUnreplayableReceiptOrRefundTheReservedRequest() throws Exception {
        Path file = directory.resolve("overflow.log");
        ApiRunLedger ledger = open(file, 2, true);
        try {
            await(ledger.ready()); await(ledger.intent(true)); await(ledger.reserve(1));
            await(ledger.usage(1, Long.MAX_VALUE, 0)); await(ledger.reserve(2));
        } finally { close(ledger); }
        byte[] valid = Files.readAllBytes(file);
        ledger = open(file, 2, true);
        try {
            await(ledger.ready());
            reject(ledger.usage(2, 1, 0));
            assertEquals(2, ledger.snapshot().total()); assertEquals(1, ledger.snapshot().usageKnown());
        } finally { close(ledger); }
        assertArrayEquals(valid, Files.readAllBytes(file));
        ledger = open(file, 2, true);
        try { var state = await(ledger.ready()); assertEquals(Long.MAX_VALUE, state.inputTokens()); assertEquals(2, state.total()); }
        finally { close(ledger); }
    }

    @Test void queueIsBoundedAndStopDrainsAcceptedReceiptsWhileTheServiceGatePreventsHttp() throws Exception {
        Path file = directory.resolve("stopping.log");
        ApiRunLedger ledger = open(file, 2, true);
        await(ledger.ready()); await(ledger.intent(true));
        // Deterministic scheduler barrier: no fake disk implementation or simulated force acknowledgement.
        var field = ApiRunLedger.class.getDeclaredField("writer"); field.setAccessible(true);
        var writer = (ThreadPoolExecutor)field.get(ledger);
        CountDownLatch entered = new CountDownLatch(1), release = new CountDownLatch(1);
        writer.execute(() -> {
            entered.countDown();
            try { release.await(); } catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
        });
        assertTrue(entered.await(5, TimeUnit.SECONDS));
        AtomicInteger httpCalls = new AtomicInteger();
        var serviceClosed = new java.util.concurrent.atomic.AtomicBoolean();
        var pending = ledger.reserve(1);
        var http = pending.thenRun(() -> { if (!serviceClosed.get()) httpCalls.incrementAndGet(); });
        var queued = new java.util.ArrayList<CompletableFuture<ApiRunLedger.Snapshot>>();
        for (int i = 1; i < ApiRunLedger.QUEUE_CAPACITY; i++) queued.add(ledger.intent((i & 1) == 0));
        reject(ledger.intent(false));
        try {
            serviceClosed.set(true);
            assertTimeoutPreemptively(Duration.ofSeconds(1), ledger::close);
            assertFalse(ledger.closed().isDone());
            reject(ledger.reserve(2));
        } finally { release.countDown(); }
        assertEquals(1, await(pending).total()); await(http);
        for (var future : queued) await(future);
        await(ledger.closed()); assertEquals(0, httpCalls.get());
        assertTrue(Files.readString(file).contains("|RESERVE|1|"));
        ApiRunLedger reopened = open(file, 2, false);
        try { assertEquals(1, await(reopened.ready()).total()); }
        finally { close(reopened); }
    }

    @Test void stopPersistsQueuedUsageDisableAndIntentBeforeReleasingHandles() throws Exception {
        Path file = directory.resolve("drain.log");
        ApiRunLedger ledger = open(file, 2, true);
        await(ledger.ready()); await(ledger.intent(true)); await(ledger.reserve(1));
        var field = ApiRunLedger.class.getDeclaredField("writer"); field.setAccessible(true);
        var writer = (ThreadPoolExecutor)field.get(ledger);
        CountDownLatch entered = new CountDownLatch(1), release = new CountDownLatch(1);
        writer.execute(() -> {
            entered.countDown();
            try { release.await(); } catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
        });
        assertTrue(entered.await(5, TimeUnit.SECONDS));
        var usage = ledger.usage(1, 501, 36);
        var disable = ledger.disable("CONFIGURATION");
        var intent = ledger.intent(false);
        try { ledger.close(); reject(ledger.intent(true)); }
        finally { release.countDown(); }
        await(usage); await(disable); await(intent); await(ledger.closed());
        ApiRunLedger reopened = open(file, 2, true);
        try {
            var state = await(reopened.ready());
            assertEquals(1, state.total()); assertEquals(1, state.usageKnown());
            assertEquals(501, state.inputTokens()); assertEquals(36, state.outputTokens());
            assertEquals("CONFIGURATION", state.disabledReason()); assertFalse(state.remoteRequired());
        } finally { close(reopened); }
    }

    @Test void oversizedFileAndWrongProviderCannotBecomeNewRuns() throws Exception {
        Path file = directory.resolve("oversized.log");
        Files.write(file, new byte[ApiRunLedger.MAX_BYTES + 1]);
        ApiRunLedger ledger = open(file, 2, true);
        try { reject(ledger.ready()); assertEquals("ledger-file-capacity", ledger.error()); }
        finally { close(ledger); }
        assertEquals(ApiRunLedger.MAX_BYTES + 1, Files.size(file));
        Path other = directory.resolve("provider.log");
        ledger = open(other, 2, true);
        try { await(ledger.ready()); } finally { close(ledger); }
        byte[] original = Files.readAllBytes(other);
        var wrong = new ApiRunLedger(other, 2, "deepseek", true);
        try { reject(wrong.ready()); } finally { close(wrong); }
        assertArrayEquals(original, Files.readAllBytes(other));
    }

    @Test void separateSavePathsHaveIndependentExclusiveRunsWithoutCrossSaveState() throws Exception {
        ApiRunLedger a = open(directory.resolve("world-a/jev.log"), 1, true);
        ApiRunLedger b = open(directory.resolve("world-b/jev.log"), 1, true);
        try {
            var first = await(a.ready()); var second = await(b.ready());
            assertNotEquals(first.runId(), second.runId());
            await(a.intent(true)); await(a.reserve(1));
            assertEquals(0, b.snapshot().total()); assertFalse(b.snapshot().intentKnown());
        } finally { close(a); close(b); }
    }
}
