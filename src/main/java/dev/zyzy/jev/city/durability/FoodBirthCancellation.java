package dev.zyzy.jev.city.durability;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;

/** Immutable cancellation metadata; neither inventory credit nor address-release authority. */
public record FoodBirthCancellation(FoodEndpointBirth birth, UUID cancellationOperation, UUID operationId,
                                    long requiredWalSequence, String headHash) {
    public static final String TAG="jev_food_birth_cancel_v1";
    public static final int SCHEMA=1;
    private static final Set<String> FIELDS=Set.of("schema","birth","cancellationOperation","operation","requiredWalSequence","headHash");
    public FoodBirthCancellation {
        validate(birth,cancellationOperation,operationId,requiredWalSequence);
        if(headHash==null||!headHash.matches("[0-9a-f]{64}")
                ||!headHash.equals(digest(birth,cancellationOperation,operationId,requiredWalSequence)))throw invalid();
    }
    public static FoodBirthCancellation create(FoodEndpointBirth birth,UUID cancellationOperation,UUID operation,long sequence) {
        validate(birth,cancellationOperation,operation,sequence);
        return new FoodBirthCancellation(birth,cancellationOperation,operation,sequence,digest(birth,cancellationOperation,operation,sequence));
    }
    public FoodEndpointReceipt.Identity identity(){return birth.identity();}
    public UUID journalId(){return birth.journalId();}
    private static void validate(FoodEndpointBirth birth,UUID cancellation,UUID operation,long sequence) {
        if(birth==null||cancellation==null||operation==null||operation.equals(cancellation)
                ||operation.equals(birth.operationId())||cancellation.equals(birth.operationId())||sequence<=birth.requiredWalSequence())throw invalid();
    }
    private static String digest(FoodEndpointBirth birth,UUID cancellation,UUID operation,long sequence) {
        // The strictly validated birth hash binds all original identity and journal fields.
        String canonical=String.join("\n",TAG,"1",birth.headHash(),cancellation.toString(),operation.toString(),Long.toString(sequence));
        try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8)));}
        catch(NoSuchAlgorithmException impossible){throw new IllegalStateException(impossible);}
    }
    public NbtCompound toNbt() {
        var n=new NbtCompound();n.putInt("schema",SCHEMA);n.put("birth",birth.toNbt());n.putUuid("cancellationOperation",cancellationOperation);n.putUuid("operation",operationId);
        n.putLong("requiredWalSequence",requiredWalSequence);n.putString("headHash",headHash);return n;
    }
    public static FoodBirthCancellation fromNbt(NbtElement element) {
        if(!(element instanceof NbtCompound n)||!n.getKeys().equals(FIELDS)||!n.contains("schema",3)
                ||n.getInt("schema")!=SCHEMA||!n.contains("birth",10)||!n.contains("cancellationOperation",11)||!n.containsUuid("cancellationOperation")
                ||!n.contains("operation",11)||!n.containsUuid("operation")
                ||!n.contains("requiredWalSequence",4)||!n.contains("headHash",8))throw invalid();
        return new FoodBirthCancellation(FoodEndpointBirth.fromNbt(n.get("birth")),n.getUuid("cancellationOperation"),n.getUuid("operation"),
                n.getLong("requiredWalSequence"),n.getString("headHash"));
    }
    private static IllegalArgumentException invalid(){return new IllegalArgumentException("food-birth-cancellation-invalid");}
}
