package dev.zyzy.jev.city;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CityChiefPlanClockTest {
    @Test void localCompletionQueuesFutureWorkWithSuccessAndFailureDebounce() {
        assertEquals(120,CityChiefPlanClock.completed(100,1300,true));
        assertEquals(300,CityChiefPlanClock.completed(100,1300,false));
        assertEquals(110,CityChiefPlanClock.completed(100,110,false));
    }

    @Test void repeatedLocalWorkCannotSpendAnotherRemoteAttemptBeforeItsOriginalDeadline() {
        var clock=new CityChiefPlanClock();clock.requestStarted(10);
        for(long tick=11;tick<30;tick++) {
            assertFalse(clock.remoteDue(tick));
            assertEquals(30,clock.afterDispatch(tick,true));
        }
        assertTrue(clock.remoteDue(30));clock.requestStarted(30);
        assertFalse(clock.remoteDue(49));assertTrue(clock.remoteDue(50));
    }

    @Test void ruleModeAndExhaustedBudgetNeverScheduleIntoAPastRemoteDeadline() {
        var clock=new CityChiefPlanClock();clock.requestStarted(0);
        assertEquals(1300,clock.afterDispatch(100,false));
        assertEquals(2500,clock.afterDispatch(1300,false));
        assertEquals(2500,clock.afterDispatch(1300,true));
    }

    @Test void attemptDeadlineIsRetainedAcrossLocalFallbackAndModeAvailabilityChanges() {
        var clock=new CityChiefPlanClock();clock.requestStarted(40);
        // HTTP failure/WAIT/cancellation never calls a refund method; local and
        // temporarily unavailable modes cannot move the recorded attempt boundary.
        clock.afterDispatch(60,false);clock.afterDispatch(100,true);
        assertEquals(60,clock.nextRemoteTick());assertFalse(clock.remoteDue(59));
    }

    @Test void overflowCannotTurnFutureCooldownIntoAnImmediateRemoteRetry() {
        var clock=new CityChiefPlanClock();clock.requestStarted(Long.MAX_VALUE-10);
        assertEquals(Long.MAX_VALUE,clock.nextRemoteTick());
        assertEquals(Long.MAX_VALUE,CityChiefPlanClock.completed(Long.MAX_VALUE-10,Long.MAX_VALUE,true));
        assertFalse(clock.remoteDue(Long.MAX_VALUE-1));
    }
}
