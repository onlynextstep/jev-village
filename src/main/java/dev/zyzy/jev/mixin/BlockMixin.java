package dev.zyzy.jev.mixin;

import dev.zyzy.jev.city.CityFoodAudit;
import dev.zyzy.jev.city.CityFoodSourceScatter;
import net.minecraft.block.Block;
import net.minecraft.entity.Entity;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Counts successful physical drop spawns only while an audited native harvest is in progress. */
@Mixin(Block.class)
public abstract class BlockMixin {
    @Redirect(method = "dropStack(Lnet/minecraft/world/World;Ljava/util/function/Supplier;Lnet/minecraft/item/ItemStack;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/World;spawnEntity(Lnet/minecraft/entity/Entity;)Z"),
            require = 1)
    private static boolean jev$observeNativeDrop(World world, Entity entity) {
        return dev.zyzy.jev.city.WoodMaterialDrops.spawn(world,entity,()->CityFoodSourceScatter.spawnBlockLoot(world,entity,()->CityFoodAudit.enabled(world)
                ?CityFoodAudit.spawnNativeDrop(world,entity,()->world.spawnEntity(entity)):world.spawnEntity(entity)));
    }
}
