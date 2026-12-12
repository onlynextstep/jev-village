package dev.zyzy.jev.city.economy;

import java.util.UUID;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.BuiltinRegistries;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.text.Text;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class EmeraldWoodTradeTest {
    @Test void savedToolPaymentBindsDamageAndKeepsOldGoodsCompatible() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldWoodTradeChecks", "savedToolPaymentBindsDamageAndKeepsOldGoodsCompatible");
    }
    @Test void damagedOrdinaryHoesMoveAsOriginalGoodsAndRequireRealCapacity() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldWoodTradeChecks", "damagedOrdinaryHoesMoveAsOriginalGoodsAndRequireRealCapacity");
    }
    @Test void realBoardPurchaseUsesOnlyDefaultBoardsAndActualCoins() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldWoodTradeChecks", "realBoardPurchaseUsesOnlyDefaultBoardsAndActualCoins");
    }
    @Test void ordinarySavedPaymentBindsWoodWithoutReclassifyingFood() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldWoodTradeChecks", "ordinarySavedPaymentBindsWoodWithoutReclassifyingFood");
    }
}

class EmeraldWoodTradeChecks {
    private static RegistryWrapper.WrapperLookup lookup;
    static void initializeRegistries() {
        SharedConstants.createGameVersion(); Bootstrap.initialize(); lookup = BuiltinRegistries.createWrapperLookup();
    }
    void damagedOrdinaryHoesMoveAsOriginalGoodsAndRequireRealCapacity() {
        var buyer=new SimpleInventory(2);var seller=new SimpleInventory(4);
        buyer.setStack(0,new ItemStack(Items.EMERALD,3));
        var worn=new ItemStack(Items.WOODEN_HOE);worn.setDamage(7);
        seller.setStack(0,worn.copy());seller.setStack(1,worn.copy());
        var other=new ItemStack(Items.WOODEN_HOE);other.setDamage(8);seller.setStack(2,other.copy());
        var named=worn.copy();named.set(DataComponentTypes.CUSTOM_NAME,Text.literal("personal"));seller.setStack(3,named.copy());
        var result=EmeraldInventoryTrade.tradeWoodenHoes(buyer,seller,2,7,3);
        assertTrue(result.traded());assertEquals(2,result.woodenHoes());assertEquals(0,buyer.count(Items.EMERALD));
        assertTrue(ItemStack.areEqual(worn,buyer.getStack(0)));assertTrue(ItemStack.areEqual(worn,buyer.getStack(1)));
        assertTrue(ItemStack.areEqual(other,seller.getStack(2)));assertTrue(ItemStack.areEqual(named,seller.getStack(3)));
        assertEquals(3,seller.count(Items.EMERALD));
        var noRoom=new SimpleInventory(1);noRoom.setStack(0,new ItemStack(Items.EMERALD,3));
        var two=new SimpleInventory(3);two.setStack(0,worn.copy());two.setStack(1,worn.copy());
        var before=noRoom.toNbtList(lookup).copy();var stock=two.toNbtList(lookup).copy();
        assertEquals("insufficient-capacity",EmeraldInventoryTrade.tradeWoodenHoes(noRoom,two,2,7,3).reason());
        assertEquals(before,noRoom.toNbtList(lookup));assertEquals(stock,two.toNbtList(lookup));
        assertEquals("insufficient-wooden-hoes",EmeraldInventoryTrade.tradeWoodenHoes(noRoom,two,1,8,3).reason());
    }
    void savedToolPaymentBindsDamageAndKeepsOldGoodsCompatible(){
        var buyer=UUID.randomUUID();var seller=UUID.randomUUID();var id=UUID.randomUUID();var s=new EmeraldPaymentState();
        var trade=new EmeraldPaymentState.Payment(id,buyer,seller,3,100,false,0,0,2,7);
        assertFalse(s.check(trade,100));s.record(trade);var n=s.writeNbt(new NbtCompound(),lookup);
        var reload=EmeraldPaymentState.fromNbt(n,lookup);assertTrue(reload.check(trade,101));assertEquals(3,reload.totals(seller).income());
        assertThrows(IllegalArgumentException.class,()->reload.check(new EmeraldPaymentState.Payment(id,buyer,seller,3,100,false,0,0,2,8),101));
        assertThrows(IllegalArgumentException.class,()->new EmeraldPaymentState.Payment(id,buyer,seller,3,100,false,0,1,1,7));
        var old=new EmeraldPaymentState();var boards=new EmeraldPaymentState.Payment(UUID.randomUUID(),buyer,seller,1,100,false,0,4);
        old.record(boards);var oldNbt=old.writeNbt(new NbtCompound(),lookup);assertEquals(1,oldNbt.getInt("schema"));
        assertTrue(EmeraldPaymentState.fromNbt(oldNbt,lookup).check(boards,101));
    }
    void realBoardPurchaseUsesOnlyDefaultBoardsAndActualCoins() {
        var buyer = new SimpleInventory(8); var seller = new SimpleInventory(8);
        buyer.setStack(0, new ItemStack(Items.EMERALD, 3));
        seller.setStack(0, new ItemStack(Items.OAK_PLANKS, 4));
        var personalBoards = new ItemStack(Items.OAK_PLANKS, 8);
        personalBoards.set(DataComponentTypes.CUSTOM_NAME, Text.literal("kept boards"));
        seller.setStack(1, personalBoards);
        var result = EmeraldInventoryTrade.tradeOakPlanks(buyer, seller, 4, 3);
        assertTrue(result.traded()); assertEquals(4, result.oakPlanks()); assertEquals(3, result.emeralds());
        assertEquals(0, buyer.count(Items.EMERALD)); assertEquals(3, seller.count(Items.EMERALD));
        assertEquals(4, buyer.count(Items.OAK_PLANKS)); assertTrue(ItemStack.areEqual(personalBoards, seller.getStack(1)));
        buyer.setStack(0, new ItemStack(Items.EMERALD, 1));
        var beforeBuyer = buyer.toNbtList(lookup).copy(); var beforeSeller = seller.toNbtList(lookup).copy();
        assertEquals("insufficient-oak-planks", EmeraldInventoryTrade.tradeOakPlanks(buyer, seller, 1, 1).reason());
        assertEquals("invalid-amount", EmeraldInventoryTrade.tradeOakPlanks(buyer, seller, 9, 1).reason());
        assertEquals("invalid-amount", EmeraldInventoryTrade.tradeOakPlanks(buyer, seller, 1, 129).reason());
        assertEquals(beforeBuyer, buyer.toNbtList(lookup)); assertEquals(beforeSeller, seller.toNbtList(lookup));

        // An otherwise full pair can exchange the last outgoing stacks, just like existing food sales.
        var fullBuyer = new SimpleInventory(1); var fullSeller = new SimpleInventory(1);
        fullBuyer.setStack(0, new ItemStack(Items.EMERALD, 2)); fullSeller.setStack(0, new ItemStack(Items.OAK_PLANKS, 4));
        assertTrue(EmeraldInventoryTrade.tradeOakPlanks(fullBuyer, fullSeller, 4, 2).traded());
        assertEquals(4, fullBuyer.count(Items.OAK_PLANKS)); assertEquals(2, fullSeller.count(Items.EMERALD));
    }
    void ordinarySavedPaymentBindsWoodWithoutReclassifyingFood() {
        var buyer = UUID.randomUUID(); var seller = UUID.randomUUID(); var request = UUID.randomUUID();
        var state = new EmeraldPaymentState();
        var payment = new EmeraldPaymentState.Payment(request, buyer, seller, 3, 100, false, 0, 4);
        assertFalse(state.check(payment, 100)); state.record(payment);
        var saved = state.writeNbt(new NbtCompound(), lookup);
        var row = saved.getList("recent", 10).getCompound(0);
        assertEquals(4, row.getInt("oakPlanks")); assertFalse(row.contains("carrots"));
        var restored = EmeraldPaymentState.fromNbt(saved.copy(), lookup);
        assertTrue(restored.check(payment, 101));
        assertEquals(new EmeraldPaymentState.Totals(0, 3), restored.totals(buyer));
        assertEquals(new EmeraldPaymentState.Totals(3, 0), restored.totals(seller));
        assertThrows(IllegalArgumentException.class, () -> restored.check(
                new EmeraldPaymentState.Payment(request, buyer, seller, 3, 100, false, 0, 3), 101));
        assertThrows(IllegalArgumentException.class, () -> restored.check(
                new EmeraldPaymentState.Payment(request, buyer, seller, 3, 100, false, 4), 101));
        assertThrows(IllegalArgumentException.class, () -> new EmeraldPaymentState.Payment(request, buyer, seller, 3, 100, false, 1, 4));
        assertThrows(IllegalArgumentException.class, () -> new EmeraldPaymentState.Payment(request, buyer, seller, 3, 100, true, 0, 4));
        assertThrows(IllegalArgumentException.class, () -> new EmeraldPaymentState.Payment(request, buyer, seller, 3, 100, false, 0, 9));

        var legacy = new EmeraldPaymentState();
        var cash = new EmeraldPaymentState.Payment(UUID.randomUUID(), buyer, seller, 1, 100);
        var internal = new EmeraldPaymentState.Payment(UUID.randomUUID(), buyer, seller, 1, 100, true);
        var food = new EmeraldPaymentState.Payment(UUID.randomUUID(), buyer, seller, 1, 100, false, 2);
        assertEquals(0, cash.oakPlanks()); assertEquals(0, internal.oakPlanks()); assertEquals(0, food.oakPlanks());
        legacy.record(food); var oldNbt = legacy.writeNbt(new NbtCompound(), lookup);
        assertFalse(oldNbt.getList("recent", 10).getCompound(0).contains("oakPlanks"));
        assertTrue(EmeraldPaymentState.fromNbt(oldNbt, lookup).check(food, 101));
        var badType = saved.copy(); badType.getList("recent", 10).getCompound(0).putString("oakPlanks", "4");
        assertThrows(IllegalArgumentException.class, () -> EmeraldPaymentState.fromNbt(badType, lookup));
        var badRange = saved.copy(); badRange.getList("recent", 10).getCompound(0).putInt("oakPlanks", -1);
        assertThrows(IllegalArgumentException.class, () -> EmeraldPaymentState.fromNbt(badRange, lookup));
    }
}
