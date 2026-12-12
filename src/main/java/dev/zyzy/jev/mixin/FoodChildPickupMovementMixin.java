package dev.zyzy.jev.mixin;

import dev.zyzy.jev.city.CityFoodTransactionService;
import net.minecraft.entity.Entity;
import net.minecraft.entity.passive.VillagerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The selected transaction or route obligation pins its actual actor. Death and
 * damage remain real events; this grants no AI action or inventory mutation. */
@Mixin(Entity.class)
public abstract class FoodChildPickupMovementMixin {
    private static boolean jev$residentHeld(VillagerEntity resident){return CityFoodTransactionService.childPickupMovementHeld(resident)||CityFoodTransactionService.residentMigrationMovementHeld(resident);}
    private boolean jev$childActorHeld(){return (Object)this instanceof VillagerEntity resident&&jev$residentHeld(resident);}
    @Inject(method={"move(Lnet/minecraft/entity/MovementType;Lnet/minecraft/util/math/Vec3d;)V","setPos(DDD)V","setPosition(DDD)V","setVelocity(Lnet/minecraft/util/math/Vec3d;)V","setVelocity(DDD)V","addVelocity(DDD)V"},at=@At("HEAD"),cancellable=true,require=1)
    private void jev$pinChildPickupActor(CallbackInfo ci){if(jev$childActorHeld())ci.cancel();}
    @Inject(method="teleport(Lnet/minecraft/server/world/ServerWorld;DDDLjava/util/Set;FF)Z",at=@At("HEAD"),cancellable=true,require=1)
    private void jev$pinChildPickupTeleport(CallbackInfoReturnable<Boolean> ci){if(jev$childActorHeld())ci.setReturnValue(false);}
    @Inject(method="startRiding(Lnet/minecraft/entity/Entity;Z)Z",at=@At("HEAD"),cancellable=true,require=1)
    private void jev$pinChildPickupVehicle(Entity vehicle,boolean force,CallbackInfoReturnable<Boolean> ci){if(jev$childActorHeld()||vehicle instanceof VillagerEntity resident&&jev$residentHeld(resident))ci.setReturnValue(false);}
}
