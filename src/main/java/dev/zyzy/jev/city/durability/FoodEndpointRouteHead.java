package dev.zyzy.jev.city.durability;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.registry.RegistryWrapper;

/** Immutable route intent. Neither a native-save witness, a migration permit nor an inventory credit. */
public record FoodEndpointRouteHead(FoodEndpointBirth birth, FoodEndpointReceipt receipt,
                                    FoodInventoryImage image, UUID rootUuid,
                                    FoodEndpointSaveWitness.Route route, long epoch,
                                    UUID operationId, long requiredWalSequence, FoodLegacyResidentRouteOrigin legacyOrigin) {
    public static final int SCHEMA = 1;
    private static final Set<String> FIELDS = Set.of("schema", "birth", "receipt", "image", "root",
            "route", "epoch", "operation", "requiredWalSequence", "headHash");
    private static final Set<String> ROUTE_FIELDS = Set.of("dimension", "storageType", "chunkX", "chunkZ");

    public FoodEndpointRouteHead(FoodEndpointBirth birth,FoodEndpointReceipt receipt,FoodInventoryImage image,UUID rootUuid,
            FoodEndpointSaveWitness.Route route,long epoch,UUID operationId,long requiredWalSequence){
        this(birth,receipt,image,rootUuid,route,epoch,operationId,requiredWalSequence,null);
    }
    public FoodEndpointRouteHead {
        FoodResidentRouteIdentity.requireScope(birth,legacyOrigin,receipt);
        if(image==null||rootUuid==null||route==null||operationId==null||epoch<1||image.size()!=8
                ||receipt.phase()!=FoodEndpointReceipt.Phase.APPLIED||receipt.transactionId()==null
                ||!rootUuid.equals(receipt.identity().endpointId())||!route.dimension().equals(receipt.identity().dimension())
                ||!route.storageType().equals("entities")||requiredWalSequence<=receipt.requiredWalSequence()
                ||operationId.equals(receipt.operationId())||operationId.equals(receipt.transactionId()))throw invalid();
        if(birth!=null){if(requiredWalSequence<=birth.requiredWalSequence()||operationId.equals(birth.operationId()))throw invalid();}
        else if(epoch==1){
            if(!route.equals(legacyOrigin.route())||!receipt.equals(legacyOrigin.receipt())
                    ||!Arrays.equals(image.bytes(),legacyOrigin.image().bytes())||!operationId.equals(legacyOrigin.operationId())
                    ||requiredWalSequence!=legacyOrigin.requiredWalSequence())throw invalid();
        }else if(requiredWalSequence<=legacyOrigin.requiredWalSequence()||operationId.equals(legacyOrigin.operationId()))throw invalid();
    }

    private NbtCompound unsignedNbt() {
        var n = new NbtCompound(); n.putInt("schema", legacyOrigin==null?SCHEMA:2);
        if(birth!=null)n.put("birth", birth.toNbt());else n.put("legacyOrigin",legacyOrigin.toNbt()); n.put("receipt", receipt.toNbt()); n.putByteArray("image", image.bytes());
        n.putUuid("root", rootUuid); n.putLong("epoch", epoch); n.putUuid("operation", operationId);
        n.putLong("requiredWalSequence", requiredWalSequence);
        var r = new NbtCompound(); r.putString("dimension", route.dimension()); r.putString("storageType", route.storageType());
        r.putInt("chunkX", route.chunkX()); r.putInt("chunkZ", route.chunkZ()); n.put("route", r); return n;
    }

    /** SHA-256 over the canonical complete schema-1 NBT excluding only this digest field. */
    public String headHash() {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(
                    FoodInventoryImage.canonicalBytes(unsignedNbt(), FoodTransactionWal.MAX_PAYLOAD_BYTES)));
        } catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }

    public NbtCompound toNbt() { var n = unsignedNbt(); n.putString("headHash", headHash()); return n; }
    public byte[] encode() { return FoodInventoryImage.canonicalBytes(toNbt(), FoodTransactionWal.MAX_PAYLOAD_BYTES); }

    /** Registry-sensitive validation must run on the actual owner thread; it does not access world objects. */
    public static FoodEndpointRouteHead fromNbt(NbtElement element, RegistryWrapper.WrapperLookup lookup) {
        if (!(element instanceof NbtCompound n) || !n.getKeys().equals(fields(n))
                || !n.contains("schema", 3) || (n.getInt("schema") != SCHEMA && n.getInt("schema") != 2)
                || !n.contains(n.getInt("schema")==1?"birth":"legacyOrigin", 10) || !n.contains("receipt", 10) || !n.contains("image", 7)
                || !n.contains("root", 11) || !n.containsUuid("root") || !n.contains("route", 10)
                || !n.contains("epoch", 4) || !n.contains("operation", 11) || !n.containsUuid("operation")
                || !n.contains("requiredWalSequence", 4) || !n.contains("headHash", 8) || lookup == null) throw invalid();
        var r = n.getCompound("route");
        if (!r.getKeys().equals(ROUTE_FIELDS) || !r.contains("dimension", 8) || !r.contains("storageType", 8)
                || !r.contains("chunkX", 3) || !r.contains("chunkZ", 3)) throw invalid();
        var image = FoodInventoryImage.fromBytes(n.getByteArray("image")); image.decodeStacks(lookup);
        var legacy=n.getInt("schema")==2?FoodLegacyResidentRouteOrigin.fromNbt(n.get("legacyOrigin")):null;
        if(legacy!=null)legacy.image().decodeStacks(lookup);
        var result = new FoodEndpointRouteHead(legacy==null?FoodEndpointBirth.fromNbt(n.get("birth")):null,
                FoodEndpointReceipt.fromNbt(n.get("receipt")), image, n.getUuid("root"),
                new FoodEndpointSaveWitness.Route(r.getString("dimension"), r.getString("storageType"), r.getInt("chunkX"), r.getInt("chunkZ")),
                n.getLong("epoch"), n.getUuid("operation"), n.getLong("requiredWalSequence"),legacy);
        if (!result.headHash().equals(n.getString("headHash"))) throw invalid(); return result;
    }

    public static FoodEndpointRouteHead decode(byte[] bytes, RegistryWrapper.WrapperLookup lookup) {
        if (bytes == null) throw invalid();
        byte[] owned = bytes.clone();
        var result = fromNbt(FoodInventoryImage.readCanonical(owned, FoodTransactionWal.MAX_PAYLOAD_BYTES), lookup);
        if (!Arrays.equals(owned, result.encode())) throw invalid(); return result;
    }

    private static Set<String> fields(NbtCompound n){
        if(n.getInt("schema")!=2)return FIELDS;var fields=new java.util.HashSet<>(FIELDS);fields.remove("birth");fields.add("legacyOrigin");return Set.copyOf(fields);
    }
    private static IllegalArgumentException invalid() { return new IllegalArgumentException("food-endpoint-route-head-invalid"); }
}
