package dev.zyzy.jev.city.economy;

import java.lang.reflect.Proxy;
import java.util.*;
import dev.zyzy.jev.city.durability.FoodInventoryGuard;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.inventory.Inventory;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class EmeraldAssetPendingTest {
    private void run(String name)throws Throwable {EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldAssetPendingChecks",name);}
    @Test void pendingDoesNotReadOrAcceptTemporaryNativeCargo()throws Throwable {run("pendingDoesNotReadOrAcceptTemporaryNativeCargo");}
    @Test void pendingPhysicalEmeraldsAreExcludedFromWealthAndRanking()throws Throwable {run("pendingPhysicalEmeraldsAreExcludedFromWealthAndRanking");}
    @Test void pendingPreservesActualCustodyLockWithoutUnlockingIt()throws Throwable {run("pendingPreservesActualCustodyLockWithoutUnlockingIt");}
    @Test void settledAuthorityObservesActualInventoryRatherThanAStoredBalance()throws Throwable {run("settledAuthorityObservesActualInventoryRatherThanAStoredBalance");}
}

/** Tests the production pending/count boundary and real native inventories;
 * passing a boolean here does not establish actual owner/runtime verification. */
class EmeraldAssetPendingChecks {
    static void initializeRegistries(){SharedConstants.createGameVersion();Bootstrap.initialize();}
    private static final UUID SCOPE=UUID.randomUUID(),CITY=UUID.randomUUID();
    private static EmeraldAccountRegistryState.Account account(){var uuid=UUID.randomUUID();return new EmeraldAccountRegistryState.Account(UUID.randomUUID(),EmeraldAccountRegistryState.Kind.PERSONAL,CITY,uuid,UUID.randomUUID(),UUID.randomUUID(),"minecraft:overworld",uuid,null,null);}
    private static EmeraldAccountService.Observation observe(EmeraldAccountRegistryState.Account account,Inventory inv,boolean pending){return EmeraldAccountService.observeInventory(SCOPE,account,40,"farmer",inv,true,pending);}
    void pendingDoesNotReadOrAcceptTemporaryNativeCargo(){
        var inv=(Inventory)Proxy.newProxyInstance(getClass().getClassLoader(),new Class<?>[]{Inventory.class},(proxy,method,args)->{
            return switch(method.getName()){case "size"->8;case "hashCode"->System.identityHashCode(proxy);case "equals"->proxy==args[0];default->throw new AssertionError("pending cargo must not be read: "+method.getName());};
        });
        var value=observe(account(),inv,true);assertFalse(value.known());assertNull(value.emeraldCount());assertTrue(value.emeraldSlots().isEmpty());assertEquals("asset-transaction-pending",value.reason());assertEquals("unverified",value.persistence());assertEquals(8,value.inventorySize());
    }
    void pendingPhysicalEmeraldsAreExcludedFromWealthAndRanking(){
        var temp=new SimpleInventory(8);temp.setStack(0,new ItemStack(Items.EMERALD,13));
        var actual=new SimpleInventory(8);actual.setStack(2,new ItemStack(Items.EMERALD,5));
        var pending=observe(account(),temp,true);var known=observe(account(),actual,false);
        var wealth=EmeraldAccountService.aggregate(List.of(pending,known));assertNull(wealth.total());assertEquals(5,wealth.knownSubtotal());assertFalse(wealth.complete());assertEquals(List.of(known),wealth.ranking());assertEquals(List.of(pending),wealth.unknown());assertEquals(13,temp.getStack(0).getCount());
    }
    void pendingPreservesActualCustodyLockWithoutUnlockingIt(){
        var inv=new SimpleInventory(8);try(var lease=FoodInventoryGuard.acquire(UUID.randomUUID(),UUID.randomUUID(),inv)){
            var value=observe(account(),inv,true);assertTrue(value.custodyLocked());assertTrue(lease.covers(inv));assertFalse(FoodInventoryGuard.operationAllowed(inv));
        }
        assertTrue(FoodInventoryGuard.operationAllowed(inv));assertFalse(observe(account(),inv,true).custodyLocked());
    }
    void settledAuthorityObservesActualInventoryRatherThanAStoredBalance(){
        var inv=new SimpleInventory(8);var account=account();inv.setStack(0,new ItemStack(Items.EMERALD,13));
        assertNull(observe(account,inv,true).emeraldCount());assertEquals(13L,observe(account,inv,false).emeraldCount());
        inv.setStack(0,new ItemStack(Items.EMERALD,2));assertEquals(2L,observe(account,inv,false).emeraldCount());assertEquals(2,inv.getStack(0).getCount());
    }
}
