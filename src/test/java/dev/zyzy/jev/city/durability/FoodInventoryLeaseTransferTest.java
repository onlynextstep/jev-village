package dev.zyzy.jev.city.durability;

import net.minecraft.inventory.Inventory;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import org.junit.jupiter.api.Test;
import java.lang.reflect.Proxy;
import java.lang.ref.WeakReference;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import static org.junit.jupiter.api.Assertions.*;

/** Real process-local lease transitions. No entity, WAL or native save proof. */
class FoodInventoryLeaseTransferTest {
    private Inventory inventory() {
        return (Inventory)Proxy.newProxyInstance(Inventory.class.getClassLoader(),new Class<?>[]{Inventory.class},
                (p,m,a)->switch(m.getName()) {
                    case "equals" -> true;
                    case "hashCode" -> 1;
                    case "toString" -> "identity-only transfer endpoint";
                    default -> throw new AssertionError("handoff must not read or mutate native inventory");
                });
    }
    private FoodInventoryGuard.Lease acquire(Inventory... inventories) {
        return FoodInventoryGuard.acquire(UUID.randomUUID(),UUID.randomUUID(),inventories);
    }
    private FoodInventoryGuard.Lease transfer(FoodInventoryGuard.Lease lease,Inventory inventory) {
        return FoodInventoryGuard.transferEndpointLease(lease,inventory,UUID.randomUUID(),UUID.randomUUID());
    }
    @Test void replacesOnlyExactTokenAndOldCloseCannotUnlockNewOwner() {
        var inventory=inventory();var old=acquire(inventory);var owner=UUID.randomUUID();var tx=UUID.randomUUID();
        try(var next=FoodInventoryGuard.transferEndpointLease(old,inventory,owner,tx)) {
            assertTrue(old.closed());assertFalse(old.covers(inventory));assertFalse(next.closed());
            assertEquals(owner,next.owner());assertEquals(tx,next.transaction());assertTrue(next.covers(inventory));
            old.close();assertFalse(FoodInventoryGuard.operationAllowed(inventory));assertFalse(FoodInventoryGuard.writable(inventory));
            assertThrows(IllegalStateException.class,()->FoodInventoryGuard.withLease(old,()->fail("old token")));
            FoodInventoryGuard.withLease(next,()->{assertTrue(FoodInventoryGuard.writable(inventory));assertFalse(FoodInventoryGuard.operationAllowed(inventory));});
        }finally{old.close();}
        assertTrue(FoodInventoryGuard.operationAllowed(inventory));
    }
    @Test void equalForeignEndpointCannotReplaceOriginalHold() {
        var a=inventory();var equalB=inventory();try(var old=acquire(a);var other=acquire(equalB)) {
            assertThrows(IllegalStateException.class,()->transfer(old,equalB));assertFalse(old.closed());
            assertTrue(old.covers(a));assertTrue(other.covers(equalB));assertFalse(FoodInventoryGuard.operationAllowed(a,equalB));
        }
    }
    @Test void pairCannotBeSplitEvenIfUnselectedWeakEndpointRetired() throws Exception {
        var a=inventory();var b=inventory();try(var pair=acquire(a,b)) {
            assertThrows(IllegalStateException.class,()->transfer(pair,a));
            var field=FoodInventoryGuard.Lease.class.getDeclaredField("keys");field.setAccessible(true);
            ((WeakReference<?>)((List<?>)field.get(pair)).get(1)).clear();
            assertThrows(IllegalStateException.class,()->transfer(pair,a));assertFalse(pair.closed());assertTrue(pair.covers(a));
        }
    }
    @Test void scopeRejectsTransferAndPreservesOriginalSelectedPermission() {
        var a=inventory();try(var old=acquire(a)) {
            FoodInventoryGuard.withEndpointLease(old,a,()->{
                assertThrows(IllegalStateException.class,()->transfer(old,a));assertFalse(old.closed());assertTrue(FoodInventoryGuard.writable(a));
            });assertFalse(FoodInventoryGuard.writable(a));assertTrue(old.covers(a));
        }
    }
    @Test void anotherThreadsActiveScopeRejectsHandoffWithoutUnlock() throws Exception {
        var a=inventory();var b=inventory();var entered=new CountDownLatch(1);var release=new CountDownLatch(1);
        try(var old=acquire(a);var executor=Executors.newSingleThreadExecutor()) {
            var task=executor.submit(()->{try(var unrelated=acquire(b)){FoodInventoryGuard.withLease(unrelated,()->{
                entered.countDown();try{assertTrue(release.await(3,TimeUnit.SECONDS));}catch(InterruptedException e){throw new AssertionError(e);}
            });}});
            try{assertTrue(entered.await(3,TimeUnit.SECONDS));assertThrows(IllegalStateException.class,()->transfer(old,a));assertFalse(old.closed());assertTrue(old.covers(a));}
            finally{release.countDown();}task.get(3,TimeUnit.SECONDS);
            try(var next=transfer(old,a)){assertTrue(next.covers(a));assertFalse(FoodInventoryGuard.operationAllowed(a));}
        }
    }
    @Test void transferRequiresOriginalThread() throws Exception {
        var a=inventory();try(var old=acquire(a);var executor=Executors.newSingleThreadExecutor()) {
            assertTrue(executor.submit(()->{try{transfer(old,a);return false;}catch(IllegalStateException expected){return true;}}).get(3,TimeUnit.SECONDS));
            assertFalse(old.closed());assertTrue(old.covers(a));assertFalse(FoodInventoryGuard.operationAllowed(a));
        }
    }
    @Test void openFabricTransactionCannotChangeOwnerOrToken() {
        var a=inventory();try(var old=acquire(a)) {
            try(var transaction=Transaction.openOuter()) {assertThrows(IllegalStateException.class,()->transfer(old,a));assertFalse(old.closed());assertTrue(old.covers(a));}
            try(var next=transfer(old,a)){assertTrue(next.covers(a));}
        }
    }
    @Test void fullCapacityHandoffDoesNotConsumeAnotherLeaseSlot() {
        var endpoints=new ArrayList<Inventory>();var leases=new ArrayList<FoodInventoryGuard.Lease>();
        try {
            for(int i=0;i<FoodInventoryGuard.MAX_LEASES;i++){var a=inventory();endpoints.add(a);leases.add(acquire(a));}
            var next=transfer(leases.getFirst(),endpoints.getFirst());leases.set(0,next);
            assertTrue(next.covers(endpoints.getFirst()));assertThrows(IllegalStateException.class,()->acquire(inventory()));
        }finally{leases.forEach(FoodInventoryGuard.Lease::close);}
    }
    @Test void repeatedTransfersRemainLockedForConcurrentOperationQueries() throws Exception {
        var a=inventory();var current=acquire(a);var stop=new AtomicBoolean();var checks=new AtomicInteger();var started=new CountDownLatch(1);
        try(var executor=Executors.newSingleThreadExecutor()) {
            var observer=executor.submit(()->{assertFalse(FoodInventoryGuard.operationAllowed(a));checks.incrementAndGet();started.countDown();while(!stop.get()){assertFalse(FoodInventoryGuard.operationAllowed(a));assertFalse(FoodInventoryGuard.writable(a));checks.incrementAndGet();}});
            try{assertTrue(started.await(3,TimeUnit.SECONDS));for(int i=0;i<128;i++){var old=current;current=transfer(old,a);old.close();assertTrue(old.closed());assertTrue(current.covers(a));}}
            finally{stop.set(true);}observer.get(3,TimeUnit.SECONDS);assertTrue(checks.get()>0);
        }finally{current.close();}
    }
    @Test void nullOwnerOrTransactionAndStaleLeaseLeaveCurrentTokenUntouched() {
        var a=inventory();var old=acquire(a);
        assertThrows(NullPointerException.class,()->FoodInventoryGuard.transferEndpointLease(old,a,null,UUID.randomUUID()));
        assertThrows(NullPointerException.class,()->FoodInventoryGuard.transferEndpointLease(old,a,UUID.randomUUID(),null));
        assertTrue(old.covers(a));old.close();try(var next=acquire(a)){
            assertThrows(IllegalStateException.class,()->transfer(old,a));assertTrue(next.covers(a));assertFalse(FoodInventoryGuard.operationAllowed(a));
        }
    }
}
