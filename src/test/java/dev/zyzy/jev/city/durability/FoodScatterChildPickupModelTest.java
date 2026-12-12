package dev.zyzy.jev.city.durability;

import java.util.*;
import java.security.MessageDigest;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.item.*;
import net.minecraft.nbt.*;
import net.minecraft.registry.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FoodScatterChildPickupModelTest {
    private void run(String method)throws Throwable{MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodScatterChildPickupModelChecks",method);}
    @Test void completeFiveItemNativeLayoutRoundTripsWithoutChangingOriginalScatter()throws Throwable{run("completeFiveItemNativeLayoutRoundTripsWithoutChangingOriginalScatter");}
    @Test void targetDurabilityAndExactCaptureIntentMustPrecedeSourceRemoval()throws Throwable{run("targetDurabilityAndExactCaptureIntentMustPrecedeSourceRemoval");}
    @Test void sourceAbsenceMustMatchItsForcedOriginalKeyAndFinalFence()throws Throwable{run("sourceAbsenceMustMatchItsForcedOriginalKeyAndFinalFence");}
    @Test void newBootRequiresBothFreshProofsAndKeepsOriginalCommitAndRemovalIntent()throws Throwable{run("newBootRequiresBothFreshProofsAndKeepsOriginalCommitAndRemovalIntent");}
    @Test void preparedTargetAndSourceCannotBeUsedByAnotherTransaction()throws Throwable{run("preparedTargetAndSourceCannotBeUsedByAnotherTransaction");}
    @Test void sourceParentAndGlobalOperationIdentitiesRemainExact()throws Throwable{run("sourceParentAndGlobalOperationIdentitiesRemainExact");}
    @Test void wholeNativeLayoutRejectsPartialOrDifferentSlotImages()throws Throwable{run("wholeNativeLayoutRejectsPartialOrDifferentSlotImages");}
    @Test void actualBeforeValidatorBindsBothDigestsAndTheFullOriginalImages()throws Throwable{run("actualBeforeValidatorBindsBothDigestsAndTheFullOriginalImages");}
    @Test void sameChunkAfterTargetSaveStillKeepsOriginalSourceWholeUntilIntent()throws Throwable{run("sameChunkAfterTargetSaveStillKeepsOriginalSourceWholeUntilIntent");}
    @Test void terminalChildDoesNotAcquireANewBirthAnchorOrSecondPickup()throws Throwable{run("terminalChildDoesNotAcquireANewBirthAnchorOrSecondPickup");}
    @Test void targetLockValidationFailsClosedWithoutOrdinaryTransactionNullDereference()throws Throwable{run("targetLockValidationFailsClosedWithoutOrdinaryTransactionNullDereference");}
    @Test void wrongOwnerSessionOldWatermarkAndCommitRepeatAreRejected()throws Throwable{run("wrongOwnerSessionOldWatermarkAndCommitRepeatAreRejected");}
    @Test void emptyChunkCaptureKindCannotHideActuallyPresentEntities()throws Throwable{run("emptyChunkCaptureKindCannotHideActuallyPresentEntities");}
    @Test void sealedTargetCanTakeFreshBaselineAndOrdinaryDirectSuccessor()throws Throwable{run("sealedTargetCanTakeFreshBaselineAndOrdinaryDirectSuccessor");}
    @Test void sameRouteRemovalCaptureCannotDeleteTheDurableTargetChunk()throws Throwable{run("sameRouteRemovalCaptureCannotDeleteTheDurableTargetChunk");}
    @Test void forcedTargetMovementOwnershipSurvivesEveryPendingLegAndBoot()throws Throwable{run("forcedTargetMovementOwnershipSurvivesEveryPendingLegAndBoot");}
    @Test void movementOwnershipNeverLeaksIntoOtherWorldsOrActors()throws Throwable{run("movementOwnershipNeverLeaksIntoOtherWorldsOrActors");}
}

/** Actual fixed-version native inventory layout and NBT capture projection plus
 * immutable forced-frame replay. Evidence metadata is controlled here; these
 * checks neither write region files nor claim actual native force/game pickup. */
class FoodScatterChildPickupModelChecks {
    void forcedTargetMovementOwnershipSurvivesEveryPendingLegAndBoot(){
        var f=new Fixture();var target=f.plan.targetUuid();var dimension=f.targetRoute.dimension();
        assertFalse(f.f.index.childPickupTargetLocked(target,dimension));
        f.prepared();assertTrue(f.f.index.childPickupTargetLocked(target,dimension));
        f.commit();assertTrue(f.f.index.childPickupTargetLocked(target,dimension));
        f.target();f.removal();assertTrue(f.f.index.childPickupTargetLocked(target,dimension));
        var originalPlan=f.current().plan();f.f.open();f.admission=UUID.randomUUID();f.worker=UUID.randomUUID();f.witness=UUID.randomUUID();
        assertEquals(originalPlan,f.current().plan());assertTrue(f.f.index.childPickupTargetLocked(target,dimension));
        f.target();f.absent();assertTrue(f.f.index.childPickupTargetLocked(target,dimension));
        f.finish();assertFalse(f.f.index.childPickupTargetLocked(target,dimension));
    }
    void movementOwnershipNeverLeaksIntoOtherWorldsOrActors(){
        var f=new Fixture(true);f.prepared();
        assertTrue(f.f.index.childPickupTargetLocked(f.plan.targetUuid(),f.targetRoute.dimension()));
        assertFalse(f.f.index.childPickupTargetLocked(f.plan.sourceUuid(),f.targetRoute.dimension()));
        assertFalse(f.f.index.childPickupTargetLocked(UUID.randomUUID(),f.targetRoute.dimension()));
        assertFalse(f.f.index.childPickupTargetLocked(f.plan.targetUuid(),"minecraft:the_nether"));
        assertFalse(f.f.index.childPickupTargetLocked(f.plan.targetUuid(),"minecraft:the_end"));
    }
    private static RegistryWrapper.WrapperLookup lookup;
    static void initializeRegistries(){SharedConstants.createGameVersion();Bootstrap.initialize();lookup=BuiltinRegistries.createWrapperLookup();FoodSourceScatterTestChecks.initializeRegistries();}
    private static FoodInventoryImage image(ItemStack... stacks){return FoodInventoryImage.fromStacks(Arrays.asList(stacks),lookup);}
    private static FoodInventoryImage empty(int size){return FoodInventoryImage.fromStacks(Collections.nCopies(size,ItemStack.EMPTY),lookup);}
    private static byte[] bytes(NbtCompound raw){try{return FoodSaveAdmissionBridge.encodeNative(raw);}catch(java.io.IOException e){throw new IllegalArgumentException(e);}}
    private static String admissionDigest(OrderedSaveAdmission.Kind kind,byte[] raw){try{var d=MessageDigest.getInstance("SHA-256");d.update((byte)kind.ordinal());return HexFormat.of().formatHex(d.digest(raw));}catch(Exception e){throw new IllegalStateException(e);}}
    private static final class Fixture {
        final FoodSourceScatterTestChecks.F f=new FoodSourceScatterTestChecks.F();
        final UUID tx=UUID.randomUUID(),op=UUID.randomUUID();
        final FoodEndpointBirth targetBirth;final FoodEndpointReceipt targetBefore;final FoodInventoryImage targetBeforeImage;
        final FoodEndpointSaveWitness.Route targetRoute;
        final FoodScatterGroupProjection.Scope scope;
        final double targetX;
        FoodScatterChildPickupPlan plan;
        UUID admission=f.admission,worker=f.childWorker,witness=f.witness;
        long capture=100,epoch=100;
        Fixture(){this(false);}
        Fixture(boolean crossChunk){
            f.prepared();f.normalSeal();targetX=crossChunk?24.5:8.5;targetRoute=new FoodEndpointSaveWitness.Route(f.id.dimension(),"entities",crossChunk?1:0,0);
            var targetId=new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.RESIDENT,f.city,f.id.dimension(),UUID.randomUUID(),UUID.randomUUID(),(int)targetX,64,8);
            targetBirth=FoodEndpointBirth.create(f.journal,targetId,UUID.randomUUID(),f.next());
            f.append(FoodTransactionWal.Kind.BIRTH,targetBirth.operationId(),null,new FoodEndpointBirthRecord(targetBirth,empty(8)).encode());
            var anchor=FoodEndpointReceipt.create(f.journal,targetId,0,UUID.randomUUID(),null,FoodEndpointReceipt.Phase.ANCHOR,FoodEndpointReceipt.ZERO_HASH,empty(8).digest(),f.next());
            f.append(FoodTransactionWal.Kind.ANCHOR,anchor.operationId(),null,new FoodEndpointAnchorRecord(anchor,empty(8),targetBirth).encode());
            var sourceId=new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.BARREL,f.city,f.id.dimension(),UUID.randomUUID(),UUID.randomUUID(),2,64,2);
            var sourceStacks=new ArrayList<ItemStack>(Collections.nCopies(27,ItemStack.EMPTY));sourceStacks.set(0,new ItemStack(Items.CARROT));var sourceImage=FoodInventoryImage.fromStacks(sourceStacks,lookup);
            var birth=FoodEndpointBirth.create(f.journal,sourceId,UUID.randomUUID(),f.next());f.append(FoodTransactionWal.Kind.BIRTH,birth.operationId(),null,new FoodEndpointBirthRecord(birth,sourceImage).encode());
            var sourceAnchor=FoodEndpointReceipt.create(f.journal,sourceId,0,UUID.randomUUID(),null,FoodEndpointReceipt.Phase.ANCHOR,FoodEndpointReceipt.ZERO_HASH,sourceImage.digest(),f.next());f.append(FoodTransactionWal.Kind.ANCHOR,sourceAnchor.operationId(),null,new FoodEndpointAnchorRecord(sourceAnchor,sourceImage,birth).encode());
            var afterStacks=new ArrayList<ItemStack>(Collections.nCopies(8,ItemStack.EMPTY));afterStacks.set(0,new ItemStack(Items.CARROT));targetBeforeImage=FoodInventoryImage.fromStacks(afterStacks,lookup);
            var old=FoodPickupRecord.create(f.journal,UUID.randomUUID(),UUID.randomUUID(),sourceAnchor,anchor,sourceImage,empty(27),empty(8),targetBeforeImage,0,0,1,"jev-test",0,lookup);
            f.append(FoodTransactionWal.Kind.PREPARE,old.transactionId(),null,old.encode());var applied=FoodTransactionJournalIndex.Transition.applied(old,f.next());
            f.append(FoodTransactionWal.Kind.COMMIT,old.transactionId(),null,applied.encode());f.append(FoodTransactionWal.Kind.APPLIED,old.transactionId(),null,applied.encode());f.append(FoodTransactionWal.Kind.SEALED,old.transactionId(),null,applied.encode());
            var route=new FoodEndpointRouteHead(targetBirth,applied.target(),targetBeforeImage,targetId.endpointId(),targetRoute,1,UUID.randomUUID(),f.next());f.append(FoodTransactionWal.Kind.ROUTE_BOUND,route.operationId(),null,route.encode());
            UUID baselineOp=UUID.randomUUID();targetBefore=FoodEndpointReceipt.create(f.journal,targetId,applied.target().revision()+1,baselineOp,baselineOp,FoodEndpointReceipt.Phase.BASELINE,applied.target().headHash(),targetBeforeImage.digest(),f.next());
            f.append(FoodTransactionWal.Kind.ANCHOR,baselineOp,null,new FoodEndpointAnchorRecord(targetBefore,targetBeforeImage,targetBirth).encode());
            scope=new FoodScatterGroupProjection.Scope(f.plan.children().stream().map(c->new FoodScatterGroupProjection.Member(c.provisionalOrigin(),c.finalOrigin(),c.finalReceipt(),c.image())).toList());
            plan=plan(tx,op);
        }
        FoodScatterChildPickupPlan plan(UUID transaction,UUID operation){
            var child=f.plan.child(1);var sourceRaw=raw(f.childRoute,targetBefore,targetBeforeImage,true);var targetRaw=raw(targetRoute,targetBefore,targetBeforeImage,true);
            var sourceProof=proof(key(f.childRoute,sourceRaw,f.index.sequence()));var targetProof=f.childRoute.equals(targetRoute)?new FoodScatterSaveEvidence.PositiveCapture(witness,UUID.randomUUID(),sourceProof.capture(),sourceProof.writeEpoch(),sourceProof.syncEpoch()):proof(key(targetRoute,targetRaw,f.index.sequence()));
            return new FoodScatterChildPickupPlan(transaction,operation,child.finalOrigin(),child.finalReceipt(),child.image(),empty(1),child.route(),child.x(),child.y(),child.z(),targetBirth,targetBefore,targetBeforeImage,FoodScatterWholePickup.targetAfter(child.image(),targetBeforeImage,lookup).orElseThrow(),targetRoute,targetX,64.25,8.5,new FoodScatterChildPickupPlan.BeforeCapture(sourceProof,fence(sourceProof)),new FoodScatterChildPickupPlan.BeforeCapture(targetProof,fence(targetProof)),"jev-test",0,f.next());
        }
        FoodScatterSaveEvidence.CaptureKey key(FoodEndpointSaveWitness.Route route,byte[] raw,long forced){return new FoodScatterSaveEvidence.CaptureKey(admission,worker,route,capture++,OrderedSaveAdmission.Kind.SNAPSHOT,raw.length,admissionDigest(OrderedSaveAdmission.Kind.SNAPSHOT,raw),FoodEndpointSaveWitness.snapshotDigest(raw),forced);}
        FoodScatterSaveEvidence.PositiveCapture proof(FoodScatterSaveEvidence.CaptureKey key){return new FoodScatterSaveEvidence.PositiveCapture(witness,UUID.randomUUID(),key,epoch++,epoch++);}
        FoodScatterSaveEvidence.FenceCut fence(FoodScatterSaveEvidence.PositiveCapture proof){return new FoodScatterSaveEvidence.FenceCut(proof.capture().admissionSession(),proof.capture().workerGeneration(),proof.route(),epoch++,0,proof.capture().captureSequence());}
        FoodTransactionJournalIndex.ChildPickup current(){return f.index.childPickup(tx);}
        void append(FoodTransactionWal.Kind kind,byte[] payload){var event=FoodScatterChildPickupRecords.event(plan,kind,payload);f.append(event.kind(),event.transactionId(),event.parentId(),event.payloadBytes());}
        void append(FoodTransactionWal.Kind kind,FoodScatterChildPickupRecords.Payload payload){append(kind,payload.encode());}
        void reject(FoodTransactionWal.Kind kind,FoodScatterChildPickupRecords.Payload payload){var event=FoodScatterChildPickupRecords.event(plan,kind,payload.encode());assertThrows(IllegalArgumentException.class,()->f.index.acceptForced(f.frame(event.kind(),event.transactionId(),event.parentId(),event.payloadBytes()),lookup));}
        void prepared(){append(FoodTransactionWal.Kind.CHILD_PICKUP_PREPARED,plan.encode());}
        void commit(){append(FoodTransactionWal.Kind.CHILD_PICKUP_COMMITTED,FoodScatterChildPickupRecords.Committed.create(plan,f.next()));}
        FoodScatterChildPickupRecords.TargetSaved targetSaved(){var c=current().committed();var key=key(targetRoute,raw(targetRoute,c.targetAfter(),plan.targetAfterImage(),current().sourceIntent()==null),f.index.sequence());var intent=FoodScatterChildPickupRecords.Capture.target(plan,c,key,current().latestHash(),f.next());append(FoodTransactionWal.Kind.CHILD_PICKUP_CAPTURE,intent);var proof=proof(key);return FoodScatterChildPickupRecords.TargetSaved.create(plan,c,proof,fence(proof),current().latestHash(),f.next());}
        void target(){append(FoodTransactionWal.Kind.CHILD_PICKUP_TARGET_SAVED,targetSaved());}
        FoodScatterChildPickupRecords.SourceIntent intent(){return FoodScatterChildPickupRecords.SourceIntent.create(plan,current().committed(),current().latestTargetSaved(),current().latestHash(),f.next());}
        void removal(){append(FoodTransactionWal.Kind.CHILD_PICKUP_SOURCE_INTENT,intent());}
        FoodScatterChildPickupRecords.SourceAbsence absence(){var i=current().sourceIntent();var key=key(f.childRoute,raw(f.childRoute,current().committed().targetAfter(),plan.targetAfterImage(),false),f.index.sequence());append(FoodTransactionWal.Kind.CHILD_PICKUP_CAPTURE,FoodScatterChildPickupRecords.Capture.absence(plan,i,key,current().latestHash(),f.next()));var proof=proof(key);return FoodScatterChildPickupRecords.SourceAbsence.create(plan,i,proof,fence(proof),current().latestHash(),f.next());}
        void absent(){append(FoodTransactionWal.Kind.CHILD_PICKUP_SOURCE_ABSENCE,absence());}
        FoodScatterChildPickupRecords.Sealed seal(){return FoodScatterChildPickupRecords.Sealed.create(plan,current().committed(),current().latestTargetSaved(),current().sourceIntent(),current().latestAbsence(),current().latestHash(),f.next());}
        void finish(){append(FoodTransactionWal.Kind.CHILD_PICKUP_SEALED,seal());}
        byte[] raw(FoodEndpointSaveWitness.Route route,FoodEndpointReceipt targetReceipt,FoodInventoryImage targetImage,boolean sourcePresent){
            var root=new NbtCompound();root.putIntArray("Position",new int[]{route.chunkX(),route.chunkZ()});var nodes=new NbtList();
            if(route.equals(f.childRoute))for(var child:f.plan.children())if(sourcePresent||child.ledgerOrdinal()!=1)nodes.add(child(child));
            if(route.equals(targetRoute))nodes.add(target(targetReceipt,targetImage));root.put("Entities",nodes);return bytes(root);
        }
        NbtCompound child(FoodSourceScatterPlan.Child c){var n=new NbtCompound();n.putString("id","minecraft:item");n.putUuid("UUID",c.childUuid());position(n,c.x(),c.y(),c.z());n.putShort("Health",(short)5);n.putShort("PickupDelay",(short)0);n.put(FoodScatterItemOrigin.TAG,c.finalOrigin().toNbt());n.put(FoodEndpointReceipt.TAG,c.finalReceipt().toNbt());n.putByteArray(FoodEndpointState.INVENTORY_TAG,c.image().bytes());n.put("Item",FoodInventoryImage.readCanonical(c.image().bytes(),FoodInventoryImage.MAX_BYTES).getList("slots",10).getCompound(0).getCompound("stack").copy());return n;}
        NbtCompound target(FoodEndpointReceipt receipt,FoodInventoryImage image){var n=new NbtCompound();n.putString("id","minecraft:villager");n.putUuid("UUID",targetBirth.identity().endpointId());position(n,targetX,64.25,8.5);n.putFloat("Health",20);n.putShort("DeathTime",(short)0);n.put(FoodEndpointBirth.TAG,targetBirth.toNbt());n.put(FoodEndpointReceipt.TAG,receipt.toNbt());n.putByteArray(FoodEndpointState.INVENTORY_TAG,image.bytes());var slots=FoodInventoryImage.readCanonical(image.bytes(),FoodInventoryImage.MAX_BYTES).getList("slots",10);var inventory=new NbtList();for(var value:slots){var slot=(NbtCompound)value;if(slot.contains("stack",10))inventory.add(slot.getCompound("stack").copy());}n.put("Inventory",inventory);return n;}
    }
    private static void position(NbtCompound n,double x,double y,double z){var p=new NbtList();p.add(NbtDouble.of(x));p.add(NbtDouble.of(y));p.add(NbtDouble.of(z));n.put("Pos",p);}

    void completeFiveItemNativeLayoutRoundTripsWithoutChangingOriginalScatter(){var f=new Fixture();var original=f.f.scatter().seal().encode();var decoded=FoodScatterChildPickupPlan.decode(f.plan.encode(),lookup);assertArrayEquals(f.plan.encode(),decoded.encode());assertEquals(6,decoded.targetAfterImage().decodeStacks(lookup).getFirst().getCount());f.prepared();f.commit();f.target();f.removal();f.absent();f.finish();assertEquals(FoodTransactionJournalIndex.ChildAuthorityState.TRANSFERRED,f.f.index.effectiveChildHead(f.plan.sourceUuid()).state());assertEquals(FoodEndpointReceipt.Phase.APPLIED,f.f.index.effectiveChildHead(f.plan.sourceUuid()).receipt().phase());assertTrue(f.f.index.effectiveChildHead(f.plan.sourceUuid()).image().decodeStacks(lookup).getFirst().isEmpty());assertArrayEquals(original,f.f.scatter().seal().encode());var replay=FoodTransactionJournalIndex.replay(new FoodTransactionWal.Loaded(f.f.journal,f.f.frames),lookup);assertEquals(f.current().seal().headHash(),replay.latestChildPickup(f.plan.sourceUuid()).seal().headHash());assertFalse(replay.childPickupTargetLocked(f.plan.targetUuid()));}
    void targetDurabilityAndExactCaptureIntentMustPrecedeSourceRemoval(){var f=new Fixture();f.prepared();f.commit();var bad=new FoodScatterChildPickupRecords.SourceIntent(f.tx,f.op,f.plan.headHash(),"a".repeat(64),f.current().committed().sourceAfter(),f.current().latestHash(),f.f.next());f.reject(FoodTransactionWal.Kind.CHILD_PICKUP_SOURCE_INTENT,bad);var raw=f.raw(f.targetRoute,f.current().committed().targetAfter(),f.plan.targetAfterImage(),true);var proof=f.proof(f.key(f.targetRoute,raw,f.f.index.sequence()));f.reject(FoodTransactionWal.Kind.CHILD_PICKUP_TARGET_SAVED,FoodScatterChildPickupRecords.TargetSaved.create(f.plan,f.current().committed(),proof,f.fence(proof),f.current().latestHash(),f.f.next()));f.target();f.removal();assertEquals(f.current().latestTargetSaved().headHash(),f.current().sourceIntent().targetSavedHash());}
    void sourceAbsenceMustMatchItsForcedOriginalKeyAndFinalFence(){var f=new Fixture();f.prepared();f.commit();f.target();f.removal();var good=f.absence();var key=good.proof().capture();var changed=new FoodScatterSaveEvidence.CaptureKey(key.admissionSession(),key.workerGeneration(),key.route(),key.captureSequence()+1,key.kind(),key.byteLength(),key.admissionDigest(),key.snapshotDigest(),key.forcedJournalSequence());var proof=f.proof(changed);f.reject(FoodTransactionWal.Kind.CHILD_PICKUP_SOURCE_ABSENCE,FoodScatterChildPickupRecords.SourceAbsence.create(f.plan,f.current().sourceIntent(),proof,f.fence(proof),f.current().latestHash(),f.f.next()));assertThrows(IllegalArgumentException.class,()->new FoodScatterChildPickupRecords.SourceAbsence(good.transactionId(),good.operationId(),good.planHash(),good.intentHash(),good.proof(),new FoodScatterSaveEvidence.FenceCut(key.admissionSession(),key.workerGeneration(),key.route(),1,0,key.captureSequence()-1),good.manifestHash(),good.parentHash(),good.requiredWalSequence()));f.append(FoodTransactionWal.Kind.CHILD_PICKUP_SOURCE_ABSENCE,good);f.finish();}
    void newBootRequiresBothFreshProofsAndKeepsOriginalCommitAndRemovalIntent(){var f=new Fixture(true);f.prepared();f.commit();f.target();f.removal();f.absent();var commit=f.current().committed().encode();var intent=f.current().sourceIntent().encode();f.f.open();f.reject(FoodTransactionWal.Kind.CHILD_PICKUP_SEALED,f.seal());f.admission=UUID.randomUUID();f.worker=UUID.randomUUID();f.witness=UUID.randomUUID();f.target();f.reject(FoodTransactionWal.Kind.CHILD_PICKUP_SEALED,f.seal());f.absent();f.finish();assertArrayEquals(commit,f.current().committed().encode());assertArrayEquals(intent,f.current().sourceIntent().encode());}
    void preparedTargetAndSourceCannotBeUsedByAnotherTransaction(){var f=new Fixture();f.prepared();assertTrue(f.f.index.childPickupTargetLocked(f.plan.targetUuid()));assertEquals(1,f.f.index.activeCount());var next=f.plan(UUID.randomUUID(),UUID.randomUUID());var e=FoodScatterChildPickupRecords.event(next,FoodTransactionWal.Kind.CHILD_PICKUP_PREPARED,next.encode());assertThrows(IllegalArgumentException.class,()->f.f.index.acceptForced(f.f.frame(e.kind(),e.transactionId(),e.parentId(),e.payloadBytes()),lookup));var nextReceipt=FoodEndpointReceipt.create(f.f.journal,f.targetBefore.identity(),f.targetBefore.revision()+1,UUID.randomUUID(),UUID.randomUUID(),FoodEndpointReceipt.Phase.BASELINE,f.targetBefore.headHash(),f.targetBeforeImage.digest(),f.f.next());assertThrows(IllegalArgumentException.class,()->f.f.index.acceptForced(f.f.frame(FoodTransactionWal.Kind.ANCHOR,nextReceipt.operationId(),null,new FoodEndpointAnchorRecord(nextReceipt,f.targetBeforeImage,f.targetBirth).encode()),lookup));}
    void sourceParentAndGlobalOperationIdentitiesRemainExact(){var f=new Fixture();assertThrows(IllegalArgumentException.class,()->f.f.index.acceptForced(f.f.frame(FoodTransactionWal.Kind.CHILD_PICKUP_PREPARED,f.tx,null,f.plan.encode()),lookup));assertThrows(IllegalArgumentException.class,()->f.f.index.acceptForced(f.f.frame(FoodTransactionWal.Kind.CHILD_PICKUP_PREPARED,f.tx,UUID.randomUUID(),f.plan.encode()),lookup));assertThrows(IllegalArgumentException.class,()->f.plan(UUID.randomUUID(),f.f.op));}
    void wholeNativeLayoutRejectsPartialOrDifferentSlotImages(){var f=new Fixture();var raw=f.plan.toNbt();raw.putByteArray("targetAfterImage",f.targetBeforeImage.bytes());var badTarget=raw;assertThrows(IllegalArgumentException.class,()->FoodScatterChildPickupPlan.decode(FoodInventoryImage.canonicalBytes(badTarget,FoodTransactionWal.MAX_PAYLOAD_BYTES),lookup));raw=f.plan.toNbt();raw.putByteArray("sourceAfterImage",f.plan.sourceBeforeImage().bytes());var bad=raw;assertThrows(IllegalArgumentException.class,()->FoodScatterChildPickupPlan.decode(FoodInventoryImage.canonicalBytes(bad,FoodTransactionWal.MAX_PAYLOAD_BYTES),lookup));}
    void actualBeforeValidatorBindsBothDigestsAndTheFullOriginalImages(){var f=new Fixture();var source=f.raw(f.f.childRoute,f.targetBefore,f.targetBeforeImage,true);var target=f.raw(f.targetRoute,f.targetBefore,f.targetBeforeImage,true);f.plan.validateActualBefore(source,target,f.scope);var key=f.plan.sourceBaseline().proof().capture();var changed=new FoodScatterSaveEvidence.CaptureKey(key.admissionSession(),key.workerGeneration(),key.route(),key.captureSequence(),key.kind(),key.byteLength(),"b".repeat(64),key.snapshotDigest(),key.forcedJournalSequence());assertThrows(IllegalArgumentException.class,()->FoodScatterChildPickupPlan.projection(changed,source,f.scope));source[0]^=1;var mutated=source;assertThrows(IllegalArgumentException.class,()->f.plan.validateActualBefore(mutated,target,f.scope));}
    void sameChunkAfterTargetSaveStillKeepsOriginalSourceWholeUntilIntent(){var f=new Fixture();f.prepared();f.commit();var raw=f.raw(f.targetRoute,f.current().committed().targetAfter(),f.plan.targetAfterImage(),true);var key=f.key(f.targetRoute,raw,f.f.index.sequence());var projected=FoodScatterChildPickupPlan.projection(key,raw,f.scope);f.plan.requireTarget(projected,f.current().committed().targetAfter(),f.plan.targetAfterImage());assertEquals(5,projected.scatterItems().items().get(f.plan.sourceUuid()).image().decodeStacks(lookup).getFirst().getCount());f.target();assertNull(f.current().sourceIntent());assertEquals(FoodTransactionJournalIndex.ChildAuthorityState.IN_PICKUP,f.f.index.effectiveChildHead(f.plan.sourceUuid()).state());}
    void terminalChildDoesNotAcquireANewBirthAnchorOrSecondPickup(){
        var f=new Fixture();f.prepared();f.commit();f.target();f.removal();f.absent();f.finish();
        assertEquals(FoodTransactionJournalIndex.SnapshotMatch.CONFLICT,f.f.index.validateHistoricalSnapshot(f.plan.sourceBefore(),f.plan.sourceBeforeImage()));
        assertThrows(IllegalArgumentException.class,()->FoodEndpointBirth.create(f.f.journal,f.plan.sourceBefore().identity(),UUID.randomUUID(),f.f.next()));
        // A well-formed ordinary birth using this same retired child UUID must
        // also reach and fail the replay guard, not fail its DTO construction.
        var old=f.plan.sourceBefore().identity();
        var alias=new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.RESIDENT,old.cityId(),old.dimension(),old.endpointId(),old.incarnation(),old.x(),old.y(),old.z());
        var born=FoodEndpointBirth.create(f.f.journal,alias,UUID.randomUUID(),f.f.next());
        var event=FoodTransactionWal.Event.capture(FoodTransactionWal.Kind.BIRTH,born.operationId(),null,new FoodEndpointBirthRecord(born,empty(8)).encode());
        assertThrows(IllegalArgumentException.class,()->f.f.index.acceptForced(f.f.frame(event.kind(),event.transactionId(),event.parentId(),event.payloadBytes()),lookup));
        var p=f.plan(UUID.randomUUID(),UUID.randomUUID());
        assertThrows(IllegalArgumentException.class,()->f.f.index.acceptForced(f.f.frame(FoodTransactionWal.Kind.CHILD_PICKUP_PREPARED,p.transactionId(),f.f.op,p.encode()),lookup));
    }
    void targetLockValidationFailsClosedWithoutOrdinaryTransactionNullDereference(){var f=new Fixture();f.prepared();assertEquals(FoodTransactionJournalIndex.SnapshotMatch.EXACT_BEFORE,f.f.index.validateSnapshot(f.targetBefore,f.targetBeforeImage));assertEquals(FoodTransactionJournalIndex.SnapshotMatch.CONFLICT,f.f.index.validateObsoleteRouteSnapshot(f.targetBefore,f.targetBeforeImage));f.commit();f.target();assertEquals(FoodTransactionJournalIndex.SnapshotMatch.CONFLICT,f.f.index.validateSnapshot(f.targetBefore,f.targetBeforeImage));assertEquals(FoodTransactionJournalIndex.SnapshotMatch.EXACT_AFTER,f.f.index.validateSnapshot(f.current().committed().targetAfter(),f.plan.targetAfterImage()));}
    void wrongOwnerSessionOldWatermarkAndCommitRepeatAreRejected(){var f=new Fixture();f.prepared();f.commit();f.reject(FoodTransactionWal.Kind.CHILD_PICKUP_COMMITTED,FoodScatterChildPickupRecords.Committed.create(f.plan,f.f.next()));var t=f.targetSaved();var changed=new FoodScatterSaveEvidence.PositiveCapture(UUID.randomUUID(),t.proof().watchId(),t.proof().capture(),t.proof().writeEpoch(),t.proof().syncEpoch());f.reject(FoodTransactionWal.Kind.CHILD_PICKUP_TARGET_SAVED,new FoodScatterChildPickupRecords.TargetSaved(t.transactionId(),t.operationId(),t.planHash(),t.commitHash(),changed,t.fence(),t.manifestHash(),t.parentHash(),t.requiredWalSequence()));f.f.open();assertThrows(IllegalArgumentException.class,()->f.f.index.validateAppend(FoodScatterChildPickupRecords.event(f.plan,FoodTransactionWal.Kind.CHILD_PICKUP_TARGET_SAVED,FoodScatterChildPickupRecords.TargetSaved.create(f.plan,f.current().committed(),t.proof(),t.fence(),f.current().latestHash(),f.f.next()).encode()),lookup));}
    void emptyChunkCaptureKindCannotHideActuallyPresentEntities(){var f=new Fixture();var raw=f.raw(f.f.childRoute,f.targetBefore,f.targetBeforeImage,true);var key=new FoodScatterSaveEvidence.CaptureKey(f.admission,f.worker,f.f.childRoute,100,OrderedSaveAdmission.Kind.EMPTY_ENTITY_CHUNK,raw.length,admissionDigest(OrderedSaveAdmission.Kind.EMPTY_ENTITY_CHUNK,raw),FoodEndpointSaveWitness.snapshotDigest(raw),f.f.index.sequence());assertThrows(IllegalArgumentException.class,()->FoodScatterChildPickupPlan.projection(key,raw,f.scope));var root=new NbtCompound();root.putIntArray("Position",new int[]{0,0});root.put("Entities",new NbtList());var emptyRaw=bytes(root);var emptyKey=new FoodScatterSaveEvidence.CaptureKey(f.admission,f.worker,f.f.childRoute,101,OrderedSaveAdmission.Kind.EMPTY_ENTITY_CHUNK,emptyRaw.length,admissionDigest(OrderedSaveAdmission.Kind.EMPTY_ENTITY_CHUNK,emptyRaw),FoodEndpointSaveWitness.snapshotDigest(emptyRaw),f.f.index.sequence());assertTrue(FoodScatterChildPickupPlan.projection(emptyKey,emptyRaw,f.scope).entities().isEmpty());}
    void sealedTargetCanTakeFreshBaselineAndOrdinaryDirectSuccessor(){
        var f=new Fixture();f.prepared();f.commit();f.target();f.removal();f.absent();f.finish();
        var pickupSeal=f.current().seal().encode();var current=f.f.index.endpoint(f.plan.targetUuid());
        assertTrue(current.historical());assertNull(current.activeTransaction());assertFalse(f.f.index.childPickupTargetLocked(f.plan.targetUuid()));
        UUID baselineOp=UUID.randomUUID();var before=FoodEndpointReceipt.create(f.f.journal,current.receipt().identity(),current.receipt().revision()+1,baselineOp,baselineOp,FoodEndpointReceipt.Phase.BASELINE,current.receipt().headHash(),f.plan.targetAfterImage().digest(),f.f.next());
        f.f.append(FoodTransactionWal.Kind.ANCHOR,baselineOp,null,new FoodEndpointAnchorRecord(before,f.plan.targetAfterImage(),f.targetBirth).encode());
        var id=new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.BARREL,f.f.city,f.f.id.dimension(),UUID.randomUUID(),UUID.randomUUID(),3,64,3);
        var stacks=new ArrayList<ItemStack>(Collections.nCopies(27,ItemStack.EMPTY));stacks.set(0,new ItemStack(Items.CARROT));var source=image(stacks.toArray(ItemStack[]::new));
        var born=FoodEndpointBirth.create(f.f.journal,id,UUID.randomUUID(),f.f.next());f.f.append(FoodTransactionWal.Kind.BIRTH,born.operationId(),null,new FoodEndpointBirthRecord(born,source).encode());
        var anchor=FoodEndpointReceipt.create(f.f.journal,id,0,UUID.randomUUID(),null,FoodEndpointReceipt.Phase.ANCHOR,FoodEndpointReceipt.ZERO_HASH,source.digest(),f.f.next());f.f.append(FoodTransactionWal.Kind.ANCHOR,anchor.operationId(),null,new FoodEndpointAnchorRecord(anchor,source,born).encode());
        var targetStacks=new ArrayList<>(f.plan.targetAfterImage().decodeStacks(lookup));targetStacks.getFirst().increment(1);var after=FoodInventoryImage.fromStacks(targetStacks,lookup);
        var next=FoodPickupRecord.create(f.f.journal,UUID.randomUUID(),UUID.randomUUID(),anchor,before,source,empty(27),f.plan.targetAfterImage(),after,0,0,1,"jev-test",0,lookup);
        f.f.append(FoodTransactionWal.Kind.PREPARE,next.transactionId(),null,next.encode());var applied=FoodTransactionJournalIndex.Transition.applied(next,f.f.next());
        f.f.append(FoodTransactionWal.Kind.COMMIT,next.transactionId(),null,applied.encode());f.f.append(FoodTransactionWal.Kind.APPLIED,next.transactionId(),null,applied.encode());f.f.append(FoodTransactionWal.Kind.SEALED,next.transactionId(),null,applied.encode());
        assertEquals(applied.target(),f.f.index.endpoint(f.plan.targetUuid()).receipt());assertEquals(7,f.f.index.endpoint(f.plan.targetUuid()).image().decodeStacks(lookup).getFirst().getCount());
        assertArrayEquals(pickupSeal,f.current().seal().encode());assertEquals(FoodTransactionJournalIndex.ChildAuthorityState.TRANSFERRED,f.f.index.effectiveChildHead(f.plan.sourceUuid()).state());assertEquals(0,f.f.index.activeCount());
    }
    void sameRouteRemovalCaptureCannotDeleteTheDurableTargetChunk(){
        var f=new Fixture();f.prepared();f.commit();f.target();f.removal();
        var root=new NbtCompound();root.putIntArray("Position",new int[]{0,0});root.put("Entities",new NbtList());var raw=bytes(root);
        var key=new FoodScatterSaveEvidence.CaptureKey(f.admission,f.worker,f.f.childRoute,1000,OrderedSaveAdmission.Kind.EMPTY_ENTITY_CHUNK,raw.length,admissionDigest(OrderedSaveAdmission.Kind.EMPTY_ENTITY_CHUNK,raw),FoodEndpointSaveWitness.snapshotDigest(raw),f.f.index.sequence());
        f.reject(FoodTransactionWal.Kind.CHILD_PICKUP_CAPTURE,FoodScatterChildPickupRecords.Capture.absence(f.plan,f.current().sourceIntent(),key,f.current().latestHash(),f.f.next()));
        var foreignKey=new FoodScatterSaveEvidence.CaptureKey(UUID.randomUUID(),f.worker,f.f.childRoute,1001,OrderedSaveAdmission.Kind.SNAPSHOT,raw.length,admissionDigest(OrderedSaveAdmission.Kind.SNAPSHOT,raw),FoodEndpointSaveWitness.snapshotDigest(raw),f.f.index.sequence());
        f.reject(FoodTransactionWal.Kind.CHILD_PICKUP_CAPTURE,FoodScatterChildPickupRecords.Capture.absence(f.plan,f.current().sourceIntent(),foreignKey,f.current().latestHash(),f.f.next()));
    }
}
