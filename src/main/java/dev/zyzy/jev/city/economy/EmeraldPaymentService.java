package dev.zyzy.jev.city.economy;

import java.util.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import static dev.zyzy.jev.city.economy.EmeraldAccountRegistryState.*;

/** Server-thread physical payments. The caller supplies the model owner's identity, never a virtual balance. */
public final class EmeraldPaymentService {
    private EmeraldPaymentService() { }
    public static Map<String, Object> transfer(ServerWorld world, UUID actorOwner, UUID from, UUID to,
            int amount, UUID requestId, long requestedTick) {
        if (!world.getServer().isOnThread() || !world.getRegistryKey().equals(World.OVERWORLD))
            throw new IllegalStateException("economy-overworld-server-thread-required");
        var registry = EmeraldAccountRegistryState.lookup(world);
        if (registry == null || !registry.writable()) throw new IllegalStateException("economy-not-initialized");
        var source = registry.account(from); var target = registry.account(to);
        if (source == null || target == null) throw new IllegalArgumentException("economy-account-not-found");
        if (!source.ownerId().equals(actorOwner)) throw new IllegalArgumentException("economy-not-account-owner");
        if (source.kind() == Kind.ENTERPRISE || target.kind() == Kind.ENTERPRISE)
            throw new IllegalArgumentException("economy-enterprise-authorized-flow-required");
        if (!source.cityId().equals(target.cityId())) throw new IllegalArgumentException("economy-same-city-required");
        var payment = new EmeraldPaymentState.Payment(requestId, from, to, amount, requestedTick,
                source.ownerId().equals(target.ownerId()));
        var history = EmeraldPaymentState.get(world);
        if (history.check(payment, world.getTime()))
            return Map.of("operation", "transfer", "status", "duplicate", "requestId", requestId.toString(), "moved", 0);
        var sourceInventory = EmeraldAccountService.paymentInventory(world, source);
        var targetInventory = EmeraldAccountService.paymentInventory(world, target);
        if (position(world, source).squaredDistanceTo(position(world, target)) > 16)
            throw new IllegalArgumentException("economy-endpoints-too-far");
        var result = EmeraldInventoryTransfer.transfer(sourceInventory, targetInventory, amount);
        if (!result.transferred()) throw new IllegalStateException("economy-" + result.reason());
        history.record(payment);
        return Map.of("operation", "transfer", "status", "paid", "requestId", requestId.toString(), "moved", amount,
                "source", EmeraldAccountService.inspect(world, from), "target", EmeraldAccountService.inspect(world, to),
                "income", history.totals(to).income(), "expense", history.totals(from).expense(),
                "persistence", "normal-game-save");
    }
    private static Vec3d position(ServerWorld world, Account account) {
        return account.kind() == Kind.PERSONAL ? world.getEntity(account.residentId()).getPos()
                : Vec3d.ofCenter(account.barrelPos());
    }
}
