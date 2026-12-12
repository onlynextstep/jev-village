package dev.zyzy.jev.mixin;
import dev.zyzy.jev.city.CityFoodSourceScatter;
import dev.zyzy.jev.city.durability.FoodScatterItemAccess;
import dev.zyzy.jev.city.durability.FoodScatterChildPickupMutation;
import dev.zyzy.jev.city.durability.FoodActiveChildPickupDeathMutation;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
@Mixin(Entity.class)
public abstract class FoodScatterEntityMutationMixin {
    @Unique private boolean jev$itemAllowed(String reason){return !((Object)this instanceof ItemEntity item)||((FoodScatterItemAccess)item).jev$scatterItemState().applicationActive()||CityFoodSourceScatter.beforeItemMutation(item,reason);}
    @Inject(method={"move(Lnet/minecraft/entity/MovementType;Lnet/minecraft/util/math/Vec3d;)V","setPos(DDD)V","setPosition(DDD)V","setVelocity(Lnet/minecraft/util/math/Vec3d;)V","setVelocity(DDD)V","addVelocity(DDD)V","setUuid(Ljava/util/UUID;)V","readNbt(Lnet/minecraft/nbt/NbtCompound;)V","kill()V"},at=@At("HEAD"),cancellable=true,require=1)
    private void jev$beforeWholeItemMutation(CallbackInfo ci){if(!jev$itemAllowed("entity-mutation"))ci.cancel();}
    @Inject(method="setRemoved(Lnet/minecraft/entity/Entity$RemovalReason;)V",at=@At("HEAD"),cancellable=true,require=1)
    private void jev$beforeItemRemoval(Entity.RemovalReason reason,CallbackInfo ci){if(reason!=Entity.RemovalReason.UNLOADED_TO_CHUNK&&reason!=Entity.RemovalReason.UNLOADED_WITH_PLAYER&&!jev$itemAllowed("removal")
            && !((Object)this instanceof ItemEntity item && (FoodScatterChildPickupMutation.sourceRemovalAllowed(item, reason)
                    ||FoodActiveChildPickupDeathMutation.sourceRemovalAllowed(item,reason))))ci.cancel();}
    @Inject(method="teleport(Lnet/minecraft/server/world/ServerWorld;DDDLjava/util/Set;FF)Z",at=@At("HEAD"),cancellable=true,require=1)
    private void jev$beforeWholeSameOrCrossWorldTeleport(CallbackInfoReturnable<Boolean> ci){if(!jev$itemAllowed("teleport"))ci.setReturnValue(false);}
    @Inject(method="startRiding(Lnet/minecraft/entity/Entity;Z)Z",at=@At("HEAD"),cancellable=true,require=1)
    private void jev$beforePassengerMutation(Entity vehicle,boolean force,CallbackInfoReturnable<Boolean> ci){if(!jev$itemAllowed("riding")||vehicle instanceof ItemEntity item&&!CityFoodSourceScatter.beforeItemMutation(item,"passenger"))ci.setReturnValue(false);}
}
