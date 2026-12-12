package dev.zyzy.jev.ai;

import java.util.List;

/** Pure horizontal geometry; all world legality stays in the server planner. */
public final class TacticalGeometry {
    private TacticalGeometry() {}
    public record Point(double x, double z) {
        public double distance(Point other) { return Math.hypot(x - other.x, z - other.z); }
    }
    public static List<Point> flank(Point origin, Point target, boolean left) {
        double dx = target.x - origin.x, dz = target.z - origin.z;
        double length = Math.hypot(dx, dz);
        if (length < 0.01) return List.of();
        dx /= length; dz /= length;
        double sign = left ? 1 : -1;
        double lx = dz * sign, lz = -dx * sign;
        return List.of(new Point(target.x + lx * 6, target.z + lz * 6),
                new Point(target.x + lx * 8, target.z + lz * 8),
                new Point(target.x + lx * 6 - dx * 3, target.z + lz * 6 - dz * 3),
                new Point(target.x + lx * 8 - dx * 4, target.z + lz * 8 - dz * 4));
    }
    public static List<Point> patrol(Point anchor) {
        return List.of(new Point(anchor.x + 6, anchor.z), new Point(anchor.x, anchor.z + 6),
                new Point(anchor.x - 6, anchor.z), new Point(anchor.x, anchor.z - 6));
    }
    public static List<Point> regroup(Point ally) {
        return List.of(new Point(ally.x + 3, ally.z), new Point(ally.x, ally.z + 3),
                new Point(ally.x - 3, ally.z), new Point(ally.x, ally.z - 3));
    }
    /** Smaller is better: 90 degrees from the original approach is the intended flank. */
    public static double flankAnglePenalty(Point origin, Point target, Point candidate) {
        double ax = origin.x - target.x, az = origin.z - target.z;
        double bx = candidate.x - target.x, bz = candidate.z - target.z;
        double denominator = Math.hypot(ax, az) * Math.hypot(bx, bz);
        return denominator < 0.01 ? 1 : Math.abs((ax * bx + az * bz) / denominator);
    }
}
