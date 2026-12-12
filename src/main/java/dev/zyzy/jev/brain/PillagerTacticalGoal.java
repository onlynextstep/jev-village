package dev.zyzy.jev.brain;

import dev.zyzy.jev.action.PillagerActionExecutor;
import dev.zyzy.jev.action.TacticalPlanner;
import dev.zyzy.jev.ai.Action;

import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.mob.PillagerEntity;
import net.minecraft.item.Items;
import java.util.EnumSet;

public final class PillagerTacticalGoal extends Goal {
    private final PillagerEntity entity;
    private final PillagerController controller;
    private final PillagerActionExecutor executor;
    private final TacticalPlanner planner;

    public PillagerTacticalGoal(PillagerEntity entity) {
        this.entity = entity;
        planner = new TacticalPlanner(entity);
        controller = new PillagerController(entity, planner);
        executor = new PillagerActionExecutor(entity, planner);
        setControls(EnumSet.of(Control.MOVE, Control.LOOK));
    }

    @Override public boolean canStart() {
        return entity.getTarget() != null && entity.getTarget().isAlive() && entity.isHolding(Items.CROSSBOW);
    }
    @Override public boolean shouldContinue() { return canStart(); }
    @Override public boolean shouldRunEveryTick() { return true; }
    @Override public void start() { controller.start(false); }
    @Override public void tick() {
        controller.tick();
        if (executor.tick(controller.decision().action())) controller.executed();
        else controller.executionFailed();
    }
    @Override public void stop() {
        controller.stop();
        executor.stop();
    }
    public String debug() { return controller.debug() + executor.debug() + planner.debug(); }
    public boolean force(Action action) { return controller.force(action); }
    public void recordAttack() { controller.recordAttack(); }
    public void clearPerception() { controller.clearPerception(); }
    public void memoryChanged() { controller.memoryChanged(); }
    public Goal patrolGoal() { return new LocalPatrolGoal(); }
    private final class LocalPatrolGoal extends Goal {
        private long until, nextStart;
        LocalPatrolGoal() { setControls(EnumSet.of(Control.MOVE, Control.LOOK)); }
        private boolean permitted() {
            return controller.tacticsEnabled() && entity.isAlive()
                    && (entity.getTarget() == null || !entity.getTarget().isAlive())
                    && !entity.hasActiveRaid() && !entity.hasPatrolTarget()
                    && entity.isHolding(Items.CROSSBOW);
        }
        @Override public boolean canStart() {
            return permitted() && entity.getWorld().getTime() >= nextStart;
        }
        @Override public boolean shouldContinue() {
            return permitted() && entity.getWorld().getTime() < until;
        }
        @Override public boolean shouldRunEveryTick() { return true; }
        @Override public void start() {
            until = entity.getWorld().getTime() + 100;
            controller.start(true);
        }
        @Override public void tick() { PillagerTacticalGoal.this.tick(); }
        @Override public void stop() {
            nextStart = entity.getWorld().getTime() + 80;
            PillagerTacticalGoal.this.stop();
        }
    }
}
