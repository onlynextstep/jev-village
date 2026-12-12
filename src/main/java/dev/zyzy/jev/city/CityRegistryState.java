package dev.zyzy.jev.city;

import net.minecraft.datafixer.DataFixTypes;
import net.minecraft.nbt.*;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.WorldSavePath;
import net.minecraft.world.PersistentState;
import net.minecraft.world.PersistentStateManager;
import dev.zyzy.jev.city.economy.EmeraldEnterpriseState;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/** Save-owned civil identity. Neither entity references nor inventory contents are cached. */
public final class CityRegistryState extends PersistentState {
    public static final int MAX_CITIES = 16, MAX_RESIDENTS = 128, MAX_BARRELS = 8, MAX_EXCLUSIONS = 8,
            MAX_CARROT_PLOTS = 32, MAX_CROP_PLOTS = 32;
    private static final Type<CityRegistryState> TYPE = new Type<>(CityRegistryState::new,
            CityRegistryState::fromNbt, DataFixTypes.SAVED_DATA_COMMAND_STORAGE);
    private final Map<String, City> cities = new LinkedHashMap<>();
    public static final String PUBLIC_POINT_SOURCE="membership-address-notice-v1";
    public record PublicPointNotice(UUID city,BlockPos point,long version,long publishedTick,long changedTick,boolean active){
        public PublicPointNotice{
            Objects.requireNonNull(city);point=Objects.requireNonNull(point).toImmutable();
            if(version<1||publishedTick<0||changedTick<publishedTick)throw new IllegalArgumentException("public-point-notice-invalid");
        }
        public Map<String,Object> publicView(){return Map.of("source",PUBLIC_POINT_SOURCE,"purpose","public_square","version",version,
                "publishedTick",publishedTick,"changedTick",changedTick,"active",active,"point",List.of(point.getX(),point.getY(),point.getZ()));}
    }
    private final Map<UUID,PublicPointNotice> publicPoints=new HashMap<>();
    public PublicPointNotice publicPointNotice(UUID city){return publicPoints.get(city);}
    public PublicPointNotice knownPublicPoint(UUID resident){
        var city=residentOwner(resident);var n=city==null?null:publicPoints.get(city.id());
        return writable()&&city!=null&&Boolean.TRUE.equals(city.residents().get(resident))&&n!=null&&n.active()
                &&n.point().equals(city.center())&&city.allowsEdit(n.point())?n:null;
    }
    /** Explicit institutional publication only. Reading/enabling/recruiting never invokes this method. */
    public PublicPointNotice publishPublicPoint(String name,long tick,boolean active){
        var city=requireCity(name);if(tick<0||!city.allowsEdit(city.center()))throw new IllegalArgumentException("public-point-invalid");
        var old=publicPoints.get(city.id());
        if(old==null&&!active)return null;
        if(old!=null&&old.active()==active&&old.point().equals(city.center()))return old;
        var next=new PublicPointNotice(city.id(),city.center(),old==null?1:Math.addExact(old.version(),1),
                active?tick:old.publishedTick(),tick,active);
        publicPoints.put(city.id(),next);markDirty();return next;
    }
    private final Map<UUID, Long> knowledgeEpochs = new HashMap<>();
    // All typed plots share the old 32-plot city limit; carrotPlots remains its exact carrot subset.
    private final Map<UUID, List<CropPlot>> cropPlots = new LinkedHashMap<>();
    public enum CropType {
        CARROT("carrot", "carrots"), POTATO("potato", "potatoes"),
        BEETROOT("beetroot", "beetroots"), WHEAT("wheat", "wheat");
        private final String id, legacyCropName;
        CropType(String id, String legacyCropName) { this.id=id; this.legacyCropName=legacyCropName; }
        public String id() { return id; }
        public String cropName() { return legacyCropName; }
        public String produceItem() { return "minecraft:" + id; }
        public String plantingItem() {
            return produceItem() + (this == BEETROOT || this == WHEAT ? "_seeds" : "");
        }
        public static CropType parse(String id) {
            return Arrays.stream(values()).filter(t -> t.id.equals(id)).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("unsupported-city-crop"));
        }
        /** Uses the already-supported vanilla crop classification; no new Minecraft signature. */
        public static CropType fromLegacyCropName(String name) {
            return Arrays.stream(values()).filter(t -> t.legacyCropName.equals(name)).findFirst().orElse(null);
        }
    }
    public record CropPlot(BlockPos pos, CropType type) {
        public CropPlot { pos=Objects.requireNonNull(pos).toImmutable(); Objects.requireNonNull(type); }
    }
    public List<CropPlot> cropPlots(UUID cityId) { return List.copyOf(cropPlots.getOrDefault(cityId,List.of())); }
    public CropPlot cropPlot(UUID cityId,BlockPos pos) {
        return cropPlots(cityId).stream().filter(p -> p.pos().equals(pos)).findFirst().orElse(null);
    }
    public City cropPlotOwner(BlockPos pos) {
        return cities.values().stream().filter(c -> cropPlot(c.id(),pos)!=null).findFirst().orElse(null);
    }
    public long knowledgeEpoch(UUID city) { return knowledgeEpochs.getOrDefault(city,0L); }
    private void changedKnowledge(City city) { knowledgeEpochs.merge(city.id(),1L,Math::addExact); WoodToolState.knownCityChanged(this,city.id()); }
    private String diagnostic = "ok";
    private NbtCompound rejectedData;
    private long lastFoodTick = Long.MIN_VALUE;
    private long lastFoodPathTick = Long.MIN_VALUE;
    private int foodPathTests;
    boolean claimFoodPathTest(long tick) {
        if(tick!=lastFoodPathTick) {lastFoodPathTick=tick;foodPathTests=0;}
        if(foodPathTests>=16)return false;
        foodPathTests++;return true;
    }
    boolean claimFoodTick(long tick) {
        if(tick==lastFoodTick) return false;
        lastFoodTick=tick; return true;
    }

    public record Area(int minX, int minZ, int maxX, int maxZ) {
        public Area { if (minX > maxX || minZ > maxZ) throw new IllegalArgumentException("area-order"); }
        public boolean contains(BlockPos p) {
            return p.getX() >= minX && p.getX() <= maxX && p.getZ() >= minZ && p.getZ() <= maxZ;
        }
    }

    public record City(UUID id, String name, BlockPos center, int radius, String style,
                       boolean styleFallback, boolean foodEnabled, UUID leader, Map<UUID, Boolean> residents,
                       List<BlockPos> barrels, List<Area> exclusions,
                       List<BlockPos> carrotPlots, boolean foodReplenishing) {
        public City(UUID id, String name, BlockPos center, int radius, String style,
                    boolean styleFallback, boolean foodEnabled, UUID leader, Map<UUID, Boolean> residents,
                    List<BlockPos> barrels, List<Area> exclusions) {
            this(id, name, center, radius, style, styleFallback, foodEnabled, leader,
                    residents, barrels, exclusions, List.of(), false);
        }
        public City {
            center = center.toImmutable(); residents = Map.copyOf(residents);
            barrels = List.copyOf(barrels); exclusions = List.copyOf(exclusions);
            carrotPlots = carrotPlots.stream().map(BlockPos::toImmutable).toList();
        }
        public boolean contains(BlockPos p) {
            return Math.abs((long)p.getX() - center.getX()) <= radius
                    && Math.abs((long)p.getZ() - center.getZ()) <= radius;
        }
        public boolean allowsEdit(BlockPos p) {
            return contains(p) && exclusions.stream().noneMatch(a -> a.contains(p));
        }
        public long living() { return residents.values().stream().filter(Boolean::booleanValue).count(); }
        private City update(UUID nextLeader, Map<UUID, Boolean> nextResidents,
                            List<BlockPos> nextBarrels, List<Area> nextExclusions) {
            return new City(id, name, center, radius, style, styleFallback, foodEnabled, nextLeader,
                    nextResidents, nextBarrels, nextExclusions, carrotPlots, foodReplenishing);
        }
    }

    public static CityRegistryState get(ServerWorld world) {
        return get(world.getServer().getOverworld().getPersistentStateManager(),
                world.getServer().getSavePath(WorldSavePath.ROOT).resolve("data/jev_cities_v1.dat"));
    }
    static CityRegistryState get(PersistentStateManager manager, Path file) {
        CityRegistryState state = lookup(manager, file);
        if (state != null) return state;
        state = new CityRegistryState();
        manager.set("jev_cities_v1", state);
        return state;
    }
    /** Null for confirmed file absence; a query never creates an empty society. */
    public static CityRegistryState lookup(ServerWorld world) {
        return lookup(world.getServer().getOverworld().getPersistentStateManager(),
                world.getServer().getSavePath(WorldSavePath.ROOT).resolve("data/jev_cities_v1.dat"));
    }
    static CityRegistryState lookup(PersistentStateManager manager, Path file) {
        CityRegistryState state = manager.get(TYPE, "jev_cities_v1");
        if (state != null) return state;
        if (Files.notExists(file)) return null;
        state = new CityRegistryState();
        // Vanilla swallows read failures and returns null. Only a confirmed missing file is a new society.
        state.rejectedData = new NbtCompound();
        state.diagnostic = "registry-locked:unreadable-file";
        manager.set("jev_cities_v1", state);
        return state;
    }
    public String diagnostic() { return diagnostic; }
    public boolean writable() { return rejectedData == null; }
    public City find(String name) { return cities.get(name); }
    public List<City> all() { return List.copyOf(cities.values()); }
    public City residentOwner(UUID resident) {
        return cities.values().stream().filter(c -> c.residents.containsKey(resident)).findFirst().orElse(null);
    }
    public City barrelOwner(BlockPos pos) {
        return cities.values().stream().filter(c -> c.barrels.contains(pos)).findFirst().orElse(null);
    }
    public City carrotPlotOwner(BlockPos pos) {
        return cities.values().stream().filter(c -> c.carrotPlots.contains(pos)).findFirst().orElse(null);
    }
    private void requireWritable() {
        if (!writable()) throw new IllegalStateException(diagnostic);
    }
    private City requireCity(String name) {
        requireWritable(); City city = find(name);
        if (city == null) throw new IllegalArgumentException("city-not-found");
        return city;
    }
    private static boolean validName(String name) {
        return name != null && !name.isBlank() && name.codePointCount(0, name.length()) <= 32
                && name.codePoints().noneMatch(c -> Character.isISOControl(c) || Character.isWhitespace(c));
    }
    private static boolean validStyle(String style) {
        return Set.of("plains", "desert", "savanna", "taiga", "snowy").contains(style);
    }
    private static boolean overlaps(City a, City b) {
        return Math.abs((long)a.center.getX() - b.center.getX()) <= a.radius + b.radius
                && Math.abs((long)a.center.getZ() - b.center.getZ()) <= a.radius + b.radius;
    }
    public City create(String name, BlockPos center, int radius, String style, boolean fallback) {
        requireWritable();
        if (!validName(name) || !validStyle(style) || radius < 16 || radius > 128
                || Math.abs((long)center.getX()) + radius > 29_999_984
                || Math.abs((long)center.getZ()) + radius > 29_999_984)
            throw new IllegalArgumentException("invalid-charter");
        if (find(name) != null) throw new IllegalArgumentException("duplicate-city-name");
        if (cities.size() >= MAX_CITIES) throw new IllegalArgumentException("city-capacity");
        City city = new City(UUID.randomUUID(), name, center, radius, style, fallback, false,
                null, Map.of(), List.of(), List.of());
        if (cities.values().stream().anyMatch(c -> overlaps(c, city)))
            throw new IllegalArgumentException("charter-overlap");
        cities.put(name, city); markDirty(); return city;
    }
    public void recruit(String name, UUID resident, BlockPos position) {
        City city = requireCity(name);
        if (!city.contains(position)) throw new IllegalArgumentException("resident-outside-charter");
        if (residentOwner(resident) != null) throw new IllegalArgumentException("resident-already-owned");
        if (city.residents.size() >= MAX_RESIDENTS) throw new IllegalArgumentException("resident-capacity");
        Map<UUID, Boolean> next = new LinkedHashMap<>(city.residents); next.put(resident, true);
        cities.put(name, city.update(city.leader, next, city.barrels, city.exclusions)); markDirty();
    }
    public void leader(String name, UUID resident) {
        City city = requireCity(name);
        if (!Boolean.TRUE.equals(city.residents.get(resident)))
            throw new IllegalArgumentException("leader-not-living-resident");
        if(!Objects.equals(city.leader,resident))changedKnowledge(city);
        cities.put(name, city.update(resident, city.residents, city.barrels, city.exclusions)); markDirty();
    }
    public void foodEnabled(String name, boolean enabled) {
        City c = requireCity(name);
        if(c.foodEnabled!=enabled)changedKnowledge(c);
        cities.put(name, new City(c.id, c.name, c.center, c.radius, c.style, c.styleFallback, enabled,
                c.leader, c.residents, c.barrels, c.exclusions, c.carrotPlots, c.foodReplenishing)); markDirty();
    }
    public void setFoodReplenishing(String name, boolean replenishing) {
        City c = requireCity(name);
        if (c.foodReplenishing == replenishing) return;
        cities.put(name, new City(c.id, c.name, c.center, c.radius, c.style, c.styleFallback, c.foodEnabled,
                c.leader, c.residents, c.barrels, c.exclusions, c.carrotPlots, replenishing)); markDirty();
    }
    /** Registry permissions only. The command/executor must validate the actual crop and loaded world. */
    public void registerCarrotPlot(String name, BlockPos pos, EmeraldEnterpriseState enterprises) {
        requireUnclaimedPrivateFacility(pos,enterprises); registerCarrotPlot(name,pos);
    }
    /** Runtime registration must include the current-save private property index. */
    public void registerBarrel(String name, BlockPos pos, EmeraldEnterpriseState enterprises) {
        requireUnclaimedPrivateFacility(pos,enterprises); registerBarrel(name,pos);
    }
    private void requireUnclaimedPrivateFacility(BlockPos pos, EmeraldEnterpriseState enterprises) {
        WoodToolState.requireUnclaimed(this,pos);
        if (enterprises == null) return;
        if (!enterprises.writable()) throw new IllegalStateException("enterprise-property-unavailable");
        if (enterprises.facilityOwner(pos) != null) throw new IllegalArgumentException("public-asset-conflicts-with-enterprise");
    }
    public void registerCarrotPlot(String name, BlockPos pos) {
        WoodToolState.requireUnclaimed(this,pos);
        City c = requireCity(name);
        if (!c.allowsEdit(pos)) throw new IllegalArgumentException("carrot-plot-outside-permission");
        if (cropPlotOwner(pos) != null) throw new IllegalArgumentException("carrot-plot-already-owned");
        if (barrelOwner(pos) != null) throw new IllegalArgumentException("carrot-plot-conflicts-with-barrel");
        if (cropPlots(c.id).size() >= MAX_CROP_PLOTS) throw new IllegalArgumentException("carrot-plot-capacity");
        List<BlockPos> next = new ArrayList<>(c.carrotPlots); next.add(pos.toImmutable());
        cities.put(name, new City(c.id, c.name, c.center, c.radius, c.style, c.styleFallback, c.foodEnabled,
                c.leader, c.residents, c.barrels, c.exclusions, next, c.foodReplenishing));
        cropPlots.computeIfAbsent(c.id, ignored -> new ArrayList<>()).add(new CropPlot(pos,CropType.CARROT));
        changedKnowledge(c); markDirty();
    }
    /** Typed registration does not authorize harvesting or transfer ownership of a private farm. */
    public void registerCropPlot(String name,BlockPos pos,CropType type,EmeraldEnterpriseState enterprises) {
        requireUnclaimedPrivateFacility(pos,enterprises); registerCropPlot(name,pos,type);
    }
    private void registerCropPlot(String name,BlockPos pos,CropType type) {
        WoodToolState.requireUnclaimed(this,pos);
        Objects.requireNonNull(type);
        if(type==CropType.CARROT) { registerCarrotPlot(name,pos); return; }
        City c=requireCity(name);
        if(!c.allowsEdit(pos))throw new IllegalArgumentException("crop-plot-outside-permission");
        if(cropPlotOwner(pos)!=null)throw new IllegalArgumentException("crop-plot-already-owned");
        if(barrelOwner(pos)!=null)throw new IllegalArgumentException("crop-plot-conflicts-with-barrel");
        if(cropPlots(c.id).size()>=MAX_CROP_PLOTS)throw new IllegalArgumentException("crop-plot-capacity");
        cropPlots.computeIfAbsent(c.id, ignored -> new ArrayList<>()).add(new CropPlot(pos,type));
        changedKnowledge(c); markDirty();
    }
    public void registerBarrel(String name, BlockPos pos) {
        WoodToolState.requireUnclaimed(this,pos);
        City city = requireCity(name);
        if (!city.allowsEdit(pos)) throw new IllegalArgumentException("barrel-outside-permission");
        if (barrelOwner(pos) != null) throw new IllegalArgumentException("barrel-already-owned");
        if (cropPlotOwner(pos) != null) throw new IllegalArgumentException("barrel-conflicts-with-crop-plot");
        if (city.barrels.size() >= MAX_BARRELS) throw new IllegalArgumentException("barrel-capacity");
        List<BlockPos> next = new ArrayList<>(city.barrels); next.add(pos.toImmutable());
        cities.put(name, city.update(city.leader, city.residents, next, city.exclusions)); markDirty();
    }
    public void protect(String name, Area area) {
        City city = requireCity(name);
        if (!city.contains(new BlockPos(area.minX, 0, area.minZ))
                || !city.contains(new BlockPos(area.maxX, 0, area.maxZ)))
            throw new IllegalArgumentException("protection-outside-charter");
        if (city.barrels.stream().anyMatch(area::contains) || cropPlots(city.id).stream().anyMatch(p -> area.contains(p.pos())))
            throw new IllegalArgumentException("protection-conflicts-with-asset");
        if (city.exclusions.contains(area)) throw new IllegalArgumentException("duplicate-protection");
        if (city.exclusions.size() >= MAX_EXCLUSIONS) throw new IllegalArgumentException("protection-capacity");
        List<Area> next = new ArrayList<>(city.exclusions); next.add(area);
        cities.put(name, city.update(city.leader, city.residents, city.barrels, next)); markDirty();
    }
    private final Map<UUID,CitySuccession> succession=new HashMap<>();
    public CitySuccession succession(UUID city){return succession.getOrDefault(city,CitySuccession.disabled());}
    public void configureSuccession(String name,boolean enabled){
        var city=requireCity(name);var old=succession(city.id());
        if(enabled&&(city.leader()==null||!Boolean.TRUE.equals(city.residents().get(city.leader()))||!city.foodEnabled()||knownPublicPoint(city.leader())==null))throw new IllegalArgumentException("succession-charter-unavailable");
        if(old.enabled()==enabled)return;
        succession.put(city.id(),new CitySuccession(enabled,Math.addExact(old.charter(),1),null,null,old.results(),0));markDirty();
    }
    public CitySuccession.Nomination nominateSuccessor(UUID cityId,UUID vacancy,UUID candidate,long pointVersion,long tick){
        requireWritable();var city=cities.values().stream().filter(c->c.id().equals(cityId)).findFirst().orElseThrow();var old=succession(cityId);var point=publicPointNotice(cityId);
        if(city.leader()!=null||!old.enabled()||old.vacancy()==null||!old.vacancy().id().equals(vacancy)||old.nomination()!=null||!Boolean.TRUE.equals(city.residents().get(candidate))
                ||point==null||!point.active()||point.version()!=pointVersion)throw new IllegalArgumentException("succession-proposal-changed");
        var next=new CitySuccession.Nomination(UUID.randomUUID(),candidate,pointVersion,tick,Math.addExact(tick,6000));
        succession.put(cityId,new CitySuccession(true,old.charter(),old.vacancy(),next,old.results(),old.nextRequest()));markDirty();return next;
    }
    public void recordSuccessionResult(UUID city,String result){
        requireWritable();if(result.length()>160)throw new IllegalArgumentException("succession-result-invalid");var old=succession(city);var rows=new ArrayList<>(old.results());rows.add(result);while(rows.size()>8)rows.removeFirst();
        succession.put(city,new CitySuccession(old.enabled(),old.charter(),old.vacancy(),old.nomination(),rows,old.nextRequest()));markDirty();
    }
    public void deferSuccession(UUID city,long tick){requireWritable();var old=succession(city);succession.put(city,new CitySuccession(old.enabled(),old.charter(),old.vacancy(),old.nomination(),old.results(),tick));markDirty();}
    public void finishSuccession(UUID city,UUID nomination,String outcome,long tick){
        requireWritable();var old=succession(city);if(old.nomination()==null||!old.nomination().id().equals(nomination))return;
        succession.put(city,old.result(nomination+":"+outcome,Math.addExact(tick,1200),outcome.equals("APPOINTED")));markDirty();
    }
    /** Ordinary installation rollback only; never undo another leader or restore an old epoch. */
    public void withdrawInstalledLeader(String name,UUID expected){
        var city=requireCity(name);if(!Objects.equals(city.leader(),expected))return;
        changedKnowledge(city);cities.put(name,city.update(null,city.residents(),city.barrels(),city.exclusions()));markDirty();
    }
    public void died(UUID resident){died(resident,-1);}
    public void died(UUID resident,long tick) {

        if (!writable()) return;
        City city = residentOwner(resident);
        if (city == null || !Boolean.TRUE.equals(city.residents.get(resident))) return;
        var office=succession(city.id());
        if(tick>=0&&resident.equals(city.leader())&&office.enabled()){
            var vacancy=new CitySuccession.Vacancy(UUID.randomUUID(),resident,tick,office.charter());
            succession.put(city.id(),new CitySuccession(true,office.charter(),vacancy,null,office.results(),tick));
        }
        Map<UUID, Boolean> next = new LinkedHashMap<>(city.residents); next.put(resident, false);
        cities.put(city.name, city.update(resident.equals(city.leader) ? null : city.leader,
                next, city.barrels, city.exclusions)); markDirty();
    }

    private static void requireType(NbtCompound data, String key, int type) {
        if (!data.contains(key, type)) throw new IllegalArgumentException("invalid-field-" + key);
    }
    private static boolean bool(NbtCompound data, String key) {
        requireType(data, key, 1); byte value = data.getByte(key);
        if (value != 0 && value != 1) throw new IllegalArgumentException("invalid-boolean");
        return value == 1;
    }
    private static NbtList list(NbtCompound data, String key, int capacity) {
        requireType(data, key, 9); NbtList list = data.getList(key, 10);
        if (((NbtList)data.get(key)).size() != list.size() || list.size() > capacity)
            throw new IllegalArgumentException("invalid-list-" + key);
        return list;
    }
    private static String string(NbtCompound data, String key) {
        requireType(data, key, 8); return data.getString(key);
    }
    private static UUID uuid(NbtCompound data, String key) { return UUID.fromString(string(data, key)); }
    public static CityRegistryState fromNbt(NbtCompound data, RegistryWrapper.WrapperLookup ignored) {
        CityRegistryState state = new CityRegistryState();
        try {
            requireType(data, "schema", 3);
            int schema = data.getInt("schema");
            if (schema < 1 || schema > 5) throw new IllegalArgumentException("unsupported-schema");
            Set<UUID> ids = new HashSet<>();
            for (NbtElement element : list(data, "cities", MAX_CITIES)) {
                NbtCompound c = (NbtCompound)element;
                String name = string(c, "name"), style = string(c, "style");
                requireType(c, "center", 4); requireType(c, "radius", 3);
                City created = state.create(name, BlockPos.fromLong(c.getLong("center")), c.getInt("radius"),
                        style, bool(c, "styleFallback"));
                UUID id = uuid(c, "id"); if (!ids.add(id)) throw new IllegalArgumentException("duplicate-city-id");
                Map<UUID, Boolean> residents = new LinkedHashMap<>();
                for (NbtElement entry : list(c, "residents", MAX_RESIDENTS)) {
                    NbtCompound r = (NbtCompound)entry; UUID resident = uuid(r, "uuid");
                    if (residents.putIfAbsent(resident, bool(r, "alive")) != null
                            || state.residentOwner(resident) != null)
                        throw new IllegalArgumentException("duplicate-resident");
                }
                UUID leader = c.contains("leader") ? uuid(c, "leader") : null;
                if (leader != null && !Boolean.TRUE.equals(residents.get(leader)))
                    throw new IllegalArgumentException("invalid-leader");
                List<Area> exclusions = new ArrayList<>();
                for (NbtElement entry : list(c, "exclusions", MAX_EXCLUSIONS)) {
                    NbtCompound a = (NbtCompound)entry;
                    for (String key : List.of("minX", "minZ", "maxX", "maxZ")) requireType(a, key, 3);
                    Area area = new Area(a.getInt("minX"), a.getInt("minZ"), a.getInt("maxX"), a.getInt("maxZ"));
                    if (!created.contains(new BlockPos(area.minX, 0, area.minZ))
                            || !created.contains(new BlockPos(area.maxX, 0, area.maxZ)) || exclusions.contains(area))
                        throw new IllegalArgumentException("invalid-protection");
                    exclusions.add(area);
                }
                City loaded = new City(id, name, created.center, created.radius, style, created.styleFallback,
                        schema >= 2 && bool(c, "foodEnabled"),
                        leader, residents, List.of(), exclusions, List.of(), schema >= 3 && bool(c, "foodReplenishing"));
                state.cities.put(name, loaded);
                for (NbtElement entry : list(c, "barrels", MAX_BARRELS)) {
                    NbtCompound b = (NbtCompound)entry; requireType(b, "pos", 4);
                    state.registerBarrel(name, BlockPos.fromLong(b.getLong("pos")));
                }
                if(schema>=5) {
                    for(NbtElement entry:list(c,"cropPlots",MAX_CROP_PLOTS)) {
                        NbtCompound plot=(NbtCompound)entry; requireType(plot,"pos",4);
                        state.registerCropPlot(name,BlockPos.fromLong(plot.getLong("pos")),CropType.parse(string(plot,"crop")));
                    }
                    List<BlockPos> oldCarrots=new ArrayList<>();
                    for(NbtElement entry:list(c,"carrotPlots",MAX_CARROT_PLOTS)) {
                        NbtCompound plot=(NbtCompound)entry; requireType(plot,"pos",4);
                        oldCarrots.add(BlockPos.fromLong(plot.getLong("pos")));
                    }
                    if(!oldCarrots.equals(state.find(name).carrotPlots()))
                        throw new IllegalArgumentException("carrot-typed-plot-mismatch");
                } else if (schema >= 3) for (NbtElement entry : list(c, "carrotPlots", schema == 3 ? 8 : MAX_CARROT_PLOTS)) {
                    NbtCompound plot = (NbtCompound)entry; requireType(plot, "pos", 4);
                    // Old physical positions remain carrots in the same current-save registry.
                    state.registerCarrotPlot(name, BlockPos.fromLong(plot.getLong("pos")));
                }
            }
            for(var element:list(data,"cities",MAX_CITIES)){
                var c=(NbtCompound)element;if(!c.contains("publicPointNotice"))continue;
                requireType(c,"publicPointNotice",10);var n=c.getCompound("publicPointNotice");
                for(var key:List.of("point","version","published","changed"))requireType(n,key,4);
                if(!PUBLIC_POINT_SOURCE.equals(string(n,"source")))throw new IllegalArgumentException("public-point-source-invalid");
                var city=state.find(string(c,"name"));var notice=new PublicPointNotice(city.id(),BlockPos.fromLong(n.getLong("point")),n.getLong("version"),n.getLong("published"),n.getLong("changed"),bool(n,"active"));
                if(!notice.point().equals(city.center()))throw new IllegalArgumentException("public-point-address-invalid");
                state.publicPoints.put(city.id(),notice);
            }
            for(var element:list(data,"cities",MAX_CITIES)){
                var c=(NbtCompound)element;if(!c.contains("succession"))continue;requireType(c,"succession",10);
                var city=state.find(string(c,"name"));var office=CitySuccession.read(c.getCompound("succession"));
                if(office.vacancy()!=null&&!Boolean.FALSE.equals(city.residents().get(office.vacancy().former())))throw new IllegalArgumentException("succession-vacancy-source-invalid");
                state.succession.put(city.id(),office);
            }
            state.knowledgeEpochs.clear();
            state.setDirty(schema < 5);
        } catch (IllegalArgumentException | ClassCastException exception) {
            state.cities.clear(); state.cropPlots.clear(); state.publicPoints.clear();state.knowledgeEpochs.clear();state.succession.clear(); state.rejectedData = data.copy(); state.setDirty(false);
            String reason = exception.getMessage();
            state.diagnostic = "registry-locked:" + (reason != null && reason.matches("[a-z][a-z0-9-]{0,60}")
                    ? reason : "invalid-data");
        }
        return state;
    }
    @Override public NbtCompound writeNbt(NbtCompound data, RegistryWrapper.WrapperLookup ignored) {
        if (!writable()) return rejectedData.copy();
        data.putInt("schema", 5); NbtList entries = new NbtList();
        for (City city : cities.values()) {
            NbtCompound c = new NbtCompound(); c.putString("id", city.id.toString()); c.putString("name", city.name);
            c.putLong("center", city.center.asLong()); c.putInt("radius", city.radius); c.putString("style", city.style);
            c.putBoolean("styleFallback", city.styleFallback);
            c.putBoolean("foodEnabled", city.foodEnabled);
            if(succession.containsKey(city.id()))c.put("succession",succession(city.id()).write());
            c.putBoolean("foodReplenishing", city.foodReplenishing);
            var notice=publicPoints.get(city.id());if(notice!=null){
                var n=new NbtCompound();n.putLong("point",notice.point().asLong());n.putLong("version",notice.version());
                n.putLong("published",notice.publishedTick());n.putLong("changed",notice.changedTick());n.putBoolean("active",notice.active());
                n.putString("source",PUBLIC_POINT_SOURCE);c.put("publicPointNotice",n);
            }
            if (city.leader != null) c.putString("leader", city.leader.toString());
            NbtList residents = new NbtList(), barrels = new NbtList(), exclusions = new NbtList();
            city.residents.forEach((uuid, alive) -> { NbtCompound r = new NbtCompound();
                r.putString("uuid", uuid.toString()); r.putBoolean("alive", alive); residents.add(r); });
            city.barrels.forEach(pos -> { NbtCompound b = new NbtCompound(); b.putLong("pos", pos.asLong()); barrels.add(b); });
            city.exclusions.forEach(area -> { NbtCompound a = new NbtCompound();
                a.putInt("minX", area.minX); a.putInt("minZ", area.minZ);
                a.putInt("maxX", area.maxX); a.putInt("maxZ", area.maxZ); exclusions.add(a); });
            NbtList carrotPlots = new NbtList();
            city.carrotPlots.forEach(pos -> { NbtCompound p = new NbtCompound();
                p.putLong("pos", pos.asLong()); carrotPlots.add(p); });
            c.put("carrotPlots", carrotPlots);
            NbtList typedPlots=new NbtList();
            for(CropPlot plot:cropPlots(city.id)) {
                NbtCompound p=new NbtCompound(); p.putLong("pos",plot.pos().asLong());
                p.putString("crop",plot.type().id()); typedPlots.add(p);
            }
            c.put("cropPlots",typedPlots);
            c.put("residents", residents); c.put("barrels", barrels); c.put("exclusions", exclusions); entries.add(c);
        }
        data.put("cities", entries); return data;
    }
    @Override public void save(File file, RegistryWrapper.WrapperLookup lookup) {
        if (writable()) super.save(file, lookup);
    }
}
