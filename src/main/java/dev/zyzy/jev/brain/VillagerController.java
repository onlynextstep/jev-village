package dev.zyzy.jev.brain;

import dev.zyzy.jev.village.LaborSnapshot.SeedSource;
import dev.zyzy.jev.debug.LaborCandidateTrace;
import dev.zyzy.jev.debug.VillagerActivitySnapshot;
import static dev.zyzy.jev.debug.LaborCandidateTrace.*;

import dev.zyzy.jev.ai.Action;
import dev.zyzy.jev.ai.VillagerObservation;
import dev.zyzy.jev.ai.VillagerRoutineObservation;
import dev.zyzy.jev.ai.VillagerSnapshot;
import dev.zyzy.jev.ai.VillagerChildPickupObservation;
import dev.zyzy.jev.ai.VillagerChildApproachObservation;
import dev.zyzy.jev.city.CityFoodChildChoice;
import dev.zyzy.jev.city.CityFoodChildApproach;
import dev.zyzy.jev.network.JevAnswer;
import dev.zyzy.jev.network.JevChoiceWait;
import dev.zyzy.jev.network.JevServerService;
import dev.zyzy.jev.village.VillageChiefService;
import dev.zyzy.jev.village.VillageStoreState;
import dev.zyzy.jev.village.VillageStoreTransfer;
import dev.zyzy.jev.village.VillageFarmState;
import dev.zyzy.jev.village.VillageFarmHarvest;
import dev.zyzy.jev.village.VillageBuildState;
import dev.zyzy.jev.village.VillageBuildPlan;
import dev.zyzy.jev.city.CityFoodScope;
import dev.zyzy.jev.city.CityFoodAudit;
import dev.zyzy.jev.city.LoadedBlockView;
import dev.zyzy.jev.city.CityFoodObservation;
import dev.zyzy.jev.city.CityFoodItems;
import dev.zyzy.jev.city.CityBreadBaking;
import dev.zyzy.jev.ai.VillagerBreadObservation;
import dev.zyzy.jev.city.CityRegistryState;
import dev.zyzy.jev.city.ResidentFoodAccess;
import dev.zyzy.jev.city.NativeWaterSurvival;
import dev.zyzy.jev.city.OwnedRouteInstallation;
import dev.zyzy.jev.city.PublicLaborRoutineHandoff;
import dev.zyzy.jev.city.economy.EmeraldLaborState;
import dev.zyzy.jev.city.economy.PublicManualLabor;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.BarrelBlockEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.brain.Activity;
import net.minecraft.entity.ai.brain.MemoryModuleType;
import net.minecraft.entity.ai.brain.WalkTarget;
import net.minecraft.entity.ai.pathing.MobNavigation;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.GlobalPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.poi.PointOfInterestTypes;
import net.minecraft.village.VillagerProfession;

import java.util.EnumSet;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** Villager danger override. All world and Brain operations are server-thread only. */
public final class VillagerController {
    private final VillagerEntity entity;
    // Distinguishes reset order counters after unload/reload within a live audit.
    private final UUID auditControllerId = UUID.randomUUID();
    private final dev.zyzy.jev.city.CityFoodPickup foodPickup;
    private final CityFoodChildChoice childChoice;
    private final CityFoodChildApproach childApproach;
    private CityFoodChildApproach.Offer childApproachOffer;
    private JevChoiceWait childApproachWait;
    private boolean childApproachRequested;
    private long childApproachRegistrations, childApproachAccepted, childApproachRejected;
    private long lastApproachOfferTick=-1,lastApproachOfferGeneration=-1,lastApproachOfferOpen=-1;
    private String lastApproachOfferBindings="none",lastApproachOfferOwner="none";
    private long approachNavigationPauses;
    private CityFoodChildChoice.Offer childChoiceOffer;
    private JevChoiceWait childChoiceWait;
    private boolean childChoiceRequested;
    private long childChoiceRegistrations, childChoiceAccepted, childChoiceRejected;
    private String lastChildOfferBindings="none",lastChildOfferTargetHead="none",lastChildOfferOwner="none";
    private long lastChildOfferTick=-1,lastChildOfferGeneration=-1,lastChildOfferOpen=-1;
    private long childNavigationPauses, lastChildNavigationPauseTick=-1, lastChildNavigationPauseGeneration=-1;
    private boolean foodTracked, foodRequested, foodApproved;
    private long foodRemoteRegistrations, foodRemoteAccepted, foodRemoteRejected;
    private JevChoiceWait foodChoiceWait, dangerChoiceWait, routineChoiceWait;
    private JevChoiceWait foodPlanWait;
    private dev.zyzy.jev.ai.VillagerFoodPlanObservation foodPlanOffer;
    private String foodPlanOfferedFacts;
    private dev.zyzy.jev.ai.VillagerFoodRequestObservation foodRequestOffer;
    private JevChoiceWait foodRequestWait;
    private String foodRequestOfferedFacts;
    private record PrivateSeedWork(ServerWorld world,GlobalPos site,BlockPos destination,long until,long applied,String provider){ }
    private record PrivateSeedOffer(dev.zyzy.jev.city.PrivateSeedMeal meal,dev.zyzy.jev.ai.VillagerPrivateSeedObservation observation,String facts,PrivateSeedWork work){ }
    private PrivateSeedOffer privateSeedOffer;private JevChoiceWait privateSeedWait;
    private dev.zyzy.jev.ai.VillagerChiefFoodContext lastHeardFoodRequest;
    private record ContactOffer(dev.zyzy.jev.city.ResidentPublicContact.Target target,
            dev.zyzy.jev.ai.VillagerPublicContactObservation observation,String facts) { }
    private ContactOffer contactOffer;private JevChoiceWait contactWait;
    private final dev.zyzy.jev.city.ResidentPublicContact publicContact;
    private UUID contactRouteToken;private boolean contactMovingRecorded;private String contactEncounter="unknown";
    private record SuccessionOffer(UUID owner,UUID city,long epoch,dev.zyzy.jev.city.CitySuccession.Nomination nomination,
            dev.zyzy.jev.ai.VillagerSuccessionObservation observation,dev.zyzy.jev.city.ResidentPublicContact.Target target,String facts) { }
    private SuccessionOffer successionOffer;private JevChoiceWait successionWait;
    private UUID successionRouteToken,successionOwner,successionRouteNomination;
    private String successionWaitFacts;private long nextSuccessionAttempt;
    private boolean successionContext(boolean route){
        if(!(entity.getWorld() instanceof ServerWorld w)||w!=w.getServer().getOverworld()||!w.getTickManager().shouldTick()
                ||!CityFoodScope.leaderAvailable(entity)||danger()||waterSurvivalRequired()||active||routineAction!=Action.IDLE||routineRequested
                ||foodPlanOffer!=null||foodRequestOffer!=null||privateSeedOffer!=null||contactOffer!=null||publicWorkOffer!=null
                ||breadOrder!=null||chiefId!=null||storeBarrel!=null||farmCrop!=null||buildAnchor!=null||enterpriseJob!=null||purchaseToken!=null
                ||foodTracked||foodRequested||foodPickup.active()||childChoice.pending()||childChoiceRequested||childApproach.active()||childApproachRequested
                ||chiefSurvey.active()||wood.pending()||wood.active()||tools.pending()||tools.active()||dev.zyzy.jev.city.economy.EmeraldEnterpriseProduction.busy(w,id())||!JevServerService.get(entity.getServer()).foodRemoteRequired())return false;
        if(!dev.zyzy.jev.city.economy.EmeraldLaborService.successionChoiceAvailable(w,id()))return false;
        var registry=CityRegistryState.lookup(w);var city=registry==null?null:registry.residentOwner(id());
        if(city==null||dev.zyzy.jev.city.economy.EmeraldLaborState.publicCargo(w,city.id(),id())>0)return false;
        if(dev.zyzy.jev.city.CityLeaderSuccession.busy(w,id())&&(successionOwner==null||!dev.zyzy.jev.city.CityLeaderSuccession.owns(w,id(),successionOwner)))return false;
        if(route)return successionRouteToken!=null&&publicContact.active()&&publicContact.current().token().equals(successionRouteToken)
                &&Objects.equals(publicContact.current().nomination(),successionRouteNomination);
        return !publicContact.active()&&!entity.getBrain().hasMemoryModule(MemoryModuleType.WALK_TARGET)
                &&!entity.getBrain().hasMemoryModule(MemoryModuleType.PATH)&&entity.getNavigation().getCurrentPath()==null;
    }
    private String successionFacts(dev.zyzy.jev.city.CitySuccession.Nomination n,boolean onsite,boolean route){
        return n.id()+"/"+onsite+"/"+route+"/"+entity.getHealth()+"/"+((ResidentFoodAccess)entity).jev$foodState().pending();
    }
    private boolean successionOfferValid(){
        if(successionOffer==null||!successionContext(false)||!(entity.getWorld() instanceof ServerWorld w))return false;
        var r=CityRegistryState.lookup(w);
        return r!=null&&r.knowledgeEpoch(successionOffer.city())==successionOffer.epoch()
                &&dev.zyzy.jev.city.CityLeaderSuccession.invitationMatches(w,entity,successionOffer.nomination().id())
                &&successionOffer.observation().onsite()==dev.zyzy.jev.city.CityLeaderSuccession.atPoint(w,entity);
    }
    private boolean tickSuccessionChoice(){
        if(successionOffer!=null){if(!successionOfferValid()||choiceExpiry(successionWait,entity.getWorld().getTime(),System.nanoTime(),"succession-expired")!=null)finishSuccessionChoice(true);return successionOffer!=null;}
        if(entity.age%20!=0||entity.getWorld().getTime()<nextSuccessionAttempt||!canQueuePersonalChoice()
                ||!(entity.getWorld() instanceof ServerWorld w))return false;
        var n=dev.zyzy.jev.city.CityLeaderSuccession.invitation(w,entity);if(n==null||!successionContext(false))return false;
        boolean onsite=dev.zyzy.jev.city.CityLeaderSuccession.atPoint(w,entity);var target=onsite?null:publicContact.successionCandidate(n.id());
        var facts=successionFacts(n,onsite,target!=null);if(facts.equals(successionWaitFacts))return false;
        var owner=UUID.randomUUID();if(!dev.zyzy.jev.city.CityLeaderSuccession.reserve(w,id(),owner))return false;successionOwner=owner;
        var r=CityRegistryState.get(w);var city=r.residentOwner(id());var o=new dev.zyzy.jev.ai.VillagerSuccessionObservation(id(),w.getTime(),dev.zyzy.jev.city.CityLeaderSuccession.publicInvitation(w,entity),onsite,target!=null,entity.getHealth(),entity.getMaxHealth(),((ResidentFoodAccess)entity).jev$foodState().pending());
        successionOffer=new SuccessionOffer(owner,city.id(),r.knowledgeEpoch(city.id()),n,o,target,facts);successionWait=new JevChoiceWait(w.getTime(),System.nanoTime());
        generation++;remoteWorld=null;provider="waiting-jev-succession";JevServerService.get(entity.getServer()).register(this);return true;
    }
    private void finishSuccessionChoice(boolean failed){
        if(successionOffer==null)return;
        if(failed)nextSuccessionAttempt=entity.getWorld().getTime()+200;
        var old=successionOffer;successionOffer=null;successionWait=retireChoice(successionWait);generation++;remoteWorld=null;
        var service=JevServerService.get(entity.getServer());
        if(successionRouteToken!=null){provider="jev-succession-travel";service.suspendVillager(id());}
        else{if(entity.getWorld() instanceof ServerWorld w)dev.zyzy.jev.city.CityLeaderSuccession.release(w,id(),old.owner());successionOwner=null;provider="vanilla";service.finishVillager(id());}
    }
    private void cancelSuccessionRoute(String reason){
        if(successionRouteToken==null)return;publicContact.cancel(successionRouteToken,reason);
        if(entity.getWorld() instanceof ServerWorld w&&successionOwner!=null)dev.zyzy.jev.city.CityLeaderSuccession.release(w,id(),successionOwner);
        successionRouteToken=null;successionRouteNomination=null;successionOwner=null;nextSuccessionAttempt=entity.getWorld().getTime()+200;
        JevServerService.get(entity.getServer()).finishVillager(id());
    }
    private void observeSuccessionProgress(){
        if(successionRouteToken==null)return;var done=publicContact.completion(successionRouteToken);if(done==null)return;
        var w=(ServerWorld)entity.getWorld();var city=CityRegistryState.get(w).residentOwner(id());
        if(city!=null)dev.zyzy.jev.city.CityLeaderSuccession.residentResult(w,city.id(),id(),successionRouteNomination,"TRAVEL",done.result());
        dev.zyzy.jev.city.CityLeaderSuccession.release(w,id(),successionOwner);successionRouteToken=null;successionRouteNomination=null;successionOwner=null;
        successionWaitFacts=null;provider="vanilla";JevServerService.get(entity.getServer()).finishVillager(id());
    }
    private boolean waterSurvivalRequired(){return dev.zyzy.jev.city.NativeWaterSurvival.required(entity);}
    /** Cancel finite permissions before vanilla Brain starts; normal callbacks preserve already settled assets. */
    public void releaseWaterNavigation(){
        if(!waterSurvivalRequired()||entity.getWorld().isClient||entity.getServer()==null)return;
        finishSuccessionChoice(true);cancelSuccessionRoute("water-survival");
        chiefSurvey.cancel("water-survival");
        finishContactChoice(true);cancelPublicContact("water-survival");
        wood.cancel("water-survival");tools.cancel("water-survival");
        if(purchaseToken!=null)releasePurchaseApproach("unavailable","water-survival");
        if (storeLaborContract != null) releaseStore("water-survival");
        if(enterpriseJob!=null){
            dev.zyzy.jev.city.NativeWaterSurvival.releaseExact(entity,ownedWalkTarget,enterprisePath);
            ownedWalkTarget=null;enterprisePath=null;releaseEnterpriseWork("water-survival");
        }
    }
    /** tick() still runs when NoAI skips mobTick(); only invalidate this actor's existing contact. */
    public void validatePublicContact(){
        if(entity.getWorld().isClient||entity.getServer()==null)return;
        if(contactOffer!=null&&!contactOfferValid())finishContactChoice(true);
        if(publicContact.active()&&(!contactContext()||!publicContact.authorized(publicContact.current())))cancelPublicContact("unavailable");
    }
    public boolean publicContactBusy(){return publicContactBusy(null);}
    private boolean publicContactBusy(Trace trace){return blocked(trace,"contact.successionOffer",successionOffer!=null)
            ||blocked(trace,"contact.offer",contactOffer!=null)||blocked(trace,"contact.active",publicContact.active());}
    public boolean publicContactActive(){return publicContact.active();}
    public boolean holdPublicContactNavigation(){return publicContact.holdsNavigation(contactContext());}
    public void runOwnedRouteDoors(){
        if(publicContact.active())publicContact.runDoors(contactContext());
        else if(chiefSurvey.active())chiefSurvey.runDoors(surveyContextAvailable());
        else if(wood.active())wood.runDoors();
        else if(tools.active())tools.runDoors();
    }
    public boolean holdWoodNavigation(){return wood.holds()||tools.holds();}
    private boolean contactContext(){
        if(publicContact.active()&&publicContact.current().nomination()!=null)return successionContext(true);
        if(waterSurvivalRequired())return false;
        if(!(entity.getWorld() instanceof ServerWorld world)||world!=world.getServer().getOverworld()
                ||!world.getTickManager().shouldTick()||!entity.isAlive()||entity.isRemoved()||entity.isBaby()||entity.isAiDisabled()
                ||entity.isSleeping()||entity.hasCustomer()||danger()||active||foodPlanOffer!=null||foodRequestOffer!=null||privateSeedOffer!=null
                ||publicWorkOffer!=null||breadOrder!=null||chiefId!=null||storeBarrel!=null||farmCrop!=null||buildAnchor!=null
                ||enterpriseJob!=null||purchaseToken!=null||foodTracked||foodRequested||foodPickup.active()||childChoice.pending()||childChoiceRequested
                ||childApproach.active()||childApproachRequested||chiefSurvey.active()||routineAction!=Action.IDLE||routineRequested
                ||!surveyScheduleAllows()||!JevServerService.get(entity.getServer()).foodRemoteRequired())return false;
        var registry=CityRegistryState.lookup(world);var city=registry==null?null:registry.residentOwner(id());var food=((ResidentFoodAccess)entity).jev$foodState();
        return registry!=null&&registry.writable()&&city!=null&&city.foodEnabled()&&city.contains(entity.getBlockPos())
                &&Boolean.TRUE.equals(city.residents().get(id()))&&city.id().equals(personalFoodPlan().city())&&!personalFoodPlan().view().goal().equals("UNPLANNED")
                &&food.writable()&&city.id().equals(food.city())
                &&dev.zyzy.jev.city.economy.EmeraldLaborService.personalChoiceAvailable(world,id())
                &&!dev.zyzy.jev.city.economy.EmeraldEnterpriseInquiry.actorConversationBusy(world,id())
                &&!dev.zyzy.jev.city.economy.EmeraldEnterpriseMarket.actorConversationBusy(world,id())
                &&!dev.zyzy.jev.city.economy.EmeraldEnterpriseService.actorConversationBusy(world,id());
    }
    private java.util.Map<String,Object> ownContactFacts(){
        if(!(entity.getWorld() instanceof ServerWorld world))return null;
        try{
            var registry=CityRegistryState.lookup(world);var city=registry==null?null:registry.residentOwner(id());
            var economics=dev.zyzy.jev.city.economy.EmeraldLaborService.personalContactResources(world,entity);if(city==null||economics==null)return null;
            int seed=entity.getVillagerData().getProfession()==VillagerProfession.FARMER?1:0;
            int cargo=dev.zyzy.jev.city.economy.EmeraldLaborState.publicCargo(world,city.id(),id());
            var consumable=CityFoodItems.consumable(entity.getInventory(),seed,cargo);if(consumable==null)return null;
            var food=((ResidentFoodAccess)entity).jev$foodState();
            var facts=new java.util.LinkedHashMap<String,Object>();facts.put("ownEmeralds",economics.get("ownEmeralds"));
            facts.put("personalFoodPortions",consumable.total());facts.put("materials",personalFoodMaterials());facts.put("plantingReserve",seed);facts.put("publicCargo",cargo);
            facts.put("pendingMeal",food.pending());facts.put("mealsConsumed",food.meals());facts.put("healthHp",entity.getHealth());facts.put("maxHealthHp",entity.getMaxHealth());
            var hunger=personalHunger();facts.put("hunger",hunger==null?null:hunger.facts());facts.put("income",economics.get("income"));facts.put("expense",economics.get("expense"));
            facts.put("earnedUnpaidPublicWages",economics.get("earnedUnpaidPublicWages"));
            facts.put("futureIncomeForecast","unknown");return java.util.Collections.unmodifiableMap(facts);
        }catch(RuntimeException unavailable){return null;}
    }
    private String stableContactFacts(java.util.Map<String,Object> own,long noticeVersion){
        var stable=new java.util.TreeMap<>(own);stable.remove("hunger");
        return stable+"|hungerPhase="+((ResidentFoodAccess)entity).jev$foodState().hungerPhase()+"|goal="+personalFoodPlan().view().revision()
                +"|day="+entity.getWorld().getTimeOfDay()/24000L+"|notice="+noticeVersion+"|result="+personalFoodPlan().resultRevision();
    }
    private boolean contactOfferValid(){
        if(contactOffer==null||!contactContext()||!publicContact.authorized(contactOffer.target()))return false;
        var own=ownContactFacts();return own!=null&&contactOffer.facts().equals(stableContactFacts(own,contactOffer.target().noticeVersion()));
    }
    private boolean tickPublicContactChoice(){
        if(contactOffer!=null){
            if(!contactOfferValid()||choiceExpiry(contactWait,entity.getWorld().getTime(),System.nanoTime(),"public-contact-expired")!=null){finishContactChoice(true);return false;}
            return true;
        }
        if(entity.age%20!=0||!canQueuePersonalChoice()||!contactContext())return false;
        var registry=CityRegistryState.get((ServerWorld)entity.getWorld());var notice=registry.knownPublicPoint(id());if(notice==null)return false;
        var own=ownContactFacts();if(own==null)return false;var facts=stableContactFacts(own,notice.version());long tick=entity.getWorld().getTime();
        if(!personalFoodPlan().needsPublicContact(facts,tick))return false;
        var target=publicContact.candidate();if(target==null)return false;
        var observation=dev.zyzy.jev.ai.VillagerPublicContactObservation.known(CityRegistryState.get(target.world()),id(),tick,personalFoodPlan().view(),own,
                Math.min(48,(int)Math.sqrt(entity.getPos().squaredDistanceTo(Vec3d.ofBottomCenter(target.point())))));
        if(observation==null)return false;
        contactOffer=new ContactOffer(target,observation,facts);contactWait=new JevChoiceWait(tick,System.nanoTime());generation++;remoteWorld=null;
        provider="waiting-jev-public-contact";JevServerService.get(entity.getServer()).register(this);return true;
    }
    private void finishContactChoice(boolean failed){
        if(contactOffer==null)return;
        if(failed)personalFoodPlan().deferPublicContact(entity.getWorld().getTime());
        contactOffer=null;contactWait=retireChoice(contactWait);generation++;remoteWorld=null;
        var service=JevServerService.get(entity.getServer());
        if(publicContact.active()){provider="jev-public-contact";service.suspendVillager(id());}
        else{provider="vanilla";service.finishVillager(id());}
    }
    private void observeContactProgress(){
        if(contactRouteToken==null)return;
        if(!contactMovingRecorded&&publicContact.moved(contactRouteToken)){contactMovingRecorded=true;recordPersonalFoodResult("PUBLIC_CONTACT","moving",false);}
        var done=publicContact.completion(contactRouteToken);if(done==null)return;
        if(!contactMovingRecorded&&done.moved())recordPersonalFoodResult("PUBLIC_CONTACT","moving",false);
        recordPersonalFoodResult("PUBLIC_CONTACT",done.result(),false);contactRouteToken=null;
        if(done.result().equals("arrived")){
            contactEncounter=personalRequestFacts()==null?"arrived-communication-not-observed":"arrived-public-request-available";
            // Only this ordinary visit completed. Succession uses a different token and completion handler.
            dev.zyzy.jev.city.economy.EmeraldLaborService.publicPointArrived((ServerWorld)entity.getWorld(),entity);
        }
        provider="vanilla";JevServerService.get(entity.getServer()).finishVillager(id());
    }
    private void cancelPublicContact(String reason){
        if(publicContact.active())publicContact.cancel(publicContact.current().token(),reason);observeContactProgress();
    }
    private long seenPickupCompleted,seenPickupMoved;
    private dev.zyzy.jev.city.ResidentFoodPlanState personalFoodPlan(){return ((dev.zyzy.jev.city.ResidentFoodPlanAccess)entity).jev$foodPlanState();}
    private dev.zyzy.jev.city.ResidentFoodPlanState.View foodPlanView(){
        if(!(entity.getWorld() instanceof ServerWorld world))return null;
        var registry=CityRegistryState.lookup(world);var city=registry==null?null:registry.residentOwner(id());
        var food=((ResidentFoodAccess)entity).jev$foodState();
        return registry!=null&&registry.writable()&&city!=null&&city.foodEnabled()&&entity.isAlive()&&!entity.isRemoved()
                &&Boolean.TRUE.equals(city.residents().get(id()))&&city.contains(entity.getBlockPos())
                &&food.writable()&&city.id().equals(food.city())&&city.id().equals(personalFoodPlan().city())?personalFoodPlan().view():null;
    }
    public String foodPlanGoal(){var view=foodPlanView();return view==null?"UNPLANNED":view.goal();}
    public long foodPlanRevision(){var view=foodPlanView();return view==null?0:view.revision();}
    private dev.zyzy.jev.city.ResidentHungerObservation personalHunger() {
        return entity.getWorld() instanceof ServerWorld world
                ?dev.zyzy.jev.city.ResidentHungerObservation.capture(world,entity):null;
    }
    private java.util.Map<String,Integer> personalFoodMaterials(){
        var items=new java.util.TreeMap<String,Integer>();
        // itemId identifies edible foods only; raw wheat and seeds still need explicit non-null material keys.
        var materials=java.util.Map.of("minecraft:carrot",Items.CARROT,"minecraft:potato",Items.POTATO,
                "minecraft:beetroot",Items.BEETROOT,"minecraft:bread",Items.BREAD,"minecraft:wheat",Items.WHEAT,
                "minecraft:wheat_seeds",Items.WHEAT_SEEDS,"minecraft:beetroot_seeds",Items.BEETROOT_SEEDS);
        materials.forEach((key,item)->items.put(key,entity.getInventory().count(item)));
        return java.util.Collections.unmodifiableMap(items);
    }
    private static String heardFoodFacts(dev.zyzy.jev.ai.VillagerChiefFoodContext heard){
        return heard==null?"unknown":heard.complete()+":"+heard.pendingMeals()+":"+heard.publicFoodPortions()+":"+heard.unknownResidents()+":"+heard.unknownPublicStores();
    }
    private String stableFoodFacts(){
        var food=((ResidentFoodAccess)entity).jev$foodState();
        return new java.util.TreeMap<>(personalFoodMaterials())+"|pending="+food.pending()+"|due="+food.due()+"|meals="+food.meals()
                +"|health="+entity.getHealth()+"|hunger="+food.hungerPhase()
                +"|heard="+heardFoodFacts(lastHeardFoodRequest)+"|day="+entity.getWorld().getTimeOfDay()/24000L
                +"|result="+personalFoodPlan().resultRevision();
    }
    private String refusedFoodKey(VillagerSnapshot snapshot){
        String terms=snapshot instanceof dev.zyzy.jev.ai.VillagerPublicWorkObservation work
                ?work.proposedAction()+":"+(work.cropWork()==null?work.foodItem()+":"+work.offeredUnits():work.cropWork().crop())
                :snapshot instanceof VillagerBreadObservation?"BAKE:3wheat:1bread"
                :snapshot instanceof dev.zyzy.jev.ai.VillagerFoodObservation food?"FETCH_FOOD:"+food.foodItem()+":"+food.needed()+":"+food.visibleFoodItems():"unknown";
        double distance=snapshot instanceof dev.zyzy.jev.ai.VillagerPublicWorkObservation work?work.siteDistance()
                :snapshot instanceof VillagerBreadObservation bread?bread.siteDistance()
                :snapshot instanceof dev.zyzy.jev.ai.VillagerFoodObservation food?food.barrelDistance():Double.NaN;
        String distanceBand=!Double.isFinite(distance)||distance<0?"unknown"
                :distance<=3?"arrived":distance<=8?"near":distance<=16?"mid":"far";
        var view=foodPlanView();return terms+"|distance="+distanceBand+"|"+new java.util.TreeMap<>(personalFoodMaterials())
                +"|pending="+((ResidentFoodAccess)entity).jev$foodState().pending()+"|heard="+heardFoodFacts(lastHeardFoodRequest)
                +"|plan="+(view==null?"UNPLANNED:0":view.goal()+":"+view.revision());
    }
    private boolean foodPlanContext(){return foodPlanContext(false);}
    private boolean foodPlanContext(boolean privateWorkMeal){
        if(!(entity.getWorld() instanceof ServerWorld world)||!world.getTickManager().shouldTick()
                ||!entity.isAlive()||entity.isRemoved()||entity.isBaby()||entity.isAiDisabled()||entity.isSleeping()||entity.hasCustomer()||danger()
                ||active||publicWorkOffer!=null||breadOrder!=null||chiefId!=null||storeBarrel!=null||farmCrop!=null||buildAnchor!=null
                ||enterpriseJob!=null||purchaseToken!=null||foodTracked||foodPickup.active()||childChoice.pending()||childChoiceRequested
                ||childApproach.active()||childApproachRequested||chiefSurvey.active()||publicContact.active()
                ||routineAction!=Action.IDLE&&(!privateWorkMeal||!ownsExactWorkCommute()||scheduledRoutine()!=Action.WORK
                    ||dev.zyzy.jev.city.economy.EmeraldEnterpriseProduction.busy(world,id()))
                ||routineRequested||!JevServerService.get(entity.getServer()).foodRemoteRequired())return false;
        var registry=CityRegistryState.lookup(world);var city=registry==null||!registry.writable()?null:registry.residentOwner(id());
        var food=((ResidentFoodAccess)entity).jev$foodState();
        return city!=null&&city.foodEnabled()&&Boolean.TRUE.equals(city.residents().get(id()))&&city.contains(entity.getBlockPos())
                &&food.writable()&&city.id().equals(food.city())
                &&dev.zyzy.jev.city.economy.EmeraldLaborService.personalChoiceAvailable(world,id())&&personalFoodPlan().bind(city.id());
    }
    private boolean tickPersonalFoodPlan(){
        if(foodRequestOffer!=null||contactOffer!=null||privateSeedOffer!=null)return false;
        if(foodPlanOffer!=null){
            if(!foodPlanContext()||choiceExpiry(foodPlanWait,entity.getWorld().getTime(),System.nanoTime(),"food-plan-expired")!=null){finishFoodPlan(true);return false;}
            return true;
        }
        if(entity.age%20!=0||!canQueuePersonalChoice()||!foodPlanContext())return false;
        var plan=personalFoodPlan();String facts=stableFoodFacts();long tick=entity.getWorld().getTime();
        if(!plan.needsReview(facts,tick))return false;
        var food=((ResidentFoodAccess)entity).jev$foodState();var city=CityRegistryState.get((ServerWorld)entity.getWorld()).residentOwner(id());
        int seed=entity.getVillagerData().getProfession()==VillagerProfession.FARMER?1:0;
        var consumable=CityFoodItems.consumable(entity.getInventory(),seed,dev.zyzy.jev.city.economy.EmeraldLaborState.publicCargo((ServerWorld)entity.getWorld(),city.id(),id()));
        if(consumable==null)return false;
        foodPlanOffer=new dev.zyzy.jev.ai.VillagerFoodPlanObservation(id(),tick,entity.getHealth(),entity.getMaxHealth(),food.pending(),consumable.total(),personalFoodMaterials(),plan.view(),lastHeardFoodRequest).withHunger(personalHunger());
        foodPlanOfferedFacts=facts;foodPlanWait=new JevChoiceWait(tick,System.nanoTime());generation++;remoteWorld=null;
        provider="waiting-jev-food-plan";JevServerService.get(entity.getServer()).register(this);return true;
    }
    private void finishFoodPlan(boolean failed){
        if(foodPlanOffer==null)return;
        if(failed)personalFoodPlan().defer(entity.getWorld().getTime());
        foodPlanOffer=null;foodPlanOfferedFacts=null;foodPlanWait=retireChoice(foodPlanWait);generation++;remoteWorld=null;
        provider="vanilla";JevServerService.get(entity.getServer()).finishVillager(id());
    }
    private boolean privateSeedContext(){
        if(!(entity.getWorld() instanceof ServerWorld world)||world!=world.getServer().getOverworld()
                ||!foodPlanContext(true)||waterSurvivalRequired()||wood.pending()||wood.active()||foodPlanOffer!=null||foodRequestOffer!=null||contactOffer!=null||foodRequested||foodApproved
                ||entity.getVillagerData().getProfession()!=VillagerProfession.FARMER)return false;
        var city=CityRegistryState.lookup(world).residentOwner(id());
        return world.getEntity(id())==entity&&((ResidentFoodAccess)entity).jev$foodState().pending()
                &&dev.zyzy.jev.city.economy.EmeraldLaborState.publicCargo(world,city.id(),id())==0;
    }
    private String stablePrivateSeedFacts(){
        var food=((ResidentFoodAccess)entity).jev$foodState();
        return new java.util.TreeMap<>(personalFoodMaterials())+"|pending="+food.pending()+"|due="+food.due()
                +"|meals="+food.meals()+"|health="+entity.getHealth()+"|hunger="+food.hungerPhase();
    }
    private boolean privateSeedWorkCurrent(PrivateSeedWork work){
        return work.world()==entity.getWorld()&&work.applied()==routineApplied&&work.until()==routineUntil
                &&Objects.equals(work.site(),routineBoundSite)&&Objects.equals(work.destination(),routineDestination)
                &&work.provider().equals(provider)&&action==Action.WORK&&routineApproved&&scheduledRoutine()==Action.WORK
                &&ownsExactWorkCommute();
    }
    private boolean privateSeedOfferValid(){
        return privateSeedOffer!=null&&privateSeedContext()&&privateSeedOffer.facts().equals(stablePrivateSeedFacts())
                &&(privateSeedOffer.work()==null?routineAction==Action.IDLE:privateSeedWorkCurrent(privateSeedOffer.work()))
                &&privateSeedOffer.meal().matches(entity.getInventory(),0);
    }
    private dev.zyzy.jev.ai.VillagerPrivateSeedObservation privateSeedObservation(dev.zyzy.jev.city.PrivateSeedMeal meal,PrivateSeedWork work){
        return new dev.zyzy.jev.ai.VillagerPrivateSeedObservation(id(),entity.getWorld().getTime(),entity.getHealth(),entity.getMaxHealth(),
                meal.reserves(),personalFoodPlan().view(),personalHunger(),work!=null);
    }
    private boolean tickPrivateSeedChoice(){
        if(privateSeedOffer!=null){
            if(!privateSeedOfferValid()||choiceExpiry(privateSeedWait,entity.getWorld().getTime(),System.nanoTime(),"private-seed-expired")!=null){finishPrivateSeedChoice(true);return false;}
            return true;
        }
        if(entity.age%20!=0||!canQueuePersonalChoice()||!privateSeedContext())return false;
        var facts=stablePrivateSeedFacts();long tick=entity.getWorld().getTime();if(!personalFoodPlan().needsPrivateSeedChoice(facts,tick))return false;
        var meal=dev.zyzy.jev.city.PrivateSeedMeal.capture(entity.getInventory(),0);if(meal==null)return false;
        personalFoodPlan().observeMeals(((ResidentFoodAccess)entity).jev$foodState().meals(),tick);
        var work=routineAction==Action.WORK?new PrivateSeedWork((ServerWorld)entity.getWorld(),routineBoundSite,routineDestination,routineUntil,routineApplied,provider):null;
        privateSeedOffer=new PrivateSeedOffer(meal,privateSeedObservation(meal,work),facts,work);privateSeedWait=new JevChoiceWait(tick,System.nanoTime());
        generation++;if(work==null){remoteWorld=null;provider="waiting-jev-private-seed";}
        JevServerService.get(entity.getServer()).register(this);return true;
    }
    private void finishPrivateSeedChoice(boolean failed){
        if(privateSeedOffer==null)return;if(failed)personalFoodPlan().deferPrivateSeedChoice(entity.getWorld().getTime());
        boolean workMeal=privateSeedOffer.work()!=null;
        privateSeedOffer=null;privateSeedWait=retireChoice(privateSeedWait);generation++;
        var service=JevServerService.get(entity.getServer());
        if(workMeal)service.suspendVillager(id());
        else{remoteWorld=null;provider="vanilla";service.finishVillager(id());}
    }
    public boolean personalFoodChoiceBusy(){return personalFoodChoiceBusy(null);}
    public String personalFoodChoiceBlocker(){
        var preview=LaborCandidateTrace.preview();
        personalFoodChoiceBusy(preview);
        return preview.firstBlocker();
    }
    private boolean personalFoodChoiceBusy(Trace trace){return blocked(trace,"choice.successionOffer",successionOffer!=null)
            ||blocked(trace,"choice.foodPlanOffer",foodPlanOffer!=null)||blocked(trace,"choice.foodRequestOffer",foodRequestOffer!=null)
            ||blocked(trace,"choice.contactOffer",contactOffer!=null)||blocked(trace,"choice.privateSeedOffer",privateSeedOffer!=null);}

    private boolean canQueuePersonalChoice() {
        return JevServerService.get(entity.getServer()).canQueueVillagerChoice();
    }

    private java.util.Map<String,Object> personalRequestFacts(){
        if(!foodPlanContext()||"UNPLANNED".equals(personalFoodPlan().view().goal()))return null;
        return dev.zyzy.jev.city.economy.EmeraldLaborService.personalRequestFacts((ServerWorld)entity.getWorld(),entity);
    }
    private String stableRequestFacts(java.util.Map<String,Object> facts){
        // Clock progress and this request's own public/WAIT history do not reopen deliberation.
        var stable=new java.util.TreeMap<>(facts);stable.remove("hunger");stable.remove("publicRequests");
        return stableFoodFacts()+"|goal="+personalFoodPlan().view().revision()+"|economy="+stable;
    }
    private boolean tickPersonalPublicRequest(){
        if(contactOffer!=null||privateSeedOffer!=null)return false;
        if(foodRequestOffer==null&&(foodPlanOffer!=null||entity.age%20!=0||!canQueuePersonalChoice()))return false;
        var facts=personalRequestFacts();
        if(foodRequestOffer!=null){
            if(facts==null||!foodRequestOfferedFacts.equals(stableRequestFacts(facts))
                    ||choiceExpiry(foodRequestWait,entity.getWorld().getTime(),System.nanoTime(),"food-request-expired")!=null){finishFoodRequest(true);return false;}
            return true;
        }
        if(facts==null)return false;
        String stable=stableRequestFacts(facts);long tick=entity.getWorld().getTime();
        if(!personalFoodPlan().needsPublicRequest(stable,tick))return false;
        foodRequestOffer=new dev.zyzy.jev.ai.VillagerFoodRequestObservation(id(),personalFoodPlan().city(),tick,personalFoodPlan().view(),facts);
        foodRequestOfferedFacts=stable;foodRequestWait=new JevChoiceWait(tick,System.nanoTime());generation++;remoteWorld=null;
        provider="waiting-jev-public-request";JevServerService.get(entity.getServer()).register(this);return true;
    }
    private void finishFoodRequest(boolean failed){
        if(foodRequestOffer==null)return;
        if(failed)personalFoodPlan().deferPublicRequest(entity.getWorld().getTime());
        foodRequestOffer=null;foodRequestOfferedFacts=null;foodRequestWait=retireChoice(foodRequestWait);generation++;remoteWorld=null;
        provider="vanilla";JevServerService.get(entity.getServer()).finishVillager(id());
    }
    private void recordPersonalFoodResult(String work,String result,boolean substantive){
        if(foodPlanView()!=null)personalFoodPlan().result(entity.getWorld().getTime(),work,result,substantive);
    }
    private void observeActualFoodResults(){
        if(foodPlanView()==null)return;
        personalFoodPlan().observeMeals(((ResidentFoodAccess)entity).jev$foodState().meals(),entity.getWorld().getTime());
        if(foodPickup.completed()>seenPickupCompleted){recordPersonalFoodResult("FETCH_FOOD","received:"+foodPickup.lastReceivedItem()+":"+(foodPickup.moved()-seenPickupMoved),true);}
        seenPickupCompleted=foodPickup.completed();seenPickupMoved=foodPickup.moved();
    }
    private VillagerObservation observation;
    private Action action = Action.IDLE;
    private String provider = "vanilla";
    private String error = "none";
    private boolean active;
    private long generation, nextDecisionTick, modelIntentUntil, applied, executed;
    private Object remoteWorld;
    private UUID hostileId;
    private WalkTarget ownedWalkTarget;
    private BlockPos homeDestination;
    private Vec3d modelStart;
    private BlockPos modelHome;
    private boolean awaitingMovement;
    private boolean dangerApproved, dangerRequested;
    private long dangerRetryTick;
    private GlobalPos dangerHomeSite;
    private JevAnswer lastAnswer;
    private Action routineAction = Action.IDLE;
    private Action lastRoutineAction = Action.IDLE;
    private BlockPos routineDestination;
    private Vec3d routineStart;
    private long nextRoutineTick, routineUntil, routineApplied, routineExecuted;
    private boolean routineAwaitingMovement;
    private boolean routineModelAwaiting;
    private boolean routineApproved, routineRequested;
    private GlobalPos routineBoundSite;
    private Action lastRemoteRoutineAction = Action.IDLE;
    private GlobalPos lastRemoteRoutineSite;
    private long lastRemoteRoutineDay = Long.MIN_VALUE;
    private boolean lastRemoteRoutineDeclined;
    private UUID chiefId;
    private long chiefAccepted, chiefExecuted;
    private boolean chiefAwaitingMovement;
    private boolean chiefRemoteOrder;
    private UUID storeChiefId, storeCityId;
    private UUID storeLaborContract;
    private PublicLaborRoutineHandoff.Installed storeLaborRoute;
    private Path storeDirectPath;
    private int storeLaborLimit;
    private BlockPos storeBarrel, storeDestination;
    private ItemStack storeItem;
    private int storeSlot, lastStoreMoved;
    private long storeUntil, storeAccepted, storeExecuted;
    private String lastStoreResult = "none";
    private String lastStoredItem = "none";
    private boolean storeRemoteOrder;
    private long storeKnowledgeEpoch;
    private String storeSource;
    private PublicWorkOffer publicWorkOffer;
    private JevChoiceWait publicWorkWait;
    private long publicWorkProposed, publicWorkApproved, publicWorkDeclined, publicWorkCancelled, publicWorkCompleted;
    private String publicWorkResult = "none";
    private String publicWorkLastFailure = "none";
    private long publicWorkLastFailureTick = -1;
    private BreadOrder breadOrder;
    private long breadAccepted, breadExecuted;
    private String lastBreadResult="none";
    private record BreadOrder(UUID city,UUID leader,CityBreadBaking.Candidate candidate,ServerWorld world,
                              long epoch,BlockPos destination,long until,String source,boolean realJev) { }
    private boolean storePublicJev, farmPublicJev;
    private int storePublicLimit;
    private record PublicWorkOffer(UUID city, UUID leader, BlockPos crop, BlockPos store, Action action,
                                   String source, ServerWorld world, long epoch, int slot, ItemStack cargo,
                                   VillagerSnapshot observation,net.minecraft.block.BlockState matureCrop,
                                   CityBreadBaking.Candidate bread,boolean completeFoodKnowledge) { }
    private UUID farmChiefId, farmCityId;
    private UUID farmLaborContract;
    private Path farmLaborPath;
    private UUID enterpriseJob;
    private BlockPos enterpriseDestination;
    private long enterpriseUntil;
    private String lastEnterprisePreview="none";
    private boolean purchaseGrant;
    private UUID purchaseEnterprise;
    private long purchaseEnterpriseVersion;
    private BlockPos farmCrop, farmStore, farmDestination;
    private String farmCropName;
    private net.minecraft.block.BlockState farmMatureCrop;
    private boolean farmCityYield;
    private String lastCityCropYield = "none";
    private long farmUntil, farmAccepted, farmExecuted, farmHarvested;
    private String lastFarmResult = "none";
    private boolean farmRemoteOrder;
    private String farmSource;
    private long farmOrderHarvestStart;
    private dev.zyzy.jev.city.CityFoodReportBook.Permit farmPermit;
    private long farmKnowledgeEpoch;
    private UUID buildChiefId;
    private BlockPos buildAnchor, buildStore, buildDestination;
    private long buildUntil, buildNextTick, buildAccepted, buildPlaced, buildCompleted;
    private String lastBuildResult = "none";
    private boolean buildRemoteOrder;
    private UUID purchaseToken, purchaseCityId, purchaseChiefId;
    private ServerWorld purchaseWorld;
    private BlockPos purchaseBarrel, purchaseDestination;
    private WalkTarget purchaseWalkTarget;
    private Path purchasePath;
    private boolean purchaseAtMarket;
    private long purchaseStartedTick;
    private long purchaseUntil, purchaseStartedNanos, purchaseKnowledgeEpoch, purchaseAccepted, purchaseArrived;
    private String lastPurchaseResult = "none";
    private String lastPurchaseDiagnostic = "none";
    private long lastPurchaseElapsedTicks;
    private long purchaseTaskStartsPaused, purchaseTaskUpdatesPaused;
    private long purchaseExternalWalksBlocked;
    private String lastPurchasePreview = "none";
    private int purchasePreviewPathTests;

    public VillagerController(VillagerEntity entity) {
        this.entity = entity; this.foodPickup = new dev.zyzy.jev.city.CityFoodPickup(entity);
        this.chiefSurvey = new dev.zyzy.jev.city.CityChiefSurvey(entity,this::installChiefSurvey);
        this.publicContact=new dev.zyzy.jev.city.ResidentPublicContact(entity);
        this.childChoice = new CityFoodChildChoice(entity);
        this.childApproach = new CityFoodChildApproach(entity);
        this.wood=new dev.zyzy.jev.city.WoodMaterialWork(entity,this::woodContext,this::installWood);
        this.tools=new dev.zyzy.jev.city.WoodToolWork(entity,this::toolContext,this::installTool);
    }
    private final dev.zyzy.jev.city.CityChiefSurvey chiefSurvey;
    private final dev.zyzy.jev.city.WoodMaterialWork wood;
    private final dev.zyzy.jev.city.WoodToolWork tools;
    private String lastChiefSurveyInstall="none";
    private boolean woodContext(){
        return !tools.pending()&&!tools.active()&&materialContext();
    }
    private boolean toolContext(){
        return !wood.pending()&&!wood.active()&&materialContext();
    }
    public boolean woodToolContextAvailable(){return toolContext();}
    /** Eligibility for a new private startup decision; acquires no route or work permission. */
    public boolean canConsiderEnterprise(){return !wood.pending()&&!wood.active()&&!tools.pending()&&!tools.active()&&materialContext();}
    public boolean woodToolExecutorAvailable(){return tools.executionAvailable();}
    private boolean materialContext(){
        if(waterSurvivalRequired())return false;
        if(!(entity.getWorld() instanceof ServerWorld world)||!entity.isAlive()||entity.isRemoved()||entity.isBaby()||entity.isAiDisabled()
                ||entity.isSleeping()||entity.hasCustomer()||danger()||active||chiefId!=null||publicWorkOffer!=null||enterpriseJob!=null||purchaseToken!=null
                ||farmCrop!=null||storeBarrel!=null||buildAnchor!=null||breadOrder!=null||foodTracked||foodRequested||foodPickup.active()
                ||privateSeedOffer!=null||foodPlanOffer!=null||foodRequestOffer!=null||contactOffer!=null||publicContact.active()||chiefSurvey.active()
                ||childChoice.pending()||childChoiceRequested||childApproach.active()||childApproachRequested||routineRequested||routineChoiceWait!=null
                ||!surveyScheduleAllows()||scheduledRoutine()==Action.GO_HOME||!JevServerService.get(entity.getServer()).foodRemoteRequired())return false;
        return routineAction==Action.IDLE||canYieldWorkRoutine()&&dev.zyzy.jev.city.PublicLaborRoutineHandoff.ownsCommute(entity,ownedWalkTarget);
    }
    private dev.zyzy.jev.city.PublicLaborRoutineHandoff.Installed installWood(BlockPos target,java.util.function.Predicate<Path> legal){
        if(!woodContext())return null;
        return dev.zyzy.jev.city.PublicLaborRoutineHandoff.install(entity,target,legal,routineAction==Action.IDLE?null:ownedWalkTarget,this::releaseRoutine);
    }
    private dev.zyzy.jev.city.PublicLaborRoutineHandoff.Installed installTool(BlockPos target,java.util.function.Predicate<Path> legal){if(!toolContext())return null;return dev.zyzy.jev.city.PublicLaborRoutineHandoff.install(entity,target,legal,routineAction==Action.IDLE?null:ownedWalkTarget,this::releaseRoutine);}
    private java.util.Map<String,Object> woodFacts(){
        var facts=new java.util.LinkedHashMap<String,Object>();var food=((ResidentFoodAccess)entity).jev$foodState();
        facts.put("healthHp",entity.getHealth());facts.put("pendingMeal",food.pending());facts.put("ownFoodMaterials",personalFoodMaterials());var plan=foodPlanView();facts.put("ownFoodPlan",plan==null?null:java.util.Map.of("goal",plan.goal(),"revision",plan.revision()));
        var cash=dev.zyzy.jev.city.economy.EmeraldAccountService.countEmeralds(entity.getInventory());facts.put("ownEmeralds",cash.known()?cash.emeraldCount():null);
        var hunger=personalHunger();facts.put("ownHunger",hunger==null?null:hunger.facts());return facts;
    }

    public java.util.Map<String,Object> toolFacts(){
        var facts=new java.util.LinkedHashMap<String,Object>(woodFacts());facts.put("maxHealthHp",entity.getMaxHealth());
        var world=(ServerWorld)entity.getWorld();var registry=CityRegistryState.lookup(world);var city=registry==null?null:registry.residentOwner(id());
        facts.put("publicCargo",city==null?-1:dev.zyzy.jev.city.economy.EmeraldLaborState.publicCargo(world,city.id(),id()));return facts;
    }
    private boolean surveyContextAvailable() {
        if(waterSurvivalRequired())return false;
        return entity.isAlive() && !entity.isRemoved() && !entity.isAiDisabled() && !entity.isBaby()
                && !entity.isSleeping() && !entity.hasCustomer() && !danger() && !active
                && purchaseToken == null && enterpriseJob == null && publicWorkOffer == null && breadOrder==null && chiefId == null
                && storeBarrel == null && farmCrop == null && breadOrder==null && buildAnchor == null && !foodPickup.active()
                && !foodTracked && !foodRequested && !childChoice.pending() && !childChoiceRequested
                && !childApproach.active() && !childApproachRequested && !routineRequested
                && (routineAction==Action.IDLE||canYieldWorkRoutine()&&dev.zyzy.jev.city.PublicLaborRoutineHandoff.ownsCommute(entity,ownedWalkTarget))
                && !wood.pending() && !wood.active() && !tools.pending() && !tools.active() && !(entity.getWorld() instanceof ServerWorld w&&dev.zyzy.jev.city.economy.EmeraldWoodMarket.actorConversationBusy(w,id())) && !personalFoodChoiceBusy() && !publicContact.active() && surveyScheduleAllows()
                && entity.getWorld() instanceof ServerWorld world
                && !dev.zyzy.jev.city.economy.EmeraldEnterpriseInquiry.actorConversationBusy(world,id())
                && !dev.zyzy.jev.city.economy.EmeraldEnterpriseMarket.actorConversationBusy(world,id())
                && !dev.zyzy.jev.city.economy.EmeraldEnterpriseService.actorConversationBusy(world,id());
    }
    private dev.zyzy.jev.city.PublicLaborRoutineHandoff.Installed installChiefSurvey(BlockPos target,java.util.function.Predicate<Path> legal,
            java.util.function.Consumer<dev.zyzy.jev.city.OwnedRouteInstallation.Result> diagnostic){
        if(!surveyContextAvailable())return null;
        var ownWalk=routineAction==Action.IDLE?null:ownedWalkTarget;
        if(routineAction!=Action.IDLE&&(!canYieldWorkRoutine()||!dev.zyzy.jev.city.PublicLaborRoutineHandoff.ownsCommute(entity,ownWalk)))return null;
        long attemptTick=entity.getWorld().getTime();String source=ownWalk==null?"idle":"own-work";var retired=new boolean[1];
        var installed=dev.zyzy.jev.city.PublicLaborRoutineHandoff.install(entity,target,legal,ownWalk,()->{releaseRoutine();retired[0]=true;},diagnostic);
        lastChiefSurveyInstall="tick:"+attemptTick+",source:"+source+",result:"+(installed==null?"rejected":"installed")+",retired:"+retired[0];
        return installed;
    }
    private boolean surveyScheduleAllows() {
        var brain = entity.getBrain();
        Activity scheduled = brain.getSchedule().getActivityForTime((int)(entity.getWorld().getTimeOfDay() % 24000L));
        return scheduled != Activity.REST && !brain.hasActivity(Activity.PANIC) && !brain.hasActivity(Activity.HIDE)
                && !brain.hasActivity(Activity.RAID) && !brain.hasActivity(Activity.PRE_RAID)
                && !brain.hasMemoryModule(MemoryModuleType.HEARD_BELL_TIME)
                && entity.getWorld() instanceof ServerWorld world && world.getRaidAt(entity.getBlockPos()) == null;
    }
    public dev.zyzy.jev.city.OwnedRouteRecalculation.Permit nativeRouteRecalculation(){
        if(waterSurvivalRequired())return null;
        var contact=publicContact.nativeRecalculation(this::contactContext);
        if(contact!=null)return contact;
        var survey=chiefSurvey.nativeRecalculation(this::surveyContextAvailable);
        if(survey!=null)return survey;var material=wood.nativeRecalculation();return material!=null?material:tools.nativeRecalculation();
    }
    public boolean holdChiefSurveyNavigation() { return chiefSurvey.holdsNavigation(surveyContextAvailable()); }
    public java.util.List<dev.zyzy.jev.city.CityChiefSurvey.Target> chiefSurveyCandidates(UUID cityId) {
        var capture=chiefSurveyCapture(cityId);return capture==null?java.util.List.of():capture.targets();
    }
    public dev.zyzy.jev.city.CityChiefSurvey.Capture chiefSurveyCapture(UUID cityId){
        if (!surveyContextAvailable() || chiefSurvey.active() || !(entity.getWorld() instanceof ServerWorld world))
            return null;
        var city = CityRegistryState.get(world).residentOwner(id());
        return city != null && city.id().equals(cityId) ? chiefSurvey.capture(city) : null;
    }
    public boolean commitChiefSurveyCapture(dev.zyzy.jev.city.CityChiefSurvey.Capture capture,boolean noCandidate){return chiefSurvey.commit(capture,noCandidate);}
    public boolean assignChiefSurvey(UUID cityId, dev.zyzy.jev.city.CityChiefSurvey.Target selected) {
        if (!surveyContextAvailable() || !(entity.getWorld() instanceof ServerWorld world)) return false;
        var city = CityRegistryState.get(world).residentOwner(id());
        return city != null && city.id().equals(cityId) && chiefSurvey.start(city, selected);
    }
    public boolean assignChiefSurvey(UUID cityId,dev.zyzy.jev.city.CityChiefSurvey.Target selected,UUID token) {
        if(!surveyContextAvailable()||!(entity.getWorld() instanceof ServerWorld world))return false;
        var city=CityRegistryState.get(world).residentOwner(id());
        return city!=null&&city.id().equals(cityId)&&chiefSurvey.start(city,selected,token);
    }
    public dev.zyzy.jev.city.CityChiefSurvey.Completion chiefSurveyCompletion(UUID token){return chiefSurvey.completion(token);}
    public boolean chiefSurveyMoved(UUID token){return chiefSurvey.moved(token);}
    public void cancelChiefSurvey(UUID token,String reason){chiefSurvey.cancel(token,reason);}
    public boolean chiefSurveyActive() { return chiefSurvey.active(); }
    public void cancelChiefSurvey() { chiefSurvey.cancel("stopped"); }
    public UUID id() { return entity.getUuid(); }
    public boolean eligible() {
        if(waterSurvivalRequired())return false;
        return entity.isAlive() && !entity.isRemoved()
                && purchaseToken == null
                && (successionOffer!=null&&successionOfferValid()
                    ||publicContact.active() && contactContext()
                    || childApproach.active() && childContextEligible()
                    || childApproachRequested && childContextEligible() && childApproach.observe()!=null
                    || childChoiceRequested && childContextEligible() && childChoice.observe()!=null
                    || foodPlanOffer!=null&&foodPlanContext()
                    || privateSeedOffer!=null&&privateSeedOfferValid()
                    || foodRequestOffer!=null&&personalRequestFacts()!=null
                    || contactOffer!=null&&contactOfferValid()
                    || publicWorkOffer != null && publicWorkValid(publicWorkOffer)
                    || foodEligible() || active && danger() || routineAction != Action.IDLE && !danger() && routineSiteValid(routineAction));
    }

    public void tick() {
        if (entity.getWorld().isClient || entity.getServer() == null) return;
        if (!entity.isAlive() || entity.isRemoved()) {
            stop();
            return;
        }
        invalidateLegacyScope();
        foodPickup.pollTransaction();
        observeActualFoodResults();
        wood.validate();tools.validate();
        validatePublicContact();observeContactProgress();observeSuccessionProgress();
        if(personalFoodChoiceBusy()&&!JevServerService.get(entity.getServer()).canContinueVillagerChoice())
            fallback("jev-personal-choice-unavailable");
        if(successionOffer!=null&&!successionOfferValid())finishSuccessionChoice(true);
        if(foodPlanOffer!=null&&!foodPlanContext())finishFoodPlan(true);
        if(foodRequestOffer!=null&&personalRequestFacts()==null)finishFoodRequest(true);
        if(privateSeedOffer!=null&&!privateSeedOfferValid())finishPrivateSeedChoice(true);
        childChoice.pollTransaction();
        if(waterSurvivalRequired()){releaseWaterNavigation();return;}
        if(entity.getWorld() instanceof ServerWorld noticeWorld&&dev.zyzy.jev.city.economy.EmeraldLaborService.noticeChoiceBusy(noticeWorld,id())&&!danger())return;
        if (publicWorkOffer != null) {
            if (danger()) releasePublicWork("danger");
            else if (tickPublicWork()) return;
        }
        if(breadOrder!=null) {
            if(danger())releaseBread("danger");
            else {tickBread();return;}
        }
        if (enterpriseJob != null) {
            if (danger()) releaseEnterpriseWork("danger");
            else { tickEnterpriseWork(); return; }
        }
        if (!danger()) {
            if (active) stop();
            dev.zyzy.jev.city.CityFoodKnowledge.report(entity);
            if (purchaseToken != null) {
                chiefSurvey.cancel("unavailable");
                tickPurchaseApproach();
                return;
            }
            boolean foodAllowed=!entity.isAiDisabled()&&!entity.isBaby()&&!entity.isSleeping()&&!entity.hasCustomer()
                    &&buildAnchor==null&&farmCrop==null&&breadOrder==null&&storeBarrel==null;
            if(!foodAllowed) {
                cancelChildApproach("higher-priority-state");
                cancelChildChoice("higher-priority-state");
                cancelFood("higher-priority-state");
            } else if(publicContact.active()) {
                publicContact.tick(contactContext());observeContactProgress();observeSuccessionProgress();return;
            } else if(tickSuccessionChoice()) {
                return;
            } else if(tickPrivateSeedChoice()) {
                if(privateSeedOffer.work()!=null){
                    tickRoutine();
                    if(privateSeedOffer!=null&&!privateSeedOfferValid())finishPrivateSeedChoice(true);
                }
                return;
            } else if(tickPersonalFoodPlan()) {
                return;
            } else if(tickPersonalPublicRequest()) {
                return;
            } else if(tickPublicContactChoice()) {
                return;
            } else if(childChoice.pending()) {
                if(chiefId==null) { chiefSurvey.cancel("food-priority"); return; }
            } else if ((childApproach.active() || childApproachRequested) && tickChildApproach()) {
                chiefSurvey.cancel("food-priority"); return;
            } else if(tickChildChoice() || tickFood() || tickChildApproach()) {
                chiefSurvey.cancel("food-priority"); return;
            }
            if (chiefSurvey.active() && chiefSurvey.tick(surveyContextAvailable())) return;
            if((tools.pending()||tools.active())&&tools.tick(toolFacts()))return;
            if(wood.tick(woodFacts())||wood.pending())return;
            if(tools.tick(toolFacts()))return;
            if (buildAnchor != null) {
                tickBuild();
                return;
            }
            if (farmCrop != null) {
                tickFarm();
                return;
            }
            if (storeBarrel != null) {
                tickStore();
                return;
            }
            tickRoutine();
            return;
        }
        if (buildAnchor != null) releaseBuild("danger");
        chiefSurvey.cancel("unavailable");
        if (purchaseToken != null) releasePurchaseApproach("danger");
        cancelChildApproach("danger");
        cancelChildChoice("danger");
        cancelFood("danger");
        if (farmCrop != null) releaseFarm("danger");
        if (storeBarrel != null) releaseStore("danger");
        if (routineAction != Action.IDLE) releaseRoutine();
        if (!active) {
            active = true;
            generation++;
            nextDecisionTick = 0;
            dangerApproved = false;
            dangerRequested = false;
            dangerChoiceWait = retireChoice(dangerChoiceWait);
            dangerRetryTick = 0;
        }
        UUID currentHostile = currentHostileId();
        if (!Objects.equals(currentHostile, hostileId)) {
            hostileId = currentHostile;
            generation++;
            JevServerService.get(entity.getServer()).cancel(id());
            releaseWalkTarget();
            dangerApproved = false;
            dangerRequested = false;
            dangerChoiceWait = retireChoice(dangerChoiceWait);
            modelIntentUntil = 0;
            nextDecisionTick = 0;
        }
        long now = entity.getWorld().getTime();
        if (now >= nextDecisionTick) {
            VillagerObservation fresh = capture();
            if (observation != null && (fresh.recentlyHurt() != observation.recentlyHurt()
                    || fresh.homeKnown() != observation.homeKnown()
                    || !Objects.equals(dangerHomeSite, routineSite(Action.GO_HOME)))) {
                generation++;
                JevServerService.get(entity.getServer()).cancel(id());
                modelIntentUntil = 0;
                releaseWalkTarget();
                dangerApproved = false;
                dangerRequested = false;
                dangerChoiceWait = retireChoice(dangerChoiceWait);
            }
            dangerHomeSite = routineSite(Action.GO_HOME);
            observation = fresh;
            if (!JevServerService.get(entity.getServer()).remoteRequired() && now >= modelIntentUntil) {
                homeDestination = reachableHome();
                select(rule(fresh), "rule-based");
                error = "none";
            }
            nextDecisionTick = now + 20;
        }
        var service = JevServerService.get(entity.getServer());
        if (service.remoteRequired()) {
            if (dangerApproved && remoteWorld != entity.getWorld()) waitDanger("world-changed", 200);
            if (dangerApproved && !Objects.equals(dangerHomeSite, routineSite(Action.GO_HOME)))
                waitDanger("home-changed", 200);
            if (dangerApproved && now >= modelIntentUntil) waitDanger("intent-complete", 0);
            if (dangerRequested) {
                String waitError = choiceExpiry(dangerChoiceWait, now, System.nanoTime(), "choice-wait-expired");
                if (waitError != null) waitDanger(waitError, 200);
            }
            if (!dangerApproved) {
                releaseWalkTarget();
                action = Action.IDLE;
                provider = "waiting-jev";
                if (!dangerRequested && now >= dangerRetryTick) {
                    dangerRequested = true;
                    dangerChoiceWait = new JevChoiceWait(now, System.nanoTime());
                    service.register(this);
                }
                return;
            }
        }
        execute();
        checkMovement();
    }

    /** Identity changes invalidate only old chief orders; city orders retain their own live scope checks. */
    private void invalidateLegacyScope() {
        if (!(entity.getWorld() instanceof ServerWorld world)) return;
        boolean work=chiefId!=null;
        boolean store=storeBarrel!=null&&storeCityId==null;
        boolean farm=farmCrop!=null&&farmCityId==null;
        boolean build=buildAnchor!=null;
        if (!work&&!store&&!farm&&!build) return;
        var registry=CityRegistryState.get(world);
        boolean workerChanged=!registry.writable()||registry.residentOwner(entity.getUuid())!=null;
        if (work&&(workerChanged||registry.residentOwner(chiefId)!=null)) releaseRoutine();
        if (store&&(workerChanged||registry.residentOwner(storeChiefId)!=null)) releaseStore("scope-changed");
        if (farm&&(workerChanged||registry.residentOwner(farmChiefId)!=null)) releaseFarm("scope-changed");
        if (build&&(workerChanged||registry.residentOwner(buildChiefId)!=null)) releaseBuild("scope-changed");
    }

    private boolean childContextEligible() {
        return entity.isAlive() && !entity.isRemoved() && !danger() && !entity.isAiDisabled() && !entity.isBaby()
                && !entity.isSleeping() && !entity.hasCustomer() && chiefId==null
                && purchaseToken == null
                && buildAnchor==null && farmCrop==null && breadOrder==null && storeBarrel==null && !foodPickup.active();
    }

    /** Retire vanilla walking only while this actor's exact finite choice awaits a fresh reply. */
    public void coordinateChildChoiceNavigation() {
        if(childContextEligible()&&enterpriseJob==null&&!active&&cityOrderIdle()&&!foodTracked&&!foodRequested
                &&!childApproachRequested&&!childApproach.active()&&!childChoiceRequested&&!routineRequested) {
            dev.zyzy.jev.city.economy.EmeraldEnterpriseInquiry.coordinateNavigation(entity);
            // A short conversation can interrupt a step, never an owned route or a safety response.
            // Preserve the path and WALK_TARGET so a reply, timeout or refusal releases movement immediately.
            if(entity.getWorld() instanceof ServerWorld w&&entity.isOnGround()&&!entity.hasVehicle()
                    &&!entity.isTouchingWater()&&!entity.isInLava()&&!wood.active()&&!tools.active()
                    &&dev.zyzy.jev.city.economy.EmeraldLaborService.awaitingFoodReply(w,entity))
                ChildChoiceNavigation.skipMovementInput(entity);
        }
        coordinateChildApproachWait();
        if (!(entity.getWorld() instanceof ServerWorld world) || entity.getServer()==null
                || !entity.getServer().isOnThread() || world.getEntity(id())!=entity
                || !childChoiceRequested || childChoiceOffer==null
                || remoteWorld!=world || generation!=lastChildOfferGeneration
                || !childChoiceOffer.observation().entityId().equals(id())
                || childChoiceOffer.observation().tick()!=lastChildOfferTick
                || !JevServerService.get(entity.getServer()).remoteRequired() || !childContextEligible()
                || childChoiceWait==null || !childChoiceWait.replyFresh(world.getTime(),System.nanoTime())) return;
        ChildChoiceNavigation.pause(entity);
        childNavigationPauses++;
        lastChildNavigationPauseTick=world.getTime();
        lastChildNavigationPauseGeneration=generation;
    }

    /** Only a fresh HTTP wait is coordinated; approved navigation must be free to move. */
    private void coordinateChildApproachWait() {
        if (!(entity.getWorld() instanceof ServerWorld world) || entity.getServer()==null
                || !entity.getServer().isOnThread() || world.getEntity(id())!=entity
                || !childApproachRequested || childApproachOffer==null
                || remoteWorld!=world || generation!=lastApproachOfferGeneration
                || !childApproachOffer.observation().entityId().equals(id())
                || childApproachOffer.observation().tick()!=lastApproachOfferTick
                || !JevServerService.get(entity.getServer()).remoteRequired() || !childContextEligible()
                || childApproachWait==null || !childApproachWait.replyFresh(world.getTime(),System.nanoTime())) return;
        ChildChoiceNavigation.pause(entity);
        approachNavigationPauses++;
    }

    private boolean tickChildApproach() {
        var service=JevServerService.get(entity.getServer());
        if (childApproach.active()) {
            if (!service.remoteRequired() || !childContextEligible()) {
                cancelChildApproach("approach-context-changed"); return false;
            }
            if (childApproach.tick()) return true;
            service.finishVillager(id());
            action=Action.IDLE;
            // Re-enter normal sensing on the next entity Tick; no automatic delivery.
            return true;
        }
        if (childApproachRequested) {
            String expired=choiceExpiry(childApproachWait,entity.getWorld().getTime(),System.nanoTime(),"approach-choice-wait-expired");
            if (expired!=null) {rejectChildApproach(expired);return true;}
            if (!childContextEligible() || childApproach.observe()==null) {
                rejectChildApproach("approach-candidate-unavailable");return true;
            }
            return true;
        }
        if (!service.remoteRequired() || !childContextEligible() || childChoice.pending() || childChoiceRequested
                || childChoice.decisionDeferred(entity.getWorld().getTime())) return false;
        var offered=childApproach.observe();
        if (offered==null) return false;
        releaseRoutine();generation++;remoteWorld=null;
        childApproachOffer=offered;childApproachRequested=true;
        childApproachWait=new JevChoiceWait(entity.getWorld().getTime(),System.nanoTime());
        childApproachRegistrations++;action=Action.IDLE;provider="waiting-jev";
        service.register(this);return true;
    }

    private void finishChildApproachChoice(boolean navigating) {
        childApproachWait=retireChoice(childApproachWait);
        if (!childApproachRequested && childApproachOffer==null) return;
        childApproachRequested=false;childApproachOffer=null;generation++;remoteWorld=null;
        var service=JevServerService.get(entity.getServer());
        if (navigating) service.suspendVillager(id()); else service.finishVillager(id());
        action=Action.IDLE;
    }
    private void rejectChildApproach(String reason) {
        childApproachRejected++;childApproach.defer(200,reason);
        finishChildApproachChoice(false);error=reason;provider="waiting-jev";
    }
    private void cancelChildApproach(String reason) {
        boolean wasNavigating=childApproach.active();
        childApproach.cancel(reason);finishChildApproachChoice(false);
        if (wasNavigating && entity.getServer()!=null) {
            generation++;remoteWorld=null;JevServerService.get(entity.getServer()).finishVillager(id());
            action=Action.IDLE;
        }
    }

    private boolean tickChildChoice() {
        // A received choice creates a map-owned durable obligation. Transport,
        // mode and controller cancellation cannot cancel or re-dispatch it.
        if(childChoice.pending()) return true;
        var service=JevServerService.get(entity.getServer());
        if(childChoiceRequested) {
            String expired=choiceExpiry(childChoiceWait,entity.getWorld().getTime(),System.nanoTime(),"child-choice-wait-expired");
            if(expired!=null) {rejectChildChoice(expired);return true;}
            if(!childContextEligible() || childChoice.observe()==null) {
                rejectChildChoice("child-choice-candidate-unavailable");return true;
            }
            return true;
        }
        if(!service.remoteRequired() || !childContextEligible()) return false;
        var offered=childChoice.observe();
        if(offered==null) return false;
        releaseRoutine();
        generation++;remoteWorld=null;
        childChoiceOffer=offered;childChoiceRequested=true;
        childChoiceWait=new JevChoiceWait(entity.getWorld().getTime(),System.nanoTime());
        childChoiceRegistrations++;action=Action.IDLE;provider="waiting-jev";
        service.register(this);
        return true;
    }
    private void finishChildChoice() {
        childChoiceWait=retireChoice(childChoiceWait);
        if(!childChoiceRequested && childChoiceOffer==null) return;
        childChoiceRequested=false;childChoiceOffer=null;generation++;remoteWorld=null;
        JevServerService.get(entity.getServer()).finishVillager(id());
        action=Action.IDLE;
    }
    private void rejectChildChoice(String reason) {
        childChoiceRejected++;childChoice.defer(200,reason);finishChildChoice();
        error=reason;provider="waiting-jev";
    }
    private void cancelChildChoice(String reason) {
        if(!childChoiceRequested && childChoiceOffer==null) return;
        childChoice.defer(200,reason);finishChildChoice();
    }
    private boolean foodEligible() {
        return entity.isAlive()&&!entity.isRemoved()&&foodPickup.active()&&!danger()&&!entity.isAiDisabled()&&!entity.isBaby()
            &&!entity.isSleeping()&&!entity.hasCustomer()&&buildAnchor==null&&farmCrop==null&&breadOrder==null&&storeBarrel==null&&foodPickup.observe()!=null;
    }
    private boolean tickFood() {
        var service=JevServerService.get(entity.getServer());
        boolean requireRemote=service.foodRemoteRequired();
        if (foodTracked && foodRequested && !foodApproved) {
            String waitError = choiceExpiry(foodChoiceWait, entity.getWorld().getTime(), System.nanoTime(),
                    "food-choice-wait-expired");
            if (waitError != null) fallback(waitError);
        }
        foodPickup.provider(foodApproved?provider:requireRemote?"waiting-jev":"rule-based");
        foodPickup.generation(generation);
        // Establish the new controller generation before requesting any durable transfer.
        boolean claimed=foodPickup.tick(foodTracked&&(!requireRemote||foodApproved));
        if(foodPickup.active()&&!foodTracked) {
            releaseRoutine();
            foodTracked=true;foodRequested=false;foodApproved=false;generation++;
            action=Action.FETCH_FOOD;provider=requireRemote?"waiting-jev":"rule-based";
        }
        // A rule intent may already be travelling when the server enables Jev. Register
        // that candidate once, and measure the wait from registration rather than its rule start.
        if(foodTracked&&foodPickup.active()&&requireRemote
                &&!foodRequested&&!foodApproved) {
            var offeredFood=foodPickup.observe();
            if(offeredFood!=null&&personalFoodPlan().declined(refusedFoodKey(offeredFood))){foodPickup.defer(200,"already-declined");finishFood();return false;}
            generation++;remoteWorld=null;
            service.cancel(id());
            foodRequested=true;
            foodChoiceWait = new JevChoiceWait(entity.getWorld().getTime(), System.nanoTime());
            foodRemoteRegistrations++;
            service.register(this);
        }
        if(foodTracked&&!foodPickup.active())finishFood();
        return claimed;
    }
    private void finishFood() {
        foodChoiceWait = retireChoice(foodChoiceWait);
        if(!foodTracked)return;
        foodTracked=false;foodRequested=false;foodApproved=false;generation++;remoteWorld=null;
        JevServerService.get(entity.getServer()).finishVillager(id());
        action=Action.IDLE;
    }
    private void cancelFood(String reason) {foodPickup.cancel(reason);finishFood();}

    /** Candidate observation never installs navigation before the selected mode authorizes execution. */
    private void tickRoutine() {
        long now = entity.getWorld().getTime();
        if (entity.isAiDisabled() || entity.isBaby() || entity.isSleeping() || entity.hasCustomer()) {
            releaseRoutine();
            return;
        }
        if (chiefId != null && !chiefStillValid()) releaseRoutine();
        var jev = JevServerService.get(entity.getServer());
        boolean requireRemote = jev.remoteRequired();
        Action scheduled = scheduledRoutine();
        if (routineAction != Action.IDLE) {
            if (scheduled != routineAction || !routineSiteValid(routineAction)
                    || !Objects.equals(routineBoundSite, routineSite(routineAction))
                    || (chiefId == null && routineApproved && remoteWorld != entity.getWorld())
                    || ((chiefId != null || routineApproved || !requireRemote) && now >= routineUntil)) {
                releaseRoutine();
                nextRoutineTick = now + 40;
            } else if (routineDestination != null && entity.getPos().squaredDistanceTo(Vec3d.ofCenter(routineDestination)) <= 4) {
                checkRoutineMovement();
                releaseRoutine();
                nextRoutineTick = now + 80;
            } else {
                if (chiefId == null && requireRemote && !routineApproved) {
                    if (!jev.canContinueVillagerChoice() || !routineRequested && !jev.canQueueVillagerChoice()) {
                        releaseRoutine();
                        return;
                    }
                    releaseWalkTarget();
                    action = Action.IDLE;
                    provider = "waiting-jev";
                    if (!routineRequested) {
                        routineRequested = true;
                        routineChoiceWait = new JevChoiceWait(now, System.nanoTime());
                        jev.register(this);
                    } else {
                        String waitError = choiceExpiry(routineChoiceWait, now, System.nanoTime(),
                                "routine-choice-wait-expired");
                        if (waitError != null) fallback(waitError);
                    }
                    return;
                }
                executeRoutine();
                checkRoutineMovement();
                return;
            }
        }
        if (now < nextRoutineTick || scheduled == Action.IDLE || requireRemote && !jev.canQueueVillagerChoice()) return;
        if (VillageChiefService.get(entity.getServer()).managesWorker(entity)) return;
        if (lastRemoteRoutineDeclined && routineAlreadyRequested(scheduled)
                && requireRemote) return;
        nextRoutineTick = now + 40;
        BlockPos destination = reachableRoutineSite(scheduled);
        if (destination == null) return;
        routineAction = scheduled;
        generation++;
        lastRoutineAction = scheduled;
        routineDestination = destination;
        routineBoundSite = routineSite(scheduled);
        routineStart = entity.getPos();
        routineApproved = false;
        routineRequested = requireRemote;
        routineChoiceWait = requireRemote ? new JevChoiceWait(now, System.nanoTime()) : null;
        routineAwaitingMovement = !requireRemote;
        routineUntil = requireRemote ? 0 : now + 120;
        action = requireRemote ? Action.IDLE : scheduled;
        provider = requireRemote ? "waiting-jev" : "rule-based";
        if (requireRemote) jev.register(this);
        else { routineApplied++; executeRoutine(); }
    }

    private Action scheduledRoutine() {
        var brain = entity.getBrain();
        Activity scheduled = brain.getSchedule().getActivityForTime(
                (int) (entity.getWorld().getTimeOfDay() % 24000L));
        // A raid, panic or hide activity can supersede the clock even when no hostile is currently visible.
        if (!brain.hasActivity(scheduled)) return Action.IDLE;
        if (scheduled == Activity.WORK && brain.hasMemoryModule(MemoryModuleType.JOB_SITE))
            return Action.WORK;
        if (scheduled == Activity.REST && brain.hasMemoryModule(MemoryModuleType.HOME))
            return Action.GO_HOME;
        return Action.IDLE;
    }

    private boolean routineSiteValid(Action next) {
        if (!(entity.getWorld() instanceof ServerWorld world)) return false;
        var type = next == Action.WORK ? MemoryModuleType.JOB_SITE : MemoryModuleType.HOME;
        GlobalPos site = entity.getBrain().getOptionalRegisteredMemory(type).orElse(null);
        if (site == null || !site.dimension().equals(world.getRegistryKey()) || !world.isChunkLoaded(site.pos()))
            return false;
        return next == Action.WORK
                ? world.getPointOfInterestStorage().test(site.pos(), entity.getVillagerData().getProfession().heldWorkstation())
                : world.getPointOfInterestStorage().hasTypeAt(PointOfInterestTypes.HOME, site.pos());
    }

    private GlobalPos routineSite(Action next) {
        return entity.getBrain().getOptionalRegisteredMemory(
                next == Action.WORK ? MemoryModuleType.JOB_SITE : MemoryModuleType.HOME).orElse(null);
    }

    private boolean routineAlreadyRequested(Action next) {
        return next == lastRemoteRoutineAction
                && entity.getWorld().getTimeOfDay() / 24000L == lastRemoteRoutineDay
                && Objects.equals(routineSite(next), lastRemoteRoutineSite);
    }

    private BlockPos reachableRoutineSite(Action next) {
        if (!routineSiteValid(next)) return null;
        GlobalPos site = entity.getBrain().getOptionalRegisteredMemory(
                next == Action.WORK ? MemoryModuleType.JOB_SITE : MemoryModuleType.HOME).orElseThrow();
        if (site.pos().getSquaredDistance(entity.getPos()) <= 16) return null;
        BlockPos best = null;
        double bestDistance = Double.POSITIVE_INFINITY;
        for (int[] offset : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            BlockPos stand = site.pos().add(offset[0], 0, offset[1]);
            Path path = entity.getNavigation().findPathTo(stand, 0);
            if (path == null || !path.reachesTarget()) continue;
            double distance = stand.getSquaredDistance(entity.getPos());
            if (distance < bestDistance) { best = stand; bestDistance = distance; }
        }
        return best;
    }

    private void executeRoutine() {
        if (routineDestination == null) return;
        var brain = entity.getBrain();
        if (ownedWalkTarget == null || brain.getOptionalRegisteredMemory(MemoryModuleType.WALK_TARGET).orElse(null) != ownedWalkTarget) {
            ownedWalkTarget = new WalkTarget(routineDestination, 0.5f, 1);
            brain.remember(MemoryModuleType.WALK_TARGET, ownedWalkTarget);
        }
        if (entity.getNavigation().isIdle() || entity.age % 20 == 0)
            entity.getNavigation().startMovingTo(routineDestination.getX() + 0.5,
                    routineDestination.getY(), routineDestination.getZ() + 0.5, 0.5);
    }

    private boolean destinationReachable(BlockPos destination) {
        if (destination == null || !entity.getWorld().isChunkLoaded(destination)) return false;
        Path path = entity.getNavigation().findPathTo(destination, 0);
        return path != null && path.reachesTarget();
    }

    private void checkRoutineMovement() {
        if (!routineAwaitingMovement || routineStart == null || routineDestination == null) return;
        if (ownedWalkTarget == null || entity.getBrain()
                .getOptionalRegisteredMemory(MemoryModuleType.WALK_TARGET).orElse(null) != ownedWalkTarget) return;
        Vec3d target = Vec3d.ofCenter(routineDestination);
        if (entity.getPos().squaredDistanceTo(target) < routineStart.squaredDistanceTo(target) - 1) {
            routineAwaitingMovement = false;
            routineExecuted++;
            if (chiefAwaitingMovement) {
                chiefAwaitingMovement = false;
                chiefExecuted++;
            }
            if (routineModelAwaiting) {
                routineModelAwaiting = false;
                executed++;
            }
        }
    }

    private void releaseRoutine() {
        routineChoiceWait = retireChoice(routineChoiceWait);
        if (routineAction == Action.IDLE) return;
        if (chiefId != null && entity.getServer() != null)
            VillageChiefService.get(entity.getServer()).releaseOrder(this);
        releaseWalkTarget();
        routineAction = Action.IDLE;
        generation++;
        routineDestination = null;
        routineStart = null;
        routineAwaitingMovement = false;
        routineModelAwaiting = false;
        routineApproved = false;
        routineRequested = false;
        routineBoundSite = null;
        chiefId = null;
        chiefAwaitingMovement = false;
        chiefRemoteOrder = false;
        action = Action.IDLE;
        provider = "vanilla";
        remoteWorld = null;
        if (entity.getServer() != null) JevServerService.get(entity.getServer()).finishVillager(id());
        error = "none";
    }

    public boolean canChiefWork() {
        return entity.getWorld() instanceof ServerWorld && entity.isAlive() && !entity.isRemoved()
                && !chiefSurvey.active() && !publicContactBusy()
                && purchaseToken == null
                && !entity.isAiDisabled() && !entity.isBaby() && !entity.isSleeping()
                && !entity.hasCustomer() && !danger() && routineAction == Action.IDLE
                && storeBarrel == null && farmCrop == null && breadOrder==null && buildAnchor == null && !childChoice.pending()
                && scheduledRoutine() == Action.WORK && reachableRoutineSite(Action.WORK) != null;
    }

    /** Trading is still vanilla player interaction; the chief only recommends a current offer. */
    public boolean canChiefTrade(net.minecraft.entity.player.PlayerEntity player) {
        return entity.getWorld() instanceof ServerWorld && entity.isAlive() && !entity.isRemoved()
                && purchaseToken == null
                && !entity.isAiDisabled() && !entity.isBaby() && !entity.isSleeping()
                && (entity.getCustomer() == null || entity.getCustomer() == player)
                && !danger() && routineAction == Action.IDLE && storeBarrel == null
                && farmCrop == null && breadOrder==null && buildAnchor == null && scheduledRoutine() == Action.WORK
                && entity.getBrain().hasMemoryModule(MemoryModuleType.JOB_SITE);
    }

    /** Explicit player consent releases a lower-priority commute, without touching cargo or construction. */
    public boolean prepareChiefTrade(net.minecraft.entity.player.PlayerEntity player) {
        if (entity.getWorld() instanceof ServerWorld world && entity.isAlive() && !entity.isRemoved()
                && !entity.isAiDisabled() && !entity.isBaby() && !entity.isSleeping()
                && !entity.hasCustomer() && !danger() && scheduledRoutine() == Action.WORK
                && entity.getBrain().hasMemoryModule(MemoryModuleType.JOB_SITE)
                && entity.squaredDistanceTo(player) <= 8 * 8 && routineAction == Action.WORK) {
            releaseRoutine();
            nextRoutineTick = world.getTime() + 200;
            return true;
        }
        return false;
    }

    /** The chief cannot create a job site or choose coordinates; this uses the B1 route. */
    public boolean assignChiefWork(UUID leader, String source) {
        if (!canChiefWork() || !(entity.getWorld() instanceof ServerWorld world)) return false;
        var chief = world.getEntity(leader);
        if (!(chief instanceof VillagerEntity villager) || !villager.isAlive()
                || !villager.getCommandTags().contains(VillageChiefService.CHIEF_TAG)
                || villager.squaredDistanceTo(entity) > 24 * 24) return false;
        BlockPos destination = reachableRoutineSite(Action.WORK);
        if (destination == null) return false;
        cancelChildApproach("chief-work-preemption");
        cancelChildChoice("chief-work-preemption");
        long now = world.getTime();
        routineAction = Action.WORK;
        chiefId = leader;
        generation++;
        lastRoutineAction = Action.WORK;
        routineDestination = destination;
        routineBoundSite = routineSite(Action.WORK);
        routineApproved = false;
        routineRequested = false;
        routineChoiceWait = retireChoice(routineChoiceWait);
        routineStart = entity.getPos();
        routineAwaitingMovement = true;
        chiefAwaitingMovement = true;
        chiefRemoteOrder = source.startsWith("deepseek-");
        routineUntil = now + 240;
        routineApplied++;
        chiefAccepted++;
        action = Action.WORK;
        provider = "chief-" + source;
        VillageChiefService.get(entity.getServer()).registerOrder(this);
        executeRoutine();
        return true;
    }

    /** A target chunk can unload while the worker's own entity is not ticking. */
    public void onChiefChunkUnload(ServerWorld world, ChunkPos chunk) {
        if (entity.getWorld() != world) return;
        long key = chunk.toLong();
        if (publicWorkOffer != null && (ChunkPos.toLong(publicWorkOffer.store()) == key
                || publicWorkOffer.crop() != null && ChunkPos.toLong(publicWorkOffer.crop()) == key))
            releasePublicWork("chunk-unloaded");
        if(breadOrder!=null&&(ChunkPos.toLong(breadOrder.candidate().workstation().pos())==key
                ||ChunkPos.toLong(breadOrder.destination())==key))releaseBread("chunk-unloaded");
        if (purchaseToken != null && (ChunkPos.toLong(purchaseBarrel) == key
                || ChunkPos.toLong(purchaseDestination) == key)) releasePurchaseApproach("unavailable", "chunk-unloaded");
        if (buildAnchor != null && (ChunkPos.toLong(buildStore) == key
                || ChunkPos.toLong(buildAnchor) == key
                || ChunkPos.toLong(buildAnchor.east(1)) == key
                || ChunkPos.toLong(buildAnchor.east(2)) == key)) {
            releaseBuild("chunk-unloaded");
        } else if (farmCrop != null && (ChunkPos.toLong(farmCrop) == key
                || ChunkPos.toLong(farmStore) == key)) {
            releaseFarm("chunk-unloaded");
        } else if (storeBarrel != null && ChunkPos.toLong(storeBarrel) == key) {
            releaseStore("chunk-unloaded");
        } else if (chiefId != null && routineAction == Action.WORK) {
            GlobalPos site = routineSite(Action.WORK);
            if ((routineDestination != null && ChunkPos.toLong(routineDestination) == key)
                    || (site != null && ChunkPos.toLong(site.pos()) == key))
                releaseRoutine();
        }
    }

    public void onChiefUnavailable(UUID leader) {
        if (publicWorkOffer != null && leader.equals(publicWorkOffer.leader())) releasePublicWork("chief-unavailable");
        if(breadOrder!=null&&leader.equals(breadOrder.leader()))releaseBread("chief-unavailable");
        if (leader.equals(purchaseChiefId)) releasePurchaseApproach("unavailable", "chief-unavailable");
        if (leader.equals(buildChiefId)) releaseBuild("chief-unavailable");
        else if (leader.equals(farmChiefId)) releaseFarm("chief-unavailable");
        else if (leader.equals(storeChiefId)) releaseStore("chief-unavailable");
        else if (leader.equals(chiefId)) releaseRoutine();
    }

    private boolean chiefStillValid() {
        if (!(entity.getWorld() instanceof ServerWorld world)) return false;
        var chief = world.getEntity(chiefId);
        return chief instanceof VillagerEntity villager && villager.isAlive()
                && villager.getCommandTags().contains(VillageChiefService.CHIEF_TAG)
                && (!chiefRemoteOrder || VillageChiefService.get(entity.getServer()).remoteMode())
                && villager.squaredDistanceTo(entity) <= 24 * 24;
    }

    public int chiefStoreSlot(BlockPos barrelPos) {
        if (!(entity.getWorld() instanceof ServerWorld world) || !entity.isAlive() || entity.isRemoved()
                || purchaseToken != null
                || entity.isAiDisabled() || entity.isBaby() || entity.isSleeping() || entity.hasCustomer()
                || danger() || routineAction != Action.IDLE || storeBarrel != null
                || farmCrop != null || breadOrder!=null || buildAnchor != null
                || !world.isChunkLoaded(barrelPos)) {
            lastStoreResult = "ineligible-state";
            return -1;
        }
        Activity scheduled = entity.getBrain().getSchedule().getActivityForTime(
                (int) (world.getTimeOfDay() % 24000L));
        if (scheduled != Activity.MEET && scheduled != Activity.WORK) {
            lastStoreResult = "ineligible-schedule:" + scheduled;
            return -1;
        }
        if (!(world.getBlockEntity(barrelPos) instanceof BarrelBlockEntity barrel)
                || barrel.getLootTable() != null) {
            lastStoreResult = "ineligible-barrel";
            return -1;
        }
        int slot = VillageStoreTransfer.firstCargoSlot(entity.getInventory(),
                entity.getVillagerData().getProfession() == VillagerProfession.FARMER);
        if (slot < 0) { lastStoreResult = "ineligible-cargo"; return -1; }
        if (!VillageStoreTransfer.hasRoom(barrel, entity.getInventory().getStack(slot))) {
            lastStoreResult = "ineligible-room"; return -1;
        }
        if (reachableStoreSite(barrelPos) == null) {
            lastStoreResult = "ineligible-path"; return -1;
        }
        return slot;
    }

    public boolean assignChiefStore(UUID leader, BlockPos barrelPos, String source) {
        if(childChoice.pending()) return false;
        if (!(entity.getWorld() instanceof ServerWorld world)) return false;
        if (!barrelPos.equals(VillageStoreState.get(world).forChief(leader))) return false;
        var leaderEntity = world.getEntity(leader);
        if (!(leaderEntity instanceof VillagerEntity chief) || !chief.isAlive()
                || !chief.getCommandTags().contains(VillageChiefService.CHIEF_TAG)
                || chief.squaredDistanceTo(entity) > 24 * 24) return false;
        int slot = chiefStoreSlot(barrelPos);
        BlockPos destination = reachableStoreSite(barrelPos);
        if (slot < 0 || destination == null) return false;
        return beginStore(null, leader, barrelPos, slot, destination, source, world, null, 0);
    }

    private boolean cityOrderIdle() { return cityOrderIdle(false); }
    private boolean cityOrderIdle(boolean checkingOwnOffer) {
        if(waterSurvivalRequired())return false;
        return (checkingOwnOffer || publicWorkOffer == null) && cityOrderContextIdle() && routineAction==Action.IDLE;
    }

    private boolean cityOrderContextIdle(){return cityOrderContextIdle(null);}
    private boolean cityOrderContextIdle(Trace trace) {
        return check(trace,"context.alive",entity.isAlive())&&check(trace,"context.notRemoved",!entity.isRemoved())
                &&check(trace,"context.aiEnabled",!entity.isAiDisabled())&&check(trace,"context.adult",!entity.isBaby())
                &&check(trace,"context.personalFoodChoiceIdle",!personalFoodChoiceBusy(trace))
                &&check(trace,"context.surveyIdle",!chiefSurvey.active())&&check(trace,"context.publicContactIdle",!publicContactBusy(trace))
                &&check(trace,"context.purchaseTokenAbsent",purchaseToken==null)&&check(trace,"context.enterpriseJobAbsent",enterpriseJob==null)
                &&check(trace,"context.awake",!entity.isSleeping())&&check(trace,"context.customerAbsent",!entity.hasCustomer())
                &&check(trace,"context.noDanger",!danger())&&check(trace,"context.foodPickupIdle",!foodPickup.active())
                &&check(trace,"context.storeAbsent",storeBarrel==null)&&check(trace,"context.farmAbsent",farmCrop==null)
                &&check(trace,"context.breadAbsent",breadOrder==null)&&check(trace,"context.buildAbsent",buildAnchor==null)&&check(trace,"context.childChoiceIdle",!childChoice.pending());
    }

    /** A later voluntary private job may replace only this resident's own bounded WORK commute. */
    private boolean enterpriseOrderIdle() {
        if(waterSurvivalRequired())return false;
        return publicWorkOffer==null&&cityOrderContextIdle()&&(routineAction==Action.IDLE||canYieldWorkRoutine());
    }

    /** Public E3 may ask a working resident; only a later concrete acceptance permits handoff. */
    private boolean laborOrderIdle(){return laborOrderIdle(null);}
    private boolean laborOrderIdle(Trace trace) {
        if(blocked(trace,"labor.waterSurvival",waterSurvivalRequired()))return false;
        return check(trace,"labor.publicWorkOfferAbsent",publicWorkOffer==null)&&cityOrderContextIdle(trace)&&check(trace,"labor.inactive",!active)&&check(trace,"labor.chiefIdAbsent",chiefId==null)
                &&check(trace,"labor.foodNotTracked",!foodTracked)&&check(trace,"labor.foodNotRequested",!foodRequested)
                &&check(trace,"labor.childApproachIdle",!childApproach.active())&&check(trace,"labor.childApproachNotRequested",!childApproachRequested)&&check(trace,"labor.childChoiceNotRequested",!childChoiceRequested)
                &&check(trace,"labor.routineNotRequested",!routineRequested)&&check(trace,"labor.routineChoiceWaitAbsent",routineChoiceWait==null)
                &&(routineAction==Action.IDLE||canYieldWorkRoutine(trace)
                    &&check(trace,"labor.ownsCommute",dev.zyzy.jev.city.PublicLaborRoutineHandoff.ownsCommute(entity,ownedWalkTarget)));
    }

    private boolean canYieldWorkRoutine(){return canYieldWorkRoutine(null);}
    private boolean canYieldWorkRoutine(Trace trace) {
        if(blocked(trace,"routine.actionNotWORK",routineAction!=Action.WORK)||blocked(trace,"routine.chiefIdPresent",chiefId!=null)
                ||blocked(trace,"routine.chiefRemoteOrder",chiefRemoteOrder)||blocked(trace,"routine.requested",routineRequested)||blocked(trace,"routine.choiceWaitPresent",routineChoiceWait!=null)
                ||blocked(trace,"routine.expired",entity.getWorld().getTime()>=routineUntil)||blocked(trace,"routine.siteInvalid",!routineSiteValid(Action.WORK))
                ||blocked(trace,"routine.boundSiteChanged",!Objects.equals(routineBoundSite,routineSite(Action.WORK))))return false;
        return routineApproved?check(trace,"routine.remoteWorldMatches",remoteWorld==entity.getWorld())
                :check(trace,"routine.serverPresent",entity.getServer()!=null)&&check(trace,"routine.remoteNotRequired",!JevServerService.get(entity.getServer()).remoteRequired());
    }

    /** Only an exact, still-valid own WORK commute may yield to a later voluntary food visit. */
    private boolean publicFoodOrderIdle(Trace trace) {
        if(blocked(trace,"publicFood.waterSurvival",waterSurvivalRequired()))return false;
        return check(trace,"publicFood.publicWorkOfferAbsent",publicWorkOffer==null)&&cityOrderContextIdle(trace)
                &&(routineAction==Action.IDLE||ownsExactWorkCommute(trace));
    }

    private boolean ownsExactWorkCommute() { return ownsExactWorkCommute(null); }
    private boolean ownsExactWorkCommute(Trace trace) {
        if(!canYieldWorkRoutine(trace)||blocked(trace,"routine.destinationAbsent",routineDestination==null)
                ||!check(trace,"routine.ownsCommute",PublicLaborRoutineHandoff.ownsCommute(entity,ownedWalkTarget))
                ||!check(trace,"routine.ownsTarget",routineDestination.equals(ownedWalkTarget.getLookTarget().getBlockPos())))return false;
        var navigation=entity.getNavigation();var path=navigation.getCurrentPath();
        return check(trace,"routine.pathPresent",path!=null)&&check(trace,"routine.pathTarget",routineDestination.equals(path.getTarget()))
                &&check(trace,"routine.navigationTarget",routineDestination.equals(navigation.getTargetPos()));
    }

    private boolean publicFoodInteractionReady(Trace trace) {
        return routineAction!=Action.IDLE||check(trace,"nearby.navigationIdle",entity.getNavigation().isIdle())
                &&!blocked(trace,"nearby.walkTargetPresent",entity.getBrain().hasMemoryModule(MemoryModuleType.WALK_TARGET));
    }

    /** Preview only for the already selected public quote; no walking or inventory mutation. */
    public boolean canPurchaseApproach(UUID cityId, UUID leader, BlockPos barrel) { return canPublicApproach(cityId,leader,barrel,false,null); }
    public boolean canGrantApproach(UUID cityId,UUID leader,BlockPos barrel){return canPublicApproach(cityId,leader,barrel,true,null);}
    /** Return the first failing check from this preview without probing navigation a second time. */
    public String grantApproachBlocker(UUID cityId,UUID leader,BlockPos barrel) {
        var preview=LaborCandidateTrace.preview();
        if(canPublicApproach(cityId,leader,barrel,true,preview))return null;
        return Objects.requireNonNullElse(preview.firstBlocker(),lastPurchasePreview);
    }
    private boolean canPublicApproach(UUID cityId,UUID leader,BlockPos barrel,boolean grant,Trace trace) {
        lastPurchasePreview = "entity"; purchasePreviewPathTests = 0;
        if (!(entity.getWorld() instanceof ServerWorld world) || !purchaseEligible(world, cityId, leader, barrel,grant,trace)) return false;
        if (purchaseNearby(barrel)) { lastPurchasePreview = "nearby"; return publicFoodInteractionReady(trace); }
        return purchaseRoute(world, cityId, barrel) != null;
    }

    /** Only the service's currently approved APPROACH token may install this finite route. */
    public boolean assignPurchaseApproach(UUID token, UUID cityId, UUID leader, BlockPos barrel) {return assignPublicApproach(token,cityId,leader,barrel,false);}
    public boolean assignGrantApproach(UUID token,UUID cityId,UUID leader,BlockPos barrel){return assignPublicApproach(token,cityId,leader,barrel,true);}
    private boolean assignPublicApproach(UUID token,UUID cityId,UUID leader,BlockPos barrel,boolean grant) {
        lastPurchasePreview = "entity"; purchasePreviewPathTests = 0;
        if (!(entity.getWorld() instanceof ServerWorld world) || token == null
                || !purchaseEligible(world, cityId, leader, barrel,grant,null)) return false;
        if (!(grant?dev.zyzy.jev.city.economy.EmeraldLaborService.grantActive(world,token,id(),cityId,leader,barrel)
                :dev.zyzy.jev.city.economy.EmeraldLaborService.purchaseActive(world,token,id(),cityId,leader,barrel))) {
            lastPurchasePreview = "token"; return false;
        }
        boolean nearby = purchaseNearby(barrel);
        if (nearby) lastPurchasePreview = "nearby";
        var route = nearby ? null : purchaseRoute(world, cityId, barrel);
        if (nearby ? !publicFoodInteractionReady(null) : route == null) return false;
        BlockPos destination=nearby?entity.getBlockPos():route.destination();
        BlockPos ownedBarrel=barrel.toImmutable();
        long epoch=CityRegistryState.get(world).knowledgeEpoch(cityId);
        var orders=VillageChiefService.get(world.getServer());
        var ownWork=routineAction==Action.IDLE?null:ownedWalkTarget;
        if(ownWork!=null&&!ownsExactWorkCommute())return false;
        var ownWorkPath=ownWork==null?null:entity.getNavigation().getCurrentPath();
        dev.zyzy.jev.city.PublicLaborRoutineHandoff.Installed installed=null;
        if(nearby) {
            // No route is installed for an actor already at the point. Only its exact own input may retire.
            if(ownWork!=null) {
                dev.zyzy.jev.city.NativeWaterSurvival.releaseExact(entity,ownWork,ownWorkPath);
                releaseRoutine();
            }
        } else {
            installed=dev.zyzy.jev.city.PublicLaborRoutineHandoff.install(entity,destination,
                    path->purchasePathAllowed(world,cityId,path),ownWork,this::releaseRoutine);
            if(installed==null)return false;
        }
        purchaseGrant=grant;
        purchaseToken = token; purchaseCityId = cityId; purchaseChiefId = leader; purchaseWorld = world;
        purchaseBarrel = ownedBarrel; purchaseDestination = destination;
        purchaseAtMarket = false; purchaseStartedTick = world.getTime();
        purchaseUntil = purchaseStartedTick + 200; purchaseStartedNanos = System.nanoTime();
        purchaseKnowledgeEpoch = epoch;
        purchaseAccepted++; lastPurchaseResult = "approaching"; lastPurchaseDiagnostic = "approaching";
        lastPurchaseElapsedTicks = 0; action = Action.IDLE; provider = grant?"jev-public-food-grant":"jev-economy-purchase";
        orders.registerOrder(this);
        if (nearby) { arrivePurchase(); return true; }
        purchaseWalkTarget=installed.walk();purchasePath=installed.path();
        return true;
    }

    public void cancelPurchaseApproach(UUID token) {
        if (token != null && token.equals(purchaseToken)) releasePurchaseApproach("cancelled");
    }

    public boolean canEnterprisePurchase(UUID enterpriseId,UUID operator,long version,BlockPos barrel) {
        lastPurchasePreview="enterprise-entity";purchasePreviewPathTests=0;
        if (!(entity.getWorld() instanceof ServerWorld world)
                || !enterprisePurchaseEligible(world,enterpriseId,operator,version,barrel,true)) return false;
        var e=dev.zyzy.jev.city.economy.EmeraldEnterpriseState.lookup(world).get(enterpriseId);
        return purchaseNearby(barrel)||purchaseRoute(world,e.cityId(),barrel)!=null;
    }
    public boolean assignEnterprisePurchase(UUID token,UUID enterpriseId,UUID operator,long version,BlockPos barrel) {
        lastPurchasePreview="enterprise-entity";purchasePreviewPathTests=0;
        if (!(entity.getWorld() instanceof ServerWorld world)||token==null
                ||!enterprisePurchaseEligible(world,enterpriseId,operator,version,barrel,true))return false;
        lastPurchasePreview="enterprise-token";
        if(!dev.zyzy.jev.city.economy.EmeraldEnterpriseMarket.purchaseActive(world,token,id()))return false;
        var e=dev.zyzy.jev.city.economy.EmeraldEnterpriseState.lookup(world).get(enterpriseId);
        boolean nearby=purchaseNearby(barrel);var route=nearby?null:purchaseRoute(world,e.cityId(),barrel);
        if(!nearby&&route==null)return false;
        entity.getBrain().stopAllTasks(world,entity);
        purchaseEnterprise=enterpriseId;purchaseEnterpriseVersion=version;
        purchaseToken=token;purchaseCityId=e.cityId();purchaseChiefId=operator;purchaseWorld=world;
        purchaseBarrel=barrel.toImmutable();purchaseDestination=nearby?entity.getBlockPos():route.destination();
        purchaseAtMarket=false;purchaseStartedTick=world.getTime();purchaseStartedNanos=System.nanoTime();
        purchaseUntil=purchaseStartedTick+200;purchaseKnowledgeEpoch=CityRegistryState.get(world).knowledgeEpoch(e.cityId());
        purchaseAccepted++;lastPurchaseResult="approaching";lastPurchaseDiagnostic="approaching";
        lastPurchaseElapsedTicks=0;action=Action.IDLE;provider="jev-enterprise-purchase";
        if(nearby){arrivePurchase();return true;}
        purchaseWalkTarget=new WalkTarget(purchaseDestination,0.5f,0);
        entity.getBrain().remember(MemoryModuleType.WALK_TARGET,purchaseWalkTarget);
        try {
            var navigation=entity.getNavigation();navigation.stop();purchasePath=navigation.findPathTo(purchaseDestination,0);
            if(!purchasePathAllowed(world,e.cityId(),purchasePath)||!purchaseDestination.equals(purchasePath.getTarget())
                    ||!purchaseDestination.equals(navigation.getTargetPos())||!navigation.startMovingAlong(purchasePath,0.5)) {
                releasePurchaseApproach("unavailable","start-rejected");return false;
            }
            purchasePath=navigation.getCurrentPath();
            if(!purchasePathAllowed(world,e.cityId(),purchasePath)||!purchaseDestination.equals(purchasePath.getTarget())) {
                releasePurchaseApproach("unavailable","installed-path-rejected");return false;
            }
        }catch(RuntimeException unavailable){releasePurchaseApproach("unavailable","start-exception");return false;}
        return true;
    }
    private boolean enterprisePurchaseEligible(ServerWorld world,UUID enterpriseId,UUID operator,long version,BlockPos barrel,boolean starting) {
        if(waterSurvivalRequired())return false;
        lastPurchasePreview="enterprise-entity";
        if(!world.getServer().isOnThread()||world!=world.getServer().getOverworld()||world.getEntity(id())!=entity
                ||enterpriseId==null||operator==null||barrel==null||!entity.isAlive()||entity.isRemoved()||entity.isAiDisabled()||entity.isBaby()
                ||entity.isSleeping()||entity.hasCustomer()||danger())return false;
        lastPurchasePreview="enterprise-action";
        if(starting&&(!cityOrderIdle()||active||chiefId!=null||foodTracked||foodRequested||childApproach.active()
                ||childApproachRequested||childChoiceRequested||routineRequested))return false;
        lastPurchasePreview="enterprise-definition";
        var state=dev.zyzy.jev.city.economy.EmeraldEnterpriseState.lookup(world);var e=state==null?null:state.get(enterpriseId);
        if(e==null||e.version()!=version||!e.operatorId().equals(operator)||!e.barrel().equals(barrel))return false;
        lastPurchasePreview="enterprise-authority";
        try{dev.zyzy.jev.city.economy.EmeraldEnterpriseState.authorize(world,e,operator);}catch(RuntimeException denied){return false;}
        var city=CityRegistryState.get(world).residentOwner(id());var food=((ResidentFoodAccess)entity).jev$foodState();
        lastPurchasePreview="enterprise-scope";
        if(city==null||!city.id().equals(e.cityId())||!city.allowsEdit(entity.getBlockPos()))return false;
        lastPurchasePreview="enterprise-food-binding";
        if(!food.writable()||!e.cityId().equals(food.city()))return false;
        lastPurchasePreview="enterprise-visible";
        if(!CityFoodScope.visible(world,entity,barrel))return false;
        lastPurchasePreview="enterprise-barrel";
        if(!(new LoadedBlockView(world).getBlockEntity(barrel) instanceof BarrelBlockEntity storage)||storage.getLootTable()!=null)return false;
        lastPurchasePreview="enterprise-guard";
        if(!dev.zyzy.jev.city.durability.FoodInventoryGuard.operationAllowed(entity.getInventory(),storage))return false;
        lastPurchasePreview="enterprise-eligible";return true;
    }
    private boolean purchaseModeCurrent(ServerWorld world) {
        if(purchaseGrant)return dev.zyzy.jev.city.economy.EmeraldLaborService.grantModeAllowed(world,purchaseCityId,id());
        return purchaseEnterprise!=null?enterprisePurchaseEligible(world,purchaseEnterprise,purchaseChiefId,purchaseEnterpriseVersion,purchaseBarrel,false)
                :dev.zyzy.jev.city.economy.EmeraldLaborService.purchaseModeAllowed(world,purchaseCityId,id());
    }
    private boolean purchaseTokenCurrent(ServerWorld world,boolean interaction) {
        if(purchaseGrant)return dev.zyzy.jev.city.economy.EmeraldLaborService.grantActive(world,purchaseToken,id(),interaction);
        if(purchaseEnterprise!=null)return interaction?dev.zyzy.jev.city.economy.EmeraldEnterpriseMarket.interactionActive(world,purchaseToken,id())
                :dev.zyzy.jev.city.economy.EmeraldEnterpriseMarket.purchaseActive(world,purchaseToken,id());
        return interaction?dev.zyzy.jev.city.economy.EmeraldLaborService.purchaseInteractionActive(world,purchaseToken,id())
                :dev.zyzy.jev.city.economy.EmeraldLaborService.purchaseActive(world,purchaseToken,id());
    }

    /** A finite approved movement owns task scheduling, never physics or sensing. */
    public boolean ownsPurchaseNavigation() {
        if(waterSurvivalRequired())return false;
        var world = purchaseWorld;
        return purchaseToken != null && world != null && world.getServer().isOnThread()
                && entity.getWorld() == world && world.getEntity(id()) == entity
                && !entity.isAiDisabled() && !entity.isBaby() && !entity.isSleeping() && !entity.hasCustomer()
                && !danger() && world.getTime() < purchaseUntil
                && System.nanoTime() - purchaseStartedNanos < (purchaseAtMarket ? 20_000_000_000L : 10_000_000_000L)
                && purchaseModeCurrent(world)
                && (purchaseAtMarket
                    ? purchaseTokenCurrent(world,true)
                        && purchaseNearby(purchaseBarrel) && entity.getNavigation().isIdle()
                        && !entity.getBrain().hasMemoryModule(MemoryModuleType.WALK_TARGET)
                    : purchaseTokenCurrent(world,false)
                        && entity.getBrain().getOptionalRegisteredMemory(MemoryModuleType.WALK_TARGET).orElse(null) == purchaseWalkTarget);
    }
    public boolean holdPurchaseTasks(boolean starting) {
        if(waterSurvivalRequired())return false;
        boolean owned=ownsPurchaseNavigation()||ownsEnterpriseWork();
        if(owned){if(starting)purchaseTaskStartsPaused++;else purchaseTaskUpdatesPaused++;}
        return owned;
    }
    public boolean holdPurchaseWalk() {
        if(waterSurvivalRequired())return false;
        boolean owned=ownsPurchaseNavigation()||ownsEnterpriseWork();
        if(owned) purchaseExternalWalksBlocked++;
        return owned;
    }

    private boolean purchaseEligible(ServerWorld world, UUID cityId, UUID leader, BlockPos barrel,boolean grant,Trace trace) {
        lastPurchasePreview = "entity";
        if (!check(trace,"entity.serverThread",world.getServer().isOnThread())
                || !check(trace,"entity.overworld",world == world.getServer().getOverworld())
                || blocked(trace,"entity.barrelMissing",barrel==null) || blocked(trace,"entity.cityMissing",cityId==null)
                || blocked(trace,"entity.leaderMissing",leader==null) || blocked(trace,"entity.replaced",world.getEntity(id())!=entity)) return false;
        lastPurchasePreview = "action";
        if (!publicFoodOrderIdle(trace) || blocked(trace,"action.active",active) || blocked(trace,"action.chiefOrder",chiefId!=null)
                || blocked(trace,"action.foodTracked",foodTracked) || blocked(trace,"action.foodRequested",foodRequested)
                || blocked(trace,"action.childApproach",childApproach.active()) || blocked(trace,"action.childApproachRequested",childApproachRequested)
                || blocked(trace,"action.childChoiceRequested",childChoiceRequested) || blocked(trace,"action.routineRequested",routineRequested)) return false;
        lastPurchasePreview = "mode";
        if (!check(trace,"mode.allowed",grant?dev.zyzy.jev.city.economy.EmeraldLaborService.grantModeAllowed(world,cityId,id())
                :dev.zyzy.jev.city.economy.EmeraldLaborService.purchaseModeAllowed(world, cityId, id()))
                || !check(trace,"mode.enabled",dev.zyzy.jev.city.economy.EmeraldLaborService.enabled(world, cityId))) return false;
        // Preserve CityFoodScope's binding requirement; a new city becomes bound on
        // the normal 20-Tick food update, never by this navigation preview.
        var food = ((ResidentFoodAccess)entity).jev$foodState();
        lastPurchasePreview = "food-city-binding";
        if (!check(trace,"food.writable",food.writable()) || !check(trace,"food.cityMatches",cityId.equals(food.city()))) return false;
        lastPurchasePreview = "scope";
        if (!check(trace,"scope.authorized",CityFoodScope.authorized(world, cityId, leader, entity, barrel, null))) return false;
        lastPurchasePreview = "visible";
        if (!cityAssignmentVisible(world, leader, barrel, null,trace)) return false;
        lastPurchasePreview = "barrel";
        if (!(new LoadedBlockView(world).getBlockEntity(barrel) instanceof BarrelBlockEntity storage)
                || blocked(trace,"barrel.lootTable",storage.getLootTable()!=null)) return false;
        lastPurchasePreview = "guard";
        if (!check(trace,"inventory.operationAllowed",dev.zyzy.jev.city.durability.FoodInventoryGuard.operationAllowed(entity.getInventory(), storage))) return false;
        lastPurchasePreview = "eligible";
        return true;
    }

    private boolean purchaseNearby(BlockPos barrel) {
        return entity.getPos().squaredDistanceTo(Vec3d.ofCenter(barrel)) <= 16;
    }

    private record PurchaseRoute(BlockPos destination) { }
    private PurchaseRoute purchaseRoute(ServerWorld world, UUID cityId, BlockPos barrel) {
        var city = CityRegistryState.get(world).residentOwner(entity.getUuid());
        if (city == null || !city.id().equals(cityId)) { lastPurchasePreview="path-owner-changed"; return null; }
        if (!(entity.getNavigation() instanceof MobNavigation)) {
            lastPurchasePreview = "navigation-type"; return null;
        }
        // Land path nodes describe feet, not the support block. A barrel embedded
        // in the ground needs Y+1; a barrel above ground may be approached at Y.
        var stands = new java.util.ArrayList<BlockPos>(9);
        stands.add(barrel.up());
        for (int[] offset : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            var side = barrel.add(offset[0], 0, offset[1]);
            stands.add(side); stands.add(side.up());
        }
        stands.sort(java.util.Comparator.comparingDouble(pos -> pos.getSquaredDistance(entity.getPos())));
        // Native findPathTo changes currentTarget even without starting movement.
        // Enumerate alternatives on an independent navigator with the actor's flags.
        var preview = new MobNavigation(entity, world);
        var liveNodes = entity.getNavigation().getNodeMaker();
        preview.setCanPathThroughDoors(liveNodes.canOpenDoors());
        preview.setCanEnterOpenDoors(liveNodes.canEnterOpenDoors());
        preview.setCanSwim(liveNodes.canSwim());
        preview.setCanWalkOverFences(liveNodes.canWalkOverFences());
        // 1.21.1 ChunkCache reads FULL chunks with create=false. Reject any actual path
        // node outside loaded city land, instead of treating UNKNOWN as an empty world.
        for (var stand : stands) {
            if (!world.isChunkLoaded(stand) || !city.allowsEdit(stand)) continue;
            purchasePreviewPathTests++;
            var path = preview.findPathTo(stand, 0);
            if (purchasePathAllowed(world, cityId, path) && stands.contains(path.getTarget())) {
                // MobNavigation may move an air/solid input to its actual feet node.
                // The bounded actual target, rather than the input, owns the route.
                lastPurchasePreview = "path-ready"; return new PurchaseRoute(path.getTarget().toImmutable());
            }
        }
        lastPurchasePreview = purchasePreviewPathTests == 0 ? "path-no-loaded-stand" : "path-unavailable";
        return null;
    }

    private boolean purchasePathAllowed(ServerWorld world, UUID cityId, Path path) {
        return purchasePathProblem(world, cityId, path) == null;
    }

    private String purchasePathProblem(ServerWorld world, UUID cityId, Path path) {
        var city = CityRegistryState.get(world).residentOwner(entity.getUuid());
        if (city == null || !city.id().equals(cityId)) return "path-owner-changed";
        if (path == null) return "path-missing";
        if (!path.reachesTarget()) return "path-unreachable";
        for (int node = 0; node < path.getLength(); node++) {
            var pos = path.getNodePos(node);
            if (!world.isChunkLoaded(pos)) return "path-chunk-unloaded";
            if (!city.allowsEdit(pos)) return "path-out-of-scope";
        }
        return null;
    }

    private void tickPurchaseApproach() {
        var world = purchaseWorld;
        String problem;
        if (world == null || entity.getWorld() != world || world.getEntity(id()) != entity
                || entity.isAiDisabled() || entity.isBaby() || entity.isSleeping() || entity.hasCustomer()) problem = "entity-state";
        else if (!purchaseModeCurrent(world)
                || purchaseEnterprise==null&&!dev.zyzy.jev.city.economy.EmeraldLaborService.enabled(world, purchaseCityId)) problem = "mode";
        else if (!purchaseTokenCurrent(world,purchaseAtMarket)) problem = "token";
        else if (purchaseEnterprise==null&&!CityFoodScope.authorized(world, purchaseCityId, purchaseChiefId, entity, purchaseBarrel, null)) problem = "authority";
        else if (purchaseKnowledgeEpoch != CityRegistryState.get(world).knowledgeEpoch(purchaseCityId)) problem = "knowledge-epoch";
        else if (!(new LoadedBlockView(world).getBlockEntity(purchaseBarrel) instanceof BarrelBlockEntity storage)
                || storage.getLootTable() != null) problem = "barrel";
        else if (!dev.zyzy.jev.city.durability.FoodInventoryGuard.operationAllowed(entity.getInventory(), storage)) problem = "inventory-guard";
        else problem = null;
        if (problem != null) { releasePurchaseApproach("unavailable", problem); return; }
        if (world.getTime() >= purchaseUntil || System.nanoTime() - purchaseStartedNanos >= (purchaseAtMarket ? 20_000_000_000L : 10_000_000_000L)) {
            releasePurchaseApproach("timeout"); return;
        }
        if (purchaseAtMarket) {
            if (!purchaseNearby(purchaseBarrel)) releasePurchaseApproach("unavailable", "interaction-distance");
            else if (!entity.getNavigation().isIdle() || entity.getBrain().hasMemoryModule(MemoryModuleType.WALK_TARGET))
                releasePurchaseApproach("unavailable", "interaction-walk-changed");
            return;
        }
        if (purchaseNearby(purchaseBarrel)) { arrivePurchase(); return; }
        var remembered = entity.getBrain().getOptionalRegisteredMemory(MemoryModuleType.WALK_TARGET).orElse(null);
        var currentPath = entity.getNavigation().getCurrentPath();
        if (remembered != purchaseWalkTarget) problem = "walk-target-changed";
        else if (currentPath == null) problem = "path-missing";
        else if (!currentPath.getTarget().equals(purchaseDestination)) problem = "path-target-changed";
        else if ((problem = purchasePathProblem(world, purchaseCityId, currentPath)) == null
                && entity.getNavigation().isIdle()) problem = "navigation-idle";
        if (problem != null) { releasePurchaseApproach("unavailable", problem); return; }
        // The Brain may recalculate this same owned WalkTarget; track that path for safe release.
        purchasePath = currentPath;
    }

    private void arrivePurchase() {
        var world=purchaseWorld;
        purchaseArrived++;lastPurchaseResult="arrived";lastPurchaseDiagnostic="arrived";
        lastPurchaseElapsedTicks=Math.max(0,world.getTime()-purchaseStartedTick);
        // The same approved visit briefly stays for its pending conversation.
        // Physics and sensors still tick; arrival itself grants no payment.
        stopOwnedPurchasePath();purchaseWalkTarget=null;purchasePath=null;
        purchaseAtMarket=true;purchaseUntil=purchaseStartedTick+400;
        if(purchaseGrant)dev.zyzy.jev.city.economy.EmeraldLaborService.grantNavigationFinished(world,purchaseToken,id(),"arrived","arrived");
        else if(purchaseEnterprise!=null)dev.zyzy.jev.city.economy.EmeraldEnterpriseMarket.purchaseFinished(world,purchaseToken,id(),"arrived","arrived",lastPurchaseElapsedTicks);
        else dev.zyzy.jev.city.economy.EmeraldLaborService.purchaseFinished(world,purchaseToken,id(),"arrived","arrived",lastPurchaseElapsedTicks);
        if(!purchaseTokenCurrent(world,true))
            releasePurchaseApproach("arrived");
    }
    private void stopOwnedPurchasePath() {
        dev.zyzy.jev.city.NativeWaterSurvival.releaseExact(entity,purchaseWalkTarget,purchasePath);
    }
    private void releasePurchaseApproach(String result) {
        releasePurchaseApproach(result, result);
    }

    private void releasePurchaseApproach(String result, String diagnostic) {
        if (purchaseToken == null) return;
        UUID token = purchaseToken; var world = purchaseWorld; UUID enterprise=purchaseEnterprise;boolean wasGrant=purchaseGrant;
        boolean wasAtMarket=purchaseAtMarket;stopOwnedPurchasePath();
        purchaseToken = null; purchaseCityId = null; purchaseChiefId = null; purchaseWorld = null;
        purchaseEnterprise=null;purchaseEnterpriseVersion=0;purchaseGrant=false;
        purchaseBarrel = null; purchaseDestination = null; purchaseWalkTarget = null; purchasePath = null; purchaseAtMarket=false;
        lastPurchaseResult = result; lastPurchaseDiagnostic = diagnostic;
        lastPurchaseElapsedTicks = world == null ? 0 : Math.max(0, world.getTime() - purchaseStartedTick);
        action = Action.IDLE; provider = "vanilla";
        if (world != null) {
            nextRoutineTick = Math.max(nextRoutineTick, world.getTime() + 20);
            if(enterprise!=null) {
                if(wasAtMarket&&!"arrived".equals(result))dev.zyzy.jev.city.economy.EmeraldEnterpriseMarket.interactionFinished(world,token,id(),result,diagnostic,lastPurchaseElapsedTicks);
                else dev.zyzy.jev.city.economy.EmeraldEnterpriseMarket.purchaseFinished(world,token,id(),result,diagnostic,lastPurchaseElapsedTicks);
                return;
            }
            VillageChiefService.get(world.getServer()).releaseOrder(this);
            if(wasGrant){dev.zyzy.jev.city.economy.EmeraldLaborService.grantNavigationFinished(world,token,id(),result,diagnostic);return;}
            if(wasAtMarket&&!"arrived".equals(result))
                dev.zyzy.jev.city.economy.EmeraldLaborService.purchaseInteractionFinished(world,token,id(),result,diagnostic);
            else dev.zyzy.jev.city.economy.EmeraldLaborService.purchaseFinished(world,token,id(),result,diagnostic,lastPurchaseElapsedTicks);
        }
    }

    /** Planting seed plus at most one pending meal, across the entire personal inventory. */
    private int cityCarrotReserve(UUID cityId) {
        var food=((ResidentFoodAccess)entity).jev$foodState();
        if(!food.writable()||!cityId.equals(food.city()))return -1;
        for(int slot=0;slot<entity.getInventory().size();slot++) {
            ItemStack stack=entity.getInventory().getStack(slot);
            if(stack.getCount()<0||stack.getCount()>64)return -1;
        }
        return (entity.getVillagerData().getProfession()==VillagerProfession.FARMER?1:0)+(food.pending()?1:0);
    }

    private int citySlotReserve(UUID cityId, int slot) {
        var food=((ResidentFoodAccess)entity).jev$foodState();
        if(!(entity.getWorld() instanceof ServerWorld world)||!food.writable()||!cityId.equals(food.city())
                ||slot<0||slot>=entity.getInventory().size())return -1;
        var stack=entity.getInventory().getStack(slot);
        if(!CityFoodItems.supported(stack))return -1;
        int seed=entity.getVillagerData().getProfession()==VillagerProfession.FARMER?1:0;
        int cargo=dev.zyzy.jev.city.economy.EmeraldLaborState.publicCargo(world,cityId,entity.getUuid());
        int movable=CityFoodItems.movableFromSlot(entity.getInventory(),slot,seed,cargo,food.pending());
        return movable<0?-1:stack.getCount()-movable;
    }

    private BarrelBlockEntity cityStoreBarrel(ServerWorld world,UUID cityId,UUID leader,BlockPos barrelPos) {
        return cityStoreBarrel(world, cityId, leader, barrelPos, false);
    }
    private BarrelBlockEntity cityStoreBarrel(ServerWorld world,UUID cityId,UUID leader,BlockPos barrelPos,boolean checkingOwnOffer) {
        if(!cityOrderIdle(checkingOwnOffer)||!CityFoodScope.authorized(world,cityId,leader,entity,barrelPos,null)
                ||!cityAssignmentVisible(world,leader,barrelPos,null))return null;
        return cityStoreExecutionBarrel(world,barrelPos);
    }
    /** Callers must first establish the order's permission; this reads only the execution endpoint. */
    private BarrelBlockEntity cityStoreExecutionBarrel(ServerWorld world,BlockPos barrelPos) {
        Activity scheduled=entity.getBrain().getSchedule().getActivityForTime((int)(world.getTimeOfDay()%24000L));
        if(scheduled!=Activity.WORK&&scheduled!=Activity.MEET)return null;
        return new LoadedBlockView(world).getBlockEntity(barrelPos) instanceof BarrelBlockEntity barrel
                &&barrel.getLootTable()==null?barrel:null;
    }
    private int laborSeedReserve(UUID cityId) {
        // Validate the same bound food state/inventory as city actions, then omit
        // pending meals: this branch delivers the contract's public cargo.
        return cityCarrotReserve(cityId)<0?-1:
                entity.getVillagerData().getProfession()==VillagerProfession.FARMER?1:0;
    }
    public int cityStoreSlot(UUID cityId, UUID leader, BlockPos barrelPos) {
        return ((dev.zyzy.jev.debug.NavigationPreviewAccess)entity.getNavigation())
                .jev$withNavigationPreview(()->cityStoreSlot(cityId,leader,barrelPos,false));
    }
    private int cityStoreSlot(UUID cityId, UUID leader, BlockPos barrelPos, boolean checkingOwnOffer) {
        if(!(entity.getWorld() instanceof ServerWorld world))return -1;
        var barrel=cityStoreBarrel(world,cityId,leader,barrelPos,checkingOwnOffer);if(barrel==null)return -1;
        for(int slot=0;slot<entity.getInventory().size();slot++) {
            ItemStack stack=entity.getInventory().getStack(slot);
            int reserve=citySlotReserve(cityId,slot);
            if(reserve<0||stack.getCount()<=reserve||!VillageStoreTransfer.hasRoom(barrel,stack))continue;
            if(reachableCitySite(world,cityId,barrelPos)!=null)return slot;
            return -1;
        }
        return -1;
    }

    /** A public chief can propose work, but only this resident's Jev reply authorizes execution. */
    public boolean proposeCityFarm(UUID cityId, UUID leader, BlockPos crop, BlockPos store, String source) {
        return proposeCityFarm(cityId, leader, crop, store, source, null);
    }
    public boolean proposeCityFarm(UUID cityId, UUID leader, BlockPos crop, BlockPos store, String source,
                                   dev.zyzy.jev.ai.VillagerChiefFoodContext heard) {
        return proposePublicWork(cityId, leader, crop, store, Action.FARM, source, heard);
    }
    public boolean proposeCityStore(UUID cityId, UUID leader, BlockPos store, String source) {
        return proposeCityStore(cityId, leader, store, source, null);
    }
    public boolean proposeCityStore(UUID cityId, UUID leader, BlockPos store, String source,
                                    dev.zyzy.jev.ai.VillagerChiefFoodContext heard) {
        return proposePublicWork(cityId, leader, null, store, Action.STORE, source, heard);
    }
    public CityBreadBaking.Candidate cityBakeCandidate(UUID cityId,UUID leader) {
        if(!(entity.getWorld() instanceof ServerWorld world))return null;
        return ((dev.zyzy.jev.debug.NavigationPreviewAccess)entity.getNavigation()).jev$withNavigationPreview(()->{
            var candidate=CityBreadBaking.capture(world,entity);
            return candidate!=null&&cityBakeFailure(cityId,leader,candidate,false)==null?candidate:null;
        });
    }
    private String cityBakeFailure(UUID cityId,UUID leader,CityBreadBaking.Candidate candidate,boolean checkingOwnOffer) {
        if(!(entity.getWorld() instanceof ServerWorld world))return "bake-world-unavailable";
        if(!cityOrderIdle(checkingOwnOffer)||!publicWorkContext(Action.BAKE))return "bake-controller-busy";
        if(candidate==null||!cityId.equals(candidate.city())||!entity.getUuid().equals(candidate.resident()))return "bake-binding-unavailable";
        if(candidate.wheatUnits()<3||candidate.wheatUnits()>512)return "bake-material-count-unavailable";
        var registry=CityRegistryState.get(world);var city=registry.residentOwner(entity.getUuid());
        if(!registry.writable()||city==null||!cityId.equals(city.id())||!leader.equals(city.leader()))return "bake-city-changed";
        var chief=world.getEntity(leader);
        if(!(chief instanceof VillagerEntity villager)||!CityFoodScope.leaderAvailable(villager)
                ||!villager.getCommandTags().contains(VillageChiefService.CHIEF_TAG)
                ||!Boolean.TRUE.equals(city.residents().get(leader))||!city.contains(villager.getBlockPos()))return "bake-chief-unavailable";
        var site=candidate.workstation().pos();
        if(villager.squaredDistanceTo(entity)>24*24||!CityFoodScope.visibleResident(world,villager,entity)
                ||villager.getBlockPos().getSquaredDistance(site)>24*24||!CityFoodScope.visible(world,villager,site))return "bake-sight-unavailable";
        if(scheduledRoutine()!=Action.WORK||!cityHarvestWorksiteValid(world))return "bake-worksite-or-time-changed";
        if(!CityBreadBaking.matches(world,entity,candidate))return "bake-material-site-or-capacity-changed";
        return reachableCitySite(world,cityId,site,true)==null?"bake-route-unavailable":null;
    }
    private VillagerBreadObservation breadObservation(CityBreadBaking.Candidate candidate) {
        return new VillagerBreadObservation(id(),entity.getWorld().getTime(),entity.getHealth(),entity.getMaxHealth(),
                Math.sqrt(entity.getPos().squaredDistanceTo(Vec3d.ofCenter(candidate.workstation().pos()))),
                candidate.wheatUnits(),((ResidentFoodAccess)entity).jev$foodState().pending()).withHunger(personalHunger());
    }
    public boolean proposeCityBake(UUID cityId,UUID leader,CityBreadBaking.Candidate candidate,String source) {
        return proposeCityBake(cityId,leader,candidate,source,null);
    }
    public boolean proposeCityBake(UUID cityId,UUID leader,CityBreadBaking.Candidate candidate,String source,
                                   dev.zyzy.jev.ai.VillagerChiefFoodContext heard) {
        if(!(entity.getWorld() instanceof ServerWorld world)||source==null||!source.startsWith("deepseek-")
                ||publicWorkOffer!=null||!JevServerService.get(entity.getServer()).remoteRequired()
                ||!VillageChiefService.get(entity.getServer()).remoteMode())return false;
        var navigation=(dev.zyzy.jev.debug.NavigationPreviewAccess)entity.getNavigation();
        if(navigation.jev$withNavigationPreview(()->cityBakeFailure(cityId,leader,candidate,false))!=null)return false;
        lastHeardFoodRequest=heard;
        var offered=breadObservation(candidate).withHeardChiefRequest(heard).withFoodPlan(foodPlanView()).withHunger(personalHunger());
        if(personalFoodPlan().declined(refusedFoodKey(offered)))return false;
        publicWorkOffer=new PublicWorkOffer(cityId,leader,null,candidate.workstation().pos(),Action.BAKE,source,world,
                CityRegistryState.get(world).knowledgeEpoch(cityId),-1,ItemStack.EMPTY,offered,null,candidate,false);
        generation++;remoteWorld=null;publicWorkWait=new JevChoiceWait(world.getTime(),System.nanoTime());
        publicWorkProposed++;publicWorkResult="pending-worker";provider="waiting-jev-public-work";
        VillageChiefService.get(entity.getServer()).registerOrder(this);JevServerService.get(entity.getServer()).register(this);
        return true;
    }
    private boolean assignCityBake(PublicWorkOffer offer,String source,boolean realJev) {
        var navigation=(dev.zyzy.jev.debug.NavigationPreviewAccess)entity.getNavigation();
        if(navigation.jev$withNavigationPreview(()->cityBakeFailure(offer.city(),offer.leader(),offer.bread(),false))!=null)return false;
        var destination=navigation.jev$withNavigationPreview(()->reachableCitySite(offer.world(),offer.city(),offer.store(),true));
        if(destination==null)return false;
        breadOrder=new BreadOrder(offer.city(),offer.leader(),offer.bread(),offer.world(),offer.epoch(),destination,
                offer.world().getTime()+900,source,realJev);
        breadAccepted++;lastBreadResult="moving";action=Action.BAKE;provider="city-chief-"+source;
        VillageChiefService.get(entity.getServer()).registerOrder(this);
        CityFoodAudit.orderEvent(offer.world(),offer.city(),id(),auditControllerId,offer.leader(),"BAKE",
                breadAccepted,source,"accepted","moving",offer.store(),0);
        return true;
    }
    private void tickBread() {
        var order=breadOrder;
        if(entity.getWorld()!=order.world()||order.world().getTime()>=order.until()) {releaseBread("world-changed-or-timeout");return;}
        var world=order.world();var registry=CityRegistryState.get(world);var city=registry.residentOwner(id());
        var chief=world.getEntity(order.leader());
        if(!JevServerService.get(entity.getServer()).remoteRequired()||!VillageChiefService.get(entity.getServer()).remoteMode()
                ||city==null||!city.id().equals(order.city())||!order.leader().equals(city.leader())
                ||registry.knowledgeEpoch(order.city())!=order.epoch()
                ||!(chief instanceof VillagerEntity villager)||!CityFoodScope.leaderAvailable(villager)
                ||!villager.getCommandTags().contains(VillageChiefService.CHIEF_TAG)
                ||!Boolean.TRUE.equals(city.residents().get(order.leader()))||!city.contains(villager.getBlockPos())
                ||scheduledRoutine()!=Action.WORK||!cityHarvestWorksiteValid(world)
                ||!CityBreadBaking.matches(world,entity,order.candidate())) {releaseBread("bake-binding-or-context-changed");return;}
        var site=order.candidate().workstation().pos();
        if(site.isWithinDistance(entity.getPos(),1.73)) {
            if(!((dev.zyzy.jev.debug.NavigationPreviewAccess)entity.getNavigation())
                    .jev$withNavigationPreview(()->reachableCitySite(world,order.city(),site,true)!=null)) {
                releaseBread("bake-route-changed");return;
            }
            var result=CityBreadBaking.execute(world,entity,order.candidate());
            if(result.baked()) {breadExecuted++;if(order.realJev()){executed++;publicWorkCompleted++;}}
            releaseBread(result.diagnostic());return;
        }
        var brain=entity.getBrain();var current=brain.getOptionalRegisteredMemory(MemoryModuleType.WALK_TARGET).orElse(null);
        if(current!=ownedWalkTarget||ownedWalkTarget==null) {
            ownedWalkTarget=new WalkTarget(order.destination(),0.5f,0);brain.remember(MemoryModuleType.WALK_TARGET,ownedWalkTarget);
        }
        if(entity.getNavigation().isIdle()||entity.age%20==0)
            entity.getNavigation().startMovingTo(order.destination().getX()+0.5,order.destination().getY(),order.destination().getZ()+0.5,0.5);
    }
    private void releaseBread(String result) {
        if(breadOrder==null)return;
        var order=breadOrder;breadOrder=null;lastBreadResult=result;
        recordPersonalFoodResult("BAKE",result,true);
        CityFoodAudit.orderEvent(order.world(),order.city(),id(),auditControllerId,order.leader(),"BAKE",breadAccepted,
                order.source(),"finished",result,order.candidate().workstation().pos(),result.equals("baked")?1:0);
        if(entity.getServer()!=null)VillageChiefService.get(entity.getServer()).releaseOrder(this);
        releaseWalkTarget();action=Action.IDLE;provider="vanilla";
        if(entity.getServer()!=null)VillageChiefService.get(entity.getServer()).cityFoodWorkFinished(order.world(),order.city(),order.leader(),order.epoch(),Action.BAKE,result,id());
    }
    private boolean publicWorkContext(Action proposed) {
        return publicWorkContextFailure(proposed)==null;
    }
    private String publicWorkContextFailure(Action proposed) {
        if(active||chiefId!=null||foodPlanOffer!=null)return "personal-work-busy";
        if(foodTracked||foodRequested||foodPickup.active()||childApproach.active()
                ||childApproachRequested||childChoiceRequested||childChoice.pending())return "personal-food-in-flight";
        if(proposed==Action.FARM||proposed==Action.BAKE) {
            var food=((ResidentFoodAccess)entity).jev$foodState();
            if(food.pending()) {
                if(!(entity.getWorld() instanceof ServerWorld world)||!food.writable()||food.city()==null)
                    return "personal-food-unknown";
                int seed=entity.getVillagerData().getProfession()==VillagerProfession.FARMER?1:0;
                int cargo=dev.zyzy.jev.city.economy.EmeraldLaborState.publicCargo(world,food.city(),id());
                var portions=CityFoodItems.consumable(entity.getInventory(),seed,cargo);
                if(portions==null)return "personal-food-unknown";
                if(portions.total()>0)return "personal-meal-available";
            }
        }
        return null;
    }
    public String publicWorkLastFailure() { return publicWorkLastFailure; }
    private boolean rejectPublicWork(String reason) {
        publicWorkLastFailure=reason;publicWorkLastFailureTick=entity.getWorld().getTime();return false;
    }
    private dev.zyzy.jev.ai.VillagerPublicWorkObservation publicWorkObservation(Action proposed, BlockPos target, int slot, UUID city) {
        var food = ((ResidentFoodAccess) entity).jev$foodState();
        var raw=CityFoodItems.raw(entity.getInventory(),8);
        if(raw==null)return null;
        int seed=entity.getVillagerData().getProfession()==VillagerProfession.FARMER?1:0;
        var cargo=proposed==Action.FARM?new ItemStack(Items.CARROT):entity.getInventory().getStack(slot);
        String item=CityFoodItems.itemId(cargo);
        int reserve=seed==1&&(cargo.isOf(Items.CARROT)||cargo.isOf(Items.POTATO))?1:0;
        int publicCargo=dev.zyzy.jev.city.economy.EmeraldLaborState.publicCargo((ServerWorld)entity.getWorld(),city,entity.getUuid());
        var consumable=CityFoodItems.consumable(entity.getInventory(),seed,publicCargo);
        if(consumable==null)return null;
        if(proposed==Action.FARM) {
            var registered=CityRegistryState.get((ServerWorld)entity.getWorld()).cropPlot(city,target);
            if(registered==null)return null;
            var produce=switch(registered.type()) {
                case CARROT -> Items.CARROT;
                case POTATO -> Items.POTATO;
                case BEETROOT -> Items.BEETROOT;
                case WHEAT -> Items.WHEAT;
            };
            var planting=switch(registered.type()) {
                case CARROT -> Items.CARROT;
                case POTATO -> Items.POTATO;
                case BEETROOT -> Items.BEETROOT_SEEDS;
                case WHEAT -> Items.WHEAT_SEEDS;
            };
            return dev.zyzy.jev.ai.VillagerPublicWorkObservation.harvest(id(),entity.getWorld().getTime(),
                    entity.getHealth(),entity.getMaxHealth(),Math.sqrt(entity.getPos().squaredDistanceTo(Vec3d.ofCenter(target))),
                    raw.carrots(),food.pending(),consumable.total(),
                    new dev.zyzy.jev.ai.VillagerPublicWorkObservation.CropWork(registered.type(),
                            entity.getInventory().count(produce),entity.getInventory().count(planting)));
        }
        int movable=proposed==Action.FARM?0:CityFoodItems.movableFromSlot(entity.getInventory(),slot,seed,publicCargo,food.pending());
        if(movable<0)return null;
        int units=Math.min(16,movable);
        return new dev.zyzy.jev.ai.VillagerPublicWorkObservation(id(),entity.getWorld().getTime(),entity.getHealth(),
                entity.getMaxHealth(),proposed,Math.sqrt(entity.getPos().squaredDistanceTo(Vec3d.ofCenter(target))),
                raw.carrots(),reserve,food.pending(),units,java.util.Set.of(Action.IDLE,proposed),item,
                consumable.total(),movable);
    }
    private boolean proposePublicWork(UUID cityId, UUID leader, BlockPos crop, BlockPos store, Action proposed, String source, dev.zyzy.jev.ai.VillagerChiefFoodContext heard) {
        if(!(entity.getWorld() instanceof ServerWorld world))return rejectPublicWork("proposal-world-unavailable");
        if(source==null||!source.startsWith("deepseek-"))return rejectPublicWork("proposal-source-invalid");
        if(publicWorkOffer!=null)return rejectPublicWork("proposal-already-pending");
        var personalFailure=publicWorkContextFailure(proposed);
        if(personalFailure!=null)return rejectPublicWork(personalFailure);
        if(!JevServerService.get(entity.getServer()).remoteRequired()
                ||!VillageChiefService.get(entity.getServer()).remoteMode())return rejectPublicWork("proposal-remote-mode-changed");
        var navigation=(dev.zyzy.jev.debug.NavigationPreviewAccess)entity.getNavigation();
        int slot=proposed==Action.STORE?navigation.jev$withNavigationPreview(()->cityStoreSlot(cityId,leader,store)):-1;
        if(proposed==Action.FARM) {
            var failure=navigation.jev$withNavigationPreview(()->cityFarmFailure(cityId,leader,crop,store,false));
            if(failure!=null)return rejectPublicWork(failure);
        } else if(slot<0)return rejectPublicWork("store-slot-unavailable");
        var chief=world.getEntity(leader);
        if(!(chief instanceof VillagerEntity villager)||villager.squaredDistanceTo(entity)>24*24)
            return rejectPublicWork("proposal-chief-unavailable-or-distant");
        var observation=publicWorkObservation(proposed,proposed==Action.FARM?crop:store,slot,cityId);
        if(observation==null)return rejectPublicWork("proposal-personal-observation-unknown");
        lastHeardFoodRequest=heard;
        observation=observation.withHeardChiefRequest(heard).withFoodPlan(foodPlanView()).withHunger(personalHunger());
        if(personalFoodPlan().declined(refusedFoodKey(observation)))return rejectPublicWork("worker-already-declined");
        publicWorkOffer=new PublicWorkOffer(cityId,leader,crop==null?null:crop.toImmutable(),store.toImmutable(),proposed,
                source,world,CityRegistryState.get(world).knowledgeEpoch(cityId),slot,
                slot<0?ItemStack.EMPTY:entity.getInventory().getStack(slot).copy(),observation,
                proposed==Action.FARM?new LoadedBlockView(world).getBlockState(crop):null,null,
                proposed==Action.FARM&&dev.zyzy.jev.city.CityFoodObservation.capture(world,
                    CityRegistryState.get(world).residentOwner(id()),villager).complete());
        generation++; remoteWorld=null;
        publicWorkWait=new JevChoiceWait(world.getTime(),System.nanoTime());
        publicWorkProposed++; publicWorkResult="pending-worker"; provider="waiting-jev-public-work";
        VillageChiefService.get(entity.getServer()).registerOrder(this);
        JevServerService.get(entity.getServer()).register(this);
        return true;
    }
    private boolean publicWorkValid(PublicWorkOffer offer) {
        return publicWorkInvalidReason(offer)==null;
    }
    private String publicWorkInvalidReason(PublicWorkOffer offer) {
        return ((dev.zyzy.jev.debug.NavigationPreviewAccess)entity.getNavigation())
                .jev$withNavigationPreview(()->publicWorkInvalidReasonInPreview(offer));
    }
    private String publicWorkInvalidReasonInPreview(PublicWorkOffer offer) {
        if(offer==null)return "offer-absent";
        if(entity.getWorld()!=offer.world())return "world-changed";
        var personalFailure=publicWorkContextFailure(offer.action());
        if(personalFailure!=null)return personalFailure;
        if(!JevServerService.get(entity.getServer()).remoteRequired()
                ||!VillageChiefService.get(entity.getServer()).remoteMode())return "remote-mode-changed";
        if(CityRegistryState.get(offer.world()).knowledgeEpoch(offer.city())!=offer.epoch())return "city-epoch-changed";
        var chief=offer.world().getEntity(offer.leader());
        if(!(chief instanceof VillagerEntity villager)||villager.squaredDistanceTo(entity)>24*24)return "chief-unavailable-or-distant";
        if(offer.action()==Action.BAKE) {
            var reason=cityBakeFailure(offer.city(),offer.leader(),offer.bread(),true);
            if(reason!=null)return reason;
            var observed=(VillagerBreadObservation)offer.observation();
            var current=breadObservation(offer.bread());
            return current.carriedWheat()==observed.carriedWheat()&&current.pendingMeal()==observed.pendingMeal()
                    &&current.health()==observed.health()&&current.maxHealth()==observed.maxHealth()?null:"bake-personal-observation-changed";
        }
        if(offer.action()==Action.FARM) {
            var city=CityRegistryState.get(offer.world()).residentOwner(id());
            if(city==null||dev.zyzy.jev.city.CityFoodObservation.capture(offer.world(),city,villager).complete()
                    !=offer.completeFoodKnowledge())return "farm-knowledge-scope-changed";
            var reason=cityFarmFailure(offer.city(),offer.leader(),offer.crop(),offer.store(),true);
            if(reason!=null)return reason;
            if(!new LoadedBlockView(offer.world()).getBlockState(offer.crop()).equals(offer.matureCrop()))return "mature-crop-changed";
        } else {
            if(cityStoreSlot(offer.city(),offer.leader(),offer.store(),true)!=offer.slot())return "store-slot-unavailable";
            if(!ItemStack.areItemsAndComponentsEqual(entity.getInventory().getStack(offer.slot()),offer.cargo())
                    ||entity.getInventory().getStack(offer.slot()).getCount()!=offer.cargo().getCount())return "store-cargo-changed";
        }
        var current=publicWorkObservation(offer.action(),offer.action()==Action.FARM?offer.crop():offer.store(),offer.slot(),offer.city());
        var observed=(dev.zyzy.jev.ai.VillagerPublicWorkObservation)offer.observation();
        boolean same=current!=null&&current.personalCarrots()==observed.personalCarrots() && current.plantingReserve()==observed.plantingReserve()
                && current.pendingMeal()==observed.pendingMeal() && current.offeredUnits()==observed.offeredUnits()
                && Objects.equals(current.foodItem(),observed.foodItem())
                && Objects.equals(current.cropWork(),observed.cropWork())
                && current.personalFoodPortions()==observed.personalFoodPortions()
                && current.transferableUnits()==observed.transferableUnits();
        return same?null:"personal-observation-changed";
    }
    private boolean tickPublicWork() {
        var reason=publicWorkInvalidReason(publicWorkOffer);
        if(reason!=null) { releasePublicWork("offer-stale",reason); return false; }
        String expiry=choiceExpiry(publicWorkWait,entity.getWorld().getTime(),System.nanoTime(),"public-work-choice-expired");
        if(expiry!=null) { releasePublicWork(expiry); return false; }
        return true;
    }
    private void releasePublicWork(String result) {
        releasePublicWork(result,result);
    }
    private void releasePublicWork(String result,String diagnostic) {
        if(publicWorkOffer==null) return;
        var finished=publicWorkOffer;
        publicWorkOffer=null; publicWorkWait=retireChoice(publicWorkWait); generation++; remoteWorld=null;
        if(!result.equals("approved") && !result.equals("declined")) {
            recordPersonalFoodResult(finished.action().name(),"cancelled:"+diagnostic,false);
            publicWorkCancelled++;publicWorkLastFailure=diagnostic;publicWorkLastFailureTick=entity.getWorld().getTime();
        }
        publicWorkResult=result; provider="vanilla";
        if(entity.getServer()!=null) {
            JevServerService.get(entity.getServer()).finishVillager(id());
            VillageChiefService.get(entity.getServer()).releaseOrder(this);
            if(!result.equals("approved"))
                VillageChiefService.get(entity.getServer()).cityPublicWorkResult(finished.world(),finished.city(),finished.leader(),finished.epoch(),
                        finished.action(),result.equals("declined")?dev.zyzy.jev.city.CityFoodWorkFeedback.Status.DECLINED
                                :dev.zyzy.jev.city.CityFoodWorkFeedback.Status.CANCELLED,diagnostic,id());
        }
    }
    private boolean acceptPublicWork(RemoteTicket ticket, VillagerSnapshot observation,
                                     JevAnswer answer,long nowNanos,boolean localFixture) {
        var offer=publicWorkOffer;
        String failure=offer==null?"offer-absent":remoteWorld!=entity.getWorld()?"reply-world-changed"
                :publicWorkWait==null?"reply-wait-absent"
                :!publicWorkWait.replyFresh(entity.getWorld().getTime(),nowNanos)?"reply-expired"
                :publicWorkInvalidReason(offer);
        if(failure==null&&!observation.equals(offer.observation()))failure="reply-observation-mismatch";
        if(failure==null&&!observation.allowedActions().contains(answer.action()))failure="reply-action-not-allowed";
        int selectedStoreUnits=0;
        if(failure==null&&answer.action()==Action.STORE){
            var amount=answer.storeAmount();
            if(amount==null||!amount.choice().matches("UNITS_([1-9]|1[0-6])"))failure="store-amount-missing-or-invalid";
            else {
                selectedStoreUnits=Integer.parseInt(amount.choice().substring("UNITS_".length()));
                if(selectedStoreUnits>((dev.zyzy.jev.ai.VillagerPublicWorkObservation)observation).offeredUnits())failure="store-amount-outside-offer";
            }
        }
        if(failure!=null) {releasePublicWork("reply-stale-or-invalid",failure);return false;}
        if(answer.action()==Action.IDLE) {
            personalFoodPlan().decline(refusedFoodKey(observation));recordPersonalFoodResult(offer.action().name(),"declined",false);
            publicWorkDeclined++;applied++;releasePublicWork("declined");return true;
        }
        releasePublicWork("approved");
        String executionSource=offer.source()+(localFixture?"-worker-fixture":"-worker-jev");
        boolean installed=offer.action()==Action.BAKE?assignCityBake(offer,executionSource,!localFixture):offer.action()==Action.FARM
                ?assignCityFarm(offer.city(),offer.leader(),offer.crop(),offer.store(),executionSource)
                :assignPublicStore(offer,executionSource,selectedStoreUnits);
        if(!installed) {
            publicWorkCancelled++;publicWorkResult="execution-recheck-failed";
            if(offer.action()!=Action.FARM)publicWorkLastFailure="execution-recheck-failed";
            publicWorkLastFailureTick=entity.getWorld().getTime();
            VillageChiefService.get(entity.getServer()).cityPublicWorkResult(offer.world(),offer.city(),offer.leader(),offer.epoch(),
                    offer.action(),dev.zyzy.jev.city.CityFoodWorkFeedback.Status.FAILED,"execution-recheck-failed",id());
            recordPersonalFoodResult(offer.action().name(),"execution-recheck-failed",true);
            return false;
        }
        publicWorkApproved++;applied++;error="none";
        if(offer.action()==Action.FARM) farmPublicJev=!localFixture;
        else if(offer.action()==Action.STORE) {
            storePublicJev=!localFixture;
        }
        return true;
    }

    /** Install the resident's exact accepted parcel, without choosing another inventory slot. */
    private boolean assignPublicStore(PublicWorkOffer offer,String source,int selectedUnits) {
        var observation=(dev.zyzy.jev.ai.VillagerPublicWorkObservation)offer.observation();
        if(selectedUnits<1||selectedUnits>observation.offeredUnits())return false;
        var world=offer.world();
        var barrel=cityStoreBarrel(world,offer.city(),offer.leader(),offer.store());
        var current=entity.getInventory().getStack(offer.slot());
        int reserve=citySlotReserve(offer.city(),offer.slot());
        if(barrel==null||reserve<0||current.getCount()-reserve<selectedUnits
                ||!ItemStack.areItemsAndComponentsEqual(current,offer.cargo())
                ||current.getCount()!=offer.cargo().getCount()||!VillageStoreTransfer.hasRoom(barrel,current))return false;
        var destination=reachableCitySite(world,offer.city(),offer.store());
        boolean started=destination!=null&&beginStore(offer.city(),offer.leader(),offer.store(),offer.slot(),destination,source,world,null,0);
        if(started)storePublicLimit=selectedUnits;
        return started;
    }

    public boolean assignCityStore(UUID cityId, UUID leader, BlockPos barrelPos, String source) {
        if(!(entity.getWorld() instanceof ServerWorld world))return false;
        int slot=cityStoreSlot(cityId,leader,barrelPos);
        var chief=world.getEntity(leader);
        if(slot<0||!(chief instanceof VillagerEntity villager)||villager.squaredDistanceTo(entity)>24*24)return false;
        BlockPos destination=reachableCitySite(world,cityId,barrelPos);
        if(destination==null)return false;
        return beginStore(cityId,leader,barrelPos,slot,destination,source,world,null,0);
    }

    /** Explicit economic contract delivery; the old city/legacy storage permissions are unchanged. */
    public boolean assignLaborStore(UUID contractId, UUID cityId, UUID leader, BlockPos barrelPos, int exactLimit) {
        if (!(entity.getWorld() instanceof ServerWorld world) || contractId == null || exactLimit < 1 || exactLimit > 16
                || !VillageChiefService.get(entity.getServer()).remoteMode()) return false;
        var contract = PublicManualLabor.acceptedDelivery(EmeraldLaborState.lookup(world), contractId, id(), world.getTime());
        Activity scheduled = storeActivity(world);
        if(contract==null||!contract.city().equals(cityId)||!contract.chief().equals(leader)||!contract.store().equals(barrelPos)
                ||exactLimit>contract.remaining()||!PublicManualLabor.deliveryActivity(scheduled,true)
                ||!(routineAction==Action.IDLE?cityOrderIdle():laborOrderIdle())
                ||!CityFoodScope.authorized(world,cityId,leader,entity,barrelPos,null))return false;
        // The accepted contract covers this delivery; the chief need not accompany its cargo.
        var barrel=cityStoreExecutionBarrel(world,barrelPos);
        int reserve=laborDeliveryReserve(cityId,contractId);
        int slot=dev.zyzy.jev.city.economy.EmeraldLaborCargo.slot(entity.getInventory(),reserve);
        if(barrel==null||slot<0
                ||!VillageStoreTransfer.hasRoom(barrel,entity.getInventory().getStack(slot))
                ||!dev.zyzy.jev.city.durability.FoodInventoryGuard.operationAllowed(entity.getInventory(),barrel))return false;
        var navigation = entity.getNavigation();
        boolean atStore = entity.getPos().squaredDistanceTo(Vec3d.ofCenter(barrelPos)) <= 9;
        if (scheduled == Activity.IDLE) {
            if (routineAction != Action.IDLE) return false;
            if (!atStore && (!navigation.isIdle()
                    || entity.getBrain().getOptionalRegisteredMemory(MemoryModuleType.WALK_TARGET).isPresent()
                    || entity.getBrain().getOptionalRegisteredMemory(MemoryModuleType.PATH).isPresent())) return false;
        }
        BlockPos destination = ((dev.zyzy.jev.debug.NavigationPreviewAccess)navigation)
                .jev$withNavigationPreview(()->reachableCitySite(world, cityId, barrelPos));
        String source=contract.outcome().startsWith("admin-")?"admin-test":"deepseek-economy-contract";
        if(destination==null)return false;
        if(routineAction==Action.IDLE && scheduled!=Activity.IDLE) {
            return beginStore(cityId,leader,barrelPos,slot,destination,source,world,contractId,exactLimit);
        }
        var city=CityRegistryState.get(world).residentOwner(id());
        long epoch=CityRegistryState.get(world).knowledgeEpoch(cityId);
        var cargo=entity.getInventory().getStack(slot).copy();
        boolean yielding = routineAction != Action.IDLE;
        PublicLaborRoutineHandoff.Installed installed = null;
        if (yielding || !atStore) {
            installed = PublicLaborRoutineHandoff.install(entity, destination, path -> storePathAllowed(world, city, path),
                    yielding ? ownedWalkTarget : null, this::releaseRoutine);
            if (installed == null) return false;
        }
        if(yielding && !source.equals("admin-test"))source+="-own-work-handoff";
        beginStoreState(cityId,leader,barrelPos,slot,destination,source,world,epoch,cargo);
        storeLaborContract = contractId; storeLaborLimit = exactLimit;
        storeLaborRoute = installed;
        ownedWalkTarget = installed == null ? null : installed.walk();
        auditStoreStart(world);
        return true;
    }

    private boolean beginStore(UUID cityId, UUID leader, BlockPos barrelPos, int slot,
                               BlockPos destination, String source, ServerWorld world, UUID contractId, int laborLimit) {
        if(childChoice.pending()) return false;
        cancelChildApproach("chief-store-preemption");
        cancelChildChoice("chief-store-preemption");
        beginStoreState(cityId,leader,barrelPos,slot,destination,source,world,
                cityId==null?0:CityRegistryState.get(world).knowledgeEpoch(cityId),entity.getInventory().getStack(slot).copy());
        storeLaborContract = contractId;
        storeLaborLimit = laborLimit;
        executeStoreNavigation();
        auditStoreStart(world);
        return true;
    }

    private void beginStoreState(UUID cityId,UUID leader,BlockPos barrelPos,int slot,
                                 BlockPos destination,String source,ServerWorld world,long epoch,ItemStack cargo) {
        storePublicJev=false; storePublicLimit=0;
        storeCityId=cityId;
        storeLaborContract = null; storeLaborLimit = 0;
        storeLaborRoute=null;
        storeDirectPath=null;
        storeKnowledgeEpoch=epoch;
        storeChiefId = leader;
        storeBarrel = barrelPos.toImmutable();
        storeDestination = destination;
        storeSlot = slot;
        storeItem = cargo;
        storeUntil = world.getTime() + 600;
        storeAccepted++;
        storeSource = source;
        storeRemoteOrder = source.startsWith("deepseek-");
        lastStoreResult = "moving";
        action = Action.STORE;
        provider = (cityId==null?"chief-":"city-chief-") + source;
        VillageChiefService.get(entity.getServer()).registerOrder(this);
    }

    private void auditStoreStart(ServerWorld world) {
        CityFoodAudit.orderEvent(world, storeCityId, entity.getUuid(), auditControllerId, storeChiefId, "STORE",
                storeAccepted, storeSource, "accepted", "moving", storeBarrel, 0);
    }

    private BlockPos reachableStoreSite(BlockPos barrel) {
        if (entity.getPos().squaredDistanceTo(Vec3d.ofCenter(barrel)) <= 9) return entity.getBlockPos();
        BlockPos best = null;
        double bestDistance = Double.POSITIVE_INFINITY;
        for (int[] offset : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            BlockPos stand = barrel.add(offset[0], 0, offset[1]);
            Path path = entity.getNavigation().findPathTo(stand, 0);
            if (path == null || !path.reachesTarget()) continue;
            double distance = stand.getSquaredDistance(entity.getPos());
            if (distance < bestDistance) { best = stand; bestDistance = distance; }
        }
        return best;
    }

    private boolean cityAssignmentVisible(ServerWorld world, UUID leader, BlockPos barrel, BlockPos crop) {
        return cityAssignmentVisible(world,leader,barrel,crop,null);
    }
    private boolean cityAssignmentVisible(ServerWorld world, UUID leader, BlockPos barrel, BlockPos crop, Trace trace) {
        if (!(world.getEntity(leader) instanceof VillagerEntity chief)) return check(trace,"visible.chiefPresent",false);
        if (blocked(trace,"visible.residentOutOfRange",chief.squaredDistanceTo(entity)>24*24)
                || !check(trace,"visible.resident",CityFoodScope.visibleResident(world,chief,entity))
                || blocked(trace,"visible.barrelOutOfRange",chief.getPos().squaredDistanceTo(Vec3d.ofCenter(barrel))>24*24)
                || !check(trace,"visible.barrel",CityFoodScope.visible(world,chief,barrel))) return false;
        return crop==null || chief.getPos().squaredDistanceTo(Vec3d.ofCenter(crop))<=24*24
                && CityFoodScope.visible(world,chief,crop);
    }

    /** City orders never choose an unloaded or protected destination outside their charter. */
    private BlockPos reachableCitySite(ServerWorld world, UUID cityId, BlockPos target) {
        return reachableCitySite(world,cityId,target,false);
    }
    private BlockPos reachableCitySite(ServerWorld world, UUID cityId, BlockPos target, boolean requirePath) {
        return reachableCitySite(world,cityId,target,requirePath,null);
    }
    private BlockPos reachableCitySite(ServerWorld world,UUID cityId,BlockPos target,boolean requirePath,Trace trace) {
        var city=CityRegistryState.get(world).residentOwner(entity.getUuid());
        if(blocked(trace,"path.ownerAbsent",city==null)||blocked(trace,"path.cityMismatch",!cityId.equals(city.id())))return null;
        if(!requirePath&&entity.getPos().squaredDistanceTo(Vec3d.ofCenter(target))<=9)
            return check(trace,"path.nearChunkLoaded",world.isChunkLoaded(entity.getBlockPos()))&&check(trace,"path.nearEditable",city.allowsEdit(entity.getBlockPos()))
                    ?entity.getBlockPos():null;
        BlockPos best=null;double bestDistance=Double.POSITIVE_INFINITY;
        for(int[] offset:new int[][]{{1,0},{-1,0},{0,1},{0,-1}}) {
            BlockPos stand=target.add(offset[0],0,offset[1]);
            if(!world.isChunkLoaded(stand)){if(trace!=null)fact(trace,"path."+stand,"unloaded");continue;}
            if(!city.allowsEdit(stand)){if(trace!=null)fact(trace,"path."+stand,"protected");continue;}
            Path path=entity.getNavigation().findPathTo(stand,0);
            if(path==null){if(trace!=null)fact(trace,"path."+stand,"null");continue;}
            boolean reaches=path.reachesTarget();if(trace!=null)fact(trace,"path."+stand,"reachesTarget="+reaches);if(!reaches)continue;
            double distance=stand.getSquaredDistance(entity.getPos());
            if(distance<bestDistance){best=stand;bestDistance=distance;}
        }
        return best;
    }

    private BlockPos reachableEnterpriseSite(ServerWorld world,UUID cityId,BlockPos target) {
        return ((dev.zyzy.jev.debug.NavigationPreviewAccess)entity.getNavigation())
                .jev$withNavigationPreview(()->reachableCitySite(world,cityId,target));
    }

    private void executeStoreNavigation() {
        // A paid delivery with an exact route must leave navigation replacements to vanilla.
        if(storeLaborRoute!=null)return;
        if (storeDestination == null) return;
        var brain = entity.getBrain();
        if (ownedWalkTarget == null || brain.getOptionalRegisteredMemory(MemoryModuleType.WALK_TARGET).orElse(null) != ownedWalkTarget) {
            ownedWalkTarget = new WalkTarget(storeDestination, 0.5f, 1);
            brain.remember(MemoryModuleType.WALK_TARGET, ownedWalkTarget);
        }
        var navigation = entity.getNavigation();
        if (navigation.isIdle() || entity.age % 20 == 0) {
            var previousPath = navigation.getCurrentPath();
            boolean started = navigation.startMovingTo(storeDestination.getX() + 0.5,
                    storeDestination.getY(), storeDestination.getZ() + 0.5, 0.5);
            // Native navigation may report success while reusing another task's path to the same target.
            if (started && storeLaborContract != null && navigation.getCurrentPath() != previousPath) {
                storeDirectPath = navigation.getCurrentPath();
            }
        }
    }

    private Activity storeActivity(ServerWorld world) {
        return entity.getBrain().getSchedule().getActivityForTime((int) (world.getTimeOfDay() % 24000L));
    }

    private boolean storePathAllowed(ServerWorld world, CityRegistryState.City city, Path path) {
        for (int i = 0; i < path.getLength(); i++) {
            var node = path.getNodePos(i);
            if (!city.allowsEdit(node) || world.isOutOfHeightLimit(node) || !world.isChunkLoaded(node)
                    || !world.getWorldBorder().contains(node)) return false;
        }
        return true;
    }

    private boolean retainStoreRouteDuringIdle(ServerWorld world) {
        var brain = entity.getBrain();
        var navigation = entity.getNavigation();
        var path = navigation.getCurrentPath();
        var remembered = brain.getOptionalRegisteredMemory(MemoryModuleType.PATH).orElse(null);
        var city = CityRegistryState.get(world).residentOwner(id());
        if (ownedWalkTarget == null || brain.getOptionalRegisteredMemory(MemoryModuleType.WALK_TARGET).orElse(null) != ownedWalkTarget
                || navigation.isIdle() || path != storeDirectPath || remembered != path
                || !OwnedRouteInstallation.matchesEndpoint(path, storeDestination) || !storeDestination.equals(navigation.getTargetPos())
                || city == null || !storePathAllowed(world, city, path)) return false;
        // The exact direct route is already running. Keep the same objects across the schedule transition.
        storeLaborRoute = new PublicLaborRoutineHandoff.Installed(path, ownedWalkTarget);
        return true;
    }

    private void tickStore() {
        if (!(entity.getWorld() instanceof ServerWorld world) || storeChiefId == null) {
            releaseStore("invalidated"); return;
        }
        if (world.getTime() >= storeUntil) {
            releaseStore("timeout"); return;
        }
        if (storeLaborContract != null) {
            var contract = PublicManualLabor.acceptedDelivery(EmeraldLaborState.lookup(world), storeLaborContract, id(), world.getTime());
            if (contract == null || !contract.city().equals(storeCityId) || !contract.chief().equals(storeChiefId)
                    || !contract.store().equals(storeBarrel)) {
                releaseStore("contract-inactive"); return;
            }
        }
        if (entity.isSleeping() || entity.hasCustomer()
                || entity.isAiDisabled() || entity.isBaby()) {
            releaseStore("invalidated-state"); return;
        }
        if (storeRemoteOrder && !VillageChiefService.get(entity.getServer()).remoteMode()) {
            releaseStore("invalidated-mode"); return;
        }
        if (storeCityId==null ? !storeBarrel.equals(VillageStoreState.get(world).forChief(storeChiefId))
                : !CityFoodScope.authorized(world,storeCityId,storeChiefId,entity,storeBarrel,null)
                    ||storeKnowledgeEpoch!=CityRegistryState.get(world).knowledgeEpoch(storeCityId)) {
            releaseStore("invalidated-registration"); return;
        }
        var chief = world.getEntity(storeChiefId);
        // Proposals retain range checks; accepted contract cargo does not require the chief's escort.
        if (!(chief instanceof VillagerEntity villager) || !villager.isAlive()
                || !villager.getCommandTags().contains(VillageChiefService.CHIEF_TAG)) {
            releaseStore("invalidated-chief"); return;
        }
        if (!world.isChunkLoaded(storeBarrel)
                || !((storeCityId==null ? world.getBlockEntity(storeBarrel)
                    : new LoadedBlockView(world).getBlockEntity(storeBarrel)) instanceof BarrelBlockEntity barrel)
                || barrel.getLootTable() != null) {
            releaseStore("invalidated-barrel"); return;
        }
        Activity scheduled = storeActivity(world);
        if (!PublicManualLabor.deliveryActivity(scheduled, storeLaborContract != null)) {
            releaseStore("schedule-changed"); return;
        }
        boolean atStore = entity.getPos().squaredDistanceTo(Vec3d.ofCenter(storeBarrel)) <= 9;
        if (scheduled == Activity.IDLE && storeLaborRoute == null && !atStore && !retainStoreRouteDuringIdle(world)) {
            releaseStore("navigation-unavailable"); return;
        }
        if(storeLaborRoute!=null) {
            var brain=entity.getBrain();
            var walk=brain.getOptionalRegisteredMemory(MemoryModuleType.WALK_TARGET).orElse(null);
            var remembered=brain.getOptionalRegisteredMemory(MemoryModuleType.PATH).orElse(null);
            var currentPath=entity.getNavigation().getCurrentPath();
            if(walk!=null&&walk!=storeLaborRoute.walk()
                    ||remembered!=null&&remembered!=storeLaborRoute.path()
                    ||currentPath!=null&&currentPath!=storeLaborRoute.path()) {
                releaseStore("navigation-changed");return;
            }
            // Vanilla may clear finished inputs on arrival. Away from the store, loss ends this route.
            if(!atStore && (walk==null || remembered==null || currentPath==null || entity.getNavigation().isIdle())) {
                releaseStore("navigation-unavailable");return;
            }
        }
        ItemStack current = entity.getInventory().getStack(storeSlot);
        int cityReserve=storeCityId==null?0:storeLaborContract==null?citySlotReserve(storeCityId,storeSlot):
                dev.zyzy.jev.city.economy.EmeraldLaborCargo.slotReserve(entity.getInventory(),storeSlot,laborDeliveryReserve(storeCityId,storeLaborContract));
        if (storeCityId==null ? !VillageStoreTransfer.accepted(current)
                || entity.getVillagerData().getProfession()==VillagerProfession.FARMER
                    &&VillageStoreTransfer.plantingSeed(current)&&current.getCount()<=1
                : cityReserve<0||(storeLaborContract!=null?!current.isOf(Items.CARROT):!CityFoodItems.supported(current))
                    ||current.getCount()<=cityReserve) {
            releaseStore("cargo-changed");return;
        }
        if (!ItemStack.areItemsAndComponentsEqual(current, storeItem)
                ||storePublicLimit>0&&current.getCount()!=storeItem.getCount()) {
            releaseStore("cargo-changed"); return;
        }
        if (atStore) {
            int reserve = storeCityId!=null?cityReserve:
                    entity.getVillagerData().getProfession() == VillagerProfession.FARMER
                    && VillageStoreTransfer.plantingSeed(current) ? 1 : 0;
            int moved = storeLaborContract == null ? VillageStoreTransfer.move(entity.getInventory(), storeSlot, barrel, reserve, storePublicLimit>0?storePublicLimit:16)
                    : VillageStoreTransfer.move(entity.getInventory(), storeSlot, barrel, reserve, storeLaborLimit);
            if (moved > 0) {
                lastStoreMoved = moved;
                lastStoredItem = net.minecraft.registry.Registries.ITEM.getId(storeItem.getItem()).toString();
                storeExecuted++;
                releaseStore("stored");
            } else releaseStore("store-full");
            return;
        }
        executeStoreNavigation();
    }

    private void releaseStore(String result) {
        if (storeBarrel == null) return;
        if(storeCityId!=null&&storeLaborContract==null)recordPersonalFoodResult("STORE",
                (storePublicLimit>0?"selected="+storePublicLimit+",":"")+result+(result.equals("stored")?":"+lastStoreMoved+",item="+lastStoredItem:""),true);
        if(storePublicJev && result.equals("stored")) {executed++;publicWorkCompleted++;}
        storePublicJev=false;storePublicLimit=0;
        UUID finishedCity=storeCityId,finishedLeader=storeChiefId;
        UUID finishedLabor = storeLaborContract;
        int finishedMoved = result.equals("stored") ? lastStoreMoved : 0;
        long finishedEpoch=storeKnowledgeEpoch;
        if (entity.getWorld() instanceof ServerWorld world)
            CityFoodAudit.orderEvent(world, storeCityId, entity.getUuid(), auditControllerId, storeChiefId, "STORE",
                    storeAccepted, storeSource, "finished", result, storeBarrel,
                    result.equals("stored") ? lastStoreMoved : 0);
        if (entity.getServer() != null) VillageChiefService.get(entity.getServer()).releaseOrder(this);
        if(storeLaborRoute!=null) {
            NativeWaterSurvival.releaseExact(entity,storeLaborRoute.walk(),storeLaborRoute.path());
            if(ownedWalkTarget==storeLaborRoute.walk())ownedWalkTarget=null;
            storeLaborRoute=null;
        } else if (finishedLabor != null) {
            NativeWaterSurvival.releaseExact(entity, ownedWalkTarget, storeDirectPath);
            ownedWalkTarget = null;
        } else releaseWalkTarget();
        storeDirectPath = null;
        storeChiefId = null;
        storeCityId = null;
        storeLaborContract = null; storeLaborLimit = 0;
        storeBarrel = null;
        storeDestination = null;
        storeItem = null;
        storeRemoteOrder = false;
        storeSource = null;
        action = Action.IDLE;
        provider = "vanilla";
        lastStoreResult = result;
        if (finishedLabor != null && entity.getWorld() instanceof ServerWorld world) {
            nextRoutineTick = Math.max(nextRoutineTick, world.getTime() + 20);
            dev.zyzy.jev.city.economy.EmeraldLaborService.storeFinished(world, finishedLabor, entity.getUuid(), finishedMoved, result);
        }
        if(entity.getWorld() instanceof ServerWorld world&&entity.getServer()!=null) {
            if(finishedLabor==null)VillageChiefService.get(entity.getServer()).cityFoodWorkFinished(world,finishedCity,finishedLeader,finishedEpoch,Action.STORE,result,id());
            else VillageChiefService.get(entity.getServer()).cityOrderFinished(world,finishedCity,finishedLeader,finishedEpoch,result);
        }
    }

    public boolean canChiefFarm(BlockPos crop, BlockPos store) {
        if(childChoice.pending()) return false;
        if (!(entity.getWorld() instanceof ServerWorld world) || !entity.isAlive() || entity.isRemoved()
                || purchaseToken != null
                || entity.isAiDisabled() || entity.isBaby() || entity.isSleeping() || entity.hasCustomer()
                || danger() || routineAction != Action.IDLE || storeBarrel != null || farmCrop != null || breadOrder!=null
                || buildAnchor != null
                || scheduledRoutine() != Action.WORK || !routineSiteValid(Action.WORK)
                || !VillageFarmHarvest.eligible(world, entity, crop, store)) return false;
        return reachableStoreSite(crop) != null;
    }

    public boolean assignChiefFarm(UUID leader, BlockPos crop, BlockPos store, String source) {
        if (!(entity.getWorld() instanceof ServerWorld world)
                || !VillageFarmState.get(world).forChief(leader).contains(crop)
                || !store.equals(VillageStoreState.get(world).forChief(leader))
                || !canChiefFarm(crop, store)) return false;
        var leaderEntity = world.getEntity(leader);
        if (!(leaderEntity instanceof VillagerEntity chief) || !chief.isAlive()
                || !chief.getCommandTags().contains(VillageChiefService.CHIEF_TAG)
                || chief.squaredDistanceTo(entity) > 24 * 24) return false;
        BlockPos destination = reachableStoreSite(crop);
        if (destination == null) return false;
        return beginFarm(null,leader,crop,store,destination,source,world);
    }

    public boolean canCityFarm(UUID cityId, UUID leader, BlockPos crop, BlockPos store) {
        return ((dev.zyzy.jev.debug.NavigationPreviewAccess)entity.getNavigation())
                .jev$withNavigationPreview(()->canCityFarm(cityId,leader,crop,store,false));
    }
    private boolean cityHarvestWorksiteValid(ServerWorld world) {
        if(!routineSiteValid(Action.WORK))return false;
        var site=routineSite(Action.WORK);
        var view=new LoadedBlockView(world);
        return site!=null&&view.getBlockState(site.pos()).isOf(Blocks.COMPOSTER)&&view.complete();
    }
    private boolean canCityFarm(UUID cityId, UUID leader, BlockPos crop, BlockPos store, boolean checkingOwnOffer) {
        return cityFarmFailure(cityId,leader,crop,store,checkingOwnOffer)==null;
    }
    private String cityFarmFailure(UUID cityId, UUID leader, BlockPos crop, BlockPos store, boolean checkingOwnOffer) {
        if(!(entity.getWorld() instanceof ServerWorld world))return "farm-world-unavailable";
        var personalFailure=publicWorkContextFailure(Action.FARM);
        if(personalFailure!=null)return personalFailure;
        var registered=CityRegistryState.get(world).cropPlot(cityId,crop);
        if(registered==null)return "farm-registration-unavailable";
        if(!cityOrderIdle(checkingOwnOffer))return "farm-controller-busy";
        if(!CityFoodScope.authorizedCrop(world,cityId,leader,entity,store,crop,registered.type()))return "farm-scope-invalid";
        if(!cityAssignmentVisible(world,leader,store,crop))return "farm-sight-unavailable";
        if(cityCarrotReserve(cityId)<0)return "farm-food-knowledge-unknown";
        var chief=world.getEntity(leader);
        if(!(chief instanceof VillagerEntity villager)||!dev.zyzy.jev.city.CityFoodKnowledge.farmAvailable(world,
                CityRegistryState.get(world).residentOwner(entity.getUuid()),villager,id()))return "farm-demand-or-local-knowledge-unavailable";
        if(scheduledRoutine()!=Action.WORK)return "farm-work-time-changed";
        if(!cityHarvestWorksiteValid(world))return "farm-worksite-unavailable";
        if(!VillageFarmHarvest.eligibleCityYield(world,entity,crop))return "farm-crop-or-inventory-unavailable";
        return reachableCitySite(world,cityId,crop)==null?"farm-route-unavailable":null;
    }

    public boolean assignCityFarm(UUID cityId, UUID leader, BlockPos crop, BlockPos store, String source) {
        if(!(entity.getWorld() instanceof ServerWorld world))return rejectPublicWork("farm-world-unavailable");
        var navigation=(dev.zyzy.jev.debug.NavigationPreviewAccess)entity.getNavigation();
        var failure=navigation.jev$withNavigationPreview(()->cityFarmFailure(cityId,leader,crop,store,false));
        if(failure!=null)return rejectPublicWork(failure);
        var chief=world.getEntity(leader);
        if(!(chief instanceof VillagerEntity villager)||villager.squaredDistanceTo(entity)>24*24)
            return rejectPublicWork("farm-chief-unavailable-or-distant");
        BlockPos destination=navigation.jev$withNavigationPreview(()->reachableCitySite(world,cityId,crop));
        if(destination==null)return rejectPublicWork("farm-route-unavailable");
        var city=CityRegistryState.get(world).residentOwner(entity.getUuid());
        farmPermit=dev.zyzy.jev.city.CityFoodKnowledge.issue(world,city,villager,entity.getUuid(),crop,store);
        if(farmPermit==null)return rejectPublicWork("farm-permit-unavailable");
        if(!beginFarm(cityId,leader,crop,store,destination,source,world)) {
            dev.zyzy.jev.city.CityFoodKnowledge.finish(world,city,farmPermit);farmPermit=null;
            return rejectPublicWork("farm-installation-rejected");
        }
        farmCityYield=true;
        farmMatureCrop=new LoadedBlockView(world).getBlockState(crop);
        return true;
    }

    /** Economic production has its own finite model-approved contract, not the D2 food-demand permit. */
    public String enterpriseWorkReadiness(UUID cityId,BlockPos workstation,BlockPos store,BlockPos crop) {
        // This synchronous call obtains its own result, never a previous candidate's cached diagnostic.
        return canEnterpriseWork(cityId,workstation,store,crop)?"ready":lastEnterprisePreview;
    }
    public boolean canEnterpriseWork(UUID cityId,BlockPos workstation,BlockPos store,BlockPos crop) {
        lastEnterprisePreview="entity-world";
        if (!(entity.getWorld() instanceof ServerWorld world))return false;
        lastEnterprisePreview="controller-busy";
        if (!enterpriseOrderIdle() || active || chiefId != null
                || foodTracked || foodRequested || childApproach.active() || childApproachRequested || childChoiceRequested
                || routineRequested)return false;
        lastEnterprisePreview="work-schedule";if(scheduledRoutine()!=Action.WORK)return false;
        lastEnterprisePreview="work-poi";if(!routineSiteValid(Action.WORK))return false;
        lastEnterprisePreview="profession";if(entity.getVillagerData().getProfession()!=VillagerProfession.FARMER)return false;
        var cities=CityRegistryState.lookup(world);var city=cities==null?null:cities.residentOwner(id());
        var blocks=new LoadedBlockView(world);
        lastEnterprisePreview="city-authority";
        if(city==null||!city.id().equals(cityId)||!city.allowsEdit(entity.getBlockPos())||!city.allowsEdit(crop)
                ||!city.allowsEdit(store)||!city.allowsEdit(workstation))return false;
        lastEnterprisePreview="enterprise-workstation";if(!blocks.getBlockState(workstation).isOf(Blocks.COMPOSTER))return false;
        lastEnterprisePreview="crop-farmland";
        if(!blocks.getBlockState(crop).isOf(Blocks.CARROTS)||!blocks.getBlockState(crop.down()).isOf(Blocks.FARMLAND))return false;
        lastEnterprisePreview="barrel";
        if(!(blocks.getBlockEntity(store) instanceof BarrelBlockEntity barrel)||barrel.getLootTable()!=null)return false;
        lastEnterprisePreview="blocks-loaded";if(!blocks.complete())return false;
        lastEnterprisePreview="mob-griefing";if(!world.getGameRules().getBoolean(net.minecraft.world.GameRules.DO_MOB_GRIEFING))return false;
        lastEnterprisePreview="inventory-guard";
        if(!dev.zyzy.jev.city.durability.FoodInventoryGuard.operationAllowed(entity.getInventory(),barrel))return false;
        lastEnterprisePreview="store-path";if(reachableEnterpriseSite(world,cityId,store)==null)return false;
        lastEnterprisePreview="crop-path";if(reachableEnterpriseSite(world,cityId,crop)==null)return false;
        lastEnterprisePreview="ready";return true;
    }
    public boolean assignEnterpriseWork(UUID jobId) {
        if(waterSurvivalRequired())return false;
        if(jobId==null||!(entity.getWorld() instanceof ServerWorld world))return false;
        if(jobId.equals(enterpriseJob))return true;
        var job=dev.zyzy.jev.city.economy.EmeraldEnterpriseProduction.job(world,jobId);
        if(job==null||job.terminal()||!job.worker().equals(id())||!enterpriseOrderIdle()||active||chiefId!=null
                ||foodTracked||foodRequested||childApproach.active()||childApproachRequested||childChoiceRequested
                ||routineRequested
                ||scheduledRoutine()!=Action.WORK||!routineSiteValid(Action.WORK)
                ||!dev.zyzy.jev.city.economy.EmeraldEnterpriseProduction.valid(world,job,entity))return false;
        var destination=reachableEnterpriseSite(world,job.city(),dev.zyzy.jev.city.economy.EmeraldEnterpriseProduction.target(job));
        if(destination==null)return false;
        if(routineAction!=Action.IDLE)releaseRoutine();
        cancelChildApproach("enterprise-work");cancelChildChoice("enterprise-work");
        entity.getBrain().stopAllTasks(world,entity);
        enterpriseJob=jobId;enterpriseDestination=destination;enterpriseUntil=world.getTime()+900;
        action=Action.FARM;provider="jev-enterprise-work";executeEnterpriseNavigation();return true;
    }
    private Path enterprisePath;
    private boolean ownsEnterpriseWork() {
        if(waterSurvivalRequired())return false;
        if(enterpriseJob==null||!(entity.getWorld() instanceof ServerWorld world)||!world.getServer().isOnThread()
                ||world.getEntity(id())!=entity||danger()||entity.isSleeping()||entity.hasCustomer()||entity.isAiDisabled()
                ||entity.isBaby()||world.getTime()>=enterpriseUntil||scheduledRoutine()!=Action.WORK)return false;
        var job=dev.zyzy.jev.city.economy.EmeraldEnterpriseProduction.job(world,enterpriseJob);
        return job!=null&&!job.terminal()&&dev.zyzy.jev.city.economy.EmeraldEnterpriseProduction.valid(world,job,entity);
    }
    private void executeEnterpriseNavigation() {
        if(waterSurvivalRequired()||enterpriseDestination==null)return;
        var brain=entity.getBrain();
        if(ownedWalkTarget==null||brain.getOptionalRegisteredMemory(MemoryModuleType.WALK_TARGET).orElse(null)!=ownedWalkTarget) {
            ownedWalkTarget=new WalkTarget(enterpriseDestination,0.5f,1);brain.remember(MemoryModuleType.WALK_TARGET,ownedWalkTarget);
        }
        if(entity.getNavigation().isIdle()||entity.age%20==0)
            if(entity.getNavigation().startMovingTo(enterpriseDestination.getX()+0.5,enterpriseDestination.getY(),enterpriseDestination.getZ()+0.5,0.5))
                enterprisePath=entity.getNavigation().getCurrentPath();
    }
    private void tickEnterpriseWork() {
        if(!(entity.getWorld() instanceof ServerWorld world)||!ownsEnterpriseWork()){releaseEnterpriseWork("interrupted");return;}
        var job=dev.zyzy.jev.city.economy.EmeraldEnterpriseProduction.job(world,enterpriseJob);
        var target=dev.zyzy.jev.city.economy.EmeraldEnterpriseProduction.target(job);
        if(entity.getPos().squaredDistanceTo(Vec3d.ofCenter(target))<=9) {
            if(!dev.zyzy.jev.city.economy.EmeraldEnterpriseProduction.advance(world,enterpriseJob,entity)) {
                releaseEnterpriseWork("operation-unavailable");return;
            }
            var updated=dev.zyzy.jev.city.economy.EmeraldEnterpriseProduction.job(world,enterpriseJob);
            if(updated.terminal()){releaseEnterpriseWork("completed");return;}
            releaseWalkTarget();enterpriseDestination=reachableCitySite(world,updated.city(),dev.zyzy.jev.city.economy.EmeraldEnterpriseProduction.target(updated));
            if(enterpriseDestination==null){releaseEnterpriseWork("route-unavailable");return;}
        }
        executeEnterpriseNavigation();
    }
    private void releaseEnterpriseWork(String reason) {
        if(enterpriseJob==null)return;var id=enterpriseJob;
        enterpriseJob=null;enterpriseDestination=null;enterprisePath=null;releaseWalkTarget();action=Action.IDLE;provider="vanilla";
        if(entity.getWorld() instanceof ServerWorld world) {
            dev.zyzy.jev.city.economy.EmeraldEnterpriseProduction.interrupt(world,id,reason);
            nextRoutineTick=Math.max(nextRoutineTick,world.getTime()+20);
        }
    }
    public boolean canLaborFarm(UUID cityId, UUID leader, BlockPos crop, BlockPos store) {
        return canLaborFarm(cityId,leader,crop,store,SeedSource.PRIVATE_SEED);
    }
    public boolean canLaborFarm(UUID cityId,UUID leader,BlockPos crop,BlockPos store,SeedSource seedSource) {
        if(seedSource==null||!(entity.getWorld() instanceof ServerWorld world)||!world.getServer().isOnThread())return false;
        return ((dev.zyzy.jev.debug.NavigationPreviewAccess)entity.getNavigation()).jev$withNavigationPreview(
                ()->canLaborFarmInPreview(world,cityId,leader,crop,store,seedSource));
    }
    private boolean canLaborFarmInPreview(ServerWorld world,UUID cityId,UUID leader,BlockPos crop,BlockPos store,SeedSource seedSource) {
        return laborOrderIdle()
                && VillageChiefService.get(entity.getServer()).remoteMode()
                && CityFoodScope.authorized(world, cityId, leader, entity, store, crop)
                && cityAssignmentVisible(world, leader, store, crop)
                && cityCarrotReserve(cityId) >= 0
                && new LoadedBlockView(world).getBlockState(crop).isOf(Blocks.CARROTS)
                && scheduledRoutine() == Action.WORK && routineSiteValid(Action.WORK)
                && (seedSource==SeedSource.HARVEST_YIELD
                    ?VillageFarmHarvest.eligibleYieldSeed(world,entity,crop,store):VillageFarmHarvest.eligibleLabor(world, entity, crop, store))
                && reachableCitySite(world, cityId, crop) != null;
    }
    /** Read-only conditional commute preview: no remote crop state or public inventory read. */
    public boolean canLaborCommute(UUID cityId,UUID leader,BlockPos crop,BlockPos store,SeedSource source) {
        return canLaborCommute(cityId,leader,crop,store,source,false);
    }
    /** The service must independently bind actual point reading/consent; this only previews physical capability. */
    public boolean canNoticeLaborCommute(UUID cityId,UUID leader,BlockPos crop,BlockPos store,SeedSource source){
        return canLaborCommute(cityId,leader,crop,store,source,true);
    }
    private boolean withinFarmReach(BlockPos crop) {
        return entity.getPos().squaredDistanceTo(Vec3d.ofCenter(crop))<=9;
    }

    private boolean publicFarmStandingAllowed(ServerWorld world,CityRegistryState.City city) {
        var feet=entity.getBlockPos();
        return city!=null&&city.allowsEdit(feet)&&world.isChunkLoaded(feet)
                &&!world.isOutOfHeightLimit(feet)&&world.getWorldBorder().contains(feet);
    }

    private boolean ownsFarmWorkCommute() {
        return ownsExactWorkCommute()
                &&entity.getBrain().getOptionalRegisteredMemory(MemoryModuleType.PATH).orElse(null)
                    ==entity.getNavigation().getCurrentPath();
    }

    private boolean canLaborCommute(UUID cityId,UUID leader,BlockPos crop,BlockPos store,SeedSource source,boolean publicNotice) {
        if(source==null||!(entity.getWorld() instanceof ServerWorld world)||!world.getServer().isOnThread())return false;
        var trace=LaborCandidateTrace.begin(world,entity.getUuid(),cityId,crop,store,source);
        if(trace!=null){fact(trace,"routineAction",String.valueOf(routineAction));fact(trace,"publicNotice",publicNotice);}
        return finish(trace,((dev.zyzy.jev.debug.NavigationPreviewAccess)entity.getNavigation()).jev$withNavigationPreview(()->{
            if(!laborOrderIdle(trace)||!check(trace,"chief.remoteMode",VillageChiefService.get(entity.getServer()).remoteMode())
                    ||!check(trace,"city.authorized",CityFoodScope.authorized(world,cityId,leader,entity,store,crop))
                    ||!dev.zyzy.jev.city.economy.PublicManualLabor.employedAdult(entity,trace)
                    ||!check(trace,"world.mobGriefing",world.getGameRules().getBoolean(net.minecraft.world.GameRules.DO_MOB_GRIEFING))
                    ||!dev.zyzy.jev.city.economy.PublicManualLabor.workTimeAndSite(entity,trace)||blocked(trace,"city.negativeCarrotReserve",cityCarrotReserve(cityId)<0))return false;
            var chief=world.getEntity(leader);var plot=CityRegistryState.get(world).cropPlot(cityId,crop);
            if(!(chief instanceof VillagerEntity villager)){check(trace,"chief.loadedVillager",false);return false;}
            return (publicNotice||check(trace,"chief.workerRange",villager.squaredDistanceTo(entity)<=24*24)
                        &&check(trace,"chief.visibleResident",CityFoodScope.visibleResident(world,villager,entity)))
                    &&check(trace,"plot.present",plot!=null)&&check(trace,"plot.carrot",plot.type()==CityRegistryState.CropType.CARROT)
                    &&(source!=SeedSource.PRIVATE_SEED||check(trace,"seed.privateSlot",dev.zyzy.jev.city.economy.EmeraldLaborCargo.seedSlot(entity.getInventory())>=0))
                    &&(withinFarmReach(crop)
                        ?check(trace,"path.nearStandingAllowed",publicFarmStandingAllowed(world,CityRegistryState.get(world).residentOwner(id())))
                            &&check(trace,"labor.nearOwnWork",routineAction==Action.IDLE||ownsFarmWorkCommute())
                        :check(trace,"path.reachableCitySite",reachableCitySite(world,cityId,crop,true,trace)!=null));
        }));
    }
    private SeedSource laborSeedSource(UUID contractId) {
        if(!(entity.getWorld() instanceof ServerWorld world))return null;
        var state=dev.zyzy.jev.city.economy.EmeraldLaborState.lookup(world);var c=state==null?null:state.contract(contractId);
        return c!=null&&c.worker().equals(id())?c.seedSource():null;
    }
    private int laborDeliveryReserve(UUID cityId,UUID contractId) {
        int old=laborSeedReserve(cityId);var source=laborSeedSource(contractId);if(old<0||source==null)return -1;
        if(source==SeedSource.PRIVATE_SEED)return old;
        var c=dev.zyzy.jev.city.economy.EmeraldLaborState.lookup((ServerWorld)entity.getWorld()).contract(contractId);
        return c.city().equals(cityId)?dev.zyzy.jev.city.economy.EmeraldLaborCargo.deliveryReserve(entity.getInventory(),c.remaining()):-1;
    }
    public boolean assignLaborFarm(UUID contractId, UUID cityId, UUID leader, BlockPos crop, BlockPos store) {
        if (!(entity.getWorld() instanceof ServerWorld world) || contractId == null
                || !canLaborCommute(cityId,leader,crop,store,laborSeedSource(contractId),dev.zyzy.jev.city.economy.EmeraldLaborState.get(world).noticeContract(contractId))
                || !dev.zyzy.jev.city.economy.EmeraldLaborService.active(world, contractId, entity.getUuid())) return false;
        var contract=dev.zyzy.jev.city.economy.EmeraldLaborState.lookup(world).contract(contractId);
        if(contract.stage()!=dev.zyzy.jev.city.economy.EmeraldLaborState.Stage.HARVESTING
                ||!contract.city().equals(cityId)||!contract.chief().equals(leader)||!contract.crop().equals(crop)||!contract.store().equals(store))return false;
        var city=CityRegistryState.get(world).residentOwner(id());
        // Resolve all fallible world inputs before the successful native install retires own WORK.
        long epoch=CityRegistryState.get(world).knowledgeEpoch(cityId);
        boolean yielding=routineAction!=Action.IDLE;
        BlockPos destination=null;
        dev.zyzy.jev.city.PublicLaborRoutineHandoff.Installed installed=null;
        if(withinFarmReach(crop)) {
            // This branch passed the same standing and exact own WORK checks in canLaborCommute.
            if(yielding) {
                dev.zyzy.jev.city.NativeWaterSurvival.releaseExact(entity,ownedWalkTarget,entity.getNavigation().getCurrentPath());
                releaseRoutine();
            }
        } else {
            destination=((dev.zyzy.jev.debug.NavigationPreviewAccess)entity.getNavigation())
                    .jev$withNavigationPreview(()->reachableCitySite(world,cityId,crop));
            if(destination==null||yielding&&ownedWalkTarget==null)return false;
            installed=dev.zyzy.jev.city.PublicLaborRoutineHandoff.install(entity,destination,path->{
                for(int i=0;i<path.getLength();i++){
                    var node=path.getNodePos(i);
                    if(!city.allowsEdit(node)||world.isOutOfHeightLimit(node)||!world.isChunkLoaded(node)||!world.getWorldBorder().contains(node))return false;
                }
                return true;
            },yielding?ownedWalkTarget:null,this::releaseRoutine);
            if(installed==null)return false;
        }
        beginFarmState(cityId,leader,crop,store,destination,"deepseek-economy-contract",world,epoch,"carrots");
        farmPermit=null;
        farmLaborContract=contractId;
        if(installed!=null) {
            farmLaborPath=installed.path();
            ownedWalkTarget=installed.walk();
        }
        auditFarmStart(world);
        return true;
    }

    private boolean beginFarm(UUID cityId, UUID leader, BlockPos crop, BlockPos store,
                              BlockPos destination, String source, ServerWorld world) {
        if(childChoice.pending()) return false;
        cancelChildApproach("chief-farm-preemption");
        cancelChildChoice("chief-farm-preemption");
        beginFarmState(cityId,leader,crop,store,destination,source,world,
                cityId==null?0:CityRegistryState.get(world).knowledgeEpoch(cityId),
                VillageFarmHarvest.cropName(cityId==null?world.getBlockState(crop):new LoadedBlockView(world).getBlockState(crop)));
        executeFarmNavigation();auditFarmStart(world);
        return true;
    }
    private void beginFarmState(UUID cityId,UUID leader,BlockPos crop,BlockPos store,BlockPos destination,
                                String source,ServerWorld world,long epoch,String cropName) {
        farmPublicJev=false;
        farmCityYield=false;farmMatureCrop=null;
        farmCityId=cityId;
        farmLaborContract = null;
        farmLaborPath=null;
        farmKnowledgeEpoch=epoch;
        farmChiefId = leader;
        farmCrop = crop.toImmutable();
        farmCropName=cropName;
        farmStore = store.toImmutable();
        farmDestination = destination;
        farmUntil = world.getTime() + 900;
        farmAccepted++;
        farmSource = source;
        farmOrderHarvestStart = farmHarvested;
        farmRemoteOrder = source.startsWith("deepseek-");
        lastFarmResult = destination==null?"at-worksite":"moving";
        action = Action.FARM;
        provider = (cityId==null?"chief-":"city-chief-") + source;
        VillageChiefService.get(entity.getServer()).registerOrder(this);
    }
    private void auditFarmStart(ServerWorld world) {
        CityFoodAudit.orderEvent(world, farmCityId, entity.getUuid(), auditControllerId, farmChiefId, "FARM",
                farmAccepted, farmSource, "accepted", lastFarmResult, farmCrop, 0);
    }

    private void executeFarmNavigation() {
        if (farmDestination == null) return;
        var brain = entity.getBrain();
        if (ownedWalkTarget == null || brain.getOptionalRegisteredMemory(MemoryModuleType.WALK_TARGET).orElse(null) != ownedWalkTarget) {
            ownedWalkTarget = new WalkTarget(farmDestination, 0.5f, 1);
            brain.remember(MemoryModuleType.WALK_TARGET, ownedWalkTarget);
        }
        if (entity.getNavigation().isIdle() || entity.age % 20 == 0)
            entity.getNavigation().startMovingTo(farmDestination.getX() + 0.5,
                    farmDestination.getY(), farmDestination.getZ() + 0.5, 0.5);
    }

    private void tickFarm() {
        if (!(entity.getWorld() instanceof ServerWorld world) || farmChiefId == null) {
            releaseFarm("invalidated"); return;
        }
        if (world.getTime() >= farmUntil) {
            releaseFarm("timeout"); return;
        }
        if (farmLaborContract != null
                && !dev.zyzy.jev.city.economy.EmeraldLaborService.active(world, farmLaborContract, entity.getUuid())) {
            releaseFarm("contract-inactive"); return;
        }
        if (entity.isSleeping() || entity.hasCustomer()
                || entity.isAiDisabled() || entity.isBaby()
                || farmRemoteOrder && !VillageChiefService.get(entity.getServer()).remoteMode()
                || (farmCityId==null ? !VillageFarmState.get(world).forChief(farmChiefId).contains(farmCrop)
                        ||!farmStore.equals(VillageStoreState.get(world).forChief(farmChiefId))
                        : farmCityYield ? !CityFoodScope.authorizedCrop(world,farmCityId,farmChiefId,entity,farmStore,
                                farmCrop,CityRegistryState.CropType.fromLegacyCropName(farmCropName))
                        : !CityFoodScope.authorized(world,farmCityId,farmChiefId,entity,farmStore,farmCrop))
                || (farmLaborContract!=null
                    ? !dev.zyzy.jev.city.economy.PublicManualLabor.workTimeAndSite(entity)
                    : scheduledRoutine()!=Action.WORK)) {
            releaseFarm("invalidated"); return;
        }
        var chief = world.getEntity(farmChiefId);
        if (!world.isChunkLoaded(farmCrop)
                ||farmCityYield&&!new LoadedBlockView(world).getBlockState(farmCrop).equals(farmMatureCrop)
                || farmLaborContract==null&&!farmCropName.equals(VillageFarmHarvest.cropName(farmCityId==null ? world.getBlockState(farmCrop)
                    : new LoadedBlockView(world).getBlockState(farmCrop)))) {
            releaseFarm("crop-changed"); return;
        }
        if (!(chief instanceof VillagerEntity villager) || !villager.isAlive()
                || !villager.getCommandTags().contains(VillageChiefService.CHIEF_TAG)
                || farmCityId==null&&villager.squaredDistanceTo(entity) > 24 * 24
                || !(farmLaborContract != null ? true
                    : farmCityId==null ? VillageFarmHarvest.eligible(world, entity, farmCrop, farmStore)
                    : farmCityYield ? VillageFarmHarvest.eligibleCityYield(world,entity,farmCrop)
                    : VillageFarmHarvest.eligibleCity(world, entity, farmCrop, farmStore))) {
            releaseFarm("invalidated"); return;
        }
        if(farmCityId!=null) {
            if(farmKnowledgeEpoch!=CityRegistryState.get(world).knowledgeEpoch(farmCityId)) {
                releaseFarm("scope-changed");return;
            }
            var city=CityRegistryState.get(world).residentOwner(entity.getUuid());
            if(city==null||cityCarrotReserve(farmCityId)<0||farmLaborContract==null
                    &&!dev.zyzy.jev.city.CityFoodKnowledge.valid(world,city,villager,id(),farmCrop,farmStore,farmPermit)) {
                releaseFarm("food-demand-changed");return;
            }
        }
        if(farmLaborContract!=null&&farmDestination==null
                &&(!withinFarmReach(farmCrop)||!publicFarmStandingAllowed(world,CityRegistryState.get(world).residentOwner(id())))) {
            releaseFarm("left-worksite");return;
        }
        if (withinFarmReach(farmCrop)) {
            // Only actual arrival checks harvestable resources. An old observation never promises them.
            if(farmLaborContract!=null&&!VillageFarmHarvest.eligiblePublicLabor(world,entity,farmLaborContract)) {
                releaseFarm("resources-changed-on-arrival");return;
            }
            if(farmCityYield && (!cityHarvestWorksiteValid(world)
                    || !((dev.zyzy.jev.debug.NavigationPreviewAccess)entity.getNavigation())
                        .jev$withNavigationPreview(()->reachableCitySite(world,farmCityId,farmCrop,true)!=null))) {
                releaseFarm("worksite-or-route-changed");return;
            }
            if(farmCityId!=null && farmLaborContract==null) {
                var registry=CityRegistryState.get(world);
                var city=registry.residentOwner(entity.getUuid());
                if(!dev.zyzy.jev.city.CityFoodKnowledge.consume(world,city,villager,entity.getUuid(),
                        farmCrop,farmStore,farmPermit)) {releaseFarm("food-permit-invalid");return;}
            }
            if(farmCityYield) {
                var result=VillageFarmHarvest.harvestCityYield(world,entity,farmCrop,farmMatureCrop);
                lastCityCropYield=result.toString();
                if(result.harvested()) {
                    farmHarvested+=result.grossProduce();farmExecuted++;releaseFarm("harvested");
                } else releaseFarm(result.diagnostic());
                return;
            }
            int produce = farmLaborContract != null ? VillageFarmHarvest.harvestPublicLabor(world,entity,farmLaborContract)
                    : farmCityId==null ? VillageFarmHarvest.harvest(world, entity, farmCrop, farmStore)
                    : VillageFarmHarvest.harvestCity(world, entity, farmCrop, farmStore);
            if (produce > 0) {
                farmHarvested += produce;
                farmExecuted++;
                releaseFarm("harvested");
            } else releaseFarm("harvest-failed");
            return;
        }
        executeFarmNavigation();
    }

    private void releaseFarm(String result) {
        if (farmCrop == null) return;
        if(farmCityId!=null&&farmLaborContract==null)recordPersonalFoodResult("FARM",result+(result.equals("harvested")?":"+lastCityCropYield:""),true);
        if(farmPublicJev && result.equals("harvested")) {executed++;publicWorkCompleted++;}
        farmPublicJev=false;
        UUID finishedCity=farmCityId,finishedLeader=farmChiefId;
        UUID finishedLabor = farmLaborContract;
        boolean startedAtWorksite=finishedLabor!=null&&farmDestination==null;
        int finishedProduced = finishedLabor != null && result.equals("harvested") ? Math.toIntExact(farmHarvested - farmOrderHarvestStart) : 0;
        long finishedEpoch=farmKnowledgeEpoch;
        if(entity.getWorld() instanceof ServerWorld world)
            dev.zyzy.jev.city.CityFoodKnowledge.finish(world,
                    CityRegistryState.get(world).residentOwner(entity.getUuid()),farmPermit);
        farmPermit=null;
        if (entity.getWorld() instanceof ServerWorld world)
            CityFoodAudit.orderEvent(world, farmCityId, entity.getUuid(), auditControllerId, farmChiefId, "FARM",
                    farmAccepted, farmSource, "finished", result, farmCrop,
                    farmHarvested - farmOrderHarvestStart);
        if (entity.getServer() != null) VillageChiefService.get(entity.getServer()).releaseOrder(this);
        if(farmLaborPath!=null&&entity.getBrain().getOptionalRegisteredMemory(MemoryModuleType.PATH).orElse(null)==farmLaborPath)
            entity.getBrain().forget(MemoryModuleType.PATH);
        farmLaborPath=null;
        if(!startedAtWorksite)releaseWalkTarget();
        farmChiefId = null;
        farmCityId = null;
        farmLaborContract = null;
        farmCrop = null;
        farmCropName = null;
        farmMatureCrop=null;farmCityYield=false;
        farmStore = null;
        farmDestination = null;
        farmRemoteOrder = false;
        farmSource = null;
        action = Action.IDLE;
        provider = "vanilla";
        lastFarmResult = result;
        if (finishedLabor != null && entity.getWorld() instanceof ServerWorld world) {
            nextRoutineTick = Math.max(nextRoutineTick, world.getTime() + 20);
            dev.zyzy.jev.city.economy.EmeraldLaborService.harvestFinished(world, finishedLabor, entity.getUuid(),
                    finishedProduced, result, startedAtWorksite);
        }
        if(entity.getWorld() instanceof ServerWorld world&&entity.getServer()!=null) {
            if(finishedLabor==null)VillageChiefService.get(entity.getServer()).cityFoodWorkFinished(world,finishedCity,finishedLeader,finishedEpoch,Action.FARM,result,id());
            else VillageChiefService.get(entity.getServer()).cityOrderFinished(world,finishedCity,finishedLeader,finishedEpoch,result);
        }
    }

    public boolean canChiefBuild(BlockPos anchor, BlockPos store) {
        if(childChoice.pending()) return false;
        if (!(entity.getWorld() instanceof ServerWorld world) || !entity.isAlive() || entity.isRemoved()
                || purchaseToken != null
                || entity.isAiDisabled() || entity.isBaby() || entity.isSleeping() || entity.hasCustomer()
                || danger() || routineAction != Action.IDLE || storeBarrel != null
                || farmCrop != null || breadOrder!=null || buildAnchor != null) {
            lastBuildResult = "ineligible-state"; return false;
        }
        if (scheduledRoutine() != Action.WORK || !routineSiteValid(Action.WORK)) {
            lastBuildResult = "ineligible-schedule"; return false;
        }
        int remaining = VillageBuildPlan.remaining(world, anchor, store);
        if (remaining <= 0) {
            lastBuildResult = "ineligible-plan:" + remaining; return false;
        }
        if (reachableBuildSite(anchor) == null) {
            lastBuildResult = "ineligible-path"; return false;
        }
        return true;
    }

    public String chiefBuildResult() { return lastBuildResult; }

    public boolean assignChiefBuild(UUID leader, BlockPos anchor, BlockPos store, String source) {
        if (!(entity.getWorld() instanceof ServerWorld world)
                || !anchor.equals(VillageBuildState.get(world).forChief(leader))
                || !store.equals(VillageStoreState.get(world).forChief(leader))
                || !canChiefBuild(anchor, store)) return false;
        var leaderEntity = world.getEntity(leader);
        if (!(leaderEntity instanceof VillagerEntity chief) || !chief.isAlive()
                || !chief.getCommandTags().contains(VillageChiefService.CHIEF_TAG)
                || chief.squaredDistanceTo(entity) > 24 * 24) return false;
        BlockPos destination = reachableBuildSite(anchor);
        if (destination == null) return false;
        cancelChildApproach("chief-build-preemption");
        cancelChildChoice("chief-build-preemption");
        buildChiefId = leader;
        buildAnchor = anchor.toImmutable();
        buildStore = store.toImmutable();
        buildDestination = destination;
        buildUntil = world.getTime() + 900;
        buildNextTick = world.getTime();
        buildAccepted++;
        buildRemoteOrder = source.startsWith("deepseek-");
        lastBuildResult = "moving";
        action = Action.BUILD;
        provider = "chief-" + source;
        VillageChiefService.get(entity.getServer()).registerOrder(this);
        executeBuildNavigation();
        return true;
    }

    private void executeBuildNavigation() {
        if (buildDestination == null) return;
        var brain = entity.getBrain();
        if (ownedWalkTarget == null || brain.getOptionalRegisteredMemory(MemoryModuleType.WALK_TARGET).orElse(null) != ownedWalkTarget) {
            ownedWalkTarget = new WalkTarget(buildDestination, 0.5f, 1);
            brain.remember(MemoryModuleType.WALK_TARGET, ownedWalkTarget);
        }
        if (entity.getNavigation().isIdle() || entity.age % 20 == 0)
            entity.getNavigation().startMovingTo(buildDestination.getX() + 0.5,
                    buildDestination.getY(), buildDestination.getZ() + 0.5, 0.5);
    }

    private BlockPos reachableBuildSite(BlockPos anchor) {
        BlockPos best = null;
        double bestDistance = Double.POSITIVE_INFINITY;
        for (BlockPos stand : new BlockPos[]{anchor.east(3), anchor.north(), anchor.south()}) {
            Path path = entity.getNavigation().findPathTo(stand, 0);
            if (path == null || !path.reachesTarget()) continue;
            double distance = stand.getSquaredDistance(entity.getPos());
            if (distance < bestDistance) { best = stand; bestDistance = distance; }
        }
        return best;
    }

    private void tickBuild() {
        if (!(entity.getWorld() instanceof ServerWorld world) || buildChiefId == null
                || world.getTime() >= buildUntil || entity.isSleeping() || entity.hasCustomer()
                || entity.isAiDisabled() || entity.isBaby()
                || buildRemoteOrder && !VillageChiefService.get(entity.getServer()).remoteMode()
                || !buildAnchor.equals(VillageBuildState.get(world).forChief(buildChiefId))
                || !buildStore.equals(VillageStoreState.get(world).forChief(buildChiefId))
                || entity.getBrain().getSchedule().getActivityForTime(
                        (int) (world.getTimeOfDay() % 24000L)) != Activity.WORK) {
            releaseBuild("invalidated-state"); return;
        }
        var chief = world.getEntity(buildChiefId);
        if (!(chief instanceof VillagerEntity villager) || !villager.isAlive()
                || !villager.getCommandTags().contains(VillageChiefService.CHIEF_TAG)
                || villager.squaredDistanceTo(entity) > 24 * 24) {
            releaseBuild("invalidated-chief"); return;
        }
        if (VillageBuildPlan.remaining(world, buildAnchor, buildStore) < 0) {
            if (VillageBuildPlan.diagnostic(world, buildAnchor, buildStore).startsWith("entity-")) {
                executeBuildNavigation();
                return;
            }
            releaseBuild("invalidated-plan"); return;
        }
        if (entity.getPos().squaredDistanceTo(Vec3d.ofCenter(buildAnchor)) > 20.25) {
            executeBuildNavigation();
            return;
        }
        if (world.getTime() < buildNextTick) return;
        int placed = VillageBuildPlan.placeNext(world, buildAnchor, buildStore);
        if (placed < 0) { releaseBuild("invalidated-step"); return; }
        if (placed == 0) { buildCompleted++; releaseBuild("complete"); return; }
        buildPlaced++;
        buildNextTick = world.getTime() + 20;
    }

    private void releaseBuild(String result) {
        if (buildAnchor == null) return;
        if (entity.getServer() != null) VillageChiefService.get(entity.getServer()).releaseOrder(this);
        releaseWalkTarget();
        buildChiefId = null;
        buildAnchor = null;
        buildStore = null;
        buildDestination = null;
        buildRemoteOrder = false;
        action = Action.IDLE;
        provider = "vanilla";
        lastBuildResult = result;
    }

    private boolean danger() {
        return entity.getBrain().hasMemoryModule(MemoryModuleType.HURT_BY)
                || perceivedHostile().isPresent();
    }

    private Optional<LivingEntity> perceivedHostile() {
        var brain = entity.getBrain();
        return brain.getOptionalRegisteredMemory(MemoryModuleType.NEAREST_HOSTILE)
                .or(() -> brain.getOptionalRegisteredMemory(MemoryModuleType.HURT_BY_ENTITY)
                        .filter(attacker -> attacker.isAlive() && attacker.getWorld() == entity.getWorld()
                                && attacker.squaredDistanceTo(entity) <= 36));
    }

    private UUID currentHostileId() {
        return perceivedHostile().map(LivingEntity::getUuid).orElse(null);
    }

    private BlockPos reachableHome() {
        GlobalPos home = entity.getBrain().getOptionalRegisteredMemory(MemoryModuleType.HOME).orElse(null);
        if (home == null || !home.dimension().equals(entity.getWorld().getRegistryKey())
                || !routineSiteValid(Action.GO_HOME)) return null;
        LivingEntity hostile = perceivedHostile().orElse(null);
        BlockPos best = null;
        double bestDistance = Double.POSITIVE_INFINITY;
        for (int[] offset : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            int dx = offset[0], dz = offset[1];
            BlockPos stand = home.pos().add(dx, 0, dz);
            if (hostile != null && stand.getSquaredDistance(hostile.getPos())
                    <= entity.squaredDistanceTo(hostile) + 16) continue;
            Path path = entity.getNavigation().findPathTo(stand, 0);
            if (path == null || !path.reachesTarget()) continue;
            double distance = stand.getSquaredDistance(entity.getPos());
            if (distance < bestDistance) { best = stand; bestDistance = distance; }
        }
        return best;
    }

    private VillagerObservation capture() {
        return capture(reachableHome());
    }

    private VillagerObservation capture(BlockPos home) {
        EnumSet<Action> allowed = EnumSet.of(Action.FLEE);
        if (home != null) allowed.add(Action.GO_HOME);
        return new VillagerObservation(id(), entity.getWorld().getTime(), entity.getHealth(), entity.getMaxHealth(),
                perceivedHostile().isPresent(),
                entity.getBrain().hasMemoryModule(MemoryModuleType.HURT_BY), home != null,
                home == null ? Double.NaN : Math.sqrt(entity.getBlockPos().getSquaredDistance(home)),
                action, allowed);
    }

    private static Action rule(VillagerObservation o) {
        return o.allowedActions().contains(Action.GO_HOME) && !o.recentlyHurt()
                && o.health() > o.maxHealth() * 0.4f
                ? Action.GO_HOME : Action.FLEE;
    }

    private void select(Action next, String source) {
        if (action == Action.GO_HOME && next != Action.GO_HOME) releaseWalkTarget();
        action = next;
        provider = source;
    }

    private void execute() {
        if (action != Action.GO_HOME) return; // Vanilla PANIC supplies FLEE movement.
        BlockPos home = homeDestination;
        LivingEntity hostile = perceivedHostile().orElse(null);
        if (home != null && (hostile != null && home.getSquaredDistance(hostile.getPos())
                <= entity.squaredDistanceTo(hostile) + 16 || !entity.getWorld().isChunkLoaded(home)
                || !routineSiteValid(Action.GO_HOME))) home = null;
        if (home == null) {
            if (JevServerService.get(entity.getServer()).remoteRequired()) waitDanger("home-unavailable", 200);
            else { select(Action.FLEE, "rule-fallback"); error = "home-unavailable"; }
            return;
        }
        var brain = entity.getBrain();
        WalkTarget current = brain.getOptionalRegisteredMemory(MemoryModuleType.WALK_TARGET).orElse(null);
        if (current != ownedWalkTarget || ownedWalkTarget == null) {
            ownedWalkTarget = new WalkTarget(home, 0.75f, 1);
            brain.remember(MemoryModuleType.WALK_TARGET, ownedWalkTarget);
        }
        if (entity.getNavigation().isIdle() || entity.age % 20 == 0)
            entity.getNavigation().startMovingTo(home.getX() + 0.5,
                    home.getY(), home.getZ() + 0.5, 0.75);
    }

    private void releaseWalkTarget() {
        if (ownedWalkTarget != null) {
            var brain = entity.getBrain();
            if (brain.getOptionalRegisteredMemory(MemoryModuleType.WALK_TARGET).orElse(null) == ownedWalkTarget) {
                brain.forget(MemoryModuleType.WALK_TARGET);
                entity.getNavigation().stop();
            }
            ownedWalkTarget = null;
        }
    }

    private static JevChoiceWait retireChoice(JevChoiceWait wait) {
        if (wait != null) wait.cancel();
        return null;
    }

    private static String choiceExpiry(JevChoiceWait wait, long tick, long nanos, String prefix) {
        if (wait == null) return prefix + "-missing";
        JevChoiceWait.Phase previous = wait.phase();
        if (!wait.expired(tick, nanos)) return null;
        return prefix + (previous == JevChoiceWait.Phase.IN_FLIGHT ? "-reply" : "-queued");
    }

    private static void beginChoice(JevChoiceWait wait, long tick, long nanos) {
        if (wait == null || !wait.beginRemote(tick, nanos))
            throw new IllegalStateException("Choice missing, expired or already dispatched");
    }

    private static String choicePhase(JevChoiceWait wait, boolean approved) {
        return approved ? "APPROVED" : wait == null ? "NONE" : wait.phase().name();
    }

    public RemoteTicket beginRemote(long startedNanos) {
        if(waterSurvivalRequired())throw new IllegalStateException("water-survival");
        if(successionOffer!=null){
            if(!successionOfferValid())throw new IllegalStateException("Succession changed before dispatch");
            var prior=successionOffer;var w=(ServerWorld)entity.getWorld();var o=new dev.zyzy.jev.ai.VillagerSuccessionObservation(id(),w.getTime(),dev.zyzy.jev.city.CityLeaderSuccession.publicInvitation(w,entity),prior.observation().onsite(),prior.target()!=null&&publicContact.routeAvailable(prior.target()),entity.getHealth(),entity.getMaxHealth(),((ResidentFoodAccess)entity).jev$foodState().pending());
            successionOffer=new SuccessionOffer(prior.owner(),prior.city(),prior.epoch(),prior.nomination(),o,prior.target(),successionFacts(prior.nomination(),o.onsite(),o.routeAvailable()));remoteWorld=entity.getWorld();beginChoice(successionWait,o.tick(),startedNanos);return new RemoteTicket(o,generation,null,null,startedNanos,null);
        }
        if(privateSeedOffer!=null){
            if(!privateSeedOfferValid())throw new IllegalStateException("Private reserve changed before dispatch");
            if(privateSeedOffer.work()==null)remoteWorld=entity.getWorld();
            var prior=privateSeedOffer;var observation=privateSeedObservation(prior.meal(),prior.work());
            privateSeedOffer=new PrivateSeedOffer(prior.meal(),observation,prior.facts(),prior.work());
            beginChoice(privateSeedWait,observation.tick(),startedNanos);return new RemoteTicket(observation,generation,null,null,startedNanos,null);
        }
        remoteWorld = entity.getWorld();
        if(contactOffer!=null){
            if(!contactOfferValid()||!publicContact.routeAvailable(contactOffer.target()))throw new IllegalStateException("Public contact changed before dispatch");
            var prior=contactOffer;var original=prior.observation();
            var o=new dev.zyzy.jev.ai.VillagerPublicContactObservation(id(),original.cityId(),entity.getWorld().getTime(),personalFoodPlan().view(),
                    original.noticeVersion(),original.publishedTick(),Math.min(48,(int)Math.sqrt(entity.getPos().squaredDistanceTo(Vec3d.ofBottomCenter(prior.target().point())))),ownContactFacts());
            contactOffer=new ContactOffer(prior.target(),o,prior.facts());
            beginChoice(contactWait,o.tick(),startedNanos);return new RemoteTicket(o,generation,null,prior.target().point(),startedNanos,null);
        }
        if(foodRequestOffer!=null){
            var facts=personalRequestFacts();
            if(facts==null||!foodRequestOfferedFacts.equals(stableRequestFacts(facts)))throw new IllegalStateException("Public food request changed");
            foodRequestOffer=new dev.zyzy.jev.ai.VillagerFoodRequestObservation(id(),foodRequestOffer.cityId(),entity.getWorld().getTime(),foodRequestOffer.foodPlan(),facts);
            beginChoice(foodRequestWait,foodRequestOffer.tick(),startedNanos);
            return new RemoteTicket(foodRequestOffer,generation,null,null,startedNanos,null);
        }
        if(foodPlanOffer!=null){
            if(!foodPlanContext()||!foodPlanOfferedFacts.equals(stableFoodFacts()))throw new IllegalStateException("Food planning context changed");
            var prior=foodPlanOffer;
            foodPlanOffer=new dev.zyzy.jev.ai.VillagerFoodPlanObservation(id(),entity.getWorld().getTime(),entity.getHealth(),entity.getMaxHealth(),
                    prior.pendingMeal(),prior.personalFoodPortions(),prior.carriedMaterials(),prior.foodPlan(),prior.heardChiefRequest()).withHunger(personalHunger());
            beginChoice(foodPlanWait,foodPlanOffer.tick(),startedNanos);
            return new RemoteTicket(foodPlanOffer,generation,null,null,startedNanos,null);
        }
        if(publicWorkOffer!=null) {
            if(!publicWorkValid(publicWorkOffer)) throw new IllegalStateException("Public work offer changed before dispatch");
            // Identity, cargo and the concrete target remain bound to the original offer.
            var prior=publicWorkOffer;
            VillagerSnapshot observation=prior.action()==Action.BAKE
                    ?breadObservation(prior.bread()).withHeardChiefRequest(((VillagerBreadObservation)prior.observation()).heardChiefRequest()).withFoodPlan(foodPlanView()).withHunger(personalHunger())
                    :publicWorkObservation(prior.action(),prior.action()==Action.FARM?prior.crop():prior.store(),prior.slot(),prior.city())
                        .withHeardChiefRequest(((dev.zyzy.jev.ai.VillagerPublicWorkObservation)prior.observation()).heardChiefRequest()).withFoodPlan(foodPlanView()).withHunger(personalHunger());
            publicWorkOffer=new PublicWorkOffer(prior.city(),prior.leader(),prior.crop(),prior.store(),prior.action(),prior.source(),
                    prior.world(),prior.epoch(),prior.slot(),prior.cargo(),observation,prior.matureCrop(),prior.bread(),prior.completeFoodKnowledge());
            beginChoice(publicWorkWait,observation.tick(),startedNanos);
            return new RemoteTicket(observation,generation,null,prior.action()==Action.FARM?prior.crop():prior.store(),startedNanos,null);
        }
        if (childApproachRequested) {
            if (!childContextEligible() || childApproach.active()) throw new IllegalStateException("Approach context changed before dispatch");
            var offered=childApproach.observe();
            if (offered==null) throw new IllegalStateException("Approach candidate unavailable before dispatch");
            beginChoice(childApproachWait,offered.observation().tick(),startedNanos);
            childApproachOffer=offered;
            lastApproachOfferTick=offered.observation().tick();lastApproachOfferGeneration=generation;
            lastApproachOfferOpen=offered.ownerOpen();lastApproachOfferOwner=offered.ownerSession().toString();
            lastApproachOfferBindings=offered.children().entrySet().stream().sorted(java.util.Map.Entry.comparingByKey())
                    .map(e->e.getKey()+":"+e.getValue().uuid()+":"+e.getValue().origin().incarnation()+":"+e.getValue().receipt().headHash())
                    .collect(java.util.stream.Collectors.joining(","));
            return new RemoteTicket(offered.observation(),generation,null,null,startedNanos,null);
        }
        if(childChoiceRequested) {
            if(!childContextEligible()) throw new IllegalStateException("Child candidate changed before dispatch");
            var offered=childChoice.observe();
            if(offered==null) throw new IllegalStateException("Child candidate unavailable before dispatch");
            beginChoice(childChoiceWait,offered.observation().tick(),startedNanos);
            childChoiceOffer=offered;
            lastChildOfferTick=offered.observation().tick();lastChildOfferGeneration=generation;lastChildOfferOpen=offered.ownerOpen();
            lastChildOfferOwner=offered.ownerSession().toString();lastChildOfferTargetHead=offered.targetGuard().receipt().headHash();
            lastChildOfferBindings=offered.children().entrySet().stream().sorted(java.util.Map.Entry.comparingByKey())
                    .map(e->e.getKey()+":"+e.getValue().uuid()+":"+e.getValue().origin().incarnation()+":"+e.getValue().receipt().headHash())
                    .collect(java.util.stream.Collectors.joining(","));
            return new RemoteTicket(offered.observation(),generation,null,null,startedNanos,null);
        }
        if(foodRequested) {
            if(!foodEligible()) throw new IllegalStateException("Food candidate changed before dispatch");
            var food=foodPickup.observe();
            if(food==null)throw new IllegalStateException("Food candidate changed before dispatch");
            food=food.withFoodPlan(foodPlanView()).withHunger(personalHunger());
            beginChoice(foodChoiceWait, food.tick(), startedNanos);
            return new RemoteTicket(food,generation,null,foodPickup.target(),startedNanos,null);
        }
        if (routineRequested && !active && routineAction != Action.IDLE) {
            lastRemoteRoutineAction = routineAction;
            lastRemoteRoutineSite = routineSite(routineAction);
            lastRemoteRoutineDay = entity.getWorld().getTimeOfDay() / 24000L;
            lastRemoteRoutineDeclined = false;
            double distance = Math.sqrt(entity.getBlockPos().getSquaredDistance(routineDestination));
            VillagerRoutineObservation routine = new VillagerRoutineObservation(id(), entity.getWorld().getTime(),
                    entity.getHealth(), entity.getMaxHealth(), action, routineAction, distance,
                    java.util.Set.of(Action.IDLE, routineAction));
            if (chiefId != null || routineApproved || !Objects.equals(routineBoundSite, routineSite(routineAction)))
                throw new IllegalStateException("Routine candidate changed before dispatch");
            beginChoice(routineChoiceWait, routine.tick(), startedNanos);
            return new RemoteTicket(routine, generation, null, routineDestination, startedNanos, routineBoundSite);
        }
        if(!dangerRequested || !active || !danger()) throw new IllegalStateException("Requested choice kind unavailable");
        BlockPos offeredHome = reachableHome();
        observation = capture(offeredHome);
        beginChoice(dangerChoiceWait, observation.tick(), startedNanos);
        return new RemoteTicket(observation, generation, hostileId, offeredHome, startedNanos,
                routineSite(Action.GO_HOME));
    }

    public boolean accept(RemoteTicket ticket, JevAnswer answer, long nowNanos, boolean localFixture) {
        if(waterSurvivalRequired())return false;
        // Old replies cannot modify diagnostics, counters, flags or navigation of a new intent.
        if (generation != ticket.generation()) return false;
        lastAnswer = answer;
        if(ticket.observation() instanceof dev.zyzy.jev.ai.VillagerSuccessionObservation office){
            if(!successionOfferValid()||!office.equals(successionOffer.observation())||remoteWorld!=entity.getWorld()||successionWait==null||!successionWait.replyFresh(entity.getWorld().getTime(),nowNanos)||!office.allowedActions().contains(answer.action())){finishSuccessionChoice(true);return false;}
            var offered=successionOffer;var w=(ServerWorld)entity.getWorld();boolean accepted=true;
            if(answer.action()==Action.GO_PUBLIC_POINT){
                if(offered.target()==null||!publicContact.start(offered.target())){finishSuccessionChoice(true);return false;}
                successionRouteToken=offered.target().token();successionRouteNomination=offered.nomination().id();
            }else if(answer.action()==Action.ACCEPT_LEADERSHIP){
                accepted=office.onsite()&&VillageChiefService.get(entity.getServer()).appointSuccessor(w,offered.city(),offered.nomination().id(),entity);
            }else if(answer.action()==Action.IDLE)successionWaitFacts=offered.facts();
            dev.zyzy.jev.city.CityLeaderSuccession.residentResult(w,offered.city(),id(),offered.nomination().id(),office.onsite()?"ONSITE":"INVITATION",answer.action()==Action.DECLINE_LEADERSHIP?"DECLINED":accepted?answer.action().name():"NOT_ESTABLISHED");
            if(accepted){applied++;error="none";}finishSuccessionChoice(!accepted);return accepted;
        }
        if(ticket.observation() instanceof dev.zyzy.jev.ai.VillagerPrivateSeedObservation seed){
            if(!privateSeedOfferValid()||!seed.equals(privateSeedOffer.observation())||remoteWorld!=entity.getWorld()
                    ||privateSeedWait==null||!privateSeedWait.replyFresh(entity.getWorld().getTime(),nowNanos)
                    ||!seed.allowedActions().contains(answer.action())){finishPrivateSeedChoice(true);return false;}
            var offered=privateSeedOffer;long tick=entity.getWorld().getTime();boolean consume=answer.action()!=Action.KEEP_PRIVATE_RESERVE&&answer.action()!=Action.IDLE;
            if(consume){
                var eaten=dev.zyzy.jev.city.CityFoodService.eatPrivateReserve(entity,offered.meal(),answer.action());
                if(eaten.isEmpty()){error="private-reserve-meal-unavailable";finishPrivateSeedChoice(true);return false;}
                executed++;recordPersonalFoodResult("PRIVATE_SEED","consumed:"+CityFoodItems.itemId(eaten)+":1",false);
                personalFoodPlan().observeMeals(((ResidentFoodAccess)entity).jev$foodState().meals(),tick);
            }else recordPersonalFoodResult("PRIVATE_SEED",answer.action()==Action.IDLE?"WAIT":"KEEP_PRIVATE_RESERVE",false);
            personalFoodPlan().privateSeedChosen(offered.facts(),tick);applied++;error="none";finishPrivateSeedChoice(false);return true;
        }
        if(ticket.observation() instanceof dev.zyzy.jev.ai.VillagerPublicContactObservation contact){
            if(contactOffer==null||!contact.equals(contactOffer.observation())||remoteWorld!=entity.getWorld()||!contactOfferValid()
                    ||!Objects.equals(ticket.routineDestination(),contactOffer.target().point())||contactWait==null||!contactWait.replyFresh(entity.getWorld().getTime(),nowNanos)
                    ||!contact.allowedActions().contains(answer.action())){finishContactChoice(true);return false;}
            var offered=contactOffer;personalFoodPlan().contacted(offered.facts(),entity.getWorld().getTime());
            recordPersonalFoodResult("PUBLIC_CONTACT",answer.action()==Action.IDLE?"WAIT":"GO_PUBLIC_POINT",false);
            boolean installed=answer.action()==Action.GO_PUBLIC_POINT&&publicContact.start(offered.target());
            if(installed){contactRouteToken=offered.target().token();contactMovingRecorded=false;contactEncounter="not-arrived";executed++;recordPersonalFoodResult("PUBLIC_CONTACT","accepted",false);}
            else if(answer.action()==Action.GO_PUBLIC_POINT)recordPersonalFoodResult("PUBLIC_CONTACT","route-unavailable",false);
            applied++;error="none";finishContactChoice(false);return true;
        }
        if(ticket.observation() instanceof dev.zyzy.jev.ai.VillagerFoodRequestObservation request){
            var facts=personalRequestFacts();
            if(foodRequestOffer==null||!request.equals(foodRequestOffer)||remoteWorld!=entity.getWorld()||facts==null
                    ||foodRequestWait==null||!foodRequestWait.replyFresh(entity.getWorld().getTime(),nowNanos)
                    ||!request.allowedActions().contains(answer.action())||!foodRequestOfferedFacts.equals(stableRequestFacts(facts))
                    ||!request.foodPlan().equals(personalFoodPlan().view())){finishFoodRequest(true);return false;}
            if(answer.action()!=Action.IDLE)dev.zyzy.jev.city.economy.EmeraldLaborService.expressRequest(
                    (ServerWorld)entity.getWorld(),entity,request.cityId(),answer.action().name());
            personalFoodPlan().requested(foodRequestOfferedFacts,entity.getWorld().getTime());
            recordPersonalFoodResult("PUBLIC_REQUEST",answer.action()==Action.IDLE?"WAIT":answer.action().name(),false);
            applied++;error="none";finishFoodRequest(false);return true;
        }
        if(ticket.observation() instanceof dev.zyzy.jev.ai.VillagerFoodPlanObservation plan){
            if(foodPlanOffer==null||!plan.equals(foodPlanOffer)||remoteWorld!=entity.getWorld()||!foodPlanContext()
                    ||foodPlanWait==null||!foodPlanWait.replyFresh(entity.getWorld().getTime(),nowNanos)||!plan.allowedActions().contains(answer.action())
                    ||!foodPlanOfferedFacts.equals(stableFoodFacts())||!plan.foodPlan().equals(personalFoodPlan().view())){finishFoodPlan(true);return false;}
            personalFoodPlan().selected(answer.action(),foodPlanOfferedFacts,entity.getWorld().getTime());applied++;error="none";finishFoodPlan(false);return true;
        }
        if(ticket.observation() instanceof VillagerBreadObservation bread)
            return acceptPublicWork(ticket,bread,answer,nowNanos,localFixture);
        if(ticket.observation() instanceof dev.zyzy.jev.ai.VillagerPublicWorkObservation publicWork)
            return acceptPublicWork(ticket,publicWork,answer,nowNanos,localFixture);
        if(ticket.observation() instanceof VillagerChildApproachObservation approach)
            return acceptChildApproach(ticket,approach,answer,nowNanos,localFixture);
        if(ticket.observation() instanceof VillagerChildPickupObservation child)
            return acceptChildChoice(ticket,child,answer,nowNanos,localFixture);
        if(ticket.observation() instanceof dev.zyzy.jev.ai.VillagerFoodObservation food)
            return acceptFood(ticket,food,answer,nowNanos,localFixture);
        if (ticket.observation() instanceof VillagerRoutineObservation routine)
            return acceptRoutine(ticket, routine, answer, nowNanos, localFixture);
        VillagerObservation dangerObservation = (VillagerObservation) ticket.observation();
        if (dangerChoiceWait == null || !dangerChoiceWait.replyFresh(entity.getWorld().getTime(), nowNanos)) {
            fallback("choice-wait-expired-reply"); return false;
        }
        if (!eligible() || remoteWorld != entity.getWorld() || generation != ticket.generation()
                || !Objects.equals(hostileId, ticket.hostileId())
                || !Objects.equals(ticket.site(), routineSite(Action.GO_HOME))
                || nowNanos - ticket.startedNanos() >= 2_000_000_000L
                || entity.getWorld().getTime() - dangerObservation.tick() >= 40) {
            fallback("stale"); return false;
        }
        VillagerObservation fresh = capture();
        if (fresh.recentlyHurt() != dangerObservation.recentlyHurt()
                || fresh.hostileNearby() != dangerObservation.hostileNearby()
                || fresh.homeKnown() != dangerObservation.homeKnown()
                || !fresh.allowedActions().contains(answer.action())) {
            fallback("danger-changed"); return false;
        }
        if (answer.confidence() < 0.5) { fallback("low-confidence"); return false; }
        if ((fresh.recentlyHurt() || fresh.health() <= fresh.maxHealth() * 0.4f)
                && answer.action() != Action.FLEE) { fallback("danger-safety"); return false; }
        if (answer.action() == Action.GO_HOME && !destinationReachable(ticket.routineDestination())) {
            fallback("home-unavailable"); return false;
        }
        select(answer.action(), localFixture ? "jev-test" : "jev");
        homeDestination = ticket.routineDestination();
        dangerHomeSite = ticket.site();
        dangerApproved = true;
        dangerRequested = false;
        dangerChoiceWait = retireChoice(dangerChoiceWait);
        modelStart = entity.getPos();
        modelHome = homeDestination;
        execute();
        if (action != answer.action()) { fallback("home-unavailable"); return false; }
        applied++;
        awaitingMovement = true;
        modelIntentUntil = entity.getWorld().getTime() + 60;
        nextDecisionTick = entity.getWorld().getTime() + 20;
        error = "none";
        JevServerService.get(entity.getServer()).suspendVillager(id());
        return true;
    }

    private boolean acceptChildApproach(RemoteTicket ticket,VillagerChildApproachObservation observed,
                                       JevAnswer answer,long nowNanos,boolean localFixture) {
        if (!childApproachRequested || childApproachWait==null || !childApproachWait.replyFresh(entity.getWorld().getTime(),nowNanos)
                || remoteWorld!=entity.getWorld() || !childContextEligible() || childApproachOffer==null
                || !childApproachOffer.observation().equals(observed) || !observed.entityId().equals(id())
                || nowNanos-ticket.startedNanos()<0 || nowNanos-ticket.startedNanos()>=JevChoiceWait.REPLY_NANOS
                || entity.getWorld().getTime()<observed.tick() || entity.getWorld().getTime()-observed.tick()>=JevChoiceWait.REPLY_TICKS
                || !observed.allowedActions().contains(answer.action()) || answer.confidence()<0.5) {
            rejectChildApproach("approach-choice-stale-or-invalid");return false;
        }
        String source=localFixture?"jev-test":"jev";
        try {
            if (!childApproach.accept(childApproachOffer,answer.action(),source,generation)) {
                rejectChildApproach("approach-original-unavailable");return false;
            }
        } catch (RuntimeException changed) {rejectChildApproach("approach-original-unavailable");return false;}
        childApproachAccepted++;applied++;error="none";
        finishChildApproachChoice(childApproach.active());action=answer.action();provider=source;
        return true;
    }

    private boolean acceptChildChoice(RemoteTicket ticket,VillagerChildPickupObservation observed,
                                     JevAnswer answer,long nowNanos,boolean localFixture) {
        if(!childChoiceRequested || childChoiceWait==null || !childChoiceWait.replyFresh(entity.getWorld().getTime(),nowNanos)
                || remoteWorld!=entity.getWorld() || !childContextEligible() || childChoiceOffer==null
                || !childChoiceOffer.observation().equals(observed) || !observed.entityId().equals(id())
                || nowNanos-ticket.startedNanos()<0 || nowNanos-ticket.startedNanos()>=JevChoiceWait.REPLY_NANOS
                || entity.getWorld().getTime()<observed.tick() || entity.getWorld().getTime()-observed.tick()>=JevChoiceWait.REPLY_TICKS
                || !observed.allowedActions().contains(answer.action()) || answer.confidence()<0.5) {
            rejectChildChoice("child-choice-stale-or-invalid");return false;
        }
        String source=localFixture?"jev-test":"jev";
        if(answer.action()==Action.IDLE) {
            childChoice.defer(200,"model-idle");
        } else {
            try { childChoice.accept(childChoiceOffer,answer.action(),source,generation); }
            catch(RuntimeException changed) {rejectChildChoice("child-choice-original-unavailable");return false;}
        }
        childChoiceAccepted++;applied++;error="none";
        finishChildChoice();action=answer.action();provider=source;
        return true;
    }
    private boolean acceptFood(RemoteTicket ticket, dev.zyzy.jev.ai.VillagerFoodObservation food,
                               JevAnswer answer,long nowNanos,boolean localFixture) {
        // A cancelled generation must not change a later intent's flags or navigation.
        if(generation!=ticket.generation()){foodRemoteRejected++;return false;}
        if (foodChoiceWait == null || !foodChoiceWait.replyFresh(entity.getWorld().getTime(), nowNanos)) {
            foodRemoteRejected++;
            fallback("food-choice-wait-expired-reply"); return false;
        }
        var fresh=foodEligible()?foodPickup.observe():null;
        if(remoteWorld!=entity.getWorld()||nowNanos-ticket.startedNanos()>=2_000_000_000L
            ||entity.getWorld().getTime()-food.tick()>=40||fresh==null
            ||!Objects.equals(foodPickup.target(),ticket.routineDestination())
            ||!fresh.cityId().equals(food.cityId())||fresh.needed()!=food.needed()
            ||fresh.visibleCarrots()!=food.visibleCarrots()||!fresh.foodItem().equals(food.foodItem())
            ||fresh.visibleFoodItems()!=food.visibleFoodItems()||!food.allowedActions().contains(answer.action())) {
            foodRemoteRejected++;fallback("food-stale-or-invalid");return false;
        }
        foodRemoteAccepted++;applied++;error="none";
        foodChoiceWait = retireChoice(foodChoiceWait);
        if(answer.action()==Action.IDLE){personalFoodPlan().decline(refusedFoodKey(food));recordPersonalFoodResult("FETCH_FOOD","declined",false);foodPickup.defer(200);finishFood();}
        else {
            foodApproved=true;action=Action.FETCH_FOOD;
            provider=localFixture?"jev-test":"jev";
            JevServerService.get(entity.getServer()).suspendVillager(id());
        }
        return true;
    }

    private boolean acceptRoutine(RemoteTicket ticket, VillagerRoutineObservation routine,
                                  JevAnswer answer, long nowNanos, boolean localFixture) {
        if (generation != ticket.generation()) return false;
        if (routineChoiceWait == null || !routineChoiceWait.replyFresh(entity.getWorld().getTime(), nowNanos)) {
            fallback("routine-choice-wait-expired-reply"); return false;
        }
        if (chiefId != null || routineApproved || active || danger() || remoteWorld != entity.getWorld()
                || nowNanos - ticket.startedNanos() >= 2_000_000_000L
                || entity.getWorld().getTime() - routine.tick() >= 40
                || routineAction != routine.scheduledAction()
                || scheduledRoutine() != routine.scheduledAction()
                || !routineSiteValid(routineAction)
                || !Objects.equals(routineDestination, ticket.routineDestination())
                || !Objects.equals(ticket.site(), routineSite(routineAction))
                || !Objects.equals(routineBoundSite, ticket.site())
                || !destinationReachable(routineDestination)
                || entity.isSleeping() || entity.hasCustomer() || entity.isAiDisabled() || entity.isBaby()
                || !routine.allowedActions().contains(answer.action())) {
            fallback("routine-stale"); return false;
        }
        if (answer.confidence() < 0.5) { fallback("low-confidence"); return false; }
        routineChoiceWait = retireChoice(routineChoiceWait);
        if (answer.action() == Action.IDLE) {
            lastRemoteRoutineDeclined = true;
            releaseRoutine();
            nextRoutineTick = entity.getWorld().getTime() + 80;
        } else {
            action = answer.action();
            routineApproved = true;
            routineRequested = false;
            routineApplied++;
            provider = localFixture ? "jev-test" : "jev";
            routineStart = entity.getPos();
            routineAwaitingMovement = true;
            routineModelAwaiting = true;
            routineUntil = entity.getWorld().getTime() + 120;
            executeRoutine();
            // One remote decision per commute; the accepted intent runs locally until arrival or preemption.
            JevServerService.get(entity.getServer()).suspendVillager(id());
        }
        applied++;
        error = "none";
        return true;
    }

    private void checkMovement() {
        // FLEE delegates entirely to native PANIC; native movement is not module execution evidence.
        if (!awaitingMovement || modelStart == null || action != Action.GO_HOME || modelHome == null
                || ownedWalkTarget == null || entity.getBrain()
                    .getOptionalRegisteredMemory(MemoryModuleType.WALK_TARGET).orElse(null) != ownedWalkTarget) return;
        boolean moved = entity.getPos().squaredDistanceTo(Vec3d.ofCenter(modelHome))
                < modelStart.squaredDistanceTo(Vec3d.ofCenter(modelHome)) - 0.25;
        if (moved) { awaitingMovement = false; executed++; }
    }

    public void fallback(String reason) {
        if(successionOffer!=null){error=reason;finishSuccessionChoice(true);return;}
        if(privateSeedOffer!=null){error=reason;finishPrivateSeedChoice(true);return;}
        if(contactOffer!=null){error=reason;finishContactChoice(true);return;}
        if(foodRequestOffer!=null){error=reason;finishFoodRequest(true);return;}
        if(foodPlanOffer!=null){error=reason;finishFoodPlan(true);return;}
        if(publicWorkOffer!=null) {releasePublicWork(reason);error=reason;return;}
        if(childApproachRequested || childApproachOffer!=null) {rejectChildApproach(reason);return;}
        if(childApproach.active()) {cancelChildApproach(reason);error=reason;provider="waiting-jev";return;}
        if(childChoiceRequested || childChoiceOffer!=null) {rejectChildChoice(reason);return;}
        // The chief's already-authorized commute has a separate decision owner.
        if (chiefId != null) return;
        foodChoiceWait = retireChoice(foodChoiceWait);
        dangerChoiceWait = retireChoice(dangerChoiceWait);
        routineChoiceWait = retireChoice(routineChoiceWait);
        error = reason;
        awaitingMovement = false;
        modelIntentUntil = 0;
        if(foodPickup.active()) {
            foodApproved=false;
            var service=JevServerService.get(entity.getServer());
            if(service.foodRemoteRequired()) {
                foodPickup.defer(200,"waiting-jev");
                finishFood();
                provider="waiting-jev";
            } else {
                provider="rule-fallback";
                service.suspendVillager(id());
            }
        } else if (active && danger()) {
            if (JevServerService.get(entity.getServer()).remoteRequired()) waitDanger(reason, 200);
            else {
                dangerApproved = false;
                dangerRequested = false;
                homeDestination = reachableHome();
                select(rule(capture(homeDestination)), "rule-fallback");
            }
        }
        else if (routineAction != Action.IDLE) {
            if (JevServerService.get(entity.getServer()).remoteRequired()) {
                releaseRoutine();
                nextRoutineTick = entity.getWorld().getTime() + 200;
                provider = "waiting-jev";
                error = reason;
            } else {
                action = routineAction;
                provider = "rule-fallback";
                routineApproved = false;
                routineRequested = false;
                routineModelAwaiting = false;
                JevServerService.get(entity.getServer()).suspendVillager(id());
            }
        }
    }

    private void waitDanger(String reason, long retryDelay) {
        dangerChoiceWait = retireChoice(dangerChoiceWait);
        releaseWalkTarget();
        generation++;
        remoteWorld = null;
        dangerApproved = false;
        dangerRequested = false;
        awaitingMovement = false;
        modelIntentUntil = 0;
        homeDestination = null;
        modelHome = null;
        action = Action.IDLE;
        provider = "waiting-jev";
        error = reason;
        dangerRetryTick = entity.getWorld().getTime() + retryDelay;
        JevServerService.get(entity.getServer()).suspendVillager(id());
    }

    public void invalidateRemote(String reason) {
        finishSuccessionChoice(true);cancelSuccessionRoute(reason);
        finishPrivateSeedChoice(true);
        finishContactChoice(true);cancelPublicContact(reason);
        releasePublicWork(reason);
        if (purchaseToken != null) releasePurchaseApproach("unavailable", "remote-invalidated");
        cancelChildApproach(reason);
        cancelChildChoice(reason);
        if (chiefId != null) return;
        foodChoiceWait = retireChoice(foodChoiceWait);
        dangerChoiceWait = retireChoice(dangerChoiceWait);
        routineChoiceWait = retireChoice(routineChoiceWait);
        generation++;
        remoteWorld = null;
        fallback(reason);
    }

    public void stop() {
        finishSuccessionChoice(true);cancelSuccessionRoute("stopped");
        finishPrivateSeedChoice(true);
        wood.cancel("unloaded-or-stopped");tools.cancel("unloaded-or-stopped");
        finishContactChoice(true);cancelPublicContact("stopped");
        finishFoodRequest(true);
        finishFoodPlan(true);
        releaseBread("unloaded-or-stopped");
        chiefSurvey.cancel("stopped");
        releasePublicWork("unloaded-or-stopped");
        if (enterpriseJob != null) releaseEnterpriseWork("unloaded-or-stopped");
        if (purchaseToken != null) releasePurchaseApproach("unavailable", "controller-stopped");
        cancelChildApproach("unloaded-or-stopped");
        cancelChildChoice("unloaded-or-stopped");
        foodChoiceWait = retireChoice(foodChoiceWait);
        dangerChoiceWait = retireChoice(dangerChoiceWait);
        routineChoiceWait = retireChoice(routineChoiceWait);
        cancelFood("unloaded-or-stopped");
        releaseBuild("unloaded-or-stopped");
        releaseFarm("unloaded-or-stopped");
        releaseStore("unloaded-or-stopped");
        releaseRoutine();
        dangerApproved = false;
        dangerRequested = false;
        dangerHomeSite = null;
        if (!active) return;
        active = false;
        generation++;
        remoteWorld = null;
        awaitingMovement = false;
        modelIntentUntil = 0;
        releaseWalkTarget();
        provider = "vanilla";
        JevServerService.get(entity.getServer()).unregisterVillager(id());
        action = Action.IDLE;
        observation = null;
        homeDestination = null;
        error = "none";
    }

    public enum RequestKind { NONE, SUCCESSION, PRIVATE_SEED, FOOD_PLAN, PUBLIC_REQUEST, PUBLIC_CONTACT, PUBLIC_WORK, APPROACH, CHILD, FOOD, DANGER, ROUTINE }
    /** Captured when a durable reservation is requested, before its async ACK. */
    public record RequestScope(UUID controllerId,long generation,RequestKind kind) {
        public RequestScope {
            Objects.requireNonNull(controllerId);Objects.requireNonNull(kind);
            if(generation<0) throw new IllegalArgumentException("Invalid controller generation");
        }
    }
    public RequestScope requestScope() {
        return new RequestScope(auditControllerId,generation,successionOffer!=null?RequestKind.SUCCESSION:privateSeedOffer!=null?RequestKind.PRIVATE_SEED:contactOffer!=null?RequestKind.PUBLIC_CONTACT:foodRequestOffer!=null?RequestKind.PUBLIC_REQUEST:foodPlanOffer!=null?RequestKind.FOOD_PLAN:publicWorkOffer!=null?RequestKind.PUBLIC_WORK:childApproachRequested?RequestKind.APPROACH:childChoiceRequested?RequestKind.CHILD
                :foodRequested?RequestKind.FOOD:dangerRequested?RequestKind.DANGER:routineRequested?RequestKind.ROUTINE:RequestKind.NONE);
    }
    public record RemoteTicket(VillagerSnapshot observation, long generation, UUID hostileId,
                               BlockPos routineDestination, long startedNanos, GlobalPos site) { }

    public VillagerActivitySnapshot activitySnapshot() {
        return new VillagerActivitySnapshot(action, provider, true);
    }

    public String debug() {
        return "villager=" + id() + " privateSeedPhase="+choicePhase(privateSeedWait,false)+" foodPlanGoal="+foodPlanGoal()+" foodPlanRevision="+foodPlanRevision()+" foodRequestPhase="+choicePhase(foodRequestWait,false)+" foodPlanPhase="+choicePhase(foodPlanWait,false)+" foodPlanResults="+personalFoodPlan().view().recentResults()+publicContact.debug()+" publicContactChoice="+choicePhase(contactWait,false)+" publicContactEncounter="+contactEncounter+chiefSurvey.debug() + " lastChiefSurveyInstall="+lastChiefSurveyInstall + " publicWorkAction="+(publicWorkOffer==null?"none":publicWorkOffer.action())
                +" publicWorkPhase="+choicePhase(publicWorkWait,false)+" publicWorkProposed="+publicWorkProposed
                +" publicWorkApproved="+publicWorkApproved+" publicWorkDeclined="+publicWorkDeclined
                +" publicWorkCancelled="+publicWorkCancelled+" publicWorkCompleted="+publicWorkCompleted
                +" publicWorkResult="+publicWorkResult+" publicWorkLastFailure="+publicWorkLastFailure
                +" publicWorkLastFailureTick="+publicWorkLastFailureTick+childApproach.debug()+wood.debug()+tools.debug()+" childApproachRequested="+childApproachRequested
                +" childApproachPhase="+choicePhase(childApproachWait,false)+" childApproachRegistrations="+childApproachRegistrations
                +" childApproachAccepted="+childApproachAccepted+" childApproachRejected="+childApproachRejected
                +" lastApproachOfferTick="+lastApproachOfferTick+" lastApproachOfferGeneration="+lastApproachOfferGeneration
                +" lastApproachOfferOpen="+lastApproachOfferOpen+" lastApproachOfferOwner="+lastApproachOfferOwner
                +" lastApproachOfferBindings="+lastApproachOfferBindings+" approachNavigationPauses="+approachNavigationPauses
                + childChoice.debug()+" childChoiceRequested="+childChoiceRequested
                +" childChoicePhase="+choicePhase(childChoiceWait,false)+" childChoiceRegistrations="+childChoiceRegistrations
                +" childChoiceAccepted="+childChoiceAccepted+" childChoiceRejected="+childChoiceRejected
                +" lastChildOfferTick="+lastChildOfferTick+" lastChildOfferGeneration="+lastChildOfferGeneration
                +" lastChildOfferOpen="+lastChildOfferOpen+" lastChildOfferOwner="+lastChildOfferOwner
                +" lastChildOfferTargetHead="+lastChildOfferTargetHead+" lastChildOfferBindings="+lastChildOfferBindings
                +" childNavigationPauses="+childNavigationPauses+" lastChildNavigationPauseTick="+lastChildNavigationPauseTick
                +" lastChildNavigationPauseGeneration="+lastChildNavigationPauseGeneration
                + foodPickup.debug()+" foodRequested="+foodRequested+" foodRemoteRegistrations="+foodRemoteRegistrations+" foodRemoteAccepted="+foodRemoteAccepted+" foodRemoteRejected="+foodRemoteRejected + " danger=" + danger() + " action=" + action
                + " provider=" + provider + " homeOffered=" + (observation != null && observation.homeKnown())
                + " sleeping=" + entity.isSleeping() + " profession=" + entity.getVillagerData().getProfession()
                + " schedule=" + scheduledRoutine()
                + " enterpriseJob=" + enterpriseJob + " enterprisePreview=" + lastEnterprisePreview
                + " workActivity=" + entity.getBrain().hasActivity(Activity.WORK)
                + " routineTarget=" + (routineDestination == null ? "none" : routineDestination)
                + " lastRoutine=" + lastRoutineAction + " routineApplied=" + routineApplied
                + " routineExecuted=" + routineExecuted
                + " routineApproved=" + routineApproved + " routineRequested=" + routineRequested
                + " routinePhase=" + (routineAction == Action.IDLE ? "idle" : chiefId != null ? "chief-approved"
                    : routineApproved ? "approved" : routineRequested ? "waiting" : "rule")
                + " routineBoundSite=" + routineBoundSite + " generation=" + generation
                + " dangerApproved=" + dangerApproved + " dangerRequested=" + dangerRequested
                + " foodChoicePhase=" + choicePhase(foodChoiceWait, foodApproved)
                + " dangerChoicePhase=" + choicePhase(dangerChoiceWait, dangerApproved)
                + " routineChoicePhase=" + choicePhase(routineChoiceWait, routineApproved)
                + " ownedWalkTarget=" + (ownedWalkTarget != null && entity.getBrain()
                    .getOptionalRegisteredMemory(MemoryModuleType.WALK_TARGET).orElse(null) == ownedWalkTarget)
                + " jevApplied=" + applied + " jevExecuted=" + executed + " error=" + error
                + " model=" + (lastAnswer == null ? "none" : lastAnswer.model())
                + " lastModelAction=" + (lastAnswer == null ? "none" : lastAnswer.action())
                + " chiefOrder=" + (chiefId == null ? "none" : chiefId)
                + " chiefAccepted=" + chiefAccepted + " chiefExecuted=" + chiefExecuted
                + " storeTarget=" + (storeBarrel == null ? "none" : storeBarrel)
                + " purchaseToken=" + purchaseToken + " purchaseTarget=" + purchaseBarrel
                + " purchaseDestination=" + purchaseDestination
                + " navigationTarget=" + entity.getNavigation().getTargetPos()
                + " navigationPathTarget=" + (entity.getNavigation().getCurrentPath()==null ? null : entity.getNavigation().getCurrentPath().getTarget())
                + " purchaseSource=" + (purchaseToken == null ? "none" : purchaseGrant?"jev-public-food-grant":"jev-economy-purchase")
                + " purchaseUntil=" + purchaseUntil + " purchaseAccepted=" + purchaseAccepted
                + " purchaseArrived=" + purchaseArrived + " lastPurchaseResult=" + lastPurchaseResult
                + " lastPurchaseDiagnostic=" + lastPurchaseDiagnostic + " lastPurchaseElapsedTicks=" + lastPurchaseElapsedTicks
                + " purchaseAtMarket=" + purchaseAtMarket
                + " purchaseOwnsTasks=" + ownsPurchaseNavigation()
                + " purchaseTaskStartsPaused=" + purchaseTaskStartsPaused + " purchaseTaskUpdatesPaused=" + purchaseTaskUpdatesPaused
                + " purchaseExternalWalksBlocked=" + purchaseExternalWalksBlocked
                + " lastPurchasePreview=" + lastPurchasePreview + " purchasePreviewPathTests=" + purchasePreviewPathTests
                + " storeCity=" + storeCityId
                + " storeLaborContract=" + storeLaborContract + " storeLaborLimit=" + storeLaborLimit
                + " storeAccepted=" + storeAccepted + " storeExecuted=" + storeExecuted
                + " lastStoreMoved=" + lastStoreMoved + " lastStoreResult=" + lastStoreResult+" lastStoredItem="+lastStoredItem
                + " farmTarget=" + (farmCrop == null ? "none" : farmCrop)
                + " farmCity=" + farmCityId
                + " farmLaborContract=" + farmLaborContract
                + " farmAccepted=" + farmAccepted + " farmExecuted=" + farmExecuted
                + " breadActive="+(breadOrder!=null)+" breadAccepted="+breadAccepted+" breadExecuted="+breadExecuted
                + " lastBreadResult="+lastBreadResult
                + " farmHarvested=" + farmHarvested + " lastFarmResult=" + lastFarmResult
                + " lastCityCropYield=" + lastCityCropYield
                + " buildTarget=" + (buildAnchor == null ? "none" : buildAnchor)
                + " buildAccepted=" + buildAccepted + " buildPlaced=" + buildPlaced
                + " buildCompleted=" + buildCompleted + " lastBuildResult=" + lastBuildResult;
    }
}
