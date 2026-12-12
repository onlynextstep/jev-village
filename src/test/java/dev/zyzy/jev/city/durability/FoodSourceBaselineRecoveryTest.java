package dev.zyzy.jev.city.durability;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.BuiltinRegistries;
import net.minecraft.registry.RegistryWrapper;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FoodSourceBaselineRecoveryTest {
    private void run(String name) throws Throwable { MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodSourceBaselineRecoveryTestChecks", name); }
    @Test void ownerAbortCallbacksAndOutwardFutureCompletionsHoldNeitherMonitor() throws Throwable { run("ownerAbortCallbacksAndOutwardFutureCompletionsHoldNeitherMonitor"); }
    @Test void removedFinishedScopeQueuedPermitReceivesGlobalOwnerAbort() throws Throwable { run("removedFinishedScopeQueuedPermitReceivesGlobalOwnerAbort"); }
    @Test void ownerFailedBeforeOldViewAuthorizeNeverQueuesValidator() throws Throwable { run("ownerFailedBeforeOldViewAuthorizeNeverQueuesValidator"); }
    @Test void validatorEnteredGlobalOwnerAbortRejectsReturnedPermit() throws Throwable { run("validatorEnteredGlobalOwnerAbortRejectsReturnedPermit"); }
    @Test void finishedScopeNormalOwnerLifetimeAllowsNewPermitAndReleasesTicket() throws Throwable { run("finishedScopeNormalOwnerLifetimeAllowsNewPermitAndReleasesTicket"); }
    @Test void committedPermitBeforeOwnerFailureIsNotRevoked() throws Throwable { run("committedPermitBeforeOwnerFailureIsNotRevoked"); }
    @Test void localScopeRejectAndAbortReleaseGlobalTicketsWithoutFaultingSibling() throws Throwable { run("localScopeRejectAndAbortReleaseGlobalTicketsWithoutFaultingSibling"); }
    @Test void moreThanGlobalCapacityIdleScopesDoNotReserveOwnerTickets() throws Throwable { run("moreThanGlobalCapacityIdleScopesDoNotReserveOwnerTickets"); }
    @Test void crossScope256QueuedCapturesReject257thAndAbortAllImmediately() throws Throwable { run("crossScope256QueuedCapturesReject257thAndAbortAllImmediately"); }
    @Test void owner128MiBReservationLimitAndStickyAbortAreIndependentOfCaptureCount() throws Throwable { run("owner128MiBReservationLimitAndStickyAbortAreIndependentOfCaptureCount"); }
    @Test void ownerTicketCommitReleaseAndForeignOwnerCannotDoubleCountOrClaim() throws Throwable { run("ownerTicketCommitReleaseAndForeignOwnerCannotDoubleCountOrClaim"); }
    @Test void validatorStartedAbortCannotCommitReturnedPermitOrRememberCapture() throws Throwable { run("validatorStartedAbortCannotCommitReturnedPermitOrRememberCapture"); }
    @Test void finishedQueuedPermissionsKeepCapacityAndAbortReleasesAllEntries() throws Throwable { run("finishedQueuedPermissionsKeepCapacityAndAbortReleasesAllEntries"); }
    @Test void initialFenceSuccessfulQueuedCallbackAbortFailsImmediatelyWithoutWriter() throws Throwable { run("initialFenceSuccessfulQueuedCallbackAbortFailsImmediatelyWithoutWriter"); }
    @Test void finishedAuthorityQueuedCallbackAbortFailsImmediately() throws Throwable { run("finishedAuthorityQueuedCallbackAbortFailsImmediately"); }
    @Test void alreadyFinishedNewQueuedAuthorizationStillBelongsToAbortGate() throws Throwable { run("alreadyFinishedNewQueuedAuthorizationStillBelongsToAbortGate"); }
    @Test void firstAbortReasonRemainsStickyAfterRepeatedAbortAndLateCallback() throws Throwable { run("firstAbortReasonRemainsStickyAfterRepeatedAbortAndLateCallback"); }
    @Test void completedPrefixPermitIsNotRetroactivelyRetractedByAbort() throws Throwable { run("completedPrefixPermitIsNotRetroactivelyRetractedByAbort"); }
    @Test void controlledQueueNormalFenceAndFinishedPathsStillAuthorize() throws Throwable { run("controlledQueueNormalFenceAndFinishedPathsStillAuthorize"); }
    @Test void minimalStageCopyCannotForgePrivateQueuedPermission() throws Throwable { run("minimalStageCopyCannotForgePrivateQueuedPermission"); }
    @Test void parentPrefixNativeWriteCannotSatisfyNewBaselinePositiveWatch() throws Throwable { run("parentPrefixNativeWriteCannotSatisfyNewBaselinePositiveWatch"); }
    @Test void unrelatedEndpointStillPassesThroughCompleteIndexValidator() throws Throwable { run("unrelatedEndpointStillPassesThroughCompleteIndexValidator"); }
    @Test void proofCaptureLookupOnlyContainsActuallyAuthorizedBoundedPayloads() throws Throwable { run("proofCaptureLookupOnlyContainsActuallyAuthorizedBoundedPayloads"); }
    @Test void selectsOnlyForcedUnretiredDirectSourceBaseline() throws Throwable { run("selectsOnlyForcedUnretiredDirectSourceBaseline"); }
    @Test void exactParentPrefixDoesNotBecomeNewReceiptOrPositiveProof() throws Throwable { run("exactParentPrefixDoesNotBecomeNewReceiptOrPositiveProof"); }
    @Test void completeInventoryComponentsBirthAndNativeMirrorRemainStrict() throws Throwable { run("completeInventoryComponentsBirthAndNativeMirrorRemainStrict"); }
    @Test void wrongJournalIncarnationUnknownReceiptAndRouteReject() throws Throwable { run("wrongJournalIncarnationUnknownReceiptAndRouteReject"); }
    @Test void duplicatesDeletionAndOtherEndpointConflictsAreNotBlanketPermissions() throws Throwable { run("duplicatesDeletionAndOtherEndpointConflictsAreNotBlanketPermissions"); }
    @Test void activeFinancialParentCannotDelegateToOldDeathRegistration() throws Throwable { run("activeFinancialParentCannotDelegateToOldDeathRegistration"); }
    @Test void prefixDrainHasNoInitialFenceSelfDependency() throws Throwable { run("prefixDrainHasNoInitialFenceSelfDependency"); }
    @Test void afterInitialCutRejectsParentAndWaitsRealFenceForNewBaseline() throws Throwable { run("afterInitialCutRejectsParentAndWaitsRealFenceForNewBaseline"); }
    @Test void afterFinalCutWaitsFinishedAuthorityAndCannotHoldFinalFence() throws Throwable { run("afterFinalCutWaitsFinishedAuthorityAndCannotHoldFinalFence"); }
    @Test void initialNativeFailureAndStopAbortCompleteAllWaiters() throws Throwable { run("initialNativeFailureAndStopAbortCompleteAllWaiters"); }
    @Test void captureCapacityIsBoundedAndReleasedAfterAbort() throws Throwable { run("captureCapacityIsBoundedAndReleasedAfterAbort"); }
    @Test void cutOrderingAndPrematureFinishCannotInventNativeSave() throws Throwable { run("cutOrderingAndPrematureFinishCannotInventNativeSave"); }
}

class FoodSourceBaselineRecoveryTestChecks {
    private static RegistryWrapper.WrapperLookup lookup;
    static void initializeRegistries() { SharedConstants.createGameVersion(); Bootstrap.initialize(); lookup=BuiltinRegistries.createWrapperLookup(); }
    private FoodActiveResidentDeathTestFixture f;
    private FoodSourceBaselineRecoveryPolicy.Registration r;
    private void setup() {
        f=new FoodActiveResidentDeathTestFixture(lookup,1); f.applied();
        f.prepareDeath(f.committed.source(),f.parent.sourceAfterImage(),f.committed.target(),f.parent.targetAfterImage());
        var witness=UUID.randomUUID();var admission=UUID.randomUUID();
        f.recordSource(f.sourceSaved(witness,admission,7));f.recordAbsence(f.absence(8));f.recordSeal(f.seal(witness,admission));
        var parent=f.death.activeParent().sourceFinalReceipt();var slots=f.death.activeParent().sourceFinalImage().decodeStacks(lookup);
        slots.set(3,slots.get(3).copyWithCount(2));slots.set(21,new net.minecraft.item.ItemStack(Items.OAK_PLANKS,3));
        var image=FoodInventoryImage.fromStacks(slots,lookup);var op=UUID.randomUUID();
        var receipt=FoodEndpointReceipt.create(f.journal,f.sourceId,parent.revision()+1,op,op,FoodEndpointReceipt.Phase.BASELINE,parent.headHash(),image.digest(),f.nextSequence());
        f.append(FoodTransactionWal.Kind.ANCHOR,op,null,new FoodEndpointAnchorRecord(receipt,image,f.sourceBirth).encode());
        r=FoodSourceBaselineRecoveryPolicy.pending(f.index,f.sourceId.endpointId()).orElseThrow();
    }
    private OrderedSaveAdmission.Capture capture(long seq,NbtCompound raw,FoodEndpointSaveWitness.Route route) {
        var gate=new OrderedSaveAdmission(new OrderedSaveAdmission.Owner(UUID.randomUUID(),route.dimension(),route.storageType()),32,8*1024*1024,Runnable::run);
        OrderedSaveAdmission.Capture answer=null;
        for(int i=0;i<seq;i++)answer=gate.submit(new OrderedSaveAdmission.Chunk(route.chunkX(),route.chunkZ()),UUID.randomUUID(),OrderedSaveAdmission.Kind.SNAPSHOT,f.canonical(raw),c->new CompletableFuture<>(),c->CompletableFuture.completedFuture(null)).capture();
        return answer;
    }
    private OrderedSaveAdmission.Capture capture(long seq,boolean parent) { return capture(seq,f.sourceChunk(parent?r.parent():r.plan().receipt(),r.plan().image()),r.route()); }
    private OrderedSaveAdmission.Permit permit(OrderedSaveAdmission.Capture c) { return OrderedSaveAdmission.Permit.forForced(c,f.index.sequence()); }
    private FoodSourceBaselineRegistrationScope.CaptureValidator validator(AtomicInteger calls) { return (c,parent,authority)->{calls.incrementAndGet();return permit(c);}; }
    private void rejected(NbtCompound raw) { var c=capture(1,raw,r.route());var before=c.payload();assertThrows(IllegalArgumentException.class,()->FoodSourceBaselineRecoveryPolicy.requireCapture(r,c,true));assertArrayEquals(before,c.payload()); }
    private static void failed(CompletionStage<?> stage) { assertThrows(CompletionException.class,()->stage.toCompletableFuture().join()); }
    private static void await(CompletionStage<?> stage) throws Exception { stage.toCompletableFuture().get(2,TimeUnit.SECONDS); }
    void selectsOnlyForcedUnretiredDirectSourceBaseline() {
        setup();var replayed=FoodSourceBaselineRecoveryPolicy.pending(f.replay(),f.sourceId.endpointId()).orElseThrow();assertEquals(r.plan().receipt(),replayed.plan().receipt());assertEquals(r.parent(),replayed.parent());assertEquals(r.plan().birth(),replayed.plan().birth());assertEquals(r.route(),replayed.route());assertEquals(r.sealedSequence(),replayed.sealedSequence());assertArrayEquals(r.plan().image().bytes(),replayed.plan().image().bytes());
        assertTrue(r.plan().receipt().isSuccessorOf(r.parent()));assertTrue(r.sealedSequence()<r.plan().receipt().requiredWalSequence());
        assertTrue(FoodSourceBaselineRecoveryPolicy.pending(f.index,f.targetId.endpointId()).isEmpty());
        f.append(FoodTransactionWal.Kind.ANCHOR_RETIRED,UUID.randomUUID(),null,r.plan().encode());
        assertTrue(FoodSourceBaselineRecoveryPolicy.pending(f.index,f.sourceId.endpointId()).isEmpty());
    }
    void exactParentPrefixDoesNotBecomeNewReceiptOrPositiveProof() {
        setup();var c=capture(1,true);var before=c.payload();FoodSourceBaselineRecoveryPolicy.requireCapture(r,c,true);
        assertTrue(FoodSourceBaselineRecoveryPolicy.isParentPrefix(r,c));assertThrows(IllegalArgumentException.class,()->FoodSourceBaselineRecoveryPolicy.requireCapture(r,c,false));
        var projection=FoodEndpointSnapshot.capture(r.route().dimension(),r.route().storageType(),0,0,c.payload(),false);
        assertEquals(r.parent(),projection.endpoints().getFirst().receipt());assertNotEquals(r.plan().receipt(),projection.endpoints().getFirst().receipt());
        assertArrayEquals(before,c.payload());assertEquals(FoodTransactionJournalIndex.SnapshotMatch.CONFLICT,f.index.validateSnapshot(r.parent(),r.plan().image()));
        assertEquals(2,f.count(r.plan().image(),Items.CARROT));assertEquals(3,f.count(r.plan().image(),Items.OAK_PLANKS));
    }
    void completeInventoryComponentsBirthAndNativeMirrorRemainStrict() {
        setup();rejected(f.sourceChunk(r.parent(),f.death.activeParent().sourceFinalImage()));var slots=r.plan().image().decodeStacks(lookup);slots.set(21,slots.get(21).copyWithCount(4));
        rejected(f.sourceChunk(r.parent(),FoodInventoryImage.fromStacks(slots,lookup)));
        slots=r.plan().image().decodeStacks(lookup);slots.set(3,new net.minecraft.item.ItemStack(Items.CARROT,2));rejected(f.sourceChunk(r.parent(),FoodInventoryImage.fromStacks(slots,lookup)));
        var noBorn=f.sourceChunk(r.parent(),r.plan().image());noBorn.getList("block_entities",10).getCompound(0).remove(FoodEndpointBirth.TAG);rejected(noBorn);
        var wrongBorn=f.sourceChunk(r.parent(),r.plan().image());wrongBorn.getList("block_entities",10).getCompound(0).put(FoodEndpointBirth.TAG,FoodEndpointBirth.create(f.journal,f.sourceId,UUID.randomUUID(),f.sourceBirth.requiredWalSequence()).toNbt());rejected(wrongBorn);
        var badMirror=f.sourceChunk(r.parent(),r.plan().image());badMirror.getList("block_entities",10).getCompound(0).putByteArray("jev_food_inventory_slots_v1",f.sourceBeforeImage.bytes());rejected(badMirror);
    }
    void wrongJournalIncarnationUnknownReceiptAndRouteReject() {
        setup();var parent=r.parent();var id=parent.identity();
        var foreign=new FoodEndpointReceipt.Identity(id.kind(),id.cityId(),id.dimension(),id.endpointId(),UUID.randomUUID(),id.x(),id.y(),id.z());
        for(var receipt:List.of(FoodEndpointReceipt.create(UUID.randomUUID(),id,parent.revision(),parent.operationId(),parent.transactionId(),parent.phase(),parent.parentHash(),parent.imageHash(),parent.requiredWalSequence()),
                FoodEndpointReceipt.create(parent.journalId(),foreign,parent.revision(),parent.operationId(),parent.transactionId(),parent.phase(),parent.parentHash(),parent.imageHash(),parent.requiredWalSequence()),f.sourceBefore))rejected(f.sourceChunk(receipt,r.plan().image()));
        var wrong=new FoodEndpointSaveWitness.Route(r.route().dimension(),"chunk",1,0);var c=capture(1,f.sourceChunk(r.parent(),r.plan().image()),wrong);
        assertThrows(IllegalArgumentException.class,()->FoodSourceBaselineRecoveryPolicy.requireCapture(r,c,true));
    }
    void duplicatesDeletionAndOtherEndpointConflictsAreNotBlanketPermissions() {
        setup();var duplicate=f.sourceChunk(r.parent(),r.plan().image());var nodes=duplicate.getList("block_entities",10);nodes.add(nodes.getCompound(0).copy());rejected(duplicate);
        var cancelled=f.sourceChunk(r.parent(),r.plan().image());cancelled.getList("block_entities",10).getCompound(0).put(FoodBirthCancellation.TAG,FoodBirthCancellation.create(f.sourceBirth,UUID.randomUUID(),UUID.randomUUID(),f.nextSequence()).toNbt());rejected(cancelled);
        var gate=new OrderedSaveAdmission(new OrderedSaveAdmission.Owner(UUID.randomUUID(),r.route().dimension(),"chunk"),2,100,Runnable::run);
        var deletion=gate.submit(new OrderedSaveAdmission.Chunk(0,0),UUID.randomUUID(),OrderedSaveAdmission.Kind.DELETION,new byte[0],c->new CompletableFuture<>(),c->CompletableFuture.completedFuture(null)).capture();
        assertThrows(IllegalArgumentException.class,()->FoodSourceBaselineRecoveryPolicy.requireCapture(r,deletion,true));
        assertEquals(FoodTransactionJournalIndex.SnapshotMatch.CONFLICT,f.index.validateSnapshot(f.targetBefore,f.targetBeforeImage));
        assertTrue(FoodSourceBaselineRecoveryPolicy.pending(f.index,f.targetId.endpointId()).isEmpty());
    }
    void activeFinancialParentCannotDelegateToOldDeathRegistration() {
        setup();var id=new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.RESIDENT,f.city,"minecraft:overworld",UUID.randomUUID(),UUID.randomUUID(),4,-60,1);
        var target=new net.minecraft.inventory.SimpleInventory(8);var im=FoodInventoryImage.capture(target,lookup);var born=FoodEndpointBirth.create(f.journal,id,UUID.randomUUID(),f.nextSequence());
        f.append(FoodTransactionWal.Kind.BIRTH,born.operationId(),null,new FoodEndpointBirthRecord(born,im).encode());var a=f.anchor(id,im);f.append(FoodTransactionWal.Kind.ANCHOR,a.operationId(),null,new FoodEndpointAnchorRecord(a,im,born).encode());
        var source=new net.minecraft.inventory.SimpleInventory(27);r.plan().image().restoreExact(source,lookup);
        var parent=FoodPickupRecord.plan(f.journal,UUID.randomUUID(),UUID.randomUUID(),r.plan().receipt(),a,source,target,1,"jev-test",32,lookup).orElseThrow();f.append(FoodTransactionWal.Kind.PREPARE,parent.transactionId(),null,parent.encode());
        assertTrue(FoodSourceBaselineRecoveryPolicy.pending(f.index,f.sourceId.endpointId()).isEmpty());assertEquals(parent.transactionId(),f.index.endpoint(f.sourceId.endpointId()).activeTransaction());
    }
    void prefixDrainHasNoInitialFenceSelfDependency() throws Exception {
        setup();var scope=new FoodSourceBaselineRegistrationScope(r);var fence=new CompletableFuture<Void>();scope.beginInstall(2,fence);var calls=new AtomicInteger();
        await(scope.authorize(capture(1,true),(c,parent,index)->{assertTrue(parent);assertNull(index);return validator(calls).apply(c,parent,index);}));await(scope.authorize(capture(2,false),validator(calls)));
        assertEquals(2,calls.get());assertFalse(fence.isDone());assertEquals(0,scope.status().get("retained"));
    }
    void afterInitialCutRejectsParentAndWaitsRealFenceForNewBaseline() throws Exception {
        setup();var scope=new FoodSourceBaselineRegistrationScope(r);var fence=new CompletableFuture<Void>();scope.beginInstall(1,fence);var calls=new AtomicInteger();
        failed(scope.authorize(capture(2,true),validator(calls)));var future=scope.authorize(capture(3,false),validator(calls));assertFalse(future.toCompletableFuture().isDone());assertEquals(0,calls.get());
        fence.complete(null);await(future);assertEquals(1,calls.get());
    }
    void afterFinalCutWaitsFinishedAuthorityAndCannotHoldFinalFence() throws Exception {
        setup();var scope=new FoodSourceBaselineRegistrationScope(r);scope.beginInstall(1,CompletableFuture.completedFuture(null));scope.closeAt(2);var calls=new AtomicInteger();
        await(scope.authorize(capture(2,false),validator(calls)));var future=scope.authorize(capture(3,false),(c,parent,index)->{assertSame(f.index,index);assertFalse(parent);return validator(calls).apply(c,parent,index);});
        assertFalse(future.toCompletableFuture().isDone());assertEquals(1,calls.get());assertEquals(1,scope.status().get("retained"));f.append(FoodTransactionWal.Kind.ANCHOR_RETIRED,UUID.randomUUID(),null,r.plan().encode());scope.finish(f.index);await(future);assertEquals(2,calls.get());assertEquals(0,scope.status().get("retained"));
    }
    void initialNativeFailureAndStopAbortCompleteAllWaiters() {
        setup();for(boolean nativeFailure:List.of(true,false)){var scope=new FoodSourceBaselineRegistrationScope(r);var fence=new CompletableFuture<Void>();scope.beginInstall(1,fence);scope.closeAt(2);var calls=new AtomicInteger();
            var initial=scope.authorize(capture(2,false),validator(calls));var after=scope.authorize(capture(3,false),validator(calls));
            if(nativeFailure)fence.completeExceptionally(new IllegalStateException("actual-native-sync-failure"));else scope.abort(new IllegalStateException("stop-deadline"));
            failed(initial);failed(after);assertEquals(0,calls.get());assertNotNull(scope.failure());assertEquals(0,scope.status().get("retained"));assertEquals(0L,scope.status().get("retainedBytes"));failed(scope.authorize(capture(4,false),validator(calls)));}
    }
    void captureCapacityIsBoundedAndReleasedAfterAbort() {
        setup();var scope=new FoodSourceBaselineRegistrationScope(r);scope.beginInstall(0,new CompletableFuture<>());var calls=new AtomicInteger();var waiters=new ArrayList<CompletionStage<OrderedSaveAdmission.Permit>>();
        for(int i=1;i<=16;i++)waiters.add(scope.authorize(capture(i,false),validator(calls)));failed(scope.authorize(capture(17,false),validator(calls)));assertEquals(16,scope.status().get("retained"));
        scope.abort(new IllegalStateException("timeout"));waiters.forEach(FoodSourceBaselineRecoveryTestChecks::failed);assertEquals(0,calls.get());assertEquals(0,scope.status().get("retained"));assertEquals(0L,scope.status().get("retainedBytes"));
    }
    void cutOrderingAndPrematureFinishCannotInventNativeSave() {
        setup();var scope=new FoodSourceBaselineRegistrationScope(r);assertThrows(IllegalStateException.class,()->scope.closeAt(2));var fence=new CompletableFuture<Void>();scope.beginInstall(2,fence);
        assertThrows(IllegalStateException.class,()->scope.beginInstall(2,fence));assertThrows(IllegalStateException.class,()->scope.closeAt(1));scope.closeAt(3);assertThrows(IllegalStateException.class,()->scope.finish(f.index));
        fence.complete(null);assertThrows(IllegalStateException.class,()->scope.finish(f.index));f.append(FoodTransactionWal.Kind.ANCHOR_RETIRED,UUID.randomUUID(),null,r.plan().encode());scope.finish(f.index);assertEquals(true,scope.status().get("finished"));
    }
    void parentPrefixNativeWriteCannotSatisfyNewBaselinePositiveWatch() throws Exception {
        setup();var root=java.nio.file.Files.createTempDirectory("source-registration-witness-");
        final class Worker implements DurabilityStorageAccess.Worker {
            final Object storage=new Object(),file=new Object(),owner=new Object();
            final java.nio.file.Path path=root.resolve("chunk/r.0.0.mca");
            FoodEndpointSaveWitness.Session session;
            void sync(){long ticket=FoodEndpointSaveWitness.barrierStarted(this,true);assertTrue(ticket>0);FoodEndpointSaveWitness.regionForced(file,path,true);FoodEndpointSaveWitness.storageSynced(storage);FoodEndpointSaveWitness.barrierCompleted(this,true,ticket,null);}
            void write(NbtCompound raw){var pos=new net.minecraft.util.math.ChunkPos(0,0);var submitted=FoodEndpointSaveWitness.submissionStarted(this,pos,raw);assertNotNull(submitted);var nativeAck=new CompletableFuture<Void>();FoodEndpointSaveWitness.submissionReturned(submitted,nativeAck);var write=FoodEndpointSaveWitness.beginWrite(this,pos,raw);assertNotNull(write);FoodEndpointSaveWitness.regionWriting(file,path);FoodEndpointSaveWitness.endWrite(write,true);nativeAck.complete(null);sync();}
            public CompletableFuture<Void> jev$sync(){sync();return CompletableFuture.completedFuture(null);}
        }
        var w=new Worker();FoodEndpointSaveWitness.register(w,w.storage,new net.minecraft.world.storage.StorageKey("test",net.minecraft.world.World.OVERWORLD,"chunk"),w.path.getParent());
        w.session=FoodEndpointSaveWitness.open(w.owner,root,candidate->candidate.written().receipt().equals(r.plan().receipt()));
        try{w.session.watchPositive(r.plan().receipt(),r.route());w.write(f.sourceChunk(r.parent(),r.plan().image()));var diagnostics=w.session.drain(64);
            assertEquals(1,diagnostics.size());var rejected=diagnostics.getFirst();var candidate=rejected.candidate();
            System.out.println("SOURCE_BASELINE_PARENT_PREFIX_DIAGNOSTIC result="+rejected.result()+" expectedHead="+candidate.target().expected().headHash()+" writtenHead="+candidate.written().receipt().headHash()+" ownerSession="+candidate.ownerSession()+" watchId="+candidate.watchId()+" actualDigest="+candidate.actualSnapshot().digest()+" submittedDigest="+candidate.submitted().snapshotDigest()+" byteLength="+candidate.actualSnapshot().size()+" writeEpoch="+candidate.writeEpoch()+" syncEpoch="+candidate.syncEpoch());
            assertEquals("WAL_OR_IMAGE_REJECTED",rejected.result(),"Old-prefix native ACK/sync is a rejected candidate, not new-baseline save evidence");
            assertInstanceOf(FoodEndpointSaveWitness.Positive.class,candidate.target());assertEquals(r.plan().receipt(),candidate.target().expected());assertEquals(r.parent(),candidate.written().receipt());
            assertEquals(List.of(r.parent()),candidate.submitted().originalHeads());assertEquals(candidate.actualSnapshot().digest(),candidate.submitted().snapshotDigest());
            assertEquals("WAL_OR_IMAGE_REJECTED",w.session.status().lastResult());assertFalse(w.session.status().blocked());assertTrue(diagnostics.stream().noneMatch(proof->proof.result().equals("SYNCED")));
            var oldNative=FoodSaveAdmissionBridge.decode(candidate.written().endpointNbt().bytes());assertArrayEquals(r.plan().image().bytes(),oldNative.getByteArray(FoodEndpointState.INVENTORY_TAG));
            w.write(f.sourceChunk(r.plan().receipt(),r.plan().image()));var positive=w.session.drain(64);assertEquals(1,positive.size());assertEquals("SYNCED",positive.getFirst().result());assertEquals(r.plan().receipt(),positive.getFirst().candidate().written().receipt());
        }finally{w.session.close();java.nio.file.Files.deleteIfExists(root);}
    }
    void unrelatedEndpointStillPassesThroughCompleteIndexValidator() {
        setup();var raw=f.sourceChunk(r.parent(),r.plan().image());var nodes=raw.getList("block_entities",10);var unrelated=nodes.getCompound(0).copy();
        var id=new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.BARREL,f.city,"minecraft:overworld",UUID.randomUUID(),UUID.randomUUID(),3,-60,0);var op=UUID.randomUUID();
        var receipt=FoodEndpointReceipt.create(f.journal,id,0,op,null,FoodEndpointReceipt.Phase.ANCHOR,FoodEndpointReceipt.ZERO_HASH,r.plan().image().digest(),2);
        unrelated.putInt("x",3);unrelated.remove(FoodEndpointBirth.TAG);unrelated.put(FoodEndpointReceipt.TAG,receipt.toNbt());nodes.add(unrelated);
        var capture=capture(1,raw,r.route());var original=capture.payload();FoodSourceBaselineRecoveryPolicy.requireCapture(r,capture,true);
        var scope=new FoodSourceBaselineRegistrationScope(r);failed(scope.authorize(capture,(c,parent,authority)->{
            var p=FoodEndpointSnapshot.capture(c.owner().dimension(),c.owner().storageType(),c.chunk().x(),c.chunk().z(),c.payload(),false);
            for(var endpoint:p.endpoints())if(!endpoint.receipt().identity().endpointId().equals(f.sourceId.endpointId())){
                assertEquals(FoodTransactionJournalIndex.SnapshotMatch.UNKNOWN,f.index.validateSnapshot(endpoint.receipt(),endpoint.image()));throw new IllegalArgumentException("other-endpoint-still-unknown");}
            return permit(c);
        }));assertArrayEquals(original,capture.payload());assertEquals(0,scope.status().get("retained"));
    }
    void proofCaptureLookupOnlyContainsActuallyAuthorizedBoundedPayloads() throws Exception {
        setup();var scope=new FoodSourceBaselineRegistrationScope(r);var fence=new CompletableFuture<Void>();scope.beginInstall(1,fence);var calls=new AtomicInteger();var parent=capture(1,true);var current=capture(2,false);
        await(scope.authorize(parent,validator(calls)));var pending=scope.authorize(current,validator(calls));assertTrue(scope.captureFor(parent.payload()).isPresent());assertTrue(scope.captureFor(current.payload()).isEmpty());
        fence.complete(null);await(pending);assertEquals(current.sequence(),scope.captureFor(current.payload()).orElseThrow().sequence());var owned=scope.captureFor(current.payload()).orElseThrow().payload();owned[0]^=1;assertArrayEquals(current.payload(),scope.captureFor(current.payload()).orElseThrow().payload());
        scope.closeAt(2);var late=capture(3,false);var waiting=scope.authorize(late,validator(calls));assertFalse(waiting.toCompletableFuture().isDone());
        f.append(FoodTransactionWal.Kind.ANCHOR_RETIRED,UUID.randomUUID(),null,r.plan().encode());scope.finish(f.index);await(waiting);assertEquals(2,scope.captureFor(current.payload()).orElseThrow().sequence(),"Post-final-cut capture cannot masquerade as a member of the fenced proof prefix");
    }

    private static final class ControlledExecutor implements Executor {
        private final ArrayDeque<Runnable> tasks=new ArrayDeque<>();
        public void execute(Runnable task){tasks.addLast(task);}
        int queued(){return tasks.size();}
        void drain(){int bounded=0;while(!tasks.isEmpty()){assertTrue(++bounded<=1024,"Bounded deterministic queue, no self-rescheduling wait");tasks.removeFirst().run();}}
    }
    private void retired(){f.append(FoodTransactionWal.Kind.ANCHOR_RETIRED,UUID.randomUUID(),null,r.plan().encode());}
    private void assertNoWaiters(FoodSourceBaselineRegistrationScope scope){assertEquals(0,scope.status().get("retained"));assertEquals(0L,scope.status().get("retainedBytes"));}
    void initialFenceSuccessfulQueuedCallbackAbortFailsImmediatelyWithoutWriter() {
        setup();var executor=new ControlledExecutor();var scope=new FoodSourceBaselineRegistrationScope(r,executor);var fence=new CompletableFuture<Void>();scope.beginInstall(1,fence);
        var calls=new AtomicInteger();var writers=new AtomicInteger();var c=capture(2,false);var result=scope.authorize(c,validator(calls));var write=result.thenAccept(permit->writers.incrementAndGet());
        assertEquals(0,executor.queued());assertFalse(result.toCompletableFuture().isDone());fence.complete(null);
        assertEquals(1,executor.queued());assertFalse(result.toCompletableFuture().isDone());assertEquals(1,scope.status().get("retained"));assertEquals((long)c.payload().length,scope.status().get("retainedBytes"));
        scope.abort(new IllegalStateException("stop-abort-after-native-fence"));failed(result);failed(write);assertNoWaiters(scope);assertEquals(0,calls.get());assertEquals(0,writers.get());assertTrue(scope.captureFor(c.payload()).isEmpty());
        executor.drain();failed(result);assertNoWaiters(scope);assertEquals(0,calls.get());assertEquals(0,writers.get());assertTrue(scope.captureFor(c.payload()).isEmpty());
    }
    void finishedAuthorityQueuedCallbackAbortFailsImmediately() {
        setup();var executor=new ControlledExecutor();var scope=new FoodSourceBaselineRegistrationScope(r,executor);scope.beginInstall(1,CompletableFuture.completedFuture(null));scope.closeAt(1);
        var calls=new AtomicInteger();var writers=new AtomicInteger();var c=capture(2,false);var result=scope.authorize(c,validator(calls));var write=result.thenAccept(p->writers.incrementAndGet());assertEquals(0,executor.queued());assertFalse(result.toCompletableFuture().isDone());
        retired();scope.finish(f.index);assertEquals(1,executor.queued());assertFalse(result.toCompletableFuture().isDone());
        scope.abort(new IllegalStateException("finished-authority-stop-abort"));failed(result);failed(write);assertNoWaiters(scope);executor.drain();failed(result);assertEquals(0,calls.get());assertEquals(0,writers.get());assertTrue(scope.captureFor(c.payload()).isEmpty());assertNoWaiters(scope);
    }
    void alreadyFinishedNewQueuedAuthorizationStillBelongsToAbortGate() {
        setup();var executor=new ControlledExecutor();var scope=new FoodSourceBaselineRegistrationScope(r,executor);scope.beginInstall(1,CompletableFuture.completedFuture(null));scope.closeAt(1);retired();scope.finish(f.index);
        var calls=new AtomicInteger();var writers=new AtomicInteger();var c=capture(2,false);var result=scope.authorize(c,validator(calls));var write=result.thenAccept(p->writers.incrementAndGet());
        assertEquals(1,executor.queued());assertFalse(result.toCompletableFuture().isDone());assertEquals(1,scope.status().get("retained"));
        scope.abort(new IllegalStateException("owner-fault-after-finished"));failed(result);failed(write);assertNoWaiters(scope);executor.drain();assertEquals(0,calls.get());assertEquals(0,writers.get());assertTrue(scope.captureFor(c.payload()).isEmpty());
    }
    void firstAbortReasonRemainsStickyAfterRepeatedAbortAndLateCallback() {
        setup();var executor=new ControlledExecutor();var scope=new FoodSourceBaselineRegistrationScope(r,executor);var fence=new CompletableFuture<Void>();scope.beginInstall(0,fence);var calls=new AtomicInteger();
        var result=scope.authorize(capture(1,false),validator(calls));fence.complete(null);assertEquals(1,executor.queued());
        scope.abort(new IllegalStateException("SOURCE_REGISTRATION_TIMEOUT"));failed(result);assertNoWaiters(scope);scope.abort(new IllegalStateException("later-stop-failure"));assertEquals("SOURCE_REGISTRATION_TIMEOUT",scope.failure());
        executor.drain();assertEquals("SOURCE_REGISTRATION_TIMEOUT",scope.failure());assertEquals(0,calls.get());assertThrows(IllegalStateException.class,()->scope.finish(f.index));failed(scope.authorize(capture(2,false),validator(calls)));assertNoWaiters(scope);
    }
    void completedPrefixPermitIsNotRetroactivelyRetractedByAbort() {
        setup();var executor=new ControlledExecutor();var scope=new FoodSourceBaselineRegistrationScope(r,executor);scope.beginInstall(1,new CompletableFuture<>());var calls=new AtomicInteger();var writers=new AtomicInteger();var c=capture(1,true);
        var result=scope.authorize(c,(captured,parent,index)->{assertTrue(parent);assertNull(index);return validator(calls).apply(captured,parent,index);});result.thenAccept(p->writers.incrementAndGet());
        assertEquals(0,executor.queued());assertTrue(result.toCompletableFuture().isDone());assertEquals(permit(c),result.toCompletableFuture().join());assertEquals(1,calls.get());assertEquals(1,writers.get());assertNoWaiters(scope);
        scope.abort(new IllegalStateException("later-failure"));assertEquals(permit(c),result.toCompletableFuture().join());executor.drain();assertEquals(1,calls.get());assertEquals(1,writers.get());assertNoWaiters(scope);
    }
    void controlledQueueNormalFenceAndFinishedPathsStillAuthorize() {
        setup();var executor=new ControlledExecutor();var scope=new FoodSourceBaselineRegistrationScope(r,executor);var fence=new CompletableFuture<Void>();scope.beginInstall(1,fence);var calls=new AtomicInteger();var c=capture(2,false);
        var result=scope.authorize(c,(captured,parent,index)->{assertFalse(parent);assertNull(index);return validator(calls).apply(captured,parent,index);});fence.complete(null);assertEquals(1,executor.queued());assertFalse(result.toCompletableFuture().isDone());executor.drain();assertEquals(permit(c),result.toCompletableFuture().join());assertEquals(1,calls.get());assertTrue(scope.captureFor(c.payload()).isPresent());assertNoWaiters(scope);
        scope.closeAt(2);var after=capture(3,false);var finalResult=scope.authorize(after,(captured,parent,index)->{assertFalse(parent);assertSame(f.index,index);return validator(calls).apply(captured,parent,index);});assertEquals(0,executor.queued());assertFalse(finalResult.toCompletableFuture().isDone());retired();scope.finish(f.index);assertEquals(1,executor.queued());executor.drain();assertEquals(permit(after),finalResult.toCompletableFuture().join());assertEquals(2,calls.get());assertNoWaiters(scope);assertEquals(2,scope.captureFor(c.payload()).orElseThrow().sequence());
    }
    void minimalStageCopyCannotForgePrivateQueuedPermission() {
        setup();var executor=new ControlledExecutor();var scope=new FoodSourceBaselineRegistrationScope(r,executor);scope.beginInstall(0,CompletableFuture.completedFuture(null));var calls=new AtomicInteger();var writers=new AtomicInteger();var c=capture(1,false);
        var result=scope.authorize(c,validator(calls));var write=result.thenAccept(p->writers.incrementAndGet());var exposed=result.toCompletableFuture();assertTrue(exposed.complete(permit(c)));assertFalse(result.toCompletableFuture().isDone());assertFalse(write.toCompletableFuture().isDone());assertEquals(0,calls.get());assertEquals(0,writers.get());
        scope.abort(new IllegalStateException("abort-private-permission"));failed(result);failed(write);assertNoWaiters(scope);executor.drain();assertEquals(0,calls.get());assertEquals(0,writers.get());assertTrue(scope.captureFor(c.payload()).isEmpty());
    }

    void finishedQueuedPermissionsKeepCapacityAndAbortReleasesAllEntries() {
        setup();var executor=new ControlledExecutor();var scope=new FoodSourceBaselineRegistrationScope(r,executor);scope.beginInstall(0,CompletableFuture.completedFuture(null));scope.closeAt(0);retired();scope.finish(f.index);
        var calls=new AtomicInteger();var waiters=new ArrayList<CompletionStage<OrderedSaveAdmission.Permit>>();for(int i=1;i<=16;i++)waiters.add(scope.authorize(capture(i,false),validator(calls)));
        assertEquals(16,executor.queued());assertEquals(16,scope.status().get("retained"));failed(scope.authorize(capture(17,false),validator(calls)));assertEquals(16,executor.queued());
        scope.abort(new IllegalStateException("finished-queue-timeout"));waiters.forEach(FoodSourceBaselineRecoveryTestChecks::failed);assertNoWaiters(scope);executor.drain();assertEquals(0,calls.get());assertNoWaiters(scope);assertTrue(scope.captureFor(capture(1,false).payload()).isEmpty());
    }

    void validatorStartedAbortCannotCommitReturnedPermitOrRememberCapture() {
        setup();var executor=new ControlledExecutor();var scope=new FoodSourceBaselineRegistrationScope(r,executor);scope.beginInstall(0,CompletableFuture.completedFuture(null));
        var calls=new AtomicInteger();var writers=new AtomicInteger();var c=capture(1,false);var exposed=new java.util.concurrent.atomic.AtomicReference<CompletionStage<OrderedSaveAdmission.Permit>>();
        var result=scope.authorize(c,(captured,parent,authority)->{
            assertEquals(1,calls.incrementAndGet());assertFalse(parent);assertNull(authority);
            scope.abort(new IllegalStateException("abort-inside-started-validator"));
            failed(exposed.get());assertNoWaiters(scope);assertEquals(0,writers.get());assertTrue(scope.captureFor(c.payload()).isEmpty());
            return permit(captured);
        });exposed.set(result);var write=result.thenAccept(p->writers.incrementAndGet());
        assertEquals(1,executor.queued());assertEquals(0,calls.get());assertFalse(result.toCompletableFuture().isDone());
        executor.drain();failed(result);failed(write);assertEquals(1,calls.get());assertEquals(0,writers.get());assertTrue(scope.captureFor(c.payload()).isEmpty());assertNoWaiters(scope);
        assertEquals("abort-inside-started-validator",scope.failure());failed(scope.authorize(capture(2,false),validator(calls)));executor.drain();assertEquals(1,calls.get());assertEquals(0,writers.get());assertNoWaiters(scope);
    }

    private void ownerEmpty(FoodSourceRegistrationOwnerLifetime owner){assertEquals(0,owner.status().get("pending"));assertEquals(0L,owner.status().get("pendingBytes"));}
    private FoodSourceBaselineRegistrationScope finishedScope(FoodSourceRegistrationOwnerLifetime owner,ControlledExecutor executor){var scope=new FoodSourceBaselineRegistrationScope(r,executor,owner);scope.beginInstall(0,CompletableFuture.completedFuture(null));scope.closeAt(0);scope.finish(f.index);return scope;}
    void removedFinishedScopeQueuedPermitReceivesGlobalOwnerAbort() {
        setup();retired();var owner=new FoodSourceRegistrationOwnerLifetime();var executor=new ControlledExecutor();var scope=finishedScope(owner,executor);var active=new LinkedHashMap<UUID,FoodSourceBaselineRegistrationScope>();active.put(f.sourceId.endpointId(),scope);var oldView=active.get(f.sourceId.endpointId());active.remove(f.sourceId.endpointId());assertTrue(active.isEmpty());
        var calls=new AtomicInteger();var writers=new AtomicInteger();var c=capture(1,false);var result=oldView.authorize(c,validator(calls));var write=result.thenAccept(p->writers.incrementAndGet());assertEquals(1,executor.queued());assertEquals(1,owner.status().get("pending"));assertEquals((long)c.payload().length,owner.status().get("pendingBytes"));assertFalse(result.toCompletableFuture().isDone());
        owner.abort(new IllegalStateException("service-fault-after-map-removal"));failed(result);failed(write);assertNoWaiters(oldView);ownerEmpty(owner);assertEquals(0,calls.get());assertEquals(0,writers.get());assertTrue(scope.captureFor(c.payload()).isEmpty());executor.drain();failed(result);assertEquals(0,calls.get());assertEquals(0,writers.get());assertTrue(scope.captureFor(c.payload()).isEmpty());ownerEmpty(owner);
    }
    void ownerFailedBeforeOldViewAuthorizeNeverQueuesValidator() {
        setup();retired();var owner=new FoodSourceRegistrationOwnerLifetime();var executor=new ControlledExecutor();var oldView=finishedScope(owner,executor);var first=new IllegalStateException("already-owner-faulted");owner.abort(first);var calls=new AtomicInteger();var writers=new AtomicInteger();var result=oldView.authorize(capture(1,false),validator(calls));var write=result.thenAccept(p->writers.incrementAndGet());failed(result);failed(write);assertEquals(0,executor.queued());assertSame(first,owner.failureCause());ownerEmpty(owner);assertNoWaiters(oldView);assertEquals(0,calls.get());assertEquals(0,writers.get());
    }
    void validatorEnteredGlobalOwnerAbortRejectsReturnedPermit() {
        setup();var owner=new FoodSourceRegistrationOwnerLifetime();var executor=new ControlledExecutor();var scope=new FoodSourceBaselineRegistrationScope(r,executor,owner);scope.beginInstall(0,CompletableFuture.completedFuture(null));var c=capture(1,false);var calls=new AtomicInteger();var writers=new AtomicInteger();var outward=new java.util.concurrent.atomic.AtomicReference<CompletionStage<OrderedSaveAdmission.Permit>>();
        var result=scope.authorize(c,(captured,parent,index)->{assertEquals(1,calls.incrementAndGet());owner.abort(new IllegalStateException("owner-fault-inside-validator"));failed(outward.get());ownerEmpty(owner);assertNoWaiters(scope);return permit(captured);});outward.set(result);var write=result.thenAccept(p->writers.incrementAndGet());assertEquals(1,executor.queued());executor.drain();failed(result);failed(write);assertEquals(1,calls.get());assertEquals(0,writers.get());assertTrue(scope.captureFor(c.payload()).isEmpty());ownerEmpty(owner);assertNoWaiters(scope);failed(scope.authorize(capture(2,false),validator(calls)));assertEquals(1,calls.get());
    }
    void finishedScopeNormalOwnerLifetimeAllowsNewPermitAndReleasesTicket() {
        setup();retired();var owner=new FoodSourceRegistrationOwnerLifetime();var executor=new ControlledExecutor();var scope=finishedScope(owner,executor);var calls=new AtomicInteger();var c=capture(1,false);var result=scope.authorize(c,(captured,parent,index)->{assertFalse(parent);assertSame(f.index,index);return validator(calls).apply(captured,parent,index);});assertEquals(1,owner.status().get("pending"));assertFalse(result.toCompletableFuture().isDone());executor.drain();assertEquals(permit(c),result.toCompletableFuture().join());assertEquals(1,calls.get());ownerEmpty(owner);assertNoWaiters(scope);assertNull(owner.failureCause());
    }
    void committedPermitBeforeOwnerFailureIsNotRevoked() {
        setup();var owner=new FoodSourceRegistrationOwnerLifetime();var executor=new ControlledExecutor();var scope=new FoodSourceBaselineRegistrationScope(r,executor,owner);scope.beginInstall(1,new CompletableFuture<>());var c=capture(1,true);var calls=new AtomicInteger();var writers=new AtomicInteger();var result=scope.authorize(c,validator(calls));result.thenAccept(p->writers.incrementAndGet());assertEquals(permit(c),result.toCompletableFuture().join());ownerEmpty(owner);
        owner.abort(new IllegalStateException("later-service-fault"));assertEquals(permit(c),result.toCompletableFuture().join());assertEquals(1,calls.get());assertEquals(1,writers.get());executor.drain();assertEquals(1,calls.get());assertEquals(1,writers.get());ownerEmpty(owner);assertNoWaiters(scope);
    }
    void localScopeRejectAndAbortReleaseGlobalTicketsWithoutFaultingSibling() {
        setup();var owner=new FoodSourceRegistrationOwnerLifetime();var executor=new ControlledExecutor();var local=new FoodSourceBaselineRegistrationScope(r,executor,owner);var sibling=new FoodSourceBaselineRegistrationScope(r,executor,owner);var localFence=new CompletableFuture<Void>();var siblingFence=new CompletableFuture<Void>();local.beginInstall(0,localFence);sibling.beginInstall(0,siblingFence);var calls=new AtomicInteger();var c=capture(1,false);var a=local.authorize(c,validator(calls));var b=sibling.authorize(c,validator(calls));assertEquals(2,owner.status().get("pending"));
        var malformed=capture(2,f.sourceChunk(f.sourceBefore,r.plan().image()),r.route());failed(local.authorize(malformed,validator(calls)));assertEquals(2,owner.status().get("pending"));local.abort(new IllegalStateException("only-local-stop"));failed(a);assertEquals(1,owner.status().get("pending"));assertFalse(b.toCompletableFuture().isDone());assertNull(owner.failureCause());assertNoWaiters(local);
        siblingFence.complete(null);assertEquals(1,executor.queued());executor.drain();assertEquals(permit(c),b.toCompletableFuture().join());assertEquals(1,calls.get());ownerEmpty(owner);assertNoWaiters(sibling);assertNull(owner.failureCause());
    }
    void moreThanGlobalCapacityIdleScopesDoNotReserveOwnerTickets() {
        setup();retired();var owner=new FoodSourceRegistrationOwnerLifetime();var executor=new ControlledExecutor();for(int i=0;i<300;i++){var scope=finishedScope(owner,executor);ownerEmpty(owner);assertNoWaiters(scope);}
        assertEquals(0,executor.queued());assertNull(owner.failureCause());var calls=new AtomicInteger();for(int i=0;i<32;i++){var scope=finishedScope(owner,executor);var result=scope.authorize(capture(1,false),validator(calls));executor.drain();assertFalse(result.toCompletableFuture().isCompletedExceptionally());ownerEmpty(owner);assertNoWaiters(scope);}assertEquals(32,calls.get());ownerEmpty(owner);
    }
    void crossScope256QueuedCapturesReject257thAndAbortAllImmediately() {
        setup();retired();var owner=new FoodSourceRegistrationOwnerLifetime();var executor=new ControlledExecutor();var scopes=new ArrayList<FoodSourceBaselineRegistrationScope>();var waits=new ArrayList<CompletionStage<OrderedSaveAdmission.Permit>>();var calls=new AtomicInteger();var writers=new AtomicInteger();
        for(int n=0;n<16;n++){var scope=finishedScope(owner,executor);scopes.add(scope);for(int i=1;i<=16;i++){var result=scope.authorize(capture(i,false),validator(calls));result.thenAccept(p->writers.incrementAndGet());waits.add(result);}assertEquals(16,scope.status().get("retained"));}
        assertEquals(256,executor.queued());assertEquals(256,owner.status().get("pending"));var overflow=finishedScope(owner,executor);failed(overflow.authorize(capture(1,false),validator(calls)));assertNoWaiters(overflow);assertEquals(256,owner.status().get("pending"));assertEquals(256,executor.queued());assertNull(owner.failureCause());
        var first=new IllegalStateException("global-capacity-owner-stop");owner.abort(first);waits.forEach(FoodSourceBaselineRecoveryTestChecks::failed);scopes.forEach(this::assertNoWaiters);ownerEmpty(owner);assertEquals(0,calls.get());assertEquals(0,writers.get());owner.abort(new IllegalStateException("later-stop"));assertSame(first,owner.failureCause());executor.drain();scopes.forEach(this::assertNoWaiters);assertEquals(0,calls.get());assertEquals(0,writers.get());ownerEmpty(owner);
    }
    void owner128MiBReservationLimitAndStickyAbortAreIndependentOfCaptureCount() {
        var owner=new FoodSourceRegistrationOwnerLifetime();var notices=new AtomicInteger();long half=64L*1024*1024;var a=owner.reserve(half,error->notices.incrementAndGet());var b=owner.reserve(half,error->notices.incrementAndGet());assertEquals(2,owner.status().get("pending"));assertEquals(FoodSourceRegistrationOwnerLifetime.MAX_BYTES,owner.status().get("pendingBytes"));assertThrows(IllegalStateException.class,()->owner.reserve(1,error->notices.incrementAndGet()));assertEquals(0,notices.get());
        owner.release(a);assertEquals(1,owner.status().get("pending"));assertEquals(half,owner.status().get("pendingBytes"));var c=owner.reserve(1,error->notices.incrementAndGet());assertEquals(half+1,owner.status().get("pendingBytes"));var first=new IllegalStateException("byte-budget-owner-abort");owner.abort(first);assertEquals(2,notices.get());ownerEmpty(owner);owner.abort(new IllegalStateException("later-owner-abort"));assertEquals(2,notices.get());assertSame(first,owner.failureCause());assertThrows(IllegalStateException.class,()->owner.reserve(1,error->notices.incrementAndGet()));owner.release(b);owner.release(c);ownerEmpty(owner);
    }
    void ownerTicketCommitReleaseAndForeignOwnerCannotDoubleCountOrClaim() {
        var owner=new FoodSourceRegistrationOwnerLifetime();var foreign=new FoodSourceRegistrationOwnerLifetime();var notices=new AtomicInteger();var claimed=new AtomicInteger();var ticket=owner.reserve(10,error->notices.incrementAndGet());
        assertThrows(IllegalArgumentException.class,()->foreign.commit(ticket,()->{claimed.incrementAndGet();return true;}));assertThrows(IllegalArgumentException.class,()->foreign.release(ticket));assertEquals(0,claimed.get());assertEquals(1,owner.status().get("pending"));assertEquals(10L,owner.status().get("pendingBytes"));ownerEmpty(foreign);
        assertTrue(owner.commit(ticket,()->{claimed.incrementAndGet();return true;}));assertEquals(1,claimed.get());ownerEmpty(owner);assertFalse(owner.commit(ticket,()->{claimed.incrementAndGet();return true;}));owner.release(ticket);owner.release(ticket);assertEquals(1,claimed.get());var rejected=owner.reserve(6,error->notices.incrementAndGet());assertFalse(owner.commit(rejected,()->false));ownerEmpty(owner);owner.release(rejected);owner.abort(new IllegalStateException("release-after-commit"));assertEquals(0,notices.get());ownerEmpty(owner);
    }

    void ownerAbortCallbacksAndOutwardFutureCompletionsHoldNeitherMonitor() {
        setup();var owner=new FoodSourceRegistrationOwnerLifetime();var executor=new ControlledExecutor();var scope=new FoodSourceBaselineRegistrationScope(r,executor,owner);scope.beginInstall(0,CompletableFuture.completedFuture(null));
        var callbackLock=new java.util.concurrent.atomic.AtomicBoolean();var completionLock=new java.util.concurrent.atomic.AtomicBoolean();var notices=new AtomicInteger();var completions=new AtomicInteger();
        owner.reserve(1,error->{notices.incrementAndGet();callbackLock.set(Thread.holdsLock(owner));});var result=scope.authorize(capture(1,false),(c,parent,index)->permit(c));
        result.whenComplete((p,error)->{completions.incrementAndGet();completionLock.set(Thread.holdsLock(owner)||Thread.holdsLock(scope));});assertEquals(1,executor.queued());owner.abort(new IllegalStateException("global-stop-lock-order"));
        failed(result);assertEquals(1,notices.get());assertEquals(1,completions.get());assertFalse(callbackLock.get());assertFalse(completionLock.get());ownerEmpty(owner);assertNoWaiters(scope);executor.drain();assertEquals(1,completions.get());
    }

}
