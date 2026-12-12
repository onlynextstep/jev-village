package dev.zyzy.jev.brain;

import dev.zyzy.jev.ai.*;
import dev.zyzy.jev.action.TacticalPlanner;
import dev.zyzy.jev.network.JevAnswer;
import dev.zyzy.jev.network.JevServerService;
import dev.zyzy.jev.perception.PillagerObservationBuilder;
import dev.zyzy.jev.perception.RecentAttackSensor;
import dev.zyzy.jev.perception.PillagerMemoryAccess;
import dev.zyzy.jev.memory.MemorySnapshot;
import net.minecraft.entity.mob.PillagerEntity;
import java.util.Objects;
import java.util.UUID;

/** All methods and entity access run exclusively on the server thread. */
public final class PillagerController {
    private final PillagerEntity entity;
    private final TacticalPlanner planner;
    private final RuleBasedDecisionProvider rules = new RuleBasedDecisionProvider();
    private final DecisionGuard guard = new DecisionGuard();
    private final RecentAttackSensor recentAttack = new RecentAttackSensor();
    private Object perceptionWorld;
    private MemorySnapshot lastMemory;
    private Decision decision = new Decision(Action.IDLE, 1, "rule-based");
    private Observation observation;
    private Object remoteWorld;
    private UUID lastTarget;
    private long nextDecisionTick;
    private double latencyMillis;
    private String error = "none";
    private JevAnswer lastAnswer;
    private boolean active;
    private boolean patrolActivity;
    private long intentUntil, tacticsAfter, forcedUntil;
    private Action forced;
    private long applied;
    private long executed, lastExecutedDecision;

    public PillagerController(PillagerEntity entity, TacticalPlanner planner) {
        this.entity = entity; this.planner = planner;
    }
    public UUID id() { return entity.getUuid(); }
    public void memoryChanged() {
        guard.invalidate(); remoteWorld = null; forced = null; intentUntil = 0; nextDecisionTick = 0;
        if (active) {
            planner.cancelMovement();
            error = "memory-changed";
            JevServerService.get(entity.getServer()).cancel(id());
        }
    }
    public void recordAttack() {
        ensurePerceptionWorld();
        recentAttack.record(entity.getWorld().getTime());
        // A response requested before this event cannot restore its old tactical intention.
        guard.invalidate(); remoteWorld = null; forced = null; intentUntil = 0; nextDecisionTick = 0;
        if (active) {
            planner.cancelMovement();
            error = "recent-attack";
            JevServerService.get(entity.getServer()).cancel(id());
        }
    }
    public void clearPerception() {
        recentAttack.clear(); perceptionWorld = null;
        guard.invalidate(); remoteWorld = null; nextDecisionTick = 0;
    }
    private void ensurePerceptionWorld() {
        if (perceptionWorld != entity.getWorld()) {
            recentAttack.clear(); perceptionWorld = entity.getWorld();
        }
    }
    public boolean eligible() {
        return active && entity.isAlive() && !entity.isRemoved()
                && (patrolActivity && decision.action().tacticalMovement()
                    || entity.getTarget() != null && entity.getTarget().isAlive());
    }
    public void start(boolean patrol) {
        patrolActivity = patrol;
        active = true;
        nextDecisionTick = 0;
        tick();
        JevServerService.get(entity.getServer()).register(this);
    }
    public void tick() {
        if (!active) return;
        // A target may disappear and be reacquired without Goal.stop/start in between.
        if (eligible()) JevServerService.get(entity.getServer()).register(this);
        long now = entity.getWorld().getTime();
        UUID target = entity.getTarget() == null ? null : entity.getTarget().getUuid();
        MemorySnapshot memory = ((PillagerMemoryAccess) entity).jev$memory(target);
        if (lastMemory != null && !lastMemory.equals(memory)) memoryChanged();
        lastMemory = memory;
        if (!Objects.equals(target, lastTarget)) {
            lastTarget = target;
            forced = null;
            planner.invalidate();
            intentUntil = 0;
            invalidateRemote("target-changed");
            JevServerService.get(entity.getServer()).cancel(id());
            nextDecisionTick = 0;
        }
        if (tacticsEnabled()) planner.refresh();
        if (decision.action().tacticalMovement() && (now >= intentUntil
                || planner.status().equals("ARRIVED") || planner.status().equals("FAILED")
                || entity.getTarget() != null && entity.getHealth() <= entity.getMaxHealth() * 0.30f)) {
            finishIntent("intent-ended");
        }
        if (now < nextDecisionTick) return;
        // Local safety continues independently of pending, failed or expired HTTP.
        observation = capture();
        if (forced != null && now < forcedUntil && observation.allowedActions().contains(forced)
                && !(observation.hasTarget() && observation.health() <= observation.maxHealth() * 0.3f
                    && forced != Action.RETREAT)) {
            select(new Decision(forced, 1, "test-forced"));
        } else if (!(decision.action().tacticalMovement() && now < intentUntil)) {
            forced = null;
            select(rules.evaluate(observation));
        }
        nextDecisionTick = now + (observation.hasTarget() ? 10 : 40);
    }
    public RemoteTicket beginRemote(long nowNanos) {
        observation = capture();
        remoteWorld = entity.getWorld();
        return new RemoteTicket(observation, guard.begin(), nowNanos);
    }
    public boolean accept(RemoteTicket ticket, JevAnswer answer, long nowNanos, boolean localFixture) {
        latencyMillis = (nowNanos - ticket.startedNanos()) / 1_000_000.0;
        lastAnswer = answer;
        var target = entity.getTarget();
        if (remoteWorld != entity.getWorld() || nowNanos - ticket.startedNanos() >= 2_000_000_000L
                || !guard.accepts(ticket.token(), ticket.observation(), entity.getWorld().getTime(),
                    target == null ? null : target.getUuid(), eligible())) {
            fallback("stale");
            return false;
        }
        if (answer.confidence() < 0.5) {
            fallback("low-confidence");
            return false;
        }
        Observation fresh = capture();
        if (fresh.recentlyAttacked() != ticket.observation().recentlyAttacked()) {
            fallback("perception-changed");
            return false;
        }
        if (!fresh.memory().equals(ticket.observation().memory())) {
            fallback("memory-changed");
            return false;
        }
        if (forced != null && entity.getWorld().getTime() < forcedUntil) {
            error = "test-forced";
            return false;
        }
        if (!fresh.allowedActions().contains(answer.action())) {
            fallback("action-unavailable");
            return false;
        }
        if (RuleBasedDecisionProvider.requiresRetreat(fresh) && answer.action() != Action.RETREAT) {
            fallback("health-safety");
            return false;
        }
        if (decision.action().tacticalMovement() && entity.getWorld().getTime() < intentUntil
                && planner.status().equals("NAVIGATING") && answer.action() != decision.action()
                && !RuleBasedDecisionProvider.requiresRetreat(fresh)) {
            error = "intent-active";
            return false;
        }
        select(new Decision(answer.action(), answer.confidence(), localFixture ? "jev-test" : "jev"));
        error = "none";
        applied++;
        nextDecisionTick = entity.getWorld().getTime() + 10;
        return true;
    }
    public void fallback(String reason) {
        error = reason;
        if (active) {
            observation = capture();
            Decision local = rules.evaluate(observation);
            select(new Decision(local.action(), local.confidence(), "rule-fallback"));
        }
    }
    public void invalidateRemote(String reason) {
        guard.invalidate();
        remoteWorld = null;
        fallback(reason);
    }
    public void stop() {
        active = false;
        forced = null;
        planner.stop();
        guard.invalidate();
        remoteWorld = null;
        JevServerService.get(entity.getServer()).unregister(id());
        decision = new Decision(Action.IDLE, 1, "rule-based");
    }
    public Decision decision() { return decision; }
    public boolean tacticsEnabled() { return JevServerService.get(entity.getServer()).tacticsEnabled(); }
    private Observation capture() {
        ensurePerceptionWorld();
        java.util.EnumSet<Action> allowed = java.util.EnumSet.of(Action.IDLE);
        if (entity.getTarget() != null && entity.getTarget().isAlive()) allowed.addAll(Action.basicActions());
        if (tacticsEnabled() && entity.getWorld().getTime() >= tacticsAfter) {
            planner.refresh();
            allowed.addAll(planner.availableActions());
        }
        return PillagerObservationBuilder.capture(entity, decision.action(), allowed, planner.visibleAllyCount(),
                recentAttack.active(entity.getWorld().getTime()));
    }
    private void select(Decision next) {
        if (next.action() != decision.action()) {
            if (decision.action().tacticalMovement()) planner.cancelMovement();
            intentUntil = next.action().tacticalMovement() ? entity.getWorld().getTime() + 100 : 0;
        }
        decision = next;
    }
    private void finishIntent(String reason) {
        tacticsAfter = entity.getWorld().getTime() + 80;
        forced = null;
        planner.cancelMovement();
        decision = new Decision(Action.IDLE, 1, "rule-fallback");
        error = reason;
        nextDecisionTick = 0;
        guard.invalidate();
        JevServerService.get(entity.getServer()).cancel(id());
    }
    public void executionFailed() { finishIntent("path-failed"); fallback("path-failed"); }
    public void resetTactics() {
        finishIntent("tactics-changed");
        tacticsAfter = 0;
        planner.stop();
        invalidateRemote("tactics-changed");
    }
    public boolean force(Action action) {
        if (!active || !capture().allowedActions().contains(action)) return false;
        if (RuleBasedDecisionProvider.requiresRetreat(capture()) && action != Action.RETREAT) return false;
        forced = action; forcedUntil = entity.getWorld().getTime() + 100;
        guard.invalidate(); JevServerService.get(entity.getServer()).cancel(id());
        select(new Decision(action, 1, "test-forced"));
        nextDecisionTick = 0;
        error = "none";
        return true;
    }
    public void executed() {
        if ((decision.provider().equals("jev") || decision.provider().equals("jev-test")) && lastExecutedDecision != applied) {
            lastExecutedDecision = applied;
            executed++;
        }
    }
    public record RemoteTicket(Observation observation, long token, long startedNanos) { }
    public String debug() {
        ensurePerceptionWorld();
        var memory = ((PillagerMemoryAccess) entity).jev$memory(entity.getTarget() == null ? null : entity.getTarget().getUuid());
        return "uuid=" + id() + " action=" + decision.action()
                + " provider=" + decision.provider() + " confidence=" + decision.confidence()
                + " observationTick=" + (observation == null ? "none" : observation.tick())
                + " nextTick=" + nextDecisionTick + " latencyMs=" + String.format(java.util.Locale.ROOT, "%.2f", latencyMillis)
                + " error=" + error + " jevApplied=" + applied + " jevExecuted=" + executed
                + " model=" + (lastAnswer == null ? "none" : lastAnswer.model())
                + " modelConfidence=" + (lastAnswer == null ? "none" : lastAnswer.confidence())
                + " probabilities=" + (lastAnswer == null ? "none" : lastAnswer.probabilities())
                + " recentlyAttacked=" + recentAttack.active(entity.getWorld().getTime())
                + " recentAttackAge=" + recentAttack.age(entity.getWorld().getTime())
                + " recentAttackSource=server-damage-event"
                + " personality=" + memory.personality() + " bravery=" + memory.bravery()
                + " aggression=" + memory.aggression() + " targetRelationship=" + memory.relationship()
                + " targetReputation=" + memory.reputation() + " memoryStrength=" + memory.strength()
                + " memoryDanger=" + memory.danger() + " memoryTolerance=" + memory.tolerance()
                + " memoryWary=" + memory.wary();
    }
}
