package dev.zyzy.jev.city.durability;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.RegistryWrapper;
import java.util.Arrays;
import java.util.Set;

/** Frozen full-slot registration image, not a second spendable inventory or restoration source. */
public record FoodEndpointBirthRecord(FoodEndpointBirth birth,FoodInventoryImage image) {
    public FoodEndpointBirthRecord {
        if(birth==null || image==null || image.size()!=(birth.identity().kind()==FoodEndpointReceipt.Kind.RESIDENT?8:27))
            throw new IllegalArgumentException("food-birth-record-invalid");
    }
    public byte[] encode(){var n=new NbtCompound();n.putInt("schema",1);n.put("birth",birth.toNbt());n.putByteArray("image",image.bytes());
        return FoodInventoryImage.canonicalBytes(n,FoodTransactionWal.MAX_PAYLOAD_BYTES);}
    public static FoodEndpointBirthRecord decode(byte[] bytes,RegistryWrapper.WrapperLookup lookup) {
        byte[] owned=bytes.clone();var n=FoodInventoryImage.readCanonical(owned,FoodTransactionWal.MAX_PAYLOAD_BYTES);
        if(!n.getKeys().equals(Set.of("schema","birth","image")) || !n.contains("schema",3) || n.getInt("schema")!=1
                || !n.contains("birth",10) || !n.contains("image",7))throw new IllegalArgumentException("food-birth-record-invalid");
        var image=FoodInventoryImage.fromBytes(n.getByteArray("image"));image.decodeStacks(lookup);
        var result=new FoodEndpointBirthRecord(FoodEndpointBirth.fromNbt(n.get("birth")),image);
        if(!Arrays.equals(owned,result.encode()))throw new IllegalArgumentException("food-birth-record-noncanonical");return result;
    }
}
