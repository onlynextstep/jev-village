package dev.zyzy.jev.ai;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import dev.zyzy.jev.ai.TacticalGeometry.Point;

class TacticalGeometryTest {
    @Test void leftAndRightRemainOppositeAcrossHeadings() {
        for (Point target : java.util.List.of(new Point(10, 0), new Point(0, 10), new Point(-10, 0), new Point(0, -10))) {
            Point origin = new Point(0, 0);
            var left = TacticalGeometry.flank(origin, target, true);
            var right = TacticalGeometry.flank(origin, target, false);
            assertEquals(4, left.size());
            for (int i = 0; i < left.size(); i++) {
                double crossLeft = target.x() * (left.get(i).z() - target.z()) - target.z() * (left.get(i).x() - target.x());
                double crossRight = target.x() * (right.get(i).z() - target.z()) - target.z() * (right.get(i).x() - target.x());
                assertTrue(crossLeft < 0); assertTrue(crossRight > 0);
                assertTrue(left.get(i).distance(target) <= 10);
            }
        }
    }
    @Test void degenerateApproachHasNoInventedDirection() {
        assertTrue(TacticalGeometry.flank(new Point(2, 3), new Point(2, 3), true).isEmpty());
    }
    @Test void patrolAndRegroupAreBoundedAndDoNotOverlapCenter() {
        Point anchor = new Point(15, -7);
        for (Point point : TacticalGeometry.patrol(anchor)) assertEquals(6, point.distance(anchor), 0.001);
        for (Point point : TacticalGeometry.regroup(anchor)) assertEquals(3, point.distance(anchor), 0.001);
        assertEquals(0, TacticalGeometry.flankAnglePenalty(new Point(0, 0), new Point(10, 0), new Point(10, 6)), 0.001);
        assertEquals(1, TacticalGeometry.flankAnglePenalty(new Point(0, 0), new Point(10, 0), new Point(5, 0)), 0.001);
    }
}
