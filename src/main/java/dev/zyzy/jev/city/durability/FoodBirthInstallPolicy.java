package dev.zyzy.jev.city.durability;

import java.util.Arrays;

/** Pure metadata installation guard. The owner independently proves WAL force and the
 * current authoritative loaded object/existing quarantine lease. Never restores inventory. */
public final class FoodBirthInstallPolicy {
    private FoodBirthInstallPolicy() { }
    public enum Result { READY, ALREADY_INSTALLED, WAIT_IDENTITY, CONFLICT }
    public static Result evaluate(FoodEndpointBirthRecord plan,FoodEndpointBirth actualBirth,
                                  FoodEndpointReceipt actualReceipt,FoodInventoryImage actualImage,
                                  boolean sameOriginalLiveObject,FoodEndpointSaveWitness.Route frozenRoute,
                                  FoodEndpointSaveWitness.Route actualRoute) {
        if(plan==null || actualReceipt!=null || actualImage==null || frozenRoute==null || actualRoute==null
                || !frozenRoute.equals(actualRoute) || !Arrays.equals(plan.image().bytes(),actualImage.bytes()))return Result.CONFLICT;
        var identity=plan.birth().identity();String storage=identity.kind()==FoodEndpointReceipt.Kind.BARREL?"chunk":"entities";
        if(!identity.dimension().equals(frozenRoute.dimension()) || !storage.equals(frozenRoute.storageType())
                || identity.kind()==FoodEndpointReceipt.Kind.BARREL
                   && (frozenRoute.chunkX()!=(identity.x()>>4) || frozenRoute.chunkZ()!=(identity.z()>>4)))return Result.CONFLICT;
        if(actualBirth!=null)return actualBirth.equals(plan.birth())?Result.ALREADY_INSTALLED:Result.CONFLICT;
        return sameOriginalLiveObject?Result.READY:Result.WAIT_IDENTITY;
    }
}
