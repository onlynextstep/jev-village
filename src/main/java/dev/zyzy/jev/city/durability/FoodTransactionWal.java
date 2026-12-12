package dev.zyzy.jev.city.durability;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Current-save transaction frames. This is the asynchronous storage boundary,
 * not the transaction reducer: replayed frames must still pass the owning
 * service's endpoint, image and state-machine validation before use.
 * No Minecraft objects, inventory mutation, compensation or checkpoint here.
 */
public final class FoodTransactionWal implements AutoCloseable {
    public static final int MAX_BYTES = 32 * 1024 * 1024;
    public static final int MAX_RECORD_BYTES = 64 * 1024;
    public static final int MAX_PAYLOAD_BYTES = 47 * 1024;
    public static final int MAX_RECORDS = 65_536;
    public static final int QUEUE_CAPACITY = 256;
    private static final String ZERO = "0".repeat(64);

    public enum Kind { OWNER_OPEN, BIRTH, BIRTH_RETIRED, BIRTH_ABANDONED, BIRTH_CLEANUP_PREPARED, BIRTH_ADDRESS_RELEASED, ROUTE_BOUND, LEGACY_ROUTE_BOUND, MIGRATION_PREPARED, MIGRATION_DEST_SAVED, MIGRATION_SEALED, MIGRATION_MARKER_RETIRE_PREPARED, MIGRATION_MARKER_RETIRED, ANCHOR, ANCHOR_RETIRED, PREPARE, COMMIT, ABORT, APPLIED, SEALED,
        TERMINAL_PREPARE, TERMINAL_APPLIED, TERMINAL_SEALED,
        RESIDENT_DEATH_PREPARED, RESIDENT_DEATH_ABSENCE, RESIDENT_DEATH_SOURCE_SAVED, RESIDENT_DEATH_SEALED,
        SCATTER_PLAN_PART, SCATTER_PREPARED, SCATTER_CHILD_SAVED, SCATTER_RECONCILE, SCATTER_CAPTURE, SCATTER_SEALED,
        CHILD_PICKUP_PREPARED, CHILD_PICKUP_COMMITTED, CHILD_PICKUP_CAPTURE, CHILD_PICKUP_TARGET_SAVED, CHILD_PICKUP_SOURCE_INTENT, CHILD_PICKUP_SOURCE_ABSENCE, CHILD_PICKUP_SEALED,
        CHILD_REPROOF_CAPTURE, CHILD_REPROOF_SAVED, CHILD_REPROOF_VERIFIED,
        CHILD_PICKUP_DEATH_PREPARED, CHILD_PICKUP_DEATH_CAPTURE, CHILD_PICKUP_DEATH_SOURCE_SAVED, CHILD_PICKUP_DEATH_TARGET_ABSENT, CHILD_PICKUP_DEATH_SEALED }

    /** Payload is a canonical base64 encoding of caller-captured immutable bytes. */
    public record Event(Kind kind, UUID transactionId, UUID parentId, String payload) {
        public Event {
            Objects.requireNonNull(kind, "wal-kind");
            Objects.requireNonNull(transactionId, "wal-transaction-id");
            if (transactionId.equals(parentId)) throw invalid("wal-parent-cycle");
            validatePayload(payload);
        }
        public static Event capture(Kind kind, UUID transactionId, UUID parentId, byte[] bytes) {
            Objects.requireNonNull(bytes, "wal-payload");
            if (bytes.length > MAX_PAYLOAD_BYTES) throw invalid("wal-payload-capacity");
            // Encode immediately; the writer never retains the caller's mutable array.
            return new Event(kind, transactionId, parentId, Base64.getEncoder().encodeToString(bytes));
        }
        public byte[] payloadBytes() { return Base64.getDecoder().decode(payload); }
    }
    public record Frame(long sequence, String previousHash, String hash, Event event) { }
    public record Loaded(UUID journalId, List<Frame> frames) {
        public Loaded { frames = List.copyOf(frames); }
    }
    public record Snapshot(UUID journalId, long sequence, String headHash, long bytes,
                           int queued, String status, String error) { }

    /** Package-private deterministic I/O faults for local tests; no runtime setting enables them. */
    interface IoFaults {
        default void beforeAppend(long ordinal) throws IOException { }
        default void afterChunk(long ordinal, int writtenBytes) throws IOException { }
        default void beforeForce(long ordinal) throws IOException { }
    }

    private final Path file;
    private final IoFaults faults;
    private final AtomicBoolean closing = new AtomicBoolean();
    private final CompletableFuture<Loaded> ready = new CompletableFuture<>();
    private final CompletableFuture<Void> closed = new CompletableFuture<>();
    private final ThreadPoolExecutor writer;
    private final AtomicReference<Snapshot> published = new AtomicReference<>(
            new Snapshot(null, 0, ZERO, 0, 0, "loading", "none"));
    private UUID journalId;
    private long sequence, bytes;
    private String headHash = ZERO;
    // Handles and admission of frames are owned by the single writer only.
    private FileChannel channel;
    private FileLock lock;
    private boolean failed;
    public static final long SCATTER_RESERVED_BYTES=2L*1024*1024;
    public static final int SCATTER_RESERVED_RECORDS=512;
    /** Opaque capacity claim, not a transaction permit. Only in-memory accounting
     * is touched by reserve/admit; native/file IO stays on the writer. */
    public static final class Reservation {
        private final FoodTransactionWal owner;private final UUID operationId;
        private long remainingBytes=SCATTER_RESERVED_BYTES,pendingBytes;private int remainingRecords=SCATTER_RESERVED_RECORDS,pendingRecords;
        private boolean released;
        private Reservation(FoodTransactionWal owner,UUID op){this.owner=owner;operationId=op;}
        public UUID operationId(){return operationId;}
    }
    public record BudgetSnapshot(UUID operationId,long remainingBytes,int remainingRecords,long pendingBytes,int pendingRecords) {}
    private final Object budgetLock=new Object();
    private Reservation reservation;
    private long pendingBudgetBytes;private int pendingBudgetRecords;
    public Reservation reserve(UUID operationId){Objects.requireNonNull(operationId);synchronized(budgetLock){
        if(closing.get()||!"ready".equals(published.get().status()))throw new IllegalStateException("wal-not-ready");
        if(reservation!=null){if(reservation.operationId.equals(operationId))return reservation;throw new IllegalStateException("wal-reservation-occupied");}
        var durable=published.get();if(durable.bytes()+pendingBudgetBytes>MAX_BYTES-SCATTER_RESERVED_BYTES||durable.sequence()+pendingBudgetRecords>MAX_RECORDS-SCATTER_RESERVED_RECORDS)throw new IllegalStateException("wal-reservation-capacity");
        reservation=new Reservation(this,operationId);return reservation;}}
    public void releaseReservation(Reservation claim){synchronized(budgetLock){requireClaim(claim);if(claim.pendingRecords!=0)throw new IllegalStateException("wal-reservation-pending");claim.released=true;reservation=null;}}
    public BudgetSnapshot budgetSnapshot(){synchronized(budgetLock){return reservation==null?new BudgetSnapshot(null,0,0,pendingBudgetBytes,pendingBudgetRecords):new BudgetSnapshot(reservation.operationId,reservation.remainingBytes,reservation.remainingRecords,pendingBudgetBytes,pendingBudgetRecords);}}
    private void requireClaim(Reservation claim){if(claim==null||claim.owner!=this||claim.released||claim!=reservation)throw new IllegalArgumentException("wal-reservation-foreign-or-released");}

    public FoodTransactionWal(Path file) {
        this(file, new IoFaults() { });
    }

    FoodTransactionWal(Path file, IoFaults faults) {
        this.file = Objects.requireNonNull(file).toAbsolutePath().normalize();
        this.faults = Objects.requireNonNull(faults);
        writer = new ThreadPoolExecutor(1, 1, 0, TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(QUEUE_CAPACITY), task -> {
                    Thread thread = new Thread(task, "jev-food-transaction-wal");
                    thread.setDaemon(false);
                    return thread;
                }) {
            @Override protected void terminated() { releaseHandles(); }
        };
        writer.execute(() -> {
            try {
                Loaded loaded = load();
                publishDurable();
                ready.complete(loaded);
            } catch (Exception failure) {
                fatal("wal-startup-failed");
                ready.completeExceptionally(failure);
            }
        });
    }

    public CompletionStage<Loaded> ready() { return ready.minimalCompletionStage(); }
    public CompletionStage<Void> closed() { return closed.minimalCompletionStage(); }
    public Snapshot snapshot() {
        Snapshot durable = published.get();
        return new Snapshot(durable.journalId(), durable.sequence(), durable.headHash(), durable.bytes(),
                writer.getQueue().size(), durable.status(), durable.error());
    }

    /** Success is an ACK after FileChannel.force; cancelling a future never refunds a frame. */
    public CompletionStage<Frame> append(Event event) {
        return append(event,null);
    }
    public CompletionStage<Frame> append(Event event,Reservation claim) {
        Objects.requireNonNull(event, "wal-event");
        CompletableFuture<Frame> ack = new CompletableFuture<>();
        // Use the largest sequence decimal width for a conservative wire estimate.
        final int estimate=(MAX_RECORDS+"|"+event.kind()+"|"+event.transactionId()+"|"+(event.parentId()==null?"none":event.parentId())+"|"+event.payload()+"|"+ZERO+"|"+ZERO+"\n").length();
        synchronized(budgetLock){
            if(closing.get())return rejected(ack,"wal-closed");
            if(!"ready".equals(published.get().status()))return rejected(ack,"wal-not-ready");
            var durable=published.get();
            if(claim!=null){try{requireClaim(claim);}catch(IllegalArgumentException bad){ack.completeExceptionally(bad);return ack.minimalCompletionStage();}
                if(estimate>claim.remainingBytes-claim.pendingBytes||claim.pendingRecords>=claim.remainingRecords)return rejected(ack,"wal-reservation-exhausted");
                claim.pendingBytes+=estimate;claim.pendingRecords++;
            }else{long heldBytes=reservation==null?0:reservation.remainingBytes-reservation.pendingBytes;int heldRecords=reservation==null?0:reservation.remainingRecords-reservation.pendingRecords;
                if(durable.bytes()+pendingBudgetBytes+heldBytes>MAX_BYTES-estimate||durable.sequence()+pendingBudgetRecords+heldRecords>=MAX_RECORDS)return rejected(ack,"wal-unreserved-capacity");}
            pendingBudgetBytes+=estimate;pendingBudgetRecords++;
        }
        try {
            writer.execute(() -> {
                try {
                    if (failed) throw new IOException("wal-unavailable");
                    if (sequence >= MAX_RECORDS) throw new IOException("wal-record-capacity");
                    long next = sequence + 1;
                    faults.beforeAppend(next);
                    String payload = next + "|" + event.kind() + "|" + event.transactionId() + "|"
                            + (event.parentId() == null ? "none" : event.parentId()) + "|" + event.payload()
                            + "|" + headHash;
                    String hash = digest(payload);
                    int wireBytes=writeFrame(payload, hash, next);
                    Frame frame = new Frame(next, headHash, hash, event);
                    sequence = next;
                    headHash = hash;
                    synchronized(budgetLock){releaseAdmission(claim,estimate,wireBytes,true);publishDurable();}
                    ack.complete(frame);
                } catch (Exception failure) {
                    // A partial append is an unknown durable obligation, never an empty/new log.
                    fatal("wal-write-failed");
                    synchronized(budgetLock){releaseAdmission(claim,estimate,0,false);}
                    ack.completeExceptionally(failure);
                }
            });
        } catch (RejectedExecutionException busy) { synchronized(budgetLock){releaseAdmission(claim,estimate,0,false);}rejected(ack, "wal-queue-unavailable"); }
        return ack.minimalCompletionStage();
    }
    private void releaseAdmission(Reservation claim,int estimate,int actual,boolean forced){pendingBudgetBytes-=estimate;pendingBudgetRecords--;if(claim!=null){claim.pendingBytes-=estimate;claim.pendingRecords--;if(forced){claim.remainingBytes-=actual;claim.remainingRecords--;}}}

    private Loaded load() throws IOException {
        Files.createDirectories(file.getParent());
        if (Files.isSymbolicLink(file)) throw new IOException("wal-symbolic-link");
        boolean created;
        try {
            channel = FileChannel.open(file, StandardOpenOption.CREATE_NEW, StandardOpenOption.READ, StandardOpenOption.WRITE);
            created = true;
        } catch (FileAlreadyExistsException existing) {
            channel = FileChannel.open(file, StandardOpenOption.READ, StandardOpenOption.WRITE);
            created = false;
        }
        try { lock = channel.tryLock(); }
        catch (java.nio.channels.OverlappingFileLockException occupied) { throw new IOException("wal-lock-occupied"); }
        if (lock == null) throw new IOException("wal-lock-occupied");
        long length = channel.size();
        if (length > MAX_BYTES) throw new IOException("wal-file-capacity");
        if (created) {
            journalId = UUID.randomUUID();
            String header = "0|HEADER|1|" + journalId + "|" + ZERO;
            String hash = digest(header);
            writeFrame(header, hash, 0);
            headHash = hash;
            return new Loaded(journalId, List.of());
        }
        if (length == 0) throw new IOException("wal-header-missing");
        ByteBuffer buffer = ByteBuffer.allocate((int)length);
        while (buffer.hasRemaining()) if (channel.read(buffer) < 0) throw new IOException("wal-truncated");
        byte[] data = buffer.array();
        if (data[data.length - 1] != '\n') throw new IOException("wal-truncated");
        for (byte value : data) if (value != '\n' && (value < 32 || value > 126)) throw new IOException("wal-encoding");
        List<Frame> frames = new ArrayList<>();
        int start = 0;
        for (int end = 0; end < data.length; end++) if (data[end] == '\n') {
            if (end - start + 1 > MAX_RECORD_BYTES) throw new IOException("wal-frame-capacity");
            String line = new String(data, start, end - start, StandardCharsets.US_ASCII);
            start = end + 1;
            Frame frame = replay(line, frames.size());
            if (frame != null) {
                if (frames.size() >= MAX_RECORDS) throw new IOException("wal-record-capacity");
                frames.add(frame);
            }
        }
        sequence = frames.size(); bytes = length;
        channel.position(length);
        return new Loaded(journalId, frames);
    }

    private Frame replay(String line, int completedFrames) throws IOException {
        int last = line.lastIndexOf('|');
        if (last < 0) throw new IOException("wal-frame-format");
        String payload = line.substring(0, last), hash = line.substring(last + 1);
        if (!digest(payload).equals(hash)) throw new IOException("wal-frame-checksum");
        String[] fields = payload.split("\\|", -1);
        try {
            if (journalId == null) {
                if (fields.length != 5 || !fields[0].equals("0") || !fields[1].equals("HEADER")
                        || !fields[2].equals("1") || !fields[4].equals(ZERO)) throw invalid("wal-header");
                journalId = uuid(fields[3]); headHash = hash;
                return null;
            }
            if (fields.length != 6 || !fields[0].equals(Integer.toString(completedFrames + 1))
                    || !fields[5].equals(headHash)) throw invalid("wal-sequence-or-chain");
            Event event = new Event(Kind.valueOf(fields[1]), uuid(fields[2]),
                    fields[3].equals("none") ? null : uuid(fields[3]), fields[4]);
            Frame frame = new Frame(completedFrames + 1L, headHash, hash, event);
            headHash = hash;
            return frame;
        } catch (RuntimeException invalid) { throw new IOException("wal-invalid-frame", invalid); }
    }

    private int writeFrame(String payload, String hash, long ordinal) throws IOException {
        byte[] data = (payload + "|" + hash + "\n").getBytes(StandardCharsets.US_ASCII);
        if (data.length > MAX_RECORD_BYTES || channel.size() > MAX_BYTES - data.length)
            throw new IOException("wal-file-capacity");
        int written = 0;
        while (written < data.length) {
            int count = Math.min(8192, data.length - written);
            ByteBuffer buffer = ByteBuffer.wrap(data, written, count);
            while (buffer.hasRemaining()) channel.write(buffer);
            written += count;
            faults.afterChunk(ordinal, written);
        }
        faults.beforeForce(ordinal);
        channel.force(true);
        bytes = channel.size();
        return data.length;
    }
    private static String digest(String text) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.US_ASCII))); }
        catch (NoSuchAlgorithmException unavailable) { throw new IllegalStateException("wal-digest-unavailable"); }
    }
    private static UUID uuid(String text) {
        UUID id = UUID.fromString(text);
        if (!id.toString().equals(text)) throw invalid("wal-uuid");
        return id;
    }
    private static void validatePayload(String text) {
        if (text == null || text.length() > ((MAX_PAYLOAD_BYTES + 2) / 3) * 4) throw invalid("wal-payload-capacity");
        try {
            byte[] data = Base64.getDecoder().decode(text);
            if (data.length > MAX_PAYLOAD_BYTES || !Base64.getEncoder().encodeToString(data).equals(text))
                throw invalid("wal-payload-encoding");
        } catch (IllegalArgumentException malformed) { throw invalid("wal-payload-encoding"); }
    }
    private static IllegalArgumentException invalid(String code) { return new IllegalArgumentException(code); }
    private static <T> CompletionStage<T> rejected(CompletableFuture<T> future, String code) {
        future.completeExceptionally(new IllegalStateException(code)); return future.minimalCompletionStage();
    }
    private void publishDurable() {
        // The financial watermark changes in one publication, after force succeeds.
        // queued remains an instantaneous diagnostic, never an authorization receipt.
        published.updateAndGet(old -> new Snapshot(journalId, sequence, headHash, bytes, 0,
                closing.get() ? "closing" : "ready", old.error()));
    }
    private void publishStatus(String status, String error) {
        published.updateAndGet(old -> new Snapshot(old.journalId(), old.sequence(), old.headHash(), old.bytes(),
                0, status, error == null ? old.error() : error));
    }
    private void fatal(String code) { failed = true; publishStatus("failed", code); }

    /** Nonblocking: reject new frames; drain accepted writes before releasing the file lock. */
    @Override public void close() {
        if (closing.compareAndSet(false, true)) { publishStatus("closing", null); writer.shutdown(); }
    }
    private void releaseHandles() {
        try {
            if (lock != null && lock.isValid()) lock.release();
            if (channel != null) channel.close();
            publishStatus("closed", null); closed.complete(null);
        } catch (IOException failure) {
            publishStatus("failed", "wal-close-failed");
            if (channel != null) try { channel.close(); } catch (IOException ignored) { }
            closed.completeExceptionally(failure);
        }
    }
}
