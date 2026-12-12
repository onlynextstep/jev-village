package dev.zyzy.jev.city;

import dev.zyzy.jev.city.durability.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

/** Native correlation shared by the child owners; never constructs saved data. */
final class CityFoodScatterOwnerEvidence {
    private CityFoodScatterOwnerEvidence() { }
    static FoodEndpointSaveWitness.Route route(OrderedSaveAdmission.Capture c) {
        return new FoodEndpointSaveWitness.Route(c.owner().dimension(), c.owner().storageType(), c.chunk().x(), c.chunk().z());
    }
    static CompletableFuture<List<FoodScatterSaveEvidence.FenceCut>> cut(CityFoodTransactionService service,
            List<FoodEndpointSaveWitness.Route> routes, Consumer<Map<FoodEndpointSaveWitness.Route,Long>> publication) {
        var admission=service.scatterAdmission();
        var cuts=admission.fenceScatterCaptureCutsAndPublish(routes, values->{
            var map=new LinkedHashMap<FoodEndpointSaveWitness.Route,Long>();
            for(int i=0;i<routes.size();i++)map.put(routes.get(i),values.get(i).gateCaptureSequence());
            publication.accept(Map.copyOf(map));
        });
        return CompletableFuture.allOf(cuts.stream().map(c->c.completion().toCompletableFuture()).toArray(CompletableFuture[]::new)).thenApply(unused->{
            var result=new ArrayList<FoodScatterSaveEvidence.FenceCut>();
            for(int i=0;i<routes.size();i++){
                var c=cuts.get(i);var f=c.completion().toCompletableFuture().join();var route=routes.get(i);
                if(!f.session().equals(admission.status().session())||!f.dimension().equals(route.dimension())
                        ||!f.storageType().equals(route.storageType())||!Objects.equals(f.chunkX(),route.chunkX())||!Objects.equals(f.chunkZ(),route.chunkZ()))
                    throw new IllegalStateException("food-child-owner-native-fence-scope");
                result.add(new FoodScatterSaveEvidence.FenceCut(f.session(),f.workerGeneration(),route,f.epoch(),f.submissionSequence(),c.gateCaptureSequence()));
            }
            return List.copyOf(result);
        });
    }
    static FoodScatterAdmissionScope.PendingCapture exactCapture(FoodScatterAdmissionScope scope, FoodEndpointSaveWitness.Candidate candidate) {
        var stamp=candidate.submitted().admissionCapture();if(stamp==null)return null;
        var observed=scope.captureFor(stamp.owner().session(),stamp.captureSequence(),candidate.target().route(),candidate.actualSnapshot().bytes()).orElse(null);
        if(observed==null)return null;var key=observed.key();
        if(!stamp.transaction().equals(observed.capture().transaction())||!stamp.owner().dimension().equals(key.route().dimension())
                ||!stamp.owner().storageType().equals(key.route().storageType())||stamp.chunk().x()!=key.route().chunkX()||stamp.chunk().z()!=key.route().chunkZ()
                ||stamp.kind()!=key.kind()||stamp.byteLength()!=key.byteLength()||!stamp.admissionDigest().equals(key.admissionDigest())
                ||!stamp.snapshotDigest().equals(key.snapshotDigest())||!key.snapshotDigest().equals(candidate.submitted().snapshotDigest()))return null;
        return observed;
    }
    static FoodScatterSaveEvidence.PositiveCapture proof(FoodScatterAdmissionScope scope, FoodEndpointSaveWitness.Candidate candidate) {
        var observed=exactCapture(scope,candidate);
        if(observed==null)throw new IllegalStateException("food-child-owner-original-capture-missing");
        return new FoodScatterSaveEvidence.PositiveCapture(candidate.ownerSession(),candidate.watchId(),observed.key(),candidate.writeEpoch(),candidate.syncEpoch());
    }
    static FoodScatterSaveEvidence.FenceCut findFence(List<FoodScatterSaveEvidence.FenceCut> fences, FoodEndpointSaveWitness.Route route) {
        return fences.stream().filter(f->f.route().equals(route)).findFirst().orElseThrow(()->new IllegalStateException("food-child-owner-route-fence-missing"));
    }
}
