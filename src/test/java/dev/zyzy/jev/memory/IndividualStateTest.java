package dev.zyzy.jev.memory;

import net.minecraft.nbt.*;
import org.junit.jupiter.api.Test;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class IndividualStateTest {
    private final UUID owner = new UUID(0, 1), target = new UUID(4, 5);
    private NbtCompound save(IndividualState state, long now) {
        NbtCompound root = new NbtCompound(); IndividualStateNbt.write(root, state, now); return root;
    }
    @Test void allFieldsAndCollectionsRoundTripWithoutTouchingVanillaData() {
        IndividualState state = IndividualState.defaults(owner);
        state.personality = IndividualState.Personality.CAUTIOUS; state.bravery = .37; state.aggression = .82;
        state.attacked(target, 100); state.attacked(target, 110);
        state.attacked(new UUID(7, 8), 120);
        NbtCompound parent = save(state, 121); parent.putString("VanillaSentinel", "preserved");
        IndividualState restored = IndividualStateNbt.read(parent, owner, 122);
        assertEquals(owner, restored.owner()); assertEquals(state.snapshot(target, 122), restored.snapshot(target, 122));
        assertEquals(state.relationships, restored.relationships); assertEquals(state.reputations, restored.reputations);
        assertEquals(state.memories, restored.memories); assertEquals("ok", restored.diagnostic());
        IndividualStateNbt.write(parent, restored, 123); assertEquals("preserved", parent.getString("VanillaSentinel"));
    }
    @Test void singleHitDoesNotCauseLongFearButThreeHitsChangeCautiousAndBalanced() {
        for (long kind = 0; kind < 3; kind++) {
            IndividualState state = IndividualState.defaults(new UUID(0, kind));
            state.attacked(target, 100);
            assertFalse(state.snapshot(target, 101).wary());
            assertEquals(.35, state.snapshot(target, 101).strength(), 1e-10);
            state.attacked(target, 110); state.attacked(target, 120);
            assertEquals(kind < 2, state.snapshot(target, 121).wary());
            assertEquals(.825, state.snapshot(target, 121).danger(), 1e-10);
        }
    }
    @Test void relationshipReputationAndMemorySaturateAndRefreshTheirExpiry() {
        IndividualState state = IndividualState.defaults(owner);
        for (int i = 0; i < 20; i++) state.attacked(target, 100 + i);
        MemorySnapshot snapshot = state.snapshot(target, 120);
        assertEquals(-100, snapshot.relationship()); assertEquals(100, snapshot.reputation()); assertEquals(1, snapshot.strength());
        assertEquals(119 + IndividualState.MEMORY_TTL, state.memories.get(target).expires());
        assertEquals(119 + IndividualState.SOCIAL_TTL, state.relationships.get(target).expires());
    }
    @Test void ttlBoundariesUseGameTimeAndExpiredMemoryCannotBeReplacedByReputation() {
        IndividualState state = IndividualState.defaults(owner); state.attacked(target, 100);
        assertEquals(.35, state.snapshot(target, 12099).strength(), 1e-10);
        MemorySnapshot expired = state.snapshot(target, 12100);
        assertEquals(0, expired.strength()); assertEquals(20, expired.reputation()); assertEquals(0, expired.danger()); assertFalse(expired.wary());
        assertEquals(-15, state.snapshot(target, 36099).relationship());
        assertEquals(0, state.snapshot(target, 36100).relationship());
    }
    @Test void boundedEvictionIsOldestThenUuidAndClockRollbackClears() {
        IndividualState state = IndividualState.defaults(owner);
        for (int i = 1; i <= 20; i++) state.attacked(new UUID(9, i), 100);
        assertEquals(8, state.relationships.size()); assertEquals(8, state.reputations.size()); assertEquals(16, state.memories.size());
        assertFalse(state.memories.containsKey(new UUID(9, 1))); assertTrue(state.memories.containsKey(new UUID(9, 20)));
        state.prune(99); assertTrue(state.memories.isEmpty()); assertTrue(state.relationships.isEmpty());
        assertFalse(state.snapshot(new UUID(9, 20), 100).wary()); assertTrue(state.diagnostic().contains("clock-rollback"));
        state.attacked(target, Long.MAX_VALUE); assertTrue(state.memories.isEmpty());
    }
    @Test void noTargetSelfAttackAndAnotherInstanceDoNotInheritThreat() {
        IndividualState first = IndividualState.defaults(owner), second = IndividualState.defaults(owner);
        first.attacked(owner, 100); assertTrue(first.memories.isEmpty());
        first.attacked(target, 101); assertEquals(0, second.snapshot(target, 102).strength());
        assertFalse(first.snapshot(null, 102).wary()); assertEquals(0, first.snapshot(new UUID(3, 3), 102).danger());
        IndividualState swapped = IndividualStateNbt.read(save(first, 102), new UUID(1, 9), 103);
        assertTrue(swapped.memories.isEmpty()); assertEquals("owner-mismatch-reset", swapped.diagnostic());
    }
    @Test void savedClockDetectsRollbackAcrossNewObjectsEvenWhenEventsAreOlder() {
        IndividualState state = IndividualState.defaults(owner); state.attacked(target, 100);
        state.bravery = .31; state.aggression = .82;
        NbtCompound parent = save(state, 1000);
        IndividualState loaded = IndividualStateNbt.read(parent, owner, 500);
        assertTrue(loaded.memories.isEmpty()); assertTrue(loaded.relationships.isEmpty()); assertTrue(loaded.reputations.isEmpty());
        assertEquals("clock-rollback", loaded.diagnostic()); assertEquals(.31, loaded.bravery); assertEquals(.82, loaded.aggression);
        parent.getCompound(IndividualStateNbt.KEY).putInt("savedAt", 1000);
        assertEquals("invalid-saved-at", IndividualStateNbt.read(parent, owner, 1001).diagnostic());
    }
    @Test void schemaZeroMigratesAndFutureSchemaResetsExplicitly() {
        NbtCompound parent = new NbtCompound(), data = new NbtCompound(); parent.put(IndividualStateNbt.KEY, data);
        data.putInt("schema", 0); data.putUuid("owner", owner); data.putString("personality", "BOLD");
        data.putDouble("courage", .8); data.putDouble("aggression", .9);
        IndividualState migrated = IndividualStateNbt.read(parent, owner, 100);
        assertEquals(.8, migrated.snapshot(null, 100).bravery()); assertEquals("BOLD", migrated.snapshot(null, 100).personality());
        assertEquals("migrated-v0", migrated.diagnostic()); assertTrue(migrated.memories.isEmpty());
        assertEquals(1, save(migrated, 100).getCompound(IndividualStateNbt.KEY).getInt("schema"));
        data.putInt("schema", 99); assertEquals("unsupported-schema-reset", IndividualStateNbt.read(parent, owner, 100).diagnostic());
    }
    @Test void strictScalarTypesAndNonfiniteValuesRestoreDefaults() {
        IndividualState defaults = IndividualState.defaults(owner);
        NbtCompound parent = save(defaults, 100), data = parent.getCompound(IndividualStateNbt.KEY);
        data.putInt("bravery", 1); data.putDouble("aggression", Double.NaN); data.putString("personality", "invented");
        MemorySnapshot restored = IndividualStateNbt.read(parent, owner, 100).snapshot(null, 100);
        assertEquals(defaults.snapshot(null, 100), restored);
        for (double invalid : new double[]{Double.POSITIVE_INFINITY, -0.1, 1.1}) {
            data.putDouble("bravery", invalid); assertEquals(defaults.bravery, IndividualStateNbt.read(parent, owner, 100).bravery);
        }
        data.putLong("schema", 1); assertEquals("invalid-schema-reset", IndividualStateNbt.read(parent, owner, 100).diagnostic());
        parent.putString(IndividualStateNbt.KEY, "wrong"); assertEquals("invalid-root", IndividualStateNbt.read(parent, owner, 100).diagnostic());
        assertEquals("ok", IndividualStateNbt.read(new NbtCompound(), owner, 100).diagnostic());
    }
    @Test void corruptEntriesAreDroppedIncludingUuidTimeEnumsAndStrength() {
        IndividualState state = IndividualState.defaults(owner); state.attacked(target, 100);
        for (int fault = 0; fault < 7; fault++) {
            NbtCompound parent = save(state, 101), data = parent.getCompound(IndividualStateNbt.KEY);
            NbtCompound memory = data.getList("memories", NbtElement.COMPOUND_TYPE).getCompound(0);
            switch (fault) {
                case 0 -> memory.putIntArray("subject", new int[]{1});
                case 1 -> memory.putLong("occurred", 102);
                case 2 -> memory.putLong("expires", 100);
                case 3 -> memory.putLong("expires", 12101);
                case 4 -> memory.putString("event", "OTHER");
                case 5 -> memory.putString("source", "RUMOUR");
                case 6 -> memory.putDouble("strength", Double.NaN);
            }
            assertTrue(IndividualStateNbt.read(parent, owner, 101).memories.isEmpty(), "fault=" + fault);
        }
        NbtCompound parent = save(state, 101), data = parent.getCompound(IndividualStateNbt.KEY);
        data.getList("relationships", NbtElement.COMPOUND_TYPE).getCompound(0).putInt("score", -101);
        data.getList("reputations", NbtElement.COMPOUND_TYPE).getCompound(0).putDouble("score", 20);
        IndividualState restored = IndividualStateNbt.read(parent, owner, 101);
        assertTrue(restored.relationships.isEmpty()); assertTrue(restored.reputations.isEmpty());
    }
    @Test void loadScansOnlyBoundedPrefixAndNewestDuplicateWins() {
        IndividualState state = IndividualState.defaults(owner); state.attacked(target, 100);
        NbtCompound parent = save(state, 110), data = parent.getCompound(IndividualStateNbt.KEY);
        NbtList memories = data.getList("memories", NbtElement.COMPOUND_TYPE);
        NbtCompound newer = memories.getCompound(0).copy(); newer.putLong("occurred", 105); newer.putLong("expires", 12105); newer.putDouble("strength", .7); memories.add(newer);
        for (int i = 2; i < 100; i++) { NbtCompound copy = newer.copy(); copy.putUuid("subject", new UUID(8, i)); memories.add(copy); }
        IndividualState restored = IndividualStateNbt.read(parent, owner, 110);
        assertEquals(15, restored.memories.size()); assertEquals(.7, restored.snapshot(target, 110).strength());
        assertFalse(restored.memories.containsKey(new UUID(8, 16))); assertTrue(restored.diagnostic().contains("capacity-truncated"));
        NbtList wrong = new NbtList(); wrong.add(NbtString.of("wrong")); data.put("memories", wrong);
        assertTrue(IndividualStateNbt.read(parent, owner, 110).memories.isEmpty());
    }
    @Test void everyPersonalityScalarAndSocialTermContributesToExplainedScore() {
        IndividualState state = IndividualState.defaults(owner);
        state.attacked(target, 100); MemorySnapshot before = state.snapshot(target, 100);
        state.bravery = 1; assertTrue(state.snapshot(target, 100).tolerance() > before.tolerance());
        double tolerance = state.snapshot(target, 100).tolerance(); state.aggression = 1;
        assertTrue(state.snapshot(target, 100).tolerance() > tolerance);
        tolerance = state.snapshot(target, 100).tolerance(); state.personality = IndividualState.Personality.BOLD;
        assertTrue(state.snapshot(target, 100).tolerance() > tolerance);
        state.relationships.put(target, new IndividualState.Social(target, -100, 100, 36100));
        assertTrue(state.snapshot(target, 100).danger() > before.danger());
        double danger = state.snapshot(target, 100).danger(); state.reputations.put(target, new IndividualState.Social(target, 100, 100, 36100));
        assertTrue(state.snapshot(target, 100).danger() > danger);
    }
    @Test void eachPersistedFactorCanChangeTheSameBorderlineChoice() {
        for (int factor = 0; factor < 6; factor++) {
            IndividualState state = IndividualState.defaults(owner);
            state.relationships.put(target, new IndividualState.Social(target, -30, 100, 36100));
            state.reputations.put(target, new IndividualState.Social(target, 50, 100, 36100));
            state.memories.put(target, new IndividualState.Memory(target, .8, 100, 12100));
            assertFalse(state.snapshot(target, 100).wary()); // danger=.66 < tolerance=.675
            switch (factor) {
                case 0 -> state.bravery = .4;
                case 1 -> state.aggression = .3;
                case 2 -> state.personality = IndividualState.Personality.CAUTIOUS;
                case 3 -> state.relationships.put(target, new IndividualState.Social(target, -50, 100, 36100));
                case 4 -> state.reputations.put(target, new IndividualState.Social(target, 60, 100, 36100));
                case 5 -> state.memories.put(target, new IndividualState.Memory(target, .85, 100, 12100));
            }
            assertTrue(state.snapshot(target, 100).wary(), "factor=" + factor);
        }
    }
}
