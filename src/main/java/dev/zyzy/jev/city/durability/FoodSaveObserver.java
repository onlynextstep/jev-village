package dev.zyzy.jev.city.durability;

import java.lang.ref.WeakReference;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.HashSet;
import java.util.Set;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.storage.StorageKey;

/** Opt-in observational save certificates. Never edits NBT or inventories. */
public final class FoodSaveObserver {
    private FoodSaveObserver() {}
    private static final int MAX_WATCHES = 128, MAX_RECORDS = 256, MAX_COMPLETIONS = 256, MAX_NODES = 1024;
    private static final Map<Object, WorkerState> WORKERS = new WeakHashMap<>();
    private static final Map<Object, WorkerState> STORAGES = new WeakHashMap<>();
    private static final Map<Object, RegionOwner> REGIONS = new WeakHashMap<>();
    private static final Map<Object, Session> SESSIONS = new IdentityHashMap<>();
    private static final ThreadLocal<WriteContext> CURRENT = new ThreadLocal<>();

    public static boolean enabled() {
        return FabricLoader.getInstance().isDevelopmentEnvironment() && "1".equals(System.getenv("JEV_SAVE_OBSERVER"));
    }

    public record Witness(UUID ownerSession, ProbeReceipt requested, ProbeReceipt written,
                          String dimension, String storageType, int chunkX, int chunkZ,
                          long writeEpoch, long syncEpoch, String result) {}
    public record Snapshot(UUID sessionId, boolean enabled, boolean closed, int workers, int watched,
                           int completions, long writes, long syncs, long failures, String lastResult) {}
    private record WatchKey(UUID probe, UUID endpoint, long sequence, UUID marker) {
        static WatchKey of(ProbeReceipt receipt) { return new WatchKey(receipt.probeId(), receipt.endpointId(), receipt.sequence(), receipt.marker()); }
    }
    private record Written(ChunkPos pos, Path region, long epoch, List<ProbeReceipt> receipts, String result) {}
    private record Synced(long ticket, long epoch, List<Written> records, Map<Path, Long> forces) {}
    private record RegionOwner(WorkerState state, Session session, Path path) {}

    public static final class Session implements AutoCloseable {
        private final Object owner;
        private final Path root;
        private final UUID id = UUID.randomUUID();
        private final boolean optedIn;
        private boolean closed, blocked;
        private String lastResult = "OPEN";
        private long writes, syncs, failures;
        private final Map<WatchKey, ProbeReceipt> watches = new LinkedHashMap<>();
        private final Map<WatchKey, Long> confirmed = new HashMap<>();
        private final ArrayDeque<Witness> completed = new ArrayDeque<>();
        private Session(Object owner, Path root, boolean optedIn) { this.owner = owner; this.root = root; this.optedIn = optedIn; }

        public boolean watch(ProbeReceipt receipt) {
            synchronized (FoodSaveObserver.class) {
                if (!optedIn || closed || blocked || receipt == null) return false;
                WatchKey key = WatchKey.of(receipt);
                if (!watches.containsKey(key) && watches.size() >= MAX_WATCHES) { blocked = true; lastResult = "CAPACITY"; return false; }
                for (ProbeReceipt old : watches.values())
                    if (old.probeId().equals(receipt.probeId()) && old.endpointId().equals(receipt.endpointId())
                            && !(receipt.covers(old) || old.covers(receipt))) { lastResult = "CHAIN_CONFLICT"; return false; }
                watches.put(key, receipt);
                return true;
            }
        }

        /** Schedules vanilla async barriers only; no join/force/entity access here. */
        public int requestSync() {
            List<Object> targets = new ArrayList<>();
            synchronized (FoodSaveObserver.class) {
                if (!optedIn || closed || blocked) return 0;
                for (WorkerState state : WORKERS.values()) if (state.session == this && !state.closing) {
                    Object worker = state.worker.get(); if (worker != null) targets.add(worker);
                }
            }
            int sent = 0;
            for (Object target : targets) if (target instanceof DurabilityStorageAccess.Worker worker) {
                try { worker.jev$sync(); sent++; } catch (RuntimeException failure) { barrierInvocationFailed(target); }
            }
            return sent;
        }

        public List<Witness> drain(int maximum) {
            synchronized (FoodSaveObserver.class) {
                var result = new ArrayList<Witness>();
                int count = Math.max(0, Math.min(maximum, 64));
                while (count-- > 0 && !completed.isEmpty()) result.add(completed.removeFirst());
                return List.copyOf(result);
            }
        }

        public Snapshot status() {
            synchronized (FoodSaveObserver.class) {
                int bound = (int) WORKERS.values().stream().filter(state -> state.session == this).count();
                return new Snapshot(id, optedIn, closed, bound, watches.size(), completed.size(), writes, syncs, failures, lastResult);
            }
        }

        private void emit(WorkerState state, Written written, ProbeReceipt target, ProbeReceipt head, long sync, String result) {
            if (closed || blocked || state.session != this || state.closing) return;
            if (completed.size() >= MAX_COMPLETIONS) { blocked = true; lastResult = "CAPACITY"; return; }
            completed.add(new Witness(id, target, head, state.key.dimension().getValue().toString(), state.key.type(),
                    written.pos.x, written.pos.z, written.epoch, sync, result));
            lastResult = result;
        }

        @Override public void close() {
            synchronized (FoodSaveObserver.class) {
                closed = true; lastResult = "CLOSED"; completed.clear();
                SESSIONS.remove(owner, this);
                // RegionOwner retains the session and its server; leaving it in a weak
                // key map would keep the key reachable through the server's file cache.
                REGIONS.entrySet().removeIf(entry -> entry.getValue().session == this);
                for (WorkerState state : WORKERS.values()) if (state.session == this) {
                    state.session = null; state.retired = true; state.ready = null; state.records.clear(); state.forceEpoch.clear();
                    state.barriers.clear(); state.failedChunks.clear();
                }
            }
        }
    }

    public static synchronized Session open(Object owner, Path saveRoot) {
        return openSession(owner, saveRoot, enabled());
    }

    static synchronized Session openForTest(Object owner, Path saveRoot) { return openSession(owner, saveRoot, true); }

    private static Session openSession(Object owner, Path saveRoot, boolean active) {
        if (owner == null || saveRoot == null || !saveRoot.isAbsolute()) throw new IllegalArgumentException("save-owner-invalid");
        Session current = SESSIONS.get(owner);
        Path root = saveRoot.normalize();
        if (current != null) { if (!current.root.equals(root)) throw new IllegalArgumentException("save-owner-root-changed"); return current; }
        for (Session other : SESSIONS.values()) if (!other.closed && other.root.equals(root)) throw new IllegalArgumentException("save-owner-root-in-use");
        Session session = new Session(owner, root, active);
        if (active) { SESSIONS.put(owner, session); for (WorkerState state : WORKERS.values()) bind(state); }
        return session;
    }

    private static final class WorkerState {
        final WeakReference<Object> worker;
        final StorageKey key;
        final Path directory;
        Session session;
        boolean closing, retired;
        long epoch, syncEpoch;
        long nextTicket;
        boolean overlap;
        final Set<Long> barriers = new HashSet<>();
        final Map<Long, List<ProbeReceipt>> failedChunks = new HashMap<>();
        Synced ready;
        final Map<Long, Written> records = new LinkedHashMap<>();
        final Map<Path, Long> forceEpoch = new HashMap<>();
        WorkerState(Object worker, StorageKey key, Path directory) { this.worker = new WeakReference<>(worker); this.key = key; this.directory = directory; }
    }

    public static synchronized void register(Object worker, Object storage, StorageKey key, Path directory) {
        if (!enabled()) return;
        registerWorker(worker, storage, key, directory);
    }

    static synchronized void registerForTest(Object worker, Object storage, StorageKey key, Path directory) {
        registerWorker(worker, storage, key, directory);
    }

    private static void registerWorker(Object worker, Object storage, StorageKey key, Path directory) {
        if (WORKERS.size() >= MAX_RECORDS) return;
        WorkerState state = new WorkerState(worker, key, directory.toAbsolutePath().normalize());
        WORKERS.put(worker, state); STORAGES.put(storage, state); bind(state);
    }

    private static void bind(WorkerState state) {
        if (state.retired || state.closing) return;
        Session match = null;
        for (Session session : SESSIONS.values()) if (!session.closed && state.directory.startsWith(session.root)) {
            if (match != null) { state.session = null; return; } match = session;
        }
        state.session = match;
    }

    /** The context contains only immutable receipt projections, never the source NBT. */
    public static final class WriteContext {
        final WorkerState state;
        final Session ownerSession;
        final ChunkPos pos;
        final List<ProbeReceipt> projected;
        String result;
        private WriteContext(WorkerState state, ChunkPos pos, List<ProbeReceipt> projected, String result) {
            this.state = state; this.ownerSession = state.session; this.pos = pos; this.projected = projected; this.result = result;
        }
    }

    public static WriteContext beginWrite(Object worker, ChunkPos pos, NbtCompound nbt) {
        WorkerState state;
        synchronized (FoodSaveObserver.class) {
            state = WORKERS.get(worker);
            if (state == null || state.session == null || state.session.closed || state.closing || state.session.blocked) return null;
        }
        List<ProbeReceipt> projected = new ArrayList<>();
        String result = "WRITE_DONE";
        try {
            if (nbt != null) {
                projectList(nbt.getList("Entities", 10), projected, state.key, pos, true);
                projectList(nbt.getList("block_entities", 10), projected, state.key, pos, false);
                if (projected.size() > MAX_WATCHES) throw new IllegalArgumentException("capacity");
                var identities = new HashSet<String>();
                for (var receipt : projected) if (!identities.add(receipt.probeId() + "/" + receipt.endpointId()))
                    throw new IllegalArgumentException("duplicate-endpoint");
            }
        } catch (RuntimeException invalid) { result = "PROJECTION_INVALID"; projected.clear(); }
        WriteContext context = new WriteContext(state, pos, List.copyOf(projected), result);
        CURRENT.set(context);
        return context;
    }

    private static void projectList(NbtList list, List<ProbeReceipt> projected, StorageKey key, ChunkPos chunk, boolean entity) {
        if (list.size() > MAX_NODES) throw new IllegalArgumentException("capacity");
        for (int i = 0; i < list.size(); i++) {
            NbtCompound node = list.getCompound(i);
            if (node.contains(ProbeReceipt.TAG, 10)) {
                var tag = node.getCompound(ProbeReceipt.TAG);
                var receipt = ProbeReceipt.fromNbt(tag);
                var metadata = tag.getCompound("metadata");
                for (String field : List.of("kind", "city", "dimension")) if (!metadata.contains(field, 8))
                    throw new IllegalArgumentException("metadata-field");
                canonicalUuid(metadata.getString("city"));
                String dimension = metadata.getString("dimension");
                if (dimension.length() > 193 || !dimension.matches("[a-z0-9_.-]{1,64}:[a-z0-9_/.-]{1,128}")) throw new IllegalArgumentException("dimension-invalid");
                if (!metadata.getString("dimension").equals(key.dimension().getValue().toString())) throw new IllegalArgumentException("dimension-mismatch");
                if (entity) {
                    if (!node.getString("id").equals("minecraft:villager") || !metadata.getString("kind").equals("resident")
                            || !node.containsUuid("UUID") || !node.getUuid("UUID").equals(receipt.endpointId())
                            || !metadata.contains("resident", 8) || !canonicalUuid(metadata.getString("resident")).equals(receipt.endpointId())) throw new IllegalArgumentException("resident-mismatch");
                } else {
                    if (!node.getString("id").equals("minecraft:barrel") || !metadata.getString("kind").equals("barrel")) throw new IllegalArgumentException("barrel-mismatch");
                    for (String axis : List.of("x", "y", "z")) if (!node.contains(axis, 3) || !metadata.contains(axis, 3)
                            || node.getInt(axis) != metadata.getInt(axis)) throw new IllegalArgumentException("position-mismatch");
                    if (Math.abs((long)metadata.getInt("x")) > 30_000_000 || Math.abs((long)metadata.getInt("z")) > 30_000_000
                            || metadata.getInt("y") < -2048 || metadata.getInt("y") > 2048) throw new IllegalArgumentException("position-invalid");
                    if ((node.getInt("x") >> 4) != chunk.x || (node.getInt("z") >> 4) != chunk.z)
                        throw new IllegalArgumentException("barrel-chunk-mismatch");
                }
                projected.add(receipt);
            }
            if (projected.size() > MAX_WATCHES) throw new IllegalArgumentException("capacity");
        }
    }

    private static UUID canonicalUuid(String text) {
        if (text.length() != 36) throw new IllegalArgumentException("uuid-invalid");
        UUID uuid = UUID.fromString(text);
        if (!uuid.toString().equals(text)) throw new IllegalArgumentException("uuid-invalid");
        return uuid;
    }

    public static void externalWrite() { WriteContext current = CURRENT.get(); if (current != null) current.result = "UNSUPPORTED_EXTERNAL"; }

    public static synchronized void endWrite(WriteContext context, boolean success) {
        CURRENT.remove();
        if (context == null) return;
        WorkerState state = context.state;
        Session session = state.session;
        if (session == null || session != context.ownerSession || session.closed || state.closing || state.retired) return;
        if (!state.records.containsKey(context.pos.toLong()) && state.records.size() >= MAX_RECORDS) {
            session.blocked = true; session.lastResult = "CAPACITY"; return;
        }
        Written old = state.records.get(context.pos.toLong());
        String result = success ? context.result : "WRITE_FAILED";
        // Dropping/regressing an observed endpoint never certifies its old receipt.
        if (old != null && !old.receipts.isEmpty() && success)
            for (ProbeReceipt prior : old.receipts) if (context.projected.stream().noneMatch(next -> next.covers(prior))) result = "CHAIN_CONFLICT";
        var failed = state.failedChunks.get(context.pos.toLong());
        if (failed != null && (context.projected.isEmpty() || failed.stream().anyMatch(prior -> context.projected.stream().noneMatch(next -> next.covers(prior))))) result = "CHAIN_CONFLICT";
        var written = new Written(context.pos, state.directory.resolve("r." + context.pos.getRegionX() + "." + context.pos.getRegionZ() + ".mca"),
                ++state.epoch, context.projected, result);
        state.records.put(context.pos.toLong(), written);
        if (!result.equals("WRITE_DONE")) {
            var obligations = new ArrayList<ProbeReceipt>();
            if (failed != null) obligations.addAll(failed);
            if (old != null) obligations.addAll(old.receipts);
            obligations.addAll(context.projected);
            var unique = obligations.stream().distinct().toList();
            if (unique.size() > MAX_WATCHES) { session.blocked = true; session.lastResult = "CAPACITY"; }
            else state.failedChunks.put(context.pos.toLong(), List.copyOf(unique));
        } else state.failedChunks.remove(context.pos.toLong());
        session.writes++;
        if (!result.equals("WRITE_DONE")) { session.failures++; session.lastResult = result; }
    }

    public static synchronized void regionWriting(Object file, Path path) {
        WriteContext context = CURRENT.get();
        if (context == null || context.ownerSession == null || context.ownerSession.closed
                || context.state.session != context.ownerSession || context.state.retired) return;
        Path normalized = path.toAbsolutePath().normalize();
        if (!context.state.directory.equals(normalized.getParent())) { context.result = "REGION_OWNER_MISMATCH"; return; }
        if (!REGIONS.containsKey(file) && REGIONS.size() >= MAX_RECORDS) { context.ownerSession.blocked = true; context.ownerSession.lastResult = "CAPACITY"; return; }
        RegionOwner prior = REGIONS.get(file);
        if (prior != null && (prior.state != context.state || prior.session != context.ownerSession)) { context.result = "REGION_OWNER_MISMATCH"; return; }
        REGIONS.put(file, new RegionOwner(context.state, context.ownerSession, normalized));
    }

    public static synchronized void regionForced(Object file, Path path, boolean success) {
        RegionOwner owner = REGIONS.get(file);
        if (owner == null || owner.session.closed || owner.state.session != owner.session || owner.state.retired || owner.state.closing
                || !owner.path.equals(path.toAbsolutePath().normalize())) return;
        regionForcedState(owner.state, owner.path, success);
    }

    static synchronized void regionForced(Path file, boolean success) {
        Path path = file.toAbsolutePath().normalize();
        for (WorkerState state : WORKERS.values()) if (state.session != null && !state.closing && state.directory.equals(path.getParent())) {
            regionForcedState(state, path, success);
        }
    }

    private static void regionForcedState(WorkerState state, Path path, boolean success) {
        if (state.records.values().stream().noneMatch(record -> record.region.equals(path))) return;
        if (success) state.forceEpoch.put(path, state.epoch);
        else { state.forceEpoch.remove(path); state.session.failures++; state.session.lastResult = "FORCE_FAILED"; state.ready = null; }
    }

    public static synchronized void storageSynced(Object storage) {
        WorkerState state = STORAGES.get(storage);
        if (state == null || state.session == null || state.closing || state.session.closed || state.session.blocked) return;
        if (state.barriers.size() != 1 || state.overlap) { state.ready = null; state.session.lastResult = "BARRIER_UNPAIRED"; return; }
        state.ready = new Synced(state.barriers.iterator().next(), ++state.syncEpoch, List.copyOf(state.records.values()), Map.copyOf(state.forceEpoch));
    }

    public static synchronized long barrierStarted(Object worker, boolean sync) {
        WorkerState state = WORKERS.get(worker);
        if (!sync || state == null || state.session == null || state.session.closed || state.closing || state.session.blocked) return 0;
        if (state.barriers.size() >= MAX_COMPLETIONS) { state.session.blocked = true; state.session.lastResult = "CAPACITY"; return 0; }
        long ticket = ++state.nextTicket;
        state.barriers.add(ticket);
        if (state.barriers.size() > 1) { state.overlap = true; state.ready = null; state.session.lastResult = "BARRIER_OVERLAP"; }
        return ticket;
    }

    private static synchronized void barrierInvocationFailed(Object worker) {
        WorkerState state = WORKERS.get(worker);
        if (state != null && state.session != null) { state.session.failures++; state.session.lastResult = "BARRIER_INVOKE_FAILED"; }
    }

    public static synchronized void barrierCompleted(Object worker, boolean sync, long ticket, Throwable failure) {
        WorkerState state = WORKERS.get(worker);
        if (state == null || state.session == null || state.closing || state.session.closed || !sync) return;
        Session session = state.session;
        boolean overlapping = state.overlap;
        if (ticket == 0 || !state.barriers.remove(ticket)) return;
        if (state.barriers.isEmpty()) state.overlap = false;
        if (failure != null) { if (state.ready != null && state.ready.ticket == ticket) state.ready = null; session.failures++; session.lastResult = "SYNC_FAILED"; return; }
        if (overlapping) { state.ready = null; session.lastResult = "BARRIER_OVERLAP"; return; }
        Synced ready = state.ready;
        if (ready == null || ready.ticket != ticket) { session.lastResult = "SYNC_UNOBSERVED"; return; }
        state.ready = null; session.syncs++;
        for (Written written : ready.records) for (var watch : session.watches.entrySet()) {
            ProbeReceipt target = watch.getValue();
            ProbeReceipt head = written.receipts.stream().filter(receipt -> receipt.covers(target)).findFirst().orElse(null);
            if (head == null) continue;
            String result = written.result;
            if (state.failedChunks.containsKey(written.pos.toLong())) result = "WRITE_FAILED";
            if (result.equals("WRITE_DONE") && ready.forces.getOrDefault(written.region, -1L) >= written.epoch) result = "SYNCED";
            else if (result.equals("WRITE_DONE")) result = "FORCE_UNOBSERVED";
            if (result.equals("SYNCED") && session.confirmed.getOrDefault(watch.getKey(), -1L) >= written.epoch) continue;
            session.emit(state, written, target, head, ready.epoch, result);
            if (result.equals("SYNCED")) session.confirmed.put(watch.getKey(), written.epoch);
        }
    }

    public static synchronized void closing(Object worker) {
        WorkerState state = WORKERS.get(worker);
        if (state != null) { state.closing = true; state.ready = null; }
    }
}
