package dev.zyzy.jev.city.durability;

import java.util.Arrays;
import java.util.Objects;

/** Recognizes an existing forced ordinary food obligation. It neither chooses
 * a new transaction nor grants live mutation, lease or native save permission. */
public final class FoodCommittedFoodFulfillment {
    private FoodCommittedFoodFulfillment() { }

    public static void requireForced(FoodTransactionJournalIndex index, FoodPickupRecord record,
            FoodTransactionJournalIndex.Transition transition) {
        if (index == null || record == null || transition == null) throw invalid("missing");
        var forced = index.transaction(record.transactionId());
        if (forced == null || forced.stage() != FoodTransactionJournalIndex.Stage.COMMITTED
                && forced.stage() != FoodTransactionJournalIndex.Stage.APPLIED
                || forced.committed() == null || !index.journalId().equals(record.journalId())
                || !Arrays.equals(forced.record().encode(), record.encode())
                || !Arrays.equals(forced.committed().encode(), transition.encode())) throw invalid("forced-plan");
        var canonical = FoodTransactionJournalIndex.Transition.applied(record, transition.source().requiredWalSequence());
        if (!canonical.equals(transition) || transition.source().requiredWalSequence() > index.sequence()
                || transition.source().requiredWalSequence() != transition.target().requiredWalSequence()) throw invalid("forced-transition");
        boolean applied = forced.stage() == FoodTransactionJournalIndex.Stage.APPLIED;
        requireLeg(index, record, applied ? transition.source() : record.sourceBefore(),
                applied ? record.sourceAfterImage() : record.sourceBeforeImage());
        requireLeg(index, record, applied ? transition.target() : record.targetBefore(),
                applied ? record.targetAfterImage() : record.targetBeforeImage());
    }

    private static void requireLeg(FoodTransactionJournalIndex index, FoodPickupRecord record,
            FoodEndpointReceipt receipt, FoodInventoryImage image) {
        var id = receipt.identity().endpointId(); var current = index.endpoint(id);
        if (current == null || current.historical() || !record.transactionId().equals(current.activeTransaction())
                || !current.receipt().equals(receipt) || !FoodSourceScatterPlan.same(current.image(), image)
                || index.death(id) != null || index.migrationActive(id) || index.markerRetirementActive(id)
                || index.scatterActive(id) || index.childPickupTargetLocked(id)) throw invalid("current-leg");
        var birth = index.birth(id);
        if (birth != null && (!birth.birth().identity().equals(receipt.identity())
                || !Objects.equals(birth.birth().journalId(), receipt.journalId())
                || index.birthAbandoned(birth.birth()) || index.birthReleased(birth.birth()))) throw invalid("current-birth");
    }

    private static IllegalStateException invalid(String detail) {
        return new IllegalStateException("FOOD_COMMITTED_FULFILLMENT_" + detail);
    }
}
