package dev.zyzy.jev.city.economy;

import dev.zyzy.jev.network.ApiRunLedger;
import dev.zyzy.jev.network.JevChoiceAnswer;
import dev.zyzy.jev.network.JevBusinessDecision;
import dev.zyzy.jev.network.JevFailure;
import dev.zyzy.jev.network.JevHttpClient;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.WorldSavePath;

/** One current-map paid provider budget and in-flight choice shared by the economic domain services. */
public final class EmeraldDecisionService {
    private static final Map<MinecraftServer, EmeraldDecisionService> SERVICES = new IdentityHashMap<>();
    private static final long DEADLINE_NANOS = TimeUnit.SECONDS.toNanos(2);
    private interface Handle {
        UUID id(); long started(); CompletableFuture<?> answer();
    }
    public record Request(UUID id, long started, CompletableFuture<JevChoiceAnswer> answer) implements Handle { }
    public record BusinessRequest(UUID id, long started, CompletableFuture<JevBusinessDecision> answer) implements Handle { }
    public record MaterialRequest(UUID id,long started,CompletableFuture<JevBusinessDecision> answer) implements Handle { }
    public record PriceRequest(UUID id, long started, CompletableFuture<JevBusinessDecision> answer) implements Handle { }
    public record LotRequest(UUID id, long started, CompletableFuture<JevBusinessDecision> answer) implements Handle { }
    private enum Permission { NONE, PRICE, LOT, MATERIAL }
    private record Work(Handle request, long tick, int ordinal, Map<String, Object> state,
                        Map<String, String> criteria, Map<String,Map<String,String>> quantities, String instructions,
                        CompletableFuture<ApiRunLedger.Snapshot> reserved,java.util.function.BooleanSupplier current) { }
    private record Completion(UUID id, int ordinal, JevChoiceAnswer answer, JevBusinessDecision business, Throwable failure) { }
    private final ApiRunLedger ledger;
    private final CompletableFuture<ApiRunLedger.Snapshot> ready;
    private final JevHttpClient http;
    private final ConcurrentLinkedQueue<Completion> completions = new ConcurrentLinkedQueue<>();
    private Work active;
    private CompletableFuture<?> transport;
    private boolean closed, disabled;
    private long nextSend, sent;
    private String lastError = "none";
    private JevFailure lastProtocol;

    private EmeraldDecisionService(MinecraftServer server) {
        String key = System.getenv("TYPESAFE_API_KEY");
        http = key == null || key.isBlank() ? null : new JevHttpClient(key);
        int budget = 0;
        String configured = System.getenv("JEV_ECONOMY_REQUEST_BUDGET");
        if (configured != null && !configured.isBlank()) {
            configured=configured.trim();
            try { budget = configured.equalsIgnoreCase("unlimited")?0:Integer.parseInt(configured); } catch (NumberFormatException invalid) { budget = 1; }
            if (budget < 0 || budget > 512) budget = 1;
        }
        ledger = new ApiRunLedger(server.getSavePath(WorldSavePath.ROOT).resolve("data/jev_api_runs/jev-economy.log"),
                budget, "typesafe-economy", true);
        ready = ledger.ready().thenCompose(saved -> ledger.intent(true));
    }

    private static void thread(ServerWorld world) {
        if (!world.getServer().isOnThread() || world != world.getServer().getOverworld())
            throw new IllegalStateException("economy-overworld-server-thread-required");
    }
    private static EmeraldDecisionService get(MinecraftServer server) {
        return SERVICES.computeIfAbsent(server, EmeraldDecisionService::new);
    }

    /** Null means no request was accepted. Values in state must already be immutable JSON data. */
    public static Request request(ServerWorld world, Map<String, Object> state,
                                  Map<String, String> criteria, String instructions) {
        thread(world);
        return (Request)get(world.getServer()).offer(world, state, criteria, null, instructions, Permission.NONE);
    }
    /** Recheck this exact live offer just before dispatch; sent receipts still drain after cancellation. */
    static Request request(ServerWorld world,Map<String,Object> state,Map<String,String> criteria,String instructions,java.util.function.BooleanSupplier current){
        thread(world);return (Request)get(world.getServer()).offer(world,state,criteria,null,instructions,Permission.NONE,java.util.Objects.requireNonNull(current));
    }
    /** Business action and all conditional transfer arguments share one reservation and immutable snapshot. */
    public static BusinessRequest requestBusiness(ServerWorld world, Map<String, Object> state,
                                                  Map<String,String> actions, Map<String,Map<String,String>> quantities,
                                                  String instructions) {
        thread(world);
        return (BusinessRequest)get(world.getServer()).offer(world, state, actions, quantities, instructions, Permission.NONE);
    }
    public static MaterialRequest requestMaterials(ServerWorld world,Map<String,Object> state,Map<String,String> actions,Map<String,Map<String,String>> quantities,String instructions){
        thread(world);return (MaterialRequest)get(world.getServer()).offer(world,state,actions,quantities,instructions,Permission.MATERIAL);
    }
    /** Dedicated complete integer-price question; ordinary transfer amounts retain their 64-item bound. */
    public static PriceRequest requestPrice(ServerWorld world, Map<String,Object> state,
                                             Map<String,String> prices,String instructions) {
        thread(world);
        return (PriceRequest)get(world.getServer()).offer(world,state,prices,null,instructions,Permission.PRICE);
    }
    /** Dedicated permission and conditional buyer/batch; the same slot, deadlines and usage as PRICE. */
    public static LotRequest requestLot(ServerWorld world,Map<String,Object> state,
                                        Map<String,String> lots,String instructions) {
        thread(world);
        return (LotRequest)get(world.getServer()).offer(world,state,lots,null,instructions,Permission.LOT);
    }
    /** Cheap server-thread gate before a domain builds its inventory candidates. It reserves nothing. */
    public static boolean available(ServerWorld world) {
        thread(world); return world.getServer().getTickManager().shouldTick() && get(world.getServer()).available();
    }
    /** Remaining current-map reservations; no new budget or reservation is created. */
    public static int remaining(ServerWorld world) {
        thread(world); var saved=get(world.getServer()).ledger.snapshot();
        return saved==null ? 0 : saved.remaining();
    }
    private Handle offer(ServerWorld world, Map<String, Object> state,
                          Map<String, String> criteria, Map<String,Map<String,String>> quantities, String instructions, Permission permission) {
        return offer(world,state,criteria,quantities,instructions,permission,null);
    }
    private Handle offer(ServerWorld world,Map<String,Object> state,Map<String,String> criteria,Map<String,Map<String,String>> quantities,
                         String instructions,Permission permission,java.util.function.BooleanSupplier current){
        if (!world.getServer().getTickManager().shouldTick() || !available()) return null;
        if (state == null || criteria == null || criteria.isEmpty() || criteria.size() > 255
                || instructions == null || instructions.isBlank()) throw new IllegalArgumentException("economy-invalid-choice");
        Map<String, String> choices = Map.copyOf(criteria);
        for (var choice : choices.entrySet()) if (choice.getKey().isBlank() || choice.getValue().isBlank())
            throw new IllegalArgumentException("economy-invalid-choice");
        var observation = Collections.unmodifiableMap(new LinkedHashMap<>(state));
        Map<String,Map<String,String>> arguments=null;
        if(quantities!=null){var copy=new LinkedHashMap<String,Map<String,String>>();
            quantities.forEach((operation,values)->copy.put(operation,Map.copyOf(values)));arguments=Collections.unmodifiableMap(copy);}
        Handle request = permission==Permission.MATERIAL ? new MaterialRequest(UUID.randomUUID(),System.nanoTime(),new CompletableFuture<>())
                : permission==Permission.LOT ? new LotRequest(UUID.randomUUID(),System.nanoTime(),new CompletableFuture<>())
                : permission==Permission.PRICE ? new PriceRequest(UUID.randomUUID(), System.nanoTime(), new CompletableFuture<>()) : quantities!=null ? new BusinessRequest(UUID.randomUUID(), System.nanoTime(), new CompletableFuture<>())
                : new Request(UUID.randomUUID(), System.nanoTime(), new CompletableFuture<>());
        int ordinal = ledger.snapshot().total() + 1;
        active = new Work(request, world.getTime(), ordinal, observation, choices, arguments, instructions, ledger.reserve(ordinal),current);
        lastError = "none"; lastProtocol = null; return request;
    }
    private boolean available() {
        if (closed || active != null || disabled) return false;
        if (!ready.isDone()) { lastError = "economy-budget-loading"; return false; }
        if (ready.isCompletedExceptionally() || !ledger.error().equals("none")) {
            lastError = "economy-budget-locked"; return false;
        }
        var saved = ledger.snapshot();
        if (!saved.disabledReason().equals("none")) { lastError = saved.disabledReason(); return false; }
        if (http == null) { lastError = "missing-key"; return false; }
        if (saved.exhausted()) { lastError = "budget-exhausted"; return false; }
        return System.nanoTime() >= nextSend;
    }

    public static void tick(MinecraftServer server) {
        var service = SERVICES.get(server);
        if (service != null) service.progress(server.getOverworld());
    }
    private void progress(ServerWorld world) {
        drain(world);
        var work = active;
        if (closed || work == null) return;
        if(work.current()!=null&&transport==null){
            boolean current;try{current=work.current().getAsBoolean();}catch(RuntimeException invalid){current=false;}
            if(!current)work.request().answer().cancel(false);
        }
        if (work.request().answer().isCancelled() || expired(world, work)) {
            String reason = work.request().answer().isCancelled() ? "CANCELLED" : "TIMEOUT";
            // Keep the one reservation slot until its async writer has acknowledged the ordinal.
            // Completing the caller now is nonblocking and never dispatches a stale observation.
            if (!work.reserved().isDone()) {
                work.request().answer().completeExceptionally(new JevFailure(reason, 0, reason.equals("TIMEOUT")));
                return;
            }
            if(work.current()!=null&&transport!=null){
                // This domain withdraws permission, not the already-sent provider's real usage receipt.
                work.request().answer().completeExceptionally(new JevFailure(reason,0,reason.equals("TIMEOUT")));return;
            }
            cancel(work, reason); return;
        }
        if (transport != null || !work.reserved().isDone()) return;
        try { work.reserved().getNow(null); }
        catch (CompletionException failed) { finish(work, null, null, new JevFailure("CONFIG", 0, false)); return; }
        // Frozen worlds still drain real usage and expire requests above, but never start new HTTP.
        if (!world.getServer().getTickManager().shouldTick()) return;
        if(work.request() instanceof MaterialRequest){var call=http.evaluateMaterialChoice(work.state(),work.criteria(),work.quantities(),work.instructions());transport=call;
            call.whenComplete((answer,failure)->completions.add(new Completion(work.request().id(),work.ordinal(),null,answer,failure)));
        } else if (work.request() instanceof LotRequest) {
            var call = http.evaluateLotChoice(work.state(),work.criteria(),work.instructions());
            transport = call;
            call.whenComplete((answer,failure)->completions.add(new Completion(
                    work.request().id(),work.ordinal(),null,answer,failure)));
        } else if (work.request() instanceof PriceRequest) {
            var call = http.evaluatePriceChoice(work.state(), work.criteria(), work.instructions());
            transport = call;
            call.whenComplete((answer, failure) -> completions.add(new Completion(
                    work.request().id(), work.ordinal(), null, answer, failure)));
        } else if (work.request() instanceof BusinessRequest) {
            var call = http.evaluateBusinessChoice(work.state(), work.criteria(), work.quantities(), work.instructions());
            transport = call;
            call.whenComplete((answer, failure) -> completions.add(new Completion(
                    work.request().id(), work.ordinal(), null, answer, failure)));
        } else {
            var call = http.evaluateChoice(work.state(), work.criteria(), work.instructions());
            transport = call;
            call.whenComplete((answer, failure) -> completions.add(new Completion(
                    work.request().id(), work.ordinal(), answer, null, failure)));
        }
        sent++; nextSend = System.nanoTime() + TimeUnit.SECONDS.toNanos(1);
    }
    private static boolean expired(ServerWorld world, Work work) {
        return world.getTime() < work.tick() || world.getTime() - work.tick() > 40
                || System.nanoTime() - work.request().started() > DEADLINE_NANOS;
    }
    private void drain(ServerWorld world) {
        Completion completion;
        while ((completion = completions.poll()) != null) {
            if (completion.answer() != null) ledger.usage(completion.ordinal(),
                    completion.answer().inputTokens(), completion.answer().outputTokens());
            else if (completion.business() != null) ledger.usage(completion.ordinal(),
                    completion.business().inputTokens(), completion.business().outputTokens());
            else if (unwrap(completion.failure()) instanceof JevFailure failure && failure.usageKnown())
                ledger.usage(completion.ordinal(), failure.inputTokens(), failure.outputTokens());
            var work = active;
            if (work == null || !work.request().id().equals(completion.id())) continue;
            String reason = safeReason(completion.failure());
            if (reason.equals("AUTH") || reason.equals("CONFIG")) {
                disabled = true;
                ledger.disable(reason.equals("AUTH") ? "AUTHENTICATION" : "CONFIGURATION");
            }
            Throwable failure = completion.failure();
            if (closed) failure = new JevFailure("CANCELLED", 0, false);
            else if (expired(world, work)) failure = new JevFailure("TIMEOUT", 0, true);
            finish(work, completion.answer(), completion.business(), failure);
        }
    }
    private void cancel(Work work, String reason) {
        if (transport != null) transport.cancel(true);
        finish(work, null, null, new JevFailure(reason, 0, reason.equals("TIMEOUT")));
    }
    private void finish(Work work, JevChoiceAnswer answer, JevBusinessDecision business, Throwable failure) {
        if (active != work) return;
        active = null; transport = null;
        lastError = failure == null ? "none" : safeReason(failure);
        lastProtocol = unwrap(failure) instanceof JevFailure remote ? remote : null;
        if(failure==null&&work.request() instanceof MaterialRequest request)request.answer().complete(business);
        else if (failure == null && work.request() instanceof LotRequest request) request.answer().complete(business);
        else if (failure == null && work.request() instanceof PriceRequest request) request.answer().complete(business);
        else if (failure == null && work.request() instanceof BusinessRequest request) request.answer().complete(business);
        else if (failure == null && work.request() instanceof Request request) request.answer().complete(answer);
        else work.request().answer().completeExceptionally(failure);
    }
    private static String safeReason(Throwable error) {
        error = unwrap(error);
        if (error instanceof JevFailure failure) return failure.category();
        return error == null ? "none" : "economy-unavailable";
    }
    private static Throwable unwrap(Throwable error) {
        while (error instanceof CompletionException && error.getCause() != null) error = error.getCause();
        return error;
    }

    public static Map<String, Object> inspect(ServerWorld world) {
        thread(world); var service = get(world.getServer()); var saved = service.ledger.snapshot();
        var result = new LinkedHashMap<String, Object>(); result.put("provider", "jev");
        result.put("keyPresent", service.http != null); result.put("ledger", service.ledger.status());
        result.put("error", service.lastError); result.put("runId", saved == null ? null : saved.runId());
        if (service.lastProtocol != null) {
            result.put("diagnostic", service.lastProtocol.diagnostic());
            result.put("probabilityTotal", service.lastProtocol.probabilityTotal());
            result.put("probabilityCount", service.lastProtocol.probabilityCount());
        }
        result.put("budget", saved == null ? null : saved.budget()); result.put("spent", saved == null ? null : saved.total());
        result.put("unlimited", saved == null ? null : saved.budget()==0);
        result.put("inputTokens", saved == null ? null : saved.inputTokens()); result.put("outputTokens", saved == null ? null : saved.outputTokens());
        result.put("usageKnown", saved == null ? null : saved.usageKnown()); result.put("sentThisBoot", service.sent);
        result.put("pending", service.active != null); return result;
    }
    public static void stopping(MinecraftServer server) {
        var service = SERVICES.remove(server); if (service == null) return;
        service.closed = true;
        if (service.http != null) service.http.close();
        service.drain(server.getOverworld());
        if (service.active != null) service.cancel(service.active, "CANCELLED");
        service.ledger.close();
    }
}
