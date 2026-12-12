package dev.zyzy.jev.city.durability;

import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Supplier;
import net.minecraft.entity.Entity;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.BuiltinRegistries;
import net.minecraft.registry.RegistryWrapper;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FoodScatterChildPickupMutationTest {
    private void run(String name) throws Throwable { MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodScatterChildPickupMutationChecks", name); }
    @Test void prepareAloneDoesNotAuthorizeEitherNativeLeg() throws Throwable { run("prepareAloneDoesNotAuthorizeEitherNativeLeg"); }
    @Test void exactCommittedHeadIsRequiredAndCanonicalDecodeIsAccepted() throws Throwable { run("exactCommittedHeadIsRequiredAndCanonicalDecodeIsAccepted"); }
    @Test void sourceRemovalNeedsForcedIntentAndCurrentBootTargetProof() throws Throwable { run("sourceRemovalNeedsForcedIntentAndCurrentBootTargetProof"); }
    @Test void sealedTransactionsCannotExecuteEitherLegAgain() throws Throwable { run("sealedTransactionsCannotExecuteEitherLegAgain"); }
    @Test void ordinaryLeaseNeverCreatesPickupCapability() throws Throwable { run("ordinaryLeaseNeverCreatesPickupCapability"); }
    @Test void targetScopeSelectsOnlyOneInventoryAndNeverUnlocksNativeOperations() throws Throwable { run("targetScopeSelectsOnlyOneInventoryAndNeverUnlocksNativeOperations"); }
    @Test void readOnlyWrongPhaseAndStaleHeadCannotGrantInventoryWrites() throws Throwable { run("readOnlyWrongPhaseAndStaleHeadCannotGrantInventoryWrites"); }
    @Test void exceptionsRetireTheSelectedLeaseScopeAndCapabilityIsThreadConfined() throws Throwable { run("exceptionsRetireTheSelectedLeaseScopeAndCapabilityIsThreadConfined"); }
    @Test void missingActualEntitiesFailClosedBeforeAnyInventoryMutation() throws Throwable { run("missingActualEntitiesFailClosedBeforeAnyInventoryMutation"); }
}

/** Native inventory/guard tests and real immutable frame replay. Reflection
 * exercises private process-local scope isolation only; it does not create an
 * exposed runtime capability or constitute a live entity/native-save proof. */
class FoodScatterChildPickupMutationChecks {
    private static RegistryWrapper.WrapperLookup lookup;
    static void initializeRegistries() {
        FoodScatterChildPickupModelChecks.initializeRegistries(); lookup = BuiltinRegistries.createWrapperLookup();
    }
    private static final class Replay {
        final Object fixture;
        final Object scatter;
        Replay() throws Exception {
            var type = Class.forName("dev.zyzy.jev.city.durability.FoodScatterChildPickupModelChecks$Fixture");
            var constructor = type.getDeclaredConstructor(); constructor.setAccessible(true); fixture = constructor.newInstance();
            scatter = field(fixture, "f");
        }
        FoodScatterChildPickupPlan plan() throws Exception { return (FoodScatterChildPickupPlan)field(fixture, "plan"); }
        FoodTransactionJournalIndex index() throws Exception { return (FoodTransactionJournalIndex)field(scatter, "index"); }
        FoodTransactionJournalIndex.ChildPickup current() throws Exception { return index().childPickup(plan().transactionId()); }
        void step(String method) throws Throwable { invoke(fixture, method); }
        void open() throws Throwable { invoke(scatter, "open"); }
        Supplier<FoodTransactionJournalIndex> supplier() { return () -> { try { return index(); } catch(Exception e) { throw new IllegalStateException(e); } }; }
    }
    private static Object field(Object instance, String name) throws Exception {
        var f = instance.getClass().getDeclaredField(name); f.setAccessible(true); return f.get(instance);
    }
    private static void invoke(Object instance, String name) throws Throwable {
        var method = instance.getClass().getDeclaredMethod(name); method.setAccessible(true);
        try { method.invoke(instance); } catch(InvocationTargetException failure) { throw failure.getCause(); }
    }
    private static FoodTransactionJournalIndex.ChildPickup require(Replay r, FoodScatterChildPickupMutation.Phase phase) throws Exception {
        return FoodScatterChildPickupMutation.requireAuthority(r.index(), r.plan(), r.current().latestHash(), phase);
    }
    @SuppressWarnings("unchecked")
    private static ThreadLocal<Object> active() throws Exception {
        var f = FoodScatterChildPickupMutation.class.getDeclaredField("ACTIVE"); f.setAccessible(true); return (ThreadLocal<Object>)f.get(null);
    }
    /** Synthetic actor handles are null and are never passed to live execution.
     * Only the selected-inventory gate is exercised with actual native stacks. */
    private static Object gate(Replay r, SimpleInventory target, FoodInventoryGuard.Lease lease,
            FoodScatterChildPickupMutation.Phase phase, boolean readOnly, String head) throws Exception {
        var type = Class.forName("dev.zyzy.jev.city.durability.FoodScatterChildPickupMutation$Capability");
        var constructor = type.getDeclaredConstructors()[0]; constructor.setAccessible(true);
        return constructor.newInstance(null, null, target, new ItemStack(Items.CARROT, 5), lease, phase, readOnly,
                r.plan(), r.supplier(), head, Thread.currentThread().threadId());
    }

    void prepareAloneDoesNotAuthorizeEitherNativeLeg() throws Throwable {
        var r = new Replay(); r.step("prepared");
        for(var phase : FoodScatterChildPickupMutation.Phase.values())
            assertThrows(IllegalStateException.class, () -> require(r, phase));
    }
    void exactCommittedHeadIsRequiredAndCanonicalDecodeIsAccepted() throws Throwable {
        var r = new Replay(); r.step("prepared"); r.step("commit");
        assertNotNull(require(r, FoodScatterChildPickupMutation.Phase.TARGET_INSERT));
        var decoded = FoodScatterChildPickupPlan.decode(r.plan().encode(), lookup);
        assertNotNull(FoodScatterChildPickupMutation.requireAuthority(r.index(), decoded, r.current().latestHash(), FoodScatterChildPickupMutation.Phase.TARGET_INSERT));
        assertThrows(IllegalStateException.class, () -> FoodScatterChildPickupMutation.requireAuthority(r.index(), r.plan(), "a".repeat(64), FoodScatterChildPickupMutation.Phase.TARGET_INSERT));
        var foreign = new Replay();
        assertThrows(IllegalStateException.class, () -> FoodScatterChildPickupMutation.requireAuthority(r.index(), foreign.plan(), r.current().latestHash(), FoodScatterChildPickupMutation.Phase.TARGET_INSERT));
    }
    void sourceRemovalNeedsForcedIntentAndCurrentBootTargetProof() throws Throwable {
        var r = new Replay(); r.step("prepared"); r.step("commit");
        assertThrows(IllegalStateException.class, () -> require(r, FoodScatterChildPickupMutation.Phase.SOURCE_REMOVE));
        r.step("target");
        assertThrows(IllegalStateException.class, () -> require(r, FoodScatterChildPickupMutation.Phase.SOURCE_REMOVE));
        r.step("removal"); assertNotNull(require(r, FoodScatterChildPickupMutation.Phase.SOURCE_REMOVE));
        assertThrows(IllegalStateException.class, () -> require(r, FoodScatterChildPickupMutation.Phase.TARGET_INSERT));
        r.open(); assertThrows(IllegalStateException.class, () -> require(r, FoodScatterChildPickupMutation.Phase.SOURCE_REMOVE));
        // Fixed old removal intent stays immutable; a fresh current-boot target
        // proof under that commitment is required before actual deletion.
    }
    void sealedTransactionsCannotExecuteEitherLegAgain() throws Throwable {
        var r = new Replay(); for(var method : List.of("prepared", "commit", "target", "removal", "absent", "finish")) r.step(method);
        for(var phase : FoodScatterChildPickupMutation.Phase.values())
            assertThrows(IllegalStateException.class, () -> require(r, phase));
    }
    void ordinaryLeaseNeverCreatesPickupCapability() throws Throwable {
        var target = new SimpleInventory(8);
        try(var lease = FoodInventoryGuard.acquire(UUID.randomUUID(), UUID.randomUUID(), target)) {
            assertThrows(IllegalStateException.class, () -> FoodInventoryGuard.withPickupTargetLease(lease, target, () -> fail("no capability")));
            FoodInventoryGuard.withEndpointLease(lease, target, () -> {
                assertFalse(FoodScatterChildPickupMutation.targetLeaseScopeAllowed(lease, target));
                assertFalse(FoodInventoryGuard.operationAllowed(target));
            });
        }
    }
    void targetScopeSelectsOnlyOneInventoryAndNeverUnlocksNativeOperations() throws Throwable {
        var r = new Replay(); r.step("prepared"); r.step("commit");
        var target = new SimpleInventory(8); var sibling = new SimpleInventory(8);
        try(var lease = FoodInventoryGuard.acquire(UUID.randomUUID(), r.plan().transactionId(), target, sibling)) {
            active().set(gate(r, target, lease, FoodScatterChildPickupMutation.Phase.TARGET_INSERT, false, r.current().latestHash()));
            try {
                assertFalse(FoodScatterChildPickupMutation.targetLeaseScopeAllowed(lease, sibling));
                FoodInventoryGuard.withPickupTargetLease(lease, target, () -> {
                    assertTrue(FoodInventoryGuard.writable(target)); assertFalse(FoodInventoryGuard.writable(sibling));
                    assertFalse(FoodInventoryGuard.operationAllowed(target));
                    assertTrue(target.addStack(new ItemStack(Items.CARROT, 5)).isEmpty());
                    assertThrows(IllegalStateException.class, lease::close);
                });
                assertEquals(5, target.getStack(0).getCount()); assertTrue(sibling.isEmpty());
                assertFalse(FoodInventoryGuard.writable(target));
            } finally { active().remove(); }
            assertFalse(FoodScatterChildPickupMutation.targetLeaseScopeAllowed(lease, target));
        }
    }
    void readOnlyWrongPhaseAndStaleHeadCannotGrantInventoryWrites() throws Throwable {
        var r = new Replay(); r.step("prepared"); r.step("commit"); var target = new SimpleInventory(8);
        try(var lease = FoodInventoryGuard.acquire(UUID.randomUUID(), r.plan().transactionId(), target)) {
            for(boolean readOnly : new boolean[]{true, false}) {
                active().set(gate(r, target, lease, readOnly ? FoodScatterChildPickupMutation.Phase.TARGET_INSERT : FoodScatterChildPickupMutation.Phase.SOURCE_REMOVE, readOnly, r.current().latestHash()));
                try { assertFalse(FoodScatterChildPickupMutation.targetLeaseScopeAllowed(lease, target)); }
                finally { active().remove(); }
            }
            active().set(gate(r, target, lease, FoodScatterChildPickupMutation.Phase.TARGET_INSERT, false, "a".repeat(64)));
            try { assertFalse(FoodScatterChildPickupMutation.targetLeaseScopeAllowed(lease, target)); }
            finally { active().remove(); }
            assertTrue(target.isEmpty());
        }
    }
    void exceptionsRetireTheSelectedLeaseScopeAndCapabilityIsThreadConfined() throws Throwable {
        var r = new Replay(); r.step("prepared"); r.step("commit"); var target = new SimpleInventory(8);
        try(var lease = FoodInventoryGuard.acquire(UUID.randomUUID(), r.plan().transactionId(), target); var executor = Executors.newSingleThreadExecutor()) {
            active().set(gate(r, target, lease, FoodScatterChildPickupMutation.Phase.TARGET_INSERT, false, r.current().latestHash()));
            try {
                assertThrows(IllegalArgumentException.class, () -> FoodInventoryGuard.withPickupTargetLease(lease, target, () -> {
                    assertThrows(IllegalStateException.class, () -> FoodInventoryGuard.withPickupTargetLease(lease, target, () -> fail("nested")));
                    throw new IllegalArgumentException("failed native leg");
                }));
                assertFalse(FoodInventoryGuard.writable(target));
                assertFalse(executor.submit(() -> FoodScatterChildPickupMutation.targetLeaseScopeAllowed(lease, target)).get(2, TimeUnit.SECONDS));
            } finally { active().remove(); }
            assertFalse(FoodScatterChildPickupMutation.targetLeaseScopeAllowed(lease, target));
        }
    }
    void missingActualEntitiesFailClosedBeforeAnyInventoryMutation() throws Throwable {
        var r = new Replay(); r.step("prepared"); r.step("commit"); var target = new SimpleInventory(8);
        try(var lease = FoodInventoryGuard.acquire(UUID.randomUUID(), r.plan().transactionId(), target)) {
            assertFalse(FoodScatterChildPickupMutation.probe(null, null, lease));
            assertThrows(IllegalStateException.class, () -> FoodScatterChildPickupMutation.insert(null, null, lease, r.plan(), r.supplier(), r.current().latestHash()));
            assertThrows(IllegalStateException.class, () -> FoodScatterChildPickupMutation.remove(null, null, lease, r.plan(), r.supplier(), r.current().latestHash()));
            assertFalse(FoodScatterChildPickupMutation.gatherAllowed(null, ItemStack.EMPTY));
            assertFalse(FoodScatterChildPickupMutation.sourceRemovalAllowed(null, Entity.RemovalReason.DISCARDED));
            assertTrue(target.isEmpty()); assertFalse(FoodInventoryGuard.writable(target));
        }
    }
}
