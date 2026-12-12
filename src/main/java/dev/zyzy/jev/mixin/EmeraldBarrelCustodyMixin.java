package dev.zyzy.jev.mixin;

import dev.zyzy.jev.city.economy.EmeraldAccountRegistryState.Kind;
import dev.zyzy.jev.city.economy.EmeraldCustodyAccess;
import dev.zyzy.jev.city.economy.EmeraldCustodyStamp;
import net.minecraft.block.entity.BarrelBlockEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.world.ServerWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Fixed 1.21.1/Yarn read/writeNbt seam. Even malformed original custody tags are preserved. */
@Mixin(BarrelBlockEntity.class)
public abstract class EmeraldBarrelCustodyMixin implements EmeraldCustodyAccess {
    @Unique private NbtElement jev$emeraldCustody;
    @Override public NbtElement jev$emeraldCustodyTag() { return jev$emeraldCustody == null ? null : jev$emeraldCustody.copy(); }
    @Override public void jev$installEmeraldCustody(EmeraldCustodyStamp stamp) {
        var barrel = (BarrelBlockEntity)(Object)this;
        if (!(barrel.getWorld() instanceof ServerWorld world) || !world.getServer().isOnThread())
            throw new IllegalStateException("economy-server-thread-required");
        if (stamp == null || (stamp.account().kind() != Kind.TREASURY && stamp.account().kind() != Kind.SAVINGS
                && stamp.account().kind() != Kind.ENTERPRISE)
                || !barrel.getPos().equals(stamp.account().barrelPos())
                || !world.getRegistryKey().getValue().toString().equals(stamp.account().dimension()))
            throw new IllegalArgumentException("economy-custody-native-identity");
        if (jev$emeraldCustody != null) {
            if (stamp.equals(EmeraldCustodyStamp.fromNbt(jev$emeraldCustody))) return;
            throw new IllegalStateException("economy-custody-already-installed");
        }
        jev$emeraldCustody = stamp.toNbt(); barrel.markDirty();
    }
    @Inject(method = "readNbt(Lnet/minecraft/nbt/NbtCompound;Lnet/minecraft/registry/RegistryWrapper$WrapperLookup;)V", at = @At("TAIL"), require = 1)
    private void jev$readEmeraldCustody(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup, CallbackInfo ci) {
        var raw = nbt.get(EmeraldCustodyStamp.TAG); jev$emeraldCustody = raw == null ? null : raw.copy();
    }
    @Inject(method = "writeNbt(Lnet/minecraft/nbt/NbtCompound;Lnet/minecraft/registry/RegistryWrapper$WrapperLookup;)V", at = @At("TAIL"), require = 1)
    private void jev$writeEmeraldCustody(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup, CallbackInfo ci) {
        if (jev$emeraldCustody != null) nbt.put(EmeraldCustodyStamp.TAG, jev$emeraldCustody.copy());
    }
}
