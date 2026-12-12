package dev.zyzy.jev.city.economy;

import java.util.Map;
import java.util.UUID;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.World;
import static dev.zyzy.jev.city.economy.EmeraldAccountRegistryState.*;

/** Ordinary server-thread settlement after both original residents approved the same batch. */
public final class EmeraldTradeService {
    private EmeraldTradeService() { }
    public static Map<String, Object> trade(ServerWorld world, UUID buyerOwner, UUID sellerOwner,
            UUID buyerAccount, UUID sellerAccount, int carrots, int price, UUID requestId, long requestedTick) {
        if (!world.getServer().isOnThread() || !world.getRegistryKey().equals(World.OVERWORLD))
            throw new IllegalStateException("economy-overworld-server-thread-required");
        var registry = EmeraldAccountRegistryState.lookup(world);
        if (registry == null || !registry.writable()) throw new IllegalStateException("economy-not-initialized");
        var buyer = registry.account(buyerAccount); var seller = registry.account(sellerAccount);
        if (buyer == null || seller == null) throw new IllegalArgumentException("economy-account-not-found");
        if (buyer.kind() != Kind.PERSONAL || seller.kind() != Kind.PERSONAL)
            throw new IllegalArgumentException("economy-personal-trade-required");
        if (!buyer.ownerId().equals(buyerOwner) || !seller.ownerId().equals(sellerOwner))
            throw new IllegalArgumentException("economy-not-account-owner");
        if (buyerOwner.equals(sellerOwner)) throw new IllegalArgumentException("economy-distinct-traders-required");
        if (!buyer.cityId().equals(seller.cityId())) throw new IllegalArgumentException("economy-same-city-required");
        if (carrots <= 0 || price <= 0) throw new IllegalArgumentException("economy-invalid-amount");
        var payment = new EmeraldPaymentState.Payment(requestId, buyerAccount, sellerAccount, price, requestedTick, false, carrots);
        var history = EmeraldPaymentState.get(world);
        if (history.check(payment, world.getTime()))
            return Map.of("operation", "trade", "status", "duplicate", "requestId", requestId.toString(), "movedCarrots", 0, "movedEmeralds", 0);
        var buyerInventory = EmeraldAccountService.paymentInventory(world, buyer);
        var sellerInventory = EmeraldAccountService.paymentInventory(world, seller);
        if (world.getEntity(buyer.residentId()).getPos().squaredDistanceTo(world.getEntity(seller.residentId()).getPos()) > 16)
            throw new IllegalArgumentException("economy-endpoints-too-far");
        var result = EmeraldInventoryTrade.trade(buyerInventory, sellerInventory, carrots, price);
        if (!result.traded()) throw new IllegalStateException("economy-" + result.reason());
        history.record(payment);
        return Map.of("operation", "trade", "status", "traded", "requestId", requestId.toString(),
                "movedCarrots", result.carrots(), "movedEmeralds", result.emeralds(),
                "buyer", EmeraldAccountService.inspect(world, buyerAccount), "seller", EmeraldAccountService.inspect(world, sellerAccount),
                "persistence", "normal-game-save");
    }
    /** The wood conversation supplies both current approvals and exact original terms; this method only settles them. */
    public static Map<String, Object> tradeOakPlanks(ServerWorld world, UUID buyerOwner, UUID sellerOwner,
            UUID buyerAccount, UUID sellerAccount, int oakPlanks, int price, UUID requestId, long requestedTick) {
        return tradeWoodGoods(world,buyerOwner,sellerOwner,buyerAccount,sellerAccount,oakPlanks,price,null,requestId,requestedTick);
    }
    static Map<String,Object> tradeWoodGoods(ServerWorld world,UUID buyerOwner,UUID sellerOwner,UUID buyerAccount,UUID sellerAccount,int oakPlanks,int price,Integer damage,UUID requestId,long requestedTick){
        if (!world.getServer().isOnThread() || !world.getRegistryKey().equals(World.OVERWORLD))
            throw new IllegalStateException("economy-overworld-server-thread-required");
        var registry = EmeraldAccountRegistryState.lookup(world);
        if (registry == null || !registry.writable()) throw new IllegalStateException("economy-not-initialized");
        var buyer = registry.account(buyerAccount); var seller = registry.account(sellerAccount);
        if (buyer == null || seller == null) throw new IllegalArgumentException("economy-account-not-found");
        if (buyer.kind() != Kind.PERSONAL || seller.kind() != Kind.PERSONAL)
            throw new IllegalArgumentException("economy-personal-trade-required");
        if (!buyer.ownerId().equals(buyerOwner) || !seller.ownerId().equals(sellerOwner))
            throw new IllegalArgumentException("economy-not-account-owner");
        if (buyerOwner.equals(sellerOwner)) throw new IllegalArgumentException("economy-distinct-traders-required");
        if (!buyer.cityId().equals(seller.cityId())) throw new IllegalArgumentException("economy-same-city-required");
        if (oakPlanks < 1 || oakPlanks > 8 || price < 1 || price > 128)
            throw new IllegalArgumentException("economy-invalid-amount");
        var payment = new EmeraldPaymentState.Payment(requestId, buyerAccount, sellerAccount, price, requestedTick, false, 0, damage==null?oakPlanks:0,damage==null?0:oakPlanks,damage==null?-1:damage);
        var history = EmeraldPaymentState.get(world);
        if (history.check(payment, world.getTime()))
            return Map.of("operation", damage==null?"trade-oak-planks":"trade-wooden-hoes", "status", "duplicate", "requestId", requestId.toString(),
                    "movedOakPlanks", 0,"movedWoodenHoes",0, "movedEmeralds", 0);
        var buyerInventory = EmeraldAccountService.paymentInventory(world, buyer);
        var sellerInventory = EmeraldAccountService.paymentInventory(world, seller);
        var buyerResident = (VillagerEntity) world.getEntity(buyer.residentId());
        var sellerResident = (VillagerEntity) world.getEntity(seller.residentId());
        if (buyerResident.squaredDistanceTo(sellerResident) > 16)
            throw new IllegalArgumentException("economy-endpoints-too-far");
        if (!buyerResident.canSee(sellerResident) || !sellerResident.canSee(buyerResident))
            throw new IllegalArgumentException("economy-endpoints-not-mutually-visible");
        int moved;int coins;
        if(damage==null){var result=EmeraldInventoryTrade.tradeOakPlanks(buyerInventory,sellerInventory,oakPlanks,price);if(!result.traded())throw new IllegalStateException("economy-"+result.reason());moved=result.oakPlanks();coins=result.emeralds();}
        else{var result=EmeraldInventoryTrade.tradeWoodenHoes(buyerInventory,sellerInventory,oakPlanks,damage,price);if(!result.traded())throw new IllegalStateException("economy-"+result.reason());moved=result.woodenHoes();coins=result.emeralds();}
        history.record(payment);
        return Map.of("operation", damage==null?"trade-oak-planks":"trade-wooden-hoes", "status", "traded", "requestId", requestId.toString(),
                "movedOakPlanks", damage==null?moved:0,"movedWoodenHoes",damage==null?0:moved, "movedEmeralds", coins,
                "buyer", EmeraldAccountService.inspect(world, buyerAccount), "seller", EmeraldAccountService.inspect(world, sellerAccount),
                "persistence", "normal-game-save");
    }
}
