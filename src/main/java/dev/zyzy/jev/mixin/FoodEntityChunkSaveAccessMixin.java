package dev.zyzy.jev.mixin;
import java.util.function.Consumer;
import dev.zyzy.jev.city.durability.FoodEndpointSaveRequests;
import net.minecraft.server.world.ServerEntityManager;
import net.minecraft.world.entity.EntityLike;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;
@Mixin(ServerEntityManager.class)
public interface FoodEntityChunkSaveAccessMixin extends FoodEndpointSaveRequests.EntitySaver {
    @Invoker("trySave") boolean jev$foodTrySave(long chunk, Consumer<EntityLike> action);
}
