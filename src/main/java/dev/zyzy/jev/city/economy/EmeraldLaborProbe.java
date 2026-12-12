package dev.zyzy.jev.city.economy;

import dev.zyzy.jev.city.*;
import dev.zyzy.jev.village.*;
import java.util.*;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.block.entity.BarrelBlockEntity;

/** Explicit developer execution fixture. Never used as an economic decision or labor receipt. */
public final class EmeraldLaborProbe {
    private EmeraldLaborProbe() { }
    private static CityRegistryState.City city(ServerWorld world,String name) {
        if (!Boolean.parseBoolean(System.getenv("JEV_ECONOMY_LABOR_PROBE")))
            throw new IllegalStateException("economy-labor-probe-disabled");
        if (!world.getServer().isOnThread() || world!=world.getServer().getOverworld())
            throw new IllegalStateException("economy-overworld-server-thread-required");
        var cities=CityRegistryState.lookup(world);var city=cities==null?null:cities.find(name);
        if(city==null||!cities.writable()||city.leader()==null) throw new IllegalArgumentException("economy-labor-city-chief-required");
        return city;
    }
    public static Map<String,Object> harvest(ServerWorld world,String name,VillagerEntity worker,BlockPos crop) {
        var city=city(world,name);var treasury=EmeraldAccountRegistryState.lookup(world).treasury(city.id());
        if(treasury==null||!CityFoodScope.authorized(world,city.id(),city.leader(),worker,treasury.barrelPos(),crop)
                || !CityFoodScope.visible(world,worker,crop) || !CityFoodScope.visible(world,worker,treasury.barrelPos()))
            throw new IllegalStateException("economy-production-probe-unauthorized");
        int produced=VillageFarmHarvest.harvestLabor(world,worker,crop,treasury.barrelPos()); int moved=0;
        var barrel=(BarrelBlockEntity)world.getBlockEntity(treasury.barrelPos());
        int reserve=1;
        while (produced>1 && moved<produced-1) {
            int slot=EmeraldLaborCargo.slot(worker.getInventory(),reserve);
            if (slot<0) break;
            int slotReserve=EmeraldLaborCargo.slotReserve(worker.getInventory(),slot,reserve);
            int actual=VillageStoreTransfer.move(worker.getInventory(),slot,barrel,slotReserve,produced-1-moved);
            if (actual==0) break;
            moved+=actual;
        }
        return Map.of("decisionProvider","admin-test","economicReceipt",false,"actualGrossHarvest",produced,"seedConsumed",produced>0?1:0,"actualStored",moved);
    }
    /** Fixture cargo is explicit, not evidence of AI production or a real economic decision. */
    public static Map<String,Object> delivery(ServerWorld world,String name,VillagerEntity worker,int cargo,int wage) {
        var city=city(world,name);var registry=EmeraldAccountRegistryState.lookup(world);
        var treasury=registry==null?null:registry.treasury(city.id());var wallet=registry==null?null:registry.personal(worker.getUuid());
        var state=EmeraldLaborState.get(world);
        if(treasury==null||wallet==null||cargo<1||cargo>16||wage<1||wage>64||city.carrotPlots().isEmpty()
                ||state.cityBusy(city.id())||EmeraldLaborCargo.defaultCarrots(worker.getInventory())<cargo+1
                ||!CityFoodScope.authorized(world,city.id(),city.leader(),worker,treasury.barrelPos(),null))
            throw new IllegalStateException("economy-delivery-probe-unavailable");
        // This administrator fixture runs no planner. Its original API ledger is not reset.
        state.defer(city.id(),Long.MAX_VALUE);
        EmeraldLaborService.enable(world,name,true);
        var id=UUID.randomUUID();
        var contract=new EmeraldLaborState.Contract(id,city.id(),city.leader(),worker.getUuid(),treasury.accountId(),wallet.accountId(),
                city.carrotPlots().iterator().next(),treasury.barrelPos(),wage,world.getTime(),EmeraldLaborState.Stage.DELIVERY,cargo+1,0,"admin-delivery-test");
        state.put(contract);
        return Map.of("decisionProvider","admin-test","economicReceipt",false,"contract",contract.view());
    }
    public static Map<String,Object> sale(ServerWorld world,String name,UUID buyer,int carrots,int price,UUID request,long tick) {
        var city=city(world,name);var registry=EmeraldAccountRegistryState.lookup(world);
        var result=new LinkedHashMap<>(EmeraldPublicTradeService.trade(world,city.id(),city.leader(),buyer,registry.personal(buyer).accountId(),
                registry.treasury(city.id()).accountId(),carrots,price,request,tick));
        result.put("decisionProvider","admin-test");result.put("economicReceipt",false);return result;
    }
    public static Map<String,Object> approach(ServerWorld world,String name,VillagerEntity buyer,boolean interaction) {
        var city=city(world,name);var registry=EmeraldAccountRegistryState.lookup(world);
        if(registry==null||!(world.getEntity(city.leader()) instanceof VillagerEntity chief)
                ||registry.treasury(city.id())==null||registry.personal(buyer.getUuid())==null)
            throw new IllegalStateException("economy-purchase-navigation-unavailable");
        return EmeraldLaborService.approachProbe(world,city.id(),chief,buyer,registry.treasury(city.id()),registry.personal(buyer.getUuid()),interaction);
    }
}
