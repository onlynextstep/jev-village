package dev.zyzy.jev.city.economy;

import java.util.Map;
import java.util.UUID;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.Vec3d;
import static dev.zyzy.jev.city.economy.EmeraldAccountRegistryState.*;

/** A physical private enterprise sale after both model actors approved these exact terms. */
public final class EmeraldEnterpriseTradeService {
    private EmeraldEnterpriseTradeService() { }
    public static Map<String,Object> trade(ServerWorld world, UUID enterpriseId, UUID operator,
            long version, UUID buyerId, int carrots, int price, UUID requestId, long requestedTick) {
        if (!world.getServer().isOnThread() || world != world.getServer().getOverworld())
            throw new IllegalStateException("economy-overworld-server-thread-required");
        var enterprises = EmeraldEnterpriseState.lookup(world);
        var enterprise = enterprises == null ? null : enterprises.get(enterpriseId);
        if (enterprise == null || enterprise.version() != version)
            throw new IllegalArgumentException("economy-enterprise-authority-changed");
        EmeraldEnterpriseState.authorize(world, enterprise, operator);
        var registry = EmeraldAccountRegistryState.lookup(world);
        if (registry == null || !registry.writable()) throw new IllegalStateException("economy-not-initialized");
        var seller = registry.enterprise(enterpriseId); var buyer = registry.personal(buyerId);
        if (seller == null || seller.kind() != Kind.ENTERPRISE || !seller.ownerId().equals(enterpriseId)
                || buyer == null || buyer.kind() != Kind.PERSONAL || !buyer.ownerId().equals(buyerId))
            throw new IllegalArgumentException("economy-enterprise-sale-accounts-required");
        if (!seller.cityId().equals(buyer.cityId()) || !seller.cityId().equals(enterprise.cityId()))
            throw new IllegalArgumentException("economy-same-city-required");
        if (buyerId.equals(operator) || buyerId.equals(enterprise.ownerId()))
            throw new IllegalArgumentException("economy-distinct-traders-required");
        if (carrots < 1 || carrots > 64 || price < 1 || price > 128)
            throw new IllegalArgumentException("economy-invalid-amount");
        var payment = new EmeraldPaymentState.Payment(requestId,buyer.accountId(),seller.accountId(),price,requestedTick,false,carrots);
        var history = EmeraldPaymentState.get(world);
        if (history.check(payment,world.getTime()))
            return Map.of("operation","enterprise-sale","status","duplicate","movedCarrots",0,"movedEmeralds",0);
        if (!enterprises.checkBusiness(enterpriseId,requestId,EmeraldEnterpriseState.Flow.SALE,price))
            throw new IllegalArgumentException("economy-enterprise-sale-history-conflict");
        if (!(world.getEntity(buyerId) instanceof VillagerEntity resident) || !resident.isAlive() || resident.isBaby()
                || resident.getPos().squaredDistanceTo(Vec3d.ofCenter(enterprise.barrel())) > 16)
            throw new IllegalArgumentException("economy-endpoints-too-far");
        var buyerInventory=EmeraldAccountService.paymentInventory(world,buyer);
        var sellerInventory=EmeraldAccountService.paymentInventory(world,seller);
        if (carrots > EmeraldEnterpriseService.availableFood(world,enterpriseId,sellerInventory))
            throw new IllegalStateException("economy-enterprise-insufficient-unreserved-food");
        var result = EmeraldInventoryTrade.trade(buyerInventory,sellerInventory,carrots,price);
        if (!result.traded()) throw new IllegalStateException("economy-"+result.reason());
        history.record(payment);
        enterprises.recordBusiness(enterpriseId,requestId,EmeraldEnterpriseState.Flow.SALE,price);
        EmeraldEconomyState.get(world).traded(enterprise.cityId(),world.getTime(),carrots,price);
        return Map.of("operation","enterprise-sale","status","traded","enterprise",enterpriseId.toString(),
                "buyer",buyerId.toString(),"requestId",requestId.toString(),"movedCarrots",result.carrots(),
                "movedEmeralds",result.emeralds(),"persistence","normal-game-save");
    }
}
