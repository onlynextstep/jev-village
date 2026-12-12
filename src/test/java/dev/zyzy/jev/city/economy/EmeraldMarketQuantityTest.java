package dev.zyzy.jev.city.economy;

import java.util.Set;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.BuiltinRegistries;
import net.minecraft.registry.RegistryWrapper;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class EmeraldMarketQuantityTest {
    private void run(String method) throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldMarketQuantityChecks",method);
    }
    @Test void realWalletCandidatesKeepOldCounterAndRequireQuantityBudget() throws Throwable {
        run("realWalletCandidatesKeepOldCounterAndRequireQuantityBudget");
    }
    @Test void partialBatchCapacityFindsExecutableSamePriceAndDoesNotMoveAssetsBeforeConsent() throws Throwable {
        run("partialBatchCapacityFindsExecutableSamePriceAndDoesNotMoveAssetsBeforeConsent");
    }
}

class EmeraldMarketQuantityChecks {
    private static RegistryWrapper.WrapperLookup lookup;
    static void initializeRegistries() {
        SharedConstants.createGameVersion();Bootstrap.initialize();lookup=BuiltinRegistries.createWrapperLookup();
    }
    void realWalletCandidatesKeepOldCounterAndRequireQuantityBudget() {
        var buyer=new SimpleInventory(8);var seller=new SimpleInventory(8);
        buyer.setStack(0,new ItemStack(Items.EMERALD,32));seller.setStack(0,new ItemStack(Items.CARROT,61));
        var buyerBefore=buyer.toNbtList(lookup).copy();var sellerBefore=seller.toNbtList(lookup).copy();
        var four=EmeraldMarketService.buyerOptions(buyer,seller,61,61,4);
        assertFalse(four.choices().containsKey("ACCEPT"));
        assertTrue(four.choices().containsKey("COUNTER"));assertTrue(four.choices().containsKey("COUNTER_QUANTITY"));
        assertEquals(60,four.smallerLots().size());assertTrue(four.smallerLots().containsKey("BID_LOT_1"));
        assertTrue(four.smallerLots().containsKey("BID_LOT_60"));assertFalse(four.smallerLots().containsKey("BID_LOT_61"));
        assertTrue(four.bids().containsKey("BID_32"));assertFalse(four.bids().containsKey("BID_33"));
        var three=EmeraldMarketService.buyerOptions(buyer,seller,61,61,3);
        assertTrue(three.choices().containsKey("COUNTER"));assertFalse(three.choices().containsKey("COUNTER_QUANTITY"));
        assertEquals(Set.of("WAIT","DECLINE"),EmeraldMarketService.buyerOptions(buyer,seller,61,61,2).choices().keySet());
        assertEquals(buyerBefore,buyer.toNbtList(lookup));assertEquals(sellerBefore,seller.toNbtList(lookup));

        buyer.setStack(0,new ItemStack(Items.EMERALD,64));
        var original=EmeraldMarketService.counterPriceChoices(buyer,seller,61,61,false);
        var smaller=EmeraldMarketService.counterPriceChoices(buyer,seller,1,61,true);
        assertEquals(60,original.size());assertFalse(original.containsKey("BID_61"));
        assertEquals(61,smaller.size());assertTrue(smaller.containsKey("BID_61"));assertFalse(smaller.containsKey("BID_62"));
        assertTrue(EmeraldMarketService.buyerOptions(buyer,seller,61,61,1).choices().containsKey("ACCEPT"),
                "direct acceptance remains usable without the extra negotiation budget");
        assertTrue(EmeraldMarketService.quantityChoices(buyer,seller,1,61).isEmpty());
        buyer.setStack(0,ItemStack.EMPTY);
        var broke=EmeraldMarketService.buyerOptions(buyer,seller,61,61,4);
        assertEquals(Set.of("WAIT","DECLINE"),broke.choices().keySet());assertTrue(broke.smallerLots().isEmpty());
    }
    void partialBatchCapacityFindsExecutableSamePriceAndDoesNotMoveAssetsBeforeConsent() {
        var buyer=new SimpleInventory(8);var seller=new SimpleInventory(8);
        for(int slot=0;slot<8;slot++) {
            buyer.setStack(slot,new ItemStack(Items.IRON_INGOT,64));seller.setStack(slot,new ItemStack(Items.DIAMOND,64));
        }
        buyer.setStack(0,new ItemStack(Items.EMERALD,32));seller.setStack(0,new ItemStack(Items.CARROT,61));
        assertTrue(EmeraldMarketService.quantityChoices(buyer,seller,61,32).isEmpty(),
                "selling less than the only carrot stack cannot free a full seller's receiving slot");
        seller.setStack(1,new ItemStack(Items.EMERALD,1));
        var buyerBefore=buyer.toNbtList(lookup).copy();var sellerBefore=seller.toNbtList(lookup).copy();
        var options=EmeraldMarketService.buyerOptions(buyer,seller,61,32,4);
        assertTrue(options.choices().containsKey("COUNTER_QUANTITY"));assertFalse(options.choices().containsKey("COUNTER"));
        assertTrue(options.smallerLots().containsKey("BID_LOT_1"));assertTrue(options.smallerLots().containsKey("BID_LOT_60"));
        var prices=EmeraldMarketService.counterPriceChoices(buyer,seller,1,32,true);
        assertEquals(Set.of("BID_32"),prices.keySet(),"full buyer must spend the whole stack to free incoming capacity");
        assertEquals(buyerBefore,buyer.toNbtList(lookup));assertEquals(sellerBefore,seller.toNbtList(lookup));
        assertTrue(EmeraldInventoryTrade.trade(buyer,seller,1,32).traded());
        assertEquals(0,buyer.count(Items.EMERALD));assertEquals(1,buyer.count(Items.CARROT));
        assertEquals(33,seller.count(Items.EMERALD));assertEquals(60,seller.count(Items.CARROT));
    }
}
