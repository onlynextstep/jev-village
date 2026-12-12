package dev.zyzy.jev.mixin;

import java.io.IOException;
import dev.zyzy.jev.city.durability.DurabilityStorageAccess;
import dev.zyzy.jev.city.durability.FoodSaveObserver;
import dev.zyzy.jev.city.durability.FoodEndpointSaveWitness;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.storage.RegionBasedStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(RegionBasedStorage.class)
public abstract class FoodSaveRegionStorageMixin implements DurabilityStorageAccess.Writer {
    @Invoker("write") public abstract void jev$write(ChunkPos pos, NbtCompound nbt) throws IOException;

    @Inject(method = "sync", at = @At("RETURN"))
    private void jev$syncCompleted(CallbackInfo ci) { FoodSaveObserver.storageSynced(this); FoodEndpointSaveWitness.storageSynced(this); }
}
