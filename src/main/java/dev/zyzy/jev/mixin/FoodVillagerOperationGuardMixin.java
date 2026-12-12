package dev.zyzy.jev.mixin;
import dev.zyzy.jev.city.durability.FoodInventoryGuard;
import dev.zyzy.jev.city.durability.FoodScatterChildPickupMutation;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import net.minecraft.util.math.Vec3i;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.EntityType;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(VillagerEntity.class)
public abstract class FoodVillagerOperationGuardMixin extends MobEntity implements FoodScatterChildPickupMutation.NativeEligibility {
    protected FoodVillagerOperationGuardMixin(EntityType<? extends MobEntity> type, World world) { super(type, world); }
    @Override public boolean jev$foodPickupNotDead() { return !dead; }
    @Override public Vec3i jev$foodPickupRange() { return getItemPickUpRangeExpander(); }
    @Inject(method={"eatForBreeding()V","consumeAvailableFood()V"},at=@At("HEAD"),cancellable=true,require=1)
    private void jev$foodConsumption(CallbackInfo ci) {
        if (!FoodInventoryGuard.operationAllowed(((VillagerEntity)(Object)this).getInventory())) ci.cancel();
    }
    @Inject(method="loot(Lnet/minecraft/entity/ItemEntity;)V",at=@At("HEAD"),cancellable=true,require=1)
    private void jev$foodLoot(ItemEntity item,CallbackInfo ci) {
        if (!FoodInventoryGuard.operationAllowed(((VillagerEntity)(Object)this).getInventory())) ci.cancel();
    }
    @Inject(method="canGather(Lnet/minecraft/item/ItemStack;)Z",at=@At("HEAD"),cancellable=true,require=1)
    private void jev$foodGather(ItemStack stack,CallbackInfoReturnable<Boolean> ci) {
        var actor = (VillagerEntity)(Object)this;
        if (!FoodInventoryGuard.operationAllowed(actor.getInventory())
                && !FoodScatterChildPickupMutation.gatherAllowed(actor, stack)) ci.setReturnValue(false);
    }
}
