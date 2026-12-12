package dev.zyzy.jev.city.durability;

import net.minecraft.inventory.Inventory;
import org.junit.jupiter.api.Test;
import java.lang.reflect.Proxy;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

class FoodInventoryGuardTest {
    private Inventory inventory() {
        return (Inventory) Proxy.newProxyInstance(Inventory.class.getClassLoader(),new Class<?>[]{Inventory.class},
            (proxy,method,args) -> switch(method.getName()) {
                case "equals" -> true; // Deliberately hostile value equality: locks must use identity.
                case "hashCode" -> 1;
                case "toString" -> "test inventory";
                default -> throw new AssertionError("guard must not read inventory or entity state");
            });
    }
    private FoodInventoryGuard.Lease acquire(Inventory... endpoints) {
        return FoodInventoryGuard.acquire(UUID.randomUUID(),UUID.randomUUID(),endpoints);
    }
    @Test void pairAcquisitionIsAtomicWhenSecondEndpointBusy() {
        var source=inventory();var target=inventory();
        try(var occupied=acquire(target)) {
            assertThrows(IllegalStateException.class,()->acquire(source,target));
            assertTrue(FoodInventoryGuard.writable(source));
            assertFalse(FoodInventoryGuard.writable(target));
        }
        try(var pair=acquire(source,target)) {
            assertFalse(FoodInventoryGuard.operationAllowed(source,target));
        }
        assertTrue(FoodInventoryGuard.operationAllowed(source,target));
    }
    @Test void equalInventoriesAreDistinctAndDuplicateEndpointUsesSingleLock() {
        var a=inventory();var b=inventory();
        try(var first=acquire(a,a);var second=acquire(b)) {
            assertTrue(first.covers(a));assertFalse(first.covers(b));
            assertTrue(second.covers(b));assertFalse(second.covers(a));
            assertFalse(FoodInventoryGuard.writable(a));assertFalse(FoodInventoryGuard.writable(b));
            FoodInventoryGuard.withLease(first,()->{
                assertTrue(FoodInventoryGuard.writable(a));assertFalse(FoodInventoryGuard.writable(b));
            });
        }
    }
    @Test void applicationBypassNeverAuthorizesNativeOperationOrOtherLease() {
        var source=inventory();var target=inventory();var other=inventory();
        try(var own=acquire(source,target);var unrelated=acquire(other)) {
            FoodInventoryGuard.withLease(own,()->{
                assertTrue(FoodInventoryGuard.writable(source));assertTrue(FoodInventoryGuard.writable(target));
                assertFalse(FoodInventoryGuard.operationAllowed(source,target));
                assertFalse(FoodInventoryGuard.writable(other));
                assertThrows(IllegalStateException.class,()->FoodInventoryGuard.withLease(unrelated,()->fail("nested")));
                assertThrows(IllegalStateException.class,own::close);
            });
            assertFalse(FoodInventoryGuard.writable(source));
        }
    }
    @Test void exceptionRetiresScopeAndClosedLeaseCannotUnlockReplacement() {
        var endpoint=inventory();var old=acquire(endpoint);
        assertThrows(IllegalArgumentException.class,()->FoodInventoryGuard.withLease(old,()->{throw new IllegalArgumentException();}));
        assertFalse(FoodInventoryGuard.writable(endpoint));old.close();
        try(var replacement=acquire(endpoint)) {
            old.close();assertFalse(FoodInventoryGuard.writable(endpoint));
            assertThrows(IllegalStateException.class,()->FoodInventoryGuard.withLease(old,()->fail("closed")));
        }
    }
    @Test void applicationIsThreadConfinedAndActiveLeaseCannotBeClosedByAnotherThread() throws Exception {
        var endpoint=inventory();
        try(var lease=acquire(endpoint);var executor=Executors.newSingleThreadExecutor()) {
            assertTrue(executor.submit(()->{
                try { FoodInventoryGuard.withLease(lease,()->{}); return false; }
                catch(IllegalStateException expected) { return true; }
            }).get(2,TimeUnit.SECONDS));
            FoodInventoryGuard.withLease(lease,()->{
                try { assertTrue(executor.submit(()->{
                    assertFalse(FoodInventoryGuard.writable(endpoint));
                    try { lease.close(); return false; } catch(IllegalStateException expected) { return true; }
                }).get(2,TimeUnit.SECONDS)); }
                catch(Exception failure) { throw new AssertionError(failure); }
            });
            assertFalse(lease.closed());
        }
    }
    @Test void capacityIsBoundedAndRejectedPairLeavesBothEndpointsFree() {
        List<Inventory> retained=new ArrayList<>();List<FoodInventoryGuard.Lease> leases=new ArrayList<>();
        try {
            for(int i=0;i<FoodInventoryGuard.MAX_LEASES;i++) {
                var a=inventory();var b=inventory();retained.add(a);retained.add(b);leases.add(acquire(a,b));
            }
            var a=inventory();var b=inventory();
            assertThrows(IllegalStateException.class,()->acquire(a,b));
            assertTrue(FoodInventoryGuard.operationAllowed(a,b));
            leases.removeLast().close();
            try(var replacement=acquire(a,b)) { assertFalse(FoodInventoryGuard.writable(a)); }
        } finally { leases.forEach(FoodInventoryGuard.Lease::close); }
    }
    @Test void malformedAcquisitionDoesNotLockEarlierEndpoint() {
        var endpoint=inventory();
        assertThrows(NullPointerException.class,()->acquire(endpoint,null));
        assertThrows(IllegalArgumentException.class,()->acquire());
        assertThrows(IllegalArgumentException.class,()->acquire(endpoint,inventory(),inventory()));
        assertTrue(FoodInventoryGuard.writable(endpoint));
    }
    @Test void selectedEndpointDoesNotAuthorizePairedEndpointOrNativeOperations() {
        var source=inventory();var target=inventory();
        try(var lease=acquire(source,target)) {
            FoodInventoryGuard.withEndpointLease(lease,source,()->{
                assertTrue(FoodInventoryGuard.writable(source));assertFalse(FoodInventoryGuard.writable(target));
                assertThrows(IllegalStateException.class,()->FoodInventoryGuard.requireWritable(target));
                assertFalse(FoodInventoryGuard.operationAllowed(source));assertFalse(FoodInventoryGuard.operationAllowed(target));
                assertThrows(IllegalStateException.class,lease::close);
            });
            assertFalse(FoodInventoryGuard.writable(source));assertFalse(FoodInventoryGuard.writable(target));
            FoodInventoryGuard.withLease(lease,()->{
                assertTrue(FoodInventoryGuard.writable(source));assertTrue(FoodInventoryGuard.writable(target));
            });
        }
    }
    @Test void selectedEndpointRejectsForeignIdentityNestedAndClosedScopesAndCleansUpFailures() {
        var source=inventory();var target=inventory();var foreign=inventory();
        var lease=acquire(source,target);
        try(var other=acquire(foreign)) {
            assertThrows(IllegalStateException.class,()->FoodInventoryGuard.withEndpointLease(lease,foreign,()->fail("foreign")));
            assertThrows(IllegalStateException.class,()->FoodInventoryGuard.withEndpointLease(lease,inventory(),()->fail("new identity")));
            assertThrows(IllegalArgumentException.class,()->FoodInventoryGuard.withEndpointLease(lease,source,()->{
                assertThrows(IllegalStateException.class,()->FoodInventoryGuard.withEndpointLease(lease,target,()->fail("nested same lease")));
                assertThrows(IllegalStateException.class,()->FoodInventoryGuard.withEndpointLease(other,foreign,()->fail("nested other lease")));
                assertThrows(IllegalStateException.class,()->FoodInventoryGuard.withLease(lease,()->fail("nested group")));
                throw new IllegalArgumentException("application failed");
            }));
            assertFalse(FoodInventoryGuard.writable(source));assertFalse(FoodInventoryGuard.writable(target));
            FoodInventoryGuard.withEndpointLease(lease,target,()->assertTrue(FoodInventoryGuard.writable(target)));
        } finally {lease.close();}
        try(var replacement=acquire(source)) {
            assertThrows(IllegalStateException.class,()->FoodInventoryGuard.withEndpointLease(lease,source,()->fail("closed")));
            assertFalse(FoodInventoryGuard.writable(source));
        }
    }
    @Test void endpointApplicationIsThreadConfinedAndKeepsWholeLeaseActive() throws Exception {
        var source=inventory();var target=inventory();
        try(var lease=acquire(source,target);var executor=Executors.newSingleThreadExecutor()) {
            assertTrue(executor.submit(()->{
                try {FoodInventoryGuard.withEndpointLease(lease,source,()->{});return false;}
                catch(IllegalStateException expected){return true;}
            }).get(2,TimeUnit.SECONDS));
            FoodInventoryGuard.withEndpointLease(lease,source,()->{
                try {assertTrue(executor.submit(()->{
                    assertFalse(FoodInventoryGuard.writable(source));assertFalse(FoodInventoryGuard.writable(target));
                    try {lease.close();return false;}catch(IllegalStateException expected){return true;}
                }).get(2,TimeUnit.SECONDS));}catch(Exception failure){throw new AssertionError(failure);}
            });
            assertFalse(lease.closed());
        }
    }
    @Test void reboundQuarantineEndpointAndRemainingOwnedEndpointStayIndependent() throws Exception {
        var source=inventory();var oldTarget=inventory();var reboundTarget=inventory();
        try(var owned=acquire(source,oldTarget);var quarantine=acquire(reboundTarget)) {
            // Deterministically retire only the unrelated weak key; no timing-dependent GC loop.
            var field=FoodInventoryGuard.Lease.class.getDeclaredField("keys");field.setAccessible(true);
            var keys=(List<?>)field.get(owned);
            ((java.lang.ref.WeakReference<?>)keys.get(1)).clear();
            assertThrows(IllegalStateException.class,()->FoodInventoryGuard.withLease(owned,()->fail("full group retired")));
            FoodInventoryGuard.withEndpointLease(owned,source,()->{
                assertTrue(FoodInventoryGuard.writable(source));assertFalse(FoodInventoryGuard.writable(reboundTarget));
            });
            FoodInventoryGuard.withEndpointLease(quarantine,reboundTarget,()->{
                assertTrue(FoodInventoryGuard.writable(reboundTarget));assertFalse(FoodInventoryGuard.writable(source));
            });
            assertFalse(FoodInventoryGuard.writable(source));assertFalse(FoodInventoryGuard.writable(reboundTarget));
        }
    }
}
