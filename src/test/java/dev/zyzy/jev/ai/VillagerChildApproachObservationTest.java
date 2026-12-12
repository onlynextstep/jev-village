package dev.zyzy.jev.ai;

import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class VillagerChildApproachObservationTest {
    private static final UUID ENTITY = UUID.randomUUID(), CITY = UUID.randomUUID();
    private static VillagerChildApproachObservation.Candidate candidate(int slot) {
        return new VillagerChildApproachObservation.Candidate(slot, "minecraft:carrot", 64, 16);
    }
    private static VillagerChildApproachObservation observation(List<VillagerChildApproachObservation.Candidate> values) {
        return new VillagerChildApproachObservation(ENTITY, CITY, 0, 20, 20, 512, 2, values);
    }

    @Test void immutableOffersPreserveDistinctSlotsWithIdenticalFoodFacts() {
        var original = new ArrayList<>(List.of(candidate(1), candidate(2)));
        var report = observation(original);
        original.clear();
        assertEquals(2, report.candidates().size());
        assertEquals(1, report.candidates().getFirst().slot());
        assertEquals(2, report.candidates().get(1).slot());
        assertEquals(Set.of(Action.IDLE, Action.APPROACH_CHILD_1, Action.APPROACH_CHILD_2), report.allowedActions());
        assertThrows(UnsupportedOperationException.class, () -> report.candidates().clear());
        assertThrows(UnsupportedOperationException.class, () -> report.allowedActions().clear());
        assertEquals(Action.IDLE, report.currentAction());
    }

    @Test void rejectsEmptyOversizeDuplicateMissingAndReorderedSlots() {
        for (var values : List.of(List.<VillagerChildApproachObservation.Candidate>of(),
                List.of(candidate(1), candidate(2), candidate(3), candidate(4), candidate(4)),
                List.of(candidate(1), candidate(1)), List.of(candidate(2)),
                List.of(candidate(1), candidate(3)), List.of(candidate(2), candidate(1))))
            assertThrows(IllegalArgumentException.class, () -> observation(values));
        assertThrows(IllegalArgumentException.class, () -> observation(null));
        var withNull = new ArrayList<VillagerChildApproachObservation.Candidate>(); withNull.add(null);
        assertThrows(IllegalArgumentException.class, () -> observation(withNull));
    }

    @Test void boundedFoodFactsAllowApproachDistanceWithoutWideningPickupDto() {
        for (int slot : new int[]{0, 5}) assertThrows(IllegalArgumentException.class,
                () -> new VillagerChildApproachObservation.Candidate(slot, "minecraft:carrot", 1, 0));
        for (String item : new String[]{null, "carrot", "minecraft:emerald", "minecraft:carrot\n"})
            assertThrows(IllegalArgumentException.class, () -> new VillagerChildApproachObservation.Candidate(1, item, 1, 0));
        for (int count : new int[]{0, -1, 65}) assertThrows(IllegalArgumentException.class,
                () -> new VillagerChildApproachObservation.Candidate(1, "minecraft:carrot", count, 0));
        for (double distance : new double[]{-0.1, 16.000001, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY})
            assertThrows(IllegalArgumentException.class, () -> new VillagerChildApproachObservation.Candidate(1, "minecraft:carrot", 1, distance));
        assertEquals(1, new VillagerChildApproachObservation.Candidate(1, "minecraft:carrot", 1, 0).count());
        assertEquals(16, candidate(4).distance());
        assertThrows(IllegalArgumentException.class,
                () -> new VillagerChildPickupObservation.Candidate(1, "minecraft:carrot", 64, 16));
    }

    @Test void rejectsDeadNonfiniteAndUnboundedPersonalReports() {
        var values = List.of(candidate(1));
        for (float health : new float[]{0, -1, 21, Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY})
            assertThrows(IllegalArgumentException.class, () -> new VillagerChildApproachObservation(ENTITY, CITY, 0, health, 20, 0, 1, values));
        for (float max : new float[]{0, -1, Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY})
            assertThrows(IllegalArgumentException.class, () -> new VillagerChildApproachObservation(ENTITY, CITY, 0, 1, max, 0, 1, values));
        for (int count : new int[]{-1, 513}) assertThrows(IllegalArgumentException.class,
                () -> new VillagerChildApproachObservation(ENTITY, CITY, 0, 20, 20, count, 1, values));
        for (int need : new int[]{0, -1, 3}) assertThrows(IllegalArgumentException.class,
                () -> new VillagerChildApproachObservation(ENTITY, CITY, 0, 20, 20, 0, need, values));
        assertThrows(IllegalArgumentException.class, () -> new VillagerChildApproachObservation(ENTITY, CITY, -1, 20, 20, 0, 1, values));
        assertThrows(IllegalArgumentException.class, () -> new VillagerChildApproachObservation(null, CITY, 0, 20, 20, 0, 1, values));
        assertThrows(IllegalArgumentException.class, () -> new VillagerChildApproachObservation(ENTITY, null, 0, 20, 20, 0, 1, values));
        assertEquals(0, new VillagerChildApproachObservation(ENTITY, CITY, Long.MAX_VALUE, 1, 20, 0, 1, values).carriedCarrots());
    }

    @Test void slotMappingNeverAcceptsPickupOrOtherActionFamilies() {
        assertEquals(0, VillagerChildApproachObservation.slotForAction(Action.IDLE));
        for (int slot = 1; slot <= 4; slot++) {
            assertEquals(slot, VillagerChildApproachObservation.slotForAction(VillagerChildApproachObservation.actionForSlot(slot)));
            final int actualSlot = slot;
            assertThrows(IllegalArgumentException.class, () -> VillagerChildPickupObservation.slotForAction(
                    VillagerChildApproachObservation.actionForSlot(actualSlot)));
        }
        for (Action action : Action.values()) if (action != Action.IDLE && !action.name().startsWith("APPROACH_CHILD_"))
            assertThrows(IllegalArgumentException.class, () -> VillagerChildApproachObservation.slotForAction(action));
        assertThrows(IllegalArgumentException.class, () -> VillagerChildApproachObservation.slotForAction(null));
        assertThrows(IllegalArgumentException.class, () -> VillagerChildApproachObservation.actionForSlot(0));
        assertThrows(IllegalArgumentException.class, () -> VillagerChildApproachObservation.actionForSlot(5));
    }

    @Test void maximumFourSlotsOfferNavigationOnly() {
        var report = observation(List.of(candidate(1), candidate(2), candidate(3), candidate(4)));
        assertEquals(Set.of(Action.IDLE, Action.APPROACH_CHILD_1, Action.APPROACH_CHILD_2,
                Action.APPROACH_CHILD_3, Action.APPROACH_CHILD_4), report.allowedActions());
        assertFalse(report.allowedActions().contains(Action.FETCH_FOOD));
        assertFalse(report.allowedActions().contains(Action.PICKUP_CHILD_1));
        assertFalse(Action.APPROACH_CHILD_1.tacticalMovement());
    }
}
