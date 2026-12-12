package dev.zyzy.jev.city.durability;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;
import net.minecraft.world.storage.StorageKey;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class FoodSaveAdmissionBridgeTest {
    @Test void atomicTwoRouteCutPublishesBeforeAnyPostCutCaptureFreezesAndDrainsRealOldNativeAck()throws Exception{
        var source=worker("chunk");var target=worker("entities");
        var sourceAck=new CompletableFuture<Void>();var targetAck=new CompletableFuture<Void>();source.write=sourceAck;target.write=targetAck;
        var authority=new AtomicInteger();var frozen=new CopyOnWriteArrayList<Integer>();var captures=new CopyOnWriteArrayList<OrderedSaveAdmission.Capture>();
        var oldPermits=new java.util.concurrent.ConcurrentHashMap<String,CompletableFuture<OrderedSaveAdmission.Permit>>();
        var session=FoodSaveAdmissionBridge.open(owner,root,new FoodSaveAdmissionBridge.Authorizer(){
            @Override public java.util.concurrent.CompletionStage<OrderedSaveAdmission.Permit> authorize(OrderedSaveAdmission.Capture c){throw new AssertionError("Only frozen authority may authorize");}
            @Override public FoodSaveAdmissionBridge.Authorizer freeze(){
                int version=authority.get();frozen.add(version);
                return c->{if(version==0){var p=new CompletableFuture<OrderedSaveAdmission.Permit>();oldPermits.put(c.owner().storageType(),p);captures.add(c);return p;}captures.add(c);return CompletableFuture.completedFuture(OrderedSaveAdmission.Permit.forForced(c,2));};
            }
        });
        var entity=snapshot(10);entity.put("Entities",new NbtList());
        var beforeSource=FoodSaveAdmissionBridge.interceptSet(source,pos,snapshot(10));var beforeTarget=FoodSaveAdmissionBridge.interceptSet(target,pos,entity);awaitCount(captures,2);
        var sourceRoute=new FoodEndpointSaveWitness.Route("minecraft:overworld","chunk",pos.x,pos.z);var targetRoute=new FoodEndpointSaveWitness.Route("minecraft:overworld","entities",pos.x,pos.z);
        var entered=new java.util.concurrent.CountDownLatch(1);var release=new java.util.concurrent.CountDownLatch(1);
        var result=new CompletableFuture<List<FoodSaveAdmissionBridge.ScopedCaptureCut>>();
        var publisher=new Thread(()->{try{result.complete(session.fenceCaptureCutsAndPublish(List.of(targetRoute,sourceRoute),cuts->{entered.countDown();try{if(!release.await(3,TimeUnit.SECONDS))throw new AssertionError("Publication was not released");}catch(InterruptedException e){throw new AssertionError(e);}authority.set(1);}));}catch(Throwable e){result.completeExceptionally(e);}},"test-two-route-publication");
        var afterSource=new CompletableFuture<CompletableFuture<Void>>();var afterTarget=new CompletableFuture<CompletableFuture<Void>>();
        var sourceThread=new Thread(()->{try{afterSource.complete(FoodSaveAdmissionBridge.interceptSet(source,pos,snapshot(11)));}catch(Throwable e){afterSource.completeExceptionally(e);}},"test-post-cut-source");
        var targetThread=new Thread(()->{try{var n=snapshot(11);n.put("Entities",new NbtList());afterTarget.complete(FoodSaveAdmissionBridge.interceptSet(target,pos,n));}catch(Throwable e){afterTarget.completeExceptionally(e);}},"test-post-cut-target");
        try{
            publisher.start();assertTrue(entered.await(3,TimeUnit.SECONDS));sourceThread.start();targetThread.start();
            long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(3);while(System.nanoTime()<deadline&&(sourceThread.getState()!=Thread.State.BLOCKED||targetThread.getState()!=Thread.State.BLOCKED))Thread.sleep(1);
            assertEquals(Thread.State.BLOCKED,sourceThread.getState());assertEquals(Thread.State.BLOCKED,targetThread.getState());
            assertEquals(List.of(0,0),frozen);assertFalse(afterSource.isDone());assertFalse(afterTarget.isDone());
            release.countDown();var cuts=result.get(3,TimeUnit.SECONDS);var postSource=afterSource.get(3,TimeUnit.SECONDS);var postTarget=afterTarget.get(3,TimeUnit.SECONDS);
            assertEquals(List.of(0,0,1,1),frozen);assertTrue(cuts.stream().allMatch(c->c.gateCaptureSequence()==1));
            assertEquals(2,captures.size(),"Post-cut captures freeze the new authority but await the original permit, native ACK and cut fence before authorization");
            assertEquals(0,source.actual.size());assertEquals(0,target.actual.size());assertFalse(postSource.isDone());assertFalse(postTarget.isDone());
            for(var c:captures)if(c.sequence()==1)oldPermits.get(c.owner().storageType()).complete(OrderedSaveAdmission.Permit.forForced(c,1));
            awaitCount(source.actual,1);awaitCount(target.actual,1);assertTrue(cuts.stream().noneMatch(c->c.completion().toCompletableFuture().isDone()));
            assertEquals(10,source.actual.getFirst().getInt("test"));assertEquals(10,target.actual.getFirst().getInt("test"));assertFalse(postSource.isDone());assertFalse(postTarget.isDone());
            source.write=CompletableFuture.completedFuture(null);target.write=CompletableFuture.completedFuture(null);sourceAck.complete(null);targetAck.complete(null);done(beforeSource);done(beforeTarget);
            for(var cut:cuts)cut.completion().toCompletableFuture().get(3,TimeUnit.SECONDS);awaitCount(captures,4);done(postSource);done(postTarget);
            assertEquals(List.of(10,11),source.actual.stream().map(n->n.getInt("test")).toList());assertEquals(List.of(10,11),target.actual.stream().map(n->n.getInt("test")).toList());
            assertEquals(1,source.syncs.get());assertEquals(1,target.syncs.get());assertNull(session.status().firstFault());
        }finally{release.countDown();publisher.join(3000);sourceThread.join(3000);targetThread.join(3000);}
        assertFalse(publisher.isAlive());assertFalse(sourceThread.isAlive());assertFalse(targetThread.isAlive());
    }
    @Test void atomicSourceCutUsesGateSequenceAndIgnoresOtherChunkHeldPermit()throws Exception{
        var worker=worker("region");var sourceCapture=new CompletableFuture<OrderedSaveAdmission.Capture>();var otherCapture=new CompletableFuture<OrderedSaveAdmission.Capture>();
        var laterCapture=new CompletableFuture<OrderedSaveAdmission.Capture>();var sourcePermit=new CompletableFuture<OrderedSaveAdmission.Permit>();
        var otherPermit=new CompletableFuture<OrderedSaveAdmission.Permit>();var laterPermit=new CompletableFuture<OrderedSaveAdmission.Permit>();
        var session=FoodSaveAdmissionBridge.open(owner,root,new FoodSaveAdmissionBridge.Authorizer(){
            @Override public boolean requiresAdmission(String d,String t,int x,int z,NbtCompound n){return n.getBoolean("financial");}
            @Override public java.util.concurrent.CompletionStage<OrderedSaveAdmission.Permit> authorize(OrderedSaveAdmission.Capture c){
                try{int value=FoodSaveAdmissionBridge.decode(c.payload()).getInt("test");
                    if(value==100){sourceCapture.complete(c);return sourcePermit;}if(value==101){otherCapture.complete(c);return otherPermit;}
                    laterCapture.complete(c);return laterPermit;
                }catch(IOException e){throw new AssertionError(e);}
            }
        });
        for(int i=0;i<7;i++)done(FoodSaveAdmissionBridge.interceptSet(worker,new ChunkPos(20+i,20),snapshot(i)));
        var sourceNbt=snapshot(100);sourceNbt.putBoolean("financial",true);var source=FoodSaveAdmissionBridge.interceptSet(worker,pos,sourceNbt);
        var first=sourceCapture.get(3,TimeUnit.SECONDS);var otherNbt=snapshot(101);otherNbt.putBoolean("financial",true);
        var other=FoodSaveAdmissionBridge.interceptSet(worker,new ChunkPos(8,9),otherNbt);var unrelated=otherCapture.get(3,TimeUnit.SECONDS);
        var nativeSync=new CompletableFuture<Void>();worker.sync=nativeSync;
        var cut=session.fenceCaptureCut("minecraft:overworld","region",pos.x,pos.z);assertEquals(2,cut.gateCaptureSequence());assertFalse(cut.completion().toCompletableFuture().isDone());
        var postNbt=snapshot(102);postNbt.putBoolean("financial",true);var post=FoodSaveAdmissionBridge.interceptSet(worker,pos,postNbt);
        sourcePermit.complete(OrderedSaveAdmission.Permit.forForced(first,1));done(source);awaitSyncs(worker,1);
        var after=laterCapture.get(3,TimeUnit.SECONDS);assertTrue(after.sequence()>cut.gateCaptureSequence());
        laterPermit.complete(OrderedSaveAdmission.Permit.forForced(after,1));assertFalse(post.isDone());assertFalse(other.isDone());assertEquals(8,worker.actual.size());
        nativeSync.complete(null);var fact=cut.completion().toCompletableFuture().get(3,TimeUnit.SECONDS);done(post);
        assertEquals(9,fact.submissionSequence());assertNotEquals(cut.gateCaptureSequence(),fact.submissionSequence());assertFalse(other.isDone());
        assertEquals(Integer.valueOf(pos.x),fact.chunkX());assertEquals(1,worker.syncs.get());
        otherPermit.complete(OrderedSaveAdmission.Permit.forForced(unrelated,1));done(other);assertNull(session.status().firstFault());
    }
    @Test void successorScopedCutCannotBeOpenedByEarlierCutCompletion()throws Exception{
        var worker=worker("region");var firstSync=new CompletableFuture<Void>();worker.sync=firstSync;
        var session=FoodSaveAdmissionBridge.open(owner,root,passthroughAuthorizer());
        var one=session.fenceCaptureCut("minecraft:overworld","region",pos.x,pos.z);awaitSyncs(worker,1);
        var first=FoodSaveAdmissionBridge.interceptSet(worker,pos,snapshot(1));
        var two=session.fenceCaptureCut("minecraft:overworld","region",pos.x,pos.z);
        var secondSync=new CompletableFuture<Void>();worker.sync=secondSync;firstSync.complete(null);
        one.completion().toCompletableFuture().get(3,TimeUnit.SECONDS);done(first);awaitSyncs(worker,2);
        var post=FoodSaveAdmissionBridge.interceptSet(worker,pos,snapshot(2));assertFalse(post.isDone());assertFalse(two.completion().toCompletableFuture().isDone());
        assertEquals(1,worker.actual.size());secondSync.complete(null);two.completion().toCompletableFuture().get(3,TimeUnit.SECONDS);done(post);
        assertEquals(List.of(1,2),worker.actual.stream().map(n->n.getInt("test")).toList());assertEquals(1,worker.maximumActiveSyncs.get());
        assertEquals(0,one.gateCaptureSequence());assertEquals(0,two.gateCaptureSequence()); // Both captures used native passthrough, not the gate.
    }
    @Test void scopedCutNativeFailureKeepsPostCutCaptureIsolatedAndCloseRejected()throws Exception{
        var worker=worker("region");var nativeSync=new CompletableFuture<Void>();worker.sync=nativeSync;
        var session=FoodSaveAdmissionBridge.open(owner,root,passthroughAuthorizer());
        var cut=session.fenceCaptureCut("minecraft:overworld","region",pos.x,pos.z);awaitSyncs(worker,1);
        var post=FoodSaveAdmissionBridge.interceptSet(worker,pos,snapshot(3));assertFalse(post.isDone());
        nativeSync.completeExceptionally(new IOException("private native failure"));
        assertThrows(Exception.class,()->cut.completion().toCompletableFuture().get(3,TimeUnit.SECONDS));assertThrows(Exception.class,()->done(post));
        assertEquals(0,worker.actual.size());assertNotNull(session.status().firstFault());assertThrows(IOException.class,()->FoodSaveAdmissionBridge.beforeNativeClose(worker));
    }
    @Test void capturePrefixNativeSyncCanPrecedeHeldOtherChunkAndFullBarrier()throws Exception{
        var worker=worker("region");var sourcePos=new ChunkPos(8,9);var capturedSource=new CompletableFuture<OrderedSaveAdmission.Capture>();
        var capturedDestination=new CompletableFuture<OrderedSaveAdmission.Capture>();var permit=new CompletableFuture<OrderedSaveAdmission.Permit>();
        var session=FoodSaveAdmissionBridge.open(owner,root,c->{
            if(c.chunk().equals(new OrderedSaveAdmission.Chunk(sourcePos.x,sourcePos.z))){capturedSource.complete(c);return permit;}
            capturedDestination.complete(c);return CompletableFuture.completedFuture(OrderedSaveAdmission.Permit.forForced(c,1));
        });
        var source=FoodSaveAdmissionBridge.interceptSet(worker,sourcePos,snapshot(1));var sourceCapture=capturedSource.get(3,TimeUnit.SECONDS);
        var destination=FoodSaveAdmissionBridge.interceptSet(worker,pos,snapshot(2));var target=capturedDestination.get(3,TimeUnit.SECONDS);done(destination);
        var full=FoodSaveAdmissionBridge.interceptBarrier(worker,true);assertFalse(full.isDone());
        done(session.syncCapturePrefix(target).toCompletableFuture());assertEquals(1,worker.syncs.get());assertFalse(source.isDone());assertFalse(full.isDone());
        permit.complete(OrderedSaveAdmission.Permit.forForced(sourceCapture,1));done(source);done(full);assertEquals(2,worker.syncs.get());assertNull(session.status().firstFault());
    }
    @Test void prefixWaitsEarlierSameChunkPassthroughButDoesNotWaitLaterHeldCapture()throws Exception{
        var worker=worker("region");var firstAck=new CompletableFuture<Void>();worker.write=firstAck;
        var targetCapture=new CompletableFuture<OrderedSaveAdmission.Capture>();var laterCapture=new CompletableFuture<OrderedSaveAdmission.Capture>();var laterPermit=new CompletableFuture<OrderedSaveAdmission.Permit>();
        var session=FoodSaveAdmissionBridge.open(owner,root,new FoodSaveAdmissionBridge.Authorizer(){
            @Override public boolean requiresAdmission(String d,String t,int x,int z,NbtCompound n){return n.getInt("test")!=1;}
            @Override public java.util.concurrent.CompletionStage<OrderedSaveAdmission.Permit> authorize(OrderedSaveAdmission.Capture c){
                try{if(FoodSaveAdmissionBridge.decode(c.payload()).getInt("test")==2){targetCapture.complete(c);return CompletableFuture.completedFuture(OrderedSaveAdmission.Permit.forForced(c,1));}}
                catch(IOException e){throw new AssertionError(e);}laterCapture.complete(c);return laterPermit;
            }
        });
        var first=FoodSaveAdmissionBridge.interceptSet(worker,pos,snapshot(1));
        worker.write=CompletableFuture.completedFuture(null);var target=FoodSaveAdmissionBridge.interceptSet(worker,pos,snapshot(2));
        var capture=targetCapture.get(3,TimeUnit.SECONDS);var later=FoodSaveAdmissionBridge.interceptSet(worker,pos,snapshot(3));
        var sync=session.syncCapturePrefix(capture).toCompletableFuture();assertFalse(sync.isDone());assertEquals(0,worker.syncs.get());
        firstAck.complete(null);done(first);done(target);done(sync);assertEquals(1,worker.syncs.get());assertFalse(later.isDone());
        laterPermit.complete(OrderedSaveAdmission.Permit.forForced(laterCapture.get(3,TimeUnit.SECONDS),1));done(later);
    }
    @Test void prefixNativeBarriersStillSerializeAndMustActuallyFinish()throws Exception{
        var worker=worker("region");var captures=new CopyOnWriteArrayList<OrderedSaveAdmission.Capture>();
        var session=FoodSaveAdmissionBridge.open(owner,root,c->{captures.add(c);return CompletableFuture.completedFuture(OrderedSaveAdmission.Permit.forForced(c,1));});
        done(FoodSaveAdmissionBridge.interceptSet(worker,pos,snapshot(1)));awaitCount(captures,1);
        var firstNative=new CompletableFuture<Void>();worker.sync=firstNative;
        var one=session.syncCapturePrefix(captures.getFirst()).toCompletableFuture();awaitSyncs(worker,1);
        var two=session.syncCapturePrefix(captures.getFirst()).toCompletableFuture();assertFalse(one.isDone());assertFalse(two.isDone());
        var secondNative=new CompletableFuture<Void>();worker.sync=secondNative;firstNative.complete(null);done(one);awaitSyncs(worker,2);assertFalse(two.isDone());
        secondNative.complete(null);done(two);assertEquals(1,worker.maximumActiveSyncs.get());assertNull(session.status().firstFault());
    }
    @Test void prefixRejectsForeignWorkerGenerationAndNativeClose()throws Exception{
        var worker=worker("region");var captured=new CompletableFuture<OrderedSaveAdmission.Capture>();
        var session=FoodSaveAdmissionBridge.open(owner,root,c->{captured.complete(c);return CompletableFuture.completedFuture(OrderedSaveAdmission.Permit.forForced(c,1));});
        done(FoodSaveAdmissionBridge.interceptSet(worker,pos,snapshot(1)));var capture=captured.get(3,TimeUnit.SECONDS);
        var foreign=new OrderedSaveAdmission(capture.owner(),4,100,Runnable::run);var other=foreign.submit(new OrderedSaveAdmission.Chunk(pos.x,pos.z),java.util.UUID.randomUUID(),OrderedSaveAdmission.Kind.SNAPSHOT,new byte[]{1},
                c->CompletableFuture.completedFuture(OrderedSaveAdmission.Permit.forForced(c,1)),c->CompletableFuture.completedFuture(null));
        assertThrows(java.util.concurrent.ExecutionException.class,()->done(session.syncCapturePrefix(other.capture()).toCompletableFuture()));assertEquals(0,worker.syncs.get());
        FoodSaveAdmissionBridge.beforeNativeClose(worker);FoodSaveAdmissionBridge.afterNativeClose(worker);
        assertThrows(java.util.concurrent.ExecutionException.class,()->done(session.syncCapturePrefix(capture).toCompletableFuture()));assertEquals(0,worker.syncs.get());
    }
    @TempDir Path root;
    private final Object owner = new Object();
    private final ChunkPos pos = new ChunkPos(1, 2);
    private static final class FakeWorker implements FoodSaveAdmissionBridge.NativeWorker, DurabilityStorageAccess.Worker {
        final List<NbtCompound> actual = new CopyOnWriteArrayList<>();
        final AtomicInteger deletes = new AtomicInteger(), syncs = new AtomicInteger();
        final AtomicInteger activeSyncs = new AtomicInteger(),maximumActiveSyncs = new AtomicInteger();
        volatile CompletableFuture<Void> write = CompletableFuture.completedFuture(null);
        volatile CompletableFuture<Void> sync = CompletableFuture.completedFuture(null);
        @Override public CompletableFuture<Void> jev$sync() {
            var admitted=FoodSaveAdmissionBridge.interceptBarrier(this,true);
            return admitted==null?jev$admissionOriginalBarrier(true):admitted;
        }
        @Override public CompletableFuture<Void> jev$admissionOriginalSet(ChunkPos pos, NbtCompound nbt) {
            return FoodSaveAdmissionBridge.bypass(this, FoodSaveAdmissionBridge.Operation.WRITE, () -> {
                assertNull(FoodSaveAdmissionBridge.interceptSet(this, pos, nbt));
                if (nbt == null) deletes.incrementAndGet(); else actual.add(nbt);
                return write;
            });
        }
        @Override public CompletableFuture<Void> jev$admissionOriginalBarrier(boolean sync) {
            return FoodSaveAdmissionBridge.bypass(this, FoodSaveAdmissionBridge.Operation.BARRIER, () -> {
                assertNull(FoodSaveAdmissionBridge.interceptBarrier(this, sync));
                if (sync) {
                    syncs.incrementAndGet();int active=activeSyncs.incrementAndGet();maximumActiveSyncs.accumulateAndGet(active,Math::max);
                    return this.sync.whenComplete((unused,failure)->activeSyncs.decrementAndGet());
                }
                return this.sync;
            });
        }
    }
    private FakeWorker worker(String type) {
        var worker = new FakeWorker();
        FoodSaveAdmissionBridge.register(worker, new StorageKey("test", World.OVERWORLD, type), root.resolve(type));
        return worker;
    }
    private NbtCompound snapshot(int value) {
        NbtCompound nbt = new NbtCompound(); nbt.putInt("test", value); return nbt;
    }
    private static void done(CompletableFuture<Void> future) throws Exception { future.get(3, TimeUnit.SECONDS); }

    @Test void inactiveStorageHasNoInterceptionAndNormalCloseIsUnchanged() throws Exception {
        FakeWorker worker = worker("region");
        assertNull(FoodSaveAdmissionBridge.interceptSet(worker, pos, snapshot(1)));
        assertNull(FoodSaveAdmissionBridge.interceptBarrier(worker, true));
        FoodSaveAdmissionBridge.beforeNativeClose(worker);
        FoodSaveAdmissionBridge.afterNativeClose(worker);
        assertEquals(0, worker.actual.size()); assertEquals(0, worker.syncs.get());
    }

    @Test void heldPermitCapturesImmutableNbtAndBarrierIncludesOuterFuture() throws Exception {
        FakeWorker worker = worker("region");
        var captured = new CompletableFuture<OrderedSaveAdmission.Capture>();
        var permit = new CompletableFuture<OrderedSaveAdmission.Permit>();
        var session = FoodSaveAdmissionBridge.open(owner, root, capture -> { captured.complete(capture); return permit; });
        NbtCompound original = snapshot(1);
        var saved = FoodSaveAdmissionBridge.interceptSet(worker, pos, original);
        var capture = captured.get(3, TimeUnit.SECONDS);
        original.putInt("test", 9);
        capture.payload()[0] = 0;
        var barrier = FoodSaveAdmissionBridge.interceptBarrier(worker, true);
        assertFalse(saved.isDone()); assertFalse(barrier.isDone());
        assertEquals(0, worker.actual.size()); assertEquals(0, worker.syncs.get());
        assertThrows(UnsupportedOperationException.class, () -> saved.complete(null));
        assertThrows(IOException.class, () -> FoodSaveAdmissionBridge.beforeNativeClose(worker));
        permit.complete(OrderedSaveAdmission.Permit.forForced(capture, 1));
        done(saved); done(barrier);
        assertEquals(1, worker.actual.getFirst().getInt("test")); assertEquals(1, worker.syncs.get());
        FoodSaveAdmissionBridge.beforeNativeClose(worker); FoodSaveAdmissionBridge.afterNativeClose(worker);
        session.releaseAfterNativeClose();
        assertTrue(session.status().released());
    }

    @Test void nullAndEmptyEntityChunkRequireDistinctAuthorizationsAndActualDelegate() throws Exception {
        FakeWorker worker = worker("entities");
        var captures = new CopyOnWriteArrayList<OrderedSaveAdmission.Capture>();
        var permits = new CopyOnWriteArrayList<CompletableFuture<OrderedSaveAdmission.Permit>>();
        var session = FoodSaveAdmissionBridge.open(owner, root, capture -> {
            var result = new CompletableFuture<OrderedSaveAdmission.Permit>();
            permits.add(result); captures.add(capture); return result;
        });
        NbtCompound empty = snapshot(2); empty.put("Entities", new NbtList());
        var emptySave = FoodSaveAdmissionBridge.interceptSet(worker, pos, empty);
        awaitCount(captures, 1);
        assertEquals(OrderedSaveAdmission.Kind.EMPTY_ENTITY_CHUNK, captures.getFirst().kind());
        assertFalse(emptySave.isDone()); assertEquals(0, worker.actual.size());
        permits.getFirst().complete(OrderedSaveAdmission.Permit.forForced(captures.getFirst(), 1)); done(emptySave);
        var deletion = FoodSaveAdmissionBridge.interceptSet(worker, pos, null);
        awaitCount(captures, 2);
        assertEquals(OrderedSaveAdmission.Kind.DELETION, captures.get(1).kind());
        assertEquals(0, captures.get(1).payload().length); assertEquals(0, worker.deletes.get());
        permits.get(1).complete(OrderedSaveAdmission.Permit.forForced(captures.get(1), 2)); done(deletion);
        assertEquals(1, worker.deletes.get()); assertEquals(1, worker.actual.size());
        assertNotNull(session);
    }

    @Test void malformedOrOversizedCaptureCannotBeForgottenByLaterNativeSync() {
        FakeWorker worker = worker("entities");
        var session = FoodSaveAdmissionBridge.open(owner, root, capture -> {
            fail("invalid NBT must not reach authorizer"); return null;
        });
        assertThrows(Exception.class, () -> done(FoodSaveAdmissionBridge.interceptSet(worker, pos, snapshot(1))));
        assertNotNull(session.status().firstFault());
        assertThrows(Exception.class, () -> done(FoodSaveAdmissionBridge.interceptBarrier(worker, true)));
        assertEquals(0, worker.syncs.get());
        assertThrows(IOException.class, () -> FoodSaveAdmissionBridge.beforeNativeClose(worker));
        NbtCompound big = snapshot(1); big.putByteArray("big", new byte[FoodSaveAdmissionBridge.MAX_SNAPSHOT_BYTES]);
        assertThrows(IOException.class, () -> FoodSaveAdmissionBridge.encode(big));
    }

    @Test void scopedBypassNeverDisablesAnotherWorkerOrDifferentMethod() throws Exception {
        FakeWorker first = worker("region"), other = worker("entities");
        var session = FoodSaveAdmissionBridge.open(owner, root, capture -> new CompletableFuture<>());
        FoodSaveAdmissionBridge.bypass(first, FoodSaveAdmissionBridge.Operation.WRITE, () -> {
            assertNull(FoodSaveAdmissionBridge.interceptSet(first, pos, snapshot(1)));
            assertNotNull(FoodSaveAdmissionBridge.interceptSet(other, pos, null));
            assertNotNull(FoodSaveAdmissionBridge.interceptBarrier(first, true));
            return null;
        });
        assertNotNull(FoodSaveAdmissionBridge.interceptSet(first, pos, snapshot(1)));
        assertFalse(session.status().workers().isEmpty());
    }

    @Test void replacingSamePathDoesNotReuseOldGenerationOrFallThroughUnprotected() {
        FakeWorker first = worker("region");
        var session = FoodSaveAdmissionBridge.open(owner, root, capture -> new CompletableFuture<>());
        FakeWorker replacement = worker("region");
        assertNotNull(session.status().firstFault());
        var rejected = FoodSaveAdmissionBridge.interceptSet(replacement, pos, snapshot(1));
        assertNotNull(rejected); assertTrue(rejected.isCompletedExceptionally());
        assertThrows(IOException.class, () -> FoodSaveAdmissionBridge.beforeNativeClose(replacement));
        assertNotNull(FoodSaveAdmissionBridge.interceptBarrier(first, true));
    }

    @Test void nativeWriteMustCompleteBeforeCloseCutoffAndFinalVanillaSavesRemainAdmitted() throws Exception {
        FakeWorker worker = worker("region"); worker.write = new CompletableFuture<>();
        var session = FoodSaveAdmissionBridge.open(owner, root, capture ->
                CompletableFuture.completedFuture(OrderedSaveAdmission.Permit.forForced(capture, 1)));
        var finalSave = FoodSaveAdmissionBridge.interceptSet(worker, pos, snapshot(1));
        assertThrows(IOException.class, () -> FoodSaveAdmissionBridge.beforeNativeClose(worker));
        worker.write.complete(null); done(finalSave);
        done(FoodSaveAdmissionBridge.interceptSet(worker, pos, snapshot(2)));
        done(FoodSaveAdmissionBridge.interceptBarrier(worker, true));
        FoodSaveAdmissionBridge.beforeNativeClose(worker);
        assertTrue(FoodSaveAdmissionBridge.interceptSet(worker, pos, snapshot(3)).isCompletedExceptionally());
        FoodSaveAdmissionBridge.afterNativeClose(worker); session.releaseAfterNativeClose();
        assertEquals(2, worker.actual.size());
    }

    /** Simulates woven HEAD/RETURN ordering, not Minecraft sync/force evidence. */
    private static final class ObservationHarness {
        final ThreadLocal<Integer> frame=new ThreadLocal<>();
        final AtomicInteger started=new AtomicInteger(),finished=new AtomicInteger();
        void head(Object worker,FoodSaveAdmissionBridge.Operation operation){
            if(!FoodSaveAdmissionBridge.shouldObserveNative(worker,operation))return;
            assertNull(frame.get());frame.set(started.incrementAndGet());
        }
        void returned(Object worker,FoodSaveAdmissionBridge.Operation operation){
            if(!FoodSaveAdmissionBridge.shouldObserveNative(worker,operation))return;
            assertNotNull(frame.get());frame.remove();finished.incrementAndGet();
        }
    }
    @Test void nativeObservationIsScopedToRealDelegateWorkerAndMethodAndCancelledOuterCannotStealFrame() {
        var first=worker("region");var other=worker("entities");
        assertTrue(FoodSaveAdmissionBridge.shouldObserveNative(first,FoodSaveAdmissionBridge.Operation.WRITE));
        var session=FoodSaveAdmissionBridge.open(owner,root,capture->new CompletableFuture<>());
        var harness=new ObservationHarness();
        for(var operation:FoodSaveAdmissionBridge.Operation.values()){
            assertFalse(FoodSaveAdmissionBridge.shouldObserveNative(first,operation));
            harness.head(first,operation);assertNull(harness.frame.get());
            FoodSaveAdmissionBridge.bypass(first,operation,()->{
                assertTrue(FoodSaveAdmissionBridge.shouldObserveNative(first,operation));
                assertFalse(FoodSaveAdmissionBridge.shouldObserveNative(other,operation));
                var different=operation==FoodSaveAdmissionBridge.Operation.WRITE?FoodSaveAdmissionBridge.Operation.BARRIER:FoodSaveAdmissionBridge.Operation.WRITE;
                assertFalse(FoodSaveAdmissionBridge.shouldObserveNative(first,different));
                harness.head(first,operation);var ticket=harness.frame.get();
                harness.returned(other,operation);harness.returned(first,different);assertEquals(ticket,harness.frame.get());
                harness.returned(first,operation);return null;
            });
            harness.returned(first,operation);assertNull(harness.frame.get());
            // Synthetic cancelled RETURN must preserve even a surrounding native frame.
            harness.frame.set(99);harness.returned(first,operation);assertEquals(99,harness.frame.get());harness.frame.remove();
        }
        assertEquals(2,harness.started.get());assertEquals(2,harness.finished.get());assertNull(session.status().firstFault());
    }
    @Test void asynchronousInnerObservationHasOneTicketAndOuterReturnLeavesBothThreadContextsAlone() throws Exception {
        var worker=worker("region");var session=FoodSaveAdmissionBridge.open(owner,root,capture->new CompletableFuture<>());
        var harness=new ObservationHarness();var entered=new CompletableFuture<Void>();var released=new CompletableFuture<Void>();
        harness.head(worker,FoodSaveAdmissionBridge.Operation.BARRIER);
        var inner=CompletableFuture.runAsync(()->FoodSaveAdmissionBridge.bypass(worker,FoodSaveAdmissionBridge.Operation.BARRIER,()->{
            harness.head(worker,FoodSaveAdmissionBridge.Operation.BARRIER);entered.complete(null);released.join();
            assertEquals(1,harness.frame.get());harness.returned(worker,FoodSaveAdmissionBridge.Operation.BARRIER);return null;
        }));
        try {
            done(entered);harness.frame.set(99);harness.returned(worker,FoodSaveAdmissionBridge.Operation.BARRIER);
            assertEquals(99,harness.frame.get());harness.frame.remove();assertEquals(1,harness.started.get());assertEquals(0,harness.finished.get());
        } finally {released.complete(null);}
        done(inner);assertEquals(1,harness.finished.get());assertNull(session.status().firstFault());
    }
    @Test void freezeAtCaptureKeepsOriginalScopeAndSimulatedPermitUntilActualDelegateFutureCompletes() throws Exception {
        var worker=worker("region");worker.write=new CompletableFuture<>();
        var liveScope=new AtomicInteger(41);var freezes=new AtomicInteger();var authorizationReady=new CompletableFuture<Void>();
        var scopes=new CopyOnWriteArrayList<Integer>();var captures=new CopyOnWriteArrayList<OrderedSaveAdmission.Capture>();
        var fixturePermits=new CopyOnWriteArrayList<OrderedSaveAdmission.Permit>();
        var authorizer=new FoodSaveAdmissionBridge.Authorizer(){
            @Override public java.util.concurrent.CompletionStage<OrderedSaveAdmission.Permit> authorize(OrderedSaveAdmission.Capture capture){
                throw new AssertionError("live authorizer must not run after capture");
            }
            @Override public FoodSaveAdmissionBridge.Authorizer freeze(){
                int capturedScope=liveScope.get();freezes.incrementAndGet();
                return capture->authorizationReady.thenApply(unused->{
                    // Fixture waterline only: this test performs no MC write, force or sync.
                    var permit=OrderedSaveAdmission.Permit.forForced(capture,capturedScope);
                    scopes.add(capturedScope);captures.add(capture);fixturePermits.add(permit);return permit;
                });
            }
        };
        var session=FoodSaveAdmissionBridge.open(owner,root,authorizer);var original=snapshot(1);
        var first=FoodSaveAdmissionBridge.interceptSet(worker,pos,original);liveScope.set(42);
        var second=FoodSaveAdmissionBridge.interceptSet(worker,pos,snapshot(2));liveScope.set(999);original.putInt("test",9);
        var barrier=FoodSaveAdmissionBridge.interceptBarrier(worker,true);assertEquals(2,freezes.get());
        assertFalse(first.isDone());assertFalse(second.isDone());assertEquals(0,worker.actual.size());
        authorizationReady.complete(null);awaitCount(worker.actual,1);
        assertEquals(1,worker.actual.getFirst().getInt("test"));assertFalse(first.isDone());assertFalse(barrier.isDone());assertEquals(0,worker.syncs.get());
        worker.write.complete(null);done(first);done(second);done(barrier);
        assertEquals(List.of(41,42),scopes);assertEquals(2,worker.actual.get(1).getInt("test"));
        for(int i=0;i<2;i++){
            assertEquals(captures.get(i).digest(),fixturePermits.get(i).digest());
            assertEquals(captures.get(i).sequence(),fixturePermits.get(i).sequence());
            assertEquals(scopes.get(i).longValue(),fixturePermits.get(i).forcedJournalSequence());
        }
        assertEquals(1,worker.syncs.get());assertNull(session.status().firstFault());
    }
    @Test void witnessHasOnePendingSyncAcrossAdmissionWaitAndDelegateCompletionWithoutManufacturingProof() throws Exception {
        var worker=worker("region");worker.write=new CompletableFuture<>();worker.sync=new CompletableFuture<>();
        var captures=new CopyOnWriteArrayList<OrderedSaveAdmission.Capture>();var permit=new CompletableFuture<OrderedSaveAdmission.Permit>();
        var admission=FoodSaveAdmissionBridge.open(owner,root,capture->{captures.add(capture);return permit;});
        FoodEndpointSaveWitness.register(worker,new Object(),new StorageKey("test",World.OVERWORLD,"region"),root.resolve("region"));
        try(var witness=FoodEndpointSaveWitness.open(owner,root,candidate->{throw new AssertionError("no actual write/force/sync witnesses in fixture");})){
            var save=FoodSaveAdmissionBridge.interceptSet(worker,pos,snapshot(1));awaitCount(captures,1);
            assertEquals(1,witness.requestSync());assertEquals(0,witness.requestSync());assertEquals(0,worker.syncs.get());
            permit.complete(OrderedSaveAdmission.Permit.forForced(captures.getFirst(),1));awaitCount(worker.actual,1);
            assertEquals(0,witness.requestSync());worker.write.complete(null);done(save);
            long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(3);while(worker.syncs.get()<1&&System.nanoTime()<deadline)Thread.sleep(1);
            assertEquals(1,worker.syncs.get());assertEquals(0,witness.requestSync());assertEquals(0,witness.status().syncs());
            worker.sync.complete(null);
            // The outer admission future also has to finish before the reserved request is retired.
            deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(3);int next=0;
            while(next==0&&System.nanoTime()<deadline){next=witness.requestSync();if(next==0)Thread.sleep(1);}
            assertEquals(1,next);assertEquals(0,witness.status().syncs());assertTrue(witness.drain(1).isEmpty());
            assertNull(admission.status().firstFault());
        }
    }

    @Test void failedActualSyncBlocksFurtherRequestsAndProducesNoWitness() throws Exception {
        var worker=worker("region");worker.sync=new CompletableFuture<>();
        var admission=FoodSaveAdmissionBridge.open(owner,root,capture->
                CompletableFuture.completedFuture(OrderedSaveAdmission.Permit.forForced(capture,1)));
        FoodEndpointSaveWitness.register(worker,new Object(),new StorageKey("test",World.OVERWORLD,"region"),root.resolve("region"));
        try(var witness=FoodEndpointSaveWitness.open(owner,root,candidate->{throw new AssertionError("failed delegate is not save proof");})){
            assertEquals(1,witness.requestSync());
            long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(3);
            while(worker.syncs.get()<1&&System.nanoTime()<deadline)Thread.sleep(1);
            assertEquals(1,worker.syncs.get());assertEquals(0,witness.requestSync());
            worker.sync.completeExceptionally(new IOException("fixture native sync failure"));
            deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(3);
            while(!witness.status().blocked()&&System.nanoTime()<deadline)Thread.sleep(1);
            assertTrue(witness.status().blocked());assertEquals("SYNC_REQUEST_FAILED",witness.status().lastResult());
            assertEquals(1,witness.status().failures());assertEquals(0,witness.requestSync());
            assertEquals(0,witness.status().syncs());assertTrue(witness.drain(1).isEmpty());
            assertTrue(admission.status().workers().getFirst().admission().ownerPoisoned());
        }
    }

    private static void awaitCount(List<?> list, int size) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        while (list.size() < size && System.nanoTime() < deadline) Thread.sleep(1);
        assertEquals(size, list.size());
    }
    @Test void unrelatedBulkWritesUseNativePathWhileFinancialCaptureStillHoldsBarrier() throws Exception {
        var worker=worker("region");var captured=new CompletableFuture<OrderedSaveAdmission.Capture>();
        var permit=new CompletableFuture<OrderedSaveAdmission.Permit>();
        var session=FoodSaveAdmissionBridge.open(owner,root,new FoodSaveAdmissionBridge.Authorizer(){
            @Override public java.util.concurrent.CompletionStage<OrderedSaveAdmission.Permit> authorize(OrderedSaveAdmission.Capture capture){captured.complete(capture);return permit;}
            @Override public boolean requiresAdmission(String dimension,String type,int x,int z,NbtCompound nbt){return nbt==null||nbt.getBoolean("financial");}
        });
        for(int i=0;i<128;i++)done(FoodSaveAdmissionBridge.interceptSet(worker,new ChunkPos(i,99),snapshot(i)));
        assertEquals(0,session.status().workers().getFirst().admission().retainedCaptures());
        var financial=snapshot(1);financial.putBoolean("financial",true);
        var saved=FoodSaveAdmissionBridge.interceptSet(worker,pos,financial);var capture=captured.get(3,TimeUnit.SECONDS);
        var barrier=FoodSaveAdmissionBridge.interceptBarrier(worker,true);
        assertFalse(saved.isDone());assertFalse(barrier.isDone());assertEquals(0,worker.syncs.get());
        permit.complete(OrderedSaveAdmission.Permit.forForced(capture,1));done(saved);done(barrier);
        assertEquals(129,worker.actual.size());assertEquals(1,worker.syncs.get());assertNull(session.status().firstFault());
    }
    private FoodSaveAdmissionBridge.Authorizer passthroughAuthorizer(){return new FoodSaveAdmissionBridge.Authorizer(){
        @Override public java.util.concurrent.CompletionStage<OrderedSaveAdmission.Permit> authorize(OrderedSaveAdmission.Capture capture){return CompletableFuture.completedFuture(OrderedSaveAdmission.Permit.forForced(capture,1));}
        @Override public boolean requiresAdmission(String dimension,String type,int x,int z,NbtCompound nbt){return nbt!=null&&nbt.getBoolean("financial");}
    };}
    private static void awaitSyncs(FakeWorker worker,int count)throws Exception{
        long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(3);while(worker.syncs.get()<count&&System.nanoTime()<deadline)Thread.sleep(1);
        assertEquals(count,worker.syncs.get());
    }
    @Test void epochDrainsHeldFrozenPermitAndPassthroughThenSyncBeforeImmutableSuccessors()throws Exception{
        var worker=worker("region");var oldWrite=new CompletableFuture<Void>();worker.write=oldWrite;worker.sync=new CompletableFuture<>();
        var oldPermit=new CompletableFuture<OrderedSaveAdmission.Permit>();var oldCapture=new CompletableFuture<OrderedSaveAdmission.Capture>();var count=new AtomicInteger();
        var session=FoodSaveAdmissionBridge.open(owner,root,new FoodSaveAdmissionBridge.Authorizer(){
            @Override public java.util.concurrent.CompletionStage<OrderedSaveAdmission.Permit> authorize(OrderedSaveAdmission.Capture c){
                if(count.incrementAndGet()==1){oldCapture.complete(c);return oldPermit;}return CompletableFuture.completedFuture(OrderedSaveAdmission.Permit.forForced(c,2));}
            @Override public boolean requiresAdmission(String d,String t,int x,int z,NbtCompound n){return n!=null&&n.getBoolean("financial");}
        });
        var nativeOld=FoodSaveAdmissionBridge.interceptSet(worker,pos,snapshot(1));assertEquals(1,worker.actual.size());
        var financial=snapshot(2);financial.putBoolean("financial",true);
        var guardedOld=FoodSaveAdmissionBridge.interceptSet(worker,new ChunkPos(4,5),financial);var capture=oldCapture.get(3,TimeUnit.SECONDS);
        var fence=session.fenceEpoch("minecraft:overworld","region");
        var next=snapshot(3);var nativeNext=FoodSaveAdmissionBridge.interceptSet(worker,pos,next);next.putInt("test",99);
        var guardedNextNbt=snapshot(4);guardedNextNbt.putBoolean("financial",true);
        var guardedNext=FoodSaveAdmissionBridge.interceptSet(worker,new ChunkPos(4,5),guardedNextNbt);guardedNextNbt.putInt("test",100);
        assertFalse(fence.toCompletableFuture().isDone());assertFalse(nativeNext.isDone());assertEquals(0,worker.syncs.get());
        oldPermit.complete(OrderedSaveAdmission.Permit.forForced(capture,1));awaitCount(worker.actual,2);
        assertEquals(2,worker.actual.get(1).getInt("test"));assertFalse(fence.toCompletableFuture().isDone());
        worker.write=CompletableFuture.completedFuture(null);oldWrite.complete(null);done(nativeOld);done(guardedOld);awaitSyncs(worker,1);
        assertEquals(2,worker.actual.size());assertFalse(nativeNext.isDone());assertFalse(guardedNext.isDone());
        worker.sync.complete(null);var evidence=fence.toCompletableFuture().get(3,TimeUnit.SECONDS);done(nativeNext);done(guardedNext);
        assertEquals(session.status().session(),evidence.session());assertEquals(session.status().workers().getFirst().generation(),evidence.workerGeneration());
        assertEquals("minecraft:overworld",evidence.dimension());assertEquals("region",evidence.storageType());assertEquals(1,evidence.epoch());assertEquals(2,evidence.submissionSequence());
        assertEquals(List.of(3,4),worker.actual.subList(2,4).stream().map(n->n.getInt("test")).sorted().toList());
        assertFalse(session.status().preparingClose());assertFalse(session.status().workers().getFirst().captureCutOff());
        done(FoodSaveAdmissionBridge.interceptSet(worker,pos,snapshot(5)));assertNull(session.status().firstFault());
    }
    @Test void successiveEpochsHaveIndependentCutoffsAndCannotWaitOnTheirOwnSuccessors()throws Exception{
        var worker=worker("region");worker.sync=new CompletableFuture<>();var session=FoodSaveAdmissionBridge.open(owner,root,passthroughAuthorizer());
        var one=session.fenceEpoch("minecraft:overworld","region");awaitSyncs(worker,1);
        var a=FoodSaveAdmissionBridge.interceptSet(worker,pos,snapshot(1));
        var two=session.fenceEpoch("minecraft:overworld","region");var b=FoodSaveAdmissionBridge.interceptSet(worker,pos,snapshot(2));
        assertEquals(0,worker.actual.size());assertFalse(two.toCompletableFuture().isDone());
        worker.sync.complete(null);assertEquals(1,one.toCompletableFuture().get(3,TimeUnit.SECONDS).epoch());done(a);
        var evidence=two.toCompletableFuture().get(3,TimeUnit.SECONDS);assertEquals(2,evidence.epoch());assertEquals(1,evidence.submissionSequence());done(b);
        assertEquals(List.of(1,2),worker.actual.stream().map(n->n.getInt("test")).toList());assertEquals(2,worker.syncs.get());
        assertThrows(UnsupportedOperationException.class,()->((CompletableFuture<FoodSaveAdmissionBridge.EpochFence>)two).complete(evidence));
        done(FoodSaveAdmissionBridge.interceptBarrier(worker,true));FoodSaveAdmissionBridge.beforeNativeClose(worker);
        FoodSaveAdmissionBridge.afterNativeClose(worker);session.releaseAfterNativeClose();assertTrue(session.status().released());
    }
    @Test void epochIsScopedToOneNativeWorkerAndImmediateBulkHasNoNewEncodingLimit()throws Exception{
        var worker=worker("region");var other=worker("entities");worker.sync=new CompletableFuture<>();var session=FoodSaveAdmissionBridge.open(owner,root,passthroughAuthorizer());
        var big=snapshot(1);big.putByteArray("large-native",new byte[FoodSaveAdmissionBridge.MAX_SNAPSHOT_BYTES]);
        done(FoodSaveAdmissionBridge.interceptSet(worker,pos,big));assertEquals(1,worker.actual.size());
        var fence=session.fenceEpoch("minecraft:overworld","region");awaitSyncs(worker,1);
        done(FoodSaveAdmissionBridge.interceptSet(other,pos,snapshot(7)));assertEquals(1,other.actual.size());assertEquals(0,other.syncs.get());
        assertFalse(fence.toCompletableFuture().isDone());worker.sync.complete(null);fence.toCompletableFuture().get(3,TimeUnit.SECONDS);
        assertNull(session.status().firstFault());
    }
    @Test void failedPassthroughOrEpochSyncCannotBeWashedAwayAndSuccessorsNeverReachNativeWriter()throws Exception{
        var worker=worker("region");worker.write=new CompletableFuture<>();var session=FoodSaveAdmissionBridge.open(owner,root,passthroughAuthorizer());
        var old=FoodSaveAdmissionBridge.interceptSet(worker,pos,snapshot(1));var fence=session.fenceEpoch("minecraft:overworld","region");
        var next=FoodSaveAdmissionBridge.interceptSet(worker,pos,snapshot(2));worker.write.completeExceptionally(new IOException("fixture"));
        assertThrows(Exception.class,()->done(old));assertThrows(Exception.class,()->fence.toCompletableFuture().get(3,TimeUnit.SECONDS));assertThrows(Exception.class,()->done(next));
        assertEquals(1,worker.actual.size());assertEquals(0,worker.syncs.get());assertNotNull(session.status().firstFault());
        assertThrows(Exception.class,()->done(FoodSaveAdmissionBridge.interceptBarrier(worker,true)));assertThrows(IOException.class,()->FoodSaveAdmissionBridge.beforeNativeClose(worker));
    }
    @Test void epochSyncFailureAndDeferredCapacityStayFailClosed()throws Exception{
        var worker=worker("region");worker.sync=new CompletableFuture<>();var session=FoodSaveAdmissionBridge.open(owner,root,passthroughAuthorizer());
        var fence=session.fenceEpoch("minecraft:overworld","region");awaitSyncs(worker,1);
        var next=FoodSaveAdmissionBridge.interceptSet(worker,pos,snapshot(2));worker.sync.completeExceptionally(new IOException("fixture"));
        assertThrows(Exception.class,()->fence.toCompletableFuture().get(3,TimeUnit.SECONDS));assertThrows(Exception.class,()->done(next));
        assertEquals(0,worker.actual.size());assertNotNull(session.status().firstFault());
        assertThrows(Exception.class,()->session.fenceEpoch("minecraft:overworld","region").toCompletableFuture().get(3,TimeUnit.SECONDS));
    }
    @Test void deferredPassthroughCapacityNeverDiscardsOldObligationsOrOpensTheFence()throws Exception{
        var worker=worker("region");worker.sync=new CompletableFuture<>();var session=FoodSaveAdmissionBridge.open(owner,root,passthroughAuthorizer());
        var fence=session.fenceEpoch("minecraft:overworld","region");awaitSyncs(worker,1);
        var pending=new java.util.ArrayList<CompletableFuture<Void>>();
        for(int n=0;n<FoodSaveAdmissionBridge.MAX_CAPTURES;n++)pending.add(FoodSaveAdmissionBridge.interceptSet(worker,new ChunkPos(n,10),snapshot(n)));
        var excess=FoodSaveAdmissionBridge.interceptSet(worker,new ChunkPos(99,10),snapshot(99));assertTrue(excess.isCompletedExceptionally());
        assertEquals("EPOCH_CAPTURE_CAPACITY",session.status().firstFault().token());worker.sync.complete(null);
        assertThrows(Exception.class,()->fence.toCompletableFuture().get(3,TimeUnit.SECONDS));for(var p:pending)assertThrows(Exception.class,()->done(p));
        assertEquals(0,worker.actual.size());assertThrows(IOException.class,()->FoodSaveAdmissionBridge.beforeNativeClose(worker));
    }
    @Test void epochAndVanillaNativeBarriersNeverOverlapAndFailedTailDoesNotStartAnotherSync()throws Exception{
        var worker=worker("region");var firstSync=new CompletableFuture<Void>();worker.sync=firstSync;
        var session=FoodSaveAdmissionBridge.open(owner,root,passthroughAuthorizer());
        var vanilla=FoodSaveAdmissionBridge.interceptBarrier(worker,true);awaitSyncs(worker,1);
        var fence=session.fenceEpoch("minecraft:overworld","region");var post=FoodSaveAdmissionBridge.interceptSet(worker,pos,snapshot(1));
        assertEquals(1,worker.syncs.get());assertEquals(1,worker.activeSyncs.get());assertEquals(0,worker.actual.size());
        var secondSync=new CompletableFuture<Void>();worker.sync=secondSync;firstSync.complete(null);done(vanilla);awaitSyncs(worker,2);
        assertEquals(1,worker.maximumActiveSyncs.get());assertFalse(fence.toCompletableFuture().isDone());assertFalse(post.isDone());
        secondSync.completeExceptionally(new IOException("fixture native second sync failure"));
        assertThrows(Exception.class,()->fence.toCompletableFuture().get(3,TimeUnit.SECONDS));assertThrows(Exception.class,()->done(post));
        worker.sync=CompletableFuture.completedFuture(null);
        assertThrows(Exception.class,()->done(FoodSaveAdmissionBridge.interceptBarrier(worker,true)));
        assertEquals(2,worker.syncs.get());assertEquals(0,worker.activeSyncs.get());assertEquals(0,worker.actual.size());assertNotNull(session.status().firstFault());
    }
    @Test void chunkFenceCopiesOnlyItsSuccessorsWhileOverSixHundredOtherChunksWriteNatively()throws Exception{
        var worker=worker("region");worker.sync=new CompletableFuture<>();
        var session=FoodSaveAdmissionBridge.open(owner,root,passthroughAuthorizer());
        var fence=session.fenceEpoch("minecraft:overworld","region",pos.x,pos.z);awaitSyncs(worker,1);
        var target=snapshot(3);var successor=FoodSaveAdmissionBridge.interceptSet(worker,pos,target);target.putInt("test",99);
        var ordinary=snapshot(7);ordinary.putByteArray("native-unencoded",new byte[FoodSaveAdmissionBridge.MAX_SNAPSHOT_BYTES]);
        for(int n=0;n<601;n++)done(FoodSaveAdmissionBridge.interceptSet(worker,new ChunkPos(100+n,50),ordinary));
        assertEquals(601,worker.actual.size());assertTrue(worker.actual.stream().allMatch(n->n==ordinary));
        assertFalse(successor.isDone());assertFalse(fence.toCompletableFuture().isDone());assertNull(session.status().firstFault());
        worker.sync.complete(null);var fact=fence.toCompletableFuture().get(3,TimeUnit.SECONDS);done(successor);
        assertEquals(Integer.valueOf(pos.x),fact.chunkX());assertEquals(Integer.valueOf(pos.z),fact.chunkZ());
        assertEquals(3,worker.actual.get(601).getInt("test"));assertEquals(0,fact.submissionSequence());
        done(FoodSaveAdmissionBridge.interceptBarrier(worker,true));assertNull(session.status().firstFault());
    }
    @Test void successiveChunkFencesKeepNewDependencyAndOrderBothGuardedAndNativeSuccessors()throws Exception{
        var worker=worker("region");var firstSync=new CompletableFuture<Void>();worker.sync=firstSync;
        var session=FoodSaveAdmissionBridge.open(owner,root,passthroughAuthorizer());
        var one=session.fenceEpoch("minecraft:overworld","region",pos.x,pos.z);awaitSyncs(worker,1);
        var a=FoodSaveAdmissionBridge.interceptSet(worker,pos,snapshot(1));
        var two=session.fenceEpoch("minecraft:overworld","region",pos.x,pos.z);
        var secondSync=new CompletableFuture<Void>();worker.sync=secondSync;firstSync.complete(null);
        var firstFact=one.toCompletableFuture().get(3,TimeUnit.SECONDS);done(a);awaitSyncs(worker,2);
        // Completion of the old fence must not remove the newer dependency for this chunk.
        var bNbt=snapshot(2);var b=FoodSaveAdmissionBridge.interceptSet(worker,pos,bNbt);bNbt.putInt("test",88);
        var cNbt=snapshot(3);cNbt.putBoolean("financial",true);
        var c=FoodSaveAdmissionBridge.interceptSet(worker,pos,cNbt);cNbt.putInt("test",99);
        assertEquals(1,worker.actual.size());assertFalse(b.isDone());assertFalse(c.isDone());assertFalse(two.toCompletableFuture().isDone());
        secondSync.complete(null);var secondFact=two.toCompletableFuture().get(3,TimeUnit.SECONDS);done(b);done(c);
        assertEquals(List.of(1,2,3),worker.actual.stream().map(n->n.getInt("test")).toList());
        assertEquals(firstFact.epoch()+1,secondFact.epoch());assertEquals(1,secondFact.submissionSequence());
        assertEquals(firstFact.chunkX(),secondFact.chunkX());assertEquals(firstFact.chunkZ(),secondFact.chunkZ());
        assertEquals(1,worker.maximumActiveSyncs.get());assertNull(session.status().firstFault());
    }
    @Test void chunkFenceDrainsEarlierOtherChunkWritesButDoesNotHoldLaterOtherChunkWrites()throws Exception{
        var worker=worker("region");var oldWrite=new CompletableFuture<Void>();worker.write=oldWrite;worker.sync=new CompletableFuture<>();
        var session=FoodSaveAdmissionBridge.open(owner,root,passthroughAuthorizer());
        var old=FoodSaveAdmissionBridge.interceptSet(worker,new ChunkPos(90,90),snapshot(1));
        var fence=session.fenceEpoch("minecraft:overworld","region",pos.x,pos.z);
        worker.write=CompletableFuture.completedFuture(null);
        done(FoodSaveAdmissionBridge.interceptSet(worker,new ChunkPos(91,90),snapshot(2)));
        var target=FoodSaveAdmissionBridge.interceptSet(worker,pos,snapshot(3));
        assertEquals(2,worker.actual.size());assertEquals(0,worker.syncs.get());assertFalse(target.isDone());
        oldWrite.complete(null);done(old);awaitSyncs(worker,1);
        assertFalse(fence.toCompletableFuture().isDone());assertFalse(target.isDone());
        worker.sync.complete(null);var fact=fence.toCompletableFuture().get(3,TimeUnit.SECONDS);done(target);
        assertEquals(1,fact.submissionSequence());assertEquals(List.of(1,2,3),worker.actual.stream().map(n->n.getInt("test")).toList());
        assertNull(session.status().firstFault());
    }
    @Test void wholeWorkerFenceIncludesIdleEarlierChunkFenceAndThenBlocksOtherChunks()throws Exception{
        var worker=worker("region");var firstSync=new CompletableFuture<Void>();worker.sync=firstSync;
        var session=FoodSaveAdmissionBridge.open(owner,root,passthroughAuthorizer());
        var specific=session.fenceEpoch("minecraft:overworld","region",pos.x,pos.z);awaitSyncs(worker,1);
        // There are no target post-writes: only the pending chunk dependency proves the cutoff.
        var global=session.fenceEpoch("minecraft:overworld","region");
        var post=FoodSaveAdmissionBridge.interceptSet(worker,new ChunkPos(100,100),snapshot(4));
        assertFalse(global.toCompletableFuture().isDone());assertFalse(post.isDone());assertEquals(0,worker.actual.size());
        var secondSync=new CompletableFuture<Void>();worker.sync=secondSync;firstSync.complete(null);
        specific.toCompletableFuture().get(3,TimeUnit.SECONDS);awaitSyncs(worker,2);
        assertFalse(global.toCompletableFuture().isDone());assertFalse(post.isDone());assertEquals(1,worker.maximumActiveSyncs.get());
        secondSync.complete(null);var fact=global.toCompletableFuture().get(3,TimeUnit.SECONDS);done(post);
        assertNull(fact.chunkX());assertNull(fact.chunkZ());assertEquals(2,fact.epoch());assertEquals(0,fact.submissionSequence());
        assertEquals(4,worker.actual.getFirst().getInt("test"));assertNull(session.status().firstFault());
    }
    @Test void vanillaBarrierIncludesIdleChunkFenceWithoutAdmittingItsOwnPostWrites()throws Exception{
        var worker=worker("region");var firstSync=new CompletableFuture<Void>();worker.sync=firstSync;
        var session=FoodSaveAdmissionBridge.open(owner,root,passthroughAuthorizer());
        var specific=session.fenceEpoch("minecraft:overworld","region",pos.x,pos.z);awaitSyncs(worker,1);
        var vanilla=FoodSaveAdmissionBridge.interceptBarrier(worker,true);
        var secondSync=new CompletableFuture<Void>();worker.sync=secondSync;firstSync.complete(null);
        specific.toCompletableFuture().get(3,TimeUnit.SECONDS);awaitSyncs(worker,2);
        assertFalse(vanilla.isDone());assertEquals(1,worker.maximumActiveSyncs.get());
        secondSync.complete(null);done(vanilla);assertNull(session.status().firstFault());
        FoodSaveAdmissionBridge.beforeNativeClose(worker);FoodSaveAdmissionBridge.afterNativeClose(worker);session.releaseAfterNativeClose();
        assertTrue(session.status().released());
    }
    @Test void ordinarySpawnBatchOverFiveHundredNativeWritesDrainsWithoutEncodingOrPoisoning()throws Exception{
        var worker=worker("region");worker.write=new CompletableFuture<>();
        var session=FoodSaveAdmissionBridge.open(owner,root,passthroughAuthorizer());
        var ordinary=snapshot(7);ordinary.putByteArray("native-unencoded",new byte[FoodSaveAdmissionBridge.MAX_SNAPSHOT_BYTES]);
        var writes=new java.util.ArrayList<CompletableFuture<Void>>();
        for(int n=0;n<600;n++)writes.add(FoodSaveAdmissionBridge.interceptSet(worker,new ChunkPos(n%25,n/25),ordinary));
        assertEquals(600,worker.actual.size());assertTrue(writes.stream().noneMatch(CompletableFuture::isDone));
        // A native path may exceed the capture codec bound and keeps the original NBT:
        // only future references, not 600 large immutable copies, are retained here.
        assertTrue(worker.actual.stream().allMatch(n->n==ordinary));
        assertEquals(0,session.status().workers().getFirst().admission().retainedCaptures());
        assertNull(session.status().firstFault());var barrier=FoodSaveAdmissionBridge.interceptBarrier(worker,true);
        assertFalse(barrier.isDone());assertEquals(0,worker.syncs.get());
        assertThrows(IOException.class,()->FoodSaveAdmissionBridge.beforeNativeClose(worker));
        worker.write.complete(null);for(var write:writes)done(write);done(barrier);
        assertEquals(1,worker.syncs.get());assertNull(session.status().firstFault());
        FoodSaveAdmissionBridge.beforeNativeClose(worker);FoodSaveAdmissionBridge.afterNativeClose(worker);session.releaseAfterNativeClose();
        assertTrue(session.status().released());
    }
    private static FoodSaveAdmissionBridge.SaveHoldStatus awaitHeld(FoodSaveAdmissionBridge.Session session)throws Exception{
        long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(3);
        while(System.nanoTime()<deadline){var status=session.saveHoldStatus();if(status!=null&&status.held())return status;Thread.sleep(1);}
        throw new AssertionError("save did not reach hold");
    }
    private static String heldSnapshotSha(byte[] bytes)throws Exception{
        return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes));
    }
    private static void assertNoHeldSnapshot(FoodSaveAdmissionBridge.SaveHoldStatus status){
        assertNull(status.captureSequence());assertNull(status.kind());assertEquals(0,status.byteLength());
        assertNull(status.snapshotDigest());assertNull(status.bytes());assertFalse(status.held());
    }
    private void assertSaveHoldDrainsBeforeFenceAndImmutableSuccessor(String stage)throws Exception{
        var worker=worker("region");var rawNativeAck=new CompletableFuture<Void>();worker.write=rawNativeAck;
        var originalPermit=new CompletableFuture<OrderedSaveAdmission.Permit>();var captured=new CompletableFuture<OrderedSaveAdmission.Capture>();
        var calls=new AtomicInteger();
        var session=FoodSaveAdmissionBridge.open(owner,root,c->{
            if(calls.incrementAndGet()==1){captured.complete(c);return originalPermit;}
            return CompletableFuture.completedFuture(OrderedSaveAdmission.Permit.forForced(c,18));
        });
        var arm=session.armSaveHold("minecraft:overworld","region",pos.x,pos.z,stage);
        assertNull(arm.captureSequence());assertFalse(arm.held());assertFalse(session.resumeSaveHold());
        assertThrows(RuntimeException.class,()->session.armSaveHold("minecraft:overworld","region",pos.x,pos.z,stage));
        var old=FoodSaveAdmissionBridge.interceptSet(worker,pos,snapshot(1));var capture=captured.get(3,TimeUnit.SECONDS);
        assertFalse(session.saveHoldStatus().held());assertNull(session.saveHoldStatus().forcedJournalSequence());
        assertNoHeldSnapshot(session.saveHoldStatus());
        originalPermit.complete(OrderedSaveAdmission.Permit.forForced(capture,17));var held=awaitHeld(session);
        assertEquals(capture.sequence(),held.captureSequence().longValue());assertEquals(capture.digest(),held.digest());
        assertEquals(17,held.forcedJournalSequence().longValue());assertFalse(held.nativeStarted());assertFalse(held.nativeAck());
        assertEquals("SNAPSHOT",held.kind());assertEquals(capture.payload().length,held.byteLength());
        assertArrayEquals(capture.payload(),held.bytes());assertEquals(heldSnapshotSha(capture.payload()),held.snapshotDigest());
        assertThrows(UnsupportedOperationException.class,()->held.trace().clear());
        var fence=session.fenceEpoch("minecraft:overworld","region",pos.x,pos.z);
        var successorNbt=snapshot(2);var successor=FoodSaveAdmissionBridge.interceptSet(worker,pos,successorNbt);successorNbt.putInt("test",99);
        assertEquals(0,worker.actual.size());assertEquals(0,worker.syncs.get());assertFalse(old.isDone());assertFalse(successor.isDone());
        assertTrue(session.resumeSaveHold());assertFalse(session.resumeSaveHold());awaitCount(worker.actual,1);
        assertTrue(session.saveHoldStatus().nativeStarted());assertFalse(session.saveHoldStatus().nativeAck());
        assertFalse(fence.toCompletableFuture().isDone());assertFalse(successor.isDone());assertEquals(0,worker.syncs.get());
        worker.write=CompletableFuture.completedFuture(null);rawNativeAck.complete(null);done(old);
        fence.toCompletableFuture().get(3,TimeUnit.SECONDS);done(successor);
        var finished=session.saveHoldStatus();assertTrue(finished.resumed());assertTrue(finished.nativeAck());assertNull(finished.error());
        assertArrayEquals(capture.payload(),finished.bytes());assertEquals(held.snapshotDigest(),finished.snapshotDigest());
        assertEquals(List.of("ARMED","PERMIT_ACK","HELD","RESUMED","NATIVE_STARTED","NATIVE_ACK"),finished.trace().stream().map(FoodSaveAdmissionBridge.SaveHoldEvent::event).toList());
        assertEquals(List.of(1,2),worker.actual.stream().map(n->n.getInt("test")).toList());assertEquals(1,worker.syncs.get());
        assertNull(session.status().firstFault());done(FoodSaveAdmissionBridge.interceptBarrier(worker,true));
    }
    @Test void devPermitHoldUsesActualPermitAndWaitsForRealNativeAckBeforeFence()throws Exception{
        assertSaveHoldDrainsBeforeFenceAndImmutableSuccessor("permit");
    }
    @Test void devNativeHoldIsBeforeOriginalSubmitAndCannotCompleteItsOwnFence()throws Exception{
        assertSaveHoldDrainsBeforeFenceAndImmutableSuccessor("native");
    }
    @Test void devSaveHoldIsGuardOnlyScopedAndDoesNotCaptureAnUnrelatedNativeWrite()throws Exception{
        var worker=worker("region");var session=FoodSaveAdmissionBridge.open(owner,root,passthroughAuthorizer());
        session.armSaveHold("minecraft:overworld","region",pos.x,pos.z,"native");
        done(FoodSaveAdmissionBridge.interceptSet(worker,pos,snapshot(1)));
        var unrelated=snapshot(2);unrelated.putBoolean("financial",true);
        done(FoodSaveAdmissionBridge.interceptSet(worker,new ChunkPos(100,100),unrelated));
        assertNoHeldSnapshot(session.saveHoldStatus());
        var managed=snapshot(3);managed.putBoolean("financial",true);var saved=FoodSaveAdmissionBridge.interceptSet(worker,pos,managed);
        awaitHeld(session);assertEquals(2,worker.actual.size());assertTrue(session.resumeSaveHold());done(saved);
        assertEquals(3,worker.actual.size());assertTrue(session.saveHoldStatus().nativeAck());
        assertThrows(RuntimeException.class,()->session.armSaveHold("minecraft:overworld","region",pos.x,pos.z,"invented"));
    }
    @Test void devHeldEntitySnapshotIsActualImmutablePayloadAndSurvivesResumeAndSuccessor()throws Exception{
        var worker=worker("entities");var captured=new CopyOnWriteArrayList<OrderedSaveAdmission.Capture>();
        var session=FoodSaveAdmissionBridge.open(owner,root,c->{captured.add(c);return CompletableFuture.completedFuture(OrderedSaveAdmission.Permit.forForced(c,11));});
        session.armSaveHold("minecraft:overworld","entities",pos.x,pos.z,"native");
        var resident=new NbtCompound();resident.putString("id","minecraft:villager");resident.putUuid("UUID",java.util.UUID.randomUUID());resident.putFloat("Health",20);
        var list=new NbtList();list.add(resident);var original=snapshot(1);original.put("Entities",list);
        var saved=FoodSaveAdmissionBridge.interceptSet(worker,pos,original);var held=awaitHeld(session);var actual=captured.getFirst();
        var expected=actual.payload();assertArrayEquals(expected,held.bytes());assertEquals("SNAPSHOT",held.kind());
        assertEquals(expected.length,held.byteLength());assertEquals(heldSnapshotSha(expected),held.snapshotDigest());
        var admissionHash=java.security.MessageDigest.getInstance("SHA-256");admissionHash.update((byte)actual.kind().ordinal());
        assertEquals(java.util.HexFormat.of().formatHex(admissionHash.digest(expected)),held.digest());assertNotEquals(held.digest(),held.snapshotDigest());
        assertEquals(20,FoodSaveAdmissionBridge.decode(held.bytes()).getList("Entities",10).getCompound(0).getFloat("Health"));
        resident.putFloat("Health",0);original.putInt("test",99);held.bytes()[0]=0;actual.payload()[0]=0;
        assertArrayEquals(expected,held.bytes());assertArrayEquals(expected,session.saveHoldStatus().bytes());assertEquals(0,worker.actual.size());
        assertTrue(session.resumeSaveHold());done(saved);
        var successor=snapshot(2);successor.put("Entities",new NbtList());done(FoodSaveAdmissionBridge.interceptSet(worker,pos,successor));
        var finished=session.saveHoldStatus();assertEquals(held.id(),finished.id());assertEquals(held.captureSequence(),finished.captureSequence());
        assertArrayEquals(expected,finished.bytes());assertEquals(held.snapshotDigest(),finished.snapshotDigest());assertTrue(finished.nativeAck());
        assertEquals(20,worker.actual.getFirst().getList("Entities",10).getCompound(0).getFloat("Health"));
        assertEquals(1,worker.actual.getFirst().getInt("test"));assertEquals(2,worker.actual.get(1).getInt("test"));assertNull(session.status().firstFault());
        // The public record must also defend callers that construct an observation from archived bytes.
        var supplied=expected.clone();var copied=new FoodSaveAdmissionBridge.SaveHoldStatus(finished.id(),finished.session(),finished.workerGeneration(),
                finished.dimension(),finished.storageType(),finished.chunkX(),finished.chunkZ(),finished.stage(),finished.captureSequence(),finished.digest(),
                finished.forcedJournalSequence(),finished.held(),finished.resumed(),finished.nativeStarted(),finished.nativeAck(),finished.error(),finished.trace(),
                finished.kind(),finished.byteLength(),finished.snapshotDigest(),supplied);
        supplied[0]=0;copied.bytes()[0]=0;assertArrayEquals(expected,copied.bytes());
    }
    private void assertRejectedPermitDoesNotExposeHeldPayload(boolean mismatch)throws Exception{
        var worker=worker("region");var captured=new CompletableFuture<OrderedSaveAdmission.Capture>();
        var permit=new CompletableFuture<OrderedSaveAdmission.Permit>();
        var session=FoodSaveAdmissionBridge.open(owner,root,c->{captured.complete(c);return permit;});
        session.armSaveHold("minecraft:overworld","region",pos.x,pos.z,"native");
        var saved=FoodSaveAdmissionBridge.interceptSet(worker,pos,snapshot(1));var actual=captured.get(3,TimeUnit.SECONDS);
        assertNoHeldSnapshot(session.saveHoldStatus());
        if(mismatch)permit.complete(new OrderedSaveAdmission.Permit(actual.owner(),actual.chunk(),actual.transaction(),actual.sequence()+1,actual.kind(),actual.digest(),11));
        else permit.completeExceptionally(new IllegalStateException("rejected-test-permit"));
        assertThrows(Exception.class,()->done(saved));assertNoHeldSnapshot(session.saveHoldStatus());
        assertFalse(session.resumeSaveHold());assertEquals(0,worker.actual.size());assertNotNull(session.status().firstFault());
    }
    @Test void devRejectedPermitNeverExportsUnapprovedSnapshot()throws Exception{
        assertRejectedPermitDoesNotExposeHeldPayload(false);
    }
    @Test void devMismatchedPermitNeverExportsForeignOrdinalSnapshot()throws Exception{
        assertRejectedPermitDoesNotExposeHeldPayload(true);
    }
    @Test void devOversizedDiagnosticRemainsExplicitlyUnavailableWithoutBlockingNativeSave()throws Exception{
        var worker=worker("region");var captured=new CompletableFuture<OrderedSaveAdmission.Capture>();
        var session=FoodSaveAdmissionBridge.open(owner,root,c->{captured.complete(c);return CompletableFuture.completedFuture(OrderedSaveAdmission.Permit.forForced(c,11));});
        session.armSaveHold("minecraft:overworld","region",pos.x,pos.z,"native");
        var original=snapshot(1);original.putByteArray("large",new byte[FoodSaveAdmissionBridge.MAX_HOLD_DIAGNOSTIC_BYTES+1]);
        var saved=FoodSaveAdmissionBridge.interceptSet(worker,pos,original);var held=awaitHeld(session);var actual=captured.get(3,TimeUnit.SECONDS);
        assertEquals("SNAPSHOT",held.kind());assertEquals(actual.payload().length,held.byteLength());
        assertTrue(held.byteLength()>FoodSaveAdmissionBridge.MAX_HOLD_DIAGNOSTIC_BYTES);assertNull(held.bytes());assertNull(held.snapshotDigest());
        assertEquals(actual.digest(),held.digest());assertNull(session.status().firstFault());assertFalse(saved.isDone());
        assertTrue(session.resumeSaveHold());done(saved);assertTrue(session.saveHoldStatus().nativeAck());
        assertNull(session.saveHoldStatus().bytes());assertNull(session.saveHoldStatus().snapshotDigest());
        assertEquals(FoodSaveAdmissionBridge.MAX_HOLD_DIAGNOSTIC_BYTES+1,worker.actual.getFirst().getByteArray("large").length);
        assertNull(session.status().firstFault());done(FoodSaveAdmissionBridge.interceptBarrier(worker,true));
    }
    @Test void devSaveHoldWallTimeoutRetainsFaultAndNeverSubmitsHeldSnapshotOrOpensFence()throws Exception{
        var worker=worker("region");var session=FoodSaveAdmissionBridge.open(owner,root,c->CompletableFuture.completedFuture(OrderedSaveAdmission.Permit.forForced(c,1)));
        var arm=session.armSaveHold("minecraft:overworld","region",pos.x,pos.z,"native");
        var saved=FoodSaveAdmissionBridge.interceptSet(worker,pos,snapshot(1));awaitHeld(session);
        var fence=session.fenceEpoch("minecraft:overworld","region",pos.x,pos.z);
        long armedNanos=arm.trace().getFirst().nanos();session.expireSaveHold(armedNanos+TimeUnit.SECONDS.toNanos(45));
        assertThrows(Exception.class,()->done(saved));assertThrows(Exception.class,()->fence.toCompletableFuture().get(3,TimeUnit.SECONDS));
        assertEquals("SAVE_HOLD_TIMEOUT",session.status().firstFault().token());assertEquals("SAVE_HOLD_TIMEOUT",session.saveHoldStatus().error());
        assertFalse(session.resumeSaveHold());assertFalse(session.saveHoldStatus().nativeStarted());assertFalse(session.saveHoldStatus().nativeAck());
        assertEquals(0,worker.actual.size());assertEquals(0,worker.syncs.get());
        assertThrows(IOException.class,()->FoodSaveAdmissionBridge.beforeNativeClose(worker));
        assertThrows(Exception.class,()->done(FoodSaveAdmissionBridge.interceptBarrier(worker,true)));
        assertTrue(session.status().workers().getFirst().admission().retainedCaptures()>0);
    }
    @Test void nativeFutureTrackingHasARealBoundAndRetainsAllAcceptedObligationsAfterOverflow()throws Exception{
        var worker=worker("region");worker.write=new CompletableFuture<>();
        var session=FoodSaveAdmissionBridge.open(owner,root,passthroughAuthorizer());
        var ordinary=snapshot(1);var writes=new java.util.ArrayList<CompletableFuture<Void>>();
        for(int n=0;n<FoodSaveAdmissionBridge.MAX_PENDING_SUBMISSIONS;n++)
            writes.add(FoodSaveAdmissionBridge.interceptSet(worker,new ChunkPos(n,50),ordinary));
        assertEquals(4096,worker.actual.size());assertTrue(writes.stream().noneMatch(CompletableFuture::isDone));
        var overflow=FoodSaveAdmissionBridge.interceptSet(worker,new ChunkPos(4096,50),ordinary);
        assertTrue(overflow.isCompletedExceptionally());assertEquals("NATIVE_SUBMISSION_CAPACITY",session.status().firstFault().token());
        assertEquals(4096,worker.actual.size());assertTrue(writes.stream().noneMatch(CompletableFuture::isDone));
        assertThrows(Exception.class,()->done(FoodSaveAdmissionBridge.interceptBarrier(worker,true)));
        assertThrows(IOException.class,()->FoodSaveAdmissionBridge.beforeNativeClose(worker));
        var successor=FoodSaveAdmissionBridge.interceptSet(worker,new ChunkPos(4097,50),snapshot(2));
        assertTrue(successor.isCompletedExceptionally());assertEquals(4096,worker.actual.size());assertEquals(0,worker.syncs.get());
        // Previously accepted native writes still finish their original futures. Their
        // completion cannot erase the capacity fault or turn a later sync into success.
        worker.write.complete(null);for(var write:writes)done(write);
        assertEquals("NATIVE_SUBMISSION_CAPACITY",session.status().firstFault().token());
        assertThrows(Exception.class,()->done(FoodSaveAdmissionBridge.interceptBarrier(worker,true)));
        assertThrows(IOException.class,()->FoodSaveAdmissionBridge.beforeNativeClose(worker));
        assertEquals(0,worker.syncs.get());assertEquals(4096,worker.actual.size());
    }
}
