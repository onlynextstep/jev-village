package dev.zyzy.jev.network;

import dev.zyzy.jev.JevMinecraft;
import dev.zyzy.jev.brain.PillagerController;
import dev.zyzy.jev.brain.VillagerController;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.WorldSavePath;
import net.fabricmc.loader.api.FabricLoader;
import java.net.URI;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Per-server owner: only immutable completions cross into the server thread. */
public final class JevServerService implements AutoCloseable {
    private static final Map<MinecraftServer, JevServerService> SERVICES = new IdentityHashMap<>();
    private JevScheduler scheduler = new JevScheduler("loading", gameBudget());
    private final ApiRunLedger ledger;
    private final Map<Long, Reservation> reservations = new LinkedHashMap<>();
    private CompletableFuture<ApiRunLedger.Snapshot> intentWrite;
    private final List<CompletableFuture<ApiRunLedger.Snapshot>> accountingWrites = new ArrayList<>();
    private boolean ledgerLoaded, ledgerLocked;
    private long intentVersion, sentThisBoot, nextHttpNanos;
    private final Map<UUID, PillagerController> controllers = new LinkedHashMap<>();
    private final Map<UUID, VillagerController> villagers = new LinkedHashMap<>();
    private final Map<Long, Pending> pending = new HashMap<>();
    private final ConcurrentLinkedQueue<Completion> completions = new ConcurrentLinkedQueue<>();
    private final AtomicBoolean closed = new AtomicBoolean();
    private final JevHttpClient http;
    private final boolean localFixture;
    private long tick, applied, rejected, fallbacks;
    private boolean requestedMode;
    // All mod-owned villager choices require the persisted user intent, independent
    // of whether transport can currently send. Loading and failed writes wait closed.
    private boolean remoteRequired = true;
    private boolean tacticsEnabled = true;
    private String lastError = "none";

    private static int gameBudget() {
        try {
            return JevRequestBudget.parse(System.getenv("JEV_TEST_REQUEST_BUDGET"));
        } catch (IllegalArgumentException invalid) {
            JevMinecraft.LOGGER.warn("Invalid Jev request budget; retaining the finite one-request fallback.");
            return 1;
        }
    }

    private JevServerService(MinecraftServer server) {
        localFixture = FabricLoader.getInstance().isDevelopmentEnvironment()
                && "1".equals(System.getenv("JEV_LOCAL_FIXTURE"));
        if (localFixture) {
            http = new JevHttpClient(URI.create("http://127.0.0.1:18765/v1/systemone"),
                    "local-fixture-only", JevHttpClient.MODEL, Duration.ofSeconds(2));
        } else {
            String key = System.getenv("TYPESAFE_API_KEY");
            http = key == null || key.isBlank() ? null : new JevHttpClient(key);
        }
        ledger = ApiRunLedger.localByDefault(server.getSavePath(WorldSavePath.ROOT).resolve("data/jev_api_runs")
                .resolve(localFixture ? "jev-fixture.log" : "jev-typesafe.log"), gameBudget(),
                localFixture ? "local-fixture" : "typesafe");
    }
    public static JevServerService get(MinecraftServer server) {
        return SERVICES.computeIfAbsent(Objects.requireNonNull(server), JevServerService::new);
    }
    public static void shutdown(MinecraftServer server) {
        JevServerService service = SERVICES.get(server);
        if (service != null) service.close();
    }
    public static void release(MinecraftServer server) { SERVICES.remove(server); }
    public void register(PillagerController controller) {
        if (closed.get()) return;
        controllers.put(controller.id(), controller);
        scheduler.register(controller.id());
    }
    public void register(VillagerController controller) {
        if (closed.get()) return;
        villagers.put(controller.id(), controller);
        scheduler.register(controller.id());
    }
    public void unregister(UUID id) {
        cancel(id);
        scheduler.unregister(id);
        PillagerController controller = controllers.remove(id);
        if (controller != null) controller.invalidateRemote("unloaded-or-stopped");
    }
    public void unregisterVillager(UUID id) {
        cancel(id);
        scheduler.unregister(id);
        VillagerController controller = villagers.remove(id);
        if (controller != null) controller.invalidateRemote("unloaded-or-stopped");
    }
    public void suspendVillager(UUID id) {
        cancel(id);
        scheduler.unregister(id);
        // Keep the controller visible to mode changes and lifecycle invalidation while
        // its accepted intent finishes locally; only its remote scheduling is suspended.
    }
    public void finishVillager(UUID id) {
        suspendVillager(id);
        villagers.remove(id);
    }
    public void cancel(UUID id) {
        for (Reservation r : new ArrayList<>(reservations.values())) {
            if (r.selected.entityId().equals(id)) {
                scheduler.cancelUnsent(r.selected);
                reservations.remove(r.selected.requestId());
                // The worker may already have forced the authorization; never refund it.
            }
        }
        for (Pending p : new ArrayList<>(pending.values())) {
            if (p.dispatch.entityId().equals(id)) {
                scheduler.cancel(p.dispatch);
                // Keep a sent role question in the existing pending set until its real receipt is consumed.
                if(p.ticket instanceof VillagerController.RemoteTicket t&&t.observation() instanceof dev.zyzy.jev.ai.VillagerSuccessionObservation)continue;
                p.future.cancel(true);
                pending.remove(p.dispatch.requestId());
            }
        }
    }
    public boolean tacticsEnabled() { return tacticsEnabled; }
    public boolean remoteMode() { return requestedMode; }
    public boolean remoteRequired() { return remoteRequired; }
    public boolean foodRemoteRequired() { return remoteRequired(); }

    /** An existing authorized choice may finish even when all new reservations are spent. */
    public boolean canContinueVillagerChoice() {
        return requestedMode && http != null && ledgerLoaded && !ledgerLocked && intentWrite == null && !closed.get();
    }

    public boolean canQueueVillagerChoice() {
        return canContinueVillagerChoice() && scheduler.acceptsReservations();
    }

    public String setTacticsEnabled(boolean enabled) {
        tacticsEnabled = enabled;
        for (var c : new ArrayList<>(controllers.values())) {
            cancel(c.id());
            c.resetTactics();
        }
        return status();
    }
    public String mode(boolean remote) {
        if (closed.get()) return status();
        intentVersion++;
        // Stop old sends immediately. Neither target mode executes until its durable ACK.
        remoteRequired = true;
        mode(false, true);
        intentWrite = ledger.intent(remote);
        lastError = "intent-saving";
        return status();
    }
    private String mode(boolean remote, boolean revokeVillagerIntents) {
        if (remote && http == null) {
            lastError = "missing-key";
            return status();
        }
        requestedMode = remote;
        if (!remote) {
            for (var c : controllers.values()) c.invalidateRemote("mode-rule");
            // Automatic transport shutdown cannot revoke a previously approved
            // bounded villager action. Explicit mode/lifecycle changes still do.
            if (revokeVillagerIntents)
                for (var c : new ArrayList<>(villagers.values())) c.invalidateRemote("mode-changed-or-unavailable");
            for (UUID id : new ArrayList<>(controllers.keySet())) cancel(id);
            for (UUID id : new ArrayList<>(villagers.keySet())) cancel(id);
        }
        scheduler.setEnabled(remote);
        return status();
    }
    private void updateLedger() {
        if (ledgerLocked) return;
        try {
            String error = ledger.error();
            if (error != null && !error.equals("none")) throw new IllegalStateException("ledger-error");
            for (var write : new ArrayList<>(accountingWrites)) {
                if (!write.isDone()) continue;
                write.getNow(null);
                accountingWrites.remove(write);
            }
            if (!ledgerLoaded && ledger.ready().isDone()) {
                var saved = ledger.ready().getNow(null);
                scheduler = new JevScheduler(saved.runId().toString(), saved.budget(), saved.total(),
                        saved.inputTokens(), saved.outputTokens(), noDisable(saved)
                        ? null : JevScheduler.Failure.valueOf(saved.disabledReason()));
                controllers.keySet().forEach(scheduler::register);
                villagers.keySet().forEach(scheduler::register);
                ledgerLoaded = true;
                if (intentVersion == 0) restoreIntent(saved);
            }
            if (ledgerLoaded && intentWrite != null && intentWrite.isDone()) {
                var saved = intentWrite.getNow(null);
                intentWrite = null;
                restoreIntent(saved);
            }
        } catch (RuntimeException failure) {
            ledgerLocked = true;
            remoteRequired = true;
            mode(false, true);
            lastError = "api-ledger-locked";
        }
    }
    private void restoreIntent(ApiRunLedger.Snapshot saved) {
        remoteRequired = !saved.intentKnown() || saved.remoteRequired();
        if (!saved.intentKnown()) { lastError = "intent-uninitialized"; return; }
        boolean enabled = saved.remoteRequired() && noDisable(saved) && !saved.exhausted();
        mode(enabled, false);
        if (!saved.remoteRequired()) lastError = "none";
        else if (!noDisable(saved)) lastError = saved.disabledReason();
        else if (saved.exhausted()) lastError = "budget-exhausted";
        else if (http == null) lastError = "missing-key";
        else lastError = "none";
    }
    private static boolean noDisable(ApiRunLedger.Snapshot saved) {
        return saved.disabledReason() == null || saved.disabledReason().equals("none");
    }
    public void tick() {
        if (closed.get()) return;
        tick++;
        updateLedger();
        if (!ledgerLoaded || ledgerLocked || intentWrite != null) return;
        long now = System.nanoTime();
        Completion completion;
        while ((completion = completions.poll()) != null) consume(completion, now);
        for (var c : new ArrayList<>(controllers.values())) {
            if (!c.eligible()) unregister(c.id());
        }
        for (var c : new ArrayList<>(villagers.values())) {
            if (!c.eligible()) unregisterVillager(c.id());
        }
        var snapshot = scheduler.snapshot();
        if (snapshot.disabledReason() != null || (snapshot.exhausted() && pending.isEmpty() && reservations.isEmpty())) {
            if (requestedMode) {
                // The last paid response may have just been accepted at END_SERVER_TICK.
                // Keep its bounded local lifetime so the next entity tick can execute it.
                if (snapshot.disabledReason() == null) {
                    requestedMode = false;
                    scheduler.setEnabled(false);
                } else mode(false, false);
                lastError = snapshot.disabledReason() == null ? "budget-exhausted" : snapshot.disabledReason().name();
                JevMinecraft.LOGGER.info("Jev stopped: {}", status());
            }
            return;
        }
        if (!requestedMode || http == null) return;
        drainReservations(now);
        scheduler.poll(now, tick).ifPresent(selected -> {
            var villager=villagers.get(selected.entityId());
            var scope=villager==null?null:villager.requestScope();
            reservations.put(selected.requestId(), new Reservation(selected, intentVersion,
                    ledger.reserve((int) selected.requestId()),scope));
        });
    }
    private void drainReservations(long now) {
        for (Reservation reservation : new ArrayList<>(reservations.values())) {
            if (!reservation.ack.isDone() || now < nextHttpNanos) continue;
            var selected = reservation.selected;
            reservations.remove(selected.requestId());
            try { reservation.ack.getNow(null); }
            catch (RuntimeException failure) {
                scheduler.cancelUnsent(selected);
                ledgerLocked = true; remoteRequired = true;
                mode(false, true); lastError = "api-ledger-locked"; return;
            }
            if (reservation.intentVersion != intentVersion || !requestedMode || closed.get()) {
                scheduler.cancelUnsent(selected); continue;
            }
            var activated = scheduler.activateReserved(selected, now, tick);
            if (activated.isEmpty()) { scheduler.cancelUnsent(selected); continue; }
            var dispatch = activated.get();
            PillagerController controller = controllers.get(dispatch.entityId());
            VillagerController villager = villagers.get(dispatch.entityId());
            if(!reservationScopeCurrent(reservation.villagerScope,villager==null?null:villager.requestScope())) {
                scheduler.cancelUnsent(dispatch);lastError="candidate-scope-changed-after-reservation";continue;
            }
            if ((controller == null || !controller.eligible()) && (villager == null || !villager.eligible())) {
                scheduler.cancelUnsent(dispatch); continue;
            }
            Object ticket;
            try { ticket = controller != null ? controller.beginRemote(now) : villager.beginRemote(now); }
            catch (RuntimeException changed) {
                scheduler.cancelUnsent(dispatch);
                lastError = "candidate-changed-after-reservation";
                if(villager!=null) villager.fallback(lastError);
                continue;
            }
            CompletableFuture<JevAnswer> future;
            try {
                sentThisBoot++;
                long worldCaptureTick = ticket instanceof PillagerController.RemoteTicket pillagerTicket
                        ? pillagerTicket.observation().tick()
                        : ((VillagerController.RemoteTicket) ticket).observation().tick();
                JevMinecraft.LOGGER.info("Jev authorization durable run={} request={} worldCaptureTick={} serviceTick={}",
                        scheduler.snapshot().runId(), dispatch.requestId(), worldCaptureTick, tick);
                nextHttpNanos = System.nanoTime() + JevScheduler.SECOND;
                future = ticket instanceof PillagerController.RemoteTicket pillagerTicket
                        ? http.evaluate(pillagerTicket.observation())
                        : http.evaluate(((VillagerController.RemoteTicket) ticket).observation());
            }
            catch (RuntimeException failure) { future = CompletableFuture.failedFuture(failure); }
            pending.put(dispatch.requestId(), new Pending(dispatch, ticket, future));
            // Callback does not capture or read a Minecraft entity or world.
            future.whenComplete((answer, failure) -> {
                if (!closed.get()) completions.add(new Completion(dispatch, answer, unwrap(failure)));
            });
        }
    }
    private void consume(Completion completion, long now) {
        var dispatch = completion.dispatch;
        Pending request = pending.remove(dispatch.requestId());
        JevAnswer answer = completion.answer;
        JevScheduler.Outcome outcome = answer != null && completion.failure == null
                ? JevScheduler.Outcome.success(answer.inputTokens(), answer.outputTokens())
                : failureOutcome(completion.failure);
        if (answer != null && completion.failure == null)
            accountingWrites.add(ledger.usage((int) dispatch.requestId(), answer.inputTokens(), answer.outputTokens()));
        else if (completion.failure instanceof JevFailure rejected && rejected.usageKnown())
            accountingWrites.add(ledger.usage((int) dispatch.requestId(), rejected.inputTokens(), rejected.outputTokens()));
        if (outcome.failure() == JevScheduler.Failure.AUTHENTICATION || outcome.failure() == JevScheduler.Failure.CONFIGURATION)
            accountingWrites.add(ledger.disable(outcome.failure().name()));
        boolean current = scheduler.complete(dispatch, outcome, now);
        PillagerController controller = controllers.get(dispatch.entityId());
        VillagerController villager = villagers.get(dispatch.entityId());
        boolean accepted = false;
        if (current && request != null && (controller != null || villager != null)) {
            if (outcome.failure() == null) {
                accepted = controller != null
                        ? controller.accept((PillagerController.RemoteTicket) request.ticket, answer, now, localFixture)
                        : villager.accept((VillagerController.RemoteTicket) request.ticket, answer, now, localFixture);
                if (accepted) applied++;
                else { rejected++; fallbacks++; }
            } else {
                lastError = outcome.failure().name();
                fallbacks++;
                if (controller != null) controller.fallback(lastError);
                else villager.fallback(lastError);
            }
        }
        JevFailure detail = completion.failure instanceof JevFailure failure ? failure : null;
        boolean usageKnown = answer != null && completion.failure == null || detail != null && detail.usageKnown();
        JevMinecraft.LOGGER.info("Jev result run={} request={} entity={} accepted={} failure={} latencyMs={} answer={} "
                        + "diagnostic={} response={} usageKnown={} inputTokens={} outputTokens={} probabilityTotal={} probabilityCount={} totals={} question={} successionNomination={} successionOnsite={}",
                scheduler.snapshot().runId(), dispatch.requestId(), dispatch.entityId(), accepted,
                outcome.failure(), (now - dispatch.startedNanos()) / 1_000_000L, answer,
                detail == null ? "none" : detail.diagnostic(), detail == null ? null : detail.responseInfo(), usageKnown,
                usageKnown ? outcome.inputTokens() : null, usageKnown ? outcome.outputTokens() : null,
                detail == null ? null : detail.probabilityTotal(), detail == null ? null : detail.probabilityCount(), scheduler.snapshot(),
                request!=null&&request.ticket instanceof VillagerController.RemoteTicket ticket
                        ?ticket.observation().getClass().getSimpleName():request==null?"unknown":"pillager",
                request!=null&&request.ticket instanceof VillagerController.RemoteTicket st&&st.observation() instanceof dev.zyzy.jev.ai.VillagerSuccessionObservation so?so.invitation().get("nominationId"):null,
                request!=null&&request.ticket instanceof VillagerController.RemoteTicket st&&st.observation() instanceof dev.zyzy.jev.ai.VillagerSuccessionObservation so?so.onsite():null);
    }
    private static Throwable unwrap(Throwable failure) {
        while ((failure instanceof CompletionException || failure instanceof ExecutionException) && failure.getCause() != null)
            failure = failure.getCause();
        return failure;
    }
    private static JevScheduler.Outcome failureOutcome(Throwable failure) {
        if (failure instanceof JevFailure f) return f.outcome();
        return JevScheduler.Outcome.failure(failure instanceof CancellationException
                ? JevScheduler.Failure.CANCELLED : JevScheduler.Failure.INVALID_RESPONSE, 0);
    }
    public String status() {
        var saved = ledger.snapshot();
        return "mode=" + (requestedMode && (scheduler.snapshot().enabled() || !pending.isEmpty()) ? "jev" : "rule")
                + " transport=" + (localFixture ? "local-fixture" : "typesafe")
                + " villagerMode=" + villagerMode()
                + " foodMode=" + villagerMode()
                + " tactics=" + tacticsEnabled
                + " credentialPresent=" + (!localFixture && http != null) + " applied=" + applied + " rejected=" + rejected + " fallbacks=" + fallbacks
                + " apiLedger=" + (ledgerLocked ? "locked" : !ledgerLoaded ? "loading" : intentWrite != null ? "intent-saving" : "ready")
                + " sentThisBoot=" + sentThisBoot + " reserving=" + reservations.size()
                + " requestLimit=" + (scheduler.snapshot().unlimited() ? "unlimited" : scheduler.snapshot().budget())
                + " usageScope=since-ledger-init historyUsage=unknown outcomesScope=boot"
                + " usageUnknown=" + (saved == null ? "unknown" : saved.total() - saved.usageKnown())
                + " registered=" + (controllers.size() + villagers.size())
                + " villagers=" + villagers.size() + " error=" + lastError + " " + scheduler.snapshot();
    }
    private String villagerMode() {
        if (closed.get() || ledgerLocked || !ledgerLoaded || intentWrite != null) return "jev-wait";
        if (!remoteRequired) return "rule";
        return requestedMode && http != null
                && (scheduler.snapshot().enabled() || !pending.isEmpty() || !reservations.isEmpty())
                ? "jev" : "jev-wait";
    }
    @Override public void close() {
        closed.set(true);
        mode(false, true);
        scheduler.close();
        controllers.clear();
        villagers.clear();
        pending.clear();
        completions.clear();
        if (http != null) http.close();
        ledger.close();
        JevMinecraft.LOGGER.info("Jev run closed: {}", status());
    }
    private record Pending(JevScheduler.Dispatch dispatch, Object ticket,
                           CompletableFuture<JevAnswer> future) {}
    private record Completion(JevScheduler.Dispatch dispatch, JevAnswer answer, Throwable failure) {}
    private record Reservation(JevScheduler.Dispatch selected, long intentVersion,
                               CompletableFuture<ApiRunLedger.Snapshot> ack,VillagerController.RequestScope villagerScope) {}
    static boolean reservationScopeCurrent(VillagerController.RequestScope expected,VillagerController.RequestScope current) {
        return Objects.equals(expected,current);
    }
}
