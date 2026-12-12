package dev.zyzy.jev.city;

import net.minecraft.nbt.*;
import org.junit.jupiter.api.Test;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

/** Ledger and one actual native-inventory meal seam; no running ServerWorld or Controller. */
class ResidentFoodStateTest {
    @Test void privateSeedChoiceConsumesOnlyItsCapturedItemOnceAndKeepsDefaultPlantingProtection() throws Throwable {
        var runtime=Class.forName("dev.zyzy.jev.city.economy.EmeraldCodecTestRuntime");var method=runtime.getDeclaredMethod("run",String.class,String.class);method.setAccessible(true);
        try{method.invoke(null,"dev.zyzy.jev.city.ResidentPrivateSeedMealChecks","consumeCapturedPrivateReserve");}
        catch(java.lang.reflect.InvocationTargetException failure){throw failure.getCause();}
    }
    private ResidentFoodState state() {var s=new ResidentFoodState();s.bind(new UUID(1,2));return s;}
    private void day(ResidentFoodState s) {for(int i=0;i<1200;i++)s.advance();}
    @Test void pendingHungerMigratesWithoutBackDamageAndOnlyAnActualMealClearsItsClock() {
        var original=state();day(original);day(original);
        var legacy=(NbtCompound)original.toNbt();legacy.putInt("schema",1);
        var food=ResidentFoodState.fromNbt(legacy);
        assertTrue(food.pending());assertEquals(1,food.missed());assertEquals(0,food.starvationTicks());
        for(int i=0;i<1199;i++)food.advance();
        assertEquals(23980,food.starvationTicks());assertEquals(20,food.ticksUntilDamage());
        assertEquals(0F,food.consumeStarvationDamage(net.minecraft.world.Difficulty.NORMAL,20F));
        food.advance();assertEquals(24000,food.starvationTicks());
        assertEquals(1F,food.consumeStarvationDamage(net.minecraft.world.Difficulty.NORMAL,20F));
        assertEquals(0F,food.consumeStarvationDamage(net.minecraft.world.Difficulty.NORMAL,20F));
        var restored=ResidentFoodState.fromNbt(food.toNbt());
        assertEquals(2,((NbtCompound)restored.toNbt()).getInt("schema"));
        assertEquals(24000,restored.starvationTicks());assertEquals(1200,restored.ticksUntilDamage());
        assertEquals(0F,restored.consumeStarvationDamage(net.minecraft.world.Difficulty.HARD,1F));
        for(int i=0;i<59;i++)restored.advance();
        assertEquals(0F,restored.consumeStarvationDamage(net.minecraft.world.Difficulty.NORMAL,20F));
        restored.advance();assertEquals(1F,restored.consumeStarvationDamage(net.minecraft.world.Difficulty.NORMAL,20F));
        assertTrue(restored.recordConsumedMeal());assertEquals(0,restored.starvationTicks());assertEquals(-1,restored.ticksUntilDamage());
        assertFalse(restored.recordConsumedMeal());assertEquals(0F,restored.consumeStarvationDamage(net.minecraft.world.Difficulty.HARD,1F));
    }
    @Test void exactlyOnePendingPortionPerEffectiveDayAndNoDuplicateReceipt() {
        var s=state();for(int i=0;i<1199;i++)s.advance();
        assertFalse(s.pending());assertFalse(s.recordConsumedMeal());assertEquals(23980,s.progress());
        s.advance();assertTrue(s.pending());assertTrue(s.recordConsumedMeal());
        assertFalse(s.recordConsumedMeal());assertEquals(1,s.meals());assertEquals(1,s.due());assertEquals(0,s.progress());
    }
    @Test void starvationAndRecoveryDoNotBackChargeHistoricalMissedMeals() {
        var s=state();day(s);day(s);day(s);
        assertEquals(3,s.due());assertEquals(2,s.missed());assertTrue(s.pending());
        assertTrue(s.recordConsumedMeal());assertEquals(1,s.meals());assertEquals(2,s.missed());
        assertEquals(s.due(),s.meals()+s.missed()+(s.pending()?1:0));
    }
    @Test void unboundAndPausedRecordsDoNotProgressWithoutAnEffectiveQuantum() {
        var unbound=new ResidentFoodState();day(unbound);assertEquals(0,unbound.due());
        var s=state();s.advance();var before=s.toNbt();
        var paused=ResidentFoodState.fromNbt(before);assertEquals(before,paused.toNbt());assertEquals(20,paused.progress());
    }
    @Test void entityRoundTripRetainsPendingMealAndPartialDayAndRejectsOwnershipReset() {
        var s=state();day(s);s.advance();var restored=ResidentFoodState.fromNbt(s.toNbt());
        assertTrue(restored.pending());assertEquals(20,restored.progress());assertEquals(s.toNbt(),restored.toNbt());
        assertFalse(restored.bind(UUID.randomUUID()));assertEquals(s.toNbt(),restored.toNbt());
    }
    @Test void unknownInconsistentOrWrongTagStateLocksAndPreservesRawData() {
        var data=(NbtCompound)state().toNbt();data.putInt("schema",99);
        var s=ResidentFoodState.fromNbt(data);assertFalse(s.writable());assertFalse(s.bind(UUID.randomUUID()));
        s.advance();assertFalse(s.recordConsumedMeal());assertEquals(data,s.toNbt());
        data=(NbtCompound)state().toNbt();data.putLong("due",1);assertFalse(ResidentFoodState.fromNbt(data).writable());
        data=(NbtCompound)state().toNbt();data.putInt("progress",24000);assertFalse(ResidentFoodState.fromNbt(data).writable());
        data=(NbtCompound)state().toNbt();data.putByte("pending",(byte)2);assertFalse(ResidentFoodState.fromNbt(data).writable());
        var tag=NbtString.of("broken");assertEquals(tag,ResidentFoodState.fromNbt(tag).toNbt());
    }
}

class ResidentPrivateSeedMealChecks {
    static void initializeRegistries(){net.minecraft.SharedConstants.createGameVersion();net.minecraft.Bootstrap.initialize();}
    void consumeCapturedPrivateReserve(){
        var inventory=new net.minecraft.inventory.SimpleInventory(8);
        var carrot=new net.minecraft.item.ItemStack(net.minecraft.item.Items.CARROT);
        carrot.set(net.minecraft.component.DataComponentTypes.CUSTOM_NAME,net.minecraft.text.Text.literal("my seed"));
        var expectedCarrot=carrot.copy();inventory.setStack(2,carrot);inventory.setStack(5,new net.minecraft.item.ItemStack(net.minecraft.item.Items.POTATO));
        var food=new ResidentFoodState();food.bind(new UUID(1,2));for(int i=0;i<2400;i++)food.advance();
        var offer=PrivateSeedMeal.capture(inventory,0);assertNotNull(offer);
        assertEquals(java.util.Map.of("minecraft:carrot",1,"minecraft:potato",1),offer.reserves());
        assertTrue(offer.consume(food,inventory,dev.zyzy.jev.ai.Action.KEEP_PRIVATE_RESERVE,0).isEmpty());
        assertTrue(offer.consume(food,inventory,dev.zyzy.jev.ai.Action.IDLE,0).isEmpty());assertTrue(food.pending());assertEquals(0,food.meals());
        assertNull(PrivateSeedMeal.capture(inventory,1));
        inventory.setStack(0,new net.minecraft.item.ItemStack(net.minecraft.item.Items.EMERALD));
        assertTrue(offer.consume(food,inventory,dev.zyzy.jev.ai.Action.EAT_PRIVATE_CARROT_RESERVE,0).isEmpty());assertTrue(food.pending());
        inventory.setStack(0,net.minecraft.item.ItemStack.EMPTY);offer=PrivateSeedMeal.capture(inventory,0);
        var eaten=offer.consume(food,inventory,dev.zyzy.jev.ai.Action.EAT_PRIVATE_CARROT_RESERVE,0);
        assertEquals(1,eaten.getCount());assertTrue(net.minecraft.item.ItemStack.areItemsAndComponentsEqual(expectedCarrot,eaten));
        assertTrue(inventory.getStack(2).isEmpty());assertEquals(1,inventory.getStack(5).getCount());assertEquals(1,food.meals());assertEquals(1,food.missed());
        assertFalse(food.pending());assertEquals(0,food.starvationTicks());assertEquals(2,food.due());
        assertTrue(offer.consume(food,inventory,dev.zyzy.jev.ai.Action.EAT_PRIVATE_POTATO_RESERVE,0).isEmpty());
        var restored=ResidentFoodState.fromNbt(food.toNbt());assertEquals(food.toNbt(),restored.toNbt());
        for(int i=0;i<1200;i++)restored.advance();assertTrue(restored.eatMeal(inventory,1,0).isEmpty(),"Default reserve still protects the potato next day");
        assertEquals(1,restored.meals());var potato=PrivateSeedMeal.capture(inventory,0);assertNotNull(potato);
        assertTrue(potato.consume(restored,inventory,dev.zyzy.jev.ai.Action.EAT_PRIVATE_POTATO_RESERVE,0).isOf(net.minecraft.item.Items.POTATO));
        assertTrue(inventory.isEmpty());assertEquals(2,restored.meals());
    }
}
