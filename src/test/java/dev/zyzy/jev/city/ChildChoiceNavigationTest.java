package dev.zyzy.jev.city;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.List;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.control.JumpControl;
import net.minecraft.entity.ai.control.MoveControl;
import net.minecraft.entity.ai.pathing.EntityNavigation;
import net.minecraft.entity.ai.pathing.MobNavigation;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.ai.pathing.PathNode;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ChildChoiceNavigationTest {
    private void run(String name) throws Throwable {
        var runtime = Class.forName("dev.zyzy.jev.city.economy.EmeraldCodecTestRuntime");
        var call = runtime.getDeclaredMethod("run", String.class, String.class);
        call.setAccessible(true);
        try { call.invoke(null, "dev.zyzy.jev.city.ChildChoiceNavigationChecks", name); }
        catch (InvocationTargetException failure) { throw failure.getCause(); }
    }

    @Test void retiresNativeMoveToBeforeItsNextTick() throws Throwable { run("retiresNativeMoveToBeforeItsNextTick"); }
    @Test void retiresNativeStrafeBeforeItsNextTick() throws Throwable { run("retiresNativeStrafeBeforeItsNextTick"); }
    @Test void retiresNativeJumpingBeforeItsNextTick() throws Throwable { run("retiresNativeJumpingBeforeItsNextTick"); }
    @Test void selfMoveToAloneCannotRetireNativeJumping() throws Throwable { run("selfMoveToAloneCannotRetireNativeJumping"); }
    @Test void leavesPhysicalPositionAndVelocityUnchanged() throws Throwable { run("leavesPhysicalPositionAndVelocityUnchanged"); }
    @Test void preservesPreviouslyActiveNativeJumpRequest() throws Throwable { run("preservesPreviouslyActiveNativeJumpRequest"); }
    @Test void acceptsAnOrdinarySubsequentNativeMoveOrder() throws Throwable { run("acceptsAnOrdinarySubsequentNativeMoveOrder"); }
}

/**
 * Fixed 1.21.1 Yarn control tests, not a server or a simulated movement algorithm.
 * Only the fields used by Navigation.stop, pause and MoveControl's self-target
 * early-return are installed on constructor-free actual Minecraft instances.
 * World, attributes, Brain, collision and physics are deliberately unavailable:
 * taking a stale non-self path in the next native control tick must fail here.
 * These tests cannot establish actual pathfinding or post-pause walking.
 */
class ChildChoiceNavigationChecks {
    private static Method pause;

    static void initializeRegistries() throws Exception {
        SharedConstants.createGameVersion();
        Bootstrap.initialize();
        // The shared codec loader isolates MC/city, but not brain classes. Define
        // only the unchanged production helper beneath that loader, so its
        // VillagerEntity descriptor resolves to the same isolated native class.
        var loader = new ClassLoader(ChildChoiceNavigationChecks.class.getClassLoader()) {
            Class<?> productionHelper() throws Exception {
                String name = "dev.zyzy.jev.brain.ChildChoiceNavigation";
                try (var stream = getParent().getResourceAsStream(name.replace('.', '/') + ".class")) {
                    if (stream == null) throw new ClassNotFoundException(name);
                    byte[] bytes = stream.readAllBytes();
                    return defineClass(name, bytes, 0, bytes.length);
                }
            }
        };
        pause = loader.productionHelper().getMethod("pause", VillagerEntity.class);
    }

    private static Field field(Class<?> owner, String name) throws Exception {
        Field result = owner.getDeclaredField(name);
        result.setAccessible(true);
        return result;
    }

    private static <T> T allocate(Class<T> type) throws Exception {
        Class<?> unsafeType = Class.forName("sun.misc.Unsafe");
        Object unsafe = field(unsafeType, "theUnsafe").get(null);
        return type.cast(unsafeType.getMethod("allocateInstance", Class.class).invoke(unsafe, type));
    }

    private static final class F {
        final VillagerEntity actor;
        final MobNavigation navigation;
        final MoveControl movement;
        final JumpControl jump;
        final Vec3d position = new Vec3d(15.875, -59.75, 0.625);
        final Vec3d velocity = new Vec3d(0.125, -0.0784, -0.0625);

        F() throws Exception {
            actor = allocate(VillagerEntity.class);
            field(Entity.class, "pos").set(actor, position);
            actor.setVelocity(velocity);
            navigation = allocate(MobNavigation.class);
            movement = new MoveControl(actor);
            jump = new JumpControl(actor);
            field(MobEntity.class, "navigation").set(actor, navigation);
            field(MobEntity.class, "moveControl").set(actor, movement);
            field(MobEntity.class, "jumpControl").set(actor, jump);
            field(EntityNavigation.class, "entity").set(navigation, actor);
            var destination = new BlockPos(18, -59, 2);
            field(EntityNavigation.class, "currentPath").set(navigation,
                    new Path(List.of(new PathNode(16, -59, 1), new PathNode(18, -59, 2)), destination, true));
            actor.setForwardSpeed(0.8F);
            actor.setSidewaysSpeed(-0.3F);
            assertTrue(navigation.isFollowingPath());
        }

        void state(String name) throws Exception {
            Field state = field(MoveControl.class, "state");
            for (Object value : state.getType().getEnumConstants()) {
                if (((Enum<?>) value).name().equals(name)) { state.set(movement, value); return; }
            }
            throw new AssertionError("native state missing: " + name);
        }

        String state() throws Exception { return ((Enum<?>) field(MoveControl.class, "state").get(movement)).name(); }
        boolean jumpActive() throws Exception { return field(JumpControl.class, "active").getBoolean(jump); }
        boolean jumping() throws Exception { return field(LivingEntity.class, "jumping").getBoolean(actor); }
        void pause() throws Throwable {
            try { ChildChoiceNavigationChecks.pause.invoke(null, actor); }
            catch (InvocationTargetException failure) { throw failure.getCause(); }
        }

        void assertSelfOrder() throws Exception {
            assertTrue(navigation.isIdle());
            assertNull(navigation.getCurrentPath());
            assertEquals("MOVE_TO", state());
            assertEquals(position.x, movement.getTargetX());
            assertEquals(position.y, movement.getTargetY());
            assertEquals(position.z, movement.getTargetZ());
            assertEquals(0, movement.getSpeed());
            assertEquals(0, actor.forwardSpeed);
            assertEquals(0, actor.sidewaysSpeed);
        }

        void assertNextNativeTickWaitsWithoutNewJump() throws Exception {
            assertFalse(jumpActive());
            movement.tick();
            assertEquals("WAIT", state());
            assertEquals(0, actor.forwardSpeed);
            assertEquals(0, actor.sidewaysSpeed);
            assertFalse(jumpActive());
            jump.tick();
            assertFalse(jumping());
        }
    }

    private void retires(String oldState) throws Throwable {
        var f = new F();
        f.movement.moveTo(20, -58, 5, 0.7);
        if (oldState.equals("STRAFE")) f.movement.strafeTo(1, 0.6F);
        if (oldState.equals("JUMPING")) f.state("JUMPING");
        assertEquals(oldState, f.state());
        f.pause();
        f.assertSelfOrder();
        f.assertNextNativeTickWaitsWithoutNewJump();
    }

    void retiresNativeMoveToBeforeItsNextTick() throws Throwable { retires("MOVE_TO"); }
    void retiresNativeStrafeBeforeItsNextTick() throws Throwable { retires("STRAFE"); }
    void retiresNativeJumpingBeforeItsNextTick() throws Throwable { retires("JUMPING"); }

    void selfMoveToAloneCannotRetireNativeJumping() throws Throwable {
        var f = new F();
        f.state("JUMPING");
        f.movement.moveTo(f.position.x, f.position.y, f.position.z, 0);
        assertEquals("JUMPING", f.state(), "native moveTo deliberately keeps JUMPING");
        f.pause();
        f.assertNextNativeTickWaitsWithoutNewJump();
    }

    void leavesPhysicalPositionAndVelocityUnchanged() throws Throwable {
        var f = new F();
        f.movement.moveTo(20, -58, 5, 0.7);
        f.pause();
        assertSame(f.position, f.actor.getPos());
        assertEquals(f.velocity, f.actor.getVelocity());
        f.assertNextNativeTickWaitsWithoutNewJump();
        assertSame(f.position, f.actor.getPos());
        assertEquals(f.velocity, f.actor.getVelocity());
    }

    void preservesPreviouslyActiveNativeJumpRequest() throws Throwable {
        var f = new F();
        f.state("JUMPING");
        f.jump.setActive();
        f.pause();
        f.assertSelfOrder();
        assertTrue(f.jumpActive(), "pause must not be described as cancelling an earlier JumpControl request");
        f.movement.tick();
        assertEquals("WAIT", f.state());
        assertTrue(f.jumpActive());
        f.jump.tick();
        assertTrue(f.jumping(), "the already requested native jump is still delivered");
        assertFalse(f.jumpActive(), "native JumpControl consumes its own request");
        assertEquals(f.velocity, f.actor.getVelocity());
        assertSame(f.position, f.actor.getPos());
    }

    void acceptsAnOrdinarySubsequentNativeMoveOrder() throws Throwable {
        var f = new F();
        f.state("JUMPING");
        f.pause();
        f.assertNextNativeTickWaitsWithoutNewJump();
        f.movement.moveTo(21.25, -59.75, 4.875, 0.625);
        assertEquals("MOVE_TO", f.state());
        assertTrue(f.movement.isMoving());
        assertEquals(21.25, f.movement.getTargetX());
        assertEquals(-59.75, f.movement.getTargetY());
        assertEquals(4.875, f.movement.getTargetZ());
        assertEquals(0.625, f.movement.getSpeed());
        // A new walking order is accepted, not permanently locked. No world
        // exists here to establish pathfinding or actual walking after release.
        f.pause();
        f.assertNextNativeTickWaitsWithoutNewJump();
    }
}
