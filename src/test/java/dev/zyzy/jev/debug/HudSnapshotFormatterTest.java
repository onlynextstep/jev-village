package dev.zyzy.jev.debug;

import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class HudSnapshotFormatterTest {
    private static String snapshot(String provider, String confidence) {
        // This is the textual shape supplied by the server, including upper-case
        // probability keys separated by spaces that triggered the screenshot bug.
        return "name=Pillager\nuuid=test-entity action=FLANK_LEFT provider=" + provider
                + " confidence=" + confidence + " observationTick=101 latencyMs=812.34 error=none"
                + " jevApplied=2 jevExecuted=2 model=jev-1.13.0 modelConfidence=0.73"
                + " probabilities={IDLE=0.01, CHASE=0.02, ATTACK=0.03, RETREAT=0.04, PATROL=0.05,"
                + " FLANK_LEFT=0.60, FLANK_RIGHT=0.15, REGROUP=0.10}"
                + " navigation=NAVIGATING destination=-5.5,181.0,0.5 target=target-id"
                + " runningGoals=[PillagerTacticalGoal]";
    }

    @Test void everyProbabilitySurvivesMapKeysAndFollowingTopLevelFields() {
        List<String> lines = HudSnapshotFormatter.format(snapshot("jev", "0.73"));
        int probabilityLine = -1;
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).startsWith("Last model P:")) probabilityLine = i;
        }
        assertTrue(probabilityLine >= 0);
        assertEquals("Last model P: IDLE=0.010  CHASE=0.020  ATTACK=0.030  RETREAT=0.040", lines.get(probabilityLine));
        assertEquals("              PATROL=0.050  FL=0.600  FR=0.150  GROUP=0.100", lines.get(probabilityLine + 1));
        assertTrue(lines.contains("Latency: 812.34 ms | error=none"));
        assertTrue(lines.contains("Nav: NAVIGATING | destination=-5.5,181.0,0.5"));
        assertTrue(lines.contains("Jev applied/executed: 2/2 | goals=[PillagerTacticalGoal]"));
    }

    @Test void ruleConfidenceDoesNotMasqueradeAsLastModelsConfidence() {
        List<String> lines = HudSnapshotFormatter.format(snapshot("rule-fallback", "1.0"));
        assertTrue(lines.contains("Action: FLANK_LEFT | rule-fallback | confidence=1.0 (rule, not probability)"));
        assertTrue(lines.contains("Last model: jev-1.13.0 | raw confidence=0.73"));
        assertTrue(lines.stream().anyMatch(line -> line.contains("FL=0.600")));
        assertTrue(HudSnapshotFormatter.format(snapshot("jev", "0.73")).contains(
                "Action: FLANK_LEFT | jev | confidence=0.73"));
    }

    @Test void emptyServerSnapshotClearsPreviouslyDisplayedEntity() {
        List<String> rendered = HudSnapshotFormatter.format(snapshot("jev", "0.73"));
        assertFalse(rendered.isEmpty());
        rendered = HudSnapshotFormatter.format("");
        assertTrue(rendered.isEmpty());
        assertThrows(UnsupportedOperationException.class, () ->
                HudSnapshotFormatter.format(snapshot("jev", "0.73")).add("stale data"));
    }
}
