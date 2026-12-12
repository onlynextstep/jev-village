package dev.zyzy.jev.city.durability;

import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.BuiltinRegistries;
import net.minecraft.registry.RegistryWrapper;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class FoodAnchorInstallPolicyTest {
    private void run(String method)throws Throwable{MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodAnchorInstallPolicyTestChecks",method);}
    @Test void freshNullTagNeedsAuthoritativeOriginalObjectAndInstalledHeadIsIdempotent()throws Throwable{run("freshNullTagNeedsAuthoritativeOriginalObjectAndInstalledHeadIsIdempotent");}
    @Test void baselineCanInstallOnlyExactPredecessorOrRecognizeExactInstalledHead()throws Throwable{run("baselineCanInstallOnlyExactPredecessorOrRecognizeExactInstalledHead");}
    @Test void wrongPredecessorParentIdentityIncarnationAndJournalAreRejected()throws Throwable{run("wrongPredecessorParentIdentityIncarnationAndJournalAreRejected");}
    @Test void wrongRouteStorageDimensionAndBarrelPositionCannotInstallEvenOnOriginalObject()throws Throwable{run("wrongRouteStorageDimensionAndBarrelPositionCannotInstallEvenOnOriginalObject");}
    @Test void equalCarrotTotalsDoNotHideDifferentComponentsOrSlotLayout()throws Throwable{run("equalCarrotTotalsDoNotHideDifferentComponentsOrSlotLayout");}
    @Test void historicalPredecessorImageCannotReplaceFreshBaselineAndEntityInitialPositionIsNotFrozen()throws Throwable{run("historicalPredecessorImageCannotReplaceFreshBaselineAndEntityInitialPositionIsNotFrozen");}
    @Test void bornFreshAnchorCanInstallOnReloadOnlyWithExactExplicitBirth()throws Throwable{run("bornFreshAnchorCanInstallOnReloadOnlyWithExactExplicitBirth");}
    @Test void bornBaselineRequiresExactBirthAndFreshPreimageAndLegacyCannotBorrowBirth()throws Throwable{run("bornBaselineRequiresExactBirthAndFreshPreimageAndLegacyCannotBorrowBirth");}
}

class FoodAnchorInstallPolicyTestChecks {
    private static RegistryWrapper.WrapperLookup lookup;
    static void initializeRegistries(){SharedConstants.createGameVersion();Bootstrap.initialize();lookup=BuiltinRegistries.createWrapperLookup();}
    private final UUID journal=UUID.randomUUID(),city=UUID.randomUUID();
    private FoodInventoryImage image(int size,int slot,int count,String component) {
        var stacks=new ArrayList<ItemStack>(Collections.nCopies(size,ItemStack.EMPTY));
        var stack=new ItemStack(Items.CARROT,count);var data=new NbtCompound();data.putString("origin",component);
        stack.set(DataComponentTypes.CUSTOM_DATA,NbtComponent.of(data));stacks.set(slot,stack);
        return FoodInventoryImage.fromStacks(stacks,lookup);
    }
    private FoodEndpointReceipt fresh(FoodEndpointReceipt.Kind kind,FoodInventoryImage image) {
        return FoodEndpointReceipt.create(journal,new FoodEndpointReceipt.Identity(kind,city,"minecraft:overworld",UUID.randomUUID(),UUID.randomUUID(),-3,181,33),
                0,UUID.randomUUID(),null,FoodEndpointReceipt.Phase.ANCHOR,FoodEndpointReceipt.ZERO_HASH,image.digest(),2);
    }
    private FoodEndpointReceipt baseline(FoodEndpointReceipt before,FoodInventoryImage image) {
        UUID op=UUID.randomUUID();return FoodEndpointReceipt.create(journal,before.identity(),before.revision()+1,op,op,
                FoodEndpointReceipt.Phase.BASELINE,before.headHash(),image.digest(),before.requiredWalSequence()+1);
    }
    private FoodEndpointSaveWitness.Route route(FoodEndpointReceipt receipt) {
        var id=receipt.identity();return new FoodEndpointSaveWitness.Route(id.dimension(),id.kind()==FoodEndpointReceipt.Kind.BARREL?"chunk":"entities",id.x()>>4,id.z()>>4);
    }
    private FoodAnchorInstallPolicy.Result check(FoodEndpointAnchorRecord plan,FoodEndpointReceipt before,FoodEndpointReceipt actual,
                                                 FoodInventoryImage image,boolean original) {
        return FoodAnchorInstallPolicy.evaluate(plan,before,actual,image,original,route(plan.receipt()),route(plan.receipt()));
    }
    void freshNullTagNeedsAuthoritativeOriginalObjectAndInstalledHeadIsIdempotent() {
        var image=image(27,5,7,"source");var receipt=fresh(FoodEndpointReceipt.Kind.BARREL,image);var plan=new FoodEndpointAnchorRecord(receipt,image);
        assertEquals(FoodAnchorInstallPolicy.Result.READY,check(plan,null,null,image,true));
        assertEquals(FoodAnchorInstallPolicy.Result.WAIT_IDENTITY,check(plan,null,null,image,false));
        assertEquals(FoodAnchorInstallPolicy.Result.ALREADY_INSTALLED,check(plan,null,receipt,image,false));
        assertEquals(FoodAnchorInstallPolicy.Result.CONFLICT,check(plan,null,fresh(FoodEndpointReceipt.Kind.BARREL,image),image,true));
        assertEquals(FoodAnchorInstallPolicy.Result.CONFLICT,check(plan,receipt,receipt,image,true));
    }
    void baselineCanInstallOnlyExactPredecessorOrRecognizeExactInstalledHead() {
        var oldImage=image(8,3,4,"resident");var currentImage=image(8,3,2,"resident");
        var before=fresh(FoodEndpointReceipt.Kind.RESIDENT,oldImage);var next=baseline(before,currentImage);var plan=new FoodEndpointAnchorRecord(next,currentImage);
        assertEquals(FoodAnchorInstallPolicy.Result.READY,check(plan,before,before,currentImage,false));
        assertEquals(FoodAnchorInstallPolicy.Result.ALREADY_INSTALLED,check(plan,before,next,currentImage,false));
        assertEquals(FoodAnchorInstallPolicy.Result.CONFLICT,check(plan,before,null,currentImage,true));
        assertEquals(FoodAnchorInstallPolicy.Result.CONFLICT,check(plan,null,next,currentImage,true));
    }
    void wrongPredecessorParentIdentityIncarnationAndJournalAreRejected() {
        var image=image(27,5,7,"source");var before=fresh(FoodEndpointReceipt.Kind.BARREL,image);var next=baseline(before,image);var plan=new FoodEndpointAnchorRecord(next,image);
        assertEquals(FoodAnchorInstallPolicy.Result.CONFLICT,check(plan,fresh(FoodEndpointReceipt.Kind.BARREL,image),before,image,false));
        var wrongParent=FoodEndpointReceipt.create(journal,next.identity(),next.revision(),next.operationId(),next.transactionId(),
                FoodEndpointReceipt.Phase.BASELINE,"f".repeat(64),image.digest(),next.requiredWalSequence());
        assertEquals(FoodAnchorInstallPolicy.Result.CONFLICT,check(new FoodEndpointAnchorRecord(wrongParent,image),before,before,image,true));
        var id=next.identity();var differentIncarnation=new FoodEndpointReceipt.Identity(id.kind(),id.cityId(),id.dimension(),id.endpointId(),UUID.randomUUID(),id.x(),id.y(),id.z());
        var wrongIdentity=FoodEndpointReceipt.create(journal,differentIncarnation,next.revision(),next.operationId(),next.transactionId(),
                FoodEndpointReceipt.Phase.BASELINE,before.headHash(),image.digest(),next.requiredWalSequence());
        assertEquals(FoodAnchorInstallPolicy.Result.CONFLICT,check(new FoodEndpointAnchorRecord(wrongIdentity,image),before,before,image,true));
        var foreign=FoodEndpointReceipt.create(UUID.randomUUID(),next.identity(),next.revision(),next.operationId(),next.transactionId(),
                FoodEndpointReceipt.Phase.BASELINE,before.headHash(),image.digest(),next.requiredWalSequence());
        assertEquals(FoodAnchorInstallPolicy.Result.CONFLICT,check(new FoodEndpointAnchorRecord(foreign,image),before,before,image,true));
    }
    void wrongRouteStorageDimensionAndBarrelPositionCannotInstallEvenOnOriginalObject() {
        var image=image(27,5,7,"source");var receipt=fresh(FoodEndpointReceipt.Kind.BARREL,image);var plan=new FoodEndpointAnchorRecord(receipt,image);var expected=route(receipt);
        var wrongChunk=new FoodEndpointSaveWitness.Route("minecraft:overworld","chunk",0,2);
        assertEquals(FoodAnchorInstallPolicy.Result.CONFLICT,FoodAnchorInstallPolicy.evaluate(plan,null,null,image,true,expected,wrongChunk));
        assertEquals(FoodAnchorInstallPolicy.Result.CONFLICT,FoodAnchorInstallPolicy.evaluate(plan,null,null,image,true,wrongChunk,wrongChunk));
        for(var wrong:new FoodEndpointSaveWitness.Route[]{new FoodEndpointSaveWitness.Route("minecraft:overworld","entities",-1,2),
                new FoodEndpointSaveWitness.Route("minecraft:the_nether","chunk",-1,2)})
            assertEquals(FoodAnchorInstallPolicy.Result.CONFLICT,FoodAnchorInstallPolicy.evaluate(plan,null,null,image,true,wrong,wrong));
    }
    void equalCarrotTotalsDoNotHideDifferentComponentsOrSlotLayout() {
        var image=image(27,5,7,"source");var receipt=fresh(FoodEndpointReceipt.Kind.BARREL,image);var plan=new FoodEndpointAnchorRecord(receipt,image);
        assertEquals(FoodAnchorInstallPolicy.Result.CONFLICT,check(plan,null,null,image(27,5,7,"foreign"),true));
        assertEquals(FoodAnchorInstallPolicy.Result.CONFLICT,check(plan,null,receipt,image(27,6,7,"source"),false));
        assertEquals(FoodAnchorInstallPolicy.Result.CONFLICT,check(plan,null,null,image(27,5,6,"source"),true));
    }
    void historicalPredecessorImageCannotReplaceFreshBaselineAndEntityInitialPositionIsNotFrozen() {
        var oldImage=image(8,3,4,"resident");var freshImage=image(8,3,1,"resident");
        var before=fresh(FoodEndpointReceipt.Kind.RESIDENT,oldImage);var next=baseline(before,freshImage);var plan=new FoodEndpointAnchorRecord(next,freshImage);
        assertEquals(FoodAnchorInstallPolicy.Result.CONFLICT,check(plan,before,before,oldImage,false));
        var currentRoute=new FoodEndpointSaveWitness.Route("minecraft:overworld","entities",4,7);
        assertEquals(FoodAnchorInstallPolicy.Result.READY,FoodAnchorInstallPolicy.evaluate(plan,before,before,freshImage,false,currentRoute,currentRoute));
        assertEquals(FoodAnchorInstallPolicy.Result.CONFLICT,FoodAnchorInstallPolicy.evaluate(plan,before,before,freshImage,false,currentRoute,route(before)));
    }
    void bornFreshAnchorCanInstallOnReloadOnlyWithExactExplicitBirth(){
        var image=image(27,5,7,"source");var receipt=fresh(FoodEndpointReceipt.Kind.BARREL,image);
        var birth=FoodEndpointBirth.create(journal,receipt.identity(),UUID.randomUUID(),1);var plan=new FoodEndpointAnchorRecord(receipt,image,birth);var route=route(receipt);
        assertEquals(FoodAnchorInstallPolicy.Result.READY,FoodAnchorInstallPolicy.evaluate(plan,null,null,image,false,route,route,birth,birth));
        assertEquals(FoodAnchorInstallPolicy.Result.ALREADY_INSTALLED,FoodAnchorInstallPolicy.evaluate(plan,null,receipt,image,false,route,route,birth,birth));
        assertEquals(FoodAnchorInstallPolicy.Result.WAIT_IDENTITY,FoodAnchorInstallPolicy.evaluate(plan,null,null,image,true,route,route,birth,null));
        assertEquals(FoodAnchorInstallPolicy.Result.WAIT_IDENTITY,check(plan,null,null,image,true));
        assertEquals(FoodAnchorInstallPolicy.Result.CONFLICT,FoodAnchorInstallPolicy.evaluate(plan,null,null,image,false,route,route,null,birth));
        var wrong=FoodEndpointBirth.create(journal,receipt.identity(),UUID.randomUUID(),1);
        assertEquals(FoodAnchorInstallPolicy.Result.CONFLICT,FoodAnchorInstallPolicy.evaluate(plan,null,null,image,true,route,route,birth,wrong));
        assertEquals(FoodAnchorInstallPolicy.Result.CONFLICT,FoodAnchorInstallPolicy.evaluate(plan,null,null,image(27,6,7,"source"),false,route,route,birth,birth));
        var shifted=new FoodEndpointSaveWitness.Route("minecraft:overworld","chunk",0,2);
        assertEquals(FoodAnchorInstallPolicy.Result.CONFLICT,FoodAnchorInstallPolicy.evaluate(plan,null,null,image,false,route,shifted,birth,birth));
    }
    void bornBaselineRequiresExactBirthAndFreshPreimageAndLegacyCannotBorrowBirth(){
        var oldImage=image(8,3,4,"resident");var freshImage=image(8,3,1,"resident");var before=fresh(FoodEndpointReceipt.Kind.RESIDENT,oldImage);
        var next=baseline(before,freshImage);var birth=FoodEndpointBirth.create(journal,before.identity(),UUID.randomUUID(),1);
        var plan=new FoodEndpointAnchorRecord(next,freshImage,birth);var route=route(next);
        assertEquals(FoodAnchorInstallPolicy.Result.READY,FoodAnchorInstallPolicy.evaluate(plan,before,before,freshImage,false,route,route,birth,birth));
        assertEquals(FoodAnchorInstallPolicy.Result.ALREADY_INSTALLED,FoodAnchorInstallPolicy.evaluate(plan,before,next,freshImage,false,route,route,birth,birth));
        assertEquals(FoodAnchorInstallPolicy.Result.WAIT_IDENTITY,FoodAnchorInstallPolicy.evaluate(plan,before,before,freshImage,false,route,route,birth,null));
        assertEquals(FoodAnchorInstallPolicy.Result.CONFLICT,FoodAnchorInstallPolicy.evaluate(plan,before,before,oldImage,false,route,route,birth,birth));
        assertEquals(FoodAnchorInstallPolicy.Result.CONFLICT,FoodAnchorInstallPolicy.evaluate(plan,before,null,freshImage,false,route,route,birth,birth));
        var legacy=new FoodEndpointAnchorRecord(next,freshImage);
        assertEquals(FoodAnchorInstallPolicy.Result.CONFLICT,FoodAnchorInstallPolicy.evaluate(legacy,before,before,freshImage,false,route,route,birth,birth));
        assertEquals(FoodAnchorInstallPolicy.Result.CONFLICT,FoodAnchorInstallPolicy.evaluate(legacy,before,before,freshImage,false,route,route,null,birth));
        assertEquals(FoodAnchorInstallPolicy.Result.READY,check(legacy,before,before,freshImage,false));
    }
}
