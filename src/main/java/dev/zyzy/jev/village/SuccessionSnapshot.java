package dev.zyzy.jev.village;

import java.util.*;

/** Public institutional facts only. Candidate aliases never imply willingness. */
public record SuccessionSnapshot(UUID city, UUID vacancy, UUID formerLeader, long charterVersion,
                                 long pointVersion, long tick, List<String> candidates, List<String> recentResults) {
    public SuccessionSnapshot {
        Objects.requireNonNull(city);Objects.requireNonNull(vacancy);Objects.requireNonNull(formerLeader);
        candidates=List.copyOf(candidates);recentResults=List.copyOf(recentResults);
        if(charterVersion<1||pointVersion<1||tick<0||candidates.size()>128||recentResults.size()>8)
            throw new IllegalArgumentException("succession-snapshot-invalid");
        for(int i=0;i<candidates.size();i++)if(!candidates.get(i).equals("n"+i))throw new IllegalArgumentException("succession-alias-invalid");
        if(recentResults.stream().anyMatch(s->s.length()>160))throw new IllegalArgumentException("succession-result-invalid");
    }
}
