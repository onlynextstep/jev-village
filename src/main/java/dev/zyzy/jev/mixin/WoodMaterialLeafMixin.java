package dev.zyzy.jev.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.zyzy.jev.city.WoodMaterialDrops;
import net.minecraft.block.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.random.Random;
import org.spongepowered.asm.mixin.Mixin;

/** Only the actual vanilla natural decay tick can establish an ownerless leaf-drop source. */
@Mixin(LeavesBlock.class)
public abstract class WoodMaterialLeafMixin {
    @WrapMethod(method="randomTick(Lnet/minecraft/block/BlockState;Lnet/minecraft/server/world/ServerWorld;Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/util/math/random/Random;)V")
    private void jev$naturalSource(BlockState state,ServerWorld world,BlockPos pos,Random random,Operation<Void> original){WoodMaterialDrops.drop(state,world,pos,null,()->original.call(state,world,pos,random));}
}
