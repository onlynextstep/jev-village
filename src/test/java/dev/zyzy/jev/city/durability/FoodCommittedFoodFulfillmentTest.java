package dev.zyzy.jev.city.durability;

import java.util.*;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.*;
import net.minecraft.registry.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FoodCommittedFoodFulfillmentTest {
    private void run(String name)throws Throwable{MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodCommittedFoodFulfillmentTestChecks",name);}
    @Test void preparedCannotUseUnforcedFutureCommitAsPolicyExemption()throws Throwable{run("preparedCannotUseUnforcedFutureCommitAsPolicyExemption");}
    @Test void forcedCommitAllowsOriginalTwoLegFulfillmentWithoutNewPolicyChoice()throws Throwable{run("forcedCommitAllowsOriginalTwoLegFulfillmentWithoutNewPolicyChoice");}
    @Test void appliedRecoveryUsesExactFinalIndexImagesAndSameCommit()throws Throwable{run("appliedRecoveryUsesExactFinalIndexImagesAndSameCommit");}
    @Test void detachedCanonicalPlanAndTransitionRemainValidAfterOwnerOpenReplay()throws Throwable{run("detachedCanonicalPlanAndTransitionRemainValidAfterOwnerOpenReplay");}
    @Test void changedPlanProviderGenerationOrCommitSequenceNeverBorrowsAuthority()throws Throwable{run("changedPlanProviderGenerationOrCommitSequenceNeverBorrowsAuthority");}
    @Test void sealedAndAbortedTransactionsCannotGrantNewFulfillment()throws Throwable{run("sealedAndAbortedTransactionsCannotGrantNewFulfillment");}
    @Test void forcedAuthorityDoesNotMakeWrongNativeImagesOrOldReceiptsValid()throws Throwable{run("forcedAuthorityDoesNotMakeWrongNativeImagesOrOldReceiptsValid");}
}

/** Forced canonical WAL claims and real detached native inventories. There is
 * no world, lease, economic choice, actual worker force or save proof here. */
class FoodCommittedFoodFulfillmentTestChecks {
    private static RegistryWrapper.WrapperLookup lookup;
    static void initializeRegistries(){FoodScatterRetainedSourceAuthorityTestChecks.initializeRegistries();lookup=BuiltinRegistries.createWrapperLookup();}
    static final class F {
        final FoodSourceScatterTestChecks.F source=FoodScatterRetainedSourceAuthorityTestChecks.retained();
        final FoodPickupRecord plan;
        FoodTransactionJournalIndex.Transition commit;
        F(){
            var before=source.index.endpoint(source.id.endpointId());var operation=UUID.randomUUID();
            var baseline=FoodEndpointReceipt.create(source.journal,source.id,before.receipt().revision()+1,operation,operation,FoodEndpointReceipt.Phase.BASELINE,before.receipt().headHash(),before.image().digest(),source.next());
            source.append(FoodTransactionWal.Kind.ANCHOR,operation,null,new FoodEndpointAnchorRecord(baseline,before.image(),source.birth).encode());
            var id=new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.RESIDENT,source.city,source.id.dimension(),UUID.randomUUID(),UUID.randomUUID(),0,1,1);
            var slots=new ArrayList<ItemStack>(Collections.nCopies(8,ItemStack.EMPTY));slots.set(0,new ItemStack(Items.CARROT,2));var target=FoodInventoryImage.fromStacks(slots,lookup);
            var birth=FoodEndpointBirth.create(source.journal,id,UUID.randomUUID(),source.next());source.append(FoodTransactionWal.Kind.BIRTH,birth.operationId(),null,new FoodEndpointBirthRecord(birth,target).encode());
            var receipt=FoodEndpointReceipt.create(source.journal,id,0,UUID.randomUUID(),null,FoodEndpointReceipt.Phase.ANCHOR,FoodEndpointReceipt.ZERO_HASH,target.digest(),source.next());
            source.append(FoodTransactionWal.Kind.ANCHOR,receipt.operationId(),null,new FoodEndpointAnchorRecord(receipt,target,birth).encode());
            var sourceInventory=new SimpleInventory(27);before.image().restoreExact(sourceInventory,lookup);var targetInventory=new SimpleInventory(8);target.restoreExact(targetInventory,lookup);
            plan=FoodPickupRecord.plan(source.journal,UUID.randomUUID(),UUID.randomUUID(),baseline,receipt,sourceInventory,targetInventory,2,"jev-test",8,lookup).orElseThrow();
            source.append(FoodTransactionWal.Kind.PREPARE,plan.transactionId(),null,plan.encode());
        }
        void commit(){commit=FoodTransactionJournalIndex.Transition.applied(plan,source.next());source.append(FoodTransactionWal.Kind.COMMIT,plan.transactionId(),null,commit.encode());}
        void applied(){source.append(FoodTransactionWal.Kind.APPLIED,plan.transactionId(),null,commit.encode());}
        void require(){FoodCommittedFoodFulfillment.requireForced(source.index,plan,commit);}
    }
    void preparedCannotUseUnforcedFutureCommitAsPolicyExemption(){var f=new F();var proposed=FoodTransactionJournalIndex.Transition.applied(f.plan,f.source.next());
        assertThrows(IllegalStateException.class,()->FoodCommittedFoodFulfillment.requireForced(f.source.index,f.plan,proposed));
        assertEquals(FoodTransactionJournalIndex.Stage.PREPARED,f.source.index.transaction(f.plan.transactionId()).stage());
        assertThrows(IllegalStateException.class,()->FoodCommittedFoodFulfillment.requireForced(f.source.index,f.plan,null));
    }
    void forcedCommitAllowsOriginalTwoLegFulfillmentWithoutNewPolicyChoice(){var f=new F();f.commit();f.require();
        var source=new SimpleInventory(27);var target=new SimpleInventory(8);f.plan.sourceBeforeImage().restoreExact(source,lookup);f.plan.targetBeforeImage().restoreExact(target,lookup);
        assertEquals(5,ResidentCarrots(source));assertEquals(2,ResidentCarrots(target));
        f.plan.sourceAfterImage().restoreExact(source,lookup);
        assertEquals(FoodTransactionJournalIndex.SnapshotMatch.EXACT_AFTER,f.source.index.validateSnapshot(f.commit.source(),FoodInventoryImage.capture(source,lookup)));
        assertEquals(FoodTransactionJournalIndex.SnapshotMatch.EXACT_BEFORE,f.source.index.validateSnapshot(f.plan.targetBefore(),FoodInventoryImage.capture(target,lookup)));
        f.require();f.plan.targetAfterImage().restoreExact(target,lookup);f.require();
        assertEquals(3,ResidentCarrots(source));assertEquals(4,ResidentCarrots(target));assertEquals(7,ResidentCarrots(source)+ResidentCarrots(target));
        assertEquals(FoodTransactionJournalIndex.Stage.COMMITTED,f.source.index.transaction(f.plan.transactionId()).stage());
        assertEquals(f.plan.sourceBefore(),f.source.index.endpoint(f.plan.sourceBefore().identity().endpointId()).receipt());
    }
    void appliedRecoveryUsesExactFinalIndexImagesAndSameCommit(){var f=new F();f.commit();f.applied();f.require();
        var source=f.source.index.endpoint(f.plan.sourceBefore().identity().endpointId());var target=f.source.index.endpoint(f.plan.targetBefore().identity().endpointId());
        assertEquals(f.commit.source(),source.receipt());assertEquals(f.commit.target(),target.receipt());
        assertArrayEquals(f.plan.sourceAfterImage().bytes(),source.image().bytes());assertArrayEquals(f.plan.targetAfterImage().bytes(),target.image().bytes());
        assertEquals(f.plan.transactionId(),source.activeTransaction());assertEquals(f.plan.transactionId(),target.activeTransaction());assertFalse(source.historical());assertFalse(target.historical());
    }
    void detachedCanonicalPlanAndTransitionRemainValidAfterOwnerOpenReplay(){var f=new F();var oldSeal=f.source.scatter().seal().encode();var oldR=f.source.scatter().reconcile().encode();f.commit();f.source.open();
        var replay=FoodTransactionJournalIndex.replay(new FoodTransactionWal.Loaded(f.source.journal,f.source.frames),lookup);var plan=FoodPickupRecord.decode(f.plan.encode(),lookup);var transition=FoodTransactionJournalIndex.Transition.decode(f.commit.encode());
        assertNotSame(f.plan,plan);assertNotSame(f.plan.sourceBeforeImage(),plan.sourceBeforeImage());FoodCommittedFoodFulfillment.requireForced(replay,plan,transition);
        assertTrue(replay.ownerOpenSequence()>f.commit.source().requiredWalSequence());assertArrayEquals(oldSeal,replay.scatter(f.source.op).seal().encode());assertArrayEquals(oldR,replay.scatter(f.source.op).reconcile().encode());
    }
    void changedPlanProviderGenerationOrCommitSequenceNeverBorrowsAuthority(){var f=new F();f.commit();
        var alteredProvider=FoodPickupRecord.create(f.plan.journalId(),f.plan.transactionId(),f.plan.operationId(),f.plan.sourceBefore(),f.plan.targetBefore(),f.plan.sourceBeforeImage(),f.plan.sourceAfterImage(),f.plan.targetBeforeImage(),f.plan.targetAfterImage(),f.plan.sourceSlot(),f.plan.targetSlot(),f.plan.quantity(),"jev",f.plan.controllerGeneration(),lookup);
        assertThrows(IllegalStateException.class,()->FoodCommittedFoodFulfillment.requireForced(f.source.index,alteredProvider,f.commit));
        var generation=new FoodTransactionJournalIndex.Transition(f.commit.operationId(),f.commit.controllerGeneration()+1,f.commit.source(),f.commit.target());
        assertThrows(IllegalStateException.class,()->FoodCommittedFoodFulfillment.requireForced(f.source.index,f.plan,generation));
        var wrongSequence=FoodTransactionJournalIndex.Transition.applied(f.plan,f.source.next());assertThrows(IllegalStateException.class,()->FoodCommittedFoodFulfillment.requireForced(f.source.index,f.plan,wrongSequence));
        var wrongTarget=new FoodTransactionJournalIndex.Transition(f.commit.operationId(),f.commit.controllerGeneration(),f.commit.source(),f.plan.targetBefore());assertThrows(IllegalStateException.class,()->FoodCommittedFoodFulfillment.requireForced(f.source.index,f.plan,wrongTarget));
    }
    void sealedAndAbortedTransactionsCannotGrantNewFulfillment(){var f=new F();f.commit();f.applied();f.source.append(FoodTransactionWal.Kind.SEALED,f.plan.transactionId(),null,f.commit.encode());
        assertThrows(IllegalStateException.class,f::require);var aborted=new F();var unforced=FoodTransactionJournalIndex.Transition.applied(aborted.plan,aborted.source.next());aborted.source.append(FoodTransactionWal.Kind.ABORT,aborted.plan.transactionId(),null,FoodTransactionJournalIndex.Transition.abort(aborted.plan).encode());
        assertThrows(IllegalStateException.class,()->FoodCommittedFoodFulfillment.requireForced(aborted.source.index,aborted.plan,unforced));
    }
    void forcedAuthorityDoesNotMakeWrongNativeImagesOrOldReceiptsValid(){var f=new F();f.commit();f.require();var actual=new SimpleInventory(27);f.plan.sourceAfterImage().restoreExact(actual,lookup);
        actual.setStack(4,new ItemStack(Items.IRON_INGOT,actual.getStack(4).getCount()));var changed=FoodInventoryImage.capture(actual,lookup);
        assertNotEquals(f.plan.sourceAfterImage().digest(),changed.digest());assertEquals(FoodTransactionJournalIndex.SnapshotMatch.CONFLICT,f.source.index.validateSnapshot(f.commit.source(),changed));
        var prior=f.source.scatter().reconcile().sourceAfter();assertEquals(FoodTransactionJournalIndex.SnapshotMatch.CONFLICT,f.source.index.validateSnapshot(prior,f.plan.sourceBeforeImage()));
        assertEquals(5,ResidentCarrots(f.plan.sourceBeforeImage()));assertEquals(2,ResidentCarrots(f.plan.targetBeforeImage()));
    }
    static int ResidentCarrots(SimpleInventory inventory){int count=0;for(int i=0;i<inventory.size();i++)if(inventory.getStack(i).isOf(Items.CARROT))count+=inventory.getStack(i).getCount();return count;}
    static int ResidentCarrots(FoodInventoryImage image){var inventory=new SimpleInventory(image.size());image.restoreExact(inventory,lookup);return ResidentCarrots(inventory);}
}
