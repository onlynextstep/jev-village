package dev.zyzy.jev.city.durability;

import java.util.*;
import net.minecraft.nbt.*;

/** Compact target-first transfer claims. The actual owner independently checks
 * original whole capture bytes and native writes; decoding is never IO proof. */
public final class FoodScatterChildPickupRecords {
    private FoodScatterChildPickupRecords() { }
    public interface Payload {
        UUID transactionId(); UUID operationId(); String planHash(); String parentHash(); long requiredWalSequence(); NbtCompound toNbt();
        default byte[] encode(){return FoodInventoryImage.canonicalBytes(toNbt(),FoodTransactionWal.MAX_PAYLOAD_BYTES);}
        default String headHash(){return FoodResidentMigrationPlan.digest(encode());}
    }
    public static FoodTransactionWal.Event event(FoodScatterChildPickupPlan plan,FoodTransactionWal.Kind kind,byte[] payload){
        if(!isKind(kind))throw invalid();return FoodTransactionWal.Event.capture(kind,plan.transactionId(),plan.originalOrigin().scatterOperation(),payload);
    }
    public static boolean isKind(FoodTransactionWal.Kind kind){return kind!=null&&switch(kind){case CHILD_PICKUP_PREPARED,CHILD_PICKUP_COMMITTED,CHILD_PICKUP_CAPTURE,CHILD_PICKUP_TARGET_SAVED,CHILD_PICKUP_SOURCE_INTENT,CHILD_PICKUP_SOURCE_ABSENCE,CHILD_PICKUP_SEALED->true;default->false;};}
    public enum CaptureRole { TARGET_AFTER, SOURCE_ABSENCE }
    /** Forced exact raw admission intent, before its native write. */
    public record Capture(UUID transactionId,UUID operationId,String planHash,CaptureRole captureRole,String authorityHash,
            FoodScatterSaveEvidence.CaptureKey capture,String manifestHash,String parentHash,long requiredWalSequence) implements Payload {
        public Capture {common(transactionId,operationId,planHash,parentHash,requiredWalSequence);if(captureRole==null||!hash(authorityHash)||capture==null||!hash(manifestHash))throw invalid();}
        public static Capture target(FoodScatterChildPickupPlan p,Committed c,FoodScatterSaveEvidence.CaptureKey key,String parent,long seq){return new Capture(p.transactionId(),p.operationId(),p.headHash(),CaptureRole.TARGET_AFTER,c.headHash(),key,targetManifest(p,c,key),parent,seq);}
        public static Capture absence(FoodScatterChildPickupPlan p,SourceIntent i,FoodScatterSaveEvidence.CaptureKey key,String parent,long seq){return new Capture(p.transactionId(),p.operationId(),p.headHash(),CaptureRole.SOURCE_ABSENCE,i.headHash(),key,absenceManifest(p,i,key),parent,seq);}
        public NbtCompound toNbt(){var n=base("CAPTURE",this);n.putString("captureRole",captureRole.name());n.putString("authorityHash",authorityHash);n.put("capture",capture.toNbt());n.putString("manifestHash",manifestHash);return n;}
        public static Capture decode(byte[] raw){var n=read(raw,"CAPTURE",Set.of("captureRole","authorityHash","capture","manifestHash"));FoodScatterSaveEvidence.types(n,8,"captureRole","authorityHash","manifestHash");FoodScatterSaveEvidence.types(n,10,"capture");return canonical(raw,new Capture(n.getUuid("transaction"),n.getUuid("operation"),n.getString("planHash"),CaptureRole.valueOf(n.getString("captureRole")),n.getString("authorityHash"),FoodScatterSaveEvidence.CaptureKey.fromNbt(n.get("capture")),n.getString("manifestHash"),n.getString("parentHash"),n.getLong("requiredWalSequence")));}
    }
    public record Committed(UUID transactionId,UUID operationId,String planHash,FoodEndpointReceipt sourceAfter,
            FoodEndpointReceipt targetAfter,String parentHash,long requiredWalSequence) implements Payload {
        public Committed {common(transactionId,operationId,planHash,parentHash,requiredWalSequence);Objects.requireNonNull(sourceAfter);Objects.requireNonNull(targetAfter);}
        public static Committed create(FoodScatterChildPickupPlan p,long seq){return new Committed(p.transactionId(),p.operationId(),p.headHash(),p.sourceAfter(seq),p.targetAfter(seq),p.headHash(),seq);}
        public NbtCompound toNbt(){var n=base("COMMITTED",this);n.put("sourceAfter",sourceAfter.toNbt());n.put("targetAfter",targetAfter.toNbt());return n;}
        public static Committed decode(byte[] raw){var n=read(raw,"COMMITTED",Set.of("sourceAfter","targetAfter"));FoodScatterSaveEvidence.types(n,10,"sourceAfter","targetAfter");return canonical(raw,new Committed(n.getUuid("transaction"),n.getUuid("operation"),n.getString("planHash"),FoodEndpointReceipt.fromNbt(n.get("sourceAfter")),FoodEndpointReceipt.fromNbt(n.get("targetAfter")),n.getString("parentHash"),n.getLong("requiredWalSequence")));}
    }
    public record TargetSaved(UUID transactionId,UUID operationId,String planHash,String commitHash,
            FoodScatterSaveEvidence.PositiveCapture proof,FoodScatterSaveEvidence.FenceCut fence,String manifestHash,
            String parentHash,long requiredWalSequence) implements Payload {
        public TargetSaved {common(transactionId,operationId,planHash,parentHash,requiredWalSequence);if(!hash(commitHash)||!hash(manifestHash)||proof==null||fence==null||proof.capture().kind()!=OrderedSaveAdmission.Kind.SNAPSHOT)throw invalid();fence.requireCoverage(proof.capture());}
        public static TargetSaved create(FoodScatterChildPickupPlan p,Committed c,FoodScatterSaveEvidence.PositiveCapture proof,FoodScatterSaveEvidence.FenceCut fence,String parent,long seq){return new TargetSaved(p.transactionId(),p.operationId(),p.headHash(),c.headHash(),proof,fence,targetManifest(p,c,proof.capture()),parent,seq);}
        public NbtCompound toNbt(){var n=base("TARGET_SAVED",this);n.putString("commitHash",commitHash);n.put("proof",proof.toNbt());n.put("fence",fence.toNbt());n.putString("manifestHash",manifestHash);return n;}
        public static TargetSaved decode(byte[] raw){var n=read(raw,"TARGET_SAVED",Set.of("commitHash","proof","fence","manifestHash"));FoodScatterSaveEvidence.types(n,8,"commitHash","manifestHash");FoodScatterSaveEvidence.types(n,10,"proof","fence");return canonical(raw,new TargetSaved(n.getUuid("transaction"),n.getUuid("operation"),n.getString("planHash"),n.getString("commitHash"),FoodScatterSaveEvidence.PositiveCapture.fromNbt(n.get("proof")),FoodScatterSaveEvidence.FenceCut.fromNbt(n.get("fence")),n.getString("manifestHash"),n.getString("parentHash"),n.getLong("requiredWalSequence")));}
    }
    /** Fixed permission to remove only the original UUID after real TARGET_SAVED.
     * It does not assert that removal or native absence has already happened. */
    public record SourceIntent(UUID transactionId,UUID operationId,String planHash,String targetSavedHash,
            FoodEndpointReceipt sourceAfter,String parentHash,long requiredWalSequence) implements Payload {
        public SourceIntent {common(transactionId,operationId,planHash,parentHash,requiredWalSequence);if(!hash(targetSavedHash)||sourceAfter==null)throw invalid();}
        public static SourceIntent create(FoodScatterChildPickupPlan p,Committed c,TargetSaved saved,String parent,long seq){return new SourceIntent(p.transactionId(),p.operationId(),p.headHash(),saved.headHash(),c.sourceAfter(),parent,seq);}
        public NbtCompound toNbt(){var n=base("SOURCE_INTENT",this);n.putString("targetSavedHash",targetSavedHash);n.put("sourceAfter",sourceAfter.toNbt());return n;}
        public static SourceIntent decode(byte[] raw){var n=read(raw,"SOURCE_INTENT",Set.of("targetSavedHash","sourceAfter"));FoodScatterSaveEvidence.types(n,8,"targetSavedHash");FoodScatterSaveEvidence.types(n,10,"sourceAfter");return canonical(raw,new SourceIntent(n.getUuid("transaction"),n.getUuid("operation"),n.getString("planHash"),n.getString("targetSavedHash"),FoodEndpointReceipt.fromNbt(n.get("sourceAfter")),n.getString("parentHash"),n.getLong("requiredWalSequence")));}
    }
    public record SourceAbsence(UUID transactionId,UUID operationId,String planHash,String intentHash,
            FoodScatterSaveEvidence.PositiveCapture proof,FoodScatterSaveEvidence.FenceCut fence,String manifestHash,
            String parentHash,long requiredWalSequence) implements Payload {
        public SourceAbsence {common(transactionId,operationId,planHash,parentHash,requiredWalSequence);if(!hash(intentHash)||!hash(manifestHash)||proof==null||fence==null)throw invalid();fence.requireCoverage(proof.capture());}
        public static SourceAbsence create(FoodScatterChildPickupPlan p,SourceIntent i,FoodScatterSaveEvidence.PositiveCapture proof,FoodScatterSaveEvidence.FenceCut fence,String parent,long seq){return new SourceAbsence(p.transactionId(),p.operationId(),p.headHash(),i.headHash(),proof,fence,absenceManifest(p,i,proof.capture()),parent,seq);}
        public NbtCompound toNbt(){var n=base("SOURCE_ABSENCE",this);n.putString("intentHash",intentHash);n.put("proof",proof.toNbt());n.put("fence",fence.toNbt());n.putString("manifestHash",manifestHash);return n;}
        public static SourceAbsence decode(byte[] raw){var n=read(raw,"SOURCE_ABSENCE",Set.of("intentHash","proof","fence","manifestHash"));FoodScatterSaveEvidence.types(n,8,"intentHash","manifestHash");FoodScatterSaveEvidence.types(n,10,"proof","fence");return canonical(raw,new SourceAbsence(n.getUuid("transaction"),n.getUuid("operation"),n.getString("planHash"),n.getString("intentHash"),FoodScatterSaveEvidence.PositiveCapture.fromNbt(n.get("proof")),FoodScatterSaveEvidence.FenceCut.fromNbt(n.get("fence")),n.getString("manifestHash"),n.getString("parentHash"),n.getLong("requiredWalSequence")));}
    }
    public record Sealed(UUID transactionId,UUID operationId,String planHash,String targetSavedHash,String intentHash,
            String absenceHash,FoodEndpointReceipt sourceAfter,FoodEndpointReceipt targetAfter,String parentHash,long requiredWalSequence) implements Payload {
        public Sealed {common(transactionId,operationId,planHash,parentHash,requiredWalSequence);if(!hash(targetSavedHash)||!hash(intentHash)||!hash(absenceHash)||sourceAfter==null||targetAfter==null)throw invalid();}
        public static Sealed create(FoodScatterChildPickupPlan p,Committed c,TargetSaved t,SourceIntent i,SourceAbsence a,String parent,long seq){return new Sealed(p.transactionId(),p.operationId(),p.headHash(),t.headHash(),i.headHash(),a.headHash(),c.sourceAfter(),c.targetAfter(),parent,seq);}
        public NbtCompound toNbt(){var n=base("SEALED",this);n.putString("targetSavedHash",targetSavedHash);n.putString("intentHash",intentHash);n.putString("absenceHash",absenceHash);n.put("sourceAfter",sourceAfter.toNbt());n.put("targetAfter",targetAfter.toNbt());return n;}
        public static Sealed decode(byte[] raw){var n=read(raw,"SEALED",Set.of("targetSavedHash","intentHash","absenceHash","sourceAfter","targetAfter"));FoodScatterSaveEvidence.types(n,8,"targetSavedHash","intentHash","absenceHash");FoodScatterSaveEvidence.types(n,10,"sourceAfter","targetAfter");return canonical(raw,new Sealed(n.getUuid("transaction"),n.getUuid("operation"),n.getString("planHash"),n.getString("targetSavedHash"),n.getString("intentHash"),n.getString("absenceHash"),FoodEndpointReceipt.fromNbt(n.get("sourceAfter")),FoodEndpointReceipt.fromNbt(n.get("targetAfter")),n.getString("parentHash"),n.getLong("requiredWalSequence")));}
    }
    public static String targetManifest(FoodScatterChildPickupPlan p,Committed c,FoodScatterSaveEvidence.CaptureKey key){var n=manifest(p,key);n.putString("role","TARGET_POSITIVE");n.putString("commitHash",c.headHash());n.put("receipt",c.targetAfter().toNbt());n.put("birth",p.targetBirth().toNbt());n.putByteArray("image",p.targetAfterImage().bytes());n.putDouble("x",p.targetX());n.putDouble("y",p.targetY());n.putDouble("z",p.targetZ());return digest(n);}
    public static String absenceManifest(FoodScatterChildPickupPlan p,SourceIntent i,FoodScatterSaveEvidence.CaptureKey key){var n=manifest(p,key);n.putString("role","SOURCE_WHOLE_UUID_ABSENCE");n.putString("intentHash",i.headHash());n.putUuid("absentUuid",p.sourceUuid());n.put("terminalReceipt",i.sourceAfter().toNbt());return digest(n);}
    private static NbtCompound manifest(FoodScatterChildPickupPlan p,FoodScatterSaveEvidence.CaptureKey key){var n=FoodScatterSaveEvidence.base();n.putString("planHash",p.headHash());n.put("origin",p.originalOrigin().toNbt());n.put("capture",key.toNbt());return n;}
    private static String digest(NbtCompound n){return FoodResidentMigrationPlan.digest(FoodInventoryImage.canonicalBytes(n,FoodTransactionWal.MAX_PAYLOAD_BYTES));}
    private static void common(UUID tx,UUID op,String plan,String parent,long seq){if(tx==null||op==null||tx.equals(op)||!hash(plan)||!hash(parent)||seq<1)throw invalid();}
    private static boolean hash(String h){return FoodScatterSaveEvidence.hash(h);}
    private static NbtCompound base(String role,Payload p){var n=FoodScatterSaveEvidence.base();n.putString("role",role);n.putUuid("transaction",p.transactionId());n.putUuid("operation",p.operationId());n.putString("planHash",p.planHash());n.putString("parentHash",p.parentHash());n.putLong("requiredWalSequence",p.requiredWalSequence());return n;}
    private static NbtCompound read(byte[] raw,String role,Set<String> extra){var fields=new HashSet<>(Set.of("schema","role","transaction","operation","planHash","parentHash","requiredWalSequence"));fields.addAll(extra);var n=FoodScatterSaveEvidence.compound(FoodInventoryImage.readCanonical(raw,FoodTransactionWal.MAX_PAYLOAD_BYTES),fields);FoodScatterSaveEvidence.types(n,8,"role","planHash","parentHash");FoodScatterSaveEvidence.types(n,4,"requiredWalSequence");FoodScatterSaveEvidence.uuid(n,"transaction");FoodScatterSaveEvidence.uuid(n,"operation");if(!role.equals(n.getString("role")))throw invalid();return n;}
    private static <T extends Payload>T canonical(byte[] raw,T p){if(!Arrays.equals(raw,p.encode()))throw invalid();return p;}
    static IllegalArgumentException invalid(){return new IllegalArgumentException("food-child-pickup-record-invalid");}
}
