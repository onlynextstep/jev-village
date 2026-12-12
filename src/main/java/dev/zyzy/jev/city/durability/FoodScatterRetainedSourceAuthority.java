package dev.zyzy.jev.city.durability;

import java.util.Objects;
import java.util.UUID;

/** Forced current-head selection only. Neither a native proof nor save permission.
 * A historical image is provenance; the actual native full image is selected
 * separately, under the ordinary current-snapshot contract. */
public final class FoodScatterRetainedSourceAuthority {
    private FoodScatterRetainedSourceAuthority() { }

    public record Current(UUID scatterOperation, FoodEndpointReceipt originalAfter,
            String originalSealHash, FoodEndpointReceipt receipt, FoodInventoryImage image,
            FoodEndpointBirth birth, FoodEndpointSaveWitness.Route route, boolean historical,
            long requiredAuthoritySequence, long indexSequence, long ownerOpenSequence) {
        public Current {
            Objects.requireNonNull(scatterOperation); Objects.requireNonNull(originalAfter);
            Objects.requireNonNull(originalSealHash); Objects.requireNonNull(receipt);
            Objects.requireNonNull(image); Objects.requireNonNull(birth); Objects.requireNonNull(route);
            if (image.size()!=27 || !receipt.identity().equals(originalAfter.identity())
                    || !birth.identity().equals(receipt.identity()) || !birth.journalId().equals(receipt.journalId())
                    || !receipt.journalId().equals(originalAfter.journalId()) || !originalSealHash.matches("[0-9a-f]{64}")
                    || receipt.identity().kind()!=FoodEndpointReceipt.Kind.BARREL || !"chunk".equals(route.storageType())
                    || !route.dimension().equals(receipt.identity().dimension())
                    || route.chunkX()!=(receipt.identity().x()>>4) || route.chunkZ()!=(receipt.identity().z()>>4)
                    || requiredAuthoritySequence<1
                    || indexSequence<requiredAuthoritySequence || ownerOpenSequence<1
                    || requiredAuthoritySequence<ownerOpenSequence) throw invalid("current-fields");
        }
        public void requireCapture(FoodScatterSaveEvidence.CaptureKey key) {
            if (key==null || !route.equals(key.route()) || key.kind()!=OrderedSaveAdmission.Kind.SNAPSHOT
                    || key.forcedJournalSequence()<requiredAuthoritySequence
                    || key.forcedJournalSequence()>indexSequence) throw invalid("capture-authority");
        }
        /** Unrelated forced records may advance sequence. They cannot change
         * this selected endpoint, incarnation, original parent or boot. */
        public Current requireStillCurrent(FoodTransactionJournalIndex index) {
            var fresh=requireCurrent(index,scatterOperation,receipt,image,birth);
            if (fresh.ownerOpenSequence()!=ownerOpenSequence || !fresh.originalAfter().equals(originalAfter)
                    || !fresh.originalSealHash().equals(originalSealHash) || !fresh.route().equals(route)
                    || fresh.historical()!=historical || fresh.requiredAuthoritySequence()!=requiredAuthoritySequence)
                throw invalid("selected-authority-changed");
            return fresh;
        }
        /** Snapshot projection already verifies every actual native stack against
         * its full mirror. Foreign endpoint authorization remains the caller's. */
        public void requireActualRaw(FoodEndpointSaveWitness.Route actualRoute, byte[] raw) {
            requireActualRaw(actualRoute, FoodEndpointSnapshot.capture(actualRoute.dimension(),
                    actualRoute.storageType(), actualRoute.chunkX(), actualRoute.chunkZ(), raw, false));
        }
        public void requireActualRaw(FoodEndpointSaveWitness.Route actualRoute,
                FoodEndpointSnapshot.Projection projection) {
            if (!route.equals(actualRoute) || projection==null) throw invalid("raw-route");
            var id=receipt.identity();
            var endpoints=projection.endpoints().stream().filter(e->e.receipt().identity().endpointId().equals(id.endpointId())).toList();
            var births=projection.births().stream().filter(e->e.birth().identity().endpointId().equals(id.endpointId())).toList();
            if (endpoints.size()!=1 || births.size()!=1 || !endpoints.getFirst().receipt().equals(receipt)
                    || !FoodSourceScatterPlan.same(endpoints.getFirst().image(),image)
                    || !births.getFirst().birth().equals(birth) || !FoodSourceScatterPlan.same(births.getFirst().image(),image)
                    || !projection.blockEntities().contains(new FoodEndpointSnapshot.Cell(id.x(),id.y(),id.z()))
                    || projection.cancellations().stream().anyMatch(c->c.cancellation().identity().endpointId().equals(id.endpointId()))) throw invalid("raw-current-source");
        }
    }

    /** Resolve only forced metadata. For a historical head this image is the
     * indexed historical image, not an observation of today's live inventory. */
    public static Current resolve(FoodTransactionJournalIndex index, UUID operation) {
        var current=resolveHead(index,operation,false);
        return select(index,operation,current.receipt(),current.image(),current.historical());
    }

    public static Current requireCurrent(FoodTransactionJournalIndex index, UUID operation,
            FoodEndpointReceipt actualReceipt, FoodInventoryImage actualImage, FoodEndpointBirth actualBirth) {
        var endpoint=resolveHead(index,operation,false); var scatter=index.scatter(operation);
        if (actualReceipt==null || actualImage==null || actualImage.size()!=27 || actualBirth==null
                || !endpoint.receipt().equals(actualReceipt) || !scatter.plan().sourceBirth().equals(actualBirth)) throw invalid("actual-current-head-birth");
        var match=index.validateSnapshot(actualReceipt,actualImage);
        if (match==FoodTransactionJournalIndex.SnapshotMatch.CONFLICT || match==FoodTransactionJournalIndex.SnapshotMatch.UNKNOWN
                || !endpoint.historical() && !FoodSourceScatterPlan.same(endpoint.image(),actualImage)) throw invalid("actual-current-image");
        return select(index,operation,actualReceipt,actualImage,endpoint.historical());
    }

    /** A known unfinished ordinary owner gets startup priority. Unknown or
     * terminal ownership faults instead of turning into indefinite waiting. */
    public static boolean priorOwnerPending(FoodTransactionJournalIndex index, UUID operation) {
        var endpoint=resolveHead(index,operation,true); var txId=endpoint.activeTransaction();
        if (txId==null) return false;
        var tx=index.transaction(txId); var identity=index.scatter(operation).plan().sourceBefore().identity();
        if (tx==null || !tx.record().journalId().equals(index.journalId())
                || !tx.record().transactionId().equals(txId) || !tx.record().sourceBefore().identity().equals(identity)
                || !(tx.stage()==FoodTransactionJournalIndex.Stage.PREPARED
                    || tx.stage()==FoodTransactionJournalIndex.Stage.COMMITTED || tx.stage()==FoodTransactionJournalIndex.Stage.APPLIED)) throw invalid("prior-owner");
        if(tx.stage()!=FoodTransactionJournalIndex.Stage.PREPARED&&tx.committed()==null)throw invalid("prior-owner-current-leg");
        var expected=tx.stage()==FoodTransactionJournalIndex.Stage.APPLIED ? tx.committed().source() : tx.record().sourceBefore();
        var expectedImage=tx.stage()==FoodTransactionJournalIndex.Stage.APPLIED ? tx.record().sourceAfterImage() : tx.record().sourceBeforeImage();
        if (!endpoint.receipt().equals(expected) || endpoint.historical()
                || !FoodSourceScatterPlan.same(endpoint.image(),expectedImage)
                || tx.stage()!=FoodTransactionJournalIndex.Stage.PREPARED && tx.committed()==null) throw invalid("prior-owner-current-leg");
        requireDescendant(index,tx.record().sourceBefore(),index.scatter(operation).reconcile().sourceAfter());
        return true;
    }

    private static Current select(FoodTransactionJournalIndex index, UUID operation,
            FoodEndpointReceipt receipt, FoodInventoryImage image, boolean historical) {
        var scatter=index.scatter(operation); var birth=scatter.plan().sourceBirth();
        long authority=Math.max(index.ownerOpenSequence(),Math.max(scatter.seal().requiredWalSequence(),
                Math.max(receipt.requiredWalSequence(),birth.requiredWalSequence())));
        return new Current(operation,scatter.reconcile().sourceAfter(),scatter.seal().headHash(),receipt,image,
                birth,scatter.plan().sourceRoute(),historical,authority,index.sequence(),index.ownerOpenSequence());
    }

    private static FoodTransactionJournalIndex.Endpoint resolveHead(FoodTransactionJournalIndex index,
            UUID operation, boolean allowPriorOwner) {
        if (index==null || operation==null) throw invalid("root");
        var scatter=index.scatter(operation);
        if (scatter==null || scatter.seal()==null || scatter.reconcile()==null
                || scatter.reconcile().disposition()!=FoodSourceScatterRecords.SourceDisposition.RETAIN
                || scatter.seal().outcome()!=FoodSourceScatterRecords.Outcome.RECONCILED
                || scatter.seal().materialDisposition()!=FoodSourceScatterRecords.MaterialDisposition.RETAIN_SOURCE
                || !scatter.seal().sourceReceipt().equals(scatter.reconcile().sourceAfter())) throw invalid("sealed-retained-root");
        var plan=scatter.plan(); var id=plan.sourceBefore().identity(); var birth=plan.sourceBirth();
        var endpoint=index.endpoint(id.endpointId()); var born=index.birth(id.endpointId());
        var latest=index.scatterForSource(id.endpointId());
        if (id.kind()!=FoodEndpointReceipt.Kind.BARREL || endpoint==null || born==null
                || !index.journalId().equals(plan.sourceBefore().journalId())
                || !index.journalId().equals(endpoint.receipt().journalId())
                || !endpoint.receipt().identity().equals(id) || endpoint.image().size()!=27
                || !born.birth().equals(birth) || index.birthExact(birth)==null
                || index.birthAbandoned(birth) || index.birthReleased(birth)
                || latest==null || !latest.plan().operationId().equals(operation)
                || index.death(id.endpointId())!=null || index.migrationActive(id.endpointId())
                || index.markerRetirementActive(id.endpointId()) || index.childPickupTargetLocked(id.endpointId())
                || !allowPriorOwner && endpoint.activeTransaction()!=null
                || endpoint.receipt().phase()!=FoodEndpointReceipt.Phase.BASELINE && endpoint.receipt().phase()!=FoodEndpointReceipt.Phase.APPLIED) throw invalid("current-source");
        var known=index.knownHeads().get(endpoint.receipt().headHash());
        if (known==null || !known.receipt().equals(endpoint.receipt()) || known.historical()!=endpoint.historical()
                || !FoodSourceScatterPlan.same(known.image(),endpoint.image())) throw invalid("current-known-head");
        requireDescendant(index,endpoint.receipt(),scatter.reconcile().sourceAfter());
        return endpoint;
    }

    private static void requireDescendant(FoodTransactionJournalIndex index, FoodEndpointReceipt receipt,
            FoodEndpointReceipt ancestor) {
        var root=index.knownHeads().get(ancestor.headHash());
        if (root==null || !root.receipt().equals(ancestor)) throw invalid("original-known-root");
        var cursor=receipt;
        for (int links=0;links<4096;links++) {
            if (cursor.equals(ancestor)) return;
            var parent=index.knownHeads().get(cursor.parentHash());
            if (parent==null || !cursor.isSuccessorOf(parent.receipt()) || cursor.requiredWalSequence()>index.sequence()) throw invalid("direct-lineage");
            cursor=parent.receipt();
        }
        throw invalid("lineage-bound");
    }
    private static IllegalArgumentException invalid(String suffix) {
        return new IllegalArgumentException("food-scatter-retained-source-"+suffix+"-invalid");
    }
}
