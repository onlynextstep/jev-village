package dev.zyzy.jev.city.durability;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.util.math.ChunkPos;

/** Bounded persisted reads on the two original storage workers. Does not load chunks or create items. */
public final class FoodScatterRecoveryReads {
    private FoodScatterRecoveryReads() { }
    private static final int MAX_TOTAL_BYTES = 8 * 1024 * 1024;
    /** One pre-application read cycle. A late cut failure spends the same
     * bounded budget and discards all old bytes, not just their cut metadata. */
    public static final class ReadCycle {
        private final Path regionDir,entitiesDir;
        private final FoodSourceScatterPlan plan;
        private final FoodScatterGroupProjection.Scope scope;
        private final FoodScatterNativeReadAccess chunkReader,entityReader;
        private final Map<FoodScatterNativeReadAccess,UUID> sessions=new IdentityHashMap<>();
        private final Map<FoodScatterNativeReadAccess,Long> generations=new IdentityHashMap<>();
        private int attempts;
        private volatile Result latest;
        private final CompletionStage<Result> initial;
        private ReadCycle(Path regionDir,Path entitiesDir,FoodSourceScatterPlan plan,FoodScatterGroupProjection.Scope scope,
                FoodScatterNativeReadAccess chunkReader,FoodScatterNativeReadAccess entityReader){
            this.regionDir=regionDir;this.entitiesDir=entitiesDir;this.plan=plan;this.scope=scope;
            this.chunkReader=chunkReader;this.entityReader=entityReader;initial=attempt(false);
        }
        public CompletionStage<Result> read(){return initial;}
        public synchronized int attempts(){return attempts;}
        public CompletionStage<Result> verify(Result result){
            if(result==null||result!=latest)return CompletableFuture.failedFuture(invalid("foreign-cycle-result"));
            return recover(result.verifyUnchanged().thenApply(ignored->result),true);
        }
        private CompletionStage<Result> attempt(boolean late){
            synchronized(this){attempts++;}
            var scan=scanOnce(regionDir,entitiesDir,plan,scope,chunkReader,entityReader,this)
                    .thenApply(result->{latest=result;return result;});
            // A retry of late verification must independently validate its new
            // complete read. It must never revalidate the rejected old Result.
            if(late)scan=scan.thenCompose(result->result.verifyUnchanged().thenApply(ignored->result));
            return recover(scan,late);
        }
        private CompletionStage<Result> recover(CompletionStage<Result> operation,boolean late){
            return operation.handle((result,error)->{
                if(error==null)return CompletableFuture.completedFuture(result);
                Throwable cause=readFailure(error);
                int used; synchronized(this){used=attempts;}
                if(used<3&&transientReadFailure(cause)){
                    latest=null;
                    return CompletableFuture.runAsync(()->{},CompletableFuture.delayedExecutor(25L*used,TimeUnit.MILLISECONDS))
                            .thenCompose(ignored->attempt(late));
                }
                return CompletableFuture.<Result>failedFuture(cause);
            }).thenCompose(stage->stage);
        }
        private synchronized FoodLegacyNativeReadAccess.Batch retainWorker(FoodScatterNativeReadAccess reader,FoodLegacyNativeReadAccess.Batch batch){
            UUID previous=sessions.putIfAbsent(reader,batch.readSession());
            if(previous!=null&&!previous.equals(batch.readSession()))throw invalid("worker-session-changed");
            Long generation=generations.get(reader);
            if(generation!=null&&batch.writeGeneration()<generation)throw invalid("worker-generation-regressed");
            generations.put(reader,batch.writeGeneration());return batch;
        }
    }
    public static ReadCycle beginCycle(Path regionDir,Path entitiesDir,FoodSourceScatterPlan plan,
            FoodScatterGroupProjection.Scope scope,FoodScatterNativeReadAccess chunkReader,FoodScatterNativeReadAccess entityReader){
        return new ReadCycle(regionDir,entitiesDir,plan,scope,chunkReader,entityReader);
    }
    private static Throwable readFailure(Throwable failure){while((failure instanceof CompletionException||failure instanceof ExecutionException)&&failure.getCause()!=null)failure=failure.getCause();return failure;}
    private static boolean transientReadFailure(Throwable cause){return cause instanceof IllegalStateException&&Set.of("legacy-native-pending-writes","legacy-native-read-cut-changed","SCATTER_NATIVE_READ_directory-changed").contains(cause.getMessage());}
    private record BatchOutcome(FoodLegacyNativeReadAccess.Batch batch,Throwable failure){}
    private static CompletionStage<List<FoodLegacyNativeReadAccess.Batch>> completeBoth(
            CompletionStage<FoodLegacyNativeReadAccess.Batch> chunks,CompletionStage<FoodLegacyNativeReadAccess.Batch> entities){
        return chunks.handle((batch,error)->new BatchOutcome(batch,error==null?null:readFailure(error)))
                .thenCombine(entities.handle((batch,error)->new BatchOutcome(batch,error==null?null:readFailure(error))),(a,b)->{
                    // An unrelated simultaneous I/O/session failure must not be
                    // hidden by the other worker's retryable cut competition.
                    for(var outcome:List.of(a,b))if(outcome.failure()!=null&&!transientReadFailure(outcome.failure()))throw new CompletionException(outcome.failure());
                    for(var outcome:List.of(a,b))if(outcome.failure()!=null)throw new CompletionException(outcome.failure());
                    return List.of(a.batch(),b.batch());
                });
    }
    public record Snapshot(byte[] raw, FoodEndpointSnapshot.Projection projection) {
        public Snapshot { raw = raw.clone(); Objects.requireNonNull(projection); }
        @Override public byte[] raw() { return raw.clone(); }
    }
    private record Storage(Path directory, FoodScatterNativeReadAccess reader,
            FoodLegacyResidentRouteManifest manifest, List<ChunkPos> positions,
            FoodLegacyNativeReadAccess.Batch batch) { }
    public static final class Result {
        private final FoodSourceScatterPlan plan;
        private final List<Storage> storages;
        private final Map<FoodEndpointSaveWitness.Route, Snapshot> snapshots;
        private final Set<Integer> persistedOrdinals;
        private final FoodScatterSaveEvidence.ReadEvidence evidence;
        private Result(FoodSourceScatterPlan plan, List<Storage> storages,
                Map<FoodEndpointSaveWitness.Route, Snapshot> snapshots, Set<Integer> persistedOrdinals,
                FoodScatterSaveEvidence.ReadEvidence evidence) {
            this.plan = plan; this.storages = List.copyOf(storages); this.snapshots = Map.copyOf(snapshots);
            this.persistedOrdinals = Set.copyOf(persistedOrdinals); this.evidence = evidence;
        }
        public Map<FoodEndpointSaveWitness.Route, Snapshot> snapshots() { return snapshots; }
        public Snapshot source() { return snapshots.get(plan.sourceRoute()); }
        public Set<Integer> persistedOrdinals() { return persistedOrdinals; }
        public FoodScatterSaveEvidence.ReadEvidence evidence() { return evidence; }
        public CompletionStage<Void> verifyUnchanged() {
            return verify(storages);
        }
    }
    public static CompletionStage<Result> scan(Path regionDir, Path entitiesDir, FoodSourceScatterPlan plan,
            FoodScatterGroupProjection.Scope allRegisteredScope,
            FoodScatterNativeReadAccess chunkReader, FoodScatterNativeReadAccess entityReader) {
        return scanOnce(regionDir,entitiesDir,plan,allRegisteredScope,chunkReader,entityReader,null);
    }
    private static CompletionStage<Result> scanOnce(Path regionDir, Path entitiesDir, FoodSourceScatterPlan plan,
            FoodScatterGroupProjection.Scope allRegisteredScope,
            FoodScatterNativeReadAccess chunkReader, FoodScatterNativeReadAccess entityReader,ReadCycle cycle) {
        Objects.requireNonNull(plan); Objects.requireNonNull(allRegisteredScope);
        requireWorker(chunkReader, plan.sourceRoute().dimension(), "chunk");
        requireWorker(entityReader, plan.sourceRoute().dimension(), "entities");
        for (var child : plan.children()) {
            var member = allRegisteredScope.member(child.childUuid());
            if (member == null || !member.provisionalOrigin().equals(child.provisionalOrigin())
                    || !Arrays.equals(member.image().bytes(), child.image().bytes())) throw invalid("scope");
        }
        var desired = new LinkedHashSet<FoodEndpointSaveWitness.Route>(); desired.add(plan.sourceRoute());
        plan.children().forEach(child -> desired.add(child.route()));
        if (desired.size() > 10) throw invalid("route-capacity");
        return CompletableFuture.supplyAsync(() -> List.of(discover(regionDir), discover(entitiesDir)))
                .thenCompose(manifests -> {
                    var chunkPositions = positions(manifests.get(0), desired, "chunk");
                    var entityPositions = positions(manifests.get(1), desired, "entities");
                    var chunks = chunkReader.jev$scatterReadPersisted(chunkPositions);
                    var entities = entityReader.jev$scatterReadPersisted(entityPositions);
                    if(cycle!=null){chunks=chunks.thenApply(batch->cycle.retainWorker(chunkReader,batch));entities=entities.thenApply(batch->cycle.retainWorker(entityReader,batch));}
                    return completeBoth(chunks,entities).thenApply(batches -> List.of(
                            new Storage(regionDir, chunkReader, manifests.get(0), chunkPositions, batches.get(0)),
                            new Storage(entitiesDir, entityReader, manifests.get(1), entityPositions, batches.get(1))));
                }).thenCompose(storages -> verify(storages).thenCompose(ignored ->
                    CompletableFuture.supplyAsync(() -> project(plan, allRegisteredScope, desired, storages))));
    }
    private static CompletionStage<Void> verify(List<Storage> storages) {
        return CompletableFuture.supplyAsync(() -> {
            var failures=new ArrayList<Throwable>();
            for (var storage : storages)try{if (!storage.manifest().equals(discover(storage.directory())))
                failures.add(invalid("directory-changed"));}catch(RuntimeException failure){failures.add(readFailure(failure));}
            throwReadFailures(failures);
            return true;
        }).thenCompose(ignored -> {
            var outcomes=storages.stream().map(storage ->storage.reader().jev$legacyVerifyCut(storage.batch().readSession(),storage.batch().writeGeneration())
                    .handle((value,error)->error==null?null:readFailure(error))).toList();
            return CompletableFuture.allOf(outcomes.toArray(CompletableFuture[]::new)).thenApply(unused->{
                throwReadFailures(outcomes.stream().map(CompletableFuture::join).filter(Objects::nonNull).toList());return null;
            });
        });
    }
    private static void throwReadFailures(List<Throwable> failures){
        for(var failure:failures)if(!transientReadFailure(failure))throw new CompletionException(failure);
        if(!failures.isEmpty())throw new CompletionException(failures.getFirst());
    }
    private static Result project(FoodSourceScatterPlan plan, FoodScatterGroupProjection.Scope scope,
            Set<FoodEndpointSaveWitness.Route> desired, List<Storage> storages) {
        var snapshots = new LinkedHashMap<FoodEndpointSaveWitness.Route, Snapshot>();
        var seen = new HashSet<UUID>(); var present = new HashSet<Integer>();
        var routeReads = new ArrayList<FoodScatterSaveEvidence.RouteRead>();
        var directory = new StringBuilder("scatter-native-directories-v1\n");
        var scan = new StringBuilder("scatter-native-scan-v1\n");
        int total = 0, scanned = 0, sourceCount = 0;
        var childOrdinals = new HashMap<UUID, Integer>();
        plan.children().forEach(child -> childOrdinals.put(child.childUuid(), child.ordinal()));
        for (var storage : storages) {
            var batch = storage.batch(); String type = storage.reader().jev$legacyStorageType();
            if (batch.chunks().size() != storage.positions().size()) throw invalid("read-count");
            directory.append(type).append(':').append(storage.manifest().digest()).append('\n');
            scan.append(type).append(':').append(batch.readSession()).append(':').append(batch.writeGeneration()).append('\n');
            var allocated = new HashSet<>(storage.manifest().chunks());
            for (int i = 0; i < batch.chunks().size(); i++) {
                var read = batch.chunks().get(i); var pos = storage.positions().get(i); byte[] raw = read.rawNbt();
                if (read.chunkX() != pos.x || read.chunkZ() != pos.z) throw invalid("read-position");
                if (allocated.contains(pos) && raw.length == 0) throw invalid("allocated-read-missing");
                total = Math.addExact(total, raw.length); if (total > MAX_TOTAL_BYTES) throw invalid("byte-capacity");
                scanned++;
                var route = new FoodEndpointSaveWitness.Route(plan.sourceRoute().dimension(), type, pos.x, pos.z);
                String digest = FoodEndpointSaveWitness.snapshotDigest(raw);
                scan.append(pos.x).append(',').append(pos.z).append(':').append(digest).append('\n');
                var projection = FoodEndpointSnapshot.capture(route.dimension(), type, pos.x, pos.z, raw, raw.length == 0, scope);
                for (UUID id : projection.entities()) if (!seen.add(id)) throw invalid("duplicate-native-uuid");
                if (seen.size() > 65536) throw invalid("entity-capacity");
                for (var endpoint : projection.endpoints()) {
                    if (endpoint.receipt().identity().endpointId().equals(plan.sourceBefore().identity().endpointId())) {
                        if (!route.equals(plan.sourceRoute()) || !endpoint.receipt().identity().equals(plan.sourceBefore().identity())
                                || ++sourceCount > 1) throw invalid("source-identity");
                    }
                }
                for (var item : projection.scatterItems().items().entrySet()) {
                    Integer ordinal = childOrdinals.get(item.getKey());
                    if (ordinal != null) {
                        if (!plan.child(ordinal).spawned()) throw invalid("unspawned-native-child");
                        if (!present.add(ordinal)) throw invalid("duplicate-child");
                    }
                }
                if (desired.contains(route)) {
                    if (snapshots.put(route, new Snapshot(raw, projection)) != null) throw invalid("duplicate-route");
                    var cut = new FoodScatterSaveEvidence.NativeReadCut(batch.readSession(), batch.writeGeneration());
                    routeReads.add(new FoodScatterSaveEvidence.RouteRead(route, batch.readSession(), batch.writeGeneration(), cut, raw.length, digest));
                }
            }
        }
        if (!snapshots.keySet().equals(desired)) throw invalid("missing-route-read");
        String dirDigest = FoodEndpointSaveWitness.snapshotDigest(directory.toString().getBytes(StandardCharsets.UTF_8));
        String scanDigest = FoodEndpointSaveWitness.snapshotDigest(scan.toString().getBytes(StandardCharsets.UTF_8));
        return new Result(plan, storages, snapshots, present,
                new FoodScatterSaveEvidence.ReadEvidence(dirDigest, scanDigest, scanned, routeReads));
    }
    private static List<ChunkPos> positions(FoodLegacyResidentRouteManifest manifest,
            Set<FoodEndpointSaveWitness.Route> desired, String type) {
        var positions = new HashSet<>(manifest.chunks());
        desired.stream().filter(route -> route.storageType().equals(type)).forEach(route -> positions.add(new ChunkPos(route.chunkX(), route.chunkZ())));
        if (positions.size() > FoodLegacyNativeReadAccess.MAX_CHUNKS) throw invalid("chunk-capacity");
        return positions.stream().sorted(Comparator.comparingInt((ChunkPos p) -> p.x).thenComparingInt(p -> p.z)).toList();
    }
    private static FoodLegacyResidentRouteManifest discover(Path directory) {
        try {
            var path = Objects.requireNonNull(directory).toAbsolutePath().normalize();
            if (Files.isSymbolicLink(path)) throw invalid("directory-link");
            if (!Files.exists(path, LinkOption.NOFOLLOW_LINKS)) {
                var parent = path.getParent();
                if (parent == null || Files.isSymbolicLink(parent) || !Files.isDirectory(parent, LinkOption.NOFOLLOW_LINKS))
                    throw invalid("directory-parent");
                return new FoodLegacyResidentRouteManifest(FoodEndpointSaveWitness.snapshotDigest(
                        "scatter-absent-native-directory-v1\n".getBytes(StandardCharsets.UTF_8)), List.of());
            }
            return FoodLegacyResidentRouteManifest.discover(path);
        } catch (IOException failure) { throw new CompletionException(failure); }
    }
    private static void requireWorker(FoodScatterNativeReadAccess reader, String dimension, String type) {
        if (reader == null || !dimension.equals(reader.jev$legacyDimension()) || !type.equals(reader.jev$legacyStorageType()))
            throw invalid("worker-scope");
    }
    private static IllegalStateException invalid(String suffix) { return new IllegalStateException("SCATTER_NATIVE_READ_" + suffix); }
}
