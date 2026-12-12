package dev.zyzy.jev.city;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** Bounded received knowledge, not a live inventory ledger. Owned by the server thread. */
public final class CityFoodReportBook {
    public static final int CAPACITY = 128;
    public static final long REPORT_TTL = 1200;
    public static final long PERMIT_TTL = 900;

    public record Scope(UUID city, UUID leader, UUID world, String boundary) {
        public Scope {
            Objects.requireNonNull(city);
            Objects.requireNonNull(leader);
            Objects.requireNonNull(world);
            Objects.requireNonNull(boundary);
        }
    }

    public record Report(Scope scope, UUID source, long observedTick, long receivedTick,
                         long expiresTick, boolean adult, int consumableCarrots, boolean pending,
                         int x, int y, int z, int consumableFoodPortions) {
        public Report(Scope scope, UUID source, long observedTick, long receivedTick, long expiresTick,
                      boolean adult, int consumableCarrots, boolean pending, int x, int y, int z) {
            this(scope,source,observedTick,receivedTick,expiresTick,adult,consumableCarrots,pending,x,y,z,consumableCarrots);
        }
    }

    public record Site(int x, int y, int z) { }

    public enum Basis { COMPLETE_CITY, LOCAL_WORKER }

    /** A local observation is not a city reserve estimate; only complete facts use the old thresholds. */
    public static Basis farmBasis(CityFoodDemand demand, boolean previousReplenishing,
                                  boolean completeSources, boolean visibleWorkerKnown) {
        if (demand == null || !visibleWorkerKnown) return null;
        if (!demand.complete()) return Basis.LOCAL_WORKER;
        return completeSources && demand.nextReplenishing(previousReplenishing) ? Basis.COMPLETE_CITY : null;
    }

    private final Scope scope;
    private final Map<UUID, Report> reports = new HashMap<>();
    private long revision;

    public CityFoodReportBook(Scope scope) { this.scope = Objects.requireNonNull(scope); }

    /** Rejected messages never evict a source, advance the revision, or refresh its deadline. */
    public boolean accept(Report report, long now, Set<UUID> livingMembers) {
        if (report == null || livingMembers == null || now < 0 || report.source() == null
                || !scope.equals(report.scope()) || !livingMembers.contains(report.source())
                || report.consumableCarrots() < 0 || report.consumableCarrots() > 512
                || report.consumableFoodPortions() < report.consumableCarrots() || report.consumableFoodPortions() > 512
                || !report.adult() && report.pending()
                || report.observedTick() < 0 || report.observedTick() > Long.MAX_VALUE - REPORT_TTL
                || report.receivedTick() < report.observedTick() || report.receivedTick() > now
                || report.expiresTick() != report.observedTick() + REPORT_TTL
                || now >= report.expiresTick()) return false;
        Report previous = reports.get(report.source());
        if (previous != null && report.observedTick() <= previous.observedTick()) return false;
        if (previous == null && reports.size() >= CAPACITY) return false;
        reports.put(report.source(), report);
        revision++;
        return true;
    }

    /** Reading cannot extend a report or remove an expired source. */
    public Report latest(UUID source, long now) {
        Report report = reports.get(source);
        return report != null && now >= report.receivedTick() && now < report.expiresTick() ? report : null;
    }

    public void discard(UUID source) {
        if (reports.remove(source) != null) revision++;
    }

    public int size() { return reports.size(); }
    public long revision() { return revision; }
    public Scope scope() { return scope; }

    /** One bounded authorization, independent of persistent replenishment flags or model output. */
    public static final class Permit {
        private final Scope scope;
        private final UUID worker;
        private final Site crop;
        private final Site barrel;
        private final long issuedTick;
        private final long expiresTick;
        private final long reportRevision;
        private final Basis basis;
        private final UUID id = UUID.randomUUID();
        private boolean consumed;
        private boolean revoked;

        public Permit(Scope scope, UUID worker, Site crop, Site barrel, long issuedTick, long expiresTick) {
            this(scope, worker, crop, barrel, issuedTick, expiresTick, 0);
        }

        public Permit(Scope scope, UUID worker, Site crop, Site barrel, long issuedTick, long expiresTick,
                      long reportRevision) {
            this(scope,worker,crop,barrel,issuedTick,expiresTick,reportRevision,Basis.COMPLETE_CITY);
        }

        public Permit(Scope scope, UUID worker, Site crop, Site barrel, long issuedTick, long expiresTick,
                      long reportRevision, Basis basis) {
            this.scope = Objects.requireNonNull(scope);
            this.worker = Objects.requireNonNull(worker);
            this.crop = Objects.requireNonNull(crop);
            this.barrel = Objects.requireNonNull(barrel);
            if (reportRevision < 0 || issuedTick < 0 || issuedTick > Long.MAX_VALUE - PERMIT_TTL
                    || expiresTick <= issuedTick || expiresTick > issuedTick + PERMIT_TTL)
                throw new IllegalArgumentException("permit-deadline");
            this.issuedTick = issuedTick;
            this.expiresTick = expiresTick;
            this.reportRevision = reportRevision;
            this.basis = Objects.requireNonNull(basis);
        }

        /** Local permits keep their original local scope even when city-wide facts later become complete. */
        public boolean knowledgeValid(CityFoodDemand demand, boolean previousReplenishing,
                                      boolean completeSources, boolean visibleWorkerKnown) {
            if(revoked || consumed || !visibleWorkerKnown)return false;
            if(basis==Basis.LOCAL_WORKER)return true;
            return demand!=null && demand.complete() && completeSources && demand.nextReplenishing(previousReplenishing);
        }

        public boolean matches(Scope scope, UUID worker, Site crop, Site barrel, long now) {
            return !revoked && !consumed && this.scope.equals(scope) && this.worker.equals(worker)
                    && this.crop.equals(crop) && this.barrel.equals(barrel)
                    && now >= issuedTick && now < expiresTick;
        }

        public boolean consume(Scope scope, UUID worker, Site crop, Site barrel, long now) {
            if (!matches(scope, worker, crop, barrel, now)) return false;
            consumed = true;
            return true;
        }

        public void revoke() { revoked = true; }
        public long expiresTick() { return expiresTick; }
        public long issuedTick() { return issuedTick; }
        public long reportRevision() { return reportRevision; }
        public Basis basis() { return basis; }
        public UUID id() { return id; }
    }
}
