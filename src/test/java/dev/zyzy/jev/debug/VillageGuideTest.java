package dev.zyzy.jev.debug;

import dev.zyzy.jev.ai.Action;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VillageGuideTest {
    @Test void largeCityReportsAreNotSentAsOneNbtString() {
        assertTrue(CommandReport.fitsChat("村".repeat(20_000)));
        assertFalse(CommandReport.fitsChat("村".repeat(22_000)));
    }

    @Test void missingControllerDoesNotLookLikeAnIdleResident() {
        assertEquals("Unknown", VillageGuide.action(VillagerActivitySnapshot.UNAVAILABLE).getString());
        var local = new VillagerActivitySnapshot(Action.GO_HOME, "rule-based", true);
        assertEquals("go home", VillageGuide.action(local).getString());
        assertEquals("Local", VillageGuide.provider(local).getString());
    }

    @Test void pendingAndFallbackNeverDisplayAsAnAcceptedModelDecision() {
        assertEquals("Waiting", source("waiting-jev-food-plan"));
        assertEquals("Fallback", source("rule-fallback"));
        assertEquals("Vanilla", source("vanilla"));
        assertEquals("Jev", source("jev"));
    }

    private static String source(String provider) {
        return VillageGuide.provider(new VillagerActivitySnapshot(Action.IDLE, provider, true)).getString();
    }
}
