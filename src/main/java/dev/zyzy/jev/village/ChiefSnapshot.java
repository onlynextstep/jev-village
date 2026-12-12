package dev.zyzy.jev.village;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import dev.zyzy.jev.city.CityFoodDemand;
import dev.zyzy.jev.city.CityRegistryState.CropType;

/** Anonymous, bounded input for a village-level decision. No entity or world references. */
public record ChiefSnapshot(long tick, List<Worker> workers, List<StoreWorker> storageWorkers,
                            List<FarmWorker> farmWorkers, List<BuildWorker> buildWorkers,
                            List<TradeWorker> tradeWorkers, CityFoodDemand foodDemand,
                            int unknownStores, List<SurveySite> surveySites, List<BakeWorker> bakingWorkers,
                            List<dev.zyzy.jev.city.CityFoodWorkFeedback.Entry> recentFoodWork,
                            List<FoodParticipant> foodParticipants, SurveyWindow surveyWindow) {
    public ChiefSnapshot(long tick,List<Worker> workers,List<StoreWorker> storageWorkers,List<FarmWorker> farmWorkers,
                         List<BuildWorker> buildWorkers,List<TradeWorker> tradeWorkers,CityFoodDemand foodDemand,
                         int unknownStores,List<SurveySite> surveySites,List<BakeWorker> bakingWorkers,
                         List<dev.zyzy.jev.city.CityFoodWorkFeedback.Entry> recentFoodWork,List<FoodParticipant> foodParticipants){
        this(tick,workers,storageWorkers,farmWorkers,buildWorkers,tradeWorkers,foodDemand,unknownStores,surveySites,bakingWorkers,recentFoodWork,foodParticipants,null);
    }
    public ChiefSnapshot(long tick, List<Worker> workers, List<StoreWorker> storageWorkers,
                         List<FarmWorker> farmWorkers, List<BuildWorker> buildWorkers,
                         List<TradeWorker> tradeWorkers, CityFoodDemand foodDemand,
                         int unknownStores, List<SurveySite> surveySites, List<BakeWorker> bakingWorkers,
                         List<dev.zyzy.jev.city.CityFoodWorkFeedback.Entry> recentFoodWork) {
        this(tick,workers,storageWorkers,farmWorkers,buildWorkers,tradeWorkers,foodDemand,
                unknownStores,surveySites,bakingWorkers,recentFoodWork,List.of());
    }
    public ChiefSnapshot(long tick, List<Worker> workers, List<StoreWorker> storageWorkers,
                         List<FarmWorker> farmWorkers, List<BuildWorker> buildWorkers,
                         List<TradeWorker> tradeWorkers, CityFoodDemand foodDemand,
                         int unknownStores, List<SurveySite> surveySites, List<BakeWorker> bakingWorkers) {
        this(tick,workers,storageWorkers,farmWorkers,buildWorkers,tradeWorkers,foodDemand,
                unknownStores,surveySites,bakingWorkers,List.of());
    }
    public ChiefSnapshot(long tick, List<Worker> workers, List<StoreWorker> storageWorkers,
                         List<FarmWorker> farmWorkers, List<BuildWorker> buildWorkers,
                         List<TradeWorker> tradeWorkers, CityFoodDemand foodDemand,
                         int unknownStores, List<SurveySite> surveySites) {
        this(tick, workers, storageWorkers, farmWorkers, buildWorkers, tradeWorkers, foodDemand, unknownStores, surveySites, List.of());
    }
    public ChiefSnapshot(long tick, List<Worker> workers, List<StoreWorker> storageWorkers,
                         List<FarmWorker> farmWorkers, List<BuildWorker> buildWorkers,
                         List<TradeWorker> tradeWorkers, CityFoodDemand foodDemand) {
        this(tick, workers, storageWorkers, farmWorkers, buildWorkers, tradeWorkers, foodDemand, 0, List.of());
    }
    public ChiefSnapshot(long tick, List<Worker> workers, List<StoreWorker> storageWorkers,
                         List<FarmWorker> farmWorkers, List<BuildWorker> buildWorkers,
                         List<TradeWorker> tradeWorkers) {
        this(tick, workers, storageWorkers, farmWorkers, buildWorkers, tradeWorkers, null);
    }
    public ChiefSnapshot(long tick, List<Worker> workers) { this(tick, workers, List.of(), List.of(), List.of(), List.of()); }
    public ChiefSnapshot(long tick, List<Worker> workers, List<StoreWorker> storageWorkers) {
        this(tick, workers, storageWorkers, List.of(), List.of(), List.of());
    }
    public ChiefSnapshot(long tick, List<Worker> workers, List<StoreWorker> storageWorkers,
                         List<FarmWorker> farmWorkers) {
        this(tick, workers, storageWorkers, farmWorkers, List.of(), List.of());
    }
    public ChiefSnapshot(long tick, List<Worker> workers, List<StoreWorker> storageWorkers,
                         List<FarmWorker> farmWorkers, List<BuildWorker> buildWorkers) {
        this(tick, workers, storageWorkers, farmWorkers, buildWorkers, List.of());
    }

    public ChiefSnapshot {
        workers = List.copyOf(workers);
        storageWorkers = List.copyOf(storageWorkers);
        farmWorkers = List.copyOf(farmWorkers);
        buildWorkers = List.copyOf(buildWorkers);
        tradeWorkers = List.copyOf(tradeWorkers);
        surveySites = List.copyOf(surveySites);
        bakingWorkers = List.copyOf(bakingWorkers);
        recentFoodWork = List.copyOf(recentFoodWork);
        foodParticipants = List.copyOf(foodParticipants);
        if(foodParticipants.size()>24||foodDemand==null&&!foodParticipants.isEmpty())
            throw new IllegalArgumentException("public-food-participants");
        if(recentFoodWork.size()>8||recentFoodWork.stream().anyMatch(entry->entry.tick()>tick)
                ||foodDemand==null&&!recentFoodWork.isEmpty())
            throw new IllegalArgumentException("public-food-feedback");
        if (unknownStores < 0 || unknownStores > 8 || surveySites.size() > 8
                || foodDemand == null && (unknownStores != 0 || !surveySites.isEmpty())
                || foodDemand != null && foodDemand.complete() && (unknownStores != 0 || !surveySites.isEmpty()))
            throw new IllegalArgumentException("survey snapshot");
        if (workers.size() > 8 || storageWorkers.size() > 8 || farmWorkers.size() > 8
                || buildWorkers.size() > 8 || tradeWorkers.size() > 8 || bakingWorkers.size() > 8
                || workers.isEmpty() && storageWorkers.isEmpty() && farmWorkers.isEmpty()
                    && buildWorkers.isEmpty() && tradeWorkers.isEmpty() && bakingWorkers.isEmpty() && foodDemand == null)
            throw new IllegalArgumentException("worker count");
        if (foodDemand != null && (!workers.isEmpty()
                || !buildWorkers.isEmpty() || !tradeWorkers.isEmpty()
                || storageWorkers.stream().anyMatch(worker -> !dev.zyzy.jev.city.CityFoodItems.FOOD_IDS.contains("minecraft:"+worker.item()))
                || farmWorkers.stream().anyMatch(worker -> worker.harvestTerms() == null && !worker.crop().equals("carrots"))))
            throw new IllegalArgumentException("city food snapshot");
        if (foodDemand == null && (!bakingWorkers.isEmpty() || farmWorkers.stream().anyMatch(worker -> worker.harvestTerms() != null)))
            throw new IllegalArgumentException("city harvest requires city snapshot");
        var aliases = new HashSet<String>();
        for (Worker worker : workers) {
            Objects.requireNonNull(worker);
            if (!aliases.add(worker.alias())) throw new IllegalArgumentException("duplicate worker");
        }
        for (StoreWorker worker : storageWorkers) {
            Objects.requireNonNull(worker);
            if (!aliases.add(worker.alias())) throw new IllegalArgumentException("duplicate worker");
        }
        for (FarmWorker worker : farmWorkers) {
            Objects.requireNonNull(worker);
            if (!aliases.add(worker.alias())) throw new IllegalArgumentException("duplicate worker");
        }
        for (BuildWorker worker : buildWorkers) {
            Objects.requireNonNull(worker);
            if (!aliases.add(worker.alias())) throw new IllegalArgumentException("duplicate worker");
        }
        for (TradeWorker worker : tradeWorkers) {
            Objects.requireNonNull(worker);
            if (!aliases.add(worker.alias())) throw new IllegalArgumentException("duplicate worker");
        }
        for (BakeWorker worker : bakingWorkers) {
            if (!aliases.add(worker.alias())) throw new IllegalArgumentException("duplicate worker");
        }
        for (SurveySite site : surveySites) {
            if (!aliases.add(site.alias())) throw new IllegalArgumentException("duplicate survey site");
        }
        var participantAliases=new HashSet<String>();
        for(var participant:foodParticipants) {
            if(!aliases.contains(participant.alias())||!participantAliases.add(participant.alias()))
                throw new IllegalArgumentException("public-food-participant-candidate");
        }
    }

    /** Volunteered public intent, not consent to the candidate's actual task. */
    public record FoodParticipant(String alias,String resident,String goal,long revision) {
        public FoodParticipant {
            if(alias==null||!alias.matches("[fsk][0-7]")||resident==null||!resident.matches("r[0-9a-f]{16}")
                    ||goal==null||!goal.matches("FEED_SELF|BUILD_RESERVE|CONTRIBUTE|REST|UNPLANNED")
                    ||revision<0||goal.equals("UNPLANNED")&&revision!=0)
                throw new IllegalArgumentException("public-food-participant");
        }
    }

    /** Rules never turn partial local opportunities into work; complete and legacy priorities are unchanged. */
    public ChiefAnswer.Action ruleAction() {
        if (foodDemand != null && !foodDemand.complete()) return ChiefAnswer.Action.WAIT;
        if (foodDemand != null) return !storageWorkers.isEmpty() ? ChiefAnswer.Action.STORE
                : !farmWorkers.isEmpty() ? ChiefAnswer.Action.FARM : ChiefAnswer.Action.WAIT;
        return !farmWorkers.isEmpty() ? ChiefAnswer.Action.FARM : !tradeWorkers.isEmpty() ? ChiefAnswer.Action.TRADE
                : !buildWorkers.isEmpty() ? ChiefAnswer.Action.BUILD : !storageWorkers.isEmpty()
                ? ChiefAnswer.Action.STORE : ChiefAnswer.Action.WORK;
    }

    public record BakeWorker(String alias, int carriedWheat, int distance) {
        public BakeWorker {
            if (alias == null || !alias.matches("k[0-7]") || carriedWheat < 3 || carriedWheat > 512
                    || distance < 0 || distance > 32)
                throw new IllegalArgumentException("bake worker snapshot");
        }
    }

    public record Worker(String alias, String profession, int distance, float healthRatio) {
        public Worker {
            if (alias == null || !alias.matches("w[0-7]") || profession == null
                    || !profession.matches("[a-z_]{1,32}") || distance < 0 || distance > 32
                    || !Float.isFinite(healthRatio) || healthRatio <= 0 || healthRatio > 1)
                throw new IllegalArgumentException("worker snapshot");
        }
    }

    public record SurveyWindow(long captureTick,int registeredPlots,int oldAnchors,int farmGroups,int oldWindow,int farmWindow,int oldCandidates,int farmCandidates){
        public SurveyWindow{if(captureTick<0||registeredPlots<0||registeredPlots>32||oldAnchors<0||oldAnchors>18||farmGroups<0||farmGroups>32
                ||oldWindow<0||oldWindow>oldAnchors||farmWindow<0||farmWindow>farmGroups||oldWindow+farmWindow>8
                ||oldCandidates<0||oldCandidates>oldWindow||farmCandidates<0||farmCandidates>farmWindow)throw new IllegalArgumentException("survey-window");}
        public java.util.Map<String,Object> publicView(){return java.util.Map.of("captureTick",captureTick,"oldCandidates",oldCandidates,"farmCandidates",farmCandidates,
                "oldOutsideWindow",oldAnchors-oldWindow,"farmsOutsideWindow",farmGroups-farmWindow,
                "meaning","Bounded register/area window; omitted sites are not absent or proven unreachable. Register geometry is not observed crop state.");}
    }
    public record SurveySite(String alias, String purpose, int distance, String previousResult, int previousMovementCount,String source,String crop,Long captureTick) {
        public SurveySite(String alias,String purpose,int distance,String previousResult,int previousMovementCount){this(alias,purpose,distance,previousResult,previousMovementCount,null,null,null);}
        public SurveySite(String alias, String purpose, int distance, String previousResult) {
            this(alias, purpose, distance, previousResult, 0);
        }
        public SurveySite {
            if (alias == null || !alias.matches("i[0-7]") || purpose == null
                    || !purpose.matches("public_farm|public_farm_store_geometry|public_store|public_square|public_point|(?:near_)?(?:north|east|south|west)")
                    || distance < 0 || distance > 48 || previousResult == null
                    || !previousResult.matches("unvisited|arrived|replaced|timeout|unavailable|food-priority|stopped")
                    || previousMovementCount < 0 || previousMovementCount > 1
                    || previousResult.equals("unvisited") && previousMovementCount != 0)
                throw new IllegalArgumentException("survey site");
            if((purpose.equals("public_farm")||purpose.equals("public_farm_store_geometry"))? !"public-asset-register-current-read".equals(source)||crop==null||!crop.matches("carrots|potatoes|wheat|beetroots")||captureTick==null||captureTick<0
                    :source!=null||crop!=null||captureTick!=null)throw new IllegalArgumentException("survey-register-source");
        }
    }

    public record StoreWorker(String alias, String item, int count, int distance) {
        public StoreWorker {
            if (alias == null || !alias.matches("s[0-7]") || item == null
                    || !item.matches("[a-z_]{1,32}") || count < 1 || count > 99
                    || distance < 0 || distance > 32)
                throw new IllegalArgumentException("store worker snapshot");
        }
    }

    public record HarvestTerms(CropType crop) {
        public HarvestTerms { Objects.requireNonNull(crop); }
        public String cropName() { return crop.cropName(); }
        public String produceItem() { return crop.produceItem(); }
        public String plantingItem() { return crop.plantingItem(); }
    }
    public record FarmWorker(String alias, String crop, int distance, HarvestTerms harvestTerms) {
        public FarmWorker(String alias, String crop, int distance) { this(alias, crop, distance, null); }
        public static FarmWorker cityHarvest(String alias, CropType crop, int distance) {
            var terms = new HarvestTerms(crop);
            return new FarmWorker(alias, terms.cropName(), distance, terms);
        }
        public FarmWorker {
            if (alias == null || !alias.matches("f[0-7]") || crop == null
                    || !crop.matches("[a-z_]{1,32}") || distance < 0 || distance > 32
                    || harvestTerms != null && !crop.equals(harvestTerms.cropName()))
                throw new IllegalArgumentException("farm worker snapshot");
        }
    }

    public record BuildWorker(String alias, String blueprint, int remaining, int distance) {
        public BuildWorker {
            if (alias == null || !alias.matches("b[0-7]") || blueprint == null
                    || !blueprint.matches("[a-z_0-9]{1,32}") || remaining < 1 || remaining > 3
                    || distance < 0 || distance > 32)
                throw new IllegalArgumentException("build worker snapshot");
        }
    }

    public record TradeWorker(String alias, String buyItem, int buyCount, String secondBuyItem,
                              int secondBuyCount, String sellItem, int sellCount, int stock,
                              int secondStock, int distance) {
        public TradeWorker(String alias, String buyItem, int buyCount, String sellItem,
                           int sellCount, int stock, int distance) {
            this(alias, buyItem, buyCount, "", 0, sellItem, sellCount, stock, 0, distance);
        }
        public TradeWorker {
            if (alias == null || !alias.matches("t[0-7]") || buyItem == null
                    || !buyItem.matches("[a-z_0-9]{1,64}") || sellItem == null
                    || !sellItem.matches("[a-z_0-9]{1,64}") || buyCount < 1 || buyCount > 64
                    || secondBuyItem == null || !secondBuyItem.matches("[a-z_0-9]{0,64}")
                    || secondBuyCount < 0 || secondBuyCount > 64
                    || (secondBuyItem.isEmpty() != (secondBuyCount == 0))
                    || sellCount < 1 || sellCount > 64 || stock < buyCount || stock > 1728
                    || secondStock < secondBuyCount || secondStock > 1728
                    || distance < 0 || distance > 32)
                throw new IllegalArgumentException("trade worker snapshot");
        }
    }
}
