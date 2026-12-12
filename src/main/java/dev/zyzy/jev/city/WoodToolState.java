package dev.zyzy.jev.city;

import java.nio.file.Files;
import java.util.*;
import net.minecraft.block.Blocks;
import net.minecraft.datafixer.DataFixTypes;
import net.minecraft.nbt.*;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.PersistentState;

/** Ordinary site rights and the resident's own one-tile preference. No work, goods or payment permission. */
public final class WoodToolState extends PersistentState {
    private static final String ID="jev_wood_tools_v1";
    private static final Type<WoodToolState> TYPE=new Type<>(WoodToolState::new,WoodToolState::read,DataFixTypes.SAVED_DATA_COMMAND_STORAGE);
    private static final Set<WoodToolState> LOADED=Collections.newSetFromMap(new WeakHashMap<>());
    public record UseSite(UUID id,UUID city,UUID actor,UUID declarer,String basis,BlockPos table,BlockPos tableFoot,BlockPos tile,BlockPos tileFoot,long version,boolean active,String tablePlacementBasis,String personalCropBasis){
        public UseSite(UUID id,UUID city,UUID actor,UUID declarer,String basis,BlockPos table,BlockPos tableFoot,BlockPos tile,BlockPos tileFoot,long version,boolean active,String tablePlacementBasis){this(id,city,actor,declarer,basis,table,tableFoot,tile,tileFoot,version,active,tablePlacementBasis,null);}
        public UseSite(UUID id,UUID city,UUID actor,UUID declarer,String basis,BlockPos table,BlockPos tableFoot,BlockPos tile,BlockPos tileFoot,long version,boolean active){this(id,city,actor,declarer,basis,table,tableFoot,tile,tileFoot,version,active,null);}
        public UseSite {
            Objects.requireNonNull(id);Objects.requireNonNull(city);Objects.requireNonNull(actor);Objects.requireNonNull(declarer);
            table=table.toImmutable();tableFoot=tableFoot.toImmutable();tile=tile.toImmutable();tileFoot=tileFoot.toImmutable();
            if(basis==null||basis.isBlank()||basis.length()>256||version<1||table.equals(tile))throw invalid("site");
            if(personalCropBasis!=null&&(personalCropBasis.isBlank()||personalCropBasis.length()>256))throw invalid("crop-basis");
            if(tablePlacementBasis!=null&&(tablePlacementBasis.isBlank()||tablePlacementBasis.length()>256||tableFoot.equals(table)||tableFoot.up().equals(table)))throw invalid("placement-basis-or-foot");
            for(var p:List.of(table,tableFoot,tileFoot))if(Math.abs((long)p.getX()-tile.getX())>24||Math.abs((long)p.getY()-tile.getY())>24||Math.abs((long)p.getZ()-tile.getZ())>24)throw invalid("site-range");
        }
        public Map<String,Object> facts(){var out=new LinkedHashMap<String,Object>();out.put("id",id.toString());out.put("version",version);out.put("basis",basis);out.put("table",xyz(table));out.put("tableFoot",xyz(tableFoot));out.put("tile",xyz(tile));out.put("tileFoot",xyz(tileFoot));out.put("active",active);out.put("tablePlacementBasis",tablePlacementBasis);out.put("personalCropBasis",personalCropBasis);out.put("meaning","Explicit exact table/land rights only. A placement basis permits this empty table cell/support and subsequent use. A personal crop basis additionally permits this soil/crop cell and private produce. No basis approves an action, demand or future yield.");return Collections.unmodifiableMap(out);}
    }
    public enum Goal { PREPARE_ONLY, PERSONAL_CROP_ONE, MAKE_FOR_SALE, PREPARE_FARM_BARREL }
    public record Purpose(UUID actor,UUID site,long siteVersion,CityRegistryState.CropType crop,long tick,Goal goal){
        public Purpose(UUID actor,UUID site,long siteVersion,CityRegistryState.CropType crop,long tick){this(actor,site,siteVersion,crop,tick,Goal.PREPARE_ONLY);}
        public Purpose {Objects.requireNonNull(goal);Objects.requireNonNull(actor);Objects.requireNonNull(site);if((goal==Goal.MAKE_FOR_SALE||goal==Goal.PREPARE_FARM_BARREL)!=(crop==null)||siteVersion<1||tick<0)throw invalid("purpose");}
        public Map<String,Object> facts(){var f=new LinkedHashMap<String,Object>();f.put("site",site.toString());f.put("siteVersion",siteVersion);f.put("crop",crop==null?null:crop.id());f.put("acceptedTick",tick);f.put("goal",goal==Goal.PREPARE_ONLY?"PLAN_PREPARE_CROP_TILE":goal.name());return Collections.unmodifiableMap(f);}
    }
    public record BarrelRight(UUID id,UUID city,UUID actor,UUID site,long siteVersion,UUID declarer,String basis,BlockPos target,BlockPos foot,long version){
        public BarrelRight{
            Objects.requireNonNull(id);Objects.requireNonNull(city);Objects.requireNonNull(actor);Objects.requireNonNull(site);Objects.requireNonNull(declarer);
            target=target.toImmutable();foot=foot.toImmutable();
            if(siteVersion<1||version<1||basis==null||basis.isBlank()||basis.length()>256||target.equals(foot)||target.equals(foot.up())
                    ||!net.minecraft.world.World.isValid(target)||!net.minecraft.world.World.isValid(target.down())||!net.minecraft.world.World.isValid(foot)
                    ||target.getSquaredDistance(foot)>9)throw invalid("barrel-right");
        }
        public Map<String,Object> facts(){return Map.of("id",id.toString(),"city",city.toString(),"actor",actor.toString(),"site",site.toString(),"siteVersion",siteVersion,"version",version,"target",xyz(target),"foot",xyz(foot),"basis",basis,"use","one own farm barrel; separate same-owner enterprise founding only; opening faces UP");}
    }
    public record PlacedBarrel(BarrelRight right,long tick){public PlacedBarrel{Objects.requireNonNull(right);if(tick<0)throw invalid("barrel-tick");}}
    public record MarketStep(long tick,String stage,String choice,UUID request){
        public MarketStep{Objects.requireNonNull(request);if(tick<0||stage==null||stage.isBlank()||stage.length()>40||choice==null||choice.isBlank()||choice.length()>100)throw invalid("market-step");}
        public Map<String,Object> facts(){return Map.of("tick",tick,"stage",stage,"choice",choice,"request",request.toString());}
    }
    public record MarketRound(UUID id,UUID counterparty,String side,int requested,Integer quantity,Integer price,List<MarketStep> steps,Integer movedOakPlanks,Integer movedEmeralds,Integer hoeDamage,Integer movedWoodenHoes){
        public MarketRound(UUID id,UUID counterparty,String side,int requested,Integer quantity,Integer price,List<MarketStep> steps,Integer movedOakPlanks,Integer movedEmeralds){this(id,counterparty,side,requested,quantity,price,steps,movedOakPlanks,movedEmeralds,null,null);}
        public MarketRound{Objects.requireNonNull(id);Objects.requireNonNull(counterparty);steps=List.copyOf(steps);if(!Set.of("buyer","seller").contains(side)||requested<1||requested>8||quantity!=null&&(quantity<1||quantity>8)||price!=null&&(price<1||price>128)||steps.size()>8||movedOakPlanks!=null&&(movedOakPlanks < -8||movedOakPlanks>8)||movedEmeralds!=null&&(movedEmeralds < -128||movedEmeralds>128)||(movedOakPlanks==null)!=(movedEmeralds==null))throw invalid("market-round");if(hoeDamage==null?movedWoodenHoes!=null:!WoodToolItems.supportedHoeDamage(hoeDamage)||(movedWoodenHoes==null)!=(movedEmeralds==null)||movedOakPlanks!=null&&movedOakPlanks!=0||movedWoodenHoes!=null&&(movedWoodenHoes < -8||movedWoodenHoes>8))throw invalid("tool-market-round");}
        public Map<String,Object> facts(){var f=new LinkedHashMap<String,Object>();f.put("id",id.toString());f.put("counterparty",counterparty.toString());f.put("side",side);f.put("requested",requested);f.put("quantity",quantity);f.put("wholeBatchEmeralds",price);f.put("steps",steps.stream().map(MarketStep::facts).toList());f.put("movedOakPlanks",movedOakPlanks);f.put("movedEmeralds",movedEmeralds);if(hoeDamage!=null){f.put("item","minecraft:wooden_hoe");f.put("hoeDamage",hoeDamage);f.put("movedWoodenHoes",movedWoodenHoes);}return Collections.unmodifiableMap(f);}
    }
    public record Result(UUID actor,UUID site,long tick,String action,String outcome,MarketRound market,Map<String,Integer> cropItems){
        public Result(UUID actor,UUID site,long tick,String action,String outcome,MarketRound market){this(actor,site,tick,action,outcome,market,Map.of());}
        public Result(UUID actor,UUID site,long tick,String action,String outcome){this(actor,site,tick,action,outcome,null);}
        public Result{cropItems=Map.copyOf(cropItems);int total=0;if(cropItems.size()>8)throw invalid("crop-items");for(var e:cropItems.entrySet()){if(!e.getKey().matches("[a-z0-9_.-]+:[a-z0-9_./-]+")||e.getValue()<1)throw invalid("crop-items");total=Math.addExact(total,e.getValue());}if(total>512)throw invalid("crop-items");Objects.requireNonNull(actor);if(tick<0||action==null||action.length()>64||outcome==null||outcome.length()>100||site==null&&market==null&&!Set.of("PUBLISH_OAK","PUBLISH_HOE","WAIT").contains(action))throw invalid("result");}
        public Map<String,Object> facts(){var f=new LinkedHashMap<String,Object>();f.put("tick",tick);f.put("action",action);f.put("outcome",outcome);f.put("site",site==null?null:site.toString());if(market!=null)f.put("market",market.facts());if(!cropItems.isEmpty())f.put("actualCropItems",cropItems);return Collections.unmodifiableMap(f);}
    }
    private final LinkedHashMap<UUID,UseSite> sites=new LinkedHashMap<>();
    public record Planting(UUID site,UUID actor,CityRegistryState.CropType crop,long siteVersion,long tick,boolean intact){
        public Planting {Objects.requireNonNull(site);Objects.requireNonNull(actor);if(!cropSupported(crop)||siteVersion<1||tick<0)throw invalid("planting");}
        public Map<String,Object> facts(){return Map.of("actor",actor.toString(),"crop",crop.id(),"siteVersion",siteVersion,"plantedTick",tick,"intact",intact);}
    }
    private final Map<UUID,Planting> plantings=new LinkedHashMap<>();
    private final Map<UUID,Purpose> purposes=new LinkedHashMap<>();
    private final ArrayDeque<Result> results=new ArrayDeque<>();
    private final Map<UUID,BarrelRight> barrelRights=new LinkedHashMap<>();
    private final Map<BlockPos,PlacedBarrel> placedBarrels=new LinkedHashMap<>();
    private NbtCompound rejected;
    private CityRegistryState registry;
    WoodToolState(){}
    public boolean writable(){return rejected==null;}
    public UseSite site(UUID id){return sites.get(id);}
    public UseSite forActor(UUID actor){return sites.values().stream().filter(s->s.actor().equals(actor)).findFirst().orElse(null);}
    public Purpose purpose(UUID actor){return purposes.get(actor);}
    public List<Result> recent(UUID actor){return results.stream().filter(r->r.actor().equals(actor)).toList();}
    public Planting planting(UUID site){return plantings.get(site);}
    public BarrelRight barrelRight(UUID actor){return barrelRights.get(actor);}
    public List<PlacedBarrel> placedBarrels(){return List.copyOf(placedBarrels.values());}
    public boolean protectedPosition(BlockPos p){return cropProtectedPosition(p)||placedBarrels.containsKey(p)||barrelRights.values().stream().anyMatch(r->r.target().equals(p));}
    void requireEnterpriseUnclaimed(BlockPos pos,UUID city,UUID owner,UUID operator,BlockPos barrel){
        if(!writable()||cropProtectedPosition(pos)||barrelRights.values().stream().anyMatch(r->r.target().equals(pos)))throw invalid("protected-or-unknown");
        var placed=placedBarrels.get(pos);
        if(placed!=null&&(!pos.equals(barrel)||!placed.right().city().equals(city)||!placed.right().actor().equals(owner)||!owner.equals(operator)))throw invalid("own-farm-barrel-only");
    }
    public static void requireEnterpriseUnclaimed(ServerWorld w,BlockPos pos,UUID city,UUID owner,UUID operator,BlockPos barrel){var s=lookup(w);if(s!=null)s.requireEnterpriseUnclaimed(pos,city,owner,operator,barrel);}
    void putBarrelRight(BarrelRight right){
        var site=site(right.site());var old=barrelRights.get(right.actor());
        if(!writable()||site==null||!site.active()||!site.actor().equals(right.actor())||!site.city().equals(right.city())||site.version()!=right.siteVersion()
                ||old!=null&&right.version()<=old.version()||barrelRights.size()>=CityRegistryState.MAX_CITIES*CityRegistryState.MAX_RESIDENTS&&old==null
                ||placedBarrels.containsKey(right.target())||barrelRights.values().stream().anyMatch(r->!r.actor().equals(right.actor())&&r.target().equals(right.target()))
                ||sites.values().stream().anyMatch(s->List.of(s.table(),s.tableFoot(),s.tile(),s.tile().up(),s.tileFoot()).contains(right.target()))
                ||Math.abs((long)right.target().getX()-site.table().getX())>24||Math.abs((long)right.target().getY()-site.table().getY())>24||Math.abs((long)right.target().getZ()-site.table().getZ())>24)
            throw invalid("barrel-right-conflict");
        barrelRights.put(right.actor(),right);markDirty();
    }
    public boolean revokeBarrelRight(UUID actor){if(!writable())throw invalid("state-locked");if(barrelRights.remove(actor)==null)return false;markDirty();return true;}
    void adoptForBarrel(UUID actor,UUID siteId,long version,long tick){
        var site=site(siteId);if(!writable()||site==null||!site.active()||!site.actor().equals(actor)||site.version()!=version||purposes.containsKey(actor))throw invalid("purpose-site-or-existing-plan");
        purposes.put(actor,new Purpose(actor,siteId,version,null,tick,Goal.PREPARE_FARM_BARREL));record(new Result(actor,siteId,tick,"PREPARE_FARM_BARREL","one-own-barrel-not-later-actions"));
    }
    void checkBarrelPlacement(BarrelRight right,long tick){
        var site=site(right.site());var purpose=purpose(right.actor());
        if(!writable()||tick<0||!right.equals(barrelRights.get(right.actor()))||site==null||!site.active()||site.version()!=right.siteVersion()
                ||purpose==null||purpose.goal()!=Goal.PREPARE_FARM_BARREL||!purpose.site().equals(right.site())||purpose.siteVersion()!=right.siteVersion()
                ||placedBarrels.containsKey(right.target())||placedBarrels.size()>=CityRegistryState.MAX_CITIES*CityRegistryState.MAX_RESIDENTS)
            throw invalid("barrel-placement-binding-or-capacity");
    }
    void barrelPlaced(BarrelRight right,long tick){
        // checkBarrelPlacement is called before native place; only finite same-thread metadata follows it.
        placedBarrels.put(right.target(),new PlacedBarrel(right,tick));barrelRights.remove(right.actor());purposes.remove(right.actor());markDirty();
    }
    public static boolean cropSupported(CityRegistryState.CropType crop){return crop==CityRegistryState.CropType.CARROT||crop==CityRegistryState.CropType.POTATO;}
    private boolean cropProtectedPosition(BlockPos p){if(rejected!=null){for(var e:rejected.getList("sites",10)){var n=(NbtCompound)e;if(n.contains("tile",4)&&n.contains("personalCropBasis")){var soil=BlockPos.fromLong(n.getLong("tile"));if(soil.equals(p)||soil.up().equals(p))return true;}}}
        return sites.values().stream().anyMatch(v->(v.personalCropBasis()!=null&&v.active()||plantings.containsKey(v.id()))&&(v.tile().equals(p)||v.tile().up().equals(p)));}
    public static boolean nativeCropProtected(ServerWorld w,BlockPos pos){if(pos==null||w!=w.getServer().getOverworld()||!w.getServer().isOnThread())return false;var s=lookup(w);return s!=null&&s.protectedPosition(pos);}
    public static void requireUnclaimed(ServerWorld w,BlockPos pos){var s=lookup(w);if(s!=null&&(!s.writable()||s.protectedPosition(pos)))throw invalid("personal-crop-conflict-or-unknown");}
    static void requireUnclaimed(CityRegistryState registry,BlockPos pos){for(var s:List.copyOf(LOADED))if(s.registry==registry&&(!s.writable()||s.protectedPosition(pos)))throw invalid("personal-crop-conflict-or-unknown");}
    public static boolean cropLandCurrent(ServerWorld w,CityRegistryState.City city,UseSite site){
        if(city==null||site==null||!site.active()||site.personalCropBasis()==null||!site.city().equals(city.id())||!Boolean.TRUE.equals(city.residents().get(site.actor())))return false;
        for(var p:List.of(site.tile(),site.tile().up(),site.tileFoot(),site.tileFoot().up(),site.tileFoot().down()))if(!WoodMaterialState.allowed(w,city,p)||dev.zyzy.jev.village.VillageFarmState.get(w).ownerOf(p)!=null)return false;
        var wood=WoodMaterialState.lookup(w);if(wood!=null&&(!wood.writable()||wood.forCity(city.id()).stream().anyMatch(r->r.plant().equals(site.tile().up())||r.plant().down().equals(site.tile())||r.logs().containsKey(site.tile())||r.logs().containsKey(site.tile().up()))))return false;
        return WoodMaterialWork.safeWork(w,city,site.tileFoot());
    }
    public static UseSite grantPersonalCrop(ServerWorld w,String cityName,UUID siteId,String basis,UUID declarer){
        var registry=CityRegistryState.lookup(w);var city=registry==null?null:registry.find(cityName);var state=lookup(w);var old=state==null?null:state.site(siteId);
        if(city==null||state==null||!state.writable()||old==null||!old.city().equals(city.id()))throw invalid("site-unavailable");
        var next=new UseSite(old.id(),old.city(),old.actor(),declarer,old.basis(),old.table(),old.tableFoot(),old.tile(),old.tileFoot(),Math.addExact(old.version(),1),true,old.tablePlacementBasis(),basis);
        var view=new LoadedBlockView(w);var soil=view.getBlockState(next.tile());var above=view.getBlockState(next.tile().up());
        if(basis==null||!cropLandCurrent(w,city,next)||!view.complete()||!(soil.isOf(Blocks.DIRT)||soil.isOf(Blocks.GRASS_BLOCK)||soil.isOf(Blocks.FARMLAND))||!above.isAir()&&(old.personalCropBasis()==null||state.planting(old.id())==null))throw invalid("empty-personal-crop-site-required");
        state.putSite(next);return next;
    }
    void planted(UseSite site,CityRegistryState.CropType crop,long tick){if(!writable()||site.personalCropBasis()==null)throw invalid("crop-rights");plantings.put(site.id(),new Planting(site.id(),site.actor(),crop,site.version(),tick,true));markDirty();}
    void cropLost(UUID site){var p=plantings.get(site);if(p!=null&&p.intact()){plantings.put(site,new Planting(p.site(),p.actor(),p.crop(),p.siteVersion(),p.tick(),false));markDirty();}}
    void harvested(UUID site){if(plantings.remove(site)!=null)markDirty();}
    void adoptProduction(UUID actor,UUID siteId,long version,CityRegistryState.CropType crop,long tick){var site=site(siteId);if(site==null||site.personalCropBasis()==null||!cropSupported(crop))throw invalid("crop-rights");if(!writable()||!site.active()||!site.actor().equals(actor)||site.version()!=version)throw invalid("purpose-site");purposes.put(actor,new Purpose(actor,siteId,version,crop,tick,Goal.PERSONAL_CROP_ONE));record(new Result(actor,siteId,tick,"PLAN_PERSONAL_CROP_ONE","resident-chose-production-not-later-actions"));}
    void putSite(UseSite next){
        if(!writable())throw invalid("state-locked");var old=forActor(next.actor());
        if(List.of(next.table(),next.tableFoot(),next.tile(),next.tile().up(),next.tileFoot()).stream().anyMatch(p->placedBarrels.containsKey(p)||barrelRights.values().stream().anyMatch(r->r.target().equals(p))))throw invalid("barrel-position-owned");
        if(old!=null&&plantings.containsKey(old.id())&&(!old.tile().equals(next.tile())||!old.actor().equals(next.actor())||!old.city().equals(next.city())||next.personalCropBasis()==null))throw invalid("standing-crop-owned");
        if(old!=null&&(!old.id().equals(next.id())||!old.city().equals(next.city())||next.version()<=old.version()))throw invalid("site-version");
        if(old==null&&(sites.containsKey(next.id())||sites.size()>=CityRegistryState.MAX_CITIES*CityRegistryState.MAX_RESIDENTS||sites.values().stream().filter(s->s.city().equals(next.city())).count()>=CityRegistryState.MAX_RESIDENTS))throw invalid("site-capacity");
        if(next.active()&&sites.values().stream().anyMatch(s->(s.active()||plantings.containsKey(s.id()))&&!s.actor().equals(next.actor())&&(s.tile().equals(next.tile())||s.tile().up().equals(next.table())||s.table().equals(next.tile().up()))))throw invalid("site-conflict");
        if(next.personalCropBasis()!=null&&sites.values().stream().anyMatch(v->!v.id().equals(next.id())&&(v.active()||plantings.containsKey(v.id()))&&(v.tile().equals(next.tile())||v.tile().up().equals(next.tile())||v.tile().equals(next.tile().up()))))throw invalid("personal-crop-cell-conflict");
        sites.put(next.id(),next);purposes.remove(next.actor());barrelRights.remove(next.actor());markDirty();
    }
    void adopt(UUID actor,UUID siteId,long version,CityRegistryState.CropType crop,long tick){
        var s=site(siteId);if(!writable()||s==null||!s.active()||!s.actor().equals(actor)||s.version()!=version)throw invalid("purpose-site");
        purposes.put(actor,new Purpose(actor,siteId,version,crop,tick));record(new Result(actor,siteId,tick,"PLAN_PREPARE_CROP_TILE","resident-chose-preparation-only"));
    }
    void adoptForSale(UUID actor,UUID siteId,long version,long tick){
        var site=site(siteId);if(!writable()||site==null||!site.active()||!site.actor().equals(actor)||site.version()!=version||purposes.containsKey(actor))throw invalid("purpose-site-or-existing-plan");
        purposes.put(actor,new Purpose(actor,siteId,version,null,tick,Goal.MAKE_FOR_SALE));record(new Result(actor,siteId,tick,"PLAN_MAKE_FOR_SALE","resident-chose-manufacture-not-later-actions"));
    }
    void drop(UUID actor,long tick){var p=purposes.remove(actor);if(p!=null)record(new Result(actor,p.site(),tick,"DROP_USE","resident-dropped-plan"));}
    void noteWait(UUID actor,UUID site,long tick){var s=site==null?null:site(site);if(site!=null&&(s==null||!s.actor().equals(actor)))throw invalid("result-binding");record(new Result(actor,site,tick,"WAIT","resident-wait"));}
    public void published(UUID actor,long tick){published(actor,tick,false);}
    public void published(UUID actor,long tick,boolean hoe){record(new Result(actor,null,tick,hoe?"PUBLISH_HOE":"PUBLISH_OAK","resident-published-optional-supply"));}
    public void marketResult(UUID actor,UUID site,long tick,String outcome,MarketRound market){record(new Result(actor,site,tick,"WOOD_MARKET",outcome,market));}
    void actionResult(UUID actor,UUID site,long tick,String action,String outcome){if(site(site)==null||!site(site).actor().equals(actor))throw invalid("result-binding");record(new Result(actor,site,tick,action,outcome));}
    void cropResult(UUID actor,UUID site,long tick,String action,Map<String,Integer> items){record(new Result(actor,site,tick,action,action.equals("PLANT_ONE")?"planted-one-private-item":"harvested-all-private:no-automatic-replant",null,items));}
    void prepared(UUID actor){var p=purposes.get(actor);if(p!=null&&p.goal()==Goal.PREPARE_ONLY){purposes.remove(actor);markDirty();}}
    private void record(Result r){if(!writable())throw invalid("state-locked");results.addLast(r);while(results.size()>64)results.removeFirst();markDirty();}
    /** An observed registry change cannot revive a prior preference by changing the charter back. */
    public static void knownCityChanged(CityRegistryState source,UUID city){for(var s:List.copyOf(LOADED))if(s.registry==source&&s.writable()&&s.purposes.entrySet().removeIf(e->{var site=s.site(e.getValue().site());return site!=null&&site.city().equals(city);}))s.markDirty();}
    /** Ordinary reload keeps plans; a change known before this state's first lookup does not. */
    void retainKnowledge(CityRegistryState source){if(registry==source)return;registry=source;LOADED.add(this);if(source!=null&&writable()&&purposes.entrySet().removeIf(e->{var site=site(e.getValue().site());return site!=null&&source.knowledgeEpoch(site.city())>0;}))markDirty();}
    public static WoodToolState lookup(ServerWorld w){
        if(w!=w.getServer().getOverworld()||!w.getServer().isOnThread())throw invalid("world");
        var manager=w.getPersistentStateManager();var s=manager.get(TYPE,ID);
        if(s==null&&!Files.notExists(w.getServer().getSavePath(WorldSavePath.ROOT).resolve("data/"+ID+".dat"))){s=new WoodToolState();s.rejected=new NbtCompound();manager.set(ID,s);}
        if(s!=null)s.retainKnowledge(CityRegistryState.lookup(w));return s;
    }
    public static WoodToolState get(ServerWorld w){var s=lookup(w);if(s==null){s=new WoodToolState();w.getPersistentStateManager().set(ID,s);s.retainKnowledge(CityRegistryState.lookup(w));}return s;}
    public static boolean current(ServerWorld w,CityRegistryState.City city,UseSite s){
        return landCurrent(w,city,s)&&tableCurrent(w,city,s);
    }
    public static boolean landCurrent(ServerWorld w,CityRegistryState.City city,UseSite s){
        if(city==null||s==null||!s.active()||!s.city().equals(city.id())||!Boolean.TRUE.equals(city.residents().get(s.actor())))return false;
        for(var p:List.of(s.tile(),s.tile().up(),s.tileFoot(),s.tileFoot().up(),s.tileFoot().down()))if(!WoodMaterialState.allowed(w,city,p))return false;
        var view=new LoadedBlockView(w);var soil=view.getBlockState(s.tile());
        return (soil.isOf(Blocks.GRASS_BLOCK)||soil.isOf(Blocks.DIRT))&&view.getBlockState(s.tile().up()).isAir()&&view.complete()&&WoodMaterialWork.safeWork(w,city,s.tileFoot());
    }
    private static boolean tableScope(ServerWorld w,CityRegistryState.City city,UseSite s){if(city==null||s==null||!s.active()||!s.city().equals(city.id())||!Boolean.TRUE.equals(city.residents().get(s.actor())))return false;for(var p:List.of(s.table(),s.table().down(),s.tableFoot(),s.tableFoot().up(),s.tableFoot().down()))if(!WoodMaterialState.allowed(w,city,p))return false;return WoodMaterialWork.safeWork(w,city,s.tableFoot());}
    public static boolean tableCurrent(ServerWorld w,CityRegistryState.City city,UseSite s){if(!tableScope(w,city,s))return false;var view=new LoadedBlockView(w);return view.getBlockState(s.table()).isOf(Blocks.CRAFTING_TABLE)&&view.complete();}
    public static boolean placementCurrent(ServerWorld w,CityRegistryState.City city,UseSite s){
        if(s==null||s.tablePlacementBasis()==null||!tableScope(w,city,s)||s.tableFoot().equals(s.table())||s.tableFoot().up().equals(s.table()))return false;
        var view=new LoadedBlockView(w);var air=view.getBlockState(s.table());var support=view.getBlockState(s.table().down());return air.isAir()&&air.getFluidState().isEmpty()&&support.getFluidState().isEmpty()&&support.isSideSolidFullSquare(view,s.table().down(),net.minecraft.util.math.Direction.UP)&&view.complete();
    }
    public static boolean barrelPlacementCurrent(ServerWorld w,CityRegistryState.City city,BarrelRight r){
        var s=lookup(w);var site=s==null||r==null?null:s.site(r.site());
        if(s==null||!s.writable()||r==null||!r.equals(s.barrelRight(r.actor()))||site==null||!site.active()||site.version()!=r.siteVersion()
                ||city==null||!city.id().equals(r.city())||!Boolean.TRUE.equals(city.residents().get(r.actor())))return false;
        return emptyBarrelSite(w,city,r);
    }
    private static boolean emptyBarrelSite(ServerWorld w,CityRegistryState.City city,BarrelRight r){
        var tools=lookup(w);if(tools==null||!tools.writable())return false;
        var stores=dev.zyzy.jev.village.VillageStoreState.economicLookup(w);if(!stores.known())return false;
        var accounts=dev.zyzy.jev.city.economy.EmeraldAccountRegistryState.lookup(w);if(accounts!=null&&!accounts.writable())return false;
        var wood=WoodMaterialState.lookup(w);if(wood!=null&&!wood.writable())return false;
        for(var p:List.of(r.target(),r.target().down(),r.foot(),r.foot().up(),r.foot().down())){
            if(tools.cropProtectedPosition(p)||tools.placedBarrels.containsKey(p)
                    ||tools.barrelRights.values().stream().anyMatch(other->!other.actor().equals(r.actor())&&other.target().equals(p))
                    ||tools.sites.values().stream().anyMatch(site->!site.actor().equals(r.actor())&&List.of(site.table(),site.tableFoot(),site.tile(),site.tile().up(),site.tileFoot()).contains(p)))return false;
            if(!WoodMaterialState.allowed(w,city,p)||stores.state()!=null&&stores.state().ownerOf(p)!=null
                    ||dev.zyzy.jev.village.VillageFarmState.get(w).ownerOf(p)!=null)return false;
            if(accounts!=null&&accounts.atCustody(new dev.zyzy.jev.city.economy.EmeraldAccountRegistryState.CustodyKey(dev.zyzy.jev.city.economy.EmeraldAccountRegistryState.Kind.TREASURY,"minecraft:overworld",null,p))!=null)return false;
            if(wood!=null&&wood.forCity(city.id()).stream().anyMatch(resource->resource.logs().containsKey(p)||resource.plant().equals(p)))return false;
        }
        var view=new LoadedBlockView(w);var support=view.getBlockState(r.target().down());
        return view.getBlockState(r.target()).isAir()&&view.getBlockState(r.target()).getFluidState().isEmpty()&&support.getFluidState().isEmpty()
                &&support.isSideSolidFullSquare(view,r.target().down(),net.minecraft.util.math.Direction.UP)&&view.complete()&&WoodMaterialWork.safeWork(w,city,r.foot());
    }
    public static BarrelRight declareBarrel(ServerWorld w,String name,UUID actor,UUID declarer,String basis,BlockPos target,BlockPos foot){
        var registry=CityRegistryState.lookup(w);var city=registry==null?null:registry.find(name);var s=lookup(w);var site=s==null?null:s.forActor(actor);
        if(city==null||site==null||!tableCurrent(w,city,site))throw invalid("barrel-original-table-required");
        var old=s.barrelRight(actor);var right=new BarrelRight(UUID.randomUUID(),city.id(),actor,site.id(),site.version(),declarer,basis,target,foot,old==null?1:Math.addExact(old.version(),1));
        if(!emptyBarrelSite(w,city,right))throw invalid("barrel-empty-legal-site-required");s.putBarrelRight(right);WoodToolWork.barrelRightsChanged(w,actor);return right;
    }
    public static boolean revokeBarrel(ServerWorld w,UUID actor){var s=lookup(w);if(s==null)return false;boolean removed=s.revokeBarrelRight(actor);if(removed)WoodToolWork.barrelRightsChanged(w,actor);return removed;}
    public static UseSite declare(ServerWorld w,String cityName,UUID actor,UUID declarer,String basis,BlockPos table,BlockPos tableFoot,BlockPos tile,BlockPos tileFoot){
        return declare(w,cityName,actor,declarer,basis,table,tableFoot,tile,tileFoot,null);
    }
    public static UseSite declarePlacement(ServerWorld w,String cityName,UUID actor,UUID declarer,String basis,BlockPos table,BlockPos tableFoot,BlockPos tile,BlockPos tileFoot,String placementBasis){if(placementBasis==null)throw invalid("placement-basis");return declare(w,cityName,actor,declarer,basis,table,tableFoot,tile,tileFoot,placementBasis);}
    private static UseSite declare(ServerWorld w,String cityName,UUID actor,UUID declarer,String basis,BlockPos table,BlockPos tableFoot,BlockPos tile,BlockPos tileFoot,String placementBasis){
        var registry=CityRegistryState.lookup(w);var city=registry==null?null:registry.find(cityName);if(city==null)throw invalid("city");var s=lookup(w);var old=s==null?null:s.forActor(actor);
        var next=new UseSite(old==null?UUID.randomUUID():old.id(),city.id(),actor,declarer,basis,table,tableFoot,tile,tileFoot,old==null?1:Math.addExact(old.version(),1),true,placementBasis);
        if(!landCurrent(w,city,next)||(placementBasis==null?!tableCurrent(w,city,next):!placementCurrent(w,city,next)))throw invalid("actual-site-unavailable");get(w).putSite(next);return next;
    }
    public static UseSite revoke(ServerWorld w,String cityName,UUID id){
        var registry=CityRegistryState.lookup(w);var city=registry==null?null:registry.find(cityName);var s=lookup(w);var old=s==null?null:s.site(id);
        if(city==null||old==null||!old.city().equals(city.id())||!s.writable())throw invalid("site-unavailable");if(!old.active())return old;
        var next=new UseSite(old.id(),old.city(),old.actor(),old.declarer(),old.basis(),old.table(),old.tableFoot(),old.tile(),old.tileFoot(),Math.addExact(old.version(),1),false,old.tablePlacementBasis(),old.personalCropBasis());s.putSite(next);return next;
    }
    public Map<String,Object> inspect(UUID city){
        if(!writable())throw invalid("state-locked");var rows=sites.values().stream().filter(s->s.city().equals(city)).toList();var ids=rows.stream().map(UseSite::id).toList();
        return Map.of("sites",rows.stream().map(s->{var f=new LinkedHashMap<>(s.facts());f.put("actor",s.actor().toString());f.put("declarer",s.declarer().toString());return f;}).toList(),"plantings",plantings.values().stream().filter(p->ids.contains(p.site())).map(Planting::facts).toList(),"purposes",purposes.values().stream().filter(p->ids.contains(p.site())).map(Purpose::facts).toList(),"results",results.stream().filter(r->r.site()!=null&&ids.contains(r.site())).map(Result::facts).toList(),"meaning","Read-only administration. Rights are not resident consent; a preference is not an executable B2/B3 action.");
    }
    public static List<Integer> xyz(BlockPos p){return List.of(p.getX(),p.getY(),p.getZ());}
    @Override public NbtCompound writeNbt(NbtCompound n,RegistryWrapper.WrapperLookup lookup){
        if(rejected!=null)return rejected.copy();n.putInt("schema",!barrelRights.isEmpty()||!placedBarrels.isEmpty()||purposes.values().stream().anyMatch(v->v.goal()==Goal.MAKE_FOR_SALE||v.goal()==Goal.PREPARE_FARM_BARREL)||results.stream().anyMatch(v->v.market()!=null&&v.market().hoeDamage()!=null)?3:sites.values().stream().anyMatch(v->v.personalCropBasis()!=null)||!plantings.isEmpty()||purposes.values().stream().anyMatch(v->v.goal()==Goal.PERSONAL_CROP_ONE)||results.stream().anyMatch(v->!v.cropItems().isEmpty())?2:1);var ss=new NbtList();
        for(var s:sites.values()){var r=new NbtCompound();r.putUuid("id",s.id());r.putUuid("city",s.city());r.putUuid("actor",s.actor());r.putUuid("declarer",s.declarer());r.putString("basis",s.basis());r.putLong("table",s.table().asLong());r.putLong("tableFoot",s.tableFoot().asLong());r.putLong("tile",s.tile().asLong());r.putLong("tileFoot",s.tileFoot().asLong());r.putLong("version",s.version());r.putBoolean("active",s.active());if(s.tablePlacementBasis()!=null)r.putString("tablePlacementBasis",s.tablePlacementBasis());if(s.personalCropBasis()!=null)r.putString("personalCropBasis",s.personalCropBasis());ss.add(r);}n.put("sites",ss);
        var pp=new NbtList();for(var p:purposes.values()){var r=new NbtCompound();r.putUuid("actor",p.actor());r.putUuid("site",p.site());r.putLong("siteVersion",p.siteVersion());if(p.crop()!=null)r.putString("crop",p.crop().id());r.putLong("tick",p.tick());if(p.goal()!=Goal.PREPARE_ONLY)r.putString("goal",p.goal().name());pp.add(r);}n.put("purposes",pp);
        var rr=new NbtList();for(var r:results){var row=new NbtCompound();row.putUuid("actor",r.actor());if(r.site()!=null)row.putUuid("site",r.site());row.putLong("tick",r.tick());row.putString("action",r.action());row.putString("outcome",r.outcome());if(r.market()!=null)row.put("market",writeMarket(r.market()));if(!r.cropItems().isEmpty()){var counts=new NbtCompound();r.cropItems().forEach(counts::putInt);row.put("cropItems",counts);}rr.add(row);}n.put("results",rr);if(n.getInt("schema")>=2){var plants=new NbtList();for(var p:plantings.values()){var r=new NbtCompound();r.putUuid("site",p.site());r.putUuid("actor",p.actor());r.putString("crop",p.crop().id());r.putLong("siteVersion",p.siteVersion());r.putLong("tick",p.tick());r.putBoolean("intact",p.intact());plants.add(r);}n.put("plantings",plants);}writeBarrelFields(n);return n;
    }
    static WoodToolState read(NbtCompound n,RegistryWrapper.WrapperLookup lookup){
        var s=new WoodToolState();try{
            int schema=n.getInt("schema");var keys=new HashSet<>(schema==1?Set.of("schema","sites","purposes","results"):Set.of("schema","sites","purposes","results","plantings"));for(var key:List.of("barrelRights","placedBarrels"))if(n.contains(key)){if(schema!=3)throw invalid("barrel-schema");keys.add(key);}if(!n.contains("schema",3)||(schema!=1&&schema!=2&&schema!=3)||!n.getKeys().equals(keys))throw invalid("schema");
            for(var v:rows(n,"sites",CityRegistryState.MAX_CITIES*CityRegistryState.MAX_RESIDENTS)){var r=(NbtCompound)v;for(var key:List.of("table","tableFoot","tile","tileFoot","version"))if(!r.contains(key,4))throw invalid("site-type");if(!r.contains("basis",8)||!r.contains("active",1)||r.getByte("active")<0||r.getByte("active")>1)throw invalid("site-type");
                if(r.contains("personalCropBasis")&&(schema<2||!r.contains("personalCropBasis",8)))throw invalid("crop-basis-type");if(r.contains("tablePlacementBasis")&&!r.contains("tablePlacementBasis",8))throw invalid("placement-basis-type");if(s.sites.containsKey(r.getUuid("id"))||s.forActor(r.getUuid("actor"))!=null)throw invalid("duplicate-site");s.putSite(new UseSite(r.getUuid("id"),r.getUuid("city"),r.getUuid("actor"),r.getUuid("declarer"),r.getString("basis"),BlockPos.fromLong(r.getLong("table")),BlockPos.fromLong(r.getLong("tableFoot")),BlockPos.fromLong(r.getLong("tile")),BlockPos.fromLong(r.getLong("tileFoot")),r.getLong("version"),r.getBoolean("active"),r.contains("tablePlacementBasis")?r.getString("tablePlacementBasis"):null,r.contains("personalCropBasis")?r.getString("personalCropBasis"):null));}
            for(var v:rows(n,"purposes",CityRegistryState.MAX_CITIES*CityRegistryState.MAX_RESIDENTS)){var r=(NbtCompound)v;if(!r.contains("siteVersion",4)||!r.contains("tick",4)||r.contains("crop")&&!r.contains("crop",8))throw invalid("purpose-type");var p=new Purpose(r.getUuid("actor"),r.getUuid("site"),r.getLong("siteVersion"),r.contains("crop",8)?CityRegistryState.CropType.parse(r.getString("crop")):null,r.getLong("tick"),r.contains("goal",8)?Goal.valueOf(r.getString("goal")):Goal.PREPARE_ONLY);var site=s.site(p.site());if(r.contains("goal")&&!r.contains("goal",8)||(p.goal()==Goal.MAKE_FOR_SALE||p.goal()==Goal.PREPARE_FARM_BARREL)&&schema!=3||p.goal()==Goal.PERSONAL_CROP_ONE&&(schema<2||site==null||site.personalCropBasis()==null||!cropSupported(p.crop()))||site==null||!site.active()||!site.actor().equals(p.actor())||site.version()!=p.siteVersion()||s.purposes.put(p.actor(),p)!=null)throw invalid("purpose-binding");}
            if(schema>=2)for(var v:rows(n,"plantings",CityRegistryState.MAX_CITIES*CityRegistryState.MAX_RESIDENTS)){var r=(NbtCompound)v;if(!r.getKeys().equals(Set.of("site","actor","crop","siteVersion","tick","intact")))throw invalid("planting-fields");if(!r.contains("siteVersion",4)||!r.contains("tick",4)||!r.contains("crop",8)||!r.contains("intact",1)||r.getByte("intact")<0||r.getByte("intact")>1)throw invalid("planting-type");var p=new Planting(r.getUuid("site"),r.getUuid("actor"),CityRegistryState.CropType.parse(r.getString("crop")),r.getLong("siteVersion"),r.getLong("tick"),r.getBoolean("intact"));var site=s.site(p.site());if(site==null||site.personalCropBasis()==null||!site.actor().equals(p.actor())||p.siteVersion()>site.version()||s.plantings.put(p.site(),p)!=null)throw invalid("planting-binding");}
            for(var v:rows(n,"results",64)){var r=(NbtCompound)v;if(!r.contains("tick",4)||!r.contains("action",8)||!r.contains("outcome",8)||r.contains("market")&&(!r.contains("market",10)||schema<3&&r.getCompound("market").contains("hoeDamage")))throw invalid("result-type");var result=new Result(r.getUuid("actor"),r.contains("site")?r.getUuid("site"):null,r.getLong("tick"),r.getString("action"),r.getString("outcome"),r.contains("market")?readMarket(r.getCompound("market")):null,readCropItems(r));if(result.site()!=null&&(s.site(result.site())==null||!s.site(result.site()).actor().equals(result.actor())))throw invalid("result-binding");s.results.add(result);}s.readBarrelFields(n);s.setDirty(false);return s;
        }catch(RuntimeException bad){s.sites.clear();s.purposes.clear();s.plantings.clear();s.results.clear();s.barrelRights.clear();s.placedBarrels.clear();s.rejected=n.copy();s.setDirty(false);return s;}
    }
    private static Map<String,Integer> readCropItems(NbtCompound r){if(!r.contains("cropItems"))return Map.of();if(!r.contains("cropItems",10))throw invalid("crop-items");var n=r.getCompound("cropItems");var out=new LinkedHashMap<String,Integer>();for(var key:n.getKeys()){if(!n.contains(key,3))throw invalid("crop-items");out.put(key,n.getInt(key));}return out;}
    private static NbtCompound writeMarket(MarketRound m){var n=new NbtCompound();if(m.hoeDamage()!=null){n.putInt("hoeDamage",m.hoeDamage());if(m.movedWoodenHoes()!=null)n.putInt("movedWoodenHoes",m.movedWoodenHoes());}n.putUuid("id",m.id());n.putUuid("counterparty",m.counterparty());n.putString("side",m.side());n.putInt("requested",m.requested());if(m.quantity()!=null)n.putInt("quantity",m.quantity());if(m.price()!=null)n.putInt("price",m.price());if(m.movedOakPlanks()!=null){n.putInt("movedOakPlanks",m.movedOakPlanks());n.putInt("movedEmeralds",m.movedEmeralds());}var list=new NbtList();for(var step:m.steps()){var r=new NbtCompound();r.putLong("tick",step.tick());r.putString("stage",step.stage());r.putString("choice",step.choice());r.putUuid("request",step.request());list.add(r);}n.put("steps",list);return n;}
    private static MarketRound readMarket(NbtCompound n){if(!n.contains("side",8)||!n.contains("requested",3))throw invalid("market-type");var steps=new ArrayList<MarketStep>();for(var e:rows(n,"steps",8)){var r=(NbtCompound)e;if(!r.contains("tick",4)||!r.contains("stage",8)||!r.contains("choice",8))throw invalid("market-step-type");steps.add(new MarketStep(r.getLong("tick"),r.getString("stage"),r.getString("choice"),r.getUuid("request")));}return new MarketRound(n.getUuid("id"),n.getUuid("counterparty"),n.getString("side"),n.getInt("requested"),optionalInt(n,"quantity"),optionalInt(n,"price"),steps,optionalInt(n,"movedOakPlanks"),optionalInt(n,"movedEmeralds"),optionalInt(n,"hoeDamage"),optionalInt(n,"movedWoodenHoes"));}
    private static Integer optionalInt(NbtCompound n,String key){if(!n.contains(key))return null;if(!n.contains(key,3))throw invalid("market-number-type");return n.getInt(key);}
    private static NbtCompound writeBarrelRight(BarrelRight r){
        var n=new NbtCompound();n.putUuid("id",r.id());n.putUuid("city",r.city());n.putUuid("actor",r.actor());n.putUuid("site",r.site());n.putUuid("declarer",r.declarer());
        n.putLong("siteVersion",r.siteVersion());n.putLong("version",r.version());n.putLong("target",r.target().asLong());n.putLong("foot",r.foot().asLong());n.putString("basis",r.basis());return n;
    }
    private static BarrelRight readBarrelRight(NbtCompound n){
        if(!n.getKeys().equals(Set.of("id","city","actor","site","declarer","siteVersion","version","target","foot","basis")))throw invalid("barrel-fields");
        for(var key:List.of("id","city","actor","site","declarer"))if(!n.containsUuid(key))throw invalid("barrel-uuid");
        for(var key:List.of("siteVersion","version","target","foot"))if(!n.contains(key,4))throw invalid("barrel-type");if(!n.contains("basis",8))throw invalid("barrel-basis");
        return new BarrelRight(n.getUuid("id"),n.getUuid("city"),n.getUuid("actor"),n.getUuid("site"),n.getLong("siteVersion"),n.getUuid("declarer"),n.getString("basis"),BlockPos.fromLong(n.getLong("target")),BlockPos.fromLong(n.getLong("foot")),n.getLong("version"));
    }
    private void writeBarrelFields(NbtCompound n){
        if(barrelRights.isEmpty())n.remove("barrelRights");else{var list=new NbtList();barrelRights.values().forEach(r->list.add(writeBarrelRight(r)));n.put("barrelRights",list);}
        if(placedBarrels.isEmpty())n.remove("placedBarrels");else{var list=new NbtList();placedBarrels.values().forEach(b->{var row=new NbtCompound();row.put("right",writeBarrelRight(b.right()));row.putLong("tick",b.tick());list.add(row);});n.put("placedBarrels",list);}
    }
    private void readBarrelFields(NbtCompound n){
        int cap=CityRegistryState.MAX_CITIES*CityRegistryState.MAX_RESIDENTS;
        if(n.contains("barrelRights"))for(var value:rows(n,"barrelRights",cap)){
            var right=readBarrelRight((NbtCompound)value);if(barrelRights.containsKey(right.actor()))throw invalid("duplicate-barrel-right");putBarrelRight(right);
        }
        if(n.contains("placedBarrels"))for(var value:rows(n,"placedBarrels",cap)){
            var row=(NbtCompound)value;if(!row.getKeys().equals(Set.of("right","tick"))||!row.contains("right",10)||!row.contains("tick",4))throw invalid("placed-barrel-fields");
            var right=readBarrelRight(row.getCompound("right"));var site=site(right.site());
            if(site==null||!site.actor().equals(right.actor())||!site.city().equals(right.city())||barrelRights.values().stream().anyMatch(r->r.target().equals(right.target()))
                    ||sites.values().stream().anyMatch(s->List.of(s.table(),s.tableFoot(),s.tile(),s.tile().up(),s.tileFoot()).contains(right.target()))
                    ||placedBarrels.values().stream().anyMatch(b->b.right().id().equals(right.id()))
                    ||placedBarrels.putIfAbsent(right.target(),new PlacedBarrel(right,row.getLong("tick")))!=null)throw invalid("placed-barrel-binding");
        }
    }
    private static NbtList rows(NbtCompound n,String key,int cap){if(!(n.get(key) instanceof NbtList rows)||rows.size()>cap||!rows.isEmpty()&&rows.getHeldType()!=10)throw invalid("rows");return rows;}
    private static IllegalArgumentException invalid(String reason){return new IllegalArgumentException("wood-tool-"+reason);}
}
