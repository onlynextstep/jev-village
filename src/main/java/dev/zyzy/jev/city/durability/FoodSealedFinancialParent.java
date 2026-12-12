package dev.zyzy.jev.city.durability;

import java.util.Optional;
import java.util.UUID;

/** Typed immutable parent lookup, not a native save proof or mutation capability.
 * Only the exact sealed resident target receipt resolves. Current inventory may
 * legitimately differ after consumption; amounts never identify a parent. */
public record FoodSealedFinancialParent(Kind kind, UUID journalId, UUID transactionId,
        UUID operationId, FoodEndpointReceipt targetReceipt, long sealedSequence,
        String sealHash) {
    public enum Kind { ORDINARY_PICKUP, SCATTER_CHILD_PICKUP }

    public FoodSealedFinancialParent {
        if(kind==null||journalId==null||transactionId==null||operationId==null||targetReceipt==null
                ||!journalId.equals(targetReceipt.journalId())||!transactionId.equals(targetReceipt.transactionId())
                ||!operationId.equals(targetReceipt.operationId())||targetReceipt.identity().kind()!=FoodEndpointReceipt.Kind.RESIDENT
                ||targetReceipt.phase()!=FoodEndpointReceipt.Phase.APPLIED||sealedSequence<=targetReceipt.requiredWalSequence()
                ||!FoodScatterSaveEvidence.hash(sealHash))throw new IllegalArgumentException("food-sealed-financial-parent-invalid");
    }

    public static Optional<FoodSealedFinancialParent> resolve(FoodTransactionJournalIndex index,FoodEndpointReceipt receipt){
        if(index==null||receipt==null||receipt.transactionId()==null||!index.journalId().equals(receipt.journalId())
                ||receipt.identity().kind()!=FoodEndpointReceipt.Kind.RESIDENT||receipt.phase()!=FoodEndpointReceipt.Phase.APPLIED)return Optional.empty();
        var ordinary=index.transaction(receipt.transactionId());
        if(ordinary!=null){
            var commit=ordinary.committed();var plan=ordinary.record();
            if(ordinary.stage()!=FoodTransactionJournalIndex.Stage.SEALED||commit==null
                    ||ordinary.sealedSequence()<=receipt.requiredWalSequence()||ordinary.sealedSequence()>index.sequence()
                    ||!receipt.equals(commit.target())||!receipt.isSuccessorOf(plan.targetBefore())
                    ||!plan.journalId().equals(index.journalId())||!receipt.operationId().equals(plan.operationId()))return Optional.empty();
            return Optional.of(new FoodSealedFinancialParent(Kind.ORDINARY_PICKUP,index.journalId(),plan.transactionId(),plan.operationId(),receipt,
                    ordinary.sealedSequence(),FoodResidentMigrationPlan.digest(commit.encode())));
        }
        var child=index.childPickup(receipt.transactionId());
        if(child==null||child.seal()==null||child.committed()==null)return Optional.empty();
        var seal=child.seal();var commit=child.committed();var plan=child.plan();
        if(seal.requiredWalSequence()<=receipt.requiredWalSequence()||seal.requiredWalSequence()>index.sequence()
                ||!receipt.equals(commit.targetAfter())||!receipt.equals(seal.targetAfter())
                ||!receipt.isSuccessorOf(plan.targetBefore())||!plan.journalId().equals(index.journalId())
                ||!receipt.operationId().equals(plan.operationId())||!seal.transactionId().equals(plan.transactionId())
                ||!seal.planHash().equals(plan.headHash()))return Optional.empty();
        return Optional.of(new FoodSealedFinancialParent(Kind.SCATTER_CHILD_PICKUP,index.journalId(),plan.transactionId(),plan.operationId(),receipt,
                seal.requiredWalSequence(),seal.headHash()));
    }

    /** Compare an external parent claim to authoritative replay, including the
     * exact original seal position and canonical claim digest. */
    public static Optional<FoodSealedFinancialParent> resolve(FoodTransactionJournalIndex index,FoodEndpointReceipt receipt,
            long expectedSealSequence,String expectedSealHash){
        return resolve(index,receipt).filter(parent->parent.sealedSequence()==expectedSealSequence&&parent.sealHash().equals(expectedSealHash));
    }
}
