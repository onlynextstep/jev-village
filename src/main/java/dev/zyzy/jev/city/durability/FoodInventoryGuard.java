package dev.zyzy.jev.city.durability;

import net.minecraft.inventory.Inventory;
import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.util.*;

/** Process-local operation isolation, not persistence or a proof of terminal recovery.
 * The current map owner must retain and close leases. No static entity/world references.
 * Vanilla complete-operation gates deliberately ignore the short application bypass.
 * Borrowed ItemStack references and unintegrated third-party mutations require owner image checks.
 */
public final class FoodInventoryGuard {
    public static final int MAX_LEASES = 128;
    private static final ReferenceQueue<Inventory> COLLECTED = new ReferenceQueue<>();
    private static final Map<Key, Held> LOCKS = new HashMap<>();
    private static final Map<UUID, Integer> COUNTS = new HashMap<>();
    private static final Set<UUID> ACTIVE = new HashSet<>();
    private record Scope(UUID token, Inventory selected) {}
    private static final ThreadLocal<Scope> SCOPE = new ThreadLocal<>();
    private FoodInventoryGuard() {}

    private static final class Key extends WeakReference<Inventory> {
        private final int hash;
        Key(Inventory inventory, boolean queued) {
            super(inventory, queued ? COLLECTED : null);
            hash = System.identityHashCode(inventory);
        }
        @Override public int hashCode() { return hash; }
        @Override public boolean equals(Object other) {
            if (this == other) return true;
            Inventory inventory = get();
            return other instanceof Key key && inventory != null && inventory == key.get();
        }
    }
    private record Held(UUID owner, UUID transaction, UUID token) {}
    private static void clean() {
        Key key;
        while ((key = (Key) COLLECTED.poll()) != null) {
            Held held = LOCKS.remove(key);
            if (held != null) COUNTS.computeIfPresent(held.token(), (id, count) -> count == 1 ? null : count - 1);
        }
    }
    public static synchronized Lease acquire(UUID owner, UUID transaction, Inventory... endpoints) {
        Objects.requireNonNull(owner); Objects.requireNonNull(transaction); Objects.requireNonNull(endpoints);
        if (endpoints.length < 1 || endpoints.length > 2) throw new IllegalArgumentException("one or two endpoints required");
        // An already-open Fabric snapshot may later roll back its live inventory.
        // Do not establish a social lease anywhere in that transaction's lifecycle.
        if (net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.isOpen())
            throw new IllegalStateException("fabric inventory transaction open");
        clean();
        List<Inventory> unique = new ArrayList<>(2);
        for (Inventory inventory : endpoints) {
            Objects.requireNonNull(inventory);
            if (unique.stream().noneMatch(existing -> existing == inventory)) unique.add(inventory);
        }
        if (COUNTS.size() >= MAX_LEASES || LOCKS.size() + unique.size() > MAX_LEASES * 2)
            throw new IllegalStateException("food inventory lease capacity");
        for (Inventory inventory : unique) if (LOCKS.containsKey(new Key(inventory, false)))
            throw new IllegalStateException("food inventory busy");
        UUID token = UUID.randomUUID();
        List<Key> keys = new ArrayList<>(unique.size());
        for (Inventory inventory : unique) {
            Key key = new Key(inventory, true); keys.add(key);
            LOCKS.put(key, new Held(owner, transaction, token));
        }
        COUNTS.put(token, keys.size());
        return new Lease(owner, transaction, token, Thread.currentThread().threadId(), List.copyOf(keys));
    }
    public static synchronized boolean writable(Inventory inventory) {
        if (inventory == null) return true;
        clean(); Held held = LOCKS.get(new Key(inventory, false));
        Scope scope=SCOPE.get();
        return held == null || scope!=null && held.token().equals(scope.token())
                && (scope.selected()==null || scope.selected()==inventory);
    }
    /** Atomic handoff of one still-held endpoint. This transfers process-local
     * isolation only: the caller separately proves the exact live image, WAL
     * authority and native cuts. No operation or application scope is opened. */
    public static synchronized Lease transferEndpointLease(Lease existing, Inventory selected,
                                                           UUID newOwner, UUID newTransaction) {
        Objects.requireNonNull(existing); Objects.requireNonNull(selected);
        Objects.requireNonNull(newOwner); Objects.requireNonNull(newTransaction);
        if (existing.closed || existing.thread != Thread.currentThread().threadId()
                || SCOPE.get() != null || !ACTIVE.isEmpty()
                || net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.isOpen())
            throw new IllegalStateException("food inventory transfer scope invalid");
        clean();
        // Never split a paired lease, including one whose other weak key has
        // retired. The original lease must have represented this single object.
        if (existing.keys.size() != 1 || existing.keys.getFirst().get() != selected)
            throw new IllegalStateException("food inventory transfer requires sole endpoint");
        Key key = existing.keys.getFirst(); Held held = LOCKS.get(key);
        if (held == null || !held.token().equals(existing.token)
                || !held.owner().equals(existing.owner) || !held.transaction().equals(existing.transaction)
                || !Objects.equals(COUNTS.get(existing.token), 1)
                || LOCKS.values().stream().filter(h -> h.token().equals(existing.token)).count() != 1)
            throw new IllegalStateException("food inventory transfer retired lease");
        UUID token = UUID.randomUUID();
        Lease replacement = new Lease(newOwner, newTransaction, token, existing.thread, existing.keys);
        // Replace the value for the same original weak key. There is no unlocked
        // intermediate state, even for concurrent complete-operation queries.
        LOCKS.put(key, new Held(newOwner, newTransaction, token));
        COUNTS.remove(existing.token); COUNTS.put(token, 1); existing.closed = true;
        java.lang.ref.Reference.reachabilityFence(selected);
        return replacement;
    }
    public static synchronized boolean operationAllowed(Inventory... inventories) {
        clean();
        for (Inventory inventory : inventories)
            if (inventory != null && LOCKS.containsKey(new Key(inventory, false))) return false;
        return true;
    }
    public static void requireWritable(Inventory inventory) {
        if (!writable(inventory)) throw new IllegalStateException("food inventory busy");
    }
    public static void withLease(Lease lease, Runnable application) {
        Objects.requireNonNull(lease); Objects.requireNonNull(application);
        List<Inventory> pinned = new ArrayList<>(lease.keys.size());
        synchronized (FoodInventoryGuard.class) {
            clean();
            if (lease.closed || lease.thread != Thread.currentThread().threadId() || SCOPE.get() != null)
                throw new IllegalStateException("invalid food inventory scope");
            for (Key key : lease.keys) {
                Held held = LOCKS.get(key);
                Inventory inventory = key.get();
                if (inventory == null || held == null || !held.token().equals(lease.token))
                    throw new IllegalStateException("retired food inventory lease");
                pinned.add(inventory);
            }
            SCOPE.set(new Scope(lease.token,null));
            ACTIVE.add(lease.token);
        }
        try { application.run(); } finally {
            SCOPE.remove();
            synchronized (FoodInventoryGuard.class) { ACTIVE.remove(lease.token); }
            java.lang.ref.Reference.reachabilityFence(pinned);
        }
    }
    /** Only the selected still-live endpoint is authorized, even for a formerly paired lease.
     * Unrelated weak keys may have retired after unload; no access to those endpoints is granted. */
    public static void withEndpointLease(Lease lease, Inventory inventory, Runnable application) {
        Objects.requireNonNull(lease);Objects.requireNonNull(inventory);Objects.requireNonNull(application);
        synchronized(FoodInventoryGuard.class) {
            clean();
            if(SCOPE.get()!=null || !lease.covers(inventory))
                throw new IllegalStateException("invalid food inventory endpoint scope");
            SCOPE.set(new Scope(lease.token,inventory));
            ACTIVE.add(lease.token);
        }
        try {application.run();} finally {
            SCOPE.remove();
            synchronized(FoodInventoryGuard.class){ACTIVE.remove(lease.token);}
            java.lang.ref.Reference.reachabilityFence(inventory);
        }
    }
    /** Only the exact active TARGET_INSERT capability may enter this path.
     * Ordinary complete-operation gates deliberately remain unchanged. */
    static void withPickupTargetLease(Lease lease, Inventory inventory, Runnable application) {
        if (!FoodScatterChildPickupMutation.targetLeaseScopeAllowed(lease, inventory))
            throw new IllegalStateException("food child pickup target capability absent");
        withEndpointLease(lease, inventory, application);
    }
    public static final class Lease implements AutoCloseable {
        private final UUID owner, transaction, token;
        private final long thread;
        private final List<Key> keys;
        private volatile boolean closed;
        private Lease(UUID owner, UUID transaction, UUID token, long thread, List<Key> keys) {
            this.owner = owner; this.transaction = transaction; this.token = token; this.thread = thread; this.keys = keys;
        }
        public UUID owner() { return owner; }
        public UUID transaction() { return transaction; }
        public boolean closed() { return closed; }
        public boolean covers(Inventory inventory) {
            synchronized(FoodInventoryGuard.class) {
                clean();if(closed||thread!=Thread.currentThread().threadId())return false;
                for(Key key:keys)if(key.get()==inventory) {
                    Held held=LOCKS.get(key);return held!=null&&held.token().equals(token);
                }
                return false;
            }
        }
        @Override public void close() {
            synchronized (FoodInventoryGuard.class) {
                if (closed) return;
                if (ACTIVE.contains(token)) throw new IllegalStateException("cannot close active food inventory scope");
                closed = true;
                for (Key key : keys) {
                    Held held = LOCKS.get(key);
                    if (held != null && held.token().equals(token)) LOCKS.remove(key);
                }
                COUNTS.remove(token); clean();
            }
        }
    }
}
