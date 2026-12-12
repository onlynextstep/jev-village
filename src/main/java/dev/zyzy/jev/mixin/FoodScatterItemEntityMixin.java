package dev.zyzy.jev.mixin;

import dev.zyzy.jev.city.CityFoodSourceScatter;
import dev.zyzy.jev.city.durability.*;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.inventory.StackReference;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.TeleportTarget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ItemEntity.class)
public abstract class FoodScatterItemEntityMixin implements FoodScatterItemAccess {
    @Unique private FoodScatterItemState jev$scatterItem=new FoodScatterItemState();
    @Override public FoodScatterItemState jev$scatterItemState(){if(jev$scatterItem==null)jev$scatterItem=new FoodScatterItemState();return jev$scatterItem;}
    @Unique private ItemEntity jev$item(){return (ItemEntity)(Object)this;}
    @Unique private boolean jev$allowed(String reason){return jev$scatterItemState().applicationActive()||CityFoodSourceScatter.beforeItemMutation(jev$item(),reason);}
    @Inject(method="readCustomDataFromNbt(Lnet/minecraft/nbt/NbtCompound;)V",at=@At("HEAD"),require=1)
    private void jev$readBeforeNativeItem(NbtCompound n,CallbackInfo ci){
        jev$scatterItem=FoodScatterItemState.read(n.get(FoodScatterItemOrigin.TAG),n.get(FoodEndpointReceipt.TAG),n.get(FoodEndpointState.INVENTORY_TAG),n.get(FoodEndpointBirth.TAG),n.get(FoodBirthCancellation.TAG),n.get(FoodResidentMigrationMarker.TAG));jev$scatterItem.beginNativeRead();
    }
    @Inject(method="readCustomDataFromNbt(Lnet/minecraft/nbt/NbtCompound;)V",at=@At("RETURN"),require=1)
    private void jev$readAfterNativeItem(NbtCompound n,CallbackInfo ci){jev$scatterItem.endNativeRead();jev$scatterItem.bindStack(jev$item().getStack());}
    @Inject(method="writeCustomDataToNbt(Lnet/minecraft/nbt/NbtCompound;)V",at=@At("TAIL"),require=1)
    private void jev$writeItemEvidence(NbtCompound n,CallbackInfo ci){
        var state=jev$scatterItemState();var raw=state.originRaw();if(raw!=null)n.put(FoodScatterItemOrigin.TAG,raw);
        if(state.endpoint().present())n.put(FoodEndpointReceipt.TAG,state.endpoint().toNbt());
        var birth=state.endpoint().birthNbtForSave();if(birth!=null)n.put(FoodEndpointBirth.TAG,birth);
        var cancel=state.endpoint().cancellationNbtForSave();if(cancel!=null)n.put(FoodBirthCancellation.TAG,cancel);
        var migration=state.migrationRaw();if(migration!=null)n.put(FoodResidentMigrationMarker.TAG,migration);
        var mirror=state.mirrorForSave(jev$item().getStack(),jev$item().getRegistryManager());if(mirror!=null)n.put(FoodEndpointState.INVENTORY_TAG,mirror);
    }
    @Inject(method="getStack()Lnet/minecraft/item/ItemStack;",at=@At("RETURN"),require=1)
    private void jev$trackActualBorrowedStack(CallbackInfoReturnable<ItemStack> ci){jev$scatterItemState().bindStack(ci.getReturnValue());}
    @Inject(method="setStack(Lnet/minecraft/item/ItemStack;)V",at=@At("HEAD"),require=1)
    private void jev$guardStackReplacement(ItemStack next,CallbackInfo ci){if(!jev$allowed("set-stack"))throw new IllegalStateException("food-scatter-item-held");}
    @Inject(method="tick()V",at=@At("HEAD"),cancellable=true,require=1)
    private void jev$guardWholeTick(CallbackInfo ci){if(!jev$allowed("tick"))ci.cancel();}
    @Inject(method="onPlayerCollision(Lnet/minecraft/entity/player/PlayerEntity;)V",at=@At("HEAD"),cancellable=true,require=1)
    private void jev$guardWholePlayerPickup(PlayerEntity player,CallbackInfo ci){if(!jev$allowed("player-pickup"))ci.cancel();}
    @Inject(method="damage(Lnet/minecraft/entity/damage/DamageSource;F)Z",at=@At("HEAD"),cancellable=true,require=1)
    private void jev$guardWholeDamage(DamageSource source,float amount,CallbackInfoReturnable<Boolean> ci){if(!jev$allowed("damage"))ci.setReturnValue(false);}
    @Inject(method="tryMerge(Lnet/minecraft/entity/ItemEntity;)V",at=@At("HEAD"),cancellable=true,require=1)
    private void jev$guardBothMergeItems(ItemEntity other,CallbackInfo ci){if(!jev$allowed("merge")||!CityFoodSourceScatter.beforeItemMutation(other,"merge"))ci.cancel();}
    @Inject(method="teleportTo(Lnet/minecraft/world/TeleportTarget;)Lnet/minecraft/entity/Entity;",at=@At("HEAD"),cancellable=true,require=1)
    private void jev$guardWholeTeleport(TeleportTarget target,CallbackInfoReturnable<Entity> ci){if(!jev$allowed("teleport"))ci.setReturnValue(null);}
    @Inject(method="getStackReference(I)Lnet/minecraft/inventory/StackReference;",at=@At("HEAD"),cancellable=true,require=1)
    private void jev$guardCommandStackReference(int index,CallbackInfoReturnable<StackReference> ci){if(!jev$allowed("command-item-slot"))ci.setReturnValue(StackReference.EMPTY);}
}
