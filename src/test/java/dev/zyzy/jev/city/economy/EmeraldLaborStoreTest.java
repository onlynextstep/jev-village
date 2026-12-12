package dev.zyzy.jev.city.economy;

import dev.zyzy.jev.city.durability.FoodInventoryGuard;
import dev.zyzy.jev.city.ResidentFoodState;
import dev.zyzy.jev.village.VillageStoreTransfer;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.text.Text;
import org.junit.jupiter.api.Test;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class EmeraldLaborStoreTest {
    @Test void deliveryLimitMovesOnlyActualParcelAndKeepsOtherGoodsAndComponents() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldLaborStoreChecks", "deliveryLimitMovesOnlyActualParcelAndKeepsOtherGoodsAndComponents");
    }
    @Test void partialRoomAndExistingFoodLockReportOnlyWhatActuallyMoved() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldLaborStoreChecks", "partialRoomAndExistingFoodLockReportOnlyWhatActuallyMoved");
    }
    @Test void laborSelectsOrdinaryCarrotsAndKeepsCustomPersonalFood() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldLaborStoreChecks", "laborSelectsOrdinaryCarrotsAndKeepsCustomPersonalFood");
    }
    @Test void pendingMealCannotEatPublicParcelAndMultiSlotDeliveryKeepsPrivateSeed() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldLaborStoreChecks", "pendingMealCannotEatPublicParcelAndMultiSlotDeliveryKeepsPrivateSeed");
    }
    @Test void privateOrdinaryAndNamedMealsNeverReplaceMissingPublicCarrots() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldLaborStoreChecks", "privateOrdinaryAndNamedMealsNeverReplaceMissingPublicCarrots");
    }
}
class EmeraldLaborStoreChecks {
    static void initializeRegistries() { SharedConstants.createGameVersion(); Bootstrap.initialize(); }
    private ResidentFoodState pendingMeal() {
        var food = new ResidentFoodState(); food.bind(new UUID(1, 2));
        for (int tick = 0; tick < ResidentFoodState.DAY_TICKS; tick += ResidentFoodState.QUANTUM) food.advance();
        return food;
    }
    void pendingMealCannotEatPublicParcelAndMultiSlotDeliveryKeepsPrivateSeed() {
        var worker = new SimpleInventory(8); var store = new SimpleInventory(27);
        worker.setStack(0, new ItemStack(Items.CARROT, 2));
        worker.setStack(4, new ItemStack(Items.CARROT, 2));
        var food = pendingMeal();
        var restored = ResidentFoodState.fromNbt(food.toNbt());
        assertFalse(restored.eat(worker, 1, 3));
        assertEquals(4, EmeraldLaborCargo.defaultCarrots(worker));
        assertTrue(restored.pending()); assertEquals(0, restored.meals());
        int slot = EmeraldLaborCargo.slot(worker, 1);
        assertEquals(0, slot);
        assertEquals(2, VillageStoreTransfer.move(worker, slot, store, EmeraldLaborCargo.slotReserve(worker, slot, 1), 3));
        slot = EmeraldLaborCargo.slot(worker, 1);
        assertEquals(4, slot);
        assertEquals(1, VillageStoreTransfer.move(worker, slot, store, EmeraldLaborCargo.slotReserve(worker, slot, 1), 1));
        assertEquals(3, store.count(Items.CARROT)); assertEquals(1, EmeraldLaborCargo.defaultCarrots(worker));
        assertEquals(-1, EmeraldLaborCargo.slot(worker, 1));
        assertTrue(restored.pending()); assertEquals(0, restored.meals());
    }
    void privateOrdinaryAndNamedMealsNeverReplaceMissingPublicCarrots() {
        var worker = new SimpleInventory(8);
        worker.setStack(0, new ItemStack(Items.CARROT, 2));
        worker.setStack(4, new ItemStack(Items.CARROT, 3));
        var personal = new ItemStack(Items.CARROT, 2);
        personal.set(DataComponentTypes.CUSTOM_NAME, Text.literal("Private meal"));
        worker.setStack(7, personal.copy());
        var food = pendingMeal();
        assertTrue(food.eat(worker, 1, 3));
        assertEquals(4, EmeraldLaborCargo.defaultCarrots(worker));
        assertTrue(ItemStack.areEqual(personal, worker.getStack(7)));
        for (int tick = 0; tick < ResidentFoodState.DAY_TICKS; tick += ResidentFoodState.QUANTUM) food.advance();
        assertTrue(food.eat(worker, 1, 3));
        assertEquals(4, EmeraldLaborCargo.defaultCarrots(worker));
        assertEquals(1, worker.getStack(7).getCount());
        assertEquals(Text.literal("Private meal"), worker.getStack(7).get(DataComponentTypes.CUSTOM_NAME));
        assertEquals(2, food.meals());
        // Named personal food cannot fill a missing default-component public parcel.
        worker.setStack(0, ItemStack.EMPTY); worker.setStack(4, new ItemStack(Items.CARROT, 2));
        for (int tick = 0; tick < ResidentFoodState.DAY_TICKS; tick += ResidentFoodState.QUANTUM) food.advance();
        var beforeFood = food.toNbt(); var beforeNamed = worker.getStack(7).copy();
        assertFalse(food.eat(worker, 1, 3));
        assertEquals(beforeFood, food.toNbt());
        assertEquals(2, EmeraldLaborCargo.defaultCarrots(worker));
        assertTrue(ItemStack.areEqual(beforeNamed, worker.getStack(7)));
    }
    void deliveryLimitMovesOnlyActualParcelAndKeepsOtherGoodsAndComponents() {
        var worker = new SimpleInventory(8); var store = new SimpleInventory(27);
        var carrot = new ItemStack(Items.CARROT, 20); carrot.set(DataComponentTypes.CUSTOM_NAME, Text.literal("Harvest"));
        worker.setStack(0, carrot); worker.setStack(1, new ItemStack(Items.EMERALD, 9));
        assertEquals(4, VillageStoreTransfer.move(worker, 0, store, 1, 4));
        assertEquals(16, worker.count(Items.CARROT)); assertEquals(4, store.count(Items.CARROT));
        assertEquals(Text.literal("Harvest"), store.getStack(0).get(DataComponentTypes.CUSTOM_NAME));
        assertEquals(9, worker.count(Items.EMERALD)); assertEquals(0, store.count(Items.EMERALD));
        assertEquals(0, VillageStoreTransfer.move(worker, 0, store, 16, 4));
        assertEquals(16, worker.count(Items.CARROT)); assertEquals(4, store.count(Items.CARROT));
    }
    void partialRoomAndExistingFoodLockReportOnlyWhatActuallyMoved() {
        var worker = new SimpleInventory(8); var store = new SimpleInventory(27);
        worker.setStack(0, new ItemStack(Items.CARROT, 5)); store.setStack(0, new ItemStack(Items.CARROT, 62));
        for (int slot = 1; slot < store.size(); slot++) store.setStack(slot, new ItemStack(Items.IRON_INGOT, 64));
        try (var lease = FoodInventoryGuard.acquire(UUID.randomUUID(), UUID.randomUUID(), worker)) {
            assertEquals(0, VillageStoreTransfer.move(worker, 0, store, 1, 4));
            assertEquals(5, worker.count(Items.CARROT)); assertEquals(62, store.count(Items.CARROT));
        }
        assertEquals(2, VillageStoreTransfer.move(worker, 0, store, 1, 4));
        assertEquals(3, worker.count(Items.CARROT)); assertEquals(64, store.count(Items.CARROT));
        assertEquals(0, VillageStoreTransfer.move(worker, 0, store, 1, 2));
        assertEquals(3, worker.count(Items.CARROT)); assertEquals(64, store.count(Items.CARROT));
    }
    void laborSelectsOrdinaryCarrotsAndKeepsCustomPersonalFood() {
        var worker = new SimpleInventory(8); var store = new SimpleInventory(27);
        var personal = new ItemStack(Items.CARROT, 20);
        personal.set(DataComponentTypes.CUSTOM_NAME, Text.literal("Personal food"));
        worker.setStack(0, personal.copy()); worker.setStack(1, new ItemStack(Items.CARROT, 5));
        assertEquals(1, EmeraldLaborCargo.seedSlot(worker));
        int slot = EmeraldLaborCargo.slot(worker, 1);
        assertEquals(1, slot);
        assertEquals(4, VillageStoreTransfer.move(worker, slot, store, 0, 4));
        assertTrue(ItemStack.areEqual(personal, worker.getStack(0)));
        assertEquals(1, worker.getStack(1).getCount());
        assertEquals(4, store.count(Items.CARROT));
        assertTrue(ItemStack.areItemsAndComponentsEqual(new ItemStack(Items.CARROT), store.getStack(0)));
        worker.setStack(1, ItemStack.EMPTY);
        assertEquals(-1, EmeraldLaborCargo.seedSlot(worker));
        assertEquals(-1, EmeraldLaborCargo.slot(worker, 1));
        worker.setStack(0, new ItemStack(Items.CARROT, 1));
        assertEquals(-1, EmeraldLaborCargo.slot(worker, 1));
    }
}
