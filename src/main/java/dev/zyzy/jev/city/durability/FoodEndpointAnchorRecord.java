package dev.zyzy.jev.city.durability;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.RegistryWrapper;
import java.util.Arrays;
import java.util.Set;

/** Actual initial endpoint/asset/incarnation/route and full inventory; no second inventory. */
public record FoodEndpointAnchorRecord(FoodEndpointReceipt receipt, FoodInventoryImage image, FoodEndpointBirth birth) {
    public FoodEndpointAnchorRecord(FoodEndpointReceipt receipt,FoodInventoryImage image){this(receipt,image,null);}
    public FoodEndpointAnchorRecord {
        if (receipt==null || image==null
                || !(receipt.phase()==FoodEndpointReceipt.Phase.ANCHOR || receipt.phase().name().equals("BASELINE"))
                || !receipt.imageHash().equals(image.digest())
                || (receipt.identity().kind()==FoodEndpointReceipt.Kind.RESIDENT ? image.size()!=8
                    : receipt.identity().kind()!=FoodEndpointReceipt.Kind.BARREL || image.size()!=27))
            throw new IllegalArgumentException("food-anchor-invalid");
        if(birth!=null && (!birth.journalId().equals(receipt.journalId()) || !birth.identity().equals(receipt.identity())
                || birth.requiredWalSequence()>=receipt.requiredWalSequence()))throw new IllegalArgumentException("food-anchor-birth-invalid");
    }
    public byte[] encode() {
        var root=new NbtCompound();root.putInt("schema",birth==null?1:2);root.put("receipt",receipt.toNbt());
        if(birth!=null)root.put("birth",birth.toNbt());
        root.putByteArray("image",image.bytes());
        return FoodInventoryImage.canonicalBytes(root,FoodTransactionWal.MAX_PAYLOAD_BYTES);
    }
    /** Only the owner thread resolves item registries. */
    public static FoodEndpointAnchorRecord decode(byte[] bytes,RegistryWrapper.WrapperLookup lookup) {
        byte[] owned=bytes.clone();var root=FoodInventoryImage.readCanonical(owned,FoodTransactionWal.MAX_PAYLOAD_BYTES);
        if(!root.contains("schema",3) || !(root.getInt("schema")==1 && root.getKeys().equals(Set.of("schema","receipt","image"))
                || root.getInt("schema")==2 && root.getKeys().equals(Set.of("schema","receipt","image","birth")) && root.contains("birth",10))
                || !root.contains("receipt",10) || !root.contains("image",7))
            throw new IllegalArgumentException("food-anchor-invalid");
        var image=FoodInventoryImage.fromBytes(root.getByteArray("image"));image.decodeStacks(lookup);
        var result=new FoodEndpointAnchorRecord(FoodEndpointReceipt.fromNbt(root.get("receipt")),image,
                root.getInt("schema")==2?FoodEndpointBirth.fromNbt(root.get("birth")):null);
        if(!Arrays.equals(owned,result.encode()))throw new IllegalArgumentException("food-anchor-noncanonical");
        return result;
    }
}
