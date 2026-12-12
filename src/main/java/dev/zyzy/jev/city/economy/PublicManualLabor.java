package dev.zyzy.jev.city.economy;

import net.minecraft.entity.ai.brain.Activity;
import net.minecraft.entity.ai.brain.MemoryModuleType;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.village.VillagerProfession;
import java.util.UUID;
import dev.zyzy.jev.debug.LaborCandidateTrace.Trace;
import static dev.zyzy.jev.debug.LaborCandidateTrace.*;

/** Public paid manual capability, never a profession change or a work permission. */
public final class PublicManualLabor {
    public static final long DELIVERY_TICKS = 1200;

    private PublicManualLabor() { }

    public static java.util.Map<String,Object> ownRole(VillagerEntity worker) {
        return java.util.Map.of("profession",net.minecraft.registry.Registries.VILLAGER_PROFESSION
                .getId(worker.getVillagerData().getProfession()).toString(),"role","temporary-public-manual-job");
    }

    public static boolean employedAdult(VillagerEntity worker){return employedAdult(worker,null);}
    public static boolean employedAdult(VillagerEntity worker,Trace trace) {
        if(blocked(trace,"adult.workerAbsent",worker==null)||blocked(trace,"adult.notAlive",!worker.isAlive())||blocked(trace,"adult.removed",worker.isRemoved())
                ||blocked(trace,"adult.baby",worker.isBaby())||blocked(trace,"adult.noAI",worker.isAiDisabled())
                ||blocked(trace,"adult.sleeping",worker.isSleeping())||blocked(trace,"adult.customer",worker.hasCustomer()))return false;
        var profession=worker.getVillagerData().getProfession();if(trace!=null)fact(trace,"profession",String.valueOf(profession));
        return check(trace,"adult.employed",profession!=VillagerProfession.NONE)&&check(trace,"adult.notNitwit",profession!=VillagerProfession.NITWIT);
    }

    /** Voluntary paid work during native WORK or MEET, with this worker's matching POI. */
    public static boolean workTimeAndSite(VillagerEntity worker){return workTimeAndSite(worker,null);}
    public static boolean workTimeAndSite(VillagerEntity worker,Trace trace) {
        if(!(worker.getWorld() instanceof ServerWorld world)){check(trace,"work.serverWorld",false);return false;}
        var brain=worker.getBrain();
        var phase=brain.getSchedule().getActivityForTime((int)(world.getTimeOfDay()%24000L));if(trace!=null)fact(trace,"scheduledPhase",String.valueOf(phase));
        if(blocked(trace,"work.phaseNotWORKorMEET",phase!=Activity.WORK&&phase!=Activity.MEET)||!check(trace,"work.hasScheduledActivity",brain.hasActivity(phase)))return false;
        var site=brain.getOptionalRegisteredMemory(MemoryModuleType.JOB_SITE).orElse(null);if(trace!=null)fact(trace,"jobSite",String.valueOf(site));
        return check(trace,"work.jobSitePresent",site!=null)&&check(trace,"work.jobSiteDimension",site.dimension().equals(world.getRegistryKey()))
                &&check(trace,"work.jobSiteLoaded",world.isChunkLoaded(site.pos()))
                &&check(trace,"work.heldWorkstationMatches",world.getPointOfInterestStorage().test(site.pos(),worker.getVillagerData().getProfession().heldWorkstation()));
    }

    public static boolean deliveryActivity(Activity scheduled, boolean acceptedDelivery) {
        return scheduled == Activity.WORK || scheduled == Activity.MEET || acceptedDelivery && scheduled == Activity.IDLE;
    }

    public static EmeraldLaborState.Contract acceptedDelivery(EmeraldLaborState state, UUID id, UUID actor, long now) {
        var contract = state == null ? null : state.contract(id);
        return contract != null && state.enabled(contract.city()) && contract.worker().equals(actor)
                && contract.stage() == EmeraldLaborState.Stage.DELIVERY && contract.remaining() > 0
                && now >= contract.created() && now - contract.created() <= DELIVERY_TICKS ? contract : null;
    }

    /** A proposal, refusal, completed harvest or stale contract is never physical permission. */
    public static EmeraldLaborState.Contract acceptedHarvest(EmeraldLaborState state,UUID id,UUID actor,long now) {
        var c=state==null?null:state.contract(id);
        return c!=null&&state.enabled(c.city())&&c.worker().equals(actor)
                &&c.stage()==EmeraldLaborState.Stage.HARVESTING&&c.produced()==0&&c.delivered()==0
                &&now>=c.created()&&now-c.created()<900?c:null;
    }

    /** Resolve exact accepted endpoints and seed mode from current state; never caller-supplied terms. */
    public static EmeraldLaborState.Contract acceptedHarvest(ServerWorld world,VillagerEntity worker,UUID id) {
        if(world==null||worker==null||worker.getWorld()!=world||!world.getServer().isOnThread()
                ||world!=world.getServer().getOverworld()||!world.getServer().getTickManager().shouldTick())return null;
        var c=acceptedHarvest(EmeraldLaborState.lookup(world),id,worker.getUuid(),world.getTime());
        if(c==null||!employedAdult(worker)||!workTimeAndSite(worker)
                ||!dev.zyzy.jev.village.VillageChiefService.get(world.getServer()).remoteMode()
                ||!dev.zyzy.jev.city.CityFoodScope.authorized(world,c.city(),c.chief(),worker,c.store(),c.crop())
                ||worker.getPos().squaredDistanceTo(net.minecraft.util.math.Vec3d.ofCenter(c.crop()))>9)return null;
        var registry=EmeraldAccountRegistryState.lookup(world);
        var treasury=registry==null?null:registry.treasury(c.city());
        var wallet=registry==null?null:registry.personal(worker.getUuid());
        return treasury!=null&&wallet!=null&&c.treasury().equals(treasury.accountId())&&c.wallet().equals(wallet.accountId())
                &&c.city().equals(wallet.cityId())&&c.store().equals(treasury.barrelPos())?c:null;
    }
}
