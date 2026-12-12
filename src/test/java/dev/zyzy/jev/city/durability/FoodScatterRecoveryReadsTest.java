package dev.zyzy.jev.city.durability;

import java.nio.ByteBuffer;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.*;
import net.minecraft.registry.BuiltinRegistries;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.util.math.ChunkPos;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FoodScatterRecoveryReadsTest {
    private void run(String method)throws Throwable{MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodScatterRecoveryReadsChecks",method);}
    @Test void independentWorkersAndZeroGenerationRemainActualPerRouteEvidence()throws Throwable{run("independentWorkersAndZeroGenerationRemainActualPerRouteEvidence");}
    @Test void provisionalPersistedPresenceDoesNotPretendToBeFinalPositive()throws Throwable{run("provisionalPersistedPresenceDoesNotPretendToBeFinalPositive");}
    @Test void everyAllocatedHeaderIsReadAndWrongRouteChildIsRejected()throws Throwable{run("everyAllocatedHeaderIsReadAndWrongRouteChildIsRejected");}
    @Test void duplicateOrdinaryUuidAcrossHeadersCannotBeCalledChildAbsence()throws Throwable{run("duplicateOrdinaryUuidAcrossHeadersCannotBeCalledChildAbsence");}
    @Test void allocatedHeaderWithMissingNativeReadIsRejected()throws Throwable{run("allocatedHeaderWithMissingNativeReadIsRejected");}
    @Test void directoryHeaderChangeDuringNativeReadIsRejected()throws Throwable{run("directoryHeaderChangeDuringNativeReadIsRejected");}
    @Test void actualWorkerCutFailureRejectsInitialReadAndLateWrite()throws Throwable{run("actualWorkerCutFailureRejectsInitialReadAndLateWrite");}
    @Test void resultRechecksDirectoryAndDoesNotTreatCapturedResultAsPermanentProof()throws Throwable{run("resultRechecksDirectoryAndDoesNotTreatCapturedResultAsPermanentProof");}
    @Test void spawnFalseCandidateCannotAppearInActualPersistedPayload()throws Throwable{run("spawnFalseCandidateCannotAppearInActualPersistedPayload");}
    @Test void incompleteOrReorderedNativeBatchDoesNotProveAbsence()throws Throwable{run("incompleteOrReorderedNativeBatchDoesNotProveAbsence");}
}

/** Actual fixed-version item/NBT codecs and real header discovery, with controlled
 * original-worker read/cut hooks. These are not game or native region-write proofs. */
class FoodScatterRecoveryReadsChecks {
    private static RegistryWrapper.WrapperLookup lookup;
    static void initializeRegistries(){SharedConstants.createGameVersion();Bootstrap.initialize();lookup=BuiltinRegistries.createWrapperLookup();}
    private static final String HASH="a".repeat(64);
    private static byte[] bytes(NbtCompound n){try{return FoodSaveAdmissionBridge.encodeNative(n);}catch(java.io.IOException e){throw new IllegalArgumentException(e);}}
    private static FoodInventoryImage image(ItemStack...stacks){return FoodInventoryImage.fromStacks(Arrays.asList(stacks),lookup);}
    private static FoodInventoryImage empty(){return FoodInventoryImage.fromStacks(Collections.nCopies(27,ItemStack.EMPTY),lookup);}
    private static Throwable rejected(CompletionStage<?> operation){var error=assertThrows(CompletionException.class,()->operation.toCompletableFuture().join());Throwable cause=error;while(cause.getCause()!=null)cause=cause.getCause();return cause;}
    private static void reason(CompletionStage<?> operation,String token){assertTrue(rejected(operation).getMessage().contains(token));}

    private static final class Worker implements FoodScatterNativeReadAccess {
        final UUID session=UUID.randomUUID();final String type;
        final Map<ChunkPos,byte[]> disk=new HashMap<>();
        volatile long generation;volatile boolean failCut, omitLast, reverse;
        volatile Runnable afterRead=()->{};volatile List<ChunkPos> requested=List.of();int verifications;
        Worker(String type,long generation){this.type=type;this.generation=generation;}
        public String jev$legacyDimension(){return "minecraft:overworld";}
        public String jev$legacyStorageType(){return type;}
        public CompletableFuture<Batch> jev$legacyReadPersisted(List<ChunkPos> positions){throw new AssertionError("scatter must use the dedicated original-worker native codec");}
        public CompletableFuture<Batch> jev$scatterReadPersisted(List<ChunkPos> positions){
            requested=List.copyOf(positions);var chunks=new ArrayList<ChunkRead>();
            for(var pos:positions)chunks.add(new ChunkRead(pos.x,pos.z,disk.getOrDefault(pos,new byte[0])));
            if(omitLast&&!chunks.isEmpty())chunks.removeLast();if(reverse)Collections.reverse(chunks);
            var batch=new Batch(session,generation,chunks);afterRead.run();return CompletableFuture.completedFuture(batch);
        }
        public CompletableFuture<Void> jev$legacyVerifyCut(UUID readSession,long writeGeneration){
            verifications++;if(failCut||!session.equals(readSession)||writeGeneration!=generation)
                return CompletableFuture.failedFuture(new IllegalStateException("controlled-original-worker-cut-changed"));
            return CompletableFuture.completedFuture(null);
        }
    }
    private static final class Fixture implements AutoCloseable {
        final Path root,region,entities;
        final Worker chunks=new Worker("chunk",0),items=new Worker("entities",17);
        final FoodEndpointSaveWitness.Route sourceRoute=new FoodEndpointSaveWitness.Route("minecraft:overworld","chunk",0,0),childRoute=new FoodEndpointSaveWitness.Route("minecraft:overworld","entities",0,0);
        final FoodSourceScatterPlan plan;final FoodScatterGroupProjection.Scope scope;
        Fixture()throws Exception{this(true);}
        Fixture(boolean spawned)throws Exception{
            root=Files.createTempDirectory("jev-scatter-native-read-").toAbsolutePath().normalize();region=Files.createDirectory(root.resolve("region"));entities=Files.createDirectory(root.resolve("entities"));
            UUID journal=UUID.randomUUID(),op=UUID.randomUUID(),admission=UUID.randomUUID();
            var id=new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.BARREL,UUID.randomUUID(),sourceRoute.dimension(),UUID.randomUUID(),UUID.randomUUID(),8,64,8);
            var birth=FoodEndpointBirth.create(journal,id,UUID.randomUUID(),1);
            var stacks=new ArrayList<ItemStack>(Collections.nCopies(27,ItemStack.EMPTY));stacks.set(0,new ItemStack(Items.CARROT,5));var beforeImage=FoodInventoryImage.fromStacks(stacks,lookup);
            var before=FoodEndpointReceipt.create(journal,id,0,UUID.randomUUID(),null,FoodEndpointReceipt.Phase.ANCHOR,FoodEndpointReceipt.ZERO_HASH,beforeImage.digest(),2);
            var key=new FoodScatterSaveEvidence.CaptureKey(admission,UUID.randomUUID(),sourceRoute,1,OrderedSaveAdmission.Kind.SNAPSHOT,500,HASH,HASH,3);
            var proof=new FoodScatterSaveEvidence.PositiveCapture(UUID.randomUUID(),UUID.randomUUID(),key,1,1);
            var fence=new FoodScatterSaveEvidence.FenceCut(admission,key.workerGeneration(),sourceRoute,1,1,1);
            var childCut=new FoodScatterSaveEvidence.FenceCut(admission,UUID.randomUUID(),childRoute,1,0,0);
            var split=new FoodScatterObservation.Split(1,0,image(new ItemStack(Items.CARROT,5)),image(ItemStack.EMPTY),image(new ItemStack(Items.CARROT,5)),UUID.randomUUID(),8.5,64.25,8.5,childRoute,true,spawned);
            var observation=FoodScatterObservation.create(op,sourceRoute.dimension(),8,64,8,100,beforeImage,empty(),before,List.of(split));
            var loot=new FoodSourceScatterPlan.BlockLoot(271,UUID.randomUUID(),UUID.randomUUID(),image(new ItemStack(Items.BARREL)),8.5,64.25,8.5,childRoute,true,true);
            plan=new FoodSourceScatterPlan(op,10,birth,before,sourceRoute,proof,fence,List.of(fence,childCut),observation,List.of(UUID.randomUUID()),List.of(loot));
            scope=new FoodScatterGroupProjection.Scope(plan.children().stream().map(c->new FoodScatterGroupProjection.Member(c.provisionalOrigin(),c.finalOrigin(),c.finalReceipt(),c.image())).toList());
            chunks.disk.put(new ChunkPos(0,0),bytes(source()));items.disk.put(new ChunkPos(0,0),bytes(entityChunk(0,List.of(child(1,false)))));
            allocateHeaders(region,0);allocateEntityHeaders(0);
        }
        NbtCompound source(){var raw=new NbtCompound();raw.putInt("xPos",0);raw.putInt("zPos",0);var blocks=new NbtList();var barrel=new NbtCompound();barrel.putString("id","minecraft:barrel");barrel.putInt("x",8);barrel.putInt("y",64);barrel.putInt("z",8);barrel.put(FoodEndpointBirth.TAG,plan.sourceBirth().toNbt());barrel.put(FoodEndpointReceipt.TAG,plan.sourceBefore().toNbt());barrel.putByteArray(FoodEndpointState.INVENTORY_TAG,plan.sourceBeforeImage().bytes());var slots=new NbtList();var stack=FoodInventoryImage.readCanonical(plan.sourceBeforeImage().bytes(),FoodInventoryImage.MAX_BYTES).getList("slots",10).getCompound(0).getCompound("stack").copy();stack.putByte("Slot",(byte)0);slots.add(stack);barrel.put("Items",slots);blocks.add(barrel);raw.put("block_entities",blocks);return raw;}
        NbtCompound child(int ordinal,boolean fin){var child=plan.child(ordinal);var raw=ordinary(child.childUuid(),8.5);raw.putString("id","minecraft:item");raw.put(FoodScatterItemOrigin.TAG,(fin?child.finalOrigin():child.provisionalOrigin()).toNbt());raw.put("Item",FoodInventoryImage.readCanonical(child.image().bytes(),FoodInventoryImage.MAX_BYTES).getList("slots",10).getCompound(0).getCompound("stack").copy());if(fin){raw.put(FoodEndpointReceipt.TAG,child.finalReceipt().toNbt());raw.putByteArray(FoodEndpointState.INVENTORY_TAG,child.image().bytes());}return raw;}
        CompletionStage<FoodScatterRecoveryReads.Result> scan(){return FoodScatterRecoveryReads.scan(region,entities,plan,scope,chunks,items);}
        void allocateEntityHeaders(int...xs)throws Exception{var positions=new TreeSet<Integer>();positions.add(0);for(int x:xs)positions.add(x);allocateHeaders(entities,positions.stream().mapToInt(Integer::intValue).toArray());}
        void allocateHeaders(Path directory,int...xs)throws Exception{var data=ByteBuffer.allocate((2+xs.length)*4096);for(int i=0;i<xs.length;i++)data.putInt(xs[i]*4,((2+i)<<8)|1);Files.write(directory.resolve("r.0.0.mca"),data.array());}
        public void close()throws Exception{try(var files=Files.walk(root)){for(var path:files.sorted(Comparator.reverseOrder()).toList()){var target=path.toAbsolutePath().normalize();if(!target.startsWith(root))throw new IllegalStateException("test-cleanup-outside-root");Files.delete(target);}}}
    }
    private static NbtCompound ordinary(UUID id,double x){var raw=new NbtCompound();raw.putString("id","minecraft:pig");raw.putUuid("UUID",id);var pos=new NbtList();pos.add(NbtDouble.of(x));pos.add(NbtDouble.of(64.25));pos.add(NbtDouble.of(8.5));raw.put("Pos",pos);return raw;}
    private static NbtCompound entityChunk(int x,List<NbtCompound> nodes){var raw=new NbtCompound();raw.putIntArray("Position",new int[]{x,0});var entities=new NbtList();nodes.forEach(entities::add);raw.put("Entities",entities);return raw;}

    void independentWorkersAndZeroGenerationRemainActualPerRouteEvidence()throws Exception{
        try(var f=new Fixture()){var result=f.scan().toCompletableFuture().join();assertEquals(Set.of(1),result.persistedOrdinals());assertEquals(2,result.evidence().scannedChunks());assertEquals(f.plan.sourceBefore(),result.source().projection().endpoints().getFirst().receipt());
            var source=result.evidence().routes().stream().filter(r->r.route().equals(f.sourceRoute)).findFirst().orElseThrow();var child=result.evidence().routes().stream().filter(r->r.route().equals(f.childRoute)).findFirst().orElseThrow();assertEquals(f.chunks.session,source.readSession());assertEquals(0,source.writeGeneration());assertEquals(f.items.session,child.readSession());assertEquals(17,child.writeGeneration());assertNotEquals(source.readSession(),child.readSession());result.verifyUnchanged().toCompletableFuture().join();assertEquals(2,f.chunks.verifications);assertEquals(2,f.items.verifications);}
    }
    void provisionalPersistedPresenceDoesNotPretendToBeFinalPositive()throws Exception{
        try(var f=new Fixture()){f.items.disk.put(new ChunkPos(0,0),bytes(entityChunk(0,List.of(f.child(1,false),f.child(271,true)))));var result=f.scan().toCompletableFuture().join();assertEquals(Set.of(1,271),result.persistedOrdinals());var projected=result.snapshots().get(f.childRoute).projection().scatterItems();assertFalse(projected.items().get(f.plan.child(1).childUuid()).isFinal());assertTrue(projected.items().get(f.plan.child(271).childUuid()).isFinal());assertFalse(FoodScatterGroupProjection.matchesFinal(projected,f.scope));byte[] original=result.source().raw();var own=result.source().raw();own[0]^=1;assertArrayEquals(original,result.source().raw());assertThrows(UnsupportedOperationException.class,()->result.persistedOrdinals().clear());}
    }
    void everyAllocatedHeaderIsReadAndWrongRouteChildIsRejected()throws Exception{
        try(var f=new Fixture()){f.allocateEntityHeaders(1);var wrong=f.child(1,false);var pos=wrong.getList("Pos",6);pos.set(0,NbtDouble.of(24.5));f.items.disk.put(new ChunkPos(0,0),bytes(entityChunk(0,List.of())));f.items.disk.put(new ChunkPos(1,0),bytes(entityChunk(1,List.of(wrong))));reason(f.scan(),"food-scatter-group-projection-invalid");assertEquals(List.of(new ChunkPos(0,0),new ChunkPos(1,0)),f.items.requested);}
    }
    void duplicateOrdinaryUuidAcrossHeadersCannotBeCalledChildAbsence()throws Exception{
        try(var f=new Fixture()){f.allocateEntityHeaders(1);UUID id=UUID.randomUUID();f.items.disk.put(new ChunkPos(0,0),bytes(entityChunk(0,List.of(f.child(1,false),ordinary(id,8.5)))));f.items.disk.put(new ChunkPos(1,0),bytes(entityChunk(1,List.of(ordinary(id,24.5)))));reason(f.scan(),"duplicate-native-uuid");}
    }
    void allocatedHeaderWithMissingNativeReadIsRejected()throws Exception{try(var f=new Fixture()){f.allocateEntityHeaders(1);reason(f.scan(),"allocated-read-missing");}}
    void directoryHeaderChangeDuringNativeReadIsRejected()throws Exception{
        try(var f=new Fixture()){f.items.afterRead=()->{try{f.allocateEntityHeaders(1);}catch(Exception e){throw new CompletionException(e);}};reason(f.scan(),"directory-changed");}
    }
    void actualWorkerCutFailureRejectsInitialReadAndLateWrite()throws Exception{
        try(var f=new Fixture()){f.items.failCut=true;reason(f.scan(),"controlled-original-worker-cut-changed");}
        try(var f=new Fixture()){var result=f.scan().toCompletableFuture().join();f.items.generation++;reason(result.verifyUnchanged(),"controlled-original-worker-cut-changed");}
    }
    void resultRechecksDirectoryAndDoesNotTreatCapturedResultAsPermanentProof()throws Exception{
        try(var f=new Fixture()){var result=f.scan().toCompletableFuture().join();f.allocateEntityHeaders(1);reason(result.verifyUnchanged(),"directory-changed");}
    }
    void spawnFalseCandidateCannotAppearInActualPersistedPayload()throws Exception{try(var f=new Fixture(false)){reason(f.scan(),"unspawned-native-child");}}
    void incompleteOrReorderedNativeBatchDoesNotProveAbsence()throws Exception{
        try(var f=new Fixture()){f.items.omitLast=true;reason(f.scan(),"read-count");}
        try(var f=new Fixture()){f.allocateEntityHeaders(1);f.items.disk.put(new ChunkPos(1,0),bytes(entityChunk(1,List.of())));f.items.reverse=true;reason(f.scan(),"read-position");}
    }
}
