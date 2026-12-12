package dev.zyzy.jev.city.durability;

import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.registry.RegistryWrapper;

/** Immutable TARGET delivery obligation at an actual resident death observation.
 * Encoding/decoding is a claim, never a forced death event or native IO proof.
 * This class neither observes nor disposes of the source item, grants save
 * admission, refunds inventory, nor permits mutation. The runtime owner drains
 * prior ACKs before creation. After the independent death plan is forced,
 * recovery retains that plan rather than treating this snapshot as current authority.
 */
public final class FoodActiveChildPickupDeathContext {
    public static final int MAX_BYTES=FoodTransactionWal.MAX_PAYLOAD_BYTES;
    public enum Outcome { CANCEL_UNDELIVERED, DESTROY_DELIVERED }
    public enum DeliveryBasis { NONE, OBSERVED_TARGET_AFTER, FORCED_TARGET_SAVED, FORCED_SOURCE_INTENT }
    private static final Set<String> FIELDS=Set.of("schema","role","plan","committed","deliverySaved","sourceIntent","pickupHead","indexSequence","ownerOpenSequence","observedReceipt","actualImage","actualBirth","deadResident");
    private final FoodScatterChildPickupPlan plan;
    private final FoodScatterChildPickupRecords.Committed committed;
    private final FoodScatterChildPickupRecords.TargetSaved deliverySaved;
    private final FoodScatterChildPickupRecords.SourceIntent sourceIntent;
    private final String pickupHead;
    private final long indexSequence,ownerOpenSequence;
    private final FoodEndpointReceipt observedReceipt;
    private final FoodInventoryImage actualImage;
    private final FoodEndpointBirth actualBirth;
    private final byte[] deadResident;
    private final boolean observedAfter;

    private FoodActiveChildPickupDeathContext(FoodScatterChildPickupPlan plan,
            FoodScatterChildPickupRecords.Committed committed,
            FoodScatterChildPickupRecords.TargetSaved deliverySaved,
            FoodScatterChildPickupRecords.SourceIntent sourceIntent,String pickupHead,
            long indexSequence,long ownerOpenSequence,FoodEndpointReceipt observedReceipt,
            FoodInventoryImage actualImage,FoodEndpointBirth actualBirth,byte[] deadResident){
        this.plan=Objects.requireNonNull(plan);this.committed=committed;this.deliverySaved=deliverySaved;
        this.sourceIntent=sourceIntent;this.pickupHead=pickupHead;this.indexSequence=indexSequence;
        this.ownerOpenSequence=ownerOpenSequence;this.observedReceipt=Objects.requireNonNull(observedReceipt);
        this.actualImage=Objects.requireNonNull(actualImage);this.actualBirth=Objects.requireNonNull(actualBirth);
        this.deadResident=Objects.requireNonNull(deadResident).clone();
        if(!FoodScatterSaveEvidence.hash(pickupHead)||ownerOpenSequence<1||indexSequence<ownerOpenSequence
                ||plan.requiredWalSequence()>indexSequence||!actualBirth.equals(plan.targetBirth())||actualImage.size()!=8)throw invalid();
        if(committed!=null){
            requirePayload(committed);
            if(!Arrays.equals(committed.encode(),FoodScatterChildPickupRecords.Committed.create(plan,committed.requiredWalSequence()).encode()))throw invalid();
        }
        if(deliverySaved!=null){
            requirePayload(deliverySaved);
            if(committed==null||deliverySaved.requiredWalSequence()<=committed.requiredWalSequence()
                    ||!deliverySaved.commitHash().equals(committed.headHash())
                    ||!deliverySaved.proof().route().equals(plan.targetRoute())
                    ||deliverySaved.proof().capture().forcedJournalSequence()<committed.requiredWalSequence()
                    ||deliverySaved.proof().capture().forcedJournalSequence()>=deliverySaved.requiredWalSequence()
                    ||!deliverySaved.manifestHash().equals(FoodScatterChildPickupRecords.targetManifest(plan,committed,deliverySaved.proof().capture())))throw invalid();
        }
        if(sourceIntent!=null){
            requirePayload(sourceIntent);
            if(deliverySaved==null||sourceIntent.requiredWalSequence()<=deliverySaved.requiredWalSequence()
                    ||!sourceIntent.targetSavedHash().equals(deliverySaved.headHash())
                    ||!sourceIntent.sourceAfter().equals(committed.sourceAfter()))throw invalid();
        }
        boolean before=observedReceipt.equals(plan.targetBefore())&&same(actualImage,plan.targetBeforeImage());
        observedAfter=committed!=null&&observedReceipt.equals(committed.targetAfter())&&same(actualImage,plan.targetAfterImage());
        if(!before&&!observedAfter)throw invalid();
        requireNativeTarget();
        // The complete envelope has the existing compact WAL bound, not only
        // each separately bounded nested payload. Fail at construction as well.
        encode();
    }
    /** Only a frozen, already-forced active parent may supply delivery facts. */
    public static FoodActiveChildPickupDeathContext create(FoodTransactionJournalIndex index,UUID transaction,
            FoodEndpointReceipt receipt,FoodInventoryImage actualImage8,FoodEndpointBirth birth,byte[] canonicalDeadResidentNbt){
        Objects.requireNonNull(index);var p=index.childPickup(transaction);
        if(p==null||!p.active())throw invalid();
        var saved=p.sourceIntent()==null?p.latestTargetSaved():p.targetSaves().stream()
                .filter(s->s.headHash().equals(p.sourceIntent().targetSavedHash())).findFirst().orElseThrow(FoodActiveChildPickupDeathContext::invalid);
        var result=new FoodActiveChildPickupDeathContext(p.plan(),p.committed(),saved,p.sourceIntent(),p.latestHash(),index.sequence(),index.ownerOpenSequence(),receipt,actualImage8,birth,canonicalDeadResidentNbt);
        result.requireForced(index);return result;
    }
    /** Rechecks ACK provenance, current boot, exclusive target and exact parent.
     * Unrelated global WAL advancement is allowed; parent advancement is not.
     * COMMITTED remembers targetAfter but leaves the locked current head at before.
     */
    public void requireForced(FoodTransactionJournalIndex index){
        Objects.requireNonNull(index);var p=index.childPickup(plan.transactionId());var endpoint=index.endpoint(plan.targetUuid());
        var born=index.birth(plan.targetUuid());var route=index.routeHead(plan.targetUuid());
        if(index.sequence()<indexSequence||index.ownerOpenSequence()!=ownerOpenSequence||p==null||!p.active()
                ||!Arrays.equals(p.plan().encode(),plan.encode())||!p.latestHash().equals(pickupHead)
                ||!samePayload(committed,p.committed())||!samePayload(sourceIntent,p.sourceIntent())
                ||endpoint==null||!plan.transactionId().equals(endpoint.activeTransaction())||endpoint.historical()
                ||!endpoint.receipt().equals(plan.targetBefore())||!same(endpoint.image(),plan.targetBeforeImage())
                ||born==null||!born.birth().equals(actualBirth)||route==null||!route.birth().equals(actualBirth)
                ||!route.route().equals(plan.targetRoute())||index.death(plan.targetUuid())!=null
                ||index.migrationActive(plan.targetUuid())||index.markerRetirementActive(plan.targetUuid())
                ||index.birthAbandoned(actualBirth)||index.birthReleased(actualBirth))throw invalid();
        var saved=p.sourceIntent()==null?p.latestTargetSaved():p.targetSaves().stream()
                .filter(s->s.headHash().equals(p.sourceIntent().targetSavedHash())).findFirst().orElseThrow(FoodActiveChildPickupDeathContext::invalid);
        if(!samePayload(deliverySaved,saved))throw invalid();
    }
    public boolean matchesForced(FoodTransactionJournalIndex index){try{requireForced(index);return true;}catch(IllegalArgumentException invalid){return false;}}
    private void requirePayload(FoodScatterChildPickupRecords.Payload p){
        if(!p.transactionId().equals(plan.transactionId())||!p.operationId().equals(plan.operationId())||!p.planHash().equals(plan.headHash())
                ||p.requiredWalSequence()<=plan.requiredWalSequence()||p.requiredWalSequence()>indexSequence)throw invalid();
    }
    private void requireNativeTarget(){
        var node=FoodInventoryImage.readCanonical(deadResident,MAX_BYTES);
        FoodResidentRouteIdentity.requireNativeIdentity(actualBirth,null,observedReceipt,node);
        if(!node.contains("Health",5)||!Float.isFinite(node.getFloat("Health"))||node.getFloat("Health")>0
                ||!node.contains("DeathTime",2)||node.getShort("DeathTime")<0
                ||node.contains(FoodResidentMigrationMarker.TAG)||node.contains(FoodScatterItemOrigin.TAG))throw invalid();
        var root=new NbtCompound();root.putIntArray("Position",new int[]{plan.targetRoute().chunkX(),plan.targetRoute().chunkZ()});
        var entities=new NbtList();entities.add(node);root.put("Entities",entities);
        final byte[] raw;try{raw=FoodSaveAdmissionBridge.encodeNative(root);}catch(java.io.IOException malformed){throw invalid();}
        // Isolated root validation, deliberately not whole-world financial admission.
        var projection=FoodEndpointSnapshot.capture(plan.targetRoute().dimension(),"entities",plan.targetRoute().chunkX(),plan.targetRoute().chunkZ(),raw,false);
        FoodResidentRouteIdentity.requireProjection(actualBirth,null,observedReceipt,projection,actualImage);
        plan.requireTarget(projection,observedReceipt,actualImage);
    }
    public Outcome outcome(){return deliveryBasis()==DeliveryBasis.NONE?Outcome.CANCEL_UNDELIVERED:Outcome.DESTROY_DELIVERED;}
    public DeliveryBasis deliveryBasis(){return sourceIntent!=null?DeliveryBasis.FORCED_SOURCE_INTENT:deliverySaved!=null?DeliveryBasis.FORCED_TARGET_SAVED:observedAfter?DeliveryBasis.OBSERVED_TARGET_AFTER:DeliveryBasis.NONE;}
    /** Cargo already durably delivered but missing in an old before save is lost,
     * never reinserted into the dead resident or converted to a source refund. */
    public int unreplayedDestroyedQuantity(){return outcome()==Outcome.DESTROY_DELIVERED&&!observedAfter?sourceQuantity():0;}
    public int sourceQuantity(){return FoodInventoryImage.readCanonical(plan.sourceBeforeImage().bytes(),FoodInventoryImage.MAX_BYTES).getList("slots",10).getCompound(0).getCompound("stack").getInt("count");}
    public FoodScatterChildPickupPlan plan(){return plan;}
    public FoodScatterChildPickupRecords.Committed committed(){return committed;}
    public FoodScatterChildPickupRecords.TargetSaved deliverySaved(){return deliverySaved;}
    public FoodScatterChildPickupRecords.SourceIntent sourceIntent(){return sourceIntent;}
    public String pickupHead(){return pickupHead;}
    public long indexSequence(){return indexSequence;}
    public long ownerOpenSequence(){return ownerOpenSequence;}
    public FoodEndpointReceipt observedReceipt(){return observedReceipt;}
    public FoodInventoryImage actualImage(){return actualImage;}
    public FoodEndpointBirth actualBirth(){return actualBirth;}
    public byte[] canonicalDeadResidentNbt(){return deadResident.clone();}
    public NbtCompound toNbt(){var n=FoodScatterSaveEvidence.base();n.putString("role","ACTIVE_CHILD_PICKUP_TARGET_DEATH_CONTEXT");n.putByteArray("plan",plan.encode());
        n.putByteArray("committed",committed==null?new byte[0]:committed.encode());n.putByteArray("deliverySaved",deliverySaved==null?new byte[0]:deliverySaved.encode());n.putByteArray("sourceIntent",sourceIntent==null?new byte[0]:sourceIntent.encode());
        n.putString("pickupHead",pickupHead);n.putLong("indexSequence",indexSequence);n.putLong("ownerOpenSequence",ownerOpenSequence);
        n.put("observedReceipt",observedReceipt.toNbt());n.putByteArray("actualImage",actualImage.bytes());n.put("actualBirth",actualBirth.toNbt());n.putByteArray("deadResident",deadResident.clone());return n;}
    public byte[] encode(){return FoodInventoryImage.canonicalBytes(toNbt(),MAX_BYTES);}
    public String headHash(){return FoodResidentMigrationPlan.digest(encode());}
    /** Strict structural/native decoding; call requireForced separately. */
    public static FoodActiveChildPickupDeathContext decode(byte[] bytes,RegistryWrapper.WrapperLookup lookup){
        var n=FoodScatterSaveEvidence.compound(FoodInventoryImage.readCanonical(bytes,MAX_BYTES),FIELDS);
        FoodScatterSaveEvidence.types(n,8,"role","pickupHead");FoodScatterSaveEvidence.types(n,4,"indexSequence","ownerOpenSequence");
        FoodScatterSaveEvidence.types(n,7,"plan","committed","deliverySaved","sourceIntent","actualImage","deadResident");FoodScatterSaveEvidence.types(n,10,"observedReceipt","actualBirth");
        if(!"ACTIVE_CHILD_PICKUP_TARGET_DEATH_CONTEXT".equals(n.getString("role")))throw invalid();
        var c=n.getByteArray("committed");var s=n.getByteArray("deliverySaved");var i=n.getByteArray("sourceIntent");var image=FoodInventoryImage.fromBytes(n.getByteArray("actualImage"));image.decodeStacks(lookup);
        var result=new FoodActiveChildPickupDeathContext(FoodScatterChildPickupPlan.decode(n.getByteArray("plan"),lookup),c.length==0?null:FoodScatterChildPickupRecords.Committed.decode(c),s.length==0?null:FoodScatterChildPickupRecords.TargetSaved.decode(s),i.length==0?null:FoodScatterChildPickupRecords.SourceIntent.decode(i),n.getString("pickupHead"),n.getLong("indexSequence"),n.getLong("ownerOpenSequence"),FoodEndpointReceipt.fromNbt(n.get("observedReceipt")),image,FoodEndpointBirth.fromNbt(n.get("actualBirth")),n.getByteArray("deadResident"));
        if(!Arrays.equals(bytes,result.encode()))throw invalid();return result;
    }
    private static boolean same(FoodInventoryImage a,FoodInventoryImage b){return a!=null&&b!=null&&Arrays.equals(a.bytes(),b.bytes());}
    private static boolean samePayload(FoodScatterChildPickupRecords.Payload a,FoodScatterChildPickupRecords.Payload b){return a==null?b==null:b!=null&&Arrays.equals(a.encode(),b.encode());}
    private static IllegalArgumentException invalid(){return new IllegalArgumentException("food-active-child-pickup-target-death-context-invalid");}
}
