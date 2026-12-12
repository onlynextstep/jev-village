package dev.zyzy.jev.city.durability;

import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import net.minecraft.nbt.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FoodTargetBaselineAdmissionTest {
    private void run(String name) throws Throwable {
        MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodTargetBaselineAdmissionChecks", name);
    }
    @Test void initialCutCaptureDrainsBeforeItsOwnFenceInsteadOfWaitingOnIt() throws Throwable { run("initialCutCaptureDrainsBeforeItsOwnFenceInsteadOfWaitingOnIt"); }
    @Test void postCutOriginalCaptureWaitsUntilControlledFenceThenDrainsQuietly() throws Throwable { run("postCutOriginalCaptureWaitsUntilControlledFenceThenDrainsQuietly"); }
    @Test void invalidRouteAndRegressingQuietAuthorityCannotAcquirePermit() throws Throwable { run("invalidRouteAndRegressingQuietAuthorityCannotAcquirePermit"); }
    @Test void originalPendingCaptureWatermarkCannotBeReplacedAndPreparedQuietIsRejected() throws Throwable { run("originalPendingCaptureWatermarkCannotBeReplacedAndPreparedQuietIsRejected"); }
    @Test void finishedPolicyStillChecksActualFinancialRawBeforeTheSameBoundaryChoice() throws Throwable { run("finishedPolicyStillChecksActualFinancialRawBeforeTheSameBoundaryChoice"); }
}

/** Real bounded scope/queue futures plus the actual private service decision.
 * Controlled writes/fences are unit-test callbacks, not native storage proof. */
class FoodTargetBaselineAdmissionChecks {
    private static Class<?> ownerClass;
    private static final FoodEndpointSaveWitness.Route ROUTE = new FoodEndpointSaveWitness.Route("minecraft:overworld", "entities", 0, 0);
    static void initializeRegistries() throws Exception {
        FoodScatterServiceAuthorityChecks.initializeRegistries();
        var owner = FoodScatterServiceAuthorityChecks.class.getDeclaredField("ownerClass"); owner.setAccessible(true);
        ownerClass = (Class<?>) owner.get(null);
    }
    private static Object call(Class<?> type, Object receiver, String name, Class<?>[] signature, Object... args) throws Exception {
        var method = type.getDeclaredMethod(name, signature); method.setAccessible(true);
        try { return method.invoke(receiver, args); }
        catch (InvocationTargetException e) {
            if (e.getCause() instanceof RuntimeException runtime) throw runtime;
            if (e.getCause() instanceof Error error) throw error;
            throw e;
        }
    }
    private static FoodScatterAdmissionScope.Decision decision(FoodScatterSaveEvidence.CaptureKey key, FoodScatterAdmissionScope.Boundary boundary, long sequence) {
        try { return (FoodScatterAdmissionScope.Decision) call(ownerClass, null, "targetBaselineTrafficDecision",
                new Class<?>[]{FoodScatterSaveEvidence.CaptureKey.class, FoodScatterAdmissionScope.Boundary.class, long.class}, key, boundary, sequence); }
        catch (RuntimeException error) { throw error; }
        catch (Exception error) { throw new AssertionError(error); }
    }
    private static final class Harness {
        final FoodSourceRegistrationOwnerLifetime lifetime = new FoodSourceRegistrationOwnerLifetime();
        final AtomicInteger writes = new AtomicInteger();
        final AtomicReference<OrderedSaveAdmission.Permit> permit = new AtomicReference<>();
        final Map<OrderedSaveAdmission.Capture, CompletionStage<OrderedSaveAdmission.Permit>> authorizations = new IdentityHashMap<>();
        final FoodScatterAdmissionScope scope;
        final OrderedSaveAdmission queue;
        Harness(long initialCut, java.util.concurrent.Executor executor) {
            scope = new FoodScatterAdmissionScope(UUID.randomUUID(), UUID.randomUUID(), Set.of(ROUTE), lifetime,
                    executor, (timeout, delay) -> { }, () -> 0L);
            scope.recordInitialCuts(Map.of(ROUTE, initialCut));
            queue = new OrderedSaveAdmission(new OrderedSaveAdmission.Owner(UUID.randomUUID(), ROUTE.dimension(), ROUTE.storageType()),
                    8, 8 * 1024 * 1024, Runnable::run);
        }
        void policy(long sequence) { scope.publishPolicy(new FoodScatterAdmissionScope.Policy(0, false, (c, k, b) -> decision(k, b, sequence))); }
        OrderedSaveAdmission.Submission submit(byte[] raw, long watermark) {
            return queue.submit(new OrderedSaveAdmission.Chunk(0, 0), UUID.randomUUID(), OrderedSaveAdmission.Kind.SNAPSHOT, raw,
                    c -> authorize(c, watermark),
                    c -> { writes.incrementAndGet(); return CompletableFuture.completedFuture(null); });
        }
        CompletionStage<OrderedSaveAdmission.Permit> authorize(OrderedSaveAdmission.Capture capture, long watermark) {
            var original = scope.authorize(capture, watermark); authorizations.put(capture, original);
            return original.thenApply(p -> { permit.set(p); return p; });
        }
    }
    private static byte[] emptyRaw() throws Exception {
        var root = new NbtCompound(); root.putIntArray("Position", new int[]{0, 0}); root.put("Entities", new NbtList());
        return FoodSaveAdmissionBridge.encode(root);
    }
    private static Throwable failure(CompletionStage<?> stage) {
        Throwable error = assertThrows(CompletionException.class, () -> stage.toCompletableFuture().join());
        while (error.getCause() != null) error = error.getCause(); return error;
    }
    private static void authorizationRejected(Harness h, OrderedSaveAdmission.Submission original, String scopeReason) {
        // OrderedSaveAdmission deliberately exposes a bounded safe failure,
        // while the original scope future retains its precise rejection.
        var authority = h.authorizations.get(original.capture()); assertNotNull(authority);
        assertEquals(scopeReason, failure(authority).getMessage());
        var queueFailure = assertInstanceOf(OrderedSaveAdmission.AdmissionException.class, failure(original.completion()));
        assertEquals(OrderedSaveAdmission.Failure.AUTHORIZATION, queueFailure.failure());
    }
    void initialCutCaptureDrainsBeforeItsOwnFenceInsteadOfWaitingOnIt() throws Exception {
        var tasks = new ArrayDeque<Runnable>(); var h = new Harness(1, tasks::addLast); h.policy(11);
        var actual = emptyRaw(); var original = h.submit(actual, 11);
        // This exact fence depends on this exact old queue capture. Waiting for
        // it in the PREFIX decision would prevent the write that completes it.
        h.scope.attachInitialFence(original.completion());
        assertFalse(original.completion().toCompletableFuture().isDone());
        assertEquals(false, h.scope.status().get("initialFenceDone")); assertEquals(1, h.scope.pendingCaptures().size());
        var observed = h.scope.pendingCaptures().getFirst(); assertSame(original.capture(), observed.capture());
        tasks.removeFirst().run(); assertTrue(original.completion().toCompletableFuture().isDone());
        original.completion().toCompletableFuture().join(); assertEquals(1, h.writes.get());
        assertEquals(true, h.scope.status().get("initialFenceDone")); assertEquals(11, h.permit.get().forcedJournalSequence());
        assertEquals(observed.key(), h.scope.captureFor(original.capture()).orElseThrow().key());
        assertArrayEquals(actual, original.capture().payload()); assertEquals(0, h.lifetime.status().get("pending"));
    }
    void postCutOriginalCaptureWaitsUntilControlledFenceThenDrainsQuietly() throws Exception {
        var h = new Harness(0, Runnable::run); h.policy(12); var fence = new CompletableFuture<Void>(); h.scope.attachInitialFence(fence);
        var original = h.submit(emptyRaw(), 11); var observed = h.scope.pendingCaptures().getFirst();
        assertSame(original.capture(), observed.capture()); assertEquals(11, observed.key().forcedJournalSequence());
        assertFalse(original.completion().toCompletableFuture().isDone()); assertNull(h.permit.get()); assertEquals(0, h.writes.get());
        var callback = new AtomicBoolean(); original.completion().whenComplete((v, e) -> {
            assertFalse(Thread.holdsLock(h.scope)); assertFalse(Thread.holdsLock(h.lifetime)); callback.set(true);
        });
        fence.complete(null); original.completion().toCompletableFuture().join(); assertTrue(callback.get());
        assertEquals(1, h.writes.get()); assertEquals(12, h.permit.get().forcedJournalSequence());
        assertEquals(observed.key(), h.scope.captureFor(original.capture()).orElseThrow().key());
        assertEquals(original.capture().digest(), h.permit.get().digest()); assertEquals(0, h.lifetime.status().get("pending"));
    }
    void invalidRouteAndRegressingQuietAuthorityCannotAcquirePermit() throws Exception {
        var h = new Harness(0, Runnable::run); h.policy(10); h.scope.attachInitialFence(CompletableFuture.completedFuture(null));
        var original = h.submit(emptyRaw(), 11); authorizationRejected(h, original, "SCATTER_SCOPE_QUIET_REQUIRED");
        assertEquals(0, h.writes.get()); assertNull(h.permit.get()); assertEquals(0, h.lifetime.status().get("pending"));
        var wrong = new OrderedSaveAdmission(new OrderedSaveAdmission.Owner(UUID.randomUUID(), ROUTE.dimension(), "chunk"), 2, 1024, Runnable::run);
        var captured = wrong.submit(new OrderedSaveAdmission.Chunk(0, 0), UUID.randomUUID(), OrderedSaveAdmission.Kind.SNAPSHOT, new byte[]{1},
                c -> h.authorize(c, 11), c -> { h.writes.incrementAndGet(); return CompletableFuture.completedFuture(null); });
        authorizationRejected(h, captured, "SCATTER_SCOPE_CAPTURE_ROUTE"); assertEquals(0, h.writes.get());
        var zero = new Harness(0, Runnable::run); zero.policy(0); zero.scope.attachInitialFence(CompletableFuture.completedFuture(null));
        var noSequence = zero.submit(emptyRaw(), 11); authorizationRejected(zero, noSequence, "SCATTER_SCOPE_DECISION"); assertEquals(0, zero.writes.get());
    }
    void originalPendingCaptureWatermarkCannotBeReplacedAndPreparedQuietIsRejected() throws Exception {
        var h = new Harness(0, Runnable::run); h.policy(20); var fence = new CompletableFuture<Void>(); h.scope.attachInitialFence(fence);
        var original = h.submit(emptyRaw(), 11); var key = h.scope.pendingCaptures().getFirst().key();
        assertEquals("SCATTER_SCOPE_CAPTURE_KEY_CHANGED", failure(h.scope.authorize(original.capture(), 12)).getMessage());
        assertFalse(original.completion().toCompletableFuture().isDone()); assertEquals(key, h.scope.pendingCaptures().getFirst().key());
        h.scope.publishPolicy(new FoodScatterAdmissionScope.Policy(20, false, (c, k, b) -> decision(k, b, 20)));
        fence.complete(null); authorizationRejected(h, original, "SCATTER_SCOPE_QUIET_REQUIRED");
        assertEquals(0, h.writes.get()); assertNull(h.permit.get()); assertEquals(0, h.lifetime.status().get("pending"));
    }
    private static Object serviceFixture(boolean finish) throws Exception {
        return call(FoodScatterServiceAuthorityChecks.class, null, "fixture", new Class<?>[]{boolean.class}, finish);
    }
    private static FoodSourceScatterTestChecks.F original(Object f) throws Exception {
        return (FoodSourceScatterTestChecks.F) call(FoodScatterServiceAuthorityChecks.class, null, "original", new Class<?>[]{Object.class}, f);
    }
    private static byte[] finishedRaw(Object f) throws Exception {
        var p = (FoodScatterChildPickupPlan) call(FoodScatterServiceAuthorityChecks.class, null, "plan", new Class<?>[]{Object.class}, f);
        var pickup = original(f).index.childPickup(p.transactionId());
        return (byte[]) call(FoodScatterServiceAuthorityChecks.class, null, "raw", new Class<?>[]{Object.class, FoodEndpointReceipt.class, FoodInventoryImage.class, boolean.class},
                f, pickup.seal().targetAfter(), p.targetAfterImage(), false);
    }
    void finishedPolicyStillChecksActualFinancialRawBeforeTheSameBoundaryChoice() throws Exception {
        var f = serviceFixture(true); var index = original(f).index; var actual = finishedRaw(f);
        var serviceView = call(FoodScatterServiceAuthorityChecks.class, null, "view", new Class<?>[]{FoodTransactionJournalIndex.class}, index);
        var viewType = serviceView.getClass(); var h = new Harness(0, Runnable::run); var fence = new CompletableFuture<Void>(); h.scope.attachInitialFence(fence);
        h.scope.publishPolicy(new FoodScatterAdmissionScope.Policy(0, false, (c, k, b) -> {
            try { call(ownerClass, null, "authorizeFrozenCapture", new Class<?>[]{OrderedSaveAdmission.Capture.class, viewType}, c, serviceView); }
            catch (RuntimeException error) { throw error; } catch (Exception error) { throw new AssertionError(error); }
            return decision(k, b, index.sequence());
        }));
        var valid = h.submit(actual, index.sequence()); assertFalse(valid.completion().toCompletableFuture().isDone()); assertEquals(0, h.writes.get());
        fence.complete(null); valid.completion().toCompletableFuture().join(); assertEquals(1, h.writes.get());
        var bad = (byte[]) call(FoodScatterServiceAuthorityChecks.class, null, "remove", new Class<?>[]{byte[].class, UUID.class}, actual, original(f).plan.child(2).childUuid());
        failure(h.submit(bad, index.sequence()).completion()); assertEquals(1, h.writes.get());
        assertEquals(0, h.lifetime.status().get("pending")); assertArrayEquals(actual, valid.capture().payload());
    }
}
