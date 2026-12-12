package dev.zyzy.jev.city;

import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;
import static org.junit.jupiter.api.Assertions.*;

class CityFarmRotationTest {
    private final List<UUID> workers = IntStream.range(0, 12).mapToObj(i -> new UUID(0, i + 1)).toList();
    private final List<Long> plots = IntStream.range(0, 32).mapToObj(i -> (long)i).toList();
    private CityFarmRotation rotation() {
        var rotation = new CityFarmRotation(); rotation.bind(new UUID(0, 100), 0); return rotation;
    }

    @Test void denseFarmHasDistinctWorkersAndPlotsInsteadOfOneWorkerEightTimes() {
        var batch = rotation().capture(workers.subList(0, 4), plots, List.of(0L), c -> true);
        assertEquals(4, batch.size());
        assertEquals(4, batch.stream().map(CityFarmRotation.Choice::worker).distinct().count());
        assertEquals(4, batch.stream().map(CityFarmRotation.Choice::plot).distinct().count());
    }

    @Test void successfulNonzeroChoiceUpdatesOnlyTheSelectedWorkersTurn() {
        var rotation = rotation();
        var cohort=workers.subList(0,3);var fields=List.of(0L,1L,2L);
        var first = rotation.capture(cohort, fields, List.of(0L), c -> true);
        var selected = first.get(1); rotation.accepted(selected.worker(), selected.plot());
        var next = rotation.capture(cohort, fields, List.of(0L), c -> true);
        assertEquals(selected.worker(),next.getLast().worker());
        assertNotEquals(selected.worker(),next.getFirst().worker());
    }

    @Test void unreachablePrefixAndLateBarrelEventuallyYieldAValidCandidateWithoutAcceptance() {
        var rotation = rotation(); var calls = new AtomicInteger(); boolean found = false;
        for (int i = 0; i < 20; i++) {
            calls.set(0);
            var batch = rotation.capture(workers, plots, List.of(1L, 2L, 3L), c -> {
                calls.incrementAndGet(); return c.worker().equals(workers.getLast()) && c.plot() == 31 && c.barrel() == 3;
            });
            assertTrue(calls.get() <= CityFarmRotation.MAX_CHECKS);
            if (!batch.isEmpty()) { found = true; break; }
        }
        assertTrue(found, "WAIT/rejection must not discard the continuation past the unreachable prefix");
    }

    @Test void maximumRegistryPopulationNeverExceedsThePerCaptureCheckBudget() {
        var population = IntStream.range(0, 128).mapToObj(i -> new UUID(0, i)).toList();
        var calls = new AtomicInteger();
        assertTrue(rotation().capture(population, plots, List.of(1L,2L,3L,4L,5L,6L,7L,8L), c -> {
            calls.incrementAndGet(); return false;
        }).isEmpty());
        assertEquals(64, calls.get());
    }

    @Test void authorizationEpochAndRegistryIdentityChangesResetOldPreference() {
        var rotation = rotation(); rotation.accepted(workers.get(5), 20);
        rotation.bind(new UUID(0, 100), 1);
        assertEquals(workers.getFirst(), rotation.capture(workers, plots, List.of(1L), c -> true).getFirst().worker());
        var changed = List.of(new UUID(0, 999));
        assertEquals(changed.getFirst(), rotation.capture(changed, List.of(90L), List.of(2L), c -> true).getFirst().worker());
    }

    @Test void emptyInputsNeverQueryEligibilityAndReturnedBatchesAreImmutable() {
        var rotation = rotation();
        assertTrue(rotation.capture(List.of(), plots, List.of(1L), c -> { fail(); return true; }).isEmpty());
        var batch = rotation.capture(workers, plots, List.of(1L), c -> true);
        assertTrue(batch.size() <= 8);
        assertThrows(UnsupportedOperationException.class, () -> batch.clear());
    }

    @Test void sharedPlotWorkerDoesNotStarveWhenAnotherWorkerHasADifferentPlot() {
        assertSharedPlotFairness(workers.subList(0,3),20);
    }

    @Test void acceptanceDoesNotEraseTheUnexploredWindowAtMaximumPopulation() {
        assertSharedPlotFairness(IntStream.range(0,128).mapToObj(i->new UUID(0,i+1)).toList(),20);
    }

    private void assertSharedPlotFairness(List<UUID> population,int rounds) {
        var rotation=rotation();var seen=new java.util.HashSet<UUID>();
        for(int i=0;i<rounds;i++) {
            var batch=rotation.capture(population,List.of(0L,1L),List.of(0L),c->
                    c.plot()==0&&(c.worker().equals(population.get(0))||c.worker().equals(population.get(1)))
                            ||c.plot()==1&&c.worker().equals(population.get(2)));
            if(batch.isEmpty())continue;
            var selected=batch.getFirst();seen.add(selected.worker());rotation.accepted(selected.worker(),selected.plot());
        }
        assertTrue(seen.containsAll(population.subList(0,3)),"shared plot must not starve its second legal worker");
    }
}
