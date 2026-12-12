package dev.zyzy.jev.city.durability;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.nbt.*;
import net.minecraft.util.math.ChunkPos;

/** Bounded full native entity-directory observation on the original worker.
 * No cache reads, entity construction, inventory restoration or save permission.
 * A target-after observation does not establish COMMIT or SOURCE_INTENT: the
 * owner must bind it to authoritative forced records before acting. */
public final class FoodScatterChildPickupRecoveryReads {
    private FoodScatterChildPickupRecoveryReads() { }
    public record Snapshot(byte[] raw, FoodEndpointSnapshot.Projection projection) {
        public Snapshot { raw = Objects.requireNonNull(raw).clone(); Objects.requireNonNull(projection); }
        @Override public byte[] raw() { return raw.clone(); }
    }
    private record Storage(Path directory, FoodScatterNativeReadAccess reader,
            FoodLegacyResidentRouteManifest manifest, List<ChunkPos> positions,
            FoodLegacyNativeReadAccess.Batch batch) { }
    public static final class Result {
        private final FoodScatterChildPickupPlan plan;
        private final FoodEndpointSaveWitness.Route targetRoute;
        private final Storage storage;
        private final Map<FoodEndpointSaveWitness.Route, Snapshot> snapshots;
        private final boolean sourcePresent, targetBefore;
        private final FoodEndpointReceipt targetReceipt;
        private final FoodScatterSaveEvidence.ReadEvidence evidence;
        private Result(FoodScatterChildPickupPlan plan, FoodEndpointSaveWitness.Route targetRoute, Storage storage,
                Map<FoodEndpointSaveWitness.Route, Snapshot> snapshots, boolean sourcePresent,
                boolean targetBefore, FoodEndpointReceipt targetReceipt, FoodScatterSaveEvidence.ReadEvidence evidence) {
            this.plan = plan; this.targetRoute = targetRoute; this.storage = storage; this.snapshots = Map.copyOf(snapshots);
            this.sourcePresent = sourcePresent; this.targetBefore = targetBefore;
            this.targetReceipt = targetReceipt; this.evidence = evidence;
        }
        /** All scanned routes, including the desired source/target even when
         * unallocated. The owner validates foreign financial authority against
         * this same immutable native batch before accepting its decision. */
        public Map<FoodEndpointSaveWitness.Route, Snapshot> snapshots() { return snapshots; }
        public Snapshot source() { return snapshots.get(plan.sourceRoute()); }
        public Snapshot target() { return snapshots.get(targetRoute); }
        public boolean sourcePresent() { return sourcePresent; }
        public boolean targetBefore() { return targetBefore; }
        public FoodEndpointReceipt targetReceipt() { return targetReceipt; }
        public FoodScatterSaveEvidence.ReadEvidence evidence() { return evidence; }
        /** Repeat after the owner's write drain; these bytes are not permanent
         * authority merely because the initial directory and cut matched. */
        public CompletionStage<Void> verifyUnchanged() { return verify(storage); }
    }
    public static CompletionStage<Result> scan(Path entitiesDir, FoodScatterChildPickupPlan plan,
            FoodScatterGroupProjection.Scope allRegisteredScope, FoodScatterNativeReadAccess entityReader) {
        return scanActual(entitiesDir, plan, allRegisteredScope, entityReader, null);
    }
    /** The owner must first validate this exact forced context against its
     * immutable index. This reader observes current native bytes only; a sealed
     * receipt supplied here does not grant an IO or reconstruction permission. */
    public static CompletionStage<Result> scanSettled(Path entitiesDir, FoodScatterChildPickupPlan plan,
            FoodScatterGroupProjection.Scope allRegisteredScope, FoodScatterNativeReadAccess entityReader,
            FoodScatterChildReproofRecords.Context context) {
        Objects.requireNonNull(plan); Objects.requireNonNull(context);
        if (!context.transactionId().equals(plan.transactionId()) || !context.planHash().equals(plan.headHash())
                || !context.targetReceipt().journalId().equals(plan.journalId())
                || !context.targetReceipt().identity().equals(plan.targetBefore().identity())
                || !context.targetBirth().equals(plan.targetBirth())) throw invalid("settled-context");
        return scanActual(entitiesDir, plan, allRegisteredScope, entityReader, context);
    }
    private static CompletionStage<Result> scanActual(Path entitiesDir, FoodScatterChildPickupPlan plan,
            FoodScatterGroupProjection.Scope allRegisteredScope, FoodScatterNativeReadAccess entityReader,
            FoodScatterChildReproofRecords.Context context) {
        Objects.requireNonNull(plan); Objects.requireNonNull(allRegisteredScope);
        var targetRoute = context == null ? plan.targetRoute() : context.targetRoute();
        if (entityReader == null || !"minecraft:overworld".equals(plan.sourceRoute().dimension())
                || !plan.sourceRoute().dimension().equals(targetRoute.dimension())
                || !plan.sourceRoute().dimension().equals(entityReader.jev$legacyDimension())
                || !"entities".equals(entityReader.jev$legacyStorageType())
                || !"entities".equals(plan.sourceRoute().storageType()) || !"entities".equals(targetRoute.storageType())) throw invalid("worker-scope");
        var member = allRegisteredScope.member(plan.sourceUuid());
        if (member == null || !plan.originalOrigin().equals(member.finalOrigin())
                || !plan.sourceBefore().equals(member.finalReceipt())
                || !FoodSourceScatterPlan.same(plan.sourceBeforeImage(), member.image())) throw invalid("source-scope");
        var desired = Set.copyOf(new LinkedHashSet<>(List.of(plan.sourceRoute(), targetRoute)));
        var directory = Objects.requireNonNull(entitiesDir).toAbsolutePath().normalize();
        return CompletableFuture.supplyAsync(() -> discover(directory)).thenCompose(manifest -> {
            var positions = positions(manifest, desired);
            return entityReader.jev$scatterReadPersisted(positions)
                    .thenApply(batch -> new Storage(directory, entityReader, manifest, positions, batch));
        }).thenCompose(storage -> verify(storage).thenCompose(ignored -> CompletableFuture.supplyAsync(
                () -> project(plan, allRegisteredScope, desired, storage, context))));
    }
    private static CompletionStage<Void> verify(Storage storage) {
        return CompletableFuture.runAsync(() -> requireManifest(storage))
                .thenCompose(ignored -> storage.reader().jev$legacyVerifyCut(storage.batch().readSession(), storage.batch().writeGeneration()))
                .thenRunAsync(() -> requireManifest(storage));
    }
    private static void requireManifest(Storage storage) {
        if (!storage.manifest().equals(discover(storage.directory()))) throw invalid("directory-changed");
    }
    private static Result project(FoodScatterChildPickupPlan plan, FoodScatterGroupProjection.Scope scope,
            Set<FoodEndpointSaveWitness.Route> desired, Storage storage, FoodScatterChildReproofRecords.Context context) {
        var batch = storage.batch();
        if (batch.chunks().size() != storage.positions().size()) throw invalid("read-count");
        var allocated = new HashSet<>(storage.manifest().chunks());
        var snapshots = new LinkedHashMap<FoodEndpointSaveWitness.Route, Snapshot>();
        var seen = new HashSet<UUID>(); var reads = new ArrayList<FoodScatterSaveEvidence.RouteRead>();
        var scan = new StringBuilder("child-pickup-native-scan-v1\nentities:").append(batch.readSession()).append(':').append(batch.writeGeneration()).append('\n');
        boolean sourcePresent = false, targetSeen = false, targetBefore = false;
        FoodEndpointReceipt targetReceipt = context == null ? null : context.targetReceipt();
        var targetRoute = context == null ? plan.targetRoute() : context.targetRoute();
        int total = 0;
        for (int i = 0; i < storage.positions().size(); i++) {
            var pos = storage.positions().get(i); var read = batch.chunks().get(i); byte[] raw = read.rawNbt();
            if (read.chunkX() != pos.x || read.chunkZ() != pos.z) throw invalid("read-position");
            if (allocated.contains(pos) && raw.length == 0) throw invalid("allocated-read-missing");
            total = Math.addExact(total, raw.length);
            if (total > FoodLegacyNativeReadAccess.MAX_BATCH_BYTES) throw invalid("byte-capacity");
            var route = new FoodEndpointSaveWitness.Route(plan.sourceRoute().dimension(), "entities", pos.x, pos.z);
            var digest = FoodEndpointSaveWitness.snapshotDigest(raw);
            scan.append(pos.x).append(',').append(pos.z).append(':').append(digest).append('\n');
            var projected = FoodEndpointSnapshot.capture(route.dimension(), route.storageType(), pos.x, pos.z, raw, raw.length == 0, scope);
            for (var id : projected.entities()) if (!seen.add(id)) throw invalid("duplicate-native-uuid");
            if (seen.size() > 65536) throw invalid("entity-capacity");
            if (projected.entities().contains(plan.sourceUuid())) {
                if (context != null) throw invalid("settled-source-present");
                var item = projected.scatterItems().items().get(plan.sourceUuid());
                if (!route.equals(plan.sourceRoute()) || item == null || !item.isFinal()
                        || !item.origin().equals(plan.originalOrigin()) || !item.receipt().equals(plan.sourceBefore())
                        || !FoodSourceScatterPlan.same(item.image(), plan.sourceBeforeImage())) throw invalid("source-native-head");
                requirePosition(projected, plan.sourceUuid(), plan.sourceX(), plan.sourceY(), plan.sourceZ());
                var root = rootEntity(raw, plan.sourceUuid(), "minecraft:item");
                if (!root.contains("Health", 2) || root.getShort("Health") <= 0
                        || !root.contains("PickupDelay", 2) || root.getShort("PickupDelay") != 0) throw invalid("source-life");
                sourcePresent = true;
            }
            if (projected.entities().contains(plan.targetUuid())) {
                if (context != null && context.targetMode() == FoodScatterChildReproofRecords.TargetMode.SEALED_DEATH_NEGATIVE) throw invalid("settled-dead-target-present");
                if (!route.equals(targetRoute)) throw invalid("target-route");
                var endpoint = projected.endpoints().stream().filter(e -> e.receipt().identity().endpointId().equals(plan.targetUuid())).findFirst().orElseThrow(() -> invalid("target-head-missing"));
                targetReceipt = endpoint.receipt();
                if (context != null) {
                    if (!targetReceipt.equals(context.targetReceipt()) || !FoodSourceScatterPlan.same(endpoint.image(), context.targetImage())
                            || projected.births().stream().noneMatch(b -> b.birth().equals(context.targetBirth()))
                            || projected.cancellations().stream().anyMatch(c -> c.cancellation().identity().endpointId().equals(plan.targetUuid()))) throw invalid("settled-target-head");
                    var position = projected.positions().get(plan.targetUuid());
                    if (position == null || Math.floor(position.x() / 16) != route.chunkX()
                            || Math.floor(position.z() / 16) != route.chunkZ()) throw invalid("settled-target-position");
                } else {
                targetBefore = targetReceipt.equals(plan.targetBefore()) && FoodSourceScatterPlan.same(endpoint.image(), plan.targetBeforeImage());
                boolean after = targetReceipt.isSuccessorOf(plan.targetBefore())
                        && targetReceipt.phase() == FoodEndpointReceipt.Phase.APPLIED
                        && targetReceipt.operationId().equals(plan.operationId()) && plan.transactionId().equals(targetReceipt.transactionId())
                        && targetReceipt.requiredWalSequence() > plan.requiredWalSequence()
                        && targetReceipt.imageHash().equals(plan.targetAfterImage().digest())
                        && FoodSourceScatterPlan.same(endpoint.image(), plan.targetAfterImage());
                if (!targetBefore && !after) throw invalid("target-before-or-after");
                plan.requireTarget(projected, targetReceipt, targetBefore ? plan.targetBeforeImage() : plan.targetAfterImage());
                }
                var root = rootEntity(raw, plan.targetUuid(), "minecraft:villager");
                if (context != null && root.contains("Passengers")) throw invalid("native-root");
                if (!root.contains("Health", 5) || !Float.isFinite(root.getFloat("Health")) || root.getFloat("Health") <= 0
                        || !root.contains("DeathTime", 2) || root.getShort("DeathTime") != 0) throw invalid("target-life");
                targetSeen = true;
            }
            if (snapshots.put(route, new Snapshot(raw, projected)) != null) throw invalid("duplicate-route");
            if (desired.contains(route)) {
                reads.add(new FoodScatterSaveEvidence.RouteRead(route, batch.readSession(), batch.writeGeneration(),
                        new FoodScatterSaveEvidence.NativeReadCut(batch.readSession(), batch.writeGeneration()), raw.length, digest));
            }
        }
        boolean deadTarget = context != null && context.targetMode() == FoodScatterChildReproofRecords.TargetMode.SEALED_DEATH_NEGATIVE;
        if (!snapshots.keySet().containsAll(desired) || !deadTarget && !targetSeen) throw invalid("target-or-route-missing");
        if (!sourcePresent && targetBefore) throw invalid("source-absent-target-before");
        var directory = "child-pickup-native-directories-v1\nentities:" + storage.manifest().digest() + "\n";
        var evidence = new FoodScatterSaveEvidence.ReadEvidence(FoodEndpointSaveWitness.snapshotDigest(directory.getBytes(StandardCharsets.UTF_8)),
                FoodEndpointSaveWitness.snapshotDigest(scan.toString().getBytes(StandardCharsets.UTF_8)), storage.positions().size(), reads);
        return new Result(plan, targetRoute, storage, snapshots, sourcePresent, targetBefore, targetReceipt, evidence);
    }
    private static void requirePosition(FoodEndpointSnapshot.Projection raw, UUID id, double x, double y, double z) {
        var pos = raw.positions().get(id);
        if (pos == null || Double.compare(pos.x(), x) != 0 || Double.compare(pos.y(), y) != 0 || Double.compare(pos.z(), z) != 0) throw invalid("source-position");
    }
    private static NbtCompound rootEntity(byte[] raw, UUID uuid, String id) {
        final NbtCompound root;
        try { root = FoodSaveAdmissionBridge.decode(raw); }
        catch (IOException malformed) { throw invalid("native-root"); }
        if (!(root.get("Entities") instanceof NbtList entities) || entities.getHeldType() != 10) throw invalid("native-root");
        NbtCompound found = null;
        for (var value : entities) {
            var node = (NbtCompound) value;
            if (!node.containsUuid("UUID") || !node.getUuid("UUID").equals(uuid)) continue;
            if (found != null || !id.equals(node.getString("id"))
                    || node.contains("Passengers") && (!(node.get("Passengers") instanceof NbtList passengers) || !passengers.isEmpty())) throw invalid("native-root");
            found = node;
        }
        if (found == null) throw invalid("native-root");
        return found;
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
    private static IllegalStateException invalid(String reason) { return new IllegalStateException("CHILD_PICKUP_NATIVE_READ_" + reason); }
}
