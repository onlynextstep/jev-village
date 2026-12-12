package dev.zyzy.jev.city.durability;

import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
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

/** Actual native NBT and observer correlation; not a live save, disk force or paid request. */
class FoodLegacyResidentWitnessTest {
    @TempDir Path directory;
    final UUID endpoint=new UUID(1,1),operation=new UUID(9,9);
    final FoodEndpointReceipt.Identity identity=new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.RESIDENT,
            new UUID(2,2),"minecraft:overworld",endpoint,new UUID(3,3),2,64,3);
    final FoodEndpointReceipt receipt=FoodEndpointReceipt.create(new UUID(4,4),identity,1,new UUID(7,7),new UUID(8,8),
            FoodEndpointReceipt.Phase.APPLIED,FoodEndpointReceipt.ZERO_HASH,"a".repeat(64),5);
    final Route originRoute=new Route("minecraft:overworld","entities",0,0);
    FoodInventoryImage image(int count){
        var n=new NbtCompound();n.putInt("schema",1);n.putInt("size",8);var slots=new NbtList();
        for(int i=0;i<8;i++){var slot=new NbtCompound();if(i==0){var stack=new NbtCompound();stack.putString("id","minecraft:carrot");stack.putInt("count",count);slot.put("stack",stack);}else slot.putBoolean("empty",true);slots.add(slot);}
        n.put("slots",slots);return FoodInventoryImage.fromBytes(FoodInventoryImage.canonicalBytes(n,FoodInventoryImage.MAX_BYTES));
    }
    FoodLegacyResidentRouteOrigin origin(){return origin("b".repeat(64));}
    FoodLegacyResidentRouteOrigin origin(String chunkDigest){return new FoodLegacyResidentRouteOrigin(receipt,originRoute,image(1),7,
            chunkDigest,"c".repeat(64),"d".repeat(64),2,1,new UUID(5,5),new UUID(6,6),8);}
    FoodEndpointBirth birth(){return FoodEndpointBirth.create(receipt.journalId(),identity,new UUID(10,10),1);}
    MigrationPositive positive(Fixture f){return new MigrationPositive(null,receipt,f.route(),endpoint,operation,2,"e".repeat(64),origin());}
    RetirementPositive retirement(Fixture f){return new RetirementPositive(null,receipt,image(1),f.route(),endpoint,operation,"f".repeat(64),origin());}
    NbtCompound entity(UUID id,Route route){var n=new NbtCompound();n.putString("id","minecraft:villager");n.putUuid("UUID",id);
        var p=new NbtList();p.add(NbtDouble.of(route.chunkX()*16+2));p.add(NbtDouble.of(64));p.add(NbtDouble.of(route.chunkZ()*16+3));n.put("Pos",p);return n;}
    NbtCompound resident(Route route,FoodEndpointReceipt current,FoodInventoryImage inventory){var n=entity(endpoint,route);n.put(FoodEndpointReceipt.TAG,current.toNbt());
        n.putByteArray(FoodEndpointState.INVENTORY_TAG,inventory.bytes());var items=new NbtList();var slots=FoodInventoryImage.readCanonical(inventory.bytes(),FoodInventoryImage.MAX_BYTES).getList("slots",10);
        for(int i=0;i<8;i++)if(slots.getCompound(i).contains("stack"))items.add(slots.getCompound(i).getCompound("stack").copy());n.put("Inventory",items);return n;}
    NbtCompound chunk(Route route,NbtCompound...nodes){var n=new NbtCompound();n.putIntArray("Position",new int[]{route.chunkX(),route.chunkZ()});var list=new NbtList();for(var node:nodes)list.add(node);n.put("Entities",list);return n;}
    NbtCompound destination(MigrationPositive target){var n=resident(target.route(),target.expected(),image(1));n.put(FoodResidentMigrationMarker.TAG,target.marker().toNbt());return chunk(target.route(),n);}
    NbtCompound unrelatedBirth(Route route){var id=new UUID(30,30);var n=entity(id,route);var otherIdentity=new FoodEndpointReceipt.Identity(identity.kind(),identity.cityId(),identity.dimension(),id,new UUID(31,31),2,64,3);
        n.put(FoodEndpointBirth.TAG,FoodEndpointBirth.create(receipt.journalId(),otherIdentity,new UUID(32,32),1).toNbt());return n;}
    final class Fixture implements DurabilityStorageAccess.Worker {
        final Object storage=new Object(),file=new Object(),owner=new Object();final Path path=directory.resolve("entities/r.0.0.mca");final Session session;final ChunkPos pos;
        Fixture(int x){pos=new ChunkPos(x,0);register(this,storage,new StorageKey("test",World.OVERWORLD,"entities"),path.getParent());session=open(owner,directory,c->true);}
        Route route(){return new Route("minecraft:overworld","entities",pos.x,pos.z);}
        CompletableFuture<Void> write(NbtCompound submitted,NbtCompound actual,boolean ack){var context=submissionStarted(this,pos,submitted);assertNotNull(context);
            var future=new CompletableFuture<Void>();submissionReturned(context,future);var write=beginWrite(this,pos,actual);assertNotNull(write);regionWriting(file,path);endWrite(write,true);if(ack)future.complete(null);return future;}
        void sync(){long ticket=barrierStarted(this,true);assertTrue(ticket>0);regionForced(file,path,true);storageSynced(storage);barrierCompleted(this,true,ticket,null);}
        @Override public CompletableFuture<Void> jev$sync(){sync();return CompletableFuture.completedFuture(null);}
    }
    @Test void legacyDestinationNeedsExactOriginalSubmissionAckAndActualMarkerWithoutBirth()throws Exception{
        var f=new Fixture(1);var target=positive(f);f.session.watchMigrationPositive(target);var n=destination(target);
        var ack=f.write(n,n,false);f.sync();assertTrue(f.session.drain(64).isEmpty());ack.complete(null);f.sync();
        var event=f.session.drain(64).getFirst();assertEquals("SYNCED",event.result());assertNull(event.candidate().written().birth());
        assertEquals(origin(),event.candidate().written().migration().legacyOrigin());assertArrayEquals(FoodSaveAdmissionBridge.encodeNative(n),event.candidate().actualSnapshot().bytes());f.session.close();
    }
    @Test void originalBirthCannotBeBorrowedByLegacyDestination(){
        var f=new Fixture(1);var target=positive(f);f.session.watchMigrationPositive(target);var n=destination(target);n.getList("Entities",10).getCompound(0).put(FoodEndpointBirth.TAG,birth().toNbt());
        assertNull(submissionStarted(f,f.pos,n));assertTrue(f.session.status().blocked());f.session.close();
    }
    @Test void actualBirthCannotBeBorrowedByLegacyDestination(){
        var f=new Fixture(1);var target=positive(f);f.session.watchMigrationPositive(target);var n=destination(target);var actual=n.copy();actual.getList("Entities",10).getCompound(0).put(FoodEndpointBirth.TAG,birth().toNbt());
        var context=submissionStarted(f,f.pos,n);assertNotNull(context);submissionReturned(context,CompletableFuture.completedFuture(null));assertNull(beginWrite(f,f.pos,actual));assertTrue(f.session.status().blocked());f.session.close();
    }
    @Test void unrelatedBirthInSameChunkDoesNotRefuseLegacyMigrationOrRetirement(){
        var f=new Fixture(1);var target=positive(f);f.session.watchMigrationPositive(target);var n=destination(target);n.getList("Entities",10).add(unrelatedBirth(f.route()));f.write(n,n,true);f.sync();
        var event=f.session.drain(64).getFirst();assertEquals(1,event.candidate().submitted().originalBirths().size());assertNull(event.candidate().written().birth());
        f.session.unwatch(event.candidate().watchId());var retirement=retirement(f);f.session.watchRetirementPositive(retirement);n.getList("Entities",10).getCompound(0).remove(FoodResidentMigrationMarker.TAG);f.write(n,n,true);f.sync();
        assertEquals("SYNCED",f.session.drain(64).getFirst().result());f.session.close();
    }
    @Test void changedLegacyOriginCannotMatchOriginalMigrationTarget(){
        var f=new Fixture(1);var target=positive(f);f.session.watchMigrationPositive(target);var n=destination(target);
        n.getList("Entities",10).getCompound(0).put(FoodResidentMigrationMarker.TAG,new FoodResidentMigrationMarker(null,receipt,endpoint,operation,2,target.planHash(),origin("1".repeat(64))).toNbt());
        f.write(n,n,true);f.sync();assertTrue(f.session.drain(64).isEmpty());f.session.close();
    }
    @Test void legacyMigrationRejectsInventoryContradictingCompleteMirror(){
        var f=new Fixture(1);var target=positive(f);f.session.watchMigrationPositive(target);var n=destination(target);n.getList("Entities",10).getCompound(0).getList("Inventory",10).getCompound(0).putInt("count",2);
        f.write(n,n,true);f.sync();assertTrue(f.session.drain(64).isEmpty());f.session.close();
    }
    @Test void legacyRetirementCannotBorrowOriginalOrActualOldMarkerOrOrdinaryPositive(){
        var f=new Fixture(1);var target=retirement(f);f.session.watchRetirementPositive(target);var ordinary=f.session.watchPositive(receipt,f.route());var old=destination(positive(f));
        f.write(old,old,true);f.sync();var events=f.session.drain(64);assertEquals(1,events.size());assertEquals(ordinary,events.getFirst().candidate().watchId());
        f.session.unwatch(ordinary);var actual=old.copy();actual.getList("Entities",10).getCompound(0).remove(FoodResidentMigrationMarker.TAG);f.write(old,actual,true);f.sync();assertTrue(f.session.drain(64).isEmpty());
        f.write(actual,actual,true);f.sync();assertInstanceOf(RetirementPositive.class,f.session.drain(64).getFirst().candidate().target());f.session.close();
    }
    @Test void legacyRetirementRejectsWrongCurrentFullImageAndAcceptsLaterFinancialReceipt(){
        var f=new Fixture(1);var target=retirement(f);f.session.watchRetirementPositive(target);var wrong=chunk(f.route(),resident(f.route(),receipt,image(2)));f.write(wrong,wrong,true);f.sync();assertTrue(f.session.drain(64).isEmpty());
        var later=FoodEndpointReceipt.create(receipt.journalId(),identity,2,new UUID(40,40),new UUID(41,41),FoodEndpointReceipt.Phase.APPLIED,receipt.headHash(),image(3).digest(),15);
        f.session.watchRetirementPositive(new RetirementPositive(null,later,image(3),f.route(),endpoint,new UUID(42,42),"2".repeat(64),origin()));var current=chunk(f.route(),resident(f.route(),later,image(3)));f.write(current,current,true);f.sync();
        var event=f.session.drain(64).getFirst();assertEquals(later,event.candidate().written().receipt());assertEquals(receipt,((RetirementPositive)event.candidate().target()).legacyOrigin().receipt());f.session.close();
    }
    MigrationNegative negative(Fixture f,NbtCompound n)throws Exception{byte[] raw=n==null?new byte[0]:FoodSaveAdmissionBridge.encodeNative(n);var kind=n==null?OrderedSaveAdmission.Kind.DELETION:OrderedSaveAdmission.Kind.SNAPSHOT;
        return new MigrationNegative(null,f.route(),endpoint,operation,2,"e".repeat(64),10,kind,admissionDigest(kind,raw),snapshotDigest(raw),origin());}
    @Test void legacyNegativeRequiresExactNativeRawAndWholePassengerTreeAbsence()throws Exception{
        var f=new Fixture(0);var other=unrelatedBirth(f.route());var n=chunk(f.route(),other);var target=negative(f,n);f.session.watchMigrationNegative(target);f.write(n,n,true);f.sync();assertEquals("SYNCED",f.session.drain(64).getFirst().result());
        var passengers=new NbtList();passengers.add(entity(endpoint,f.route()));other.put("Passengers",passengers);n=chunk(f.route(),other);f.session.watchMigrationNegative(negative(f,n));f.write(n,n,true);f.sync();assertTrue(f.session.drain(64).isEmpty());f.session.close();
    }
    @Test void legacyTargetsRejectNeitherBothAndStaleOriginSequence(){
        var f=new Fixture(1);assertThrows(IllegalArgumentException.class,()->new MigrationPositive(null,receipt,f.route(),endpoint,operation,2,"e".repeat(64)));
        assertThrows(IllegalArgumentException.class,()->new MigrationPositive(birth(),receipt,f.route(),endpoint,operation,2,"e".repeat(64),origin()));
        assertThrows(IllegalArgumentException.class,()->new RetirementPositive(birth(),receipt,image(1),f.route(),endpoint,operation,"f".repeat(64),origin()));
        var digest=snapshotDigest(new byte[0]);assertThrows(IllegalArgumentException.class,()->new MigrationNegative(null,f.route(),endpoint,operation,2,"e".repeat(64),8,OrderedSaveAdmission.Kind.DELETION,admissionDigest(OrderedSaveAdmission.Kind.DELETION,new byte[0]),digest,origin()));f.session.close();
    }
}
