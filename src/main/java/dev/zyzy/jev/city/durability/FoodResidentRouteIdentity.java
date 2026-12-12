package dev.zyzy.jev.city.durability;

import java.util.Arrays;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.nbt.NbtCompound;

/** Exclusive native identity evidence: an existing birth, or explicit original legacy provenance. */
public final class FoodResidentRouteIdentity {
    private FoodResidentRouteIdentity(){}
    public static void requireScope(FoodEndpointBirth birth,FoodLegacyResidentRouteOrigin legacy,FoodEndpointReceipt receipt){
        if((birth==null)==(legacy==null)||receipt==null||receipt.identity().kind()!=FoodEndpointReceipt.Kind.RESIDENT
                ||!identity(birth,legacy).equals(receipt.identity())||!journalId(birth,legacy).equals(receipt.journalId()))throw invalid();
    }
    public static FoodEndpointReceipt.Identity identity(FoodEndpointBirth birth,FoodLegacyResidentRouteOrigin legacy){
        if((birth==null)==(legacy==null))throw invalid();return birth!=null?birth.identity():legacy.identity();
    }
    public static UUID journalId(FoodEndpointBirth birth,FoodLegacyResidentRouteOrigin legacy){
        if((birth==null)==(legacy==null))throw invalid();return birth!=null?birth.journalId():legacy.journalId();
    }
    public static boolean same(FoodEndpointBirth a,FoodLegacyResidentRouteOrigin la,FoodEndpointBirth b,FoodLegacyResidentRouteOrigin lb){
        return Objects.equals(a,b)&&Objects.equals(la,lb);
    }
    public static void require(FoodEndpointBirth birth,FoodLegacyResidentRouteOrigin legacy,FoodEndpointReceipt receipt,UUID root){
        requireScope(birth,legacy,receipt);if(!receipt.identity().endpointId().equals(root))throw invalid();
    }
    public static long requiredSequence(FoodEndpointBirth birth,FoodLegacyResidentRouteOrigin legacy){
        identity(birth,legacy);return birth!=null?birth.requiredWalSequence():legacy.requiredWalSequence();
    }
    public static void requireNativeIdentity(NbtCompound node,FoodEndpointBirth birth,FoodLegacyResidentRouteOrigin legacy,FoodEndpointReceipt receipt){
        requireNativeIdentity(birth,legacy,receipt,node);
    }
    public static void requireNativeIdentity(FoodEndpointBirth birth,FoodLegacyResidentRouteOrigin legacy,FoodEndpointReceipt receipt,NbtCompound node){
        requireScope(birth,legacy,receipt);
        if(node==null||!node.containsUuid("UUID")||!receipt.identity().endpointId().equals(node.getUuid("UUID"))
                ||!node.contains("id",8)||!"minecraft:villager".equals(node.getString("id"))||node.contains("Passengers")
                ||node.contains(FoodBirthCancellation.TAG)||!receipt.equals(FoodEndpointReceipt.fromNbt(node.get(FoodEndpointReceipt.TAG))))throw invalid();
        if(birth!=null){if(!birth.equals(FoodEndpointBirth.fromNbt(node.get(FoodEndpointBirth.TAG))))throw invalid();}
        else if(node.contains(FoodEndpointBirth.TAG))throw invalid();
    }
    public static void requireProjection(FoodEndpointBirth birth,FoodLegacyResidentRouteOrigin legacy,FoodEndpointReceipt receipt,
            FoodEndpointSnapshot.Projection projection,FoodInventoryImage image){
        requireScope(birth,legacy,receipt);
        if(projection==null||image==null||image.size()!=8)throw invalid();
        UUID target=receipt.identity().endpointId();
        var endpoints=projection.endpoints().stream().filter(e->e.receipt().identity().endpointId().equals(target)).toList();
        var births=projection.births().stream().filter(e->e.birth().identity().endpointId().equals(target)).toList();
        if(endpoints.size()!=1||!receipt.equals(endpoints.getFirst().receipt())
                ||!Arrays.equals(image.bytes(),endpoints.getFirst().image().bytes())
                ||projection.cancellations().stream().anyMatch(e->e.cancellation().identity().endpointId().equals(target)))throw invalid();
        if(birth!=null){if(births.size()!=1||!birth.equals(births.getFirst().birth())
                ||!Arrays.equals(image.bytes(),births.getFirst().image().bytes()))throw invalid();}
        else if(!births.isEmpty())throw invalid();
    }
    private static IllegalArgumentException invalid(){return new IllegalArgumentException("food-resident-route-identity-invalid");}
}
