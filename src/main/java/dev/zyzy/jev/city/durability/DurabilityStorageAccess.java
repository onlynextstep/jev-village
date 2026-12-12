package dev.zyzy.jev.city.durability;

import java.io.IOException;
import java.util.concurrent.CompletableFuture;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.math.ChunkPos;

public interface DurabilityStorageAccess {
    interface Writer { void jev$write(ChunkPos pos, NbtCompound nbt) throws IOException; }
    interface Worker { CompletableFuture<Void> jev$sync(); }
}
