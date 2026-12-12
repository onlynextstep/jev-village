package dev.zyzy.jev.city.durability;

import dev.zyzy.jev.city.CityFoodTransactionService;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.block.entity.BarrelBlockEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.inventory.Inventory;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;

/** Early server exposure barrier. Parsing a receipt never releases inventory or proves WAL recovery. */
public final class FoodEndpointQuarantine {
    private FoodEndpointQuarantine() { }
    private static final Map<MinecraftServer, Scope> SCOPES = new IdentityHashMap<>();
    private static final class Scope {
        final UUID owner = UUID.randomUUID();
        final ArrayList<Held> endpoints = new ArrayList<>();
    }
    private static final class Held {
        final WeakReference<Inventory> inventory;
        final FoodInventoryGuard.Lease lease;
        final FoodEndpointReceipt observed;
        String reason = "wal-and-save-unverified";
        Held(Inventory inventory, FoodInventoryGuard.Lease lease, FoodEndpointReceipt observed) {
            this.inventory = new WeakReference<>(inventory); this.lease = lease; this.observed = observed;
        }
    }
    public static void beforeResidentExposure(VillagerEntity resident) {
        if (!(resident.getWorld() instanceof ServerWorld world)) return;
        var state = ((FoodEndpointAccess)resident).jev$foodEndpointState();
        if (!state.present() && !state.hasBirthEvidence() && !state.hasCancellationEvidence() && !state.hasInventoryEvidence() && !CityFoodTransactionService.shouldQuarantine(world, resident)) return;
        CityFoodTransactionService.exposed(world, resident);
        Held held = hold(world.getServer(), resident.getInventory(), state);
        if (!state.present() && !state.hasBirthEvidence() && !state.hasCancellationEvidence() && !state.hasInventoryEvidence()) return;
        var identity = state.identity();
        if (!state.writable() || identity == null || identity.kind() != FoodEndpointReceipt.Kind.RESIDENT
                || !identity.endpointId().equals(resident.getUuid())
                || !identity.dimension().equals(world.getRegistryKey().getValue().toString())) {
            state.inventoryConflict("food-endpoint-exposure-identity-conflict");
            held.reason = state.diagnostic(); return;
        }
        try {
            FoodInventoryGuard.withLease(held.lease, () -> {
                if (!state.restoreLoadedInventory(resident.getInventory(), world.getRegistryManager()))
                    held.reason = state.diagnostic();
            });
        } catch (RuntimeException invalid) {
            state.inventoryConflict("food-endpoint-slot-image-conflict"); held.reason = state.diagnostic();
        }
    }
    public static void beforeBarrelExposure(ServerWorld world, BarrelBlockEntity barrel) {
        var state = ((FoodEndpointAccess)barrel).jev$foodEndpointState();
        if (!state.present() && !state.hasBirthEvidence() && !state.hasCancellationEvidence() && !state.hasInventoryEvidence() && !CityFoodTransactionService.shouldQuarantine(world, barrel)) return;
        CityFoodTransactionService.exposed(world, barrel);
        Held held = hold(world.getServer(), barrel, state);
        if (!state.present() && !state.hasBirthEvidence() && !state.hasCancellationEvidence() && !state.hasInventoryEvidence()) return;
        var identity = state.identity(); var pos = barrel.getPos();
        if (!state.writable() || identity == null || identity.kind() != FoodEndpointReceipt.Kind.BARREL
                || !identity.dimension().equals(world.getRegistryKey().getValue().toString())
                || identity.x() != pos.getX() || identity.y() != pos.getY() || identity.z() != pos.getZ()) {
            state.inventoryConflict("food-endpoint-exposure-identity-conflict"); held.reason = state.diagnostic();
            return;
        }
        try {
            FoodInventoryGuard.withLease(held.lease, () -> {
                if (!state.restoreLoadedInventory(barrel, world.getRegistryManager())) held.reason = state.diagnostic();
            });
        } catch (RuntimeException invalid) {
            state.inventoryConflict("food-endpoint-slot-image-conflict"); held.reason = state.diagnostic();
        }
    }
    private static Held hold(MinecraftServer server, Inventory inventory, FoodEndpointState state) {
        requireServerThread(server);
        Scope scope = SCOPES.computeIfAbsent(server, unused -> new Scope());
        prune(scope);
        for (Held held : scope.endpoints) if (held.inventory.get() == inventory) return held;
        if (scope.endpoints.size() == FoodInventoryGuard.MAX_LEASES)
            throw new IllegalStateException("food-endpoint-exposure-capacity");
        UUID tx = state.receipt() != null ? state.receipt().operationId() : state.birth() != null ? state.birth().operationId() : UUID.randomUUID();
        var lease = FoodInventoryGuard.acquire(scope.owner, tx, inventory);
        var held = new Held(inventory, lease, state.receipt()); scope.endpoints.add(held); return held;
    }
    /** Trusted owner borrows the existing hold; this method grants no financial authorization. */
    public static FoodInventoryGuard.Lease lease(MinecraftServer server, Inventory inventory) {
        requireServerThread(server); Scope scope = SCOPES.get(server);
        if (scope != null) for (Held held : scope.endpoints) if (held.inventory.get() == inventory) return held.lease;
        return null;
    }
    /** The caller has already verified this map's WAL, exact actual image and
     * original native cuts. This atomically hands off the exact early hold;
     * it neither releases the inventory nor supplies a financial/save proof. */
    public static FoodInventoryGuard.Lease transferVerified(MinecraftServer server, Inventory inventory,
            FoodInventoryGuard.Lease existing, UUID newOwner, UUID newTransaction) {
        requireServerThread(server); Objects.requireNonNull(inventory); Objects.requireNonNull(existing);
        Objects.requireNonNull(newOwner); Objects.requireNonNull(newTransaction);
        Scope scope = SCOPES.get(server);
        if (scope == null) throw new IllegalStateException("food-endpoint-transfer-no-quarantine");
        for (int i = 0; i < scope.endpoints.size(); i++) {
            Held held = scope.endpoints.get(i);
            if (held.inventory.get() != inventory) continue;
            if (held.lease != existing) throw new IllegalStateException("food-endpoint-transfer-wrong-quarantine-lease");
            var replacement = FoodInventoryGuard.transferEndpointLease(existing, inventory, newOwner, newTransaction);
            scope.endpoints.remove(i);
            return replacement;
        }
        throw new IllegalStateException("food-endpoint-transfer-missing-quarantine-endpoint");
    }
    /** Only after the caller has independently verified the current map WAL, route and inventory. */
    public static void releaseVerified(MinecraftServer server, Inventory inventory) {
        requireServerThread(server); Scope scope = SCOPES.get(server);
        if (scope == null) return;
        for (int i = 0; i < scope.endpoints.size(); i++) if (scope.endpoints.get(i).inventory.get() == inventory) {
            scope.endpoints.remove(i).lease.close(); return;
        }
    }
    public static int held(MinecraftServer server) {
        requireServerThread(server); Scope scope = SCOPES.get(server);
        if (scope == null) return 0;
        prune(scope); return scope.endpoints.size();
    }
    private static void prune(Scope scope) {
        for (int i = scope.endpoints.size() - 1; i >= 0; i--)
            if (scope.endpoints.get(i).inventory.get() == null) scope.endpoints.remove(i).lease.close();
    }
    public static void release(MinecraftServer server) {
        Scope scope = SCOPES.remove(server);
        if (scope != null) for (Held held : scope.endpoints) held.lease.close();
    }
    private static void requireServerThread(MinecraftServer server) {
        if (!server.isOnThread()) throw new IllegalStateException("food-endpoint-exposure-not-server-thread");
    }
}
