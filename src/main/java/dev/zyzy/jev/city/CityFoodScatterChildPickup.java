package dev.zyzy.jev.city;

import dev.zyzy.jev.city.durability.*;
import java.lang.ref.WeakReference;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.ChunkPos;

/** One whole original child into one real registered resident. No cargo is
 * constructed from a WAL image; recovery and fresh requests use the same legs. */
final class CityFoodScatterChildPickup {
    private final CityFoodTransactionService service;
    private volatile Run active;
    private volatile List<Run> published=List.of();
    private final List<Run> runs=new ArrayList<>();
    private final ArrayDeque<Run> deathBootQueue=new ArrayDeque<>();
    private static final class Run {
        final UUID tx,operation;
        ServerWorld world;
        FoodScatterChildPickupPlan plan;
        FoodScatterItemOrigin origin;
        FoodEndpointReceipt sourceBefore,targetBefore;
        FoodEndpointBirth birth;
        FoodInventoryImage sourceImage,targetImage,targetAfter;
        FoodEndpointSaveWitness.Route sourceRoute,targetRoute;
        double sx,sy,sz,txPos,ty,tz;
        String provider,stage="WAIT_INITIAL";
        long generation,tick,nextSave;
        WeakReference<ItemEntity> source=new WeakReference<>(null);
        WeakReference<VillagerEntity> target=new WeakReference<>(null);
        FoodInventoryGuard.Lease lease;
        FoodTransactionWal.Reservation reservation;
        FoodScatterAdmissionScope scope;
        CompletableFuture<List<FoodScatterSaveEvidence.FenceCut>> fence;
        Map<FoodEndpointSaveWitness.Route,Long> lastCuts=Map.of();
        Map<FoodEndpointSaveWitness.Route,Long> mutationCuts=Map.of();
        Map<FoodEndpointSaveWitness.Route,Long> closingCuts=Map.of();
        UUID sourceWatch,targetWatch;
        FoodEndpointSaveWitness.Candidate sourceProof,targetProof;
        final Map<FoodScatterSaveEvidence.CaptureKey,EnumSet<FoodScatterChildPickupRecords.CaptureRole>> intents=new LinkedHashMap<>();
        CompletableFuture<FoodScatterChildPickupRecoveryReads.Result> read;
        CompletableFuture<Void> readVerified;
        FoodScatterChildPickupRecoveryReads.Result readResult;
        boolean recovery,inserted,removed,finished,baselineInstalled;
        FoodEndpointAnchorRecord baseline;
        FoodScatterChildAuthorityProjection.PreflightBaseline preflightBaseline;
        boolean deathHandoff,deathTail,appendPending,deathBoot,deathReadReady,deathSettling,deathBindWaited;
        VillagerEntity deathTarget;
        FoodTransactionWal.Event inFlight;
        FoodActiveChildPickupDeathContext deathContext;
        FoodActiveChildPickupDeathPlan deathPlan;
        FoodActiveChildPickupDeathRecords.SourceAuthority deathSourceAuthority;
        Map<FoodEndpointSaveWitness.Route,Long> deathStartCuts=Map.of();
        FoodActiveChildPickupDeathCaptureBoundary deathClosing=FoodActiveChildPickupDeathCaptureBoundary.open();
        final Map<FoodScatterSaveEvidence.CaptureKey,EnumSet<FoodActiveChildPickupDeathRecords.Role>> deathIntents=new LinkedHashMap<>();
        CompletableFuture<FoodActiveChildPickupDeathRecoveryReads.Result> deathRead;
        FoodActiveChildPickupDeathRecoveryReads.Result deathReadResult;
        CompletableFuture<FoodActiveChildPickupDeathRecoveryReads.Result> deathReadVerified;
        FoodActiveChildPickupDeathRecoveryReads.ReadCycle deathReadCycle;
        Run(UUID tx,UUID operation){this.tx=tx;this.operation=operation;}
        List<FoodEndpointSaveWitness.Route> routes(){return sourceRoute.equals(targetRoute)?List.of(sourceRoute):List.of(sourceRoute,targetRoute);}
    }
    CityFoodScatterChildPickup(CityFoodTransactionService service){this.service=service;}
    /** Pure immutable preflight facts. Constructing this requests no save or lease. */
    record Preflight(FoodScatterItemOrigin origin,FoodEndpointReceipt sourceBefore,FoodInventoryImage sourceImage,
            FoodEndpointReceipt targetBefore,FoodEndpointBirth targetBirth,FoodInventoryImage targetImage,
            FoodInventoryImage targetAfter,FoodEndpointRouteHead targetHead,FoodEndpointSaveWitness.Route sourceRoute,
            double sx,double sy,double sz,double tx,double ty,double tz) { }
    boolean active(){return active!=null;}
    boolean holds(VillagerEntity resident){var run=active;return run!=null&&run.target.get()==resident&&!run.finished;}
    /** HEAD stops business progression; original ACKs still enter the index. */
    boolean beginDeath(ServerWorld world,VillagerEntity resident){
        requireThread();var run=active;
        if(run==null||run.finished||run.world!=world||run.target.get()!=resident||world.getEntity(resident.getUuid())!=resident)return false;
        if(run.deathHandoff)return true;
        if(resident.getHealth()>0||resident.hasPassengers()||resident.hasVehicle())throw invalid("death-head-object");
        run.deathHandoff=true;run.deathTarget=resident;run.stage="DEATH_ACK_DRAIN";service.scatterReleaseChildDeathPause();
        run.fence=CityFoodScatterOwnerEvidence.cut(service,run.routes(),cuts->{run.lastCuts=cuts;run.deathStartCuts=cuts;publishPolicy(run,false);});
        run.scope.refresh();return true;
    }
    boolean deathTail(ServerWorld world,VillagerEntity resident){
        requireThread();var run=active;if(run==null||!run.deathHandoff||run.world!=world||run.target.get()!=resident)return false;
        if(resident.getHealth()>0)throw invalid("death-tail-health");run.deathTail=true;publishPolicy(run);return true;
    }
    Object request(ServerWorld world,VillagerEntity resident,ItemEntity source,String provider,long generation){
        requireThread();service.scatterRequireIdle();
        if(!Set.of("jev","jev-test").contains(provider)||generation<0||world!=service.scatterServer().getOverworld()
                ||world.getEntity(resident.getUuid())!=resident||world.getEntity(source.getUuid())!=source)throw invalid("request-scope");
        var read=inspect(world,resident,source);
        var early=FoodEndpointQuarantine.lease(service.scatterServer(),resident.getInventory());
        var run=new Run(UUID.randomUUID(),UUID.randomUUID());run.world=world;run.origin=read.origin();run.sourceBefore=read.sourceBefore();run.sourceImage=read.sourceImage();
        run.targetBefore=read.targetBefore();run.birth=read.targetBirth();run.targetImage=read.targetImage();run.targetAfter=read.targetAfter();run.sourceRoute=read.sourceRoute();run.targetRoute=read.targetHead().route();
        run.sx=read.sx();run.sy=read.sy();run.sz=read.sz();run.txPos=read.tx();run.ty=read.ty();run.tz=read.tz();
        run.source=new WeakReference<>(source);run.target=new WeakReference<>(resident);run.provider=provider;run.generation=generation;
        run.reservation=service.scatterWal().reserve(run.tx);
        try {
            run.lease=early==null?FoodInventoryGuard.acquire(service.scatterOwner(),run.tx,resident.getInventory())
                    :FoodEndpointQuarantine.transferVerified(service.scatterServer(),resident.getInventory(),early,service.scatterOwner(),run.tx);
            run.scope=new FoodScatterAdmissionScope(run.tx,admission().status().session(),Set.copyOf(run.routes()),service.scatterLifetime());
            runs.add(run);active=run;published=List.copyOf(runs);
            run.fence=cut(run,true);publishPolicy(run);run.scope.attachInitialFence(run.fence);run.scope.refresh();
        }catch(RuntimeException failure){if(active==run)service.scatterFault("CHILD_PICKUP_INITIAL_FAILED:"+failure.getMessage());
            else{if(run.lease!=null)run.lease.close();service.scatterWal().releaseReservation(run.reservation);}throw failure;}
        return Map.of("transaction",run.tx,"source",source.getUuid(),"target",resident.getUuid(),"provider",provider,"generation",generation,"whole",true,"stage",run.stage);
    }
    Preflight inspect(ServerWorld world,VillagerEntity resident,ItemEntity source){
        return inspectReadFacts(world,resident,source,false);
    }
    /** Same current financial/native facts as pickup, without requiring arrival
     * inside the native pickup box. No lease is created or transferred. */
    Preflight inspectApproach(ServerWorld world,VillagerEntity resident,ItemEntity source){
        return inspectReadFacts(world,resident,source,true);
    }
    private Preflight inspectReadFacts(ServerWorld world,VillagerEntity resident,ItemEntity source,boolean approach){
        requireThread();service.scatterRequireIdle();
        if(world!=service.scatterServer().getOverworld()||world.getEntity(resident.getUuid())!=resident
                ||world.getEntity(source.getUuid())!=source)throw invalid("read-scope");
        var s=itemState(source);var known=index().endpoint(resident.getUuid());var born=index().birth(resident.getUuid());var head=index().routeHead(resident.getUuid());
        if(!s.writable()||!s.held()||s.origin()==null||!s.origin().isFinal()||s.origin().role()!=FoodScatterItemOrigin.Role.INVENTORY_SPLIT
                ||!service.scatterChildParentVerified(source.getUuid())||!index().childSourceAvailable(source.getUuid())
                ||known==null||born==null||head==null||known.activeTransaction()!=null||index().death(resident.getUuid())!=null
                ||index().migrationActive(resident.getUuid())||index().markerRetirementActive(resident.getUuid())||index().activeCount()!=0
                ||!state(resident).writable()||!born.birth().equals(state(resident).birth())||!known.receipt().equals(state(resident).receipt())
                ||!head.route().equals(route(world,resident.getBlockPos().getX()>>4,resident.getBlockPos().getZ()>>4))
                ||state(resident).hasCancellationEvidence()||s.endpoint().hasCancellationEvidence()
                ||!known.receipt().identity().cityId().equals(s.origin().sourceIdentity().cityId())
                ||resident.hasVehicle()||resident.hasPassengers()||source.hasVehicle()||source.hasPassengers())throw invalid("request-current-authority");
        var early=FoodEndpointQuarantine.lease(service.scatterServer(),resident.getInventory());
        if(!(approach?FoodScatterChildPickupMutation.readonlyApproachProbe(resident,source,early)
                :FoodScatterChildPickupMutation.probe(resident,source,early)))throw invalid("native-eligibility");
        var targetImage=FoodInventoryImage.capture(resident.getInventory(),world.getRegistryManager());
        if(!known.historical()&&!same(known.image(),targetImage))throw invalid("target-current-image");
        var sourceImage=FoodInventoryImage.fromStacks(List.of(source.getStack()),world.getRegistryManager());
        var after=FoodScatterWholePickup.targetAfter(sourceImage,targetImage,world.getRegistryManager()).orElseThrow(()->invalid("whole-capacity"));
        var child=index().scatterChildPlan(source.getUuid());
        if(child==null||!s.origin().equals(child.finalOrigin())||!s.endpoint().receipt().equals(child.finalReceipt())||!same(sourceImage,child.image())
                ||Double.compare(source.getX(),child.x())!=0||Double.compare(source.getY(),child.y())!=0||Double.compare(source.getZ(),child.z())!=0)throw invalid("original-cargo");
        return new Preflight(s.origin(),s.endpoint().receipt(),sourceImage,known.receipt(),born.birth(),targetImage,after,head,
                child.route(),source.getX(),source.getY(),source.getZ(),resident.getX(),resident.getY(),resident.getZ());
    }
    UUID requestChoice(ServerWorld world,VillagerEntity resident,ItemEntity source,String provider,long generation){
        @SuppressWarnings("unchecked") var result=(Map<String,Object>)request(world,resident,source,provider,generation);
        return (UUID)result.get("transaction");
    }
    void installRecovery(){
        requireThread();for(var pickup:index().childPickups().values())if(pickup.active()&&pickup.death()==null){
            if(active!=null)throw invalid("multiple-active-owners");var p=pickup.plan();var run=new Run(p.transactionId(),p.operationId());run.plan=p;run.recovery=true;
            run.world=world(p.sourceRoute().dimension());if(run.world!=service.scatterServer().getOverworld())throw invalid("recovery-dimension");
            run.origin=p.originalOrigin();run.sourceBefore=p.sourceBefore();run.sourceImage=p.sourceBeforeImage();run.targetBefore=p.targetBefore();run.birth=p.targetBirth();
            run.targetImage=p.targetBeforeImage();run.targetAfter=p.targetAfterImage();run.sourceRoute=p.sourceRoute();run.targetRoute=p.targetRoute();
            run.sx=p.sourceX();run.sy=p.sourceY();run.sz=p.sourceZ();run.txPos=p.targetX();run.ty=p.targetY();run.tz=p.targetZ();run.provider=p.provider();run.generation=p.controllerGeneration();
            run.stage="RECOVERY_INITIAL";runs.add(run);active=run;
        }
        for(var deathTx:FoodActiveChildPickupDeathRecoveryOrder.pending(index())){
            var pickup=index().childPickup(deathTx);
            var p=pickup.plan();var r=new Run(p.transactionId(),p.operationId());r.plan=p;r.world=world(p.sourceRoute().dimension());
            r.origin=p.originalOrigin();r.sourceBefore=p.sourceBefore();r.sourceImage=p.sourceBeforeImage();r.targetBefore=p.targetBefore();r.birth=p.targetBirth();
            r.targetImage=p.targetBeforeImage();r.targetAfter=p.targetAfterImage();r.sourceRoute=p.sourceRoute();r.targetRoute=p.targetRoute();
            r.sx=p.sourceX();r.sy=p.sourceY();r.sz=p.sourceZ();r.txPos=p.targetX();r.ty=p.targetY();r.tz=p.targetZ();
            r.provider=p.provider();r.generation=p.controllerGeneration();r.deathPlan=pickup.death().plan();r.deathContext=r.deathPlan.context();
            r.deathBoot=pickup.death().seal()!=null;r.recovery=true;r.stage="DEATH_RECOVERY_INITIAL";runs.add(r);deathBootQueue.add(r);
        }
        if(active==null&&!deathBootQueue.isEmpty())active=deathBootQueue.remove();published=List.copyOf(runs);
    }
    void openRecovery(){requireThread();if(active==null)return;var run=active;run.reservation=service.scatterWal().reserve(run.tx);
        run.scope=new FoodScatterAdmissionScope(run.tx,admission().status().session(),Set.copyOf(run.routes()),service.scatterLifetime());
        run.fence=cut(run,true);publishPolicy(run);run.scope.attachInitialFence(run.fence);run.scope.refresh();}
    boolean requiresAdmission(String dimension,String type,int x,int z,NbtCompound raw){var r=active;return r!=null&&r.scope!=null&&r.scope.requiresAdmission(dimension,type,x,z);}
    CompletionStage<OrderedSaveAdmission.Permit> authorize(OrderedSaveAdmission.Capture capture,long forced){var r=active;
        return r!=null&&r.scope!=null&&r.routes().contains(CityFoodScatterOwnerEvidence.route(capture))?r.scope.authorize(capture,forced):null;}
    private void publishPolicy(Run run){publishPolicy(run,true);}
    private void publishPolicy(Run run,boolean refresh){
        if(run.deathHandoff||run.deathPlan!=null){publishDeathPolicy(run,refresh);return;}
        var forced=index();var scope=service.scatterRegisteredScope();var latest=FoodScatterChildAuthorityProjection.freeze(forced);
        var others=service.scatterOtherValidator(scope,Set.of(run.birth.identity().endpointId()));var p=run.plan;
        var authority=p==null?null:forced.childPickup(run.tx);var committed=authority==null?null:authority.committed();
        var recovery=run.recovery;var inserted=run.inserted;var removed=run.removed;var baseline=run.baseline;
        var before=run.targetBefore;var beforeImage=run.targetImage;var src=run.sourceBefore;var srcImage=run.sourceImage;var origin=run.origin;
        var sr=run.sourceRoute;var tr=run.targetRoute;var birth=run.birth;var cuts=run.mutationCuts;var closing=run.closingCuts;var preflight=run.preflightBaseline;var intentCopy=new LinkedHashMap<FoodScatterSaveEvidence.CaptureKey,Set<FoodScatterChildPickupRecords.CaptureRole>>();
        run.intents.forEach((key,value)->intentCopy.put(key,Set.copyOf(value)));var intents=Map.copyOf(intentCopy);long seq=forced.sequence();
        run.scope.publishPolicy(new FoodScatterAdmissionScope.Policy(p==null?0:p.requiredWalSequence(),false,(capture,key,boundary)->{
            var r=CityFoodScatterOwnerEvidence.route(capture);var raw=capture.payload();
            var projection=FoodEndpointSnapshot.capture(r.dimension(),r.storageType(),r.chunkX(),r.chunkZ(),raw,capture.kind()==OrderedSaveAdmission.Kind.DELETION,scope);
            others.accept(capture);
            if(authority!=null&&authority.seal()!=null){latest.requireSealedRoute(forced,r,projection);return decision(FoodScatterAdmissionScope.Mode.FINAL,seq);}
            if(!closing.isEmpty()&&key.captureSequence()>closing.getOrDefault(r,-1L))return FoodScatterAdmissionScope.Decision.waitForProof();
            if(authority==null){
                if(preflight!=null&&forced.endpoint(preflight.heldBefore().identity().endpointId()).receipt().equals(preflight.forcedBaseline().receipt())){
                    if(r.equals(preflight.route())&&projection.endpoints().stream().anyMatch(e->e.receipt().equals(preflight.heldBefore()))
                            &&key.captureSequence()>preflight.installCuts().get(r))return FoodScatterAdmissionScope.Decision.waitForProof();
                    latest.requirePreflightRoute(forced,r,projection,key,preflight);
                }
                else latest.requireSealedRoute(forced,r,projection);
            }else latest.requireForeignRoute(forced,r,projection,run.tx);
            boolean prefix=key.captureSequence()<=boundary.initialCuts().getOrDefault(r,0L);
            if(recovery&&!inserted&&!removed){
                // Loading old physical legs is allowed only while the original
                // cut drains; all later writes await the real persisted scan.
                if(prefix){requireRecoveryRaw(authority,projection,r);return decision(FoodScatterAdmissionScope.Mode.PREFIX,seq);}
                return FoodScatterAdmissionScope.Decision.waitForProof();
            }
            boolean hasSource=projection.entities().contains(origin.childUuid());
            if(r.equals(sr)&&hasSource)requireSourceRaw(projection,origin,src,srcImage);
            if(r.equals(sr)&&!hasSource&&(!removed||committed==null||authority.sourceIntent()==null))throw invalid("source-missing-before-removal");
            if(r.equals(tr)){
                var endpoint=projection.endpoints().stream().filter(e->e.receipt().identity().endpointId().equals(birth.identity().endpointId())).findFirst().orElseThrow(()->invalid("target-absent"));
                if(!inserted){
                    var expected=before;
                    boolean heldBaseline=preflight!=null&&endpoint.receipt().equals(preflight.heldBefore())&&key.captureSequence()<=preflight.installCuts().getOrDefault(r,-1L);
                    if(!endpoint.receipt().equals(expected)&&!heldBaseline||!same(endpoint.image(),beforeImage)||projection.births().stream().noneMatch(b->b.birth().equals(birth)))throw invalid("target-before-capture");
                }else if(endpoint.receipt().equals(before)&&key.captureSequence()<=cuts.getOrDefault(r,0L)&&same(endpoint.image(),beforeImage)){
                    if(r.equals(sr)&&!hasSource)throw invalid("old-target-before-source-absent");
                    return decision(FoodScatterAdmissionScope.Mode.TRANSITION,seq);
                }else{
                    if(authority.sourceIntent()==null)FoodScatterChildPickupCapture.targetAfter(p,committed.requiredWalSequence(),key,raw,scope);
                    else FoodScatterChildPickupCapture.targetAfterRemovalIntent(authority,key,raw,scope);
                    if(!intents.getOrDefault(key,Set.of()).contains(FoodScatterChildPickupRecords.CaptureRole.TARGET_AFTER))return FoodScatterAdmissionScope.Decision.waitForProof();
                }
            }
            if(removed&&r.equals(sr)){
                if(hasSource){if(key.captureSequence()<=cuts.getOrDefault(r,0L))return decision(FoodScatterAdmissionScope.Mode.TRANSITION,seq);throw invalid("original-source-revived");}
                FoodScatterChildPickupCapture.sourceAbsent(p,committed.requiredWalSequence(),key,raw,scope);
                if(!intents.getOrDefault(key,Set.of()).contains(FoodScatterChildPickupRecords.CaptureRole.SOURCE_ABSENCE))return FoodScatterAdmissionScope.Decision.waitForProof();
            }
            if(prefix)return decision(FoodScatterAdmissionScope.Mode.PREFIX,seq);
            if(p==null){if(!boundary.initialFenceDone())return FoodScatterAdmissionScope.Decision.waitForProof();return decision(FoodScatterAdmissionScope.Mode.QUIET,seq);}
            return decision(FoodScatterAdmissionScope.Mode.TRANSITION,seq);
        }));if(refresh)run.scope.refresh();
    }
    void advance(boolean paused){
        requireThread();var run=active;if(run==null)return;run.tick++;
        if(run.scope.failureCause()!=null)throw invalid("admission-fault");
        if(run.deathHandoff||run.deathPlan!=null){advanceDeath(run,paused);return;}
        if(forceCapture(run))return;
        if(paused&&!service.scatterStopping())return;
        switch(run.stage){
            case "WAIT_INITIAL"->{if(!done(run.fence))return;requireLiveBefore(run);var known=index().endpoint(run.birth.identity().endpointId());
                if(known.historical()){
                    var b=run.targetBefore;var op=UUID.randomUUID();var receipt=FoodEndpointReceipt.create(index().journalId(),b.identity(),b.revision()+1,op,op,FoodEndpointReceipt.Phase.BASELINE,b.headHash(),run.targetImage.digest(),index().sequence()+1);
                    run.baseline=new FoodEndpointAnchorRecord(receipt,run.targetImage,run.birth);
                    run.fence=CityFoodScatterOwnerEvidence.cut(service,run.routes(),cuts->{run.lastCuts=cuts;
                        run.preflightBaseline=new FoodScatterChildAuthorityProjection.PreflightBaseline(b,run.baseline,run.targetRoute,cuts);});
                    run.stage="BASELINE_FORCE";
                }else{watchBefore(run);run.stage="WAIT_BEFORE";requestSave(run);}}
            case "BASELINE_FORCE"->{if(!done(run.fence))return;var b=run.targetBefore;var receipt=run.baseline.receipt();var op=receipt.operationId();
                    appendRaw(run,FoodTransactionWal.Event.capture(FoodTransactionWal.Kind.ANCHOR,op,null,run.baseline.encode()),()->{
                        requireLiveBefore(run);run.fence=CityFoodScatterOwnerEvidence.cut(service,run.routes(),cuts->{run.lastCuts=cuts;
                            run.preflightBaseline=new FoodScatterChildAuthorityProjection.PreflightBaseline(b,run.baseline,run.targetRoute,cuts);publishPolicy(run,false);});
                        FoodInventoryGuard.withEndpointLease(run.lease,run.target.get().getInventory(),()->state(run.target.get()).apply(receipt));
                        run.targetBefore=receipt;run.baselineInstalled=true;run.baseline=null;publishPolicy(run);run.stage="BASELINE_DRAIN";
                    });
            }
            case "BASELINE_DRAIN"->{if(!done(run.fence))return;run.preflightBaseline=null;publishPolicy(run);watchBefore(run);run.stage="WAIT_BEFORE";requestSave(run);}
            case "WAIT_BEFORE"->{if(!latest(run.sourceProof)||!latest(run.targetProof)){saveAgain(run);return;}
                run.fence=cut(run,false);run.stage="BEFORE_FENCE";}
            case "BEFORE_FENCE"->{if(!done(run.fence))return;if(!latest(run.sourceProof)||!latest(run.targetProof)){run.stage="WAIT_BEFORE";return;}
                var sp=CityFoodScatterOwnerEvidence.proof(run.scope,run.sourceProof);var tp=CityFoodScatterOwnerEvidence.proof(run.scope,run.targetProof);
                var sf=CityFoodScatterOwnerEvidence.findFence(run.fence.join(),run.sourceRoute);var tf=CityFoodScatterOwnerEvidence.findFence(run.fence.join(),run.targetRoute);
                if(sf.gateCaptureCut()<sp.capture().captureSequence()||tf.gateCaptureCut()<tp.capture().captureSequence()){run.stage="WAIT_BEFORE";return;}
                requireLiveBefore(run);run.plan=new FoodScatterChildPickupPlan(run.tx,run.operation,run.origin,run.sourceBefore,run.sourceImage,FoodInventoryImage.fromStacks(List.of(ItemStack.EMPTY),run.world.getRegistryManager()),run.sourceRoute,run.sx,run.sy,run.sz,run.birth,run.targetBefore,run.targetImage,run.targetAfter,run.targetRoute,run.txPos,run.ty,run.tz,new FoodScatterChildPickupPlan.BeforeCapture(sp,sf),new FoodScatterChildPickupPlan.BeforeCapture(tp,tf),run.provider,run.generation,index().sequence()+1);
                FoodScatterChildPickupCapture.before(run.plan,run.sourceProof.actualSnapshot().bytes(),run.targetProof.actualSnapshot().bytes(),service.scatterRegisteredScope());
                if(service.scatterCheckpoint("CHILD_PICKUP_BEFORE_PREPARED"))return;
                append(run,FoodTransactionWal.Kind.CHILD_PICKUP_PREPARED,run.plan.encode(),()->{publishPolicy(run);run.stage="COMMIT";});}
            case "COMMIT"->{var c=FoodScatterChildPickupRecords.Committed.create(run.plan,index().sequence()+1);
                append(run,FoodTransactionWal.Kind.CHILD_PICKUP_COMMITTED,c.encode(),()->{publishPolicy(run);run.stage="INSERT_CUT";});}
            case "INSERT_CUT"->{run.fence=cut(run,false);run.stage="INSERT_DRAIN";}
            case "INSERT_DRAIN"->{if(!quiescent(run))return;if(service.scatterCheckpoint("CHILD_PICKUP_BEFORE_TARGET_APPLY"))return;
                requireLiveBefore(run);run.mutationCuts=run.lastCuts;
                FoodScatterChildPickupMutation.insert(run.target.get(),run.source.get(),run.lease,run.plan,this::index,index().childPickup(run.tx).latestHash());
                run.inserted=true;publishPolicy(run);watchAfter(run);run.stage="WAIT_TARGET";requestSave(run);}
            case "WAIT_TARGET"->{if(!latest(run.targetProof)){saveAgain(run);return;}run.fence=cut(run,false);run.stage="TARGET_FENCE";}
            case "TARGET_FENCE"->{if(!done(run.fence))return;if(!latest(run.targetProof)){run.stage="WAIT_TARGET";return;}
                var proof=CityFoodScatterOwnerEvidence.proof(run.scope,run.targetProof);var fence=CityFoodScatterOwnerEvidence.findFence(run.fence.join(),run.targetRoute);
                if(fence.gateCaptureCut()<proof.capture().captureSequence()){run.stage="WAIT_TARGET";return;}var current=index().childPickup(run.tx);
                if(service.scatterCheckpoint("CHILD_PICKUP_TARGET_SAVED_BEFORE_SOURCE_INTENT"))return;
                var saved=FoodScatterChildPickupRecords.TargetSaved.create(run.plan,current.committed(),proof,fence,current.latestHash(),index().sequence()+1);
                append(run,FoodTransactionWal.Kind.CHILD_PICKUP_TARGET_SAVED,saved.encode(),()->{publishPolicy(run);run.stage=current.sourceIntent()==null?"SOURCE_INTENT":"REMOVE_CUT";});}
            case "SOURCE_INTENT"->{if(service.scatterCheckpoint("CHILD_PICKUP_SOURCE_INTENT_BEFORE_FORCE"))return;var current=index().childPickup(run.tx);var intent=FoodScatterChildPickupRecords.SourceIntent.create(run.plan,current.committed(),current.latestTargetSaved(),current.latestHash(),index().sequence()+1);
                append(run,FoodTransactionWal.Kind.CHILD_PICKUP_SOURCE_INTENT,intent.encode(),()->{publishPolicy(run);run.stage="REMOVE_CUT";});}
            case "REMOVE_CUT"->{run.fence=cut(run,false);run.stage="REMOVE_DRAIN";}
            case "REMOVE_DRAIN"->{if(!quiescent(run))return;run.mutationCuts=run.lastCuts;
                if(!run.removed){FoodScatterChildPickupMutation.remove(run.target.get(),run.source.get(),run.lease,run.plan,this::index,index().childPickup(run.tx).latestHash());run.removed=true;}
                publishPolicy(run);run.stage="WAIT_ABSENCE";if(service.scatterCheckpoint("CHILD_PICKUP_SOURCE_REMOVED_BEFORE_NEGATIVE"))return;requestSave(run);}
            case "WAIT_ABSENCE"->{if(!latest(run.sourceProof)||!latest(run.targetProof)){saveAgain(run);return;}run.fence=close(run);run.stage="FINAL_FENCE";}
            case "FINAL_FENCE"->{if(!done(run.fence))return;if(!latest(run.sourceProof)||!latest(run.targetProof))throw invalid("closed-native-proof-lost");
                var current=index().childPickup(run.tx);var target=CityFoodScatterOwnerEvidence.proof(run.scope,run.targetProof);var source=CityFoodScatterOwnerEvidence.proof(run.scope,run.sourceProof);
                var tf=CityFoodScatterOwnerEvidence.findFence(run.fence.join(),run.targetRoute);var sf=CityFoodScatterOwnerEvidence.findFence(run.fence.join(),run.sourceRoute);
                if(tf.gateCaptureCut()<target.capture().captureSequence()||sf.gateCaptureCut()<source.capture().captureSequence())throw invalid("closed-native-proof-cut");
                if(current.latestTargetSaved()==null||!sameWrite(current.latestTargetSaved().proof(),target)){
                    var saved=FoodScatterChildPickupRecords.TargetSaved.create(run.plan,current.committed(),target,tf,current.latestHash(),index().sequence()+1);
                    append(run,FoodTransactionWal.Kind.CHILD_PICKUP_TARGET_SAVED,saved.encode(),()->publishPolicy(run));return;}
                if(current.latestAbsence()==null||!sameWrite(current.latestAbsence().proof(),source)){
                    var absent=FoodScatterChildPickupRecords.SourceAbsence.create(run.plan,current.sourceIntent(),source,sf,current.latestHash(),index().sequence()+1);
                    append(run,FoodTransactionWal.Kind.CHILD_PICKUP_SOURCE_ABSENCE,absent.encode(),()->publishPolicy(run));return;}
                if(service.scatterCheckpoint("CHILD_PICKUP_NEGATIVE_BEFORE_SEAL"))return;
                var sealed=FoodScatterChildPickupRecords.Sealed.create(run.plan,current.committed(),current.latestTargetSaved(),current.sourceIntent(),current.latestAbsence(),current.latestHash(),index().sequence()+1);
                append(run,FoodTransactionWal.Kind.CHILD_PICKUP_SEALED,sealed.encode(),()->finish(run));}
            case "RECOVERY_INITIAL"->{if(!done(run.fence))return;var root=service.scatterServer().getSavePath(WorldSavePath.ROOT).toAbsolutePath().normalize();
                run.read=FoodScatterChildPickupRecoveryReads.scan(root.resolve("entities"),run.plan,service.scatterRegisteredScope(),admission().scatterPersistedReader(run.sourceRoute)).toCompletableFuture();run.stage="RECOVERY_READ";}
            case "RECOVERY_READ"->{if(!done(run.read))return;run.readResult=run.read.join();run.readVerified=run.readResult.verifyUnchanged().toCompletableFuture();run.stage="RECOVERY_BIND";}
            case "RECOVERY_BIND"->{if(!done(run.readVerified))return;
                if(!(run.world.getEntity(run.plan.targetUuid()) instanceof VillagerEntity)||run.readResult.sourcePresent()&&!(run.world.getEntity(run.plan.sourceUuid()) instanceof ItemEntity))return;
                run.readVerified=run.readResult.verifyUnchanged().toCompletableFuture();run.stage="RECOVERY_BIND_VERIFIED";}
            case "RECOVERY_BIND_VERIFIED"->{if(!done(run.readVerified))return;if(service.scatterCheckpoint("CHILD_PICKUP_RECOVERY_BEFORE_BIND"))return;bindRecovery(run);}
            default->throw invalid("unknown-stage:"+run.stage);
        }
    }
    private void publishDeathPolicy(Run run,boolean refresh){
        var forced=index();var registered=service.scatterRegisteredScope();var view=FoodScatterChildAuthorityProjection.freeze(forced);
        var others=service.scatterOtherValidator(registered,Set.of(run.birth.identity().endpointId()));
        var current=forced.childPickup(run.tx);var death=forced.childPickupDeath(run.tx);var dp=run.deathPlan;var context=run.deathContext;
        var sourceAuthority=death==null?null:forced.childDeathSourceAuthority(run.tx);
        var before=run.targetBefore;var beforeImage=run.targetImage;var birth=run.birth;var original=run.origin;var sourceReceipt=run.sourceBefore;var sourceImage=run.sourceImage;
        var sr=run.sourceRoute;var tr=run.targetRoute;var start=run.deathStartCuts;var mutation=run.mutationCuts;var closing=run.deathClosing;
        var preflight=run.preflightBaseline;var readReady=run.deathReadReady;var boot=run.deathBoot;var recovering=run.recovery;var tx=run.tx;var complete=run.finished||run.deathSettling;
        var intentCopy=new LinkedHashMap<FoodScatterSaveEvidence.CaptureKey,Set<FoodActiveChildPickupDeathRecords.Role>>();
        run.deathIntents.forEach((k,v)->intentCopy.put(k,Set.copyOf(v)));var intents=Map.copyOf(intentCopy);
        long prepared=death!=null?death.plan().requiredWalSequence():current==null?0:current.plan().requiredWalSequence();long seq=forced.sequence();
        run.scope.publishPolicy(new FoodScatterAdmissionScope.Policy(prepared,false,(capture,key,boundary)->{
            var route=key.route();var raw=capture.payload();var projection=FoodEndpointSnapshot.capture(route.dimension(),"entities",route.chunkX(),route.chunkZ(),raw,capture.kind()==OrderedSaveAdmission.Kind.DELETION,registered);
            others.accept(capture);
            if(complete){
                // Release bounded post-final-cut native suffixes only against
                // current complete financial authority. This is not new proof.
                FoodActiveChildPickupDeathRuntimeFacts.requireAbsent(projection,birth.identity().endpointId());
                view.requireSealedRoute(forced,route,projection);return decision(FoodScatterAdmissionScope.Mode.FINAL,seq);
            }
            if(death==null){
                if(current==null){
                    if(preflight!=null)view.requirePreflightRoute(forced,route,projection,key,preflight);else view.requireSealedRoute(forced,route,projection);
                }else view.requireForeignRoute(forced,route,projection,run.tx);
                if(route.equals(sr)){
                    if(projection.entities().contains(original.childUuid()))requireSourceRaw(projection,original,sourceReceipt,sourceImage);
                    else if(current==null||current.sourceIntent()==null)throw invalid("death-drain-source-missing");
                }
                if(route.equals(tr)){
                    var e=projection.endpoints().stream().filter(x->x.receipt().identity().endpointId().equals(birth.identity().endpointId())).findFirst().orElseThrow(()->invalid("death-drain-target-missing"));
                    boolean exact=e.receipt().equals(before)&&same(e.image(),beforeImage);
                    boolean after=current!=null&&current.committed()!=null&&e.receipt().equals(current.committed().targetAfter())&&same(e.image(),current.plan().targetAfterImage());
                    boolean held=preflight!=null&&e.receipt().equals(preflight.heldBefore())&&same(e.image(),beforeImage)&&key.captureSequence()<=preflight.installCuts().getOrDefault(route,-1L);
                    if(!exact&&!after&&!held||projection.births().stream().noneMatch(x->x.birth().equals(birth)))throw invalid("death-drain-target-image");
                }
                // This is bounded old native write drainage, never a proof.
                if(key.captureSequence()>start.getOrDefault(route,0L))return FoodScatterAdmissionScope.Decision.waitForProof();
                return decision(prepared==0?FoodScatterAdmissionScope.Mode.QUIET:FoodScatterAdmissionScope.Mode.TRANSITION,seq);
            }
            if(sourceAuthority==null)return FoodScatterAdmissionScope.Decision.waitForProof();
            boolean hasSource=projection.entities().contains(dp.sourceUuid());boolean hasTarget=projection.entities().contains(dp.targetUuid());
            if(route.equals(sr)){
                if(hasSource)FoodActiveChildPickupDeathRuntimeFacts.source(dp.context().plan(),projection,raw);
                else FoodActiveChildPickupDeathRuntimeFacts.requireAbsent(projection,dp.sourceUuid());
            }
            boolean prefix=key.captureSequence()<=boundary.initialCuts().getOrDefault(route,0L);
            if(route.equals(tr))FoodActiveChildPickupDeathRuntimeFacts.target(context,projection,raw,
                    !(recovering&&prefix)&&key.captureSequence()>start.getOrDefault(route,0L));
            view.requireDeathRoute(forced,route,projection,tx);
            if(!closing.permits(key))return FoodScatterAdmissionScope.Decision.waitForProof();
            if(!readReady&&recovering){
                if(prefix)return decision(FoodScatterAdmissionScope.Mode.PREFIX,seq);
                return FoodScatterAdmissionScope.Decision.waitForProof();
            }
            // Before mutation the fixed context's original physical image may
            // drain. Delivered source presence after the mutation cut is invalid.
            boolean transition=route.equals(tr)&&hasTarget || route.equals(sr)&&hasSource&&!sourceAuthority.presenceRequired();
            if(transition){
                if(boot||key.captureSequence()>mutation.getOrDefault(route,start.getOrDefault(route,0L)))return FoodScatterAdmissionScope.Decision.waitForProof();
                return decision(FoodScatterAdmissionScope.Mode.TRANSITION,seq);
            }
            if(!readReady)return FoodScatterAdmissionScope.Decision.waitForProof();
            if(route.equals(sr)&&hasSource!=sourceAuthority.presenceRequired())throw invalid("death-source-current-authority");
            if(key.forcedJournalSequence()<Math.max(forced.ownerOpenSequence(),death.plan().requiredWalSequence())
                    &&key.captureSequence()<=mutation.getOrDefault(route,start.getOrDefault(route,0L)))
                return decision(FoodScatterAdmissionScope.Mode.TRANSITION,seq);
            var roles=intents.getOrDefault(key,Set.of());
            if(route.equals(sr)&&!roles.contains(FoodActiveChildPickupDeathRecords.Role.SOURCE)
                    ||route.equals(tr)&&!roles.contains(FoodActiveChildPickupDeathRecords.Role.TARGET_ABSENCE))return FoodScatterAdmissionScope.Decision.waitForProof();
            return decision(FoodScatterAdmissionScope.Mode.FINAL,seq);
        }));if(refresh)run.scope.refresh();
    }
    private void advanceDeath(Run run,boolean paused){
        if(run.appendPending)return;
        if(run.deathPlan!=null&&run.deathReadReady&&Set.of("DEATH_PROOFS","DEATH_FINAL_FENCE").contains(run.stage)&&forceDeathCapture(run))return;
        if(paused&&!service.scatterStopping())return;
        switch(run.stage){
            case "DEATH_ACK_DRAIN"->{
                if(!run.deathTail||!done(run.fence))return;
                var current=index().childPickup(run.tx);
                if(current==null||current.seal()!=null){
                    var target=run.target.get();if(target==null)throw invalid("unforced-death-target-missing");
                    var lease=run.lease;clearWatches(run);run.finished=true;run.stage="DEATH_UNFORCED_HANDOFF";
                    service.scatterUnforcedChildDeath(run.world,target,lease,run.scope,CityFoodScatterOwnerEvidence.findFence(run.fence.join(),run.targetRoute));run.lease=null;run.deathTarget=null;
                    service.scatterWal().releaseReservation(run.reservation);run.reservation=null;active=null;return;
                }
                run.plan=current.plan();var target=run.target.get();if(target==null)throw invalid("death-context-target");
                run.deathContext=FoodActiveChildPickupDeathContext.create(index(),run.tx,state(target).receipt(),
                        FoodInventoryImage.capture(target.getInventory(),run.world.getRegistryManager()),state(target).birth(),FoodActiveChildPickupDeathRuntimeFacts.deadResident(target));
                clearWatches(run);startDeathRead(run);run.stage="DEATH_PLAN_READ";
            }
            case "DEATH_RECOVERY_INITIAL"->{if(!done(run.fence))return;
                run.deathSourceAuthority=index().childDeathSourceAuthority(run.tx);if(run.deathSourceAuthority==null)return;
                startDeathRead(run);run.stage="DEATH_RECOVERY_READ";}
            case "DEATH_PLAN_READ","DEATH_RECOVERY_READ"->{if(!done(run.deathRead))return;run.deathReadResult=run.deathRead.join();
                run.deathReadVerified=run.deathReadCycle.verify(run.deathReadResult).toCompletableFuture();run.stage=run.deathPlan==null?"DEATH_PLAN_VERIFIED":"DEATH_RECOVERY_VERIFIED";}
            case "DEATH_PLAN_VERIFIED"->{if(!done(run.deathReadVerified))return;run.deathReadResult=run.deathReadVerified.join();validateDeathRead(run);
                var target=run.target.get();if(target==null||!run.deathContext.actualImage().matches(target.getInventory(),run.world.getRegistryManager())
                        ||!run.deathContext.observedReceipt().equals(state(target).receipt())||target.getHealth()>0)throw invalid("death-frozen-context-changed");
                var source=run.world.getEntity(run.plan.sourceUuid());if(source instanceof ItemEntity item)requireSourceLive(run,item);
                else if(source!=null||run.deathContext.sourceIntent()==null)throw invalid("death-source-live-absence");
                run.deathContext.requireForced(index());
                run.deathPlan=FoodActiveChildPickupDeathPlan.create(index(),UUID.randomUUID(),run.deathContext,
                        run.deathReadResult.snapshots().get(run.sourceRoute).projection(),index().sequence()+1,run.world.getRegistryManager());
                appendDeath(run,FoodTransactionWal.Kind.CHILD_PICKUP_DEATH_PREPARED,run.deathPlan.encode(),()->{run.deathReadReady=true;run.deathSourceAuthority=index().childDeathSourceAuthority(run.tx);run.stage="DEATH_MUTATION_CUT";publishPolicy(run);});
            }
            case "DEATH_RECOVERY_VERIFIED"->{if(!done(run.deathReadVerified))return;run.deathReadResult=run.deathReadVerified.join();validateDeathRead(run);
                if(run.world.getEntity(run.deathPlan.targetUuid())!=null)throw invalid("dead-target-exposed-on-recovery");
                var source=run.world.getEntity(run.plan.sourceUuid());
                if(run.deathReadResult.sourcePresent()&&source==null){run.deathBindWaited=true;return;}
                if(run.deathBindWaited){
                    // Loading can outlive the read cut. Recheck using the same
                    // bounded cycle before binding; never change the fixed plan.
                    run.deathBindWaited=false;
                    run.deathReadVerified=run.deathReadCycle.verify(run.deathReadResult).toCompletableFuture();return;
                }
                if(source!=null&&!(source instanceof ItemEntity))throw invalid("death-recovery-source-type");
                if(source instanceof ItemEntity item){run.source=new WeakReference<>(item);requireSourceLive(run,item);}
                else if(run.deathSourceAuthority.presenceRequired())throw invalid("death-recovery-original-source-missing");
                run.deathReadReady=true;run.recovery=false;run.stage=run.deathBoot?"DEATH_PROOFS":"DEATH_MUTATION_CUT";publishPolicy(run);
                if(run.deathBoot)requestDeathSave(run);
            }
            case "DEATH_MUTATION_CUT"->{if(service.scatterCheckpoint("CHILD_PICKUP_DEATH_AFTER_PREPARED"))return;
                run.fence=CityFoodScatterOwnerEvidence.cut(service,run.routes(),cuts->{run.lastCuts=cuts;run.mutationCuts=cuts;publishPolicy(run,false);});run.scope.refresh();run.stage="DEATH_MUTATION_DRAIN";}
            case "DEATH_MUTATION_DRAIN"->{if(!done(run.fence))return;
                var source=run.world.getEntity(run.deathPlan.sourceUuid());
                if(!run.deathPlan.sourceRetained()&&source instanceof ItemEntity item){
                    FoodActiveChildPickupDeathMutation.remove(item,run.deathPlan,this::index,index().childPickupDeath(run.tx).latestHash());run.removed=true;
                }else if(run.deathPlan.sourceRetained()){
                    if(!(source instanceof ItemEntity item))throw invalid("death-retained-source-missing");requireSourceLive(run,item);
                }else if(source!=null)throw invalid("death-source-type");
                var target=run.target.get();if(target!=null&&!target.isRemoved()){
                    if(!run.deathTail||target.getHealth()>0)throw invalid("death-remove-without-tail");target.remove(Entity.RemovalReason.KILLED);
                }
                if(run.world.getEntity(run.deathPlan.targetUuid())!=null)throw invalid("death-target-still-tracked");
                run.stage="DEATH_PROOFS";publishPolicy(run);
                if(service.scatterCheckpoint("CHILD_PICKUP_DEATH_SOURCE_MUTATED"))return;requestDeathSave(run);
            }
            case "DEATH_PROOFS"->{
                if(!latest(run.sourceProof)||!latest(run.targetProof)){saveDeathAgain(run);return;}
                run.fence=closeDeath(run);run.stage="DEATH_FINAL_FENCE";
            }
            case "DEATH_FINAL_FENCE"->{if(!done(run.fence))return;
                if(!latest(run.sourceProof)||!latest(run.targetProof))throw invalid("death-final-proof-stale");
                var current=index().childPickupDeath(run.tx);var source=CityFoodScatterOwnerEvidence.proof(run.scope,run.sourceProof);
                var target=CityFoodScatterOwnerEvidence.proof(run.scope,run.targetProof);var fences=run.fence.join();
                var sc=current.latestCapture(FoodActiveChildPickupDeathRecords.Role.SOURCE);var tc=current.latestCapture(FoodActiveChildPickupDeathRecords.Role.TARGET_ABSENCE);
                if(sc==null||tc==null||!sc.capture().equals(source.capture())||!tc.capture().equals(target.capture()))throw invalid("death-final-capture-mismatch");
                if(current.latestSourceSaved()==null||!sameWrite(current.latestSourceSaved().proof(),source)){
                    var saved=FoodActiveChildPickupDeathRecords.SourceSaved.create(run.deathPlan,sc,source,CityFoodScatterOwnerEvidence.findFence(fences,run.sourceRoute),current.latestHash(),index().sequence()+1);
                    appendDeath(run,FoodTransactionWal.Kind.CHILD_PICKUP_DEATH_SOURCE_SAVED,saved.encode(),()->publishPolicy(run));return;
                }
                if(current.latestTargetAbsent()==null||!sameWrite(current.latestTargetAbsent().proof(),target)){
                    var absent=FoodActiveChildPickupDeathRecords.TargetAbsent.create(run.deathPlan,tc,target,CityFoodScatterOwnerEvidence.findFence(fences,run.targetRoute),current.latestHash(),index().sequence()+1);
                    appendDeath(run,FoodTransactionWal.Kind.CHILD_PICKUP_DEATH_TARGET_ABSENT,absent.encode(),()->publishPolicy(run));return;
                }
                if(current.seal()!=null){if(!index().childDeathVerifiedCurrent(run.tx))throw invalid("death-current-boot-incomplete");finishDeath(run);return;}
                if(service.scatterCheckpoint("CHILD_PICKUP_DEATH_DUAL_PROOFS_BEFORE_SEAL"))return;
                var sealed=FoodActiveChildPickupDeathRecords.Sealed.create(run.deathPlan,current.latestSourceSaved(),current.latestTargetAbsent(),current.latestHash(),index().sequence()+1);
                appendDeath(run,FoodTransactionWal.Kind.CHILD_PICKUP_DEATH_SEALED,sealed.encode(),()->finishDeath(run));
            }
            case "DEATH_SEAL_DRAIN"->{if(!done(run.fence))return;finishDeath(run);}
            default->throw invalid("death-stage:"+run.stage);
        }
    }
    private void startDeathRead(Run run){
        var dir=service.scatterServer().getSavePath(WorldSavePath.ROOT).toAbsolutePath().normalize().resolve("entities");
        run.deathReadCycle=FoodActiveChildPickupDeathRecoveryReads.beginCycle(dir,run.deathContext,service.scatterRegisteredScope(),
                admission().scatterPersistedReader(run.sourceRoute),run.deathSourceAuthority,run.deathBoot,run.deathPlan);
        run.deathRead=run.deathReadCycle.read().toCompletableFuture();
    }
    private void validateDeathRead(Run run){
        var frozen=index();var view=FoodScatterChildAuthorityProjection.freeze(frozen);
        for(var entry:run.deathReadResult.snapshots().entrySet()){
            var r=entry.getKey();var snapshot=entry.getValue();service.scatterValidateRead(frozen,r,snapshot.raw(),snapshot.projection(),Set.of(run.birth.identity().endpointId()));
            if(run.routes().contains(r)){
                if(run.deathPlan==null)view.requireForeignRoute(frozen,r,snapshot.projection(),run.tx);
                else view.requireDeathRoute(frozen,r,snapshot.projection(),run.tx);
            }else view.requireSealedRoute(frozen,r,snapshot.projection());
        }
    }
    private boolean forceDeathCapture(Run run){
        var current=index().childPickupDeath(run.tx);if(current==null)return false;var authority=index().childDeathSourceAuthority(run.tx);if(authority==null)return false;
        if(run.deathSourceAuthority!=null&&!Arrays.equals(run.deathSourceAuthority.encode(),authority.encode()))throw invalid("death-current-source-head-changed");
        run.deathSourceAuthority=authority;
        for(var pending:run.scope.pendingCaptures().stream().sorted(Comparator.comparingLong(p->p.key().captureSequence())).toList()){
            var key=pending.key();if(key.forcedJournalSequence()<index().ownerOpenSequence()||key.forcedJournalSequence()<run.deathPlan.requiredWalSequence()
                    ||!run.deathClosing.permits(key))continue;
            var raw=pending.capture().payload();var route=key.route();var projected=FoodEndpointSnapshot.capture(route.dimension(),"entities",route.chunkX(),route.chunkZ(),raw,pending.capture().kind()==OrderedSaveAdmission.Kind.DELETION,service.scatterRegisteredScope());
            var roles=run.deathIntents.getOrDefault(key,EnumSet.noneOf(FoodActiveChildPickupDeathRecords.Role.class));
            FoodActiveChildPickupDeathRecords.Capture cap=null;
            if(route.equals(run.sourceRoute)&&!roles.contains(FoodActiveChildPickupDeathRecords.Role.SOURCE)){
                if(projected.entities().contains(run.plan.sourceUuid())!=authority.presenceRequired())continue;
                if(authority.presenceRequired())FoodActiveChildPickupDeathRuntimeFacts.source(run.plan,projected,raw);else FoodActiveChildPickupDeathRuntimeFacts.requireAbsent(projected,run.plan.sourceUuid());
                if(route.equals(run.targetRoute)&&projected.entities().contains(run.plan.targetUuid()))continue;
                cap=FoodActiveChildPickupDeathRecords.Capture.source(run.deathPlan,authority,key,current.latestHash(),index().sequence()+1);
            }else if(route.equals(run.targetRoute)&&!roles.contains(FoodActiveChildPickupDeathRecords.Role.TARGET_ABSENCE)){
                if(projected.entities().contains(run.plan.targetUuid()))continue;FoodActiveChildPickupDeathRuntimeFacts.requireAbsent(projected,run.plan.targetUuid());
                cap=FoodActiveChildPickupDeathRecords.Capture.target(run.deathPlan,key,current.latestHash(),index().sequence()+1);
            }
            if(cap==null)continue;var fixed=cap;
            appendDeath(run,FoodTransactionWal.Kind.CHILD_PICKUP_DEATH_CAPTURE,cap.encode(),()->{
                run.deathIntents.computeIfAbsent(key,k->EnumSet.noneOf(FoodActiveChildPickupDeathRecords.Role.class)).add(fixed.role());
                installDeathWatch(run,fixed);publishPolicy(run);admission().syncCapturePrefix(pending.capture());
            });return true;
        }return false;
    }
    private void installDeathWatch(Run run,FoodActiveChildPickupDeathRecords.Capture cap){
        if(cap.role()==FoodActiveChildPickupDeathRecords.Role.SOURCE){
            if(run.sourceWatch!=null)witness().unwatch(run.sourceWatch);run.sourceProof=null;
            var member=new FoodScatterGroupProjection.Member(run.origin.provisionalOrigin(),run.origin,run.sourceBefore,run.sourceImage);
            var originalScope=new FoodScatterGroupProjection.Scope(List.of(member));
            if(cap.sourceAuthority().presenceRequired())run.sourceWatch=witness().watchGroupPositive(new FoodEndpointSaveWitness.GroupPositive(run.sourceRoute,originalScope));
            else run.sourceWatch=witness().watchGroupNegative(new FoodEndpointSaveWitness.GroupNegative(run.sourceRoute,originalScope,Set.of(run.plan.sourceUuid()),cap.capture().snapshotDigest()));
        }else{
            if(run.targetWatch!=null)witness().unwatch(run.targetWatch);run.targetProof=null;
            run.targetWatch=witness().watchNegative(new FoodEndpointSaveWitness.Negative(run.deathPlan.targetDestroyed(),run.targetRoute,
                    run.deathPlan.operationId(),run.deathPlan.requiredWalSequence(),cap.capture().snapshotDigest()));
        }
    }
    private boolean verifyDeathSave(Run run,FoodEndpointSaveWitness.Candidate candidate){
        if(run.deathPlan==null||!run.deathReadReady||candidate==null||!ownsWatch(candidate)||!witness().isLatest(candidate)
                ||!candidate.ownerSession().equals(witness().status().session()))return false;
        var observed=CityFoodScatterOwnerEvidence.exactCapture(run.scope,candidate);if(observed==null)return false;
        var role=candidate.watchId().equals(run.sourceWatch)?FoodActiveChildPickupDeathRecords.Role.SOURCE:FoodActiveChildPickupDeathRecords.Role.TARGET_ABSENCE;
        var forced=index();var current=forced.childPickupDeath(run.tx);var cap=current.latestCapture(role);var key=observed.key();
        if(cap==null||!cap.capture().equals(key)||!run.deathIntents.getOrDefault(key,EnumSet.noneOf(FoodActiveChildPickupDeathRecords.Role.class)).contains(role))return false;
        var route=key.route();var raw=candidate.actualSnapshot().bytes();var projection=FoodEndpointSnapshot.capture(route.dimension(),"entities",route.chunkX(),route.chunkZ(),raw,raw.length==0,service.scatterRegisteredScope());
        if(route.equals(run.targetRoute)){FoodActiveChildPickupDeathRuntimeFacts.requireAbsent(projection,run.plan.targetUuid());if(run.world.getEntity(run.plan.targetUuid())!=null)throw invalid("death-target-negative-not-live");}
        if(route.equals(run.sourceRoute)){
            var authority=forced.childDeathSourceAuthority(run.tx);if(authority==null)return false;
            if(authority.presenceRequired()){FoodActiveChildPickupDeathRuntimeFacts.source(run.plan,projection,raw);requireSourceLive(run,run.source.get());}
            else{FoodActiveChildPickupDeathRuntimeFacts.requireAbsent(projection,run.plan.sourceUuid());if(run.world.getEntity(run.plan.sourceUuid())!=null)throw invalid("death-source-negative-not-live");}
        }
        FoodScatterChildAuthorityProjection.freeze(forced).requireDeathRoute(forced,route,projection,run.tx);return true;
    }
    private void appendDeath(Run run,FoodTransactionWal.Kind kind,byte[] bytes,Runnable next){appendRaw(run,FoodActiveChildPickupDeathRecords.event(run.deathPlan,kind,bytes),next);}
    private void requestDeathSave(Run run){
        for(var route:run.routes()){
            var authority=index().childDeathSourceAuthority(run.tx);if(authority==null)throw invalid("death-source-owner-pending");
            boolean queued=route.equals(run.sourceRoute)&&authority.presenceRequired()
                    ?FoodEndpointSaveRequests.requestResidentChunk(run.world,new ChunkPos(route.chunkX(),route.chunkZ()))
                    :FoodSealedDeathEmptySave.request(run.world,index(),run.deathPlan,route,
                            ()->FoodEndpointSaveRequests.requestResidentChunk(run.world,new ChunkPos(route.chunkX(),route.chunkZ())));
            if(!queued)throw invalid("death-native-save-not-queued");
        }
        witness().requestSync();run.nextSave=run.tick+10;
    }
    private void saveDeathAgain(Run run){if(run.tick>=run.nextSave)requestDeathSave(run);else witness().requestSync();}
    private boolean startQueuedDeath(){if(deathBootQueue.isEmpty())return false;active=deathBootQueue.remove();openRecovery();return true;}
    private void finishDeath(Run run){
        if(!index().childDeathVerifiedCurrent(run.tx))throw invalid("death-finish-unverified");
        if(!run.deathSettling){
            // Close authority first, then drain the original suffix under that
            // authority before releasing its lease or letting a successor start.
            run.deathSettling=true;run.stage="DEATH_SEAL_DRAIN";clearWatches(run);publishPolicy(run);
            run.fence=cut(run,false);return;
        }
        run.finished=true;run.stage=run.deathBoot?"DEATH_BOOT_VERIFIED":"DEATH_SEALED";publishPolicy(run);clearWatches(run);run.deathTarget=null;
        if(run.lease!=null){run.lease.close();run.lease=null;}service.scatterWal().releaseReservation(run.reservation);run.reservation=null;active=null;
        if(!startQueuedDeath())service.scatterChildSettled();
    }
    private void bindRecovery(Run run){
        var current=index().childPickup(run.tx);var result=run.readResult;
        if(!result.targetBefore()&&(current.committed()==null||!result.targetReceipt().equals(current.committed().targetAfter())))throw invalid("recovery-target-commit");
        if(!result.sourcePresent()&&(current.sourceIntent()==null||result.targetBefore()))throw invalid("recovery-absent-without-fixed-intent");
        if(result.targetBefore()&&current.sourceIntent()!=null)throw invalid("recovery-before-after-fixed-intent");
        var frozen=index();var scope=service.scatterRegisteredScope();var latest=FoodScatterChildAuthorityProjection.freeze(frozen);
        for(var snapshot:result.snapshots().entrySet()){
            var route=snapshot.getKey();var projected=snapshot.getValue().projection();
            service.scatterValidateRead(frozen,route,snapshot.getValue().raw(),projected,Set.of(run.plan.targetUuid()));
            if(run.routes().contains(route)){latest.requireForeignRoute(frozen,route,projected,run.tx);requireRecoveryRaw(current,projected,route);}
            else latest.requireSealedRoute(frozen,route,projected);
        }
        var targetEntity=run.world.getEntity(run.plan.targetUuid());if(!(targetEntity instanceof VillagerEntity target)){run.stage="RECOVERY_BIND";return;}
        var sourceEntity=run.world.getEntity(run.plan.sourceUuid());
        if(result.sourcePresent()&&!(sourceEntity instanceof ItemEntity)){run.stage="RECOVERY_BIND";return;}
        if(!result.sourcePresent()&&sourceEntity!=null)throw invalid("recovery-absent-source-exposed");
        run.target=new WeakReference<>(target);run.source=new WeakReference<>(sourceEntity instanceof ItemEntity item?item:null);
        var expected=result.targetBefore()?run.targetBefore:current.committed().targetAfter();var image=result.targetBefore()?run.targetImage:run.targetAfter;
        requireTargetLive(run,target,expected,image);if(result.sourcePresent())requireSourceLive(run,run.source.get());
        var early=FoodEndpointQuarantine.lease(service.scatterServer(),target.getInventory());if(early==null)throw invalid("recovery-early-target-lease-missing");
        run.lease=FoodEndpointQuarantine.transferVerified(service.scatterServer(),target.getInventory(),early,service.scatterOwner(),run.tx);
        run.inserted=!result.targetBefore();run.removed=!result.sourcePresent();run.recovery=false;publishPolicy(run);
        if(current.committed()==null){watchBefore(run);run.stage="COMMIT";}
        else if(!run.inserted){run.stage="INSERT_CUT";}
        else{watchAfter(run);run.stage="WAIT_TARGET";requestSave(run);}
    }
    private boolean forceCapture(Run run){
        if(run.plan==null||!run.inserted)return false;var current=index().childPickup(run.tx);if(current==null||current.committed()==null)return false;
        for(var observed:run.scope.pendingCaptures().stream().sorted(Comparator.comparingLong(p->p.key().captureSequence())).toList()){
            var key=observed.key();var raw=observed.capture().payload();var scope=service.scatterRegisteredScope();
            if(!run.closingCuts.isEmpty()&&key.captureSequence()>run.closingCuts.getOrDefault(key.route(),-1L))continue;
            if(key.forcedJournalSequence()<index().ownerOpenSequence())continue;
            if(key.route().equals(run.targetRoute)&&!run.intents.getOrDefault(key,EnumSet.noneOf(FoodScatterChildPickupRecords.CaptureRole.class)).contains(FoodScatterChildPickupRecords.CaptureRole.TARGET_AFTER)){
                try{if(current.sourceIntent()==null)FoodScatterChildPickupCapture.targetAfter(run.plan,current.committed().requiredWalSequence(),key,raw,scope);else FoodScatterChildPickupCapture.targetAfterRemovalIntent(current,key,raw,scope);}catch(IllegalArgumentException oldBefore){continue;}
                var cap=FoodScatterChildPickupRecords.Capture.target(run.plan,current.committed(),key,current.latestHash(),index().sequence()+1);
                append(run,FoodTransactionWal.Kind.CHILD_PICKUP_CAPTURE,cap.encode(),()->{run.intents.computeIfAbsent(key,k->EnumSet.noneOf(FoodScatterChildPickupRecords.CaptureRole.class)).add(cap.captureRole());publishPolicy(run);admission().syncCapturePrefix(observed.capture());});return true;
            }
            if(run.removed&&key.route().equals(run.sourceRoute)&&current.sourceIntent()!=null&&!run.intents.getOrDefault(key,EnumSet.noneOf(FoodScatterChildPickupRecords.CaptureRole.class)).contains(FoodScatterChildPickupRecords.CaptureRole.SOURCE_ABSENCE)){
                try{FoodScatterChildPickupCapture.sourceAbsent(run.plan,current.committed().requiredWalSequence(),key,raw,scope);}catch(IllegalArgumentException oldSource){continue;}
                var cap=FoodScatterChildPickupRecords.Capture.absence(run.plan,current.sourceIntent(),key,current.latestHash(),index().sequence()+1);
                append(run,FoodTransactionWal.Kind.CHILD_PICKUP_CAPTURE,cap.encode(),()->{
                    run.intents.computeIfAbsent(key,k->EnumSet.noneOf(FoodScatterChildPickupRecords.CaptureRole.class)).add(cap.captureRole());
                    if(run.sourceWatch!=null)witness().unwatch(run.sourceWatch);run.sourceProof=null;
                    run.sourceWatch=witness().watchGroupNegative(new FoodEndpointSaveWitness.GroupNegative(run.sourceRoute,run.plan.sourceScope(),Set.of(run.plan.sourceUuid()),key.snapshotDigest()));
                    publishPolicy(run);admission().syncCapturePrefix(observed.capture());});return true;
            }
        }return false;
    }
    private void watchBefore(Run run){
        clearWatches(run);var sourceMember=new FoodScatterGroupProjection.Member(run.origin.provisionalOrigin(),run.origin,run.sourceBefore,run.sourceImage);
        run.sourceWatch=witness().watchGroupPositive(new FoodEndpointSaveWitness.GroupPositive(run.sourceRoute,new FoodScatterGroupProjection.Scope(List.of(sourceMember))));
        run.targetWatch=witness().watchPositive(run.targetBefore,run.targetRoute);
    }
    private void watchAfter(Run run){clearWatches(run);run.targetWatch=witness().watchPositive(index().childPickup(run.tx).committed().targetAfter(),run.targetRoute);}
    boolean ownsWatch(FoodEndpointSaveWitness.Candidate candidate){var run=active;return run!=null&&candidate!=null&&(candidate.watchId().equals(run.sourceWatch)||candidate.watchId().equals(run.targetWatch));}
    boolean verifySave(FoodEndpointSaveWitness.Candidate candidate){
        requireThread();var run=active;if(run!=null&&(run.deathHandoff||run.deathPlan!=null))return verifyDeathSave(run,candidate);if(run==null||!ownsWatch(candidate)||!candidate.ownerSession().equals(witness().status().session())||!witness().isLatest(candidate))return false;
        var observed=CityFoodScatterOwnerEvidence.exactCapture(run.scope,candidate);if(observed==null)return false;
        var key=observed.key();var raw=candidate.actualSnapshot().bytes();var scope=service.scatterRegisteredScope();
        if(!run.inserted){var projected=FoodEndpointSnapshot.capture(key.route().dimension(),"entities",key.route().chunkX(),key.route().chunkZ(),raw,false,scope);
            if(key.route().equals(run.sourceRoute))requireSourceRaw(projected,run.origin,run.sourceBefore,run.sourceImage);
            if(key.route().equals(run.targetRoute))requireTargetRaw(projected,run.birth,run.targetBefore,run.targetImage);requireLiveBefore(run);return true;}
        var current=index().childPickup(run.tx);
        if(candidate.watchId().equals(run.targetWatch)){
            if(!run.intents.getOrDefault(key,EnumSet.noneOf(FoodScatterChildPickupRecords.CaptureRole.class)).contains(FoodScatterChildPickupRecords.CaptureRole.TARGET_AFTER))return false;
            if(current.sourceIntent()==null)FoodScatterChildPickupCapture.targetAfter(run.plan,current.committed().requiredWalSequence(),key,raw,scope);else FoodScatterChildPickupCapture.targetAfterRemovalIntent(current,key,raw,scope);
            requireTargetLive(run,run.target.get(),current.committed().targetAfter(),run.targetAfter);
        }else{
            if(!run.removed||!run.intents.getOrDefault(key,EnumSet.noneOf(FoodScatterChildPickupRecords.CaptureRole.class)).contains(FoodScatterChildPickupRecords.CaptureRole.SOURCE_ABSENCE))return false;
            FoodScatterChildPickupCapture.sourceAbsent(run.plan,current.committed().requiredWalSequence(),key,raw,scope);
            if(run.world.getEntity(run.plan.sourceUuid())!=null)throw invalid("source-absence-not-live");
        }return true;
    }
    void acceptProof(FoodEndpointSaveWitness.Candidate candidate){var run=active;if(run==null)return;if(candidate.watchId().equals(run.sourceWatch))run.sourceProof=candidate;else if(candidate.watchId().equals(run.targetWatch))run.targetProof=candidate;}
    void refreshClosedAuthorities(){refreshClosedAuthorities(true);}
    void refreshClosedAuthorities(boolean refresh){
        if(active!=null&&active.scope!=null&&!active.stage.equals("DEATH_UNFORCED_HANDOFF"))publishPolicy(active,refresh);
        for(var run:runs)if(run!=active&&run.finished&&run.deathPlan!=null&&run.scope!=null&&!run.stage.equals("DEATH_UNFORCED_HANDOFF"))publishPolicy(run,refresh);
    }
    private CompletableFuture<List<FoodScatterSaveEvidence.FenceCut>> cut(Run run,boolean initial){return CityFoodScatterOwnerEvidence.cut(service,run.routes(),cuts->{run.lastCuts=cuts;if(initial)run.scope.recordInitialCuts(cuts);});}
    private CompletableFuture<List<FoodScatterSaveEvidence.FenceCut>> close(Run run){
        var future=CityFoodScatterOwnerEvidence.cut(service,run.routes(),cuts->{run.lastCuts=cuts;run.closingCuts=cuts;publishPolicy(run,false);});run.scope.refresh();return future;
    }
    private CompletableFuture<List<FoodScatterSaveEvidence.FenceCut>> closeDeath(Run run){
        var future=CityFoodScatterOwnerEvidence.cut(service,run.routes(),cuts->{run.lastCuts=cuts;run.deathClosing=run.deathClosing.close(cuts);publishPolicy(run,false);});run.scope.refresh();return future;
    }
    private void requireLiveBefore(Run run){requireTargetLive(run,run.target.get(),run.targetBefore,run.targetImage);requireSourceLive(run,run.source.get());if(!FoodScatterChildPickupMutation.probe(run.target.get(),run.source.get(),run.lease))throw invalid("before-native-eligibility");}
    private void requireTargetLive(Run run,VillagerEntity target,FoodEndpointReceipt receipt,FoodInventoryImage image){if(target==null||run.world.getEntity(target.getUuid())!=target||!target.isAlive()||target.isRemoved()||target.hasVehicle()||target.hasPassengers()
            ||!target.getUuid().equals(run.birth.identity().endpointId())||!state(target).writable()||!run.birth.equals(state(target).birth())||!receipt.equals(state(target).receipt())
            ||!image.matches(target.getInventory(),run.world.getRegistryManager())||Double.compare(target.getX(),run.txPos)!=0||Double.compare(target.getY(),run.ty)!=0||Double.compare(target.getZ(),run.tz)!=0)throw invalid("target-live-original");}
    private void requireSourceLive(Run run,ItemEntity source){if(source==null||run.world.getEntity(source.getUuid())!=source||!source.isAlive()||source.isRemoved()||source.hasVehicle()||source.hasPassengers()
            ||!run.origin.equals(itemState(source).origin())||!run.sourceBefore.equals(itemState(source).endpoint().receipt())||!itemState(source).held()||!itemState(source).matchesActual(source.getStack(),run.world.getRegistryManager())
            ||Double.compare(source.getX(),run.sx)!=0||Double.compare(source.getY(),run.sy)!=0||Double.compare(source.getZ(),run.sz)!=0)throw invalid("source-live-original");}
    private static void requireSourceRaw(FoodEndpointSnapshot.Projection projection,FoodScatterItemOrigin origin,FoodEndpointReceipt receipt,FoodInventoryImage image){var item=projection.scatterItems().items().get(origin.childUuid());
        if(item==null||!item.isFinal()||!origin.equals(item.origin())||!receipt.equals(item.receipt())||!same(item.image(),image))throw invalid("original-source-raw");}
    private static void requireTargetRaw(FoodEndpointSnapshot.Projection projection,FoodEndpointBirth birth,FoodEndpointReceipt receipt,FoodInventoryImage image){var endpoint=projection.endpoints().stream().filter(e->e.receipt().identity().endpointId().equals(birth.identity().endpointId())).findFirst().orElseThrow(()->invalid("target-before-raw"));
        if(!endpoint.receipt().equals(receipt)||!same(endpoint.image(),image)||projection.births().stream().noneMatch(b->b.birth().equals(birth)))throw invalid("target-before-raw");}
    private static void requireRecoveryRaw(FoodTransactionJournalIndex.ChildPickup authority,FoodEndpointSnapshot.Projection projection,FoodEndpointSaveWitness.Route route){
        var p=authority.plan();if(route.equals(p.sourceRoute())){
            if(projection.entities().contains(p.sourceUuid()))requireSourceRaw(projection,p.originalOrigin(),p.sourceBefore(),p.sourceBeforeImage());
            else if(authority.sourceIntent()==null)throw invalid("recovery-absent-without-fixed-intent");
        }
        if(route.equals(p.targetRoute())){var target=projection.endpoints().stream().filter(e->e.receipt().identity().endpointId().equals(p.targetUuid())).findFirst().orElseThrow(()->invalid("recovery-target-prefix"));
            boolean before=target.receipt().equals(p.targetBefore())&&same(target.image(),p.targetBeforeImage());boolean after=authority.committed()!=null&&target.receipt().equals(authority.committed().targetAfter())&&same(target.image(),p.targetAfterImage());
            if(before&&authority.sourceIntent()!=null)throw invalid("recovery-before-after-fixed-intent");
            if(!before&&!after||projection.births().stream().noneMatch(b->b.birth().equals(p.targetBirth())))throw invalid("recovery-target-prefix");}
    }
    private void requestSave(Run run){for(var route:run.routes())if(!FoodEndpointSaveRequests.requestResidentChunk(run.world,new ChunkPos(route.chunkX(),route.chunkZ())))throw invalid("save-request-not-queued");witness().requestSync();run.nextSave=run.tick+10;}
    private void saveAgain(Run run){if(run.tick>=run.nextSave)requestSave(run);else witness().requestSync();}
    private void append(Run run,FoodTransactionWal.Kind kind,byte[] payload,Runnable next){appendRaw(run,FoodScatterChildPickupRecords.event(run.plan,kind,payload),next);}
    private void appendRaw(Run run,FoodTransactionWal.Event event,Runnable next){
        if(run.appendPending)throw invalid("append-overlap");run.appendPending=true;run.inFlight=event;
        service.scatterAppend(event,run.reservation,()->{
            run.appendPending=false;run.inFlight=null;
            if(run.deathHandoff&&!FoodActiveChildPickupDeathRecords.isKind(event.kind())){
                // This already-forced same-image anchor may only install its
                // metadata. No business leg or finish callback is replayed.
                if(event.kind()==FoodTransactionWal.Kind.ANCHOR&&run.baseline!=null){
                    var target=run.target.get();var baseline=run.baseline;
                    if(target==null||run.lease==null||!baseline.image().matches(target.getInventory(),run.world.getRegistryManager()))throw invalid("death-anchor-image");
                    FoodInventoryGuard.withEndpointLease(run.lease,target.getInventory(),()->state(target).apply(baseline.receipt()));
                    run.targetBefore=baseline.receipt();run.baselineInstalled=true;run.baseline=null;
                }
                publishPolicy(run);run.stage="DEATH_ACK_DRAIN";return;
            }
            next.run();
        });
    }
    private void clearWatches(Run run){if(run.sourceWatch!=null)witness().unwatch(run.sourceWatch);if(run.targetWatch!=null)witness().unwatch(run.targetWatch);run.sourceWatch=null;run.targetWatch=null;run.sourceProof=null;run.targetProof=null;}
    private void finish(Run run){run.finished=true;run.stage="SEALED";publishPolicy(run);clearWatches(run);if(run.lease!=null){run.lease.close();run.lease=null;}service.scatterWal().releaseReservation(run.reservation);run.reservation=null;active=null;if(!startQueuedDeath())service.scatterChildSettled();}
    Object status(){return Map.of("active",active!=null,"runs",published.stream().map(this::runStatus).toList());}
    private Object runStatus(Run r){
        var result=new LinkedHashMap<String,Object>();result.put("transaction",r.tx);result.put("stage",r.stage);result.put("source",r.origin.childUuid());result.put("target",r.birth.identity().endpointId());
        result.put("inserted",r.inserted);result.put("removed",r.removed);result.put("recovery",r.recovery);result.put("targetBound",r.target.get()!=null);
        if(r.deathHandoff||r.deathPlan!=null){
            var d=index().childPickupDeath(r.tx);var facts=new LinkedHashMap<String,Object>();facts.put("handoff",r.deathHandoff);facts.put("tail",r.deathTail);facts.put("ackPending",r.appendPending);facts.put("stage",r.stage);
            facts.put("prepared",d!=null);facts.put("sealed",d!=null&&d.seal()!=null);facts.put("currentVerified",d!=null&&index().childDeathVerifiedCurrent(r.tx));facts.put("bootVerification",r.deathBoot);
            if(r.deathPlan!=null){facts.put("operation",r.deathPlan.operationId());facts.put("outcome",r.deathPlan.outcome());facts.put("planHash",r.deathPlan.headHash());facts.put("preparedSequence",r.deathPlan.requiredWalSequence());
                facts.put("unreplayedDestroyedQuantity",r.deathPlan.context().unreplayedDestroyedQuantity());}
            if(d!=null){facts.put("latestHash",d.latestHash());if(d.seal()!=null){facts.put("sealHash",d.seal().headHash());facts.put("sealSequence",d.seal().requiredWalSequence());}
                var sa=index().childDeathSourceAuthority(r.tx);if(sa!=null)facts.put("currentSourceAuthority",Map.of("state",sa.state(),"successorTransaction",sa.successorTransaction(),"receiptHash",sa.receipt().headHash(),"imageHash",sa.image().digest(),"terminalHash",sa.terminalHash(),"presenceRequired",sa.presenceRequired()));
                else facts.put("currentSourceAuthority","WAIT_LAWFUL_SUCCESSOR");
                var sc=d.latestCapture(FoodActiveChildPickupDeathRecords.Role.SOURCE);var tc=d.latestCapture(FoodActiveChildPickupDeathRecords.Role.TARGET_ABSENCE);
                if(sc!=null){facts.put("sourceCaptureHash",sc.headHash());facts.put("sourceCapture",sc.capture());}if(tc!=null){facts.put("targetCaptureHash",tc.headHash());facts.put("targetCapture",tc.capture());}
                if(d.latestSourceSaved()!=null)facts.put("sourceSaved",d.latestSourceSaved());if(d.latestTargetAbsent()!=null)facts.put("targetAbsent",d.latestTargetAbsent());
            }
            if(r.deathReadResult!=null)facts.put("readEvidence",r.deathReadResult.evidence());result.put("death",facts);
        }
        return result;
    }
    void drainBeforeShutdown(){requireThread();if(active==null)return;long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(60);
        service.scatterServer().runTasks(()->{if(System.nanoTime()>=deadline||service.scatterLifetime().failureCause()!=null||admission().status().firstFault()!=null)throw invalid("shutdown-fault-or-timeout");service.scatterApplyAck();
            if(!service.scatterWriterBusy()){for(var proof:witness().drain(32))if(proof.result().equals("SYNCED"))acceptProof(proof.candidate());advance(false);}return active==null;});}
    void release(){for(var run:runs)if(run.lease!=null){run.lease.close();run.lease=null;}}
    private boolean latest(FoodEndpointSaveWitness.Candidate proof){return proof!=null&&witness().isLatest(proof);}
    private static boolean sameWrite(FoodScatterSaveEvidence.PositiveCapture a,FoodScatterSaveEvidence.PositiveCapture b){return a.ownerSession().equals(b.ownerSession())&&a.watchId().equals(b.watchId())&&a.capture().equals(b.capture())&&a.writeEpoch()==b.writeEpoch()&&a.syncEpoch()<=b.syncEpoch();}
    private static boolean same(FoodInventoryImage a,FoodInventoryImage b){return a!=null&&b!=null&&Arrays.equals(a.bytes(),b.bytes());}
    private static boolean done(CompletableFuture<?> future){if(future==null||!future.isDone())return false;future.join();return true;}
    /** Drain every currently captured old write before a leg changes. A new
     * capture during the previous fence requires another real drain. */
    private boolean quiescent(Run run){
        if(!done(run.fence))return false;var previous=run.lastCuts;
        var next=cut(run,false);run.fence=next;
        return previous.equals(run.lastCuts);
    }
    private static FoodScatterAdmissionScope.Decision decision(FoodScatterAdmissionScope.Mode mode,long sequence){return new FoodScatterAdmissionScope.Decision(mode,sequence);}
    private static FoodEndpointState state(VillagerEntity resident){return ((FoodEndpointAccess)resident).jev$foodEndpointState();}
    private static FoodScatterItemState itemState(ItemEntity item){return ((FoodScatterItemAccess)item).jev$scatterItemState();}
    private static FoodEndpointSaveWitness.Route route(ServerWorld world,int x,int z){return new FoodEndpointSaveWitness.Route(world.getRegistryKey().getValue().toString(),"entities",x,z);}
    private FoodTransactionJournalIndex index(){return service.scatterIndex();}
    private FoodSaveAdmissionBridge.Session admission(){return service.scatterAdmission();}
    private FoodEndpointSaveWitness.Session witness(){return service.scatterWitness();}
    private ServerWorld world(String dimension){for(var w:service.scatterServer().getWorlds())if(w.getRegistryKey().getValue().toString().equals(dimension))return w;throw invalid("dimension-unavailable");}
    private void requireThread(){if(!service.scatterServer().isOnThread())throw invalid("server-thread");}
    private static IllegalStateException invalid(String reason){return new IllegalStateException("food-child-owner-"+reason);}
}
