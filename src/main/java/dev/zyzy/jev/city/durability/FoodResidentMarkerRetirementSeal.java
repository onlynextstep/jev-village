package dev.zyzy.jev.city.durability;

import java.util.Arrays;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.NbtCompound;

/** Forced retirement claim. The owner must independently verify real native marker absence and its fence. */
public record FoodResidentMarkerRetirementSeal(String planHash, UUID operationId,
        FoodResidentMigrationSaved.SaveProof positive, FoodResidentMigrationSeal.FenceProof fence,
        long requiredWalSequence) {
    public FoodResidentMarkerRetirementSeal {
        // Witness ownerSession and admission fence.session belong to independent namespaces.
        if(!FoodResidentMigrationMarker.hash(planHash)||operationId==null||positive==null||fence==null
                ||!positive.route().equals(fence.route())||requiredWalSequence<1)throw invalid();
    }
    public byte[] encode(){var n=new NbtCompound();n.putInt("schema",1);n.putString("planHash",planHash);n.putUuid("operation",operationId);
        n.put("positive",positive.nbt());n.put("fence",fence.nbt());n.putLong("requiredWalSequence",requiredWalSequence);
        return FoodInventoryImage.canonicalBytes(n,FoodTransactionWal.MAX_PAYLOAD_BYTES);}
    public String headHash(){return FoodResidentMigrationPlan.digest(encode());}
    public static FoodResidentMarkerRetirementSeal decode(byte[] bytes){
        if(bytes==null)throw invalid();byte[] owned=bytes.clone();var n=FoodInventoryImage.readCanonical(owned,FoodTransactionWal.MAX_PAYLOAD_BYTES);
        FoodResidentMigrationPlan.exact(n,Set.of("schema","planHash","operation","positive","fence","requiredWalSequence"));
        if(!n.contains("planHash",8)||!FoodResidentMigrationPlan.uuid(n,"operation")||!n.contains("positive",10)
                ||!n.contains("fence",10)||!n.contains("requiredWalSequence",4))throw invalid();
        var result=new FoodResidentMarkerRetirementSeal(n.getString("planHash"),n.getUuid("operation"),
                FoodResidentMigrationSaved.SaveProof.read(n.getCompound("positive")),FoodResidentMigrationSeal.FenceProof.read(n.getCompound("fence")),n.getLong("requiredWalSequence"));
        if(!Arrays.equals(owned,result.encode()))throw invalid();return result;
    }
    private static IllegalArgumentException invalid(){return new IllegalArgumentException("food-marker-retirement-seal-invalid");}
}
