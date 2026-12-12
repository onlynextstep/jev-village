package dev.zyzy.jev.mixin;
import dev.zyzy.jev.city.durability.FoodInventoryGuard;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.entity.player.PlayerEntity;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(ScreenHandler.class)
public abstract class FoodScreenOperationGuardMixin {
    @Shadow protected abstract void endQuickCraft();
    @Shadow public abstract void syncState();
    @Inject(method="onSlotClick(IILnet/minecraft/screen/slot/SlotActionType;Lnet/minecraft/entity/player/PlayerEntity;)V",at=@At("HEAD"),cancellable=true,require=1)
    private void jev$foodClick(int slot,int button,SlotActionType action,PlayerEntity player,CallbackInfo ci) {
        for (var entry : ((ScreenHandler)(Object)this).slots) {
            if (!FoodInventoryGuard.operationAllowed(entry.inventory)) {
                endQuickCraft(); syncState(); ci.cancel(); return;
            }
        }
    }
}
