package dev.zyzy.jev.city.durability;

import java.util.*;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.item.Items;
import net.minecraft.registry.BuiltinRegistries;
import net.minecraft.registry.RegistryWrapper;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FoodActiveResidentDeathIndexTest {
    private void run(String method) throws Throwable { MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodActiveResidentDeathIndexTestChecks", method); }
    @Test void initialPreparedDeathHasOneParentTerminalAndNoNewRouteOrTransfer() throws Throwable { run("initialPreparedDeathHasOneParentTerminalAndNoNewRouteOrTransfer"); }
    @Test void committedSourceOnlyDeathReturnsExactlyTheParentCargoWithDistinctReceipt() throws Throwable { run("committedSourceOnlyDeathReturnsExactlyTheParentCargoWithDistinctReceipt"); }
    @Test void appliedOldTargetBeforeAndSingleEndpointOldSourceCannotRefundOrReanimate() throws Throwable { run("appliedOldTargetBeforeAndSingleEndpointOldSourceCannotRefundOrReanimate"); }
    @Test void alreadyForcedSealedParentCanHandOffBeforeItsOwnerAckWithoutRouteHead() throws Throwable { run("alreadyForcedSealedParentCanHandOffBeforeItsOwnerAckWithoutRouteHead"); }
    @Test void parentStageChangedBeforeDeathForceRequiresRecaptureInsteadOfDowngrade() throws Throwable { run("parentStageChangedBeforeDeathForceRequiresRecaptureInsteadOfDowngrade"); }
    @Test void deathIntentRejectsWrongParentWatermarkOperationReuseAndDuplicateIntent() throws Throwable { run("deathIntentRejectsWrongParentWatermarkOperationReuseAndDuplicateIntent"); }
    @Test void sourceProofRequiresExactFullImageBirthRouteAndDirectHistory() throws Throwable { run("sourceProofRequiresExactFullImageBirthRouteAndDirectHistory"); }
    @Test void sealCannotOmitSourceOrUseNonlatestSourceAndAbsenceClaims() throws Throwable { run("sealCannotOmitSourceOrUseNonlatestSourceAndAbsenceClaims"); }
    @Test void sealRequiresSameWitnessAndAdmissionSessionsWithoutConflatingNamespaces() throws Throwable { run("sealRequiresSameWitnessAndAdmissionSessionsWithoutConflatingNamespaces"); }
    @Test void newOwnerCannotSealUsingOldAbsenceOrOldSourceProof() throws Throwable { run("newOwnerCannotSealUsingOldAbsenceOrOldSourceProof"); }
    @Test void duplicateTerminalAndOriginalApplyAfterTakeoverRejectWithoutStateChange() throws Throwable { run("duplicateTerminalAndOriginalApplyAfterTakeoverRejectWithoutStateChange"); }
    @Test void repeatedOwnerOpensOnlyAddFreshProofsAndNeverCompensateOrSealTwice() throws Throwable { run("repeatedOwnerOpensOnlyAddFreshProofsAndNeverCompensateOrSealTwice"); }
    @Test void deadUnboundUuidCannotReceiveBirthAnchorPrepareOrRouteAuthority() throws Throwable { run("deadUnboundUuidCannotReceiveBirthAnchorPrepareOrRouteAuthority"); }
    @Test void sourceGateCutCoversActualCaptureRatherThanWorkerSubmissionSequence() throws Throwable { run("sourceGateCutCoversActualCaptureRatherThanWorkerSubmissionSequence"); }
    @Test void pendingSettlementRejectsNativeSourceConsumptionBeforeFinalFulfilment() throws Throwable { run("pendingSettlementRejectsNativeSourceConsumptionBeforeFinalFulfilment"); }
    @Test void sealedSourceReproofRecordsActualLaterConsumptionAndDepositsWithoutRestoringOldImage() throws Throwable { run("sealedSourceReproofRecordsActualLaterConsumptionAndDepositsWithoutRestoringOldImage"); }
    @Test void newBaselineAndNewParentRemainAuthoritativeWhileOldDeathOnlyReprovesItsTarget() throws Throwable { run("newBaselineAndNewParentRemainAuthoritativeWhileOldDeathOnlyReprovesItsTarget"); }
}

class FoodActiveResidentDeathIndexTestChecks {
    private static RegistryWrapper.WrapperLookup lookup;
    static void initializeRegistries() { SharedConstants.createGameVersion(); Bootstrap.initialize(); lookup = BuiltinRegistries.createWrapperLookup(); }
    private final UUID witness=UUID.randomUUID(), admission=UUID.randomUUID();
    private FoodActiveResidentDeathTestFixture prepared() {
        var f=new FoodActiveResidentDeathTestFixture(lookup,1);f.prepareDeath(f.sourceBefore,f.sourceBeforeImage,f.targetBefore,f.targetBeforeImage);return f;
    }
    private void complete(FoodActiveResidentDeathTestFixture f) {
        f.recordSource(f.sourceSaved(witness,admission,7));f.recordAbsence(f.absence(8));f.recordSeal(f.seal(witness,admission));
    }
    private FoodActiveResidentDeathSourceSaved copySource(FoodActiveResidentDeathSourceSaved s,String parent,long sequence) {
        return new FoodActiveResidentDeathSourceSaved(s.planHash(),s.operationId(),s.sourceReceipt(),s.currentImage(),s.positive(),s.fence(),s.gateCaptureCut(),s.nativeChunk(),parent,sequence,s.captureSequence());
    }
    private FoodResidentDeathSeal copySeal(FoodResidentDeathSeal s,String absence,String source,long cut) {
        return new FoodResidentDeathSeal(s.planHash(),s.operationId(),absence,s.negative(),s.fence(),s.requiredWalSequence(),cut,source);
    }
    private FoodInventoryImage laterSourceImage(FoodActiveResidentDeathTestFixture f) {
        var slots=f.death.activeParent().sourceFinalImage().decodeStacks(lookup);
        slots.set(3,slots.get(3).copyWithCount(2));slots.set(21,new net.minecraft.item.ItemStack(Items.OAK_PLANKS,3));
        return FoodInventoryImage.fromStacks(slots,lookup);
    }
    private FoodActiveResidentDeathSourceSaved actualSource(FoodActiveResidentDeathTestFixture f,FoodEndpointReceipt receipt,FoodInventoryImage image,long capture) {
        var latest=f.index.death(f.targetId.endpointId()).latestSourceSaved();var raw=f.canonical(f.sourceChunk(receipt,image));
        return new FoodActiveResidentDeathSourceSaved(f.death.headHash(),f.death.operationId(),receipt,image,f.positive(f.sourceRoute,raw,witness),
                new FoodDeathSaveEvidence.FenceProof(admission,UUID.randomUUID(),f.sourceRoute,3,0),capture,raw,latest==null?f.death.headHash():latest.headHash(),f.nextSequence(),capture);
    }
    void initialPreparedDeathHasOneParentTerminalAndNoNewRouteOrTransfer() {
        var f=prepared();var plan=f.death;var source=f.death.activeParent();
        assertEquals(FoodTransactionJournalIndex.Stage.TERMINATING,f.index.transaction(f.parent.transactionId()).stage());
        assertEquals(1,f.index.activeCount());assertEquals(f.parent.transactionId(),f.index.endpoint(f.sourceId.endpointId()).activeTransaction());
        assertEquals(source.sourceFinalReceipt(),f.index.endpoint(f.sourceId.endpointId()).receipt());
        assertNull(f.index.routeHead(f.targetId.endpointId()));complete(f);
        assertEquals(FoodTransactionJournalIndex.Stage.TERMINATED,f.index.transaction(f.parent.transactionId()).stage());
        assertEquals(0,f.index.activeCount());assertNull(f.index.endpoint(f.sourceId.endpointId()).activeTransaction());
        assertEquals(1,f.index.transactions().size());assertEquals(2,f.index.births().size());assertEquals(7,f.count(f.index.endpoint(f.sourceId.endpointId()).image(),Items.CARROT));
        assertEquals(1,f.count(plan.currentImage(),Items.CARROT));assertEquals(4,f.count(plan.currentImage(),Items.WHEAT_SEEDS));
        var replay=f.replay();assertEquals(f.index.headHash(),replay.headHash());assertArrayEquals(plan.encode(),replay.death(f.targetId.endpointId()).plan().encode());
        assertArrayEquals(f.parent.encode(),replay.transaction(f.parent.transactionId()).record().encode());assertNull(replay.routeHead(f.targetId.endpointId()));
        assertThrows(UnsupportedOperationException.class,()->replay.death(f.targetId.endpointId()).sources().clear());
    }
    void committedSourceOnlyDeathReturnsExactlyTheParentCargoWithDistinctReceipt() {
        var f=new FoodActiveResidentDeathTestFixture(lookup,1);f.commit();var oldTransition=f.committed;
        f.prepareDeath(f.committed.source(),f.parent.sourceAfterImage(),f.targetBefore,f.targetBeforeImage);complete(f);
        var c=f.death.activeParent();assertEquals(FoodActiveResidentDeathContext.Outcome.RETURN_UNDELIVERED,c.outcome());
        assertTrue(c.sourceFinalReceipt().isSuccessorOf(oldTransition.source()));assertEquals(FoodEndpointReceipt.Phase.CANCELLED,c.sourceFinalReceipt().phase());
        assertArrayEquals(f.sourceBeforeImage.bytes(),c.sourceFinalImage().bytes());assertNotEquals(f.sourceBefore,c.sourceFinalReceipt());
        assertEquals(oldTransition,f.index.transaction(f.parent.transactionId()).committed());
        assertEquals(oldTransition.source(),f.index.knownHeads().get(oldTransition.source().headHash()).receipt());
        assertEquals(7,f.count(c.sourceFinalImage(),Items.CARROT));assertArrayEquals(f.targetBeforeImage.bytes(),f.death.currentImage().bytes());
    }
    void appliedOldTargetBeforeAndSingleEndpointOldSourceCannotRefundOrReanimate() {
        for(int mode=0;mode<3;mode++) {
            var f=new FoodActiveResidentDeathTestFixture(lookup,1);f.applied();
            boolean oldSource=mode!=0,targetAfter=mode==2;
            f.prepareDeath(oldSource?f.sourceBefore:f.committed.source(),oldSource?f.sourceBeforeImage:f.parent.sourceAfterImage(),targetAfter?f.committed.target():f.targetBefore,targetAfter?f.parent.targetAfterImage():f.targetBeforeImage);
            complete(f);var c=f.death.activeParent();assertEquals(FoodActiveResidentDeathContext.Outcome.DESTROY_DELIVERED,c.outcome());
            assertEquals(targetAfter?0:2,c.unreplayedDestroyedQuantity());assertEquals(5,f.count(c.sourceFinalImage(),Items.CARROT));
            assertEquals(8,5+f.count(f.death.currentImage(),Items.CARROT)+c.unreplayedDestroyedQuantity());
            assertArrayEquals((targetAfter?f.parent.targetAfterImage():f.targetBeforeImage).bytes(),f.index.endpoint(f.targetId.endpointId()).image().bytes());
            assertEquals(f.committed,f.replay().transaction(f.parent.transactionId()).committed());
        }
    }
    void alreadyForcedSealedParentCanHandOffBeforeItsOwnerAckWithoutRouteHead() {
        var f=new FoodActiveResidentDeathTestFixture(lookup,1);f.applied();f.append(FoodTransactionWal.Kind.SEALED,f.parent.transactionId(),null,f.committed.encode());
        long originalSeal=f.index.transaction(f.parent.transactionId()).sealedSequence();assertNull(f.index.routeHead(f.targetId.endpointId()));
        f.prepareDeath(f.committed.source(),f.parent.sourceAfterImage(),f.committed.target(),f.parent.targetAfterImage());complete(f);
        assertEquals(FoodActiveResidentDeathContext.Outcome.DESTROY_DELIVERED,f.death.activeParent().outcome());assertEquals(0,f.death.activeParent().unreplayedDestroyedQuantity());
        assertEquals(originalSeal,f.index.transaction(f.parent.transactionId()).sealedSequence());assertEquals(FoodTransactionJournalIndex.Stage.TERMINATED,f.replay().transaction(f.parent.transactionId()).stage());
        assertEquals(1,f.frames.stream().filter(x->x.event().kind()==FoodTransactionWal.Kind.SEALED).count());
    }
    void parentStageChangedBeforeDeathForceRequiresRecaptureInsteadOfDowngrade() {
        var f=new FoodActiveResidentDeathTestFixture(lookup,1);var obsolete=f.plan(f.sourceBefore,f.sourceBeforeImage,f.targetBefore,f.targetBeforeImage);f.commit();
        f.reject(FoodTransactionWal.Kind.RESIDENT_DEATH_PREPARED,obsolete.operationId(),f.parent.transactionId(),obsolete.encode());
        f.prepareDeath(f.sourceBefore,f.sourceBeforeImage,f.targetBefore,f.targetBeforeImage);assertEquals(FoodTransactionJournalIndex.Stage.COMMITTED,f.death.activeParent().parentStage());complete(f);
        assertEquals(FoodActiveResidentDeathContext.Outcome.CANCEL_UNDELIVERED,f.death.activeParent().outcome());
    }
    void deathIntentRejectsWrongParentWatermarkOperationReuseAndDuplicateIntent() {
        var f=new FoodActiveResidentDeathTestFixture(lookup,1);var p=f.plan(f.sourceBefore,f.sourceBeforeImage,f.targetBefore,f.targetBeforeImage);
        f.reject(FoodTransactionWal.Kind.RESIDENT_DEATH_PREPARED,p.operationId(),null,p.encode());f.reject(FoodTransactionWal.Kind.RESIDENT_DEATH_PREPARED,p.operationId(),UUID.randomUUID(),p.encode());
        f.reject(FoodTransactionWal.Kind.RESIDENT_DEATH_PREPARED,f.frames.getFirst().event().transactionId(),f.parent.transactionId(),p.encode());
        f.death=p;f.append(FoodTransactionWal.Kind.RESIDENT_DEATH_PREPARED,p.operationId(),f.parent.transactionId(),p.encode());
        f.reject(FoodTransactionWal.Kind.RESIDENT_DEATH_PREPARED,p.operationId(),f.parent.transactionId(),p.encode());
        assertEquals(1,f.index.deaths().size());
    }
    void sourceProofRequiresExactFullImageBirthRouteAndDirectHistory() {
        var f=prepared();var good=f.sourceSaved(witness,admission,7);var c=f.death.activeParent();
        f.reject(FoodTransactionWal.Kind.RESIDENT_DEATH_SOURCE_SAVED,good.operationId(),UUID.randomUUID(),good.encode());
        var badParent=copySource(good,"d".repeat(64),f.nextSequence());f.reject(FoodTransactionWal.Kind.RESIDENT_DEATH_SOURCE_SAVED,good.operationId(),f.parent.transactionId(),badParent.encode());
        var future=copySource(good,good.parentHash(),f.nextSequence()+1);f.reject(FoodTransactionWal.Kind.RESIDENT_DEATH_SOURCE_SAVED,good.operationId(),f.parent.transactionId(),future.encode());
        var nativeWrong=f.sourceChunk(c.sourceFinalReceipt(),c.sourceFinalImage());nativeWrong.getList("block_entities",10).getCompound(0).put(FoodEndpointBirth.TAG,FoodEndpointBirth.create(f.journal,f.sourceId,UUID.randomUUID(),2).toNbt());byte[] raw=f.canonical(nativeWrong);
        var badBirth=new FoodActiveResidentDeathSourceSaved(good.planHash(),good.operationId(),good.sourceReceipt(),good.currentImage(),f.positive(f.sourceRoute,raw,witness),good.fence(),7,raw,good.parentHash(),f.nextSequence(),7);
        f.reject(FoodTransactionWal.Kind.RESIDENT_DEATH_SOURCE_SAVED,good.operationId(),f.parent.transactionId(),badBirth.encode());
        f.recordSource(good);var chain=f.sourceSaved(witness,admission,8);f.recordSource(chain);assertEquals(2,f.index.death(f.targetId.endpointId()).sources().size());
        var skipped=copySource(f.sourceSaved(witness,admission,9),f.death.headHash(),f.nextSequence());f.reject(FoodTransactionWal.Kind.RESIDENT_DEATH_SOURCE_SAVED,good.operationId(),f.parent.transactionId(),skipped.encode());
    }
    void sealCannotOmitSourceOrUseNonlatestSourceAndAbsenceClaims() {
        var f=prepared();f.recordAbsence(f.absence(8));var missing=f.seal(witness,admission);f.reject(FoodTransactionWal.Kind.RESIDENT_DEATH_SEALED,missing.operationId(),f.parent.transactionId(),missing.encode());
        var firstSource=f.sourceSaved(witness,admission,7);f.recordSource(firstSource);f.recordSource(f.sourceSaved(witness,admission,9));var firstAbsence=f.index.death(f.targetId.endpointId()).latestAbsence();f.recordAbsence(f.absence(10));
        var good=f.seal(witness,admission);var oldSource=copySeal(good,good.absenceHash(),firstSource.headHash(),10);f.reject(FoodTransactionWal.Kind.RESIDENT_DEATH_SEALED,good.operationId(),f.parent.transactionId(),oldSource.encode());
        var oldAbsence=copySeal(good,firstAbsence.headHash(),good.sourceSavedHash(),10);f.reject(FoodTransactionWal.Kind.RESIDENT_DEATH_SEALED,good.operationId(),f.parent.transactionId(),oldAbsence.encode());
        var tooSmall=copySeal(good,good.absenceHash(),good.sourceSavedHash(),9);f.reject(FoodTransactionWal.Kind.RESIDENT_DEATH_SEALED,good.operationId(),f.parent.transactionId(),tooSmall.encode());f.recordSeal(good);
    }
    void sealRequiresSameWitnessAndAdmissionSessionsWithoutConflatingNamespaces() {
        var f=prepared();f.recordSource(f.sourceSaved(witness,admission,7));f.recordAbsence(f.absence(8));
        var wrongWitness=f.seal(UUID.randomUUID(),admission);f.reject(FoodTransactionWal.Kind.RESIDENT_DEATH_SEALED,wrongWitness.operationId(),f.parent.transactionId(),wrongWitness.encode());
        var wrongAdmission=f.seal(witness,UUID.randomUUID());f.reject(FoodTransactionWal.Kind.RESIDENT_DEATH_SEALED,wrongAdmission.operationId(),f.parent.transactionId(),wrongAdmission.encode());
        assertNotEquals(witness,admission);f.recordSeal(f.seal(witness,admission));
    }
    void newOwnerCannotSealUsingOldAbsenceOrOldSourceProof() {
        var f=prepared();f.recordSource(f.sourceSaved(witness,admission,7));f.recordAbsence(f.absence(8));
        f.append(FoodTransactionWal.Kind.OWNER_OPEN,UUID.randomUUID(),null,FoodTransactionJournalIndex.birthOwnerPayload());
        var oldBoth=f.seal(witness,admission);f.reject(FoodTransactionWal.Kind.RESIDENT_DEATH_SEALED,oldBoth.operationId(),f.parent.transactionId(),oldBoth.encode());
        f.recordSource(f.sourceSaved(witness,admission,1));var oldAbsence=f.seal(witness,admission);f.reject(FoodTransactionWal.Kind.RESIDENT_DEATH_SEALED,oldAbsence.operationId(),f.parent.transactionId(),oldAbsence.encode());
        f.recordAbsence(f.absence(2));f.recordSeal(f.seal(witness,admission));
        var other=prepared();other.recordSource(other.sourceSaved(witness,admission,7));other.recordAbsence(other.absence(8));other.append(FoodTransactionWal.Kind.OWNER_OPEN,UUID.randomUUID(),null,FoodTransactionJournalIndex.birthOwnerPayload());other.recordAbsence(other.absence(1));var oldSource=other.seal(witness,admission);other.reject(FoodTransactionWal.Kind.RESIDENT_DEATH_SEALED,oldSource.operationId(),other.parent.transactionId(),oldSource.encode());
    }
    void duplicateTerminalAndOriginalApplyAfterTakeoverRejectWithoutStateChange() {
        var f=new FoodActiveResidentDeathTestFixture(lookup,1);f.commit();f.prepareDeath(f.committed.source(),f.parent.sourceAfterImage(),f.targetBefore,f.targetBeforeImage);
        f.reject(FoodTransactionWal.Kind.APPLIED,f.parent.transactionId(),null,f.committed.encode());f.reject(FoodTransactionWal.Kind.SEALED,f.parent.transactionId(),null,f.committed.encode());
        complete(f);var duplicate=f.seal(witness,admission);f.reject(FoodTransactionWal.Kind.RESIDENT_DEATH_SEALED,duplicate.operationId(),f.parent.transactionId(),duplicate.encode());
        f.reject(FoodTransactionWal.Kind.APPLIED,f.parent.transactionId(),null,f.committed.encode());
        assertEquals(1,f.frames.stream().filter(x->x.event().kind()==FoodTransactionWal.Kind.RESIDENT_DEATH_SEALED).count());
    }
    void repeatedOwnerOpensOnlyAddFreshProofsAndNeverCompensateOrSealTwice() {
        var f=new FoodActiveResidentDeathTestFixture(lookup,1);f.commit();f.prepareDeath(f.committed.source(),f.parent.sourceAfterImage(),f.targetBefore,f.targetBeforeImage);complete(f);
        var originalSeal=f.index.death(f.targetId.endpointId()).seal();var source=f.index.endpoint(f.sourceId.endpointId());var target=f.index.endpoint(f.targetId.endpointId());
        for(int i=0;i<2;i++) {f.append(FoodTransactionWal.Kind.OWNER_OPEN,UUID.randomUUID(),null,FoodTransactionJournalIndex.birthOwnerPayload());f.recordSource(f.sourceSaved(UUID.randomUUID(),UUID.randomUUID(),1));f.recordAbsence(f.absence(2));assertEquals(originalSeal,f.index.death(f.targetId.endpointId()).seal());assertEquals(source,f.index.endpoint(f.sourceId.endpointId()));assertEquals(target,f.index.endpoint(f.targetId.endpointId()));assertEquals(FoodTransactionJournalIndex.Stage.TERMINATED,f.index.transaction(f.parent.transactionId()).stage());}
        assertEquals(3,f.index.death(f.targetId.endpointId()).sources().size());assertEquals(3,f.index.death(f.targetId.endpointId()).absences().size());assertEquals(1,f.frames.stream().filter(x->x.event().kind()==FoodTransactionWal.Kind.RESIDENT_DEATH_SEALED).count());assertEquals(f.index.headHash(),f.replay().headHash());
    }
    void deadUnboundUuidCannotReceiveBirthAnchorPrepareOrRouteAuthority() {
        var f=prepared();var old=f.targetId;var id=new FoodEndpointReceipt.Identity(old.kind(),old.cityId(),old.dimension(),old.endpointId(),UUID.randomUUID(),old.x(),old.y(),old.z());var born=FoodEndpointBirth.create(f.journal,id,UUID.randomUUID(),f.nextSequence());
        f.reject(FoodTransactionWal.Kind.BIRTH,born.operationId(),null,new FoodEndpointBirthRecord(born,f.targetBeforeImage).encode());
        var anchor=FoodEndpointReceipt.create(f.journal,old,0,UUID.randomUUID(),null,FoodEndpointReceipt.Phase.ANCHOR,FoodEndpointReceipt.ZERO_HASH,f.targetBeforeImage.digest(),f.nextSequence());f.reject(FoodTransactionWal.Kind.ANCHOR,anchor.operationId(),null,new FoodEndpointAnchorRecord(anchor,f.targetBeforeImage,f.targetBirth).encode());
        f.reject(FoodTransactionWal.Kind.PREPARE,f.parent.transactionId(),null,f.parent.encode());assertNull(f.index.routeHead(old.endpointId()));
    }
    void sourceGateCutCoversActualCaptureRatherThanWorkerSubmissionSequence() {
        var f=prepared();var good=f.sourceSaved(witness,admission,70);
        assertEquals(0,good.fence().submissionSequence());assertEquals(70,good.captureSequence());
        assertThrows(IllegalArgumentException.class,()->new FoodActiveResidentDeathSourceSaved(good.planHash(),good.operationId(),good.sourceReceipt(),good.currentImage(),good.positive(),good.fence(),69,good.nativeChunk(),good.parentHash(),good.requiredWalSequence(),70));
        f.recordSource(good);f.recordAbsence(f.absence(71));f.recordSeal(f.seal(witness,admission));assertEquals(FoodTransactionJournalIndex.Stage.TERMINATED,f.index.transaction(f.parent.transactionId()).stage());
    }
    void pendingSettlementRejectsNativeSourceConsumptionBeforeFinalFulfilment() {
        var f=prepared();var changed=laterSourceImage(f);var receipt=f.death.activeParent().sourceFinalReceipt();
        var claim=actualSource(f,receipt,changed,7);
        assertArrayEquals(claim.encode(),FoodActiveResidentDeathSourceSaved.decode(claim.encode(),lookup).encode(),"Codec captures bytes; pending index decides settlement legitimacy");
        f.reject(FoodTransactionWal.Kind.RESIDENT_DEATH_SOURCE_SAVED,claim.operationId(),f.parent.transactionId(),claim.encode());
        assertEquals(FoodTransactionJournalIndex.SnapshotMatch.CONFLICT,f.index.validateHistoricalSnapshot(receipt,changed));
        assertArrayEquals(f.death.activeParent().sourceFinalImage().bytes(),f.index.endpoint(f.sourceId.endpointId()).image().bytes());
        complete(f);
    }
    void sealedSourceReproofRecordsActualLaterConsumptionAndDepositsWithoutRestoringOldImage() {
        var f=new FoodActiveResidentDeathTestFixture(lookup,1);f.commit();f.prepareDeath(f.committed.source(),f.parent.sourceAfterImage(),f.targetBefore,f.targetBeforeImage);complete(f);
        var originalSeal=f.index.death(f.targetId.endpointId()).seal();var originalEndpoint=f.index.endpoint(f.sourceId.endpointId());var later=laterSourceImage(f);
        var receipt=f.death.activeParent().sourceFinalReceipt();assertNotEquals(receipt.imageHash(),later.digest());
        assertEquals(FoodTransactionJournalIndex.SnapshotMatch.HISTORICAL_SEALED,f.index.validateHistoricalSnapshot(receipt,later));
        assertEquals(FoodTransactionJournalIndex.SnapshotMatch.CONFLICT,f.index.validateHistoricalSnapshot(f.sourceBefore,f.sourceBeforeImage));
        assertEquals(FoodTransactionJournalIndex.SnapshotMatch.CONFLICT,f.index.validateHistoricalSnapshot(f.committed.source(),f.parent.sourceAfterImage()));
        var current=actualSource(f,receipt,later,9);f.recordSource(current);f.recordAbsence(f.absence(10));
        assertArrayEquals(later.bytes(),f.index.death(f.targetId.endpointId()).latestSourceSaved().currentImage().bytes());
        assertEquals(originalEndpoint,f.index.endpoint(f.sourceId.endpointId()),"Reproof records actual bytes without reinstalling historical settlement inventory");
        assertEquals(originalSeal,f.index.death(f.targetId.endpointId()).seal());assertEquals(2,f.count(current.currentImage(),Items.CARROT));assertEquals(3,f.count(current.currentImage(),Items.OAK_PLANKS));
        assertEquals(f.index.headHash(),f.replay().headHash());
    }
    void newBaselineAndNewParentRemainAuthoritativeWhileOldDeathOnlyReprovesItsTarget() {
        var f=new FoodActiveResidentDeathTestFixture(lookup,1);f.commit();f.prepareDeath(f.committed.source(),f.parent.sourceAfterImage(),f.targetBefore,f.targetBeforeImage);complete(f);
        var terminal=f.index.death(f.targetId.endpointId()).seal();var changed=laterSourceImage(f);var finalReceipt=f.death.activeParent().sourceFinalReceipt();
        var op=UUID.randomUUID();var baseline=FoodEndpointReceipt.create(f.journal,f.sourceId,finalReceipt.revision()+1,op,op,FoodEndpointReceipt.Phase.BASELINE,finalReceipt.headHash(),changed.digest(),f.nextSequence());
        f.append(FoodTransactionWal.Kind.ANCHOR,op,null,new FoodEndpointAnchorRecord(baseline,changed,f.sourceBirth).encode());
        assertEquals(FoodTransactionJournalIndex.SnapshotMatch.EXACT_BEFORE,f.index.validateHistoricalSnapshot(baseline,changed));
        assertEquals(FoodTransactionJournalIndex.SnapshotMatch.CONFLICT,f.index.validateHistoricalSnapshot(f.sourceBefore,f.sourceBeforeImage));
        assertEquals(FoodTransactionJournalIndex.SnapshotMatch.CONFLICT,f.index.validateHistoricalSnapshot(f.committed.source(),f.parent.sourceAfterImage()));
        f.recordSource(actualSource(f,baseline,changed,9));
        var id=new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.RESIDENT,f.city,"minecraft:overworld",UUID.randomUUID(),UUID.randomUUID(),4,-60,1);
        var newTarget=new net.minecraft.inventory.SimpleInventory(8);newTarget.setStack(7,new net.minecraft.item.ItemStack(Items.WHEAT_SEEDS,4));var newImage=FoodInventoryImage.capture(newTarget,lookup);
        var born=FoodEndpointBirth.create(f.journal,id,UUID.randomUUID(),f.nextSequence());f.append(FoodTransactionWal.Kind.BIRTH,born.operationId(),null,new FoodEndpointBirthRecord(born,newImage).encode());
        var anchor=f.anchor(id,newImage);f.append(FoodTransactionWal.Kind.ANCHOR,anchor.operationId(),null,new FoodEndpointAnchorRecord(anchor,newImage,born).encode());
        var actualSource=new net.minecraft.inventory.SimpleInventory(27);changed.restoreExact(actualSource,lookup);
        var next=FoodPickupRecord.plan(f.journal,UUID.randomUUID(),UUID.randomUUID(),baseline,anchor,actualSource,newTarget,1,"jev-test",32,lookup).orElseThrow();f.append(FoodTransactionWal.Kind.PREPARE,next.transactionId(),null,next.encode());
        var endpoint=f.index.endpoint(f.sourceId.endpointId());assertEquals(next.transactionId(),endpoint.activeTransaction());
        assertEquals(FoodTransactionJournalIndex.SnapshotMatch.EXACT_BEFORE,f.index.validateHistoricalSnapshot(baseline,changed));
        var claim=actualSource(f,baseline,changed,10);f.reject(FoodTransactionWal.Kind.RESIDENT_DEATH_SOURCE_SAVED,f.death.operationId(),f.parent.transactionId(),claim.encode());
        f.recordAbsence(f.absence(11));assertEquals(endpoint,f.index.endpoint(f.sourceId.endpointId()));assertEquals(terminal,f.index.death(f.targetId.endpointId()).seal());
        var transition=FoodTransactionJournalIndex.Transition.applied(next,f.nextSequence());f.append(FoodTransactionWal.Kind.COMMIT,next.transactionId(),null,transition.encode());
        assertEquals(FoodTransactionJournalIndex.SnapshotMatch.EXACT_BEFORE,f.index.validateHistoricalSnapshot(transition.source(),next.sourceAfterImage()));
        assertEquals(FoodTransactionJournalIndex.SnapshotMatch.CONFLICT,f.index.validateHistoricalSnapshot(f.committed.source(),f.parent.sourceAfterImage()));
        assertEquals(FoodTransactionJournalIndex.Stage.COMMITTED,f.index.transaction(next.transactionId()).stage());assertEquals(FoodTransactionJournalIndex.Stage.TERMINATED,f.index.transaction(f.parent.transactionId()).stage());
    }
}
