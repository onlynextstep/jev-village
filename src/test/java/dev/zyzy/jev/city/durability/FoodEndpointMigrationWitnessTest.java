package dev.zyzy.jev.city.durability;

import java.nio.file.Path;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.util.Arrays;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtDouble;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtIo;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;
import net.minecraft.world.storage.StorageKey;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;
import static dev.zyzy.jev.city.durability.FoodEndpointSaveWitness.*;

/** Native hook correlation fixtures, not an actual Minecraft save or OS force test. */
class FoodEndpointMigrationWitnessTest {
    @TempDir Path directory;
    final UUID endpoint=new UUID(1,1),operation=new UUID(9,9);
    final ChunkPos pos=new ChunkPos(1,0);
    final FoodEndpointReceipt.Identity identity=new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.RESIDENT,
            new UUID(2,2),"minecraft:overworld",endpoint,new UUID(3,3),2,64,3);
    final FoodEndpointBirth birth=FoodEndpointBirth.create(new UUID(4,4),identity,new UUID(6,6),1);
    final FoodEndpointReceipt receipt=FoodEndpointReceipt.create(birth.journalId(),identity,1,new UUID(7,7),new UUID(8,8),
            FoodEndpointReceipt.Phase.APPLIED,FoodEndpointReceipt.ZERO_HASH,"a".repeat(64),3);
    MigrationPositive positive(Fixture f){return new MigrationPositive(birth,receipt,f.route(),endpoint,operation,2,"b".repeat(64));}
    NbtCompound chunk(NbtCompound...nodes){var list=new NbtList();for(var node:nodes)list.add(node);
        var n=new NbtCompound();n.putIntArray("Position",new int[]{1,0});n.put("Entities",list);return n;}
    NbtCompound entity(UUID id){var n=new NbtCompound();n.putString("id","minecraft:villager");n.putUuid("UUID",id);
        var p=new NbtList();p.add(NbtDouble.of(18));p.add(NbtDouble.of(64));p.add(NbtDouble.of(3));n.put("Pos",p);return n;}
    NbtCompound destination(MigrationPositive target){var n=entity(endpoint);n.put(FoodEndpointBirth.TAG,birth.toNbt());
        n.put(FoodEndpointReceipt.TAG,receipt.toNbt());n.put(FoodResidentMigrationMarker.TAG,target.marker().toNbt());return chunk(n);}
    MigrationNegative negative(Fixture f,NbtCompound n,OrderedSaveAdmission.Kind kind)throws Exception{
        byte[] raw=n==null?new byte[0]:FoodSaveAdmissionBridge.encode(n);
        return new MigrationNegative(birth,f.route(),endpoint,operation,2,"b".repeat(64),5,kind,admissionDigest(kind,raw),snapshotDigest(raw));
    }
    final class Fixture implements DurabilityStorageAccess.Worker {
        final Object storage=new Object(),file=new Object(),owner=new Object();
        final Path path=directory.resolve("entities/r.0.0.mca");final Session session;
        Fixture(CoverageVerifier verifier){register(this,storage,new StorageKey("test",World.OVERWORLD,"entities"),path.getParent());session=open(owner,directory,verifier);}
        Route route(){return new Route("minecraft:overworld","entities",1,0);}
        CompletableFuture<Void> write(NbtCompound submitted,NbtCompound actual,boolean ack){
            var context=submissionStarted(this,pos,submitted);assertNotNull(context);
            var future=new CompletableFuture<Void>();submissionReturned(context,future);
            var write=beginWrite(this,pos,actual);assertNotNull(write);regionWriting(file,path);endWrite(write,true);
            if(ack)future.complete(null);return future;
        }
        void sync(boolean force){long ticket=barrierStarted(this,true);assertTrue(ticket>0);
            if(force)regionForced(file,path,true);storageSynced(storage);barrierCompleted(this,true,ticket,null);}
        @Override public CompletableFuture<Void> jev$sync(){sync(true);return CompletableFuture.completedFuture(null);}
    }
    @Test void destinationRequiresAckActualForceSyncAndExactOriginalMarker(){
        var f=new Fixture(candidate->candidate.submitted().originalMarkers().contains(candidate.written().migration()));
        var target=positive(f);f.session.watchMigrationPositive(target);var n=destination(target);
        var future=f.write(n,n,false);f.sync(true);assertTrue(f.session.drain(64).isEmpty());
        future.complete(null);f.sync(false); // Earlier force remains valid for this exact actual write.
        var events=f.session.drain(64);assertEquals(1,events.size());assertEquals("SYNCED",events.getFirst().result());
        assertEquals(target.marker(),events.getFirst().candidate().written().migration());
        f.sync(true);assertTrue(f.session.drain(64).isEmpty());
    }
    @Test void destinationWithoutForceOrOwnerFullImageApprovalCannotPass(){
        var f=new Fixture(candidate->false);var target=positive(f);f.session.watchMigrationPositive(target);var n=destination(target);
        f.write(n,n,true);f.sync(false);assertTrue(f.session.drain(64).isEmpty());f.sync(true);
        assertEquals("WAL_OR_IMAGE_REJECTED",f.session.drain(64).getFirst().result());
    }
    @Test void oldSubmissionCannotBorrowNewActualMarker(){
        var f=new Fixture(candidate->true);var target=positive(f);f.session.watchMigrationPositive(target);
        var actual=destination(target);var old=actual.copy();old.getList("Entities",10).getCompound(0).remove(FoodResidentMigrationMarker.TAG);
        f.write(old,actual,true);f.sync(true);assertTrue(f.session.drain(64).isEmpty());
        f.write(actual,actual,true);f.sync(true);assertEquals(1,f.session.drain(64).size());
    }
    @Test void changedOperationEpochPlanOrIncarnationCannotMatchDestination(){
        var f=new Fixture(candidate->true);var target=positive(f);f.session.watchMigrationPositive(target);
        for(var marker:new FoodResidentMigrationMarker[]{
                new FoodResidentMigrationMarker(birth,receipt,endpoint,new UUID(10,10),2,"b".repeat(64)),
                new FoodResidentMigrationMarker(birth,receipt,endpoint,operation,3,"b".repeat(64)),
                new FoodResidentMigrationMarker(birth,receipt,endpoint,operation,2,"c".repeat(64))}){
            var n=destination(target);n.getList("Entities",10).getCompound(0).put(FoodResidentMigrationMarker.TAG,marker.toNbt());
            f.write(n,n,true);f.sync(true);assertTrue(f.session.drain(64).isEmpty());
        }
        var changed=new FoodEndpointReceipt.Identity(identity.kind(),identity.cityId(),identity.dimension(),endpoint,new UUID(20,20),2,64,3);
        var foreign=FoodEndpointBirth.create(birth.journalId(),changed,new UUID(21,21),1);
        var n=destination(target);n.getList("Entities",10).getCompound(0).put(FoodEndpointBirth.TAG,foreign.toNbt());
        assertNull(submissionStarted(f,pos,n));assertTrue(f.session.status().blocked());
    }
    @Test void malformedMarkerIsRejectedInsteadOfSilentlyIgnored(){
        var f=new Fixture(candidate->true);f.session.watchMigrationPositive(positive(f));var n=chunk(entity(endpoint));
        n.getList("Entities",10).getCompound(0).putString(FoodResidentMigrationMarker.TAG,"bad");
        assertNull(submissionStarted(f,pos,n));assertTrue(f.session.status().blocked());assertEquals(0,f.session.requestSync());
    }
    @Test void savedAbsenceCanKeepUnrelatedEntitiesWithoutFinancialTerminalHead()throws Exception{
        var f=new Fixture(candidate->candidate.target().expected()==null&&candidate.written()==null);
        var n=chunk(entity(new UUID(30,30)));var target=negative(f,n,OrderedSaveAdmission.Kind.SNAPSHOT);
        f.session.watchMigrationNegative(target);f.write(n,n,true);f.sync(true);
        var event=f.session.drain(64).getFirst();assertEquals("SYNCED",event.result());assertNull(event.candidate().target().expected());
        assertNotEquals(target.admissionDigest(),target.expectedSnapshotDigest());
    }
    @Test void passengerPresenceDefeatsEvenExactAbsenceDigest()throws Exception{
        var f=new Fixture(candidate->true);var boat=entity(new UUID(31,31));boat.putString("id","minecraft:boat");
        var passengers=new NbtList();passengers.add(entity(endpoint));boat.put("Passengers",passengers);var n=chunk(boat);
        f.session.watchMigrationNegative(negative(f,n,OrderedSaveAdmission.Kind.SNAPSHOT));f.write(n,n,true);f.sync(true);
        assertTrue(f.session.drain(64).isEmpty());
    }
    @Test void kindDigestRawDigestAndCoalescedSnapshotAreIndependentRequirements()throws Exception{
        var f=new Fixture(candidate->true);var empty=chunk();var target=negative(f,empty,OrderedSaveAdmission.Kind.EMPTY_ENTITY_CHUNK);
        f.session.watchMigrationNegative(new MigrationNegative(birth,f.route(),endpoint,operation,2,"b".repeat(64),5,
                target.captureKind(),target.expectedSnapshotDigest(),target.expectedSnapshotDigest()));
        f.write(empty,empty,true);f.sync(true);assertTrue(f.session.drain(64).isEmpty());
        f.session.watchMigrationNegative(negative(f,empty,OrderedSaveAdmission.Kind.SNAPSHOT));
        f.write(empty,empty,true);f.sync(true);assertTrue(f.session.drain(64).isEmpty());
        f.session.watchMigrationNegative(target);var old=chunk(entity(new UUID(32,32)));
        f.write(old,empty,true);f.sync(true);assertTrue(f.session.drain(64).isEmpty());
        f.write(empty,empty,true);f.sync(true);assertEquals(1,f.session.drain(64).size());
    }
    @Test void actualDeletionStillNeedsSuccessfulNativeSubmissionAndNewForce()throws Exception{
        var f=new Fixture(candidate->true);f.session.watchMigrationNegative(negative(f,null,OrderedSaveAdmission.Kind.DELETION));
        var future=f.write(null,null,false);f.sync(true);assertTrue(f.session.drain(64).isEmpty());
        future.complete(null);f.sync(true);assertEquals("SYNCED",f.session.drain(64).getFirst().result());
    }
    private NbtCompound expandedNativeDocument(NbtCompound document){
        // Do not copy: copying compacts the actual expanded backing map and hides the regression.
        var node=document.getList("Entities",10).getCompound(0);
        for(int i=0;i<200;i++)node.putInt("removed-"+i,i);
        for(int i=0;i<200;i++)node.remove("removed-"+i);
        node.putInt("Aa",17);node.putString("BB","distinct");
        var collisions=new NbtCompound();collisions.putInt("AaAa",1);collisions.putInt("BBBB",2);
        collisions.putInt("AaBB",3);collisions.putInt("BBAa",4);node.put("collision-map",collisions);
        return document;
    }
    private byte[] independentNativeBytes(NbtCompound document)throws Exception{
        var bytes=new ByteArrayOutputStream();NbtIo.writeUnsafe(document,new DataOutputStream(bytes));return bytes.toByteArray();
    }
    @Test void actualWitnessRetainsRawNativeBytesInsteadOfNormalizingExpandedMap()throws Exception{
        var f=new Fixture(candidate->true);var target=positive(f);f.session.watchMigrationPositive(target);
        var document=expandedNativeDocument(destination(target));byte[] raw=independentNativeBytes(document);
        byte[] normalized=FoodSaveAdmissionBridge.encode(document);
        assertFalse(Arrays.equals(raw,normalized),"fixture must genuinely distinguish native write from fixed-point capture");
        f.write(document,document,true);f.sync(true);
        var events=f.session.drain(64);assertEquals(1,events.size());var candidate=events.getFirst().candidate();
        assertEquals("SYNCED",events.getFirst().result());assertArrayEquals(raw,candidate.actualSnapshot().bytes());
        assertEquals(snapshotDigest(raw),candidate.submitted().snapshotDigest());
        assertNotEquals(snapshotDigest(normalized),candidate.actualSnapshot().digest());
        assertEquals(target.marker(),candidate.written().migration());
    }
    @Test void normalizedAbsenceManifestCannotApproveDifferentRawNativeWrite()throws Exception{
        var f=new Fixture(candidate->true);var document=expandedNativeDocument(chunk(entity(new UUID(40,40))));
        byte[] raw=independentNativeBytes(document),normalized=FoodSaveAdmissionBridge.encode(document);
        assertFalse(Arrays.equals(raw,normalized),"fixture must preserve real native byte drift");
        f.session.watchMigrationNegative(new MigrationNegative(birth,f.route(),endpoint,operation,2,"b".repeat(64),5,
                OrderedSaveAdmission.Kind.SNAPSHOT,admissionDigest(OrderedSaveAdmission.Kind.SNAPSHOT,normalized),snapshotDigest(normalized)));
        f.write(document,document,true);f.sync(true);assertTrue(f.session.drain(64).isEmpty(),"normalization must not manufacture raw absence proof");
        // The exact raw manifest is independently admissible, proving rejection was byte-specific.
        f.session.watchMigrationNegative(new MigrationNegative(birth,f.route(),endpoint,operation,2,"b".repeat(64),5,
                OrderedSaveAdmission.Kind.SNAPSHOT,admissionDigest(OrderedSaveAdmission.Kind.SNAPSHOT,raw),snapshotDigest(raw)));
        f.write(document,document,true);f.sync(true);var events=f.session.drain(64);assertEquals(1,events.size());
        assertEquals("SYNCED",events.getFirst().result());assertArrayEquals(raw,events.getFirst().candidate().actualSnapshot().bytes());
        assertEquals(snapshotDigest(raw),events.getFirst().candidate().submitted().snapshotDigest());
    }
}
