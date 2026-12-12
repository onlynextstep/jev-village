package dev.zyzy.jev.city.durability;

import java.io.IOException;
import java.util.Arrays;
import java.util.UUID;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;

/** Pure checks of original bounded capture payloads, not save permits or IO proof.
 * A caller must separately validate all foreign financial heads, force the exact
 * intent and bind its native worker write/force/sync/fence. No world is modified.
 */
public final class FoodScatterChildPickupCapture {
    private FoodScatterChildPickupCapture() { }

    public static void before(FoodScatterChildPickupPlan plan, byte[] sourceRaw,
            byte[] targetRaw, FoodScatterGroupProjection.Scope aggregateScope) {
        plan.validateActualBefore(sourceRaw, targetRaw, aggregateScope);
        originalSource(plan, FoodScatterChildPickupPlan.projection(
                plan.sourceBaseline().proof().capture(), sourceRaw, aggregateScope));
        sourceAlive(sourceRaw, plan.sourceUuid());
        targetAlive(targetRaw, plan.targetUuid());
    }

    /** Target durability is established while the original source is still held.
     * If both entities share this raw, both before-source and after-target must
     * be present. This avoids waiting for a source absence in the same write.
     */
    public static FoodEndpointSnapshot.Projection targetAfter(FoodScatterChildPickupPlan plan,
            long commitSequence, FoodScatterSaveEvidence.CaptureKey key, byte[] raw,
            FoodScatterGroupProjection.Scope aggregateScope) {
        requireCapture(plan, commitSequence, key, plan.targetRoute());
        if (key.kind() != OrderedSaveAdmission.Kind.SNAPSHOT) throw invalid();
        var projected = FoodScatterChildPickupPlan.projection(key, raw, aggregateScope);
        plan.requireTarget(projected, plan.targetAfter(commitSequence), plan.targetAfterImage());
        targetAlive(raw, plan.targetUuid());
        if (plan.sourceRoute().equals(plan.targetRoute())) {
            originalSource(plan, projected);
            sourceAlive(raw, plan.sourceUuid());
        }
        return projected;
    }

    /** Recovery-only target reproof after the original removal intent was forced.
     * The caller obtains authority from the current replay index, and separately
     * checks its force acknowledgement. These compact claims are not IO proof.
     * Source presence must still be exact; only this explicit stage allows its
     * absence, never the initial target-first method above.
     */
    public static FoodEndpointSnapshot.Projection targetAfterRemovalIntent(
            FoodTransactionJournalIndex.ChildPickup authority,
            FoodScatterSaveEvidence.CaptureKey key, byte[] raw,
            FoodScatterGroupProjection.Scope aggregateScope) {
        if (authority == null || !authority.active() || authority.committed() == null
                || authority.sourceIntent() == null) throw invalid();
        var plan = authority.plan();
        var commit = authority.committed();
        var intent = authority.sourceIntent();
        if (!commit.equals(FoodScatterChildPickupRecords.Committed.create(plan, commit.requiredWalSequence()))
                || !intent.transactionId().equals(plan.transactionId())
                || !intent.operationId().equals(plan.operationId())
                || !intent.planHash().equals(plan.headHash())
                || !intent.sourceAfter().equals(commit.sourceAfter())
                || intent.requiredWalSequence() <= commit.requiredWalSequence()
                || key == null || key.forcedJournalSequence() < intent.requiredWalSequence()) throw invalid();
        var originalTarget = authority.targetSaves().stream()
                .filter(saved -> saved.headHash().equals(intent.targetSavedHash())).findFirst().orElseThrow(
                        FoodScatterChildPickupCapture::invalid);
        if (!originalTarget.transactionId().equals(plan.transactionId())
                || !originalTarget.operationId().equals(plan.operationId())
                || !originalTarget.planHash().equals(plan.headHash())
                || !originalTarget.commitHash().equals(commit.headHash())
                || originalTarget.requiredWalSequence() <= commit.requiredWalSequence()
                || originalTarget.requiredWalSequence() >= intent.requiredWalSequence()) throw invalid();
        requireCapture(plan, commit.requiredWalSequence(), key, plan.targetRoute());
        if (key.kind() != OrderedSaveAdmission.Kind.SNAPSHOT) throw invalid();
        var projected = FoodScatterChildPickupPlan.projection(key, raw, aggregateScope);
        plan.requireTarget(projected, commit.targetAfter(), plan.targetAfterImage());
        targetAlive(raw, plan.targetUuid());
        if (plan.sourceRoute().equals(plan.targetRoute()) && projected.entities().contains(plan.sourceUuid())) {
            originalSource(plan, projected);
            sourceAlive(raw, plan.sourceUuid());
        }
        return projected;
    }

    /** An absence obligation after a forced removal intent, never a destruction
     * loss. The owner must check that intent and target proof before calling.
     */
    public static FoodEndpointSnapshot.Projection sourceAbsent(FoodScatterChildPickupPlan plan,
            long commitSequence, FoodScatterSaveEvidence.CaptureKey key, byte[] raw,
            FoodScatterGroupProjection.Scope aggregateScope) {
        requireCapture(plan, commitSequence, key, plan.sourceRoute());
        var projected = FoodScatterChildPickupPlan.projection(key, raw, aggregateScope);
        if (projected.entities().contains(plan.sourceUuid())) throw invalid();
        if (plan.sourceRoute().equals(plan.targetRoute())) {
            if (key.kind() != OrderedSaveAdmission.Kind.SNAPSHOT) throw invalid();
            plan.requireTarget(projected, plan.targetAfter(commitSequence), plan.targetAfterImage());
            targetAlive(raw, plan.targetUuid());
        }
        return projected;
    }

    private static void requireCapture(FoodScatterChildPickupPlan plan, long commitSequence,
            FoodScatterSaveEvidence.CaptureKey key, FoodEndpointSaveWitness.Route route) {
        if (plan == null || key == null || !key.route().equals(route)
                || commitSequence <= plan.requiredWalSequence()
                || key.forcedJournalSequence() < commitSequence) throw invalid();
    }

    private static void originalSource(FoodScatterChildPickupPlan plan,
            FoodEndpointSnapshot.Projection projected) {
        var item = projected.scatterItems().items().get(plan.sourceUuid());
        var pos = projected.positions().get(plan.sourceUuid());
        if (item == null || !item.isFinal() || !item.origin().equals(plan.originalOrigin())
                || !item.receipt().equals(plan.sourceBefore())
                || !Arrays.equals(item.image().bytes(), plan.sourceBeforeImage().bytes())
                || pos == null || Double.compare(pos.x(), plan.sourceX()) != 0
                || Double.compare(pos.y(), plan.sourceY()) != 0
                || Double.compare(pos.z(), plan.sourceZ()) != 0) throw invalid();
    }

    private static void targetAlive(byte[] raw, UUID uuid) {
        var n = rootEntity(raw, uuid, "minecraft:villager");
        if (!n.contains("Health", 5) || !Float.isFinite(n.getFloat("Health"))
                || n.getFloat("Health") <= 0 || !n.contains("DeathTime", 2)
                || n.getShort("DeathTime") != 0) throw invalid();
    }

    private static void sourceAlive(byte[] raw, UUID uuid) {
        var n = rootEntity(raw, uuid, "minecraft:item");
        if (!n.contains("Health", 2) || n.getShort("Health") <= 0
                || !n.contains("PickupDelay", 2) || n.getShort("PickupDelay") != 0) throw invalid();
    }

    /** Pickup applies to the two actual roots, not a passenger's apparent XYZ. */
    private static NbtCompound rootEntity(byte[] raw, UUID uuid, String id) {
        final NbtCompound root;
        try { root = FoodSaveAdmissionBridge.decode(raw); }
        catch (IOException bad) { throw invalid(); }
        if (!(root.get("Entities") instanceof NbtList list) || list.getHeldType() != 10)
            throw invalid();
        NbtCompound found = null;
        for (var value : list) {
            var n = (NbtCompound) value;
            if (!n.containsUuid("UUID") || !uuid.equals(n.getUuid("UUID"))) continue;
            if (found != null || !id.equals(n.getString("id"))
                    || n.contains("Passengers") && (!(n.get("Passengers") instanceof NbtList passengers)
                            || !passengers.isEmpty())) throw invalid();
            found = n;
        }
        if (found == null) throw invalid();
        return found;
    }

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("food-child-pickup-native-capture-invalid");
    }
}
