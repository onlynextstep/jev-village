package dev.zyzy.jev.village;

import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static dev.zyzy.jev.village.VillageChiefService.CityWorkerOrderResult.*;
import static org.junit.jupiter.api.Assertions.*;

class ChiefPublicWorkerConsentTest {
    @Test void remoteProposalWaitsForWorkerInsteadOfAssigningWork() {
        var offers=new AtomicInteger();
        assertEquals(OFFERED,VillageChiefService.cityWorkerOrder(true,
                ()->{offers.incrementAndGet();return true;},
                ()->{fail("DeepSeek may propose work but cannot execute without worker consent");return true;}));
        assertEquals(1,offers.get());
    }

    @Test void failedRemoteProposalCannotFallbackToAdministrativeExecution() {
        var offers=new AtomicInteger();
        assertEquals(REJECTED,VillageChiefService.cityWorkerOrder(true,
                ()->{offers.incrementAndGet();return false;},
                ()->{fail("Busy or invalid worker must not be assigned through the rule path");return true;}));
        assertEquals(1,offers.get());
    }

    @Test void rulePathRetainsExistingAssignmentWithoutRemoteConsentRequest() {
        var assignments=new AtomicInteger();
        assertEquals(ASSIGNED,VillageChiefService.cityWorkerOrder(false,
                ()->{fail("Administrative rule mode must not send worker HTTP requests");return true;},
                ()->{assignments.incrementAndGet();return true;}));
        assertEquals(1,assignments.get());
    }

    @Test void ruleAssignmentFailureStaysRejected() {
        assertEquals(REJECTED,VillageChiefService.cityWorkerOrder(false,
                ()->{fail("Failed administrative assignment must not request a model fallback");return true;},
                ()->false));
    }
}
