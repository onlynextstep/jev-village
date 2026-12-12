package dev.zyzy.jev.city;

import java.util.function.Predicate;
import net.minecraft.entity.ai.pathing.*;
import net.minecraft.util.math.*;

/** One synchronous installation after an existing owner has authorized its exact endpoint. */
public final class OwnedRouteInstallation {
    private OwnedRouteInstallation() { }
    public record State(Path path,double speed,int startTick,Vec3d startPosition,BlockPos target,int distance,
                        Vec3i lastNode,long nodeTicks,double nodeTimeout,boolean nearStart) { }
    public interface Access {
        State jev$ownedRouteState();
        void jev$restoreOwnedRouteState(State state);
    }
    public record Result(Path installed,String diagnostic,BlockPos nativeTarget,BlockPos pathTarget,BlockPos pathEnd) { }
    public static Result install(EntityNavigation navigation,BlockPos endpoint,double speed,Predicate<Path> allowed) {
        var access=(Access)navigation;var before=access.jev$ownedRouteState();boolean committed=false;
        try {
            navigation.stop(); // A same-target native query must not borrow its previous active Path.
            var fresh=navigation.findPathTo(endpoint,0);
            if(fresh==before.path()||!matchesEndpoint(fresh,endpoint)||!allowed.test(fresh))return result(navigation,null,"query-unavailable");
            if(!navigation.startMovingAlong(fresh,speed))return result(navigation,null,"native-start-rejected");
            var installed=navigation.getCurrentPath();
            if(installed!=fresh||!endpoint.equals(navigation.getTargetPos())||!matchesEndpoint(installed,endpoint)||!allowed.test(installed))
                return result(navigation,null,"installed-route-rejected");
            committed=true;return result(navigation,installed,"installed");
        } catch(RuntimeException failure) { return result(navigation,null,"native-exception"); }
        finally { if(!committed)access.jev$restoreOwnedRouteState(before); }
    }
    public static boolean matchesEndpoint(Path path,BlockPos endpoint){
        return path!=null&&path.reachesTarget()&&path.getLength()>0&&path.getLength()<=128&&path.getEnd()!=null
                &&endpoint.equals(path.getTarget())&&endpoint.equals(path.getEnd().getBlockPos());
    }
    private static Result result(EntityNavigation navigation,Path installed,String diagnostic){
        var path=navigation.getCurrentPath();return new Result(installed,diagnostic,navigation.getTargetPos(),path==null?null:path.getTarget(),path==null||path.getEnd()==null?null:path.getEnd().getBlockPos());
    }
}
