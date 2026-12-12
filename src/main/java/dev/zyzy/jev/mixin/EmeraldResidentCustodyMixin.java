package dev.zyzy.jev.mixin;

import dev.zyzy.jev.city.economy.EmeraldAccountRegistryState.Kind;
import dev.zyzy.jev.city.economy.EmeraldCustodyAccess;
import dev.zyzy.jev.city.economy.EmeraldCustodyStamp;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.server.world.ServerWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Fixed 1.21.1/Yarn custom-data seam. Copies metadata only; never changes the native eight slots. */
@Mixin(VillagerEntity.class)
public abstract class EmeraldResidentCustodyMixin implements EmeraldCustodyAccess {
    @Unique private NbtElement jev$emeraldCustody;
    @Override public NbtElement jev$emeraldCustodyTag() { return jev$emeraldCustody == null ? null : jev$emeraldCustody.copy(); }
    @Override public void jev$installEmeraldCustody(EmeraldCustodyStamp stamp) {
        var resident = (VillagerEntity)(Object)this;
        if (!(resident.getWorld() instanceof ServerWorld world) || !world.getServer().isOnThread())
            throw new IllegalStateException("economy-server-thread-required");
        if (stamp == null || stamp.account().kind() != Kind.PERSONAL
                || !resident.getUuid().equals(stamp.account().residentId())
                || !world.getRegistryKey().getValue().toString().equals(stamp.account().dimension()))
            throw new IllegalArgumentException("economy-custody-native-identity");
        if (jev$emeraldCustody != null) {
            if (stamp.equals(EmeraldCustodyStamp.fromNbt(jev$emeraldCustody))) return;
            throw new IllegalStateException("economy-custody-already-installed");
        }
        jev$emeraldCustody = stamp.toNbt();
    }
    @Inject(method = "readCustomDataFromNbt(Lnet/minecraft/nbt/NbtCompound;)V", at = @At("TAIL"), require = 1)
    private void jev$readEmeraldCustody(NbtCompound nbt, CallbackInfo ci) {
        var raw = nbt.get(EmeraldCustodyStamp.TAG); jev$emeraldCustody = raw == null ? null : raw.copy();
    }
    @Inject(method = "writeCustomDataToNbt(Lnet/minecraft/nbt/NbtCompound;)V", at = @At("TAIL"), require = 1)
    private void jev$writeEmeraldCustody(NbtCompound nbt, CallbackInfo ci) {
        if (jev$emeraldCustody != null) nbt.put(EmeraldCustodyStamp.TAG, jev$emeraldCustody.copy());
    }
}
