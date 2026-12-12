package dev.zyzy.jev.village;

import dev.zyzy.jev.JevMinecraft;
import dev.zyzy.jev.brain.VillagerController;
import dev.zyzy.jev.debug.VillagerDebugAccess;
import dev.zyzy.jev.city.CityRegistryState;
import dev.zyzy.jev.city.CityFoodObservation;
import dev.zyzy.jev.city.CityFoodScope;
import dev.zyzy.jev.city.CityFoodDemand;
import dev.zyzy.jev.city.CityFarmRotation;
import dev.zyzy.jev.city.LoadedBlockView;
import dev.zyzy.jev.city.CityChiefPlanClock;
import dev.zyzy.jev.city.CityFoodWorkFeedback;
import dev.zyzy.jev.ai.Action;
import dev.zyzy.jev.network.ApiRunLedger;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.block.entity.BarrelBlockEntity;
import net.minecraft.block.Blocks;
import net.minecraft.registry.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.WorldSavePath;
import net.minecraft.village.TradeOffer;
import net.minecraft.village.MerchantInventory;

import java.net.URI;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.BooleanSupplier;

/** Per-server village planning. Entity reads and order application remain on the server thread. */
public final class VillageChiefService {
    public static final String CHIEF_TAG = "jev_village_chief";
    private static final Map<MinecraftServer, VillageChiefService> SERVICES = new IdentityHashMap<>();
    private final MinecraftServer server;
    private final DeepSeekChiefClient client;
    private final boolean localFixture;
    private final Map<UUID, State> chiefs = new LinkedHashMap<>();
    private final Set<VillagerController> activeOrders = Collections.newSetFromMap(new IdentityHashMap<>());
    private final int budget;
    private final ApiRunLedger ledger;
    private final ConcurrentLinkedQueue<CompletableFuture<ApiRunLedger.Snapshot>> accountingWrites = new ConcurrentLinkedQueue<>();
    private final ConcurrentLinkedQueue<Receipt> receipts = new ConcurrentLinkedQueue<>();
    private final Object receiptGate = new Object();
    private int outstandingReceipts;
    private CompletableFuture<ApiRunLedger.Snapshot> intentWrite;
    private boolean ledgerLoaded, ledgerLocked, remoteRequired;
    private volatile boolean closed;
    private volatile boolean transportDisabled;
    private volatile String ledgerError = "none";
    private long modeVersion;
    private int reservedOrdinal, sentThisBoot;
    private int accepted, offered, rejected, tradeCompleted, tradeRejected;
    private int peakPending;
    private int apiSucceeded, apiFailed, apiCancelled;
    private DeepSeekChiefClient.FailureClass lastFailureClass = DeepSeekChiefClient.FailureClass.NONE;
    private String lastFailureCode = "none";
    private long lastLatencyMs = -1, maxLatencyMs;
    private boolean remote;
    private LaborRequest laborRequest;
    private long nextLaborSend;

    private static final class LaborRequest {
        final LaborSnapshot snapshot;
        TreasuryPurchaseSnapshot treasuryPurchase;
        java.util.function.BooleanSupplier purchaseCurrent;
        final CompletableFuture<TreasuryPurchaseAnswer> purchaseResult=new CompletableFuture<>();
        CompletableFuture<TreasuryPurchaseAnswer> purchaseTransport;
        SuccessionSnapshot succession;
        java.util.function.BooleanSupplier successionCurrent;
        final CompletableFuture<SuccessionAnswer> successionResult=new CompletableFuture<>();
        CompletableFuture<SuccessionAnswer> successionTransport;
        final int ordinal;
        final long modeVersion, started = System.nanoTime();
        final CompletableFuture<ApiRunLedger.Snapshot> ack;
        final CompletableFuture<LaborAnswer> result = new CompletableFuture<>();
        CompletableFuture<LaborAnswer> transport;
        LaborRequest(LaborSnapshot snapshot, int ordinal, long modeVersion, CompletableFuture<ApiRunLedger.Snapshot> ack) {
            this.snapshot = snapshot; this.ordinal = ordinal; this.modeVersion = modeVersion; this.ack = ack;
        }
    }

    private VillageChiefService(MinecraftServer server) {
        this.server = server;
        String key = System.getenv("DEEPSEEK_API_KEY");
        String fixtureUrl = System.getenv("DEEPSEEK_CHIEF_FIXTURE_URL");
        localFixture = FabricLoader.getInstance().isDevelopmentEnvironment()
                && fixtureUrl != null && !fixtureUrl.isBlank();
        client = localFixture ? new DeepSeekChiefClient(URI.create(fixtureUrl), "local-fixture-only")
                : key == null || key.isBlank() ? null : new DeepSeekChiefClient(key);
        remote=false;
        budget = ChiefRequestBudget.parse(System.getenv("DEEPSEEK_CHIEF_BUDGET"));
        ledger = ApiRunLedger.localByDefault(server.getSavePath(WorldSavePath.ROOT).resolve("data/jev_api_runs")
                .resolve(localFixture ? "chief-fixture.log" : "deepseek.log"), budget,
                localFixture ? "chief-fixture" : "deepseek");
    }

    public static VillageChiefService get(MinecraftServer server) {
        return SERVICES.computeIfAbsent(server, VillageChiefService::new);
    }

    /** Ledger/mode progress does not require a loaded chief. Registered at END_SERVER_TICK. */
    public static void tick(MinecraftServer server) {
        VillageChiefService service = get(server);
        service.pollLedger();
        if (!service.closed) { service.pollLabor(); service.pollReservations(); }
    }

    public static void shutdown(MinecraftServer server) {
        var service = SERVICES.get(server);
        if (service == null || service.closed) return;
        synchronized (service.receiptGate) {
            service.closed = true;
            service.remote = false;
            service.modeVersion++;
        }
        for (State state : service.chiefs.values()) service.invalidate(state);
        service.cancelLabor();
        synchronized (service.receiptGate) {
            service.drainReceipts();
            if (service.outstandingReceipts == 0) service.ledger.close();
        }
        JevMinecraft.LOGGER.info("Jev chief run closed: {}", service.status());
    }

    public static void release(MinecraftServer server) { shutdown(server); SERVICES.remove(server); }

    public void unload(VillagerEntity entity) {
        State state = chiefs.remove(entity.getUuid());
        if (state != null) {
            invalidate(state);
            for (VillagerController controller : List.copyOf(activeOrders))
                controller.onChiefUnavailable(entity.getUuid());
        }
    }

    /** Called on the server thread even if a distant worker is not currently ticking. */
    public void registerOrder(VillagerController controller) { activeOrders.add(controller); }
    public void releaseOrder(VillagerController controller) { activeOrders.remove(controller); }

    /** Order completion only queues a future server-thread capture; it never dispatches here. */
    public void cityOrderFinished(ServerWorld world,UUID cityId,UUID leader,long epoch,String result) {
        if(cityId==null||leader==null)return;
        State state=chiefs.get(leader);
        var registry=CityRegistryState.get(world);
        var city=registry.residentOwner(leader);
        if(state==null||state.chief.getWorld()!=world||!registry.writable()||city==null
                ||!city.id().equals(cityId)||epoch!=registry.knowledgeEpoch(cityId)
                ||!cityChief(state.chief,city))return;
        state.nextTick=CityChiefPlanClock.completed(world.getTime(),state.nextTick,
                result.equals("harvested")||result.equals("stored"));
    }

    /** An observed terminal fact may arrive while the chief sleeps; it never grants work authority. */
    public void cityPublicWorkResult(ServerWorld world,UUID cityId,UUID leader,long epoch,
                                     Action action,CityFoodWorkFeedback.Status status,String diagnostic) {
        cityPublicWorkResult(world,cityId,leader,epoch,action,status,diagnostic,null);
    }

    public void cityPublicWorkResult(ServerWorld world,UUID cityId,UUID leader,long epoch,
                                     Action action,CityFoodWorkFeedback.Status status,String diagnostic,UUID actor) {
        if(cityId==null||leader==null)return;
        State state=chiefs.get(leader);var registry=CityRegistryState.get(world);
        var city=registry.residentOwner(leader);
        if(state==null||state.chief.getWorld()!=world||!registry.writable()
                ||!cityChiefIdentity(state.chief,city)||!city.id().equals(cityId)
                ||epoch!=registry.knowledgeEpoch(cityId))return;
        bindFoodFeedback(state,world,city,epoch);
        state.foodFeedback.record(world.getTime(),action,status,diagnostic,
                actor==null?null:CityFoodWorkFeedback.residentAlias(cityId,actor));
        state.nextTick=CityChiefPlanClock.completed(world.getTime(),state.nextTick,
                status==CityFoodWorkFeedback.Status.COMPLETED);
    }

    public void cityFoodWorkFinished(ServerWorld world,UUID cityId,UUID leader,long epoch,Action action,String result) {
        cityFoodWorkFinished(world,cityId,leader,epoch,action,result,null);
    }

    public void cityFoodWorkFinished(ServerWorld world,UUID cityId,UUID leader,long epoch,Action action,String result,UUID actor) {
        boolean completed=action==Action.FARM&&result.equals("harvested")
                ||action==Action.STORE&&result.equals("stored")||action==Action.BAKE&&result.equals("baked");
        cityPublicWorkResult(world,cityId,leader,epoch,action,
                completed?CityFoodWorkFeedback.Status.COMPLETED:CityFoodWorkFeedback.Status.FAILED,result,actor);
    }

    private static void bindFoodFeedback(State state,ServerWorld world,CityRegistryState.City city,long epoch) {
        if(state.feedbackWorld!=world) {state.foodFeedback.clear();state.feedbackWorld=world;}
        state.foodFeedback.bind(city.id(),city.leader(),epoch);
    }

    public void onChunkUnload(ServerWorld world, ChunkPos chunk) {
        for (VillagerController controller : List.copyOf(activeOrders))
            controller.onChiefChunkUnload(world, chunk);
    }

    public boolean canAppointSuccessor(VillagerEntity entity){
        if(!(entity.getWorld() instanceof ServerWorld world)||!CityFoodScope.leaderAvailable(entity)||entity.getCommandTags().contains(CHIEF_TAG)
                ||entity.getCommandTags().size()>=net.minecraft.entity.Entity.MAX_COMMAND_TAGS||chiefs.containsKey(entity.getUuid()))return false;
        return world.getEntitiesByClass(VillagerEntity.class,entity.getBoundingBox().expand(32),other->other!=entity&&validChief(other)&&other.squaredDistanceTo(entity)<=32*32).isEmpty();
    }
    /** Called after the nominee's fresh ordinary Jev acceptance, not by an administrative force endpoint. */
    public boolean appointSuccessor(ServerWorld world,UUID cityId,UUID nomination,VillagerEntity entity){
        if(!server.isOnThread()||!server.getTickManager().shouldTick()||world.getTime()>Long.MAX_VALUE-1200||CityRegistryState.get(world).knowledgeEpoch(cityId)>Long.MAX_VALUE-2||!canAppointSuccessor(entity)
                ||!dev.zyzy.jev.city.CityLeaderSuccession.invitationMatches(world,entity,nomination))return false;
        var registry=CityRegistryState.get(world);var city=registry.residentOwner(entity.getUuid());
        if(!dev.zyzy.jev.city.CityLeaderSuccession.atPoint(world,entity))return false;
        var created=new State(entity,0);boolean addedTag=false;
        try {
            addedTag=entity.addCommandTag(CHIEF_TAG);if(!addedTag)return false;chiefs.put(entity.getUuid(),created);
            registry.leader(city.name(),entity.getUuid());registry.finishSuccession(cityId,nomination,"APPOINTED",world.getTime());return true;
        }catch(RuntimeException failed){
            if(chiefs.get(entity.getUuid())==created){registry.withdrawInstalledLeader(city.name(),entity.getUuid());chiefs.remove(entity.getUuid(),created);if(addedTag)entity.removeCommandTag(CHIEF_TAG);}
            return false;
        }
    }

    public boolean appoint(VillagerEntity entity) {
        if (!(entity.getWorld() instanceof ServerWorld world) || !entity.isAlive() || entity.isBaby()) return false;
        if (!world.getEntitiesByClass(VillagerEntity.class, entity.getBoundingBox().expand(32),
                other -> other != entity && validChief(other) && other.squaredDistanceTo(entity) <= 32 * 32)
                .isEmpty()) return false;
        entity.addCommandTag(CHIEF_TAG);
        chiefs.computeIfAbsent(entity.getUuid(), ignored -> new State(entity, 0));
        return true;
    }

    public void revoke(VillagerEntity entity) {
        entity.removeCommandTag(CHIEF_TAG);
        if (entity.getWorld() instanceof ServerWorld world)
        {
            dev.zyzy.jev.city.CityFoodKnowledge.unloaded(world,entity.getUuid());
            VillageStoreState.get(world).unregister(entity.getUuid());
            VillageFarmState.get(world).removeChief(entity.getUuid());
            VillageBuildState.get(world).unregister(entity.getUuid());
        }
        unload(entity);
    }

    /** An online player's explicit request opens a short window for a recommendation, not a transaction. */
    public String requestTrade(ServerPlayerEntity player, VillagerEntity chief) {
        if (!validChief(chief) || player.getWorld() != chief.getWorld()
                || player.squaredDistanceTo(chief) > 24 * 24) return "trade-chief-unavailable";
        var tradeRegistry=CityRegistryState.get((ServerWorld)chief.getWorld());
        if (!tradeRegistry.writable()||tradeRegistry.residentOwner(chief.getUuid()) != null)
            return "city-food-only";
        State state = chiefs.computeIfAbsent(chief.getUuid(), ignored -> new State(chief, 0));
        if (state.pending != null || state.reservation != null) {
            invalidate(state);
            // A consenting player can replace an older village choice without bypassing the request budget.
            state.lastForcedTick = chief.getWorld().getTime() - 20;
        }
        clearProposal(state);
        List<VillagerEntity> nearby = chief.getWorld().getEntitiesByClass(VillagerEntity.class, chief.getBoundingBox().expand(24),
                worker -> worker != chief && worker.isAlive()
                        && legacyMember((ServerWorld)chief.getWorld(),worker))
                .stream().sorted(Comparator.comparingDouble(chief::squaredDistanceTo)).toList();
        int released = 0;
        for (VillagerEntity worker : nearby) {
            if (worker.squaredDistanceTo(player) <= 8 * 8
                    && ((VillagerDebugAccess) worker).jev$prepareChiefTrade(player)
                    && ++released >= 8) break;
        }
        state.tradePlayerId = player.getUuid();
        state.tradeConsentUntil = chief.getWorld().getTime() + 200;
        return plan(chief, true);
    }

    /** Capture vanilla merchant inputs before TradeOffer.depleteBuyItems changes their stacks. */
    public void captureTradeInput(ServerPlayerEntity player, VillagerEntity merchant, MerchantInventory inventory) {
        TradeOffer offer = inventory.getTradeOffer();
        for (State state : chiefs.values()) {
            TradeProposal proposal = state.proposal;
            if (proposal == null || !proposal.playerId().equals(player.getUuid())
                    || !proposal.quote().merchant().equals(merchant.getUuid())) continue;
            if (!(merchant.getWorld() instanceof ServerWorld world)
                    || !legacyMember(world,merchant) || !legacyMember(world,state.chief)) {
                clearProposal(state);state.lastOutcome="trade-scope-changed";continue;
            }
            ItemStack first = inventory.getStack(0), second = inventory.getStack(1);
            boolean source = offer != null
                    && (offer.matchesBuyItems(first, second) || offer.matchesBuyItems(second, first))
                    && (first.isEmpty() || VillageTradeReceipt.has(first, proposal.receipt()))
                    && (second.isEmpty() || VillageTradeReceipt.has(second, proposal.receipt()))
                    && (!first.isEmpty() || !second.isEmpty());
            proposal.recordInput(offer, merchant.getWorld().getTime(), source);
        }
    }

    /** Called only after vanilla MerchantEntity.trade used the offer. No inventory is changed here. */
    public void onVanillaTrade(VillagerEntity merchant, TradeOffer offer, ServerPlayerEntity player) {
        if (!(merchant.getWorld() instanceof ServerWorld world)) return;
        for (State state : chiefs.values()) {
            TradeProposal proposal = state.proposal;
            if (proposal == null || !proposal.playerId().equals(player.getUuid())
                    || !proposal.quote().merchant().equals(merchant.getUuid())) continue;
            VillagerEntity chief = state.chief;
            BlockPos store = VillageStoreState.get(world).forChief(chief.getUuid());
            int index = proposal.quote().offerIndex();
            VillageTradePlan.Stock currentStock = store == null ? null
                    : VillageTradePlan.currentStock(world, store, offer);
            boolean matched = validChief(chief) && chief.getWorld() == world
                    && legacyMember(world,chief) && legacyMember(world,merchant)
                    && world.getTime() <= proposal.until() && player.getWorld() == world
                    && player.squaredDistanceTo(merchant) <= 8 * 8
                    && store != null && store.equals(proposal.store())
                    && index >= 0 && index < merchant.getOffers().size()
                    && merchant.getOffers().get(index) == offer
                    && merchant.getVillagerData().getProfession() == proposal.quote().profession()
                    && offer.getUses() == proposal.quote().uses() + 1
                    && offer.getDisplayedFirstBuyItem().getCount() == proposal.quote().buy().getCount()
                    && net.minecraft.item.ItemStack.areItemsAndComponentsEqual(
                            offer.getDisplayedFirstBuyItem(), proposal.quote().buy())
                    && offer.getDisplayedSecondBuyItem().getCount() == proposal.quote().secondBuy().getCount()
                    && net.minecraft.item.ItemStack.areItemsAndComponentsEqual(
                            offer.getDisplayedSecondBuyItem(), proposal.quote().secondBuy())
                    && net.minecraft.item.ItemStack.areItemsAndComponentsEqual(
                            offer.getSellItem(), proposal.quote().sell())
                    && offer.getSellItem().getCount() == proposal.quote().sell().getCount()
                    && currentStock != null
                    && currentStock.first() <= proposal.quote().stock() - proposal.quote().buy().getCount()
                    && currentStock.second() <= proposal.quote().secondStock()
                            - proposal.quote().secondBuy().getCount()
                    && currentStock.union() <= proposal.quote().unionStock()
                            - proposal.quote().buy().getCount() - proposal.quote().secondBuy().getCount()
                    && proposal.hasPlayerWithdrawal()
                    && proposal.hasSourcedInput(offer, world.getTime());
            clearProposal(state);
            if (matched) {
                tradeCompleted++;
                state.lastOutcome = "trade-completed:" + proposal.provider();
            } else {
                tradeRejected++;
                state.lastOutcome = "trade-not-attributed";
            }
            return;
        }
    }

    /** Observe one server-side container click; only the consenting player's registered barrel counts. */
    public BarrelClickSnapshot beginBarrelClick(ServerPlayerEntity player, BarrelBlockEntity barrel) {
        if (!(player.getWorld() instanceof ServerWorld world)
                || world.getBlockEntity(barrel.getPos()) != barrel) return null;
        for (State state : chiefs.values()) {
            TradeProposal proposal = state.proposal;
            if (proposal == null || !proposal.playerId().equals(player.getUuid())
                    || !proposal.store().equals(barrel.getPos())
                    || world.getTime() > proposal.until()) continue;
            var merchant = world.getEntity(proposal.quote().merchant());
            if (!(merchant instanceof VillagerEntity villager)
                    || !legacyMember(world,villager) || !legacyMember(world,state.chief)
                    || !VillageTradePlan.quoteIntact(villager, proposal.quote())) continue;
            TradeOffer offer = villager.getOffers().get(proposal.quote().offerIndex());
            VillageTradePlan.Stock before = VillageTradePlan.currentStock(world, barrel.getPos(), offer);
            if (before != null) return new BarrelClickSnapshot(state, proposal, world, barrel, offer, before);
        }
        return null;
    }

    public void endBarrelClick(BarrelClickSnapshot click) {
        if (click == null || click.state().proposal != click.proposal()
                || click.world().getBlockEntity(click.barrel().getPos()) != click.barrel()) return;
        VillageTradePlan.Stock after = VillageTradePlan.currentStock(
                click.world(), click.barrel().getPos(), click.offer());
        if (after != null) click.proposal().recordWithdrawal(click.before(), after);
    }

    public record BarrelClickSnapshot(State state, TradeProposal proposal, ServerWorld world,
                                      BarrelBlockEntity barrel, TradeOffer offer,
                                      VillageTradePlan.Stock before) { }

    public boolean registerFarm(VillagerEntity chief, BlockPos pos) {
        if (!validChief(chief) || !(chief.getWorld() instanceof ServerWorld world)
                || chief.getBlockPos().getSquaredDistance(pos) > 24 * 24
                || !world.isChunkLoaded(pos)
                || dev.zyzy.jev.city.CityRegistryState.get(world).cropPlotOwner(pos) != null
                || !world.getBlockState(pos.down()).isOf(Blocks.FARMLAND)
                || !VillageFarmHarvest.supported(world.getBlockState(pos))
                || VillageStoreState.get(world).forChief(chief.getUuid()) == null) return false;
        try{dev.zyzy.jev.city.WoodToolState.requireUnclaimed(world,pos);}catch(IllegalArgumentException e){return false;}
        VillageFarmState farms = VillageFarmState.get(world);
        UUID owner = farms.ownerOf(pos);
        if (owner != null && !owner.equals(chief.getUuid())) {
            var previous = world.getEntity(owner);
            if (previous instanceof VillagerEntity villager && validChief(villager)) return false;
            farms.unregister(owner, pos);
        }
        boolean registered = farms.register(chief.getUuid(), pos);
        if (registered) {
            State state = chiefs.get(chief.getUuid());
            if (state != null) invalidate(state);
        }
        return registered;
    }

    public boolean unregisterFarm(VillagerEntity chief, BlockPos pos) {
        if (!(chief.getWorld() instanceof ServerWorld world)) return false;
        boolean removed = VillageFarmState.get(world).unregister(chief.getUuid(), pos);
        if (removed) {
            State state = chiefs.get(chief.getUuid());
            if (state != null) invalidate(state);
        }
        return removed;
    }

    public boolean registerBuild(VillagerEntity chief, BlockPos anchor) {
        if (!validChief(chief) || !(chief.getWorld() instanceof ServerWorld world)
                || chief.getBlockPos().getSquaredDistance(anchor) > 24 * 24
                || VillageStoreState.get(world).forChief(chief.getUuid()) == null
                || !VillageBuildPlan.areaRegistrable(world, anchor)) return false;
        VillageBuildState builds = VillageBuildState.get(world);
        UUID owner = builds.ownerOf(anchor);
        if (owner != null && !owner.equals(chief.getUuid())) {
            var previous = world.getEntity(owner);
            if (previous instanceof VillagerEntity villager && validChief(villager)) return false;
            builds.unregister(owner);
        }
        boolean registered = builds.register(chief.getUuid(), anchor);
        if (registered) {
            State state = chiefs.get(chief.getUuid());
            if (state != null) invalidate(state);
        }
        return registered;
    }

    public boolean unregisterBuild(VillagerEntity chief) {
        if (!(chief.getWorld() instanceof ServerWorld world)) return false;
        boolean removed = VillageBuildState.get(world).unregister(chief.getUuid());
        if (removed) {
            State state = chiefs.get(chief.getUuid());
            if (state != null) invalidate(state);
        }
        return removed;
    }

    public boolean registerStore(VillagerEntity chief, BlockPos pos) {
        if (!validChief(chief) || !(chief.getWorld() instanceof ServerWorld world)
                || chief.getBlockPos().getSquaredDistance(pos) > 24 * 24
                || !world.isChunkLoaded(pos)
                || !(world.getBlockEntity(pos) instanceof BarrelBlockEntity barrel)
                || barrel.getLootTable() != null) return false;
        if (world.getRegistryKey().equals(net.minecraft.world.World.OVERWORLD)) {
            var civil = dev.zyzy.jev.city.CityRegistryState.get(world);
            try{dev.zyzy.jev.city.WoodToolState.requireUnclaimed(world,pos);}catch(IllegalArgumentException invalid){return false;}
            if (!civil.writable() || civil.barrelOwner(pos) != null) return false;
            var enterprises=dev.zyzy.jev.city.economy.EmeraldEnterpriseState.lookup(world);
            if(enterprises!=null&&(!enterprises.writable()||enterprises.facilityOwner(pos)!=null))return false;
        }
        VillageStoreState stores = VillageStoreState.get(world);
        UUID owner = stores.ownerOf(pos);
        if (owner != null && !owner.equals(chief.getUuid())) {
            var previous = world.getEntity(owner);
            if (previous instanceof VillagerEntity villager && validChief(villager)) return false;
            stores.unregister(owner);
        }
        boolean registered = stores.register(chief.getUuid(), pos);
        if (registered) {
            State state = chiefs.get(chief.getUuid());
            if (state != null) invalidate(state);
        }
        return registered;
    }

    public boolean unregisterStore(VillagerEntity chief) {
        if (!(chief.getWorld() instanceof ServerWorld world)) return false;
        boolean removed = VillageStoreState.get(world).unregister(chief.getUuid());
        if (removed) {
            State state = chiefs.get(chief.getUuid());
            if (state != null) invalidate(state);
        }
        return removed;
    }

    public String mode(boolean useDeepSeek) {
        if (closed) return "chief mode=wait; service-closed";
        remote = false;
        modeVersion++;
        cancelLabor();
        for (State state : chiefs.values()) {
            invalidate(state);
            state.nextTick = state.chief.getWorld().getTime();
        }
        intentWrite = ledger.intent(useDeepSeek);
        accountingWrites.add(intentWrite);
        return status();
    }

    public boolean remoteMode() { return remote && !transportDisabled; }

    private int effectiveBudget() { var saved=ledger.snapshot();return saved==null?budget:saved.budget(); }
    private boolean requestCapacityAvailable() { return ChiefRequestBudget.remaining(effectiveBudget(),reservedOrdinal)>0; }

    /** A shared-map budget gate, not an authorization to execute a contract. */
    public boolean availableLabor() {
        if (!server.isOnThread()) throw new IllegalStateException("chief-server-thread-required");
        pollLedger();
        return server.getTickManager().shouldTick() && modeReady() && remoteRequired && remote && !transportDisabled && client != null
                && laborRequest == null && requestCapacityAvailable() && System.nanoTime() >= nextLaborSend;
    }

    /** Includes acknowledged and in-flight reservations; never renews this map's budget. */
    public int remainingLabor() {
        if (!server.isOnThread()) throw new IllegalStateException("chief-server-thread-required");
        pollLedger();
        return modeReady() ? ChiefRequestBudget.remaining(effectiveBudget(),reservedOrdinal) : 0;
    }

    /** Null means waiting. Root captures identities/epoch/tick and rechecks them before accepting this answer. */
    public CompletableFuture<LaborAnswer> requestLabor(LaborSnapshot snapshot) {
        if (!availableLabor()) return null;
        // Validate the actual bounded envelope before consuming a request reservation.
        DeepSeekChiefClient.requestJson(snapshot);
        int ordinal = ++reservedOrdinal;
        var ack = ledger.reserve(ordinal); monitorWrite(ack);
        var request = new LaborRequest(snapshot, ordinal, modeVersion, ack);
        laborRequest = request;
        return request.result;
    }

    /** Institutional nomination shares the actual labor transport/reservation slot and the same run. */
    public record SuccessionRequest(int ordinal,CompletableFuture<SuccessionAnswer> answer) { }
    public SuccessionRequest requestSuccession(SuccessionSnapshot snapshot,java.util.function.BooleanSupplier current){
        if(!availableLabor())return null;DeepSeekChiefClient.requestJson(snapshot);
        int ordinal=++reservedOrdinal;var ack=ledger.reserve(ordinal);monitorWrite(ack);
        var request=new LaborRequest(null,ordinal,modeVersion,ack);request.succession=snapshot;request.successionCurrent=java.util.Objects.requireNonNull(current);laborRequest=request;return new SuccessionRequest(ordinal,request.successionResult);
    }

    /** A current real chief buys public stock through the same single DS slot and ledger. */
    public record TreasuryPurchaseRequest(int ordinal,CompletableFuture<TreasuryPurchaseAnswer> answer) { }
    public TreasuryPurchaseRequest requestTreasuryPurchase(TreasuryPurchaseSnapshot snapshot,java.util.function.BooleanSupplier current){
        if(!availableLabor())return null;DeepSeekChiefClient.requestJson(snapshot);
        int ordinal=++reservedOrdinal;var ack=ledger.reserve(ordinal);monitorWrite(ack);
        var request=new LaborRequest(null,ordinal,modeVersion,ack);request.treasuryPurchase=snapshot;request.purchaseCurrent=java.util.Objects.requireNonNull(current);laborRequest=request;return new TreasuryPurchaseRequest(ordinal,request.purchaseResult);
    }

    public Map<String, Object> laborStatus() {
        if (!server.isOnThread()) throw new IllegalStateException("chief-server-thread-required");
        var saved = ledger.snapshot(); var result = new LinkedHashMap<String, Object>();
        result.put("runId", saved == null ? "loading" : saved.runId()); result.put("budget", saved==null?"loading":saved.budget());
        result.put("unlimited", saved==null?"unknown":saved.budget()==0);
        result.put("spent", saved == null ? -1 : saved.total());
        result.put("inputTokens", saved == null ? -1 : saved.inputTokens()); result.put("outputTokens", saved == null ? -1 : saved.outputTokens());
        result.put("usageKnown", saved == null ? -1 : saved.usageKnown()); result.put("sentThisBoot", sentThisBoot);
        result.put("remote", remoteMode()); result.put("laborPending", laborRequest != null);
        result.put("ledgerError", ledgerError); result.put("transport", localFixture ? "fixture" : "deepseek");
        result.put("cooldownMs", Math.max(0, TimeUnit.NANOSECONDS.toMillis(nextLaborSend - System.nanoTime())));
        result.put("lastFailureClass", lastFailureClass.name()); result.put("lastFailureCode", lastFailureCode);
        return result;
    }

    private void cancelLabor() {
        var request = laborRequest;
        if (request == null) return;
        request.result.cancel(false);request.successionResult.cancel(false);request.purchaseResult.cancel(false);
        // Keep the one actual transport slot until a sent institutional call supplies its receipt.
        if(request.successionTransport!=null&&!request.successionTransport.isDone()||request.purchaseTransport!=null&&!request.purchaseTransport.isDone())return;
        laborRequest=null;
        if (request.transport != null) request.transport.cancel(true);
    }

    private void pollLabor() {
        var request = laborRequest;
        if (request == null) return;
        if (request.result.isCancelled() || request.successionResult.isCancelled() || request.purchaseResult.isCancelled() || request.modeVersion != modeVersion || !modeReady()
                || !remoteRequired || !remote || transportDisabled) { cancelLabor(); return; }
        if (System.nanoTime() - request.started > TimeUnit.SECONDS.toNanos(10)) {
            request.result.completeExceptionally(DeepSeekChiefClient.safeFailure(new java.util.concurrent.TimeoutException()));
            request.successionResult.completeExceptionally(DeepSeekChiefClient.safeFailure(new java.util.concurrent.TimeoutException()));
            request.purchaseResult.completeExceptionally(DeepSeekChiefClient.safeFailure(new java.util.concurrent.TimeoutException()));
            // Sent typed calls retain their receipt callback even after permission cancellation.
            cancelLabor();return;
        }
        if(request.succession!=null&&request.successionTransport==null){
            boolean current;try{current=request.successionCurrent.getAsBoolean();}catch(RuntimeException invalid){current=false;}
            if(!current){cancelLabor();return;}
        }
        if(request.treasuryPurchase!=null&&request.purchaseTransport==null){
            boolean current;try{current=request.purchaseCurrent.getAsBoolean();}catch(RuntimeException invalid){current=false;}
            if(!current){cancelLabor();return;}
        }
        if (request.transport != null || request.successionTransport!=null || request.purchaseTransport!=null || !request.ack.isDone()) return;
        try { request.ack.getNow(null); }
        catch (RuntimeException failed) {
            request.result.completeExceptionally(DeepSeekChiefClient.safeFailure(failed));request.successionResult.completeExceptionally(DeepSeekChiefClient.safeFailure(failed));request.purchaseResult.completeExceptionally(DeepSeekChiefClient.safeFailure(failed)); laborRequest = null; lockLedger(); return;
        }
        if(!server.getTickManager().shouldTick())return;
        if(request.succession!=null){sendSuccession(request);return;}
        if(request.treasuryPurchase!=null){sendTreasuryPurchase(request);return;}
        try {
            synchronized (receiptGate) {
                if (closed || transportDisabled || !modeReady() || !remoteRequired || !remote) { cancelLabor(); return; }
                outstandingReceipts++; sentThisBoot++;
                nextLaborSend = System.nanoTime() + TimeUnit.SECONDS.toNanos(1);
                request.transport = client.decideLabor(request.snapshot);
            }
        } catch (RuntimeException failed) {
            finishReceipt(request.ordinal, -1, -1, failed);
            recordRequestSince(request.ordinal, null, "failed", request.started, failed);
            request.result.completeExceptionally(DeepSeekChiefClient.safeFailure(failed)); laborRequest = null; return;
        }
        request.transport.whenComplete((answer, failure) -> {
            finishReceipt(request.ordinal, answer == null ? -1 : answer.promptTokens(), answer == null ? -1 : answer.completionTokens(), failure);
            if (closed) return;
            server.execute(() -> {
                if (closed) return;
                recordRequestSince(request.ordinal, null, failure == null ? "succeeded" : request.transport.isCancelled() ? "cancelled" : "failed", request.started, failure);
                if (laborRequest != request) return;
                laborRequest = null;
                if (failure != null) request.result.completeExceptionally(DeepSeekChiefClient.safeFailure(failure));
                else if (request.modeVersion != modeVersion || !remoteMode()
                        || System.nanoTime() - request.started > TimeUnit.SECONDS.toNanos(10))
                    request.result.completeExceptionally(DeepSeekChiefClient.safeFailure(new java.util.concurrent.TimeoutException()));
                else request.result.complete(answer);
            });
        });
    }

    private void sendSuccession(LaborRequest request){
        try {
            synchronized(receiptGate){
                if(closed||!remoteMode()||!server.getTickManager().shouldTick()){cancelLabor();return;}
                outstandingReceipts++;sentThisBoot++;nextLaborSend=System.nanoTime()+TimeUnit.SECONDS.toNanos(1);
                request.successionTransport=client.decideSuccession(request.succession);
            }
        }catch(RuntimeException failed){finishReceipt(request.ordinal,-1,-1,failed);request.successionResult.completeExceptionally(DeepSeekChiefClient.safeFailure(failed));laborRequest=null;return;}
        request.successionTransport.whenComplete((answer,failure)->{
            finishReceipt(request.ordinal,answer==null?-1:answer.promptTokens(),answer==null?-1:answer.completionTokens(),failure);
            if(closed)return;server.execute(()->{
                recordRequestSince(request.ordinal,null,failure==null?"succeeded":"failed",request.started,failure);
                if(closed||laborRequest!=request)return;laborRequest=null;
                if(failure!=null)request.successionResult.completeExceptionally(DeepSeekChiefClient.safeFailure(failure));
                else if(request.modeVersion!=modeVersion||!remoteMode()||System.nanoTime()-request.started>TimeUnit.SECONDS.toNanos(10))request.successionResult.completeExceptionally(DeepSeekChiefClient.safeFailure(new java.util.concurrent.TimeoutException()));
                else request.successionResult.complete(answer);
            });
        });
    }

    private void sendTreasuryPurchase(LaborRequest request){
        try {
            synchronized(receiptGate){
                if(closed||!remoteMode()||!server.getTickManager().shouldTick()){cancelLabor();return;}
                outstandingReceipts++;sentThisBoot++;nextLaborSend=System.nanoTime()+TimeUnit.SECONDS.toNanos(1);
                request.purchaseTransport=client.decideTreasuryPurchase(request.treasuryPurchase);
            }
        }catch(RuntimeException failed){finishReceipt(request.ordinal,-1,-1,failed);request.purchaseResult.completeExceptionally(DeepSeekChiefClient.safeFailure(failed));laborRequest=null;return;}
        request.purchaseTransport.whenComplete((answer,failure)->{
            finishReceipt(request.ordinal,answer==null?-1:answer.promptTokens(),answer==null?-1:answer.completionTokens(),failure);
            if(closed)return;server.execute(()->{
                recordRequestSince(request.ordinal,null,failure==null?"succeeded":"failed",request.started,failure);
                if(closed||laborRequest!=request)return;laborRequest=null;
                if(failure!=null)request.purchaseResult.completeExceptionally(DeepSeekChiefClient.safeFailure(failure));
                else if(request.modeVersion!=modeVersion||!remoteMode()||System.nanoTime()-request.started>TimeUnit.SECONDS.toNanos(10))request.purchaseResult.completeExceptionally(DeepSeekChiefClient.safeFailure(new java.util.concurrent.TimeoutException()));
                else request.purchaseResult.complete(answer);
            });
        });
    }

    private boolean modeReady() {
        var saved = ledger.snapshot();
        return !closed && ledgerLoaded && !ledgerLocked && intentWrite == null
                && ledgerError.equals("none") && saved != null && saved.intentKnown();
    }

    private void restoreIntent(ApiRunLedger.Snapshot saved) {
        remoteRequired = saved.remoteRequired();
        remote = saved.intentKnown() && remoteRequired && client != null && !transportDisabled && saved.disabledReason().equals("none");
    }

    private void lockLedger() {
        if (ledgerLocked) return;
        ledgerLocked = true;
        ledgerError = "api-ledger-locked";
        remote = false;
        modeVersion++;
        cancelLabor();
        for (State state : chiefs.values()) invalidate(state);
    }

    private void pollLedger() {
        if (closed) return;
        synchronized (receiptGate) { drainReceipts(); }
        if (ledgerLocked) return;
        try {
            if (!ledger.error().equals("none") || !ledgerError.equals("none")) throw new IllegalStateException("ledger-error");
            for (var write : accountingWrites) if (write.isDone()) {
                write.getNow(null);
                accountingWrites.remove(write);
            }
            if (!ledgerLoaded && ledger.ready().isDone()) {
                var saved = ledger.ready().getNow(null);
                reservedOrdinal = saved.total();
                ledgerLoaded = true;
                if (intentWrite == null) restoreIntent(saved);
            }
            if (ledgerLoaded && intentWrite != null && intentWrite.isDone()) {
                restoreIntent(intentWrite.getNow(null));
                intentWrite = null;
            }
            var saved = ledger.snapshot();
            if (ledgerLoaded && saved != null) {
                if (!saved.disabledReason().equals("none")) remote = false;
            }
        } catch (RuntimeException failed) { lockLedger(); }
    }

    private void pollReservations() {
        if (!modeReady() || !remoteRequired || !remote || transportDisabled) return;
        for (State state : List.copyOf(chiefs.values())) {
            Reservation reservation = state.reservation;
            if (reservation == null || !reservation.ack().isDone()) continue;
            state.reservation = null;
            try { reservation.ack().getNow(null); }
            catch (RuntimeException failed) { lockLedger(); return; }
            VillagerEntity chief = state.chief;
            if (closed || chiefs.get(chief.getUuid()) != state || chief != reservation.chief()
                    || state.generation != reservation.generation() || modeVersion != reservation.modeVersion()
                    || chief.getWorld() != reservation.world() || !validChief(chief)
                    || reservation.world().getEntity(chief.getUuid()) != chief
                    || !reservation.world().isChunkLoaded(chief.getBlockPos())) continue;
            var registry = CityRegistryState.get(reservation.world());
            var city = registry.residentOwner(chief.getUuid());
            if (!registry.writable() || (reservation.cityId() == null ? city != null
                    : city == null || !reservation.cityId().equals(city.id())
                        || registry.knowledgeEpoch(city.id()) != reservation.cityEpoch() || !cityChief(chief, city))) continue;
            state.grantOrdinal = reservation.ordinal();
            state.nextTick = chief.getWorld().getTime();
            try { plan(chief, false); }
            finally { state.grantOrdinal = 0; }
            // No candidates after durable ACK still consume the receipt; no old snapshot is retained.
        }
    }

    private void monitorWrite(CompletableFuture<ApiRunLedger.Snapshot> write) {
        accountingWrites.add(write);
        write.whenComplete((saved, failure) -> {
            if (failure != null) synchronized (receiptGate) { ledgerError = "api-ledger-write-failed"; }
        });
    }

    private void submitReceipt(Receipt receipt) {
        if (receipt.input() >= 0) monitorWrite(ledger.usage(receipt.ordinal(), receipt.input(), receipt.output()));
        if (receipt.disabled() != null) monitorWrite(ledger.disable(receipt.disabled()));
    }

    private void drainReceipts() {
        Receipt receipt;
        while ((receipt = receipts.poll()) != null) submitReceipt(receipt);
    }

    /** No entity reads here: even an already invalidated answer must retain its known usage. */
    private void finishReceipt(int ordinal, ChiefAnswer answer, Throwable failure) {
        finishReceipt(ordinal, answer == null ? -1 : answer.promptTokens(), answer == null ? -1 : answer.completionTokens(), failure);
    }

    private void finishReceipt(int ordinal, long input, long output, Throwable failure) {
        var known=DeepSeekChiefClient.failureUsage(failure);if(input<0&&known!=null){input=known.input();output=known.output();}
        String code = failure == null ? "none" : remoteFailureCode(failure);
        String disabled = code.equals("chief-http-401") || code.equals("chief-http-403") ? "AUTHENTICATION"
                : code.equals("chief-http-400") || code.equals("chief-http-404") || code.equals("chief-http-422") ? "CONFIGURATION" : null;
        Receipt receipt = new Receipt(ordinal, input, output, disabled);
        synchronized (receiptGate) {
            if (disabled != null) transportDisabled = true;
            if (closed) submitReceipt(receipt); else receipts.add(receipt);
            outstandingReceipts--;
            if (closed && outstandingReceipts == 0) { drainReceipts(); ledger.close(); }
        }
    }

    public String status() {
        long pendingCount = chiefs.values().stream().filter(state -> state.pending != null).count();
        var saved = ledger.snapshot();
        String mode = !modeReady() ? "wait" : remoteRequired ? remote && requestCapacityAvailable() ? "deepseek" : "deepseek-wait" : "rule";
        return "chief mode=" + mode + " key=" + (client == null ? "missing" : "present")
                + " transport=" + (localFixture ? "fixture" : "deepseek")
                + " chiefs=" + chiefs.size() + " requests=" + (saved == null ? -1 : saved.total()) + "/" + (saved==null?"loading":saved.budget()==0?"unlimited":saved.budget())
                + " run=" + (saved == null ? "loading" : saved.runId())
                + " apiLedger=" + (closed ? "closed" : ledgerLocked ? "locked" : !ledgerLoaded ? "loading" : intentWrite != null ? "intent-saving" : "ready")
                + " remoteRequired=" + (saved != null && saved.remoteRequired())
                + " intentKnown=" + (saved != null && saved.intentKnown())
                + " sentThisBoot=" + sentThisBoot
                + " usageKnown=" + (saved == null ? -1 : saved.usageKnown())
                + " usageUnknown=" + (saved == null ? -1 : saved.total() - saved.usageKnown())
                + " usageScope=since-ledger-init historyUsage=unknown outcomesScope=boot"
                + " ledgerError=" + ledgerError
                + " pending=" + pendingCount + " peakPending=" + peakPending
                + " accepted=" + accepted + " offered=" + offered + " rejected=" + rejected
                + " tradeCompleted=" + tradeCompleted + " tradeRejected=" + tradeRejected
                + " apiResults=" + apiSucceeded + "/" + apiFailed + "/" + apiCancelled
                + " lastFailureClass=" + lastFailureClass + " lastFailureCode=" + lastFailureCode
                + " lastLatencyMs=" + lastLatencyMs + " maxLatencyMs=" + maxLatencyMs
                + " tokens=" + (saved == null ? -1 : saved.inputTokens()) + "/" + (saved == null ? -1 : saved.outputTokens());
    }

    public String chiefStatus(VillagerEntity entity) {
        State state = chiefs.get(entity.getUuid());
        var cityOwner=entity.getWorld() instanceof ServerWorld world
                ?CityRegistryState.get(world).residentOwner(entity.getUuid()):null;
        BlockPos store = cityOwner==null&&entity.getWorld() instanceof ServerWorld world
                ? VillageStoreState.get(world).forChief(entity.getUuid()) : null;
        int plots = cityOwner==null&&entity.getWorld() instanceof ServerWorld world
                ? VillageFarmState.get(world).forChief(entity.getUuid()).size() : 0;
        BlockPos build = cityOwner==null&&entity.getWorld() instanceof ServerWorld world
                ? VillageBuildState.get(world).forChief(entity.getUuid()) : null;
        int remaining = entity.getWorld() instanceof ServerWorld world && build != null && store != null
                ? VillageBuildPlan.remaining(world, build, store) : -1;
        String buildDetail = entity.getWorld() instanceof ServerWorld world && build != null && store != null
                ? VillageBuildPlan.diagnostic(world, build, store) : "none";
        return "chief=" + entity.getUuid() + " appointed=" + validChief(entity)
                + " outcome=" + (state == null ? "none" : state.lastOutcome)
                + " lastRemoteOutcome=" + (state == null ? "none" : state.lastRemoteOutcome)
                + " lastRemoteDecision=" + (state == null ? "none" : state.lastRemoteDecision)
                + " lastRemoteResultRequest=" + (state == null ? -1 : state.lastRemoteResultRequest)
                + " lastRemoteFailureClass=" + (state == null ? DeepSeekChiefClient.FailureClass.NONE : state.lastRemoteFailureClass)
                + " lastFailureClass=" + lastFailureClass + " lastFailureCode=" + lastFailureCode
                + " legacyNextRemoteTick=" + (state == null ? -1 : state.legacyNextRemoteTick)
                + " lastRemoteReason=" + new com.google.gson.Gson().toJson(
                        state == null ? "none" : state.lastRemoteReason)
                + " pending=" + (state != null && state.pending != null)
                + " store=" + (store == null ? "none" : store.toShortString())
                + " farms=" + plots
                + " tradePending=" + (state != null && state.proposal != null
                        && entity.getWorld().getTime() <= state.proposal.until())
                + " build=" + (build == null ? "none" : build.toShortString())
                + " buildRemaining=" + remaining + " buildDetail=" + buildDetail
                + submittedInputDiagnostic(state) + foodDiagnostic(state,cityOwner);
    }

    private static String submittedInputDiagnostic(State state) {
        ChiefSnapshot input = state == null ? null : state.lastSubmittedInput;
        boolean cityInput = input != null && input.foodDemand() != null;
        String protocol = !cityInput ? "none"
                : input.foodDemand().complete() ? "city-food-chief-v1"
                : !input.farmWorkers().isEmpty()||!input.storageWorkers().isEmpty()||!input.bakingWorkers().isEmpty()
                    ? "city-local-food-chief-v1" : "city-chief-survey-v1";
        return " lastSubmittedRequest=" + (state == null ? -1 : state.lastSubmittedRequest)
                + " lastSubmittedTick=" + (input == null ? -1 : input.tick())
                + " lastSubmittedProtocol=" + protocol
                + " lastSubmittedSurveyCandidates=" + (cityInput ? input.surveySites().size() : -1);
    }

    private static String foodDiagnostic(State state,CityRegistryState.City current) {
        CityFoodDemand demand=state==null?null:state.foodDemand;
        return " cityId="+(current==null?"none":current.id())
                +" foodDemandSource="+(demand==null?"none":"city-sight-and-received-reports")
                +" foodDemandTick="+(state==null?-1:state.foodDemandTick)
                +" cityCandidateTick="+(state==null?-1:state.cityCandidateTick)
                +" cityFarmCandidates="+(state==null?0:state.cityFarmCandidates)
                +" cityStoreCandidates="+(state==null?0:state.cityStoreCandidates)
                +" cityFarmChecks="+(state==null?0:state.cityFarmChecks)
                +" cityRuleAction="+(state==null?"WAIT":state.cityRuleAction)
                +" cityPauseReason="+(state==null?"unknown":state.cityPauseReason)
                +" lastSubmittedFoodResults="+(state==null||state.lastSubmittedInput==null?0:state.lastSubmittedInput.recentFoodWork().size())
                +" cityFoodFeedbackCount="+(state==null?0:state.foodFeedback.recent(state.chief.getWorld().getTime()).size())
                +" lastCityFarmFailure="+(state==null?"none":state.lastCityFarmFailure)
                +" lastCityFarmFailureWorker="+(state==null?"none":state.lastCityFarmFailureWorker)
                +" lastCityFarmFailureTick="+(state==null?-1:state.lastCityFarmFailureTick)
                +" cityNextPlanTick="+(state==null?-1:state.nextTick)
                +" cityNextRemoteTick="+(state==null?-1:state.cityPlanClock.nextRemoteTick())
                +" foodDemandComplete="+(demand!=null&&demand.complete())
                +" observedN="+(demand==null?-1:demand.adultResidents())
                +" observedUnknown="+(demand==null?-1:demand.unknownResidents())
                +" observedUnknownStores="+(state==null?-1:state.unknownStores)
                +" cityProductionAssessment="+(state==null?"none":!state.cityCandidatesAssessed?"not-assessed"
                    :demand!=null&&!demand.complete()?"local-candidates-only":"assessed")
                +" reportedResidents="+(demand==null?-1:demand.reportedResidents())
                +" oldestReportAge="+(demand==null?-1:demand.oldestReportAge())
                +" observedPublic="+(demand==null?-1:demand.publicCarrots())
                +" observedPersonal="+(demand==null?-1:demand.personalConsumable())
                +" observedPublicFoodPortions="+(demand==null?-1:demand.publicFoodPortions())
                +" observedPersonalFoodPortions="+(demand==null?-1:demand.personalFoodPortions())
                +" observedPending="+(demand==null?-1:demand.pendingMeals())
                +" observedPendingWithoutOwnMeal="+(demand==null?null:demand.pendingResidentsWithoutOwnMeal())
                +" observedMinimumUncoveredMeals="+(demand==null?null:demand.minimumUncoveredMeals())
                +" observedAggregateAfterPending="+(demand==null?-1:demand.aggregateAfterPending())
                +" observedEffective="+(demand==null||!demand.complete()?-1:demand.effectiveReserve())
                +" observedWarning="+(demand==null||!demand.complete()?-1:demand.warning())
                +" observedTarget="+(demand==null||!demand.complete()?-1:demand.target())
                +" foodReplenishing="+(current!=null&&current.foodReplenishing());
    }

    public boolean managesWorker(VillagerEntity worker) {
        for (State state : chiefs.values()) {
            if (validChief(state.chief) && state.chief != worker
                    && state.chief.getWorld() == worker.getWorld()
                    && state.chief.squaredDistanceTo(worker) <= 24 * 24) {
                var registry=CityRegistryState.get((ServerWorld)worker.getWorld());
                var owner=registry.residentOwner(state.chief.getUuid());
                var member=registry.residentOwner(worker.getUuid());
                if (!registry.writable()) continue;
                if (owner==null) {if(member==null)return true;}
                else if (cityChief(state.chief,owner)&&member!=null&&member.id().equals(owner.id())) return true;
            }
        }
        return false;
    }

    public void tickChief(VillagerEntity chief) {
        pollLedger();
        if (!validChief(chief) || chief.age % 20 != 0) return;
        State state = chiefs.computeIfAbsent(chief.getUuid(), ignored -> new State(chief, 0));
        if (state.chief != chief) { invalidate(state); state.chief = chief; }
        var cityRegistry=CityRegistryState.get((ServerWorld)chief.getWorld());
        var cityOwner=cityRegistry.residentOwner(chief.getUuid());
        if (!cityRegistry.writable() || cityOwner!=null) {
            if (!cityRegistry.writable() || !cityChief(chief,cityOwner)) {
                if(state.pending!=null||state.reservation!=null||state.proposal!=null||state.cityTicket!=null)invalidate(state);
                state.cityPauseReason=!cityRegistry.writable()?"city-registry-read-only":cityChiefPauseReason(chief,cityOwner);
                state.lastOutcome="city-chief-unavailable";return;
            }
            state.cityPauseReason="none";
            if(state.proposal!=null||state.pending!=null&&(state.cityTicket==null
                    ||!state.cityTicket.cityId().equals(cityOwner.id())||state.cityTicket.world()!=chief.getWorld())) {
                invalidate(state);state.nextTick=chief.getWorld().getTime();
            }
            if(chief.age%40==0)dev.zyzy.jev.city.CityFoodKnowledge.refresh((ServerWorld)chief.getWorld(),cityOwner,chief);
            if (dev.zyzy.jev.city.economy.EmeraldLaborService.enabled((ServerWorld)chief.getWorld(), cityOwner.id())) {
                dev.zyzy.jev.city.economy.EmeraldLaborService.planChief(chief);
                return;
            }
            if(chief.getWorld().getTime()>=state.nextTick)plan(chief,false);
            return;
        }
        if (state.proposal != null) {
            var proposal = state.proposal;
            var player = server.getPlayerManager().getPlayer(proposal.playerId());
            var merchant = ((ServerWorld) chief.getWorld()).getEntity(proposal.quote().merchant());
            if (chief.getWorld().getTime() > proposal.until() || player == null || !player.isAlive()
                    || player.getWorld() != chief.getWorld()
                    || !(merchant instanceof VillagerEntity villager)
                    || !legacyMember((ServerWorld)chief.getWorld(),villager)
                    || !((VillagerDebugAccess) villager).jev$canChiefTrade(player)
                    || !VillageTradePlan.quoteIntact(villager, proposal.quote())) {
                clearProposal(state);
                state.lastOutcome = "trade-invalidated";
            }
        }
        BlockPos registeredStore = VillageStoreState.get((ServerWorld) chief.getWorld()).forChief(chief.getUuid());
        if (registeredStore != null)
            VillageTradeReceipt.clearStale((ServerWorld) chief.getWorld(), registeredStore,
                    state.proposal == null ? null : state.proposal.receipt());
        if (chief.getWorld().getTime() >= state.nextTick) plan(chief, false);
    }

    public String plan(VillagerEntity chief, boolean forced) {
        pollLedger();
        if (!validChief(chief)) return "chief-not-appointed";
        State state = chiefs.computeIfAbsent(chief.getUuid(), ignored -> new State(chief, 0));
        ServerWorld laborWorld = (ServerWorld)chief.getWorld();
        var laborCities = CityRegistryState.get(laborWorld);
        var laborCity = laborCities.residentOwner(chief.getUuid());
        if (laborCity != null && dev.zyzy.jev.city.economy.EmeraldLaborService.enabled(laborWorld, laborCity.id())) {
            if (!laborCities.writable() || !cityChief(chief, laborCity)) return state.lastOutcome = "city-chief-unavailable";
            dev.zyzy.jev.city.economy.EmeraldLaborService.planChief(chief);
            return state.lastOutcome = "labor-planned";
        }
        if (!modeReady()) return state.lastOutcome = "wait:api-ledger";
        if (remoteRequired && (!remote || transportDisabled)) return state.lastOutcome = client == null ? "wait:missing-key" : "wait:remote-disabled";
        long tick = chief.getWorld().getTime();
        if (state.pending != null) return "chief-request-pending";
        if (state.reservation != null) return "chief-reservation-pending";
        if (tick < state.nextTick && !forced) return "chief-cooldown";
        if (forced && tick < state.lastForcedTick + 20) return "chief-force-cooldown";
        if (forced) state.lastForcedTick = tick;
        boolean staleRecovery = state.staleRecovery;
        state.staleRecovery = false;
        ServerWorld scopedWorld=(ServerWorld)chief.getWorld();
        var cityRegistry=CityRegistryState.get(scopedWorld);
        var cityOwner=cityRegistry.residentOwner(chief.getUuid());
        if(!cityRegistry.writable()) {state.lastOutcome="city-registry-locked";return state.lastOutcome;}
        if(cityOwner!=null)return planCity(state,chief,cityOwner,tick,staleRecovery);
        List<VillagerEntity> nearby = chief.getWorld().getEntitiesByClass(VillagerEntity.class,
                chief.getBoundingBox().expand(24), worker -> worker != chief && worker.isAlive()
                        && legacyMember(scopedWorld,worker))
                .stream().sorted(Comparator.comparingDouble(chief::squaredDistanceTo)).toList();
        List<VillagerEntity> workCandidates = nearby.stream()
                .filter(worker -> ((VillagerDebugAccess) worker).jev$canChiefWork()).limit(8).toList();
        ServerWorld world = (ServerWorld) chief.getWorld();
        BlockPos store = VillageStoreState.get(world).forChief(chief.getUuid());
        boolean storeReady = store != null && world.isChunkLoaded(store)
                && world.getBlockEntity(store) instanceof BarrelBlockEntity barrel
                && barrel.getLootTable() == null;
        List<VillagerEntity> storeCandidates = storeReady ? nearby.stream()
                .filter(worker -> ((VillagerDebugAccess) worker).jev$chiefStoreSlot(store) >= 0).limit(8).toList()
                : List.of();
        List<FarmCandidate> farmCandidates = new ArrayList<>();
        if (storeReady) {
            for (BlockPos plot : VillageFarmState.get(world).forChief(chief.getUuid())) {
                for (VillagerEntity worker : nearby) {
                    if (((VillagerDebugAccess) worker).jev$canChiefFarm(plot, store)) {
                        farmCandidates.add(new FarmCandidate(worker.getUuid(), plot,
                                VillageFarmHarvest.cropName(world.getBlockState(plot))));
                        if (farmCandidates.size() >= 8) break;
                    }
                }
                if (farmCandidates.size() >= 8) break;
            }
        }
        BlockPos build = VillageBuildState.get(world).forChief(chief.getUuid());
        int buildRemaining = storeReady && build != null ? VillageBuildPlan.remaining(world, build, store) : -1;
        List<VillagerEntity> buildCandidates = buildRemaining > 0 ? nearby.stream()
                .filter(worker -> ((VillagerDebugAccess) worker).jev$canChiefBuild(build, store)).limit(8).toList()
                : List.of();
        ServerPlayerEntity tradePlayer = consentingPlayer(state, chief, store);
        List<VillagerEntity> merchants = tradePlayer == null ? List.of() : nearby.stream()
                .filter(worker -> worker.squaredDistanceTo(tradePlayer) <= 8 * 8
                        && ((VillagerDebugAccess) worker).jev$canChiefTrade(tradePlayer)).limit(8).toList();
        List<VillageTradePlan.Quote> tradeQuotes = tradePlayer == null ? List.of()
                : VillageTradePlan.quotes(world, store, merchants);
        if (workCandidates.isEmpty() && storeCandidates.isEmpty() && farmCandidates.isEmpty()
                && buildCandidates.isEmpty() && tradeQuotes.isEmpty()) {
            state.lastOutcome = store == null ? "no-work-candidates" : "no-candidates";
            state.nextTick = tick + (staleRecovery ? 1200 : 200);
            return state.lastOutcome;
        }
        List<ChiefSnapshot.Worker> workers = new ArrayList<>();
        for (int i = 0; i < workCandidates.size(); i++) {
            VillagerEntity worker = workCandidates.get(i);
            String rawProfession = Registries.VILLAGER_PROFESSION.getId(worker.getVillagerData().getProfession()).getPath();
            String profession = rawProfession.matches("[a-z_]{1,32}") ? rawProfession : "other";
            float ratio = worker.getMaxHealth() > 0 ? worker.getHealth() / worker.getMaxHealth() : 1f;
            workers.add(new ChiefSnapshot.Worker("w" + i, profession,
                    Math.min(32, (int) Math.sqrt(chief.squaredDistanceTo(worker))),
                    Float.isFinite(ratio) ? Math.max(0.01f, Math.min(1f, ratio)) : 1f));
        }
        List<ChiefSnapshot.StoreWorker> storageWorkers = new ArrayList<>();
        for (int i = 0; i < storeCandidates.size(); i++) {
            VillagerEntity worker = storeCandidates.get(i);
            var stack = worker.getInventory().getStack(((VillagerDebugAccess) worker).jev$chiefStoreSlot(store));
            String rawItem = Registries.ITEM.getId(stack.getItem()).getPath();
            String item = rawItem.matches("[a-z_]{1,32}") ? rawItem : "other";
            storageWorkers.add(new ChiefSnapshot.StoreWorker("s" + i, item,
                    Math.min(99, stack.getCount()),
                    Math.min(32, (int) Math.sqrt(chief.squaredDistanceTo(worker)))));
        }
        List<ChiefSnapshot.FarmWorker> farmWorkers = new ArrayList<>();
        for (int i = 0; i < farmCandidates.size(); i++) {
            var candidate = world.getEntity(farmCandidates.get(i).worker());
            if (!(candidate instanceof VillagerEntity worker)) continue;
            farmWorkers.add(new ChiefSnapshot.FarmWorker("f" + i,
                    farmCandidates.get(i).crop(),
                    Math.min(32, (int) Math.sqrt(chief.squaredDistanceTo(worker)))));
        }
        List<ChiefSnapshot.BuildWorker> buildWorkers = new ArrayList<>();
        for (int i = 0; i < buildCandidates.size(); i++) {
            VillagerEntity worker = buildCandidates.get(i);
            buildWorkers.add(new ChiefSnapshot.BuildWorker("b" + i, VillageBuildPlan.BLUEPRINT,
                    buildRemaining, Math.min(32, (int) Math.sqrt(chief.squaredDistanceTo(worker)))));
        }
        List<ChiefSnapshot.TradeWorker> tradeWorkers = new ArrayList<>();
        for (int i = 0; i < tradeQuotes.size(); i++) {
            var quote = tradeQuotes.get(i);
            var merchant = world.getEntity(quote.merchant());
            if (!(merchant instanceof VillagerEntity villager)) continue;
            tradeWorkers.add(new ChiefSnapshot.TradeWorker("t" + i,
                    Registries.ITEM.getId(quote.buy().getItem()).getPath(), quote.buy().getCount(),
                    quote.secondBuy().isEmpty() ? "" : Registries.ITEM.getId(quote.secondBuy().getItem()).getPath(),
                    quote.secondBuy().getCount(),
                    Registries.ITEM.getId(quote.sell().getItem()).getPath(), quote.sell().getCount(),
                    quote.stock(), quote.secondStock(),
                    Math.min(32, (int) Math.sqrt(chief.squaredDistanceTo(villager)))));
        }
        ChiefSnapshot snapshot = new ChiefSnapshot(tick, workers, storageWorkers, farmWorkers,
                buildWorkers, tradeWorkers);
        List<UUID> workIds = workCandidates.stream().map(VillagerEntity::getUuid).toList();
        List<UUID> storeIds = storeCandidates.stream().map(VillagerEntity::getUuid).toList();
        List<UUID> buildIds = buildCandidates.stream().map(VillagerEntity::getUuid).toList();
        ChiefAnswer.Action rule = snapshot.ruleAction();
        ChiefAnswer fallback = new ChiefAnswer(rule, 0, "Local rule chose the first eligible candidate",
                "rule-based", 0, 0);
        return dispatch(state,chief,snapshot,workIds,storeIds,farmCandidates,buildIds,tradeQuotes,
                store,build,fallback,staleRecovery,null);
    }

    private static boolean cityChiefIdentity(VillagerEntity chief,CityRegistryState.City city) {
        return city!=null&&city.foodEnabled()&&chief.getWorld() instanceof ServerWorld world
                &&world.getRegistryKey().equals(net.minecraft.world.World.OVERWORLD)
                &&chief.getUuid().equals(city.leader())&&Boolean.TRUE.equals(city.residents().get(chief.getUuid()))
                &&validChief(chief)&&!chief.isBaby();
    }

    private static String cityChiefPauseReason(VillagerEntity chief,CityRegistryState.City city) {
        if(!cityChiefIdentity(chief,city))return "city-chief-identity-unavailable";
        if(!city.contains(chief.getBlockPos()))return "chief-outside-city";
        if(chief.isAiDisabled())return "chief-ai-disabled";
        if(chief.isSleeping())return "chief-sleeping";
        if(chief.hasCustomer())return "chief-trading";
        return CityFoodScope.leaderAvailable(chief)?null:"chief-scope-unavailable";
    }

    private static boolean cityChief(VillagerEntity chief,CityRegistryState.City city) {
        return cityChiefPauseReason(chief,city)==null;
    }

    private String planCity(State state,VillagerEntity chief,CityRegistryState.City city,long tick,boolean staleRecovery) {
        state.cityCandidateTick=tick;state.cityFarmCandidates=0;state.cityStoreCandidates=0;
        state.cityCandidatesAssessed=false;
        state.cityFarmChecks=0;state.cityRuleAction=ChiefAnswer.Action.WAIT;
        var pauseReason=cityChiefPauseReason(chief,city);
        if(pauseReason!=null) {state.cityPauseReason=pauseReason;state.lastOutcome="city-chief-unavailable";return state.lastOutcome;}
        state.cityPauseReason="none";
        ServerWorld world=(ServerWorld)chief.getWorld();
        var registry=CityRegistryState.get(world);
        bindFoodFeedback(state,world,city,registry.knowledgeEpoch(city.id()));
        var evidence=CityFoodObservation.captureEvidence(world,city,chief);
        var demand=evidence.demand();
        state.foodDemand=demand;state.foodDemandTick=tick;
        state.unknownStores=evidence.unknownStores();
        var surveyAccess=(VillagerDebugAccess)chief;
        if(surveyAccess.jev$chiefSurveyActive()) {
            state.lastOutcome="survey-moving";state.nextTick=tick+20;return state.lastOutcome;
        }
        var surveyCapture=demand.complete()?null:surveyAccess.jev$chiefSurveyCapture(city.id());
        var surveys=surveyCapture==null?List.<dev.zyzy.jev.city.CityChiefSurvey.Target>of():surveyCapture.targets();
        // Only public reserves and observed own-meal availability govern this gate; private totals are not allocation.
        boolean replenish=!demand.complete()||demand.nextReplenishing(city.foodReplenishing());
        if(demand.complete())registry.setFoodReplenishing(city.name(),replenish);
        List<VillagerEntity> members=city.residents().entrySet().stream().filter(entry->Boolean.TRUE.equals(entry.getValue()))
                .map(entry->world.getEntity(entry.getKey())).filter(entity->entity instanceof VillagerEntity)
                .map(entity->(VillagerEntity)entity)
                .filter(worker->worker.isAlive()&&!worker.isRemoved()&&!worker.isBaby()
                        &&city.contains(worker.getBlockPos())&&chief.squaredDistanceTo(worker)<=24*24
                        &&CityFoodObservation.visibleFoodPortions(world,city,chief,worker)!=null)
                .sorted(Comparator.comparingDouble(chief::squaredDistanceTo)).toList();
        List<UUID> storeIds=new ArrayList<>();List<CityStoreCandidate> storeTickets=new ArrayList<>();
        List<ChiefSnapshot.StoreWorker> stores=new ArrayList<>();
        List<ChiefSnapshot.FoodParticipant> foodParticipants=new ArrayList<>();
        for(VillagerEntity worker:members) {
            for(BlockPos barrel:city.barrels()) {
                if(chief.getBlockPos().getSquaredDistance(barrel)>24*24||!city.allowsEdit(barrel)
                        ||!CityFoodScope.visible(world,chief,barrel))continue;
                int slot=((VillagerDebugAccess)worker).jev$cityStoreSlot(city.id(),chief.getUuid(),barrel);
                if(slot<0)continue;
                var stack=worker.getInventory().getStack(slot);
                String item=dev.zyzy.jev.city.CityFoodItems.itemId(stack);
                if(item==null)continue;
                int seed=worker.getVillagerData().getProfession()==net.minecraft.village.VillagerProfession.FARMER?1:0;
                var food=((dev.zyzy.jev.city.ResidentFoodAccess)worker).jev$foodState();
                int cargo=dev.zyzy.jev.city.economy.EmeraldLaborState.publicCargo(world,city.id(),worker.getUuid());
                int surplus=dev.zyzy.jev.city.CityFoodItems.movableFromSlot(worker.getInventory(),slot,seed,cargo,food.pending());
                if(surplus<=0)continue;
                String alias="s"+stores.size();
                stores.add(new ChiefSnapshot.StoreWorker(alias,item.substring("minecraft:".length()),Math.min(16,surplus),
                        Math.min(32,(int)Math.sqrt(chief.squaredDistanceTo(worker)))));
                foodParticipants.add(foodParticipant(city.id(),worker,alias));
                storeIds.add(worker.getUuid());storeTickets.add(new CityStoreCandidate(worker.getUuid(),barrel,slot,stack,surplus));break;
            }
            if(stores.size()>=8)break;
        }
        List<FarmCandidate> farms=new ArrayList<>();List<ChiefSnapshot.FarmWorker> farmWorkers=new ArrayList<>();
        if(replenish) {
            var visibleWorkers=new LinkedHashMap<UUID,VillagerEntity>();
            for(var worker:members)visibleWorkers.put(worker.getUuid(),worker);
            var visiblePlots=new java.util.HashSet<Long>();
            for(var registered:registry.cropPlots(city.id())) {
                BlockPos plot=registered.pos();
                if(!world.isChunkLoaded(plot)||chief.getBlockPos().getSquaredDistance(plot)>24*24
                        ||!city.allowsEdit(plot)||!CityFoodScope.visible(world,chief,plot))continue;
                var chunk=world.getChunkManager().getWorldChunk(plot.getX()>>4,plot.getZ()>>4);
                if(chunk==null)continue;
                var cropState=chunk.getBlockState(plot);
                if(CityRegistryState.CropType.fromLegacyCropName(VillageFarmHarvest.cropName(cropState))!=registered.type()
                        ||!(cropState.getBlock() instanceof net.minecraft.block.CropBlock)
                        ||!((net.minecraft.block.CropBlock)cropState.getBlock()).isMature(cropState))continue;
                visiblePlots.add(plot.asLong());
            }
            var visibleBarrels=new java.util.HashSet<Long>();
            for(BlockPos barrel:city.barrels())
                if(chief.getBlockPos().getSquaredDistance(barrel)<=24*24&&city.allowsEdit(barrel)
                        &&CityFoodScope.visible(world,chief,barrel))visibleBarrels.add(barrel.asLong());
            state.farmRotation.bind(city.id(),registry.knowledgeEpoch(city.id()));
            // Scan stable registered identities/assets, not a changing visibility or maturity prefix.
            var choices=state.farmRotation.capture(city.residents().entrySet().stream()
                            .filter(entry->Boolean.TRUE.equals(entry.getValue())).map(Map.Entry::getKey).sorted().toList(),
                    registry.cropPlots(city.id()).stream().map(plot->plot.pos().asLong()).sorted().toList(),
                    city.barrels().stream().map(BlockPos::asLong).sorted().toList(),choice->{
                        var worker=visibleWorkers.get(choice.worker());
                        return worker!=null&&worker.getVillagerData().getProfession()==net.minecraft.village.VillagerProfession.FARMER
                                &&visiblePlots.contains(choice.plot())&&visibleBarrels.contains(choice.barrel())
                                &&((VillagerDebugAccess)worker).jev$canCityFarm(city.id(),chief.getUuid(),
                                        BlockPos.fromLong(choice.plot()),BlockPos.fromLong(choice.barrel()));
                    });
            for(var choice:choices) {
                var worker=visibleWorkers.get(choice.worker());
                BlockPos plot=BlockPos.fromLong(choice.plot());
                var actual=new LoadedBlockView(world).getBlockState(plot);
                var registered=registry.cropPlot(city.id(),plot);
                if(registered==null)continue;
                farms.add(new FarmCandidate(choice.worker(),plot,VillageFarmHarvest.cropName(actual),
                        BlockPos.fromLong(choice.barrel()),actual));
                String alias="f"+farmWorkers.size();
                farmWorkers.add(ChiefSnapshot.FarmWorker.cityHarvest(alias,registered.type(),
                        Math.min(32,(int)Math.sqrt(chief.squaredDistanceTo(worker)))));
                foodParticipants.add(foodParticipant(city.id(),worker,alias));
            }
        }
        List<dev.zyzy.jev.city.CityBreadBaking.Candidate> bakes=new ArrayList<>();
        List<ChiefSnapshot.BakeWorker> bakeWorkers=new ArrayList<>();
        for(var worker:members) {
            var candidate=((VillagerDebugAccess)worker).jev$cityBakeCandidate(city.id(),chief.getUuid());
            if(candidate==null)continue;
            String alias="k"+bakeWorkers.size();
            bakes.add(candidate);bakeWorkers.add(new ChiefSnapshot.BakeWorker(alias,candidate.wheatUnits(),
                    Math.min(32,(int)Math.sqrt(chief.squaredDistanceTo(worker)))));
            foodParticipants.add(foodParticipant(city.id(),worker,alias));
            if(bakes.size()==8)break;
        }
        ChiefSnapshot snapshot=new ChiefSnapshot(tick,List.of(),stores,farmWorkers,List.of(),List.of(),demand,
                evidence.unknownStores(),surveys.stream().map(dev.zyzy.jev.city.CityChiefSurvey.Target::observation).toList(),bakeWorkers,
                state.foodFeedback.recent(tick),foodParticipants,surveyCapture==null?null:surveyCapture.window());
        state.cityCandidatesAssessed=true;
        state.cityFarmCandidates=farms.size();state.cityStoreCandidates=stores.size();
        state.cityFarmChecks=replenish?state.farmRotation.lastChecks():0;state.cityRuleAction=snapshot.ruleAction();
        if(demand.complete()&&stores.isEmpty()&&farms.isEmpty()&&bakes.isEmpty()) {
            state.lastOutcome="wait:city-food";state.nextTick=tick+(staleRecovery?1200:200);return state.lastOutcome;
        }
        if(!demand.complete()&&stores.isEmpty()&&farms.isEmpty()&&bakes.isEmpty()&&surveys.isEmpty()){
            surveyAccess.jev$commitChiefSurveyCapture(surveyCapture,true);
            state.lastOutcome="wait:city-survey-no-candidate";state.nextTick=tick+(staleRecovery?1200:200);return state.lastOutcome;
        }
        var rule=snapshot.ruleAction();
        ChiefAnswer fallback=new ChiefAnswer(rule,rule==ChiefAnswer.Action.WAIT?-1:0,"Local food demand and surplus rule","rule-based",0,0);
        return dispatch(state,chief,snapshot,List.of(),List.copyOf(storeIds),List.copyOf(farms),List.of(),List.of(),
                null,null,fallback,staleRecovery,new CityTicket(world,city.id(),chief.getUuid(),List.copyOf(storeTickets),
                         registry.knowledgeEpoch(city.id()),surveys,List.copyOf(bakes),surveyCapture));
    }

    private String dispatch(State state,VillagerEntity chief,ChiefSnapshot snapshot,
                            List<UUID> workIds,List<UUID> storeIds,List<FarmCandidate> farmCandidates,
                            List<UUID> buildIds,List<VillageTradePlan.Quote> tradeQuotes,
                            BlockPos store,BlockPos build,ChiefAnswer fallback,boolean staleRecovery,CityTicket cityTicket) {
        long tick=snapshot.tick();
        state.cityTicket=cityTicket;
        long generation = ++state.generation;
        state.nextTick = cityTicket==null?tick+1200:
                state.cityPlanClock.afterDispatch(tick,remote&&client!=null&&(requestCapacityAvailable()||state.grantOrdinal>0));
        if (!modeReady()) return state.lastOutcome="wait:api-ledger";
        if (remoteRequired && (!remote || transportDisabled)) return state.lastOutcome="wait:remote-disabled";
        if (!remoteRequired) {
            apply(state, chief, snapshot, workIds, storeIds, farmCandidates, buildIds, tradeQuotes,
                    store, build, fallback, generation);
            return state.lastOutcome;
        }
        // Remote mode never substitutes a programmed economic order for a model reply.
        if(cityTicket!=null) {
            if(staleRecovery) {
                state.nextTick=tick+200;
                return state.lastOutcome="wait:remote-stale";
            }
            if(client==null)return state.lastOutcome="wait:missing-key";
            if(!requestCapacityAvailable()&&state.grantOrdinal==0)return state.lastOutcome="wait:remote-budget-exhausted";
            if(!state.cityPlanClock.remoteDue(tick)) {
                state.nextTick=state.cityPlanClock.nextRemoteTick();
                return state.lastOutcome="wait:remote-cooldown";
            }
        }
        if (staleRecovery) {
            state.nextTick=tick+200;
            return state.lastOutcome="wait:remote-stale";
        }
        if (client == null) {
            state.nextTick=tick+200;
            return state.lastOutcome="wait:missing-key";
        }
        if (!requestCapacityAvailable() && state.grantOrdinal == 0) {
            state.nextTick=tick+200;
            return state.lastOutcome="wait:remote-budget-exhausted";
        }
        if (cityTicket == null && tick < state.legacyNextRemoteTick) {
            state.nextTick = state.legacyNextRemoteTick;
            return state.lastOutcome="wait:remote-cooldown";
        }
        if (state.grantOrdinal == 0) {
            int ordinal = ++reservedOrdinal;
            CompletableFuture<ApiRunLedger.Snapshot> ack = ledger.reserve(ordinal);
            monitorWrite(ack);
            state.reservation = new Reservation(ordinal,generation,modeVersion,chief,(ServerWorld)chief.getWorld(),
                    cityTicket==null?null:cityTicket.cityId(),cityTicket==null?-1:cityTicket.epoch(),ack);
            return state.lastOutcome="reservation-pending";
        }
        int requestNumber = state.grantOrdinal;
        state.grantOrdinal = 0;
        long startedNanos = System.nanoTime();
        state.lastOutcome = "request-pending";
        CompletableFuture<ChiefAnswer> pending;
        try {
            synchronized (receiptGate) {
                // Capture happened above, outside this lock. The client only serializes immutable
                // candidates and submits HttpClient.sendAsync; no entity reads or disk waits here.
                if (closed || transportDisabled || !ledgerError.equals("none") || !modeReady()
                        || !ledger.error().equals("none") || !remoteRequired || !remote)
                    return state.lastOutcome="wait:send-invalidated";
                outstandingReceipts++;
                sentThisBoot++;
                if (cityTicket == null)
                    state.legacyNextRemoteTick = tick > Long.MAX_VALUE - 1200 ? Long.MAX_VALUE : tick + 1200;
                pending = client.decide(snapshot);
                // Only the already captured bounded input; submitting a future is not delivery or permission.
                state.lastSubmittedInput = snapshot;
                state.lastSubmittedRequest = requestNumber;
            }
        }
        catch (RuntimeException invalid) {
            finishReceipt(requestNumber,null,invalid);
            recordRequestSince(requestNumber, chief.getUuid(), "failed", startedNanos, invalid);
            state.lastRemoteOutcome = "failed";
            state.lastRemoteResultRequest = requestNumber;
            state.lastRemoteDecision = "no-reply";
            state.lastRemoteReason = remoteFailureCode(invalid);
            state.lastRemoteFailureClass = DeepSeekChiefClient.failureClass(invalid);
            state.nextTick=chief.getWorld().getTime()+200;
            return state.lastOutcome="wait:remote-failed";
        }
        if(cityTicket!=null)state.cityPlanClock.requestStarted(tick);
        state.pending = pending;
        if(cityTicket!=null)((VillagerDebugAccess)chief).jev$commitChiefSurveyCapture(cityTicket.surveyCapture(),false);
        peakPending = Math.max(peakPending,
                (int) chiefs.values().stream().filter(current -> current.pending != null).count());
        pending.whenComplete((answer, error) -> {
            finishReceipt(requestNumber,answer,error);
            long latencyMs = Math.max(0, TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedNanos));
            if (closed) return;
            server.execute(() -> {
                if (closed) return;
                recordRequest(requestNumber, chief.getUuid(), error == null ? "succeeded"
                        : pending.isCancelled() ? "cancelled" : "failed", latencyMs, error);
                if (state.pending != pending || state.generation != generation) return;
                state.pending = null;
                state.lastRemoteResultRequest = requestNumber;
                if (error != null) {
                    state.lastRemoteOutcome = "failed";
                    state.lastRemoteDecision = "no-reply";
                    state.lastRemoteReason = remoteFailureCode(error);
                    state.lastRemoteFailureClass = DeepSeekChiefClient.failureClass(error);
                    state.nextTick=chief.getWorld().getTime()+200;
                    state.lastOutcome="wait:remote-failed";
                } else {
                    state.lastRemoteFailureClass = DeepSeekChiefClient.FailureClass.NONE;
                    state.lastRemoteDecision = answer.action().name();
                    state.lastRemoteReason = answer.reason();
                    apply(state, chief, snapshot, workIds, storeIds, farmCandidates, buildIds, tradeQuotes,
                            store, build, answer, generation);
                    state.lastRemoteOutcome = state.lastOutcome;
                }
            });
        });
        return state.lastOutcome;
    }

    private void recordRequestSince(int requestNumber, UUID chiefId, String result, long startedNanos, Throwable failure) {
        recordRequest(requestNumber, chiefId, result,
                Math.max(0, TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedNanos)), failure);
    }

    /** Only trusted transport/protocol codes are shown; never exception bodies or credentials. */
    private static String remoteFailureCode(Throwable error) {
        return DeepSeekChiefClient.failureCode(error);
    }

    private void recordRequest(int requestNumber, UUID chiefId, String result, long latencyMs, Throwable failure) {
        switch (result) {
            case "succeeded" -> apiSucceeded++;
            case "cancelled" -> apiCancelled++;
            default -> apiFailed++;
        }
        lastLatencyMs = latencyMs;
        maxLatencyMs = Math.max(maxLatencyMs, latencyMs);
        var category = DeepSeekChiefClient.failureClass(failure);
        String code = remoteFailureCode(failure);
        if (failure != null) { lastFailureClass = category; lastFailureCode = code; }
        JevMinecraft.LOGGER.info("Jev chief request={} chief={} result={} latencyMs={} failureClass={} failureCode={}",
                requestNumber, chiefId, result, latencyMs, category, code);
    }

    private void apply(State state, VillagerEntity chief, ChiefSnapshot snapshot,
                       List<UUID> workIds, List<UUID> storeIds, List<FarmCandidate> farmCandidates,
                       List<UUID> buildIds, List<VillageTradePlan.Quote> tradeQuotes,
                       BlockPos store, BlockPos build,
                       ChiefAnswer answer, long generation) {
        if (state.generation != generation || !validChief(chief) || state.chief != chief) {
            rejected++; state.lastOutcome = "stale"; return;
        }
        if (chief.getWorld().getTime() - snapshot.tick() > 200) {
            // Discard the old observation. The next chief tick will capture fresh candidates;
            // never pass the delayed answer (or its old candidate IDs) to a fallback.
            if(state.cityTicket!=null) {
                state.nextTick = chief.getWorld().getTime();
                state.staleRecovery = true;
                rejected++; state.lastOutcome = "stale"; return;
            }
            state.nextTick = chief.getWorld().getTime()+200;
            state.staleRecovery = false;
            rejected++; state.lastOutcome = "wait:remote-stale"; return;
        }
        if(state.cityTicket!=null) {
            applyCity(state,chief,snapshot,storeIds,farmCandidates,answer,state.cityTicket);return;
        }
        var registry=CityRegistryState.get((ServerWorld)chief.getWorld());
        if(!registry.writable()||registry.residentOwner(chief.getUuid())!=null) {
            rejected++;state.lastOutcome="scope-changed";return;
        }
        if (answer.action() == ChiefAnswer.Action.WAIT) {
            state.lastOutcome = "wait:" + answer.model(); return;
        }
        if (answer.action() == ChiefAnswer.Action.TRADE) {
            ServerPlayerEntity player = consentingPlayer(state, chief, store);
            if (player == null || answer.workerIndex() >= tradeQuotes.size()
                    || !(chief.getWorld() instanceof ServerWorld world)) {
                rejected++; state.lastOutcome = "trade-consent-expired"; return;
            }
            var quote = tradeQuotes.get(answer.workerIndex());
            var entity = world.getEntity(quote.merchant());
            if (!(entity instanceof VillagerEntity merchant)
                    || !legacyMember(world,merchant)
                    || merchant.squaredDistanceTo(player) > 8 * 8
                    || !((VillagerDebugAccess) merchant).jev$canChiefTrade(player)
                    || !VillageTradePlan.stillValid(world, store, merchant, quote)) {
                rejected++; state.lastOutcome = "trade-offer-stale"; return;
            }
            clearProposal(state);
            String receipt = UUID.randomUUID().toString();
            if (!VillageTradeReceipt.mark(world, store, merchant.getOffers().get(quote.offerIndex()), receipt)) {
                rejected++; state.lastOutcome = "trade-source-unavailable"; return;
            }
            state.proposal = new TradeProposal(player.getUuid(), quote, store.toImmutable(),
                    world, world.getTime() + 200, answer.model(), receipt);
            accepted++;
            state.lastOutcome = "trade-suggested:" + answer.model() + ":t" + answer.workerIndex();
            player.sendMessage(Text.literal("Village chief suggests vanilla trade: withdraw "
                    + quote.buy().getCount() + " " + Registries.ITEM.getId(quote.buy().getItem())
                    + (quote.secondBuy().isEmpty() ? "" : " and " + quote.secondBuy().getCount()
                            + " " + Registries.ITEM.getId(quote.secondBuy().getItem()))
                    + " from the registered barrel, then trade with villager " + merchant.getUuid()
                    + " for " + quote.sell().getCount() + " "
                    + Registries.ITEM.getId(quote.sell().getItem()) + ". Offer index="
                    + quote.offerIndex() + "; expires in 10 seconds."), false);
            return;
        }
        if (answer.action() == ChiefAnswer.Action.FARM) {
            if (answer.workerIndex() >= farmCandidates.size() || store == null
                    || !(chief.getWorld() instanceof ServerWorld world)
                    || !store.equals(VillageStoreState.get(world).forChief(chief.getUuid()))) {
                rejected++; state.lastOutcome = "invalid-farm"; return;
            }
            FarmCandidate farm = farmCandidates.get(answer.workerIndex());
            var entity = world.getEntity(farm.worker());
            if (!(entity instanceof VillagerEntity worker)
                    || !legacyMember(world,worker)
                    || !world.isChunkLoaded(farm.plot())
                    || !farm.crop().equals(VillageFarmHarvest.cropName(world.getBlockState(farm.plot())))
                    || chief.squaredDistanceTo(worker) > 24 * 24
                    || !((VillagerDebugAccess) worker).jev$assignChiefFarm(
                            chief.getUuid(), farm.plot(), store, answer.model())) {
                rejected++; state.lastOutcome = "farm-rejected"; return;
            }
            accepted++;
            state.lastOutcome = "farm:" + answer.model() + ":f" + answer.workerIndex();
            return;
        }
        if (answer.action() == ChiefAnswer.Action.BUILD) {
            if (answer.workerIndex() >= buildIds.size() || store == null || build == null
                    || !(chief.getWorld() instanceof ServerWorld world)
                    || !store.equals(VillageStoreState.get(world).forChief(chief.getUuid()))
                    || !build.equals(VillageBuildState.get(world).forChief(chief.getUuid()))) {
                rejected++; state.lastOutcome = "invalid-build"; return;
            }
            var entity = world.getEntity(buildIds.get(answer.workerIndex()));
            if (!(entity instanceof VillagerEntity worker)
                    || !legacyMember(world,worker)
                    || chief.squaredDistanceTo(worker) > 24 * 24) {
                rejected++; state.lastOutcome = "build-worker-unavailable"; return;
            }
            VillagerDebugAccess access = (VillagerDebugAccess) worker;
            if (!access.jev$assignChiefBuild(chief.getUuid(), build, store, answer.model())) {
                rejected++; state.lastOutcome = "build-rejected:" + access.jev$chiefBuildResult(); return;
            }
            accepted++;
            state.lastOutcome = "build:" + answer.model() + ":b" + answer.workerIndex();
            return;
        }
        List<UUID> ids = answer.action() == ChiefAnswer.Action.STORE ? storeIds : workIds;
        if (answer.workerIndex() >= ids.size() || !(chief.getWorld() instanceof ServerWorld world)) {
            rejected++; state.lastOutcome = "invalid-worker"; return;
        }
        var candidate = world.getEntity(ids.get(answer.workerIndex()));
        if (!(candidate instanceof VillagerEntity worker) || worker.getWorld() != chief.getWorld()
                || !legacyMember(world,worker)
                || chief.squaredDistanceTo(worker) > 24 * 24) {
            rejected++; state.lastOutcome = "worker-rejected"; return;
        }
        if (answer.action() == ChiefAnswer.Action.STORE) {
            if (store == null || !store.equals(VillageStoreState.get(world).forChief(chief.getUuid()))
                    || !((VillagerDebugAccess) worker).jev$assignChiefStore(chief.getUuid(), store, answer.model())) {
                rejected++; state.lastOutcome = "store-rejected"; return;
            }
            accepted++;
            state.lastOutcome = "store:" + answer.model() + ":s" + answer.workerIndex();
            return;
        }
        if (!((VillagerDebugAccess) worker).jev$assignChiefWork(chief.getUuid(), answer.model())) {
            rejected++; state.lastOutcome = "worker-rejected"; return;
        }
        accepted++;
        state.lastOutcome = "work:" + answer.model() + ":w" + answer.workerIndex();
    }

    private static boolean validChief(VillagerEntity chief) {
        return chief != null && chief.isAlive() && !chief.isRemoved()
                && chief.getCommandTags().contains(CHIEF_TAG) && chief.getWorld() instanceof ServerWorld;
    }

    /** The legacy order scope ends when either participant joins a persistent city. */
    private static boolean legacyMember(ServerWorld world,VillagerEntity entity) {
        var registry=CityRegistryState.get(world);
        return entity.getWorld()==world && registry.writable() && registry.residentOwner(entity.getUuid())==null;
    }

    private static ChiefSnapshot.FoodParticipant foodParticipant(UUID city,VillagerEntity worker,String alias) {
        var access=(VillagerDebugAccess)worker;
        return new ChiefSnapshot.FoodParticipant(alias,CityFoodWorkFeedback.residentAlias(city,worker.getUuid()),
                access.jev$foodPlanGoal(),access.jev$foodPlanRevision());
    }

    private void applyCity(State state,VillagerEntity chief,ChiefSnapshot snapshot,List<UUID> storeIds,
                           List<FarmCandidate> farms,ChiefAnswer answer,CityTicket ticket) {
        if(chief.getWorld()!=ticket.world()||!chief.getUuid().equals(ticket.leader())||snapshot.foodDemand()==null) {
            rejected++;state.lastOutcome="city-scope-changed";return;
        }
        var world=ticket.world();var registry=CityRegistryState.get(world);
        var city=registry.residentOwner(chief.getUuid());
        if (dev.zyzy.jev.city.economy.EmeraldLaborService.enabled(world, ticket.cityId())) {
            rejected++; state.lastOutcome="city-labor-enabled"; return;
        }
        if(!registry.writable()||city==null||!city.id().equals(ticket.cityId())||!cityChief(chief,city)
                ||ticket.epoch()!=registry.knowledgeEpoch(city.id())) {
            rejected++;state.lastOutcome="city-scope-changed";return;
        }
        var demand=CityFoodObservation.capture(world,city,chief);
        var originalDemand=snapshot.foodDemand();
        var heard=new dev.zyzy.jev.ai.VillagerChiefFoodContext(snapshot.tick(),originalDemand.complete(),
                originalDemand.pendingMeals(),originalDemand.publicFoodPortions(),originalDemand.unknownResidents(),
                snapshot.unknownStores(),originalDemand.reportedResidents(),originalDemand.oldestReportAge());
        state.foodDemand=demand;state.foodDemandTick=world.getTime();
        if(answer.action()==ChiefAnswer.Action.WAIT) {state.lastOutcome="wait:"+answer.model();return;}
        if(answer.action()==ChiefAnswer.Action.SURVEY) {
            int index=answer.workerIndex();
            if(!remoteRequired||snapshot.foodDemand().complete()||index<0||index>=ticket.surveys().size()
                    ||index>=snapshot.surveySites().size()
                    ||!((VillagerDebugAccess)chief).jev$assignChiefSurvey(city.id(),ticket.surveys().get(index))) {
                rejected++;state.lastOutcome="city-survey-rejected";return;
            }
            state.lastOutcome="survey:"+answer.model();return;
        }
        if(answer.action()==ChiefAnswer.Action.FARM&&snapshot.foodDemand().complete()!=demand.complete()) {
            rejected++;state.lastOutcome="city-food-knowledge-scope-changed";return;
        }
        boolean replenish=!demand.complete()||demand.nextReplenishing(city.foodReplenishing());
        if(demand.complete())registry.setFoodReplenishing(city.name(),replenish);
        if(answer.action()==ChiefAnswer.Action.WAIT) {state.lastOutcome="wait:"+answer.model();return;}
        int index=answer.workerIndex();
        if(answer.action()==ChiefAnswer.Action.BAKE) {
            if(!remoteRequired||index<0||index>=ticket.bakes().size()||index>=snapshot.bakingWorkers().size()) {
                rejected++;state.lastOutcome="invalid-city-bake";return;
            }
            var candidate=ticket.bakes().get(index);var loaded=world.getEntity(candidate.resident());
            if(!(loaded instanceof VillagerEntity worker)||!((VillagerDebugAccess)worker)
                    .jev$proposeCityBake(city.id(),chief.getUuid(),candidate,answer.model(),heard)) {
                rejected++;state.lastOutcome="city-bake-rejected";return;
            }
            offered++;state.lastOutcome="city-bake-offered:"+answer.model()+":k"+index+":pending-worker";return;
        }
        if(answer.action()==ChiefAnswer.Action.STORE) {
            if(index<0||index>=storeIds.size()||index>=ticket.stores().size()) {
                rejected++;state.lastOutcome="invalid-city-store";return;
            }
            var parcel=ticket.stores().get(index);
            BlockPos barrel=parcel.barrel();var entity=world.getEntity(storeIds.get(index));
            if(!(entity instanceof VillagerEntity worker)||chief.squaredDistanceTo(worker)>24*24
                    ||!city.barrels().contains(barrel)||!city.allowsEdit(barrel)
                    ||chief.getBlockPos().getSquaredDistance(barrel)>24*24||!CityFoodScope.visible(world,chief,barrel)) {
                rejected++;state.lastOutcome="city-store-rejected";return;
            }
            var access=(VillagerDebugAccess)worker;
            int slot=access.jev$cityStoreSlot(city.id(),chief.getUuid(),barrel);
            int seed=worker.getVillagerData().getProfession()==net.minecraft.village.VillagerProfession.FARMER?1:0;
            var food=((dev.zyzy.jev.city.ResidentFoodAccess)worker).jev$foodState();
            int cargo=dev.zyzy.jev.city.economy.EmeraldLaborState.publicCargo(world,city.id(),worker.getUuid());
            if(!parcel.worker().equals(worker.getUuid())||slot!=parcel.slot()
                    ||!net.minecraft.item.ItemStack.areItemsAndComponentsEqual(worker.getInventory().getStack(slot),parcel.cargo())
                    ||worker.getInventory().getStack(slot).getCount()!=parcel.cargo().getCount()
                    ||dev.zyzy.jev.city.CityFoodItems.movableFromSlot(worker.getInventory(),slot,seed,cargo,food.pending())!=parcel.movable()) {
                rejected++;state.lastOutcome="city-store-candidate-changed";return;
            }
            var result=cityWorkerOrder(remoteRequired,
                    ()->access.jev$proposeCityStore(city.id(),chief.getUuid(),barrel,answer.model(),heard),
                    ()->access.jev$assignCityStore(city.id(),chief.getUuid(),barrel,answer.model()));
            if(result==CityWorkerOrderResult.REJECTED) {
                rejected++;state.lastOutcome="city-store-rejected";return;
            }
            if(result==CityWorkerOrderResult.OFFERED) {
                offered++;state.lastOutcome="city-store-offered:"+answer.model()+":s"+index+":pending-worker";
            } else {
                accepted++;state.lastOutcome="city-store:"+answer.model()+":s"+index;
            }
            return;
        }
        if(answer.action()!=ChiefAnswer.Action.FARM||!replenish||index<0||index>=farms.size()) {
            rejected++;state.lastOutcome=!replenish?"city-food-target-reached":"invalid-city-farm";return;
        }
        FarmCandidate farm=farms.get(index);var entity=world.getEntity(farm.worker());
        if(!(entity instanceof VillagerEntity worker)) {
            rejectCityFarm(state,farm,"farm-worker-unavailable",world.getTime());return;
        }
        if(chief.squaredDistanceTo(worker)>24*24) {
            rejectCityFarm(state,farm,"farm-worker-distant",world.getTime());return;
        }
        if(CityRegistryState.get(world).cropPlot(city.id(),farm.plot())==null
                ||!new LoadedBlockView(world).getBlockState(farm.plot()).equals(farm.matureCrop())) {
            rejectCityFarm(state,farm,"farm-crop-changed",world.getTime());return;
        }
        if(!city.barrels().contains(farm.barrel())
                ||!city.allowsEdit(farm.plot())||!city.allowsEdit(farm.barrel())
                ||chief.getBlockPos().getSquaredDistance(farm.plot())>24*24
                ||chief.getBlockPos().getSquaredDistance(farm.barrel())>24*24
                ||!CityFoodScope.visible(world,chief,farm.plot())||!CityFoodScope.visible(world,chief,farm.barrel())) {
            rejectCityFarm(state,farm,"farm-site-permission-or-sight-changed",world.getTime());return;
        }
        var access=(VillagerDebugAccess)worker;
        var result=cityWorkerOrder(remoteRequired,
                ()->access.jev$proposeCityFarm(city.id(),chief.getUuid(),farm.plot(),farm.barrel(),answer.model(),heard),
                ()->access.jev$assignCityFarm(city.id(),chief.getUuid(),farm.plot(),farm.barrel(),answer.model()));
        if(result==CityWorkerOrderResult.REJECTED) {
            rejectCityFarm(state,farm,remoteRequired?access.jev$publicWorkLastFailure():"farm-assignment-recheck-failed",world.getTime());return;
        }
        state.farmRotation.accepted(farm.worker(),farm.plot().asLong());
        if(result==CityWorkerOrderResult.OFFERED) {
            offered++;state.lastOutcome="city-farm-offered:"+answer.model()+":f"+index+":pending-worker";
        } else {
            accepted++;state.lastOutcome="city-farm:"+answer.model()+":f"+index;
        }
    }

    private void rejectCityFarm(State state,FarmCandidate farm,String reason,long tick) {
        rejected++;state.lastOutcome="city-farm-rejected";
        state.lastCityFarmFailure=reason;state.lastCityFarmFailureWorker=farm.worker().toString();state.lastCityFarmFailureTick=tick;
    }

    enum CityWorkerOrderResult { OFFERED, ASSIGNED, REJECTED }

    /** A rejected remote proposal never falls through to an administrative assignment. */
    static CityWorkerOrderResult cityWorkerOrder(boolean requireWorkerDecision,
                                                BooleanSupplier propose,BooleanSupplier assign) {
        if(requireWorkerDecision)
            return propose.getAsBoolean()?CityWorkerOrderResult.OFFERED:CityWorkerOrderResult.REJECTED;
        return assign.getAsBoolean()?CityWorkerOrderResult.ASSIGNED:CityWorkerOrderResult.REJECTED;
    }

    private ServerPlayerEntity consentingPlayer(State state, VillagerEntity chief, BlockPos store) {
        if (state.tradePlayerId == null || store == null || !(chief.getWorld() instanceof ServerWorld world)
                || world.getTime() > state.tradeConsentUntil
                || !store.equals(VillageStoreState.get(world).forChief(chief.getUuid()))) return null;
        ServerPlayerEntity player = server.getPlayerManager().getPlayer(state.tradePlayerId);
        return player != null && player.isAlive() && !player.isRemoved()
                && player.getWorld() == world && world.isChunkLoaded(store)
                && player.squaredDistanceTo(chief) <= 24 * 24
                && player.getBlockPos().getSquaredDistance(store) <= 8 * 8 ? player : null;
    }

    private void invalidate(State state) {
        ((VillagerDebugAccess)state.chief).jev$cancelChiefSurvey();
        state.generation++;
        state.reservation = null;
        state.grantOrdinal = 0;
        if (state.pending != null) {
            state.lastRemoteOutcome = "cancelled";
            state.lastRemoteDecision = "no-reply";
            state.lastRemoteReason = "none";
            state.lastRemoteFailureClass = DeepSeekChiefClient.FailureClass.CANCELLED;
            state.pending.cancel(true);
        }
        state.pending = null;
        state.cityTicket = null;
        state.staleRecovery = false;
        clearProposal(state);
        state.lastOutcome = "invalidated";
    }

    private void clearProposal(State state) {
        TradeProposal proposal = state.proposal;
        if (proposal == null) return;
        state.proposal = null;
        VillageTradeReceipt.clear(proposal.world(), proposal.store(), proposal.receipt());
    }

    private static final class State {
        private VillagerEntity chief;
        private long generation, nextTick, lastForcedTick = Long.MIN_VALUE / 2;
        private long legacyNextRemoteTick;
        private CompletableFuture<ChiefAnswer> pending;
        private Reservation reservation;
        private int grantOrdinal;
        private boolean staleRecovery;
        private CityTicket cityTicket;
        private CityFoodDemand foodDemand;
        private int unknownStores;
        private boolean cityCandidatesAssessed;
        private String lastCityFarmFailure="none",lastCityFarmFailureWorker="none";
        private long lastCityFarmFailureTick=-1;
        private final CityFarmRotation farmRotation=new CityFarmRotation();
        private final CityChiefPlanClock cityPlanClock=new CityChiefPlanClock();
        private final CityFoodWorkFeedback foodFeedback=new CityFoodWorkFeedback();
        private ServerWorld feedbackWorld;
        private String cityPauseReason="none";
        private long cityCandidateTick=-1;
        private int cityFarmCandidates,cityStoreCandidates,cityFarmChecks;
        private ChiefAnswer.Action cityRuleAction=ChiefAnswer.Action.WAIT;
        private long foodDemandTick=-1;
        private UUID tradePlayerId;
        private long tradeConsentUntil;
        private TradeProposal proposal;
        private String lastOutcome = "none";
        private String lastRemoteOutcome = "none";
        private String lastRemoteDecision = "none";
        private ChiefSnapshot lastSubmittedInput;
        private int lastSubmittedRequest = -1, lastRemoteResultRequest = -1;
        private String lastRemoteReason = "none";
        private DeepSeekChiefClient.FailureClass lastRemoteFailureClass = DeepSeekChiefClient.FailureClass.NONE;

        private State(VillagerEntity chief, long nextTick) {
            this.chief = chief;
            this.nextTick = nextTick;
        }
    }

    private record FarmCandidate(UUID worker, BlockPos plot, String crop,BlockPos barrel,
                                 net.minecraft.block.BlockState matureCrop) {
        private FarmCandidate(UUID worker,BlockPos plot,String crop,BlockPos barrel) {this(worker,plot,crop,barrel,null);}
        private FarmCandidate(UUID worker,BlockPos plot,String crop) {this(worker,plot,crop,null);}
    }
    private record CityStoreCandidate(UUID worker,BlockPos barrel,int slot,net.minecraft.item.ItemStack cargo,int movable) {
        private CityStoreCandidate {barrel=barrel.toImmutable();cargo=cargo.copy();}
    }
    private record CityTicket(ServerWorld world,UUID cityId,UUID leader,List<CityStoreCandidate> stores,long epoch,
                              List<dev.zyzy.jev.city.CityChiefSurvey.Target> surveys,
                              List<dev.zyzy.jev.city.CityBreadBaking.Candidate> bakes,dev.zyzy.jev.city.CityChiefSurvey.Capture surveyCapture) {
        private CityTicket(ServerWorld world,UUID cityId,UUID leader,List<CityStoreCandidate> stores,long epoch,
                            List<dev.zyzy.jev.city.CityChiefSurvey.Target> surveys) {
            this(world,cityId,leader,stores,epoch,surveys,List.of(),null);
        }
        private CityTicket(ServerWorld world,UUID cityId,UUID leader,List<CityStoreCandidate> stores,long epoch) {
            this(world,cityId,leader,stores,epoch,List.of());
        }
    }
    private record Reservation(int ordinal,long generation,long modeVersion,VillagerEntity chief,
                               ServerWorld world,UUID cityId,long cityEpoch,CompletableFuture<ApiRunLedger.Snapshot> ack) { }
    private record Receipt(int ordinal,long input,long output,String disabled) { }
    private static final class TradeProposal {
        private final UUID playerId;
        private final VillageTradePlan.Quote quote;
        private final BlockPos store;
        private final ServerWorld world;
        private final long until;
        private final String provider;
        private final String receipt;
        private int withdrawnFirst, withdrawnSecond, withdrawnUnion;
        private TradeOffer inputOffer;
        private long inputTick;
        private boolean inputSourced;

        private TradeProposal(UUID playerId, VillageTradePlan.Quote quote, BlockPos store,
                              ServerWorld world, long until, String provider, String receipt) {
            this.playerId = playerId;
            this.quote = quote;
            this.store = store;
            this.world = world;
            this.until = until;
            this.provider = provider;
            this.receipt = receipt;
        }

        private UUID playerId() { return playerId; }
        private VillageTradePlan.Quote quote() { return quote; }
        private BlockPos store() { return store; }
        private ServerWorld world() { return world; }
        private long until() { return until; }
        private String provider() { return provider; }
        private String receipt() { return receipt; }

        private void recordInput(TradeOffer offer, long tick, boolean sourced) {
            inputOffer = offer;
            inputTick = tick;
            inputSourced = sourced;
        }

        private boolean hasSourcedInput(TradeOffer offer, long tick) {
            return inputSourced && inputOffer == offer && inputTick == tick;
        }

        private void recordWithdrawal(VillageTradePlan.Stock before, VillageTradePlan.Stock after) {
            withdrawnFirst = Math.max(0, withdrawnFirst + before.first() - after.first());
            withdrawnSecond = Math.max(0, withdrawnSecond + before.second() - after.second());
            withdrawnUnion = Math.max(0, withdrawnUnion + before.union() - after.union());
        }

        private boolean hasPlayerWithdrawal() {
            return withdrawnFirst >= quote.buy().getCount()
                    && withdrawnSecond >= quote.secondBuy().getCount()
                    && withdrawnUnion >= quote.buy().getCount() + quote.secondBuy().getCount();
        }
    }
}
