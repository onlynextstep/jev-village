package dev.zyzy.jev.mixin;

import dev.zyzy.jev.village.VillageChiefService;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.slot.TradeOutputSlot;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.village.Merchant;
import net.minecraft.village.MerchantInventory;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Observe the actual input stacks before vanilla depletes them. */
@Mixin(TradeOutputSlot.class)
public abstract class TradeOutputSlotMixin {
    @Shadow @Final private MerchantInventory merchantInventory;
    @Shadow @Final private Merchant merchant;

    @Inject(method = "onTakeItem", at = @At("HEAD"))
    private void jev$captureTradeInput(PlayerEntity player, ItemStack stack, CallbackInfo ci) {
        if (player instanceof ServerPlayerEntity serverPlayer && serverPlayer.getServer() != null
                && merchant instanceof VillagerEntity villager)
            VillageChiefService.get(serverPlayer.getServer())
                    .captureTradeInput(serverPlayer, villager, merchantInventory);
    }
}
