package dev.zyzy.jev.city.durability;

import java.util.*;
import net.minecraft.nbt.*;

/** Compact forced capture intentions and native evidence claims for death only.
 * An immutable record never establishes native IO by itself. */
public final class FoodActiveChildPickupDeathRecords {
    private FoodActiveChildPickupDeathRecords(){}
    public enum Role { SOURCE, TARGET_ABSENCE }
    public enum SourceState { ORIGINAL, TRANSFERRED, DESTROYED }
    /** Current lawful source obligation; fixed death Plan/Seal are not rewritten
     * when a cancelled item's later legitimate pickup succeeds. */
    public record SourceAuthority(SourceState state,UUID successorTransaction,FoodEndpointReceipt receipt,
            FoodInventoryImage image,String terminalHash) {
        public SourceAuthority {if(state==null||successorTransaction==null||receipt==null||image==null||image.size()!=1||!FoodScatterSaveEvidence.hash(terminalHash)||!receipt.imageHash().equals(image.digest()))throw invalid();
            if(state==SourceState.ORIGINAL){if(receipt.phase()!=FoodEndpointReceipt.Phase.ANCHOR)throw invalid();}
            else if(!FoodInventoryImage.readCanonical(image.bytes(),FoodInventoryImage.MAX_BYTES).getList("slots",10).getCompound(0).contains("empty")||receipt.phase()!=(state==SourceState.TRANSFERRED?FoodEndpointReceipt.Phase.APPLIED:FoodEndpointReceipt.Phase.DESTROYED))throw invalid();}
        public boolean presenceRequired(){return state==SourceState.ORIGINAL;}
        public NbtCompound toNbt(){var n=FoodScatterSaveEvidence.base();n.putString("state",state.name());n.putUuid("successorTransaction",successorTransaction);n.put("receipt",receipt.toNbt());n.putByteArray("image",image.bytes());n.putString("terminalHash",terminalHash);return n;}
        public byte[] encode(){return FoodInventoryImage.canonicalBytes(toNbt(),FoodTransactionWal.MAX_PAYLOAD_BYTES);}
        public String headHash(){return FoodResidentMigrationPlan.digest(encode());}
        public static SourceAuthority fromNbt(NbtElement raw){var n=FoodScatterSaveEvidence.compound(raw,Set.of("schema","state","successorTransaction","receipt","image","terminalHash"));FoodScatterSaveEvidence.types(n,8,"state","terminalHash");FoodScatterSaveEvidence.uuid(n,"successorTransaction");FoodScatterSaveEvidence.types(n,10,"receipt");FoodScatterSaveEvidence.types(n,7,"image");return new SourceAuthority(SourceState.valueOf(n.getString("state")),n.getUuid("successorTransaction"),FoodEndpointReceipt.fromNbt(n.get("receipt")),FoodInventoryImage.fromBytes(n.getByteArray("image")),n.getString("terminalHash"));}
    }
    public interface Payload {
        UUID operationId();String planHash();String parentHash();long requiredWalSequence();NbtCompound toNbt();
        default byte[] encode(){return FoodInventoryImage.canonicalBytes(toNbt(),FoodTransactionWal.MAX_PAYLOAD_BYTES);}
        default String headHash(){return FoodResidentMigrationPlan.digest(encode());}
    }
    public static boolean isKind(FoodTransactionWal.Kind kind){return kind!=null&&switch(kind){case CHILD_PICKUP_DEATH_PREPARED,CHILD_PICKUP_DEATH_CAPTURE,CHILD_PICKUP_DEATH_SOURCE_SAVED,CHILD_PICKUP_DEATH_TARGET_ABSENT,CHILD_PICKUP_DEATH_SEALED->true;default->false;};}
    public static FoodTransactionWal.Event event(FoodActiveChildPickupDeathPlan p,FoodTransactionWal.Kind kind,byte[] bytes){if(!isKind(kind))throw invalid();return FoodTransactionWal.Event.capture(kind,p.operationId(),p.transactionId(),bytes);}
    public record Capture(UUID operationId,String planHash,Role role,SourceAuthority sourceAuthority,
            FoodScatterSaveEvidence.CaptureKey capture,String manifestHash,String parentHash,long requiredWalSequence) implements Payload {
        public Capture {common(operationId,planHash,parentHash,requiredWalSequence);if(role==null||capture==null||!FoodScatterSaveEvidence.hash(manifestHash)||(role==Role.SOURCE)!=(sourceAuthority!=null))throw invalid();}
        public static Capture source(FoodActiveChildPickupDeathPlan p,SourceAuthority authority,FoodScatterSaveEvidence.CaptureKey key,String parent,long seq){return create(p,Role.SOURCE,authority,key,parent,seq);}
        public static Capture target(FoodActiveChildPickupDeathPlan p,FoodScatterSaveEvidence.CaptureKey key,String parent,long seq){return create(p,Role.TARGET_ABSENCE,null,key,parent,seq);}
        private static Capture create(FoodActiveChildPickupDeathPlan p,Role role,SourceAuthority a,FoodScatterSaveEvidence.CaptureKey key,String parent,long seq){return new Capture(p.operationId(),p.headHash(),role,a,key,manifest(p,role,a,key),parent,seq);}
        public NbtCompound toNbt(){var n=base("CAPTURE",this);n.putString("captureRole",role.name());n.put("sourceAuthority",sourceAuthority==null?new NbtCompound():sourceAuthority.toNbt());n.put("capture",capture.toNbt());n.putString("manifestHash",manifestHash);return n;}
        public static Capture decode(byte[] raw){var n=read(raw,"CAPTURE",Set.of("captureRole","sourceAuthority","capture","manifestHash"));FoodScatterSaveEvidence.types(n,8,"captureRole","manifestHash");FoodScatterSaveEvidence.types(n,10,"sourceAuthority","capture");var a=n.getCompound("sourceAuthority");return canonical(raw,new Capture(n.getUuid("operation"),n.getString("planHash"),Role.valueOf(n.getString("captureRole")),a.isEmpty()?null:SourceAuthority.fromNbt(a),FoodScatterSaveEvidence.CaptureKey.fromNbt(n.get("capture")),n.getString("manifestHash"),n.getString("parentHash"),n.getLong("requiredWalSequence")));}
    }
    public record SourceSaved(UUID operationId,String planHash,String captureHash,FoodScatterSaveEvidence.PositiveCapture proof,
            FoodScatterSaveEvidence.FenceCut fence,String parentHash,long requiredWalSequence) implements Payload {
        public SourceSaved {saved(operationId,planHash,captureHash,proof,fence,parentHash,requiredWalSequence);}
        public static SourceSaved create(FoodActiveChildPickupDeathPlan p,Capture c,FoodScatterSaveEvidence.PositiveCapture proof,FoodScatterSaveEvidence.FenceCut fence,String parent,long seq){if(c.role()!=Role.SOURCE)throw invalid();return new SourceSaved(p.operationId(),p.headHash(),c.headHash(),proof,fence,parent,seq);}
        public NbtCompound toNbt(){return savedNbt("SOURCE_SAVED",this,captureHash,proof,fence);}
        public static SourceSaved decode(byte[] raw){var n=readSaved(raw,"SOURCE_SAVED");return canonical(raw,new SourceSaved(n.getUuid("operation"),n.getString("planHash"),n.getString("captureHash"),FoodScatterSaveEvidence.PositiveCapture.fromNbt(n.get("proof")),FoodScatterSaveEvidence.FenceCut.fromNbt(n.get("fence")),n.getString("parentHash"),n.getLong("requiredWalSequence")));}
    }
    public record TargetAbsent(UUID operationId,String planHash,String captureHash,FoodScatterSaveEvidence.PositiveCapture proof,
            FoodScatterSaveEvidence.FenceCut fence,String parentHash,long requiredWalSequence) implements Payload {
        public TargetAbsent {saved(operationId,planHash,captureHash,proof,fence,parentHash,requiredWalSequence);}
        public static TargetAbsent create(FoodActiveChildPickupDeathPlan p,Capture c,FoodScatterSaveEvidence.PositiveCapture proof,FoodScatterSaveEvidence.FenceCut fence,String parent,long seq){if(c.role()!=Role.TARGET_ABSENCE)throw invalid();return new TargetAbsent(p.operationId(),p.headHash(),c.headHash(),proof,fence,parent,seq);}
        public NbtCompound toNbt(){return savedNbt("TARGET_ABSENT",this,captureHash,proof,fence);}
        public static TargetAbsent decode(byte[] raw){var n=readSaved(raw,"TARGET_ABSENT");return canonical(raw,new TargetAbsent(n.getUuid("operation"),n.getString("planHash"),n.getString("captureHash"),FoodScatterSaveEvidence.PositiveCapture.fromNbt(n.get("proof")),FoodScatterSaveEvidence.FenceCut.fromNbt(n.get("fence")),n.getString("parentHash"),n.getLong("requiredWalSequence")));}
    }
    public record Sealed(UUID operationId,String planHash,FoodActiveChildPickupDeathContext.Outcome outcome,String sourceSavedHash,
            String targetAbsentHash,FoodEndpointReceipt sourceReceipt,FoodEndpointReceipt targetDestroyed,String parentHash,long requiredWalSequence) implements Payload {
        public Sealed {common(operationId,planHash,parentHash,requiredWalSequence);if(outcome==null||!FoodScatterSaveEvidence.hash(sourceSavedHash)||!FoodScatterSaveEvidence.hash(targetAbsentHash)||sourceReceipt==null||targetDestroyed==null)throw invalid();}
        public static Sealed create(FoodActiveChildPickupDeathPlan p,SourceSaved source,TargetAbsent target,String parent,long seq){return new Sealed(p.operationId(),p.headHash(),p.outcome(),source.headHash(),target.headHash(),p.sourceReceipt(),p.targetDestroyed(),parent,seq);}
        public NbtCompound toNbt(){var n=base("SEALED",this);n.putString("outcome",outcome.name());n.putString("sourceSavedHash",sourceSavedHash);n.putString("targetAbsentHash",targetAbsentHash);n.put("sourceReceipt",sourceReceipt.toNbt());n.put("targetDestroyed",targetDestroyed.toNbt());return n;}
        public static Sealed decode(byte[] raw){var n=read(raw,"SEALED",Set.of("outcome","sourceSavedHash","targetAbsentHash","sourceReceipt","targetDestroyed"));FoodScatterSaveEvidence.types(n,8,"outcome","sourceSavedHash","targetAbsentHash");FoodScatterSaveEvidence.types(n,10,"sourceReceipt","targetDestroyed");return canonical(raw,new Sealed(n.getUuid("operation"),n.getString("planHash"),FoodActiveChildPickupDeathContext.Outcome.valueOf(n.getString("outcome")),n.getString("sourceSavedHash"),n.getString("targetAbsentHash"),FoodEndpointReceipt.fromNbt(n.get("sourceReceipt")),FoodEndpointReceipt.fromNbt(n.get("targetDestroyed")),n.getString("parentHash"),n.getLong("requiredWalSequence")));}
    }
    public static String manifest(FoodActiveChildPickupDeathPlan p,Role role,SourceAuthority a,FoodScatterSaveEvidence.CaptureKey key){
        var n=FoodScatterSaveEvidence.base();n.putString("planHash",p.headHash());n.putString("role",role.name());n.put("capture",key.toNbt());n.put("origin",p.context().plan().originalOrigin().toNbt());
        if(role==Role.SOURCE){if(a==null)throw invalid();n.put("sourceAuthority",a.toNbt());}
        else {if(a!=null)throw invalid();n.putUuid("absentUuid",p.targetUuid());n.put("birth",p.targetBirth().toNbt());n.put("targetDestroyed",p.targetDestroyed().toNbt());}
        return FoodResidentMigrationPlan.digest(FoodInventoryImage.canonicalBytes(n,FoodTransactionWal.MAX_PAYLOAD_BYTES));
    }
    private static void saved(UUID op,String plan,String capture,FoodScatterSaveEvidence.PositiveCapture proof,FoodScatterSaveEvidence.FenceCut fence,String parent,long seq){common(op,plan,parent,seq);if(!FoodScatterSaveEvidence.hash(capture)||proof==null||fence==null)throw invalid();fence.requireCoverage(proof.capture());}
    private static void common(UUID op,String plan,String parent,long seq){if(op==null||!FoodScatterSaveEvidence.hash(plan)||!FoodScatterSaveEvidence.hash(parent)||seq<1)throw invalid();}
    private static NbtCompound base(String role,Payload p){var n=FoodScatterSaveEvidence.base();n.putString("role",role);n.putUuid("operation",p.operationId());n.putString("planHash",p.planHash());n.putString("parentHash",p.parentHash());n.putLong("requiredWalSequence",p.requiredWalSequence());return n;}
    private static NbtCompound read(byte[] raw,String role,Set<String> extra){var fields=new HashSet<>(Set.of("schema","role","operation","planHash","parentHash","requiredWalSequence"));fields.addAll(extra);var n=FoodScatterSaveEvidence.compound(FoodInventoryImage.readCanonical(raw,FoodTransactionWal.MAX_PAYLOAD_BYTES),fields);FoodScatterSaveEvidence.uuid(n,"operation");FoodScatterSaveEvidence.types(n,8,"role","planHash","parentHash");FoodScatterSaveEvidence.types(n,4,"requiredWalSequence");if(!role.equals(n.getString("role")))throw invalid();return n;}
    private static NbtCompound savedNbt(String role,Payload p,String capture,FoodScatterSaveEvidence.PositiveCapture proof,FoodScatterSaveEvidence.FenceCut fence){var n=base(role,p);n.putString("captureHash",capture);n.put("proof",proof.toNbt());n.put("fence",fence.toNbt());return n;}
    private static NbtCompound readSaved(byte[] raw,String role){var n=read(raw,role,Set.of("captureHash","proof","fence"));FoodScatterSaveEvidence.types(n,8,"captureHash");FoodScatterSaveEvidence.types(n,10,"proof","fence");return n;}
    private static <T extends Payload>T canonical(byte[] bytes,T p){if(!Arrays.equals(bytes,p.encode()))throw invalid();return p;}
    static IllegalArgumentException invalid(){return new IllegalArgumentException("food-active-child-pickup-death-record-invalid");}
}
