package dev.zyzy.jev.city.durability;

import java.util.*;

/** The exact old-to-new retained barrel metadata transition. This does not grant
 * a save permit or claim a native proof; the owner supplies both real cuts and
 * separately validates every foreign endpoint in the captured whole chunk. */
public final class FoodScatterSourceBaselinePreflight {
    private FoodScatterSourceBaselinePreflight() { }
    public enum Match { HELD_BEFORE, BASELINE, WAIT }

    public record Snapshot(UUID scatterOperation, FoodEndpointReceipt heldBefore,
            FoodEndpointAnchorRecord forcedBaseline, FoodEndpointSaveWitness.Route route,
            Map<FoodEndpointSaveWitness.Route, Long> installCuts) {
        public Snapshot {
            Objects.requireNonNull(scatterOperation); Objects.requireNonNull(heldBefore);
            Objects.requireNonNull(forcedBaseline); Objects.requireNonNull(route);
            installCuts = Map.copyOf(Objects.requireNonNull(installCuts));
            var after = forcedBaseline.receipt(); var id = heldBefore.identity();
            if (id.kind() != FoodEndpointReceipt.Kind.BARREL
                    || after.phase() != FoodEndpointReceipt.Phase.BASELINE || !after.isSuccessorOf(heldBefore)
                    || !after.identity().equals(id) || forcedBaseline.image().size() != 27
                    || !after.imageHash().equals(forcedBaseline.image().digest()) || forcedBaseline.birth() == null
                    || !forcedBaseline.birth().identity().equals(id)
                    || !forcedBaseline.birth().journalId().equals(after.journalId())
                    || !route.equals(new FoodEndpointSaveWitness.Route(id.dimension(), "chunk", id.x() >> 4, id.z() >> 4))
                    || !installCuts.keySet().equals(Set.of(route)) || installCuts.get(route) < 0)
                throw invalid("snapshot");
        }
        public UUID endpointId() { return heldBefore.identity().endpointId(); }

        /** WAIT applies only to a structurally exact old held snapshot beyond
         * the second cut. Invalid images/identity/birth are rejected, not queued. */
        public Match validate(FoodTransactionJournalIndex index, FoodEndpointSnapshot.Projection projection,
                FoodScatterSaveEvidence.CaptureKey key) {
            Objects.requireNonNull(index); Objects.requireNonNull(projection); Objects.requireNonNull(key);
            if (!key.route().equals(route) || key.kind() != OrderedSaveAdmission.Kind.SNAPSHOT
                    || key.forcedJournalSequence() < index.ownerOpenSequence()
                    || key.forcedJournalSequence() > index.sequence()) throw invalid("capture-scope-watermark");
            var current = index.endpoint(endpointId());
            if (current == null || current.activeTransaction() != null) throw invalid("current-owner");
            var after = forcedBaseline.receipt();
            boolean forced = current.receipt().equals(after);
            if (!forced && !current.receipt().equals(heldBefore)) throw invalid("current-head");
            FoodScatterRetainedSourceAuthority.requireCurrent(index, scatterOperation,
                    current.receipt(), forcedBaseline.image(), forcedBaseline.birth());
            var matches = projection.endpoints().stream().filter(e -> e.receipt().identity().endpointId().equals(endpointId())).toList();
            if (matches.size() != 1 || projection.births().stream().filter(e -> e.birth().identity().endpointId().equals(endpointId())).count() != 1
                    || projection.births().stream().noneMatch(e -> e.birth().equals(forcedBaseline.birth()))
                    || projection.cancellations().stream().anyMatch(e -> e.cancellation().identity().endpointId().equals(endpointId()))
                    || !projection.blockEntities().contains(new FoodEndpointSnapshot.Cell(heldBefore.identity().x(), heldBefore.identity().y(), heldBefore.identity().z())))
                throw invalid("actual-identity-birth");
            var actual = matches.getFirst();
            if (!FoodSourceScatterPlan.same(actual.image(), forcedBaseline.image())) throw invalid("actual-held-image");
            if (actual.receipt().equals(heldBefore)) {
                return forced && key.captureSequence() > installCuts.get(route) ? Match.WAIT : Match.HELD_BEFORE;
            }
            if (forced && actual.receipt().equals(after)) return Match.BASELINE;
            throw invalid("actual-head");
        }
    }
    private static IllegalStateException invalid(String reason) { return new IllegalStateException("SCATTER_SOURCE_PREFLIGHT_" + reason); }
}
