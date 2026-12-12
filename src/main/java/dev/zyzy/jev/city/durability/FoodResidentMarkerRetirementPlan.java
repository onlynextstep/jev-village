package dev.zyzy.jev.city.durability;

import java.util.Arrays;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.RegistryWrapper;

/** Forced metadata-only intent. It grants neither a save proof nor permission to change inventory. */
public record FoodResidentMarkerRetirementPlan(FoodEndpointRouteHead routeHead, FoodEndpointBirth birth,
        FoodEndpointReceipt receipt, FoodInventoryImage currentImage, FoodResidentMigrationMarker marker,
        UUID operationId, long requiredWalSequence, FoodLegacyResidentRouteOrigin legacyOrigin) {
    public FoodResidentMarkerRetirementPlan(FoodEndpointRouteHead routeHead,FoodEndpointBirth birth,FoodEndpointReceipt receipt,FoodInventoryImage currentImage,
            FoodResidentMigrationMarker marker,UUID operationId,long requiredWalSequence){this(routeHead,birth,receipt,currentImage,marker,operationId,requiredWalSequence,null);}
    public FoodResidentMarkerRetirementPlan {
        FoodResidentRouteIdentity.requireScope(birth,legacyOrigin,receipt);
        if(routeHead==null||receipt==null||currentImage==null||marker==null||operationId==null
                ||!FoodResidentRouteIdentity.same(routeHead.birth(),routeHead.legacyOrigin(),birth,legacyOrigin)||!FoodResidentRouteIdentity.same(marker.birth(),marker.legacyOrigin(),birth,legacyOrigin)||!marker.receipt().equals(receipt)
                ||!receipt.identity().equals(FoodResidentRouteIdentity.identity(birth,legacyOrigin))||!receipt.journalId().equals(FoodResidentRouteIdentity.journalId(birth,legacyOrigin))
                ||!routeHead.rootUuid().equals(marker.rootUuid())||!routeHead.operationId().equals(marker.operationId())
                ||routeHead.epoch()!=marker.epoch()||currentImage.size()!=8||operationId.equals(marker.operationId())
                ||requiredWalSequence<=routeHead.requiredWalSequence()||requiredWalSequence<=receipt.requiredWalSequence())
            throw invalid();
    }
    public byte[] encode(){var n=new NbtCompound();n.putInt("schema",legacyOrigin==null?1:2);n.putByteArray("routeHead",routeHead.encode());
        if(birth!=null)n.put("birth",birth.toNbt());else n.put("legacyOrigin",legacyOrigin.toNbt());n.put("receipt",receipt.toNbt());n.putByteArray("currentImage",currentImage.bytes());
        n.put("marker",marker.toNbt());n.putUuid("operation",operationId);n.putLong("requiredWalSequence",requiredWalSequence);
        return FoodInventoryImage.canonicalBytes(n,FoodTransactionWal.MAX_PAYLOAD_BYTES);}
    public String headHash(){return FoodResidentMigrationPlan.digest(encode());}
    public static FoodResidentMarkerRetirementPlan decode(byte[] bytes,RegistryWrapper.WrapperLookup lookup){
        if(bytes==null||lookup==null)throw invalid();byte[] owned=bytes.clone();var n=FoodInventoryImage.readCanonical(owned,FoodTransactionWal.MAX_PAYLOAD_BYTES);
        FoodResidentMigrationPlan.exact(n,Set.of("schema","routeHead",n.getInt("schema")==2?"legacyOrigin":"birth","receipt","currentImage","marker","operation","requiredWalSequence"),n.getInt("schema"));
        if(!n.contains("routeHead",7)||!n.contains(n.getInt("schema")==1?"birth":"legacyOrigin",10)||!n.contains("receipt",10)||!n.contains("currentImage",7)
                ||!n.contains("marker",10)||!FoodResidentMigrationPlan.uuid(n,"operation")||!n.contains("requiredWalSequence",4))throw invalid();
        var image=FoodInventoryImage.fromBytes(n.getByteArray("currentImage"));image.decodeStacks(lookup);
        var legacy=n.getInt("schema")==2?FoodLegacyResidentRouteOrigin.fromNbt(n.get("legacyOrigin")):null;
        if(legacy!=null)legacy.image().decodeStacks(lookup);
        var result=new FoodResidentMarkerRetirementPlan(FoodEndpointRouteHead.decode(n.getByteArray("routeHead"),lookup),
                legacy==null?FoodEndpointBirth.fromNbt(n.get("birth")):null,FoodEndpointReceipt.fromNbt(n.get("receipt")),image,
                FoodResidentMigrationMarker.fromNbt(n.get("marker")),n.getUuid("operation"),n.getLong("requiredWalSequence"),legacy);
        if(!Arrays.equals(owned,result.encode()))throw invalid();return result;
    }
    private static IllegalArgumentException invalid(){return new IllegalArgumentException("food-marker-retirement-plan-invalid");}
}
