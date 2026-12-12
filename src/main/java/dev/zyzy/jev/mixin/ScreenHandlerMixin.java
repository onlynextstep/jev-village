package dev.zyzy.jev.mixin;

import dev.zyzy.jev.village.VillageChiefService;
import net.minecraft.block.entity.BarrelBlockEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.server.network.ServerPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Associate a registered barrel's net withdrawal with the player who clicked it. */
@Mixin(ScreenHandler.class)
public abstract class ScreenHandlerMixin {
    @Unique private VillageChiefService.BarrelClickSnapshot jev$barrelClick;

    @Inject(method = "onSlotClick", at = @At("HEAD"))
    private void jev$beforeSlotClick(int slot, int button, SlotActionType action,
                                     PlayerEntity player, CallbackInfo ci) {
        jev$barrelClick = null;
        if (player instanceof ServerPlayerEntity serverPlayer && serverPlayer.getServer() != null
                && (Object) this instanceof GenericContainerScreenHandler handler
                && handler.getInventory() instanceof BarrelBlockEntity barrel)
            jev$barrelClick = VillageChiefService.get(serverPlayer.getServer())
                    .beginBarrelClick(serverPlayer, barrel);
    }

    @Inject(method = "onSlotClick", at = @At("TAIL"))
    private void jev$afterSlotClick(int slot, int button, SlotActionType action,
                                    PlayerEntity player, CallbackInfo ci) {
        if (jev$barrelClick != null && player instanceof ServerPlayerEntity serverPlayer
                && serverPlayer.getServer() != null)
            VillageChiefService.get(serverPlayer.getServer()).endBarrelClick(jev$barrelClick);
        jev$barrelClick = null;
    }
}
