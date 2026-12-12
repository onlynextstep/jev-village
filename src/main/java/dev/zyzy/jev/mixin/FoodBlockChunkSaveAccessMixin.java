package dev.zyzy.jev.mixin;
import dev.zyzy.jev.city.durability.FoodEndpointSaveRequests;
import net.minecraft.server.world.ServerChunkLoadingManager;
import net.minecraft.world.chunk.Chunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;
@Mixin(ServerChunkLoadingManager.class)
public interface FoodBlockChunkSaveAccessMixin extends FoodEndpointSaveRequests.ChunkSaver {
    @Invoker("save") boolean jev$foodSaveChunk(Chunk chunk);
}
