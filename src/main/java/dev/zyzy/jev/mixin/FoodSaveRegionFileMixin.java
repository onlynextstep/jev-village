package dev.zyzy.jev.mixin;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Path;
import dev.zyzy.jev.city.durability.FoodSaveObserver;
import dev.zyzy.jev.city.durability.FoodEndpointSaveWitness;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.storage.RegionFile;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(RegionFile.class)
public abstract class FoodSaveRegionFileMixin {
    @Shadow @Final private Path path;

    @Inject(method = "writeChunk", at = @At("HEAD"))
    private void jev$externalBranch(ChunkPos pos, ByteBuffer buffer, CallbackInfo ci) {
        FoodSaveObserver.regionWriting(this, path);
        FoodEndpointSaveWitness.regionWriting(this, path);
        // Exactly the vanilla sector-count branch, using the actual compressed buffer.
        if ((buffer.remaining() + 4095L) / 4096 >= 256) {
            FoodSaveObserver.externalWrite(); FoodEndpointSaveWitness.externalWrite();
        }
    }

    @Inject(method = "delete", at = @At("HEAD"))
    private void jev$deletionBranch(ChunkPos pos, CallbackInfo ci) {
        FoodEndpointSaveWitness.regionWriting(this, path);
    }

    @Redirect(method = {"sync", "close"}, at = @At(value = "INVOKE", target = "Ljava/nio/channels/FileChannel;force(Z)V"))
    private void jev$observeForce(FileChannel channel, boolean metadata) throws IOException {
        try { channel.force(metadata); FoodSaveObserver.regionForced(this, path, true); FoodEndpointSaveWitness.regionForced(this, path, true); }
        catch (IOException failure) { FoodSaveObserver.regionForced(this, path, false); FoodEndpointSaveWitness.regionForced(this, path, false); throw failure; }
    }
}
