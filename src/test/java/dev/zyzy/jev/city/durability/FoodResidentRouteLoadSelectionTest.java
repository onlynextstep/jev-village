package dev.zyzy.jev.city.durability;

import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.nbt.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FoodResidentRouteLoadSelectionTest {
    private void run(String name)throws Throwable{MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodResidentRouteLoadSelectionTestChecks",name);}
    @Test void knownMigrationMarkerCannotAccompanyChangedFinancialReceipt()throws Throwable{run("knownMigrationMarkerCannotAccompanyChangedFinancialReceipt");}
    @Test void boundCurrentNativeConsumptionIsPreservedAndOtherRouteCopyNotExposed()throws Throwable{run("boundCurrentNativeConsumptionIsPreservedAndOtherRouteCopyNotExposed");}
    @Test void preparedPrefersExactActualDestinationAndSuppressesSource()throws Throwable{run("preparedPrefersExactActualDestinationAndSuppressesSource");}
    @Test void preparedFallbackRequiresOriginalSourceAndPreservesNativeFields()throws Throwable{run("preparedFallbackRequiresOriginalSourceAndPreservesNativeFields");}
    @Test void savedMissingDestinationCannotReviveSource()throws Throwable{run("savedMissingDestinationCannotReviveSource");}
    @Test void wrongMarkerAndSourceNativeMirrorFailWithoutMutatingInput()throws Throwable{run("wrongMarkerAndSourceNativeMirrorFailWithoutMutatingInput");}
    @Test void duplicateUuidAndManagedPassengerRemainUnmodifiedOnFailure()throws Throwable{run("duplicateUuidAndManagedPassengerRemainUnmodifiedOnFailure");}
    @Test void fallbackKeepsNewerActualFoodClockAndUnrelatedPassengers()throws Throwable{run("fallbackKeepsNewerActualFoodClockAndUnrelatedPassengers");}
    @Test void unknownMarkerFailsAndUnmanagedChunksKeepTheirNativeData()throws Throwable{run("unknownMarkerFailsAndUnmanagedChunksKeepTheirNativeData");}
    @Test void cachedEmptyDestinationWaitsForJournalAndStillSelectsPairedSource()throws Throwable{run("cachedEmptyDestinationWaitsForJournalAndStillSelectsPairedSource");}
    @Test void cacheShortcutIsOnlyAllowedForResolvedUnmanagedRoutes()throws Throwable{run("cacheShortcutIsOnlyAllowedForResolvedUnmanagedRoutes");}
    @Test void nativeReadsRemainPrivateAndFailedPairedReadDoesNotExposeAnyEntity()throws Throwable{run("nativeReadsRemainPrivateAndFailedPairedReadDoesNotExposeAnyEntity");}
    @Test void preparedOldSourceImageCannotBeReplacedWithPlanInventory()throws Throwable{run("preparedOldSourceImageCannotBeReplacedWithPlanInventory");}
    @Test void preparedActualPremarkerDestinationKeepsItsCompleteNativeStateWithoutSaveProof()throws Throwable{run("preparedActualPremarkerDestinationKeepsItsCompleteNativeStateWithoutSaveProof");}
    @Test void premarkerDestinationRequiresExactActualSourceAndCannotExtendToSaved()throws Throwable{run("premarkerDestinationRequiresExactActualSourceAndCannotExtendToSaved");}
    @Test void unretiredBaselineLoadsDirectHistoricalParentOnlyWithExactCurrentImage()throws Throwable{run("unretiredBaselineLoadsDirectHistoricalParentOnlyWithExactCurrentImage");}
    @Test void baselineRejectsWrongImageAndNonDirectAncestorWithoutMutatingRawData()throws Throwable{run("baselineRejectsWrongImageAndNonDirectAncestorWithoutMutatingRawData");}
    @Test void retiredBaselineClosesParentExceptionAndKeepsCurrentNativeConsumption()throws Throwable{run("retiredBaselineClosesParentExceptionAndKeepsCurrentNativeConsumption");}
    @Test void boundPreparedLoadAcceptsOnlyExactBeforeReceiptAndImage()throws Throwable{run("boundPreparedLoadAcceptsOnlyExactBeforeReceiptAndImage");}
    @Test void boundCommittedAndAppliedLoadAcceptBothExactImagesWithoutRewritingReceipt()throws Throwable{run("boundCommittedAndAppliedLoadAcceptBothExactImagesWithoutRewritingReceipt");}
    @Test void boundSealedLoadRejectsOldReceiptAndPreservesCurrentConsumption()throws Throwable{run("boundSealedLoadRejectsOldReceiptAndPreservesCurrentConsumption");}
    @Test void boundAbortClosesBaselineParentExceptionWithoutChangingBeforeReceipt()throws Throwable{run("boundAbortClosesBaselineParentExceptionWithoutChangingBeforeReceipt");}
    @Test void wrongBoundRouteSuppressesKnownHistoricalCopyAndPreservesUnrelatedPassengers()throws Throwable{run("wrongBoundRouteSuppressesKnownHistoricalCopyAndPreservesUnrelatedPassengers");}
    @Test void boundFinancialLoadRejectsUnknownReceiptWrongBornAndNativeMirrorMismatch()throws Throwable{run("boundFinancialLoadRejectsUnknownReceiptWrongBornAndNativeMirrorMismatch");}
}

/** Uses the independent real WAL/index fixture; tests selection, not MC startup or actual disk writes. */
class FoodResidentRouteLoadSelectionTestChecks {
    static void initializeRegistries(){FoodResidentMigrationTestChecks.initializeRegistries();}
    private final FoodResidentMigrationTestChecks fixture=new FoodResidentMigrationTestChecks();
    private Object invoke(String name,Class<?>[] types,Object...args)throws Exception{
        var method=fixture.getClass().getDeclaredMethod(name,types);method.setAccessible(true);
        try{return method.invoke(fixture,args);}catch(InvocationTargetException e){throw new AssertionError(e.getCause());}
    }
    @SuppressWarnings("unchecked") private <T>T field(String name)throws Exception{var field=fixture.getClass().getDeclaredField(name);field.setAccessible(true);return(T)field.get(fixture);}
    private void setup()throws Exception{invoke("setup",new Class<?>[0]);}
    private void prepare()throws Exception{invoke("prepare",new Class<?>[0]);}
    private FoodTransactionJournalIndex index()throws Exception{return field("index");}
    private FoodResidentMigrationPlan plan()throws Exception{return field("plan");}
    private FoodEndpointSaveWitness.Route from()throws Exception{return field("from");}
    private FoodEndpointSaveWitness.Route to()throws Exception{return field("to");}
    private NbtCompound resident(FoodEndpointSaveWitness.Route route)throws Exception{return(NbtCompound)invoke("resident",new Class<?>[]{FoodEndpointSaveWitness.Route.class},route);}
    private NbtCompound chunk(FoodEndpointSaveWitness.Route route,NbtCompound...nodes){var n=new NbtCompound();n.putIntArray("Position",new int[]{route.chunkX(),route.chunkZ()});var list=new NbtList();for(var node:nodes)list.add(node);n.put("Entities",list);return n;}
    private Optional<NbtCompound> select(FoodEndpointSaveWitness.Route request,Optional<NbtCompound> raw,FoodEndpointSaveWitness.Route pair,Optional<NbtCompound> paired)throws Exception{
        return FoodResidentRouteLoadSelection.select(request,raw,pair==null?Map.of():Map.of(pair,paired),index());
    }
    private NbtCompound dest()throws Exception{var n=resident(to());n.put(FoodResidentMigrationMarker.TAG,plan().marker().toNbt());return n;}
    void knownMigrationMarkerCannotAccompanyChangedFinancialReceipt()throws Exception{
        setup();prepare();invoke("destination",new Class<?>[0]);
        var seal=(FoodResidentMigrationSeal)invoke("seal",new Class<?>[0]);
        append(FoodTransactionWal.Kind.MIGRATION_SEALED,plan().operationId(),seal.encode());
        var valid=chunk(to(),dest());assertEquals(valid,select(to(),Optional.of(valid),null,Optional.empty()).orElseThrow());
        var current=baseline(plan().rootUuid(),plan().image());
        var conflicting=financialResident(to(),current,plan().image());conflicting.put(FoodResidentMigrationMarker.TAG,plan().marker().toNbt());
        var raw=chunk(to(),conflicting);var unchanged=raw.copy();
        var rejected=assertThrows(IllegalArgumentException.class,()->select(to(),Optional.of(raw),null,Optional.empty()));
        assertEquals("food-route-load-marker-endpoint-identity",rejected.getMessage());assertEquals(unchanged,raw);
    }
    private net.minecraft.registry.RegistryWrapper.WrapperLookup lookup()throws Exception{return field("lookup");}
    private void append(FoodTransactionWal.Kind kind,UUID operation,byte[] payload)throws Exception{
        invoke("append",new Class<?>[]{FoodTransactionWal.Kind.class,UUID.class,byte[].class},kind,operation,payload);
    }
    private FoodEndpointReceipt baseline(UUID id,FoodInventoryImage currentImage)throws Exception{
        var parent=index().endpoint(id).receipt();assertTrue(index().endpoint(id).historical());
        var receipt=FoodEndpointReceipt.create(parent.journalId(),parent.identity(),parent.revision()+1,UUID.randomUUID(),
                UUID.randomUUID(),FoodEndpointReceipt.Phase.BASELINE,parent.headHash(),currentImage.digest(),index().sequence()+1);
        append(FoodTransactionWal.Kind.ANCHOR,receipt.operationId(),new FoodEndpointAnchorRecord(receipt,currentImage,index().birth(id).birth()).encode());
        return receipt;
    }
    private void retire(FoodEndpointReceipt receipt)throws Exception{
        append(FoodTransactionWal.Kind.ANCHOR_RETIRED,UUID.randomUUID(),new FoodEndpointAnchorRecord(receipt,
                index().endpoint(receipt.identity().endpointId()).image(),index().birth(receipt.identity().endpointId()).birth()).encode());
    }
    private NbtCompound financialResident(FoodEndpointSaveWitness.Route route,FoodEndpointReceipt receipt,FoodInventoryImage inventory)throws Exception{
        var node=resident(route);node.put(FoodEndpointReceipt.TAG,receipt.toNbt());node.putByteArray(FoodEndpointState.INVENTORY_TAG,inventory.bytes());
        var nativeItems=new NbtList();var slots=FoodInventoryImage.readCanonical(inventory.bytes(),FoodInventoryImage.MAX_BYTES).getList("slots",10);
        for(int slot=0;slot<inventory.size();slot++)if(slots.getCompound(slot).contains("stack"))nativeItems.add(slots.getCompound(slot).getCompound("stack").copy());
        node.put("Inventory",nativeItems);return node;
    }
    private NbtCompound acceptedCurrent(FoodEndpointReceipt receipt,FoodInventoryImage inventory)throws Exception{
        var node=financialResident(from(),receipt,inventory);node.putFloat("Health",9);node.putString("CustomName","native-financial-state");
        var input=chunk(from(),node);var unchanged=input.copy();var selected=select(from(),Optional.of(input),null,Optional.empty()).orElseThrow();
        assertEquals(unchanged,input);assertEquals(input,selected);assertNotSame(input,selected);
        var exposed=selected.getList("Entities",10).getCompound(0);assertEquals(receipt,FoodEndpointReceipt.fromNbt(exposed.get(FoodEndpointReceipt.TAG)));
        assertArrayEquals(inventory.bytes(),exposed.getByteArray(FoodEndpointState.INVENTORY_TAG));return exposed;
    }
    private void rejectedCurrent(FoodEndpointReceipt receipt,FoodInventoryImage inventory)throws Exception{
        rejectRaw(from(),chunk(from(),financialResident(from(),receipt,inventory)));
    }
    private void rejectRaw(FoodEndpointSaveWitness.Route route,NbtCompound input)throws Exception{
        var unchanged=input.copy();assertThrows(IllegalArgumentException.class,()->select(route,Optional.of(input),null,Optional.empty()));assertEquals(unchanged,input);
    }
    private FoodInventoryImage emptyInventory()throws Exception{
        return FoodInventoryImage.capture(new net.minecraft.inventory.SimpleInventory(8),lookup());
    }
    private net.minecraft.inventory.SimpleInventory detachedInventory(FoodInventoryImage image)throws Exception{
        var inventory=new net.minecraft.inventory.SimpleInventory(image.size());var stacks=image.decodeStacks(lookup());
        for(int slot=0;slot<stacks.size();slot++)inventory.setStack(slot,stacks.get(slot));return inventory;
    }
    private FoodPickupRecord nextPickup()throws Exception{
        var sourceId=field("srcId");var source=index().endpoint(((FoodEndpointReceipt.Identity)sourceId).endpointId());
        var sourceBefore=baseline(source.receipt().identity().endpointId(),source.image());
        var targetBefore=baseline(plan().rootUuid(),field("image"));
        return FoodPickupRecord.plan(sourceBefore.journalId(),UUID.randomUUID(),UUID.randomUUID(),sourceBefore,targetBefore,
                detachedInventory(source.image()),detachedInventory(index().endpoint(plan().rootUuid()).image()),1,"jev-test",72,lookup()).orElseThrow();
    }
    void unretiredBaselineLoadsDirectHistoricalParentOnlyWithExactCurrentImage()throws Exception{
        setup();var parent=index().endpoint(plan().rootUuid()).receipt();var currentImage=(FoodInventoryImage)field("image");
        var current=baseline(plan().rootUuid(),currentImage);assertTrue(current.isSuccessorOf(parent));
        assertFalse(index().endpoint(plan().rootUuid()).historical());assertNull(index().endpoint(plan().rootUuid()).activeTransaction());
        var raw=acceptedCurrent(parent,currentImage);assertEquals(parent.toNbt(),raw.get(FoodEndpointReceipt.TAG));
        assertEquals(current,index().endpoint(plan().rootUuid()).receipt());assertNotEquals(parent,current);
        acceptedCurrent(current,currentImage);
    }
    void baselineRejectsWrongImageAndNonDirectAncestorWithoutMutatingRawData()throws Exception{
        setup();var parent=index().endpoint(plan().rootUuid());var currentImage=(FoodInventoryImage)field("image");
        var first=baseline(plan().rootUuid(),currentImage);assertNotEquals(parent.image().digest(),currentImage.digest());
        rejectedCurrent(parent.receipt(),parent.image());rejectedCurrent(parent.receipt(),emptyInventory());rejectedCurrent(first,parent.image());
        retire(first);var second=baseline(plan().rootUuid(),currentImage);assertTrue(second.isSuccessorOf(first));
        assertFalse(second.isSuccessorOf(parent.receipt()));rejectedCurrent(parent.receipt(),currentImage);acceptedCurrent(first,currentImage);
    }
    void retiredBaselineClosesParentExceptionAndKeepsCurrentNativeConsumption()throws Exception{
        setup();var parent=index().endpoint(plan().rootUuid()).receipt();var currentImage=(FoodInventoryImage)field("image");
        var current=baseline(plan().rootUuid(),currentImage);acceptedCurrent(parent,currentImage);retire(current);
        assertTrue(index().endpoint(plan().rootUuid()).historical());rejectedCurrent(parent,currentImage);
        acceptedCurrent(current,emptyInventory());assertEquals(current,index().endpoint(plan().rootUuid()).receipt());
    }
    void boundPreparedLoadAcceptsOnlyExactBeforeReceiptAndImage()throws Exception{
        setup();var previous=index().endpoint(plan().rootUuid()).receipt();var record=nextPickup();
        append(FoodTransactionWal.Kind.PREPARE,record.transactionId(),record.encode());
        assertEquals(FoodTransactionJournalIndex.Stage.PREPARED,index().transactions().get(record.transactionId()).stage());
        acceptedCurrent(record.targetBefore(),record.targetBeforeImage());rejectedCurrent(previous,record.targetBeforeImage());
        rejectedCurrent(record.targetBefore(),record.targetAfterImage());
        var uncommitted=FoodTransactionJournalIndex.Transition.applied(record,index().sequence()+1);
        rejectedCurrent(uncommitted.target(),record.targetAfterImage());
    }
    void boundCommittedAndAppliedLoadAcceptBothExactImagesWithoutRewritingReceipt()throws Exception{
        setup();var record=nextPickup();append(FoodTransactionWal.Kind.PREPARE,record.transactionId(),record.encode());
        var transition=FoodTransactionJournalIndex.Transition.applied(record,index().sequence()+1);
        for(var kind:List.of(FoodTransactionWal.Kind.COMMIT,FoodTransactionWal.Kind.APPLIED)){
            append(kind,record.transactionId(),transition.encode());
            acceptedCurrent(record.targetBefore(),record.targetBeforeImage());acceptedCurrent(transition.target(),record.targetAfterImage());
            rejectedCurrent(record.targetBefore(),record.targetAfterImage());rejectedCurrent(transition.target(),record.targetBeforeImage());
            rejectedCurrent(transition.target(),emptyInventory());
        }
        assertEquals(FoodTransactionJournalIndex.Stage.APPLIED,index().transactions().get(record.transactionId()).stage());
    }
    void boundSealedLoadRejectsOldReceiptAndPreservesCurrentConsumption()throws Exception{
        setup();var old=index().endpoint(plan().rootUuid()).receipt();var record=nextPickup();append(FoodTransactionWal.Kind.PREPARE,record.transactionId(),record.encode());
        var transition=FoodTransactionJournalIndex.Transition.applied(record,index().sequence()+1);
        for(var kind:List.of(FoodTransactionWal.Kind.COMMIT,FoodTransactionWal.Kind.APPLIED,FoodTransactionWal.Kind.SEALED))append(kind,record.transactionId(),transition.encode());
        assertTrue(index().endpoint(plan().rootUuid()).historical());acceptedCurrent(transition.target(),record.targetAfterImage());
        acceptedCurrent(transition.target(),emptyInventory());rejectedCurrent(record.targetBefore(),record.targetBeforeImage());rejectedCurrent(old,record.targetAfterImage());
        assertEquals(old,index().routeHead(plan().rootUuid()).receipt()); // Route history stays immutable; it is not the financial current head.
    }
    void boundAbortClosesBaselineParentExceptionWithoutChangingBeforeReceipt()throws Exception{
        setup();var parent=index().endpoint(plan().rootUuid()).receipt();var record=nextPickup();
        acceptedCurrent(parent,record.targetBeforeImage());append(FoodTransactionWal.Kind.PREPARE,record.transactionId(),record.encode());
        rejectedCurrent(parent,record.targetBeforeImage());
        append(FoodTransactionWal.Kind.ABORT,record.transactionId(),FoodTransactionJournalIndex.Transition.abort(record).encode());
        assertEquals(FoodTransactionJournalIndex.Stage.ABORTED,index().transactions().get(record.transactionId()).stage());
        assertTrue(index().endpoint(plan().rootUuid()).historical());assertNull(index().endpoint(plan().rootUuid()).activeTransaction());
        assertEquals(record.targetBefore(),index().endpoint(plan().rootUuid()).receipt());
        acceptedCurrent(record.targetBefore(),record.targetBeforeImage());acceptedCurrent(record.targetBefore(),emptyInventory());
        rejectedCurrent(parent,record.targetBeforeImage());
    }
    void wrongBoundRouteSuppressesKnownHistoricalCopyAndPreservesUnrelatedPassengers()throws Exception{
        setup();var historical=index().endpoint(plan().rootUuid());var record=nextPickup();append(FoodTransactionWal.Kind.PREPARE,record.transactionId(),record.encode());
        var transition=FoodTransactionJournalIndex.Transition.applied(record,index().sequence()+1);append(FoodTransactionWal.Kind.COMMIT,record.transactionId(),transition.encode());
        var unrelated=new NbtCompound();unrelated.putString("id","minecraft:boat");unrelated.putUuid("UUID",UUID.randomUUID());
        var passenger=new NbtCompound();passenger.putString("id","minecraft:pig");passenger.putUuid("UUID",UUID.randomUUID());
        var passengers=new NbtList();passengers.add(passenger);unrelated.put("Passengers",passengers);
        var input=chunk(to(),unrelated,financialResident(to(),historical.receipt(),historical.image()));var unchanged=input.copy();
        var selected=select(to(),Optional.of(input),null,Optional.empty()).orElseThrow();assertEquals(unchanged,input);
        assertEquals(1,selected.getList("Entities",10).size());assertEquals(unrelated,selected.getList("Entities",10).getCompound(0));
        assertEquals(2,input.getList("Entities",10).size());acceptedCurrent(record.targetBefore(),record.targetBeforeImage());
        rejectRaw(to(),chunk(to(),unrelated,financialResident(to(),record.targetBefore(),record.targetAfterImage())));
    }
    void boundFinancialLoadRejectsUnknownReceiptWrongBornAndNativeMirrorMismatch()throws Exception{
        setup();var old=index().endpoint(plan().rootUuid()).receipt();var currentImage=(FoodInventoryImage)field("image");var current=baseline(plan().rootUuid(),currentImage);
        var unknown=FoodEndpointReceipt.create(current.journalId(),current.identity(),current.revision()+1,UUID.randomUUID(),UUID.randomUUID(),
                FoodEndpointReceipt.Phase.BASELINE,current.headHash(),currentImage.digest(),index().sequence()+1);
        for(var route:List.of(from(),to())){
            rejectRaw(route,chunk(route,financialResident(route,unknown,currentImage)));
            var born=financialResident(route,old,currentImage);var knownBirth=plan().birth();
            born.put(FoodEndpointBirth.TAG,FoodEndpointBirth.create(knownBirth.journalId(),knownBirth.identity(),UUID.randomUUID(),knownBirth.requiredWalSequence()).toNbt());
            rejectRaw(route,chunk(route,born));
            var mismatch=financialResident(route,old,currentImage);mismatch.put("Inventory",new NbtList());rejectRaw(route,chunk(route,mismatch));
        }
        acceptedCurrent(old,currentImage);assertEquals(current,index().endpoint(plan().rootUuid()).receipt());
    }
    void boundCurrentNativeConsumptionIsPreservedAndOtherRouteCopyNotExposed()throws Exception{
        setup();var current=resident(from());current.putString("CustomName","native-current");
        var copy=chunk(from(),current);var selected=select(from(),Optional.of(copy),null,Optional.empty()).orElseThrow();
        assertEquals(copy,selected);assertNotSame(copy,selected);
        var wrong=select(to(),Optional.of(chunk(to(),resident(to()))),null,Optional.empty()).orElseThrow();assertTrue(wrong.getList("Entities",10).isEmpty());
        assertEquals(1,copy.getList("Entities",10).size());
    }
    void preparedPrefersExactActualDestinationAndSuppressesSource()throws Exception{
        setup();prepare();var actual=dest();actual.putFloat("Health",13);var source=resident(from());source.putFloat("Health",20);
        var selected=select(to(),Optional.of(chunk(to(),actual)),from(),Optional.of(chunk(from(),source))).orElseThrow();
        assertEquals(13,selected.getList("Entities",10).getCompound(0).getFloat("Health"));
        var suppressed=select(from(),Optional.of(chunk(from(),source)),to(),Optional.of(chunk(to(),actual))).orElseThrow();assertTrue(suppressed.getList("Entities",10).isEmpty());
    }
    void preparedFallbackRequiresOriginalSourceAndPreservesNativeFields()throws Exception{
        setup();prepare();var original=resident(from());original.putFloat("Health",11);original.putString("CustomName","native-source");
        var selected=select(to(),Optional.empty(),from(),Optional.of(chunk(from(),original))).orElseThrow().getList("Entities",10).getCompound(0);
        assertEquals(11,selected.getFloat("Health"));assertEquals("native-source",selected.getString("CustomName"));
        assertEquals(plan().marker(),FoodResidentMigrationMarker.fromNbt(selected.get(FoodResidentMigrationMarker.TAG)));
        assertEquals(resident(to()).get("Pos"),selected.get("Pos"));assertFalse(original.contains(FoodResidentMigrationMarker.TAG));
        assertThrows(IllegalArgumentException.class,()->select(to(),Optional.empty(),from(),Optional.empty()));
    }
    void savedMissingDestinationCannotReviveSource()throws Exception{
        setup();prepare();invoke("destination",new Class<?>[0]);var source=chunk(from(),resident(from()));
        assertThrows(IllegalArgumentException.class,()->select(to(),Optional.empty(),from(),Optional.of(source)));
        assertThrows(IllegalArgumentException.class,()->select(from(),Optional.of(source),to(),Optional.empty()));
        assertEquals(1,source.getList("Entities",10).size());
    }
    void wrongMarkerAndSourceNativeMirrorFailWithoutMutatingInput()throws Exception{
        setup();prepare();var wrong=dest();var p=plan();wrong.put(FoodResidentMigrationMarker.TAG,new FoodResidentMigrationMarker(p.birth(),p.receipt(),p.rootUuid(),UUID.randomUUID(),p.epoch(),p.headHash()).toNbt());
        var raw=chunk(to(),wrong);var before=raw.copy();assertThrows(IllegalArgumentException.class,()->select(to(),Optional.of(raw),from(),Optional.empty()));assertEquals(before,raw);
        var source=resident(from());source.put("Inventory",new NbtList());var sourceRaw=chunk(from(),source);var saved=sourceRaw.copy();
        assertThrows(IllegalArgumentException.class,()->select(to(),Optional.empty(),from(),Optional.of(sourceRaw)));assertEquals(saved,sourceRaw);
    }
    void duplicateUuidAndManagedPassengerRemainUnmodifiedOnFailure()throws Exception{
        setup();prepare();var node=resident(from());var duplicated=chunk(from(),node,node.copy());
        assertThrows(IllegalArgumentException.class,()->select(to(),Optional.empty(),from(),Optional.of(duplicated)));assertEquals(2,duplicated.getList("Entities",10).size());
        var vehicle=new NbtCompound();vehicle.putUuid("UUID",UUID.randomUUID());vehicle.putString("id","minecraft:boat");var passengers=new NbtList();passengers.add(node);vehicle.put("Passengers",passengers);
        var raw=chunk(from(),vehicle);assertThrows(IllegalArgumentException.class,()->select(to(),Optional.empty(),from(),Optional.of(raw)));assertEquals(raw.getList("Entities",10).getCompound(0),vehicle);
    }
    private NbtCompound food(long due,int progress)throws Exception{var n=new NbtCompound();n.putInt("schema",1);n.putString("city",plan().birth().identity().cityId().toString());n.putLong("due",due);n.putLong("meals",due);n.putLong("missed",0);n.putBoolean("pending",false);n.putInt("progress",progress);return n;}
    void fallbackKeepsNewerActualFoodClockAndUnrelatedPassengers()throws Exception{
        setup();var captured=resident(to());captured.put("jev_city_food_v1",food(1,20));
        var old=plan();var newPlan=new FoodResidentMigrationPlan(old.source(),old.birth(),old.receipt(),old.image(),old.rootUuid(),old.from(),old.to(),old.epoch(),old.operationId(),old.requiredWalSequence(),FoodResidentMigrationPlan.canonicalResidentNbt(captured));
        var pf=fixture.getClass().getDeclaredField("plan");pf.setAccessible(true);pf.set(fixture,newPlan);prepare();
        var source=resident(from());source.put("jev_city_food_v1",food(1,60));
        var unrelated=new NbtCompound();unrelated.putUuid("UUID",UUID.randomUUID());var child=new NbtCompound();child.putUuid("UUID",UUID.randomUUID());var children=new NbtList();children.add(child);unrelated.put("Passengers",children);
        var output=select(to(),Optional.of(chunk(to(),unrelated)),from(),Optional.of(chunk(from(),source))).orElseThrow();
        assertEquals(unrelated,output.getList("Entities",10).getCompound(0));assertEquals(source.get("jev_city_food_v1"),output.getList("Entities",10).getCompound(1).get("jev_city_food_v1"));
    }
    void unknownMarkerFailsAndUnmanagedChunksKeepTheirNativeData()throws Exception{
        setup();var n=resident(from());n.put(FoodResidentMigrationMarker.TAG,plan().marker().toNbt());var raw=chunk(from(),n);
        assertThrows(IllegalArgumentException.class,()->select(from(),Optional.of(raw),null,Optional.empty()));
        var unrelated=chunk(to(),new NbtCompound());var selected=FoodResidentRouteLoadSelection.select(to(),Optional.of(unrelated),Map.of(),null).orElseThrow();
        assertEquals(unrelated,selected);assertNotSame(unrelated,selected);
    }
    void cachedEmptyDestinationWaitsForJournalAndStillSelectsPairedSource()throws Exception{
        setup();prepare();var authority=new CompletableFuture<FoodTransactionJournalIndex>();var reads=new AtomicInteger();
        assertFalse(FoodResidentRouteLoadBridge.mayUseEmptyCache(authority,to()));
        var original=chunk(from(),resident(from()));var pairedRoute=from();
        var selected=FoodResidentRouteLoadBridge.select(authority,to(),CompletableFuture.completedFuture(Optional.empty()),route->{
            assertEquals(pairedRoute,route);reads.incrementAndGet();return CompletableFuture.completedFuture(Optional.of(original));
        });
        assertFalse(selected.isDone());assertEquals(0,reads.get());authority.complete(index());
        var result=selected.join().orElseThrow();assertEquals(1,reads.get());assertArrayEquals(new int[]{1,0},result.getIntArray("Position"));
        assertEquals(plan().rootUuid(),result.getList("Entities",10).getCompound(0).getUuid("UUID"));
        assertFalse(original.getList("Entities",10).getCompound(0).contains(FoodResidentMigrationMarker.TAG));
        assertFalse(FoodResidentRouteLoadBridge.mayUseEmptyCache(authority,to()));
    }
    void cacheShortcutIsOnlyAllowedForResolvedUnmanagedRoutes()throws Exception{
        setup();var ready=CompletableFuture.completedFuture(index());
        assertFalse(FoodResidentRouteLoadBridge.mayUseEmptyCache(ready,from()));
        assertTrue(FoodResidentRouteLoadBridge.mayUseEmptyCache(ready,to()));
        assertTrue(FoodResidentRouteLoadBridge.mayUseEmptyCache(CompletableFuture.completedFuture(null),from()));
        var failed=new CompletableFuture<FoodTransactionJournalIndex>();failed.completeExceptionally(new IllegalStateException("fixture-authority-unavailable"));
        assertFalse(FoodResidentRouteLoadBridge.mayUseEmptyCache(failed,to()));
        prepare();var active=CompletableFuture.completedFuture(index());
        assertFalse(FoodResidentRouteLoadBridge.mayUseEmptyCache(active,to()));assertFalse(FoodResidentRouteLoadBridge.mayUseEmptyCache(active,from()));
        assertTrue(FoodResidentRouteLoadBridge.mayUseEmptyCache(active,new FoodEndpointSaveWitness.Route("minecraft:overworld","entities",22,22)));
    }
    void nativeReadsRemainPrivateAndFailedPairedReadDoesNotExposeAnyEntity()throws Exception{
        setup();var authority=new CompletableFuture<FoodTransactionJournalIndex>();var nativeChunk=chunk(from(),resident(from()));var before=nativeChunk.copy();
        var result=FoodResidentRouteLoadBridge.select(authority,from(),CompletableFuture.completedFuture(Optional.of(nativeChunk)),route->{throw new AssertionError("no-pair-required");});
        nativeChunk.getList("Entities",10).getCompound(0).putString("CustomName","mutated-after-read");authority.complete(index());assertEquals(before,result.join().orElseThrow());
        prepare();var raw=chunk(to(),dest());var unchanged=raw.copy();var paired=new CompletableFuture<Optional<NbtCompound>>();
        var pending=FoodResidentRouteLoadBridge.select(CompletableFuture.completedFuture(index()),to(),CompletableFuture.completedFuture(Optional.of(raw)),route->paired);
        assertFalse(pending.isDone());paired.completeExceptionally(new IllegalStateException("fixture-native-read-failure"));
        assertThrows(CompletionException.class,pending::join);assertEquals(unchanged,raw);
    }
    void preparedOldSourceImageCannotBeReplacedWithPlanInventory()throws Exception{
        setup();prepare();var source=resident(from());
        // The real source save can still contain the pre-meal APPLIED after image (2 carrots),
        // while the forced migration observed the current post-meal image (1 carrot).
        var staleImage=index().endpoint(plan().rootUuid()).image();assertNotEquals(staleImage.digest(),plan().image().digest());
        source.putByteArray(FoodEndpointState.INVENTORY_TAG,staleImage.bytes());var nativeItems=new NbtList();
        var slots=FoodInventoryImage.readCanonical(staleImage.bytes(),FoodInventoryImage.MAX_BYTES).getList("slots",10);
        for(int slot=0;slot<8;slot++)if(slots.getCompound(slot).contains("stack"))nativeItems.add(slots.getCompound(slot).getCompound("stack").copy());source.put("Inventory",nativeItems);
        var original=chunk(from(),source);var before=original.copy();
        var rejected=assertThrows(IllegalArgumentException.class,()->select(to(),Optional.empty(),from(),Optional.of(original)));
        assertEquals("food-route-load-endpoint-current-image",rejected.getMessage());assertEquals(before,original);
    }
    void preparedActualPremarkerDestinationKeepsItsCompleteNativeStateWithoutSaveProof()throws Exception{
        setup();var captured=resident(to());captured.put("jev_city_food_v1",food(1,20));var old=plan();
        var replacement=new FoodResidentMigrationPlan(old.source(),old.birth(),old.receipt(),old.image(),old.rootUuid(),old.from(),old.to(),old.epoch(),old.operationId(),old.requiredWalSequence(),FoodResidentMigrationPlan.canonicalResidentNbt(captured));
        var planField=fixture.getClass().getDeclaredField("plan");planField.setAccessible(true);planField.set(fixture,replacement);prepare();
        var actualDestination=resident(to());actualDestination.putFloat("Health",7);actualDestination.putString("CustomName","actual-premarker-native");
        actualDestination.put("jev_city_food_v1",food(1,80));var destination=chunk(to(),actualDestination);var originalDestination=destination.copy();
        var actualSource=resident(from());actualSource.putFloat("Health",19);var source=chunk(from(),actualSource);var originalSource=source.copy();
        var selected=select(to(),Optional.of(destination),from(),Optional.of(source)).orElseThrow().getList("Entities",10).getCompound(0);
        assertEquals(7,selected.getFloat("Health"));assertEquals("actual-premarker-native",selected.getString("CustomName"));
        assertEquals(actualDestination.get("Pos"),selected.get("Pos"));assertEquals(actualDestination.get("Inventory"),selected.get("Inventory"));
        assertArrayEquals(actualDestination.getByteArray(FoodEndpointState.INVENTORY_TAG),selected.getByteArray(FoodEndpointState.INVENTORY_TAG));
        assertEquals(actualDestination.get("jev_city_food_v1"),selected.get("jev_city_food_v1"));assertEquals(plan().marker(),FoodResidentMigrationMarker.fromNbt(selected.get(FoodResidentMigrationMarker.TAG)));
        assertEquals(originalDestination,destination);assertEquals(originalSource,source);
        var suppressed=select(from(),Optional.of(source),to(),Optional.of(destination)).orElseThrow();assertTrue(suppressed.getList("Entities",10).isEmpty());
        assertEquals(FoodTransactionJournalIndex.MigrationStage.PREPARED,index().migration(plan().rootUuid()).stage());
        assertNull(index().migration(plan().rootUuid()).saved());assertNull(index().migration(plan().rootUuid()).seal());
    }
    void premarkerDestinationRequiresExactActualSourceAndCannotExtendToSaved()throws Exception{
        setup();prepare();var destination=chunk(to(),resident(to()));var original=destination.copy();
        assertThrows(IllegalArgumentException.class,()->select(to(),Optional.of(destination),from(),Optional.empty()));
        var staleImage=index().endpoint(plan().rootUuid()).image();var staleSource=resident(from());staleSource.putByteArray(FoodEndpointState.INVENTORY_TAG,staleImage.bytes());
        var slots=FoodInventoryImage.readCanonical(staleImage.bytes(),FoodInventoryImage.MAX_BYTES).getList("slots",10);var nativeItems=new NbtList();
        for(int slot=0;slot<8;slot++)if(slots.getCompound(slot).contains("stack"))nativeItems.add(slots.getCompound(slot).getCompound("stack").copy());staleSource.put("Inventory",nativeItems);
        assertThrows(IllegalArgumentException.class,()->select(to(),Optional.of(destination),from(),Optional.of(chunk(from(),staleSource))));
        var wrongIdentity=resident(to());wrongIdentity.putUuid("UUID",UUID.randomUUID());
        assertThrows(IllegalArgumentException.class,()->select(to(),Optional.of(chunk(to(),wrongIdentity)),from(),Optional.of(chunk(from(),resident(from())))));
        assertEquals(original,destination);invoke("destination",new Class<?>[0]);
        assertThrows(IllegalArgumentException.class,()->select(to(),Optional.of(destination),from(),Optional.of(chunk(from(),resident(from())))));assertEquals(original,destination);
    }
}
