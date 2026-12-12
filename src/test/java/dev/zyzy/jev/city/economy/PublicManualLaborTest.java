package dev.zyzy.jev.city.economy;

import java.lang.reflect.Field;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityPose;
import net.minecraft.entity.ai.brain.Schedule;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.passive.PassiveEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.village.VillagerProfession;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PublicManualLaborTest {
    @Test void personalManualRoleReportsActualProfessionWithoutTrainingOrChangingIt() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.PublicManualLaborChecks", "personalRole");
    }
    @Test void onlyCurrentAcceptedPublicContractCanReachManualHarvest() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.PublicManualLaborChecks", "acceptedContract");
    }
    @Test void employedAdultsRetainTheirProfessionWithoutOpeningOldHarvestRoutes() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.PublicManualLaborChecks", "employedAdults");
    }
    @Test void onlyAnUnexpiredHarvestedContractCanDeliverDuringIdle() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.PublicManualLaborChecks", "deliveryAcrossIdle");
    }
}

/** Native tracked profession/age; an uninitialized world supplies only the server-side age flag. */
class PublicManualLaborChecks {
    static void initializeRegistries(){SharedConstants.createGameVersion();Bootstrap.initialize();}
    private static Field field(Class<?> type,String name)throws Exception{var f=type.getDeclaredField(name);f.setAccessible(true);return f;}
    private static VillagerEntity resident(VillagerProfession profession)throws Exception{
        var access=field(sun.misc.Unsafe.class,"theUnsafe");
        var worker=(VillagerEntity)((sun.misc.Unsafe)access.get(null)).allocateInstance(VillagerEntity.class);
        field(Entity.class,"world").set(worker,((sun.misc.Unsafe)access.get(null)).allocateInstance(ServerWorld.class));
        field(Entity.class,"uuid").set(worker,UUID.randomUUID());
        var tracker=new DataTracker.Builder(worker);
        for(var row:java.util.Map.of("FLAGS",(Object)(byte)0,"AIR",300,"NAME_VISIBLE",false,"CUSTOM_NAME",Optional.empty(),
                "SILENT",false,"NO_GRAVITY",false,"POSE",EntityPose.STANDING,"FROZEN_TICKS",0).entrySet()){
            @SuppressWarnings("unchecked") var key=(TrackedData<Object>)field(Entity.class,row.getKey()).get(null);tracker.add(key,row.getValue());
        }
        var init=VillagerEntity.class.getDeclaredMethod("initDataTracker",DataTracker.Builder.class);init.setAccessible(true);init.invoke(worker,tracker);
        field(Entity.class,"dataTracker").set(worker,tracker.build());
        worker.setVillagerData(worker.getVillagerData().withProfession(profession));
        return worker;
    }
    void employedAdults()throws Exception{
        var capability=Class.forName("dev.zyzy.jev.city.economy.PublicManualLabor").getMethod("employedAdult",VillagerEntity.class);
        var worker=resident(VillagerProfession.FISHERMAN);var before=worker.getVillagerData();
        assertEquals(true,capability.invoke(null,worker),"An adult fisherman may have a public manual capability without becoming a farmer");
        assertEquals(before,worker.getVillagerData());
        var plot=new BlockPos(1,64,0);var store=new BlockPos(2,64,0);
        assertFalse(dev.zyzy.jev.village.VillageFarmHarvest.eligible(null,worker,plot,store));
        assertFalse(dev.zyzy.jev.village.VillageFarmHarvest.eligibleCity(null,worker,plot,store));
        assertFalse(dev.zyzy.jev.village.VillageFarmHarvest.eligibleYieldSeed(null,worker,plot,store));
        field(PassiveEntity.class,"breedingAge").setInt(worker,-1);assertEquals(false,capability.invoke(null,worker));
        assertEquals(false,capability.invoke(null,resident(VillagerProfession.NONE)));
        assertEquals(false,capability.invoke(null,resident(VillagerProfession.NITWIT)));
    }
    void acceptedContract()throws Exception{
        var gate=Class.forName("dev.zyzy.jev.city.economy.PublicManualLabor").getMethod("acceptedHarvest",
                EmeraldLaborState.class,UUID.class,UUID.class,long.class);
        var state=new EmeraldLaborState();var city=UUID.randomUUID();var actor=UUID.randomUUID();
        var accepted=new EmeraldLaborState.Contract(UUID.randomUUID(),city,UUID.randomUUID(),actor,UUID.randomUUID(),UUID.randomUUID(),
                new BlockPos(1,64,0),new BlockPos(2,64,0),3,100,EmeraldLaborState.Stage.HARVESTING,0,0,"accepted",
                dev.zyzy.jev.village.LaborSnapshot.SeedSource.HARVEST_YIELD);
        state.enable(city,true);state.put(accepted);
        assertSame(accepted,gate.invoke(null,state,accepted.id(),actor,100L));
        assertSame(accepted,gate.invoke(null,state,accepted.id(),actor,999L));
        assertNull(gate.invoke(null,state,accepted.id(),actor,1000L),"Original 900-tick harvest deadline is not renewed");
        assertNull(gate.invoke(null,state,accepted.id(),actor,99L));
        assertNull(gate.invoke(null,state,accepted.id(),UUID.randomUUID(),100L));
        assertNull(gate.invoke(null,state,UUID.randomUUID(),actor,100L));
        state.enable(city,false);assertNull(gate.invoke(null,state,accepted.id(),actor,100L));state.enable(city,true);
        for(var phase:java.util.List.of(EmeraldLaborState.Stage.OFFERED,EmeraldLaborState.Stage.DECLINED,EmeraldLaborState.Stage.CANCELLED)){
            state.put(accepted.phase(phase,0,0,"waiting"));assertNull(gate.invoke(null,state,accepted.id(),actor,100L));
        }
        state.put(accepted.phase(EmeraldLaborState.Stage.DELIVERY,3,0,"harvested"));
        assertNull(gate.invoke(null,state,accepted.id(),actor,100L),"An existing delivery cannot harvest another crop");
        state.put(accepted.phase(EmeraldLaborState.Stage.OWED,3,2,"stored"));
        assertNull(gate.invoke(null,state,accepted.id(),actor,100L));
    }
    void deliveryAcrossIdle() {
        var state = new EmeraldLaborState();
        var city = UUID.randomUUID();
        var actor = UUID.randomUUID();
        var harvest = new EmeraldLaborState.Contract(UUID.randomUUID(), city, UUID.randomUUID(), actor, UUID.randomUUID(), UUID.randomUUID(),
                new BlockPos(1,64,0), new BlockPos(2,64,0), 3, 106515, EmeraldLaborState.Stage.HARVESTING, 0, 0, "accepted",
                dev.zyzy.jev.village.LaborSnapshot.SeedSource.HARVEST_YIELD);
        state.enable(city, true);
        state.put(harvest);
        assertNull(PublicManualLabor.acceptedDelivery(state, harvest.id(), actor, 106999L));
        var delivery = harvest.phase(EmeraldLaborState.Stage.DELIVERY, 3, 0, "harvested");
        state.put(delivery);
        assertSame(delivery, PublicManualLabor.acceptedDelivery(state, delivery.id(), actor, 107000L));
        assertSame(delivery, PublicManualLabor.acceptedDelivery(state, delivery.id(), actor, 107715L));
        assertNull(PublicManualLabor.acceptedDelivery(state, delivery.id(), actor, 107716L));
        assertNull(PublicManualLabor.acceptedDelivery(state, delivery.id(), actor, 106514L));
        assertNull(PublicManualLabor.acceptedDelivery(state, delivery.id(), UUID.randomUUID(), 107000L));
        var schedule = Schedule.VILLAGER_DEFAULT;
        assertTrue(PublicManualLabor.deliveryActivity(schedule.getActivityForTime(10999), false));
        assertTrue(PublicManualLabor.deliveryActivity(schedule.getActivityForTime(11000), true));
        assertFalse(PublicManualLabor.deliveryActivity(schedule.getActivityForTime(11000), false));
        assertFalse(PublicManualLabor.deliveryActivity(schedule.getActivityForTime(12000), true));
        state.enable(city, false);
        assertNull(PublicManualLabor.acceptedDelivery(state, delivery.id(), actor, 107000L));
    }
    void personalRole()throws Exception{
        var observe=Class.forName("dev.zyzy.jev.city.economy.PublicManualLabor").getMethod("ownRole",VillagerEntity.class);
        var worker=resident(VillagerProfession.FISHERMAN);var profession=worker.getVillagerData();
        var role=(java.util.Map<?,?>)observe.invoke(null,worker);
        assertEquals("minecraft:fisherman",role.get("profession"));
        assertEquals("temporary-public-manual-job",role.get("role"));
        assertEquals(profession,worker.getVillagerData());
    }
}
