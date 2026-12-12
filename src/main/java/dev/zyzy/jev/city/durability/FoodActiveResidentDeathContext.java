package dev.zyzy.jev.city.durability;

import java.util.Arrays;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.RegistryWrapper;

/** Captured parent settlement, not a second transfer or a refund inferred from a planned COMMIT. */
public record FoodActiveResidentDeathContext(FoodPickupRecord parent,FoodTransactionJournalIndex.Stage parentStage,
        FoodTransactionJournalIndex.Transition committed,FoodEndpointBirth sourceBirth,FoodEndpointSaveWitness.Route sourceRoute,
        FoodEndpointReceipt sourceObservedReceipt,FoodInventoryImage sourceObservedImage,
        FoodEndpointReceipt sourceFinalReceipt,FoodInventoryImage sourceFinalImage,
        FoodEndpointReceipt targetObservedReceipt,FoodInventoryImage targetObservedImage,
        Outcome outcome,int unreplayedDestroyedQuantity,FoodResidentDeathRouteProvenance routeProvenance){
    public enum Outcome {CANCEL_UNDELIVERED,RETURN_UNDELIVERED,DESTROY_DELIVERED}
    public FoodActiveResidentDeathContext {
        if(parent==null||parentStage==null||sourceRoute==null||sourceObservedReceipt==null||sourceObservedImage==null||sourceFinalReceipt==null||sourceFinalImage==null||targetObservedReceipt==null||targetObservedImage==null||outcome==null||sourceObservedImage.size()!=27||sourceFinalImage.size()!=27||targetObservedImage.size()!=8||!"chunk".equals(sourceRoute.storageType())||!parent.sourceBefore().identity().dimension().equals(sourceRoute.dimension())||parent.sourceBefore().identity().x()>>4!=sourceRoute.chunkX()||parent.sourceBefore().identity().z()>>4!=sourceRoute.chunkZ())throw invalid();
        if(sourceBirth!=null&&(!sourceBirth.identity().equals(parent.sourceBefore().identity())||!sourceBirth.journalId().equals(parent.journalId())))throw invalid();
        boolean sb=matches(sourceObservedReceipt,sourceObservedImage,parent.sourceBefore(),parent.sourceBeforeImage());
        boolean tb=matches(targetObservedReceipt,targetObservedImage,parent.targetBefore(),parent.targetBeforeImage());
        boolean sa=committed!=null&&matches(sourceObservedReceipt,sourceObservedImage,committed.source(),parent.sourceAfterImage());
        boolean ta=committed!=null&&matches(targetObservedReceipt,targetObservedImage,committed.target(),parent.targetAfterImage());
        if(!sb&&!sa||!tb&&!ta||sb&&ta&&parentStage!=FoodTransactionJournalIndex.Stage.APPLIED&&parentStage!=FoodTransactionJournalIndex.Stage.SEALED||parentStage==FoodTransactionJournalIndex.Stage.PREPARED&&(!sb||!tb||committed!=null)
                ||parentStage!=FoodTransactionJournalIndex.Stage.PREPARED&&parentStage!=FoodTransactionJournalIndex.Stage.COMMITTED&&parentStage!=FoodTransactionJournalIndex.Stage.APPLIED&&parentStage!=FoodTransactionJournalIndex.Stage.SEALED
                ||parentStage!=FoodTransactionJournalIndex.Stage.PREPARED&&(committed==null||!Arrays.equals(committed.encode(),FoodTransactionJournalIndex.Transition.applied(parent,committed.source().requiredWalSequence()).encode())))throw invalid();
        boolean delivered=parentStage==FoodTransactionJournalIndex.Stage.APPLIED||parentStage==FoodTransactionJournalIndex.Stage.SEALED||ta;
        Outcome expected=delivered?Outcome.DESTROY_DELIVERED:sa?Outcome.RETURN_UNDELIVERED:Outcome.CANCEL_UNDELIVERED;
        if(outcome!=expected||unreplayedDestroyedQuantity!=(delivered&&tb?parent.quantity():0)
                ||!same(sourceFinalImage,delivered?parent.sourceAfterImage():parent.sourceBeforeImage())
                ||!sourceFinalReceipt.isSuccessorOf(sourceObservedReceipt)||sourceFinalReceipt.phase()!=(delivered?FoodEndpointReceipt.Phase.APPLIED:FoodEndpointReceipt.Phase.CANCELLED)
                ||!sourceFinalReceipt.imageHash().equals(sourceFinalImage.digest())||sourceFinalReceipt.transactionId()==null||(sourceFinalReceipt.operationId().equals(parent.operationId())||sourceFinalReceipt.operationId().equals(parent.transactionId()))||!sourceFinalReceipt.transactionId().equals(sourceFinalReceipt.operationId())
                ||routeProvenance!=null&&(!matches(routeProvenance.receipt(),routeProvenance.image(),parent.targetBefore(),parent.targetBeforeImage())&&!(committed!=null&&matches(routeProvenance.receipt(),routeProvenance.image(),committed.target(),parent.targetAfterImage()))) )throw invalid();
    }
    public static FoodActiveResidentDeathContext create(FoodPickupRecord parent,FoodTransactionJournalIndex.Stage stage,FoodTransactionJournalIndex.Transition committed,FoodEndpointBirth sourceBirth,FoodEndpointSaveWitness.Route sourceRoute,
            FoodEndpointReceipt sourceReceipt,FoodInventoryImage sourceImage,FoodEndpointReceipt targetReceipt,FoodInventoryImage targetImage,UUID operation,long sequence,FoodResidentDeathRouteProvenance provenance){
        boolean targetAfter=committed!=null&&matches(targetReceipt,targetImage,committed.target(),parent.targetAfterImage());
        boolean delivered=stage==FoodTransactionJournalIndex.Stage.APPLIED||stage==FoodTransactionJournalIndex.Stage.SEALED||targetAfter;
        boolean sourceAfter=committed!=null&&matches(sourceReceipt,sourceImage,committed.source(),parent.sourceAfterImage());
        var image=delivered?parent.sourceAfterImage():parent.sourceBeforeImage();
        var finalReceipt=FoodEndpointReceipt.create(parent.journalId(),sourceReceipt.identity(),Math.addExact(sourceReceipt.revision(),1),operation,operation,delivered?FoodEndpointReceipt.Phase.APPLIED:FoodEndpointReceipt.Phase.CANCELLED,sourceReceipt.headHash(),image.digest(),sequence);
        return new FoodActiveResidentDeathContext(parent,stage,committed,sourceBirth,sourceRoute,sourceReceipt,sourceImage,finalReceipt,image,targetReceipt,targetImage,delivered?Outcome.DESTROY_DELIVERED:sourceAfter?Outcome.RETURN_UNDELIVERED:Outcome.CANCEL_UNDELIVERED,delivered&&!targetAfter?parent.quantity():0,provenance);
    }
    private static boolean same(FoodInventoryImage a,FoodInventoryImage b){return Arrays.equals(a.bytes(),b.bytes());}
    public static boolean matches(FoodEndpointReceipt r,FoodInventoryImage i,FoodEndpointReceipt expected,FoodInventoryImage image){return expected.equals(r)&&same(i,image);}
    public NbtCompound toNbt(){var n=new NbtCompound();n.putInt("schema",1);n.putByteArray("parent",parent.encode());n.putString("parentStage",parentStage.name());if(committed!=null)n.putByteArray("committed",committed.encode());if(sourceBirth!=null)n.put("sourceBirth",sourceBirth.toNbt());n.put("sourceRoute",FoodResidentMigrationMarker.routeNbt(sourceRoute));n.put("sourceObservedReceipt",sourceObservedReceipt.toNbt());n.putByteArray("sourceObservedImage",sourceObservedImage.bytes());n.put("sourceFinalReceipt",sourceFinalReceipt.toNbt());n.putByteArray("sourceFinalImage",sourceFinalImage.bytes());n.put("targetObservedReceipt",targetObservedReceipt.toNbt());n.putByteArray("targetObservedImage",targetObservedImage.bytes());n.putString("outcome",outcome.name());n.putInt("unreplayedDestroyedQuantity",unreplayedDestroyedQuantity);if(routeProvenance!=null)n.put("routeProvenance",routeProvenance.toNbt());return n;}
    public static FoodActiveResidentDeathContext fromNbt(NbtCompound n,RegistryWrapper.WrapperLookup lookup){
        var fields=new java.util.HashSet<>(Set.of("schema","parent","parentStage","sourceRoute","sourceObservedReceipt","sourceObservedImage","sourceFinalReceipt","sourceFinalImage","targetObservedReceipt","targetObservedImage","outcome","unreplayedDestroyedQuantity"));for(String f:new String[]{"committed","sourceBirth","routeProvenance"})if(n.contains(f))fields.add(f);FoodResidentMigrationPlan.exact(n,fields);if(!n.contains("schema",3)||n.getInt("schema")!=1)throw invalid();
        for(String f:new String[]{"parent","sourceObservedImage","sourceFinalImage","targetObservedImage"})if(!n.contains(f,7))throw invalid();for(String f:new String[]{"sourceRoute","sourceObservedReceipt","sourceFinalReceipt","targetObservedReceipt"})if(!n.contains(f,10))throw invalid();if(!n.contains("parentStage",8)||!n.contains("outcome",8)||!n.contains("unreplayedDestroyedQuantity",3)||n.contains("committed")&&!n.contains("committed",7)||n.contains("sourceBirth")&&!n.contains("sourceBirth",10)||n.contains("routeProvenance")&&!n.contains("routeProvenance",10))throw invalid();
        var si=FoodInventoryImage.fromBytes(n.getByteArray("sourceObservedImage"));var sf=FoodInventoryImage.fromBytes(n.getByteArray("sourceFinalImage"));var ti=FoodInventoryImage.fromBytes(n.getByteArray("targetObservedImage"));si.decodeStacks(lookup);sf.decodeStacks(lookup);ti.decodeStacks(lookup);
        return new FoodActiveResidentDeathContext(FoodPickupRecord.decode(n.getByteArray("parent"),lookup),FoodTransactionJournalIndex.Stage.valueOf(n.getString("parentStage")),n.contains("committed")?FoodTransactionJournalIndex.Transition.decode(n.getByteArray("committed")):null,n.contains("sourceBirth")?FoodEndpointBirth.fromNbt(n.get("sourceBirth")):null,FoodResidentMigrationMarker.route(n.getCompound("sourceRoute")),FoodEndpointReceipt.fromNbt(n.get("sourceObservedReceipt")),si,FoodEndpointReceipt.fromNbt(n.get("sourceFinalReceipt")),sf,FoodEndpointReceipt.fromNbt(n.get("targetObservedReceipt")),ti,Outcome.valueOf(n.getString("outcome")),n.getInt("unreplayedDestroyedQuantity"),n.contains("routeProvenance")?FoodResidentDeathRouteProvenance.fromNbt(n.getCompound("routeProvenance"),lookup):null);
    }
    private static IllegalArgumentException invalid(){return new IllegalArgumentException("food-active-resident-death-context-invalid");}
}
