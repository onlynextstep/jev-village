package dev.zyzy.jev.mixin;
import dev.zyzy.jev.city.CityFoodSourceScatter;
import dev.zyzy.jev.city.CityFoodTransactionService;
import dev.zyzy.jev.city.durability.FoodScatterChildLoadGuard;
import net.minecraft.entity.ItemEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.server.world.ServerEntityManager;
import net.minecraft.world.entity.EntityLike;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
/** Runs before UUID/cache/tracking/ticking exposure for loaded and new entities alike. */
@Mixin(ServerEntityManager.class)
public abstract class FoodScatterItemLoadMixin {
    private static final org.slf4j.Logger JEV_LOAD_LOG=org.slf4j.LoggerFactory.getLogger("jev-food-scatter-load");
    @Inject(method="addEntity(Lnet/minecraft/world/entity/EntityLike;Z)Z",at=@At("HEAD"),cancellable=true,require=1)
    private void jev$beforeItemExposure(EntityLike entity,boolean existing,CallbackInfoReturnable<Boolean> ci){
        if(entity instanceof ItemEntity item&&item.getWorld() instanceof ServerWorld world){
            var index=CityFoodTransactionService.assetLoadIndex(world);
            if(index!=null&&FoodScatterChildLoadGuard.isTerminalChild(index,item.getUuid())){
                JEV_LOAD_LOG.warn("JEV_FOOD_SCATTER_TERMINAL_CHILD_LOAD_REJECTED uuid={} sequence={}",item.getUuid(),index.sequence());
                ci.setReturnValue(false);return;
            }
            CityFoodSourceScatter.beforeItemExposure(world,item);
        }
    }
}
