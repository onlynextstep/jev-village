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

import java.util.Arrays;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class FoodPickupRecordTest {
    @Test void planHasNoLiveEffectPreservesAllOtherSlotsAndRoundTripsActualAnchorsAndProvider() throws Throwable { MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodPickupRecordTestChecks", "planHasNoLiveEffectPreservesAllOtherSlotsAndRoundTripsActualAnchorsAndProvider"); }
    @Test void differentComponentsDoNotMergeAndSingleSlotQuantityCanBeLessThanTwo() throws Throwable { MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodPickupRecordTestChecks", "differentComponentsDoNotMergeAndSingleSlotQuantityCanBeLessThanTwo"); }
    @Test void emptyOrFullInventoriesProduceNoFakeTransferAndImagesOwnTheirByteArrays() throws Throwable { MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodPickupRecordTestChecks", "emptyOrFullInventoriesProduceNoFakeTransferAndImagesOwnTheirByteArrays"); }
    @Test void decoderRejectsQuantityTamperingAndChangesToUnrelatedSlotsEvenWhenCarrotTotalsAgree() throws Throwable { MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodPickupRecordTestChecks", "decoderRejectsQuantityTamperingAndChangesToUnrelatedSlotsEvenWhenCarrotTotalsAgree"); }
    @Test void wrongJournalOrEndpointRolesCannotReuseALegalInventoryPlan() throws Throwable { MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodPickupRecordTestChecks", "wrongJournalOrEndpointRolesCannotReuseALegalInventoryPlan"); }
}

class FoodPickupRecordTestChecks {
    private static RegistryWrapper.WrapperLookup lookup;
    static void initializeRegistries() {
        SharedConstants.createGameVersion();Bootstrap.initialize();lookup=BuiltinRegistries.createWrapperLookup();
    }
    private final UUID journal=UUID.randomUUID(),city=UUID.randomUUID(),tx=UUID.randomUUID(),op=UUID.randomUUID();
    private FoodEndpointReceipt before(FoodEndpointReceipt.Kind kind) {
        return FoodEndpointReceipt.create(journal,new FoodEndpointReceipt.Identity(kind,city,"minecraft:overworld",
                UUID.randomUUID(),UUID.randomUUID(),5,181,3),0,UUID.randomUUID(),null,
                FoodEndpointReceipt.Phase.ANCHOR,FoodEndpointReceipt.ZERO_HASH,"a".repeat(64),1);
    }
    private FoodPickupRecord plan(SimpleInventory source,SimpleInventory target,String provider) {
        return FoodPickupRecord.plan(journal,tx,op,before(FoodEndpointReceipt.Kind.BARREL),before(FoodEndpointReceipt.Kind.RESIDENT),
                source,target,2,provider,77,lookup).orElseThrow();
    }
    private ItemStack marked(int count,String source) {
        var stack=new ItemStack(Items.CARROT,count);var data=new NbtCompound();data.putString("origin",source);
        stack.set(DataComponentTypes.CUSTOM_DATA,NbtComponent.of(data));return stack;
    }

    void planHasNoLiveEffectPreservesAllOtherSlotsAndRoundTripsActualAnchorsAndProvider() {
        for(String provider:new String[]{"jev","jev-test","rule-based"}) {
            var source=new SimpleInventory(27);source.setStack(4,marked(5,"actual-source"));
            source.setStack(20,new ItemStack(Items.WHEAT_SEEDS,3));
            var target=new SimpleInventory(8);target.setStack(7,marked(62,"actual-source"));
            var record=plan(source,target,provider);
            assertEquals(4,record.sourceSlot());assertEquals(7,record.targetSlot());assertEquals(2,record.quantity());
            assertTrue(record.sourceBeforeImage().matches(source,lookup));assertTrue(record.targetBeforeImage().matches(target,lookup));
            assertEquals(5,source.getStack(4).getCount());assertEquals(62,target.getStack(7).getCount());
            assertEquals(3,record.sourceAfterImage().decodeStacks(lookup).get(4).getCount());
            assertEquals(64,record.targetAfterImage().decodeStacks(lookup).get(7).getCount());
            assertEquals(3,record.sourceAfterImage().decodeStacks(lookup).get(20).getCount());
            var round=FoodPickupRecord.decode(record.encode(),lookup);
            assertArrayEquals(record.encode(),round.encode());assertEquals(provider,round.provider());
            assertEquals(77,round.controllerGeneration());assertEquals(0,round.sourceBefore().revision());
        }
    }

    void differentComponentsDoNotMergeAndSingleSlotQuantityCanBeLessThanTwo() {
        var source=new SimpleInventory(27);source.setStack(5,marked(1,"A"));
        var target=new SimpleInventory(8);target.setStack(1,marked(2,"B"));
        var record=plan(source,target,"jev");assertEquals(0,record.targetSlot());assertEquals(1,record.quantity());
        assertTrue(record.sourceAfterImage().decodeStacks(lookup).get(5).isEmpty());
        assertEquals(2,record.targetAfterImage().decodeStacks(lookup).get(1).getCount());
    }

    void emptyOrFullInventoriesProduceNoFakeTransferAndImagesOwnTheirByteArrays() {
        var source=new SimpleInventory(27);var target=new SimpleInventory(8);
        var a=before(FoodEndpointReceipt.Kind.BARREL);var b=before(FoodEndpointReceipt.Kind.RESIDENT);
        assertTrue(FoodPickupRecord.plan(journal,tx,op,a,b,source,target,2,"jev",0,lookup).isEmpty());
        source.setStack(0,new ItemStack(Items.CARROT,3));
        for(int i=0;i<8;i++)target.setStack(i,new ItemStack(Items.CARROT,64));
        assertTrue(FoodPickupRecord.plan(journal,tx,op,a,b,source,target,2,"jev",0,lookup).isEmpty());
        target.setStack(0,ItemStack.EMPTY);var record=plan(source,target,"jev");var bytes=record.encode();bytes[0]=0;
        assertArrayEquals(record.encode(),FoodPickupRecord.decode(record.encode(),lookup).encode());
    }

    void decoderRejectsQuantityTamperingAndChangesToUnrelatedSlotsEvenWhenCarrotTotalsAgree() {
        var source=new SimpleInventory(27);source.setStack(0,new ItemStack(Items.CARROT,3));
        source.setStack(5,new ItemStack(Items.WHEAT_SEEDS,1));var target=new SimpleInventory(8);
        var record=plan(source,target,"jev");
        var root=FoodInventoryImage.readCanonical(record.encode(),FoodPickupRecord.MAX_BYTES);
        var badQuantity=root.copy();badQuantity.putInt("quantity",1);
        var alteredSlots=record.sourceAfterImage().decodeStacks(lookup);
        alteredSlots.set(5,ItemStack.EMPTY);alteredSlots.set(6,new ItemStack(Items.WHEAT_SEEDS,1));
        var badLayout=root.copy();badLayout.putByteArray("sourceAfter",FoodInventoryImage.fromStacks(alteredSlots,lookup).bytes());
        var badProvider=root.copy();badProvider.putString("provider","real-invented");
        var badGeneration=root.copy();badGeneration.putLong("generation",-1);
        var wrongType=root.copy();wrongType.putInt("generation",77);
        for(var malformed:new NbtCompound[]{badQuantity,badLayout,badProvider,badGeneration,wrongType})
            assertThrows(IllegalArgumentException.class,() -> FoodPickupRecord.decode(
                    FoodInventoryImage.canonicalBytes(malformed,FoodPickupRecord.MAX_BYTES),lookup));
        var bytes=record.encode();
        assertThrows(IllegalArgumentException.class,() -> FoodPickupRecord.decode(Arrays.copyOf(bytes,bytes.length-1),lookup));
        assertThrows(IllegalArgumentException.class,() -> FoodPickupRecord.decode(Arrays.copyOf(bytes,bytes.length+1),lookup));
        assertThrows(IllegalArgumentException.class,() -> FoodPickupRecord.decode(new byte[FoodPickupRecord.MAX_BYTES+1],lookup));
    }

    void wrongJournalOrEndpointRolesCannotReuseALegalInventoryPlan() {
        var source=new SimpleInventory(27);source.setStack(0,new ItemStack(Items.CARROT,3));var target=new SimpleInventory(8);
        var record=plan(source,target,"jev");
        assertThrows(IllegalArgumentException.class,() -> FoodPickupRecord.create(UUID.randomUUID(),tx,op,
                record.sourceBefore(),record.targetBefore(),record.sourceBeforeImage(),record.sourceAfterImage(),
                record.targetBeforeImage(),record.targetAfterImage(),record.sourceSlot(),record.targetSlot(),2,"jev",77,lookup));
        assertThrows(IllegalArgumentException.class,() -> FoodPickupRecord.create(journal,tx,op,
                record.targetBefore(),record.sourceBefore(),record.sourceBeforeImage(),record.sourceAfterImage(),
                record.targetBeforeImage(),record.targetAfterImage(),record.sourceSlot(),record.targetSlot(),2,"jev",77,lookup));
    }
}
