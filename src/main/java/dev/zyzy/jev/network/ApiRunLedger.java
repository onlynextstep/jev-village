package dev.zyzy.jev.network;

import java.io.IOException;
import java.io.BufferedReader;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.Channels;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Objects;
import java.util.UUID;
import java.util.BitSet;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.CRC32;

/** Current-save append-only request receipts. All file work belongs to one bounded writer. */
public final class ApiRunLedger implements AutoCloseable {
    public static final int MAX_BYTES = 1024 * 1024;
    public static final int QUEUE_CAPACITY = 64;
    private static final String NONE = "none";
    public record Snapshot(UUID runId, int budget, int total, long inputTokens, long outputTokens,
                           int usageKnown, boolean remoteRequired, boolean intentKnown, String disabledReason) {
        public boolean exhausted(){return budget>0&&total>=budget;}
        public int remaining(){return budget==0?Integer.MAX_VALUE-1:Math.max(0,budget-total);}
    }

    private final Path file;
    private final int configuredBudget;
    private final String provider;
    private final boolean initialRemoteRequired;
    private final AtomicBoolean closing = new AtomicBoolean();
    private final CompletableFuture<Snapshot> ready = new CompletableFuture<>();
    private final CompletableFuture<Void> closed = new CompletableFuture<>();
    private final ThreadPoolExecutor writer;
    private volatile Snapshot snapshot;
    private volatile String error = NONE;
    private volatile String status = "loading";
    // Writer-owned, never read by callers.
    private FileChannel channel;
    private FileLock lock;
    private long sequence;
    private boolean failed;
    private final BitSet knownUsage = new BitSet();

    public ApiRunLedger(Path file, int configuredBudget, String provider) {
        this(file, configuredBudget, provider, false);
    }

    public ApiRunLedger(Path file, int configuredBudget, String provider, boolean initialRemoteRequired) {
        this(file, configuredBudget, provider, initialRemoteRequired, false);
    }

    /** Only a newly created gameplay ledger starts in local mode. A saved choice always wins. */
    public static ApiRunLedger localByDefault(Path file, int configuredBudget, String provider) {
        return new ApiRunLedger(file, configuredBudget, provider, false, true);
    }

    private ApiRunLedger(Path file, int configuredBudget, String provider, boolean initialRemoteRequired,
                         boolean initializeLocalMode) {
        this.file = Objects.requireNonNull(file).toAbsolutePath().normalize();
        if (configuredBudget < 0 || configuredBudget > 512) throw new IllegalArgumentException("ledger-budget");
        if (provider == null || !provider.matches("[A-Za-z0-9._-]{1,64}"))
            throw new IllegalArgumentException("ledger-provider");
        this.configuredBudget = configuredBudget;
        this.provider = provider;
        this.initialRemoteRequired = initialRemoteRequired;
        writer = new ThreadPoolExecutor(1, 1, 0, TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(QUEUE_CAPACITY), runnable -> {
                    Thread thread = new Thread(runnable, "jev-api-ledger-writer");
                    // Normal JVM exit must not abandon accepted intent/usage writes.
                    thread.setDaemon(false);
                    return thread;
                }) {
            @Override protected void terminated() { releaseHandles(); }
        };
        writer.execute(() -> {
            try {
                load(initializeLocalMode);
                status = closing.get() ? "closing" : "ready";
                ready.complete(snapshot);
            } catch (Exception failure) {
                fatal(failure);
                ready.completeExceptionally(failure);
            }
        });
    }

    public CompletableFuture<Snapshot> ready() { return ready; }
    public CompletableFuture<Void> closed() { return closed; }
    public Snapshot snapshot() { return snapshot; }
    public String status() { return status; }
    public String error() { return error; }

    public CompletableFuture<Snapshot> intent(boolean required) {
        return submit(() -> {
            Snapshot old = snapshot;
            if (old.intentKnown() && old.remoteRequired() == required) return old;
            append("INTENT|" + (required ? "1" : "0"));
            return new Snapshot(old.runId(), old.budget(), old.total(), old.inputTokens(), old.outputTokens(),
                    old.usageKnown(), required, true, old.disabledReason());
        });
    }

    /** The returned future is the permission barrier: reserve receipt is forced before success. */
    public CompletableFuture<Snapshot> reserve(int expectedOrdinal) {
        return submit(() -> {
            Snapshot old = snapshot;
            if (!NONE.equals(old.disabledReason())) throw problem("ledger-disabled");
            if (!old.intentKnown() || !old.remoteRequired()) throw problem("ledger-local-intent");
            if (old.exhausted()) throw problem("ledger-budget-exhausted");
            if (expectedOrdinal != Math.addExact(old.total(),1)) throw problem("ledger-reserve-ordinal");
            append("RESERVE|" + expectedOrdinal);
            return new Snapshot(old.runId(), old.budget(), expectedOrdinal, old.inputTokens(), old.outputTokens(),
                    old.usageKnown(), old.remoteRequired(), old.intentKnown(), old.disabledReason());
        });
    }

    public CompletableFuture<Snapshot> usage(int ordinal, long input, long output) {
        return submit(() -> {
            Snapshot old = snapshot;
            if (ordinal < 1 || ordinal > old.total() || input < 0 || output < 0 || knownUsage.get(ordinal))
                throw problem("ledger-usage-invalid");
            long nextInput, nextOutput;
            try {
                nextInput = Math.addExact(old.inputTokens(), input);
                nextOutput = Math.addExact(old.outputTokens(), output);
            } catch (ArithmeticException overflow) { throw problem("ledger-token-overflow"); }
            append("USAGE|" + ordinal + "|" + input + "|" + output);
            knownUsage.set(ordinal);
            return new Snapshot(old.runId(), old.budget(), old.total(), nextInput, nextOutput,
                    old.usageKnown() + 1, old.remoteRequired(), old.intentKnown(), old.disabledReason());
        });
    }

    public CompletableFuture<Snapshot> disable(String reason) {
        return submit(() -> {
            if (!"AUTHENTICATION".equals(reason) && !"CONFIGURATION".equals(reason))
                throw problem("ledger-disable-reason");
            Snapshot old = snapshot;
            if (reason.equals(old.disabledReason())) return old;
            if (!NONE.equals(old.disabledReason())) throw problem("ledger-already-disabled");
            append("DISABLE|" + reason);
            return new Snapshot(old.runId(), old.budget(), old.total(), old.inputTokens(), old.outputTokens(),
                    old.usageKnown(), old.remoteRequired(), old.intentKnown(), reason);
        });
    }

    @FunctionalInterface private interface Change { Snapshot apply() throws IOException; }
    private CompletableFuture<Snapshot> submit(Change change) {
        CompletableFuture<Snapshot> result = new CompletableFuture<>();
        if (closing.get()) { result.completeExceptionally(problem("ledger-closed")); return result; }
        try {
            writer.execute(() -> {
                try {
                    if (failed || snapshot == null) throw problem("ledger-unavailable");
                    Snapshot next = change.apply();
                    snapshot = next;
                    result.complete(next);
                } catch (IOException diskFailure) {
                    fatal(diskFailure); result.completeExceptionally(diskFailure);
                } catch (RuntimeException rejected) { result.completeExceptionally(rejected); }
            });
        } catch (RejectedExecutionException busy) { result.completeExceptionally(problem("ledger-queue-unavailable")); }
        return result;
    }

    private void load(boolean initializeLocalMode) throws IOException {
        Files.createDirectories(file.getParent());
        boolean created;
        try {
            channel = FileChannel.open(file, StandardOpenOption.CREATE_NEW, StandardOpenOption.READ, StandardOpenOption.WRITE);
            created = true;
        } catch (FileAlreadyExistsException existing) {
            channel = FileChannel.open(file, StandardOpenOption.READ, StandardOpenOption.WRITE);
            created = false;
        }
        try { lock = channel.tryLock(); }
        catch (java.nio.channels.OverlappingFileLockException occupied) { throw new IOException("ledger-lock-occupied"); }
        if (lock == null) throw new IOException("ledger-lock-occupied");
        long size = channel.size();
        if (configuredBudget>0&&size > MAX_BYTES) throw new IOException("ledger-file-capacity");
        if (created) {
            UUID id = UUID.randomUUID();
            writeLine("0|HEADER|1|" + provider + "|" + id + "|" + configuredBudget + "|" + (initialRemoteRequired ? "1" : "0"));
            sequence = 0;
            if (initializeLocalMode) append("INTENT|0");
            snapshot = new Snapshot(id, configuredBudget, 0, 0, 0, 0, initialRemoteRequired, initializeLocalMode, NONE);
            return;
        }
        if (size == 0) throw new IOException("ledger-header-missing");
        if(configuredBudget==0){
            var last=ByteBuffer.allocate(1);channel.read(last,size-1);
            if(last.array()[0]!='\n')throw new IOException("ledger-truncated");
            channel.position(0);
            var reader=new BufferedReader(Channels.newReader(channel,StandardCharsets.US_ASCII));
            String line;long index=0;
            while((line=reader.readLine())!=null)replay(line,index++);
            checkConfiguredBudget();channel.position(size);return;
        }
        ByteBuffer bytes = ByteBuffer.allocate((int)size);
        while (bytes.hasRemaining()) if (channel.read(bytes) < 0) throw new IOException("ledger-truncated");
        byte[] data = bytes.array();
        if (data[data.length - 1] != '\n') throw new IOException("ledger-truncated");
        for (byte value : data) if (value != '\n' && (value < 32 || value > 126)) throw new IOException("ledger-encoding");
        String[] lines = new String(data, StandardCharsets.US_ASCII).split("\n", -1);
        for (int i = 0; i < lines.length - 1; i++) replay(lines[i], i);
        checkConfiguredBudget();
        channel.position(size);
    }
    private void checkConfiguredBudget() throws IOException {
        if(configuredBudget==snapshot.budget())return;
        if(snapshot.budget()>0&&(configuredBudget==0||configuredBudget>snapshot.budget()))
            throw new IOException("ledger-budget-expansion");
        throw new IOException("ledger-budget-mismatch");
    }

    private void replay(String line, long expectedSequence) throws IOException {
        if (line.length() > 256) throw new IOException("ledger-line-capacity");
        int checksumStart = line.lastIndexOf('|');
        if (checksumStart < 0) throw new IOException("ledger-format");
        String payload = line.substring(0, checksumStart);
        if (!checksum(payload).equals(line.substring(checksumStart + 1))) throw new IOException("ledger-checksum");
        String[] fields = payload.split("\\|", -1);
        try {
            if (number(fields[0]) != expectedSequence) throw problem("ledger-sequence");
            if (expectedSequence == 0) {
                if (fields.length != 7 || !fields[1].equals("HEADER") || !fields[2].equals("1")
                        || !fields[3].equals(provider)) throw problem("ledger-header");
                UUID id = UUID.fromString(fields[4]);
                if (!id.toString().equals(fields[4])) throw problem("ledger-run-id");
                int budget = Math.toIntExact(number(fields[5]));
                if (budget < 0 || budget > 512) throw problem("ledger-budget");
                snapshot = new Snapshot(id, budget, 0, 0, 0, 0, bool(fields[6]), false, NONE);
            } else {
                Snapshot old = snapshot;
                switch (fields[1]) {
                    case "INTENT" -> {
                        if (fields.length != 3) throw problem("ledger-intent");
                        snapshot = new Snapshot(old.runId(), old.budget(), old.total(), old.inputTokens(), old.outputTokens(),
                                old.usageKnown(), bool(fields[2]), true, old.disabledReason());
                    }
                    case "RESERVE" -> {
                        if (fields.length != 3) throw problem("ledger-reserve");
                        int ordinal = Math.toIntExact(number(fields[2]));
                        if (!old.intentKnown() || !old.remoteRequired() || !NONE.equals(old.disabledReason())
                                || ordinal != Math.addExact(old.total(),1) || old.budget()>0&&ordinal > old.budget()) throw problem("ledger-reserve");
                        snapshot = new Snapshot(old.runId(), old.budget(), ordinal, old.inputTokens(), old.outputTokens(),
                                old.usageKnown(), old.remoteRequired(), old.intentKnown(), old.disabledReason());
                    }
                    case "USAGE" -> {
                        if (fields.length != 5) throw problem("ledger-usage");
                        int ordinal = Math.toIntExact(number(fields[2]));
                        if (ordinal < 1 || ordinal > old.total() || knownUsage.get(ordinal)) throw problem("ledger-usage");
                        long input = number(fields[3]), output = number(fields[4]);
                        snapshot = new Snapshot(old.runId(), old.budget(), old.total(), Math.addExact(old.inputTokens(), input),
                                Math.addExact(old.outputTokens(), output), old.usageKnown() + 1, old.remoteRequired(), old.intentKnown(), old.disabledReason());
                        knownUsage.set(ordinal);
                    }
                    case "DISABLE" -> {
                        if (fields.length != 3 || !NONE.equals(old.disabledReason())
                                || !(fields[2].equals("AUTHENTICATION") || fields[2].equals("CONFIGURATION")))
                            throw problem("ledger-disable");
                        snapshot = new Snapshot(old.runId(), old.budget(), old.total(), old.inputTokens(), old.outputTokens(),
                                old.usageKnown(), old.remoteRequired(), old.intentKnown(), fields[2]);
                    }
                    default -> throw problem("ledger-record-type");
                }
            }
            sequence = expectedSequence;
        } catch (RuntimeException invalid) { throw new IOException("ledger-invalid-record", invalid); }
    }

    private static long number(String text) {
        if (!text.matches("0|[1-9][0-9]*")) throw problem("ledger-number");
        return Long.parseLong(text);
    }
    private static boolean bool(String value) {
        if (value.equals("0")) return false;
        if (value.equals("1")) return true;
        throw problem("ledger-boolean");
    }
    private void append(String payload) throws IOException {
        writeLine((sequence + 1) + "|" + payload);
        sequence++;
    }
    private void writeLine(String payload) throws IOException {
        byte[] bytes = (payload + "|" + checksum(payload) + "\n").getBytes(StandardCharsets.US_ASCII);
        if (configuredBudget>0&&channel.size() > MAX_BYTES - bytes.length) throw new IOException("ledger-file-capacity");
        ByteBuffer buffer = ByteBuffer.wrap(bytes);
        while (buffer.hasRemaining()) channel.write(buffer);
        channel.force(true);
    }
    private static String checksum(String text) {
        CRC32 checksum = new CRC32();
        checksum.update(text.getBytes(StandardCharsets.US_ASCII));
        return String.format(java.util.Locale.ROOT, "%08x", checksum.getValue());
    }
    private static IllegalStateException problem(String code) { return new IllegalStateException(code); }
    private void fatal(Exception failure) {
        failed = true;
        error = failure instanceof IOException ? failure.getMessage() : "ledger-startup-failed";
        status = "failed";
    }
    /** Nonblocking ordered drain. The service must close its HTTP dispatch gate before calling this. */
    @Override public void close() {
        if (closing.compareAndSet(false, true)) { status = "closing"; writer.shutdown(); }
    }
    private void releaseHandles() {
        try {
            if (lock != null && lock.isValid()) lock.release();
            if (channel != null) channel.close();
            status = "closed";
            closed.complete(null);
        } catch (IOException failure) {
            error = "ledger-close-failed";
            if (channel != null) try { channel.close(); } catch (IOException ignored) { }
            status = "failed";
            closed.completeExceptionally(failure);
        }
    }
}
