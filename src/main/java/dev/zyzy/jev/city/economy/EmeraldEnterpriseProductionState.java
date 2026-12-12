package dev.zyzy.jev.city.economy;

import java.util.*;
import net.minecraft.datafixer.DataFixTypes;
import net.minecraft.nbt.*;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.PersistentState;

/** Ordinary saved progress for an approved real farm operation, never an item inventory. */
public final class EmeraldEnterpriseProductionState extends PersistentState {
    private static final String ID = "jev_emerald_enterprise_production_v1";
    private static final Type<EmeraldEnterpriseProductionState> TYPE = new Type<>(EmeraldEnterpriseProductionState::new,
            EmeraldEnterpriseProductionState::fromNbt, DataFixTypes.SAVED_DATA_COMMAND_STORAGE);
    public static final int MAX_JOBS = 64;
    public enum SeedSource { COMPANY_STOCK, HARVEST_YIELD, HIRED_HARVEST_YIELD }
    public static boolean yieldSource(SeedSource source) { return source==SeedSource.HARVEST_YIELD||source==SeedSource.HIRED_HARVEST_YIELD; }
    public enum Stage { FETCH_SEED, HARVEST, DELIVERY, RETURNING, COMPLETE, INTERRUPTED }
    public record Job(UUID id, UUID enterprise, UUID city, UUID operator, UUID worker, long version,
            BlockPos crop, BlockPos store, int wage, long created, Stage stage,
            int seedWithdrawn, int seedConsumed, int gross, int delivered, int returned, String outcome, SeedSource seedSource, int netOutput) {
        public Job(UUID id, UUID enterprise, UUID city, UUID operator, UUID worker, long version,
                BlockPos crop, BlockPos store, int wage, long created, Stage stage,
                int seedWithdrawn, int seedConsumed, int gross, int delivered, int returned, String outcome) {
            this(id,enterprise,city,operator,worker,version,crop,store,wage,created,stage,
                    seedWithdrawn,seedConsumed,gross,delivered,returned,outcome,SeedSource.COMPANY_STOCK,gross);
        }
        public Job(UUID id, UUID enterprise, UUID city, UUID operator, UUID worker, long version,
                BlockPos crop, BlockPos store, int wage, long created, Stage stage,
                int seedWithdrawn, int seedConsumed, int gross, int delivered, int returned, String outcome, SeedSource seedSource) {
            this(id,enterprise,city,operator,worker,version,crop,store,wage,created,stage,
                    seedWithdrawn,seedConsumed,gross,delivered,returned,outcome,seedSource,
                    yieldSource(seedSource)?gross-seedConsumed:gross);
        }
        public Job {
            boolean yield=yieldSource(seedSource),hired=seedSource==SeedSource.HIRED_HARVEST_YIELD;
            int output=yield?gross-seedConsumed:gross;
            if (id == null || enterprise == null || city == null || operator == null || worker == null
                    || version < 1 || crop == null || store == null || wage < 0 || wage > 64 || created < 0 || stage == null || seedSource==null
                    || seedWithdrawn < 0 || seedWithdrawn > 1 || seedConsumed < 0 || seedConsumed > 1
                    || !yield && seedConsumed>seedWithdrawn
                    || netOutput!=output || gross < 0 || gross > 64 || delivered < 0 || delivered > output || returned < 0
                    || returned > (yield?0:seedWithdrawn-seedConsumed) || outcome == null || !outcome.matches("[a-z-]{1,64}")
                    || yield && (seedWithdrawn!=0||stage==Stage.FETCH_SEED||stage==Stage.RETURNING)
                    || seedSource==SeedSource.HARVEST_YIELD && (wage!=0||!operator.equals(worker))
                    || hired && (wage<1||operator.equals(worker))
                    || gross > 0 && seedConsumed != 1 || stage == Stage.COMPLETE && (gross == 0 || delivered != output)
                    || stage == Stage.FETCH_SEED && (seedWithdrawn!=0 || seedConsumed!=0 || gross!=0)
                    || stage == Stage.HARVEST && (seedWithdrawn!=(yield?0:1) || seedConsumed!=0 || gross!=0)
                    || stage == Stage.DELIVERY && (gross==0||output==0&&!hired) || stage == Stage.RETURNING && (seedWithdrawn!=1 || gross!=0)
                    || stage == Stage.INTERRUPTED && gross>0
                    || stage == Stage.INTERRUPTED && seedWithdrawn - seedConsumed + gross - delivered - returned != 0)
                throw new IllegalArgumentException("economy-invalid-enterprise-job");
            crop = crop.toImmutable(); store = store.toImmutable();
        }
        public int cargo() { return seedWithdrawn - seedConsumed + gross - delivered - returned; }
        public boolean terminal() { return stage == Stage.COMPLETE || stage == Stage.INTERRUPTED; }
        public Job progress(Stage next, int withdrawn, int consumed, int harvest, int stored, int returnedSeed, String reason) {
            return new Job(id, enterprise, city, operator, worker, version, crop, store, wage, created,
                    next, withdrawn, consumed, harvest, stored, returnedSeed, reason,seedSource);
        }
        public Map<String,Object> view() {
            var m = new LinkedHashMap<String,Object>();
            m.put("id",id.toString()); m.put("enterprise",enterprise.toString()); m.put("worker",worker.toString());
            m.put("stage",stage.name()); m.put("wage",wage); m.put("seedWithdrawn",seedWithdrawn);
            m.put("seedConsumed",seedConsumed); m.put("grossProduced",gross); m.put("delivered",delivered);
            m.put("seedSource",seedSource.name()); m.put("netOutput",netOutput());
            m.put("returnedSeed",returned); m.put("cargo",cargo()); m.put("outcome",outcome); return m;
        }
    }
    private final LinkedHashMap<UUID,Job> jobs = new LinkedHashMap<>();
    public static EmeraldEnterpriseProductionState lookup(ServerWorld world) { return world.getPersistentStateManager().get(TYPE,ID); }
    public static EmeraldEnterpriseProductionState get(ServerWorld world) { return world.getPersistentStateManager().getOrCreate(TYPE,ID); }
    public Job job(UUID id) { return jobs.get(id); }
    public List<Job> jobs() { return List.copyOf(jobs.values()); }
    public Job active(UUID worker) { return jobs.values().stream().filter(j -> j.worker().equals(worker) && !j.terminal()).findFirst().orElse(null); }
    public boolean occupied(UUID enterprise,BlockPos crop) { return jobs.values().stream().anyMatch(j -> !j.terminal()
            && j.enterprise().equals(enterprise) && j.crop().equals(crop)); }
    public int cargo(UUID worker) { return jobs.values().stream().filter(j -> j.worker().equals(worker)).mapToInt(Job::cargo).sum(); }
    public static boolean retireable(Job job,boolean wagePaid) {
        return job!=null&&job.cargo()==0&&(job.stage()==Stage.INTERRUPTED
                ||job.stage()==Stage.COMPLETE&&(job.wage()==0||wagePaid));
    }
    public boolean hasCapacity(java.util.function.Predicate<Job> wagePaid) {
        return jobs.size()<MAX_JOBS||jobs.values().stream().anyMatch(j->retireable(j,wagePaid.test(j)));
    }
    /** Retire only settled ordinary results, retaining every wage debt and real parcel. */
    public boolean makeRoom(java.util.function.Predicate<Job> wagePaid) {
        if(jobs.size()<MAX_JOBS)return true;
        var first=jobs.values().stream().filter(j->retireable(j,wagePaid.test(j))).findFirst().orElse(null);
        if(first==null)return false;
        jobs.remove(first.id());markDirty();return true;
    }
    public void add(Job job) {
        if (jobs.containsKey(job.id())) throw new IllegalArgumentException("economy-enterprise-duplicate-job");
        if (active(job.worker()) != null || occupied(job.enterprise(),job.crop())) throw new IllegalStateException("economy-enterprise-job-busy");
        if (jobs.size() >= MAX_JOBS) throw new IllegalStateException("economy-enterprise-job-capacity");
        jobs.put(job.id(),job); markDirty();
    }
    public void update(Job job) {
        var previous = jobs.get(job.id());
        if (previous == null || previous.terminal() || !previous.worker().equals(job.worker())
                || !previous.enterprise().equals(job.enterprise()) || !previous.crop().equals(job.crop())
                || !previous.city().equals(job.city()) || !previous.operator().equals(job.operator())
                || previous.version()!=job.version() || !previous.store().equals(job.store())
                || previous.created()!=job.created() || previous.wage()!=job.wage() || previous.seedSource()!=job.seedSource()
                || job.seedWithdrawn() < previous.seedWithdrawn() || job.seedConsumed() < previous.seedConsumed()
                || job.gross() < previous.gross() || job.delivered() < previous.delivered() || job.returned() < previous.returned())
            throw new IllegalStateException("economy-enterprise-job-progress");
        jobs.put(job.id(),job); markDirty();
    }
    static EmeraldEnterpriseProductionState fromNbt(NbtCompound n,RegistryWrapper.WrapperLookup ignored) {
        if (n.getInt("schema") != 1 && n.getInt("schema") != 2 && n.getInt("schema") != 3) throw new IllegalArgumentException("economy-enterprise-production-schema");
        var state = new EmeraldEnterpriseProductionState(); var rows = n.getList("jobs",NbtElement.COMPOUND_TYPE);
        if (rows.size() > MAX_JOBS) throw new IllegalArgumentException("economy-enterprise-job-capacity");
        for (var entry : rows) {
            var r = (NbtCompound)entry;
            var j = new Job(r.getUuid("id"),r.getUuid("enterprise"),r.getUuid("city"),r.getUuid("operator"),r.getUuid("worker"),
                    r.getLong("version"),BlockPos.fromLong(r.getLong("crop")),BlockPos.fromLong(r.getLong("store")),r.getInt("wage"),
                    r.getLong("created"),Stage.valueOf(r.getString("stage")),r.getInt("seedWithdrawn"),r.getInt("seedConsumed"),
                    r.getInt("gross"),r.getInt("delivered"),r.getInt("returned"),r.getString("outcome"),
                    r.contains("seedSource")?SeedSource.valueOf(r.getString("seedSource")):SeedSource.COMPANY_STOCK);
            if(j.seedSource()==SeedSource.HIRED_HARVEST_YIELD&&n.getInt("schema")!=3)throw new IllegalArgumentException("economy-enterprise-hired-yield-schema");
            if(yieldSource(j.seedSource())&&(!r.contains("netOutput",NbtElement.INT_TYPE)||r.getInt("netOutput")!=j.netOutput()))
                throw new IllegalArgumentException("economy-enterprise-net-output");
            if (state.jobs.putIfAbsent(j.id(),j) != null) throw new IllegalArgumentException("economy-enterprise-duplicate-job");
            if (!j.terminal() && state.jobs.values().stream().filter(x -> !x.terminal() && x.worker().equals(j.worker())).count() > 1)
                throw new IllegalArgumentException("economy-enterprise-job-busy");
            if (!j.terminal() && state.jobs.values().stream().filter(x -> !x.terminal() && x.enterprise().equals(j.enterprise())
                    && x.crop().equals(j.crop())).count() > 1)throw new IllegalArgumentException("economy-enterprise-plot-busy");
        }
        return state;
    }
    @Override public NbtCompound writeNbt(NbtCompound n,RegistryWrapper.WrapperLookup ignored) {
        n.putInt("schema",3); var rows = new NbtList();
        for (var j : jobs.values()) {
            var r = new NbtCompound(); r.putUuid("id",j.id()); r.putUuid("enterprise",j.enterprise()); r.putUuid("city",j.city());
            r.putUuid("operator",j.operator()); r.putUuid("worker",j.worker()); r.putLong("version",j.version());
            r.putLong("crop",j.crop().asLong()); r.putLong("store",j.store().asLong()); r.putInt("wage",j.wage());
            r.putLong("created",j.created()); r.putString("stage",j.stage().name()); r.putInt("seedWithdrawn",j.seedWithdrawn());
            r.putInt("seedConsumed",j.seedConsumed()); r.putInt("gross",j.gross()); r.putInt("delivered",j.delivered());
            r.putString("seedSource",j.seedSource().name()); r.putInt("netOutput",j.netOutput());
            r.putInt("returned",j.returned()); r.putString("outcome",j.outcome()); rows.add(r);
        }
        n.put("jobs",rows); return n;
    }
}
