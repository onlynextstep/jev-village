package dev.zyzy.jev.city.durability;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;
import net.minecraft.registry.RegistryWrapper;

/** Exact bounded migration intent captured on the owner thread. Never creates an entity or a save proof. */
public record FoodResidentMigrationPlan(FoodEndpointRouteHead source, FoodEndpointBirth birth,
        FoodEndpointReceipt receipt, FoodInventoryImage image, UUID rootUuid,
        FoodEndpointSaveWitness.Route from, FoodEndpointSaveWitness.Route to, long epoch,
        UUID operationId, long requiredWalSequence, byte[] residentNbt, FoodLegacyResidentRouteOrigin legacyOrigin) {
    public FoodResidentMigrationPlan(FoodEndpointRouteHead source,FoodEndpointBirth birth,FoodEndpointReceipt receipt,FoodInventoryImage image,UUID rootUuid,
            FoodEndpointSaveWitness.Route from,FoodEndpointSaveWitness.Route to,long epoch,UUID operationId,long requiredWalSequence,byte[] residentNbt){
        this(source,birth,receipt,image,rootUuid,from,to,epoch,operationId,requiredWalSequence,residentNbt,null);
    }
    public FoodResidentMigrationPlan {
        FoodResidentRouteIdentity.requireScope(birth,legacyOrigin,receipt);
        if (source == null || receipt == null || image == null || rootUuid == null || from == null || to == null
                || operationId == null || residentNbt == null || image.size() != 8 || source.epoch() == Long.MAX_VALUE
                || epoch != source.epoch() + 1 || !FoodResidentRouteIdentity.same(source.birth(),source.legacyOrigin(),birth,legacyOrigin) || !source.rootUuid().equals(rootUuid)
                || !FoodResidentRouteIdentity.identity(birth,legacyOrigin).equals(receipt.identity()) || !FoodResidentRouteIdentity.journalId(birth,legacyOrigin).equals(receipt.journalId())
                || receipt.phase() != FoodEndpointReceipt.Phase.APPLIED || !rootUuid.equals(receipt.identity().endpointId())
                || !from.equals(source.route()) || from.equals(to) || !from.dimension().equals(to.dimension())
                || !to.dimension().equals(receipt.identity().dimension()) || !"entities".equals(to.storageType())
                || requiredWalSequence <= source.requiredWalSequence() || requiredWalSequence <= receipt.requiredWalSequence()
                || operationId.equals(birth!=null?birth.operationId():legacyOrigin.operationId()) || operationId.equals(receipt.operationId())
                || operationId.equals(receipt.transactionId()) || operationId.equals(source.operationId())) throw invalid();
        residentNbt = residentNbt.clone();
        var n = FoodInventoryImage.readCanonical(residentNbt, FoodTransactionWal.MAX_PAYLOAD_BYTES);
        if (!n.contains("id", 8) || !"minecraft:villager".equals(n.getString("id")) || !n.contains("UUID", 11)
                || !n.containsUuid("UUID") || !rootUuid.equals(n.getUuid("UUID")) || n.contains("Passengers")
                || n.contains(FoodBirthCancellation.TAG)
                || !receipt.equals(FoodEndpointReceipt.fromNbt(n.get(FoodEndpointReceipt.TAG)))
                || !n.contains(FoodEndpointState.INVENTORY_TAG, 7)
                || !Arrays.equals(image.bytes(), n.getByteArray(FoodEndpointState.INVENTORY_TAG))) throw invalid();
        FoodResidentRouteIdentity.requireNativeIdentity(birth,legacyOrigin,receipt,n);
        if(n.contains(FoodResidentMigrationMarker.TAG)){
            var previous=FoodResidentMigrationMarker.fromNbt(n.get(FoodResidentMigrationMarker.TAG));
            if(!FoodResidentRouteIdentity.same(previous.birth(),previous.legacyOrigin(),source.birth(),source.legacyOrigin())||!previous.receipt().equals(source.receipt())
                    ||!previous.rootUuid().equals(source.rootUuid())||!previous.operationId().equals(source.operationId())
                    ||previous.epoch()!=source.epoch())throw invalid();
        }
        if (!n.contains("Pos", 9)) throw invalid(); var pos = (NbtList)n.get("Pos");
        if (pos.size() != 3 || pos.getHeldType() != 6) throw invalid();
        for (int i = 0; i < 3; i++) if (!Double.isFinite(pos.getDouble(i))) throw invalid();
        double x = Math.floor(pos.getDouble(0)), z = Math.floor(pos.getDouble(2));
        if (x < Integer.MIN_VALUE || x > Integer.MAX_VALUE || z < Integer.MIN_VALUE || z > Integer.MAX_VALUE
                || ((int)x >> 4) != to.chunkX() || ((int)z >> 4) != to.chunkZ()) throw invalid();
    }
    @Override public byte[] residentNbt() { return residentNbt.clone(); }
    public static byte[] canonicalResidentNbt(NbtCompound n) { return FoodInventoryImage.canonicalBytes(n, FoodTransactionWal.MAX_PAYLOAD_BYTES); }
    public String residentNbtHash() { return digest(residentNbt); }
    public FoodResidentMigrationMarker marker() { return new FoodResidentMigrationMarker(birth, receipt, rootUuid, operationId, epoch, headHash(),legacyOrigin); }
    private NbtCompound nbt() {
        var n = new NbtCompound(); n.putInt("schema", legacyOrigin==null?1:2); n.putByteArray("source", source.encode()); if(birth!=null)n.put("birth", birth.toNbt());else n.put("legacyOrigin",legacyOrigin.toNbt());
        n.put("receipt", receipt.toNbt()); n.putByteArray("image", image.bytes()); n.putUuid("root", rootUuid);
        n.put("from", FoodResidentMigrationMarker.routeNbt(from)); n.put("to", FoodResidentMigrationMarker.routeNbt(to));
        n.putLong("epoch", epoch); n.putUuid("operation", operationId); n.putLong("requiredWalSequence", requiredWalSequence);
        n.putByteArray("residentNbt", residentNbt); n.putString("residentNbtHash", residentNbtHash()); return n;
    }
    public byte[] encode() { return FoodInventoryImage.canonicalBytes(nbt(), FoodTransactionWal.MAX_PAYLOAD_BYTES); }
    public String headHash() { return digest(encode()); }
    public static FoodResidentMigrationPlan decode(byte[] bytes, RegistryWrapper.WrapperLookup lookup) {
        if (bytes == null || lookup == null) throw invalid(); byte[] owned = bytes.clone();
        var n = FoodInventoryImage.readCanonical(owned, FoodTransactionWal.MAX_PAYLOAD_BYTES);
        exact(n, Set.of("schema","source",n.getInt("schema")==2?"legacyOrigin":"birth","receipt","image","root","from","to","epoch","operation","requiredWalSequence","residentNbt","residentNbtHash"),n.getInt("schema"));
        if (!n.contains("source",7) || !n.contains(n.getInt("schema")==1?"birth":"legacyOrigin",10) || !n.contains("receipt",10) || !n.contains("image",7)
                || !uuid(n,"root") || !n.contains("from",10) || !n.contains("to",10) || !n.contains("epoch",4)
                || !uuid(n,"operation") || !n.contains("requiredWalSequence",4) || !n.contains("residentNbt",7) || !n.contains("residentNbtHash",8)) throw invalid();
        var image = FoodInventoryImage.fromBytes(n.getByteArray("image")); image.decodeStacks(lookup);
        var legacy=n.getInt("schema")==2?FoodLegacyResidentRouteOrigin.fromNbt(n.get("legacyOrigin")):null;
        if(legacy!=null)legacy.image().decodeStacks(lookup);
        var result = new FoodResidentMigrationPlan(FoodEndpointRouteHead.decode(n.getByteArray("source"),lookup), legacy==null?FoodEndpointBirth.fromNbt(n.get("birth")):null,
                FoodEndpointReceipt.fromNbt(n.get("receipt")), image, n.getUuid("root"), FoodResidentMigrationMarker.route(n.getCompound("from")),
                FoodResidentMigrationMarker.route(n.getCompound("to")), n.getLong("epoch"), n.getUuid("operation"), n.getLong("requiredWalSequence"),n.getByteArray("residentNbt"),legacy);
        // Project the actual native inventory together with its one slot mirror, not a second spendable image.
        var chunk = new NbtCompound(); chunk.putIntArray("Position",new int[]{result.to.chunkX(),result.to.chunkZ()});
        var list = new NbtList(); list.add(FoodInventoryImage.readCanonical(result.residentNbt, FoodTransactionWal.MAX_PAYLOAD_BYTES)); chunk.put("Entities",list);
        var projection = FoodEndpointSnapshot.capture(result.to.dimension(),"entities",result.to.chunkX(),result.to.chunkZ(), canonicalResidentNbt(chunk),false);
        if(projection.endpoints().size()!=1||projection.births().size()!=(result.birth==null?0:1))throw invalid();
        FoodResidentRouteIdentity.requireProjection(result.birth,result.legacyOrigin,result.receipt,projection,result.image);
        if(!result.residentNbtHash().equals(n.getString("residentNbtHash")) || !Arrays.equals(owned,result.encode())) throw invalid();
        return result;
    }
    static void exact(NbtCompound n, Set<String> fields) { exact(n,fields,1); }
    static void exact(NbtCompound n,Set<String> fields,int schema){if((schema!=1&&schema!=2)||!n.getKeys().equals(fields)||!n.contains("schema",3)||n.getInt("schema")!=schema)throw invalid();}
    static boolean uuid(NbtCompound n,String key) { return n.contains(key,11) && n.containsUuid(key); }
    static String digest(byte[] bytes) { try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)); } catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); } }
    static IllegalArgumentException invalid() { return new IllegalArgumentException("food-resident-migration-invalid"); }
}
