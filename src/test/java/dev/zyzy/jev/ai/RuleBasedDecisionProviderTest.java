package dev.zyzy.jev.ai;

import org.junit.jupiter.api.Test;
import java.util.UUID;
import java.util.Set;
import dev.zyzy.jev.memory.MemorySnapshot;
import static org.junit.jupiter.api.Assertions.*;

class RuleBasedDecisionProviderTest {
    private final RuleBasedDecisionProvider provider = new RuleBasedDecisionProvider();
    private Observation remembered(boolean target, float health, Set<Action> allowed, MemorySnapshot memory) {
        return new Observation(new UUID(0, 2), 200, health, 24,
                target ? new UUID(1, 1) : null, target ? 4 : Double.POSITIVE_INFINITY,
                target, Action.ATTACK, allowed, 0, false, memory);
    }
    private MemorySnapshot waryMemory() {
        return new MemorySnapshot("CAUTIOUS", .2, .3, -4, -2, .9, .9, .45, true);
    }
    @Test void rememberedDangerChangesHealthyDecisionAfterImmediateSignalIsGone() {
        Observation neutral = remembered(true, 24, Action.basicActions(), MemorySnapshot.neutral());
        Observation remembered = remembered(true, 24, Action.basicActions(), waryMemory());
        assertFalse(neutral.recentlyAttacked());
        assertFalse(remembered.recentlyAttacked());
        assertEquals(Action.ATTACK, provider.evaluate(neutral).action());
        assertTrue(RuleBasedDecisionProvider.requiresRetreat(remembered));
        assertEquals(Action.RETREAT, provider.evaluate(remembered).action());
    }
    @Test void rememberedDangerCannotManufactureTarget() {
        Observation withoutTarget = remembered(false, 24,
                Set.of(Action.IDLE, Action.PATROL, Action.RETREAT), waryMemory());
        assertFalse(RuleBasedDecisionProvider.requiresRetreat(withoutTarget));
        assertEquals(Action.PATROL, provider.evaluate(withoutTarget).action());
    }
    @Test void waryMemoryUsesOnlyPermittedEscapeFallbacks() {
        assertEquals(Action.REGROUP, provider.evaluate(remembered(true, 24,
                Set.of(Action.IDLE, Action.ATTACK, Action.REGROUP), waryMemory())).action());
        assertEquals(Action.IDLE, provider.evaluate(remembered(true, 24,
                Set.of(Action.IDLE, Action.ATTACK, Action.FLANK_LEFT), waryMemory())).action());
    }
    @Test void boldNonWaryPersonalityCannotOverrideLowHealthSafety() {
        MemorySnapshot bold = new MemorySnapshot("BOLD", 1, 1, 0, 0, .8, .3, .9, false);
        Observation lowHealth = remembered(true, 6, Set.of(Action.values()), bold);
        assertFalse(lowHealth.memory().wary());
        assertTrue(RuleBasedDecisionProvider.requiresRetreat(lowHealth));
        assertEquals(Action.RETREAT, provider.evaluate(lowHealth).action());
    }
    private Observation attacked(boolean target, float health, Action current,
                                 boolean recent, Set<Action> allowed) {
        return new Observation(new UUID(0, 2), 100, health, 24,
                target ? new UUID(1, 1) : null, target ? 4 : Double.POSITIVE_INFINITY,
                target, current, allowed, 0, recent);
    }
    @Test void healthyRecentAttackOverridesCombatAndExpiryRestoresAttack() {
        Observation recent = attacked(true, 24, Action.ATTACK, true, Action.basicActions());
        assertTrue(RuleBasedDecisionProvider.requiresRetreat(recent));
        assertEquals(Action.RETREAT, provider.evaluate(recent).action());
        Observation expired = attacked(true, 24, Action.RETREAT, false, Action.basicActions());
        assertFalse(RuleBasedDecisionProvider.requiresRetreat(expired));
        assertEquals(Action.ATTACK, provider.evaluate(expired).action());
        assertEquals(Action.RETREAT, provider.evaluate(
                attacked(true, 10, Action.RETREAT, false, Action.basicActions())).action());
    }
    @Test void attackSignalDoesNotInventTargetOrIllegalEscapeAction() {
        Observation noTarget = attacked(false, 24, Action.IDLE, true, Set.of(Action.IDLE, Action.PATROL));
        assertFalse(RuleBasedDecisionProvider.requiresRetreat(noTarget));
        assertEquals(Action.PATROL, provider.evaluate(noTarget).action());
        assertEquals(Action.REGROUP, provider.evaluate(attacked(true, 24, Action.ATTACK, true,
                Set.of(Action.IDLE, Action.ATTACK, Action.REGROUP))).action());
        assertEquals(Action.IDLE, provider.evaluate(attacked(true, 24, Action.ATTACK, true,
                Set.of(Action.IDLE, Action.ATTACK))).action());
    }
    @Test void legacyObservationsHaveNoInventedAttackSignal() {
        assertFalse(observation(24, 4, true, Action.ATTACK, true).recentlyAttacked());
        assertFalse(tactical(0, 24, true, 4, true, Action.ATTACK, Action.basicActions()).recentlyAttacked());
    }
    private Observation observation(float health, double distance, boolean visible, Action action, boolean target) {
        return new Observation(UUID.randomUUID(), 100, health, 24,
                target ? UUID.randomUUID() : null, distance, visible, action);
    }
    @Test void noTargetAlwaysYieldsToVanilla() {
        assertEquals(Action.IDLE, provider.evaluate(observation(1, 0, true, Action.RETREAT, false)).action());
    }
    @Test void lowHealthOverridesAttack() {
        assertEquals(Action.RETREAT, provider.evaluate(observation(7, 2, true, Action.ATTACK, true)).action());
    }
    @Test void retreatsUntilHealthRecoversToHalf() {
        assertEquals(Action.RETREAT, provider.evaluate(observation(10, 2, true, Action.RETREAT, true)).action());
        assertEquals(Action.ATTACK, provider.evaluate(observation(12, 2, true, Action.RETREAT, true)).action());
    }
    @Test void chaseDistantOrOccludedTarget() {
        assertEquals(Action.CHASE, provider.evaluate(observation(24, 12, true, Action.IDLE, true)).action());
        assertEquals(Action.CHASE, provider.evaluate(observation(24, 3, false, Action.ATTACK, true)).action());
    }
    @Test void attacksVisibleTargetWithinRange() {
        assertEquals(Action.ATTACK, provider.decide(observation(24, 8, true, Action.CHASE, true)).join().action());
    }
    @Test void invalidConfidenceIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> new Decision(Action.IDLE, Double.NaN, "test"));
    }
    private Observation tactical(long entityParity, float health, boolean target, double distance,
                                 boolean visible, Action current, Set<Action> candidates) {
        return new Observation(new UUID(0, entityParity), 100, health, 24,
                target ? new UUID(1, 1) : null, distance, visible, current, candidates, 1);
    }
    @Test void idleTacticsPreferRegroupThenPatrolWithoutInventingCombat() {
        assertEquals(Action.REGROUP, provider.evaluate(tactical(0, 24, false, 0, false, Action.IDLE,
                Set.of(Action.IDLE, Action.PATROL, Action.REGROUP))).action());
        assertEquals(Action.PATROL, provider.evaluate(tactical(0, 24, false, 0, false, Action.IDLE,
                Set.of(Action.IDLE, Action.PATROL))).action());
        assertEquals(Action.IDLE, provider.evaluate(tactical(0, 24, false, 0, false, Action.IDLE,
                Set.of(Action.IDLE, Action.ATTACK, Action.FLANK_LEFT))).action());
    }
    @Test void flankSidesAreStableAndUseOnlyOfferedRoutes() {
        Set<Action> both = Set.of(Action.IDLE, Action.CHASE, Action.FLANK_LEFT, Action.FLANK_RIGHT);
        assertEquals(Action.FLANK_LEFT, provider.evaluate(tactical(2, 24, true, 14, true, Action.IDLE, both)).action());
        assertEquals(Action.FLANK_RIGHT, provider.evaluate(tactical(3, 24, true, 14, true, Action.IDLE, both)).action());
        assertEquals(Action.FLANK_RIGHT, provider.evaluate(tactical(2, 24, true, 14, true, Action.IDLE,
                Set.of(Action.IDLE, Action.CHASE, Action.FLANK_RIGHT))).action());
        assertEquals(Action.FLANK_LEFT, provider.evaluate(tactical(3, 24, true, 14, true, Action.IDLE,
                Set.of(Action.IDLE, Action.CHASE, Action.FLANK_LEFT))).action());
    }
    @Test void lowHealthAndRecoveryRetainPriorityWithTacticalCandidates() {
        Set<Action> all = Set.of(Action.values());
        assertEquals(Action.RETREAT, provider.evaluate(tactical(0, 6, true, 3, true, Action.FLANK_LEFT, all)).action());
        assertEquals(Action.RETREAT, provider.evaluate(tactical(0, 10, true, 3, true, Action.RETREAT, all)).action());
        assertEquals(Action.ATTACK, provider.evaluate(tactical(0, 12, true, 3, true, Action.RETREAT, all)).action());
        assertEquals(Action.REGROUP, provider.evaluate(tactical(0, 6, true, 3, true, Action.IDLE,
                Set.of(Action.IDLE, Action.ATTACK, Action.REGROUP))).action());
        assertEquals(Action.IDLE, provider.evaluate(tactical(0, 6, true, 3, true, Action.IDLE,
                Set.of(Action.IDLE, Action.ATTACK))).action());
    }
    @Test void cannotSelectUnavailableAttackOrMovement() {
        assertEquals(Action.CHASE, provider.evaluate(tactical(0, 24, true, 3, true, Action.IDLE,
                Set.of(Action.IDLE, Action.CHASE))).action());
        assertEquals(Action.IDLE, provider.evaluate(tactical(0, 24, true, 3, true, Action.IDLE,
                Set.of(Action.IDLE))).action());
    }
}
