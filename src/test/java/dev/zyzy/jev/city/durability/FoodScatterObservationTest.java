package dev.zyzy.jev.city.durability;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtSizeTracker;
import net.minecraft.nbt.NbtSizeValidationException;
import net.minecraft.registry.BuiltinRegistries;
import net.minecraft.registry.RegistryWrapper;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FoodScatterObservationTest {
    private void run(String name)throws Throwable{MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodScatterObservationTestChecks",name);}
    @Test void mixedActualSplitsPreserveAllComponentsAndFailedSpawnWithoutFinancialAuthority()throws Throwable{run("mixedActualSplitsPreserveAllComponentsAndFailedSpawnWithoutFinancialAuthority");}
    @Test void emptyBarrelIsExplicitAndHasNoInventedChild()throws Throwable{run("emptyBarrelIsExplicitAndHasNoInventedChild");}
    @Test void missingReorderedRepeatedAndDiscontinuousSplitsCannotHideMaterialLoss()throws Throwable{run("missingReorderedRepeatedAndDiscontinuousSplitsCannotHideMaterialLoss");}
    @Test void changedComponentsCountsAndIncompleteFinalInventoryAreRejected()throws Throwable{run("changedComponentsCountsAndIncompleteFinalInventoryAreRejected");}
    @Test void childUuidPositionRouteAndActualSpawnAttemptAreStrict()throws Throwable{run("childUuidPositionRouteAndActualSpawnAttemptAreStrict");}
    @Test void schemaTypesFieldsAndCanonicalBytesAreStrictAndBounded()throws Throwable{run("schemaTypesFieldsAndCanonicalBytesAreStrictAndBounded");}
    @Test void inputAndReturnedBytesNbtListsAndImagesRemainIndependent()throws Throwable{run("inputAndReturnedBytesNbtListsAndImagesRemainIndependent");}
    @Test void maximumVanillaSplitCountUsesSourceComponentsOnceAndRemainsBounded()throws Throwable{run("maximumVanillaSplitCountUsesSourceComponentsOnceAndRemainsBounded");}
}

class FoodScatterObservationTestChecks {
    private static RegistryWrapper.WrapperLookup lookup;
    static void initializeRegistries(){SharedConstants.createGameVersion();Bootstrap.initialize();lookup=BuiltinRegistries.createWrapperLookup();}
    private static ItemStack marked(int quantity,String component){var stack=new ItemStack(Items.IRON_INGOT,quantity);var n=new NbtCompound();n.putString("origin",component);stack.set(DataComponentTypes.CUSTOM_DATA,NbtComponent.of(n));return stack;}
    private static FoodInventoryImage single(ItemStack stack){return FoodInventoryImage.fromStacks(List.of(stack),lookup);}
    private static FoodInventoryImage empty(){return FoodInventoryImage.fromStacks(Collections.nCopies(27,ItemStack.EMPTY),lookup);}
    private static FoodScatterObservation.Split split(int ordinal,int slot,ItemStack before,int quantity,boolean spawned){
        int remainder=before.getCount()-quantity;
        return new FoodScatterObservation.Split(ordinal,slot,single(before),single(remainder==0?ItemStack.EMPTY:before.copyWithCount(remainder)),single(before.copyWithCount(quantity)),
                UUID.randomUUID(),-0.25,1.125,16.25,new FoodEndpointSaveWitness.Route("minecraft:overworld","entities",-1,1),true,spawned);
    }
    private record Fixture(FoodInventoryImage before,List<FoodScatterObservation.Split> splits){}
    private static Fixture fixture(){
        var slots=new ArrayList<ItemStack>(Collections.nCopies(27,ItemStack.EMPTY));slots.set(0,new ItemStack(Items.CARROT,5));slots.set(4,marked(64,"complete-native-components"));slots.set(8,new ItemStack(Items.EMERALD,13));
        return new Fixture(FoodInventoryImage.fromStacks(slots,lookup),new ArrayList<>(List.of(split(1,0,slots.get(0),5,true),split(2,4,slots.get(4),10,true),
                split(3,4,slots.get(4).copyWithCount(54),30,false),split(4,4,slots.get(4).copyWithCount(24),24,true),split(5,8,slots.get(8),13,true))));
    }
    private static FoodScatterObservation create(Fixture f){return FoodScatterObservation.create(UUID.randomUUID(),"minecraft:overworld",8,1,8,100,f.before,empty(),null,f.splits);}
    private static FoodScatterObservation.Split change(FoodScatterObservation.Split s,int ordinal,int slot,FoodInventoryImage before,FoodInventoryImage after,FoodInventoryImage stack,UUID child,double x,double y,double z,FoodEndpointSaveWitness.Route route,boolean attempted,boolean spawned){return new FoodScatterObservation.Split(ordinal,slot,before,after,stack,child,x,y,z,route,attempted,spawned);}
    private static byte[] canonical(NbtCompound n){return FoodInventoryImage.canonicalBytes(n,FoodScatterObservation.MAX_BYTES);}
    private static void reject(NbtCompound n){assertThrows(IllegalArgumentException.class,()->FoodScatterObservation.decode(canonical(n)));}

    void mixedActualSplitsPreserveAllComponentsAndFailedSpawnWithoutFinancialAuthority(){
        var f=fixture();var before=f.before.bytes();var ordinary=create(f);assertNull(ordinary.sourceReceipt());assertEquals(27,ordinary.sourceBefore().size());assertEquals(5,ordinary.splits().size());
        var decoded=FoodScatterObservation.decode(ordinary.encode());assertEquals(ordinary,decoded);assertEquals(ordinary.hashCode(),decoded.hashCode());assertFalse(decoded.splits().get(2).spawned());assertTrue(decoded.splits().get(2).spawnAttempted());
        for(int i=0;i<f.splits.size();i++){var original=f.splits.get(i);var copy=decoded.splits().get(i);assertArrayEquals(original.before().bytes(),copy.before().bytes());assertArrayEquals(original.after().bytes(),copy.after().bytes());assertArrayEquals(original.stack().bytes(),copy.stack().bytes());assertEquals(original.childUuid(),copy.childUuid());}
        assertEquals("complete-native-components",decoded.splits().get(3).stack().decodeStacks(lookup).getFirst().get(DataComponentTypes.CUSTOM_DATA).copyNbt().getString("origin"));
        var id=new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.BARREL,UUID.randomUUID(),"minecraft:overworld",UUID.randomUUID(),UUID.randomUUID(),8,1,8);
        var receipt=FoodEndpointReceipt.create(UUID.randomUUID(),id,1,UUID.randomUUID(),UUID.randomUUID(),FoodEndpointReceipt.Phase.APPLIED,FoodEndpointReceipt.ZERO_HASH,empty().digest(),4);
        // The actual old receipt is observed even when legal later inventory
        // activity differs from its historical image; this codec grants nothing.
        var observed=FoodScatterObservation.create(UUID.randomUUID(),"minecraft:overworld",8,1,8,100,f.before,empty(),receipt,f.splits);
        assertEquals(receipt,FoodScatterObservation.decode(observed.encode()).sourceReceipt());assertArrayEquals(before,f.before.bytes());assertNotEquals(FoodEndpointReceipt.TAG,FoodScatterObservation.TAG);
    }
    void emptyBarrelIsExplicitAndHasNoInventedChild(){
        var observation=create(new Fixture(empty(),List.of()));var parsed=FoodScatterObservation.decode(observation.encode());assertEquals(0,parsed.splits().size());assertArrayEquals(empty().bytes(),parsed.sourceBefore().bytes());assertArrayEquals(empty().bytes(),parsed.sourceAfter().bytes());
        var raw=parsed.toNbt();raw.remove("splits");reject(raw);
    }
    void missingReorderedRepeatedAndDiscontinuousSplitsCannotHideMaterialLoss(){
        var f=fixture();var original=f.before.bytes();
        var missing=new ArrayList<>(f.splits);missing.removeLast();assertThrows(IllegalArgumentException.class,()->create(new Fixture(f.before,missing)));
        var gap=new ArrayList<>(f.splits);gap.remove(2);assertThrows(IllegalArgumentException.class,()->create(new Fixture(f.before,gap)));
        var reversed=new ArrayList<>(f.splits);Collections.swap(reversed,0,1);assertThrows(IllegalArgumentException.class,()->create(new Fixture(f.before,reversed)));
        var repeated=new ArrayList<>(f.splits);repeated.add(1,repeated.getFirst());assertThrows(IllegalArgumentException.class,()->create(new Fixture(f.before,repeated)));
        var raw=create(f).toNbt();raw.getList("splits",10).getCompound(2).putInt("ordinal",2);reject(raw);
        var wrongSlot=create(f).toNbt();wrongSlot.getList("splits",10).getCompound(0).putInt("slot",3);reject(wrongSlot);assertArrayEquals(original,f.before.bytes());
    }
    void changedComponentsCountsAndIncompleteFinalInventoryAreRejected(){
        var f=fixture();var s=f.splits.get(1);
        assertThrows(IllegalArgumentException.class,()->change(s,s.ordinal(),s.slot(),s.before(),s.after(),single(marked(10,"different")),s.childUuid(),s.childX(),s.childY(),s.childZ(),s.childRoute(),true,true));
        assertThrows(IllegalArgumentException.class,()->change(s,s.ordinal(),s.slot(),s.before(),single(marked(53,"complete-native-components")),s.stack(),s.childUuid(),s.childX(),s.childY(),s.childZ(),s.childRoute(),true,true));
        var different=split(2,4,marked(64,"different-origin"),10,true);var modified=new ArrayList<>(f.splits);modified.set(1,different);assertThrows(IllegalArgumentException.class,()->create(new Fixture(f.before,modified)));
        assertThrows(IllegalArgumentException.class,()->FoodScatterObservation.create(UUID.randomUUID(),"minecraft:overworld",8,1,8,100,f.before,f.before,null,f.splits));
        var raw=create(f).toNbt();raw.getList("splits",10).getCompound(1).putInt("quantity",31);reject(raw);
        var tooSmall=create(f).toNbt();var event=tooSmall.getList("splits",10).getCompound(1);event.putInt("quantity",9);event.putInt("after",55);reject(tooSmall);
    }
    void childUuidPositionRouteAndActualSpawnAttemptAreStrict(){
        var f=fixture();var s=f.splits.getFirst();
        assertThrows(IllegalArgumentException.class,()->change(s,1,0,s.before(),s.after(),s.stack(),s.childUuid(),s.childX(),s.childY(),s.childZ(),s.childRoute(),false,false));
        assertThrows(IllegalArgumentException.class,()->change(s,1,0,s.before(),s.after(),s.stack(),s.childUuid(),Double.NaN,s.childY(),s.childZ(),s.childRoute(),true,true));
        assertThrows(IllegalArgumentException.class,()->change(s,1,0,s.before(),s.after(),s.stack(),s.childUuid(),s.childX(),s.childY(),s.childZ(),new FoodEndpointSaveWitness.Route("minecraft:overworld","chunk",-1,1),true,true));
        var raw=create(f).toNbt();raw.getList("splits",10).getCompound(1).putUuid("child",s.childUuid());reject(raw);
        for(var key:List.of("chunkX","chunkZ")){var wrong=create(f).toNbt();wrong.getList("splits",10).getCompound(0).putInt(key,0);reject(wrong);}
        var wrongReceipt=new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.BARREL,UUID.randomUUID(),"minecraft:overworld",UUID.randomUUID(),UUID.randomUUID(),9,1,8);
        var receipt=FoodEndpointReceipt.create(UUID.randomUUID(),wrongReceipt,0,UUID.randomUUID(),null,FoodEndpointReceipt.Phase.ANCHOR,FoodEndpointReceipt.ZERO_HASH,f.before.digest(),1);
        assertThrows(IllegalArgumentException.class,()->FoodScatterObservation.create(UUID.randomUUID(),"minecraft:overworld",8,1,8,100,f.before,empty(),receipt,f.splits));
    }
    void schemaTypesFieldsAndCanonicalBytesAreStrictAndBounded(){
        var base=create(fixture()).toNbt();var schema=base.copy();schema.putInt("schema",2);reject(schema);var typed=base.copy();typed.putLong("schema",1);reject(typed);
        var extra=base.copy();extra.putBoolean("saved",true);reject(extra);var missing=base.copy();missing.remove("worldTick");reject(missing);
        var bool=base.copy();bool.getList("splits",10).getCompound(0).putByte("spawned",(byte)2);reject(bool);
        var notAttempted=base.copy();notAttempted.getList("splits",10).getCompound(0).putBoolean("attempted",false);reject(notAttempted);
        var wrongCount=base.copy();wrongCount.getList("splits",10).getCompound(0).putLong("quantity",5);reject(wrongCount);
        var wrongPosition=base.copy();wrongPosition.getList("splits",10).getCompound(0).putFloat("x",-0.25f);reject(wrongPosition);
        var encoded=canonical(base);assertThrows(IllegalArgumentException.class,()->FoodScatterObservation.decode(Arrays.copyOf(encoded,encoded.length-1)));
        assertThrows(IllegalArgumentException.class,()->FoodScatterObservation.decode(Arrays.copyOf(encoded,encoded.length+1)));
        assertThrows(IllegalArgumentException.class,()->FoodScatterObservation.decode(new byte[FoodScatterObservation.MAX_BYTES+1]));
    }
    void inputAndReturnedBytesNbtListsAndImagesRemainIndependent(){
        var f=fixture();var observation=create(f);var expected=observation.encode();f.splits.clear();assertEquals(5,observation.splits().size());
        assertThrows(UnsupportedOperationException.class,()->observation.splits().clear());
        var supplied=expected.clone();var decoded=FoodScatterObservation.decode(supplied);Arrays.fill(supplied,(byte)0);var exported=decoded.encode();Arrays.fill(exported,(byte)1);
        var nbt=decoded.toNbt();nbt.getList("splits",10).getCompound(0).putBoolean("spawned",false);Arrays.fill(decoded.sourceBefore().bytes(),(byte)0);
        assertArrayEquals(expected,decoded.encode());assertEquals(observation,decoded);
        var stack=decoded.splits().get(1).stack().decodeStacks(lookup).getFirst();stack.setCount(1);assertArrayEquals(expected,decoded.encode());
    }
    void maximumVanillaSplitCountUsesSourceComponentsOnceAndRemainsBounded()throws Exception{
        var slots=new ArrayList<ItemStack>();var events=new ArrayList<FoodScatterObservation.Split>();int ordinal=0;
        for(int slot=0;slot<27;slot++){
            var original=marked(99,"one-component-copy-per-source-slot-"+"x".repeat(100));original.set(DataComponentTypes.MAX_STACK_SIZE,99);slots.add(original);
            int count=99;while(count>0){int q=Math.min(10,count);events.add(split(++ordinal,slot,original.copyWithCount(count),q,true));count-=q;}
        }
        assertEquals(FoodScatterObservation.MAX_SPLITS,events.size());var before=FoodInventoryImage.fromStacks(slots,lookup);var observation=create(new Fixture(before,events));
        var encoded=observation.encode();assertTrue(encoded.length<FoodScatterObservation.MAX_BYTES);
        // Diagnose the real fixed-version allocation limit, not just a generic
        // canonical-read rejection. Wire size and in-memory NBT size differ.
        try(var in=new DataInputStream(new ByteArrayInputStream(encoded))){
            var actual=assertThrows(NbtSizeValidationException.class,()->NbtIo.readCompound(in,new NbtSizeTracker(256*1024,64)));
            assertTrue(actual.getMessage().contains("Tried to read NBT tag that was too big"));
        }
        var tracker=new NbtSizeTracker(FoodScatterObservation.MAX_DECODE_MEMORY_BYTES,64);
        try(var in=new DataInputStream(new ByteArrayInputStream(encoded))){
            var raw=NbtIo.readCompound(in,tracker);assertEquals(0,in.available());assertArrayEquals(encoded,canonical(raw));
        }
        assertTrue(tracker.getAllocatedBytes()>256*1024);assertTrue(tracker.getAllocatedBytes()<=FoodScatterObservation.MAX_DECODE_MEMORY_BYTES);
        assertEquals(270,FoodScatterObservation.decode(encoded).splits().size());
        var raw=observation.toNbt();for(var element:raw.getList("splits",10))assertFalse(((NbtCompound)element).contains("components"));
        var excessive=raw.copy();var list=excessive.getList("splits",10);list.add(list.getCompound(0).copy());assertThrows(IllegalArgumentException.class,()->FoodScatterObservation.fromNbt(excessive));
        assertArrayEquals(before.bytes(),observation.sourceBefore().bytes());assertEquals(99,observation.sourceBefore().decodeStacks(lookup).get(26).getCount());
    }
}
