package dev.zyzy.jev.city;

import org.junit.jupiter.api.Test;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import dev.zyzy.jev.city.CityFoodReportBook.*;

class CityFoodReportBookTest {
    private final Scope scope = new Scope(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "boundary-v1");
    private final UUID resident = UUID.randomUUID();
    private final Site crop = new Site(1, 70, 2), barrel = new Site(3, 70, 4);

    @Test void partialKnowledgeAllowsOnlyAKnownLocalWorkerWithoutInventingTheCityThreshold() {
        var partial = new CityFoodDemand(1, 2, 0, 3, 0, false);
        assertEquals(Basis.LOCAL_WORKER, CityFoodReportBook.farmBasis(partial, false, false, true));
        assertNull(CityFoodReportBook.farmBasis(partial, true, false, false));
        assertFalse(partial.nextReplenishing(false));
        assertNull(CityFoodReportBook.farmBasis(null, true, true, true));
    }

    @Test void anIssuedCityPermitCannotDowngradeWhenItsCompleteEvidenceIsLost() {
        var complete = new CityFoodDemand(2, 0, 0, 0, 1, true);
        var partial = new CityFoodDemand(1, 1, 0, 0, 1, false);
        var permit = new Permit(scope, resident, crop, barrel, 0, 900);
        assertEquals(Basis.COMPLETE_CITY, permit.basis());
        assertTrue(permit.knowledgeValid(complete, false, true, true));
        assertFalse(permit.knowledgeValid(partial, true, true, true));
        assertFalse(permit.knowledgeValid(complete, true, false, true));
        assertFalse(permit.knowledgeValid(complete, true, true, false));
        assertFalse(permit.knowledgeValid(null, true, true, true));
    }

    @Test void completeKnowledgeKeepsTwoDayFourDayHysteresisAndRequiresAllSources() {
        var belowWarning = new CityFoodDemand(2,0,3,0,0,true);
        var between = new CityFoodDemand(2,0,6,0,0,true);
        var atTarget = new CityFoodDemand(2,0,8,0,0,true);
        assertEquals(Basis.COMPLETE_CITY, CityFoodReportBook.farmBasis(belowWarning,false,true,true));
        assertNull(CityFoodReportBook.farmBasis(belowWarning,true,false,true));
        assertNull(CityFoodReportBook.farmBasis(belowWarning,true,true,false));
        assertNull(CityFoodReportBook.farmBasis(between,false,true,true));
        assertEquals(Basis.COMPLETE_CITY, CityFoodReportBook.farmBasis(between,true,true,true));
        assertNull(CityFoodReportBook.farmBasis(atTarget,true,true,true));
    }

    @Test void localEvidenceSurvivesDistantUnknownAndLaterFullStockButNeverReopensAClosedPermit() {
        var partial = new CityFoodDemand(1, 2, 0, 0, 1, false);
        var stocked = new CityFoodDemand(3, 0, 20, 0, 0, true);
        var permit = new Permit(scope, resident, crop, barrel, 10, 910, 0, Basis.LOCAL_WORKER);
        assertTrue(permit.knowledgeValid(partial, false, false, true));
        assertTrue(permit.knowledgeValid(stocked, false, true, true));
        assertFalse(permit.knowledgeValid(partial, true, true, false));
        assertFalse(permit.matches(new Scope(scope.city(),scope.leader(),UUID.randomUUID(),scope.boundary()),
                resident,crop,barrel,10));
        assertFalse(permit.matches(scope,resident,new Site(9,70,2),barrel,10));
        assertFalse(permit.matches(scope,resident,crop,barrel,910));
        assertFalse(permit.consume(scope, UUID.randomUUID(), crop, barrel, 10));
        assertTrue(permit.matches(scope,resident,crop,barrel,10));
        assertTrue(permit.consume(scope,resident,crop,barrel,10));
        assertFalse(permit.knowledgeValid(partial,false,false,true));
        assertFalse(permit.consume(scope,resident,crop,barrel,11));
        var revoked = new Permit(scope,resident,crop,barrel,10,910,0,Basis.LOCAL_WORKER);
        revoked.revoke();
        assertFalse(revoked.knowledgeValid(partial,false,false,true));
    }

    private Report report(Scope scope, UUID source, long observed, long received, long expires,
                          boolean adult, int carrots, boolean pending) {
        return new Report(scope, source, observed, received, expires, adult, carrots, pending, 5, 70, 6);
    }
    private Report report(long observed) {
        return report(scope, resident, observed, observed, observed + 1200, true, 4, false);
    }

    @Test void delayedDeliveryAndReadsNeverExtendTheOriginalObservationDeadline() {
        var book = new CityFoodReportBook(scope);
        Report original = report(scope, resident, 10, 100, 1210, true, 4, true);
        assertTrue(book.accept(original, 100, Set.of(resident)));
        assertNull(book.latest(resident, 99));
        assertSame(original, book.latest(resident, 1209));
        assertNull(book.latest(resident, 1210));
        assertNull(book.latest(resident, Long.MAX_VALUE));
        assertEquals(1, book.size()); assertEquals(1, book.revision());
        assertFalse(book.accept(report(scope, resident, 10, 1200, 2400, true, 4, true), 1200, Set.of(resident)));
        assertEquals(1, book.revision());
    }

    @Test void rejectsUnknownSourceWrongScopeAndEveryInvalidClockBoundaryWithoutMutation() {
        var book = new CityFoodReportBook(scope);
        Scope[] wrongScopes = {
                new Scope(UUID.randomUUID(), scope.leader(), scope.world(), scope.boundary()),
                new Scope(scope.city(), UUID.randomUUID(), scope.world(), scope.boundary()),
                new Scope(scope.city(), scope.leader(), UUID.randomUUID(), scope.boundary()),
                new Scope(scope.city(), scope.leader(), scope.world(), "boundary-v2")};
        for (Scope wrong : wrongScopes)
            assertFalse(book.accept(report(wrong, resident, 0, 0, 1200, true, 4, false), 0, Set.of(resident)));
        assertFalse(book.accept(report(0), 0, Set.of()));
        Report[] invalid = {
                report(scope, resident, -1, 0, 1199, true, 4, false),
                report(scope, resident, 1, 1, 1201, true, 4, false),
                report(scope, resident, 0, 1, 1200, true, 4, false),
                report(scope, resident, 1, 0, 1201, true, 4, false),
                report(scope, resident, 0, 0, 1201, true, 4, false),
                report(scope, resident, Long.MAX_VALUE, Long.MAX_VALUE, 1199, true, 4, false)};
        for (Report value : invalid) assertFalse(book.accept(value, 0, Set.of(resident)));
        assertFalse(book.accept(report(0), 1200, Set.of(resident)));
        assertFalse(book.accept(report(0), -1, Set.of(resident)));
        assertFalse(book.accept(null, 0, Set.of(resident)));
        assertEquals(0, book.size()); assertEquals(0, book.revision());
    }

    @Test void validatesInventoryBoundsAndDoesNotAllowAnInfantPendingMeal() {
        var book = new CityFoodReportBook(scope);
        for (int count : new int[]{-1, 513})
            assertFalse(book.accept(report(scope, resident, 0, 0, 1200, true, count, false), 0, Set.of(resident)));
        assertFalse(book.accept(report(scope, resident, 0, 0, 1200, false, 0, true), 0, Set.of(resident)));
        assertTrue(book.accept(report(scope, resident, 0, 0, 1200, false, 0, false), 0, Set.of(resident)));
        assertTrue(book.accept(report(scope, resident, 1, 1, 1201, true, 512, true), 1, Set.of(resident)));
        assertEquals(512, book.latest(resident, 1).consumableCarrots());
    }

    @Test void newerReportReplacesTheSourceWhileDuplicateAndOutOfOrderMessagesAreRejected() {
        var book = new CityFoodReportBook(scope);
        assertTrue(book.accept(report(20), 20, Set.of(resident)));
        assertFalse(book.accept(report(19), 20, Set.of(resident)));
        assertFalse(book.accept(report(scope, resident, 20, 21, 1220, true, 0, true), 21, Set.of(resident)));
        assertEquals(1, book.revision()); assertEquals(4, book.latest(resident, 21).consumableCarrots());
        assertTrue(book.accept(report(21), 21, Set.of(resident)));
        assertEquals(2, book.revision()); assertEquals(1, book.size());
        book.discard(UUID.randomUUID()); assertEquals(2, book.revision());
        book.discard(resident); assertEquals(3, book.revision()); assertEquals(0, book.size());
        assertNull(book.latest(resident, 21));
    }

    @Test void capacityDoesNotEvictAnotherSourceEvenIfItsReportHasExpired() {
        var book = new CityFoodReportBook(scope);
        Set<UUID> members = new HashSet<>();
        for (int i = 0; i < 128; i++) members.add(new UUID(0, i));
        for (UUID id : members)
            assertTrue(book.accept(report(scope, id, 0, 0, 1200, true, 0, false), 0, members));
        UUID extra = new UUID(0, 128); members.add(extra);
        assertFalse(book.accept(report(scope, extra, 1200, 1200, 2400, true, 0, false), 1200, members));
        UUID first = new UUID(0, 0);
        assertTrue(book.accept(report(scope, first, 1200, 1200, 2400, true, 5, false), 1200, members));
        assertEquals(128, book.size()); assertEquals(129, book.revision());
        assertNull(book.latest(extra, 1200));
        book.discard(new UUID(0, 1));
        assertTrue(book.accept(report(scope, extra, 1200, 1200, 2400, true, 0, false), 1200, members));
        assertEquals(128, book.size());
    }

    @Test void membershipInputIsNotRetainedAndReportsAreImmutableValues() {
        var book = new CityFoodReportBook(scope);
        Set<UUID> members = new HashSet<>(Set.of(resident));
        Report value = report(0);
        assertTrue(book.accept(value, 0, members));
        members.clear();
        assertSame(value, book.latest(resident, 1));
        assertSame(scope, book.scope()); assertEquals(5, value.x());
        assertFalse(book.accept(report(1), 1, members));
        assertEquals(value, book.latest(resident, 1));
    }

    @Test void permitsAreBoundToScopeActorAssetsAndTheirInclusiveIssueExclusiveExpiryWindow() {
        var permit = new Permit(scope, resident, crop, barrel, 10, 910);
        assertFalse(permit.matches(scope, resident, crop, barrel, 9));
        assertTrue(permit.matches(scope, resident, crop, barrel, 10));
        assertTrue(permit.matches(scope, resident, crop, barrel, 909));
        assertFalse(permit.matches(scope, resident, crop, barrel, 910));
        assertFalse(permit.matches(new Scope(scope.city(), scope.leader(), UUID.randomUUID(), scope.boundary()), resident, crop, barrel, 11));
        assertFalse(permit.matches(scope, UUID.randomUUID(), crop, barrel, 11));
        assertFalse(permit.matches(scope, resident, new Site(1, 71, 2), barrel, 11));
        assertFalse(permit.matches(scope, resident, crop, new Site(3, 70, 5), 11));
        assertEquals(910, permit.expiresTick());
        assertNotEquals(permit.id(), new Permit(scope, resident, crop, barrel, 10, 910).id());
    }

    @Test void failedConsumptionDoesNotConsumeButMatchingConsumptionCannotBeReplayed() {
        var permit = new Permit(scope, resident, crop, barrel, 0, 900);
        assertFalse(permit.consume(scope, UUID.randomUUID(), crop, barrel, 1));
        assertTrue(permit.matches(scope, resident, crop, barrel, 1));
        assertTrue(permit.consume(scope, resident, crop, barrel, 1));
        assertFalse(permit.consume(scope, resident, crop, barrel, 1));
        assertFalse(permit.matches(scope, resident, crop, barrel, 2));
    }

    @Test void revocationAndDeadlineValidationCannotProduceReusableOrOverflowingPermits() {
        var permit = new Permit(scope, resident, crop, barrel, 0, 1);
        permit.revoke(); permit.revoke();
        assertFalse(permit.consume(scope, resident, crop, barrel, 0));
        assertThrows(IllegalArgumentException.class, () -> new Permit(scope, resident, crop, barrel, -1, 1));
        assertThrows(IllegalArgumentException.class, () -> new Permit(scope, resident, crop, barrel, 1, 1));
        assertThrows(IllegalArgumentException.class, () -> new Permit(scope, resident, crop, barrel, 0, 901));
        assertThrows(IllegalArgumentException.class, () -> new Permit(scope, resident, crop, barrel, Long.MAX_VALUE - 1, Long.MAX_VALUE));
    }
}
