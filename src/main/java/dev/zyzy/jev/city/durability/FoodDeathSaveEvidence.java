package dev.zyzy.jev.city.durability;

import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.NbtCompound;

/** Claims are immutable; only the owner can establish actual native write/sync/fence facts. */
public final class FoodDeathSaveEvidence {
    private FoodDeathSaveEvidence(){}
    public record PositiveProof(UUID ownerSession, UUID watchId, FoodEndpointSaveWitness.Route route,
            String snapshotDigest, String submittedDigest, long writeEpoch, long syncEpoch) {
        public PositiveProof {if(ownerSession==null||watchId==null||route==null
                || !Set.of("chunk","entities").contains(route.storageType())
                || !FoodResidentMigrationMarker.hash(snapshotDigest)||!snapshotDigest.equals(submittedDigest)
                ||writeEpoch<1||syncEpoch<1)throw invalid();}
        public NbtCompound toNbt(){var n=new NbtCompound();n.putInt("schema",1);n.putUuid("ownerSession",ownerSession);n.putUuid("watchId",watchId);
            n.put("route",FoodResidentMigrationMarker.routeNbt(route));n.putString("snapshotDigest",snapshotDigest);n.putString("submittedDigest",submittedDigest);
            n.putLong("writeEpoch",writeEpoch);n.putLong("syncEpoch",syncEpoch);return n;}
        public static PositiveProof fromNbt(NbtCompound n){FoodResidentMigrationPlan.exact(n,Set.of("schema","ownerSession","watchId","route","snapshotDigest","submittedDigest","writeEpoch","syncEpoch"));if(!n.contains("schema",3)||n.getInt("schema")!=1)throw invalid();
            if(!FoodResidentMigrationPlan.uuid(n,"ownerSession")||!FoodResidentMigrationPlan.uuid(n,"watchId")||!n.contains("route",10)||!n.contains("snapshotDigest",8)||!n.contains("submittedDigest",8)||!n.contains("writeEpoch",4)||!n.contains("syncEpoch",4))throw invalid();
            return new PositiveProof(n.getUuid("ownerSession"),n.getUuid("watchId"),FoodResidentMigrationMarker.route(n.getCompound("route")),n.getString("snapshotDigest"),n.getString("submittedDigest"),n.getLong("writeEpoch"),n.getLong("syncEpoch"));}
    }
    public record FenceProof(UUID session, UUID workerGeneration, FoodEndpointSaveWitness.Route route,long epoch,long submissionSequence){
        public FenceProof {if(session==null||workerGeneration==null||route==null||!"chunk".equals(route.storageType())||epoch<1||submissionSequence<0)throw invalid();}
        public NbtCompound toNbt(){var n=new NbtCompound();n.putInt("schema",1);n.putUuid("session",session);n.putUuid("workerGeneration",workerGeneration);n.put("route",FoodResidentMigrationMarker.routeNbt(route));n.putLong("epoch",epoch);n.putLong("submissionSequence",submissionSequence);return n;}
        public static FenceProof fromNbt(NbtCompound n){FoodResidentMigrationPlan.exact(n,Set.of("schema","session","workerGeneration","route","epoch","submissionSequence"));if(!n.contains("schema",3)||n.getInt("schema")!=1)throw invalid();if(!FoodResidentMigrationPlan.uuid(n,"session")||!FoodResidentMigrationPlan.uuid(n,"workerGeneration")||!n.contains("route",10)||!n.contains("epoch",4)||!n.contains("submissionSequence",4))throw invalid();return new FenceProof(n.getUuid("session"),n.getUuid("workerGeneration"),FoodResidentMigrationMarker.route(n.getCompound("route")),n.getLong("epoch"),n.getLong("submissionSequence"));}
    }
    private static IllegalArgumentException invalid(){return new IllegalArgumentException("food-death-save-evidence-invalid");}
}
