package dev.zyzy.jev.mixin;

import dev.zyzy.jev.village.VillageChiefService;
import net.minecraft.entity.passive.MerchantEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.village.TradeOffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Observe completed vanilla trades; chief planning never invokes this transaction. */
@Mixin(MerchantEntity.class)
public abstract class MerchantEntityMixin {
    @Inject(method = "trade", at = @At("TAIL"))
    private void jev$observeTrade(TradeOffer offer, CallbackInfo ci) {
        MerchantEntity merchant = (MerchantEntity) (Object) this;
        if (merchant instanceof VillagerEntity villager
                && villager.getCustomer() instanceof ServerPlayerEntity player
                && villager.getServer() != null)
            VillageChiefService.get(villager.getServer()).onVanillaTrade(villager, offer, player);
    }
}
