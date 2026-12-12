package dev.zyzy.jev.city.durability;

import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.*;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;
import net.minecraft.world.storage.StorageKey;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static dev.zyzy.jev.city.durability.FoodEndpointSaveWitness.*;

class FoodScatterGroupProjectionTest {
    private void run(String method)throws Throwable{MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodScatterGroupProjectionChecks",method);}
    @Test void full302ChildrenDoNotConsumeOrdinary256EndpointBudget()throws Throwable{run("full302ChildrenDoNotConsumeOrdinary256EndpointBudget");}
    @Test void aRegisteredOriginDoesNotRelaxOrdinaryEntityOrEndpointLimits()throws Throwable{run("aRegisteredOriginDoesNotRelaxOrdinaryEntityOrEndpointLimits");}
    @Test void unknownMalformedOrStrippedOriginCannotBypassTheProjection()throws Throwable{run("unknownMalformedOrStrippedOriginCannotBypassTheProjection");}
    @Test void nativeComponentsUuidRouteAndPassengerIdentityAreAllChecked()throws Throwable{run("nativeComponentsUuidRouteAndPassengerIdentityAreAllChecked");}
    @Test void provisionalIsPresenceOnlyEvenAfterFinalMetadataIsKnown()throws Throwable{run("provisionalIsPresenceOnlyEvenAfterFinalMetadataIsKnown");}
    @Test void oneGroupWatchNeedsNativeAckActualWriteForceAndSyncForAll302()throws Throwable{run("oneGroupWatchNeedsNativeAckActualWriteForceAndSyncForAll302");}
    @Test void aFinalActualWriteCannotBorrowAProvisionalSubmission()throws Throwable{run("aFinalActualWriteCannotBorrowAProvisionalSubmission");}
    @Test void witnessAllows302ScopedPlus1024OrdinaryButNot1025()throws Throwable{run("witnessAllows302ScopedPlus1024OrdinaryButNot1025");}
    @Test void scopedChildrenDoNotRelaxTheOrdinary64HeadLimit()throws Throwable{run("scopedChildrenDoNotRelaxTheOrdinary64HeadLimit");}
    @Test void groupNegativeNeedsTheExactWrittenRawAndEveryCancelledUuidAbsent()throws Throwable{run("groupNegativeNeedsTheExactWrittenRawAndEveryCancelledUuidAbsent");}
    @Test void newerNativeWriteInvalidatesAnEarlierGroupCandidate()throws Throwable{run("newerNativeWriteInvalidatesAnEarlierGroupCandidate");}
    @Test void callerMutationCannotChangeRecordedNativePayloadOrScope()throws Throwable{run("callerMutationCannotChangeRecordedNativePayloadOrScope");}
    @Test void groupRegistrationRejectsDuplicateRolesOrdinalsAndForeignSource()throws Throwable{run("groupRegistrationRejectsDuplicateRolesOrdinalsAndForeignSource");}
    @Test void missingFinalMemberOrMixedPlanCannotProduceGroupEvidence()throws Throwable{run("missingFinalMemberOrMixedPlanCannotProduceGroupEvidence");}
    @Test void scopedItemStillHasTheOriginalNativeEndpointByteBudget()throws Throwable{run("scopedItemStillHasTheOriginalNativeEndpointByteBudget");}
}

/** Real typed NBT and the production native correlator; hook fixtures do not constitute disk/game proof. */
class FoodScatterGroupProjectionChecks {
    static void initializeRegistries(){SharedConstants.createGameVersion();Bootstrap.initialize();}
    private static byte[] nativeBytes(NbtCompound nbt){
        try{return FoodSaveAdmissionBridge.encodeNative(nbt);}
        catch(java.io.IOException failure){throw new IllegalArgumentException("test-native-nbt-encoding",failure);}
    }
    private final UUID journal=UUID.randomUUID(),city=UUID.randomUUID(),operation=UUID.randomUUID();
    private final FoodEndpointReceipt.Identity source=new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.BARREL,city,"minecraft:overworld",UUID.randomUUID(),UUID.randomUUID(),8,64,8);
    private final Route route=new Route("minecraft:overworld","entities",0,0);
    private FoodInventoryImage image(int size,int quantity){
        var n=new NbtCompound();n.putInt("schema",1);n.putInt("size",size);var slots=new NbtList();
        for(int i=0;i<size;i++){var slot=new NbtCompound();if(i==0){var stack=new NbtCompound();stack.putString("id","minecraft:iron_ingot");stack.putInt("count",quantity);
            var components=new NbtCompound();components.putString("minecraft:custom_name","\"original material\"");stack.put("components",components);slot.put("stack",stack);
        }else slot.putBoolean("empty",true);slots.add(slot);}n.put("slots",slots);return FoodInventoryImage.fromBytes(FoodInventoryImage.canonicalBytes(n,FoodInventoryImage.MAX_BYTES));
    }
    private FoodScatterGroupProjection.Member member(int i){
        var image=image(1,10);var role=i<=270?FoodScatterItemOrigin.Role.INVENTORY_SPLIT:FoodScatterItemOrigin.Role.BLOCK_LOOT;
        var provisional=FoodScatterItemOrigin.provisional(journal,operation,source,"a".repeat(64),role,i,UUID.randomUUID(),UUID.randomUUID(),route,image.digest());
        var origin=provisional.finalized("b".repeat(64),10);
        var receipt=FoodEndpointReceipt.create(journal,origin.itemIdentity(8,64,8),0,operation,null,FoodEndpointReceipt.Phase.ANCHOR,FoodEndpointReceipt.ZERO_HASH,image.digest(),10);
        return new FoodScatterGroupProjection.Member(provisional,origin,receipt,image);
    }
    private FoodScatterGroupProjection.Scope scope(int count){var result=new ArrayList<FoodScatterGroupProjection.Member>();for(int i=1;i<=count;i++)result.add(member(i));return new FoodScatterGroupProjection.Scope(result);}
    private NbtCompound entity(UUID uuid,String id){var node=new NbtCompound();node.putString("id",id);node.putUuid("UUID",uuid);
        var p=new NbtList();p.add(NbtDouble.of(8));p.add(NbtDouble.of(64));p.add(NbtDouble.of(8));node.put("Pos",p);return node;}
    private NbtCompound child(FoodScatterGroupProjection.Member member,boolean fin){
        var node=entity(member.uuid(),"minecraft:item");node.put(FoodScatterItemOrigin.TAG,(fin?member.finalOrigin():member.provisionalOrigin()).toNbt());
        node.put("Item",FoodInventoryImage.readCanonical(member.image().bytes(),FoodInventoryImage.MAX_BYTES).getList("slots",10).getCompound(0).getCompound("stack").copy());
        if(fin){node.put(FoodEndpointReceipt.TAG,member.finalReceipt().toNbt());node.putByteArray(FoodEndpointState.INVENTORY_TAG,member.image().bytes());}return node;
    }
    private NbtCompound ordinary(boolean financial){
        var node=entity(UUID.randomUUID(),"minecraft:villager");if(financial){var image=image(8,2);
            var id=new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.RESIDENT,city,route.dimension(),node.getUuid("UUID"),UUID.randomUUID(),8,64,8);
            var receipt=FoodEndpointReceipt.create(journal,id,0,UUID.randomUUID(),null,FoodEndpointReceipt.Phase.ANCHOR,FoodEndpointReceipt.ZERO_HASH,image.digest(),1);
            node.put(FoodEndpointReceipt.TAG,receipt.toNbt());node.putByteArray(FoodEndpointState.INVENTORY_TAG,image.bytes());var items=new NbtList();
            items.add(FoodInventoryImage.readCanonical(image.bytes(),FoodInventoryImage.MAX_BYTES).getList("slots",10).getCompound(0).getCompound("stack").copy());node.put("Inventory",items);
        }return node;
    }
    private NbtCompound raw(FoodScatterGroupProjection.Scope scope,boolean fin,int ordinary,boolean financial){
        var root=new NbtCompound();root.putIntArray("Position",new int[]{0,0});var entities=new NbtList();
        for(var member:scope.members().values())entities.add(child(member,fin));for(int i=0;i<ordinary;i++)entities.add(ordinary(financial));root.put("Entities",entities);return root;
    }
    private FoodEndpointSnapshot.Projection project(NbtCompound raw,FoodScatterGroupProjection.Scope scope){return FoodEndpointSnapshot.capture(route.dimension(),route.storageType(),0,0,nativeBytes(raw),false,scope);}

    void full302ChildrenDoNotConsumeOrdinary256EndpointBudget(){var scope=scope(302);var raw=raw(scope,true,256,true);var result=project(raw,scope);
        assertEquals(302,result.scatterItems().items().size());assertEquals(256,result.endpoints().size());assertEquals(558,result.entities().size());
        assertTrue(FoodScatterGroupProjection.matchesFinal(result.scatterItems(),scope));assertThrows(IllegalArgumentException.class,()->FoodEndpointSnapshot.capture(route.dimension(),"entities",0,0,nativeBytes(raw),false));
    }
    void aRegisteredOriginDoesNotRelaxOrdinaryEntityOrEndpointLimits(){var scope=scope(1);
        assertThrows(IllegalArgumentException.class,()->project(raw(scope,true,257,true),scope));
        assertThrows(IllegalArgumentException.class,()->project(raw(scope,true,4097,false),scope));
        assertEquals(4097,project(raw(scope,true,4096,false),scope).entities().size());
    }
    void unknownMalformedOrStrippedOriginCannotBypassTheProjection(){var scope=scope(1);var raw=raw(scope,true,0,false);
        var unknown=new FoodScatterGroupProjection.Scope(List.of(member(2)));assertThrows(IllegalArgumentException.class,()->project(raw,unknown));
        var node=raw.getList("Entities",10).getCompound(0);node.remove(FoodScatterItemOrigin.TAG);assertThrows(IllegalArgumentException.class,()->project(raw,scope));
        node.putString(FoodScatterItemOrigin.TAG,"malformed");assertThrows(IllegalArgumentException.class,()->project(raw,scope));
    }
    void nativeComponentsUuidRouteAndPassengerIdentityAreAllChecked(){var scope=scope(1);var initial=raw(scope,true,0,false);
        var bad=initial.copy();bad.getList("Entities",10).getCompound(0).getCompound("Item").getCompound("components").putString("minecraft:custom_name","\"changed\"");
        assertThrows(IllegalArgumentException.class,()->project(bad,scope));
        var duplicate=initial.copy();duplicate.getList("Entities",10).add(duplicate.getList("Entities",10).getCompound(0).copy());assertThrows(IllegalArgumentException.class,()->project(duplicate,scope));
        var wrongRoute=initial.copy();wrongRoute.getList("Entities",10).getCompound(0).getList("Pos",6).set(0,NbtDouble.of(32));assertThrows(IllegalArgumentException.class,()->project(wrongRoute,scope));
        var passenger=ordinary(false);var passengers=new NbtList();passengers.add(initial.getList("Entities",10).getCompound(0).copy());passenger.put("Passengers",passengers);
        var passengerRaw=raw(FoodScatterGroupProjection.Scope.EMPTY,true,0,false);passengerRaw.getList("Entities",10).add(passenger);assertThrows(IllegalArgumentException.class,()->project(passengerRaw,scope));
    }
    void provisionalIsPresenceOnlyEvenAfterFinalMetadataIsKnown(){var scope=scope(2);var actual=project(raw(scope,false,0,false),scope);
        assertEquals(2,actual.scatterItems().items().size());assertFalse(FoodScatterGroupProjection.matchesFinal(actual.scatterItems(),scope));
        try(var fixture=new Fixture(scope)){fixture.session.watchGroupPositive(new GroupPositive(route,scope));fixture.write(raw(scope,false,0,false),true);fixture.sync(true);assertTrue(fixture.session.drain(64).isEmpty());}
    }
    void oneGroupWatchNeedsNativeAckActualWriteForceAndSyncForAll302(){var scope=scope(302);
        try(var fixture=new Fixture(scope)){var watch=fixture.session.watchGroupPositive(new GroupPositive(route,scope));var future=fixture.write(raw(scope,true,0,false),false);
            fixture.sync(true);assertTrue(fixture.session.drain(64).isEmpty());future.complete(null);fixture.sync(false);
            var proofs=fixture.session.drain(64);assertEquals(1,proofs.size());var proof=proofs.getFirst();assertEquals(watch,proof.candidate().watchId());assertEquals("SYNCED",proof.result());
            assertNull(proof.candidate().written());assertEquals(302,proof.candidate().scatterGroup().items().size());assertTrue(fixture.session.isLatest(proof.candidate()));assertEquals(1,fixture.session.status().watched());
        }
        try(var fixture=new Fixture(scope)){fixture.session.watchGroupPositive(new GroupPositive(route,scope));fixture.write(raw(scope,true,0,false),true);fixture.sync(false);assertTrue(fixture.session.drain(64).isEmpty());}
    }
    void aFinalActualWriteCannotBorrowAProvisionalSubmission(){var scope=scope(2);
        try(var fixture=new Fixture(scope)){fixture.session.watchGroupPositive(new GroupPositive(route,scope));var started=submissionStarted(fixture,new ChunkPos(0,0),raw(scope,false,0,false));assertNotNull(started);
            var future=new CompletableFuture<Void>();submissionReturned(started,future);fixture.actual(raw(scope,true,0,false));future.complete(null);fixture.sync(true);assertTrue(fixture.session.drain(64).isEmpty());
            fixture.write(raw(scope,true,0,false),true);fixture.sync(true);assertEquals(1,fixture.session.drain(64).size());
        }
    }
    void witnessAllows302ScopedPlus1024OrdinaryButNot1025(){var scope=scope(302);
        try(var fixture=new Fixture(scope)){fixture.session.watchGroupPositive(new GroupPositive(route,scope));fixture.write(raw(scope,true,1024,false),true);fixture.sync(true);assertEquals(1,fixture.session.drain(64).size());
            assertNull(submissionStarted(fixture,new ChunkPos(0,0),raw(scope,true,1025,false)));assertTrue(fixture.session.status().blocked());}
    }
    void scopedChildrenDoNotRelaxTheOrdinary64HeadLimit(){var scope=scope(302);
        try(var fixture=new Fixture(scope)){fixture.session.watchGroupPositive(new GroupPositive(route,scope));fixture.write(raw(scope,true,64,true),true);fixture.sync(true);assertEquals(1,fixture.session.drain(64).size());
            assertNull(beginWrite(fixture,new ChunkPos(0,0),raw(scope,true,65,true)));assertTrue(fixture.session.status().blocked());}
    }
    void groupNegativeNeedsTheExactWrittenRawAndEveryCancelledUuidAbsent(){var scope=scope(2);var empty=raw(FoodScatterGroupProjection.Scope.EMPTY,true,1,false);var digest=snapshotDigest(nativeBytes(empty));
        try(var fixture=new Fixture(scope)){fixture.session.watchGroupNegative(new GroupNegative(route,scope,scope.members().keySet(),digest));fixture.write(raw(scope,true,0,false),true);fixture.sync(true);assertTrue(fixture.session.drain(64).isEmpty());
            fixture.write(raw(FoodScatterGroupProjection.Scope.EMPTY,true,0,false),true);fixture.sync(true);assertTrue(fixture.session.drain(64).isEmpty());
            fixture.write(empty,true);fixture.sync(true);var proofs=fixture.session.drain(64);assertEquals(1,proofs.size());assertInstanceOf(GroupNegative.class,proofs.getFirst().candidate().target());assertEquals(digest,proofs.getFirst().candidate().actualSnapshot().digest());}
    }
    void newerNativeWriteInvalidatesAnEarlierGroupCandidate(){var scope=scope(1);
        try(var fixture=new Fixture(scope)){fixture.session.watchGroupPositive(new GroupPositive(route,scope));fixture.write(raw(scope,true,0,false),true);fixture.sync(true);var proof=fixture.session.drain(64).getFirst().candidate();assertTrue(fixture.session.isLatest(proof));
            fixture.write(raw(scope,false,0,false),true);assertFalse(fixture.session.isLatest(proof));fixture.sync(true);assertTrue(fixture.session.drain(64).isEmpty());}
    }
    void callerMutationCannotChangeRecordedNativePayloadOrScope(){var scope=scope(1);var raw=raw(scope,true,0,false);var captured=project(raw,scope).scatterItems().items().values().iterator().next();byte[] own=captured.nativeNbt();byte original=own[0];own[0]^=1;assertEquals(original,captured.nativeNbt()[0]);
        raw.getList("Entities",10).getCompound(0).getCompound("Item").putInt("count",1);assertEquals(10,FoodInventoryImage.readCanonical(captured.image().bytes(),FoodInventoryImage.MAX_BYTES).getList("slots",10).getCompound(0).getCompound("stack").getInt("count"));
        assertThrows(UnsupportedOperationException.class,()->scope.members().clear());assertThrows(UnsupportedOperationException.class,()->project(raw(scope,true,0,false),scope).scatterItems().items().clear());
    }
    void groupRegistrationRejectsDuplicateRolesOrdinalsAndForeignSource(){var first=member(1);var duplicated=member(1);assertThrows(IllegalArgumentException.class,()->new FoodScatterGroupProjection.Scope(List.of(first,duplicated)));
        var otherSource=new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.BARREL,city,route.dimension(),UUID.randomUUID(),UUID.randomUUID(),8,64,8);var p=first.provisionalOrigin();
        var wrong=FoodScatterItemOrigin.provisional(journal,operation,otherSource,p.sourceHeadHash(),p.role(),2,UUID.randomUUID(),UUID.randomUUID(),route,p.imageHash());
        assertThrows(IllegalArgumentException.class,()->new FoodScatterGroupProjection.Scope(List.of(first,new FoodScatterGroupProjection.Member(wrong,first.image()))));
        assertThrows(IllegalArgumentException.class,()->new GroupPositive(new Route(route.dimension(),"entities",1,0),new FoodScatterGroupProjection.Scope(List.of(first))));
    }
    void missingFinalMemberOrMixedPlanCannotProduceGroupEvidence(){
        var expected=scope(2);var raw=raw(expected,true,0,false);raw.getList("Entities",10).remove(0);
        assertFalse(FoodScatterGroupProjection.matchesFinal(project(raw,expected).scatterItems(),expected));
        try(var fixture=new Fixture(expected)){fixture.session.watchGroupPositive(new GroupPositive(route,expected));fixture.write(raw,true);fixture.sync(true);assertTrue(fixture.session.drain(64).isEmpty());}
        var members=new ArrayList<>(expected.members().values());var second=members.get(1);var conflicting=second.provisionalOrigin().finalized("c".repeat(64),11);
        var wrongReceipt=FoodEndpointReceipt.create(journal,second.finalReceipt().identity(),0,operation,null,FoodEndpointReceipt.Phase.ANCHOR,FoodEndpointReceipt.ZERO_HASH,second.image().digest(),11);
        var mixed=new FoodScatterGroupProjection.Member(second.provisionalOrigin(),conflicting,wrongReceipt,second.image());
        assertThrows(IllegalArgumentException.class,()->new FoodScatterGroupProjection.Scope(List.of(members.get(0),mixed)));
        var wrongSchema=raw(expected,true,0,false);wrongSchema.getList("Entities",10).getCompound(0).getCompound(FoodScatterItemOrigin.TAG).putInt("schema",2);
        assertThrows(IllegalArgumentException.class,()->project(wrongSchema,expected));
    }
    void scopedItemStillHasTheOriginalNativeEndpointByteBudget(){
        var expected=scope(1);var raw=raw(expected,true,0,false);
        raw.getList("Entities",10).getCompound(0).putByteArray("extraNativePayload",new byte[FoodScatterGroupProjection.MAX_NATIVE_ITEM_BYTES]);
        assertThrows(IllegalArgumentException.class,()->project(raw,expected));
        try(var fixture=new Fixture(expected)){fixture.session.watchGroupPositive(new GroupPositive(route,expected));assertNull(submissionStarted(fixture,new ChunkPos(0,0),raw));assertTrue(fixture.session.status().blocked());}
    }
    private final class Fixture implements DurabilityStorageAccess.Worker,AutoCloseable {
        final Object owner=new Object(),storage=new Object(),file=new Object();final Path root=Path.of(".").toAbsolutePath().normalize().resolve(".local/group-hook-"+UUID.randomUUID());
        final Path region=root.resolve("entities/r.0.0.mca");final Session session;
        Fixture(FoodScatterGroupProjection.Scope scope){session=open(owner,root,candidate->true);register(this,storage,new StorageKey("world",World.OVERWORLD,"entities"),root.resolve("entities"));session.setScatterScope(scope);}
        CompletableFuture<Void> write(NbtCompound nbt,boolean ack){var started=submissionStarted(this,new ChunkPos(0,0),nbt);assertNotNull(started);var future=new CompletableFuture<Void>();submissionReturned(started,future);actual(nbt);if(ack)future.complete(null);return future;}
        void actual(NbtCompound nbt){var written=beginWrite(this,new ChunkPos(0,0),nbt);assertNotNull(written);regionWriting(file,region);endWrite(written,true);}
        void sync(boolean force){long ticket=barrierStarted(this,true);assertTrue(ticket>0);if(force)regionForced(file,region,true);storageSynced(storage);barrierCompleted(this,true,ticket,null);}
        @Override public CompletableFuture<Void> jev$sync(){sync(true);return CompletableFuture.completedFuture(null);}
        @Override public void close(){session.close();}
    }
}
