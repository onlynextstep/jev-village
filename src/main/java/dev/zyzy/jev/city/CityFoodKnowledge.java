package dev.zyzy.jev.city;

import dev.zyzy.jev.village.VillageChiefService;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.village.VillagerProfession;
import net.minecraft.world.World;
import java.util.*;

/** Server-thread received knowledge and temporary authorizations. Never an administrative ledger. */
public final class CityFoodKnowledge {
    private CityFoodKnowledge() { }
    private static final Map<MinecraftServer, Session> sessions = new IdentityHashMap<>();
    private static final class Session {
        final UUID world = UUID.randomUUID();
        final Map<UUID, Entry> cities = new HashMap<>();
    }
    private static final class Entry {
        final CityRegistryState.City boundary;
        final CityFoodReportBook book;
        final long epoch;
        CityFoodReportBook.Permit permit;
        UUID worker;
        CityFoodReportBook.Site crop, barrel;
        Entry(CityRegistryState.City city, UUID world, long epoch) {
            this.epoch=epoch;
            boundary = city;
            String members = city.residents().entrySet().stream().sorted(Map.Entry.comparingByKey())
                    .map(Object::toString).toList().toString();
            String scope = city.center()+":"+city.radius()+":"+members+":"+city.barrels()
                    +":"+city.carrotPlots()+":"+city.exclusions()+":"+city.foodEnabled()+":"+epoch;
            book = new CityFoodReportBook(new CityFoodReportBook.Scope(city.id(), city.leader(), world, scope));
        }
        boolean sameBoundary(CityRegistryState.City c) {
            return boundary.leader().equals(c.leader()) && boundary.foodEnabled()==c.foodEnabled()
                    && boundary.center().equals(c.center()) && boundary.radius()==c.radius()
                    && boundary.residents().equals(c.residents()) && boundary.barrels().equals(c.barrels())
                    && boundary.carrotPlots().equals(c.carrotPlots()) && boundary.exclusions().equals(c.exclusions());
        }
        void revoke() { if (permit!=null) permit.revoke(); permit=null; }
        void unavailable(UUID source) {
            book.discard(source);
            if (permit!=null && (permit.basis()==CityFoodReportBook.Basis.COMPLETE_CITY
                    || source.equals(worker) || source.equals(boundary.leader()))) revoke();
        }
    }
    private static Entry entry(ServerWorld world, CityRegistryState.City city) {
        if (city==null || city.leader()==null || !city.foodEnabled()
                || !world.getRegistryKey().equals(World.OVERWORLD) || !CityRegistryState.get(world).writable()) return null;
        Session session=sessions.computeIfAbsent(world.getServer(), ignored->new Session());
        Entry e=session.cities.get(city.id());
        long epoch=CityRegistryState.get(world).knowledgeEpoch(city.id());
        if(e==null || e.epoch!=epoch || !e.sameBoundary(city)) {
            if(e!=null)e.revoke();
            if(e==null && session.cities.size()>=16)return null;
            e=new Entry(city,session.world,epoch);session.cities.put(city.id(),e);
        }
        return e;
    }
    public static void release(MinecraftServer server) { sessions.remove(server); }
    public static void unloaded(ServerWorld world, UUID source) {
        Session s=sessions.get(world.getServer());if(s==null)return;
        var entries=s.cities.entrySet().iterator();
        while(entries.hasNext()) {
            Entry e=entries.next().getValue();
            if(Boolean.TRUE.equals(e.boundary.residents().get(source))) {
                e.unavailable(source);
                if(source.equals(e.boundary.leader()))entries.remove();
            }
        }
    }
    /** Called by the source resident's controller, before any inventory transfer in that tick. */
    public static void report(VillagerEntity resident) {
        if(!(resident.getWorld() instanceof ServerWorld world) || resident.age%40!=0
                || resident.isAiDisabled() || resident.isSleeping() || resident.hasCustomer()) return;
        var city=CityRegistryState.get(world).residentOwner(resident.getUuid());
        Entry e=entry(world,city);
        if(e==null || !resident.isAlive() || resident.isRemoved() || !city.contains(resident.getBlockPos()))return;
        var leader=world.getEntity(city.leader());
        if(!(leader instanceof VillagerEntity chief) || !CityFoodScope.leaderAvailable(chief)
                || chief.isAiDisabled() || chief.isSleeping() || chief.hasCustomer()
                || !chief.getCommandTags().contains(VillageChiefService.CHIEF_TAG)
                || !Boolean.TRUE.equals(city.residents().get(chief.getUuid()))
                || !city.contains(chief.getBlockPos()) || chief.squaredDistanceTo(resident)>24*24
                || !CityFoodScope.visibleResident(world,resident,chief)
                || !CityFoodScope.visibleResident(world,chief,resident))return;
        var food=((ResidentFoodAccess)resident).jev$foodState();
        int seed=resident.getVillagerData().getProfession()==VillagerProfession.FARMER?1:0;
        int cargo=dev.zyzy.jev.city.economy.EmeraldLaborState.publicCargo(world,city.id(),resident.getUuid());
        var portions=CityFoodItems.consumable(resident.getInventory(),seed,cargo);
        if(!food.writable() || !city.id().equals(food.city()) || portions==null)return;
        long tick=world.getTime();if(tick>Long.MAX_VALUE-CityFoodReportBook.REPORT_TTL)return;
        var p=resident.getBlockPos();boolean adult=!resident.isBaby();
        e.book.accept(new CityFoodReportBook.Report(e.book.scope(),resident.getUuid(),tick,tick,
                tick+CityFoodReportBook.REPORT_TTL,adult,portions.carrots(),adult&&food.pending(),p.getX(),p.getY(),p.getZ(),portions.total()),
                tick,city.residents().entrySet().stream().filter(Map.Entry::getValue)
                        .map(Map.Entry::getKey).collect(java.util.stream.Collectors.toSet()));
    }
    static CityFoodReportBook.Report latest(ServerWorld world, CityRegistryState.City city, UUID source) {
        Entry e=entry(world,city);return e==null?null:e.book.latest(source,world.getTime());
    }
    static void unavailable(ServerWorld world, CityRegistryState.City city, UUID source) {
        Entry e=entry(world,city);if(e!=null)e.unavailable(source);
    }
    /** Only identity/loaded-state checks here; hidden inventories are not refreshed. */
    private static boolean sourcesIntact(ServerWorld world, CityRegistryState.City city, Entry e) {
        boolean intact=true;
        for(var source:city.residents().entrySet()) {
            if(!source.getValue())continue;
            var loaded=world.getEntity(source.getKey());
            if(!(loaded instanceof VillagerEntity resident) || !resident.isAlive() || resident.isRemoved()
                    || !city.contains(resident.getBlockPos())) {
                e.unavailable(source.getKey());intact=false;
            }
        }
        return intact;
    }
    private static boolean chiefAvailable(ServerWorld world, CityRegistryState.City city, VillagerEntity chief) {
        return chief!=null && chief.getWorld()==world && chief.getUuid().equals(city.leader())
                && CityFoodScope.leaderAvailable(chief) && city.contains(chief.getBlockPos())
                && Boolean.TRUE.equals(city.residents().get(chief.getUuid()))
                && chief.getCommandTags().contains(VillageChiefService.CHIEF_TAG);
    }
    private static boolean workerKnown(ServerWorld world, CityRegistryState.City city, VillagerEntity chief, UUID worker) {
        return worker!=null && world.getEntity(worker) instanceof VillagerEntity resident
                && CityFoodObservation.visibleFoodPortions(world,city,chief,resident)!=null;
    }
    /** Current demand eligibility only; controllers retain personal, crop, worksite and path checks. */
    public static boolean farmAvailable(ServerWorld world, CityRegistryState.City city, VillagerEntity chief, UUID worker) {
        Entry e=entry(world,city);
        if(e==null || !chiefAvailable(world,city,chief) || !workerKnown(world,city,chief,worker))return false;
        var demand=CityFoodObservation.capture(world,city,chief);
        return CityFoodReportBook.farmBasis(demand,city.foodReplenishing(),
                demand.complete()&&sourcesIntact(world,city,e),true)!=null;
    }
    public static void refresh(ServerWorld world, CityRegistryState.City city, VillagerEntity chief) {
        Entry e=entry(world,city);if(e==null)return;
        if(!chiefAvailable(world,city,chief)){e.revoke();return;}
        if(e.permit!=null && !workerKnown(world,city,chief,e.worker))e.revoke();
        boolean intact=sourcesIntact(world,city,e);
        var evidence=CityFoodObservation.captureEvidence(world,city,chief);
        if(evidence.demand().complete() && intact) {
            boolean on=evidence.demand().nextReplenishing(city.foodReplenishing());
            CityRegistryState.get(world).setFoodReplenishing(city.name(),on);
            if(!on && e.permit!=null && e.permit.basis()==CityFoodReportBook.Basis.COMPLETE_CITY)e.revoke();
        } else if(e.permit!=null && e.permit.basis()==CityFoodReportBook.Basis.COMPLETE_CITY) {
            e.revoke();
        }
    }
    public static CityFoodReportBook.Permit issue(ServerWorld world, CityRegistryState.City city,
                                                 VillagerEntity chief, UUID worker, BlockPos crop, BlockPos barrel) {
        Entry e=entry(world,city);long tick=world.getTime();
        if(e==null || !chiefAvailable(world,city,chief) || !workerKnown(world,city,chief,worker)
                || tick>Long.MAX_VALUE-CityFoodReportBook.PERMIT_TTL || !sitesAvailable(world,city,chief,worker,crop,barrel))return null;
        if(e.permit!=null && e.permit.matches(e.book.scope(),e.worker,e.crop,e.barrel,tick))return null;
        var evidence=CityFoodObservation.captureEvidence(world,city,chief);
        var basis=CityFoodReportBook.farmBasis(evidence.demand(),city.foodReplenishing(),
                evidence.demand().complete()&&sourcesIntact(world,city,e),true);
        if(basis==null)return null;
        long expires=basis==CityFoodReportBook.Basis.LOCAL_WORKER?tick+CityFoodReportBook.PERMIT_TTL:
                Math.min(evidence.expiresTick(),tick+CityFoodReportBook.PERMIT_TTL);
        if(expires-tick<200)return null;
        e.worker=worker;e.crop=site(crop);e.barrel=site(barrel);
        e.permit=new CityFoodReportBook.Permit(e.book.scope(),worker,e.crop,e.barrel,tick,expires,e.book.revision(),basis);
        return e.permit;
    }
    private static boolean sitesAvailable(ServerWorld world, CityRegistryState.City city, VillagerEntity chief,
                                           UUID worker, BlockPos crop, BlockPos barrel) {
        if(crop==null || barrel==null || !(world.getEntity(worker) instanceof VillagerEntity resident))return false;
        var plot=CityRegistryState.get(world).cropPlot(city.id(),crop);
        return plot!=null && CityFoodScope.authorizedCrop(world,city.id(),chief.getUuid(),resident,barrel,crop,plot.type())
                && new LoadedBlockView(world).getBlockEntity(barrel) instanceof net.minecraft.block.entity.BarrelBlockEntity store
                && store.getLootTable()==null
                && dev.zyzy.jev.city.durability.FoodInventoryGuard.operationAllowed(store)
                && chief.getPos().squaredDistanceTo(Vec3d.ofCenter(crop))<=24*24
                && chief.getPos().squaredDistanceTo(Vec3d.ofCenter(barrel))<=24*24
                && CityFoodScope.visible(world,chief,crop) && CityFoodScope.visible(world,chief,barrel);
    }
    /** Validates the original unconsumed authorization; complete evidence cannot downgrade to local. */
    public static boolean valid(ServerWorld world, CityRegistryState.City city, VillagerEntity chief,
                                UUID worker, BlockPos crop, BlockPos barrel, CityFoodReportBook.Permit permit) {
        Entry e=entry(world,city);
        if(e==null || permit==null || e.permit!=permit || crop==null || barrel==null
                || !permit.matches(e.book.scope(),worker,site(crop),site(barrel),world.getTime()))return false;
        if(!chiefAvailable(world,city,chief) || !workerKnown(world,city,chief,worker)
                || !sitesAvailable(world,city,chief,worker,crop,barrel)){e.revoke();return false;}
        boolean known;
        if(permit.basis()==CityFoodReportBook.Basis.LOCAL_WORKER) {
            known=permit.knowledgeValid(null,false,false,true);
        } else {
            boolean intact=sourcesIntact(world,city,e);
            var demand=CityFoodObservation.capture(world,city,chief);
            known=permit.knowledgeValid(demand,city.foodReplenishing(),intact,true);
        }
        if(!known)e.revoke();
        return known && e.permit==permit;
    }
    public static boolean consume(ServerWorld world, CityRegistryState.City city, VillagerEntity chief,
                                   UUID worker, BlockPos crop, BlockPos barrel, CityFoodReportBook.Permit permit) {
        if(!valid(world,city,chief,worker,crop,barrel,permit))return false;
        Entry e=entry(world,city);
        return e!=null && e.permit==permit && permit.consume(e.book.scope(),worker,site(crop),site(barrel),world.getTime());
    }
    public static void finish(ServerWorld world, CityRegistryState.City city, CityFoodReportBook.Permit permit) {
        if(permit==null)return;permit.revoke();Entry e=entry(world,city);if(e!=null && e.permit==permit)e.permit=null;
    }
    private static CityFoodReportBook.Site site(BlockPos p) { return new CityFoodReportBook.Site(p.getX(),p.getY(),p.getZ()); }
}
