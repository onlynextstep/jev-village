package dev.zyzy.jev.city;

import java.util.*;
import java.util.function.*;
import net.minecraft.block.*;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.ai.brain.MemoryModuleType;
import net.minecraft.entity.ai.brain.WalkTarget;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.*;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.world.*;
import dev.zyzy.jev.city.economy.*;
import dev.zyzy.jev.debug.NavigationPreviewAccess;
import dev.zyzy.jev.network.*;

/** One resident's optional material decision and at most one live native action. No other actor is reserved. */
public final class WoodMaterialWork {
    public enum Kind { HARVEST,PICKUP,PLANT,PLANKS }
    private record Candidate(WoodMaterialState.Resource resource,Kind kind,BlockPos target,UUID item,BlockState state,int maximum,BlockPos workFoot,Vec3d aimPoint,WoodMaterialItems.PortablePlan portablePlan){
        Candidate {target=target.toImmutable();workFoot=workFoot.toImmutable();if(portablePlan!=null&&(resource!=null||kind!=Kind.PLANKS||maximum!=1))throw new IllegalArgumentException("portable-candidate");}
        Candidate(WoodMaterialState.Resource resource,Kind kind,BlockPos target,UUID item,BlockState state,int maximum,BlockPos workFoot,Vec3d aimPoint){this(resource,kind,target,item,state,maximum,workFoot,aimPoint,null);}
        boolean portable(){return portablePlan!=null;}
        Candidate(WoodMaterialState.Resource resource,Kind kind,BlockPos target,UUID item,BlockState state,int maximum){this(resource,kind,target,item,state,maximum,resource.work(),Vec3d.ofCenter(target));}
    }
    private record Harvest(ServerWorld world,BlockPos pos,UUID actor){}
    private static final ThreadLocal<Harvest> HARVEST=new ThreadLocal<>();
    public static UUID currentHarvester(ServerWorld w,BlockPos p){var h=HARVEST.get();return h!=null&&h.world()==w&&h.pos().equals(p)?h.actor():null;}
    private static final Set<WoodMaterialWork> ACTIVE=Collections.newSetFromMap(new IdentityHashMap<>());
    public static void stopping(net.minecraft.server.MinecraftServer server){for(var task:List.copyOf(ACTIVE))if(task.world!=null&&task.world.getServer()==server)task.cancel("server-stopping");}
    public static boolean busy(ServerWorld w,UUID id){return ACTIVE.stream().anyMatch(a->a.world==w&&a.actor.getUuid().equals(id));}
    private final VillagerEntity actor;
    private final OwnedRouteDoors doors=new OwnedRouteDoors();
    private final OwnedRouteRecalculation.Diagnostic recalculation=new OwnedRouteRecalculation.Diagnostic();
    private final BooleanSupplier ready;
    private final BiFunction<BlockPos,Predicate<Path>,PublicLaborRoutineHandoff.Installed> install;
    private EmeraldDecisionService.MaterialRequest pending;
    private EmeraldDecisionService.Request observePending;
    private List<WoodMaterialState.Resource> addresses=List.of();
    private List<WoodMaterialState.AddressReview> addressImages=List.of();
    private record Visit(WoodMaterialState.Resource resource,UUID token){}
    private Visit visit;
    private List<Candidate> offered=List.of();
    private Map<String,String> choices=Map.of();
    private Map<String,Map<String,String>> amounts=Map.of();
    private SimpleInventory image;
    private ServerWorld world;
    private UUID cityId;
    private long epoch,tick,nextReview,cursor,renewalCursor,addressCursor,until,workTick=-1;
    private Candidate selected;
    private int quantity,progress,required;
    private Path path;private WalkTarget walk;
    private String outcome="none";
    private boolean recorded;
    private final PortableReview portableReview=new PortableReview();
    /** A boot-local resident comparison only; no material reservation or persisted intent. */
    static final class PortableReview {
        private UUID city;private long epoch;private WoodMaterialItems.PortablePlan plan;private Map<String,Object> needs;private boolean wasUnavailable;
        boolean needsReview(UUID city,long epoch,WoodMaterialItems.PortablePlan plan,Map<String,Object> needs){return plan!=null&&(wasUnavailable||!city.equals(this.city)||epoch!=this.epoch||this.plan==null||!this.plan.sameOffer(plan)||!Objects.equals(this.needs,needs(needs)));}
        void offered(UUID city,long epoch,WoodMaterialItems.PortablePlan plan,Map<String,Object> needs){this.city=city;this.epoch=epoch;this.plan=plan;this.needs=needs(needs);wasUnavailable=false;}
        void unavailable(){wasUnavailable=true;}
        private static Map<String,Object> needs(Map<String,Object> actual){var out=new LinkedHashMap<String,Object>();for(var key:List.of("healthHp","maxHealthHp","pendingMeal","ownFoodPlan"))out.put(key,actual.get(key));var hunger=actual.get("ownHunger");out.put("difficulty",hunger instanceof Map<?,?> m?m.get("difficulty"):null);return Collections.unmodifiableMap(out);}
    }
    public WoodMaterialWork(VillagerEntity actor,BooleanSupplier ready,BiFunction<BlockPos,Predicate<Path>,PublicLaborRoutineHandoff.Installed> install){this.actor=actor;this.ready=ready;this.install=install;}
    public boolean active(){return selected!=null||visit!=null;}
    public boolean pending(){return pending!=null||observePending!=null;}
    public void validate(){if((active()||pending())&&!context())cancel("higher-priority-or-unavailable");}
    private boolean context(){
        if(!(actor.getWorld() instanceof ServerWorld w)||w!=w.getServer().getOverworld()||!w.getServer().isOnThread()||!w.getServer().getTickManager().shouldTick()
                ||!ready.getAsBoolean()||w.getEntity(actor.getUuid())!=actor||!actor.isAlive()||actor.isRemoved()||actor.isBaby()||actor.isAiDisabled()
                ||actor.isSleeping()||actor.hasCustomer()||!actor.getMainHandStack().isEmpty()||!actor.getOffHandStack().isEmpty())return false;
        var registry=CityRegistryState.lookup(w);var city=registry==null?null:registry.residentOwner(actor.getUuid());
        return registry!=null&&registry.writable()&&city!=null&&city.foodEnabled()&&Boolean.TRUE.equals(city.residents().get(actor.getUuid()))&&city.allowsEdit(actor.getBlockPos())
                &&(!active()&&!pending()||world==w&&city.id().equals(cityId)&&registry.knowledgeEpoch(city.id())==epoch)
                &&dev.zyzy.jev.city.durability.FoodInventoryGuard.operationAllowed(actor.getInventory())
                &&EmeraldLaborService.personalChoiceAvailable(w,actor.getUuid());
    }
    /** Called after existing food/danger/public choices, before starting another ordinary routine. */
    public boolean tick(Map<String,Object> personalFacts){
        if(!context()){portableReview.unavailable();cancel("higher-priority-or-unavailable");return false;}
        var w=(ServerWorld)actor.getWorld();
        if(visit!=null){visit(w);return true;}
        if(active()){work(w);return active();}
        if(observePending!=null){pollAddress(w,personalFacts);return true;}
        if(pending!=null){poll(w);return active();}
        if(w.getTime()<nextReview||actor.age%20!=0||!EmeraldDecisionService.available(w))return false;
        var registry=CityRegistryState.lookup(w);var city=registry.residentOwner(actor.getUuid());var saved=WoodMaterialState.lookup(w);
        if(saved!=null&&!saved.writable())return false;
        var renewing=(saved==null?List.<WoodMaterialState.Resource>of():saved.forCity(city.id())).stream().filter(r->r.renewal()!=null).toList();
        if(!renewing.isEmpty())WoodMaterialState.observeRenewal(w,city,actor,renewing.get((int)Math.floorMod(renewalCursor++,renewing.size())));
        var all=candidates(w,city,saved,personalFacts);if(all.isEmpty()){nextReview=w.getTime()+200;return saved!=null&&askAddress(w,city,saved,personalFacts);}
        int start=(int)Math.floorMod(cursor,all.size());var window=new ArrayList<Candidate>();for(int i=0;i<Math.min(4,all.size());i++)window.add(all.get((start+i)%all.size()));
        var options=new LinkedHashMap<String,String>();var quantities=new LinkedHashMap<String,Map<String,String>>();options.put("WAIT","Keep food/survival and ordinary choices available; no material action.");
        var visible=new ArrayList<Map<String,Object>>();
        for(int i=0;i<window.size();i++){var c=window.get(i);String key="M"+i;options.put(key,c.kind()+" one explicitly authorized material action, not an order to repeat.");var count=new LinkedHashMap<String,String>();for(int n=1;n<=c.maximum();n++)if(c.kind()!=Kind.PLANKS||WoodMaterialItems.planks(w,actor.getInventory(),n)!=null)count.put(Integer.toString(n),Integer.toString(n));quantities.put(key,Map.copyOf(count));
            String item=c.kind()==Kind.PICKUP&&w.getEntity(c.item()) instanceof ItemEntity ground?net.minecraft.registry.Registries.ITEM.getId(ground.getStack().getItem()).toString():c.kind()==Kind.HARVEST?"minecraft:oak_log":c.kind()==Kind.PLANT?"minecraft:oak_sapling":"minecraft:oak_planks";
            var facts=new LinkedHashMap<String,Object>();facts.put("candidate",key);facts.put("action",c.kind().name());facts.put("item",item);facts.put("source",c.portable()?"own-inventory":"current-authorized-resource-and-nearby-world-read");if(c.portable()){facts.putAll(c.portablePlan().facts());facts.put("workFoot",WoodToolState.xyz(c.workFoot()));}
            facts.put("distance",(int)Math.sqrt(actor.getPos().squaredDistanceTo(Vec3d.ofBottomCenter(c.workFoot()))));facts.put("maximum",c.maximum());facts.put("handWorkTicks",c.kind()==Kind.HARVEST?handTicks(w,c.target(),c.state()):0);
            if(c.kind()==Kind.HARVEST)facts.put("access",harvestAccessFacts(c.target(),c.workFoot(),c.aimPoint()));visible.add(Collections.unmodifiableMap(facts));}
        var observation=new LinkedHashMap<String,Object>(personalFacts);observation.put("role","personal-wood-materials");observation.put("captureTick",w.getTime());var materials=new LinkedHashMap<String,Object>();
        for(var item:List.of(Items.OAK_LOG,Items.OAK_SAPLING,Items.OAK_PLANKS)){int n=WoodMaterialItems.count(actor.getInventory(),item);materials.put(net.minecraft.registry.Registries.ITEM.getId(item).getPath(),n<0?null:n);}observation.put("ownMaterials",materials);
        var byAlias=new LinkedHashMap<String,Object>();for(var row:visible)byAlias.put((String)row.get("candidate"),row);observation.put("materialCandidates",byAlias);
        observation.put("outsideWindow",all.size()-window.size());observation.put("recentResults",(saved==null?List.<WoodMaterialState.Result>of():saved.recent(actor.getUuid())).stream().map(WoodMaterialState.Result::ownFacts).toList());
        var request=EmeraldDecisionService.requestMaterials(w,observation,options,quantities,INSTRUCTIONS);if(request==null)return false;
        world=w;cityId=city.id();epoch=registry.knowledgeEpoch(cityId);tick=w.getTime();image=WoodMaterialItems.copy(actor.getInventory());pending=request;for(var c:window)if(c.portable())portableReview.offered(cityId,epoch,c.portablePlan(),personalFacts);
        offered=List.copyOf(window);choices=Map.copyOf(options);amounts=Map.copyOf(quantities);cursor+=window.size();nextReview=tick+200;outcome="awaiting-real-jev";return false;
    }
    public static final String INSTRUCTIONS="Choose your own single wood action or WAIT. This is not employment, a guaranteed income, food, an obligation to supply a house, or permission for a later action. Existing food, danger, ordinary work and refusal remain available. HARVEST is one actually declared oak log, empty-hand normal Tick labor with native drops left on the ground, not automatic pickup. Its workFoot and target aim bind only that log; current path and the original three-block native hit are rechecked on arrival. PICKUP takes only the selected real proven-origin log/sapling entity respecting owner/delay/capacity. PLANT separately spends exactly one actual sapling at the declared legal position; it does not grow a tree or promise regeneration. PLANKS is one portable own-inventory action: independently consume exactly one actual private default oak log to craft four actual default oak planks with the current shapeless recipe and full bag capacity. It needs no forest, old work point, table, crop plan or money, creates no public delivery or income, and never approves another batch. Public/company goods and unknown ownership are not private input. Choose an independent exact quantity for each conditional action; quantities confer no permission unless that action itself is selected. Unknown future need, yield, sapling availability and future market income remain unknown; never assume wages or sales. History items record actual broken-log drops, picked units, planted sapling cost or recipe input/output according to action; groundRemaining is separately observed remaining count only for this harvest new drops or this pickup exact item entity, never all ground stock. Missing counters are unknown/not observed, never zero. No automatic chained actions.";
    public static final String ADDRESS_INSTRUCTIONS="Choose GO_OBSERVE_Wi or WAIT independently. Each address is explicitly published by the initial charter to current explicit city members; use rights are checked separately. It is an old work address, not knowledge that wood, saplings, drops, a table or a path will still be there. Going spends only this one finite visit permission, never harvest, pickup, crafting or planting permission. Arrival records actual presence only, without scanning a tree or promising observation. A later ordinary current perception and another independent decision are required for any material action. Your own saved preparation purpose is only your prior preference, not a need inferred from rights or a guarantee of resources; materialNeed is a supported reference with unknown facts kept null. Food, survival, ordinary choices and refusal remain available; no wage, income, purchase or repeat is promised.";
    static Map<String,String> addressOptions(int size){
        if(size<1||size>4)throw new IllegalArgumentException("wood-address-window");var out=new LinkedHashMap<String,String>();out.put("WAIT","Do not visit an address or approve any later material action.");for(int i=0;i<size;i++)out.put("GO_OBSERVE_W"+i,"Voluntarily visit only published address W"+i+"; arrival reads no resource facts and performs no material action.");return Collections.unmodifiableMap(out);
    }
    static Map<String,Object> addressFacts(WoodMaterialState.Resource resource,Vec3d position){
        var notice=resource.addressNotice();var out=new LinkedHashMap<String,Object>();out.put("resourceId",resource.id().toString());out.put("source","initial-charter-public-wood-address-v1");out.put("point",List.of(notice.point().getX(),notice.point().getY(),notice.point().getZ()));out.put("basis",notice.basis());out.put("version",notice.version());out.put("publishedTick",notice.publishedTick());out.put("audience","current-explicit-city-members");out.put("distance",(int)Math.sqrt(position.squaredDistanceTo(Vec3d.ofBottomCenter(notice.point()))));out.put("currentResourceState",null);out.put("observationNotGuaranteed",true);return Collections.unmodifiableMap(out);
    }
    static WoodMaterialState.AddressReview addressReview(UUID actor,UUID city,long epoch,WoodMaterialState.Resource resource,SimpleInventory bag,Map<String,Object> facts,Map<String,Object> preparation){
        var needs=new LinkedHashMap<String,Object>();for(var key:List.of("healthHp","pendingMeal"))needs.put(key,facts.get(key));var plan=facts.get("ownFoodPlan");needs.put("foodGoal",plan instanceof Map<?,?> p?p.get("goal"):null);var hunger=facts.get("ownHunger");needs.put("difficulty",hunger instanceof Map<?,?> h?h.get("difficulty"):null);
        boolean known=Boolean.TRUE.equals(preparation.get("known"));var purpose=preparation.get("purpose");needs.put("purposePresence",!known?"UNKNOWN":purpose==null?"NONE":"PRESENT");
        for(var key:List.of("actor","site","siteVersion","crop"))needs.put("purpose-"+key,known&&purpose instanceof Map<?,?> p?p.get(key):null);
        return new WoodMaterialState.AddressReview(city,actor,epoch,resource.id(),resource.addressNotice(),bag,needs);
    }
    static Map<String,Object> addressObservation(UUID actor,long tick,Map<String,Object> facts,SimpleInventory bag,Map<String,Object> preparation,List<WoodMaterialState.Resource> shown,Vec3d position,List<WoodMaterialState.Result> history){
        var out=new LinkedHashMap<String,Object>(facts);out.put("role","personal-published-wood-address-visit");out.put("actor",actor.toString());out.put("captureTick",tick);out.put("ownPreparation",preparation);
        var materials=new LinkedHashMap<String,Object>();for(var item:List.of(Items.OAK_LOG,Items.OAK_SAPLING,Items.OAK_PLANKS)){int n=WoodMaterialItems.count(bag,item);materials.put(net.minecraft.registry.Registries.ITEM.getId(item).getPath(),n<0?null:n);}out.put("ownMaterials",materials);
        var addresses=new LinkedHashMap<String,Object>();for(int i=0;i<shown.size();i++)addresses.put("W"+i,addressFacts(shown.get(i),position));out.put("knownWoodAddresses",addresses);out.put("recentResults",history.stream().map(r->Map.of("tick",r.tick(),"action",r.action(),"outcome",r.outcome(),"items",r.items(),"groundRemaining",r.groundRemaining())).toList());return Collections.unmodifiableMap(out);
    }
    private Map<String,Object> ownPreparation(ServerWorld w,CityRegistryState.City city){return WoodToolWork.ownPreparation(actor.getUuid(),city.id(),w.getTime(),actor.getInventory(),WoodToolState.lookup(w));}
    private boolean addressCurrent(ServerWorld w,CityRegistryState.City city,WoodMaterialState.Resource resource){
        var saved=WoodMaterialState.lookup(w);var notice=resource.addressNotice();
        return saved!=null&&saved.writable()&&resource.equals(saved.resource(resource.id()))&&resource.city().equals(city.id())&&notice!=null&&notice.active()&&notice.point().equals(resource.work())&&notice.publishedTick()<=w.getTime()&&WoodMaterialState.allowed(w,city,notice.point());
    }
    private boolean askAddress(ServerWorld w,CityRegistryState.City city,WoodMaterialState saved,Map<String,Object> personalFacts){
        saved.retainAddressReviews(city);var preparation=ownPreparation(w,city);var knowEpoch=CityRegistryState.lookup(w).knowledgeEpoch(city.id());
        var eligible=new ArrayList<WoodMaterialState.Resource>();var reviews=new HashMap<UUID,WoodMaterialState.AddressReview>();
        for(var resource:saved.forCity(city.id())){
            double distance=actor.getPos().squaredDistanceTo(Vec3d.ofBottomCenter(resource.work()));if(distance<=1||distance>48*48||!addressCurrent(w,city,resource))continue;
            var review=addressReview(actor.getUuid(),city.id(),knowEpoch,resource,actor.getInventory(),personalFacts,preparation);
            if(!saved.addressNeedsReview(review)||preview(w,city,resource.work())==null)continue;eligible.add(resource);reviews.put(resource.id(),review);
        }
        if(eligible.isEmpty())return false;
        int start=(int)Math.floorMod(addressCursor,eligible.size());var shown=new ArrayList<WoodMaterialState.Resource>();for(int i=0;i<Math.min(4,eligible.size());i++)shown.add(eligible.get((start+i)%eligible.size()));
        var options=addressOptions(shown.size());var observation=addressObservation(actor.getUuid(),w.getTime(),personalFacts,actor.getInventory(),preparation,shown,actor.getPos(),saved.recent(actor.getUuid()));
        var request=EmeraldDecisionService.request(w,observation,options,ADDRESS_INSTRUCTIONS);if(request==null)return false;
        var shownImages=shown.stream().map(r->reviews.get(r.id())).toList();saved.reviewedAddresses(shownImages);
        world=w;cityId=city.id();epoch=knowEpoch;tick=w.getTime();image=WoodMaterialItems.copy(actor.getInventory());addresses=List.copyOf(shown);addressImages=shownImages;choices=options;recorded=false;observePending=request;addressCursor+=shown.size();ACTIVE.add(this);outcome="awaiting-real-address-choice";return true;
    }
    private void pollAddress(ServerWorld w,Map<String,Object> personalFacts){
        var request=observePending;if(w.getTime()<tick||w.getTime()-tick>40||System.nanoTime()-request.started()>2_000_000_000L){cancel("answer-expired");return;}if(!request.answer().isDone())return;
        JevChoiceAnswer answer;try{answer=request.answer().join();}catch(RuntimeException failed){cancel("api-or-protocol-unavailable");return;}
        var choice=answer.choice();if(!choices.containsKey(choice)){cancel("choice-unavailable");return;}
        var city=CityRegistryState.lookup(w).residentOwner(actor.getUuid());var preparation=ownPreparation(w,city);
        for(int i=0;i<addresses.size();i++)if(!addressCurrent(w,city,addresses.get(i))||!addressImages.get(i).same(addressReview(actor.getUuid(),city.id(),epoch,addresses.get(i),actor.getInventory(),personalFacts,preparation))){cancel("visit-binding-changed");return;}
        if(!WoodMaterialItems.equal(image,actor.getInventory())){cancel("visit-binding-changed");return;}
        if(choice.equals("WAIT")){addressResult(addresses.getFirst(),"WAIT","resident-wait");cancel("resident-wait");return;}
        var resource=addresses.get(Integer.parseInt(choice.substring("GO_OBSERVE_W".length())));
        PublicLaborRoutineHandoff.Installed installed;try{installed=install.apply(resource.work(),p->legalPath(w,city,resource.work(),p));}catch(RuntimeException failed){cancel("route-unavailable");return;}if(installed==null){cancel("route-unavailable");return;}
        visit=new Visit(resource,request.id());observePending=null;addresses=List.of();addressImages=List.of();recorded=false;path=installed.path();walk=installed.walk();until=w.getTime()+600;outcome="model-approved-address-moving";
    }
    private void visit(ServerWorld w){
        var city=CityRegistryState.lookup(w).residentOwner(actor.getUuid());var resource=visit.resource();
        if(!addressCurrent(w,city,resource)){cancel("visit-binding-changed");return;}if(w.getTime()<tick||w.getTime()>=until){cancel("timeout");return;}
        var brainPath=actor.getBrain().getOptionalRegisteredMemory(MemoryModuleType.PATH).orElse(null);var current=actor.getNavigation().getCurrentPath();
        if(actor.getBrain().getOptionalRegisteredMemory(MemoryModuleType.WALK_TARGET).orElse(null)!=walk||brainPath!=null&&brainPath!=path||current!=null&&current!=path){cancel("route-replaced");return;}
        if(actor.getPos().squaredDistanceTo(Vec3d.ofBottomCenter(resource.work()))<=1){
            if(!actor.isOnGround()||actor.isInFluid()||!safeWork(w,city,actor.getBlockPos())){cancel("permission-unavailable");return;}
            addressResult(resource,"GO_OBSERVE","arrived-no-resource-facts-read");cancel("arrived-no-resource-facts-read");return;
        }
        if(current==null)cancel("route-unavailable");
    }
    private void addressResult(WoodMaterialState.Resource resource,String action,String reason){
        if(recorded)return;recorded=true;try{WoodMaterialState.record(world,new WoodMaterialState.Result(actor.getUuid(),resource.id(),world.getTime(),action,reason,Map.of()));}catch(RuntimeException unavailable){/* Never replay a visit to obtain history. */}
    }
    private List<Candidate> candidates(ServerWorld w,CityRegistryState.City city,WoodMaterialState saved,Map<String,Object> personalFacts){
        var out=new ArrayList<Candidate>();var foot=actor.getBlockPos();
        if(actor.isOnGround()&&!actor.isInFluid()&&safeWork(w,city,foot)){var plan=WoodMaterialItems.portable(w,actor.getInventory());if(plan!=null&&portableReview.needsReview(city.id(),CityRegistryState.lookup(w).knowledgeEpoch(city.id()),plan,personalFacts))out.add(new Candidate(null,Kind.PLANKS,foot,null,null,1,foot,null,plan));else if(plan==null)portableReview.unavailable();}else portableReview.unavailable();
        for(var r:saved==null?List.<WoodMaterialState.Resource>of():saved.forCity(city.id())){
            if(actor.getPos().squaredDistanceTo(Vec3d.ofCenter(r.center()))>24*24)continue;
            var view=new LoadedBlockView(w);
            for(var p:r.logs().keySet().stream().sorted().toList()){
                if(!WoodMaterialState.allowed(w,city,p))continue;var state=view.getBlockState(p);
                if(!state.toString().equals(r.logs().get(p))||handTicks(w,p,state)<=0||!w.getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING))continue;
                var candidate=harvestCandidate(w,city,r,p,state);if(candidate!=null)out.add(candidate);
            }
            // Other actions retain the original work point and all their original admission conditions.
            if(!CityFoodScope.visible(w,actor,r.work())||!safeWork(w,city,r.work())||preview(w,city,r.work())==null)continue;
            if(WoodMaterialState.allowed(w,city,r.plant())&&WoodMaterialState.allowed(w,city,r.plant().down())&&view.getBlockState(r.plant()).isAir()&&WoodMaterialItems.count(actor.getInventory(),Items.OAK_SAPLING)>0&&reachFromWork(r.work(),r.plant())&&CityFoodScope.visible(w,actor,r.plant())&&visibleFromWork(w,r.work(),r.plant())
                    &&Blocks.OAK_SAPLING.getDefaultState().canPlaceAt(w,r.plant())&&w.getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING))out.add(new Candidate(r,Kind.PLANT,r.plant(),null,view.getBlockState(r.plant()),1));
            // The resource cube is loaded before the entity query. No unproven ownerless stack becomes a candidate.
            if(!loadedCube(w,r))continue;
            for(var item:w.getEntitiesByClass(ItemEntity.class,new Box(Vec3d.of(r.center().add(-4,-4,-4)),Vec3d.of(r.center().add(5,5,5))),i->itemAllowed(w,r,i)).stream().sorted(Comparator.comparing(ItemEntity::getUuid)).limit(32).toList()){
                if(itemAllowed(w,r,item)&&reachFromWork(r.work(),item.getBlockPos())&&CityFoodScope.visible(w,actor,item.getBlockPos())&&visibleFromWork(w,r.work(),item.getBlockPos())){
                    var plan=WoodMaterialItems.pickup(actor.getInventory(),item.getStack(),8);if(plan!=null)out.add(new Candidate(r,Kind.PICKUP,item.getBlockPos(),item.getUuid(),view.getBlockState(item.getBlockPos()),plan.moved()));}
            }
        }
        return List.copyOf(out);
    }
    static List<BlockPos> harvestWorkFeet(WoodMaterialState.Resource resource){
        var feet=new LinkedHashSet<BlockPos>();feet.add(resource.work());resource.logs().keySet().stream().sorted().forEach(feet::add);
        if(resource.renewal()!=null&&resource.renewal().lastPlantActor()!=null)feet.add(resource.plant());return List.copyOf(feet);
    }
    static List<Vec3d> harvestAimPoints(BlockPos target){
        var center=Vec3d.ofCenter(target);var points=new ArrayList<Vec3d>();points.add(center);double face=.5-1e-4;
        for(var direction:List.of(Direction.DOWN,Direction.UP,Direction.NORTH,Direction.SOUTH,Direction.WEST,Direction.EAST))
            points.add(center.add(direction.getOffsetX()*face,direction.getOffsetY()*face,direction.getOffsetZ()*face));
        return List.copyOf(points);
    }
    static boolean harvestReach(Vec3d eye,Vec3d aim){return eye.squaredDistanceTo(aim)<=9;}
    public static Map<String,Object> harvestAccessFacts(BlockPos target,BlockPos workFoot,Vec3d aim){
        return Map.of("target",List.of(target.getX(),target.getY(),target.getZ()),"workFoot",List.of(workFoot.getX(),workFoot.getY(),workFoot.getZ()),
                "aimPoint",List.of(aim.x,aim.y,aim.z),"meaning","One bound current safe foot and target aim; native path and exact block hit rechecked on arrival. No later log or chained action is approved.");
    }
    private boolean harvestFootCurrent(ServerWorld w,CityRegistryState.City city,WoodMaterialState.Resource r,BlockPos foot){
        boolean renewalBase=r.renewal()!=null&&r.renewal().plantedAt(w.getTime())&&foot.equals(r.plant());
        if(!foot.equals(r.work())&&(!r.logs().containsKey(foot)&&!renewalBase||!r.contains(foot)||!r.contains(foot.up())||!r.contains(foot.down())))return false;
        return safeWork(w,city,foot);
    }
    private Vec3d workEye(BlockPos foot){return Vec3d.ofBottomCenter(foot).add(0,actor.getEyeY()-actor.getY(),0);}
    static boolean harvestTargetHit(BlockHitResult hit,BlockPos target){return hit!=null&&hit.getType()==HitResult.Type.BLOCK&&hit.getBlockPos().equals(target);}
    private BlockHitResult harvestRay(ServerWorld w,Vec3d eye,Vec3d aim,BlockPos target){
        var view=new LoadedBlockView(w);var hit=view.raycast(new RaycastContext(eye,aim,RaycastContext.ShapeType.COLLIDER,RaycastContext.FluidHandling.NONE,actor));
        return view.complete()&&harvestTargetHit(hit,target)?hit:null;
    }
    private boolean harvestVisible(ServerWorld w,Vec3d eye,Vec3d aim,BlockPos target){return harvestRay(w,eye,aim,target)!=null;}
    private Candidate harvestCandidate(ServerWorld w,CityRegistryState.City city,WoodMaterialState.Resource r,BlockPos target,BlockState state){
        for(var foot:harvestWorkFeet(r)){
            if(!harvestFootCurrent(w,city,r,foot)||!CityFoodScope.visible(w,actor,foot)||preview(w,city,foot)==null)continue;
            var eye=workEye(foot);
            for(var aim:harvestAimPoints(target))if(harvestReach(eye,aim)&&harvestVisible(w,eye,aim,target)&&harvestVisible(w,actor.getEyePos(),aim,target))
                return new Candidate(r,Kind.HARVEST,target,null,state,1,foot,aim);
        }
        return null;
    }
    private void poll(ServerWorld w){
        var request=pending;if(w.getTime()<tick||w.getTime()-tick>40||System.nanoTime()-request.started()>2_000_000_000L){cancel("answer-expired");return;}if(!request.answer().isDone())return;
        JevBusinessDecision answer=null;String phase="reply-validation";
        try{answer=request.answer().join();String choice=answer.action().choice();if(!choices.containsKey(choice)||!amounts.keySet().equals(answer.quantities().keySet())||!WoodMaterialItems.equal(image,actor.getInventory()))throw new IllegalStateException("stale-choice-or-inventory");
            for(var e:answer.quantities().entrySet())if(!amounts.get(e.getKey()).containsKey(e.getValue().choice()))throw new IllegalStateException("unoffered-amount");
            if(choice.equals("WAIT")){outcome="model-wait";if(offered.stream().noneMatch(Candidate::portable))WoodMaterialState.record(w,new WoodMaterialState.Result(actor.getUuid(),offered.getFirst().resource().id(),w.getTime(),"WAIT",outcome,Map.of()));choiceDiagnostic(request,answer,"model-wait");pending=null;offered=List.of();return;}
            phase="quantity-validation";
            var c=offered.get(Integer.parseInt(choice.substring(1)));var amount=answer.quantities().get(choice);if(amount==null)throw new IllegalStateException("quantity-not-approved");quantity=Integer.parseInt(amount.choice());
            phase="candidate-recheck";
            var registry=CityRegistryState.lookup(w);var city=registry.residentOwner(actor.getUuid());if(!candidateCurrent(w,city,c)||!context())throw new IllegalStateException("candidate-changed");
            if(c.portable()){
                phase="portable-single-batch";var before=WoodMaterialItems.copy(actor.getInventory());
                try{if(!WoodMaterialItems.applyPortable(actor.getInventory(),c.portablePlan()))throw new IllegalStateException("portable-image-changed");WoodMaterialState.record(w,WoodMaterialState.Result.portable(actor.getUuid(),cityId,w.getTime()));}catch(RuntimeException failed){WoodMaterialItems.write(actor.getInventory(),before);throw failed;}
                choiceDiagnostic(request,answer,"portable-one-batch-no-navigation");pending=null;cancel("portable-one-batch");return;
            }
            phase="route-install";
            var installed=install.apply(c.workFoot(),p->legalPath(w,city,c.workFoot(),p));if(installed==null)throw new IllegalStateException("route-unavailable");
            pending=null;selected=c;recorded=false;path=installed.path();walk=installed.walk();until=w.getTime()+600;workTick=-1;progress=0;required=c.kind()==Kind.HARVEST?handTicks(w,c.target(),c.state()):1;ACTIVE.add(this);outcome="model-approved-moving";
            choiceDiagnostic(request,answer,"model-approved-moving");
        }catch(RuntimeException failed){choiceDiagnostic(request,answer,phase+":rejected");cancel("choice-or-install-rejected");}
    }
    /** Admin-only bounded boot evidence, never model state, persisted assets or a new permission. */
    private void choiceDiagnostic(EmeraldDecisionService.MaterialRequest request,JevBusinessDecision answer,String phase){
        try {
            var detail=new LinkedHashMap<String,Object>();detail.put("requestId",request.id());detail.put("actor",actor.getUuid());
            detail.put("requestTick",tick);detail.put("processingTick",world==null?null:world.getTime());detail.put("phase",phase);
            var candidates=new LinkedHashMap<String,Object>();
            for(int i=0;i<offered.size();i++){var c=offered.get(i);if(c.portable()){var own=new LinkedHashMap<String,Object>(c.portablePlan().facts());own.put("kind","PLANKS");own.put("work",WoodToolState.xyz(c.workFoot()));own.put("quantities",amounts.get("M"+i));candidates.put("M"+i,own);}else candidates.put("M"+i,Map.of("resource",c.resource().id(),"version",c.resource().version(),"kind",c.kind().name(),"target",List.of(c.target().getX(),c.target().getY(),c.target().getZ()),"work",List.of(c.workFoot().getX(),c.workFoot().getY(),c.workFoot().getZ()),"aim",List.of(c.aimPoint().x,c.aimPoint().y,c.aimPoint().z),"quantities",amounts.get("M"+i)));}
            detail.put("candidates",candidates);detail.put("actionOptions",choices);detail.put("answerObservedAtThisStage",answer!=null);
            detail.put("action",answer==null?null:answer.action());detail.put("conditionalQuantities",answer==null?null:answer.quantities());
            detail.put("usageMeaning","Each question repeats the same HTTP usage; never sum question records or repeated diagnostic stages. The shared run ledger accounts for this one request once.");
            dev.zyzy.jev.JevMinecraft.LOGGER.info("Jev wood choice {}",new com.google.gson.GsonBuilder().serializeNulls().create().toJson(detail));
        } catch(RuntimeException unavailable) {
            // Read-only evidence must not cancel an installed task or prevent normal permission release.
            // Do not try another logger here: a diagnostic failure must remain isolated.
        }
    }
    private boolean candidateCurrent(ServerWorld w,CityRegistryState.City city,Candidate c){
        if(c.portable()){var saved=WoodMaterialState.lookup(w);return context()&&(saved==null||saved.writable())&&actor.isOnGround()&&!actor.isInFluid()&&actor.getBlockPos().equals(c.workFoot())&&safeWork(w,city,c.workFoot())&&WoodMaterialItems.portableCurrent(w,actor.getInventory(),c.portablePlan());}
        var saved=WoodMaterialState.lookup(w);if(saved==null||!saved.writable()||!c.resource().equals(saved.resource(c.resource().id()))||!WoodMaterialState.allowed(w,city,c.target())||!safeWork(w,city,c.workFoot()))return false;
        if(c.kind()==Kind.HARVEST&&(!c.resource().logs().containsKey(c.target())||!harvestFootCurrent(w,city,c.resource(),c.workFoot())
                ||!harvestReach(workEye(c.workFoot()),c.aimPoint())||!harvestVisible(w,workEye(c.workFoot()),c.aimPoint(),c.target())))return false;
        if(c.kind()==Kind.PICKUP)return w.getEntity(c.item()) instanceof ItemEntity item&&itemAllowed(w,c.resource(),item);
        if(c.kind()==Kind.PLANT&&!WoodMaterialState.allowed(w,city,c.target().down()))return false;
        return c.state().equals(new LoadedBlockView(w).getBlockState(c.target()));
    }
    private void work(ServerWorld w){
        var cities=CityRegistryState.lookup(w);var city=cities.residentOwner(actor.getUuid());var c=selected;
        if(!context()||!candidateCurrent(w,city,c)||w.getTime()>=until||!owns()){cancel("changed-expired-or-route-replaced");return;}
        if(actor.getPos().squaredDistanceTo(Vec3d.ofBottomCenter(c.workFoot()))>1)return;
        if(!actor.isOnGround()||actor.isInFluid()){cancel("not-grounded-safe-work");return;}
        if(workTick<0){workTick=w.getTime();until=w.getTime()+1200;}
        var target=c.kind()==Kind.HARVEST?c.aimPoint():c.kind()==Kind.PICKUP&&w.getEntity(c.item()) instanceof ItemEntity item?item.getPos():Vec3d.ofCenter(c.target());
        var harvestHit=c.kind()==Kind.HARVEST?harvestRay(w,actor.getEyePos(),target,c.target()):null;
        boolean visibleTarget=c.kind()==Kind.HARVEST?harvestHit!=null:c.kind()==Kind.PLANKS||visible(w,target,c.target());
        if(c.kind()!=Kind.PLANKS&&(!harvestReach(actor.getEyePos(),target)||!visibleTarget)){cancel("target-not-reached-or-visible");return;}
        if(progress==0&&harvestHit!=null)try{
            var detail=new LinkedHashMap<String,Object>(harvestAccessFacts(c.target(),c.workFoot(),c.aimPoint()));detail.put("actor",actor.getUuid());detail.put("tick",w.getTime());detail.put("resource",c.resource().id());
            var eye=actor.getEyePos();var hit=harvestHit.getPos();detail.put("eye",List.of(eye.x,eye.y,eye.z));detail.put("nativeHit",List.of(hit.x,hit.y,hit.z));detail.put("nativeHitBlock",List.of(c.target().getX(),c.target().getY(),c.target().getZ()));
            dev.zyzy.jev.JevMinecraft.LOGGER.info("Jev wood harvest arrival {}",new com.google.gson.Gson().toJson(detail));
        }catch(RuntimeException unavailable){/* Read-only evidence cannot cancel or grant work. */}
        if(++progress<required)return;
        var quantities=new LinkedHashMap<String,Integer>();var groundRemaining=new LinkedHashMap<String,Integer>();String result;
        try{
            if(c.kind()==Kind.HARVEST){if(!w.getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING)||handTicks(w,c.target(),c.state())!=required){cancel("harvest-policy-changed");return;}
                if(!w.breakBlock(c.target(),false,actor,512)){cancel("native-break-refused");return;}
                var before=new HashSet<UUID>();for(var item:w.getEntitiesByClass(ItemEntity.class,new Box(c.target()).expand(1),i->true))before.add(item.getUuid());
                HARVEST.set(new Harvest(w,c.target(),actor.getUuid()));try{Block.dropStacks(c.state(),w,c.target(),null,actor,ItemStack.EMPTY);}finally{HARVEST.remove();}
                int drops=0;for(var item:w.getEntitiesByClass(ItemEntity.class,new Box(c.target()).expand(1),i->!before.contains(i.getUuid())))if(WoodMaterialItems.plain(item.getStack(),Items.OAK_LOG)&&item instanceof WoodMaterialDrops.Access proof
                        &&proof.jev$woodOrigin()!=null&&proof.jev$woodOrigin().resource().equals(c.resource().id())&&proof.jev$woodOrigin().source().equals(c.target())&&actor.getUuid().equals(proof.jev$woodOrigin().harvester()))drops+=item.getStack().getCount();
                quantities.put("minecraft:oak_log",drops);groundRemaining.put("minecraft:oak_log",drops);result="one-log-broken-native-drops-on-ground";
                WoodMaterialState.harvested(w,c.resource(),c.target());
            }else if(c.kind()==Kind.PICKUP){var item=(ItemEntity)w.getEntity(c.item());if(!actor.getBoundingBox().expand(1,0,1).intersects(item.getBoundingBox())){cancel("pickup-distance");return;}
                var plan=WoodMaterialItems.pickup(actor.getInventory(),item.getStack(),quantity);if(plan==null){cancel("pickup-full");return;}
                var before=WoodMaterialItems.copy(actor.getInventory());var ground=item.getStack().copy();try{WoodMaterialItems.write(actor.getInventory(),plan.after());item.setStack(plan.remaining());}catch(RuntimeException failure){WoodMaterialItems.write(actor.getInventory(),before);item.setStack(ground);throw failure;}
                actor.sendPickup(item,plan.moved());String id=net.minecraft.registry.Registries.ITEM.getId(ground.getItem()).toString();quantities.put(id,plan.moved());groundRemaining.put(id,plan.remaining().getCount());if(plan.remaining().isEmpty())item.discard();result="actual-pickup-remainder-on-ground";
            }else if(c.kind()==Kind.PLANT){var after=WoodMaterialItems.consume(actor.getInventory(),Items.OAK_SAPLING,1);var sapling=Blocks.OAK_SAPLING.getDefaultState();
                if(after==null||!w.getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING)||!sapling.canPlaceAt(w,c.target())||!new LoadedBlockView(w).getBlockState(c.target()).isAir()||!w.getOtherEntities(null,new Box(c.target())).isEmpty()){cancel("planting-ineligible");return;}
                var before=WoodMaterialItems.copy(actor.getInventory());if(!w.setBlockState(c.target(),sapling,Block.NOTIFY_ALL)){cancel("planting-refused");return;}
                try{WoodMaterialItems.write(actor.getInventory(),after);}catch(RuntimeException failure){w.setBlockState(c.target(),c.state(),Block.NOTIFY_ALL);WoodMaterialItems.write(actor.getInventory(),before);throw failure;}
                quantities.put("minecraft:oak_sapling",1);result="one-existing-sapling-consumed-stage0-planted";
                WoodMaterialState.planted(w,c.resource(),actor.getUuid(),w.getTime());
            }else{var after=WoodMaterialItems.planks(w,actor.getInventory(),quantity);if(after==null){cancel("recipe-or-capacity-changed");return;}var before=WoodMaterialItems.copy(actor.getInventory());try{WoodMaterialItems.write(actor.getInventory(),after);}catch(RuntimeException failure){WoodMaterialItems.write(actor.getInventory(),before);throw failure;}quantities.put("minecraft:oak_log",quantity);quantities.put("minecraft:oak_planks",quantity*4);result="actual-shapeless-batch";}
            WoodMaterialState.record(w,new WoodMaterialState.Result(actor.getUuid(),c.resource().id(),w.getTime(),c.kind().name(),result,quantities,groundRemaining));recorded=true;cancel(result);
        }catch(RuntimeException failed){cancel("execution-failed-no-replay");}
    }
    private boolean itemAllowed(ServerWorld w,WoodMaterialState.Resource r,ItemEntity item){
        var cities=CityRegistryState.lookup(w);var city=cities==null?null:cities.residentOwner(actor.getUuid());
        if(!w.getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING)||!WoodMaterialState.allowed(w,city,item.getBlockPos())||item.isRemoved()||!item.isAlive()||item.cannotPickup()||!r.contains(item.getBlockPos())||!(item instanceof WoodMaterialDrops.Access a)||a.jev$woodPickupOwner()!=null||a.jev$woodThrower()!=null)return false;
        var origin=a.jev$woodOrigin();if(origin==null||!origin.resource().equals(r.id())||!origin.city().equals(r.city())||!r.contains(origin.source())||origin.harvester()!=null&&!origin.harvester().equals(actor.getUuid()))return false;
        if(!origin.item().equals(net.minecraft.registry.Registries.ITEM.getId(item.getStack().getItem()).toString()))return false;
        return ACTIVE.stream().noneMatch(other->other!=this&&other.world==w&&other.selected!=null&&item.getUuid().equals(other.selected.item()))
                &&(WoodMaterialItems.plain(item.getStack(),Items.OAK_LOG)||WoodMaterialItems.plain(item.getStack(),Items.OAK_SAPLING));
    }
    private boolean visible(ServerWorld w,Vec3d target,BlockPos block){var view=new LoadedBlockView(w);var hit=view.raycast(new RaycastContext(actor.getEyePos(),target,RaycastContext.ShapeType.COLLIDER,RaycastContext.FluidHandling.NONE,actor));return view.complete()&&(hit.getType()==HitResult.Type.MISS||hit.getBlockPos().equals(block));}
    private boolean visibleFromWork(ServerWorld w,BlockPos work,BlockPos target){var view=new LoadedBlockView(w);var eye=Vec3d.ofBottomCenter(work).add(0,actor.getEyeY()-actor.getY(),0);var hit=view.raycast(new RaycastContext(eye,Vec3d.ofCenter(target),RaycastContext.ShapeType.COLLIDER,RaycastContext.FluidHandling.NONE,actor));return view.complete()&&(hit.getType()==HitResult.Type.MISS||hit.getBlockPos().equals(target));}
    private static boolean reachFromWork(BlockPos work,BlockPos target){return Vec3d.ofBottomCenter(work).add(0,1.62,0).squaredDistanceTo(Vec3d.ofCenter(target))<=9;}
    private static int handTicks(ServerWorld w,BlockPos p,BlockState state){float hardness=state.getHardness(w,p);return state.isOf(Blocks.OAK_LOG)&&!state.isToolRequired()&&hardness>0&&hardness<=2?Math.max(1,(int)Math.ceil(hardness*30)):0;}
    public static boolean safeWork(ServerWorld w,CityRegistryState.City city,BlockPos foot){for(var p:List.of(foot,foot.up(),foot.down()))if(!WoodMaterialState.allowed(w,city,p))return false;var view=new LoadedBlockView(w);return CityChiefSurvey.standingSpace(view,foot)&&view.complete();}
    private static boolean loadedCube(ServerWorld w,WoodMaterialState.Resource r){for(var p:BlockPos.iterate(r.center().add(-4,-4,-4),r.center().add(4,4,4)))if(!w.isChunkLoaded(p)||w.getChunkManager().getWorldChunk(p.getX()>>4,p.getZ()>>4)==null)return false;return true;}
    private Path preview(ServerWorld w,CityRegistryState.City city,BlockPos destination){return ((NavigationPreviewAccess)actor.getNavigation()).jev$withNavigationPreview(()->{var p=actor.getNavigation().findPathTo(destination,0);return legalPath(w,city,destination,p)?p:null;});}
    private boolean legalPath(ServerWorld w,CityRegistryState.City city,BlockPos endpoint,Path path){if(path==null||path.getLength()<1||path.getLength()>128||!path.reachesTarget()||path.getEnd()==null||!endpoint.equals(path.getTarget())||!endpoint.equals(path.getEnd().getBlockPos())||actor.getPos().squaredDistanceTo(Vec3d.ofBottomCenter(endpoint))>48*48)return false;for(int i=0;i<path.getLength();i++)if(!WoodMaterialState.allowed(w,city,path.getNodePos(i)))return false;return true;}
    public boolean holds(){return active()&&context()&&world.getTime()<until&&owns()&&(visit==null||addressCurrent(world,CityRegistryState.lookup(world).residentOwner(actor.getUuid()),visit.resource()));}
    private boolean recalculationContext(){
        if(!active()||!context()||world.getTime()>=until)return false;
        var city=CityRegistryState.lookup(world).residentOwner(actor.getUuid());
        return visit!=null?addressCurrent(world,city,visit.resource()):candidateCurrent(world,city,selected);
    }
    /** The existing approved action keeps its original progress and deadline across this native call. */
    public OwnedRouteRecalculation.Permit nativeRecalculation(){
        if(!holds()||!recalculationContext())return null;
        var original=selected;var originalVisit=visit;var endpoint=visit==null?selected.workFoot():visit.resource().work();var oldPath=path;var oldWalk=walk;
        return new OwnedRouteRecalculation.Permit(actor,oldWalk,oldPath,endpoint,
                ()->selected==original&&visit==originalVisit&&path==oldPath&&walk==oldWalk,
                this::recalculationContext,
                found->legalPath(world,CityRegistryState.lookup(world).residentOwner(actor.getUuid()),endpoint,found),
                found->path=found,()->cancel("native-recalculation-unavailable"),recalculation);
    }
    private boolean owns(){return actor.getBrain().getOptionalRegisteredMemory(MemoryModuleType.WALK_TARGET).orElse(null)==walk&&actor.getBrain().getOptionalRegisteredMemory(MemoryModuleType.PATH).orElse(null)==path&&actor.getNavigation().getCurrentPath()==path;}
    public void runDoors(){if(!holds())return;var city=CityRegistryState.lookup(world).residentOwner(actor.getUuid());doors.attempt(actor,world,walk,path,p->WoodMaterialState.allowed(world,city,p));}
    public void cancel(String reason){
        if(observePending!=null&&!addresses.isEmpty()&&world!=null&&world.getServer().isOnThread())addressResult(addresses.getFirst(),"ADDRESS_CHOICE",reason);
        if(visit!=null&&world!=null&&world.getServer().isOnThread())addressResult(visit.resource(),"GO_OBSERVE",reason);
        if(pending!=null)choiceDiagnostic(pending,null,"cancelled:"+reason);
        if(pending!=null&&selected==null&&!offered.isEmpty()&&offered.stream().noneMatch(Candidate::portable)&&world!=null&&world.getServer().isOnThread()){
            try{WoodMaterialState.record(world,new WoodMaterialState.Result(actor.getUuid(),offered.getFirst().resource().id(),world.getTime(),"CHOICE",reason,Map.of()));}catch(RuntimeException unavailable){/* No action is replayed to obtain history. */}
        }
        if(selected!=null&&!recorded&&world!=null&&world.getServer().isOnThread()){
            try{WoodMaterialState.record(world,new WoodMaterialState.Result(actor.getUuid(),selected.resource().id(),world.getTime(),selected.kind().name(),reason,Map.of()));}catch(RuntimeException unavailable){/* Actual work is never replayed to obtain history. */}recorded=true;
        }
        if(pending!=null){pending.answer().cancel(true);pending=null;}if(observePending!=null){observePending.answer().cancel(true);observePending=null;}
        if(active()){
            var brain=actor.getBrain();if(reason.equals("water-survival"))NativeWaterSurvival.releaseExact(actor,walk,path);
            else if(brain.getOptionalRegisteredMemory(MemoryModuleType.WALK_TARGET).orElse(null)==walk){brain.forget(MemoryModuleType.WALK_TARGET);if(actor.getNavigation().getCurrentPath()==path)actor.getNavigation().stop();if(brain.getOptionalRegisteredMemory(MemoryModuleType.PATH).orElse(null)==path)brain.forget(MemoryModuleType.PATH);}
        }
        selected=null;visit=null;addresses=List.of();addressImages=List.of();offered=List.of();path=null;walk=null;ACTIVE.remove(this);doors.finish();outcome=reason;
    }
    public String debug(){return " woodActive="+active()+" woodPending="+pending()+" woodOutcome="+outcome+" woodProgress="+progress+" woodRequired="+required+recalculation.debug("wood");}
}
