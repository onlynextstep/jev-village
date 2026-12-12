package dev.zyzy.jev.mixin;

import java.util.List;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.zyzy.jev.city.WoodToolState;
import net.minecraft.entity.ai.brain.Brain;
import net.minecraft.entity.ai.brain.MemoryModuleType;
import net.minecraft.entity.ai.brain.task.FarmerVillagerTask;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

/** Exact one-cell property guards; no global farming stop or new active-action policy. */
@Mixin(FarmerVillagerTask.class)
public abstract class PersonalCropFarmMixin {
    @Shadow private BlockPos currentTarget;
    @Shadow @Final private List<BlockPos> targetPositions;
    @Unique private Object jev$farmerWalk,jev$farmerLook;
    @Inject(method="isSuitableTarget(Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/server/world/ServerWorld;)Z",at=@At("HEAD"),cancellable=true,require=1)
    private void jev$privateSelection(BlockPos pos,ServerWorld world,CallbackInfoReturnable<Boolean> ci){if(WoodToolState.nativeCropProtected(world,pos))ci.setReturnValue(false);}
    @Inject(method="chooseRandomTarget(Lnet/minecraft/server/world/ServerWorld;)Lnet/minecraft/util/math/BlockPos;",at=@At("HEAD"),require=1)
    private void jev$pruneOldTargets(ServerWorld world,CallbackInfoReturnable<BlockPos> ci){targetPositions.removeIf(p->WoodToolState.nativeCropProtected(world,p));}
    @Inject(method="shouldKeepRunning(Lnet/minecraft/server/world/ServerWorld;Lnet/minecraft/entity/passive/VillagerEntity;J)Z",at=@At("HEAD"),cancellable=true,require=1)
    private void jev$stopProtected(ServerWorld world,VillagerEntity actor,long tick,CallbackInfoReturnable<Boolean> ci){if(WoodToolState.nativeCropProtected(world,currentTarget))ci.setReturnValue(false);}
    @Inject(method="keepRunning(Lnet/minecraft/server/world/ServerWorld;Lnet/minecraft/entity/passive/VillagerEntity;J)V",at=@At("HEAD"),cancellable=true,require=1)
    private void jev$guardStep(ServerWorld world,VillagerEntity actor,long tick,CallbackInfo ci){if(WoodToolState.nativeCropProtected(world,currentTarget))ci.cancel();}
    @Inject(method="run(Lnet/minecraft/server/world/ServerWorld;Lnet/minecraft/entity/passive/VillagerEntity;J)V",at=@At("HEAD"),cancellable=true,require=1)
    private void jev$begin(ServerWorld world,VillagerEntity actor,long tick,CallbackInfo ci){jev$farmerWalk=null;jev$farmerLook=null;if(WoodToolState.nativeCropProtected(world,currentTarget))ci.cancel();}
    @WrapOperation(method={"run(Lnet/minecraft/server/world/ServerWorld;Lnet/minecraft/entity/passive/VillagerEntity;J)V","keepRunning(Lnet/minecraft/server/world/ServerWorld;Lnet/minecraft/entity/passive/VillagerEntity;J)V"},
            at=@At(value="INVOKE",target="Lnet/minecraft/entity/ai/brain/Brain;remember(Lnet/minecraft/entity/ai/brain/MemoryModuleType;Ljava/lang/Object;)V"),require=1)
    private <T> void jev$rememberOwn(Brain<?> brain,MemoryModuleType<T> type,T value,Operation<Void> original){
        original.call(brain,type,value);
        if(brain.getOptionalRegisteredMemory(type).orElse(null)==value){if(type==MemoryModuleType.WALK_TARGET)jev$farmerWalk=value;else if(type==MemoryModuleType.LOOK_TARGET)jev$farmerLook=value;}
    }
    @WrapOperation(method="finishRunning(Lnet/minecraft/server/world/ServerWorld;Lnet/minecraft/entity/passive/VillagerEntity;J)V",
            at=@At(value="INVOKE",target="Lnet/minecraft/entity/ai/brain/Brain;forget(Lnet/minecraft/entity/ai/brain/MemoryModuleType;)V"),require=1)
    private <T> void jev$forgetOnlyOwn(Brain<?> brain,MemoryModuleType<T> type,Operation<Void> original){
        Object own=type==MemoryModuleType.WALK_TARGET?jev$farmerWalk:type==MemoryModuleType.LOOK_TARGET?jev$farmerLook:null;
        if(own!=null&&brain.getOptionalRegisteredMemory(type).orElse(null)==own)original.call(brain,type);
    }
    @Inject(method="finishRunning(Lnet/minecraft/server/world/ServerWorld;Lnet/minecraft/entity/passive/VillagerEntity;J)V",at=@At("TAIL"),require=1)
    private void jev$finishOwn(ServerWorld world,VillagerEntity actor,long tick,CallbackInfo ci){jev$farmerWalk=null;jev$farmerLook=null;currentTarget=null;}
}
