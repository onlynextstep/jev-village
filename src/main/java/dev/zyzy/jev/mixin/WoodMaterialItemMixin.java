package dev.zyzy.jev.mixin;

import dev.zyzy.jev.city.WoodMaterialDrops;
import java.util.UUID;
import net.minecraft.entity.ItemEntity;
import net.minecraft.nbt.NbtCompound;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(ItemEntity.class)
public abstract class WoodMaterialItemMixin implements WoodMaterialDrops.Access {
    @Shadow private UUID owner;
    @Shadow private UUID throwerUuid;
    @Unique private WoodMaterialDrops.Origin jev$woodOrigin;
    public WoodMaterialDrops.Origin jev$woodOrigin(){return jev$woodOrigin;}
    public void jev$woodOrigin(WoodMaterialDrops.Origin origin){jev$woodOrigin=origin;}
    public UUID jev$woodPickupOwner(){return owner;}
    public UUID jev$woodThrower(){return throwerUuid;}
    @Inject(method="canMerge()Z",at=@At("HEAD"),cancellable=true,require=1)
    private void jev$keepSource(CallbackInfoReturnable<Boolean> ci){if(jev$woodOrigin!=null)ci.setReturnValue(false);}
    @Inject(method="setStack(Lnet/minecraft/item/ItemStack;)V",at=@At("HEAD"),require=1)
    private void jev$rejectUnprovenStackMutation(net.minecraft.item.ItemStack stack,CallbackInfo ci){
        if(jev$woodOrigin==null)return;var before=((ItemEntity)(Object)this).getStack();
        if(stack.isEmpty()||stack.getCount()>before.getCount()||!net.minecraft.item.ItemStack.areItemsAndComponentsEqual(before,stack))jev$woodOrigin=null;
    }
    @Inject(method="writeCustomDataToNbt(Lnet/minecraft/nbt/NbtCompound;)V",at=@At("TAIL"),require=1)
    private void jev$writeSource(NbtCompound n,CallbackInfo ci){if(jev$woodOrigin!=null)n.put("JevWoodOrigin",jev$woodOrigin.nbt());}
    @Inject(method="readCustomDataFromNbt(Lnet/minecraft/nbt/NbtCompound;)V",at=@At("TAIL"),require=1)
    private void jev$readSource(NbtCompound n,CallbackInfo ci){jev$woodOrigin=n.contains("JevWoodOrigin",10)?WoodMaterialDrops.Origin.read(n.getCompound("JevWoodOrigin")):null;}
}
