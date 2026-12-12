package dev.zyzy.jev.city.durability;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.*;
import net.minecraft.registry.BuiltinRegistries;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.text.Text;
import net.minecraft.util.math.ChunkPos;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FoodScatterChildPickupRecoveryReadsTest {
    private void run(String name)throws Throwable{MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodScatterChildPickupRecoveryReadsChecks",name);}
    @Test void sameRouteReadsOneOriginalChunkAndClassifiesBothPhysicalLegs()throws Throwable{run("sameRouteReadsOneOriginalChunkAndClassifiesBothPhysicalLegs");}
    @Test void differentRoutesIncludeAnUnallocatedOriginalSourceAndKeepActualAfterReceipt()throws Throwable{run("differentRoutesIncludeAnUnallocatedOriginalSourceAndKeepActualAfterReceipt");}
    @Test void absentSourceAndBeforeTargetIsNeverReconstructedFromThePlan()throws Throwable{run("absentSourceAndBeforeTargetIsNeverReconstructedFromThePlan");}
    @Test void missingTargetAndUnknownImagesRemainErrors()throws Throwable{run("missingTargetAndUnknownImagesRemainErrors");}
    @Test void sourceFullOriginComponentsReceiptAndProvisionalStatusStayExact()throws Throwable{run("sourceFullOriginComponentsReceiptAndProvisionalStatusStayExact");}
    @Test void targetBirthAndRootLifeCannotBeReplacedByAnEqualInventory()throws Throwable{run("targetBirthAndRootLifeCannotBeReplacedByAnEqualInventory");}
    @Test void fullDirectoryDetectsOrdinaryDuplicateUuidsBeyondBothEndpointRoutes()throws Throwable{run("fullDirectoryDetectsOrdinaryDuplicateUuidsBeyondBothEndpointRoutes");}
    @Test void sourceAndTargetCannotMoveToUnprovedAllocatedRoutes()throws Throwable{run("sourceAndTargetCannotMoveToUnprovedAllocatedRoutes");}
    @Test void allocatedMissingReorderedOrIncompleteReadsNeverProveAbsence()throws Throwable{run("allocatedMissingReorderedOrIncompleteReadsNeverProveAbsence");}
    @Test void originalReadCutAndDirectoryAreRecheckedAfterTheOwnersDrain()throws Throwable{run("originalReadCutAndDirectoryAreRecheckedAfterTheOwnersDrain");}
    @Test void workerScopeAndForeignTaggedItemsCannotBeSilentlyIgnored()throws Throwable{run("workerScopeAndForeignTaggedItemsCannotBeSilentlyIgnored");}
    @Test void settledReadsCurrentConsumedInventoryAndFreshBaselineInsteadOfOldAfter()throws Throwable{run("settledReadsCurrentConsumedInventoryAndFreshBaselineInsteadOfOldAfter");}
    @Test void settledReadsFollowTheCurrentTargetRouteAcrossTheFullDirectory()throws Throwable{run("settledReadsFollowTheCurrentTargetRouteAcrossTheFullDirectory");}
    @Test void settledSourceAndTerminalTargetAreAbsentAcrossTheWholeTree()throws Throwable{run("settledSourceAndTerminalTargetAreAbsentAcrossTheWholeTree");}
    @Test void settledReadStillRejectsWrongCurrentTargetContextAndRootLife()throws Throwable{run("settledReadStillRejectsWrongCurrentTargetContextAndRootLife");}
}

/** Real MC NBT/inventory codecs and native directory/header discovery, with
 * controlled original worker read/cut hooks. No game, native write, API or permit. */
class FoodScatterChildPickupRecoveryReadsChecks {
    private static RegistryWrapper.WrapperLookup lookup;
    private static final long COMMIT = 22;
    static void initializeRegistries() {
        SharedConstants.createGameVersion(); Bootstrap.initialize(); lookup = BuiltinRegistries.createWrapperLookup();
    }
    private static FoodInventoryImage image(ItemStack... stacks) {
        return FoodInventoryImage.fromStacks(Arrays.asList(stacks), lookup);
    }
    private static byte[] bytes(NbtCompound n) {
        try { return FoodSaveAdmissionBridge.encodeNative(n); }
        catch (IOException bad) { throw new IllegalArgumentException(bad); }
    }
    private static String admissionDigest(OrderedSaveAdmission.Kind kind, byte[] raw) {
        try {
            var sha = MessageDigest.getInstance("SHA-256"); sha.update((byte) kind.ordinal());
            return HexFormat.of().formatHex(sha.digest(raw));
        } catch (java.security.NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
    }
    private static NbtList pos(double x, double y, double z) {
        var list = new NbtList(); list.add(NbtDouble.of(x)); list.add(NbtDouble.of(y)); list.add(NbtDouble.of(z)); return list;
    }
    private static NbtCompound root(NbtCompound... entities) {
        var n = new NbtCompound(); var list = new NbtList();
        for (var entity : entities) list.add(entity.copy());
        int x = 0, z = 0;
        if (entities.length > 0) {
            var position = entities[0].getList("Pos", 6);
            x = (int) Math.floor(position.getDouble(0)) >> 4;
            z = (int) Math.floor(position.getDouble(2)) >> 4;
        }
        n.putIntArray("Position", new int[]{x, z});
        n.put("Entities", list); return n;
    }
    private static NbtCompound ordinary(UUID uuid, double x) {
        var n = new NbtCompound(); n.putString("id", "minecraft:boat"); n.putUuid("UUID", uuid); n.put("Pos", pos(x, 64, 1.5)); return n;
    }
    private static NbtCompound nativeStack(FoodInventoryImage image, int slot) {
        return FoodInventoryImage.readCanonical(image.bytes(), FoodInventoryImage.MAX_BYTES).getList("slots", 10).getCompound(slot).getCompound("stack").copy();
    }
    private static final class IntentFixture {
        final UUID journal = UUID.randomUUID(), city = UUID.randomUUID(), scatter = UUID.randomUUID();
        final UUID admission = UUID.randomUUID(), worker = UUID.randomUUID(), witness = UUID.randomUUID();
        final FoodEndpointSaveWitness.Route sourceRoute = new FoodEndpointSaveWitness.Route("minecraft:overworld", "entities", 0, 0), targetRoute;
        final double targetX;
        final FoodInventoryImage sourceImage, targetBeforeImage, targetAfterImage;
        final FoodScatterItemOrigin origin;
        final FoodEndpointReceipt sourceReceipt, targetReceipt;
        final FoodEndpointBirth birth;
        final FoodScatterChildPickupPlan plan;
        final byte[] sourceBeforeRaw, targetBeforeRaw;
        IntentFixture(boolean sameRoute) {
            targetRoute = sameRoute ? sourceRoute : new FoodEndpointSaveWitness.Route(sourceRoute.dimension(), "entities", 1, 0);
            targetX = sameRoute ? 2.5 : 17.5;
            var cargo = new ItemStack(Items.CARROT, 5); cargo.set(DataComponentTypes.CUSTOM_NAME, Text.literal("original food"));
            sourceImage = image(cargo);
            var slots = new ArrayList<ItemStack>(Collections.nCopies(8, ItemStack.EMPTY));
            slots.set(6, cargo.copyWithCount(60)); slots.set(5, new ItemStack(Items.WHEAT_SEEDS, 3));
            targetBeforeImage = FoodInventoryImage.fromStacks(slots, lookup);
            targetAfterImage = FoodScatterWholePickup.targetAfter(sourceImage, targetBeforeImage, lookup).orElseThrow();
            var barrel = new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.BARREL, city, sourceRoute.dimension(), UUID.randomUUID(), UUID.randomUUID(), 1, 64, 1);
            origin = FoodScatterItemOrigin.provisional(journal, scatter, barrel, "a".repeat(64), FoodScatterItemOrigin.Role.INVENTORY_SPLIT, 1, UUID.randomUUID(), UUID.randomUUID(), sourceRoute, sourceImage.digest()).finalized("b".repeat(64), 10);
            sourceReceipt = FoodEndpointReceipt.create(journal, origin.itemIdentity(1, 64, 1), 0, scatter, null, FoodEndpointReceipt.Phase.ANCHOR, FoodEndpointReceipt.ZERO_HASH, sourceImage.digest(), 10);
            var targetId = new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.RESIDENT, city, sourceRoute.dimension(), UUID.randomUUID(), UUID.randomUUID(), (int) targetX, 64, 1);
            birth = FoodEndpointBirth.create(journal, targetId, UUID.randomUUID(), 2);
            targetReceipt = FoodEndpointReceipt.create(journal, targetId, 1, UUID.randomUUID(), UUID.randomUUID(), FoodEndpointReceipt.Phase.BASELINE, "c".repeat(64), targetBeforeImage.digest(), 12);
            var item = source(); var target = target(targetReceipt, targetBeforeImage);
            sourceBeforeRaw = bytes(sameRoute ? root(item, target) : root(item));
            targetBeforeRaw = sameRoute ? sourceBeforeRaw.clone() : bytes(root(target));
            plan = new FoodScatterChildPickupPlan(UUID.randomUUID(), UUID.randomUUID(), origin, sourceReceipt, sourceImage, image(ItemStack.EMPTY), sourceRoute, 1.5, 64, 1.5, birth, targetReceipt, targetBeforeImage, targetAfterImage, targetRoute, targetX, 64, 1.5, before(key(sourceRoute, sourceBeforeRaw, OrderedSaveAdmission.Kind.SNAPSHOT, 20, 1)), before(key(targetRoute, targetBeforeRaw, OrderedSaveAdmission.Kind.SNAPSHOT, 20, 1)), "jev-test", 1, 21);
            plan.requireNativeLayout(lookup);
        }
        FoodScatterGroupProjection.Scope scope() { return plan.sourceScope(); }
        FoodScatterSaveEvidence.CaptureKey key(FoodEndpointSaveWitness.Route route, byte[] raw, OrderedSaveAdmission.Kind kind, long force, long seq) {
            return new FoodScatterSaveEvidence.CaptureKey(admission, worker, route, seq, kind, raw.length, admissionDigest(kind, raw), FoodEndpointSaveWitness.snapshotDigest(raw), force);
        }
        FoodScatterChildPickupPlan.BeforeCapture before(FoodScatterSaveEvidence.CaptureKey key) {
            return new FoodScatterChildPickupPlan.BeforeCapture(new FoodScatterSaveEvidence.PositiveCapture(witness, UUID.randomUUID(), key, 1, 1), new FoodScatterSaveEvidence.FenceCut(admission, worker, key.route(), 1, 1, key.captureSequence()));
        }
        NbtCompound source() {
            var n = new NbtCompound(); n.putString("id", "minecraft:item"); n.putUuid("UUID", origin.childUuid()); n.put("Pos", pos(1.5, 64, 1.5));
            n.putShort("Health", (short) 5); n.putShort("PickupDelay", (short) 0); n.putShort("Age", (short) 100);
            n.put("Item", nativeStack(sourceImage, 0)); n.put(FoodScatterItemOrigin.TAG, origin.toNbt());
            n.put(FoodEndpointReceipt.TAG, sourceReceipt.toNbt()); n.putByteArray(FoodEndpointState.INVENTORY_TAG, sourceImage.bytes()); return n;
        }
        NbtCompound target(FoodEndpointReceipt receipt, FoodInventoryImage contents) {
            var n = new NbtCompound(); n.putString("id", "minecraft:villager"); n.putUuid("UUID", birth.identity().endpointId()); n.put("Pos", pos(targetX, 64, 1.5));
            n.putFloat("Health", 20); n.putShort("DeathTime", (short) 0); n.put(FoodEndpointReceipt.TAG, receipt.toNbt()); n.put(FoodEndpointBirth.TAG, birth.toNbt()); n.putByteArray(FoodEndpointState.INVENTORY_TAG, contents.bytes());
            var inventory = new NbtList(); var slots = FoodInventoryImage.readCanonical(contents.bytes(), FoodInventoryImage.MAX_BYTES).getList("slots", 10);
            for (var slot : slots) if (((NbtCompound) slot).contains("stack")) inventory.add(((NbtCompound) slot).getCompound("stack").copy());
            n.put("Inventory", inventory); return n;
        }
        NbtCompound afterTarget() { return target(plan.targetAfter(COMMIT), targetAfterImage); }
        FoodEndpointSnapshot.Projection checkTarget(NbtCompound raw) {
            var encoded = bytes(raw); return FoodScatterChildPickupCapture.targetAfter(plan, COMMIT, key(targetRoute, encoded, OrderedSaveAdmission.Kind.SNAPSHOT, COMMIT, 2), encoded, scope());
        }
        FoodEndpointSnapshot.Projection checkAbsent(NbtCompound raw) {
            var encoded = bytes(raw); var kind = raw.getList("Entities", 10).isEmpty() ? OrderedSaveAdmission.Kind.EMPTY_ENTITY_CHUNK : OrderedSaveAdmission.Kind.SNAPSHOT;
            return FoodScatterChildPickupCapture.sourceAbsent(plan, COMMIT, key(sourceRoute, encoded, kind, COMMIT, 3), encoded, scope());
        }
        FoodTransactionJournalIndex.ChildPickup removalAuthority() {
            var committed = FoodScatterChildPickupRecords.Committed.create(plan, COMMIT);
            byte[] mid = bytes(sourceRoute.equals(targetRoute) ? root(source(), afterTarget()) : root(afterTarget()));
            var originalKey = key(targetRoute, mid, OrderedSaveAdmission.Kind.SNAPSHOT, COMMIT, 2);
            var capture = FoodScatterChildPickupRecords.Capture.target(plan, committed, originalKey, committed.headHash(), 23);
            var proof = new FoodScatterSaveEvidence.PositiveCapture(witness, UUID.randomUUID(), originalKey, 2, 2);
            var fence = new FoodScatterSaveEvidence.FenceCut(admission, worker, targetRoute, 2, 2, 2);
            var saved = FoodScatterChildPickupRecords.TargetSaved.create(plan, committed, proof, fence, capture.headHash(), 24);
            var intent = FoodScatterChildPickupRecords.SourceIntent.create(plan, committed, saved, saved.headHash(), 25);
            return new FoodTransactionJournalIndex.ChildPickup(plan, committed, List.of(saved), intent, List.of(), List.of(capture), null, intent.headHash());
        }
        FoodEndpointSnapshot.Projection recover(FoodTransactionJournalIndex.ChildPickup authority, NbtCompound raw, long force) {
            byte[] encoded = bytes(raw);
            // Fresh boot namespaces differ from the immutable original plan's
            // saved proof. The real owner still verifies its current OPEN/cuts.
            var key = new FoodScatterSaveEvidence.CaptureKey(UUID.randomUUID(), UUID.randomUUID(), targetRoute, 1, OrderedSaveAdmission.Kind.SNAPSHOT, encoded.length, admissionDigest(OrderedSaveAdmission.Kind.SNAPSHOT, encoded), FoodEndpointSaveWitness.snapshotDigest(encoded), force);
            return FoodScatterChildPickupCapture.targetAfterRemovalIntent(authority, key, encoded, scope());
        }
    }

    private static final class Worker implements FoodScatterNativeReadAccess {
        final UUID session=UUID.randomUUID(); final Map<ChunkPos,byte[]> disk=new HashMap<>();
        String dimension="minecraft:overworld",type="entities"; long generation;
        boolean omitLast,reverse,failCut; int verifications; Runnable afterRead=()->{};List<ChunkPos> requested=List.of();
        public String jev$legacyDimension(){return dimension;} public String jev$legacyStorageType(){return type;}
        public CompletableFuture<Batch> jev$legacyReadPersisted(List<ChunkPos> positions){throw new AssertionError("ordinary cache/codec cannot stand for native scatter reads");}
        public CompletableFuture<Batch> jev$scatterReadPersisted(List<ChunkPos> positions){requested=List.copyOf(positions);var chunks=new ArrayList<ChunkRead>();for(var p:positions)chunks.add(new ChunkRead(p.x,p.z,disk.getOrDefault(p,new byte[0])));if(omitLast)chunks.removeLast();if(reverse)Collections.reverse(chunks);var batch=new Batch(session,generation,chunks);afterRead.run();return CompletableFuture.completedFuture(batch);}
        public CompletableFuture<Void> jev$legacyVerifyCut(UUID readSession,long writeGeneration){verifications++;return failCut||!session.equals(readSession)||generation!=writeGeneration?CompletableFuture.failedFuture(new IllegalStateException("controlled-original-worker-cut-changed")):CompletableFuture.completedFuture(null);}
    }
    private static NbtCompound chunk(int x,NbtCompound...nodes){var raw=new NbtCompound();raw.putIntArray("Position",new int[]{x,0});var list=new NbtList();for(var n:nodes)list.add(n);raw.put("Entities",list);return raw;}
    private static final class NativeFixture implements AutoCloseable {
        final Path root,entities;final IntentFixture facts;final Worker worker=new Worker();
        NativeFixture(boolean sameRoute)throws Exception{facts=new IntentFixture(sameRoute);root=Files.createTempDirectory("jev-child-pickup-read-").toAbsolutePath().normalize();entities=Files.createDirectory(root.resolve("entities"));setState(true,true);headers(sameRoute?new int[]{0}:new int[]{0,1});}
        void setState(boolean sourcePresent,boolean before){var target=facts.target(before?facts.targetReceipt:facts.plan.targetAfter(COMMIT),before?facts.targetBeforeImage:facts.targetAfterImage);
            if(facts.sourceRoute.equals(facts.targetRoute))worker.disk.put(new ChunkPos(0,0),bytes(sourcePresent?chunk(0,facts.source(),target):chunk(0,target)));
            else{worker.disk.put(new ChunkPos(0,0),sourcePresent?bytes(chunk(0,facts.source())):new byte[0]);worker.disk.put(new ChunkPos(1,0),bytes(chunk(1,target)));}}
        void headers(int...xs)throws Exception{var sorted=Arrays.stream(xs).sorted().distinct().toArray();var data=ByteBuffer.allocate((2+sorted.length)*4096);for(int i=0;i<sorted.length;i++)data.putInt(sorted[i]*4,((2+i)<<8)|1);Files.write(entities.resolve("r.0.0.mca"),data.array());}
        CompletionStage<FoodScatterChildPickupRecoveryReads.Result> scan(){return FoodScatterChildPickupRecoveryReads.scan(entities,facts.plan,facts.scope(),worker);}
        CompletionStage<FoodScatterChildPickupRecoveryReads.Result> settled(FoodScatterChildReproofRecords.Context context){return FoodScatterChildPickupRecoveryReads.scanSettled(entities,facts.plan,facts.scope(),worker,context);}
        public void close()throws Exception{try(var files=Files.walk(root)){for(var path:files.sorted(Comparator.reverseOrder()).toList()){var actual=path.toAbsolutePath().normalize();if(!actual.startsWith(root))throw new IllegalStateException("test-cleanup-outside-root");Files.delete(actual);}}}
    }
    private static Throwable rejected(CompletionStage<?> operation){var e=assertThrows(CompletionException.class,()->operation.toCompletableFuture().join());Throwable cause=e;while(cause.getCause()!=null)cause=cause.getCause();return cause;}
    private static void reason(CompletionStage<?> operation,String token){assertTrue(rejected(operation).getMessage().contains(token));}
    void sameRouteReadsOneOriginalChunkAndClassifiesBothPhysicalLegs()throws Exception{
        try(var f=new NativeFixture(true)){var before=f.scan().toCompletableFuture().join();assertTrue(before.sourcePresent());assertTrue(before.targetBefore());assertSame(before.source(),before.target());assertEquals(1,before.evidence().scannedChunks());assertEquals(f.worker.session,before.evidence().routes().getFirst().readSession());assertEquals(0,before.evidence().routes().getFirst().writeGeneration());assertEquals(1,f.worker.verifications);before.verifyUnchanged().toCompletableFuture().join();assertEquals(2,f.worker.verifications);
            byte[] original=before.source().raw();var borrowed=before.source().raw();borrowed[0]^=1;assertArrayEquals(original,before.source().raw());assertThrows(UnsupportedOperationException.class,()->before.snapshots().clear());
            f.setState(true,false);var mid=f.scan().toCompletableFuture().join();assertTrue(mid.sourcePresent());assertFalse(mid.targetBefore());assertEquals(f.facts.plan.targetAfter(COMMIT),mid.targetReceipt());
            f.setState(false,false);var done=f.scan().toCompletableFuture().join();assertFalse(done.sourcePresent());assertFalse(done.targetBefore());assertFalse(done.source().projection().entities().contains(f.facts.plan.sourceUuid()));}
    }
    void differentRoutesIncludeAnUnallocatedOriginalSourceAndKeepActualAfterReceipt()throws Exception{
        try(var f=new NativeFixture(false)){f.setState(false,false);f.headers(1);var result=f.scan().toCompletableFuture().join();assertFalse(result.sourcePresent());assertFalse(result.targetBefore());assertEquals(0,result.source().raw().length);assertEquals(List.of(new ChunkPos(0,0),new ChunkPos(1,0)),f.worker.requested);assertEquals(2,result.evidence().routes().size());assertEquals(f.facts.plan.targetAfter(COMMIT),result.targetReceipt());assertEquals(2,result.evidence().scannedChunks());}
    }
    void absentSourceAndBeforeTargetIsNeverReconstructedFromThePlan()throws Exception{
        for(boolean same:new boolean[]{true,false})try(var f=new NativeFixture(same)){f.setState(false,true);if(!same)f.headers(1);reason(f.scan(),"source-absent-target-before");}
    }
    void missingTargetAndUnknownImagesRemainErrors()throws Exception{
        try(var f=new NativeFixture(true)){f.worker.disk.put(new ChunkPos(0,0),bytes(chunk(0,f.facts.source())));reason(f.scan(),"target-or-route-missing");}
        try(var f=new NativeFixture(true)){var slots=new ArrayList<ItemStack>(Collections.nCopies(8,ItemStack.EMPTY));slots.set(0,new ItemStack(Items.CARROT));var unknown=FoodInventoryImage.fromStacks(slots,lookup);var claimed=FoodEndpointReceipt.create(f.facts.journal,f.facts.targetReceipt.identity(),f.facts.targetReceipt.revision(),f.facts.targetReceipt.operationId(),f.facts.targetReceipt.transactionId(),f.facts.targetReceipt.phase(),f.facts.targetReceipt.parentHash(),unknown.digest(),f.facts.targetReceipt.requiredWalSequence());f.worker.disk.put(new ChunkPos(0,0),bytes(chunk(0,f.facts.source(),f.facts.target(claimed,unknown))));reason(f.scan(),"target-before-or-after");}
    }
    void sourceFullOriginComponentsReceiptAndProvisionalStatusStayExact()throws Exception{
        try(var f=new NativeFixture(true)){var source=f.facts.source();source.getCompound("Item").putInt("count",4);f.worker.disk.put(new ChunkPos(0,0),bytes(chunk(0,source,f.facts.target(f.facts.targetReceipt,f.facts.targetBeforeImage))));rejected(f.scan());}
        try(var f=new NativeFixture(true)){var source=f.facts.source();source.put(FoodScatterItemOrigin.TAG,f.facts.origin.provisionalOrigin().toNbt());source.remove(FoodEndpointReceipt.TAG);source.remove(FoodEndpointState.INVENTORY_TAG);f.worker.disk.put(new ChunkPos(0,0),bytes(chunk(0,source,f.facts.target(f.facts.targetReceipt,f.facts.targetBeforeImage))));reason(f.scan(),"source-native-head");}
    }
    void targetBirthAndRootLifeCannotBeReplacedByAnEqualInventory()throws Exception{
        try(var f=new NativeFixture(true)){var target=f.facts.target(f.facts.targetReceipt,f.facts.targetBeforeImage);target.put(FoodEndpointBirth.TAG,FoodEndpointBirth.create(f.facts.journal,f.facts.birth.identity(),UUID.randomUUID(),2).toNbt());f.worker.disk.put(new ChunkPos(0,0),bytes(chunk(0,f.facts.source(),target)));rejected(f.scan());}
        try(var f=new NativeFixture(true)){var target=f.facts.target(f.facts.targetReceipt,f.facts.targetBeforeImage);target.putFloat("Health",Float.NaN);f.worker.disk.put(new ChunkPos(0,0),bytes(chunk(0,f.facts.source(),target)));reason(f.scan(),"target-life");}
        try(var f=new NativeFixture(true)){var boat=ordinary(UUID.randomUUID(),2.5);var passengers=new NbtList();passengers.add(f.facts.target(f.facts.targetReceipt,f.facts.targetBeforeImage));boat.put("Passengers",passengers);f.worker.disk.put(new ChunkPos(0,0),bytes(chunk(0,f.facts.source(),boat)));reason(f.scan(),"native-root");}
    }
    void fullDirectoryDetectsOrdinaryDuplicateUuidsBeyondBothEndpointRoutes()throws Exception{
        try(var f=new NativeFixture(true)){UUID id=UUID.randomUUID();f.worker.disk.put(new ChunkPos(0,0),bytes(chunk(0,f.facts.source(),f.facts.target(f.facts.targetReceipt,f.facts.targetBeforeImage),ordinary(id,2.5))));f.worker.disk.put(new ChunkPos(2,0),bytes(chunk(2,ordinary(UUID.randomUUID(),33.5))));f.headers(0,2);var complete=f.scan().toCompletableFuture().join();assertEquals(2,complete.snapshots().size());assertEquals(1,complete.evidence().routes().size());assertEquals(2,complete.evidence().scannedChunks());var foreignRoute=new FoodEndpointSaveWitness.Route("minecraft:overworld","entities",2,0);assertArrayEquals(f.worker.disk.get(new ChunkPos(2,0)),complete.snapshots().get(foreignRoute).raw());f.worker.disk.put(new ChunkPos(2,0),bytes(chunk(2,ordinary(id,33.5))));reason(f.scan(),"duplicate-native-uuid");assertEquals(List.of(new ChunkPos(0,0),new ChunkPos(2,0)),f.worker.requested);}
    }
    void sourceAndTargetCannotMoveToUnprovedAllocatedRoutes()throws Exception{
        try(var f=new NativeFixture(false)){var target=f.facts.target(f.facts.targetReceipt,f.facts.targetBeforeImage);target.put("Pos",pos(33.5,64,1.5));f.worker.disk.put(new ChunkPos(1,0),bytes(chunk(1)));f.worker.disk.put(new ChunkPos(2,0),bytes(chunk(2,target)));f.headers(0,1,2);reason(f.scan(),"target-route");}
        try(var f=new NativeFixture(false)){var source=f.facts.source();source.put("Pos",pos(33.5,64,1.5));f.worker.disk.put(new ChunkPos(0,0),bytes(chunk(0)));f.worker.disk.put(new ChunkPos(2,0),bytes(chunk(2,source)));f.headers(0,1,2);rejected(f.scan());}
    }
    void allocatedMissingReorderedOrIncompleteReadsNeverProveAbsence()throws Exception{
        try(var f=new NativeFixture(true)){f.headers(0,2);reason(f.scan(),"allocated-read-missing");}
        try(var f=new NativeFixture(false)){f.worker.reverse=true;reason(f.scan(),"read-position");}
        try(var f=new NativeFixture(false)){f.worker.omitLast=true;reason(f.scan(),"read-count");}
    }
    void originalReadCutAndDirectoryAreRecheckedAfterTheOwnersDrain()throws Exception{
        try(var f=new NativeFixture(true)){f.worker.failCut=true;reason(f.scan(),"controlled-original-worker-cut-changed");}
        try(var f=new NativeFixture(true)){var result=f.scan().toCompletableFuture().join();f.worker.generation++;reason(result.verifyUnchanged(),"controlled-original-worker-cut-changed");}
        try(var f=new NativeFixture(true)){var result=f.scan().toCompletableFuture().join();f.headers(0,2);reason(result.verifyUnchanged(),"directory-changed");}
        try(var f=new NativeFixture(true)){f.worker.afterRead=()->{try{f.headers(0,2);}catch(Exception e){throw new CompletionException(e);}};reason(f.scan(),"directory-changed");}
    }
    void workerScopeAndForeignTaggedItemsCannotBeSilentlyIgnored()throws Exception{
        try(var f=new NativeFixture(true)){f.worker.type="chunk";assertThrows(IllegalStateException.class,f::scan);f.worker.type="entities";f.worker.dimension="minecraft:the_nether";assertThrows(IllegalStateException.class,f::scan);}
        try(var f=new NativeFixture(true)){var foreign=new IntentFixture(true);f.worker.disk.put(new ChunkPos(0,0),bytes(chunk(0,f.facts.source(),f.facts.target(f.facts.targetReceipt,f.facts.targetBeforeImage),foreign.source())));rejected(f.scan());}
    }
    private static FoodScatterChildReproofRecords.Context context(IntentFixture f,FoodEndpointReceipt receipt,FoodInventoryImage image,FoodEndpointSaveWitness.Route route,boolean dead){return new FoodScatterChildReproofRecords.Context(f.plan.transactionId(),f.plan.headHash(),"d".repeat(64),40,receipt,image,f.birth,route,"e".repeat(64),dead?FoodScatterChildReproofRecords.TargetMode.SEALED_DEATH_NEGATIVE:FoodScatterChildReproofRecords.TargetMode.LIVE_POSITIVE,dead?"f".repeat(64):null);}
    private static FoodInventoryImage consumed(IntentFixture f){var stacks=new ArrayList<>(f.targetAfterImage.decodeStacks(lookup));for(int i=0;i<stacks.size();i++)if(!stacks.get(i).isEmpty()){stacks.set(i,stacks.get(i).copyWithCount(stacks.get(i).getCount()-1));break;}return FoodInventoryImage.fromStacks(stacks,lookup);}
    void settledReadsCurrentConsumedInventoryAndFreshBaselineInsteadOfOldAfter()throws Exception{
        try(var f=new NativeFixture(true)){var current=consumed(f.facts);var receipt=f.facts.plan.targetAfter(COMMIT);f.worker.disk.put(new ChunkPos(0,0),bytes(chunk(0,f.facts.target(receipt,current))));var ctx=context(f.facts,receipt,current,f.facts.targetRoute,false);var result=f.settled(ctx).toCompletableFuture().join();assertFalse(result.sourcePresent());assertFalse(result.targetBefore());assertEquals(receipt,result.targetReceipt());assertArrayEquals(current.bytes(),result.target().projection().endpoints().getFirst().image().bytes());assertFalse(Arrays.equals(current.bytes(),f.facts.targetAfterImage.bytes()));result.verifyUnchanged().toCompletableFuture().join();
            var baseline=FoodEndpointReceipt.create(f.facts.journal,receipt.identity(),receipt.revision()+1,UUID.randomUUID(),UUID.randomUUID(),FoodEndpointReceipt.Phase.BASELINE,receipt.headHash(),current.digest(),24);f.worker.disk.put(new ChunkPos(0,0),bytes(chunk(0,f.facts.target(baseline,current))));assertEquals(baseline,f.settled(context(f.facts,baseline,current,f.facts.targetRoute,false)).toCompletableFuture().join().targetReceipt());}
    }
    void settledReadsFollowTheCurrentTargetRouteAcrossTheFullDirectory()throws Exception{
        try(var f=new NativeFixture(false)){var route=new FoodEndpointSaveWitness.Route("minecraft:overworld","entities",2,0);var receipt=f.facts.plan.targetAfter(COMMIT);var actual=f.facts.target(receipt,f.facts.targetAfterImage);actual.put("Pos",pos(33.5,64,1.5));f.worker.disk.put(new ChunkPos(0,0),new byte[0]);f.worker.disk.put(new ChunkPos(1,0),bytes(chunk(1)));f.worker.disk.put(new ChunkPos(2,0),bytes(chunk(2,actual)));f.headers(1,2);var ctx=context(f.facts,receipt,f.facts.targetAfterImage,route,false);var result=f.settled(ctx).toCompletableFuture().join();assertEquals(List.of(new ChunkPos(0,0),new ChunkPos(1,0),new ChunkPos(2,0)),f.worker.requested);assertArrayEquals(f.worker.disk.get(new ChunkPos(2,0)),result.target().raw());assertEquals(3,result.snapshots().size());assertEquals(Set.of(f.facts.sourceRoute,route),result.evidence().routes().stream().map(FoodScatterSaveEvidence.RouteRead::route).collect(java.util.stream.Collectors.toSet()));}
    }
    void settledSourceAndTerminalTargetAreAbsentAcrossTheWholeTree()throws Exception{
        try(var f=new NativeFixture(true)){f.setState(false,false);var ctx=context(f.facts,f.facts.plan.targetAfter(COMMIT),f.facts.targetAfterImage,f.facts.targetRoute,false);var boat=ordinary(UUID.randomUUID(),33.5);var passengers=new NbtList();passengers.add(f.facts.source());boat.put("Passengers",passengers);f.worker.disk.put(new ChunkPos(2,0),bytes(chunk(2,boat)));f.headers(0,2);rejected(f.settled(ctx));}
        try(var f=new NativeFixture(true)){f.setState(true,false);reason(f.settled(context(f.facts,f.facts.plan.targetAfter(COMMIT),f.facts.targetAfterImage,f.facts.targetRoute,false)),"settled-source-present");}
        try(var f=new NativeFixture(true)){var prior=f.facts.plan.targetAfter(COMMIT);var receipt=FoodEndpointReceipt.create(f.facts.journal,prior.identity(),prior.revision()+1,UUID.randomUUID(),UUID.randomUUID(),FoodEndpointReceipt.Phase.DESTROYED,prior.headHash(),f.facts.targetAfterImage.digest(),24);var ctx=context(f.facts,receipt,f.facts.targetAfterImage,f.facts.targetRoute,true);f.worker.disk.put(new ChunkPos(0,0),new byte[0]);f.headers();var result=f.settled(ctx).toCompletableFuture().join();assertFalse(result.sourcePresent());assertFalse(result.targetBefore());assertEquals(receipt,result.targetReceipt());assertEquals(0,result.source().raw().length);result.verifyUnchanged().toCompletableFuture().join();
            var vehicle=ordinary(UUID.randomUUID(),33.5);var passengers=new NbtList();var target=f.facts.afterTarget();target.remove(FoodEndpointReceipt.TAG);target.remove(FoodEndpointBirth.TAG);target.remove(FoodEndpointState.INVENTORY_TAG);passengers.add(target);vehicle.put("Passengers",passengers);f.worker.disk.put(new ChunkPos(2,0),bytes(chunk(2,vehicle)));f.headers(2);reason(f.settled(ctx),"settled-dead-target-present");}
    }
    void settledReadStillRejectsWrongCurrentTargetContextAndRootLife()throws Exception{
        try(var f=new NativeFixture(true)){f.setState(false,false);var ctx=context(f.facts,f.facts.plan.targetAfter(COMMIT),consumed(f.facts),f.facts.targetRoute,false);reason(f.settled(ctx),"settled-target-head");}
        try(var f=new NativeFixture(true)){f.setState(false,false);var actual=f.facts.afterTarget();actual.putShort("DeathTime",(short)1);f.worker.disk.put(new ChunkPos(0,0),bytes(chunk(0,actual)));reason(f.settled(context(f.facts,f.facts.plan.targetAfter(COMMIT),f.facts.targetAfterImage,f.facts.targetRoute,false)),"target-life");}
        try(var f=new NativeFixture(true)){f.setState(false,false);var actual=f.facts.afterTarget();actual.put("Passengers",new NbtList());f.worker.disk.put(new ChunkPos(0,0),bytes(chunk(0,actual)));reason(f.settled(context(f.facts,f.facts.plan.targetAfter(COMMIT),f.facts.targetAfterImage,f.facts.targetRoute,false)),"native-root");}
    }
}
