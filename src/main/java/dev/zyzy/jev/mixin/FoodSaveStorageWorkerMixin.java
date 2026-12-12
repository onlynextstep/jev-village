package dev.zyzy.jev.mixin;

import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import dev.zyzy.jev.city.durability.DurabilityStorageAccess;
import dev.zyzy.jev.city.durability.FoodSaveObserver;
import dev.zyzy.jev.city.durability.FoodEndpointSaveWitness;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.storage.RegionBasedStorage;
import net.minecraft.world.storage.StorageIoWorker;
import net.minecraft.world.storage.StorageKey;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(StorageIoWorker.class)
public abstract class FoodSaveStorageWorkerMixin implements DurabilityStorageAccess.Worker {
    @Shadow @Final private RegionBasedStorage storage;
    @Shadow public abstract CompletableFuture<Void> completeAll(boolean sync);
    @Unique private final ThreadLocal<Long> jev$barrier = new ThreadLocal<>();
    @Unique private final ThreadLocal<Long> jev$witnessBarrier = new ThreadLocal<>();
    @Unique private final ThreadLocal<FoodEndpointSaveWitness.SubmissionContext> jev$submission = new ThreadLocal<>();
    @Override public CompletableFuture<Void> jev$sync() { return completeAll(true); }

    @Inject(method = "<init>", at = @At("RETURN"))
    private void jev$registerStorage(StorageKey key, Path directory, boolean dsync, CallbackInfo ci) {
        FoodSaveObserver.register(this, storage, key, directory);
        FoodEndpointSaveWitness.register(this, storage, key, directory);
    }

    @Inject(method = "setResult", at = @At("HEAD"))
    private void jev$submissionStarted(ChunkPos pos, NbtCompound nbt, CallbackInfoReturnable<CompletableFuture<Void>> cir) {
        if(!dev.zyzy.jev.city.durability.FoodSaveAdmissionBridge.shouldObserveNative(this,
                dev.zyzy.jev.city.durability.FoodSaveAdmissionBridge.Operation.WRITE))return;
        jev$submission.remove();
        var captured = FoodEndpointSaveWitness.submissionStarted(this, pos, nbt);
        if (captured != null) jev$submission.set(captured);
    }

    @Inject(method = "setResult", at = @At("RETURN"), cancellable = true)
    private void jev$submissionReturned(ChunkPos pos, NbtCompound nbt, CallbackInfoReturnable<CompletableFuture<Void>> cir) {
        if(!dev.zyzy.jev.city.durability.FoodSaveAdmissionBridge.shouldObserveNative(this,
                dev.zyzy.jev.city.durability.FoodSaveAdmissionBridge.Operation.WRITE))return;
        var captured = jev$submission.get(); jev$submission.remove();
        if (captured != null) cir.setReturnValue(FoodEndpointSaveWitness.submissionReturned(captured, cir.getReturnValue()).toCompletableFuture());
    }

    @Redirect(method = "write", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/storage/RegionBasedStorage;write(Lnet/minecraft/util/math/ChunkPos;Lnet/minecraft/nbt/NbtCompound;)V"))
    private void jev$observeActualWrite(RegionBasedStorage target, ChunkPos pos, NbtCompound nbt) throws IOException {
        var context = FoodSaveObserver.beginWrite(this, pos, nbt);
        var witness = FoodEndpointSaveWitness.beginWrite(this, pos, nbt);
        boolean success = false;
        try { ((DurabilityStorageAccess.Writer) (Object) target).jev$write(pos, nbt); success = true; }
        finally { FoodSaveObserver.endWrite(context, success); FoodEndpointSaveWitness.endWrite(witness, success); }
    }

    @Inject(method = "completeAll", at = @At("HEAD"))
    private void jev$barrierStarted(boolean sync, CallbackInfoReturnable<CompletableFuture<Void>> cir) {
        if(!dev.zyzy.jev.city.durability.FoodSaveAdmissionBridge.shouldObserveNative(this,
                dev.zyzy.jev.city.durability.FoodSaveAdmissionBridge.Operation.BARRIER))return;
        jev$barrier.set(FoodSaveObserver.barrierStarted(this, sync));
        jev$witnessBarrier.set(FoodEndpointSaveWitness.barrierStarted(this, sync));
    }

    @Inject(method = "completeAll", at = @At("RETURN"), cancellable = true)
    private void jev$observeBarrier(boolean sync, CallbackInfoReturnable<CompletableFuture<Void>> cir) {
        if(!dev.zyzy.jev.city.durability.FoodSaveAdmissionBridge.shouldObserveNative(this,
                dev.zyzy.jev.city.durability.FoodSaveAdmissionBridge.Operation.BARRIER))return;
        Long captured = jev$barrier.get();
        long ticket = captured == null ? 0 : captured;
        jev$barrier.remove();
        Long witnessCaptured = jev$witnessBarrier.get();
        long witnessTicket = witnessCaptured == null ? 0 : witnessCaptured;
        jev$witnessBarrier.remove();
        // Serial native barriers must also wait until observation has retired the
        // previous ticket; a raw native future can wake its later callbacks first.
        cir.setReturnValue(cir.getReturnValue().whenComplete((unused, failure) -> {
            FoodSaveObserver.barrierCompleted(this, sync, ticket, failure);
            if (witnessTicket != 0) FoodEndpointSaveWitness.barrierCompleted(this, sync, witnessTicket, failure);
        }));
    }

    @Inject(method = "close", at = @At("HEAD"))
    private void jev$closing(CallbackInfo ci) { FoodSaveObserver.closing(this); FoodEndpointSaveWitness.closing(this); }
}
