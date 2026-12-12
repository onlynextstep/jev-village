package dev.zyzy.jev.network;

/**
 * Server-thread timing for one candidate, without world or clock access.
 * Keep the same instance while that candidate waits for the scheduler or durable reservation.
 * A cancellation is terminal; a genuinely new candidate needs a new instance and generation.
 */
public final class JevChoiceWait {
    public static final long QUEUE_NANOS = 30_000_000_000L;
    public static final long REPLY_NANOS = 2_000_000_000L;
    public static final long REPLY_TICKS = 40L;

    public enum Phase { QUEUED, IN_FLIGHT, CANCELLED, EXPIRED }

    private final long queuedTick;
    private final long queuedNanos;
    private long observedTick;
    private long startedNanos;
    private Phase phase = Phase.QUEUED;

    public JevChoiceWait(long queuedTick, long queuedNanos) {
        if (queuedTick < 0) throw new IllegalArgumentException("queuedTick must be non-negative");
        this.queuedTick = queuedTick;
        this.queuedNanos = queuedNanos;
    }

    /** A long queue does not make the subsequently captured observation old. */
    public boolean canDispatch(long nowTick, long nowNanos) {
        return phase == Phase.QUEUED && !expired(nowTick, nowNanos);
    }

    /** Call immediately before fresh capture/HTTP, after the durable reservation ACK. */
    public boolean beginRemote(long nowTick, long nowNanos) {
        if (!canDispatch(nowTick, nowNanos)) return false;
        observedTick = nowTick;
        startedNanos = nowNanos;
        phase = Phase.IN_FLIGHT;
        return true;
    }

    /** Identity, generation and target checks are separate and still mandatory. */
    public boolean replyFresh(long nowTick, long nowNanos) {
        return phase == Phase.IN_FLIGHT && !expired(nowTick, nowNanos);
    }

    /** Expiration is terminal, including a clock regression; reads cannot renew a deadline. */
    public boolean expired(long nowTick, long nowNanos) {
        if (phase == Phase.CANCELLED || phase == Phase.EXPIRED) return true;
        boolean fresh = phase == Phase.QUEUED
                ? nowTick >= queuedTick && within(nowNanos, queuedNanos, QUEUE_NANOS)
                : nowTick >= observedTick && within(nowTick, observedTick, REPLY_TICKS)
                    && within(nowNanos, startedNanos, REPLY_NANOS);
        if (!fresh) phase = Phase.EXPIRED;
        return !fresh;
    }

    public void cancel() {
        if (phase != Phase.EXPIRED) phase = Phase.CANCELLED;
    }

    public Phase phase() { return phase; }

    private static boolean within(long now, long start, long limit) {
        // No addition to a deadline can overflow. nanoTime may naturally cross MAX_VALUE;
        // subtraction remains valid for these short intervals. Negative/huge deltas fail closed.
        long elapsed = now - start;
        return elapsed >= 0 && elapsed < limit;
    }
}
