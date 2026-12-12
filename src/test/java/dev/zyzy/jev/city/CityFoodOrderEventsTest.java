package dev.zyzy.jev.city;

import org.junit.jupiter.api.Test;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class CityFoodOrderEventsTest {
    private static final UUID WORKER = new UUID(0, 1), CHIEF = new UUID(0, 2), CONTROLLER = new UUID(0, 3);
    private static CityFoodAudit.OrderEvent event(long tick, long order, String source,
                                                 String phase, String result, long delta) {
        return new CityFoodAudit.OrderEvent(tick, WORKER, CONTROLLER, CHIEF, "FARM", order, source,
                phase, result, 1030, 181, 5, delta);
    }
    @Test void reloadedControllerCannotReuseThePreviousOrderIdentity() {
        var old = event(10, 1, "rule", "accepted", "moving", 0);
        var reloaded = new CityFoodAudit.OrderEvent(20, WORKER, new UUID(0, 4), CHIEF, "FARM", 1,
                "rule", "accepted", "moving", 1030, 181, 5, 0);
        assertEquals(old.worker(), reloaded.worker());
        assertEquals(old.order(), reloaded.order());
        assertNotEquals(old.controller(), reloaded.controller());
    }
    @Test void cancelledRemoteOrderStaysDistinctFromLaterSuccessfulRuleOrder() {
        var events = new CityFoodAudit.OrderEvents();
        events.add(event(10, 1, "deepseek-flash", "accepted", "moving", 0));
        events.add(event(20, 1, "deepseek-flash", "finished", "food-demand-unknown", 0));
        events.add(event(30, 2, "rule", "accepted", "moving", 0));
        events.add(event(40, 2, "rule", "finished", "harvested", 4));
        var ends = events.snapshot().stream().filter(e -> e.phase().equals("finished")).toList();
        assertEquals(2, ends.size());
        assertEquals(1, ends.getFirst().order());
        assertEquals("deepseek-flash", ends.getFirst().source());
        assertEquals("food-demand-unknown", ends.getFirst().result());
        assertEquals(0, ends.getFirst().actualCounterDelta());
        assertEquals(2, ends.getLast().order());
        assertEquals("rule", ends.getLast().source());
        assertEquals(4, ends.getLast().actualCounterDelta());
    }
    @Test void cappedHistoryReportsEvictionAndCannotRewriteAnExportedSnapshot() {
        var events = new CityFoodAudit.OrderEvents();
        for (int i = 0; i < 64; i++) events.add(event(i, i, "rule", "accepted", "moving", 0));
        var before = events.snapshot();
        events.add(event(64, 64, "rule", "finished", "timeout", 0));
        assertEquals(64, events.snapshot().size());
        assertEquals(1, events.snapshot().getFirst().tick());
        assertEquals(1, events.evicted());
        assertEquals(0, before.getFirst().tick());
        assertThrows(UnsupportedOperationException.class, before::clear);
    }
}
