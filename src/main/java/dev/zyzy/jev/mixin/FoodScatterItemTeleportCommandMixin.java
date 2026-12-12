package dev.zyzy.jev.mixin;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import dev.zyzy.jev.city.CityFoodSourceScatter;
import java.util.Set;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.network.packet.s2c.play.PositionFlag;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.command.TeleportCommand;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
/** Rejects the command before native world/position/velocity effects and success feedback. */
@Mixin(TeleportCommand.class)
public abstract class FoodScatterItemTeleportCommandMixin {
    @Inject(method="teleport(Lnet/minecraft/server/command/ServerCommandSource;Lnet/minecraft/entity/Entity;Lnet/minecraft/server/world/ServerWorld;DDDLjava/util/Set;FFLnet/minecraft/server/command/TeleportCommand$LookTarget;)V",at=@At("HEAD"),require=1)
    private static void jev$beforeWholeTeleportCommand(ServerCommandSource source,Entity target,ServerWorld world,double x,double y,double z,Set<PositionFlag> flags,float yaw,float pitch,@Coerce Object lookTarget,CallbackInfo ci)throws CommandSyntaxException{
        if(target instanceof ItemEntity item&&!CityFoodSourceScatter.beforeItemMutation(item,"teleport-command"))throw new SimpleCommandExceptionType(Text.literal("food-scatter-item-held")).create();
    }
}
