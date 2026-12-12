package dev.zyzy.jev.perception;

/** Per-entity, server-thread-owned event timestamp; no world/entity references. */
public final class RecentAttackSensor {
    public static final long TTL_TICKS = 40;
    private long lastAttackTick;
    private boolean recorded;

    public void record(long tick) {
        lastAttackTick = tick;
        recorded = true;
    }

    /** Expiration and clock rollback discard the event so it cannot reappear later. */
    public long age(long now) {
        if (!recorded) return -1;
        long age = now - lastAttackTick;
        if (now < lastAttackTick || age < 0 || age >= TTL_TICKS) {
            clear();
            return -1;
        }
        return age;
    }

    public boolean active(long now) { return age(now) >= 0; }

    public void clear() {
        recorded = false;
        lastAttackTick = 0;
    }
}
