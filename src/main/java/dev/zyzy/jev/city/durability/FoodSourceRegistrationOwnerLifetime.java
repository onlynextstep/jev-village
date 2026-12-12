package dev.zyzy.jev.city.durability;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Owns only unresolved registration permits, never idle scopes or native I/O. */
public final class FoodSourceRegistrationOwnerLifetime {
    public static final int MAX_PENDING=256;
    public static final long MAX_BYTES=128L*1024*1024;
    public static final class Ticket {
        private final FoodSourceRegistrationOwnerLifetime owner;
        private final long bytes;
        private final Consumer<Throwable> onAbort;
        private Ticket(FoodSourceRegistrationOwnerLifetime owner,long bytes,Consumer<Throwable> onAbort){this.owner=owner;this.bytes=bytes;this.onAbort=onAbort;}
    }
    private final Set<Ticket> pending=new LinkedHashSet<>();
    // After failure, concurrent callers may help the same idempotent scope
    // notification. Retain its ticket until notification returns, not just until
    // the pending counters are cleared. Failure prevents any new reservations.
    private final Set<Ticket> notifying=new LinkedHashSet<>();
    private final UUID owner=UUID.randomUUID();
    private long pendingBytes;
    private volatile Throwable failureCause;

    public synchronized Ticket reserve(long bytes,Consumer<Throwable> onAbort){
        Objects.requireNonNull(onAbort);
        if(bytes<0)throw new IllegalArgumentException("SOURCE_REGISTRATION_OWNER_BYTES");
        if(failureCause!=null)throw rejected(failureCause);
        if(pending.size()>=MAX_PENDING)throw new IllegalStateException("SOURCE_REGISTRATION_OWNER_CAPTURE_CAPACITY");
        if(bytes>MAX_BYTES-pendingBytes)throw new IllegalStateException("SOURCE_REGISTRATION_OWNER_BYTE_CAPACITY");
        var ticket=new Ticket(this,bytes,onAbort);pending.add(ticket);pendingBytes+=bytes;return ticket;
    }
    /** Lock order is owner then the caller's short scope claim; no completion here. */
    public synchronized boolean commit(Ticket ticket,BooleanSupplier claim){
        return commitDecision(ticket,claim,true);
    }
    /** A locally failed scope retains the notification route until its private
     * failure completion releases the ticket. Another native fault can help it. */
    synchronized boolean commitForScope(Ticket ticket,BooleanSupplier claim){
        return commitDecision(ticket,claim,false);
    }
    private boolean commitDecision(Ticket ticket,BooleanSupplier claim,boolean releaseRejected){
        requireTicket(ticket);Objects.requireNonNull(claim);
        if(failureCause!=null||!pending.contains(ticket))return false;
        boolean accepted=false,returned=false;
        try{accepted=claim.getAsBoolean();returned=true;return accepted;}
        finally{if(accepted||releaseRejected||!returned)remove(ticket);}
    }
    public synchronized void release(Ticket ticket){requireTicket(ticket);remove(ticket);}
    private void requireTicket(Ticket ticket){if(ticket==null||ticket.owner!=this)throw new IllegalArgumentException("SOURCE_REGISTRATION_OWNER_TICKET");}
    private void remove(Ticket ticket){if(pending.remove(ticket))pendingBytes-=ticket.bytes;}
    /** Sticky decision only. Safe under the bridge's outer locks: no notifications or futures. */
    public synchronized void recordFailure(Throwable error){Objects.requireNonNull(error);if(failureCause==null)failureCause=error;}
    public void abort(Throwable error){
        Objects.requireNonNull(error);List<Ticket> captured;Throwable first;
        synchronized(this){recordFailure(error);first=failureCause;notifying.addAll(pending);captured=List.copyOf(notifying);pending.clear();pendingBytes=0;}
        // Scope callbacks and their futures execute entirely outside the owner lock.
        // A failed notification must not prevent other bounded tickets being notified.
        // No join with another notifier: a second caller can finish futures
        // even while the first caller is preempted in a different notification.
        for(var ticket:captured)try{ticket.onAbort.accept(first);}catch(RuntimeException ignored){}
        finally{synchronized(this){notifying.remove(ticket);}}
    }
    public void close(){abort(new IllegalStateException("SOURCE_REGISTRATION_OWNER_CLOSED"));}
    public Throwable failureCause(){return failureCause;}
    private static IllegalStateException rejected(Throwable first){return first instanceof IllegalStateException error?error:new IllegalStateException(first.getMessage()==null?"SOURCE_REGISTRATION_OWNER_FAILED":first.getMessage(),first);}
    public synchronized Map<String,Object> status(){var out=new LinkedHashMap<String,Object>();out.put("owner",owner);out.put("pending",pending.size());out.put("pendingBytes",pendingBytes);out.put("failure",failureCause==null?null:failureCause.getMessage()==null?"SOURCE_REGISTRATION_OWNER_FAILED":failureCause.getMessage());return out;}
}
