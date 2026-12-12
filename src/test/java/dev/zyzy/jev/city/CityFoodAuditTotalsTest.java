package dev.zyzy.jev.city;

import org.junit.jupiter.api.Test;
import static dev.zyzy.jev.city.CityFoodAuditTotals.Cause.*;
import static org.junit.jupiter.api.Assertions.*;

class CityFoodAuditTotalsTest {
    @Test void observedExpiryAndDestructionSubtractActualItemsSeparatelyFromSeedsAndMeals() {
        var totals = new CityFoodAuditTotals();
        totals.add(NATIVE_PRODUCED, 114); totals.add(JAVA_PRODUCED, 8);
        totals.add(NATIVE_SEEDS, 31); totals.add(JAVA_SEEDS, 3);
        totals.add(GROUND_EXPIRED, 4); totals.add(GROUND_DESTROYED, 2);
        assertEquals(44 + 114 + 8 - 31 - 3 - 4 - 2 - 80, totals.expected(44, 80));
        assertEquals(4, totals.get(GROUND_EXPIRED)); assertEquals(2, totals.get(GROUND_DESTROYED));
        assertTrue(totals.valid());
    }
    @Test void unexplainedResidualDoesNotInventLossAndExcessLossRemainsVisibleAsNegativeExpectation() {
        var totals = new CityFoodAuditTotals();
        assertEquals(5, totals.expected(5, 0));
        assertEquals(0, totals.get(GROUND_EXPIRED)); assertEquals(0, totals.get(GROUND_DESTROYED));
        totals.add(GROUND_DESTROYED, 6);
        assertEquals(-1, totals.expected(5, 0));
    }
    @Test void nativeAndJavaProductionUseActualIndependentSeedAndBreedingDeltas() {
        var totals = new CityFoodAuditTotals();
        totals.add(NATIVE_PRODUCED, 15); totals.add(JAVA_PRODUCED, 4);
        totals.add(NATIVE_SEEDS, 3); totals.add(JAVA_SEEDS, 1);
        totals.add(BREEDING_CARROTS, 12);
        assertEquals(2, totals.expected(1, 2));
        assertTrue(totals.valid());
    }
    @Test void failedPlantIsNotSyntheticConsumptionAndDoesNotEraseActualLossOfSeed() {
        var totals = new CityFoodAuditTotals();
        totals.add(NATIVE_PRODUCED, 4); totals.add(NATIVE_PLANT_FAILED, 1);
        assertEquals(5, totals.expected(1, 0));
        totals.add(NATIVE_SEEDS, 1);
        assertEquals(4, totals.expected(1, 0));
        assertEquals(0, totals.get(NATIVE_PLANTED));
    }
    @Test void fullCounterAndInvalidDeltaPermanentlyInvalidateDiagnosticsWithoutWraparound() {
        var totals = new CityFoodAuditTotals();
        totals.add(NATIVE_PRODUCED, CityFoodAuditTotals.MAX_COUNTER);
        totals.add(NATIVE_PRODUCED, 1);
        assertFalse(totals.valid());
        assertEquals(CityFoodAuditTotals.MAX_COUNTER, totals.get(NATIVE_PRODUCED));
        totals.add(JAVA_SEEDS, -1);
        assertEquals(0, totals.get(JAVA_SEEDS));
    }
    @Test void consumedMealsMustBeMonotonicAndExportedCountersAreImmutable() {
        var totals = new CityFoodAuditTotals();
        totals.add(JAVA_PRODUCED, 4);
        assertThrows(IllegalArgumentException.class, () -> totals.expected(1, -1));
        assertThrows(UnsupportedOperationException.class, () -> totals.counters().put(JAVA_PRODUCED, 9L));
        assertEquals(4, totals.get(JAVA_PRODUCED));
    }
}
