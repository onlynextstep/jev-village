package dev.zyzy.jev.action;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.PillagerEntity;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

/** Server-thread firing-lane check and bounded lateral repositioning for pillagers. */
public final class FriendlyFirePlanner {
    private static final double[] SIDE_DISTANCES = {3.0, -3.0, 5.0, -5.0};
    private static final double ALLY_MARGIN = 0.6;
    private final PillagerEntity shooter;
    private long nextSearchTick;
    private String status = "CLEAR";
    private long searchCount;
    private long failedSearches;

    public FriendlyFirePlanner(PillagerEntity shooter) {
        this.shooter = shooter;
    }

    /** True means the combat delegate must pause while a teammate is in the lane. */
    public boolean holdFire(LivingEntity target) {
        if (target instanceof PillagerEntity) {
            status = "ALLY_TARGET";
            shooter.getNavigation().stop();
            return true;
        }
        if (!isLineBlocked(shooter, target)) {
            status = "CLEAR";
            return false;
        }

        status = shooter.getNavigation().isIdle() ? "BLOCKED" : "REPOSITIONING";
        long now = shooter.getWorld().getTime();
        if (now < nextSearchTick) return true;
        nextSearchTick = now + 20;
        searchCount++;

        Vec3d from = shooter.getPos();
        Vec3d to = target.getPos();
        double dx = to.x - from.x;
        double dz = to.z - from.z;
        double distance = Math.hypot(dx, dz);
        if (distance < 0.01) {
            status = "NO_ROUTE";
            failedSearches++;
            return true;
        }

        for (double side : SIDE_DISTANCES) {
            double x = from.x - dz / distance * side;
            double z = from.z + dx / distance * side;
            Vec3d candidate = new Vec3d(x, from.y, z);
            if (isLineBlocked(shooter, target, candidate)) continue;
            var navigation = shooter.getNavigation();
            var path = navigation.findPathTo(x, from.y, z, 1);
            if (path != null && path.reachesTarget() && navigation.startMovingAlong(path, 1.0)) {
                status = "REPOSITIONING";
                return true;
            }
        }
        status = "NO_ROUTE";
        failedSearches++;
        return true;
    }

    public void reset() {
        status = "CLEAR";
        nextSearchTick = 0;
    }

    public String debug() {
        return " shotLane=" + status + " shotLaneSearches=" + searchCount
                + " shotLaneFailures=" + failedSearches;
    }

    public static boolean isLineBlocked(PillagerEntity shooter, LivingEntity target) {
        return isLineBlocked(shooter, target, shooter.getPos());
    }

    private static boolean isLineBlocked(PillagerEntity shooter, LivingEntity target, Vec3d origin) {
        if (target instanceof PillagerEntity) return true;
        // CrossbowItem.shoot in 1.21.1 Yarn starts at eyeY - 0.15 and leads the
        // target vertically by horizontal distance * 0.2. Test that trajectory
        // and a direct body ray to allow for spread and a moving teammate.
        Vec3d start = new Vec3d(origin.x, origin.y + shooter.getEyeY() - shooter.getY() - 0.15, origin.z);
        double horizontal = Math.hypot(target.getX() - origin.x, target.getZ() - origin.z);
        Vec3d body = new Vec3d(target.getX(), target.getBodyY(0.3333333333333333), target.getZ());
        Vec3d lead = new Vec3d(body.x, body.y + horizontal * 0.2, body.z);
        Box corridor = new Box(start, lead).union(new Box(start, body)).expand(1.5);
        for (PillagerEntity ally : shooter.getWorld().getEntitiesByClass(PillagerEntity.class, corridor,
                entity -> entity != shooter && entity.isAlive())) {
            Box hitbox = ally.getBoundingBox().expand(ALLY_MARGIN);
            if (hitbox.raycast(start, lead).isPresent() || hitbox.raycast(start, body).isPresent()) return true;
        }
        return false;
    }
}
