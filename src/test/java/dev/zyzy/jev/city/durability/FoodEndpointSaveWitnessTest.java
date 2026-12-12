package dev.zyzy.jev.city.durability;

import java.nio.file.Path;
import java.io.IOException;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtDouble;
import net.minecraft.nbt.NbtList;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;
import net.minecraft.world.storage.StorageKey;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;
import static dev.zyzy.jev.city.durability.FoodEndpointSaveWitness.*;

class FoodEndpointSaveWitnessTest {
    @TempDir Path root;
    private final Object owner = new Object();
    private final ChunkPos pos = new ChunkPos(0, 0);
    private final UUID endpoint = new UUID(1, 1), city = new UUID(2, 2), incarnation = new UUID(3, 3);
    private FoodEndpointReceipt receipt(FoodEndpointReceipt.Kind kind, long revision, FoodEndpointReceipt.Phase phase,
                                        UUID operation, FoodEndpointReceipt previous) {
        return FoodEndpointReceipt.create(new UUID(4, 4),
                new FoodEndpointReceipt.Identity(kind, city, "minecraft:overworld", endpoint, incarnation, 2, 64, 3),
                revision, operation, revision == 0 ? null : new UUID(5, 5), phase,
                previous == null ? FoodEndpointReceipt.ZERO_HASH : previous.headHash(), "a".repeat(64), revision + 1);
    }
    private FoodEndpointReceipt anchor(FoodEndpointReceipt.Kind kind) {
        return receipt(kind, 0, FoodEndpointReceipt.Phase.ANCHOR, new UUID(6, 6), null);
    }
    private NbtCompound resident(FoodEndpointReceipt receipt) {
        var node = new NbtCompound(); node.putString("id", "minecraft:villager"); node.putUuid("UUID", endpoint);
        var coordinates = new NbtList(); coordinates.add(NbtDouble.of(2)); coordinates.add(NbtDouble.of(64)); coordinates.add(NbtDouble.of(3));
        node.put("Pos", coordinates); node.put(FoodEndpointReceipt.TAG, receipt.toNbt());
        var image = new NbtCompound(); image.putInt("carrots", 3); node.put("jev_food_inventory_slots_v1", image);
        var list = new NbtList(); list.add(node); var chunk = new NbtCompound(); chunk.put("Entities", list);
        chunk.putIntArray("Position", new int[]{0, 0}); return chunk;
    }
    private NbtCompound barrel(FoodEndpointReceipt receipt) {
        var node = new NbtCompound(); node.putString("id", "minecraft:barrel");
        node.putInt("x", 2); node.putInt("y", 64); node.putInt("z", 3); node.put(FoodEndpointReceipt.TAG, receipt.toNbt());
        var items = new NbtList(); var item = new NbtCompound(); item.putString("id", "minecraft:carrot"); item.putInt("count", 5); items.add(item);
        node.put("Items", items); var nodes = new NbtList(); nodes.add(node);
        var chunk = new NbtCompound(); chunk.put("block_entities", nodes); return chunk;
    }
    private FoodEndpointBirth birth(FoodEndpointReceipt receipt){
        return FoodEndpointBirth.create(receipt.journalId(),receipt.identity(),UUID.randomUUID(),1);
    }
    private NbtCompound birthOnly(FoodEndpointBirth birth){
        var receipt=anchor(birth.identity().kind());
        var chunk=birth.identity().kind()==FoodEndpointReceipt.Kind.BARREL?barrel(receipt):resident(receipt);
        var node=chunk.getList(birth.identity().kind()==FoodEndpointReceipt.Kind.BARREL?"block_entities":"Entities",10).getCompound(0);
        node.remove(FoodEndpointReceipt.TAG);node.put(FoodEndpointBirth.TAG,birth.toNbt());return chunk;
    }
    private FoodBirthCancellation cancellation(FoodEndpointBirth birth){
        return FoodBirthCancellation.create(birth,UUID.randomUUID(),UUID.randomUUID(),birth.requiredWalSequence()+2);
    }
    private NbtCompound cancellationOnly(FoodBirthCancellation cancellation){
        var chunk=birthOnly(cancellation.birth());
        var node=chunk.getList(cancellation.identity().kind()==FoodEndpointReceipt.Kind.BARREL?"block_entities":"Entities",10).getCompound(0);
        node.remove(FoodEndpointBirth.TAG);node.put(FoodBirthCancellation.TAG,cancellation.toNbt());return chunk;
    }

    @Test void cancellationCodecBindsBothOperationsBirthAndPrepareSequenceAndReturnsIndependentNbt(){
        var birth=birth(anchor(FoodEndpointReceipt.Kind.BARREL));var marker=cancellation(birth);
        assertEquals(marker,FoodBirthCancellation.fromNbt(marker.toNbt()));
        assertEquals(birth.identity(),marker.identity());assertEquals(birth.journalId(),marker.journalId());
        var changed=marker.toNbt();changed.putUuid("operation",UUID.randomUUID());
        assertThrows(IllegalArgumentException.class,()->FoodBirthCancellation.fromNbt(changed));
        var changedCancel=marker.toNbt();changedCancel.putUuid("cancellationOperation",UUID.randomUUID());
        assertThrows(IllegalArgumentException.class,()->FoodBirthCancellation.fromNbt(changedCancel));
        var badBirth=marker.toNbt();badBirth.getCompound("birth").getCompound("identity").putUuid("incarnation",UUID.randomUUID());
        assertThrows(IllegalArgumentException.class,()->FoodBirthCancellation.fromNbt(badBirth));
        var unknown=marker.toNbt();unknown.putBoolean("addressReleased",true);
        assertThrows(IllegalArgumentException.class,()->FoodBirthCancellation.fromNbt(unknown));
        var wrongType=marker.toNbt();wrongType.putInt("requiredWalSequence",3);
        assertThrows(IllegalArgumentException.class,()->FoodBirthCancellation.fromNbt(wrongType));
        assertThrows(IllegalArgumentException.class,()->FoodBirthCancellation.create(birth,marker.cancellationOperation(),marker.operationId(),birth.requiredWalSequence()));
        assertThrows(IllegalArgumentException.class,()->FoodBirthCancellation.create(birth,marker.operationId(),marker.operationId(),3));
        assertThrows(IllegalArgumentException.class,()->FoodBirthCancellation.create(birth,birth.operationId(),marker.operationId(),3));
        assertEquals(marker,FoodBirthCancellation.fromNbt(marker.toNbt()));
    }
    @Test void cancellationProofRequiresSubmissionAckActualWriteForceSyncAndOwnerImageVerifier() throws Exception{
        var marker=cancellation(birth(anchor(FoodEndpointReceipt.Kind.RESIDENT)));var verified=new AtomicInteger();
        var fixture=new Fixture("entities",candidate->{
            verified.incrementAndGet();assertInstanceOf(CancellationPositive.class,candidate.target());
            assertNull(candidate.target().expected());assertNull(candidate.written().birth());assertNull(candidate.written().receipt());
            assertEquals(marker,candidate.written().cancellation());assertEquals(List.of(marker),candidate.submitted().originalCancellations());
            assertTrue(candidate.submitted().originalHeads().isEmpty());assertTrue(candidate.submitted().originalBirths().isEmpty());
            try{return FoodSaveAdmissionBridge.decode(candidate.written().endpointNbt().bytes()).getCompound("jev_food_inventory_slots_v1").getInt("carrots")==3;}
            catch(IOException invalid){throw new AssertionError(invalid);}
        });
        var watch=fixture.session.watchCancellationPositive(marker,fixture.route());var nativeNbt=cancellationOnly(marker);
        var submitted=submissionStarted(fixture,pos,nativeNbt);assertNotNull(submitted);
        var raw=new CompletableFuture<Void>();var acknowledged=submissionReturned(submitted,raw);
        var actual=beginWrite(fixture,pos,nativeNbt);assertNotNull(actual);regionWriting(fixture.file,fixture.path);endWrite(actual,true);
        fixture.sync(false);assertTrue(fixture.session.drain(64).isEmpty());assertEquals(0,verified.get());
        var afterAck=acknowledged.thenRun(()->fixture.sync(true));assertFalse(afterAck.toCompletableFuture().isDone());
        raw.complete(null);afterAck.toCompletableFuture().get(3,TimeUnit.SECONDS);
        var proof=fixture.session.drain(64);assertEquals(1,proof.size());assertEquals(watch,proof.getFirst().candidate().watchId());
        assertEquals("SYNCED",proof.getFirst().result());assertEquals(1,verified.get());
        fixture.sync(true);assertTrue(fixture.session.drain(64).isEmpty());
    }
    @Test void exactCancellationActualWriteCannotBorrowOldBirthSubmission(){
        var marker=cancellation(birth(anchor(FoodEndpointReceipt.Kind.BARREL)));var fixture=new Fixture("chunk",candidate->true);
        fixture.session.watchCancellationPositive(marker,fixture.route());
        var old=submissionStarted(fixture,pos,birthOnly(marker.birth()));var future=new CompletableFuture<Void>();submissionReturned(old,future);
        var actual=beginWrite(fixture,pos,cancellationOnly(marker));regionWriting(fixture.file,fixture.path);endWrite(actual,true);
        future.complete(null);fixture.sync(true);assertTrue(fixture.session.drain(64).isEmpty());
        fixture.write(cancellationOnly(marker),true);fixture.sync(true);assertEquals(1,fixture.session.drain(64).size());
    }
    @Test void missingOrOtherCancellationCannotProveExpectedMarkerAndOwnerMayRejectCurrentImage(){
        var marker=cancellation(birth(anchor(FoodEndpointReceipt.Kind.BARREL)));var fixture=new Fixture("chunk",candidate->false);
        fixture.session.watchCancellationPositive(marker,fixture.route());fixture.write(birthOnly(marker.birth()),true);fixture.sync(true);
        assertTrue(fixture.session.drain(64).isEmpty());
        var other=FoodBirthCancellation.create(marker.birth(),marker.cancellationOperation(),UUID.randomUUID(),marker.requiredWalSequence());
        fixture.write(cancellationOnly(other),true);fixture.sync(true);assertTrue(fixture.session.drain(64).isEmpty());
        fixture.write(cancellationOnly(marker),true);fixture.sync(true);
        assertEquals("WAL_OR_IMAGE_REJECTED",fixture.session.drain(64).getFirst().result());
    }
    @Test void cancellationProjectionRejectsOldBirthCoexistenceWithoutErasingFailure(){
        var marker=cancellation(birth(anchor(FoodEndpointReceipt.Kind.BARREL)));var fixture=new Fixture("chunk",candidate->true);
        fixture.session.watchCancellationPositive(marker,fixture.route());var shadowed=cancellationOnly(marker);
        shadowed.getList("block_entities",10).getCompound(0).put(FoodEndpointBirth.TAG,marker.birth().toNbt());
        assertNull(submissionStarted(fixture,pos,shadowed));assertTrue(fixture.session.status().blocked());
        assertTrue(fixture.session.drain(64).isEmpty());assertEquals(0,fixture.session.requestSync());
    }
    @Test void cancellationProjectionRejectsFinancialHeadAndWrongNativeIdentity(){
        var receipt=anchor(FoodEndpointReceipt.Kind.RESIDENT);var marker=cancellation(birth(receipt));var fixture=new Fixture("entities",candidate->true);
        fixture.session.watchCancellationPositive(marker,fixture.route());var shadowed=cancellationOnly(marker);
        shadowed.getList("Entities",10).getCompound(0).put(FoodEndpointReceipt.TAG,receipt.toNbt());
        assertNull(beginWrite(fixture,pos,shadowed));assertTrue(fixture.session.status().blocked());
        assertTrue(fixture.session.drain(64).isEmpty());
        assertThrows(IllegalArgumentException.class,()->new CancellationPositive(marker,new Route("minecraft:overworld","chunk",0,0)));
    }
    @Test void malformedCancellationAndWrongActualEndpointCannotBecomeAWriteWitness(){
        var marker=cancellation(birth(anchor(FoodEndpointReceipt.Kind.BARREL)));var fixture=new Fixture("chunk",candidate->true);
        fixture.session.watchCancellationPositive(marker,fixture.route());var wrong=cancellationOnly(marker);
        wrong.getList("block_entities",10).getCompound(0).putInt("x",3);
        assertNull(beginWrite(fixture,pos,wrong));assertTrue(fixture.session.status().blocked());
        var badHash=marker.toNbt();badHash.putString("headHash","0".repeat(64));
        assertThrows(IllegalArgumentException.class,()->FoodBirthCancellation.fromNbt(badHash));
    }

    /** Hook fixtures exercise the real correlator; they are not filesystem force or game proof. */
    @Test void birthOnlyRequiresSubmissionFutureActualWriteForceSyncAndOwnerVerifier() {
        var birth=birth(anchor(FoodEndpointReceipt.Kind.BARREL));var verified=new AtomicInteger();
        var fixture=new Fixture("chunk",candidate->{
            verified.incrementAndGet();assertInstanceOf(BirthPositive.class,candidate.target());
            assertNull(candidate.target().expected());assertNull(candidate.written().receipt());
            assertEquals(birth,candidate.written().birth());assertEquals(birth.identity(),candidate.written().identity());
            assertEquals(List.of(birth),candidate.submitted().originalBirths());assertTrue(candidate.submitted().originalHeads().isEmpty());return true;
        });
        var watch=fixture.session.watchBirthPositive(birth,fixture.route());var future=fixture.write(birthOnly(birth),false);
        fixture.sync(true);assertTrue(fixture.session.drain(64).isEmpty());assertEquals(0,verified.get());
        future.complete(null);fixture.sync(false);assertEquals(0,verified.get());
        var proofs=fixture.session.drain(64);assertEquals(1,proofs.size());assertEquals(watch,proofs.getFirst().candidate().watchId());
        assertEquals("SYNCED",proofs.getFirst().result());assertEquals(1,verified.get());
        fixture.sync(true);assertTrue(fixture.session.drain(64).isEmpty());
    }
    @Test void birthWriteWithoutForceOrActualSyncNeverProducesBirthProof() {
        var birth=birth(anchor(FoodEndpointReceipt.Kind.RESIDENT));var fixture=new Fixture("entities",candidate->true);
        fixture.session.watchBirthPositive(birth,fixture.route());fixture.write(birthOnly(birth),true);
        long ticket=barrierStarted(fixture,true);regionForced(fixture.file,fixture.path,true);
        barrierCompleted(fixture,true,ticket,null);assertTrue(fixture.session.drain(64).isEmpty());
        fixture.file=new Object();fixture.write(birthOnly(birth),true);fixture.sync(false);assertTrue(fixture.session.drain(64).isEmpty());
        fixture.sync(true);assertEquals("SYNCED",fixture.session.drain(64).getFirst().result());
    }
    @Test void birthWatchRejectsMissingChangedOperationAndChangedIncarnation() {
        var receipt=anchor(FoodEndpointReceipt.Kind.BARREL);var expected=birth(receipt);var fixture=new Fixture("chunk",candidate->true);
        fixture.session.watchBirthPositive(expected,fixture.route());fixture.write(barrel(receipt),true);fixture.sync(true);
        assertTrue(fixture.session.drain(64).isEmpty());
        var changed=FoodEndpointBirth.create(expected.journalId(),expected.identity(),UUID.randomUUID(),expected.requiredWalSequence());
        fixture.write(birthOnly(changed),true);fixture.sync(true);assertTrue(fixture.session.drain(64).isEmpty());
        var id=expected.identity();var replacement=new FoodEndpointReceipt.Identity(id.kind(),id.cityId(),id.dimension(),id.endpointId(),UUID.randomUUID(),id.x(),id.y(),id.z());
        changed=FoodEndpointBirth.create(expected.journalId(),replacement,expected.operationId(),expected.requiredWalSequence());
        fixture.write(birthOnly(changed),true);fixture.sync(true);assertTrue(fixture.session.drain(64).isEmpty());assertFalse(fixture.session.status().blocked());
    }
    @Test void exactBirthActualWriteCannotBorrowAnOldSubmissionWithoutThatBirth() {
        var receipt=anchor(FoodEndpointReceipt.Kind.BARREL);var expected=birth(receipt);var fixture=new Fixture("chunk",candidate->true);
        fixture.session.watchBirthPositive(expected,fixture.route());
        var old=submissionStarted(fixture,pos,barrel(receipt));var future=new CompletableFuture<Void>();submissionReturned(old,future);
        var context=beginWrite(fixture,pos,birthOnly(expected));regionWriting(fixture.file,fixture.path);endWrite(context,true);
        future.complete(null);fixture.sync(true);assertTrue(fixture.session.drain(64).isEmpty());
        fixture.write(birthOnly(expected),true);fixture.sync(true);assertEquals(1,fixture.session.drain(64).size());
    }
    @Test void financialPositiveCannotUseBirthOnlyAndDualFactsProduceDistinctTypedProofs() {
        var receipt=anchor(FoodEndpointReceipt.Kind.RESIDENT);var expected=birth(receipt);var fixture=new Fixture("entities",candidate->true);
        fixture.session.watchPositive(receipt,fixture.route());fixture.write(birthOnly(expected),true);fixture.sync(true);
        assertTrue(fixture.session.drain(64).isEmpty());
        fixture.session.watchBirthPositive(expected,fixture.route());var both=resident(receipt);
        both.getList("Entities",10).getCompound(0).put(FoodEndpointBirth.TAG,expected.toNbt());
        fixture.write(both,true);fixture.sync(true);var proofs=fixture.session.drain(64);assertEquals(2,proofs.size());
        assertEquals(1,proofs.stream().filter(proof->proof.candidate().target() instanceof BirthPositive).count());
        assertEquals(1,proofs.stream().filter(proof->proof.candidate().target() instanceof Positive).count());
        for(var proof:proofs){assertEquals(receipt,proof.candidate().written().receipt());assertEquals(expected,proof.candidate().written().birth());}
    }
    @Test void malformedBirthIsNotSilentlySkipped() {
        var expected=birth(anchor(FoodEndpointReceipt.Kind.BARREL));var fixture=new Fixture("chunk",candidate->true);
        fixture.session.watchBirthPositive(expected,fixture.route());var malformed=birthOnly(expected);
        malformed.getList("block_entities",10).getCompound(0).putString(FoodEndpointBirth.TAG,"corrupt");
        assertNull(submissionStarted(fixture,pos,malformed));assertTrue(fixture.session.status().blocked());
        assertTrue(fixture.session.drain(64).isEmpty());
    }
    @Test void birthAndReceiptWithDifferentScopeCannotShareAnEndpointHead() {
        var receipt=anchor(FoodEndpointReceipt.Kind.BARREL);var expected=birth(receipt);var fixture=new Fixture("chunk",candidate->true);
        fixture.session.watchBirthPositive(expected,fixture.route());var malformed=barrel(receipt);
        var alien=FoodEndpointBirth.create(UUID.randomUUID(),expected.identity(),expected.operationId(),1);
        malformed.getList("block_entities",10).getCompound(0).put(FoodEndpointBirth.TAG,alien.toNbt());
        assertNull(beginWrite(fixture,pos,malformed));assertTrue(fixture.session.status().blocked());
        assertTrue(fixture.session.drain(64).isEmpty());
    }
    @Test void birthPassengerUsesActualRootChunkWhileWrongNativeIdentityIsRejected() {
        var expected=birth(anchor(FoodEndpointReceipt.Kind.RESIDENT));var fixture=new Fixture("entities",candidate->true);
        fixture.session.watchBirthPositive(expected,fixture.route());var node=birthOnly(expected).getList("Entities",10).getCompound(0);
        var coordinates=new NbtList();coordinates.add(NbtDouble.of(35));coordinates.add(NbtDouble.of(64));coordinates.add(NbtDouble.of(3));node.put("Pos",coordinates);
        var vehicle=new NbtCompound();vehicle.putString("id","minecraft:boat");vehicle.putUuid("UUID",UUID.randomUUID());
        var passengers=new NbtList();passengers.add(node);vehicle.put("Passengers",passengers);
        var nodes=new NbtList();nodes.add(vehicle);var chunk=new NbtCompound();chunk.putIntArray("Position",new int[]{0,0});chunk.put("Entities",nodes);
        fixture.write(chunk,true);fixture.sync(true);assertEquals(1,fixture.session.drain(64).size());
        var wrong=birthOnly(expected);wrong.getList("Entities",10).getCompound(0).putUuid("UUID",UUID.randomUUID());
        assertNull(beginWrite(fixture,pos,wrong));assertTrue(fixture.session.status().blocked());
    }
    private final class Fixture implements DurabilityStorageAccess.Worker {
        final Object storage = new Object(); Object file = new Object();
        final String type; final Path path; final Session session;
        Fixture(String type, CoverageVerifier verifier) {
            this.type = type; path = root.resolve(type).resolve("r.0.0.mca");
            register(this, storage, new StorageKey("test", World.OVERWORLD, type), path.getParent());
            session = open(owner, root, verifier);
        }
        Route route() { return new Route("minecraft:overworld", type, 0, 0); }
        CompletableFuture<Void> write(NbtCompound nbt, boolean completeFuture) {
            var submitted = submissionStarted(this, pos, nbt); assertNotNull(submitted);
            var future = new CompletableFuture<Void>(); submissionReturned(submitted, future);
            var context = beginWrite(this, pos, nbt); assertNotNull(context);
            regionWriting(file, path); endWrite(context, true);
            if (completeFuture) future.complete(null); return future;
        }
        void sync(boolean force) {
            long ticket = barrierStarted(this, true); assertTrue(ticket > 0);
            if (force) regionForced(file, path, true);
            storageSynced(storage); barrierCompleted(this, true, ticket, null);
        }
        @Override public CompletableFuture<Void> jev$sync() { sync(true); return CompletableFuture.completedFuture(null); }
    }

    private FoodInventoryImage retirementImage(int carrots) {
        var n=new NbtCompound();n.putInt("schema",1);n.putInt("size",8);var slots=new NbtList();
        for(int i=0;i<8;i++){var slot=new NbtCompound();if(i==0){var stack=new NbtCompound();stack.putString("id","minecraft:carrot");stack.putInt("count",carrots);slot.put("stack",stack);}else slot.putBoolean("empty",true);slots.add(slot);}
        n.put("slots",slots);return FoodInventoryImage.fromBytes(FoodInventoryImage.canonicalBytes(n,FoodInventoryImage.MAX_BYTES));
    }
    private RetirementPositive retirementTarget(Fixture fixture) {
        var anchor=anchor(FoodEndpointReceipt.Kind.RESIDENT);
        var r=receipt(FoodEndpointReceipt.Kind.RESIDENT,1,FoodEndpointReceipt.Phase.APPLIED,new UUID(80,80),anchor);
        return new RetirementPositive(birth(r),r,retirementImage(3),fixture.route(),endpoint,new UUID(81,81),"b".repeat(64));
    }
    private NbtCompound retirementChunk(RetirementPositive target,FoodInventoryImage image,boolean marked) {
        var chunk=resident(target.expected());var node=chunk.getList("Entities",10).getCompound(0);
        node.put(FoodEndpointBirth.TAG,target.birth().toNbt());node.putByteArray(FoodEndpointState.INVENTORY_TAG,image.bytes());
        var slots=FoodInventoryImage.readCanonical(image.bytes(),FoodInventoryImage.MAX_BYTES).getList("slots",10);var inventory=new NbtList();
        for(int i=0;i<8;i++)if(slots.getCompound(i).contains("stack"))inventory.add(slots.getCompound(i).getCompound("stack").copy());
        node.put("Inventory",inventory);
        if(marked)node.put(FoodResidentMigrationMarker.TAG,new FoodResidentMigrationMarker(target.birth(),target.expected(),target.rootUuid(),target.migrationOperation(),2,"c".repeat(64)).toNbt());
        return chunk;
    }
    @Test void retirementPositiveRequiresOriginalAckActualWriteForceSyncAndExactMarkerlessImage() {
        var verified=new AtomicInteger();var fixture=new Fixture("entities",candidate->{verified.incrementAndGet();assertInstanceOf(RetirementPositive.class,candidate.target());assertNull(candidate.written().migration());return true;});
        var target=retirementTarget(fixture);var watch=fixture.session.watchRetirementPositive(target);
        var pending=fixture.write(retirementChunk(target,target.currentImage(),false),false);fixture.sync(true);
        assertTrue(fixture.session.drain(64).isEmpty());assertEquals(0,verified.get());pending.complete(null);fixture.sync(false);
        var proof=fixture.session.drain(64);assertEquals(1,proof.size());assertEquals(watch,proof.getFirst().candidate().watchId());assertEquals("SYNCED",proof.getFirst().result());
        assertEquals(target,proof.getFirst().candidate().target());assertEquals(1,verified.get());
        assertEquals(proof.getFirst().candidate().actualSnapshot().digest(),proof.getFirst().candidate().submitted().snapshotDigest());
        fixture.session.close();
    }
    @Test void retirementPositiveRejectsActualOldMarkerEvenWhenOrdinaryPositiveConfirms() {
        var fixture=new Fixture("entities",candidate->true);var target=retirementTarget(fixture);
        var cleanWatch=fixture.session.watchRetirementPositive(target);var ordinaryWatch=fixture.session.watchPositive(target.expected(),fixture.route());
        fixture.write(retirementChunk(target,target.currentImage(),true),true);fixture.sync(true);
        var proof=fixture.session.drain(64);assertEquals(1,proof.size());assertEquals(ordinaryWatch,proof.getFirst().candidate().watchId());
        assertInstanceOf(Positive.class,proof.getFirst().candidate().target());assertNotEquals(cleanWatch,proof.getFirst().candidate().watchId());fixture.session.close();
    }
    @Test void retirementPositiveRejectsOriginalOldMarkerDespiteMarkerlessActualWrite() {
        var fixture=new Fixture("entities",candidate->true);var target=retirementTarget(fixture);fixture.session.watchRetirementPositive(target);
        var original=submissionStarted(fixture,pos,retirementChunk(target,target.currentImage(),true));assertNotNull(original);
        var future=new CompletableFuture<Void>();submissionReturned(original,future);
        var actual=beginWrite(fixture,pos,retirementChunk(target,target.currentImage(),false));assertNotNull(actual);regionWriting(fixture.file,fixture.path);endWrite(actual,true);
        future.complete(null);fixture.sync(true);assertTrue(fixture.session.drain(64).isEmpty());fixture.session.close();
    }
    @Test void retirementPositiveAllowsAnotherIdentityMigrationMarkerInSameOriginalChunk() {
        var fixture=new Fixture("entities",candidate->true);var target=retirementTarget(fixture);fixture.session.watchRetirementPositive(target);
        var chunk=retirementChunk(target,target.currentImage(),false);var otherId=new UUID(90,90);
        var identity=new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.RESIDENT,city,"minecraft:overworld",otherId,new UUID(91,91),2,64,3);
        var r=FoodEndpointReceipt.create(target.expected().journalId(),identity,1,new UUID(92,92),new UUID(93,93),FoodEndpointReceipt.Phase.APPLIED,FoodEndpointReceipt.ZERO_HASH,"a".repeat(64),2);
        var b=FoodEndpointBirth.create(r.journalId(),identity,new UUID(94,94),1);
        var node=chunk.getList("Entities",10).getCompound(0).copy();node.putUuid("UUID",otherId);node.put(FoodEndpointReceipt.TAG,r.toNbt());node.put(FoodEndpointBirth.TAG,b.toNbt());
        node.put(FoodResidentMigrationMarker.TAG,new FoodResidentMigrationMarker(b,r,otherId,new UUID(95,95),2,"d".repeat(64)).toNbt());chunk.getList("Entities",10).add(node);
        fixture.write(chunk,true);fixture.sync(true);var proof=fixture.session.drain(64);assertEquals(1,proof.size());assertInstanceOf(RetirementPositive.class,proof.getFirst().candidate().target());
        assertEquals(1,proof.getFirst().candidate().submitted().originalMarkers().size());assertEquals(otherId,proof.getFirst().candidate().submitted().originalMarkers().getFirst().rootUuid());fixture.session.close();
    }
    @Test void retirementPositiveRejectsDifferentCompleteCurrentImageWithoutRejectingOrdinaryPositive() {
        var fixture=new Fixture("entities",candidate->true);var target=retirementTarget(fixture);fixture.session.watchRetirementPositive(target);
        var ordinary=fixture.session.watchPositive(target.expected(),fixture.route());fixture.write(retirementChunk(target,retirementImage(4),false),true);fixture.sync(true);
        var proof=fixture.session.drain(64);assertEquals(1,proof.size());assertEquals(ordinary,proof.getFirst().candidate().watchId());fixture.session.close();
    }
    @Test void retirementPositiveRejectsNativeInventoryThatContradictsItsExactMirror() {
        var fixture=new Fixture("entities",candidate->true);var target=retirementTarget(fixture);fixture.session.watchRetirementPositive(target);
        var chunk=retirementChunk(target,target.currentImage(),false);chunk.getList("Entities",10).getCompound(0).getList("Inventory",10).getCompound(0).putInt("count",4);
        fixture.write(chunk,true);fixture.sync(true);assertTrue(fixture.session.drain(64).isEmpty());fixture.session.close();
    }
    @Test void retirementTargetRejectsWrongRootOperationPlanHashAndNonAppliedHead() {
        var fixture=new Fixture("entities",candidate->true);var t=retirementTarget(fixture);
        assertThrows(IllegalArgumentException.class,()->new RetirementPositive(t.birth(),t.expected(),t.currentImage(),t.route(),UUID.randomUUID(),t.migrationOperation(),t.retirementPlanHash()));
        assertThrows(IllegalArgumentException.class,()->new RetirementPositive(t.birth(),t.expected(),t.currentImage(),t.route(),t.rootUuid(),t.expected().operationId(),t.retirementPlanHash()));
        assertThrows(IllegalArgumentException.class,()->new RetirementPositive(t.birth(),t.expected(),t.currentImage(),t.route(),t.rootUuid(),t.migrationOperation(),"0"));
        var old=anchor(FoodEndpointReceipt.Kind.RESIDENT);
        assertThrows(IllegalArgumentException.class,()->new RetirementPositive(t.birth(),old,t.currentImage(),t.route(),t.rootUuid(),t.migrationOperation(),t.retirementPlanHash()));fixture.session.close();
    }

    @Test void anchorRequiresFutureActualWriteForceAndMatchingSyncAndVerifierRunsOnlyOnDrain() throws Exception {
        var expected = anchor(FoodEndpointReceipt.Kind.RESIDENT); AtomicInteger verified = new AtomicInteger();
        Thread ownerThread = Thread.currentThread();
        var fixture = new Fixture("entities", candidate -> {
            verified.incrementAndGet(); assertSame(ownerThread, Thread.currentThread());
            assertEquals(expected, candidate.written().receipt());
            try {
                var actual = FoodSaveAdmissionBridge.decode(candidate.written().endpointNbt().bytes());
                assertEquals(3, actual.getCompound("jev_food_inventory_slots_v1").getInt("carrots"));
            } catch (IOException invalid) { throw new AssertionError(invalid); }
            return candidate.submitted().originalHeads().contains(expected);
        });
        UUID watch = fixture.session.watchPositive(expected, fixture.route());
        var future = CompletableFuture.supplyAsync(() -> {
            var pending = fixture.write(resident(expected), false); fixture.sync(true); return pending;
        }).get(3, TimeUnit.SECONDS);
        assertTrue(fixture.session.drain(64).isEmpty()); assertEquals(0, verified.get());
        CompletableFuture.runAsync(() -> { future.complete(null); fixture.sync(true); }).get(3, TimeUnit.SECONDS);
        assertEquals(0, verified.get());
        var events = fixture.session.drain(64); assertEquals(1, events.size()); assertEquals("SYNCED", events.getFirst().result());
        assertEquals(watch, events.getFirst().candidate().watchId()); assertEquals(1, verified.get());
        fixture.sync(true); assertTrue(fixture.session.drain(64).isEmpty());
    }

    @Test void laterForceCannotRepairAnEarlierFenceButCanEstablishANewFence() {
        var expected = anchor(FoodEndpointReceipt.Kind.BARREL);
        var fixture = new Fixture("chunk", candidate -> true); fixture.session.watchPositive(expected, fixture.route());
        fixture.write(barrel(expected), true);
        long ticket = barrierStarted(fixture, true); storageSynced(fixture.storage);
        regionForced(fixture.file, fixture.path, true); barrierCompleted(fixture, true, ticket, null);
        assertTrue(fixture.session.drain(64).isEmpty());
        fixture.sync(true); assertEquals("SYNCED", fixture.session.drain(64).getFirst().result());
    }

    @Test void mergedHeadNeedsRealWalCoverageAndBestMatchingSuccessfulSubmission() {
        var first = anchor(FoodEndpointReceipt.Kind.RESIDENT);
        var second = receipt(FoodEndpointReceipt.Kind.RESIDENT, 1, FoodEndpointReceipt.Phase.APPLIED, new UUID(7, 7), first);
        var fixture = new Fixture("entities", candidate -> candidate.target().expected().equals(second)
                && candidate.written().receipt().equals(second) && candidate.submitted().originalHeads().contains(second));
        fixture.session.watchPositive(second, fixture.route());
        var contextA = submissionStarted(fixture, pos, resident(first));
        var contextB = submissionStarted(fixture, pos, resident(second));
        var sharedFuture = new CompletableFuture<Void>(); submissionReturned(contextA, sharedFuture); submissionReturned(contextB, sharedFuture);
        var write = beginWrite(fixture, pos, resident(second)); regionWriting(fixture.file, fixture.path); endWrite(write, true);
        sharedFuture.complete(null); fixture.sync(true);
        assertEquals("SYNCED", fixture.session.drain(64).getFirst().result());
    }

    @Test void highRevisionAloneIsRejectedAndImageBytesAreImmutable() {
        var first = anchor(FoodEndpointReceipt.Kind.BARREL);
        var unrelated = receipt(FoodEndpointReceipt.Kind.BARREL, 9, FoodEndpointReceipt.Phase.APPLIED, new UUID(8, 8), null);
        var fixture = new Fixture("chunk", candidate -> candidate.written().receipt().isSuccessorOf(first));
        fixture.session.watchPositive(first, fixture.route());
        fixture.write(barrel(unrelated), true); fixture.sync(true);
        var event = fixture.session.drain(64).getFirst(); assertEquals("WAL_OR_IMAGE_REJECTED", event.result());
        byte[] copy = event.candidate().written().endpointNbt().bytes(); copy[0] = 0;
        assertNotEquals(0, event.candidate().written().endpointNbt().bytes()[0]);
    }

    @Test void explicitNegativeNeedsDigestChildWalFutureAndActualSavedAbsenceIncludingPassengers() throws Exception {
        var anchor = anchor(FoodEndpointReceipt.Kind.RESIDENT);
        var terminal = receipt(FoodEndpointReceipt.Kind.RESIDENT, 1, FoodEndpointReceipt.Phase.DESTROYED, new UUID(9, 9), anchor);
        var empty = new NbtCompound(); empty.put("Entities", new NbtList()); empty.putIntArray("Position", new int[]{0, 0});
        var fixture = new Fixture("entities", candidate -> candidate.target() instanceof Negative negative
                && negative.childWalSequence() == 2 && candidate.written() == null);
        fixture.session.watchNegative(new Negative(terminal, fixture.route(), terminal.operationId(), 2,
                snapshotDigest(FoodSaveAdmissionBridge.encode(empty))));
        fixture.write(empty, true); fixture.sync(true);
        assertEquals("SYNCED", fixture.session.drain(64).getFirst().result());
        // Same UUID as a passenger is still present; it cannot become an absence proof.
        var passenger = resident(anchor).getList("Entities", 10).getCompound(0);
        var boat = new NbtCompound(); boat.putUuid("UUID", new UUID(10, 10)); boat.putString("id", "minecraft:boat");
        var passengers = new NbtList(); passengers.add(passenger); boat.put("Passengers", passengers);
        var nodes = new NbtList(); nodes.add(boat); var occupied = new NbtCompound(); occupied.put("Entities", nodes); occupied.putIntArray("Position", new int[]{0, 0});
        fixture.session.unwatch(fixture.session.watchNegative(new Negative(terminal, fixture.route(), terminal.operationId(), 2,
                snapshotDigest(FoodSaveAdmissionBridge.encode(empty)))));
        fixture.session.watchNegative(new Negative(terminal, fixture.route(), terminal.operationId(), 2,
                snapshotDigest(FoodSaveAdmissionBridge.encode(occupied))));
        fixture.write(occupied, true); fixture.sync(true); assertTrue(fixture.session.drain(64).isEmpty());
    }

    @Test void failureOverlapOldFileAndClosedOwnerNeverProduceWitness() {
        var expected = anchor(FoodEndpointReceipt.Kind.BARREL);
        var fixture = new Fixture("chunk", candidate -> true); fixture.session.watchPositive(expected, fixture.route());
        fixture.write(barrel(expected), true);
        long first = barrierStarted(fixture, true), other = barrierStarted(fixture, true);
        regionForced(fixture.file, fixture.path, true); storageSynced(fixture.storage);
        barrierCompleted(fixture, true, first, null); barrierCompleted(fixture, true, other, null);
        assertTrue(fixture.session.drain(64).isEmpty());
        Object oldFile = fixture.file; fixture.file = new Object(); fixture.write(barrel(expected), true);
        regionForced(oldFile, fixture.path, true); fixture.sync(false); assertTrue(fixture.session.drain(64).isEmpty());
        fixture.sync(true); assertEquals(1, fixture.session.drain(64).size());
        fixture.session.close(); regionForced(fixture.file, fixture.path, true);
        assertTrue(fixture.session.drain(64).isEmpty());
    }

    @Test void actualMalformedIdentityAndWriteFailureRemainBlockedAcrossLaterSync() {
        var expected = anchor(FoodEndpointReceipt.Kind.BARREL);
        var fixture = new Fixture("chunk", candidate -> true); fixture.session.watchPositive(expected, fixture.route());
        var nbt = barrel(expected); var submitted = submissionStarted(fixture, pos, nbt);
        var future = new CompletableFuture<Void>(); submissionReturned(submitted, future);
        var write = beginWrite(fixture, pos, nbt); regionWriting(fixture.file, fixture.path); endWrite(write, false);
        future.completeExceptionally(new IllegalStateException("private raw details"));
        assertTrue(fixture.session.status().blocked()); assertTrue(fixture.session.drain(64).isEmpty());
        assertEquals(0, fixture.session.requestSync());
    }

    @Test void exposedSubmissionFutureAcknowledgesObservationBeforeSuccessorSync() {
        var expected=birth(anchor(FoodEndpointReceipt.Kind.BARREL));var fixture=new Fixture("chunk",candidate->true);
        fixture.session.watchBirthPositive(expected,fixture.route());var nativeNbt=birthOnly(expected);
        var context=submissionStarted(fixture,pos,nativeNbt);assertNotNull(context);
        var nativeFuture=new CompletableFuture<Void>();var acknowledged=submissionReturned(context,nativeFuture);
        var written=beginWrite(fixture,pos,nativeNbt);regionWriting(fixture.file,fixture.path);endWrite(written,true);
        var successor=acknowledged.thenRun(()->fixture.sync(true));
        assertFalse(successor.toCompletableFuture().isDone());assertTrue(fixture.session.drain(64).isEmpty());
        nativeFuture.complete(null);assertTrue(successor.toCompletableFuture().isDone());
        assertFalse(successor.toCompletableFuture().isCompletedExceptionally());
        var proof=fixture.session.drain(64);assertEquals(1,proof.size());assertEquals("SYNCED",proof.getFirst().result());
        assertEquals(List.of(expected),proof.getFirst().candidate().submitted().originalBirths());
    }
    @Test void bothPositiveAndNegativeTargetsRejectWrongStorageAndBarrelChunk() {
        var barrel = anchor(FoodEndpointReceipt.Kind.BARREL);
        var terminal = receipt(FoodEndpointReceipt.Kind.BARREL, 1, FoodEndpointReceipt.Phase.DESTROYED,
                new UUID(11, 11), barrel);
        for (Route wrong : List.of(new Route("minecraft:overworld", "entities", 0, 0),
                new Route("minecraft:overworld", "chunk", 1, 0),
                new Route("minecraft:overworld", "chunk", 0, -1))) {
            assertThrows(IllegalArgumentException.class, () -> new Positive(barrel, wrong));
            assertThrows(IllegalArgumentException.class, () -> new Negative(terminal, wrong,
                    terminal.operationId(), 2, "a".repeat(64)));
        }
        for (FoodEndpointReceipt.Kind kind : List.of(FoodEndpointReceipt.Kind.RESIDENT, FoodEndpointReceipt.Kind.ITEM)) {
            var anchor = anchor(kind);
            var destroyed = receipt(kind, 1, FoodEndpointReceipt.Phase.DESTROYED, new UUID(12, 12), anchor);
            Route wrong = new Route("minecraft:overworld", "chunk", 0, 0);
            assertThrows(IllegalArgumentException.class, () -> new Positive(anchor, wrong));
            assertThrows(IllegalArgumentException.class, () -> new Negative(destroyed, wrong,
                    destroyed.operationId(), 2, "a".repeat(64)));
            // Moving residents/items and passengers use their explicit actual save
            // route, not the original coordinates recorded in their anchor identity.
            Route moved = new Route("minecraft:overworld", "entities", -3, 4);
            assertDoesNotThrow(() -> new Positive(anchor, moved));
            assertDoesNotThrow(() -> new Negative(destroyed, moved,
                    destroyed.operationId(), 2, "a".repeat(64)));
        }
    }
}
