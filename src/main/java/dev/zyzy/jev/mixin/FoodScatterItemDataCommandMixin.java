package dev.zyzy.jev.mixin;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import dev.zyzy.jev.city.CityFoodSourceScatter;
import net.minecraft.command.EntityDataObject;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(EntityDataObject.class)
public abstract class FoodScatterItemDataCommandMixin {
    @Shadow @Final private Entity entity;
    @Inject(method="setNbt(Lnet/minecraft/nbt/NbtCompound;)V",at=@At("HEAD"),require=1)
    private void jev$beforeWholeEntityDataWrite(NbtCompound n,CallbackInfo ci)throws CommandSyntaxException{if(entity instanceof ItemEntity item&&!CityFoodSourceScatter.beforeItemMutation(item,"data-command"))throw new SimpleCommandExceptionType(Text.literal("food-scatter-item-held")).create();}
}
