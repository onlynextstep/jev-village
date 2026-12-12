package dev.zyzy.jev.city.economy;

import dev.zyzy.jev.city.CityFoodScope;
import java.util.*;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import static dev.zyzy.jev.city.economy.EmeraldAccountRegistryState.*;

/** Explicit opt-in public food sale, separate from the existing personal-only market. */
public final class EmeraldPublicTradeService {
    private EmeraldPublicTradeService() { }
    public static Map<String,Object> trade(ServerWorld world, UUID city, UUID chiefId, UUID buyerOwner,
            UUID buyerAccount, UUID treasuryAccount, int carrots, int price, UUID requestId, long tick) {
        if (!world.getServer().isOnThread() || !world.getRegistryKey().equals(World.OVERWORLD))
            throw new IllegalStateException("economy-overworld-server-thread-required");
        var registry = EmeraldAccountRegistryState.lookup(world);
        if (registry == null || !registry.writable()) throw new IllegalStateException("economy-not-initialized");
        var buyer = registry.account(buyerAccount); var treasury = registry.account(treasuryAccount);
        if (buyer == null || treasury == null || buyer.kind() != Kind.PERSONAL || treasury.kind() != Kind.TREASURY
                || !buyer.ownerId().equals(buyerOwner) || !treasury.ownerId().equals(city)
                || !buyer.cityId().equals(city) || !treasury.cityId().equals(city))
            throw new IllegalArgumentException("economy-public-trade-ownership");
        if (carrots < 1 || carrots > 64 || price < 1 || price > 128)
            throw new IllegalArgumentException("economy-invalid-amount");
        if (!EmeraldLaborService.enabled(world, city)
                || !(world.getEntity(buyerOwner) instanceof VillagerEntity resident)
                || !(world.getEntity(chiefId) instanceof VillagerEntity chief)
                || !CityFoodScope.authorized(world, city, chiefId, resident, treasury.barrelPos(), null)
                || chief.squaredDistanceTo(resident) > 24 * 24
                || !CityFoodScope.visibleResident(world, chief, resident)
                || !CityFoodScope.visible(world, chief, treasury.barrelPos())
                || !CityFoodScope.visible(world, resident, treasury.barrelPos()))
            throw new IllegalStateException("economy-public-sale-unauthorized");
        var payment = new EmeraldPaymentState.Payment(requestId, buyerAccount, treasuryAccount, price, tick, false, carrots);
        var history = EmeraldPaymentState.get(world);
        if (history.check(payment, world.getTime()))
            return Map.of("operation","public-sale","status","duplicate","movedCarrots",0,"movedEmeralds",0);
        var carried = EmeraldAccountService.paymentInventory(world, buyer);
        var stored = EmeraldAccountService.paymentInventory(world, treasury);
        if (resident.getPos().squaredDistanceTo(Vec3d.ofCenter(treasury.barrelPos())) > 16)
            throw new IllegalArgumentException("economy-endpoints-too-far");
        var result = EmeraldInventoryTrade.trade(carried, stored, carrots, price);
        if (!result.traded()) throw new IllegalStateException("economy-" + result.reason());
        history.record(payment);
        return Map.of("operation","public-sale","status","traded","movedCarrots",result.carrots(),
                "movedEmeralds",result.emeralds(),"requestId",requestId.toString(),"persistence","normal-game-save");
    }
}
