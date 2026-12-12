package dev.zyzy.jev.city;

import java.util.Objects;
import java.util.function.Predicate;
import net.minecraft.entity.ai.brain.MemoryModuleType;
import net.minecraft.entity.ai.brain.WalkTarget;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.util.math.BlockPos;

/** Server-thread commit for one already-consented public job, not an offer or permission. */
public final class PublicLaborRoutineHandoff {
    private PublicLaborRoutineHandoff() { }
    public record Installed(Path path,WalkTarget walk) { }

    public static boolean ownsCommute(VillagerEntity actor,WalkTarget ownWorkWalk) {
        if(ownWorkWalk==null||actor.getBrain().getOptionalRegisteredMemory(MemoryModuleType.WALK_TARGET).orElse(null)!=ownWorkWalk)return false;
        var remembered=actor.getBrain().getOptionalRegisteredMemory(MemoryModuleType.PATH).orElse(null);
        return remembered==null||remembered==actor.getNavigation().getCurrentPath();
    }

    /** The callback only retires the controller's exact, still-valid own WORK lifecycle. */
    public static Installed install(VillagerEntity actor,BlockPos destination,Predicate<Path> allowed,
                                    WalkTarget ownWorkWalk,Runnable finishOwnWork) {
        return install(actor,destination,allowed,ownWorkWalk,finishOwnWork,result->{});
    }
    public static Installed install(VillagerEntity actor,BlockPos destination,Predicate<Path> allowed,
                                    WalkTarget ownWorkWalk,Runnable finishOwnWork,java.util.function.Consumer<OwnedRouteInstallation.Result> nativeDiagnostic) {
        Objects.requireNonNull(nativeDiagnostic);
        var brain=actor.getBrain();var navigation=actor.getNavigation();
        if(ownWorkWalk!=null) {
            Objects.requireNonNull(finishOwnWork);
            if(!ownsCommute(actor,ownWorkWalk))return null;
        }
        var result=OwnedRouteInstallation.install(navigation,destination,.5,allowed);
        try{nativeDiagnostic.accept(result);}catch(RuntimeException unavailable){/* Read-only diagnostics cannot change installation or retirement. */}
        if(result.installed()==null)return null;
        // Only this own input is detached. releaseRoutine must not stop the newly installed Path.
        if(ownWorkWalk!=null){brain.forget(MemoryModuleType.WALK_TARGET);finishOwnWork.run();}
        var walk=new WalkTarget(destination,.5F,1);
        brain.remember(MemoryModuleType.WALK_TARGET,walk);brain.remember(MemoryModuleType.PATH,result.installed());
        return new Installed(result.installed(),walk);
    }
}
