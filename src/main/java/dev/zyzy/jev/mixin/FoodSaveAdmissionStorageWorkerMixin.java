package dev.zyzy.jev.mixin;

import dev.zyzy.jev.city.durability.FoodSaveAdmissionBridge;
import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.storage.StorageIoWorker;
import net.minecraft.world.storage.StorageKey;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Run admission cancellation before the observational Mixin's barrier HEAD hook.
@Mixin(value = StorageIoWorker.class, priority = 1100)
public abstract class FoodSaveAdmissionStorageWorkerMixin implements FoodSaveAdmissionBridge.NativeWorker {
    @Shadow public abstract CompletableFuture<Void> setResult(ChunkPos pos, NbtCompound nbt);
    @Shadow public abstract CompletableFuture<Void> completeAll(boolean sync);

    @Inject(method = "<init>", at = @At("RETURN"))
    private void jev$registerAdmission(StorageKey key, Path directory, boolean dsync, CallbackInfo ci) {
        FoodSaveAdmissionBridge.register(this, key, directory);
    }
    @Inject(method = "setResult", at = @At("HEAD"), cancellable = true)
    private void jev$admitSnapshot(ChunkPos pos, NbtCompound nbt, CallbackInfoReturnable<CompletableFuture<Void>> cir) {
        CompletableFuture<Void> result = FoodSaveAdmissionBridge.interceptSet(this, pos, nbt);
        if (result != null) cir.setReturnValue(result);
    }
    @Inject(method = "completeAll", at = @At("HEAD"), cancellable = true)
    private void jev$admitBarrier(boolean sync, CallbackInfoReturnable<CompletableFuture<Void>> cir) {
        CompletableFuture<Void> result = FoodSaveAdmissionBridge.interceptBarrier(this, sync);
        if (result != null) cir.setReturnValue(result);
    }
    @Inject(method = "close", at = @At("HEAD"))
    private void jev$guardNativeClose(CallbackInfo ci) throws IOException {
        FoodSaveAdmissionBridge.beforeNativeClose(this);
    }
    @Inject(method = "close", at = @At("RETURN"))
    private void jev$nativeClosed(CallbackInfo ci) { FoodSaveAdmissionBridge.afterNativeClose(this); }

    @Override public CompletableFuture<Void> jev$admissionOriginalSet(ChunkPos pos, NbtCompound nbt) {
        return FoodSaveAdmissionBridge.bypass(this, FoodSaveAdmissionBridge.Operation.WRITE, () -> setResult(pos, nbt));
    }
    @Override public CompletableFuture<Void> jev$admissionOriginalBarrier(boolean sync) {
        return FoodSaveAdmissionBridge.bypass(this, FoodSaveAdmissionBridge.Operation.BARRIER, () -> completeAll(sync));
    }
}
