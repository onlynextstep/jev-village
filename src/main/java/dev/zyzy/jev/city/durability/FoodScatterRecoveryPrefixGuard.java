package dev.zyzy.jev.city.durability;

import java.util.Arrays;
import java.util.Objects;

/** Exact original financial children required before a fixed recovery prefix may drain. */
public final class FoodScatterRecoveryPrefixGuard {
    private FoodScatterRecoveryPrefixGuard() { }
    public static void validate(FoodSourceScatterPlan plan, FoodSourceScatterRecords.Reconcile reconcile,
            FoodEndpointSaveWitness.Route route, FoodEndpointSnapshot.Projection actual,
            boolean allowCancelledPersistedLoot, boolean requireFinal) {
        Objects.requireNonNull(plan); Objects.requireNonNull(reconcile); Objects.requireNonNull(actual);
        reconcile.requirePlan(plan);
        if (route == null || !"entities".equals(route.storageType())
                || plan.children().stream().noneMatch(child -> child.route().equals(route))) throw invalid("route");
        for (var child : plan.children()) {
            if (!child.route().equals(route)) continue;
            boolean retained = child.spawned() && reconcile.retained().contains(child.ledgerOrdinal());
            boolean cancelled = child.spawned() && allowCancelledPersistedLoot
                    && reconcile.cancelledPersistedLoot().contains(child.ledgerOrdinal());
            if (!retained && !cancelled) {
                if (actual.entities().contains(child.childUuid())) throw invalid("cancelled-destroyed-or-failed-revived");
                continue;
            }
            var item = actual.scatterItems().items().get(child.childUuid());
            if (!retained && item == null && !actual.entities().contains(child.childUuid())) continue;
            if (item == null || !Arrays.equals(item.image().bytes(), child.image().bytes())) throw invalid("retained-missing-or-image");
            boolean finalImage = item.isFinal() && item.origin().equals(child.finalOrigin())
                    && item.receipt().equals(child.finalReceipt());
            boolean provisional = item.origin().equals(child.provisionalOrigin()) && item.receipt() == null;
            if (!finalImage && (requireFinal || !provisional)) throw invalid("original-origin-or-receipt");
        }
    }
    private static IllegalStateException invalid(String token) {
        return new IllegalStateException("food-scatter-recovery-prefix-" + token);
    }
}
