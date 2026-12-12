package dev.zyzy.jev.city.durability;

import java.util.Arrays;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.ItemStack;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.Vec3i;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.Box;
import net.minecraft.world.GameRules;

/** Single-purpose, synchronous native legs. Durable authority comes from the
 * actual immutable index supplied by the map owner, never a caller's boolean.
 * No scope can mutate borrowed source stacks or authorize another child.
 */
public final class FoodScatterChildPickupMutation {
    private FoodScatterChildPickupMutation() { }
    public enum Phase { TARGET_INSERT, SOURCE_REMOVE }
    /** Fixed native protected Mob fields, exposed only by the villager guard. */
    public interface NativeEligibility {
        boolean jev$foodPickupNotDead();
        Vec3i jev$foodPickupRange();
    }
    private record Capability(VillagerEntity actor, ItemEntity source, Inventory inventory,
            ItemStack actualCargo, FoodInventoryGuard.Lease lease, Phase phase, boolean readOnly,
            FoodScatterChildPickupPlan plan, Supplier<FoodTransactionJournalIndex> index,
            String expectedHead, long thread) { }
    private static final ThreadLocal<Capability> ACTIVE = new ThreadLocal<>();

    /** Read-only original canGather probe. A held inventory requires its exact
     * lease, but this scope grants neither writable() nor a source deletion. */
    public static boolean probe(VillagerEntity actor, ItemEntity source, FoodInventoryGuard.Lease lease) {
        return nativeOuterEligible(actor, source) && probeGather(actor, source, lease);
    }

    /** Navigation-only probe of original loaded objects. It borrows an existing
     * quarantine hold for canGather; it neither acquires a lease nor supplies a
     * mutation/save capability. Arrival still requires the original probe. */
    public static boolean readonlyApproachProbe(VillagerEntity actor, ItemEntity source, FoodInventoryGuard.Lease lease) {
        return nativeNonDistanceEligible(actor, source) && !actor.isAiDisabled()
                && approachRangeEligible(actor.getPos(), source.getPos()) && probeGather(actor, source, lease);
    }

    private static boolean probeGather(VillagerEntity actor, ItemEntity source, FoodInventoryGuard.Lease lease) {
        if (ACTIVE.get() != null
                || lease == null && !FoodInventoryGuard.operationAllowed(actor.getInventory())
                || lease != null && !lease.covers(actor.getInventory())) return false;
        var item = itemState(source);
        if (!item.writable() || !item.held() || item.applicationActive() || item.origin() == null || !item.origin().isFinal()
                || !item.matchesActual(source.getStack(), source.getRegistryManager())) return false;
        var cap = new Capability(actor, source, actor.getInventory(), source.getStack(), lease,
                Phase.TARGET_INSERT, true, null, null, null, Thread.currentThread().threadId());
        return withReadOnlyGather(cap, () -> actor.canGather(cap.actualCargo()));
    }
    private static boolean withReadOnlyGather(Capability cap, BooleanSupplier gather) {
        if (ACTIVE.get() != null || !cap.readOnly() || cap.phase() != Phase.TARGET_INSERT
                || cap.thread() != Thread.currentThread().threadId()) return false;
        ACTIVE.set(cap);
        try { return gather.getAsBoolean(); }
        finally { ACTIVE.remove(); }
    }

    /** Inserts live cargo and installs committed.targetAfter inside the same
     * exact target lease scope. Failure never rolls back assets or releases the
     * external lease. No criterion/animation, debit or source removal occurs. */
    public static FoodInventoryImage insert(VillagerEntity actor, ItemEntity source,
            FoodInventoryGuard.Lease lease, FoodScatterChildPickupPlan plan,
            Supplier<FoodTransactionJournalIndex> indexReader, String expectedCurrentHead) {
        var current = requireAuthority(indexReader == null ? null : indexReader.get(), plan,
                expectedCurrentHead, Phase.TARGET_INSERT);
        validateLive(actor, source, lease, plan, plan.targetBefore(), plan.targetBeforeImage());
        if (!nativeOuterEligible(actor, source)) throw invalid("native-eligibility");
        var cap = capability(actor, source, lease, plan, indexReader, expectedCurrentHead, Phase.TARGET_INSERT);
        if (ACTIVE.get() != null) throw invalid("nested");
        ACTIVE.set(cap);
        final FoodInventoryImage[] after = new FoodInventoryImage[1];
        try {
            FoodInventoryGuard.withPickupTargetLease(lease, actor.getInventory(), () -> {
                requireAuthority(indexReader.get(), plan, expectedCurrentHead, Phase.TARGET_INSERT);
                if (!actor.canGather(cap.actualCargo())) throw invalid("native-can-gather");
                // The cargo copy comes from the validated, original live entity.
                // Decoded WAL images are comparison facts, never inserted cargo.
                var remainder = actor.getInventory().addStack(source.getStack().copy());
                after[0] = FoodInventoryImage.capture(actor.getInventory(), actor.getRegistryManager());
                if (!remainder.isEmpty() || !same(after[0], plan.targetAfterImage()))
                    throw invalid("native-target-after");
                requireSource(actor, source, plan);
                if (!current.committed().targetAfter().imageHash().equals(after[0].digest()))
                    throw invalid("committed-target-image");
                requireAuthority(indexReader.get(), plan, expectedCurrentHead, Phase.TARGET_INSERT);
                var endpoint = ((FoodEndpointAccess)actor).jev$foodEndpointState();
                endpoint.apply(current.committed().targetAfter());
                if (!current.committed().targetAfter().equals(endpoint.receipt())
                        || !plan.targetAfterImage().matches(actor.getInventory(), actor.getRegistryManager()))
                    throw invalid("target-install-not-exact");
                requireAuthority(indexReader.get(), plan, expectedCurrentHead, Phase.TARGET_INSERT);
            });
            return after[0];
        } finally { ACTIVE.remove(); }
    }

    /** Only the original entity's DISCARDED operation is allowed, after actual
     * current-boot TARGET_SAVED and a forced SOURCE_INTENT. No stack is zeroed. */
    public static void remove(VillagerEntity actor, ItemEntity source,
            FoodInventoryGuard.Lease lease, FoodScatterChildPickupPlan plan,
            Supplier<FoodTransactionJournalIndex> indexReader, String expectedCurrentHead) {
        var current = requireAuthority(indexReader == null ? null : indexReader.get(), plan,
                expectedCurrentHead, Phase.SOURCE_REMOVE);
        validateLive(actor, source, lease, plan, current.committed().targetAfter(), plan.targetAfterImage());
        if (ACTIVE.get() != null) throw invalid("nested");
        var cap = capability(actor, source, lease, plan, indexReader, expectedCurrentHead, Phase.SOURCE_REMOVE);
        ACTIVE.set(cap);
        try {
            source.discard();
            if (!source.isRemoved() || source.getRemovalReason() != Entity.RemovalReason.DISCARDED)
                throw invalid("native-discard-not-observed");
            requireAuthority(indexReader.get(), plan, expectedCurrentHead, Phase.SOURCE_REMOVE);
            if (!plan.targetAfterImage().matches(actor.getInventory(), actor.getRegistryManager()))
                throw invalid("target-changed-during-removal");
        } finally { ACTIVE.remove(); }
    }

    /** Narrow exception for the canGather HEAD only. Other native whole
     * operations (loot, breed, share, farm, InventoryOwner) stay blocked. */
    public static boolean gatherAllowed(VillagerEntity actor, ItemStack actualCargo) {
        var c = ACTIVE.get();
        return c != null && c.phase() == Phase.TARGET_INSERT && c.thread() == Thread.currentThread().threadId()
                && c.actor() == actor && c.inventory() == actor.getInventory() && c.actualCargo() == actualCargo
                && !c.source().isRemoved() && c.source().getStack() == actualCargo
                && (c.lease() == null ? FoodInventoryGuard.operationAllowed(c.inventory()) : c.lease().covers(c.inventory()))
                && (c.readOnly() || current(c));
    }

    /** No unbounded source withMutation or parent-operation bypass. */
    public static boolean sourceRemovalAllowed(ItemEntity source, Entity.RemovalReason reason) {
        var c = ACTIVE.get();
        boolean exact = c != null && !c.readOnly() && c.phase() == Phase.SOURCE_REMOVE
                && c.thread() == Thread.currentThread().threadId() && c.source() == source
                && c.actualCargo() == source.getStack() && reason == Entity.RemovalReason.DISCARDED
                && c.lease().covers(c.inventory()) && current(c);
        if (!exact) return false;
        try {
            var authority = requireAuthority(c.index().get(), c.plan(), c.expectedHead(), Phase.SOURCE_REMOVE);
            validateLive(c.actor(), source, c.lease(), c.plan(), authority.committed().targetAfter(), c.plan().targetAfterImage());
            return true;
        } catch (RuntimeException stale) { return false; }
    }

    static boolean targetLeaseScopeAllowed(FoodInventoryGuard.Lease lease, Inventory inventory) {
        var c = ACTIVE.get();
        return c != null && !c.readOnly() && c.phase() == Phase.TARGET_INSERT
                && c.thread() == Thread.currentThread().threadId() && c.lease() == lease
                && c.inventory() == inventory && lease.covers(inventory) && current(c);
    }
    private static boolean current(Capability c) {
        try { requireAuthority(c.index().get(), c.plan(), c.expectedHead(), c.phase()); return true; }
        catch (RuntimeException stale) { return false; }
    }
    static FoodTransactionJournalIndex.ChildPickup requireAuthority(FoodTransactionJournalIndex index,
            FoodScatterChildPickupPlan plan, String expectedHead, Phase phase) {
        if (index == null || plan == null || phase == null || !FoodScatterSaveEvidence.hash(expectedHead))
            throw invalid("authority-absent");
        var c = index.childPickup(plan.transactionId());
        if (c == null || c.seal() != null || c.committed() == null || !c.latestHash().equals(expectedHead)
                || !Arrays.equals(c.plan().encode(), plan.encode()) || !index.journalId().equals(plan.journalId()))
            throw invalid("authority-head");
        if (phase == Phase.TARGET_INSERT && c.sourceIntent() != null) throw invalid("target-phase");
        if (phase == Phase.SOURCE_REMOVE && (c.sourceIntent() == null || c.latestTargetSaved() == null
                || c.latestTargetSaved().requiredWalSequence() <= index.ownerOpenSequence()
                || c.latestTargetSaved().proof().capture().forcedJournalSequence() < index.ownerOpenSequence()
                || !c.latestTargetSaved().commitHash().equals(c.committed().headHash())
                || !c.sourceIntent().sourceAfter().equals(c.committed().sourceAfter())))
            throw invalid("source-phase-or-current-target-proof");
        return c;
    }
    private static Capability capability(VillagerEntity actor, ItemEntity source, FoodInventoryGuard.Lease lease,
            FoodScatterChildPickupPlan plan, Supplier<FoodTransactionJournalIndex> index, String head, Phase phase) {
        return new Capability(actor, source, actor.getInventory(), source.getStack(), lease, phase, false,
                plan, index, head, Thread.currentThread().threadId());
    }
    private static boolean nativeOuterEligible(VillagerEntity actor, ItemEntity source) {
        if (!nativeNonDistanceEligible(actor, source)) return false;
        var range = ((NativeEligibility)actor).jev$foodPickupRange();
        return pickupBoxEligible(actor.getBoundingBox(), source.getBoundingBox(), range);
    }
    /** MobEntity.tickMovement's non-distance loot guards, plus the existing
     * exact server-world binding and vehicle restrictions. */
    private static boolean nativeNonDistanceEligible(VillagerEntity actor, ItemEntity source) {
        if (actor == null || source == null || !(actor.getWorld() instanceof ServerWorld world)
                || source.getWorld() != world || !world.getServer().isOnThread()) return false;
        if (!(actor instanceof NativeEligibility nativeAccess)) return false;
        return world.getEntity(actor.getUuid()) == actor && world.getEntity(source.getUuid()) == source
                && actor.isAlive() && !actor.isSpectator() && nativeAccess.jev$foodPickupNotDead()
                && !actor.hasVehicle() && !actor.hasPassengers() && !source.hasVehicle() && !source.hasPassengers()
                && actor.canPickUpLoot() && world.getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING)
                && !source.isRemoved() && !source.getStack().isEmpty() && !source.cannotPickup();
    }
    static boolean pickupBoxEligible(Box actor, Box source, Vec3i range) {
        return actor.expand(range.getX(), range.getY(), range.getZ()).intersects(source);
    }
    static boolean approachRangeEligible(Vec3d actor, Vec3d source) {
        return finite(actor) && finite(source) && actor.squaredDistanceTo(source) <= 16.0 * 16.0;
    }
    private static boolean finite(Vec3d position) {
        return position != null && Double.isFinite(position.x) && Double.isFinite(position.y) && Double.isFinite(position.z);
    }
    private static void validateLive(VillagerEntity actor, ItemEntity source, FoodInventoryGuard.Lease lease,
            FoodScatterChildPickupPlan plan, FoodEndpointReceipt targetReceipt, FoodInventoryImage targetImage) {
        if (actor == null || source == null || lease == null || !(actor.getWorld() instanceof ServerWorld world)
                || !world.getServer().isOnThread() || source.getWorld() != world || actor.isRemoved() || !actor.isAlive()
                || world.getEntity(actor.getUuid()) != actor || world.getEntity(source.getUuid()) != source
                || !actor.getUuid().equals(plan.targetUuid()) || !source.getUuid().equals(plan.sourceUuid())
                || !lease.covers(actor.getInventory()) || !lease.transaction().equals(plan.transactionId())
                || !world.getRegistryKey().getValue().toString().equals(plan.targetRoute().dimension())
                || actor.hasVehicle() || actor.hasPassengers() || source.hasVehicle() || source.hasPassengers()
                || !position(actor, plan.targetX(), plan.targetY(), plan.targetZ())
                || !position(source, plan.sourceX(), plan.sourceY(), plan.sourceZ())) throw invalid("original-live-bindings");
        var state = ((FoodEndpointAccess)actor).jev$foodEndpointState();
        if (!state.writable() || !plan.targetBirth().equals(state.birth()) || state.hasCancellationEvidence()
                || !targetReceipt.equals(state.receipt()) || !targetImage.matches(actor.getInventory(), world.getRegistryManager()))
            throw invalid("target-live-head-image");
        requireSource(actor, source, plan);
    }
    private static void requireSource(VillagerEntity actor, ItemEntity source, FoodScatterChildPickupPlan plan) {
        var s = itemState(source);
        if (source.isRemoved() || source.getWorld() != actor.getWorld() || !s.writable() || !s.held() || s.applicationActive()
                || !plan.originalOrigin().equals(s.origin()) || !plan.sourceBefore().equals(s.endpoint().receipt())
                || !plan.originalOrigin().scatterOperation().equals(s.holdOperation())
                || !s.matchesActual(source.getStack(), source.getRegistryManager())
                || !same(plan.sourceBeforeImage(), FoodInventoryImage.fromStacks(List.of(source.getStack()), source.getRegistryManager())))
            throw invalid("original-live-cargo");
    }
    private static FoodScatterItemState itemState(ItemEntity item) {
        return ((FoodScatterItemAccess)item).jev$scatterItemState();
    }
    private static boolean position(Entity e, double x, double y, double z) {
        return Double.compare(e.getX(), x) == 0 && Double.compare(e.getY(), y) == 0 && Double.compare(e.getZ(), z) == 0;
    }
    private static boolean same(FoodInventoryImage a, FoodInventoryImage b) { return Arrays.equals(a.bytes(), b.bytes()); }
    private static IllegalStateException invalid(String reason) { return new IllegalStateException("food-child-pickup-mutation-" + reason); }
}
