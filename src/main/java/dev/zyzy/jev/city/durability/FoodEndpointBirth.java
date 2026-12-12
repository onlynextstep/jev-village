package dev.zyzy.jev.city.durability;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Set;
import java.util.UUID;

/** Independent incarnation identity; neither inventory credit nor native save proof. */
public record FoodEndpointBirth(UUID journalId, FoodEndpointReceipt.Identity identity,
                                UUID operationId, long requiredWalSequence, String headHash) {
    public static final String TAG="jev_food_birth_v1";
    public static final int SCHEMA=1;
    private static final Set<String> FIELDS=Set.of("schema","journal","identity","operation","requiredWalSequence","headHash");
    private static final Set<String> IDENTITY_FIELDS=Set.of("kind","city","dimension","endpoint","incarnation","x","y","z");
    public FoodEndpointBirth {
        validate(journalId,identity,operationId,requiredWalSequence);
        if(headHash==null || !headHash.matches("[0-9a-f]{64}")
                || !headHash.equals(digest(journalId,identity,operationId,requiredWalSequence)))throw invalid();
    }
    public static FoodEndpointBirth create(UUID journal,FoodEndpointReceipt.Identity identity,UUID operation,long sequence) {
        validate(journal,identity,operation,sequence);
        return new FoodEndpointBirth(journal,identity,operation,sequence,digest(journal,identity,operation,sequence));
    }
    private static void validate(UUID journal,FoodEndpointReceipt.Identity identity,UUID operation,long sequence) {
        if(journal==null || identity==null || operation==null || sequence<1
                || identity.kind()==FoodEndpointReceipt.Kind.ITEM)throw invalid();
    }
    private static String digest(UUID journal,FoodEndpointReceipt.Identity i,UUID operation,long sequence) {
        String canonical=String.join("\n",TAG,"1",journal.toString(),i.kind().name(),i.cityId().toString(),i.dimension(),
                i.endpointId().toString(),i.incarnation().toString(),Integer.toString(i.x()),Integer.toString(i.y()),
                Integer.toString(i.z()),operation.toString(),Long.toString(sequence));
        try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8)));}
        catch(NoSuchAlgorithmException impossible){throw new IllegalStateException(impossible);}
    }
    public NbtCompound toNbt() {
        var n=new NbtCompound();n.putInt("schema",SCHEMA);n.putUuid("journal",journalId);n.putUuid("operation",operationId);
        n.putLong("requiredWalSequence",requiredWalSequence);n.putString("headHash",headHash);
        var i=new NbtCompound();i.putString("kind",identity.kind().name());i.putUuid("city",identity.cityId());
        i.putString("dimension",identity.dimension());i.putUuid("endpoint",identity.endpointId());i.putUuid("incarnation",identity.incarnation());
        i.putInt("x",identity.x());i.putInt("y",identity.y());i.putInt("z",identity.z());n.put("identity",i);return n;
    }
    public static FoodEndpointBirth fromNbt(NbtElement element) {
        if(!(element instanceof NbtCompound n) || !n.getKeys().equals(FIELDS) || !n.contains("schema",3)
                || n.getInt("schema")!=SCHEMA || !n.contains("identity",10) || !n.contains("requiredWalSequence",4)
                || !n.contains("headHash",8))throw invalid();
        uuid(n,"journal");uuid(n,"operation");var i=n.getCompound("identity");
        if(!i.getKeys().equals(IDENTITY_FIELDS) || !i.contains("kind",8) || !i.contains("dimension",8)
                || !i.contains("x",3) || !i.contains("y",3) || !i.contains("z",3))throw invalid();
        uuid(i,"city");uuid(i,"endpoint");uuid(i,"incarnation");
        FoodEndpointReceipt.Kind kind;
        try{kind=FoodEndpointReceipt.Kind.valueOf(i.getString("kind"));}catch(IllegalArgumentException e){throw invalid();}
        return new FoodEndpointBirth(n.getUuid("journal"),new FoodEndpointReceipt.Identity(kind,i.getUuid("city"),i.getString("dimension"),
                i.getUuid("endpoint"),i.getUuid("incarnation"),i.getInt("x"),i.getInt("y"),i.getInt("z")),
                n.getUuid("operation"),n.getLong("requiredWalSequence"),n.getString("headHash"));
    }
    private static void uuid(NbtCompound n,String field){if(!n.contains(field,11) || !n.containsUuid(field))throw invalid();}
    private static IllegalArgumentException invalid(){return new IllegalArgumentException("food-birth-invalid");}
}
