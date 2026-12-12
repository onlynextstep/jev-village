package dev.zyzy.jev.city.durability;

import java.io.IOException;
import java.util.Arrays;
import java.util.UUID;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;

/** Original native bytes for a settled transfer's new-boot obligations. This
 * validates facts only: the owner must separately force the exact capture claim,
 * obtain the actual worker write/force/sync and fence, and retain both leases.
 * No journal image is used to recreate a live entity or inventory. */
public final class FoodScatterChildReproofCapture {
    private FoodScatterChildReproofCapture() { }

    public static FoodEndpointSnapshot.Projection validate(FoodTransactionJournalIndex index,
            FoodScatterChildReproofRecords.Context context, FoodScatterChildReproofRecords.Role role,
            FoodScatterSaveEvidence.CaptureKey key, byte[] raw, FoodScatterGroupProjection.Scope scope) {
        if(index==null||context==null||role==null||key==null||scope==null)throw invalid();
        index.requireChildReproofContext(context);
        var pickup=index.childPickup(context.transactionId());
        var route=role==FoodScatterChildReproofRecords.Role.SOURCE_ABSENCE
                ?pickup.plan().sourceRoute():context.targetRoute();
        if(!route.equals(key.route())||key.forcedJournalSequence()<index.ownerOpenSequence()
                ||key.forcedJournalSequence()>index.sequence())throw invalid();
        var projection=FoodScatterChildPickupPlan.projection(key,raw,scope);
        // Registering every original child is essential: dropping a terminal
        // member from this scope would turn its stale tag into an unknown item.
        var latest=FoodScatterChildAuthorityProjection.freeze(index);
        var registered=latest.registeredScope();
        if(!scope.members().keySet().equals(registered.members().keySet()))throw invalid();
        for(var id:registered.members().keySet()) {
            var expected=registered.member(id);var member=scope.member(id);
            if(!member.provisionalOrigin().equals(expected.provisionalOrigin())
                    ||!java.util.Objects.equals(member.finalOrigin(),expected.finalOrigin())
                    ||!java.util.Objects.equals(member.finalReceipt(),expected.finalReceipt())
                    ||!Arrays.equals(member.image().bytes(),expected.image().bytes()))throw invalid();
        }
        latest.requireSealedRoute(index,route,projection);
        if(projection.entities().contains(pickup.plan().sourceUuid()))throw invalid();

        // A shared-route source negative is also the actual current target raw.
        if(context.targetRoute().equals(route)) {
            if(context.targetMode()==FoodScatterChildReproofRecords.TargetMode.SEALED_DEATH_NEGATIVE) {
                if(projection.entities().contains(pickup.plan().targetUuid()))throw invalid();
            } else {
                if(key.kind()!=OrderedSaveAdmission.Kind.SNAPSHOT)throw invalid();
                var endpoint=projection.endpoints().stream().filter(e->e.receipt().identity().endpointId()
                        .equals(pickup.plan().targetUuid())).findFirst().orElseThrow(FoodScatterChildReproofCapture::invalid);
                if(!endpoint.receipt().equals(context.targetReceipt())
                        ||!Arrays.equals(endpoint.image().bytes(),context.targetImage().bytes())
                        ||projection.births().stream().noneMatch(b->b.birth().equals(context.targetBirth()))
                        ||projection.cancellations().stream().anyMatch(c->c.cancellation().identity().endpointId()
                                .equals(pickup.plan().targetUuid())))throw invalid();
                requireLiveRoot(raw,pickup.plan().targetUuid());
            }
        }
        return projection;
    }

    private static void requireLiveRoot(byte[] raw, UUID uuid) {
        final NbtCompound root;
        try { root=FoodSaveAdmissionBridge.decode(raw); }
        catch(IOException malformed) { throw invalid(); }
        if(!(root.get("Entities") instanceof NbtList list)||list.getHeldType()!=10)throw invalid();
        NbtCompound found=null;
        for(var value:list) {
            var n=(NbtCompound)value;
            if(!n.containsUuid("UUID")||!uuid.equals(n.getUuid("UUID")))continue;
            if(found!=null||!"minecraft:villager".equals(n.getString("id"))
                    ||n.contains("Passengers"))throw invalid();
            found=n;
        }
        if(found==null||!found.contains("Health",5)||!Float.isFinite(found.getFloat("Health"))
                ||found.getFloat("Health")<=0||!found.contains("DeathTime",2)
                ||found.getShort("DeathTime")!=0)throw invalid();
    }

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("food-scatter-child-reproof-native-capture-invalid");
    }
}
