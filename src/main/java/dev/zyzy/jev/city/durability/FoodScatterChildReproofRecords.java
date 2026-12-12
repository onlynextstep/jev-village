package dev.zyzy.jev.city.durability;

import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.registry.RegistryWrapper;

/** Separate settled transfer reproof claims. Exact raw admission and native
 * force/fence are established by the owner, never by this compact codec. */
public final class FoodScatterChildReproofRecords {
    private FoodScatterChildReproofRecords(){}
    public enum Role { SOURCE_ABSENCE, TARGET_CURRENT }
    public enum TargetMode { LIVE_POSITIVE, SEALED_DEATH_NEGATIVE }
    public record Context(UUID transactionId,String planHash,String pickupSealHash,long ownerOpenSequence,
            FoodEndpointReceipt targetReceipt,FoodInventoryImage targetImage,FoodEndpointBirth targetBirth,
            FoodEndpointSaveWitness.Route targetRoute,String targetRouteHeadHash,TargetMode targetMode,String deathSealHash){
        public Context{
            if(transactionId==null||!hash(planHash)||!hash(pickupSealHash)||ownerOpenSequence<1||targetReceipt==null||targetImage==null||targetImage.size()!=8
                    ||targetBirth==null||!targetBirth.identity().equals(targetReceipt.identity())||!targetBirth.journalId().equals(targetReceipt.journalId())
                    ||targetRoute==null||!"entities".equals(targetRoute.storageType())||!targetRoute.dimension().equals(targetReceipt.identity().dimension())
                    ||!hash(targetRouteHeadHash)||targetMode==null||targetMode==TargetMode.LIVE_POSITIVE&&(deathSealHash!=null||!Set.of(FoodEndpointReceipt.Phase.APPLIED,FoodEndpointReceipt.Phase.BASELINE).contains(targetReceipt.phase()))
                    ||targetMode==TargetMode.SEALED_DEATH_NEGATIVE&&(!hash(deathSealHash)||targetReceipt.phase()!=FoodEndpointReceipt.Phase.DESTROYED))throw invalid();
        }
        public NbtCompound toNbt(){var n=FoodScatterSaveEvidence.base();n.putUuid("transaction",transactionId);n.putString("planHash",planHash);n.putString("pickupSealHash",pickupSealHash);n.putLong("ownerOpenSequence",ownerOpenSequence);n.put("targetReceipt",targetReceipt.toNbt());n.putByteArray("targetImage",targetImage.bytes());n.put("targetBirth",targetBirth.toNbt());n.put("targetRoute",FoodScatterSaveEvidence.routeNbt(targetRoute));n.putString("targetRouteHeadHash",targetRouteHeadHash);n.putString("targetMode",targetMode.name());if(deathSealHash!=null)n.putString("deathSealHash",deathSealHash);return n;}
        public String headHash(){return digest(toNbt());}
        public static Context fromNbt(NbtElement raw,RegistryWrapper.WrapperLookup lookup){var fields=new HashSet<>(Set.of("schema","transaction","planHash","pickupSealHash","ownerOpenSequence","targetReceipt","targetImage","targetBirth","targetRoute","targetRouteHeadHash","targetMode"));if(raw instanceof NbtCompound v&&v.contains("deathSealHash"))fields.add("deathSealHash");var n=FoodScatterSaveEvidence.compound(raw,fields);FoodScatterSaveEvidence.uuid(n,"transaction");FoodScatterSaveEvidence.types(n,8,"planHash","pickupSealHash","targetRouteHeadHash","targetMode");FoodScatterSaveEvidence.types(n,4,"ownerOpenSequence");FoodScatterSaveEvidence.types(n,10,"targetReceipt","targetBirth","targetRoute");FoodScatterSaveEvidence.types(n,7,"targetImage");if(n.contains("deathSealHash"))FoodScatterSaveEvidence.types(n,8,"deathSealHash");var image=FoodInventoryImage.fromBytes(n.getByteArray("targetImage"));image.decodeStacks(lookup);return new Context(n.getUuid("transaction"),n.getString("planHash"),n.getString("pickupSealHash"),n.getLong("ownerOpenSequence"),FoodEndpointReceipt.fromNbt(n.get("targetReceipt")),image,FoodEndpointBirth.fromNbt(n.get("targetBirth")),FoodScatterSaveEvidence.route(n.get("targetRoute")),n.getString("targetRouteHeadHash"),TargetMode.valueOf(n.getString("targetMode")),n.contains("deathSealHash")?n.getString("deathSealHash"):null);}
    }
    public interface Payload{Context context();String parentHash();long requiredWalSequence();NbtCompound toNbt();default byte[] encode(){return FoodInventoryImage.canonicalBytes(toNbt(),FoodTransactionWal.MAX_PAYLOAD_BYTES);}default String headHash(){return FoodResidentMigrationPlan.digest(encode());}}
    public record Capture(Context context,Role role,FoodScatterSaveEvidence.CaptureKey capture,String manifestHash,String parentHash,long requiredWalSequence) implements Payload{
        public Capture{common(context,parentHash,requiredWalSequence);if(role==null||capture==null||!hash(manifestHash))throw invalid();}
        public static Capture create(Context c,Role r,FoodScatterSaveEvidence.CaptureKey key,String parent,long seq){return new Capture(c,r,key,manifest(c,r,key),parent,seq);}
        public NbtCompound toNbt(){var n=base("CAPTURE",this);n.putString("role",role.name());n.put("capture",capture.toNbt());n.putString("manifestHash",manifestHash);return n;}
        public static Capture decode(byte[] raw,RegistryWrapper.WrapperLookup lookup){var n=read(raw,"CAPTURE",Set.of("role","capture","manifestHash"));FoodScatterSaveEvidence.types(n,8,"role","manifestHash");FoodScatterSaveEvidence.types(n,10,"capture");return canonical(raw,new Capture(Context.fromNbt(n.get("context"),lookup),Role.valueOf(n.getString("role")),FoodScatterSaveEvidence.CaptureKey.fromNbt(n.get("capture")),n.getString("manifestHash"),n.getString("parentHash"),n.getLong("requiredWalSequence")));}
    }
    public record Saved(Context context,Role role,String captureHash,FoodScatterSaveEvidence.PositiveCapture proof,FoodScatterSaveEvidence.FenceCut fence,String manifestHash,String parentHash,long requiredWalSequence) implements Payload{
        public Saved{common(context,parentHash,requiredWalSequence);if(role==null||!hash(captureHash)||proof==null||fence==null||!hash(manifestHash))throw invalid();fence.requireCoverage(proof.capture());}
        public static Saved create(Capture c,FoodScatterSaveEvidence.PositiveCapture p,FoodScatterSaveEvidence.FenceCut f,String parent,long seq){return new Saved(c.context(),c.role(),c.headHash(),p,f,c.manifestHash(),parent,seq);}
        public NbtCompound toNbt(){var n=base("SAVED",this);n.putString("role",role.name());n.putString("captureHash",captureHash);n.put("proof",proof.toNbt());n.put("fence",fence.toNbt());n.putString("manifestHash",manifestHash);return n;}
        public static Saved decode(byte[] raw,RegistryWrapper.WrapperLookup lookup){var n=read(raw,"SAVED",Set.of("role","captureHash","proof","fence","manifestHash"));FoodScatterSaveEvidence.types(n,8,"role","captureHash","manifestHash");FoodScatterSaveEvidence.types(n,10,"proof","fence");return canonical(raw,new Saved(Context.fromNbt(n.get("context"),lookup),Role.valueOf(n.getString("role")),n.getString("captureHash"),FoodScatterSaveEvidence.PositiveCapture.fromNbt(n.get("proof")),FoodScatterSaveEvidence.FenceCut.fromNbt(n.get("fence")),n.getString("manifestHash"),n.getString("parentHash"),n.getLong("requiredWalSequence")));}
    }
    public record Verified(Context context,String sourceSavedHash,String targetSavedHash,String parentHash,long requiredWalSequence) implements Payload{
        public Verified{common(context,parentHash,requiredWalSequence);if(!hash(sourceSavedHash)||!hash(targetSavedHash))throw invalid();}
        public static Verified create(Context c,Saved source,Saved target,String parent,long seq){return new Verified(c,source.headHash(),target.headHash(),parent,seq);}
        public NbtCompound toNbt(){var n=base("VERIFIED",this);n.putString("sourceSavedHash",sourceSavedHash);n.putString("targetSavedHash",targetSavedHash);return n;}
        public static Verified decode(byte[] raw,RegistryWrapper.WrapperLookup lookup){var n=read(raw,"VERIFIED",Set.of("sourceSavedHash","targetSavedHash"));FoodScatterSaveEvidence.types(n,8,"sourceSavedHash","targetSavedHash");return canonical(raw,new Verified(Context.fromNbt(n.get("context"),lookup),n.getString("sourceSavedHash"),n.getString("targetSavedHash"),n.getString("parentHash"),n.getLong("requiredWalSequence")));}
    }
    public static Context context(FoodTransactionJournalIndex index,UUID tx,FoodInventoryImage actual){var pickup=index.childPickup(tx);if(pickup==null||pickup.seal()==null)throw invalid();UUID id=pickup.plan().targetUuid();var current=index.endpoint(id);var route=index.routeHead(id);var born=index.birth(id);var death=index.death(id);if(current==null||route==null||born==null)throw invalid();var childDeath=index.childPickupDeathForTarget(id);var mode=death==null&&childDeath==null?TargetMode.LIVE_POSITIVE:TargetMode.SEALED_DEATH_NEGATIVE;var deathHash=death!=null?(death.seal()==null?null:death.seal().headHash()):childDeath==null||childDeath.seal()==null?null:childDeath.seal().headHash();var c=new Context(tx,pickup.plan().headHash(),pickup.seal().headHash(),index.ownerOpenSequence(),current.receipt(),actual,born.birth(),route.route(),route.headHash(),mode,deathHash);index.requireChildReproofContext(c);return c;}
    public static FoodTransactionWal.Event event(FoodScatterChildPickupPlan plan,FoodTransactionWal.Kind kind,Payload p){if(!isKind(kind)||!plan.transactionId().equals(p.context().transactionId()))throw invalid();return FoodTransactionWal.Event.capture(kind,plan.transactionId(),plan.originalOrigin().scatterOperation(),p.encode());}
    public static boolean isKind(FoodTransactionWal.Kind k){return k!=null&&switch(k){case CHILD_REPROOF_CAPTURE,CHILD_REPROOF_SAVED,CHILD_REPROOF_VERIFIED->true;default->false;};}
    public static String manifest(Context c,Role r,FoodScatterSaveEvidence.CaptureKey key){var n=FoodScatterSaveEvidence.base();n.putString("contextHash",c.headHash());n.putString("role",r.name());n.put("capture",key.toNbt());return digest(n);}
    private static String digest(NbtCompound n){return FoodResidentMigrationPlan.digest(FoodInventoryImage.canonicalBytes(n,FoodTransactionWal.MAX_PAYLOAD_BYTES));}
    private static boolean hash(String s){return FoodScatterSaveEvidence.hash(s);}
    private static void common(Context c,String parent,long seq){if(c==null||!hash(parent)||seq<=c.ownerOpenSequence())throw invalid();}
    private static NbtCompound base(String type,Payload p){var n=FoodScatterSaveEvidence.base();n.putString("record",type);n.put("context",p.context().toNbt());n.putString("parentHash",p.parentHash());n.putLong("requiredWalSequence",p.requiredWalSequence());return n;}
    private static NbtCompound read(byte[] raw,String type,Set<String> extra){var fields=new HashSet<>(Set.of("schema","record","context","parentHash","requiredWalSequence"));fields.addAll(extra);var n=FoodScatterSaveEvidence.compound(FoodInventoryImage.readCanonical(raw,FoodTransactionWal.MAX_PAYLOAD_BYTES),fields);FoodScatterSaveEvidence.types(n,8,"record","parentHash");FoodScatterSaveEvidence.types(n,10,"context");FoodScatterSaveEvidence.types(n,4,"requiredWalSequence");if(!type.equals(n.getString("record")))throw invalid();return n;}
    private static <T extends Payload>T canonical(byte[] bytes,T value){if(!Arrays.equals(bytes,value.encode()))throw invalid();return value;}
    static IllegalArgumentException invalid(){return new IllegalArgumentException("food-child-reproof-invalid");}
}
