package dev.zyzy.jev.city.durability;

import java.util.Arrays;
import java.util.Set;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.RegistryWrapper;

/** Frozen current-object cleanup intent. Never a restoration source, save proof or address release. */
public record FoodBirthCleanupPlan(FoodBirthCancellation marker,FoodInventoryImage image,
                                  FoodEndpointSaveWitness.Route route) {
    public FoodBirthCleanupPlan {
        if(marker==null||image==null||route==null)throw invalid();
        var id=marker.identity();
        if(image.size()!=(id.kind()==FoodEndpointReceipt.Kind.BARREL?27:8)
                ||!id.dimension().equals(route.dimension())
                ||!route.storageType().equals(id.kind()==FoodEndpointReceipt.Kind.BARREL?"chunk":"entities")
                ||id.kind()==FoodEndpointReceipt.Kind.BARREL&&((id.x()>>4)!=route.chunkX()||(id.z()>>4)!=route.chunkZ()))throw invalid();
        // A resident passenger is saved through its root vehicle route, not its own Pos.
    }
    public byte[] encode() {
        var n=new NbtCompound();n.putInt("schema",1);n.put("marker",marker.toNbt());n.putByteArray("image",image.bytes());
        var r=new NbtCompound();r.putString("dimension",route.dimension());r.putString("storageType",route.storageType());
        r.putInt("chunkX",route.chunkX());r.putInt("chunkZ",route.chunkZ());n.put("route",r);
        return FoodInventoryImage.canonicalBytes(n,FoodTransactionWal.MAX_PAYLOAD_BYTES);
    }
    public static FoodBirthCleanupPlan decode(byte[] bytes,RegistryWrapper.WrapperLookup lookup) {
        if(bytes==null)throw invalid();byte[] owned=bytes.clone();var n=FoodInventoryImage.readCanonical(owned,FoodTransactionWal.MAX_PAYLOAD_BYTES);
        if(!n.getKeys().equals(Set.of("schema","marker","image","route"))||!n.contains("schema",3)||n.getInt("schema")!=1
                ||!n.contains("marker",10)||!n.contains("image",7)||!n.contains("route",10))throw invalid();
        var r=n.getCompound("route");
        if(!r.getKeys().equals(Set.of("dimension","storageType","chunkX","chunkZ"))||!r.contains("dimension",8)
                ||!r.contains("storageType",8)||!r.contains("chunkX",3)||!r.contains("chunkZ",3))throw invalid();
        var image=FoodInventoryImage.fromBytes(n.getByteArray("image"));image.decodeStacks(lookup);
        var result=new FoodBirthCleanupPlan(FoodBirthCancellation.fromNbt(n.get("marker")),image,
                new FoodEndpointSaveWitness.Route(r.getString("dimension"),r.getString("storageType"),r.getInt("chunkX"),r.getInt("chunkZ")));
        if(!Arrays.equals(owned,result.encode()))throw invalid();return result;
    }
    private static IllegalArgumentException invalid(){return new IllegalArgumentException("food-birth-cleanup-plan-invalid");}
}
