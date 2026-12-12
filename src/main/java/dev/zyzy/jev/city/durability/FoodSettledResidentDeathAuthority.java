package dev.zyzy.jev.city.durability;

import java.util.*;

/** Narrow current-head authority for independent resident death. A BASELINE is
 * metadata descended from an actual sealed financial parent, never a transfer.
 * This lookup grants neither mutation nor native save permission. */
public final class FoodSettledResidentDeathAuthority {
    private FoodSettledResidentDeathAuthority() { }

    public record Authority(FoodEndpointReceipt receipt, FoodInventoryImage image,
            FoodEndpointRouteHead routeHead, FoodSealedFinancialParent sealedAncestor) { }

    public static Optional<Authority> resolve(FoodTransactionJournalIndex index,
            FoodEndpointReceipt receipt, FoodInventoryImage actualImage) {
        if (index == null || receipt == null || actualImage == null || actualImage.size() != 8
                || receipt.identity().kind() != FoodEndpointReceipt.Kind.RESIDENT
                || !index.journalId().equals(receipt.journalId())) return Optional.empty();
        UUID id = receipt.identity().endpointId();
        var current = index.endpoint(id); var route = index.routeHead(id); var born = index.birth(id);
        if (current == null || current.activeTransaction() != null || !current.receipt().equals(receipt)
                || route == null || !route.rootUuid().equals(id)
                || !route.route().dimension().equals(receipt.identity().dimension())
                || !"entities".equals(route.route().storageType()) || route.requiredWalSequence() > index.sequence()
                || index.childPickupTargetLocked(id) || index.childReproofTargetLocked(id)
                || index.death(id) != null || index.childPickupDeathForTarget(id) != null || index.migrationActive(id) || index.markerRetirementActive(id)
                || index.cleanupPlan(id) != null) return Optional.empty();
        var birth = route.birth(); var legacy = route.legacyOrigin();
        if (birth != null) {
            if (legacy != null || born == null || !born.birth().equals(birth)
                    || !birth.identity().equals(receipt.identity()) || !birth.journalId().equals(index.journalId())
                    || index.birthExact(birth) == null || index.birthAbandoned(birth) || index.birthReleased(birth)) return Optional.empty();
        } else if (legacy == null || born != null || !legacy.identity().equals(receipt.identity())
                || !legacy.journalId().equals(index.journalId())) return Optional.empty();
        var migration = index.migration(id);
        if (migration != null && !index.markerRetired(migration.plan().marker())) return Optional.empty();
        if (receipt.phase() == FoodEndpointReceipt.Phase.APPLIED) {
            if (!current.historical()) return Optional.empty();
            var match = index.validateSnapshot(receipt, actualImage);
            if (match == FoodTransactionJournalIndex.SnapshotMatch.CONFLICT
                    || match == FoodTransactionJournalIndex.SnapshotMatch.UNKNOWN) return Optional.empty();
            return FoodSealedFinancialParent.resolve(index, receipt)
                    .map(parent -> new Authority(receipt, actualImage, route, parent));
        }
        if (receipt.phase() != FoodEndpointReceipt.Phase.BASELINE || birth == null
                || !same(current.image(), actualImage) || !receipt.imageHash().equals(actualImage.digest())) return Optional.empty();
        var latest = index.knownHeads().get(receipt.headHash());
        if (latest == null || !latest.receipt().equals(receipt) || !same(latest.image(), actualImage)) return Optional.empty();
        return sealedAncestor(index, receipt).map(p -> new Authority(receipt, actualImage, route, p));
    }

    /** Provenance only for an already forced death plan; this does not establish
     * that the supplied predecessor is still a free current endpoint. */
    public static Optional<FoodSealedFinancialParent> sealedAncestor(
            FoodTransactionJournalIndex index, FoodEndpointReceipt receipt) {
        if (index == null || receipt == null || !index.journalId().equals(receipt.journalId())
                || receipt.identity().kind() != FoodEndpointReceipt.Kind.RESIDENT) return Optional.empty();
        var known = index.knownHeads().get(receipt.headHash());
        if (known == null || !known.receipt().equals(receipt)) return Optional.empty();
        var ancestor = receipt; var visited = new HashSet<String>();
        while (ancestor.phase() == FoodEndpointReceipt.Phase.BASELINE) {
            if (!visited.add(ancestor.headHash()) || visited.size() > index.knownHeads().size()) return Optional.empty();
            var prior = index.knownHeads().get(ancestor.parentHash());
            if (prior == null || !ancestor.isSuccessorOf(prior.receipt())
                    || !prior.receipt().journalId().equals(index.journalId())
                    || !prior.receipt().identity().equals(receipt.identity())) return Optional.empty();
            ancestor = prior.receipt();
        }
        return FoodSealedFinancialParent.resolve(index, ancestor);
    }

    public static Authority require(FoodTransactionJournalIndex index,
            FoodEndpointReceipt receipt, FoodInventoryImage actualImage) {
        return resolve(index, receipt, actualImage).orElseThrow(() ->
                new IllegalArgumentException("food-settled-resident-death-current-authority-invalid"));
    }

    private static boolean same(FoodInventoryImage a, FoodInventoryImage b) {
        return a != null && b != null && Arrays.equals(a.bytes(), b.bytes());
    }
}
