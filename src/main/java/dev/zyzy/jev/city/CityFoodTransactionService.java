package dev.zyzy.jev.city;

import dev.zyzy.jev.city.durability.*;
import net.minecraft.block.entity.BarrelBlockEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.inventory.Inventory;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtElement;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import java.lang.ref.WeakReference;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.atomic.AtomicReference;

/** Map-owned asynchronous execution. Development opt-in until terminal event recovery is complete. */
public final class CityFoodTransactionService {
    private static final Map<MinecraftServer,CityFoodTransactionService> SERVICES=Collections.synchronizedMap(new IdentityHashMap<>());
    private static final Set<String> DISPOSAL_PAUSE_POINTS=Set.of("BIRTH_CLEANUP_ACK_BEFORE_INSTALL",
            "BIRTH_CANCELLATION_SAVED_BEFORE_RELEASE","BIRTH_RELEASE_ACK_BEFORE_UNLOCK");
    private final MinecraftServer server;
    private final UUID owner=UUID.randomUUID();
    private final FoodTransactionWal wal;
    private final FoodRejectedSnapshotEvidence rejectedSnapshots;
    private FoodSaveAdmissionBridge.Session admission;
    private final FoodEndpointSaveWitness.Session witness;
    private final CompletableFuture<Void> authorizationReady=new CompletableFuture<>();
    private final CompletionStage<FoodTransactionJournalIndex> loadIndex;
    private final CompletableFuture<FoodLegacyNativeReadAccess> legacyReader=new CompletableFuture<>();
    private volatile List<FoodLegacyResidentRouteBootstrap.Fact> legacyStartupReads=List.of();
    private final AtomicReference<FoodTransactionWal.Loaded> loaded=new AtomicReference<>();
    private final AtomicReference<Ack> ack=new AtomicReference<>();
    private final AtomicReference<String> ioFailure=new AtomicReference<>();
    private volatile FoodTransactionJournalIndex index;
    private volatile Map<UUID,FoodEndpointSaveWitness.Route> routes=Map.of();
    private volatile AuthorizationView publishedAuthority=new AuthorizationView(null,Map.of(),"LOADING");
    private final ArrayList<WeakReference<Object>> exposed=new ArrayList<>();
    private final LinkedHashMap<UUID,Result> results=new LinkedHashMap<>();
    private List<FoodTransactionWal.Frame> replay=List.of();
    private int replayCursor;
    private Runnable afterAck;
    private Job job;
    private RouteBinding routeBinding;
    private MigrationRun migration;
    private Map<String,Object> lastMigration=Map.of();
    private MarkerRetirement retirement;
    private Map<String,Object> lastRetirement=Map.of();
    private ResidentDeath residentDeath;
    private Map<String,Object> lastResidentDeath=Map.of();
    private final Set<UUID> verifiedDeaths=new HashSet<>();
    private static final Set<String> DEATH_PAUSE_POINTS=Set.of("RESIDENT_DEATH_BEFORE_PREPARED_FORCE",
            "RESIDENT_DEATH_PREPARED_BEFORE_ABSENCE","RESIDENT_DEATH_ABSENCE_SAVED_BEFORE_SEAL",
            "RESIDENT_DEATH_SEALED_BEFORE_RELEASE");
    private final Map<UUID,WeakReference<VillagerEntity>> verifiedRoutes=new HashMap<>();
    private AnchorRecovery anchorRecovery;
    private final Map<UUID,FoodSourceBaselineRegistrationScope> sourceRegistrations=new LinkedHashMap<>();
    private final FoodSourceRegistrationOwnerLifetime sourceRegistrationOwnerLifetime=new FoodSourceRegistrationOwnerLifetime();
    private final CityFoodSourceScatter sourceScatter=new CityFoodSourceScatter(this);
    private final CityFoodScatterChildPickup childPickup=new CityFoodScatterChildPickup(this);
    private final CityFoodScatterChildReproof childReproof=new CityFoodScatterChildReproof(this);
    private Map<String,Object> lastSourceRegistration=Map.of();
    private BirthRecovery birthRecovery;
    private final Map<UUID,Abandonment> abandonments=new LinkedHashMap<>();
    private final Map<UUID,BirthCleanup> cleanups=new LinkedHashMap<>();
    private long birthRecoveryCursor,anchorRecoveryCursor;
    private boolean nextBirthRecovery=true;
    private final ArrayList<RegistrationResult> completedRegistrations=new ArrayList<>();
    private final ArrayList<RegistrationResult> completedBirthRegistrations=new ArrayList<>();
    private Map<String,Object> lastCompletedBinding=Map.of();
    private String phase="LOADING",pauseAt="none";
    private volatile String failure="none";
    private boolean paused,stopping;
    private boolean migrationShutdownSaveDue;
    private long migrationShutdownNextPass,migrationShutdownNextSave;
    private static final long MIGRATION_SHUTDOWN_TIMEOUT_NANOS=java.util.concurrent.TimeUnit.SECONDS.toNanos(60);
    private long ticks;
    private record Ack(FoodTransactionWal.Frame frame) {}
    public record Result(UUID transaction,String state,int quantity,String provider) {}
    public record RegistrationResult(UUID endpoint,String head,long retiredSequence) {}
    private static final class Abandonment {
        final UUID endpoint,operation;
        final FoodEndpointSaveWitness.Route route;
        final AtomicReference<Object> completedFence=new AtomicReference<>();
        Object fence;
        String stage="WAIT_NATIVE_FENCE";
        Abandonment(UUID endpoint,UUID operation,FoodEndpointSaveWitness.Route route){
            this.endpoint=endpoint;this.operation=operation;this.route=route;
        }
    }
    private static final class BirthCleanup {
        final FoodBirthCleanupPlan plan;
        final AtomicReference<CleanupFenceAck> completedFence=new AtomicReference<>();
        long fenceGeneration;
        WeakReference<Inventory> observed=new WeakReference<>(null);
        FoodInventoryGuard.Lease lease;
        UUID watch;
        Object cleanupFence;
        Object releaseFence;
        FoodInventoryImage proofImage;
        boolean saved,queued,releaseRequested;
        String stage="INSTALL_CANCELLATION";
        BirthCleanup(FoodBirthCleanupPlan plan){this.plan=plan;proofImage=plan.image();}
    }
    private record CleanupFenceAck(long generation,Object result) {}

    private record MigrationAuthority(AuthorizationView view,FoodResidentMigrationPlan plan) {}
    private record RetirementAuthority(AuthorizationView view,FoodResidentMarkerRetirementPlan plan) {}
    private record DeathAuthority(AuthorizationView view,FoodResidentDeathPlan plan) {}
    /** The bridge registers ordinal/cut atomically. Only immutable native bytes cross threads. */
    private static final class DeathScope {
        final UUID endpoint;final FoodEndpointSaveWitness.Route route;final AuthorizationView before;
        final long initialCut;
        FoodEndpointSaveWitness.Route sourceRoute;final java.util.concurrent.ConcurrentLinkedQueue<OrderedSaveAdmission.Capture> sourceCaptures=new java.util.concurrent.ConcurrentLinkedQueue<>();final java.util.concurrent.atomic.AtomicInteger sourceCount=new java.util.concurrent.atomic.AtomicInteger();final java.util.concurrent.atomic.AtomicLong sourceBytes=new java.util.concurrent.atomic.AtomicLong();volatile long sourceFinalCut=Long.MAX_VALUE;
        final CompletableFuture<DeathAuthority> prepared=new CompletableFuture<>();
        final CompletableFuture<AuthorizationView> finished=new CompletableFuture<>();
        final java.util.concurrent.ConcurrentLinkedQueue<MigrationCapture> captures=new java.util.concurrent.ConcurrentLinkedQueue<>();
        final java.util.concurrent.atomic.AtomicInteger retained=new java.util.concurrent.atomic.AtomicInteger();
        final java.util.concurrent.atomic.AtomicLong bytes=new java.util.concurrent.atomic.AtomicLong();
        volatile long finalCut=Long.MAX_VALUE;
        DeathScope(UUID endpoint,FoodEndpointSaveWitness.Route route,AuthorizationView before,long initialCut){
            this.endpoint=endpoint;this.route=route;this.before=before;this.initialCut=initialCut;
        }
        CompletionStage<OrderedSaveAdmission.Permit> authorize(OrderedSaveAdmission.Capture c){
            if(finished.isDone())return finished.thenApplyAsync(v->authorizeFrozenCapture(c,v));
            if(before!=null&&route.equals(captureRoute(c))&&c.sequence()<=initialCut){
                try{return CompletableFuture.completedFuture(authorizeFrozenCapture(c,before));}
                catch(RuntimeException bad){return CompletableFuture.failedFuture(bad);}
            }
            if(retained.incrementAndGet()>MIGRATION_CAPTURE_LIMIT){retained.decrementAndGet();return CompletableFuture.failedFuture(new IllegalStateException("death-capture-capacity"));}
            long size=c.payload().length;
            if(bytes.addAndGet(size)>MIGRATION_MAX_NBT_BYTES){bytes.addAndGet(-size);retained.decrementAndGet();return CompletableFuture.failedFuture(new IllegalStateException("death-capture-bytes"));}
            var permit=new CompletableFuture<OrderedSaveAdmission.Permit>();
            finished.whenCompleteAsync((v,e)->{if(e!=null)permit.completeExceptionally(e);else if(!permit.isDone())try{permit.complete(authorizeFrozenCapture(c,v));}catch(RuntimeException bad){permit.completeExceptionally(bad);}});
            prepared.whenCompleteAsync((a,e)->{
                if(e!=null){permit.completeExceptionally(e);return;}
                if(permit.isDone()||c.sequence()>finalCut)return;
                try{
                    if(sourceRoute!=null&&sourceRoute.equals(captureRoute(c))){
                        if(c.sequence()>sourceFinalCut)return;
                        authorizeDeathOwnerCapture(c,a);
                        if(sourceCount.incrementAndGet()>MIGRATION_CAPTURE_LIMIT||sourceBytes.addAndGet(c.payload().length)>MIGRATION_MAX_NBT_BYTES)throw new IllegalStateException("death-source-capture-capacity");sourceCaptures.add(c);
                        permit.complete(OrderedSaveAdmission.Permit.forForced(c,a.view().index().sequence()));return;
                    }
                    boolean present=validateDeathCapture(c,a.plan(),FoodScatterChildAuthorityProjection.freeze(a.view().index()).registeredScope());
                    if(present){
                        if(before==null)throw new IllegalStateException("death-recovered-animation-not-authorized");
                        authorizeDeathOwnerCapture(c,a);
                        permit.complete(OrderedSaveAdmission.Permit.forForced(c,a.view().index().sequence()));
                    }else{
                        authorizeDeathOwnerCapture(c,a);
                        captures.add(new MigrationCapture(c,permit));
                    }
                }catch(RuntimeException bad){permit.completeExceptionally(bad);}
            });
            return permit.whenComplete((v,e)->{retained.decrementAndGet();bytes.addAndGet(-size);}).minimalCompletionStage();
        }
    }
    private static final class DeathAbsenceCapture {
        final FoodResidentDeathAbsence record;final MigrationCapture capture;UUID watch;
        FoodResidentMigrationSaved.SaveProof proof;
        DeathAbsenceCapture(FoodResidentDeathAbsence record,MigrationCapture capture){this.record=record;this.capture=capture;}
    }
    private static final class ResidentDeath {
        final UUID endpoint,operation;final DeathScope scope;
        final AtomicReference<Object> fenceAck=new AtomicReference<>();
        WeakReference<VillagerEntity> original=new WeakReference<>(null);
        FoodInventoryGuard.Lease lease;boolean ownLease,recovered,captured;
        VillagerEntity transferredDeadOriginal;
        FoodScatterAdmissionScope inheritedChildScope;
        FoodEndpointRouteHead routeHead;FoodEndpointReceipt before;FoodInventoryImage image;byte[] nativeNbt;
        Job parentJob;FoodResidentDeathRouteProvenance provenance;FoodEndpointBirth routeBirth,sourceObservedBirth;final AtomicReference<Object> provenanceAck=new AtomicReference<>();boolean provenanceRequested;String provenanceFailure,dispositionFailure;FoodEndpointReceipt sourceObservedReceipt;FoodInventoryImage sourceObservedImage;
        WeakReference<BarrelBlockEntity> sourceOriginal=new WeakReference<>(null);FoodInventoryGuard.Lease sourceLease;boolean ownSourceLease;
        FoodSaveAdmissionBridge.ScopedCaptureCut sourceInitialCut,sourceCut;FoodSaveAdmissionBridge.EpochFence sourceInitialFence,sourceFence;
        final AtomicReference<Object> sourceFenceAck=new AtomicReference<>();UUID sourceWatch;FoodEndpointSaveWitness.Candidate sourceProof;
        OrderedSaveAdmission.Capture sourceCapture;FoodActiveResidentDeathSourceSaved sourceSaved;boolean sourceInstalled,sourceDelegated;FoodEndpointReceipt sourceExpectedReceipt;FoodInventoryImage sourceExpectedImage;
        long worldTick;FoodResidentDeathPlan plan;
        String stage="BEFORE_NATIVE_DEATH",lastResult="none";
        FoodSaveAdmissionBridge.EpochFence initialFence,finalFence;
        FoodSaveAdmissionBridge.ScopedCaptureCut finalCut;
        final TreeMap<Long,MigrationCapture> pending=new TreeMap<>();
        final LinkedHashMap<UUID,DeathAbsenceCapture> watched=new LinkedHashMap<>();
        DeathAbsenceCapture latest;
        ResidentDeath(UUID endpoint,UUID operation,DeathScope scope){this.endpoint=endpoint;this.operation=operation;this.scope=scope;}
    }
    /** One route, bounded immutable captures. Late callbacks always use the final authority. */
    private static final class RetirementScope {
        final FoodEndpointSaveWitness.Route route;
        final CompletableFuture<RetirementAuthority> prepared=new CompletableFuture<>();
        final CompletableFuture<AuthorizationView> finished=new CompletableFuture<>();
        final java.util.concurrent.ConcurrentLinkedQueue<OrderedSaveAdmission.Capture> captures=new java.util.concurrent.ConcurrentLinkedQueue<>();
        final java.util.concurrent.atomic.AtomicInteger count=new java.util.concurrent.atomic.AtomicInteger();
        final java.util.concurrent.atomic.AtomicLong bytes=new java.util.concurrent.atomic.AtomicLong();
        final java.util.concurrent.atomic.AtomicInteger retained=new java.util.concurrent.atomic.AtomicInteger();
        volatile long oldMarkerCut=Long.MAX_VALUE;
        RetirementScope(FoodEndpointSaveWitness.Route route){this.route=route;}
        CompletionStage<OrderedSaveAdmission.Permit> authorize(OrderedSaveAdmission.Capture c){
            if(finished.isDone())return finished.thenApplyAsync(v->authorizeFrozenCapture(c,v));
            if(retained.incrementAndGet()>MIGRATION_CAPTURE_LIMIT){retained.decrementAndGet();return CompletableFuture.failedFuture(new IllegalStateException("retirement-retained-capacity"));}
            return prepared.thenApplyAsync(a->{
                if(finished.isDone())return authorizeFrozenCapture(c,finished.getNow(null));
                authorizeFrozenChangingCapture(c,a.view(),new FoodScatterChildAuthorityProjection.ChangingTarget(FoodScatterChildAuthorityProjection.ChangingOwnerKind.RETIREMENT,a.plan().marker().rootUuid(),a.plan().operationId()),oldMarkerCut);
                int n=count.incrementAndGet();long b=bytes.addAndGet(c.payload().length);
                if(n>MIGRATION_CAPTURE_LIMIT||b>MIGRATION_MAX_NBT_BYTES){count.decrementAndGet();bytes.addAndGet(-c.payload().length);throw new IllegalStateException("retirement-capture-capacity");}
                captures.add(c);return OrderedSaveAdmission.Permit.forForced(c,a.view().index().sequence());
            }).whenComplete((v,e)->retained.decrementAndGet());
        }
    }
    private static final class MarkerRetirement {
        final UUID endpoint,operation;final RetirementScope scope;
        FoodResidentMarkerRetirementPlan plan;
        WeakReference<VillagerEntity> original=new WeakReference<>(null);FoodInventoryGuard.Lease lease;
        String stage="WAIT_INITIAL_FENCE",lastResult="none";UUID watch;
        final AtomicReference<Object> fenceAck=new AtomicReference<>();
        FoodSaveAdmissionBridge.EpochFence initialFence,oldFence,finalFence;
        FoodSaveAdmissionBridge.ScopedCaptureCut finalCut;
        FoodResidentMigrationSaved.SaveProof proof;OrderedSaveAdmission.Capture proofCapture;
        final Map<String,OrderedSaveAdmission.Capture> captures=new LinkedHashMap<>();
        MarkerRetirement(FoodResidentMarkerRetirementPlan plan){this.plan=plan;endpoint=plan.marker().rootUuid();operation=plan.operationId();scope=new RetirementScope(plan.routeHead().route());}
    }
    private static final int MIGRATION_CAPTURE_LIMIT=16;
    private static final int MIGRATION_MAX_NBT_BYTES=8*1024*1024;
    private record MigrationCapture(OrderedSaveAdmission.Capture capture,CompletableFuture<OrderedSaveAdmission.Permit> permit) {}
    /** Native capture ownership lives in the bridge; this bounded scope holds only immutable references and permits. */
    private static final class MigrationScope {
        final UUID endpoint;final FoodEndpointSaveWitness.Route from,to;final FoodScatterGroupProjection.Scope registeredScope;
        final CompletableFuture<MigrationAuthority> prepared=new CompletableFuture<>();
        final CompletableFuture<AuthorizationView> finished=new CompletableFuture<>();
        final java.util.concurrent.ConcurrentLinkedQueue<MigrationCapture> source=new java.util.concurrent.ConcurrentLinkedQueue<>();
        final java.util.concurrent.ConcurrentLinkedQueue<OrderedSaveAdmission.Capture> destination=new java.util.concurrent.ConcurrentLinkedQueue<>();
        final java.util.concurrent.atomic.AtomicInteger retained=new java.util.concurrent.atomic.AtomicInteger();
        final java.util.concurrent.atomic.AtomicInteger destinationCount=new java.util.concurrent.atomic.AtomicInteger();
        final java.util.concurrent.atomic.AtomicLong destinationBytes=new java.util.concurrent.atomic.AtomicLong();
        volatile long cut=-1;volatile long preMarkerCaptures;
        MigrationScope(UUID endpoint,FoodEndpointSaveWitness.Route from,FoodEndpointSaveWitness.Route to,FoodScatterGroupProjection.Scope registeredScope){this.endpoint=endpoint;this.from=from;this.to=to;this.registeredScope=registeredScope;}
        boolean contains(OrderedSaveAdmission.Capture c){var route=captureRoute(c);return from.equals(route)||to.equals(route);}
        CompletionStage<OrderedSaveAdmission.Permit> authorize(OrderedSaveAdmission.Capture c){
            if(finished.isDone())return finished.thenApplyAsync(view->authorizeFrozenCapture(c,view));
            if(retained.incrementAndGet()>MIGRATION_CAPTURE_LIMIT){retained.decrementAndGet();return CompletableFuture.failedFuture(new IllegalStateException("migration-capture-capacity"));}
            if(from.equals(captureRoute(c))){
                try{var projection=captureProjection(c,registeredScope);if(projection.entities().contains(endpoint))throw new IllegalStateException("migration-source-not-absence");}
                catch(RuntimeException invalid){retained.decrementAndGet();return CompletableFuture.failedFuture(invalid);}
                var permit=new CompletableFuture<OrderedSaveAdmission.Permit>();source.add(new MigrationCapture(c,permit));
                finished.whenCompleteAsync((view,error)->{if(error!=null)permit.completeExceptionally(error);else if(!permit.isDone())try{permit.complete(authorizeFrozenCapture(c,view));}catch(RuntimeException invalid){permit.completeExceptionally(invalid);}});
                return permit.whenComplete((v,e)->retained.decrementAndGet()).minimalCompletionStage();
            }
            return prepared.thenApplyAsync(authority->{
                if(finished.isDone())return authorizeFrozenCapture(c,finished.getNow(null));
                authorizeFrozenChangingCapture(c,authority.view(),new FoodScatterChildAuthorityProjection.ChangingTarget(FoodScatterChildAuthorityProjection.ChangingOwnerKind.MIGRATION,endpoint,authority.plan().operationId()),0);
                var node=migrationRoot(c,endpoint);
                if(!authority.plan().marker().toNbt().equals(node.get(FoodResidentMigrationMarker.TAG)))preMarkerCaptures++;
                int count=destinationCount.incrementAndGet();long bytes=destinationBytes.addAndGet(c.payload().length);
                if(count>MIGRATION_CAPTURE_LIMIT||bytes>MIGRATION_MAX_NBT_BYTES){destinationCount.decrementAndGet();destinationBytes.addAndGet(-c.payload().length);throw new IllegalStateException("migration-destination-capacity");}
                destination.add(c);return OrderedSaveAdmission.Permit.forForced(c,authority.view().index().sequence());
            }).whenComplete((v,e)->retained.decrementAndGet());
        }
    }
    private static final class MigrationRun {
        final UUID endpoint,operation;final MigrationScope scope;
        WeakReference<VillagerEntity> original=new WeakReference<>(null);FoodInventoryGuard.Lease lease;
        FoodResidentMigrationPlan plan;FoodResidentMigrationSaved saved;
        UUID destinationWatch,sourceWatch;
        FoodResidentMigrationSaved.SaveProof destinationProof,absenceProof;
        MigrationCapture currentCapture;
        final AtomicReference<Object> fenceAck=new AtomicReference<>();
        FoodSaveAdmissionBridge.EpochFence sourceFence,finalFence;
        FoodSaveAdmissionBridge.ScopedCaptureCut cut;
        boolean queued,recovered;String stage="WAIT_SOURCE_FENCE",lastResult="none";
        final Map<String,OrderedSaveAdmission.Capture> destinationCaptures=new LinkedHashMap<>();
        OrderedSaveAdmission.Capture proofDestination,proofSource;
        Map<String,Object> lastProofRejected=Map.of();
        MigrationRun(UUID endpoint,UUID operation,MigrationScope scope){this.endpoint=endpoint;this.operation=operation;this.scope=scope;}
    }
    private static FoodEndpointSaveWitness.Route captureRoute(OrderedSaveAdmission.Capture c){return new FoodEndpointSaveWitness.Route(c.owner().dimension(),c.owner().storageType(),c.chunk().x(),c.chunk().z());}
    private static FoodEndpointSnapshot.Projection captureProjection(OrderedSaveAdmission.Capture c){return captureProjection(c,FoodScatterGroupProjection.Scope.EMPTY);}
    private static FoodEndpointSnapshot.Projection captureProjection(OrderedSaveAdmission.Capture c,FoodScatterGroupProjection.Scope scope){return FoodEndpointSnapshot.capture(c.owner().dimension(),c.owner().storageType(),c.chunk().x(),c.chunk().z(),c.payload(),c.kind()==OrderedSaveAdmission.Kind.DELETION,scope);}
    private static String snapshotHash(byte[] bytes){try{return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes));}catch(java.security.NoSuchAlgorithmException impossible){throw new IllegalStateException(impossible);}}
    private static NbtCompound migrationRoot(OrderedSaveAdmission.Capture c,UUID id){
        try(var in=new java.io.DataInputStream(new java.io.ByteArrayInputStream(c.payload()))){
            var n=net.minecraft.nbt.NbtIo.readCompound(in,net.minecraft.nbt.NbtSizeTracker.of(MIGRATION_MAX_NBT_BYTES));
            if(in.available()!=0||!(n.get("Entities") instanceof NbtList entities))throw new IllegalStateException("migration-entity-list");
            NbtCompound found=null;for(var item:entities)if(item instanceof NbtCompound node&&node.containsUuid("UUID")&&node.getUuid("UUID").equals(id)){
                if(found!=null||node.contains("Passengers"))throw new IllegalStateException("migration-root-duplicate-or-passengers");found=node;}
            if(found==null)throw new IllegalStateException("migration-root-missing");return found;
        }catch(java.io.IOException malformed){throw new IllegalStateException("migration-nbt",malformed);}
    }
    static void validateMigrationDestination(OrderedSaveAdmission.Capture c,FoodResidentMigrationPlan plan){
        validateMigrationDestination(c,plan,FoodScatterGroupProjection.Scope.EMPTY);
    }
    static void validateMigrationDestination(OrderedSaveAdmission.Capture c,FoodResidentMigrationPlan plan,FoodScatterGroupProjection.Scope scope){
        if(!captureRoute(c).equals(plan.to())||c.kind()==OrderedSaveAdmission.Kind.DELETION)throw new IllegalStateException("migration-destination-route");
        var projection=captureProjection(c,scope);var node=migrationRoot(c,plan.rootUuid());
        FoodResidentRouteIdentity.requireNativeIdentity(plan.birth(),plan.legacyOrigin(),plan.receipt(),node);
        FoodResidentRouteIdentity.requireProjection(plan.birth(),plan.legacyOrigin(),plan.receipt(),projection,plan.image());
        var pos=projection.positions().get(plan.rootUuid());if(pos==null||((int)Math.floor(pos.x())>>4)!=plan.to().chunkX()||((int)Math.floor(pos.z())>>4)!=plan.to().chunkZ())throw new IllegalStateException("migration-destination-position");
        var tag=node.get(FoodResidentMigrationMarker.TAG);
        if(tag!=null&&!tag.equals(plan.marker().toNbt())){
            // A captured predecessor marker is admissible only before this plan's installation, never as its positive witness.
            var previous=FoodResidentMigrationMarker.fromNbt(tag);
            if(!Objects.equals(previous.birth(),plan.source().birth())||!Objects.equals(previous.legacyOrigin(),plan.source().legacyOrigin())||!previous.receipt().equals(plan.source().receipt())
                    ||!previous.operationId().equals(plan.source().operationId())||previous.epoch()!=plan.source().epoch())throw new IllegalStateException("migration-marker-conflict");
        }
    }
    private static void validateForcedMigrationMarkers(OrderedSaveAdmission.Capture c,FoodTransactionJournalIndex index){
        validateForcedMigrationMarkersRaw(c.owner().storageType(),c.kind()==OrderedSaveAdmission.Kind.DELETION,c.payload(),captureRoute(c),index);
    }
    private static void validateForcedMigrationMarkersRaw(String type,boolean deletion,byte[] raw,FoodEndpointSaveWitness.Route route,FoodTransactionJournalIndex index){
        if(!type.equals("entities")||deletion)return;
        try(var in=new java.io.DataInputStream(new java.io.ByteArrayInputStream(raw))){
            var n=net.minecraft.nbt.NbtIo.readCompound(in,net.minecraft.nbt.NbtSizeTracker.of(MIGRATION_MAX_NBT_BYTES));
            var queue=new ArrayDeque<NbtElement>();for(var item:n.getList("Entities",10))queue.add(item);int visited=0;
            while(!queue.isEmpty()){
                if(++visited>4096||!(queue.remove() instanceof NbtCompound node))throw new IllegalStateException("migration-marker-tree");
                if(node.contains(FoodResidentMigrationMarker.TAG)){
                    var marker=FoodResidentMigrationMarker.fromNbt(node.get(FoodResidentMigrationMarker.TAG));
                    var registered=index.migrationHistory().get(marker.operationId());
                    if(registered==null||index.markerRetired(marker)||!registered.plan().marker().equals(marker)
                            ||!node.containsUuid("UUID")||!node.getUuid("UUID").equals(marker.rootUuid())
                            ||!marker.receipt().toNbt().equals(node.get(FoodEndpointReceipt.TAG)))
                        throw new IllegalStateException("migration-marker-not-forced-or-current");
                    FoodResidentRouteIdentity.requireNativeIdentity(marker.birth(),marker.legacyOrigin(),marker.receipt(),node);
                }else if(node.containsUuid("UUID")){
                    var migrated=index.migration(node.getUuid("UUID"));var head=index.routeHead(node.getUuid("UUID"));
                    if(migrated!=null&&migrated.stage()==FoodTransactionJournalIndex.MigrationStage.SEALED
                            &&sameRouteHead(head,migrated.seal().currentRoute())
                            &&head.route().equals(route)&&index.markerRetirement(migrated.plan().operationId())==null)
                        throw new IllegalStateException("migration-marker-missing-without-retirement-intent");
                }
                for(var child:node.getList("Passengers",10))queue.add(child);
            }
        }catch(java.io.IOException malformed){throw new IllegalStateException("migration-marker-nbt",malformed);}
    }
    private static final class RouteBinding {
        final UUID endpoint,operation;
        final FoodEndpointBirth birth;
        final FoodEndpointReceipt receipt;
        final FoodInventoryImage image;
        final FoodEndpointSaveWitness.Route route;
        final boolean bootstrap;
        final WeakReference<VillagerEntity> original;
        final FoodInventoryGuard.Lease lease;
        final boolean ownLease;
        final AtomicReference<Object> fenceAck=new AtomicReference<>();
        UUID watch;
        FoodEndpointRouteHead head;
        Object fence;
        Map<String,Object> proof=Map.of();
        String stage="WAIT_SAVE";
        String lastResult="none";
        boolean saved;
        RouteBinding(VillagerEntity resident,FoodEndpointBirth birth,FoodEndpointReceipt receipt,
                     FoodInventoryImage image,FoodEndpointSaveWitness.Route route,UUID operation,
                     FoodInventoryGuard.Lease lease,boolean ownLease,boolean bootstrap){
            endpoint=resident.getUuid();this.operation=operation;this.birth=birth;this.receipt=receipt;
            this.image=image;this.route=route;this.lease=lease;this.ownLease=ownLease;this.bootstrap=bootstrap;
            original=new WeakReference<>(resident);
        }
    }
    private record PendingAnchor(boolean source,FoodEndpointReceipt before,FoodEndpointAnchorRecord plan,
                                 FoodEndpointSaveWitness.Route route,WeakReference<Inventory> original) {}
    private record PendingBirth(boolean source,FoodEndpointBirthRecord plan,
                                FoodEndpointSaveWitness.Route route,WeakReference<Inventory> original) {}
    private static final class BirthRecovery {
        final PendingBirth pending;
        FoodInventoryGuard.Lease lease;
        WeakReference<Inventory> observed=new WeakReference<>(null);
        UUID watch;
        boolean saved,queued;
        String stage="WAIT_IDENTITY",lastResult="none";
        BirthRecovery(PendingBirth pending){this.pending=pending;}
    }
    private static final class AnchorRecovery {
        final PendingAnchor pending;
        FoodInventoryGuard.Lease lease;
        WeakReference<Inventory> observed=new WeakReference<>(null);
        UUID watch;
        boolean saved,queued;
        FoodSourceBaselineRegistrationScope registration;
        FoodSaveAdmissionBridge.ScopedCaptureCut initialCut,finalCut;
        FoodSaveAdmissionBridge.EpochFence initialFence,finalFence;
        final AtomicReference<Object> initialFenceAck=new AtomicReference<>(),finalFenceAck=new AtomicReference<>();
        FoodEndpointSaveWitness.Candidate proof;
        OrderedSaveAdmission.Capture proofCapture;
        String stage="INSTALL",lastResult="none";
        AnchorRecovery(PendingAnchor pending){this.pending=pending;}
    }
    private static final class Job {
        final UUID tx,city,residentId;
        final BlockPos pos;
        final String provider;
        final long generation;
        final boolean fixture;
        final int quantity;
        FoodInventoryGuard.Lease lease,sourceLease,targetLease;
        FoodPickupRecord record;
        PendingAnchor pendingAnchor;
        FoodScatterAdmissionScope targetBaselineScope;
        FoodScatterChildAuthorityProjection.PreflightBaseline targetPreflight;
        CompletableFuture<List<FoodScatterSaveEvidence.FenceCut>> targetBaselineFence;
        boolean targetBaselineInstalled,targetBaselineFinished;
        FoodScatterAdmissionScope sourceBaselineScope;
        FoodScatterSourceBaselinePreflight.Snapshot sourcePreflight;
        CompletableFuture<List<FoodScatterSaveEvidence.FenceCut>> sourceBaselineFence;
        boolean sourceBaselineInstalled,sourceBaselineFinished;
        PendingBirth pendingBirth;
        FoodEndpointBirthRecord sourceBirthProof,targetBirthProof;
        UUID birthWatch;
        boolean birthSaved,birthQueued;
        WeakReference<Inventory> birthObserved=new WeakReference<>(null);
        String birthInstallResult="none";
        FoodEndpointAnchorRecord sourceBaseline,targetBaseline;
        String anchorInstallResult="none";
        FoodTransactionJournalIndex.Transition marker;
        UUID sourceWatch,targetWatch;
        boolean sourceSaved,targetSaved,sourceQueued,targetQueued,cancelled,recovery,deathHandoff;
        FoodEndpointSaveWitness.Candidate targetBaselineEvidence;
        WeakReference<Inventory> observedSource=new WeakReference<>(null),observedTarget=new WeakReference<>(null);
        long sourceObjectGeneration,targetObjectGeneration,sourceRebinds,targetRebinds;
        boolean sourceLoaded,targetLoaded,sourceLeaseMatchesLoaded,targetLeaseMatchesLoaded;
        String lastRebindFailure="none";
        String state="ANCHOR_SOURCE";
        Job(UUID tx,UUID city,UUID resident,BlockPos pos,int quantity,String provider,long generation,boolean fixture) {
            this.tx=tx;this.city=city;residentId=resident;this.pos=pos.toImmutable();this.quantity=quantity;
            this.provider=provider;this.generation=generation;this.fixture=fixture;
        }
    }
    private CityFoodTransactionService(MinecraftServer server) {
        this.server=server;
        var root=server.getSavePath(WorldSavePath.ROOT).toAbsolutePath().normalize();
        pauseAt=FoodSourceScatterStartupPause.select(System.getenv("JEV_FOOD_RECOVERY_PAUSE"),
                "1".equals(System.getenv("JEV_FOOD_TRANSACTIONS")),Boolean.getBoolean("jev.dev.foodSourceScatter.freezeOnStart"),root.getFileName().toString());
        rejectedSnapshots=new FoodRejectedSnapshotEvidence(root.resolve("data/jev_food_transactions/rejected"),owner);
        wal=new FoodTransactionWal(root.resolve("data/jev_food_transactions/pickups.wal"));
        var lookup=server.getRegistryManager();
        // First-time legacy route adoption must finish before native entity construction.
        // The byte writer alone does not read worlds or unlock inventory. No stage waits
        // for a Tick, OWNER_OPEN, entity movement, a model, or another chunk-load future.
        var startup=wal.ready().thenComposeAsync(value->{
            var replayed=FoodTransactionJournalIndex.replay(value,lookup);
            if(legacyRouteCandidates(replayed).isEmpty())return CompletableFuture.completedFuture(value);
            return legacyReader.thenCompose(reader->FoodLegacyResidentRouteBootstrap.scan(root.resolve("entities"),replayed,reader))
                    .thenCompose(facts->forceLegacyRoutes(value,replayed,facts));
        });
        loadIndex=startup.thenApplyAsync(value->FoodTransactionJournalIndex.replay(value,lookup));
        startup.whenComplete((value,error)->{if(error!=null){ioFailure.set("LEGACY_ROUTE_STARTUP_FAILED");}
            else loaded.set(value);});
        witness=FoodEndpointSaveWitness.open(this,root,this::verifySave);
    }
    public static void start(MinecraftServer server) {
        requireThread(server);
        if(!"1".equals(System.getenv("JEV_FOOD_TRANSACTIONS")))return;
        var name=server.getSavePath(WorldSavePath.ROOT).toAbsolutePath().normalize().getFileName().toString();
        if(!name.startsWith("FoodTransaction-"))throw new IllegalStateException("food-transaction-test-map-required");
        if(SERVICES.containsKey(server))throw new IllegalStateException("food-transaction-owner-duplicate");
        SERVICES.put(server,new CityFoodTransactionService(server));
    }
    public static CityFoodTransactionService get(MinecraftServer server){return SERVICES.get(server);}
    /** Pre-deserialization startup replay never waits for a server Tick or OWNER_OPEN. */
    public static CompletionStage<FoodTransactionJournalIndex> routeLoadIndex(MinecraftServer server){
        var service=get(server);if(service==null)return CompletableFuture.completedFuture(null);
        var view=service.publishedAuthority;
        return service.authorizationReady.isDone()&&!service.authorizationReady.isCompletedExceptionally()&&view.index()!=null
                ?CompletableFuture.completedFuture(view.index()):service.loadIndex;
    }
    public static CompletionStage<FoodTransactionJournalIndex> legacyStartup(MinecraftServer server,String dimension,
            net.minecraft.world.storage.ChunkPosKeyedStorage storage){
        var service=get(server);if(service==null)return CompletableFuture.completedFuture(null);
        if("minecraft:overworld".equals(dimension)){
            if(!((Object)storage instanceof FoodLegacyNativeReadAccess reader))
                service.legacyReader.completeExceptionally(new IllegalStateException("legacy-native-reader-unavailable"));
            else if(!dimension.equals(reader.jev$legacyDimension())||!"entities".equals(reader.jev$legacyStorageType()))
                service.legacyReader.completeExceptionally(new IllegalStateException("legacy-native-reader-scope"));
            else service.legacyReader.complete(reader);
        }
        return routeLoadIndex(server);
    }
    private static List<FoodTransactionJournalIndex.Endpoint> legacyRouteCandidates(FoodTransactionJournalIndex current){
        return current.endpoints().values().stream().filter(e->e.receipt().identity().kind()==FoodEndpointReceipt.Kind.RESIDENT
                &&current.birth(e.receipt().identity().endpointId())==null&&current.routeHead(e.receipt().identity().endpointId())==null
                &&e.historical()&&e.activeTransaction()==null&&e.receipt().phase()==FoodEndpointReceipt.Phase.APPLIED
                &&current.transaction(e.receipt().transactionId())!=null
                &&current.transaction(e.receipt().transactionId()).stage()==FoodTransactionJournalIndex.Stage.SEALED)
                .sorted(Comparator.comparing(e->e.receipt().identity().endpointId())).toList();
    }
    private CompletionStage<FoodTransactionWal.Loaded> forceLegacyRoutes(FoodTransactionWal.Loaded original,
            FoodTransactionJournalIndex initial,List<FoodLegacyResidentRouteBootstrap.Fact> facts){
        var expected=legacyRouteCandidates(initial);var ids=new HashSet<UUID>();
        for(var fact:facts)if(!ids.add(fact.receipt().identity().endpointId()))throw new IllegalStateException("legacy-startup-duplicate-fact");
        if(facts.size()!=expected.size()||expected.stream().anyMatch(e->!ids.contains(e.receipt().identity().endpointId())))
            throw new IllegalStateException("legacy-startup-incomplete-native-proof");
        legacyStartupReads=List.copyOf(facts);
        record Startup(FoodTransactionJournalIndex index,List<FoodTransactionWal.Frame> frames){}
        CompletionStage<Startup> chain=CompletableFuture.completedFuture(new Startup(initial,original.frames()));
        for(var fact:facts)chain=chain.thenCompose(previous->{
            long sequence=previous.index().sequence()+1;var operation=UUID.randomUUID();
            var origin=new FoodLegacyResidentRouteOrigin(fact.receipt(),fact.route(),fact.image(),fact.sealedWalSequence(),
                    fact.chunkReadDigest(),fact.residentNbtDigest(),fact.scanManifestDigest(),fact.scannedChunks(),
                    fact.matchingResidents(),fact.readSession(),operation,sequence);
            var head=new FoodEndpointRouteHead(null,fact.receipt(),fact.image(),fact.receipt().identity().endpointId(),
                    fact.route(),1,operation,sequence,origin);
            var event=FoodTransactionWal.Event.capture(FoodTransactionWal.Kind.LEGACY_ROUTE_BOUND,operation,null,head.encode());
            // Unknown items/components, stale SEALED ancestry and capacity/scope failures
            // must not append a malformed claim to the original paid journal.
            previous.index().validateAppend(event,server.getRegistryManager());
            return wal.append(event)
                    .thenApply(frame->{var next=previous.index().acceptForced(frame,server.getRegistryManager());
                        var frames=new ArrayList<>(previous.frames());frames.add(frame);return new Startup(next,List.copyOf(frames));});
        });
        return chain.thenApply(value->new FoodTransactionWal.Loaded(original.journalId(),value.frames()));
    }
    public static void onResidentMoved(ServerWorld world,VillagerEntity resident){
        var service=get(world.getServer());if(service!=null)service.observeMigrationMove(world,resident);
    }
    public static void beforeResidentDeath(VillagerEntity resident){
        if(!(resident.getWorld() instanceof ServerWorld world))return;
        var service=get(world.getServer());if(service==null)return;
        try{if(!service.childPickup.beginDeath(world,resident))service.beginResidentDeath(world,resident);}catch(RuntimeException bad){service.fault("RESIDENT_DEATH_BEGIN_FAILED:"+bad.getMessage());}
    }
    public static void afterResidentDeath(VillagerEntity resident){
        if(!(resident.getWorld() instanceof ServerWorld world))return;
        var service=get(world.getServer());if(service==null)return;
        try{if(!service.childPickup.deathTail(world,resident))service.captureResidentDeath(world,resident);}catch(RuntimeException bad){service.fault("RESIDENT_DEATH_CAPTURE_FAILED:"+bad.getMessage());}
    }
    public static void tick(MinecraftServer server){var service=get(server);if(service!=null)service.tick();}
    public static void stopping(MinecraftServer server){var service=get(server);if(service!=null){
        requireThread(server);
        if(service.stopping){
            // runTasks may execute an already queued task that reenters shutdown.
            // Do not let an inner vanilla flush bypass the active coordination.
            if(service.financialOwnersPending()||!service.failure.equals("none"))throw new IllegalStateException("FINANCIAL_SHUTDOWN_REENTRANT");
            return;
        }
        service.stopping=true;
        try {
            // This lifecycle callback precedes vanilla shutdown's unload/flush. World Ticks
            // have stopped; the server task pump finishes existing forced obligations.
            // Closing WAL now would strand captures waiting for their owner's ACK.
            service.drainFinancialOwnersBeforeShutdown();
        } finally { service.wal.close(); }
        // Keep admission and witness alive for vanilla's final snapshots/native close.
    }}
    private void drainMigrationBeforeShutdown(){
        requireThread(server);if(migration==null)return;
        var original=migration;long started=System.nanoTime(),initialSequence=index==null?-1:index.sequence(),initialTicks=ticks;
        String initialStage=original.stage;
        dev.zyzy.jev.JevMinecraft.LOGGER.info("Food migration shutdown started: operation={} stage={} sequence={} pause={}",
                original.operation,initialStage,initialSequence,pauseAt);
        try {
            server.runTasks(()->{
                long now=System.nanoTime();
                if(now-started>=MIGRATION_SHUTDOWN_TIMEOUT_NANOS)throw new IllegalStateException("MIGRATION_SHUTDOWN_TIMEOUT");
                if(!failure.equals("none")||ioFailure.get()!=null)throw new IllegalStateException("MIGRATION_SHUTDOWN_OWNER_FAULT");
                if(!phase.equals("READY")||index==null||admission==null)throw new IllegalStateException("MIGRATION_SHUTDOWN_NOT_READY");
                if(admission.status().firstFault()!=null)throw new IllegalStateException("MIGRATION_SHUTDOWN_ADMISSION_FAULT");
                if(migrationShutdownNextPass!=0&&now-migrationShutdownNextPass<0)return false;
                migrationShutdownNextPass=now+java.util.concurrent.TimeUnit.MILLISECONDS.toNanos(5);
                migrationShutdownSaveDue=migrationShutdownNextSave==0||now-migrationShutdownNextSave>=0;
                if(migrationShutdownSaveDue)migrationShutdownNextSave=now+java.util.concurrent.TimeUnit.MILLISECONDS.toNanos(200);
                applyWalAck();
                if(migration==null)return true;
                drainMigrationDestCaptures(migration);
                for(var proof:witness.drain(32))if(proof.result().equals("SYNCED"))acceptMigrationProof(proof.candidate());
                if(afterAck==null)advanceMigration(false);
                return migration==null;
            });
            var recorded=index.migration(original.endpoint);
            if(recorded==null||recorded.stage()!=FoodTransactionJournalIndex.MigrationStage.SEALED
                    ||!recorded.plan().operationId().equals(original.operation)
                    ||!original.scope.finished.isDone()||original.scope.finished.isCompletedExceptionally()
                    ||ticks!=initialTicks)throw new IllegalStateException("MIGRATION_SHUTDOWN_NOT_SEALED");
            dev.zyzy.jev.JevMinecraft.LOGGER.info("Food migration shutdown sealed: operation={} initialStage={} initialSequence={} finalSequence={} ticksUnchanged=true",
                    original.operation,initialStage,initialSequence,index.sequence());
        }catch(RuntimeException failed){
            abortPendingMigration(original,failed);
            fault("MIGRATION_SHUTDOWN_FAILED");
            dev.zyzy.jev.JevMinecraft.LOGGER.error("Food migration shutdown failed; final save not authorized: operation={} stage={} sequence={}",
                    original.operation,original.stage,index==null?-1:index.sequence(),failed);
            // Do not enter vanilla's final awaitAll with a pending owner obligation,
            // and never pretend that an abort grants a save permit or releases assets.
            throw failed;
        }finally{migrationShutdownSaveDue=false;}
    }
    private static void abortPendingMigration(MigrationRun run,RuntimeException failure){
        run.scope.prepared.completeExceptionally(failure);
        run.scope.finished.completeExceptionally(failure);
        if(run.currentCapture!=null)run.currentCapture.permit().completeExceptionally(failure);
        MigrationCapture pending;while((pending=run.scope.source.poll())!=null)pending.permit().completeExceptionally(failure);
    }
    private void drainRetirementBeforeShutdown(){
        requireThread(server);if(retirement==null)return;
        var original=retirement;long started=System.nanoTime(),initialTicks=ticks;
        dev.zyzy.jev.JevMinecraft.LOGGER.info("Food marker retirement shutdown started: operation={} stage={}",original.operation,original.stage);
        try{
            server.runTasks(()->{
                long now=System.nanoTime();
                if(now-started>=MIGRATION_SHUTDOWN_TIMEOUT_NANOS)throw new IllegalStateException("RETIREMENT_SHUTDOWN_TIMEOUT");
                if(!failure.equals("none")||ioFailure.get()!=null||!phase.equals("READY")||admission==null||admission.status().firstFault()!=null)
                    throw new IllegalStateException("RETIREMENT_SHUTDOWN_OWNER_FAULT");
                if(migrationShutdownNextPass!=0&&now-migrationShutdownNextPass<0)return false;
                migrationShutdownNextPass=now+java.util.concurrent.TimeUnit.MILLISECONDS.toNanos(5);
                migrationShutdownSaveDue=migrationShutdownNextSave==0||now-migrationShutdownNextSave>=0;
                if(migrationShutdownSaveDue)migrationShutdownNextSave=now+java.util.concurrent.TimeUnit.MILLISECONDS.toNanos(200);
                applyWalAck();if(retirement==null)return true;drainRetirementCaptures(retirement);
                for(var proof:witness.drain(32))if(proof.result().equals("SYNCED"))acceptRetirementProof(proof.candidate());
                if(afterAck==null)advanceRetirement(false);return retirement==null;
            });
            var r=index.markerRetirement(original.plan.marker().operationId());
            if(r==null||r.active()||!r.plan().operationId().equals(original.operation)||!original.scope.finished.isDone()
                    ||original.scope.finished.isCompletedExceptionally()||ticks!=initialTicks)throw new IllegalStateException("RETIREMENT_SHUTDOWN_NOT_RETIRED");
            dev.zyzy.jev.JevMinecraft.LOGGER.info("Food marker retirement shutdown retired: operation={} sequence={} ticksUnchanged=true",original.operation,index.sequence());
        }catch(RuntimeException error){original.scope.prepared.completeExceptionally(error);original.scope.finished.completeExceptionally(error);fault("RETIREMENT_SHUTDOWN_FAILED");throw error;}
        finally{migrationShutdownSaveDue=false;}
    }
    public static void release(MinecraftServer server) {
        var service=SERVICES.remove(server);if(service==null)return;
        // Vanilla final snapshots and native storage closes have already completed.
        try{
            service.witness.close();service.wal.close();
            service.sourceScatter.release();
            service.childPickup.release();service.childReproof.release();
            if(service.job!=null&&service.job.lease!=null)service.job.lease.close();
            if(service.routeBinding!=null&&service.routeBinding.ownLease)service.routeBinding.lease.close();
            if(service.retirement!=null&&service.retirement.lease!=null)service.retirement.lease.close();
            if(service.residentDeath!=null&&service.residentDeath.ownLease&&service.residentDeath.lease!=null)service.residentDeath.lease.close();
            try{if(service.admission!=null)service.admission.releaseAfterNativeClose();}catch(RuntimeException error){service.failure="FINAL_SAVE_NOT_PROVEN";}
        }finally{service.sourceRegistrationOwnerLifetime.close();}
    }
    public static boolean shouldQuarantine(ServerWorld world,VillagerEntity resident) {
        var service=get(world.getServer());if(service==null)return false;
        var current=service.index;return !service.authorizationReady.isDone()||current==null||current.endpoint(resident.getUuid())!=null
                ||current.birth(resident.getUuid())!=null||service.job!=null&&world==service.server.getOverworld()&&service.job.residentId.equals(resident.getUuid());
    }
    public static boolean shouldQuarantine(ServerWorld world,BarrelBlockEntity barrel) {
        var service=get(world.getServer());if(service==null)return false;
        var current=service.index;if(!service.authorizationReady.isDone()||current==null)return true;
        var pos=barrel.getPos();String dimension=world.getRegistryKey().getValue().toString();
        return service.job!=null&&world==service.server.getOverworld()&&service.job.pos.equals(pos)
                ||current.endpoints().values().stream().anyMatch(e->sameBarrel(e.receipt(),pos)&&e.receipt().identity().dimension().equals(dimension))
                ||current.births().values().stream().anyMatch(e->sameBarrel(e.birth().identity(),pos)&&e.birth().identity().dimension().equals(dimension));
    }
    public static void exposed(ServerWorld world,VillagerEntity resident){var service=get(world.getServer());if(service!=null)service.remember(resident);}
    public static void exposed(ServerWorld world,BarrelBlockEntity barrel){var service=get(world.getServer());if(service!=null)service.remember(barrel);}
    private void remember(Object endpoint) {
        requireThread(server);exposed.removeIf(ref->ref.get()==null);
        if(exposed.stream().anyMatch(ref->ref.get()==endpoint))return;
        if(exposed.size()>=256)throw new IllegalStateException("food-transaction-exposure-capacity");
        exposed.add(new WeakReference<>(endpoint));
    }
    private record AuthorizationView(FoodTransactionJournalIndex index,Map<UUID,FoodEndpointSaveWitness.Route> routes,String failure,MigrationScope migration,RetirementScope retirement,DeathScope death,Map<UUID,FoodSourceBaselineRegistrationScope> registrations,FoodScatterChildAuthorityProjection.PreflightBaseline targetPreflight,FoodScatterAdmissionScope targetBaselineScope,FoodScatterSourceBaselinePreflight.Snapshot sourcePreflight,FoodScatterAdmissionScope sourceBaselineScope) {
        AuthorizationView(FoodTransactionJournalIndex index,Map<UUID,FoodEndpointSaveWitness.Route> routes,String failure){this(index,routes,failure,null,null,null,Map.of(),null,null,null,null);}
        AuthorizationView(FoodTransactionJournalIndex index,Map<UUID,FoodEndpointSaveWitness.Route> routes,String failure,MigrationScope migration){this(index,routes,failure,migration,null,null,Map.of(),null,null,null,null);}
    }
    private FoodSaveAdmissionBridge.Authorizer authorizer() {
        return new FoodSaveAdmissionBridge.Authorizer() {
            @Override public FoodSaveAdmissionBridge.Authorizer freeze() {
                var view=publishedAuthority;
                return new FoodSaveAdmissionBridge.Authorizer() {
                    @Override public CompletionStage<OrderedSaveAdmission.Permit> authorize(OrderedSaveAdmission.Capture capture) {
                        return authorizeCapture(capture,view);
                    }
                    @Override public boolean requiresAdmission(String dimension,String type,int x,int z,net.minecraft.nbt.NbtCompound nbt) {
                        return childPickup.requiresAdmission(dimension,type,x,z,nbt)||childReproof.requiresAdmission(dimension,type,x,z,nbt)
                                ||sourceScatter.requiresAdmission(dimension,type,x,z,nbt)||requiresFinancialCapture(view,dimension,type,x,z,nbt);
                    }
                };
            }
            @Override public CompletionStage<OrderedSaveAdmission.Permit> authorize(OrderedSaveAdmission.Capture capture) {
                return freeze().authorize(capture);
            }
        };
    }
    private static boolean requiresFinancialCapture(AuthorizationView view,String dimension,String type,int x,int z,NbtCompound nbt) {
        if(type.equals("poi"))return false;
        var route=new FoodEndpointSaveWitness.Route(dimension,type,x,z);
        if(view.registrations().values().stream().anyMatch(s->s.registration().route().equals(route)))return true;
        if(view.death()!=null&&(view.death().route.equals(route)||route.equals(view.death().sourceRoute)))return true;
        if(view.migration()!=null&&(view.migration().from.equals(route)||view.migration().to.equals(route)))return true;
        if(view.retirement()!=null&&view.retirement().route.equals(route))return true;
        if(view.routes().containsValue(route))return true;
        var current=view.index();if(current==null)return true;
        if(type.equals("chunk")) {
            for(var endpoint:current.endpoints().values()) {
                var id=endpoint.receipt().identity();
                if(id.kind()==FoodEndpointReceipt.Kind.BARREL&&id.dimension().equals(dimension)
                        &&(id.x()>>4)==x&&(id.z()>>4)==z)return true;
            }
            for(var record:current.births().values()) {
                var id=record.birth().identity();
                if(id.kind()==FoodEndpointReceipt.Kind.BARREL&&id.dimension().equals(dimension)
                        &&(id.x()>>4)==x&&(id.z()>>4)==z)return true;
            }
        }
        if(nbt==null)return false;
        String key=type.equals("entities")?"Entities":type.equals("chunk")?"block_entities":null;
        if(key==null)return true;
        if(!(nbt.get(key) instanceof NbtList list))return true;
        var pending=new ArrayDeque<NbtElement>();for(var value:list)pending.add(value);
        int visited=0;
        while(!pending.isEmpty()) {
            if(++visited>4096)return true;
            if(!(pending.remove() instanceof NbtCompound node))return true;
            if(node.contains(FoodScatterItemOrigin.TAG)||node.contains(FoodEndpointReceipt.TAG)||node.contains(FoodEndpointBirth.TAG)
                    ||node.contains(FoodBirthCancellation.TAG)
                    ||node.contains(FoodEndpointState.INVENTORY_TAG))return true;
            if(node.containsUuid("UUID")) {
                UUID id=node.getUuid("UUID");
                if(current.endpoint(id)!=null||current.birth(id)!=null||current.scatterChild(id)!=null)return true;
            }
            if(node.contains("Passengers")) {
                if(!(node.get("Passengers") instanceof NbtList passengers))return true;
                for(var value:passengers)pending.add(value);
            }
        }
        return false;
    }

    private CompletionStage<OrderedSaveAdmission.Permit> authorizeCapture(OrderedSaveAdmission.Capture capture,AuthorizationView view) {
        var childPermit=childPickup.authorize(capture,view.index()==null?0:view.index().sequence());if(childPermit!=null)return childPermit;
        var reproofPermit=childReproof.authorize(capture,view.index()==null?0:view.index().sequence());if(reproofPermit!=null)return reproofPermit;
        if(view.targetBaselineScope()!=null&&view.targetPreflight().route().equals(captureRoute(capture)))return view.targetBaselineScope().authorize(capture,view.index().sequence());
        if(view.sourceBaselineScope()!=null&&view.sourcePreflight().route().equals(captureRoute(capture)))return view.sourceBaselineScope().authorize(capture,view.index().sequence());
        // This callback uses only forced immutable journal state and captured bytes; no server.execute or Tick wait.
        var registration=view.registrations().values().stream().filter(s->s.registration().route().equals(captureRoute(capture))).findFirst().orElse(null);
        if(registration!=null)return registration.authorize(capture,(c,parent,finished)->authorizeFrozenCapture(c,
                finished==null?view:new AuthorizationView(finished,view.routes(),view.failure()),parent?registration.registration():null));
        if(view.death()!=null&&(view.death().route.equals(captureRoute(capture))||captureRoute(capture).equals(view.death().sourceRoute)))return view.death().authorize(capture);
        if(view.migration()!=null&&view.migration().contains(capture))return view.migration().authorize(capture);
        if(view.retirement()!=null&&view.retirement().route.equals(captureRoute(capture)))return view.retirement().authorize(capture);
        var scatterPermit=sourceScatter.authorize(capture,view.index()==null?0:view.index().sequence());if(scatterPermit!=null)return scatterPermit;
        return authorizationReady.thenApplyAsync(unused->{
            try { return authorizeFrozenCapture(capture,view); }
            catch(RuntimeException invalid) {
                var reason=invalid instanceof CaptureRejected rejected?rejected.reason:FoodRejectedSnapshotEvidence.Reason.UNEXPECTED_VALIDATION_FAILURE;
                // This is a diagnostic copy on the async validation worker, never a journal permit or a Tick filesystem write.
                rejectedSnapshots.record(capture,reason,view.index()==null?0:view.index().sequence(),
                        view.index()==null?FoodEndpointReceipt.ZERO_HASH:view.index().headHash(),view.routes());
                throw new CaptureRejected(reason);
            }
        });
    }
    private static final class CaptureRejected extends IllegalStateException {
        private final FoodRejectedSnapshotEvidence.Reason reason;
        private CaptureRejected(FoodRejectedSnapshotEvidence.Reason reason){super(reason.name());this.reason=reason;}
    }

    private static boolean invalidSnapshotMatch(FoodTransactionJournalIndex.SnapshotMatch match) {
        return match==FoodTransactionJournalIndex.SnapshotMatch.CONFLICT
                ||match==FoodTransactionJournalIndex.SnapshotMatch.UNKNOWN;
    }
    private static boolean exactImage(FoodInventoryImage a,FoodInventoryImage b) {
        return a!=null&&b!=null&&Arrays.equals(a.bytes(),b.bytes());
    }
    // Root route covers passengers; do not recompute their save route from own Pos.
    private static boolean nativePresent(FoodEndpointReceipt.Identity identity,
            FoodEndpointSnapshot.Projection projection,FoodEndpointSaveWitness.Route route) {
        if(!identity.dimension().equals(route.dimension()))return false;
        if(identity.kind()==FoodEndpointReceipt.Kind.BARREL)
            return route.storageType().equals("chunk")&&projection.blockEntities().contains(
                    new FoodEndpointSnapshot.Cell(identity.x(),identity.y(),identity.z()));
        return route.storageType().equals("entities")&&projection.entities().contains(identity.endpointId());
    }
    private static void requirePinnedRoute(AuthorizationView view,UUID id,FoodEndpointSaveWitness.Route actual) {
        var expected=view.routes().get(id);
        if(expected!=null&&!expected.equals(actual))
            throw new CaptureRejected(FoodRejectedSnapshotEvidence.Reason.ROUTE_CHANGE_REQUIRES_MIGRATION);
    }

    private static OrderedSaveAdmission.Permit authorizeFrozenCapture(OrderedSaveAdmission.Capture capture,AuthorizationView view) {
        return authorizeFrozenCapture(capture,view,null);
    }
    private static OrderedSaveAdmission.Permit authorizeDeathOwnerCapture(OrderedSaveAdmission.Capture capture,DeathAuthority authority){
        var index=authority.view().index();var plan=authority.plan();var death=index.death(plan.rootUuid());
        if(death==null||!death.plan().equals(plan))throw new IllegalStateException("death-owner-forced-plan-conflict");
        if(death.seal()==null)return authorizeFrozenChangingCapture(capture,authority.view(),
                new FoodScatterChildAuthorityProjection.ChangingTarget(FoodScatterChildAuthorityProjection.ChangingOwnerKind.RESIDENT_DEATH,plan.rootUuid(),plan.operationId()),0);
        // Sealed recovery makes no changing-owner exception: the whole current
        // projection, including this root's native absence, remains strict.
        var scope=FoodScatterChildAuthorityProjection.freeze(index).registeredScope();
        if(captureRoute(capture).equals(plan.route())){
            if(validateDeathCapture(capture,plan,scope))throw new IllegalStateException("sealed-death-owner-not-absence");
        }else validateDeathSourceCapture(capture,plan.activeParent(),index,scope);
        return authorizeFrozenCapture(capture,authority.view());
    }
    private static OrderedSaveAdmission.Permit authorizeFrozenCapture(OrderedSaveAdmission.Capture capture,AuthorizationView view,FoodSourceBaselineRecoveryPolicy.Registration prefix) {
        if(view.index()==null)throw new CaptureRejected(FoodRejectedSnapshotEvidence.Reason.OWNER_UNAVAILABLE);
        var latest=FoodScatterChildAuthorityProjection.freeze(view.index());
        var scope=latest.registeredScope();
        var permit=authorizeFrozenCapture(capture,view,prefix,scope,Set.of());
        if(!capture.owner().storageType().equals("poi"))latest.requireSealedRoute(view.index(),captureRoute(capture),captureProjection(capture,scope));
        return permit;
    }
    /** This validates the owner's actual raw leg as well as every peer. The
     * changing projection alone never grants a native capture permission. */
    private static OrderedSaveAdmission.Permit authorizeFrozenChangingCapture(OrderedSaveAdmission.Capture capture,AuthorizationView view,FoodScatterChildAuthorityProjection.ChangingTarget changing,long oldMarkerCut) {
        var current=view.index();
        if(current==null||!view.failure().equals("none"))throw new CaptureRejected(FoodRejectedSnapshotEvidence.Reason.OWNER_UNAVAILABLE);
        var latest=FoodScatterChildAuthorityProjection.freeze(current);var scope=latest.registeredScope();
        var projection=captureProjection(capture,scope);var route=captureRoute(capture);
        var overrides=new HashMap<>(view.routes());UUID ownDeath=null;
        switch(changing.kind()){
            case MIGRATION->{
                var owner=current.migration(changing.endpointId());if(owner==null||owner.stage()==FoodTransactionJournalIndex.MigrationStage.SEALED||!owner.plan().operationId().equals(changing.operationId()))throw new IllegalStateException("changing-migration-missing");
                var plan=owner.plan();
                if(route.equals(plan.from())){if(projection.entities().contains(plan.rootUuid()))throw new IllegalStateException("migration-source-not-absence");}
                else validateMigrationDestination(capture,plan,scope);
                overrides.put(changing.endpointId(),plan.to());
            }
            case RETIREMENT->{
                var owner=current.retirements().values().stream().filter(r->r.active()&&r.plan().operationId().equals(changing.operationId())&&r.plan().marker().rootUuid().equals(changing.endpointId())).findFirst().orElseThrow(()->new IllegalStateException("changing-retirement-missing"));
                validateRetirementCapture(capture,owner.plan(),oldMarkerCut,scope);
            }
            case RESIDENT_DEATH->{
                var owner=current.death(changing.endpointId());if(owner==null||!owner.active()||!owner.plan().operationId().equals(changing.operationId()))throw new IllegalStateException("changing-death-missing");var plan=owner.plan();
                if(route.equals(plan.route()))validateDeathCapture(capture,plan,scope);
                else validateDeathSourceCapture(capture,plan.activeParent(),current,scope);
                ownDeath=changing.endpointId();
            }
        }
        boolean scatterTarget=latest.operations().values().stream().flatMap(op->op.targets().stream()).anyMatch(t->t.birth().identity().endpointId().equals(changing.endpointId()));
        if(scatterTarget)latest.requireForeignChangingRoute(current,route,projection,changing);
        else latest.requireSealedRoute(current,route,projection);
        var adjusted=new AuthorizationView(current,Map.copyOf(overrides),view.failure());
        authorizeFrozenProjection(capture,adjusted,null,scope,Set.of(changing.endpointId()),ownDeath);
        return OrderedSaveAdmission.Permit.forForced(capture,current.sequence());
    }
    private static OrderedSaveAdmission.Permit authorizeFrozenCapture(OrderedSaveAdmission.Capture capture,AuthorizationView view,FoodSourceBaselineRecoveryPolicy.Registration prefix,FoodScatterGroupProjection.Scope scatterScope,Set<UUID> omitted) {
        authorizeFrozenProjection(capture,view,prefix,scatterScope,omitted,null);
        return OrderedSaveAdmission.Permit.forForced(capture,view.index().sequence());
    }
    private static void authorizeFrozenProjection(OrderedSaveAdmission.Capture capture,AuthorizationView view,FoodSourceBaselineRecoveryPolicy.Registration prefix,FoodScatterGroupProjection.Scope scatterScope,Set<UUID> omitted,UUID ownDeath) {
        var current=view.index();
        if(current==null||!view.failure().equals("none"))
            throw new CaptureRejected(FoodRejectedSnapshotEvidence.Reason.OWNER_UNAVAILABLE);
        if(capture.owner().storageType().equals("poi"))return;
        var excluded=new HashSet<>(omitted);
        current.scatters().values().stream().filter(s->s.seal()!=null&&s.sourceReceipt().phase()==FoodEndpointReceipt.Phase.SCATTERED&&current.scatterAddressReleased(s.sourceReceipt().identity())).forEach(s->excluded.add(s.sourceReceipt().identity().endpointId()));
        omitted=Set.copyOf(excluded);
        final FoodEndpointSnapshot.Projection projection;
        try {projection=FoodEndpointSnapshot.capture(capture.owner().dimension(),capture.owner().storageType(),
                capture.chunk().x(),capture.chunk().z(),capture.payload(),capture.kind()==OrderedSaveAdmission.Kind.DELETION,scatterScope);}
        catch(RuntimeException malformed){throw new CaptureRejected(FoodRejectedSnapshotEvidence.Reason.SNAPSHOT_INVALID);}
        for(var scatter:current.scatters().values())if(scatter.seal()!=null&&scatter.sourceReceipt().phase()==FoodEndpointReceipt.Phase.SCATTERED&&current.scatterAddressReleased(scatter.sourceReceipt().identity())){
            var old=scatter.sourceReceipt().identity();
            if(projection.endpoints().stream().anyMatch(e->e.receipt().identity().equals(old))||projection.births().stream().anyMatch(e->e.birth().identity().equals(old))||projection.cancellations().stream().anyMatch(e->e.cancellation().identity().equals(old)))throw new CaptureRejected(FoodRejectedSnapshotEvidence.Reason.HEAD_OR_IMAGE_CONFLICT);
        }
        validateForcedMigrationMarkers(capture,current);
        validateFinancialProjection(view,current,captureRoute(capture),projection,prefix,omitted,capture,ownDeath);
    }
    private static void validateFinancialProjection(AuthorizationView view,FoodTransactionJournalIndex current,FoodEndpointSaveWitness.Route route,FoodEndpointSnapshot.Projection projection,FoodSourceBaselineRecoveryPolicy.Registration prefix,Set<UUID> omitted,OrderedSaveAdmission.Capture capture) {
        validateFinancialProjection(view,current,route,projection,prefix,omitted,capture,null);
    }
    private static void validateFinancialProjection(AuthorizationView view,FoodTransactionJournalIndex current,FoodEndpointSaveWitness.Route route,FoodEndpointSnapshot.Projection projection,FoodSourceBaselineRecoveryPolicy.Registration prefix,Set<UUID> omitted,OrderedSaveAdmission.Capture capture,UUID ownDeath) {
        for(var id:current.deaths().keySet())if(!id.equals(ownDeath)&&projection.entities().contains(id))
            throw new CaptureRejected(FoodRejectedSnapshotEvidence.Reason.HEAD_OR_IMAGE_CONFLICT);
        for(var pickup:current.childPickups().values())if(pickup.death()!=null&&!omitted.contains(pickup.plan().targetUuid())
                &&projection.entities().contains(pickup.plan().targetUuid()))
            throw new CaptureRejected(FoodRejectedSnapshotEvidence.Reason.HEAD_OR_IMAGE_CONFLICT);

        var financial=new HashMap<UUID,FoodEndpointSnapshot.Endpoint>();
        var born=new HashMap<UUID,FoodEndpointSnapshot.BirthEndpoint>();
        var cancelled=new HashMap<UUID,FoodEndpointSnapshot.CancellationEndpoint>();
        for(var endpoint:projection.cancellations()) {
            UUID id=endpoint.cancellation().identity().endpointId();requirePinnedRoute(view,id,route);
            var plan=current.cleanupPlan(endpoint.cancellation().birth());
            if(plan==null||!current.birthAbandoned(endpoint.cancellation().birth())||current.endpoint(id)!=null
                    ||!plan.marker().equals(endpoint.cancellation())||!plan.route().equals(route)
                    ||cancellationReplaced(view,endpoint.cancellation().birth(),endpoint.image())
                    ||current.releaseFor(endpoint.cancellation())==null&&!exactImage(plan.image(),endpoint.image()))
                throw new CaptureRejected(FoodRejectedSnapshotEvidence.Reason.HEAD_OR_IMAGE_CONFLICT);
            cancelled.put(id,endpoint);
        }
        for(var endpoint:projection.endpoints()) {
            UUID id=endpoint.receipt().identity().endpointId();requirePinnedRoute(view,id,route);
            if(omitted.contains(id))continue;
            boolean registrationPrefix=prefix!=null&&id.equals(prefix.plan().receipt().identity().endpointId());
            if(registrationPrefix){var actual=sourceBaselineRegistration(current,id);if(actual.isEmpty()||!actual.get().plan().receipt().equals(prefix.plan().receipt())||!actual.get().parent().equals(prefix.parent()))throw new CaptureRejected(FoodRejectedSnapshotEvidence.Reason.HEAD_OR_IMAGE_CONFLICT);FoodSourceBaselineRecoveryPolicy.requireCapture(prefix,capture,true);if(!prefix.parent().equals(endpoint.receipt()))throw new CaptureRejected(FoodRejectedSnapshotEvidence.Reason.HEAD_OR_IMAGE_CONFLICT);}
            if(!registrationPrefix&&invalidSnapshotMatch(current.validateHistoricalSnapshot(endpoint.receipt(),endpoint.image())))
                throw new CaptureRejected(FoodRejectedSnapshotEvidence.Reason.HEAD_OR_IMAGE_CONFLICT);
            financial.put(id,endpoint);
        }
        for(var endpoint:projection.births()) {
            UUID id=endpoint.birth().identity().endpointId();requirePinnedRoute(view,id,route);
            if(omitted.contains(id))continue;
            // A cancelled tag may be retained as physical evidence. It confers no ANCHOR,
            // transaction or positive-birth authority, and does not release its address.
            var retained=current.birth(id);
            boolean abandonedEvidence=current.birthAbandoned(id)&&!current.birthReleased(endpoint.birth())
                    &&current.endpoint(id)==null&&retained!=null
                    &&retained.birth().equals(endpoint.birth())&&exactImage(retained.image(),endpoint.image());
            if(!abandonedEvidence&&invalidSnapshotMatch(current.validateBirthSnapshot(endpoint.birth(),endpoint.image())))
                throw new CaptureRejected(FoodRejectedSnapshotEvidence.Reason.HEAD_OR_IMAGE_CONFLICT);
            born.put(id,endpoint);
        }
        // Every born financial endpoint must still carry exact durable birth, independently of
        // whether its financial head is historical. Historical birth does not permit missing receipt.
        for(var endpoint:projection.endpoints()) {
            UUID id=endpoint.receipt().identity().endpointId();var registered=current.birth(id);
            if(omitted.contains(id))continue;
            if(registered!=null&&(born.get(id)==null||!registered.birth().equals(born.get(id).birth())))
                throw new CaptureRejected(FoodRejectedSnapshotEvidence.Reason.MANAGED_RECEIPT_MISSING);
        }
        for(var endpoint:current.endpoints().values()) {
            UUID id=endpoint.receipt().identity().endpointId();
            if(omitted.contains(id))continue;
            if(!nativePresent(endpoint.receipt().identity(),projection,route)||financial.containsKey(id))continue;
            var birth=born.get(id);var registered=current.birth(id);
            // Sole missing-receipt exception: registration image before first ANCHOR installation.
            // Never extends to BASELINE, active PREPARE/COMMIT, APPLIED or historical financial head.
            boolean initial=birth!=null&&registered!=null&&endpoint.activeTransaction()==null&&!endpoint.historical()
                    &&endpoint.receipt().phase()==FoodEndpointReceipt.Phase.ANCHOR
                    &&endpoint.receipt().identity().equals(birth.birth().identity())
                    &&endpoint.receipt().journalId().equals(birth.birth().journalId())
                    &&registered.birth().equals(birth.birth())
                    &&(current.birthHistorical(id)||exactImage(birth.image(),registered.image()))&&exactImage(birth.image(),endpoint.image());
            if(!initial)throw new CaptureRejected(FoodRejectedSnapshotEvidence.Reason.MANAGED_RECEIPT_MISSING);
        }
        for(var record:current.births().values()) {
            UUID id=record.birth().identity().endpointId();
            if(omitted.contains(id))continue;
            if(current.birthReleased(record.birth()))continue;
            // Before the first metadata installation there is no financial head or pinned route.
            // An already captured ordinary save may persist, but cannot establish birth identity:
            // BirthPositive independently requires the exact submitted and actually written tag.
            if(nativePresent(record.birth().identity(),projection,route)&&!born.containsKey(id)&&!cancelled.containsKey(id)
                    &&(current.endpoint(id)!=null||view.routes().containsKey(id)))
                throw new CaptureRejected(FoodRejectedSnapshotEvidence.Reason.MANAGED_RECEIPT_MISSING);
        }
        for(var expected:view.routes().entrySet())if(expected.getValue().equals(route)
                &&!omitted.contains(expected.getKey())
                &&!(current.death(expected.getKey())!=null&&current.death(expected.getKey()).seal()!=null)
                &&current.childPickupDeathForTarget(expected.getKey())==null
                &&!financial.containsKey(expected.getKey())&&!born.containsKey(expected.getKey())&&!cancelled.containsKey(expected.getKey()))
            throw new CaptureRejected(FoodRejectedSnapshotEvidence.Reason.EXPECTED_ENDPOINT_ABSENT);
    }
    private static boolean supersededBirth(FoodTransactionJournalIndex current,FoodEndpointBirth old) {
        var id=old.identity();
        return current.births().values().stream().anyMatch(record->!record.birth().equals(old)
                &&record.birth().requiredWalSequence()>old.requiredWalSequence()
                &&record.birth().identity().dimension().equals(id.dimension())
                &&record.birth().identity().kind()==id.kind()
                &&(id.kind()==FoodEndpointReceipt.Kind.RESIDENT?record.birth().identity().endpointId().equals(id.endpointId())
                    :sameBarrel(record.birth().identity(),new BlockPos(id.x(),id.y(),id.z()))));
    }
    private static boolean cancellationReplaced(AuthorizationView view,FoodEndpointBirth old,FoodInventoryImage image) {
        var current=view.index();var id=old.identity();
        for(var record:current.births().values()) {
            var next=record.birth();var target=next.identity();
            if(next.equals(old)||next.requiredWalSequence()<=old.requiredWalSequence()
                    ||!target.dimension().equals(id.dimension())||target.kind()!=id.kind()
                    ||!(id.kind()==FoodEndpointReceipt.Kind.RESIDENT?target.endpointId().equals(id.endpointId())
                        :sameBarrel(target,new BlockPos(id.x(),id.y(),id.z()))))continue;
            // A forced intent does not mean its metadata was installed. Preserve the exact
            // released predecessor as pre-install evidence, with no BirthPositive rights.
            if(view.routes().containsKey(target.endpointId())||current.endpoint(target.endpointId())!=null
                    ||!exactImage(record.image(),image))return true;
        }
        return false;
    }

    private boolean matchesPendingBirth(FoodEndpointSaveWitness.Candidate candidate,PendingBirth pending,
            UUID watch,FoodEndpointSnapshot.Projection projection) {
        if(pending==null||watch==null||!watch.equals(candidate.watchId())
                ||!pending.route().equals(candidate.target().route())
                ||!(candidate.target() instanceof FoodEndpointSaveWitness.BirthPositive target)
                ||!pending.plan().birth().equals(target.birth())
                ||candidate.written()==null||!target.birth().equals(candidate.written().birth())
                ||!candidate.submitted().originalBirths().contains(target.birth()))return false;
        var registered=index.birth(target.birth().identity().endpointId());
        if(index.birthAbandoned(target.birth().identity().endpointId())||registered==null||!registered.birth().equals(pending.plan().birth())
                ||!index.birthHistorical(target.birth().identity().endpointId())&&!exactImage(registered.image(),pending.plan().image()))return false;
        return projection.births().stream().anyMatch(endpoint->endpoint.birth().equals(target.birth())
                &&exactImage(endpoint.image(),pending.plan().image()));
    }
    private boolean verifySave(FoodEndpointSaveWitness.Candidate candidate) {
        if(childPickup.ownsWatch(candidate))return childPickup.verifySave(candidate);
        if(childReproof.ownsWatch(candidate))return childReproof.verifySave(candidate);
        if(sourceScatter.ownsWatch(candidate))return sourceScatter.verifySave(candidate);
        if(candidate==null||index==null||candidate.written()==null&&!(candidate.target() instanceof FoodEndpointSaveWitness.MigrationNegative)
                &&!(candidate.target() instanceof FoodEndpointSaveWitness.Negative))return false;
        var route=candidate.target().route();
        final FoodEndpointSnapshot.Projection projection;
        try {projection=FoodEndpointSnapshot.capture(route.dimension(),route.storageType(),route.chunkX(),route.chunkZ(),
                candidate.actualSnapshot().bytes(),candidate.submitted().deletion(),FoodScatterChildAuthorityProjection.freeze(index).registeredScope());}
        catch(RuntimeException malformed){return false;}
        if(residentDeath!=null&&residentDeath.sourceWatch!=null&&residentDeath.sourceWatch.equals(candidate.watchId()))return verifyDeathSourceSave(candidate,projection);
        if(candidate.target() instanceof FoodEndpointSaveWitness.Negative)return verifyResidentDeathSave(candidate,projection);
        if(candidate.target() instanceof FoodEndpointSaveWitness.CancellationPositive target) {
            var current=cleanups.get(target.identity().endpointId());
            if(current==null||current.watch==null||!current.watch.equals(candidate.watchId())
                    ||!current.plan.marker().equals(target.cancellation())||!current.plan.route().equals(route)
                    ||!target.cancellation().equals(candidate.written().cancellation())
                    ||!candidate.submitted().originalCancellations().contains(target.cancellation()))return false;
            var forced=index.cleanupPlan(target.cancellation().birth());
            return forced!=null&&forced.marker().equals(current.plan.marker())&&index.birthAbandoned(target.cancellation().birth())
                    &&!supersededBirth(index,target.cancellation().birth())
                    &&index.endpoint(target.identity().endpointId())==null
                    &&projection.cancellations().stream().anyMatch(e->e.cancellation().equals(target.cancellation())
                    &&exactImage(e.image(),current.proofImage));
        }
        if(candidate.target() instanceof FoodEndpointSaveWitness.BirthPositive)
            return matchesPendingBirth(candidate,job==null?null:job.pendingBirth,job==null?null:job.birthWatch,projection)
                    ||matchesPendingBirth(candidate,birthRecovery==null?null:birthRecovery.pending,
                            birthRecovery==null?null:birthRecovery.watch,projection);
        var binding=routeBinding;
        if(binding!=null&&binding.watch!=null&&binding.watch.equals(candidate.watchId())) {
            if(!(candidate.target() instanceof FoodEndpointSaveWitness.Positive target)||!target.expected().equals(binding.receipt)
                    ||!target.route().equals(binding.route)||!Objects.equals(binding.birth,candidate.written().birth())
                    ||!binding.receipt.equals(candidate.written().receipt())
                    ||!candidate.submitted().originalHeads().contains(binding.receipt)
                    ||!submittedRouteIdentity(candidate.submitted(),binding.birth,binding.receipt)||!routeBindingCurrent(binding))return false;
            if(binding.birth==null&&(binding.head==null||binding.head.legacyOrigin()==null))return false;
            FoodResidentRouteIdentity.requireProjection(binding.birth,binding.head==null?null:binding.head.legacyOrigin(),binding.receipt,projection,binding.image);
            return true;
        }
        if(candidate.target() instanceof FoodEndpointSaveWitness.MigrationPositive||candidate.target() instanceof FoodEndpointSaveWitness.MigrationNegative)
            return verifyMigrationSave(candidate,projection);
        if(candidate.target() instanceof FoodEndpointSaveWitness.RetirementPositive)return verifyRetirementSave(candidate,projection);
        if(!(candidate.target() instanceof FoodEndpointSaveWitness.Positive))return false;
        for(var endpoint:projection.endpoints())if(endpoint.receipt().equals(candidate.target().expected())) {
            var registered=index.birth(endpoint.receipt().identity().endpointId());
            if(registered!=null&&projection.births().stream().noneMatch(born->born.birth().equals(registered.birth())
                    &&born.birth().identity().equals(endpoint.receipt().identity())&&exactImage(born.image(),endpoint.image())))return false;
            var match=index.validateSnapshot(endpoint.receipt(),endpoint.image());
            return match==FoodTransactionJournalIndex.SnapshotMatch.EXACT_BEFORE||match==FoodTransactionJournalIndex.SnapshotMatch.EXACT_AFTER;
        }
        return false;
    }

    public UUID request(ServerWorld world,UUID city,VillagerEntity resident,BarrelBlockEntity barrel,int quantity,String provider,long generation,boolean fixture) {
        requireThread(server);
        if(!phase.equals("READY")||stopping||assetOwnersBusy()||disposalPaused()||!sourceRegistrations.isEmpty()||job!=null||migration!=null||retirement!=null||residentDeath!=null||routeBindingBusy()||afterAck!=null||index==null)throw new IllegalStateException("food-transaction-owner-busy-or-unready");
        if(index.death(resident.getUuid())!=null||index.childPickupDeathForTarget(resident.getUuid())!=null)throw new IllegalStateException("food-resident-death-tombstone");
        if(quantity<1||quantity>2||generation<0||(!fixture&&!Set.of("jev","rule-based").contains(provider))
                ||(fixture&&!provider.equals("jev-test")))throw new IllegalArgumentException("food-transaction-request-fields");
        if(((FoodResidentMigrationAccess)resident).jev$foodMigrationTag()!=null)
            throw new IllegalStateException("food-migration-marker-retirement-required");
        var previousMigration=index.migration(resident.getUuid());
        if(previousMigration!=null&&previousMigration.stage()==FoodTransactionJournalIndex.MigrationStage.SEALED
                &&sameRouteHead(index.routeHead(resident.getUuid()),previousMigration.seal().currentRoute())
                &&!index.markerRetired(previousMigration.plan().marker()))throw new IllegalStateException("food-migration-marker-retirement-required");
        if(!registrationAvailable(index,world.getRegistryKey().getValue().toString(),resident.getUuid(),barrel.getPos()))
            throw new IllegalStateException("food-transaction-endpoint-recovery-pending");
        var next=new Job(UUID.randomUUID(),city,resident.getUuid(),barrel.getPos(),quantity,provider,generation,fixture);
        if(world!=server.getOverworld()||world.getEntity(resident.getUuid())!=resident||world.getBlockEntity(barrel.getPos())!=barrel
                ||!eligible(next,world,resident,barrel))throw new IllegalStateException("food-transaction-contact-or-permission");
        next.lease=FoodInventoryGuard.acquire(owner,next.tx,barrel,resident.getInventory());
        next.sourceLease=next.lease;next.targetLease=next.lease;job=next;
        remember(resident);remember(barrel);return next.tx;
    }
    /** Pending registration reserves its physical address even when no tag or loaded object exists.
     * Standalone recovery keeps its own watch/hold while an unrelated job uses the single WAL writer. */
    private static boolean registrationAvailable(FoodTransactionJournalIndex current,String dimension,UUID resident,BlockPos barrel) {
        if(current==null||current.activeCount()>0||current.markerRetirementActive(resident)||current.death(resident)!=null
                ||current.childPickupDeathForTarget(resident)!=null)return false;
        for(var known:current.endpoints().values())
            if(!known.historical()&&matchesRequestEndpoint(known.receipt().identity(),dimension,resident,barrel))return false;
        for(var known:current.births().values()) {
            var id=known.birth().identity();
            if(current.endpoint(id.endpointId())==null&&!current.birthHistorical(id.endpointId())&&!current.birthReleased(known.birth())
                    &&matchesRequestEndpoint(id,dimension,resident,barrel))return false;
        }
        return true;
    }
    private static boolean matchesRequestEndpoint(FoodEndpointReceipt.Identity id,String dimension,UUID resident,BlockPos barrel) {
        return id.dimension().equals(dimension)&&(id.kind()==FoodEndpointReceipt.Kind.RESIDENT
                ?id.endpointId().equals(resident):sameBarrel(id,barrel));
    }
    private record RegistrationCandidate(UUID endpoint,long sequence) {}
    /** Bounded loaded-object checks, ordered cyclically by immutable WAL facts, never by entity proximity. */
    private static List<RegistrationCandidate> registrationCandidates(FoodTransactionJournalIndex current,boolean birth,long cursor) {
        if(current==null)return List.of();
        var candidates=new ArrayList<RegistrationCandidate>();
        if(birth) {
            for(var known:current.births().values()) {
                var id=known.birth().identity().endpointId();
                if(current.endpoint(id)==null&&!current.birthHistorical(id)&&!current.birthAbandoned(id))
                    candidates.add(new RegistrationCandidate(id,known.birth().requiredWalSequence()));
            }
        } else for(var known:current.endpoints().values())
            if(known.activeTransaction()==null&&!known.historical())
                candidates.add(new RegistrationCandidate(known.receipt().identity().endpointId(),known.receipt().requiredWalSequence()));
        return candidates.stream().sorted(Comparator.comparing((RegistrationCandidate e)->e.sequence()<=cursor)
                .thenComparingLong(RegistrationCandidate::sequence)).limit(8).toList();
    }
    public Result result(UUID transaction){requireThread(server);return results.get(transaction);}
    /** Developer disposal intent only; this does not identify a replacement or mutate its inventory. */
    public Object abandonBirth(UUID endpointId) {
        requireThread(server);
        if(stopping||assetOwnersBusy()||disposalPaused()||!phase.equals("READY")||!failure.equals("none")||index==null||job!=null||retirement!=null||residentDeath!=null||routeBindingBusy()||afterAck!=null
                ||index.activeCount()!=0||admission==null||index.birthAbandoned(endpointId)
                ||index.birthHistorical(endpointId)||index.endpoint(endpointId)!=null)
            throw new IllegalStateException("birth-abandon-owner-or-history");
        var plan=index.birth(endpointId);
        if(plan==null)throw new IllegalStateException("birth-abandon-unknown");
        var actual=loadedIdentityEndpoint(plan.birth().identity());
        if(actual==null||!state(actual).writable()||state(actual).present())
            throw new IllegalStateException("birth-abandon-current-evidence");
        var actualBirth=state(actual).birth();
        var inventory=anchorInventory(actual);var lease=FoodEndpointQuarantine.lease(server,inventory);
        if(lease==null||!lease.covers(inventory)||actualBirth!=null&&(!actualBirth.equals(plan.birth())
                ||!plan.image().matches(inventory,server.getRegistryManager())))
            throw new IllegalStateException("birth-abandon-current-hold");
        // Route is frozen from the current loaded storage owner, never evidence of original identity.
        var actualRoute=anchorRoute(actual);var pinned=routes.get(endpointId);
        if(pinned!=null&&!pinned.equals(actualRoute))throw new IllegalStateException("birth-abandon-route");
        UUID operation=UUID.randomUUID();
        if(birthRecovery!=null&&birthRecovery.pending.plan().birth().identity().endpointId().equals(endpointId)) {
            clearBirthRecoveryWatch(birthRecovery);birthRecovery=null;
        }
        append(FoodTransactionWal.Event.capture(FoodTransactionWal.Kind.BIRTH_ABANDONED,operation,null,plan.encode()),()->
                beginAbandonmentFence(endpointId,operation,actualRoute));
        return Map.of("endpoint",endpointId,"operation",operation,"scope","irreversible-revocation-not-address-release",
                "inventoryChanged",false,"addressReleased",false);
    }
    private void beginAbandonmentFence(UUID endpoint,UUID operation,FoodEndpointSaveWitness.Route route) {
        var pending=new Abandonment(endpoint,operation,route);abandonments.put(endpoint,pending);
        admission.fenceEpoch(route.dimension(),route.storageType(),route.chunkX(),route.chunkZ()).whenComplete((fence,error)->
                pending.completedFence.set(error==null?fence:"NATIVE_FENCE_FAILED"));
    }
    /** Prepares current-object metadata cleanup only. Neither recovery inventory nor address release. */
    public Object cleanBirth(UUID endpointId) {
        requireThread(server);
        var abandoned=abandonments.get(endpointId);
        if(stopping||assetOwnersBusy()||disposalPaused()||!phase.equals("READY")||!failure.equals("none")||index==null||job!=null||retirement!=null||residentDeath!=null||routeBindingBusy()||afterAck!=null
                ||index.activeCount()!=0||index.cleanupPlan(endpointId)!=null||!index.birthAbandoned(endpointId)
                ||abandoned==null||!abandoned.stage.equals("ABANDONED_WAIT_SNAPSHOT"))
            throw new IllegalStateException("birth-cleanup-owner-or-fence");
        var original=index.birth(endpointId);var endpoint=loadedIdentityEndpoint(original.birth().identity());
        if(endpoint==null||!state(endpoint).writable()||state(endpoint).present()||state(endpoint).hasCancellationEvidence()
                ||state(endpoint).birth()!=null&&!state(endpoint).birth().equals(original.birth()))
            throw new IllegalStateException("birth-cleanup-current-evidence");
        var inventory=anchorInventory(endpoint);var lease=FoodEndpointQuarantine.lease(server,inventory);
        var route=anchorRoute(endpoint);
        if(lease==null||!lease.covers(inventory)||!abandoned.route.equals(route))
            throw new IllegalStateException("birth-cleanup-current-hold-or-route");
        var marker=FoodBirthCancellation.create(original.birth(),index.birthAbandonmentOperation(endpointId),UUID.randomUUID(),index.sequence()+1);
        var plan=new FoodBirthCleanupPlan(marker,FoodInventoryImage.capture(inventory,server.getRegistryManager()),route);
        append(FoodTransactionWal.Event.capture(FoodTransactionWal.Kind.BIRTH_CLEANUP_PREPARED,marker.operationId(),null,plan.encode()),()->{
            cleanups.put(endpointId,new BirthCleanup(plan));checkpoint("BIRTH_CLEANUP_ACK_BEFORE_INSTALL");
        });
        return Map.of("endpoint",endpointId,"operation",marker.cancellationOperation(),"cleanupOperation",marker.operationId(),
                "inventoryChanged",false,"addressReleased",false);
    }
    private void clearCleanupWatch(BirthCleanup current) {
        if(current.watch!=null)witness.unwatch(current.watch);
        current.watch=null;current.saved=false;current.queued=false;
    }
    /** Actual cancellation save proof is necessary; a WAL release claim alone cannot unlock. */
    public Object releaseBirth(UUID endpointId) {
        requireThread(server);var current=cleanups.get(endpointId);
        if(stopping||assetOwnersBusy()||disposalPaused()||!phase.equals("READY")||!failure.equals("none")||job!=null||retirement!=null||residentDeath!=null||routeBindingBusy()||afterAck!=null
                ||current==null||!current.stage.equals("CLEANUP_SAVED_HELD")||!current.saved
                ||index.activeCount()!=0||index.releaseFor(current.plan.marker())!=null)
            throw new IllegalStateException("birth-release-proof-or-owner-required");
        current.releaseRequested=true;beginReleaseFence(current);
        return Map.of("endpoint",endpointId,"releaseRequested",true,"addressReleased",false,
                "scope","actual-save-and-scoped-fence-before-forced-release","inventoryChanged",false);
    }
    private void beginReleaseFence(BirthCleanup current) {
        current.stage="WAIT_RELEASE_FENCE";long generation=++current.fenceGeneration;
        var route=current.plan.route();
        admission.fenceEpoch(route.dimension(),route.storageType(),route.chunkX(),route.chunkZ())
                .whenComplete((fence,error)->{
                    var result=new CleanupFenceAck(generation,error==null?fence:"RELEASE_FENCE_FAILED");
                    current.completedFence.accumulateAndGet(result,(older,newer)->older==null||older.generation()<newer.generation()?newer:older);
                });
    }
    private void finishReleasedCleanup(BirthCleanup current) {
        var endpoint=loadedIdentityEndpoint(current.plan.marker().identity());
        if(endpoint==null||anchorInventory(endpoint)!=current.observed.get()||!state(endpoint).writable()
                ||!current.plan.marker().equals(state(endpoint).cancellation())||state(endpoint).birth()!=null||state(endpoint).present()
                ||!current.plan.route().equals(anchorRoute(endpoint))||current.lease==null
                ||!current.lease.covers(anchorInventory(endpoint))
                ||!current.proofImage.matches(anchorInventory(endpoint),server.getRegistryManager())) {
            clearCleanupWatch(current);current.stage="WAIT_CLEANUP_CONFLICT";return;
        }
        if(index.releaseFor(current.plan.marker())==null||!current.saved||current.releaseFence==null)
            throw new IllegalStateException("birth-release-force-proof-missing");
        if(current.watch!=null)witness.unwatch(current.watch);current.watch=null;
        removeReleasedRoute(current.plan.marker());
        FoodEndpointQuarantine.releaseVerified(server,anchorInventory(endpoint));
        current.stage="ADDRESS_RELEASED";
    }
    public Object holdSave(UUID endpointId,String stage) {
        requireThread(server);
        if(stopping||assetOwnersBusy()||!phase.equals("READY")||!failure.equals("none")||admission==null||job!=null||afterAck!=null)
            throw new IllegalStateException("birth-save-hold-owner");
        var plan=index.birth(endpointId);if(plan==null)throw new IllegalStateException("birth-save-hold-unknown");
        var endpoint=loadedIdentityEndpoint(plan.birth().identity());
        if(endpoint==null)throw new IllegalStateException("birth-save-hold-endpoint");
        var route=anchorRoute(endpoint);var result=admission.armSaveHold(route.dimension(),route.storageType(),route.chunkX(),route.chunkZ(),stage);
        boolean queued=endpoint instanceof BarrelBlockEntity barrel
                ?FoodEndpointSaveRequests.requestBlockChunk(server.getOverworld(),new ChunkPos(barrel.getPos()))
                :FoodEndpointSaveRequests.requestResidentChunk(server.getOverworld(),new ChunkPos(((VillagerEntity)endpoint).getRootVehicle().getBlockPos()));
        if(!queued)throw new IllegalStateException("birth-save-hold-not-queued");
        return result;
    }
    public Object resumeSave(){requireThread(server);return Map.of("resumed",admission!=null&&admission.resumeSaveHold());}
    private void recoverCleanups() {
        if(disposalPaused())return;
        // Immutable plans remain bounded by the lifetime endpoint limit; no disk wait or force load.
        for(var plan:index.cleanupPlans().values()) {
            if(supersededBirth(index,plan.marker().birth())) {
                var previous=cleanups.get(plan.marker().identity().endpointId());
                if(previous!=null){clearCleanupWatch(previous);previous.stage="REPLACED_BY_NEW_BIRTH";}continue;
            }
            UUID id=plan.marker().identity().endpointId();var abandoned=abandonments.get(id);
            if(abandoned==null||!abandoned.stage.equals("ABANDONED_WAIT_SNAPSHOT"))continue;
            var current=cleanups.computeIfAbsent(id,unused->new BirthCleanup(plan));
            var endpoint=loadedIdentityEndpoint(plan.marker().identity());
            if(endpoint==null){clearCleanupWatch(current);current.stage="WAIT_CLEANUP_ENDPOINT";continue;}
            var inventory=anchorInventory(endpoint);var actual=state(endpoint);var lease=FoodEndpointQuarantine.lease(server,inventory);
            boolean released=index.releaseFor(plan.marker())!=null;
            if(current.stage.equals("ADDRESS_RELEASED")&&current.observed.get()==inventory)continue;
            boolean valid=actual.writable()&&!actual.present()&&plan.route().equals(anchorRoute(endpoint))
                    &&lease!=null&&lease.covers(inventory)&&(released||plan.image().matches(inventory,server.getRegistryManager()))
                    &&(actual.birth()==null||actual.birth().equals(plan.marker().birth()))
                    &&(actual.cancellation()==null||actual.cancellation().equals(plan.marker()));
            if(!valid){clearCleanupWatch(current);current.stage="WAIT_CLEANUP_CONFLICT";continue;}
            if(current.observed.get()!=inventory) {
                clearCleanupWatch(current);current.observed=new WeakReference<>(inventory);current.lease=lease;
                current.proofImage=released?FoodInventoryImage.capture(inventory,server.getRegistryManager()):plan.image();
                current.releaseFence=null;
                current.stage="INSTALL_CANCELLATION";current.cleanupFence=null;current.completedFence.set(null);current.fenceGeneration++;
            }
            if(Set.of("INSTALL_CANCELLATION","WAIT_CLEANUP_ENDPOINT","WAIT_CLEANUP_CONFLICT").contains(current.stage)) {
                if(cleanups.values().stream().anyMatch(other->other!=current&&(other.stage.equals("WAIT_CLEANUP_FENCE")
                        ||other.stage.equals("WAIT_CANCELLATION_SAVE"))))continue;
                FoodInventoryGuard.withEndpointLease(lease,inventory,()->{actual.installCancellation(plan.marker());inventory.markDirty();});
                addRoute(id,plan.route());current.stage="WAIT_CLEANUP_FENCE";
                long generation=++current.fenceGeneration;
                // Captures between the original revocation cutoff and metadata installation
                // must drain before the clean snapshot can become a witness.
                admission.fenceEpoch(plan.route().dimension(),plan.route().storageType(),plan.route().chunkX(),plan.route().chunkZ())
                        .whenComplete((fence,error)->{
                            var result=new CleanupFenceAck(generation,error==null?fence:"CLEANUP_FENCE_FAILED");
                            current.completedFence.accumulateAndGet(result,(older,newer)->older==null||older.generation()<newer.generation()?newer:older);
                        });
            }
            if(current.stage.equals("WAIT_CLEANUP_FENCE")) {
                var completed=current.completedFence.getAndSet(null);if(completed==null||completed.generation()!=current.fenceGeneration)continue;
                if(completed.result() instanceof String){current.stage="CLEANUP_FENCE_FAILED";continue;}
                current.cleanupFence=completed.result();current.stage="WAIT_CANCELLATION_SAVE";
            }
            if(current.stage.equals("WAIT_CANCELLATION_SAVE")) {
                if(current.watch==null)current.watch=witness.watchCancellationPositive(plan.marker(),plan.route());
                if(current.saved){witness.unwatch(current.watch);current.watch=null;current.stage="CLEANUP_SAVED_HELD";
                    if(checkpoint("BIRTH_CANCELLATION_SAVED_BEFORE_RELEASE"))return;
                    if(released||current.releaseRequested)beginReleaseFence(current);continue;}
                if(!current.queued||ticks%20==0) {
                    var world=server.getOverworld();
                    current.queued=endpoint instanceof BarrelBlockEntity barrel?FoodEndpointSaveRequests.requestBlockChunk(world,new ChunkPos(barrel.getPos()))
                            :FoodEndpointSaveRequests.requestResidentChunk(world,new ChunkPos(((VillagerEntity)endpoint).getRootVehicle().getBlockPos()));
                    witness.requestSync();
                }
            }
            if(current.stage.equals("CLEANUP_SAVED_HELD")&&(released||current.releaseRequested))beginReleaseFence(current);
            if(current.stage.equals("RELEASE_FORCED")){finishReleasedCleanup(current);continue;}
            if(current.stage.equals("WAIT_RELEASE_FENCE")) {
                var completed=current.completedFence.getAndSet(null);if(completed==null||completed.generation()!=current.fenceGeneration)continue;
                if(completed.result() instanceof String){current.stage="RELEASE_FENCE_FAILED";continue;}
                current.releaseFence=completed.result();current.stage="RELEASE_FENCE_SYNCED";
            }
            if(current.stage.equals("RELEASE_FENCE_SYNCED")&&job==null&&afterAck==null) {
                if(released){finishReleasedCleanup(current);continue;}
                var release=new FoodBirthAddressRelease(plan,UUID.randomUUID(),index.sequence()+1);
                current.stage="WAIT_RELEASE_FORCE";
                append(FoodTransactionWal.Event.capture(FoodTransactionWal.Kind.BIRTH_ADDRESS_RELEASED,release.releaseOperation(),null,release.encode()),()->{
                    current.stage="RELEASE_FORCED";checkpoint("BIRTH_RELEASE_ACK_BEFORE_UNLOCK");
                });return;
            }
        }
    }
    private void recoverAbandonments() {
        // Bounded by the immutable journal's 256 lifetime endpoint limit. No file I/O or wait on Tick.
        int checked=0;
        for(UUID id:index.abandonedBirths()) {
            if(supersededBirth(index,index.birth(id).birth()))continue;
            if(++checked>256)break;
            var pending=abandonments.get(id);
            if(pending==null) {
                var plan=index.birth(id);var actual=loadedIdentityEndpoint(plan.birth().identity());
                if(actual==null)continue;
                var route=anchorRoute(actual);
                var pinned=routes.get(id);
                if(pinned!=null&&!pinned.equals(route))continue;
                // Avoid exhausting a worker's bounded fence queue when many tombstones
                // share one storage route; the next tombstone yields until that fence drains.
                if(abandonments.values().stream().anyMatch(a->a.stage.equals("WAIT_NATIVE_FENCE")
                        &&a.route.dimension().equals(route.dimension())&&a.route.storageType().equals(route.storageType())))continue;
                beginAbandonmentFence(id,index.birthAbandonmentOperation(id),route);pending=abandonments.get(id);
            }
            var completed=pending.completedFence.getAndSet(null);
            if(completed==null)continue;
            if(completed instanceof String){pending.stage="ABANDONED_FENCE_FAILED";continue;}
            pending.fence=completed;pending.stage="ABANDONED_WAIT_SNAPSHOT";
            // Explicit cancellation marker + actual no-old-tag snapshot proof and address release
            // are a subsequent protocol stage. Do not clear tags, restore slots or unlock here.
        }
    }
    public void cancel(UUID transaction){requireThread(server);if(job!=null&&job.tx.equals(transaction))job.cancelled=true;}
    /** A real death supersedes only an already-paused ordinary child checkpoint. */
    void scatterReleaseChildDeathPause(){
        requireThread(server);
        if(paused&&pauseAt.startsWith("CHILD_PICKUP_")&&!pauseAt.startsWith("CHILD_PICKUP_DEATH_"))paused=false;
    }
    public void authorization(UUID transaction,long generation,boolean approved) {
        requireThread(server);if(job!=null&&job.tx.equals(transaction)&&!job.recovery
                &&(!approved||generation!=job.generation))job.cancelled=true;
    }
    public void pause(String point) {
        requireThread(server);
        if(paused)throw new IllegalStateException("food-transaction-resume-required");
        if(!Set.of("PREPARE_ACK","COMMIT_ACK_BEFORE_APPLY","APPLIED_BEFORE_SAVE","BEFORE_SEALED","TRANSFER_SOURCE_APPLIED_BEFORE_TARGET","TRANSFER_TARGET_APPLIED_BEFORE_APPLIED","RECOVER_APPLIED_BEFORE_APPLY",
                "ANCHOR_SOURCE_ACK_BEFORE_INSTALL","ANCHOR_TARGET_ACK_BEFORE_INSTALL","BASELINES_SAVED_BEFORE_PREPARE",
                "BIRTH_SOURCE_SAVED_BEFORE_ANCHOR","BIRTH_TARGET_SAVED_BEFORE_ANCHOR",
                "MIGRATION_PREPARED_AFTER_FORCE","MIGRATION_DEST_SAVED_BEFORE_SOURCE","MIGRATION_BOTH_PROOFS_BEFORE_SEALED",
                "MARKER_RETIRE_PREPARED_BEFORE_CLEAR","MARKER_RETIRE_CLEARED_BEFORE_SAVE","MARKER_RETIRED_BEFORE_UNLOCK",
                "BIRTH_SOURCE_ACK_BEFORE_INSTALL","BIRTH_TARGET_ACK_BEFORE_INSTALL",
                "SCATTER_BEFORE_BASELINE","SCATTER_BASELINE_BEFORE_NATIVE","SCATTER_NATIVE_BEFORE_PREPARED","SCATTER_PREPARED_BEFORE_CHILDREN","SCATTER_CHILDREN_SAVED_BEFORE_SOURCE","SCATTER_SOURCE_SAVED_BEFORE_SEAL","SCATTER_RECONCILE_BEFORE_SOURCE_AFTER","SCATTER_BLOCK_LOOT_CANCEL_BEFORE_NEGATIVE",
                "CHILD_PICKUP_BEFORE_PREPARED","CHILD_PICKUP_BEFORE_TARGET_APPLY","CHILD_PICKUP_TARGET_SAVED_BEFORE_SOURCE_INTENT","CHILD_PICKUP_SOURCE_INTENT_BEFORE_FORCE","CHILD_PICKUP_SOURCE_REMOVED_BEFORE_NEGATIVE","CHILD_PICKUP_NEGATIVE_BEFORE_SEAL","CHILD_PICKUP_RECOVERY_BEFORE_BIND","CHILD_PICKUP_DEATH_AFTER_PREPARED","CHILD_PICKUP_DEATH_SOURCE_MUTATED","CHILD_PICKUP_DEATH_DUAL_PROOFS_BEFORE_SEAL").contains(point)
                &&!DISPOSAL_PAUSE_POINTS.contains(point)&&!DEATH_PAUSE_POINTS.contains(point))throw new IllegalArgumentException("food-transaction-pause-point");
        pauseAt=point;
    }
    public void resume(){requireThread(server);paused=false;pauseAt="none";}
    /** Development fault fixture: observes both endpoints but requests only one native save. Never an ACK. */
    public Object saveOne(String side) {
        requireThread(server);
        if(!Set.of("source","target").contains(side))throw new IllegalArgumentException("food-save-one-side");
        var current=job;
        var saved=current==null||index==null?null:index.transaction(current.tx);
        if(stopping||!phase.equals("READY")||!failure.equals("none")||!paused||!pauseAt.equals("APPLIED_BEFORE_SAVE")
                ||afterAck!=null||current==null||!current.fixture||!current.state.equals("APPLIED")
                ||current.record==null||current.marker==null||saved==null||saved.stage()!=FoodTransactionJournalIndex.Stage.APPLIED
                ||!current.marker.equals(saved.committed()))throw new IllegalStateException("food-save-one-state");
        var world=server.getOverworld();
        var resident=world.getEntity(current.residentId) instanceof VillagerEntity entity?entity:null;
        var barrel=loadedBarrel(world,current.pos);
        if(resident==null||barrel==null||!eligible(current,world,resident,barrel)
                ||current.sourceLease==null||current.targetLease==null||!current.sourceLease.covers(barrel)
                ||!current.targetLease.covers(resident.getInventory()))throw new IllegalStateException("food-save-one-endpoints");
        checkImage(current.marker.source(),current.record.sourceAfterImage(),state(barrel),barrel,world);
        checkImage(current.marker.target(),current.record.targetAfterImage(),state(resident),resident.getInventory(),world);
        if(current.sourceWatch==null&&current.targetWatch==null)watch(current,world,resident,barrel,current.marker.source(),current.marker.target());
        if(current.sourceWatch==null||current.targetWatch==null)throw new IllegalStateException("food-save-one-watch");
        boolean source=side.equals("source");
        boolean queued=source?current.sourceQueued:current.targetQueued;
        if(!queued)queued=source?FoodEndpointSaveRequests.requestBlockChunk(world,new ChunkPos(barrel.getPos()))
                :FoodEndpointSaveRequests.requestResidentChunk(world,new ChunkPos(resident.getRootVehicle().getBlockPos()));
        if(!queued)throw new IllegalStateException("food-save-one-not-queued");
        if(source)current.sourceQueued=true;else current.targetQueued=true;
        witness.requestSync();
        return Map.of("transaction",current.tx.toString(),"side",side,"queued",true,"fixture",true,
                "saved",source?current.sourceSaved:current.targetSaved,"scope","native-save-request-not-disk-proof");
    }
    private boolean checkpoint(String point){if(residentDeath!=null&&residentDeath.parentJob!=null&&!DEATH_PAUSE_POINTS.contains(point))return false;if(!stopping&&point.equals(pauseAt)){paused=true;return true;}return false;}
    private boolean disposalPaused(){return paused&&DISPOSAL_PAUSE_POINTS.contains(pauseAt);}
    private void append(FoodTransactionWal.Event event,Runnable next) {
        if(afterAck!=null)throw new IllegalStateException("food-transaction-writer-overlap");
        afterAck=next;
        wal.append(event).whenComplete((frame,error)->{if(error!=null)ioFailure.set("WAL_APPEND_FAILED");else ack.set(new Ack(frame));});
    }
    MinecraftServer scatterServer(){return server;}
    FoodTransactionJournalIndex scatterIndex(){return index;}
    FoodTransactionJournalIndex scatterLoadedIndex(){return loadIndex.toCompletableFuture().getNow(null);}
    FoodTransactionWal scatterWal(){return wal;}
    FoodSaveAdmissionBridge.Session scatterAdmission(){return admission;}
    FoodEndpointSaveWitness.Session scatterWitness(){return witness;}
    FoodSourceRegistrationOwnerLifetime scatterLifetime(){return sourceRegistrationOwnerLifetime;}
    UUID scatterOwner(){return owner;}
    boolean scatterStopping(){return stopping;}
    boolean scatterPaused(){return paused;}
    String scatterFailure(){return failure;}
    boolean scatterCheckpoint(String point){return checkpoint(point);}
    boolean scatterWriterBusy(){return afterAck!=null;}
    void scatterApplyAck(){applyWalAck();}
    void scatterFault(String reason){fault(reason);}
    void scatterRequireIdle(){
        if(!phase.equals("READY")||!failure.equals("none")||stopping||paused||afterAck!=null||job!=null||migration!=null||retirement!=null||residentDeath!=null||anchorRecovery!=null||birthRecovery!=null||routeBindingBusy()||!sourceRegistrations.isEmpty()||assetOwnersBusy())throw new IllegalStateException("scatter-owner-busy");
    }
    void scatterAppend(FoodTransactionWal.Event event,FoodTransactionWal.Reservation reservation,Runnable next){
        if(afterAck!=null)throw new IllegalStateException("scatter-writer-overlap");afterAck=next;
        wal.append(event,reservation).whenComplete((frame,error)->{if(error!=null)ioFailure.set("SCATTER_WAL_APPEND_FAILED");else ack.set(new Ack(frame));});
    }
    java.util.function.Consumer<OrderedSaveAdmission.Capture> scatterOtherValidator(FoodScatterGroupProjection.Scope scope,UUID source){
        return scatterOtherValidator(scope,source==null?Set.<UUID>of():Set.of(source));
    }
    java.util.function.Consumer<OrderedSaveAdmission.Capture> scatterOtherValidator(FoodScatterGroupProjection.Scope scope,Set<UUID> omitted){
        var frozen=new AuthorizationView(index,routes,failure);var excluded=Set.copyOf(omitted);
        return capture->authorizeFrozenCapture(capture,frozen,null,scope,excluded);
    }
    java.util.function.Consumer<OrderedSaveAdmission.Capture> scatterSourcePriorValidator(FoodScatterGroupProjection.Scope scope,UUID source){
        var frozen=new AuthorizationView(index,routes,failure);
        var registration=sourceRegistrations.get(source);var recovery=anchorRecovery;
        var prefix=registration==null?null:registration.registration();
        long cut=recovery!=null&&recovery.registration==registration&&recovery.initialCut!=null
                ?recovery.initialCut.gateCaptureSequence():-1;
        return capture->{
            var selected=prefix!=null&&capture.sequence()<=cut&&prefix.route().equals(captureRoute(capture))
                    &&FoodSourceBaselineRecoveryPolicy.isParentPrefix(prefix,capture)?prefix:null;
            authorizeFrozenCapture(capture,frozen,selected,scope,Set.of());
        };
    }
    FoodScatterGroupProjection.Scope scatterRegisteredScope(){return sourceScatter.registeredScope();}
    void scatterValidateRead(FoodTransactionJournalIndex frozen,FoodEndpointSaveWitness.Route route,byte[] raw,FoodEndpointSnapshot.Projection projection,Set<UUID> omitted){
        if(frozen==null||!failure.equals("none"))throw new IllegalStateException("child-read-owner-unready");
        var excluded=new HashSet<>(omitted);
        for(var scatter:frozen.scatters().values())if(scatter.seal()!=null&&scatter.sourceReceipt().phase()==FoodEndpointReceipt.Phase.SCATTERED&&frozen.scatterAddressReleased(scatter.sourceReceipt().identity())){
            var old=scatter.sourceReceipt().identity();excluded.add(old.endpointId());
            if(projection.endpoints().stream().anyMatch(e->e.receipt().identity().equals(old))||projection.births().stream().anyMatch(e->e.birth().identity().equals(old))||projection.cancellations().stream().anyMatch(e->e.cancellation().identity().equals(old)))
                throw new IllegalStateException("child-read-old-source-revived");
        }
        validateForcedMigrationMarkersRaw(route.storageType(),raw.length==0,raw,route,frozen);
        validateFinancialProjection(new AuthorizationView(frozen,routes,failure),frozen,route,projection,null,Set.copyOf(excluded),null);
    }
    boolean scatterChildParentVerified(UUID child){return sourceScatter.childParentVerified(child);}
    boolean assetOwnersBusy(){return childPickup.active()||childReproof.active()||sourceScatter.active();}
    boolean scatterTargetOwnerActive(UUID target){
        return job!=null&&job.residentId.equals(target)||migration!=null&&migration.endpoint.equals(target)
                ||retirement!=null&&retirement.endpoint.equals(target)||residentDeath!=null&&residentDeath.endpoint.equals(target)
                ||routeBindingBusy()&&routeBinding.endpoint.equals(target)
                ||anchorRecovery!=null&&!anchorRecovery.pending.source()&&anchorRecovery.pending.plan().receipt().identity().endpointId().equals(target)
                ||birthRecovery!=null&&!birthRecovery.pending.source()&&birthRecovery.pending.plan().birth().identity().endpointId().equals(target);
    }
    private boolean yieldBootScatterForPriorOwner(){return sourceScatter.waitingForPriorOwner()
            ||childReproof.waitingForPriorOwner()&&sourceScatter.onlyBootReproofPending();}
    boolean scatterSourceRegistrationPending(UUID endpoint){
        var scope=sourceRegistrations.get(endpoint);
        return scope!=null&&scope.registration().plan().receipt().identity().endpointId().equals(endpoint);
    }
    private boolean recoveryOwnersBusy(){return childPickup.active()||childReproof.active()||sourceScatter.active()&&!yieldBootScatterForPriorOwner();}
    void scatterChildSettled(){childReproof.installRecovery();childReproof.openRecovery();}
    private void dispatchChildProof(FoodEndpointSaveWitness.Candidate candidate){childPickup.acceptProof(candidate);childReproof.acceptProof(candidate);sourceScatter.acceptProof(candidate);}
    public static boolean childPickupMovementHeld(VillagerEntity resident){
        if(!(resident.getWorld() instanceof ServerWorld world)||!world.getServer().isOnThread())return false;
        // Entity NBT decoding installs position and geometry before registration.
        // Only the actual tracked instance can be an actor of this world.
        if(world.getEntity(resident.getUuid())!=resident)return false;var service=get(world.getServer());
        if(service==null)return false;var current=assetLoadIndex(world);
        return service.childPickup.holds(resident)||current!=null&&current.childPickupTargetLocked(resident.getUuid(),world.getRegistryKey().getValue().toString())
                ||service.childReproof.holds(resident.getUuid());
    }
    /** A published migration pins its destination until the real route and
     * marker obligations finish. This is not an inventory or save permission. */
    public static boolean residentMigrationMovementHeld(VillagerEntity resident){
        if(resident==null||!(resident.getWorld() instanceof ServerWorld world)||!world.getServer().isOnThread())return false;
        // Native decoding must install Pos/geometry before tracking registration.
        if(world.getEntity(resident.getUuid())!=resident)return false;
        var service=get(world.getServer());if(service==null)return false;
        String dimension=world.getRegistryKey().getValue().toString();UUID endpoint=resident.getUuid();
        var run=service.migration;
        if(run!=null&&run.endpoint.equals(endpoint)&&run.original.get()==resident&&run.plan!=null
                &&run.plan.to().dimension().equals(dimension))return true;
        var retiring=service.retirement;
        if(retiring!=null&&retiring.endpoint.equals(endpoint)&&retiring.original.get()==resident
                &&retiring.plan.routeHead().route().dimension().equals(dimension))return true;
        // Before recovery binds a weak reference, the forced immutable plan is
        // already authoritative for this exact registered UUID and dimension.
        var current=assetLoadIndex(world);if(current==null)return false;
        var forced=current.migration(endpoint);
        if(forced==null||!forced.plan().to().dimension().equals(dimension))return false;
        if(forced.stage()!=FoodTransactionJournalIndex.MigrationStage.SEALED)return true;
        // finishMigration publishes the new route before the next Tick creates
        // marker retirement. Keep that short gap and its recovery fail closed.
        var head=current.routeHead(endpoint);var retired=current.markerRetirement(forced.plan().operationId());
        return head!=null&&head.operationId().equals(forced.plan().operationId())
                &&head.route().equals(forced.plan().to())&&(retired==null||retired.active());
    }
    public static boolean assetAccountPending(ServerWorld world,VillagerEntity resident){
        var service=get(world.getServer());if(service==null)return true;var current=service.index;
        if(current==null||!service.phase.equals("READY")||!service.failure.equals("none")||service.childPickup.holds(resident)
                ||current.childPickupTargetLocked(resident.getUuid())||current.childReproofTargetLocked(resident.getUuid())
                ||current.childPickupDeathForTarget(resident.getUuid())!=null)return true;
        return current.childPickups().values().stream().anyMatch(p->p.seal()!=null&&p.plan().targetUuid().equals(resident.getUuid())
                &&(!current.childReproofVerifiedCurrent(p.plan().transactionId())||service.childReproof.holds(resident.getUuid())));
    }
    /** Latest immutable ledger for late raw-load validation; never waits on Tick. */
    public static FoodTransactionJournalIndex assetLoadIndex(ServerWorld world){
        var service=get(world.getServer());if(service==null)return null;
        var view=service.publishedAuthority;if(view!=null&&view.index()!=null)return view.index();
        return service.loadIndex.toCompletableFuture().getNow(null);
    }
    public Object requestChildPickupProbe(ServerWorld world,VillagerEntity resident,net.minecraft.entity.ItemEntity item){
        if(!Boolean.getBoolean("jev.foodScatterChildPickupProbe"))throw new IllegalStateException("child-pickup-probe-disabled");
        return childPickup.request(world,resident,item,"jev-test",0);
    }
    CityFoodScatterChildPickup.Preflight inspectChildChoice(ServerWorld world,VillagerEntity resident,net.minecraft.entity.ItemEntity item){
        return childPickup.inspect(world,resident,item);
    }
    /** Read-only navigation facts; this does not grant a pickup or save permission. */
    CityFoodScatterChildPickup.Preflight inspectChildApproach(ServerWorld world,VillagerEntity resident,net.minecraft.entity.ItemEntity item){
        return childPickup.inspectApproach(world,resident,item);
    }
    /** Production actuator reached only after the local original Offer recheck.
     * The development command remains behind its independent probe flag. */
    UUID requestChildPickupChoice(ServerWorld world,VillagerEntity resident,net.minecraft.entity.ItemEntity item,String provider,long generation){
        return childPickup.requestChoice(world,resident,item,provider,generation);
    }
    boolean childChoiceForced(UUID transaction){requireThread(server);return index!=null&&index.childPickup(transaction)!=null;}
    Result childChoiceResult(UUID transaction){
        requireThread(server);var pickup=index==null?null:index.childPickup(transaction);
        if(pickup==null||pickup.seal()==null)return null;
        var p=pickup.plan();int quantity=p.sourceBeforeImage().decodeStacks(server.getOverworld().getRegistryManager()).getFirst().getCount();
        return new Result(transaction,"SEALED",quantity,p.provider());
    }
    public Object childPickupStatus(){return Map.of("pickup",childPickup.status(),"reproof",childReproof.status());}
    private void drainChildOwnersBeforeShutdown(){
        if(!childPickup.active()&&!childReproof.active())return;long deadline=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(60);
        server.runTasks(()->{if(System.nanoTime()>=deadline||sourceRegistrationOwnerLifetime.failureCause()!=null||admission.status().firstFault()!=null)
                throw new IllegalStateException("CHILD_OWNER_SHUTDOWN_FAULT_OR_TIMEOUT");
            applyWalAck();if(afterAck==null){for(var proof:witness.drain(32))if(proof.result().equals("SYNCED"))dispatchChildProof(proof.candidate());
                if(childPickup.active())childPickup.advance(false);else if(childReproof.active())childReproof.advance(false);}
            return !childPickup.active()&&!childReproof.active();});
    }
    /** Stop advances existing obligations without advancing world time or
     * starting a new model decision. Refresh after every ACK/owner completion:
     * a completed prior owner may create a new child then parent reproof. */
    private void drainFinancialOwnersBeforeShutdown(){
        requireThread(server);long started=System.nanoTime(),initialTicks=ticks;
        dev.zyzy.jev.JevMinecraft.LOGGER.info("Food financial shutdown started: sequence={} ticks={}",index==null?-1:index.sequence(),ticks);
        try{
            server.runTasks(()->{
                long now=System.nanoTime();
                if(now-started>=MIGRATION_SHUTDOWN_TIMEOUT_NANOS)throw new IllegalStateException("FINANCIAL_SHUTDOWN_TIMEOUT");
                if(!failure.equals("none")||ioFailure.get()!=null||sourceRegistrationOwnerLifetime.failureCause()!=null)throw new IllegalStateException("FINANCIAL_SHUTDOWN_OWNER_FAULT");
                if(index==null||admission==null||!phase.equals("READY"))throw new IllegalStateException("FINANCIAL_SHUTDOWN_NOT_READY");
                if(admission.status().firstFault()!=null)throw new IllegalStateException("FINANCIAL_SHUTDOWN_ADMISSION_FAULT");
                if(migrationShutdownNextPass!=0&&now-migrationShutdownNextPass<0)return false;
                // Keep each owner's local retry cadence at the ordinary 20 Hz.
                // A faster pump otherwise continually supersedes its own capture.
                migrationShutdownNextPass=now+java.util.concurrent.TimeUnit.MILLISECONDS.toNanos(50);
                migrationShutdownSaveDue=migrationShutdownNextSave==0||now-migrationShutdownNextSave>=0;
                if(migrationShutdownSaveDue)migrationShutdownNextSave=now+java.util.concurrent.TimeUnit.MILLISECONDS.toNanos(200);
                applyWalAck();childReproof.refreshClosedAuthorities();drainOwnerWitnesses();
                if(afterAck!=null)return false;
                if(childPickup.active())childPickup.advance(false);
                else if(childReproof.active())childReproof.advance(false);
                else if(sourceScatter.active()&&!yieldBootScatterForPriorOwner())sourceScatter.advance(false);
                else if(!sourceRegistrations.isEmpty())recoverSourceRegistration();
                else if(residentDeath!=null)advanceResidentDeath(false);
                else if(migration!=null)advanceMigration(false);
                else if(retirement!=null)advanceRetirement(false);
                else if(routeBindingBusy())advanceRouteBinding();
                else if(job!=null){
                    if(!job.deathHandoff){refreshBindings(job);if(job.record!=null&&index.transaction(job.tx)!=null&&index.transaction(job.tx).stage()==FoodTransactionJournalIndex.Stage.PREPARED)job.cancelled=true;step();}
                }else if(index.activeCount()>0)recoverTransaction();
                else if(anchorRecovery!=null)recoverStandaloneAnchor();
                else if(birthRecovery!=null)recoverStandaloneBirth();
                else if(index.deaths().keySet().stream().anyMatch(id->!verifiedDeaths.contains(id)))recoverResidentDeaths();
                // Ordinary seal changes the target Context. Open that reproof
                // before deciding that all existing work has finished.
                childReproof.refreshClosedAuthorities();
                return !financialOwnersPending();
            });
            if(ticks!=initialTicks)throw new IllegalStateException("FINANCIAL_SHUTDOWN_TICKS_ADVANCED");
            dev.zyzy.jev.JevMinecraft.LOGGER.info("Food financial shutdown settled: sequence={} ticksUnchanged=true",index.sequence());
        }catch(RuntimeException bad){fault("FINANCIAL_SHUTDOWN_FAILED:"+bad.getMessage());throw bad;}
        finally{migrationShutdownSaveDue=false;}
    }
    private boolean financialOwnersPending(){
        return afterAck!=null||assetOwnersBusy()||!sourceRegistrations.isEmpty()||residentDeath!=null||migration!=null||retirement!=null
                ||job!=null||routeBindingBusy()||anchorRecovery!=null||birthRecovery!=null
                ||index!=null&&(index.activeCount()>0||index.deaths().keySet().stream().anyMatch(id->!verifiedDeaths.contains(id)));
    }
    private void drainOwnerWitnesses(){
        if(migration!=null)drainMigrationDestCaptures(migration);
        if(retirement!=null)drainRetirementCaptures(retirement);
        for(var proof:witness.drain(32))if(proof.result().equals("SYNCED"))acceptOwnerWitness(proof.candidate());
    }
    private void acceptOwnerWitness(FoodEndpointSaveWitness.Candidate candidate){
        dispatchChildProof(candidate);
        if(migration!=null)acceptMigrationProof(candidate);
        if(retirement!=null)acceptRetirementProof(candidate);
        if(residentDeath!=null)acceptResidentDeathProof(candidate);
        if(job!=null){
            if(candidate.watchId().equals(job.sourceWatch))job.sourceSaved=true;
            if(candidate.watchId().equals(job.targetWatch)){job.targetSaved=true;if(job.state.equals("WAIT_BASELINES"))job.targetBaselineEvidence=candidate;}
            if(candidate.watchId().equals(job.birthWatch))job.birthSaved=true;
        }
        if(anchorRecovery!=null&&candidate.watchId().equals(anchorRecovery.watch)){anchorRecovery.saved=true;anchorRecovery.proof=candidate;}
        if(birthRecovery!=null&&candidate.watchId().equals(birthRecovery.watch))birthRecovery.saved=true;
        for(var cleanup:cleanups.values())if(candidate.watchId().equals(cleanup.watch))cleanup.saved=true;
        if(routeBinding!=null&&candidate.watchId().equals(routeBinding.watch)){
            routeBinding.saved=true;
            var bindingProof=new LinkedHashMap<String,Object>(Map.of("watchId",candidate.watchId(),"ownerSession",candidate.ownerSession(),
                    "route",candidate.target().route(),"snapshotDigest",candidate.actualSnapshot().digest(),"submittedDigest",candidate.submitted().snapshotDigest(),
                    "receipt",candidate.written().receipt(),"imageHash",routeBinding.image.digest(),"writeEpoch",candidate.writeEpoch(),"syncEpoch",candidate.syncEpoch()));
            bindingProof.put("birth",candidate.written().birth());bindingProof.put("legacyOrigin",routeBinding.head==null?null:routeBinding.head.legacyOrigin());routeBinding.proof=Collections.unmodifiableMap(bindingProof);
        }
    }
    CityFoodSourceScatter sourceScatterOwner(){return sourceScatter;}
    public Object requestScatter(ServerWorld world,BarrelBlockEntity barrel){return sourceScatter.request(world,barrel);}
    public Object scatterStatus(){return sourceScatter.status();}
    public Object scatterCaptureAfter(int ordinal){return sourceScatter.captureAfter(ordinal);}
    public Object scatterSyncProvisional(){return sourceScatter.syncProvisional();}
    private void applyWalAck(){
        var completed=ack.getAndSet(null);if(completed==null)return;
        index=index.acceptForced(completed.frame(),server.getRegistryManager());publishAuthority();
        var next=afterAck;afterAck=null;next.run();
    }
    private void tick() {
        requireThread(server);
        if(stopping)return;
        ticks++;
        String error=ioFailure.get();if(error!=null){fault(error);return;}
        if(!failure.equals("none"))return;
        try {
            var startup=loaded.getAndSet(null);
            if(startup!=null){index=FoodTransactionJournalIndex.replay(new FoodTransactionWal.Loaded(startup.journalId(),List.of()),server.getRegistryManager());replay=startup.frames();}
            if(index==null)return;
            if(replayCursor<replay.size()) {
                for(int limit=0;limit<8&&replayCursor<replay.size();limit++)index=index.acceptForced(replay.get(replayCursor++),server.getRegistryManager());
                return;
            }
            if(phase.equals("LOADING")&&afterAck==null) {
                phase="OPENING";append(FoodTransactionWal.Event.capture(FoodTransactionWal.Kind.OWNER_OPEN,UUID.randomUUID(),null,FoodTransactionJournalIndex.birthOwnerPayload()),()->{
                    // Initial world preparation can save chunks before the first Tick. Do not wait on that Tick inside native startup saves.
                    var persisted=new HashMap<UUID,FoodEndpointSaveWitness.Route>();
                    index.routeHeads().forEach((id,head)->persisted.put(id,head.route()));
                    routes=Map.copyOf(persisted);publishAuthority();
                    sourceScatter.installRecovery();
                    childPickup.installRecovery();
                    childReproof.installRecovery();
                    installPendingMigrationScope();
                    installPendingRetirementScope();
                    installPendingResidentDeathScope();
                    installSourceRegistrationScopes();
                    admission=FoodSaveAdmissionBridge.open(this,server.getSavePath(WorldSavePath.ROOT).toAbsolutePath().normalize(),authorizer(),sourceRegistrationOwnerLifetime);
                    childPickup.openRecovery();
                    childReproof.openRecovery();
                    sourceScatter.openRecovery();
                    phase="READY";authorizationReady.complete(null);
                });return;
            }
            applyWalAck();
            if(!phase.equals("READY"))return;
            if(admission.status().firstFault()!=null){fault("SAVE_ADMISSION_"+admission.status().firstFault().token());return;}
            childReproof.refreshClosedAuthorities();
            // Death owns its route before free recovery or metadata can release its lease.
            if(!recoveryOwnersBusy()&&sourceRegistrations.isEmpty()&&residentDeath==null&&migration==null&&retirement==null&&job==null&&afterAck==null)recoverResidentDeaths();
            // Fault fixtures must stop metadata/unlock work in this same Tick, while actual
            // immutable WAL ACKs and native witnesses continue to be observed below.
            if(!recoveryOwnersBusy()&&residentDeath==null&&migration==null&&retirement==null&&!disposalPaused()&&!routeBindingBusy())recoverAbandonments();
            if(!recoveryOwnersBusy()&&residentDeath==null&&migration==null&&retirement==null&&!disposalPaused()&&!routeBindingBusy())recoverCleanups();
            if(!recoveryOwnersBusy()&&residentDeath==null&&retirement==null&&!disposalPaused())recoverFreeEndpoints();
            if(!recoveryOwnersBusy()&&sourceRegistrations.isEmpty()&&residentDeath==null&&migration==null&&retirement==null&&!disposalPaused()&&job==null&&!routeBindingBusy()&&afterAck==null)recoverTransaction();
            // Enrollment happens before the original native write. Consume its immutable raw
            // mapping before verifying any already-completed witness in this same Tick.
            drainOwnerWitnesses();
            if(job!=null&&!job.deathHandoff)refreshBindings(job);
            if(afterAck!=null)return;
            if(childPickup.active()){childPickup.advance(paused);return;}
            if(childReproof.active()){childReproof.advance(paused);return;}
            if(sourceScatter.active()&&!yieldBootScatterForPriorOwner()){sourceScatter.advance(paused);return;}
            if(!sourceRegistrations.isEmpty()){recoverSourceRegistration();return;}
            if(residentDeath!=null){advanceResidentDeath(paused);return;}
            if(migration!=null){advanceMigration(paused);return;}
            if(retirement!=null){advanceRetirement(paused);return;}
            if(paused)return;
            if(recoverMigration())return;
            if(routeBindingBusy()){advanceRouteBinding();return;}
            if(job==null&&observeLoadedMigration())return;
            if(job==null&&recoverPersistentRoute())return;
            if(job==null&&beginNextRetirement())return;
            if(job==null) {
                // A native save already in flight owns its slot. Passive identity/route waits yield.
                if(birthRecovery!=null&&birthRecovery.watch!=null){recoverStandaloneBirth();return;}
                if(anchorRecovery!=null&&anchorRecovery.watch!=null){recoverStandaloneAnchor();return;}
                boolean birth=nextBirthRecovery;nextBirthRecovery=!birth;
                if(birth)recoverStandaloneBirth();else recoverStandaloneAnchor();
                return;
            }
            step();
        } catch(RuntimeException invalid){fault("OWNER_"+invalid.getClass().getSimpleName()+":"+invalid.getMessage());}
    }
    private void fault(String reason){var error=new IllegalStateException(reason);sourceRegistrationOwnerLifetime.abort(error);failure=reason;phase="CONFLICT";publishAuthority();authorizationReady.completeExceptionally(error);
        sourceRegistrations.values().forEach(scope->scope.abort(error));
        if(residentDeath!=null)abortResidentDeath(residentDeath,error);
        if(retirement!=null){retirement.scope.prepared.completeExceptionally(error);retirement.scope.finished.completeExceptionally(error);}}


    /** HEAD of the real villager callback. It never cancels damage or death. */
    /** The original unforced child candidate has drained its old scope and ACKs.
     * Transfer its exact held target without any unlocked intermediate state. */
    void scatterUnforcedChildDeath(ServerWorld world,VillagerEntity resident,FoodInventoryGuard.Lease held){
        scatterUnforcedChildDeath(world,resident,held,null,null);
    }
    void scatterUnforcedChildDeath(ServerWorld world,VillagerEntity resident,FoodInventoryGuard.Lease held,
            FoodScatterAdmissionScope inheritedScope,FoodScatterSaveEvidence.FenceCut originalCompletedTargetFence){
        requireThread(server);
        if(held==null||!held.covers(resident.getInventory())||index==null||index.childPickupTargetLocked(resident.getUuid())
                ||index.death(resident.getUuid())!=null||index.childPickupDeathForTarget(resident.getUuid())!=null||residentDeath!=null)
            throw new IllegalStateException("unforced-child-death-exclusive-target-required");
        if((inheritedScope==null)!=(originalCompletedTargetFence==null))throw new IllegalStateException("unforced-child-death-fence-handoff-required");
        if(originalCompletedTargetFence!=null){var targetRoute=routes.get(resident.getUuid());
            if(targetRoute==null||!targetRoute.equals(originalCompletedTargetFence.route())
                    ||!admission.status().session().equals(originalCompletedTargetFence.admissionSession())
                    ||inheritedScope.failureCause()!=null)throw new IllegalStateException("unforced-child-death-original-fence-conflict");}
        beginResidentDeath(world,resident,held,inheritedScope,originalCompletedTargetFence);
        captureResidentDeath(world,resident);
    }
    private void beginResidentDeath(ServerWorld world,VillagerEntity resident){beginResidentDeath(world,resident,null);}
    private void beginResidentDeath(ServerWorld world,VillagerEntity resident,FoodInventoryGuard.Lease transferred){
        beginResidentDeath(world,resident,transferred,null,null);
    }
    private void beginResidentDeath(ServerWorld world,VillagerEntity resident,FoodInventoryGuard.Lease transferred,
            FoodScatterAdmissionScope inheritedScope,FoodScatterSaveEvidence.FenceCut originalCompletedTargetFence){
        requireThread(server);UUID id=resident.getUuid();
        if(index==null||index.endpoint(id)==null)return;
        if(index.death(id)!=null)return;
        if(residentDeath!=null){if(residentDeath.endpoint.equals(id)&&residentDeath.original.get()==resident)return;
            throw new IllegalStateException("death-active-capacity");}
        var head=index.routeHead(id);var known=index.endpoint(id);
        boolean transferredDead=transferred!=null;
        if(job!=null&&job.residentId.equals(id)&&job.record!=null){beginActiveResidentDeath(world,resident,head);return;}
        if(world!=server.getOverworld()||!phase.equals("READY")||stopping||admission==null
                ||migration!=null||retirement!=null||job!=null||routeBindingBusy()||index.activeCount()!=0
                ||head==null||known.activeTransaction()!=null
                ||FoodSettledResidentDeathAuthority.resolve(index,known.receipt(),known.image()).isEmpty()
                ||world.getEntity(id)!=resident&&(!transferredDead||world.getEntity(id)!=null)
                ||resident.isRemoved()&&(!transferredDead||resident.getRemovalReason()!=net.minecraft.entity.Entity.RemovalReason.KILLED)
                ||transferredDead&&(!Float.isFinite(resident.getHealth())||resident.getHealth()>0)
                ||resident.getWorld()!=world||resident.hasVehicle()||resident.hasPassengers()
                ||resident.getRootVehicle()!=resident||!state(resident).writable()
                ||!known.receipt().equals(state(resident).receipt())||!routeIdentityMatches(head,state(resident).birth(),known.receipt())
                ||!head.route().equals(routes.get(id))||!head.route().equals(route(world,resident.getBlockPos(),false))
                ||((FoodResidentMigrationAccess)resident).jev$foodMigrationTag()!=null||index.markerRetirementActive(id))
            throw new IllegalStateException("death-settled-current-resident-required");
        var m=index.migration(id);
        if(m!=null&&!index.markerRetired(m.plan().marker()))throw new IllegalStateException("death-marker-retirement-required");
        var image=FoodInventoryImage.capture(resident.getInventory(),world.getRegistryManager());
        if(invalidSnapshotMatch(index.validateSnapshot(known.receipt(),image)))throw new IllegalStateException("death-current-image-conflict");
        FoodSettledResidentDeathAuthority.require(index,known.receipt(),image);
        var operation=UUID.randomUUID();var lease=FoodEndpointQuarantine.lease(server,resident.getInventory());boolean own=lease==null;
        if(transferred!=null){
            if(!transferred.covers(resident.getInventory()))throw new IllegalStateException("unforced-child-death-target-lease-conflict");
            lease=lease==transferred?FoodEndpointQuarantine.transferVerified(server,resident.getInventory(),transferred,owner,operation)
                    :FoodInventoryGuard.transferEndpointLease(transferred,resident.getInventory(),owner,operation);own=true;
        }
        if(own&&transferred==null)lease=FoodInventoryGuard.acquire(owner,operation,resident.getInventory());
        try{
            var r=head.route();final var capturedLease=lease;final boolean capturedOwn=own;
            if(originalCompletedTargetFence!=null){
                // Reuse the exact already-completed native HEAD fence. Enlarging
                // this cut would wait for the old scope's post-HEAD held captures,
                // which must first receive the new forced death authority.
                var scope=new DeathScope(id,r,new AuthorizationView(index,routes,failure),originalCompletedTargetFence.gateCaptureCut());
                var run=new ResidentDeath(id,operation,scope);run.original=new WeakReference<>(resident);
                run.transferredDeadOriginal=resident;run.lease=capturedLease;run.ownLease=capturedOwn;
                run.inheritedChildScope=inheritedScope;run.routeHead=head;run.before=known.receipt();run.image=image;
                run.initialFence=new FoodSaveAdmissionBridge.EpochFence(originalCompletedTargetFence.admissionSession(),
                        originalCompletedTargetFence.workerGeneration(),r.dimension(),r.storageType(),originalCompletedTargetFence.epoch(),
                        originalCompletedTargetFence.submissionSequence(),r.chunkX(),r.chunkZ());
                residentDeath=run;verifiedRoutes.remove(id);publishAuthority();return;
            }
            admission.fenceCaptureCutsAndPublish(List.of(r),cuts->{var cut=cuts.getFirst();
                var scope=new DeathScope(id,r,new AuthorizationView(index,routes,failure),cut.gateCaptureSequence());
                var run=new ResidentDeath(id,operation,scope);run.original=new WeakReference<>(resident);run.lease=capturedLease;run.ownLease=capturedOwn;
                if(transferredDead)run.transferredDeadOriginal=resident;
                run.routeHead=head;run.before=known.receipt();run.image=image;residentDeath=run;verifiedRoutes.remove(id);
                cut.completion().whenComplete((f,e)->run.fenceAck.set(e==null?f:"DEATH_INITIAL_FENCE_FAILED"));publishAuthority();
            });
        }catch(RuntimeException bad){if(own)lease.close();throw bad;}
    }
    private void beginActiveResidentDeath(ServerWorld world,VillagerEntity resident,FoodEndpointRouteHead head){
        var current=job;var barrel=loadedBarrel(world,current.pos);
        if(world!=server.getOverworld()||!phase.equals("READY")||stopping||admission==null||migration!=null||retirement!=null||routeBindingBusy()
                ||current.deathHandoff||barrel==null||world.getEntity(current.residentId)!=resident||resident.isRemoved()||resident.hasVehicle()||resident.hasPassengers()||resident.getRootVehicle()!=resident
                ||!state(resident).writable()||!state(barrel).writable()||state(resident).hasCancellationEvidence()||state(barrel).hasCancellationEvidence()
                ||current.sourceLease==null||current.targetLease==null||!current.sourceLease.covers(barrel)||!current.targetLease.covers(resident.getInventory())
                ||((FoodResidentMigrationAccess)resident).jev$foodMigrationTag()!=null||index.markerRetirementActive(resident.getUuid())||index.migrationActive(resident.getUuid()))throw new IllegalStateException("death-active-original-objects-required");
        checkBirthIdentity(state(resident));checkBirthIdentity(state(barrel));
        var targetRoute=routes.get(resident.getUuid());var sourceRoute=routes.get(current.record.sourceBefore().identity().endpointId());
        if(targetRoute==null||sourceRoute==null||!targetRoute.equals(route(world,resident.getBlockPos(),false))||!sourceRoute.equals(route(world,barrel.getPos(),true)))throw new IllegalStateException("death-active-pinned-route-conflict");
        FoodResidentDeathRouteProvenance provenance=null;
        if(head==null){var c=current.targetBaselineEvidence;if(c!=null&&c.ownerSession().equals(witness.status().session()))
            provenance=new FoodResidentDeathRouteProvenance(state(resident).birth(),null,current.record.targetBefore(),current.record.targetBeforeImage(),targetRoute,deathPositiveProof(c),c.actualSnapshot().bytes());
        }else if(!head.route().equals(targetRoute)||!routeIdentityMatches(head,state(resident).birth(),state(resident).receipt()))throw new IllegalStateException("death-active-bound-identity-conflict");
        var sourceImage=FoodInventoryImage.capture(barrel,world.getRegistryManager());var targetImage=FoodInventoryImage.capture(resident.getInventory(),world.getRegistryManager());
        if(invalidSnapshotMatch(index.validateSnapshot(state(barrel).receipt(),sourceImage))||invalidSnapshotMatch(index.validateSnapshot(state(resident).receipt(),targetImage)))throw new IllegalStateException("death-active-current-image-conflict");
        var operation=UUID.randomUUID();final var originalProvenance=provenance;
        admission.fenceCaptureCutsAndPublish(List.of(sourceRoute,targetRoute),cuts->{
            var sourceCut=cuts.get(0);var targetCut=cuts.get(1);
            var scope=new DeathScope(resident.getUuid(),targetRoute,new AuthorizationView(index,routes,failure),targetCut.gateCaptureSequence());scope.sourceRoute=sourceRoute;
            var run=new ResidentDeath(resident.getUuid(),operation,scope);run.parentJob=current;run.provenance=originalProvenance;run.routeBirth=state(resident).birth();run.routeHead=head;run.before=state(resident).receipt();run.image=targetImage;
            run.original=new WeakReference<>(resident);run.lease=current.targetLease;run.sourceOriginal=new WeakReference<>(barrel);run.sourceLease=current.sourceLease;run.sourceObservedBirth=state(barrel).birth();run.sourceObservedReceipt=state(barrel).receipt();run.sourceObservedImage=sourceImage;run.sourceInitialCut=sourceCut;
            current.deathHandoff=true;paused=false;residentDeath=run;verifiedRoutes.remove(run.endpoint);
            sourceCut.completion().whenComplete((v,e)->run.sourceFenceAck.set(e==null?v:"DEATH_SOURCE_INITIAL_FENCE_FAILED"));
            targetCut.completion().whenComplete((v,e)->run.fenceAck.set(e==null?v:"DEATH_INITIAL_FENCE_FAILED"));publishAuthority();
        });
    }
    private static FoodDeathSaveEvidence.PositiveProof deathPositiveProof(FoodEndpointSaveWitness.Candidate c){return new FoodDeathSaveEvidence.PositiveProof(c.ownerSession(),c.watchId(),c.target().route(),c.actualSnapshot().digest(),c.submitted().snapshotDigest(),c.writeEpoch(),c.syncEpoch());}
    static void validateDeathSourceCapture(OrderedSaveAdmission.Capture capture,FoodActiveResidentDeathContext context){validateDeathSourceCapture(capture,context,null);}
    private static void validateDeathSourceCapture(OrderedSaveAdmission.Capture capture,FoodActiveResidentDeathContext context,FoodTransactionJournalIndex authority){
        validateDeathSourceCapture(capture,context,authority,authority==null?FoodScatterGroupProjection.Scope.EMPTY:FoodScatterChildAuthorityProjection.freeze(authority).registeredScope());
    }
    private static void validateDeathSourceCapture(OrderedSaveAdmission.Capture capture,FoodActiveResidentDeathContext context,FoodTransactionJournalIndex authority,FoodScatterGroupProjection.Scope scope){
        if(context==null||!context.sourceRoute().equals(captureRoute(capture))||capture.kind()==OrderedSaveAdmission.Kind.DELETION)throw new IllegalStateException("death-source-capture-route");
        var projection=captureProjection(capture,scope);var nodes=projection.endpoints().stream().filter(e->e.receipt().identity().endpointId().equals(context.sourceFinalReceipt().identity().endpointId())).toList();
        if(nodes.size()!=1)throw new IllegalStateException("death-source-capture-not-unique");var node=nodes.getFirst();
        boolean completed=authority!=null&&authority.death(context.parent().targetBefore().identity().endpointId())!=null&&authority.death(context.parent().targetBefore().identity().endpointId()).seal()!=null;
        if(completed){var current=authority.endpoint(node.receipt().identity().endpointId());if(current==null||!current.receipt().equals(node.receipt())||invalidSnapshotMatch(authority.validateSnapshot(node.receipt(),node.image())))throw new IllegalStateException("death-source-current-history-conflict");}
        else if(!FoodActiveResidentDeathContext.matches(node.receipt(),node.image(),context.sourceFinalReceipt(),context.sourceFinalImage())
                &&!FoodActiveResidentDeathContext.matches(node.receipt(),node.image(),context.parent().sourceBefore(),context.parent().sourceBeforeImage())
                &&!(context.committed()!=null&&FoodActiveResidentDeathContext.matches(node.receipt(),node.image(),context.committed().source(),context.parent().sourceAfterImage())))throw new IllegalStateException("death-source-capture-full-image-conflict");
        var births=projection.births().stream().filter(b->b.birth().identity().endpointId().equals(context.sourceFinalReceipt().identity().endpointId())).toList();
        if(context.sourceBirth()==null?!births.isEmpty():births.size()!=1||!context.sourceBirth().equals(births.getFirst().birth())||!exactImage(node.image(),births.getFirst().image()))throw new IllegalStateException("death-source-capture-birth-conflict");
    }
    /** Returns true only when this pass owns the single pending WAL append. */
    private boolean advanceDeathSource(ResidentDeath run){
        var c=run.plan.activeParent();var world=server.getOverworld();var barrel=loadedBarrel(world,new BlockPos(c.sourceFinalReceipt().identity().x(),c.sourceFinalReceipt().identity().y(),c.sourceFinalReceipt().identity().z()));
        if(barrel==null||barrel.isRemoved()||barrel.getWorld()!=world){run.lastResult="WAIT_ORIGINAL_SOURCE_LOADED";return false;}
        if(run.sourceOriginal.get()!=barrel){
            var lease=FoodEndpointQuarantine.lease(server,barrel);if(lease==null&&index.death(run.endpoint).seal()!=null&&state(barrel).writable()&&Objects.equals(state(barrel).birth(),c.sourceBirth())&&state(barrel).receipt()!=null&&state(barrel).receipt().identity().equals(c.sourceFinalReceipt().identity())){lease=FoodInventoryGuard.acquire(owner,run.operation,barrel);run.ownSourceLease=true;}if(lease==null||!lease.covers(barrel)){run.lastResult="WAIT_SOURCE_EARLY_LEASE";return false;}
            run.sourceOriginal=new WeakReference<>(barrel);run.sourceLease=lease;run.sourceInstalled=false;
        }
        if(!run.sourceInstalled){
            boolean completed=index.death(run.endpoint).seal()!=null;
            var known=index.endpoint(c.sourceFinalReceipt().identity().endpointId());
            if(completed&&known!=null&&known.activeTransaction()!=null){run.sourceDelegated=true;run.lastResult="SOURCE_OWNED_BY_CURRENT_TRANSACTION";return false;}
            if(!state(barrel).writable()||!Objects.equals(state(barrel).birth(),c.sourceBirth())||!run.sourceLease.covers(barrel))throw new IllegalStateException("death-source-identity-or-lease-conflict");
            var actual=FoodInventoryImage.capture(barrel,world.getRegistryManager());var receipt=state(barrel).receipt();
            if(!completed&&!FoodActiveResidentDeathContext.matches(receipt,actual,c.sourceFinalReceipt(),c.sourceFinalImage())&&!FoodActiveResidentDeathContext.matches(receipt,actual,c.parent().sourceBefore(),c.parent().sourceBeforeImage())&&!(c.committed()!=null&&FoodActiveResidentDeathContext.matches(receipt,actual,c.committed().source(),c.parent().sourceAfterImage())))throw new IllegalStateException("death-source-recovery-image-conflict");
            if(completed){if(known==null||!known.receipt().equals(receipt)||invalidSnapshotMatch(index.validateSnapshot(receipt,actual)))throw new IllegalStateException("death-source-current-history-conflict");run.sourceExpectedReceipt=receipt;run.sourceExpectedImage=actual;}
            else {c.sourceFinalImage().decodeStacks(world.getRegistryManager());FoodInventoryGuard.withEndpointLease(run.sourceLease,barrel,()->{c.sourceFinalImage().restoreExact(barrel,world.getRegistryManager());state(barrel).installDeathSource(c);barrel.markDirty();});run.sourceExpectedReceipt=c.sourceFinalReceipt();run.sourceExpectedImage=c.sourceFinalImage();}
            run.sourceInstalled=true;run.sourceWatch=witness.watchPositive(run.sourceExpectedReceipt,c.sourceRoute());
        }
        OrderedSaveAdmission.Capture capture;while((capture=run.scope.sourceCaptures.poll())!=null){
            run.scope.sourceCount.decrementAndGet();run.scope.sourceBytes.addAndGet(-capture.payload().length);validateDeathSourceCapture(capture,c,index);var p=captureProjection(capture,FoodScatterChildAuthorityProjection.freeze(index).registeredScope());
            if(p.endpoints().stream().anyMatch(e->e.receipt().equals(run.sourceExpectedReceipt)&&exactImage(e.image(),run.sourceExpectedImage)))run.sourceCapture=capture;
        }
        if(run.sourceProof==null||run.sourceCapture==null||!Arrays.equals(run.sourceCapture.payload(),run.sourceProof.actualSnapshot().bytes())){
            if(migrationSaveRequestDue()){FoodEndpointSaveRequests.requestBlockChunk(world,new ChunkPos(barrel.getPos()));witness.requestSync();}return false;
        }
        if(run.sourceCut==null){var r=c.sourceRoute();run.sourceCut=admission.fenceCaptureCut(r.dimension(),r.storageType(),r.chunkX(),r.chunkZ());run.scope.sourceFinalCut=run.sourceCut.gateCaptureSequence();run.sourceCut.completion().whenComplete((v,e)->run.sourceFenceAck.set(e==null?v:"DEATH_SOURCE_FINAL_FENCE_FAILED"));}
        if(run.sourceFence==null){var v=run.sourceFenceAck.getAndSet(null);if(v==null)return false;if(v instanceof String error)throw new IllegalStateException(error);run.sourceFence=(FoodSaveAdmissionBridge.EpochFence)v;}
        if(run.sourceSaved==null){var previous=index.death(run.endpoint).latestSourceSaved();var f=run.sourceFence;
            var saved=new FoodActiveResidentDeathSourceSaved(run.plan.headHash(),run.operation,run.sourceExpectedReceipt,run.sourceExpectedImage,deathPositiveProof(run.sourceProof),new FoodDeathSaveEvidence.FenceProof(f.session(),f.workerGeneration(),c.sourceRoute(),f.epoch(),f.submissionSequence()),run.sourceCut.gateCaptureSequence(),run.sourceProof.actualSnapshot().bytes(),previous==null?run.plan.headHash():previous.headHash(),index.sequence()+1,run.sourceCapture.sequence());
            requireDeathSourceNativeFence(run);append(deathEvent(FoodTransactionWal.Kind.RESIDENT_DEATH_SOURCE_SAVED,run,saved.encode()),()->run.sourceSaved=saved);return true;
        }return false;
    }
    private boolean verifyDeathSourceSave(FoodEndpointSaveWitness.Candidate candidate,FoodEndpointSnapshot.Projection p){
        var run=residentDeath;if(run==null||run.plan==null||run.plan.activeParent()==null||!(candidate.target() instanceof FoodEndpointSaveWitness.Positive target))return false;var c=run.plan.activeParent();
        if(candidate.written()==null||!candidate.written().receipt().equals(run.sourceExpectedReceipt)||!candidate.submitted().originalHeads().contains(run.sourceExpectedReceipt)||!target.expected().equals(run.sourceExpectedReceipt)||!target.route().equals(c.sourceRoute())||!candidate.ownerSession().equals(witness.status().session())||!candidate.actualSnapshot().digest().equals(candidate.submitted().snapshotDigest()))return false;
        var nodes=p.endpoints().stream().filter(e->e.receipt().equals(run.sourceExpectedReceipt)&&exactImage(e.image(),run.sourceExpectedImage)).toList();if(nodes.size()!=1)return false;
        var births=p.births().stream().filter(b->b.birth().identity().endpointId().equals(c.sourceFinalReceipt().identity().endpointId())).toList();return c.sourceBirth()==null?births.isEmpty():births.size()==1&&c.sourceBirth().equals(births.getFirst().birth())&&exactImage(births.getFirst().image(),run.sourceExpectedImage);
    }
    private void requireDeathSourceNativeFence(ResidentDeath run){var c=run.plan.activeParent();var f=run.sourceFence;
        if(run.sourceProof==null||run.sourceCapture==null||run.sourceCut==null||f==null||run.sourceCut.gateCaptureSequence()<run.sourceCapture.sequence()||!f.session().equals(admission.status().session())||!f.workerGeneration().equals(run.sourceCapture.owner().session())||!f.dimension().equals(c.sourceRoute().dimension())||!f.storageType().equals(c.sourceRoute().storageType())||!Objects.equals(f.chunkX(),c.sourceRoute().chunkX())||!Objects.equals(f.chunkZ(),c.sourceRoute().chunkZ())||!run.sourceProof.ownerSession().equals(witness.status().session())||!Arrays.equals(run.sourceCapture.payload(),run.sourceProof.actualSnapshot().bytes()))throw new IllegalStateException("death-source-current-real-fence-required");
    }
    private void requireCurrentDeathSourceEvidence(ResidentDeath run){requireDeathSourceNativeFence(run);var current=index.death(run.endpoint);var c=run.plan.activeParent();var barrel=run.sourceOriginal.get();
        if(current==null||run.sourceSaved==null||current.latestSourceSaved()==null||!current.latestSourceSaved().headHash().equals(run.sourceSaved.headHash())||!run.sourceSaved.positive().snapshotDigest().equals(run.sourceProof.actualSnapshot().digest())||!Arrays.equals(run.sourceSaved.nativeChunk(),run.sourceProof.actualSnapshot().bytes())||barrel==null||barrel.isRemoved()||loadedBarrel(server.getOverworld(),barrel.getPos())!=barrel||run.sourceLease==null||!run.sourceLease.covers(barrel)||!state(barrel).writable()||!Objects.equals(state(barrel).birth(),c.sourceBirth())||!run.sourceExpectedReceipt.equals(state(barrel).receipt())||!run.sourceExpectedImage.matches(barrel,server.getRegistryManager()))throw new IllegalStateException("death-source-current-object-required");
    }
    /** TAIL of the same callback: no historical inventory, loot replay, or material credit. */
    private void captureResidentDeath(ServerWorld world,VillagerEntity resident){
        requireThread(server);var run=residentDeath;
        if(run==null||run.original.get()!=resident||run.captured)return;
        boolean transferred=run.transferredDeadOriginal==resident;
        if(world!=server.getOverworld()||world.getEntity(run.endpoint)!=resident&&(!transferred||world.getEntity(run.endpoint)!=null)
                ||resident.isRemoved()&&(!transferred||resident.getRemovalReason()!=net.minecraft.entity.Entity.RemovalReason.KILLED)
                ||!Float.isFinite(resident.getHealth())||resident.getHealth()>0||!run.lease.covers(resident.getInventory())
                ||!run.before.equals(state(resident).receipt())||!exactImage(run.image,FoodInventoryImage.capture(resident.getInventory(),world.getRegistryManager())))
            throw new IllegalStateException("death-native-callback-not-confirmed");
        var node=new NbtCompound();
        if(transferred&&resident.isRemoved()){
            // 1.21.1 saveSelfNbt excludes KILLED. Read the same held actual
            // VillagerEntity through writeNbt, never an image reconstructed from WAL.
            resident.writeNbt(node);node.putString("id","minecraft:villager");
        }else if(!resident.saveSelfNbt(node))throw new IllegalStateException("death-native-nbt-unavailable");
        FoodResidentRouteIdentity.requireNativeIdentity(run.routeHead!=null?run.routeHead.birth():run.routeBirth,run.routeHead!=null?run.routeHead.legacyOrigin():null,run.before,node);
        run.nativeNbt=FoodResidentDeathPlan.canonicalResidentNbt(node);run.worldTick=world.getTime();
        run.captured=true;run.stage="CAPTURED_BEFORE_PREPARED";
        checkpoint("RESIDENT_DEATH_BEFORE_PREPARED_FORCE");
    }
    /** Return true for a strict death animation; false only for complete native UUID absence. */
    static boolean validateDeathCapture(OrderedSaveAdmission.Capture c,FoodResidentDeathPlan plan){
        return validateDeathCapture(c,plan,FoodScatterGroupProjection.Scope.EMPTY);
    }
    static boolean validateDeathCapture(OrderedSaveAdmission.Capture c,FoodResidentDeathPlan plan,FoodScatterGroupProjection.Scope scope){
        if(!captureRoute(c).equals(plan.route()))throw new IllegalStateException("death-capture-route");
        var p=captureProjection(c,scope);UUID id=plan.rootUuid();
        if(!p.entities().contains(id))return false;
        if(c.kind()==OrderedSaveAdmission.Kind.DELETION)throw new IllegalStateException("death-present-deletion");
        var node=migrationRoot(c,id);
        FoodResidentRouteIdentity.requireNativeIdentity(plan.birth(),plan.legacyOrigin(),plan.before(),node);
        FoodResidentRouteIdentity.requireProjection(plan.birth(),plan.legacyOrigin(),plan.before(),p,plan.currentImage());
        if(node.contains(FoodResidentMigrationMarker.TAG)||!node.contains("Health",5)
                ||!Float.isFinite(node.getFloat("Health"))||node.getFloat("Health")>0)
            throw new IllegalStateException("death-capture-resurrected-or-invalid-health");
        var pos=p.positions().get(id);var route=plan.route();
        if(pos==null||((int)Math.floor(pos.x())>>4)!=route.chunkX()||((int)Math.floor(pos.z())>>4)!=route.chunkZ())
            throw new IllegalStateException("death-animation-moved-route");
        return true;
    }
    private void installPendingResidentDeathScope(){
        for(var death:index.deaths().values())if(death.active()){
            if(residentDeath!=null||migration!=null||retirement!=null)throw new IllegalStateException("death-recovery-active-capacity");
            residentDeath=recoveredResidentDeath(death.plan());publishAuthority();
        }
    }
    private ResidentDeath recoveredResidentDeath(FoodResidentDeathPlan plan){
        UUID id=plan.rootUuid();var scope=new DeathScope(id,plan.route(),null,0);
        var run=new ResidentDeath(id,plan.operationId(),scope);run.plan=plan;run.before=plan.before();run.routeHead=plan.routeHead();
        run.image=plan.currentImage();run.nativeNbt=plan.residentNbt();run.worldTick=plan.worldTick();run.captured=true;run.recovered=true;
        if(plan.activeParent()!=null){var source=index.endpoint(plan.activeParent().sourceFinalReceipt().identity().endpointId());if(source!=null&&source.activeTransaction()!=null&&index.death(id).seal()!=null)run.sourceDelegated=true;else scope.sourceRoute=plan.activeParent().sourceRoute();}
        var pinned=new HashMap<>(routes);pinned.put(id,plan.route());if(plan.activeParent()!=null)pinned.put(plan.activeParent().sourceFinalReceipt().identity().endpointId(),plan.activeParent().sourceRoute());routes=Map.copyOf(pinned);
        run.stage="WAIT_ABSENCE";scope.prepared.complete(new DeathAuthority(new AuthorizationView(index,routes,failure),plan));return run;
    }
    private void recoverResidentDeaths(){
        for(var death:index.deaths().values())if(!verifiedDeaths.contains(death.plan().rootUuid())){
            residentDeath=recoveredResidentDeath(death.plan());publishAuthority();return;
        }
    }
    private void drainDeathCaptures(ResidentDeath run){
        MigrationCapture c;while((c=run.scope.captures.poll())!=null){
            if(c.capture().sequence()>run.scope.finalCut)continue; // its finished callback owns the post-cut permit
            if(run.pending.putIfAbsent(c.capture().sequence(),c)!=null)throw new IllegalStateException("death-duplicate-capture-ordinal");
        }
    }
    private void advanceResidentDeath(boolean pausedNow){
        var run=residentDeath;if(run==null)return;
        if(pausedNow)return;
        if(run.stage.equals("BEFORE_NATIVE_DEATH"))return;
        if(run.stage.equals("CAPTURED_BEFORE_PREPARED")){
            if(run.initialFence==null){var result=run.fenceAck.getAndSet(null);if(result==null)return;
                if(result instanceof String error)throw new IllegalStateException(error);run.initialFence=(FoodSaveAdmissionBridge.EpochFence)result;}
            var destroyed=FoodEndpointReceipt.create(run.before.journalId(),run.before.identity(),Math.addExact(run.before.revision(),1),
                    run.operation,run.parentJob==null?run.before.transactionId():run.parentJob.tx,FoodEndpointReceipt.Phase.DESTROYED,run.before.headHash(),run.image.digest(),index.sequence()+1);
            FoodActiveResidentDeathContext context=null;
            if(run.parentJob!=null){
                if(run.dispositionFailure!=null){run.lastResult=run.dispositionFailure;return;}
                var parent=index.transaction(run.parentJob.tx);if(parent==null)throw new IllegalStateException("death-parent-not-durable");
                if(run.sourceInitialFence==null){var sf=run.sourceFenceAck.getAndSet(null);if(sf==null)return;if(sf instanceof String err)throw new IllegalStateException(err);run.sourceInitialFence=(FoodSaveAdmissionBridge.EpochFence)sf;}
                if(run.routeHead==null&&run.provenance==null){
                    if(run.provenanceFailure!=null){run.lastResult=run.provenanceFailure;return;}
                    if(!run.provenanceRequested){run.provenanceRequested=true;var directory=server.getSavePath(WorldSavePath.ROOT).resolve("entities");var capturedBirth=run.routeBirth;var capturedParent=parent.record();var capturedCommit=parent.committed();legacyReader.thenCompose(reader->FoodResidentDeathNativeProvenance.scan(directory,reader,capturedBirth,capturedParent,capturedCommit)).whenComplete((value,error)->run.provenanceAck.set(error==null?value:"WAIT_ORIGINAL_NATIVE_ROUTE_PROVENANCE:"+error.getMessage()));}
                    var found=run.provenanceAck.getAndSet(null);if(found==null){run.lastResult="WAIT_ORIGINAL_NATIVE_ROUTE_PROVENANCE";return;}if(found instanceof String error){run.provenanceFailure=error;run.lastResult=error;return;}run.provenance=(FoodResidentDeathRouteProvenance)found;
                    if(!run.scope.route.equals(run.provenance.route())){run.provenanceFailure="WAIT_ORIGINAL_NATIVE_ROUTE_CONFLICT";run.lastResult=run.provenanceFailure;run.provenance=null;return;}
                }
                try{context=FoodActiveResidentDeathContext.create(parent.record(),parent.stage(),parent.committed(),run.sourceObservedBirth,run.scope.sourceRoute,run.sourceObservedReceipt,run.sourceObservedImage,run.before,run.image,run.operation,index.sequence()+1,run.provenance);}
                catch(IllegalArgumentException conflict){run.dispositionFailure="WAIT_ACTIVE_PARENT_DISPOSITION_CONFLICT";run.lastResult=run.dispositionFailure;return;}
            }
            run.plan=new FoodResidentDeathPlan(run.routeHead,run.before,destroyed,run.image,run.operation,run.worldTick,index.sequence()+1,run.nativeNbt,context);
            run.stage="FORCING_PREPARED";append(deathEvent(FoodTransactionWal.Kind.RESIDENT_DEATH_PREPARED,run,run.plan.encode()),()->{
                run.stage="WAIT_ABSENCE";run.scope.prepared.complete(new DeathAuthority(new AuthorizationView(index,routes,failure),run.plan));
                publishInheritedChildDeathPolicy(run);
                checkpoint("RESIDENT_DEATH_PREPARED_BEFORE_ABSENCE");});return;
        }
        if(run.plan==null)return;
        if(run.plan.activeParent()!=null&&!run.sourceDelegated&&advanceDeathSource(run))return;
        // Shutdown has no world Ticks. Complete the already-observed death's native removal,
        // without rerunning onDeath/loot, so a pending animation can reach actual absence.
        if(stopping){var original=run.original.get();if(original!=null&&!original.isRemoved()){
            var forced=index.death(run.endpoint);
            if(!run.captured||run.recovered||forced==null||!forced.plan().headHash().equals(run.plan.headHash())
                    ||original.getWorld()!=server.getOverworld()||server.getOverworld().getEntity(run.endpoint)!=original
                    ||!original.getUuid().equals(run.endpoint)||original.hasVehicle()||original.hasPassengers()||original.getRootVehicle()!=original
                    ||!state(original).writable()||state(original).hasCancellationEvidence()
                    ||((FoodResidentMigrationAccess)original).jev$foodMigrationTag()!=null
                    ||!Float.isFinite(original.getHealth())||original.getHealth()>0
                    ||run.lease==null||!run.lease.covers(original.getInventory())||!run.before.equals(state(original).receipt())
                    ||!Objects.equals(run.plan.birth(),state(original).birth())
                    ||!run.scope.route.equals(route(server.getOverworld(),original.getBlockPos(),false))
                    ||!exactImage(run.image,FoodInventoryImage.capture(original.getInventory(),server.getRegistryManager())))
                throw new IllegalStateException("death-shutdown-current-object-conflict");
            validateDeathRemovalSnapshot(run,original);
            original.remove(net.minecraft.entity.Entity.RemovalReason.KILLED);
        }}
        drainDeathCaptures(run);
        if(!run.pending.isEmpty()){
            var pending=run.pending.pollFirstEntry().getValue();var c=pending.capture();
            if(validateDeathCapture(c,run.plan,FoodScatterChildAuthorityProjection.freeze(index).registeredScope()))throw new IllegalStateException("death-manifest-not-absence");
            var recorded=index.death(run.endpoint);if(recorded==null||!recorded.plan().headHash().equals(run.plan.headHash()))throw new IllegalStateException("death-forced-plan-missing");
            var previous=recorded.latestAbsence();
            var manifest=new FoodResidentMigrationSaved.AbsenceManifest(run.scope.route,c.sequence(),c.kind(),c.payload().length,c.digest(),snapshotHash(c.payload()),Set.of(run.endpoint));
            var record=new FoodResidentDeathAbsence(run.plan.headHash(),run.operation,manifest,
                    previous==null?run.plan.headHash():previous.headHash(),index.sequence()+1);
            var current=new DeathAbsenceCapture(record,pending);run.stage="FORCING_ABSENCE";
            append(deathEvent(FoodTransactionWal.Kind.RESIDENT_DEATH_ABSENCE,run,record.encode()),()->{
                current.watch=witness.watchNegative(new FoodEndpointSaveWitness.Negative(run.plan.destroyed(),run.scope.route,run.operation,
                        record.requiredWalSequence(),record.manifest().snapshotDigest()));
                run.watched.put(current.watch,current);run.latest=current;
                pending.permit().complete(OrderedSaveAdmission.Permit.forForced(c,record.requiredWalSequence()));
                admission.syncCapturePrefix(c).whenComplete((v,e)->{if(e!=null)ioFailure.compareAndSet(null,"DEATH_CAPTURE_SYNC_FAILED");});
                run.stage=run.finalCut==null?"WAIT_ABSENCE":"WAIT_FINAL_FENCE";
            });return;
        }
        if(run.stage.equals("WAIT_ABSENCE")){
            if(run.latest==null||run.latest.proof==null){requestDeathSave(run);return;}
            var r=run.scope.route;run.finalCut=admission.fenceCaptureCut(r.dimension(),r.storageType(),r.chunkX(),r.chunkZ());
            run.scope.finalCut=run.finalCut.gateCaptureSequence();run.stage="WAIT_FINAL_FENCE";
            run.finalCut.completion().whenComplete((f,e)->run.fenceAck.set(e==null?f:"DEATH_FINAL_FENCE_FAILED"));
        }
        if(run.stage.equals("WAIT_FINAL_FENCE")){
            var result=run.fenceAck.getAndSet(null);
            if(result!=null){if(result instanceof String error)throw new IllegalStateException(error);run.finalFence=(FoodSaveAdmissionBridge.EpochFence)result;}
            drainDeathCaptures(run);
            if(!run.pending.isEmpty()||run.finalFence==null||run.latest==null||run.latest.proof==null)return;
            run.stage="READY_SEAL";if(checkpoint("RESIDENT_DEATH_ABSENCE_SAVED_BEFORE_SEAL"))return;
        }
        if(run.stage.equals("READY_SEAL")){
            if(run.inheritedChildScope!=null&&run.inheritedChildScope.failureCause()!=null)throw new IllegalStateException("death-inherited-child-admission-failed",run.inheritedChildScope.failureCause());
            if(run.inheritedChildScope!=null&&!run.inheritedChildScope.pendingCaptures().isEmpty())return;
            if(run.plan.activeParent()!=null&&run.sourceSaved==null&&!run.sourceDelegated)return;
            requireCurrentDeathEvidence(run);var recorded=index.death(run.endpoint);
            if(recorded.seal()!=null){finishResidentDeath(run);return;}
            var f=run.finalFence;
            var seal=new FoodResidentDeathSeal(run.plan.headHash(),run.operation,run.latest.record.headHash(),run.latest.proof,
                    new FoodResidentMigrationSeal.FenceProof(f.session(),f.workerGeneration(),run.scope.route,f.epoch(),f.submissionSequence()),index.sequence()+1,
                    run.finalCut.gateCaptureSequence(),run.sourceSaved==null?null:run.sourceSaved.headHash());
            run.stage="FORCING_SEAL";append(deathEvent(FoodTransactionWal.Kind.RESIDENT_DEATH_SEALED,run,seal.encode()),()->{
                run.stage="SEALED_BEFORE_RELEASE";if(!checkpoint("RESIDENT_DEATH_SEALED_BEFORE_RELEASE"))finishResidentDeath(run);
            });return;
        }
        if(run.stage.equals("SEALED_BEFORE_RELEASE"))finishResidentDeath(run);
    }
    private void publishInheritedChildDeathPolicy(ResidentDeath run){publishInheritedChildDeathPolicy(run,true);}
    private void publishInheritedChildDeathPolicy(ResidentDeath run,boolean refresh){
        if(run.inheritedChildScope==null||run.plan==null||index.death(run.endpoint)==null)return;
        var frozen=new AuthorizationView(index,routes,failure);var authority=new DeathAuthority(frozen,run.plan);
        run.inheritedChildScope.publishPolicy(new FoodScatterAdmissionScope.Policy(run.plan.requiredWalSequence(),false,(capture,key,boundary)->{
            if(captureRoute(capture).equals(authority.plan().route()))authorizeDeathOwnerCapture(capture,authority);
            else authorizeFrozenCapture(capture,frozen);
            // Original keys remain unchanged. This drain does not register a
            // death manifest or manufacture a current-boot Negative witness.
            return new FoodScatterAdmissionScope.Decision(FoodScatterAdmissionScope.Mode.FINAL,frozen.index().sequence());
        }));if(refresh)run.inheritedChildScope.refresh();
    }
    private FoodTransactionWal.Event deathEvent(FoodTransactionWal.Kind kind,ResidentDeath run,byte[] payload){
        var event=FoodTransactionWal.Event.capture(kind,run.operation,run.plan.parentTransactionId(),payload);
        index.validateAppend(event,server.getRegistryManager());return event;
    }
    /** Validate the actual full native state again; getters cannot hide rejected raw tags. */
    private void validateDeathRemovalSnapshot(ResidentDeath run,VillagerEntity resident){
        var node=new NbtCompound();if(!resident.saveSelfNbt(node))throw new IllegalStateException("death-removal-native-nbt-unavailable");
        FoodResidentRouteIdentity.requireNativeIdentity(run.plan.birth(),run.plan.legacyOrigin(),run.before,node);
        // Reuse the strict full-image/Health/position/marker/birth-XOR-origin validator,
        // including the real Inventory-to-slot-mirror comparison. This is no new WAL fact.
        new FoodResidentDeathPlan(run.routeHead,run.before,run.plan.destroyed(),run.image,run.operation,run.worldTick,
                run.plan.requiredWalSequence(),FoodResidentDeathPlan.canonicalResidentNbt(node),run.plan.activeParent());
        var rawFood=node.get("jev_city_food_v1");var food=ResidentFoodState.fromNbt(rawFood);
        var observed=run.plan.residentSnapshot().get("jev_city_food_v1");
        // CityFoodService does not advance dead residents. Keep the captured death ledger
        // intact instead of repairing or accepting a silently changed/invalid raw ledger.
        if(rawFood==null||!food.writable()||!run.before.identity().cityId().equals(food.city())||!rawFood.equals(observed))
            throw new IllegalStateException("death-removal-food-ledger-conflict");
    }
    private void requestDeathSave(ResidentDeath run){
        if(migrationSaveRequestDue()){
            // true means scheduled, not persisted. Only an actual capture/Negative advances the stage.
            var world=server.getOverworld();var chunk=new ChunkPos(run.scope.route.chunkX(),run.scope.route.chunkZ());
            var forced=index.death(run.endpoint);
            boolean scheduled=run.recovered&&forced!=null&&forced.seal()!=null
                    ?FoodSealedDeathEmptySave.request(world,index,run.plan,()->FoodEndpointSaveRequests.requestResidentChunk(world,chunk))
                    :FoodEndpointSaveRequests.requestResidentChunk(world,chunk);
            run.lastResult=scheduled?"NATIVE_SAVE_REQUESTED_NOT_PROOF":"WAIT_ORIGINAL_ROUTE_LOADED";witness.requestSync();
        }
    }
    private boolean verifyResidentDeathSave(FoodEndpointSaveWitness.Candidate c,FoodEndpointSnapshot.Projection projection){
        var run=residentDeath;if(run==null||run.plan==null||!(c.target() instanceof FoodEndpointSaveWitness.Negative target))return false;
        var watched=run.watched.get(c.watchId());if(watched==null||!target.expected().equals(run.plan.destroyed())
                ||!target.childOperation().equals(run.operation)||target.childWalSequence()!=watched.record.requiredWalSequence()
                ||!target.route().equals(run.scope.route)||projection.entities().contains(run.endpoint)
                ||!c.ownerSession().equals(witness.status().session())||!c.actualSnapshot().digest().equals(c.submitted().snapshotDigest())
                ||!c.actualSnapshot().digest().equals(watched.record.manifest().snapshotDigest())
                ||!Arrays.equals(c.actualSnapshot().bytes(),watched.capture.capture().payload()))return false;
        var current=index.death(run.endpoint);return current!=null&&current.plan().headHash().equals(run.plan.headHash())
                &&current.absences().stream().anyMatch(a->a.headHash().equals(watched.record.headHash()));
    }
    private void acceptResidentDeathProof(FoodEndpointSaveWitness.Candidate c){
        var run=residentDeath;if(run!=null&&run.sourceWatch!=null&&run.sourceWatch.equals(c.watchId())){run.sourceProof=c;return;}
        var captured=run==null?null:run.watched.get(c.watchId());if(captured!=null)captured.proof=migrationProof(c);
    }
    private void requireCurrentDeathEvidence(ResidentDeath run){
        var current=index.death(run.endpoint);var latest=run.latest;
        if(current==null||!current.plan().headHash().equals(run.plan.headHash())||latest==null||latest.proof==null
                ||current.latestAbsence()==null||!current.latestAbsence().headHash().equals(latest.record.headHash())
                ||run.finalFence==null||run.finalCut==null||run.finalCut.gateCaptureSequence()<latest.record.manifest().captureSequence()
                ||!latest.proof.ownerSession().equals(witness.status().session())
                ||!run.finalFence.session().equals(admission.status().session())
                ||!run.finalFence.workerGeneration().equals(latest.capture.capture().owner().session())
                ||!run.finalFence.dimension().equals(run.scope.route.dimension())||!run.finalFence.storageType().equals(run.scope.route.storageType())
                ||!Objects.equals(run.finalFence.chunkX(),run.scope.route.chunkX())||!Objects.equals(run.finalFence.chunkZ(),run.scope.route.chunkZ())
                ||!latest.proof.snapshotDigest().equals(latest.record.manifest().snapshotDigest())||!run.pending.isEmpty())
            throw new IllegalStateException("death-current-real-proof-and-fence-required");
        if(run.plan.activeParent()!=null&&!run.sourceDelegated)requireCurrentDeathSourceEvidence(run);
        var actor=server.getOverworld().getEntity(run.endpoint);
        if(actor!=null&&!actor.isRemoved())throw new IllegalStateException("death-original-resident-still-present");
    }
    private void finishResidentDeath(ResidentDeath run){
        if(run.inheritedChildScope!=null&&run.inheritedChildScope.failureCause()!=null)throw new IllegalStateException("death-inherited-child-admission-failed",run.inheritedChildScope.failureCause());
        if(run.inheritedChildScope!=null&&!run.inheritedChildScope.pendingCaptures().isEmpty())return;
        requireCurrentDeathEvidence(run);var current=index.death(run.endpoint);
        if(current.seal()==null)throw new IllegalStateException("death-not-sealed");
        for(var watch:run.watched.keySet())witness.unwatch(watch);
        if(run.sourceWatch!=null)witness.unwatch(run.sourceWatch);
        if(run.parentJob!=null){clearWatches(run.parentJob);clearBirthWatch(run.parentJob);if(run.parentJob.lease!=null)run.parentJob.lease.close();results.put(run.parentJob.tx,new Result(run.parentJob.tx,"TERMINATED",0,run.parentJob.provider));job=null;}
        else if(run.ownSourceLease&&run.sourceLease!=null)run.sourceLease.close();
        var source=run.sourceOriginal.get();if(source!=null&&run.sourceInstalled)FoodEndpointQuarantine.releaseVerified(server,source);
        if(run.lease!=null&&run.ownLease)run.lease.close();
        var original=run.original.get();if(original!=null)FoodEndpointQuarantine.releaseVerified(server,original.getInventory());
        verifiedRoutes.remove(run.endpoint);verifiedDeaths.add(run.endpoint);run.stage="SEALED";
        lastResidentDeath=residentDeathStatus(run);residentDeath=null;publishAuthority();
        run.scope.finished.complete(new AuthorizationView(index,routes,failure));
    }
    private static void abortResidentDeath(ResidentDeath run,RuntimeException error){
        if(run.inheritedChildScope!=null)run.inheritedChildScope.abort(error);
        run.scope.prepared.completeExceptionally(error);run.scope.finished.completeExceptionally(error);
        for(var c:run.pending.values())c.permit().completeExceptionally(error);
        MigrationCapture c;while((c=run.scope.captures.poll())!=null)c.permit().completeExceptionally(error);
    }
    private void drainResidentDeathBeforeShutdown(){
        requireThread(server);if(residentDeath==null)return;
        var original=residentDeath;long start=System.nanoTime(),initialTicks=ticks;
        dev.zyzy.jev.JevMinecraft.LOGGER.info("Food resident death shutdown started: operation={} stage={} sequence={}",original.operation,original.stage,index.sequence());
        try{
            server.runTasks(()->{
                long now=System.nanoTime();if(now-start>=MIGRATION_SHUTDOWN_TIMEOUT_NANOS)throw new IllegalStateException("DEATH_SHUTDOWN_TIMEOUT");
                if(!failure.equals("none")||ioFailure.get()!=null||!phase.equals("READY")||admission==null||admission.status().firstFault()!=null)
                    throw new IllegalStateException("DEATH_SHUTDOWN_OWNER_FAULT");
                if(migrationShutdownNextPass!=0&&now-migrationShutdownNextPass<0)return false;
                migrationShutdownNextPass=now+java.util.concurrent.TimeUnit.MILLISECONDS.toNanos(5);
                migrationShutdownSaveDue=migrationShutdownNextSave==0||now-migrationShutdownNextSave>=0;
                if(migrationShutdownSaveDue)migrationShutdownNextSave=now+java.util.concurrent.TimeUnit.MILLISECONDS.toNanos(200);
                applyWalAck();if(residentDeath==null)return true;
                for(var proof:witness.drain(32))if(proof.result().equals("SYNCED"))acceptResidentDeathProof(proof.candidate());
                if(afterAck==null)advanceResidentDeath(false);return residentDeath==null;
            });
            var death=index.death(original.endpoint);
            if(death==null||death.seal()==null||!original.scope.finished.isDone()||original.scope.finished.isCompletedExceptionally()||ticks!=initialTicks)
                throw new IllegalStateException("DEATH_SHUTDOWN_NOT_SEALED");
            dev.zyzy.jev.JevMinecraft.LOGGER.info("Food resident death shutdown sealed: operation={} sequence={} ticksUnchanged=true",original.operation,index.sequence());
        }catch(RuntimeException error){abortResidentDeath(original,error);fault("DEATH_SHUTDOWN_FAILED");throw error;}
        finally{migrationShutdownSaveDue=false;}
    }
    private Map<String,Object> residentDeathStatus(ResidentDeath run){
        var out=new LinkedHashMap<String,Object>();out.put("endpoint",run.endpoint);out.put("operation",run.operation);out.put("stage",run.stage);
        out.put("lastResult",run.lastResult);out.put("recovered",run.recovered);out.put("plan",run.plan);out.put("before",run.before);
        out.put("activeParent",run.plan==null?null:run.plan.activeParent());out.put("parentStage",run.plan==null||run.plan.activeParent()==null?null:index.transaction(run.plan.parentTransactionId()).stage());
        out.put("routeProvenance",run.provenance);out.put("provenanceRequested",run.provenanceRequested);out.put("sourceDelegated",run.sourceDelegated);out.put("sourceExpectedReceipt",run.sourceExpectedReceipt);out.put("sourceExpectedImage",run.sourceExpectedImage==null?null:diagnosticImage(run.sourceExpectedImage));out.put("sourceObservedReceipt",run.sourceObservedReceipt);out.put("sourceObservedImage",run.sourceObservedImage==null?null:diagnosticImage(run.sourceObservedImage));
        out.put("sourceInitialCut",run.sourceInitialCut==null?null:run.sourceInitialCut.gateCaptureSequence());out.put("sourceInitialFence",run.sourceInitialFence);
        out.put("sourceFinalCut",run.sourceCut==null?null:run.sourceCut.gateCaptureSequence());out.put("sourceFinalFence",run.sourceFence);out.put("sourceSaved",run.sourceSaved);out.put("sourcePositive",run.sourceProof==null?null:deathPositiveProof(run.sourceProof));out.put("sourceProofCapture",run.sourceCapture==null?null:captureDiagnostic(run.sourceCapture));out.put("sourceNativeChunkBase64",run.sourceProof==null?null:Base64.getEncoder().encodeToString(run.sourceProof.actualSnapshot().bytes()));
        var source=run.sourceOriginal.get();out.put("sourceLeaseHeld",source!=null&&run.sourceLease!=null&&run.sourceLease.covers(source));
        out.put("destroyed",run.plan==null?null:run.plan.destroyed());out.put("currentImage",run.image==null?null:diagnosticImage(run.image));
        out.put("nativeDeathNbtBase64",run.nativeNbt==null?null:Base64.getEncoder().encodeToString(run.nativeNbt));
        out.put("initialCut",run.scope.initialCut);out.put("initialFence",run.initialFence);out.put("finalCaptureCut",run.finalCut==null?null:run.finalCut.gateCaptureSequence());
        out.put("finalFence",run.finalFence);out.put("absence",run.latest==null?null:run.latest.record);
        out.put("absenceHistory",run.watched.values().stream().map(a->a.record).toList());out.put("proof",run.latest==null?null:run.latest.proof);
        out.put("proofCapture",run.latest==null?null:captureDiagnostic(run.latest.capture.capture()));out.put("heldCaptures",run.scope.retained.get());
        var resident=run.original.get();out.put("leaseHeld",run.lease!=null&&resident!=null&&run.lease.covers(resident.getInventory()));
        out.put("currentActualHealth",resident==null?null:resident.getHealth());out.put("currentActualRemoved",resident==null?null:resident.isRemoved());
        return Collections.unmodifiableMap(out);
    }
    private void observeMigrationMove(ServerWorld world,VillagerEntity resident){
        if(index!=null&&(index.death(resident.getUuid())!=null||index.childPickupDeathForTarget(resident.getUuid())!=null)||residentDeath!=null)return;
        if(world==server.getOverworld()&&phase.equals("READY")&&!stopping&&routeBindingBusy()
                &&!routeBinding.bootstrap&&routeBinding.head!=null&&routeBinding.head.legacyOrigin()!=null
                &&routeBinding.original.get()==resident&&!routeBinding.route.equals(route(world,resident.getBlockPos(),false))
                &&FoodEndpointQuarantine.lease(server,resident.getInventory())==routeBinding.lease){
            // An unforced recheck owns no durable route change. Keep its quarantine lease;
            // retire the old watch and let the actual move enter the strict migration owner.
            if(routeBinding.watch!=null)witness.unwatch(routeBinding.watch);
            routeBinding.stage="SUPERSEDED_BY_PHYSICAL_MIGRATION";
            lastCompletedBinding=Map.of("endpoint",resident.getUuid(),"stage",routeBinding.stage);
            routeBinding=null;
        }
        requireThread(server);if(world!=server.getOverworld()||index==null||!phase.equals("READY")||stopping||migration!=null||retirement!=null||job!=null||afterAck!=null||routeBindingBusy())return;
        var head=index.routeHead(resident.getUuid());if(head==null||head.route().equals(route(world,resident.getBlockPos(),false)))return;
        boolean verified=verifiedRoutes.get(resident.getUuid())!=null&&verifiedRoutes.get(resident.getUuid()).get()==resident;
        // A legacy origin was forced before native deserialization. An early physical move
        // may migrate that authority while its real loaded inventory is still quarantined;
        // it does not release assets or invent this boot's positive-save proof.
        var quarantine=FoodEndpointQuarantine.lease(server,resident.getInventory());
        if(!verified&&(head.legacyOrigin()==null||quarantine==null||!quarantine.covers(resident.getInventory())))return;
        if(!resident.isAlive()||resident.hasVehicle()||resident.hasPassengers()||resident.getRootVehicle()!=resident)return;
        var known=index.endpoint(resident.getUuid());if(known==null||known.activeTransaction()!=null||!known.historical()
                ||!routeIdentityMatches(head,state(resident).birth(),state(resident).receipt())||!known.receipt().equals(state(resident).receipt())
                ||!state(resident).writable()||invalidSnapshotMatch(index.validateSnapshot(known.receipt(),FoodInventoryImage.capture(resident.getInventory(),world.getRegistryManager()))))return;
        var to=route(world,resident.getBlockPos(),false);if(!to.dimension().equals(head.route().dimension()))return;
        var op=UUID.randomUUID();boolean ownLease=quarantine==null;
        var lease=ownLease?FoodInventoryGuard.acquire(owner,op,resident.getInventory()):quarantine;
        try{
            var n=new NbtCompound();if(!resident.saveSelfNbt(n))throw new IllegalStateException("migration-native-serialization");
            var scope=new MigrationScope(resident.getUuid(),head.route(),to,FoodScatterChildAuthorityProjection.freeze(index).registeredScope());var run=new MigrationRun(resident.getUuid(),op,scope);
            run.original=new WeakReference<>(resident);run.lease=lease;
            // Sequence is assigned after the fence; this provisional capture owns no WAL authority.
            run.plan=new FoodResidentMigrationPlan(head,head.birth(),known.receipt(),FoodInventoryImage.capture(resident.getInventory(),world.getRegistryManager()),
                    resident.getUuid(),head.route(),to,head.epoch()+1,op,index.sequence()+1,FoodResidentMigrationPlan.canonicalResidentNbt(n),head.legacyOrigin());
            // Cut before publishing this run's hold: its own later absence cannot enter the initial fence.
            var initialCut=admission.fenceCaptureCut(head.route().dimension(),head.route().storageType(),head.route().chunkX(),head.route().chunkZ());
            migration=run;publishAuthority();
            initialCut.completion().whenComplete((f,e)->run.fenceAck.set(e==null?f:"MIGRATION_SOURCE_FENCE_FAILED"));
        }catch(RuntimeException invalid){
            // Movement callbacks must never throw protocol/serialization failures into vanilla AI.
            // Retain fail-closed admission rather than granting an unjournalled route change.
            if(ownLease)lease.close();fault("MIGRATION_PREPARATION_REJECTED");
            lastMigration=Map.of("endpoint",resident.getUuid(),"operation",op,"stage","REJECTED","lastResult","MIGRATION_PREPARATION_REJECTED");
        }
    }
    private boolean observeLoadedMigration(){
        if(job!=null||migration!=null)return false;
        for(var entry:new ArrayList<>(verifiedRoutes.entrySet())){var resident=entry.getValue().get();if(resident!=null){observeMigrationMove(server.getOverworld(),resident);if(migration!=null)return true;}}
        for(var head:index.routeHeads().values())if(head.legacyOrigin()!=null&&server.getOverworld().getEntity(head.rootUuid()) instanceof VillagerEntity resident){
            observeMigrationMove(server.getOverworld(),resident);if(migration!=null)return true;
        }
        return false;
    }
    /** Install pending scope before the first native save is admitted in this boot. */
    private void installPendingMigrationScope(){
        for(var entry:index.migrations().entrySet())if(entry.getValue().stage()!=FoodTransactionJournalIndex.MigrationStage.SEALED){
            if(migration!=null)throw new IllegalStateException("migration-active-capacity");var pending=entry.getValue();var p=pending.plan();
            var run=new MigrationRun(entry.getKey(),p.operationId(),new MigrationScope(entry.getKey(),p.from(),p.to(),FoodScatterChildAuthorityProjection.freeze(index).registeredScope()));
            run.plan=p;run.saved=pending.saved();run.recovered=true;run.stage="WAIT_RECOVERY_IDENTITY";migration=run;
            run.scope.prepared.complete(new MigrationAuthority(new AuthorizationView(index,routes,failure),p));publishAuthority();
        }
    }
    private boolean recoverMigration(){
        if(migration!=null)return true;
        for(var m:index.migrations().values())if(m.stage()!=FoodTransactionJournalIndex.MigrationStage.SEALED){installPendingMigrationScope();return true;}return false;
    }
    private boolean migrationCurrent(MigrationRun run){
        var resident=run.original.get();return resident!=null&&resident.isAlive()&&!resident.isRemoved()&&resident.getWorld()==server.getOverworld()
                &&server.getOverworld().getEntity(run.endpoint)==resident&&!resident.hasVehicle()&&!resident.hasPassengers()&&resident.getRootVehicle()==resident
                &&run.lease!=null&&run.lease.covers(resident.getInventory())&&routeIdentityMatches(run.plan.source(),state(resident).birth(),state(resident).receipt())
                &&run.plan.receipt().equals(state(resident).receipt())&&run.plan.to().equals(route(server.getOverworld(),resident.getBlockPos(),false))
                &&exactImage(run.plan.image(),FoodInventoryImage.capture(resident.getInventory(),server.getRegistryManager()));
    }
    private void advanceMigration(boolean pausedNow){
        var run=migration;if(run==null)return;
        if(run.stage.equals("WAIT_RECOVERY_IDENTITY")){
            var resident=server.getOverworld().getEntity(run.endpoint) instanceof VillagerEntity v?v:null;
            if(resident==null){run.lastResult="WAIT_IDENTITY";return;}
            var lease=run.original.get()==resident?run.lease:null;
            if(lease==null){lease=FoodEndpointQuarantine.lease(server,resident.getInventory());if(lease==null)lease=FoodInventoryGuard.acquire(owner,run.operation,resident.getInventory());}
            run.original=new WeakReference<>(resident);run.lease=lease;
            if(!migrationCurrent(run)){run.lastResult="WAIT_IDENTITY_IMAGE";return;}
            run.stage="INSTALL_MARKER";
        }
        if(!migrationCurrent(run)){run.lastResult="WAIT_CURRENT_OBJECT_IMAGE_ROUTE";return;}
        if(run.stage.equals("WAIT_SOURCE_FENCE")){
            var result=run.fenceAck.getAndSet(null);if(result==null)return;if(result instanceof String error)throw new IllegalStateException(error);
            run.sourceFence=(FoodSaveAdmissionBridge.EpochFence)result;
            var p=run.plan;run.plan=new FoodResidentMigrationPlan(p.source(),p.birth(),p.receipt(),p.image(),p.rootUuid(),p.from(),p.to(),p.epoch(),p.operationId(),index.sequence()+1,p.residentNbt(),p.legacyOrigin());
            run.stage="FORCING_PREPARED";append(FoodTransactionWal.Event.capture(FoodTransactionWal.Kind.MIGRATION_PREPARED,run.operation,null,run.plan.encode()),()->{
                run.stage="INSTALL_MARKER";run.scope.prepared.complete(new MigrationAuthority(new AuthorizationView(index,routes,failure),run.plan));
                checkpoint("MIGRATION_PREPARED_AFTER_FORCE");});return;
        }
        if(pausedNow)return;
        if((run.stage.equals("WAIT_SOURCE_PROOF")||run.stage.equals("WAIT_FINAL_FENCE"))&&run.saved!=null)releaseMigrationSourceCapture(run);
        if(run.stage.equals("WAIT_SEALED_RECHECK")){finishMigration(run);return;}
        if(run.stage.equals("INSTALL_MARKER")){
            if(index.migration(run.endpoint)==null||!index.migration(run.endpoint).plan().headHash().equals(run.plan.headHash()))throw new IllegalStateException("migration-forced-plan-missing");
            var resident=run.original.get();FoodInventoryGuard.withEndpointLease(run.lease,resident.getInventory(),()->{
                ((FoodResidentMigrationAccess)resident).jev$foodMigrationTag(run.plan.marker().toNbt());resident.getInventory().markDirty();});
            run.destinationWatch=witness.watchMigrationPositive(new FoodEndpointSaveWitness.MigrationPositive(run.plan.birth(),run.plan.receipt(),run.plan.to(),
                    run.endpoint,run.operation,run.plan.epoch(),run.plan.headHash(),run.plan.legacyOrigin()));run.stage="WAIT_DESTINATION";
        }
        drainMigrationDestCaptures(run);
        if(run.stage.equals("WAIT_DESTINATION")){
            if(run.destinationProof==null){if(migrationSaveRequestDue())run.queued=FoodEndpointSaveRequests.requestResidentChunk(server.getOverworld(),new ChunkPos(run.plan.to().chunkX(),run.plan.to().chunkZ()));return;}
            if(run.currentCapture==null){run.currentCapture=run.scope.source.poll();if(run.currentCapture==null){run.lastResult="WAIT_NEGATIVE_CAPTURE";
                if(migrationSaveRequestDue())FoodEndpointSaveRequests.requestResidentChunk(server.getOverworld(),new ChunkPos(run.plan.from().chunkX(),run.plan.from().chunkZ()));return;}}
            forceMigrationManifest(run);return;
        }
        if(run.stage.equals("WAIT_SOURCE_PROOF")){
            if(run.absenceProof==null)return;
            if(run.currentCapture!=null){run.proofSource=run.currentCapture.capture();run.currentCapture=null;}
            run.cut=admission.fenceCaptureCut(run.plan.from().dimension(),run.plan.from().storageType(),run.plan.from().chunkX(),run.plan.from().chunkZ());
            run.scope.cut=run.cut.gateCaptureSequence();run.stage="WAIT_FINAL_FENCE";
            run.cut.completion().whenComplete((f,e)->run.fenceAck.set(e==null?f:"MIGRATION_FINAL_FENCE_FAILED"));
        }
        if(run.stage.equals("WAIT_FINAL_FENCE")){
            if(run.currentCapture!=null){if(run.absenceProof==null)return;run.proofSource=run.currentCapture.capture();run.currentCapture=null;}
            var next=run.scope.source.peek();if(next!=null&&next.capture().sequence()<=run.scope.cut){run.currentCapture=run.scope.source.poll();forceMigrationManifest(run);return;}
            var result=run.fenceAck.getAndSet(null);if(result==null)return;if(result instanceof String error)throw new IllegalStateException(error);
            run.finalFence=(FoodSaveAdmissionBridge.EpochFence)result;
            run.stage="READY_SEAL";if(checkpoint("MIGRATION_BOTH_PROOFS_BEFORE_SEALED"))return;
        }
        if(run.stage.equals("READY_SEAL")){
            if(run.destinationProof==null||run.absenceProof==null||run.saved==null||run.finalFence==null)throw new IllegalStateException("migration-seal-proof-missing");
            var head=new FoodEndpointRouteHead(run.plan.birth(),run.plan.receipt(),run.plan.image(),run.endpoint,run.plan.to(),run.plan.epoch(),run.operation,index.sequence()+1,run.plan.legacyOrigin());
            var f=run.finalFence;var seal=new FoodResidentMigrationSeal(run.saved.headHash(),run.operation,run.destinationProof,run.absenceProof,
                    new FoodResidentMigrationSeal.FenceProof(f.session(),f.workerGeneration(),run.plan.from(),f.epoch(),f.submissionSequence()),head,index.sequence()+1);
            run.stage="FORCING_SEAL";append(FoodTransactionWal.Event.capture(FoodTransactionWal.Kind.MIGRATION_SEALED,run.operation,null,seal.encode()),()->finishMigration(run));
        }
    }
    private boolean migrationSaveRequestDue(){return stopping?migrationShutdownSaveDue:ticks%10==0;}
    private boolean ordinarySaveRequestDue(){return stopping?migrationShutdownSaveDue:ticks%20==0;}
    private void drainMigrationDestCaptures(MigrationRun run){
        enrollMigrationDestCaptures(run,capture->admission.syncCapturePrefix(capture)
                .whenComplete((v,e)->{if(e!=null)ioFailure.compareAndSet(null,"MIGRATION_DEST_SYNC_FAILED");}));
    }
    /** Server-thread consumption. Enrollment precedes permit completion and native submission. */
    private static void enrollMigrationDestCaptures(MigrationRun run,java.util.function.Consumer<OrderedSaveAdmission.Capture> sync){
        OrderedSaveAdmission.Capture capture;while((capture=run.scope.destination.poll())!=null){
            run.scope.destinationCount.decrementAndGet();run.scope.destinationBytes.addAndGet(-capture.payload().length);
            if(run.destinationCaptures.size()>=MIGRATION_CAPTURE_LIMIT)run.destinationCaptures.remove(run.destinationCaptures.keySet().iterator().next());
            run.destinationCaptures.put(snapshotHash(capture.payload()),capture);
            sync.accept(capture);
        }
    }
    private void forceMigrationManifest(MigrationRun run){
        var capture=run.currentCapture.capture();var overridden=new HashMap<>(routes);overridden.remove(run.endpoint);
        authorizeFrozenChangingCapture(capture,new AuthorizationView(index,Map.copyOf(overridden),failure),new FoodScatterChildAuthorityProjection.ChangingTarget(FoodScatterChildAuthorityProjection.ChangingOwnerKind.MIGRATION,run.endpoint,run.operation),0);
        var manifest=new FoodResidentMigrationSaved.AbsenceManifest(run.plan.from(),capture.sequence(),capture.kind(),capture.payload().length,capture.digest(),snapshotHash(capture.payload()),Set.of(run.endpoint));
        var saved=new FoodResidentMigrationSaved(run.plan.headHash(),run.operation,run.destinationProof,manifest,index.sequence()+1,
                run.saved==null?FoodEndpointReceipt.ZERO_HASH:run.saved.headHash());
        run.stage="FORCING_DEST_SAVED";append(FoodTransactionWal.Event.capture(FoodTransactionWal.Kind.MIGRATION_DEST_SAVED,run.operation,null,saved.encode()),()->{
            run.saved=saved;run.absenceProof=null;if(run.sourceWatch!=null)witness.unwatch(run.sourceWatch);
            run.sourceWatch=witness.watchMigrationNegative(new FoodEndpointSaveWitness.MigrationNegative(run.plan.birth(),run.plan.from(),run.endpoint,run.operation,run.plan.epoch(),run.plan.headHash(),
                    saved.requiredWalSequence(),capture.kind(),capture.digest(),manifest.snapshotDigest(),run.plan.legacyOrigin()));
            run.stage=run.cut==null?"WAIT_SOURCE_PROOF":"WAIT_FINAL_FENCE";
            if(checkpoint("MIGRATION_DEST_SAVED_BEFORE_SOURCE"))return;
            releaseMigrationSourceCapture(run);
        });
    }
    private void releaseMigrationSourceCapture(MigrationRun run){
        if(run.currentCapture==null||run.currentCapture.permit().isDone())return;
        run.currentCapture.permit().complete(OrderedSaveAdmission.Permit.forForced(run.currentCapture.capture(),run.saved.requiredWalSequence()));
        admission.syncCapturePrefix(run.currentCapture.capture()).whenComplete((v,e)->{if(e!=null)ioFailure.compareAndSet(null,"MIGRATION_SOURCE_SYNC_FAILED");});
    }
    private boolean verifyMigrationSave(FoodEndpointSaveWitness.Candidate c,FoodEndpointSnapshot.Projection p){
        var run=migration;if(run==null||run.plan==null)return false;
        if(!migrationCurrent(run)){rejectMigrationProof(run,c,"CURRENT_OBJECT_IMAGE_ROUTE");return false;}
        if(!c.actualSnapshot().digest().equals(c.submitted().snapshotDigest())){rejectMigrationProof(run,c,"ACTUAL_SUBMITTED_DIGEST");return false;}
        if(c.target() instanceof FoodEndpointSaveWitness.MigrationPositive){
            // A candidate can arrive after this Tick's first empty poll. Its native submission
            // happens after destination.add and permit completion, so this second nonblocking
            // drain must observe the corresponding original capture before exact-byte lookup.
            drainMigrationDestCaptures(run);
            boolean mapped=originalMigrationCapture(run.destinationCaptures,c.actualSnapshot().bytes())!=null;
            boolean valid=mapped&&Objects.equals(c.watchId(),run.destinationWatch)&&run.plan.marker().equals(c.written().migration())
                    &&c.submitted().originalMarkers().contains(run.plan.marker())
                    &&c.submitted().originalHeads().contains(run.plan.receipt())&&submittedRouteIdentity(c.submitted(),run.plan.birth(),run.plan.receipt())
                    &&run.plan.to().equals(c.target().route())&&p.endpoints().stream().anyMatch(e->e.receipt().equals(run.plan.receipt())&&exactImage(e.image(),run.plan.image()));
            if(!valid)rejectMigrationProof(run,c,mapped?"POSITIVE_IDENTITY_IMAGE_MARKER":"ORIGINAL_CAPTURE_DIGEST_NOT_MAPPED");
            return valid;
        }
        if(!(c.target() instanceof FoodEndpointSaveWitness.MigrationNegative target)||run.saved==null||!Objects.equals(c.watchId(),run.sourceWatch))return false;
        return target.forcedDestSavedSequence()==run.saved.requiredWalSequence()&&target.admissionDigest().equals(run.saved.absence().admissionDigest())
                &&c.actualSnapshot().digest().equals(run.saved.absence().snapshotDigest())&&!p.entities().contains(run.endpoint)
                &&run.plan.from().equals(c.target().route())&&index.migration(run.endpoint).saved().headHash().equals(run.saved.headHash());
    }
    static OrderedSaveAdmission.Capture originalMigrationCapture(Map<String,OrderedSaveAdmission.Capture> captures,byte[] actual){
        var captured=captures.get(snapshotHash(actual));
        return captured!=null&&Arrays.equals(captured.payload(),actual)?captured:null;
    }
    private static void rejectMigrationProof(MigrationRun run,FoodEndpointSaveWitness.Candidate c,String reason){
        var out=new LinkedHashMap<String,Object>();out.put("reason",reason);out.put("target",c.target() instanceof FoodEndpointSaveWitness.MigrationPositive?"positive":"negative");
        out.put("watch",c.watchId());out.put("actualDigest",c.actualSnapshot().digest());out.put("submittedDigest",c.submitted().snapshotDigest());
        out.put("capturedDigests",List.copyOf(run.destinationCaptures.keySet()));out.put("originalMarker",c.submitted().originalMarkers().contains(run.plan.marker()));
        out.put("writtenMarker",c.written()!=null&&run.plan.marker().equals(c.written().migration()));out.put("writeEpoch",c.writeEpoch());out.put("syncEpoch",c.syncEpoch());
        byte[] raw=c.actualSnapshot().bytes();out.put("byteLength",raw.length);
        if(raw.length<=2*1024*1024)out.put("actualBytesBase64",Base64.getEncoder().encodeToString(raw));
        OrderedSaveAdmission.Capture latest=null;for(var capture:run.destinationCaptures.values())latest=capture;
        // A diagnostic only: latest enrollment is not asserted to be this witness's submission.
        // Keep one bounded original, so offline code can test exact decode/encode causality.
        out.put("latestOriginalCapture",latest!=null&&latest.payload().length<=2*1024*1024?captureDiagnostic(latest):null);
        run.lastProofRejected=Collections.unmodifiableMap(out);
    }
    private static FoodResidentMigrationSaved.SaveProof migrationProof(FoodEndpointSaveWitness.Candidate c){return new FoodResidentMigrationSaved.SaveProof(c.ownerSession(),c.watchId(),c.target().route(),c.actualSnapshot().digest(),c.submitted().snapshotDigest(),c.writeEpoch(),c.syncEpoch());}
    private void acceptMigrationProof(FoodEndpointSaveWitness.Candidate candidate){var run=migration;
        if(Objects.equals(run.destinationWatch,candidate.watchId())){run.destinationProof=migrationProof(candidate);run.proofDestination=originalMigrationCapture(run.destinationCaptures,candidate.actualSnapshot().bytes());}
        if(Objects.equals(run.sourceWatch,candidate.watchId()))run.absenceProof=migrationProof(candidate);
    }
    private void finishMigration(MigrationRun run){
        var recorded=index.migration(run.endpoint);if(recorded==null||recorded.stage()!=FoodTransactionJournalIndex.MigrationStage.SEALED||!migrationCurrent(run)){
            run.stage="WAIT_SEALED_RECHECK";return;}
        if(run.proofDestination==null||run.proofSource==null||!recorded.plan().headHash().equals(run.plan.headHash())
                ||!recorded.saved().headHash().equals(run.saved.headHash()))throw new IllegalStateException("migration-sealed-capture-binding");
        var updated=new HashMap<>(routes);updated.put(run.endpoint,run.plan.to());routes=Map.copyOf(updated);
        run.stage="SEALED";if(run.destinationWatch!=null)witness.unwatch(run.destinationWatch);if(run.sourceWatch!=null)witness.unwatch(run.sourceWatch);
        var resident=run.original.get();run.lease.close();FoodEndpointQuarantine.releaseVerified(server,resident.getInventory());verifiedRoutes.put(run.endpoint,new WeakReference<>(resident));
        lastMigration=migrationStatus(run);migration=null;publishAuthority();run.scope.finished.complete(new AuthorizationView(index,routes,failure));
        MigrationCapture pending;while((pending=run.scope.source.poll())!=null)try{pending.permit().complete(authorizeFrozenCapture(pending.capture(),new AuthorizationView(index,routes,failure)));}
            catch(RuntimeException invalid){pending.permit().completeExceptionally(invalid);}
    }
    private Map<String,Object> migrationStatus(MigrationRun run){var out=new LinkedHashMap<String,Object>();out.put("endpoint",run.endpoint);out.put("operation",run.operation);out.put("stage",run.stage);out.put("lastResult",run.lastResult);
        out.put("planHash",run.plan==null?null:run.plan.headHash());out.put("plan",run.plan);out.put("destinationProof",run.destinationProof);out.put("absenceProof",run.absenceProof);out.put("sourceFence",run.sourceFence);out.put("fence",run.finalFence);
        out.put("queued",run.queued);out.put("saved",run.saved);out.put("heldCaptures",run.scope.retained.get());out.put("preMarkerCaptures",run.scope.preMarkerCaptures);
        out.put("lastProofRejected",run.lastProofRejected);
        out.put("sourceCapture",captureDiagnostic(run.proofSource!=null?run.proofSource:run.currentCapture==null?null:run.currentCapture.capture()));out.put("destinationCapture",captureDiagnostic(run.proofDestination));return Collections.unmodifiableMap(out);
    }
    private static Object captureDiagnostic(OrderedSaveAdmission.Capture c){if(c==null)return null;return Map.of("sequence",c.sequence(),"kind",c.kind(),"admissionDigest",c.digest(),"snapshotDigest",snapshotHash(c.payload()),"byteLength",c.payload().length,"bytesBase64",Base64.getEncoder().encodeToString(c.payload()));}
    static void validateRetirementCapture(OrderedSaveAdmission.Capture c,FoodResidentMarkerRetirementPlan plan,long oldMarkerCut){
        validateRetirementCapture(c,plan,oldMarkerCut,FoodScatterGroupProjection.Scope.EMPTY);
    }
    static void validateRetirementCapture(OrderedSaveAdmission.Capture c,FoodResidentMarkerRetirementPlan plan,long oldMarkerCut,FoodScatterGroupProjection.Scope scope){
        var route=plan.routeHead().route();
        if(!captureRoute(c).equals(route)||c.kind()==OrderedSaveAdmission.Kind.DELETION)throw new IllegalStateException("retirement-route-or-deletion");
        var node=migrationRoot(c,plan.marker().rootUuid());var p=captureProjection(c,scope);
        FoodResidentRouteIdentity.requireNativeIdentity(plan.birth(),plan.legacyOrigin(),plan.receipt(),node);
        FoodResidentRouteIdentity.requireProjection(plan.birth(),plan.legacyOrigin(),plan.receipt(),p,plan.currentImage());
        var pos=p.positions().get(plan.marker().rootUuid());
        if(pos==null||((int)Math.floor(pos.x())>>4)!=route.chunkX()||((int)Math.floor(pos.z())>>4)!=route.chunkZ())throw new IllegalStateException("retirement-position");
        var marker=node.get(FoodResidentMigrationMarker.TAG);
        if(marker!=null&&(!marker.equals(plan.marker().toNbt())||c.sequence()>oldMarkerCut))throw new IllegalStateException("retirement-old-marker-after-cut");
    }
    private void installPendingRetirementScope(){
        for(var r:index.retirements().values())if(r.active()){
            if(retirement!=null||migration!=null)throw new IllegalStateException("retirement-active-capacity");
            retirement=new MarkerRetirement(r.plan());retirement.stage="WAIT_RECOVERY_IDENTITY";
            retirement.scope.prepared.complete(new RetirementAuthority(new AuthorizationView(index,routes,failure),r.plan()));publishAuthority();
        }
    }
    /** Autonomous metadata housekeeping. It makes no purchasing or movement decision. */
    private boolean beginNextRetirement(){
        if(stopping||migration!=null||retirement!=null||afterAck!=null||routeBindingBusy()||index.activeCount()!=0)return false;
        for(var m:index.migrations().values()){
            if(m.stage()!=FoodTransactionJournalIndex.MigrationStage.SEALED||index.markerRetirement(m.plan().operationId())!=null)continue;
            UUID id=m.plan().rootUuid();var ref=verifiedRoutes.get(id);var resident=ref==null?null:ref.get();
            var known=index.endpoint(id);var head=index.routeHead(id);
            if(resident==null||known==null||head==null||!known.historical()||known.activeTransaction()!=null
                    ||server.getOverworld().getEntity(id)!=resident||!m.plan().marker().toNbt().equals(((FoodResidentMigrationAccess)resident).jev$foodMigrationTag()))continue;
            var op=UUID.randomUUID();var image=FoodInventoryImage.capture(resident.getInventory(),server.getRegistryManager());
            if(invalidSnapshotMatch(index.validateSnapshot(known.receipt(),image)))continue;
            var plan=new FoodResidentMarkerRetirementPlan(head,head.birth(),known.receipt(),image,m.plan().marker(),op,index.sequence()+1,head.legacyOrigin());
            var run=new MarkerRetirement(plan);run.original=new WeakReference<>(resident);
            run.lease=FoodInventoryGuard.acquire(owner,op,resident.getInventory());
            if(!retirementCurrent(run,false)){run.lease.close();continue;}
            // Install the cut before this scope starts retaining its own captures.
            var route=head.route();var cut=admission.fenceCaptureCut(route.dimension(),route.storageType(),route.chunkX(),route.chunkZ());
            retirement=run;publishAuthority();cut.completion().whenComplete((f,e)->run.fenceAck.set(e==null?f:"RETIREMENT_INITIAL_FENCE_FAILED"));return true;
        }
        return false;
    }
    private boolean retirementCurrent(MarkerRetirement run,boolean markerless){
        var r=run.original.get();if(r==null||!r.isAlive()||r.isRemoved()||r.getWorld()!=server.getOverworld()
                ||server.getOverworld().getEntity(run.endpoint)!=r||r.hasVehicle()||r.hasPassengers()||r.getRootVehicle()!=r
                ||run.lease==null||!run.lease.covers(r.getInventory())||!state(r).writable()
                ||!routeIdentityMatches(run.plan.routeHead(),state(r).birth(),state(r).receipt())||!run.plan.receipt().equals(state(r).receipt())
                ||!sameRouteHead(run.plan.routeHead(),index.routeHead(run.endpoint))
                ||!run.scope.route.equals(route(server.getOverworld(),r.getBlockPos(),false))
                ||!exactImage(run.plan.currentImage(),FoodInventoryImage.capture(r.getInventory(),server.getRegistryManager())))return false;
        var tag=((FoodResidentMigrationAccess)r).jev$foodMigrationTag();
        return tag==null||!markerless&&run.plan.marker().toNbt().equals(tag);
    }
    private void advanceRetirement(boolean pausedNow){
        var run=retirement;if(run==null)return;
        if(run.stage.equals("WAIT_RECOVERY_IDENTITY")){
            var r=server.getOverworld().getEntity(run.endpoint) instanceof VillagerEntity v?v:null;
            if(r==null){run.lastResult="WAIT_IDENTITY";return;}
            if(run.original.get()!=r||run.lease==null){run.original=new WeakReference<>(r);run.lease=FoodEndpointQuarantine.lease(server,r.getInventory());
                if(run.lease==null)run.lease=FoodInventoryGuard.acquire(owner,run.operation,r.getInventory());}
            if(!retirementCurrent(run,false)){run.lastResult="WAIT_RECOVERY_CURRENT_IDENTITY_IMAGE";return;}
            run.stage="CLEAR_MARKER";
        }
        if(!retirementCurrent(run,false)){run.lastResult="WAIT_CURRENT_OBJECT_ROUTE_LEASE_IMAGE";return;}
        if(run.stage.equals("WAIT_INITIAL_FENCE")){
            var result=run.fenceAck.getAndSet(null);if(result==null)return;if(result instanceof String error)throw new IllegalStateException(error);
            run.initialFence=(FoodSaveAdmissionBridge.EpochFence)result;
            var p=run.plan;run.plan=new FoodResidentMarkerRetirementPlan(p.routeHead(),p.birth(),p.receipt(),p.currentImage(),p.marker(),p.operationId(),index.sequence()+1,p.legacyOrigin());
            run.stage="FORCING_PREPARED";append(FoodTransactionWal.Event.capture(FoodTransactionWal.Kind.MIGRATION_MARKER_RETIRE_PREPARED,run.operation,null,run.plan.encode()),()->{
                run.stage="CLEAR_MARKER";run.scope.prepared.complete(new RetirementAuthority(new AuthorizationView(index,routes,failure),run.plan));
                checkpoint("MARKER_RETIRE_PREPARED_BEFORE_CLEAR");});return;
        }
        if(pausedNow)return;
        if(run.stage.equals("CLEAR_MARKER")){
            var recorded=index.markerRetirement(run.plan.marker().operationId());
            if(recorded==null||!recorded.active()||!recorded.plan().headHash().equals(run.plan.headHash()))throw new IllegalStateException("retirement-forced-intent-missing");
            var r=run.original.get();var route=run.scope.route;
            // Capture registration and this cut use the same native binding monitor. Only
            // already-issued old-marker captures can pass; the owner clears before yielding.
            var cut=admission.fenceCaptureCut(route.dimension(),route.storageType(),route.chunkX(),route.chunkZ());run.scope.oldMarkerCut=cut.gateCaptureSequence();
            FoodInventoryGuard.withEndpointLease(run.lease,r.getInventory(),()->{((FoodResidentMigrationAccess)r).jev$foodMigrationTag(null);r.getInventory().markDirty();});
            run.stage="WAIT_OLD_CAPTURE_FENCE";cut.completion().whenComplete((f,e)->run.fenceAck.set(e==null?f:"RETIREMENT_OLD_CAPTURE_FENCE_FAILED"));return;
        }
        if(!retirementCurrent(run,true)){run.lastResult="WAIT_MARKERLESS_CURRENT";return;}
        drainRetirementCaptures(run);
        if(run.stage.equals("WAIT_OLD_CAPTURE_FENCE")){
            var result=run.fenceAck.getAndSet(null);if(result==null)return;if(result instanceof String error)throw new IllegalStateException(error);
            run.oldFence=(FoodSaveAdmissionBridge.EpochFence)result;run.stage="INSTALL_WATCH";
            if(checkpoint("MARKER_RETIRE_CLEARED_BEFORE_SAVE"))return;
        }
        if(run.stage.equals("INSTALL_WATCH")){
            run.watch=witness.watchRetirementPositive(new FoodEndpointSaveWitness.RetirementPositive(run.plan.birth(),run.plan.receipt(),run.plan.currentImage(),run.scope.route,
                    run.endpoint,run.plan.marker().operationId(),run.plan.headHash(),run.plan.legacyOrigin()));run.stage="WAIT_SAVE";
        }
        if(run.stage.equals("WAIT_SAVE")){
            if(run.proof==null){if(migrationSaveRequestDue()){FoodEndpointSaveRequests.requestResidentChunk(server.getOverworld(),new ChunkPos(run.scope.route.chunkX(),run.scope.route.chunkZ()));witness.requestSync();}return;}
            run.finalCut=admission.fenceCaptureCut(run.scope.route.dimension(),run.scope.route.storageType(),run.scope.route.chunkX(),run.scope.route.chunkZ());
            run.stage="WAIT_FINAL_FENCE";run.finalCut.completion().whenComplete((f,e)->run.fenceAck.set(e==null?f:"RETIREMENT_FINAL_FENCE_FAILED"));
        }
        if(run.stage.equals("WAIT_FINAL_FENCE")){
            var result=run.fenceAck.getAndSet(null);if(result==null)return;if(result instanceof String error)throw new IllegalStateException(error);
            run.finalFence=(FoodSaveAdmissionBridge.EpochFence)result;run.stage="READY_RETIRE";
        }
        if(run.stage.equals("READY_RETIRE")){
            if(run.proof==null||run.proofCapture==null||run.oldFence==null||run.finalFence==null
                    ||!run.proof.ownerSession().equals(witness.status().session())||!run.finalFence.session().equals(admission.status().session()))throw new IllegalStateException("retirement-real-proof-missing");
            var f=run.finalFence;var seal=new FoodResidentMarkerRetirementSeal(run.plan.headHash(),run.operation,run.proof,
                    new FoodResidentMigrationSeal.FenceProof(f.session(),f.workerGeneration(),run.scope.route,f.epoch(),f.submissionSequence()),index.sequence()+1);
            run.stage="FORCING_RETIRED";append(FoodTransactionWal.Event.capture(FoodTransactionWal.Kind.MIGRATION_MARKER_RETIRED,run.operation,null,seal.encode()),()->{
                run.stage="WAIT_RETIRED_RECHECK";if(!checkpoint("MARKER_RETIRED_BEFORE_UNLOCK"))finishRetirement(run);});return;
        }
        if(run.stage.equals("WAIT_RETIRED_RECHECK"))finishRetirement(run);
    }
    private void drainRetirementCaptures(MarkerRetirement run){
        OrderedSaveAdmission.Capture c;while((c=run.scope.captures.poll())!=null){run.scope.count.decrementAndGet();run.scope.bytes.addAndGet(-c.payload().length);
            if(run.captures.size()>=MIGRATION_CAPTURE_LIMIT)run.captures.remove(run.captures.keySet().iterator().next());run.captures.put(snapshotHash(c.payload()),c);
            admission.syncCapturePrefix(c).whenComplete((v,e)->{if(e!=null)ioFailure.compareAndSet(null,"RETIREMENT_CAPTURE_SYNC_FAILED");});}
    }
    private boolean verifyRetirementSave(FoodEndpointSaveWitness.Candidate c,FoodEndpointSnapshot.Projection p){
        var run=retirement;if(run==null||run.watch==null||!run.watch.equals(c.watchId())||!retirementCurrent(run,true)
                ||!(c.target() instanceof FoodEndpointSaveWitness.RetirementPositive target)||!target.retirementPlanHash().equals(run.plan.headHash())
                ||!c.actualSnapshot().digest().equals(c.submitted().snapshotDigest()))return false;
        drainRetirementCaptures(run);var capture=originalMigrationCapture(run.captures,c.actualSnapshot().bytes());if(capture==null)return false;
        validateRetirementCapture(capture,run.plan,run.scope.oldMarkerCut,FoodScatterChildAuthorityProjection.freeze(index).registeredScope());
        return !migrationRoot(capture,run.endpoint).contains(FoodResidentMigrationMarker.TAG)&&c.written()!=null&&c.written().migration()==null
                &&Objects.equals(run.plan.birth(),c.written().birth())&&run.plan.receipt().equals(c.written().receipt())
                &&c.submitted().originalMarkers().stream().noneMatch(m->m.rootUuid().equals(run.endpoint))
                &&p.endpoints().stream().anyMatch(e->e.receipt().equals(run.plan.receipt())&&exactImage(e.image(),run.plan.currentImage()));
    }
    private void acceptRetirementProof(FoodEndpointSaveWitness.Candidate c){
        var run=retirement;if(run.watch!=null&&run.watch.equals(c.watchId())){run.proof=migrationProof(c);run.proofCapture=originalMigrationCapture(run.captures,c.actualSnapshot().bytes());}
    }
    private void finishRetirement(MarkerRetirement run){
        var r=index.markerRetirement(run.plan.marker().operationId());
        if(r==null||r.active()||!r.plan().headHash().equals(run.plan.headHash())||!retirementCurrent(run,true)){
            run.stage="WAIT_RETIRED_RECHECK";run.lastResult="WAIT_RETIRED_CURRENT_PROOF";return;}
        if(run.proofCapture==null||run.finalFence==null)throw new IllegalStateException("retirement-capture-fence-missing");
        run.stage="RETIRED";if(run.watch!=null)witness.unwatch(run.watch);
        var resident=run.original.get();run.lease.close();FoodEndpointQuarantine.releaseVerified(server,resident.getInventory());
        verifiedRoutes.put(run.endpoint,new WeakReference<>(resident));lastRetirement=retirementStatus(run);retirement=null;publishAuthority();
        run.scope.finished.complete(new AuthorizationView(index,routes,failure));
    }
    private Map<String,Object> retirementStatus(MarkerRetirement run){var out=new LinkedHashMap<String,Object>();
        out.put("endpoint",run.endpoint);out.put("operation",run.operation);out.put("stage",run.stage);out.put("lastResult",run.lastResult);out.put("plan",run.plan);
        out.put("proof",run.proof);out.put("initialFence",run.initialFence);out.put("oldFence",run.oldFence);out.put("finalFence",run.finalFence);
        out.put("oldMarkerCut",run.scope.oldMarkerCut);out.put("finalCaptureCut",run.finalCut==null?null:run.finalCut.gateCaptureSequence());out.put("proofCapture",captureDiagnostic(run.proofCapture));
        return Collections.unmodifiableMap(out);}
    /** First route bootstrap only. A saved binding is not a cross-route movement permit. */
    public Object bindRoute(UUID endpoint) {
        requireThread(server);
        if(stopping||assetOwnersBusy()||!phase.equals("READY")||!failure.equals("none")||paused||job!=null||migration!=null||retirement!=null||residentDeath!=null||afterAck!=null
                ||routeBindingBusy()||index.death(endpoint)!=null||index.childPickupDeathForTarget(endpoint)!=null||index.routeHead(endpoint)!=null)throw new IllegalStateException("food-route-binding-busy-or-duplicate");
        var world=server.getOverworld();var resident=world.getEntity(endpoint) instanceof VillagerEntity v?v:null;
        var birth=index.birth(endpoint);var known=index.endpoint(endpoint);
        if(resident==null||birth==null||known==null||birth.birth().requiredWalSequence()<=index.ownerOpenSequence()
                ||index.birthAbandoned(birth.birth())||known.activeTransaction()!=null||!known.historical()
                ||index.sealedFinancialParent(known.receipt()).isEmpty()
                ||!resident.isAlive()||resident.hasVehicle()||resident.hasPassengers()||resident.getRootVehicle()!=resident
                ||!state(resident).writable()||!birth.birth().equals(state(resident).birth())||!known.receipt().equals(state(resident).receipt()))
            throw new IllegalStateException("food-route-binding-fresh-original-sealed-resident-required");
        var actual=route(world,resident.getBlockPos(),false);var origin=birth.birth().identity();
        if(!actual.equals(routes.get(endpoint))||actual.chunkX()!=(origin.x()>>4)||actual.chunkZ()!=(origin.z()>>4))
            throw new IllegalStateException("food-route-binding-origin-not-proven");
        var image=FoodInventoryImage.capture(resident.getInventory(),world.getRegistryManager());
        if(invalidSnapshotMatch(index.validateSnapshot(known.receipt(),image)))throw new IllegalStateException("food-route-binding-image-conflict");
        routeBinding=beginRouteBinding(resident,birth.birth(),known.receipt(),image,actual,UUID.randomUUID(),true);
        return Map.of("endpoint",endpoint,"operation",routeBinding.operation,"stage",routeBinding.stage,
                "registered",false,"inventoryChanged",false,"blocking",false);
    }
    private boolean routeBindingBusy(){return routeBinding!=null&&!routeBinding.stage.equals("BOUND");}
    private RouteBinding beginRouteBinding(VillagerEntity resident,FoodEndpointBirth birth,FoodEndpointReceipt receipt,
                                          FoodInventoryImage image,FoodEndpointSaveWitness.Route route,UUID operation,boolean bootstrap) {
        var lease=FoodEndpointQuarantine.lease(server,resident.getInventory());boolean own=lease==null;
        if(own)lease=FoodInventoryGuard.acquire(owner,operation,resident.getInventory());
        var binding=new RouteBinding(resident,birth,receipt,image,route,operation,lease,own,bootstrap);
        binding.head=index.routeHead(resident.getUuid());
        try {binding.watch=witness.watchPositive(receipt,route);}
        catch(RuntimeException rejected){if(own)lease.close();throw rejected;}
        remember(resident);return binding;
    }
    private boolean routeBindingCurrent(RouteBinding binding) {
        var world=server.getOverworld();var resident=binding.original.get();
        if(resident==null||resident.isRemoved()||!resident.isAlive()||resident.getWorld()!=world
                ||world.getEntity(binding.endpoint)!=resident||resident.hasVehicle()||resident.hasPassengers()
                ||resident.getRootVehicle()!=resident||!binding.lease.covers(resident.getInventory())
                ||!state(resident).writable()||!Objects.equals(binding.birth,state(resident).birth())
                ||!binding.receipt.equals(state(resident).receipt())||!binding.route.equals(route(world,resident.getBlockPos(),false))
                ||!binding.route.equals(routes.get(binding.endpoint)))return false;
        return exactImage(binding.image,FoodInventoryImage.capture(resident.getInventory(),world.getRegistryManager()));
    }
    private void advanceRouteBinding() {
        var binding=routeBinding;
        // Rechecks do not rewind the protocol: a forced head remains an obligation.
        // In particular, a late invalid ACK must never cause a second ROUTE_BOUND.
        if(!routeBindingCurrent(binding)){binding.lastResult="WAIT_CURRENT_OBJECT_ROUTE_LEASE_AND_IMAGE";return;}
        binding.lastResult="CURRENT_VERIFIED";
        if(binding.stage.equals("WAIT_SAVE")) {
            if(!binding.saved){
                if(stopping?migrationShutdownSaveDue:ticks%10==0){
                    FoodEndpointSaveRequests.requestResidentChunk(server.getOverworld(),new ChunkPos(binding.route.chunkX(),binding.route.chunkZ()));
                    witness.requestSync();
                }
                return;
            }
            witness.unwatch(binding.watch);binding.watch=null;binding.stage="WAIT_FENCE";
            admission.fenceEpoch(binding.route.dimension(),binding.route.storageType(),binding.route.chunkX(),binding.route.chunkZ())
                    .whenComplete((fence,error)->binding.fenceAck.set(error==null?fence:"ROUTE_FENCE_FAILED"));
        }
        if(binding.stage.equals("WAIT_FENCE")) {
            var fence=binding.fenceAck.getAndSet(null);if(fence==null)return;
            if(fence instanceof String){binding.stage="FENCE_FAILED";return;}
            binding.fence=fence;binding.stage="FENCED";
        }
        if(binding.stage.equals("FENCED")) {
            if(!binding.bootstrap){finishRouteBinding(binding);return;}
            var head=new FoodEndpointRouteHead(binding.birth,binding.receipt,binding.image,binding.endpoint,binding.route,
                    1,binding.operation,index.sequence()+1);
            binding.stage="FORCING";binding.head=head;
            append(FoodTransactionWal.Event.capture(FoodTransactionWal.Kind.ROUTE_BOUND,binding.operation,null,head.encode()),()->{
                if(!sameRouteHead(head,index.routeHead(binding.endpoint)))throw new IllegalStateException("food-route-binding-force-head-conflict");
                if(!routeBindingCurrent(binding)){binding.stage="WAIT_BOUND_RECHECK";return;}
                finishRouteBinding(binding);
            });return;
        }
        if(binding.stage.equals("WAIT_BOUND_RECHECK"))finishRouteBinding(binding);
    }
    private void finishRouteBinding(RouteBinding binding) {
        if(!binding.saved||binding.fence==null||!routeBindingCurrent(binding)||binding.head==null
                ||!sameRouteHead(binding.head,index.routeHead(binding.endpoint)))
            throw new IllegalStateException("food-route-binding-no-current-proof");
        if(binding.ownLease)binding.lease.close();else FoodEndpointQuarantine.releaseVerified(server,binding.original.get().getInventory());
        binding.stage="BOUND";verifiedRoutes.put(binding.endpoint,binding.original);
    }
    private static boolean sameRouteHead(FoodEndpointRouteHead left,FoodEndpointRouteHead right) {
        return left!=null&&right!=null&&Arrays.equals(left.encode(),right.encode());
    }
    private static boolean routeIdentityMatches(FoodEndpointRouteHead head,FoodEndpointBirth actualBirth,FoodEndpointReceipt receipt){
        if(head==null||!Objects.equals(head.birth(),actualBirth))return false;
        try{FoodResidentRouteIdentity.requireScope(head.birth(),head.legacyOrigin(),receipt);return true;}
        catch(RuntimeException conflict){return false;}
    }
    private static boolean submittedRouteIdentity(FoodEndpointSaveWitness.Submitted submitted,FoodEndpointBirth birth,FoodEndpointReceipt receipt){
        return birth!=null?submitted.originalBirths().contains(birth):submitted.originalBirths().stream()
                .noneMatch(b->b.identity().endpointId().equals(receipt.identity().endpointId()));
    }
    private boolean recoverPersistentRoute() {
        for(var head:index.routeHeads().values()) {
            UUID id=head.rootUuid();
            if(index.death(id)!=null||index.childPickupDeathForTarget(id)!=null)continue;
            var world=server.getOverworld();var resident=world.getEntity(id) instanceof VillagerEntity v?v:null;
            var verified=verifiedRoutes.get(id);
            if(resident!=null&&verified!=null&&verified.get()==resident)continue;
            var known=index.endpoint(id);var birth=index.birth(id);
            if(resident==null||!resident.isAlive()||known==null||known.activeTransaction()!=null||!known.historical()
                    ||!state(resident).writable()||!Objects.equals(head.birth(),birth==null?null:birth.birth())
                    ||!routeIdentityMatches(head,state(resident).birth(),state(resident).receipt())
                    ||!known.receipt().equals(state(resident).receipt())||resident.hasVehicle()||resident.hasPassengers()
                    ||resident.getRootVehicle()!=resident||!head.rootUuid().equals(id)||!head.route().equals(route(world,resident.getBlockPos(),false)))continue;
            var image=FoodInventoryImage.capture(resident.getInventory(),world.getRegistryManager());
            if(invalidSnapshotMatch(index.validateSnapshot(known.receipt(),image)))continue;
            routeBinding=beginRouteBinding(resident,head.birth(),known.receipt(),image,head.route(),head.operationId(),false);
            return true;
        }
        return false;
    }
    private void step() {
        var current=job;if(current.deathHandoff)return;var world=server.getOverworld();
        var resident=world.getEntity(current.residentId) instanceof VillagerEntity entity?entity:null;
        var barrel=loadedBarrel(world,current.pos);
        if(resident==null||barrel==null)return;
        switch(current.state) {
            case "ANCHOR_SOURCE","ANCHOR_TARGET" -> establish(current,world,resident,barrel,current.state.equals("ANCHOR_SOURCE"));
            case "SOURCE_BASELINE_INITIAL_DRAIN" -> {
                if(!sourceBaselineFenceDone(current))return;
                var pending=current.pendingAnchor;
                append(FoodTransactionWal.Event.capture(FoodTransactionWal.Kind.ANCHOR,pending.plan().receipt().operationId(),null,pending.plan().encode()),()->{current.state="INSTALL_SOURCE";checkpoint("ANCHOR_SOURCE_ACK_BEFORE_INSTALL");});
            }
            case "SOURCE_BASELINE_FINAL_DRAIN" -> {
                if(!sourceBaselineFenceDone(current))return;
                current.sourceBaselineFinished=true;publishSourceBaselinePolicy(current,true);
                current.sourcePreflight=null;current.sourceBaselineScope=null;current.pendingAnchor=null;
                current.state="ANCHOR_TARGET";publishAuthority();
            }
            case "TARGET_BASELINE_INITIAL_DRAIN" -> {
                if(!targetBaselineFenceDone(current))return;
                var pending=current.pendingAnchor;
                append(FoodTransactionWal.Event.capture(FoodTransactionWal.Kind.ANCHOR,pending.plan().receipt().operationId(),null,pending.plan().encode()),()->{current.state="INSTALL_TARGET";checkpoint("ANCHOR_TARGET_ACK_BEFORE_INSTALL");});
            }
            case "TARGET_BASELINE_FINAL_DRAIN" -> {
                if(!targetBaselineFenceDone(current))return;
                current.targetBaselineFinished=true;publishTargetBaselinePolicy(current,true);
                current.targetPreflight=null;current.targetBaselineScope=null;current.pendingAnchor=null;
                current.state="WAIT_BASELINES";publishAuthority();
                watch(current,world,resident,barrel,current.sourceBaseline.receipt(),current.targetBaseline.receipt());requestSaves(current,world,resident,barrel);
            }
            case "INSTALL_SOURCE","INSTALL_TARGET" -> installPendingAnchor(current,world,resident,barrel);
            case "INSTALL_BIRTH_SOURCE","INSTALL_BIRTH_TARGET","WAIT_BIRTH_SOURCE_SAVE","WAIT_BIRTH_TARGET_SAVE" -> installPendingBirth(current,world,resident,barrel);
            case "WAIT_BASELINES" -> {
                if(current.sourceWatch==null||current.targetWatch==null){
                    watch(current,world,resident,barrel,current.sourceBaseline.receipt(),current.targetBaseline.receipt());
                    requestSaves(current,world,resident,barrel);
                }
                if(!current.sourceSaved||!current.targetSaved){if(ordinarySaveRequestDue())requestSaves(current,world,resident,barrel);return;}
                if(stopping){finish(current,"CANCELLED",0);return;}
                if(checkpoint("BASELINES_SAVED_BEFORE_PREPARE"))return;
                clearWatches(current);
                current.record=FoodPickupRecord.plan(index.journalId(),current.tx,UUID.randomUUID(),state(barrel).receipt(),state(resident).receipt(),
                        barrel,resident.getInventory(),current.quantity,current.provider,current.generation,world.getRegistryManager()).orElseThrow(()->new IllegalStateException("food-plan-empty"));
                append(FoodTransactionWal.Event.capture(FoodTransactionWal.Kind.PREPARE,current.tx,null,current.record.encode()),()->{current.state="PREPARED";checkpoint("PREPARE_ACK");});
            }
            case "PREPARED" -> {
                checkImage(current.record.sourceBefore(),current.record.sourceBeforeImage(),state(barrel),barrel,world);
                checkImage(current.record.targetBefore(),current.record.targetBeforeImage(),state(resident),resident.getInventory(),world);
                if(current.cancelled||(!current.recovery&&!eligible(current,world,resident,barrel))) {
                    append(FoodTransactionWal.Event.capture(FoodTransactionWal.Kind.ABORT,current.tx,null,FoodTransactionJournalIndex.Transition.abort(current.record).encode()),()->finish(current,"ABORTED",0));return;
                }
                current.marker=FoodTransactionJournalIndex.Transition.applied(current.record,index.sequence()+1);
                append(FoodTransactionWal.Event.capture(FoodTransactionWal.Kind.COMMIT,current.tx,null,current.marker.encode()),()->{current.state="COMMITTED";checkpoint("COMMIT_ACK_BEFORE_APPLY");});
            }
            case "COMMITTED","RECOVER_APPLIED" -> {
                if(!eligibleCommitted(current,world,resident,barrel)){if(stopping)throw new IllegalStateException("FINANCIAL_SHUTDOWN_COMMITTED_WAIT_ELIGIBILITY");return;}
                apply(current,world,resident,barrel,true);
                current.state=current.state.equals("RECOVER_APPLIED")?"RECOVER_TARGET":"APPLY_TARGET";
                checkpoint("TRANSFER_SOURCE_APPLIED_BEFORE_TARGET");return;
            }
            case "APPLY_TARGET","RECOVER_TARGET" -> {
                if(!eligibleCommitted(current,world,resident,barrel)){if(stopping)throw new IllegalStateException("FINANCIAL_SHUTDOWN_COMMITTED_WAIT_ELIGIBILITY");return;}
                apply(current,world,resident,barrel,false);current.state=current.state.equals("RECOVER_TARGET")?"RECOVER_APPLIED_FINISH":"TARGET_APPLIED";
                checkpoint("TRANSFER_TARGET_APPLIED_BEFORE_APPLIED");return;
            }
            case "TARGET_APPLIED","RECOVER_APPLIED_FINISH" -> {
                if(current.state.equals("RECOVER_APPLIED_FINISH")){current.state="APPLIED";return;}
                append(FoodTransactionWal.Event.capture(FoodTransactionWal.Kind.APPLIED,current.tx,null,current.marker.encode()),()->{current.state="APPLIED";checkpoint("APPLIED_BEFORE_SAVE");});
            }
            case "APPLIED" -> {
                watch(current,world,resident,barrel,current.marker.source(),current.marker.target());current.state="WAIT_SAVES";
                requestSaves(current,world,resident,barrel);
            }
            case "WAIT_SAVES" -> {
                if(!current.sourceSaved||!current.targetSaved){if(ordinarySaveRequestDue())requestSaves(current,world,resident,barrel);return;}
                if(checkpoint("BEFORE_SEALED"))return;
                append(FoodTransactionWal.Event.capture(FoodTransactionWal.Kind.SEALED,current.tx,null,current.marker.encode()),()->finish(current,"SEALED",current.record.quantity()));
            }
            default -> { }
        }
    }
    private void establish(Job current,ServerWorld world,VillagerEntity resident,BarrelBlockEntity barrel,boolean source) {
        Object endpoint=source?barrel:resident;Inventory inventory=source?barrel:resident.getInventory();
        var endpointState=state(endpoint);var before=endpointState.receipt();
        if(!endpointState.writable())throw new IllegalStateException("endpoint-malformed");
        var image=FoodInventoryImage.capture(inventory,world.getRegistryManager());
        checkBirthIdentity(endpointState);
        if(before==null) {
            var proof=source?current.sourceBirthProof:current.targetBirthProof;
            if(proof==null){establishBirth(current,world,resident,barrel,source,image);return;}
            if(!proof.birth().equals(endpointState.birth())||!Arrays.equals(proof.image().bytes(),image.bytes()))
                throw new IllegalStateException("birth-proven-image-changed");
        }
        if(before!=null) {
            var known=index.endpoint(before.identity().endpointId());
            if(known==null||!known.receipt().equals(before)||known.activeTransaction()!=null)throw new IllegalStateException("endpoint-not-free-current-head");
            if(!known.historical()) {
                checkImage(before,known.image(),endpointState,inventory,world);
                var baseline=anchorRecord(before,known.image());
                if(source)current.sourceBaseline=baseline;else current.targetBaseline=baseline;
                current.state=source?"ANCHOR_TARGET":"WAIT_BASELINES";
                if(!source){watch(current,world,resident,barrel,state(barrel).receipt(),state(resident).receipt());requestSaves(current,world,resident,barrel);}return;
            }
        }
        var pos=source?barrel.getPos():resident.getBlockPos();
        var identity=before!=null?before.identity():endpointState.birth().identity();
        UUID operation=UUID.randomUUID();
        var next=FoodEndpointReceipt.create(index.journalId(),identity,before==null?0:before.revision()+1,operation,before==null?null:operation,
                before==null?FoodEndpointReceipt.Phase.ANCHOR:FoodEndpointReceipt.Phase.BASELINE,before==null?FoodEndpointReceipt.ZERO_HASH:before.headHash(),image.digest(),index.sequence()+1);
        var pending=new PendingAnchor(source,before,anchorRecord(next,image),
                route(world,source?barrel.getPos():resident.getRootVehicle().getBlockPos(),source),new WeakReference<>(inventory));
        current.pendingAnchor=pending;
        var retainedSource=source&&before!=null?index.scatterForSource(before.identity().endpointId()):null;
        if(retainedSource!=null&&retainedSource.seal()!=null&&retainedSource.reconcile()!=null
                &&retainedSource.seal().materialDisposition()==FoodSourceScatterRecords.MaterialDisposition.RETAIN_SOURCE){
            FoodScatterRetainedSourceAuthority.requireCurrent(index,retainedSource.plan().operationId(),before,image,pending.plan().birth());
            current.sourceBaselineScope=new FoodScatterAdmissionScope(operation,admission.status().session(),Set.of(pending.route()),sourceRegistrationOwnerLifetime);
            current.sourceBaselineFence=CityFoodScatterOwnerEvidence.cut(this,List.of(pending.route()),cuts->{
                current.sourcePreflight=new FoodScatterSourceBaselinePreflight.Snapshot(retainedSource.plan().operationId(),before,pending.plan(),pending.route(),cuts);
                current.sourceBaselineScope.recordInitialCuts(cuts);publishAuthority(false);
            });
            current.sourceBaselineScope.attachInitialFence(current.sourceBaselineFence);publishSourceBaselinePolicy(current,true);
            sourceScatter.refreshClosedAuthorities();current.state="SOURCE_BASELINE_INITIAL_DRAIN";return;
        }
        boolean transferredTarget=!source&&before!=null&&index.childPickups().values().stream().anyMatch(p->p.seal()!=null&&p.plan().targetUuid().equals(current.residentId));
        if(transferredTarget){
            current.targetBaselineScope=new FoodScatterAdmissionScope(operation,admission.status().session(),Set.of(pending.route()),sourceRegistrationOwnerLifetime);
            current.targetBaselineFence=CityFoodScatterOwnerEvidence.cut(this,List.of(pending.route()),cuts->{
                current.targetPreflight=new FoodScatterChildAuthorityProjection.PreflightBaseline(before,pending.plan(),pending.route(),cuts);
                current.targetBaselineScope.recordInitialCuts(cuts);publishAuthority(false);
            });
            current.targetBaselineScope.attachInitialFence(current.targetBaselineFence);publishTargetBaselinePolicy(current,true);
            sourceScatter.refreshClosedAuthorities();current.state="TARGET_BASELINE_INITIAL_DRAIN";return;
        }
        // Force completion advances only the immutable intent. Never mutate a captured old world object.
        append(FoodTransactionWal.Event.capture(FoodTransactionWal.Kind.ANCHOR,operation,null,pending.plan().encode()),()->{
            current.state=source?"INSTALL_SOURCE":"INSTALL_TARGET";
            checkpoint(source?"ANCHOR_SOURCE_ACK_BEFORE_INSTALL":"ANCHOR_TARGET_ACK_BEFORE_INSTALL");
        });
    }
    private FoodEndpointAnchorRecord anchorRecord(FoodEndpointReceipt receipt,FoodInventoryImage image) {
        var registered=index.birth(receipt.identity().endpointId());
        return new FoodEndpointAnchorRecord(receipt,image,registered==null?null:registered.birth());
    }
    private boolean targetBaselineFenceDone(Job current){
        if(current.targetBaselineScope.failureCause()!=null)throw new IllegalStateException("target-baseline-admission-fault");
        if(!current.targetBaselineFence.isDone())return false;
        if(current.targetBaselineFence.isCompletedExceptionally())throw new IllegalStateException("target-baseline-native-fence-failed");
        return true;
    }
    private boolean sourceBaselineFenceDone(Job current){
        if(current.sourceBaselineScope.failureCause()!=null)throw new IllegalStateException("source-baseline-admission-fault");
        if(!current.sourceBaselineFence.isDone())return false;
        if(current.sourceBaselineFence.isCompletedExceptionally())throw new IllegalStateException("source-baseline-native-fence-failed");
        return true;
    }
    private void publishSourceBaselinePolicy(Job current,boolean refresh){
        if(current.sourceBaselineScope==null)return;
        var frozen=new AuthorizationView(index,routes,failure);var latest=FoodScatterChildAuthorityProjection.freeze(index);
        var registered=latest.registeredScope();var transition=current.sourcePreflight;var finished=current.sourceBaselineFinished;long sequence=index.sequence();
        current.sourceBaselineScope.publishPolicy(new FoodScatterAdmissionScope.Policy(0,false,(capture,key,boundary)->{
            if(finished){authorizeFrozenCapture(capture,frozen);return sourceBaselineTrafficDecision(key,boundary,sequence);}
            var actual=captureProjection(capture,registered);var match=transition.validate(frozen.index(),actual,key);
            if(match==FoodScatterSourceBaselinePreflight.Match.WAIT)return FoodScatterAdmissionScope.Decision.waitForProof();
            latest.requireSealedRoute(frozen.index(),captureRoute(capture),actual);
            // Only the exact validated source leg is omitted here. All sibling
            // receipts, births, route markers and terminal children stay strict.
            authorizeFrozenCapture(capture,frozen,null,registered,Set.of(transition.endpointId()));
            return sourceBaselineTrafficDecision(key,boundary,sequence);
        }));if(refresh)current.sourceBaselineScope.refresh();
    }
    private void publishTargetBaselinePolicy(Job current,boolean refresh){
        if(current.targetBaselineScope==null)return;
        var frozen=new AuthorizationView(index,routes,failure);var latest=FoodScatterChildAuthorityProjection.freeze(index);var registered=latest.registeredScope();
        var transition=current.targetPreflight;var held=current.pendingAnchor==null?null:current.pendingAnchor.before();
        var plan=current.pendingAnchor==null?current.targetBaseline:current.pendingAnchor.plan();var finished=current.targetBaselineFinished;long sequence=index.sequence();
        current.targetBaselineScope.publishPolicy(new FoodScatterAdmissionScope.Policy(0,false,(capture,key,boundary)->{
            if(finished){authorizeFrozenCapture(capture,frozen);return targetBaselineTrafficDecision(key,boundary,sequence);}
            var actual=captureProjection(capture,registered);var route=captureRoute(capture);
            boolean forced=frozen.index().endpoint(plan.receipt().identity().endpointId()).receipt().equals(plan.receipt());
            boolean old=actual.endpoints().stream().anyMatch(e->e.receipt().equals(held));
            if(forced&&old&&key.captureSequence()>transition.installCuts().get(route))return FoodScatterAdmissionScope.Decision.waitForProof();
            if(forced)latest.requirePreflightRoute(frozen.index(),route,actual,key,transition);else latest.requireSealedRoute(frozen.index(),route,actual);
            var endpoint=actual.endpoints().stream().filter(e->e.receipt().identity().endpointId().equals(plan.receipt().identity().endpointId())).findFirst().orElseThrow(()->new IllegalStateException("target-baseline-missing"));
            if(!endpoint.receipt().equals(held)&&(!forced||!endpoint.receipt().equals(plan.receipt()))||!exactImage(endpoint.image(),plan.image())||actual.births().stream().noneMatch(b->b.birth().equals(plan.birth())))throw new IllegalStateException("target-baseline-held-native-image");
            authorizeFrozenCapture(capture,frozen,null,registered,Set.of());
            return targetBaselineTrafficDecision(key,boundary,sequence);
        }));if(refresh)current.targetBaselineScope.refresh();
    }
    private static FoodScatterAdmissionScope.Decision sourceBaselineTrafficDecision(FoodScatterSaveEvidence.CaptureKey key,FoodScatterAdmissionScope.Boundary boundary,long sequence){
        if(key.captureSequence()<=boundary.initialCuts().getOrDefault(key.route(),-1L))return new FoodScatterAdmissionScope.Decision(FoodScatterAdmissionScope.Mode.PREFIX,sequence);
        if(!boundary.initialFenceDone())return FoodScatterAdmissionScope.Decision.waitForProof();
        return new FoodScatterAdmissionScope.Decision(FoodScatterAdmissionScope.Mode.BASELINE,sequence);
    }
    private static FoodScatterAdmissionScope.Decision targetBaselineTrafficDecision(FoodScatterSaveEvidence.CaptureKey key,FoodScatterAdmissionScope.Boundary boundary,long sequence){
        if(key.captureSequence()<=boundary.initialCuts().getOrDefault(key.route(),-1L))return new FoodScatterAdmissionScope.Decision(FoodScatterAdmissionScope.Mode.PREFIX,sequence);
        if(!boundary.initialFenceDone())return FoodScatterAdmissionScope.Decision.waitForProof();
        return new FoodScatterAdmissionScope.Decision(FoodScatterAdmissionScope.Mode.QUIET,sequence);
    }
    FoodScatterChildAuthorityProjection.PreflightBaseline scatterTargetPreflight(FoodTransactionJournalIndex frozen){
        var view=publishedAuthority;
        if(view.index()==null||!view.index().headHash().equals(frozen.headHash())||view.index().sequence()!=frozen.sequence())throw new IllegalStateException("target-baseline-stale-policy");
        return view.targetPreflight();
    }
    FoodScatterSourceBaselinePreflight.Snapshot scatterSourcePreflight(){return publishedAuthority.sourcePreflight();}
    FoodScatterSourceBaselinePreflight.Snapshot scatterSourcePreflight(FoodTransactionJournalIndex frozen){
        var view=publishedAuthority;
        if(view.index()==null||!view.index().headHash().equals(frozen.headHash())||view.index().sequence()!=frozen.sequence())throw new IllegalStateException("source-baseline-stale-policy");
        return view.sourcePreflight();
    }
    private void checkBirthIdentity(FoodEndpointState endpoint) {
        var identity=endpoint.identity();if(identity==null)return;
        if(endpoint.cancellation()!=null) {
            if(index.releaseFor(endpoint.cancellation())==null||supersededBirth(index,endpoint.cancellation().birth()))
                throw new IllegalStateException("endpoint-cancellation-not-released-current");
            return;
        }
        var registered=index.birth(identity.endpointId());
        if(!Objects.equals(endpoint.birth(),registered==null?null:registered.birth()))
            throw new IllegalStateException("endpoint-birth-index-conflict");
    }
    private void establishBirth(Job current,ServerWorld world,VillagerEntity resident,BarrelBlockEntity barrel,boolean source,FoodInventoryImage image) {
        Object endpoint=source?barrel:resident;Inventory inventory=source?barrel:resident.getInventory();
        var birth=state(endpoint).birth();var pos=source?barrel.getPos():resident.getBlockPos();
        if(birth==null) {
            String dimension=world.getRegistryKey().getValue().toString();
            boolean managed=source?index.births().values().stream().anyMatch(e->!index.birthReleased(e.birth())&&sameBarrel(e.birth().identity(),pos)&&e.birth().identity().dimension().equals(dimension))
                    ||index.endpoints().values().stream().anyMatch(e->sameBarrel(e.receipt(),pos)&&e.receipt().identity().dimension().equals(dimension))
                    :index.birth(resident.getUuid())!=null&&!index.birthReleased(resident.getUuid())||index.endpoint(resident.getUuid())!=null;
            if(managed)throw new IllegalStateException("birth-missing-known-endpoint");
            var identity=new FoodEndpointReceipt.Identity(source?FoodEndpointReceipt.Kind.BARREL:FoodEndpointReceipt.Kind.RESIDENT,
                    current.city,dimension,source?UUID.randomUUID():resident.getUuid(),UUID.randomUUID(),pos.getX(),pos.getY(),pos.getZ());
            birth=FoodEndpointBirth.create(index.journalId(),identity,UUID.randomUUID(),index.sequence()+1);
            current.pendingBirth=new PendingBirth(source,new FoodEndpointBirthRecord(birth,image),
                    route(world,source?barrel.getPos():resident.getRootVehicle().getBlockPos(),source),new WeakReference<>(inventory));
            var pending=current.pendingBirth;
            append(FoodTransactionWal.Event.capture(FoodTransactionWal.Kind.BIRTH,birth.operationId(),null,pending.plan().encode()),()->{
                current.state=source?"INSTALL_BIRTH_SOURCE":"INSTALL_BIRTH_TARGET";
                checkpoint(source?"BIRTH_SOURCE_ACK_BEFORE_INSTALL":"BIRTH_TARGET_ACK_BEFORE_INSTALL");
            });
        } else {
            var match=index.validateBirthSnapshot(birth,image);
            if(index.endpoint(birth.identity().endpointId())!=null||match==FoodTransactionJournalIndex.SnapshotMatch.UNKNOWN
                    ||match==FoodTransactionJournalIndex.SnapshotMatch.CONFLICT)throw new IllegalStateException("birth-only-registration-conflict");
            current.pendingBirth=new PendingBirth(source,new FoodEndpointBirthRecord(birth,image),
                    route(world,source?barrel.getPos():resident.getRootVehicle().getBlockPos(),source),new WeakReference<>(inventory));
            current.state=source?"INSTALL_BIRTH_SOURCE":"INSTALL_BIRTH_TARGET";
        }
    }
    private void checkForcedBirth(FoodEndpointBirthRecord plan) {
        var registered=index.birth(plan.birth().identity().endpointId());
        if(index.birthAbandoned(plan.birth().identity().endpointId())||registered==null||!registered.birth().equals(plan.birth())||index.endpoint(plan.birth().identity().endpointId())!=null
                ||!index.birthHistorical(plan.birth().identity().endpointId())&&!Arrays.equals(registered.image().bytes(),plan.image().bytes()))
            throw new IllegalStateException("birth-not-current-forced-identity");
    }
    private void clearBirthWatch(Job current) {
        if(current.birthWatch!=null)witness.unwatch(current.birthWatch);
        current.birthWatch=null;current.birthSaved=false;current.birthQueued=false;
    }
    private FoodInventoryGuard.Lease selectedLease(Job current,Inventory inventory,boolean source) {
        var lease=source?current.sourceLease:current.targetLease;
        if(lease==null||!lease.covers(inventory)) {
            lease=FoodEndpointQuarantine.lease(server,inventory);
            if(lease==null||!lease.covers(inventory))throw new IllegalStateException("birth-early-hold-missing");
            if(source){current.sourceLease=lease;current.sourceRebinds++;current.sourceLeaseMatchesLoaded=true;}
            else {current.targetLease=lease;current.targetRebinds++;current.targetLeaseMatchesLoaded=true;}
        }
        return lease;
    }
    private void installPendingBirth(Job current,ServerWorld world,VillagerEntity resident,BarrelBlockEntity barrel) {
        var pending=current.pendingBirth;if(pending==null)throw new IllegalStateException("birth-intent-missing");
        checkForcedBirth(pending.plan());
        Object endpoint=pending.source()?barrel:resident;Inventory inventory=pending.source()?barrel:resident.getInventory();
        if(resident.isRemoved()||barrel.isRemoved()||resident.getWorld()!=world||barrel.getWorld()!=world
                ||world.getEntity(resident.getUuid())!=resident||loadedBarrel(world,barrel.getPos())!=barrel||!state(endpoint).writable())
            throw new IllegalStateException("birth-current-object-conflict");
        var actualRoute=route(world,pending.source()?barrel.getPos():resident.getRootVehicle().getBlockPos(),pending.source());
        var result=FoodBirthInstallPolicy.evaluate(pending.plan(),state(endpoint).birth(),state(endpoint).receipt(),
                FoodInventoryImage.capture(inventory,world.getRegistryManager()),pending.original().get()==inventory,pending.route(),actualRoute);
        current.birthInstallResult=result.name();
        if(result==FoodBirthInstallPolicy.Result.WAIT_IDENTITY)return;
        if(result==FoodBirthInstallPolicy.Result.CONFLICT)throw new IllegalStateException("birth-install-identity-or-image-conflict");
        var lease=selectedLease(current,inventory,pending.source());
        if(current.birthObserved.get()!=inventory){clearBirthWatch(current);current.birthObserved=new WeakReference<>(inventory);}
        if(result==FoodBirthInstallPolicy.Result.READY)FoodInventoryGuard.withEndpointLease(lease,inventory,()->{
            var marker=state(endpoint).cancellation();
            if(marker==null)state(endpoint).applyBirth(pending.plan().birth());
            else {
                var release=index.releaseFor(marker);
                if(release==null||!release.plan().route().equals(actualRoute))throw new IllegalStateException("birth-released-route-unproven");
                state(endpoint).applyBirthAfterRelease(pending.plan().birth(),release);
            }
            inventory.markDirty();
        });
        addRoute(pending.plan().birth().identity().endpointId(),actualRoute);
        if(current.birthWatch==null)current.birthWatch=witness.watchBirthPositive(pending.plan().birth(),actualRoute);
        current.state=pending.source()?"WAIT_BIRTH_SOURCE_SAVE":"WAIT_BIRTH_TARGET_SAVE";
        if(!current.birthSaved) {
            if(!current.birthQueued||ordinarySaveRequestDue()){
                current.birthQueued=pending.source()?FoodEndpointSaveRequests.requestBlockChunk(world,new ChunkPos(barrel.getPos()))
                        :FoodEndpointSaveRequests.requestResidentChunk(world,new ChunkPos(resident.getRootVehicle().getBlockPos()));
                witness.requestSync();
            }
            return;
        }
        if(checkpoint(pending.source()?"BIRTH_SOURCE_SAVED_BEFORE_ANCHOR":"BIRTH_TARGET_SAVED_BEFORE_ANCHOR"))return;
        if(pending.source())current.sourceBirthProof=pending.plan();else current.targetBirthProof=pending.plan();
        clearBirthWatch(current);current.pendingBirth=null;current.state=pending.source()?"ANCHOR_SOURCE":"ANCHOR_TARGET";
    }
    private void checkForcedAnchor(FoodEndpointAnchorRecord plan) {
        var birth=index.birth(plan.receipt().identity().endpointId());
        if(!Objects.equals(plan.birth(),birth==null?null:birth.birth()))throw new IllegalStateException("anchor-forced-birth-conflict");
        var known=index.endpoint(plan.receipt().identity().endpointId());
        if(known==null||known.activeTransaction()!=null||known.historical()
                ||!known.receipt().equals(plan.receipt())
                ||!Arrays.equals(known.image().bytes(),plan.image().bytes()))
            throw new IllegalStateException("anchor-not-current-forced-head");
    }
    private void installPendingAnchor(Job current,ServerWorld world,VillagerEntity resident,BarrelBlockEntity barrel) {
        var pending=current.pendingAnchor;if(pending==null)throw new IllegalStateException("anchor-intent-missing");
        checkForcedAnchor(pending.plan());
        Object endpoint=pending.source()?barrel:resident;
        Inventory inventory=pending.source()?barrel:resident.getInventory();
        if(resident.isRemoved()||barrel.isRemoved()||resident.getWorld()!=world||barrel.getWorld()!=world
                ||world.getEntity(resident.getUuid())!=resident||loadedBarrel(world,barrel.getPos())!=barrel
                ||!state(endpoint).writable())throw new IllegalStateException("anchor-current-object-conflict");
        var actualRoute=route(world,pending.source()?barrel.getPos():resident.getRootVehicle().getBlockPos(),pending.source());
        var boundRoute=routes.get(pending.plan().receipt().identity().endpointId());
        if(boundRoute!=null&&!boundRoute.equals(actualRoute))throw new IllegalStateException("anchor-install-route-conflict");
        var result=FoodAnchorInstallPolicy.evaluate(pending.plan(),pending.before(),state(endpoint).receipt(),
                FoodInventoryImage.capture(inventory,world.getRegistryManager()),pending.original().get()==inventory,pending.route(),actualRoute,
                pending.plan().birth(),state(endpoint).birth());
        current.anchorInstallResult=result.name();
        if(result==FoodAnchorInstallPolicy.Result.WAIT_IDENTITY)return;
        if(result==FoodAnchorInstallPolicy.Result.CONFLICT)throw new IllegalStateException("anchor-install-identity-or-image-conflict");
        var lease=pending.source()?current.sourceLease:current.targetLease;
        if(lease==null||!lease.covers(inventory)) {
            lease=FoodEndpointQuarantine.lease(server,inventory);
            if(lease==null||!lease.covers(inventory))throw new IllegalStateException("anchor-install-early-hold-missing");
            if(pending.source()){current.sourceLease=lease;current.sourceRebinds++;current.sourceLeaseMatchesLoaded=true;}
            else {current.targetLease=lease;current.targetRebinds++;current.targetLeaseMatchesLoaded=true;}
        }
        if(!pending.source()&&current.targetBaselineScope!=null&&!current.targetBaselineInstalled){
            current.targetBaselineFence=CityFoodScatterOwnerEvidence.cut(this,List.of(pending.route()),cuts->{
                current.targetPreflight=new FoodScatterChildAuthorityProjection.PreflightBaseline(pending.before(),pending.plan(),pending.route(),cuts);publishAuthority(false);
            });
        }
        if(pending.source()&&current.sourceBaselineScope!=null&&!current.sourceBaselineInstalled){
            current.sourceBaselineFence=CityFoodScatterOwnerEvidence.cut(this,List.of(pending.route()),cuts->{
                current.sourcePreflight=new FoodScatterSourceBaselinePreflight.Snapshot(current.sourcePreflight.scatterOperation(),pending.before(),pending.plan(),pending.route(),cuts);publishAuthority(false);
            });
        }
        if(result==FoodAnchorInstallPolicy.Result.READY)FoodInventoryGuard.withEndpointLease(lease,inventory,()->{
            state(endpoint).apply(pending.plan().receipt());inventory.markDirty();
        });
        addRoute(pending.plan().receipt().identity().endpointId(),actualRoute);
        if(pending.source())current.sourceBaseline=pending.plan();else current.targetBaseline=pending.plan();
        if(pending.source()&&current.sourceBaselineScope!=null){current.sourceBaselineInstalled=true;current.state="SOURCE_BASELINE_FINAL_DRAIN";publishAuthority();return;}
        if(!pending.source()&&current.targetBaselineScope!=null){current.targetBaselineInstalled=true;current.state="TARGET_BASELINE_FINAL_DRAIN";publishAuthority();return;}
        current.pendingAnchor=null;current.state=pending.source()?"ANCHOR_TARGET":"WAIT_BASELINES";
        if(!pending.source()){watch(current,world,resident,barrel,current.sourceBaseline.receipt(),current.targetBaseline.receipt());requestSaves(current,world,resident,barrel);}
    }
    private void checkImage(FoodEndpointReceipt receipt,FoodInventoryImage image,FoodEndpointState state,Inventory inventory,ServerWorld world) {
        checkBirthIdentity(state);
        if(!state.writable()||!receipt.equals(state.receipt())||!image.matches(inventory,world.getRegistryManager()))throw new IllegalStateException("endpoint-live-image-conflict");
    }
    private void apply(Job current,ServerWorld world,VillagerEntity resident,BarrelBlockEntity barrel,boolean sourceOnly) {
        checkBirthIdentity(state(barrel));checkBirthIdentity(state(resident));
        if(!state(barrel).writable()||!state(resident).writable()
                ||!current.sourceLease.covers(barrel)||!current.targetLease.covers(resident.getInventory())
                ||!current.record.targetBefore().identity().endpointId().equals(resident.getUuid())
                ||!sameBarrel(current.record.sourceBefore(),barrel.getPos())
                ||!(Objects.equals(state(barrel).receipt(),current.record.sourceBefore())||Objects.equals(state(barrel).receipt(),current.marker.source()))
                ||!(Objects.equals(state(resident).receipt(),current.record.targetBefore())||Objects.equals(state(resident).receipt(),current.marker.target())))
            throw new IllegalStateException("committed-endpoint-state-identity-or-lease-conflict");
        var sourceMatch=index.validateSnapshot(state(barrel).receipt(),FoodInventoryImage.capture(barrel,world.getRegistryManager()));
        var targetMatch=index.validateSnapshot(state(resident).receipt(),FoodInventoryImage.capture(resident.getInventory(),world.getRegistryManager()));
        if(!Set.of(FoodTransactionJournalIndex.SnapshotMatch.EXACT_BEFORE,FoodTransactionJournalIndex.SnapshotMatch.EXACT_AFTER).contains(sourceMatch)
                ||!Set.of(FoodTransactionJournalIndex.SnapshotMatch.EXACT_BEFORE,FoodTransactionJournalIndex.SnapshotMatch.EXACT_AFTER).contains(targetMatch))
            throw new IllegalStateException("committed-endpoint-conflict");
        // Decode and validate both images before the first real write. A failed second write remains a committed recovery obligation.
        current.record.sourceAfterImage().decodeStacks(world.getRegistryManager());current.record.targetAfterImage().decodeStacks(world.getRegistryManager());
        if(sourceOnly&&sourceMatch==FoodTransactionJournalIndex.SnapshotMatch.EXACT_BEFORE)FoodInventoryGuard.withEndpointLease(current.sourceLease,barrel,()->{
            current.record.sourceAfterImage().restoreExact(barrel,world.getRegistryManager());state(barrel).apply(current.marker.source());barrel.markDirty();
        });
        if(!sourceOnly&&targetMatch==FoodTransactionJournalIndex.SnapshotMatch.EXACT_BEFORE)FoodInventoryGuard.withEndpointLease(current.targetLease,resident.getInventory(),()->{
            current.record.targetAfterImage().restoreExact(resident.getInventory(),world.getRegistryManager());state(resident).apply(current.marker.target());resident.getInventory().markDirty();
        });
    }
    private void watch(Job current,ServerWorld world,VillagerEntity resident,BarrelBlockEntity barrel,FoodEndpointReceipt source,FoodEndpointReceipt target) {
        clearWatches(current);
        var sourceRoute=route(world,barrel.getPos(),true);var targetRoute=route(world,resident.getRootVehicle().getBlockPos(),false);
        addRoute(source.identity().endpointId(),sourceRoute);addRoute(target.identity().endpointId(),targetRoute);
        current.sourceWatch=witness.watchPositive(source,sourceRoute);current.targetWatch=witness.watchPositive(target,targetRoute);
    }
    private void requestSaves(Job current,ServerWorld world,VillagerEntity resident,BarrelBlockEntity barrel) {
        if(!current.sourceSaved&&(!current.sourceQueued||ordinarySaveRequestDue()))current.sourceQueued=FoodEndpointSaveRequests.requestBlockChunk(world,new ChunkPos(barrel.getPos()));
        if(!current.targetSaved&&(!current.targetQueued||ordinarySaveRequestDue()))current.targetQueued=FoodEndpointSaveRequests.requestResidentChunk(world,new ChunkPos(resident.getRootVehicle().getBlockPos()));
        witness.requestSync();
    }
    private void clearWatches(Job current) {
        if(current.sourceWatch!=null)witness.unwatch(current.sourceWatch);
        if(current.targetWatch!=null)witness.unwatch(current.targetWatch);
        current.sourceWatch=null;current.targetWatch=null;
        current.sourceSaved=false;current.targetSaved=false;
        current.sourceQueued=false;current.targetQueued=false;
    }
    /** Same-route replacement objects may borrow only their early hold, after exact forced-plan checks. */
    private void refreshBindings(Job current) {
        var world=server.getOverworld();
        var resident=world.getEntity(current.residentId) instanceof VillagerEntity entity&&!entity.isRemoved()
                &&entity.getWorld()==world?entity:null;
        var barrel=loadedBarrel(world,current.pos);
        if(barrel!=null&&(barrel.isRemoved()||barrel.getWorld()!=world))barrel=null;
        Inventory source=barrel,target=resident==null?null:resident.getInventory();
        current.sourceLoaded=source!=null;current.targetLoaded=target!=null;
        if(source!=null&&current.observedSource.get()!=source){current.observedSource=new WeakReference<>(source);current.sourceObjectGeneration++;}
        if(target!=null&&current.observedTarget.get()!=target){current.observedTarget=new WeakReference<>(target);current.targetObjectGeneration++;}
        current.sourceLeaseMatchesLoaded=source!=null&&current.sourceLease!=null&&current.sourceLease.covers(source);
        current.targetLeaseMatchesLoaded=target!=null&&current.targetLease!=null&&current.targetLease.covers(target);
        if(afterAck==null&&source!=null&&target!=null&&current.record==null&&current.state.equals("WAIT_BASELINES")) {
            refreshBaselineBindings(current,world,resident,barrel);return;
        }
        if(afterAck!=null||current.record==null||source==null||target==null
                ||!Set.of("PREPARED","COMMITTED","RECOVER_APPLIED","APPLY_TARGET","RECOVER_TARGET","TARGET_APPLIED","RECOVER_APPLIED_FINISH","APPLIED","WAIT_SAVES").contains(current.state))return;
        boolean sourceChanged=!current.sourceLeaseMatchesLoaded,targetChanged=!current.targetLeaseMatchesLoaded;
        if(!sourceChanged&&!targetChanged)return;
        try {
            verifyRebindEndpoint(current,world,barrel,source,true);
            verifyRebindEndpoint(current,world,resident,target,false);
            var sourceLease=sourceChanged?FoodEndpointQuarantine.lease(server,source):current.sourceLease;
            var targetLease=targetChanged?FoodEndpointQuarantine.lease(server,target):current.targetLease;
            if(sourceLease==null||targetLease==null||!sourceLease.covers(source)||!targetLease.covers(target))
                throw new IllegalStateException("rebind-early-hold-missing");
            // Keep the original owned pair isolated until finalization; borrowed replacement holds have separate tokens.
            current.sourceLease=sourceLease;current.targetLease=targetLease;
            if(sourceChanged)current.sourceRebinds++;if(targetChanged)current.targetRebinds++;
            current.sourceLeaseMatchesLoaded=true;current.targetLeaseMatchesLoaded=true;
            clearWatches(current);
            if(Set.of("APPLIED","WAIT_SAVES").contains(current.state))current.state="RECOVER_APPLIED";
        } catch(RuntimeException invalid) {
            current.lastRebindFailure="REBIND_ENDPOINT_CONFLICT";
            throw new IllegalStateException("food-rebind-endpoint-conflict");
        }
    }
    private void refreshBaselineBindings(Job current,ServerWorld world,VillagerEntity resident,BarrelBlockEntity barrel) {
        if(current.sourceLeaseMatchesLoaded&&current.targetLeaseMatchesLoaded)return;
        checkForcedAnchor(current.sourceBaseline);checkForcedAnchor(current.targetBaseline);
        checkImage(current.sourceBaseline.receipt(),current.sourceBaseline.image(),state(barrel),barrel,world);
        checkImage(current.targetBaseline.receipt(),current.targetBaseline.image(),state(resident),resident.getInventory(),world);
        if(!Objects.equals(routes.get(current.sourceBaseline.receipt().identity().endpointId()),route(world,barrel.getPos(),true))
                ||!Objects.equals(routes.get(current.targetBaseline.receipt().identity().endpointId()),route(world,resident.getRootVehicle().getBlockPos(),false)))
            throw new IllegalStateException("baseline-rebind-route-conflict");
        if(!current.sourceLeaseMatchesLoaded){current.sourceLease=FoodEndpointQuarantine.lease(server,barrel);current.sourceRebinds++;}
        if(!current.targetLeaseMatchesLoaded){current.targetLease=FoodEndpointQuarantine.lease(server,resident.getInventory());current.targetRebinds++;}
        if(current.sourceLease==null||current.targetLease==null||!current.sourceLease.covers(barrel)||!current.targetLease.covers(resident.getInventory()))
            throw new IllegalStateException("baseline-rebind-early-hold-missing");
        current.sourceLeaseMatchesLoaded=true;current.targetLeaseMatchesLoaded=true;clearWatches(current);
    }
    private void verifyRebindEndpoint(Job current,ServerWorld world,Object endpoint,Inventory inventory,boolean source) {
        checkBirthIdentity(state(endpoint));
        var before=source?current.record.sourceBefore():current.record.targetBefore();
        var endpointState=state(endpoint);var receipt=endpointState.receipt();
        var actualRoute=route(world,source?((BarrelBlockEntity)endpoint).getPos():((VillagerEntity)endpoint).getRootVehicle().getBlockPos(),source);
        if(!endpointState.writable()||receipt==null||!receipt.identity().equals(before.identity())
                ||!Objects.equals(routes.get(before.identity().endpointId()),actualRoute)
                ||!(receipt.equals(before)||current.marker!=null&&receipt.equals(source?current.marker.source():current.marker.target())))
            throw new IllegalStateException("rebind-identity-or-route-conflict");
        var match=index.validateSnapshot(receipt,FoodInventoryImage.capture(inventory,world.getRegistryManager()));
        if(current.state.equals("PREPARED")?match!=FoodTransactionJournalIndex.SnapshotMatch.EXACT_BEFORE
                :!Set.of(FoodTransactionJournalIndex.SnapshotMatch.EXACT_BEFORE,FoodTransactionJournalIndex.SnapshotMatch.EXACT_AFTER).contains(match))
            throw new IllegalStateException("rebind-image-conflict");
    }
    private void finish(Job current,String state,int quantity) {
        if(current.deathHandoff)return; // Durable parent ACK is accepted; death owns its leases and finalization.
        // Immutable boot-local diagnostic only. Do not lose the last observed real
        // object/lease generations when a fast transaction finishes between polls.
        lastCompletedBinding=Map.of("transaction",current.tx,"state",state,"binding",binding());
        releaseBorrowedEndpoint(current,state,true);releaseBorrowedEndpoint(current,state,false);
        clearWatches(current);
        clearBirthWatch(current);
        results.put(current.tx,new Result(current.tx,state,quantity,current.provider));
        if(results.size()>128)results.remove(results.keySet().iterator().next());
        if(current.lease!=null)current.lease.close();
        job=null;publishAuthority();
    }
    private void releaseBorrowedEndpoint(Job current,String result,boolean source) {
        var world=server.getOverworld();
        Object endpoint=source?loadedBarrel(world,current.pos):world.getEntity(current.residentId);
        if(!(endpoint instanceof BarrelBlockEntity||endpoint instanceof VillagerEntity))return;
        Inventory inventory=source?(BarrelBlockEntity)endpoint:((VillagerEntity)endpoint).getInventory();
        var lease=source?current.sourceLease:current.targetLease;
        if(current.record==null){
            // Shutdown may cancel a request after both actual baselines were saved,
            // before PREPARE exists. Release only the exact proven held endpoint.
            var baseline=source?current.sourceBaseline:current.targetBaseline;
            if(!(source?current.sourceSaved:current.targetSaved)||baseline==null||lease==null)return;
            checkForcedAnchor(baseline);
            if(lease.covers(inventory)&&FoodEndpointQuarantine.lease(server,inventory)==lease
                    &&state(endpoint).writable()&&Objects.equals(baseline.birth(),state(endpoint).birth())&&baseline.receipt().equals(state(endpoint).receipt())
                    &&baseline.image().matches(inventory,world.getRegistryManager()))FoodEndpointQuarantine.releaseVerified(server,inventory);
            return;
        }
        var expected=result.equals("SEALED")?(source?current.marker.source():current.marker.target())
                :(source?current.record.sourceBefore():current.record.targetBefore());
        var image=result.equals("SEALED")?(source?current.record.sourceAfterImage():current.record.targetAfterImage())
                :(source?current.record.sourceBeforeImage():current.record.targetBeforeImage());
        if(lease!=null&&lease.covers(inventory)&&FoodEndpointQuarantine.lease(server,inventory)==lease
                &&state(endpoint).writable()&&expected.equals(state(endpoint).receipt())&&image.matches(inventory,world.getRegistryManager()))
            FoodEndpointQuarantine.releaseVerified(server,inventory);
    }
    /** Resolve only the current loaded endpoint. An untagged barrel is a candidate, never an asset identity proof. */
    private Object loadedAnchorEndpoint(FoodEndpointReceipt receipt) {
        return loadedIdentityEndpoint(receipt.identity());
    }
    private Object loadedIdentityEndpoint(FoodEndpointReceipt.Identity identity) {
        var world=server.getOverworld();
        if(!identity.dimension().equals(world.getRegistryKey().getValue().toString()))return null;
        if(identity.kind()==FoodEndpointReceipt.Kind.BARREL) {
            var barrel=loadedBarrel(world,new BlockPos(identity.x(),identity.y(),identity.z()));
            return barrel!=null&&!barrel.isRemoved()&&barrel.getWorld()==world?barrel:null;
        }
        var entity=world.getEntity(identity.endpointId());
        return entity instanceof VillagerEntity resident&&!resident.isRemoved()&&resident.getWorld()==world?resident:null;
    }
    private static Inventory anchorInventory(Object endpoint){return endpoint instanceof BarrelBlockEntity barrel?barrel:((VillagerEntity)endpoint).getInventory();}
    private FoodEndpointSaveWitness.Route anchorRoute(Object endpoint) {
        return route(server.getOverworld(),endpoint instanceof BarrelBlockEntity barrel?barrel.getPos():((VillagerEntity)endpoint).getRootVehicle().getBlockPos(),endpoint instanceof BarrelBlockEntity);
    }
    private void clearAnchorWatch(AnchorRecovery current) {
        if(current.watch!=null)witness.unwatch(current.watch);
        current.watch=null;current.saved=false;current.queued=false;current.proof=null;
    }
    private void clearBirthRecoveryWatch(BirthRecovery current) {
        if(current.watch!=null)witness.unwatch(current.watch);
        current.watch=null;current.saved=false;current.queued=false;
    }
    private void waitBirthRecovery(BirthRecovery current,String result) {
        clearBirthRecoveryWatch(current);current.stage="WAIT_IDENTITY";current.lastResult=result;
    }
    private void waitAnchorRecovery(AnchorRecovery current,String result) {
        clearAnchorWatch(current);current.stage="INSTALL";current.lastResult=result;
    }
    private void recoverStandaloneBirth() {
        if(stopping&&birthRecovery==null)return;
        if(!stopping&&(birthRecovery==null||birthRecovery.watch==null)) {
            for(var candidate:registrationCandidates(index,true,birthRecoveryCursor)) {
                birthRecoveryCursor=candidate.sequence();
                UUID id=candidate.endpoint();var known=index.birth(id);
                var endpoint=loadedIdentityEndpoint(known.birth().identity());if(endpoint==null)continue;
                var expectedRoute=routes.getOrDefault(id,anchorRoute(endpoint));
                if(birthRecovery==null||!birthRecovery.pending.plan().birth().equals(known.birth()))
                    birthRecovery=new BirthRecovery(new PendingBirth(endpoint instanceof BarrelBlockEntity,known,expectedRoute,new WeakReference<>(null)));
                break;
            }
        }
        var current=birthRecovery;if(current==null)return;
        checkForcedBirth(current.pending.plan());
        var endpoint=loadedIdentityEndpoint(current.pending.plan().birth().identity());
        if(endpoint==null){waitBirthRecovery(current,"WAIT_ENDPOINT");return;}
        var inventory=anchorInventory(endpoint);var actualRoute=anchorRoute(endpoint);
        if(!state(endpoint).writable()){waitBirthRecovery(current,"WAIT_INVALID_STATE");return;}
        var result=FoodBirthInstallPolicy.evaluate(current.pending.plan(),state(endpoint).birth(),state(endpoint).receipt(),
                FoodInventoryImage.capture(inventory,server.getRegistryManager()),false,current.pending.route(),actualRoute);
        current.lastResult=result.name();
        // Recovery never assigns a birth to an untagged replacement object.
        if(result!=FoodBirthInstallPolicy.Result.ALREADY_INSTALLED){waitBirthRecovery(current,result.name());return;}
        var lease=FoodEndpointQuarantine.lease(server,inventory);
        if(lease==null||!lease.covers(inventory)){waitBirthRecovery(current,"WAIT_EARLY_HOLD");return;}
        if(current.observed.get()!=inventory) {
            clearBirthRecoveryWatch(current);current.observed=new WeakReference<>(inventory);current.lease=lease;
        }
        addRoute(current.pending.plan().birth().identity().endpointId(),actualRoute);
        if(current.watch==null)current.watch=witness.watchBirthPositive(current.pending.plan().birth(),actualRoute);
        current.stage="WAIT_SAVE";
        if(!current.saved) {
            if(!current.queued||ordinarySaveRequestDue()) {
                var world=server.getOverworld();
                current.queued=current.pending.source()?FoodEndpointSaveRequests.requestBlockChunk(world,new ChunkPos(((BarrelBlockEntity)endpoint).getPos()))
                        :FoodEndpointSaveRequests.requestResidentChunk(world,new ChunkPos(((VillagerEntity)endpoint).getRootVehicle().getBlockPos()));
                witness.requestSync();
            }
            return;
        }
        current.stage="RETIRING";
        append(FoodTransactionWal.Event.capture(FoodTransactionWal.Kind.BIRTH_RETIRED,UUID.randomUUID(),null,current.pending.plan().encode()),()->{
            clearBirthRecoveryWatch(current);
            UUID id=current.pending.plan().birth().identity().endpointId();
            var actual=loadedIdentityEndpoint(current.pending.plan().birth().identity());
            if(actual!=null) {
                var actualInventory=anchorInventory(actual);
                if(current.lease!=null&&current.lease.covers(actualInventory)&&FoodEndpointQuarantine.lease(server,actualInventory)==current.lease
                        &&current.pending.route().equals(anchorRoute(actual))&&state(actual).writable()
                        &&current.pending.plan().birth().equals(state(actual).birth())&&state(actual).receipt()==null
                        &&current.pending.plan().image().matches(actualInventory,server.getRegistryManager())) {
                    removeBirthRoute(id);FoodEndpointQuarantine.releaseVerified(server,actualInventory);
                }
            }
            completedBirthRegistrations.add(new RegistrationResult(id,current.pending.plan().birth().headHash(),index.sequence()));
            if(completedBirthRegistrations.size()>128)completedBirthRegistrations.remove(0);
            birthRecovery=null;
        });
    }
    private static Optional<FoodSourceBaselineRecoveryPolicy.Registration> sourceBaselineRegistration(FoodTransactionJournalIndex current,UUID source){
        var ordinary=FoodSourceBaselineRecoveryPolicy.pending(current,source);if(ordinary.isPresent())return ordinary;
        var known=current.endpoint(source);var scatter=current.scatterForSource(source);
        if(known==null||known.historical()||known.activeTransaction()!=null||known.receipt().phase()!=FoodEndpointReceipt.Phase.BASELINE
                ||scatter==null||scatter.seal()==null||scatter.reconcile()==null
                ||scatter.seal().materialDisposition()!=FoodSourceScatterRecords.MaterialDisposition.RETAIN_SOURCE)return Optional.empty();
        var selected=FoodScatterRetainedSourceAuthority.resolve(current,scatter.plan().operationId());
        var parent=current.knownHeads().get(known.receipt().parentHash());
        if(parent==null||!parent.historical()||!known.receipt().isSuccessorOf(parent.receipt()))return Optional.empty();
        return Optional.of(new FoodSourceBaselineRecoveryPolicy.Registration(
                new FoodEndpointAnchorRecord(selected.receipt(),selected.image(),selected.birth()),parent.receipt(),selected.route(),scatter.seal().requiredWalSequence()));
    }
    private void installSourceRegistrationScopes(){
        for(var known:index.endpoints().values().stream().sorted(Comparator.comparingLong(e->e.receipt().requiredWalSequence())).toList()) {
            if(index.scatterActive(known.receipt().identity().endpointId()))continue;
            var pending=sourceBaselineRegistration(index,known.receipt().identity().endpointId());
            if(pending.isEmpty())continue;
            if(sourceRegistrations.size()>=16||sourceRegistrations.values().stream().anyMatch(s->s.registration().route().equals(pending.get().route())))throw new IllegalStateException("SOURCE_REGISTRATION_SCOPE_CAPACITY");
            sourceRegistrations.put(known.receipt().identity().endpointId(),new FoodSourceBaselineRegistrationScope(pending.get(),sourceRegistrationOwnerLifetime));
            var pinned=new HashMap<>(routes);pinned.put(known.receipt().identity().endpointId(),pending.get().route());routes=Map.copyOf(pinned);
        }
        publishAuthority();
    }
    private void recoverSourceRegistration(){
        var scope=sourceRegistrations.values().iterator().next();
        if(scope.failure()!=null)throw new IllegalStateException(scope.failure());
        var r=scope.registration();var exact=sourceBaselineRegistration(index,r.plan().receipt().identity().endpointId());
        if(exact.isEmpty()||!exact.get().plan().receipt().equals(r.plan().receipt())||!exact.get().parent().equals(r.parent()))throw new IllegalStateException("SOURCE_REGISTRATION_AUTHORITY_CHANGED");
        if(anchorRecovery==null||anchorRecovery.registration!=scope){
            if(anchorRecovery!=null&&anchorRecovery.watch!=null)throw new IllegalStateException("SOURCE_REGISTRATION_OTHER_OWNER");
            anchorRecovery=new AnchorRecovery(new PendingAnchor(true,r.parent(),r.plan(),r.route(),new WeakReference<>(null)));anchorRecovery.registration=scope;
        }
        recoverStandaloneAnchor(true);
    }
    private void drainSourceRegistrationsBeforeShutdown(){
        requireThread(server);if(sourceRegistrations.isEmpty())return;long start=System.nanoTime(),initialTicks=ticks;
        dev.zyzy.jev.JevMinecraft.LOGGER.info("Food source registration shutdown started: count={} sequence={}",sourceRegistrations.size(),index.sequence());
        try{server.runTasks(()->{
            long now=System.nanoTime();if(now-start>=MIGRATION_SHUTDOWN_TIMEOUT_NANOS)throw new IllegalStateException("SOURCE_REGISTRATION_SHUTDOWN_TIMEOUT");
            if(!failure.equals("none")||ioFailure.get()!=null||!phase.equals("READY")||admission==null||admission.status().firstFault()!=null)throw new IllegalStateException("SOURCE_REGISTRATION_SHUTDOWN_OWNER_FAULT");
            if(migrationShutdownNextPass!=0&&now-migrationShutdownNextPass<0)return false;
            migrationShutdownNextPass=now+java.util.concurrent.TimeUnit.MILLISECONDS.toNanos(5);
            migrationShutdownSaveDue=migrationShutdownNextSave==0||now-migrationShutdownNextSave>=0;
            if(migrationShutdownSaveDue)migrationShutdownNextSave=now+java.util.concurrent.TimeUnit.MILLISECONDS.toNanos(200);
            applyWalAck();for(var proof:witness.drain(32))if(proof.result().equals("SYNCED")&&anchorRecovery!=null&&proof.candidate().watchId().equals(anchorRecovery.watch)){anchorRecovery.saved=true;anchorRecovery.proof=proof.candidate();}
            if(sourceRegistrations.isEmpty())return true;if(afterAck==null)recoverSourceRegistration();return sourceRegistrations.isEmpty();
        });if(ticks!=initialTicks)throw new IllegalStateException("SOURCE_REGISTRATION_SHUTDOWN_TICK_CHANGED");
            dev.zyzy.jev.JevMinecraft.LOGGER.info("Food source registration shutdown retired: sequence={} ticksUnchanged=true",index.sequence());
            if(residentDeath==null)recoverResidentDeaths();
        }catch(RuntimeException error){sourceRegistrations.values().forEach(scope->scope.abort(error));fault("SOURCE_REGISTRATION_SHUTDOWN_FAILED");throw error;}
        finally{migrationShutdownSaveDue=false;}
    }
    private void recoverStandaloneAnchor(){recoverStandaloneAnchor(false);}
    private void recoverStandaloneAnchor(boolean preciseRegistration) {
        if(stopping&&!preciseRegistration&&anchorRecovery==null)return;
        if(!stopping&&(anchorRecovery==null||anchorRecovery.watch==null)&&(anchorRecovery==null||anchorRecovery.registration==null)) {
            for(var candidate:registrationCandidates(index,false,anchorRecoveryCursor)) {
                anchorRecoveryCursor=candidate.sequence();var known=index.endpoint(candidate.endpoint());
                var endpoint=loadedAnchorEndpoint(known.receipt());if(endpoint==null)continue;
                var previous=known.receipt().phase()==FoodEndpointReceipt.Phase.BASELINE?index.knownHeads().get(known.receipt().parentHash()):null;
                var expectedRoute=routes.getOrDefault(known.receipt().identity().endpointId(),anchorRoute(endpoint));
                if(anchorRecovery==null||!anchorRecovery.pending.plan().receipt().equals(known.receipt()))
                    anchorRecovery=new AnchorRecovery(new PendingAnchor(endpoint instanceof BarrelBlockEntity,previous==null?null:previous.receipt(),
                            anchorRecord(known.receipt(),known.image()),expectedRoute,new WeakReference<>(null)));
                break;
            }
        }
        var current=anchorRecovery;if(current==null)return;
        checkForcedAnchor(current.pending.plan());
        var endpoint=loadedAnchorEndpoint(current.pending.plan().receipt());
        if(endpoint==null){waitAnchorRecovery(current,"WAIT_ENDPOINT");return;}
        var inventory=anchorInventory(endpoint);var actualRoute=anchorRoute(endpoint);
        if(!state(endpoint).writable()){waitAnchorRecovery(current,"WAIT_INVALID_STATE");return;}
        var result=FoodAnchorInstallPolicy.evaluate(current.pending.plan(),current.pending.before(),state(endpoint).receipt(),
                FoodInventoryImage.capture(inventory,server.getRegistryManager()),false,current.pending.route(),actualRoute,
                current.pending.plan().birth(),state(endpoint).birth());
        current.lastResult=result.name();
        if(result==FoodAnchorInstallPolicy.Result.CONFLICT||result==FoodAnchorInstallPolicy.Result.WAIT_IDENTITY){waitAnchorRecovery(current,result.name());return;}
        var lease=FoodEndpointQuarantine.lease(server,inventory);
        if(lease==null||!lease.covers(inventory)){waitAnchorRecovery(current,"WAIT_EARLY_HOLD");return;}
        if(current.observed.get()!=inventory) {
            if(current.registration!=null&&current.initialCut!=null)throw new IllegalStateException("SOURCE_REGISTRATION_OBJECT_CHANGED_AFTER_CUT");
            clearAnchorWatch(current);current.observed=new WeakReference<>(inventory);current.lease=lease;current.stage="INSTALL";
        }
        if(current.registration!=null&&current.initialCut==null){
            admission.fenceCaptureCutsAndPublish(List.of(current.pending.route()),cuts->{
                var cut=cuts.getFirst();current.initialCut=cut;current.registration.recordInitialCut(cut.gateCaptureSequence());
                if(result==FoodAnchorInstallPolicy.Result.READY)FoodInventoryGuard.withEndpointLease(lease,inventory,()->{state(endpoint).apply(current.pending.plan().receipt());inventory.markDirty();});
                publishAuthority(false);
            });
            // This method has returned through the outer fault-notification
            // boundary and released all capture locks. Either callback may run
            // inline when the actual native fence already succeeded or failed.
            publishAuthority();
            current.registration.attachInitialFence(current.initialCut.completion());
            current.initialCut.completion().whenComplete((f,e)->current.initialFenceAck.set(e==null?f:"SOURCE_REGISTRATION_INITIAL_FENCE_FAILED"));
        }else if(result==FoodAnchorInstallPolicy.Result.READY)FoodInventoryGuard.withEndpointLease(lease,inventory,()->{state(endpoint).apply(current.pending.plan().receipt());inventory.markDirty();});
        if(current.registration!=null&&current.initialFence==null){var f=current.initialFenceAck.getAndSet(null);if(f==null){current.stage="WAIT_INITIAL_FENCE";return;}if(f instanceof String error)throw new IllegalStateException(error);current.initialFence=(FoodSaveAdmissionBridge.EpochFence)f;requireSourceRegistrationFence(current,current.initialFence);}
        addRoute(current.pending.plan().receipt().identity().endpointId(),actualRoute);
        if(current.watch==null)current.watch=witness.watchPositive(current.pending.plan().receipt(),actualRoute);
        current.stage="WAIT_SAVE";
        if(!current.saved) {
            if(current.registration==null?(!current.queued||ordinarySaveRequestDue()):migrationSaveRequestDue()) {
                var world=server.getOverworld();
                current.queued=current.pending.source()?FoodEndpointSaveRequests.requestBlockChunk(world,new ChunkPos(((BarrelBlockEntity)endpoint).getPos()))
                        :FoodEndpointSaveRequests.requestResidentChunk(world,new ChunkPos(((VillagerEntity)endpoint).getRootVehicle().getBlockPos()));
                witness.requestSync();
            }
            return;
        }
        if(current.registration!=null){
            if(current.proof==null){current.saved=false;return;}
            var nativeCapture=current.registration.captureFor(current.proof.actualSnapshot().bytes());
            if(nativeCapture.isEmpty()){current.saved=false;current.proof=null;current.lastResult="WAIT_REGISTRATION_NATIVE_CAPTURE";return;}current.proofCapture=nativeCapture.get();
            if(current.finalCut==null)admission.fenceCaptureCutsAndPublish(List.of(current.pending.route()),cuts->{var cut=cuts.getFirst();current.finalCut=cut;current.registration.closeAt(cut.gateCaptureSequence());cut.completion().whenComplete((f,e)->current.finalFenceAck.set(e==null?f:"SOURCE_REGISTRATION_FINAL_FENCE_FAILED"));publishAuthority();});
            if(current.finalFence==null){var f=current.finalFenceAck.getAndSet(null);if(f==null){current.stage="WAIT_FINAL_FENCE";return;}if(f instanceof String error)throw new IllegalStateException(error);current.finalFence=(FoodSaveAdmissionBridge.EpochFence)f;}
            requireSourceRegistrationFence(current,current.finalFence);requireCurrentSourceRegistration(current);
        }
        // No PREPARE or transfer exists. Retire only metadata after this exact loaded head's real native save proof.
        current.stage="RETIRING";
        append(FoodTransactionWal.Event.capture(FoodTransactionWal.Kind.ANCHOR_RETIRED,UUID.randomUUID(),null,current.pending.plan().encode()),()->{
            if(current.registration!=null)requireCurrentSourceRegistration(current);
            if(current.registration!=null)lastSourceRegistration=sourceRegistrationStatus(current);
            clearAnchorWatch(current);
            var actual=loadedAnchorEndpoint(current.pending.plan().receipt());
            if(actual!=null) {
                var actualInventory=anchorInventory(actual);
                if(current.lease!=null&&current.lease.covers(actualInventory)&&FoodEndpointQuarantine.lease(server,actualInventory)==current.lease
                        &&current.pending.route().equals(anchorRoute(actual))
                        &&state(actual).writable()&&current.pending.plan().receipt().equals(state(actual).receipt())
                        &&current.pending.plan().image().matches(actualInventory,server.getRegistryManager()))
                    FoodEndpointQuarantine.releaseVerified(server,actualInventory);
            }
            completedRegistrations.add(new RegistrationResult(current.pending.plan().receipt().identity().endpointId(),
                    current.pending.plan().receipt().headHash(),index.sequence()));
            if(completedRegistrations.size()>128)completedRegistrations.remove(0);
            if(current.registration!=null){var known=index.endpoint(current.pending.plan().receipt().identity().endpointId());if(known==null||!known.historical()||!known.receipt().equals(current.pending.plan().receipt()))throw new IllegalStateException("SOURCE_REGISTRATION_RETIRE_ACK_CONFLICT");current.registration.finish(index);sourceRegistrations.remove(known.receipt().identity().endpointId());var done=new LinkedHashMap<String,Object>(lastSourceRegistration);done.put("stage","RETIRED");done.put("finished",true);done.put("leaseHeld",false);lastSourceRegistration=Collections.unmodifiableMap(done);publishAuthority();}
            anchorRecovery=null;
        });
    }
    private void requireSourceRegistrationFence(AnchorRecovery current,FoodSaveAdmissionBridge.EpochFence f){var r=current.pending.route();
        if(f==null||!f.session().equals(admission.status().session())||!f.dimension().equals(r.dimension())||!f.storageType().equals(r.storageType())||!Objects.equals(f.chunkX(),r.chunkX())||!Objects.equals(f.chunkZ(),r.chunkZ())||current.initialFence!=null&&!f.workerGeneration().equals(current.initialFence.workerGeneration()))throw new IllegalStateException("SOURCE_REGISTRATION_NATIVE_FENCE_REQUIRED");
    }
    private void requireCurrentSourceRegistration(AnchorRecovery current){var endpoint=loadedAnchorEndpoint(current.pending.plan().receipt());var proof=current.proof;var r=current.pending.route();
        if(proof==null||!(proof.target() instanceof FoodEndpointSaveWitness.Positive positive)||!positive.expected().equals(current.pending.plan().receipt()))throw new IllegalStateException("SOURCE_REGISTRATION_NEW_POSITIVE_REQUIRED");
        if(current.registration.failure()!=null||endpoint==null||anchorInventory(endpoint)!=current.observed.get()||current.lease==null||!current.lease.covers(anchorInventory(endpoint))||!state(endpoint).writable()||!Objects.equals(state(endpoint).birth(),current.pending.plan().birth())||!current.pending.plan().receipt().equals(state(endpoint).receipt())||!current.pending.plan().image().matches(anchorInventory(endpoint),server.getRegistryManager())||!r.equals(anchorRoute(endpoint))||proof==null||!proof.ownerSession().equals(witness.status().session())||!current.watch.equals(proof.watchId())||proof.written()==null||!proof.written().receipt().equals(current.pending.plan().receipt())||!proof.submitted().originalHeads().contains(current.pending.plan().receipt())||!proof.target().route().equals(r)||!proof.actualSnapshot().digest().equals(proof.submitted().snapshotDigest())||current.finalFence==null||current.proofCapture==null||!current.finalFence.workerGeneration().equals(current.proofCapture.owner().session())||current.finalCut.gateCaptureSequence()<current.proofCapture.sequence()||!Arrays.equals(current.proofCapture.payload(),proof.actualSnapshot().bytes()))throw new IllegalStateException("SOURCE_REGISTRATION_CURRENT_REAL_POSITIVE_REQUIRED");
        var p=FoodEndpointSnapshot.capture(r.dimension(),r.storageType(),r.chunkX(),r.chunkZ(),proof.actualSnapshot().bytes(),proof.submitted().deletion());var matches=p.endpoints().stream().filter(e->e.receipt().equals(current.pending.plan().receipt())&&exactImage(e.image(),current.pending.plan().image())).toList();if(matches.size()!=1)throw new IllegalStateException("SOURCE_REGISTRATION_POSITIVE_IMAGE_CONFLICT");
    }
    private void recoverFreeEndpoints() {
        for(var reference:exposed) {
            var endpoint=reference.get();if(endpoint==null)continue;
            Inventory inventory;BlockPos pos;UUID id;boolean source;ServerWorld world;
            if(endpoint instanceof VillagerEntity resident){
                if(!(resident.getWorld() instanceof ServerWorld actual)||actual.getServer()!=server||resident.isRemoved()
                        ||actual.getEntity(resident.getUuid())!=resident)continue;
                world=actual;inventory=resident.getInventory();pos=resident.getRootVehicle().getBlockPos();id=resident.getUuid();source=false;
            }
            else if(endpoint instanceof BarrelBlockEntity barrel){
                if(!(barrel.getWorld() instanceof ServerWorld actual)||actual.getServer()!=server||barrel.isRemoved()
                        ||loadedBarrel(actual,barrel.getPos())!=barrel)continue;
                world=actual;inventory=barrel;pos=barrel.getPos();var identity=state(barrel).identity();id=identity==null?null:identity.endpointId();source=true;
            }
            else continue;
            // Persisted route authority needs this boot's actual save proof and fence.
            // Free recovery must never adopt a different loaded position or unlock it early.
            if(id!=null&&(index.death(id)!=null||residentDeath!=null&&residentDeath.endpoint.equals(id)||index.routeHead(id)!=null||migration!=null&&migration.endpoint.equals(id)||routeBindingBusy()&&routeBinding.endpoint.equals(id)))continue;
            // A new job owns both requested endpoints before PREPARE marks them active in
            // the index. Its other endpoint may still carry the prior historical head.
            // Releasing that newly loaded hold here would bypass the pending anchor's
            // selected-lease check (or let native consumers alter its frozen preimage).
            if(job!=null&&world==server.getOverworld()
                    &&(source?job.pos.equals(pos):job.residentId.equals(id)))continue;
            var lease=FoodEndpointQuarantine.lease(server,inventory);if(lease==null)continue;
            var receipt=state(endpoint).receipt();
            if(!state(endpoint).writable())continue;
            if(receipt==null) {
                if(state(endpoint).hasCancellationEvidence())continue;
                var birth=state(endpoint).birth();
                if(birth!=null) {
                    if(index.endpoint(birth.identity().endpointId())!=null||!index.birthHistorical(birth.identity().endpointId()))continue;
                    var match=index.validateBirthSnapshot(birth,FoodInventoryImage.capture(inventory,server.getRegistryManager()));
                    if(invalidSnapshotMatch(match))continue;
                    removeBirthRoute(birth.identity().endpointId());
                    FoodEndpointQuarantine.releaseVerified(server,inventory);continue;
                }
                boolean managed=id!=null&&index.endpoint(id)!=null||source&&index.endpoints().values().stream().anyMatch(e->sameBarrel(e.receipt(),pos)
                        &&e.receipt().identity().dimension().equals(world.getRegistryKey().getValue().toString()))
                        ||id!=null&&index.birth(id)!=null||source&&index.births().values().stream().anyMatch(e->sameBarrel(e.birth().identity(),pos)
                        &&e.birth().identity().dimension().equals(world.getRegistryKey().getValue().toString()));
                if(!managed&&state(endpoint).writable())FoodEndpointQuarantine.releaseVerified(server,inventory);
                continue;
            }
            var known=index.endpoint(receipt.identity().endpointId());if(known==null||known.activeTransaction()!=null||!known.historical())continue;
            var registered=index.birth(receipt.identity().endpointId());
            if(!Objects.equals(state(endpoint).birth(),registered==null?null:registered.birth()))continue;
            // A historical legacy resident must obtain native-read route provenance before
            // exposure. Never pin an arbitrary live position or release that unresolved hold.
            if(!source&&registered==null&&index.routeHead(receipt.identity().endpointId())==null)continue;
            var match=index.validateSnapshot(receipt,FoodInventoryImage.capture(inventory,server.getRegistryManager()));
            if(match==FoodTransactionJournalIndex.SnapshotMatch.CONFLICT||match==FoodTransactionJournalIndex.SnapshotMatch.UNKNOWN)continue;
            addRoute(receipt.identity().endpointId(),route(world,pos,source));
            FoodEndpointQuarantine.releaseVerified(server,inventory);
        }
    }
    private void recoverTransaction() {
        for(var saved:index.transactions().values())if(!Set.of(FoodTransactionJournalIndex.Stage.SEALED,FoodTransactionJournalIndex.Stage.ABORTED,FoodTransactionJournalIndex.Stage.TERMINATING,FoodTransactionJournalIndex.Stage.TERMINATED).contains(saved.stage())) {
            var record=saved.record();var identity=record.sourceBefore().identity();
            var pos=new BlockPos(identity.x(),identity.y(),identity.z());var world=server.getOverworld();
            var resident=world.getEntity(record.targetBefore().identity().endpointId());var barrel=loadedBarrel(world,pos);
            if(!(resident instanceof VillagerEntity entity)||barrel==null)return;
            var sourceLease=FoodEndpointQuarantine.lease(server,barrel);var targetLease=FoodEndpointQuarantine.lease(server,entity.getInventory());
            if(sourceLease==null||targetLease==null)return;
            var recovered=new Job(record.transactionId(),identity.cityId(),entity.getUuid(),pos,record.quantity(),record.provider(),record.controllerGeneration(),record.provider().equals("jev-test"));
            recovered.record=record;recovered.marker=saved.committed();recovered.sourceLease=sourceLease;recovered.targetLease=targetLease;recovered.recovery=true;
            recovered.state=saved.stage()==FoodTransactionJournalIndex.Stage.APPLIED?"RECOVER_APPLIED":saved.stage().name();job=recovered;
            if(saved.stage()==FoodTransactionJournalIndex.Stage.PREPARED)recovered.cancelled=true;
            addRoute(record.sourceBefore().identity().endpointId(),route(world,pos,true));
            addRoute(entity.getUuid(),route(world,entity.getRootVehicle().getBlockPos(),false));if(saved.stage()==FoodTransactionJournalIndex.Stage.APPLIED)checkpoint("RECOVER_APPLIED_BEFORE_APPLY");return;
        }
    }
    private boolean eligible(Job current,ServerWorld world,VillagerEntity resident,BarrelBlockEntity barrel) {
        return eligible(current,world,resident,barrel,false);
    }
    private boolean eligibleCommitted(Job current,ServerWorld world,VillagerEntity resident,BarrelBlockEntity barrel) {
        FoodCommittedFoodFulfillment.requireForced(index,current.record,current.marker);
        // Policy controls new work. A forced COMMIT remains an obligation even
        // if that policy flag was disabled, or its enabling save was rolled back.
        // All existing contact, health, need and permission checks still apply;
        // apply() independently checks original objects, both leases/full images.
        return eligible(current,world,resident,barrel,true);
    }
    private boolean eligible(Job current,ServerWorld world,VillagerEntity resident,BarrelBlockEntity barrel,boolean forcedCommitted) {
        var registry=CityRegistryState.get(world);var city=registry.writable()?registry.residentOwner(resident.getUuid()):null;
        var food=((ResidentFoodAccess)resident).jev$foodState();
        var brain=resident.getBrain();
        boolean danger=brain.hasMemoryModule(net.minecraft.entity.ai.brain.MemoryModuleType.NEAREST_HOSTILE)
                ||brain.hasMemoryModule(net.minecraft.entity.ai.brain.MemoryModuleType.HURT_BY)
                ||brain.getOptionalRegisteredMemory(net.minecraft.entity.ai.brain.MemoryModuleType.HURT_BY_ENTITY)
                .filter(attacker->attacker.isAlive()&&attacker.squaredDistanceTo(resident)<=36).isPresent();
        var view=new LoadedBlockView(world);
        var hit=view.raycast(new net.minecraft.world.RaycastContext(resident.getEyePos(),net.minecraft.util.math.Vec3d.ofCenter(barrel.getPos()),
                net.minecraft.world.RaycastContext.ShapeType.COLLIDER,net.minecraft.world.RaycastContext.FluidHandling.NONE,resident));
        return city!=null&&city.id().equals(current.city)&&(city.foodEnabled()||forcedCommitted)&&Boolean.TRUE.equals(city.residents().get(resident.getUuid()))
                &&city.contains(resident.getBlockPos())&&city.barrels().contains(barrel.getPos())&&city.allowsEdit(barrel.getPos())
                &&food.writable()&&city.id().equals(food.city())&&food.pending()&&resident.isAlive()&&!resident.isBaby()
                &&!danger&&!resident.isSleeping()&&resident.getCustomer()==null&&(current.fixture||!resident.isAiDisabled())
                &&view.complete()&&hit.getType()==net.minecraft.util.hit.HitResult.Type.BLOCK&&hit.getBlockPos().equals(barrel.getPos())
                &&barrel.getLootTable()==null&&resident.getPos().squaredDistanceTo(net.minecraft.util.math.Vec3d.ofCenter(barrel.getPos()))<=9;
    }
    private void publishAuthority(){publishAuthority(true);}
    private void publishAuthority(boolean refresh){
        var lifetimeFailure=sourceRegistrationOwnerLifetime.failureCause();
        var authorityFailure=failure.equals("none")&&lifetimeFailure!=null?"OWNER_LIFETIME_FAILED":failure;
        publishedAuthority=new AuthorizationView(index,routes,authorityFailure,migration==null?null:migration.scope,retirement==null?null:retirement.scope,residentDeath==null?null:residentDeath.scope,Map.copyOf(sourceRegistrations),job==null?null:job.targetPreflight,job==null?null:job.targetBaselineScope,job==null?null:job.sourcePreflight,job==null?null:job.sourceBaselineScope);
        // Failure publishes the rejecting view, never another policy into an
        // already-aborted scope. The lifetime can fail before Tick records the
        // service failure; its original pending permits and leases stay failed.
        if(!authorityFailure.equals("none"))return;
        if(job!=null){publishTargetBaselinePolicy(job,refresh);publishSourceBaselinePolicy(job,refresh);}
        if(residentDeath!=null)publishInheritedChildDeathPolicy(residentDeath,refresh);
        sourceScatter.refreshClosedAuthorities(refresh);childPickup.refreshClosedAuthorities(refresh);
    }
    private void addRoute(UUID endpoint,FoodEndpointSaveWitness.Route route){
        var persisted=index.routeHead(endpoint);
        if(persisted!=null&&!persisted.route().equals(route))throw new IllegalStateException("food-persistent-route-migration-required");
        var previous=routes.get(endpoint);
        if(previous!=null&&!previous.equals(route))throw new IllegalStateException("food-route-migration-required");
        var updated=new HashMap<>(routes);updated.put(endpoint,route);routes=Map.copyOf(updated);publishAuthority();
    }
    private void removeBirthRoute(UUID endpoint) {
        if(index.endpoint(endpoint)!=null||!index.birthHistorical(endpoint))throw new IllegalStateException("birth-route-not-free");
        if(!routes.containsKey(endpoint))return;
        var updated=new HashMap<>(routes);updated.remove(endpoint);routes=Map.copyOf(updated);publishAuthority();
    }
    private void removeReleasedRoute(FoodBirthCancellation marker) {
        UUID endpoint=marker.identity().endpointId();
        if(index.releaseFor(marker)==null||index.endpoint(endpoint)!=null)
            throw new IllegalStateException("birth-release-route-not-free");
        if(!routes.containsKey(endpoint))return;
        var updated=new HashMap<>(routes);updated.remove(endpoint);routes=Map.copyOf(updated);publishAuthority();
    }
    private static FoodEndpointSaveWitness.Route route(ServerWorld world,BlockPos pos,boolean block) {return new FoodEndpointSaveWitness.Route(world.getRegistryKey().getValue().toString(),block?"chunk":"entities",pos.getX()>>4,pos.getZ()>>4);}
    private static boolean sameBarrel(FoodEndpointReceipt receipt,BlockPos pos){return sameBarrel(receipt.identity(),pos);}
    private static boolean sameBarrel(FoodEndpointReceipt.Identity id,BlockPos pos){return id.kind()==FoodEndpointReceipt.Kind.BARREL&&id.x()==pos.getX()&&id.y()==pos.getY()&&id.z()==pos.getZ();}
    private static FoodEndpointState state(Object endpoint){return ((FoodEndpointAccess)endpoint).jev$foodEndpointState();}
    private static BarrelBlockEntity loadedBarrel(ServerWorld world,BlockPos pos){return world.isChunkLoaded(pos)&&new LoadedBlockView(world).getBlockEntity(pos) instanceof BarrelBlockEntity barrel?barrel:null;}
    public Object inspect(ServerWorld world,VillagerEntity resident,BarrelBlockEntity barrel) {
        requireThread(server);var answer=new LinkedHashMap<String,Object>();
        answer.put("residentReceipt",state(resident).receipt());answer.put("barrelReceipt",state(barrel).receipt());
        answer.put("residentBirth",state(resident).birth());answer.put("barrelBirth",state(barrel).birth());
        answer.put("residentImage",FoodInventoryImage.capture(resident.getInventory(),world.getRegistryManager()).digest());
        answer.put("barrelImage",FoodInventoryImage.capture(barrel,world.getRegistryManager()).digest());
        answer.put("residentCarrots",ResidentFoodState.carrots(resident.getInventory()));answer.put("barrelCarrots",ResidentFoodState.carrots(barrel));
        answer.put("residentLocked",!FoodInventoryGuard.operationAllowed(resident.getInventory()));answer.put("barrelLocked",!FoodInventoryGuard.operationAllowed(barrel));return answer;
    }
    private Object routeBindingStatus() {
        if(routeBinding==null)return null;
        var binding=routeBinding;var result=new LinkedHashMap<String,Object>();
        result.put("endpoint",binding.endpoint);result.put("operation",binding.operation);result.put("bootstrap",binding.bootstrap);
        result.put("stage",binding.stage);result.put("lastResult",binding.lastResult);result.put("head",binding.head);
        result.put("saved",binding.saved);result.put("watch",binding.watch);result.put("proof",binding.proof);result.put("fence",binding.fence);
        result.put("route",binding.route);result.put("imageHash",binding.image.digest());result.put("inventoryChanged",false);
        return result;
    }
    private Object pendingRouteStatus() {
        if(index==null)return List.of();
        var pending=new ArrayList<Map<String,Object>>();var world=server.getOverworld();
        for(var known:index.endpoints().values()) {
            var id=known.receipt().identity();if(id.kind()!=FoodEndpointReceipt.Kind.RESIDENT||!known.historical())continue;
            if(index.death(id.endpointId())!=null||index.childPickupDeathForTarget(id.endpointId())!=null)continue;
            var head=index.routeHead(id.endpointId());var entity=world.getEntity(id.endpointId());
            String reason;
            if(!(entity instanceof VillagerEntity resident))reason="WAIT_ORIGINAL_LOADED_RESIDENT";
            else if(resident.hasVehicle()||resident.hasPassengers()||resident.getRootVehicle()!=resident)reason="RIDING_ROUTE_UNSUPPORTED";
            else if(head!=null&&!head.route().equals(route(world,resident.getBlockPos(),false)))reason="MIGRATION_REQUIRED_NOT_IMPLEMENTED";
            else if(head!=null&&verifiedRoutes.get(id.endpointId())!=null&&verifiedRoutes.get(id.endpointId()).get()==resident)continue;
            else if(head!=null)reason="WAIT_THIS_OBJECT_ACTUAL_SAVE_AND_FENCE";
            else {
                var birth=index.birth(id.endpointId());
                reason=birth!=null&&birth.birth().requiredWalSequence()>index.ownerOpenSequence()
                        ?"FRESH_INITIAL_ROUTE_NOT_BOUND":"LEGACY_INITIAL_ROUTE_UNPROVEN";
            }
            pending.add(Map.of("endpoint",id.endpointId(),"reason",reason,"persistent",head!=null));
        }
        return List.copyOf(pending);
    }
    public Object status() {
        requireThread(server);var answer=new LinkedHashMap<String,Object>();answer.put("phase",phase);answer.put("failure",failure);
        answer.put("journal",wal.snapshot());answer.put("indexSequence",index==null?0:index.sequence());answer.put("transaction",job==null?null:job.tx);
        answer.put("transactionState",job==null?"none":job.state);answer.put("sourceSaved",job!=null&&job.sourceSaved);answer.put("targetSaved",job!=null&&job.targetSaved);
        answer.put("paused",paused);answer.put("pauseRequested",pauseAt);answer.put("quarantined",FoodEndpointQuarantine.held(server));answer.put("completed",List.copyOf(results.values()));
        answer.put("saveWitness",witness.status());answer.put("saveAdmission",admission==null?null:admission.status());
        answer.put("saveHold",admission==null?null:admission.saveHoldStatus());
        answer.put("persistentRoutes",index==null?Map.of():index.routeHeads());
        answer.put("legacyStartupReads",legacyStartupReads);
        answer.put("persistentMigrations",index==null?Map.of():index.migrations());
        answer.put("migration",migration==null?lastMigration:migrationStatus(migration));
        answer.put("markerRetirement",retirement==null?lastRetirement:retirementStatus(retirement));
        answer.put("persistentMarkerRetirements",index==null?Map.of():index.retirements());
        answer.put("residentDeath",residentDeath==null?lastResidentDeath:residentDeathStatus(residentDeath));
        answer.put("persistentResidentDeaths",index==null?Map.of():index.deaths());answer.put("persistentTransactions",index==null?Map.of():index.transactions());
        answer.put("routeBinding",routeBindingStatus());
        answer.put("pendingRoutes",pendingRouteStatus());
        answer.put("birthHistoryCount",index==null?0:index.birthHistory().size());
        answer.put("releasedBirthIdentities",index==null?List.of():index.addressReleases().values().stream().map(r->Map.of(
                "endpoint",r.plan().marker().identity().endpointId(),"birthHead",r.plan().marker().birth().headHash(),
                "releaseOperation",r.releaseOperation(),"requiredWalSequence",r.requiredWalSequence())).toList());
        answer.put("rejectedSnapshots",rejectedSnapshots.status());answer.put("plannedPickup",plannedPickup());
        answer.put("binding",binding());
        answer.put("lastCompletedBinding",lastCompletedBinding);
        answer.put("pendingAnchor",pendingAnchorStatus());answer.put("anchorRecovery",anchorRecoveryStatus());
        answer.put("sourceRegistrations",sourceRegistrations.values().stream().map(FoodSourceBaselineRegistrationScope::status).toList());answer.put("sourceRegistration",anchorRecovery!=null&&anchorRecovery.registration!=null?sourceRegistrationStatus(anchorRecovery):lastSourceRegistration);answer.put("sourceRegistrationOwnerLifetime",sourceRegistrationOwnerLifetime.status());
        answer.put("pendingBirth",pendingBirthStatus());answer.put("birthRecovery",birthRecoveryStatus());
        answer.put("completedBirthRegistrations",List.copyOf(completedBirthRegistrations));
        answer.put("unfinishedBirths",index==null?0:index.births().keySet().stream().filter(id->index.endpoint(id)==null&&!index.birthHistorical(id)&&!index.birthAbandoned(id)).count());
        answer.put("unfinishedBirthIdentities",index==null?List.of():index.births().keySet().stream()
                .filter(id->index.endpoint(id)==null&&!index.birthHistorical(id)&&!index.birthAbandoned(id)).sorted().toList());
        answer.put("abandonedBirthIdentities",index==null?List.of():index.abandonedBirths().stream().sorted().toList());
        answer.put("abandonments",abandonments.values().stream().map(a->{
            var record=new LinkedHashMap<String,Object>();record.put("endpoint",a.endpoint);record.put("operation",a.operation);
            record.put("route",a.route);record.put("stage",a.stage);record.put("fence",a.fence);
            record.put("addressReleased",false);record.put("inventoryChanged",false);return record;
        }).toList());
        answer.put("cleanups",cleanups.values().stream().map(c->{
            var record=new LinkedHashMap<String,Object>();record.put("endpoint",c.plan.marker().identity().endpointId());
            record.put("operation",c.plan.marker().cancellationOperation());
            record.put("cleanupPlan",Map.of("marker",c.plan.marker(),"image",Map.of("digest",c.plan.image().digest(),
                    "bytesBase64",Base64.getEncoder().encodeToString(c.plan.image().bytes())),"route",c.plan.route()));
            record.put("watch",c.watch);record.put("saved",c.saved);record.put("queued",c.queued);
            record.put("cleanupFence",c.cleanupFence);record.put("stage",c.stage);
            record.put("releaseFence",c.releaseFence);record.put("releaseRecord",index.releaseFor(c.plan.marker()));
            record.put("addressReleased",c.stage.equals("ADDRESS_RELEASED"));record.put("inventoryChanged",false);return record;
        }).toList());
        answer.put("completedRegistrations",List.copyOf(completedRegistrations));
        answer.put("unfinishedRegistrations",index==null?0:index.endpoints().values().stream().filter(e->e.activeTransaction()==null&&!e.historical()).count());
        answer.put("unfinishedAnchorIdentities",index==null?List.of():index.endpoints().values().stream()
                .filter(e->e.activeTransaction()==null&&!e.historical()).map(e->e.receipt().identity().endpointId()).sorted().toList());
        answer.put("terminalRecovery","ordinary-active-parent-death-candidate; sealed-source-scatter-and-whole-food-child-pickup-candidates; active-child-death/active-source-break/item-move-merge-destroy-not-implemented");return answer;
    }
    private Object pendingAnchorStatus() {
        if(job==null||job.pendingAnchor==null)return null;
        var pending=job.pendingAnchor;var answer=new LinkedHashMap<String,Object>();
        answer.put("side",pending.source()?"source":"target");answer.put("before",pending.before());answer.put("receipt",pending.plan().receipt());
        answer.put("image",diagnosticImage(pending.plan().image()));answer.put("route",pending.route());answer.put("lastResult",job.anchorInstallResult);
        return answer;
    }
    private Object pendingBirthStatus() {
        if(job==null||job.pendingBirth==null)return null;
        var pending=job.pendingBirth;var answer=new LinkedHashMap<String,Object>();
        answer.put("side",pending.source()?"source":"target");answer.put("birth",pending.plan().birth());
        answer.put("image",diagnosticImage(pending.plan().image()));answer.put("route",pending.route());
        answer.put("watch",job.birthWatch);answer.put("saved",job.birthSaved);answer.put("queued",job.birthQueued);
        answer.put("lastResult",job.birthInstallResult);return answer;
    }
    private Object birthRecoveryStatus() {
        if(birthRecovery==null)return null;
        var current=birthRecovery;var answer=new LinkedHashMap<String,Object>();
        answer.put("endpoint",current.pending.plan().birth().identity().endpointId());answer.put("birth",current.pending.plan().birth());
        answer.put("image",diagnosticImage(current.pending.plan().image()));answer.put("route",current.pending.route());
        answer.put("watch",current.watch);answer.put("saved",current.saved);answer.put("queued",current.queued);
        answer.put("stage",current.stage);answer.put("lastResult",current.lastResult);return answer;
    }
    private Object anchorRecoveryStatus() {
        if(anchorRecovery==null)return null;var current=anchorRecovery;var answer=new LinkedHashMap<String,Object>();
        answer.put("endpoint",current.pending.plan().receipt().identity().endpointId());answer.put("receipt",current.pending.plan().receipt());
        answer.put("image",diagnosticImage(current.pending.plan().image()));answer.put("route",current.pending.route());
        answer.put("stage",current.stage);answer.put("watch",current.watch);answer.put("saved",current.saved);answer.put("queued",current.queued);
        answer.put("lastResult",current.lastResult);return answer;
    }
    private Map<String,Object> sourceRegistrationStatus(AnchorRecovery current){var out=new LinkedHashMap<String,Object>(current.registration.status());out.put("stage",current.stage);out.put("lastResult",current.lastResult);out.put("sequence",index.sequence());out.put("initialFence",current.initialFence);out.put("finalFence",current.finalFence);out.put("proof",current.proof);out.put("proofCapture",current.proofCapture==null?null:captureDiagnostic(current.proofCapture));out.put("nativeChunkBase64",current.proof==null?null:Base64.getEncoder().encodeToString(current.proof.actualSnapshot().bytes()));out.put("leaseHeld",current.observed.get()!=null&&current.lease!=null&&current.lease.covers(current.observed.get()));return out;}
    private Object binding() {
        if(job==null)return null;
        return Map.of("sourceLoaded",job.sourceLoaded,"targetLoaded",job.targetLoaded,
                "sourceObjectGeneration",job.sourceObjectGeneration,"targetObjectGeneration",job.targetObjectGeneration,
                "sourceLeaseMatchesLoaded",job.sourceLeaseMatchesLoaded,"targetLeaseMatchesLoaded",job.targetLeaseMatchesLoaded,
                "sourceRebinds",job.sourceRebinds,"targetRebinds",job.targetRebinds,"lastRebindFailure",job.lastRebindFailure);
    }
    private Object plannedPickup() {
        if(job==null||job.record==null)return null;
        var record=job.record;var answer=new LinkedHashMap<String,Object>();
        answer.put("transaction",job.tx);answer.put("quantity",record.quantity());answer.put("provider",job.provider);
        answer.put("sourceBefore",record.sourceBefore());answer.put("targetBefore",record.targetBefore());
        answer.put("sourceAfter",job.marker==null?null:job.marker.source());answer.put("targetAfter",job.marker==null?null:job.marker.target());
        answer.put("sourceBeforeImage",diagnosticImage(record.sourceBeforeImage()));
        answer.put("targetBeforeImage",diagnosticImage(record.targetBeforeImage()));
        answer.put("sourceAfterImage",diagnosticImage(record.sourceAfterImage()));
        answer.put("targetAfterImage",diagnosticImage(record.targetAfterImage()));return answer;
    }
    private static Object diagnosticImage(FoodInventoryImage image) {
        return Map.of("digest",image.digest(),"bytesBase64",Base64.getEncoder().encodeToString(image.bytes()));
    }
    private static void requireThread(MinecraftServer server){if(!server.isOnThread())throw new IllegalStateException("food-transaction-not-server-thread");}
}
