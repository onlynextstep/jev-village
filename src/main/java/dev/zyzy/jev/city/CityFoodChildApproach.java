package dev.zyzy.jev.city;

import dev.zyzy.jev.ai.Action;
import dev.zyzy.jev.ai.VillagerChildApproachObservation;
import dev.zyzy.jev.brain.ChildChoiceNavigation;
import dev.zyzy.jev.city.CityFoodChildChoice.ChildGuard;
import dev.zyzy.jev.city.CityFoodChildChoice.TargetGuard;
import dev.zyzy.jev.city.durability.*;
import java.util.*;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.ai.brain.BlockPosLookTarget;
import net.minecraft.entity.ai.brain.MemoryModuleType;
import net.minecraft.entity.ai.brain.WalkTarget;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.item.Items;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.village.VillagerProfession;
import net.minecraft.world.RaycastContext;

/** Local navigation permission only. No item lease, save, transaction or pickup. */
public final class CityFoodChildApproach {
    public static final int MAX_SCAN=64,MAX_CANDIDATES=4,MAX_PATH_TESTS=4;
    public static final long OFFER_TICKS=40,NAVIGATION_TICKS=600;
    public static final class Offer {
        private final VillagerChildApproachObservation observation;
        private final UUID journal,ownerSession;
        private final long ownerOpen;
        private final TargetGuard target;
        private final Map<Integer,ChildGuard> children;
        private Offer(VillagerChildApproachObservation observation,UUID journal,UUID session,long open,
                TargetGuard target,List<ChildGuard> children,RegistryWrapper.WrapperLookup lookup){
            this.observation=Objects.requireNonNull(observation);this.journal=Objects.requireNonNull(journal);
            this.ownerSession=Objects.requireNonNull(session);this.ownerOpen=open;this.target=Objects.requireNonNull(target);
            if(open<1||!observation.entityId().equals(target.entity())||!observation.cityId().equals(target.city())
                    ||observation.carriedCarrots()!=target.carried()||observation.needed()!=target.needed()
                    ||children==null||children.size()!=observation.candidates().size())throw invalid("offer-target");
            var slots=new LinkedHashMap<Integer,ChildGuard>();var uuids=new HashSet<UUID>();
            for(int i=0;i<children.size();i++){
                var c=Objects.requireNonNull(children.get(i));var wire=observation.candidates().get(i);
                var stack=c.image().decodeStacks(Objects.requireNonNull(lookup)).getFirst();
                if(!uuids.add(c.uuid())||!c.origin().journalId().equals(journal)
                        ||!c.origin().sourceIdentity().cityId().equals(target.city())
                        ||!stack.isOf(Items.CARROT)||wire.count()!=stack.getCount())throw invalid("offer-source");
                slots.put(i+1,c);
            }
            this.children=Map.copyOf(slots);
        }
        public VillagerChildApproachObservation observation(){return observation;}
        public UUID journal(){return journal;}
        public UUID ownerSession(){return ownerSession;}
        public long ownerOpen(){return ownerOpen;}
        public TargetGuard targetGuard(){return target;}
        public Map<Integer,ChildGuard> children(){return children;}
    }
    private final VillagerEntity resident;
    private Offer approved;
    private int selectedSlot,lastSelectedSlot;
    private UUID lastSelectedSource;
    private long until,nextAttempt,lastGeneration,accepted,arrived,nextPathTick;
    private String result="none",lastProvider="none";
    private BlockPos stand;
    private WalkTarget walk;
    private Path ownPath;
    public CityFoodChildApproach(VillagerEntity resident){this.resident=Objects.requireNonNull(resident);}
    public boolean active(){return approved!=null;}

    public Offer observe(){
        var world=world();if(world==null)return null;requireThread(world);
        if(active()||world.getTime()<nextAttempt)return null;
        var service=CityFoodTransactionService.get(world.getServer());var city=currentCity(world);
        if(service==null||city==null)return null;
        try{service.scatterRequireIdle();}catch(IllegalStateException unavailable){result="owner-pending";return null;}
        var index=service.scatterIndex();if(index==null||index.ownerOpenSequence()<1)return null;
        var local=new ArrayList<ItemEntity>();
        // Actual existing entity lookup; no chunk acquisition or pathfinding.
        world.collectEntitiesByType(EntityType.ITEM,resident.getBoundingBox().expand(16),i->true,local,MAX_SCAN);
        local.sort(Comparator.comparing(i->i.getUuid().toString()));
        var candidates=new ArrayList<VillagerChildApproachObservation.Candidate>();var guards=new ArrayList<ChildGuard>();TargetGuard target=null;
        for(var item:local){
            if(candidates.size()==MAX_CANDIDATES)break;
            if(!localSource(world,city,item))continue;
            try{
                var read=service.inspectChildApproach(world,resident,item);var next=targetGuard(read,city);
                // Navigation is only offered for cargo which still needs an
                // approach. Nearby cargo stays in the independent, unchanged
                // strict pickup observation; this check acquires no lease.
                if(nativePickupReady(world,item))continue;
                if(target!=null&&!CityFoodChildChoice.sameTarget(target,next))continue;
                target=next;guards.add(childGuard(read));
                candidates.add(new VillagerChildApproachObservation.Candidate(candidates.size()+1,"minecraft:carrot",item.getStack().getCount(),resident.getPos().distanceTo(item.getPos())));
            }catch(IllegalStateException|IllegalArgumentException rejected){/* No replacement action is chosen. */}
        }
        if(candidates.isEmpty()){result="no-current-visible-approach-child";return null;}
        result="offered";
        return new Offer(new VillagerChildApproachObservation(resident.getUuid(),city.id(),world.getTime(),resident.getHealth(),resident.getMaxHealth(),target.carried(),target.needed(),candidates),
                index.journalId(),service.scatterWitness().status().session(),index.ownerOpenSequence(),target,guards,world.getRegistryManager());
    }

    /** Current loaded facts only. Does not install movement or touch save/lease state. */
    public boolean validateCurrent(Offer offer,int slot,boolean navigating){
        var world=world();if(world==null)return false;requireThread(world);
        try{
            var service=CityFoodTransactionService.get(world.getServer());var city=currentCity(world);
            if(service==null||city==null||offer==null)return false;
            var original=offer.children().get(slot);if(original==null)return false;
            if(!(world.getEntity(original.uuid()) instanceof ItemEntity item)||!localSource(world,city,item))return false;
            var read=service.inspectChildApproach(world,resident,item);var index=service.scatterIndex();
            requireSelection(offer,slot,targetGuard(read,city),childGuard(read),index.journalId(),service.scatterWitness().status().session(),index.ownerOpenSequence(),world.getTime(),navigating);
            return true;
        }catch(IllegalStateException|IllegalArgumentException rejected){return false;}
    }

    public boolean accept(Offer offer,Action action,String provider,long generation){
        var world=world();if(world==null)return false;requireThread(world);
        if(active()||generation<0||!Set.of("jev","jev-test").contains(provider))throw invalid("active-or-provider");
        int slot=VillagerChildApproachObservation.slotForAction(action);
        if(slot==0){defer(200,"model-idle");return true;}
        if(!validateCurrent(offer,slot,false)){result="stale-original-offer";return false;}
        var city=currentCity(world);var source=(ItemEntity)world.getEntity(offer.children().get(slot).uuid());
        if(nativePickupReady(world,source)){result="already-arrived-needs-new-pickup-offer";return false;}
        var path=findSelectedPath(world,city,offer.children().get(slot));
        if(path==null){result="selected-unreachable-or-path-budget";nextAttempt=world.getTime()+40;return false;}
        approved=offer;selectedSlot=slot;until=world.getTime()+NAVIGATION_TICKS;nextPathTick=world.getTime()+20;
        lastSelectedSlot=slot;lastSelectedSource=source.getUuid();lastProvider=provider;lastGeneration=generation;
        walk=new WalkTarget(new BlockPosLookTarget(Vec3d.ofBottomCenter(stand)),0.5F,0);
        resident.getBrain().remember(MemoryModuleType.WALK_TARGET,walk);
        ownPath=path;
        if(!resident.getNavigation().startMovingAlong(path,0.5)){cancel("selected-path-start-failed");return false;}
        accepted++;result="navigating-original-child";return true;
    }

    /** True while the approved navigation owns this movement turn. Arrival only
     * returns control to fresh perception; it never invokes the pickup owner. */
    public boolean tick(){
        if(!active())return false;var world=world();if(world==null){cancel("unloaded-or-dimension");return false;}requireThread(world);
        if(world.getTime()>=until){cancel("navigation-expired");return false;}
        var city=currentCity(world);var service=CityFoodTransactionService.get(world.getServer());
        var original=approved.children().get(selectedSlot);
        if(city==null||service==null||!(world.getEntity(original.uuid()) instanceof ItemEntity item)||!localSource(world,city,item)){
            cancel("original-missing-obstructed-or-no-need");return false;
        }
        if(targetMigrating(world,service)){
            if(!migrationWaitAssets(world,service,city,item)){cancel("migration-assets-changed");return false;}
            clearOwnedMovement();result="waiting-original-target-route";return true;
        }
        if(!validateCurrent(approved,selectedSlot,true)){cancel("original-authority-or-assets-changed");return false;}
        if(nativePickupReady(world,item)){arrived++;cancel("arrived-needs-new-pickup-offer");return false;}
        var remembered=resident.getBrain().getOptionalRegisteredMemory(MemoryModuleType.WALK_TARGET).orElse(null);
        var currentPath=resident.getNavigation().getCurrentPath();
        if(remembered!=null&&remembered!=walk||currentPath!=null&&currentPath!=ownPath
                &&(remembered!=walk||!currentPath.getTarget().equals(stand))){cancel("walk-target-preempted");return false;}
        if(remembered==walk&&currentPath!=null)ownPath=currentPath;
        if(resident.getNavigation().isIdle()){
            if(world.getTime()<nextPathTick)return true;
            var path=findSelectedPath(world,city,original);nextPathTick=world.getTime()+20;
            if(path==null){cancel("selected-path-unavailable");return false;}
            ownPath=path;
            if(!resident.getNavigation().startMovingAlong(path,0.5)){cancel("selected-path-start-failed");return false;}
            walk=new WalkTarget(new BlockPosLookTarget(Vec3d.ofBottomCenter(stand)),0.5F,0);
        }
        resident.getBrain().remember(MemoryModuleType.WALK_TARGET,walk);result="navigating-original-child";return true;
    }

    private Path findSelectedPath(ServerWorld world,CityRegistryState.City city,ChildGuard source){
        var registry=CityRegistryState.lookup(world);var p=BlockPos.ofFloored(source.x(),source.y(),source.z());
        // Four stand positions belong to the already selected source, never four
        // substitute resources. Native ChunkCache uses getWorldChunk(create=false).
        for(int[] offset:new int[][]{{1,0},{-1,0},{0,1},{0,-1}}){
            var destination=p.add(offset[0],0,offset[1]);
            if(!city.contains(destination)||!world.isChunkLoaded(destination))continue;
            if(!registry.claimFoodPathTest(world.getTime()))return null;
            var path=resident.getNavigation().findPathTo(destination,0);
            if(path!=null&&path.reachesTarget()){stand=destination.toImmutable();return path;}
        }
        return null;
    }
    private boolean nativePickupReady(ServerWorld world,ItemEntity item){
        try{CityFoodTransactionService.get(world.getServer()).inspectChildChoice(world,resident,item);return true;}
        catch(IllegalStateException|IllegalArgumentException notReady){return false;}
    }
    private boolean targetMigrating(ServerWorld world,CityFoodTransactionService service){
        var i=service.scatterIndex();if(i==null)return false;var h=i.routeHead(resident.getUuid());
        return i.migrationActive(resident.getUuid())||i.markerRetirementActive(resident.getUuid())
                ||h!=null&&(h.route().chunkX()!=(resident.getBlockPos().getX()>>4)||h.route().chunkZ()!=(resident.getBlockPos().getZ()>>4));
    }
    private boolean migrationWaitAssets(ServerWorld world,CityFoodTransactionService service,CityRegistryState.City city,ItemEntity item){
        try{
        var index=service.scatterIndex();var original=approved.children().get(selectedSlot);var state=((FoodEndpointAccess)resident).jev$foodEndpointState();
        var source=((FoodScatterItemAccess)item).jev$scatterItemState();var authority=index.effectiveChildHead(item.getUuid());
        if(authority==null||authority.state()!=FoodTransactionJournalIndex.ChildAuthorityState.ORIGINAL
                ||!service.scatterChildParentVerified(item.getUuid())||state.hasCancellationEvidence()||source.endpoint().hasCancellationEvidence()
                ||!state.writable()||!source.writable()||!source.held()||index.death(resident.getUuid())!=null
                ||index.childPickupTargetLocked(resident.getUuid())||index.childReproofTargetLocked(resident.getUuid())
                ||state.birth()==null||state.receipt()==null||source.origin()==null||source.endpoint().receipt()==null)return false;
        var head=index.routeHead(resident.getUuid());var endpoint=index.endpoint(resident.getUuid());
        if(head==null||endpoint==null||endpoint.activeTransaction()!=null||!endpoint.receipt().equals(state.receipt()))return false;
        var current=targetGuard(state.birth(),state.receipt(),FoodInventoryImage.capture(resident.getInventory(),world.getRegistryManager()),head,city);
        var child=new ChildGuard(item.getUuid(),source.origin(),source.endpoint().receipt(),FoodInventoryImage.fromStacks(List.of(item.getStack()),world.getRegistryManager()),original.route(),item.getX(),item.getY(),item.getZ());
        try{requireSelection(approved,selectedSlot,current,child,index.journalId(),service.scatterWitness().status().session(),index.ownerOpenSequence(),world.getTime(),true);return true;}
        catch(IllegalStateException|IllegalArgumentException changed){return false;}
        }catch(IllegalStateException|IllegalArgumentException changed){return false;}
    }

    public void cancel(String reason){var world=world();if(world!=null)requireThread(world);clearOwnedMovement();approved=null;selectedSlot=0;stand=null;walk=null;ownPath=null;result=reason;}
    public void defer(long ticks,String reason){if(ticks<0||ticks>24000)throw invalid("defer");cancel(reason);var w=world();nextAttempt=w==null?0:Math.addExact(w.getTime(),ticks);}
    private void clearOwnedMovement(){
        boolean ownsWalk=walk!=null&&resident.getBrain().getOptionalRegisteredMemory(MemoryModuleType.WALK_TARGET).orElse(null)==walk;
        var currentPath=resident.getNavigation().getCurrentPath();
        boolean ownsPath=ownPath!=null&&currentPath==ownPath;
        if(ownsWalk)
            resident.getBrain().forget(MemoryModuleType.WALK_TARGET);
        if(ownsWalk||ownPath!=null&&resident.getBrain().getOptionalRegisteredMemory(MemoryModuleType.PATH).orElse(null)==ownPath)
            resident.getBrain().forget(MemoryModuleType.PATH);
        if(ownsWalk||ownsPath)ChildChoiceNavigation.pause(resident);
    }
    static Offer offerForGuard(VillagerChildApproachObservation observation,UUID journal,UUID session,long open,TargetGuard target,List<ChildGuard> children,RegistryWrapper.WrapperLookup lookup){return new Offer(observation,journal,session,open,target,children,lookup);}
    static void requireSelection(Offer offer,int slot,TargetGuard target,ChildGuard source,UUID journal,UUID session,long open,long tick,boolean navigating){
        if(offer==null||slot<1||slot>MAX_CANDIDATES||!offer.children().containsKey(slot)
                ||!offer.journal().equals(journal)||!offer.ownerSession().equals(session)||offer.ownerOpen()!=open
                ||tick<offer.observation().tick()||tick-offer.observation().tick()>=(navigating?NAVIGATION_TICKS+OFFER_TICKS:OFFER_TICKS)
                ||!(navigating?sameNavigatingTarget(offer.targetGuard(),target):CityFoodChildChoice.sameTarget(offer.targetGuard(),target))
                ||!CityFoodChildChoice.sameChild(offer.children().get(slot),source))throw invalid("stale-original-offer");
    }
    static boolean sameNavigatingTarget(TargetGuard a,TargetGuard b){return a!=null&&b!=null&&a.entity().equals(b.entity())&&a.city().equals(b.city())
            &&a.birth().equals(b.birth())&&a.receipt().equals(b.receipt())&&Arrays.equals(a.image().bytes(),b.image().bytes())
            &&a.carried()==b.carried()&&a.needed()==b.needed()&&a.reserve()==b.reserve()&&a.foodDue()==b.foodDue();}
    private TargetGuard targetGuard(CityFoodScatterChildPickup.Preflight read,CityRegistryState.City city){return targetGuard(read.targetBirth(),read.targetBefore(),read.targetImage(),read.targetHead(),city);}
    private TargetGuard targetGuard(FoodEndpointBirth birth,FoodEndpointReceipt receipt,FoodInventoryImage image,FoodEndpointRouteHead head,CityRegistryState.City city){
        var food=((ResidentFoodAccess)resident).jev$foodState();int carried=ResidentFoodState.carrots(resident.getInventory()),reserve=resident.getVillagerData().getProfession()==VillagerProfession.FARMER?1:0;
        return new TargetGuard(resident.getUuid(),city.id(),birth,receipt,image,head.route(),head.headHash(),carried,Math.max(0,reserve+1-carried),reserve,food.due());
    }
    private static ChildGuard childGuard(CityFoodScatterChildPickup.Preflight read){return new ChildGuard(read.origin().childUuid(),read.origin(),read.sourceBefore(),read.sourceImage(),read.sourceRoute(),read.sx(),read.sy(),read.sz());}
    private CityRegistryState.City currentCity(ServerWorld world){
        if(world!=world.getServer().getOverworld()||world.getEntity(resident.getUuid())!=resident||!resident.isAlive()||resident.isAiDisabled()||resident.hasVehicle()||resident.hasPassengers())return null;
        var registry=CityRegistryState.lookup(world);var city=registry==null||!registry.writable()?null:registry.residentOwner(resident.getUuid());var food=((ResidentFoodAccess)resident).jev$foodState();
        int reserve=resident.getVillagerData().getProfession()==VillagerProfession.FARMER?1:0;
        return city!=null&&city.foodEnabled()&&Boolean.TRUE.equals(city.residents().get(resident.getUuid()))&&city.contains(resident.getBlockPos())&&food.writable()&&food.pending()
                &&city.id().equals(food.city())&&ResidentFoodState.carrots(resident.getInventory())<reserve+1?city:null;
    }
    private boolean localSource(ServerWorld world,CityRegistryState.City city,ItemEntity item){return !item.isRemoved()&&item.getStack().isOf(Items.CARROT)&&item.getStack().getCount()>=1&&item.getStack().getCount()<=64
            &&city.contains(item.getBlockPos())&&resident.squaredDistanceTo(item)<=256&&visible(world,item);}
    private boolean visible(ServerWorld world,ItemEntity item){var view=new LoadedBlockView(world);var hit=view.raycast(new RaycastContext(resident.getEyePos(),new Vec3d(item.getX(),item.getBoundingBox().getCenter().y,item.getZ()),RaycastContext.ShapeType.COLLIDER,RaycastContext.FluidHandling.NONE,resident));return view.complete()&&hit.getType()==HitResult.Type.MISS;}
    private ServerWorld world(){return resident.getWorld() instanceof ServerWorld w?w:null;}
    private static void requireThread(ServerWorld world){if(!world.getServer().isOnThread())throw invalid("server-thread");}
    private static IllegalStateException invalid(String reason){return new IllegalStateException("food-child-approach-"+reason);}
    public String debug(){return " childApproachActive="+active()+" childApproachSelectedSlot="+lastSelectedSlot+" childApproachSelectedSource="+lastSelectedSource+" childApproachProvider="+lastProvider
            +" childApproachGeneration="+lastGeneration+" childApproachNavAccepted="+accepted+" childApproachArrived="+arrived+" childApproachResult="+result+" childApproachUntil="+until;}
}
