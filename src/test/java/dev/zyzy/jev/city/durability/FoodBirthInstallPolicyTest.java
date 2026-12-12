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

class FoodBirthInstallPolicyTest {
    private void run(String method)throws Throwable{MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodBirthInstallPolicyTestChecks",method);}
    @Test void originalObjectCanInstallButUnidentifiedReloadCannotClaimBirth()throws Throwable{run("originalObjectCanInstallButUnidentifiedReloadCannotClaimBirth");}
    @Test void exactInstalledBirthIsIdempotentButFinancialReceiptAndForeignIdentityConflict()throws Throwable{run("exactInstalledBirthIsIdempotentButFinancialReceiptAndForeignIdentityConflict");}
    @Test void routeAndComponentsAndFullSlotLayoutMustRemainExact()throws Throwable{run("routeAndComponentsAndFullSlotLayoutMustRemainExact");}
    @Test void residentMayUseFrozenCurrentEntityRouteWhileBarrelCannotMoveAssets()throws Throwable{run("residentMayUseFrozenCurrentEntityRouteWhileBarrelCannotMoveAssets");}
}
class FoodBirthInstallPolicyTestChecks {
    private static RegistryWrapper.WrapperLookup lookup;
    static void initializeRegistries(){SharedConstants.createGameVersion();Bootstrap.initialize();lookup=BuiltinRegistries.createWrapperLookup();}
    private final UUID journal=UUID.randomUUID(),city=UUID.randomUUID();
    private FoodInventoryImage image(int size,int slot,String origin){
        var stacks=new ArrayList<ItemStack>(Collections.nCopies(size,ItemStack.EMPTY));var carrot=new ItemStack(Items.CARROT,4);
        var component=new NbtCompound();component.putString("origin",origin);carrot.set(DataComponentTypes.CUSTOM_DATA,NbtComponent.of(component));stacks.set(slot,carrot);
        return FoodInventoryImage.fromStacks(stacks,lookup);
    }
    private FoodEndpointBirthRecord plan(FoodEndpointReceipt.Kind kind){var i=new FoodEndpointReceipt.Identity(kind,city,"minecraft:overworld",UUID.randomUUID(),UUID.randomUUID(),-3,181,33);
        return new FoodEndpointBirthRecord(FoodEndpointBirth.create(journal,i,UUID.randomUUID(),2),image(kind==FoodEndpointReceipt.Kind.BARREL?27:8,5,"real"));}
    private FoodEndpointSaveWitness.Route route(FoodEndpointBirthRecord p){var i=p.birth().identity();return new FoodEndpointSaveWitness.Route(i.dimension(),i.kind()==FoodEndpointReceipt.Kind.BARREL?"chunk":"entities",i.x()>>4,i.z()>>4);}
    private FoodBirthInstallPolicy.Result check(FoodEndpointBirthRecord p,FoodEndpointBirth actual,FoodEndpointReceipt receipt,FoodInventoryImage image,boolean original){
        return FoodBirthInstallPolicy.evaluate(p,actual,receipt,image,original,route(p),route(p));}
    void originalObjectCanInstallButUnidentifiedReloadCannotClaimBirth(){
        var p=plan(FoodEndpointReceipt.Kind.BARREL);
        assertEquals(FoodBirthInstallPolicy.Result.READY,check(p,null,null,p.image(),true));
        assertEquals(FoodBirthInstallPolicy.Result.WAIT_IDENTITY,check(p,null,null,p.image(),false));
        assertEquals(FoodBirthInstallPolicy.Result.CONFLICT,check(p,null,null,image(27,6,"real"),false));
        assertEquals(FoodBirthInstallPolicy.Result.CONFLICT,FoodBirthInstallPolicy.evaluate(null,null,null,p.image(),true,route(p),route(p)));
    }
    void exactInstalledBirthIsIdempotentButFinancialReceiptAndForeignIdentityConflict(){
        var p=plan(FoodEndpointReceipt.Kind.BARREL);
        assertEquals(FoodBirthInstallPolicy.Result.ALREADY_INSTALLED,check(p,p.birth(),null,p.image(),false));
        var otherOperation=FoodEndpointBirth.create(journal,p.birth().identity(),UUID.randomUUID(),2);
        assertEquals(FoodBirthInstallPolicy.Result.CONFLICT,check(p,otherOperation,null,p.image(),true));
        var id=p.birth().identity();var replacement=new FoodEndpointReceipt.Identity(id.kind(),id.cityId(),id.dimension(),id.endpointId(),UUID.randomUUID(),id.x(),id.y(),id.z());
        assertEquals(FoodBirthInstallPolicy.Result.CONFLICT,check(p,FoodEndpointBirth.create(journal,replacement,UUID.randomUUID(),2),null,p.image(),true));
        var receipt=FoodEndpointReceipt.create(journal,id,0,UUID.randomUUID(),null,FoodEndpointReceipt.Phase.ANCHOR,FoodEndpointReceipt.ZERO_HASH,p.image().digest(),3);
        assertEquals(FoodBirthInstallPolicy.Result.CONFLICT,check(p,p.birth(),receipt,p.image(),false));
        assertEquals(FoodBirthInstallPolicy.Result.CONFLICT,check(p,null,receipt,p.image(),true));
    }
    void routeAndComponentsAndFullSlotLayoutMustRemainExact(){
        var p=plan(FoodEndpointReceipt.Kind.BARREL);var expected=route(p);
        for(var wrong:List.of(new FoodEndpointSaveWitness.Route("minecraft:overworld","chunk",0,2),
                new FoodEndpointSaveWitness.Route("minecraft:overworld","entities",-1,2),new FoodEndpointSaveWitness.Route("minecraft:the_nether","chunk",-1,2))){
            assertEquals(FoodBirthInstallPolicy.Result.CONFLICT,FoodBirthInstallPolicy.evaluate(p,null,null,p.image(),true,expected,wrong));
            assertEquals(FoodBirthInstallPolicy.Result.CONFLICT,FoodBirthInstallPolicy.evaluate(p,null,null,p.image(),true,wrong,wrong));
        }
        assertEquals(FoodBirthInstallPolicy.Result.CONFLICT,check(p,p.birth(),null,image(27,5,"foreign"),false));
        assertEquals(FoodBirthInstallPolicy.Result.CONFLICT,check(p,p.birth(),null,image(27,6,"real"),false));
    }
    void residentMayUseFrozenCurrentEntityRouteWhileBarrelCannotMoveAssets(){
        var p=plan(FoodEndpointReceipt.Kind.RESIDENT);var moved=new FoodEndpointSaveWitness.Route("minecraft:overworld","entities",9,7);
        assertEquals(FoodBirthInstallPolicy.Result.READY,FoodBirthInstallPolicy.evaluate(p,null,null,p.image(),true,moved,moved));
        assertEquals(FoodBirthInstallPolicy.Result.ALREADY_INSTALLED,FoodBirthInstallPolicy.evaluate(p,p.birth(),null,p.image(),false,moved,moved));
        assertEquals(FoodBirthInstallPolicy.Result.CONFLICT,FoodBirthInstallPolicy.evaluate(p,p.birth(),null,p.image(),false,route(p),moved));
        var barrel=plan(FoodEndpointReceipt.Kind.BARREL);var changed=new FoodEndpointSaveWitness.Route("minecraft:overworld","chunk",9,7);
        assertEquals(FoodBirthInstallPolicy.Result.CONFLICT,FoodBirthInstallPolicy.evaluate(barrel,null,null,barrel.image(),true,changed,changed));
    }
}
