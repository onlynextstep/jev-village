package dev.zyzy.jev.city.durability;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtIntArray;
import net.minecraft.nbt.NbtList;

/** Forced binding of real destination evidence and the exact pending native source capture.
 * These immutable claims require independent observer verification before the owner appends them. */
public record FoodResidentMigrationSaved(String planHash, UUID operationId, SaveProof destination,
                                         AbsenceManifest absence, long requiredWalSequence, String parentHash) {
    public FoodResidentMigrationSaved(String planHash,UUID operationId,SaveProof destination,AbsenceManifest absence,long requiredWalSequence){
        this(planHash,operationId,destination,absence,requiredWalSequence,FoodEndpointReceipt.ZERO_HASH);
    }
    public record SaveProof(UUID ownerSession, UUID watchId, FoodEndpointSaveWitness.Route route,
                            String snapshotDigest, String submittedDigest, long writeEpoch, long syncEpoch) {
        public SaveProof {
            if (ownerSession==null || watchId==null || route==null || !"entities".equals(route.storageType())
                    || !FoodResidentMigrationMarker.hash(snapshotDigest) || !snapshotDigest.equals(submittedDigest)
                    || writeEpoch<1 || syncEpoch<1) throw FoodResidentMigrationPlan.invalid();
        }
        NbtCompound nbt() {
            var n=new NbtCompound();n.putInt("schema",1);n.putUuid("ownerSession",ownerSession);n.putUuid("watchId",watchId);
            n.put("route",FoodResidentMigrationMarker.routeNbt(route));n.putString("snapshotDigest",snapshotDigest);
            n.putString("submittedDigest",submittedDigest);n.putLong("writeEpoch",writeEpoch);n.putLong("syncEpoch",syncEpoch);return n;
        }
        static SaveProof read(NbtCompound n) {
            FoodResidentMigrationPlan.exact(n,Set.of("schema","ownerSession","watchId","route","snapshotDigest","submittedDigest","writeEpoch","syncEpoch"));
            if(!FoodResidentMigrationPlan.uuid(n,"ownerSession")||!FoodResidentMigrationPlan.uuid(n,"watchId")||!n.contains("route",10)
                    ||!n.contains("snapshotDigest",8)||!n.contains("submittedDigest",8)||!n.contains("writeEpoch",4)||!n.contains("syncEpoch",4))throw FoodResidentMigrationPlan.invalid();
            return new SaveProof(n.getUuid("ownerSession"),n.getUuid("watchId"),FoodResidentMigrationMarker.route(n.getCompound("route")),
                    n.getString("snapshotDigest"),n.getString("submittedDigest"),n.getLong("writeEpoch"),n.getLong("syncEpoch"));
        }
    }
    public record AbsenceManifest(FoodEndpointSaveWitness.Route route,long captureSequence,OrderedSaveAdmission.Kind kind,
                                   int byteLength,String admissionDigest,String snapshotDigest,Set<UUID> excludedUuids) {
        public AbsenceManifest {
            if(route==null||!"entities".equals(route.storageType())||captureSequence<1||kind==null||byteLength<0
                    ||byteLength>FoodSaveAdmissionBridge.MAX_SNAPSHOT_BYTES||!FoodResidentMigrationMarker.hash(admissionDigest)
                    ||!FoodResidentMigrationMarker.hash(snapshotDigest)||excludedUuids==null||excludedUuids.isEmpty()
                    ||excludedUuids.size()>2||excludedUuids.stream().anyMatch(java.util.Objects::isNull)
                    ||kind!=OrderedSaveAdmission.Kind.DELETION&&byteLength==0
                    ||kind==OrderedSaveAdmission.Kind.DELETION&&byteLength!=0)throw FoodResidentMigrationPlan.invalid();
            excludedUuids=Set.copyOf(excludedUuids);
        }
        NbtCompound nbt() {
            var n=new NbtCompound();n.putInt("schema",1);n.put("route",FoodResidentMigrationMarker.routeNbt(route));n.putLong("captureSequence",captureSequence);
            n.putString("kind",kind.name());n.putInt("byteLength",byteLength);n.putString("admissionDigest",admissionDigest);n.putString("snapshotDigest",snapshotDigest);
            var list=new NbtList();excludedUuids.stream().sorted().forEach(u->list.add(new NbtIntArray(new int[]{(int)(u.getMostSignificantBits()>>32),(int)u.getMostSignificantBits(),(int)(u.getLeastSignificantBits()>>32),(int)u.getLeastSignificantBits()})));n.put("excludedUuids",list);return n;
        }
        static AbsenceManifest read(NbtCompound n) {
            FoodResidentMigrationPlan.exact(n,Set.of("schema","route","captureSequence","kind","byteLength","admissionDigest","snapshotDigest","excludedUuids"));
            if(!n.contains("route",10)||!n.contains("captureSequence",4)||!n.contains("kind",8)||!n.contains("byteLength",3)
                    ||!n.contains("admissionDigest",8)||!n.contains("snapshotDigest",8)||!n.contains("excludedUuids",9))throw FoodResidentMigrationPlan.invalid();
            var list=(NbtList)n.get("excludedUuids");if(list.size()<1||list.size()>2||list.getHeldType()!=11)throw FoodResidentMigrationPlan.invalid();
            var ids=new HashSet<UUID>();for(int i=0;i<list.size();i++){int[] a=((NbtIntArray)list.get(i)).getIntArray();if(a.length!=4)throw FoodResidentMigrationPlan.invalid();
                if(!ids.add(new UUID((long)a[0]<<32|a[1]&0xffffffffL,(long)a[2]<<32|a[3]&0xffffffffL)))throw FoodResidentMigrationPlan.invalid();}
            return new AbsenceManifest(FoodResidentMigrationMarker.route(n.getCompound("route")),n.getLong("captureSequence"),OrderedSaveAdmission.Kind.valueOf(n.getString("kind")),n.getInt("byteLength"),n.getString("admissionDigest"),n.getString("snapshotDigest"),ids);
        }
    }
    public FoodResidentMigrationSaved {
        if(!FoodResidentMigrationMarker.hash(planHash)||!FoodResidentMigrationMarker.hash(parentHash)||operationId==null||destination==null||absence==null||requiredWalSequence<1
                ||destination.route().equals(absence.route())||!destination.route().dimension().equals(absence.route().dimension()))throw FoodResidentMigrationPlan.invalid();
    }
    public byte[] encode() { var n=new NbtCompound();n.putInt("schema",1);n.putString("planHash",planHash);n.putUuid("operation",operationId);
        n.put("destination",destination.nbt());n.put("absence",absence.nbt());n.putLong("requiredWalSequence",requiredWalSequence);n.putString("parentHash",parentHash);return FoodInventoryImage.canonicalBytes(n,FoodTransactionWal.MAX_PAYLOAD_BYTES); }
    public String headHash(){return FoodResidentMigrationPlan.digest(encode());}
    public static FoodResidentMigrationSaved decode(byte[] bytes) {
        if(bytes==null)throw FoodResidentMigrationPlan.invalid();byte[] owned=bytes.clone();var n=FoodInventoryImage.readCanonical(owned,FoodTransactionWal.MAX_PAYLOAD_BYTES);
        FoodResidentMigrationPlan.exact(n,Set.of("schema","planHash","operation","destination","absence","requiredWalSequence","parentHash"));
        if(!n.contains("planHash",8)||!FoodResidentMigrationPlan.uuid(n,"operation")||!n.contains("destination",10)||!n.contains("absence",10)||!n.contains("requiredWalSequence",4)||!n.contains("parentHash",8))throw FoodResidentMigrationPlan.invalid();
        var result=new FoodResidentMigrationSaved(n.getString("planHash"),n.getUuid("operation"),SaveProof.read(n.getCompound("destination")),AbsenceManifest.read(n.getCompound("absence")),n.getLong("requiredWalSequence"),n.getString("parentHash"));
        if(!Arrays.equals(owned,result.encode()))throw FoodResidentMigrationPlan.invalid();return result;
    }
}
