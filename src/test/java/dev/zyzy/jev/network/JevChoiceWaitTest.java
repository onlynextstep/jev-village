package dev.zyzy.jev.network;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class JevChoiceWaitTest {
    private static final long SECOND = 1_000_000_000L;

    @Test void twentyQueuedCandidatesCanEachDispatchAtOnePerSecondWithFreshObservations() {
        List<JevChoiceWait> candidates = new ArrayList<>();
        for (int i = 0; i < 20; i++) candidates.add(new JevChoiceWait(100, 0));
        for (int i = 0; i < 20; i++) {
            long nowTick = 100 + i * 20L;
            long nowNanos = i * SECOND;
            JevChoiceWait candidate = candidates.get(i);
            assertTrue(candidate.beginRemote(nowTick, nowNanos), "candidate " + i);
            assertTrue(candidate.replyFresh(nowTick + 16, nowNanos + 800_000_000L));
        }
        // Candidate 19 waits 380 world ticks, but its actual observation is only 16 ticks old.
    }

    @Test void queuedWallDeadlineIsStrictAndCannotBeExtendedByRepeatedChecks() {
        JevChoiceWait candidate = new JevChoiceWait(100, 12 * SECOND);
        for (int second = 0; second < 30; second++)
            assertTrue(candidate.canDispatch(100, (12 + second) * SECOND));
        assertTrue(candidate.canDispatch(100, 42 * SECOND - 1));
        assertFalse(candidate.beginRemote(100, 42 * SECOND));
        assertFalse(candidate.canDispatch(100, 41 * SECOND));
        assertEquals(JevChoiceWait.Phase.EXPIRED, candidate.phase());
    }

    @Test void pausedTicksDoNotPermitInfiniteQueueOrReplyWait() {
        JevChoiceWait queued = new JevChoiceWait(700, 0);
        assertTrue(queued.canDispatch(700, 29 * SECOND));
        assertTrue(queued.expired(700, 30 * SECOND));

        JevChoiceWait inFlight = new JevChoiceWait(700, 0);
        assertTrue(inFlight.beginRemote(700, 0));
        assertTrue(inFlight.replyFresh(700, 2 * SECOND - 1));
        assertFalse(inFlight.replyFresh(700, 2 * SECOND));
    }

    @Test void acceleratedTicksExpireRepliesEvenIfWallTimeIsShort() {
        JevChoiceWait candidate = new JevChoiceWait(10, 0);
        assertTrue(candidate.beginRemote(900, 19 * SECOND));
        assertTrue(candidate.replyFresh(939, 19 * SECOND + 1));
        assertFalse(candidate.replyFresh(940, 19 * SECOND + 2));
    }

    @Test void repeatedDispatchCannotResetTheInflightDeadline() {
        JevChoiceWait candidate = new JevChoiceWait(10, 0);
        assertTrue(candidate.beginRemote(100, SECOND));
        assertFalse(candidate.beginRemote(139, 2 * SECOND));
        assertFalse(candidate.replyFresh(140, 2 * SECOND));
        assertFalse(candidate.beginRemote(140, 2 * SECOND));
    }

    @Test void cancelledQueueAndCancelledRequestNeverRevive() {
        JevChoiceWait queued = new JevChoiceWait(10, 0);
        queued.cancel();
        queued.cancel();
        assertFalse(queued.canDispatch(10, 0));
        assertFalse(queued.beginRemote(10, SECOND));

        JevChoiceWait inFlight = new JevChoiceWait(10, 0);
        assertTrue(inFlight.beginRemote(20, SECOND));
        inFlight.cancel();
        assertFalse(inFlight.replyFresh(21, SECOND + 1));
        assertFalse(inFlight.beginRemote(21, SECOND + 1));
    }

    @Test void tickOrNanoClockRegressionFailsClosedPermanently() {
        JevChoiceWait tickQueue = new JevChoiceWait(100, SECOND);
        assertFalse(tickQueue.canDispatch(99, SECOND));
        assertFalse(tickQueue.canDispatch(100, SECOND));
        JevChoiceWait nanoQueue = new JevChoiceWait(100, SECOND);
        assertFalse(nanoQueue.canDispatch(100, SECOND - 1));
        assertFalse(nanoQueue.beginRemote(100, SECOND));
        JevChoiceWait request = new JevChoiceWait(100, SECOND);
        assertTrue(request.beginRemote(120, 2 * SECOND));
        assertFalse(request.replyFresh(119, 2 * SECOND + 1));
    }

    @Test void signedNanoWrapDoesNotOverflowTheShortDeadlines() {
        long start = Long.MAX_VALUE - SECOND;
        JevChoiceWait candidate = new JevChoiceWait(100, start);
        long dispatch = start + 19 * SECOND;
        assertTrue(candidate.beginRemote(480, dispatch));
        assertTrue(candidate.replyFresh(519, dispatch + 2 * SECOND - 1));
        assertFalse(candidate.replyFresh(519, dispatch + 2 * SECOND));

        JevChoiceWait queue = new JevChoiceWait(100, start);
        assertTrue(queue.canDispatch(100, start + 30 * SECOND - 1));
        assertFalse(queue.canDispatch(100, start + 30 * SECOND));
    }

    @Test void tickOverflowAndUnboundedNanoIntervalsCannotProduceFreshness() {
        JevChoiceWait ticks = new JevChoiceWait(Long.MAX_VALUE - 10, 0);
        assertTrue(ticks.beginRemote(Long.MAX_VALUE - 5, 0));
        assertFalse(ticks.replyFresh(Long.MIN_VALUE + 1, SECOND));

        JevChoiceWait nanos = new JevChoiceWait(0, 0);
        assertFalse(nanos.canDispatch(0, Long.MIN_VALUE));
        assertFalse(nanos.canDispatch(0, 0));
        assertThrows(IllegalArgumentException.class, () -> new JevChoiceWait(-1, 0));
    }
}
