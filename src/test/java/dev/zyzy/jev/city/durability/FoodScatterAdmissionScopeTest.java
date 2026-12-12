package dev.zyzy.jev.city.durability;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static dev.zyzy.jev.city.durability.OrderedSaveAdmission.*;
import static dev.zyzy.jev.city.durability.FoodScatterAdmissionScope.*;

class FoodScatterAdmissionScopeTest {
    private static final FoodEndpointSaveWitness.Route SOURCE=new FoodEndpointSaveWitness.Route("minecraft:overworld","chunk",0,0);
    private static final FoodEndpointSaveWitness.Route CHILD=new FoodEndpointSaveWitness.Route("minecraft:overworld","entities",0,0);
    private final FoodSourceRegistrationOwnerLifetime owner=new FoodSourceRegistrationOwnerLifetime();
    private final List<Runnable> timers=new ArrayList<>();
    private final AtomicLong clock=new AtomicLong();
    private FoodScatterAdmissionScope scope(Executor executor){
        var scope=new FoodScatterAdmissionScope(UUID.randomUUID(),UUID.randomUUID(),Set.of(SOURCE,CHILD),owner,executor,(task,delay)->timers.add(task),clock::get);
        scope.recordInitialCuts(Map.of(SOURCE,0L,CHILD,0L));return scope;
    }
    private Submission submit(FoodScatterAdmissionScope scope,FoodEndpointSaveWitness.Route route,byte[] raw,long forced,AtomicInteger writes){
        var queue=new OrderedSaveAdmission(new Owner(UUID.randomUUID(),route.dimension(),route.storageType()),8,16L*1024*1024,Runnable::run);
        return queue.submit(new Chunk(route.chunkX(),route.chunkZ()),UUID.randomUUID(),raw.length==0?Kind.DELETION:Kind.SNAPSHOT,raw,
                c->scope.authorize(c,forced),c->{writes.incrementAndGet();return CompletableFuture.completedFuture(null);});
    }
    private static Throwable failure(CompletionStage<?> stage){
        Throwable cause=assertThrows(CompletionException.class,()->stage.toCompletableFuture().join());
        while(cause.getCause()!=null)cause=cause.getCause();return cause;
    }
    private static Policy waitPolicy(){return new Policy(0,false,(c,k,b)->Decision.waitForProof());}

    @Test void absentSourceKeepsOriginalKeyAndWaitsPreparedChildrenAndExactForcedIntent(){
        var scope=scope(Runnable::run);scope.publishPolicy(waitPolicy());scope.attachInitialFence(CompletableFuture.completedFuture(null));
        var writes=new AtomicInteger();var submission=submit(scope,SOURCE,new byte[0],11,writes);
        assertFalse(submission.completion().toCompletableFuture().isDone());assertEquals(0,writes.get());
        var pending=scope.pendingCaptures().getFirst();var original=pending.key();assertEquals(11,original.forcedJournalSequence());
        scope.publishPolicy(new Policy(20,false,(c,k,b)->Decision.waitForProof()));scope.refresh();assertEquals(0,writes.get());
        // A real owner's immutable map gets this entry only after the exact
        // LATE_SOURCE_NEGATIVE frame's force ACK, not merely PREPARED or proof.
        var forcedIntents=Map.of(original,25L);
        scope.publishPolicy(new Policy(20,true,(c,k,b)->new Decision(Mode.SOURCE,forcedIntents.get(k))));scope.refresh();
        submission.completion().toCompletableFuture().join();assertEquals(1,writes.get());assertTrue(scope.pendingCaptures().isEmpty());
        assertEquals(original,scope.captureFor(SOURCE,new byte[0]).orElseThrow().key());assertEquals(11,scope.captureKeys().getFirst().forcedJournalSequence());
        assertEquals(0,owner.status().get("pending"));
    }
    @Test void sourceCannotUseDecisionBeforeChildProof(){
        var scope=scope(Runnable::run);scope.publishPolicy(new Policy(20,false,(c,k,b)->new Decision(Mode.SOURCE,25)));
        scope.attachInitialFence(CompletableFuture.completedFuture(null));var writes=new AtomicInteger();
        var submission=submit(scope,SOURCE,new byte[0],11,writes);failure(submission.completion());assertEquals(0,writes.get());
        assertEquals(0,owner.status().get("pending"));
    }
    @Test void provisionalEntitiesCannotUseBaselineOrPrePreparedAuthority(){
        for(var mode:List.of(Mode.BASELINE,Mode.PROVISIONAL,Mode.FINAL)){
            var scope=scope(Runnable::run);scope.publishPolicy(new Policy(0,false,(c,k,b)->new Decision(mode,11)));
            scope.attachInitialFence(CompletableFuture.completedFuture(null));var writes=new AtomicInteger();
            failure(submit(scope,CHILD,new byte[]{1},11,writes).completion());assertEquals(0,writes.get());
        }
    }
    @Test void postCutParentIsNotOldPrefixButExplicitChunkBaselineCanDrain(){
        var rejected=scope(Runnable::run);rejected.publishPolicy(new Policy(0,false,(c,k,b)->new Decision(Mode.PREFIX,11)));
        var writes=new AtomicInteger();failure(submit(rejected,SOURCE,new byte[]{1},11,writes).completion());assertEquals(0,writes.get());
        var scope=scope(Runnable::run);scope.publishPolicy(new Policy(0,false,(c,k,b)->new Decision(Mode.BASELINE,12)));
        scope.attachInitialFence(CompletableFuture.completedFuture(null));submit(scope,SOURCE,new byte[]{2},11,writes).completion().toCompletableFuture().join();assertEquals(1,writes.get());
    }
    @Test void validatorRacingAtomicFinalOnlyCutCannotGrantOldFrozenProvisional(){
        var tasks=new ArrayDeque<Runnable>();var scope=scope(tasks::addLast);var first=new AtomicBoolean(true);var writes=new AtomicInteger();
        scope.publishPolicy(new Policy(20,false,(c,k,b)->{
            if(first.getAndSet(false))scope.recordFinalOnlyCuts(Map.of(CHILD,0L));
            return new Decision(Mode.PROVISIONAL,20);
        }));scope.attachInitialFence(CompletableFuture.completedFuture(null));
        var submission=submit(scope,CHILD,new byte[]{1},11,writes);assertEquals(1,tasks.size());
        tasks.removeFirst().run();assertFalse(submission.completion().toCompletableFuture().isDone());assertEquals(1,tasks.size());
        tasks.removeFirst().run();failure(submission.completion());assertEquals(0,writes.get());assertEquals(0,owner.status().get("pending"));
    }
    @Test void preCutProvisionalCanDrainButFinalCaptureDoesNotUseProvisionalException(){
        var tasks=new ArrayDeque<Runnable>();var scope=scope(tasks::addLast);scope.publishPolicy(new Policy(20,false,(c,k,b)->new Decision(Mode.PROVISIONAL,20)));
        scope.attachInitialFence(CompletableFuture.completedFuture(null));var writes=new AtomicInteger();
        var old=submit(scope,CHILD,new byte[]{1},11,writes);scope.recordFinalOnlyCuts(Map.of(CHILD,1L));
        while(!tasks.isEmpty())tasks.removeFirst().run();old.completion().toCompletableFuture().join();assertEquals(1,writes.get());
        scope.publishPolicy(new Policy(20,false,(c,k,b)->new Decision(Mode.FINAL,20)));scope.refresh();
        var fresh=submit(scope,CHILD,new byte[]{2},20,writes);while(!tasks.isEmpty())tasks.removeFirst().run();fresh.completion().toCompletableFuture().join();assertEquals(2,writes.get());
        assertThrows(IllegalStateException.class,()->scope.recordFinalOnlyCuts(Map.of(CHILD,2L)));
    }
    @Test void queuedPermitRechecksNewPolicyAfterValidationBeforeCommit(){
        var tasks=new ArrayDeque<Runnable>();var scope=scope(tasks::addLast);var replacement=new Policy(20,false,(c,k,b)->Decision.waitForProof());
        scope.publishPolicy(new Policy(20,false,(c,k,b)->{scope.publishPolicy(replacement);return new Decision(Mode.FINAL,20);}));
        scope.attachInitialFence(CompletableFuture.completedFuture(null));var writes=new AtomicInteger();var submission=submit(scope,CHILD,new byte[]{1},11,writes);
        tasks.removeFirst().run();tasks.removeFirst().run();assertEquals(0,writes.get());assertFalse(submission.completion().toCompletableFuture().isDone());
        scope.abort(new IllegalStateException("shutdown"));failure(submission.completion());
    }
    @Test void abortDuringValidatorRejectsWithoutFutureCompletionUnderScopeOrOwnerLocks(){
        var tasks=new ArrayDeque<Runnable>();var scope=scope(tasks::addLast);scope.publishPolicy(new Policy(20,false,(c,k,b)->{owner.abort(new IllegalStateException("native-fault"));return new Decision(Mode.FINAL,20);}));
        scope.attachInitialFence(CompletableFuture.completedFuture(null));var writes=new AtomicInteger();var submission=submit(scope,CHILD,new byte[]{1},11,writes);
        var callback=new AtomicBoolean();submission.completion().whenComplete((v,e)->{assertFalse(Thread.holdsLock(scope));assertFalse(Thread.holdsLock(owner));callback.set(true);});
        tasks.removeFirst().run();failure(submission.completion());assertTrue(callback.get());assertEquals(0,writes.get());assertEquals(0,owner.status().get("pending"));
    }
    @Test void nativeFailureStopsLateOldScopeEvenAfterAllTicketsCompleted(){
        var scope=scope(Runnable::run);scope.publishPolicy(new Policy(20,false,(c,k,b)->new Decision(Mode.FINAL,20)));scope.attachInitialFence(CompletableFuture.completedFuture(null));
        var writes=new AtomicInteger();submit(scope,CHILD,new byte[]{1},20,writes).completion().toCompletableFuture().join();assertEquals(0,owner.status().get("pending"));
        owner.recordFailure(new IllegalStateException("native-error"));failure(submit(scope,CHILD,new byte[]{2},20,writes).completion());assertEquals(1,writes.get());
    }
    @Test void sixteenPendingCapacityDoesNotLeakSharedOwnerTickets(){
        var scope=scope(Runnable::run);scope.publishPolicy(waitPolicy());var writes=new AtomicInteger();var accepted=new ArrayList<Submission>();
        for(int i=0;i<16;i++)accepted.add(submit(scope,CHILD,new byte[]{(byte)i},11,writes));
        failure(submit(scope,CHILD,new byte[]{99},11,writes).completion());assertEquals(16,scope.pendingCaptures().size());assertEquals(16,owner.status().get("pending"));
        scope.abort(new IllegalStateException("stop"));accepted.forEach(s->failure(s.completion()));assertEquals(0,owner.status().get("pending"));assertEquals(0,writes.get());
    }
    @Test void rawMemoryLimitIncludesPendingAndEvictsOnlyCompletedHistory(){
        var scope=scope(Runnable::run);scope.publishPolicy(waitPolicy());var writes=new AtomicInteger();var accepted=new ArrayList<Submission>();
        for(int i=0;i<4;i++)accepted.add(submit(scope,CHILD,new byte[2*1024*1024],11,writes));
        failure(submit(scope,CHILD,new byte[]{1},11,writes).completion());assertEquals(MAX_BYTES,scope.status().get("retainedBytes"));
        assertEquals(MAX_BYTES,owner.status().get("pendingBytes"));scope.abort(new IllegalStateException("stop"));
        accepted.forEach(s->failure(s.completion()));assertEquals(0L,scope.status().get("retainedBytes"));assertEquals(0L,owner.status().get("pendingBytes"));
    }
    @Test void pendingTimeoutAbortsAllButCompletedOldTimerNeverAbortsLaterCapture(){
        var scope=scope(Runnable::run);scope.publishPolicy(new Policy(20,false,(c,k,b)->new Decision(Mode.FINAL,20)));scope.attachInitialFence(CompletableFuture.completedFuture(null));
        var writes=new AtomicInteger();submit(scope,CHILD,new byte[]{1},20,writes).completion().toCompletableFuture().join();
        clock.set(TimeUnit.SECONDS.toNanos(10));scope.publishPolicy(new Policy(20,false,(c,k,b)->Decision.waitForProof()));var held=submit(scope,CHILD,new byte[]{2},20,writes);
        clock.set(TimeUnit.SECONDS.toNanos(60));timers.getFirst().run();assertNull(scope.failureCause());assertFalse(held.completion().toCompletableFuture().isDone());
        clock.set(TimeUnit.SECONDS.toNanos(70));
        timers.getLast().run();failure(held.completion());assertEquals(0,owner.status().get("pending"));assertEquals(1,writes.get());
    }
    @Test void exactRawLookupCannotAdoptForeignBytesOrRouteAndHistoryIsBounded(){
        var scope=scope(Runnable::run);scope.publishPolicy(new Policy(20,false,(c,k,b)->new Decision(Mode.FINAL,20)));scope.attachInitialFence(CompletableFuture.completedFuture(null));
        var writes=new AtomicInteger();for(int i=0;i<70;i++)submit(scope,CHILD,new byte[]{(byte)i},20,writes).completion().toCompletableFuture().join();
        assertEquals(1,timers.size());assertEquals(70,writes.get());assertEquals(64,scope.captureKeys().size());assertTrue(scope.captureFor(CHILD,new byte[]{0}).isEmpty());
        assertTrue(scope.captureFor(SOURCE,new byte[]{69}).isEmpty());assertTrue(scope.captureFor(CHILD,new byte[]{100}).isEmpty());
        var actual=scope.captureFor(CHILD,new byte[]{69}).orElseThrow();assertEquals(actual.capture().owner().session(),actual.key().workerGeneration());assertEquals(actual.capture().digest(),actual.key().admissionDigest());
    }
    @Test void initialFenceFailureAndSuccessCompletionAlwaysLeaveOuterLocks(){
        var scope=scope(Runnable::run);scope.publishPolicy(waitPolicy());var fence=new CompletableFuture<Void>();scope.attachInitialFence(fence);
        var writes=new AtomicInteger();var held=submit(scope,CHILD,new byte[]{1},11,writes);var observed=new AtomicBoolean();
        held.completion().whenComplete((v,e)->{assertFalse(Thread.holdsLock(scope));assertFalse(Thread.holdsLock(owner));observed.set(true);});
        fence.completeExceptionally(new IllegalStateException("native-fence-failed"));failure(held.completion());assertTrue(observed.get());assertEquals(0,owner.status().get("pending"));
    }
    @Test void identicalRawIsNotAnAuthorityToSubstituteAnotherWorkerCapture(){
        var scope=scope(Runnable::run);scope.publishPolicy(new Policy(20,false,(c,k,b)->new Decision(Mode.FINAL,20)));scope.attachInitialFence(CompletableFuture.completedFuture(null));
        var writes=new AtomicInteger();var a=submit(scope,CHILD,new byte[]{1},20,writes);var b=submit(scope,CHILD,new byte[]{1},20,writes);
        a.completion().toCompletableFuture().join();b.completion().toCompletableFuture().join();
        var first=scope.captureFor(a.capture()).orElseThrow();var second=scope.captureFor(b.capture()).orElseThrow();
        assertNotEquals(first.key().workerGeneration(),second.key().workerGeneration());
        assertEquals(first,scope.captureFor(first.key().workerGeneration(),first.key().captureSequence(),CHILD,new byte[]{1}).orElseThrow());
        assertTrue(scope.captureFor(UUID.randomUUID(),first.key().captureSequence(),CHILD,new byte[]{1}).isEmpty());
    }
    @Test void preNativeOrdinaryRoutesDrainButRacingNativeStartRevokesOldPolicy(){
        var tasks=new ArrayDeque<Runnable>();var scope=scope(tasks::addLast);scope.attachInitialFence(CompletableFuture.completedFuture(null));
        var writes=new AtomicInteger();scope.publishPolicy(new Policy(0,false,(c,k,b)->new Decision(Mode.QUIET,11)));
        var ordinary=submit(scope,CHILD,new byte[]{1},11,writes);tasks.removeFirst().run();ordinary.completion().toCompletableFuture().join();assertEquals(1,writes.get());
        scope.publishPolicy(new Policy(0,false,(c,k,b)->{scope.publishPolicy(waitPolicy());return new Decision(Mode.QUIET,11);}));
        var raced=submit(scope,CHILD,new byte[]{2},11,writes);tasks.removeFirst().run();tasks.removeFirst().run();
        assertFalse(raced.completion().toCompletableFuture().isDone());assertEquals(1,writes.get());scope.abort(new IllegalStateException("stop"));failure(raced.completion());
    }
    @Test void quietIsOnlyPrePreparedEntityAuthorityAndNeverReleasesChunkAbsence(){
        for(var route:List.of(CHILD,SOURCE)){
            var scope=scope(Runnable::run);scope.publishPolicy(new Policy(20,false,(c,k,b)->new Decision(Mode.QUIET,20)));scope.attachInitialFence(CompletableFuture.completedFuture(null));
            var writes=new AtomicInteger();failure(submit(scope,route,new byte[0],11,writes).completion());assertEquals(0,writes.get());
        }
        var scope=scope(Runnable::run);scope.publishPolicy(new Policy(0,false,(c,k,b)->new Decision(Mode.QUIET,11)));scope.attachInitialFence(CompletableFuture.completedFuture(null));
        var writes=new AtomicInteger();submit(scope,CHILD,new byte[0],11,writes).completion().toCompletableFuture().join();assertEquals(1,writes.get());
        failure(submit(scope,SOURCE,new byte[0],11,writes).completion());assertEquals(1,writes.get());
    }
    @Test void observedHistoryRetainsExactOriginalCaptureAfterPermitAndIsImmutable(){
        var scope=scope(Runnable::run);scope.publishPolicy(waitPolicy());scope.attachInitialFence(CompletableFuture.completedFuture(null));
        var writes=new AtomicInteger();var original=submit(scope,CHILD,new byte[]{1},11,writes);
        var pending=scope.observedCaptures();assertEquals(1,pending.size());assertSame(original.capture(),pending.getFirst().capture());assertEquals(scope.pendingCaptures(),pending);
        scope.publishPolicy(new Policy(20,false,(c,k,b)->new Decision(Mode.PROVISIONAL,20)));scope.refresh();original.completion().toCompletableFuture().join();
        assertTrue(scope.pendingCaptures().isEmpty());assertSame(original.capture(),scope.observedCaptures().getFirst().capture());
        assertEquals(pending.getFirst().key(),scope.observedCaptures().getFirst().key());assertThrows(UnsupportedOperationException.class,()->scope.observedCaptures().clear());
    }
    @Test void explicitTransitionDrainsExactOldEntityCaptureWithoutRelabelingItsWatermark(){
        var scope=scope(Runnable::run);scope.publishPolicy(waitPolicy());scope.attachInitialFence(CompletableFuture.completedFuture(null));
        var writes=new AtomicInteger();var original=submit(scope,CHILD,new byte[]{1},11,writes);var old=scope.pendingCaptures().getFirst();
        // The immutable owner policy gets this exact key only after validating
        // actual cancellation plus the forced reconcile and retained final group.
        var eligible=Set.of(old.key());scope.publishPolicy(new Policy(20,false,(c,k,b)->eligible.contains(k)?new Decision(Mode.TRANSITION,25):Decision.waitForProof()));scope.refresh();
        original.completion().toCompletableFuture().join();assertEquals(1,writes.get());
        assertEquals(11,scope.captureFor(original.capture()).orElseThrow().key().forcedJournalSequence());assertEquals(old.key(),scope.observedCaptures().getFirst().key());
        var unproven=submit(scope,CHILD,new byte[]{2},11,writes);assertFalse(unproven.completion().toCompletableFuture().isDone());assertEquals(1,writes.get());
        scope.abort(new IllegalStateException("stop"));failure(unproven.completion());
    }
    @Test void transitionRequiresEntityRoutePreparedInitialFenceAndNonRegressingForcedAuthority(){
        for(int scenario=0;scenario<4;scenario++){
            var scope=scope(Runnable::run);long prepared=scenario==0?0:20;long forced=scenario==1?24:25;
            scope.publishPolicy(new Policy(prepared,false,(c,k,b)->new Decision(Mode.TRANSITION,forced)));
            if(scenario!=2)scope.attachInitialFence(CompletableFuture.completedFuture(null));
            var route=scenario==3?SOURCE:CHILD;var writes=new AtomicInteger();
            failure(submit(scope,route,new byte[]{1},25,writes).completion());assertEquals(0,writes.get());assertEquals(0,owner.status().get("pending"));
        }
    }
    @Test void transitionValidatorCannotOutliveTheOwnersNewFrozenDecision(){
        var tasks=new ArrayDeque<Runnable>();var scope=scope(tasks::addLast);scope.attachInitialFence(CompletableFuture.completedFuture(null));
        var current=new Policy(20,false,(c,k,b)->Decision.waitForProof());
        scope.publishPolicy(new Policy(20,false,(c,k,b)->{scope.publishPolicy(current);return new Decision(Mode.TRANSITION,25);}));
        var writes=new AtomicInteger();var original=submit(scope,CHILD,new byte[]{1},11,writes);tasks.removeFirst().run();tasks.removeFirst().run();
        assertFalse(original.completion().toCompletableFuture().isDone());assertEquals(0,writes.get());scope.abort(new IllegalStateException("stop"));failure(original.completion());
    }
    @Test void recoveryPrefixDrainsOnlyExactVerifiedOriginalChunkCaptureAndKeepsWatermark(){
        for(var raw:List.of(new byte[]{1},new byte[0])){
            var scope=scope(Runnable::run);scope.publishPolicy(waitPolicy());scope.attachInitialFence(CompletableFuture.completedFuture(null));
            var writes=new AtomicInteger();var original=submit(scope,SOURCE,raw,11,writes);var old=scope.pendingCaptures().getFirst();
            var exactVerified=Set.of(old.key());scope.publishPolicy(new Policy(20,false,(c,k,b)->exactVerified.contains(k)?new Decision(Mode.RECOVERY_PREFIX,25):Decision.waitForProof()));scope.refresh();
            original.completion().toCompletableFuture().join();assertEquals(1,writes.get());
            assertEquals(11,scope.captureFor(original.capture()).orElseThrow().key().forcedJournalSequence());
            assertEquals(old.key(),scope.observedCaptures().getFirst().key());
        }
    }
    @Test void recoveryPrefixRejectsEntitiesUnpreparedMissingFenceAndRegressingAuthority(){
        for(int scenario=0;scenario<4;scenario++){
            var scope=scope(Runnable::run);long prepared=scenario==0?0:20;long forced=scenario==1?24:25;
            scope.publishPolicy(new Policy(prepared,false,(c,k,b)->new Decision(Mode.RECOVERY_PREFIX,forced)));
            if(scenario!=2)scope.attachInitialFence(CompletableFuture.completedFuture(null));
            var route=scenario==3?CHILD:SOURCE;var writes=new AtomicInteger();
            failure(submit(scope,route,new byte[]{1},25,writes).completion());assertEquals(0,writes.get());assertEquals(0,owner.status().get("pending"));
        }
    }
}
