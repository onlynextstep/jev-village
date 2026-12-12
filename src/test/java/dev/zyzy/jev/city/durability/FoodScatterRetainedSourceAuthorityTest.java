package dev.zyzy.jev.city.durability;

import java.util.*;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.*;
import net.minecraft.registry.BuiltinRegistries;
import net.minecraft.registry.RegistryWrapper;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FoodScatterRetainedSourceAuthorityTest {
    private void run(String name)throws Throwable { MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodScatterRetainedSourceAuthorityTestChecks",name); }
    @Test void sealedHistoricalHeadUsesActualFullImageWithoutChangingOriginalR()throws Throwable {run("sealedHistoricalHeadUsesActualFullImageWithoutChangingOriginalR");}
    @Test void freshBaselineRequiresExactImageAndRejectsOriginalHeadRollback()throws Throwable {run("freshBaselineRequiresExactImageAndRejectsOriginalHeadRollback");}
    @Test void ordinaryForcedSuccessorReplaysAndPreservesOriginalParentBytes()throws Throwable {run("ordinaryForcedSuccessorReplaysAndPreservesOriginalParentBytes");}
    @Test void priorOwnerOnlyYieldsForExactUnfinishedOrdinarySourceLeg()throws Throwable {run("priorOwnerOnlyYieldsForExactUnfinishedOrdinarySourceLeg");}
    @Test void unsealedFixedRAndRemovedSourceNeverGainCurrentAuthority()throws Throwable {run("unsealedFixedRAndRemovedSourceNeverGainCurrentAuthority");}
    @Test void actualNativeMirrorBirthRouteAndComponentsAreAllRequired()throws Throwable {run("actualNativeMirrorBirthRouteAndComponentsAreAllRequired");}
    @Test void captureRequiresCurrentHeadSealAndBootWatermarks()throws Throwable {run("captureRequiresCurrentHeadSealAndBootWatermarks");}
    @Test void frozenSelectionAllowsUnrelatedRecordsButRejectsNewHeadAndBoot()throws Throwable {run("frozenSelectionAllowsUnrelatedRecordsButRejectsNewHeadAndBoot");}
}

/** Real Minecraft item/NBT codecs and forced WAL replay. No native IO proof. */
class FoodScatterRetainedSourceAuthorityTestChecks {
    private static RegistryWrapper.WrapperLookup lookup;
    static void initializeRegistries(){FoodSourceScatterTestChecks.initializeRegistries();lookup=BuiltinRegistries.createWrapperLookup();}
    static FoodSourceScatterTestChecks.F retained(){
        var f=new FoodSourceScatterTestChecks.F();f.prepared();
        f.put(FoodTransactionWal.Kind.SCATTER_RECONCILE,f.reconcile(Set.of(2)));
        f.saved(Set.of(2));f.put(FoodTransactionWal.Kind.SCATTER_CAPTURE,f.sourceCapture());
        f.put(FoodTransactionWal.Kind.SCATTER_SEALED,f.seal());return f;
    }
    private static FoodInventoryImage changed(FoodInventoryImage image,int carrots){
        var stacks=image.decodeStacks(lookup);stacks.set(0,carrots==0?ItemStack.EMPTY:new ItemStack(Items.CARROT,carrots));
        return FoodInventoryImage.fromStacks(stacks,lookup);
    }
    private static FoodEndpointReceipt baseline(FoodSourceScatterTestChecks.F f,FoodInventoryImage actual){
        var before=f.index.endpoint(f.id.endpointId()).receipt();var op=UUID.randomUUID();
        var receipt=FoodEndpointReceipt.create(f.journal,f.id,before.revision()+1,op,op,FoodEndpointReceipt.Phase.BASELINE,before.headHash(),actual.digest(),f.next());
        f.append(FoodTransactionWal.Kind.ANCHOR,op,null,new FoodEndpointAnchorRecord(receipt,actual,f.birth).encode());return receipt;
    }
    private static FoodSourceScatterRecords.Capture capture(FoodSourceScatterTestChecks.F f,FoodEndpointReceipt receipt,FoodInventoryImage image,long watermark){
        return new FoodSourceScatterRecords.Capture(f.plan.headHash(),f.op,FoodSourceScatterRecords.CaptureRole.SOURCE_AFTER_POSITIVE,Set.of(),f.key(f.sourceRoute,watermark),receipt,image,f.scatter().latestHash(),f.next());
    }
    private static byte[] raw(FoodSourceScatterTestChecks.F f,FoodEndpointReceipt receipt,FoodInventoryImage image,FoodEndpointBirth birth){
        var block=new NbtCompound();block.putString("id","minecraft:barrel");block.putInt("x",f.id.x());block.putInt("y",f.id.y());block.putInt("z",f.id.z());
        block.put(FoodEndpointReceipt.TAG,receipt.toNbt());block.put(FoodEndpointBirth.TAG,birth.toNbt());block.putByteArray(FoodEndpointState.INVENTORY_TAG,image.bytes());
        var slots=FoodInventoryImage.readCanonical(image.bytes(),FoodInventoryImage.MAX_BYTES).getList("slots",10);var items=new NbtList();
        for(int i=0;i<27;i++)if(slots.getCompound(i).contains("stack",10)){var stack=slots.getCompound(i).getCompound("stack").copy();stack.putByte("Slot",(byte)i);items.add(stack);}
        block.put("Items",items);var list=new NbtList();list.add(block);var chunk=new NbtCompound();chunk.putInt("xPos",0);chunk.putInt("zPos",0);chunk.put("block_entities",list);
        try{return FoodSaveAdmissionBridge.encodeNative(chunk);}catch(java.io.IOException error){throw new AssertionError(error);}
    }
    private static FoodPickupRecord prepareOrdinary(FoodSourceScatterTestChecks.F f){
        var source=f.index.endpoint(f.id.endpointId());var image=source.image();
        var identity=new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.RESIDENT,f.city,f.id.dimension(),UUID.randomUUID(),UUID.randomUUID(),0,1,1);
        var empty=FoodInventoryImage.fromStacks(Collections.nCopies(8,ItemStack.EMPTY),lookup);var born=FoodEndpointBirth.create(f.journal,identity,UUID.randomUUID(),f.next());
        f.append(FoodTransactionWal.Kind.BIRTH,born.operationId(),null,new FoodEndpointBirthRecord(born,empty).encode());
        var target=FoodEndpointReceipt.create(f.journal,identity,0,UUID.randomUUID(),null,FoodEndpointReceipt.Phase.ANCHOR,FoodEndpointReceipt.ZERO_HASH,empty.digest(),f.next());
        f.append(FoodTransactionWal.Kind.ANCHOR,target.operationId(),null,new FoodEndpointAnchorRecord(target,empty,born).encode());
        var inventory=new ArrayList<ItemStack>(Collections.nCopies(8,ItemStack.EMPTY));inventory.set(0,new ItemStack(Items.CARROT,2));
        var record=FoodPickupRecord.create(f.journal,UUID.randomUUID(),UUID.randomUUID(),source.receipt(),target,image,changed(image,3),empty,FoodInventoryImage.fromStacks(inventory,lookup),0,0,2,"jev-test",0,lookup);
        f.append(FoodTransactionWal.Kind.PREPARE,record.transactionId(),null,record.encode());return record;
    }
    void sealedHistoricalHeadUsesActualFullImageWithoutChangingOriginalR(){
        var f=retained();var root=f.scatter().reconcile();var original=root.encode();var seal=f.scatter().seal().encode();var actual=changed(root.afterImage(),4);
        var current=FoodScatterRetainedSourceAuthority.requireCurrent(f.index,f.op,root.sourceAfter(),actual,f.birth);
        assertTrue(current.historical());assertArrayEquals(actual.bytes(),current.image().bytes());current.requireActualRaw(f.sourceRoute,raw(f,root.sourceAfter(),actual,f.birth));
        var intent=capture(f,root.sourceAfter(),actual,f.index.sequence());f.put(FoodTransactionWal.Kind.SCATTER_CAPTURE,intent);
        assertArrayEquals(original,f.scatter().reconcile().encode());assertArrayEquals(seal,f.scatter().seal().encode());
        assertArrayEquals(root.afterImage().bytes(),f.index.endpoint(f.id.endpointId()).image().bytes());assertEquals(intent.headHash(),f.scatter().latestSourceCapture().headHash());
    }
    void freshBaselineRequiresExactImageAndRejectsOriginalHeadRollback(){
        var f=retained();var root=f.scatter().sourceReceipt();var actual=changed(f.scatter().sourceImage(),4);var head=baseline(f,actual);
        var current=FoodScatterRetainedSourceAuthority.requireCurrent(f.index,f.op,head,actual,f.birth);assertFalse(current.historical());
        assertThrows(IllegalArgumentException.class,()->FoodScatterRetainedSourceAuthority.requireCurrent(f.index,f.op,head,changed(actual,5),f.birth));
        var sameCounts=actual.decodeStacks(lookup);sameCounts.set(4,new ItemStack(Items.IRON_INGOT,sameCounts.get(4).getCount()));
        var wrongComponents=FoodInventoryImage.fromStacks(sameCounts,lookup);
        assertNotEquals(actual.digest(),wrongComponents.digest());
        assertThrows(IllegalArgumentException.class,()->FoodScatterRetainedSourceAuthority.requireCurrent(f.index,f.op,head,wrongComponents,f.birth));
        assertThrows(IllegalArgumentException.class,()->FoodScatterRetainedSourceAuthority.requireCurrent(f.index,f.op,root,actual,f.birth));
        var forged=FoodEndpointReceipt.create(f.journal,f.id,head.revision()+1,UUID.randomUUID(),UUID.randomUUID(),FoodEndpointReceipt.Phase.BASELINE,"f".repeat(64),actual.digest(),f.next());
        var unchanged=f.index;assertThrows(IllegalArgumentException.class,()->f.append(FoodTransactionWal.Kind.ANCHOR,forged.operationId(),null,new FoodEndpointAnchorRecord(forged,actual,f.birth).encode()));assertSame(unchanged,f.index);
        f.reject(FoodTransactionWal.Kind.SCATTER_CAPTURE,capture(f,root,actual,f.index.sequence()));f.put(FoodTransactionWal.Kind.SCATTER_CAPTURE,capture(f,head,actual,f.index.sequence()));
        assertEquals(head,f.index.endpoint(f.id.endpointId()).receipt());
    }
    void ordinaryForcedSuccessorReplaysAndPreservesOriginalParentBytes(){
        var f=retained();var original=f.scatter().seal().encode();var r=f.scatter().reconcile().encode();baseline(f,f.scatter().sourceImage());var record=prepareOrdinary(f);
        var commit=FoodTransactionJournalIndex.Transition.applied(record,f.next());
        for(var kind:List.of(FoodTransactionWal.Kind.COMMIT,FoodTransactionWal.Kind.APPLIED,FoodTransactionWal.Kind.SEALED))f.append(kind,record.transactionId(),null,commit.encode());
        var current=FoodScatterRetainedSourceAuthority.requireCurrent(f.index,f.op,commit.source(),record.sourceAfterImage(),f.birth);assertTrue(current.historical());
        var intent=capture(f,commit.source(),record.sourceAfterImage(),f.index.sequence());f.put(FoodTransactionWal.Kind.SCATTER_CAPTURE,intent);
        var replay=FoodTransactionJournalIndex.replay(new FoodTransactionWal.Loaded(f.journal,f.frames),lookup);
        assertEquals(commit.source(),replay.endpoint(f.id.endpointId()).receipt());assertEquals(intent.headHash(),replay.scatter(f.op).latestSourceCapture().headHash());
        assertArrayEquals(original,replay.scatter(f.op).seal().encode());assertArrayEquals(r,replay.scatter(f.op).reconcile().encode());assertEquals(1,f.frames.stream().filter(v->v.event().kind()==FoodTransactionWal.Kind.SCATTER_SEALED).count());
    }
    void priorOwnerOnlyYieldsForExactUnfinishedOrdinarySourceLeg(){
        var f=retained();assertFalse(FoodScatterRetainedSourceAuthority.priorOwnerPending(f.index,f.op));baseline(f,f.scatter().sourceImage());var record=prepareOrdinary(f);
        assertTrue(FoodScatterRetainedSourceAuthority.priorOwnerPending(f.index,f.op));assertThrows(IllegalArgumentException.class,()->FoodScatterRetainedSourceAuthority.resolve(f.index,f.op));
        f.reject(FoodTransactionWal.Kind.SCATTER_CAPTURE,capture(f,record.sourceBefore(),record.sourceBeforeImage(),f.index.sequence()));
        var commit=FoodTransactionJournalIndex.Transition.applied(record,f.next());f.append(FoodTransactionWal.Kind.COMMIT,record.transactionId(),null,commit.encode());
        assertTrue(FoodScatterRetainedSourceAuthority.priorOwnerPending(f.index,f.op));f.append(FoodTransactionWal.Kind.APPLIED,record.transactionId(),null,commit.encode());
        assertTrue(FoodScatterRetainedSourceAuthority.priorOwnerPending(f.index,f.op));assertThrows(IllegalArgumentException.class,()->FoodScatterRetainedSourceAuthority.requireCurrent(f.index,f.op,commit.source(),record.sourceAfterImage(),f.birth));
        f.reject(FoodTransactionWal.Kind.SCATTER_CAPTURE,capture(f,commit.source(),record.sourceAfterImage(),f.index.sequence()));
        f.append(FoodTransactionWal.Kind.SEALED,record.transactionId(),null,commit.encode());assertFalse(FoodScatterRetainedSourceAuthority.priorOwnerPending(f.index,f.op));
        assertThrows(IllegalArgumentException.class,()->FoodScatterRetainedSourceAuthority.priorOwnerPending(f.index,UUID.randomUUID()));
    }
    void unsealedFixedRAndRemovedSourceNeverGainCurrentAuthority(){
        var f=new FoodSourceScatterTestChecks.F();f.prepared();var r=f.reconcile(Set.of(2));f.put(FoodTransactionWal.Kind.SCATTER_RECONCILE,r);f.saved(Set.of(2));
        assertThrows(IllegalArgumentException.class,()->FoodScatterRetainedSourceAuthority.resolve(f.index,f.op));
        f.reject(FoodTransactionWal.Kind.SCATTER_CAPTURE,capture(f,r.sourceAfter(),changed(r.afterImage(),4),f.index.sequence()));
        f.put(FoodTransactionWal.Kind.SCATTER_CAPTURE,f.sourceCapture());
        var removed=new FoodSourceScatterTestChecks.F();removed.prepared();removed.normalSeal();
        assertThrows(IllegalArgumentException.class,()->FoodScatterRetainedSourceAuthority.resolve(removed.index,removed.op));
    }
    void actualNativeMirrorBirthRouteAndComponentsAreAllRequired(){
        var f=retained();var current=FoodScatterRetainedSourceAuthority.resolve(f.index,f.op);var raw=raw(f,current.receipt(),current.image(),f.birth);current.requireActualRaw(f.sourceRoute,raw);
        var wrongBirth=FoodEndpointBirth.create(f.journal,f.id,UUID.randomUUID(),f.birth.requiredWalSequence());
        assertThrows(IllegalArgumentException.class,()->current.requireActualRaw(f.sourceRoute,raw(f,current.receipt(),current.image(),wrongBirth)));
        assertThrows(IllegalArgumentException.class,()->current.requireActualRaw(new FoodEndpointSaveWitness.Route(f.id.dimension(),"chunk",1,0),raw));
        try{var n=FoodSaveAdmissionBridge.decode(raw);var block=n.getList("block_entities",10).getCompound(0);block.getList("Items",10).getCompound(0).putInt("count",4);
            assertThrows(IllegalArgumentException.class,()->current.requireActualRaw(f.sourceRoute,FoodSaveAdmissionBridge.encodeNative(n)));
        }catch(java.io.IOException e){throw new AssertionError(e);}
        var eight=FoodInventoryImage.fromStacks(Collections.nCopies(8,ItemStack.EMPTY),lookup);
        assertThrows(IllegalArgumentException.class,()->FoodScatterRetainedSourceAuthority.requireCurrent(f.index,f.op,current.receipt(),eight,f.birth));
        var foreign=FoodEndpointReceipt.create(UUID.randomUUID(),f.id,current.receipt().revision(),current.receipt().operationId(),current.receipt().transactionId(),current.receipt().phase(),current.receipt().parentHash(),current.receipt().imageHash(),current.receipt().requiredWalSequence());
        assertThrows(IllegalArgumentException.class,()->FoodScatterRetainedSourceAuthority.requireCurrent(f.index,f.op,foreign,current.image(),f.birth));
    }
    void captureRequiresCurrentHeadSealAndBootWatermarks(){
        var f=retained();var current=FoodScatterRetainedSourceAuthority.resolve(f.index,f.op);
        assertEquals(f.scatter().seal().requiredWalSequence(),current.requiredAuthoritySequence());
        assertThrows(IllegalArgumentException.class,()->current.requireCapture(f.key(f.sourceRoute,f.scatter().reconcile().requiredWalSequence())));
        current.requireCapture(f.key(f.sourceRoute,f.index.sequence()));var actual=current.image();var head=baseline(f,actual);var fresh=FoodScatterRetainedSourceAuthority.resolve(f.index,f.op);
        f.reject(FoodTransactionWal.Kind.SCATTER_CAPTURE,capture(f,head,actual,head.requiredWalSequence()-1));fresh.requireCapture(f.key(f.sourceRoute,f.index.sequence()));
        f.open();var boot=FoodScatterRetainedSourceAuthority.resolve(f.index,f.op);assertEquals(f.index.ownerOpenSequence(),boot.requiredAuthoritySequence());
        assertThrows(IllegalArgumentException.class,()->boot.requireCapture(f.key(f.sourceRoute,f.index.ownerOpenSequence()-1)));
        assertThrows(IllegalArgumentException.class,()->boot.requireCapture(f.key(f.sourceRoute,f.index.sequence()+1)));
        assertThrows(IllegalArgumentException.class,()->boot.requireCapture(f.key(f.childRoute,f.index.sequence())));
    }
    void frozenSelectionAllowsUnrelatedRecordsButRejectsNewHeadAndBoot(){
        var f=retained();var current=FoodScatterRetainedSourceAuthority.resolve(f.index,f.op);f.saved(Set.of(2));
        assertTrue(f.index.sequence()>current.indexSequence());var refreshed=current.requireStillCurrent(f.index);assertEquals(current.receipt(),refreshed.receipt());assertEquals(f.index.sequence(),refreshed.indexSequence());
        baseline(f,current.image());assertThrows(IllegalArgumentException.class,()->current.requireStillCurrent(f.index));
        var latest=FoodScatterRetainedSourceAuthority.resolve(f.index,f.op);f.open();assertThrows(IllegalArgumentException.class,()->latest.requireStillCurrent(f.index));
    }
}
