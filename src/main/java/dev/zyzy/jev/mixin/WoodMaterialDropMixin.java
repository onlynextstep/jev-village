package dev.zyzy.jev.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.zyzy.jev.city.WoodMaterialDrops;
import net.minecraft.block.*;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.Entity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(Block.class)
public abstract class WoodMaterialDropMixin {
    @WrapMethod(method="dropStacks(Lnet/minecraft/block/BlockState;Lnet/minecraft/world/World;Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/block/entity/BlockEntity;Lnet/minecraft/entity/Entity;Lnet/minecraft/item/ItemStack;)V")
    private static void jev$woodActor(BlockState state,World world,BlockPos pos,BlockEntity blockEntity,Entity actor,ItemStack tool,Operation<Void> original){WoodMaterialDrops.drop(state,world,pos,actor,()->original.call(state,world,pos,blockEntity,actor,tool));}
}
