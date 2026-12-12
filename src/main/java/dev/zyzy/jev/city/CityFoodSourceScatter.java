package dev.zyzy.jev.city;

import dev.zyzy.jev.city.durability.*;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.BarrelBlockEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;

import java.lang.ref.WeakReference;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Supplier;

/** Same-map whole native break owner. Facts and permission survive separately;
 * no replay path creates an entity or restores Item from the journal. */
public final class CityFoodSourceScatter {
    private final CityFoodTransactionService service;
    private final LinkedHashMap<UUID,Run> runs=new LinkedHashMap<>();
    private volatile List<Run> published=List.of();
    private final Map<UUID,WeakReference<ItemEntity>> exposed=new ConcurrentHashMap<>();
    private static final ThreadLocal<Frame> NATIVE=new ThreadLocal<>();
    private volatile Run active;
    private int captureAfter;
    CityFoodSourceScatter(CityFoodTransactionService service){this.service=service;}
    public static void started(MinecraftServer server){
        if(!server.isOnThread())throw invalid("server-thread-required");
        if(!Boolean.getBoolean("jev.dev.foodSourceScatter.freezeOnStart")||!"1".equals(System.getenv("JEV_FOOD_TRANSACTIONS")))return;
        var map=server.getSavePath(WorldSavePath.ROOT).toAbsolutePath().normalize().getFileName().toString();
        if(!map.startsWith("FoodTransaction-")||map.length()=="FoodTransaction-".length()||CityFoodTransactionService.get(server)==null)throw invalid("freeze-test-map-required");
        server.getTickManager().setFrozen(true);dev.zyzy.jev.JevMinecraft.LOGGER.info("FOOD_SOURCE_SCATTER_FIXTURE_START_FROZEN");
    }
    private static final class Run {
        final UUID operation;
        final FoodEndpointSaveWitness.Route sourceRoute;
        final List<FoodEndpointSaveWitness.Route> allRoutes;
        final Map<UUID,WeakReference<ItemEntity>> items=new LinkedHashMap<>();
        final Map<UUID,FoodScatterGroupProjection.Member> members=new LinkedHashMap<>();
        final Map<UUID,FoodEndpointSaveWitness.Candidate> proofs=new LinkedHashMap<>();
        final Map<FoodEndpointSaveWitness.Route,UUID> childWatches=new LinkedHashMap<>();
        final Map<FoodEndpointSaveWitness.Route,UUID> cancelWatches=new LinkedHashMap<>();
        final Map<FoodEndpointSaveWitness.Route,FoodSourceScatterRecords.Capture> cancelIntents=new LinkedHashMap<>();
        final Map<FoodEndpointSaveWitness.Route,CompletableFuture<List<FoodScatterSaveEvidence.FenceCut>>> cancelFences=new LinkedHashMap<>();
        final Map<FoodEndpointSaveWitness.Route,CompletableFuture<FoodScatterSaveEvidence.FenceCut>> sealRouteFences=new LinkedHashMap<>();
        final Map<FoodScatterSaveEvidence.CaptureKey,FoodSourceScatterRecords.Capture> intents=new LinkedHashMap<>();
        FoodTransactionWal.Reservation reservation;
        volatile FoodScatterAdmissionScope scope;
        ServerWorld world;
        BarrelBlockEntity barrel;
        FoodInventoryGuard.Lease lease;
        FoodEndpointReceipt original,baseline;
        FoodEndpointBirth birth;
        FoodInventoryImage before;
        FoodScatterLootPreflight.Audit loot;
        FoodEndpointAnchorRecord baselineRecord;
        FoodSourceScatterPlan plan;
        FoodSourceScatterRecords.Reconcile reconcile;
        FoodScatterObservation observation;
        final ArrayList<UUID> incarnations=new ArrayList<>();
        final ArrayList<FoodSourceScatterPlan.BlockLoot> lootFacts=new ArrayList<>();
        List<FoodSourceScatterRecords.Part> parts=List.of();int partCursor;
        FoodScatterSaveEvidence.PositiveCapture baselineProof;
        FoodScatterSaveEvidence.FenceCut baselineFence;
        List<FoodScatterSaveEvidence.FenceCut> nativeInitial=List.of();
        CompletableFuture<List<FoodScatterSaveEvidence.FenceCut>> fence;
        CompletableFuture<FoodScatterRecoveryReads.Result> reads;
        CompletableFuture<FoodScatterRecoveryReads.Result> readVerified;
        FoodScatterRecoveryReads.ReadCycle readCycle;
        FoodScatterRecoveryReads.Result readResult;
        FoodScatterRetainedSourceAuthority.Current retainedCurrent;
        UUID sourceWatch;
        FoodEndpointSaveWitness.Candidate sourceProof;
        OrderedSaveAdmission.Capture sourceCapture;
        FoodSourceScatterRecords.Capture sourceIntent;
        FoodScatterSaveEvidence.PositiveCapture currentSourceProof;
        FoodScatterSaveEvidence.FenceCut currentSourceFence;
        String verifiedChildRoot;
        long verifiedOwnerOpen;
        Map<FoodEndpointSaveWitness.Route,Long> sourcePrefixCuts=Map.of();
        Map<FoodEndpointSaveWitness.Route,Long> mutationCuts=Map.of();
        Map<FoodEndpointSaveWitness.Route,Long> sealCuts=Map.of();
        String stage="WAIT_INITIAL_FENCE";
        boolean nativeStarted,nativeCompleted,recovery,recoveryResolved,finished,childrenCovered,cancelApplied,bootVerification,bootVerified,bootReadReady;
        long nextSaveTick,tick;
        long sourceClosingCut=Long.MAX_VALUE;
        Run(UUID operation,FoodEndpointSaveWitness.Route sourceRoute,List<FoodEndpointSaveWitness.Route> allRoutes){this.operation=operation;this.sourceRoute=sourceRoute;this.allRoutes=List.copyOf(allRoutes);}
    }
    private static final class Frame {
        final CityFoodSourceScatter owner;final Run run;
        final ArrayList<FoodScatterObservation.Split> splits=new ArrayList<>();
        int nextSlot,slot=-1;FoodInventoryImage splitBefore,splitAfter,splitStack;
        boolean inventoryCalled;
        Frame(CityFoodSourceScatter owner,Run run){this.owner=owner;this.run=run;}
    }
    public Object request(ServerWorld world,BarrelBlockEntity barrel){
        requireThread();service.scatterRequireIdle();
        if(world!=service.scatterServer().getOverworld()||world.getBlockEntity(barrel.getPos())!=barrel||barrel.isRemoved()||barrel.getLootTable()!=null)throw invalid("source-live-overworld-barrel-required");
        var state=state(barrel);var current=index();var head=state.receipt();
        if(!state.writable()||head==null||state.birth()==null||!head.identity().equals(state.birth().identity())||!head.journalId().equals(current.journalId()))throw invalid("source-born-current-required");
        var known=current.endpoint(head.identity().endpointId());var born=current.birth(head.identity().endpointId());
        if(known==null||!known.historical()||known.activeTransaction()!=null||!known.receipt().equals(head)||born==null||!born.birth().equals(state.birth())||current.scatterActive(head.identity().endpointId())||current.activeCount()!=0)throw invalid("source-free-sealed-required");
        if(!FoodInventoryGuard.operationAllowed(barrel))throw invalid("source-busy");
        if(current.scatters().size()>=FoodTransactionJournalIndex.MAX_SCATTER_PLANS)throw invalid("plan-capacity");
        var route=sourceRoute(world,barrel.getPos());var positions=new ArrayList<FoodEndpointSaveWitness.Route>();positions.add(route);
        // Native offsets stay within the source block. Neighbour routes are
        // conservatively scoped before any actual candidate is exposed.
        for(int x=route.chunkX()-1;x<=route.chunkX()+1;x++)for(int z=route.chunkZ()-1;z<=route.chunkZ()+1;z++)positions.add(new FoodEndpointSaveWitness.Route(route.dimension(),"entities",x,z));
        var run=new Run(UUID.randomUUID(),route,positions);run.world=world;run.barrel=barrel;run.original=head;run.birth=state.birth();run.before=FoodInventoryImage.capture(barrel,world.getRegistryManager());run.loot=FoodScatterLootPreflight.audit(world,barrel.getPos());
        run.reservation=service.scatterWal().reserve(run.operation);
        try{run.lease=FoodInventoryGuard.acquire(service.scatterOwner(),run.operation,barrel);run.scope=new FoodScatterAdmissionScope(run.operation,admission().status().session(),Set.copyOf(positions),service.scatterLifetime());runs.put(run.operation,run);active=run;publish();
            run.fence=cut(run,positions,true,false);publishPolicy(run);run.scope.attachInitialFence(run.fence);run.scope.refresh();
        }catch(RuntimeException bad){if(run.lease!=null)run.lease.close();if(run.reservation!=null)service.scatterWal().releaseReservation(run.reservation);runs.remove(run.operation);active=null;publish();throw bad;}
        service.scatterCheckpoint("SCATTER_BEFORE_BASELINE");return Map.of("operation",run.operation,"state","PENDING","nativeExecuted",false,"durableSealed",false,"apiRequests",0);
    }
    public static void beforeItemExposure(ServerWorld world,ItemEntity item){
        var s=itemState(item);if(s.applicationActive())return;
        var service=CityFoodTransactionService.get(world.getServer());
        if(service!=null)service.sourceScatterOwner().observe(world,item);
        if(s.hasEvidence())s.bindStack(item.getStack());
    }
    private void observe(ServerWorld world,ItemEntity item){
        var state=itemState(item);var current=index();if(current==null)current=service.scatterLoadedIndex();var child=current==null?null:current.scatterChild(item.getUuid());
        if(child!=null){state.hold(child.operationId());exposed.put(item.getUuid(),new WeakReference<>(item));}
        else if(state.hasEvidence()){if(state.origin()!=null)state.hold(state.origin().scatterOperation());exposed.put(item.getUuid(),new WeakReference<>(item));}
    }
    public static boolean isItemHeld(ItemEntity item){var s=itemState(item);return !s.applicationActive()&&s.hasEvidence();}
    public static boolean beforeItemMutation(ItemEntity item,String action){
        var s=itemState(item);if(s.applicationActive())return true;
        return !s.hasEvidence();
    }
    public static void captureInventory(World world,BlockPos pos,Inventory inventory,Runnable vanilla){
        var frame=NATIVE.get();if(frame==null){vanilla.run();return;}
        var run=frame.run;if(world!=run.world||inventory!=run.barrel||!pos.equals(run.barrel.getPos())||frame.inventoryCalled)throw invalid("native-inventory-scope");
        frame.inventoryCalled=true;vanilla.run();
        run.observation=FoodScatterObservation.create(run.operation,run.sourceRoute.dimension(),pos.getX(),pos.getY(),pos.getZ(),run.world.getTime(),run.before,FoodInventoryImage.capture(inventory,run.world.getRegistryManager()),run.baseline,frame.splits);
    }
    public static void slot(Runnable vanilla){var frame=NATIVE.get();if(frame==null){vanilla.run();return;}frame.slot=frame.nextSlot++;try{vanilla.run();}finally{frame.slot=-1;}}
    public static ItemStack split(ItemStack source,int requested,Supplier<ItemStack> vanilla){
        var frame=NATIVE.get();if(frame==null)return vanilla.get();
        if(frame.slot<0||frame.slot>=27||frame.splitStack!=null)throw invalid("native-split-order");
        frame.splitBefore=single(source,frame.run.world);var result=vanilla.get();frame.splitAfter=single(source,frame.run.world);frame.splitStack=single(result,frame.run.world);return result;
    }
    public static boolean spawnInventory(World world,Entity entity,Supplier<Boolean> vanilla){
        var frame=NATIVE.get();if(frame==null)return vanilla.get();
        if(world!=frame.run.world||!(entity instanceof ItemEntity item)||frame.splitStack==null||frame.splits.size()>=270||!same(frame.splitStack,single(item.getStack(),frame.run.world)))throw invalid("native-inventory-child");
        int ordinal=frame.splits.size()+1;UUID incarnation=UUID.randomUUID();var route=itemRoute(frame.run.world,item);frame.owner.installCandidate(frame.run,item,FoodScatterItemOrigin.Role.INVENTORY_SPLIT,ordinal,incarnation,frame.splitStack,route);
        boolean[] result={false};itemState(item).withMutation(frame.run.operation,()->result[0]=vanilla.get());boolean spawned=result[0];
        frame.splits.add(new FoodScatterObservation.Split(ordinal,frame.slot,frame.splitBefore,frame.splitAfter,frame.splitStack,item.getUuid(),item.getX(),item.getY(),item.getZ(),route,true,spawned));frame.run.incarnations.add(incarnation);frame.splitBefore=null;frame.splitAfter=null;frame.splitStack=null;
        if(spawned&&frame.owner.captureAfter==ordinal)FoodEndpointSaveRequests.requestResidentChunk(frame.run.world,new ChunkPos(route.chunkX(),route.chunkZ()));return spawned;
    }
    public static boolean spawnBlockLoot(World world,Entity entity,Supplier<Boolean> vanilla){
        var frame=NATIVE.get();if(frame==null)return vanilla.get();
        var run=frame.run;if(world!=run.world||!(entity instanceof ItemEntity item)||run.lootFacts.size()>=run.loot.maxBlockLoot())throw invalid("native-block-loot-bound");
        var image=single(item.getStack(),run.world);run.loot.requireActual(image);int ordinal=271+run.lootFacts.size();UUID incarnation=UUID.randomUUID();var route=itemRoute(run.world,item);
        frame.owner.installCandidate(run,item,FoodScatterItemOrigin.Role.BLOCK_LOOT,ordinal,incarnation,image,route);boolean[] result={false};itemState(item).withMutation(run.operation,()->result[0]=vanilla.get());boolean spawned=result[0];
        run.lootFacts.add(new FoodSourceScatterPlan.BlockLoot(ordinal,item.getUuid(),incarnation,image,item.getX(),item.getY(),item.getZ(),route,true,spawned));return spawned;
    }
    private void installCandidate(Run run,ItemEntity item,FoodScatterItemOrigin.Role role,int ordinal,UUID incarnation,FoodInventoryImage image,FoodEndpointSaveWitness.Route route){
        if(!run.allRoutes.contains(route)||run.items.containsKey(item.getUuid())||itemState(item).hasEvidence())throw invalid("candidate-scope-or-uuid");
        var origin=FoodScatterItemOrigin.provisional(index().journalId(),run.operation,run.baseline.identity(),run.baseline.headHash(),role,ordinal,item.getUuid(),incarnation,route,image.digest());
        itemState(item).installProvisional(origin);itemState(item).bindStack(item.getStack());run.items.put(item.getUuid(),new WeakReference<>(item));run.members.put(item.getUuid(),new FoodScatterGroupProjection.Member(origin,image));exposed.put(item.getUuid(),new WeakReference<>(item));
        publish();witness().setScatterScope(aggregateScope());publishPolicy(run);
    }
    boolean active(){return active!=null;}
    boolean onlyBootReproofPending(){return active!=null&&active.bootVerification&&!active.bootVerified
            &&active.stage.equals("BOOT_WAIT_INITIAL");}
    /** Existing forced finance/registration gets the source first. Parent reads
     * and WAL reservation must not overtake that exact earlier obligation. */
    boolean waitingForPriorOwner(){
        var run=active;
        if(run==null||!run.bootVerification||run.bootVerified||!run.stage.equals("BOOT_WAIT_INITIAL")
                ||run.reservation!=null||run.lease!=null||run.reads!=null||run.readCycle!=null
                ||run.reconcile==null||run.reconcile.disposition()!=FoodSourceScatterRecords.SourceDisposition.RETAIN)return false;
        if(FoodScatterRetainedSourceAuthority.priorOwnerPending(index(),run.operation))return true;
        return service.scatterSourceRegistrationPending(run.baseline.identity().endpointId())
                &&!FoodScatterRetainedSourceAuthority.resolve(index(),run.operation).historical();
    }
    void installRecovery(){
        requireThread();for(var scatter:index().scatters().values()){
            var plan=scatter.plan();var routes=new LinkedHashSet<FoodEndpointSaveWitness.Route>();routes.add(plan.sourceRoute());for(var c:plan.children())routes.add(c.route());
            var run=new Run(plan.operationId(),plan.sourceRoute(),List.copyOf(routes));run.plan=plan;run.birth=plan.sourceBirth();run.original=plan.sourceBefore();run.baseline=plan.sourceBefore();run.before=plan.sourceBeforeImage();run.reconcile=scatter.reconcile();run.recovery=true;run.finished=!scatter.active();run.stage=run.finished?"SEALED":"RECOVERY_WAIT_INITIAL";
            if(run.finished){run.bootVerification=true;run.stage="BOOT_WAIT_INITIAL";}
            run.world=world(plan.sourceRoute().dimension());for(var c:plan.children())run.members.put(c.childUuid(),new FoodScatterGroupProjection.Member(c.provisionalOrigin(),c.finalOrigin(),c.finalReceipt(),c.image()));runs.put(run.operation,run);
            if(scatter.active()){if(active!=null)throw invalid("multiple-active-owners");active=run;}
        }if(active==null)active=runs.values().stream().filter(r->r.bootVerification&&!r.bootVerified).findFirst().orElse(null);publish();witness().setScatterScope(aggregateScope());
    }
    void openRecovery(){
        requireThread();for(var run:runs.values()){
            run.scope=new FoodScatterAdmissionScope(run.operation,admission().status().session(),Set.copyOf(run.allRoutes),service.scatterLifetime());run.fence=cut(run,run.allRoutes,true,false);publishPolicy(run);run.scope.attachInitialFence(run.fence);run.scope.refresh();
        }
        publish();
    }
    boolean requiresAdmission(String dimension,String type,int x,int z,NbtCompound raw){return published.stream().anyMatch(r->r.allRoutes.contains(new FoodEndpointSaveWitness.Route(dimension,type,x,z)));}
    CompletionStage<OrderedSaveAdmission.Permit> authorize(OrderedSaveAdmission.Capture c,long capturedForcedSequence){
        var route=route(c);var selected=active;if(selected!=null&&selected.allRoutes.contains(route)&&selected.scope!=null)return selected.scope.authorize(c,capturedForcedSequence);
        for(var run:published)if(run.allRoutes.contains(route)&&run.scope!=null)return run.scope.authorize(c,capturedForcedSequence);return null;
    }
    private FoodScatterGroupProjection.Scope aggregateScope(){
        var members=new LinkedHashMap<UUID,FoodScatterGroupProjection.Member>();for(var run:published)members.putAll(run.members);return new FoodScatterGroupProjection.Scope(members.values());
    }
    FoodScatterGroupProjection.Scope registeredScope(){return aggregateScope();}
    boolean childParentVerified(UUID child){
        var ref=index().scatterChild(child);if(ref==null)return false;var run=runs.get(ref.operationId());
        return run!=null&&run.finished&&(!run.bootVerification||run.bootVerified)&&run.currentSourceProof!=null
                &&run.verifiedOwnerOpen==index().ownerOpenSequence()&&run.currentSourceProof.capture().forcedJournalSequence()>=index().ownerOpenSequence();
    }
    private void publish(){published=List.copyOf(runs.values());refreshClosedAuthorities();}
    void refreshClosedAuthorities(){refreshClosedAuthorities(true);}
    void refreshClosedAuthorities(boolean refresh){if(index()==null)return;for(var run:published)if(run.finished&&run.scope!=null)publishPolicy(run,refresh);}
    /** The validator closes immutable protocol facts. Only permission metadata
     * and exact captured bytes are read on an asynchronous save thread. */
    private void publishPolicy(Run run){
        publishPolicy(run,true);
    }
    private void publishPolicy(Run run,boolean refresh){
        if(run.scope==null)return;
        var scope=aggregateScope();var plan=run.plan;var baseline=run.baseline;var original=run.original;var before=run.before;var reconcile=run.reconcile;
        var source=run.sourceRoute;var nativeStarted=run.nativeStarted;var complete=run.finished&&(!run.bootVerification||run.bootVerified);var childrenCovered=run.childrenCovered;var recovery=run.recovery;var recoveryResolved=run.recoveryResolved;var cancelApplied=run.cancelApplied;var birth=run.birth;var operation=run.operation;var bootVerification=run.bootVerification&&!run.bootVerified;
        var recoveryDrainReady=recovery&&recoveryResolved&&reconcile!=null&&nativeStarted&&run.readVerified!=null&&run.readVerified.isDone()&&!run.readVerified.isCompletedExceptionally();
        var sourcePrefixCuts=Map.copyOf(run.sourcePrefixCuts);var mutationCuts=Map.copyOf(run.mutationCuts);var intents=Map.copyOf(run.intents);var sourceClosingCut=run.sourceClosingCut;var sealCuts=Map.copyOf(run.sealCuts);
        var sourceId=(baseline!=null?baseline:original).identity().endpointId();long sequence=index().sequence();
        // The original plan remains provenance. A transferred child is an
        // absence plus its recipient's current obligation, never a requirement
        // to resurrect the original FINAL item. Freeze this with the same
        // policy revision as all ordinary financial heads.
        var forced=index();var latest=FoodScatterChildAuthorityProjection.freeze(forced);var targetPreflight=service.scatterTargetPreflight(forced);
        var sourcePreflight=service.scatterSourcePreflight(forced);
        if(sourcePreflight!=null&&!sourcePreflight.scatterOperation().equals(operation))sourcePreflight=null;
        var ownSourcePreflight=sourcePreflight;
        var retainedCurrent=run.retainedCurrent;
        var priorSource=bootVerification&&run.stage.equals("BOOT_WAIT_INITIAL")&&waitingForPriorOwner();
        var ownForced=forced.scatter(operation)!=null;var ownFinished=run.finished;
        var ownPlanRoutes=new HashSet<FoodEndpointSaveWitness.Route>();
        if(ownForced){ownPlanRoutes.add(source);plan.children().forEach(child->ownPlanRoutes.add(child.route()));}
        var delegatedRoutes=Set.copyOf(ownPlanRoutes);
        var expectedLive=plan==null?List.<FoodSourceScatterPlan.Child>of():retainedChildren(run);
        var latestOwn=latest.operation(operation);
        var transferredOwn=ownFinished&&latestOwn!=null&&(!latestOwn.targets().isEmpty()
                ||plan.children().stream().anyMatch(c->{var pickup=forced.latestChildPickup(c.childUuid());
                    return pickup!=null&&pickup.death()!=null&&pickup.death().seal()!=null;}));
        var others=priorSource?service.scatterSourcePriorValidator(scope,sourceId):
                service.scatterOtherValidator(scope,ownSourcePreflight!=null?sourceId:
                complete&&reconcile!=null&&reconcile.disposition()==FoodSourceScatterRecords.SourceDisposition.RETAIN?null:sourceId);
        run.scope.publishPolicy(new FoodScatterAdmissionScope.Policy(plan==null?0:plan.requiredWalSequence(),childrenCovered,(c,key,boundary)->{
            var actual=FoodEndpointSnapshot.capture(c.owner().dimension(),c.owner().storageType(),c.chunk().x(),c.chunk().z(),c.payload(),c.kind()==OrderedSaveAdmission.Kind.DELETION,scope);
            if(ownSourcePreflight!=null&&route(c).equals(source)
                    &&ownSourcePreflight.validate(forced,actual,key)==FoodScatterSourceBaselinePreflight.Match.WAIT)return FoodScatterAdmissionScope.Decision.waitForProof();
            boolean baselineForced=targetPreflight!=null&&forced.endpoint(targetPreflight.heldBefore().identity().endpointId()).receipt().equals(targetPreflight.forcedBaseline().receipt());
            if(baselineForced&&route(c).equals(targetPreflight.route())&&actual.endpoints().stream().anyMatch(e->e.receipt().equals(targetPreflight.heldBefore()))&&key.captureSequence()>targetPreflight.installCuts().get(route(c)))return FoodScatterAdmissionScope.Decision.waitForProof();
            others.accept(c);
            // The changing own leg is checked below. Every other operation
            // retains its latest authority, including terminal whole-tree
            // absence and a recipient that has subsequently consumed or died.
            if(baselineForced&&ownForced&&forced.scatter(operation).seal()!=null)latest.requirePreflightRoute(forced,route(c),actual,key,targetPreflight);
            else {
                if(ownForced&&delegatedRoutes.contains(route(c)))latest.requireForeignScatterRoute(forced,route(c),actual,operation);
                else latest.requireSealedRoute(forced,route(c),actual);
                if(ownFinished)latest.requireSealedRoute(forced,route(c),actual);
            }
            boolean prefix=c.sequence()<=boundary.initialCuts().getOrDefault(route(c),0L);
            if(!complete&&c.sequence()>sealCuts.getOrDefault(route(c),Long.MAX_VALUE))return FoodScatterAdmissionScope.Decision.waitForProof();
            if(complete&&route(c).equals(source)){
                if((reconcile==null||reconcile.disposition()!=FoodSourceScatterRecords.SourceDisposition.RETAIN)&&(actual.endpoints().stream().anyMatch(e->e.receipt().identity().endpointId().equals(sourceId))||actual.births().stream().anyMatch(e->e.birth().identity().endpointId().equals(sourceId))||actual.cancellations().stream().anyMatch(e->e.cancellation().identity().endpointId().equals(sourceId))))throw invalid("sealed-old-source-reappeared");
                return new FoodScatterAdmissionScope.Decision(prefix?FoodScatterAdmissionScope.Mode.PREFIX:FoodScatterAdmissionScope.Mode.FINAL,sequence);
            }
            if(route(c).equals(source)){
                if(c.sequence()>sourceClosingCut)return FoodScatterAdmissionScope.Decision.waitForProof();
                var endpoint=actual.endpoints().stream().filter(e->e.receipt().identity().endpointId().equals(sourceId)).findFirst().orElse(null);
                if(bootVerification&&reconcile!=null&&reconcile.disposition()==FoodSourceScatterRecords.SourceDisposition.RETAIN){
                    // Prior finance/registration has already passed the ordinary
                    // full raw validator above. This only drains its traffic;
                    // it never contributes a parent source save proof.
                    if(priorSource)return new FoodScatterAdmissionScope.Decision(prefix?FoodScatterAdmissionScope.Mode.PREFIX:FoodScatterAdmissionScope.Mode.FINAL,sequence);
                    if(endpoint==null)throw invalid("boot-retained-current-source-required");
                    var selected=FoodScatterRetainedSourceAuthority.requireCurrent(forced,operation,endpoint.receipt(),endpoint.image(),birth);
                    selected.requireActualRaw(source,actual);
                    if(retainedCurrent!=null){retainedCurrent.requireStillCurrent(forced);retainedCurrent.requireActualRaw(source,actual);}
                    if(prefix)return new FoodScatterAdmissionScope.Decision(FoodScatterAdmissionScope.Mode.PREFIX,sequence);
                    var intent=intents.get(key);return intent!=null&&childrenCovered?new FoodScatterAdmissionScope.Decision(FoodScatterAdmissionScope.Mode.SOURCE,intent.requiredWalSequence()):FoodScatterAdmissionScope.Decision.waitForProof();
                }
                if(endpoint!=null){
                    if(actual.births().stream().noneMatch(b->b.birth().equals(birth))||actual.cancellations().stream().anyMatch(b->b.cancellation().identity().endpointId().equals(sourceId)))throw invalid("source-capture-birth-required");
                    boolean isOriginal=original!=null&&endpoint.receipt().equals(original)&&same(endpoint.image(),before);
                    boolean isBaseline=baseline!=null&&endpoint.receipt().equals(baseline)&&same(endpoint.image(),before);
                    if(prefix&&(isOriginal||isBaseline||reconcile!=null&&endpoint.receipt().equals(reconcile.sourceAfter())&&same(endpoint.image(),reconcile.afterImage())))return new FoodScatterAdmissionScope.Decision(FoodScatterAdmissionScope.Mode.PREFIX,sequence);
                    if(!recovery&&!nativeStarted&&(isBaseline||isOriginal&&c.sequence()<=sourcePrefixCuts.getOrDefault(source,Long.MAX_VALUE)))return new FoodScatterAdmissionScope.Decision(FoodScatterAdmissionScope.Mode.BASELINE,sequence);
                    if(nativeStarted&&isBaseline&&c.sequence()<=mutationCuts.getOrDefault(source,0L))return new FoodScatterAdmissionScope.Decision(FoodScatterAdmissionScope.Mode.BASELINE,sequence);
                    if(reconcile!=null&&reconcile.disposition()==FoodSourceScatterRecords.SourceDisposition.RETAIN&&endpoint.receipt().equals(reconcile.sourceAfter())&&same(endpoint.image(),reconcile.afterImage())){
                        if(recoveryDrainReady&&c.sequence()<=mutationCuts.getOrDefault(source,0L))return new FoodScatterAdmissionScope.Decision(FoodScatterAdmissionScope.Mode.RECOVERY_PREFIX,sequence);
                        var intent=intents.get(key);return intent!=null&&childrenCovered?new FoodScatterAdmissionScope.Decision(FoodScatterAdmissionScope.Mode.SOURCE,intent.requiredWalSequence()):FoodScatterAdmissionScope.Decision.waitForProof();
                    }
                    if(recovery&&!complete&&(isBaseline||reconcile!=null&&endpoint.receipt().equals(reconcile.sourceBefore())&&same(endpoint.image(),reconcile.beforeImage())))return FoodScatterAdmissionScope.Decision.waitForProof();
                    throw invalid("source-capture-head-image");
                }
                if(!sourceAbsent(actual,baseline.identity()))throw invalid("source-capture-unknown-address");
                if(bootVerification){
                    if(actual.births().stream().anyMatch(b->b.birth().identity().endpointId().equals(sourceId))||actual.cancellations().stream().anyMatch(b->b.cancellation().identity().endpointId().equals(sourceId)))throw invalid("boot-old-source-tags-reappeared");
                    if(prefix)return new FoodScatterAdmissionScope.Decision(FoodScatterAdmissionScope.Mode.PREFIX,sequence);
                }
                if(recoveryDrainReady&&reconcile.disposition()==FoodSourceScatterRecords.SourceDisposition.REMOVE&&c.sequence()<=mutationCuts.getOrDefault(source,0L))return new FoodScatterAdmissionScope.Decision(FoodScatterAdmissionScope.Mode.RECOVERY_PREFIX,sequence);
                var intent=intents.get(key);return intent!=null&&childrenCovered?new FoodScatterAdmissionScope.Decision(FoodScatterAdmissionScope.Mode.SOURCE,intent.requiredWalSequence()):FoodScatterAdmissionScope.Decision.waitForProof();
            }
            if(plan==null){
                if(!nativeStarted&&actual.scatterItems().items().values().stream().noneMatch(i->i.origin().scatterOperation().equals(operation)))return new FoodScatterAdmissionScope.Decision(prefix?FoodScatterAdmissionScope.Mode.PREFIX:FoodScatterAdmissionScope.Mode.QUIET,sequence);
                return FoodScatterAdmissionScope.Decision.waitForProof();
            }
            if(recovery&&!recoveryResolved&&!prefix&&!bootVerification)return FoodScatterAdmissionScope.Decision.waitForProof();
            // The old prefix guard is intentionally about the original R. A
            // sealed transfer now has a different, strictly checked obligation
            // (whole UUID absence + current recipient); requiring that retired
            // FINAL again would contradict the latest projection above.
            if(reconcile!=null&&(prefix||bootVerification)&&!transferredOwn)FoodScatterRecoveryPrefixGuard.validate(plan,reconcile,route(c),actual,prefix&&!bootVerification,bootVerification);
            var expected=new LinkedHashMap<UUID,FoodSourceScatterPlan.Child>();for(var child:expectedLive)if(child.route().equals(route(c)))expected.put(child.childUuid(),child);
            boolean provisional=false;
            for(var item:actual.scatterItems().items().values()){
                if(!item.origin().scatterOperation().equals(operation))continue;
                var child=expected.get(item.origin().childUuid());
                if(child==null){
                    if(reconcile!=null&&reconcile.cancelledPersistedLoot().contains(item.origin().ordinal())&&!bootVerification){
                        if(prefix||c.sequence()<=mutationCuts.getOrDefault(route(c),0L))continue;
                        if(recovery&&!cancelApplied)return FoodScatterAdmissionScope.Decision.waitForProof();
                    }
                    throw invalid("child-capture-cancelled-or-extra");
                }
                if(item.origin().provisional())provisional=true;
            }
            boolean exactRecoveryFinal=expected.values().stream().allMatch(child->{var item=actual.scatterItems().items().get(child.childUuid());return item!=null&&item.isFinal()&&item.origin().equals(child.finalOrigin())&&item.receipt().equals(child.finalReceipt())&&same(item.image(),child.image());});
            if(bootVerification&&(provisional||!exactRecoveryFinal))throw invalid("boot-original-final-children-required");
            if(prefix)return new FoodScatterAdmissionScope.Decision(FoodScatterAdmissionScope.Mode.PREFIX,sequence);
            if(recoveryDrainReady&&!provisional&&exactRecoveryFinal&&c.sequence()<=mutationCuts.getOrDefault(route(c),0L))return new FoodScatterAdmissionScope.Decision(FoodScatterAdmissionScope.Mode.TRANSITION,sequence);
            if(provisional)return new FoodScatterAdmissionScope.Decision(FoodScatterAdmissionScope.Mode.PROVISIONAL,sequence);
            boolean all=actual.scatterItems().items().keySet().containsAll(expected.keySet());
            if(!all){
                if(c.sequence()<=boundary.initialCuts().getOrDefault(route(c),0L))return new FoodScatterAdmissionScope.Decision(FoodScatterAdmissionScope.Mode.PREFIX,sequence);
                if(recovery&&!complete)return FoodScatterAdmissionScope.Decision.waitForProof();
                throw invalid("child-capture-missing-final");
            }
            if(!complete&&reconcile!=null&&!reconcile.cancelledPersistedLoot().isEmpty()){
                boolean hasCancelled=reconcile.cancelledPersistedLoot().stream().anyMatch(o->plan.child(o).route().equals(route(c)));
                if(hasCancelled){
                    boolean absent=reconcile.cancelledPersistedLoot().stream().filter(o->plan.child(o).route().equals(route(c))).noneMatch(o->actual.entities().contains(plan.child(o).childUuid()));
                    boolean exact=expected.values().stream().allMatch(child->{var item=actual.scatterItems().items().get(child.childUuid());return item!=null&&item.isFinal()&&item.origin().equals(child.finalOrigin())&&item.receipt().equals(child.finalReceipt())&&same(item.image(),child.image());});
                    // A known unfinished ordinary owner must finish before the
                    // parent can start its boot read. All ordinary/foreign raw,
                    // original FINAL children and whole cancelled UUID absence
                    // have been checked above. Drain only this actual traffic;
                    // do not require or manufacture a new parent negative proof.
                    if(priorSource){
                        if(!absent||!exact)throw invalid("prior-owner-original-children-and-cancel-absence-required");
                        return new FoodScatterAdmissionScope.Decision(FoodScatterAdmissionScope.Mode.FINAL,sequence);
                    }
                    // This old raw is an actual bounded drain, never a negative
                    // proof. Its original authority watermark remains intact.
                    if(cancelApplied&&absent&&exact&&c.sequence()<=mutationCuts.getOrDefault(route(c),0L)&&key.forcedJournalSequence()<reconcile.requiredWalSequence())return new FoodScatterAdmissionScope.Decision(FoodScatterAdmissionScope.Mode.TRANSITION,sequence);
                    var intent=intents.get(key);if(intent==null)return FoodScatterAdmissionScope.Decision.waitForProof();return new FoodScatterAdmissionScope.Decision(FoodScatterAdmissionScope.Mode.FINAL,intent.requiredWalSequence());
                }
            }
            return new FoodScatterAdmissionScope.Decision(FoodScatterAdmissionScope.Mode.FINAL,sequence);
        }));if(refresh)run.scope.refresh();
    }
    void advance(boolean paused){
        requireThread();var run=active;if(run==null||waitingForPriorOwner())return;if(run.reservation==null)run.reservation=service.scatterWal().reserve(run.operation);run.tick++;
        if(run.scope.failureCause()!=null)throw invalid("scope-failure");if(paused&&!service.scatterStopping())return;
        if(service.scatterWriterBusy())return;
        if((run.cancelApplied||run.bootReadReady)&&run.reconcile!=null&&forceCancelCapture(run))return;
        switch(run.stage){
            case "WAIT_INITIAL_FENCE" -> {
                if(!done(run.fence))return;requireSource(run,run.original,run.before);
                UUID op=UUID.randomUUID();run.baseline=FoodEndpointReceipt.create(index().journalId(),run.original.identity(),run.original.revision()+1,op,op,FoodEndpointReceipt.Phase.BASELINE,run.original.headHash(),run.before.digest(),index().sequence()+1);run.baselineRecord=new FoodEndpointAnchorRecord(run.baseline,run.before,run.birth);
                append(run,FoodTransactionWal.Kind.ANCHOR,run.baseline.operationId(),run.baselineRecord.encode(),()->{run.stage="INSTALL_BASELINE";publishPolicy(run);});
            }
            case "INSTALL_BASELINE" -> {
                requireSource(run,run.original,run.before);FoodInventoryGuard.withLease(run.lease,()->state(run.barrel).apply(run.baseline));
                run.fence=cutWithPolicy(run,List.of(run.sourceRoute),map->run.sourcePrefixCuts=map);run.scope.refresh();run.stage="DRAIN_BASELINE_PREFIX";
            }
            case "DRAIN_BASELINE_PREFIX" -> {if(!done(run.fence))return;run.sourceWatch=witness().watchPositive(run.baseline,run.sourceRoute);run.stage="WAIT_BASELINE_POSITIVE";requestSource(run);}
            case "WAIT_BASELINE_POSITIVE" -> {
                if(run.sourceProof==null){saveAgain(run);return;}
                requireSource(run,run.baseline,run.before);run.fence=cut(run,List.of(run.sourceRoute),false,false);run.stage="WAIT_BASELINE_FENCE";
            }
            case "WAIT_BASELINE_FENCE" -> {
                if(!done(run.fence))return;requireSource(run,run.baseline,run.before);requireLatest(run.sourceProof);
                run.baselineProof=evidence(run,run.sourceProof);run.baselineFence=run.fence.join().getFirst();
                service.scatterAppend(FoodSourceScatterRecords.retireBaseline(run.baselineRecord),run.reservation,()->{witness().unwatch(run.sourceWatch);run.sourceWatch=null;run.sourceProof=null;run.stage="WAIT_NATIVE_CUT";run.fence=cut(run,run.allRoutes,false,false);run.mutationCuts=cuts(run,run.allRoutes);publishPolicy(run);});
            }
            case "WAIT_NATIVE_CUT" -> {
                if(!done(run.fence))return;run.nativeInitial=run.fence.join();
                if(service.scatterStopping()){finishCancelled(run);return;}
                requireSource(run,run.baseline,run.before);if(service.scatterCheckpoint("SCATTER_BASELINE_BEFORE_NATIVE"))return;
                run.nativeStarted=true;publishPolicy(run);var frame=new Frame(this,run);if(NATIVE.get()!=null)throw invalid("native-nested");NATIVE.set(frame);
                try{FoodInventoryGuard.withLease(run.lease,()->{if(!run.world.breakBlock(run.barrel.getPos(),true,null,512))throw invalid("native-break-return-false");});
                    if(!frame.inventoryCalled||run.observation==null||run.world.getBlockEntity(run.barrel.getPos())!=null)throw invalid("native-break-incomplete");run.nativeCompleted=true;
                }finally{NATIVE.remove();}
                run.stage="WRITE_PLAN";service.scatterCheckpoint("SCATTER_NATIVE_BEFORE_PREPARED");
            }
            case "WRITE_PLAN" -> writePlan(run);
            case "INSTALL_FINAL" -> {if(run.recovery&&retainedChildren(run).stream().anyMatch(c->actualItem(run,c)==null))return;installFinals(run);run.fence=cut(run,childRoutes(run),false,true);publishPolicy(run);run.stage="DRAIN_PROVISIONAL";}
            case "DRAIN_PROVISIONAL" -> {if(!done(run.fence))return;startChildWatches(run);run.stage="WAIT_CHILD_POSITIVES";requestChildren(run);}
            case "WAIT_CHILD_POSITIVES" -> saveChildren(run);
            case "WAIT_CHILD_FENCES" -> recordChildren(run);
            case "WAIT_SOURCE_CAPTURE" -> processSourceCaptures(run);
            case "FINAL_CHILD_MANIFESTS" -> closeChildManifests(run);
            case "WAIT_SOURCE_PROOF" -> {if(forceSourceCapture(run))return;if(run.sourceProof==null){if(run.sourceCapture!=null)admission().syncCapturePrefix(run.sourceCapture);return;}run.stage="WAIT_FINAL_FENCE";}
            case "WAIT_FINAL_FENCE" -> seal(run);
            case "BOOT_WAIT_INITIAL" -> {beginRecoveryRead(run);if(run.stage.equals("RECOVERY_WAIT_READ"))run.stage="BOOT_WAIT_READ";}
            case "BOOT_WAIT_READ" -> verifySealedRead(run);
            case "BOOT_WAIT_ACTUAL" -> startSealedChildSaves(run);
            case "RECOVERY_WAIT_INITIAL" -> beginRecoveryRead(run);
            case "RECOVERY_WAIT_READ" -> decideRecovery(run);
            case "RECOVERY_APPLY" -> applyRecovery(run);
            case "RECOVERY_CANCEL_LOOT" -> cancelRecoveredLoot(run);
            case "RECOVERY_DRAIN_BEFORE_APPLY" -> {if(!done(run.fence))return;applyRecoveryMaterial(run);}
            case "RECOVERY_FINAL_CUT" -> prepareRecoveryChildSaves(run);
            case "RECOVERY_DRAIN_FINAL" -> {
                if(!done(run.fence))return;startChildWatches(run);run.fence=null;run.stage="RECOVERY_CANCEL_LOOT";requestChildren(run);
                for(int ordinal:run.reconcile.cancelledPersistedLoot()){var route=run.plan.child(ordinal).route();FoodEndpointSaveRequests.requestResidentChunk(run.world,new ChunkPos(route.chunkX(),route.chunkZ()));}
            }
            default -> throw invalid("unknown-stage-"+run.stage);
        }
    }
    private void beginRecoveryRead(Run run){
        if(!done(run.fence))return;
        if(run.bootVerification)for(var child:run.plan.children()) {
            var pickup=index().latestChildPickup(child.childUuid());
            // A dedicated pickup/reproof owner must finish the exact current
            // boot obligation first. Filtering old FINALs is not a proof and
            // cannot authorize this parent's source or rewrite its old seal.
            if(pickup!=null&&(pickup.active()||(pickup.death()!=null
                    ?!index().childDeathVerifiedCurrent(pickup.plan().transactionId())
                    :!index().childReproofVerifiedCurrent(pickup.plan().transactionId()))))return;
        }
        if(run.world!=service.scatterServer().getOverworld())throw invalid("recovery-dimension-not-supported");
        var root=service.scatterServer().getSavePath(WorldSavePath.ROOT).toAbsolutePath().normalize();
        var entityRoute=run.plan.children().stream().map(FoodSourceScatterPlan.Child::route).findFirst().orElse(new FoodEndpointSaveWitness.Route(run.sourceRoute.dimension(),"entities",run.sourceRoute.chunkX(),run.sourceRoute.chunkZ()));
        run.readCycle=FoodScatterRecoveryReads.beginCycle(root.resolve("region"),root.resolve("entities"),run.plan,aggregateScope(),admission().scatterPersistedReader(run.sourceRoute),admission().scatterPersistedReader(entityRoute));
        run.reads=run.readCycle.read().toCompletableFuture();run.stage="RECOVERY_WAIT_READ";
    }
    private void verifySealedRead(Run run){
        if(!done(run.reads))return;
        if(run.readResult==null){run.readResult=run.reads.join();run.readVerified=run.readCycle.verify(run.readResult).toCompletableFuture();return;}
        if(!done(run.readVerified))return;
        run.readResult=run.readVerified.join();
        var scatter=index().scatter(run.operation);
        var current=index().endpoint(run.baseline.identity().endpointId());
        boolean retained=run.reconcile!=null&&run.reconcile.disposition()==FoodSourceScatterRecords.SourceDisposition.RETAIN;
        if(scatter==null||current==null||scatter.seal()==null||!retained&&!scatter.sourceReceipt().equals(current.receipt())||scatter.seal().outcome()!=(run.reconcile==null?FoodSourceScatterRecords.Outcome.SCATTERED:FoodSourceScatterRecords.Outcome.RECONCILED))throw invalid("boot-original-sealed-authority-required");
        var expected=retainedChildren(run).stream().map(FoodSourceScatterPlan.Child::ledgerOrdinal).collect(java.util.stream.Collectors.toSet());
        if(!run.readResult.persistedOrdinals().equals(expected))throw invalid("boot-original-persisted-set");
        var source=run.readResult.source().projection();var sourceId=run.baseline.identity().endpointId();
        if(run.reconcile!=null&&run.reconcile.disposition()==FoodSourceScatterRecords.SourceDisposition.RETAIN){
            var endpoint=source.endpoints().stream().filter(e->e.receipt().identity().endpointId().equals(sourceId)).findFirst().orElse(null);
            if(endpoint==null)throw invalid("boot-persisted-retained-current-source-required");
            run.retainedCurrent=FoodScatterRetainedSourceAuthority.requireCurrent(index(),run.operation,endpoint.receipt(),endpoint.image(),run.birth);
            run.retainedCurrent.requireActualRaw(run.sourceRoute,source);
        }else if(!sourceAbsent(source,run.baseline.identity())||source.endpoints().stream().anyMatch(e->e.receipt().identity().endpointId().equals(sourceId))||source.births().stream().anyMatch(e->e.birth().identity().endpointId().equals(sourceId))||source.cancellations().stream().anyMatch(e->e.cancellation().identity().endpointId().equals(sourceId)))throw invalid("boot-source-not-actually-absent");
        var frozen=index();var latest=FoodScatterChildAuthorityProjection.freeze(frozen);
        boolean transferred=run.plan.children().stream().anyMatch(c->frozen.latestChildPickup(c.childUuid())!=null);
        for(var snapshot:run.readResult.snapshots().entrySet())if(snapshot.getKey().storageType().equals("entities")){
            latest.requireSealedRoute(frozen,snapshot.getKey(),snapshot.getValue().projection());
            if(run.reconcile!=null&&!transferred)FoodScatterRecoveryPrefixGuard.validate(run.plan,run.reconcile,snapshot.getKey(),snapshot.getValue().projection(),false,true);
        }
        for(var route:childRoutes(run))if(!exactFinalChildren(run,route,run.readResult.snapshots().get(route).projection()))throw invalid("boot-original-persisted-final-image");
        run.recoveryResolved=true;run.stage="BOOT_WAIT_ACTUAL";publishPolicy(run);
    }
    private void startSealedChildSaves(Run run){
        // Loading is performed by the real chunk/entity manager. An unknown
        // object remains a wait; the WAL never constructs or installs an item.
        for(var child:retainedChildren(run)){
            var item=actualItem(run,child);if(item==null)return;requireActualChild(run,child,item);var s=itemState(item);
            if(!s.held()||!child.finalOrigin().equals(s.origin())||!child.finalReceipt().equals(s.endpoint().receipt())||!same(child.image(),s.finalImage())||Double.compare(item.getX(),child.x())!=0||Double.compare(item.getY(),child.y())!=0||Double.compare(item.getZ(),child.z())!=0)throw invalid("boot-original-loaded-final-image");
        }
        var id=run.baseline.identity();var pos=new BlockPos(id.x(),id.y(),id.z());var view=new LoadedBlockView(run.world);
        var source=view.getBlockEntity(pos);if(!view.complete())return;
        if(run.reconcile!=null&&run.reconcile.disposition()==FoodSourceScatterRecords.SourceDisposition.RETAIN){
            if(!(source instanceof BarrelBlockEntity barrel))throw invalid("boot-required-retained-source-object");run.barrel=barrel;
            if(run.lease==null){run.lease=FoodEndpointQuarantine.lease(service.scatterServer(),barrel);if(run.lease==null)run.lease=FoodInventoryGuard.acquire(service.scatterOwner(),run.operation,barrel);}
            if(run.retainedCurrent==null)throw invalid("boot-retained-source-selection-required");
            run.retainedCurrent.requireStillCurrent(index());requireSource(run,run.retainedCurrent.receipt(),run.retainedCurrent.image());
        }else if(source!=null||run.world.getBlockState(pos).isOf(Blocks.BARREL))throw invalid("boot-source-new-object-unsupported");
        for(var child:run.plan.children())if(!child.spawned()||run.reconcile!=null&&!run.reconcile.retained().contains(child.ledgerOrdinal())){var item=actualItem(run,child);if(item!=null&&item.isAlive())throw invalid("boot-nonretained-original-reappeared");}
        run.bootReadReady=true;startChildWatches(run);run.stage="WAIT_CHILD_POSITIVES";requestChildren(run);
        if(run.reconcile!=null)for(var ordinal:run.reconcile.cancelledPersistedLoot()){var route=run.plan.child(ordinal).route();FoodEndpointSaveRequests.requestResidentChunk(run.world,new ChunkPos(route.chunkX(),route.chunkZ()));}
    }
    private void decideRecovery(Run run){
        if(!done(run.reads))return;
        if(run.readResult==null){run.readResult=run.reads.join();run.readVerified=run.readCycle.verify(run.readResult).toCompletableFuture();return;}
        if(!done(run.readVerified))return;
        run.readResult=run.readVerified.join();
        var source=run.readResult.source().projection();var endpoint=source.endpoints().stream().filter(e->e.receipt().identity().endpointId().equals(run.baseline.identity().endpointId())).findFirst().orElse(null);
        var present=run.readResult.persistedOrdinals();
        if(run.reconcile!=null){
            if(!run.reconcile.persisted().containsAll(present)||!present.containsAll(run.reconcile.retained()))throw invalid("recovery-fixed-presence-changed");
            if(endpoint==null&&run.reconcile.disposition()==FoodSourceScatterRecords.SourceDisposition.RETAIN)throw invalid("recovery-retained-source-missing");
            if(endpoint!=null&&!(endpoint.receipt().equals(run.reconcile.sourceBefore())&&same(endpoint.image(),run.reconcile.beforeImage()))&&!(endpoint.receipt().equals(run.reconcile.sourceAfter())&&same(endpoint.image(),run.reconcile.afterImage())))throw invalid("recovery-source-not-fixed-before-after");
            run.recoveryResolved=true;run.stage="RECOVERY_APPLY";publishPolicy(run);return;
        }
        if(endpoint==null){
            if(!sourceAbsent(source,run.baseline.identity())||run.plan.children().stream().anyMatch(c->c.spawned()&&!present.contains(c.ledgerOrdinal())))throw invalid("recovery-missing-source-with-unsaved-child");
            run.recoveryResolved=true;run.nativeStarted=true;run.stage="INSTALL_FINAL";publishPolicy(run);return;
        }
        if(!endpoint.receipt().equals(run.plan.sourceBefore())||!same(endpoint.image(),run.plan.sourceBeforeImage())||source.births().stream().noneMatch(b->b.birth().equals(run.birth)))throw invalid("recovery-native-source-baseline-conflict");
        // The reducer computes actual count differences; this decision owns P/C/D
        // once. The original source remains untouched until its force ACK.
        long sequence=index().sequence()+1;var scatter=index().scatter(run.operation);
        var retain=FoodSourceScatterRecords.Reconcile.create(run.plan,present,FoodSourceScatterRecords.SourceDisposition.RETAIN,run.readResult.evidence(),scatter.latestHash(),sequence);
        boolean empty=retain.afterImage().decodeStacks(run.world.getRegistryManager()).stream().allMatch(ItemStack::isEmpty);
        var decision=empty?FoodSourceScatterRecords.Reconcile.create(run.plan,present,FoodSourceScatterRecords.SourceDisposition.REMOVE,run.readResult.evidence(),scatter.latestHash(),sequence):retain;
        append(run,FoodTransactionWal.Kind.SCATTER_RECONCILE,run.operation,decision.encode(),()->{run.reconcile=decision;run.recoveryResolved=true;run.stage="RECOVERY_APPLY";publishPolicy(run);service.scatterCheckpoint("SCATTER_RECONCILE_BEFORE_SOURCE_AFTER");});
    }
    private void applyRecovery(Run run){
        var id=run.baseline.identity();var pos=new BlockPos(id.x(),id.y(),id.z());
        var view=new LoadedBlockView(run.world);var actual=view.getBlockEntity(pos);if(!view.complete())return;
        if(actual instanceof BarrelBlockEntity barrel){run.barrel=barrel;run.lease=FoodEndpointQuarantine.lease(service.scatterServer(),barrel);if(run.lease==null)run.lease=FoodInventoryGuard.acquire(service.scatterOwner(),run.operation,barrel);
            var s=state(barrel);var image=FoodInventoryImage.capture(barrel,run.world.getRegistryManager());
            if(!s.writable()||!run.birth.equals(s.birth())||!(s.receipt().equals(run.reconcile.sourceBefore())&&same(image,run.reconcile.beforeImage()))&&!(s.receipt().equals(run.reconcile.sourceAfter())&&same(image,run.reconcile.afterImage())))throw invalid("recovery-loaded-source-image-head");
        }else if(run.reconcile.disposition()==FoodSourceScatterRecords.SourceDisposition.RETAIN)throw invalid("recovery-required-live-source-missing");
        for(var child:retainedChildren(run)){var item=actualItem(run,child);if(item==null)return;requireActualChild(run,child,item);}
        for(int ordinal:run.reconcile.cancelledPersistedLoot()){
            var child=run.plan.child(ordinal);var item=actualItem(run,child);
            boolean persistedNow=run.readResult.persistedOrdinals().contains(ordinal);if(persistedNow&&item==null)return;if(item!=null)requireActualChild(run,child,item);
        }
        run.nativeStarted=true;
        run.fence=cutWithPolicy(run,run.allRoutes,map->run.mutationCuts=map);run.stage="RECOVERY_DRAIN_BEFORE_APPLY";run.scope.refresh();
    }
    private void applyRecoveryMaterial(Run run){
        if(run.barrel!=null){
            var before=FoodInventoryImage.capture(run.barrel,run.world.getRegistryManager());var s=state(run.barrel);
            if(s.receipt().equals(run.reconcile.sourceBefore())&&same(before,run.reconcile.beforeImage())){
                var target=run.reconcile.afterImage().decodeStacks(run.world.getRegistryManager());
                FoodInventoryGuard.withLease(run.lease,()->{
                    for(int slot=0;slot<27;slot++){int difference=run.barrel.getStack(slot).getCount()-target.get(slot).getCount();if(difference<0)throw invalid("recovery-debit-negative");if(difference>0){var removed=run.barrel.removeStack(slot,difference);if(removed.getCount()!=difference)throw invalid("recovery-debit-short");}}
                    if(!run.reconcile.afterImage().matches(run.barrel,run.world.getRegistryManager()))throw invalid("recovery-debit-image");
                    if(run.reconcile.disposition()==FoodSourceScatterRecords.SourceDisposition.RETAIN)s.apply(run.reconcile.sourceAfter());
                });
            }else if(!s.receipt().equals(run.reconcile.sourceAfter())||!same(before,run.reconcile.afterImage()))throw invalid("recovery-debit-before-after-conflict");
            if(run.reconcile.disposition()==FoodSourceScatterRecords.SourceDisposition.REMOVE){
                // No native drop callback is invoked to create a second barrel.
                FoodInventoryGuard.withLease(run.lease,()->run.world.setBlockState(run.barrel.getPos(),Blocks.AIR.getDefaultState(),3));
                if(run.world.getBlockEntity(run.barrel.getPos())!=null)throw invalid("recovery-remove-return");
            }
        }
        installFinals(run);
        for(int ordinal:run.reconcile.cancelledPersistedLoot()){
            var item=actualItem(run,run.plan.child(ordinal));if(item!=null&&item.isAlive())itemState(item).withMutation(run.operation,item::discard);
        }
        run.cancelApplied=true;
        if(service.scatterCheckpoint("SCATTER_BLOCK_LOOT_CANCEL_BEFORE_NEGATIVE")){run.stage="RECOVERY_FINAL_CUT";return;}
        prepareRecoveryChildSaves(run);
    }
    private void prepareRecoveryChildSaves(Run run){
        var routes=new LinkedHashSet<>(childRoutes(run));for(int ordinal:run.reconcile.cancelledPersistedLoot())routes.add(run.plan.child(ordinal).route());
        run.fence=cut(run,List.copyOf(routes),false,true);publishPolicy(run);run.stage="RECOVERY_DRAIN_FINAL";
    }
    private void cancelRecoveredLoot(Run run){
        if(forceCancelCapture(run))return;
        if(recordCancelledProof(run))return;
        boolean covered=run.reconcile.cancelledPersistedLoot().stream().allMatch(o->index().scatter(run.operation).saved().stream().anyMatch(s->s.requiredWalSequence()>index().ownerOpenSequence()&&s.mode()==FoodSourceScatterRecords.ChildSaveMode.CANCELLED_NEGATIVE&&s.ordinals().contains(o)));
        if(covered){run.stage="WAIT_CHILD_POSITIVES";return;}
        if(run.tick>=run.nextSaveTick){requestChildren(run);for(int ordinal:run.reconcile.cancelledPersistedLoot()){var route=run.plan.child(ordinal).route();FoodEndpointSaveRequests.requestResidentChunk(run.world,new ChunkPos(route.chunkX(),route.chunkZ()));}run.nextSaveTick=run.tick+10;}
    }
    private boolean forceCancelCapture(Run run){
        for(var observed:run.scope.pendingCaptures()){
            var route=observed.key().route();if(!route.storageType().equals("entities")||run.intents.containsKey(observed.key()))continue;
            if(observed.key().captureSequence()>run.sealCuts.getOrDefault(route,Long.MAX_VALUE)||observed.key().forcedJournalSequence()<run.reconcile.requiredWalSequence())continue;
            var ordinals=new TreeSet<Integer>();for(int ordinal:run.reconcile.cancelledPersistedLoot())if(run.plan.child(ordinal).route().equals(route))ordinals.add(ordinal);if(ordinals.isEmpty())continue;
            var projection=FoodEndpointSnapshot.capture(route.dimension(),route.storageType(),route.chunkX(),route.chunkZ(),observed.capture().payload(),observed.capture().kind()==OrderedSaveAdmission.Kind.DELETION,aggregateScope());
            if(ordinals.stream().anyMatch(o->projection.entities().contains(run.plan.child(o).childUuid())))continue;
            if(!exactFinalChildren(run,route,projection))continue;
            var scatter=index().scatter(run.operation);var intent=new FoodSourceScatterRecords.Capture(run.plan.headHash(),run.operation,FoodSourceScatterRecords.CaptureRole.CANCELLED_CHILD_NEGATIVE,ordinals,observed.key(),null,null,scatter.latestHash(),index().sequence()+1);
            append(run,FoodTransactionWal.Kind.SCATTER_CAPTURE,run.operation,intent.encode(),()->{
                run.intents.put(observed.key(),intent);run.cancelIntents.put(route,intent);
                var old=run.cancelWatches.get(route);if(old!=null){witness().unwatch(old);run.proofs.remove(old);}
                run.cancelFences.remove(route);
                var absent=new HashSet<UUID>();for(int ordinal:ordinals)absent.add(run.plan.child(ordinal).childUuid());
                run.cancelWatches.put(route,witness().watchGroupNegative(new FoodEndpointSaveWitness.GroupNegative(route,new FoodScatterGroupProjection.Scope(run.members.values().stream().filter(m->m.provisionalOrigin().originalRoute().equals(route)).toList()),absent,observed.key().snapshotDigest())));
                publishPolicy(run);admission().syncCapturePrefix(observed.capture());
            });return true;
        }
        return false;
    }
    private boolean recordCancelledProof(Run run){
        for(var entry:run.cancelWatches.entrySet()){
            var proof=run.proofs.get(entry.getValue());if(proof==null)continue;requireLatest(proof);
            var intent=run.cancelIntents.get(entry.getKey());var scatter=index().scatter(run.operation);
            if(scatter.saved().stream().anyMatch(s->s.requiredWalSequence()>index().ownerOpenSequence()&&s.mode()==FoodSourceScatterRecords.ChildSaveMode.CANCELLED_NEGATIVE&&s.manifestHash().equals(intent.headHash())))continue;
            var finalFence=run.sealCuts.isEmpty()?run.cancelFences.get(entry.getKey()):run.sealRouteFences.get(entry.getKey()).thenApply(List::of);
            if(finalFence==null){run.cancelFences.put(entry.getKey(),cut(run,List.of(entry.getKey()),false,false));return true;}
            // A global final fence can itself await source intents. Yield to
            // their issuer instead of waiting for this child proof first.
            if(!done(finalFence))return run.sealCuts.isEmpty();
            var actualProof=evidence(run,proof);var fence=findFence(finalFence.join(),entry.getKey());
            if(fence.gateCaptureCut()<actualProof.capture().captureSequence()){
                if(!run.sealCuts.isEmpty())throw invalid("cancel-proof-after-seal-cut");run.cancelFences.put(entry.getKey(),cut(run,List.of(entry.getKey()),false,false));return true;
            }
            var saved=new FoodSourceScatterRecords.ChildSaved(run.plan.headHash(),run.operation,FoodSourceScatterRecords.ChildSaveMode.CANCELLED_NEGATIVE,intent.ordinals(),actualProof,fence,intent.headHash(),scatter.latestHash(),index().sequence()+1);
            append(run,FoodTransactionWal.Kind.SCATTER_CHILD_SAVED,run.operation,saved.encode(),()->{});return true;
        }
        return false;
    }
    private void writePlan(Run run){
        if(run.plan==null){
            long first=index().sequence()+1;var candidate=new FoodSourceScatterPlan(run.operation,first+1,run.birth,run.baseline,run.sourceRoute,run.baselineProof,run.baselineFence,run.nativeInitial,run.observation,run.incarnations,run.lootFacts);
            int count=(candidate.encode().length+FoodSourceScatterPlan.PART_BYTES-1)/FoodSourceScatterPlan.PART_BYTES;
            run.plan=new FoodSourceScatterPlan(run.operation,first+count,run.birth,run.baseline,run.sourceRoute,run.baselineProof,run.baselineFence,run.nativeInitial,run.observation,run.incarnations,run.lootFacts);run.parts=run.plan.parts(first);
        }
        if(run.partCursor<run.parts.size()){var part=run.parts.get(run.partCursor);append(run,FoodTransactionWal.Kind.SCATTER_PLAN_PART,run.operation,part.encode(),()->run.partCursor++);return;}
        var prepared=FoodSourceScatterRecords.Prepared.of(run.plan,run.parts);append(run,FoodTransactionWal.Kind.SCATTER_PREPARED,run.operation,prepared.encode(),()->{run.stage="INSTALL_FINAL";publishPolicy(run);service.scatterCheckpoint("SCATTER_PREPARED_BEFORE_CHILDREN");});
    }
    private void installFinals(Run run){
        for(var child:retainedChildren(run)){
            var item=actualItem(run,child);if(item==null)throw invalid("required-original-child-not-loaded");var s=itemState(item);requireActualChild(run,child,item);
            s.installFinal(child.provisionalOrigin(),child.finalOrigin(),child.finalReceipt(),child.image(),single(item.getStack(),run.world));s.bindStack(item.getStack());
            run.members.put(child.childUuid(),new FoodScatterGroupProjection.Member(child.provisionalOrigin(),child.finalOrigin(),child.finalReceipt(),child.image()));
        }publish();witness().setScatterScope(aggregateScope());
    }
    private List<FoodSourceScatterPlan.Child> retainedChildren(Run run){
        var current=index();
        return run.plan.children().stream().filter(c->c.spawned()&&(run.reconcile==null||run.reconcile.retained().contains(c.ledgerOrdinal())))
                .filter(c->{var head=current.effectiveChildHead(c.childUuid());
                    if(head==null){if(current.scatter(run.operation)==null)return true;throw invalid("registered-child-authority-missing");}
                    return head.state()==FoodTransactionJournalIndex.ChildAuthorityState.ORIGINAL;}).toList();
    }
    private List<FoodEndpointSaveWitness.Route> childRoutes(Run run){return retainedChildren(run).stream().map(FoodSourceScatterPlan.Child::route).distinct().toList();}
    private void startChildWatches(Run run){
        for(var route:childRoutes(run)){var members=retainedChildren(run).stream().filter(c->c.route().equals(route)).map(c->run.members.get(c.childUuid())).toList();run.childWatches.put(route,witness().watchGroupPositive(new FoodEndpointSaveWitness.GroupPositive(route,new FoodScatterGroupProjection.Scope(members))));}
    }
    private void saveChildren(Run run){
        if(!run.childWatches.values().stream().allMatch(run.proofs::containsKey)){saveAgain(run);return;}
        run.fence=cut(run,childRoutes(run),false,false);run.stage="WAIT_CHILD_FENCES";service.scatterCheckpoint("SCATTER_CHILDREN_SAVED_BEFORE_SOURCE");
    }
    private void recordChildren(Run run){
        if(recordCancelledProof(run))return;
        if(!done(run.fence))return;var scatter=index().scatter(run.operation);
        for(var entry:run.childWatches.entrySet()){
            var candidate=run.proofs.get(entry.getValue());requireLatest(candidate);
            var actual=evidence(run,candidate);if(findFence(run.fence.join(),entry.getKey()).gateCaptureCut()<actual.capture().captureSequence()){run.fence=cut(run,childRoutes(run),false,false);return;}
            var ordinals=new TreeSet<Integer>();for(var child:retainedChildren(run))if(child.route().equals(entry.getKey()))ordinals.add(child.ledgerOrdinal());
            boolean recorded=scatter.saved().stream().anyMatch(s->s.requiredWalSequence()>index().ownerOpenSequence()&&s.mode()==FoodSourceScatterRecords.ChildSaveMode.FINAL_POSITIVE&&s.ordinals().equals(ordinals)&&sameOriginalWrite(s.proof(),actual));
            if(recorded)continue;
            var saved=new FoodSourceScatterRecords.ChildSaved(run.plan.headHash(),run.operation,FoodSourceScatterRecords.ChildSaveMode.FINAL_POSITIVE,ordinals,actual,findFence(run.fence.join(),entry.getKey()),null,scatter.latestHash(),index().sequence()+1);
            append(run,FoodTransactionWal.Kind.SCATTER_CHILD_SAVED,run.operation,saved.encode(),()->{});return;
        }
        run.childrenCovered=index().scatterChildrenCovered(scatter,index().ownerOpenSequence());if(!run.childrenCovered)throw invalid("children-not-covered");publishPolicy(run);
        // Request the real source raw before closing the finite manifest. Source
        // permission waits while the exact child captures inside this cut are
        // durably recorded; post-cut raw waits until SEALED authority.
        requestSource(run);run.fence=cutWithPolicy(run,run.allRoutes,map->{run.sourceClosingCut=map.get(run.sourceRoute);run.sealCuts=map;});run.scope.refresh();run.stage="FINAL_CHILD_MANIFESTS";
    }
    private boolean exactFinalChildren(Run run,FoodEndpointSaveWitness.Route route,FoodEndpointSnapshot.Projection projection){
        for(var child:retainedChildren(run))if(child.route().equals(route)){
            var item=projection.scatterItems().items().get(child.childUuid());
            if(item==null||!item.isFinal()||!item.origin().equals(child.finalOrigin())||!item.receipt().equals(child.finalReceipt())||!same(item.image(),child.image()))return false;
        }return true;
    }
    private void closeChildManifests(Run run){
        if(recordCancelledProof(run))return;
        for(var entry:run.childWatches.entrySet()){
            var fenceFuture=run.sealRouteFences.get(entry.getKey());if(!done(fenceFuture))return;
            var candidate=run.proofs.get(entry.getValue());if(candidate==null||!witness().isLatest(candidate))return;
            var proof=evidence(run,candidate);var fence=fenceFuture.join();fence.requireCoverage(proof.capture());
            var ordinals=new TreeSet<Integer>();for(var child:retainedChildren(run))if(child.route().equals(entry.getKey()))ordinals.add(child.ledgerOrdinal());
            var scatter=index().scatter(run.operation);
            if(scatter.saved().stream().anyMatch(s->s.requiredWalSequence()>index().ownerOpenSequence()&&s.mode()==FoodSourceScatterRecords.ChildSaveMode.FINAL_POSITIVE&&s.ordinals().equals(ordinals)&&sameOriginalWrite(s.proof(),proof)))continue;
            var saved=new FoodSourceScatterRecords.ChildSaved(run.plan.headHash(),run.operation,FoodSourceScatterRecords.ChildSaveMode.FINAL_POSITIVE,ordinals,proof,fence,null,scatter.latestHash(),index().sequence()+1);
            append(run,FoodTransactionWal.Kind.SCATTER_CHILD_SAVED,run.operation,saved.encode(),()->{});return;
        }
        run.childrenCovered=index().scatterChildrenCovered(index().scatter(run.operation),index().ownerOpenSequence());if(!run.childrenCovered)throw invalid("final-children-not-covered");
        publishPolicy(run);run.stage="WAIT_SOURCE_CAPTURE";
    }
    private static boolean sameOriginalWrite(FoodScatterSaveEvidence.PositiveCapture forced,FoodScatterSaveEvidence.PositiveCapture current){
        // A later sync can confirm the same original native write again. It
        // does not advance its immutable key/write epoch or replace that write.
        return forced.ownerSession().equals(current.ownerSession())&&forced.watchId().equals(current.watchId())&&forced.capture().equals(current.capture())&&forced.writeEpoch()==current.writeEpoch()&&forced.syncEpoch()<=current.syncEpoch();
    }
    private void processSourceCaptures(Run run){
        if(forceSourceCapture(run))return;saveAgain(run);
    }
    private boolean forceSourceCapture(Run run){
        if(recordCancelledProof(run))return true;
        var scatter=index().scatter(run.operation);
        var pending=run.scope.pendingCaptures().stream().filter(p->p.key().route().equals(run.sourceRoute)).sorted(Comparator.comparingLong(p->p.key().captureSequence())).toList();
        for(var observed:pending){
            if(observed.key().captureSequence()>run.sourceClosingCut)continue;
            if(run.intents.containsKey(observed.key()))continue;
            var projection=FoodEndpointSnapshot.capture(run.sourceRoute.dimension(),"chunk",run.sourceRoute.chunkX(),run.sourceRoute.chunkZ(),observed.capture().payload(),observed.capture().kind()==OrderedSaveAdmission.Kind.DELETION,aggregateScope());
            boolean retained=run.reconcile!=null&&run.reconcile.disposition()==FoodSourceScatterRecords.SourceDisposition.RETAIN;
            FoodScatterRetainedSourceAuthority.Current currentSource=null;
            if(retained){
                if(run.bootVerification){
                    if(run.retainedCurrent==null)continue;
                    currentSource=run.retainedCurrent.requireStillCurrent(index());currentSource.requireActualRaw(run.sourceRoute,projection);
                    if(observed.key().forcedJournalSequence()<currentSource.requiredAuthoritySequence())continue;
                    currentSource.requireCapture(observed.key());
                }else{var endpoint=projection.endpoints().stream().filter(e->e.receipt().equals(run.reconcile.sourceAfter())&&same(e.image(),run.reconcile.afterImage())).findFirst();if(endpoint.isEmpty())continue;}
            }
            else if(!sourceAbsent(projection,run.baseline.identity()))continue;
            var role=retained?FoodSourceScatterRecords.CaptureRole.SOURCE_AFTER_POSITIVE:FoodSourceScatterRecords.CaptureRole.SOURCE_NEGATIVE;
            for(var proof:run.proofs.values())requireLatest(proof);
            boolean late=!run.recovery&&run.reconcile==null&&!retained&&observed.key().forcedJournalSequence()<run.plan.requiredWalSequence();
            long authority=currentSource!=null?currentSource.requiredAuthoritySequence():run.reconcile==null?run.plan.requiredWalSequence():run.reconcile.requiredWalSequence();
            if(observed.key().forcedJournalSequence()<authority&&!late)continue;
            var record=new FoodSourceScatterRecords.Capture(run.plan.headHash(),run.operation,role,Set.of(),observed.key(),currentSource==null?scatter.sourceReceipt():currentSource.receipt(),currentSource==null?scatter.sourceImage():currentSource.image(),scatter.latestHash(),index().sequence()+1,
                    late?FoodSourceScatterRecords.CaptureAdmission.LATE_SOURCE_NEGATIVE:FoodSourceScatterRecords.CaptureAdmission.CAPTURE_AUTHORITY,
                    late?index().scatterEvidenceRoot(scatter):null);
            append(run,FoodTransactionWal.Kind.SCATTER_CAPTURE,run.operation,record.encode(),()->{
                run.intents.put(observed.key(),record);run.sourceIntent=record;run.sourceCapture=observed.capture();
                if(run.sourceWatch!=null)witness().unwatch(run.sourceWatch);
                run.sourceProof=null;run.sourceWatch=retained?witness().watchPositive(record.sourceReceipt(),run.sourceRoute):witness().watchNegative(new FoodEndpointSaveWitness.Negative(record.sourceReceipt(),run.sourceRoute,run.operation,record.requiredWalSequence(),observed.key().snapshotDigest()));
                publishPolicy(run);run.stage=run.sourceClosingCut==Long.MAX_VALUE?"WAIT_SOURCE_PROOF":"WAIT_FINAL_FENCE";admission().syncCapturePrefix(observed.capture());
            });return true;
        }return false;
    }
    private void seal(Run run){
        if(forceSourceCapture(run))return;
        if(!done(run.fence)||run.sourceProof==null)return;requireLatest(run.sourceProof);for(var candidate:run.proofs.values())requireLatest(candidate);
        var scatter=index().scatter(run.operation);var cap=scatter.latestSourceCapture();
        if(cap==null||run.sourceIntent==null||!FoodSourceScatterRecords.sameCaptureClaim(cap,run.sourceIntent)||!run.childrenCovered)throw invalid("seal-source-intent");
        if(service.scatterCheckpoint("SCATTER_SOURCE_SAVED_BEFORE_SEAL"))return;
        var material=FoodSourceScatterRecords.materialDisposition(run.plan,run.reconcile);
        if(material!=FoodSourceScatterRecords.MaterialDisposition.RETAIN_SOURCE){var id=run.baseline.identity();var position=new BlockPos(id.x(),id.y(),id.z());var view=new LoadedBlockView(run.world);if(view.getBlockEntity(position)!=null||!view.complete()||run.world.getBlockState(position).isOf(Blocks.BARREL))throw invalid("source-material-removal-not-actual");}
        run.currentSourceProof=evidence(run,run.sourceProof);run.currentSourceFence=findFence(run.fence.join(),run.sourceRoute);run.currentSourceFence.requireCoverage(run.currentSourceProof.capture());run.verifiedChildRoot=index().scatterEvidenceRoot(scatter);run.verifiedOwnerOpen=index().ownerOpenSequence();
        if(run.bootVerification){
            if(scatter.seal()==null||!run.bootReadReady||cap.requiredWalSequence()<=run.verifiedOwnerOpen||cap.admission()!=FoodSourceScatterRecords.CaptureAdmission.CAPTURE_AUTHORITY||run.currentSourceProof.capture().forcedJournalSequence()<run.verifiedOwnerOpen)throw invalid("boot-current-native-proof-required");
            if(run.reconcile!=null&&run.reconcile.disposition()==FoodSourceScatterRecords.SourceDisposition.RETAIN){
                if(run.retainedCurrent==null)throw invalid("boot-retained-current-proof-required");
                var currentSource=run.retainedCurrent.requireStillCurrent(index());currentSource.requireCapture(run.currentSourceProof.capture());
                if(!cap.sourceReceipt().equals(currentSource.receipt())||!same(cap.sourceImage(),currentSource.image()))throw invalid("boot-retained-current-capture-required");
                requireSource(run,currentSource.receipt(),currentSource.image());
            }
            run.bootVerified=true;run.stage="BOOT_VERIFIED";publishPolicy(run);finish(run);return;
        }
        var seal=new FoodSourceScatterRecords.Seal(run.plan.headHash(),run.operation,run.reconcile==null?FoodSourceScatterRecords.Outcome.SCATTERED:FoodSourceScatterRecords.Outcome.RECONCILED,cap.headHash(),run.verifiedChildRoot,scatter.sourceReceipt(),run.currentSourceProof,run.currentSourceFence,scatter.latestHash(),index().sequence()+1,material);
        append(run,FoodTransactionWal.Kind.SCATTER_SEALED,run.operation,seal.encode(),()->{run.finished=true;run.stage="SEALED";publishPolicy(run);finish(run);});
    }
    boolean ownsWatch(FoodEndpointSaveWitness.Candidate candidate){if(candidate==null)return false;for(var run:published)if(candidate.watchId().equals(run.sourceWatch)||run.childWatches.containsValue(candidate.watchId())||run.cancelWatches.containsValue(candidate.watchId()))return true;return false;}
    boolean verifySave(FoodEndpointSaveWitness.Candidate candidate){
        requireThread();var run=published.stream().filter(r->candidate.watchId().equals(r.sourceWatch)||r.childWatches.containsValue(candidate.watchId())||r.cancelWatches.containsValue(candidate.watchId())).findFirst().orElse(null);if(run==null||run.scope==null||!candidate.ownerSession().equals(witness().status().session())||!witness().isLatest(candidate))return false;
        var capture=exactCapture(run,candidate);if(capture==null)return false;
        if(candidate.watchId().equals(run.sourceWatch)){
            if(run.plan==null)return candidate.target() instanceof FoodEndpointSaveWitness.Positive p&&p.expected().equals(run.baseline)&&candidate.written()!=null&&candidate.written().receipt().equals(run.baseline)&&run.before.matches(run.barrel,run.world.getRegistryManager())&&run.lease.covers(run.barrel);
            return run.sourceIntent!=null&&run.sourceIntent.capture().equals(capture.key())&&run.childrenCovered;
        }
        if(candidate.target() instanceof FoodEndpointSaveWitness.GroupNegative negative){
            var intent=run.cancelIntents.get(candidate.target().route());if(intent==null||!intent.capture().equals(capture.key())||!intent.ordinals().stream().map(o->run.plan.child(o).childUuid()).collect(java.util.stream.Collectors.toSet()).equals(negative.absent()))return false;
            var projection=FoodEndpointSnapshot.capture(negative.route().dimension(),"entities",negative.route().chunkX(),negative.route().chunkZ(),candidate.actualSnapshot().bytes(),candidate.submitted().deletion(),aggregateScope());
            return negative.absent().stream().noneMatch(projection.entities()::contains);
        }
        if(!(candidate.target() instanceof FoodEndpointSaveWitness.GroupPositive))return false;
        for(var child:retainedChildren(run))if(child.route().equals(candidate.target().route())){
            var item=candidate.scatterGroup().items().get(child.childUuid());var original=candidate.submitted().originalScatterItems().items().get(child.childUuid());
            if(item==null||original==null||!item.isFinal()||!original.isFinal()||!item.origin().equals(child.finalOrigin())||!item.receipt().equals(child.finalReceipt())||!same(item.image(),child.image()))return false;
            var live=actualItem(run,child);if(live==null||!itemState(live).held()||!same(single(live.getStack(),run.world),child.image()))return false;
        }return true;
    }
    void acceptProof(FoodEndpointSaveWitness.Candidate candidate){
        for(var run:published)if(candidate.watchId().equals(run.sourceWatch)){run.sourceProof=candidate;return;}else if(run.childWatches.containsValue(candidate.watchId())||run.cancelWatches.containsValue(candidate.watchId())){run.proofs.put(candidate.watchId(),candidate);return;}
    }
    private FoodScatterSaveEvidence.PositiveCapture evidence(Run run,FoodEndpointSaveWitness.Candidate candidate){
        var capture=exactCapture(run,candidate);if(capture==null)throw invalid("exact-capture-missing");return new FoodScatterSaveEvidence.PositiveCapture(candidate.ownerSession(),candidate.watchId(),capture.key(),candidate.writeEpoch(),candidate.syncEpoch());
    }
    private FoodScatterAdmissionScope.PendingCapture exactCapture(Run run,FoodEndpointSaveWitness.Candidate candidate){
        var stamp=candidate.submitted().admissionCapture();if(stamp==null)return null;
        var captured=run.scope.captureFor(stamp.owner().session(),stamp.captureSequence(),candidate.target().route(),candidate.actualSnapshot().bytes()).orElse(null);if(captured==null)return null;var key=captured.key();
        if(!stamp.transaction().equals(captured.capture().transaction())||!stamp.owner().dimension().equals(key.route().dimension())||!stamp.owner().storageType().equals(key.route().storageType())||stamp.chunk().x()!=key.route().chunkX()||stamp.chunk().z()!=key.route().chunkZ()||stamp.kind()!=key.kind()||stamp.byteLength()!=key.byteLength()||!stamp.admissionDigest().equals(key.admissionDigest())||!stamp.snapshotDigest().equals(key.snapshotDigest())||!key.snapshotDigest().equals(candidate.submitted().snapshotDigest()))return null;return captured;
    }
    private CompletableFuture<List<FoodScatterSaveEvidence.FenceCut>> cut(Run run,List<FoodEndpointSaveWitness.Route> routes,boolean initial,boolean finalOnly){
        return cut(run,routes,initial,finalOnly,null);
    }
    private CompletableFuture<List<FoodScatterSaveEvidence.FenceCut>> cutWithPolicy(Run run,List<FoodEndpointSaveWitness.Route> routes,java.util.function.Consumer<Map<FoodEndpointSaveWitness.Route,Long>> publication){return cut(run,routes,false,false,publication);}
    private CompletableFuture<List<FoodScatterSaveEvidence.FenceCut>> cut(Run run,List<FoodEndpointSaveWitness.Route> routes,boolean initial,boolean finalOnly,java.util.function.Consumer<Map<FoodEndpointSaveWitness.Route,Long>> publication){
        if(routes.isEmpty())return CompletableFuture.completedFuture(List.of());
        var cuts=admission().fenceScatterCaptureCutsAndPublish(routes,values->{var map=new LinkedHashMap<FoodEndpointSaveWitness.Route,Long>();for(int i=0;i<routes.size();i++)map.put(routes.get(i),values.get(i).gateCaptureSequence());
            if(initial)run.scope.recordInitialCuts(map);if(finalOnly)run.scope.recordFinalOnlyCuts(map);lastCuts=Map.copyOf(map);if(publication!=null){publication.accept(lastCuts);publishPolicy(run,false);}
        });
        if(!run.sealCuts.isEmpty()&&publication!=null)for(int i=0;i<routes.size();i++){
            var c=cuts.get(i);var route=routes.get(i);run.sealRouteFences.put(route,c.completion().toCompletableFuture().thenApply(f->{
                if(!f.session().equals(admission().status().session())||!f.dimension().equals(route.dimension())||!f.storageType().equals(route.storageType())||!Objects.equals(f.chunkX(),route.chunkX())||!Objects.equals(f.chunkZ(),route.chunkZ()))throw invalid("actual-native-fence-scope");
                return new FoodScatterSaveEvidence.FenceCut(f.session(),f.workerGeneration(),route,f.epoch(),f.submissionSequence(),c.gateCaptureSequence());
            }));
        }
        return CompletableFuture.allOf(cuts.stream().map(c->c.completion().toCompletableFuture()).toArray(CompletableFuture[]::new)).thenApply(unused->{var result=new ArrayList<FoodScatterSaveEvidence.FenceCut>();for(int i=0;i<routes.size();i++){var c=cuts.get(i);var f=c.completion().toCompletableFuture().join();var route=routes.get(i);
            if(!f.session().equals(admission().status().session())||!f.dimension().equals(route.dimension())||!f.storageType().equals(route.storageType())||!Objects.equals(f.chunkX(),route.chunkX())||!Objects.equals(f.chunkZ(),route.chunkZ()))throw invalid("actual-native-fence-scope");
            result.add(new FoodScatterSaveEvidence.FenceCut(f.session(),f.workerGeneration(),route,f.epoch(),f.submissionSequence(),c.gateCaptureSequence()));}return List.copyOf(result);});
    }
    private Map<FoodEndpointSaveWitness.Route,Long> lastCuts=Map.of();
    private Map<FoodEndpointSaveWitness.Route,Long> cuts(Run run,List<FoodEndpointSaveWitness.Route> routes){return lastCuts;}
    private static FoodScatterSaveEvidence.FenceCut findFence(List<FoodScatterSaveEvidence.FenceCut> fences,FoodEndpointSaveWitness.Route route){return fences.stream().filter(f->f.route().equals(route)).findFirst().orElseThrow(()->invalid("route-fence-missing"));}
    private void requestSource(Run run){FoodEndpointSaveRequests.requestBlockChunk(run.world,new ChunkPos(run.sourceRoute.chunkX(),run.sourceRoute.chunkZ()));witness().requestSync();run.nextSaveTick=run.tick+10;}
    private void requestChildren(Run run){for(var route:childRoutes(run))FoodEndpointSaveRequests.requestResidentChunk(run.world,new ChunkPos(route.chunkX(),route.chunkZ()));witness().requestSync();run.nextSaveTick=run.tick+10;}
    private void saveAgain(Run run){if(run.tick<run.nextSaveTick)return;if(run.stage.contains("SOURCE")||run.stage.contains("BASELINE"))requestSource(run);else requestChildren(run);}
    private void requireSource(Run run,FoodEndpointReceipt receipt,FoodInventoryImage image){if(run.world.getBlockEntity(run.barrel.getPos())!=run.barrel||run.barrel.isRemoved()||run.lease==null||!run.lease.covers(run.barrel)||!state(run.barrel).writable()||!receipt.equals(state(run.barrel).receipt())||!run.birth.equals(state(run.barrel).birth())||!image.matches(run.barrel,run.world.getRegistryManager()))throw invalid("source-current-object-image");}
    private void requireActualChild(Run run,FoodSourceScatterPlan.Child child,ItemEntity item){
        var s=itemState(item);if(item.getWorld()!=run.world||!item.isAlive()||!item.getUuid().equals(child.childUuid())||!itemRoute(run.world,item).equals(child.route())||item.hasVehicle()||!s.writable()||!Objects.equals(s.origin(),child.provisionalOrigin())&&!Objects.equals(s.origin(),child.finalOrigin())||!same(single(item.getStack(),run.world),child.image()))throw invalid("original-child-live-image-scope");
    }
    private ItemEntity actualItem(Run run,FoodSourceScatterPlan.Child child){var ref=run.items.get(child.childUuid());var item=ref==null?null:ref.get();if(item==null){var global=exposed.get(child.childUuid());item=global==null?null:global.get();}if(item==null){var entity=run.world.getEntity(child.childUuid());if(entity instanceof ItemEntity found)item=found;}if(item!=null)run.items.put(child.childUuid(),new WeakReference<>(item));return item;}
    private void requireLatest(FoodEndpointSaveWitness.Candidate candidate){if(candidate==null||!witness().isLatest(candidate))throw invalid("proof-no-longer-latest");}
    private static boolean done(CompletableFuture<?> future){if(future==null||!future.isDone())return false;future.join();return true;}
    private void append(Run run,FoodTransactionWal.Kind kind,UUID operation,byte[] bytes,Runnable next){
        var event=switch(kind){
            case SCATTER_PLAN_PART,SCATTER_PREPARED,SCATTER_CHILD_SAVED,SCATTER_RECONCILE,SCATTER_CAPTURE,SCATTER_SEALED -> {
                if(run.plan==null||!run.plan.operationId().equals(operation))throw invalid("scatter-event-operation");
                yield FoodSourceScatterRecords.scatterEvent(run.plan,kind,bytes);
            }
            default -> FoodTransactionWal.Event.capture(kind,operation,null,bytes);
        };
        service.scatterAppend(event,run.reservation,next);
    }
    private void finish(Run run){for(var watch:run.childWatches.values())witness().unwatch(watch);for(var watch:run.cancelWatches.values())witness().unwatch(watch);if(run.sourceWatch!=null)witness().unwatch(run.sourceWatch);run.childWatches.clear();run.cancelWatches.clear();if(run.lease!=null){if(run.barrel!=null&&FoodEndpointQuarantine.lease(service.scatterServer(),run.barrel)==run.lease)FoodEndpointQuarantine.releaseVerified(service.scatterServer(),run.barrel);else run.lease.close();run.lease=null;}if(run.reservation!=null){service.scatterWal().releaseReservation(run.reservation);run.reservation=null;}if(active==run){active=runs.values().stream().filter(r->r!=run&&r.bootVerification&&!r.bootVerified).findFirst().orElse(null);}}
    private void finishCancelled(Run run){run.stage="CANCELLED_BEFORE_NATIVE";run.finished=true;finish(run);runs.remove(run.operation);publish();}
    void release(){for(var run:runs.values())if(run.lease!=null){run.lease.close();run.lease=null;}NATIVE.remove();}
    void drainBeforeShutdown(){
        requireThread();if(active==null)return;long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(60);
        try{service.scatterServer().runTasks(()->{if(System.nanoTime()>=deadline)throw invalid("shutdown-timeout");if(admission().status().firstFault()!=null||service.scatterLifetime().failureCause()!=null)throw invalid("shutdown-owner-fault");service.scatterApplyAck();if(!service.scatterWriterBusy()){for(var proof:witness().drain(32))if(proof.result().equals("SYNCED"))acceptProof(proof.candidate());advance(false);}return active==null;});}
        catch(RuntimeException failed){service.scatterFault("SCATTER_SHUTDOWN_FAILED");throw failed;}
    }
    public Object status(){
        var rows=new ArrayList<Object>();for(var run:published){var row=new LinkedHashMap<String,Object>();row.put("operation",run.operation);row.put("stage",run.stage);row.put("nativeExecuted",run.nativeCompleted);row.put("sealed",run.finished&&run.plan!=null);row.put("recovery",run.recovery);row.put("planHash",run.plan==null?null:run.plan.headHash());row.put("children",run.plan==null?run.members.size():run.plan.childCount());row.put("scope",run.scope==null?null:run.scope.status());row.put("sourceClosingCut",run.sourceClosingCut);row.put("sealCuts",run.sealCuts);row.put("nativeInitial",run.nativeInitial);row.put("sourceBaselineProof",run.baselineProof);row.put("sourceBaselineFence",run.baselineFence);row.put("childGroups",run.childWatches.size());row.put("latestGroupProofs",run.proofs.values().stream().map(c->Map.of("watch",c.watchId(),"route",c.target().route(),"digest",c.actualSnapshot().digest(),"writeEpoch",c.writeEpoch(),"syncEpoch",c.syncEpoch())).toList());row.put("bootVerification",run.bootVerification);row.put("bootVerified",run.bootVerified);row.put("verifiedOwnerOpen",run.verifiedOwnerOpen);row.put("readEvidence",run.readResult==null?null:run.readResult.evidence());row.put("currentSourceEvidence",run.currentSourceProof==null?null:Map.of("proof",run.currentSourceProof,"fence",run.currentSourceFence,"intentHash",run.sourceIntent.headHash(),"childEvidenceRoot",run.verifiedChildRoot,"ownerOpenSequence",run.verifiedOwnerOpen));row.put("sourceIntent",run.sourceIntent==null?null:run.sourceIntent.headHash());row.put("sourceProof",run.sourceProof==null?null:Map.of("watch",run.sourceProof.watchId(),"writeEpoch",run.sourceProof.writeEpoch(),"syncEpoch",run.sourceProof.syncEpoch()));
            if(run.reconcile!=null){row.put("persisted",run.reconcile.persisted());row.put("cancelled",run.reconcile.cancelled());row.put("destroyed",run.reconcile.destroyed());row.put("reconcileHash",run.reconcile.headHash());row.put("sourceDisposition",run.reconcile.disposition());row.put("materialDisposition",run.reconcile.materialDisposition());row.put("sourceMaterialDestroyed",run.finished&&run.reconcile.materialDisposition()==FoodSourceScatterRecords.MaterialDisposition.DESTROY_SOURCE);}
            row.put("currentSourceAuthority",run.retainedCurrent==null?null:Map.of("receipt",run.retainedCurrent.receipt(),"birth",run.retainedCurrent.birth(),"imageDigest",run.retainedCurrent.image().digest(),"requiredAuthoritySequence",run.retainedCurrent.requiredAuthoritySequence(),"ownerOpenSequence",run.retainedCurrent.ownerOpenSequence(),"historical",run.retainedCurrent.historical(),"originalAfterHeadHash",run.retainedCurrent.originalAfter().headHash(),"originalSealHash",run.retainedCurrent.originalSealHash()));
            row.put("actualCaptureKeys",run.scope==null?List.of():run.scope.captureKeys());rows.add(row);}
        return Map.of("active",active!=null,"paused",service.scatterPaused(),"failure",service.scatterFailure(),"worldFrozen",service.scatterServer().getTickManager().isFrozen(),"operations",rows,"apiRequests",0,"childSuccessorsImplemented",false);
    }
    public Object syncProvisional(){
        requireThread();var run=active;if(run==null||run.plan==null||!service.scatterPaused()||!run.stage.equals("INSTALL_FINAL"))throw invalid("partial-sync-checkpoint-required");
        var matches=new ArrayList<FoodScatterAdmissionScope.PendingCapture>();for(var captured:run.scope.observedCaptures())if(captured.key().route().storageType().equals("entities")){
            var projected=FoodEndpointSnapshot.capture(captured.key().route().dimension(),"entities",captured.key().route().chunkX(),captured.key().route().chunkZ(),captured.capture().payload(),captured.capture().kind()==OrderedSaveAdmission.Kind.DELETION,aggregateScope());
            var own=projected.scatterItems().items().values().stream().filter(i->i.origin().scatterOperation().equals(run.operation)).toList();
            if(!own.isEmpty()&&own.stream().allMatch(i->i.origin().provisional())&&own.stream().filter(i->i.origin().role()==FoodScatterItemOrigin.Role.INVENTORY_SPLIT).count()==captureAfter)matches.add(captured);
        }
        if(matches.size()!=1)throw invalid("partial-original-capture-not-unique");var captured=matches.getFirst();admission().syncCapturePrefix(captured.capture());
        return Map.of("requested",true,"operation",run.operation,"capture",captured.key(),"scope","real-original-prefix-sync-request-not-proof");
    }
    public Object captureAfter(int ordinal){requireThread();if(active!=null||ordinal<0||ordinal>270)throw invalid("capture-after-invalid-or-busy");captureAfter=ordinal;return Map.of("captureAfterInventoryOrdinal",ordinal,"fixture",true,"apiRequests",0);}
    private FoodTransactionJournalIndex index(){return service.scatterIndex();}
    private FoodSaveAdmissionBridge.Session admission(){return service.scatterAdmission();}
    private FoodEndpointSaveWitness.Session witness(){return service.scatterWitness();}
    private void requireThread(){if(!service.scatterServer().isOnThread())throw invalid("server-thread-required");}
    private ServerWorld world(String dimension){for(var world:service.scatterServer().getWorlds())if(world.getRegistryKey().getValue().toString().equals(dimension))return world;throw invalid("dimension-unavailable");}
    private static FoodEndpointState state(BarrelBlockEntity barrel){return ((FoodEndpointAccess)barrel).jev$foodEndpointState();}
    private static FoodScatterItemState itemState(ItemEntity item){return ((FoodScatterItemAccess)item).jev$scatterItemState();}
    private static FoodInventoryImage single(ItemStack stack,ServerWorld world){return FoodInventoryImage.fromStacks(List.of(stack),world.getRegistryManager());}
    private static boolean same(FoodInventoryImage a,FoodInventoryImage b){return a!=null&&b!=null&&Arrays.equals(a.bytes(),b.bytes());}
    private static FoodEndpointSaveWitness.Route sourceRoute(ServerWorld world,BlockPos pos){return new FoodEndpointSaveWitness.Route(world.getRegistryKey().getValue().toString(),"chunk",pos.getX()>>4,pos.getZ()>>4);}
    private static FoodEndpointSaveWitness.Route itemRoute(ServerWorld world,ItemEntity item){var pos=item.getBlockPos();return new FoodEndpointSaveWitness.Route(world.getRegistryKey().getValue().toString(),"entities",pos.getX()>>4,pos.getZ()>>4);}
    private static FoodEndpointSaveWitness.Route route(OrderedSaveAdmission.Capture c){return new FoodEndpointSaveWitness.Route(c.owner().dimension(),c.owner().storageType(),c.chunk().x(),c.chunk().z());}
    private static boolean sourceAbsent(FoodEndpointSnapshot.Projection projection,FoodEndpointReceipt.Identity source){return projection.blockEntities().stream().noneMatch(p->p.x()==source.x()&&p.y()==source.y()&&p.z()==source.z());}
    private static IllegalStateException invalid(String reason){return new IllegalStateException("food-scatter-"+reason);}
}
