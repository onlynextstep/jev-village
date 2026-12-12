package dev.zyzy.jev.city;

import dev.zyzy.jev.ai.VillagerChildPickupObservation;
import dev.zyzy.jev.city.durability.*;
import java.lang.reflect.InvocationTargetException;
import java.util.*;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.BuiltinRegistries;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.text.Text;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CityFoodChildChoiceTest {
    private void run(String method)throws Throwable{
        // Reuse the existing fixed-version loader which isolates all city/MC
        // classes; no gameplay Mixins, live world or native-save proof is implied.
        var runtime=Class.forName("dev.zyzy.jev.city.economy.EmeraldCodecTestRuntime");
        var call=runtime.getDeclaredMethod("run",String.class,String.class);call.setAccessible(true);
        try{call.invoke(null,"dev.zyzy.jev.city.CityFoodChildChoiceChecks",method);}
        catch(InvocationTargetException failure){throw failure.getCause();}
    }
    @Test void canonicalFullGuardsAcceptOnlyTheOriginalSelectedSecondUuid()throws Throwable{run("canonicalFullGuardsAcceptOnlyTheOriginalSelectedSecondUuid");}
    @Test void missingSlotCannotBeReplacedByAnOtherwiseIdenticalChild()throws Throwable{run("missingSlotCannotBeReplacedByAnOtherwiseIdenticalChild");}
    @Test void sourceComponentsIncarnationReceiptAndPhysicalPositionStayExact()throws Throwable{run("sourceComponentsIncarnationReceiptAndPhysicalPositionStayExact");}
    @Test void completeTargetSlotsBirthHeadRouteAndNeedAreRechecked()throws Throwable{run("completeTargetSlotsBirthHeadRouteAndNeedAreRechecked");}
    @Test void ownerJournalSessionAndOpenNeverCrossBootBoundaries()throws Throwable{run("ownerJournalSessionAndOpenNeverCrossBootBoundaries");}
    @Test void queuedOrBackwardTickCannotRefreshAnOldOffer()throws Throwable{run("queuedOrBackwardTickCannotRefreshAnOldOffer");}
    @Test void identicalWireCandidatesStillRequireUniqueSameCityOriginalUuids()throws Throwable{run("identicalWireCandidatesStillRequireUniqueSameCityOriginalUuids");}
    @Test void offerMapsListsAndFullImagesDoNotBorrowMutableInputs()throws Throwable{run("offerMapsListsAndFullImagesDoNotBorrowMutableInputs");}
}

class CityFoodChildChoiceChecks {
    private static RegistryWrapper.WrapperLookup lookup;
    static void initializeRegistries(){SharedConstants.createGameVersion();Bootstrap.initialize();lookup=BuiltinRegistries.createWrapperLookup();}
    private static final class F {
        final UUID journal=UUID.randomUUID(),session=UUID.randomUUID(),city=UUID.randomUUID(),resident=UUID.randomUUID();
        final FoodEndpointSaveWitness.Route route=new FoodEndpointSaveWitness.Route("minecraft:overworld","entities",0,0);
        final FoodInventoryImage empty=FoodInventoryImage.capture(new SimpleInventory(8),lookup);
        final FoodEndpointReceipt.Identity targetId=new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.RESIDENT,city,"minecraft:overworld",resident,UUID.randomUUID(),1,-60,1);
        final FoodEndpointBirth birth=FoodEndpointBirth.create(journal,targetId,UUID.randomUUID(),2);
        final FoodEndpointReceipt targetReceipt=FoodEndpointReceipt.create(journal,targetId,0,UUID.randomUUID(),null,FoodEndpointReceipt.Phase.ANCHOR,FoodEndpointReceipt.ZERO_HASH,empty.digest(),3);
        final CityFoodChildChoice.TargetGuard target=new CityFoodChildChoice.TargetGuard(resident,city,birth,targetReceipt,empty,route,"a".repeat(64),0,1,0,1);
        final CityFoodChildChoice.ChildGuard first=child(city,UUID.randomUUID(),new ItemStack(Items.CARROT,5),0);
        final CityFoodChildChoice.ChildGuard second=child(city,UUID.randomUUID(),new ItemStack(Items.CARROT,5),1);
        CityFoodChildChoice.ChildGuard child(UUID childCity,UUID uuid,ItemStack stack,double x){
            var image=FoodInventoryImage.fromStacks(List.of(stack),lookup);var op=UUID.randomUUID();
            var source=new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.BARREL,childCity,"minecraft:overworld",UUID.randomUUID(),UUID.randomUUID(),2,-60,0);
            var origin=FoodScatterItemOrigin.provisional(journal,op,source,"b".repeat(64),FoodScatterItemOrigin.Role.INVENTORY_SPLIT,1,uuid,UUID.randomUUID(),route,image.digest()).finalized("c".repeat(64),10);
            var receipt=FoodEndpointReceipt.create(journal,origin.itemIdentity((int)Math.floor(x),-60,0),0,op,null,FoodEndpointReceipt.Phase.ANCHOR,FoodEndpointReceipt.ZERO_HASH,image.digest(),10);
            return new CityFoodChildChoice.ChildGuard(uuid,origin,receipt,image,route,x,-59.75,0.25);
        }
        CityFoodChildChoice.Offer offer(List<CityFoodChildChoice.ChildGuard> children){
            var candidates=new ArrayList<VillagerChildPickupObservation.Candidate>();for(int i=0;i<children.size();i++)candidates.add(new VillagerChildPickupObservation.Candidate(i+1,"minecraft:carrot",5,1));
            return CityFoodChildChoice.offerForGuard(new VillagerChildPickupObservation(resident,city,100,20,20,0,1,candidates),journal,session,1,target,children);
        }
        void accept(CityFoodChildChoice.Offer offer,int slot,CityFoodChildChoice.TargetGuard target,CityFoodChildChoice.ChildGuard child){CityFoodChildChoice.requireSelection(offer,slot,target,child,journal,session,1,110);}
    }
    void canonicalFullGuardsAcceptOnlyTheOriginalSelectedSecondUuid(){
        var f=new F();var offer=f.offer(List.of(f.first,f.second));var c=f.second;
        var decoded=new CityFoodChildChoice.ChildGuard(c.uuid(),FoodScatterItemOrigin.decode(c.origin().encode()),FoodEndpointReceipt.fromNbt(c.receipt().toNbt()),FoodInventoryImage.fromBytes(c.image().bytes()),c.route(),c.x(),c.y(),c.z());
        f.accept(offer,2,f.target,decoded);assertEquals(f.second.uuid(),offer.children().get(2).uuid());
        assertThrows(IllegalStateException.class,()->f.accept(offer,2,f.target,f.first));
    }
    void missingSlotCannotBeReplacedByAnOtherwiseIdenticalChild(){
        var f=new F();var offer=f.offer(List.of(f.first));assertThrows(IllegalStateException.class,()->f.accept(offer,2,f.target,f.second));
        assertThrows(IllegalStateException.class,()->f.accept(offer,0,f.target,f.first));
        assertThrows(IllegalStateException.class,()->f.accept(offer,5,f.target,f.first));
    }
    void sourceComponentsIncarnationReceiptAndPhysicalPositionStayExact(){
        var f=new F();var offer=f.offer(List.of(f.first));var c=f.first;
        var moved=new CityFoodChildChoice.ChildGuard(c.uuid(),c.origin(),c.receipt(),c.image(),c.route(),c.x()+0.25,c.y(),c.z());assertThrows(IllegalStateException.class,()->f.accept(offer,1,f.target,moved));
        var marked=new ItemStack(Items.CARROT,5);marked.set(DataComponentTypes.CUSTOM_NAME,Text.literal("different cargo"));
        var changed=f.child(f.city,c.uuid(),marked,c.x());assertThrows(IllegalStateException.class,()->f.accept(offer,1,f.target,changed));
        var reincarnated=f.child(f.city,c.uuid(),new ItemStack(Items.CARROT,5),c.x());assertThrows(IllegalStateException.class,()->f.accept(offer,1,f.target,reincarnated));
        var next=FoodEndpointReceipt.create(f.journal,c.receipt().identity(),1,UUID.randomUUID(),UUID.randomUUID(),FoodEndpointReceipt.Phase.APPLIED,c.receipt().headHash(),c.image().digest(),11);
        var newHead=new CityFoodChildChoice.ChildGuard(c.uuid(),c.origin(),next,c.image(),c.route(),c.x(),c.y(),c.z());assertThrows(IllegalStateException.class,()->f.accept(offer,1,f.target,newHead));
    }
    private CityFoodChildChoice.TargetGuard target(F f,FoodEndpointBirth birth,FoodEndpointReceipt receipt,FoodInventoryImage image,FoodEndpointSaveWitness.Route route,String head,int reserve,long due){
        return new CityFoodChildChoice.TargetGuard(f.resident,f.city,birth,receipt,image,route,head,0,reserve+1,reserve,due);
    }
    void completeTargetSlotsBirthHeadRouteAndNeedAreRechecked(){
        var f=new F();var offer=f.offer(List.of(f.first));var actual=new SimpleInventory(8);var marked=new ItemStack(Items.IRON_INGOT,1);marked.set(DataComponentTypes.CUSTOM_NAME,Text.literal("slot seven asset"));actual.setStack(7,marked);
        var image=FoodInventoryImage.capture(actual,lookup);
        for(var changed:List.of(target(f,f.birth,f.targetReceipt,image,f.route,"a".repeat(64),0,1),
                target(f,FoodEndpointBirth.create(f.journal,f.targetId,UUID.randomUUID(),4),f.targetReceipt,f.empty,f.route,"a".repeat(64),0,1),
                target(f,f.birth,f.targetReceipt,f.empty,new FoodEndpointSaveWitness.Route("minecraft:overworld","entities",1,0),"a".repeat(64),0,1),
                target(f,f.birth,f.targetReceipt,f.empty,f.route,"d".repeat(64),0,1),target(f,f.birth,f.targetReceipt,f.empty,f.route,"a".repeat(64),1,1),target(f,f.birth,f.targetReceipt,f.empty,f.route,"a".repeat(64),0,2)))
            assertThrows(IllegalStateException.class,()->f.accept(offer,1,changed,f.first));
        var receipt=FoodEndpointReceipt.create(f.journal,f.targetId,1,UUID.randomUUID(),UUID.randomUUID(),FoodEndpointReceipt.Phase.APPLIED,f.targetReceipt.headHash(),f.empty.digest(),4);
        assertThrows(IllegalStateException.class,()->f.accept(offer,1,target(f,f.birth,receipt,f.empty,f.route,"a".repeat(64),0,1),f.first));
    }
    void ownerJournalSessionAndOpenNeverCrossBootBoundaries(){
        var f=new F();var offer=f.offer(List.of(f.first));
        assertThrows(IllegalStateException.class,()->CityFoodChildChoice.requireSelection(offer,1,f.target,f.first,UUID.randomUUID(),f.session,1,110));
        assertThrows(IllegalStateException.class,()->CityFoodChildChoice.requireSelection(offer,1,f.target,f.first,f.journal,UUID.randomUUID(),1,110));
        assertThrows(IllegalStateException.class,()->CityFoodChildChoice.requireSelection(offer,1,f.target,f.first,f.journal,f.session,2,110));
    }
    void queuedOrBackwardTickCannotRefreshAnOldOffer(){
        var f=new F();var offer=f.offer(List.of(f.first));CityFoodChildChoice.requireSelection(offer,1,f.target,f.first,f.journal,f.session,1,140);
        for(long tick:new long[]{99,141,1000})assertThrows(IllegalStateException.class,()->CityFoodChildChoice.requireSelection(offer,1,f.target,f.first,f.journal,f.session,1,tick));
    }
    void identicalWireCandidatesStillRequireUniqueSameCityOriginalUuids(){
        var f=new F();var offer=f.offer(List.of(f.first,f.second));assertEquals(offer.observation().candidates().get(0).count(),offer.observation().candidates().get(1).count());
        assertNotEquals(offer.children().get(1).uuid(),offer.children().get(2).uuid());
        assertThrows(IllegalStateException.class,()->f.offer(List.of(f.first,f.first)));
        assertThrows(IllegalStateException.class,()->f.offer(List.of(f.child(UUID.randomUUID(),UUID.randomUUID(),new ItemStack(Items.CARROT,5),0))));
    }
    void offerMapsListsAndFullImagesDoNotBorrowMutableInputs(){
        var f=new F();var mutable=new ArrayList<>(List.of(f.first,f.second));var offer=f.offer(mutable);mutable.clear();
        assertEquals(2,offer.children().size());assertThrows(UnsupportedOperationException.class,()->offer.children().put(1,f.second));
        assertThrows(UnsupportedOperationException.class,()->offer.observation().candidates().clear());
        var bytes=offer.children().get(1).image().bytes();Arrays.fill(bytes,(byte)0);f.accept(offer,1,f.target,f.first);
    }
}
