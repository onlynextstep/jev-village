package dev.zyzy.jev.city;

import dev.zyzy.jev.city.durability.*;
import java.util.*;
import java.util.concurrent.*;
import java.io.*;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtSizeTracker;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.WorldSavePath;

/** Map-owned settled pickup verification. This owner never inserts, removes,
 * restores or spawns assets. A compact claim is forced before its exact original
 * native capture is admitted; only actual witness force/sync plus closing fences
 * can produce SAVED and VERIFIED. The original pickup seal is immutable. */
public final class CityFoodScatterChildReproof {
    private final CityFoodTransactionService service;
    private final LinkedHashMap<UUID,Run> runs=new LinkedHashMap<>();
    private volatile List<Run> published=List.of();
    private volatile Run active;
    private static final class Run {
        final FoodScatterChildPickupPlan plan;
        final String originalSeal;
        final List<FoodEndpointSaveWitness.Route> routes;
        FoodScatterGroupProjection.Scope registered;
        FoodScatterAdmissionScope scope;
        FoodTransactionWal.Reservation reservation;
        FoodScatterChildReproofRecords.Context context;
        VillagerEntity target;
        FoodInventoryGuard.Lease lease;
        boolean borrowedLease,verified;
        String stage="WAIT_INITIAL";
        long ticks,nextSave;
        Map<FoodEndpointSaveWitness.Route,Long> closingCuts=Map.of();
        CompletableFuture<List<FoodScatterSaveEvidence.FenceCut>> initial,closing;
        CompletableFuture<FoodScatterChildPickupRecoveryReads.Result> read;
        FoodScatterChildPickupRecoveryReads.Result readResult;
        CompletableFuture<Void> readVerified,finalReadVerified;
        final EnumMap<FoodScatterChildReproofRecords.Role,UUID> watches=new EnumMap<>(FoodScatterChildReproofRecords.Role.class);
        final EnumMap<FoodScatterChildReproofRecords.Role,FoodEndpointSaveWitness.Candidate> proofs=new EnumMap<>(FoodScatterChildReproofRecords.Role.class);
        final Map<FoodScatterSaveEvidence.CaptureKey,EnumMap<FoodScatterChildReproofRecords.Role,FoodScatterChildReproofRecords.Capture>> claims=new LinkedHashMap<>();
        Run(FoodTransactionJournalIndex.ChildPickup pickup,FoodEndpointSaveWitness.Route targetRoute){
            plan=pickup.plan();originalSeal=pickup.seal().headHash();
            routes=List.copyOf(new LinkedHashSet<>(List.of(plan.sourceRoute(),targetRoute)));
        }
    }
    CityFoodScatterChildReproof(CityFoodTransactionService service){this.service=Objects.requireNonNull(service);}
    public void installRecovery(){
        requireThread();
        for(var p:index().childPickups().values())if(p.death()==null&&p.seal()!=null&&!runs.containsKey(p.plan().transactionId())){
            var route=index().routeHead(p.plan().targetUuid());
            if(route==null)throw invalid("target-route-missing");
            runs.put(p.plan().transactionId(),new Run(p,route.route()));
        }
        publish();
    }
    /** Called after OWNER_OPEN and full registration publication. Reservation is
     * deliberately deferred until advance: there is one shared WAL writer. */
    public void openRecovery(){requireThread();for(var r:runs.values())if(r.scope==null&&canOpen(r))open(r);publish();}
    private void open(Run r){
        r.registered=service.scatterRegisteredScope();
        r.scope=new FoodScatterAdmissionScope(r.plan.transactionId(),service.scatterAdmission().status().session(),Set.copyOf(r.routes),service.scatterLifetime());
        r.initial=CityFoodScatterOwnerEvidence.cut(service,r.routes,cuts->{r.scope.recordInitialCuts(cuts);publishPolicy(r,false);});
        publishPolicy(r);r.scope.attachInitialFence(r.initial);r.scope.refresh();
    }
    public boolean active(){return active!=null||published.stream().anyMatch(r->r.scope!=null&&!r.verified);}
    public boolean holds(UUID target){return published.stream().anyMatch(r->r.plan.targetUuid().equals(target)
            &&r.scope!=null&&!r.verified);}
    private boolean canOpen(Run r){return !targetOwnerChanging(index(),r.plan.targetUuid())&&!service.scatterTargetOwnerActive(r.plan.targetUuid());}
    public boolean waitingForPriorOwner(){return published.stream().anyMatch(r->!canOpen(r)
            &&(r.scope==null||r.verified));}
    public boolean requiresAdmission(String dimension,String type,int x,int z,NbtCompound raw){
        var route=new FoodEndpointSaveWitness.Route(dimension,type,x,z);
        return published.stream().anyMatch(r->r.scope!=null&&r.routes.contains(route));
    }
    public CompletionStage<OrderedSaveAdmission.Permit> authorize(OrderedSaveAdmission.Capture capture,long forced){
        var route=CityFoodScatterOwnerEvidence.route(capture);var selected=active;
        if(selected==null||selected.scope==null||!selected.routes.contains(route))selected=published.stream()
                .filter(r->!r.verified&&r.scope!=null&&r.routes.contains(route)).findFirst().orElse(null);
        // Closed reproof scopes must not shadow another owner's native saves.
        return selected==null?null:selected.scope.authorize(capture,forced);
    }
    public void advance(boolean paused){
        requireThread();if(paused&&!service.scatterStopping()||service.scatterWriterBusy())return;
        if(active==null)refreshClosedAuthorities();
        if(active==null){active=runs.values().stream().filter(r->!r.verified&&r.scope!=null).findFirst().orElse(null);if(active==null)return;}
        var r=active;r.ticks++;
        if(r.scope.failureCause()!=null)throw invalid("admission-failed");
        if(r.reservation==null)r.reservation=service.scatterWal().reserve(r.plan.transactionId());
        switch(r.stage){
            case "WAIT_INITIAL"->{if(!done(r.initial)||!prepareContext(r))return;r.stage="CAPTURING";publishPolicy(r);request(r);}
            case "CAPTURING"->{
                requireActual(r);if(forcePending(r))return;
                if(!haveCurrentProofs(r)){requestAgain(r);return;}
                r.stage="CLOSING";
                r.closing=CityFoodScatterOwnerEvidence.cut(service,r.routes,cuts->{r.closingCuts=cuts;r.scope.recordFinalOnlyCuts(cuts);publishPolicy(r,false);});
                r.scope.refresh();
            }
            case "CLOSING"->{
                requireActual(r);
                // Fence completion includes held saves. Force and release all
                // bounded original captures before asking whether it completed.
                if(forcePending(r))return;
                if(!done(r.closing)||!haveCurrentProofs(r)){service.scatterWitness().requestSync();return;}
                var root=service.scatterServer().getSavePath(WorldSavePath.ROOT).toAbsolutePath().normalize();
                r.read=FoodScatterChildPickupRecoveryReads.scanSettled(root.resolve("entities"),r.plan,r.registered,
                        service.scatterAdmission().scatterPersistedReader(r.plan.sourceRoute()),r.context).toCompletableFuture();
                r.stage="READING_ALL_NATIVE";
            }
            case "READING_ALL_NATIVE"->{
                requireActual(r);if(!done(r.read))return;
                r.readResult=r.read.join();requireReadAuthority(r);
                r.readVerified=r.readResult.verifyUnchanged().toCompletableFuture();r.stage="VERIFYING_READ_CUT";
            }
            case "VERIFYING_READ_CUT"->{
                requireActual(r);if(!done(r.readVerified))return;requireReadAuthority(r);
                if(!haveCurrentProofs(r)||!done(r.closing))throw invalid("read-native-proof-lost");r.stage="SAVING";
            }
            case "SAVING"->{
                requireActual(r);if(forcePending(r))return;
                if(!haveCurrentProofs(r))throw invalid("closing-proof-lost");
                var state=index().childReproof(r.plan.transactionId());
                for(var role:FoodScatterChildReproofRecords.Role.values()){
                    var cap=state.latestCapture(role);var saved=state.latestSaved(role);
                    if(saved!=null&&saved.captureHash().equals(cap.headHash()))continue;
                    var candidate=r.proofs.get(role);
                    if(!verifySave(candidate))throw invalid("latest-native-proof-required");
                    var evidence=CityFoodScatterOwnerEvidence.proof(r.scope,candidate);
                    if(!evidence.capture().equals(cap.capture()))throw invalid("proof-not-latest-forced-capture");
                    var fence=CityFoodScatterOwnerEvidence.findFence(r.closing.join(),cap.capture().route());
                    var record=FoodScatterChildReproofRecords.Saved.create(cap,evidence,fence,parent(r),index().sequence()+1);
                    append(r,FoodTransactionWal.Kind.CHILD_REPROOF_SAVED,record,()->publishPolicy(r));return;
                }
                r.finalReadVerified=r.readResult.verifyUnchanged().toCompletableFuture();r.stage="VERIFYING";
            }
            case "VERIFYING"->{
                requireActual(r);if(!done(r.finalReadVerified))return;requireReadAuthority(r);
                if(!haveCurrentProofs(r)||!done(r.closing))throw invalid("verified-native-proof-lost");
                var state=index().childReproof(r.plan.transactionId());
                var verified=FoodScatterChildReproofRecords.Verified.create(r.context,state.latestSaved(FoodScatterChildReproofRecords.Role.SOURCE_ABSENCE),
                        state.latestSaved(FoodScatterChildReproofRecords.Role.TARGET_CURRENT),parent(r),index().sequence()+1);
                append(r,FoodTransactionWal.Kind.CHILD_REPROOF_VERIFIED,verified,()->{
                    if(!index().childReproofVerifiedCurrent(r.plan.transactionId()))throw invalid("verified-index-not-current");
                    r.verified=true;r.stage="BOOT_VERIFIED";publishPolicy(r);finish(r);
                });
            }
            default->throw invalid("unknown-stage");
        }
    }
    private void requireReadAuthority(Run r){
        if(r.readResult==null)throw invalid("original-native-scan-missing");
        index().requireChildReproofContext(r.context);
        var latest=FoodScatterChildAuthorityProjection.freeze(index());
        var frozen=index();for(var entry:r.readResult.snapshots().entrySet()){
            service.scatterValidateRead(frozen,entry.getKey(),entry.getValue().raw(),entry.getValue().projection(),Set.of(r.plan.targetUuid()));
            latest.requireSealedRoute(frozen,entry.getKey(),entry.getValue().projection());
        }
    }
    private boolean prepareContext(Run r){
        var p=index().childPickup(r.plan.transactionId());
        if(p==null||p.seal()==null||!r.originalSeal.equals(p.seal().headHash()))throw invalid("original-seal-changed");
        var current=index().endpoint(r.plan.targetUuid());
        if(current==null)throw invalid("registered-target-missing");
        if(current.activeTransaction()!=null||index().childPickupTargetLocked(r.plan.targetUuid())
                ||index().migrationActive(r.plan.targetUuid())||index().markerRetirementActive(r.plan.targetUuid()))return false;
        var death=index().death(r.plan.targetUuid());var childDeath=index().childPickupDeathForTarget(r.plan.targetUuid());FoodInventoryImage actual;
        if(death!=null){
            if(death.seal()==null)return false;
            actual=death.plan().currentImage();
        }else if(childDeath!=null){
            if(childDeath.seal()==null||!index().childDeathVerifiedCurrent(childDeath.plan().transactionId()))return false;
            actual=childDeath.plan().targetImage();
        }else{
            var world=world(r.routes.getLast().dimension());var entity=world.getEntity(r.plan.targetUuid());
            if(!(entity instanceof VillagerEntity villager))return false;
            r.target=villager;
            var state=state(villager);
            if(!state.writable()||!villager.isAlive()||villager.hasVehicle()||villager.hasPassengers()
                    ||world.getEntity(villager.getUuid())!=villager)throw invalid("target-live-object");
            r.lease=FoodEndpointQuarantine.lease(service.scatterServer(),villager.getInventory());r.borrowedLease=r.lease!=null;
            if(r.lease==null)r.lease=FoodInventoryGuard.acquire(service.scatterOwner(),r.plan.transactionId(),villager.getInventory());
            actual=FoodInventoryImage.capture(villager.getInventory(),world.getRegistryManager());
        }
        r.context=FoodScatterChildReproofRecords.context(index(),r.plan.transactionId(),actual);
        if(!r.routes.contains(r.context.targetRoute()))throw invalid("route-changed-during-opening");
        requireActual(r);return true;
    }
    private void requireActual(Run r){
        index().requireChildReproofContext(r.context);
        var pickup=index().childPickup(r.plan.transactionId());
        if(pickup==null||pickup.seal()==null||!pickup.seal().headHash().equals(r.originalSeal))throw invalid("original-seal-changed");
        var sourceLive=world(r.plan.sourceRoute().dimension()).getEntity(r.plan.sourceUuid());
        if(sourceLive!=null&&!sourceLive.isRemoved())throw invalid("settled-source-live-resurrection");
        if(r.context.targetMode()==FoodScatterChildReproofRecords.TargetMode.SEALED_DEATH_NEGATIVE){
            var targetLive=world(r.context.targetRoute().dimension()).getEntity(r.plan.targetUuid());
            if(targetLive!=null&&!targetLive.isRemoved())throw invalid("sealed-death-live-resurrection");
            return;
        }
        var target=r.target;var world=world(r.context.targetRoute().dimension());
        if(target==null||world.getEntity(r.plan.targetUuid())!=target||!target.isAlive()||target.hasVehicle()||target.hasPassengers()
                ||r.lease==null||!r.lease.covers(target.getInventory())||!state(target).writable()
                ||!Objects.equals(state(target).receipt(),r.context.targetReceipt())||!Objects.equals(state(target).birth(),r.context.targetBirth())
                ||!r.context.targetImage().matches(target.getInventory(),world.getRegistryManager())
                ||!residentRoute(world,target).equals(r.context.targetRoute()))throw invalid("target-context-or-lease-changed");
    }
    private boolean forcePending(Run r){
        for(var observed:r.scope.pendingCaptures().stream().sorted(Comparator.comparingLong(c->c.key().captureSequence())).toList()){
            var key=observed.key();if(!insideClosingCut(key,r.closingCuts))continue;
            var roles=roles(r,key.route());var claims=r.claims.get(key);
            for(var role:roles){
                if(claims!=null&&claims.containsKey(role))continue;
                FoodScatterChildReproofCapture.validate(index(),r.context,role,key,observed.capture().payload(),r.registered);
                var claim=FoodScatterChildReproofRecords.Capture.create(r.context,role,key,parent(r),index().sequence()+1);
                append(r,FoodTransactionWal.Kind.CHILD_REPROOF_CAPTURE,claim,()->{
                    r.claims.computeIfAbsent(key,unused->new EnumMap<>(FoodScatterChildReproofRecords.Role.class)).put(role,claim);
                    installWatch(r,claim);publishPolicy(r);
                    service.scatterAdmission().syncCapturePrefix(observed.capture()).whenComplete((unused,error)->{
                        if(error!=null)r.scope.abort(error);
                    });
                });return true;
            }
        }
        return false;
    }
    private void installWatch(Run r,FoodScatterChildReproofRecords.Capture claim){
        var role=claim.role();var old=r.watches.remove(role);if(old!=null)service.scatterWitness().unwatch(old);r.proofs.remove(role);
        UUID watch;
        if(role==FoodScatterChildReproofRecords.Role.SOURCE_ABSENCE){
            var route=claim.capture().route();
            var members=r.registered.members().values().stream().filter(m->m.provisionalOrigin().originalRoute().equals(route)).toList();
            watch=service.scatterWitness().watchGroupNegative(new FoodEndpointSaveWitness.GroupNegative(route,new FoodScatterGroupProjection.Scope(members),Set.of(r.plan.sourceUuid()),claim.capture().snapshotDigest()));
        }else if(r.context.targetMode()==FoodScatterChildReproofRecords.TargetMode.LIVE_POSITIVE)
            watch=service.scatterWitness().watchPositive(r.context.targetReceipt(),r.context.targetRoute());
        else watch=service.scatterWitness().watchNegative(new FoodEndpointSaveWitness.Negative(r.context.targetReceipt(),r.context.targetRoute(),r.context.targetReceipt().operationId(),claim.requiredWalSequence(),claim.capture().snapshotDigest()));
        r.watches.put(role,watch);
    }
    private void publishPolicy(Run r){publishPolicy(r,true);}
    private void publishPolicy(Run r,boolean refresh){
        if(r.scope==null)return;
        var frozen=index();var latest=FoodScatterChildAuthorityProjection.freeze(frozen);var registered=r.registered;
        var context=r.context;var cuts=r.closingCuts;boolean complete=r.verified;
        var sourceRoute=r.plan.sourceRoute();var targetRoute=context==null?r.routes.getLast():context.targetRoute();
        var claims=new LinkedHashMap<FoodScatterSaveEvidence.CaptureKey,Map<FoodScatterChildReproofRecords.Role,FoodScatterChildReproofRecords.Capture>>();
        r.claims.forEach((key,value)->claims.put(key,Map.copyOf(value)));
        var others=service.scatterOtherValidator(registered,Set.of(r.plan.targetUuid()));
        r.scope.publishPolicy(new FoodScatterAdmissionScope.Policy(r.plan.requiredWalSequence(),false,(capture,key,boundary)->{
            if(!insideClosingCut(key,cuts)&&!complete)return FoodScatterAdmissionScope.Decision.waitForProof();
            if(key.captureSequence()<=boundary.initialCuts().getOrDefault(key.route(),-1L)||complete){
                validatePrefix(frozen,latest,registered,r.plan,capture,key);others.accept(capture);
                return new FoodScatterAdmissionScope.Decision(complete?FoodScatterAdmissionScope.Mode.FINAL:FoodScatterAdmissionScope.Mode.PREFIX,frozen.sequence());
            }
            if(context==null)return FoodScatterAdmissionScope.Decision.waitForProof();
            var required=roles(sourceRoute,targetRoute,key.route());var intents=claims.get(key);
            if(!requiredRolesPresent(sourceRoute,targetRoute,key,claims))return FoodScatterAdmissionScope.Decision.waitForProof();
            long sequence=0;
            for(var role:required){FoodScatterChildReproofCapture.validate(frozen,context,role,key,capture.payload(),registered);sequence=Math.max(sequence,intents.get(role).requiredWalSequence());}
            others.accept(capture);return new FoodScatterAdmissionScope.Decision(FoodScatterAdmissionScope.Mode.FINAL,sequence);
        }));if(refresh)r.scope.refresh();
    }
    static boolean insideClosingCut(FoodScatterSaveEvidence.CaptureKey key,Map<FoodEndpointSaveWitness.Route,Long> cuts){
        return cuts.isEmpty()||cuts.containsKey(key.route())&&key.captureSequence()<=cuts.get(key.route());
    }
    static boolean requiredRolesPresent(FoodEndpointSaveWitness.Route source,FoodEndpointSaveWitness.Route target,
            FoodScatterSaveEvidence.CaptureKey key,Map<FoodScatterSaveEvidence.CaptureKey,? extends Map<FoodScatterChildReproofRecords.Role,?>> forced){
        var claims=forced.get(key);return claims!=null&&claims.keySet().containsAll(roles(source,target,key.route()));
    }
    private static void validatePrefix(FoodTransactionJournalIndex frozen,FoodScatterChildAuthorityProjection.View latest,
            FoodScatterGroupProjection.Scope registered,FoodScatterChildPickupPlan plan,OrderedSaveAdmission.Capture raw,FoodScatterSaveEvidence.CaptureKey key){
        var projection=FoodEndpointSnapshot.capture(key.route().dimension(),key.route().storageType(),key.route().chunkX(),key.route().chunkZ(),raw.payload(),key.kind()==OrderedSaveAdmission.Kind.DELETION,registered);
        latest.requireSealedRoute(frozen,key.route(),projection);
        if(projection.entities().contains(plan.sourceUuid()))throw invalid("prefix-source-resurrection");
        var targetRoute=frozen.routeHead(plan.targetUuid());var death=frozen.death(plan.targetUuid());
        if(targetRoute!=null&&targetRoute.route().equals(key.route())&&death==null
                &&frozen.childPickupDeathForTarget(plan.targetUuid())==null)requireLiveTargetRoot(raw.payload(),plan.targetUuid());
    }
    static void requireLiveTargetRoot(byte[] bytes,UUID target){
        final NbtCompound raw;
        if(bytes==null||bytes.length>2*1024*1024)throw invalid("prefix-native-decode");
        try(var input=new DataInputStream(new ByteArrayInputStream(bytes))){
            raw=NbtIo.readCompound(input,NbtSizeTracker.of(8*1024*1024));
            if(input.available()!=0)throw new IOException("CAPTURE_TRAILING_BYTES");
        }catch(IOException e){throw invalid("prefix-native-decode");}
        if(!(raw.get("Entities") instanceof NbtList list)||list.getHeldType()!=10)throw invalid("prefix-native-entities");
        NbtCompound found=null;
        for(var value:list){var node=(NbtCompound)value;if(!node.containsUuid("UUID")||!target.equals(node.getUuid("UUID")))continue;
            if(found!=null||!"minecraft:villager".equals(node.getString("id"))||node.contains("Passengers"))throw invalid("prefix-native-target-root");found=node;}
        if(found==null||!found.contains("Health",5)||!Float.isFinite(found.getFloat("Health"))||found.getFloat("Health")<=0
                ||!found.contains("DeathTime",2)||found.getShort("DeathTime")!=0)throw invalid("prefix-native-target-life");
    }
    private static Set<FoodScatterChildReproofRecords.Role> roles(Run r,FoodEndpointSaveWitness.Route route){
        return roles(r.plan.sourceRoute(),r.context==null?r.routes.getLast():r.context.targetRoute(),route);
    }
    static Set<FoodScatterChildReproofRecords.Role> roles(FoodEndpointSaveWitness.Route source,FoodEndpointSaveWitness.Route target,FoodEndpointSaveWitness.Route route){
        var roles=EnumSet.noneOf(FoodScatterChildReproofRecords.Role.class);
        if(route.equals(source))roles.add(FoodScatterChildReproofRecords.Role.SOURCE_ABSENCE);
        if(route.equals(target))roles.add(FoodScatterChildReproofRecords.Role.TARGET_CURRENT);
        if(roles.isEmpty())throw invalid("unknown-role-route");return roles;
    }
    public boolean ownsWatch(FoodEndpointSaveWitness.Candidate candidate){return candidate!=null&&published.stream().anyMatch(r->r.watches.containsValue(candidate.watchId()));}
    public boolean verifySave(FoodEndpointSaveWitness.Candidate candidate){
        requireThread();if(candidate==null||!candidate.ownerSession().equals(service.scatterWitness().status().session())||!service.scatterWitness().isLatest(candidate))return false;
        var r=published.stream().filter(run->run.watches.containsValue(candidate.watchId())).findFirst().orElse(null);
        if(r==null||r.context==null)return false;
        var observed=CityFoodScatterOwnerEvidence.exactCapture(r.scope,candidate);if(observed==null)return false;
        var role=r.watches.entrySet().stream().filter(e->e.getValue().equals(candidate.watchId())).map(Map.Entry::getKey).findFirst().orElseThrow();
        var state=index().childReproof(r.plan.transactionId());var claim=state==null?null:state.latestCapture(role);
        if(claim==null||!claim.capture().equals(observed.key())||!claim.context().headHash().equals(r.context.headHash()))return false;
        requireActual(r);FoodScatterChildReproofCapture.validate(index(),r.context,role,observed.key(),candidate.actualSnapshot().bytes(),r.registered);return true;
    }
    public void acceptProof(FoodEndpointSaveWitness.Candidate candidate){
        requireThread();if(!ownsWatch(candidate)||!verifySave(candidate))return;
        for(var r:published)for(var e:r.watches.entrySet())if(e.getValue().equals(candidate.watchId()))r.proofs.put(e.getKey(),candidate);
    }
    private boolean haveCurrentProofs(Run r){
        var state=index().childReproof(r.plan.transactionId());if(state==null)return false;
        for(var role:FoodScatterChildReproofRecords.Role.values()){
            var candidate=r.proofs.get(role);var cap=state.latestCapture(role);
            if(candidate==null||cap==null||!service.scatterWitness().isLatest(candidate))return false;
            var actual=CityFoodScatterOwnerEvidence.exactCapture(r.scope,candidate);if(actual==null||!actual.key().equals(cap.capture()))return false;
        }return true;
    }
    public void refreshClosedAuthorities(){
        requireThread();installRecovery();
        for(var r:new ArrayList<>(runs.values())){
            if(r.scope==null){if(canOpen(r))open(r);continue;}
            if(r.verified&&canOpen(r)
                    &&(!index().childReproofVerifiedCurrent(r.plan.transactionId())||actualContextChanged(r))){
                var route=index().routeHead(r.plan.targetUuid());if(route==null)throw invalid("new-context-route-missing");
                var next=new Run(index().childPickup(r.plan.transactionId()),route.route());runs.put(r.plan.transactionId(),next);open(next);
            }else publishPolicy(r);
        }
        publish();
    }
    static boolean targetOwnerChanging(FoodTransactionJournalIndex index,UUID target){
        var endpoint=index.endpoint(target);var death=index.death(target);var childDeath=index.childPickupDeathForTarget(target);
        return endpoint!=null&&endpoint.activeTransaction()!=null||index.childPickupTargetLocked(target)
                ||index.migrationActive(target)||index.markerRetirementActive(target)
                ||death!=null&&death.seal()==null
                ||childDeath!=null&&(childDeath.seal()==null||!index.childDeathVerifiedCurrent(childDeath.plan().transactionId()));
    }
    private boolean actualContextChanged(Run r){
        if(r.context==null||r.context.targetMode()!=FoodScatterChildReproofRecords.TargetMode.LIVE_POSITIVE)return false;
        var endpoint=index().endpoint(r.plan.targetUuid());
        // A changing owner retains the route; its intermediate image is not a
        // new settled context. Service dispatch must give that owner priority.
        if(endpoint==null||endpoint.activeTransaction()!=null||index().childPickupTargetLocked(r.plan.targetUuid())
                ||index().migrationActive(r.plan.targetUuid())||index().markerRetirementActive(r.plan.targetUuid())
                ||index().death(r.plan.targetUuid())!=null||index().childPickupDeathForTarget(r.plan.targetUuid())!=null)return false;
        var entity=world(r.context.targetRoute().dimension()).getEntity(r.plan.targetUuid());
        return entity instanceof VillagerEntity target&&target.isAlive()
                &&!r.context.targetImage().matches(target.getInventory(),service.scatterServer().getRegistryManager());
    }
    private void request(Run r){
        for(var route:r.routes){
            var currentWorld=world(route.dimension());var chunk=new ChunkPos(route.chunkX(),route.chunkZ());
            if(r.context.targetMode()==FoodScatterChildReproofRecords.TargetMode.SEALED_DEATH_NEGATIVE&&route.equals(r.context.targetRoute()))
                FoodSealedDeathEmptySave.request(currentWorld,index(),r.context,()->FoodEndpointSaveRequests.requestResidentChunk(currentWorld,chunk));
            else FoodEndpointSaveRequests.requestResidentChunk(currentWorld,chunk);
        }
        service.scatterWitness().requestSync();r.nextSave=r.ticks+10;
    }
    private void requestAgain(Run r){if(r.ticks>=r.nextSave)request(r);}
    private String parent(Run r){var state=index().childReproof(r.plan.transactionId());return state==null?r.originalSeal:state.latestHash();}
    private void append(Run r,FoodTransactionWal.Kind kind,FoodScatterChildReproofRecords.Payload record,Runnable next){service.scatterAppend(FoodScatterChildReproofRecords.event(r.plan,kind,record),r.reservation,next);}
    private void finish(Run r){
        for(var watch:r.watches.values())service.scatterWitness().unwatch(watch);r.watches.clear();
        if(r.lease!=null){if(r.borrowedLease)FoodEndpointQuarantine.releaseVerified(service.scatterServer(),r.target.getInventory());else r.lease.close();r.lease=null;}
        if(r.reservation!=null){service.scatterWal().releaseReservation(r.reservation);r.reservation=null;}if(active==r)active=null;
    }
    public void release(){requireThread();for(var r:runs.values()){if(r.lease!=null&&!r.borrowedLease)r.lease.close();for(var watch:r.watches.values())service.scatterWitness().unwatch(watch);r.watches.clear();}}
    /** Service owns the shutdown event loop and dispatches every owner's proofs.
     * This hook performs one nonblocking step; it never consumes foreign proofs. */
    public void drainBeforeShutdown(){advance(false);}
    public Object status(){var rows=new ArrayList<Object>();for(var r:published){var row=new LinkedHashMap<String,Object>();row.put("transaction",r.plan.transactionId());row.put("stage",r.stage);row.put("pickupSealHash",r.originalSeal);row.put("context",r.context);row.put("scope",r.scope==null?null:r.scope.status());row.put("closingCuts",r.closingCuts);row.put("verified",r.verified);row.put("readEvidence",r.readResult==null?null:r.readResult.evidence());row.put("current",service.scatterIndex()!=null&&service.scatterIndex().childReproofVerifiedCurrent(r.plan.transactionId()));row.put("reproof",service.scatterIndex()==null?null:service.scatterIndex().childReproof(r.plan.transactionId()));rows.add(row);}return Map.of("apiRequests",0,"mechanicalVerification",true,"runs",rows);}
    private void publish(){published=List.copyOf(runs.values());}
    private FoodTransactionJournalIndex index(){return Objects.requireNonNull(service.scatterIndex());}
    private static boolean done(CompletableFuture<?> f){if(f==null||!f.isDone())return false;f.join();return true;}
    private ServerWorld world(String dimension){for(var world:service.scatterServer().getWorlds())if(world.getRegistryKey().getValue().toString().equals(dimension))return world;throw invalid("dimension-unavailable");}
    private static FoodEndpointSaveWitness.Route residentRoute(ServerWorld world,VillagerEntity target){var pos=target.getBlockPos();return new FoodEndpointSaveWitness.Route(world.getRegistryKey().getValue().toString(),"entities",pos.getX()>>4,pos.getZ()>>4);}
    private static FoodEndpointState state(VillagerEntity target){return ((FoodEndpointAccess)target).jev$foodEndpointState();}
    private void requireThread(){if(!service.scatterServer().isOnThread())throw invalid("server-thread-required");}
    private static IllegalStateException invalid(String reason){return new IllegalStateException("food-child-reproof-owner-"+reason);}
}
