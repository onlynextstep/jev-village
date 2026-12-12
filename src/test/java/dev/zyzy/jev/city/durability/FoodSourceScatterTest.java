package dev.zyzy.jev.city.durability;

import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.*;
import net.minecraft.registry.BuiltinRegistries;
import net.minecraft.registry.RegistryWrapper;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FoodSourceScatterTest {
    private void run(String name)throws Throwable{MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodSourceScatterTestChecks",name);}
    @Test void actualMixedPlanDerivesDistinctOriginsWithoutChangingSourceOrInventingBirth()throws Throwable{run("actualMixedPlanDerivesDistinctOriginsWithoutChangingSourceOrInventingBirth");}
    @Test void maximum270SplitsRemainShardedAndOutsideOrdinaryEndpointCapacity()throws Throwable{run("maximum270SplitsRemainShardedAndOutsideOrdinaryEndpointCapacity");}
    @Test void planCanonicalTypesCloneAndSourceBaselineAreStrict()throws Throwable{run("planCanonicalTypesCloneAndSourceBaselineAreStrict");}
    @Test void exactComponentsAndActualChildIdentityCannotBeChanged()throws Throwable{run("exactComponentsAndActualChildIdentityCannotBeChanged");}
    @Test void partDraftCannotAuthorizeAndRestartDropsOnlyUnpreparedDraft()throws Throwable{run("partDraftCannotAuthorizeAndRestartDropsOnlyUnpreparedDraft");}
    @Test void missingReorderedCrossOperationPartsAndWrongRootAreRejected()throws Throwable{run("missingReorderedCrossOperationPartsAndWrongRootAreRejected");}
    @Test void preparedRequiresCurrentHistoricalSourceAndExactBirth()throws Throwable{run("preparedRequiresCurrentHistoricalSourceAndExactBirth");}
    @Test void normalAllChildrenBeforeSourceNegativeAndUniqueSeal()throws Throwable{run("normalAllChildrenBeforeSourceNegativeAndUniqueSeal");}
    @Test void incompleteWrongRouteOldWatermarkAndWrongCutProofCannotSeal()throws Throwable{run("incompleteWrongRouteOldWatermarkAndWrongCutProofCannotSeal");}
    @Test void witnessAndAdmissionNamespacesRemainIndependentButSameBootProofsAgree()throws Throwable{run("witnessAndAdmissionNamespacesRemainIndependentButSameBootProofsAgree");}
    @Test void partialPresenceRetainsUnpersistedStockAndCancelsOriginalBlockLootFirst()throws Throwable{run("partialPresenceRetainsUnpersistedStockAndCancelsOriginalBlockLootFirst");}
    @Test void fixedReconcileRejectsSecondDecisionAndNeverSubtractsTwice()throws Throwable{run("fixedReconcileRejectsSecondDecisionAndNeverSubtractsTwice");}
    @Test void actualSpawnFalseLossCannotBeReportedAsSavedPresence()throws Throwable{run("actualSpawnFalseLossCannotBeReportedAsSavedPresence");}
    @Test void captureBeforeNativeWriteCanBeReconciledAfterCrash()throws Throwable{run("captureBeforeNativeWriteCanBeReconciledAfterCrash");}
    @Test void restartRequiresNewChildrenProofAndKeepsOriginalSeal()throws Throwable{run("restartRequiresNewChildrenProofAndKeepsOriginalSeal");}
    @Test void sourceAddressCannotBeReusedUntilSealedNegativeAndOldRawNeverRevives()throws Throwable{run("sourceAddressCannotBeReusedUntilSealedNegativeAndOldRawNeverRevives");}
    @Test void retainedSourceCanAdvanceFinanceWithoutOldScatterShadow()throws Throwable{run("retainedSourceCanAdvanceFinanceWithoutOldScatterShadow");}
    @Test void malformedSmallRecordsAndEvidenceRejectUnknownTypesAndGateNamespaceMixups()throws Throwable{run("malformedSmallRecordsAndEvidenceRejectUnknownTypesAndGateNamespaceMixups");}
    @Test void earlySourceAbsenceKeepsOriginalWatermarkAndUsesForcedLateIntent()throws Throwable{run("earlySourceAbsenceKeepsOriginalWatermarkAndUsesForcedLateIntent");}
    @Test void lateSourceIntentRejectsIncompleteChildrenWrongCutNewBootAndChangedProof()throws Throwable{run("lateSourceIntentRejectsIncompleteChildrenWrongCutNewBootAndChangedProof");}
    @Test void persistedReadEvidenceKeepsIndependentActualWorkerCutsAndZeroGeneration()throws Throwable{run("persistedReadEvidenceKeepsIndependentActualWorkerCutsAndZeroGeneration");}
    @Test void persistedReadEvidenceRejectsCrossWorkerCutAndInconsistentSameWorkerRead()throws Throwable{run("persistedReadEvidenceRejectsCrossWorkerCutAndInconsistentSameWorkerRead");}
    @Test void materialDispositionSeparatesRetainedBarrelSavedLootAndActualLossIntent()throws Throwable{run("materialDispositionSeparatesRetainedBarrelSavedLootAndActualLossIntent");}
    @Test void materialCompletionCannotChangeFixedDecisionOrSkipSourceProof()throws Throwable{run("materialCompletionCannotChangeFixedDecisionOrSkipSourceProof");}
    @Test void materialDispositionCodecIsMandatoryTypedAndHashBound()throws Throwable{run("materialDispositionCodecIsMandatoryTypedAndHashBound");}
    @Test void knownScatterRouteMustReadNativeStorageBeforeAndAfterSeal()throws Throwable{run("knownScatterRouteMustReadNativeStorageBeforeAndAfterSeal");}
    @Test void baselineRetirementUsesIndependentEventAndPreservesExactAnchor()throws Throwable{run("baselineRetirementUsesIndependentEventAndPreservesExactAnchor");}
    @Test void baselineRetirementRejectsReusedOperationHistoricalAndWrongHead()throws Throwable{run("baselineRetirementRejectsReusedOperationHistoricalAndWrongHead");}
    @Test void typedScatterEventsPreserveNonNullSourceParentAcrossEveryForcedClaim()throws Throwable{run("typedScatterEventsPreserveNonNullSourceParentAcrossEveryForcedClaim");}
    @Test void typedScatterEventsKeepNullSourceParentAndRejectUnrelatedKinds()throws Throwable{run("typedScatterEventsKeepNullSourceParentAndRejectUnrelatedKinds");}
    @Test void adoptedCurrentBirthAfterRealPickupCanScatterWithoutBirthOnlyRetirement()throws Throwable{run("adoptedCurrentBirthAfterRealPickupCanScatterWithoutBirthOnlyRetirement");}
    @Test void adoptedBirthStillRequiresExactRegisteredIdentityAndRejectsOldSource()throws Throwable{run("adoptedBirthStillRequiresExactRegisteredIdentityAndRejectsOldSource");}
    @Test void captureClaimEqualityBindsEveryCanonicalFieldAcrossDetachedImages()throws Throwable{run("captureClaimEqualityBindsEveryCanonicalFieldAcrossDetachedImages");}
    @Test void sealedBootReproofRequiresFreshKeysAndPreservesOriginalSealAndSourceHead()throws Throwable{run("sealedBootReproofRequiresFreshKeysAndPreservesOriginalSealAndSourceHead");}
    @Test void sealedBootReproofCannotReconcileResealOrRecreateOriginalSource()throws Throwable{run("sealedBootReproofCannotReconcileResealOrRecreateOriginalSource");}
}

/** Actual fixed-version item codecs and forced immutable replay, not native IO. */
class FoodSourceScatterTestChecks {
    private static RegistryWrapper.WrapperLookup lookup;
    static void initializeRegistries(){SharedConstants.createGameVersion();Bootstrap.initialize();lookup=BuiltinRegistries.createWrapperLookup();}
    static final String HASH="a".repeat(64);
    static FoodInventoryImage image(ItemStack...items){return FoodInventoryImage.fromStacks(Arrays.asList(items),lookup);}
    static FoodInventoryImage empty(){return FoodInventoryImage.fromStacks(Collections.nCopies(27,ItemStack.EMPTY),lookup);}
    static ItemStack marked(int count,String marker){var s=new ItemStack(Items.IRON_INGOT,count);var n=new NbtCompound();n.putString("cargo",marker);s.set(DataComponentTypes.CUSTOM_DATA,NbtComponent.of(n));return s;}
    static FoodInventoryImage cargo(boolean maximum){var items=new ArrayList<ItemStack>(Collections.nCopies(27,ItemStack.EMPTY));if(maximum){for(int i=0;i<27;i++){var s=marked(99,"component-"+i+"x".repeat(100));s.set(DataComponentTypes.MAX_STACK_SIZE,99);items.set(i,s);}}else{items.set(0,new ItemStack(Items.CARROT,5));items.set(4,marked(64,"native-whole-component"));items.set(8,new ItemStack(Items.EMERALD,13));}return FoodInventoryImage.fromStacks(items,lookup);}
    static final class F {
        final UUID journal=UUID.randomUUID(),city=UUID.randomUUID(),op=UUID.randomUUID();
        final FoodEndpointReceipt.Identity id=new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.BARREL,city,"minecraft:overworld",UUID.randomUUID(),UUID.randomUUID(),8,1,8);
        final FoodEndpointSaveWitness.Route sourceRoute=new FoodEndpointSaveWitness.Route("minecraft:overworld","chunk",0,0),childRoute=new FoodEndpointSaveWitness.Route("minecraft:overworld","entities",0,0);
        final FoodInventoryImage source;final FoodEndpointBirth birth;final FoodEndpointReceipt before;
        final List<FoodTransactionWal.Frame> frames=new ArrayList<>();FoodTransactionJournalIndex index;
        UUID admission=UUID.randomUUID(),witness=UUID.randomUUID(),sourceWorker=UUID.randomUUID(),childWorker=UUID.randomUUID();long capture=1,epoch=1;
        FoodSourceScatterPlan plan;
        F(){this(false,false);}
        F(boolean maximum,boolean failed){this(maximum,failed,false);}
        F(boolean maximum,boolean failed,boolean failedLoot){this(maximum,failed,failedLoot,false);}
        F(boolean maximum,boolean failed,boolean failedLoot,boolean baselineRoot){this(maximum,failed,failedLoot,baselineRoot,false);}
        F(boolean maximum,boolean failed,boolean failedLoot,boolean baselineRoot,boolean actualInitialPickup){source=cargo(maximum);index=FoodTransactionJournalIndex.replay(new FoodTransactionWal.Loaded(journal,List.of()),lookup);open();
            var initialStacks=source.decodeStacks(lookup);if(actualInitialPickup)initialStacks.set(0,new ItemStack(Items.CARROT,7));var initialImage=FoodInventoryImage.fromStacks(initialStacks,lookup);
            birth=FoodEndpointBirth.create(journal,id,UUID.randomUUID(),next());var born=new FoodEndpointBirthRecord(birth,initialImage);append(FoodTransactionWal.Kind.BIRTH,birth.operationId(),null,born.encode());if(!actualInitialPickup)append(FoodTransactionWal.Kind.BIRTH_RETIRED,UUID.randomUUID(),null,born.encode());
            var initial=FoodEndpointReceipt.create(journal,id,0,UUID.randomUUID(),null,FoodEndpointReceipt.Phase.ANCHOR,FoodEndpointReceipt.ZERO_HASH,initialImage.digest(),next());var anchor=new FoodEndpointAnchorRecord(initial,initialImage,birth);append(FoodTransactionWal.Kind.ANCHOR,initial.operationId(),null,anchor.encode());
            if(actualInitialPickup){
                var targetId=new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.RESIDENT,city,id.dimension(),UUID.randomUUID(),UUID.randomUUID(),0,1,1);
                var targetImage=FoodInventoryImage.fromStacks(Collections.nCopies(8,ItemStack.EMPTY),lookup);var targetBirth=FoodEndpointBirth.create(journal,targetId,UUID.randomUUID(),next());
                append(FoodTransactionWal.Kind.BIRTH,targetBirth.operationId(),null,new FoodEndpointBirthRecord(targetBirth,targetImage).encode());
                var targetReceipt=FoodEndpointReceipt.create(journal,targetId,0,UUID.randomUUID(),null,FoodEndpointReceipt.Phase.ANCHOR,FoodEndpointReceipt.ZERO_HASH,targetImage.digest(),next());
                append(FoodTransactionWal.Kind.ANCHOR,targetReceipt.operationId(),null,new FoodEndpointAnchorRecord(targetReceipt,targetImage,targetBirth).encode());
                var afterTarget=new ArrayList<ItemStack>(Collections.nCopies(8,ItemStack.EMPTY));afterTarget.set(0,new ItemStack(Items.CARROT,2));
                var pickup=FoodPickupRecord.create(journal,UUID.randomUUID(),UUID.randomUUID(),initial,targetReceipt,initialImage,source,targetImage,FoodInventoryImage.fromStacks(afterTarget,lookup),0,0,2,"jev-test",0,lookup);
                append(FoodTransactionWal.Kind.PREPARE,pickup.transactionId(),null,pickup.encode());var applied=FoodTransactionJournalIndex.Transition.applied(pickup,next());
                append(FoodTransactionWal.Kind.COMMIT,pickup.transactionId(),null,applied.encode());append(FoodTransactionWal.Kind.APPLIED,pickup.transactionId(),null,applied.encode());append(FoodTransactionWal.Kind.SEALED,pickup.transactionId(),null,applied.encode());initial=applied.source();
            }else append(FoodTransactionWal.Kind.ANCHOR_RETIRED,UUID.randomUUID(),null,anchor.encode());
            if(baselineRoot){var root=UUID.randomUUID();before=FoodEndpointReceipt.create(journal,id,initial.revision()+1,root,root,FoodEndpointReceipt.Phase.BASELINE,initial.headHash(),source.digest(),next());var baseline=new FoodEndpointAnchorRecord(before,source,birth);append(FoodTransactionWal.Kind.ANCHOR,root,null,baseline.encode());var retirement=FoodSourceScatterRecords.retireBaseline(baseline);append(retirement.kind(),retirement.transactionId(),retirement.parentId(),retirement.payloadBytes());}else before=initial;
            var splits=new ArrayList<FoodScatterObservation.Split>();var slots=source.decodeStacks(lookup);for(int slot=0;slot<27;slot++){var current=slots.get(slot).copy();while(!current.isEmpty()){int q=maximum?Math.min(10,current.getCount()):Math.min(30,current.getCount());if(maximum&&current.getCount()==19)q=10;var remaining=current.getCount()==q?ItemStack.EMPTY:current.copyWithCount(current.getCount()-q);splits.add(new FoodScatterObservation.Split(splits.size()+1,slot,image(current),image(remaining),image(current.copyWithCount(q)),UUID.randomUUID(),8.5,1.25,8.5,childRoute,true,!(failed&&slot==0)));current=remaining;}}
            var obs=FoodScatterObservation.create(op,id.dimension(),8,1,8,100,source,empty(),before,splits);var incarnations=splits.stream().map(s->UUID.randomUUID()).toList();var loot=List.of(new FoodSourceScatterPlan.BlockLoot(271,UUID.randomUUID(),UUID.randomUUID(),image(new ItemStack(Items.BARREL)),8.5,1.25,8.5,childRoute,true,!failedLoot));
            var baseline=proof(sourceRoute,index.sequence());var cuts=List.of(fence(baseline),new FoodScatterSaveEvidence.FenceCut(admission,childWorker,childRoute,1,0,0));
            long first=next(),required=first+1;plan=new FoodSourceScatterPlan(op,required,birth,before,sourceRoute,baseline,fence(baseline),cuts,obs,incarnations,loot);int count=(plan.encode().length+16383)/16384;if(count!=1)plan=new FoodSourceScatterPlan(op,first+count,birth,before,sourceRoute,baseline,fence(baseline),cuts,obs,incarnations,loot);
        }
        long next(){return index.sequence()+1;}
        FoodTransactionWal.Frame frame(FoodTransactionWal.Kind kind,UUID operation,UUID parent,byte[] payload){var e=FoodTransactionWal.Event.capture(kind,operation,parent,payload);var text=next()+"|"+kind+"|"+operation+"|"+(parent==null?"none":parent)+"|"+e.payload()+"|"+index.headHash();return new FoodTransactionWal.Frame(next(),index.headHash(),FoodResidentMigrationPlan.digest(text.getBytes(StandardCharsets.US_ASCII)),e);}
        void append(FoodTransactionWal.Kind kind,UUID operation,UUID parent,byte[] payload){var f=frame(kind,operation,parent,payload);index=index.acceptForced(f,lookup);frames.add(f);}
        void put(FoodTransactionWal.Kind kind,FoodSourceScatterRecords.Payload p){var event=FoodSourceScatterRecords.scatterEvent(plan,kind,p.encode());append(event.kind(),event.transactionId(),event.parentId(),event.payloadBytes());}
        void reject(FoodTransactionWal.Kind kind,FoodSourceScatterRecords.Payload p){var original=index;var f=frame(kind,op,before.transactionId(),p.encode());assertThrows(IllegalArgumentException.class,()->index.acceptForced(f,lookup));assertSame(original,index);}
        void prepared(){var parts=plan.parts(next());for(var p:parts)put(FoodTransactionWal.Kind.SCATTER_PLAN_PART,p);put(FoodTransactionWal.Kind.SCATTER_PREPARED,FoodSourceScatterRecords.Prepared.of(plan,parts));}
        void open(){append(FoodTransactionWal.Kind.OWNER_OPEN,UUID.randomUUID(),null,FoodTransactionJournalIndex.birthOwnerPayload());}
        FoodScatterSaveEvidence.CaptureKey key(FoodEndpointSaveWitness.Route route,long forced){var worker=route.equals(sourceRoute)?sourceWorker:childWorker;return new FoodScatterSaveEvidence.CaptureKey(admission,worker,route,capture++,OrderedSaveAdmission.Kind.SNAPSHOT,500,HASH,HASH,forced);}
        FoodScatterSaveEvidence.PositiveCapture proof(FoodEndpointSaveWitness.Route route,long forced){return new FoodScatterSaveEvidence.PositiveCapture(witness,UUID.randomUUID(),key(route,forced),epoch++,epoch++);}
        FoodScatterSaveEvidence.FenceCut fence(FoodScatterSaveEvidence.PositiveCapture p){return new FoodScatterSaveEvidence.FenceCut(admission,p.capture().workerGeneration(),p.route(),10,0,p.capture().captureSequence());}
        FoodTransactionJournalIndex.Scatter scatter(){return index.scatter(op);}
        FoodSourceScatterRecords.ChildSaved child(Set<Integer> ordinals){var p=proof(childRoute,index.sequence());return new FoodSourceScatterRecords.ChildSaved(plan.headHash(),op,FoodSourceScatterRecords.ChildSaveMode.FINAL_POSITIVE,ordinals,p,fence(p),null,scatter().latestHash(),next());}
        void saved(Set<Integer> ordinals){put(FoodTransactionWal.Kind.SCATTER_CHILD_SAVED,child(ordinals));}
        FoodScatterSaveEvidence.ReadEvidence read(){var sourceSession=UUID.randomUUID();var childSession=UUID.randomUUID();return new FoodScatterSaveEvidence.ReadEvidence(HASH,HASH,2,List.of(new FoodScatterSaveEvidence.RouteRead(sourceRoute,sourceSession,0,new FoodScatterSaveEvidence.NativeReadCut(sourceSession,0),500,HASH),new FoodScatterSaveEvidence.RouteRead(childRoute,childSession,17,new FoodScatterSaveEvidence.NativeReadCut(childSession,17),500,HASH)));}
        FoodSourceScatterRecords.Reconcile reconcile(Set<Integer> present){return FoodSourceScatterRecords.Reconcile.create(plan,present,FoodSourceScatterRecords.SourceDisposition.RETAIN,read(),scatter().latestHash(),next());}
        FoodSourceScatterRecords.Capture sourceCapture(){var s=scatter();return new FoodSourceScatterRecords.Capture(plan.headHash(),op,s.reconcile()!=null&&s.reconcile().disposition()==FoodSourceScatterRecords.SourceDisposition.RETAIN?FoodSourceScatterRecords.CaptureRole.SOURCE_AFTER_POSITIVE:FoodSourceScatterRecords.CaptureRole.SOURCE_NEGATIVE,Set.of(),key(sourceRoute,index.sequence()),s.sourceReceipt(),s.sourceImage(),s.latestHash(),next());}
        FoodSourceScatterRecords.Capture lateCapture(FoodScatterSaveEvidence.CaptureKey key){var s=scatter();return new FoodSourceScatterRecords.Capture(plan.headHash(),op,FoodSourceScatterRecords.CaptureRole.SOURCE_NEGATIVE,Set.of(),key,s.sourceReceipt(),s.sourceImage(),s.latestHash(),next(),FoodSourceScatterRecords.CaptureAdmission.LATE_SOURCE_NEGATIVE,index.scatterEvidenceRoot(s));}
        FoodSourceScatterRecords.Seal seal(){var s=scatter();var cap=s.latestSourceCapture();var p=new FoodScatterSaveEvidence.PositiveCapture(witness,UUID.randomUUID(),cap.capture(),epoch++,epoch++);return new FoodSourceScatterRecords.Seal(plan.headHash(),op,s.reconcile()==null?FoodSourceScatterRecords.Outcome.SCATTERED:FoodSourceScatterRecords.Outcome.RECONCILED,cap.headHash(),index.scatterEvidenceRoot(s),s.sourceReceipt(),p,fence(p),s.latestHash(),next(),FoodSourceScatterRecords.materialDisposition(plan,s.reconcile()));}
        void normalSeal(){saved(plan.ordinals());put(FoodTransactionWal.Kind.SCATTER_CAPTURE,sourceCapture());put(FoodTransactionWal.Kind.SCATTER_SEALED,seal());}
        void cancelLoot(){var key=key(childRoute,index.sequence());var cap=new FoodSourceScatterRecords.Capture(plan.headHash(),op,FoodSourceScatterRecords.CaptureRole.CANCELLED_CHILD_NEGATIVE,Set.of(271),key,null,null,scatter().latestHash(),next());put(FoodTransactionWal.Kind.SCATTER_CAPTURE,cap);var p=new FoodScatterSaveEvidence.PositiveCapture(witness,UUID.randomUUID(),key,epoch++,epoch++);put(FoodTransactionWal.Kind.SCATTER_CHILD_SAVED,new FoodSourceScatterRecords.ChildSaved(plan.headHash(),op,FoodSourceScatterRecords.ChildSaveMode.CANCELLED_NEGATIVE,Set.of(271),p,fence(p),cap.headHash(),scatter().latestHash(),next()));}
    }
    void sealedBootReproofRequiresFreshKeysAndPreservesOriginalSealAndSourceHead(){
        var f=new F();f.prepared();f.normalSeal();var original=f.scatter().seal();var sealBytes=original.encode();var sealHash=original.headHash();var sourceHead=f.index.endpoint(f.id.endpointId()).receipt();
        var oldChild=f.scatter().saved().getFirst();var oldCapture=f.scatter().latestSourceCapture();f.open();var bootOpen=f.index.ownerOpenSequence();
        assertFalse(f.index.scatterChildrenCovered(f.scatter(),bootOpen));assertEquals(sealHash,f.scatter().latestHash());
        var staleChild=new FoodSourceScatterRecords.ChildSaved(f.plan.headHash(),f.op,oldChild.mode(),oldChild.ordinals(),oldChild.proof(),oldChild.fence(),null,f.scatter().latestHash(),f.next());
        f.reject(FoodTransactionWal.Kind.SCATTER_CHILD_SAVED,staleChild);
        var staleSource=new FoodSourceScatterRecords.Capture(f.plan.headHash(),f.op,oldCapture.role(),Set.of(),oldCapture.capture(),oldCapture.sourceReceipt(),oldCapture.sourceImage(),f.scatter().latestHash(),f.next());
        f.reject(FoodTransactionWal.Kind.SCATTER_CAPTURE,staleSource);
        f.admission=UUID.randomUUID();f.witness=UUID.randomUUID();f.sourceWorker=UUID.randomUUID();f.childWorker=UUID.randomUUID();f.capture=1;f.epoch=1;
        f.reject(FoodTransactionWal.Kind.SCATTER_CAPTURE,f.sourceCapture());
        f.saved(Set.of(1));f.reject(FoodTransactionWal.Kind.SCATTER_CAPTURE,f.sourceCapture());
        var remainder=new TreeSet<>(f.plan.ordinals());remainder.remove(1);f.saved(remainder);
        assertTrue(f.index.scatterChildrenCovered(f.scatter(),bootOpen));var childHead=f.scatter().latestHash();assertNotEquals(sealHash,childHead);
        var fresh=f.sourceCapture();f.put(FoodTransactionWal.Kind.SCATTER_CAPTURE,fresh);
        assertEquals(fresh.headHash(),f.scatter().latestHash());assertNotEquals(childHead,f.scatter().latestHash());assertEquals(sourceHead,f.scatter().sourceReceipt());assertEquals(sourceHead,f.index.endpoint(f.id.endpointId()).receipt());
        assertArrayEquals(sealBytes,f.scatter().seal().encode());assertEquals(original.requiredWalSequence(),f.scatter().seal().requiredWalSequence());assertEquals(sealHash,f.scatter().seal().headHash());
        assertTrue(f.scatter().saved().stream().filter(row->row.requiredWalSequence()>bootOpen).allMatch(row->row.proof().capture().forcedJournalSequence()>=bootOpen&&row.proof().ownerSession().equals(f.witness)&&row.fence().admissionSession().equals(f.admission)));
        var replay=FoodTransactionJournalIndex.replay(new FoodTransactionWal.Loaded(f.journal,f.frames),lookup);assertArrayEquals(sealBytes,replay.scatter(f.op).seal().encode());assertEquals(fresh.headHash(),replay.scatter(f.op).latestHash());
        assertEquals(1,f.frames.stream().filter(frame->frame.event().kind()==FoodTransactionWal.Kind.SCATTER_SEALED).count());
        // A durable source Capture is still only an intent; these index checks
        // do not prove the new boot's actual source write/force/final fence.
    }
    void sealedBootReproofCannotReconcileResealOrRecreateOriginalSource(){
        var f=new F();f.prepared();f.normalSeal();var original=f.scatter().seal().encode();f.open();
        f.admission=UUID.randomUUID();f.witness=UUID.randomUUID();f.sourceWorker=UUID.randomUUID();f.childWorker=UUID.randomUUID();f.capture=1;f.epoch=1;f.saved(f.plan.ordinals());
        var late=f.lateCapture(f.key(f.sourceRoute,f.index.sequence()));f.reject(FoodTransactionWal.Kind.SCATTER_CAPTURE,late);
        var decision=FoodSourceScatterRecords.Reconcile.create(f.plan,f.plan.ordinals(),FoodSourceScatterRecords.SourceDisposition.REMOVE,f.read(),f.scatter().latestHash(),f.next());f.reject(FoodTransactionWal.Kind.SCATTER_RECONCILE,decision);
        var good=f.sourceCapture();var receipt=good.sourceReceipt();var wrongReceipt=FoodEndpointReceipt.create(receipt.journalId(),receipt.identity(),receipt.revision()+1,UUID.randomUUID(),receipt.transactionId(),receipt.phase(),receipt.headHash(),receipt.imageHash(),receipt.requiredWalSequence());
        f.reject(FoodTransactionWal.Kind.SCATTER_CAPTURE,new FoodSourceScatterRecords.Capture(good.planHash(),good.operationId(),good.role(),good.ordinals(),good.capture(),wrongReceipt,good.sourceImage(),good.parentHash(),good.requiredWalSequence()));
        f.reject(FoodTransactionWal.Kind.SCATTER_CAPTURE,new FoodSourceScatterRecords.Capture(good.planHash(),good.operationId(),good.role(),good.ordinals(),good.capture(),good.sourceReceipt(),f.source,good.parentHash(),good.requiredWalSequence()));
        f.put(FoodTransactionWal.Kind.SCATTER_CAPTURE,good);f.reject(FoodTransactionWal.Kind.SCATTER_CAPTURE,new FoodSourceScatterRecords.Capture(good.planHash(),good.operationId(),good.role(),good.ordinals(),good.capture(),good.sourceReceipt(),good.sourceImage(),f.scatter().latestHash(),f.next()));
        f.reject(FoodTransactionWal.Kind.SCATTER_SEALED,f.seal());
        var oldBorn=new FoodEndpointReceipt.Identity(f.id.kind(),f.id.cityId(),f.id.dimension(),f.id.endpointId(),UUID.randomUUID(),f.id.x(),f.id.y(),f.id.z());var birth=FoodEndpointBirth.create(f.journal,oldBorn,UUID.randomUUID(),f.next());
        assertThrows(IllegalArgumentException.class,()->f.index.acceptForced(f.frame(FoodTransactionWal.Kind.BIRTH,birth.operationId(),null,new FoodEndpointBirthRecord(birth,f.source).encode()),lookup));
        var oldAnchor=new FoodEndpointAnchorRecord(f.before,f.source,f.birth);assertThrows(IllegalArgumentException.class,()->f.index.acceptForced(f.frame(FoodTransactionWal.Kind.ANCHOR,f.before.operationId(),null,oldAnchor.encode()),lookup));
        assertEquals(FoodTransactionJournalIndex.SnapshotMatch.CONFLICT,f.index.validateLoadSnapshot(f.before,f.source));assertArrayEquals(original,f.scatter().seal().encode());assertEquals(good.sourceReceipt(),f.index.endpoint(f.id.endpointId()).receipt());
    }
    void captureClaimEqualityBindsEveryCanonicalFieldAcrossDetachedImages(){
        var f=new F();f.prepared();f.saved(f.plan.ordinals());var source=f.sourceCapture();
        f.put(FoodTransactionWal.Kind.SCATTER_CAPTURE,source);var forced=f.scatter().latestSourceCapture();
        assertNotSame(source,forced);assertNotSame(source.sourceImage(),forced.sourceImage());assertNotEquals(source,forced);
        assertArrayEquals(source.encode(),forced.encode());assertTrue(FoodSourceScatterRecords.sameCaptureClaim(source,forced));assertTrue(FoodSourceScatterRecords.sameCaptureClaim(forced,source));
        assertFalse(FoodSourceScatterRecords.sameCaptureClaim(null,source));assertFalse(FoodSourceScatterRecords.sameCaptureClaim(source,null));assertFalse(FoodSourceScatterRecords.sameCaptureClaim(null,null));
        var key=source.capture();var changedKey=new FoodScatterSaveEvidence.CaptureKey(key.admissionSession(),key.workerGeneration(),key.route(),key.captureSequence()+1,key.kind(),key.byteLength(),key.admissionDigest(),key.snapshotDigest(),key.forcedJournalSequence());
        var receipt=source.sourceReceipt();var changedReceipt=FoodEndpointReceipt.create(receipt.journalId(),receipt.identity(),receipt.revision()+1,UUID.randomUUID(),receipt.transactionId(),receipt.phase(),receipt.headHash(),receipt.imageHash(),receipt.requiredWalSequence());
        var changedRoot="b".repeat(64);var late=new FoodSourceScatterRecords.Capture(source.planHash(),source.operationId(),source.role(),source.ordinals(),key,receipt,source.sourceImage(),source.parentHash(),source.requiredWalSequence(),FoodSourceScatterRecords.CaptureAdmission.LATE_SOURCE_NEGATIVE,HASH);
        var variants=List.of(
            new FoodSourceScatterRecords.Capture(source.planHash(),source.operationId(),source.role(),source.ordinals(),changedKey,receipt,source.sourceImage(),source.parentHash(),source.requiredWalSequence()),
            new FoodSourceScatterRecords.Capture(source.planHash(),source.operationId(),source.role(),source.ordinals(),key,changedReceipt,source.sourceImage(),source.parentHash(),source.requiredWalSequence()),
            new FoodSourceScatterRecords.Capture(source.planHash(),source.operationId(),source.role(),source.ordinals(),key,receipt,f.source,source.parentHash(),source.requiredWalSequence()),
            new FoodSourceScatterRecords.Capture(source.planHash(),source.operationId(),source.role(),source.ordinals(),key,receipt,source.sourceImage(),changedRoot,source.requiredWalSequence()),
            new FoodSourceScatterRecords.Capture(source.planHash(),source.operationId(),source.role(),source.ordinals(),key,receipt,source.sourceImage(),source.parentHash(),source.requiredWalSequence()+1),
            late);
        for(var variant:variants){assertFalse(FoodSourceScatterRecords.sameCaptureClaim(source,variant));assertFalse(FoodSourceScatterRecords.sameCaptureClaim(source,FoodSourceScatterRecords.Capture.decode(variant.encode())));}
        var lateDecoded=FoodSourceScatterRecords.Capture.decode(late.encode());assertNotSame(late.sourceImage(),lateDecoded.sourceImage());assertTrue(FoodSourceScatterRecords.sameCaptureClaim(late,lateDecoded));
        var differentRoot=new FoodSourceScatterRecords.Capture(late.planHash(),late.operationId(),late.role(),late.ordinals(),late.capture(),late.sourceReceipt(),late.sourceImage(),late.parentHash(),late.requiredWalSequence(),late.admission(),changedRoot);
        assertFalse(FoodSourceScatterRecords.sameCaptureClaim(late,differentRoot));
        var cancelled=new FoodSourceScatterRecords.Capture(f.plan.headHash(),f.op,FoodSourceScatterRecords.CaptureRole.CANCELLED_CHILD_NEGATIVE,Set.of(271),f.key(f.childRoute,f.index.sequence()),null,null,f.scatter().latestHash(),f.next());
        assertTrue(FoodSourceScatterRecords.sameCaptureClaim(cancelled,FoodSourceScatterRecords.Capture.decode(cancelled.encode())));
    }
    void adoptedCurrentBirthAfterRealPickupCanScatterWithoutBirthOnlyRetirement(){
        var f=new F(false,false,false,true,true);
        assertEquals(11,f.index.sequence());assertFalse(f.index.birthHistorical(f.id.endpointId()));assertTrue(f.index.endpoint(f.id.endpointId()).historical());
        assertEquals(2,f.before.revision());assertEquals(FoodEndpointReceipt.Phase.BASELINE,f.before.phase());
        assertEquals(List.of(FoodTransactionWal.Kind.OWNER_OPEN,FoodTransactionWal.Kind.BIRTH,FoodTransactionWal.Kind.ANCHOR,FoodTransactionWal.Kind.BIRTH,FoodTransactionWal.Kind.ANCHOR,FoodTransactionWal.Kind.PREPARE,FoodTransactionWal.Kind.COMMIT,FoodTransactionWal.Kind.APPLIED,FoodTransactionWal.Kind.SEALED,FoodTransactionWal.Kind.ANCHOR,FoodTransactionWal.Kind.ANCHOR_RETIRED),f.frames.stream().map(frame->frame.event().kind()).toList());
        var bytes=f.source.bytes();var birth=f.birth;f.prepared();assertEquals(13,f.index.sequence());f.normalSeal();
        var replay=FoodTransactionJournalIndex.replay(new FoodTransactionWal.Loaded(f.journal,f.frames),lookup);
        assertFalse(replay.birthHistorical(f.id.endpointId()));assertEquals(birth,replay.birth(f.id.endpointId()).birth());assertNotNull(replay.scatter(f.op).seal());assertArrayEquals(bytes,replay.scatter(f.op).plan().sourceBeforeImage().bytes());
        assertEquals(1,replay.transactions().size());assertEquals(FoodTransactionJournalIndex.Stage.SEALED,replay.transactions().values().iterator().next().stage());
    }
    void adoptedBirthStillRequiresExactRegisteredIdentityAndRejectsOldSource(){
        var wrong=new F(false,false,false,true,true);var raw=wrong.plan.toNbt();
        raw.put("sourceBirth",FoodEndpointBirth.create(wrong.journal,wrong.id,UUID.randomUUID(),wrong.birth.requiredWalSequence()).toNbt());
        var changed=FoodSourceScatterPlan.fromNbt(raw);var parts=changed.parts(wrong.next());for(var part:parts)wrong.put(FoodTransactionWal.Kind.SCATTER_PLAN_PART,part);
        wrong.reject(FoodTransactionWal.Kind.SCATTER_PREPARED,FoodSourceScatterRecords.Prepared.of(changed,parts));assertNull(wrong.index.scatter(wrong.op));
        var f=new F(false,false,false,true,true);f.prepared();f.normalSeal();
        assertEquals(FoodTransactionJournalIndex.SnapshotMatch.CONFLICT,f.index.validateLoadSnapshot(f.before,f.source));
        var retired=FoodSourceScatterRecords.retireBaseline(new FoodEndpointAnchorRecord(f.before,f.source,f.birth));
        assertThrows(IllegalArgumentException.class,()->f.index.acceptForced(f.frame(retired.kind(),retired.transactionId(),null,retired.payloadBytes()),lookup));
        assertThrows(IllegalArgumentException.class,()->f.index.acceptForced(f.frame(FoodTransactionWal.Kind.ANCHOR,f.before.operationId(),null,new FoodEndpointAnchorRecord(f.before,f.source,f.birth).encode()),lookup));
    }
    private void rejectWrongParentsThenForce(F f,FoodTransactionWal.Kind kind,FoodSourceScatterRecords.Payload payload){
        var event=FoodSourceScatterRecords.scatterEvent(f.plan,kind,payload.encode());
        assertEquals(f.op,event.transactionId());assertEquals(f.before.transactionId(),event.parentId());
        assertArrayEquals(payload.encode(),event.payloadBytes());
        var original=f.index;
        // The first opaque PART creates only a draft. Its source parent can be
        // validated only once PREPARED reconstructs the complete typed plan.
        if(kind!=FoodTransactionWal.Kind.SCATTER_PLAN_PART||!f.index.scatterDrafts().isEmpty()){
            assertThrows(IllegalArgumentException.class,()->f.index.acceptForced(f.frame(kind,f.op,null,payload.encode()),lookup));
            assertThrows(IllegalArgumentException.class,()->f.index.acceptForced(f.frame(kind,f.op,UUID.randomUUID(),payload.encode()),lookup));
        }
        assertSame(original,f.index);f.put(kind,payload);
    }
    void typedScatterEventsPreserveNonNullSourceParentAcrossEveryForcedClaim(){
        for(var badParent:Arrays.asList(null,UUID.randomUUID())){
            var draft=new F(false,false,false,true);var draftParts=draft.plan.parts(draft.next());
            for(var part:draftParts)draft.append(FoodTransactionWal.Kind.SCATTER_PLAN_PART,draft.op,badParent,part.encode());
            var prepared=FoodSourceScatterRecords.Prepared.of(draft.plan,draftParts);
            assertThrows(IllegalArgumentException.class,()->draft.index.acceptForced(draft.frame(FoodTransactionWal.Kind.SCATTER_PREPARED,draft.op,badParent,prepared.encode()),lookup));
            assertNull(draft.index.scatter(draft.op));assertTrue(draft.index.scatterChildren().isEmpty());assertTrue(draft.index.endpoint(draft.id.endpointId()).historical());
        }
        var normal=new F(false,false,false,true);assertEquals(FoodEndpointReceipt.Phase.BASELINE,normal.before.phase());assertNotNull(normal.before.transactionId());
        var normalParts=normal.plan.parts(normal.next());for(var part:normalParts)rejectWrongParentsThenForce(normal,FoodTransactionWal.Kind.SCATTER_PLAN_PART,part);
        rejectWrongParentsThenForce(normal,FoodTransactionWal.Kind.SCATTER_PREPARED,FoodSourceScatterRecords.Prepared.of(normal.plan,normalParts));
        rejectWrongParentsThenForce(normal,FoodTransactionWal.Kind.SCATTER_CHILD_SAVED,normal.child(normal.plan.ordinals()));
        rejectWrongParentsThenForce(normal,FoodTransactionWal.Kind.SCATTER_CAPTURE,normal.sourceCapture());
        rejectWrongParentsThenForce(normal,FoodTransactionWal.Kind.SCATTER_SEALED,normal.seal());
        var recovered=new F(false,false,false,true);var parts=recovered.plan.parts(recovered.next());
        for(var part:parts)rejectWrongParentsThenForce(recovered,FoodTransactionWal.Kind.SCATTER_PLAN_PART,part);
        rejectWrongParentsThenForce(recovered,FoodTransactionWal.Kind.SCATTER_PREPARED,FoodSourceScatterRecords.Prepared.of(recovered.plan,parts));
        var decision=FoodSourceScatterRecords.Reconcile.create(recovered.plan,recovered.plan.ordinals(),FoodSourceScatterRecords.SourceDisposition.REMOVE,recovered.read(),recovered.scatter().latestHash(),recovered.next());
        rejectWrongParentsThenForce(recovered,FoodTransactionWal.Kind.SCATTER_RECONCILE,decision);
        rejectWrongParentsThenForce(recovered,FoodTransactionWal.Kind.SCATTER_CHILD_SAVED,recovered.child(recovered.plan.ordinals()));
        rejectWrongParentsThenForce(recovered,FoodTransactionWal.Kind.SCATTER_CAPTURE,recovered.sourceCapture());
        rejectWrongParentsThenForce(recovered,FoodTransactionWal.Kind.SCATTER_SEALED,recovered.seal());
        for(var fixture:List.of(normal,recovered)){
            var replay=FoodTransactionJournalIndex.replay(new FoodTransactionWal.Loaded(fixture.journal,fixture.frames),lookup);
            assertEquals(fixture.scatter().seal().headHash(),replay.scatter(fixture.op).seal().headHash());assertEquals(fixture.birth,replay.birth(fixture.id.endpointId()).birth());
            fixture.frames.stream().filter(frame->frame.event().kind().name().startsWith("SCATTER_")).forEach(frame->{assertEquals(fixture.op,frame.event().transactionId());assertEquals(fixture.before.transactionId(),frame.event().parentId());});
        }
    }
    void typedScatterEventsKeepNullSourceParentAndRejectUnrelatedKinds(){
        var f=new F();assertNull(f.before.transactionId());f.prepared();f.normalSeal();
        var replay=FoodTransactionJournalIndex.replay(new FoodTransactionWal.Loaded(f.journal,f.frames),lookup);assertNotNull(replay.scatter(f.op).seal());
        for(var kind:FoodTransactionWal.Kind.values())if(!kind.name().startsWith("SCATTER_"))assertThrows(IllegalArgumentException.class,()->FoodSourceScatterRecords.scatterEvent(f.plan,kind,new byte[0]));
        assertThrows(IllegalArgumentException.class,()->FoodSourceScatterRecords.scatterEvent(f.plan,null,new byte[0]));
        f.frames.stream().filter(frame->frame.event().kind().name().startsWith("SCATTER_")).forEach(frame->assertNull(frame.event().parentId()));
    }
    void baselineRetirementUsesIndependentEventAndPreservesExactAnchor(){
        var f=new F();var operation=UUID.randomUUID();
        var receipt=FoodEndpointReceipt.create(f.journal,f.id,1,operation,operation,FoodEndpointReceipt.Phase.BASELINE,f.before.headHash(),f.source.digest(),f.next());
        var record=new FoodEndpointAnchorRecord(receipt,f.source,f.birth);
        f.append(FoodTransactionWal.Kind.ANCHOR,operation,null,record.encode());
        assertFalse(f.index.endpoint(f.id.endpointId()).historical());
        var event=FoodSourceScatterRecords.retireBaseline(record);
        assertEquals(FoodTransactionWal.Kind.ANCHOR_RETIRED,event.kind());assertNull(event.parentId());assertNotEquals(operation,event.transactionId());
        assertNotEquals(event.transactionId(),FoodSourceScatterRecords.retireBaseline(record).transactionId());
        assertArrayEquals(record.encode(),event.payloadBytes());
        var decoded=FoodEndpointAnchorRecord.decode(event.payloadBytes(),lookup);
        assertEquals(receipt,decoded.receipt());assertEquals(f.birth,decoded.birth());assertArrayEquals(f.source.bytes(),decoded.image().bytes());
        f.append(event.kind(),event.transactionId(),event.parentId(),event.payloadBytes());
        var replay=FoodTransactionJournalIndex.replay(new FoodTransactionWal.Loaded(f.journal,f.frames),lookup);
        var endpoint=replay.endpoint(f.id.endpointId());assertTrue(endpoint.historical());assertEquals(receipt,endpoint.receipt());assertArrayEquals(f.source.bytes(),endpoint.image().bytes());assertEquals(f.birth,replay.birth(f.id.endpointId()).birth());
    }
    void baselineRetirementRejectsReusedOperationHistoricalAndWrongHead(){
        var f=new F();var original=new FoodEndpointAnchorRecord(f.before,f.source,f.birth);
        var historical=FoodSourceScatterRecords.retireBaseline(original);
        assertThrows(IllegalArgumentException.class,()->f.index.acceptForced(f.frame(historical.kind(),historical.transactionId(),historical.parentId(),historical.payloadBytes()),lookup));
        var operation=UUID.randomUUID();var receipt=FoodEndpointReceipt.create(f.journal,f.id,1,operation,operation,FoodEndpointReceipt.Phase.BASELINE,f.before.headHash(),f.source.digest(),f.next());
        var record=new FoodEndpointAnchorRecord(receipt,f.source,f.birth);f.append(FoodTransactionWal.Kind.ANCHOR,operation,null,record.encode());
        assertThrows(IllegalArgumentException.class,()->f.index.acceptForced(f.frame(FoodTransactionWal.Kind.ANCHOR_RETIRED,operation,null,record.encode()),lookup));
        var wrongHead=FoodSourceScatterRecords.retireBaseline(original);
        assertThrows(IllegalArgumentException.class,()->f.index.acceptForced(f.frame(wrongHead.kind(),wrongHead.transactionId(),null,wrongHead.payloadBytes()),lookup));
        var missingBirth=FoodSourceScatterRecords.retireBaseline(new FoodEndpointAnchorRecord(receipt,f.source));
        assertThrows(IllegalArgumentException.class,()->f.index.acceptForced(f.frame(missingBirth.kind(),missingBirth.transactionId(),null,missingBirth.payloadBytes()),lookup));
        assertFalse(f.index.endpoint(f.id.endpointId()).historical());assertEquals(receipt,f.index.endpoint(f.id.endpointId()).receipt());
        var event=FoodSourceScatterRecords.retireBaseline(record);f.append(event.kind(),event.transactionId(),null,event.payloadBytes());
        var repeat=FoodSourceScatterRecords.retireBaseline(record);
        assertThrows(IllegalArgumentException.class,()->f.index.acceptForced(f.frame(repeat.kind(),repeat.transactionId(),null,repeat.payloadBytes()),lookup));
    }
    void actualMixedPlanDerivesDistinctOriginsWithoutChangingSourceOrInventingBirth(){var f=new F();var original=f.source.bytes();var p=FoodSourceScatterPlan.decode(f.plan.encode(),lookup);assertEquals(f.plan,p);assertEquals(Set.of(1,2,3,4,5,271),p.ordinals());assertEquals(6,p.childCount());for(var c:p.children()){assertTrue(c.provisionalOrigin().provisional());assertTrue(c.finalOrigin().isFinal());assertEquals(p.headHash(),c.finalOrigin().planHash());assertEquals(FoodEndpointReceipt.Kind.ITEM,c.finalReceipt().identity().kind());assertEquals(p.requiredWalSequence(),c.finalReceipt().requiredWalSequence());c.finalOrigin().requireReceipt(c.finalReceipt());}assertArrayEquals(original,f.source.bytes());assertEquals("native-whole-component",p.child(2).image().decodeStacks(lookup).getFirst().get(DataComponentTypes.CUSTOM_DATA).copyNbt().getString("cargo"));assertEquals(FoodScatterItemOrigin.Role.BLOCK_LOOT,p.child(271).role());}
    void maximum270SplitsRemainShardedAndOutsideOrdinaryEndpointCapacity(){var f=new F(true,false);assertEquals(270,f.plan.observation().splits().size());assertTrue(f.plan.encode().length>FoodTransactionWal.MAX_PAYLOAD_BYTES);assertTrue(f.plan.encode().length<=128*1024);var parts=f.plan.parts(f.next());assertTrue(parts.size()>1);assertTrue(parts.size()<=8);for(var p:parts){assertTrue(p.partBytes().length<=16*1024);assertTrue(p.encode().length<FoodTransactionWal.MAX_PAYLOAD_BYTES);}f.prepared();assertEquals(271,f.index.scatterChildren().size());assertEquals(1,f.index.endpoints().size());assertEquals(f.plan,FoodSourceScatterPlan.decode(f.plan.encode(),lookup));assertNull(f.index.birth(f.plan.child(270).childUuid()));}
    void planCanonicalTypesCloneAndSourceBaselineAreStrict(){var f=new F();byte[] bytes=f.plan.encode();var copy=FoodSourceScatterPlan.decode(bytes,lookup);Arrays.fill(bytes,(byte)0);var exported=copy.encode();Arrays.fill(exported,(byte)0);assertEquals(f.plan,copy);assertThrows(UnsupportedOperationException.class,()->copy.initialCuts().clear());for(var key:List.of("schema","requiredWalSequence","sourceBirth","baseline")){var n=f.plan.toNbt();n.remove(key);assertThrows(IllegalArgumentException.class,()->FoodSourceScatterPlan.fromNbt(n));}var n=f.plan.toNbt();n.putLong("schema",1);assertThrows(IllegalArgumentException.class,()->FoodSourceScatterPlan.fromNbt(n));var bad=f.plan.toNbt();bad.putInt("schema",2);assertThrows(IllegalArgumentException.class,()->FoodSourceScatterPlan.fromNbt(bad));assertThrows(IllegalArgumentException.class,()->FoodSourceScatterPlan.decode(new byte[128*1024+1],lookup));var raw=f.plan.encode();assertThrows(IllegalArgumentException.class,()->FoodSourceScatterPlan.decode(Arrays.copyOf(raw,raw.length+1),lookup));}
    void exactComponentsAndActualChildIdentityCannotBeChanged(){var f=new F();var n=f.plan.toNbt();var ids=n.getList("incarnations",11);ids.set(1,ids.get(0).copy());assertThrows(IllegalArgumentException.class,()->FoodSourceScatterPlan.fromNbt(n));var mixed=f.plan.toNbt();mixed.getList("blockLoot",10).getCompound(0).putUuid("uuid",f.plan.child(1).childUuid());assertThrows(IllegalArgumentException.class,()->FoodSourceScatterPlan.fromNbt(mixed));var receipt=f.before.toNbt();receipt.putString("imageHash",HASH);var wrong=f.plan.toNbt();wrong.put("sourceBefore",receipt);assertThrows(IllegalArgumentException.class,()->FoodSourceScatterPlan.fromNbt(wrong));var born=f.plan.toNbt();born.getCompound("sourceBirth").putUuid("incarnation",UUID.randomUUID());assertThrows(IllegalArgumentException.class,()->FoodSourceScatterPlan.fromNbt(born));}
    void partDraftCannotAuthorizeAndRestartDropsOnlyUnpreparedDraft(){var f=new F();var parts=f.plan.parts(f.next());f.put(FoodTransactionWal.Kind.SCATTER_PLAN_PART,parts.getFirst());assertNull(f.index.scatter(f.op));assertTrue(f.index.scatterChildren().isEmpty());assertTrue(f.index.endpoint(f.id.endpointId()).historical());var head=f.index.endpoint(f.id.endpointId()).receipt();f.open();assertTrue(f.index.scatterDrafts().isEmpty());assertEquals(head,f.index.endpoint(f.id.endpointId()).receipt());f.reject(FoodTransactionWal.Kind.SCATTER_PREPARED,FoodSourceScatterRecords.Prepared.of(f.plan,parts));}
    void missingReorderedCrossOperationPartsAndWrongRootAreRejected(){var f=new F(true,false);var parts=f.plan.parts(f.next());f.reject(FoodTransactionWal.Kind.SCATTER_PLAN_PART,parts.get(1));f.put(FoodTransactionWal.Kind.SCATTER_PLAN_PART,parts.getFirst());var p=parts.get(1);f.reject(FoodTransactionWal.Kind.SCATTER_PLAN_PART,new FoodSourceScatterRecords.Part(UUID.randomUUID(),p.ordinal(),p.total(),p.totalBytes(),p.planHash(),p.partBytes(),f.next()));var prepared=FoodSourceScatterRecords.Prepared.of(f.plan,parts);f.reject(FoodTransactionWal.Kind.SCATTER_PREPARED,new FoodSourceScatterRecords.Prepared(f.op,f.plan.headHash(),HASH,parts.size(),f.plan.encode().length,f.next()));for(int i=1;i<parts.size();i++)f.put(FoodTransactionWal.Kind.SCATTER_PLAN_PART,parts.get(i));f.reject(FoodTransactionWal.Kind.SCATTER_PREPARED,new FoodSourceScatterRecords.Prepared(f.op,f.plan.headHash(),HASH,parts.size(),f.plan.encode().length,f.next()));assertNull(f.index.scatter(f.op));}
    void preparedRequiresCurrentHistoricalSourceAndExactBirth(){var f=new F();var anchor=new FoodEndpointAnchorRecord(FoodEndpointReceipt.create(f.journal,f.id,1,UUID.randomUUID(),UUID.randomUUID(),FoodEndpointReceipt.Phase.BASELINE,f.before.headHash(),f.source.digest(),f.next()),f.source,f.birth);f.append(FoodTransactionWal.Kind.ANCHOR,anchor.receipt().operationId(),null,anchor.encode());var raw=f.plan.toNbt();raw.putLong("requiredWalSequence",f.next()+1);var changed=FoodSourceScatterPlan.fromNbt(raw);var parts=changed.parts(f.next());for(var p:parts)f.put(FoodTransactionWal.Kind.SCATTER_PLAN_PART,p);f.reject(FoodTransactionWal.Kind.SCATTER_PREPARED,FoodSourceScatterRecords.Prepared.of(changed,parts));}
    void normalAllChildrenBeforeSourceNegativeAndUniqueSeal(){var f=new F();f.prepared();f.reject(FoodTransactionWal.Kind.SCATTER_CAPTURE,f.sourceCapture());f.normalSeal();assertNotNull(f.scatter().seal());assertEquals(FoodEndpointReceipt.Phase.SCATTERED,f.index.endpoint(f.id.endpointId()).receipt().phase());assertEquals(FoodTransactionJournalIndex.SnapshotMatch.CONFLICT,f.index.validateLoadSnapshot(f.before,f.source));var replay=FoodTransactionJournalIndex.replay(new FoodTransactionWal.Loaded(f.journal,f.frames),lookup);assertEquals(f.scatter().seal().headHash(),replay.scatter(f.op).seal().headHash());assertEquals(1,replay.endpoints().size());f.reject(FoodTransactionWal.Kind.SCATTER_SEALED,f.seal());}
    void incompleteWrongRouteOldWatermarkAndWrongCutProofCannotSeal(){var f=new F();f.prepared();f.saved(Set.of(1,2,3));f.reject(FoodTransactionWal.Kind.SCATTER_CAPTURE,f.sourceCapture());var good=f.child(Set.of(271));var k=good.proof().capture();var stale=new FoodScatterSaveEvidence.CaptureKey(k.admissionSession(),k.workerGeneration(),k.route(),k.captureSequence(),k.kind(),k.byteLength(),k.admissionDigest(),k.snapshotDigest(),f.plan.requiredWalSequence()-1);var p=new FoodScatterSaveEvidence.PositiveCapture(f.witness,UUID.randomUUID(),stale,1,2);f.reject(FoodTransactionWal.Kind.SCATTER_CHILD_SAVED,new FoodSourceScatterRecords.ChildSaved(f.plan.headHash(),f.op,good.mode(),good.ordinals(),p,f.fence(p),null,good.parentHash(),f.next()));assertThrows(IllegalArgumentException.class,()->new FoodSourceScatterRecords.ChildSaved(f.plan.headHash(),f.op,good.mode(),good.ordinals(),good.proof(),new FoodScatterSaveEvidence.FenceCut(f.admission,UUID.randomUUID(),f.childRoute,3,999,999),null,good.parentHash(),f.next()));var wrongRoute=new FoodEndpointSaveWitness.Route("minecraft:overworld","entities",1,0);var rproof=f.proof(wrongRoute,f.index.sequence());f.reject(FoodTransactionWal.Kind.SCATTER_CHILD_SAVED,new FoodSourceScatterRecords.ChildSaved(f.plan.headHash(),f.op,good.mode(),good.ordinals(),rproof,f.fence(rproof),null,good.parentHash(),f.next()));}
    void witnessAndAdmissionNamespacesRemainIndependentButSameBootProofsAgree(){var f=new F();assertNotEquals(f.witness,f.admission);f.prepared();f.saved(Set.of(1));var old=f.witness;f.witness=UUID.randomUUID();f.reject(FoodTransactionWal.Kind.SCATTER_CHILD_SAVED,f.child(Set.of(2,3,4,5,271)));f.witness=old;f.saved(Set.of(2,3,4,5,271));f.put(FoodTransactionWal.Kind.SCATTER_CAPTURE,f.sourceCapture());f.put(FoodTransactionWal.Kind.SCATTER_SEALED,f.seal());}
    void partialPresenceRetainsUnpersistedStockAndCancelsOriginalBlockLootFirst(){var f=new F();f.prepared();var decision=f.reconcile(Set.of(1,271));f.put(FoodTransactionWal.Kind.SCATTER_RECONCILE,decision);assertEquals(Set.of(1),decision.retained());assertEquals(Set.of(271),decision.cancelledPersistedLoot());var after=decision.afterImage().decodeStacks(lookup);assertTrue(after.get(0).isEmpty());assertEquals(64,after.get(4).getCount());assertEquals(13,after.get(8).getCount());f.saved(Set.of(1));f.reject(FoodTransactionWal.Kind.SCATTER_CAPTURE,f.sourceCapture());f.cancelLoot();f.put(FoodTransactionWal.Kind.SCATTER_CAPTURE,f.sourceCapture());f.put(FoodTransactionWal.Kind.SCATTER_SEALED,f.seal());assertEquals(FoodEndpointReceipt.Phase.BASELINE,f.scatter().seal().sourceReceipt().phase());assertTrue(f.index.scatterChildCancelled(f.plan.child(271).childUuid()));assertFalse(f.index.scatterChildCancelled(f.plan.child(1).childUuid()));}
    void fixedReconcileRejectsSecondDecisionAndNeverSubtractsTwice(){var f=new F();f.prepared();var r=f.reconcile(Set.of(1));f.put(FoodTransactionWal.Kind.SCATTER_RECONCILE,r);assertEquals(FoodTransactionJournalIndex.SnapshotMatch.EXACT_BEFORE,f.index.validateLoadSnapshot(f.before,f.source));assertEquals(FoodTransactionJournalIndex.SnapshotMatch.EXACT_AFTER,f.index.validateLoadSnapshot(r.sourceAfter(),r.afterImage()));var twice=FoodSourceScatterRecords.Reconcile.create(f.plan,Set.of(2),FoodSourceScatterRecords.SourceDisposition.RETAIN,f.read(),f.scatter().latestHash(),f.next());f.reject(FoodTransactionWal.Kind.SCATTER_RECONCILE,twice);assertArrayEquals(r.afterImage().bytes(),f.index.endpoint(f.id.endpointId()).image().bytes());assertEquals(FoodTransactionJournalIndex.SnapshotMatch.CONFLICT,f.index.validateLoadSnapshot(r.sourceAfter(),empty()));}
    void actualSpawnFalseLossCannotBeReportedAsSavedPresence(){var f=new F(false,true);f.prepared();assertFalse(f.plan.child(1).spawned());f.reject(FoodTransactionWal.Kind.SCATTER_CHILD_SAVED,f.child(Set.of(1)));assertThrows(IllegalArgumentException.class,()->f.reconcile(Set.of(1)));var r=f.reconcile(Set.of());assertEquals(Set.of(1),r.destroyed());assertTrue(r.afterImage().decodeStacks(lookup).get(0).isEmpty());assertEquals(64,r.afterImage().decodeStacks(lookup).get(4).getCount());}
    void captureBeforeNativeWriteCanBeReconciledAfterCrash(){var f=new F();f.prepared();f.saved(f.plan.ordinals());f.put(FoodTransactionWal.Kind.SCATTER_CAPTURE,f.sourceCapture());f.open();var r=FoodSourceScatterRecords.Reconcile.create(f.plan,f.plan.ordinals(),FoodSourceScatterRecords.SourceDisposition.REMOVE,f.read(),f.scatter().latestHash(),f.next());f.put(FoodTransactionWal.Kind.SCATTER_RECONCILE,r);assertArrayEquals(empty().bytes(),r.afterImage().bytes());assertNull(f.scatter().seal());}
    void restartRequiresNewChildrenProofAndKeepsOriginalSeal(){var f=new F();f.prepared();f.normalSeal();var original=f.scatter().seal().encode();f.open();f.admission=UUID.randomUUID();f.witness=UUID.randomUUID();f.sourceWorker=UUID.randomUUID();f.childWorker=UUID.randomUUID();f.capture=1;f.epoch=1;f.reject(FoodTransactionWal.Kind.SCATTER_CAPTURE,f.sourceCapture());f.saved(f.plan.ordinals());f.put(FoodTransactionWal.Kind.SCATTER_CAPTURE,f.sourceCapture());assertArrayEquals(original,f.scatter().seal().encode());assertEquals(1,f.frames.stream().filter(v->v.event().kind()==FoodTransactionWal.Kind.SCATTER_SEALED).count());}
    void sourceAddressCannotBeReusedUntilSealedNegativeAndOldRawNeverRevives(){var f=new F();f.prepared();var identity=new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.BARREL,f.city,f.id.dimension(),UUID.randomUUID(),UUID.randomUUID(),8,1,8);var born=FoodEndpointBirth.create(f.journal,identity,UUID.randomUUID(),f.next());var record=new FoodEndpointBirthRecord(born,empty());var frame=f.frame(FoodTransactionWal.Kind.BIRTH,born.operationId(),null,record.encode());assertThrows(IllegalArgumentException.class,()->f.index.acceptForced(frame,lookup));f.normalSeal();born=FoodEndpointBirth.create(f.journal,identity,UUID.randomUUID(),f.next());f.append(FoodTransactionWal.Kind.BIRTH,born.operationId(),null,new FoodEndpointBirthRecord(born,empty()).encode());assertTrue(f.index.scatterAddressReleased(f.id));assertEquals(FoodTransactionJournalIndex.SnapshotMatch.CONFLICT,f.index.validateHistoricalSnapshot(f.before,f.source));assertEquals(FoodTransactionJournalIndex.SnapshotMatch.CONFLICT,f.index.validateLoadSnapshot(f.plan.sourceFinalReceipt(),empty()));}
    void retainedSourceCanAdvanceFinanceWithoutOldScatterShadow(){var f=new F();f.prepared();var r=f.reconcile(Set.of(1));f.put(FoodTransactionWal.Kind.SCATTER_RECONCILE,r);f.saved(Set.of(1));f.put(FoodTransactionWal.Kind.SCATTER_CAPTURE,f.sourceCapture());f.put(FoodTransactionWal.Kind.SCATTER_SEALED,f.seal());var receipt=FoodEndpointReceipt.create(f.journal,f.id,r.sourceAfter().revision()+1,UUID.randomUUID(),UUID.randomUUID(),FoodEndpointReceipt.Phase.BASELINE,r.sourceAfter().headHash(),r.afterImage().digest(),f.next());var anchor=new FoodEndpointAnchorRecord(receipt,r.afterImage(),f.birth);f.append(FoodTransactionWal.Kind.ANCHOR,receipt.operationId(),null,anchor.encode());assertEquals(FoodTransactionJournalIndex.SnapshotMatch.EXACT_BEFORE,f.index.validateSnapshot(receipt,r.afterImage()));assertEquals(FoodTransactionJournalIndex.SnapshotMatch.CONFLICT,f.index.validateHistoricalSnapshot(r.sourceAfter(),r.afterImage()));assertEquals(FoodTransactionJournalIndex.SnapshotMatch.CONFLICT,f.index.validateLoadSnapshot(f.before,f.source));}
    void malformedSmallRecordsAndEvidenceRejectUnknownTypesAndGateNamespaceMixups(){var f=new F();f.prepared();var saved=f.child(Set.of(1));for(var key:List.of("schema","requiredWalSequence","ordinals","proof")){var n=saved.toNbt();n.remove(key);assertThrows(IllegalArgumentException.class,()->FoodSourceScatterRecords.ChildSaved.decode(FoodInventoryImage.canonicalBytes(n,FoodTransactionWal.MAX_PAYLOAD_BYTES)));}var n=saved.toNbt();n.putLong("schema",1);assertThrows(IllegalArgumentException.class,()->FoodSourceScatterRecords.ChildSaved.decode(FoodInventoryImage.canonicalBytes(n,FoodTransactionWal.MAX_PAYLOAD_BYTES)));var proof=saved.proof();assertThrows(IllegalArgumentException.class,()->new FoodScatterSaveEvidence.FenceCut(f.admission,f.childWorker,f.childRoute,3,99999,proof.capture().captureSequence()-1).requireCoverage(proof.capture()));var fence=new FoodScatterSaveEvidence.FenceCut(f.admission,f.childWorker,f.childRoute,3,0,proof.capture().captureSequence());assertDoesNotThrow(()->fence.requireCoverage(proof.capture()));var raw=saved.encode();assertArrayEquals(raw,FoodSourceScatterRecords.ChildSaved.decode(raw).encode());}
    void earlySourceAbsenceKeepsOriginalWatermarkAndUsesForcedLateIntent(){
        var f=new F();var early=f.key(f.sourceRoute,f.index.sequence());var original=early.toNbt();f.prepared();f.saved(f.plan.ordinals());
        var intent=f.lateCapture(early);assertTrue(early.forcedJournalSequence()<f.plan.requiredWalSequence());
        f.reject(FoodTransactionWal.Kind.SCATTER_CAPTURE,new FoodSourceScatterRecords.Capture(intent.planHash(),intent.operationId(),intent.role(),intent.ordinals(),early,intent.sourceReceipt(),intent.sourceImage(),intent.parentHash(),intent.requiredWalSequence()));
        f.put(FoodTransactionWal.Kind.SCATTER_CAPTURE,intent);assertEquals(original,f.scatter().latestSourceCapture().capture().toNbt());
        assertEquals(FoodSourceScatterRecords.CaptureAdmission.LATE_SOURCE_NEGATIVE,FoodSourceScatterRecords.Capture.decode(intent.encode()).admission());
        var sealed=f.seal();var relabelled=new FoodScatterSaveEvidence.CaptureKey(early.admissionSession(),early.workerGeneration(),early.route(),early.captureSequence(),early.kind(),early.byteLength(),early.admissionDigest(),early.snapshotDigest(),intent.requiredWalSequence());
        var fakeProof=new FoodScatterSaveEvidence.PositiveCapture(sealed.sourceProof().ownerSession(),sealed.sourceProof().watchId(),relabelled,sealed.sourceProof().writeEpoch(),sealed.sourceProof().syncEpoch());
        f.reject(FoodTransactionWal.Kind.SCATTER_SEALED,new FoodSourceScatterRecords.Seal(sealed.planHash(),sealed.operationId(),sealed.outcome(),sealed.sourceCaptureHash(),sealed.childEvidenceRoot(),sealed.sourceReceipt(),fakeProof,sealed.sourceFence(),sealed.parentHash(),sealed.requiredWalSequence(),sealed.materialDisposition()));
        f.put(FoodTransactionWal.Kind.SCATTER_SEALED,f.seal());assertEquals(original,f.scatter().seal().sourceProof().capture().toNbt());
        var replay=FoodTransactionJournalIndex.replay(new FoodTransactionWal.Loaded(f.journal,f.frames),lookup);assertEquals(intent.headHash(),replay.scatter(f.op).latestSourceCapture().headHash());
    }
    void lateSourceIntentRejectsIncompleteChildrenWrongCutNewBootAndChangedProof(){
        var f=new F();var early=f.key(f.sourceRoute,f.index.sequence());f.prepared();f.reject(FoodTransactionWal.Kind.SCATTER_CAPTURE,f.lateCapture(early));f.saved(f.plan.ordinals());
        var cut=f.plan.initialCuts().stream().filter(v->v.route().equals(f.sourceRoute)).findFirst().orElseThrow();
        var beforeCut=new FoodScatterSaveEvidence.CaptureKey(early.admissionSession(),early.workerGeneration(),early.route(),cut.gateCaptureCut(),early.kind(),early.byteLength(),early.admissionDigest(),early.snapshotDigest(),early.forcedJournalSequence());
        f.reject(FoodTransactionWal.Kind.SCATTER_CAPTURE,f.lateCapture(beforeCut));
        var wrongWorker=new FoodScatterSaveEvidence.CaptureKey(early.admissionSession(),UUID.randomUUID(),early.route(),early.captureSequence(),early.kind(),early.byteLength(),early.admissionDigest(),early.snapshotDigest(),early.forcedJournalSequence());
        f.reject(FoodTransactionWal.Kind.SCATTER_CAPTURE,f.lateCapture(wrongWorker));
        var intent=f.lateCapture(early);var wrongRoot=new FoodSourceScatterRecords.Capture(intent.planHash(),intent.operationId(),intent.role(),intent.ordinals(),early,intent.sourceReceipt(),intent.sourceImage(),intent.parentHash(),intent.requiredWalSequence(),intent.admission(),HASH);f.reject(FoodTransactionWal.Kind.SCATTER_CAPTURE,wrongRoot);
        f.put(FoodTransactionWal.Kind.SCATTER_CAPTURE,intent);f.saved(Set.of(1));f.reject(FoodTransactionWal.Kind.SCATTER_SEALED,f.seal());
        var restarted=new F();var old=restarted.key(restarted.sourceRoute,restarted.index.sequence());restarted.prepared();restarted.open();restarted.saved(restarted.plan.ordinals());restarted.reject(FoodTransactionWal.Kind.SCATTER_CAPTURE,restarted.lateCapture(old));
        var recovered=new F();var original=recovered.key(recovered.sourceRoute,recovered.index.sequence());recovered.prepared();recovered.put(FoodTransactionWal.Kind.SCATTER_RECONCILE,recovered.reconcile(Set.of(1)));recovered.saved(Set.of(1));recovered.reject(FoodTransactionWal.Kind.SCATTER_CAPTURE,recovered.lateCapture(original));
    }
    void persistedReadEvidenceKeepsIndependentActualWorkerCutsAndZeroGeneration(){
        var f=new F();var read=f.read();assertEquals(0,read.routes().get(0).writeGeneration());assertEquals(17,read.routes().get(1).writeGeneration());assertNotEquals(read.routes().get(0).readSession(),read.routes().get(1).readSession());
        var roundTrip=FoodScatterSaveEvidence.ReadEvidence.fromNbt(read.toNbt());assertEquals(read,roundTrip);assertFalse(read.toNbt().contains("session"));assertFalse(read.toNbt().contains("generation"));
        f.prepared();var r=FoodSourceScatterRecords.Reconcile.create(f.plan,Set.of(1),FoodSourceScatterRecords.SourceDisposition.RETAIN,read,f.scatter().latestHash(),f.next());f.put(FoodTransactionWal.Kind.SCATTER_RECONCILE,r);assertEquals(read,FoodSourceScatterRecords.Reconcile.decode(r.encode()).readEvidence());
    }
    void persistedReadEvidenceRejectsCrossWorkerCutAndInconsistentSameWorkerRead(){
        var f=new F();var read=f.read();var source=read.routes().get(0);var child=read.routes().get(1);
        assertThrows(IllegalArgumentException.class,()->new FoodScatterSaveEvidence.RouteRead(source.route(),source.readSession(),source.writeGeneration(),child.verifiedCut(),source.byteLength(),source.snapshotDigest()));
        var alias=new FoodScatterSaveEvidence.RouteRead(child.route(),source.readSession(),source.writeGeneration(),source.verifiedCut(),500,HASH);assertThrows(IllegalArgumentException.class,()->new FoodScatterSaveEvidence.ReadEvidence(HASH,HASH,2,List.of(source,alias)));
        var otherRoute=new FoodEndpointSaveWitness.Route(source.route().dimension(),source.route().storageType(),1,0);var changed=new FoodScatterSaveEvidence.RouteRead(otherRoute,child.readSession(),17,child.verifiedCut(),500,HASH);assertThrows(IllegalArgumentException.class,()->new FoodScatterSaveEvidence.ReadEvidence(HASH,HASH,3,List.of(source,changed,child)));
        var sameWorker=new FoodScatterSaveEvidence.RouteRead(otherRoute,source.readSession(),0,source.verifiedCut(),0,HASH);assertDoesNotThrow(()->new FoodScatterSaveEvidence.ReadEvidence(HASH,HASH,3,List.of(source,sameWorker,child)));
        for(var field:List.of("session","generation","verifiedCut")){var n=source.toNbt();n.remove(field);assertThrows(IllegalArgumentException.class,()->FoodScatterSaveEvidence.RouteRead.fromNbt(n));}
        var negative=source.toNbt();negative.putLong("generation",-1);assertThrows(IllegalArgumentException.class,()->FoodScatterSaveEvidence.RouteRead.fromNbt(negative));
        var fakeGlobal=read.toNbt();fakeGlobal.putUuid("session",UUID.randomUUID());assertThrows(IllegalArgumentException.class,()->FoodScatterSaveEvidence.ReadEvidence.fromNbt(fakeGlobal));
    }
    void materialDispositionSeparatesRetainedBarrelSavedLootAndActualLossIntent(){
        var retained=new F();retained.prepared();var keep=retained.reconcile(Set.of(1,271));assertEquals(FoodSourceScatterRecords.MaterialDisposition.RETAIN_SOURCE,keep.materialDisposition());assertEquals(Set.of(271),keep.cancelledPersistedLoot());
        var lost=new F();lost.prepared();var inventory=new TreeSet<>(lost.plan.ordinals());inventory.remove(271);var remove=FoodSourceScatterRecords.Reconcile.create(lost.plan,inventory,FoodSourceScatterRecords.SourceDisposition.REMOVE,lost.read(),lost.scatter().latestHash(),lost.next());assertEquals(FoodSourceScatterRecords.MaterialDisposition.DESTROY_SOURCE,remove.materialDisposition());assertEquals(Set.of(271),remove.cancelled());assertTrue(FoodSourceScatterPlan.same(remove.afterImage(),empty()));lost.put(FoodTransactionWal.Kind.SCATTER_RECONCILE,remove);
        // Forcing the decision changes authority only: no completion receipt
        // exists until later source native proof and the unique Seal are given.
        assertNull(lost.scatter().seal());lost.reject(FoodTransactionWal.Kind.SCATTER_CAPTURE,lost.sourceCapture());
        var saved=new F();saved.prepared();var removeSaved=FoodSourceScatterRecords.Reconcile.create(saved.plan,saved.plan.ordinals(),FoodSourceScatterRecords.SourceDisposition.REMOVE,saved.read(),saved.scatter().latestHash(),saved.next());assertEquals(FoodSourceScatterRecords.MaterialDisposition.RETAIN_PERSISTED_LOOT,removeSaved.materialDisposition());assertTrue(removeSaved.cancelled().isEmpty());
        var failedLoot=new F(false,false,true);assertEquals(FoodSourceScatterRecords.MaterialDisposition.DESTROY_SOURCE,FoodSourceScatterRecords.materialDisposition(failedLoot.plan,null));assertEquals(FoodSourceScatterRecords.MaterialDisposition.RETAIN_PERSISTED_LOOT,FoodSourceScatterRecords.materialDisposition(saved.plan,null));
    }
    void materialCompletionCannotChangeFixedDecisionOrSkipSourceProof(){
        var f=new F();f.prepared();var inventory=new TreeSet<>(f.plan.ordinals());inventory.remove(271);var decision=FoodSourceScatterRecords.Reconcile.create(f.plan,inventory,FoodSourceScatterRecords.SourceDisposition.REMOVE,f.read(),f.scatter().latestHash(),f.next());f.put(FoodTransactionWal.Kind.SCATTER_RECONCILE,decision);f.saved(inventory);
        // These are owner-verified evidence claims in replay tests, not real IO.
        var c=f.sourceCapture();var p=new FoodScatterSaveEvidence.PositiveCapture(f.witness,UUID.randomUUID(),c.capture(),1,2);var beforeManifest=new FoodSourceScatterRecords.Seal(f.plan.headHash(),f.op,FoodSourceScatterRecords.Outcome.RECONCILED,c.headHash(),f.index.scatterEvidenceRoot(f.scatter()),f.scatter().sourceReceipt(),p,f.fence(p),f.scatter().latestHash(),f.next(),decision.materialDisposition());f.reject(FoodTransactionWal.Kind.SCATTER_SEALED,beforeManifest);
        f.put(FoodTransactionWal.Kind.SCATTER_CAPTURE,c);var valid=f.seal();for(var wrong:List.of(FoodSourceScatterRecords.MaterialDisposition.RETAIN_SOURCE,FoodSourceScatterRecords.MaterialDisposition.RETAIN_PERSISTED_LOOT))f.reject(FoodTransactionWal.Kind.SCATTER_SEALED,new FoodSourceScatterRecords.Seal(valid.planHash(),valid.operationId(),valid.outcome(),valid.sourceCaptureHash(),valid.childEvidenceRoot(),valid.sourceReceipt(),valid.sourceProof(),valid.sourceFence(),valid.parentHash(),valid.requiredWalSequence(),wrong));
        f.put(FoodTransactionWal.Kind.SCATTER_SEALED,valid);assertEquals(FoodSourceScatterRecords.MaterialDisposition.DESTROY_SOURCE,f.scatter().seal().materialDisposition());var original=f.scatter().seal().encode();f.open();assertArrayEquals(original,f.scatter().seal().encode());var replay=FoodTransactionJournalIndex.replay(new FoodTransactionWal.Loaded(f.journal,f.frames),lookup);assertEquals(decision.headHash(),replay.scatter(f.op).reconcile().headHash());assertEquals(decision.materialDisposition(),replay.scatter(f.op).seal().materialDisposition());
        var saved=new F();saved.prepared();var r=FoodSourceScatterRecords.Reconcile.create(saved.plan,saved.plan.ordinals(),FoodSourceScatterRecords.SourceDisposition.REMOVE,saved.read(),saved.scatter().latestHash(),saved.next());saved.put(FoodTransactionWal.Kind.SCATTER_RECONCILE,r);saved.saved(saved.plan.ordinals());saved.put(FoodTransactionWal.Kind.SCATTER_CAPTURE,saved.sourceCapture());var completion=saved.seal();saved.reject(FoodTransactionWal.Kind.SCATTER_SEALED,new FoodSourceScatterRecords.Seal(completion.planHash(),completion.operationId(),completion.outcome(),completion.sourceCaptureHash(),completion.childEvidenceRoot(),completion.sourceReceipt(),completion.sourceProof(),completion.sourceFence(),completion.parentHash(),completion.requiredWalSequence(),FoodSourceScatterRecords.MaterialDisposition.DESTROY_SOURCE));saved.put(FoodTransactionWal.Kind.SCATTER_SEALED,completion);
    }
    void materialDispositionCodecIsMandatoryTypedAndHashBound(){
        var f=new F();f.prepared();var r=f.reconcile(Set.of(1));assertEquals(r.materialDisposition(),FoodSourceScatterRecords.Reconcile.decode(r.encode()).materialDisposition());
        for(int mutation=0;mutation<3;mutation++){var raw=r.toNbt();if(mutation==0)raw.remove("materialDisposition");else if(mutation==1)raw.putInt("materialDisposition",1);else raw.putString("materialDisposition","RETAIN_PERSISTED_LOOT");assertThrows(IllegalArgumentException.class,()->FoodSourceScatterRecords.Reconcile.decode(FoodInventoryImage.canonicalBytes(raw,FoodTransactionWal.MAX_PAYLOAD_BYTES)));}
        f.normalSeal();var seal=f.scatter().seal();assertEquals(seal.materialDisposition(),FoodSourceScatterRecords.Seal.decode(seal.encode()).materialDisposition());var wrong=new FoodSourceScatterRecords.Seal(seal.planHash(),seal.operationId(),seal.outcome(),seal.sourceCaptureHash(),seal.childEvidenceRoot(),seal.sourceReceipt(),seal.sourceProof(),seal.sourceFence(),seal.parentHash(),seal.requiredWalSequence(),FoodSourceScatterRecords.MaterialDisposition.DESTROY_SOURCE);assertNotEquals(seal.headHash(),wrong.headHash());
        for(int mutation=0;mutation<3;mutation++){var raw=seal.toNbt();if(mutation==0)raw.remove("materialDisposition");else if(mutation==1)raw.putInt("materialDisposition",1);else raw.putString("materialDisposition","UNKNOWN_LOSS");assertThrows(IllegalArgumentException.class,()->FoodSourceScatterRecords.Seal.decode(FoodInventoryImage.canonicalBytes(raw,FoodTransactionWal.MAX_PAYLOAD_BYTES)));}
    }
    void knownScatterRouteMustReadNativeStorageBeforeAndAfterSeal(){
        var f=new F();f.prepared();var replay=FoodTransactionJournalIndex.replay(new FoodTransactionWal.Loaded(f.journal,f.frames),lookup);var pending=java.util.concurrent.CompletableFuture.completedFuture(replay);assertFalse(FoodResidentRouteLoadBridge.mayUseEmptyCache(pending,f.childRoute));var unrelated=new FoodEndpointSaveWitness.Route(f.childRoute.dimension(),"entities",7,9);assertTrue(FoodResidentRouteLoadBridge.mayUseEmptyCache(pending,unrelated));
        f.normalSeal();var sealed=java.util.concurrent.CompletableFuture.completedFuture(FoodTransactionJournalIndex.replay(new FoodTransactionWal.Loaded(f.journal,f.frames),lookup));assertFalse(FoodResidentRouteLoadBridge.mayUseEmptyCache(sealed,f.childRoute));assertTrue(FoodResidentRouteLoadBridge.mayUseEmptyCache(sealed,unrelated));
    }
}
