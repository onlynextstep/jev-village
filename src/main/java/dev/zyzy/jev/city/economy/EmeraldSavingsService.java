package dev.zyzy.jev.city.economy;

import dev.zyzy.jev.city.CityRegistryState;
import dev.zyzy.jev.city.ResidentFoodAccess;
import dev.zyzy.jev.city.ResidentFoodState;
import dev.zyzy.jev.network.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.inventory.*;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.Vec3d;
import static dev.zyzy.jev.city.economy.EmeraldAccountRegistryState.*;

/** Real Jev chooses private cash custody. Server-thread execution, ordinary saves, no rule decision fallback. */
public final class EmeraldSavingsService {
    public static final String QUESTION_VERSION = "emerald-private-savings-v1";
    public static final long THINK_TICKS = 1200;
    private static final Map<MinecraftServer, EmeraldSavingsService> SERVICES = new IdentityHashMap<>();
    private static final String INSTRUCTIONS = "You are this villager. Decide one personal money-management action "
            + "to meet your basic needs and preserve wealth, using only the observed state. DEPOSIT_n moves n real "
            + "Emeralds from your carried wallet into your own nearby savings barrel. WITHDRAW_n moves n back "
            + "into your wallet. Both stores remain your personal property; neither is village treasury. WAIT leaves "
            + "both unchanged. Choose direction and exact amount according to your current resources, needs and "
            + "uncertainty; there is no mandated saving ratio or required transfer. Unknown prices/forecasts are "
            + "not evidence of free goods or income. The options list contains only currently executable integer "
            + "amounts, at most one stack per action. Java checks ownership, reach, inventories and freshness again.";
    private final ConcurrentLinkedQueue<Completion> completions = new ConcurrentLinkedQueue<>();
    private final Map<UUID, Map<String, Object>> actors = new LinkedHashMap<>();
    private Pending pending;
    private boolean closed;
    private long applied, waits, rejected;
    private String lastError = "none";
    private record Pending(UUID request, Account wallet, Account savings, VillagerEntity resident,
            long tick, long started, List<ItemStack> walletBefore, List<ItemStack> savingsBefore,
            Map<String, String> choices, CompletableFuture<JevChoiceAnswer> future) { }
    private record Completion(UUID request, JevChoiceAnswer answer, Throwable failure) { }
    private EmeraldSavingsService(MinecraftServer server) { }
    private static EmeraldSavingsService get(MinecraftServer server) {
        return SERVICES.computeIfAbsent(server, EmeraldSavingsService::new);
    }
    public static Map<String, Object> enable(ServerWorld world, String name, boolean value) {
        if (!world.getServer().isOnThread() || world != world.getServer().getOverworld())
            throw new IllegalStateException("economy-overworld-server-thread-required");
        var cities = CityRegistryState.lookup(world);
        var city = cities == null ? null : cities.find(name);
        if (city == null || !cities.writable()) throw new IllegalArgumentException("city-not-found");
        EmeraldEconomyState.get(world).enable(city.id(), value);
        return get(world.getServer()).status(world);
    }
    public static Map<String, Object> inspect(ServerWorld world) {
        if (!world.getServer().isOnThread() || world != world.getServer().getOverworld())
            throw new IllegalStateException("economy-overworld-server-thread-required");
        return get(world.getServer()).status(world);
    }
    public static void tick(MinecraftServer server) {
        if(!server.getTickManager().shouldTick())return;
        var world = server.getOverworld(); var state = EmeraldEconomyState.lookup(world);
        var service = SERVICES.get(server);
        if (service == null && state != null && state.anyEnabled()) service = get(server);
        if (service != null) service.tick(world, state);
    }
    private void tick(ServerWorld world, EmeraldEconomyState state) {
        if (closed) return;
        drain(world, state);
        try {
            if (pending != null || state == null || !state.anyEnabled()) return;
            if (!EmeraldDecisionService.available(world)) return;
            var registry = EmeraldAccountRegistryState.lookup(world);
            if (registry == null || !registry.writable()) return;
            for (var account : registry.all()) {
                if (account.kind() != Kind.SAVINGS || !state.enabled(account.cityId())
                        || world.getTime() < state.nextDecision(account.ownerId())) continue;
                if (!eligible(world, account)) continue;
                if (dispatch(world, account)) state.defer(account.ownerId(), Math.addExact(world.getTime(), THINK_TICKS));
                return;
            }
        } catch (RuntimeException unavailable) { lastError = safeReason(unavailable); }
    }
    static boolean actorConversationBusy(ServerWorld world,UUID actor){var s=SERVICES.get(world.getServer());return s!=null&&s.pending!=null&&s.pending.wallet().ownerId().equals(actor);}
    private boolean eligible(ServerWorld world, Account savings) {
        if (EmeraldTreasuryPurchaseService.actorConversationBusy(world,savings.ownerId())||!(world.getEntity(savings.ownerId()) instanceof VillagerEntity resident) || !resident.isAlive()
                || resident.isBaby() || !resident.getNavigation().isIdle()
                || resident.getPos().squaredDistanceTo(Vec3d.ofCenter(savings.barrelPos())) > 16) return false;
        try {
            var registry = EmeraldAccountRegistryState.lookup(world); var wallet = registry.personal(savings.ownerId());
            if (wallet == null) return false;
            EmeraldAccountService.paymentInventory(world, wallet); EmeraldAccountService.paymentInventory(world, savings);
            return true;
        } catch (RuntimeException unavailable) { return false; }
    }
    private boolean dispatch(ServerWorld world, Account offered) {
        if (!eligible(world, offered)) return false;
        var registry = EmeraldAccountRegistryState.lookup(world); var wallet = registry.personal(offered.ownerId());
        var savings = registry.savings(offered.ownerId());
        if (!offered.equals(savings)) return false;
        var resident = (VillagerEntity) world.getEntity(wallet.ownerId());
        var carried = EmeraldAccountService.paymentInventory(world, wallet);
        var stored = EmeraldAccountService.paymentInventory(world, savings);
        var options = savingsChoices(maximum(carried, stored), maximum(stored, carried));
        var food = ((ResidentFoodAccess) resident).jev$foodState();
        Map<String, Object> observation = Map.of("schema", QUESTION_VERSION,
                "walletEmeralds", EmeraldAccountService.countEmeralds(carried).emeraldCount(),
                "savingsEmeralds", EmeraldAccountService.countEmeralds(stored).emeraldCount(),
                "carriedCarrots", ResidentFoodState.carrots(carried), "mealPending", food.pending(),
                "profession", resident.getVillagerData().getProfession().toString(),
                "healthRatio", resident.getHealth() / resident.getMaxHealth(),
                "marketPrices", "unknown", "futureIncomeForecast", "unknown");
        var walletBefore = image(carried); var savingsBefore = image(stored);
        var decision = EmeraldDecisionService.request(world, observation, options, INSTRUCTIONS);
        if (decision == null) return false;
        var future = decision.answer();
        pending = new Pending(decision.id(), wallet, savings, resident, world.getTime(), decision.started(),
                walletBefore, savingsBefore, options, future);
        lastError = "none";
        actors.put(wallet.ownerId(), Map.of("status", "requested", "observation", observation));
        future.whenComplete((answer, failure) -> completions.add(new Completion(decision.id(), answer, failure)));
        return true;
    }
    private void drain(ServerWorld world, EmeraldEconomyState state) {
        Completion completion;
        while ((completion = completions.poll()) != null) {
            var request = pending;
            if (request == null || !request.request().equals(completion.request())) continue;
            pending = null;
            if (completion.failure() != null) {
                String code = safeReason(completion.failure()); lastError = code; rejected++;
                actors.put(request.wallet().ownerId(), Map.of("status", "waiting", "reason", code)); continue;
            }
            var answer = completion.answer();
            try {
                if (closed || state == null || !state.enabled(request.wallet().cityId())
                        || world.getEntity(request.resident().getUuid()) != request.resident()
                        || world.getTime() < request.tick() || world.getTime() - request.tick() > 40
                        || System.nanoTime() - request.started() > TimeUnit.SECONDS.toNanos(2))
                    throw new IllegalStateException("economy-choice-expired");
                var carried = EmeraldAccountService.paymentInventory(world, request.wallet());
                var stored = EmeraldAccountService.paymentInventory(world, request.savings());
                if (!same(carried, request.walletBefore()) || !same(stored, request.savingsBefore())
                        || !eligible(world, request.savings())) throw new IllegalStateException("economy-observation-changed");
                String choice = answer.choice();
                if (!request.choices().containsKey(choice)) throw new IllegalArgumentException("economy-unoffered-choice");
                Map<String, Object> result;
                if (choice.equals("WAIT")) { waits++; result = Map.of("status", "wait", "moved", 0); }
                else {
                    boolean deposit = choice.startsWith("DEPOSIT_"); int amount = Integer.parseInt(choice.substring(choice.indexOf('_') + 1));
                    result = EmeraldPaymentService.transfer(world, request.wallet().ownerId(),
                            deposit ? request.wallet().accountId() : request.savings().accountId(),
                            deposit ? request.savings().accountId() : request.wallet().accountId(), amount, request.request(), request.tick());
                    applied++;
                }
                var details = new LinkedHashMap<String, Object>(); details.put("status", "accepted"); details.put("choice", choice);
                details.put("provider", "jev"); details.put("model", answer.model()); details.put("confidence", answer.confidence());
                details.put("probabilities", answer.probabilities()); details.put("result", result); actors.put(request.wallet().ownerId(), details);
            } catch (RuntimeException invalid) {
                rejected++; lastError = safeReason(invalid);
                actors.put(request.wallet().ownerId(), Map.of("status", "waiting", "reason", lastError, "choice", answer.choice()));
            }
        }
    }
    static Map<String, String> savingsChoices(int deposit, int withdraw) {
        var choices = new LinkedHashMap<String, String>(); choices.put("WAIT", "Keep both stores unchanged.");
        for (int n = 1; n <= deposit; n++) choices.put("DEPOSIT_" + n, "Deposit " + n + " Emeralds.");
        for (int n = 1; n <= withdraw; n++) choices.put("WITHDRAW_" + n, "Withdraw " + n + " Emeralds.");
        return Collections.unmodifiableMap(choices);
    }
    private static int maximum(Inventory from, Inventory to) {
        var source = copy(from); var target = copy(to); int moved = 0;
        while (moved < 64 && EmeraldInventoryTransfer.transfer(source, target, 1).transferred()) moved++;
        return moved;
    }
    private static SimpleInventory copy(Inventory inventory) {
        var result = new SimpleInventory(inventory.size());
        for (int n = 0; n < inventory.size(); n++) result.setStack(n, inventory.getStack(n).copy()); return result;
    }
    private static List<ItemStack> image(Inventory inventory) {
        var result = new ArrayList<ItemStack>();
        for (int n = 0; n < inventory.size(); n++) result.add(inventory.getStack(n).copy()); return List.copyOf(result);
    }
    private static boolean same(Inventory inventory, List<ItemStack> before) {
        if (inventory.size() != before.size()) return false;
        for (int n = 0; n < inventory.size(); n++) if (!ItemStack.areEqual(inventory.getStack(n), before.get(n))) return false;
        return true;
    }
    private Map<String, Object> status(ServerWorld world) {
        var state = EmeraldEconomyState.lookup(world);
        var result = new LinkedHashMap<>(EmeraldDecisionService.inspect(world)); result.put("schema", QUESTION_VERSION);
        result.put("enabled", state != null && state.anyEnabled()); result.put("domainError", lastError);
        result.put("appliedThisBoot", applied); result.put("waitThisBoot", waits);
        result.put("rejectedThisBoot", rejected); result.put("savingsPending", pending != null);
        result.put("actors", actors); return result;
    }
    private static String safeReason(Throwable error) {
        while (error instanceof CompletionException && error.getCause() != null) error = error.getCause();
        if (error instanceof JevFailure failure) return failure.category();
        return error.getMessage() != null && error.getMessage().matches("economy-[a-z:-]+") ? error.getMessage() : "economy-unavailable";
    }
    public static void stopping(MinecraftServer server) {
        var service = SERVICES.remove(server); if (service == null) return;
        service.closed = true;
        if (service.pending != null) service.pending.future().cancel(true);
        service.drain(server.getOverworld(), EmeraldEconomyState.lookup(server.getOverworld()));
    }
}
