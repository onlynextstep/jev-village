package dev.zyzy.jev.city.durability;

import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.inventory.Inventory;
import org.junit.jupiter.api.Test;
import java.lang.reflect.Proxy;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

/** Real Fabric transaction lifecycles; the slot Mixin itself still requires runtime evidence. */
class FoodFabricLeaseInteropTest {
    private Inventory inventory() {
        return (Inventory) Proxy.newProxyInstance(Inventory.class.getClassLoader(),new Class<?>[]{Inventory.class},
                (proxy,method,args)->{throw new AssertionError("lease must not touch actual slots");});
    }
    private FoodInventoryGuard.Lease acquire(Inventory... endpoints) {
        return FoodInventoryGuard.acquire(UUID.randomUUID(),UUID.randomUUID(),endpoints);
    }
    @Test void openNestedAndAbortCallbacksCannotAcquireLeaseAndRejectedPairHasNoPartialLock() {
        var a=inventory();var b=inventory();boolean[] callback={false};
        try(var outer=Transaction.openOuter()) {
            assertThrows(IllegalStateException.class,()->acquire(a,b));
            try(var nested=outer.openNested()) {
                assertThrows(IllegalStateException.class,()->acquire(a,b));
                nested.commit();
            }
            outer.addCloseCallback((transaction,result)->{
                assertTrue(result.wasAborted());assertTrue(Transaction.isOpen());
                assertThrows(IllegalStateException.class,()->acquire(a,b));callback[0]=true;
            });
            assertTrue(FoodInventoryGuard.operationAllowed(a,b));
        }
        assertTrue(callback[0]);assertFalse(Transaction.isOpen());
        try(var lease=acquire(a,b)) { assertFalse(FoodInventoryGuard.operationAllowed(a,b)); }
    }
    @Test void commitAndFinalCallbacksCannotAcquireUntilAllSnapshotsAndFinalActionsComplete() {
        var endpoint=inventory();int[] callbacks={0};
        try(var transaction=Transaction.openOuter()) {
            transaction.addCloseCallback((closed,result)->{
                assertTrue(result.wasCommitted());assertTrue(Transaction.isOpen());
                assertThrows(IllegalStateException.class,()->acquire(endpoint));callbacks[0]++;
            });
            transaction.addOuterCloseCallback(result->{
                assertTrue(result.wasCommitted());assertTrue(Transaction.isOpen());
                assertThrows(IllegalStateException.class,()->acquire(endpoint));callbacks[0]++;
            });
            transaction.commit();
        }
        assertEquals(2,callbacks[0]);assertFalse(Transaction.isOpen());
        try(var lease=acquire(endpoint)) { assertFalse(FoodInventoryGuard.writable(endpoint)); }
    }
}
