package dev.zyzy.jev.city;

import net.minecraft.block.entity.BarrelBlockEntity;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.TypeFilter;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import java.util.*;
import java.util.function.Supplier;
import static dev.zyzy.jev.city.CityFoodAuditTotals.Cause.*;

/** Opt-in server-thread diagnostic, scoped to one city in one live server. Never sent to a model. */
public final class CityFoodAudit {
    private CityFoodAudit() { }
    private static final Map<MinecraftServer, Session> sessions = new IdentityHashMap<>();
    private static final ThreadLocal<NativeHarvestObservation> harvestContext = new ThreadLocal<>();
    private static final ThreadLocal<NativeFoodWorkObservation> foodWorkContext = new ThreadLocal<>();
    private static final int MAX_LOADED_ITEMS = 256;
    /** Correlates acceptance and termination without retaining mutable game objects. */
    public record OrderEvent(long tick, UUID worker, UUID controller, UUID chief, String action, long order,
                             String source, String phase, String result, int x, int y, int z,
                             long actualCounterDelta) { }
    /** Successful new city production only; these item totals are not a complete multi-food equation. */
    public record CityYieldEvent(long tick, UUID worker, int x, int y, int z, String crop,
                                 Map<String, Integer> gross, Map<String, Integer> replanted,
                                 Map<String, Integer> net) {
        public CityYieldEvent {
            gross = Map.copyOf(gross); replanted = Map.copyOf(replanted); net = Map.copyOf(net);
        }
    }
    /** Harvest items are successful ground spawns; plant items are observed seed decreases, not AI yield. */
    public record NativeCropEvent(long tick, UUID worker, int x, int y, int z, String crop, String phase,
                                  boolean applied, boolean withinOriginalScope, Map<String, Integer> items,
                                  boolean quantitiesKnown, Integer seedBefore, Integer seedAfter) {
        public NativeCropEvent { items = Map.copyOf(items); }
    }
    private static final class NativeHarvestObservation {
        final Session session;
        final UUID worker;
        final BlockPos pos;
        final String crop;
        final boolean registered;
        final Map<String, Integer> drops = new LinkedHashMap<>();
        boolean known = true;
        NativeHarvestObservation(Session session, UUID worker, BlockPos pos, String crop, boolean registered) {
            this.session=session; this.worker=worker; this.pos=pos.toImmutable(); this.crop=crop; this.registered=registered;
        }
    }
    /** Counts only; absent/invalid inventory snapshots stay unknown, never zero-filled. */
    public record FoodWorkEvent(long tick, UUID worker, String phase, boolean operationCompleted,
                                Map<String,Integer> inventoryBefore, Map<String,Integer> inventoryAfter,
                                Map<String,Integer> spawnedItems, boolean spawnedQuantitiesKnown) {
        public FoodWorkEvent {
            inventoryBefore = inventoryBefore == null ? null : Map.copyOf(inventoryBefore);
            inventoryAfter = inventoryAfter == null ? null : Map.copyOf(inventoryAfter);
            spawnedItems = Map.copyOf(spawnedItems);
        }
    }
    public record CityBreadEvent(long tick, UUID worker, int x, int y, int z, int wheatConsumed, int breadProduced) { }
    private static final class NativeFoodWorkObservation {
        final Session session;
        final Map<String,Integer> spawned = new LinkedHashMap<>();
        boolean known = true;
        NativeFoodWorkObservation(Session session) { this.session = session; }
    }
    private record NativePlantObservation(long tick, BlockPos pos, String crop, boolean placed,
                                           boolean registered, Item seed, int before) { }
    static final class OrderEvents {
        private final ArrayDeque<OrderEvent> recent = new ArrayDeque<>();
        private long evicted;
        void add(OrderEvent event) {
            if (recent.size() == 64) { recent.removeFirst(); evicted++; }
            recent.addLast(event);
        }
        List<OrderEvent> snapshot() { return List.copyOf(recent); }
        long evicted() { return evicted; }
    }
    public record GroundPickupSnapshot(long tick, UUID city, UUID item, UUID recipient,
                                       int beforeGround, int beforeRecipient, boolean internal) { }
    /** Immutable, bounded diagnostics only; these values never adjust the food equation. */
    public record GroundPickupEvent(long tick, UUID item, UUID recipient, String recipientKind,
                                   int beforeGround, int afterGround, int beforeRecipient, int afterRecipient,
                                   boolean internal) {
        public String diagnostic() {
            if (beforeGround < 0 || beforeGround > 64 || afterGround < 0 || afterGround > 64
                    || beforeRecipient < 0 || beforeRecipient > 4096 || afterRecipient < 0 || afterRecipient > 4096)
                return "ground-pickup-observation-invalid";
            if (internal && beforeGround + beforeRecipient != afterGround + afterRecipient)
                return "internal-ground-pickup-mismatch";
            if (!internal && afterGround < beforeGround) return "external-ground-pickup";
            return "none";
        }
    }
    static final class GroundPickupEvents {
        private final ArrayDeque<GroundPickupEvent> recent = new ArrayDeque<>();
        void add(GroundPickupEvent event) {
            if (recent.size() == 64) recent.removeFirst();
            recent.addLast(event);
        }
        List<GroundPickupEvent> snapshot() { return List.copyOf(recent); }
    }
    private record Point(long tick, long personal, long stock, long ground, long meals,
                         int groundEntities, boolean complete, String reason) {
        long total() { return personal + stock + ground; }
    }
    private static final class Session {
        final ServerWorld world;
        final CityRegistryState.City original;
        final List<CityRegistryState.CropPlot> originalCropPlots;
        final Point initial;
        final CityFoodAuditTotals totals = new CityFoodAuditTotals();
        final GroundPickupEvents groundPickups = new GroundPickupEvents();
        final OrderEvents orders = new OrderEvents();
        final ArrayDeque<CityYieldEvent> cityYields = new ArrayDeque<>();
        long cityYieldsEvicted;
        final ArrayDeque<NativeCropEvent> nativeCrops = new ArrayDeque<>();
        final Map<UUID, NativePlantObservation> nativePlanting = new HashMap<>();
        long nativeCropsEvicted;
        final ArrayDeque<FoodWorkEvent> foodWork = new ArrayDeque<>();
        long foodWorkEvicted;
        final ArrayDeque<CityBreadEvent> cityBread = new ArrayDeque<>();
        long cityBreadEvicted;
        boolean nonCarrotMealObserved;
        boolean nonCarrotProductionObserved;
        String invalid = "none";
        Session(ServerWorld world, CityRegistryState.City city, Point initial) {
            this.world = world; this.original = city; this.initial = initial;
            this.originalCropPlots = CityRegistryState.get(world).cropPlots(city.id());
        }
        void invalidate(String reason) { if (invalid.equals("none")) invalid = reason; }
    }
    public static int countCarrots(Inventory inventory) {
        return countCarrots(inventory, 27);
    }
    private static int countCarrots(Inventory inventory, int slotLimit) {
        if (inventory.size() < 0 || inventory.size() > slotLimit) return -1;
        int count = 0;
        for (int i = 0; i < inventory.size(); i++) {
            var stack = inventory.getStack(i);
            if (!stack.isOf(Items.CARROT)) continue;
            if (stack.getCount() < 0 || stack.getCount() > 64) return -1;
            count += stack.getCount();
        }
        return count;
    }
    public static boolean enabled(World world) {
        return world instanceof ServerWorld serverWorld && sessions.containsKey(serverWorld.getServer());
    }
    public static Map<String, Object> start(ServerWorld world, CityRegistryState.City city) {
        if (city == null) throw new IllegalArgumentException("city-not-found");
        if (sessions.containsKey(world.getServer())) throw new IllegalStateException("audit-already-active");
        Point initial = capture(world, city);
        if (!initial.complete()) throw new IllegalStateException("audit-start-incomplete:" + initial.reason());
        sessions.put(world.getServer(), new Session(world, city, initial));
        return inspect(world, city);
    }
    public static void release(MinecraftServer server) { sessions.remove(server); }
    /** This legacy equation counts carrots only; another food's meal cannot be charged as a carrot. */
    public static void nonCarrotMeal(ServerWorld world, UUID cityId) {
        Session session = sessions.get(world.getServer());
        if (session != null && session.world == world && session.original.id().equals(cityId)) {
            session.nonCarrotMealObserved = true;
            session.invalidate("non-carrot-meal-outside-carrot-audit");
        }
    }
    public static Map<String, Object> stop(ServerWorld world, CityRegistryState.City city) {
        Map<String, Object> result = inspect(world, city);
        sessions.remove(world.getServer());
        return result;
    }
    public static Map<String, Object> inspect(ServerWorld world, CityRegistryState.City city) {
        Session session = sessions.get(world.getServer());
        if (city == null || session == null || session.world != world || !session.original.id().equals(city.id()))
            throw new IllegalArgumentException("audit-not-active-for-city");
        if (!session.original.residents().equals(city.residents())
                || !session.original.barrels().equals(city.barrels())
                || !session.original.carrotPlots().equals(city.carrotPlots())
                || !session.originalCropPlots.equals(CityRegistryState.get(world).cropPlots(city.id()))
                || !session.original.center().equals(city.center()) || session.original.radius() != city.radius())
            session.invalidate("audit-boundary-changed");
        Point current = capture(world, city);
        if (!current.complete()) session.invalidate(current.reason());
        long meals = current.meals() - session.initial.meals();
        if (meals < 0) session.invalidate("meal-ledger-regressed");
        if (!session.totals.valid()) session.invalidate("counter-capacity");
        Long expected = session.nonCarrotMealObserved || session.nonCarrotProductionObserved ? null
                : session.totals.expected(session.initial.total(), Math.max(0, meals));
        if (expected != null && current.complete() && current.total() != expected)
            session.invalidate("unexplained-physical-residual");
        var result = new LinkedHashMap<String, Object>();
        result.put("city", city.name()); result.put("cityId", city.id().toString());
        result.put("source", "admin-physical-audit-not-chief-observation");
        result.put("persistent", false); result.put("initial", session.initial); result.put("current", current);
        result.put("counters", session.totals.counters()); result.put("mealsConsumed", meals);
        result.put("mealsConsumedScope", "all-food-portions");
        result.put("carrotEquationAvailable", expected != null);
        result.put("expectedTotal", expected); result.put("actualTotal", current.total());
        result.put("residual", expected == null ? null : current.total() - expected);
        result.put("completeObservation", session.invalid.equals("none") && current.complete());
        result.put("diagnostic", session.invalid);
        result.put("recentGroundPickups", session.groundPickups.snapshot());
        result.put("groundPickupEventLimit", 64);
        result.put("recentOrders", session.orders.snapshot());
        result.put("orderEventLimit", 64);
        result.put("orderEventsEvicted", session.orders.evicted());
        result.put("cityYieldEvents", List.copyOf(session.cityYields));
        result.put("cityYieldEventsEvicted", session.cityYieldsEvicted);
        result.put("cityYieldScope", "successful-new-city-yield-only; item counts, not components; excludes native, legacy, labor and enterprise production; not full multi-food conservation");
        result.put("nativeCropEvents", List.copyOf(session.nativeCrops));
        result.put("nativeCropEventsEvicted", session.nativeCropsEvicted);
        result.put("nativeCropScope", "this-boot native farming observations only; harvest items are spawned drops, plant items are observed seed inventory decreases around planting, not isolated causal proof; no full multi-food conservation");
        result.put("foodWorkEvents", List.copyOf(session.foodWork));
        result.put("foodWorkEventsEvicted", session.foodWorkEvicted);
        result.put("foodWorkScope", "this-boot changed native baking/compost inventory snapshots and successful spawned items; item counts only, unknown snapshots null; not full multi-food conservation");
        result.put("cityBreadEvents", List.copyOf(session.cityBread));
        result.put("cityBreadEventsEvicted", session.cityBreadEvicted);
        result.put("cityBreadScope", "successful explicit AI one-batch recipes only; no native attribution or full multi-food conservation");
        result.put("equationMatched", expected != null && session.invalid.equals("none")
                && current.complete() && current.total() == expected);
        result.put("terminalLossTracking", false); result.put("externalMutationTracking", false);
        result.put("observedTerminalLossPaths", List.of("item-age-6000-expiry", "item-damage-destruction"));
        result.put("uncoveredTerminalLossPaths", List.of("external-kill-or-discard", "void-removal",
                "resident-death-inventory", "cross-charter-or-dimension-transfer", "unloaded-items"));
        result.put("fullConservationVerified", false);
        return result;
    }
    /** Opt-in evidence only. Never changes permissions, production totals, or model observations. */
    public static void orderEvent(ServerWorld world, UUID cityId, UUID worker, UUID controller, UUID chief,
                                  String action, long order, String source, String phase,
                                  String result, BlockPos target, long actualCounterDelta) {
        Session session = sessions.get(world.getServer());
        if (session == null || session.world != world || cityId == null
                || !session.original.id().equals(cityId)) return;
        session.orders.add(new OrderEvent(world.getTime(), worker, controller, chief, action, order, source,
                phase, result, target.getX(), target.getY(), target.getZ(), actualCounterDelta));
    }
    /** The item establishes the audited scope, including recipients outside the registered society. */
    private static GroundPickupSnapshot beginPickup(ItemEntity item, Entity recipient, Inventory inventory,
                                                    boolean player) {
        if (!(item.getWorld() instanceof ServerWorld world)) return null;
        Session session = sessions.get(world.getServer());
        if (session == null || session.world != world || item.isRemoved()
                || !session.original.contains(item.getBlockPos()) || !item.getStack().isOf(Items.CARROT)) return null;
        return new GroundPickupSnapshot(world.getTime(), session.original.id(), item.getUuid(), recipient.getUuid(),
                item.getStack().getCount(), countCarrots(inventory, player ? 64 : 27),
                !player && internalPickupRecipient(session, recipient));
    }
    private static boolean internalPickupRecipient(Session session, Entity recipient) {
        if (!(recipient instanceof VillagerEntity resident) || recipient.getWorld() != session.world
                || !resident.isAlive() || resident.isRemoved() || !session.original.contains(resident.getBlockPos())
                || !Boolean.TRUE.equals(session.original.residents().get(recipient.getUuid()))) return false;
        var registry = CityRegistryState.get(session.world);
        var owner = registry.writable() ? registry.residentOwner(recipient.getUuid()) : null;
        return owner != null && owner.id().equals(session.original.id())
                && Boolean.TRUE.equals(owner.residents().get(recipient.getUuid()));
    }
    public static void observeVillagerPickup(VillagerEntity recipient, ItemEntity item, Runnable operation) {
        GroundPickupSnapshot before = beginPickup(item, recipient, recipient.getInventory(), false);
        if (before == null) { operation.run(); return; }
        try { operation.run(); }
        finally { finishPickup(before, item, recipient, recipient.getInventory(), false); }
    }
    public static GroundPickupSnapshot beforePlayerPickup(ItemEntity item, PlayerEntity player) {
        return beginPickup(item, player, player.getInventory(), true);
    }
    public static void afterPlayerPickup(GroundPickupSnapshot before, ItemEntity item, PlayerEntity player) {
        if (before != null) finishPickup(before, item, player, player.getInventory(), true);
    }
    private static void finishPickup(GroundPickupSnapshot before, ItemEntity item, Entity recipient,
                                     Inventory inventory, boolean player) {
        if (!(item.getWorld() instanceof ServerWorld world)) return;
        Session session = sessions.get(world.getServer());
        if (session == null || !session.original.id().equals(before.city())) return;
        if (!item.getUuid().equals(before.item()) || !recipient.getUuid().equals(before.recipient())) {
            session.invalidate("ground-pickup-identity-changed"); return;
        }
        int afterGround = item.isRemoved() ? 0
                : item.getStack().isOf(Items.CARROT) ? item.getStack().getCount() : 0;
        var event = new GroundPickupEvent(before.tick(), before.item(), before.recipient(), player ? "player" : "villager",
                before.beforeGround(), afterGround, before.beforeRecipient(), countCarrots(inventory, player ? 64 : 27),
                before.internal() && internalPickupRecipient(session, recipient));
        session.groundPickups.add(event);
        if (!event.diagnostic().equals("none")) session.invalidate(event.diagnostic());
    }
    private static Session member(ServerWorld world, VillagerEntity worker) {
        Session session = sessions.get(world.getServer());
        if (session == null || session.world != world || !session.original.residents().containsKey(worker.getUuid())) return null;
        var owner = CityRegistryState.get(world).residentOwner(worker.getUuid());
        if (worker.getWorld() != world || owner == null || !owner.id().equals(session.original.id())) {
            session.invalidate("resident-scope-changed"); return null;
        }
        if (!session.originalCropPlots.equals(CityRegistryState.get(world).cropPlots(owner.id())))
            session.invalidate("audit-crop-boundary-changed");
        return session;
    }
    private static boolean originalCrop(Session session, BlockPos pos, String crop) {
        var type=CityRegistryState.CropType.fromLegacyCropName(crop);
        return type!=null&&session.originalCropPlots.stream().anyMatch(p -> p.pos().equals(pos)&&p.type()==type);
    }
    private static void nativeEvent(Session session, NativeCropEvent event) {
        if(session.nativeCrops.size()==64){session.nativeCrops.removeFirst();session.nativeCropsEvicted++;}
        session.nativeCrops.addLast(event);
        if(!event.crop().equals("carrots")) {
            session.nonCarrotProductionObserved=true;
            session.invalidate("non-carrot-production-outside-carrot-audit");
        }
    }
    public static boolean nativeHarvest(ServerWorld world, VillagerEntity farmer, BlockPos pos, Supplier<Boolean> operation) {
        Session session = member(world, farmer);
        if (session == null) return operation.get();
        var view=new LoadedBlockView(world);
        String crop=dev.zyzy.jev.village.VillageFarmHarvest.cropName(view.getBlockState(pos));
        boolean registered=view.complete()&&originalCrop(session,pos,crop);
        if(!registered)session.invalidate("native-unregistered-or-changed-crop");
        var observed=new NativeHarvestObservation(session,farmer.getUuid(),pos,crop,registered);
        var previous=harvestContext.get(); harvestContext.set(observed);
        try {
            boolean applied=operation.get();
            nativeEvent(session,new NativeCropEvent(world.getTime(),farmer.getUuid(),pos.getX(),pos.getY(),pos.getZ(),
                    crop,"harvest",applied,registered,observed.drops,observed.known,null,null));
            return applied;
        }
        finally { if (previous == null) harvestContext.remove(); else harvestContext.set(previous); }
    }
    public static boolean spawnNativeDrop(World world, Entity entity, Supplier<Boolean> operation) {
        var observed=harvestContext.get();
        Session session=observed==null?null:observed.session;
        int count = entity instanceof ItemEntity item && item.getStack().isOf(Items.CARROT) ? item.getStack().getCount() : 0;
        ItemStack actual=entity instanceof ItemEntity item?item.getStack().copy():ItemStack.EMPTY;
        boolean spawned = spawnNativeFoodWorkDrop(world, entity, operation);
        if(spawned&&session!=null&&session.world==world&&!actual.isEmpty()) {
            String id=Registries.ITEM.getId(actual.getItem()).toString();
            int total=observed.drops.values().stream().mapToInt(Integer::intValue).sum();
            if(actual.getCount()<1||actual.getCount()>513||total+actual.getCount()>513
                    ||!observed.drops.containsKey(id)&&observed.drops.size()>=9) {
                observed.known=false;session.invalidate("native-drop-count-unknown");
            } else observed.drops.merge(id,actual.getCount(),Math::addExact);
            if(count>0&&observed.registered&&observed.crop.equals("carrots"))session.totals.add(NATIVE_PRODUCED,count);
        }
        return spawned;
    }
    private static Map<String,Integer> inventoryItems(Inventory inventory) {
        if (inventory.size() != 8) return null;
        var counts = new LinkedHashMap<String,Integer>();
        for (int slot=0; slot<8; slot++) {
            var stack = inventory.getStack(slot);
            if (stack == null || stack.getCount()<0 || !stack.isEmpty() && stack.getCount()>inventory.getMaxCount(stack)) return null;
            if (!stack.isEmpty()) counts.merge(Registries.ITEM.getId(stack.getItem()).toString(),stack.getCount(),Math::addExact);
        }
        return Map.copyOf(counts);
    }
    private static void foodWorkEvent(Session session, FoodWorkEvent event) {
        if (session.foodWork.size()==64) { session.foodWork.removeFirst(); session.foodWorkEvicted++; }
        session.foodWork.addLast(event);
    }
    /** Wraps the real native operation, without invoking it a second time or altering its result. */
    public static void nativeFoodWork(ServerWorld world, VillagerEntity farmer, String phase, Runnable operation) {
        var session = member(world,farmer);
        if (session == null) { operation.run(); return; }
        var before = inventoryItems(farmer.getInventory());
        var observed = new NativeFoodWorkObservation(session);
        var previous = foodWorkContext.get(); foodWorkContext.set(observed);
        boolean completed = false;
        try { operation.run(); completed = true; }
        finally {
            var after = inventoryItems(farmer.getInventory());
            if (!completed || before == null || after == null || !before.equals(after) || !observed.spawned.isEmpty() || !observed.known)
                foodWorkEvent(session,new FoodWorkEvent(world.getTime(),farmer.getUuid(),phase,completed,before,after,observed.spawned,observed.known));
            if (previous == null) foodWorkContext.remove(); else foodWorkContext.set(previous);
        }
    }
    /** Exact World.spawnEntity result from fixed native drop call sites, not the returned-but-unspawned ItemEntity. */
    public static boolean spawnNativeFoodWorkDrop(World world, Entity entity, Supplier<Boolean> operation) {
        var observed = foodWorkContext.get();
        ItemStack stack = observed != null && entity instanceof ItemEntity item ? item.getStack().copy() : ItemStack.EMPTY;
        boolean spawned = operation.get();
        if (spawned && observed != null && observed.session.world == world && !stack.isEmpty()) {
            int total=observed.spawned.values().stream().mapToInt(Integer::intValue).sum();
            var id=Registries.ITEM.getId(stack.getItem()).toString();
            if(stack.getCount()<1 || stack.getCount()>512 || total+stack.getCount()>512
                    || !observed.spawned.containsKey(id) && observed.spawned.size()>=9) observed.known=false;
            else observed.spawned.merge(id,stack.getCount(),Math::addExact);
        }
        return spawned;
    }
    public static void javaCityBread(ServerWorld world, VillagerEntity farmer, BlockPos station) {
        var session = member(world,farmer); if (session == null) return;
        // An executed 3->1 recipe is its own result, not an inventory image or native/carrot production count.
        if(session.cityBread.size()==64) { session.cityBread.removeFirst(); session.cityBreadEvicted++; }
        session.cityBread.addLast(new CityBreadEvent(world.getTime(),farmer.getUuid(),station.getX(),station.getY(),station.getZ(),3,1));
    }
    public static void nativePlant(ServerWorld world, VillagerEntity farmer, BlockPos pos, BlockState planted, boolean placed) {
        Session session = member(world, farmer);
        if (session == null) return;
        String crop=dev.zyzy.jev.village.VillageFarmHarvest.cropName(planted);
        boolean registered=originalCrop(session,pos,crop);
        if(!registered)session.invalidate("native-unregistered-or-changed-plant");
        Item seed=planted.isOf(Blocks.CARROTS)?Items.CARROT:planted.isOf(Blocks.POTATOES)?Items.POTATO:
                planted.isOf(Blocks.BEETROOTS)?Items.BEETROOT_SEEDS:planted.isOf(Blocks.WHEAT)?Items.WHEAT_SEEDS:null;
        if(seed==null){session.invalidate("native-plant-type-unknown");return;}
        // The existing native hook is before FarmerVillagerTask decrements its seed stack.
        // Its RETURN hook observes the real post-step inventory, including any other intervening change.
        session.nativePlanting.put(farmer.getUuid(),new NativePlantObservation(world.getTime(),pos.toImmutable(),crop,
                placed,registered,seed,countItem(farmer.getInventory(),seed)));
        if(registered&&planted.isOf(Blocks.CARROTS))session.totals.add(placed?NATIVE_PLANTED:NATIVE_PLANT_FAILED,1);
    }
    private static int countItem(Inventory inventory,Item item) {
        if(inventory.size()!=8)return -1;
        int count=0;
        for(int slot=0;slot<inventory.size();slot++) {
            var stack=inventory.getStack(slot);
            if(stack.getCount()<0||stack.getCount()>inventory.getMaxCount(stack))return -1;
            if(stack.isOf(item))count+=stack.getCount();
        }
        return count;
    }
    public static void nativeSeeds(ServerWorld world, VillagerEntity farmer, int before, int after) {
        delta(world, farmer, before, after, NATIVE_SEEDS);
        Session session=member(world,farmer);if(session==null)return;
        var planted=session.nativePlanting.remove(farmer.getUuid());if(planted==null)return;
        int actualAfter=countItem(farmer.getInventory(),planted.seed());
        boolean known=planted.tick()==world.getTime()&&planted.before()>=0&&actualAfter>=0&&actualAfter<=planted.before();
        Map<String,Integer> decrease=known&&planted.before()>actualAfter
                ?Map.of(Registries.ITEM.getId(planted.seed()).toString(),planted.before()-actualAfter):Map.of();
        if(!known)session.invalidate("native-seed-delta-unknown");
        var pos=planted.pos();
        nativeEvent(session,new NativeCropEvent(world.getTime(),farmer.getUuid(),pos.getX(),pos.getY(),pos.getZ(),
                planted.crop(),"plant",planted.placed(),planted.registered(),decrease,known,planted.before(),actualAfter));
    }
    public static void breeding(ServerWorld world, VillagerEntity resident, int before, int after) {
        delta(world, resident, before, after, BREEDING_CARROTS);
    }
    private static void delta(ServerWorld world, VillagerEntity resident, int before, int after, CityFoodAuditTotals.Cause cause) {
        Session session = member(world, resident);
        if (session == null) return;
        if (before < 0 || after < 0 || after > before) { session.invalidate("inventory-delta-invalid"); return; }
        session.totals.add(cause, before - after);
    }
    public static void javaHarvest(ServerWorld world, VillagerEntity farmer, BlockPos crop, int produced) {
        Session session = member(world, farmer);
        if (session == null) return;
        if (!session.original.carrotPlots().contains(crop) || produced <= 0) { session.invalidate("java-harvest-scope"); return; }
        session.totals.add(JAVA_PRODUCED, produced); session.totals.add(JAVA_SEEDS, 1);
    }
    /** Called after the crop and all net drops were actually installed, never for a rejected sample. */
    public static void javaCityYield(ServerWorld world, VillagerEntity farmer, BlockPos pos, CityCropHarvest.Result actual) {
        Session session = member(world, farmer);
        if (session == null || !actual.harvested()) return;
        if (!originalCrop(session, pos, actual.crop())) {
            session.invalidate("java-city-yield-scope"); return;
        }
        if (session.cityYields.size() == 64) { session.cityYields.removeFirst(); session.cityYieldsEvicted++; }
        session.cityYields.addLast(new CityYieldEvent(world.getTime(), farmer.getUuid(), pos.getX(), pos.getY(), pos.getZ(),
                actual.crop(), actual.gross(), actual.replanted(), actual.net()));
        // Preserve the exact old carrot equation only when every actual unit belongs to that scope.
        if (actual.crop().equals("carrots") && actual.gross().keySet().equals(Set.of("minecraft:carrot"))
                && actual.replanted().equals(Map.of("minecraft:carrot", 1))
                && actual.net().keySet().stream().allMatch("minecraft:carrot"::equals)) {
            javaHarvest(world, farmer, pos, actual.grossProduce());
        } else {
            session.nonCarrotProductionObserved = true;
            session.invalidate("non-carrot-production-outside-carrot-audit");
        }
    }
    /** Called only at vanilla's age >= 6000 discard, never its empty-stack cleanup or merge. */
    public static void expiredGroundItem(ItemEntity item, Runnable discard) {
        terminalGroundItem(item, GROUND_EXPIRED, discard);
    }
    /** Called only at vanilla ItemEntity.damage's health <= 0 discard, never ordinary pickup. */
    public static void destroyedGroundItem(ItemEntity item, Runnable discard) {
        terminalGroundItem(item, GROUND_DESTROYED, discard);
    }
    private static void terminalGroundItem(ItemEntity item, CityFoodAuditTotals.Cause cause, Runnable discard) {
        Session session = item.getWorld() instanceof ServerWorld world ? sessions.get(world.getServer()) : null;
        if (session == null || session.world != item.getWorld() || item.isRemoved()
                || !session.original.contains(item.getBlockPos()) || !item.getStack().isOf(Items.CARROT)) {
            discard.run(); return;
        }
        // Save the actual pre-discard stack, not a theoretical yield or a later inventory residual.
        int carrots = item.getStack().getCount();
        if (carrots <= 0 || carrots > 64) session.invalidate("terminal-ground-stack-invalid");
        discard.run();
        if (!item.isRemoved() || item.getRemovalReason() != Entity.RemovalReason.DISCARDED) {
            session.invalidate("terminal-ground-removal-unconfirmed"); return;
        }
        if (carrots > 0 && carrots <= 64) session.totals.add(cause, carrots);
    }
    private static Point capture(ServerWorld world, CityRegistryState.City city) {
        long personal = 0, stock = 0, ground = 0, meals = 0;
        String reason = "none";
        if (!world.getRegistryKey().equals(World.OVERWORLD) || !CityRegistryState.get(world).writable()) reason = "registry-unavailable";
        // A physical audit cannot infer items in unloaded parts of its declared charter.
        for (int x = (city.center().getX() - city.radius()) >> 4; x <= (city.center().getX() + city.radius()) >> 4; x++)
            for (int z = (city.center().getZ() - city.radius()) >> 4; z <= (city.center().getZ() + city.radius()) >> 4; z++)
                if (!world.isChunkLoaded(new BlockPos(x << 4, city.center().getY(), z << 4))) reason = "charter-chunk-unloaded";
        for (var entry : city.residents().entrySet()) {
            var entity = world.getEntity(entry.getKey());
            if (!entry.getValue() || !(entity instanceof VillagerEntity resident) || !resident.isAlive()
                    || !city.contains(resident.getBlockPos())) { reason = "resident-unavailable"; continue; }
            int carrots = countCarrots(resident.getInventory());
            var food = ((ResidentFoodAccess) resident).jev$foodState();
            if (carrots < 0 || !food.writable() || food.city() != null && !city.id().equals(food.city())) {
                reason = "resident-inventory-or-ledger-unknown"; continue;
            }
            personal += carrots; meals += food.meals();
        }
        var view = new LoadedBlockView(world);
        for (BlockPos pos : city.barrels()) {
            var entity = view.getBlockEntity(pos);
            if (!(entity instanceof BarrelBlockEntity barrel) || barrel.getLootTable() != null) { reason = "barrel-unavailable"; continue; }
            int carrots = countCarrots(barrel);
            if (carrots < 0) reason = "barrel-inventory-unknown"; else stock += carrots;
        }
        if (!view.complete()) reason = "barrel-unloaded";
        // The native capped iterator avoids allocating an unbounded entity result list.
        var items = new ArrayList<ItemEntity>();
        world.collectEntitiesByType(TypeFilter.instanceOf(ItemEntity.class), entity -> true, items, MAX_LOADED_ITEMS + 1);
        if (items.size() > MAX_LOADED_ITEMS) reason = "loaded-item-capacity";
        int groundEntities = 0;
        for (ItemEntity item : items) if (!item.isRemoved() && city.contains(item.getBlockPos()) && item.getStack().isOf(Items.CARROT)) {
            int count = item.getStack().getCount();
            if (count < 0 || count > 64) reason = "ground-stack-invalid";
            else { ground += count; groundEntities++; }
        }
        return new Point(world.getTime(), personal, stock, ground, meals, groundEntities, reason.equals("none"), reason);
    }
}
