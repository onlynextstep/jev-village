package dev.zyzy.jev.network;

import java.util.*;

/** Pure scheduling state. Every method must be invoked on the owning server thread.
 * Poll reserves a request before its caller captures a fresh immutable observation.
 * No observations, entities, futures, credentials or networking are stored here. */
public final class JevScheduler {
    public static final long SECOND = 1_000_000_000L;
    public static final int MAX_REQUEST_BUDGET = 512;
    public static final long ENTITY_COOLDOWN_TICKS = 20;
    private final String runId;
    private final int budget;
    private final ArrayDeque<UUID> rotation = new ArrayDeque<>();
    private final Map<UUID, Long> lastTicks = new HashMap<>();
    private final Map<Long, Receipt> receipts = new HashMap<>();
    private boolean enabled, closed, probeRequired;
    private Failure disabledReason;
    private long generation, nextRequestId, nextDispatchNanos;
    private long blockedUntilNanos = Long.MIN_VALUE;
    private boolean hasDispatched;
    private int inFlight, succeeded, failed, cancelled, late, consecutiveErrors;
    private long inputTokens, outputTokens;

    public JevScheduler(String runId, int budget) {
        this(runId, budget, 0, 0, 0, null);
    }

    /** Restores spent authorization, never observations or in-flight work. */
    public JevScheduler(String runId, int budget, int spent, long input, long output, Failure disabled) {
        if (runId == null || runId.isBlank() || budget < 0 || budget > MAX_REQUEST_BUDGET)
            throw new IllegalArgumentException("A named game run requires an unlimited (0) or finite budget up to " + MAX_REQUEST_BUDGET);
        if (spent < 0 || (budget > 0 && spent > budget) || input < 0 || output < 0)
            throw new IllegalArgumentException("Invalid restored authorization counters");
        this.runId = runId;
        this.budget = budget;
        nextRequestId = spent;
        inputTokens = input;
        outputTokens = output;
        disabledReason = disabled;
    }

    public void register(UUID id) {
        Objects.requireNonNull(id);
        if (!closed && !rotation.contains(id)) rotation.addLast(id);
    }

    public void unregister(UUID id) {
        rotation.remove(id);
        for (Receipt receipt : receipts.values())
            if (receipt.active && receipt.dispatch.entityId().equals(id)) cancel(receipt.dispatch);
    }

    /** Caller cancels corresponding HTTP futures as well. Switching never resets budget or backoff. */
    public void setEnabled(boolean value) {
        if (value && (closed || disabledReason != null || exhausted())) return;
        if (enabled == value) return;
        enabled = value;
        generation++;
        if (!value) cancelAll();
    }

    public void close() {
        setEnabled(false);
        closed = true;
        generation++;
        cancelAll();
        rotation.clear();
    }

    boolean acceptsReservations() {
        return enabled && !closed && disabledReason == null && !exhausted();
    }

    public Optional<Dispatch> poll(long nowNanos, long tick) {
        if (!acceptsReservations()
                || inFlight >= 2 || (probeRequired && inFlight > 0)
                || (hasDispatched && nowNanos < nextDispatchNanos)
                || nowNanos < blockedUntilNanos) return Optional.empty();
        int count = rotation.size();
        while (count-- > 0) {
            UUID id = rotation.removeFirst();
            rotation.addLast(id);
            Long lastTick = lastTicks.get(id);
            if ((lastTick != null && tick - lastTick < ENTITY_COOLDOWN_TICKS) || activeFor(id)) continue;
            Dispatch dispatch = new Dispatch(++nextRequestId, id, generation, nowNanos, probeRequired);
            receipts.put(dispatch.requestId(), new Receipt(dispatch));
            lastTicks.put(id, tick);
            inFlight++;
            hasDispatched = true;
            nextDispatchNanos = addSaturated(nowNanos, SECOND);
            // The final paid request may complete; further dispatch is already prohibited.
            // Budget exhaustion is exposed as disabled in snapshot; retain mode for explicit invalidation.
            return Optional.of(dispatch);
        }
        return Optional.empty();
    }

    /** Called only after durable reservation; the fresh capture clock starts here. */
    public Optional<Dispatch> activateReserved(Dispatch selected, long nowNanos, long tick) {
        Receipt receipt = find(selected);
        if (receipt == null || !receipt.active || selected.generation() != generation || closed
                || disabledReason != null || !enabled) return Optional.empty();
        Dispatch fresh = new Dispatch(selected.requestId(), selected.entityId(), selected.generation(), nowNanos, selected.probe());
        receipt.dispatch = fresh;
        lastTicks.put(fresh.entityId(), tick);
        return Optional.of(fresh);
    }

    /** Returns true only for a still-current completion. Late usage is counted once, but never applied. */
    public boolean complete(Dispatch dispatch, Outcome outcome, long nowNanos) {
        Objects.requireNonNull(outcome);
        Receipt receipt = find(dispatch);
        if (receipt == null || receipt.reported) return false;
        receipt.reported = true;
        // A duplicate completion now finds no receipt. Unlimited runs do not retain
        // every completed request merely to reject the same callback again.
        receipts.remove(dispatch.requestId());
        inputTokens = addSaturated(inputTokens, outcome.inputTokens());
        outputTokens = addSaturated(outputTokens, outcome.outputTokens());
        if (!receipt.active || dispatch.generation() != generation || closed) { late++; return false; }
        receipt.active = false;
        inFlight--;
        if (outcome.failure() == null) {
            succeeded++;
            // A response started before a circuit opened cannot close that circuit.
            if (!probeRequired || dispatch.probe()) {
                consecutiveErrors = 0;
                probeRequired = false;
                // Another already-in-flight success cannot shorten Retry-After or backoff.
            }
        } else {
            failed++;
            Failure failure = outcome.failure();
            if (failure == Failure.AUTHENTICATION || failure == Failure.CONFIGURATION) {
                disabledReason = failure;
                enabled = false;
                generation++;
                cancelAll();
            } else if (failure.retryable()) {
                consecutiveErrors++;
                long delay = Math.max(outcome.retryAfterNanos(), SECOND << Math.min(4, consecutiveErrors - 1));
                if (consecutiveErrors >= 3 || dispatch.probe()) {
                    probeRequired = true;
                    delay = Math.max(delay, 30 * SECOND);
                }
                blockedUntilNanos = Math.max(blockedUntilNanos, addSaturated(nowNanos, delay));
            } else if (dispatch.probe()) {
                probeRequired = true;
                consecutiveErrors = Math.max(3, consecutiveErrors);
                blockedUntilNanos = addSaturated(nowNanos, 30 * SECOND);
            }
        }
        return true;
    }

    public void cancel(Dispatch dispatch) {
        Receipt receipt = find(dispatch);
        if (receipt == null || !receipt.active) return;
        receipt.active = false;
        inFlight--;
        failed++;
        cancelled++;
    }

    /** Only for reservations/captures with no HTTP future; never refunds the ordinal. */
    public void cancelUnsent(Dispatch dispatch) {
        Receipt receipt = find(dispatch);
        if (receipt == null) return;
        cancel(dispatch);
        receipts.remove(dispatch.requestId());
    }

    private boolean exhausted() { return budget > 0 && nextRequestId >= budget; }
    int retainedReceipts() { return receipts.size(); }

    public Snapshot snapshot() {
        return new Snapshot(runId, budget, (int) nextRequestId, succeeded, failed, cancelled, late,
                inFlight, inputTokens, outputTokens, enabled && !exhausted(), closed, generation,
                disabledReason, probeRequired, blockedUntilNanos, nextDispatchNanos);
    }

    private Receipt find(Dispatch dispatch) {
        if (dispatch == null) return null;
        Receipt receipt = receipts.get(dispatch.requestId());
        return receipt != null && receipt.dispatch.equals(dispatch) ? receipt : null;
    }

    private boolean activeFor(UUID id) {
        return receipts.values().stream().anyMatch(r -> r.active && r.dispatch.entityId().equals(id));
    }

    private void cancelAll() {
        for (Receipt receipt : receipts.values()) if (receipt.active) cancel(receipt.dispatch);
    }

    private static long addSaturated(long value, long increment) {
        return value > Long.MAX_VALUE - increment ? Long.MAX_VALUE : value + increment;
    }

    private static final class Receipt {
        Dispatch dispatch;
        boolean active = true, reported;
        Receipt(Dispatch dispatch) { this.dispatch = dispatch; }
    }

    public record Dispatch(long requestId, UUID entityId, long generation, long startedNanos, boolean probe) {}
    public record Snapshot(String runId, int budget, int total, int succeeded, int failed, int cancelled, int late,
                           int inFlight, long inputTokens, long outputTokens, boolean enabled, boolean closed,
                           long generation, Failure disabledReason, boolean probeRequired,
                           long blockedUntilNanos, long nextDispatchNanos) {
        public boolean unlimited() { return budget == 0; }
        public boolean exhausted() { return budget > 0 && total >= budget; }
    }
    public enum Failure {
        AUTHENTICATION, CONFIGURATION, RATE_LIMIT, OVERLOADED, SERVER, NETWORK, TIMEOUT,
        INVALID_RESPONSE, CANCELLED;
        public boolean retryable() {
            return this == RATE_LIMIT || this == OVERLOADED || this == SERVER || this == NETWORK || this == TIMEOUT;
        }
    }
    public record Outcome(Failure failure, long retryAfterNanos, long inputTokens, long outputTokens) {
        public Outcome {
            if (retryAfterNanos < 0 || inputTokens < 0 || outputTokens < 0)
                throw new IllegalArgumentException("Negative outcome counters");
        }
        public static Outcome success(long input, long output) { return new Outcome(null, 0, input, output); }
        public static Outcome failure(Failure failure, long retryAfterNanos) {
            return new Outcome(Objects.requireNonNull(failure), retryAfterNanos, 0, 0);
        }
    }
}
