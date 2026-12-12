package dev.zyzy.jev.action;

import dev.zyzy.jev.ai.Action;
import dev.zyzy.jev.ai.TacticalGeometry;
import dev.zyzy.jev.ai.TacticalGeometry.Point;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.pathing.LandPathNodeMaker;
import net.minecraft.entity.ai.pathing.MobNavigation;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.ai.pathing.PathNodeType;
import net.minecraft.entity.mob.PillagerEntity;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import java.util.*;

/** Server-thread-only, bounded local candidates. Never accepts remote coordinates. */
public final class TacticalPlanner {
    private record Candidate(Vec3d position, Path path, double score) {}
    private final PillagerEntity entity;
    private MobNavigation candidateNavigation;
    private final EnumMap<Action, Candidate> candidates = new EnumMap<>(Action.class);
    private Vec3d patrolAnchor;
    private Object patrolWorld;
    private Vec3d approachOrigin;
    private Vec3d lastVisibleTarget;
    private long lastVisibleTick = Long.MIN_VALUE;
    private UUID targetId;
    private long nextRefresh;
    private long searches;
    private int lastSearches;
    private int considered;
    private int allyCount;
    private List<PillagerEntity> allies = List.of();
    private PillagerEntity regroupAlly;
    private Action active;
    private Vec3d activeDestination;
    private String status = "IDLE";
    private String failureReason = "NONE";

    public TacticalPlanner(PillagerEntity entity) { this.entity = entity; }

    public void refresh() {
        if (patrolWorld != entity.getWorld()) {
            patrolWorld = entity.getWorld(); patrolAnchor = null;
            invalidate(); targetId = null;
            // A navigation owns its World and mutable currentTarget. Never use the
            // actor's live navigation to enumerate alternatives: that changes its
            // future recalculation target even when startMovingAlong is not called.
            candidateNavigation = new MobNavigation(entity, entity.getWorld());
            nextRefresh = 0;
        }
        long now = entity.getWorld().getTime();
        LivingEntity target = liveTarget();
        UUID id = target == null ? null : target.getUuid();
        if (!Objects.equals(id, targetId)) {
            invalidate();
            targetId = id;
            approachOrigin = entity.getPos();
        }
        if (target != null && entity.getVisibilityCache().canSee(target) && entity.squaredDistanceTo(target) <= 32 * 32) {
            lastVisibleTarget = target.getPos();
            lastVisibleTick = now;
        }
        if (lastVisibleTarget != null && now - lastVisibleTick > 100) {
            lastVisibleTarget = null;
            candidates.remove(Action.FLANK_LEFT); candidates.remove(Action.FLANK_RIGHT);
            if (active == Action.FLANK_LEFT || active == Action.FLANK_RIGHT) {
                entity.getNavigation().stop(); active = null; status = "FAILED"; failureReason = "ANCHOR_EXPIRED";
            }
        }
        if (active != null && activeDestination != null
                && (entity.getPos().squaredDistanceTo(activeDestination) <= 2.25
                || active == Action.REGROUP && regroupAlly != null && regroupAlly.isAlive()
                    && entity.squaredDistanceTo(regroupAlly) <= 16)) {
            entity.getNavigation().stop(); status = "ARRIVED";
        }
        if (now < nextRefresh) return;
        nextRefresh = now + 20;
        lastSearches = 0; considered = 0;
        candidates.clear();
        allies = entity.getWorld().getEntitiesByClass(PillagerEntity.class, entity.getBoundingBox().expand(32),
                other -> other != entity && other.isAlive() && entity.squaredDistanceTo(other) <= 32 * 32)
                .stream().sorted(Comparator.comparingDouble(entity::squaredDistanceTo)).limit(16)
                .filter(other -> entity.getVisibilityCache().canSee(other)).toList();
        allyCount = allies.size();
        regroupAlly = allies.isEmpty() ? null : allies.getFirst();
        if (patrolAnchor == null) patrolAnchor = entity.getPos();
        if (target == null) {
            select(Action.PATROL, TacticalGeometry.patrol(point(patrolAnchor)), patrolAnchor.y);
        } else if (lastVisibleTarget != null && approachOrigin != null) {
            select(Action.FLANK_LEFT, TacticalGeometry.flank(point(approachOrigin), point(lastVisibleTarget), true), lastVisibleTarget.y);
            select(Action.FLANK_RIGHT, TacticalGeometry.flank(point(approachOrigin), point(lastVisibleTarget), false), lastVisibleTarget.y);
        }
        if (regroupAlly != null && entity.squaredDistanceTo(regroupAlly) > 16) {
            select(Action.REGROUP, TacticalGeometry.regroup(point(regroupAlly.getPos())), regroupAlly.getY());
        }
        if (active == null && !status.equals("FAILED")) status = candidates.isEmpty() ? "NO_LEGAL_CANDIDATE" : "READY";
    }

    private void select(Action action, List<Point> points, double y) {
        Candidate best = null;
        for (Point point : points) {
            considered++;
            Vec3d destination = ground(point, y);
            if (destination == null || entity.getPos().squaredDistanceTo(destination) < 2.25) continue;
            if (action == Action.PATROL && destination.squaredDistanceTo(patrolAnchor) > 64) continue;
            double occupancy = allies.stream().mapToDouble(ally -> ally.getPos().distanceTo(destination)).min().orElse(32);
            if (occupancy < 1.5) continue;
            // Reserve one of the same twelve searches for actual route handoff.
            if (lastSearches >= 11) break;
            lastSearches++; searches++;
            Path path = candidateNavigation.findPathTo(destination.x, destination.y, destination.z, 0);
            if (!safePath(path, destination)) continue;
            double score = path.getLength() + entity.getPos().distanceTo(destination) * 0.1 + 3.0 / occupancy;
            if (action == Action.FLANK_LEFT || action == Action.FLANK_RIGHT) {
                score += 8 * TacticalGeometry.flankAnglePenalty(point(approachOrigin), point(lastVisibleTarget), point);
                if (!lineClear(destination.add(0, entity.getStandingEyeHeight(), 0), lastVisibleTarget.add(0, 1, 0))) score += 8;
            }
            if (best == null || score < best.score) best = new Candidate(destination, path, score);
        }
        if (best != null) candidates.put(action, best);
    }

    private Vec3d ground(Point point, double expectedY) {
        for (int dy : new int[]{0, 1, -1, 2, -2}) {
            BlockPos feet = BlockPos.ofFloored(point.x(), expectedY + dy, point.z());
            if (!safeNode(feet)) continue;
            Vec3d candidate = new Vec3d(feet.getX() + 0.5, feet.getY(), feet.getZ() + 0.5);
            if (entity.getWorld().isSpaceEmpty(entity, entity.getBoundingBox().offset(candidate.subtract(entity.getPos())))) return candidate;
        }
        return null;
    }

    private boolean safeNode(BlockPos pos) {
        // Yarn LandPathNodeMaker propagates fire/lava/cactus/berry/powder-snow
        // danger from floor and neighbors. A strict WALKABLE whitelist also rejects
        // unsupported air and liquids; partial/hazardous routes never become choices.
        return LandPathNodeMaker.getLandNodeType(entity, pos) == PathNodeType.WALKABLE
                && entity.getWorld().getFluidState(pos).isEmpty()
                && entity.getWorld().getFluidState(pos.up()).isEmpty();
    }

    private boolean safePath(Path path, Vec3d destination) {
        if (path == null || !path.reachesTarget() || path.getLength() == 0 || path.getLength() > 96
                || !path.getTarget().equals(BlockPos.ofFloored(destination))) return false;
        for (int i = 0; i < path.getLength(); i++) {
            if (!safeNode(path.getNodePos(i))) return false;
        }
        return true;
    }

    private boolean lineClear(Vec3d from, Vec3d to) {
        return entity.getWorld().raycast(new RaycastContext(from, to, RaycastContext.ShapeType.COLLIDER,
                RaycastContext.FluidHandling.NONE, entity)).getType() == HitResult.Type.MISS;
    }

    public Set<Action> availableActions() { return Set.copyOf(candidates.keySet()); }
    public int visibleAllyCount() { return allyCount; }
    public Vec3d destination(Action action) {
        Candidate candidate = candidates.get(action);
        return active == action && activeDestination != null ? activeDestination : candidate == null ? null : candidate.position;
    }
    public String status() { return status; }

    public boolean start(Action action) {
        refresh();
        if (action == Action.REGROUP && (regroupAlly == null || !regroupAlly.isAlive()
                || !entity.getVisibilityCache().canSee(regroupAlly))) {
            entity.getNavigation().stop(); active = null;
            status = "FAILED"; failureReason = "ALLY_LOST"; return false;
        }
        if (action == Action.REGROUP && regroupAlly != null && regroupAlly.isAlive() && entity.squaredDistanceTo(regroupAlly) <= 16) {
            entity.getNavigation().stop(); status = "ARRIVED"; return true;
        }
        if (active == action && activeDestination != null) {
            if (entity.getPos().squaredDistanceTo(activeDestination) <= 2.25) {
                entity.getNavigation().stop(); status = "ARRIVED"; return true;
            }
            if (!entity.getNavigation().isIdle() && safeNode(BlockPos.ofFloored(activeDestination))
                    && BlockPos.ofFloored(activeDestination).equals(entity.getNavigation().getTargetPos())) return true;
        }
        Candidate candidate = candidates.get(action);
        if (candidate == null || !safeNode(BlockPos.ofFloored(candidate.position))) {
            entity.getNavigation().stop(); active = null; status = "FAILED"; failureReason = "NO_LEGAL_CANDIDATE"; return false;
        }
        var navigation = entity.getNavigation();
        if (lastSearches >= 12) {
            navigation.stop(); active = null; status = "FAILED"; failureReason = "PATH_BUDGET"; return false;
        }
        // Clear the live path so findPathTo cannot return its old cached path.
        // Unlike startMovingAlong, findPathTo sets currentTarget/currentDistance
        // for subsequent vanilla path recalculations (verified 1.21.1 Yarn).
        navigation.stop();
        lastSearches++; searches++;
        Path path = navigation.findPathTo(candidate.position.x, candidate.position.y, candidate.position.z, 0);
        if (!safePath(path, candidate.position)
                || !BlockPos.ofFloored(candidate.position).equals(navigation.getTargetPos())
                || !navigation.startMovingAlong(path, action == Action.PATROL ? 0.6 : 1.1)) {
            navigation.stop(); active = null; status = "FAILED"; failureReason = "PATH_REJECTED"; return false;
        }
        active = action; activeDestination = candidate.position; status = "NAVIGATING";
        failureReason = "NONE";
        return true;
    }

    public void invalidate() {
        candidates.clear(); lastVisibleTarget = null; lastVisibleTick = Long.MIN_VALUE;
        approachOrigin = null;
        if (active != null) entity.getNavigation().stop();
        active = null; activeDestination = null; status = "INVALIDATED";
    }
    /** Stop the current intent without discarding its local perception context. */
    public void cancelMovement() {
        if (active != null) entity.getNavigation().stop();
        active = null; activeDestination = null; status = "IDLE"; failureReason = "NONE";
    }
    public void stop() {
        // Goal interruptions must not walk the patrol anchor across the map.
        // This entity-local anchor resets on a different world or a fresh entity instance.
        invalidate(); targetId = null; regroupAlly = null;
        allies = List.of(); allyCount = 0;
    }
    public String debug() {
        long age = lastVisibleTarget == null ? -1 : entity.getWorld().getTime() - lastVisibleTick;
        return " tacticalStatus=" + status + " tacticalCandidates=" + candidates.keySet()
                + " tacticalFailure=" + failureReason
                + " tacticalConsidered=" + considered + " tacticalPathSearches=" + searches
                + " tacticalLastSearches=" + lastSearches + " tacticalMaxSearches=12"
                + " visibleAllies=" + allyCount + " tacticalAnchorSource=" + (age < 0 ? "NONE" : age == 0 ? "VISIBLE" : "LAST_VISIBLE")
                + " tacticalAnchorAge=" + age + " destination=" + formatDestination(activeDestination)
                + " navigationTarget=" + formatTarget(entity.getNavigation().getTargetPos());
    }
    private LivingEntity liveTarget() {
        LivingEntity target = entity.getTarget();
        return target != null && target.isAlive() ? target : null;
    }
    private static Point point(Vec3d position) { return new Point(position.x, position.z); }
    private static String formatDestination(Vec3d position) {
        return position == null ? "none" : String.format(Locale.ROOT, "%.1f,%.1f,%.1f", position.x, position.y, position.z);
    }
    private static String formatTarget(BlockPos position) {
        return position == null ? "none" : position.getX() + "," + position.getY() + "," + position.getZ();
    }
}
