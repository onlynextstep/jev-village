package dev.zyzy.jev.city.durability;

import java.io.IOException;
import java.lang.ref.WeakReference;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CompletableFuture;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.storage.StorageKey;

/**
 * Explicit production-owner observations, separate from the development probe.
 * I/O hooks only capture immutable facts. The owner-thread drain verifies WAL
 * ancestry and saved inventory images; neither a high revision nor an absent
 * live entity establishes a saved endpoint or a negative proof.
 */
public final class FoodEndpointSaveWitness {
    private FoodEndpointSaveWitness() {}
    private static final int MAX_WORKERS = 16, MAX_WATCHES = 64, MAX_RECORDS = 64;
    private static final int MAX_NODES = 1024, MAX_HEADS = 64, MAX_SUBMISSIONS = 64, MAX_PENDING = 64;
    private static final int MAX_ENDPOINT_BYTES = 64 * 1024;
    private static final Map<Object, Registration> WORKERS = new WeakHashMap<>(), STORAGES = new WeakHashMap<>();
    private static final Map<Object, RegionLink> REGIONS = new WeakHashMap<>();
    private static final List<WeakReference<Session>> SESSIONS = new ArrayList<>();
    private static final ThreadLocal<WriteContext> CURRENT = new ThreadLocal<>();

    public record Route(String dimension, String storageType, int chunkX, int chunkZ) {
        public Route {
            if (dimension == null || dimension.length() > 193 || storageType == null
                    || storageType.isBlank() || storageType.length() > 128) throw invalid();
        }
    }
    public sealed interface Target permits Positive, Negative, BirthPositive, CancellationPositive, MigrationPositive, MigrationNegative, RetirementPositive, GroupPositive, GroupNegative {
        default FoodEndpointReceipt expected(){return null;}
        default FoodEndpointReceipt.Identity identity(){return expected().identity();}
        Route route();
    }
    public record Positive(FoodEndpointReceipt expected, Route route) implements Target {
        public Positive { validateTarget(expected, route); }
    }
    /** One real native write may prove many final items. The owner still checks forced plan, capture key and fence. */
    public record GroupPositive(Route route, FoodScatterGroupProjection.Scope members) implements Target {
        public GroupPositive {
            validateGroup(route,members);
            if(members.members().values().stream().anyMatch(member->member.finalOrigin()==null))throw invalid();
        }
        @Override public FoodEndpointReceipt.Identity identity(){throw new IllegalStateException("save-witness-group-has-no-single-identity");}
    }
    /** Absence covers all specified original UUIDs in the entire native entity tree, not merely projected heads. */
    public record GroupNegative(Route route, FoodScatterGroupProjection.Scope members, Set<UUID> absent, String expectedSnapshotDigest) implements Target {
        public GroupNegative {
            validateGroup(route,members);absent=Set.copyOf(absent);
            if(absent.isEmpty()||absent.size()>FoodScatterGroupProjection.MAX_MEMBERS||!members.members().keySet().containsAll(absent)||!hash(expectedSnapshotDigest))throw invalid();
        }
        @Override public FoodEndpointReceipt.Identity identity(){throw new IllegalStateException("save-witness-group-has-no-single-identity");}
    }
    public record BirthPositive(FoodEndpointBirth birth,Route route) implements Target {
        public BirthPositive { Objects.requireNonNull(birth);validateIdentityTarget(birth.identity(),route); }
        @Override public FoodEndpointReceipt.Identity identity(){return birth.identity();}
    }
    public record CancellationPositive(FoodBirthCancellation cancellation,Route route) implements Target {
        public CancellationPositive { Objects.requireNonNull(cancellation);validateIdentityTarget(cancellation.identity(),route); }
        @Override public FoodEndpointReceipt.Identity identity(){return cancellation.identity();}
    }
    /** Correlation only: the owner must verify the forced migration plan and current inventory. */
    public record MigrationPositive(FoodEndpointBirth birth, FoodEndpointReceipt expected, Route route,
                                    UUID rootUuid, UUID operation, long epoch, String planHash,
                                    FoodLegacyResidentRouteOrigin legacyOrigin) implements Target {
        public MigrationPositive(FoodEndpointBirth birth,FoodEndpointReceipt expected,Route route,UUID rootUuid,UUID operation,long epoch,String planHash){
            this(birth,expected,route,rootUuid,operation,epoch,planHash,null);
        }
        public MigrationPositive {
            validateTarget(expected,route);
            new FoodResidentMigrationMarker(birth,expected,rootUuid,operation,epoch,planHash,legacyOrigin);
        }
        public FoodResidentMigrationMarker marker(){return new FoodResidentMigrationMarker(birth,expected,rootUuid,operation,epoch,planHash,legacyOrigin);}
    }
    /** Metadata-only retirement correlation. The owner still verifies the forced plan, lease and scoped fence. */
    public record RetirementPositive(FoodEndpointBirth birth, FoodEndpointReceipt expected, FoodInventoryImage currentImage,
                                     Route route, UUID rootUuid, UUID migrationOperation, String retirementPlanHash,
                                     FoodLegacyResidentRouteOrigin legacyOrigin) implements Target {
        public RetirementPositive(FoodEndpointBirth birth,FoodEndpointReceipt expected,FoodInventoryImage currentImage,Route route,
                                  UUID rootUuid,UUID migrationOperation,String retirementPlanHash){
            this(birth,expected,currentImage,route,rootUuid,migrationOperation,retirementPlanHash,null);
        }
        public RetirementPositive {
            validateTarget(expected,route);
            FoodResidentRouteIdentity.requireScope(birth,legacyOrigin,expected);
            if(currentImage==null||currentImage.size()!=8
                    ||expected.phase()!=FoodEndpointReceipt.Phase.APPLIED||!expected.identity().endpointId().equals(rootUuid)
                    ||migrationOperation==null||birth!=null&&migrationOperation.equals(birth.operationId())
                    ||legacyOrigin!=null&&migrationOperation.equals(legacyOrigin.operationId())||migrationOperation.equals(expected.operationId())
                    ||migrationOperation.equals(expected.transactionId())||!hash(retirementPlanHash))throw invalid();
        }
    }
    /** Saved absence, not destruction or a new financial head. DEST_SAVED ancestry is checked by the owner. */
    public record MigrationNegative(FoodEndpointBirth birth, Route route, UUID rootUuid, UUID operation,
                                    long epoch, String planHash, long forcedDestSavedSequence,
                                    OrderedSaveAdmission.Kind captureKind, String admissionDigest,
                                    String expectedSnapshotDigest, FoodLegacyResidentRouteOrigin legacyOrigin) implements Target {
        public MigrationNegative(FoodEndpointBirth birth,Route route,UUID rootUuid,UUID operation,long epoch,String planHash,
                                 long forcedDestSavedSequence,OrderedSaveAdmission.Kind captureKind,String admissionDigest,String expectedSnapshotDigest){
            this(birth,route,rootUuid,operation,epoch,planHash,forcedDestSavedSequence,captureKind,admissionDigest,expectedSnapshotDigest,null);
        }
        public MigrationNegative {
            var identity=FoodResidentRouteIdentity.identity(birth,legacyOrigin);validateIdentityTarget(identity,route);
            long originSequence=birth!=null?birth.requiredWalSequence():legacyOrigin.requiredWalSequence();
            if(identity.kind()!=FoodEndpointReceipt.Kind.RESIDENT || !identity.endpointId().equals(rootUuid)
                    || operation==null || epoch<2 || !hash(planHash) || forcedDestSavedSequence<=originSequence
                    || captureKind==null || !hash(admissionDigest) || !hash(expectedSnapshotDigest))throw invalid();
        }
        @Override public FoodEndpointReceipt.Identity identity(){return FoodResidentRouteIdentity.identity(birth,legacyOrigin);}
    }
    /** The issuer must bind the actual capture digest to a forced terminal child manifest. */
    public record Negative(FoodEndpointReceipt expected, Route route, UUID childOperation,
                           long childWalSequence, String expectedSnapshotDigest) implements Target {
        public Negative {
            validateTarget(expected, route);
            if (childOperation == null || !childOperation.equals(expected.operationId())
                    || childWalSequence < expected.requiredWalSequence() || !hash(expectedSnapshotDigest)
                    || (expected.phase() != FoodEndpointReceipt.Phase.DESTROYED
                    && expected.phase() != FoodEndpointReceipt.Phase.SCATTERED)) throw invalid();
        }
    }
    public static final class Image {
        private final byte[] bytes;
        private final String digest;
        private Image(byte[] bytes) { this.bytes = bytes.clone(); this.digest = snapshotDigest(this.bytes); }
        public byte[] bytes() { return bytes.clone(); }
        public String digest() { return digest; }
        public int size() { return bytes.length; }
    }
    public record EndpointHead(FoodEndpointReceipt receipt,FoodEndpointBirth birth, FoodBirthCancellation cancellation,
                               FoodResidentMigrationMarker migration, Image endpointNbt) {
        public EndpointHead(FoodEndpointReceipt receipt,FoodEndpointBirth birth,FoodBirthCancellation cancellation,Image endpointNbt){this(receipt,birth,cancellation,null,endpointNbt);}
        public EndpointHead(FoodEndpointReceipt receipt,Image endpointNbt){this(receipt,null,null,endpointNbt);}
        public EndpointHead(FoodEndpointReceipt receipt,FoodEndpointBirth birth,Image endpointNbt){this(receipt,birth,null,endpointNbt);}
        public EndpointHead {
            Objects.requireNonNull(endpointNbt);
            if(receipt==null&&birth==null&&cancellation==null || cancellation!=null&&(receipt!=null||birth!=null) || receipt!=null&&birth!=null
                    &&(!receipt.identity().equals(birth.identity())||!receipt.journalId().equals(birth.journalId())))throw invalid();
            if(migration!=null){
                if(receipt==null||cancellation!=null||!migration.receipt().equals(receipt)||!Objects.equals(migration.birth(),birth))throw invalid();
                FoodResidentRouteIdentity.requireScope(birth,migration.legacyOrigin(),receipt);
            }
        }
        public FoodEndpointReceipt.Identity identity(){return receipt!=null?receipt.identity():birth!=null?birth.identity():cancellation.identity();}
    }
    public record Submitted(Route route, List<FoodEndpointReceipt> originalHeads,List<FoodEndpointBirth> originalBirths,
                            List<FoodBirthCancellation> originalCancellations, List<FoodResidentMigrationMarker> originalMarkers, String snapshotDigest,
                            boolean deletion, long startedAtWriteEpoch, long completedWriteEpoch, FoodScatterGroupProjection.Projection originalScatterItems,
                            FoodSaveAdmissionBridge.NativeCaptureStamp admissionCapture) {
        public Submitted(Route route,List<FoodEndpointReceipt> heads,List<FoodEndpointBirth> births,List<FoodBirthCancellation> cancellations,List<FoodResidentMigrationMarker> markers,String digest,boolean deletion,long started,long completed,FoodScatterGroupProjection.Projection scatter){
            this(route,heads,births,cancellations,markers,digest,deletion,started,completed,scatter,null);
        }
        public Submitted(Route route,List<FoodEndpointReceipt> heads,List<FoodEndpointBirth> births,List<FoodBirthCancellation> cancellations,List<FoodResidentMigrationMarker> markers,String digest,boolean deletion,long started,long completed){
            this(route,heads,births,cancellations,markers,digest,deletion,started,completed,FoodScatterGroupProjection.Projection.EMPTY);
        }
        public Submitted(Route route,List<FoodEndpointReceipt> heads,List<FoodEndpointBirth> births,List<FoodBirthCancellation> cancellations,String digest,boolean deletion,long started,long completed){
            this(route,heads,births,cancellations,List.of(),digest,deletion,started,completed);
        }
        public Submitted(Route route,List<FoodEndpointReceipt> originalHeads,String snapshotDigest,boolean deletion,long startedAtWriteEpoch,long completedWriteEpoch){
            this(route,originalHeads,List.of(),List.of(),snapshotDigest,deletion,startedAtWriteEpoch,completedWriteEpoch);
        }
        public Submitted(Route route,List<FoodEndpointReceipt> originalHeads,List<FoodEndpointBirth> originalBirths,String snapshotDigest,boolean deletion,long startedAtWriteEpoch,long completedWriteEpoch){
            this(route,originalHeads,originalBirths,List.of(),snapshotDigest,deletion,startedAtWriteEpoch,completedWriteEpoch);
        }
        public Submitted { originalHeads = List.copyOf(originalHeads);originalBirths=List.copyOf(originalBirths);originalCancellations=List.copyOf(originalCancellations);originalMarkers=List.copyOf(originalMarkers);Objects.requireNonNull(originalScatterItems); }
    }
    public record Candidate(UUID ownerSession, UUID watchId, Target target, EndpointHead written,
                            Image actualSnapshot, Submitted submitted, long writeEpoch, long syncEpoch,FoodScatterGroupProjection.Projection scatterGroup) {
        public Candidate(UUID ownerSession,UUID watchId,Target target,EndpointHead written,Image actualSnapshot,Submitted submitted,long writeEpoch,long syncEpoch){
            this(ownerSession,watchId,target,written,actualSnapshot,submitted,writeEpoch,syncEpoch,FoodScatterGroupProjection.Projection.EMPTY);
        }
    }
    public record Witness(Candidate candidate, String result) {}
    @FunctionalInterface public interface CoverageVerifier { boolean verify(Candidate candidate); }
    public record Status(UUID session, boolean closed, boolean blocked, int workers, int watched,
                         int pending, long writes, long syncs, long failures, String lastResult) {}

    private record Cell(int x, int y, int z) {}
    private record EntityNode(NbtCompound nbt, boolean passenger) {}
    private record Projection(Image snapshot, List<EndpointHead> heads, Set<UUID> entities,
                              Set<Cell> blockEntities, boolean deletion,FoodScatterGroupProjection.Projection scatterGroup) {
        Projection { heads = List.copyOf(heads); entities = Set.copyOf(entities); blockEntities = Set.copyOf(blockEntities);Objects.requireNonNull(scatterGroup); }
    }
    private record Written(Route route, Path region, long epoch, Projection projection, boolean success) {}
    private record Synced(long ticket, long epoch, List<Written> written, List<Submitted> submitted, Map<Path, Long> forces) {}
    private record RegionLink(WeakReference<Binding> binding, UUID generation, Path path) {}
    private static final class Registration {
        final WeakReference<Object> worker;
        final StorageKey key;
        final Path directory;
        final UUID generation = UUID.randomUUID();
        WeakReference<Binding> binding = new WeakReference<>(null);
        boolean everBound, retired;
        Registration(Object worker, StorageKey key, Path directory) {
            this.worker = new WeakReference<>(worker); this.key = key; this.directory = directory;
        }
    }
    private static final class Binding {
        final Session session;
        final Registration registration;
        boolean closing, overlap, syncRequestPending;
        long writeEpoch, syncEpoch, nextTicket;
        final Map<Long, Written> records = new LinkedHashMap<>();
        final Set<Long> failedChunks = new HashSet<>(), tickets = new HashSet<>();
        final List<SubmissionContext> pendingSubmissions = new ArrayList<>();
        final List<Submitted> completedSubmissions = new ArrayList<>();
        final Map<Path, Long> forces = new LinkedHashMap<>();
        final Map<Path, WeakReference<Object>> currentFiles = new LinkedHashMap<>();
        Synced ready;
        Binding(Session session, Registration registration) { this.session = session; this.registration = registration; }
        Route route(ChunkPos pos) { return new Route(registration.key.dimension().getValue().toString(), registration.key.type(), pos.x, pos.z); }
        boolean active() { return !closing && !registration.retired && !session.closed && !session.blocked; }
    }

    public static final class Session implements AutoCloseable {
        private final WeakReference<Object> owner;
        private final Thread ownerThread;
        private final Path root;
        private final CoverageVerifier verifier;
        private final UUID id = UUID.randomUUID();
        private final List<Binding> bindings = new ArrayList<>();
        private final Map<UUID, Target> watches = new LinkedHashMap<>();
        private final Map<UUID, Long> confirmedEpoch = new LinkedHashMap<>();
        private final ArrayDeque<Candidate> pending = new ArrayDeque<>();
        private volatile FoodScatterGroupProjection.Scope scatterScope=FoodScatterGroupProjection.Scope.EMPTY;
        private boolean closed, blocked;
        private long writes, syncs, failures;
        private String lastResult = "OPEN";
        private Session(Object owner, Path root, CoverageVerifier verifier) {
            this.owner = new WeakReference<>(owner); this.root = root; this.verifier = verifier; ownerThread = Thread.currentThread();
        }
        public UUID watchPositive(FoodEndpointReceipt expected, Route route) { return watch(new Positive(expected, route)); }
        public UUID watchGroupPositive(GroupPositive target){return watch(Objects.requireNonNull(target));}
        public UUID watchGroupNegative(GroupNegative target){return watch(Objects.requireNonNull(target));}
        /** Metadata only. Retain both exact provisional/final versions until old native writes have drained. */
        public void setScatterScope(FoodScatterGroupProjection.Scope scope){
            requireOwnerThread();Objects.requireNonNull(scope);
            synchronized(FoodEndpointSaveWitness.class){
                if(closed||blocked||owner.get()==null)throw new IllegalStateException("save-witness-owner-unavailable");
                scatterScope=scope;
            }
        }
        public UUID watchBirthPositive(FoodEndpointBirth birth,Route route){return watch(new BirthPositive(birth,route));}
        public UUID watchCancellationPositive(FoodBirthCancellation cancellation,Route route){return watch(new CancellationPositive(cancellation,route));}
        public UUID watchMigrationPositive(MigrationPositive target){return watch(target);}
        public UUID watchRetirementPositive(RetirementPositive target){return watch(Objects.requireNonNull(target));}
        public UUID watchMigrationNegative(MigrationNegative target){return watch(target);}
        public UUID watchNegative(Negative manifest) { return watch(Objects.requireNonNull(manifest)); }
        private UUID watch(Target target) {
            requireOwnerThread();
            synchronized (FoodEndpointSaveWitness.class) {
                if (closed || blocked || owner.get() == null) throw new IllegalStateException("save-witness-owner-unavailable");
                for (var watch : watches.entrySet()) if (watch.getValue().equals(target)) return watch.getKey();
                if (watches.size() >= MAX_WATCHES) { fail(this, "CAPACITY"); throw new IllegalStateException("save-witness-capacity"); }
                UUID id = UUID.randomUUID(); watches.put(id, target); return id;
            }
        }
        public void unwatch(UUID watchId) {
            requireOwnerThread();
            synchronized (FoodEndpointSaveWitness.class) {
                watches.remove(watchId); confirmedEpoch.remove(watchId);
                pending.removeIf(candidate -> candidate.watchId.equals(watchId));
                for (Binding binding : bindings) {
                    binding.records.values().removeIf(record -> !interested(binding, record.route));
                    binding.completedSubmissions.removeIf(submitted -> !interested(binding, submitted.route));
                    binding.forces.keySet().removeIf(path -> binding.records.values().stream().noneMatch(record -> record.region.equals(path)));
                }
            }
        }
        public int requestSync() {
            requireOwnerThread();
            List<Binding> copy;
            synchronized (FoodEndpointSaveWitness.class) {
                if (closed || blocked || owner.get() == null) return 0;
                copy = List.copyOf(bindings);
            }
            int count = 0;
            for (Binding binding : copy) {
                synchronized (FoodEndpointSaveWitness.class) {
                    // Includes admission waiting before a native observer ticket exists.
                    // External vanilla barriers still enter the normal overlap checks.
                    if (!binding.active() || binding.syncRequestPending) continue;
                    binding.syncRequestPending = true;
                }
                Object worker = binding.registration.worker.get();
                if (!(worker instanceof DurabilityStorageAccess.Worker access)) {
                    synchronized (FoodEndpointSaveWitness.class) {
                        binding.syncRequestPending = false; fail(this, "WORKER_UNAVAILABLE");
                    } continue;
                }
                try {
                    var requested = Objects.requireNonNull(access.jev$sync());
                    count++;
                    requested.whenComplete((unused, failure) -> {
                        synchronized (FoodEndpointSaveWitness.class) {
                            binding.syncRequestPending = false;
                            if (failure != null) fail(binding.session, "SYNC_REQUEST_FAILED");
                        }
                    });
                }
                catch (RuntimeException failure) {
                    synchronized (FoodEndpointSaveWitness.class) {
                        binding.syncRequestPending = false; fail(this, "SYNC_INVOKE_FAILED");
                    }
                }
            }
            return count;
        }
        /** The only place user verification code runs; never inside the observation monitor. */
        public List<Witness> drain(int maximum) {
            requireOwnerThread();
            if (maximum < 1 || maximum > MAX_PENDING) throw invalid();
            List<Witness> result = new ArrayList<>();
            for (int i = 0; i < maximum; i++) {
                Candidate candidate;
                synchronized (FoodEndpointSaveWitness.class) {
                    if (closed || blocked || owner.get() == null) break;
                    candidate = pending.poll(); if (candidate == null) break;
                    if (!candidate.target.equals(watches.get(candidate.watchId))) continue;
                    if (confirmedEpoch.getOrDefault(candidate.watchId, -1L) >= candidate.writeEpoch) continue;
                }
                boolean valid;
                try { valid = verifier.verify(candidate); }
                catch (RuntimeException failure) {
                    synchronized (FoodEndpointSaveWitness.class) { fail(this, "WAL_VERIFIER_FAILED"); }
                    break;
                }
                synchronized (FoodEndpointSaveWitness.class) {
                    if (closed || blocked || !candidate.target.equals(watches.get(candidate.watchId))) continue;
                    lastResult = valid ? "SYNCED" : "WAL_OR_IMAGE_REJECTED";
                    result.add(new Witness(candidate, lastResult));
                    if (valid) confirmedEpoch.put(candidate.watchId, candidate.writeEpoch);
                }
            }
            return List.copyOf(result);
        }
        public Status status() {
            synchronized (FoodEndpointSaveWitness.class) {
                return new Status(id, closed, blocked, bindings.size(), watches.size(), pending.size(), writes, syncs, failures, lastResult);
            }
        }
        /** Current native write correlation only; does not replace the owner's final scoped fence/authority checks. */
        public boolean isLatest(Candidate candidate){
            requireOwnerThread();
            synchronized(FoodEndpointSaveWitness.class){
                if(candidate==null||closed||blocked||!id.equals(candidate.ownerSession()))return false;
                for(var binding:bindings){
                    if(!binding.active())continue;
                    var written=binding.records.get(ChunkPos.toLong(candidate.target().route().chunkX(),candidate.target().route().chunkZ()));
                    if(written!=null&&written.route.equals(candidate.target().route())&&written.success
                            &&written.epoch==candidate.writeEpoch()&&written.projection.snapshot.digest.equals(candidate.actualSnapshot().digest())
                            &&binding.forces.getOrDefault(written.region,-1L)>=written.epoch&&binding.syncEpoch>=candidate.syncEpoch())return true;
                }
                return false;
            }
        }
        @Override public void close() {
            requireOwnerThread();
            synchronized (FoodEndpointSaveWitness.class) {
                closed = true; pending.clear();
                for (Binding binding : bindings) { binding.closing = true; binding.registration.retired = true; binding.ready = null; }
            }
        }
        private void requireOwnerThread() {
            if (Thread.currentThread() != ownerThread) throw new IllegalStateException("save-witness-owner-thread-required");
        }
    }

    public static synchronized Session open(Object owner, Path actualRoot, CoverageVerifier verifier) {
        Objects.requireNonNull(owner); Objects.requireNonNull(verifier);
        if (actualRoot == null || !actualRoot.isAbsolute()) throw invalid();
        Path root = actualRoot.normalize(); SESSIONS.removeIf(ref -> ref.get() == null);
        for (var reference : SESSIONS) {
            Session session = reference.get();
            if (session != null && !session.closed && (root.startsWith(session.root) || session.root.startsWith(root)))
                throw new IllegalStateException("save-witness-owner-scope-in-use");
        }
        Session session = new Session(owner, root, verifier); SESSIONS.add(new WeakReference<>(session));
        for (Registration registration : WORKERS.values())
            if (!registration.retired && registration.directory.startsWith(root)) bind(session, registration);
        return session;
    }
    public static synchronized void register(Object worker, Object storage, StorageKey key, Path directory) {
        Objects.requireNonNull(worker); Objects.requireNonNull(storage); Objects.requireNonNull(key); Objects.requireNonNull(directory);
        if (WORKERS.containsKey(worker) || STORAGES.containsKey(storage)) throw invalid();
        Registration registration = new Registration(worker, key, directory.toAbsolutePath().normalize());
        WORKERS.put(worker, registration); STORAGES.put(storage, registration);
        for (var reference : SESSIONS) {
            Session session = reference.get();
            if (session != null && !session.closed && registration.directory.startsWith(session.root)) { bind(session, registration); return; }
        }
    }
    private static void bind(Session session, Registration registration) {
        if (registration.everBound || session.bindings.size() >= MAX_WORKERS
                || session.bindings.stream().anyMatch(b -> b.registration.directory.equals(registration.directory))) {
            fail(session, "WORKER_OWNER_OR_CAPACITY"); return;
        }
        Binding binding = new Binding(session, registration); session.bindings.add(binding);
        registration.binding = new WeakReference<>(binding); registration.everBound = true;
    }
    private static Binding binding(Object worker) {
        Registration registration = WORKERS.get(worker); return registration == null ? null : registration.binding.get();
    }

    public static final class SubmissionContext {
        private final Binding binding;
        private final Route route;
        private final List<FoodEndpointReceipt> heads;
        private final List<FoodEndpointBirth> births;
        private final List<FoodBirthCancellation> cancellations;
        private final String digest;
        private final boolean deletion;
        private final long started;
        private final List<FoodResidentMigrationMarker> markers;
        private final FoodScatterGroupProjection.Projection scatterItems;
        private final FoodSaveAdmissionBridge.NativeCaptureStamp admissionCapture;
        private boolean returned;
        private SubmissionContext(Binding binding, Route route, Projection projection,FoodSaveAdmissionBridge.NativeCaptureStamp admissionCapture) {
            this.binding = binding; this.route = route;
            this.admissionCapture=admissionCapture;
            this.heads = projection.heads.stream().map(EndpointHead::receipt).filter(Objects::nonNull).toList();
            this.births=projection.heads.stream().map(EndpointHead::birth).filter(Objects::nonNull).toList();
            this.cancellations=projection.heads.stream().map(EndpointHead::cancellation).filter(Objects::nonNull).toList();
            this.markers=projection.heads.stream().map(EndpointHead::migration).filter(Objects::nonNull).toList();
            this.scatterItems=projection.scatterGroup;
            this.digest = projection.snapshot.digest; this.deletion = projection.deletion; this.started = binding.writeEpoch;
        }
    }
    /** Must surround the real native setResult, not a cancelled admission wrapper. */
    public static SubmissionContext submissionStarted(Object worker, ChunkPos pos, NbtCompound nbt) {
        Binding binding;
        synchronized (FoodEndpointSaveWitness.class) {
            binding = binding(worker);
            if (binding == null || !binding.active() || pos == null || !interested(binding, binding.route(pos))) return null;
        }
        Projection projected;
        try { projected = project(binding.registration.key, pos, nbt,binding.session.scatterScope); }
        catch (IOException | RuntimeException invalid) {
            synchronized (FoodEndpointSaveWitness.class) { fail(binding.session, "SUBMISSION_PROJECTION_INVALID"); } return null;
        }
        var admissionCapture=FoodSaveAdmissionBridge.currentNativeCapture(worker,pos);
        if(admissionCapture!=null&&(!admissionCapture.owner().dimension().equals(binding.registration.key.dimension().getValue().toString())
                ||!admissionCapture.owner().storageType().equals(binding.registration.key.type())
                ||admissionCapture.byteLength()!=projected.snapshot.bytes.length||!admissionCapture.snapshotDigest().equals(projected.snapshot.digest)
                ||(admissionCapture.kind()==OrderedSaveAdmission.Kind.DELETION)!=projected.deletion)){
            synchronized(FoodEndpointSaveWitness.class){fail(binding.session,"SUBMISSION_CAPTURE_MISMATCH");}return null;
        }
        synchronized (FoodEndpointSaveWitness.class) {
            if (!binding.active()) return null;
            if (binding.pendingSubmissions.size() + binding.completedSubmissions.size() >= MAX_SUBMISSIONS) {
                fail(binding.session, "CAPACITY"); return null;
            }
            SubmissionContext context = new SubmissionContext(binding, binding.route(pos), projected,admissionCapture);
            binding.pendingSubmissions.add(context); return context;
        }
    }
    public static CompletionStage<Void> submissionReturned(SubmissionContext context, CompletionStage<Void> future) {
        if (context == null) return future;
        synchronized (FoodEndpointSaveWitness.class) {
            if (!context.binding.active() || context.returned) return future;
            context.returned = true;
        }
        if (future == null) {
            submissionComplete(context, new IllegalStateException());
            return CompletableFuture.failedFuture(new IllegalStateException("save-witness-native-future-missing"));
        }
        // The native submit future exposed to admission includes this observation ACK.
        // CompletableFuture callback registration order alone cannot establish a happens-before.
        return future.whenComplete((unused, failure) -> submissionComplete(context, failure));
    }
    private static synchronized void submissionComplete(SubmissionContext context, Throwable failure) {
        Binding binding = context.binding;
        if (!binding.active() || !binding.pendingSubmissions.remove(context)) return;
        if (!interested(binding, context.route)) return;
        if (failure != null) { fail(binding.session, "SUBMISSION_FAILED"); return; }
        Written written = binding.records.get(ChunkPos.toLong(context.route.chunkX, context.route.chunkZ));
        if (written == null || !written.success || written.epoch <= context.started) {
            fail(binding.session, "SUBMISSION_WRITE_UNPAIRED"); return;
        }
        binding.completedSubmissions.add(new Submitted(context.route, context.heads,context.births,context.cancellations,context.markers, context.digest, context.deletion,
                context.started, written.epoch,context.scatterItems,context.admissionCapture));
    }

    public static final class WriteContext {
        private final Binding binding;
        private final Route route;
        private final Projection projection;
        private String result = "WRITE_DONE";
        private WriteContext(Binding binding, Route route, Projection projection) {
            this.binding = binding; this.route = route; this.projection = projection;
        }
    }
    public static WriteContext beginWrite(Object worker, ChunkPos pos, NbtCompound nbt) {
        Binding binding;
        synchronized (FoodEndpointSaveWitness.class) {
            binding = binding(worker);
            if (binding == null || !binding.active() || pos == null || !interested(binding, binding.route(pos))) return null;
        }
        Projection projected;
        try { projected = project(binding.registration.key, pos, nbt,binding.session.scatterScope); }
        catch (IOException | RuntimeException invalid) {
            synchronized (FoodEndpointSaveWitness.class) { fail(binding.session, "ACTUAL_PROJECTION_INVALID"); } return null;
        }
        WriteContext context = new WriteContext(binding, binding.route(pos), projected); CURRENT.set(context); return context;
    }
    public static synchronized void endWrite(WriteContext context, boolean success) {
        if (CURRENT.get() == context) CURRENT.remove();
        if (context == null || !context.binding.active()) return;
        Binding binding = context.binding;
        if (!interested(binding, context.route)) return;
        long chunk = ChunkPos.toLong(context.route.chunkX, context.route.chunkZ);
        if (!binding.records.containsKey(chunk) && binding.records.size() >= MAX_RECORDS) { fail(binding.session, "CAPACITY"); return; }
        Path region = binding.registration.directory.resolve("r." + (context.route.chunkX >> 5) + "." + (context.route.chunkZ >> 5) + ".mca");
        boolean valid = success && context.result.equals("WRITE_DONE");
        binding.records.put(chunk, new Written(context.route, region, ++binding.writeEpoch, context.projection, valid));
        binding.completedSubmissions.removeIf(submitted -> submitted.route.equals(context.route)
                && submitted.completedWriteEpoch < binding.writeEpoch);
        binding.session.writes++;
        if (!valid) { binding.failedChunks.add(chunk); fail(binding.session, success ? context.result : "WRITE_FAILED"); }
    }
    public static synchronized void regionWriting(Object file, Path path) {
        WriteContext context = CURRENT.get(); if (context == null || !context.binding.active()) return;
        Path normalized = path.toAbsolutePath().normalize(); Binding binding = context.binding;
        Path expected = binding.registration.directory.resolve("r." + (context.route.chunkX >> 5) + "." + (context.route.chunkZ >> 5) + ".mca");
        if (!expected.equals(normalized)) { context.result = "REGION_OWNER_MISMATCH"; return; }
        RegionLink old = REGIONS.get(file);
        if (old != null && (old.binding.get() != binding || !old.generation.equals(binding.registration.generation))) {
            context.result = "REGION_OWNER_MISMATCH"; return;
        }
        REGIONS.put(file, new RegionLink(new WeakReference<>(binding), binding.registration.generation, normalized));
        WeakReference<Object> current = binding.currentFiles.get(normalized);
        if (current != null && current.get() != file) binding.forces.remove(normalized);
        if (!binding.currentFiles.containsKey(normalized) && binding.currentFiles.size() >= MAX_RECORDS) {
            context.result = "CAPACITY"; return;
        }
        binding.currentFiles.put(normalized, new WeakReference<>(file));
    }
    public static synchronized void regionForced(Object file, Path path, boolean success) {
        RegionLink link = REGIONS.get(file); if (link == null) return;
        Binding binding = link.binding.get();
        if (binding == null || !binding.active() || !link.generation.equals(binding.registration.generation)
                || !link.path.equals(path.toAbsolutePath().normalize())) return;
        WeakReference<Object> current = binding.currentFiles.get(link.path);
        if (current == null || current.get() != file) return;
        if (!success) { binding.forces.remove(link.path); fail(binding.session, "FORCE_FAILED"); return; }
        if (binding.forces.size() >= MAX_RECORDS && !binding.forces.containsKey(link.path)) { fail(binding.session, "CAPACITY"); return; }
        binding.forces.put(link.path, binding.writeEpoch);
    }
    public static void externalWrite() { WriteContext context = CURRENT.get(); if (context != null) context.result = "UNSUPPORTED_EXTERNAL"; }
    public static synchronized long barrierStarted(Object worker, boolean sync) {
        Binding binding = binding(worker); if (!sync || binding == null || !binding.active()) return 0;
        if (binding.tickets.size() >= MAX_PENDING || binding.nextTicket == Long.MAX_VALUE) { fail(binding.session, "CAPACITY"); return 0; }
        long ticket = ++binding.nextTicket; binding.tickets.add(ticket);
        if (binding.tickets.size() > 1) { binding.overlap = true; binding.ready = null; binding.session.lastResult = "BARRIER_OVERLAP"; }
        return ticket;
    }
    public static synchronized void storageSynced(Object storage) {
        Registration registration = STORAGES.get(storage); Binding binding = registration == null ? null : registration.binding.get();
        if (binding == null || !binding.active()) return;
        if (binding.tickets.size() != 1 || binding.overlap) { binding.ready = null; binding.session.lastResult = "SYNC_UNPAIRED"; return; }
        binding.ready = new Synced(binding.tickets.iterator().next(), ++binding.syncEpoch,
                List.copyOf(binding.records.values()), List.copyOf(binding.completedSubmissions), Map.copyOf(binding.forces));
    }
    public static synchronized void barrierCompleted(Object worker, boolean sync, long ticket, Throwable failure) {
        Binding binding = binding(worker); if (!sync || binding == null || !binding.active() || ticket == 0) return;
        boolean overlap = binding.overlap;
        if (!binding.tickets.remove(ticket)) return;
        if (binding.tickets.isEmpty()) binding.overlap = false;
        if (failure != null) { binding.ready = null; fail(binding.session, "SYNC_FAILED"); return; }
        if (overlap || binding.ready == null || binding.ready.ticket != ticket) { binding.ready = null; binding.session.lastResult = "SYNC_UNOBSERVED"; return; }
        Synced ready = binding.ready; binding.ready = null; binding.session.syncs++;
        for (Written written : ready.written) {
            if (!written.success || binding.failedChunks.contains(ChunkPos.toLong(written.route.chunkX, written.route.chunkZ))
                    || ready.forces.getOrDefault(written.region, -1L) < written.epoch) continue;
            for (var watch : binding.session.watches.entrySet()) {
                Target target = watch.getValue();
                if (!target.route().equals(written.route) || binding.session.confirmedEpoch.getOrDefault(watch.getKey(), -1L) >= written.epoch) continue;
                boolean group=target instanceof GroupPositive||target instanceof GroupNegative;
                EndpointHead head = group?null:written.projection.heads.stream()
                        .filter(actual -> actual.identity().equals(target.identity())).findFirst().orElse(null);
                if(target instanceof GroupPositive positive&&!FoodScatterGroupProjection.matchesFinal(written.projection.scatterGroup,positive.members()))continue;
                if(target instanceof GroupNegative negative&&(!negative.expectedSnapshotDigest().equals(written.projection.snapshot.digest)
                        ||negative.absent().stream().anyMatch(written.projection.entities::contains)))continue;
                if (target instanceof Positive && (head == null||head.receipt==null)) continue;
                if(target instanceof BirthPositive birth&&(head==null||!birth.birth.equals(head.birth)))continue;
                if(target instanceof CancellationPositive cancellation&&(head==null||!cancellation.cancellation.equals(head.cancellation)))continue;
                if(target instanceof MigrationPositive migration&&!migrationMatches(migration,head))continue;
                if(target instanceof RetirementPositive retirement&&!retirementMatches(retirement,head))continue;
                if(target instanceof MigrationNegative migration&&!migrationAbsent(migration,written.projection))continue;
                if (target instanceof Negative negative && (!negative.expectedSnapshotDigest.equals(written.projection.snapshot.digest)
                        || !absent(negative.expected.identity(), written.projection))) continue;
                // Prefer the captured full snapshot or exact written head. This is
                // selection only: WAL coverage remains the owner's verification.
                List<Submitted> choices = ready.submitted.stream().sorted((left, right) ->
                        Integer.compare(submissionRank(right, written, head), submissionRank(left, written, head))).toList();
                for (Submitted submitted : choices) {
                    if (!submitted.route.equals(written.route) || submitted.completedWriteEpoch != written.epoch) continue;
                    if(group&&!submitted.snapshotDigest.equals(written.projection.snapshot.digest))continue;
                    if(target instanceof GroupPositive positive&&!FoodScatterGroupProjection.matchesFinal(submitted.originalScatterItems,positive.members()))continue;
                    if (target instanceof Positive && submitted.originalHeads.stream().noneMatch(receipt -> receipt.identity().equals(target.expected().identity()))) continue;
                    if(target instanceof BirthPositive birth&&!submitted.originalBirths.contains(birth.birth))continue;
                    if(target instanceof CancellationPositive cancellation&&!submitted.originalCancellations.contains(cancellation.cancellation))continue;
                    if(target instanceof MigrationPositive migration&&(!submitted.originalMarkers.contains(migration.marker())
                            ||!birthEvidenceMatches(migration.birth,migration.legacyOrigin,migration.identity(),submitted.originalBirths)
                            ||!submitted.originalHeads.contains(migration.expected)
                            ||migration.legacyOrigin!=null&&!submitted.snapshotDigest.equals(written.projection.snapshot.digest)))continue;
                    if(target instanceof RetirementPositive retirement&&(!birthEvidenceMatches(retirement.birth,retirement.legacyOrigin,retirement.identity(),submitted.originalBirths)
                            ||!submitted.originalHeads.contains(retirement.expected)
                            ||submitted.originalMarkers.stream().anyMatch(marker->marker.receipt().identity().equals(retirement.identity()))
                            ||!submitted.snapshotDigest.equals(written.projection.snapshot.digest)))continue;
                    if(target instanceof MigrationNegative&&!submitted.snapshotDigest.equals(written.projection.snapshot.digest))continue;
                    if (target instanceof Negative && !submitted.snapshotDigest.equals(written.projection.snapshot.digest)) continue;
                    if (binding.session.pending.size() >= MAX_PENDING) { fail(binding.session, "CAPACITY"); return; }
                    binding.session.pending.add(new Candidate(binding.session.id, watch.getKey(), target, head,
                            written.projection.snapshot, submitted, written.epoch, ready.epoch,written.projection.scatterGroup)); break;
                }
            }
        }
        // Keep successful facts for this exact write until its snapshot is replaced:
        // an earlier fence without force must not prevent a later proper fence.
    }
    public static synchronized void closing(Object worker) {
        Registration registration = WORKERS.get(worker); if (registration == null) return;
        registration.retired = true; Binding binding = registration.binding.get();
        if (binding != null) { binding.closing = true; binding.ready = null; }
    }

    private static boolean absent(FoodEndpointReceipt.Identity identity, Projection projection) {
        return identity.kind() == FoodEndpointReceipt.Kind.BARREL
                ? !projection.blockEntities.contains(new Cell(identity.x(), identity.y(), identity.z()))
                : !projection.entities.contains(identity.endpointId());
    }
    private static boolean retirementMatches(RetirementPositive target,EndpointHead head) {
        if(head==null||head.migration!=null||head.cancellation!=null||!Objects.equals(target.birth,head.birth)||!target.expected.equals(head.receipt))return false;
        try {
            var node=FoodSaveAdmissionBridge.decode(head.endpointNbt.bytes());
            if(node.contains(FoodResidentMigrationMarker.TAG)||!node.containsUuid("UUID")||!target.rootUuid.equals(node.getUuid("UUID"))
                    ||node.contains("Passengers")&&(!(node.get("Passengers") instanceof NbtList passengers)||!passengers.isEmpty()))return false;
            // This is verification of the immutable endpoint bytes, never replacement or normalization of the native capture.
            var list=new NbtList();list.add(node);var chunk=new NbtCompound();chunk.put("Entities",list);
            chunk.putIntArray("Position",new int[]{target.route.chunkX,target.route.chunkZ});
            var projection=FoodEndpointSnapshot.capture(target.route.dimension,"entities",target.route.chunkX,target.route.chunkZ,
                    FoodSaveAdmissionBridge.encodeNative(chunk),false);
            if(target.legacyOrigin!=null)FoodResidentRouteIdentity.requireNativeIdentity(null,target.legacyOrigin,target.expected,node);
            FoodResidentRouteIdentity.requireProjection(target.birth,target.legacyOrigin,target.expected,projection,target.currentImage);
            return true;
        }catch(IOException|RuntimeException rejected){return false;}
    }
    private static boolean migrationMatches(MigrationPositive target,EndpointHead head){
        if(head==null||!target.marker().equals(head.migration)||!Objects.equals(target.birth,head.birth)||!target.expected.equals(head.receipt))return false;
        // Fresh targets retain their existing owner-controlled full-image verification.
        // Legacy identity additionally requires a real complete native image and no borrowed birth.
        if(target.legacyOrigin==null)return true;
        try{
            var node=FoodSaveAdmissionBridge.decode(head.endpointNbt.bytes());
            FoodResidentRouteIdentity.requireNativeIdentity(null,target.legacyOrigin,target.expected,node);
            var list=new NbtList();list.add(node);var chunk=new NbtCompound();chunk.put("Entities",list);
            chunk.putIntArray("Position",new int[]{target.route.chunkX,target.route.chunkZ});
            var projection=FoodEndpointSnapshot.capture(target.route.dimension,"entities",target.route.chunkX,target.route.chunkZ,
                    FoodSaveAdmissionBridge.encodeNative(chunk),false);
            if(projection.endpoints().size()!=1)return false;
            FoodResidentRouteIdentity.requireProjection(null,target.legacyOrigin,target.expected,projection,projection.endpoints().getFirst().image());
            return true;
        }catch(IOException|RuntimeException rejected){return false;}
    }
    private static boolean birthEvidenceMatches(FoodEndpointBirth birth,FoodLegacyResidentRouteOrigin legacy,
            FoodEndpointReceipt.Identity identity,List<FoodEndpointBirth> originalBirths){
        if((birth==null)==(legacy==null))return false;
        return birth!=null?originalBirths.contains(birth):originalBirths.stream().noneMatch(other->other.identity().equals(identity));
    }
    private static boolean migrationAbsent(MigrationNegative target,Projection projection){
        if(projection.entities.contains(target.rootUuid)||projection.entities.contains(target.identity().endpointId())
                ||!target.expectedSnapshotDigest.equals(projection.snapshot.digest))return false;
        OrderedSaveAdmission.Kind actual=projection.deletion?OrderedSaveAdmission.Kind.DELETION:
                projection.entities.isEmpty()?OrderedSaveAdmission.Kind.EMPTY_ENTITY_CHUNK:OrderedSaveAdmission.Kind.SNAPSHOT;
        return actual==target.captureKind && target.admissionDigest.equals(admissionDigest(actual,projection.snapshot.bytes));
    }
    /** Same kind-prefixed digest as OrderedSaveAdmission; distinct from raw snapshotDigest. */
    public static String admissionDigest(OrderedSaveAdmission.Kind kind,byte[] bytes){
        Objects.requireNonNull(kind);Objects.requireNonNull(bytes);
        try{var digest=MessageDigest.getInstance("SHA-256");digest.update((byte)kind.ordinal());return HexFormat.of().formatHex(digest.digest(bytes));}
        catch(NoSuchAlgorithmException impossible){throw new IllegalStateException("sha256-unavailable");}
    }
    private static int submissionRank(Submitted submitted, Written written, EndpointHead head) {
        if (submitted.snapshotDigest.equals(written.projection.snapshot.digest)) return 2;
        return head != null && (head.receipt!=null&&submitted.originalHeads.contains(head.receipt)
                ||head.birth!=null&&submitted.originalBirths.contains(head.birth)
                ||head.cancellation!=null&&submitted.originalCancellations.contains(head.cancellation)) ? 1 : 0;
    }
    private static boolean interested(Binding binding, Route route) {
        return binding.session.watches.values().stream().anyMatch(target -> target.route().equals(route));
    }
    private static Projection project(StorageKey key, ChunkPos pos, NbtCompound nbt,FoodScatterGroupProjection.Scope scatterScope) throws IOException {
        if (pos == null) throw invalid();
        if (nbt == null) return new Projection(new Image(new byte[0]), List.of(), Set.of(), Set.of(), true,FoodScatterGroupProjection.Projection.EMPTY);
        byte[] full = FoodSaveAdmissionBridge.encodeNative(nbt);
        // Heads and absence facts come from the same owned bytes, never a second
        // read of the caller's mutable compound after its snapshot was captured.
        nbt = FoodSaveAdmissionBridge.decode(full);
        List<EndpointHead> heads = new ArrayList<>(); Set<UUID> entities = new HashSet<>(); Set<Cell> blocks = new HashSet<>();
        var scatterItems=new LinkedHashMap<UUID,FoodScatterGroupProjection.Item>();
        if ("entities".equals(key.type())) {
            if (!nbt.contains("Position", 11)) throw invalid();
            int[] actualPosition = nbt.getIntArray("Position");
            if (actualPosition.length != 2 || actualPosition[0] != pos.x || actualPosition[1] != pos.z) throw invalid();
            if (!(nbt.get("Entities") instanceof NbtList list)) throw invalid();
            projectList(list, key, pos, true, heads, entities, blocks,scatterScope,scatterItems);
        } else if (nbt.contains("block_entities")) {
            if (!(nbt.get("block_entities") instanceof NbtList list)) throw invalid();
            projectList(list, key, pos, false, heads, entities, blocks,scatterScope,scatterItems);
        }
        if (heads.size() > MAX_HEADS) throw invalid();
        var identities = new HashSet<FoodEndpointReceipt.Identity>();
        for (EndpointHead head : heads) if (!identities.add(head.identity())) throw invalid();
        return new Projection(new Image(full), heads, entities, blocks, false,new FoodScatterGroupProjection.Projection(scatterItems));
    }
    private static void projectList(NbtList list, StorageKey key, ChunkPos pos, boolean entity,
                                    List<EndpointHead> heads, Set<UUID> entities, Set<Cell> blocks,
                                    FoodScatterGroupProjection.Scope scatterScope,Map<UUID,FoodScatterGroupProjection.Item> scatterItems) throws IOException {
        int totalBound=MAX_NODES+(entity?scatterScope.members().size():0);
        if (list.size() > totalBound || (!list.isEmpty() && list.getHeldType() != 10)) throw invalid();
        ArrayDeque<EntityNode> nodes = new ArrayDeque<>();
        for (int i = 0; i < list.size(); i++) nodes.add(new EntityNode(list.getCompound(i), false));
        int visited = 0,ordinaryVisited=0;
        while (!nodes.isEmpty()) {
            EntityNode entry = nodes.remove(); NbtCompound node = entry.nbt;
            if (++visited > totalBound) throw invalid();
            if (entity) {
                if (!node.containsUuid("UUID") || !entities.add(node.getUuid("UUID"))) throw invalid();
                if (node.contains("Passengers")) {
                    if (!(node.get("Passengers") instanceof NbtList passengers) || passengers.size() > totalBound
                            || (!passengers.isEmpty() && passengers.getHeldType() != 10)
                            || visited + nodes.size() + passengers.size() > totalBound) throw invalid();
                    for (int i = 0; i < passengers.size(); i++) nodes.add(new EntityNode(passengers.getCompound(i), true));
                }
            } else {
                for (String axis : List.of("x", "y", "z")) if (!node.contains(axis, 3)) throw invalid();
                if (!blocks.add(new Cell(node.getInt("x"), node.getInt("y"), node.getInt("z")))) throw invalid();
            }
            boolean scatter=entity&&(node.contains(FoodScatterItemOrigin.TAG)||scatterScope.member(node.getUuid("UUID"))!=null);
            if(scatter){
                var route=new Route(key.dimension().getValue().toString(),key.type(),pos.x,pos.z);
                var item=FoodScatterGroupProjection.project(node,route,scatterScope,entry.passenger);
                if(scatterItems.put(item.origin().childUuid(),item)!=null||scatterItems.size()>FoodScatterGroupProjection.MAX_REGISTERED)throw invalid();
                continue;
            }
            if(++ordinaryVisited>MAX_NODES||node.contains(FoodScatterItemOrigin.TAG))throw invalid();
            if (!node.contains(FoodEndpointReceipt.TAG)&&!node.contains(FoodEndpointBirth.TAG)&&!node.contains(FoodBirthCancellation.TAG)&&!node.contains(FoodResidentMigrationMarker.TAG)) continue;
            FoodEndpointReceipt receipt = node.contains(FoodEndpointReceipt.TAG)?FoodEndpointReceipt.fromNbt(node.get(FoodEndpointReceipt.TAG)):null;
            FoodEndpointBirth birth=node.contains(FoodEndpointBirth.TAG)?FoodEndpointBirth.fromNbt(node.get(FoodEndpointBirth.TAG)):null;
            FoodBirthCancellation cancellation=node.contains(FoodBirthCancellation.TAG)?FoodBirthCancellation.fromNbt(node.get(FoodBirthCancellation.TAG)):null;
            FoodResidentMigrationMarker migration=node.contains(FoodResidentMigrationMarker.TAG)?FoodResidentMigrationMarker.fromNbt(node.get(FoodResidentMigrationMarker.TAG)):null;
            if(migration!=null){
                if(receipt==null||cancellation!=null||!Objects.equals(migration.birth(),birth)||!migration.receipt().equals(receipt)||entry.passenger)throw invalid();
                FoodResidentRouteIdentity.requireScope(birth,migration.legacyOrigin(),receipt);
                if(migration.legacyOrigin()!=null)FoodResidentRouteIdentity.requireNativeIdentity(birth,migration.legacyOrigin(),receipt,node);
            }
            if(migration!=null&&node.contains("Passengers")&&(!(node.get("Passengers") instanceof NbtList passengers)||!passengers.isEmpty()))throw invalid();
            if(cancellation!=null&&(receipt!=null||birth!=null))throw invalid();
            if(receipt!=null&&birth!=null&&(!receipt.identity().equals(birth.identity())||!receipt.journalId().equals(birth.journalId())))throw invalid();
            var identity = receipt!=null?receipt.identity():birth!=null?birth.identity():cancellation.identity();
            if (!identity.dimension().equals(key.dimension().getValue().toString())) throw invalid();
            if (entity) {
                String expected = identity.kind() == FoodEndpointReceipt.Kind.RESIDENT ? "minecraft:villager" : "minecraft:item";
                if (identity.kind() == FoodEndpointReceipt.Kind.BARREL || !node.getString("id").equals(expected)
                        || !node.getUuid("UUID").equals(identity.endpointId())) throw invalid();
                if (!(node.get("Pos") instanceof NbtList coordinates) || coordinates.size() != 3
                        || coordinates.getHeldType() != 6) throw invalid();
                for (int axis = 0; axis < 3; axis++) if (!Double.isFinite(coordinates.getDouble(axis))) throw invalid();
                // Passenger entities are physically serialized inside the root
                // vehicle's chunk; the owner must issue that explicit save route.
                if (!entry.passenger && ((int)Math.floor(coordinates.getDouble(0) / 16.0) != pos.x
                        || (int)Math.floor(coordinates.getDouble(2) / 16.0) != pos.z)) throw invalid();
            } else if (identity.kind() != FoodEndpointReceipt.Kind.BARREL || !node.getString("id").equals("minecraft:barrel")
                    || node.getInt("x") != identity.x() || node.getInt("y") != identity.y() || node.getInt("z") != identity.z()
                    || (identity.x() >> 4) != pos.x || (identity.z() >> 4) != pos.z) throw invalid();
            byte[] bytes = FoodSaveAdmissionBridge.encodeNative(node);
            if (bytes.length > MAX_ENDPOINT_BYTES || heads.size() >= MAX_HEADS) throw invalid();
            heads.add(new EndpointHead(receipt,birth,cancellation,migration, new Image(bytes)));
        }
    }
    public static String snapshotDigest(byte[] actualBytes) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(actualBytes)); }
        catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException("sha256-unavailable"); }
    }
    private static void validateTarget(FoodEndpointReceipt expected, Route route) {
        Objects.requireNonNull(expected);validateIdentityTarget(expected.identity(),route);
    }
    private static void validateGroup(Route route,FoodScatterGroupProjection.Scope members){
        if(route==null||members==null||!"entities".equals(route.storageType())||members.members().isEmpty()
                ||members.members().size()>FoodScatterGroupProjection.MAX_MEMBERS
                ||members.members().values().stream().anyMatch(member->!member.route().equals(route)))throw invalid();
    }
    private static void validateIdentityTarget(FoodEndpointReceipt.Identity identity,Route route) {
        Objects.requireNonNull(route);
        if (!identity.dimension().equals(route.dimension)) throw invalid();
        if (identity.kind() == FoodEndpointReceipt.Kind.BARREL) {
            if (!"chunk".equals(route.storageType) || route.chunkX != (identity.x() >> 4)
                    || route.chunkZ != (identity.z() >> 4)) throw invalid();
        } else if (!"entities".equals(route.storageType)) throw invalid();
    }
    private static boolean hash(String value) { return value != null && value.matches("[0-9a-f]{64}"); }
    private static IllegalArgumentException invalid() { return new IllegalArgumentException("save-witness-invalid"); }
    private static void fail(Session session, String result) {
        session.blocked = true; session.failures++; session.lastResult = result;
    }
}
