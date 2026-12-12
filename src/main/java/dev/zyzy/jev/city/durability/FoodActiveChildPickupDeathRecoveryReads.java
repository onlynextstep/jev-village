package dev.zyzy.jev.city.durability;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.nbt.*;
import net.minecraft.util.math.ChunkPos;

/** Full native entity-directory observation for fixed death obligations. */
public final class FoodActiveChildPickupDeathRecoveryReads {
    private FoodActiveChildPickupDeathRecoveryReads() { }
    /** A shared initial/late verification budget. Only whole fresh scans may
     * replace a rejected Result; sessions and fixed death decisions never reset. */
    public static final class ReadCycle {
        private final Path directory;private final FoodActiveChildPickupDeathContext context;
        private final FoodScatterGroupProjection.Scope scope;private final FoodScatterNativeReadAccess reader;
        private final FoodActiveChildPickupDeathRecords.SourceAuthority authority;
        private final boolean terminal;private final FoodActiveChildPickupDeathPlan plan;
        private int attempts;private UUID session;private long generation=-1;private volatile Result latest;
        private final CompletionStage<Result> initial;
        private ReadCycle(Path d,FoodActiveChildPickupDeathContext c,FoodScatterGroupProjection.Scope s,FoodScatterNativeReadAccess r,
                FoodActiveChildPickupDeathRecords.SourceAuthority a,boolean t,FoodActiveChildPickupDeathPlan p){
            directory=d;context=c;scope=s;reader=r;authority=a;terminal=t;plan=p;initial=attempt(false);
        }
        public CompletionStage<Result> read(){return initial;}
        public synchronized int attempts(){return attempts;}
        public CompletionStage<Result> verify(Result value){
            if(value==null||value!=latest)return CompletableFuture.failedFuture(invalid("foreign-cycle-result"));
            return recover(value.verifyUnchanged().thenApply(v->value),true);
        }
        private CompletionStage<Result> attempt(boolean late){
            synchronized(this){attempts++;}
            var read=scanOnce(directory,context,scope,reader,authority,terminal,plan,this).thenApply(value->{latest=value;return value;});
            if(late)read=read.thenCompose(value->value.verifyUnchanged().thenApply(v->value));
            return recover(read,late);
        }
        private CompletionStage<Result> recover(CompletionStage<Result> stage,boolean late){
            return stage.handle((value,error)->{
                if(error==null)return CompletableFuture.completedFuture(value);
                var cause=readFailure(error);int used; synchronized(this){used=attempts;}
                if(used<3&&transientFailure(cause)){
                    latest=null;return CompletableFuture.runAsync(()->{},CompletableFuture.delayedExecutor(25L*used,TimeUnit.MILLISECONDS)).thenCompose(v->attempt(late));
                }
                return CompletableFuture.<Result>failedFuture(cause);
            }).thenCompose(value->value);
        }
        private synchronized FoodLegacyNativeReadAccess.Batch retain(FoodLegacyNativeReadAccess.Batch batch){
            if(session!=null&&!session.equals(batch.readSession()))throw invalid("worker-session-changed");
            if(generation>=0&&batch.writeGeneration()<generation)throw invalid("worker-generation-regressed");
            session=batch.readSession();generation=batch.writeGeneration();return batch;
        }
    }
    public static ReadCycle beginCycle(Path d,FoodActiveChildPickupDeathContext c,FoodScatterGroupProjection.Scope s,FoodScatterNativeReadAccess r,
            FoodActiveChildPickupDeathRecords.SourceAuthority a,boolean t,FoodActiveChildPickupDeathPlan p){return new ReadCycle(d,c,s,r,a,t,p);}
    private static Throwable readFailure(Throwable error){while((error instanceof CompletionException||error instanceof ExecutionException)&&error.getCause()!=null)error=error.getCause();return error;}
    private static boolean transientFailure(Throwable e){return e instanceof IllegalStateException&&Set.of("legacy-native-pending-writes","legacy-native-read-cut-changed","CHILD_DEATH_NATIVE_READ_directory-changed").contains(e.getMessage());}
    public record Snapshot(byte[] raw, FoodEndpointSnapshot.Projection projection) {
        public Snapshot { raw = Objects.requireNonNull(raw).clone(); Objects.requireNonNull(projection); }
        @Override public byte[] raw() { return raw.clone(); }
    }
    private record Storage(Path directory, FoodScatterNativeReadAccess reader,
            FoodLegacyResidentRouteManifest manifest, List<ChunkPos> positions,
            FoodLegacyNativeReadAccess.Batch batch) { }
    public static final class Result {
        private final Storage storage;
        private final Map<FoodEndpointSaveWitness.Route,Snapshot> snapshots;
        private final FoodScatterSaveEvidence.ReadEvidence evidence;
        private final boolean sourcePresent,targetPresent;
        private Result(Storage s,Map<FoodEndpointSaveWitness.Route,Snapshot> raw,FoodScatterSaveEvidence.ReadEvidence e,boolean source,boolean target){storage=s;snapshots=Map.copyOf(raw);evidence=e;sourcePresent=source;targetPresent=target;}
        public Map<FoodEndpointSaveWitness.Route,Snapshot> snapshots(){return snapshots;}
        public FoodScatterSaveEvidence.ReadEvidence evidence(){return evidence;}
        public boolean sourcePresent(){return sourcePresent;}
        public boolean targetPresent(){return targetPresent;}
        public CompletionStage<Void> verifyUnchanged(){return verify(storage);}
    }
    /** Full original-worker/header read. Supplied fixed context is a comparison
     * constraint, never permission to construct or remove an entity. */
    public static CompletionStage<Result> scan(Path directory,FoodActiveChildPickupDeathContext context,
            FoodScatterGroupProjection.Scope scope,FoodScatterNativeReadAccess reader,
            FoodActiveChildPickupDeathRecords.SourceAuthority sourceAuthority,boolean terminal,FoodActiveChildPickupDeathPlan fixedDeath){
        return scanOnce(directory,context,scope,reader,sourceAuthority,terminal,fixedDeath,null);
    }
    private static CompletionStage<Result> scanOnce(Path directory,FoodActiveChildPickupDeathContext context,
            FoodScatterGroupProjection.Scope scope,FoodScatterNativeReadAccess reader,
            FoodActiveChildPickupDeathRecords.SourceAuthority sourceAuthority,boolean terminal,FoodActiveChildPickupDeathPlan fixedDeath,ReadCycle cycle){
        Objects.requireNonNull(context);Objects.requireNonNull(scope);var p=context.plan();
        if(fixedDeath!=null&&!Arrays.equals(fixedDeath.context().encode(),context.encode()))throw invalid("fixed-context");
        if(reader==null||!p.sourceRoute().dimension().equals(reader.jev$legacyDimension())||!"entities".equals(reader.jev$legacyStorageType())
                ||!p.sourceRoute().dimension().equals(p.targetRoute().dimension()))throw invalid("worker-scope");
        var desired=Set.copyOf(new LinkedHashSet<>(List.of(p.sourceRoute(),p.targetRoute())));
        var path=directory.toAbsolutePath().normalize();
        return CompletableFuture.supplyAsync(()->discover(path)).thenCompose(manifest->{var positions=positions(manifest,desired);
            return reader.jev$scatterReadPersisted(positions).thenApply(batch->new Storage(path,reader,manifest,positions,cycle==null?batch:cycle.retain(batch)));
        }).thenCompose(storage->verify(storage).thenApply(ignored->project(storage,context,scope,desired,sourceAuthority,terminal,fixedDeath)));
    }
    private static CompletionStage<Void> verify(Storage storage){
        return CompletableFuture.runAsync(()->requireManifest(storage)).thenCompose(ignored->storage.reader().jev$legacyVerifyCut(storage.batch().readSession(),storage.batch().writeGeneration()))
                .thenRunAsync(()->requireManifest(storage));
    }
    private static void requireManifest(Storage s){if(!s.manifest().equals(discover(s.directory())))throw invalid("directory-changed");}
    private static Result project(Storage storage,FoodActiveChildPickupDeathContext c,FoodScatterGroupProjection.Scope scope,
            Set<FoodEndpointSaveWitness.Route> desired,FoodActiveChildPickupDeathRecords.SourceAuthority authority,boolean terminal,FoodActiveChildPickupDeathPlan fixedDeath){
        var p=c.plan();var batch=storage.batch();if(batch.chunks().size()!=storage.positions().size())throw invalid("read-count");
        var allocated=new HashSet<>(storage.manifest().chunks());var snapshots=new LinkedHashMap<FoodEndpointSaveWitness.Route,Snapshot>();
        var seen=new HashSet<UUID>();var reads=new ArrayList<FoodScatterSaveEvidence.RouteRead>();
        var scan=new StringBuilder("child-death-native-scan-v1\nentities:").append(batch.readSession()).append(':').append(batch.writeGeneration()).append('\n');
        int total=0;boolean source=false,target=false;
        for(int i=0;i<storage.positions().size();i++){
            var pos=storage.positions().get(i);var read=batch.chunks().get(i);var bytes=read.rawNbt();
            if(read.chunkX()!=pos.x||read.chunkZ()!=pos.z||allocated.contains(pos)&&bytes.length==0)throw invalid("read-position-or-missing");
            total=Math.addExact(total,bytes.length);if(total>FoodLegacyNativeReadAccess.MAX_BATCH_BYTES)throw invalid("byte-capacity");
            var route=new FoodEndpointSaveWitness.Route(p.sourceRoute().dimension(),"entities",pos.x,pos.z);var digest=FoodEndpointSaveWitness.snapshotDigest(bytes);
            scan.append(pos.x).append(',').append(pos.z).append(':').append(digest).append('\n');
            var raw=FoodEndpointSnapshot.capture(route.dimension(),"entities",pos.x,pos.z,bytes,bytes.length==0,scope);
            for(var uuid:raw.entities())if(!seen.add(uuid))throw invalid("duplicate-native-uuid");if(seen.size()>65536)throw invalid("entity-capacity");
            if(raw.entities().contains(p.sourceUuid())){
                if(!route.equals(p.sourceRoute())||terminal&&authority!=null&&!authority.presenceRequired())throw invalid("source-revived-or-route");
                FoodActiveChildPickupDeathRuntimeFacts.source(p,raw,bytes);source=true;
            }
            if(raw.entities().contains(p.targetUuid())){
                if(!route.equals(p.targetRoute())||terminal)throw invalid("target-revived-or-route");
                FoodActiveChildPickupDeathRuntimeFacts.target(c,raw,bytes,false);target=true;
            }
            if(snapshots.put(route,new Snapshot(bytes,raw))!=null)throw invalid("duplicate-route");
            if(desired.contains(route))reads.add(new FoodScatterSaveEvidence.RouteRead(route,batch.readSession(),batch.writeGeneration(),
                    new FoodScatterSaveEvidence.NativeReadCut(batch.readSession(),batch.writeGeneration()),bytes.length,digest));
        }
        if(!snapshots.keySet().containsAll(desired)||terminal&&authority!=null&&source!=authority.presenceRequired())throw invalid("source-or-route-missing");
        if(!source&&!terminal&&c.sourceIntent()==null&&(fixedDeath==null||fixedDeath.sourceRetained()))throw invalid("source-absent-before-fixed-intent");
        var directory="child-death-native-directories-v1\nentities:"+storage.manifest().digest()+"\n";
        var evidence=new FoodScatterSaveEvidence.ReadEvidence(FoodEndpointSaveWitness.snapshotDigest(directory.getBytes(StandardCharsets.UTF_8)),
                FoodEndpointSaveWitness.snapshotDigest(scan.toString().getBytes(StandardCharsets.UTF_8)),storage.positions().size(),reads);
        return new Result(storage,snapshots,evidence,source,target);
    }
    private static List<ChunkPos> positions(FoodLegacyResidentRouteManifest manifest, Set<FoodEndpointSaveWitness.Route> desired) {
        var positions = new HashSet<>(manifest.chunks());
        desired.forEach(route -> positions.add(new ChunkPos(route.chunkX(), route.chunkZ())));
        if (positions.size() > FoodLegacyNativeReadAccess.MAX_CHUNKS) throw invalid("chunk-capacity");
        return positions.stream().sorted(Comparator.comparingInt((ChunkPos p) -> p.x).thenComparingInt(p -> p.z)).toList();
    }
    private static FoodLegacyResidentRouteManifest discover(Path directory) {
        try {
            if (Files.isSymbolicLink(directory)) throw invalid("directory-link");
            if (!Files.exists(directory, LinkOption.NOFOLLOW_LINKS)) {
                var parent = directory.getParent();
                if (parent == null || Files.isSymbolicLink(parent) || !Files.isDirectory(parent, LinkOption.NOFOLLOW_LINKS)) throw invalid("directory-parent");
                return new FoodLegacyResidentRouteManifest(FoodEndpointSaveWitness.snapshotDigest("child-pickup-absent-native-directory-v1\n".getBytes(StandardCharsets.UTF_8)), List.of());
            }
            return FoodLegacyResidentRouteManifest.discover(directory);
        } catch (IOException failure) { throw new CompletionException(failure); }
    }
    private static IllegalStateException invalid(String reason) { return new IllegalStateException("CHILD_DEATH_NATIVE_READ_" + reason); }
}
