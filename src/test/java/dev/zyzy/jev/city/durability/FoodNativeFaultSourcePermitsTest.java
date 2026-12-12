package dev.zyzy.jev.city.durability;

import java.io.IOException;
import java.lang.ref.WeakReference;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.BuiltinRegistries;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;
import net.minecraft.world.storage.StorageKey;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Actual Bridge/native-future callbacks with deterministic queues, not game-runtime proof. */
class FoodNativeFaultSourcePermitsTest {
    private void run(String name) throws Throwable { MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodNativeFaultSourcePermitsTestChecks",name); }
    @Test void passthroughNativeFutureFailureAbortsRemovedFinishedScopeBeforeReturning() throws Throwable { run("passthroughNativeFutureFailureAbortsRemovedFinishedScopeBeforeReturning"); }
    @Test void gatedNativeFutureFailureRetainsOriginalFailedPayloadButReleasesSourcePermits() throws Throwable { run("gatedNativeFutureFailureRetainsOriginalFailedPayloadButReleasesSourcePermits"); }
    @Test void synchronousNativeWriteThrowNotifiesOutsideOriginalWorkerMonitor() throws Throwable { run("synchronousNativeWriteThrowNotifiesOutsideOriginalWorkerMonitor"); }
    @Test void nullNativeWriteFutureFailsClosedAndAbortsQueuedScope() throws Throwable { run("nullNativeWriteFutureFailsClosedAndAbortsQueuedScope"); }
    @Test void nativeBarrierFutureFailureNotifiesWithoutDrainingAnyNotificationQueue() throws Throwable { run("nativeBarrierFutureFailureNotifiesWithoutDrainingAnyNotificationQueue"); }
    @Test void synchronousNativeBarrierThrowAbortsBeforeItsDispatchReturns() throws Throwable { run("synchronousNativeBarrierThrowAbortsBeforeItsDispatchReturns"); }
    @Test void scopedFenceNativeFailureAbortsBeforeQueuedEpochCompletionRuns() throws Throwable { run("scopedFenceNativeFailureAbortsBeforeQueuedEpochCompletionRuns"); }
    @Test void badNativeEntityCaptureAbortsScopeAfterAllBridgeMonitorsExit() throws Throwable { run("badNativeEntityCaptureAbortsScopeAfterAllBridgeMonitorsExit"); }
    @Test void workerReplacementFaultFlushesOutsideStaticRegistryAndSessionLocks() throws Throwable { run("workerReplacementFaultFlushesOutsideStaticRegistryAndSessionLocks"); }
    @Test void openCapacityFaultFlushesOutsideOutermostStaticOpenMonitor() throws Throwable { run("openCapacityFaultFlushesOutsideOutermostStaticOpenMonitor"); }
    @Test void recordedUnflushedBridgeFaultDeniesReserveCommitAndLateValidator() throws Throwable { run("recordedUnflushedBridgeFaultDeniesReserveCommitAndLateValidator"); }
    @Test void validatorAlreadyEnteredCannotCommitPermitAfterNestedNativeFault() throws Throwable { run("validatorAlreadyEnteredCannotCommitPermitAfterNestedNativeFault"); }
    @Test void previouslyClaimedPermitSurvivesNativeFaultWhileQueuedSiblingFails() throws Throwable { run("previouslyClaimedPermitSurvivesNativeFaultWhileQueuedSiblingFails"); }
    @Test void twoWorkerFailuresKeepFirstFaultAndNotifyEachOwnerTicketOnlyOnce() throws Throwable { run("twoWorkerFailuresKeepFirstFaultAndNotifyEachOwnerTicketOnlyOnce"); }
    @Test void concurrentNativeFailuresReturnOnlyAfterSharedOwnerWaitersAreFailed() throws Throwable { run("concurrentNativeFailuresReturnOnlyAfterSharedOwnerWaitersAreFailed"); }
    @Test void secondNativeFaultCompletesScopeWhileFirstLockFreeNotificationIsParked() throws Throwable { run("secondNativeFaultCompletesScopeWhileFirstLockFreeNotificationIsParked"); }
    @Test void secondNativeFaultHelpsRemainingScopeEntriesWhileFirstFutureCallbackIsParked() throws Throwable { run("secondNativeFaultHelpsRemainingScopeEntriesWhileFirstFutureCallbackIsParked"); }
    @Test void locallyAbortedEnteredValidatorKeepsOnlyTicketForNativeFaultHelp() throws Throwable { run("locallyAbortedEnteredValidatorKeepsOnlyTicketForNativeFaultHelp"); }
    @Test void nestedOriginalWriteFaultRecordsImmediatelyButFlushesAfterWorkerMonitorExit() throws Throwable { run("nestedOriginalWriteFaultRecordsImmediatelyButFlushesAfterWorkerMonitorExit"); }
    @Test void nativeFaultDoesNotAbortAnotherSessionOrItsQueuedFinishedScope() throws Throwable { run("nativeFaultDoesNotAbortAnotherSessionOrItsQueuedFinishedScope"); }
    @Test void nativeFaultDrainsFull256TicketBudgetAndAllBytesSynchronously() throws Throwable { run("nativeFaultDrainsFull256TicketBudgetAndAllBytesSynchronously"); }
    @Test void failingObserverCannotPreventRemainingScopeAndTicketNotifications() throws Throwable { run("failingObserverCannotPreventRemainingScopeAndTicketNotifications"); }
    @Test void normalNativeSaveAndCloseDoNotPrematurelyFaultSourceOwner() throws Throwable { run("normalNativeSaveAndCloseDoNotPrematurelyFaultSourceOwner"); }
    @Test void newAuthorizationFromOldViewAfterNativeFaultCannotQueueOrForgePermission() throws Throwable { run("newAuthorizationFromOldViewAfterNativeFaultCannotQueueOrForgePermission"); }
    @Test void atomicCutPublishesOnlyMetadataBeforeAttachingAlreadyFailedNativeFence() throws Throwable { run("atomicCutPublishesOnlyMetadataBeforeAttachingAlreadyFailedNativeFence"); }
    @Test void captureAfterAtomicPublicationCannotReceivePermitBeforeActualFenceAck() throws Throwable { run("captureAfterAtomicPublicationCannotReceivePermitBeforeActualFenceAck"); }
}

class FoodNativeFaultSourcePermitsTestChecks {
    private static RegistryWrapper.WrapperLookup lookup;
    static void initializeRegistries() { SharedConstants.createGameVersion();Bootstrap.initialize();lookup=BuiltinRegistries.createWrapperLookup(); }

    private static final class Queue implements Executor {
        private final ArrayDeque<Runnable> tasks=new ArrayDeque<>();
        @Override public synchronized void execute(Runnable task){tasks.addLast(task);}
        synchronized int size(){return tasks.size();}
        void next(){Runnable task;synchronized(this){task=tasks.pollFirst();}assertNotNull(task,"Expected an actual queued continuation");task.run();}
        void until(BooleanSupplier condition){for(int i=0;i<1024&&!condition.getAsBoolean();i++)next();assertTrue(condition.getAsBoolean());}
        void drain(){for(int i=0;size()>0;i++){assertTrue(i<2048,"Unexpected unbounded redispatch");next();}}
    }
    private static final class NativeWorker implements FoodSaveAdmissionBridge.NativeWorker {
        final List<NbtCompound> actual=new ArrayList<>();
        int syncs;
        CompletableFuture<Void> write=CompletableFuture.completedFuture(null),sync=CompletableFuture.completedFuture(null);
        RuntimeException writeError,syncError;
        boolean nullWrite;
        Runnable insideWrite;
        @Override public CompletableFuture<Void> jev$admissionOriginalSet(ChunkPos pos,NbtCompound nbt){
            return FoodSaveAdmissionBridge.bypass(this,FoodSaveAdmissionBridge.Operation.WRITE,()->{
                assertNull(FoodSaveAdmissionBridge.interceptSet(this,pos,nbt));
                if(insideWrite!=null)insideWrite.run();
                if(writeError!=null)throw writeError;
                actual.add(nbt==null?null:nbt.copy());return nullWrite?null:write;
            });
        }
        @Override public CompletableFuture<Void> jev$admissionOriginalBarrier(boolean force){
            return FoodSaveAdmissionBridge.bypass(this,FoodSaveAdmissionBridge.Operation.BARRIER,()->{
                assertNull(FoodSaveAdmissionBridge.interceptBarrier(this,force));syncs++;
                if(syncError!=null)throw syncError;return sync;
            });
        }
    }
    private record Waiting(OrderedSaveAdmission.Capture capture,CompletionStage<OrderedSaveAdmission.Permit> permit,CompletionStage<?> writer) {}

    private static final class Harness {
        final Object serviceOwner=new Object();
        final Path root;
        final Queue nativeQueue=new Queue(),scopeQueue=new Queue();
        final FoodSourceRegistrationOwnerLifetime lifetime=new FoodSourceRegistrationOwnerLifetime();
        final FoodActiveResidentDeathTestFixture f;
        final FoodSourceBaselineRecoveryPolicy.Registration registration;
        final FoodSourceBaselineRegistrationScope oldView;
        final NativeWorker source=new NativeWorker(),other=new NativeWorker();
        final List<NativeWorker> workers=new ArrayList<>();
        final AtomicInteger validators=new AtomicInteger(),writers=new AtomicInteger(),completedNotices=new AtomicInteger();
        final AtomicReference<String> lockViolation=new AtomicReference<>();
        final AtomicReference<Waiting> lastBridgeWaiting=new AtomicReference<>();
        FoodSaveAdmissionBridge.Session session;
        FoodSourceBaselineRegistrationScope bridgeScope;
        FoodSourceBaselineRegistrationScope.CaptureValidator bridgeValidator;
        boolean delegateScope=true,strictEntities;
        Harness(boolean open) throws IOException {
            root=Files.createTempDirectory("jev-native-fault-permits-").toAbsolutePath();
            f=new FoodActiveResidentDeathTestFixture(lookup,1);f.applied();
            f.prepareDeath(f.committed.source(),f.parent.sourceAfterImage(),f.committed.target(),f.parent.targetAfterImage());
            var witness=UUID.randomUUID();var admission=UUID.randomUUID();
            f.recordSource(f.sourceSaved(witness,admission,7));f.recordAbsence(f.absence(8));f.recordSeal(f.seal(witness,admission));
            var parent=f.death.activeParent().sourceFinalReceipt();var slots=f.death.activeParent().sourceFinalImage().decodeStacks(lookup);
            slots.set(3,slots.get(3).copyWithCount(2));slots.set(21,new ItemStack(Items.OAK_PLANKS,3));
            var image=FoodInventoryImage.fromStacks(slots,lookup);var op=UUID.randomUUID();
            var baseline=FoodEndpointReceipt.create(f.journal,f.sourceId,parent.revision()+1,op,op,FoodEndpointReceipt.Phase.BASELINE,parent.headHash(),image.digest(),f.nextSequence());
            f.append(FoodTransactionWal.Kind.ANCHOR,op,null,new FoodEndpointAnchorRecord(baseline,image,f.sourceBirth).encode());
            registration=FoodSourceBaselineRecoveryPolicy.pending(f.index,f.sourceId.endpointId()).orElseThrow();
            f.append(FoodTransactionWal.Kind.ANCHOR_RETIRED,UUID.randomUUID(),null,registration.plan().encode());
            oldView=new FoodSourceBaselineRegistrationScope(registration,scopeQueue,lifetime);
            bridgeScope=oldView;
            oldView.beginInstall(0,CompletableFuture.completedFuture(null));oldView.closeAt(0);oldView.finish(f.index);
            var active=new LinkedHashMap<UUID,FoodSourceBaselineRegistrationScope>();active.put(f.sourceId.endpointId(),oldView);
            assertSame(oldView,active.remove(f.sourceId.endpointId()));assertTrue(active.isEmpty());
            register(source,"chunk");register(other,"entities");if(open)open();
        }
        void register(NativeWorker worker,String type){workers.add(worker);FoodSaveAdmissionBridge.register(worker,new StorageKey("test",World.OVERWORLD,type),root.resolve(type));}
        void open(){
            session=FoodSaveAdmissionBridge.open(serviceOwner,root,new FoodSaveAdmissionBridge.Authorizer(){
                @Override public CompletionStage<OrderedSaveAdmission.Permit> authorize(OrderedSaveAdmission.Capture c){throw new AssertionError("Capture must use frozen authority");}
                @Override public FoodSaveAdmissionBridge.Authorizer freeze(){
                    final boolean capturedDelegation=delegateScope;
                    final boolean capturedStrictEntities=strictEntities;
                    final var capturedScope=bridgeScope;
                    final FoodSourceBaselineRegistrationScope.CaptureValidator capturedValidator=bridgeValidator==null?Harness.this::validate:bridgeValidator;
                    return new FoodSaveAdmissionBridge.Authorizer(){
                        @Override public boolean requiresAdmission(String d,String type,int x,int z,NbtCompound nbt){return "chunk".equals(type)&&x==0&&z==0||capturedStrictEntities&&"entities".equals(type);}
                        @Override public CompletionStage<OrderedSaveAdmission.Permit> authorize(OrderedSaveAdmission.Capture c){
                            if(!capturedDelegation)return CompletableFuture.completedFuture(permit(c));
                            var p=capturedScope.authorize(c,capturedValidator);var writer=p.thenAccept(unused->writers.incrementAndGet());
                            observe(p);lastBridgeWaiting.set(new Waiting(c,p,writer));return p;
                        }
                    };
                }
            },lifetime,nativeQueue);
        }
        NbtCompound current(){return f.sourceChunk(registration.plan().receipt(),registration.plan().image());}
        OrderedSaveAdmission.Permit permit(OrderedSaveAdmission.Capture c){return OrderedSaveAdmission.Permit.forForced(c,f.index.sequence());}
        OrderedSaveAdmission.Permit validate(OrderedSaveAdmission.Capture c,boolean parent,FoodTransactionJournalIndex authority){
            validators.incrementAndGet();assertFalse(parent);assertSame(f.index,authority);
            var projection=FoodEndpointSnapshot.capture(c.owner().dimension(),c.owner().storageType(),c.chunk().x(),c.chunk().z(),c.payload(),false);
            assertEquals(1,projection.endpoints().size());var endpoint=projection.endpoints().getFirst();
            assertEquals(registration.plan().receipt(),endpoint.receipt());
            assertEquals(27,endpoint.image().size());assertEquals(registration.plan().image().digest(),endpoint.image().digest());
            assertArrayEquals(registration.plan().image().bytes(),endpoint.image().bytes(),"All canonical slots and item components must match, rather than image object identity");
            assertEquals(FoodInventoryImage.readCanonical(registration.plan().image().bytes(),FoodInventoryImage.MAX_BYTES),FoodInventoryImage.readCanonical(endpoint.image().bytes(),FoodInventoryImage.MAX_BYTES));
            assertNotEquals(FoodTransactionJournalIndex.SnapshotMatch.CONFLICT,authority.validateSnapshot(endpoint.receipt(),endpoint.image()));
            assertNotEquals(FoodTransactionJournalIndex.SnapshotMatch.UNKNOWN,authority.validateSnapshot(endpoint.receipt(),endpoint.image()));
            return permit(c);
        }
        OrderedSaveAdmission.Capture capture(){
            return capture(current());
        }
        OrderedSaveAdmission.Capture capture(NbtCompound raw){
            var gate=new OrderedSaveAdmission(new OrderedSaveAdmission.Owner(UUID.randomUUID(),"minecraft:overworld","chunk"),16,8*1024*1024,Runnable::run);
            return gate.submit(new OrderedSaveAdmission.Chunk(0,0),UUID.randomUUID(),OrderedSaveAdmission.Kind.SNAPSHOT,f.canonical(raw),c->new CompletableFuture<>(),c->CompletableFuture.completedFuture(null)).capture();
        }
        Waiting direct(){return direct(this::validate);}
        Waiting direct(FoodSourceBaselineRegistrationScope.CaptureValidator validator){
            var c=capture();var p=oldView.authorize(c,validator);var writer=p.thenAccept(unused->writers.incrementAndGet());observe(p);return new Waiting(c,p,writer);
        }
        Waiting throughBridge(){
            var saved=FoodSaveAdmissionBridge.interceptSet(source,new ChunkPos(0,0),current());
            nativeQueue.until(()->lastBridgeWaiting.get()!=null);assertFalse(saved.isDone());assertEquals(1,scopeQueue.size());
            var p=lastBridgeWaiting.get();assertFalse(p.permit.toCompletableFuture().isDone());return p;
        }
        void observe(CompletionStage<?> p){p.whenComplete((v,e)->{checkLocks();completedNotices.incrementAndGet();});}
        void checkLocks(){
            try{
                if(Thread.holdsLock(FoodSaveAdmissionBridge.class)||Thread.holdsLock(lifetime)||Thread.holdsLock(oldView))lockViolation.compareAndSet(null,"class/owner/scope");
                var actualSession=session==null?sessionForRoot(root):session;
                if(actualSession!=null){
                    if(Thread.holdsLock(actualSession))lockViolation.compareAndSet(null,"Session");
                    for(var binding:(List<?>)field(actualSession,"bindings"))if(Thread.holdsLock(binding))lockViolation.compareAndSet(null,"Binding");
                }
            }catch(Exception error){lockViolation.compareAndSet(null,"inspection: "+error);}
        }
        void assertAborted(Waiting w){
            failed(w.permit);failed(w.writer);assertEquals(0,lifetime.status().get("pending"));assertEquals(0L,lifetime.status().get("pendingBytes"));
            assertEquals(0,oldView.status().get("retained"));assertEquals(0L,oldView.status().get("retainedBytes"));assertNotNull(lifetime.failureCause());assertNull(lockViolation.get());
        }
        void assertNoLateWork(Waiting w){assertAborted(w);int before=validators.get();scopeQueue.drain();assertAborted(w);assertEquals(before,validators.get());assertEquals(0,writers.get());assertTrue(oldView.captureFor(w.capture.payload()).isEmpty());}
        CompletableFuture<Void> passthrough(NativeWorker worker){return FoodSaveAdmissionBridge.interceptSet(worker,new ChunkPos(9,9),new NbtCompound());}
    }
    private static Object field(Object object,String name) throws Exception {var f=object.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(object);}
    private static Object sessionForRoot(Path root) throws Exception {
        var registry=FoodSaveAdmissionBridge.class.getDeclaredField("SESSIONS");registry.setAccessible(true);
        for(var ref:(List<?>)registry.get(null)){var s=((WeakReference<?>)ref).get();if(s!=null&&root.equals(field(s,"root")))return s;}return null;
    }
    private static void failed(CompletionStage<?> stage){var f=stage.toCompletableFuture();assertTrue(f.isDone(),"Failure notification must not await a queue or Tick");assertTrue(f.isCompletedExceptionally());assertThrows(CompletionException.class,f::join);}
    private static void complete(CompletionStage<?> stage){var f=stage.toCompletableFuture();assertTrue(f.isDone());assertFalse(f.isCompletedExceptionally());f.join();}
    private static void await(CountDownLatch latch){try{assertTrue(latch.await(3,TimeUnit.SECONDS));}catch(InterruptedException e){Thread.currentThread().interrupt();throw new AssertionError(e);}}

    void passthroughNativeFutureFailureAbortsRemovedFinishedScopeBeforeReturning() throws Exception {
        var h=new Harness(true);var waiting=h.throughBridge();var nativeAck=new CompletableFuture<Void>();h.other.write=nativeAck;
        var saved=h.passthrough(h.other);assertEquals(1,h.other.actual.size());assertFalse(saved.isDone());int queued=h.scopeQueue.size();
        assertTrue(nativeAck.completeExceptionally(new IOException("private native failure")));h.assertAborted(waiting);failed(saved);
        assertEquals(queued,h.scopeQueue.size());assertEquals(0,h.validators.get());h.assertNoLateWork(waiting);
        assertThrows(IOException.class,()->FoodSaveAdmissionBridge.beforeNativeClose(h.other));
    }
    void gatedNativeFutureFailureRetainsOriginalFailedPayloadButReleasesSourcePermits() throws Exception {
        var h=new Harness(true);var waiting=h.direct();h.delegateScope=false;var raw=h.current();var before=FoodSaveAdmissionBridge.encode(raw);
        var nativeAck=new CompletableFuture<Void>();h.source.write=nativeAck;var saved=FoodSaveAdmissionBridge.interceptSet(h.source,new ChunkPos(0,0),raw);
        raw.putInt("xPos",99);h.nativeQueue.until(()->h.source.actual.size()==1);assertFalse(saved.isDone());
        assertTrue(nativeAck.completeExceptionally(new IOException("native gated failure")));h.assertAborted(waiting);failed(saved);
        var status=h.session.status().workers().stream().filter(w->w.storageType().equals("chunk")).findFirst().orElseThrow();
        assertEquals(1,status.admission().retainedCaptures());assertEquals((long)before.length,status.admission().retainedBytes());assertEquals(1,status.admission().poisonedChunks());
        assertArrayEquals(before,FoodSaveAdmissionBridge.encode(h.source.actual.getFirst()));
        assertThrows(IOException.class,()->FoodSaveAdmissionBridge.beforeNativeClose(h.source));h.assertNoLateWork(waiting);
    }
    void synchronousNativeWriteThrowNotifiesOutsideOriginalWorkerMonitor() throws Exception {
        var h=new Harness(true);var waiting=h.throughBridge();h.other.writeError=new IllegalStateException("private synchronous set failure");
        failed(h.passthrough(h.other));h.assertAborted(waiting);assertEquals(0,h.other.actual.size());assertEquals(0,h.validators.get());h.assertNoLateWork(waiting);
    }
    void nullNativeWriteFutureFailsClosedAndAbortsQueuedScope() throws Exception {
        var h=new Harness(true);var waiting=h.direct();h.other.nullWrite=true;failed(h.passthrough(h.other));h.assertAborted(waiting);h.assertNoLateWork(waiting);
        assertThrows(IOException.class,()->FoodSaveAdmissionBridge.beforeNativeClose(h.other));
    }
    void nativeBarrierFutureFailureNotifiesWithoutDrainingAnyNotificationQueue() throws Exception {
        var h=new Harness(true);var waiting=h.direct();var actualSync=new CompletableFuture<Void>();h.other.sync=actualSync;
        var barrier=FoodSaveAdmissionBridge.interceptBarrier(h.other,true);h.nativeQueue.until(()->h.other.syncs==1);assertFalse(barrier.isDone());
        int queued=h.scopeQueue.size();assertTrue(actualSync.completeExceptionally(new IOException("private sync failure")));
        h.assertAborted(waiting);assertEquals(queued,h.scopeQueue.size());assertEquals(0,h.validators.get());failed(barrier);h.assertNoLateWork(waiting);
    }
    void synchronousNativeBarrierThrowAbortsBeforeItsDispatchReturns() throws Exception {
        var h=new Harness(true);var waiting=h.direct();h.other.syncError=new IllegalStateException("private original barrier throw");
        var barrier=FoodSaveAdmissionBridge.interceptBarrier(h.other,true);h.nativeQueue.until(()->h.other.syncs==1);
        h.assertAborted(waiting);failed(barrier);assertEquals(0,h.validators.get());h.assertNoLateWork(waiting);
    }
    void scopedFenceNativeFailureAbortsBeforeQueuedEpochCompletionRuns() throws Exception {
        var h=new Harness(true);var waiting=h.direct();var actualSync=new CompletableFuture<Void>();h.other.sync=actualSync;
        var cut=h.session.fenceCaptureCut("minecraft:overworld","entities",9,9);h.nativeQueue.until(()->h.other.syncs==1);
        assertTrue(actualSync.completeExceptionally(new IOException("native scoped fence")));h.assertAborted(waiting);
        assertTrue(h.nativeQueue.size()>0,"Epoch bookkeeping is still queued; it cannot be the sole failure notifier");assertFalse(cut.completion().toCompletableFuture().isDone());
        assertEquals(0,h.validators.get());h.nativeQueue.drain();failed(cut.completion());h.assertNoLateWork(waiting);
    }
    void badNativeEntityCaptureAbortsScopeAfterAllBridgeMonitorsExit() throws Exception {
        var h=new Harness(true);var waiting=h.direct();h.strictEntities=true;
        failed(FoodSaveAdmissionBridge.interceptSet(h.other,new ChunkPos(0,0),new NbtCompound()));
        h.assertAborted(waiting);assertEquals("INVALID_ENTITY_NBT",h.session.status().firstFault().token());h.assertNoLateWork(waiting);
    }
    void workerReplacementFaultFlushesOutsideStaticRegistryAndSessionLocks() throws Exception {
        var h=new Harness(true);var waiting=h.direct();h.register(new NativeWorker(),"chunk");
        h.assertAborted(waiting);assertEquals("WORKER_REPLACED_OR_CAPACITY",h.session.status().firstFault().token());assertEquals(0,h.validators.get());h.assertNoLateWork(waiting);
    }
    void openCapacityFaultFlushesOutsideOutermostStaticOpenMonitor() throws Exception {
        var h=new Harness(false);var waiting=h.direct();for(int i=0;i<15;i++)h.register(new NativeWorker(),"extra-"+i);
        assertEquals(17,h.workers.size());h.open();h.assertAborted(waiting);assertEquals("WORKER_REPLACED_OR_CAPACITY",h.session.status().firstFault().token());h.assertNoLateWork(waiting);
    }
    void recordedUnflushedBridgeFaultDeniesReserveCommitAndLateValidator() throws Exception {
        var h=new Harness(true);var waiting=h.direct();var notice=new AtomicInteger();var ticket=h.lifetime.reserve(1,e->{h.checkLocks();notice.incrementAndGet();});
        try(var boundary=FoodSaveAdmissionBridge.enterFaultNotificationBoundary()){
            h.register(new NativeWorker(),"chunk");assertNotNull(h.session.status().firstFault());assertNotNull(h.lifetime.failureCause());
            assertFalse(waiting.permit.toCompletableFuture().isDone());assertEquals(2,h.lifetime.status().get("pending"));assertEquals(0,notice.get());
            assertThrows(IllegalStateException.class,()->h.lifetime.reserve(1,e->fail("No new reservation")));
            var claimed=new AtomicInteger();assertFalse(h.lifetime.commit(ticket,()->{claimed.incrementAndGet();return true;}));assertEquals(0,claimed.get());
            var threadFailure=new AtomicReference<Throwable>();var drained=new CountDownLatch(1);
            var concurrent=new Thread(()->{try{h.scopeQueue.drain();}catch(Throwable e){threadFailure.set(e);}finally{drained.countDown();}},"recorded-fault-old-scope-callback");
            concurrent.start();await(drained);concurrent.join(3000);assertFalse(concurrent.isAlive());assertNull(threadFailure.get());
            assertEquals(0,h.validators.get());assertFalse(waiting.permit.toCompletableFuture().isDone());assertEquals(0,notice.get());
        }
        h.assertAborted(waiting);assertEquals(1,notice.get());h.assertNoLateWork(waiting);
    }
    void validatorAlreadyEnteredCannotCommitPermitAfterNestedNativeFault() throws Exception {
        var h=new Harness(true);var inside=new AtomicInteger();
        var waiting=h.direct((c,parent,authority)->{
            inside.incrementAndGet();h.register(new NativeWorker(),"chunk");return h.permit(c);
        });
        h.scopeQueue.next();h.assertAborted(waiting);assertEquals(1,inside.get());assertEquals(0,h.writers.get());assertTrue(h.oldView.captureFor(waiting.capture.payload()).isEmpty());
    }
    void previouslyClaimedPermitSurvivesNativeFaultWhileQueuedSiblingFails() throws Exception {
        var h=new Harness(true);var success=h.direct();h.scopeQueue.next();complete(success.permit);complete(success.writer);assertEquals(1,h.writers.get());
        var pending=h.direct();assertFalse(pending.permit.toCompletableFuture().isDone());h.other.writeError=new IllegalStateException("after successful permission");failed(h.passthrough(h.other));
        h.assertAborted(pending);complete(success.permit);complete(success.writer);h.scopeQueue.drain();assertEquals(1,h.validators.get());assertEquals(1,h.writers.get());assertNull(h.lockViolation.get());
    }
    void twoWorkerFailuresKeepFirstFaultAndNotifyEachOwnerTicketOnlyOnce() throws Exception {
        var h=new Harness(true);var waiting=h.direct();var notice=new AtomicInteger();h.lifetime.reserve(1,e->{h.checkLocks();notice.incrementAndGet();});
        var sourceAck=new CompletableFuture<Void>();var otherAck=new CompletableFuture<Void>();h.source.write=sourceAck;h.other.write=otherAck;
        var source=h.passthrough(h.source);var other=h.passthrough(h.other);
        assertTrue(sourceAck.completeExceptionally(new IOException("first original native future")));h.assertAborted(waiting);var first=h.session.status().firstFault();var cause=h.lifetime.failureCause();assertEquals(1,notice.get());
        assertTrue(otherAck.completeExceptionally(new IOException("second original native future")));assertSame(first,h.session.status().firstFault());assertSame(cause,h.lifetime.failureCause());assertEquals(1,notice.get());
        assertTrue(h.session.status().failures()>=2);failed(source);failed(other);h.assertNoLateWork(waiting);
    }
    void concurrentNativeFailuresReturnOnlyAfterSharedOwnerWaitersAreFailed() throws Exception {
        var h=new Harness(true);var waiting=h.direct();var notices=new AtomicInteger();var firstNotice=new java.util.concurrent.atomic.AtomicBoolean();h.lifetime.reserve(1,e->{h.checkLocks();if(firstNotice.compareAndSet(false,true))notices.incrementAndGet();});
        var a=new CompletableFuture<Void>();var b=new CompletableFuture<Void>();h.source.write=a;h.other.write=b;
        var source=h.passthrough(h.source);var other=h.passthrough(h.other);var ready=new CountDownLatch(2);var start=new CountDownLatch(1);var done=new CountDownLatch(2);var problem=new AtomicReference<Throwable>();
        Runnable failA=()->{ready.countDown();await(start);try{assertTrue(a.completeExceptionally(new IOException("concurrent native A")));failed(waiting.permit);assertEquals(0,h.lifetime.status().get("pending"));}catch(Throwable e){problem.compareAndSet(null,e);}finally{done.countDown();}};
        Runnable failB=()->{ready.countDown();await(start);try{assertTrue(b.completeExceptionally(new IOException("concurrent native B")));failed(waiting.permit);assertEquals(0,h.lifetime.status().get("pending"));}catch(Throwable e){problem.compareAndSet(null,e);}finally{done.countDown();}};
        var one=new Thread(failA,"native-failure-A");var two=new Thread(failB,"native-failure-B");one.start();two.start();await(ready);start.countDown();await(done);one.join(3000);two.join(3000);
        assertFalse(one.isAlive());assertFalse(two.isAlive());assertNull(problem.get());h.assertAborted(waiting);assertEquals(1,notices.get());failed(source);failed(other);h.assertNoLateWork(waiting);
    }
    void secondNativeFaultCompletesScopeWhileFirstLockFreeNotificationIsParked() throws Exception {
        var h=new Harness(true);var parked=new CountDownLatch(1);var release=new CountDownLatch(1);var firstReturned=new CountDownLatch(1);var notices=new AtomicInteger();
        h.lifetime.reserve(1,e->{h.checkLocks();if(notices.incrementAndGet()==1){parked.countDown();await(release);}});
        // This real scope notification follows the deliberately parked observer.
        // A concurrent flush must still fail it, without joining the first observer.
        var waiting=h.direct();var a=new CompletableFuture<Void>();var b=new CompletableFuture<Void>();h.source.write=a;h.other.write=b;
        var source=h.passthrough(h.source);var other=h.passthrough(h.other);var problem=new AtomicReference<Throwable>();
        var firstThread=new Thread(()->{try{assertTrue(a.completeExceptionally(new IOException("first actual native callback")));}catch(Throwable e){problem.set(e);}finally{firstReturned.countDown();}},"parked-first-native-fault");
        firstThread.start();
        try{
            await(parked);assertFalse(waiting.permit.toCompletableFuture().isDone());assertFalse(firstReturned.await(0,TimeUnit.MILLISECONDS));
            var originalFault=h.session.status().firstFault();var cause=h.lifetime.failureCause();assertNotNull(originalFault);assertNotNull(cause);
            assertTrue(b.completeExceptionally(new IOException("second actual native callback")));
            h.assertAborted(waiting);assertFalse(firstReturned.await(0,TimeUnit.MILLISECONDS));assertSame(originalFault,h.session.status().firstFault());assertSame(cause,h.lifetime.failureCause());
            assertEquals(1,h.completedNotices.get(),"The outward scope future is settled only once even if its abort notification is retried");assertEquals(0,h.validators.get());
        }finally{release.countDown();await(firstReturned);firstThread.join(3000);}
        assertFalse(firstThread.isAlive());assertNull(problem.get());failed(source);failed(other);h.assertNoLateWork(waiting);assertNull(h.lockViolation.get());
    }
    void nestedOriginalWriteFaultRecordsImmediatelyButFlushesAfterWorkerMonitorExit() throws Exception {
        var h=new Harness(true);var waiting=h.direct();h.strictEntities=true;var entered=new AtomicInteger();
        h.source.insideWrite=()->{
            entered.incrementAndGet();
            try{assertTrue(((List<?>)field(h.session,"bindings")).stream().anyMatch(Thread::holdsLock),"Original set is invoked under its Binding monitor");}catch(Exception e){throw new AssertionError(e);}
            failed(FoodSaveAdmissionBridge.interceptSet(h.other,new ChunkPos(0,0),new NbtCompound()));
            assertNotNull(h.lifetime.failureCause());assertFalse(waiting.permit.toCompletableFuture().isDone());assertEquals(1,h.lifetime.status().get("pending"));
            h.scopeQueue.drain();assertEquals(0,h.validators.get());assertFalse(waiting.permit.toCompletableFuture().isDone());
        };
        // The already-entered original call may acknowledge normally; a later fence
        // must still fail. This does not claim that an in-flight native write is undone.
        complete(h.passthrough(h.source));assertEquals(1,entered.get());h.assertAborted(waiting);assertNull(h.lockViolation.get());
        failed(FoodSaveAdmissionBridge.interceptBarrier(h.source,true));h.assertNoLateWork(waiting);
    }
    void secondNativeFaultHelpsRemainingScopeEntriesWhileFirstFutureCallbackIsParked() throws Exception {
        var h=new Harness(true);var first=h.direct();var second=h.direct();assertEquals(2,h.scopeQueue.size());assertEquals(2,h.lifetime.status().get("pending"));
        var parked=new CountDownLatch(1);var release=new CountDownLatch(1);var firstReturned=new CountDownLatch(1);var firstCallbacks=new AtomicInteger();var secondCallbacks=new AtomicInteger();
        first.permit.whenComplete((v,e)->{h.checkLocks();firstCallbacks.incrementAndGet();parked.countDown();await(release);});
        second.permit.whenComplete((v,e)->{h.checkLocks();secondCallbacks.incrementAndGet();});
        var a=new CompletableFuture<Void>();var b=new CompletableFuture<Void>();h.source.write=a;h.other.write=b;
        var source=h.passthrough(h.source);var other=h.passthrough(h.other);var problem=new AtomicReference<Throwable>();
        var thread=new Thread(()->{try{assertTrue(a.completeExceptionally(new IOException("first original native failure")));}catch(Throwable e){problem.set(e);}finally{firstReturned.countDown();}},"parked-scope-outward-failure-callback");
        thread.start();
        try{
            await(parked);failed(first.permit);assertFalse(second.permit.toCompletableFuture().isDone());assertEquals(1,firstCallbacks.get());assertEquals(0,secondCallbacks.get());
            assertTrue(b.completeExceptionally(new IOException("second original native failure")));
            // These are the scope-owned decisions. User-derived dependents of the
            // first future may remain inside their own parked callback until released.
            failed(first.permit);h.assertAborted(second);assertEquals(1,firstCallbacks.get());assertEquals(1,secondCallbacks.get());
            assertFalse(firstReturned.await(0,TimeUnit.MILLISECONDS));assertEquals(0,h.validators.get());assertEquals(0,h.writers.get());assertEquals(2,h.scopeQueue.size());assertNull(h.lockViolation.get());
        }finally{release.countDown();await(firstReturned);thread.join(3000);}
        assertFalse(thread.isAlive());assertNull(problem.get());failed(source);failed(other);h.assertAborted(first);h.assertAborted(second);
        h.scopeQueue.drain();assertEquals(0,h.validators.get());assertEquals(0,h.writers.get());assertEquals(1,firstCallbacks.get());assertEquals(1,secondCallbacks.get());assertEquals(2,h.completedNotices.get());assertNull(h.lockViolation.get());
    }
    void nativeFaultDoesNotAbortAnotherSessionOrItsQueuedFinishedScope() throws Exception {
        var h=new Harness(true);var other=new Harness(true);var a=h.direct();var b=other.direct();
        h.other.writeError=new IllegalStateException("isolated native owner failure");failed(h.passthrough(h.other));h.assertAborted(a);
        assertNull(other.lifetime.failureCause());assertNull(other.session.status().firstFault());assertFalse(b.permit.toCompletableFuture().isDone());assertEquals(1,other.lifetime.status().get("pending"));
        other.scopeQueue.next();complete(b.permit);complete(b.writer);assertEquals(1,other.validators.get());assertEquals(1,other.writers.get());assertEquals(0,other.lifetime.status().get("pending"));assertNull(other.lockViolation.get());
    }
    void locallyAbortedEnteredValidatorKeepsOnlyTicketForNativeFaultHelp() throws Exception {
        var h=new Harness(true);
        var scope=new FoodSourceBaselineRegistrationScope(h.registration,h.scopeQueue,h.lifetime);
        scope.beginInstall(1,new CompletableFuture<>());
        var capture=h.capture(h.f.sourceChunk(h.registration.parent(),h.registration.plan().image()));
        var validatorEntered=new CountDownLatch(1);var returnValidator=new CountDownLatch(1);var validatorReturned=new CountDownLatch(1);
        var abortParked=new CountDownLatch(1);var releaseAbort=new CountDownLatch(1);var abortReturned=new CountDownLatch(1);
        var outward=new AtomicReference<CompletionStage<OrderedSaveAdmission.Permit>>();var problem=new AtomicReference<Throwable>();var validations=new AtomicInteger();var completed=new AtomicInteger();
        // Observe only the real dependency failure. No private permit future is
        // completed by the test, and there is exactly one owner ticket to find.
        ((CompletionStage<?>)field(scope,"initialFence")).whenComplete((v,e)->{
            h.checkLocks();if(Thread.holdsLock(scope))h.lockViolation.set("local scope abort completed dependency under scope monitor");
            abortParked.countDown();await(releaseAbort);
        });
        var originalNative=new CompletableFuture<Void>();h.other.write=originalNative;var nativeSaved=h.passthrough(h.other);
        var validatorThread=new Thread(()->{
            try{outward.set(scope.authorize(capture,(c,parent,authority)->{
                validations.incrementAndGet();assertTrue(parent);assertNull(authority);validatorEntered.countDown();await(returnValidator);return h.permit(c);
            }));}catch(Throwable e){problem.compareAndSet(null,e);}finally{validatorReturned.countDown();}
        },"entered-validator-before-local-abort");
        var localAbort=new IllegalStateException("local abort before entered validator claims success");
        var abortThread=new Thread(()->{try{scope.abort(localAbort);}catch(Throwable e){problem.compareAndSet(null,e);}finally{abortReturned.countDown();}},"parked-local-scope-abort");
        validatorThread.start();
        try{
            await(validatorEntered);assertEquals(1,h.lifetime.status().get("pending"));abortThread.start();await(abortParked);
            assertEquals(0,scope.status().get("retained"));assertNull(h.lifetime.failureCause());assertFalse(abortReturned.await(0,TimeUnit.MILLISECONDS));
            returnValidator.countDown();await(validatorReturned);assertNull(problem.get());assertNotNull(outward.get());
            assertFalse(outward.get().toCompletableFuture().isDone());assertEquals(1,h.lifetime.status().get("pending"),"A false local claim must retain the only ticket until its failure notification completes");
            var writer=outward.get().thenAccept(p->h.writers.incrementAndGet());outward.get().whenComplete((v,e)->{h.checkLocks();if(Thread.holdsLock(scope))h.lockViolation.set("native helper completed result under scope monitor");completed.incrementAndGet();});
            assertTrue(originalNative.completeExceptionally(new IOException("actual native failure during local notification")));
            failed(outward.get());failed(writer);failed(nativeSaved);assertEquals(0,h.lifetime.status().get("pending"));assertEquals(0L,h.lifetime.status().get("pendingBytes"));
            assertEquals(0,scope.status().get("retained"));assertEquals(0L,scope.status().get("retainedBytes"));assertEquals(1,completed.get());assertEquals(1,validations.get());assertEquals(0,h.writers.get());
            assertFalse(abortReturned.await(0,TimeUnit.MILLISECONDS));assertTrue(scope.captureFor(capture.payload()).isEmpty());assertNull(h.lockViolation.get());
        }finally{
            returnValidator.countDown();releaseAbort.countDown();
            if(abortThread.getState()!=Thread.State.NEW){await(abortReturned);abortThread.join(3000);}
            await(validatorReturned);validatorThread.join(3000);
        }
        assertFalse(validatorThread.isAlive());assertFalse(abortThread.isAlive());assertNull(problem.get());failed(outward.get());assertEquals(1,completed.get());h.scopeQueue.drain();assertEquals(1,validations.get());assertEquals(0,h.writers.get());
    }
    void atomicCutPublishesOnlyMetadataBeforeAttachingAlreadyFailedNativeFence() throws Exception {
        var h=new Harness(true);var scope=new FoodSourceBaselineRegistrationScope(h.registration,h.scopeQueue,h.lifetime);
        h.bridgeScope=scope;
        var entered=new CountDownLatch(1);var release=new CountDownLatch(1);var returned=new CountDownLatch(1);
        var actualCapture=new AtomicReference<OrderedSaveAdmission.Capture>();var problem=new AtomicReference<Throwable>();
        h.bridgeValidator=(c,parent,authority)->{
            assertFalse(parent);assertNull(authority);actualCapture.set(c);entered.countDown();await(release);return h.permit(c);
        };
        var nativeAck=new CompletableFuture<Void>();h.other.write=nativeAck;var otherSaved=h.passthrough(h.other);
        var sourceSaved=FoodSaveAdmissionBridge.interceptSet(h.source,new ChunkPos(0,0),h.current());
        var dispatcher=new Thread(()->{try{h.nativeQueue.next();}catch(Throwable error){problem.compareAndSet(null,error);}finally{returned.countDown();}},"actual-capture-awaiting-atomic-cut");
        dispatcher.start();
        try{
            await(entered);assertEquals(1,h.lifetime.status().get("pending"));
            final CompletableFuture<?> privateResult;
            synchronized(scope){
                var entries=(java.util.Set<?>)field(scope,"unresolved");assertEquals(1,entries.size());var pending=entries.iterator().next();
                assertSame(actualCapture.get(),field(pending,"capture"));privateResult=(CompletableFuture<?>)field(pending,"result");
            }
            var notifications=new AtomicInteger();var fenceAck=new AtomicInteger();
            // Read and observe the actual pending result; the fixture never
            // completes that private permit or substitutes a different capture.
            privateResult.whenComplete((v,e)->{h.checkLocks();if(Thread.holdsLock(scope))h.lockViolation.set("initial fence notification under scope monitor");notifications.incrementAndGet();});
            try(var deferredFault=FoodSaveAdmissionBridge.enterFaultNotificationBoundary()){
                assertTrue(nativeAck.completeExceptionally(new IOException("other worker failed before atomic source cut")));
                failed(otherSaved);assertNotNull(h.session.status().firstFault());assertNotNull(h.lifetime.failureCause());
                assertFalse(privateResult.isDone());assertNull(scope.failure());assertEquals(0,notifications.get());
                var cuts=h.session.fenceCaptureCutsAndPublish(List.of(h.f.sourceRoute),published->{
                    try{
                        var bindings=(List<?>)field(h.session,"bindings");assertEquals(1,bindings.stream().filter(Thread::holdsLock).count());
                        var cut=published.getFirst();failed(cut.completion());assertEquals(actualCapture.get().sequence(),cut.gateCaptureSequence());
                        scope.recordInitialCut(cut.gateCaptureSequence());
                        assertFalse(privateResult.isDone(),"Pure publication cannot complete a permit while Binding is held");
                        assertNull(scope.failure());assertEquals(0,notifications.get());assertEquals(0,fenceAck.get());
                    }catch(Exception error){throw new AssertionError(error);}
                });
                h.checkLocks();assertNull(h.lockViolation.get());assertFalse(privateResult.isDone());
                var cut=cuts.getFirst();scope.attachInitialFence(cut.completion());
                cut.completion().whenComplete((v,e)->{h.checkLocks();assertNotNull(e);fenceAck.incrementAndGet();});
                failed(privateResult);assertEquals(1,notifications.get());assertEquals(1,fenceAck.get());assertNull(h.lockViolation.get());
                assertEquals(0,scope.status().get("retained"));assertEquals(0L,scope.status().get("retainedBytes"));
                assertEquals(0,h.lifetime.status().get("pending"));assertEquals(0L,h.lifetime.status().get("pendingBytes"));
                assertTrue(scope.captureFor(actualCapture.get().payload()).isEmpty());assertEquals(0,h.writers.get());assertTrue(h.source.actual.isEmpty());
            }
        }finally{release.countDown();await(returned);dispatcher.join(3000);}
        assertFalse(dispatcher.isAlive());assertNull(problem.get());assertNotNull(h.lastBridgeWaiting.get());
        failed(h.lastBridgeWaiting.get().permit());failed(h.lastBridgeWaiting.get().writer());failed(sourceSaved);
        h.scopeQueue.drain();h.nativeQueue.drain();assertEquals(0,h.writers.get());assertTrue(h.source.actual.isEmpty());assertNull(h.lockViolation.get());
    }
    void captureAfterAtomicPublicationCannotReceivePermitBeforeActualFenceAck() throws Exception {
        var h=new Harness(true);var scope=new FoodSourceBaselineRegistrationScope(h.registration,h.scopeQueue,h.lifetime);
        h.bridgeScope=scope;
        h.bridgeValidator=(c,parent,authority)->{h.validators.incrementAndGet();assertFalse(parent);assertNull(authority);return h.permit(c);};
        var realBarrier=new CompletableFuture<Void>();h.source.sync=realBarrier;
        var cuts=h.session.fenceCaptureCutsAndPublish(List.of(h.f.sourceRoute),published->{
            try{
                assertEquals(1,((List<?>)field(h.session,"bindings")).stream().filter(Thread::holdsLock).count());
                var cut=published.getFirst();assertEquals(0L,cut.gateCaptureSequence());scope.recordInitialCut(cut.gateCaptureSequence());
                assertFalse(cut.completion().toCompletableFuture().isDone());assertFalse((boolean)scope.status().get("initialFenceDone"));
            }catch(Exception error){throw new AssertionError(error);}
        });
        var cut=cuts.getFirst();var sourceSaved=FoodSaveAdmissionBridge.interceptSet(h.source,new ChunkPos(0,0),h.current());
        h.nativeQueue.until(()->h.lastBridgeWaiting.get()!=null);
        var waiting=h.lastBridgeWaiting.get();assertTrue(waiting.capture().sequence()>cut.gateCaptureSequence());
        assertFalse(waiting.permit().toCompletableFuture().isDone());assertEquals(0,h.validators.get());assertEquals(0,h.writers.get());
        h.nativeQueue.until(()->h.source.syncs>0);
        assertEquals(1,h.source.syncs,"The original native barrier must really be outstanding");
        assertFalse(realBarrier.isDone());assertFalse(cut.completion().toCompletableFuture().isDone());
        assertFalse(waiting.permit().toCompletableFuture().isDone());assertEquals(0,h.validators.get());assertEquals(0,h.writers.get());
        assertEquals(0,h.scopeQueue.size());assertTrue(h.source.actual.isEmpty());
        var ack=new AtomicInteger();scope.attachInitialFence(cut.completion());
        cut.completion().whenComplete((v,e)->{h.checkLocks();assertNull(e);ack.incrementAndGet();});
        assertFalse(waiting.permit().toCompletableFuture().isDone());assertEquals(0,h.scopeQueue.size());assertEquals(0,ack.get());
        assertTrue(realBarrier.complete(null));h.nativeQueue.until(()->cut.completion().toCompletableFuture().isDone());
        complete(cut.completion());assertEquals(1,ack.get());assertEquals(1,h.scopeQueue.size());
        assertFalse(waiting.permit().toCompletableFuture().isDone(),"Only the real ACK may enqueue subsequent validation");
        h.scopeQueue.next();complete(waiting.permit());complete(waiting.writer());h.nativeQueue.until(sourceSaved::isDone);complete(sourceSaved);
        assertEquals(1,h.validators.get());assertEquals(1,h.writers.get());assertEquals(1,h.source.actual.size());
        assertArrayEquals(h.f.canonical(h.current()),h.f.canonical(h.source.actual.getFirst()));
        assertEquals(0,h.lifetime.status().get("pending"));assertEquals(0L,h.lifetime.status().get("pendingBytes"));
        assertTrue(scope.captureFor(waiting.capture().payload()).isPresent());assertNull(h.lifetime.failureCause());assertNull(scope.failure());assertNull(h.lockViolation.get());
    }
    void nativeFaultDrainsFull256TicketBudgetAndAllBytesSynchronously() throws Exception {
        var h=new Harness(true);var waiting=h.direct();var notices=new AtomicInteger();long bytes=(long)waiting.capture.payload().length;
        for(int i=0;i<254;i++){h.lifetime.reserve(1,e->{h.checkLocks();notices.incrementAndGet();});bytes++;}
        h.lifetime.reserve(FoodSourceRegistrationOwnerLifetime.MAX_BYTES-bytes,e->{h.checkLocks();notices.incrementAndGet();});
        assertEquals(256,h.lifetime.status().get("pending"));assertEquals(FoodSourceRegistrationOwnerLifetime.MAX_BYTES,h.lifetime.status().get("pendingBytes"));assertThrows(IllegalStateException.class,()->h.lifetime.reserve(0,e->{}));
        h.other.writeError=new IllegalStateException("native capacity-wide abort");failed(h.passthrough(h.other));h.assertAborted(waiting);assertEquals(255,notices.get());h.assertNoLateWork(waiting);
    }
    void failingObserverCannotPreventRemainingScopeAndTicketNotifications() throws Exception {
        var h=new Harness(true);h.lifetime.reserve(1,e->{throw new IllegalStateException("failed observer must not interrupt fanout");});
        var waiting=h.direct();var notices=new AtomicInteger();h.lifetime.reserve(1,e->{h.checkLocks();notices.incrementAndGet();});
        h.other.writeError=new IllegalStateException("actual native failure");failed(h.passthrough(h.other));h.assertAborted(waiting);assertEquals(1,notices.get());h.assertNoLateWork(waiting);
    }
    void normalNativeSaveAndCloseDoNotPrematurelyFaultSourceOwner() throws Exception {
        var h=new Harness(true);var waiting=h.direct();complete(h.passthrough(h.other));
        var barrier=FoodSaveAdmissionBridge.interceptBarrier(h.other,true);h.nativeQueue.until(barrier::isDone);complete(barrier);
        FoodSaveAdmissionBridge.beforeNativeClose(h.other);FoodSaveAdmissionBridge.afterNativeClose(h.other);
        assertNull(h.session.status().firstFault());assertNull(h.lifetime.failureCause());assertFalse(waiting.permit.toCompletableFuture().isDone());assertEquals(1,h.lifetime.status().get("pending"));
        h.scopeQueue.next();complete(waiting.permit);complete(waiting.writer);assertEquals(0,h.lifetime.status().get("pending"));assertEquals(1,h.validators.get());assertNull(h.lockViolation.get());
        complete(h.passthrough(h.source));var sourceBarrier=FoodSaveAdmissionBridge.interceptBarrier(h.source,true);h.nativeQueue.until(sourceBarrier::isDone);complete(sourceBarrier);
        FoodSaveAdmissionBridge.beforeNativeClose(h.source);FoodSaveAdmissionBridge.afterNativeClose(h.source);h.session.releaseAfterNativeClose();assertNull(h.lifetime.failureCause());
    }
    void newAuthorizationFromOldViewAfterNativeFaultCannotQueueOrForgePermission() throws Exception {
        var h=new Harness(true);var old=h.direct();h.other.writeError=new IllegalStateException("native terminal before later authorization");failed(h.passthrough(h.other));h.assertAborted(old);
        int queued=h.scopeQueue.size();var late=h.direct();failed(late.permit);failed(late.writer);assertEquals(queued,h.scopeQueue.size());assertEquals(0,h.lifetime.status().get("pending"));
        assertFalse(late.permit.toCompletableFuture().complete(h.permit(late.capture)),"A public future copy cannot change the failed private decision");failed(late.permit);
        h.scopeQueue.drain();assertEquals(0,h.validators.get());assertEquals(0,h.writers.get());assertNull(h.lockViolation.get());
    }
}
