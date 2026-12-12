package dev.zyzy.jev.city.durability;

import java.util.*;
import java.security.MessageDigest;
import java.nio.ByteBuffer;
import java.nio.file.*;
import java.util.concurrent.*;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.item.*;
import net.minecraft.nbt.*;
import net.minecraft.registry.*;
import net.minecraft.util.math.ChunkPos;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FoodActiveChildPickupDeathRecoveryReadsTest {
    private void run(String name)throws Throwable{MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodActiveChildPickupDeathRecoveryReadsChecks",name);}
    @Test void pendingDeadImagesAreComparedWithoutInventingMissingCargo()throws Throwable{run("pendingDeadImagesAreComparedWithoutInventingMissingCargo");}
    @Test void deliveredFixedDeathAllowsAbsentSourceWithoutOldNormalIntent()throws Throwable{run("deliveredFixedDeathAllowsAbsentSourceWithoutOldNormalIntent");}
    @Test void missingSourceBeforeIndependentIntentIsRejected()throws Throwable{run("missingSourceBeforeIndependentIntentIsRejected");}
    @Test void cancelTerminalRequiresOriginalSourceAndWholeTargetAbsence()throws Throwable{run("cancelTerminalRequiresOriginalSourceAndWholeTargetAbsence");}
    @Test void terminalDestroyedRejectsTaglessTargetInForeignPassengerTree()throws Throwable{run("terminalDestroyedRejectsTaglessTargetInForeignPassengerTree");}
    @Test void fullHeaderScanRejectsDuplicateForeignUuids()throws Throwable{run("fullHeaderScanRejectsDuplicateForeignUuids");}
    @Test void exactComponentsBirthAndDeadHealthCannotBeSubstituted()throws Throwable{run("exactComponentsBirthAndDeadHealthCannotBeSubstituted");}
    @Test void lateVerifyRejectsChangedWorkerAndDirectory()throws Throwable{run("lateVerifyRejectsChangedWorkerAndDirectory");}
    @Test void actualRawArraysRemainImmutable()throws Throwable{run("actualRawArraysRemainImmutable");}
    @Test void lateTransientDiscardsOldResultAndReadsWholeDirectoryAgain()throws Throwable{run("lateTransientDiscardsOldResultAndReadsWholeDirectoryAgain");}
    @Test void initialAndLateRetriesShareThreeAttemptBudget()throws Throwable{run("initialAndLateRetriesShareThreeAttemptBudget");}
    @Test void sessionChangesAndIoErrorsNeverRetry()throws Throwable{run("sessionChangesAndIoErrorsNeverRetry");}
    @Test void normalFinalCutDoesNotBlockNewDeathWholeCapture()throws Throwable{run("normalFinalCutDoesNotBlockNewDeathWholeCapture");}
    @Test void deathOwnClosingCutStillBlocksLaterNativeSuffix()throws Throwable{run("deathOwnClosingCutStillBlocksLaterNativeSuffix");}
    @Test void deathClosingCutIsImmutableAndCannotBeReplaced()throws Throwable{run("deathClosingCutIsImmutableAndCannotBeReplaced");}
}
/** Actual MC codec, forced parent replay and real directory/header discovery.
 * Controlled worker reads/cuts are failure fixtures, never native IO evidence. */
class FoodActiveChildPickupDeathRecoveryReadsChecks {
    private static RegistryWrapper.WrapperLookup lookup;
    static void initializeRegistries(){SharedConstants.createGameVersion();Bootstrap.initialize();lookup=BuiltinRegistries.createWrapperLookup();FoodSourceScatterTestChecks.initializeRegistries();}
    private static FoodInventoryImage image(ItemStack... stacks){return FoodInventoryImage.fromStacks(Arrays.asList(stacks),lookup);}
    private static FoodInventoryImage empty(int size){return FoodInventoryImage.fromStacks(Collections.nCopies(size,ItemStack.EMPTY),lookup);}
    private static byte[] bytes(NbtCompound raw){try{return FoodSaveAdmissionBridge.encodeNative(raw);}catch(java.io.IOException e){throw new IllegalArgumentException(e);}}
    private static String admissionDigest(OrderedSaveAdmission.Kind kind,byte[] raw){try{var d=MessageDigest.getInstance("SHA-256");d.update((byte)kind.ordinal());return HexFormat.of().formatHex(d.digest(raw));}catch(Exception e){throw new IllegalStateException(e);}}
    private static final class Fixture {
        final FoodSourceScatterTestChecks.F f=new FoodSourceScatterTestChecks.F();
        final UUID tx=UUID.randomUUID(),op=UUID.randomUUID();
        final FoodEndpointBirth targetBirth;final FoodEndpointReceipt targetBefore;final FoodInventoryImage targetBeforeImage;
        final FoodEndpointSaveWitness.Route targetRoute;
        final FoodScatterGroupProjection.Scope scope;
        final double targetX;
        FoodScatterChildPickupPlan plan;
        UUID admission=f.admission,worker=f.childWorker,witness=f.witness;
        long capture=100,epoch=100;
        Fixture(){this(false);}
        Fixture(boolean crossChunk){
            f.prepared();f.normalSeal();targetX=crossChunk?24.5:8.5;targetRoute=new FoodEndpointSaveWitness.Route(f.id.dimension(),"entities",crossChunk?1:0,0);
            var targetId=new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.RESIDENT,f.city,f.id.dimension(),UUID.randomUUID(),UUID.randomUUID(),(int)targetX,64,8);
            targetBirth=FoodEndpointBirth.create(f.journal,targetId,UUID.randomUUID(),f.next());
            f.append(FoodTransactionWal.Kind.BIRTH,targetBirth.operationId(),null,new FoodEndpointBirthRecord(targetBirth,empty(8)).encode());
            var anchor=FoodEndpointReceipt.create(f.journal,targetId,0,UUID.randomUUID(),null,FoodEndpointReceipt.Phase.ANCHOR,FoodEndpointReceipt.ZERO_HASH,empty(8).digest(),f.next());
            f.append(FoodTransactionWal.Kind.ANCHOR,anchor.operationId(),null,new FoodEndpointAnchorRecord(anchor,empty(8),targetBirth).encode());
            var sourceId=new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.BARREL,f.city,f.id.dimension(),UUID.randomUUID(),UUID.randomUUID(),2,64,2);
            var sourceStacks=new ArrayList<ItemStack>(Collections.nCopies(27,ItemStack.EMPTY));sourceStacks.set(0,new ItemStack(Items.CARROT));var sourceImage=FoodInventoryImage.fromStacks(sourceStacks,lookup);
            var birth=FoodEndpointBirth.create(f.journal,sourceId,UUID.randomUUID(),f.next());f.append(FoodTransactionWal.Kind.BIRTH,birth.operationId(),null,new FoodEndpointBirthRecord(birth,sourceImage).encode());
            var sourceAnchor=FoodEndpointReceipt.create(f.journal,sourceId,0,UUID.randomUUID(),null,FoodEndpointReceipt.Phase.ANCHOR,FoodEndpointReceipt.ZERO_HASH,sourceImage.digest(),f.next());f.append(FoodTransactionWal.Kind.ANCHOR,sourceAnchor.operationId(),null,new FoodEndpointAnchorRecord(sourceAnchor,sourceImage,birth).encode());
            var afterStacks=new ArrayList<ItemStack>(Collections.nCopies(8,ItemStack.EMPTY));afterStacks.set(0,new ItemStack(Items.CARROT));targetBeforeImage=FoodInventoryImage.fromStacks(afterStacks,lookup);
            var old=FoodPickupRecord.create(f.journal,UUID.randomUUID(),UUID.randomUUID(),sourceAnchor,anchor,sourceImage,empty(27),empty(8),targetBeforeImage,0,0,1,"jev-test",0,lookup);
            f.append(FoodTransactionWal.Kind.PREPARE,old.transactionId(),null,old.encode());var applied=FoodTransactionJournalIndex.Transition.applied(old,f.next());
            f.append(FoodTransactionWal.Kind.COMMIT,old.transactionId(),null,applied.encode());f.append(FoodTransactionWal.Kind.APPLIED,old.transactionId(),null,applied.encode());f.append(FoodTransactionWal.Kind.SEALED,old.transactionId(),null,applied.encode());
            var route=new FoodEndpointRouteHead(targetBirth,applied.target(),targetBeforeImage,targetId.endpointId(),targetRoute,1,UUID.randomUUID(),f.next());f.append(FoodTransactionWal.Kind.ROUTE_BOUND,route.operationId(),null,route.encode());
            UUID baselineOp=UUID.randomUUID();targetBefore=FoodEndpointReceipt.create(f.journal,targetId,applied.target().revision()+1,baselineOp,baselineOp,FoodEndpointReceipt.Phase.BASELINE,applied.target().headHash(),targetBeforeImage.digest(),f.next());
            f.append(FoodTransactionWal.Kind.ANCHOR,baselineOp,null,new FoodEndpointAnchorRecord(targetBefore,targetBeforeImage,targetBirth).encode());
            scope=new FoodScatterGroupProjection.Scope(f.plan.children().stream().map(c->new FoodScatterGroupProjection.Member(c.provisionalOrigin(),c.finalOrigin(),c.finalReceipt(),c.image())).toList());
            plan=plan(tx,op);
        }
        FoodScatterChildPickupPlan plan(UUID transaction,UUID operation){
            var child=f.plan.child(1);var sourceRaw=raw(f.childRoute,targetBefore,targetBeforeImage,true);var targetRaw=raw(targetRoute,targetBefore,targetBeforeImage,true);
            var sourceProof=proof(key(f.childRoute,sourceRaw,f.index.sequence()));var targetProof=f.childRoute.equals(targetRoute)?new FoodScatterSaveEvidence.PositiveCapture(witness,UUID.randomUUID(),sourceProof.capture(),sourceProof.writeEpoch(),sourceProof.syncEpoch()):proof(key(targetRoute,targetRaw,f.index.sequence()));
            return new FoodScatterChildPickupPlan(transaction,operation,child.finalOrigin(),child.finalReceipt(),child.image(),empty(1),child.route(),child.x(),child.y(),child.z(),targetBirth,targetBefore,targetBeforeImage,FoodScatterWholePickup.targetAfter(child.image(),targetBeforeImage,lookup).orElseThrow(),targetRoute,targetX,64.25,8.5,new FoodScatterChildPickupPlan.BeforeCapture(sourceProof,fence(sourceProof)),new FoodScatterChildPickupPlan.BeforeCapture(targetProof,fence(targetProof)),"jev-test",0,f.next());
        }
        FoodScatterSaveEvidence.CaptureKey key(FoodEndpointSaveWitness.Route route,byte[] raw,long forced){return new FoodScatterSaveEvidence.CaptureKey(admission,worker,route,capture++,OrderedSaveAdmission.Kind.SNAPSHOT,raw.length,admissionDigest(OrderedSaveAdmission.Kind.SNAPSHOT,raw),FoodEndpointSaveWitness.snapshotDigest(raw),forced);}
        FoodScatterSaveEvidence.PositiveCapture proof(FoodScatterSaveEvidence.CaptureKey key){return new FoodScatterSaveEvidence.PositiveCapture(witness,UUID.randomUUID(),key,epoch++,epoch++);}
        FoodScatterSaveEvidence.FenceCut fence(FoodScatterSaveEvidence.PositiveCapture proof){return new FoodScatterSaveEvidence.FenceCut(proof.capture().admissionSession(),proof.capture().workerGeneration(),proof.route(),epoch++,0,proof.capture().captureSequence());}
        FoodTransactionJournalIndex.ChildPickup current(){return f.index.childPickup(tx);}
        void append(FoodTransactionWal.Kind kind,byte[] payload){var event=FoodScatterChildPickupRecords.event(plan,kind,payload);f.append(event.kind(),event.transactionId(),event.parentId(),event.payloadBytes());}
        void append(FoodTransactionWal.Kind kind,FoodScatterChildPickupRecords.Payload payload){append(kind,payload.encode());}
        void reject(FoodTransactionWal.Kind kind,FoodScatterChildPickupRecords.Payload payload){var event=FoodScatterChildPickupRecords.event(plan,kind,payload.encode());assertThrows(IllegalArgumentException.class,()->f.index.acceptForced(f.frame(event.kind(),event.transactionId(),event.parentId(),event.payloadBytes()),lookup));}
        void prepared(){append(FoodTransactionWal.Kind.CHILD_PICKUP_PREPARED,plan.encode());}
        void commit(){append(FoodTransactionWal.Kind.CHILD_PICKUP_COMMITTED,FoodScatterChildPickupRecords.Committed.create(plan,f.next()));}
        FoodScatterChildPickupRecords.TargetSaved targetSaved(){var c=current().committed();var key=key(targetRoute,raw(targetRoute,c.targetAfter(),plan.targetAfterImage(),current().sourceIntent()==null),f.index.sequence());var intent=FoodScatterChildPickupRecords.Capture.target(plan,c,key,current().latestHash(),f.next());append(FoodTransactionWal.Kind.CHILD_PICKUP_CAPTURE,intent);var proof=proof(key);return FoodScatterChildPickupRecords.TargetSaved.create(plan,c,proof,fence(proof),current().latestHash(),f.next());}
        void target(){append(FoodTransactionWal.Kind.CHILD_PICKUP_TARGET_SAVED,targetSaved());}
        FoodScatterChildPickupRecords.SourceIntent intent(){return FoodScatterChildPickupRecords.SourceIntent.create(plan,current().committed(),current().latestTargetSaved(),current().latestHash(),f.next());}
        void removal(){append(FoodTransactionWal.Kind.CHILD_PICKUP_SOURCE_INTENT,intent());}
        FoodScatterChildPickupRecords.SourceAbsence absence(){var i=current().sourceIntent();var key=key(f.childRoute,raw(f.childRoute,current().committed().targetAfter(),plan.targetAfterImage(),false),f.index.sequence());append(FoodTransactionWal.Kind.CHILD_PICKUP_CAPTURE,FoodScatterChildPickupRecords.Capture.absence(plan,i,key,current().latestHash(),f.next()));var proof=proof(key);return FoodScatterChildPickupRecords.SourceAbsence.create(plan,i,proof,fence(proof),current().latestHash(),f.next());}
        void absent(){append(FoodTransactionWal.Kind.CHILD_PICKUP_SOURCE_ABSENCE,absence());}
        FoodScatterChildPickupRecords.Sealed seal(){return FoodScatterChildPickupRecords.Sealed.create(plan,current().committed(),current().latestTargetSaved(),current().sourceIntent(),current().latestAbsence(),current().latestHash(),f.next());}
        void finish(){append(FoodTransactionWal.Kind.CHILD_PICKUP_SEALED,seal());}
        byte[] raw(FoodEndpointSaveWitness.Route route,FoodEndpointReceipt targetReceipt,FoodInventoryImage targetImage,boolean sourcePresent){
            var root=new NbtCompound();root.putIntArray("Position",new int[]{route.chunkX(),route.chunkZ()});var nodes=new NbtList();
            if(route.equals(f.childRoute))for(var child:f.plan.children())if(sourcePresent||child.ledgerOrdinal()!=1)nodes.add(child(child));
            if(route.equals(targetRoute))nodes.add(target(targetReceipt,targetImage));root.put("Entities",nodes);return bytes(root);
        }
        NbtCompound child(FoodSourceScatterPlan.Child c){var n=new NbtCompound();n.putString("id","minecraft:item");n.putUuid("UUID",c.childUuid());position(n,c.x(),c.y(),c.z());n.putShort("Health",(short)5);n.putShort("PickupDelay",(short)0);n.put(FoodScatterItemOrigin.TAG,c.finalOrigin().toNbt());n.put(FoodEndpointReceipt.TAG,c.finalReceipt().toNbt());n.putByteArray(FoodEndpointState.INVENTORY_TAG,c.image().bytes());n.put("Item",FoodInventoryImage.readCanonical(c.image().bytes(),FoodInventoryImage.MAX_BYTES).getList("slots",10).getCompound(0).getCompound("stack").copy());return n;}
        NbtCompound target(FoodEndpointReceipt receipt,FoodInventoryImage image){var n=new NbtCompound();n.putString("id","minecraft:villager");n.putUuid("UUID",targetBirth.identity().endpointId());position(n,targetX,64.25,8.5);n.putFloat("Health",20);n.putShort("DeathTime",(short)0);n.put(FoodEndpointBirth.TAG,targetBirth.toNbt());n.put(FoodEndpointReceipt.TAG,receipt.toNbt());n.putByteArray(FoodEndpointState.INVENTORY_TAG,image.bytes());var slots=FoodInventoryImage.readCanonical(image.bytes(),FoodInventoryImage.MAX_BYTES).getList("slots",10);var inventory=new NbtList();for(var value:slots){var slot=(NbtCompound)value;if(slot.contains("stack",10))inventory.add(slot.getCompound("stack").copy());}n.put("Inventory",inventory);return n;}
    }
    private static void position(NbtCompound n,double x,double y,double z){var p=new NbtList();p.add(NbtDouble.of(x));p.add(NbtDouble.of(y));p.add(NbtDouble.of(z));n.put("Pos",p);}
    private static NbtCompound root(int x,NbtCompound...nodes){var r=new NbtCompound();r.putIntArray("Position",new int[]{x,0});var list=new NbtList();for(var n:nodes)list.add(n.copy());r.put("Entities",list);return r;}
    private static NbtCompound ordinary(UUID id,int x){var n=new NbtCompound();n.putString("id","minecraft:boat");n.putUuid("UUID",id);position(n,x*16+1.5,64,1.5);return n;}
    private static final class Worker implements FoodScatterNativeReadAccess {
        UUID session=UUID.randomUUID();long generation;int calls;List<ChunkPos> requested;
        final Map<ChunkPos,byte[]> disk=new HashMap<>();final ArrayDeque<Throwable> readErrors=new ArrayDeque<>(),verifyErrors=new ArrayDeque<>();
        public String jev$legacyDimension(){return "minecraft:overworld";}
        public String jev$legacyStorageType(){return "entities";}
        public CompletableFuture<Batch> jev$legacyReadPersisted(List<ChunkPos> positions){throw new AssertionError("cache reads forbidden");}
        public CompletableFuture<Batch> jev$scatterReadPersisted(List<ChunkPos> positions){calls++;requested=List.copyOf(positions);if(!readErrors.isEmpty())return CompletableFuture.failedFuture(readErrors.remove());return CompletableFuture.completedFuture(new Batch(session,generation,positions.stream().map(p->new ChunkRead(p.x,p.z,disk.getOrDefault(p,new byte[0]))).toList()));}
        public CompletableFuture<Void> jev$legacyVerifyCut(UUID s,long g){if(!verifyErrors.isEmpty())return CompletableFuture.failedFuture(verifyErrors.remove());return session.equals(s)&&generation==g?CompletableFuture.completedFuture(null):CompletableFuture.failedFuture(new IllegalStateException("actual-controlled-cut-changed"));}
    }
    private static final class Native implements AutoCloseable {
        final Fixture f=new Fixture();final Worker worker=new Worker();final Path directory;
        final FoodActiveChildPickupDeathContext context;final FoodActiveChildPickupDeathPlan plan;
        Native(boolean after)throws Exception{
            f.prepared();f.commit();var node=f.target(after?f.current().committed().targetAfter():f.targetBefore,after?f.plan.targetAfterImage():f.targetBeforeImage);node.putFloat("Health",0);
            context=FoodActiveChildPickupDeathContext.create(f.f.index,f.tx,after?f.current().committed().targetAfter():f.targetBefore,after?f.plan.targetAfterImage():f.targetBeforeImage,f.targetBirth,FoodInventoryImage.canonicalBytes(node,FoodTransactionWal.MAX_PAYLOAD_BYTES));
            var raw=f.raw(f.f.childRoute,f.targetBefore,f.targetBeforeImage,true);var projection=FoodEndpointSnapshot.capture(f.f.childRoute.dimension(),"entities",0,0,raw,false,f.scope);
            plan=FoodActiveChildPickupDeathPlan.create(f.f.index,UUID.randomUUID(),context,projection,f.f.next(),lookup);
            directory=Files.createTempDirectory("jev-child-death-read-").toAbsolutePath();
            worker.disk.put(new ChunkPos(0,0),bytes(root(0,f.child(f.f.plan.child(1)),node)));headers(0);
        }
        void headers(int...xs)throws Exception{var data=ByteBuffer.allocate((2+xs.length)*4096);for(int i=0;i<xs.length;i++)data.putInt(xs[i]*4,((2+i)<<8)|1);Files.write(directory.resolve("r.0.0.mca"),data.array());}
        CompletionStage<FoodActiveChildPickupDeathRecoveryReads.Result> scan(boolean fixed,boolean terminal){
            var a=new FoodActiveChildPickupDeathRecords.SourceAuthority(plan.sourceRetained()?FoodActiveChildPickupDeathRecords.SourceState.ORIGINAL:FoodActiveChildPickupDeathRecords.SourceState.DESTROYED,f.tx,plan.sourceReceipt(),plan.sourceImage(),plan.headHash());
            return FoodActiveChildPickupDeathRecoveryReads.scan(directory,context,f.scope,worker,a,terminal,fixed?plan:null);
        }
        public void close()throws Exception{try(var paths=Files.walk(directory)){for(var p:paths.sorted(Comparator.reverseOrder()).toList()){assertTrue(p.toAbsolutePath().startsWith(directory));Files.delete(p);}}}
    }
    private static void rejects(CompletionStage<?> f){assertThrows(CompletionException.class,()->f.toCompletableFuture().join());}
    void pendingDeadImagesAreComparedWithoutInventingMissingCargo()throws Exception{
        try(var n=new Native(false)){var r=n.scan(false,false).toCompletableFuture().join();assertTrue(r.sourcePresent());assertTrue(r.targetPresent());assertEquals(1,r.evidence().scannedChunks());assertEquals(n.worker.session,r.evidence().routes().getFirst().readSession());}
        try(var n=new Native(true)){var r=n.scan(false,false).toCompletableFuture().join();assertTrue(r.targetPresent());assertEquals(FoodActiveChildPickupDeathContext.Outcome.DESTROY_DELIVERED,n.context.outcome());}
    }
    void deliveredFixedDeathAllowsAbsentSourceWithoutOldNormalIntent()throws Exception{
        try(var n=new Native(true)){assertNull(n.context.sourceIntent());n.worker.disk.put(new ChunkPos(0,0),bytes(root(0)));var r=n.scan(true,false).toCompletableFuture().join();assertFalse(r.sourcePresent());assertFalse(r.targetPresent());assertEquals(1,n.worker.calls);r.verifyUnchanged().toCompletableFuture().join();}
    }
    void missingSourceBeforeIndependentIntentIsRejected()throws Exception{
        try(var n=new Native(true)){n.worker.disk.put(new ChunkPos(0,0),bytes(root(0)));rejects(n.scan(false,false));}
        try(var n=new Native(false)){n.worker.disk.put(new ChunkPos(0,0),bytes(root(0)));rejects(n.scan(true,false));}
    }
    void cancelTerminalRequiresOriginalSourceAndWholeTargetAbsence()throws Exception{
        try(var n=new Native(false)){n.worker.disk.put(new ChunkPos(0,0),bytes(root(0,n.f.child(n.f.f.plan.child(1)))));var r=n.scan(true,true).toCompletableFuture().join();assertTrue(r.sourcePresent());assertFalse(r.targetPresent());n.worker.disk.put(new ChunkPos(0,0),bytes(root(0)));rejects(n.scan(true,true));}
    }
    void terminalDestroyedRejectsTaglessTargetInForeignPassengerTree()throws Exception{
        try(var n=new Native(true)){n.worker.disk.put(new ChunkPos(0,0),bytes(root(0)));var target=n.f.target(n.f.targetBefore,n.f.targetBeforeImage);target.remove(FoodEndpointBirth.TAG);target.remove(FoodEndpointReceipt.TAG);target.remove(FoodEndpointState.INVENTORY_TAG);var boat=ordinary(UUID.randomUUID(),2);var passengers=new NbtList();passengers.add(target);boat.put("Passengers",passengers);n.worker.disk.put(new ChunkPos(2,0),bytes(root(2,boat)));n.headers(0,2);rejects(n.scan(true,true));}
    }
    void fullHeaderScanRejectsDuplicateForeignUuids()throws Exception{
        try(var n=new Native(true)){var id=UUID.randomUUID();n.worker.disk.put(new ChunkPos(0,0),bytes(root(0,ordinary(id,0))));n.worker.disk.put(new ChunkPos(2,0),bytes(root(2,ordinary(id,2))));n.headers(0,2);rejects(n.scan(true,true));assertEquals(List.of(new ChunkPos(0,0),new ChunkPos(2,0)),n.worker.requested);}
    }
    void exactComponentsBirthAndDeadHealthCannotBeSubstituted()throws Exception{
        try(var n=new Native(false)){var raw=n.worker.disk.get(new ChunkPos(0,0));var projected=FoodEndpointSnapshot.capture(n.f.f.id.dimension(),"entities",0,0,raw,false,n.f.scope);FoodActiveChildPickupDeathRuntimeFacts.target(n.context,projected,raw,true);
            var changed=n.f.target(n.f.targetBefore,n.f.targetBeforeImage);changed.putFloat("Health",1);var bytes=bytes(root(0,changed));var p=FoodEndpointSnapshot.capture(n.f.f.id.dimension(),"entities",0,0,bytes,false,n.f.scope);assertThrows(IllegalStateException.class,()->FoodActiveChildPickupDeathRuntimeFacts.target(n.context,p,bytes,true));
            var item=n.f.child(n.f.f.plan.child(1));item.getCompound("Item").putInt("count",4);n.worker.disk.put(new ChunkPos(0,0),bytes(root(0,item)));rejects(n.scan(true,false));}
    }
    void lateVerifyRejectsChangedWorkerAndDirectory()throws Exception{
        try(var n=new Native(true)){var r=n.scan(true,false).toCompletableFuture().join();n.worker.generation++;rejects(r.verifyUnchanged());}
        try(var n=new Native(true)){var r=n.scan(true,false).toCompletableFuture().join();n.headers(0,2);rejects(r.verifyUnchanged());}
    }
    void actualRawArraysRemainImmutable()throws Exception{
        try(var n=new Native(true)){var r=n.scan(true,false).toCompletableFuture().join();var route=n.f.f.childRoute;var before=r.snapshots().get(route).raw();var export=r.snapshots().get(route).raw();export[0]^=1;assertArrayEquals(before,r.snapshots().get(route).raw());assertThrows(UnsupportedOperationException.class,()->r.snapshots().clear());}
    }    private static FoodActiveChildPickupDeathRecoveryReads.ReadCycle cycle(Native n){
        var a=new FoodActiveChildPickupDeathRecords.SourceAuthority(n.plan.sourceRetained()?FoodActiveChildPickupDeathRecords.SourceState.ORIGINAL:FoodActiveChildPickupDeathRecords.SourceState.DESTROYED,n.f.tx,n.plan.sourceReceipt(),n.plan.sourceImage(),n.plan.headHash());
        return FoodActiveChildPickupDeathRecoveryReads.beginCycle(n.directory,n.context,n.f.scope,n.worker,a,false,n.plan);
    }
    private static Throwable rootCause(CompletionStage<?> future){var e=assertThrows(CompletionException.class,()->future.toCompletableFuture().join());Throwable c=e;while(c.getCause()!=null)c=c.getCause();return c;}
    void lateTransientDiscardsOldResultAndReadsWholeDirectoryAgain()throws Exception{
        try(var n=new Native(true)){var cycle=cycle(n);var before=cycle.read().toCompletableFuture().join();n.worker.disk.put(new ChunkPos(0,0),bytes(root(0)));n.worker.generation++;
            n.worker.verifyErrors.add(new IllegalStateException("legacy-native-read-cut-changed"));var after=cycle.verify(before).toCompletableFuture().join();
            assertNotSame(before,after);assertEquals(2,n.worker.calls);assertEquals(2,cycle.attempts());assertFalse(after.sourcePresent());assertFalse(after.targetPresent());assertTrue(before.sourcePresent());assertNotEquals(before.evidence().scanDigest(),after.evidence().scanDigest());}
    }
    void initialAndLateRetriesShareThreeAttemptBudget()throws Exception{
        try(var n=new Native(true)){n.worker.readErrors.add(new IllegalStateException("legacy-native-pending-writes"));var cycle=cycle(n);var result=cycle.read().toCompletableFuture().join();assertEquals(2,cycle.attempts());
            var first=new IllegalStateException("legacy-native-read-cut-changed");var last=new IllegalStateException("legacy-native-read-cut-changed");n.worker.verifyErrors.add(first);n.worker.verifyErrors.add(last);
            assertSame(last,rootCause(cycle.verify(result)));assertEquals(3,cycle.attempts());assertEquals(3,n.worker.calls);}
    }
    void sessionChangesAndIoErrorsNeverRetry()throws Exception{
        try(var n=new Native(true)){var io=new java.io.IOException("actual-read-denied");n.worker.readErrors.add(io);var cycle=cycle(n);assertSame(io,rootCause(cycle.read()));assertEquals(1,cycle.attempts());assertEquals(1,n.worker.calls);}
        try(var n=new Native(true)){var cycle=cycle(n);var first=cycle.read().toCompletableFuture().join();n.worker.verifyErrors.add(new IllegalStateException("legacy-native-read-cut-changed"));n.worker.session=UUID.randomUUID();var failure=rootCause(cycle.verify(first));assertTrue(failure.getMessage().contains("worker-session-changed"));assertEquals(2,cycle.attempts());assertEquals(2,n.worker.calls);}
    }

    /** Real admission queue and forced protocol records; controlled write callbacks
     * test permission order, and are not claimed as native storage evidence. */
    private static final class DeathAdmission {
        final Fixture f=new Fixture();final FoodActiveChildPickupDeathPlan plan;
        final FoodActiveChildPickupDeathRecords.SourceAuthority authority;
        final FoodScatterAdmissionScope scope;final OrderedSaveAdmission queue;
        final Map<FoodEndpointSaveWitness.Route,Long> normalClosing;
        FoodActiveChildPickupDeathCaptureBoundary closing=FoodActiveChildPickupDeathCaptureBoundary.open();
        final Map<FoodScatterSaveEvidence.CaptureKey,EnumSet<FoodActiveChildPickupDeathRecords.Role>> intents=new HashMap<>();
        final byte[] terminalRaw;int writes;
        DeathAdmission(){
            f.prepared();f.commit();f.target();f.removal();f.absent();
            var dead=f.target(f.current().committed().targetAfter(),f.plan.targetAfterImage());dead.putFloat("Health",0);
            var context=FoodActiveChildPickupDeathContext.create(f.f.index,f.tx,f.current().committed().targetAfter(),f.plan.targetAfterImage(),f.targetBirth,FoodInventoryImage.canonicalBytes(dead,FoodTransactionWal.MAX_PAYLOAD_BYTES));
            var nativeRoot=new NbtCompound();nativeRoot.putIntArray("Position",new int[]{0,0});var peers=new NbtList();
            for(var child:f.f.plan.children())if(child.ledgerOrdinal()!=1&&child.spawned())peers.add(f.child(child));
            nativeRoot.put("Entities",peers);terminalRaw=bytes(nativeRoot);
            var projection=FoodEndpointSnapshot.capture(f.f.childRoute.dimension(),"entities",0,0,terminalRaw,false,f.scope);
            plan=FoodActiveChildPickupDeathPlan.create(f.f.index,UUID.randomUUID(),context,projection,f.f.next(),lookup);
            append(FoodTransactionWal.Kind.CHILD_PICKUP_DEATH_PREPARED,plan.encode());authority=f.f.index.childDeathSourceAuthority(f.tx);
            queue=new OrderedSaveAdmission(new OrderedSaveAdmission.Owner(f.worker,f.f.id.dimension(),"entities"),32,1024*1024,Runnable::run);
            // A prior normal queue is already durably drained at capture nine.
            for(int i=0;i<9;i++)queue.submit(new OrderedSaveAdmission.Chunk(0,0),f.tx,OrderedSaveAdmission.Kind.SNAPSHOT,terminalRaw,
                    c->CompletableFuture.completedFuture(OrderedSaveAdmission.Permit.forForced(c,f.f.index.sequence())),c->{writes++;return CompletableFuture.completedFuture(null);}).completion().toCompletableFuture().join();
            normalClosing=Map.of(f.f.childRoute,queue.status().lastSequence());assertEquals(9,normalClosing.get(f.f.childRoute));
            scope=new FoodScatterAdmissionScope(f.tx,f.admission,Set.of(f.f.childRoute),new FoodSourceRegistrationOwnerLifetime(),Runnable::run,(r,d)->{},System::nanoTime);
            scope.recordInitialCuts(normalClosing);scope.attachInitialFence(CompletableFuture.completedFuture(null));publish();
        }
        void append(FoodTransactionWal.Kind kind,byte[] payload){var event=FoodActiveChildPickupDeathRecords.event(plan,kind,payload);f.f.append(event.kind(),event.transactionId(),event.parentId(),event.payloadBytes());}
        void publish(){var boundary=closing;var forced=f.f.index;var claims=new HashMap<FoodScatterSaveEvidence.CaptureKey,Set<FoodActiveChildPickupDeathRecords.Role>>();intents.forEach((k,v)->claims.put(k,Set.copyOf(v)));
            scope.publishPolicy(new FoodScatterAdmissionScope.Policy(plan.requiredWalSequence(),false,(capture,key,b)->{
                var projection=FoodEndpointSnapshot.capture(f.f.id.dimension(),"entities",0,0,capture.payload(),false,f.scope);
                FoodActiveChildPickupDeathRuntimeFacts.requireAbsent(projection,plan.sourceUuid());FoodActiveChildPickupDeathRuntimeFacts.requireAbsent(projection,plan.targetUuid());
                if(!boundary.permits(key)||!claims.getOrDefault(key,Set.of()).containsAll(EnumSet.allOf(FoodActiveChildPickupDeathRecords.Role.class)))return FoodScatterAdmissionScope.Decision.waitForProof();
                return new FoodScatterAdmissionScope.Decision(FoodScatterAdmissionScope.Mode.FINAL,forced.sequence());
            }));scope.refresh();
        }
        OrderedSaveAdmission.Submission submit(){long watermark=f.f.index.sequence();return queue.submit(new OrderedSaveAdmission.Chunk(0,0),f.tx,OrderedSaveAdmission.Kind.SNAPSHOT,terminalRaw,
                c->scope.authorize(c,watermark),c->{writes++;return CompletableFuture.completedFuture(null);});}
        FoodScatterSaveEvidence.CaptureKey forceBoth(OrderedSaveAdmission.Capture actual){
            var observed=scope.captureFor(actual).orElseThrow();var key=observed.key();
            var source=FoodActiveChildPickupDeathRecords.Capture.source(plan,authority,key,f.f.index.childPickupDeath(f.tx).latestHash(),f.f.next());append(FoodTransactionWal.Kind.CHILD_PICKUP_DEATH_CAPTURE,source.encode());
            intents.computeIfAbsent(key,k->EnumSet.noneOf(FoodActiveChildPickupDeathRecords.Role.class)).add(FoodActiveChildPickupDeathRecords.Role.SOURCE);publish();
            var target=FoodActiveChildPickupDeathRecords.Capture.target(plan,key,f.f.index.childPickupDeath(f.tx).latestHash(),f.f.next());append(FoodTransactionWal.Kind.CHILD_PICKUP_DEATH_CAPTURE,target.encode());
            intents.get(key).add(FoodActiveChildPickupDeathRecords.Role.TARGET_ABSENCE);publish();return key;
        }
    }
    void normalFinalCutDoesNotBlockNewDeathWholeCapture(){
        var n=new DeathAdmission();var submitted=n.submit();assertEquals(10,submitted.capture().sequence());assertFalse(submitted.completion().toCompletableFuture().isDone());assertEquals(9,n.writes);
        var key=n.forceBoth(submitted.capture());submitted.completion().toCompletableFuture().join();assertEquals(10,n.writes);assertEquals(9,n.normalClosing.get(n.f.f.childRoute));
        var current=n.f.f.index.childPickupDeath(n.f.tx);assertEquals(key,current.latestCapture(FoodActiveChildPickupDeathRecords.Role.SOURCE).capture());assertEquals(key,current.latestCapture(FoodActiveChildPickupDeathRecords.Role.TARGET_ABSENCE).capture());
        assertEquals(planSequence(n),key.forcedJournalSequence());assertArrayEquals(n.terminalRaw,submitted.capture().payload());assertEquals(0,n.scope.pendingCaptures().size());
        var sourceProof=n.f.proof(key);var targetProof=new FoodScatterSaveEvidence.PositiveCapture(sourceProof.ownerSession(),UUID.randomUUID(),key,sourceProof.writeEpoch(),sourceProof.syncEpoch());var sharedFence=n.f.fence(sourceProof);
        var sourceSaved=FoodActiveChildPickupDeathRecords.SourceSaved.create(n.plan,current.latestCapture(FoodActiveChildPickupDeathRecords.Role.SOURCE),sourceProof,sharedFence,current.latestHash(),n.f.f.next());n.append(FoodTransactionWal.Kind.CHILD_PICKUP_DEATH_SOURCE_SAVED,sourceSaved.encode());
        current=n.f.f.index.childPickupDeath(n.f.tx);var targetAbsent=FoodActiveChildPickupDeathRecords.TargetAbsent.create(n.plan,current.latestCapture(FoodActiveChildPickupDeathRecords.Role.TARGET_ABSENCE),targetProof,sharedFence,current.latestHash(),n.f.f.next());n.append(FoodTransactionWal.Kind.CHILD_PICKUP_DEATH_TARGET_ABSENT,targetAbsent.encode());
        current=n.f.f.index.childPickupDeath(n.f.tx);var seal=FoodActiveChildPickupDeathRecords.Sealed.create(n.plan,current.latestSourceSaved(),current.latestTargetAbsent(),current.latestHash(),n.f.f.next());n.append(FoodTransactionWal.Kind.CHILD_PICKUP_DEATH_SEALED,seal.encode());
        assertTrue(n.f.f.index.childDeathVerifiedCurrent(n.f.tx));assertEquals(key,n.f.f.index.childPickupDeath(n.f.tx).latestSourceSaved().proof().capture());
        assertEquals(key,n.f.f.index.childPickupDeath(n.f.tx).latestTargetAbsent().proof().capture());assertEquals(9,n.normalClosing.get(n.f.f.childRoute));
    }
    private static long planSequence(DeathAdmission n){return n.plan.requiredWalSequence();}
    void deathOwnClosingCutStillBlocksLaterNativeSuffix(){
        var n=new DeathAdmission();var first=n.submit();var key=n.forceBoth(first.capture());first.completion().toCompletableFuture().join();
        n.closing=n.closing.close(Map.of(n.f.f.childRoute,key.captureSequence()));n.publish();var suffix=n.submit();
        assertEquals(11,suffix.capture().sequence());assertFalse(suffix.completion().toCompletableFuture().isDone());assertEquals(10,n.writes);assertEquals(1,n.scope.pendingCaptures().size());
        assertFalse(n.closing.permits(n.scope.captureFor(suffix.capture()).orElseThrow().key()));assertEquals(9,n.normalClosing.get(n.f.f.childRoute));
    }
    void deathClosingCutIsImmutableAndCannotBeReplaced(){
        var n=new DeathAdmission();var first=n.submit();var key=n.forceBoth(first.capture());first.completion().toCompletableFuture().join();
        var cut=new HashMap<FoodEndpointSaveWitness.Route,Long>();cut.put(n.f.f.childRoute,10L);var closed=n.closing.close(cut);cut.put(n.f.f.childRoute,99L);
        assertEquals(10,closed.cuts().get(n.f.f.childRoute));assertThrows(UnsupportedOperationException.class,()->closed.cuts().clear());
        assertThrows(IllegalStateException.class,()->closed.close(Map.of(n.f.f.childRoute,99L)));assertThrows(IllegalStateException.class,()->n.closing.close(Map.of()));
        assertTrue(closed.permits(key));assertEquals(9,n.normalClosing.get(n.f.f.childRoute));
    }

}
