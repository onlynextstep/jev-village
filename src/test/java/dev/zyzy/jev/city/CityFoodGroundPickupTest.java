package dev.zyzy.jev.city;

import org.junit.jupiter.api.Test;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class CityFoodGroundPickupTest {
    private static CityFoodAudit.GroundPickupEvent event(int groundBefore, int groundAfter,
                                                        int inventoryBefore, int inventoryAfter, boolean internal) {
        return new CityFoodAudit.GroundPickupEvent(100, new UUID(0, 1), new UUID(0, 2), "villager",
                groundBefore, groundAfter, inventoryBefore, inventoryAfter, internal);
    }
    @Test void internalCompletePartialAndRejectedPickupsConserveTheirCombinedPhysicalItems() {
        assertEquals("none", event(5, 0, 1, 6, true).diagnostic());
        assertEquals("none", event(5, 3, 62, 64, true).diagnostic());
        assertEquals("none", event(5, 5, 512, 512, true).diagnostic());
        assertEquals("internal-ground-pickup-mismatch", event(5, 0, 1, 3, true).diagnostic());
    }
    @Test void ActualExternalOutflowIsUnknownEvenWhenTheRecipientReceivesEveryItem() {
        assertEquals("external-ground-pickup", event(5, 0, 0, 5, false).diagnostic());
        assertEquals("external-ground-pickup", event(5, 4, 0, 1, false).diagnostic());
        assertEquals("none", event(5, 5, 0, 0, false).diagnostic());
        assertEquals("ground-pickup-observation-invalid", event(5, 0, -1, 5, false).diagnostic());
    }
    @Test void recentEventsRetainOnlyLast64AndExportedSnapshotsCannotChange() {
        var events = new CityFoodAudit.GroundPickupEvents();
        for (int i = 0; i < 64; i++) events.add(new CityFoodAudit.GroundPickupEvent(i, new UUID(0, i),
                new UUID(0, 2), "player", 1, 0, 0, 1, false));
        var before = events.snapshot();
        events.add(new CityFoodAudit.GroundPickupEvent(64, new UUID(0, 64), new UUID(0, 2),
                "player", 1, 0, 0, 1, false));
        assertEquals(64, events.snapshot().size()); assertEquals(1, events.snapshot().getFirst().tick());
        assertEquals(64, events.snapshot().getLast().tick()); assertEquals(0, before.getFirst().tick());
        assertThrows(UnsupportedOperationException.class, () -> before.clear());
    }
}
