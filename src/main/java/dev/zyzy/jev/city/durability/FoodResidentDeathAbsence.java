package dev.zyzy.jev.city.durability;

import java.util.Arrays;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;

/** Pending exact native absence claim. Its issuer must independently bind this
 * capture to the forced death plan; this record proves neither death nor save. */
public record FoodResidentDeathAbsence(String planHash, UUID operationId,
        FoodResidentMigrationSaved.AbsenceManifest manifest, String parentHash, long requiredWalSequence) {
    private static final Set<String> FIELDS = Set.of("schema", "planHash", "operation", "manifest", "parentHash", "requiredWalSequence");
    public FoodResidentDeathAbsence {
        if (!FoodResidentMigrationMarker.hash(planHash) || operationId == null || manifest == null
                || !FoodResidentMigrationMarker.hash(parentHash) || requiredWalSequence < 1) throw invalid();
    }
    public NbtCompound toNbt() { var n = new NbtCompound(); n.putInt("schema", 1); n.putString("planHash", planHash);
        n.putUuid("operation", operationId); n.put("manifest", manifest.nbt()); n.putString("parentHash", parentHash);
        n.putLong("requiredWalSequence", requiredWalSequence); return n; }
    public byte[] encode() { return FoodInventoryImage.canonicalBytes(toNbt(), FoodResidentDeathPlan.MAX_BYTES); }
    public String headHash() { return FoodResidentMigrationPlan.digest(encode()); }
    public static FoodResidentDeathAbsence fromNbt(NbtElement element) {
        if (!(element instanceof NbtCompound n)) throw invalid(); FoodResidentMigrationPlan.exact(n, FIELDS);
        if (!n.contains("planHash", 8) || !FoodResidentMigrationPlan.uuid(n, "operation") || !n.contains("manifest", 10)
                || !n.contains("parentHash", 8) || !n.contains("requiredWalSequence", 4)) throw invalid();
        return new FoodResidentDeathAbsence(n.getString("planHash"), n.getUuid("operation"),
                FoodResidentMigrationSaved.AbsenceManifest.read(n.getCompound("manifest")), n.getString("parentHash"), n.getLong("requiredWalSequence"));
    }
    public static FoodResidentDeathAbsence decode(byte[] bytes) {
        if (bytes == null) throw invalid(); byte[] owned = bytes.clone();
        var result = fromNbt(FoodInventoryImage.readCanonical(owned, FoodResidentDeathPlan.MAX_BYTES));
        if (!Arrays.equals(owned, result.encode())) throw invalid(); return result;
    }
    private static IllegalArgumentException invalid() { return new IllegalArgumentException("food-resident-death-absence-invalid"); }
}
