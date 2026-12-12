package dev.zyzy.jev.brain;

import dev.zyzy.jev.ai.Observation;
import java.util.Objects;
import java.util.UUID;

/** Token/target/age checks shared by the controller and its tests. */
public final class DecisionGuard {
    public static final long MAX_AGE_TICKS = 40;
    private long generation;

    public long begin() { return ++generation; }
    public void invalidate() { generation++; }

    public boolean accepts(long token, Observation observation, long now, UUID target, boolean alive) {
        long age = now - observation.tick();
        return alive && token == generation && age >= 0 && age <= MAX_AGE_TICKS
                && Objects.equals(observation.targetId(), target);
    }
}
