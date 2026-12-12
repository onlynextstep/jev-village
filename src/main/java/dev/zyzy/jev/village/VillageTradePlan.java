package dev.zyzy.jev.village;

import net.minecraft.block.entity.BarrelBlockEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.village.TradeOffer;
import net.minecraft.village.VillagerProfession;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Quotes vanilla offers against a registered barrel; never executes a trade. */
public final class VillageTradePlan {
    private VillageTradePlan() { }

    public record Quote(UUID merchant, VillagerProfession profession, int offerIndex, ItemStack buy,
                        ItemStack secondBuy, ItemStack sell, int stock, int secondStock, int unionStock, int uses) {
        public Quote {
            buy = buy.copy();
            secondBuy = secondBuy.copy();
            sell = sell.copy();
        }
    }

    public record Stock(int first, int second, int union) { }

    public static List<Quote> quotes(ServerWorld world, BlockPos store, List<VillagerEntity> merchants) {
        if (!world.isChunkLoaded(store)
                || !(world.getBlockEntity(store) instanceof BarrelBlockEntity barrel)
                || barrel.getLootTable() != null) return List.of();
        List<Quote> result = new ArrayList<>();
        for (VillagerEntity merchant : merchants) {
            var offers = merchant.getOffers();
            for (int i = 0; i < offers.size() && result.size() < 8; i++) {
                TradeOffer offer = offers.get(i);
                if (offer.isDisabled()) continue;
                ItemStack buy = offer.getDisplayedFirstBuyItem();
                ItemStack secondBuy = offer.getDisplayedSecondBuyItem();
                ItemStack sell = offer.getSellItem();
                if (buy.isEmpty() || sell.isEmpty() || buy.getCount() > 64
                        || secondBuy.getCount() > 64) continue;
                Stock stock = stock(barrel, offer);
                if (sufficient(stock, buy, secondBuy) && VillageTradeReceipt.compatible(barrel, offer))
                    result.add(new Quote(merchant.getUuid(), merchant.getVillagerData().getProfession(),
                            i, buy, secondBuy, sell, stock.first(), stock.second(), stock.union(), offer.getUses()));
            }
            if (result.size() >= 8) break;
        }
        return List.copyOf(result);
    }

    public static boolean stillValid(ServerWorld world, BlockPos store, VillagerEntity merchant, Quote quote) {
        if (!world.isChunkLoaded(store)
                || !(world.getBlockEntity(store) instanceof BarrelBlockEntity barrel)
                || barrel.getLootTable() != null) return false;
        return quoteIntact(merchant, quote)
                && sufficient(stock(barrel, merchant.getOffers().get(quote.offerIndex())),
                        quote.buy(), quote.secondBuy());
    }

    public static boolean quoteIntact(VillagerEntity merchant, Quote quote) {
        if (!merchant.isAlive() || merchant.isRemoved()
                || merchant.getVillagerData().getProfession() != quote.profession()) return false;
        var offers = merchant.getOffers();
        if (quote.offerIndex() < 0 || quote.offerIndex() >= offers.size()) return false;
        TradeOffer offer = offers.get(quote.offerIndex());
        return !offer.isDisabled()
                && offer.getUses() == quote.uses()
                && ItemStack.areItemsAndComponentsEqual(offer.getDisplayedFirstBuyItem(), quote.buy())
                && offer.getDisplayedFirstBuyItem().getCount() == quote.buy().getCount()
                && ItemStack.areItemsAndComponentsEqual(offer.getDisplayedSecondBuyItem(), quote.secondBuy())
                && offer.getDisplayedSecondBuyItem().getCount() == quote.secondBuy().getCount()
                && ItemStack.areItemsAndComponentsEqual(offer.getSellItem(), quote.sell())
                && offer.getSellItem().getCount() == quote.sell().getCount();
    }

    public static Stock currentStock(ServerWorld world, BlockPos store, TradeOffer offer) {
        if (!world.isChunkLoaded(store)
                || !(world.getBlockEntity(store) instanceof BarrelBlockEntity barrel)
                || barrel.getLootTable() != null) return null;
        return stock(barrel, offer);
    }

    private static boolean sufficient(Stock stock, ItemStack first, ItemStack second) {
        int secondCount = second.isEmpty() ? 0 : second.getCount();
        return stock.first() >= first.getCount() && stock.second() >= secondCount
                && stock.union() >= first.getCount() + secondCount;
    }

    private static Stock stock(BarrelBlockEntity barrel, TradeOffer offer) {
        int first = 0, second = 0, union = 0;
        for (int slot = 0; slot < barrel.size(); slot++) {
            ItemStack stack = barrel.getStack(slot);
            boolean firstMatch = offer.getFirstBuyItem().matches(stack);
            boolean secondMatch = offer.getSecondBuyItem().isPresent()
                    && offer.getSecondBuyItem().get().matches(stack);
            if (firstMatch) first += stack.getCount();
            if (secondMatch) second += stack.getCount();
            if (firstMatch || secondMatch) union += stack.getCount();
        }
        return new Stock(first, second, union);
    }
}
