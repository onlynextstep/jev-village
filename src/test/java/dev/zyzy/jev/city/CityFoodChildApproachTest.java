package dev.zyzy.jev.city;

import dev.zyzy.jev.ai.VillagerChildApproachObservation;
import dev.zyzy.jev.city.CityFoodChildChoice.ChildGuard;
import dev.zyzy.jev.city.CityFoodChildChoice.TargetGuard;
import dev.zyzy.jev.city.durability.*;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.util.*;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.brain.Brain;
import net.minecraft.entity.ai.brain.MemoryModuleType;
import net.minecraft.entity.ai.brain.WalkTarget;
import net.minecraft.entity.ai.control.MoveControl;
import net.minecraft.entity.ai.pathing.EntityNavigation;
import net.minecraft.entity.ai.pathing.MobNavigation;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.ai.pathing.PathNode;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtOps;
import net.minecraft.registry.BuiltinRegistries;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import com.mojang.serialization.Dynamic;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CityFoodChildApproachTest {
    private void run(String name)throws Throwable{
        var runtime=Class.forName("dev.zyzy.jev.city.economy.EmeraldCodecTestRuntime");
        var method=runtime.getDeclaredMethod("run",String.class,String.class);method.setAccessible(true);
        try{method.invoke(null,"dev.zyzy.jev.city.CityFoodChildApproachChecks",name);}
        catch(InvocationTargetException failure){throw failure.getCause();}
    }
    @Test void acceptsOnlyTheModelSelectedOriginalSlot()throws Throwable{run("acceptsOnlyTheModelSelectedOriginalSlot");}
    @Test void wholeWireCountMustDescribeTheActualImmutableCargo()throws Throwable{run("wholeWireCountMustDescribeTheActualImmutableCargo");}
    @Test void repliesCannotRefreshAtFortyTicksOrCrossBoots()throws Throwable{run("repliesCannotRefreshAtFortyTicksOrCrossBoots");}
    @Test void navigationMayChangeTargetRouteOnlyAfterApproval()throws Throwable{run("navigationMayChangeTargetRouteOnlyAfterApproval");}
    @Test void navigationNeverForgivesTargetAssetOrNeedChanges()throws Throwable{run("navigationNeverForgivesTargetAssetOrNeedChanges");}
    @Test void originalCargoCannotMoveChangeHeadOrAcquireDifferentComponents()throws Throwable{run("originalCargoCannotMoveChangeHeadOrAcquireDifferentComponents");}
    @Test void sourceAndTargetCannotCrossCitiesOrIncarnations()throws Throwable{run("sourceAndTargetCannotCrossCitiesOrIncarnations");}
    @Test void navigationIsBoundedAndDoesNotExtendTheReplyWindow()throws Throwable{run("navigationIsBoundedAndDoesNotExtendTheReplyWindow");}
    @Test void offerMapsListsAndCompleteImagesAreImmutable()throws Throwable{run("offerMapsListsAndCompleteImagesAreImmutable");}
    @Test void cancelsTheNativeReplannedPathOwnedByTheSameWalkTarget()throws Throwable{run("cancelsTheNativeReplannedPathOwnedByTheSameWalkTarget");}
    @Test void cancellationLeavesForeignNativeWalkPathAndInputsAlone()throws Throwable{run("cancellationLeavesForeignNativeWalkPathAndInputsAlone");}
}

/** Actual fixed-version registry/item/NBT guards; not runtime path or save proof. */
class CityFoodChildApproachChecks {
    private static RegistryWrapper.WrapperLookup lookup;
    static void initializeRegistries(){SharedConstants.createGameVersion();Bootstrap.initialize();lookup=BuiltinRegistries.createWrapperLookup();}
    private static final class F {
        final UUID journal=UUID.randomUUID(),session=UUID.randomUUID(),city=UUID.randomUUID(),resident=UUID.randomUUID();
        final FoodEndpointSaveWitness.Route route=new FoodEndpointSaveWitness.Route("minecraft:overworld","entities",0,0);
        final FoodInventoryImage empty=FoodInventoryImage.capture(new SimpleInventory(8),lookup);
        final FoodEndpointReceipt.Identity id=new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.RESIDENT,city,"minecraft:overworld",resident,UUID.randomUUID(),1,-60,1);
        final FoodEndpointBirth birth=FoodEndpointBirth.create(journal,id,UUID.randomUUID(),2);
        final FoodEndpointReceipt receipt=FoodEndpointReceipt.create(journal,id,0,UUID.randomUUID(),null,FoodEndpointReceipt.Phase.ANCHOR,FoodEndpointReceipt.ZERO_HASH,empty.digest(),3);
        final TargetGuard target=new TargetGuard(resident,city,birth,receipt,empty,route,"a".repeat(64),0,1,0,1);
        final ChildGuard first=child(city,UUID.randomUUID(),new ItemStack(Items.CARROT,29),7.25);
        final ChildGuard second=child(city,UUID.randomUUID(),new ItemStack(Items.CARROT,5),2.25);
        ChildGuard child(UUID city,UUID uuid,ItemStack stack,double x){
            var image=FoodInventoryImage.fromStacks(List.of(stack),lookup);var operation=UUID.randomUUID();
            var source=new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.BARREL,city,"minecraft:overworld",UUID.randomUUID(),UUID.randomUUID(),8,-60,0);
            var origin=FoodScatterItemOrigin.provisional(journal,operation,source,"b".repeat(64),FoodScatterItemOrigin.Role.INVENTORY_SPLIT,1,uuid,UUID.randomUUID(),route,image.digest()).finalized("c".repeat(64),10);
            var head=FoodEndpointReceipt.create(journal,origin.itemIdentity((int)Math.floor(x),-60,0),0,operation,null,FoodEndpointReceipt.Phase.ANCHOR,FoodEndpointReceipt.ZERO_HASH,image.digest(),10);
            return new ChildGuard(uuid,origin,head,image,route,x,-59.75,0.25);
        }
        CityFoodChildApproach.Offer offer(){return offer(List.of(first,second));}
        CityFoodChildApproach.Offer offer(List<ChildGuard> guards){
            var wire=new ArrayList<VillagerChildApproachObservation.Candidate>();
            for(int i=0;i<guards.size();i++)wire.add(new VillagerChildApproachObservation.Candidate(i+1,"minecraft:carrot",guards.get(i).image().decodeStacks(lookup).getFirst().getCount(),i==0?7:2));
            return CityFoodChildApproach.offerForGuard(new VillagerChildApproachObservation(resident,city,100,20,20,0,1,wire),journal,session,1,target,guards,lookup);
        }
        void verify(CityFoodChildApproach.Offer offer,int slot,TargetGuard t,ChildGuard c,long tick,boolean navigation){
            CityFoodChildApproach.requireSelection(offer,slot,t,c,journal,session,1,tick,navigation);
        }
        TargetGuard routeTarget(){return new TargetGuard(resident,city,birth,receipt,empty,new FoodEndpointSaveWitness.Route("minecraft:overworld","entities",1,0),"d".repeat(64),0,1,0,1);}
    }
    void acceptsOnlyTheModelSelectedOriginalSlot(){
        var f=new F();var offer=f.offer();f.verify(offer,1,f.target,f.first,110,false);
        // Slot one is deliberately farther away; distance does not choose slot two.
        assertTrue(offer.observation().candidates().getFirst().distance()>offer.observation().candidates().get(1).distance());
        assertThrows(IllegalStateException.class,()->f.verify(offer,1,f.target,f.second,110,false));
        assertThrows(IllegalStateException.class,()->f.verify(offer,3,f.target,f.second,110,false));
        var c=f.first;var decoded=new ChildGuard(c.uuid(),FoodScatterItemOrigin.decode(c.origin().encode()),FoodEndpointReceipt.fromNbt(c.receipt().toNbt()),FoodInventoryImage.fromBytes(c.image().bytes()),c.route(),c.x(),c.y(),c.z());
        f.verify(offer,1,f.target,decoded,110,false);
    }
    void wholeWireCountMustDescribeTheActualImmutableCargo(){
        var f=new F();var wrong=new VillagerChildApproachObservation(f.resident,f.city,100,20,20,0,1,List.of(new VillagerChildApproachObservation.Candidate(1,"minecraft:carrot",2,7)));
        assertThrows(IllegalStateException.class,()->CityFoodChildApproach.offerForGuard(wrong,f.journal,f.session,1,f.target,List.of(f.first),lookup));
        assertEquals(29,f.offer().observation().candidates().getFirst().count());
    }
    void repliesCannotRefreshAtFortyTicksOrCrossBoots(){
        var f=new F();var offer=f.offer();f.verify(offer,1,f.target,f.first,139,false);
        for(long tick:new long[]{99,140,1000})assertThrows(IllegalStateException.class,()->f.verify(offer,1,f.target,f.first,tick,false));
        assertThrows(IllegalStateException.class,()->CityFoodChildApproach.requireSelection(offer,1,f.target,f.first,f.journal,UUID.randomUUID(),1,110,false));
        assertThrows(IllegalStateException.class,()->CityFoodChildApproach.requireSelection(offer,1,f.target,f.first,UUID.randomUUID(),f.session,1,110,false));
        assertThrows(IllegalStateException.class,()->CityFoodChildApproach.requireSelection(offer,1,f.target,f.first,f.journal,f.session,2,110,false));
    }
    void navigationMayChangeTargetRouteOnlyAfterApproval(){
        var f=new F();var offer=f.offer();var moved=f.routeTarget();
        assertThrows(IllegalStateException.class,()->f.verify(offer,1,moved,f.first,110,false));
        f.verify(offer,1,moved,f.first,200,true);
        // The live inspector, not this immutable guard, must independently
        // establish that this is the current forced legal route/head.
        assertTrue(CityFoodChildApproach.sameNavigatingTarget(f.target,moved));
    }
    void navigationNeverForgivesTargetAssetOrNeedChanges(){
        var f=new F();var offer=f.offer();var marked=new SimpleInventory(8);var iron=new ItemStack(Items.IRON_INGOT,1);iron.set(DataComponentTypes.CUSTOM_NAME,Text.literal("asset in slot seven"));marked.setStack(7,iron);
        var image=FoodInventoryImage.capture(marked,lookup);var next=FoodEndpointReceipt.create(f.journal,f.id,1,UUID.randomUUID(),UUID.randomUUID(),FoodEndpointReceipt.Phase.BASELINE,f.receipt.headHash(),f.empty.digest(),11);
        for(var t:List.of(new TargetGuard(f.resident,f.city,f.birth,f.receipt,image,f.route,"a".repeat(64),0,1,0,1),
                new TargetGuard(f.resident,f.city,f.birth,next,f.empty,f.route,"a".repeat(64),0,1,0,1),
                new TargetGuard(f.resident,f.city,f.birth,f.receipt,f.empty,f.route,"a".repeat(64),0,2,1,1),
                new TargetGuard(f.resident,f.city,f.birth,f.receipt,f.empty,f.route,"a".repeat(64),0,1,0,2)))
            assertThrows(IllegalStateException.class,()->f.verify(offer,1,t,f.first,200,true));
    }
    void originalCargoCannotMoveChangeHeadOrAcquireDifferentComponents(){
        var f=new F();var offer=f.offer();var c=f.first;
        var moved=new ChildGuard(c.uuid(),c.origin(),c.receipt(),c.image(),c.route(),c.x()+0.01,c.y(),c.z());
        assertThrows(IllegalStateException.class,()->f.verify(offer,1,f.target,moved,200,true));
        var stack=new ItemStack(Items.CARROT,29);stack.set(DataComponentTypes.CUSTOM_NAME,Text.literal("other cargo"));
        var different=f.child(f.city,c.uuid(),stack,c.x());assertThrows(IllegalStateException.class,()->f.verify(offer,1,f.target,different,200,true));
        var reincarnated=f.child(f.city,c.uuid(),new ItemStack(Items.CARROT,29),c.x());assertThrows(IllegalStateException.class,()->f.verify(offer,1,f.target,reincarnated,200,true));
    }
    void sourceAndTargetCannotCrossCitiesOrIncarnations(){
        var f=new F();assertThrows(IllegalStateException.class,()->f.offer(List.of(f.child(UUID.randomUUID(),UUID.randomUUID(),new ItemStack(Items.CARROT,5),1))));
        assertThrows(IllegalStateException.class,()->f.offer(List.of(f.first,f.first)));
        var b=FoodEndpointBirth.create(f.journal,f.id,UUID.randomUUID(),4);var t=new TargetGuard(f.resident,f.city,b,f.receipt,f.empty,f.route,"a".repeat(64),0,1,0,1);
        assertThrows(IllegalStateException.class,()->f.verify(f.offer(),1,t,f.first,200,true));
    }
    void navigationIsBoundedAndDoesNotExtendTheReplyWindow(){
        var f=new F();var offer=f.offer();f.verify(offer,1,f.target,f.first,739,true);
        assertThrows(IllegalStateException.class,()->f.verify(offer,1,f.target,f.first,740,true));
        assertThrows(IllegalStateException.class,()->f.verify(offer,1,f.target,f.first,200,false));
    }
    void offerMapsListsAndCompleteImagesAreImmutable(){
        var f=new F();var children=new ArrayList<>(List.of(f.first,f.second));var offer=f.offer(children);children.clear();
        assertEquals(2,offer.children().size());assertThrows(UnsupportedOperationException.class,()->offer.children().clear());
        assertThrows(UnsupportedOperationException.class,()->offer.observation().candidates().clear());
        byte[] copy=offer.children().get(1).image().bytes();Arrays.fill(copy,(byte)0);f.verify(offer,1,f.target,f.first,110,false);
    }

    private static Field field(Class<?> owner,String name)throws Exception{var f=owner.getDeclaredField(name);f.setAccessible(true);return f;}
    private static <T>T allocate(Class<T> type)throws Exception{var u=Class.forName("sun.misc.Unsafe");return type.cast(u.getMethod("allocateInstance",Class.class).invoke(field(u,"theUnsafe").get(null),type));}
    private static final class NativeMovement {
        final VillagerEntity actor;
        final MobNavigation navigation;
        final MoveControl movement;
        final Brain<VillagerEntity> brain;
        final Object adapter;
        final Class<?> adapterType;
        final Path original=new Path(List.of(new PathNode(8,-60,0)),new BlockPos(8,-60,0),true);
        final Path replanned=new Path(List.of(new PathNode(7,-60,1),new PathNode(8,-60,0)),new BlockPos(8,-60,0),true);
        final WalkTarget ownWalk=new WalkTarget(new BlockPos(8,-60,0),0.5F,0);
        NativeMovement()throws Exception{
            // No World/physics: actual controls and actual Brain memories only.
            actor=allocate(VillagerEntity.class);field(Entity.class,"pos").set(actor,new Vec3d(1.25,-60,0.25));actor.setVelocity(new Vec3d(0.1,-0.08,0.2));
            navigation=allocate(MobNavigation.class);movement=new MoveControl(actor);
            field(MobEntity.class,"navigation").set(actor,navigation);field(MobEntity.class,"moveControl").set(actor,movement);
            field(EntityNavigation.class,"entity").set(navigation,actor);
            var n=new NbtCompound();n.put("memories",new NbtCompound());
            brain=Brain.<VillagerEntity>createProfile(List.of(MemoryModuleType.WALK_TARGET,MemoryModuleType.PATH),List.of()).deserialize(new Dynamic<>(NbtOps.INSTANCE,n));
            field(LivingEntity.class,"brain").set(actor,brain);
            var loader=new ClassLoader(CityFoodChildApproachChecks.class.getClassLoader()){
                @Override protected synchronized Class<?> loadClass(String name,boolean resolve)throws ClassNotFoundException{
                    if(!name.equals("dev.zyzy.jev.brain.ChildChoiceNavigation")&&!name.startsWith("dev.zyzy.jev.city.CityFoodChildApproach"))return super.loadClass(name,resolve);
                    var found=findLoadedClass(name);if(found==null)try(var stream=getParent().getResourceAsStream(name.replace('.','/')+".class")){
                        if(stream==null)throw new ClassNotFoundException(name);var b=stream.readAllBytes();found=defineClass(name,b,0,b.length);
                    }catch(java.io.IOException failure){throw new ClassNotFoundException(name,failure);}if(resolve)resolveClass(found);return found;
                }
            };
            adapterType=loader.loadClass("dev.zyzy.jev.city.CityFoodChildApproach");adapter=adapterType.getConstructor(VillagerEntity.class).newInstance(actor);
            field(adapterType,"ownPath").set(adapter,original);field(adapterType,"walk").set(adapter,ownWalk);
            field(adapterType,"stand").set(adapter,new BlockPos(8,-60,0));
            movement.moveTo(8.5,-60,0.5,0.5);actor.setForwardSpeed(0.6F);actor.setSidewaysSpeed(-0.2F);
        }
        void cancel()throws Throwable{try{adapterType.getMethod("cancel",String.class).invoke(adapter,"test-preempted");}catch(InvocationTargetException failure){throw failure.getCause();}}
    }
    void cancelsTheNativeReplannedPathOwnedByTheSameWalkTarget()throws Throwable{
        var f=new NativeMovement();f.brain.remember(MemoryModuleType.WALK_TARGET,f.ownWalk);f.brain.remember(MemoryModuleType.PATH,f.replanned);
        field(EntityNavigation.class,"currentPath").set(f.navigation,f.replanned);assertNotSame(f.original,f.navigation.getCurrentPath());
        var position=f.actor.getPos();var velocity=f.actor.getVelocity();f.cancel();
        assertTrue(f.brain.getOptionalRegisteredMemory(MemoryModuleType.WALK_TARGET).isEmpty());assertTrue(f.brain.getOptionalRegisteredMemory(MemoryModuleType.PATH).isEmpty());
        assertNull(f.navigation.getCurrentPath());assertEquals(0,f.actor.forwardSpeed);assertEquals(0,f.actor.sidewaysSpeed);
        f.movement.tick();assertFalse(f.movement.isMoving());assertSame(position,f.actor.getPos());assertEquals(velocity,f.actor.getVelocity());
    }
    void cancellationLeavesForeignNativeWalkPathAndInputsAlone()throws Throwable{
        var f=new NativeMovement();var foreign=new WalkTarget(new BlockPos(12,-60,4),0.8F,1);f.brain.remember(MemoryModuleType.WALK_TARGET,foreign);f.brain.remember(MemoryModuleType.PATH,f.replanned);
        field(EntityNavigation.class,"currentPath").set(f.navigation,f.replanned);f.cancel();
        assertSame(foreign,f.brain.getOptionalRegisteredMemory(MemoryModuleType.WALK_TARGET).orElseThrow());assertSame(f.replanned,f.brain.getOptionalRegisteredMemory(MemoryModuleType.PATH).orElseThrow());
        assertSame(f.replanned,f.navigation.getCurrentPath());assertTrue(f.movement.isMoving());assertEquals(0.6F,f.actor.forwardSpeed);assertEquals(-0.2F,f.actor.sidewaysSpeed);
    }
}
