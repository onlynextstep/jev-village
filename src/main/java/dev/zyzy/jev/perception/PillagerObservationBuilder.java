package dev.zyzy.jev.perception;

import dev.zyzy.jev.ai.Action;
import dev.zyzy.jev.ai.Observation;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.PillagerEntity;
import java.util.Set;

public final class PillagerObservationBuilder {
    private PillagerObservationBuilder() {}

    public static Observation capture(PillagerEntity entity, Action action) {
        return capture(entity, action, Action.basicActions(), 0);
    }
    public static Observation capture(PillagerEntity entity, Action action, Set<Action> candidates, int visibleAllies) {
        return capture(entity, action, candidates, visibleAllies, false);
    }
    public static Observation capture(PillagerEntity entity, Action action, Set<Action> candidates, int visibleAllies,
                                      boolean recentlyAttacked) {
        LivingEntity target = entity.getTarget();
        if (target != null && !target.isAlive()) target = null;
        return new Observation(entity.getUuid(), entity.getWorld().getTime(),
                entity.getHealth(), entity.getMaxHealth(), target == null ? null : target.getUuid(),
                target == null ? Double.POSITIVE_INFINITY : entity.distanceTo(target),
                target != null && entity.getVisibilityCache().canSee(target), action, candidates, visibleAllies, recentlyAttacked,
                ((PillagerMemoryAccess) entity).jev$memory(target == null ? null : target.getUuid()));
    }
}
