package dev.zyzy.jev.mixin;

import dev.zyzy.jev.city.durability.FoodLegacyNativeReadAccess;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.storage.ChunkPosKeyedStorage;
import net.minecraft.world.storage.StorageIoWorker;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** Delegates to this storage's original worker, not a second region cache or entity-load bridge. */
@Mixin(ChunkPosKeyedStorage.class)
public abstract class FoodLegacyChunkStorageMixin implements FoodLegacyNativeReadAccess {
    @Shadow @Final private StorageIoWorker worker;
    @Override public String jev$legacyDimension(){return ((FoodLegacyNativeReadAccess)(Object)worker).jev$legacyDimension();}
    @Override public String jev$legacyStorageType(){return ((FoodLegacyNativeReadAccess)(Object)worker).jev$legacyStorageType();}
    @Override public CompletableFuture<Batch> jev$legacyReadPersisted(List<ChunkPos> positions){return ((FoodLegacyNativeReadAccess)(Object)worker).jev$legacyReadPersisted(positions);}
    @Override public CompletableFuture<Void> jev$legacyVerifyCut(UUID session,long generation){return ((FoodLegacyNativeReadAccess)(Object)worker).jev$legacyVerifyCut(session,generation);}
}
