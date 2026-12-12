package dev.zyzy.jev.city.durability;

import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.*;
import net.minecraft.registry.*;
import org.junit.jupiter.api.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static dev.zyzy.jev.city.durability.FoodTerminalRecord.*;

class FoodTerminalRecordTest {
    @Test void actualFullDropCanContainOrdinaryCarrotsButLotShareIsOnlyTwoAndEncodingOwnsBytes() throws Throwable { MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodTerminalRecordTestChecks", "actualFullDropCanContainOrdinaryCarrotsButLotShareIsOnlyTwoAndEncodingOwnsBytes"); }
    @Test void equalQuantityWithoutOriginalActualSplitUuidOrCorrectSourceSlotCannotAuthorizeScatter() throws Throwable { MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodTerminalRecordTestChecks", "equalQuantityWithoutOriginalActualSplitUuidOrCorrectSourceSlotCannotAuthorizeScatter"); }
    @Test void destructionPreservesOriginalChildFullImageAndShareAndDoesNotRefundOrEraseManifest() throws Throwable { MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodTerminalRecordTestChecks", "destructionPreservesOriginalChildFullImageAndShareAndDoesNotRefundOrEraseManifest"); }
    @Test void cancellationUsesExactParentBeforeImageAndCannotAddTwoToAnArbitraryChangedSource() throws Throwable { MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodTerminalRecordTestChecks", "cancellationUsesExactParentBeforeImageAndCannotAddTwoToAnArbitraryChangedSource"); }
    @Test void deliveredDeathNeedsActualTargetAfterImageAndCannotReturnToUndelivered() throws Throwable { MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodTerminalRecordTestChecks", "deliveredDeathNeedsActualTargetAfterImageAndCannotReturnToUndelivered"); }
    @Test void sourceOnlyDebitCancellationRequiresExactCompensationAndCannotBindAnotherBarrelUuid() throws Throwable { MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodTerminalRecordTestChecks", "sourceOnlyDebitCancellationRequiresExactCompensationAndCannotBindAnotherBarrelUuid"); }
}

class FoodTerminalRecordTestChecks {
    private static RegistryWrapper.WrapperLookup lookup;
    static void initializeRegistries(){SharedConstants.createGameVersion();Bootstrap.initialize();lookup=BuiltinRegistries.createWrapperLookup();}
    private final UUID journal=UUID.randomUUID(),city=UUID.randomUUID(),tx=UUID.randomUUID();
    private FoodInventoryImage stack(int quantity){return FoodInventoryImage.fromStacks(List.of(new ItemStack(Items.CARROT,quantity)),lookup);}
    private FoodEndpointReceipt anchor(FoodEndpointReceipt.Kind kind,UUID endpoint,FoodInventoryImage image){
        return FoodEndpointReceipt.create(journal,new FoodEndpointReceipt.Identity(kind,city,"minecraft:overworld",endpoint,UUID.randomUUID(),0,80,0),
                0,UUID.randomUUID(),null,FoodEndpointReceipt.Phase.ANCHOR,FoodEndpointReceipt.ZERO_HASH,image.digest(),1);
    }
    private FoodEndpointReceipt next(FoodEndpointReceipt before,FoodEndpointReceipt.Phase phase,FoodInventoryImage image){
        return FoodEndpointReceipt.create(journal,before.identity(),before.revision()+1,UUID.randomUUID(),tx,phase,before.headHash(),image.digest(),before.requiredWalSequence()+1);
    }
    private Route route(String storage){return new Route(UUID.randomUUID(),storage,"minecraft:overworld",0,0,1,20,"a".repeat(64));}
    private FoodPickupRecord parent(){
        var source=new SimpleInventory(27);source.setStack(0,new ItemStack(Items.CARROT,5));var target=new SimpleInventory(8);
        return FoodPickupRecord.plan(journal,tx,UUID.randomUUID(),anchor(FoodEndpointReceipt.Kind.BARREL,UUID.randomUUID(),FoodInventoryImage.capture(source,lookup)),
                anchor(FoodEndpointReceipt.Kind.RESIDENT,UUID.randomUUID(),FoodInventoryImage.capture(target,lookup)),source,target,2,"jev",7,lookup).orElseThrow();
    }
    private Endpoint sourceScatter(FoodPickupRecord p){return new Endpoint(p.sourceBefore(),next(p.sourceBefore(),FoodEndpointReceipt.Phase.SCATTERED,p.sourceBeforeImage()),
            p.sourceBeforeImage(),null,Presence.ABSENT,route("chunk"));}
    private Endpoint targetCancelled(FoodPickupRecord p){return new Endpoint(p.targetBefore(),next(p.targetBefore(),FoodEndpointReceipt.Phase.CANCELLED,p.targetBeforeImage()),
            p.targetBeforeImage(),p.targetBeforeImage(),Presence.PRESENT,route("entities"));}
    private Drop drop(UUID id,int actual,int share){var image=stack(actual);return new Drop(next(anchor(FoodEndpointReceipt.Kind.ITEM,id,image),FoodEndpointReceipt.Phase.APPLIED,image),
            image,share,Presence.PRESENT,route("entities"));}
    private FoodTerminalRecord scatter(FoodPickupRecord p,Drop d){return FoodTerminalRecord.create(p,null,UUID.randomUUID(),1,Kind.SOURCE_SCATTER,false,
            sourceScatter(p),targetCancelled(p),List.of(d),List.of(new Split(0,5,0,d.receipt().identity().endpointId(),d.actualStack())),lookup);}

    void actualFullDropCanContainOrdinaryCarrotsButLotShareIsOnlyTwoAndEncodingOwnsBytes(){
        var p=parent();var d=drop(UUID.randomUUID(),5,2);var record=scatter(p,d);
        assertEquals(2,record.drops().get(d.receipt().identity().endpointId()).lotQuantity());
        assertEquals(5,record.drops().get(d.receipt().identity().endpointId()).actualStack().decodeStacks(lookup).getFirst().getCount());
        var bytes=record.encode();bytes[0]=0;assertNotEquals(0,record.encode()[0]);
        assertThrows(UnsupportedOperationException.class,()->record.drops().clear());
    }
    void equalQuantityWithoutOriginalActualSplitUuidOrCorrectSourceSlotCannotAuthorizeScatter(){
        var p=parent();var d=drop(UUID.randomUUID(),5,2);
        for(var split:List.of(new Split(0,5,0,UUID.randomUUID(),stack(5)),
                new Split(1,5,0,d.receipt().identity().endpointId(),stack(5)),
                new Split(0,5,1,d.receipt().identity().endpointId(),stack(4))))
            assertThrows(IllegalArgumentException.class,()->FoodTerminalRecord.create(p,null,UUID.randomUUID(),1,Kind.SOURCE_SCATTER,false,
                    sourceScatter(p),targetCancelled(p),List.of(d),List.of(split),lookup));
    }
    void destructionPreservesOriginalChildFullImageAndShareAndDoesNotRefundOrEraseManifest(){
        var p=parent();var d=drop(UUID.randomUUID(),5,2);var old=scatter(p,d);
        var gone=new Drop(next(d.receipt(),FoodEndpointReceipt.Phase.DESTROYED,d.actualStack()),d.actualStack(),2,Presence.ABSENT,route("entities"));
        var source=new Endpoint(old.source().after(),old.source().after(),old.source().beforeImage(),null,Presence.ABSENT,route("chunk"));
        // A previously absent side may retain its same negative historical head.
        var target=new Endpoint(old.target().after(),old.target().after(),old.target().afterImage(),old.target().afterImage(),Presence.PRESENT,route("entities"));
        var destroyed=FoodTerminalRecord.create(p,old,UUID.randomUUID(),2,Kind.ITEM_DESTROYED,false,source,target,List.of(gone),List.of(),lookup);
        assertEquals(1,destroyed.drops().size());assertEquals(Presence.ABSENT,destroyed.drops().get(d.receipt().identity().endpointId()).presence());
        assertThrows(IllegalArgumentException.class,()->FoodTerminalRecord.create(p,old,UUID.randomUUID(),2,Kind.ITEM_DESTROYED,false,source,target,List.of(),List.of(),lookup));
    }
    void cancellationUsesExactParentBeforeImageAndCannotAddTwoToAnArbitraryChangedSource(){
        var p=parent();var after=next(p.sourceBefore(),FoodEndpointReceipt.Phase.CANCELLED,p.sourceBeforeImage());
        var valid=new Endpoint(p.sourceBefore(),after,p.sourceBeforeImage(),p.sourceBeforeImage(),Presence.PRESENT,route("chunk"));
        assertEquals(Kind.CANCEL_UNDELIVERED,FoodTerminalRecord.create(p,null,UUID.randomUUID(),1,Kind.CANCEL_UNDELIVERED,false,valid,
                targetCancelled(p),List.of(),List.of(),lookup).kind());
        var changed=new SimpleInventory(27);changed.setStack(1,new ItemStack(Items.CARROT,5));
        var wrong=new Endpoint(p.sourceBefore(),after,p.sourceBeforeImage(),FoodInventoryImage.capture(changed,lookup),Presence.PRESENT,route("chunk"));
        assertThrows(IllegalArgumentException.class,()->FoodTerminalRecord.create(p,null,UUID.randomUUID(),1,Kind.CANCEL_UNDELIVERED,false,wrong,
                targetCancelled(p),List.of(),List.of(),lookup));
    }
    void deliveredDeathNeedsActualTargetAfterImageAndCannotReturnToUndelivered(){
        var p=parent();var s=next(p.sourceBefore(),FoodEndpointReceipt.Phase.APPLIED,p.sourceAfterImage());
        var t=next(p.targetBefore(),FoodEndpointReceipt.Phase.APPLIED,p.targetAfterImage());
        var source=new Endpoint(s,s,p.sourceAfterImage(),p.sourceAfterImage(),Presence.PRESENT,route("chunk"));
        var target=new Endpoint(t,next(t,FoodEndpointReceipt.Phase.DESTROYED,p.targetAfterImage()),p.targetAfterImage(),null,Presence.ABSENT,route("entities"));
        var dead=FoodTerminalRecord.create(p,null,UUID.randomUUID(),1,Kind.DESTROY_DELIVERED,true,source,target,List.of(),List.of(),lookup);
        assertTrue(dead.delivered());
        assertThrows(IllegalArgumentException.class,()->FoodTerminalRecord.create(p,dead,UUID.randomUUID(),2,Kind.CANCEL_UNDELIVERED,false,source,target,List.of(),List.of(),lookup));
    }
    void sourceOnlyDebitCancellationRequiresExactCompensationAndCannotBindAnotherBarrelUuid(){
        var p=parent();var applied=next(p.sourceBefore(),FoodEndpointReceipt.Phase.APPLIED,p.sourceAfterImage());
        var compensated=new Endpoint(applied,next(applied,FoodEndpointReceipt.Phase.CANCELLED,p.sourceBeforeImage()),
                p.sourceAfterImage(),p.sourceBeforeImage(),Presence.PRESENT,route("chunk"));
        assertEquals(Kind.CANCEL_UNDELIVERED,FoodTerminalRecord.create(p,null,UUID.randomUUID(),1,Kind.CANCEL_UNDELIVERED,false,
                compensated,targetCancelled(p),List.of(),List.of(),lookup).kind());
        var unchangedDebit=new Endpoint(applied,applied,p.sourceAfterImage(),p.sourceAfterImage(),Presence.PRESENT,route("chunk"));
        assertThrows(IllegalArgumentException.class,()->FoodTerminalRecord.create(p,null,UUID.randomUUID(),1,Kind.CANCEL_UNDELIVERED,false,
                unchangedDebit,targetCancelled(p),List.of(),List.of(),lookup));
        var foreign=anchor(FoodEndpointReceipt.Kind.BARREL,UUID.randomUUID(),p.sourceBeforeImage());
        var wrong=new Endpoint(foreign,next(foreign,FoodEndpointReceipt.Phase.SCATTERED,p.sourceBeforeImage()),p.sourceBeforeImage(),null,Presence.ABSENT,route("chunk"));
        assertThrows(IllegalArgumentException.class,()->FoodTerminalRecord.create(p,null,UUID.randomUUID(),1,Kind.SOURCE_DESTROYED,false,
                wrong,targetCancelled(p),List.of(),List.of(),lookup));
    }
}
