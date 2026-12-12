package dev.zyzy.jev.debug;

public interface VillagerDebugAccess {
    default void jev$releaseWaterNavigation() { }
    default dev.zyzy.jev.city.OwnedRouteRecalculation.Permit jev$nativeRouteRecalculation(){return null;}
    default boolean jev$publicContactBusy(){return false;}
    default boolean jev$publicContactActive(){return false;}
    default boolean jev$holdPublicContactNavigation(){return false;}
    default void jev$runOwnedRouteDoors() { }
    default boolean jev$holdWoodNavigation(){return false;}
    default boolean jev$woodToolContextAvailable(){return false;}
    default boolean jev$canConsiderEnterprise(){return false;}
    default boolean jev$woodToolExecutorAvailable(){return false;}
    default java.util.Map<String,Object> jev$woodToolFacts(){return java.util.Map.of();}
    default boolean jev$personalFoodChoiceBusy(){return false;}
    /** Operator only. Null means no pending personal choice. */
    default String jev$personalFoodChoiceBlocker(){return jev$personalFoodChoiceBusy()?"choice-busy":null;}
    default String jev$foodPlanGoal() { return "UNPLANNED"; }
    default long jev$foodPlanRevision() { return 0; }
    dev.zyzy.jev.city.CityBreadBaking.Candidate jev$cityBakeCandidate(java.util.UUID cityId,java.util.UUID leader);
    boolean jev$proposeCityBake(java.util.UUID cityId,java.util.UUID leader,
                              dev.zyzy.jev.city.CityBreadBaking.Candidate candidate,String source);
    java.util.List<dev.zyzy.jev.city.CityChiefSurvey.Target> jev$chiefSurveyCandidates(java.util.UUID cityId);
    default dev.zyzy.jev.city.CityChiefSurvey.Capture jev$chiefSurveyCapture(java.util.UUID cityId){return null;}
    default boolean jev$commitChiefSurveyCapture(dev.zyzy.jev.city.CityChiefSurvey.Capture capture,boolean noCandidate){return false;}
    boolean jev$assignChiefSurvey(java.util.UUID cityId, dev.zyzy.jev.city.CityChiefSurvey.Target target);
    boolean jev$assignChiefSurvey(java.util.UUID cityId,dev.zyzy.jev.city.CityChiefSurvey.Target target,java.util.UUID token);
    dev.zyzy.jev.city.CityChiefSurvey.Completion jev$chiefSurveyCompletion(java.util.UUID token);
    boolean jev$chiefSurveyMoved(java.util.UUID token);
    void jev$cancelChiefSurvey(java.util.UUID token,String reason);
    boolean jev$chiefSurveyActive();
    boolean jev$holdChiefSurveyNavigation();
    void jev$cancelChiefSurvey();
    boolean jev$canEnterpriseWork(java.util.UUID cityId, net.minecraft.util.math.BlockPos workstation,
                                 net.minecraft.util.math.BlockPos store, net.minecraft.util.math.BlockPos crop);
    String jev$enterpriseWorkReadiness(java.util.UUID cityId, net.minecraft.util.math.BlockPos workstation,
                                      net.minecraft.util.math.BlockPos store, net.minecraft.util.math.BlockPos crop);
    boolean jev$assignEnterpriseWork(java.util.UUID jobId);
    boolean jev$canEnterprisePurchase(java.util.UUID enterpriseId, java.util.UUID operator, long version,
                                     net.minecraft.util.math.BlockPos barrel);
    boolean jev$assignEnterprisePurchase(java.util.UUID token, java.util.UUID enterpriseId, java.util.UUID operator,
                                        long version, net.minecraft.util.math.BlockPos barrel);
    VillagerActivitySnapshot jev$activitySnapshot();
    String jev$villageDebug();
    void jev$stopVillage();
    boolean jev$canChiefWork();
    boolean jev$canChiefTrade(net.minecraft.entity.player.PlayerEntity player);
    boolean jev$prepareChiefTrade(net.minecraft.entity.player.PlayerEntity player);
    boolean jev$assignChiefWork(java.util.UUID chiefId, String provider);
    int jev$chiefStoreSlot(net.minecraft.util.math.BlockPos barrel);
    boolean jev$assignChiefStore(java.util.UUID chiefId, net.minecraft.util.math.BlockPos barrel, String provider);
    int jev$cityStoreSlot(java.util.UUID cityId, java.util.UUID leader, net.minecraft.util.math.BlockPos barrel);
    boolean jev$proposeCityStore(java.util.UUID cityId, java.util.UUID leader, net.minecraft.util.math.BlockPos barrel, String source);
    boolean jev$proposeCityFarm(java.util.UUID cityId, java.util.UUID leader, net.minecraft.util.math.BlockPos crop, net.minecraft.util.math.BlockPos store, String source);
    default boolean jev$proposeCityBake(java.util.UUID cityId,java.util.UUID leader,
                                       dev.zyzy.jev.city.CityBreadBaking.Candidate candidate,String source,
                                       dev.zyzy.jev.ai.VillagerChiefFoodContext heard) {
        return jev$proposeCityBake(cityId,leader,candidate,source);
    }
    default boolean jev$proposeCityStore(java.util.UUID cityId,java.util.UUID leader,
                                        net.minecraft.util.math.BlockPos barrel,String source,
                                        dev.zyzy.jev.ai.VillagerChiefFoodContext heard) {
        return jev$proposeCityStore(cityId,leader,barrel,source);
    }
    default boolean jev$proposeCityFarm(java.util.UUID cityId,java.util.UUID leader,
                                       net.minecraft.util.math.BlockPos crop,net.minecraft.util.math.BlockPos store,String source,
                                       dev.zyzy.jev.ai.VillagerChiefFoodContext heard) {
        return jev$proposeCityFarm(cityId,leader,crop,store,source);
    }
    default String jev$publicWorkLastFailure() { return "unknown"; }
    boolean jev$assignCityStore(java.util.UUID cityId, java.util.UUID leader,
                              net.minecraft.util.math.BlockPos barrel, String provider);
    boolean jev$canChiefFarm(net.minecraft.util.math.BlockPos crop, net.minecraft.util.math.BlockPos store);
    boolean jev$assignChiefFarm(java.util.UUID chiefId, net.minecraft.util.math.BlockPos crop,
                               net.minecraft.util.math.BlockPos store, String provider);
    boolean jev$canCityFarm(java.util.UUID cityId, java.util.UUID leader,
                           net.minecraft.util.math.BlockPos crop, net.minecraft.util.math.BlockPos store);
    boolean jev$assignCityFarm(java.util.UUID cityId, java.util.UUID leader,
                              net.minecraft.util.math.BlockPos crop, net.minecraft.util.math.BlockPos store, String provider);
    boolean jev$canLaborFarm(java.util.UUID cityId, java.util.UUID leader,
                            net.minecraft.util.math.BlockPos crop, net.minecraft.util.math.BlockPos store);
    boolean jev$canLaborFarm(java.util.UUID cityId,java.util.UUID leader,net.minecraft.util.math.BlockPos crop,
                             net.minecraft.util.math.BlockPos store,dev.zyzy.jev.village.LaborSnapshot.SeedSource seedSource);
    boolean jev$canLaborCommute(java.util.UUID cityId,java.util.UUID leader,net.minecraft.util.math.BlockPos crop,
                              net.minecraft.util.math.BlockPos store,dev.zyzy.jev.village.LaborSnapshot.SeedSource source);
    default boolean jev$canNoticeLaborCommute(java.util.UUID cityId,java.util.UUID leader,net.minecraft.util.math.BlockPos crop,
                              net.minecraft.util.math.BlockPos store,dev.zyzy.jev.village.LaborSnapshot.SeedSource source){return false;}
    boolean jev$assignLaborFarm(java.util.UUID contractId, java.util.UUID cityId, java.util.UUID leader,
                               net.minecraft.util.math.BlockPos crop, net.minecraft.util.math.BlockPos store);
    boolean jev$assignLaborStore(java.util.UUID contractId, java.util.UUID cityId, java.util.UUID leader,
                                net.minecraft.util.math.BlockPos store, int exactLimit);
    default boolean jev$canGrantApproach(java.util.UUID cityId,java.util.UUID chiefId,net.minecraft.util.math.BlockPos barrel){return false;}
    /** Operator only. Null means eligible at this instant, never consent or a route. */
    default String jev$grantApproachBlocker(java.util.UUID cityId,java.util.UUID chiefId,net.minecraft.util.math.BlockPos barrel){
        return jev$canGrantApproach(cityId,chiefId,barrel)?null:"controller-unavailable";
    }
    default boolean jev$assignGrantApproach(java.util.UUID token,java.util.UUID cityId,java.util.UUID chiefId,net.minecraft.util.math.BlockPos barrel){return false;}
    boolean jev$canPurchaseApproach(java.util.UUID cityId, java.util.UUID chiefId, net.minecraft.util.math.BlockPos barrel);
    boolean jev$assignPurchaseApproach(java.util.UUID token, java.util.UUID cityId, java.util.UUID chiefId,
                                      net.minecraft.util.math.BlockPos barrel);
    void jev$cancelPurchaseApproach(java.util.UUID token);
    boolean jev$ownsPurchaseNavigation();
    boolean jev$holdPurchaseTasks(boolean starting);
    boolean jev$holdPurchaseWalk();
    boolean jev$canChiefBuild(net.minecraft.util.math.BlockPos anchor, net.minecraft.util.math.BlockPos store);
    String jev$chiefBuildResult();
    boolean jev$assignChiefBuild(java.util.UUID chiefId, net.minecraft.util.math.BlockPos anchor,
                                net.minecraft.util.math.BlockPos store, String provider);
}
