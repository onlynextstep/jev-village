package dev.zyzy.jev.city.durability;

import java.lang.reflect.*;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.util.math.ChunkPos;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FoodSealedDeathEmptySaveTest {
    private void run(String name) throws Throwable {
        MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodSealedDeathEmptySaveChecks", name);
    }
    @Test void exactValidatedRequestAffectsOnlyOriginalWorldDimensionAndChunk() throws Throwable { run("exactValidatedRequestAffectsOnlyOriginalWorldDimensionAndChunk"); }
    @Test void requestDoesNotCrossThreadsOrRemainAfterFalseResult() throws Throwable { run("requestDoesNotCrossThreadsOrRemainAfterFalseResult"); }
    @Test void throwingCallbackClearsScopeAndDoesNotPoisonNextRequest() throws Throwable { run("throwingCallbackClearsScopeAndDoesNotPoisonNextRequest"); }
    @Test void nestedValidatedRequestNeverExecutesNestedCallbackOrErasesOuterScope() throws Throwable { run("nestedValidatedRequestNeverExecutesNestedCallbackOrErasesOuterScope"); }
    @Test void liveActiveAndUnforcedDeathContextsCannotExecuteNativeCallback() throws Throwable { run("liveActiveAndUnforcedDeathContextsCannotExecuteNativeCallback"); }
    @Test void staleBootForeignContextAndWrongDimensionCannotExecuteNativeCallback() throws Throwable { run("staleBootForeignContextAndWrongDimensionCannotExecuteNativeCallback"); }
    @Test void sealedPlanScopeIsExactAndThreadLocalAndClearsAfterFalseResult() throws Throwable { run("sealedPlanScopeIsExactAndThreadLocalAndClearsAfterFalseResult"); }
    @Test void sealedPlanThrowClearsScopeAndBothContextNestingDirectionsAreRejected() throws Throwable { run("sealedPlanThrowClearsScopeAndBothContextNestingDirectionsAreRejected"); }
    @Test void planRequestRejectsUnforcedPreparedForeignAndChangedPlansBeforeCallback() throws Throwable { run("planRequestRejectsUnforcedPreparedForeignAndChangedPlansBeforeCallback"); }
    @Test void originalSealedPlanRemainsRequestableAfterRebootWithoutAcquiringFreshProof() throws Throwable { run("originalSealedPlanRemainsRequestableAfterRebootWithoutAcquiringFreshProof"); }
}

/** Actual typed forced-index fixtures, not native request/write/permit proof.
 * The Object seam tests thread-local scope only; ServerWorld absence and the
 * actual writeChunkData Mixin still require a real server validation. */
class FoodSealedDeathEmptySaveChecks {
    private static Class<?> fixtureClass;
    static void initializeRegistries() throws Exception {
        FoodScatterChildAuthorityProjectionChecks.initializeRegistries();
        fixtureClass = Class.forName("dev.zyzy.jev.city.durability.FoodScatterChildAuthorityProjectionChecks$Fixture");
    }
    private static Object invoke(String name, Class<?>[] signature, Object... args) throws Exception {
        var method = FoodScatterChildAuthorityProjectionChecks.class.getDeclaredMethod(name, signature); method.setAccessible(true);
        try { return method.invoke(null, args); }
        catch (InvocationTargetException e) {
            if (e.getCause() instanceof RuntimeException runtime) throw runtime;
            if (e.getCause() instanceof Error error) throw error;
            throw e;
        }
    }
    private static Object fixture() throws Exception {
        var ctor = fixtureClass.getDeclaredConstructor(); ctor.setAccessible(true); var f = ctor.newInstance();
        invoke("finish", new Class<?>[]{fixtureClass}, f); return f;
    }
    private static <T> T field(Object instance, String name, Class<T> type) throws Exception {
        var field = instance.getClass().getDeclaredField(name); field.setAccessible(true); return type.cast(field.get(instance));
    }
    private static FoodSourceScatterTestChecks.F original(Object f) throws Exception { return field(f, "f", FoodSourceScatterTestChecks.F.class); }
    private static UUID transaction(Object f) throws Exception { return field(f, "tx", UUID.class); }
    private static FoodResidentDeathPlan prepare(Object f) throws Exception {
        return (FoodResidentDeathPlan) invoke("prepareDeath", new Class<?>[]{fixtureClass}, f);
    }
    private static void seal(Object f, FoodResidentDeathPlan plan) throws Exception { invoke("sealDeath", new Class<?>[]{fixtureClass, FoodResidentDeathPlan.class}, f, plan); }
    private record Current(Object fixture, FoodTransactionJournalIndex index, FoodScatterChildReproofRecords.Context context) { }
    private static Current settled() throws Exception {
        var f = fixture(); var plan = prepare(f); seal(f, plan); var index = original(f).index;
        var context = FoodScatterChildReproofRecords.context(index, transaction(f), plan.currentImage());
        assertEquals(FoodScatterChildReproofRecords.TargetMode.SEALED_DEATH_NEGATIVE, context.targetMode());
        index.requireChildReproofContext(context); return new Current(f, index, context);
    }
    private static long packed(FoodScatterChildReproofRecords.Context context) {
        return new ChunkPos(context.targetRoute().chunkX(), context.targetRoute().chunkZ()).toLong();
    }
    private static boolean forcing(Object world, FoodScatterChildReproofRecords.Context context) {
        return FoodSealedDeathEmptySave.forcesOriginalEmptyWrite(world, context.targetRoute().dimension(), packed(context));
    }
    void exactValidatedRequestAffectsOnlyOriginalWorldDimensionAndChunk() throws Exception {
        var current = settled(); var world = new Object(); var callback = new AtomicInteger();
        assertFalse(forcing(world, current.context()));
        assertTrue(FoodSealedDeathEmptySave.withValidatedRequest(world, current.context().targetRoute().dimension(), current.index(), current.context(), () -> {
            callback.incrementAndGet(); assertTrue(forcing(world, current.context()));
            assertFalse(forcing(new Object(), current.context()));
            assertFalse(FoodSealedDeathEmptySave.forcesOriginalEmptyWrite(world, "minecraft:the_nether", packed(current.context())));
            var route = current.context().targetRoute();
            assertFalse(FoodSealedDeathEmptySave.forcesOriginalEmptyWrite(world, route.dimension(), new ChunkPos(route.chunkX() + 1, route.chunkZ()).toLong()));
            return true;
        }));
        assertEquals(1, callback.get()); assertFalse(forcing(world, current.context()));
    }
    void requestDoesNotCrossThreadsOrRemainAfterFalseResult() throws Exception {
        var current = settled(); var world = new Object();
        assertFalse(FoodSealedDeathEmptySave.withValidatedRequest(world, current.context().targetRoute().dimension(), current.index(), current.context(), () -> {
            assertTrue(forcing(world, current.context()));
            assertFalse(CompletableFuture.supplyAsync(() -> forcing(world, current.context())).join());
            assertTrue(forcing(world, current.context())); return false;
        }));
        assertFalse(forcing(world, current.context()));
    }
    void throwingCallbackClearsScopeAndDoesNotPoisonNextRequest() throws Exception {
        var current = settled(); var world = new Object(); var failure = new IllegalStateException("controlled-native-request-error");
        var observed = assertThrows(IllegalStateException.class, () -> FoodSealedDeathEmptySave.withValidatedRequest(world,
                current.context().targetRoute().dimension(), current.index(), current.context(), () -> { assertTrue(forcing(world, current.context())); throw failure; }));
        assertSame(failure, observed); assertFalse(forcing(world, current.context()));
        assertTrue(FoodSealedDeathEmptySave.withValidatedRequest(world, current.context().targetRoute().dimension(), current.index(), current.context(), () -> forcing(world, current.context())));
        assertFalse(forcing(world, current.context()));
    }
    void nestedValidatedRequestNeverExecutesNestedCallbackOrErasesOuterScope() throws Exception {
        var current = settled(); var world = new Object(); var callbacks = new AtomicInteger();
        assertTrue(FoodSealedDeathEmptySave.withValidatedRequest(world, current.context().targetRoute().dimension(), current.index(), current.context(), () -> {
            assertTrue(forcing(world, current.context()));
            var rejection = assertThrows(IllegalStateException.class, () -> FoodSealedDeathEmptySave.withValidatedRequest(world,
                    current.context().targetRoute().dimension(), current.index(), current.context(), () -> { callbacks.incrementAndGet(); return true; }));
            assertEquals("sealed-death-empty-save-nested", rejection.getMessage());
            assertTrue(forcing(world, current.context())); return true;
        }));
        assertEquals(0, callbacks.get()); assertFalse(forcing(world, current.context()));
    }
    private static void rejected(FoodTransactionJournalIndex index, FoodScatterChildReproofRecords.Context context, String dimension) {
        var callbacks = new AtomicInteger(); var world = new Object();
        assertThrows(IllegalArgumentException.class, () -> FoodSealedDeathEmptySave.withValidatedRequest(world, dimension, index, context,
                () -> { callbacks.incrementAndGet(); return true; }));
        assertEquals(0, callbacks.get()); assertFalse(forcing(world, context));
    }
    void liveActiveAndUnforcedDeathContextsCannotExecuteNativeCallback() throws Exception {
        var current = settled(); var f = fixture(); var index = original(f).index;
        var plan = field(f, "plan", FoodScatterChildPickupPlan.class);
        var live = FoodScatterChildReproofRecords.context(index, transaction(f), plan.targetAfterImage());
        index.requireChildReproofContext(live); rejected(index, live, live.targetRoute().dimension());
        // A structurally valid DEAD claim cannot turn the actual live index
        // into a forced death authority, even using a real other death's seal.
        rejected(index, current.context(), live.targetRoute().dimension());
        var active = prepare(f); var activeIndex = original(f).index; var pickup = activeIndex.childPickup(transaction(f));
        var deadClaim = new FoodScatterChildReproofRecords.Context(transaction(f), pickup.plan().headHash(), pickup.seal().headHash(), activeIndex.ownerOpenSequence(),
                active.destroyed(), active.currentImage(), active.birth(), active.route(), activeIndex.routeHead(active.rootUuid()).headHash(),
                FoodScatterChildReproofRecords.TargetMode.SEALED_DEATH_NEGATIVE, current.context().deathSealHash());
        // The same exact proposed destroyed receipt/plan is still unforced in
        // this retained immutable pre-PREPARED index, not an alias fixture.
        rejected(index, deadClaim, active.route().dimension());
        rejected(activeIndex, deadClaim, active.route().dimension());
    }
    void staleBootForeignContextAndWrongDimensionCannotExecuteNativeCallback() throws Exception {
        var current = settled(); rejected(current.index(), current.context(), "minecraft:the_nether");
        var foreign = settled(); rejected(current.index(), foreign.context(), current.context().targetRoute().dimension());
        original(current.fixture()).open(); var reboot = original(current.fixture()).index;
        rejected(reboot, current.context(), current.context().targetRoute().dimension());
        var fresh = FoodScatterChildReproofRecords.context(reboot, transaction(current.fixture()), current.context().targetImage());
        var world = new Object(); assertTrue(FoodSealedDeathEmptySave.withValidatedRequest(world, fresh.targetRoute().dimension(), reboot, fresh, () -> forcing(world, fresh)));
        assertFalse(forcing(world, fresh));
    }
    private static FoodResidentDeathPlan plan(Current current) {
        return current.index().death(current.context().targetReceipt().identity().endpointId()).plan();
    }
    private static boolean forcing(Object world, FoodResidentDeathPlan plan) {
        return FoodSealedDeathEmptySave.forcesOriginalEmptyWrite(world, plan.route().dimension(), new ChunkPos(plan.route().chunkX(), plan.route().chunkZ()).toLong());
    }
    private static void rejected(FoodTransactionJournalIndex index, FoodResidentDeathPlan plan, String dimension) {
        var callbacks = new AtomicInteger(); var world = new Object();
        var error = assertThrows(IllegalArgumentException.class, () -> FoodSealedDeathEmptySave.withValidatedRequest(world, dimension, index, plan,
                () -> { callbacks.incrementAndGet(); return true; }));
        assertEquals("sealed-death-empty-save-current-plan", error.getMessage());
        assertEquals(0, callbacks.get()); assertFalse(forcing(world, plan));
    }
    void sealedPlanScopeIsExactAndThreadLocalAndClearsAfterFalseResult() throws Exception {
        var current = settled(); var plan = plan(current); var world = new Object(); var route = plan.route();
        assertFalse(forcing(world, plan));
        assertFalse(FoodSealedDeathEmptySave.withValidatedRequest(world, route.dimension(), current.index(), plan, () -> {
            assertTrue(forcing(world, plan)); assertFalse(forcing(new Object(), plan));
            assertFalse(FoodSealedDeathEmptySave.forcesOriginalEmptyWrite(world, "minecraft:the_nether", new ChunkPos(route.chunkX(), route.chunkZ()).toLong()));
            assertFalse(FoodSealedDeathEmptySave.forcesOriginalEmptyWrite(world, route.dimension(), new ChunkPos(route.chunkX(), route.chunkZ() + 1).toLong()));
            assertFalse(CompletableFuture.supplyAsync(() -> forcing(world, plan)).join());
            assertTrue(forcing(world, plan)); return false;
        }));
        assertFalse(forcing(world, plan));
    }
    void sealedPlanThrowClearsScopeAndBothContextNestingDirectionsAreRejected() throws Exception {
        var current = settled(); var plan = plan(current); var world = new Object(); var callbacks = new AtomicInteger();
        var failure = new IllegalStateException("controlled-independent-death-request-failure");
        assertSame(failure, assertThrows(IllegalStateException.class, () -> FoodSealedDeathEmptySave.withValidatedRequest(world,
                plan.route().dimension(), current.index(), plan, () -> { assertTrue(forcing(world, plan)); throw failure; })));
        assertFalse(forcing(world, plan));
        assertTrue(FoodSealedDeathEmptySave.withValidatedRequest(world, plan.route().dimension(), current.index(), plan, () -> {
            var rejection = assertThrows(IllegalStateException.class, () -> FoodSealedDeathEmptySave.withValidatedRequest(world,
                    plan.route().dimension(), current.index(), current.context(), () -> { callbacks.incrementAndGet(); return true; }));
            assertEquals("sealed-death-empty-save-nested", rejection.getMessage()); assertTrue(forcing(world, plan)); return true;
        }));
        assertFalse(forcing(world, plan));
        assertTrue(FoodSealedDeathEmptySave.withValidatedRequest(world, plan.route().dimension(), current.index(), current.context(), () -> {
            var rejection = assertThrows(IllegalStateException.class, () -> FoodSealedDeathEmptySave.withValidatedRequest(world,
                    plan.route().dimension(), current.index(), plan, () -> { callbacks.incrementAndGet(); return true; }));
            assertEquals("sealed-death-empty-save-nested", rejection.getMessage()); assertTrue(forcing(world, current.context())); return true;
        }));
        assertEquals(0, callbacks.get()); assertFalse(forcing(world, plan));
    }
    void planRequestRejectsUnforcedPreparedForeignAndChangedPlansBeforeCallback() throws Exception {
        var f = fixture(); var unforced = original(f).index; var prepared = prepare(f);
        rejected(unforced, prepared, prepared.route().dimension());
        rejected(original(f).index, prepared, prepared.route().dimension());
        seal(f, prepared); var index = original(f).index; var originalPlan = index.death(prepared.rootUuid()).plan();
        // Equal UUID, route, images, receipts and WAL watermark do not make a
        // differently captured death fact the exact current forced plan.
        var changed = new FoodResidentDeathPlan(originalPlan.routeHead(), originalPlan.before(), originalPlan.destroyed(), originalPlan.currentImage(),
                originalPlan.operationId(), originalPlan.worldTick() + 1, originalPlan.requiredWalSequence(), originalPlan.residentNbt(), originalPlan.activeParent());
        assertNotEquals(originalPlan, changed); rejected(index, changed, originalPlan.route().dimension());
        var foreign = settled(); rejected(index, plan(foreign), originalPlan.route().dimension());
        rejected(index, originalPlan, "minecraft:the_nether");
        var world = new Object(); assertTrue(FoodSealedDeathEmptySave.withValidatedRequest(world, originalPlan.route().dimension(), index, originalPlan, () -> forcing(world, originalPlan)));
        assertFalse(forcing(world, originalPlan));
    }
    void originalSealedPlanRemainsRequestableAfterRebootWithoutAcquiringFreshProof() throws Exception {
        var current = settled(); var plan = plan(current); var originalDeath = current.index().death(plan.rootUuid());
        var originalSeal = originalDeath.seal().encode(); var originalAbsence = originalDeath.latestAbsence().encode();
        original(current.fixture()).open(); var reboot = original(current.fixture()).index; long sequence = reboot.sequence();
        assertTrue(originalDeath.latestAbsence().requiredWalSequence() < reboot.ownerOpenSequence());
        assertFalse(reboot.childReproofVerifiedCurrent(current.context().transactionId()));
        var world = new Object(); assertTrue(FoodSealedDeathEmptySave.withValidatedRequest(world, plan.route().dimension(), reboot, plan, () -> forcing(world, plan)));
        assertFalse(forcing(world, plan)); assertEquals(sequence, reboot.sequence());
        assertArrayEquals(originalSeal, reboot.death(plan.rootUuid()).seal().encode());
        assertArrayEquals(originalAbsence, reboot.death(plan.rootUuid()).latestAbsence().encode());
        assertFalse(reboot.childReproofVerifiedCurrent(current.context().transactionId()));
        // This is permission to request the native empty write only. No fresh
        // Negative/capture/fence record, owner completion or proof is created.
    }
}
