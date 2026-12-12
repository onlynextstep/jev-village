package dev.zyzy.jev.city.durability;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.ref.WeakReference;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.Executor;
import java.util.function.Supplier;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtSizeTracker;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.storage.StorageKey;

/**
 * Explicit owner opt-in only. Admission is not a write/force witness and does not
 * authorize anything itself. The map transaction owner opts in on development test maps only.
 */
public final class FoodSaveAdmissionBridge {
    private FoodSaveAdmissionBridge() {}
    static final int MAX_WORKERS = 16, MAX_CAPTURES = 16;
    static final int MAX_SNAPSHOT_BYTES = 2 * 1024 * 1024;
    static final int MAX_WORKER_BYTES = 8 * 1024 * 1024;
    // Metadata-only native future tracking covers the ordinary 23x23 spawn save
    // batch plus margin; this does not enlarge deferred NBT/capture byte budgets.
    static final int MAX_PENDING_SUBMISSIONS = 4096;
    // One opt-in development hold, never a new admission budget or writable snapshot source.
    static final int MAX_HOLD_DIAGNOSTIC_BYTES = 64 * 1024;
    private static final Map<Object, Registration> WORKERS = new WeakHashMap<>();
    private static final List<WeakReference<Session>> SESSIONS = new ArrayList<>();
    private static final ThreadLocal<ArrayDeque<Bypass>> BYPASS = new ThreadLocal<>();
    private static final ThreadLocal<NativeSubmission> NATIVE_SUBMISSION = new ThreadLocal<>();
    private record NativeSubmission(Object worker, NativeCaptureStamp stamp) { }
    /** Exact admitted capture correlation at the synchronous native setResult entry.
     * This metadata is neither a durable intent nor a write/force proof. */
    public record NativeCaptureStamp(OrderedSaveAdmission.Owner owner, OrderedSaveAdmission.Chunk chunk,
            UUID transaction, long captureSequence, OrderedSaveAdmission.Kind kind, int byteLength,
            String admissionDigest, String snapshotDigest) {
        public NativeCaptureStamp {
            Objects.requireNonNull(owner); Objects.requireNonNull(chunk); Objects.requireNonNull(transaction); Objects.requireNonNull(kind);
            if(captureSequence<1||byteLength<0||byteLength>MAX_SNAPSHOT_BYTES||!hash(admissionDigest)||!hash(snapshotDigest))throw error("NATIVE_CAPTURE_STAMP_INVALID");
        }
        private static boolean hash(String s){return s!=null&&s.matches("[0-9a-f]{64}");}
    }
    public static NativeCaptureStamp currentNativeCapture(Object worker, ChunkPos pos) {
        var context=NATIVE_SUBMISSION.get();
        return context!=null&&context.worker()==worker&&pos!=null&&context.stamp().chunk().x()==pos.x
                &&context.stamp().chunk().z()==pos.z?context.stamp():null;
    }
    private static final ThreadLocal<FaultNotifications> FAULT_NOTIFICATIONS=new ThreadLocal<>();
    private static final class FaultNotifications {
        int depth;boolean flushing;
        final java.util.Set<FoodSourceRegistrationOwnerLifetime> pending=new java.util.LinkedHashSet<>();
    }
    /** Nested callbacks accumulate notices until all enclosing bridge monitors exit. */
    static final class FaultNotificationBoundary implements AutoCloseable {
        private final FaultNotifications notifications;private boolean closed;
        private FaultNotificationBoundary(FaultNotifications notifications){this.notifications=notifications;notifications.depth++;}
        @Override public void close(){
            if(closed)return;closed=true;
            if(FAULT_NOTIFICATIONS.get()!=notifications)throw error("FAULT_NOTIFICATION_THREAD");
            if(--notifications.depth!=0||notifications.flushing)return;
            notifications.flushing=true;
            try{
                // Draining a failed owner can synchronously fault the bridge's
                // dependent native futures. Their nested notices re-enter this
                // set, not the call stack. Sticky owners admit no new tickets;
                // only the existing bounded permit/native obligations drain.
                while(!notifications.pending.isEmpty()){
                    var pending=List.copyOf(notifications.pending);notifications.pending.clear();
                    for(var lifetime:pending)lifetime.abort(lifetime.failureCause());
                }
            }finally{notifications.flushing=false;FAULT_NOTIFICATIONS.remove();}
        }
    }
    static FaultNotificationBoundary enterFaultNotificationBoundary(){
        var notifications=FAULT_NOTIFICATIONS.get();
        if(notifications==null){notifications=new FaultNotifications();FAULT_NOTIFICATIONS.set(notifications);}
        return new FaultNotificationBoundary(notifications);
    }
    private static void queueFaultNotification(FoodSourceRegistrationOwnerLifetime lifetime){
        var notifications=FAULT_NOTIFICATIONS.get();
        if(notifications==null||notifications.depth<=0)throw error("FAULT_NOTIFICATION_BOUNDARY_REQUIRED");
        notifications.pending.add(lifetime);
    }
    public enum Operation { WRITE, BARRIER }
    private record Bypass(Object worker, Operation operation) {}

    @FunctionalInterface
    public interface Authorizer {
        CompletionStage<OrderedSaveAdmission.Permit> authorize(OrderedSaveAdmission.Capture capture);
        /** Capture-time immutable scope; asynchronous validation must not read a later enrollment/route. */
        default Authorizer freeze(){return this;}
        /** Only a trusted immutable capture scope may exclude unrelated native storage traffic. */
        default boolean requiresAdmission(String dimension,String type,int chunkX,int chunkZ,NbtCompound nbt){return true;}
    }
    /** Implemented by the storage Mixin, never by a static strong worker registry. */
    public interface NativeWorker {
        CompletableFuture<Void> jev$admissionOriginalSet(ChunkPos pos, NbtCompound nbt);
        CompletableFuture<Void> jev$admissionOriginalBarrier(boolean sync);
    }
    public static final class BridgeException extends RuntimeException {
        private final String token;
        private BridgeException(String token) { super(token); this.token = token; }
        public String token() { return token; }
    }
    public record Fault(String token, UUID workerGeneration, int chunkX, int chunkZ) {}
    public record WorkerStatus(UUID generation, String dimension, String storageType,
                               boolean nativeClosed, boolean captureCutOff, OrderedSaveAdmission.Status admission) {}
    public record Status(UUID session, boolean preparingClose, boolean released, long failures,
                         Fault firstFault, List<WorkerStatus> workers) {}
    public record SaveHoldEvent(long sequence,String event,long nanos) {}
    /** Development diagnostics only: nativeAck is a submit/observer ACK, never force proof. */
    public record SaveHoldStatus(UUID id,UUID session,UUID workerGeneration,String dimension,String storageType,
                                 int chunkX,int chunkZ,String stage,Long captureSequence,String digest,Long forcedJournalSequence,
                                 boolean held,boolean resumed,boolean nativeStarted,boolean nativeAck,String error,
                                 List<SaveHoldEvent> trace,String kind,int byteLength,String snapshotDigest,byte[] bytes) {
        public SaveHoldStatus {trace=List.copyOf(trace);bytes=bytes==null?null:bytes.clone();}
        @Override public byte[] bytes(){return bytes==null?null:bytes.clone();}
    }
    private static final long SAVE_HOLD_NANOS=TimeUnit.SECONDS.toNanos(45);
    private static final class SaveHold {
        final UUID id=UUID.randomUUID(),generation;
        final String dimension,type,stage;
        final int x,z;
        final long armedNanos=System.nanoTime();
        final CompletableFuture<Void> resume=new CompletableFuture<>();
        final List<SaveHoldEvent> trace=new ArrayList<>();
        Long captureSequence;
        String captureDigest;
        String kind,snapshotDigest;
        int byteLength;
        byte[] diagnosticBytes;
        Long forcedSequence;
        boolean held,resumed,nativeStarted,nativeAck;
        String error;
        SaveHold(Registration registration,int x,int z,String stage){
            generation=registration.generation;dimension=registration.key.dimension().getValue().toString();type=registration.key.type();
            this.x=x;this.z=z;this.stage=stage;event("ARMED");
        }
        void event(String event){if(trace.size()<8)trace.add(new SaveHoldEvent(trace.size()+1,event,System.nanoTime()));}
        boolean scope(OrderedSaveAdmission.Capture c){return generation.equals(c.owner().session())&&dimension.equals(c.owner().dimension())
                &&type.equals(c.owner().storageType())&&x==c.chunk().x()&&z==c.chunk().z();}
        boolean matches(OrderedSaveAdmission.Capture c){return captureSequence!=null&&captureSequence==c.sequence()
                &&captureDigest.equals(c.digest())&&scope(c);}
    }
    /** Native queue cutoff/sync only. Not a WAL receipt, clean-tag proof or permission to release an asset. */
    public record EpochFence(UUID session,UUID workerGeneration,String dimension,String storageType,
                             long epoch,long submissionSequence,Integer chunkX,Integer chunkZ) {
        public EpochFence(UUID session,UUID workerGeneration,String dimension,String storageType,long epoch,long submissionSequence){
            this(session,workerGeneration,dimension,storageType,epoch,submissionSequence,null,null);
        }
        public EpochFence {
            if((chunkX==null)!=(chunkZ==null))throw new IllegalArgumentException("epoch-fence-scope-invalid");
        }
    }
    /** gateCaptureSequence is the gate's capture watermark, never the native submission sequence. */
    public record ScopedCaptureCut(long gateCaptureSequence,CompletionStage<EpochFence> completion){
        public ScopedCaptureCut{if(gateCaptureSequence<0)throw new IllegalArgumentException("capture-cut-invalid");Objects.requireNonNull(completion);}
    }

    private static final class Registration {
        final WeakReference<Object> worker;
        final StorageKey key;
        final Path directory;
        final UUID generation = UUID.randomUUID();
        WeakReference<Binding> binding = new WeakReference<>(null);
        boolean everBound, nativeClosed;
        Registration(Object worker, StorageKey key, Path directory) {
            this.worker = new WeakReference<>(worker); this.key = key; this.directory = directory;
        }
    }

    public static final class Session {
        private final WeakReference<Object> owner;
        private final Path root;
        private final UUID id = UUID.randomUUID();
        private final Authorizer authorizer;
        private final FoodSourceRegistrationOwnerLifetime sourceOwner;
        private final Executor executor;
        private final List<Binding> bindings = new ArrayList<>();
        private boolean preparingClose, released;
        private long failures;
        private Fault firstFault;
        private CompletableFuture<Void> closeFuture;
        private SaveHold saveHold;
        private Session(Object owner, Path root, Authorizer authorizer,FoodSourceRegistrationOwnerLifetime sourceOwner,Executor executor) {
            this.owner = new WeakReference<>(owner); this.root = root; this.authorizer = authorizer;this.sourceOwner=sourceOwner;this.executor=Objects.requireNonNull(executor);
        }

        private synchronized void bind(Registration registration) {
            // The scope fault binds this new worker too, so it cannot silently write unguarded.
            if (bindings.size() >= MAX_WORKERS || preparingClose || released
                    || bindings.stream().anyMatch(b -> b.registration.directory.equals(registration.directory))) {
                fault("WORKER_REPLACED_OR_CAPACITY", registration, null);
                registration.everBound = true;
                registration.binding = new WeakReference<>(null);
                return;
            }
            Binding binding = new Binding(this, registration);
            bindings.add(binding);
            registration.everBound = true;
            registration.binding = new WeakReference<>(binding);
        }
        private synchronized boolean faulted() {
            if (owner.get() == null && firstFault == null) fault("OWNER_GONE", null, null);
            if(firstFault!=null&&sourceOwner!=null)queueFaultNotification(sourceOwner);
            return firstFault != null || released;
        }
        private synchronized void fault(String token, Registration registration, ChunkPos pos) {
            if (failures != Long.MAX_VALUE) failures++;
            if (firstFault == null) {var nextFault = new Fault(token,
                    registration == null ? id : registration.generation,
                    pos == null ? 0 : pos.x, pos == null ? 0 : pos.z);
                // The gate's sticky decision is the fault linearization point.
                // No Session reader can observe metadata before this decision.
                if(sourceOwner!=null)sourceOwner.recordFailure(error("SAVE_ADMISSION_"+token));
                firstFault=nextFault;
            }
            // Every observer helps any prior fault's still-in-flight notices.
            if(sourceOwner!=null)queueFaultNotification(sourceOwner);
        }
        private synchronized List<Binding> snapshotBindings() { return List.copyOf(bindings); }

        /** Real native sync after only the issued capture's same-chunk prefix; not a final epoch fence. */
        public CompletionStage<Void> syncCapturePrefix(OrderedSaveAdmission.Capture capture){
            try(var faultBoundary=enterFaultNotificationBoundary()){
                if(capture==null)return CompletableFuture.<Void>failedFuture(error("PREFIX_CAPTURE_INVALID")).minimalCompletionStage();
                var matches=snapshotBindings().stream().filter(b->b.registration.generation.equals(capture.owner().session())
                        &&b.registration.key.dimension().getValue().toString().equals(capture.owner().dimension())
                        &&b.registration.key.type().equals(capture.owner().storageType())).toList();
                if(matches.size()!=1)return CompletableFuture.<Void>failedFuture(error("PREFIX_WORKER_SCOPE")).minimalCompletionStage();
                return matches.getFirst().syncCapturePrefix(capture);
            }
        }
        public ScopedCaptureCut fenceCaptureCut(String dimension,String type,int chunkX,int chunkZ){
            try(var faultBoundary=enterFaultNotificationBoundary()){
                var matches=snapshotBindings().stream().filter(b->b.registration.key.dimension().getValue().toString().equals(dimension)
                        &&b.registration.key.type().equals(type)).toList();
                if(matches.size()!=1){
                    fault("CAPTURE_CUT_WORKER_SCOPE",null,null);
                    return new ScopedCaptureCut(0,CompletableFuture.<EpochFence>failedFuture(error("CAPTURE_CUT_WORKER_SCOPE")).minimalCompletionStage());
                }
                return matches.getFirst().fenceCaptureCut(new OrderedSaveAdmission.Chunk(chunkX,chunkZ));
            }
        }

        /** Explicit dev command caller must supply the dedicated-map/opt-in gate. Never armed by default. */
        public SaveHoldStatus armSaveHold(String dimension,String type,int x,int z,String stage) {
            try(var faultBoundary=enterFaultNotificationBoundary()){
                if(!"permit".equals(stage)&&!"native".equals(stage))throw error("SAVE_HOLD_STAGE");
                final SaveHold next;
                synchronized(this){
                    if(preparingClose||faulted()||saveHold!=null&&!saveHold.nativeAck)throw error("SAVE_HOLD_BUSY_OR_UNAVAILABLE");
                    var matches=bindings.stream().filter(b->b.registration.key.dimension().getValue().toString().equals(dimension)
                            &&b.registration.key.type().equals(type)).toList();
                    if(matches.size()!=1)throw error("SAVE_HOLD_WORKER_SCOPE");
                    next=saveHold=new SaveHold(matches.getFirst().registration,x,z,stage);
                }
                CompletableFuture.delayedExecutor(45,TimeUnit.SECONDS).execute(()->expireSaveHold(next,System.nanoTime()));
                return saveHoldStatus();
            }
        }
        public boolean resumeSaveHold() {
            try(var faultBoundary=enterFaultNotificationBoundary()){
                final SaveHold current;
                synchronized(this){current=saveHold;if(current==null||!current.held||current.resumed||current.error!=null||faulted())return false;
                    current.resumed=true;current.held=false;current.event("RESUMED");}
                current.resume.complete(null);return true;
            }
        }
        public synchronized SaveHoldStatus saveHoldStatus() {
            var h=saveHold;if(h==null)return null;
            return new SaveHoldStatus(h.id,id,h.generation,h.dimension,h.type,h.x,h.z,h.stage,
                    h.captureSequence,h.captureDigest,h.forcedSequence,
                    h.held,h.resumed,h.nativeStarted,h.nativeAck,h.error,h.trace,h.kind,h.byteLength,h.snapshotDigest,h.diagnosticBytes);
        }
        // Package-private clock entry permits deterministic timeout tests without sleeping or timers on Tick.
        void expireSaveHold(long nowNanos){
            try(var faultBoundary=enterFaultNotificationBoundary()){
                final SaveHold current;
                synchronized(this){current=saveHold;}
                if(current!=null)expireSaveHold(current,nowNanos);
            }
        }
        private void expireSaveHold(SaveHold expected,long nowNanos) {
            try(var faultBoundary=enterFaultNotificationBoundary()){
                synchronized(this){
                    if(saveHold!=expected||expected.nativeAck||expected.error!=null)return;
                    long elapsed=nowNanos-expected.armedNanos;if(elapsed>=0&&elapsed<SAVE_HOLD_NANOS)return;
                    expected.error="SAVE_HOLD_TIMEOUT";expected.held=false;expected.event("TIMEOUT");fault("SAVE_HOLD_TIMEOUT",null,new ChunkPos(expected.x,expected.z));
                }
                expected.resume.completeExceptionally(error("SAVE_HOLD_TIMEOUT"));
            }
        }
        private CompletionStage<OrderedSaveAdmission.Permit> holdPermit(OrderedSaveAdmission.Capture capture,OrderedSaveAdmission.Permit permit) {
            final SaveHold current;
            synchronized(this){
                current=saveHold;
                if(current==null||current.error!=null||current.captureSequence!=null||!current.scope(capture)||permit==null||!permit.matches(capture))
                    return CompletableFuture.completedFuture(permit);
                current.captureSequence=capture.sequence();current.captureDigest=capture.digest();current.forcedSequence=permit.forcedJournalSequence();current.event("PERMIT_ACK");
                byte[] diagnostic=capture.payload();current.kind=capture.kind().name();current.byteLength=diagnostic.length;
                // Oversized diagnostics remain explicitly unavailable; authorization and native write are unchanged.
                if(diagnostic.length<=MAX_HOLD_DIAGNOSTIC_BYTES){
                    current.diagnosticBytes=diagnostic;
                    try{current.snapshotDigest=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(diagnostic));}
                    catch(NoSuchAlgorithmException impossible){throw new IllegalStateException("sha256-unavailable",impossible);}
                }
                if(!current.stage.equals("permit"))return CompletableFuture.completedFuture(permit);
                current.held=true;current.event("HELD");
            }
            return current.resume.thenApply(unused->permit);
        }
        private CompletionStage<Void> holdNative(OrderedSaveAdmission.Capture capture) {
            synchronized(this){
                var current=saveHold;
                if(current==null||!current.matches(capture)||!current.stage.equals("native"))return CompletableFuture.completedFuture(null);
                if(current.error!=null)return failed(current.error);
                current.held=true;current.event("HELD");return current.resume.minimalCompletionStage();
            }
        }
        private synchronized void nativeStarting(OrderedSaveAdmission.Capture capture){
            var current=saveHold;if(current!=null&&current.matches(capture)){current.nativeStarted=true;current.event("NATIVE_STARTED");}
        }
        private synchronized void nativeAcknowledged(OrderedSaveAdmission.Capture capture,Throwable failure){
            var current=saveHold;if(current!=null&&current.matches(capture)){
                if(failure==null){current.nativeAck=true;current.event("NATIVE_ACK");}
                else if(current.error==null){current.error="SAVE_HOLD_NATIVE_FAILED";current.event("NATIVE_FAILED");}
            }
        }

        /** Reusable, worker-scoped epoch fence; future captures await it without closing the session. */
        public CompletionStage<EpochFence> fenceEpoch(String dimension,String type) {
            try(var faultBoundary=enterFaultNotificationBoundary()){
                return fenceEpoch(dimension,type,null);
            }
        }
        /** All earlier submissions drain, but only later snapshots of this chunk wait. */
        public CompletionStage<EpochFence> fenceEpoch(String dimension,String type,int chunkX,int chunkZ) {
            try(var faultBoundary=enterFaultNotificationBoundary()){
                return fenceEpoch(dimension,type,new OrderedSaveAdmission.Chunk(chunkX,chunkZ));
            }
        }
        private CompletionStage<EpochFence> fenceEpoch(String dimension,String type,OrderedSaveAdmission.Chunk chunk) {
            var matches=snapshotBindings().stream().filter(b->b.registration.key.dimension().getValue().toString().equals(dimension)
                    &&b.registration.key.type().equals(type)).toList();
            if(matches.size()!=1){fault("EPOCH_WORKER_SCOPE",null,null);return CompletableFuture.<EpochFence>failedFuture(error("EPOCH_WORKER_SCOPE")).minimalCompletionStage();}
            return matches.getFirst().fenceEpoch(chunk);
        }

        /** Register all route cuts and publish the new frozen authority under the same
         * ordered worker monitors as submit(). No native I/O, callback join or session
         * monitor is held while acquiring worker monitors. */
        public List<ScopedCaptureCut> fenceCaptureCutsAndPublish(List<FoodEndpointSaveWitness.Route> routes,
                java.util.function.Consumer<List<ScopedCaptureCut>> publish) {
            return fenceCaptureCutsAndPublish(routes,publish,2);
        }
        /** One source chunk and at most nine bounded child routes. Ordinary callers retain two routes. */
        public List<ScopedCaptureCut> fenceScatterCaptureCutsAndPublish(List<FoodEndpointSaveWitness.Route> routes,
                java.util.function.Consumer<List<ScopedCaptureCut>> publish) {
            return fenceCaptureCutsAndPublish(routes,publish,10);
        }
        private List<ScopedCaptureCut> fenceCaptureCutsAndPublish(List<FoodEndpointSaveWitness.Route> routes,
                java.util.function.Consumer<List<ScopedCaptureCut>> publish,int maximumRoutes) {
            try(var faultBoundary=enterFaultNotificationBoundary()){
                if(routes==null||routes.isEmpty()||routes.size()>maximumRoutes||routes.stream().anyMatch(Objects::isNull)||publish==null||new HashSet<>(routes).size()!=routes.size())throw error("ATOMIC_CUT_SCOPE");
                var snapshot=snapshotBindings();var workers=new ArrayList<Binding>();
                for(var route:routes){var matches=snapshot.stream().filter(b->b.registration.key.dimension().getValue().toString().equals(route.dimension())&&b.registration.key.type().equals(route.storageType())).toList();if(matches.size()!=1)throw error("ATOMIC_CUT_WORKER_SCOPE");workers.add(matches.getFirst());}
                var locks=workers.stream().distinct().sorted(java.util.Comparator.comparing(b->b.registration.generation.toString())).toList();
                return withCaptureLocks(locks,0,()->{var cuts=new ArrayList<ScopedCaptureCut>();for(int i=0;i<routes.size();i++){var r=routes.get(i);cuts.add(workers.get(i).fenceCaptureCut(new OrderedSaveAdmission.Chunk(r.chunkX(),r.chunkZ())));}var owned=List.copyOf(cuts);publish.accept(owned);return owned;});
            }
        }
        private static <T> T withCaptureLocks(List<Binding> locks,int at,java.util.function.Supplier<T> action){if(at==locks.size())return action.get();synchronized(locks.get(at)){return withCaptureLocks(locks,at+1,action);}}

        /** Original worker only: no second RegionFile cache, chunk load or Tick filesystem read. */
        public FoodScatterNativeReadAccess scatterPersistedReader(FoodEndpointSaveWitness.Route route) {
            Objects.requireNonNull(route);
            if(faulted())throw error("SCATTER_NATIVE_READER_UNAVAILABLE");
            var matches=snapshotBindings().stream().filter(b->b.registration.key.dimension().getValue().toString().equals(route.dimension())
                    &&b.registration.key.type().equals(route.storageType())).toList();
            if(matches.size()!=1)throw error("SCATTER_READ_WORKER_SCOPE");
            var binding=matches.getFirst();
            synchronized(binding){
                if(binding.nativeClosed||binding.cutOff||faulted())throw error("SCATTER_NATIVE_READER_UNAVAILABLE");
                var worker=binding.registration.worker.get();
                if(!(worker instanceof FoodScatterNativeReadAccess reader))throw error("SCATTER_NATIVE_READER_UNAVAILABLE");
                return reader;
            }
        }

        /**
         * Dev/owner fence only: invoke after the final save, never at SERVER_STOPPING
         * before vanilla's final snapshots. Production normal close uses beforeNativeClose.
         */
        public CompletionStage<Void> prepareClose() {
            try(var faultBoundary=enterFaultNotificationBoundary()){
                List<Binding> captured;
                CompletableFuture<Void> result;
                synchronized (this) {
                    if (closeFuture != null) return closeFuture.minimalCompletionStage();
                    preparingClose = true;
                    result = closeFuture = new CompletableFuture<>();
                    captured = List.copyOf(bindings);
                    if (captured.isEmpty()) fault("NO_WORKERS", null, null);
                }
                List<CompletableFuture<Void>> futures = new ArrayList<>();
                for (Binding binding : captured) futures.add(binding.prepareClose());
                CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new)).whenComplete((unused, error) -> {
                    try(var callbackBoundary=enterFaultNotificationBoundary()){
                        if (error != null || faulted()) result.completeExceptionally(error("CLOSE_FENCE_FAILED"));
                        else result.complete(null);
                    }
                });
                return result.minimalCompletionStage();
            }
        }

        /** Only retire the owner after every bound native worker really closed. */
        public void releaseAfterNativeClose() {
            try(var faultBoundary=enterFaultNotificationBoundary()){
                List<Binding> captured = snapshotBindings();
                if (captured.isEmpty() || captured.stream().anyMatch(b -> !b.isNativeClosed()) || faulted())
                    throw error("NATIVE_CLOSE_NOT_PROVEN");
                synchronized (this) { released = true; }
            }
        }
        public Status status() {
            List<Binding> captured = snapshotBindings();
            List<WorkerStatus> workers = captured.stream().map(Binding::status).toList();
            synchronized (this) {
                return new Status(id, preparingClose, released, failures, firstFault, workers);
            }
        }
    }

    private static final class Binding {
        final Session session;
        final Registration registration;
        final OrderedSaveAdmission gate;
        private boolean cutOff, nativeClosed;
        private CompletableFuture<Void> prepared;
        private final Map<Long,CompletableFuture<Void>> submissions=new HashMap<>();
        private final Map<Long,byte[]> deferredPayloads=new HashMap<>();
        private final Map<OrderedSaveAdmission.Chunk,CompletableFuture<Void>> submissionTails=new HashMap<>();
        private long submissionSequence,epoch;
        private int deferredPassCaptures,pendingEpochFences;
        private long deferredPassBytes;
        private CompletableFuture<Void> epochDependency=CompletableFuture.completedFuture(null);
        private final Map<OrderedSaveAdmission.Chunk,CompletableFuture<Void>> chunkEpochDependencies=new HashMap<>();
        private CompletableFuture<Void> nativeBarrierTail=CompletableFuture.completedFuture(null);
        Binding(Session session, Registration registration) {
            this.session = session; this.registration = registration;
            this.gate = new OrderedSaveAdmission(new OrderedSaveAdmission.Owner(registration.generation,
                    registration.key.dimension().getValue().toString(), registration.key.type()),
                    MAX_CAPTURES, MAX_WORKER_BYTES, session.executor);
        }
        CompletableFuture<Void> submit(ChunkPos pos, NbtCompound nbt) {
            try(var faultBoundary=enterFaultNotificationBoundary()){
                synchronized(this){
                    if (cutOff || nativeClosed) return failed("CAPTURE_AFTER_CLOSE");
                    if (session.faulted()) return failed("OWNER_FAULTED");
                    if (pos == null) return reject("INVALID_CHUNK", null);
                    if(submissions.size()>=MAX_PENDING_SUBMISSIONS || submissionSequence==Long.MAX_VALUE)return reject("NATIVE_SUBMISSION_CAPACITY",pos);
                    try {
                        Authorizer capturedAuthorizer=session.authorizer.freeze();
                        var chunk=new OrderedSaveAdmission.Chunk(pos.x,pos.z);
                        var dependency=CompletableFuture.allOf(epochDependency,
                                chunkEpochDependencies.getOrDefault(chunk,CompletableFuture.completedFuture(null)),
                                submissionTails.getOrDefault(chunk,CompletableFuture.completedFuture(null)));
                        if(!capturedAuthorizer.requiresAdmission(registration.key.dimension().getValue().toString(),
                                registration.key.type(),pos.x,pos.z,nbt)) {
                            if(dependency.isDone()&&!dependency.isCompletedExceptionally()&&!dependency.isCancelled())
                                return track(pos,originalSet(pos,nbt),null);
                            // Only deferred native snapshots need an immutable bounded copy. Immediate
                            // unrelated traffic retains vanilla's unencoded native submission path.
                            byte[] copied=nbt==null?new byte[0]:encode(nbt);
                            if(deferredPassCaptures>=MAX_CAPTURES || copied.length>MAX_WORKER_BYTES-deferredPassBytes-gate.status().retainedBytes())
                                return reject("EPOCH_CAPTURE_CAPACITY",pos);
                            deferredPassCaptures++;deferredPassBytes+=copied.length;
                            boolean deletion=nbt==null;
                            var nativeWrite=dependency.thenComposeAsync(unused->{
                                try(var callbackBoundary=enterFaultNotificationBoundary()){
                                    try{return originalSet(pos,deletion?null:decode(copied));}
                                    catch(IOException invalid){return reject("EPOCH_CAPTURE_DECODE_FAILED",pos);}
                                }
                            },session.executor);
                            return track(pos,nativeWrite,copied);
                        }
                        OrderedSaveAdmission.Kind kind = OrderedSaveAdmission.Kind.SNAPSHOT;
                        byte[] bytes;
                        if (nbt == null) {
                            kind = OrderedSaveAdmission.Kind.DELETION; bytes = new byte[0];
                        } else {
                            if ("entities".equals(registration.key.type())) {
                                if (!(nbt.get("Entities") instanceof NbtList list)) return reject("INVALID_ENTITY_NBT", pos);
                                if (list.isEmpty()) kind = OrderedSaveAdmission.Kind.EMPTY_ENTITY_CHUNK;
                            }
                            bytes = encode(nbt);
                        }
                        if(bytes.length>MAX_WORKER_BYTES-deferredPassBytes-gate.status().retainedBytes())return reject("CAPTURE_CAPACITY",pos);
                        // The default commonPool dispatch never runs user callbacks inline under this monitor.
                        // Serial capture/encode/submit preserves the original per-worker capture order.
                        var submitted = gate.submit(new OrderedSaveAdmission.Chunk(pos.x, pos.z), UUID.randomUUID(),
                                kind, bytes, capture->capturedAuthorizer.authorize(capture).thenCompose(permit->session.holdPermit(capture,permit)),
                                capture->dependency.thenComposeAsync(unused->writeOriginal(capture),session.executor));
                        CompletableFuture<Void> outer = submitted.completion().toCompletableFuture();
                        return track(pos,outer,null);
                    } catch (IOException | RuntimeException failure) { return reject("CAPTURE_FAILED", pos); }
                }
            }
        }
        /** Submission and epoch cut share this monitor, including formerly untracked passthrough. */
        private CompletableFuture<Void> originalSet(ChunkPos pos,NbtCompound nbt) {
            try(var faultBoundary=enterFaultNotificationBoundary()){
                synchronized(this){
                    return originalSet(pos,nbt,null);
                }
            }
        }
        private CompletableFuture<Void> originalSet(ChunkPos pos,NbtCompound nbt,OrderedSaveAdmission.Capture capture) {
            try(var faultBoundary=enterFaultNotificationBoundary()){
                synchronized(this){
                    if(session.faulted()||nativeClosed)return failed("OWNER_FAULTED");
                    Object worker=registration.worker.get();
                    if(!(worker instanceof NativeWorker access))return reject("WORKER_GONE",pos);
                    if(capture!=null)session.nativeStarting(capture);
                    var previous=NATIVE_SUBMISSION.get();
                    if(capture==null)NATIVE_SUBMISSION.remove();
                    else NATIVE_SUBMISSION.set(new NativeSubmission(worker,new NativeCaptureStamp(capture.owner(),capture.chunk(),
                            capture.transaction(),capture.sequence(),capture.kind(),capture.payload().length,capture.digest(),
                            FoodEndpointSaveWitness.snapshotDigest(capture.payload()))));
                    try{return Objects.requireNonNull(access.jev$admissionOriginalSet(pos,nbt));}
                    catch(RuntimeException failure){return reject("NATIVE_SUBMIT_FAILED",pos);}
                    finally{if(previous==null)NATIVE_SUBMISSION.remove();else NATIVE_SUBMISSION.set(previous);}
                }
            }
        }
        private CompletableFuture<Void> track(ChunkPos pos,CompletionStage<Void> source,byte[] deferredPayload) {
            long sequence=++submissionSequence;var result=new CompletableFuture<Void>();var chunk=new OrderedSaveAdmission.Chunk(pos.x,pos.z);
            submissions.put(sequence,result);submissionTails.put(chunk,result);
            if(deferredPayload!=null)deferredPayloads.put(sequence,deferredPayload);
            source.whenComplete((unused,failure)->{
                try(var callbackBoundary=enterFaultNotificationBoundary()){
                    if(failure!=null)session.fault("NATIVE_SUBMISSION_FAILED",registration,pos);
                    synchronized(this){
                        if(failure==null){submissions.remove(sequence);submissionTails.remove(chunk,result);
                            if(deferredPayload!=null){deferredPayloads.remove(sequence);deferredPassCaptures--;deferredPassBytes-=deferredPayload.length;}}
                        // Failed obligations and bounded immutable bytes remain retained.
                    }
                    if(failure==null)result.complete(null);else result.completeExceptionally(error("NATIVE_SUBMISSION_FAILED"));
                }
            });
            return readOnly(result);
        }
        CompletionStage<EpochFence> fenceEpoch(OrderedSaveAdmission.Chunk chunk) {
            try(var faultBoundary=enterFaultNotificationBoundary()){
                synchronized(this){
                    return fenceEpoch(chunk,false);
                }
            }
        }
        ScopedCaptureCut fenceCaptureCut(OrderedSaveAdmission.Chunk chunk){
            try(var faultBoundary=enterFaultNotificationBoundary()){
                synchronized(this){
                    // submit() uses the same Binding monitor for gate registration and its
                    // native outer tail. Sampling plus installing the dependency is atomic.
                    long captureCut=gate.status().lastSequence();
                    return new ScopedCaptureCut(captureCut,fenceEpoch(chunk,true));
                }
            }
        }
        private CompletionStage<EpochFence> fenceEpoch(OrderedSaveAdmission.Chunk chunk,boolean onlyChunk) {
            if(cutOff||nativeClosed||session.faulted())return CompletableFuture.<EpochFence>failedFuture(error("EPOCH_OWNER_UNAVAILABLE")).minimalCompletionStage();
            if(pendingEpochFences>=MAX_CAPTURES || epoch==Long.MAX_VALUE){session.fault("EPOCH_FENCE_CAPACITY",registration,null);
                return CompletableFuture.<EpochFence>failedFuture(error("EPOCH_FENCE_CAPACITY")).minimalCompletionStage();}
            var prior=onlyChunk?new ArrayList<CompletableFuture<Void>>():new ArrayList<>(submissions.values());
            if(onlyChunk)prior.add(submissionTails.getOrDefault(chunk,CompletableFuture.completedFuture(null)));
            prior.add(epochDependency);
            if(chunk==null)prior.addAll(chunkEpochDependencies.values());
            else prior.add(chunkEpochDependencies.getOrDefault(chunk,CompletableFuture.completedFuture(null)));
            var dependency=new CompletableFuture<Void>();
            if(chunk==null)epochDependency=dependency;else chunkEpochDependencies.put(chunk,dependency);
            pendingEpochFences++;
            var fact=new EpochFence(session.id,registration.generation,registration.key.dimension().getValue().toString(),registration.key.type(),
                    ++epoch,submissionSequence,chunk==null?null:chunk.x(),chunk==null?null:chunk.z());
            var result=new CompletableFuture<EpochFence>();
            CompletableFuture.allOf(prior.toArray(CompletableFuture[]::new))
                    .thenComposeAsync(unused->nativeBarrier(true),session.executor).whenCompleteAsync((unused,failure)->{
                        try(var callbackBoundary=enterFaultNotificationBoundary()){
                            if(failure!=null)session.fault("EPOCH_FENCE_FAILED",registration,null);
                            synchronized(this){pendingEpochFences--;}
                            if(failure==null&&!session.faulted()){
                                if(chunk!=null)synchronized(this){chunkEpochDependencies.remove(chunk,dependency);}
                                dependency.complete(null);result.complete(fact);
                            }
                            else {dependency.completeExceptionally(error("EPOCH_FENCE_FAILED"));result.completeExceptionally(error("EPOCH_FENCE_FAILED"));}
                        }
                    },session.executor);
            return result.minimalCompletionStage();
        }
        private CompletionStage<Void> writeOriginal(OrderedSaveAdmission.Capture capture) {
            try(var faultBoundary=enterFaultNotificationBoundary()){
                if (session.faulted()) return failed("OWNER_FAULTED");
                Object worker = registration.worker.get();
                if (!(worker instanceof NativeWorker access)) return reject("WORKER_GONE", null);
                try {
                    NbtCompound nbt = capture.kind() == OrderedSaveAdmission.Kind.DELETION ? null : decode(capture.payload());
                    return session.holdNative(capture).thenComposeAsync(unused->{
                        return originalSet(new ChunkPos(capture.chunk().x(),capture.chunk().z()),nbt,capture);
                    },session.executor).whenComplete((unused,failure)->{try(var callbackBoundary=enterFaultNotificationBoundary()){session.nativeAcknowledged(capture,failure);}});
                } catch (IOException | RuntimeException failure) { return reject("DECODE_OR_SUBMIT_FAILED", null); }
            }
        }
        CompletableFuture<Void> barrier(boolean sync) {
            try(var faultBoundary=enterFaultNotificationBoundary()){
                synchronized(this){
                    if (cutOff || nativeClosed) return failed("BARRIER_AFTER_CLOSE");
                    if (session.faulted()) return failed("OWNER_FAULTED");
                    var prior=new ArrayList<>(submissions.values());prior.add(epochDependency);
                    prior.addAll(chunkEpochDependencies.values());
                    return readOnly(gate.barrier(() -> CompletableFuture.allOf(prior.toArray(CompletableFuture[]::new))
                            .thenComposeAsync(unused->nativeBarrier(sync),session.executor)));
                }
            }
        }
        CompletionStage<Void> syncCapturePrefix(OrderedSaveAdmission.Capture capture){
            try(var faultBoundary=enterFaultNotificationBoundary()){
                synchronized(this){
                    if(cutOff||nativeClosed||session.faulted())return CompletableFuture.<Void>failedFuture(error("PREFIX_OWNER_UNAVAILABLE")).minimalCompletionStage();
                    // The target writer already waits this chunk's native/passthrough/FIFO
                    // and captured epoch predecessors. Do not add the whole submissions map:
                    // a held source absence must not block destination positive sync.
                    return gate.barrierPrefix(capture,()->nativeBarrier(true));
                }
            }
        }
        private CompletableFuture<Void> nativeBarrier(boolean sync) {
            try(var faultBoundary=enterFaultNotificationBoundary()){
                synchronized(this){
                    // This tail contains only actual native barriers, never epoch/post-write
                    // dependencies. All fence, vanilla and witness barriers share one order.
                    var submitted=nativeBarrierTail.thenComposeAsync(unused->originalBarrier(sync),session.executor);
                    nativeBarrierTail=submitted.whenComplete((unused,failure)->{
                        try(var callbackBoundary=enterFaultNotificationBoundary()){
                            if(failure!=null)session.fault("NATIVE_BARRIER_FAILED",registration,null);
                        }
                    });
                    return nativeBarrierTail;
                }
            }
        }
        private CompletableFuture<Void> originalBarrier(boolean sync) {
            try(var faultBoundary=enterFaultNotificationBoundary()){
                if (session.faulted()) return failed("OWNER_FAULTED");
                Object worker = registration.worker.get();
                if (!(worker instanceof NativeWorker access)) return reject("WORKER_GONE", null);
                return access.jev$admissionOriginalBarrier(sync);
            }
        }
        CompletableFuture<Void> prepareClose() {
            try(var faultBoundary=enterFaultNotificationBoundary()){
                synchronized(this){
                    if (prepared != null) return prepared;
                    if (session.faulted() || nativeClosed) return failed("OWNER_FAULTED");
                    cutOff = true;
                    var prior=new ArrayList<>(submissions.values());prior.add(epochDependency);
                    prior.addAll(chunkEpochDependencies.values());
                    prepared = gate.closeAsync(() -> CompletableFuture.allOf(prior.toArray(CompletableFuture[]::new))
                            .thenComposeAsync(unused->nativeBarrier(true),session.executor)).toCompletableFuture();
                    return prepared;
                }
            }
        }
        void beforeNativeClose() throws IOException {
            try(var faultBoundary=enterFaultNotificationBoundary()){
                synchronized(this){
                    var status = gate.status();
                    boolean explicitReady = prepared != null && prepared.isDone() && !prepared.isCompletedExceptionally()
                            && !prepared.isCancelled();
                    if (session.faulted() || nativeClosed || status.ownerPoisoned() || status.poisonedChunks() != 0
                            || status.retainedCaptures() != 0 || status.pendingBarriers() != 0
                            || !submissions.isEmpty() || pendingEpochFences!=0
                            || !nativeBarrierTail.isDone() || nativeBarrierTail.isCompletedExceptionally()
                            || (prepared != null && !explicitReady)) throw new IOException("SAVE_ADMISSION_CLOSE_NOT_READY");
                    // No future waiting here: all admission/write/barrier obligations already finished.
                    // Native close drains its executor and actually closes/forces RegionFile storage.
                    cutOff = true;
                }
            }
        }
        synchronized void afterNativeClose() { nativeClosed = true; registration.nativeClosed = true; }
        synchronized boolean isNativeClosed() { return nativeClosed; }
        synchronized WorkerStatus status() {
            return new WorkerStatus(registration.generation, registration.key.dimension().getValue().toString(),
                    registration.key.type(), nativeClosed, cutOff, gate.status());
        }
        private CompletableFuture<Void> reject(String token, ChunkPos pos) {
            session.fault(token, registration, pos);
            return failed(token);
        }
    }

    /** Caller supplies the real server/save-root ownership and the actual WAL authorizer. */
    public static Session open(Object owner,Path absoluteSaveRoot,Authorizer authorizer){return open(owner,absoluteSaveRoot,authorizer,null);}
    public static Session open(Object owner,Path absoluteSaveRoot,Authorizer authorizer,FoodSourceRegistrationOwnerLifetime sourceOwner){return open(owner,absoluteSaveRoot,authorizer,sourceOwner,ForkJoinPool.commonPool());}
    static Session open(Object owner,Path absoluteSaveRoot,Authorizer authorizer,FoodSourceRegistrationOwnerLifetime sourceOwner,Executor executor){
        try(var faultBoundary=enterFaultNotificationBoundary()){
            synchronized(FoodSaveAdmissionBridge.class){
                Objects.requireNonNull(owner); Objects.requireNonNull(authorizer);
                if (absoluteSaveRoot == null || !absoluteSaveRoot.isAbsolute()) throw error("ABSOLUTE_ROOT_REQUIRED");
                Path root = absoluteSaveRoot.normalize();
                SESSIONS.removeIf(ref -> ref.get() == null);
                for (var reference : SESSIONS) {
                    Session existing = reference.get();
                    if (existing != null && !existing.released
                            && (root.startsWith(existing.root) || existing.root.startsWith(root)))
                        throw error("OWNER_SCOPE_ALREADY_OPEN");
                }
                Session session = new Session(owner, root, authorizer,sourceOwner,executor);
                SESSIONS.add(new WeakReference<>(session));
                for (Registration registration : WORKERS.values()) {
                    if (registration.directory.startsWith(root) && !registration.nativeClosed) {
                        if (registration.everBound) session.fault("RETIRED_WORKER_REBIND", registration, null);
                        else session.bind(registration);
                    }
                }
                return session;
            }
        }
    }

    public static void register(Object worker, StorageKey key, Path directory) {
        try(var faultBoundary=enterFaultNotificationBoundary()){
            synchronized(FoodSaveAdmissionBridge.class){
                Objects.requireNonNull(worker); Objects.requireNonNull(key); Objects.requireNonNull(directory);
                if (WORKERS.containsKey(worker)) throw error("DUPLICATE_WORKER_REGISTRATION");
                Registration registration = new Registration(worker, key, directory.toAbsolutePath().normalize());
                WORKERS.put(worker, registration);
                for (var reference : SESSIONS) {
                    Session session = reference.get();
                    if (session != null && !session.released && registration.directory.startsWith(session.root)) {
                        session.bind(registration); return;
                    }
                }
            }
        }
    }

    /** null means inactive/bypassed; failed future means guarded rejection, never fall through. */
    public static CompletableFuture<Void> interceptSet(Object worker, ChunkPos pos, NbtCompound nbt) {
        try(var faultBoundary=enterFaultNotificationBoundary()){
            if (bypassed(worker, Operation.WRITE)) return null;
            Binding binding = binding(worker);
            return binding == null ? unavailableOrInactive(worker) : binding.submit(pos, nbt);
        }
    }
    public static CompletableFuture<Void> interceptBarrier(Object worker, boolean sync) {
        try(var faultBoundary=enterFaultNotificationBoundary()){
            if (bypassed(worker, Operation.BARRIER)) return null;
            Binding binding = binding(worker);
            return binding == null ? unavailableOrInactive(worker) : binding.barrier(sync);
        }
    }
    public static void beforeNativeClose(Object worker) throws IOException {
        try(var faultBoundary=enterFaultNotificationBoundary()){
            Binding binding = binding(worker);
            if (binding != null) binding.beforeNativeClose();
            else if (unavailableOrInactive(worker) != null) throw new IOException("SAVE_ADMISSION_OWNER_UNAVAILABLE");
        }
    }
    public static void afterNativeClose(Object worker) {
        Binding binding = binding(worker);
        if (binding != null) binding.afterNativeClose();
        synchronized (FoodSaveAdmissionBridge.class) {
            Registration registration = WORKERS.get(worker);
            if (registration != null) registration.nativeClosed = true;
        }
    }
    private static synchronized Binding binding(Object worker) {
        Registration registration = WORKERS.get(worker);
        return registration == null ? null : registration.binding.get();
    }
    private static synchronized CompletableFuture<Void> unavailableOrInactive(Object worker) {
        Registration registration = WORKERS.get(worker);
        return registration != null && registration.everBound ? failed("OWNER_UNAVAILABLE") : null;
    }

    /** Worker identity AND method scoped; scope ends before the original future completes. */
    public static <T> T bypass(Object worker, Operation operation, Supplier<T> original) {
        ArrayDeque<Bypass> stack = BYPASS.get();
        if (stack == null) { stack = new ArrayDeque<>(); BYPASS.set(stack); }
        stack.push(new Bypass(worker, operation));
        try { return original.get(); }
        finally { stack.pop(); if (stack.isEmpty()) BYPASS.remove(); }
    }
    private static boolean bypassed(Object worker, Operation operation) {
        var stack = BYPASS.get();
        return stack != null && stack.stream().anyMatch(scope -> scope.worker == worker && scope.operation == operation);
    }
    /** Observation must not depend on the relative injection order of two HEAD hooks. */
    public static synchronized boolean shouldObserveNative(Object worker,Operation operation) {
        if(bypassed(worker,operation))return true;
        var registration=WORKERS.get(worker);
        return registration==null||!registration.everBound;
    }
    static byte[] encode(NbtCompound nbt) throws IOException {
        // Native setResult receives decode(capture.payload()). NbtCompound rebuilds its
        // HashMap while reading, so the first raw encoding can differ from the bytes
        // the native worker really writes even when every tag/value is unchanged.
        // Define new captures before any WAL manifest from a bounded native fixed
        // point. Existing captures/manifests are never rewritten or semantically
        // substituted during proof validation.
        byte[] current = encodeNative(nbt);
        for (int round = 0; round < 4; round++) {
            NbtCompound decoded = decode(current);
            byte[] next = encodeNative(decoded);
            if (Arrays.equals(current, next)) return current;
            current = next;
        }
        throw new IOException("CAPTURE_CODEC_NOT_STABLE");
    }
    /** One native serialization only: witnesses must observe what was actually written. */
    static byte[] encodeNative(NbtCompound nbt) throws IOException {
        BoundedOutput output = new BoundedOutput(MAX_SNAPSHOT_BYTES);
        // writeCompound uses InvalidUtfSkippingDataOutput; writeUnsafe rejects rather
        // than silently replacing an oversized UTF field in a captured snapshot.
        NbtIo.writeUnsafe(nbt, new DataOutputStream(output));
        return output.bytes();
    }
    static NbtCompound decode(byte[] bytes) throws IOException {
        if (bytes.length > MAX_SNAPSHOT_BYTES) throw new IOException("CAPTURE_LIMIT");
        try (var input = new DataInputStream(new ByteArrayInputStream(bytes))) {
            NbtCompound nbt = NbtIo.readCompound(input, NbtSizeTracker.of(MAX_WORKER_BYTES));
            if (input.available() != 0) throw new IOException("CAPTURE_TRAILING_BYTES");
            return nbt;
        }
    }
    private static final class BoundedOutput extends OutputStream {
        private final ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        private final int limit;
        BoundedOutput(int limit) { this.limit = limit; }
        @Override public void write(int value) throws IOException {
            if (buffer.size() == limit) throw new IOException("CAPTURE_LIMIT"); buffer.write(value);
        }
        @Override public void write(byte[] bytes, int offset, int length) throws IOException {
            if (length > limit - buffer.size()) throw new IOException("CAPTURE_LIMIT"); buffer.write(bytes, offset, length);
        }
        byte[] bytes() { return buffer.toByteArray(); }
    }
    private static BridgeException error(String token) { return new BridgeException(token); }
    private static CompletableFuture<Void> failed(String token) {
        return readOnly(CompletableFuture.failedFuture(error(token)));
    }
    private static CompletableFuture<Void> readOnly(CompletionStage<Void> source) {
        return new ReadOnlyFuture(source);
    }
    /** CompletableFuture-compatible (including vanilla join), but cannot be externally settled. */
    private static final class ReadOnlyFuture extends CompletableFuture<Void> {
        ReadOnlyFuture(CompletionStage<Void> source) {
            source.whenComplete((value, failure) -> {
                if (failure == null) super.complete(value); else super.completeExceptionally(failure);
            });
        }
        private UnsupportedOperationException mutation() { return new UnsupportedOperationException("read-only-save-future"); }
        @Override public boolean complete(Void value) { throw mutation(); }
        @Override public boolean completeExceptionally(Throwable failure) { throw mutation(); }
        @Override public boolean cancel(boolean mayInterruptIfRunning) { throw mutation(); }
        @Override public void obtrudeValue(Void value) { throw mutation(); }
        @Override public void obtrudeException(Throwable failure) { throw mutation(); }
        @Override public CompletableFuture<Void> completeAsync(Supplier<? extends Void> supplier) { throw mutation(); }
        @Override public CompletableFuture<Void> completeAsync(Supplier<? extends Void> supplier, Executor executor) { throw mutation(); }
        @Override public CompletableFuture<Void> orTimeout(long timeout, TimeUnit unit) { throw mutation(); }
        @Override public CompletableFuture<Void> completeOnTimeout(Void value, long timeout, TimeUnit unit) { throw mutation(); }
    }
}
