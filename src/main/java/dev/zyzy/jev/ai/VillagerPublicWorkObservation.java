package dev.zyzy.jev.ai;

import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import dev.zyzy.jev.city.CityRegistryState.CropType;

/** One concrete voluntary public work offer. Identity and timing stay on the server. */
public record VillagerPublicWorkObservation(UUID entityId, long tick, float health, float maxHealth,
                                            Action proposedAction, double siteDistance, int personalCarrots,
                                            int plantingReserve, boolean pendingMeal, int offeredUnits,
                                            Set<Action> allowedActions, String foodItem,
                                            int personalFoodPortions, int transferableUnits,
                                            CropWork cropWork, VillagerChiefFoodContext heardChiefRequest, dev.zyzy.jev.city.ResidentFoodPlanState.View foodPlan, dev.zyzy.jev.city.ResidentHungerObservation hunger) implements VillagerSnapshot {
    public VillagerPublicWorkObservation(UUID entityId, long tick, float health, float maxHealth,
                                            Action proposedAction, double siteDistance, int personalCarrots,
                                            int plantingReserve, boolean pendingMeal, int offeredUnits,
                                            Set<Action> allowedActions, String foodItem,
                                            int personalFoodPortions, int transferableUnits,
                                            CropWork cropWork, VillagerChiefFoodContext heardChiefRequest, dev.zyzy.jev.city.ResidentFoodPlanState.View foodPlan) {
        this(entityId,tick,health,maxHealth,proposedAction,siteDistance,personalCarrots,plantingReserve,pendingMeal,offeredUnits,allowedActions,foodItem,personalFoodPortions,transferableUnits,cropWork,heardChiefRequest,foodPlan,null);
    }

    public VillagerPublicWorkObservation(UUID entityId, long tick, float health, float maxHealth,
                                         Action proposedAction, double siteDistance, int personalCarrots,
                                         int plantingReserve, boolean pendingMeal, int offeredUnits,
                                         Set<Action> allowedActions, String foodItem,
                                         int personalFoodPortions, int transferableUnits, CropWork cropWork,
                                         VillagerChiefFoodContext heardChiefRequest) {
        this(entityId,tick,health,maxHealth,proposedAction,siteDistance,personalCarrots,plantingReserve,pendingMeal,
                offeredUnits,allowedActions,foodItem,personalFoodPortions,transferableUnits,cropWork,heardChiefRequest,null);
    }
    public VillagerPublicWorkObservation withFoodPlan(dev.zyzy.jev.city.ResidentFoodPlanState.View plan) {
        return new VillagerPublicWorkObservation(entityId,tick,health,maxHealth,proposedAction,siteDistance,
                personalCarrots,plantingReserve,pendingMeal,offeredUnits,allowedActions,foodItem,
                personalFoodPortions,transferableUnits,cropWork,heardChiefRequest,plan).withHunger(hunger);
    }
    public VillagerPublicWorkObservation(UUID entityId, long tick, float health, float maxHealth,
                                         Action proposedAction, double siteDistance, int personalCarrots,
                                         int plantingReserve, boolean pendingMeal, int offeredUnits,
                                         Set<Action> allowedActions, String foodItem,
                                         int personalFoodPortions, int transferableUnits, CropWork cropWork) {
        this(entityId, tick, health, maxHealth, proposedAction, siteDistance, personalCarrots, plantingReserve,
                pendingMeal, offeredUnits, allowedActions, foodItem, personalFoodPortions, transferableUnits, cropWork, null);
    }
    public VillagerPublicWorkObservation withHeardChiefRequest(VillagerChiefFoodContext context) {
        return new VillagerPublicWorkObservation(entityId, tick, health, maxHealth, proposedAction, siteDistance,
                personalCarrots, plantingReserve, pendingMeal, offeredUnits, allowedActions, foodItem,
                personalFoodPortions, transferableUnits, cropWork, context, foodPlan).withHunger(hunger);
    }
    /** Raw carried counts may include protected cargo; they confer no ownership or transfer permission. */
    public record CropWork(CropType crop, int carriedProduceItems, int carriedPlantingItems) {
        public CropWork {
            Objects.requireNonNull(crop);
            if (carriedProduceItems < 0 || carriedProduceItems > 512
                    || carriedPlantingItems < 0 || carriedPlantingItems > 512
                    || (crop == CropType.CARROT || crop == CropType.POTATO)
                        && carriedProduceItems != carriedPlantingItems
                    || (crop == CropType.BEETROOT || crop == CropType.WHEAT)
                        && (long)carriedProduceItems + carriedPlantingItems > 512)
                throw new IllegalArgumentException("Invalid carried crop counts");
        }
        public String produceItem() { return crop.produceItem(); }
        public String plantingItem() { return crop.plantingItem(); }
    }
    public static VillagerPublicWorkObservation harvest(UUID entityId, long tick, float health, float maxHealth,
                                                        double siteDistance, int carriedCarrots, boolean pendingMeal,
                                                        int personalFoodPortions, CropWork cropWork) {
        return new VillagerPublicWorkObservation(entityId, tick, health, maxHealth, Action.FARM, siteDistance,
                carriedCarrots, 0, pendingMeal, 0, Set.of(Action.IDLE, Action.FARM), null,
                personalFoodPortions, 0, Objects.requireNonNull(cropWork));
    }
    public VillagerPublicWorkObservation(UUID entityId, long tick, float health, float maxHealth,
                                         Action proposedAction, double siteDistance, int personalCarrots,
                                         int plantingReserve, boolean pendingMeal, int offeredUnits,
                                         Set<Action> allowedActions, String foodItem,
                                         int personalFoodPortions, int transferableUnits) {
        this(entityId, tick, health, maxHealth, proposedAction, siteDistance, personalCarrots, plantingReserve,
                pendingMeal, offeredUnits, allowedActions, foodItem, personalFoodPortions, transferableUnits, null);
    }
    public VillagerPublicWorkObservation(UUID entityId, long tick, float health, float maxHealth,
                                         Action proposedAction, double siteDistance, int personalCarrots,
                                         int plantingReserve, boolean pendingMeal, int offeredUnits,
                                         Set<Action> allowedActions) {
        this(entityId, tick, health, maxHealth, proposedAction, siteDistance, personalCarrots,
                plantingReserve, pendingMeal, offeredUnits, allowedActions, "minecraft:carrot",
                Math.max(0, personalCarrots - plantingReserve), proposedAction == Action.FARM ? 0
                        : Math.min(64, Math.max(0, personalCarrots - plantingReserve - (pendingMeal ? 1 : 0))));
    }
    public VillagerPublicWorkObservation {
        Objects.requireNonNull(entityId);
        Objects.requireNonNull(proposedAction);
        allowedActions = Set.copyOf(allowedActions);
        if (tick < 0 || !Float.isFinite(health) || !Float.isFinite(maxHealth) || maxHealth <= 0
                || health <= 0 || health > maxHealth || !Double.isFinite(siteDistance) || siteDistance < 0
                || personalCarrots < 0 || personalCarrots > 512 || plantingReserve < 0 || plantingReserve > 1
                || cropWork == null && (foodItem == null || !foodItem.matches("minecraft:(carrot|potato|beetroot|bread)"))
                || personalFoodPortions < 0 || personalFoodPortions > 512
                || transferableUnits < 0 || transferableUnits > 64
                || !allowedActions.equals(Set.of(Action.IDLE, proposedAction))
                || proposedAction != Action.FARM && proposedAction != Action.STORE
                || proposedAction == Action.FARM && cropWork == null && (offeredUnits != 0 || plantingReserve != 1 || personalCarrots < 1
                    || !foodItem.equals("minecraft:carrot") || transferableUnits != 0)
                || cropWork != null && (proposedAction != Action.FARM || offeredUnits != 0 || transferableUnits != 0
                    || plantingReserve != 0 || foodItem != null
                    || cropWork.crop() == CropType.CARROT && cropWork.carriedProduceItems() != personalCarrots)
                || proposedAction == Action.STORE && (offeredUnits < 1 || offeredUnits > 16
                    || offeredUnits > transferableUnits || transferableUnits > personalFoodPortions - (pendingMeal ? 1 : 0)
                    || (foodItem.equals("minecraft:bread") || foodItem.equals("minecraft:beetroot")) && plantingReserve != 0))
            throw new IllegalArgumentException("Invalid bounded voluntary public work observation");
    }
    @Override public Action currentAction() { return Action.IDLE; }

    public VillagerPublicWorkObservation withHunger(dev.zyzy.jev.city.ResidentHungerObservation value) {
        return new VillagerPublicWorkObservation(entityId,tick,health,maxHealth,proposedAction,siteDistance,personalCarrots,plantingReserve,pendingMeal,offeredUnits,allowedActions,foodItem,personalFoodPortions,transferableUnits,cropWork,heardChiefRequest,foodPlan,value);
    }
}
