package dev.zyzy.jev.city.economy;

import dev.zyzy.jev.city.CityRegistryState;
import dev.zyzy.jev.city.LoadedBlockView;
import dev.zyzy.jev.village.VillageStoreState;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Supplier;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.BarrelBlockEntity;
import net.minecraft.datafixer.DataFixTypes;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.nbt.*;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.PersistentState;
import net.minecraft.world.PersistentStateManager;
import net.minecraft.world.World;
import net.minecraft.world.BlockView;
import static dev.zyzy.jev.city.economy.EmeraldAccountRegistryState.*;

/** Ordinary current-map property and settled operating statistics. Never a spendable balance. */
public final class EmeraldEnterpriseState extends PersistentState {
    public static final String ID = "jev_emerald_enterprises_v1";
    public static final int SCHEMA = 3, MAX_ENTERPRISES = CityRegistryState.MAX_CITIES * CityRegistryState.MAX_RESIDENTS,
            MAX_RECENT_EVENTS = 256;
    private static final Type<EmeraldEnterpriseState> TYPE = new Type<>(
            () -> new EmeraldEnterpriseState(UUID.randomUUID()), EmeraldEnterpriseState::fromNbt,
            DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

    public record Enterprise(UUID id, UUID cityId, UUID ownerId, UUID operatorId, BlockPos barrel,
                             BlockPos workstation, List<BlockPos> crops, boolean enabled, long version) {
        public Enterprise {
            Objects.requireNonNull(id); Objects.requireNonNull(cityId); Objects.requireNonNull(ownerId);
            Objects.requireNonNull(operatorId); Objects.requireNonNull(barrel); Objects.requireNonNull(workstation);
            if (id.equals(ownerId) || id.equals(operatorId) || version < 1 || crops == null || crops.isEmpty()
                    || crops.size() > CityRegistryState.MAX_CARROT_PLOTS) throw invalid("enterprise-definition");
            barrel = barrel.toImmutable(); workstation = workstation.toImmutable();
            crops = crops.stream().map(BlockPos::toImmutable).toList();
            var endpoints = new HashSet<BlockPos>(crops);
            if (endpoints.size() != crops.size() || !endpoints.add(barrel) || !endpoints.add(workstation))
                throw invalid("enterprise-facility-overlap");
        }
        public List<BlockPos> facilities() {
            var positions = new ArrayList<>(crops); positions.add(barrel); positions.add(workstation);
            return List.copyOf(positions);
        }
    }
    /** A declared right to consider this exact farm, not a facility claim or an existing enterprise. */
    public record FoundingAuthorization(UUID id,UUID cityId,UUID ownerId,BlockPos barrel,
                                       BlockPos workstation,List<BlockPos> crops,long version) {
        public FoundingAuthorization {
            Objects.requireNonNull(id);Objects.requireNonNull(cityId);Objects.requireNonNull(ownerId);
            Objects.requireNonNull(barrel);Objects.requireNonNull(workstation);Objects.requireNonNull(crops);
            if(id.equals(ownerId)||version<1||crops.isEmpty()||crops.size()>CityRegistryState.MAX_CARROT_PLOTS)
                throw invalid("enterprise-founding-definition");
            barrel=barrel.toImmutable();workstation=workstation.toImmutable();crops=crops.stream().map(BlockPos::toImmutable).toList();
            if(!crops.equals(fieldCrops(crops.getFirst(),crops.getLast())))throw invalid("enterprise-founding-field");
            var unique=new HashSet<>(crops);
            if(!unique.add(barrel)||!unique.add(workstation)||unique.stream().anyMatch(p->!World.isValid(p)))
                throw invalid("enterprise-founding-facilities");
        }
        Enterprise candidate(){return new Enterprise(id,cityId,ownerId,ownerId,barrel,workstation,crops,false,1);}
        List<BlockPos> facilities(){var out=new ArrayList<>(crops);out.add(barrel);out.add(workstation);return List.copyOf(out);}
    }
    public enum Flow { CAPITAL_IN, CAPITAL_RETURN, SALE, WAGE, PURCHASE, DISTRIBUTION, SEED, GROSS, DELIVERY, STOCK_WITHDRAWAL, SEED_CONTRIBUTION }
    /** Carrot flows are physical only; pre-schema-3 seed contributions remain unknown. */
    public record Stats(long capitalIn, long capitalReturned, long sales, long wages, long purchases,
                        long distributions, long seedConsumed, long grossProduced, long delivered, long stockWithdrawn,
                        Long seedContributed) {
        public Stats(long capitalIn, long capitalReturned, long sales, long wages, long purchases,
                     long distributions, long seedConsumed, long grossProduced, long delivered) {
            this(capitalIn,capitalReturned,sales,wages,purchases,distributions,seedConsumed,grossProduced,delivered,0);
        }
        public Stats(long capitalIn, long capitalReturned, long sales, long wages, long purchases,
                     long distributions, long seedConsumed, long grossProduced, long delivered, long stockWithdrawn) {
            this(capitalIn,capitalReturned,sales,wages,purchases,distributions,seedConsumed,grossProduced,delivered,stockWithdrawn,null);
        }
        public Stats {
            if (capitalIn < 0 || capitalReturned < 0 || sales < 0 || wages < 0 || purchases < 0
                    || distributions < 0 || seedConsumed < 0 || grossProduced < 0 || delivered < 0 || stockWithdrawn < 0
                    || seedContributed != null && seedContributed < 0)
                throw invalid("enterprise-negative-statistics");
        }
        public static Stats empty() { return new Stats(0,0,0,0,0,0,0,0,0,0,0L); }
        /** Real cash operating result only. Inventory and own labour have no invented valuation. */
        public long operatingCashResult() { return Math.subtractExact(Math.subtractExact(sales, wages), purchases); }
        public long netProducedCarrots() { return Math.subtractExact(grossProduced, seedConsumed); }
        public Long ownerFoodNet() { return seedContributed == null ? null : Math.subtractExact(stockWithdrawn, seedContributed); }
        Stats add(Flow flow, long amount) {
            if (amount <= 0) throw invalid("enterprise-statistic-amount");
            long[] values = {capitalIn, capitalReturned, sales, wages, purchases, distributions, seedConsumed, grossProduced, delivered, stockWithdrawn};
            Long contributed = seedContributed;
            if (flow == Flow.SEED_CONTRIBUTION) {
                // A new receipt cannot reconstruct unrecorded older contributions.
                if (contributed != null) contributed = Math.addExact(contributed, amount);
            } else values[flow.ordinal()] = Math.addExact(values[flow.ordinal()], amount);
            return new Stats(values[0],values[1],values[2],values[3],values[4],values[5],values[6],values[7],values[8],values[9],contributed);
        }
    }
    private record Event(UUID enterprise, Flow flow, long amount) { }
    private final UUID scopeId;
    private final Map<UUID, Enterprise> enterprises = new LinkedHashMap<>();
    private final Map<UUID,FoundingAuthorization> founding=new LinkedHashMap<>();
    private final Map<UUID, Stats> statistics = new LinkedHashMap<>();
    private final Map<BlockPos, UUID> facilities = new HashMap<>();
    private final Map<UUID, Event> recentEvents = new LinkedHashMap<>();
    private final NbtCompound rejected;
    private final String diagnostic;
    public EmeraldEnterpriseState(UUID scope) { this(Objects.requireNonNull(scope), null, "ok"); }
    private EmeraldEnterpriseState(UUID scope, NbtCompound rejected, String diagnostic) {
        scopeId = scope; this.rejected = rejected == null ? null : rejected.copy(); this.diagnostic = diagnostic;
    }
    public UUID scopeId() { return scopeId; }
    public boolean writable() { return rejected == null && scopeId != null; }
    public String diagnostic() { return diagnostic; }
    private void requireWritable() { if (!writable()) throw new IllegalStateException(diagnostic); }
    public Enterprise get(UUID id) { return enterprises.get(id); }
    public List<Enterprise> all() { return List.copyOf(enterprises.values()); }
    public List<FoundingAuthorization> foundingAuthorizations(){return List.copyOf(founding.values());}
    public void authorizeFounding(FoundingAuthorization authorization){
        requireWritable();Objects.requireNonNull(authorization);
        if(enterprises.containsKey(authorization.id())||founding.containsKey(authorization.id()))throw invalid("enterprise-founding-id-used");
        if(founding.size()>=MAX_ENTERPRISES||founding.values().stream().filter(a->a.cityId().equals(authorization.cityId())).count()>=CityRegistryState.MAX_RESIDENTS)
            throw invalid("enterprise-founding-capacity");
        if(founding.values().stream().anyMatch(a->a.ownerId().equals(authorization.ownerId())
                ||a.facilities().stream().anyMatch(authorization.facilities()::contains)))throw invalid("enterprise-founding-conflict");
        founding.put(authorization.id(),authorization);markDirty();
    }
    public boolean revokeFounding(UUID id){requireWritable();if(founding.remove(id)==null)return false;markDirty();return true;}
    void requireFounding(FoundingAuthorization captured){
        requireWritable();if(!captured.equals(founding.get(captured.id())))throw invalid("enterprise-founding-authority-changed");
    }
    <T> T found(FoundingAuthorization captured,EmeraldEnterpriseBrainState brain,Supplier<T> accountInstall){
        requireFounding(captured);var candidate=captured.candidate();brain.checkFirstOpenCapacity(candidate);
        T result=register(candidate,accountInstall);
        // All fallible checks precede claims; these are finite same-thread metadata updates only.
        brain.allowFirstOpen(candidate);founding.remove(captured.id());markDirty();return result;
    }
    <T> T found(ServerWorld world,FoundingAuthorization captured,EmeraldEnterpriseBrainState brain,Supplier<T> accountInstall){
        checkRegistration(world,captured.candidate());return found(captured,brain,accountInstall);
    }
    public UUID facilityOwner(BlockPos position) { return facilities.get(position); }
    public Stats stats(UUID enterprise) {
        requireWritable(); if (!enterprises.containsKey(enterprise)) throw invalid("enterprise-not-found");
        return statistics.get(enterprise);
    }
    private static void thread(ServerWorld world) {
        if (world == null || !world.getServer().isOnThread()) throw new IllegalStateException("economy-server-thread-required");
        if (!world.getRegistryKey().equals(World.OVERWORLD)) throw invalid("overworld-only");
    }
    private static Path file(ServerWorld world) {
        return world.getServer().getSavePath(WorldSavePath.ROOT).resolve("data/" + ID + ".dat");
    }
    public static EmeraldEnterpriseState lookup(ServerWorld world) {
        thread(world); return lookup(world.getPersistentStateManager(), file(world));
    }
    static EmeraldEnterpriseState lookup(PersistentStateManager manager, Path file) {
        var state = manager.get(TYPE, ID);
        if (state != null || Files.notExists(file)) return state;
        state = new EmeraldEnterpriseState(null, new NbtCompound(), "enterprise-locked:unreadable-file");
        manager.set(ID, state); return state;
    }
    public static EmeraldEnterpriseState initialize(ServerWorld world) {
        thread(world); var state = lookup(world);
        if (state != null) { state.requireWritable(); return state; }
        var accounts = EmeraldAccountRegistryState.initialize(world);
        state = new EmeraldEnterpriseState(accounts.saveScopeId());
        world.getPersistentStateManager().set(ID, state); state.markDirty(); return state;
    }
    public Enterprise register(Enterprise candidate) {
        requireWritable(); Objects.requireNonNull(candidate);
        var existing = get(candidate.id());
        if (existing != null) {
            if (existing.equals(candidate)) return existing;
            throw invalid("enterprise-id-conflict");
        }
        if (enterprises.size() >= MAX_ENTERPRISES || enterprises.values().stream()
                .filter(e -> e.cityId().equals(candidate.cityId())).count() >= CityRegistryState.MAX_RESIDENTS)
            throw invalid("enterprise-capacity");
        if (candidate.facilities().stream().anyMatch(facilities::containsKey)) throw invalid("enterprise-facility-owned");
        enterprises.put(candidate.id(), candidate); statistics.put(candidate.id(), Stats.empty());
        candidate.facilities().forEach(pos -> facilities.put(pos, candidate.id())); markDirty(); return candidate;
    }
    /** Only an explicit facility registration may claim a farm. It never claims city public assets. */
    public Enterprise register(ServerWorld world, Enterprise candidate) {
        checkRegistration(world,candidate);
        return register(candidate);
    }
    private void checkRegistration(ServerWorld world,Enterprise candidate){
        thread(world); requireWritable();
        var accounts = EmeraldAccountRegistryState.lookup(world);
        if (accounts != null && (!accounts.writable() || !scopeId.equals(accounts.saveScopeId())))
            throw invalid("enterprise-scope-conflict");
        String problem = ownershipProblem(world, candidate);
        if (problem == null) problem = facilityProblem(world, candidate);
        if (problem != null) throw invalid(problem);
    }
    /** Ordinary command registration: an account refusal leaves no new facility claim. */
    <T> T register(ServerWorld world,Enterprise candidate,Supplier<T> accountInstall){
        checkRegistration(world,candidate);
        return register(candidate,accountInstall);
    }
    <T> T register(Enterprise candidate,Supplier<T> accountInstall){
        Objects.requireNonNull(candidate);Objects.requireNonNull(accountInstall);
        if(get(candidate.id())!=null)throw invalid("enterprise-already-registered");
        register(candidate);
        try{return accountInstall.get();}
        catch(RuntimeException failed){
            if(enterprises.remove(candidate.id(),candidate)){
                statistics.remove(candidate.id());
                candidate.facilities().forEach(pos->facilities.remove(pos,candidate.id()));
                markDirty();
            }
            throw failed;
        }
    }
    /** Closed same-height rectangle, canonical X/Z order, bounded before allocating positions. */
    static List<BlockPos> fieldCrops(BlockPos from,BlockPos to){
        if(from==null||to==null)throw invalid("enterprise-field-coordinate");
        long width=Math.abs((long)from.getX()-to.getX())+1L,depth=Math.abs((long)from.getZ()-to.getZ())+1L;
        if(from.getY()!=to.getY())throw invalid("enterprise-field-height");
        // Each side is checked first, so their product cannot overflow even for int-extreme endpoints.
        int limit=CityRegistryState.MAX_CARROT_PLOTS;
        if(width>limit||depth>limit||width*depth>limit)throw invalid("enterprise-field-capacity");
        if(!World.isValid(from)||!World.isValid(to)||!World.isValid(from.down())||!World.isValid(to.down()))
            throw invalid("enterprise-field-coordinate");
        var crops=new ArrayList<BlockPos>((int)(width*depth));
        for(int x=Math.min(from.getX(),to.getX());x<=Math.max(from.getX(),to.getX());x++)
            for(int z=Math.min(from.getZ(),to.getZ());z<=Math.max(from.getZ(),to.getZ());z++)
                crops.add(new BlockPos(x,from.getY(),z));
        return List.copyOf(crops);
    }
    /** Explicit field registration requires actual crops; the legacy single-plot path may be air. */
    static String fieldCropProblem(BlockView view,List<BlockPos> crops){
        for(var crop:crops)if(!view.getBlockState(crop).isOf(Blocks.CARROTS)
                ||!view.getBlockState(crop.down()).isOf(Blocks.FARMLAND))return "enterprise-carrot-field-required";
        return null;
    }
    /** Current owner/operator and scope guards, suitable for custody reads even while business is stopped. */
    public static String ownershipProblem(ServerWorld world, Enterprise enterprise) {
        thread(world);
        var cities = CityRegistryState.lookup(world);
        if (cities == null || !cities.writable()) return "enterprise-city-unavailable";
        var city = cities.all().stream().filter(c -> c.id().equals(enterprise.cityId())).findFirst().orElse(null);
        if (city == null) return "enterprise-city-missing";
        for (UUID residentId : Set.copyOf(Arrays.asList(enterprise.ownerId(), enterprise.operatorId()))) {
            var residentCity = cities.residentOwner(residentId);
            if (!Boolean.TRUE.equals(city.residents().get(residentId)) || residentCity == null
                    || !residentCity.id().equals(city.id())) return "enterprise-living-citizen-required";
            var entity = world.getEntity(residentId);
            if (!(entity instanceof VillagerEntity resident) || !resident.isAlive() || resident.isBaby()
                    || resident.isRemoved() || resident.getWorld() != world) return "enterprise-original-adult-required";
        }
        var stores = VillageStoreState.economicLookup(world);
        if (!stores.known()) return stores.reason();
        var accounts = EmeraldAccountRegistryState.lookup(world);
        if (accounts != null && !accounts.writable()) return "enterprise-account-registry-locked";
        var state = lookup(world);
        if (state != null && !state.writable()) return state.diagnostic();
        for (BlockPos pos : enterprise.facilities()) {
            try{dev.zyzy.jev.city.WoodToolState.requireEnterpriseUnclaimed(world,pos,enterprise.cityId(),enterprise.ownerId(),enterprise.operatorId(),enterprise.barrel());}catch(IllegalArgumentException e){return "enterprise-personal-crop-conflict";}
            if (!city.allowsEdit(pos)) return "enterprise-outside-permission";
            if (cities.barrelOwner(pos) != null || cities.cropPlotOwner(pos) != null) return "enterprise-public-asset-conflict";
            if (stores.state() != null && stores.state().ownerOf(pos) != null) return "enterprise-private-store-conflict";
            if (state != null && state.facilityOwner(pos) != null && !state.facilityOwner(pos).equals(enterprise.id()))
                return "enterprise-facility-owned";
            if (accounts != null) {
                var claimant = accounts.atCustody(new CustodyKey(Kind.TREASURY, "minecraft:overworld", null, pos));
                if (claimant != null && (claimant.kind() != Kind.ENTERPRISE || !claimant.ownerId().equals(enterprise.id())
                        || !pos.equals(enterprise.barrel()))) return "enterprise-cash-custody-conflict";
            }
        }
        return null;
    }
    public static String facilityProblem(ServerWorld world, Enterprise enterprise) {
        thread(world); var view = new LoadedBlockView(world);
        var barrel = view.getBlockEntity(enterprise.barrel());
        if (!view.complete()) return "enterprise-facility-unloaded";
        if (!(barrel instanceof BarrelBlockEntity actual)) return "enterprise-barrel-required";
        if (actual.getLootTable() != null) return "enterprise-loot-table-unopened";
        if (!view.getBlockState(enterprise.workstation()).isOf(Blocks.COMPOSTER)) return "enterprise-composter-required";
        for (BlockPos crop : enterprise.crops()) {
            var state = view.getBlockState(crop);
            if (!state.isOf(Blocks.CARROTS) && !state.isAir() || !view.getBlockState(crop.down()).isOf(Blocks.FARMLAND))
                return "enterprise-carrot-plot-required";
        }
        return view.complete() ? null : "enterprise-facility-unloaded";
    }
    public static void authorize(ServerWorld world, Enterprise enterprise, UUID actor) {
        thread(world); var state = lookup(world);
        var accounts = EmeraldAccountRegistryState.lookup(world);
        if (state == null || !state.writable() || accounts == null || !accounts.writable()
                || !state.scopeId().equals(accounts.saveScopeId()) || !enterprise.equals(state.get(enterprise.id())))
            throw invalid("enterprise-stale-authority");
        if (!enterprise.enabled() || !enterprise.operatorId().equals(actor)) throw invalid("enterprise-operator-required");
        String problem = ownershipProblem(world, enterprise);
        if (problem != null) throw invalid(problem);
    }
    public Enterprise setEnabled(UUID id, UUID actor, long expectedVersion, boolean enabled) {
        requireWritable(); var current = get(id);
        if (current == null || !current.ownerId().equals(actor) || current.version() != expectedVersion)
            throw invalid("enterprise-owner-or-version");
        if (current.enabled() == enabled) return current;
        var next = new Enterprise(id,current.cityId(),current.ownerId(),current.operatorId(),current.barrel(),
                current.workstation(),current.crops(),enabled,Math.addExact(current.version(),1));
        enterprises.put(id,next); markDirty(); return next;
    }
    /** Call only after actual settlement; repeated IDs cannot double statistics during ordinary retries. */
    public boolean checkBusiness(UUID enterprise, UUID eventId, Flow flow, long amount) {
        requireWritable(); Objects.requireNonNull(eventId); Objects.requireNonNull(flow);
        var event = new Event(enterprise,flow,amount); var previous = recentEvents.get(eventId);
        if (previous != null) {
            if (!previous.equals(event)) throw invalid("enterprise-event-conflict");
            return false;
        }
        stats(enterprise).add(flow,amount); return true;
    }
    public boolean recordBusiness(UUID enterprise, UUID eventId, Flow flow, long amount) {
        if (!checkBusiness(enterprise,eventId,flow,amount)) return false;
        var event = new Event(enterprise,flow,amount); var next = stats(enterprise).add(flow,amount);
        statistics.put(enterprise,next); recentEvents.put(eventId,event);
        while (recentEvents.size() > MAX_RECENT_EVENTS) recentEvents.remove(recentEvents.keySet().iterator().next());
        markDirty(); return true;
    }
    public static EmeraldEnterpriseState fromNbt(NbtCompound n, RegistryWrapper.WrapperLookup ignored) {
        try {
            fields(n,n.contains("founding")?Set.of("schema","scopeId","enterprises","events","founding")
                    :Set.of("schema","scopeId","enterprises","events")); type(n,"schema",NbtElement.INT_TYPE);
            int schema = n.getInt("schema");
            if (schema != 1 && schema != 2 && schema != SCHEMA) throw invalid("enterprise-schema");
            var state = new EmeraldEnterpriseState(uuid(n,"scopeId"));
            for (var entry : list(n,"enterprises",MAX_ENTERPRISES)) {
                var e = compound(entry); fields(e,Set.of("id","cityId","ownerId","operatorId","barrel","workstation","crops","enabled","version","stats"));
                type(e,"barrel",NbtElement.LONG_TYPE); type(e,"workstation",NbtElement.LONG_TYPE);
                type(e,"version",NbtElement.LONG_TYPE); type(e,"enabled",NbtElement.BYTE_TYPE);
                if (e.getByte("enabled") != 0 && e.getByte("enabled") != 1) throw invalid("enterprise-enabled");
                type(e,"crops",NbtElement.LONG_ARRAY_TYPE);
                var crops = Arrays.stream(e.getLongArray("crops")).mapToObj(BlockPos::fromLong).toList();
                var enterprise = new Enterprise(uuid(e,"id"),uuid(e,"cityId"),uuid(e,"ownerId"),uuid(e,"operatorId"),
                        BlockPos.fromLong(e.getLong("barrel")),BlockPos.fromLong(e.getLong("workstation")),crops,e.getBoolean("enabled"),e.getLong("version"));
                if (state.get(enterprise.id()) != null) throw invalid("duplicate-enterprise");
                state.register(enterprise); type(e,"stats",NbtElement.LONG_ARRAY_TYPE); var v=e.getLongArray("stats");
                if(v.length != (schema == 1 ? 9 : schema == 2 ? 10 : 11)
                        || schema == 3 && v[10] < -1) throw invalid("enterprise-statistics");
                Long contributed = schema < 3 || v[10] == -1 ? null : Long.valueOf(v[10]);
                state.statistics.put(enterprise.id(),new Stats(v[0],v[1],v[2],v[3],v[4],v[5],v[6],v[7],v[8],schema == 1 ? 0 : v[9],contributed));
            }
            for(var entry : list(n,"events",MAX_RECENT_EVENTS)) {
                var e=compound(entry); fields(e,Set.of("id","enterprise","flow","amount")); type(e,"amount",NbtElement.LONG_TYPE);
                var event=new Event(uuid(e,"enterprise"),Flow.valueOf(string(e,"flow")),e.getLong("amount"));
                if(!state.enterprises.containsKey(event.enterprise()) || event.amount()<=0
                        || schema == 1 && event.flow() == Flow.STOCK_WITHDRAWAL
                        || schema < 3 && event.flow() == Flow.SEED_CONTRIBUTION
                        || state.recentEvents.putIfAbsent(uuid(e,"id"),event)!=null) throw invalid("enterprise-events");
            }
            if(n.contains("founding"))for(var value:list(n,"founding",MAX_ENTERPRISES)){
                var row=compound(value);fields(row,Set.of("id","cityId","ownerId","barrel","workstation","crops","version"));
                type(row,"barrel",NbtElement.LONG_TYPE);type(row,"workstation",NbtElement.LONG_TYPE);
                type(row,"crops",NbtElement.LONG_ARRAY_TYPE);type(row,"version",NbtElement.LONG_TYPE);
                state.authorizeFounding(new FoundingAuthorization(uuid(row,"id"),uuid(row,"cityId"),uuid(row,"ownerId"),
                        BlockPos.fromLong(row.getLong("barrel")),BlockPos.fromLong(row.getLong("workstation")),
                        Arrays.stream(row.getLongArray("crops")).mapToObj(BlockPos::fromLong).toList(),row.getLong("version")));
            }
            state.setDirty(false); return state;
        } catch (IllegalArgumentException | ClassCastException | NullPointerException malformed) {
            return new EmeraldEnterpriseState(null,n,"enterprise-locked:invalid-data");
        }
    }
    private static NbtList list(NbtCompound n,String key,int maximum) {
        type(n,key,NbtElement.LIST_TYPE); var result=(NbtList)n.get(key);
        if(result.size()>maximum || !result.isEmpty() && result.getHeldType()!=NbtElement.COMPOUND_TYPE)
            throw invalid("enterprise-list");
        return result;
    }
    @Override public NbtCompound writeNbt(NbtCompound n, RegistryWrapper.WrapperLookup ignored) {
        if(!writable()) return rejected.copy();
        n.putInt("schema",SCHEMA); n.putUuid("scopeId",scopeId); var entries=new NbtList();
        for(var enterprise : enterprises.values()) {
            var e=new NbtCompound(); e.putUuid("id",enterprise.id()); e.putUuid("cityId",enterprise.cityId());
            e.putUuid("ownerId",enterprise.ownerId()); e.putUuid("operatorId",enterprise.operatorId());
            e.putLong("barrel",enterprise.barrel().asLong()); e.putLong("workstation",enterprise.workstation().asLong());
            e.putLongArray("crops",enterprise.crops().stream().mapToLong(BlockPos::asLong).toArray());
            e.putBoolean("enabled",enterprise.enabled()); e.putLong("version",enterprise.version()); var s=stats(enterprise.id());
            e.putLongArray("stats",new long[]{s.capitalIn(),s.capitalReturned(),s.sales(),s.wages(),s.purchases(),s.distributions(),s.seedConsumed(),s.grossProduced(),s.delivered(),s.stockWithdrawn(),s.seedContributed() == null ? -1 : s.seedContributed()});
            entries.add(e);
        }
        n.put("enterprises",entries); var events=new NbtList();
        recentEvents.forEach((id,event)->{var e=new NbtCompound(); e.putUuid("id",id);e.putUuid("enterprise",event.enterprise());
            e.putString("flow",event.flow().name());e.putLong("amount",event.amount());events.add(e);});
        n.put("events",events);
        if(founding.isEmpty())n.remove("founding");else{
            var rights=new NbtList();for(var right:founding.values()){
                var row=new NbtCompound();row.putUuid("id",right.id());row.putUuid("cityId",right.cityId());row.putUuid("ownerId",right.ownerId());
                row.putLong("barrel",right.barrel().asLong());row.putLong("workstation",right.workstation().asLong());
                row.putLongArray("crops",right.crops().stream().mapToLong(BlockPos::asLong).toArray());row.putLong("version",right.version());rights.add(row);
            }n.put("founding",rights);
        }return n;
    }
    @Override public void save(File file, RegistryWrapper.WrapperLookup lookup) { if(writable()) super.save(file,lookup); }
}
