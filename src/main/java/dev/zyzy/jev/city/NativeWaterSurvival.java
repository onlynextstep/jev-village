package dev.zyzy.jev.city;

import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.ai.brain.MemoryModuleType;
import net.minecraft.entity.ai.brain.WalkTarget;
import net.minecraft.entity.ai.brain.task.StayAboveWaterTask;
import net.minecraft.entity.ai.pathing.Path;

/** Yield control to the existing vanilla Brain; never supplies buoyancy, oxygen or a replacement task. */
public final class NativeWaterSurvival {
    private NativeWaterSurvival() { }
    public static boolean required(MobEntity actor) { return StayAboveWaterTask.isUnderwater(actor); }
    public static boolean yieldBrain(MobEntity actor,Runnable release) {
        if(!required(actor))return false;
        release.run();return true;
    }
    /** Each object is released only on identity, never by matching coordinates. */
    public static void releaseExact(MobEntity actor,WalkTarget walk,Path path) {
        var brain=actor.getBrain();
        if(walk!=null&&brain.getOptionalRegisteredMemory(MemoryModuleType.WALK_TARGET).orElse(null)==walk)
            brain.forget(MemoryModuleType.WALK_TARGET);
        if(path!=null&&brain.getOptionalRegisteredMemory(MemoryModuleType.PATH).orElse(null)==path)
            brain.forget(MemoryModuleType.PATH);
        if(path!=null&&actor.getNavigation().getCurrentPath()==path)actor.getNavigation().stop();
    }
}
