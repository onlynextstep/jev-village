package dev.zyzy.jev.city;

import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.function.BiFunction;
import java.util.function.Predicate;
import net.minecraft.entity.ai.brain.MemoryModuleType;
import net.minecraft.entity.ai.brain.WalkTarget;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.block.BlockState;
import net.minecraft.recipe.ShapedRecipe;
import dev.zyzy.jev.debug.NavigationPreviewAccess;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.*;
import net.minecraft.registry.Registries;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.*;
import net.minecraft.util.hit.*;
import net.minecraft.world.RaycastContext;
import dev.zyzy.jev.city.economy.EmeraldDecisionService;
import dev.zyzy.jev.city.economy.EmeraldLaborService;
import dev.zyzy.jev.city.economy.EmeraldWoodMarket;
import dev.zyzy.jev.city.durability.FoodInventoryGuard;

/** One resident's independent preparation, supply and one finite physical action at a time. */
public final class WoodToolWork {
    private static final Set<WoodToolWork> PENDING=Collections.newSetFromMap(new IdentityHashMap<>());
    private final VillagerEntity actor;
    private final BooleanSupplier ready;
    private final BiFunction<BlockPos,Predicate<Path>,PublicLaborRoutineHandoff.Installed> install;
    private final OwnedRouteDoors doors=new OwnedRouteDoors();
    private final OwnedRouteRecalculation.Diagnostic recalculation=new OwnedRouteRecalculation.Diagnostic();
    private enum Kind { CRAFT_TABLE,PLACE_TABLE,CRAFT_STICKS,CRAFT_HOE,TILL_ONE,PLANT_ONE,HARVEST_ONE,CRAFT_OAK_SLABS,CRAFT_BARREL,PLACE_BARREL }
    static final Map<String,String> BARREL_CHOICES=Map.of(
            "PREPARE_FARM_BARREL","Choose one own farm-barrel preparation preference only, not manufacture, placement, FOUND or OPEN.",
            "CRAFT_OAK_SLABS","Approve one loaded recipe: 3 own ordinary oak planks to 6 oak slabs; no next action.",
            "CRAFT_BARREL","Approve one loaded recipe: 6 own ordinary oak planks and 2 oak slabs to one barrel; no placement.",
            "PLACE_BARREL","Approve one carried ordinary barrel at the exact separate authorized target, opening UP; consume one, keep own ownership and finish this preference; no FOUND or OPEN.");
    private record Execution(Kind kind,WoodToolState.UseSite site,WoodToolState.Purpose purpose,BlockPos foot,BlockPos target,BlockState state,BlockState support,int slot,WoodToolItems.Plan craft,ShapedRecipe recipe,List<ItemStack> inventory){ }
    private Map<String,Execution> executions=Map.of();
    private Execution selected;
    private Path path;private WalkTarget walk;
    private long until,arrived=-1;
    private boolean attempted,recorded;
    private EmeraldDecisionService.Request pending;
    private ServerWorld world;
    private UUID cityId;
    private long epoch,tick,nextReview;
    private WoodToolState.UseSite site;
    private WoodToolState.Purpose purpose;
    private WoodToolState.BarrelRight barrelRight;
    private SimpleInventory image;
    private Map<String,String> offered=Map.of();
    private Map<String,Object> sent=Map.of();
    private List<EmeraldWoodMarket.Offer> marketOffers=List.of();
    private String outcome="not-requested";
    private boolean personalReviewPending;
    private final PersonalReview personalReview=new PersonalReview();
    private final PersonalCropItems.HarvestReview harvestReview=new PersonalCropItems.HarvestReview();
    /** One resident's boot-local request boundary; capture, choices and crop progress are not new needs. */
    static final class PersonalReview {
        private Map<String,Object> baseline;private Set<String> observedOpportunities=Set.of();private boolean newOpportunity;
        boolean needsReview(Map<String,Object> observation,Map<String,String> options,UUID city,long epoch){var current=opportunities(options);if(!observedOpportunities.containsAll(current))newOpportunity=true;observedOpportunities=current;var actual=facts(observation,city,epoch);if(baseline==null&&options.keySet().stream().allMatch(k->Set.of("WAIT","DROP_USE").contains(k))){baseline=actual;return false;}return !Objects.equals(baseline,actual)||newOpportunity;}
        void answered(Map<String,Object> observation,Map<String,String> options,UUID city,long epoch){baseline=facts(observation,city,epoch);observedOpportunities=opportunities(options);newOpportunity=false;}
        private static Set<String> opportunities(Map<String,String> options){return options.keySet().stream().filter(k->!Set.of("WAIT","DROP_USE","PUBLISH_OAK").contains(k)&&!k.startsWith("PLAN_")).collect(java.util.stream.Collectors.toSet());}
        private static Map<String,Object> facts(Map<String,Object> observation,UUID city,long epoch){
            var out=new LinkedHashMap<String,Object>();out.put("city",city);out.put("epoch",epoch);
            for(var key:List.of("site","ownInventory","healthHp","maxHealthHp","pendingMeal","publicCargo","ownFoodPlan","publicBoardOffers","publicToolOffers","farmBarrel"))out.put(key,observation.get(key));
            var hunger=observation.get("ownHunger");out.put("difficulty",hunger instanceof Map<?,?> map?map.get("difficulty"):null);
            var crop=observation.get("personalCrop");var current=crop instanceof Map<?,?> map?map.get("current"):null;
            for(var key:List.of("cropBlock","soilBlock","mature"))out.put(key,current instanceof Map<?,?> map?map.get(key):null);
            return Collections.unmodifiableMap(out);
        }
    }
    public WoodToolWork(VillagerEntity actor,BooleanSupplier ready){this(actor,ready,null);}
    public WoodToolWork(VillagerEntity actor,BooleanSupplier ready,BiFunction<BlockPos,Predicate<Path>,PublicLaborRoutineHandoff.Installed> install){this.actor=actor;this.ready=ready;this.install=install;}
    public boolean executionAvailable(){return install!=null;}
    public boolean active(){return selected!=null;}
    public boolean pending(){return pending!=null;}
    public static boolean busy(ServerWorld w,UUID actor){return PENDING.stream().anyMatch(p->p.world==w&&p.actor.getUuid().equals(actor));}
    public static void stopping(net.minecraft.server.MinecraftServer server){for(var p:List.copyOf(PENDING))if(p.world.getServer()==server)p.cancel("server-stopping");}
    static void barrelRightsChanged(ServerWorld w,UUID actor){for(var work:List.copyOf(PENDING))if(work.world==w&&work.actor.getUuid().equals(actor)
            &&(work.purpose!=null&&work.purpose.goal()==WoodToolState.Goal.PREPARE_FARM_BARREL||work.offered.containsKey("PREPARE_FARM_BARREL"))){if(work.pending!=null)work.pending.answer().cancel(true);work.personalReview.baseline=null;work.nextReview=w.getTime()+200;work.cancel("barrel-rights-changed");}}
    private boolean context(){
        if(!(actor.getWorld() instanceof ServerWorld w)||w!=w.getServer().getOverworld()||!w.getServer().isOnThread()||!w.getServer().getTickManager().shouldTick()
                ||!ready.getAsBoolean()||w.getEntity(actor.getUuid())!=actor||!actor.isAlive()||actor.isRemoved()||actor.isBaby()||actor.isAiDisabled()||actor.isSleeping()||actor.hasCustomer()
                ||!FoodInventoryGuard.operationAllowed(actor.getInventory())||!EmeraldLaborService.woodToolChoiceAvailable(w,actor.getUuid()))return false;
        var registry=CityRegistryState.lookup(w);var city=registry==null?null:registry.residentOwner(actor.getUuid());
        return registry!=null&&registry.writable()&&city!=null&&city.foodEnabled()&&Boolean.TRUE.equals(city.residents().get(actor.getUuid()))&&city.allowsEdit(actor.getBlockPos())
                &&(pending==null&&!active()||world==w&&city.id().equals(cityId)&&registry.knowledgeEpoch(cityId)==epoch);
    }
    public void validate(){if(actor.getWorld() instanceof ServerWorld w&&EmeraldWoodMarket.actorConversationBusy(w,actor.getUuid())&&!ready.getAsBoolean())EmeraldWoodMarket.cancelActor(w,actor.getUuid(),"higher-priority-or-unavailable");if((pending!=null||active())&&!context())cancel("higher-priority-or-unavailable");}
    public boolean tick(Map<String,Object> personalFacts){
        if(actor.getWorld() instanceof ServerWorld reserved&&EmeraldWoodMarket.actorConversationBusy(reserved,actor.getUuid()))return true;
        if(!context()){cancel("higher-priority-or-unavailable");return false;}
        var w=(ServerWorld)actor.getWorld();if(active()){work(w);return active();}if(pending!=null){poll(w);return pending!=null||active()||EmeraldWoodMarket.actorConversationBusy(w,actor.getUuid());}
        if(w.getTime()<nextReview||actor.age%20!=0||!EmeraldDecisionService.available(w))return false;
        var registry=CityRegistryState.lookup(w);var city=registry.residentOwner(actor.getUuid());var state=WoodToolState.lookup(w);
        if(state!=null&&!state.writable()){outcome="NOTREADY:state-unknown";return false;}
        var s=state==null?null:state.forActor(actor.getUuid());var p=state==null?null:state.purpose(actor.getUuid());var usable=executionAvailable()&&(planReady(w,actor,city,s)||toolPurchasePlanReady(w,actor,city,s));
        // Dropping one's saved preference needs neither current materials nor a visible table.
        var base=new LinkedHashMap<>(choices(usable?s:null,p,seeds(actor.getInventory(),publicCargo(w,city.id()))));
        if(p==null&&usable)for(var crop:CityRegistryState.CropType.values())if(seeds(actor.getInventory(),publicCargo(w,city.id())).getOrDefault(crop,-1)>0)base.put("PLAN_PREPARE_CROP_TILE_S0_"+crop.id(),"Independently adopt this exact authorized one-tile preparation purpose for your actual "+crop.id()+" item. Approve no later action.");
        if(p==null&&executionAvailable())for(var crop:List.of(CityRegistryState.CropType.CARROT,CityRegistryState.CropType.POTATO))if(productionPlanReady(w,actor,city,s,crop))base.put("PLAN_PERSONAL_CROP_ONE_S0_"+crop.id(),"Choose this exact private crop production preference only; approve no manufacture, planting, harvest or future yield.");
        if(p==null&&executionAvailable()&&manufacturePlanReady(w,actor,city,s))base.put("PLAN_MAKE_FOR_SALE","Choose your own intention to manufacture ordinary wooden hoes for sale at this exact authorized table; approve no recipe, publication or sale.");
        if(p==null&&executionAvailable()&&barrelPlanReady(w,actor,city,s))base.put("PREPARE_FARM_BARREL",BARREL_CHOICES.get("PREPARE_FARM_BARREL"));
        var candidates=executionAvailable()?candidates(w,city,s,p):Map.<String,Execution>of();for(var key:candidates.keySet())base.put(key,BARREL_CHOICES.getOrDefault(key,"Independently approve one "+key+" only at its original authorized site and foot, with actual current items; no next action or income is approved."));
        boolean boardsReady=procurementReady(w,actor),hoesReady=hoeProcurementReady(w,actor);var offers=boardsReady||hoesReady?EmeraldWoodMarket.visibleOffers(w,actor,boardsReady,hoesReady):List.<EmeraldWoodMarket.Offer>of();
        var options=marketChoices(base,EmeraldWoodMarket.canPublish(w,actor),offers,EmeraldWoodMarket.publishableHoeGroups(w,actor));
        if(options.size()==1){outcome="NOTREADY:no-current-executable-choice";nextReview=w.getTime()+200;return false;}
        var observation=new LinkedHashMap<>(observation(actor.getUuid(),w.getTime(),personalFacts,actor.getInventory(),s,p,state==null?List.of():state.recent(actor.getUuid()),usable?"READY_PREPARATION_ROUTE":"NOTREADY_or_unknown:route-or-site"));var publicOffers=new LinkedHashMap<String,Object>();var toolOffers=new LinkedHashMap<String,Object>();for(int i=0;i<offers.size();i++)(offers.get(i).hoeDamage()==null?publicOffers:toolOffers).put("O"+i,offers.get(i).facts());observation.put("publicBoardOffers",publicOffers);observation.put("publicToolOffers",toolOffers);
        executionFacts(w,actor,city,s,observation);var actions=new LinkedHashMap<String,Object>();candidates.forEach((key,c)->actions.put(key,actionFacts(c.foot(),c.target(),c.state(),c.slot())));observation.put("physicalActions",actions);
        barrelFacts(observation,actor.getUuid(),p,state);
        boolean personal=s!=null&&(s.personalCropBasis()!=null||manufacturePlanReady(w,actor,city,s)||barrelPlanReady(w,actor,city,s));long knowledge=registry.knowledgeEpoch(city.id());
        if(personal&&!personalReview.needsReview(observation,options,city.id(),knowledge)){outcome="NOTREADY:no-new-personal-crop-facts";return false;}
        var request=EmeraldDecisionService.request(w,observation,options,INSTRUCTIONS+(base.containsKey("PREPARE_FARM_BARREL")||p!=null&&p.goal()==WoodToolState.Goal.PREPARE_FARM_BARREL?BARREL_INSTRUCTIONS:""));if(request==null)return false;
        personalReviewPending=personal;
        barrelRight=state==null?null:state.barrelRight(actor.getUuid());
        world=w;cityId=city.id();epoch=registry.knowledgeEpoch(cityId);tick=w.getTime();nextReview=tick+200;site=s;purpose=p;image=WoodMaterialItems.copy(actor.getInventory());offered=options;sent=Collections.unmodifiableMap(observation);marketOffers=offers;executions=candidates;pending=request;PENDING.add(this);outcome="awaiting-real-jev";diagnostic(null);return true;
    }
    private void poll(ServerWorld w){
        var request=pending;if(w.getTime()<tick||w.getTime()-tick>40||System.nanoTime()-request.started()>2_000_000_000L){cancel("answer-expired");return;}if(!request.answer().isDone())return;
        try{
            var answer=request.answer().join();diagnostic(answer);
            if(!context()||!WoodMaterialItems.equal(image,actor.getInventory())||!offered.containsKey(answer.choice()))throw new IllegalStateException("changed-offer");
            var state=WoodToolState.lookup(w);if(state!=null&&!state.writable()||!Objects.equals(site,state==null?null:state.forActor(actor.getUuid()))||!Objects.equals(purpose,state==null?null:state.purpose(actor.getUuid())))throw new IllegalStateException("changed-site-or-purpose");
            if((offered.containsKey("PREPARE_FARM_BARREL")||purpose!=null&&purpose.goal()==WoodToolState.Goal.PREPARE_FARM_BARREL)&&!Objects.equals(barrelRight,state==null?null:state.barrelRight(actor.getUuid())))throw new IllegalStateException("barrel-right-changed");
            if(personalReviewPending)personalReview.answered(sent,offered,cityId,epoch);
            if(answer.choice().equals("WAIT")){if(offered.keySet().stream().anyMatch(k->k.startsWith("PUBLISH_")))EmeraldWoodMarket.reviewedPublication(w,actor,sent);WoodToolState.get(w).noteWait(actor.getUuid(),site==null?null:site.id(),w.getTime());cancel("resident-wait");return;}
            if(answer.choice().equals("PUBLISH_OAK")||answer.choice().startsWith("PUBLISH_HOE_")){Integer damage=answer.choice().equals("PUBLISH_OAK")?null:Integer.valueOf(answer.choice().substring("PUBLISH_HOE_".length()));var facts=sent;cancel("resident-published-supply");EmeraldWoodMarket.publish(w,actor,damage);EmeraldWoodMarket.reviewedPublication(w,actor,facts);return;}
            if(answer.choice().startsWith("ASK_O")){var parts=answer.choice().split("_");var offer=marketOffers.get(Integer.parseInt(parts[1].substring(1)));int requested=Integer.parseInt(parts[2]);long captured=tick,started=request.started();var id=request.id();cancel("resident-requested-quote");EmeraldWoodMarket.ask(w,actor,offer,requested,id,captured,started);return;}
            if(answer.choice().equals("PLAN_MAKE_FOR_SALE")){if(!manufacturePlanReady(w,actor,CityRegistryState.lookup(w).residentOwner(actor.getUuid()),site))throw new IllegalStateException("manufacture-not-ready");state.adoptForSale(actor.getUuid(),site.id(),site.version(),w.getTime());cancel("resident-chose-manufacture-only");return;}
            if(answer.choice().equals("PREPARE_FARM_BARREL")){if(!barrelPlanReady(w,actor,CityRegistryState.lookup(w).residentOwner(actor.getUuid()),site))throw new IllegalStateException("barrel-preparation-not-ready");state.adoptForBarrel(actor.getUuid(),site.id(),site.version(),w.getTime());cancel("resident-chose-barrel-preparation-only");return;}
            if(answer.choice().equals("DROP_USE")){state.drop(actor.getUuid(),w.getTime());cancel("resident-dropped-plan");return;}
            var city=CityRegistryState.lookup(w).residentOwner(actor.getUuid());
            if(executions.containsKey(answer.choice())){var c=executions.get(answer.choice());if(!actionCurrent(w,city,c)||!context())throw new IllegalStateException("action-unavailable");var installed=install.apply(c.foot(),p->legalPath(w,city,c.foot(),p));if(installed==null)throw new IllegalStateException("route-unavailable");pending=null;selected=c;path=installed.path();walk=installed.walk();until=w.getTime()+600;arrived=-1;attempted=false;recorded=false;outcome="model-approved-moving";return;}
            if(answer.choice().startsWith("PLAN_PERSONAL_CROP_ONE_S0_")){var crop=CityRegistryState.CropType.parse(answer.choice().substring("PLAN_PERSONAL_CROP_ONE_S0_".length()));if(!productionPlanReady(w,actor,city,site,crop))throw new IllegalStateException("production-not-ready");state.adoptProduction(actor.getUuid(),site.id(),site.version(),crop,w.getTime());cancel("resident-chose-production-only");return;}
            if(!(planReady(w,actor,city,site)||toolPurchasePlanReady(w,actor,city,site)))throw new IllegalStateException("site-or-capability-unavailable");
            var crop=CityRegistryState.CropType.parse(answer.choice().substring("PLAN_PREPARE_CROP_TILE_S0_".length()));if(seeds(actor.getInventory(),publicCargo(w,city.id())).getOrDefault(crop,-1)<1)throw new IllegalStateException("private-seed-changed");state.adopt(actor.getUuid(),site.id(),site.version(),crop,w.getTime());cancel("resident-chose-preparation-only");
        }catch(RuntimeException rejected){cancel("reply-stale-or-invalid");}
    }
    private static boolean anyHoe(SimpleInventory bag){for(int i=0;i<bag.size();i++){var tool=bag.getStack(i);if(tool.getItem() instanceof HoeItem&&!tool.isEmpty()&&(!tool.isDamageable()||tool.getDamage()<tool.getMaxDamage()))return true;}return false;}
    private static int hoeSlot(SimpleInventory bag){for(int i=0;i<bag.size();i++)if(WoodToolItems.ordinaryHoe(bag.getStack(i)))return i;return -1;}
    private static int tableSlot(SimpleInventory bag){for(int i=0;i<bag.size();i++)if(WoodMaterialItems.plain(bag.getStack(i),Items.CRAFTING_TABLE))return i;return -1;}
    static Integer referenceNeed(SimpleInventory bag,boolean tablePresent,boolean placementAllowed){if(anyHoe(bag))return 0;int sticks=WoodMaterialItems.count(bag,Items.STICK),tables=WoodMaterialItems.count(bag,Items.CRAFTING_TABLE);if(sticks<0||tables<0)return null;return (sticks>=2?2:4)+(!tablePresent&&placementAllowed&&tables<1?4:0);}
    private static ShapedRecipe recipe(ServerWorld w,WoodToolItems.Kind kind){var entry=w.getRecipeManager().get(kind.recipe).orElse(null);return entry!=null&&entry.value() instanceof ShapedRecipe shaped&&shaped.getWidth()==kind.width&&shaped.getHeight()==kind.height?shaped:null;}
    private static boolean barrelPlanReady(ServerWorld w,VillagerEntity actor,CityRegistryState.City city,WoodToolState.UseSite s){
        var mode=dev.zyzy.jev.network.JevServerService.get(w.getServer());
        return mode.remoteRequired()&&mode.remoteMode()&&s!=null&&s.active()&&s.actor().equals(actor.getUuid())&&((dev.zyzy.jev.debug.VillagerDebugAccess)actor).jev$woodToolExecutorAvailable()
                &&w.getGameRules().getBoolean(net.minecraft.world.GameRules.DO_MOB_GRIEFING)&&WoodToolState.tableCurrent(w,city,s)
                &&footAccess(w,actor,city,s.tableFoot(),s.table(),false,false);
    }
    private Map<String,Execution> barrelCandidates(ServerWorld w,CityRegistryState.City city,WoodToolState.UseSite s,WoodToolState.Purpose p){
        var out=new LinkedHashMap<String,Execution>();if(!purposeCurrent(w,actor,city,s,p))return out;var bag=actor.getInventory();
        int barrels=WoodMaterialItems.count(bag,Items.BARREL),slabs=WoodMaterialItems.count(bag,Items.OAK_SLAB),boards=WoodMaterialItems.count(bag,Items.OAK_PLANKS);
        if(barrels<0||slabs<0||boards<0)return out;
        if(barrels==0){
            if(slabs<2)addCraft(w,city,out,Kind.CRAFT_OAK_SLABS,WoodToolItems.Kind.OAK_SLABS,s,p,s.tableFoot());
            else addCraft(w,city,out,Kind.CRAFT_BARREL,WoodToolItems.Kind.BARREL,s,p,s.tableFoot());
        }
        var state=WoodToolState.lookup(w);var r=state==null?null:state.barrelRight(actor.getUuid());
        if(barrels>0&&WoodToolState.barrelPlacementCurrent(w,city,r)&&footAccess(w,actor,city,r.foot(),r.target(),false,true)){
            try{state.checkBarrelPlacement(r,w.getTime());}catch(IllegalArgumentException invalid){return Collections.unmodifiableMap(out);}
            int slot=-1;for(int i=0;i<bag.size();i++)if(WoodMaterialItems.plain(bag.getStack(i),Items.BARREL)){slot=i;break;}
            var view=new LoadedBlockView(w);if(slot>=0)out.put("PLACE_BARREL",new Execution(Kind.PLACE_BARREL,s,p,r.foot(),r.target(),view.getBlockState(r.target()),view.getBlockState(r.target().down()),slot,null,null,WoodToolItems.snapshot(bag)));
        }
        return Collections.unmodifiableMap(out);
    }
    private static WoodToolItems.Plan craft(ServerWorld w,SimpleInventory bag,WoodToolItems.Kind kind){return WoodToolItems.plan(bag,kind,recipe(w,kind),w,w.getRegistryManager());}
    private static boolean near(VillagerEntity actor,BlockPos target){return actor.getPos().squaredDistanceTo(Vec3d.ofCenter(target))<=24*24;}
    private static boolean placementHit(ServerWorld w,VillagerEntity actor,Vec3d eye,BlockPos table){var support=table.down();var view=new LoadedBlockView(w);var aim=Vec3d.ofCenter(support).add(0,.5-1e-4,0);var h=view.raycast(new RaycastContext(eye,aim,RaycastContext.ShapeType.COLLIDER,RaycastContext.FluidHandling.NONE,actor));return view.complete()&&h.getType()==HitResult.Type.BLOCK&&h.getBlockPos().equals(support)&&h.getSide()==Direction.UP;}
    private static boolean footAccess(ServerWorld w,VillagerEntity actor,CityRegistryState.City city,BlockPos foot,BlockPos target,boolean top,boolean placement){if(!near(actor,target)||!WoodMaterialWork.safeWork(w,city,foot)||!CityFoodScope.visible(w,actor,foot)||Vec3d.ofBottomCenter(foot).squaredDistanceTo(Vec3d.ofCenter(target))>9)return false;var eye=Vec3d.ofBottomCenter(foot).add(0,actor.getEyeY()-actor.getY(),0);return (placement?placementHit(w,actor,actor.getEyePos(),target)&&placementHit(w,actor,eye,target):hit(w,actor,actor.getEyePos(),target,top)&&hit(w,actor,eye,target,top))&&preview(w,actor,city,foot)!=null;}
    private static boolean planReady(ServerWorld w,VillagerEntity actor,CityRegistryState.City city,WoodToolState.UseSite s){
        if(!((dev.zyzy.jev.debug.VillagerDebugAccess)actor).jev$woodToolExecutorAvailable()||s==null||!near(actor,s.tile())||!w.getGameRules().getBoolean(net.minecraft.world.GameRules.DO_MOB_GRIEFING)||!WoodToolState.landCurrent(w,city,s)||!footAccess(w,actor,city,s.tileFoot(),s.tile(),true,false))return false;
        if(hoeSlot(actor.getInventory())>=0)return true;
        if(anyHoe(actor.getInventory()))return false; // A real unsupported tool is not a missing tool.
        boolean table=near(actor,s.table())&&WoodToolState.tableCurrent(w,city,s);boolean placement=!table&&near(actor,s.table())&&WoodToolState.placementCurrent(w,city,s);
        return (table||placement)&&footAccess(w,actor,city,s.tableFoot(),s.table(),false,placement)&&recipe(w,WoodToolItems.Kind.STICKS)!=null&&recipe(w,WoodToolItems.Kind.WOODEN_HOE)!=null&&(!placement||recipe(w,WoodToolItems.Kind.CRAFTING_TABLE)!=null);
    }
    private static boolean toolPurchasePlanReady(ServerWorld w,VillagerEntity actor,CityRegistryState.City city,WoodToolState.UseSite s){
        return ((dev.zyzy.jev.debug.VillagerDebugAccess)actor).jev$woodToolExecutorAvailable()&&s!=null&&near(actor,s.tile())&&w.getGameRules().getBoolean(net.minecraft.world.GameRules.DO_MOB_GRIEFING)&&(!anyHoe(actor.getInventory())||hoeSlot(actor.getInventory())>=0)&&WoodToolState.landCurrent(w,city,s)&&footAccess(w,actor,city,s.tileFoot(),s.tile(),true,false);
    }
    private static boolean manufacturePlanReady(ServerWorld w,VillagerEntity actor,CityRegistryState.City city,WoodToolState.UseSite s){
        if(!((dev.zyzy.jev.debug.VillagerDebugAccess)actor).jev$woodToolExecutorAvailable()||s==null||!near(actor,s.table())||!w.getGameRules().getBoolean(net.minecraft.world.GameRules.DO_MOB_GRIEFING))return false;
        boolean table=WoodToolState.tableCurrent(w,city,s);boolean placement=!table&&WoodToolState.placementCurrent(w,city,s);
        return (table||placement)&&footAccess(w,actor,city,s.tableFoot(),s.table(),false,placement)&&recipe(w,WoodToolItems.Kind.STICKS)!=null&&recipe(w,WoodToolItems.Kind.WOODEN_HOE)!=null&&(!placement||recipe(w,WoodToolItems.Kind.CRAFTING_TABLE)!=null);
    }
    private static boolean productionPlanReady(ServerWorld w,VillagerEntity actor,CityRegistryState.City city,WoodToolState.UseSite site,CityRegistryState.CropType crop){
        if(!w.getGameRules().getBoolean(net.minecraft.world.GameRules.DO_MOB_GRIEFING)||!WoodToolState.cropSupported(crop)||!WoodToolState.cropLandCurrent(w,city,site)||!near(actor,site.tile())||!CityFoodScope.visible(w,actor,site.tile().up())||Vec3d.ofBottomCenter(site.tileFoot()).squaredDistanceTo(Vec3d.ofCenter(site.tile().up()))>9||preview(w,actor,city,site.tileFoot())==null)return false;
        var view=new LoadedBlockView(w);var soil=view.getBlockState(site.tile());var above=view.getBlockState(site.tile().up());if(!view.complete())return false;
        var state=WoodToolState.lookup(w);var planted=state==null?null:state.planting(site.id());
        if(planted!=null&&planted.intact()&&!above.isOf(PersonalCropItems.crop(planted.crop())))state.cropLost(site.id());
        if(planted!=null&&planted.intact()&&planted.tick()<=w.getTime()&&planted.actor().equals(actor.getUuid())&&planted.crop()==crop&&above.isOf(PersonalCropItems.crop(crop)))return true;
        return above.isAir()&&seeds(actor.getInventory(),dev.zyzy.jev.city.economy.EmeraldLaborState.publicCargo(w,city.id(),actor.getUuid())).getOrDefault(crop,-1)>0&&(soil.isOf(net.minecraft.block.Blocks.FARMLAND)&&PersonalCropItems.crop(crop).withAge(0).canPlaceAt(w,site.tile().up())&&cropReach(w,actor,city,site,false)||planReady(w,actor,city,site)||toolPurchasePlanReady(w,actor,city,site));
    }
    private static boolean purposeCurrent(ServerWorld w,VillagerEntity actor,CityRegistryState.City city,WoodToolState.UseSite s,WoodToolState.Purpose p){
        if(s==null||p==null||!p.actor().equals(actor.getUuid())||!p.site().equals(s.id())||p.siteVersion()!=s.version()||p.tick()>w.getTime())return false;
        if(p.goal()==WoodToolState.Goal.MAKE_FOR_SALE)return manufacturePlanReady(w,actor,city,s);
        if(p.goal()==WoodToolState.Goal.PREPARE_FARM_BARREL)return barrelPlanReady(w,actor,city,s);
        if(p.goal()==WoodToolState.Goal.PERSONAL_CROP_ONE)return WoodToolState.cropSupported(p.crop())&&WoodToolState.cropLandCurrent(w,city,s);
        return WoodToolState.landCurrent(w,city,s)&&seeds(actor.getInventory(),dev.zyzy.jev.city.economy.EmeraldLaborState.publicCargo(w,city.id(),actor.getUuid())).getOrDefault(p.crop(),-1)>0;
    }
    private static boolean cropReach(ServerWorld w,VillagerEntity actor,CityRegistryState.City city,WoodToolState.UseSite s,boolean harvest){
        if(!WoodMaterialWork.safeWork(w,city,s.tileFoot())||!CityFoodScope.visible(w,actor,s.tileFoot())||preview(w,actor,city,s.tileFoot())==null)return false;
        var eye=Vec3d.ofBottomCenter(s.tileFoot()).add(0,actor.getEyeY()-actor.getY(),0);var target=harvest?s.tile().up():s.tile();
        return Vec3d.ofBottomCenter(s.tileFoot()).squaredDistanceTo(Vec3d.ofCenter(target))<=9&&cropHit(w,actor,actor.getEyePos(),target,harvest)&&cropHit(w,actor,eye,target,harvest);
    }
    private static boolean cropHit(ServerWorld w,VillagerEntity actor,Vec3d eye,BlockPos target,boolean harvest){var view=new LoadedBlockView(w);var h=view.raycast(new RaycastContext(eye,Vec3d.ofCenter(target),harvest?RaycastContext.ShapeType.OUTLINE:RaycastContext.ShapeType.COLLIDER,RaycastContext.FluidHandling.NONE,actor));return view.complete()&&h.getType()==HitResult.Type.BLOCK&&h.getBlockPos().equals(target);}

    private Map<String,Execution> candidates(ServerWorld w,CityRegistryState.City city,WoodToolState.UseSite s,WoodToolState.Purpose p){
        if(p!=null&&p.goal()==WoodToolState.Goal.PREPARE_FARM_BARREL)return barrelCandidates(w,city,s,p);
        var out=new LinkedHashMap<String,Execution>();if(s==null||!purposeCurrent(w,actor,city,s,p))return out;boolean sale=p.goal()==WoodToolState.Goal.MAKE_FOR_SALE;if(!sale&&!near(actor,s.tile()))return out;
        if(p.goal()==WoodToolState.Goal.PERSONAL_CROP_ONE){var v=new LoadedBlockView(w);var crop=v.getBlockState(s.tile().up());var soil=v.getBlockState(s.tile());boolean retry=v.complete()&&harvestReview.available(s,crop,soil,actor.getInventory(),CityRegistryState.lookup(w).knowledgeEpoch(city.id()));for(var kind:List.of(Kind.PLANT_ONE,Kind.HARVEST_ONE)){boolean harvest=kind==Kind.HARVEST_ONE;if((!harvest||retry)&&PersonalCropItems.ready(w,actor,city,s,p,harvest)&&cropReach(w,actor,city,s,harvest))out.put(kind.name(),new Execution(kind,s,p,s.tileFoot(),s.tile().up(),crop,soil,-1,null,null,WoodToolItems.snapshot(actor.getInventory())));}}
        if(!sale&&(!WoodToolState.landCurrent(w,city,s)||seeds(actor.getInventory(),publicCargo(w,city.id())).getOrDefault(p.crop(),-1)<1||!hit(w,actor,actor.getEyePos(),s.tile(),true)))return Collections.unmodifiableMap(out);
        boolean table=near(actor,s.table())&&WoodToolState.tableCurrent(w,city,s)&&footAccess(w,actor,city,s.tableFoot(),s.table(),false,false);boolean placement=!table&&near(actor,s.table())&&WoodToolState.placementCurrent(w,city,s)&&footAccess(w,actor,city,s.tableFoot(),s.table(),false,true);var view=new LoadedBlockView(w);var bag=actor.getInventory();
        if(placement){if((sale||!anyHoe(bag))&&tableSlot(bag)<0)addCraft(w,city,out,Kind.CRAFT_TABLE,WoodToolItems.Kind.CRAFTING_TABLE,s,p,actor.getBlockPos());int slot=tableSlot(bag);if(slot>=0&&footAccess(w,actor,city,s.tableFoot(),s.table(),false,true))out.put("PLACE_TABLE",new Execution(Kind.PLACE_TABLE,s,p,s.tableFoot(),s.table(),view.getBlockState(s.table()),view.getBlockState(s.table().down()),slot,null,null,WoodToolItems.snapshot(bag)));}
        if(table&&footAccess(w,actor,city,s.tableFoot(),s.table(),false,false)){addCraft(w,city,out,Kind.CRAFT_STICKS,WoodToolItems.Kind.STICKS,s,p,s.tableFoot());addCraft(w,city,out,Kind.CRAFT_HOE,WoodToolItems.Kind.WOODEN_HOE,s,p,s.tableFoot());}
        int slot=hoeSlot(bag);if(!sale&&slot>=0&&footAccess(w,actor,city,s.tileFoot(),s.tile(),true,false))out.put("TILL_ONE",new Execution(Kind.TILL_ONE,s,p,s.tileFoot(),s.tile(),view.getBlockState(s.tile()),view.getBlockState(s.tile().down()),slot,null,null,WoodToolItems.snapshot(bag)));
        return Collections.unmodifiableMap(out);
    }
    private void addCraft(ServerWorld w,CityRegistryState.City city,Map<String,Execution> out,Kind kind,WoodToolItems.Kind recipeKind,WoodToolState.UseSite s,WoodToolState.Purpose p,BlockPos foot){var plan=craft(w,actor.getInventory(),recipeKind);if(!plan.ready()||!WoodMaterialWork.safeWork(w,city,foot)||preview(w,actor,city,foot)==null)return;var view=new LoadedBlockView(w);out.put(kind.name(),new Execution(kind,s,p,foot.toImmutable(),s.table(),view.getBlockState(s.table()),view.getBlockState(s.table().down()),-1,plan,recipe(w,recipeKind),plan.before()));}
    private static WoodToolItems.Kind recipeKind(Kind kind){return switch(kind){case CRAFT_TABLE->WoodToolItems.Kind.CRAFTING_TABLE;case CRAFT_STICKS->WoodToolItems.Kind.STICKS;case CRAFT_HOE->WoodToolItems.Kind.WOODEN_HOE;case CRAFT_OAK_SLABS->WoodToolItems.Kind.OAK_SLABS;case CRAFT_BARREL->WoodToolItems.Kind.BARREL;default->null;};}
    private boolean actionCurrent(ServerWorld w,CityRegistryState.City city,Execution c){
        var state=WoodToolState.lookup(w);if(state==null||!state.writable()||!Objects.equals(c.site(),state.forActor(actor.getUuid()))||!Objects.equals(c.purpose(),state.purpose(actor.getUuid()))||!purposeCurrent(w,actor,city,c.site(),c.purpose())||!WoodToolItems.same(actor.getInventory(),c.inventory())||!WoodMaterialWork.safeWork(w,city,c.foot())||!w.getGameRules().getBoolean(net.minecraft.world.GameRules.DO_MOB_GRIEFING))return false;
        var view=new LoadedBlockView(w);if(!view.getBlockState(c.target()).equals(c.state())||!view.getBlockState(c.target().down()).equals(c.support())||!view.complete())return false;
        if(c.purpose().goal()==WoodToolState.Goal.PREPARE_FARM_BARREL){
            if(!Objects.equals(barrelRight,state.barrelRight(actor.getUuid())))return false;
            if(c.kind()==Kind.PLACE_BARREL){
                if(barrelRight==null||!barrelRight.target().equals(c.target())||!barrelRight.foot().equals(c.foot())||!WoodToolState.barrelPlacementCurrent(w,city,barrelRight)
                        ||!WoodMaterialItems.plain(actor.getInventory().getStack(c.slot()),Items.BARREL)||!placementHit(w,actor,Vec3d.ofBottomCenter(c.foot()).add(0,actor.getEyeY()-actor.getY(),0),c.target()))return false;
                try{state.checkBarrelPlacement(barrelRight,w.getTime());return true;}catch(IllegalArgumentException invalid){return false;}
            }
            int barrels=WoodMaterialItems.count(actor.getInventory(),Items.BARREL),slabs=WoodMaterialItems.count(actor.getInventory(),Items.OAK_SLAB);
            if(barrels!=0||slabs<0||c.kind()==Kind.CRAFT_BARREL&&slabs<2||c.kind()==Kind.CRAFT_OAK_SLABS&&slabs>=2)return false;
        }
        if(c.kind()==Kind.PLANT_ONE||c.kind()==Kind.HARVEST_ONE)return PersonalCropItems.ready(w,actor,city,c.site(),c.purpose(),c.kind()==Kind.HARVEST_ONE)&&cropReach(w,actor,city,c.site(),c.kind()==Kind.HARVEST_ONE);
        if(c.kind()==Kind.PLACE_TABLE)return WoodToolState.placementCurrent(w,city,c.site())&&WoodMaterialItems.plain(actor.getInventory().getStack(c.slot()),Items.CRAFTING_TABLE)&&placementHit(w,actor,Vec3d.ofBottomCenter(c.foot()).add(0,actor.getEyeY()-actor.getY(),0),c.target());
        if(c.kind()==Kind.TILL_ONE)return WoodToolItems.ordinaryHoe(actor.getInventory().getStack(c.slot()))&&workHit(w,actor,c.foot(),c.target(),true);
        if(c.kind()==Kind.CRAFT_TABLE){if(c.purpose().goal()!=WoodToolState.Goal.MAKE_FOR_SALE&&anyHoe(actor.getInventory())||!WoodToolState.placementCurrent(w,city,c.site())||tableSlot(actor.getInventory())>=0)return false;}else if(!WoodToolState.tableCurrent(w,city,c.site())||!workHit(w,actor,c.foot(),c.target(),false))return false;
        var kind=recipeKind(c.kind());if(recipe(w,kind)!=c.recipe())return false;var now=craft(w,actor.getInventory(),kind);return now.ready()&&sameImage(now.after(),c.craft().after());
    }
    private static boolean sameImage(List<ItemStack> a,List<ItemStack> b){if(a==null||b==null||a.size()!=b.size())return false;for(int i=0;i<a.size();i++)if(!ItemStack.areEqual(a.get(i),b.get(i)))return false;return true;}
    private void work(ServerWorld w){
        var city=CityRegistryState.lookup(w).residentOwner(actor.getUuid());var c=selected;if(!context()||w.getTime()<tick||w.getTime()>=until||!owns()||!actionCurrent(w,city,c)){cancel("action-or-route-changed-or-expired");return;}
        if(actor.getPos().squaredDistanceTo(Vec3d.ofBottomCenter(c.foot()))>1)return;if(!actor.isOnGround()||actor.isInFluid()){cancel("not-grounded-safe-work");return;}if(arrived<0){arrived=w.getTime();until=arrived+1200;}
        if(c.kind()!=Kind.CRAFT_TABLE&&c.kind()!=Kind.PLANT_ONE&&c.kind()!=Kind.HARVEST_ONE&&(actor.getPos().squaredDistanceTo(Vec3d.ofCenter(c.target()))>9||(c.kind()==Kind.PLACE_TABLE||c.kind()==Kind.PLACE_BARREL?!placementHit(w,actor,actor.getEyePos(),c.target()):!hit(w,actor,actor.getEyePos(),c.target(),c.kind()==Kind.TILL_ONE)))){cancel("actual-target-not-in-reach");return;}
        if(attempted){cancel("already-attempted");return;}attempted=true;String result;
        try{if(c.kind()==Kind.PLANT_ONE||c.kind()==Kind.HARVEST_ONE){boolean harvest=c.kind()==Kind.HARVEST_ONE;if(actor.getPos().squaredDistanceTo(Vec3d.ofCenter(harvest?c.target():c.target().down()))>9||!cropHit(w,actor,actor.getEyePos(),harvest?c.target():c.target().down(),harvest)){cancel("actual-crop-reach-unavailable");return;}var changed=PersonalCropItems.execute(w,actor,c.site(),c.purpose(),harvest,c.inventory(),c.state(),harvestReview,epoch,()->selected==c&&context()&&owns()&&actionCurrent(w,city,c));result=changed.reason();if(changed.completed()){WoodToolState.get(w).cropResult(actor.getUuid(),c.site().id(),w.getTime(),c.kind().name(),changed.items());recorded=true;}}
            else if(c.craft()!=null)result=WoodToolItems.apply(actor.getInventory(),c.craft())?"crafted-one-batch:"+Registries.ITEM.getId(c.craft().output().getItem())+":"+c.craft().output().getCount():"craft-not-applied";
            else if(c.kind()==Kind.PLACE_TABLE){var placed=WoodToolItems.placeTable(w,actor,c.slot(),c.target(),c.state(),c.support(),c.inventory(),()->selected==c&&context()&&owns()&&actionCurrent(w,city,c));result=placed.placed()?"placed-one-table:consumed=1:remaining="+placed.tablesRemaining():"not-placed:"+placed.reason();}
            else if(c.kind()==Kind.PLACE_BARREL){var owner=WoodToolState.lookup(w);var right=barrelRight;long placedTick=w.getTime();owner.checkBarrelPlacement(right,placedTick);
                var placed=WoodToolItems.placeBarrel(w,actor,c.slot(),c.target(),c.state(),c.support(),c.inventory(),()->selected==c&&context()&&owns()&&actionCurrent(w,city,c),()->owner.barrelPlaced(right,placedTick));
                result=placed.placed()?"placed-one-owned-farm-barrel-up:consumed=1:remaining="+placed.remaining():"not-placed:"+placed.reason();}
            else{var tilled=WoodToolItems.till(w,actor,c.slot(),c.target(),c.state(),c.inventory(),()->selected==c&&context()&&owns()&&actionCurrent(w,city,c));result=tilled.tilled()?"tilled-one:damage="+tilled.damageBefore()+"->"+tilled.damageAfter()+":broken="+tilled.broken():"not-tilled:"+tilled.reason();if(tilled.tilled())WoodToolState.get(w).prepared(actor.getUuid());}
        }catch(RuntimeException failed){result="technical-failure-movement-unknown";}recordAction(w,c,result);cancel(result);
    }
    private void recordAction(ServerWorld w,Execution c,String result){if(recorded)return;recorded=true;try{WoodToolState.get(w).actionResult(actor.getUuid(),c.site().id(),w.getTime(),c.kind().name(),result);}catch(RuntimeException unknown){/* Never repeat an actual action to recreate a missing history row. */}}
    private static Path preview(ServerWorld w,VillagerEntity actor,CityRegistryState.City city,BlockPos foot){return ((NavigationPreviewAccess)actor.getNavigation()).jev$withNavigationPreview(()->{var p=actor.getNavigation().findPathTo(foot,0);return legalPath(w,actor,city,foot,p)?p:null;});}
    private boolean legalPath(ServerWorld w,CityRegistryState.City city,BlockPos foot,Path p){return legalPath(w,actor,city,foot,p);}
    private static boolean legalPath(ServerWorld w,VillagerEntity actor,CityRegistryState.City city,BlockPos foot,Path p){if(p==null||p.getLength()<1||p.getLength()>128||!p.reachesTarget()||p.getEnd()==null||!foot.equals(p.getTarget())||!foot.equals(p.getEnd().getBlockPos())||actor.getPos().squaredDistanceTo(Vec3d.ofBottomCenter(foot))>48*48)return false;for(int i=0;i<p.getLength();i++)if(!WoodMaterialState.allowed(w,city,p.getNodePos(i)))return false;return true;}
    private boolean owns(){return active()&&actor.getBrain().getOptionalRegisteredMemory(MemoryModuleType.WALK_TARGET).orElse(null)==walk&&actor.getBrain().getOptionalRegisteredMemory(MemoryModuleType.PATH).orElse(null)==path&&actor.getNavigation().getCurrentPath()==path;}
    public boolean holds(){return active()&&context()&&world.getTime()<until&&owns();}
    public OwnedRouteRecalculation.Permit nativeRecalculation(){if(!holds()||!actionCurrent(world,CityRegistryState.lookup(world).residentOwner(actor.getUuid()),selected))return null;var original=selected;var oldPath=path;var oldWalk=walk;return new OwnedRouteRecalculation.Permit(actor,oldWalk,oldPath,original.foot(),()->selected==original&&path==oldPath&&walk==oldWalk,()->context()&&world.getTime()<until&&actionCurrent(world,CityRegistryState.lookup(world).residentOwner(actor.getUuid()),original),found->legalPath(world,CityRegistryState.lookup(world).residentOwner(actor.getUuid()),original.foot(),found),found->path=found,()->cancel("native-recalculation-unavailable"),recalculation);}
    public void runDoors(){if(holds())doors.attempt(actor,world,walk,path,p->WoodMaterialState.allowed(world,CityRegistryState.lookup(world).residentOwner(actor.getUuid()),p));}
    static Map<String,Object> actionFacts(BlockPos foot,BlockPos target,BlockState state,int slot){return Map.of("foot",WoodToolState.xyz(foot),"target",WoodToolState.xyz(target),"targetState",state.toString(),"slot",slot);}
    private static boolean workHit(ServerWorld w,VillagerEntity actor,BlockPos foot,BlockPos target,boolean top){var pos=Vec3d.ofBottomCenter(foot);return pos.squaredDistanceTo(Vec3d.ofCenter(target))<=9&&hit(w,actor,pos.add(0,actor.getEyeY()-actor.getY(),0),target,top);}
    private static boolean hit(ServerWorld w,VillagerEntity actor,Vec3d from,BlockPos target,boolean top){var view=new LoadedBlockView(w);var hit=view.raycast(new RaycastContext(from,Vec3d.ofCenter(target),RaycastContext.ShapeType.COLLIDER,RaycastContext.FluidHandling.NONE,actor));return view.complete()&&hit.getType()==HitResult.Type.BLOCK&&hit.getBlockPos().equals(target)&&(!top||hit.getSide()==Direction.UP);}
    public void cancel(String reason){if(selected!=null&&!recorded&&world!=null)recordAction(world,selected,reason);if(pending!=null)pending.answer().cancel(false);pending=null;personalReviewPending=false;if(selected!=null){var brain=actor.getBrain();if(reason.equals("water-survival"))NativeWaterSurvival.releaseExact(actor,walk,path);else if(brain.getOptionalRegisteredMemory(MemoryModuleType.WALK_TARGET).orElse(null)==walk){brain.forget(MemoryModuleType.WALK_TARGET);if(actor.getNavigation().getCurrentPath()==path)actor.getNavigation().stop();if(brain.getOptionalRegisteredMemory(MemoryModuleType.PATH).orElse(null)==path)brain.forget(MemoryModuleType.PATH);}}selected=null;path=null;walk=null;executions=Map.of();doors.finish();PENDING.remove(this);image=null;site=null;purpose=null;offered=Map.of();sent=Map.of();marketOffers=List.of();world=null;outcome=reason;}
    private void diagnostic(dev.zyzy.jev.network.JevChoiceAnswer answer){
        try{var row=new LinkedHashMap<String,Object>();row.put("request",pending.id().toString());row.put("actor",actor.getUuid().toString());row.put("captureTick",tick);row.put("observation",sent);row.put("options",offered);row.put("answer",answer);row.put("meaning","Read-only B1 diagnostic; one shared request usage, not a second accounting entry or work permission.");dev.zyzy.jev.JevMinecraft.LOGGER.info("Jev wood tool choice {}",new com.google.gson.GsonBuilder().serializeNulls().create().toJson(row));}catch(RuntimeException unavailable){/* Diagnostics cannot change consent. */}
    }
    public String debug(){return " woodToolPending="+pending()+" woodToolActive="+active()+" woodToolOutcome="+outcome+recalculation.debug("woodTool");}
    static Item seed(CityRegistryState.CropType crop){return switch(crop){case CARROT->Items.CARROT;case POTATO->Items.POTATO;case BEETROOT->Items.BEETROOT_SEEDS;case WHEAT->Items.WHEAT_SEEDS;};}
    private int publicCargo(ServerWorld w,UUID city){return dev.zyzy.jev.city.economy.EmeraldLaborState.publicCargo(w,city,actor.getUuid());}
    static Map<CityRegistryState.CropType,Integer> seeds(SimpleInventory bag){return seeds(bag,0);}
    static Map<CityRegistryState.CropType,Integer> seeds(SimpleInventory bag,int cargo){var out=new LinkedHashMap<CityRegistryState.CropType,Integer>();for(var crop:CityRegistryState.CropType.values()){int count=WoodMaterialItems.count(bag,seed(crop));if(crop==CityRegistryState.CropType.CARROT)count=count<0||cargo<0||count<cargo?-1:count-cargo;out.put(crop,count);}return Collections.unmodifiableMap(out);}
    static Map<String,String> choices(WoodToolState.UseSite site,WoodToolState.Purpose purpose,Map<CityRegistryState.CropType,Integer> seeds){
        var out=new LinkedHashMap<String,String>();out.put("WAIT","No preparation plan or later action is approved.");
        if(purpose!=null)out.put("DROP_USE","Drop your own saved one-tile preparation preference; move no goods or blocks.");
        return Collections.unmodifiableMap(out);
    }
    public static Map<String,Object> marketFacts(ServerWorld w,VillagerEntity actor){var state=WoodToolState.lookup(w);var site=state==null?null:state.forActor(actor.getUuid());var p=state==null?null:state.purpose(actor.getUuid());var cities=CityRegistryState.lookup(w);var city=cities==null?null:cities.residentOwner(actor.getUuid());var out=new LinkedHashMap<>(observation(actor.getUuid(),w.getTime(),((dev.zyzy.jev.debug.VillagerDebugAccess)actor).jev$woodToolFacts(),actor.getInventory(),site,p,state==null?List.of():state.recent(actor.getUuid()),"current-site-qualification-is-separate"));executionFacts(w,actor,city,site,out);return Collections.unmodifiableMap(out);}
    public static boolean procurementReady(ServerWorld w,VillagerEntity actor){var state=WoodToolState.lookup(w);var cities=CityRegistryState.lookup(w);var city=cities==null?null:cities.residentOwner(actor.getUuid());var site=state==null?null:state.forActor(actor.getUuid());var p=state==null?null:state.purpose(actor.getUuid());if(state==null||!state.writable()||site==null||p==null||(p.goal()==WoodToolState.Goal.MAKE_FOR_SALE||p.goal()==WoodToolState.Goal.PREPARE_FARM_BARREL)||!planReady(w,actor,city,site)||!purposeCurrent(w,actor,city,site,p)||anyHoe(actor.getInventory()))return false;boolean table=WoodToolState.tableCurrent(w,city,site);var needed=referenceNeed(actor.getInventory(),table,site.tablePlacementBasis()!=null);int boards=WoodMaterialItems.count(actor.getInventory(),Items.OAK_PLANKS);var cash=dev.zyzy.jev.city.economy.EmeraldAccountService.countEmeralds(actor.getInventory());return needed!=null&&boards>=0&&boards<needed&&cash.known()&&cash.emeraldCount()>=1;}
    public static boolean hoeProcurementReady(ServerWorld w,VillagerEntity actor){var state=WoodToolState.lookup(w);var cities=CityRegistryState.lookup(w);var city=cities==null?null:cities.residentOwner(actor.getUuid());var site=state==null?null:state.forActor(actor.getUuid());var p=state==null?null:state.purpose(actor.getUuid());if(state==null||!state.writable()||p==null||(p.goal()==WoodToolState.Goal.MAKE_FOR_SALE||p.goal()==WoodToolState.Goal.PREPARE_FARM_BARREL)||anyHoe(actor.getInventory())||!toolPurchasePlanReady(w,actor,city,site)||!purposeCurrent(w,actor,city,site,p)||seeds(actor.getInventory(),dev.zyzy.jev.city.economy.EmeraldLaborState.publicCargo(w,city.id(),actor.getUuid())).getOrDefault(p.crop(),-1)<1)return false;var cash=dev.zyzy.jev.city.economy.EmeraldAccountService.countEmeralds(actor.getInventory());return cash.known()&&cash.emeraldCount()>0;}
    private static void executionFacts(ServerWorld w,VillagerEntity actor,CityRegistryState.City city,WoodToolState.UseSite site,Map<String,Object> out){
        boolean executor=((dev.zyzy.jev.debug.VillagerDebugAccess)actor).jev$woodToolExecutorAvailable();Boolean table=null,placement=null;if(site!=null&&near(actor,site.table())){var view=new LoadedBlockView(w);var block=view.getBlockState(site.table());if(view.complete()&&(block.isOf(net.minecraft.block.Blocks.CRAFTING_TABLE)?hit(w,actor,actor.getEyePos(),site.table(),false):block.isAir()&&placementHit(w,actor,actor.getEyePos(),site.table()))){table=WoodToolState.tableCurrent(w,city,site);placement=WoodToolState.placementCurrent(w,city,site);}}
        observedExecutionFacts(actor.getInventory(),site,executor,table,placement,executor&&planReady(w,actor,city,site),executor&&manufacturePlanReady(w,actor,city,site),out);
        if(site!=null&&site.personalCropBasis()!=null){var cropFacts=new LinkedHashMap<String,Object>();cropFacts.put("current",null);cropFacts.put("standing",null);cropFacts.put("meaning","Private crop rights are not consent or future yield; actual planting/harvest require separate choices. Last private reserve choices and ordinary meals remain unchanged.");if(near(actor,site.tile())&&CityFoodScope.visible(w,actor,site.tile().up())){var view=new LoadedBlockView(w);var state=view.getBlockState(site.tile().up());var soil=view.getBlockState(site.tile());if(view.complete()){cropFacts.put("current",observedCropFacts(w.getTime(),state,soil));if(soil.isOf(net.minecraft.block.Blocks.FARMLAND))out.put("materialNeed",Map.of("referencePlanksNeeded",0,"referenceMissingPlanks",0,"meaning","Existing farmland planting and harvesting need no table or hoe; future preparations remain separate choices."));var tools=WoodToolState.lookup(w);var planted=tools==null?null:tools.planting(site.id());if(planted!=null){if(planted.intact()&&!state.isOf(PersonalCropItems.crop(planted.crop())))tools.cropLost(site.id());cropFacts.put("standing",tools.planting(site.id()).facts());}}}out.put("personalCrop",cropFacts);}

    }
    static Map<String,Object> observedCropFacts(long tick,BlockState state,BlockState soil){return Map.of("observedTick",tick,"cropState",state.toString(),"soilState",soil.toString(),"cropBlock",Registries.BLOCK.getId(state.getBlock()).toString(),"soilBlock",Registries.BLOCK.getId(soil.getBlock()).toString(),"mature",state.getBlock() instanceof net.minecraft.block.CropBlock crop&&crop.isMature(state));}
    /** Render already observed facts only; this DTO never opens an action or replaces any native eligibility check. */
    static void observedExecutionFacts(SimpleInventory bag,WoodToolState.UseSite site,Boolean executor,Boolean table,Boolean placement,Boolean route,Boolean manufactureRoute,Map<String,Object> out){out.put("preparationExecutorAvailable",executor);out.put("currentPreparationRoute",route);out.put("currentManufactureRoute",manufactureRoute);var readiness=new LinkedHashMap<String,Object>();readiness.put("preparationRoute",route);readiness.put("saleManufactureRoute",manufactureRoute);out.put("siteReadiness",readiness);out.put("supportedOwnHoe",hoeSlot(bag)>=0);out.put("otherUsableHoeUnsupported",anyHoe(bag)&&hoeSlot(bag)<0);var bench=new LinkedHashMap<String,Object>();bench.put("tablePresent",table);bench.put("placementSiteCurrent",placement);bench.put("placementBasis",site==null?null:site.tablePlacementBasis());out.put("workbench",bench);out.put("materialNeed",materialNeed(bag,site,table));}
    private static Map<String,Object> materialNeed(SimpleInventory bag,WoodToolState.UseSite site,Boolean table){
        var needed=anyHoe(bag)?Integer.valueOf(0):table==null?null:referenceNeed(bag,table,site!=null&&site.tablePlacementBasis()!=null);int boards=WoodMaterialItems.count(bag,Items.OAK_PLANKS);var costs=new LinkedHashMap<String,Object>();costs.put("referencePlanksNeeded",needed);costs.put("referenceMissingPlanks",needed==null||boards<0?null:Integer.valueOf(Math.max(0,needed-boards)));costs.put("meaning","Current supported reference only; held table excludes four boards, held sticks exclude their recipe. Tools are real tools; unsupported tools do not become a purchase need. Future resources/actions are not guaranteed.");return Collections.unmodifiableMap(costs);
    }
    /** This resident's saved preference and pure inventory reference, with no site/world qualification reads. */
    static Map<String,Object> ownPreparation(UUID actor,UUID city,long now,SimpleInventory bag,WoodToolState state){
        var site=state==null?null:state.forActor(actor);var purpose=state==null?null:state.purpose(actor);
        boolean known=state==null||state.writable()&&(site==null||site.actor().equals(actor)&&site.city().equals(city))
                &&(purpose==null||site!=null&&site.active()&&purpose.actor().equals(actor)&&purpose.site().equals(site.id())&&purpose.siteVersion()==site.version()&&purpose.tick()<=now);
        var out=new LinkedHashMap<String,Object>();out.put("known",known);Map<String,Object> ownPurpose=null;if(known&&purpose!=null){ownPurpose=new LinkedHashMap<>(purpose.facts());ownPurpose.put("actor",actor.toString());}out.put("purpose",ownPurpose==null?null:Collections.unmodifiableMap(ownPurpose));
        out.put("materialNeed",known&&purpose!=null&&(purpose.goal()==WoodToolState.Goal.PERSONAL_CROP_ONE||purpose.goal()==WoodToolState.Goal.PREPARE_FARM_BARREL)?null:materialNeed(bag,known?site:null,null));return Collections.unmodifiableMap(out);
    }
    static Map<String,String> marketChoices(Map<String,String> base,boolean publish,List<EmeraldWoodMarket.Offer> offers){return marketChoices(base,publish,offers,List.of());}
    public static Map<String,String> marketChoices(Map<String,String> base,boolean publish,List<EmeraldWoodMarket.Offer> offers,List<Integer> groups){var out=new LinkedHashMap<String,String>(base);if(publish)out.put("PUBLISH_OAK","Voluntarily publish willingness to be asked about your own ordinary oak boards; reveal no stock or price and approve no sale.");for(int damage:groups)out.put("PUBLISH_HOE_"+damage,"Voluntarily publish willingness to be asked about your own ordinary wooden hoes with damage "+damage+"; reveal no stock or price and approve no sale.");for(int i=0;i<Math.min(4,offers.size());i++)for(int q=1;q<=8;q++)out.put("ASK_O"+i+"_"+q,"Request "+q+" of exact public O"+i+"; no purchase or work consent.");return Collections.unmodifiableMap(out);}
    static void barrelFacts(Map<String,Object> out,UUID actor,WoodToolState.Purpose purpose,WoodToolState state){
        var facts=new LinkedHashMap<String,Object>();var right=state==null?null:state.barrelRight(actor);
        facts.put("placementRight",right==null?null:right.facts());facts.put("opening","UP");facts.put("oneBarrelPreference",true);
        facts.put("recipeReference",Map.of("oakSlabs",Map.of("oakPlanksIn",3,"oakSlabsOut",6),"barrel",Map.of("oakPlanksIn",6,"oakSlabsIn",2,"barrelsOut",1)));
        var owned=state==null?List.<WoodToolState.PlacedBarrel>of():state.placedBarrels().stream().filter(b->b.right().actor().equals(actor)).toList();
        facts.put("placedOwned",owned.stream().skip(Math.max(0,owned.size()-4)).map(b->Map.of("right",b.right().facts(),"placedTick",b.tick(),"source","successful-native-own-barrel-place")).toList());facts.put("placedOwnedTotal",owned.size());facts.put("placedOwnedLimit",4);
        facts.put("meaning","Declared rights approve no action. Only actual loaded supported recipes execute. One placed own farm barrel retains ownership after DROP/revoke; later exact same-owner enterprise FOUND and OPEN need separate rights/choices. No private crop conversion.");
        out.put("farmBarrel",Collections.unmodifiableMap(facts));
        if(purpose!=null&&purpose.goal()==WoodToolState.Goal.PREPARE_FARM_BARREL){out.put("role","personal-farm-barrel-preparation");out.put("scope","one-own-farm-barrel-only");out.put("materialNeed",null);}
    }
    static final String BARREL_INSTRUCTIONS=" PREPARE_FARM_BARREL is a distinct preference to prepare one own farm barrel at your existing authorized table, not wooden-hoe sale or private crop preparation. "
            +"It approves no recipe, placement, company, FOUND or OPEN. Independently choose each single CRAFT_OAK_SLABS batch, CRAFT_BARREL or PLACE_BARREL only when actually offered, or WAIT/DROP_USE. "
            +"Existing ordinary slabs/barrels are real private goods, not a reason to recraft them. No seed, tilling or positive cash is required for this purpose. The exact separate barrel target/foot/right is required only for placement; a table-placement basis never permits a barrel. "
            +"Native automatic placement opens this barrel UP and consumes one carried ordinary barrel, creates no money/goods and ends this preference while keeping own barrel ownership. Later another barrel needs another independent preference. Only this own farm barrel may later enter separately authorized same-owner enterprise founding; other land/crops/table rights stay protected.";
    public static Map<String,Object> observation(UUID actor,long tick,Map<String,Object> personalFacts,SimpleInventory bag,WoodToolState.UseSite site,WoodToolState.Purpose purpose,List<WoodToolState.Result> history,String preparationReadiness){
        var out=new LinkedHashMap<String,Object>(personalFacts);boolean forSale=purpose!=null&&purpose.goal()==WoodToolState.Goal.MAKE_FOR_SALE;out.put("role",forSale?"personal-tool-manufacture-for-sale":purpose!=null&&purpose.goal()==WoodToolState.Goal.PERSONAL_CROP_ONE?"personal-one-tile-production":"personal-one-tile-preparation");out.put("actor",actor.toString());out.put("captureTick",tick);out.put("scope",forSale?"manufacture-for-sale-only":purpose!=null&&purpose.goal()==WoodToolState.Goal.PERSONAL_CROP_ONE?"personal-one-crop-tile":"prepare-one-crop-tile-only");out.put("personalNewPlotPlanting",site!=null&&site.personalCropBasis()!=null?"independent-explicit-candidates-only":"not-provided");out.put("futureHarvest",null);if(forSale)out.put("saleManufacture",Map.of("oneHoeRecipe",Map.of("ordinaryOakPlanks",2,"ordinarySticks",2),"meaning","Your manufacture preference is not work/sale consent or guaranteed demand/income. Each recipe/place/publication/quote is a separate choice; your private crop, seeds and positive cash are not prerequisites."));
        out.put("siteAlias",site==null?null:"S0");out.put("site",site==null?null:site.facts());out.put("purpose",purpose==null?null:purpose.facts());out.put("preparationSiteReadiness",preparationReadiness);out.put("preparationExecutorAvailable",null);
        var inventory=new ArrayList<Map<String,Object>>();var tools=new ArrayList<Map<String,Object>>();
        for(int i=0;i<bag.size();i++){var stack=bag.getStack(i);var row=new LinkedHashMap<String,Object>();row.put("slot",i);row.put("item",Registries.ITEM.getId(stack.getItem()).toString());row.put("count",stack.getCount());row.put("components",stack.getComponents().toString());inventory.add(Collections.unmodifiableMap(row));
            if(stack.getItem() instanceof HoeItem){var tool=new LinkedHashMap<String,Object>();tool.put("inventorySlot",i);tool.put("damage",stack.getDamage());tool.put("maxDamage",stack.getMaxDamage());tool.put("usable",!stack.isEmpty()&&(!stack.isDamageable()||stack.getDamage()<stack.getMaxDamage()));tools.add(Collections.unmodifiableMap(tool));}}
        out.put("ownInventory",List.copyOf(inventory));out.put("ownHoes",List.copyOf(tools));out.put("ownHoesEncoding","Each inventorySlot references the complete ownInventory row including original slot,item,count,components; damage/maxDamage/usable are additional values, not missing inventory facts.");boolean usable=tools.stream().anyMatch(t->Boolean.TRUE.equals(t.get("usable")));out.put("hasUsableHoe",usable);
        var materials=new LinkedHashMap<String,Object>();for(var item:List.of(Items.OAK_LOG,Items.OAK_SAPLING,Items.OAK_PLANKS,Items.STICK,Items.CRAFTING_TABLE)){int n=WoodMaterialItems.count(bag,item);materials.put(Registries.ITEM.getId(item).getPath(),n<0?null:n);}out.put("ownMaterials",materials);
        int cargo=personalFacts.get("publicCargo") instanceof Number n?n.intValue():0;var seedFacts=new LinkedHashMap<String,Object>();seeds(bag,cargo).forEach((crop,n)->seedFacts.put(crop.id(),n<0?null:n));out.put("ownPlantingItems",seedFacts);
        out.put("stageConditions",Map.of("planningNeedsMoney",false,"planningNeedsMissingHoe",false,"sellerNeedsOwnCropPlan",false,"procurementNeedsRealMoney",true,"craftingNeedsPositiveBalance",false,"manufactureOrTillNeedsMissingHoe",false));
        observedExecutionFacts(bag,site,null,null,null,null,null,out);
        out.put("capacity",Map.of("actualSlots",bag.size(),"emptySlots",inventory.stream().filter(r->((Integer)r.get("count"))==0).count(),"meaning","Actual own slots/components. No B2 transfer or B3 recipe capacity is promised."));
        out.put("laterActions",Map.of("publicSupply","optional-publication-only","trade","independent-local-quote-and-accept-required","craft","only-current-explicit-candidates","till","one-original-tile-separate-permission"));out.put("recentOwnResults",history.stream().skip(Math.max(0,history.size()-4)).map(WoodToolState.Result::facts).toList());return Collections.unmodifiableMap(out);
    }
    public static final String INSTRUCTIONS="Decide independently among only the actual offered choices. PLAN_MAKE_FOR_SALE is your optional manufacture intention at the exact authorized table, with no crop purpose, land, seed or positive-cash prerequisite. Each recipe is a separate choice. siteReadiness reports preparationRoute and saleManufactureRoute separately; preparationSiteReadiness only concerns preparation, never sale manufacture. Unknown routes stay null and neither observed route approves an action. PUBLISH_HOE_d only advertises the exact ordinary wooden-hoe damage group you own. Quantity, price and buyer ACCEPT are separate; no COUNTER exists. Bought tools need no boards, table or leftover cash for later independent legal TILL; planting requires another private crop choice, rights and real seeds. PUBLISH_OAK voluntarily advertises willingness to be asked about your own ordinary boards; it publishes neither stock nor price and approves no sale. ASK requests the exact public seller, not a purchase. Seller LOT, quote permission/whole-batch price and buyer ACCEPT each require separate decisions. Seller supply requires no crop plan, seeds, table/land rights, missing hoe or positive cash. Administrator site rights never mean you wanted or approved work. FEED_SELF alone is not a need for a hoe. PLAN_PREPARE_CROP_TILE independently chooses one specific authorized tile and actual planting item only when its real preparation executor is available; planning needs neither money nor a missing hoe. Existing usable hoes of any material are real tools. Consider your own actual health, hunger, food plan, seeds, complete inventory and current observed rights. Procurement needs your own concrete active plan, actual material gap and real personal money; nobody else's wallet, goals or private history is provided. Each offered CRAFT_TABLE, PLACE_TABLE, CRAFT_STICKS, CRAFT_HOE or TILL_ONE is one separate current action, never permission to run the next step. CRAFT_TABLE uses an actual portable 2x2 recipe; PLACE_TABLE needs its own exact placement and subsequent-use rights, actual carried table, safe support and real native placement. Stick/hoe recipes need the actual authorized existing table. TILL_ONE prepares only the original one soil tile with a real supported wooden hoe and damage. Other usable tools remain real tools even when this executor does not support using them; that is not a material shortage. Free manufacture/place/use requires neither positive cash nor a still-missing hoe. Old preparation plans only prepare one tile. With an explicit personalCropBasis, PLAN_PERSONAL_CROP_ONE selects a private carrot or potato preference. Every PLANT_ONE separately consumes one actual private planting item; HARVEST_ONE separately takes all actual mature loot into your own bag and removes the crop, with no automatic replant. Another PLANT_ONE or WAIT decides later use of your seeds. Public cargo is never your seed. Growing crops need no active route or repeated requests. Rights and DROP never make private crops public. Future harvest, timing and income remain unknown/null. Your ordinary meals and last private reserve choices continue. Each later action requires another independent choice. WAIT and ordinary food/survival/work remain valid. Components and unknown facts must not be treated as default materials or zero.";
}
