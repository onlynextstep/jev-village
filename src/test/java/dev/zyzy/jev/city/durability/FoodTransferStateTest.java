package dev.zyzy.jev.city.durability;

import org.junit.jupiter.api.Test;
import java.util.Map;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static dev.zyzy.jev.city.durability.FoodTransferState.*;

class FoodTransferStateTest {
    private final UUID tx=UUID.randomUUID(), source=UUID.randomUUID(), target=UUID.randomUUID();
    private Receipt receipt(UUID id,long revision) { return new Receipt(id,revision,String.format("%064x",revision)); }
    private Proof positive(UUID id,long revision) { return new Proof(receipt(id,revision),ProofKind.POSITIVE); }
    private Proof negative(UUID id,long revision) { return new Proof(receipt(id,revision),ProofKind.NEGATIVE); }
    private FoodTransferState prepared() {
        var s=FoodTransferState.initial(tx,source,target,7,2);
        s=s.reduce(new Prepare(s.stamp(),UUID.randomUUID(),receipt(source,1),receipt(target,1)));
        return s.reduce(new PreparedAck(s.stamp()));
    }
    private FoodTransferState committed() {
        return committedFrom(prepared());
    }
    private FoodTransferState committedFrom(FoodTransferState s) {
        s=s.reduce(new Commit(s.stamp(),UUID.randomUUID()));
        return s.reduce(new CommittedAck(s.stamp()));
    }
    private FoodTransferState applied(FoodTransferState s) {
        s=s.reduce(new Applied(s.stamp(),Side.SOURCE,s.sourceReceipt()));
        return s.reduce(new Applied(s.stamp(),Side.TARGET,s.targetReceipt()));
    }
    private FoodTransferState saved(FoodTransferState s,Proof a,Proof b) {
        s=s.reduce(new Saved(s.stamp(),Side.SOURCE,a));
        return s.reduce(new Saved(s.stamp(),Side.TARGET,b));
    }
    private FoodTransferState seal(FoodTransferState s) {
        s=s.reduce(new Seal(s.stamp(),UUID.randomUUID()));
        assertFalse(s.unquarantined());
        return s.reduce(new SealedAck(s.stamp()));
    }
    private FoodTransferState terminal(FoodTransferState s,TerminalPlan plan) {
        s=s.reduce(new BeginTerminal(s.stamp(),UUID.randomUUID(),plan));
        s=s.reduce(new TerminalAck(s.stamp()));
        return s.reduce(new TerminalApplied(s.stamp()));
    }

    @Test void allFourEndpointSaveCombinationsRemainQuarantinedUntilBothAndDurableSeal() {
        for(int mask=0;mask<4;mask++) {
            var s=applied(committed());
            if((mask&1)!=0)s=s.reduce(new Saved(s.stamp(),Side.SOURCE,positive(source,1)));
            if((mask&2)!=0)s=s.reduce(new Saved(s.stamp(),Side.TARGET,positive(target,1)));
            assertFalse(s.unquarantined());
            if(mask!=3) { var incomplete=s; assertThrows(IllegalStateException.class,
                    () -> incomplete.reduce(new Seal(incomplete.stamp(),UUID.randomUUID()))); }
            else { var done=seal(s); assertEquals(Stage.SEALED_DELIVERED,done.stage()); assertTrue(done.unquarantined()); }
        }
    }
    @Test void sourceOnlyAndTargetOnlyRecoveryApplyOnlyMissingEndpointBeforeSeal() {
        for(Side first:Side.values()) {
            var s=committed(); var before=s;
            s=s.reduce(new Applied(s.stamp(),first,first==Side.SOURCE?s.sourceReceipt():s.targetReceipt()));
            assertFalse(before.sourceApplied()); assertFalse(before.targetApplied());
            s=applied(s); s=saved(s,positive(source,1),positive(target,1));
            var done=seal(s); assertTrue(done.sourceApplied()); assertTrue(done.targetApplied());
            assertSame(done,done.reduce(new CommittedAck(done.stamp())));
        }
    }
    @Test void proofMustMatchEndpointHeadAndPresenceInsteadOfOnlyRevision() {
        var s=applied(committed());
        for(Proof bad:new Proof[]{positive(target,1),negative(source,1),
                new Proof(new Receipt(source,1,"f".repeat(64)),ProofKind.POSITIVE),positive(source,2)})
            assertThrows(IllegalStateException.class,() -> s.reduce(new Saved(s.stamp(),Side.SOURCE,bad)));
        assertFalse(s.unquarantined());
    }
    @Test void generationBeforeCommitRequiresAbortButAfterCommitKeepsObligation() {
        var pre=prepared(); pre=pre.reduce(new GenerationChanged(pre.stamp(),8));
        assertTrue(pre.abortRequested()); var blocked=pre;
        assertThrows(IllegalStateException.class,() -> blocked.reduce(new Commit(blocked.stamp(),UUID.randomUUID())));
        pre=pre.reduce(new Abort(pre.stamp(),UUID.randomUUID()));
        pre=pre.reduce(new AbortedAck(pre.stamp())); assertEquals(Stage.CANCELLED,pre.stage());
        var post=committed(); post=post.reduce(new GenerationChanged(post.stamp(),8));
        assertTrue(post.committed()); assertFalse(post.abortRequested());
        var obligation=post; assertThrows(IllegalStateException.class,
                () -> obligation.reduce(new Abort(obligation.stamp(),UUID.randomUUID())));
    }
    @Test void commitAckAfterGenerationChangeDoesNotDisappearOrRefund() {
        var s=prepared(); s=s.reduce(new Commit(s.stamp(),UUID.randomUUID()));
        s=s.reduce(new GenerationChanged(s.stamp(),8)); assertTrue(s.abortRequested());
        s=s.reduce(new CommittedAck(s.stamp())); assertTrue(s.committed()); assertEquals(Stage.COMMITTED,s.stage());
        var current=s; assertThrows(IllegalStateException.class,() -> current.reduce(new Abort(current.stamp(),UUID.randomUUID())));
        assertThrows(IllegalStateException.class,() -> current.reduce(new Applied(current.stamp(),Side.TARGET,current.targetReceipt())));
        s=terminal(s,new TerminalPlan(TerminalKind.CANCEL_UNDELIVERED,DeliveryEvidence.NEVER_APPLIED,
                positive(source,2),negative(target,2),Map.of()));
        s=saved(s,positive(source,2),negative(target,2)); assertEquals(Stage.CANCELLED,seal(s).stage());
    }
    @Test void undeliveredDeathRequiresNegativeTargetAndSavedSourceBeforeCancellation() {
        var plan=new TerminalPlan(TerminalKind.CANCEL_UNDELIVERED,DeliveryEvidence.NEVER_APPLIED,
                positive(source,2),negative(target,2),Map.of());
        var s=terminal(committed(),plan);
        s=s.reduce(new Saved(s.stamp(),Side.TARGET,negative(target,2)));
        var missingSource=s; assertThrows(IllegalStateException.class,
                () -> missingSource.reduce(new Seal(missingSource.stamp(),UUID.randomUUID())));
        s=s.reduce(new Saved(s.stamp(),Side.SOURCE,positive(source,2)));
        assertEquals(Stage.CANCELLED,seal(s).stage());
    }
    @Test void deliveredDeathCannotRefundAndOldSealAckCannotOpenNewTerminalBranch() {
        var s=saved(applied(committed()),positive(source,1),positive(target,1));
        s=s.reduce(new Seal(s.stamp(),UUID.randomUUID())); Stamp oldSeal=s.stamp();
        var plan=new TerminalPlan(TerminalKind.DESTROY_DELIVERED,DeliveryEvidence.APPLIED,
                positive(source,1),negative(target,2),Map.of());
        s=terminal(s,plan); assertSame(s,s.reduce(new SealedAck(oldSeal)));
        s=saved(s,positive(source,1),negative(target,2));
        assertEquals(Stage.DESTROYED,seal(s).stage());
        var delivered=applied(committed()); var bad=new TerminalPlan(TerminalKind.CANCEL_UNDELIVERED,
                DeliveryEvidence.NEVER_APPLIED,positive(source,2),negative(target,2),Map.of());
        assertThrows(IllegalStateException.class,() -> delivered.reduce(new BeginTerminal(delivered.stamp(),UUID.randomUUID(),bad)));
    }
    @Test void deathAndScatterInBothOrdersPreserveTheSameUndeliveredParts() {
        for(boolean deathFirst:new boolean[]{true,false}) {
            UUID one=UUID.randomUUID(),two=UUID.randomUUID();
            Map<UUID,Child> parts=Map.of(one,new Child(positive(one,1),1),two,new Child(positive(two,1),1));
            var s=committed();
            if(deathFirst) s=terminal(s,new TerminalPlan(TerminalKind.CANCEL_UNDELIVERED,
                    DeliveryEvidence.NEVER_APPLIED,positive(source,2),negative(target,2),Map.of()));
            s=terminal(s,new TerminalPlan(TerminalKind.SOURCE_SCATTER,DeliveryEvidence.NEVER_APPLIED,
                    negative(source,deathFirst?3:2),deathFirst?negative(target,2):positive(target,1),parts));
            if(!deathFirst) s=terminal(s,new TerminalPlan(TerminalKind.CANCEL_UNDELIVERED,
                    DeliveryEvidence.NEVER_APPLIED,negative(source,2),negative(target,2),Map.of()));
            assertEquals(parts,s.children()); assertEquals(Outcome.SCATTERED,s.outcome());
            s=saved(s,new Proof(s.sourceReceipt(),ProofKind.NEGATIVE),negative(target,2));
            s=s.reduce(new ChildSaved(s.stamp(),one,positive(one,1)));
            var missing=s; assertThrows(IllegalStateException.class,() -> missing.reduce(new Seal(missing.stamp(),UUID.randomUUID())));
            s=s.reduce(new ChildSaved(s.stamp(),two,positive(two,1)));
            assertEquals(Stage.SCATTERED,seal(s).stage());
        }
    }
    @Test void destroyedItemIsARevisionSuccessorAndCannotReappearAsPositive() {
        UUID child=UUID.randomUUID(); var s=terminal(committed(),new TerminalPlan(TerminalKind.SOURCE_SCATTER,
                DeliveryEvidence.NEVER_APPLIED,negative(source,2),positive(target,1),
                Map.of(child,new Child(positive(child,1),2))));
        s=terminal(s,new TerminalPlan(TerminalKind.ITEM_DESTROYED,DeliveryEvidence.NEVER_APPLIED,
                negative(source,2),positive(target,1),Map.of(child,new Child(negative(child,2),2))));
        s=saved(s,negative(source,2),positive(target,1));
        s=s.reduce(new ChildSaved(s.stamp(),child,negative(child,2)));
        assertEquals(Stage.DESTROYED,seal(s).stage());
        var current=s; var resurrection=new TerminalPlan(TerminalKind.SOURCE_SCATTER,DeliveryEvidence.NEVER_APPLIED,
                negative(source,2),positive(target,1),Map.of(child,new Child(positive(child,3),2)));
        assertThrows(IllegalStateException.class,() -> current.reduce(new BeginTerminal(current.stamp(),UUID.randomUUID(),resurrection)));
    }
    @Test void staleOperationCannotStartChildrenAndManifestIsBoundedAndImmutable() {
        var s=committed(); Stamp stale=new Stamp(UUID.randomUUID(),s.stamp().expectedRevision());
        assertSame(s,s.reduce(new BeginTerminal(stale,UUID.randomUUID(),null)));
        assertThrows(UnsupportedOperationException.class,() -> s.children().clear());
        UUID one=UUID.randomUUID(),two=UUID.randomUUID(),three=UUID.randomUUID();
        assertThrows(IllegalStateException.class,() -> new TerminalPlan(TerminalKind.SOURCE_SCATTER,
                DeliveryEvidence.NEVER_APPLIED,negative(source,2),positive(target,1),Map.of(
                    one,new Child(positive(one,1),1),two,new Child(positive(two,1),1),three,new Child(positive(three,1),1))));
        var mismatch=new TerminalPlan(TerminalKind.SOURCE_SCATTER,DeliveryEvidence.NEVER_APPLIED,
                negative(source,2),positive(target,1),Map.of(one,new Child(positive(one,1),1)));
        assertThrows(IllegalStateException.class,() -> s.reduce(new BeginTerminal(s.stamp(),UUID.randomUUID(),mismatch)));
    }
    @Test void terminalApplyNeedsDurableAckAndConflictsCannotBeClearedByInventoryApply() {
        var s=committed(); var plan=new TerminalPlan(TerminalKind.CANCEL_UNDELIVERED,
                DeliveryEvidence.NEVER_APPLIED,positive(source,2),negative(target,2),Map.of());
        s=s.reduce(new BeginTerminal(s.stamp(),UUID.randomUUID(),plan)); var pending=s;
        assertThrows(IllegalStateException.class,() -> pending.reduce(new TerminalApplied(pending.stamp())));
        assertThrows(IllegalStateException.class,() -> pending.reduce(new Saved(pending.stamp(),Side.SOURCE,positive(source,2))));
        var conflict=committed(); conflict=conflict.reduce(new Conflict(conflict.stamp())); var failed=conflict;
        assertThrows(IllegalStateException.class,() -> failed.reduce(new Applied(failed.stamp(),Side.SOURCE,failed.sourceReceipt())));
    }
    @Test void unloadedAndOutOfContactAreWaitsNotEvidenceOfDeathOrCancellation() {
        for(Stage wait:new Stage[]{Stage.WAIT_LOADED,Stage.WAIT_CONTACT}) {
            var s=committed(); s=s.reduce(new Wait(s.stamp(),wait));
            assertTrue(s.committed()); assertFalse(s.unquarantined()); assertFalse(s.targetApplied());
            s=s.reduce(new Resume(s.stamp())); assertEquals(Stage.COMMITTED,s.stage());
        }
    }
    @Test void unappliedPlannedHeadIsNotAnAncestorButObservedHeadCannotBeRewritten() {
        Proof cancellationSource=new Proof(new Receipt(source,1,"a".repeat(64)),ProofKind.POSITIVE);
        Proof cancellationTarget=new Proof(new Receipt(target,1,"b".repeat(64)),ProofKind.NEGATIVE);
        var plan=new TerminalPlan(TerminalKind.CANCEL_UNDELIVERED,DeliveryEvidence.NEVER_APPLIED,
                cancellationSource,cancellationTarget,Map.of());
        var s=terminal(committed(),plan);
        s=saved(s,cancellationSource,cancellationTarget);
        assertEquals(Stage.CANCELLED,seal(s).stage());
        var known=committed(); known=known.reduce(new Applied(known.stamp(),Side.SOURCE,known.sourceReceipt()));
        var observed=known;
        assertThrows(IllegalStateException.class,() -> observed.reduce(new BeginTerminal(observed.stamp(),UUID.randomUUID(),plan)));
    }
    @Test void sameOrOlderGenerationDoesNotCancelPreparedAuthority() {
        var s=prepared();
        assertSame(s,s.reduce(new GenerationChanged(s.stamp(),7)));
        assertSame(s,s.reduce(new GenerationChanged(s.stamp(),6)));
        assertFalse(s.abortRequested());
        assertEquals(Stage.COMMIT_PENDING,s.reduce(new Commit(s.stamp(),UUID.randomUUID())).stage());
    }
    @Test void sourceOnlyCancellationCannotSealTheOldDebitAsCompensation() {
        var s=committed(); s=s.reduce(new Applied(s.stamp(),Side.SOURCE,s.sourceReceipt()));
        var sourceOnly=s;
        var missingCompensation=new TerminalPlan(TerminalKind.CANCEL_UNDELIVERED,DeliveryEvidence.NEVER_APPLIED,
                positive(source,1),negative(target,2),Map.of());
        assertThrows(IllegalStateException.class,() -> sourceOnly.reduce(new BeginTerminal(
                sourceOnly.stamp(),UUID.randomUUID(),missingCompensation)));
        var restored=new TerminalPlan(TerminalKind.CANCEL_UNDELIVERED,DeliveryEvidence.NEVER_APPLIED,
                positive(source,2),negative(target,2),Map.of());
        s=terminal(s,restored); s=saved(s,positive(source,2),negative(target,2));
        assertEquals(Stage.CANCELLED,seal(s).stage());
    }
}
