package dev.zyzy.jev.city.durability;

import java.util.Arrays;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.registry.RegistryWrapper;

/** Exact captured death intent, not proof of a real death, WAL force or native save.
 * The complete current resident NBT (including its food clock) is retained as fact;
 * no historical inventory is restored and no material credit is granted. */
public record FoodResidentDeathPlan(FoodEndpointRouteHead routeHead, FoodEndpointReceipt before,
        FoodEndpointReceipt destroyed, FoodInventoryImage currentImage, UUID operationId,
        long worldTick, long requiredWalSequence, byte[] residentNbt, FoodActiveResidentDeathContext activeParent) {
    public FoodResidentDeathPlan(FoodEndpointRouteHead h,FoodEndpointReceipt b,FoodEndpointReceipt d,FoodInventoryImage i,UUID o,long t,long q,byte[] n){this(h,b,d,i,o,t,q,n,null);}
    public static final int MAX_BYTES = 47 * 1024;
    private static final Set<String> FIELDS = Set.of("schema", "routeHead", "before", "destroyed",
            "currentImage", "operation", "worldTick", "requiredWalSequence", "residentNbt");

    public FoodResidentDeathPlan {
        if (routeHead == null && (activeParent == null || activeParent.routeProvenance()==null) || before == null || destroyed == null || currentImage == null
                || operationId == null || residentNbt == null || currentImage.size() != 8 || worldTick < 0
                || !destroyed.isSuccessorOf(before) || destroyed.phase() != FoodEndpointReceipt.Phase.DESTROYED
                || !java.util.Objects.equals(activeParent==null?before.transactionId():activeParent.parent().transactionId(), destroyed.transactionId())
                || !operationId.equals(destroyed.operationId()) || requiredWalSequence != destroyed.requiredWalSequence()
                || requiredWalSequence <= (routeHead!=null?routeHead.requiredWalSequence():activeParent.routeProvenance().receipt().requiredWalSequence())
                || !currentImage.digest().equals(destroyed.imageHash())
                || operationId.equals(before.operationId()) || operationId.equals(before.transactionId())
                || routeHead!=null&&operationId.equals(routeHead.operationId())) throw invalid();
        var provenance=activeParent==null?null:activeParent.routeProvenance();
        var birth=routeHead!=null?routeHead.birth():provenance.birth();
        var origin=routeHead!=null?routeHead.legacyOrigin():provenance.legacyOrigin();
        var rootUuid=before.identity().endpointId();
        var route=routeHead!=null?routeHead.route():provenance.route();
        if(activeParent!=null&&(!activeParent.targetObservedReceipt().equals(before)||!Arrays.equals(activeParent.targetObservedImage().bytes(),currentImage.bytes())||!activeParent.sourceFinalReceipt().operationId().equals(operationId)||activeParent.sourceFinalReceipt().requiredWalSequence()!=requiredWalSequence))throw invalid();
        FoodResidentRouteIdentity.require(birth,origin,before,rootUuid);
        residentNbt = residentNbt.clone();
        var node = FoodInventoryImage.readCanonical(residentNbt, MAX_BYTES);
        FoodResidentRouteIdentity.requireNativeIdentity(birth, origin, before, node);
        if (node.contains(FoodResidentMigrationMarker.TAG) || !node.contains("Health", 5)
                || !Float.isFinite(node.getFloat("Health")) || node.getFloat("Health") > 0
                || !node.contains("Pos", 9)) throw invalid();
        var pos = (NbtList) node.get("Pos");
        if (pos.size() != 3 || pos.getHeldType() != 6) throw invalid();
        for (int i = 0; i < 3; i++) if (!Double.isFinite(pos.getDouble(i))) throw invalid();
        double x = Math.floor(pos.getDouble(0)), z = Math.floor(pos.getDouble(2));

        if (x < Integer.MIN_VALUE || x > Integer.MAX_VALUE || z < Integer.MIN_VALUE || z > Integer.MAX_VALUE
                || ((int)x >> 4) != route.chunkX() || ((int)z >> 4) != route.chunkZ()) throw invalid();
        var chunk = new NbtCompound(); chunk.putIntArray("Position", new int[]{route.chunkX(), route.chunkZ()});
        var nodes = new NbtList(); nodes.add(node); chunk.put("Entities", nodes);
        var projection = FoodEndpointSnapshot.capture(route.dimension(), route.storageType(), route.chunkX(), route.chunkZ(),
                FoodInventoryImage.canonicalBytes(chunk, MAX_BYTES), false);
        if (projection.endpoints().size() != 1 || projection.births().size() != (birth == null ? 0 : 1)) throw invalid();
        FoodResidentRouteIdentity.requireProjection(birth, origin, before, projection, currentImage);
        // Bound the complete envelope too, rather than just its nested native capture.
        FoodInventoryImage.canonicalBytes(nbt(routeHead, before, destroyed, currentImage, operationId,
                worldTick, requiredWalSequence, residentNbt,activeParent), MAX_BYTES);
    }

    public FoodEndpointSaveWitness.Route route(){return routeHead!=null?routeHead.route():activeParent.routeProvenance().route();}
    public UUID rootUuid(){return before.identity().endpointId();}
    public FoodEndpointBirth birth(){return routeHead!=null?routeHead.birth():activeParent.routeProvenance().birth();}
    public FoodLegacyResidentRouteOrigin legacyOrigin(){return routeHead!=null?routeHead.legacyOrigin():activeParent.routeProvenance().legacyOrigin();}
    public UUID parentTransactionId(){return activeParent==null?before.transactionId():activeParent.parent().transactionId();}
    @Override public byte[] residentNbt() { return residentNbt.clone(); }
    public static byte[] canonicalResidentNbt(NbtCompound node) { return FoodInventoryImage.canonicalBytes(node, MAX_BYTES); }
    public NbtCompound residentSnapshot() { return FoodInventoryImage.readCanonical(residentNbt, MAX_BYTES); }
    public String residentNbtHash() { return FoodResidentMigrationPlan.digest(residentNbt); }
    public NbtCompound toNbt() { return nbt(routeHead, before, destroyed, currentImage, operationId, worldTick, requiredWalSequence, residentNbt,activeParent); }
    private static NbtCompound nbt(FoodEndpointRouteHead routeHead, FoodEndpointReceipt before,
            FoodEndpointReceipt destroyed, FoodInventoryImage currentImage, UUID operation, long tick, long sequence, byte[] raw,FoodActiveResidentDeathContext active) {
        var n = new NbtCompound(); n.putInt("schema", active==null?1:2); if(routeHead!=null)n.putByteArray("routeHead", routeHead.encode()); if(active!=null)n.put("activeParent",active.toNbt());
        n.put("before", before.toNbt()); n.put("destroyed", destroyed.toNbt()); n.putByteArray("currentImage", currentImage.bytes());
        n.putUuid("operation", operation); n.putLong("worldTick", tick); n.putLong("requiredWalSequence", sequence);
        n.putByteArray("residentNbt", raw.clone()); return n;
    }
    public byte[] encode() { return FoodInventoryImage.canonicalBytes(toNbt(), MAX_BYTES); }
    public String headHash() { return FoodResidentMigrationPlan.digest(encode()); }
    public static FoodResidentDeathPlan fromNbt(NbtElement element, RegistryWrapper.WrapperLookup lookup) {
        if (!(element instanceof NbtCompound n) || lookup == null) throw invalid();
        var fields=new java.util.HashSet<>(FIELDS);if(n.contains("activeParent")){fields.add("activeParent");if(!n.contains("routeHead"))fields.remove("routeHead");}
        if(!n.getKeys().equals(fields)||!n.contains("schema",3)||n.getInt("schema")!=(n.contains("activeParent")?2:1)||n.contains("activeParent")&&!n.contains("activeParent",10))throw invalid();
        if (n.contains("routeHead")&&!n.contains("routeHead",7) || !n.contains("activeParent")&&!n.contains("routeHead",7) || !n.contains("before", 10) || !n.contains("destroyed", 10)
                || !n.contains("currentImage", 7) || !FoodResidentMigrationPlan.uuid(n, "operation")
                || !n.contains("worldTick", 4) || !n.contains("requiredWalSequence", 4) || !n.contains("residentNbt", 7)) throw invalid();
        var image = FoodInventoryImage.fromBytes(n.getByteArray("currentImage")); image.decodeStacks(lookup);
        return new FoodResidentDeathPlan(n.contains("routeHead")?FoodEndpointRouteHead.decode(n.getByteArray("routeHead"), lookup):null,
                FoodEndpointReceipt.fromNbt(n.get("before")), FoodEndpointReceipt.fromNbt(n.get("destroyed")), image,
                n.getUuid("operation"), n.getLong("worldTick"), n.getLong("requiredWalSequence"), n.getByteArray("residentNbt"),n.contains("activeParent")?FoodActiveResidentDeathContext.fromNbt(n.getCompound("activeParent"),lookup):null);
    }
    public static FoodResidentDeathPlan decode(byte[] bytes, RegistryWrapper.WrapperLookup lookup) {
        if (bytes == null) throw invalid(); byte[] owned = bytes.clone();
        var result = fromNbt(FoodInventoryImage.readCanonical(owned, MAX_BYTES), lookup);
        if (!Arrays.equals(owned, result.encode())) throw invalid(); return result;
    }
    @Override public boolean equals(Object value) { return value instanceof FoodResidentDeathPlan other && Arrays.equals(encode(), other.encode()); }
    @Override public int hashCode() { return Arrays.hashCode(encode()); }
    private static IllegalArgumentException invalid() { return new IllegalArgumentException("food-resident-death-plan-invalid"); }
}
