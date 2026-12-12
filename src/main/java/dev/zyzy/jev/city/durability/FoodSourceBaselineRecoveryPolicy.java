package dev.zyzy.jev.city.durability;

import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** A forced, unretired registration after a sealed source settlement, never new financial credit. */
public final class FoodSourceBaselineRecoveryPolicy {
    private FoodSourceBaselineRecoveryPolicy() {}
    public record Registration(FoodEndpointAnchorRecord plan, FoodEndpointReceipt parent,
            FoodEndpointSaveWitness.Route route, long sealedSequence) {
        public Registration {
            if(plan==null||parent==null||route==null||sealedSequence<1
                    ||plan.receipt().phase()!=FoodEndpointReceipt.Phase.BASELINE
                    ||plan.receipt().identity().kind()!=FoodEndpointReceipt.Kind.BARREL
                    ||!plan.receipt().isSuccessorOf(parent)||plan.receipt().requiredWalSequence()<=sealedSequence
                    ||!route.equals(sourceRoute(plan.receipt())))throw invalid();
        }
    }
    public static Optional<Registration> pending(FoodTransactionJournalIndex index, UUID sourceId) {
        if(index==null||sourceId==null)return Optional.empty();
        var current=index.endpoint(sourceId);
        if(current==null||current.activeTransaction()!=null||current.historical()
                ||current.receipt().phase()!=FoodEndpointReceipt.Phase.BASELINE)return Optional.empty();
        var parent=index.knownHeads().get(current.receipt().parentHash());
        if(parent==null||!parent.historical()||!current.receipt().isSuccessorOf(parent.receipt()))return Optional.empty();
        var registered=index.birth(sourceId);var birth=registered==null?null:registered.birth();long lastSeal=0;
        for(var death:index.deaths().values()) {
            var c=death.plan().activeParent();
            if(death.seal()==null||c==null||!c.sourceFinalReceipt().identity().endpointId().equals(sourceId))continue;
            if(!c.sourceFinalReceipt().identity().equals(current.receipt().identity())
                    ||!Objects.equals(c.sourceBirth(),birth)||!c.sourceRoute().equals(sourceRoute(current.receipt())))return Optional.empty();
            lastSeal=Math.max(lastSeal,death.seal().requiredWalSequence());
        }
        if(lastSeal==0||current.receipt().requiredWalSequence()<=lastSeal
                ||!index.journalId().equals(current.receipt().journalId()))return Optional.empty();
        return Optional.of(new Registration(new FoodEndpointAnchorRecord(current.receipt(),current.image(),birth),parent.receipt(),sourceRoute(current.receipt()),lastSeal));
    }
    private static FoodEndpointSaveWitness.Route sourceRoute(FoodEndpointReceipt receipt) {
        var id=receipt.identity();return new FoodEndpointSaveWitness.Route(id.dimension(),"chunk",id.x()>>4,id.z()>>4);
    }
    public static boolean isParentPrefix(Registration r,OrderedSaveAdmission.Capture capture) {
        var p=projection(capture);var nodes=p.endpoints().stream().filter(e->e.receipt().identity().endpointId().equals(r.plan().receipt().identity().endpointId())).toList();
        return nodes.size()==1&&r.parent().equals(nodes.getFirst().receipt());
    }
    public static void requireCapture(Registration r,OrderedSaveAdmission.Capture capture,boolean allowParent) {
        if(r==null||capture==null||capture.kind()==OrderedSaveAdmission.Kind.DELETION
                ||!r.route().equals(new FoodEndpointSaveWitness.Route(capture.owner().dimension(),capture.owner().storageType(),capture.chunk().x(),capture.chunk().z())))throw invalid();
        var p=projection(capture);var id=r.plan().receipt().identity().endpointId();
        var nodes=p.endpoints().stream().filter(e->e.receipt().identity().endpointId().equals(id)).toList();
        if(nodes.size()!=1||!Arrays.equals(nodes.getFirst().image().bytes(),r.plan().image().bytes())
                ||!(nodes.getFirst().receipt().equals(r.plan().receipt())||allowParent&&nodes.getFirst().receipt().equals(r.parent()))
                ||p.cancellations().stream().anyMatch(e->e.cancellation().identity().endpointId().equals(id)))throw invalid();
        var born=p.births().stream().filter(e->e.birth().identity().endpointId().equals(id)).toList();
        if(r.plan().birth()==null?!born.isEmpty():born.size()!=1||!r.plan().birth().equals(born.getFirst().birth())
                ||!Arrays.equals(born.getFirst().image().bytes(),r.plan().image().bytes()))throw invalid();
    }
    private static FoodEndpointSnapshot.Projection projection(OrderedSaveAdmission.Capture c) {
        return FoodEndpointSnapshot.capture(c.owner().dimension(),c.owner().storageType(),c.chunk().x(),c.chunk().z(),c.payload(),c.kind()==OrderedSaveAdmission.Kind.DELETION);
    }
    private static IllegalArgumentException invalid(){return new IllegalArgumentException("source-baseline-registration-invalid");}
}
