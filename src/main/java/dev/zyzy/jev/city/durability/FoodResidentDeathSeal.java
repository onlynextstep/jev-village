package dev.zyzy.jev.city.durability;

import java.util.Arrays;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;

/** Final immutable death claim. Real write/force/sync and admission fence coverage
 * require owner verification; witness and admission sessions are independent. */
public record FoodResidentDeathSeal(String planHash, UUID operationId, String absenceHash,
        FoodResidentMigrationSaved.SaveProof negative, FoodResidentMigrationSeal.FenceProof fence,
        long requiredWalSequence, long gateCaptureCut, String sourceSavedHash) {
    public FoodResidentDeathSeal(String p,UUID o,String a,FoodResidentMigrationSaved.SaveProof n,FoodResidentMigrationSeal.FenceProof f,long s,long c){this(p,o,a,n,f,s,c,null);}
    /** Compatibility claims have no gate coverage; the journal must reject them as real seals. */
    public FoodResidentDeathSeal(String planHash, UUID operationId, String absenceHash,
            FoodResidentMigrationSaved.SaveProof negative, FoodResidentMigrationSeal.FenceProof fence,
            long requiredWalSequence) { this(planHash, operationId, absenceHash, negative, fence, requiredWalSequence, 0); }
    private static final Set<String> FIELDS = Set.of("schema", "planHash", "operation", "absenceHash", "negative", "fence", "requiredWalSequence", "gateCaptureCut");
    public FoodResidentDeathSeal {
        if (!FoodResidentMigrationMarker.hash(planHash) || !FoodResidentMigrationMarker.hash(absenceHash)
                || operationId == null || negative == null || fence == null || requiredWalSequence < 1 || gateCaptureCut < 0
                || !negative.route().equals(fence.route()) || sourceSavedHash!=null&&!FoodResidentMigrationMarker.hash(sourceSavedHash)) throw invalid();
    }
    public NbtCompound toNbt() { var n = new NbtCompound(); n.putInt("schema",sourceSavedHash==null?1:2);if(sourceSavedHash!=null)n.putString("sourceSavedHash",sourceSavedHash); n.putString("planHash", planHash);
        n.putUuid("operation", operationId); n.putString("absenceHash", absenceHash); n.put("negative", negative.nbt());
        n.put("fence", fence.nbt()); n.putLong("requiredWalSequence", requiredWalSequence); n.putLong("gateCaptureCut", gateCaptureCut); return n; }
    public byte[] encode() { return FoodInventoryImage.canonicalBytes(toNbt(), FoodResidentDeathPlan.MAX_BYTES); }
    public String headHash() { return FoodResidentMigrationPlan.digest(encode()); }
    public static FoodResidentDeathSeal fromNbt(NbtElement element) {
        if (!(element instanceof NbtCompound n)) throw invalid(); var fields=new java.util.HashSet<>(FIELDS);if(n.contains("sourceSavedHash"))fields.add("sourceSavedHash");if(!n.getKeys().equals(fields)||!n.contains("schema",3)||n.getInt("schema")!=(n.contains("sourceSavedHash")?2:1)||n.contains("sourceSavedHash")&&!n.contains("sourceSavedHash",8))throw invalid();
        if (!n.contains("planHash", 8) || !FoodResidentMigrationPlan.uuid(n, "operation") || !n.contains("absenceHash", 8)
                || !n.contains("negative", 10) || !n.contains("fence", 10) || !n.contains("requiredWalSequence", 4) || !n.contains("gateCaptureCut", 4)) throw invalid();
        return new FoodResidentDeathSeal(n.getString("planHash"), n.getUuid("operation"), n.getString("absenceHash"),
                FoodResidentMigrationSaved.SaveProof.read(n.getCompound("negative")), FoodResidentMigrationSeal.FenceProof.read(n.getCompound("fence")), n.getLong("requiredWalSequence"), n.getLong("gateCaptureCut"),n.contains("sourceSavedHash")?n.getString("sourceSavedHash"):null);
    }
    public static FoodResidentDeathSeal decode(byte[] bytes) {
        if (bytes == null) throw invalid(); byte[] owned = bytes.clone();
        var result = fromNbt(FoodInventoryImage.readCanonical(owned, FoodResidentDeathPlan.MAX_BYTES));
        if (!Arrays.equals(owned, result.encode())) throw invalid(); return result;
    }
    private static IllegalArgumentException invalid() { return new IllegalArgumentException("food-resident-death-seal-invalid"); }
}
