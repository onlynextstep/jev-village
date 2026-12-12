package dev.zyzy.jev.mixin;

import com.mojang.datafixers.util.Either;
import dev.zyzy.jev.city.durability.FoodLegacyNativeReadAccess;
import dev.zyzy.jev.city.durability.FoodScatterNativeReadAccess;
import dev.zyzy.jev.city.durability.FoodScatterNativeReads;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.storage.RegionBasedStorage;
import net.minecraft.world.storage.StorageIoWorker;
import net.minecraft.world.storage.StorageKey;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Fixed 1.21.1/Yarn: run serializes this read with native writes; readChunkData can return pending NBT. */
@Mixin(StorageIoWorker.class)
public abstract class FoodLegacyStorageReadMixin implements FoodScatterNativeReadAccess {
    @Shadow @Final private RegionBasedStorage storage;
    @Shadow @Final private Map<ChunkPos,?> results;
    @Shadow public abstract StorageKey getStorageKey();
    @Unique private final UUID jev$legacyReadSession=UUID.randomUUID();
    @Unique private long jev$legacyWriteGeneration;
    @Invoker("run") protected abstract <T> CompletableFuture<T> jev$legacyRun(Supplier<Either<T,Exception>> task);
    @Override public String jev$legacyDimension(){return getStorageKey().dimension().getValue().toString();}
    @Override public String jev$legacyStorageType(){return getStorageKey().type();}

    // Count actual native disk write attempts, including failed writes. Intercepted submissions do not count.
    @Inject(method="write",at=@At("HEAD"),require=1)
    private void jev$legacyNativeWrite(CallbackInfo ci){jev$legacyWriteGeneration=Math.incrementExact(jev$legacyWriteGeneration);}

    @Override public CompletableFuture<Batch> jev$legacyReadPersisted(List<ChunkPos> positions){
        return jev$readPersisted(positions,false);
    }
    @Override public CompletableFuture<Batch> jev$scatterReadPersisted(List<ChunkPos> positions){
        return jev$readPersisted(positions,true);
    }
    @Unique private CompletableFuture<Batch> jev$readPersisted(List<ChunkPos> positions,boolean scatter){
        var owned=List.copyOf(positions);
        if(owned.size()>MAX_CHUNKS||new HashSet<>(owned).size()!=owned.size())return CompletableFuture.failedFuture(new IllegalArgumentException("legacy-native-read-capacity"));
        return jev$legacyRun(()->{
            try{
                if(!results.isEmpty())throw new IllegalStateException("legacy-native-pending-writes");
                long cut=jev$legacyWriteGeneration;int total=0;var reads=new ArrayList<ChunkRead>(owned.size());
                for(var pos:owned){
                    var persisted=storage.getTagAt(pos);
                    var bytes=scatter?FoodScatterNativeReads.encodePersisted(persisted):FoodLegacyNativeReadAccess.encodePersisted(persisted);
                    total=Math.addExact(total,bytes.length);if(total>MAX_BATCH_BYTES)throw new IllegalStateException("legacy-native-batch-capacity");
                    reads.add(new ChunkRead(pos.x,pos.z,bytes));
                }
                if(!results.isEmpty()||cut!=jev$legacyWriteGeneration)throw new IllegalStateException("legacy-native-read-cut-changed");
                return Either.left(new Batch(jev$legacyReadSession,cut,reads));
            }catch(Exception failure){return Either.right(failure);}
        });
    }
    @Override public CompletableFuture<Void> jev$legacyVerifyCut(UUID session,long generation){
        return jev$legacyRun(()->{
            if(!jev$legacyReadSession.equals(session)||generation!=jev$legacyWriteGeneration||!results.isEmpty())
                return Either.right(new IllegalStateException("legacy-native-read-cut-changed"));
            return Either.left(null);
        });
    }
}
