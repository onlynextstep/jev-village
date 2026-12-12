package dev.zyzy.jev.city.durability;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.minecraft.util.math.ChunkPos;

/** The existing native worker's persisted reads using bounded native NBT.
 * A group of actual scattered items must not use the ordinary inventory codec's node budget.
 * Reading presence is provenance, never a positive write/force witness or spending permit. */
public interface FoodScatterNativeReadAccess extends FoodLegacyNativeReadAccess {
    CompletableFuture<Batch> jev$scatterReadPersisted(List<ChunkPos> positions);
}
