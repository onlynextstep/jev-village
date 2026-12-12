package dev.zyzy.jev.city.durability;

import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;

/** Metadata identifying a forced migration plan; not an inventory or native-save permission. */
public record FoodResidentMigrationMarker(FoodEndpointBirth birth, FoodEndpointReceipt receipt, UUID rootUuid,
                                           UUID operationId, long epoch, String planHash, FoodLegacyResidentRouteOrigin legacyOrigin) {
    public static final String TAG = "jev_food_route_migration_v1";
    public FoodResidentMigrationMarker(FoodEndpointBirth birth,FoodEndpointReceipt receipt,UUID rootUuid,UUID operationId,long epoch,String planHash){
        this(birth,receipt,rootUuid,operationId,epoch,planHash,null);
    }
    public FoodResidentMigrationMarker {
        FoodResidentRouteIdentity.requireScope(birth,legacyOrigin,receipt);
        if(!hash(planHash)||rootUuid==null||operationId==null||epoch<2||!rootUuid.equals(receipt.identity().endpointId())
                ||receipt.phase()!=FoodEndpointReceipt.Phase.APPLIED||operationId.equals(receipt.operationId())
                ||operationId.equals(receipt.transactionId())||operationId.equals(birth!=null?birth.operationId():legacyOrigin.operationId()))throw invalid();
    }
    /** The actual installation guard; neither validates WAL ancestry nor releases inventory. */
    public void requireNativeState(FoodEndpointState state,UUID nativeUuid){
        if(state==null||!state.writable()||state.hasCancellationEvidence()||!rootUuid.equals(nativeUuid)
                ||!receipt.equals(state.receipt())||!java.util.Objects.equals(birth,state.birth())
                ||legacyOrigin!=null&&state.hasBirthEvidence())
            throw new IllegalStateException("food-migration-native-identity-conflict");
        FoodResidentRouteIdentity.require(birth,legacyOrigin,state.receipt(),nativeUuid);
    }
    public NbtCompound toNbt() {
        var n = new NbtCompound(); n.putInt("schema", legacyOrigin==null?1:2); n.putString("planHash", planHash);
        n.putUuid("operation", operationId); if(birth!=null)n.put("birth", birth.toNbt());else n.put("legacyOrigin",legacyOrigin.toNbt()); n.put("receipt", receipt.toNbt());
        n.putUuid("root", rootUuid); n.putLong("epoch", epoch); return n;
    }
    public static FoodResidentMigrationMarker fromNbt(NbtElement value) {
        if (!(value instanceof NbtCompound n) || !n.getKeys().equals(fields(n))
                || !n.contains("schema", 3) || (n.getInt("schema") != 1 && n.getInt("schema") != 2) || !n.contains("planHash", 8)
                || !n.contains("operation", 11) || !n.containsUuid("operation") || !n.contains(n.getInt("schema")==1?"birth":"legacyOrigin", 10)
                || !n.contains("receipt", 10) || !n.contains("root", 11) || !n.containsUuid("root") || !n.contains("epoch", 4)) throw invalid();
        var legacy=n.getInt("schema")==2?FoodLegacyResidentRouteOrigin.fromNbt(n.get("legacyOrigin")):null;
        return new FoodResidentMigrationMarker(legacy==null?FoodEndpointBirth.fromNbt(n.get("birth")):null, FoodEndpointReceipt.fromNbt(n.get("receipt")),
                n.getUuid("root"), n.getUuid("operation"), n.getLong("epoch"), n.getString("planHash"),legacy);
    }
    private static Set<String> fields(NbtCompound n){return Set.of("schema","planHash","operation",n.getInt("schema")==2?"legacyOrigin":"birth","receipt","root","epoch");}
    static NbtCompound routeNbt(FoodEndpointSaveWitness.Route r) {
        var n = new NbtCompound(); n.putString("dimension", r.dimension()); n.putString("storageType", r.storageType());
        n.putInt("chunkX", r.chunkX()); n.putInt("chunkZ", r.chunkZ()); return n;
    }
    static FoodEndpointSaveWitness.Route route(NbtCompound n) {
        if (!n.getKeys().equals(Set.of("dimension", "storageType", "chunkX", "chunkZ")) || !n.contains("dimension", 8)
                || !n.contains("storageType", 8) || !n.contains("chunkX", 3) || !n.contains("chunkZ", 3)) throw invalid();
        return new FoodEndpointSaveWitness.Route(n.getString("dimension"), n.getString("storageType"), n.getInt("chunkX"), n.getInt("chunkZ"));
    }
    static boolean hash(String s) { return s != null && s.matches("[0-9a-f]{64}"); }
    private static IllegalArgumentException invalid() { return new IllegalArgumentException("food-resident-migration-marker-invalid"); }
}
