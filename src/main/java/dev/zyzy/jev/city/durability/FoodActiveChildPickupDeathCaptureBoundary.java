package dev.zyzy.jev.city.durability;

import java.util.Map;
import java.util.Objects;

/** Death final-cut domain. An earlier normal pickup cut is never its boundary.
 * This is a metadata gate only, not force, native-write or absence evidence. */
public record FoodActiveChildPickupDeathCaptureBoundary(Map<FoodEndpointSaveWitness.Route,Long> cuts) {
    public FoodActiveChildPickupDeathCaptureBoundary {
        Objects.requireNonNull(cuts);
        for(var entry:cuts.entrySet())if(entry.getKey()==null||entry.getValue()==null||entry.getValue()<0
                ||!entry.getKey().storageType().equals("entities"))throw new IllegalArgumentException("child-death-final-cut");
        cuts=Map.copyOf(cuts);
    }
    public static FoodActiveChildPickupDeathCaptureBoundary open(){return new FoodActiveChildPickupDeathCaptureBoundary(Map.of());}
    public FoodActiveChildPickupDeathCaptureBoundary close(Map<FoodEndpointSaveWitness.Route,Long> actualCuts){
        if(!cuts.isEmpty()||actualCuts==null||actualCuts.isEmpty())throw new IllegalStateException("child-death-final-cut-already-closed-or-empty");
        return new FoodActiveChildPickupDeathCaptureBoundary(actualCuts);
    }
    public boolean permits(FoodScatterSaveEvidence.CaptureKey original){
        Objects.requireNonNull(original);
        return cuts.isEmpty()||original.captureSequence()<=cuts.getOrDefault(original.route(),-1L);
    }
}
