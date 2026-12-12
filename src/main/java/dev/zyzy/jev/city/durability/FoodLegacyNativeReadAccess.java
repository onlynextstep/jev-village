package dev.zyzy.jev.city.durability;

import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.math.ChunkPos;

/** Actual persisted reads on the existing native worker queue, never its pending-result cache.
 * This is origin provenance, not a write/force Positive or a spending permission. */
public interface FoodLegacyNativeReadAccess {
    int MAX_CHUNKS=4096, MAX_CHUNK_BYTES=2*1024*1024, MAX_BATCH_BYTES=8*1024*1024;
    String jev$legacyDimension();
    String jev$legacyStorageType();
    CompletableFuture<Batch> jev$legacyReadPersisted(List<ChunkPos> positions);
    CompletableFuture<Void> jev$legacyVerifyCut(UUID readSession,long writeGeneration);

    record ChunkRead(int chunkX,int chunkZ,byte[] rawNbt) {
        public ChunkRead {rawNbt=Objects.requireNonNull(rawNbt).clone();if(rawNbt.length>MAX_CHUNK_BYTES)throw new IllegalArgumentException("legacy-native-chunk-capacity");}
        @Override public byte[] rawNbt(){return rawNbt.clone();}
    }
    record Batch(UUID readSession,long writeGeneration,List<ChunkRead> chunks) {
        public Batch {
            Objects.requireNonNull(readSession);chunks=List.copyOf(chunks);
            if(writeGeneration<0||chunks.size()>MAX_CHUNKS)throw new IllegalArgumentException("legacy-native-batch-capacity");
            int total=0;for(var chunk:chunks){total=Math.addExact(total,chunk.rawNbt.length);if(total>MAX_BATCH_BYTES)throw new IllegalArgumentException("legacy-native-batch-capacity");}
        }
    }
    /** Bounded canonical typed image of what the native disk reader actually returned. */
    static byte[] encodePersisted(NbtCompound nbt){
        return nbt==null?new byte[0]:FoodInventoryImage.canonicalBytes(nbt,MAX_CHUNK_BYTES);
    }
}
