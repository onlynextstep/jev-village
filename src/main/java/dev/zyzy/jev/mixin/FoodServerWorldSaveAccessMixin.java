package dev.zyzy.jev.mixin;
import dev.zyzy.jev.city.durability.FoodEndpointSaveRequests;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.server.world.ServerEntityManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
@Mixin(ServerWorld.class)
public interface FoodServerWorldSaveAccessMixin extends FoodEndpointSaveRequests.EntityAccess {
    @Accessor("entityManager") ServerEntityManager<?> jev$foodEntityManager();
}
