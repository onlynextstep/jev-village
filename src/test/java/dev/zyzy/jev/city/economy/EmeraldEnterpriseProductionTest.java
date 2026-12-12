package dev.zyzy.jev.city.economy;

import java.util.UUID;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.*;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.BuiltinRegistries;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static dev.zyzy.jev.city.economy.EmeraldEnterpriseProductionState.*;

class EmeraldEnterpriseProductionTest {
    @Test void yieldSeedDropsPreservePrivateFoodAndRejectUnfundedOrUnstorableOutput() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldEnterpriseProductionChecks","yieldSeedDropsPreservePrivateFoodAndRejectUnfundedOrUnstorableOutput");
    }
    @Test void yieldSeedReloadKeepsNetCustodyAndRejectsGrossDeliveryOrModeChanges() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldEnterpriseProductionChecks","yieldSeedReloadKeepsNetCustodyAndRejectsGrossDeliveryOrModeChanges");
    }
    @Test void realParcelTransferPreservesPrivateAndNamedFood() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldEnterpriseProductionChecks","realParcelTransferPreservesPrivateAndNamedFood");
    }
    @Test void reloadRetainsSeedCustodyAndGrossDeliveryWithoutPrivateSeedRebate() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldEnterpriseProductionChecks","reloadRetainsSeedCustodyAndGrossDeliveryWithoutPrivateSeedRebate");
    }
    @Test void unearnedCompletionDuplicateAndConcurrentWorkerAreRejected() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldEnterpriseProductionChecks","unearnedCompletionDuplicateAndConcurrentWorkerAreRejected");
    }
    @Test void boundedRetirementKeepsUnpaidAndInTransit() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldEnterpriseProductionChecks","boundedRetirementKeepsUnpaidAndInTransit");
    }
}
class EmeraldEnterpriseProductionChecks {
    private static RegistryWrapper.WrapperLookup registries;
    static void initializeRegistries(){SharedConstants.createGameVersion();Bootstrap.initialize();registries=BuiltinRegistries.createWrapperLookup();}
    private Job approved() {return new Job(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),
            1,new BlockPos(2,64,2),new BlockPos(3,64,2),3,40,Stage.FETCH_SEED,0,0,0,0,0,"approved");}
    void yieldSeedDropsPreservePrivateFoodAndRejectUnfundedOrUnstorableOutput() {
        var worker=new SimpleInventory(8);var store=new SimpleInventory(2);
        var named=new ItemStack(Items.CARROT,3);named.set(DataComponentTypes.CUSTOM_NAME,Text.literal("private meals"));
        worker.setStack(0,new ItemStack(Items.CARROT,2));worker.setStack(1,named);
        var drops=java.util.List.of(new ItemStack(Items.CARROT,2),new ItemStack(Items.CARROT,3));
        var plan=dev.zyzy.jev.village.VillageFarmHarvest.planYieldSeed(worker,store,drops);
        assertNotNull(plan);assertEquals(5,plan.gross());assertEquals(4,plan.net());
        assertEquals(6,plan.after().getStack(0).getCount());assertTrue(ItemStack.areEqual(named,plan.after().getStack(1)));
        assertEquals(2,worker.getStack(0).getCount());assertTrue(store.isEmpty());assertEquals(2,drops.getFirst().getCount());
        assertEquals(4,EmeraldEnterpriseProduction.depositParcel(plan.after(),store,plan.net()));
        assertEquals(2,plan.after().getStack(0).getCount());assertEquals(4,store.getStack(0).getCount());
        assertNull(dev.zyzy.jev.village.VillageFarmHarvest.planYieldSeed(worker,store,java.util.List.of()));
        assertNull(dev.zyzy.jev.village.VillageFarmHarvest.planYieldSeed(worker,store,java.util.List.of(named)));
        assertNull(dev.zyzy.jev.village.VillageFarmHarvest.planYieldSeed(worker,store,java.util.List.of(new ItemStack(Items.POTATO,2))));
        var full=new SimpleInventory(1);full.setStack(0,new ItemStack(Items.CARROT,62));
        assertNull(dev.zyzy.jev.village.VillageFarmHarvest.planYieldSeed(worker,full,drops));
        assertEquals(62,full.getStack(0).getCount());assertEquals(2,worker.getStack(0).getCount());
        var zeroNet=dev.zyzy.jev.village.VillageFarmHarvest.planYieldSeed(worker,full,java.util.List.of(new ItemStack(Items.CARROT,1)));
        assertNotNull(zeroNet);assertEquals(0,zeroNet.net());assertEquals(2,zeroNet.after().getStack(0).getCount());
        for(int k=0;k<worker.size();k++)worker.setStack(k,new ItemStack(Items.STONE,64));
        assertNull(dev.zyzy.jev.village.VillageFarmHarvest.planYieldSeed(worker,store,drops));
    }
    void yieldSeedReloadKeepsNetCustodyAndRejectsGrossDeliveryOrModeChanges() {
        var old=approved();var owner=old.operator();
        var j=new Job(old.id(),old.enterprise(),old.city(),owner,owner,1,old.crop(),old.store(),0,40,
                Stage.HARVEST,0,0,0,0,0,"approved",SeedSource.HARVEST_YIELD);
        var state=new EmeraldEnterpriseProductionState();state.add(j);
        var pending=j.progress(Stage.DELIVERY,0,1,5,0,0,"harvested");state.update(pending);
        assertEquals(4,pending.cargo());assertEquals(4,pending.netOutput());
        var nbt=state.writeNbt(new NbtCompound(),registries);var restored=EmeraldEnterpriseProductionState.fromNbt(nbt,registries);
        assertEquals(pending,restored.job(j.id()));assertEquals(4,restored.cargo(owner));
        assertThrows(IllegalArgumentException.class,()->pending.progress(Stage.COMPLETE,0,1,5,5,0,"completed"));
        assertThrows(IllegalArgumentException.class,()->new Job(old.id(),old.enterprise(),old.city(),owner,old.worker(),1,old.crop(),old.store(),0,40,Stage.HARVEST,0,0,0,0,0,"approved",SeedSource.HARVEST_YIELD));
        var changed=new Job(j.id(),j.enterprise(),j.city(),owner,owner,1,j.crop(),j.store(),0,40,Stage.DELIVERY,1,1,5,0,0,"harvested");
        assertThrows(IllegalStateException.class,()->restored.update(changed));
        restored.update(pending.progress(Stage.COMPLETE,0,1,5,4,0,"completed"));assertEquals(0,restored.cargo(owner));
        assertThrows(IllegalStateException.class,()->restored.update(pending));
        var row=nbt.getList("jobs",net.minecraft.nbt.NbtElement.COMPOUND_TYPE).getCompound(0);row.remove("netOutput");
        assertThrows(IllegalArgumentException.class,()->EmeraldEnterpriseProductionState.fromNbt(nbt,registries));
        // Old schema1 records with no mode fields still mean pre-existing company seed and full gross delivery.
        var legacy=new EmeraldEnterpriseProductionState();legacy.add(old.progress(Stage.COMPLETE,1,1,5,5,0,"completed"));
        var legacyNbt=legacy.writeNbt(new NbtCompound(),registries);legacyNbt.putInt("schema",1);
        var legacyRow=legacyNbt.getList("jobs",net.minecraft.nbt.NbtElement.COMPOUND_TYPE).getCompound(0);legacyRow.remove("seedSource");legacyRow.remove("netOutput");
        assertEquals(SeedSource.COMPANY_STOCK,EmeraldEnterpriseProductionState.fromNbt(legacyNbt,registries).job(old.id()).seedSource());
        assertEquals(5,EmeraldEnterpriseProductionState.fromNbt(legacyNbt,registries).job(old.id()).netOutput());
        var noNet=j.progress(Stage.COMPLETE,0,1,1,0,0,"harvested");assertEquals(0,noNet.cargo());assertEquals(0,noNet.netOutput());
    }
    void realParcelTransferPreservesPrivateAndNamedFood() {
        var worker=new SimpleInventory(8);var store=new SimpleInventory(27);
        worker.setStack(0,new ItemStack(Items.CARROT,7));
        var named=new ItemStack(Items.CARROT,3);named.set(DataComponentTypes.CUSTOM_NAME,Text.literal("private meal"));worker.setStack(1,named);
        // Five gross enterprise carrots plus two old ordinary personal carrots. No gross-1 rebate.
        assertEquals(5,EmeraldEnterpriseProduction.depositParcel(worker,store,5));
        assertEquals(2,worker.getStack(0).getCount());assertEquals(named,worker.getStack(1));assertEquals(5,store.getStack(0).getCount());
        assertEquals(0,EmeraldEnterpriseProduction.depositParcel(worker,store,3));
        var full=new SimpleInventory(1);full.setStack(0,new ItemStack(Items.STONE,64));
        assertEquals(0,EmeraldEnterpriseProduction.depositParcel(worker,full,1));assertEquals(2,worker.getStack(0).getCount());
        // A withdrawn unused enterprise seed is returned without consuming the two personal carrots.
        worker.getStack(0).increment(1);assertEquals(1,EmeraldEnterpriseProduction.depositParcel(worker,store,1));
        assertEquals(2,worker.getStack(0).getCount());assertEquals(6,store.getStack(0).getCount());
    }
    void reloadRetainsSeedCustodyAndGrossDeliveryWithoutPrivateSeedRebate() {
        var state=new EmeraldEnterpriseProductionState();var j=approved();state.add(j);
        var seeded=j.progress(Stage.HARVEST,1,0,0,0,0,"seed-withdrawn");state.update(seeded);
        var reloaded=EmeraldEnterpriseProductionState.fromNbt(state.writeNbt(new NbtCompound(),registries),registries);
        assertEquals(seeded,reloaded.job(j.id()));assertEquals(1,reloaded.cargo(j.worker()));
        var delivery=seeded.progress(Stage.DELIVERY,1,1,5,2,0,"partial-delivery");reloaded.update(delivery);
        var second=EmeraldEnterpriseProductionState.fromNbt(reloaded.writeNbt(new NbtCompound(),registries),registries);
        assertEquals(3,second.cargo(j.worker()));assertEquals(5,second.job(j.id()).gross());assertEquals(1,second.job(j.id()).seedConsumed());
        second.update(delivery.progress(Stage.COMPLETE,1,1,5,5,0,"completed"));
        assertEquals(0,second.cargo(j.worker()));assertEquals(5,second.job(j.id()).delivered());
        assertTrue(second.job(j.id()).terminal());
        assertThrows(IllegalStateException.class,()->second.update(delivery));
        // An interrupt before harvesting retains the seed as protected cargo until its real return.
        var other=approved();second.add(other);second.update(other.progress(Stage.RETURNING,1,0,0,0,0,"interrupted"));
        assertEquals(1,second.cargo(other.worker()));second.update(other.progress(Stage.INTERRUPTED,1,0,0,0,1,"seed-returned"));
        assertEquals(0,second.cargo(other.worker()));
    }
    void unearnedCompletionDuplicateAndConcurrentWorkerAreRejected() {
        var state=new EmeraldEnterpriseProductionState();var j=approved();state.add(j);
        assertThrows(IllegalArgumentException.class,()->state.add(j));
        assertThrows(IllegalArgumentException.class,()->j.progress(Stage.COMPLETE,1,1,5,4,0,"completed"));
        assertThrows(IllegalArgumentException.class,()->j.progress(Stage.INTERRUPTED,1,0,0,0,0,"interrupted"));
        var other=new Job(UUID.randomUUID(),j.enterprise(),j.city(),j.operator(),j.worker(),1,j.crop().up(),j.store(),3,50,
                Stage.FETCH_SEED,0,0,0,0,0,"approved");
        assertThrows(IllegalStateException.class,()->state.add(other));
        assertEquals(1,state.jobs().size());
    }
    void boundedRetirementKeepsUnpaidAndInTransit() {
        var state=new EmeraldEnterpriseProductionState();UUID first=null;
        for(int i=0;i<MAX_JOBS;i++) {
            var j=approved().progress(Stage.COMPLETE,1,1,4,4,0,"completed");if(first==null)first=j.id();state.add(j);
        }
        assertFalse(state.hasCapacity(j->false));assertFalse(state.makeRoom(j->false));assertEquals(MAX_JOBS,state.jobs().size());
        UUID settled=first;
        assertTrue(state.hasCapacity(j->j.id().equals(settled)));assertTrue(state.makeRoom(j->j.id().equals(settled)));
        assertNull(state.job(settled));assertEquals(MAX_JOBS-1,state.jobs().size());
        var cargo=approved().progress(Stage.HARVEST,1,0,0,0,0,"seed-withdrawn");state.add(cargo);
        assertFalse(EmeraldEnterpriseProductionState.retireable(cargo,true));assertFalse(state.makeRoom(j->false));
        var own=approved();own=new Job(own.id(),own.enterprise(),own.city(),own.operator(),own.worker(),own.version(),own.crop(),
                own.store(),0,own.created(),Stage.COMPLETE,1,1,4,4,0,"completed");
        assertTrue(EmeraldEnterpriseProductionState.retireable(own,false));
        assertTrue(EmeraldEnterpriseProductionState.retireable(approved().progress(Stage.INTERRUPTED,0,0,0,0,0,"interrupted"),false));
    }
}
