package dev.zyzy.jev.city.durability;

import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.NbtComponent;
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

class FoodTransactionJournalIndexTest {
    private void run(String name)throws Throwable{MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodTransactionJournalIndexTestChecks",name);}
    @Test void legalReplayBindsExactActiveImagesButSealedNativeConsumptionIsHistorical()throws Throwable{run("legalReplayBindsExactActiveImagesButSealedNativeConsumptionIsHistorical");}
    @Test void missingDuplicateCrossScopeAndTamperedFramesFailClosedWithoutChangingIndex()throws Throwable{run("missingDuplicateCrossScopeAndTamperedFramesFailClosedWithoutChangingIndex");}
    @Test void abortCannotEraseCommitAndNewPickupRequiresExactSuccessorBaseline()throws Throwable{run("abortCannotEraseCommitAndNewPickupRequiresExactSuccessorBaseline");}
    @Test void anchorCodecOwnsBytesRejectsWrongComponentsRoutesAndNoncanonicalRegistryData()throws Throwable{run("anchorCodecOwnsBytesRejectsWrongComponentsRoutesAndNoncanonicalRegistryData");}
    @Test void activeEndpointCannotBeBorrowedAndMarkersCannotChangeOperationGenerationOrReceipts()throws Throwable{run("activeEndpointCannotBeBorrowedAndMarkersCannotChangeOperationGenerationOrReceipts");}
    @Test void ownerOpenIsRealMetadataWatermarkAndCannotCarryInventoryOrReuseOperation()throws Throwable{run("ownerOpenIsRealMetadataWatermarkAndCannotCarryInventoryOrReuseOperation");}
    @Test void delayedSaveCanValidateKnownHistoricalHeadButRecoveryCannotAcceptThatOldHead()throws Throwable{run("delayedSaveCanValidateKnownHistoricalHeadButRecoveryCannotAcceptThatOldHead");}
    @Test void retirementPreservesExactHeadImageAndNativeInventoryAndReplaysHistorically()throws Throwable{run("retirementPreservesExactHeadImageAndNativeInventoryAndReplaysHistorically");}
    @Test void retiredAnchorRequiresNewExactBaselineBeforeAnotherPrepare()throws Throwable{run("retiredAnchorRequiresNewExactBaselineBeforeAnotherPrepare");}
    @Test void baselineRetirementPreservesDirectSuccessorWithoutChangingItsImage()throws Throwable{run("baselineRetirementPreservesDirectSuccessorWithoutChangingItsImage");}
    @Test void repeatedRetirementWithSameOrFreshOperationIsRejected()throws Throwable{run("repeatedRetirementWithSameOrFreshOperationIsRejected");}
    @Test void unknownAndChangedReceiptIdentityCannotRetireExistingAnchor()throws Throwable{run("unknownAndChangedReceiptIdentityCannotRetireExistingAnchor");}
    @Test void retirementRejectsSameQuantityDifferentComponentsAndCorruptImagePayload()throws Throwable{run("retirementRejectsSameQuantityDifferentComponentsAndCorruptImagePayload");}
    @Test void preparedCommittedAndAppliedEndpointsCannotBeRetired()throws Throwable{run("preparedCommittedAndAppliedEndpointsCannotBeRetired");}
    @Test void retirementCannotReuseAnchorOrTransactionOperationOrHaveParent()throws Throwable{run("retirementCannotReuseAnchorOrTransactionOperationOrHaveParent");}
}

/** Synthetic forced-frame assertions test replay, not actual filesystem witnesses. */
class FoodTransactionJournalIndexTestChecks {
    private static RegistryWrapper.WrapperLookup lookup;
    static void initializeRegistries(){SharedConstants.createGameVersion();Bootstrap.initialize();lookup=BuiltinRegistries.createWrapperLookup();}
    private final UUID journal=UUID.randomUUID(),city=UUID.randomUUID(),tx=UUID.randomUUID(),op=UUID.randomUUID();
    private final SimpleInventory source=new SimpleInventory(27),target=new SimpleInventory(8);
    private FoodEndpointReceipt src,dst;
    private FoodTransactionJournalIndex index;
    private final List<FoodTransactionWal.Frame> frames=new ArrayList<>();
    private void setup(){
        source.setStack(5,marked(4,"real-source"));
        index=FoodTransactionJournalIndex.replay(new FoodTransactionWal.Loaded(journal,List.of()),lookup);
        src=anchor(FoodEndpointReceipt.Kind.BARREL,FoodInventoryImage.capture(source,lookup),1);
        dst=anchor(FoodEndpointReceipt.Kind.RESIDENT,FoodInventoryImage.capture(target,lookup),2);
        append(FoodTransactionWal.Kind.valueOf("ANCHOR"),src.operationId(),new FoodEndpointAnchorRecord(src,FoodInventoryImage.capture(source,lookup)).encode());
        append(FoodTransactionWal.Kind.valueOf("ANCHOR"),dst.operationId(),new FoodEndpointAnchorRecord(dst,FoodInventoryImage.capture(target,lookup)).encode());
    }
    private ItemStack marked(int count,String value){var stack=new ItemStack(Items.CARROT,count);var data=new NbtCompound();data.putString("origin",value);stack.set(DataComponentTypes.CUSTOM_DATA,NbtComponent.of(data));return stack;}
    private FoodEndpointReceipt anchor(FoodEndpointReceipt.Kind kind,FoodInventoryImage image,long sequence){
        return FoodEndpointReceipt.create(journal,new FoodEndpointReceipt.Identity(kind,city,"minecraft:overworld",UUID.randomUUID(),UUID.randomUUID(),5,181,3),
                0,UUID.randomUUID(),null,FoodEndpointReceipt.Phase.ANCHOR,FoodEndpointReceipt.ZERO_HASH,image.digest(),sequence);
    }
    private FoodPickupRecord record(){return FoodPickupRecord.plan(journal,tx,op,src,dst,source,target,2,"jev-test",17,lookup).orElseThrow();}
    private FoodTransactionWal.Frame frame(FoodTransactionWal.Kind kind,UUID transaction,byte[] payload)throws Exception{
        var event=FoodTransactionWal.Event.capture(kind,transaction,null,payload);long sequence=index.sequence()+1;
        String content=sequence+"|"+kind+"|"+transaction+"|none|"+event.payload()+"|"+index.headHash();
        String hash=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content.getBytes(StandardCharsets.US_ASCII)));
        return new FoodTransactionWal.Frame(sequence,index.headHash(),hash,event);
    }
    private void append(FoodTransactionWal.Kind kind,UUID transaction,byte[] payload){
        try{var frame=frame(kind,transaction,payload);index=index.acceptForced(frame,lookup);frames.add(frame);}
        catch(Exception failure){throw new AssertionError(failure);}
    }
    private void reject(FoodTransactionWal.Kind kind,UUID transaction,byte[] payload)throws Exception{
        var old=index;assertThrows(IllegalArgumentException.class,()->index.acceptForced(frame(kind,transaction,payload),lookup));assertSame(old,index);
    }
    private FoodTransactionJournalIndex.Transition commit(FoodPickupRecord record){
        var transition=FoodTransactionJournalIndex.Transition.applied(record,index.sequence()+1);
        append(FoodTransactionWal.Kind.COMMIT,tx,transition.encode());return transition;
    }
    private void seal(FoodTransactionJournalIndex.Transition transition){append(FoodTransactionWal.Kind.APPLIED,tx,transition.encode());append(FoodTransactionWal.Kind.SEALED,tx,transition.encode());}

    private byte[] retirement(FoodEndpointReceipt receipt,FoodInventoryImage image){return new FoodEndpointAnchorRecord(receipt,image).encode();}
    private void retireSource(UUID operation){append(FoodTransactionWal.Kind.ANCHOR_RETIRED,operation,retirement(src,FoodInventoryImage.capture(source,lookup)));}
    private FoodEndpointReceipt sourceBaseline(){
        var image=FoodInventoryImage.capture(source,lookup);var operation=UUID.randomUUID();
        var next=FoodEndpointReceipt.create(journal,src.identity(),src.revision()+1,operation,operation,
                FoodEndpointReceipt.Phase.BASELINE,src.headHash(),image.digest(),index.sequence()+1);
        append(FoodTransactionWal.Kind.ANCHOR,operation,retirement(next,image));return next;
    }
    void retirementPreservesExactHeadImageAndNativeInventoryAndReplaysHistorically(){
        setup();var old=index;var image=FoodInventoryImage.capture(source,lookup);retireSource(UUID.randomUUID());
        var retired=index.endpoint(src.identity().endpointId());
        assertEquals(src,retired.receipt());assertArrayEquals(image.bytes(),retired.image().bytes());
        assertTrue(retired.historical());assertNull(retired.activeTransaction());assertEquals(0,index.activeCount());assertTrue(index.transactions().isEmpty());
        assertFalse(old.endpoint(src.identity().endpointId()).historical());
        assertArrayEquals(image.bytes(),FoodInventoryImage.capture(source,lookup).bytes());assertEquals(4,source.getStack(5).getCount());assertTrue(target.isEmpty());
        assertTrue(index.knownHeads().get(src.headHash()).historical());assertFalse(index.endpoint(dst.identity().endpointId()).historical());
        var replay=FoodTransactionJournalIndex.replay(new FoodTransactionWal.Loaded(journal,frames),lookup);
        assertEquals(index.headHash(),replay.headHash());assertEquals(retired.receipt(),replay.endpoint(src.identity().endpointId()).receipt());
        assertArrayEquals(image.bytes(),replay.endpoint(src.identity().endpointId()).image().bytes());assertTrue(replay.endpoint(src.identity().endpointId()).historical());
        // Synthetic forced frames assert protocol state only, never native save or unlock proof.
    }
    void retiredAnchorRequiresNewExactBaselineBeforeAnotherPrepare()throws Exception{
        setup();retireSource(UUID.randomUUID());reject(FoodTransactionWal.Kind.PREPARE,tx,record().encode());
        src=sourceBaseline();var record=record();append(FoodTransactionWal.Kind.PREPARE,tx,record.encode());
        assertEquals(FoodTransactionJournalIndex.Stage.PREPARED,index.transaction(tx).stage());
        assertEquals(FoodTransactionJournalIndex.SnapshotMatch.EXACT_BEFORE,index.validateSnapshot(src,record.sourceBeforeImage()));
    }
    void baselineRetirementPreservesDirectSuccessorWithoutChangingItsImage(){
        setup();retireSource(UUID.randomUUID());var predecessor=src;src=sourceBaseline();
        assertTrue(src.isSuccessorOf(predecessor));assertFalse(index.endpoint(src.identity().endpointId()).historical());
        var image=FoodInventoryImage.capture(source,lookup);retireSource(UUID.randomUUID());
        assertEquals(src,index.endpoint(src.identity().endpointId()).receipt());assertTrue(index.endpoint(src.identity().endpointId()).historical());
        assertArrayEquals(image.bytes(),index.endpoint(src.identity().endpointId()).image().bytes());
        assertTrue(index.knownHeads().get(predecessor.headHash()).historical());assertTrue(index.knownHeads().get(src.headHash()).historical());
    }
    void repeatedRetirementWithSameOrFreshOperationIsRejected()throws Exception{
        setup();var operation=UUID.randomUUID();retireSource(operation);var bytes=retirement(src,FoodInventoryImage.capture(source,lookup));
        reject(FoodTransactionWal.Kind.ANCHOR_RETIRED,operation,bytes);reject(FoodTransactionWal.Kind.ANCHOR_RETIRED,UUID.randomUUID(),bytes);
    }
    void unknownAndChangedReceiptIdentityCannotRetireExistingAnchor()throws Exception{
        setup();var image=FoodInventoryImage.capture(source,lookup);var unknown=anchor(FoodEndpointReceipt.Kind.BARREL,image,1);
        reject(FoodTransactionWal.Kind.ANCHOR_RETIRED,UUID.randomUUID(),retirement(unknown,image));
        var changed=FoodEndpointReceipt.create(journal,src.identity(),0,UUID.randomUUID(),null,FoodEndpointReceipt.Phase.ANCHOR,
                FoodEndpointReceipt.ZERO_HASH,image.digest(),src.requiredWalSequence());
        reject(FoodTransactionWal.Kind.ANCHOR_RETIRED,UUID.randomUUID(),retirement(changed,image));
        var identity=src.identity();var replacement=new FoodEndpointReceipt.Identity(identity.kind(),identity.cityId(),identity.dimension(),identity.endpointId(),UUID.randomUUID(),identity.x(),identity.y(),identity.z());
        changed=FoodEndpointReceipt.create(journal,replacement,0,src.operationId(),null,FoodEndpointReceipt.Phase.ANCHOR,
                FoodEndpointReceipt.ZERO_HASH,image.digest(),src.requiredWalSequence());
        reject(FoodTransactionWal.Kind.ANCHOR_RETIRED,UUID.randomUUID(),retirement(changed,image));
    }
    void retirementRejectsSameQuantityDifferentComponentsAndCorruptImagePayload()throws Exception{
        setup();var other=new SimpleInventory(27);other.setStack(5,marked(4,"another-origin"));var image=FoodInventoryImage.capture(other,lookup);
        var changed=FoodEndpointReceipt.create(journal,src.identity(),0,src.operationId(),null,FoodEndpointReceipt.Phase.ANCHOR,
                FoodEndpointReceipt.ZERO_HASH,image.digest(),src.requiredWalSequence());
        reject(FoodTransactionWal.Kind.ANCHOR_RETIRED,UUID.randomUUID(),retirement(changed,image));
        var raw=FoodInventoryImage.readCanonical(retirement(src,FoodInventoryImage.capture(source,lookup)),FoodTransactionWal.MAX_PAYLOAD_BYTES);
        raw.putByteArray("image",image.bytes());
        reject(FoodTransactionWal.Kind.ANCHOR_RETIRED,UUID.randomUUID(),FoodInventoryImage.canonicalBytes(raw,FoodTransactionWal.MAX_PAYLOAD_BYTES));
    }
    void preparedCommittedAndAppliedEndpointsCannotBeRetired()throws Exception{
        setup();var record=record();var bytes=retirement(src,record.sourceBeforeImage());var targetBytes=retirement(dst,record.targetBeforeImage());
        append(FoodTransactionWal.Kind.PREPARE,tx,record.encode());
        reject(FoodTransactionWal.Kind.ANCHOR_RETIRED,UUID.randomUUID(),bytes);reject(FoodTransactionWal.Kind.ANCHOR_RETIRED,UUID.randomUUID(),targetBytes);
        var marker=commit(record);reject(FoodTransactionWal.Kind.ANCHOR_RETIRED,UUID.randomUUID(),bytes);reject(FoodTransactionWal.Kind.ANCHOR_RETIRED,UUID.randomUUID(),targetBytes);
        append(FoodTransactionWal.Kind.APPLIED,tx,marker.encode());reject(FoodTransactionWal.Kind.ANCHOR_RETIRED,UUID.randomUUID(),bytes);
        assertEquals(FoodTransactionJournalIndex.Stage.APPLIED,index.transaction(tx).stage());assertEquals(1,index.activeCount());
    }
    void retirementCannotReuseAnchorOrTransactionOperationOrHaveParent()throws Exception{
        setup();var bytes=retirement(src,FoodInventoryImage.capture(source,lookup));
        reject(FoodTransactionWal.Kind.ANCHOR_RETIRED,src.operationId(),bytes);reject(FoodTransactionWal.Kind.ANCHOR_RETIRED,dst.operationId(),bytes);
        var record=record();append(FoodTransactionWal.Kind.PREPARE,tx,record.encode());append(FoodTransactionWal.Kind.ABORT,tx,FoodTransactionJournalIndex.Transition.abort(record).encode());
        src=sourceBaseline();bytes=retirement(src,FoodInventoryImage.capture(source,lookup));
        reject(FoodTransactionWal.Kind.ANCHOR_RETIRED,tx,bytes);reject(FoodTransactionWal.Kind.ANCHOR_RETIRED,op,bytes);
        var operation=UUID.randomUUID();var parent=UUID.randomUUID();var event=FoodTransactionWal.Event.capture(FoodTransactionWal.Kind.ANCHOR_RETIRED,operation,parent,bytes);
        long sequence=index.sequence()+1;var body=sequence+"|"+event.kind()+"|"+operation+"|"+parent+"|"+event.payload()+"|"+index.headHash();
        var hash=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(body.getBytes(StandardCharsets.US_ASCII)));
        var bad=new FoodTransactionWal.Frame(sequence,index.headHash(),hash,event);var old=index;
        assertThrows(IllegalArgumentException.class,()->index.acceptForced(bad,lookup));assertSame(old,index);
    }

    void legalReplayBindsExactActiveImagesButSealedNativeConsumptionIsHistorical(){
        setup();var original=index;var record=record();append(FoodTransactionWal.Kind.PREPARE,tx,record.encode());
        assertEquals(0,original.activeCount());assertEquals(1,index.activeCount());
        assertThrows(UnsupportedOperationException.class,()->index.endpoints().clear());
        var transition=commit(record);
        assertEquals(FoodTransactionJournalIndex.SnapshotMatch.EXACT_BEFORE,index.validateSnapshot(src,record.sourceBeforeImage()));
        assertEquals(FoodTransactionJournalIndex.SnapshotMatch.EXACT_AFTER,index.validateSnapshot(transition.source(),record.sourceAfterImage()));
        assertEquals(FoodTransactionJournalIndex.SnapshotMatch.CONFLICT,index.validateSnapshot(src,record.sourceAfterImage()));
        assertEquals(FoodTransactionJournalIndex.SnapshotMatch.CONFLICT,index.validateSnapshot(transition.target(),record.targetBeforeImage()));
        seal(transition);assertEquals(0,index.activeCount());
        var consumed=FoodInventoryImage.capture(new SimpleInventory(8),lookup);
        assertEquals(FoodTransactionJournalIndex.SnapshotMatch.HISTORICAL_SEALED,index.validateSnapshot(transition.target(),consumed));
        assertEquals(FoodTransactionJournalIndex.SnapshotMatch.CONFLICT,index.validateSnapshot(dst,consumed));
        var replay=FoodTransactionJournalIndex.replay(new FoodTransactionWal.Loaded(journal,frames),lookup);
        assertEquals(index.headHash(),replay.headHash());assertEquals(index.endpoints().keySet(),replay.endpoints().keySet());
        for(var id:index.endpoints().keySet()) {
            assertEquals(index.endpoint(id).receipt(),replay.endpoint(id).receipt());
            assertArrayEquals(index.endpoint(id).image().bytes(),replay.endpoint(id).image().bytes());
        }
        assertEquals(FoodTransactionJournalIndex.Stage.SEALED,replay.transaction(tx).stage());
        assertArrayEquals(record.encode(),replay.transaction(tx).record().encode());
    }
    void missingDuplicateCrossScopeAndTamperedFramesFailClosedWithoutChangingIndex()throws Exception{
        setup();var record=record();reject(FoodTransactionWal.Kind.COMMIT,tx,FoodTransactionJournalIndex.Transition.applied(record,3).encode());
        var prepare=frame(FoodTransactionWal.Kind.PREPARE,tx,record.encode());
        assertThrows(IllegalArgumentException.class,()->index.acceptForced(new FoodTransactionWal.Frame(prepare.sequence()+1,prepare.previousHash(),prepare.hash(),prepare.event()),lookup));
        assertThrows(IllegalArgumentException.class,()->index.acceptForced(new FoodTransactionWal.Frame(prepare.sequence(),prepare.previousHash(),"f".repeat(64),prepare.event()),lookup));
        var unknown=anchor(FoodEndpointReceipt.Kind.BARREL,record.sourceBeforeImage(),1);
        var forged=FoodPickupRecord.plan(journal,UUID.randomUUID(),UUID.randomUUID(),unknown,dst,source,target,2,"jev",17,lookup).orElseThrow();
        reject(FoodTransactionWal.Kind.PREPARE,forged.transactionId(),forged.encode());
        var otherJournal=UUID.randomUUID();var foreign=FoodEndpointReceipt.create(otherJournal,src.identity(),0,UUID.randomUUID(),null,
                FoodEndpointReceipt.Phase.ANCHOR,FoodEndpointReceipt.ZERO_HASH,record.sourceBeforeImage().digest(),3);
        reject(FoodTransactionWal.Kind.valueOf("ANCHOR"),foreign.operationId(),new FoodEndpointAnchorRecord(foreign,record.sourceBeforeImage()).encode());
        append(FoodTransactionWal.Kind.PREPARE,tx,record.encode());reject(FoodTransactionWal.Kind.PREPARE,tx,record.encode());
    }
    void abortCannotEraseCommitAndNewPickupRequiresExactSuccessorBaseline()throws Exception{
        setup();var record=record();append(FoodTransactionWal.Kind.PREPARE,tx,record.encode());
        append(FoodTransactionWal.Kind.ABORT,tx,FoodTransactionJournalIndex.Transition.abort(record).encode());
        assertEquals(0,index.activeCount());assertEquals(FoodTransactionJournalIndex.Stage.ABORTED,index.transaction(tx).stage());
        var another=FoodPickupRecord.plan(journal,UUID.randomUUID(),UUID.randomUUID(),src,dst,source,target,2,"jev",18,lookup).orElseThrow();
        reject(FoodTransactionWal.Kind.PREPARE,another.transactionId(),another.encode());
        var old=src;var image=FoodInventoryImage.capture(source,lookup);UUID baseOp=UUID.randomUUID();
        src=FoodEndpointReceipt.create(journal,old.identity(),old.revision()+1,baseOp,baseOp,FoodEndpointReceipt.Phase.valueOf("BASELINE"),old.headHash(),image.digest(),index.sequence()+1);
        append(FoodTransactionWal.Kind.valueOf("ANCHOR"),baseOp,new FoodEndpointAnchorRecord(src,image).encode());
        var targetImage=FoodInventoryImage.capture(target,lookup);baseOp=UUID.randomUUID();old=dst;
        dst=FoodEndpointReceipt.create(journal,old.identity(),old.revision()+1,baseOp,baseOp,FoodEndpointReceipt.Phase.valueOf("BASELINE"),old.headHash(),targetImage.digest(),index.sequence()+1);
        append(FoodTransactionWal.Kind.valueOf("ANCHOR"),baseOp,new FoodEndpointAnchorRecord(dst,targetImage).encode());
        another=FoodPickupRecord.plan(journal,UUID.randomUUID(),UUID.randomUUID(),src,dst,source,target,2,"jev",18,lookup).orElseThrow();
        append(FoodTransactionWal.Kind.PREPARE,another.transactionId(),another.encode());
        var transition=FoodTransactionJournalIndex.Transition.applied(another,index.sequence()+1);
        append(FoodTransactionWal.Kind.COMMIT,another.transactionId(),transition.encode());
        reject(FoodTransactionWal.Kind.ABORT,another.transactionId(),FoodTransactionJournalIndex.Transition.abort(another).encode());
        assertEquals(FoodTransactionJournalIndex.Stage.COMMITTED,index.transaction(another.transactionId()).stage());
    }
    void anchorCodecOwnsBytesRejectsWrongComponentsRoutesAndNoncanonicalRegistryData(){
        setup();var image=FoodInventoryImage.capture(source,lookup);var anchor=new FoodEndpointAnchorRecord(src,image);
        var input=anchor.encode();var decoded=FoodEndpointAnchorRecord.decode(input,lookup);Arrays.fill(input,(byte)0);
        assertEquals(src,decoded.receipt());assertArrayEquals(image.bytes(),decoded.image().bytes());
        var different=new SimpleInventory(27);different.setStack(5,marked(4,"different"));
        assertThrows(IllegalArgumentException.class,()->new FoodEndpointAnchorRecord(src,FoodInventoryImage.capture(different,lookup)));
        var raw=FoodInventoryImage.readCanonical(anchor.encode(),FoodTransactionWal.MAX_PAYLOAD_BYTES);
        raw.getCompound("receipt").getCompound("identity").putInt("x",999);
        assertThrows(IllegalArgumentException.class,()->FoodEndpointAnchorRecord.decode(FoodInventoryImage.canonicalBytes(raw,FoodTransactionWal.MAX_PAYLOAD_BYTES),lookup));
        var rawImage=FoodInventoryImage.readCanonical(image.bytes(),FoodInventoryImage.MAX_BYTES);
        rawImage.getList("slots",10).getCompound(5).getCompound("stack").putString("id","carrot");
        var shortImage=FoodInventoryImage.fromBytes(FoodInventoryImage.canonicalBytes(rawImage,FoodInventoryImage.MAX_BYTES));
        var shortReceipt=anchor(FoodEndpointReceipt.Kind.BARREL,shortImage,1);
        assertThrows(IllegalArgumentException.class,()->FoodEndpointAnchorRecord.decode(new FoodEndpointAnchorRecord(shortReceipt,shortImage).encode(),lookup));
    }
    void activeEndpointCannotBeBorrowedAndMarkersCannotChangeOperationGenerationOrReceipts()throws Exception{
        setup();var record=record();append(FoodTransactionWal.Kind.PREPARE,tx,record.encode());
        var concurrent=FoodPickupRecord.plan(journal,UUID.randomUUID(),UUID.randomUUID(),src,dst,source,target,1,"jev",18,lookup).orElseThrow();
        reject(FoodTransactionWal.Kind.PREPARE,concurrent.transactionId(),concurrent.encode());
        var correct=FoodTransactionJournalIndex.Transition.applied(record,index.sequence()+1);
        reject(FoodTransactionWal.Kind.COMMIT,tx,new FoodTransactionJournalIndex.Transition(correct.operationId(),18,correct.source(),correct.target()).encode());
        reject(FoodTransactionWal.Kind.COMMIT,tx,new FoodTransactionJournalIndex.Transition(UUID.randomUUID(),17,correct.source(),correct.target()).encode());
        reject(FoodTransactionWal.Kind.SEALED,tx,correct.encode());
        var committed=commit(record);
        reject(FoodTransactionWal.Kind.APPLIED,tx,new FoodTransactionJournalIndex.Transition(op,17,src,dst).encode());
        append(FoodTransactionWal.Kind.APPLIED,tx,committed.encode());reject(FoodTransactionWal.Kind.APPLIED,tx,committed.encode());
    }
    void ownerOpenIsRealMetadataWatermarkAndCannotCarryInventoryOrReuseOperation()throws Exception {
        index=FoodTransactionJournalIndex.replay(new FoodTransactionWal.Loaded(journal,List.of()),lookup);
        assertEquals(0,index.sequence());UUID opening=UUID.randomUUID();
        var kind=FoodTransactionWal.Kind.valueOf("OWNER_OPEN");
        reject(kind,opening,new byte[]{1});assertEquals(0,index.sequence());
        append(kind,opening,new byte[0]);assertEquals(1,index.sequence());
        assertTrue(index.endpoints().isEmpty());assertTrue(index.transactions().isEmpty());assertTrue(index.knownHeads().isEmpty());
        reject(kind,opening,new byte[0]);
    }
    void delayedSaveCanValidateKnownHistoricalHeadButRecoveryCannotAcceptThatOldHead() {
        setup();var record=record();append(FoodTransactionWal.Kind.PREPARE,tx,record.encode());var transition=commit(record);seal(transition);
        var nativeConsumed=FoodInventoryImage.capture(new SimpleInventory(8),lookup);UUID base=UUID.randomUUID();
        var baseline=FoodEndpointReceipt.create(journal,transition.target().identity(),transition.target().revision()+1,
                base,base,FoodEndpointReceipt.Phase.valueOf("BASELINE"),transition.target().headHash(),nativeConsumed.digest(),index.sequence()+1);
        append(FoodTransactionWal.Kind.valueOf("ANCHOR"),base,new FoodEndpointAnchorRecord(baseline,nativeConsumed).encode());
        assertEquals(FoodTransactionJournalIndex.SnapshotMatch.HISTORICAL_SEALED,index.validateHistoricalSnapshot(transition.target(),nativeConsumed));
        assertEquals(FoodTransactionJournalIndex.SnapshotMatch.CONFLICT,index.validateSnapshot(transition.target(),nativeConsumed));
        assertEquals(FoodTransactionJournalIndex.SnapshotMatch.EXACT_BEFORE,index.validateSnapshot(baseline,nativeConsumed));
        assertEquals(FoodTransactionJournalIndex.SnapshotMatch.CONFLICT,index.validateHistoricalSnapshot(baseline,record.targetAfterImage()));
        assertEquals(FoodTransactionJournalIndex.SnapshotMatch.EXACT_BEFORE,index.validateHistoricalSnapshot(dst,record.targetBeforeImage()));
        assertEquals(FoodTransactionJournalIndex.SnapshotMatch.CONFLICT,index.validateHistoricalSnapshot(dst,record.targetAfterImage()));
        assertThrows(UnsupportedOperationException.class,()->index.knownHeads().clear());
    }
}
