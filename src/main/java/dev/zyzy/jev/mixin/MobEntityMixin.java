package dev.zyzy.jev.mixin;

import dev.zyzy.jev.debug.VillagerDebugAccess;
import net.minecraft.entity.mob.MobEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** NoAI skips mobTick, so disabling AI must clear intents at the setter itself. */
@Mixin(MobEntity.class)
public abstract class MobEntityMixin {
    @Inject(method="setAiDisabled",at=@At("TAIL"))
    private void jev$cancelDisabledVillager(boolean disabled,CallbackInfo ci) {
        MobEntity mob=(MobEntity)(Object)this;
        if(disabled&&!mob.getWorld().isClient&&mob instanceof VillagerDebugAccess access)
            access.jev$stopVillage();
    }
}
