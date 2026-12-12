package dev.zyzy.jev.mixin;

import dev.zyzy.jev.brain.VillagerController;
import dev.zyzy.jev.debug.VillagerActivitySnapshot;
import dev.zyzy.jev.debug.VillagerDebugAccess;
import dev.zyzy.jev.city.durability.FoodEndpointAccess;
import dev.zyzy.jev.city.durability.FoodEndpointReceipt;
import dev.zyzy.jev.city.durability.FoodEndpointState;
import dev.zyzy.jev.village.VillageChiefService;
import net.minecraft.entity.passive.VillagerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(VillagerEntity.class)
public abstract class VillagerEntityMixin implements dev.zyzy.jev.city.ResidentFoodPlanAccess, VillagerDebugAccess, dev.zyzy.jev.city.ResidentFoodAccess,
        dev.zyzy.jev.city.CityFoodSaveProbeAccess, FoodEndpointAccess,
        dev.zyzy.jev.city.durability.FoodResidentMigrationAccess, dev.zyzy.jev.city.CityCropHarvestAccess,
        dev.zyzy.jev.city.CityBreadBakingAccess {
    @Unique private dev.zyzy.jev.city.CityBreadBakingHistory jev$cityBreadBakingHistory = new dev.zyzy.jev.city.CityBreadBakingHistory();
    @Override public dev.zyzy.jev.city.CityBreadBakingHistory jev$cityBreadBakingHistory() { return jev$cityBreadBakingHistory; }
    @Inject(method="readCustomDataFromNbt(Lnet/minecraft/nbt/NbtCompound;)V",at=@At("TAIL"),require=1)
    private void jev$readCityBreadBaking(net.minecraft.nbt.NbtCompound nbt,CallbackInfo ci) {
        jev$cityBreadBakingHistory = dev.zyzy.jev.city.CityBreadBakingHistory.fromNbt(nbt.get(dev.zyzy.jev.city.CityBreadBakingHistory.TAG));
    }
    @Inject(method="writeCustomDataToNbt(Lnet/minecraft/nbt/NbtCompound;)V",at=@At("TAIL"),require=1)
    private void jev$writeCityBreadBaking(net.minecraft.nbt.NbtCompound nbt,CallbackInfo ci) {
        if (jev$cityBreadBakingHistory.present()) nbt.put(dev.zyzy.jev.city.CityBreadBakingHistory.TAG,jev$cityBreadBakingHistory.toNbt());
    }
    @Unique private dev.zyzy.jev.city.CityCropHarvestHistory jev$cityCropHarvestHistory = new dev.zyzy.jev.city.CityCropHarvestHistory();
    @Override public dev.zyzy.jev.city.CityCropHarvestHistory jev$cityCropHarvestHistory() { return jev$cityCropHarvestHistory; }
    @Inject(method="readCustomDataFromNbt(Lnet/minecraft/nbt/NbtCompound;)V",at=@At("TAIL"),require=1)
    private void jev$readCityCropHarvest(net.minecraft.nbt.NbtCompound nbt,CallbackInfo ci) {
        jev$cityCropHarvestHistory = dev.zyzy.jev.city.CityCropHarvestHistory.fromNbt(nbt.get(dev.zyzy.jev.city.CityCropHarvestHistory.TAG));
    }
    @Inject(method="writeCustomDataToNbt(Lnet/minecraft/nbt/NbtCompound;)V",at=@At("TAIL"),require=1)
    private void jev$writeCityCropHarvest(net.minecraft.nbt.NbtCompound nbt,CallbackInfo ci) {
        if (jev$cityCropHarvestHistory.present()) nbt.put(dev.zyzy.jev.city.CityCropHarvestHistory.TAG,jev$cityCropHarvestHistory.toNbt());
    }
    @Unique private FoodEndpointState jev$foodEndpoint = new FoodEndpointState();
    @Unique private net.minecraft.nbt.NbtElement jev$foodMigration;
    @Inject(method="onDeath(Lnet/minecraft/entity/damage/DamageSource;)V",at=@At("HEAD"),require=1)
    private void jev$beforeNativeResidentDeath(net.minecraft.entity.damage.DamageSource source,CallbackInfo ci){
        dev.zyzy.jev.city.CityFoodTransactionService.beforeResidentDeath((VillagerEntity)(Object)this);
    }
    @Inject(method="onDeath(Lnet/minecraft/entity/damage/DamageSource;)V",at=@At("TAIL"),require=1)
    private void jev$afterNativeResidentDeath(net.minecraft.entity.damage.DamageSource source,CallbackInfo ci){
        dev.zyzy.jev.city.CityFoodTransactionService.afterResidentDeath((VillagerEntity)(Object)this);
    }
    @Override public FoodEndpointState jev$foodEndpointState() { return jev$foodEndpoint; }
    @Override public net.minecraft.nbt.NbtElement jev$foodMigrationTag() {
        return jev$foodMigration == null ? null : jev$foodMigration.copy();
    }
    @Override public void jev$foodMigrationTag(net.minecraft.nbt.NbtElement value) {
        var resident = (VillagerEntity)(Object)this;
        if (!(resident.getWorld() instanceof net.minecraft.server.world.ServerWorld world)
                || !world.getServer().isOnThread())
            throw new IllegalStateException("food-migration-owner-thread-required");
        if (value != null) {
            var marker = dev.zyzy.jev.city.durability.FoodResidentMigrationMarker.fromNbt(value);
            marker.requireNativeState(jev$foodEndpoint,resident.getUuid());
        }
        jev$foodMigration = value == null ? null : value.copy();
    }

    @Inject(method = "readCustomDataFromNbt(Lnet/minecraft/nbt/NbtCompound;)V", at = @At("TAIL"), require = 1)
    private void jev$readFoodEndpoint(net.minecraft.nbt.NbtCompound nbt, CallbackInfo ci) {
        jev$foodEndpoint = FoodEndpointState.fromNbt(nbt.get(FoodEndpointReceipt.TAG));
        jev$foodEndpoint.readBirth(nbt.get(dev.zyzy.jev.city.durability.FoodEndpointBirth.TAG));
        jev$foodEndpoint.readCancellation(nbt.get(dev.zyzy.jev.city.durability.FoodBirthCancellation.TAG));
        jev$foodEndpoint.readInventoryMirror(nbt.get(FoodEndpointState.INVENTORY_TAG));
        var migration = nbt.get(dev.zyzy.jev.city.durability.FoodResidentMigrationMarker.TAG);
        jev$foodMigration = migration == null ? null : migration.copy();
    }

    @Inject(method = "writeCustomDataToNbt(Lnet/minecraft/nbt/NbtCompound;)V", at = @At("TAIL"), require = 1)
    private void jev$writeFoodEndpoint(net.minecraft.nbt.NbtCompound nbt, CallbackInfo ci) {
        if (jev$foodEndpoint.present()) nbt.put(FoodEndpointReceipt.TAG, jev$foodEndpoint.toNbt());
        var birth = jev$foodEndpoint.birthNbtForSave();
        if (birth != null) nbt.put(dev.zyzy.jev.city.durability.FoodEndpointBirth.TAG, birth);
        var cancellation = jev$foodEndpoint.cancellationNbtForSave();
        if (cancellation != null) nbt.put(dev.zyzy.jev.city.durability.FoodBirthCancellation.TAG, cancellation);
        var villager = (VillagerEntity)(Object)this;
        var mirror = jev$foodEndpoint.inventoryMirrorForSave(villager.getInventory(), villager.getWorld().getRegistryManager());
        if (mirror != null) nbt.put(FoodEndpointState.INVENTORY_TAG, mirror);
        if (jev$foodMigration != null)
            nbt.put(dev.zyzy.jev.city.durability.FoodResidentMigrationMarker.TAG, jev$foodMigration.copy());
    }
    @Unique private dev.zyzy.jev.city.CityFoodSaveProbeState jev$saveProbe = new dev.zyzy.jev.city.CityFoodSaveProbeState();
    @Override public dev.zyzy.jev.city.CityFoodSaveProbeState jev$saveProbeState() { return jev$saveProbe; }
    @Inject(method = "readCustomDataFromNbt(Lnet/minecraft/nbt/NbtCompound;)V", at = @At("TAIL"), require = 1)
    private void jev$readSaveProbe(net.minecraft.nbt.NbtCompound nbt, CallbackInfo ci) {
        jev$saveProbe = dev.zyzy.jev.city.CityFoodSaveProbeState.fromNbt(
                nbt.get(dev.zyzy.jev.city.durability.ProbeReceipt.TAG));
    }
    @Inject(method = "writeCustomDataToNbt(Lnet/minecraft/nbt/NbtCompound;)V", at = @At("TAIL"), require = 1)
    private void jev$writeSaveProbe(net.minecraft.nbt.NbtCompound nbt, CallbackInfo ci) {
        if (jev$saveProbe.present()) nbt.put(dev.zyzy.jev.city.durability.ProbeReceipt.TAG, jev$saveProbe.toNbt());
    }
    @Redirect(method = "loot(Lnet/minecraft/entity/ItemEntity;)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/entity/InventoryOwner;pickUpItem(Lnet/minecraft/entity/mob/MobEntity;Lnet/minecraft/entity/InventoryOwner;Lnet/minecraft/entity/ItemEntity;)V"),
            require = 1)
    private void jev$observeGroundPickup(net.minecraft.entity.mob.MobEntity mob,
                                        net.minecraft.entity.InventoryOwner inventoryOwner,
                                        net.minecraft.entity.ItemEntity item) {
        if (!dev.zyzy.jev.city.CityFoodAudit.enabled(item.getWorld())) {
            net.minecraft.entity.InventoryOwner.pickUpItem(mob, inventoryOwner, item); return;
        }
        dev.zyzy.jev.city.CityFoodAudit.observeVillagerPickup((VillagerEntity)(Object)this, item,
                () -> net.minecraft.entity.InventoryOwner.pickUpItem(mob, inventoryOwner, item));
    }

    @Unique private int jev$carrotsBeforeBreeding;

    @Inject(method = "eatForBreeding()V", at = @At("HEAD"), require = 1)
    private void jev$beforeBreedingFood(CallbackInfo ci) {
        VillagerEntity villager = (VillagerEntity)(Object)this;
        jev$carrotsBeforeBreeding = dev.zyzy.jev.city.CityFoodAudit.enabled(villager.getWorld())
                ? dev.zyzy.jev.city.CityFoodAudit.countCarrots(villager.getInventory()) : -1;
    }

    @Inject(method = "eatForBreeding()V", at = @At("RETURN"), require = 1)
    private void jev$afterBreedingFood(CallbackInfo ci) {
        VillagerEntity villager = (VillagerEntity)(Object)this;
        if (dev.zyzy.jev.city.CityFoodAudit.enabled(villager.getWorld())
                && villager.getWorld() instanceof net.minecraft.server.world.ServerWorld world)
            dev.zyzy.jev.city.CityFoodAudit.breeding(world, villager, jev$carrotsBeforeBreeding,
                    dev.zyzy.jev.city.CityFoodAudit.countCarrots(villager.getInventory()));
    }

    @Unique private dev.zyzy.jev.city.ResidentFoodPlanState jev$foodPlan=new dev.zyzy.jev.city.ResidentFoodPlanState();
    @Override public dev.zyzy.jev.city.ResidentFoodPlanState jev$foodPlanState(){return jev$foodPlan;}
    @Override public String jev$foodPlanGoal(){return jev$villageController==null?"UNPLANNED":jev$villageController.foodPlanGoal();}
    @Override public long jev$foodPlanRevision(){return jev$villageController==null?0:jev$villageController.foodPlanRevision();}
    @Override public boolean jev$publicContactBusy(){return jev$villageController!=null&&jev$villageController.publicContactBusy();}
    @Override public boolean jev$publicContactActive(){return jev$villageController!=null&&jev$villageController.publicContactActive();}
    @Override public void jev$releaseWaterNavigation(){if(jev$villageController!=null)jev$villageController.releaseWaterNavigation();}
    @Override public void jev$runOwnedRouteDoors(){if(jev$villageController!=null)jev$villageController.runOwnedRouteDoors();}
    @Override public boolean jev$holdWoodNavigation(){return jev$villageController!=null&&jev$villageController.holdWoodNavigation();}
    @Override public boolean jev$woodToolContextAvailable(){return jev$villageController!=null&&jev$villageController.woodToolContextAvailable();}
    @Override public boolean jev$canConsiderEnterprise(){return jev$villageController!=null&&jev$villageController.canConsiderEnterprise();}
    @Override public boolean jev$woodToolExecutorAvailable(){return jev$villageController!=null&&jev$villageController.woodToolExecutorAvailable();}
    @Override public java.util.Map<String,Object> jev$woodToolFacts(){return jev$villageController==null?java.util.Map.of():jev$villageController.toolFacts();}
    @Override public dev.zyzy.jev.city.OwnedRouteRecalculation.Permit jev$nativeRouteRecalculation(){
        return jev$villageController==null?null:jev$villageController.nativeRouteRecalculation();
    }
    @Override public boolean jev$holdPublicContactNavigation(){return jev$villageController!=null&&jev$villageController.holdPublicContactNavigation();}
    @Override public boolean jev$personalFoodChoiceBusy(){return jev$villageController!=null&&jev$villageController.personalFoodChoiceBusy();}
    @Override public String jev$personalFoodChoiceBlocker(){
        return jev$villageController==null?null:jev$villageController.personalFoodChoiceBlocker();
    }
    @Unique private VillagerController jev$villageController;
    @Unique private dev.zyzy.jev.city.ResidentFoodState jev$food = new dev.zyzy.jev.city.ResidentFoodState();
    @Override public dev.zyzy.jev.city.ResidentFoodState jev$foodState() { return jev$food; }
    @Inject(method = "readCustomDataFromNbt", at = @At("TAIL"))
    private void jev$readFood(net.minecraft.nbt.NbtCompound nbt, CallbackInfo ci) {
        jev$food = dev.zyzy.jev.city.ResidentFoodState.fromNbt(nbt.get("jev_city_food_v1"));
        jev$foodPlan=dev.zyzy.jev.city.ResidentFoodPlanState.fromNbt(nbt.get("jev_food_plan_v1"));
    }
    @Inject(method = "writeCustomDataToNbt", at = @At("TAIL"))
    private void jev$writeFood(net.minecraft.nbt.NbtCompound nbt, CallbackInfo ci) {
        if(jev$food.hasState()) nbt.put("jev_city_food_v1",jev$food.toNbt());
        if(jev$foodPlan.hasState())nbt.put("jev_food_plan_v1",jev$foodPlan.toNbt());
    }

    @Inject(method="tick()V",at=@At("HEAD"),require=1)
    private void jev$validatePublicContact(CallbackInfo ci){
        if(jev$villageController!=null){jev$villageController.releaseWaterNavigation();jev$villageController.validatePublicContact();}
    }

    @Inject(method = "mobTick", at = @At("TAIL"))
    private void jev$tickVillage(CallbackInfo ci) {
        if (jev$villageController == null)
            jev$villageController = new VillagerController((VillagerEntity)(Object)this);
        jev$villageController.tick();
        VillagerEntity villager = (VillagerEntity)(Object)this;
        if (villager.getServer() != null && villager.getCommandTags().contains(VillageChiefService.CHIEF_TAG))
            VillageChiefService.get(villager.getServer()).tickChief(villager);
        jev$villageController.coordinateChildChoiceNavigation();
    }

    @Override public VillagerActivitySnapshot jev$activitySnapshot() {
        return jev$villageController == null
                ? VillagerActivitySnapshot.UNAVAILABLE : jev$villageController.activitySnapshot();
    }

    @Override public String jev$villageDebug() {
        return jev$villageController == null ? "villager-controller=uninitialized" : jev$villageController.debug();
    }

    @Override public void jev$stopVillage() {
        if (jev$villageController != null) jev$villageController.stop();
    }

    @Override public boolean jev$canChiefWork() {
        return jev$villageController != null && jev$villageController.canChiefWork();
    }

    @Override public java.util.List<dev.zyzy.jev.city.CityChiefSurvey.Target> jev$chiefSurveyCandidates(java.util.UUID cityId) {
        return jev$villageController == null ? java.util.List.of() : jev$villageController.chiefSurveyCandidates(cityId);
    }
    @Override public dev.zyzy.jev.city.CityChiefSurvey.Capture jev$chiefSurveyCapture(java.util.UUID cityId){return jev$villageController==null?null:jev$villageController.chiefSurveyCapture(cityId);}
    @Override public boolean jev$commitChiefSurveyCapture(dev.zyzy.jev.city.CityChiefSurvey.Capture capture,boolean noCandidate){return jev$villageController!=null&&jev$villageController.commitChiefSurveyCapture(capture,noCandidate);}
    @Override public boolean jev$assignChiefSurvey(java.util.UUID cityId, dev.zyzy.jev.city.CityChiefSurvey.Target target) {
        return jev$villageController != null && jev$villageController.assignChiefSurvey(cityId, target);
    }
    @Override public boolean jev$assignChiefSurvey(java.util.UUID cityId,dev.zyzy.jev.city.CityChiefSurvey.Target target,java.util.UUID token) {
        return jev$villageController!=null&&jev$villageController.assignChiefSurvey(cityId,target,token);
    }
    @Override public dev.zyzy.jev.city.CityChiefSurvey.Completion jev$chiefSurveyCompletion(java.util.UUID token){return jev$villageController==null?null:jev$villageController.chiefSurveyCompletion(token);}
    @Override public boolean jev$chiefSurveyMoved(java.util.UUID token){return jev$villageController!=null&&jev$villageController.chiefSurveyMoved(token);}
    @Override public void jev$cancelChiefSurvey(java.util.UUID token,String reason){if(jev$villageController!=null)jev$villageController.cancelChiefSurvey(token,reason);}
    @Override public boolean jev$chiefSurveyActive() { return jev$villageController != null && jev$villageController.chiefSurveyActive(); }
    @Override public boolean jev$holdChiefSurveyNavigation() {
        return jev$villageController != null && jev$villageController.holdChiefSurveyNavigation();
    }
    @Override public void jev$cancelChiefSurvey() { if (jev$villageController != null) jev$villageController.cancelChiefSurvey(); }

    @Override public boolean jev$canChiefTrade(net.minecraft.entity.player.PlayerEntity player) {
        return jev$villageController != null && jev$villageController.canChiefTrade(player);
    }

    @Override public boolean jev$prepareChiefTrade(net.minecraft.entity.player.PlayerEntity player) {
        return jev$villageController != null && jev$villageController.prepareChiefTrade(player);
    }

    @Override public boolean jev$assignChiefWork(java.util.UUID chiefId, String provider) {
        return jev$villageController != null && jev$villageController.assignChiefWork(chiefId, provider);
    }

    @Override public int jev$chiefStoreSlot(net.minecraft.util.math.BlockPos barrel) {
        return jev$villageController == null ? -1 : jev$villageController.chiefStoreSlot(barrel);
    }

    @Override public boolean jev$assignChiefStore(java.util.UUID chiefId,
            net.minecraft.util.math.BlockPos barrel, String provider) {
        return jev$villageController != null && jev$villageController.assignChiefStore(chiefId, barrel, provider);
    }
    @Override public int jev$cityStoreSlot(java.util.UUID cityId, java.util.UUID leader,
                                         net.minecraft.util.math.BlockPos barrel) {
        return jev$villageController==null?-1:jev$villageController.cityStoreSlot(cityId,leader,barrel);
    }
    @Override public boolean jev$proposeCityStore(java.util.UUID cityId, java.util.UUID leader,
                                                net.minecraft.util.math.BlockPos barrel, String source) {
        return jev$villageController!=null && jev$villageController.proposeCityStore(cityId, leader, barrel, source);
    }
    @Override public dev.zyzy.jev.city.CityBreadBaking.Candidate jev$cityBakeCandidate(java.util.UUID cityId,java.util.UUID leader) {
        return jev$villageController==null?null:jev$villageController.cityBakeCandidate(cityId,leader);
    }
    @Override public boolean jev$proposeCityBake(java.util.UUID cityId,java.util.UUID leader,
                                                dev.zyzy.jev.city.CityBreadBaking.Candidate candidate,String source) {
        return jev$villageController!=null&&jev$villageController.proposeCityBake(cityId,leader,candidate,source);
    }
    @Override public boolean jev$proposeCityFarm(java.util.UUID cityId, java.util.UUID leader,
                                               net.minecraft.util.math.BlockPos crop, net.minecraft.util.math.BlockPos store, String source) {
        return jev$villageController!=null && jev$villageController.proposeCityFarm(cityId, leader, crop, store, source);
    }
    @Override public boolean jev$proposeCityBake(java.util.UUID cityId,java.util.UUID leader,
                                                dev.zyzy.jev.city.CityBreadBaking.Candidate candidate,String source,
                                                dev.zyzy.jev.ai.VillagerChiefFoodContext heard) {
        return jev$villageController!=null&&jev$villageController.proposeCityBake(cityId,leader,candidate,source,heard);
    }
    @Override public boolean jev$proposeCityStore(java.util.UUID cityId,java.util.UUID leader,
                                                 net.minecraft.util.math.BlockPos barrel,String source,
                                                 dev.zyzy.jev.ai.VillagerChiefFoodContext heard) {
        return jev$villageController!=null&&jev$villageController.proposeCityStore(cityId,leader,barrel,source,heard);
    }
    @Override public boolean jev$proposeCityFarm(java.util.UUID cityId,java.util.UUID leader,
                                                net.minecraft.util.math.BlockPos crop,net.minecraft.util.math.BlockPos store,String source,
                                                dev.zyzy.jev.ai.VillagerChiefFoodContext heard) {
        return jev$villageController!=null&&jev$villageController.proposeCityFarm(cityId,leader,crop,store,source,heard);
    }
    @Override public String jev$publicWorkLastFailure() {
        return jev$villageController==null?"controller-unavailable":jev$villageController.publicWorkLastFailure();
    }

    @Override public boolean jev$assignCityStore(java.util.UUID cityId, java.util.UUID leader,
                                               net.minecraft.util.math.BlockPos barrel, String provider) {
        return jev$villageController!=null&&jev$villageController.assignCityStore(cityId,leader,barrel,provider);
    }

    @Override public boolean jev$canChiefFarm(net.minecraft.util.math.BlockPos crop,
            net.minecraft.util.math.BlockPos store) {
        return jev$villageController != null && jev$villageController.canChiefFarm(crop, store);
    }

    @Override public boolean jev$assignChiefFarm(java.util.UUID chiefId,
            net.minecraft.util.math.BlockPos crop, net.minecraft.util.math.BlockPos store, String provider) {
        return jev$villageController != null && jev$villageController.assignChiefFarm(chiefId, crop, store, provider);
    }
    @Override public boolean jev$canCityFarm(java.util.UUID cityId, java.util.UUID leader,
                                           net.minecraft.util.math.BlockPos crop, net.minecraft.util.math.BlockPos store) {
        return jev$villageController!=null&&jev$villageController.canCityFarm(cityId,leader,crop,store);
    }
    @Override public boolean jev$assignCityFarm(java.util.UUID cityId, java.util.UUID leader,
                                              net.minecraft.util.math.BlockPos crop, net.minecraft.util.math.BlockPos store,
                                              String provider) {
        return jev$villageController!=null&&jev$villageController.assignCityFarm(cityId,leader,crop,store,provider);
    }

    @Override public boolean jev$canLaborFarm(java.util.UUID cityId, java.util.UUID leader,
                                             net.minecraft.util.math.BlockPos crop, net.minecraft.util.math.BlockPos store) {
        return jev$villageController != null && jev$villageController.canLaborFarm(cityId, leader, crop, store);
    }
    @Override public boolean jev$canEnterpriseWork(java.util.UUID cityId, net.minecraft.util.math.BlockPos workstation,
                                                  net.minecraft.util.math.BlockPos store, net.minecraft.util.math.BlockPos crop) {
        return jev$villageController != null && jev$villageController.canEnterpriseWork(cityId,workstation,store,crop);
    }
    @Override public boolean jev$assignEnterpriseWork(java.util.UUID jobId) {
        return jev$villageController != null && jev$villageController.assignEnterpriseWork(jobId);
    }
    @Override public String jev$enterpriseWorkReadiness(java.util.UUID cityId, net.minecraft.util.math.BlockPos workstation,
                                                       net.minecraft.util.math.BlockPos store, net.minecraft.util.math.BlockPos crop) {
        return jev$villageController == null ? "controller-unavailable"
                : jev$villageController.enterpriseWorkReadiness(cityId,workstation,store,crop);
    }
    @Override public boolean jev$canEnterprisePurchase(java.util.UUID enterpriseId,java.util.UUID operator,long version,
                                                      net.minecraft.util.math.BlockPos barrel) {
        return jev$villageController != null && jev$villageController.canEnterprisePurchase(enterpriseId,operator,version,barrel);
    }
    @Override public boolean jev$assignEnterprisePurchase(java.util.UUID token,java.util.UUID enterpriseId,
                                                          java.util.UUID operator,long version,net.minecraft.util.math.BlockPos barrel) {
        return jev$villageController != null && jev$villageController.assignEnterprisePurchase(token,enterpriseId,operator,version,barrel);
    }
    @Override public boolean jev$canLaborFarm(java.util.UUID cityId,java.util.UUID leader,net.minecraft.util.math.BlockPos crop,
            net.minecraft.util.math.BlockPos store,dev.zyzy.jev.village.LaborSnapshot.SeedSource seedSource){
        return jev$villageController!=null&&jev$villageController.canLaborFarm(cityId,leader,crop,store,seedSource);
    }
    @Override public boolean jev$canLaborCommute(java.util.UUID cityId,java.util.UUID leader,net.minecraft.util.math.BlockPos crop,
            net.minecraft.util.math.BlockPos store,dev.zyzy.jev.village.LaborSnapshot.SeedSource source){
        return jev$villageController!=null&&jev$villageController.canLaborCommute(cityId,leader,crop,store,source);
    }
    @Override public boolean jev$canNoticeLaborCommute(java.util.UUID cityId,java.util.UUID leader,net.minecraft.util.math.BlockPos crop,
            net.minecraft.util.math.BlockPos store,dev.zyzy.jev.village.LaborSnapshot.SeedSource source){
        return jev$villageController!=null&&jev$villageController.canNoticeLaborCommute(cityId,leader,crop,store,source);
    }
    @Override public boolean jev$assignLaborFarm(java.util.UUID contractId, java.util.UUID cityId, java.util.UUID leader,
                                                net.minecraft.util.math.BlockPos crop, net.minecraft.util.math.BlockPos store) {
        return jev$villageController != null && jev$villageController.assignLaborFarm(contractId, cityId, leader, crop, store);
    }
    @Override public boolean jev$assignLaborStore(java.util.UUID contractId, java.util.UUID cityId, java.util.UUID leader,
                                                 net.minecraft.util.math.BlockPos store, int exactLimit) {
        return jev$villageController != null && jev$villageController.assignLaborStore(contractId, cityId, leader, store, exactLimit);
    }

    @Override public boolean jev$canChiefBuild(net.minecraft.util.math.BlockPos anchor,
            net.minecraft.util.math.BlockPos store) {
        return jev$villageController != null && jev$villageController.canChiefBuild(anchor, store);
    }
    @Override public boolean jev$canGrantApproach(java.util.UUID cityId,java.util.UUID chiefId,net.minecraft.util.math.BlockPos barrel){
        return jev$villageController!=null&&jev$villageController.canGrantApproach(cityId,chiefId,barrel);
    }
    @Override public String jev$grantApproachBlocker(java.util.UUID cityId,java.util.UUID chiefId,net.minecraft.util.math.BlockPos barrel){
        return jev$villageController==null?"controller-unavailable":jev$villageController.grantApproachBlocker(cityId,chiefId,barrel);
    }
    @Override public boolean jev$assignGrantApproach(java.util.UUID token,java.util.UUID cityId,java.util.UUID chiefId,net.minecraft.util.math.BlockPos barrel){
        return jev$villageController!=null&&jev$villageController.assignGrantApproach(token,cityId,chiefId,barrel);
    }
    @Override public boolean jev$canPurchaseApproach(java.util.UUID cityId, java.util.UUID chiefId,
                                                    net.minecraft.util.math.BlockPos barrel) {
        return jev$villageController != null && jev$villageController.canPurchaseApproach(cityId, chiefId, barrel);
    }
    @Override public boolean jev$assignPurchaseApproach(java.util.UUID token, java.util.UUID cityId, java.util.UUID chiefId,
                                                       net.minecraft.util.math.BlockPos barrel) {
        return jev$villageController != null && jev$villageController.assignPurchaseApproach(token, cityId, chiefId, barrel);
    }
    @Override public void jev$cancelPurchaseApproach(java.util.UUID token) {
        if (jev$villageController != null) jev$villageController.cancelPurchaseApproach(token);
    }
    @Override public boolean jev$ownsPurchaseNavigation() {
        return jev$villageController != null && jev$villageController.ownsPurchaseNavigation();
    }
    @Override public boolean jev$holdPurchaseTasks(boolean starting) {
        return jev$villageController != null && jev$villageController.holdPurchaseTasks(starting);
    }
    @Override public boolean jev$holdPurchaseWalk() {
        return jev$villageController!=null && jev$villageController.holdPurchaseWalk();
    }

    @Override public String jev$chiefBuildResult() {
        return jev$villageController == null ? "uninitialized" : jev$villageController.chiefBuildResult();
    }

    @Override public boolean jev$assignChiefBuild(java.util.UUID chiefId,
            net.minecraft.util.math.BlockPos anchor, net.minecraft.util.math.BlockPos store, String provider) {
        return jev$villageController != null && jev$villageController.assignChiefBuild(chiefId, anchor, store, provider);
    }
}
