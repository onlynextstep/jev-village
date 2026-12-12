package dev.zyzy.jev.action;

import dev.zyzy.jev.ai.Action;
import net.minecraft.entity.ai.NoPenaltyTargeting;
import net.minecraft.entity.ai.goal.CrossbowAttackGoal;
import net.minecraft.entity.mob.PillagerEntity;
import net.minecraft.util.math.Vec3d;

/** Owns vanilla combat lifecycle; only invoked from server-side Goal callbacks. */
public final class PillagerActionExecutor {
    private static final int[] RETREAT_HORIZONTAL_RANGES = {8, 4, 16};
    private static final int[] RETREAT_VERTICAL_RANGES = {0, 0, 7};
    private final PillagerEntity entity;
    private final TacticalPlanner planner;
    private final FriendlyFirePlanner friendlyFire;
    private CrossbowAttackGoal<PillagerEntity> combat;
    private boolean combatRunning;
    private long nextPathTick;
    private Action previous = Action.IDLE;
    private long retreatPathAttempts;
    private long retreatPathFailures;
    private long retreatNavigationSearches;
    private String lastRetreatPathStatus = "IDLE";

    public PillagerActionExecutor(PillagerEntity entity, TacticalPlanner planner) {
        this.entity = entity;
        this.planner = planner;
        this.friendlyFire = new FriendlyFirePlanner(entity);
        this.combat = new CrossbowAttackGoal<>(entity, 1.0, 8.0f);
    }

    public boolean tick(Action action) {
        boolean fighting = action == Action.CHASE || action == Action.ATTACK;
        if (!fighting && combatRunning) {
            // Verified against 1.21.1 Yarn through minecraft-dev-mcp:
            // vanilla stop() clears the actor's target. Tactical movement still
            // requires its target identity and the planner's last-visible anchor.
            var retreatTarget = entity.getTarget();
            combat.stop();
            if ((action == Action.RETREAT || action.tacticalMovement())
                    && retreatTarget != null && retreatTarget.isAlive()) {
                entity.setTarget(retreatTarget);
            }
            combat = new CrossbowAttackGoal<>(entity, 1.0, 8.0f);
            combatRunning = false;
        }
        if (action != previous) {
            if (previous.tacticalMovement()) planner.cancelMovement();
            entity.getNavigation().stop();
            friendlyFire.reset();
            nextPathTick = 0;
            previous = action;
        }
        if (action.tacticalMovement()) {
            return planner.start(action);
        } else if (fighting) {
            if (!combatRunning) {
                combat.start();
                combatRunning = true;
            }
            var target = entity.getTarget();
            if (target == null || !friendlyFire.holdFire(target)) combat.tick();
        } else if (action == Action.RETREAT && entity.getTarget() != null) {
            entity.getLookControl().lookAt(entity.getTarget(), 30.0f, 30.0f);
            long now = entity.getWorld().getTime();
            if (now >= nextPathTick) {
                nextPathTick = now + 20;
                retreatPathAttempts++;
                selectRetreatPath(entity.getTarget().getPos());
            }
        }
        // Acceptance by the vanilla delegate is not proof of a shot or retreat;
        // those outcomes remain separately observable in runtime evidence.
        return true;
    }

    private void selectRetreatPath(Vec3d threat) {
        // 1.21.1 Yarn FuzzyPositions samples only ten candidates per findFrom.
        // Sampling fifteen vertical layers wastes most candidates on unsupported air
        // on level terrain. Try that terrain first, then retain the vanilla hill search.
        double minimumDistance = Math.hypot(entity.getX() - threat.x, entity.getZ() - threat.z) + 2.0;
        boolean hadCandidate = false;
        for (int i = 0; i < RETREAT_HORIZONTAL_RANGES.length; i++) {
            Vec3d destination = NoPenaltyTargeting.findFrom(entity,
                    RETREAT_HORIZONTAL_RANGES[i], RETREAT_VERTICAL_RANGES[i], threat);
            if (destination == null || Math.hypot(destination.x - threat.x, destination.z - threat.z) < minimumDistance) {
                continue;
            }
            hadCandidate = true;
            var navigation = entity.getNavigation();
            retreatNavigationSearches++;
            var path = navigation.findPathTo(destination.x, destination.y, destination.z, 1);
            // startMovingAlong alone also accepts partial paths. Do not label those
            // as a route to safety or replace a usable route with a failed search.
            if (path != null && path.reachesTarget() && navigation.startMovingAlong(path, 1.2)) {
                lastRetreatPathStatus = "NAVIGATING";
                return;
            }
        }
        retreatPathFailures++;
        lastRetreatPathStatus = hadCandidate ? "UNREACHABLE" : "NO_CANDIDATE";
    }

    public String debug() {
        boolean idle = entity.getNavigation().isIdle();
        String status = lastRetreatPathStatus.equals("NAVIGATING") && idle ? "IDLE" : lastRetreatPathStatus;
        return " retreatPathAttempts=" + retreatPathAttempts
                + " retreatPathFailures=" + retreatPathFailures
                + " retreatNavigationSearches=" + retreatNavigationSearches
                + " retreatMaxSearchesPerAttempt=" + RETREAT_HORIZONTAL_RANGES.length
                + " lastRetreatPath=" + status
                + friendlyFire.debug()
                + " combatActive=" + combatRunning
                + " usingItem=" + entity.isUsingItem()
                + " navigation=" + (idle ? "IDLE" : "NAVIGATING");
    }

    public void stop() {
        if (combatRunning) combat.stop();
        combat = new CrossbowAttackGoal<>(entity, 1.0, 8.0f);
        combatRunning = false;
        previous = Action.IDLE;
        planner.cancelMovement();
        friendlyFire.reset();
        entity.getNavigation().stop();
    }
}
