package dev.zyzy.jev.mixin;
import dev.zyzy.jev.city.durability.FoodScatterItemState;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
/** Previously borrowed live references remain protected; detached copies stay ordinary. */
@Mixin(ItemStack.class)
public abstract class FoodScatterItemStackMixin {
    @Inject(method={"setCount(I)V","applyChanges(Lnet/minecraft/component/ComponentChanges;)V","applyUnvalidatedChanges(Lnet/minecraft/component/ComponentChanges;)V","applyComponentsFrom(Lnet/minecraft/component/ComponentMap;)V"},at=@At("HEAD"),require=1)
    private void jev$beforeLiveStackWrite(CallbackInfo ci){FoodScatterItemState.requireStackMutation((ItemStack)(Object)this);}
    @Inject(method={"set(Lnet/minecraft/component/ComponentType;Ljava/lang/Object;)Ljava/lang/Object;","remove(Lnet/minecraft/component/ComponentType;)Ljava/lang/Object;"},at=@At("HEAD"),require=1)
    private void jev$beforeLiveComponentWrite(CallbackInfoReturnable<Object> ci){FoodScatterItemState.requireStackMutation((ItemStack)(Object)this);}
}
