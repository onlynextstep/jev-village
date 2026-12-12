package dev.zyzy.jev.city.durability;

import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.BuiltinRegistries;
import net.minecraft.registry.RegistryWrapper;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class FoodEndpointBirthTest {
    private void run(String name)throws Throwable{MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodEndpointBirthTestChecks",name);}
    @Test void exactIdentityHashAndNbtTypesAreStrict()throws Throwable{run("exactIdentityHashAndNbtTypesAreStrict");}
    @Test void fullComponentAndSlotBirthRecordOwnsBytes()throws Throwable{run("fullComponentAndSlotBirthRecordOwnsBytes");}
    @Test void anchorSchemaOneStaysLegacyAndSchemaTwoBindsBirth()throws Throwable{run("anchorSchemaOneStaysLegacyAndSchemaTwoBindsBirth");}
}
class FoodEndpointBirthTestChecks {
    private static RegistryWrapper.WrapperLookup lookup;
    static void initializeRegistries(){SharedConstants.createGameVersion();Bootstrap.initialize();lookup=BuiltinRegistries.createWrapperLookup();}
    private final UUID journal=UUID.randomUUID();
    private FoodEndpointReceipt.Identity identity(){return new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.RESIDENT,UUID.randomUUID(),"minecraft:overworld",UUID.randomUUID(),UUID.randomUUID(),7,181,11);}
    void exactIdentityHashAndNbtTypesAreStrict(){
        var birth=FoodEndpointBirth.create(journal,identity(),UUID.randomUUID(),2);
        assertEquals(birth,FoodEndpointBirth.fromNbt(birth.toNbt()));
        var changed=birth.toNbt();changed.getCompound("identity").putInt("x",8);
        assertThrows(IllegalArgumentException.class,()->FoodEndpointBirth.fromNbt(changed));
        var type=birth.toNbt();type.putInt("requiredWalSequence",2);
        assertThrows(IllegalArgumentException.class,()->FoodEndpointBirth.fromNbt(type));
        var extra=birth.toNbt();extra.putString("unknown","rejected");assertThrows(IllegalArgumentException.class,()->FoodEndpointBirth.fromNbt(extra));
        var missing=birth.toNbt();missing.remove("operation");assertThrows(IllegalArgumentException.class,()->FoodEndpointBirth.fromNbt(missing));
        var malformed=birth.toNbt();malformed.putIntArray("journal",new int[]{1});assertThrows(IllegalArgumentException.class,()->FoodEndpointBirth.fromNbt(malformed));
        var i=identity();var item=new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.ITEM,i.cityId(),i.dimension(),i.endpointId(),i.incarnation(),i.x(),i.y(),i.z());
        assertThrows(IllegalArgumentException.class,()->FoodEndpointBirth.create(journal,item,UUID.randomUUID(),1));
        assertThrows(IllegalArgumentException.class,()->FoodEndpointBirth.create(journal,i,UUID.randomUUID(),0));
    }
    void fullComponentAndSlotBirthRecordOwnsBytes(){
        var inventory=new SimpleInventory(8);var stack=new ItemStack(Items.CARROT,2);var data=new NbtCompound();data.putString("origin","born-real");
        stack.set(DataComponentTypes.CUSTOM_DATA,NbtComponent.of(data));inventory.setStack(5,stack);
        var image=FoodInventoryImage.capture(inventory,lookup);var birth=FoodEndpointBirth.create(journal,identity(),UUID.randomUUID(),2);
        var record=new FoodEndpointBirthRecord(birth,image);byte[] encoded=record.encode();var decoded=FoodEndpointBirthRecord.decode(encoded,lookup);
        Arrays.fill(encoded,(byte)0);inventory.clear();assertEquals(birth,decoded.birth());assertArrayEquals(image.bytes(),decoded.image().bytes());
        var stacks=decoded.image().decodeStacks(lookup);assertTrue(stacks.get(0).isEmpty());assertEquals(2,stacks.get(5).getCount());
        assertEquals("born-real",stacks.get(5).get(DataComponentTypes.CUSTOM_DATA).copyNbt().getString("origin"));
        assertThrows(IllegalArgumentException.class,()->new FoodEndpointBirthRecord(birth,FoodInventoryImage.capture(new SimpleInventory(27),lookup)));
        var n=FoodInventoryImage.readCanonical(record.encode(),FoodTransactionWal.MAX_PAYLOAD_BYTES);n.putInt("schema",2);
        assertThrows(IllegalArgumentException.class,()->FoodEndpointBirthRecord.decode(FoodInventoryImage.canonicalBytes(n,FoodTransactionWal.MAX_PAYLOAD_BYTES),lookup));
    }
    void anchorSchemaOneStaysLegacyAndSchemaTwoBindsBirth(){
        var image=FoodInventoryImage.capture(new SimpleInventory(8),lookup);var birth=FoodEndpointBirth.create(journal,identity(),UUID.randomUUID(),2);
        var receipt=FoodEndpointReceipt.create(journal,birth.identity(),0,UUID.randomUUID(),null,FoodEndpointReceipt.Phase.ANCHOR,FoodEndpointReceipt.ZERO_HASH,image.digest(),3);
        var legacy=new FoodEndpointAnchorRecord(receipt,image);assertNull(FoodEndpointAnchorRecord.decode(legacy.encode(),lookup).birth());
        assertEquals(1,FoodInventoryImage.readCanonical(legacy.encode(),FoodTransactionWal.MAX_PAYLOAD_BYTES).getInt("schema"));
        var current=new FoodEndpointAnchorRecord(receipt,image,birth);assertEquals(birth,FoodEndpointAnchorRecord.decode(current.encode(),lookup).birth());
        assertEquals(2,FoodInventoryImage.readCanonical(current.encode(),FoodTransactionWal.MAX_PAYLOAD_BYTES).getInt("schema"));
        var missing=FoodInventoryImage.readCanonical(current.encode(),FoodTransactionWal.MAX_PAYLOAD_BYTES);missing.remove("birth");
        assertThrows(IllegalArgumentException.class,()->FoodEndpointAnchorRecord.decode(FoodInventoryImage.canonicalBytes(missing,FoodTransactionWal.MAX_PAYLOAD_BYTES),lookup));
        assertThrows(IllegalArgumentException.class,()->new FoodEndpointAnchorRecord(receipt,image,FoodEndpointBirth.create(journal,identity(),UUID.randomUUID(),2)));
        assertThrows(IllegalArgumentException.class,()->new FoodEndpointAnchorRecord(receipt,image,FoodEndpointBirth.create(journal,birth.identity(),UUID.randomUUID(),3)));
    }
}
