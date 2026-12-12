package dev.zyzy.jev.city.economy;

import dev.zyzy.jev.city.CityRegistryState;
import dev.zyzy.jev.city.CityFoodTransactionService;
import dev.zyzy.jev.city.LoadedBlockView;
import dev.zyzy.jev.city.durability.FoodEndpointAccess;
import dev.zyzy.jev.city.durability.FoodEndpointReceipt;
import dev.zyzy.jev.city.durability.FoodEndpointState;
import dev.zyzy.jev.city.durability.FoodInventoryGuard;
import dev.zyzy.jev.village.VillageStoreState;
import net.minecraft.block.entity.BarrelBlockEntity;
import net.minecraft.block.entity.LootableContainerBlockEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.Items;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.util.*;
import java.nio.file.Files;
import net.minecraft.util.WorldSavePath;

import static dev.zyzy.jev.city.economy.EmeraldAccountRegistryState.*;

/** Current-map physical cash observations. No balance cache, money mutation, model or recurring work. */
public final class EmeraldAccountService {
    public static final String CURRENCY = "minecraft:emerald";
    public static final int PAGE_SIZE = 32, MAX_GROUP = 128;
    private EmeraldAccountService() { }

    public record SlotCount(int slot, int count) { }
    public record Count(boolean known, String reason, Long emeraldCount, List<SlotCount> slots) {
        public Count { slots = List.copyOf(slots); }
    }
    public record Observation(UUID saveScopeId, Account account, String status, String reason,
                              Long emeraldCount, long observationTick, String persistence,
                              boolean custodyLocked, String profession, List<SlotCount> emeraldSlots, Integer inventorySize) {
        public Observation(UUID saveScopeId, Account account, String status, String reason, Long emeraldCount,
                           long observationTick, String persistence, boolean custodyLocked, String profession,
                           List<SlotCount> emeraldSlots) {
            this(saveScopeId, account, status, reason, emeraldCount, observationTick, persistence,
                    custodyLocked, profession, emeraldSlots, null);
        }
        public Observation {
            Objects.requireNonNull(saveScopeId); Objects.requireNonNull(account);
            Objects.requireNonNull(status); Objects.requireNonNull(reason); Objects.requireNonNull(persistence);
            emeraldSlots = List.copyOf(emeraldSlots);
            if ("known".equals(status) ? emeraldCount == null || emeraldCount < 0 : emeraldCount != null)
                throw new IllegalArgumentException("economy-invalid-observation");
        }
        public boolean known() { return "known".equals(status); }
        public Observation unknown(String nextReason) {
            return new Observation(saveScopeId, account, "unknown", nextReason, null, observationTick,
                    persistence, custodyLocked, profession, List.of(), inventorySize);
        }
    }
    public record Wealth(Long total, long knownSubtotal, int knownAccounts, int unknownAccounts,
                         boolean complete, List<Observation> ranking, List<Observation> unknown) {
        public Wealth { ranking = List.copyOf(ranking); unknown = List.copyOf(unknown); }
    }

    /** Inventory API cannot distinguish negative private raw counts that vanilla already treats as empty.
     * It does reject observable over-stacks. Even direct callers cannot generate a barrel loot table. */
    public static Count countEmeralds(Inventory inventory) {
        if (inventory == null) return new Count(false, "inventory-missing", null, List.of());
        if (inventory instanceof LootableContainerBlockEntity lootable && lootable.getLootTable() != null)
            return new Count(false, "loot-table-unopened", null, List.of());
        try {
            int size = inventory.size();
            if (size != 8 && size != 27) return new Count(false, "unsupported-inventory-size", null, List.of());
            long amount = 0; var slots = new ArrayList<SlotCount>();
            for (int slot = 0; slot < size; slot++) {
                var stack = inventory.getStack(slot);
                if (stack == null) return new Count(false, "invalid-stack", null, List.of());
                if (stack.isEmpty()) continue;
                int count = stack.getCount(), max = inventory.getMaxCount(stack);
                if (count <= 0 || max < 1 || count > max)
                    return new Count(false, "invalid-stack-count", null, List.of());
                if (stack.isOf(Items.EMERALD)) {
                    amount = Math.addExact(amount, count); slots.add(new SlotCount(slot, count));
                }
            }
            return new Count(true, "ok", amount, slots);
        } catch (RuntimeException invalid) {
            return new Count(false, "inventory-observation-failed", null, List.of());
        }
    }

    /** Same callback/scope only. Repeated references deduplicate; contradictory ownership is unknown. */
    public static Wealth aggregate(List<Observation> input) {
        Objects.requireNonNull(input);
        if (input.size() > MAX_ACCOUNTS) throw new IllegalArgumentException("economy-aggregate-capacity");
        UUID scope = null; Long tick = null;
        var accounts = new LinkedHashMap<UUID, Observation>(); var conflicts = new HashSet<UUID>();
        for (Observation value : input) {
            Objects.requireNonNull(value);
            if (scope == null) { scope = value.saveScopeId(); tick = value.observationTick(); }
            if (!scope.equals(value.saveScopeId()) || tick != value.observationTick())
                throw new IllegalArgumentException("economy-mixed-observation-scope-or-tick");
            var previous = accounts.putIfAbsent(value.account().accountId(), value);
            if (previous != null && !previous.equals(value)) conflicts.add(value.account().accountId());
        }
        var custodyOwners = new HashMap<CustodyKey, Set<UUID>>();
        var custodyIds = new HashMap<UUID, Set<UUID>>();
        // Keep every claim when checking physical ownership: a contradictory repeated account
        // must not hide its second claimed endpoint from another account's collision check.
        for (var value : input) {
            custodyOwners.computeIfAbsent(value.account().custodyKey(), ignored -> new HashSet<>()).add(value.account().accountId());
            custodyIds.computeIfAbsent(value.account().custodyId(), ignored -> new HashSet<>()).add(value.account().accountId());
        }
        custodyOwners.values().stream().filter(ids -> ids.size() > 1).forEach(conflicts::addAll);
        custodyIds.values().stream().filter(ids -> ids.size() > 1).forEach(conflicts::addAll);
        var ranking = new ArrayList<Observation>(); var unknown = new ArrayList<Observation>(); long subtotal = 0;
        for (var original : accounts.values()) {
            var value = conflicts.contains(original.account().accountId()) ? original.unknown("ownership-conflict") : original;
            if (value.known()) { subtotal = Math.addExact(subtotal, value.emeraldCount()); ranking.add(value); }
            else unknown.add(value);
        }
        ranking.sort(Comparator.comparingLong((Observation value) -> value.emeraldCount()).reversed()
                .thenComparing(value -> value.account().accountId()));
        unknown.sort(Comparator.comparing(value -> value.account().accountId()));
        return new Wealth(unknown.isEmpty() ? subtotal : null, subtotal, ranking.size(), unknown.size(),
                unknown.isEmpty(), ranking, unknown);
    }

    private static void thread(ServerWorld world) {
        if (!world.getServer().isOnThread()) throw new IllegalStateException("economy-server-thread-required");
        if (!world.getRegistryKey().equals(World.OVERWORLD)) throw new IllegalArgumentException("economy-overworld-only");
    }
    private static CityRegistryState cities(ServerWorld world) {
        var cities = CityRegistryState.lookup(world);
        if (cities == null) throw new IllegalArgumentException("city-not-found");
        if (!cities.writable()) throw new IllegalStateException("economy-city-registry-locked");
        return cities;
    }
    private static CityRegistryState.City city(CityRegistryState cities, String name) {
        var city = cities.find(name);
        if (city == null) throw new IllegalArgumentException("city-not-found");
        return city;
    }
    private static EmeraldAccountRegistryState registry(ServerWorld world) {
        var registry = EmeraldAccountRegistryState.lookup(world);
        if (registry == null) throw new IllegalStateException("economy-not-initialized");
        if (!registry.writable()) throw new IllegalStateException(registry.diagnostic());
        return registry;
    }
    private static CityRegistryState.City owner(CityRegistryState cities, UUID id) {
        return cities.all().stream().filter(c -> c.id().equals(id)).findFirst().orElse(null);
    }
    private static FoodEndpointState food(Object endpoint) {
        return endpoint instanceof FoodEndpointAccess access ? access.jev$foodEndpointState() : null;
    }
    private static FoodIdentity foodIdentity(Object endpoint) {
        var state = food(endpoint);
        if (state == null || !state.writable() || state.hasCancellationEvidence())
            throw new IllegalStateException("economy-food-evidence-invalid");
        var identity = state.identity();
        if (identity == null) return null;
        var birth = state.birth();
        if (birth == null) throw new IllegalStateException("economy-food-identity-unproven");
        return new FoodIdentity(birth.journalId(), identity.endpointId(), identity.incarnation(), birth.headHash());
    }
    private static String foodProblem(Account account, Object endpoint) {
        var state = food(endpoint);
        if (state == null && (account.kind() == Kind.SAVINGS || account.kind() == Kind.ENTERPRISE)
                && account.foodIdentity() == null) return null;
        if (state == null || !state.writable() || state.hasCancellationEvidence()) return "food-evidence-invalid";
        var identity = state.identity();
        if (identity != null && state.birth() == null) return "food-identity-unproven";
        if (identity != null && (!identity.cityId().equals(account.cityId()) || !identity.dimension().equals(account.dimension())
                || account.kind() == Kind.PERSONAL && (identity.kind() != FoodEndpointReceipt.Kind.RESIDENT
                    || !identity.endpointId().equals(account.residentId()))
                || account.kind() != Kind.PERSONAL && (identity.kind() != FoodEndpointReceipt.Kind.BARREL
                    || identity.x() != account.barrelPos().getX() || identity.y() != account.barrelPos().getY()
                    || identity.z() != account.barrelPos().getZ()))) return "food-identity-conflict";
        if (!Objects.equals(account.foodIdentity(), foodIdentity(endpoint)))
            return "food-identity-conflict";
        return null;
    }
    private static EmeraldCustodyAccess access(Object endpoint) {
        if (!(endpoint instanceof EmeraldCustodyAccess access)) throw new IllegalStateException("economy-custody-hook-missing");
        return access;
    }
    private static String stampProblem(EmeraldAccountRegistryState registry, Account account, Object endpoint) {
        if (!(endpoint instanceof EmeraldCustodyAccess access)) return "custody-hook-missing";
        var raw = access.jev$emeraldCustodyTag();
        if (raw == null) return "registration-incomplete";
        try { return EmeraldCustodyStamp.fromNbt(raw).matches(registry.saveScopeId(), account) ? null : "custody-identity-conflict"; }
        catch (IllegalArgumentException invalid) { return "custody-tag-invalid"; }
    }
    private static Observation unknown(EmeraldAccountRegistryState registry, Account account, long tick, String reason) {
        return new Observation(registry.saveScopeId(), account, "deceased-unsettled".equals(reason) ? reason : "unknown",
                reason, null, tick, "unverified", false, null, List.of());
    }
    static Observation observe(ServerWorld world, CityRegistryState cities,
                                       EmeraldAccountRegistryState registry, Account account, long tick) {
        var city = owner(cities, account.cityId());
        if (city == null) return unknown(registry, account, tick, "city-missing");
        Object endpoint; Inventory inventory; String profession = null;
        if (account.kind() == Kind.PERSONAL) {
            if (!city.residents().containsKey(account.residentId()) || !account.ownerId().equals(account.residentId()))
                return unknown(registry, account, tick, "citizen-ownership-conflict");
            if (!city.residents().get(account.residentId())) return unknown(registry, account, tick, "deceased-unsettled");
            var entity = world.getEntity(account.residentId());
            if (entity == null) return unknown(registry, account, tick, "resident-unloaded-or-missing");
            if (!(entity instanceof VillagerEntity resident)) return unknown(registry, account, tick, "resident-replaced");
            if (!resident.isAlive()) return unknown(registry, account, tick, "deceased-unsettled");
            if (resident.isBaby()) return unknown(registry, account, tick, "adult-resident-required");
            endpoint = resident; inventory = resident.getInventory(); profession = resident.getVillagerData().getProfession().toString();
        } else {
            if (account.kind() == Kind.TREASURY) {
                if (!account.ownerId().equals(city.id()) || !city.barrels().contains(account.barrelPos()) || !city.allowsEdit(account.barrelPos()))
                    return unknown(registry, account, tick, "treasury-ownership-conflict");
            } else if (account.kind() == Kind.ENTERPRISE) {
                var enterprises = EmeraldEnterpriseState.lookup(world);
                if (enterprises == null || !enterprises.writable()
                        || !registry.saveScopeId().equals(enterprises.scopeId()))
                    return unknown(registry, account, tick, "enterprise-registry-unavailable");
                var enterprise = enterprises.get(account.ownerId());
                if (enterprise == null || !enterprise.cityId().equals(account.cityId())
                        || !enterprise.barrel().equals(account.barrelPos()))
                    return unknown(registry, account, tick, "enterprise-ownership-conflict");
                String problem = EmeraldEnterpriseState.ownershipProblem(world,enterprise);
                if (problem != null) return unknown(registry, account, tick, problem);
            } else if (account.kind() == Kind.SAVINGS) {
                String problem = savingsOwnershipProblem(cities, city, account.ownerId(), account.barrelPos());
                if (problem != null) return unknown(registry, account, tick, problem);
                var resident = world.getEntity(account.ownerId());
                if (!(resident instanceof VillagerEntity villager) || !villager.isAlive() || villager.isBaby())
                    return unknown(registry, account, tick, "savings-original-adult-owner-required");
            }
            var privateStores = VillageStoreState.economicLookup(world);
            if (!privateStores.known()) return unknown(registry, account, tick, privateStores.reason());
            if (privateStores.state() != null && privateStores.state().ownerOf(account.barrelPos()) != null)
                return unknown(registry, account, tick, "private-store-ownership-conflict");
            var view = new LoadedBlockView(world); var block = view.getBlockEntity(account.barrelPos());
            if (!view.complete()) return unknown(registry, account, tick, "barrel-unloaded");
            if (!(block instanceof BarrelBlockEntity barrel)) return unknown(registry, account, tick, "barrel-missing-or-replaced");
            if (barrel.getLootTable() != null) return unknown(registry, account, tick, "loot-table-unopened");
            endpoint = barrel; inventory = barrel;
        }
        String problem = stampProblem(registry, account, endpoint);
        if (problem == null) problem = foodProblem(account, endpoint);
        if (problem != null) return unknown(registry, account, tick, problem);
        // A fresh ordinary map has no food owner or obligations. Its absence must not make every
        // resident account pending. Existing food journals/identities still require their old owner.
        boolean foodOwnerRequired = CityFoodTransactionService.get(world.getServer()) != null
                || account.foodIdentity() != null || Files.exists(world.getServer().getSavePath(WorldSavePath.ROOT)
                    .resolve("data/jev_food_transactions/pickups.wal"));
        boolean assetPending = foodOwnerRequired && endpoint instanceof VillagerEntity resident
                && CityFoodTransactionService.assetAccountPending(world, resident);
        return observeInventory(registry.saveScopeId(), account, tick, profession, inventory,
                registry.loadedRegistration(account.accountId()), assetPending);
    }

    /** Metadata and live owner authority are checked by observe before this count.
     * A pending target is excluded even if its temporary native inventory contains cash. */
    static Observation observeInventory(UUID scope, Account account, long tick, String profession,
            Inventory inventory, boolean reloaded, boolean assetPending) {
        if (assetPending)
            return new Observation(scope, account, "unknown", "asset-transaction-pending", null, tick,
                    "unverified", !FoodInventoryGuard.operationAllowed(inventory), profession, List.of(), inventory.size());
        Count count = countEmeralds(inventory);
        boolean locked = !FoodInventoryGuard.operationAllowed(inventory);
        return new Observation(scope, account, count.known() ? "known" : "unknown", count.reason(),
                count.emeraldCount(), tick, reloaded
                    ? "reloaded-metadata-consistent" : "unverified", locked, profession, count.slots(), inventory.size());
    }

    private static Map<String, Object> register(ServerWorld world, CityRegistryState.City city, Object endpoint,
                                              Inventory inventory, Account existing, Account candidate,
                                              EmeraldAccountRegistryState registry) {
        if (!FoodInventoryGuard.operationAllowed(inventory)) throw new IllegalStateException("economy-custody-locked");
        if (!countEmeralds(inventory).known()) throw new IllegalStateException("economy-invalid-inventory");
        var access = access(endpoint); var raw = access.jev$emeraldCustodyTag();
        boolean idempotent = existing != null;
        if (existing != null) {
            if (!existing.cityId().equals(city.id()) || !existing.custodyKey().equals(candidate.custodyKey())
                    || stampProblem(registry, existing, endpoint) != null || foodProblem(existing, endpoint) != null)
                throw new IllegalStateException("economy-registration-incomplete-or-conflict");
        } else {
            if (raw != null) throw new IllegalStateException("economy-orphan-custody-tag");
            String problem = foodProblem(candidate, endpoint);
            if (problem != null) throw new IllegalStateException("economy-" + problem);
            if (registry == null) registry = EmeraldAccountRegistryState.initialize(world);
            if (!registry.writable()) throw new IllegalStateException(registry.diagnostic());
            // register validates every registry index before this same callback installs metadata.
            var stamp = EmeraldCustodyStamp.forAccount(registry.saveScopeId(), candidate);
            registry.register(candidate, () -> access.jev$installEmeraldCustody(stamp));
            existing = candidate;
        }
        return Map.of("operation", "register", "idempotent", idempotent, "account",
                toMap(observe(world, cities(world), registry, existing, world.getTime())));
    }
    public static Map<String, Object> registerPersonal(ServerWorld world, String name, VillagerEntity resident) {
        thread(world); var registry = EmeraldAccountRegistryState.lookup(world);
        if (registry != null && !registry.writable()) throw new IllegalStateException(registry.diagnostic());
        var cities = cities(world); var city = city(cities, name);
        if (resident.isRemoved() || world.getEntity(resident.getUuid()) != resident)
            throw new IllegalArgumentException("economy-original-loaded-resident-required");
        if (resident.getWorld() != world || !resident.isAlive() || resident.isBaby()
                || !Boolean.TRUE.equals(city.residents().get(resident.getUuid()))
                || cities.residentOwner(resident.getUuid()) == null || !cities.residentOwner(resident.getUuid()).id().equals(city.id()))
            throw new IllegalArgumentException("economy-original-adult-citizen-required");
        var existing = registry == null ? null : registry.personal(resident.getUuid());
        var candidate = Account.personal(city.id(), resident.getUuid(), foodIdentity(resident));
        return register(world, city, resident, resident.getInventory(), existing, candidate, registry);
    }
    public static Map<String, Object> registerTreasury(ServerWorld world, String name, BlockPos pos) {
        thread(world); var registry = EmeraldAccountRegistryState.lookup(world);
        dev.zyzy.jev.city.WoodToolState.requireUnclaimed(world,pos);
        if (registry != null && !registry.writable()) throw new IllegalStateException(registry.diagnostic());
        var cities = cities(world); var city = city(cities, name);
        if (!city.barrels().contains(pos) || !city.allowsEdit(pos) || cities.barrelOwner(pos) == null
                || !cities.barrelOwner(pos).id().equals(city.id())) throw new IllegalArgumentException("economy-original-public-barrel-required");
        var stores = VillageStoreState.economicLookup(world);
        if (!stores.known()) throw new IllegalStateException("economy-" + stores.reason());
        if (stores.state() != null && stores.state().ownerOf(pos) != null) throw new IllegalStateException("economy-private-store-owned");
        var view = new LoadedBlockView(world); var endpoint = view.getBlockEntity(pos);
        if (!view.complete()) throw new IllegalStateException("economy-barrel-unloaded");
        if (!(endpoint instanceof BarrelBlockEntity barrel)) throw new IllegalArgumentException("economy-barrel-required");
        if (barrel.getLootTable() != null) throw new IllegalStateException("economy-loot-table-unopened");
        var existing = registry == null ? null : registry.treasury(city.id());
        var candidate = Account.treasury(city.id(), pos, foodIdentity(barrel));
        return register(world, city, barrel, barrel, existing, candidate, registry);
    }

    /** A separate ordinary economic ownership claim; it does not register an old C private store. */
    static String savingsOwnershipProblem(CityRegistryState cities, CityRegistryState.City city, UUID ownerId, BlockPos pos) {
        var residentCity = cities.residentOwner(ownerId);
        if (!Boolean.TRUE.equals(city.residents().get(ownerId)) || residentCity == null || !residentCity.id().equals(city.id()))
            return "savings-living-citizen-required";
        if (!city.allowsEdit(pos)) return "savings-outside-permission";
        if (cities.barrelOwner(pos) != null || cities.cropPlotOwner(pos) != null) return "savings-public-asset-conflict";
        return null;
    }
    public static Map<String, Object> registerSavings(ServerWorld world, String name, VillagerEntity resident, BlockPos pos) {
        thread(world); var registry = EmeraldAccountRegistryState.lookup(world);
        dev.zyzy.jev.city.WoodToolState.requireUnclaimed(world,pos);
        if (registry != null && !registry.writable()) throw new IllegalStateException(registry.diagnostic());
        var cities = cities(world); var city = city(cities, name);
        if (resident.getWorld() != world || resident.isRemoved() || world.getEntity(resident.getUuid()) != resident
                || !resident.isAlive() || resident.isBaby())
            throw new IllegalArgumentException("economy-original-adult-citizen-required");
        String problem = savingsOwnershipProblem(cities, city, resident.getUuid(), pos);
        if (problem != null) throw new IllegalArgumentException("economy-" + problem);
        var enterprises = EmeraldEnterpriseState.lookup(world);
        if (enterprises != null && (!enterprises.writable() || enterprises.facilityOwner(pos) != null))
            throw new IllegalStateException("economy-enterprise-facility-owned-or-locked");
        var stores = VillageStoreState.economicLookup(world);
        if (!stores.known()) throw new IllegalStateException("economy-" + stores.reason());
        if (stores.state() != null && stores.state().ownerOf(pos) != null) throw new IllegalStateException("economy-private-store-owned");
        var view = new LoadedBlockView(world); var endpoint = view.getBlockEntity(pos);
        if (!view.complete()) throw new IllegalStateException("economy-barrel-unloaded");
        if (!(endpoint instanceof BarrelBlockEntity barrel)) throw new IllegalArgumentException("economy-barrel-required");
        if (barrel.getLootTable() != null) throw new IllegalStateException("economy-loot-table-unopened");
        // New private savings cannot repurpose an endpoint enrolled in the old food protocol.
        var state = food(barrel);
        if (state != null && (!state.writable() || state.hasCancellationEvidence() || state.identity() != null))
            throw new IllegalStateException("economy-existing-food-endpoint-unavailable");
        var existing = registry == null ? null : registry.savings(resident.getUuid());
        var candidate = Account.savings(city.id(), resident.getUuid(), pos, null);
        return register(world, city, barrel, barrel, existing, candidate, registry);
    }

    /** Explicit private facility registration precedes this cash claim. No items are inserted. */
    static BarrelBlockEntity emptyFoundingBarrel(ServerWorld world,BlockPos position){
        thread(world);var view=new LoadedBlockView(world);var endpoint=view.getBlockEntity(position);
        if(!view.complete())throw new IllegalStateException("economy-barrel-unloaded");
        if(!(endpoint instanceof BarrelBlockEntity barrel)||barrel.getLootTable()!=null)
            throw new IllegalArgumentException("economy-empty-native-barrel-required");
        if(!FoodInventoryGuard.operationAllowed(barrel)||access(barrel).jev$emeraldCustodyTag()!=null)
            throw new IllegalStateException("economy-founding-custody-unavailable");
        var state=food(barrel);
        if(state!=null&&(!state.writable()||state.hasCancellationEvidence()||state.identity()!=null))
            throw new IllegalStateException("economy-existing-food-endpoint-unavailable");
        if(!barrel.isEmpty())throw new IllegalStateException("economy-founding-barrel-not-empty");
        return barrel;
    }
    public static Map<String,Object> registerEnterprise(ServerWorld world, UUID enterpriseId) {
        thread(world); var enterprises = EmeraldEnterpriseState.lookup(world);
        if (enterprises == null || !enterprises.writable()) throw new IllegalStateException("economy-enterprise-unavailable");
        var enterprise = enterprises.get(enterpriseId);
        if (enterprise == null) throw new IllegalArgumentException("economy-enterprise-not-found");
        String problem = EmeraldEnterpriseState.ownershipProblem(world,enterprise);
        if (problem != null) throw new IllegalArgumentException("economy-" + problem);
        var registry = EmeraldAccountRegistryState.lookup(world);
        if (registry != null && (!registry.writable() || !registry.saveScopeId().equals(enterprises.scopeId())))
            throw new IllegalStateException("economy-enterprise-scope-conflict");
        var cities = cities(world); var city = owner(cities,enterprise.cityId());
        var view = new LoadedBlockView(world); var endpoint = view.getBlockEntity(enterprise.barrel());
        if (!view.complete()) throw new IllegalStateException("economy-barrel-unloaded");
        if (!(endpoint instanceof BarrelBlockEntity barrel)) throw new IllegalArgumentException("economy-barrel-required");
        if (barrel.getLootTable() != null) throw new IllegalStateException("economy-loot-table-unopened");
        var state = food(barrel);
        if (state != null && (!state.writable() || state.hasCancellationEvidence() || state.identity() != null))
            throw new IllegalStateException("economy-existing-food-endpoint-unavailable");
        var existing = registry == null ? null : registry.enterprise(enterpriseId);
        return register(world,city,barrel,barrel,existing,Account.enterprise(city.id(),enterpriseId,enterprise.barrel(),null),registry);
    }

    public static Map<String, Object> inspect(ServerWorld world, UUID accountId) {
        thread(world); var registry = registry(world); var account = registry.account(accountId);
        if (account == null) throw new IllegalArgumentException("economy-account-not-found");
        var result = toMap(observe(world, cities(world), registry, account, world.getTime()));
        var history = EmeraldPaymentState.lookup(world);
        // lookup rejects an existing unreadable file; a genuinely absent history has no payments.
        var totals = history == null ? new EmeraldPaymentState.Totals(0, 0) : history.totals(accountId);
        result.put("income", totals.income()); result.put("expense", totals.expense());
        result.put("history", "ordinary-payments-only");
        return result;
    }

    /** Resolve only loaded, currently usable physical accounts. No chunk loading or old lock bypass. */
    static Inventory paymentInventory(ServerWorld world, Account account) {
        thread(world);
        if (account.foodIdentity() != null && CityFoodTransactionService.get(world.getServer()) == null)
            throw new IllegalStateException("economy-existing-food-owner-unavailable");
        var observation = observe(world, cities(world), registry(world), account, world.getTime());
        if (!observation.known() || observation.custodyLocked())
            throw new IllegalStateException("economy-account-unavailable:" + observation.reason());
        if (account.kind() == Kind.PERSONAL)
            return ((VillagerEntity) world.getEntity(account.residentId())).getInventory();
        return (BarrelBlockEntity) new LoadedBlockView(world).getBlockEntity(account.barrelPos());
    }
    private static Map<String, Object> notInitialized(UUID city) {
        var value = new LinkedHashMap<String, Object>(); value.put("status", "not-initialized"); value.put("reason", "economy-not-initialized");
        value.put("cityId", city); value.put("saveScopeId", null); value.put("currency", CURRENCY); value.put("spendable", false);
        value.put("accounts", List.of()); value.put("total", null); value.put("knownSubtotal", null); return value;
    }
    public static Map<String, Object> list(ServerWorld world, String name, int offset) {
        thread(world); if (offset < 0 || offset > MAX_ACCOUNTS) throw new IllegalArgumentException("economy-page-offset");
        var registry = EmeraldAccountRegistryState.lookup(world); var cities = cities(world); var city = city(cities, name);
        if (registry == null) return notInitialized(city.id());
        if (!registry.writable()) throw new IllegalStateException(registry.diagnostic());
        long tick = world.getTime(); var accounts = registry.forCity(city.id()).stream().sorted(Comparator.comparing(Account::accountId)).toList();
        var selected = accounts.stream().skip(offset).limit(PAGE_SIZE).map(a -> toMap(observe(world, cities, registry, a, tick))).toList();
        var result = new LinkedHashMap<String, Object>(); result.put("status", "registered-accounts"); result.put("reason", "ok");
        result.put("cityId", city.id()); result.put("saveScopeId", registry.saveScopeId()); result.put("currency", CURRENCY);
        result.put("spendable", false); result.put("observationTick", tick); result.put("accounts", selected);
        result.put("totalAccounts", accounts.size()); result.put("returnedAccounts", selected.size()); result.put("offset", offset);
        result.put("nextOffset", offset + selected.size() < accounts.size() ? offset + selected.size() : null);
        coverage(result, city, accounts); return result;
    }
    public static Map<String, Object> list(ServerWorld world, String name) { return list(world, name, 0); }
    private static void coverage(Map<String, Object> result, CityRegistryState.City city, List<Account> accounts) {
        long personal = accounts.stream().filter(a -> a.kind() == Kind.PERSONAL).count();
        long registeredLiving = accounts.stream().filter(a -> a.kind() == Kind.PERSONAL
                && Boolean.TRUE.equals(city.residents().get(a.residentId()))).count();
        result.put("registeredAccounts", accounts.size()); result.put("registeredPersonalAccounts", personal);
        result.put("citizenRecords", city.residents().size()); result.put("livingCitizens", city.living());
        result.put("unregisteredLivingCitizens", city.living() - registeredLiving);
        result.put("coverageScope", "registered-accounts-only; not village total wealth or map money supply");
    }
    public static Map<String, Object> wealth(ServerWorld world, String name) { return wealth(world, name, null); }
    public static Map<String, Object> group(ServerWorld world, String name, List<UUID> accountIds) {
        if (accountIds == null || accountIds.isEmpty() || accountIds.size() > MAX_GROUP)
            throw new IllegalArgumentException("economy-group-capacity");
        return wealth(world, name, List.copyOf(accountIds));
    }
    private static Map<String, Object> wealth(ServerWorld world, String name, List<UUID> accountIds) {
        thread(world); var registry = EmeraldAccountRegistryState.lookup(world); var cities = cities(world); var city = city(cities, name);
        if (registry == null) { if (accountIds != null) throw new IllegalArgumentException("economy-account-not-found"); return notInitialized(city.id()); }
        if (!registry.writable()) throw new IllegalStateException(registry.diagnostic());
        var accounts = registry.forCity(city.id()); var selected = new ArrayList<Account>();
        if (accountIds == null) selected.addAll(accounts);
        else for (UUID id : new LinkedHashSet<>(accountIds)) {
            var account = registry.account(id);
            if (account == null || !account.cityId().equals(city.id())) throw new IllegalArgumentException("economy-group-account-not-in-city");
            selected.add(account);
        }
        long tick = world.getTime(); var wealth = aggregate(selected.stream().map(a -> observe(world, cities, registry, a, tick)).toList());
        var result = new LinkedHashMap<String, Object>(); result.put("kind", accountIds == null ? "registered-city" : "requested-group");
        result.put("currency", CURRENCY); result.put("spendable", false); result.put("cityId", city.id()); result.put("saveScopeId", registry.saveScopeId());
        result.put("observationTick", tick); result.put("total", wealth.total()); result.put("knownSubtotal", wealth.knownSubtotal());
        result.put("knownAccounts", wealth.knownAccounts()); result.put("unknownAccounts", wealth.unknownAccounts()); result.put("complete", wealth.complete());
        result.put("selectedAccounts", selected.stream().map(Account::accountId).toList());
        result.put("ranking", wealth.ranking().stream().limit(PAGE_SIZE).map(EmeraldAccountService::toMap).toList());
        result.put("unknown", wealth.unknown().stream().limit(PAGE_SIZE).map(EmeraldAccountService::toMap).toList());
        result.put("rankingTruncated", wealth.ranking().size() > PAGE_SIZE); result.put("unknownTruncated", wealth.unknown().size() > PAGE_SIZE);
        coverage(result, city, accounts); return result;
    }
    public static Map<String, Object> toMap(Observation value) {
        var account = value.account(); var result = new LinkedHashMap<String, Object>();
        result.put("saveScopeId", value.saveScopeId()); result.put("accountId", account.accountId()); result.put("kind", account.kind());
        result.put("cityId", account.cityId()); result.put("ownerId", account.ownerId()); result.put("custodyId", account.custodyId());
        result.put("registrationId", account.registrationId()); result.put("dimension", account.dimension()); result.put("residentId", account.residentId());
        result.put("barrelPos", account.barrelPos() == null ? null : List.of(account.barrelPos().getX(), account.barrelPos().getY(), account.barrelPos().getZ()));
        result.put("status", value.status()); result.put("reason", value.reason()); result.put("emeraldCount", value.emeraldCount());
        result.put("observationTick", value.observationTick()); result.put("persistence", value.persistence()); result.put("custodyLocked", value.custodyLocked());
        result.put("profession", value.profession()); result.put("emeraldSlots", value.emeraldSlots()); result.put("currency", CURRENCY); result.put("spendable", false);
        result.put("inventorySize", value.inventorySize());
        result.put("income", null); result.put("expense", null); result.put("reserved", null); result.put("available", null);
        result.put("history", "unknown"); result.put("payment", "ordinary-transfer-with-server-authorization"); return result;
    }
}
