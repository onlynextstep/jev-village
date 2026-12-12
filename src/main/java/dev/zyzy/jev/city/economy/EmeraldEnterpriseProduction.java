package dev.zyzy.jev.city.economy;

import dev.zyzy.jev.city.*;
import dev.zyzy.jev.debug.VillagerDebugAccess;
import dev.zyzy.jev.village.VillageFarmHarvest;
import dev.zyzy.jev.village.VillageStoreTransfer;
import net.minecraft.block.Blocks;
import net.minecraft.block.CropBlock;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.*;
import java.util.*;
import static dev.zyzy.jev.city.economy.EmeraldEnterpriseProductionState.*;

/** Executes one model-approved private job with actual enterprise seed and vanilla crop drops. */
public final class EmeraldEnterpriseProduction {
    private EmeraldEnterpriseProduction() { }
    public record Result(boolean started,String reason,UUID jobId) { }
    public static Job job(ServerWorld world,UUID id) { var s=lookup(world);return s==null?null:s.job(id); }
    public static List<Job> jobs(ServerWorld world) { var s=lookup(world);return s==null?List.of():s.jobs(); }
    public static Job active(ServerWorld world,UUID worker) { var s=lookup(world);return s==null?null:s.active(worker); }
    public static boolean busy(ServerWorld world,UUID worker) { return active(world,worker)!=null; }
    public static int cargo(ServerWorld world,UUID worker) { var s=lookup(world);return s==null?0:s.cargo(worker); }
    private static void thread(ServerWorld w) {
        if (!w.getServer().isOnThread() || w!=w.getServer().getOverworld()) throw new IllegalStateException("economy-server-thread-required");
    }
    public static String preview(ServerWorld world,UUID enterpriseId,UUID operator,UUID worker) {
        return preview(world,enterpriseId,operator,worker,SeedSource.COMPANY_STOCK);
    }
    public static String previewYieldSeed(ServerWorld world,UUID enterpriseId,UUID operator) {
        return preview(world,enterpriseId,operator,operator,SeedSource.HARVEST_YIELD);
    }
    public static String previewHiredYieldSeed(ServerWorld world,UUID enterpriseId,UUID operator,UUID worker) {
        return preview(world,enterpriseId,operator,worker,SeedSource.HIRED_HARVEST_YIELD);
    }
    private static String preview(ServerWorld world,UUID enterpriseId,UUID operator,UUID worker,SeedSource source) {
        thread(world);
        var state=EmeraldEnterpriseState.lookup(world);var e=state==null?null:state.get(enterpriseId);
        if(e==null||!e.enabled())return "enterprise-unavailable";
        if(source==SeedSource.HARVEST_YIELD&&(!operator.equals(e.ownerId())||!operator.equals(e.operatorId())||!worker.equals(operator)))return "yield-seed-owner-required";
        if(source==SeedSource.HIRED_HARVEST_YIELD&&(worker.equals(e.ownerId())||worker.equals(e.operatorId())))return "yield-seed-employee-required";
        if(source==SeedSource.HIRED_HARVEST_YIELD&&!EmeraldEnterpriseBrainState.get(world).employment(e.id()))return "enterprise-employment-disabled";
        try { EmeraldEnterpriseState.authorize(world,e,operator); } catch(RuntimeException denied) {return "enterprise-authority";}
        var saved=lookup(world);
        if(saved!=null&&!saved.hasCapacity(j->EmeraldEnterpriseService.paid(world,j.id())))return "job-capacity";
        if(busy(world,worker))return "worker-busy";
        var actor=world.getEntity(worker);
        var cities=CityRegistryState.lookup(world);var city=cities==null?null:cities.residentOwner(worker);
        if(!(actor instanceof VillagerEntity v)||!v.isAlive()||v.isRemoved()||v.isBaby()||v.isAiDisabled()
                ||v.isSleeping()||v.hasCustomer()||city==null||!city.id().equals(e.cityId())||!city.allowsEdit(v.getBlockPos()))return "worker-unavailable";
        if(e.crops().isEmpty())return "crop-unavailable";
        var progress=lookup(world);
        String firstReason=null;
        for(var crop:e.crops()) {
            String reason;
            if(progress!=null&&progress.occupied(enterpriseId,crop))reason="crop-busy";
            else {
                var blocks=new LoadedBlockView(world);var block=blocks.getBlockState(crop);
                if(!blocks.complete())reason="crop-not-loaded";
                else if(!block.isOf(Blocks.CARROTS))reason="crop-unavailable";
                else if(!((CropBlock)block.getBlock()).isMature(block))reason="crop-growing";
                else {
                    String readiness=((VillagerDebugAccess)v).jev$enterpriseWorkReadiness(e.cityId(),e.workstation(),e.barrel(),crop);
                    if(!readiness.equals("ready"))reason="worker-"+readiness;
                    else {
                        try {
                            var store=inventory(world,e);
                            if(yieldSource(source)&&!VillageFarmHarvest.eligibleYieldSeed(world,v,crop,e.barrel()))reason="yield-seed-unavailable";
                            else if(source==SeedSource.COMPANY_STOCK&&EmeraldLaborCargo.seedSlot(store)<0)reason="enterprise-no-seed";
                            else if(EmeraldLaborCargo.defaultCarrots(v.getInventory())<0)reason="invalid-cargo";
                            else return "ready";
                        } catch(RuntimeException unavailable) {reason="enterprise-custody-unavailable";}
                    }
                }
            }
            if(firstReason==null)firstReason=reason;
        }
        return firstReason==null?"crop-unavailable":firstReason;
    }
    /** Current authorized crop ages only; random growth is not a promised harvest time. */
    static String observation(ServerWorld world,UUID enterpriseId,UUID operator,UUID worker) {
        String availability=preview(world,enterpriseId,operator,worker);
        var state=EmeraldEnterpriseState.lookup(world);var e=state==null?null:state.get(enterpriseId);
        if(e==null||!e.enabled()||availability.equals("enterprise-authority"))return availability;
        int known=0,min=Integer.MAX_VALUE,max=-1,maximumAge=0;
        for(var pos:e.crops()){
            var blocks=new LoadedBlockView(world);var block=blocks.getBlockState(pos);
            if(!blocks.complete()||!block.isOf(Blocks.CARROTS))continue;
            var crop=(CropBlock)block.getBlock();int age=crop.getAge(block);
            known++;min=Math.min(min,age);max=Math.max(max,age);maximumAge=crop.getMaxAge();
        }
        if(known==0)return availability+"; age=unknown";
        return availability+"; age="+min+".."+max+"/"+maximumAge
                +(known==e.crops().size()?"":"; known="+known+"/"+e.crops().size());
    }
    public static Result start(ServerWorld world,UUID enterpriseId,UUID operator,UUID worker,UUID id,int wage) {
        return start(world,enterpriseId,operator,worker,id,wage,SeedSource.COMPANY_STOCK);
    }
    public static Result startYieldSeed(ServerWorld world,UUID enterpriseId,UUID operator,UUID id) {
        return start(world,enterpriseId,operator,operator,id,0,SeedSource.HARVEST_YIELD);
    }
    public static Result startHiredYieldSeed(ServerWorld world,UUID enterpriseId,UUID operator,UUID worker,UUID id,int wage) {
        return start(world,enterpriseId,operator,worker,id,wage,SeedSource.HIRED_HARVEST_YIELD);
    }
    private static Result start(ServerWorld world,UUID enterpriseId,UUID operator,UUID worker,UUID id,int wage,SeedSource source) {
        thread(world);
        if(id==null||wage<0||wage>64||operator.equals(worker)&&wage!=0)return new Result(false,"invalid-job",id);
        if(source==SeedSource.HIRED_HARVEST_YIELD&&wage<1)return new Result(false,"positive-wage-required",id);
        if(job(world,id)!=null)return new Result(false,"duplicate-job",id);
        String reason=preview(world,enterpriseId,operator,worker,source);if(!reason.equals("ready"))return new Result(false,reason,id);
        var e=EmeraldEnterpriseState.lookup(world).get(enterpriseId);var v=(VillagerEntity)world.getEntity(worker);
        if(source==SeedSource.HIRED_HARVEST_YIELD) {
            try {
                var registry=EmeraldAccountRegistryState.lookup(world);
                var wallet=registry==null?null:registry.personal(worker);
                if(wallet==null)return new Result(false,"enterprise-wage-accounts-unavailable",id);
                EmeraldAccountService.paymentInventory(world,wallet);
                if(wage>EmeraldEnterpriseService.availableWages(world,e))return new Result(false,"enterprise-insufficient-unreserved-cash",id); }
            catch(RuntimeException unavailable){return new Result(false,"enterprise-wage-accounts-unavailable",id);}
        }
        BlockPos selected=null;
        for(var crop:e.crops()) {
            var block=new LoadedBlockView(world).getBlockState(crop);
            if(!get(world).occupied(e.id(),crop)&&block.isOf(Blocks.CARROTS)&&((CropBlock)block.getBlock()).isMature(block)
                    &&((VillagerDebugAccess)v).jev$canEnterpriseWork(e.cityId(),e.workstation(),e.barrel(),crop)
                    &&(!yieldSource(source)||VillageFarmHarvest.eligibleYieldSeed(world,v,crop,e.barrel()))){selected=crop;break;}
        }
        if(selected==null)return new Result(false,"farm-unavailable",id);
        var j=new Job(id,e.id(),e.cityId(),operator,worker,e.version(),selected,e.barrel(),wage,world.getTime(),
                yieldSource(source)?Stage.HARVEST:Stage.FETCH_SEED,0,0,0,0,0,"approved",source);
        try {
            if(!get(world).makeRoom(old->EmeraldEnterpriseService.paid(world,old.id())))return new Result(false,"job-capacity",id);
            get(world).add(j);
        }catch(RuntimeException rejected){return new Result(false,"job-capacity-or-busy",id);}
        if(!((VillagerDebugAccess)v).jev$assignEnterpriseWork(id)) {
            interrupt(world,id,"route-unavailable");return new Result(false,"route-unavailable",id);
        }
        return new Result(true,"started",id);
    }
    /** Reinstalls only a saved approved job, never starts new production or resets API budgets. */
    public static void tick(ServerWorld world) {
        thread(world);
        if(!world.getServer().getTickManager().shouldTick())return;
        if(world.getTime()%20!=0)return;
        for(var j:jobs(world))if(!j.terminal()&&world.getEntity(j.worker()) instanceof VillagerEntity v)
            ((VillagerDebugAccess)v).jev$assignEnterpriseWork(j.id());
    }
    static Inventory inventory(ServerWorld world,EmeraldEnterpriseState.Enterprise e) {
        var registry=EmeraldAccountRegistryState.lookup(world);var account=registry==null?null:registry.enterprise(e.id());
        if(account==null)throw new IllegalStateException("enterprise-account-unavailable");
        return EmeraldAccountService.paymentInventory(world,account);
    }
    public static boolean valid(ServerWorld world,Job j,VillagerEntity worker) {
        var enterprises=EmeraldEnterpriseState.lookup(world);var e=enterprises==null?null:enterprises.get(j.enterprise());
        var cities=CityRegistryState.lookup(world);var city=cities==null?null:cities.residentOwner(j.worker());
        if(e==null||!e.cityId().equals(j.city())||!e.barrel().equals(j.store())||!e.operatorId().equals(j.operator())
                ||city==null||!city.id().equals(j.city())||world.getEntity(j.worker())!=worker||!worker.isAlive()||worker.isBaby()
                ||worker.isAiDisabled()||!city.allowsEdit(worker.getBlockPos())||!city.allowsEdit(j.store()))return false;
        if(j.seedSource()==SeedSource.HIRED_HARVEST_YIELD&&(j.worker().equals(e.ownerId())||j.worker().equals(e.operatorId())))return false;
        // Returning actual property is still allowed when its business stops; no new harvesting is allowed.
        if(j.stage()==Stage.FETCH_SEED||j.stage()==Stage.HARVEST) {
            if(e.version()!=j.version()||!e.enabled()||!e.crops().contains(j.crop()))return false;
            try{EmeraldEnterpriseState.authorize(world,e,j.operator());}catch(RuntimeException denied){return false;}
        }
        try{inventory(world,e);}catch(RuntimeException unavailable){return false;}
        return true;
    }
    public static BlockPos target(Job j) {return j.stage()==Stage.HARVEST?j.crop():j.store();}
    /** Called at actual reach, on the controller's server Tick. Each successful stage has saved progress. */
    public static boolean advance(ServerWorld world,UUID id,VillagerEntity worker) {
        thread(world);var j=job(world,id);if(j==null||j.terminal()||!valid(world,j,worker))return false;
        var e=EmeraldEnterpriseState.lookup(world).get(j.enterprise());var store=inventory(world,e);
        if(worker.getPos().squaredDistanceTo(Vec3d.ofCenter(target(j)))>9)return false;
        if(j.stage()==Stage.FETCH_SEED) {
            int slot=EmeraldLaborCargo.seedSlot(store);if(slot<0)return false;
            int moved=VillageStoreTransfer.move(store,slot,worker.getInventory(),0,1);if(moved!=1)return false;
            get(world).update(j.progress(Stage.HARVEST,1,0,0,0,0,"seed-withdrawn"));return true;
        }
        if(j.stage()==Stage.HARVEST) {
            if(j.seedWithdrawn()!=(yieldSource(j.seedSource())?0:1)||j.seedConsumed()!=0||j.gross()!=0)return false;
            var statistics=EmeraldEnterpriseState.lookup(world);
            UUID seedEvent=UUID.nameUUIDFromBytes((id+":seed").getBytes(java.nio.charset.StandardCharsets.UTF_8));
            UUID grossEvent=UUID.nameUUIDFromBytes((id+":gross").getBytes(java.nio.charset.StandardCharsets.UTF_8));
            // Check bounded counters before real changes; actual randomized drops are recorded only afterward.
            if(!statistics.checkBusiness(e.id(),seedEvent,EmeraldEnterpriseState.Flow.SEED,1)
                    ||!statistics.checkBusiness(e.id(),grossEvent,EmeraldEnterpriseState.Flow.GROSS,64))return false;
            int gross=yieldSource(j.seedSource())?VillageFarmHarvest.harvestYieldSeed(world,worker,j.crop(),j.store()):VillageFarmHarvest.harvestLabor(world,worker,j.crop(),j.store());if(gross<=0) {
                if(yieldSource(j.seedSource())) {
                    interrupt(world,id,"yield-seed-harvest-refused");
                    EmeraldEnterpriseBrainState.get(world).event(world.getTime(),e.id(),j.worker(),j.seedSource()==SeedSource.HIRED_HARVEST_YIELD?"HIRE_YIELD":"HARVEST_RESEED","rejected-no-harvest","physical-result");
                }
                return false;
            }
            boolean noNet=j.seedSource()==SeedSource.HARVEST_YIELD&&gross==1;
            var harvested=j.progress(noNet?Stage.COMPLETE:Stage.DELIVERY,j.seedWithdrawn(),1,gross,0,0,"harvested");
            get(world).update(harvested);
            statistics.recordBusiness(e.id(),seedEvent,EmeraldEnterpriseState.Flow.SEED,1);
            statistics.recordBusiness(e.id(),grossEvent,EmeraldEnterpriseState.Flow.GROSS,gross);
            if(noNet)completion(world,e,harvested);
            return true;
        }
        if(j.stage()==Stage.DELIVERY||j.stage()==Stage.RETURNING) {
            int remaining=j.cargo();
            if(j.seedSource()==SeedSource.HIRED_HARVEST_YIELD&&j.stage()==Stage.DELIVERY&&j.netOutput()==0&&remaining==0) {
                var completed=j.progress(Stage.COMPLETE,0,1,j.gross(),0,0,"completed");
                get(world).update(completed);completion(world,e,completed);
                try{EmeraldEnterpriseService.pay(world,id);}catch(RuntimeException unpaid){ }
                return true;
            }
            if(remaining<=0)return false;
            int total=EmeraldLaborCargo.defaultCarrots(worker.getInventory());if(total<remaining)return false;
            // The protected parcel is fungible ordinary carrots. Leave all non-job units and all custom food.
            if(j.stage()==Stage.DELIVERY&&EmeraldEnterpriseState.lookup(world).stats(e.id()).delivered()>Long.MAX_VALUE-remaining)return false;
            int moved=depositParcel(worker.getInventory(),store,remaining);if(moved<=0)return false;
            if(j.stage()==Stage.DELIVERY) {
                int delivered=j.delivered()+moved;get(world).update(j.progress(delivered==j.netOutput()?Stage.COMPLETE:Stage.DELIVERY,
                        j.seedWithdrawn(),j.seedConsumed(),j.gross(),delivered,j.returned(),delivered==j.netOutput()?"completed":"partial-delivery"));
                EmeraldEnterpriseState.lookup(world).recordBusiness(e.id(),UUID.nameUUIDFromBytes((id+":delivery:"+delivered).getBytes(java.nio.charset.StandardCharsets.UTF_8)),EmeraldEnterpriseState.Flow.DELIVERY,moved);
                if(delivered==j.netOutput()) {
                    completion(world,e,job(world,id));
                }
                if(delivered==j.netOutput()&&j.wage()>0) {
                    // Pay at real full delivery while the worker is actually beside the cash barrel.
                    // A refused ordinary payment keeps the saved completion receipt for later retry.
                    try{EmeraldEnterpriseService.pay(world,id);}catch(RuntimeException unpaid){ }
                }
            } else {
                int returned=j.returned()+moved;get(world).update(j.progress(Stage.INTERRUPTED,j.seedWithdrawn(),j.seedConsumed(),j.gross(),j.delivered(),returned,"seed-returned"));
            }
            return true;
        }
        return false;
    }
    private static void completion(ServerWorld world,EmeraldEnterpriseState.Enterprise e,Job j) {
        String result="job="+j.id()+";gross="+j.gross()+";seed="+j.seedConsumed()+";delivered="+j.delivered();
        if(yieldSource(j.seedSource()))result+=";seedSource="+j.seedSource().name()+";net="+j.netOutput();
        var brain=EmeraldEnterpriseBrainState.get(world);
        brain.event(world.getTime(),e.id(),j.worker(),"JOB_COMPLETE",result,"physical-result");
        if(!j.operator().equals(j.worker()))brain.event(world.getTime(),e.id(),j.operator(),"JOB_COMPLETE",result,"physical-result");
    }
    /** Move only default-component enterprise cargo; leave old private and all custom-component food. */
    static int depositParcel(Inventory source,Inventory destination,int cargo) {
        if(cargo<=0||cargo>64)return 0;
        int total=EmeraldLaborCargo.defaultCarrots(source);if(total<cargo)return 0;
        int personal=total-cargo;int slot=EmeraldLaborCargo.slot(source,personal);if(slot<0)return 0;
        int reserve=EmeraldLaborCargo.slotReserve(source,slot,personal);
        return VillageStoreTransfer.move(source,slot,destination,reserve,cargo);
    }
    public static void interrupt(ServerWorld world,UUID id,String reason) {
        thread(world);var j=job(world,id);if(j==null||j.terminal())return;
        Stage next=j.gross()>0?Stage.DELIVERY:j.cargo()>0?Stage.RETURNING:Stage.INTERRUPTED;
        get(world).update(j.progress(next,j.seedWithdrawn(),j.seedConsumed(),j.gross(),j.delivered(),j.returned(),reason));
    }
}
