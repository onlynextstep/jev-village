package dev.zyzy.jev.city.durability;

import java.util.Arrays;

/** Pure installation predicate. Caller separately verifies real WAL force, owner scope,
 * actual loaded object identity and selected existing lease before any mutation.
 * sameOriginalLiveObject means current authoritative world lookup, not a retained old reference.
 * expectedRoute is frozen when submitting the anchor, not recomputed from the reply candidate.
 */
public final class FoodAnchorInstallPolicy {
    private FoodAnchorInstallPolicy() { }
    public enum Result { READY, ALREADY_INSTALLED, WAIT_IDENTITY, CONFLICT }

    public static Result evaluate(FoodEndpointAnchorRecord plan,FoodEndpointReceipt before,
                                  FoodEndpointReceipt actual,FoodInventoryImage actualImage,
                                  boolean sameOriginalLiveObject,FoodEndpointSaveWitness.Route expectedRoute,
                                  FoodEndpointSaveWitness.Route actualRoute) {
        // Legacy callers cannot assert an unobserved birth tag on a born plan.
        return evaluate(plan,before,actual,actualImage,sameOriginalLiveObject,expectedRoute,actualRoute,
                plan==null?null:plan.birth(),null);
    }
    public static Result evaluate(FoodEndpointAnchorRecord plan,FoodEndpointReceipt before,
                                  FoodEndpointReceipt actual,FoodInventoryImage actualImage,
                                  boolean sameOriginalLiveObject,FoodEndpointSaveWitness.Route expectedRoute,
                                  FoodEndpointSaveWitness.Route actualRoute,FoodEndpointBirth expectedBirth,
                                  FoodEndpointBirth actualBirth) {
        if(plan==null || actualImage==null || expectedRoute==null || actualRoute==null
                || !expectedRoute.equals(actualRoute))return Result.CONFLICT;
        var next=plan.receipt();var identity=next.identity();
        String type=identity.kind()==FoodEndpointReceipt.Kind.BARREL?"chunk":"entities";
        if(!expectedRoute.dimension().equals(identity.dimension()) || !expectedRoute.storageType().equals(type)
                || identity.kind()==FoodEndpointReceipt.Kind.BARREL
                   && (expectedRoute.chunkX()!=(identity.x()>>4) || expectedRoute.chunkZ()!=(identity.z()>>4))
                || !Arrays.equals(plan.image().bytes(),actualImage.bytes()))return Result.CONFLICT;
        if(next.phase()==FoodEndpointReceipt.Phase.ANCHOR) {
            if(before!=null)return Result.CONFLICT;
        } else if(next.phase()!=FoodEndpointReceipt.Phase.BASELINE || before==null
                || before.phase()==FoodEndpointReceipt.Phase.DESTROYED || before.phase()==FoodEndpointReceipt.Phase.SCATTERED
                || !next.isSuccessorOf(before))return Result.CONFLICT;

        if(!java.util.Objects.equals(plan.birth(),expectedBirth))return Result.CONFLICT;
        if(expectedBirth!=null) {
            if(actualBirth==null)return Result.WAIT_IDENTITY;
            if(!expectedBirth.equals(actualBirth))return Result.CONFLICT;
        } else if(actualBirth!=null)return Result.CONFLICT;

        if(next.equals(actual))return Result.ALREADY_INSTALLED;
        if(next.phase()==FoodEndpointReceipt.Phase.ANCHOR) {
            if(actual!=null)return Result.CONFLICT;
            // Null-tag reloaded/replaced barrels cannot prove the new asset/incarnation.
            return sameOriginalLiveObject || expectedBirth!=null?Result.READY:Result.WAIT_IDENTITY;
        }
        // BASELINE's image is the newly captured preimage, not the predecessor's historical balance.
        return before.equals(actual)?Result.READY:Result.CONFLICT;
    }
}
