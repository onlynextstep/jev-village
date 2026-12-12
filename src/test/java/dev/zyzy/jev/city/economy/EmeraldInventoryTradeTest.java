package dev.zyzy.jev.city.economy;

import dev.zyzy.jev.city.durability.FoodInventoryGuard;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.BuiltinRegistries;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.text.Text;
import org.junit.jupiter.api.Test;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class EmeraldInventoryTradeTest {
    @Test void treasuryBuysOrdinaryPrivateCarrotsWithoutSpendingOwedWagesAndRetainsSaleAcrossSave() throws Throwable {run("treasuryBuysOrdinaryPrivateCarrotsWithoutSpendingOwedWagesAndRetainsSaleAcrossSave");}
    @Test void companyProcurementKeepsPhysicalOwnershipReservedWagesAndOrdinarySave() throws Throwable { run("companyProcurementKeepsPhysicalOwnershipReservedWagesAndOrdinarySave"); }
    @Test void explicitPublicGrantMovesOnlyRealFoodAndRejectsMissingStockOrCapacity() throws Throwable { run("explicitPublicGrantMovesOnlyRealFoodAndRejectsMissingStockOrCapacity"); }
    private void run(String method) throws Throwable { EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldInventoryTradeChecks", method); }
    @Test void realBatchExchangePreservesMoneyGoodsComponentsAndOtherItems() throws Throwable { run("realBatchExchangePreservesMoneyGoodsComponentsAndOtherItems"); }
    @Test void outgoingGoodsAndMoneyFreeIncomingCapacity() throws Throwable { run("outgoingGoodsAndMoneyFreeIncomingCapacity"); }
    @Test void commonFailuresNeverDeductOnlyOneLeg() throws Throwable { run("commonFailuresNeverDeductOnlyOneLeg"); }
    @Test void ordinaryExecutionFailureRestoresBothInventories() throws Throwable { run("ordinaryExecutionFailureRestoresBothInventories"); }
    @Test void savedTradeIdsBindGoodsAndKeepOldPaymentsCompatible() throws Throwable { run("savedTradeIdsBindGoodsAndKeepOldPaymentsCompatible"); }
}

class EmeraldInventoryTradeChecks {
    private static RegistryWrapper.WrapperLookup lookup;
    static void initializeRegistries() { SharedConstants.createGameVersion(); Bootstrap.initialize(); lookup = BuiltinRegistries.createWrapperLookup(); }
    void treasuryBuysOrdinaryPrivateCarrotsWithoutSpendingOwedWagesAndRetainsSaleAcrossSave(){
        var treasury=new SimpleInventory(27);var personal=new SimpleInventory(8);
        treasury.setStack(0,new ItemStack(Items.EMERALD,10));personal.setStack(0,new ItemStack(Items.CARROT,8));
        personal.setStack(1,named(Items.CARROT,2,"private customized food"));
        var payments=new EmeraldPaymentState();var treasuryAccount=UUID.randomUUID();var wallet=UUID.randomUUID();var id=UUID.randomUUID();
        var publicBefore=treasury.toNbtList(lookup).copy();var privateBefore=personal.toNbtList(lookup).copy();
        assertThrows(IllegalStateException.class,()->EmeraldTreasuryPurchaseService.purchase(payments,treasuryAccount,wallet,treasury,personal,9,3,2,id,280));
        assertEquals(publicBefore,treasury.toNbtList(lookup));assertEquals(privateBefore,personal.toNbtList(lookup));
        assertEquals("traded",EmeraldTreasuryPurchaseService.purchase(payments,treasuryAccount,wallet,treasury,personal,4,3,2,id,280).get("status"));
        assertEquals(8,treasury.count(Items.EMERALD));assertEquals(2,personal.count(Items.EMERALD));
        assertEquals(3,EmeraldLaborCargo.defaultCarrots(treasury));assertEquals(5,EmeraldLaborCargo.defaultCarrots(personal));
        assertEquals(2,countNamed(personal,Items.CARROT,"private customized food"));
        var restored=EmeraldPaymentState.fromNbt(payments.writeNbt(new NbtCompound(),lookup),lookup);
        assertEquals(new EmeraldPaymentState.Totals(2,0),restored.totals(wallet));assertEquals(new EmeraldPaymentState.Totals(0,2),restored.totals(treasuryAccount));
        assertEquals("duplicate",EmeraldTreasuryPurchaseService.purchase(restored,treasuryAccount,wallet,treasury,personal,4,3,2,id,280).get("status"));
        assertEquals(2,personal.count(Items.EMERALD));assertEquals(3,treasury.count(Items.CARROT));
        UUID city=UUID.randomUUID(),seller=UUID.randomUUID(),chief=UUID.randomUUID(),terms=UUID.randomUUID(),request=UUID.randomUUID();
        var economy=new EmeraldEconomyState();economy.recordPublicPurchase(new EmeraldEconomyState.PublicCarrotPurchase(city,terms,id,seller,chief,280,3,2,java.util.List.of(request),7));
        var saved=EmeraldEconomyState.fromNbt(economy.writeNbt(new NbtCompound(),lookup),lookup);
        assertEquals(economy.publicPurchases(city),saved.publicPurchases(city));
        var receipt=saved.publicPurchases(city).getFirst();assertEquals("PUBLIC_CARROT_PURCHASE",receipt.get("operation"));assertEquals(id.toString(),receipt.get("paymentId"));
        assertEquals(terms.toString(),receipt.get("termsId"));assertEquals("SALE_NOT_WAGE",receipt.get("incomeMeaning"));
    }
    void companyProcurementKeepsPhysicalOwnershipReservedWagesAndOrdinarySave(){
        var id=UUID.randomUUID();var owner=UUID.randomUUID();var city=UUID.randomUUID();
        var company=new SimpleInventory(27);var treasury=new SimpleInventory(27);var personal=new SimpleInventory(8);
        company.setStack(0,new ItemStack(Items.EMERALD,10));treasury.setStack(0,named(Items.CARROT,2,"public custom food"));treasury.setStack(1,new ItemStack(Items.CARROT,8));
        personal.setStack(0,new ItemStack(Items.EMERALD,7));personal.setStack(1,new ItemStack(Items.CARROT,1));var privateBefore=personal.toNbtList(lookup).copy();
        var enterprises=new EmeraldEnterpriseState(UUID.randomUUID());var a=new net.minecraft.util.math.BlockPos(0,64,0);var b=a.add(6,0,0);
        enterprises.register(new EmeraldEnterpriseState.Enterprise(id,city,owner,owner,a,a.add(1,0,0),java.util.List.of(a.add(2,0,0)),true,1));var payments=new EmeraldPaymentState();
        assertTrue(EmeraldPublicProcurement.atBoth(net.minecraft.util.math.Vec3d.ofCenter(a).add(3,0,0),a,b));
        assertFalse(EmeraldPublicProcurement.atBoth(net.minecraft.util.math.Vec3d.ofCenter(a),a,b),"Barrels six apart do not make the actor near both");
        assertFalse(EmeraldPublicProcurement.atBoth(net.minecraft.util.math.Vec3d.ofCenter(a),a,a));
        assertFalse(EmeraldPublicProcurement.choices(company,treasury,9,3,2).containsKey("BUY"));
        var request=UUID.randomUUID();var unchanged=company.toNbtList(lookup).copy();
        assertThrows(IllegalStateException.class,()->EmeraldPublicProcurement.purchase(enterprises,id,payments,id,city,company,treasury,9,3,2,request,50));
        assertEquals(unchanged,company.toNbtList(lookup));assertEquals(0,enterprises.stats(id).purchases());
        assertTrue(EmeraldPublicProcurement.choices(company,treasury,4,3,2).containsKey("BUY"));
        assertEquals("traded",EmeraldPublicProcurement.purchase(enterprises,id,payments,id,city,company,treasury,4,3,2,request,50).get("status"));
        assertEquals(8,company.count(Items.EMERALD));assertEquals(2,treasury.count(Items.EMERALD));assertEquals(3,EmeraldLaborCargo.defaultCarrots(company));
        assertEquals(5,EmeraldLaborCargo.defaultCarrots(treasury));assertEquals(2,countNamed(treasury,Items.CARROT,"public custom food"));assertEquals(privateBefore,personal.toNbtList(lookup));
        assertTrue(EmeraldLaborCargo.seedSlot(company)>=0);assertEquals(2,enterprises.stats(id).purchases());assertEquals(0,enterprises.stats(id).grossProduced());
        var restored=EmeraldEnterpriseState.fromNbt(enterprises.writeNbt(new NbtCompound(),lookup),lookup);var savedPayments=EmeraldPaymentState.fromNbt(payments.writeNbt(new NbtCompound(),lookup),lookup);
        assertEquals("duplicate",EmeraldPublicProcurement.purchase(restored,id,savedPayments,id,city,company,treasury,4,3,2,request,50).get("status"));assertEquals(2,restored.stats(id).purchases());assertEquals(3,company.count(Items.CARROT));
        var market=new EmeraldEconomyState();market.recordFeedback(city,10,3,2,"DECLINE");
        var beforeTerms=EmeraldPublicProcurement.factKey("same-company-public-facts",market.marketFeedback(city));
        market.recordFeedback(city,20,3,4,"DECLINE");
        assertNotEquals(beforeTerms,EmeraldPublicProcurement.factKey("same-company-public-facts",market.marketFeedback(city)),"Actual visible changed public batch terms permit a new independent ASK without any settlement or asset change");
        var changedTerms=EmeraldPublicProcurement.factKey("same-company-public-facts",market.marketFeedback(city));
        for(int i=0;i<10;i++)market.recordFeedback(city,30+i,3,4,"WAIT");
        market.recordFeedback(UUID.randomUUID(),50,3,99,"DECLINE");
        market.recordFeedback(city,51,3,99,"WAIT",EmeraldEconomyState.TermsOrigin.UNKNOWN);
        assertEquals(changedTerms,EmeraldPublicProcurement.factKey("same-company-public-facts",market.marketFeedback(city)),"Same price WAIT, elapsed ticks, retained-window eviction and unknown or other-city terms do not manufacture a fresh opportunity");
        var otherCity=UUID.randomUUID();for(int i=0;i<64;i++)market.recordFeedback(otherCity,100+i,3,5,"WAIT");
        assertTrue(market.marketFeedback(city).isEmpty(),"Actual global retention removed every known local quote");
        assertEquals(changedTerms,EmeraldPublicProcurement.factKey("same-company-public-facts",market.marketFeedback(city),changedTerms),"Losing retained observations is not a new economic term or permission to repeat ASK");
        var brain=new EmeraldEnterpriseBrainState();brain.procurementFacts(id,changedTerms);var n=brain.writeNbt(new NbtCompound(),null);
        var savedFacts=EmeraldEnterpriseBrainState.fromNbt(n,null).procurementFacts(id);assertEquals(changedTerms,savedFacts);
        assertEquals(savedFacts,EmeraldPublicProcurement.factKey("same-company-public-facts",market.marketFeedback(city),savedFacts),"Normal save retains comparison facts without restoring a quote");
        market.recordFeedback(city,170,3,6,"DECLINE");assertNotEquals(savedFacts,EmeraldPublicProcurement.factKey("same-company-public-facts",market.marketFeedback(city),savedFacts),"A new known public price still allows independent reconsideration");
        n.remove("procurementFacts");assertNull(EmeraldEnterpriseBrainState.fromNbt(n,null).procurementFacts(id));
        assertFalse(new EmeraldPublicProcurement().active(),"No pending/BUY restored from ordinary facts");
        assertFalse(EmeraldPublicProcurement.within(0,301,0,1,300,15));assertFalse(EmeraldPublicProcurement.within(0,20,0,java.util.concurrent.TimeUnit.SECONDS.toNanos(16),300,15));
    }
    private ItemStack named(Item item, int count, String name) {
        var stack = new ItemStack(item, count); stack.set(DataComponentTypes.CUSTOM_NAME, Text.literal(name)); return stack;
    }
    private int countNamed(SimpleInventory inventory, Item item, String name) {
        int count = 0;
        for (int slot = 0; slot < inventory.size(); slot++) {
            var stack = inventory.getStack(slot);
            if (stack.isOf(item) && Text.literal(name).equals(stack.get(DataComponentTypes.CUSTOM_NAME))) count += stack.getCount();
        }
        return count;
    }
    void explicitPublicGrantMovesOnlyRealFoodAndRejectsMissingStockOrCapacity() {
        var store=new SimpleInventory(27);var resident=new SimpleInventory(8);
        store.setStack(0,named(Items.CARROT,7,"Public harvest"));store.setStack(1,new ItemStack(Items.EMERALD,24));
        resident.setStack(0,new ItemStack(Items.EMERALD,4));resident.setStack(1,new ItemStack(Items.CARROT,1));
        var grant=EmeraldInventoryTrade.grant(resident,store,3);
        assertTrue(grant.delivered());assertEquals(3,grant.carrots());assertEquals(4,store.count(Items.CARROT));assertEquals(4,resident.count(Items.CARROT));
        assertEquals(24,store.count(Items.EMERALD));assertEquals(4,resident.count(Items.EMERALD));assertEquals(3,countNamed(resident,Items.CARROT,"Public harvest"));
        var before=store.toNbtList(lookup).copy();assertFalse(EmeraldInventoryTrade.grant(resident,store,5).delivered());assertEquals(before,store.toNbtList(lookup));
        for(int i=0;i<8;i++)resident.setStack(i,new ItemStack(Items.DIAMOND,64));
        assertFalse(EmeraldInventoryTrade.grant(resident,store,1).delivered());assertEquals(before,store.toNbtList(lookup));
        assertFalse(EmeraldInventoryTrade.grant(resident,store,0).delivered());assertFalse(EmeraldInventoryTrade.grant(resident,store,65).delivered());
        assertFalse(EmeraldInventoryTrade.trade(resident,store,1,0).traded(),"A grant never relaxes positive-price sales");
        var state=new EmeraldLaborState();var city=UUID.randomUUID();state.enable(city,true);
        var receiver=new SimpleInventory(8);receiver.setStack(0,new ItemStack(Items.EMERALD,4));
        var receipt=new EmeraldLaborState.FoodGrant(UUID.randomUUID(),city,UUID.randomUUID(),UUID.randomUUID(),2,100,"DELIVERED");
        assertTrue(EmeraldPublicFoodGrant.deliver(state,receipt,receiver,store).delivered());
        assertEquals(2,receiver.count(Items.CARROT));assertEquals(2,store.count(Items.CARROT));
        var reload=EmeraldLaborState.fromNbt(state.writeNbt(new NbtCompound(),lookup),lookup);reload.resumed();
        assertEquals(java.util.List.of(receipt),reload.grants(city));
        assertTrue(EmeraldPublicFoodGrant.deliver(reload,receipt,receiver,store).duplicate());
        assertEquals(2,receiver.count(Items.CARROT));assertEquals(2,store.count(Items.CARROT));
        assertEquals(4,receiver.count(Items.EMERALD));assertEquals(24,store.count(Items.EMERALD));
        assertEquals(0,reload.contracts().size(),"Terminal GRANT history restores no work or travel permission");
        assertEquals("GRANT",reload.grant(receipt.id()).publicView().get("operation"));
        assertFalse(reload.grant(receipt.id()).publicView().containsKey("walletEmeralds"));
    }
    void realBatchExchangePreservesMoneyGoodsComponentsAndOtherItems() {
        var buyer = new SimpleInventory(8); var seller = new SimpleInventory(8);
        buyer.setStack(0, named(Items.EMERALD, 3, "A")); buyer.setStack(1, named(Items.EMERALD, 4, "B"));
        buyer.setStack(2, new ItemStack(Items.CARROT, 2)); buyer.setStack(7, new ItemStack(Items.DIAMOND, 1));
        seller.setStack(0, named(Items.CARROT, 6, "Harvest A")); seller.setStack(1, named(Items.CARROT, 5, "Harvest B"));
        seller.setStack(2, named(Items.EMERALD, 60, "A")); seller.setStack(7, new ItemStack(Items.IRON_INGOT, 12));
        var result = EmeraldInventoryTrade.trade(buyer, seller, 8, 5);
        assertTrue(result.traded()); assertEquals(8, result.carrots()); assertEquals(5, result.emeralds());
        assertEquals(2, buyer.count(Items.EMERALD)); assertEquals(65, seller.count(Items.EMERALD));
        assertEquals(10, buyer.count(Items.CARROT)); assertEquals(3, seller.count(Items.CARROT));
        assertEquals(0, countNamed(buyer, Items.EMERALD, "A")); assertEquals(2, countNamed(buyer, Items.EMERALD, "B"));
        assertEquals(63, countNamed(seller, Items.EMERALD, "A")); assertEquals(2, countNamed(seller, Items.EMERALD, "B"));
        assertEquals(6, countNamed(buyer, Items.CARROT, "Harvest A")); assertEquals(2, countNamed(buyer, Items.CARROT, "Harvest B"));
        assertEquals(3, countNamed(seller, Items.CARROT, "Harvest B"));
        assertEquals(1, buyer.count(Items.DIAMOND)); assertEquals(12, seller.count(Items.IRON_INGOT));
    }
    void outgoingGoodsAndMoneyFreeIncomingCapacity() {
        var buyer = new SimpleInventory(8); var seller = new SimpleInventory(8);
        for (int slot = 0; slot < 8; slot++) {
            buyer.setStack(slot, new ItemStack(Items.IRON_INGOT, 64)); seller.setStack(slot, new ItemStack(Items.DIAMOND, 64));
        }
        buyer.setStack(0, new ItemStack(Items.EMERALD, 3)); seller.setStack(0, new ItemStack(Items.CARROT, 8));
        assertTrue(EmeraldInventoryTrade.trade(buyer, seller, 8, 3).traded());
        assertEquals(8, buyer.count(Items.CARROT)); assertEquals(3, seller.count(Items.EMERALD));
        assertEquals(448, buyer.count(Items.IRON_INGOT)); assertEquals(448, seller.count(Items.DIAMOND));
    }
    void commonFailuresNeverDeductOnlyOneLeg() {
        var buyer = new SimpleInventory(8); var seller = new SimpleInventory(8);
        buyer.setStack(0, new ItemStack(Items.EMERALD, 3)); seller.setStack(0, new ItemStack(Items.CARROT, 8));
        for (int slot = 1; slot < 8; slot++) seller.setStack(slot, new ItemStack(Items.IRON_INGOT, 64));
        var buyerBefore = buyer.toNbtList(lookup).copy(); var sellerBefore = seller.toNbtList(lookup).copy();
        assertEquals("insufficient-emeralds", EmeraldInventoryTrade.trade(buyer, seller, 1, 4).reason());
        assertEquals("insufficient-carrots", EmeraldInventoryTrade.trade(buyer, seller, 9, 1).reason());
        assertEquals("insufficient-capacity", EmeraldInventoryTrade.trade(buyer, seller, 1, 3).reason());
        assertEquals("invalid-amount", EmeraldInventoryTrade.trade(buyer, seller, -1, 1).reason());
        assertEquals("invalid-amount", EmeraldInventoryTrade.trade(buyer, seller, 1, 0).reason());
        assertEquals("invalid-inventory", EmeraldInventoryTrade.trade(buyer, buyer, 1, 1).reason());
        try (var lease = FoodInventoryGuard.acquire(UUID.randomUUID(), UUID.randomUUID(), seller)) {
            assertEquals("inventory-busy", EmeraldInventoryTrade.trade(buyer, seller, 8, 3).reason());
        }
        assertEquals(buyerBefore, buyer.toNbtList(lookup)); assertEquals(sellerBefore, seller.toNbtList(lookup));
    }
    void ordinaryExecutionFailureRestoresBothInventories() {
        var buyer = new SimpleInventory(8); var seller = new FailsOnceInventory();
        buyer.setStack(0, named(Items.EMERALD, 3, "Coin")); seller.setStack(0, named(Items.CARROT, 8, "Harvest"));
        var buyerBefore = buyer.toNbtList(lookup).copy(); var sellerBefore = seller.toNbtList(lookup).copy();
        seller.fail = true;
        assertThrows(IllegalStateException.class, () -> EmeraldInventoryTrade.trade(buyer, seller, 8, 3));
        assertEquals(buyerBefore, buyer.toNbtList(lookup)); assertEquals(sellerBefore, seller.toNbtList(lookup));
    }
    void savedTradeIdsBindGoodsAndKeepOldPaymentsCompatible() {
        UUID buyer = UUID.randomUUID(), seller = UUID.randomUUID(), request = UUID.randomUUID();
        var state = new EmeraldPaymentState();
        var trade = new EmeraldPaymentState.Payment(request, buyer, seller, 3, 100, false, 8);
        assertFalse(state.check(trade, 100)); state.record(trade);
        var saved = state.writeNbt(new NbtCompound(), lookup);
        assertEquals(8, saved.getList("recent", 10).getCompound(0).getInt("carrots"));
        var reloaded = EmeraldPaymentState.fromNbt(saved, lookup); assertTrue(reloaded.check(trade, 101));
        var altered = new EmeraldPaymentState.Payment(request, buyer, seller, 3, 100, false, 7);
        assertEquals("economy-request-id-conflict", assertThrows(IllegalArgumentException.class, () -> reloaded.check(altered, 101)).getMessage());
        assertEquals(new EmeraldPaymentState.Totals(0, 3), reloaded.totals(buyer));
        assertEquals(new EmeraldPaymentState.Totals(3, 0), reloaded.totals(seller));
        var old = new EmeraldPaymentState.Payment(UUID.randomUUID(), seller, buyer, 1, 101);
        assertEquals(0, old.carrots()); assertFalse(reloaded.check(old, 101)); reloaded.record(old);
        var withOld = reloaded.writeNbt(new NbtCompound(), lookup);
        assertFalse(withOld.getList("recent", 10).getCompound(1).contains("carrots"));
        var restored = EmeraldPaymentState.fromNbt(withOld, lookup); assertTrue(restored.check(old, 102));
        assertEquals("economy-request-id-conflict", assertThrows(IllegalArgumentException.class, () -> restored.check(
                new EmeraldPaymentState.Payment(old.requestId(), seller, buyer, 1, 101, false, 1), 102)).getMessage());
    }
    private static final class FailsOnceInventory extends SimpleInventory {
        boolean fail;
        FailsOnceInventory() { super(8); }
        @Override public void setStack(int slot, ItemStack stack) {
            super.setStack(slot, stack);
            if (fail) { fail = false; throw new IllegalStateException("one ordinary trade execution failure"); }
        }
    }
}
