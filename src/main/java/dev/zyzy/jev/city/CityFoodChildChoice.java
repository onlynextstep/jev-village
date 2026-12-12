package dev.zyzy.jev.city;

import dev.zyzy.jev.ai.Action;
import dev.zyzy.jev.ai.VillagerChildPickupObservation;
import dev.zyzy.jev.city.durability.*;
import java.util.*;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.item.Items;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.village.VillagerProfession;
import net.minecraft.world.RaycastContext;

/** Server-thread local model offers. Observation neither reserves cargo nor
 * grants save authority. The map owner, not this adapter, executes obligations. */
public final class CityFoodChildChoice {
    public static final int MAX_SCAN=64,MAX_CANDIDATES=4;
    public static final long OFFER_TICKS=40;
    public record TargetGuard(UUID entity,UUID city,FoodEndpointBirth birth,FoodEndpointReceipt receipt,
            FoodInventoryImage image,FoodEndpointSaveWitness.Route route,String routeHeadHash,
            int carried,int needed,int reserve,long foodDue) {
        public TargetGuard {Objects.requireNonNull(entity);Objects.requireNonNull(city);Objects.requireNonNull(birth);
            Objects.requireNonNull(receipt);Objects.requireNonNull(image);Objects.requireNonNull(route);Objects.requireNonNull(routeHeadHash);
            if(!entity.equals(receipt.identity().endpointId())||!city.equals(receipt.identity().cityId())
                    ||!birth.identity().equals(receipt.identity())||image.size()!=8||carried<0||carried>512
                    ||needed<1||needed>2||reserve<0||reserve>1||foodDue<1)throw invalid("target-guard");}
    }
    public record ChildGuard(UUID uuid,FoodScatterItemOrigin origin,FoodEndpointReceipt receipt,
            FoodInventoryImage image,FoodEndpointSaveWitness.Route route,double x,double y,double z) {
        public ChildGuard {Objects.requireNonNull(uuid);Objects.requireNonNull(origin);Objects.requireNonNull(receipt);
            Objects.requireNonNull(image);Objects.requireNonNull(route);origin.requireReceipt(receipt);
            if(!uuid.equals(origin.childUuid())||!origin.isFinal()||origin.role()!=FoodScatterItemOrigin.Role.INVENTORY_SPLIT
                    ||image.size()!=1||!image.digest().equals(origin.imageHash())||!route.equals(origin.originalRoute())
                    ||!Double.isFinite(x)||!Double.isFinite(y)||!Double.isFinite(z)
                    ||((int)Math.floor(x)>>4)!=route.chunkX()||((int)Math.floor(z)>>4)!=route.chunkZ())throw invalid("child-guard");}
    }
    public static final class Offer {
        private final VillagerChildPickupObservation observation;
        private final UUID journal,ownerSession;
        private final long ownerOpen;
        private final TargetGuard target;
        private final Map<Integer,ChildGuard> children;
        private Offer(VillagerChildPickupObservation observation,UUID journal,UUID ownerSession,long ownerOpen,
                TargetGuard target,List<ChildGuard> children){
            this.observation=Objects.requireNonNull(observation);this.journal=Objects.requireNonNull(journal);
            this.ownerSession=Objects.requireNonNull(ownerSession);this.target=Objects.requireNonNull(target);this.ownerOpen=ownerOpen;
            if(ownerOpen<1||!observation.entityId().equals(target.entity())||!observation.cityId().equals(target.city())
                    ||observation.carriedCarrots()!=target.carried()||observation.needed()!=target.needed()
                    ||children==null||children.size()!=observation.candidates().size())throw invalid("offer-target");
            var slots=new LinkedHashMap<Integer,ChildGuard>();var uuids=new HashSet<UUID>();
            for(int i=0;i<children.size();i++){var child=Objects.requireNonNull(children.get(i));
                if(!uuids.add(child.uuid())||!child.origin().journalId().equals(journal)
                        ||!child.origin().sourceIdentity().cityId().equals(target.city()))throw invalid("offer-source");
                slots.put(i+1,child);}
            this.children=Map.copyOf(slots);
        }
        public VillagerChildPickupObservation observation(){return observation;}
        public UUID journal(){return journal;}
        public UUID ownerSession(){return ownerSession;}
        public long ownerOpen(){return ownerOpen;}
        public TargetGuard targetGuard(){return target;}
        public Map<Integer,ChildGuard> children(){return children;}
    }
    private final VillagerEntity resident;
    private UUID transaction;
    private UUID lastSelectedSource,lastTransaction;
    private int lastSelectedSlot;
    private long lastGeneration;
    private String lastAcceptedProvider="none";
    private long nextAttempt,completed,moved,jevCompleted;
    private String result="none",lastProvider="none";
    public CityFoodChildChoice(VillagerEntity resident){this.resident=Objects.requireNonNull(resident);}
    public boolean pending(){return transaction!=null;}
    public void pollTransaction(){
        var world=world();if(transaction==null||world==null)return;requireThread(world);
        var service=CityFoodTransactionService.get(world.getServer());if(service==null)return;
        var settled=service.childChoiceResult(transaction);if(settled==null)return;
        if(!settled.state().equals("SEALED"))return;
        completed++;moved+=settled.quantity();lastProvider=settled.provider();if(lastProvider.equals("jev"))jevCompleted++;
        transaction=null;result="received";
    }
    public void defer(long ticks,String reason){
        var world=world();if(world!=null)requireThread(world);
        if(ticks<0||ticks>24000)throw invalid("defer");
        nextAttempt=world==null?0:Math.addExact(world.getTime(),ticks);result=pending()?"waiting-original-transaction":reason;
    }
    public void defer(long ticks){defer(ticks,"model-idle");}
    /** A null Offer during backoff is not permission to ask the same food
     * decision again through the approach action family. No movement is held. */
    public boolean decisionDeferred(long tick){return tick<nextAttempt;}
    public Offer observe(){
        var world=world();if(world==null)return null;requireThread(world);pollTransaction();
        if(pending()||world.getTime()<nextAttempt)return null;
        var service=CityFoodTransactionService.get(world.getServer());var city=currentCity(world);
        if(service==null||city==null)return null;
        try{service.scatterRequireIdle();}catch(IllegalStateException busy){result="owner-pending";return null;}
        var index=service.scatterIndex();if(index==null||index.ownerOpenSequence()<1)return null;
        var local=new ArrayList<ItemEntity>();
        // Fixed 1.21.1 World.collectEntitiesByType uses the existing entity lookup
        // and aborts at the result limit. No chunk acquisition or navigation occurs.
        world.collectEntitiesByType(EntityType.ITEM,resident.getBoundingBox().expand(4),item->true,local,MAX_SCAN);
        local.sort(Comparator.comparing(item->item.getUuid().toString()));
        var candidates=new ArrayList<VillagerChildPickupObservation.Candidate>();var guards=new ArrayList<ChildGuard>();TargetGuard target=null;
        for(var item:local){
            if(candidates.size()==MAX_CANDIDATES)break;
            if(item.isRemoved()||!item.getStack().isOf(Items.CARROT)||item.getStack().getCount()<1||item.getStack().getCount()>64
                    ||!city.contains(item.getBlockPos())||resident.squaredDistanceTo(item)>16||!visible(world,item))continue;
            try{
                var read=service.inspectChildChoice(world,resident,item);var nextTarget=targetGuard(read,city);
                if(target!=null&&!sameTarget(target,nextTarget))continue;
                target=nextTarget;guards.add(childGuard(read));
                candidates.add(new VillagerChildPickupObservation.Candidate(candidates.size()+1,"minecraft:carrot",item.getStack().getCount(),resident.getPos().distanceTo(item.getPos())));
            }catch(IllegalStateException|IllegalArgumentException unavailable){/* A rejected fact never becomes a fallback action. */}
        }
        if(candidates.isEmpty()){result="no-current-visible-child";return null;}
        var observation=new VillagerChildPickupObservation(resident.getUuid(),city.id(),world.getTime(),resident.getHealth(),resident.getMaxHealth(),target.carried(),target.needed(),candidates);
        result="offered";return new Offer(observation,index.journalId(),service.scatterWitness().status().session(),index.ownerOpenSequence(),target,guards);
    }
    public UUID accept(Offer offer,Action selection,String provider,long generation){
        var world=world();if(world==null)throw invalid("world");requireThread(world);
        if(pending()||generation<0||!Set.of("jev","jev-test").contains(provider))throw invalid("pending-or-provider");
        int slot=VillagerChildPickupObservation.slotForAction(selection);
        if(slot==0){defer(40,"model-idle");return null;}
        if(offer==null)throw invalid("missing-offer");
        var service=CityFoodTransactionService.get(world.getServer());var city=currentCity(world);
        if(service==null||city==null)throw invalid("city-or-owner");service.scatterRequireIdle();
        var original=offer.children().get(slot);if(original==null)throw invalid("unoffered-slot");
        var entity=world.getEntity(original.uuid());if(!(entity instanceof ItemEntity item)||!visible(world,item)
                ||!city.contains(item.getBlockPos())||!item.getStack().isOf(Items.CARROT)||resident.squaredDistanceTo(item)>16)throw invalid("original-not-currently-visible");
        var read=service.inspectChildChoice(world,resident,item);var index=service.scatterIndex();
        requireSelection(offer,slot,targetGuard(read,city),childGuard(read),index.journalId(),service.scatterWitness().status().session(),index.ownerOpenSequence(),world.getTime());
        transaction=service.requestChildPickupChoice(world,resident,item,provider,generation);
        lastSelectedSlot=slot;lastSelectedSource=original.uuid();lastTransaction=transaction;lastAcceptedProvider=provider;lastGeneration=generation;
        result="waiting-original-transaction";return transaction;
    }
    static void requireSelection(Offer offer,int slot,TargetGuard target,ChildGuard child,UUID journal,UUID session,long open,long tick){
        if(offer==null||slot<1||slot>MAX_CANDIDATES||!offer.children().containsKey(slot)
                ||!offer.journal().equals(journal)||!offer.ownerSession().equals(session)||offer.ownerOpen()!=open
                ||tick<offer.observation().tick()||tick-offer.observation().tick()>OFFER_TICKS
                ||!sameTarget(offer.targetGuard(),target)||!sameChild(offer.children().get(slot),child))throw invalid("stale-original-offer");
    }
    static boolean sameTarget(TargetGuard a,TargetGuard b){return a!=null&&b!=null&&a.entity().equals(b.entity())&&a.city().equals(b.city())
            &&a.birth().equals(b.birth())&&a.receipt().equals(b.receipt())&&sameImage(a.image(),b.image())&&a.route().equals(b.route())
            &&a.routeHeadHash().equals(b.routeHeadHash())&&a.carried()==b.carried()&&a.needed()==b.needed()&&a.reserve()==b.reserve()&&a.foodDue()==b.foodDue();}
    static boolean sameChild(ChildGuard a,ChildGuard b){return a!=null&&b!=null&&a.uuid().equals(b.uuid())&&a.origin().equals(b.origin())
            &&a.receipt().equals(b.receipt())&&sameImage(a.image(),b.image())&&a.route().equals(b.route())
            &&Double.compare(a.x(),b.x())==0&&Double.compare(a.y(),b.y())==0&&Double.compare(a.z(),b.z())==0;}
    static Offer offerForGuard(VillagerChildPickupObservation observation,UUID journal,UUID session,long open,TargetGuard target,List<ChildGuard> children){return new Offer(observation,journal,session,open,target,children);}
    private TargetGuard targetGuard(CityFoodScatterChildPickup.Preflight read,CityRegistryState.City city){
        var food=((ResidentFoodAccess)resident).jev$foodState();int carried=ResidentFoodState.carrots(resident.getInventory());
        int reserve=resident.getVillagerData().getProfession()==VillagerProfession.FARMER?1:0;
        return new TargetGuard(resident.getUuid(),city.id(),read.targetBirth(),read.targetBefore(),read.targetImage(),read.targetHead().route(),read.targetHead().headHash(),carried,Math.max(0,reserve+1-carried),reserve,food.due());
    }
    private static ChildGuard childGuard(CityFoodScatterChildPickup.Preflight read){return new ChildGuard(read.origin().childUuid(),read.origin(),read.sourceBefore(),read.sourceImage(),read.sourceRoute(),read.sx(),read.sy(),read.sz());}
    private CityRegistryState.City currentCity(ServerWorld world){
        if(world!=world.getServer().getOverworld()||world.getEntity(resident.getUuid())!=resident||!resident.isAlive()||resident.hasVehicle()||resident.hasPassengers())return null;
        var registry=CityRegistryState.lookup(world);var city=registry==null||!registry.writable()?null:registry.residentOwner(resident.getUuid());
        var food=((ResidentFoodAccess)resident).jev$foodState();int reserve=resident.getVillagerData().getProfession()==VillagerProfession.FARMER?1:0;
        return city!=null&&city.foodEnabled()&&Boolean.TRUE.equals(city.residents().get(resident.getUuid()))&&city.contains(resident.getBlockPos())
                &&food.writable()&&food.pending()&&city.id().equals(food.city())&&ResidentFoodState.carrots(resident.getInventory())<reserve+1?city:null;
    }
    private boolean visible(ServerWorld world,ItemEntity item){
        var view=new LoadedBlockView(world);var hit=view.raycast(new RaycastContext(resident.getEyePos(),new Vec3d(item.getX(),item.getBoundingBox().getCenter().y,item.getZ()),RaycastContext.ShapeType.COLLIDER,RaycastContext.FluidHandling.NONE,resident));
        return view.complete()&&hit.getType()==HitResult.Type.MISS;
    }
    private ServerWorld world(){return resident.getWorld() instanceof ServerWorld world?world:null;}
    private static void requireThread(ServerWorld world){if(!world.getServer().isOnThread())throw invalid("server-thread");}
    private static boolean sameImage(FoodInventoryImage a,FoodInventoryImage b){return Arrays.equals(a.bytes(),b.bytes());}
    private static IllegalStateException invalid(String reason){return new IllegalStateException("food-child-choice-"+reason);}
    public String debug(){var world=world();boolean forced=transaction!=null&&world!=null&&world.getServer().isOnThread()
            &&CityFoodTransactionService.get(world.getServer())!=null&&CityFoodTransactionService.get(world.getServer()).childChoiceForced(transaction);
        return " childChoiceTx="+transaction+" childChoiceForced="+forced+" childChoiceCompleted="+completed+" childChoiceMoved="+moved+" childChoiceResult="+result+" childChoiceProvider="+lastProvider+" childChoiceJevCompleted="+jevCompleted
                +" childChoiceSelectedSlot="+lastSelectedSlot+" childChoiceSelectedSource="+lastSelectedSource+" childChoiceLastTransaction="+lastTransaction+" childChoiceAcceptedProvider="+lastAcceptedProvider+" childChoiceGeneration="+lastGeneration;}
}
