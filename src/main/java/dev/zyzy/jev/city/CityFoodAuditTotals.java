package dev.zyzy.jev.city;

import java.util.EnumMap;
import java.util.Map;

/** Diagnostic arithmetic only; never an economic balance or a decision input. */
public final class CityFoodAuditTotals {
    public enum Cause { NATIVE_PRODUCED, JAVA_PRODUCED, NATIVE_SEEDS, JAVA_SEEDS,
        NATIVE_PLANTED, NATIVE_PLANT_FAILED, BREEDING_CARROTS, GROUND_EXPIRED, GROUND_DESTROYED }
    public static final long MAX_COUNTER = 1_000_000_000L;
    private final EnumMap<Cause, Long> counters = new EnumMap<>(Cause.class);
    private boolean valid = true;
    public void add(Cause cause, long amount) {
        long previous = counters.getOrDefault(cause, 0L);
        if (amount < 0 || amount > MAX_COUNTER || previous > MAX_COUNTER - amount) {
            valid = false; return;
        }
        counters.put(cause, previous + amount);
    }
    public long get(Cause cause) { return counters.getOrDefault(cause, 0L); }
    public Map<Cause, Long> counters() { return Map.copyOf(counters); }
    public boolean valid() { return valid; }
    public long expected(long initial, long consumedMeals) {
        if (initial < 0 || consumedMeals < 0) throw new IllegalArgumentException("audit-negative-input");
        return Math.addExact(initial, get(Cause.NATIVE_PRODUCED) + get(Cause.JAVA_PRODUCED))
                - get(Cause.NATIVE_SEEDS) - get(Cause.JAVA_SEEDS)
                - get(Cause.BREEDING_CARROTS) - get(Cause.GROUND_EXPIRED)
                - get(Cause.GROUND_DESTROYED) - consumedMeals;
    }
}
