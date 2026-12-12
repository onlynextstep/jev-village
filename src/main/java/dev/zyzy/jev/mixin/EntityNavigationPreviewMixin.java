package dev.zyzy.jev.mixin;

import dev.zyzy.jev.debug.NavigationPreviewAccess;
import dev.zyzy.jev.city.OwnedRouteInstallation;
import dev.zyzy.jev.city.OwnedRouteRecalculation;
import dev.zyzy.jev.debug.VillagerDebugAccess;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.*;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.util.math.Vec3d;
import java.util.function.Supplier;
import net.minecraft.entity.ai.pathing.EntityNavigation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3i;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.injection.At;

/** 1.21.1/yarn findPathToAny calls resetNode even when its path is only being inspected. */
@Mixin(EntityNavigation.class)
public abstract class EntityNavigationPreviewMixin implements NavigationPreviewAccess, OwnedRouteInstallation.Access {
    @Shadow @Final protected net.minecraft.entity.mob.MobEntity entity;
    @Unique private int jev$previewDepth;
    @Unique private OwnedRouteRecalculation.Call jev$recalculation;
    @Shadow protected Path currentPath;
    @Shadow protected double speed;
    @Shadow protected int pathStartTime;
    @Shadow protected Vec3d pathStartPos;
    @Shadow private BlockPos currentTarget;
    @Shadow private int currentDistance;
    @Shadow protected Vec3i lastNodePosition;
    @Shadow protected long currentNodeMs;
    @Shadow protected double currentNodeTimeout;
    @Shadow private boolean nearPathStartPos;

    @Override public OwnedRouteInstallation.State jev$ownedRouteState() {
        return new OwnedRouteInstallation.State(currentPath,speed,pathStartTime,pathStartPos,currentTarget,currentDistance,lastNodePosition,currentNodeMs,currentNodeTimeout,nearPathStartPos);
    }
    @Override public void jev$restoreOwnedRouteState(OwnedRouteInstallation.State before) {
        currentPath=before.path();speed=before.speed();pathStartTime=before.startTick();pathStartPos=before.startPosition();
        currentTarget=before.target();currentDistance=before.distance();lastNodePosition=before.lastNode();
        currentNodeMs=before.nodeTicks();currentNodeTimeout=before.nodeTimeout();nearPathStartPos=before.nearStart();
    }
    @Override public Snapshot jev$navigationPreviewSnapshot() {
        return new Snapshot(currentTarget,currentDistance,lastNodePosition,currentNodeMs,currentNodeTimeout,nearPathStartPos);
    }

    @Override public <T> T jev$withNavigationPreview(Supplier<T> preview) {
        var before=jev$navigationPreviewSnapshot();
        jev$previewDepth++;
        try { return preview.get(); }
        finally {
            jev$previewDepth--;
            currentTarget=before.target();currentDistance=before.distance();lastNodePosition=before.lastNode();
            currentNodeMs=before.nodeTicks();currentNodeTimeout=before.nodeTimeout();nearPathStartPos=before.nearStart();
        }
    }
    @WrapMethod(method="recalculatePath()V",require=1)
    private void jev$continueOwnedNativeRoute(Operation<Void> original){
        if(jev$recalculation!=null){jev$recalculation.invalidate();original.call();return;}
        var permit=jev$previewDepth==0&&entity instanceof VillagerDebugAccess access?access.jev$nativeRouteRecalculation():null;
        var call=OwnedRouteRecalculation.begin((EntityNavigation)(Object)this,permit);jev$recalculation=call;
        try{original.call();call.finish();}
        finally{try{call.close();}finally{jev$recalculation=null;}}
    }
    @WrapOperation(method="recalculatePath()V",at=@At(value="INVOKE",target="Lnet/minecraft/entity/ai/pathing/EntityNavigation;findPathTo(Lnet/minecraft/util/math/BlockPos;I)Lnet/minecraft/entity/ai/pathing/Path;"),require=1)
    private Path jev$recordNativeRecalculationResult(EntityNavigation navigation,BlockPos target,int distance,Operation<Path> original){
        var result=original.call(navigation,target,distance);if(jev$recalculation!=null)jev$recalculation.produced(result);return result;
    }
}
