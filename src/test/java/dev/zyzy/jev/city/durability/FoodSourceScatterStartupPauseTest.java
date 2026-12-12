package dev.zyzy.jev.city.durability;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FoodSourceScatterStartupPauseTest {
    @Test void exactScatterCheckpointsRequireExplicitFixtureAndIsolatedMap() {
        for (String point : new String[]{"SCATTER_RECONCILE_BEFORE_SOURCE_AFTER", "SCATTER_BLOCK_LOOT_CANCEL_BEFORE_NEGATIVE", "CHILD_PICKUP_RECOVERY_BEFORE_BIND"}) {
            assertEquals(point, FoodSourceScatterStartupPause.select(point, true, true, "FoodTransaction-SourceScatter-Partial"));
            assertEquals("none", FoodSourceScatterStartupPause.select(point, false, true, "FoodTransaction-SourceScatter-Partial"));
            assertEquals("none", FoodSourceScatterStartupPause.select(point, true, false, "FoodTransaction-SourceScatter-Partial"));
            for (String map : new String[]{"MyWorld", "FoodTransaction-Other", "FoodTransaction-SourceScatter-"})
                assertEquals("none", FoodSourceScatterStartupPause.select(point, true, true, map));
            assertEquals("none", FoodSourceScatterStartupPause.select(point, true, true, null));
        }
    }
    @Test void originalPickupOptionRetainsItsPreviousBehavior() {
        assertEquals("RECOVER_APPLIED_BEFORE_APPLY", FoodSourceScatterStartupPause.select("RECOVER_APPLIED_BEFORE_APPLY", false, false, "MyWorld"));
        for (String point : new String[]{"SCATTER_PREPARED_BEFORE_CHILDREN", "SCATTER_SOURCE_SAVED_BEFORE_SEAL", "unknown"})
            assertEquals("none", FoodSourceScatterStartupPause.select(point, true, true, "FoodTransaction-SourceScatter-Partial"));
        assertEquals("none", FoodSourceScatterStartupPause.select(null, true, true, "FoodTransaction-SourceScatter-Partial"));
    }
}
