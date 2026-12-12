package dev.zyzy.jev.city.durability;

/** Explicit development startup checkpoints, never an economic policy. */
public final class FoodSourceScatterStartupPause {
    private FoodSourceScatterStartupPause() { }
    public static String select(String requested, boolean foodFixtureEnabled,
            boolean scatterFixtureEnabled, String mapName) {
        // Preserve the existing pickup recovery option exactly.
        if ("RECOVER_APPLIED_BEFORE_APPLY".equals(requested)) return requested;
        if (!foodFixtureEnabled || !scatterFixtureEnabled || mapName == null
                || !mapName.startsWith("FoodTransaction-SourceScatter-")
                || mapName.length() == "FoodTransaction-SourceScatter-".length()) return "none";
        return "SCATTER_RECONCILE_BEFORE_SOURCE_AFTER".equals(requested)
                || "SCATTER_BLOCK_LOOT_CANCEL_BEFORE_NEGATIVE".equals(requested)
                || "CHILD_PICKUP_RECOVERY_BEFORE_BIND".equals(requested)
                || "CHILD_PICKUP_SOURCE_INTENT_BEFORE_FORCE".equals(requested)
                || "CHILD_PICKUP_DEATH_AFTER_PREPARED".equals(requested)
                || "CHILD_PICKUP_DEATH_SOURCE_MUTATED".equals(requested)
                || "CHILD_PICKUP_DEATH_DUAL_PROOFS_BEFORE_SEAL".equals(requested)
                ? requested : "none";
    }
}
