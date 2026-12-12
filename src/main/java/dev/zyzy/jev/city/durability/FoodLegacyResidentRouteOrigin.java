package dev.zyzy.jev.city.durability;

import java.util.Arrays;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;

/** Immutable historical provenance. A read manifest is not a native-save proof or a birth. */
public record FoodLegacyResidentRouteOrigin(FoodEndpointReceipt receipt, FoodEndpointSaveWitness.Route route,
        FoodInventoryImage image, long sealedWalSequence, String chunkReadDigest, String residentNbtDigest,
        String scanManifestDigest, int scannedChunks, int matchingResidents, UUID readSession,
        UUID operationId, long requiredWalSequence) {
    public static final int MAX_SCANNED_CHUNKS = 4096;
    private static final Set<String> FIELDS = Set.of("schema","receipt","route","image","sealedWalSequence",
            "chunkReadDigest","residentNbtDigest","scanManifestDigest","scannedChunks","matchingResidents",
            "readSession","operation","requiredWalSequence","headHash");
    public FoodLegacyResidentRouteOrigin {
        if(receipt==null||route==null||image==null||image.size()!=8||receipt.identity().kind()!=FoodEndpointReceipt.Kind.RESIDENT
                ||receipt.phase()!=FoodEndpointReceipt.Phase.APPLIED||receipt.transactionId()==null
                ||!route.dimension().equals(receipt.identity().dimension())||!route.storageType().equals("entities")
                ||route.chunkX()!=(receipt.identity().x()>>4)||route.chunkZ()!=(receipt.identity().z()>>4)
                ||sealedWalSequence<=receipt.requiredWalSequence()||requiredWalSequence<=sealedWalSequence
                ||!FoodResidentMigrationMarker.hash(chunkReadDigest)||!FoodResidentMigrationMarker.hash(residentNbtDigest)
                ||!FoodResidentMigrationMarker.hash(scanManifestDigest)||scannedChunks<1||scannedChunks>MAX_SCANNED_CHUNKS
                ||matchingResidents!=1||readSession==null||operationId==null||operationId.equals(receipt.operationId())
                ||operationId.equals(receipt.transactionId()))throw invalid();
    }
    public UUID journalId(){return receipt.journalId();}
    public FoodEndpointReceipt.Identity identity(){return receipt.identity();}
    @Override public boolean equals(Object other){return other instanceof FoodLegacyResidentRouteOrigin origin&&Arrays.equals(encode(),origin.encode());}
    @Override public int hashCode(){return headHash().hashCode();}
    private NbtCompound unsignedNbt(){
        var n=new NbtCompound();n.putInt("schema",1);n.put("receipt",receipt.toNbt());n.put("route",FoodResidentMigrationMarker.routeNbt(route));
        n.putByteArray("image",image.bytes());n.putLong("sealedWalSequence",sealedWalSequence);
        n.putString("chunkReadDigest",chunkReadDigest);n.putString("residentNbtDigest",residentNbtDigest);n.putString("scanManifestDigest",scanManifestDigest);
        n.putInt("scannedChunks",scannedChunks);n.putInt("matchingResidents",matchingResidents);n.putUuid("readSession",readSession);
        n.putUuid("operation",operationId);n.putLong("requiredWalSequence",requiredWalSequence);return n;
    }
    public String headHash(){return FoodResidentMigrationPlan.digest(FoodInventoryImage.canonicalBytes(unsignedNbt(),FoodTransactionWal.MAX_PAYLOAD_BYTES));}
    public NbtCompound toNbt(){var n=unsignedNbt();n.putString("headHash",headHash());return n;}
    public byte[] encode(){return FoodInventoryImage.canonicalBytes(toNbt(),FoodTransactionWal.MAX_PAYLOAD_BYTES);}
    public static FoodLegacyResidentRouteOrigin fromNbt(NbtElement element){
        if(!(element instanceof NbtCompound n)||!n.getKeys().equals(FIELDS)||!n.contains("schema",3)||n.getInt("schema")!=1
                ||!n.contains("receipt",10)||!n.contains("route",10)||!n.contains("image",7)||!n.contains("sealedWalSequence",4)
                ||!n.contains("chunkReadDigest",8)||!n.contains("residentNbtDigest",8)||!n.contains("scanManifestDigest",8)
                ||!n.contains("scannedChunks",3)||!n.contains("matchingResidents",3)||!FoodResidentMigrationPlan.uuid(n,"readSession")
                ||!FoodResidentMigrationPlan.uuid(n,"operation")||!n.contains("requiredWalSequence",4)||!n.contains("headHash",8))throw invalid();
        var result=new FoodLegacyResidentRouteOrigin(FoodEndpointReceipt.fromNbt(n.get("receipt")),FoodResidentMigrationMarker.route(n.getCompound("route")),
                FoodInventoryImage.fromBytes(n.getByteArray("image")),n.getLong("sealedWalSequence"),n.getString("chunkReadDigest"),n.getString("residentNbtDigest"),
                n.getString("scanManifestDigest"),n.getInt("scannedChunks"),n.getInt("matchingResidents"),n.getUuid("readSession"),n.getUuid("operation"),n.getLong("requiredWalSequence"));
        if(!result.headHash().equals(n.getString("headHash")))throw invalid();return result;
    }
    public static FoodLegacyResidentRouteOrigin decode(byte[] bytes){
        if(bytes==null)throw invalid();var owned=bytes.clone();var result=fromNbt(FoodInventoryImage.readCanonical(owned,FoodTransactionWal.MAX_PAYLOAD_BYTES));
        if(!Arrays.equals(owned,result.encode()))throw invalid();return result;
    }
    private static IllegalArgumentException invalid(){return new IllegalArgumentException("food-legacy-resident-route-origin-invalid");}
}
