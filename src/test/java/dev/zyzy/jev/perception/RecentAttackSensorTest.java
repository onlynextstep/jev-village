package dev.zyzy.jev.perception;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RecentAttackSensorTest {
    @Test void eventIsActiveFromZeroThroughThirtyNineTicksOnly() {
        var sensor = new RecentAttackSensor();
        assertEquals(-1, sensor.age(100));
        sensor.record(100);
        assertEquals(0, sensor.age(100));
        assertTrue(sensor.active(100));
        assertEquals(39, sensor.age(139));
        assertTrue(sensor.active(139));
        assertEquals(-1, sensor.age(140));
        assertFalse(sensor.active(141));
    }

    @Test void repeatedAttackRefreshesExpiryAndClearIsImmediate() {
        var sensor = new RecentAttackSensor();
        sensor.record(100);
        sensor.record(130);
        assertEquals(10, sensor.age(140));
        assertTrue(sensor.active(169));
        sensor.clear();
        assertFalse(sensor.active(169));
        sensor.record(200);
        assertEquals(0, sensor.age(200));
        assertFalse(sensor.active(240));
    }

    @Test void clockRollbackDiscardsEventRatherThanRevivingIt() {
        var sensor = new RecentAttackSensor();
        sensor.record(100);
        assertFalse(sensor.active(99));
        assertFalse(sensor.active(100));
        sensor.record(100);
        assertFalse(sensor.active(140));
        assertFalse(sensor.active(110));
        sensor.record(Long.MIN_VALUE);
        assertFalse(sensor.active(Long.MAX_VALUE));
    }

    @Test void entitiesNeverShareAttackOrCleanupState() {
        var first = new RecentAttackSensor();
        var second = new RecentAttackSensor();
        first.record(100);
        assertFalse(second.active(100));
        second.record(110);
        first.clear();
        assertFalse(first.active(111));
        assertEquals(1, second.age(111));
    }
}
