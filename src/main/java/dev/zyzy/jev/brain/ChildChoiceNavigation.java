package dev.zyzy.jev.brain;

import net.minecraft.entity.passive.VillagerEntity;

/** Server-thread walking inputs only; never a physical or persistent asset lock. */
public final class ChildChoiceNavigation {
    private ChildChoiceNavigation() { }

    /** Call after Brain/chief updates and before the native MoveControl.tick. */
    public static void pause(VillagerEntity entity) {
        entity.getNavigation().stop();
        skipMovementInput(entity);
    }

    /** Neutralize this frame's walk input without stopping navigation or changing the path. */
    public static void skipMovementInput(VillagerEntity entity) {
        var movement = entity.getMoveControl();
        // stop() does not retire this frame's MOVE_TO. Reset STRAFE/JUMPING first:
        // moveTo alone preserves JUMPING, and ticking zero STRAFE can walk forward
        // on an unwalkable node in Minecraft 1.21.1.
        movement.strafeTo(0, 0);
        movement.moveTo(entity.getX(), entity.getY(), entity.getZ(), 0);
        entity.setForwardSpeed(0);
        entity.setSidewaysSpeed(0);
    }
}
