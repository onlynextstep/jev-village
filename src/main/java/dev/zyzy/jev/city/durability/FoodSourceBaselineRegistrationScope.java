package dev.zyzy.jev.city.durability;

import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.Executor;
import java.util.concurrent.ForkJoinPool;

/** Bounded permission lifetime. Native ordering and I/O remain owned by the existing bridge. */
public final class FoodSourceBaselineRegistrationScope {
    @FunctionalInterface public interface CaptureValidator {
        OrderedSaveAdmission.Permit apply(OrderedSaveAdmission.Capture capture, boolean parentPrefix, FoodTransactionJournalIndex finishedAuthority);
    }
    private final FoodSourceBaselineRecoveryPolicy.Registration registration;
    private final CompletableFuture<Void> initialFence=new CompletableFuture<>();
    private final CompletableFuture<FoodTransactionJournalIndex> finished=new CompletableFuture<>();
    private final Executor executor;
    private final FoodSourceRegistrationOwnerLifetime ownerLifetime;
    private static final class Pending {
        final OrderedSaveAdmission.Capture capture;final long size;
        final CompletableFuture<OrderedSaveAdmission.Permit> result=new CompletableFuture<>();
        boolean retain;
        Throwable rejection;
        FoodSourceRegistrationOwnerLifetime.Ticket ticket;
        Pending(OrderedSaveAdmission.Capture capture,long size){this.capture=capture;this.size=size;}
    }
    private final java.util.Set<Pending> unresolved=new java.util.LinkedHashSet<>();
    private final java.util.Set<Pending> notifying=new java.util.LinkedHashSet<>();
    private long notifyingBytes;
    private long retainedBytes,timerGeneration;private boolean timerArmed,initialFenceAttached;
    private volatile long initialCut=Long.MAX_VALUE,finalCut=Long.MAX_VALUE;
    private volatile String failure;
    private volatile Throwable failureCause;
    private final java.util.ArrayDeque<OrderedSaveAdmission.Capture> observed=new java.util.ArrayDeque<>();private long observedBytes;
    public FoodSourceBaselineRegistrationScope(FoodSourceBaselineRecoveryPolicy.Registration registration){this(registration,ForkJoinPool.commonPool(),new FoodSourceRegistrationOwnerLifetime());}
    public FoodSourceBaselineRegistrationScope(FoodSourceBaselineRecoveryPolicy.Registration registration,FoodSourceRegistrationOwnerLifetime ownerLifetime){this(registration,ForkJoinPool.commonPool(),ownerLifetime);}
    FoodSourceBaselineRegistrationScope(FoodSourceBaselineRecoveryPolicy.Registration registration,Executor executor){this(registration,executor,new FoodSourceRegistrationOwnerLifetime());}
    FoodSourceBaselineRegistrationScope(FoodSourceBaselineRecoveryPolicy.Registration registration,Executor executor,FoodSourceRegistrationOwnerLifetime ownerLifetime){this.registration=java.util.Objects.requireNonNull(registration);this.executor=java.util.Objects.requireNonNull(executor);this.ownerLifetime=java.util.Objects.requireNonNull(ownerLifetime);}
    public FoodSourceBaselineRecoveryPolicy.Registration registration(){return registration;}
    public CompletionStage<OrderedSaveAdmission.Permit> authorize(OrderedSaveAdmission.Capture c,CaptureValidator validator) {
        java.util.Objects.requireNonNull(c);java.util.Objects.requireNonNull(validator);
        var ownerError=ownerLifetime.failureCause();if(ownerError!=null){abort(ownerError);return failed(failureCause);}
        long size=c.payload().length;Pending pending=new Pending(c,size);long timer=0;boolean wasFinished;long startCut,endCut;
        // The private result is already successful before this diagnostic runs.
        // Publish to the bridge only after the observation, with no scope lock
        // held during completion of this dependent stage or its continuations.
        var published=pending.result.thenApply(permit->{synchronized(this){if(pending.retain&&failureCause==null)remember(pending.capture);}return permit;});
        synchronized(this){
            if(failureCause!=null)return failed(failureCause);
            if(unresolved.size()+notifying.size()>=16)return failed(new IllegalStateException("SOURCE_REGISTRATION_CAPTURE_CAPACITY"));
            if(size>8L*1024*1024-retainedBytes-notifyingBytes)return failed(new IllegalStateException("SOURCE_REGISTRATION_BYTE_CAPACITY"));
            unresolved.add(pending);retainedBytes+=size;wasFinished=finished.isDone();startCut=initialCut;endCut=finalCut;
            if(!timerArmed){timerArmed=true;timer=++timerGeneration;}
        }
        // Reserve outside the scope monitor. Owner callbacks can abort this scope
        // before attachment; the local recheck then releases the unattached ticket.
        try{
            var ticket=ownerLifetime.reserve(size,this::abort);boolean attached;
            synchronized(this){attached=failureCause==null&&unresolved.contains(pending);if(attached)pending.ticket=ticket;}
            if(!attached)ownerLifetime.release(ticket);
        }catch(RuntimeException rejected){var globalFailure=ownerLifetime.failureCause();if(globalFailure!=null)abort(globalFailure);else reject(pending,rejected);}
        if(timer!=0){long generation=timer;CompletableFuture.delayedExecutor(60,TimeUnit.SECONDS).execute(()->timeout(generation));}
        try {
            if(wasFinished)finished.whenComplete((index,error)->dispatch(pending,validator,false,index,error,false));
            else{
                boolean prefix=c.sequence()<=startCut;
                FoodSourceBaselineRecoveryPolicy.requireCapture(registration,c,prefix);
                boolean parent=FoodSourceBaselineRecoveryPolicy.isParentPrefix(registration,c);
                if(c.sequence()>endCut)finished.whenComplete((index,error)->dispatch(pending,validator,false,index,error,false));
                else if(prefix)validate(pending,validator,parent,null,true);
                else initialFence.whenComplete((v,error)->dispatch(pending,validator,false,null,error,true));
            }
        }catch(RuntimeException rejected){reject(pending,rejected);}
        return published.minimalCompletionStage();
    }
    private static CompletionStage<OrderedSaveAdmission.Permit> failed(Throwable error){return CompletableFuture.<OrderedSaveAdmission.Permit>failedFuture(error).minimalCompletionStage();}
    private void timeout(long generation){boolean reject;
        synchronized(this){if(!timerArmed||generation!=timerGeneration||failureCause!=null)return;timerArmed=false;reject=!finished.isDone()||!unresolved.isEmpty()||!notifying.isEmpty();}
        if(reject)abort(new IllegalStateException("SOURCE_REGISTRATION_TIMEOUT"));
    }
    private boolean live(Pending p){if(ownerLifetime.failureCause()!=null)return false;synchronized(this){return failureCause==null&&unresolved.contains(p);}}
    private void dispatch(Pending p,CaptureValidator validator,boolean parent,FoodTransactionJournalIndex authority,Throwable error,boolean retain){
        if(!live(p))return;
        if(error!=null){reject(p,error);return;}
        try{executor.execute(()->validate(p,validator,parent,authority,retain));}catch(RuntimeException rejected){reject(p,rejected);}
    }
    private void validate(Pending p,CaptureValidator validator,boolean parent,FoodTransactionJournalIndex authority,boolean retain){
        if(!live(p))return;
        final OrderedSaveAdmission.Permit permit;
        try{permit=validator.apply(p.capture,parent,authority);}catch(RuntimeException rejected){reject(p,rejected);return;}
        // Owner failure and success linearize under the owner short lock, then
        // local failure and success under the scope short lock in that order.
        // A success claimed before abort is not revoked. A callback still in
        // that table when abort wins can never succeed or record a capture.
        var ticket=p.ticket;if(ticket==null)return;
        if(ownerLifetime.commitForScope(ticket,()->{synchronized(this){if(failureCause!=null||!unresolved.remove(p))return false;retainedBytes-=p.size;p.retain=retain;return true;}}))p.result.complete(permit);
    }
    private void reject(Pending p,Throwable error){boolean claimed;synchronized(this){claimed=unresolved.remove(p);if(claimed){retainedBytes-=p.size;p.rejection=error;notifying.add(p);notifyingBytes+=p.size;}}if(claimed)notifyFailure(p);}
    private void notifyFailure(Pending p){
        // Completing an already-failed CF is safe and helps its dependent
        // completions. Never wait for another notifier or complete under locks.
        try{p.result.completeExceptionally(p.rejection);}
        finally{
            if(p.ticket!=null)ownerLifetime.release(p.ticket);
            synchronized(this){if(notifying.remove(p))notifyingBytes-=p.size;}
        }
    }
    /** Pure publication under the bridge capture lock. New captures already
     * await initialFence; old prefix permits never depend on that fence. */
    public synchronized void recordInitialCut(long cut) {
        if(cut<0||initialCut!=Long.MAX_VALUE||failureCause!=null)throw new IllegalStateException("SOURCE_REGISTRATION_INITIAL_CUT");initialCut=cut;
    }
    /** Subscribe only after all bridge capture locks and the outer notification
     * boundary exit. An already-completed fence may run this callback inline. */
    public void attachInitialFence(CompletionStage<?> realInitialFence) {
        synchronized(this){if(realInitialFence==null||initialCut==Long.MAX_VALUE||initialFenceAttached)throw new IllegalStateException("SOURCE_REGISTRATION_INITIAL_FENCE");initialFenceAttached=true;}
        realInitialFence.whenComplete((v,e)->{if(e!=null)abort(e);else{if(failureCause!=null)return;initialFence.complete(null);}});
    }
    /** Compatibility entry for callers outside bridge capture locks. */
    public void beginInstall(long cut,CompletionStage<?> realInitialFence) {
        if(realInitialFence==null)throw new IllegalStateException("SOURCE_REGISTRATION_INITIAL_CUT");recordInitialCut(cut);attachInitialFence(realInitialFence);
    }
    public synchronized void closeAt(long cut){if(cut<0||initialCut==Long.MAX_VALUE||cut<initialCut||finalCut!=Long.MAX_VALUE||failureCause!=null)throw new IllegalStateException("SOURCE_REGISTRATION_FINAL_CUT");finalCut=cut;}
    public void finish(FoodTransactionJournalIndex authority){var current=authority==null?null:authority.endpoint(registration.plan().receipt().identity().endpointId());if(!initialFence.isDone()||initialFence.isCompletedExceptionally()||finalCut==Long.MAX_VALUE||failure!=null||current==null||!current.historical()||current.activeTransaction()!=null||!current.receipt().equals(registration.plan().receipt()))throw new IllegalStateException("SOURCE_REGISTRATION_NOT_DRAINED");finished.complete(authority);}
    public void abort(Throwable error){
        java.util.Objects.requireNonNull(error);java.util.List<Pending> captured;Throwable first;
        synchronized(this){
            if(failureCause==null){failureCause=error;failure=error.getMessage()==null?"SOURCE_REGISTRATION_FAILED":error.getMessage();}
            first=failureCause;
            for(var p:unresolved){p.rejection=first;if(notifying.add(p))notifyingBytes+=p.size;}
            captured=java.util.List.copyOf(notifying);unresolved.clear();retainedBytes=0;
        }
        initialFence.completeExceptionally(first);finished.completeExceptionally(first);
        // These entries were atomically claimed by abort, so executor activity
        // is unnecessary. All future completions occur outside the scope lock.
        for(var p:captured)notifyFailure(p);
    }
    public String failure(){return failure;}
    private synchronized void remember(OrderedSaveAdmission.Capture c){while(!observed.isEmpty()&&(observed.size()>=16||observedBytes+c.payload().length>8L*1024*1024)){observedBytes-=observed.removeFirst().payload().length;}observed.addLast(c);observedBytes+=c.payload().length;}
    public synchronized java.util.Optional<OrderedSaveAdmission.Capture> captureFor(byte[] actual){return observed.stream().filter(c->java.util.Arrays.equals(c.payload(),actual)).max(java.util.Comparator.comparingLong(OrderedSaveAdmission.Capture::sequence));}
    public synchronized Map<String,Object> status(){var out=new java.util.LinkedHashMap<String,Object>();out.put("plan",registration.plan());out.put("parent",registration.parent());out.put("route",registration.route());out.put("initialCut",initialCut==Long.MAX_VALUE?null:initialCut);out.put("finalCut",finalCut==Long.MAX_VALUE?null:finalCut);out.put("initialFenceDone",initialFence.isDone()&&!initialFence.isCompletedExceptionally());out.put("finished",finished.isDone()&&!finished.isCompletedExceptionally());out.put("failure",failure);out.put("retained",unresolved.size());out.put("retainedBytes",retainedBytes);return out;}
}
