package dev.zyzy.jev.city.durability;

import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.nbt.*;

/** Small strict WAL claims. Capture is an intent binding BEFORE native write;
 * ChildSaved/Seal carry real-owner-verified evidence AFTER write/force/sync.
 * None of these records alone authorizes material creation or proves native IO. */
public final class FoodSourceScatterRecords {
    private FoodSourceScatterRecords() {}
    /** Independent retirement claim; the receipt's original operation and asset
     * remain unchanged. The index still requires the current nonhistorical head. */
    public static FoodTransactionWal.Event retireBaseline(FoodEndpointAnchorRecord record) {
        Objects.requireNonNull(record,"scatter-baseline-record");
        UUID retirement;
        do { retirement=UUID.randomUUID(); }
        while(retirement.equals(record.receipt().operationId())||retirement.equals(record.receipt().transactionId()));
        return FoodTransactionWal.Event.capture(FoodTransactionWal.Kind.ANCHOR_RETIRED,retirement,null,record.encode());
    }
    /** Every scatter claim continues the plan's exact source transaction lineage. */
    public static FoodTransactionWal.Event scatterEvent(FoodSourceScatterPlan plan,FoodTransactionWal.Kind kind,byte[] payload) {
        Objects.requireNonNull(plan,"scatter-plan");
        if(kind==null||!switch(kind){
            case SCATTER_PLAN_PART,SCATTER_PREPARED,SCATTER_CHILD_SAVED,SCATTER_RECONCILE,SCATTER_CAPTURE,SCATTER_SEALED -> true;
            default -> false;
        })throw new IllegalArgumentException("scatter-event-kind");
        return FoodTransactionWal.Event.capture(kind,plan.operationId(),plan.sourceBefore().transactionId(),payload);
    }
    /** Decode creates detached inventory images, so claim equality must bind all
     * canonical fields rather than the images' Java object identities. */
    public static boolean sameCaptureClaim(Capture left,Capture right) {
        return left!=null&&right!=null&&Arrays.equals(left.encode(),right.encode());
    }
    public enum ChildSaveMode { FINAL_POSITIVE, CANCELLED_NEGATIVE }
    public enum CaptureRole { SOURCE_NEGATIVE, SOURCE_AFTER_POSITIVE, CANCELLED_CHILD_NEGATIVE }
    public enum CaptureAdmission { CAPTURE_AUTHORITY, LATE_SOURCE_NEGATIVE }
    public enum SourceDisposition { RETAIN, REMOVE }
    public enum MaterialDisposition { RETAIN_SOURCE, RETAIN_PERSISTED_LOOT, DESTROY_SOURCE }
    public enum Outcome { SCATTERED, RECONCILED }
    public interface Payload {
        UUID operationId();long requiredWalSequence();NbtCompound toNbt();
        default byte[] encode(){return FoodInventoryImage.canonicalBytes(toNbt(),FoodTransactionWal.MAX_PAYLOAD_BYTES);}
        default String headHash(){return FoodResidentMigrationPlan.digest(encode());}
    }
    public record Part(UUID operationId,int ordinal,int total,int totalBytes,String planHash,byte[] partBytes,long requiredWalSequence) implements Payload {
        public Part {if(operationId==null||ordinal<1||total<1||total>8||ordinal>total||totalBytes<4||totalBytes>FoodSourceScatterPlan.MAX_BYTES||!hash(planHash)||partBytes==null||partBytes.length<1||partBytes.length>FoodSourceScatterPlan.PART_BYTES||requiredWalSequence<1||total!=(totalBytes+16383)/16384||partBytes.length!=(ordinal==total?totalBytes-(total-1)*16384:16384))throw invalid();partBytes=partBytes.clone();}
        @Override public byte[] partBytes(){return partBytes.clone();}
        public NbtCompound toNbt(){var n=base("PART",operationId,requiredWalSequence);n.putInt("ordinal",ordinal);n.putInt("total",total);n.putInt("totalBytes",totalBytes);n.putString("planHash",planHash);n.putByteArray("bytes",partBytes);return n;}
        public static Part decode(byte[] b){var n=read(b,"PART",Set.of("ordinal","total","totalBytes","planHash","bytes"));types(n,3,"ordinal","total","totalBytes");types(n,8,"planHash");types(n,7,"bytes");return canonical(b,new Part(n.getUuid("operation"),n.getInt("ordinal"),n.getInt("total"),n.getInt("totalBytes"),n.getString("planHash"),n.getByteArray("bytes"),n.getLong("requiredWalSequence")));}
    }
    public record Prepared(UUID operationId,String planHash,String partsRoot,int partCount,int totalBytes,long requiredWalSequence) implements Payload {
        public Prepared {if(operationId==null||!hash(planHash)||!hash(partsRoot)||partCount<1||partCount>8||totalBytes<4||totalBytes>FoodSourceScatterPlan.MAX_BYTES||partCount!=(totalBytes+16383)/16384||requiredWalSequence<=partCount)throw invalid();}
        public NbtCompound toNbt(){var n=base("PREPARED",operationId,requiredWalSequence);n.putString("planHash",planHash);n.putString("partsRoot",partsRoot);n.putInt("partCount",partCount);n.putInt("totalBytes",totalBytes);return n;}
        public static Prepared of(FoodSourceScatterPlan p,List<Part> parts){return new Prepared(p.operationId(),p.headHash(),FoodSourceScatterRecords.partsRoot(parts),parts.size(),p.encode().length,p.requiredWalSequence());}
        public static Prepared decode(byte[] b){var n=read(b,"PREPARED",Set.of("planHash","partsRoot","partCount","totalBytes"));types(n,8,"planHash","partsRoot");types(n,3,"partCount","totalBytes");return canonical(b,new Prepared(n.getUuid("operation"),n.getString("planHash"),n.getString("partsRoot"),n.getInt("partCount"),n.getInt("totalBytes"),n.getLong("requiredWalSequence")));}
    }
    public record ChildSaved(String planHash,UUID operationId,ChildSaveMode mode,Set<Integer> ordinals,
            FoodScatterSaveEvidence.PositiveCapture proof,FoodScatterSaveEvidence.FenceCut fence,String manifestHash,
            String parentHash,long requiredWalSequence) implements Payload {
        public ChildSaved {common(planHash,operationId,parentHash,requiredWalSequence);ordinals=FoodSourceScatterRecords.ordinals(ordinals,false);if(mode==null||proof==null||fence==null||!"entities".equals(proof.route().storageType())||(mode==ChildSaveMode.CANCELLED_NEGATIVE)!=(manifestHash!=null)||manifestHash!=null&&!hash(manifestHash)||mode==ChildSaveMode.FINAL_POSITIVE&&proof.capture().kind()!=OrderedSaveAdmission.Kind.SNAPSHOT)throw invalid();fence.requireCoverage(proof.capture());}
        public NbtCompound toNbt(){var n=base("CHILD_SAVED",operationId,requiredWalSequence);links(n,planHash,parentHash);n.putString("mode",mode.name());n.putIntArray("ordinals",array(ordinals));n.put("proof",proof.toNbt());n.put("fence",fence.toNbt());if(manifestHash!=null)n.putString("manifestHash",manifestHash);return n;}
        public static ChildSaved decode(byte[] b){var raw=FoodInventoryImage.readCanonical(b,FoodTransactionWal.MAX_PAYLOAD_BYTES);var fields=new HashSet<>(Set.of("planHash","parentHash","mode","ordinals","proof","fence"));if(raw.contains("manifestHash"))fields.add("manifestHash");var n=read(b,"CHILD_SAVED",fields);types(n,8,"planHash","parentHash","mode");types(n,11,"ordinals");types(n,10,"proof","fence");if(n.contains("manifestHash"))types(n,8,"manifestHash");return canonical(b,new ChildSaved(n.getString("planHash"),n.getUuid("operation"),ChildSaveMode.valueOf(n.getString("mode")),set(n.getIntArray("ordinals")),FoodScatterSaveEvidence.PositiveCapture.fromNbt(n.get("proof")),FoodScatterSaveEvidence.FenceCut.fromNbt(n.get("fence")),n.contains("manifestHash")?n.getString("manifestHash"):null,n.getString("parentHash"),n.getLong("requiredWalSequence")));}
    }
    /** P is actual persisted presence, C is cancellation, D actual spawn-false
     * loss. P/C may intersect ONLY for persisted BLOCK_LOOT cancelled to retain
     * its original barrel. The complete fixed decision is validated against plan. */
    public record Reconcile(String planHash,UUID operationId,Set<Integer> persisted,Set<Integer> cancelled,Set<Integer> destroyed,
            SourceDisposition disposition,FoodEndpointReceipt sourceBefore,FoodEndpointReceipt sourceAfter,
            FoodInventoryImage beforeImage,FoodInventoryImage afterImage,FoodScatterSaveEvidence.ReadEvidence readEvidence,
            String parentHash,long requiredWalSequence,MaterialDisposition materialDisposition) implements Payload {
        public Reconcile(String planHash,UUID operationId,Set<Integer> persisted,Set<Integer> cancelled,Set<Integer> destroyed,
                SourceDisposition disposition,FoodEndpointReceipt sourceBefore,FoodEndpointReceipt sourceAfter,
                FoodInventoryImage beforeImage,FoodInventoryImage afterImage,FoodScatterSaveEvidence.ReadEvidence readEvidence,
                String parentHash,long requiredWalSequence){this(planHash,operationId,persisted,cancelled,destroyed,disposition,sourceBefore,sourceAfter,beforeImage,afterImage,readEvidence,parentHash,requiredWalSequence,FoodSourceScatterRecords.materialDisposition(disposition,persisted));}
        public Reconcile {common(planHash,operationId,parentHash,requiredWalSequence);persisted=ordinals(persisted,true);cancelled=ordinals(cancelled,true);destroyed=ordinals(destroyed,true);
            if(materialDisposition==null||materialDisposition!=FoodSourceScatterRecords.materialDisposition(disposition,persisted))throw invalid();
            if(disposition==null||sourceBefore==null||sourceAfter==null||beforeImage==null||afterImage==null||beforeImage.size()!=27||afterImage.size()!=27||readEvidence==null||!sourceAfter.isSuccessorOf(sourceBefore)||!sourceAfter.operationId().equals(operationId)||!sourceAfter.transactionId().equals(operationId)||!sourceAfter.imageHash().equals(afterImage.digest())||!Collections.disjoint(persisted,destroyed)||!Collections.disjoint(cancelled,destroyed)
                    ||disposition==SourceDisposition.RETAIN&&(sourceAfter.phase()!=FoodEndpointReceipt.Phase.BASELINE||sourceAfter.requiredWalSequence()!=requiredWalSequence)
                    ||disposition==SourceDisposition.REMOVE&&sourceAfter.phase()!=FoodEndpointReceipt.Phase.SCATTERED)throw invalid();}
        public static Reconcile create(FoodSourceScatterPlan p,Set<Integer> actualPersisted,SourceDisposition disposition,FoodScatterSaveEvidence.ReadEvidence read,String parent,long seq){var present=ordinals(actualPersisted,true);var cancel=new TreeSet<Integer>();var dead=new TreeSet<Integer>();for(var c:p.children()){if(!c.spawned())dead.add(c.ledgerOrdinal());else if(!present.contains(c.ledgerOrdinal())||disposition==SourceDisposition.RETAIN&&c.role()==FoodScatterItemOrigin.Role.BLOCK_LOOT)cancel.add(c.ledgerOrdinal());}
            var after=subtract(p,present,dead);var receipt=disposition==SourceDisposition.RETAIN?p.sourceSuccessor(FoodEndpointReceipt.Phase.BASELINE,after,seq):p.sourceFinalReceipt();
            var r=new Reconcile(p.headHash(),p.operationId(),present,cancel,dead,disposition,p.sourceBefore(),receipt,p.sourceBeforeImage(),after,read,parent,seq);r.requirePlan(p);return r;}
        public void requirePlan(FoodSourceScatterPlan p){if(!planHash.equals(p.headHash())||!operationId.equals(p.operationId())||!sourceBefore.equals(p.sourceBefore())||!FoodSourceScatterPlan.same(beforeImage,p.sourceBeforeImage())||!p.ordinals().containsAll(persisted))throw invalid();
            var expectedDead=new TreeSet<Integer>();var expectedCancel=new TreeSet<Integer>();for(var c:p.children()){if(!c.spawned()){expectedDead.add(c.ledgerOrdinal());if(persisted.contains(c.ledgerOrdinal()))throw invalid();}else if(!persisted.contains(c.ledgerOrdinal())||disposition==SourceDisposition.RETAIN&&c.role()==FoodScatterItemOrigin.Role.BLOCK_LOOT)expectedCancel.add(c.ledgerOrdinal());}
            if(!destroyed.equals(expectedDead)||!cancelled.equals(expectedCancel)||!FoodSourceScatterPlan.same(afterImage,subtract(p,persisted,destroyed)))throw invalid();
            var expected=disposition==SourceDisposition.RETAIN?p.sourceSuccessor(FoodEndpointReceipt.Phase.BASELINE,afterImage,requiredWalSequence):p.sourceFinalReceipt();if(!sourceAfter.equals(expected)||disposition==SourceDisposition.REMOVE&&!FoodSourceScatterPlan.same(afterImage,p.sourceEmptyImage()))throw invalid();
            var routes=new HashSet<FoodEndpointSaveWitness.Route>();routes.add(p.sourceRoute());p.children().forEach(c->routes.add(c.route()));if(!readEvidence.routes().stream().map(FoodScatterSaveEvidence.RouteRead::route).collect(java.util.stream.Collectors.toSet()).containsAll(routes))throw invalid();}
        public Set<Integer> retained(){var keep=new TreeSet<>(persisted);keep.removeAll(cancelled);return Collections.unmodifiableSet(keep);}
        public Set<Integer> cancelledPersistedLoot(){var both=new TreeSet<>(persisted);both.retainAll(cancelled);return Collections.unmodifiableSet(both);}
        public NbtCompound toNbt(){var n=base("RECONCILE",operationId,requiredWalSequence);links(n,planHash,parentHash);n.putIntArray("persisted",array(persisted));n.putIntArray("cancelled",array(cancelled));n.putIntArray("destroyed",array(destroyed));n.putString("disposition",disposition.name());n.putString("materialDisposition",materialDisposition.name());n.put("before",sourceBefore.toNbt());n.put("after",sourceAfter.toNbt());n.putByteArray("beforeImage",beforeImage.bytes());n.putByteArray("afterImage",afterImage.bytes());n.put("read",readEvidence.toNbt());return n;}
        public static Reconcile decode(byte[] b){var n=read(b,"RECONCILE",Set.of("planHash","parentHash","persisted","cancelled","destroyed","disposition","materialDisposition","before","after","beforeImage","afterImage","read"));types(n,8,"planHash","parentHash","disposition","materialDisposition");types(n,11,"persisted","cancelled","destroyed");types(n,10,"before","after","read");types(n,7,"beforeImage","afterImage");return canonical(b,new Reconcile(n.getString("planHash"),n.getUuid("operation"),set(n.getIntArray("persisted")),set(n.getIntArray("cancelled")),set(n.getIntArray("destroyed")),SourceDisposition.valueOf(n.getString("disposition")),FoodEndpointReceipt.fromNbt(n.get("before")),FoodEndpointReceipt.fromNbt(n.get("after")),FoodInventoryImage.fromBytes(n.getByteArray("beforeImage")),FoodInventoryImage.fromBytes(n.getByteArray("afterImage")),FoodScatterSaveEvidence.ReadEvidence.fromNbt(n.get("read")),n.getString("parentHash"),n.getLong("requiredWalSequence"),MaterialDisposition.valueOf(n.getString("materialDisposition"))));}
    }
    public record Capture(String planHash,UUID operationId,CaptureRole role,Set<Integer> ordinals,
            FoodScatterSaveEvidence.CaptureKey capture,FoodEndpointReceipt sourceReceipt,FoodInventoryImage sourceImage,
            String parentHash,long requiredWalSequence,CaptureAdmission admission,String admissionChildEvidenceRoot) implements Payload {
        public Capture(String planHash,UUID operationId,CaptureRole role,Set<Integer> ordinals,
                FoodScatterSaveEvidence.CaptureKey capture,FoodEndpointReceipt sourceReceipt,FoodInventoryImage sourceImage,
                String parentHash,long requiredWalSequence){this(planHash,operationId,role,ordinals,capture,sourceReceipt,sourceImage,parentHash,requiredWalSequence,CaptureAdmission.CAPTURE_AUTHORITY,null);}
        public Capture {common(planHash,operationId,parentHash,requiredWalSequence);ordinals=FoodSourceScatterRecords.ordinals(ordinals,role!=CaptureRole.CANCELLED_CHILD_NEGATIVE);if(role==null||capture==null||admission==null)throw invalid();
            if(admission==CaptureAdmission.LATE_SOURCE_NEGATIVE){if(role!=CaptureRole.SOURCE_NEGATIVE||!hash(admissionChildEvidenceRoot))throw invalid();}else if(admissionChildEvidenceRoot!=null)throw invalid();
            if(role==CaptureRole.CANCELLED_CHILD_NEGATIVE){if(sourceReceipt!=null||sourceImage!=null||!"entities".equals(capture.route().storageType()))throw invalid();}
            else if(sourceReceipt==null||sourceImage==null||sourceImage.size()!=27||!ordinals.isEmpty()||!"chunk".equals(capture.route().storageType())||role==CaptureRole.SOURCE_AFTER_POSITIVE&&capture.kind()!=OrderedSaveAdmission.Kind.SNAPSHOT)throw invalid();}
        public NbtCompound toNbt(){var n=base("CAPTURE",operationId,requiredWalSequence);links(n,planHash,parentHash);n.putString("role",role.name());n.putString("admission",admission.name());if(admissionChildEvidenceRoot!=null)n.putString("admissionChildEvidenceRoot",admissionChildEvidenceRoot);n.putIntArray("ordinals",array(ordinals));n.put("capture",capture.toNbt());if(sourceReceipt!=null){n.put("receipt",sourceReceipt.toNbt());n.putByteArray("image",sourceImage.bytes());}return n;}
        public static Capture decode(byte[] b){var raw=FoodInventoryImage.readCanonical(b,FoodTransactionWal.MAX_PAYLOAD_BYTES);var f=new HashSet<>(Set.of("planHash","parentHash","role","ordinals","capture","admission"));if(raw.contains("admissionChildEvidenceRoot"))f.add("admissionChildEvidenceRoot");if(raw.contains("receipt")){f.add("receipt");f.add("image");}var n=read(b,"CAPTURE",f);types(n,8,"planHash","parentHash","role","admission");if(n.contains("admissionChildEvidenceRoot"))types(n,8,"admissionChildEvidenceRoot");types(n,11,"ordinals");types(n,10,"capture");if(n.contains("receipt")){types(n,10,"receipt");types(n,7,"image");}return canonical(b,new Capture(n.getString("planHash"),n.getUuid("operation"),CaptureRole.valueOf(n.getString("role")),set(n.getIntArray("ordinals")),FoodScatterSaveEvidence.CaptureKey.fromNbt(n.get("capture")),n.contains("receipt")?FoodEndpointReceipt.fromNbt(n.get("receipt")):null,n.contains("image")?FoodInventoryImage.fromBytes(n.getByteArray("image")):null,n.getString("parentHash"),n.getLong("requiredWalSequence"),CaptureAdmission.valueOf(n.getString("admission")),n.contains("admissionChildEvidenceRoot")?n.getString("admissionChildEvidenceRoot"):null));}
    }
    public record Seal(String planHash,UUID operationId,Outcome outcome,String sourceCaptureHash,String childEvidenceRoot,
            FoodEndpointReceipt sourceReceipt,FoodScatterSaveEvidence.PositiveCapture sourceProof,
            FoodScatterSaveEvidence.FenceCut sourceFence,String parentHash,long requiredWalSequence,MaterialDisposition materialDisposition) implements Payload {
        public Seal {common(planHash,operationId,parentHash,requiredWalSequence);if(outcome==null||materialDisposition==null||!hash(sourceCaptureHash)||!hash(childEvidenceRoot)||sourceReceipt==null||sourceProof==null||sourceFence==null||!"chunk".equals(sourceProof.route().storageType()))throw invalid();sourceFence.requireCoverage(sourceProof.capture());}
        public NbtCompound toNbt(){var n=base("SEALED",operationId,requiredWalSequence);links(n,planHash,parentHash);n.putString("outcome",outcome.name());n.putString("materialDisposition",materialDisposition.name());n.putString("sourceCaptureHash",sourceCaptureHash);n.putString("childEvidenceRoot",childEvidenceRoot);n.put("receipt",sourceReceipt.toNbt());n.put("proof",sourceProof.toNbt());n.put("fence",sourceFence.toNbt());return n;}
        public static Seal decode(byte[] b){var n=read(b,"SEALED",Set.of("planHash","parentHash","outcome","materialDisposition","sourceCaptureHash","childEvidenceRoot","receipt","proof","fence"));types(n,8,"planHash","parentHash","outcome","materialDisposition","sourceCaptureHash","childEvidenceRoot");types(n,10,"receipt","proof","fence");return canonical(b,new Seal(n.getString("planHash"),n.getUuid("operation"),Outcome.valueOf(n.getString("outcome")),n.getString("sourceCaptureHash"),n.getString("childEvidenceRoot"),FoodEndpointReceipt.fromNbt(n.get("receipt")),FoodScatterSaveEvidence.PositiveCapture.fromNbt(n.get("proof")),FoodScatterSaveEvidence.FenceCut.fromNbt(n.get("fence")),n.getString("parentHash"),n.getLong("requiredWalSequence"),MaterialDisposition.valueOf(n.getString("materialDisposition"))));}
    }
    /** This derives a fixed intent or its completion label. It performs no
     * world mutation; a forced Reconcile is never proof that material was lost. */
    private static MaterialDisposition materialDisposition(SourceDisposition disposition,Set<Integer> persisted){
        if(disposition==null||persisted==null)throw invalid();
        return disposition==SourceDisposition.RETAIN?MaterialDisposition.RETAIN_SOURCE:
                persisted.stream().anyMatch(i->i!=null&&i>=271)?MaterialDisposition.RETAIN_PERSISTED_LOOT:MaterialDisposition.DESTROY_SOURCE;
    }
    public static MaterialDisposition materialDisposition(FoodSourceScatterPlan plan,Reconcile reconcile){
        Objects.requireNonNull(plan);if(reconcile!=null){reconcile.requirePlan(plan);return reconcile.materialDisposition();}
        return plan.children().stream().anyMatch(c->c.role()==FoodScatterItemOrigin.Role.BLOCK_LOOT&&c.spawned())?
                MaterialDisposition.RETAIN_PERSISTED_LOOT:MaterialDisposition.DESTROY_SOURCE;
    }
    public static String partsRoot(List<Part> parts){return root(parts.stream().map(Part::headHash).toList());}
    public static String evidenceRoot(List<ChildSaved> saved){return root(saved.stream().map(ChildSaved::headHash).toList());}
    private static String root(List<String> hashes){return FoodResidentMigrationPlan.digest(String.join("\n",hashes).getBytes(StandardCharsets.US_ASCII));}
    static FoodInventoryImage subtract(FoodSourceScatterPlan p,Set<Integer> present,Set<Integer> destroyed){var n=FoodInventoryImage.readCanonical(p.sourceBeforeImage().bytes(),FoodInventoryImage.MAX_BYTES);var slots=n.getList("slots",10);int[] counts=new int[27];for(int i=0;i<27;i++)counts[i]=FoodSourceScatterPlan.count(FoodScatterObservation.slotImage(p.sourceBeforeImage(),i));for(var c:p.children())if(c.role()==FoodScatterItemOrigin.Role.INVENTORY_SPLIT&&(present.contains(c.ledgerOrdinal())||destroyed.contains(c.ledgerOrdinal()))){counts[c.sourceSlot()]-=FoodSourceScatterPlan.count(c.image());if(counts[c.sourceSlot()]<0)throw invalid();}for(int i=0;i<27;i++){var s=slots.getCompound(i);if(counts[i]==0){s.remove("stack");s.putBoolean("empty",true);}else s.getCompound("stack").putInt("count",counts[i]);}return FoodInventoryImage.fromBytes(FoodInventoryImage.canonicalBytes(n,FoodInventoryImage.MAX_BYTES));}
    static Set<Integer> ordinals(Set<Integer> input,boolean allowEmpty){if(input==null||input.size()>302||!allowEmpty&&input.isEmpty()||input.stream().anyMatch(i->i==null||i<1||i>302))throw invalid();return Collections.unmodifiableSet(new TreeSet<>(input));}
    private static int[] array(Set<Integer> s){return s.stream().mapToInt(Integer::intValue).toArray();}
    private static Set<Integer> set(int[] a){var s=new TreeSet<Integer>();int last=0;for(int i:a){if(i<=last||!s.add(i))throw invalid();last=i;}return ordinals(s,true);}
    private static NbtCompound base(String type,UUID op,long seq){var n=FoodScatterSaveEvidence.base();n.putString("record",type);n.putUuid("operation",op);n.putLong("requiredWalSequence",seq);return n;}
    private static void links(NbtCompound n,String plan,String parent){n.putString("planHash",plan);n.putString("parentHash",parent);}
    private static NbtCompound read(byte[] b,String type,Set<String> extra){if(b==null)throw invalid();var fields=new HashSet<>(extra);fields.addAll(Set.of("schema","record","operation","requiredWalSequence"));var n=FoodScatterSaveEvidence.compound(FoodInventoryImage.readCanonical(b,FoodTransactionWal.MAX_PAYLOAD_BYTES),fields);FoodScatterSaveEvidence.uuid(n,"operation");types(n,8,"record");types(n,4,"requiredWalSequence");if(!type.equals(n.getString("record")))throw invalid();return n;}
    private static void common(String plan,UUID op,String parent,long seq){if(!hash(plan)||op==null||!hash(parent)||seq<1)throw invalid();}
    private static <T extends Payload> T canonical(byte[] bytes,T v){if(!Arrays.equals(bytes,v.encode()))throw invalid();return v;}
    private static boolean hash(String s){return FoodScatterSaveEvidence.hash(s);}
    private static void types(NbtCompound n,int t,String...names){FoodScatterSaveEvidence.types(n,t,names);}
    static IllegalArgumentException invalid(){return new IllegalArgumentException("food-source-scatter-record-invalid");}
}
