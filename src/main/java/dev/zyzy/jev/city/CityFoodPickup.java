package dev.zyzy.jev.city;

import dev.zyzy.jev.village.VillageStoreTransfer;
import dev.zyzy.jev.city.durability.FoodInventoryGuard;
import net.minecraft.block.entity.BarrelBlockEntity;
import net.minecraft.entity.ai.brain.MemoryModuleType;
import net.minecraft.entity.ai.brain.WalkTarget;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.village.VillagerProfession;
import net.minecraft.world.World;
import net.minecraft.world.RaycastContext;
import net.minecraft.util.hit.HitResult;
import java.util.Comparator;
import java.util.UUID;

/** Rule executor only. No model/world references escape the owning villager controller. */
public final class CityFoodPickup {
    private final VillagerEntity resident;
    private UUID cityId;
    private UUID transaction;
    private long controllerGeneration;
    private String transactionProvider, transactionItem;
    private BlockPos barrelPos, stand;
    private BarrelBlockEntity sourceBarrel;
    private int sourceSlot=-1;
    private ItemStack sourceStack=ItemStack.EMPTY;
    private String foodItem;
    private long cityEpoch;
    private WalkTarget walk;
    private long until, nextAttempt;
    private long completed, moved, jevCompleted;
    private String executionProvider="rule-based", lastReceiptProvider="none";
    private String offeredItem="none", lastReceivedItem="none";
    private boolean legacyRejected;
    private String result="none";
    private record Candidate(BarrelBlockEntity barrel,int slot,ItemStack stack,String item) { }
    public CityFoodPickup(VillagerEntity resident) {this.resident=resident;}
    public boolean active() {return barrelPos!=null;}
    public long completed(){return completed;}
    public long moved(){return moved;}
    public String lastReceivedItem(){return lastReceivedItem;}
    private boolean visible(ServerWorld world, BlockPos pos) {
        var view=new LoadedBlockView(world);
        var hit=view.raycast(new RaycastContext(resident.getEyePos(),Vec3d.ofCenter(pos),
                RaycastContext.ShapeType.COLLIDER,RaycastContext.FluidHandling.NONE,resident));
        return view.complete()&&hit.getType()==HitResult.Type.BLOCK&&hit.getBlockPos().equals(pos);
    }
    private BarrelBlockEntity loadedBarrel(ServerWorld world, BlockPos pos) {
        var blockEntity=new LoadedBlockView(world).getBlockEntity(pos);
        return blockEntity instanceof BarrelBlockEntity barrel?barrel:null;
    }
    private int seedReserve() {
        return resident.getVillagerData().getProfession()==VillagerProfession.FARMER?1:0;
    }
    /** A real meal of any supported food removes the need to take another public ration. */
    private int needed(String item) {
        if(!(resident.getWorld() instanceof ServerWorld world))return 0;
        var registry=CityRegistryState.get(world);
        var city=registry.writable()?registry.residentOwner(resident.getUuid()):null;
        if(city==null)return 0;
        int publicCarrots=dev.zyzy.jev.city.economy.EmeraldLaborState.publicCargo(world,city.id(),resident.getUuid());
        var available=CityFoodItems.consumable(resident.getInventory(),seedReserve(),publicCarrots);
        if(available==null||available.total()>0)return 0;
        if(item==null)return 1;
        if(seedReserve()==0||!item.equals("minecraft:carrot")&&!item.equals("minecraft:potato"))return 1;
        var raw=CityFoodItems.raw(resident.getInventory(),8);
        if(raw==null)return 0;
        int privateCount=raw.count(item)-(item.equals("minecraft:carrot")?publicCarrots:0);
        return 1+(privateCount==0?1:0);
    }
    private int needed() {return needed(foodItem);}
    /** The legacy service reselects its carrot slot later. Only one ordinary carrot slot can represent this offer. */
    private boolean legacySupported(BarrelBlockEntity barrel,int slot,ItemStack stack) {
        if(!stack.isOf(Items.CARROT)||!ItemStack.areItemsAndComponentsEqual(stack,new ItemStack(Items.CARROT)))return false;
        for(int i=0;i<barrel.size();i++)if(i!=slot&&barrel.getStack(i).isOf(Items.CARROT))return false;
        return true;
    }
    private Candidate candidate(ServerWorld world,BlockPos pos) {
        if(!visible(world,pos))return null;
        var barrel=loadedBarrel(world,pos);
        if(barrel==null||barrel.getLootTable()!=null
                ||!FoodInventoryGuard.operationAllowed(barrel,resident.getInventory())
                ||CityFoodItems.raw(barrel,27)==null)return null;
        boolean legacy=CityFoodTransactionService.get(world.getServer())!=null;
        for(int slot=0;slot<barrel.size();slot++) {
            var stack=barrel.getStack(slot);String item=CityFoodItems.itemId(stack);
            if(item==null||stack.getCount()<1||stack.getCount()>64||needed(item)==0
                    ||!VillageStoreTransfer.hasRoom(resident.getInventory(),stack))continue;
            if(legacy&&!legacySupported(barrel,slot,stack)){legacyRejected=true;continue;}
            return new Candidate(barrel,slot,stack.copy(),item);
        }
        return null;
    }
    /** The original container, slot, full components/count and charter generation are all part of the intent. */
    private boolean bindingMatches(ServerWorld world,CityRegistryState registry) {
        if(sourceBarrel==null||sourceSlot<0||sourceSlot>=sourceBarrel.size()||sourceStack.isEmpty()
                ||foodItem==null||registry.knowledgeEpoch(cityId)!=cityEpoch
                ||loadedBarrel(world,barrelPos)!=sourceBarrel||sourceBarrel.getLootTable()!=null
                ||!FoodInventoryGuard.operationAllowed(sourceBarrel,resident.getInventory()))return false;
        var actual=sourceBarrel.getStack(sourceSlot);
        return actual.getCount()==sourceStack.getCount()&&ItemStack.areItemsAndComponentsEqual(actual,sourceStack)
                &&foodItem.equals(CityFoodItems.itemId(actual))
                &&VillageStoreTransfer.hasRoom(resident.getInventory(),actual)
                &&(CityFoodTransactionService.get(world.getServer())==null||legacySupported(sourceBarrel,sourceSlot,actual));
    }
    private boolean transactionContextCurrent(ServerWorld world) {
        var registry=CityRegistryState.get(world);
        var city=registry.writable()?registry.residentOwner(resident.getUuid()):null;
        return city!=null&&city.id().equals(cityId)&&registry.knowledgeEpoch(cityId)==cityEpoch
                &&barrelPos!=null&&loadedBarrel(world,barrelPos)==sourceBarrel;
    }
    public boolean tick() {return tick(true);}
    public BlockPos target() {return barrelPos;}
    public void provider(String source) {executionProvider=source;}
    public void generation(long value){controllerGeneration=value;}
    /** Poll completion even during danger or controller cancellation; the map owns committed obligations. */
    public void pollTransaction() {
        if(transaction==null||resident.getServer()==null)return;
        var service=CityFoodTransactionService.get(resident.getServer());if(service==null)return;
        var done=service.result(transaction);if(done==null)return;
        transaction=null;
        if(done.state().equals("SEALED")) {
            completed++;moved+=done.quantity();lastReceiptProvider=done.provider();lastReceivedItem=transactionItem;
            if(done.provider().equals("jev"))jevCompleted++;
        }
        transactionItem=null;
        cancel(done.state().equals("SEALED")?"received":"transaction-aborted");
    }
    public void defer(long ticks) {defer(ticks,"model-idle");}
    public void defer(long ticks,String reason) {cancel(reason);nextAttempt=resident.getWorld().getTime()+ticks;}
    public dev.zyzy.jev.ai.VillagerFoodObservation observe() {
        if(!active()||!(resident.getWorld() instanceof ServerWorld world))return null;
        var registry=CityRegistryState.get(world);
        var city=registry.writable()?registry.residentOwner(resident.getUuid()):null;
        var food=((ResidentFoodAccess)resident).jev$foodState();
        if(city!=null&&dev.zyzy.jev.city.economy.EmeraldLaborService.enabled(world,city.id()))return null;
        double distance=resident.getPos().distanceTo(Vec3d.ofCenter(barrelPos));
        if(city==null||!city.foodEnabled()||!city.id().equals(cityId)||!city.contains(resident.getBlockPos())
            ||!city.barrels().contains(barrelPos)||!city.allowsEdit(barrelPos)
            ||!food.writable()||!cityId.equals(food.city())||!food.pending()||needed()==0
            ||world.getTime()>=until||distance>16||!world.isChunkLoaded(barrelPos)||!visible(world,barrelPos)
            ||!bindingMatches(world,registry))return null;
        int count=sourceStack.getCount();
        return new dev.zyzy.jev.ai.VillagerFoodObservation(resident.getUuid(),cityId,world.getTime(),
            resident.getHealth(),resident.getMaxHealth(),distance,needed(),
            sourceStack.isOf(Items.CARROT)?count:0,foodItem,count);
    }
    public boolean tick(boolean mayExecute) {
        pollTransaction();
        if(transaction!=null&&resident.getServer()!=null) {
            var service=CityFoodTransactionService.get(resident.getServer());
            if(service!=null)service.authorization(transaction,controllerGeneration,mayExecute
                    &&executionProvider.equals(transactionProvider)&&resident.getWorld() instanceof ServerWorld world
                    &&transactionContextCurrent(world));
            pauseMovement();result="waiting-durable-transaction";return true;
        }
        if(!(resident.getWorld() instanceof ServerWorld world)||world.getRegistryKey()!=World.OVERWORLD) {
            cancel("dimension");return false;
        }
        long now=world.getTime();var registry=CityRegistryState.get(world);
        var city=registry.writable()?registry.residentOwner(resident.getUuid()):null;
        var food=((ResidentFoodAccess)resident).jev$foodState();
        // Existing legacy obligations are polled above, but the opted-in economy never gives free public food.
        if(city!=null&&dev.zyzy.jev.city.economy.EmeraldLaborService.enabled(world,city.id())) {
            cancel("economic-public-sale");return false;
        }
        if(city==null||!city.foodEnabled()||!Boolean.TRUE.equals(city.residents().get(resident.getUuid()))
                ||!city.contains(resident.getBlockPos())||!food.writable()||!city.id().equals(food.city())
                ||!food.pending()||needed()==0) {cancel("no-current-need");return false;}
        if(active()&&(!city.id().equals(cityId)||!city.barrels().contains(barrelPos)
                ||!city.allowsEdit(barrelPos)||now>=until||!bindingMatches(world,registry))) {
            cancel("invalidated-or-expired");return false;
        }
        if(!active()) {
            if(now<nextAttempt)return false;
            nextAttempt=now+80+(resident.getUuid().hashCode()&15);legacyRejected=false;
            // Bounded visible offers are bound before requesting the resident's independent choice.
            var candidates=city.barrels().stream().filter(p->world.isChunkLoaded(p)&&city.allowsEdit(p)
                &&resident.getPos().squaredDistanceTo(Vec3d.ofCenter(p))<=16*16)
                .sorted(Comparator.comparingDouble(p->resident.getPos().squaredDistanceTo(Vec3d.ofCenter(p)))).toList();
            for(BlockPos position:candidates) {
                var offered=candidate(world,position);if(offered==null)continue;
                BlockPos destination=null;
                if(resident.getPos().squaredDistanceTo(Vec3d.ofCenter(position))<=9)destination=resident.getBlockPos();
                else for(int[] offset:new int[][]{{1,0},{-1,0},{0,1},{0,-1}}) {
                    var p=position.add(offset[0],0,offset[1]);if(!city.allowsEdit(p)||!world.isChunkLoaded(p))continue;
                    if(!registry.claimFoodPathTest(now)){result="path-budget";return false;}
                    var path=resident.getNavigation().findPathTo(p,0);
                    if(path!=null&&path.reachesTarget()){destination=p;break;}
                }
                if(destination==null)continue;
                cityId=city.id();cityEpoch=registry.knowledgeEpoch(cityId);barrelPos=position.toImmutable();
                sourceBarrel=offered.barrel();sourceSlot=offered.slot();sourceStack=offered.stack();foodItem=offered.item();
                offeredItem=foodItem;stand=destination.toImmutable();until=now+600;result="moving";break;
            }
            if(!active()){result=legacyRejected?"legacy-carrot-only-binding-unsupported":"no-visible-stock-or-path";return false;}
        }
        if(!bindingMatches(world,registry)){cancel("bound-food-changed-or-full");return false;}
        if(!mayExecute){pauseMovement();result="waiting-choice";return true;}
        if(resident.getPos().squaredDistanceTo(Vec3d.ofCenter(barrelPos))<=9) {
            if(!visible(world,barrelPos)){cancel("barrel-obstructed");return false;}
            var transactions=CityFoodTransactionService.get(world.getServer());
            if(transactions!=null) {
                if(!legacySupported(sourceBarrel,sourceSlot,sourceStack)) {cancel("legacy-carrot-only-binding-unsupported");return false;}
                try {transaction=transactions.request(world,city.id(),resident,sourceBarrel,Math.min(2,needed()),executionProvider,controllerGeneration,false);
                    transactionProvider=executionProvider;transactionItem=foodItem;
                    pauseMovement();result="waiting-durable-transaction";
                }catch(IllegalStateException refused){result="transaction-busy-or-unready";}
                return true;
            }
            String received=foodItem;
            int amount=VillageStoreTransfer.move(sourceBarrel,sourceSlot,resident.getInventory(),0,Math.min(2,needed()));
            if(amount>0){completed++;moved+=amount;lastReceiptProvider=executionProvider;lastReceivedItem=received;
                if(executionProvider.equals("jev"))jevCompleted++;cancel("received");}else cancel("empty-or-full");
            return true;
        }
        if(walk==null)walk=new WalkTarget(stand,0.5f,1);
        resident.getBrain().remember(MemoryModuleType.WALK_TARGET,walk);
        if(resident.getNavigation().isIdle()||resident.age%20==0)
            resident.getNavigation().startMovingTo(stand.getX()+0.5,stand.getY(),stand.getZ()+0.5,0.5);
        return true;
    }
    public void pauseMovement() {
        if(walk!=null&&resident.getBrain().getOptionalRegisteredMemory(MemoryModuleType.WALK_TARGET).orElse(null)==walk) {
            resident.getBrain().forget(MemoryModuleType.WALK_TARGET);resident.getNavigation().stop();
        }
    }
    public void cancel(String reason) {
        if(transaction!=null&&resident.getServer()!=null) {
            var service=CityFoodTransactionService.get(resident.getServer());if(service!=null)service.cancel(transaction);
        }
        if(!active())return;
        pauseMovement();
        cityId=null;barrelPos=null;stand=null;walk=null;sourceBarrel=null;sourceSlot=-1;
        sourceStack=ItemStack.EMPTY;foodItem=null;cityEpoch=0;result=reason;
    }
    public String debug() {return " foodTarget="+barrelPos+" foodPickupCompleted="+completed+" foodPickupMoved="+moved+" foodPickupResult="+result+" foodReceiptProvider="+lastReceiptProvider+" foodJevCompleted="+jevCompleted
            +" foodPickupOfferedItem="+offeredItem+" foodPickupLastReceivedItem="+lastReceivedItem
            +" foodPickupBoundSlot="+sourceSlot+" foodPickupBoundCount="+sourceStack.getCount();}
}
