package dev.zyzy.jev.city.durability;

import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;
import net.minecraft.world.storage.StorageKey;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

/** Exercises the production bridge with controlled native write ACKs; not a game/disk acceptance. */
class FoodScatterBridgeTest {
    @TempDir Path root;
    private static final class Worker implements FoodSaveAdmissionBridge.NativeWorker, FoodScatterNativeReadAccess {
        final String type; final UUID readSession = UUID.randomUUID();
        final List<Integer> writes = new CopyOnWriteArrayList<>();
        final AtomicInteger syncs = new AtomicInteger();
        volatile CompletableFuture<Void> ack = CompletableFuture.completedFuture(null);
        Worker(String type) { this.type = type; }
        public CompletableFuture<Void> jev$admissionOriginalSet(ChunkPos p, NbtCompound n) {
            return FoodSaveAdmissionBridge.bypass(this, FoodSaveAdmissionBridge.Operation.WRITE, () -> { writes.add(n.getInt("value")); return ack; });
        }
        public CompletableFuture<Void> jev$admissionOriginalBarrier(boolean sync) {
            return FoodSaveAdmissionBridge.bypass(this, FoodSaveAdmissionBridge.Operation.BARRIER, () -> { if (sync) syncs.incrementAndGet(); return CompletableFuture.completedFuture(null); });
        }
        public String jev$legacyDimension() { return "minecraft:overworld"; }
        public String jev$legacyStorageType() { return type; }
        public CompletableFuture<Batch> jev$legacyReadPersisted(List<ChunkPos> positions) { return jev$scatterReadPersisted(positions); }
        public CompletableFuture<Batch> jev$scatterReadPersisted(List<ChunkPos> positions) {
            return CompletableFuture.completedFuture(new Batch(readSession, 0, positions.stream().map(p -> new ChunkRead(p.x, p.z, new byte[0])).toList()));
        }
        public CompletableFuture<Void> jev$legacyVerifyCut(UUID session, long generation) {
            return session.equals(readSession) && generation == 0 ? CompletableFuture.completedFuture(null) : CompletableFuture.failedFuture(new IllegalStateException("wrong-read-cut"));
        }
    }
    private Worker worker(String type) {
        var worker = new Worker(type);
        FoodSaveAdmissionBridge.register(worker, new StorageKey("scatter-test", World.OVERWORLD, type), root.resolve(type));
        return worker;
    }
    private static NbtCompound raw(int value) {
        var n = new NbtCompound(); n.putInt("value", value);
        n.putIntArray("Position", new int[]{0, 0}); n.put("Entities", new NbtList());
        return n;
    }
    private static void awaitSize(List<?> list, int size) throws Exception {
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        while (list.size() < size && System.nanoTime() < until) Thread.sleep(1);
        assertEquals(size, list.size());
    }
    @Test void scatterTenRoutePublicationPreservesOrdinaryLimitAndDrainsRealPrefixAcknowledgements() throws Exception {
        var chunks = worker("chunk"); var entities = worker("entities"); var owner = new Object();
        var version = new AtomicInteger(); var versions = new CopyOnWriteArrayList<Integer>();
        var session = FoodSaveAdmissionBridge.open(owner, root, new FoodSaveAdmissionBridge.Authorizer() {
            public CompletionStage<OrderedSaveAdmission.Permit> authorize(OrderedSaveAdmission.Capture capture) { throw new AssertionError("freeze required"); }
            public FoodSaveAdmissionBridge.Authorizer freeze() {
                int observed = version.get();
                return capture -> { versions.add(observed); return CompletableFuture.completedFuture(OrderedSaveAdmission.Permit.forForced(capture, observed + 1)); };
            }
        });
        var routes = new ArrayList<FoodEndpointSaveWitness.Route>();
        routes.add(new FoodEndpointSaveWitness.Route("minecraft:overworld", "chunk", 0, 0));
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) routes.add(new FoodEndpointSaveWitness.Route("minecraft:overworld", "entities", x, z));
        assertThrows(RuntimeException.class, () -> session.fenceCaptureCutsAndPublish(routes, ignored -> fail("ordinary >2 route publication")));
        var firstAck = new CompletableFuture<Void>(); entities.ack = firstAck;
        var old = FoodSaveAdmissionBridge.interceptSet(entities, new ChunkPos(0, 0), raw(10)); awaitSize(entities.writes, 1);
        var cuts = session.fenceScatterCaptureCutsAndPublish(routes, published -> { assertEquals(10, published.size()); version.set(1); });
        var later = FoodSaveAdmissionBridge.interceptSet(entities, new ChunkPos(0, 0), raw(11));
        assertFalse(old.isDone()); assertFalse(later.isDone()); assertEquals(List.of(0), versions);
        var center = cuts.get(5); // source + [-1..1] x/z order: (0,0) is index 5.
        assertEquals(1, center.gateCaptureSequence()); assertFalse(center.completion().toCompletableFuture().isDone());
        entities.ack = CompletableFuture.completedFuture(null); firstAck.complete(null);
        old.get(3, TimeUnit.SECONDS); later.get(3, TimeUnit.SECONDS);
        for (var cut : cuts) cut.completion().toCompletableFuture().get(3, TimeUnit.SECONDS);
        assertEquals(List.of(0, 1), versions); assertEquals(List.of(10, 11), entities.writes);
        assertNull(session.status().firstFault()); assertTrue(entities.syncs.get() >= 1);
        var tooMany = new ArrayList<>(routes); tooMany.add(new FoodEndpointSaveWitness.Route("minecraft:overworld", "entities", 2, 0));
        assertThrows(RuntimeException.class, () -> session.fenceScatterCaptureCutsAndPublish(tooMany, ignored -> fail("unbounded routes")));
        FoodSaveAdmissionBridge.beforeNativeClose(chunks); FoodSaveAdmissionBridge.afterNativeClose(chunks);
        FoodSaveAdmissionBridge.beforeNativeClose(entities); FoodSaveAdmissionBridge.afterNativeClose(entities); session.releaseAfterNativeClose();
    }
    @Test void persistedReadSelectorUsesExactOriginalWorkerAndKeepsSessionsSeparate() throws Exception {
        var chunks = worker("chunk"); var entities = worker("entities");
        var session = FoodSaveAdmissionBridge.open(new Object(), root, capture -> CompletableFuture.completedFuture(OrderedSaveAdmission.Permit.forForced(capture, 1)));
        var chunkRoute = new FoodEndpointSaveWitness.Route("minecraft:overworld", "chunk", 1, 2);
        var entityRoute = new FoodEndpointSaveWitness.Route("minecraft:overworld", "entities", 1, 2);
        assertSame(chunks, session.scatterPersistedReader(chunkRoute)); assertSame(entities, session.scatterPersistedReader(entityRoute));
        var c = session.scatterPersistedReader(chunkRoute).jev$scatterReadPersisted(List.of(new ChunkPos(1, 2))).get();
        var e = session.scatterPersistedReader(entityRoute).jev$scatterReadPersisted(List.of(new ChunkPos(1, 2))).get();
        assertNotEquals(c.readSession(), e.readSession()); assertEquals(0, c.writeGeneration());
        chunks.jev$legacyVerifyCut(c.readSession(), c.writeGeneration()).get();
        assertThrows(ExecutionException.class, () -> chunks.jev$legacyVerifyCut(e.readSession(), 0).get());
        assertThrows(RuntimeException.class, () -> session.scatterPersistedReader(new FoodEndpointSaveWitness.Route("minecraft:the_nether", "entities", 1, 2)));
        FoodSaveAdmissionBridge.beforeNativeClose(chunks); FoodSaveAdmissionBridge.afterNativeClose(chunks);
        assertThrows(RuntimeException.class, () -> session.scatterPersistedReader(chunkRoute));
        FoodSaveAdmissionBridge.beforeNativeClose(entities); FoodSaveAdmissionBridge.afterNativeClose(entities); session.releaseAfterNativeClose();
        assertThrows(RuntimeException.class, () -> session.scatterPersistedReader(entityRoute));
    }
}
