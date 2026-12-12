package dev.zyzy.jev.city;

import java.util.*;
import java.nio.file.Files;
import net.minecraft.block.Blocks;
import net.minecraft.nbt.*;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.PersistentState;
import net.minecraft.datafixer.DataFixTypes;
import dev.zyzy.jev.city.economy.EmeraldEnterpriseState;

/** Current-save declarations and bounded actual results, never an inventory or an executable permission. */
public final class WoodMaterialState extends PersistentState {
    private static final String ID="jev_wood_materials_v1";
    private static final Type<WoodMaterialState> TYPE=new Type<>(WoodMaterialState::new,WoodMaterialState::read,DataFixTypes.SAVED_DATA_COMMAND_STORAGE);
    public record Renewal(String basis,UUID lastPlantActor,long lastPlantTick){
        public Renewal {if(basis==null||!basis.matches("(?:public-natural|owner-consent):.{3,140}")||lastPlantActor==null&&lastPlantTick!=-1||lastPlantActor!=null&&lastPlantTick<0)throw invalid("renewal");}
        boolean plantedAt(long now){return lastPlantActor!=null&&now>=lastPlantTick;}
        private NbtCompound nbt(){var n=new NbtCompound();n.putString("basis",basis);if(lastPlantActor!=null){n.putUuid("actor",lastPlantActor);n.putLong("tick",lastPlantTick);}return n;}
        private static Renewal read(NbtCompound n){
            boolean planted=n.contains("actor")||n.contains("tick");
            if(!n.getKeys().equals(planted?Set.of("basis","actor","tick"):Set.of("basis"))||!n.contains("basis",8)||planted&&(!n.containsUuid("actor")||!n.contains("tick",4)))throw invalid("renewal-fields");
            return new Renewal(n.getString("basis"),planted?n.getUuid("actor"):null,planted?n.getLong("tick"):-1);
        }
        private Map<String,Object> view(){var m=new LinkedHashMap<String,Object>();m.put("enabled",true);m.put("basis",basis);m.put("lastPlantActor",lastPlantActor==null?null:lastPlantActor.toString());m.put("lastPlantTick",lastPlantActor==null?null:lastPlantTick);return Collections.unmodifiableMap(m);}
    }
    public record AddressNotice(BlockPos point,String basis,long version,long publishedTick,boolean active){
        public AddressNotice {point=point.toImmutable();if(basis==null||basis.isBlank()||basis.length()>256||version<1||publishedTick<0)throw invalid("address-notice");}
        private NbtCompound nbt(){var n=new NbtCompound();n.putLong("point",point.asLong());n.putString("basis",basis);n.putLong("version",version);n.putLong("publishedTick",publishedTick);n.putBoolean("active",active);return n;}
        private static AddressNotice read(NbtCompound n){
            if(!n.getKeys().equals(Set.of("point","basis","version","publishedTick","active"))||!n.contains("point",4)||!n.contains("basis",8)||!n.contains("version",4)||!n.contains("publishedTick",4)||!n.contains("active",1)||n.getByte("active")<0||n.getByte("active")>1)throw invalid("address-notice-fields");
            return new AddressNotice(BlockPos.fromLong(n.getLong("point")),n.getString("basis"),n.getLong("version"),n.getLong("publishedTick"),n.getBoolean("active"));
        }
        public Map<String,Object> facts(){return Map.of("point",coordinates(point),"basis",basis,"version",version,"publishedTick",publishedTick,"active",active);}
    }
    public record Resource(UUID id,UUID city,UUID declarer,String basis,BlockPos center,BlockPos work,BlockPos plant,Map<BlockPos,String> logs,long version,Renewal renewal,AddressNotice addressNotice){
        public Resource(UUID id,UUID city,UUID declarer,String basis,BlockPos center,BlockPos work,BlockPos plant,Map<BlockPos,String> logs,long version){this(id,city,declarer,basis,center,work,plant,logs,version,null);}
        public Resource(UUID id,UUID city,UUID declarer,String basis,BlockPos center,BlockPos work,BlockPos plant,Map<BlockPos,String> logs,long version,Renewal renewal){this(id,city,declarer,basis,center,work,plant,logs,version,renewal,null);}
        public Resource{logs=Map.copyOf(logs);center=center.toImmutable();work=work.toImmutable();plant=plant.toImmutable();
            if(id==null||city==null||declarer==null||basis==null||!basis.matches("(?:public-natural|owner-consent):.{3,140}")||version<1||logs.isEmpty()&&renewal==null||logs.size()>8)throw invalid("resource");
            if(!inside(center,work)||!inside(center,plant)||logs.values().stream().anyMatch(s->!s.matches("Block\\{minecraft:oak_log}\\[axis=[xyz]]")))throw invalid("resource-geometry");
            for(var p:logs.keySet())if(!inside(center,p))throw invalid("resource-geometry");
            if(addressNotice!=null&&addressNotice.active()&&!addressNotice.point().equals(work))throw invalid("address-notice-work");}
        public Resource publishAddress(String publicationBasis,long tick){
            if(addressNotice!=null&&addressNotice.active()&&addressNotice.point().equals(work)&&addressNotice.basis().equals(publicationBasis))return this;
            return notice(new AddressNotice(work,publicationBasis,addressNotice==null?1:Math.addExact(addressNotice.version(),1),tick,true));
        }
        public Resource withdrawAddress(){return addressNotice==null||!addressNotice.active()?this:notice(new AddressNotice(addressNotice.point(),addressNotice.basis(),Math.addExact(addressNotice.version(),1),addressNotice.publishedTick(),false));}
        private Resource notice(AddressNotice value){return new Resource(id,city,declarer,basis,center,work,plant,logs,Math.addExact(version,1),renewal,value);}
        public boolean contains(BlockPos p){return inside(center,p);}
        public Resource enableRenewal(String useBasis){
            if(renewal!=null&&renewal.basis().equals(useBasis))return this;
            return revised(logs,new Renewal(useBasis,null,-1));
        }
        public Resource planted(UUID actor,long tick){
            if(renewal==null)return this;if(actor==null||tick<0||renewal.lastPlantActor()!=null&&tick<renewal.lastPlantTick())throw invalid("plant-time");
            var next=new Renewal(renewal.basis(),actor,tick);return next.equals(renewal)?this:revised(logs,next);
        }
        public Resource retired(BlockPos target){
            if(renewal==null||!logs.containsKey(target))return this;var next=new LinkedHashMap<>(logs);next.remove(target);return revised(next,renewal);
        }
        /** Merge only already observed facts; this pure change grants no world-reading or execution authority. */
        public Resource observed(Set<BlockPos> empty,Map<BlockPos,String> column,long now){
            if(renewal==null)return this;var next=new LinkedHashMap<>(logs);for(var p:empty)next.remove(p);
            if(renewal.plantedAt(now))for(var entry:column.entrySet()){
                var p=entry.getKey();if(p.getX()!=plant.getX()||p.getZ()!=plant.getZ()||p.getY()<plant.getY()||(long)p.getY()-plant.getY()>=8||!contains(p))throw invalid("renewal-column");
                if(!next.containsKey(p)&&next.size()<8)next.put(p,entry.getValue());
            }
            return next.equals(logs)?this:revised(next,renewal);
        }
        private Resource revised(Map<BlockPos,String> next,Renewal use){return new Resource(id,city,declarer,basis,center,work,plant,next,Math.addExact(version,1),use,addressNotice);}
    }
    public record Result(UUID actor,UUID resource,long tick,String action,String outcome,Map<String,Integer> items,Map<String,Integer> groundRemaining,String source,UUID city){
        public Result(UUID actor,UUID resource,long tick,String action,String outcome,Map<String,Integer> items,Map<String,Integer> groundRemaining){this(actor,resource,tick,action,outcome,items,groundRemaining,null,null);}
        public Result(UUID actor,UUID resource,long tick,String action,String outcome,Map<String,Integer> items){this(actor,resource,tick,action,outcome,items,Map.of());}
        public boolean ownInventory(){return "own-inventory".equals(source);}
        public static Result portable(UUID actor,UUID city,long tick){return new Result(actor,null,tick,"PLANKS","portable-one-batch",Map.of("minecraft:oak_log",1,"minecraft:oak_planks",4),Map.of(),"own-inventory",city);}
        public Result{items=Map.copyOf(items);groundRemaining=Map.copyOf(groundRemaining);if(tick<0||action==null||action.length()>32||outcome==null||outcome.length()>100||items.size()>3||groundRemaining.size()>3
                ||java.util.stream.Stream.concat(items.values().stream(),groundRemaining.values().stream()).anyMatch(n->n<0||n>512))throw invalid("result");
            if(source==null?(resource==null||city!=null):(!"own-inventory".equals(source)||resource!=null||actor==null||city==null||!action.equals("PLANKS")||!outcome.equals("portable-one-batch")||!items.equals(Map.of("minecraft:oak_log",1,"minecraft:oak_planks",4))||!groundRemaining.isEmpty()))throw invalid("result-source");}
        public Map<String,Object> ownFacts(){var out=new LinkedHashMap<String,Object>(facts());out.remove("actor");out.remove("resource");out.remove("city");return Collections.unmodifiableMap(out);}
        public Map<String,Object> facts(){var out=new LinkedHashMap<String,Object>();out.put("actor",actor==null?"unknown":actor.toString());if(resource!=null)out.put("resource",resource.toString());if(ownInventory()){out.put("source",source);out.put("city",city.toString());}out.put("tick",tick);out.put("action",action);out.put("outcome",outcome);out.put("items",items);out.put("groundRemaining",groundRemaining);return Collections.unmodifiableMap(out);}
    }
    private final LinkedHashMap<UUID,Resource> resources=new LinkedHashMap<>();
    private final ArrayDeque<Result> results=new ArrayDeque<>();
    private final Map<UUID,Map<String,Object>> renewalObservations=new HashMap<>();
    /** Deliberation only, scoped to this saved world's boot. Never persisted or used as seen-resource knowledge. */
    private final Map<UUID,Map<UUID,AddressReview>> addressReviews=new HashMap<>();
    record AddressReview(UUID city,UUID actor,long epoch,UUID resource,AddressNotice notice,net.minecraft.inventory.SimpleInventory image,Map<String,Object> needs){
        AddressReview {image=WoodMaterialItems.copy(image);needs=Collections.unmodifiableMap(new LinkedHashMap<>(needs));}
        boolean same(AddressReview next){return next!=null&&city.equals(next.city)&&actor.equals(next.actor)&&epoch==next.epoch&&resource.equals(next.resource)&&notice.equals(next.notice)&&WoodMaterialItems.equal(image,next.image)&&needs.equals(next.needs);}
    }
    boolean addressNeedsReview(AddressReview facts){var own=addressReviews.get(facts.actor());return own==null||!facts.same(own.get(facts.resource()));}
    void reviewedAddresses(List<AddressReview> shown){for(var facts:shown)addressReviews.computeIfAbsent(facts.actor(),id->new HashMap<>()).put(facts.resource(),facts);}
    void retainAddressReviews(CityRegistryState.City city){
        addressReviews.entrySet().removeIf(e->!Boolean.TRUE.equals(city.residents().get(e.getKey()))&&e.getValue().values().stream().anyMatch(v->v.city().equals(city.id())));
        for(var own:addressReviews.values())own.entrySet().removeIf(e->!resources.containsKey(e.getKey()));
    }
    private NbtCompound rejected;
    private WoodMaterialState(){}
    public boolean writable(){return rejected==null;}
    public List<Resource> forCity(UUID city){return resources.values().stream().filter(r->r.city().equals(city)).toList();}
    public Resource resource(UUID id){return resources.get(id);}
    private void add(Resource r){
        if(!writable()||resources.containsKey(r.id())||forCity(r.city()).size()>=8||resources.size()>=CityRegistryState.MAX_CITIES*8)throw invalid("resource-capacity-or-duplicate");
        if(resources.values().stream().anyMatch(other->Math.abs((long)other.center().getX()-r.center().getX())<=8&&Math.abs((long)other.center().getY()-r.center().getY())<=8&&Math.abs((long)other.center().getZ()-r.center().getZ())<=8))throw invalid("resource-overlap");resources.put(r.id(),r);
    }
    public List<Result> recent(UUID actor){return results.stream().filter(r->Objects.equals(actor,r.actor())).toList();}
    public Map<String,Object> inspect(UUID city){
        if(!writable())throw invalid("state-locked");var points=forCity(city);var ids=points.stream().map(Resource::id).collect(java.util.stream.Collectors.toSet());
        var rows=points.stream().map(r->{var row=new LinkedHashMap<String,Object>();row.put("id",r.id().toString());row.put("version",r.version());row.put("basis",r.basis());row.put("center",coordinates(r.center()));row.put("work",coordinates(r.work()));row.put("plant",coordinates(r.plant()));row.put("logs",r.logs().entrySet().stream().map(e->Map.of("position",coordinates(e.getKey()),"originalState",e.getValue())).toList());
            row.put("renewal",r.renewal()==null?Map.of("enabled",false):r.renewal().view());row.put("renewalObservation",renewalObservations.get(r.id()));row.put("addressNotice",r.addressNotice()==null?null:r.addressNotice().facts());return Collections.unmodifiableMap(row);}).toList();
        return Map.of("resources",rows,"results",results.stream().filter(r->r.ownInventory()?city.equals(r.city()):ids.contains(r.resource())).map(Result::facts).toList(),"meaning","Administrative read only. Not an AI observation, action permission, material inventory or financial ledger.");
    }
    private static List<Integer> coordinates(BlockPos p){return List.of(p.getX(),p.getY(),p.getZ());}
    public static WoodMaterialState lookup(ServerWorld world){
        if(world!=world.getServer().getOverworld()||!world.getServer().isOnThread())throw invalid("world");
        var manager=world.getPersistentStateManager();var value=manager.get(TYPE,ID);if(value!=null)return value;
        if(Files.notExists(world.getServer().getSavePath(WorldSavePath.ROOT).resolve("data/"+ID+".dat")))return null;
        var locked=new WoodMaterialState();locked.rejected=new NbtCompound();manager.set(ID,locked);return locked;
    }
    private static WoodMaterialState get(ServerWorld w){var s=lookup(w);if(s!=null)return s;var created=new WoodMaterialState();w.getPersistentStateManager().set(ID,created);return created;}
    static boolean inside(BlockPos c,BlockPos p){return Math.abs((long)c.getX()-p.getX())<=4&&Math.abs((long)c.getY()-p.getY())<=4&&Math.abs((long)c.getZ()-p.getZ())<=4;}
    public static boolean allowed(ServerWorld w,CityRegistryState.City city,BlockPos p){
        if(city==null||!city.allowsEdit(p)||w.isOutOfHeightLimit(p)||!w.getWorldBorder().contains(p)||!w.isChunkLoaded(p)
                ||w.getChunkManager().getWorldChunk(p.getX()>>4,p.getZ()>>4)==null)return false;
        var registry=CityRegistryState.lookup(w);var enterprises=EmeraldEnterpriseState.lookup(w);
        return registry!=null&&registry.writable()&&registry.all().stream().noneMatch(c->!c.id().equals(city.id())&&c.contains(p))
                &&!city.barrels().contains(p)&&registry.cropPlots(city.id()).stream().noneMatch(c->c.pos().equals(p))
                &&(enterprises==null||enterprises.writable()&&enterprises.facilityOwner(p)==null);
    }
    /** The supplied basis is an explicit administrative attestation; no shape heuristic grants timber rights. */
    public static Resource declare(ServerWorld w,String cityName,UUID declarer,String basis,BlockPos center,BlockPos work,BlockPos plant,BlockPos log){
        var registry=CityRegistryState.lookup(w);var city=registry==null?null:registry.find(cityName);if(city==null)throw invalid("city");
        var state=get(w);if(!state.writable()||state.forCity(city.id()).size()>=8||state.resources.size()>=CityRegistryState.MAX_CITIES*8)throw invalid("capacity-or-locked");
        var view=new LoadedBlockView(w);
        for(var p:BlockPos.iterate(center.add(-4,-4,-4),center.add(4,4,4)))if(!allowed(w,city,p))throw invalid("scope-unloaded-or-protected");
        if(state.resources.values().stream().anyMatch(r->Math.abs((long)r.center().getX()-center.getX())<=8&&Math.abs((long)r.center().getY()-center.getY())<=8&&Math.abs((long)r.center().getZ()-center.getZ())<=8))throw invalid("resource-overlap");
        var block=view.getBlockState(log);if(!block.isOf(Blocks.OAK_LOG)||!view.complete())throw invalid("existing-oak-required");
        var r=new Resource(UUID.randomUUID(),city.id(),declarer,basis,center,work,plant,Map.of(log.toImmutable(),block.toString()),1);
        if(!WoodMaterialWork.safeWork(w,city,work))throw invalid("unsafe-workpoint");
        state.add(r);state.markDirty();return r;
    }
    public static Resource addLog(ServerWorld w,String cityName,UUID id,BlockPos log){
        var s=lookup(w);var cities=CityRegistryState.lookup(w);var city=cities==null?null:cities.find(cityName);var r=s==null?null:s.resource(id);
        if(s==null||!s.writable()||city==null||r==null||!r.city().equals(city.id())||r.logs().size()>=8||r.logs().containsKey(log)||!r.contains(log)||!allowed(w,city,log))throw invalid("add-log-unavailable");
        var view=new LoadedBlockView(w);var block=view.getBlockState(log);if(!block.isOf(Blocks.OAK_LOG)||!view.complete())throw invalid("existing-oak-required");
        var logs=new LinkedHashMap<>(r.logs());logs.put(log.toImmutable(),block.toString());var updated=r.revised(logs,r.renewal());s.resources.put(id,updated);s.markDirty();return updated;
    }
    /** Publication attests an initial charter's explicit disclosure basis, independently of existing use rights. */
    public static Resource publishAddress(ServerWorld w,String cityName,UUID id,String basis){
        var s=lookup(w);var cities=CityRegistryState.lookup(w);var city=cities==null?null:cities.find(cityName);var r=s==null?null:s.resource(id);
        if(s==null||!s.writable()||cities==null||!cities.writable()||city==null||r==null||!r.city().equals(city.id())||!allowed(w,city,r.work()))throw invalid("address-publication-unavailable");
        var next=r.publishAddress(basis,w.getTime());s.replace(r,next);return next;
    }
    public static Resource withdrawAddress(ServerWorld w,String cityName,UUID id){
        var s=lookup(w);var cities=CityRegistryState.lookup(w);var city=cities==null?null:cities.find(cityName);var r=s==null?null:s.resource(id);
        if(s==null||!s.writable()||cities==null||!cities.writable()||city==null||r==null||!r.city().equals(city.id()))throw invalid("address-withdrawal-unavailable");
        var next=r.withdrawAddress();s.replace(r,next);return next;
    }
    public static Resource enableRenewal(ServerWorld w,String cityName,UUID id,String basis){
        var s=lookup(w);var cities=CityRegistryState.lookup(w);var city=cities==null?null:cities.find(cityName);var r=s==null?null:s.resource(id);
        if(s==null||!s.writable()||city==null||r==null||!r.city().equals(city.id())||!cities.writable())throw invalid("renewal-unavailable");
        for(var pos:new java.util.HashSet<>(List.of(r.center(),r.work(),r.plant(),r.plant().down())))if(!allowed(w,city,pos))throw invalid("renewal-scope");
        for(var pos:r.logs().keySet())if(!allowed(w,city,pos))throw invalid("renewal-scope");
        var next=r.enableRenewal(basis);s.replace(r,next);return next;
    }
    private void replace(Resource expected,Resource next){
        if(!writable()||!expected.equals(resources.get(expected.id())))throw invalid("resource-changed");
        if(!next.equals(expected)){resources.put(next.id(),next);markDirty();}
    }
    static void planted(ServerWorld w,Resource expected,UUID actor,long tick){var s=lookup(w);if(s==null)throw invalid("unavailable");s.replace(expected,expected.planted(actor,tick));}
    /** Called only after native drop/origin marking and actual drop counts have finished. */
    static void harvested(ServerWorld w,Resource expected,BlockPos target){var s=lookup(w);if(s==null)throw invalid("unavailable");s.replace(expected,expected.retired(target));}
    private static boolean locallyVisible(ServerWorld w,CityRegistryState.City city,net.minecraft.entity.passive.VillagerEntity actor,BlockPos pos){
        return allowed(w,city,pos)&&actor.getPos().squaredDistanceTo(net.minecraft.util.math.Vec3d.ofCenter(pos))<=24*24&&CityFoodScope.visible(w,actor,pos);
    }
    static void observeRenewal(ServerWorld w,CityRegistryState.City city,net.minecraft.entity.passive.VillagerEntity actor,Resource r){
        var s=lookup(w);if(s==null||!s.writable()||r.renewal()==null||!r.equals(s.resource(r.id()))||!r.city().equals(city.id())
                ||!Boolean.TRUE.equals(city.residents().get(actor.getUuid()))||!city.foodEnabled()||!city.contains(actor.getBlockPos())
                ||actor.getWorld()!=w||w.getEntity(actor.getUuid())!=actor||actor.getPos().squaredDistanceTo(net.minecraft.util.math.Vec3d.ofCenter(r.center()))>24*24)return;
        var empty=new LinkedHashSet<BlockPos>();var column=new LinkedHashMap<BlockPos,String>();int unknown=0,mismatched=0;String stop="no-current-plant-fact";
        for(var pos:r.logs().keySet().stream().sorted().toList()){
            if(!locallyVisible(w,city,actor,pos)){unknown++;continue;}var view=new LoadedBlockView(w);var block=view.getBlockState(pos);
            if(!view.complete()){unknown++;continue;}if(block.isAir())empty.add(pos);else if(!block.toString().equals(r.logs().get(pos)))mismatched++;
        }
        if(r.renewal().plantedAt(w.getTime())){
            stop="column-limit";
            for(int i=0;i<8;i++){
                var pos=r.plant().up(i);if(!r.contains(pos)){stop="resource-boundary";break;}
                if(!locallyVisible(w,city,actor,pos)){unknown++;stop="unknown-or-not-visible";break;}
                var view=new LoadedBlockView(w);var block=view.getBlockState(pos);if(!view.complete()){unknown++;stop="unknown-loaded-state";break;}
                if(!block.isOf(Blocks.OAK_LOG)){stop=block.isAir()?"observed-air":"observed-non-log";break;}column.put(pos,block.toString());
            }
        }
        var next=r.observed(empty,column,w.getTime());s.replace(r,next);
        int additions=(int)next.logs().keySet().stream().filter(p->!r.logs().containsKey(p)).count();int removed=(int)r.logs().keySet().stream().filter(p->!next.logs().containsKey(p)).count();
        var report=new LinkedHashMap<String,Object>();report.put("actor",actor.getUuid().toString());report.put("tick",w.getTime());report.put("source","resident-current-nearby-world");report.put("oldVersion",r.version());report.put("version",next.version());report.put("seenColumn",column.size());report.put("removedEmpty",removed);report.put("added",additions);report.put("unknown",unknown);report.put("mismatchedRegistered",mismatched);report.put("partial",true);report.put("stop",stop);report.put("capacityLimited",additions<column.keySet().stream().filter(p->!r.logs().containsKey(p)).count());report.put("meaning","Only current visible plant column; outside-column shape and natural growth origin unknown. Observation is not harvest, pickup or a model choice.");s.renewalObservations.put(r.id(),Collections.unmodifiableMap(report));
    }
    public static void record(ServerWorld w,Result r){var s=r.ownInventory()?get(w):lookup(w);if(s==null||!s.writable())throw invalid("history-unavailable");if(r.ownInventory()){var registry=CityRegistryState.lookup(w);var city=registry==null?null:registry.residentOwner(r.actor());if(city==null||!city.id().equals(r.city())||!Boolean.TRUE.equals(city.residents().get(r.actor()))||!(w.getEntity(r.actor()) instanceof net.minecraft.entity.passive.VillagerEntity actor)||!actor.isAlive()||actor.isRemoved())throw invalid("history-city");}else if(s.resource(r.resource())==null)throw invalid("history-unavailable");s.results.addLast(r);while(s.results.size()>64)s.results.removeFirst();s.markDirty();}
    @Override public NbtCompound writeNbt(NbtCompound n,RegistryWrapper.WrapperLookup lookup){
        if(rejected!=null)return rejected.copy();n.putInt("schema",results.stream().anyMatch(Result::ownInventory)?2:1);var points=new NbtList();
        for(var r:resources.values()){var row=new NbtCompound();row.putUuid("id",r.id());row.putUuid("city",r.city());row.putUuid("declarer",r.declarer());row.putString("basis",r.basis());row.putLong("center",r.center().asLong());row.putLong("work",r.work().asLong());row.putLong("plant",r.plant().asLong());row.putLong("version",r.version());if(r.renewal()!=null)row.put("renewal",r.renewal().nbt());if(r.addressNotice()!=null)row.put("addressNotice",r.addressNotice().nbt());var logs=new NbtList();r.logs().forEach((p,state)->{var v=new NbtCompound();v.putLong("pos",p.asLong());v.putString("state",state);logs.add(v);});row.put("logs",logs);points.add(row);}n.put("resources",points);
        var history=new NbtList();for(var r:results){var row=new NbtCompound();if(r.actor()!=null)row.putUuid("actor",r.actor());if(r.resource()!=null)row.putUuid("resource",r.resource());if(r.ownInventory()){row.putString("source",r.source());row.putUuid("city",r.city());}row.putLong("tick",r.tick());row.putString("action",r.action());row.putString("outcome",r.outcome());var items=new NbtCompound();r.items().forEach(items::putInt);row.put("items",items);var ground=new NbtCompound();r.groundRemaining().forEach(ground::putInt);row.put("groundRemaining",ground);history.add(row);}n.put("results",history);return n;
    }
    static WoodMaterialState read(NbtCompound n,RegistryWrapper.WrapperLookup ignored){
        var s=new WoodMaterialState();try{if(!n.contains("schema",3)||(n.getInt("schema")!=1&&n.getInt("schema")!=2)||!n.getKeys().equals(Set.of("schema","resources","results")))throw invalid("schema");var points=rows(n,"resources",CityRegistryState.MAX_CITIES*8);
            for(var e:points){var r=(NbtCompound)e;for(var key:List.of("center","work","plant","version"))if(!r.contains(key,4))throw invalid("resource-fields");if(!r.contains("basis",8)||!r.contains("logs",9))throw invalid("resource-fields");var logs=new LinkedHashMap<BlockPos,String>();for(var v:rows(r,"logs",8)){var entry=(NbtCompound)v;if(!entry.contains("pos",4)||!entry.contains("state",8))throw invalid("log-fields");if(logs.put(BlockPos.fromLong(entry.getLong("pos")),entry.getString("state"))!=null)throw invalid("duplicate-log");}var resource=new Resource(r.getUuid("id"),r.getUuid("city"),r.getUuid("declarer"),r.getString("basis"),BlockPos.fromLong(r.getLong("center")),BlockPos.fromLong(r.getLong("work")),BlockPos.fromLong(r.getLong("plant")),logs,r.getLong("version"),r.contains("renewal")?readRenewal(r):null,r.contains("addressNotice")?readNotice(r):null);s.add(resource);}
            var history=rows(n,"results",64);for(var e:history){var r=(NbtCompound)e;if(!r.contains("tick",4)||!r.contains("action",8)||!r.contains("outcome",8)||!r.contains("items",10)||!r.contains("groundRemaining",10))throw invalid("history-fields");var items=new LinkedHashMap<String,Integer>();var counts=r.getCompound("items");for(var key:counts.getKeys()){if(!counts.contains(key,3))throw invalid("item-count");items.put(key,counts.getInt(key));}var ground=new LinkedHashMap<String,Integer>();var remaining=r.getCompound("groundRemaining");for(var key:remaining.getKeys()){if(!remaining.contains(key,3))throw invalid("ground-count");ground.put(key,remaining.getInt(key));}if(r.contains("city")&&!r.contains("source")||r.contains("source")&&(n.getInt("schema")!=2||!r.getKeys().equals(Set.of("actor","city","tick","action","source","outcome","items","groundRemaining"))||!r.contains("source",8)||!r.containsUuid("actor")||!r.containsUuid("city")))throw invalid("portable-result-fields");var result=new Result(r.containsUuid("actor")?r.getUuid("actor"):null,r.contains("source")?null:r.getUuid("resource"),r.getLong("tick"),r.getString("action"),r.getString("outcome"),items,ground,r.contains("source")?r.getString("source"):null,r.contains("source")?r.getUuid("city"):null);if(!result.ownInventory()&&s.resource(result.resource())==null)throw invalid("orphan-result");s.results.add(result);}s.setDirty(false);return s;
        }catch(RuntimeException malformed){s.resources.clear();s.results.clear();s.rejected=n.copy();s.setDirty(false);return s;}
    }
    private static AddressNotice readNotice(NbtCompound resource){if(!resource.contains("addressNotice",10))throw invalid("address-notice-type");return AddressNotice.read(resource.getCompound("addressNotice"));}
    private static Renewal readRenewal(NbtCompound resource){if(!resource.contains("renewal",10))throw invalid("renewal-type");return Renewal.read(resource.getCompound("renewal"));}
    private static NbtList rows(NbtCompound n,String key,int maximum){var value=n.get(key);if(!(value instanceof NbtList rows)||rows.size()>maximum||!rows.isEmpty()&&rows.getHeldType()!=10)throw invalid("rows-"+key);return rows;}
    private static IllegalArgumentException invalid(String reason){return new IllegalArgumentException("wood-"+reason);}
}
