package dev.zyzy.jev.ai;

import dev.zyzy.jev.city.CityRegistryState;

/** A past anonymous chief report, never an inventory observation or an execution permission. */
public record VillagerChiefFoodContext(long capturedTick, boolean complete, int pendingMeals,
                                       int publicFoodPortions, int unknownResidents, int unknownPublicStores,
                                       int reportedResidents, long oldestReportAgeTicks) {
    public VillagerChiefFoodContext {
        if (capturedTick < 0 || pendingMeals < 0 || pendingMeals > CityRegistryState.MAX_RESIDENTS
                || publicFoodPortions < 0 || publicFoodPortions > CityRegistryState.MAX_BARRELS * 27 * 64
                || unknownResidents < 0 || unknownResidents > CityRegistryState.MAX_RESIDENTS
                || unknownPublicStores < 0 || unknownPublicStores > CityRegistryState.MAX_BARRELS
                || complete && (unknownResidents != 0 || unknownPublicStores != 0)
                || reportedResidents < 0 || reportedResidents > 128
                || oldestReportAgeTicks < 0 || oldestReportAgeTicks >= 1200
                || reportedResidents == 0 && oldestReportAgeTicks != 0)
            throw new IllegalArgumentException("Invalid heard chief food context");
    }
}
