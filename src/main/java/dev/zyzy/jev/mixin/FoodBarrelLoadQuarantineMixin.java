package dev.zyzy.jev.mixin;
import dev.zyzy.jev.city.durability.FoodEndpointQuarantine;
import net.minecraft.block.entity.BarrelBlockEntity;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.World;
import net.minecraft.world.chunk.WorldChunk;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(WorldChunk.class)
public abstract class FoodBarrelLoadQuarantineMixin {
    @Shadow @Final private World world;
    @Inject(method="setBlockEntity(Lnet/minecraft/block/entity/BlockEntity;)V",at=@At("HEAD"),require=1)
    private void jev$foodBeforeExposure(BlockEntity entity, CallbackInfo ci) {
        if (entity instanceof BarrelBlockEntity barrel && world instanceof ServerWorld serverWorld)
            FoodEndpointQuarantine.beforeBarrelExposure(serverWorld,barrel);
    }
}
