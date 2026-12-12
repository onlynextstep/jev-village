package dev.zyzy.jev.city.durability;

import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Function;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.*;
import net.minecraft.registry.BuiltinRegistries;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;
import net.minecraft.world.storage.StorageKey;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static dev.zyzy.jev.city.durability.FoodEndpointSaveWitness.*;

class FoodScatterNativeCaptureStampTest {
    private void run(String method)throws Throwable{MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodScatterNativeCaptureStampChecks",method);}
    @Test void equalRawCapturesKeepDistinctOriginalSequencesInActualWitness()throws Throwable{run("equalRawCapturesKeepDistinctOriginalSequencesInActualWitness");}
    @Test void stampIsWorkerPositionAndSynchronousEntryScoped()throws Throwable{run("stampIsWorkerPositionAndSynchronousEntryScoped");}
    @Test void synchronousNativeFailureClearsStampWithoutInventingWriteProof()throws Throwable{run("synchronousNativeFailureClearsStampWithoutInventingWriteProof");}
    @Test void changedDigestLengthOrDeletionAtNativeEntryIsRejected()throws Throwable{run("changedDigestLengthOrDeletionAtNativeEntryIsRejected");}
    @Test void nestedOtherWorkerSubmissionRestoresTheOuterOriginalCapture()throws Throwable{run("nestedOtherWorkerSubmissionRestoresTheOuterOriginalCapture");}
}

/** Production Bridge and Witness entry/write/force/sync hooks with controlled
 * original workers. No game or native filesystem-write proof is claimed here.
 * Bridge serializes same-chunk ACKs: two admitted captures cannot legitimately
 * coalesce into one native write epoch through this path. */
class FoodScatterNativeCaptureStampChecks {
    private static RegistryWrapper.WrapperLookup lookup;
    static void initializeRegistries(){SharedConstants.createGameVersion();Bootstrap.initialize();lookup=BuiltinRegistries.createWrapperLookup();}
    private static final ChunkPos POS=new ChunkPos(0,0);
    private static NbtList position(){var pos=new NbtList();pos.add(NbtDouble.of(8.5));pos.add(NbtDouble.of(64.25));pos.add(NbtDouble.of(8.5));return pos;}
    private static final class Fixture implements AutoCloseable {
        final Object owner=new Object(),storage=new Object(),file=new Object();
        final Path root=Path.of(".").toAbsolutePath().normalize().resolve(".local/native-capture-stamp-hook-"+UUID.randomUUID());
        final Path region=root.resolve("entities/r.0.0.mca");
        final Route route=new Route("minecraft:overworld","entities",0,0);
        final Worker worker=new Worker(this);
        final FoodScatterGroupProjection.Scope scope;
        final Session witness;
        final FoodSaveAdmissionBridge.Session bridge;
        final List<OrderedSaveAdmission.Capture> captures=new ArrayList<>();
        Fixture(){
            UUID journal=UUID.randomUUID(),operation=UUID.randomUUID();
            var source=new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.BARREL,UUID.randomUUID(),route.dimension(),UUID.randomUUID(),UUID.randomUUID(),8,64,8);
            var image=FoodInventoryImage.fromStacks(List.of(new ItemStack(Items.CARROT,5)),lookup);
            var provisional=FoodScatterItemOrigin.provisional(journal,operation,source,"a".repeat(64),FoodScatterItemOrigin.Role.INVENTORY_SPLIT,1,UUID.randomUUID(),UUID.randomUUID(),route,image.digest());
            var origin=provisional.finalized("b".repeat(64),10);
            var receipt=FoodEndpointReceipt.create(journal,origin.itemIdentity(8,64,8),0,operation,null,FoodEndpointReceipt.Phase.ANCHOR,FoodEndpointReceipt.ZERO_HASH,image.digest(),10);
            scope=new FoodScatterGroupProjection.Scope(List.of(new FoodScatterGroupProjection.Member(provisional,origin,receipt,image)));
            witness=open(owner,root,candidate->true);register(worker,storage,new StorageKey("test",World.OVERWORLD,"entities"),root.resolve("entities"));witness.setScatterScope(scope);witness.watchGroupPositive(new GroupPositive(route,scope));
            FoodSaveAdmissionBridge.register(worker,new StorageKey("test",World.OVERWORLD,"entities"),root.resolve("entities"));
            bridge=FoodSaveAdmissionBridge.open(owner,root,c->{captures.add(c);return CompletableFuture.completedFuture(OrderedSaveAdmission.Permit.forForced(c,10));},null,Runnable::run);
        }
        NbtCompound raw(){var raw=new NbtCompound();raw.putIntArray("Position",new int[]{0,0});raw.putString("diagnostic","a");var entities=new NbtList();var item=new NbtCompound();var member=scope.members().values().iterator().next();item.putString("id","minecraft:item");item.putUuid("UUID",member.uuid());item.put("Pos",position());item.put(FoodScatterItemOrigin.TAG,member.finalOrigin().toNbt());item.put(FoodEndpointReceipt.TAG,member.finalReceipt().toNbt());item.putByteArray(FoodEndpointState.INVENTORY_TAG,member.image().bytes());item.put("Item",FoodInventoryImage.readCanonical(member.image().bytes(),FoodInventoryImage.MAX_BYTES).getList("slots",10).getCompound(0).getCompound("stack").copy());entities.add(item);raw.put("Entities",entities);return raw;}
        CompletableFuture<Void> save(NbtCompound raw){var future=FoodSaveAdmissionBridge.interceptSet(worker,POS,raw);assertNotNull(future);return future;}
        void sync(){long ticket=barrierStarted(worker,true);assertTrue(ticket>0);regionForced(file,region,true);storageSynced(storage);barrierCompleted(worker,true,ticket,null);}
        public void close()throws Exception{
            witness.close();
            if(bridge.status().firstFault()==null){FoodSaveAdmissionBridge.beforeNativeClose(worker);FoodSaveAdmissionBridge.afterNativeClose(worker);bridge.releaseAfterNativeClose();}
        }
    }
    private static final class Worker implements FoodSaveAdmissionBridge.NativeWorker,DurabilityStorageAccess.Worker {
        final Fixture fixture;final List<FoodSaveAdmissionBridge.NativeCaptureStamp> stamps=new ArrayList<>();
        volatile CompletableFuture<Void> ack=CompletableFuture.completedFuture(null);
        volatile boolean throwNative;volatile Function<NbtCompound,NbtCompound> transform=Function.identity();
        volatile Runnable nested=()->{};volatile boolean ackSawNoStamp;
        Worker(Fixture fixture){this.fixture=fixture;}
        public CompletableFuture<Void> jev$admissionOriginalSet(ChunkPos pos,NbtCompound nbt){
            var stamp=FoodSaveAdmissionBridge.currentNativeCapture(this,pos);assertNotNull(stamp);stamps.add(stamp);
            assertNull(FoodSaveAdmissionBridge.currentNativeCapture(new Object(),pos));assertNull(FoodSaveAdmissionBridge.currentNativeCapture(this,new ChunkPos(pos.x+1,pos.z)));assertNull(FoodSaveAdmissionBridge.currentNativeCapture(this,null));
            nested.run();assertEquals(stamp,FoodSaveAdmissionBridge.currentNativeCapture(this,pos));
            if(throwNative)throw new IllegalStateException("controlled-synchronous-native-failure");
            var original=transform.apply(nbt);var context=submissionStarted(this,pos,original);
            if(context==null){assertTrue(fixture.witness.status().blocked());return CompletableFuture.completedFuture(null);}
            var observed=submissionReturned(context,ack);
            var written=beginWrite(this,pos,original);assertNotNull(written);regionWriting(fixture.file,fixture.region);endWrite(written,true);
            return observed.toCompletableFuture();
        }
        public CompletableFuture<Void> jev$admissionOriginalBarrier(boolean sync){return CompletableFuture.completedFuture(null);}
        public CompletableFuture<Void> jev$sync(){fixture.sync();return CompletableFuture.completedFuture(null);}
    }
    private static void sameCapture(OrderedSaveAdmission.Capture capture,FoodSaveAdmissionBridge.NativeCaptureStamp stamp){
        assertEquals(capture.owner(),stamp.owner());assertEquals(capture.chunk(),stamp.chunk());assertEquals(capture.transaction(),stamp.transaction());assertEquals(capture.sequence(),stamp.captureSequence());assertEquals(capture.kind(),stamp.kind());assertEquals(capture.payload().length,stamp.byteLength());assertEquals(capture.digest(),stamp.admissionDigest());assertEquals(snapshotDigest(capture.payload()),stamp.snapshotDigest());
    }
    void equalRawCapturesKeepDistinctOriginalSequencesInActualWitness()throws Exception{
        try(var f=new Fixture()){
            // ACK the native future only after beginWrite; the real worker does
            // not finish setResult before its corresponding storage write.
            f.worker.ack=new CompletableFuture<>();var first=f.save(f.raw());f.worker.ack.complete(null);first.get(3,TimeUnit.SECONDS);f.sync();var old=f.witness.drain(64).getFirst().candidate();
            f.worker.ack=new CompletableFuture<>();var second=f.save(f.raw());f.worker.ack.complete(null);second.get(3,TimeUnit.SECONDS);f.sync();var latest=f.witness.drain(64).getFirst().candidate();
            assertEquals(2,f.captures.size());assertEquals(2,f.worker.stamps.size());sameCapture(f.captures.get(0),old.submitted().admissionCapture());sameCapture(f.captures.get(1),latest.submitted().admissionCapture());
            assertEquals(old.submitted().snapshotDigest(),latest.submitted().snapshotDigest());assertEquals(old.submitted().admissionCapture().admissionDigest(),latest.submitted().admissionCapture().admissionDigest());
            assertEquals(1,old.submitted().admissionCapture().captureSequence());assertEquals(2,latest.submitted().admissionCapture().captureSequence());assertTrue(latest.writeEpoch()>old.writeEpoch());assertTrue(f.witness.isLatest(latest));assertFalse(f.witness.isLatest(old));
        }
    }
    void stampIsWorkerPositionAndSynchronousEntryScoped()throws Exception{
        try(var f=new Fixture()){assertNull(FoodSaveAdmissionBridge.currentNativeCapture(f.worker,POS));f.worker.ack=new CompletableFuture<>();f.worker.ack.thenRun(()->{assertNull(FoodSaveAdmissionBridge.currentNativeCapture(f.worker,POS));f.worker.ackSawNoStamp=true;});var pending=f.save(f.raw());assertFalse(pending.isDone());assertNull(FoodSaveAdmissionBridge.currentNativeCapture(f.worker,POS));f.worker.ack.complete(null);pending.get(3,TimeUnit.SECONDS);assertTrue(f.worker.ackSawNoStamp);assertNull(FoodSaveAdmissionBridge.currentNativeCapture(f.worker,POS));sameCapture(f.captures.getFirst(),f.worker.stamps.getFirst());}
    }
    void synchronousNativeFailureClearsStampWithoutInventingWriteProof()throws Exception{
        try(var f=new Fixture()){f.worker.throwNative=true;var rejected=f.save(f.raw());assertThrows(ExecutionException.class,()->rejected.get(3,TimeUnit.SECONDS));assertEquals(1,f.worker.stamps.size());assertNull(FoodSaveAdmissionBridge.currentNativeCapture(f.worker,POS));assertTrue(f.witness.drain(64).isEmpty());assertNotNull(f.bridge.status().firstFault());}
    }
    void changedDigestLengthOrDeletionAtNativeEntryIsRejected()throws Exception{
        for(int mode=0;mode<3;mode++)try(var f=new Fixture()){
            final int mismatch=mode;f.worker.transform=n->{if(mismatch==2)return null;var changed=n.copy();if(mismatch==0)changed.putString("diagnostic","b");else changed.putByteArray("extraNativeData",new byte[17]);return changed;};
            f.save(f.raw()).get(3,TimeUnit.SECONDS);assertTrue(f.witness.status().blocked());assertEquals("SUBMISSION_CAPTURE_MISMATCH",f.witness.status().lastResult());assertTrue(f.witness.drain(64).isEmpty());assertNull(FoodSaveAdmissionBridge.currentNativeCapture(f.worker,POS));
        }
    }
    void nestedOtherWorkerSubmissionRestoresTheOuterOriginalCapture()throws Exception{
        try(var outer=new Fixture();var inner=new Fixture()){
            outer.worker.ack=new CompletableFuture<>();inner.worker.ack=new CompletableFuture<>();
            outer.worker.nested=()->{var original=FoodSaveAdmissionBridge.currentNativeCapture(outer.worker,POS);var pending=inner.save(inner.raw());assertNull(FoodSaveAdmissionBridge.currentNativeCapture(inner.worker,POS));assertEquals(original,FoodSaveAdmissionBridge.currentNativeCapture(outer.worker,POS));inner.worker.ack.complete(null);pending.join();};
            var pending=outer.save(outer.raw());outer.worker.ack.complete(null);pending.get(3,TimeUnit.SECONDS);assertEquals(1,outer.worker.stamps.size());assertEquals(1,inner.worker.stamps.size());assertNotEquals(outer.worker.stamps.getFirst().owner(),inner.worker.stamps.getFirst().owner());assertNull(FoodSaveAdmissionBridge.currentNativeCapture(outer.worker,POS));assertNull(FoodSaveAdmissionBridge.currentNativeCapture(inner.worker,POS));
        }
    }
}
