package dev.zyzy.jev.city.durability;

import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.BuiltinRegistries;
import net.minecraft.registry.RegistryWrapper;
import org.junit.jupiter.api.Test;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class FoodTransactionBirthIndexTest {
    private void run(String name)throws Throwable{MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodTransactionBirthIndexTestChecks",name);}
    @Test void markerIsStickyAndLegacyEndpointsAreNotSilentlyBorn()throws Throwable{run("markerIsStickyAndLegacyEndpointsAreNotSilentlyBorn");}
    @Test void birthBeforeAnchorRejectsMissingForeignAndDifferentFrozenImage()throws Throwable{run("birthBeforeAnchorRejectsMissingForeignAndDifferentFrozenImage");}
    @Test void registrationRejectsDuplicateIncarnationSequenceOperationsAndExistingAssets()throws Throwable{run("registrationRejectsDuplicateIncarnationSequenceOperationsAndExistingAssets");}
    @Test void neutralBirthRetirementPreservesIdentityAndAllowsNewImageWithoutTransferCredit()throws Throwable{run("neutralBirthRetirementPreservesIdentityAndAllowsNewImageWithoutTransferCredit");}
    @Test void bornFinancialRetirementAndBaselineMustCarryExactBirthWhileFinancialImageGuardStaysIndependent()throws Throwable{run("bornFinancialRetirementAndBaselineMustCarryExactBirthWhileFinancialImageGuardStaysIndependent");}
    @Test void capacityCountsBornAndLegacyAssetsOnceWithoutEviction()throws Throwable{run("capacityCountsBornAndLegacyAssetsOnceWithoutEviction");}
    @Test void bornTwoEndpointTransferKeepsBirthIdentityWhileCommitAndSealedUseFinancialImages()throws Throwable{run("bornTwoEndpointTransferKeepsBirthIdentityWhileCommitAndSealedUseFinancialImages");}
    @Test void abandonmentIsIrreversibleMetadataOnlyAndReplayPreservesExactRegistration()throws Throwable{run("abandonmentIsIrreversibleMetadataOnlyAndReplayPreservesExactRegistration");}
    @Test void abandonmentRejectsUnknownIdentityChangedImageAndCorruptPayload()throws Throwable{run("abandonmentRejectsUnknownIdentityChangedImageAndCorruptPayload");}
    @Test void abandonmentCannotReuseGlobalOperationOrBeRetiredAgain()throws Throwable{run("abandonmentCannotReuseGlobalOperationOrBeRetiredAgain");}
    @Test void retiredOrEverFinancialBirthCannotBeAbandoned()throws Throwable{run("retiredOrEverFinancialBirthCannotBeAbandoned");}
    @Test void abandonedBirthRejectsLateAnchorPositiveValidationAndReplacementAddress()throws Throwable{run("abandonedBirthRejectsLateAnchorPositiveValidationAndReplacementAddress");}
    @Test void abandonmentParentAndCrossJournalAreRejected()throws Throwable{run("abandonmentParentAndCrossJournalAreRejected");}
    @Test void abandonedTombstonesRemainBoundedWithoutEvictionOrCapacityRefund()throws Throwable{run("abandonedTombstonesRemainBoundedWithoutEvictionOrCapacityRefund");}
    @Test void abandonmentOperationReplaysExactlyAndCannotBeReplacedByFreshCancel()throws Throwable{run("abandonmentOperationReplaysExactlyAndCannotBeReplacedByFreshCancel");}
}
class FoodTransactionBirthIndexTestChecks {
    private static RegistryWrapper.WrapperLookup lookup;
    static void initializeRegistries(){SharedConstants.createGameVersion();Bootstrap.initialize();lookup=BuiltinRegistries.createWrapperLookup();}
    private final UUID journal=UUID.randomUUID(),city=UUID.randomUUID();
    private FoodTransactionJournalIndex index=FoodTransactionJournalIndex.replay(new FoodTransactionWal.Loaded(journal,List.of()),lookup);
    private final List<FoodTransactionWal.Frame> frames=new ArrayList<>();
    private FoodInventoryImage image(int count){var i=new SimpleInventory(8);if(count>0)i.setStack(5,new ItemStack(Items.CARROT,count));return FoodInventoryImage.capture(i,lookup);}
    private FoodEndpointReceipt.Identity identity(){return new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.RESIDENT,city,"minecraft:overworld",UUID.randomUUID(),UUID.randomUUID(),0,181,0);}
    private FoodEndpointBirthRecord born(FoodEndpointReceipt.Identity i){return new FoodEndpointBirthRecord(FoodEndpointBirth.create(journal,i,UUID.randomUUID(),index.sequence()+1),image(4));}
    private FoodEndpointReceipt anchor(FoodEndpointReceipt.Identity i,FoodInventoryImage image){return FoodEndpointReceipt.create(journal,i,0,UUID.randomUUID(),null,FoodEndpointReceipt.Phase.ANCHOR,FoodEndpointReceipt.ZERO_HASH,image.digest(),index.sequence()+1);}
    private FoodTransactionWal.Frame frame(FoodTransactionWal.Kind kind,UUID op,byte[] payload)throws Exception{
        var event=FoodTransactionWal.Event.capture(kind,op,null,payload);long sequence=index.sequence()+1;
        String text=sequence+"|"+kind+"|"+op+"|none|"+event.payload()+"|"+index.headHash();
        String hash=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.US_ASCII)));
        return new FoodTransactionWal.Frame(sequence,index.headHash(),hash,event);
    }
    private void append(FoodTransactionWal.Kind kind,UUID op,byte[] payload)throws Exception{var f=frame(kind,op,payload);index=index.acceptForced(f,lookup);frames.add(f);}
    private void reject(FoodTransactionWal.Kind kind,UUID op,byte[] payload)throws Exception{var f=frame(kind,op,payload);var same=index;assertThrows(IllegalArgumentException.class,()->index.acceptForced(f,lookup));assertSame(same,index);}
    private void open()throws Exception{append(FoodTransactionWal.Kind.OWNER_OPEN,UUID.randomUUID(),FoodTransactionJournalIndex.birthOwnerPayload());}
    private void register(FoodEndpointBirthRecord b)throws Exception{append(FoodTransactionWal.Kind.BIRTH,b.birth().operationId(),b.encode());}
    void abandonmentOperationReplaysExactlyAndCannotBeReplacedByFreshCancel()throws Exception {
        open();var b=born(identity());register(b);UUID id=b.birth().identity().endpointId(),cancel=UUID.randomUUID();
        assertNull(index.birthAbandonmentOperation(id));var before=index;
        append(FoodTransactionWal.Kind.BIRTH_ABANDONED,cancel,b.encode());assertEquals(cancel,index.birthAbandonmentOperation(id));
        assertNull(before.birthAbandonmentOperation(id));open();
        var replay=FoodTransactionJournalIndex.replay(new FoodTransactionWal.Loaded(journal,frames),lookup);
        assertEquals(cancel,replay.birthAbandonmentOperation(id));assertNull(replay.birthAbandonmentOperation(UUID.randomUUID()));
        reject(FoodTransactionWal.Kind.BIRTH_ABANDONED,UUID.randomUUID(),b.encode());assertEquals(cancel,index.birthAbandonmentOperation(id));
        assertEquals(Set.of(id),index.abandonedBirths());
    }
    void abandonmentIsIrreversibleMetadataOnlyAndReplayPreservesExactRegistration()throws Exception {
        open();var b=born(identity());register(b);UUID id=b.birth().identity().endpointId();var previous=index;
        append(FoodTransactionWal.Kind.BIRTH_ABANDONED,UUID.randomUUID(),b.encode());
        assertTrue(index.birthAbandoned(id));assertFalse(previous.birthAbandoned(id));assertFalse(index.birthHistorical(id));
        assertEquals(b.birth(),index.birth(id).birth());assertArrayEquals(b.image().bytes(),index.birth(id).image().bytes());
        assertNull(index.endpoint(id));assertTrue(index.transactions().isEmpty());assertTrue(index.knownHeads().isEmpty());assertEquals(0,index.activeCount());
        assertEquals(FoodTransactionJournalIndex.SnapshotMatch.CONFLICT,index.validateBirthSnapshot(b.birth(),b.image()));
        assertThrows(UnsupportedOperationException.class,()->index.abandonedBirths().clear());
        open();var replay=FoodTransactionJournalIndex.replay(new FoodTransactionWal.Loaded(journal,frames),lookup);
        assertTrue(replay.birthAbandoned(id));assertEquals(b.birth(),replay.birth(id).birth());assertArrayEquals(b.image().bytes(),replay.birth(id).image().bytes());
        assertFalse(replay.birthHistorical(id));assertNull(replay.endpoint(id));
    }
    void abandonmentRejectsUnknownIdentityChangedImageAndCorruptPayload()throws Exception {
        open();var b=born(identity());register(b);
        reject(FoodTransactionWal.Kind.BIRTH_ABANDONED,UUID.randomUUID(),born(identity()).encode());
        var i=b.birth().identity();var replacement=new FoodEndpointReceipt.Identity(i.kind(),i.cityId(),i.dimension(),i.endpointId(),UUID.randomUUID(),i.x(),i.y(),i.z());
        var changed=new FoodEndpointBirthRecord(FoodEndpointBirth.create(journal,replacement,b.birth().operationId(),b.birth().requiredWalSequence()),b.image());
        reject(FoodTransactionWal.Kind.BIRTH_ABANDONED,UUID.randomUUID(),changed.encode());
        reject(FoodTransactionWal.Kind.BIRTH_ABANDONED,UUID.randomUUID(),new FoodEndpointBirthRecord(b.birth(),image(2)).encode());
        var inv=new SimpleInventory(8);var stack=new ItemStack(Items.CARROT,4);var data=new net.minecraft.nbt.NbtCompound();data.putString("origin","foreign");
        stack.set(net.minecraft.component.DataComponentTypes.CUSTOM_DATA,net.minecraft.component.type.NbtComponent.of(data));inv.setStack(5,stack);
        reject(FoodTransactionWal.Kind.BIRTH_ABANDONED,UUID.randomUUID(),new FoodEndpointBirthRecord(b.birth(),FoodInventoryImage.capture(inv,lookup)).encode());
        var raw=FoodInventoryImage.readCanonical(b.encode(),FoodTransactionWal.MAX_PAYLOAD_BYTES);raw.putInt("schema",2);
        reject(FoodTransactionWal.Kind.BIRTH_ABANDONED,UUID.randomUUID(),FoodInventoryImage.canonicalBytes(raw,FoodTransactionWal.MAX_PAYLOAD_BYTES));
        assertFalse(index.birthAbandoned(i.endpointId()));
    }
    void abandonmentCannotReuseGlobalOperationOrBeRetiredAgain()throws Exception {
        open();var b=born(identity());register(b);
        reject(FoodTransactionWal.Kind.BIRTH_ABANDONED,b.birth().operationId(),b.encode());
        reject(FoodTransactionWal.Kind.BIRTH_ABANDONED,frames.getFirst().event().transactionId(),b.encode());
        var other=born(identity());register(other);UUID cancellation=UUID.randomUUID();
        append(FoodTransactionWal.Kind.BIRTH_ABANDONED,cancellation,b.encode());
        reject(FoodTransactionWal.Kind.BIRTH_ABANDONED,cancellation,b.encode());reject(FoodTransactionWal.Kind.BIRTH_ABANDONED,UUID.randomUUID(),b.encode());
        reject(FoodTransactionWal.Kind.BIRTH_ABANDONED,cancellation,other.encode());
        reject(FoodTransactionWal.Kind.BIRTH_RETIRED,UUID.randomUUID(),b.encode());
        assertTrue(index.birthAbandoned(b.birth().identity().endpointId()));assertFalse(index.birthAbandoned(other.birth().identity().endpointId()));
    }
    void retiredOrEverFinancialBirthCannotBeAbandoned()throws Exception {
        open();var retired=born(identity());register(retired);append(FoodTransactionWal.Kind.BIRTH_RETIRED,UUID.randomUUID(),retired.encode());
        reject(FoodTransactionWal.Kind.BIRTH_ABANDONED,UUID.randomUUID(),retired.encode());
        var b=born(identity());register(b);var receipt=anchor(b.birth().identity(),b.image());
        append(FoodTransactionWal.Kind.ANCHOR,receipt.operationId(),new FoodEndpointAnchorRecord(receipt,b.image(),b.birth()).encode());
        reject(FoodTransactionWal.Kind.BIRTH_ABANDONED,UUID.randomUUID(),b.encode());
        append(FoodTransactionWal.Kind.ANCHOR_RETIRED,UUID.randomUUID(),new FoodEndpointAnchorRecord(receipt,b.image(),b.birth()).encode());
        reject(FoodTransactionWal.Kind.BIRTH_ABANDONED,UUID.randomUUID(),b.encode());assertFalse(index.birthAbandoned(b.birth().identity().endpointId()));
    }
    void abandonedBirthRejectsLateAnchorPositiveValidationAndReplacementAddress()throws Exception {
        open();var i=new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.BARREL,city,"minecraft:overworld",UUID.randomUUID(),UUID.randomUUID(),2,-60,0);
        var originalImage=FoodInventoryImage.capture(new SimpleInventory(27),lookup);
        var b=new FoodEndpointBirthRecord(FoodEndpointBirth.create(journal,i,UUID.randomUUID(),index.sequence()+1),originalImage);register(b);
        append(FoodTransactionWal.Kind.BIRTH_ABANDONED,UUID.randomUUID(),b.encode());
        var late=anchor(i,originalImage);reject(FoodTransactionWal.Kind.ANCHOR,late.operationId(),new FoodEndpointAnchorRecord(late,originalImage,b.birth()).encode());
        assertEquals(FoodTransactionJournalIndex.SnapshotMatch.CONFLICT,index.validateBirthSnapshot(b.birth(),originalImage));
        assertEquals(FoodTransactionJournalIndex.SnapshotMatch.CONFLICT,index.validateSnapshot(late,originalImage));
        assertEquals(FoodTransactionJournalIndex.SnapshotMatch.CONFLICT,index.validateHistoricalSnapshot(late,originalImage));
        var sameId=new FoodEndpointBirthRecord(FoodEndpointBirth.create(journal,i,UUID.randomUUID(),index.sequence()+1),originalImage);
        reject(FoodTransactionWal.Kind.BIRTH,sameId.birth().operationId(),sameId.encode());
        var newIdentity=new FoodEndpointReceipt.Identity(i.kind(),UUID.randomUUID(),i.dimension(),UUID.randomUUID(),UUID.randomUUID(),i.x(),i.y(),i.z());
        var atAddress=new FoodEndpointBirthRecord(FoodEndpointBirth.create(journal,newIdentity,UUID.randomUUID(),index.sequence()+1),originalImage);
        reject(FoodTransactionWal.Kind.BIRTH,atAddress.birth().operationId(),atAddress.encode());
        var elsewhere=new FoodEndpointReceipt.Identity(i.kind(),city,i.dimension(),UUID.randomUUID(),UUID.randomUUID(),6,-60,0);
        var unrelated=new FoodEndpointBirthRecord(FoodEndpointBirth.create(journal,elsewhere,UUID.randomUUID(),index.sequence()+1),originalImage);register(unrelated);
        assertTrue(index.birthAbandoned(i.endpointId()));assertFalse(index.birthAbandoned(elsewhere.endpointId()));
    }
    void abandonmentParentAndCrossJournalAreRejected()throws Exception {
        open();var b=born(identity());register(b);
        var foreign=new FoodEndpointBirthRecord(FoodEndpointBirth.create(UUID.randomUUID(),b.birth().identity(),b.birth().operationId(),b.birth().requiredWalSequence()),b.image());
        reject(FoodTransactionWal.Kind.BIRTH_ABANDONED,UUID.randomUUID(),foreign.encode());
        UUID cancellation=UUID.randomUUID(),parent=UUID.randomUUID();var event=FoodTransactionWal.Event.capture(FoodTransactionWal.Kind.BIRTH_ABANDONED,cancellation,parent,b.encode());
        long sequence=index.sequence()+1;String content=sequence+"|BIRTH_ABANDONED|"+cancellation+"|"+parent+"|"+event.payload()+"|"+index.headHash();
        String hash=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content.getBytes(StandardCharsets.US_ASCII)));
        var frame=new FoodTransactionWal.Frame(sequence,index.headHash(),hash,event);var before=index;
        assertThrows(IllegalArgumentException.class,()->index.acceptForced(frame,lookup));assertSame(before,index);
    }
    void abandonedTombstonesRemainBoundedWithoutEvictionOrCapacityRefund()throws Exception {
        open();FoodEndpointBirthRecord first=null;
        for(int n=0;n<FoodTransactionJournalIndex.MAX_ENDPOINTS;n++){var b=born(identity());register(b);if(first==null)first=b;
            append(FoodTransactionWal.Kind.BIRTH_ABANDONED,UUID.randomUUID(),b.encode());}
        assertEquals(256,index.births().size());assertEquals(256,index.abandonedBirths().size());
        assertEquals(first.birth(),index.birth(first.birth().identity().endpointId()).birth());
        var extra=born(identity());reject(FoodTransactionWal.Kind.BIRTH,extra.birth().operationId(),extra.encode());
    }
    void markerIsStickyAndLegacyEndpointsAreNotSilentlyBorn()throws Exception{
        var old=anchor(identity(),image(4));append(FoodTransactionWal.Kind.ANCHOR,old.operationId(),new FoodEndpointAnchorRecord(old,image(4)).encode());
        append(FoodTransactionWal.Kind.ANCHOR_RETIRED,UUID.randomUUID(),new FoodEndpointAnchorRecord(old,image(4)).encode());open();
        append(FoodTransactionWal.Kind.OWNER_OPEN,UUID.randomUUID(),new byte[0]);assertTrue(index.birthRequired());assertTrue(index.births().isEmpty());
        var fresh=anchor(identity(),image(4));reject(FoodTransactionWal.Kind.ANCHOR,fresh.operationId(),new FoodEndpointAnchorRecord(fresh,image(4)).encode());
        var baseline=FoodEndpointReceipt.create(journal,old.identity(),1,UUID.randomUUID(),UUID.randomUUID(),FoodEndpointReceipt.Phase.BASELINE,old.headHash(),image(2).digest(),index.sequence()+1);
        append(FoodTransactionWal.Kind.ANCHOR,baseline.operationId(),new FoodEndpointAnchorRecord(baseline,image(2)).encode());assertNull(index.birth(old.identity().endpointId()));
        reject(FoodTransactionWal.Kind.OWNER_OPEN,UUID.randomUUID(),"other-protocol".getBytes(StandardCharsets.UTF_8));
        var replay=FoodTransactionJournalIndex.replay(new FoodTransactionWal.Loaded(journal,frames),lookup);assertTrue(replay.birthRequired());assertEquals(baseline,replay.endpoint(old.identity().endpointId()).receipt());
    }
    void birthBeforeAnchorRejectsMissingForeignAndDifferentFrozenImage()throws Exception{
        open();var b=born(identity());register(b);var receipt=anchor(b.birth().identity(),b.image());
        reject(FoodTransactionWal.Kind.ANCHOR,receipt.operationId(),new FoodEndpointAnchorRecord(receipt,b.image()).encode());
        var different=anchor(b.birth().identity(),image(2));reject(FoodTransactionWal.Kind.ANCHOR,different.operationId(),new FoodEndpointAnchorRecord(different,image(2),b.birth()).encode());
        var forged=FoodEndpointBirth.create(journal,b.birth().identity(),UUID.randomUUID(),b.birth().requiredWalSequence());
        reject(FoodTransactionWal.Kind.ANCHOR,receipt.operationId(),new FoodEndpointAnchorRecord(receipt,b.image(),forged).encode());
        assertEquals(FoodTransactionJournalIndex.SnapshotMatch.CONFLICT,index.validateBirthSnapshot(b.birth(),image(2)));
        append(FoodTransactionWal.Kind.ANCHOR,receipt.operationId(),new FoodEndpointAnchorRecord(receipt,b.image(),b.birth()).encode());
        assertEquals(FoodTransactionJournalIndex.SnapshotMatch.HISTORICAL_SEALED,index.validateBirthSnapshot(b.birth(),image(2)));
        assertEquals(FoodTransactionJournalIndex.SnapshotMatch.CONFLICT,index.validateSnapshot(receipt,image(2)));
        assertThrows(UnsupportedOperationException.class,()->index.births().clear());
    }
    void registrationRejectsDuplicateIncarnationSequenceOperationsAndExistingAssets()throws Exception{
        open();var b=born(identity());register(b);
        var dup=born(b.birth().identity());reject(FoodTransactionWal.Kind.BIRTH,dup.birth().operationId(),dup.encode());
        var i=identity();var shared=new FoodEndpointReceipt.Identity(i.kind(),i.cityId(),i.dimension(),i.endpointId(),b.birth().identity().incarnation(),i.x(),i.y(),i.z());
        var collision=born(shared);reject(FoodTransactionWal.Kind.BIRTH,collision.birth().operationId(),collision.encode());
        var badSequence=new FoodEndpointBirthRecord(FoodEndpointBirth.create(journal,identity(),UUID.randomUUID(),index.sequence()+2),image(4));
        reject(FoodTransactionWal.Kind.BIRTH,badSequence.birth().operationId(),badSequence.encode());
        var usedOp=new FoodEndpointBirthRecord(FoodEndpointBirth.create(journal,identity(),b.birth().operationId(),index.sequence()+1),image(4));
        reject(FoodTransactionWal.Kind.BIRTH,usedOp.birth().operationId(),usedOp.encode());
        var foreign=new FoodEndpointBirthRecord(FoodEndpointBirth.create(UUID.randomUUID(),identity(),UUID.randomUUID(),index.sequence()+1),image(4));
        reject(FoodTransactionWal.Kind.BIRTH,foreign.birth().operationId(),foreign.encode());
        var a=anchor(b.birth().identity(),b.image());append(FoodTransactionWal.Kind.ANCHOR,a.operationId(),new FoodEndpointAnchorRecord(a,b.image(),b.birth()).encode());
        var existing=born(a.identity());reject(FoodTransactionWal.Kind.BIRTH,existing.birth().operationId(),existing.encode());
    }
    void neutralBirthRetirementPreservesIdentityAndAllowsNewImageWithoutTransferCredit()throws Exception{
        open();var b=born(identity());register(b);UUID id=b.birth().identity().endpointId();
        reject(FoodTransactionWal.Kind.BIRTH_RETIRED,UUID.randomUUID(),new FoodEndpointBirthRecord(b.birth(),image(2)).encode());
        reject(FoodTransactionWal.Kind.BIRTH_RETIRED,b.birth().operationId(),b.encode());
        assertEquals(FoodTransactionJournalIndex.SnapshotMatch.EXACT_BEFORE,index.validateBirthSnapshot(b.birth(),b.image()));
        append(FoodTransactionWal.Kind.BIRTH_RETIRED,UUID.randomUUID(),b.encode());assertTrue(index.birthHistorical(id));assertNull(index.endpoint(id));assertTrue(index.transactions().isEmpty());
        assertArrayEquals(b.image().bytes(),index.birth(id).image().bytes());
        assertEquals(FoodTransactionJournalIndex.SnapshotMatch.HISTORICAL_SEALED,index.validateBirthSnapshot(b.birth(),image(2)));
        reject(FoodTransactionWal.Kind.BIRTH_RETIRED,UUID.randomUUID(),b.encode());
        var a=anchor(b.birth().identity(),image(2));append(FoodTransactionWal.Kind.ANCHOR,a.operationId(),new FoodEndpointAnchorRecord(a,image(2),b.birth()).encode());
        reject(FoodTransactionWal.Kind.BIRTH_RETIRED,UUID.randomUUID(),b.encode());
        var replay=FoodTransactionJournalIndex.replay(new FoodTransactionWal.Loaded(journal,frames),lookup);assertTrue(replay.birthHistorical(id));assertEquals(a,replay.endpoint(id).receipt());
    }
    void bornFinancialRetirementAndBaselineMustCarryExactBirthWhileFinancialImageGuardStaysIndependent()throws Exception{
        open();var b=born(identity());register(b);var a=anchor(b.birth().identity(),b.image());append(FoodTransactionWal.Kind.ANCHOR,a.operationId(),new FoodEndpointAnchorRecord(a,b.image(),b.birth()).encode());
        reject(FoodTransactionWal.Kind.ANCHOR_RETIRED,UUID.randomUUID(),new FoodEndpointAnchorRecord(a,b.image()).encode());
        append(FoodTransactionWal.Kind.ANCHOR_RETIRED,UUID.randomUUID(),new FoodEndpointAnchorRecord(a,b.image(),b.birth()).encode());
        var baseline=FoodEndpointReceipt.create(journal,a.identity(),1,UUID.randomUUID(),UUID.randomUUID(),FoodEndpointReceipt.Phase.BASELINE,a.headHash(),image(1).digest(),index.sequence()+1);
        reject(FoodTransactionWal.Kind.ANCHOR,baseline.operationId(),new FoodEndpointAnchorRecord(baseline,image(1)).encode());
        append(FoodTransactionWal.Kind.ANCHOR,baseline.operationId(),new FoodEndpointAnchorRecord(baseline,image(1),b.birth()).encode());
        assertEquals(FoodTransactionJournalIndex.SnapshotMatch.HISTORICAL_SEALED,index.validateBirthSnapshot(b.birth(),image(4)));
        assertEquals(FoodTransactionJournalIndex.SnapshotMatch.CONFLICT,index.validateSnapshot(baseline,image(4)));
        assertEquals(FoodTransactionJournalIndex.SnapshotMatch.EXACT_BEFORE,index.validateSnapshot(baseline,image(1)));
    }
    void capacityCountsBornAndLegacyAssetsOnceWithoutEviction()throws Exception{
        open();FoodEndpointBirthRecord first=null;
        for(int n=0;n<FoodTransactionJournalIndex.MAX_ENDPOINTS;n++){var b=born(identity());register(b);if(first==null)first=b;}
        assertEquals(256,index.births().size());var extra=born(identity());reject(FoodTransactionWal.Kind.BIRTH,extra.birth().operationId(),extra.encode());
        var a=anchor(first.birth().identity(),first.image());append(FoodTransactionWal.Kind.ANCHOR,a.operationId(),new FoodEndpointAnchorRecord(a,first.image(),first.birth()).encode());
        assertEquals(256,index.births().size());assertEquals(1,index.endpoints().size());
        assertEquals(first.birth(),index.birth(first.birth().identity().endpointId()).birth());
    }
    void bornTwoEndpointTransferKeepsBirthIdentityWhileCommitAndSealedUseFinancialImages()throws Exception{
        open();var source=new SimpleInventory(27);source.setStack(6,new ItemStack(Items.CARROT,4));var target=new SimpleInventory(8);
        var sourceImage=FoodInventoryImage.capture(source,lookup);var targetImage=FoodInventoryImage.capture(target,lookup);
        var i=identity();var sourceIdentity=new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.BARREL,city,i.dimension(),i.endpointId(),i.incarnation(),16,181,4);
        var sb=new FoodEndpointBirthRecord(FoodEndpointBirth.create(journal,sourceIdentity,UUID.randomUUID(),index.sequence()+1),sourceImage);register(sb);
        var tb=new FoodEndpointBirthRecord(FoodEndpointBirth.create(journal,identity(),UUID.randomUUID(),index.sequence()+1),targetImage);register(tb);
        var sa=anchor(sb.birth().identity(),sourceImage);append(FoodTransactionWal.Kind.ANCHOR,sa.operationId(),new FoodEndpointAnchorRecord(sa,sourceImage,sb.birth()).encode());
        var ta=anchor(tb.birth().identity(),targetImage);append(FoodTransactionWal.Kind.ANCHOR,ta.operationId(),new FoodEndpointAnchorRecord(ta,targetImage,tb.birth()).encode());
        var pickup=FoodPickupRecord.plan(journal,UUID.randomUUID(),UUID.randomUUID(),sa,ta,source,target,2,"jev-test",27,lookup).orElseThrow();
        append(FoodTransactionWal.Kind.PREPARE,pickup.transactionId(),pickup.encode());
        var marker=FoodTransactionJournalIndex.Transition.applied(pickup,index.sequence()+1);
        append(FoodTransactionWal.Kind.COMMIT,pickup.transactionId(),marker.encode());
        assertEquals(FoodTransactionJournalIndex.SnapshotMatch.EXACT_AFTER,index.validateSnapshot(marker.target(),pickup.targetAfterImage()));
        assertEquals(FoodTransactionJournalIndex.SnapshotMatch.HISTORICAL_SEALED,index.validateBirthSnapshot(tb.birth(),targetImage));
        assertEquals(FoodTransactionJournalIndex.SnapshotMatch.CONFLICT,index.validateSnapshot(marker.target(),targetImage));
        append(FoodTransactionWal.Kind.APPLIED,pickup.transactionId(),marker.encode());append(FoodTransactionWal.Kind.SEALED,pickup.transactionId(),marker.encode());
        assertEquals(FoodTransactionJournalIndex.SnapshotMatch.HISTORICAL_SEALED,index.validateSnapshot(marker.target(),image(1)));
        var replay=FoodTransactionJournalIndex.replay(new FoodTransactionWal.Loaded(journal,frames),lookup);
        assertEquals(sb.birth(),replay.birth(sb.birth().identity().endpointId()).birth());assertEquals(tb.birth(),replay.birth(tb.birth().identity().endpointId()).birth());
        assertEquals(FoodTransactionJournalIndex.Stage.SEALED,replay.transaction(pickup.transactionId()).stage());
    }
}
