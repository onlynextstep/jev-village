package dev.zyzy.jev.city.durability;

import java.util.Arrays;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.RegistryWrapper;

/** Final forced route transition claim. Replay does not independently establish real disk proofs. */
public record FoodResidentMigrationSeal(String savedHash, UUID operationId,
        FoodResidentMigrationSaved.SaveProof destination, FoodResidentMigrationSaved.SaveProof absence,
        FenceProof fence, FoodEndpointRouteHead currentRoute, long requiredWalSequence) {
    public record FenceProof(UUID session, UUID workerGeneration, FoodEndpointSaveWitness.Route route,
                              long epoch, long submissionSequence) {
        public FenceProof {
            if(session==null||workerGeneration==null||route==null||!"entities".equals(route.storageType())||epoch<1||submissionSequence<0)throw FoodResidentMigrationPlan.invalid();
        }
        NbtCompound nbt(){var n=new NbtCompound();n.putInt("schema",1);n.putUuid("session",session);n.putUuid("workerGeneration",workerGeneration);
            n.put("route",FoodResidentMigrationMarker.routeNbt(route));n.putLong("epoch",epoch);n.putLong("submissionSequence",submissionSequence);return n;}
        static FenceProof read(NbtCompound n){FoodResidentMigrationPlan.exact(n,Set.of("schema","session","workerGeneration","route","epoch","submissionSequence"));
            if(!FoodResidentMigrationPlan.uuid(n,"session")||!FoodResidentMigrationPlan.uuid(n,"workerGeneration")||!n.contains("route",10)||!n.contains("epoch",4)||!n.contains("submissionSequence",4))throw FoodResidentMigrationPlan.invalid();
            return new FenceProof(n.getUuid("session"),n.getUuid("workerGeneration"),FoodResidentMigrationMarker.route(n.getCompound("route")),n.getLong("epoch"),n.getLong("submissionSequence"));}
    }
    public FoodResidentMigrationSeal {
        if(!FoodResidentMigrationMarker.hash(savedHash)||operationId==null||destination==null||absence==null||fence==null||currentRoute==null
                ||requiredWalSequence<1||currentRoute.requiredWalSequence()!=requiredWalSequence||!currentRoute.operationId().equals(operationId)
                ||!currentRoute.route().equals(destination.route())||!fence.route().equals(absence.route())
                ||destination.route().equals(absence.route())||!destination.route().dimension().equals(absence.route().dimension())
                ||!destination.ownerSession().equals(absence.ownerSession()))throw FoodResidentMigrationPlan.invalid();
    }
    public byte[] encode(){var n=new NbtCompound();n.putInt("schema",1);n.putString("savedHash",savedHash);n.putUuid("operation",operationId);
        n.put("destination",destination.nbt());n.put("absence",absence.nbt());n.put("fence",fence.nbt());n.putByteArray("currentRoute",currentRoute.encode());n.putLong("requiredWalSequence",requiredWalSequence);
        return FoodInventoryImage.canonicalBytes(n,FoodTransactionWal.MAX_PAYLOAD_BYTES);}
    public String headHash(){return FoodResidentMigrationPlan.digest(encode());}
    public static FoodResidentMigrationSeal decode(byte[] bytes,RegistryWrapper.WrapperLookup lookup){
        if(bytes==null||lookup==null)throw FoodResidentMigrationPlan.invalid();byte[] owned=bytes.clone();var n=FoodInventoryImage.readCanonical(owned,FoodTransactionWal.MAX_PAYLOAD_BYTES);
        FoodResidentMigrationPlan.exact(n,Set.of("schema","savedHash","operation","destination","absence","fence","currentRoute","requiredWalSequence"));
        if(!n.contains("savedHash",8)||!FoodResidentMigrationPlan.uuid(n,"operation")||!n.contains("destination",10)||!n.contains("absence",10)||!n.contains("fence",10)||!n.contains("currentRoute",7)||!n.contains("requiredWalSequence",4))throw FoodResidentMigrationPlan.invalid();
        var result=new FoodResidentMigrationSeal(n.getString("savedHash"),n.getUuid("operation"),FoodResidentMigrationSaved.SaveProof.read(n.getCompound("destination")),
                FoodResidentMigrationSaved.SaveProof.read(n.getCompound("absence")),FenceProof.read(n.getCompound("fence")),FoodEndpointRouteHead.decode(n.getByteArray("currentRoute"),lookup),n.getLong("requiredWalSequence"));
        if(!Arrays.equals(owned,result.encode()))throw FoodResidentMigrationPlan.invalid();return result;
    }
}
