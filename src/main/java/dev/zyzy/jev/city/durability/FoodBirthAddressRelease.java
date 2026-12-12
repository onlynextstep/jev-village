package dev.zyzy.jev.city.durability;

import java.util.Arrays;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.RegistryWrapper;

/** Forced owner claim following actual cancellation save proof; replay alone never unlocks. */
public record FoodBirthAddressRelease(FoodBirthCleanupPlan plan,UUID releaseOperation,long requiredWalSequence) {
    public FoodBirthAddressRelease {
        if(plan==null||releaseOperation==null||requiredWalSequence<=plan.marker().requiredWalSequence()
                ||releaseOperation.equals(plan.marker().operationId())||releaseOperation.equals(plan.marker().cancellationOperation())
                ||releaseOperation.equals(plan.marker().birth().operationId()))throw invalid();
    }
    public byte[] encode(){var n=new NbtCompound();n.putInt("schema",1);n.putByteArray("plan",plan.encode());
        n.putUuid("releaseOperation",releaseOperation);n.putLong("requiredWalSequence",requiredWalSequence);
        return FoodInventoryImage.canonicalBytes(n,FoodTransactionWal.MAX_PAYLOAD_BYTES);}
    public static FoodBirthAddressRelease decode(byte[] bytes,RegistryWrapper.WrapperLookup lookup){
        if(bytes==null)throw invalid();byte[] owned=bytes.clone();var n=FoodInventoryImage.readCanonical(owned,FoodTransactionWal.MAX_PAYLOAD_BYTES);
        if(!n.getKeys().equals(Set.of("schema","plan","releaseOperation","requiredWalSequence"))||!n.contains("schema",3)||n.getInt("schema")!=1
                ||!n.contains("plan",7)||!n.containsUuid("releaseOperation")||!n.contains("requiredWalSequence",4))throw invalid();
        var result=new FoodBirthAddressRelease(FoodBirthCleanupPlan.decode(n.getByteArray("plan"),lookup),n.getUuid("releaseOperation"),n.getLong("requiredWalSequence"));
        if(!Arrays.equals(owned,result.encode()))throw invalid();return result;
    }
    private static IllegalArgumentException invalid(){return new IllegalArgumentException("food-birth-address-release-invalid");}
}
