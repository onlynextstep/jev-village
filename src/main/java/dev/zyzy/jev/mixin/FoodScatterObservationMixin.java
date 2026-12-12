package dev.zyzy.jev.mixin;

import dev.zyzy.jev.city.CityFoodScatterObservation;
import dev.zyzy.jev.city.CityFoodSourceScatter;
import net.minecraft.entity.Entity;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ItemScatterer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Fixed 1.21.1 Yarn call sites. Diagnostics preserve the original split/spawn invocation and result. */
@Mixin(ItemScatterer.class)
public abstract class FoodScatterObservationMixin {
    @Redirect(method="onStateReplaced",at=@At(value="INVOKE",target="Lnet/minecraft/util/ItemScatterer;spawn(Lnet/minecraft/world/World;Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/inventory/Inventory;)V"),require=1)
    private static void jev$capture(World world,BlockPos pos,Inventory inventory){
        CityFoodSourceScatter.captureInventory(world,pos,inventory,()->CityFoodScatterObservation.capture(world,pos,inventory,()->ItemScatterer.spawn(world,pos,inventory)));
    }
    @Redirect(method="spawn(Lnet/minecraft/world/World;DDDLnet/minecraft/inventory/Inventory;)V",at=@At(value="INVOKE",target="Lnet/minecraft/util/ItemScatterer;spawn(Lnet/minecraft/world/World;DDDLnet/minecraft/item/ItemStack;)V"),require=1)
    private static void jev$slot(World world,double x,double y,double z,ItemStack stack){
        CityFoodSourceScatter.slot(()->CityFoodScatterObservation.slot(()->ItemScatterer.spawn(world,x,y,z,stack)));
    }
    @Redirect(method="spawn(Lnet/minecraft/world/World;DDDLnet/minecraft/item/ItemStack;)V",at=@At(value="INVOKE",target="Lnet/minecraft/item/ItemStack;split(I)Lnet/minecraft/item/ItemStack;"),require=1)
    private static ItemStack jev$split(ItemStack stack,int count){return CityFoodSourceScatter.split(stack,count,()->CityFoodScatterObservation.split(stack,count));}
    @Redirect(method="spawn(Lnet/minecraft/world/World;DDDLnet/minecraft/item/ItemStack;)V",at=@At(value="INVOKE",target="Lnet/minecraft/world/World;spawnEntity(Lnet/minecraft/entity/Entity;)Z"),require=1)
    private static boolean jev$spawn(World world,Entity entity){return CityFoodSourceScatter.spawnInventory(world,entity,()->CityFoodScatterObservation.spawn(world,entity));}
}
