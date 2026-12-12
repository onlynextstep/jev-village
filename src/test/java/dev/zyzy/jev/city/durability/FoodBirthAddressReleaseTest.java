package dev.zyzy.jev.city.durability;

import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.BuiltinRegistries;
import net.minecraft.registry.RegistryWrapper;
import org.junit.jupiter.api.Test;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class FoodBirthAddressReleaseTest {
    private void run(String method)throws Throwable{MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodBirthAddressReleaseTestChecks",method);}
    @Test void releaseReplayRetainsExactBirthCancelAndCleanupWithoutFinancialAuthority()throws Throwable{run("releaseReplayRetainsExactBirthCancelAndCleanupWithoutFinancialAuthority");}
    @Test void newBarrelAtReleasedAddressPreservesOldHistoryAndRejectsOldAuthority()throws Throwable{run("newBarrelAtReleasedAddressPreservesOldHistoryAndRejectsOldAuthority");}
    @Test void sameResidentUuidGetsNewIncarnationAndIndependentCancellationHistory()throws Throwable{run("sameResidentUuidGetsNewIncarnationAndIndependentCancellationHistory");}
    @Test void addressAndIncarnationCannotBeReusedBeforeReleaseOrAcrossAnotherPendingOwner()throws Throwable{run("addressAndIncarnationCannotBeReusedBeforeReleaseOrAcrossAnotherPendingOwner");}
    @Test void releaseRequiresExactPreparedImageRouteMarkerAndEnvelope()throws Throwable{run("releaseRequiresExactPreparedImageRouteMarkerAndEnvelope");}
    @Test void releaseAndCleanupOperationsRemainGloballyUniqueAfterReplacement()throws Throwable{run("releaseAndCleanupOperationsRemainGloballyUniqueAfterReplacement");}
    @Test void codecRejectsMissingUnknownWrongTypesAndOldWatermark()throws Throwable{run("codecRejectsMissingUnknownWrongTypesAndOldWatermark");}
    @Test void capacityCountsEveryHistoricalIncarnationEvenWhenUuidIsReused()throws Throwable{run("capacityCountsEveryHistoricalIncarnationEvenWhenUuidIsReused");}
    @Test void newResidentFinancialHeadRequiresNewExactBirthAndCannotUseOldCancellation()throws Throwable{run("newResidentFinancialHeadRequiresNewExactBirthAndCannotUseOldCancellation");}
}
class FoodBirthAddressReleaseTestChecks {
    private static RegistryWrapper.WrapperLookup lookup;
    static void initializeRegistries(){SharedConstants.createGameVersion();Bootstrap.initialize();lookup=BuiltinRegistries.createWrapperLookup();}
    private final UUID journal=UUID.randomUUID(),city=UUID.randomUUID();
    private FoodTransactionJournalIndex index=FoodTransactionJournalIndex.replay(new FoodTransactionWal.Loaded(journal,List.of()),lookup);
    private final List<FoodTransactionWal.Frame> frames=new ArrayList<>();
    private FoodEndpointReceipt.Identity identity(FoodEndpointReceipt.Kind kind,UUID endpoint){return new FoodEndpointReceipt.Identity(kind,city,"minecraft:overworld",endpoint,UUID.randomUUID(),2,-60,0);}
    private FoodInventoryImage image(FoodEndpointReceipt.Kind kind,int count){var i=new SimpleInventory(kind==FoodEndpointReceipt.Kind.BARREL?27:8);if(count>0)i.setStack(0,new ItemStack(Items.CARROT,count));return FoodInventoryImage.capture(i,lookup);}
    private FoodTransactionWal.Frame frame(FoodTransactionWal.Kind kind,UUID op,byte[] payload)throws Exception{
        var event=FoodTransactionWal.Event.capture(kind,op,null,payload);long seq=index.sequence()+1;
        String raw=seq+"|"+kind+"|"+op+"|none|"+event.payload()+"|"+index.headHash();
        String hash=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.US_ASCII)));
        return new FoodTransactionWal.Frame(seq,index.headHash(),hash,event);
    }
    private void append(FoodTransactionWal.Kind kind,UUID op,byte[] payload)throws Exception{var f=frame(kind,op,payload);index=index.acceptForced(f,lookup);frames.add(f);}
    private void reject(FoodTransactionWal.Kind kind,UUID op,byte[] payload)throws Exception{var before=index;var f=frame(kind,op,payload);assertThrows(IllegalArgumentException.class,()->index.acceptForced(f,lookup));assertSame(before,index);}
    private void open()throws Exception{append(FoodTransactionWal.Kind.OWNER_OPEN,UUID.randomUUID(),FoodTransactionJournalIndex.birthOwnerPayload());}
    private FoodEndpointBirthRecord born(FoodEndpointReceipt.Identity id)throws Exception{var b=new FoodEndpointBirthRecord(FoodEndpointBirth.create(journal,id,UUID.randomUUID(),index.sequence()+1),image(id.kind(),7));append(FoodTransactionWal.Kind.BIRTH,b.birth().operationId(),b.encode());return b;}
    private FoodBirthCleanupPlan cleanup(FoodEndpointBirthRecord b)throws Exception{
        UUID cancel=UUID.randomUUID();append(FoodTransactionWal.Kind.BIRTH_ABANDONED,cancel,b.encode());
        var route=new FoodEndpointSaveWitness.Route("minecraft:overworld",b.birth().identity().kind()==FoodEndpointReceipt.Kind.BARREL?"chunk":"entities",0,0);
        var p=new FoodBirthCleanupPlan(FoodBirthCancellation.create(b.birth(),cancel,UUID.randomUUID(),index.sequence()+1),image(b.birth().identity().kind(),5),route);
        append(FoodTransactionWal.Kind.BIRTH_CLEANUP_PREPARED,p.marker().operationId(),p.encode());return p;
    }
    private FoodBirthAddressRelease release(FoodBirthCleanupPlan p)throws Exception{var r=new FoodBirthAddressRelease(p,UUID.randomUUID(),index.sequence()+1);append(FoodTransactionWal.Kind.BIRTH_ADDRESS_RELEASED,r.releaseOperation(),r.encode());return r;}
    private void rejectAnchor(FoodEndpointBirth b)throws Exception{
        var i=image(b.identity().kind(),5);var r=FoodEndpointReceipt.create(journal,b.identity(),0,UUID.randomUUID(),null,FoodEndpointReceipt.Phase.ANCHOR,FoodEndpointReceipt.ZERO_HASH,i.digest(),index.sequence()+1);
        reject(FoodTransactionWal.Kind.ANCHOR,r.operationId(),new FoodEndpointAnchorRecord(r,i,b).encode());
        assertEquals(FoodTransactionJournalIndex.SnapshotMatch.CONFLICT,index.validateSnapshot(r,i));
        assertEquals(FoodTransactionJournalIndex.SnapshotMatch.CONFLICT,index.validateHistoricalSnapshot(r,i));
    }
    void releaseReplayRetainsExactBirthCancelAndCleanupWithoutFinancialAuthority()throws Exception{
        open();var b=born(identity(FoodEndpointReceipt.Kind.BARREL,UUID.randomUUID()));var p=cleanup(b);var before=index;var r=release(p);
        assertFalse(before.birthReleased(b.birth()));assertTrue(index.birthReleased(b.birth()));assertArrayEquals(r.encode(),index.releaseFor(p.marker()).encode());
        assertArrayEquals(b.encode(),index.birthExact(b.birth()).encode());assertEquals(p.marker().cancellationOperation(),index.birthAbandonmentOperation(b.birth()));
        assertArrayEquals(p.encode(),index.cleanupPlan(b.birth()).encode());assertTrue(index.endpoints().isEmpty());assertTrue(index.transactions().isEmpty());
        var replay=FoodTransactionJournalIndex.replay(new FoodTransactionWal.Loaded(journal,frames),lookup);
        assertTrue(replay.birthReleased(b.birth()));assertArrayEquals(r.encode(),replay.releaseFor(p.marker()).encode());
        assertThrows(UnsupportedOperationException.class,()->index.birthHistory().clear());assertThrows(UnsupportedOperationException.class,()->index.addressReleases().clear());rejectAnchor(b.birth());
    }
    void newBarrelAtReleasedAddressPreservesOldHistoryAndRejectsOldAuthority()throws Exception{
        open();var old=born(identity(FoodEndpointReceipt.Kind.BARREL,UUID.randomUUID()));var p=cleanup(old);release(p);
        var next=born(identity(FoodEndpointReceipt.Kind.BARREL,UUID.randomUUID()));assertEquals(2,index.birthHistory().size());
        assertArrayEquals(old.encode(),index.birthExact(old.birth()).encode());assertEquals(next.birth(),index.birth(next.birth().identity().endpointId()).birth());
        assertFalse(index.birthAbandoned(next.birth()));assertTrue(index.birthAbandoned(old.birth()));rejectAnchor(old.birth());
        assertEquals(FoodTransactionJournalIndex.SnapshotMatch.EXACT_BEFORE,index.validateBirthSnapshot(next.birth(),next.image()));
    }
    void sameResidentUuidGetsNewIncarnationAndIndependentCancellationHistory()throws Exception{
        open();UUID id=UUID.randomUUID();var old=born(identity(FoodEndpointReceipt.Kind.RESIDENT,id));var oldPlan=cleanup(old);var oldRelease=release(oldPlan);
        var next=born(identity(FoodEndpointReceipt.Kind.RESIDENT,id));assertEquals(next.birth(),index.birth(id).birth());assertFalse(index.birthAbandoned(id));
        assertNull(index.birthAbandonmentOperation(id));assertNull(index.cleanupPlan(id));assertFalse(index.birthReleased(id));
        var nextPlan=cleanup(next);assertNotEquals(oldPlan.marker().cancellationOperation(),index.birthAbandonmentOperation(id));
        assertEquals(oldPlan.marker().cancellationOperation(),index.birthAbandonmentOperation(old.birth()));
        assertArrayEquals(oldPlan.encode(),index.cleanupPlan(old.birth()).encode());assertArrayEquals(oldRelease.encode(),index.releaseFor(oldPlan.marker()).encode());
        assertNull(index.releaseFor(nextPlan.marker()));assertEquals(2,index.birthHistory().size());rejectAnchor(old.birth());
        var replay=FoodTransactionJournalIndex.replay(new FoodTransactionWal.Loaded(journal,frames),lookup);assertEquals(next.birth(),replay.birth(id).birth());assertTrue(replay.birthReleased(old.birth()));assertFalse(replay.birthReleased(next.birth()));
    }
    void addressAndIncarnationCannotBeReusedBeforeReleaseOrAcrossAnotherPendingOwner()throws Exception{
        open();var old=born(identity(FoodEndpointReceipt.Kind.BARREL,UUID.randomUUID()));var p=cleanup(old);
        var different=identity(FoodEndpointReceipt.Kind.BARREL,UUID.randomUUID());var attempted=new FoodEndpointBirthRecord(FoodEndpointBirth.create(journal,different,UUID.randomUUID(),index.sequence()+1),image(different.kind(),7));
        reject(FoodTransactionWal.Kind.BIRTH,attempted.birth().operationId(),attempted.encode());release(p);
        var reusedIncarnation=new FoodEndpointReceipt.Identity(old.birth().identity().kind(),city,"minecraft:overworld",UUID.randomUUID(),old.birth().identity().incarnation(),2,-60,0);
        var duplicate=new FoodEndpointBirthRecord(FoodEndpointBirth.create(journal,reusedIncarnation,UUID.randomUUID(),index.sequence()+1),image(reusedIncarnation.kind(),7));reject(FoodTransactionWal.Kind.BIRTH,duplicate.birth().operationId(),duplicate.encode());
        var current=born(different);var third=new FoodEndpointBirthRecord(FoodEndpointBirth.create(journal,identity(FoodEndpointReceipt.Kind.BARREL,UUID.randomUUID()),UUID.randomUUID(),index.sequence()+1),current.image());reject(FoodTransactionWal.Kind.BIRTH,third.birth().operationId(),third.encode());
    }
    void releaseRequiresExactPreparedImageRouteMarkerAndEnvelope()throws Exception{
        open();var b=born(identity(FoodEndpointReceipt.Kind.RESIDENT,UUID.randomUUID()));
        var unprepared=new FoodBirthCleanupPlan(FoodBirthCancellation.create(b.birth(),UUID.randomUUID(),UUID.randomUUID(),index.sequence()+1),b.image(),new FoodEndpointSaveWitness.Route("minecraft:overworld","entities",0,0));
        var premature=new FoodBirthAddressRelease(unprepared,UUID.randomUUID(),index.sequence()+2);reject(FoodTransactionWal.Kind.BIRTH_ADDRESS_RELEASED,premature.releaseOperation(),premature.encode());
        var p=cleanup(b);
        var changed=new FoodBirthCleanupPlan(p.marker(),image(FoodEndpointReceipt.Kind.RESIDENT,3),p.route());var bad=new FoodBirthAddressRelease(changed,UUID.randomUUID(),index.sequence()+1);reject(FoodTransactionWal.Kind.BIRTH_ADDRESS_RELEASED,bad.releaseOperation(),bad.encode());
        changed=new FoodBirthCleanupPlan(p.marker(),p.image(),new FoodEndpointSaveWitness.Route("minecraft:overworld","entities",1,0));bad=new FoodBirthAddressRelease(changed,UUID.randomUUID(),index.sequence()+1);reject(FoodTransactionWal.Kind.BIRTH_ADDRESS_RELEASED,bad.releaseOperation(),bad.encode());
        var wrongMarker=FoodBirthCancellation.create(b.birth(),p.marker().cancellationOperation(),UUID.randomUUID(),p.marker().requiredWalSequence());bad=new FoodBirthAddressRelease(new FoodBirthCleanupPlan(wrongMarker,p.image(),p.route()),UUID.randomUUID(),index.sequence()+1);reject(FoodTransactionWal.Kind.BIRTH_ADDRESS_RELEASED,bad.releaseOperation(),bad.encode());
        bad=new FoodBirthAddressRelease(p,UUID.randomUUID(),index.sequence()+2);reject(FoodTransactionWal.Kind.BIRTH_ADDRESS_RELEASED,bad.releaseOperation(),bad.encode());
        var exact=new FoodBirthAddressRelease(p,UUID.randomUUID(),index.sequence()+1);reject(FoodTransactionWal.Kind.BIRTH_ADDRESS_RELEASED,UUID.randomUUID(),exact.encode());assertFalse(index.birthReleased(b.birth()));
    }
    void releaseAndCleanupOperationsRemainGloballyUniqueAfterReplacement()throws Exception{
        open();UUID id=UUID.randomUUID();var old=born(identity(FoodEndpointReceipt.Kind.RESIDENT,id));var p=cleanup(old);
        var reused=new FoodBirthAddressRelease(p,frames.getFirst().event().transactionId(),index.sequence()+1);reject(FoodTransactionWal.Kind.BIRTH_ADDRESS_RELEASED,reused.releaseOperation(),reused.encode());var r=release(p);
        var second=new FoodBirthAddressRelease(p,UUID.randomUUID(),index.sequence()+1);reject(FoodTransactionWal.Kind.BIRTH_ADDRESS_RELEASED,second.releaseOperation(),second.encode());
        var next=born(identity(FoodEndpointReceipt.Kind.RESIDENT,id));var newPlan=cleanup(next);
        var collision=new FoodBirthAddressRelease(newPlan,r.releaseOperation(),index.sequence()+1);reject(FoodTransactionWal.Kind.BIRTH_ADDRESS_RELEASED,collision.releaseOperation(),collision.encode());
        reject(FoodTransactionWal.Kind.BIRTH_CLEANUP_PREPARED,p.marker().operationId(),p.encode());
    }
    void codecRejectsMissingUnknownWrongTypesAndOldWatermark()throws Exception{
        open();var b=born(identity(FoodEndpointReceipt.Kind.BARREL,UUID.randomUUID()));var p=cleanup(b);var r=new FoodBirthAddressRelease(p,UUID.randomUUID(),index.sequence()+1);
        assertArrayEquals(r.encode(),FoodBirthAddressRelease.decode(r.encode(),lookup).encode());
        for(String field:List.of("schema","plan","releaseOperation","requiredWalSequence")){var n=FoodInventoryImage.readCanonical(r.encode(),FoodTransactionWal.MAX_PAYLOAD_BYTES);n.remove(field);assertThrows(IllegalArgumentException.class,()->FoodBirthAddressRelease.decode(FoodInventoryImage.canonicalBytes(n,FoodTransactionWal.MAX_PAYLOAD_BYTES),lookup));}
        var extra=FoodInventoryImage.readCanonical(r.encode(),FoodTransactionWal.MAX_PAYLOAD_BYTES);extra.putString("extra","reject");assertThrows(IllegalArgumentException.class,()->FoodBirthAddressRelease.decode(FoodInventoryImage.canonicalBytes(extra,FoodTransactionWal.MAX_PAYLOAD_BYTES),lookup));
        var wrong=FoodInventoryImage.readCanonical(r.encode(),FoodTransactionWal.MAX_PAYLOAD_BYTES);wrong.putInt("requiredWalSequence",7);assertThrows(IllegalArgumentException.class,()->FoodBirthAddressRelease.decode(FoodInventoryImage.canonicalBytes(wrong,FoodTransactionWal.MAX_PAYLOAD_BYTES),lookup));
        assertThrows(IllegalArgumentException.class,()->new FoodBirthAddressRelease(p,UUID.randomUUID(),p.marker().requiredWalSequence()));assertThrows(IllegalArgumentException.class,()->new FoodBirthAddressRelease(p,p.marker().operationId(),index.sequence()+1));
    }
    void capacityCountsEveryHistoricalIncarnationEvenWhenUuidIsReused()throws Exception{
        open();UUID id=UUID.randomUUID();for(int n=0;n<FoodTransactionJournalIndex.MAX_ENDPOINTS;n++){var b=born(identity(FoodEndpointReceipt.Kind.RESIDENT,id));release(cleanup(b));}
        assertEquals(FoodTransactionJournalIndex.MAX_ENDPOINTS,index.birthHistory().size());assertEquals(1,index.births().size());
        var b=new FoodEndpointBirthRecord(FoodEndpointBirth.create(journal,identity(FoodEndpointReceipt.Kind.RESIDENT,id),UUID.randomUUID(),index.sequence()+1),image(FoodEndpointReceipt.Kind.RESIDENT,7));reject(FoodTransactionWal.Kind.BIRTH,b.birth().operationId(),b.encode());
    }
    void newResidentFinancialHeadRequiresNewExactBirthAndCannotUseOldCancellation()throws Exception{
        open();UUID id=UUID.randomUUID();var old=born(identity(FoodEndpointReceipt.Kind.RESIDENT,id));release(cleanup(old));var next=born(identity(FoodEndpointReceipt.Kind.RESIDENT,id));
        var r=FoodEndpointReceipt.create(journal,next.birth().identity(),0,UUID.randomUUID(),null,FoodEndpointReceipt.Phase.ANCHOR,FoodEndpointReceipt.ZERO_HASH,next.image().digest(),index.sequence()+1);
        assertThrows(IllegalArgumentException.class,()->new FoodEndpointAnchorRecord(r,next.image(),old.birth()));
        reject(FoodTransactionWal.Kind.ANCHOR,r.operationId(),new FoodEndpointAnchorRecord(r,next.image()).encode());
        append(FoodTransactionWal.Kind.ANCHOR,r.operationId(),new FoodEndpointAnchorRecord(r,next.image(),next.birth()).encode());
        assertEquals(FoodTransactionJournalIndex.SnapshotMatch.EXACT_BEFORE,index.validateSnapshot(r,next.image()));
        assertEquals(FoodTransactionJournalIndex.SnapshotMatch.HISTORICAL_SEALED,index.validateBirthSnapshot(next.birth(),next.image()));
        assertEquals(FoodTransactionJournalIndex.SnapshotMatch.CONFLICT,index.validateBirthSnapshot(old.birth(),old.image()));rejectAnchor(old.birth());
    }
}
