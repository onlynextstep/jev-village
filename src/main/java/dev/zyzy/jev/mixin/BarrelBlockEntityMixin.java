package dev.zyzy.jev.mixin;

import dev.zyzy.jev.city.CityFoodSaveProbeAccess;
import dev.zyzy.jev.city.CityFoodSaveProbeState;
import dev.zyzy.jev.city.durability.ProbeReceipt;
import dev.zyzy.jev.city.durability.FoodEndpointAccess;
import dev.zyzy.jev.city.durability.FoodEndpointReceipt;
import dev.zyzy.jev.city.durability.FoodEndpointState;
import net.minecraft.block.entity.BarrelBlockEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.RegistryWrapper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Passive same-inventory NBT persistence; neither receipt tag grants transaction admission. */
@Mixin(BarrelBlockEntity.class)
public abstract class BarrelBlockEntityMixin implements CityFoodSaveProbeAccess, FoodEndpointAccess {
    @Unique private FoodEndpointState jev$foodEndpoint = new FoodEndpointState();
    @Override public FoodEndpointState jev$foodEndpointState() { return jev$foodEndpoint; }

    @Inject(method = "readNbt(Lnet/minecraft/nbt/NbtCompound;Lnet/minecraft/registry/RegistryWrapper$WrapperLookup;)V",
            at = @At("TAIL"), require = 1)
    private void jev$readFoodEndpoint(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup, CallbackInfo ci) {
        jev$foodEndpoint = FoodEndpointState.fromNbt(nbt.get(FoodEndpointReceipt.TAG));
        jev$foodEndpoint.readBirth(nbt.get(dev.zyzy.jev.city.durability.FoodEndpointBirth.TAG));
        jev$foodEndpoint.readCancellation(nbt.get(dev.zyzy.jev.city.durability.FoodBirthCancellation.TAG));
        jev$foodEndpoint.readInventoryMirror(nbt.get(FoodEndpointState.INVENTORY_TAG));
    }

    @Inject(method = "writeNbt(Lnet/minecraft/nbt/NbtCompound;Lnet/minecraft/registry/RegistryWrapper$WrapperLookup;)V",
            at = @At("TAIL"), require = 1)
    private void jev$writeFoodEndpoint(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup, CallbackInfo ci) {
        if (jev$foodEndpoint.present()) nbt.put(FoodEndpointReceipt.TAG, jev$foodEndpoint.toNbt());
        var birth = jev$foodEndpoint.birthNbtForSave();
        if (birth != null) nbt.put(dev.zyzy.jev.city.durability.FoodEndpointBirth.TAG, birth);
        var cancellation = jev$foodEndpoint.cancellationNbtForSave();
        if (cancellation != null) nbt.put(dev.zyzy.jev.city.durability.FoodBirthCancellation.TAG, cancellation);
        var mirror = jev$foodEndpoint.inventoryMirrorForSave((BarrelBlockEntity)(Object)this, lookup);
        if (mirror != null) nbt.put(FoodEndpointState.INVENTORY_TAG, mirror);
    }
    @Unique private CityFoodSaveProbeState jev$saveProbe = new CityFoodSaveProbeState();
    @Override public CityFoodSaveProbeState jev$saveProbeState() { return jev$saveProbe; }

    @Inject(method = "readNbt(Lnet/minecraft/nbt/NbtCompound;Lnet/minecraft/registry/RegistryWrapper$WrapperLookup;)V",
            at = @At("TAIL"), require = 1)
    private void jev$readSaveProbe(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup, CallbackInfo ci) {
        jev$saveProbe = CityFoodSaveProbeState.fromNbt(nbt.get(ProbeReceipt.TAG));
    }

    @Inject(method = "writeNbt(Lnet/minecraft/nbt/NbtCompound;Lnet/minecraft/registry/RegistryWrapper$WrapperLookup;)V",
            at = @At("TAIL"), require = 1)
    private void jev$writeSaveProbe(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup, CallbackInfo ci) {
        if (jev$saveProbe.present()) nbt.put(ProbeReceipt.TAG, jev$saveProbe.toNbt());
    }
}
