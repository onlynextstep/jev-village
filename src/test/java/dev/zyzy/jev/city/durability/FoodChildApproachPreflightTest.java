package dev.zyzy.jev.city.durability;

import java.lang.reflect.InvocationTargetException;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.entity.Entity;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.BuiltinRegistries;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.text.Text;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.Vec3i;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FoodChildApproachPreflightTest {
    private void run(String method) throws Throwable {
        MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodChildApproachPreflightChecks", method);
    }
    @Test void distantApproachRangeDoesNotAuthorizeNativePickupArrival() throws Throwable { run("distantApproachRangeDoesNotAuthorizeNativePickupArrival"); }
    @Test void rangeIsFiniteThreeDimensionalAndBoundedAtSixteenMetres() throws Throwable { run("rangeIsFiniteThreeDimensionalAndBoundedAtSixteenMetres"); }
    @Test void readonlyGatherDoesNotUnlockEitherAssetLegOrChangeNativeImages() throws Throwable { run("readonlyGatherDoesNotUnlockEitherAssetLegOrChangeNativeImages"); }
    @Test void readonlyScopeRejectsNestingWrongPhaseAndOtherThreadAndClearsOnException() throws Throwable { run("readonlyScopeRejectsNestingWrongPhaseAndOtherThreadAndClearsOnException"); }
    @Test void approachingCargoStillNeedsWholeComponentExactNativeCapacity() throws Throwable { run("approachingCargoStillNeedsWholeComponentExactNativeCapacity"); }
    @Test void absentActualEntitiesCannotEnterApproachOrPickupProbe() throws Throwable { run("absentActualEntitiesCannotEnterApproachOrPickupProbe"); }
}

/** Actual fixed-version geometry, stack codecs and inventory guards. Private
 * readonly scopes are tested with synthetic null entity handles; no live-world
 * entity eligibility, gameplay Mixin, saved asset or native IO is claimed. */
class FoodChildApproachPreflightChecks {
    private static RegistryWrapper.WrapperLookup lookup;
    static void initializeRegistries() {
        SharedConstants.createGameVersion(); Bootstrap.initialize(); lookup = BuiltinRegistries.createWrapperLookup();
    }
    private static Object capability(SimpleInventory inventory, ItemStack cargo, FoodInventoryGuard.Lease lease,
            FoodScatterChildPickupMutation.Phase phase, boolean readonly, long thread) throws Exception {
        var type = Class.forName("dev.zyzy.jev.city.durability.FoodScatterChildPickupMutation$Capability");
        var constructor = type.getDeclaredConstructors()[0]; constructor.setAccessible(true);
        return constructor.newInstance(null, null, inventory, cargo, lease, phase, readonly, null, null, null, thread);
    }
    private static boolean gather(Object capability, BooleanSupplier callback) throws Throwable {
        var method = FoodScatterChildPickupMutation.class.getDeclaredMethod("withReadOnlyGather", capability.getClass(), BooleanSupplier.class);
        method.setAccessible(true);
        try { return (boolean)method.invoke(null, capability, callback); }
        catch (InvocationTargetException failure) { throw failure.getCause(); }
    }
    private static boolean gatherUnchecked(Object capability, BooleanSupplier callback) {
        try { return gather(capability, callback); }
        catch (RuntimeException | Error failure) { throw failure; }
        catch (Throwable failure) { throw new AssertionError(failure); }
    }
    private static FoodInventoryImage image(SimpleInventory inventory) { return FoodInventoryImage.capture(inventory, lookup); }
    private static FoodInventoryImage cargo(ItemStack stack) { return FoodInventoryImage.fromStacks(List.of(stack), lookup); }

    void distantApproachRangeDoesNotAuthorizeNativePickupArrival() {
        var actor = new Vec3d(15.5, -60, 1.5);
        var source = new Vec3d(23.5, -60, 1.5);
        var actorBox = new Box(15.2, -60, 1.2, 15.8, -58.05, 1.8);
        var distantBox = new Box(23.375, -60, 1.375, 23.625, -59.75, 1.625);
        var range = new Vec3i(1, 0, 1);
        assertTrue(FoodScatterChildPickupMutation.approachRangeEligible(actor, source));
        assertFalse(FoodScatterChildPickupMutation.pickupBoxEligible(actorBox, distantBox, range));
        var nearBox = new Box(16.375, -60, 1.375, 16.625, -59.75, 1.625);
        assertTrue(FoodScatterChildPickupMutation.pickupBoxEligible(actorBox, nearBox, range));
        // The original vertical expander is zero; approach distance cannot
        // convert a nonintersecting upper item into native arrival.
        var aboveBox = new Box(15.375, -57, 1.375, 15.625, -56.75, 1.625);
        assertTrue(FoodScatterChildPickupMutation.approachRangeEligible(actor, new Vec3d(15.5, -57, 1.5)));
        assertFalse(FoodScatterChildPickupMutation.pickupBoxEligible(actorBox, aboveBox, range));
    }
    void rangeIsFiniteThreeDimensionalAndBoundedAtSixteenMetres() {
        var actor = new Vec3d(-16, -60, -16);
        for (var delta : List.of(new Vec3d(16, 0, 0), new Vec3d(0, -16, 0), new Vec3d(0, 0, 16))) {
            assertTrue(FoodScatterChildPickupMutation.approachRangeEligible(actor, actor.add(delta)));
            assertFalse(FoodScatterChildPickupMutation.approachRangeEligible(actor, actor.add(delta.multiply(1.0000001))));
        }
        assertTrue(FoodScatterChildPickupMutation.approachRangeEligible(actor, actor));
        assertFalse(FoodScatterChildPickupMutation.approachRangeEligible(actor, actor.add(10, 10, 10)));
        assertFalse(FoodScatterChildPickupMutation.approachRangeEligible(null, actor));
        assertFalse(FoodScatterChildPickupMutation.approachRangeEligible(actor, null));
        for (double invalid : new double[]{Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) {
            for (var position : List.of(new Vec3d(invalid, 0, 0), new Vec3d(0, invalid, 0), new Vec3d(0, 0, invalid))) {
                assertFalse(FoodScatterChildPickupMutation.approachRangeEligible(actor, position));
                assertFalse(FoodScatterChildPickupMutation.approachRangeEligible(position, actor));
            }
        }
        assertFalse(FoodScatterChildPickupMutation.approachRangeEligible(new Vec3d(Double.MAX_VALUE, 0, 0), new Vec3d(-Double.MAX_VALUE, 0, 0)));
    }
    void readonlyGatherDoesNotUnlockEitherAssetLegOrChangeNativeImages() throws Throwable {
        var target = new SimpleInventory(8); target.setStack(7, new ItemStack(Items.EMERALD, 13));
        var source = new ItemStack(Items.CARROT, 5); source.set(DataComponentTypes.CUSTOM_NAME, Text.literal("original full cargo"));
        var before = image(target); var original = cargo(source);
        try (var lease = FoodInventoryGuard.acquire(UUID.randomUUID(), UUID.randomUUID(), target)) {
            var cap = capability(target, source, lease, FoodScatterChildPickupMutation.Phase.TARGET_INSERT, true, Thread.currentThread().threadId());
            for (boolean result : new boolean[]{true, false}) {
                assertEquals(result, gather(cap, () -> {
                    assertFalse(FoodInventoryGuard.writable(target)); assertFalse(FoodInventoryGuard.operationAllowed(target));
                    assertFalse(FoodScatterChildPickupMutation.targetLeaseScopeAllowed(lease, target));
                    assertFalse(FoodScatterChildPickupMutation.sourceRemovalAllowed(null, Entity.RemovalReason.DISCARDED));
                    assertThrows(IllegalStateException.class, () -> FoodInventoryGuard.withPickupTargetLease(lease, target, () -> fail("readonly cannot insert")));
                    return result;
                }));
                assertTrue(lease.covers(target)); assertArrayEquals(before.bytes(), image(target).bytes());
                assertArrayEquals(original.bytes(), cargo(source).bytes());
                assertFalse(FoodScatterChildPickupMutation.targetLeaseScopeAllowed(lease, target));
            }
        }
    }
    void readonlyScopeRejectsNestingWrongPhaseAndOtherThreadAndClearsOnException() throws Throwable {
        var target = new SimpleInventory(8); var source = new ItemStack(Items.CARROT, 5);
        try (var lease = FoodInventoryGuard.acquire(UUID.randomUUID(), UUID.randomUUID(), target); var executor = Executors.newSingleThreadExecutor()) {
            long thread = Thread.currentThread().threadId();
            var cap = capability(target, source, lease, FoodScatterChildPickupMutation.Phase.TARGET_INSERT, true, thread);
            assertTrue(gather(cap, () -> {
                assertFalse(gatherUnchecked(cap, () -> { fail("nested callback"); return true; }));
                try { assertFalse(executor.submit(() -> gatherUnchecked(cap, () -> { fail("cross-thread callback"); return true; })).get(2, TimeUnit.SECONDS)); }
                catch (Exception failure) { throw new AssertionError(failure); }
                return true;
            }));
            for (var invalid : List.of(
                    capability(target, source, lease, FoodScatterChildPickupMutation.Phase.SOURCE_REMOVE, true, thread),
                    capability(target, source, lease, FoodScatterChildPickupMutation.Phase.TARGET_INSERT, false, thread)))
                assertFalse(gather(invalid, () -> { fail("non-readonly callback"); return true; }));
            assertThrows(IllegalArgumentException.class, () -> gather(cap, () -> { throw new IllegalArgumentException("native canGather failed"); }));
            // A subsequent original readonly probe must work after the throw.
            assertTrue(gather(cap, () -> true));
            assertFalse(FoodInventoryGuard.writable(target)); assertTrue(target.isEmpty()); assertEquals(5, source.getCount());
        }
    }
    void approachingCargoStillNeedsWholeComponentExactNativeCapacity() {
        assertTrue(FoodScatterChildPickupMutation.approachRangeEligible(new Vec3d(0, -60, 0), new Vec3d(8, -60, 0)));
        var target = new SimpleInventory(8);
        for (int i = 0; i < 8; i++) target.setStack(i, new ItemStack(Items.IRON_INGOT, 64));
        var source = new ItemStack(Items.CARROT, 5); source.set(DataComponentTypes.CUSTOM_NAME, Text.literal("same original carrot"));
        var incompatible = new ItemStack(Items.CARROT, 60); incompatible.set(DataComponentTypes.CUSTOM_NAME, Text.literal("other carrot"));
        target.setStack(6, incompatible);
        var before = image(target); var original = cargo(source);
        assertTrue(FoodScatterWholePickup.targetAfter(original, before, lookup).isEmpty());
        var matching = source.copy(); matching.setCount(60); target.setStack(6, matching);
        assertTrue(FoodScatterWholePickup.targetAfter(original, image(target), lookup).isEmpty()); // four slots free units != whole five
        matching.setCount(59); target.setStack(6, matching);
        before = image(target);
        var after = FoodScatterWholePickup.targetAfter(original, before, lookup).orElseThrow();
        assertArrayEquals(before.bytes(), image(target).bytes()); assertArrayEquals(original.bytes(), cargo(source).bytes());
        var full = matching.copy(); full.setCount(64); target.setStack(6, full);
        assertArrayEquals(image(target).bytes(), after.bytes());
    }
    void absentActualEntitiesCannotEnterApproachOrPickupProbe() {
        var target = new SimpleInventory(8); target.setStack(0, new ItemStack(Items.CARROT, 2));
        var original = image(target);
        try (var lease = FoodInventoryGuard.acquire(UUID.randomUUID(), UUID.randomUUID(), target)) {
            assertFalse(FoodScatterChildPickupMutation.readonlyApproachProbe(null, null, lease));
            assertFalse(FoodScatterChildPickupMutation.probe(null, null, lease));
            assertFalse(FoodScatterChildPickupMutation.readonlyApproachProbe(null, null, null));
            assertFalse(FoodScatterChildPickupMutation.probe(null, null, null));
            assertArrayEquals(original.bytes(), image(target).bytes()); assertTrue(lease.covers(target));
        }
    }
}
