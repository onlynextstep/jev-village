package dev.zyzy.jev.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.zyzy.jev.city.durability.FoodResidentRouteLoadBridge;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.storage.ChunkPosKeyedStorage;
import net.minecraft.world.storage.EntityChunkDataAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.injection.At;

/** Minecraft-dev 1.21.1/Yarn: read raw storage before update/streamFromNbt and UUID deduplication. */
@Mixin(EntityChunkDataAccess.class)
public abstract class FoodResidentRouteLoadMixin {
    @Shadow @Final private ServerWorld world;
    @Shadow @Final private ChunkPosKeyedStorage storage;
    /** The original empty branch must perform a new storage.set(null) for this
     * exact sealed-death reproof request even when its first deletion was cached. */
    @WrapOperation(method="writeChunkData(Lnet/minecraft/world/storage/ChunkDataList;)V",
            at=@At(value="INVOKE",target="Lit/unimi/dsi/fastutil/longs/LongSet;add(J)Z",remap=false),require=1)
    private boolean jev$sealedDeathEmptyWrite(LongSet emptyChunks,long packed,Operation<Boolean> original){
        boolean added=original.call(emptyChunks,packed);
        return added||dev.zyzy.jev.city.durability.FoodSealedDeathEmptySave.forcesOriginalEmptyWrite(world,
                world.getRegistryKey().getValue().toString(),packed);
    }
    /** Yarn 1.21.1 readChunkData's cached-empty branch runs before storage.read. */
    @WrapOperation(method="readChunkData(Lnet/minecraft/util/math/ChunkPos;)Ljava/util/concurrent/CompletableFuture;",
            at=@At(value="INVOKE",target="Lit/unimi/dsi/fastutil/longs/LongSet;contains(J)Z",remap=false),require=1)
    private boolean jev$managedEmptyRoute(LongSet emptyChunks,long packed,Operation<Boolean> original,ChunkPos pos){
        return original.call(emptyChunks,packed)&&FoodResidentRouteLoadBridge.mayUseEmptyCache(world.getServer(),
                world.getRegistryKey().getValue().toString(),storage,pos);
    }
    @WrapOperation(method="readChunkData(Lnet/minecraft/util/math/ChunkPos;)Ljava/util/concurrent/CompletableFuture;",at=@At(value="INVOKE",
            target="Lnet/minecraft/world/storage/ChunkPosKeyedStorage;read(Lnet/minecraft/util/math/ChunkPos;)Ljava/util/concurrent/CompletableFuture;"),require=1)
    private CompletableFuture<Optional<NbtCompound>> jev$selectRoute(ChunkPosKeyedStorage storage,ChunkPos pos,
            Operation<CompletableFuture<Optional<NbtCompound>>> original){
        String dimension=world.getRegistryKey().getValue().toString();
        // Feed the original worker before the first raw read; all entity decoding waits for
        // forced original provenance. The bootstrap reads that worker directly, without recursion.
        return FoodResidentRouteLoadBridge.authority(world.getServer(),dimension,storage).thenCompose(index->{
            var raw=original.call(storage,pos);
            return FoodResidentRouteLoadBridge.select(CompletableFuture.completedFuture(index),
                    new dev.zyzy.jev.city.durability.FoodEndpointSaveWitness.Route(dimension,"entities",pos.x,pos.z),raw,
                    paired->storage.read(new ChunkPos(paired.chunkX(),paired.chunkZ())),
                    ()->dev.zyzy.jev.city.CityFoodTransactionService.assetLoadIndex(world));
        }).toCompletableFuture();
    }
}
