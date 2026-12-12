package dev.zyzy.jev.city.durability;
import java.util.Arrays;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.RegistryWrapper;

/** Source settlement's exact native positive claim, independent from target death absence. */
public record FoodActiveResidentDeathSourceSaved(String planHash,UUID operationId,FoodEndpointReceipt sourceReceipt,
        FoodInventoryImage currentImage,FoodDeathSaveEvidence.PositiveProof positive,FoodDeathSaveEvidence.FenceProof fence,
        long gateCaptureCut,byte[] nativeChunk,String parentHash,long requiredWalSequence,long captureSequence){
    public FoodActiveResidentDeathSourceSaved(String p,UUID o,FoodEndpointReceipt r,FoodInventoryImage i,FoodDeathSaveEvidence.PositiveProof v,FoodDeathSaveEvidence.FenceProof f,long c,byte[] b,String h,long q){this(p,o,r,i,v,f,c,b,h,q,c);}
    public FoodActiveResidentDeathSourceSaved {
        if(!FoodResidentMigrationMarker.hash(planHash)||operationId==null||sourceReceipt==null||currentImage==null||currentImage.size()!=27||positive==null||fence==null||captureSequence<1||gateCaptureCut<captureSequence||nativeChunk==null||!FoodResidentMigrationMarker.hash(parentHash)||requiredWalSequence<1||!"chunk".equals(positive.route().storageType())||!positive.route().equals(fence.route()))throw invalid();
        nativeChunk=nativeChunk.clone();if(!positive.snapshotDigest().equals(FoodResidentMigrationPlan.digest(nativeChunk)))throw invalid();
        var p=FoodEndpointSnapshot.capture(positive.route().dimension(),positive.route().storageType(),positive.route().chunkX(),positive.route().chunkZ(),nativeChunk,false);
        var nodes=p.endpoints().stream().filter(e->e.receipt().identity().endpointId().equals(sourceReceipt.identity().endpointId())).toList();
        if(nodes.size()!=1||!sourceReceipt.equals(nodes.getFirst().receipt())||!Arrays.equals(currentImage.bytes(),nodes.getFirst().image().bytes()))throw invalid();
    }
    @Override public byte[] nativeChunk(){return nativeChunk.clone();}
    public NbtCompound toNbt(){var n=new NbtCompound();n.putInt("schema",1);n.putString("planHash",planHash);n.putUuid("operation",operationId);n.put("sourceReceipt",sourceReceipt.toNbt());n.putByteArray("currentImage",currentImage.bytes());n.put("positive",positive.toNbt());n.put("fence",fence.toNbt());n.putLong("gateCaptureCut",gateCaptureCut);n.putLong("captureSequence",captureSequence);n.putByteArray("nativeChunk",nativeChunk);n.putString("parentHash",parentHash);n.putLong("requiredWalSequence",requiredWalSequence);return n;}
    public byte[] encode(){return FoodInventoryImage.canonicalBytes(toNbt(),FoodTransactionWal.MAX_PAYLOAD_BYTES);}
    public String headHash(){return FoodResidentMigrationPlan.digest(encode());}
    public static FoodActiveResidentDeathSourceSaved decode(byte[] raw,RegistryWrapper.WrapperLookup lookup){var n=FoodInventoryImage.readCanonical(raw,FoodTransactionWal.MAX_PAYLOAD_BYTES);FoodResidentMigrationPlan.exact(n,Set.of("schema","planHash","operation","sourceReceipt","currentImage","positive","fence","gateCaptureCut","captureSequence","nativeChunk","parentHash","requiredWalSequence"));if(!n.contains("schema",3)||n.getInt("schema")!=1||!n.contains("planHash",8)||!FoodResidentMigrationPlan.uuid(n,"operation")||!n.contains("sourceReceipt",10)||!n.contains("currentImage",7)||!n.contains("positive",10)||!n.contains("fence",10)||!n.contains("gateCaptureCut",4)||!n.contains("captureSequence",4)||!n.contains("nativeChunk",7)||!n.contains("parentHash",8)||!n.contains("requiredWalSequence",4))throw invalid();var image=FoodInventoryImage.fromBytes(n.getByteArray("currentImage"));image.decodeStacks(lookup);var result=new FoodActiveResidentDeathSourceSaved(n.getString("planHash"),n.getUuid("operation"),FoodEndpointReceipt.fromNbt(n.get("sourceReceipt")),image,FoodDeathSaveEvidence.PositiveProof.fromNbt(n.getCompound("positive")),FoodDeathSaveEvidence.FenceProof.fromNbt(n.getCompound("fence")),n.getLong("gateCaptureCut"),n.getByteArray("nativeChunk"),n.getString("parentHash"),n.getLong("requiredWalSequence"),n.getLong("captureSequence"));if(!Arrays.equals(raw,result.encode()))throw invalid();return result;}
    private static IllegalArgumentException invalid(){return new IllegalArgumentException("food-active-resident-death-source-saved-invalid");}
}
