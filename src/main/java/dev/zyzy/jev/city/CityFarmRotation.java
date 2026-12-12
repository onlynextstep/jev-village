package dev.zyzy.jev.city;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.HashMap;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

/** Server-thread planning cursor. No world, entity, inventory or persistent asset references. */
public final class CityFarmRotation {
    public static final int MAX_CANDIDATES = 8;
    public static final int MAX_CHECKS = 64;
    public record Choice(UUID worker, long plot, long barrel) { }
    private UUID city;
    private long epoch;
    private long sequence;
    private final HashMap<UUID,Long> servedWorkers=new HashMap<>();
    private final HashMap<Long,Long> servedPlots=new HashMap<>();
    private List<UUID> previousWorkers = List.of();
    private List<Long> previousPlots = List.of(), previousBarrels = List.of();
    private int offset;
    private int lastChecks;

    public void bind(UUID city, long epoch) {
        if (!city.equals(this.city) || epoch != this.epoch) {
            this.city = city; this.epoch = epoch;
            sequence=0;servedWorkers.clear();servedPlots.clear();offset = 0;
            previousWorkers = List.of(); previousPlots = List.of(); previousBarrels = List.of();
        }
    }

    public List<Choice> capture(List<UUID> workers, List<Long> plots, List<Long> barrels,
                                Predicate<Choice> eligible) {
        lastChecks = 0;
        if (workers.size() > 128 || plots.size() > 32 || barrels.size() > 8)
            throw new IllegalArgumentException("city-farm-registry-capacity");
        if (!workers.equals(previousWorkers) || !plots.equals(previousPlots) || !barrels.equals(previousBarrels)) {
            previousWorkers = List.copyOf(workers); previousPlots = List.copyOf(plots);
            previousBarrels = List.copyOf(barrels); offset = 0;
            servedWorkers.keySet().retainAll(workers);servedPlots.keySet().retainAll(plots);
        }
        if (workers.isEmpty() || plots.isEmpty() || barrels.isEmpty()) return List.of();
        int total = Math.multiplyExact(Math.multiplyExact(workers.size(), plots.size()), barrels.size());
        var eligibleChoices = new ArrayList<Choice>();
        // Workers vary fastest: a dense plot cannot monopolize the candidate list.
        for (int scanned = 0; scanned < Math.min(MAX_CHECKS, total); scanned++) {
            int position = offset; offset = (offset + 1) % total;
            UUID worker = workers.get(position % workers.size());
            int rest = position / workers.size();
            long plot = plots.get(rest % plots.size());
            long barrel = barrels.get(rest / plots.size());
            var choice = new Choice(worker, plot, barrel);
            lastChecks++;
            if (!eligible.test(choice)) continue;
            eligibleChoices.add(choice);
        }
        // Acceptance never resets the independent scan. Rank the finite window by
        // least recently accepted worker, then plot, before resolving shared plots.
        eligibleChoices.sort(Comparator.comparingLong((Choice c)->servedWorkers.getOrDefault(c.worker(),0L))
                .thenComparingLong(c->servedPlots.getOrDefault(c.plot(),0L)));
        var choices = new ArrayList<Choice>();
        var usedWorkers = new HashSet<UUID>(); var usedPlots = new HashSet<Long>();
        for(var choice:eligibleChoices) {
            if(usedWorkers.contains(choice.worker())||usedPlots.contains(choice.plot()))continue;
            choices.add(choice);usedWorkers.add(choice.worker());usedPlots.add(choice.plot());
            if (choices.size() == MAX_CANDIDATES) break;
        }
        return List.copyOf(choices);
    }

    /** Advance preference only after Java accepts an order; old replies cannot consume a turn. */
    public void accepted(UUID worker, long plot) {
        servedWorkers.put(worker,++sequence);servedPlots.put(plot,sequence);
    }

    public int lastChecks() { return lastChecks; }

}
