package dev.zyzy.jev.network;

import org.junit.jupiter.api.Test;
import java.util.*;
import static dev.zyzy.jev.network.JevScheduler.*;
import static org.junit.jupiter.api.Assertions.*;

class JevSchedulerTest {
    @Test void durableRestartKeepsLastSpentAllowanceAndKnownUsage() {
        var s = new JevScheduler("same-map-run", 2, 1, 501, 36, null);
        s.register(UUID.randomUUID()); s.setEnabled(true);
        var selected = s.poll(0, 0).orElseThrow();
        assertEquals(2, selected.requestId());
        var fresh = s.activateReserved(selected, 10 * SECOND, 200).orElseThrow();
        assertEquals(10 * SECOND, fresh.startedNanos());
        assertEquals(2, s.snapshot().total());
        assertTrue(s.complete(fresh, Outcome.success(3, 1), 11 * SECOND));
        assertEquals(504, s.snapshot().inputTokens());
        assertTrue(s.poll(12 * SECOND, 240).isEmpty());
        var reopened = new JevScheduler("same-map-run", 2, 2, 504, 37, null);
        reopened.register(UUID.randomUUID()); reopened.setEnabled(true);
        assertTrue(reopened.poll(20 * SECOND, 400).isEmpty());
    }

    @Test void cancelledOrModeChangedReservationCannotActivateFromLateDurableAck() {
        var s = new JevScheduler("persist", 2);
        var id = UUID.randomUUID(); s.register(id); s.setEnabled(true);
        var cancelled = s.poll(0, 0).orElseThrow(); s.cancel(cancelled);
        assertTrue(s.activateReserved(cancelled, SECOND, 20).isEmpty());
        var switched = s.poll(SECOND, 20).orElseThrow(); s.setEnabled(false); s.setEnabled(true);
        assertTrue(s.activateReserved(switched, 2 * SECOND, 40).isEmpty());
        assertEquals(2, s.snapshot().total());
    }

    @Test void restoredAuthDisableCannotBeClearedByModeOrNewInstance() {
        var s = new JevScheduler("persist", 2, 1, 0, 0, Failure.AUTHENTICATION);
        s.register(UUID.randomUUID()); s.setEnabled(true);
        assertTrue(s.poll(0, 0).isEmpty());
        assertEquals(Failure.AUTHENTICATION, s.snapshot().disabledReason());
    }
    private final UUID a = UUID.randomUUID(), b = UUID.randomUUID(), c = UUID.randomUUID();
    private JevScheduler scheduler(int budget) {
        JevScheduler scheduler = new JevScheduler("test-run", budget);
        scheduler.register(a); scheduler.register(b); scheduler.register(c);
        scheduler.setEnabled(true);
        return scheduler;
    }

    @Test void fairRoundRobinGlobalPacingAndBoundedConcurrency() {
        JevScheduler s = scheduler(40);
        Dispatch first = s.poll(0, 0).orElseThrow();
        assertEquals(a, first.entityId());
        assertTrue(s.poll(SECOND - 1, 20).isEmpty());
        Dispatch second = s.poll(SECOND, 20).orElseThrow();
        assertEquals(b, second.entityId());
        assertTrue(s.poll(2 * SECOND, 40).isEmpty());
        assertTrue(s.acceptsReservations(), "Pacing and occupied slots are temporary");
        assertTrue(s.complete(first, Outcome.success(10, 2), 2 * SECOND));
        assertEquals(c, s.poll(2 * SECOND, 40).orElseThrow().entityId());
        assertEquals(2, s.snapshot().inFlight());
        assertEquals(10, s.snapshot().inputTokens());
    }

    @Test void entityCooldownAndSingleFlightRemainAcrossUnregister() {
        JevScheduler s = scheduler(40); s.unregister(b); s.unregister(c);
        Dispatch first = s.poll(0, 10).orElseThrow();
        assertTrue(s.poll(SECOND, 30).isEmpty());
        s.complete(first, Outcome.success(0, 0), SECOND);
        s.unregister(a); s.register(a);
        assertTrue(s.poll(2 * SECOND, 29).isEmpty());
        assertTrue(s.poll(2 * SECOND, 30).isPresent());
    }

    @Test void budgetNeverRefundsOrResetsAndLastResponseCanFinish() {
        JevScheduler s = scheduler(2);
        Dispatch first = s.poll(0, 0).orElseThrow();
        s.cancel(first);
        s.setEnabled(false); s.setEnabled(true);
        assertTrue(s.acceptsReservations());
        Dispatch last = s.poll(SECOND, 20).orElseThrow();
        assertFalse(s.acceptsReservations());
        last = s.activateReserved(last, SECOND, 20).orElseThrow();
        assertFalse(s.snapshot().enabled());
        assertTrue(s.complete(last, Outcome.success(8, 1), SECOND));
        s.setEnabled(false); s.setEnabled(true);
        assertTrue(s.poll(2 * SECOND, 40).isEmpty());
        assertEquals(2, s.snapshot().total());
        assertEquals(1, s.snapshot().failed());
        assertEquals(1, s.snapshot().succeeded());
    }

    @Test void modeSwitchInvalidatesEvenFinalPaidRequestAndCountsLateUsageOnlyOnce() {
        JevScheduler s = scheduler(1);
        Dispatch first = s.poll(0, 0).orElseThrow();
        s.setEnabled(false);
        assertFalse(s.complete(first, Outcome.success(100, 10), SECOND));
        assertFalse(s.complete(first, Outcome.success(100, 10), SECOND));
        assertEquals(100, s.snapshot().inputTokens());
        assertEquals(1, s.snapshot().late());
        assertEquals(0, s.snapshot().inFlight());
        assertEquals(1, s.snapshot().cancelled());
    }

    @Test void threeFailuresOpenCircuitThenExactlyOneProbe() {
        JevScheduler s = scheduler(40);
        long now = 0;
        for (int i = 0; i < 3; i++) {
            Dispatch d = s.poll(now, i * 40L).orElseThrow();
            s.complete(d, Outcome.failure(Failure.NETWORK, 0), now);
            now = s.snapshot().blockedUntilNanos();
        }
        assertTrue(s.snapshot().probeRequired());
        assertTrue(s.poll(now - 1, 200).isEmpty());
        Dispatch probe = s.poll(now, 200).orElseThrow();
        assertTrue(probe.probe());
        assertTrue(s.poll(now + SECOND, 220).isEmpty());
        s.complete(probe, Outcome.success(1, 1), now + SECOND);
        assertFalse(s.snapshot().probeRequired());
        assertTrue(s.poll(now + SECOND, 220).isPresent());
    }

    @Test void retryAfterSurvivesModeToggleAndUsesFreshDispatch() {
        JevScheduler s = scheduler(40);
        Dispatch d = s.poll(0, 0).orElseThrow();
        s.complete(d, Outcome.failure(Failure.RATE_LIMIT, 90 * SECOND), 0);
        s.setEnabled(false); s.setEnabled(true);
        assertTrue(s.poll(89 * SECOND, 2000).isEmpty());
        Dispatch fresh = s.poll(90 * SECOND, 2020).orElseThrow();
        assertNotEquals(d.requestId(), fresh.requestId());
        assertEquals(b, fresh.entityId());
    }

    @Test void authenticationAndConfigurationCannotBeReenabledByToggle() {
        for (Failure failure : List.of(Failure.AUTHENTICATION, Failure.CONFIGURATION)) {
            JevScheduler s = scheduler(40);
            Dispatch d = s.poll(0, 0).orElseThrow();
            s.complete(d, Outcome.failure(failure, 0), 0);
            s.setEnabled(true);
            assertEquals(failure, s.snapshot().disabledReason());
            assertFalse(s.acceptsReservations());
            assertTrue(s.poll(100 * SECOND, 2000).isEmpty());
        }
    }

    @Test void outOfOrderSuccessCannotShortenRetryAfterFromAnotherRequest() {
        JevScheduler s = scheduler(40);
        Dispatch first = s.poll(0, 0).orElseThrow();
        Dispatch second = s.poll(SECOND, 20).orElseThrow();
        s.complete(first, Outcome.failure(Failure.RATE_LIMIT, 60 * SECOND), 2 * SECOND);
        s.complete(second, Outcome.success(10, 1), 3 * SECOND);
        assertTrue(s.poll(61 * SECOND, 1220).isEmpty());
        assertTrue(s.poll(62 * SECOND, 1240).isPresent());
    }

    @Test void outOfOrderSuccessCannotShortenNetworkBackoff() {
        JevScheduler s = scheduler(40);
        Dispatch first = s.poll(0, 0).orElseThrow();
        Dispatch second = s.poll(SECOND, 20).orElseThrow();
        s.complete(first, Outcome.failure(Failure.NETWORK, 0), 2 * SECOND);
        s.complete(second, Outcome.success(0, 0), 2 * SECOND + 1);
        assertTrue(s.poll(3 * SECOND - 1, 60).isEmpty());
        assertTrue(s.poll(3 * SECOND, 60).isPresent());
    }

    @Test void unregisterAndCloseDiscardCallbacksAndPreserveCounters() {
        JevScheduler s = scheduler(40);
        Dispatch first = s.poll(0, 0).orElseThrow();
        s.unregister(first.entityId());
        assertFalse(s.complete(first, Outcome.success(1, 2), SECOND));
        Dispatch second = s.poll(SECOND, 20).orElseThrow();
        s.close();
        assertFalse(s.complete(second, Outcome.success(3, 4), 2 * SECOND));
        s.setEnabled(true); s.register(a);
        assertTrue(s.poll(3 * SECOND, 60).isEmpty());
        assertEquals(2, s.snapshot().cancelled());
        assertEquals(4, s.snapshot().inputTokens());
        assertEquals(6, s.snapshot().outputTokens());
    }

    @Test void permanentFailureStopsAllInflight() {
        JevScheduler s = scheduler(40);
        Dispatch first = s.poll(0, 0).orElseThrow();
        Dispatch second = s.poll(SECOND, 20).orElseThrow();
        s.complete(first, Outcome.failure(Failure.AUTHENTICATION, 0), SECOND);
        assertFalse(s.complete(second, Outcome.success(7, 3), 2 * SECOND));
        assertEquals(0, s.snapshot().inFlight());
        assertEquals(2, s.snapshot().failed());
        assertEquals(1, s.snapshot().late());
    }

    @Test void failedProbeReopensForThirtySeconds() {
        JevScheduler s = scheduler(40);
        long now = 0;
        for (int i = 0; i < 3; i++) {
            Dispatch d = s.poll(now, i * 40L).orElseThrow();
            s.complete(d, Outcome.failure(Failure.TIMEOUT, 0), now);
            now = s.snapshot().blockedUntilNanos();
        }
        Dispatch probe = s.poll(now, 200).orElseThrow();
        s.complete(probe, Outcome.failure(Failure.SERVER, 0), now);
        assertTrue(s.poll(now + 29 * SECOND, 800).isEmpty());
        assertTrue(s.poll(now + 30 * SECOND, 820).orElseThrow().probe());
    }

    @Test void signedMonotonicClockIsSupported() {
        JevScheduler s = scheduler(40);
        long now = -100 * SECOND;
        Dispatch d = s.poll(now, 0).orElseThrow();
        s.complete(d, Outcome.failure(Failure.OVERLOADED, 2 * SECOND), now);
        assertTrue(s.poll(now + SECOND, 20).isEmpty());
        assertTrue(s.poll(now + 2 * SECOND, 40).isPresent());
    }

    @Test void invalidBudgetsAndCountersRejected() {
        assertThrows(IllegalArgumentException.class, () -> new JevScheduler("run", 513));
        assertThrows(IllegalArgumentException.class, () -> new JevScheduler("run", -1));
        assertThrows(IllegalArgumentException.class, () -> new JevScheduler("", 40));
        assertThrows(IllegalArgumentException.class, () -> Outcome.success(-1, 0));
    }

    @Test void twentyWaitingCandidatesDispatchOnceEachWithoutDuplicateRegistrationPriority() {
        var scheduler = new JevScheduler("cohort", 20);
        var candidates = new ArrayList<UUID>();
        var waits = new HashMap<UUID, JevChoiceWait>();
        for (int i = 0; i < 20; i++) {
            var id = new UUID(0, i + 1);
            candidates.add(id);
            waits.put(id, new JevChoiceWait(0, 0));
            scheduler.register(id);
        }
        scheduler.setEnabled(true);
        var seen = new HashSet<UUID>();
        var active = new LinkedHashMap<UUID, Dispatch>();
        int peak = 0;
        for (long now = 0; now <= 21 * SECOND; now += SECOND / 5) {
            long tick = now / (SECOND / 20);
            for (var entry : new ArrayList<>(active.entrySet())) {
                if (now - entry.getValue().startedNanos() >= 18 * SECOND / 10) {
                    assertTrue(waits.get(entry.getKey()).replyFresh(tick, now));
                    assertTrue(scheduler.complete(entry.getValue(), Outcome.success(1, 1), now));
                    scheduler.unregister(entry.getKey());
                    active.remove(entry.getKey());
                }
            }
            // Repeated registration of the head must not move it in front of the tail.
            scheduler.register(candidates.get(0));
            var polled = scheduler.poll(now, tick);
            if (polled.isEmpty()) continue;
            var selected = polled.orElseThrow();
            assertEquals(candidates.get(seen.size()), selected.entityId());
            assertTrue(seen.add(selected.entityId()));
            assertTrue(waits.get(selected.entityId()).beginRemote(tick, now));
            var fresh = scheduler.activateReserved(selected, now, tick).orElseThrow();
            active.put(selected.entityId(), fresh);
            peak = Math.max(peak, scheduler.snapshot().inFlight());
            assertTrue(scheduler.snapshot().inFlight() <= 2);
        }
        assertEquals(2, peak);
        assertEquals(20, seen.size());
        assertEquals(20, scheduler.snapshot().total());
        assertEquals(20, scheduler.snapshot().succeeded());
        assertEquals(0, scheduler.snapshot().inFlight());
    }

    @Test void largeSavedBudgetAllowsOnlyItsLastUnspentAuthorization() {
        var scheduler = new JevScheduler("large-map", 512, 511, 900, 90, null);
        scheduler.register(a);
        scheduler.setEnabled(true);
        var selected = scheduler.poll(0, 0).orElseThrow();
        assertEquals(512, selected.requestId());
        var fresh = scheduler.activateReserved(selected, SECOND, 20).orElseThrow();
        assertTrue(scheduler.complete(fresh, Outcome.success(20, 2), 2 * SECOND));
        scheduler.close();
        var reopened = new JevScheduler("large-map", 512, 512, 920, 92, null);
        reopened.register(a);
        reopened.setEnabled(true);
        assertTrue(reopened.poll(3 * SECOND, 60).isEmpty());
        assertEquals(512, reopened.snapshot().total());
        assertThrows(IllegalArgumentException.class, () -> new JevScheduler("old-map", 40, 41, 0, 0, null));
    }

    @Test void unlimitedRunsPassTheOldCapAndRestoreCountAndTokensWithoutRetainingCompletedRequests() {
        var scheduler = new JevScheduler("unlimited-map", 0, 512, 900, 90, null);
        scheduler.register(a); scheduler.setEnabled(true);
        for (int i = 0; i < 600; i++) {
            var request = scheduler.poll(i * SECOND, i * 20L).orElseThrow();
            assertEquals(513 + i, request.requestId());
            assertTrue(scheduler.complete(request, Outcome.success(2, 1), i * SECOND));
            assertFalse(scheduler.complete(request, Outcome.success(2, 1), i * SECOND));
            assertEquals(0, scheduler.retainedReceipts());
        }
        var saved = scheduler.snapshot();
        assertTrue(saved.unlimited()); assertFalse(saved.exhausted()); assertTrue(saved.enabled());
        assertEquals(1112, saved.total()); assertEquals(2100, saved.inputTokens()); assertEquals(690, saved.outputTokens());
        var reopened = new JevScheduler(saved.runId(), saved.budget(), saved.total(), saved.inputTokens(), saved.outputTokens(), null);
        reopened.register(a); reopened.setEnabled(true);
        assertEquals(1113, reopened.poll(700 * SECOND, 14000).orElseThrow().requestId());
        assertEquals(2100, reopened.snapshot().inputTokens());
    }

    @Test void unlimitedStillHonorsPacingConcurrencyAndPermanentAuthenticationFailure() {
        var scheduler = scheduler(0);
        var first = scheduler.poll(0, 0).orElseThrow();
        assertTrue(scheduler.poll(SECOND - 1, 20).isEmpty());
        var second = scheduler.poll(SECOND, 20).orElseThrow();
        assertTrue(scheduler.poll(2 * SECOND, 40).isEmpty());
        assertTrue(scheduler.complete(first, Outcome.failure(Failure.AUTHENTICATION, 0), 2 * SECOND));
        scheduler.setEnabled(true);
        assertTrue(scheduler.poll(100 * SECOND, 2000).isEmpty());
        assertFalse(scheduler.complete(second, Outcome.success(7, 3), 101 * SECOND));
        assertEquals(7, scheduler.snapshot().inputTokens()); assertEquals(1, scheduler.snapshot().late());
        assertEquals(0, scheduler.retainedReceipts());
    }

    @Test void unsentCancellationDropsOnlyItsReceiptWhileSentCancellationAcceptsLateUsageOnce() {
        var scheduler = scheduler(0);
        var unsent = scheduler.poll(0, 0).orElseThrow();
        scheduler.cancelUnsent(unsent);
        assertEquals(1, scheduler.snapshot().total()); assertEquals(0, scheduler.retainedReceipts());
        assertTrue(scheduler.activateReserved(unsent, SECOND, 20).isEmpty());
        var selected = scheduler.poll(SECOND, 20).orElseThrow();
        var sent = scheduler.activateReserved(selected, SECOND, 20).orElseThrow();
        scheduler.cancel(sent);
        assertEquals(1, scheduler.retainedReceipts());
        assertFalse(scheduler.complete(sent, Outcome.success(13, 4), 2 * SECOND));
        assertFalse(scheduler.complete(sent, Outcome.success(13, 4), 3 * SECOND));
        assertEquals(2, scheduler.snapshot().total()); assertEquals(13, scheduler.snapshot().inputTokens());
        assertEquals(4, scheduler.snapshot().outputTokens()); assertEquals(1, scheduler.snapshot().late());
        assertEquals(0, scheduler.retainedReceipts());
    }
}
