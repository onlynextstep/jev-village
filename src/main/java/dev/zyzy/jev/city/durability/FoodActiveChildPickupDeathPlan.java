package dev.zyzy.jev.city.durability;

import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.registry.RegistryWrapper;

/** Fixed death takeover intent, not an observation of native persistence.
 * The PREPARED ACK is an independent source removal authority only for delivered
 * cargo. It never inserts the planned target after, spawns a source or refunds it.
 */
public record FoodActiveChildPickupDeathPlan(UUID operationId,FoodActiveChildPickupDeathContext context,
        boolean sourceInitiallyPresent,FoodEndpointReceipt sourceReceipt,FoodInventoryImage sourceImage,
        FoodEndpointReceipt targetDestroyed,long requiredWalSequence) {
    public static final int MAX_BYTES=FoodTransactionWal.MAX_PAYLOAD_BYTES;
    private static final Set<String> FIELDS=Set.of("schema","role","operation","context","sourceInitiallyPresent","sourceReceipt","sourceImage","targetDestroyed","requiredWalSequence");
    public FoodActiveChildPickupDeathPlan {
        if(operationId==null||context==null||sourceReceipt==null||sourceImage==null||targetDestroyed==null
                ||operationId.equals(context.plan().transactionId())||operationId.equals(context.plan().operationId())
                ||operationId.equals(context.plan().originalOrigin().scatterOperation())
                ||requiredWalSequence<=context.indexSequence()||sourceImage.size()!=1
                ||!sourceInitiallyPresent&&context.sourceIntent()==null)throw invalid();
        var p=context.plan();boolean cancel=context.outcome()==FoodActiveChildPickupDeathContext.Outcome.CANCEL_UNDELIVERED;
        if(!targetDestroyed.equals(destroyed(context.observedReceipt(),context.actualImage(),operationId,p.transactionId(),requiredWalSequence)))throw invalid();
        if(cancel){if(!sourceInitiallyPresent||!sourceReceipt.equals(p.sourceBefore())||!FoodSourceScatterPlan.same(sourceImage,p.sourceBeforeImage()))throw invalid();}
        else if(!isEmpty(sourceImage)||!sourceReceipt.equals(destroyed(p.sourceBefore(),sourceImage,operationId,p.transactionId(),requiredWalSequence)))throw invalid();
        // Whole bounded envelope checked on creation, not deferred until writer append.
        FoodInventoryImage.canonicalBytes(nbt(operationId,context,sourceInitiallyPresent,sourceReceipt,sourceImage,targetDestroyed,requiredWalSequence),MAX_BYTES);
    }
    /** Pure projection validation of the actual source supplied by the owner.
     * The owner additionally checks native life/root and complete original-worker
     * scans; this local projection is not a whole-world absence or native IO proof.
     */
    public static FoodActiveChildPickupDeathPlan create(FoodTransactionJournalIndex index,UUID operation,
            FoodActiveChildPickupDeathContext context,FoodEndpointSnapshot.Projection sourceObservation,
            long sequence,RegistryWrapper.WrapperLookup lookup){
        context.requireForced(index);boolean present=requireSourceObservation(context,sourceObservation);
        var p=context.plan();var image=context.outcome()==FoodActiveChildPickupDeathContext.Outcome.CANCEL_UNDELIVERED?p.sourceBeforeImage():FoodInventoryImage.fromStacks(List.of(net.minecraft.item.ItemStack.EMPTY),lookup);
        var source=context.outcome()==FoodActiveChildPickupDeathContext.Outcome.CANCEL_UNDELIVERED?p.sourceBefore():destroyed(p.sourceBefore(),image,operation,p.transactionId(),sequence);
        return new FoodActiveChildPickupDeathPlan(operation,context,present,source,image,destroyed(context.observedReceipt(),context.actualImage(),operation,p.transactionId(),sequence),sequence);
    }
    public static boolean requireSourceObservation(FoodActiveChildPickupDeathContext context,FoodEndpointSnapshot.Projection raw){
        if(raw==null)throw invalid();var p=context.plan();var item=raw.scatterItems().items().get(p.sourceUuid());
        if(item==null){
            if(context.sourceIntent()==null||raw.entities().contains(p.sourceUuid())
                    ||raw.endpoints().stream().anyMatch(e->e.receipt().identity().endpointId().equals(p.sourceUuid()))
                    ||raw.births().stream().anyMatch(e->e.birth().identity().endpointId().equals(p.sourceUuid()))
                    ||raw.cancellations().stream().anyMatch(e->e.cancellation().identity().endpointId().equals(p.sourceUuid())))throw invalid();
            return false;
        }
        var pos=raw.positions().get(p.sourceUuid());
        if(!item.isFinal()||!item.origin().equals(p.originalOrigin())||!item.receipt().equals(p.sourceBefore())
                ||!FoodSourceScatterPlan.same(item.image(),p.sourceBeforeImage())||pos==null
                ||Double.compare(pos.x(),p.sourceX())!=0||Double.compare(pos.y(),p.sourceY())!=0||Double.compare(pos.z(),p.sourceZ())!=0)throw invalid();
        return true;
    }
    public UUID transactionId(){return context.plan().transactionId();}
    public UUID journalId(){return context.plan().journalId();}
    public UUID sourceUuid(){return context.plan().sourceUuid();}
    public UUID targetUuid(){return context.plan().targetUuid();}
    public FoodActiveChildPickupDeathContext.Outcome outcome(){return context.outcome();}
    public boolean sourceRetained(){return outcome()==FoodActiveChildPickupDeathContext.Outcome.CANCEL_UNDELIVERED;}
    public FoodInventoryImage targetImage(){return context.actualImage();}
    public FoodEndpointBirth targetBirth(){return context.actualBirth();}
    public FoodEndpointSaveWitness.Route sourceRoute(){return context.plan().sourceRoute();}
    public FoodEndpointSaveWitness.Route targetRoute(){return context.plan().targetRoute();}
    public String sourceRemovalAuthorityHash(){return sourceRetained()?FoodEndpointReceipt.ZERO_HASH:context.sourceIntent()==null?headHash():context.sourceIntent().headHash();}
    public NbtCompound toNbt(){return nbt(operationId,context,sourceInitiallyPresent,sourceReceipt,sourceImage,targetDestroyed,requiredWalSequence);}
    public byte[] encode(){return FoodInventoryImage.canonicalBytes(toNbt(),MAX_BYTES);}
    public String headHash(){return FoodResidentMigrationPlan.digest(encode());}
    private static NbtCompound nbt(UUID op,FoodActiveChildPickupDeathContext context,boolean present,FoodEndpointReceipt source,FoodInventoryImage image,FoodEndpointReceipt target,long seq){
        var n=FoodScatterSaveEvidence.base();n.putString("role","ACTIVE_CHILD_PICKUP_DEATH_PLAN");n.putUuid("operation",op);n.putByteArray("context",context.encode());n.putByte("sourceInitiallyPresent",(byte)(present?1:0));n.put("sourceReceipt",source.toNbt());n.putByteArray("sourceImage",image.bytes());n.put("targetDestroyed",target.toNbt());n.putLong("requiredWalSequence",seq);return n;
    }
    public static FoodActiveChildPickupDeathPlan decode(byte[] bytes,RegistryWrapper.WrapperLookup lookup){
        var n=FoodScatterSaveEvidence.compound(FoodInventoryImage.readCanonical(bytes,MAX_BYTES),FIELDS);FoodScatterSaveEvidence.uuid(n,"operation");FoodScatterSaveEvidence.types(n,8,"role");FoodScatterSaveEvidence.types(n,7,"context","sourceImage");FoodScatterSaveEvidence.types(n,10,"sourceReceipt","targetDestroyed");FoodScatterSaveEvidence.types(n,1,"sourceInitiallyPresent");FoodScatterSaveEvidence.types(n,4,"requiredWalSequence");
        if(!"ACTIVE_CHILD_PICKUP_DEATH_PLAN".equals(n.getString("role"))||n.getByte("sourceInitiallyPresent")<0||n.getByte("sourceInitiallyPresent")>1)throw invalid();
        var image=FoodInventoryImage.fromBytes(n.getByteArray("sourceImage"));image.decodeStacks(lookup);
        var p=new FoodActiveChildPickupDeathPlan(n.getUuid("operation"),FoodActiveChildPickupDeathContext.decode(n.getByteArray("context"),lookup),n.getByte("sourceInitiallyPresent")==1,FoodEndpointReceipt.fromNbt(n.get("sourceReceipt")),image,FoodEndpointReceipt.fromNbt(n.get("targetDestroyed")),n.getLong("requiredWalSequence"));
        if(!Arrays.equals(bytes,p.encode()))throw invalid();return p;
    }
    private static FoodEndpointReceipt destroyed(FoodEndpointReceipt before,FoodInventoryImage image,UUID operation,UUID tx,long seq){return FoodEndpointReceipt.create(before.journalId(),before.identity(),Math.addExact(before.revision(),1),operation,tx,FoodEndpointReceipt.Phase.DESTROYED,before.headHash(),image.digest(),seq);}
    private static boolean isEmpty(FoodInventoryImage image){return FoodInventoryImage.readCanonical(image.bytes(),FoodInventoryImage.MAX_BYTES).getList("slots",10).getCompound(0).contains("empty");}
    static IllegalArgumentException invalid(){return new IllegalArgumentException("food-active-child-pickup-death-plan-invalid");}
}
