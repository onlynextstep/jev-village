package dev.zyzy.jev.city.durability;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.LongSupplier;

/** A bounded, pure permission scope. Policies contain immutable financial facts;
 * native writes, WAL force and Minecraft mutation remain the owner's work. */
public final class FoodScatterAdmissionScope {
    public static final int MAX_PENDING=16, MAX_HISTORY=64, MAX_ROUTES=10;
    public static final long MAX_BYTES=8L*1024*1024;
    private static final long TIMEOUT_NANOS=TimeUnit.SECONDS.toNanos(60);
    public enum Mode { WAIT, PREFIX, QUIET, BASELINE, PROVISIONAL, TRANSITION, RECOVERY_PREFIX, FINAL, SOURCE }
    public record Decision(Mode mode,long forcedSequence) {
        public Decision { Objects.requireNonNull(mode);if(mode==Mode.WAIT?forcedSequence!=0:forcedSequence<1)throw invalid("DECISION"); }
        public static Decision waitForProof(){return new Decision(Mode.WAIT,0);}
    }
    @FunctionalInterface public interface Validator {
        Decision evaluate(OrderedSaveAdmission.Capture capture,FoodScatterSaveEvidence.CaptureKey key,Boundary boundary);
    }
    public record Policy(long preparedSequence,boolean childrenSaved,Validator validator) {
        public Policy {if(preparedSequence<0||childrenSaved&&preparedSequence==0)throw invalid("POLICY");Objects.requireNonNull(validator);}
    }
    public record Boundary(long revision,Map<FoodEndpointSaveWitness.Route,Long> initialCuts,
            Map<FoodEndpointSaveWitness.Route,Long> finalOnlyCuts,boolean initialFenceDone) {
        public Boundary {initialCuts=Map.copyOf(initialCuts);finalOnlyCuts=Map.copyOf(finalOnlyCuts);}
    }
    public record PendingCapture(OrderedSaveAdmission.Capture capture,FoodScatterSaveEvidence.CaptureKey key) {}
    private static final class Pending {
        final PendingCapture observed;final long bytes;
        final long capturedAt;
        final CompletableFuture<OrderedSaveAdmission.Permit> result=new CompletableFuture<>();
        FoodSourceRegistrationOwnerLifetime.Ticket ticket;Throwable rejection;boolean running;
        Pending(PendingCapture observed,long capturedAt){this.observed=observed;bytes=observed.key.byteLength();this.capturedAt=capturedAt;}
    }
    @FunctionalInterface interface TimeoutScheduler {void schedule(Runnable timeout,long delayNanos);}
    private final UUID operation,admissionSession;
    private final Set<FoodEndpointSaveWitness.Route> routes;
    private final FoodSourceRegistrationOwnerLifetime lifetime;
    private final Executor executor;
    private final TimeoutScheduler timer;
    private final LongSupplier nanoClock;
    private final Set<Pending> pending=new LinkedHashSet<>(),notifying=new LinkedHashSet<>();
    private final Map<FoodScatterSaveEvidence.CaptureKey,PendingCapture> observed=new LinkedHashMap<>();
    private final ArrayDeque<FoodScatterSaveEvidence.CaptureKey> history=new ArrayDeque<>();
    private Map<FoodEndpointSaveWitness.Route,Long> initialCuts=Map.of(),finalOnlyCuts=Map.of();
    private Policy policy;
    private boolean fenceAttached,fenceDone,timerArmed;
    private long bytes,revision,timerGeneration;
    private volatile Throwable failure;

    public FoodScatterAdmissionScope(UUID operation,UUID admissionSession,Set<FoodEndpointSaveWitness.Route> routes,
            FoodSourceRegistrationOwnerLifetime lifetime) {
        this(operation,admissionSession,routes,lifetime,ForkJoinPool.commonPool(),
                (timeout,delay)->CompletableFuture.delayedExecutor(delay,TimeUnit.NANOSECONDS).execute(timeout),System::nanoTime);
    }
    FoodScatterAdmissionScope(UUID operation,UUID admissionSession,Set<FoodEndpointSaveWitness.Route> routes,
            FoodSourceRegistrationOwnerLifetime lifetime,Executor executor,TimeoutScheduler timer,LongSupplier nanoClock) {
        this.operation=Objects.requireNonNull(operation);this.admissionSession=Objects.requireNonNull(admissionSession);
        if(routes==null||routes.isEmpty()||routes.size()>MAX_ROUTES||routes.stream().anyMatch(Objects::isNull))throw invalid("ROUTES");
        this.routes=Set.copyOf(routes);this.lifetime=Objects.requireNonNull(lifetime);
        this.executor=Objects.requireNonNull(executor);this.timer=Objects.requireNonNull(timer);this.nanoClock=Objects.requireNonNull(nanoClock);
    }
    public UUID operation(){return operation;}
    public Set<FoodEndpointSaveWitness.Route> routes(){return routes;}
    public boolean requiresAdmission(String dimension,String type,int x,int z){return routes.contains(new FoodEndpointSaveWitness.Route(dimension,type,x,z));}
    /** No callbacks or futures: safe inside the bridge's atomic cut publication. */
    public synchronized void recordInitialCuts(Map<FoodEndpointSaveWitness.Route,Long> cuts){
        requireLive();var checked=checkedCuts(cuts);if(!initialCuts.isEmpty()||!checked.keySet().equals(routes))throw invalid("INITIAL_CUT");initialCuts=checked;revision++;
    }
    /** Per route, the provisional boundary is irreversible. All affected routes
     * must be published while their native capture locks are held. */
    public synchronized void recordFinalOnlyCuts(Map<FoodEndpointSaveWitness.Route,Long> cuts){
        requireLive();var checked=checkedCuts(cuts);if(initialCuts.isEmpty())throw invalid("FINAL_CUT");var merged=new LinkedHashMap<>(finalOnlyCuts);
        for(var entry:checked.entrySet()){if(merged.containsKey(entry.getKey())||entry.getValue()<initialCuts.get(entry.getKey()))throw invalid("FINAL_CUT");merged.put(entry.getKey(),entry.getValue());}
        finalOnlyCuts=Map.copyOf(merged);revision++;
    }
    private Map<FoodEndpointSaveWitness.Route,Long> checkedCuts(Map<FoodEndpointSaveWitness.Route,Long> cuts){
        if(cuts==null||cuts.isEmpty()||!routes.containsAll(cuts.keySet()))throw invalid("CUT_ROUTES");
        for(var value:cuts.values())if(value==null||value<0)throw invalid("CUT_VALUE");return Map.copyOf(cuts);
    }
    /** Subscribe after leaving the bridge capture locks. */
    public void attachInitialFence(CompletionStage<?> fence){
        Objects.requireNonNull(fence);synchronized(this){requireLive();if(initialCuts.isEmpty()||fenceAttached)throw invalid("INITIAL_FENCE");fenceAttached=true;}
        fence.whenComplete((unused,error)->{if(error!=null){abort(error);return;}synchronized(this){if(failure!=null)return;fenceDone=true;revision++;}refresh();});
    }
    /** Pure publication; callers invoke refresh after leaving outer locks. */
    public synchronized void publishPolicy(Policy next){requireLive();policy=Objects.requireNonNull(next);revision++;}
    public CompletionStage<OrderedSaveAdmission.Permit> authorize(OrderedSaveAdmission.Capture capture,long capturedForcedSequence){
        Objects.requireNonNull(capture);var global=lifetime.failureCause();if(global!=null){abort(global);return failed(global);}
        final Pending p;long arm=0;
        try{
            var route=new FoodEndpointSaveWitness.Route(capture.owner().dimension(),capture.owner().storageType(),capture.chunk().x(),capture.chunk().z());
            if(!routes.contains(route))throw invalid("CAPTURE_ROUTE");
            byte[] raw=capture.payload();var key=new FoodScatterSaveEvidence.CaptureKey(admissionSession,capture.owner().session(),route,
                    capture.sequence(),capture.kind(),raw.length,capture.digest(),sha(raw),capturedForcedSequence);
            synchronized(this){
                requireLive();if(initialCuts.isEmpty())throw invalid("INITIAL_CUT_MISSING");
                for(var existing:pending)if(existing.observed.capture()==capture){if(!existing.observed.key().equals(key))throw invalid("CAPTURE_KEY_CHANGED");return existing.result.minimalCompletionStage();}
                if(pending.size()+notifying.size()>=MAX_PENDING)throw invalid("CAPTURE_CAPACITY");
                evictCompleted(raw.length);if(raw.length>MAX_BYTES-bytes)throw invalid("BYTE_CAPACITY");
                // Exact key collisions from another queue are never an authority.
                if(observed.containsKey(key))throw invalid("CAPTURE_KEY_REPLAY");
                p=new Pending(new PendingCapture(capture,key),nanoClock.getAsLong());pending.add(p);observed.put(key,p.observed);bytes+=p.bytes;
                history.addLast(key);while(history.size()>MAX_HISTORY)history.removeFirst();
                if(!timerArmed){timerArmed=true;arm=++timerGeneration;}
            }
        }catch(RuntimeException error){return failed(error);}
        try{
            var ticket=lifetime.reserve(p.bytes,this::abort);boolean attached;
            synchronized(this){attached=failure==null&&pending.contains(p);if(attached)p.ticket=ticket;}
            if(!attached)lifetime.release(ticket);
        }catch(RuntimeException error){if(lifetime.failureCause()!=null)abort(lifetime.failureCause());else reject(p,error);}
        if(arm!=0)scheduleTimeout(arm,TIMEOUT_NANOS);
        dispatch(p);return p.result.minimalCompletionStage();
    }
    private void scheduleTimeout(long generation,long delay){
        // One bounded timer per scope holds no capture or raw history. A
        // completed entry must not remain strongly reachable for sixty seconds.
        try{timer.schedule(()->timeout(generation),delay);}catch(RuntimeException error){abort(error);}
    }
    private void timeout(long generation){
        boolean expired=false;long remaining=TIMEOUT_NANOS;
        synchronized(this){
            if(!timerArmed||generation!=timerGeneration||failure!=null)return;
            if(pending.isEmpty()){timerArmed=false;return;}
            long now=nanoClock.getAsLong();for(var p:pending)remaining=Math.min(remaining,TIMEOUT_NANOS-(now-p.capturedAt));
            if(remaining<=0){timerArmed=false;expired=true;}
        }
        if(expired)abort(invalid("TIMEOUT"));else scheduleTimeout(generation,remaining);
    }
    /** Retry bounded pending captures after a durable policy or proof changes. */
    public void refresh(){List<Pending> copy;synchronized(this){copy=List.copyOf(pending);}for(var p:copy)dispatch(p);}
    private void dispatch(Pending p){
        synchronized(this){if(failure!=null||!pending.contains(p)||p.ticket==null||p.running||policy==null)return;p.running=true;}
        try{executor.execute(()->evaluate(p));}catch(RuntimeException error){synchronized(this){p.running=false;}reject(p,error);}
    }
    private void evaluate(Pending p){
        final Policy selected;final Boundary boundary;
        synchronized(this){if(failure!=null||!pending.contains(p)){p.running=false;return;}selected=policy;boundary=boundary();}
        Decision decision;
        try{decision=Objects.requireNonNull(selected.validator.evaluate(p.observed.capture,p.observed.key,boundary));requireDecision(p,selected,boundary,decision);}
        catch(RuntimeException error){boolean stale;synchronized(this){stale=revision!=boundary.revision;p.running=false;}if(stale)dispatch(p);else reject(p,error);return;}
        if(decision.mode==Mode.WAIT){boolean changed;synchronized(this){p.running=false;changed=revision!=boundary.revision;}if(changed)dispatch(p);return;}
        boolean[] retry={false};
        boolean committed=lifetime.commitForScope(p.ticket,()->{
            synchronized(this){
                p.running=false;if(failure!=null||!pending.contains(p))return false;
                if(revision!=boundary.revision){retry[0]=true;return false;}
                // Recheck the atomic FINAL_ONLY boundary at the permission's
                // linearization point; a validator's earlier answer is not enough.
                requireDecision(p,selected,boundary(),decision);pending.remove(p);return true;
            }
        });
        if(committed)p.result.complete(OrderedSaveAdmission.Permit.forForced(p.observed.capture,decision.forcedSequence));
        else if(retry[0])dispatch(p);
        else if(lifetime.failureCause()!=null)abort(lifetime.failureCause());
    }
    private void requireDecision(Pending p,Policy selected,Boundary boundary,Decision decision){
        if(decision.mode==Mode.WAIT)return;
        if(decision.mode==Mode.PREFIX){if(p.observed.capture.sequence()>boundary.initialCuts.get(p.observed.key.route()))throw invalid("PREFIX_AFTER_CUT");return;}
        // Before native execution, unchanged ordinary traffic on preflight child
        // routes must drain. Owner validation must reject all scatter evidence
        // and fully validate ordinary financial endpoints. Publish WAIT before
        // executing native code; the revision recheck closes a raced old view.
        if(decision.mode==Mode.QUIET){if(selected.preparedSequence!=0||selected.childrenSaved||!"entities".equals(p.observed.key.route().storageType())||!boundary.initialFenceDone||decision.forcedSequence<p.observed.key.forcedJournalSequence())throw invalid("QUIET_REQUIRED");return;}
        // The baseline owns real chunk before/BASELINE images only. Exact
        // identity/image/head validation, including rejection of source absence,
        // is supplied by the owner's immutable validator.
        if(decision.mode==Mode.BASELINE){if(!"chunk".equals(p.observed.key.route().storageType())||p.observed.capture.kind()!=OrderedSaveAdmission.Kind.SNAPSHOT||!boundary.initialFenceDone||decision.forcedSequence<p.observed.key.forcedJournalSequence())throw invalid("BASELINE_REQUIRED");return;}
        if(!boundary.initialFenceDone||selected.preparedSequence<1||decision.forcedSequence<selected.preparedSequence)throw invalid("PREPARED_REQUIRED");
        // Explicit old-watermark cancellation drainage, never final save proof.
        // Owner must bind this to its forced reconcile, actual cancellation,
        // capture <= mutation cut, absent cancelled UUIDs, complete exact final
        // retained group and all unrelated financial endpoints. The original
        // CaptureKey remains unchanged; scope supplies no evidence record.
        if(decision.mode==Mode.TRANSITION&&(!"entities".equals(p.observed.key.route().storageType())||decision.forcedSequence<p.observed.key.forcedJournalSequence()))throw invalid("TRANSITION_REQUIRED");
        // Recovery drainage owns an already forced, fixed reconciliation, not
        // a new baseline or final source proof. The owner's frozen validator
        // must bind verified native reads and actual before/after/REMOVE state
        // to the atomic mutation cut and reject unrelated financial conflicts.
        if(decision.mode==Mode.RECOVERY_PREFIX&&(!"chunk".equals(p.observed.key.route().storageType())
                ||p.observed.capture.kind()!=OrderedSaveAdmission.Kind.SNAPSHOT&&p.observed.capture.kind()!=OrderedSaveAdmission.Kind.DELETION
                ||decision.forcedSequence<p.observed.key.forcedJournalSequence()))throw invalid("RECOVERY_PREFIX_REQUIRED");
        if(decision.mode==Mode.SOURCE&&!selected.childrenSaved)throw invalid("CHILD_PROOF_REQUIRED");
        Long cutoff=boundary.finalOnlyCuts.get(p.observed.key.route());
        if(decision.mode==Mode.PROVISIONAL&&cutoff!=null&&p.observed.capture.sequence()>cutoff)throw invalid("PROVISIONAL_AFTER_FINAL_CUT");
    }
    private synchronized Boundary boundary(){return new Boundary(revision,initialCuts,finalOnlyCuts,fenceDone);}
    public synchronized List<PendingCapture> pendingCaptures(){return pending.stream().map(p->p.observed).toList();}
    /** Bounded original capture history, including admitted captures. This is
     * not write/force evidence; callers may only sync the exact original queue
     * capture and must obtain a new native proof for final financial heads. */
    public synchronized List<PendingCapture> observedCaptures(){return List.copyOf(observed.values());}
    /** Only exact original bytes from this scope/session, never a synthetic key. */
    public synchronized Optional<PendingCapture> captureFor(FoodEndpointSaveWitness.Route route,byte[] actual){
        Objects.requireNonNull(actual);return observed.values().stream().filter(o->o.key.route().equals(route)&&Arrays.equals(o.capture.payload(),actual))
                .max(Comparator.comparingLong(o->o.key.captureSequence()));
    }
    /** Identical bytes can have several native submissions. Owners pairing a
     * particular write must use the original capture object or exact worker/key,
     * rather than treating the most recent same-byte observation as its write. */
    public synchronized Optional<PendingCapture> captureFor(OrderedSaveAdmission.Capture original){
        Objects.requireNonNull(original);return observed.values().stream().filter(o->o.capture==original).findFirst();
    }
    public synchronized Optional<PendingCapture> captureFor(UUID worker,long sequence,FoodEndpointSaveWitness.Route route,byte[] actual){
        Objects.requireNonNull(worker);Objects.requireNonNull(actual);return observed.values().stream()
                .filter(o->o.key.workerGeneration().equals(worker)&&o.key.captureSequence()==sequence&&o.key.route().equals(route)&&Arrays.equals(o.capture.payload(),actual)).findFirst();
    }
    public synchronized List<FoodScatterSaveEvidence.CaptureKey> captureKeys(){return List.copyOf(history);}
    private void evictCompleted(long incoming){
        var it=observed.entrySet().iterator();while(it.hasNext()&&(observed.size()>=MAX_HISTORY||incoming>MAX_BYTES-bytes)){
            var entry=it.next();boolean held=pending.stream().anyMatch(p->p.observed.key.equals(entry.getKey()))||notifying.stream().anyMatch(p->p.observed.key.equals(entry.getKey()));
            if(!held){bytes-=entry.getKey().byteLength();it.remove();}
        }
    }
    private void reject(Pending p,Throwable error){boolean claimed;synchronized(this){claimed=pending.remove(p);if(claimed){p.rejection=error;notifying.add(p);}}if(claimed)notifyFailure(p);}
    private void notifyFailure(Pending p){
        try{p.result.completeExceptionally(p.rejection);}
        finally{if(p.ticket!=null)lifetime.release(p.ticket);synchronized(this){notifying.remove(p);if(observed.remove(p.observed.key)!=null)bytes-=p.bytes;}}
    }
    public void abort(Throwable error){
        Objects.requireNonNull(error);List<Pending> copy;
        synchronized(this){if(failure==null)failure=error;for(var p:pending){p.rejection=failure;notifying.add(p);}pending.clear();copy=List.copyOf(notifying);}
        for(var p:copy)notifyFailure(p);
    }
    public Throwable failureCause(){return failure;}
    public synchronized Map<String,Object> status(){
        var out=new LinkedHashMap<String,Object>();out.put("operation",operation);out.put("pending",pending.size());out.put("notifying",notifying.size());out.put("retainedBytes",bytes);out.put("history",history.size());out.put("revision",revision);out.put("initialFenceDone",fenceDone);out.put("initialCuts",initialCuts);out.put("finalOnlyCuts",finalOnlyCuts);out.put("preparedSequence",policy==null?0:policy.preparedSequence);out.put("childrenSaved",policy!=null&&policy.childrenSaved);out.put("failure",failure==null?null:failure.getMessage());return Collections.unmodifiableMap(out);
    }
    private void requireLive(){if(failure!=null)throw new IllegalStateException("SCATTER_SCOPE_FAILED",failure);}
    private static CompletionStage<OrderedSaveAdmission.Permit> failed(Throwable error){return CompletableFuture.<OrderedSaveAdmission.Permit>failedFuture(error).minimalCompletionStage();}
    private static IllegalStateException invalid(String code){return new IllegalStateException("SCATTER_SCOPE_"+code);}
    private static String sha(byte[] bytes){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));}catch(NoSuchAlgorithmException impossible){throw new IllegalStateException(impossible);}}
}
