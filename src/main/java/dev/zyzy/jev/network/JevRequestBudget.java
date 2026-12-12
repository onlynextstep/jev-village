package dev.zyzy.jev.network;

/** New runs default to unlimited. A stored finite ledger remains a separate saved authorization. */
final class JevRequestBudget {
    private JevRequestBudget() {}
    static int parse(String configured) {
        if (configured == null || configured.isBlank() || configured.trim().equalsIgnoreCase("unlimited")) return 0;
        try {
            int budget = Integer.parseInt(configured.trim());
            if (budget >= 0 && budget <= JevScheduler.MAX_REQUEST_BUDGET) return budget;
        } catch (NumberFormatException ignored) { }
        throw new IllegalArgumentException("Invalid Jev request count configuration");
    }
}
