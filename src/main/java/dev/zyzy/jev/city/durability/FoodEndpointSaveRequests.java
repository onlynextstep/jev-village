package dev.zyzy.jev.city.durability;

import java.util.function.Consumer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.entity.EntityLike;
import net.minecraft.server.world.ServerEntityManager;
import net.minecraft.util.math.ChunkPos;

/** Captures at most one already-loaded chunk; scheduling is never a durability acknowledgement. */
public final class FoodEndpointSaveRequests {
    private FoodEndpointSaveRequests() { }
    public interface EntityAccess { ServerEntityManager<?> jev$foodEntityManager(); }
    public interface EntitySaver { boolean jev$foodTrySave(long chunk, Consumer<EntityLike> action); }
    public interface ChunkSaver { boolean jev$foodSaveChunk(Chunk chunk); }

    public static boolean requestResidentChunk(ServerWorld world, ChunkPos chunk) {
        requireServerThread(world);
        var manager = ((EntityAccess)(Object)world).jev$foodEntityManager();
        return ((EntitySaver)(Object)manager).jev$foodTrySave(chunk.toLong(), entity -> { });
    }
    public static boolean requestBlockChunk(ServerWorld world, ChunkPos chunk) {
        requireServerThread(world);
        var loaded = world.getChunkManager().getWorldChunk(chunk.x, chunk.z);
        if (loaded == null) return false;
        loaded.setNeedsSaving(true);
        return ((ChunkSaver)(Object)world.getChunkManager().chunkLoadingManager).jev$foodSaveChunk(loaded);
    }
    private static void requireServerThread(ServerWorld world) {
        if (!world.getServer().isOnThread()) throw new IllegalStateException("food-save-not-server-thread");
    }
}
