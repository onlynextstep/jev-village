package dev.zyzy.jev.mixin;

import dev.zyzy.jev.action.FriendlyFirePlanner;
import dev.zyzy.jev.brain.PillagerTacticalGoal;
import dev.zyzy.jev.debug.PillagerDebugAccess;
import dev.zyzy.jev.perception.PillagerPerceptionAccess;
import dev.zyzy.jev.perception.PillagerMemoryAccess;
import dev.zyzy.jev.memory.IndividualState;
import dev.zyzy.jev.memory.IndividualStateNbt;
import dev.zyzy.jev.memory.MemorySnapshot;
import net.minecraft.nbt.NbtCompound;
import java.util.UUID;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.goal.CrossbowAttackGoal;
import net.minecraft.entity.mob.PillagerEntity;
import net.minecraft.entity.mob.PatrolEntity;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.entity.raid.RaiderEntity;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PillagerEntity.class)
public abstract class PillagerEntityMixin extends RaiderEntity implements PillagerDebugAccess, PillagerPerceptionAccess, PillagerMemoryAccess {
    @Unique private PillagerTacticalGoal jev$tacticalGoal;
    @Unique private IndividualState jev$individual;

    @Unique private long jev$memoryTime() {
        return getServer() == null ? getWorld().getTime() : getServer().getOverworld().getTime();
    }
    @Unique private IndividualState jev$individual() {
        if (jev$individual == null || !jev$individual.owner().equals(getUuid()))
            jev$individual = IndividualState.defaults(getUuid());
        return jev$individual;
    }
    @Override public MemorySnapshot jev$memory(UUID target) {
        return jev$individual().snapshot(target, jev$memoryTime());
    }
    @Override public void jev$rememberAttack(UUID attacker) {
        jev$individual().attacked(attacker, jev$memoryTime());
        if (jev$tacticalGoal != null) jev$tacticalGoal.memoryChanged();
    }
    @Override public void jev$forgetIndividual() {
        jev$individual = null;
        if (jev$tacticalGoal != null) jev$tacticalGoal.memoryChanged();
    }
    @Inject(method = "writeCustomDataToNbt", at = @At("TAIL"))
    private void jev$writeIndividual(NbtCompound nbt, CallbackInfo ci) {
        IndividualStateNbt.write(nbt, jev$individual(), jev$memoryTime());
    }
    @Inject(method = "readCustomDataFromNbt", at = @At("TAIL"))
    private void jev$readIndividual(NbtCompound nbt, CallbackInfo ci) {
        jev$individual = IndividualStateNbt.read(nbt, getUuid(), jev$memoryTime());
        if (jev$tacticalGoal != null) jev$tacticalGoal.memoryChanged();
    }

    @Override public void jev$recordAttack() {
        if (jev$tacticalGoal != null) jev$tacticalGoal.recordAttack();
    }
    @Override public void jev$clearPerception() {
        if (jev$tacticalGoal != null) jev$tacticalGoal.clearPerception();
    }

    protected PillagerEntityMixin(EntityType<? extends RaiderEntity> type, World world) { super(type, world); }

    @Inject(method = "initGoals", at = @At("TAIL"))
    private void jev$installController(CallbackInfo ci) {
        var originalCombatGoals = goalSelector.getGoals().stream()
                .map(g -> g.getGoal()).filter(g -> g instanceof CrossbowAttackGoal<?>).toList();
        originalCombatGoals.forEach(goalSelector::remove);
        jev$tacticalGoal = new PillagerTacticalGoal((PillagerEntity) (Object) this);
        goalSelector.add(3, jev$tacticalGoal);
        goalSelector.add(7, jev$tacticalGoal.patrolGoal());
    }

    @Inject(method = "shootAt", at = @At("HEAD"), cancellable = true)
    private void jev$holdShotForAlly(LivingEntity target, float pullProgress, CallbackInfo ci) {
        if (FriendlyFirePlanner.isLineBlocked((PillagerEntity) (Object) this, target)) ci.cancel();
    }

    @Override public String jev$debug() {
        String registeredGoals = goalSelector.getGoals().stream()
                .sorted(java.util.Comparator.comparingInt(g -> g.getPriority()))
                .map(g -> g.getPriority() + ":" + g.getGoal().getClass().getSimpleName())
                .collect(java.util.stream.Collectors.joining(","));
        String runningGoals = goalSelector.getGoals().stream()
                .filter(g -> g.isRunning())
                .map(g -> g.getGoal().getClass().getSimpleName())
                .sorted().collect(java.util.stream.Collectors.joining(","));
        var target = getTarget();
        return (jev$tacticalGoal == null ? "controller=uninitialized" : jev$tacticalGoal.debug())
                + " target=" + (target == null ? "null" : target.getUuid())
                + " runningGoals=[" + runningGoals + "]"
                + " registeredGoals=[" + registeredGoals + "]"
                + " memoryLoad=" + jev$individual().diagnostic()
                + jev$patrolDiagnostic();
    }
    @Unique private String jev$patrolDiagnostic() {
        if (!FabricLoader.getInstance().isDevelopmentEnvironment()) return "";
        String nextSearch = "unregistered";
        for (var entry : goalSelector.getGoals()) {
            if (entry.getGoal() instanceof PatrolEntity.PatrolGoal<?>) {
                try {
                    var field = PatrolEntity.PatrolGoal.class.getDeclaredField("nextPatrolSearchTime");
                    if (field.trySetAccessible()) nextSearch = Long.toString(field.getLong(entry.getGoal()));
                    else nextSearch = "inaccessible";
                } catch (ReflectiveOperationException | SecurityException failure) {
                    nextSearch = "unavailable";
                }
                break;
            }
        }
        // Inspect state only. Goal.canStart()/shouldContinue() may mutate state and must not be called here.
        return " patrolDiagnostic={patrolling:" + isRaidCenterSet() + ",hasTarget:" + hasPatrolTarget()
                + ",leader:" + isPatrolLeader() + ",aiDisabled:" + isAiDisabled()
                + ",passenger:" + hasControllingPassenger() + ",worldTick:" + getWorld().getTime()
                + ",nextSearch:" + nextSearch + "}";
    }
    @Override public boolean jev$force(dev.zyzy.jev.ai.Action action) {
        return jev$tacticalGoal != null && jev$tacticalGoal.force(action);
    }
}
