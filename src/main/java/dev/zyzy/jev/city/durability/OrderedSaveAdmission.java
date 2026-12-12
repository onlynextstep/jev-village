package dev.zyzy.jev.city.durability;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Inactive integration building block: no Minecraft hooks and no WAL implementation.
 * Captured bytes are immutable. A trusted WAL issuer must authorize those exact bytes;
 * completing a Permit future alone is not evidence that a journal was forced.
 * All operations return futures; this class never waits, joins, or performs storage I/O.
 */
public final class OrderedSaveAdmission {
    public record Owner(UUID session, String dimension, String storageType) {
        public Owner {
            Objects.requireNonNull(session);
            if (dimension == null || dimension.isBlank() || storageType == null || storageType.isBlank())
                throw new IllegalArgumentException("invalid-owner");
        }
    }
    public record Chunk(int x, int z) {}
    public enum Kind { SNAPSHOT, EMPTY_ENTITY_CHUNK, DELETION }
    public enum Failure { CLOSED, CAPACITY, INVALID_CAPTURE, AUTHORIZATION, PERMIT_MISMATCH,
        PREDECESSOR_FAILED, WRITE_FAILED, SYNC_FAILED, CHUNK_POISONED, OWNER_POISONED }
    public static final class AdmissionException extends RuntimeException {
        private final Failure failure;
        private AdmissionException(Failure failure) { super(failure.name()); this.failure = failure; }
        public Failure failure() { return failure; }
    }

    public static final class Capture {
        private final UUID issuance;
        private final CompletableFuture<Void> completion=new CompletableFuture<>();
        private final Owner owner;
        private final Chunk chunk;
        private final UUID transaction;
        private final long sequence;
        private final Kind kind;
        private final byte[] payload;
        private final String digest;
        private Capture(UUID issuance, Owner owner, Chunk chunk, UUID transaction, long sequence, Kind kind, byte[] payload) {
            this.issuance=issuance;
            this.owner = owner; this.chunk = chunk; this.transaction = transaction;
            this.sequence = sequence; this.kind = kind; this.payload = payload.clone();
            this.digest = OrderedSaveAdmission.digest(kind, this.payload);
        }
        public Owner owner() { return owner; }
        public Chunk chunk() { return chunk; }
        public UUID transaction() { return transaction; }
        public long sequence() { return sequence; }
        public Kind kind() { return kind; }
        public byte[] payload() { return payload.clone(); }
        public String digest() { return digest; }
    }
    public record Permit(Owner owner, Chunk chunk, UUID transaction, long sequence,
                         Kind kind, String digest, long forcedJournalSequence) {
        /** Only a trusted issuer may call this after the matching WAL force ACK. */
        public static Permit forForced(Capture capture, long forcedJournalSequence) {
            return new Permit(capture.owner(), capture.chunk(), capture.transaction(), capture.sequence(),
                    capture.kind(), capture.digest(), forcedJournalSequence);
        }
        boolean matches(Capture capture) {
            return forcedJournalSequence > 0 && capture.owner().equals(owner) && capture.chunk().equals(chunk)
                    && capture.transaction().equals(transaction) && sequence == capture.sequence()
                    && kind == capture.kind() && capture.digest().equals(digest);
        }
    }
    public record Submission(Capture capture, CompletionStage<Void> completion) {}
    public record Status(boolean closed, boolean ownerPoisoned, int retainedCaptures, long retainedBytes,
                         int poisonedChunks, int pendingBarriers, long lastSequence) {}
    private static final class Entry {
        final Capture capture;
        final CompletableFuture<Void> future;
        Entry(Capture capture) { this.capture = capture;this.future=capture.completion; }
    }
    private final Owner owner;
    private final UUID issuance=UUID.randomUUID();
    private final int maxCaptures;
    private final long maxBytes;
    private final Executor executor;
    private final Map<Long, Entry> retained = new LinkedHashMap<>();
    private final Map<Chunk, CompletableFuture<Void>> tails = new HashMap<>();
    private final Map<Chunk, Failure> poisoned = new HashMap<>();
    private long bytes, sequence;
    private int pendingBarriers;
    private boolean closed;
    private boolean ownerPoisoned;
    private CompletableFuture<Void> closeFuture;

    public OrderedSaveAdmission(Owner owner, int maxCaptures, long maxBytes, Executor executor) {
        this.owner = Objects.requireNonNull(owner);
        if (maxCaptures <= 0 || maxBytes <= 0) throw new IllegalArgumentException("invalid-capacity");
        this.maxCaptures = maxCaptures; this.maxBytes = maxBytes;
        this.executor = Objects.requireNonNull(executor);
    }

    /**
     * Registers an outer future before requesting authorization. The writer receives
     * only the captured immutable payload, after both predecessor write and permit.
     * Null NBT must be represented explicitly as DELETION with zero payload bytes.
     */
    public Submission submit(Chunk chunk, UUID transaction, Kind kind, byte[] payload,
            Function<Capture, ? extends CompletionStage<Permit>> authorize,
            Function<Capture, ? extends CompletionStage<Void>> writer) {
        Entry entry;
        CompletableFuture<Void> predecessor;
        synchronized (this) {
            if (closed) return rejected(Failure.CLOSED);
            if (ownerPoisoned) return rejected(Failure.OWNER_POISONED);
            if (chunk == null || transaction == null || kind == null || payload == null
                    || authorize == null || writer == null
                    || (kind == Kind.DELETION && payload.length != 0)) {
                // A storage caller may already have cleared dirty state. A rejected
                // snapshot is a missing save obligation, never a successful fence.
                ownerPoisoned = true;
                return rejected(Failure.INVALID_CAPTURE);
            }
            if (poisoned.containsKey(chunk)) return rejected(Failure.CHUNK_POISONED);
            if (retained.size() >= maxCaptures || payload.length > maxBytes - bytes
                    || sequence == Long.MAX_VALUE) {
                // The caller must retain the rejected payload/dirty obligation. Keep a
                // bounded owner-level fault here so later sync cannot wash it away.
                ownerPoisoned = true;
                return rejected(Failure.CAPACITY);
            }
            entry = new Entry(new Capture(issuance, owner, chunk, transaction, ++sequence, kind, payload));
            predecessor = tails.getOrDefault(chunk, CompletableFuture.completedFuture(null));
            tails.put(chunk, entry.future);
            retained.put(entry.capture.sequence(), entry);
            bytes += payload.length;
        }
        // No callbacks run under the admission monitor, including direct executors.
        predecessor.handle((unused, error) -> {
            if (error != null) throw failure(Failure.PREDECESSOR_FAILED);
            return unused;
        }).thenComposeAsync(unused -> invoke(authorize, entry.capture, Failure.AUTHORIZATION), executor)
                .thenComposeAsync(permit -> {
                    synchronized (this) {
                        if (ownerPoisoned) return CompletableFuture.failedFuture(failure(Failure.OWNER_POISONED));
                    }
                    if (permit == null || !permit.matches(entry.capture))
                        return CompletableFuture.failedFuture(failure(Failure.PERMIT_MISMATCH));
                    return invoke(writer, entry.capture, Failure.WRITE_FAILED);
                }, executor).whenComplete((unused, error) -> finish(entry, error));
        return new Submission(entry.capture, entry.future.minimalCompletionStage());
    }

    /** Captures every earlier admission, including held permits absent from native results. */
    public CompletionStage<Void> barrier(Supplier<? extends CompletionStage<Void>> actualSync) {
        List<CompletableFuture<Void>> earlier;
        synchronized (this) {
            if (closed) return CompletableFuture.<Void>failedFuture(failure(Failure.CLOSED)).minimalCompletionStage();
            if (pendingBarriers >= maxCaptures)
                return CompletableFuture.<Void>failedFuture(failure(Failure.CAPACITY)).minimalCompletionStage();
            pendingBarriers++;
            earlier = snapshot();
        }
        return barrierFor(earlier, actualSync).whenComplete((unused, error) -> {
            synchronized (this) { pendingBarriers--; }
        }).minimalCompletionStage();
    }

    /**
     * Syncs only this issued capture's same-chunk prefix. Later captures and other
     * chunks' held permits are not prerequisites. It neither closes admission nor
     * establishes an epoch cutoff; the native sync supplier must still do real I/O.
     */
    public CompletionStage<Void> barrierPrefix(Capture target,Supplier<? extends CompletionStage<Void>> actualSync){
        List<CompletableFuture<Void>> earlier;
        synchronized(this){
            if(closed)return CompletableFuture.<Void>failedFuture(failure(Failure.CLOSED)).minimalCompletionStage();
            if(target==null||actualSync==null||!issuance.equals(target.issuance)||!owner.equals(target.owner)
                    ||target.sequence<1||target.sequence>sequence)
                return CompletableFuture.<Void>failedFuture(failure(Failure.INVALID_CAPTURE)).minimalCompletionStage();
            if(ownerPoisoned)return CompletableFuture.<Void>failedFuture(failure(Failure.OWNER_POISONED)).minimalCompletionStage();
            if(poisoned.containsKey(target.chunk))return CompletableFuture.<Void>failedFuture(failure(Failure.CHUNK_POISONED)).minimalCompletionStage();
            if(pendingBarriers>=maxCaptures)return CompletableFuture.<Void>failedFuture(failure(Failure.CAPACITY)).minimalCompletionStage();
            pendingBarriers++;
            earlier=new ArrayList<>(retained.values().stream().filter(entry->entry.capture.chunk.equals(target.chunk)
                    &&entry.capture.sequence<=target.sequence).map(entry->entry.future).toList());
            // finish removes retained entries before completing their outer future;
            // keep the exact target ACK even across that small callback boundary.
            earlier.add(target.completion);
        }
        return barrierFor(earlier,actualSync).whenComplete((unused,error)->{
            synchronized(this){pendingBarriers--;}
        }).minimalCompletionStage();
    }

    /** Rejects new captures, retains failed/held obligations, and asynchronously finishes the fence. */
    public CompletionStage<Void> closeAsync(Supplier<? extends CompletionStage<Void>> actualSync) {
        List<CompletableFuture<Void>> earlier;
        CompletableFuture<Void> result;
        synchronized (this) {
            if (closeFuture != null) return closeFuture.minimalCompletionStage();
            closed = true;
            closeFuture = new CompletableFuture<>();
            result = closeFuture;
            earlier = snapshot();
        }
        barrierFor(earlier, actualSync).whenComplete((unused, error) -> {
            if (error == null) result.complete(null); else result.completeExceptionally(safeFailure(error, Failure.SYNC_FAILED));
        });
        return result.minimalCompletionStage();
    }

    public synchronized Status status() {
        return new Status(closed, ownerPoisoned, retained.size(), bytes, poisoned.size(), pendingBarriers, sequence);
    }

    private List<CompletableFuture<Void>> snapshot() {
        return new ArrayList<>(retained.values().stream().map(entry -> entry.future).toList());
    }
    private CompletableFuture<Void> barrierFor(List<CompletableFuture<Void>> earlier,
                                               Supplier<? extends CompletionStage<Void>> actualSync) {
        return CompletableFuture.allOf(earlier.toArray(CompletableFuture[]::new))
                .thenComposeAsync(unused -> {
                    synchronized (this) {
                        if (ownerPoisoned) return CompletableFuture.failedFuture(failure(Failure.OWNER_POISONED));
                    }
                    try {
                        return Objects.requireNonNull(actualSync.get()).handle((value, error) -> {
                            if (error != null) { poisonOwner(); throw failure(Failure.SYNC_FAILED); }
                            synchronized (this) {
                                if (ownerPoisoned) throw failure(Failure.OWNER_POISONED);
                            }
                            return value;
                        });
                    } catch (RuntimeException error) {
                        poisonOwner();
                        return CompletableFuture.failedFuture(failure(Failure.SYNC_FAILED));
                    }
                }, executor).handle((value, error) -> {
                    if (error != null) throw safeFailure(error, Failure.SYNC_FAILED);
                    return value;
                });
    }
    private synchronized void poisonOwner() { ownerPoisoned = true; }
    private void finish(Entry entry, Throwable error) {
        AdmissionException safe = error == null ? null : safeFailure(error, Failure.WRITE_FAILED);
        synchronized (this) {
            if (safe == null) {
                retained.remove(entry.capture.sequence());
                bytes -= entry.capture.payload.length;
                // Do not erase a successor's tail.
                tails.remove(entry.capture.chunk(), entry.future);
            } else {
                poisoned.put(entry.capture.chunk(), safe.failure());
                // Keep failed payload and its outer future: later sync cannot forget the obligation.
            }
        }
        // Completing may invoke a caller's executor; never do so under the monitor.
        if (safe == null) entry.future.complete(null); else entry.future.completeExceptionally(safe);
    }
    private static <T> CompletionStage<T> invoke(Function<Capture, ? extends CompletionStage<T>> action,
                                                 Capture capture, Failure code) {
        try {
            return Objects.requireNonNull(action.apply(capture)).handle((value, error) -> {
                if (error != null) throw failure(code);
                return value;
            });
        } catch (RuntimeException error) {
            return CompletableFuture.failedFuture(failure(code));
        }
    }
    private static Submission rejected(Failure code) {
        return new Submission(null, CompletableFuture.<Void>failedFuture(failure(code)).minimalCompletionStage());
    }
    private static AdmissionException failure(Failure code) { return new AdmissionException(code); }
    private static AdmissionException safeFailure(Throwable error, Failure fallback) {
        // Fixed classifications only: no messages, raw causes or response bodies escape.
        for (int depth = 0; error != null && depth < 16; depth++, error = error.getCause())
            if (error instanceof AdmissionException safe) return failure(safe.failure());
        return failure(fallback);
    }
    private static String digest(Kind kind, byte[] payload) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update((byte) kind.ordinal());
            return HexFormat.of().formatHex(digest.digest(payload));
        } catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException("sha256-unavailable"); }
    }
}
