package dev.zyzy.jev.city.durability;

import java.lang.reflect.InvocationTargetException;
import java.util.*;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.RegistryWrapper;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FoodResidentMarkerRetirementTest {
    private void run(String name)throws Throwable{MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodResidentMarkerRetirementTestChecks",name);}
    @Test void retirementPreservesFinancialAndRouteHistoryAndAllowsLaterBaseline()throws Throwable{run("retirementPreservesFinancialAndRouteHistoryAndAllowsLaterBaseline");}
    @Test void consumedCurrentImageIsIndependentOfHistoricalMigrationImage()throws Throwable{run("consumedCurrentImageIsIndependentOfHistoricalMigrationImage");}
    @Test void pendingAndCompletedReplaySurviveOwnerOpenAndRemainImmutable()throws Throwable{run("pendingAndCompletedReplaySurviveOwnerOpenAndRemainImmutable");}
    @Test void prepareRejectsStaleRouteUnknownMarkerAndReusedOperation()throws Throwable{run("prepareRejectsStaleRouteUnknownMarkerAndReusedOperation");}
    @Test void pendingRetirementBlocksFinancialAndMigrationWork()throws Throwable{run("pendingRetirementBlocksFinancialAndMigrationWork");}
    @Test void sealRejectsMissingIntentBadPlanRouteOperationSequenceAndDuplicates()throws Throwable{run("sealRejectsMissingIntentBadPlanRouteOperationSequenceAndDuplicates");}
    @Test void retiredOldMarkerCannotAuthorizeAnotherMigration()throws Throwable{run("retiredOldMarkerCannotAuthorizeAnotherMigration");}
    @Test void codecsRejectExtraFieldsWrongPrimitivesTrailingBytesAndNestedTampering()throws Throwable{run("codecsRejectExtraFieldsWrongPrimitivesTrailingBytesAndNestedTampering");}
    @Test void pendingLoadPreservesOldTagAndMarkerlessNativeStateAndRejectsOtherIdentityOrImage()throws Throwable{run("pendingLoadPreservesOldTagAndMarkerlessNativeStateAndRejectsOtherIdentityOrImage");}
    @Test void retiredLoadRejectsCurrentOldTagButSuppressesWrongRouteCopyAndAllowsConsumption()throws Throwable{run("retiredLoadRejectsCurrentOldTagButSuppressesWrongRouteCopyAndAllowsConsumption");}
    @Test void ownerRetirementCaptureRequiresExactNativeImageRouteIdentityAndMarkerCut()throws Throwable{run("ownerRetirementCaptureRequiresExactNativeImageRouteIdentityAndMarkerCut");}
    @Test void finishedRetirementScopeUsesNewAuthorityForLateAndAlreadyQueuedCaptures()throws Throwable{run("finishedRetirementScopeUsesNewAuthorityForLateAndAlreadyQueuedCaptures");}
    @Test void sealedMigrationWithoutRetirementIntentCannotLoadPrematureMarkerRemoval()throws Throwable{run("sealedMigrationWithoutRetirementIntentCannotLoadPrematureMarkerRemoval");}
    @Test void retiredMigrationAllowsSavedMarkerlessCurrentReceiptAfterAnotherFinancialTransaction()throws Throwable{run("retiredMigrationAllowsSavedMarkerlessCurrentReceiptAfterAnotherFinancialTransaction");}
}

/** Actual immutable WAL replay fixture. Its proof claims are deliberately not runtime save evidence. */
class FoodResidentMarkerRetirementTestChecks {
    private static Class<?> ownerClass;
    static void initializeRegistries(){FoodResidentMigrationTestChecks.initializeRegistries();}
    private final FoodResidentMigrationTestChecks fixture=new FoodResidentMigrationTestChecks();
    private Object invoke(String name,Class<?>[] types,Object...args)throws Exception{
        var method=fixture.getClass().getDeclaredMethod(name,types);method.setAccessible(true);
        try{return method.invoke(fixture,args);}catch(InvocationTargetException e){
            if(e.getCause() instanceof RuntimeException cause)throw cause;if(e.getCause() instanceof Error cause)throw cause;throw e;
        }
    }
    @SuppressWarnings("unchecked")private <T>T field(String name)throws Exception{var f=fixture.getClass().getDeclaredField(name);f.setAccessible(true);return(T)f.get(fixture);}
    private FoodTransactionJournalIndex index()throws Exception{return field("index");}
    private RegistryWrapper.WrapperLookup lookup()throws Exception{return field("lookup");}
    private FoodResidentMigrationPlan migration()throws Exception{return field("plan");}
    private void append(FoodTransactionWal.Kind kind,UUID op,byte[] payload)throws Exception{invoke("append",new Class<?>[]{FoodTransactionWal.Kind.class,UUID.class,byte[].class},kind,op,payload);}
    private void reject(FoodTransactionWal.Kind kind,UUID op,byte[] payload)throws Exception{
        var before=index();assertThrows(IllegalArgumentException.class,()->append(kind,op,payload));assertSame(before,index());
    }
    private void setup()throws Exception{
        invoke("setup",new Class<?>[0]);invoke("prepare",new Class<?>[0]);invoke("destination",new Class<?>[0]);
        var seal=(FoodResidentMigrationSeal)invoke("seal",new Class<?>[0]);append(FoodTransactionWal.Kind.MIGRATION_SEALED,seal.operationId(),seal.encode());
    }
    private FoodResidentMarkerRetirementPlan plan(FoodInventoryImage image)throws Exception{
        var migration=migration();return new FoodResidentMarkerRetirementPlan(index().routeHead(migration.rootUuid()),migration.birth(),migration.receipt(),
                image,migration.marker(),UUID.randomUUID(),index().sequence()+1);
    }
    private FoodResidentMarkerRetirementPlan plan()throws Exception{return plan(migration().image());}
    private void prepare(FoodResidentMarkerRetirementPlan plan)throws Exception{append(FoodTransactionWal.Kind.MIGRATION_MARKER_RETIRE_PREPARED,plan.operationId(),plan.encode());}
    private FoodResidentMarkerRetirementSeal seal(FoodResidentMarkerRetirementPlan plan)throws Exception{
        var route=plan.routeHead().route();var positive=new FoodResidentMigrationSaved.SaveProof(UUID.randomUUID(),UUID.randomUUID(),route,"a".repeat(64),"a".repeat(64),2,3);
        var fence=new FoodResidentMigrationSeal.FenceProof(UUID.randomUUID(),UUID.randomUUID(),route,3,19);
        return new FoodResidentMarkerRetirementSeal(plan.headHash(),plan.operationId(),positive,fence,index().sequence()+1);
    }
    private void sealRetirement(FoodResidentMarkerRetirementPlan plan)throws Exception{var seal=seal(plan);append(FoodTransactionWal.Kind.MIGRATION_MARKER_RETIRED,plan.operationId(),seal.encode());}
    private FoodEndpointAnchorRecord nextBaseline()throws Exception{
        var m=migration();var endpoint=index().endpoint(m.rootUuid());var receipt=FoodEndpointReceipt.create(endpoint.receipt().journalId(),endpoint.receipt().identity(),
                endpoint.receipt().revision()+1,UUID.randomUUID(),UUID.randomUUID(),FoodEndpointReceipt.Phase.BASELINE,endpoint.receipt().headHash(),m.image().digest(),index().sequence()+1);
        return new FoodEndpointAnchorRecord(receipt,m.image(),m.birth());
    }
    private NbtCompound node(FoodEndpointSaveWitness.Route route,FoodInventoryImage image,boolean marked)throws Exception{
        var n=(NbtCompound)invoke("resident",new Class<?>[]{FoodEndpointSaveWitness.Route.class},route);
        n.putByteArray(FoodEndpointState.INVENTORY_TAG,image.bytes());var items=new net.minecraft.nbt.NbtList();
        var slots=FoodInventoryImage.readCanonical(image.bytes(),FoodInventoryImage.MAX_BYTES).getList("slots",10);
        for(int slot=0;slot<8;slot++)if(slots.getCompound(slot).contains("stack"))items.add(slots.getCompound(slot).getCompound("stack").copy());
        n.put("Inventory",items);n.putFloat("Health",7);n.putString("CustomName","retirement-native-state");
        if(marked)n.put(FoodResidentMigrationMarker.TAG,migration().marker().toNbt());return n;
    }
    private NbtCompound chunk(FoodEndpointSaveWitness.Route route,NbtCompound...nodes){
        var n=new NbtCompound();n.putIntArray("Position",new int[]{route.chunkX(),route.chunkZ()});var entities=new net.minecraft.nbt.NbtList();
        for(var node:nodes)entities.add(node);n.put("Entities",entities);return n;
    }
    private Optional<NbtCompound> load(FoodEndpointSaveWitness.Route route,NbtCompound raw)throws Exception{
        return FoodResidentRouteLoadSelection.select(route,Optional.of(raw),Map.of(),index());
    }
    private void rejectsLoad(FoodEndpointSaveWitness.Route route,NbtCompound raw)throws Exception{
        var original=raw.copy();assertThrows(IllegalArgumentException.class,()->load(route,raw));assertEquals(original,raw);
    }
    private Class<?> owner()throws Exception{
        if(ownerClass==null){var loader=new ClassLoader(getClass().getClassLoader()){
            @Override protected synchronized Class<?> loadClass(String name,boolean resolve)throws ClassNotFoundException{
                if(!name.equals("dev.zyzy.jev.city.CityFoodTransactionService")&&!name.startsWith("dev.zyzy.jev.city.CityFoodTransactionService$"))return super.loadClass(name,resolve);
                var found=findLoadedClass(name);if(found==null)try(var input=getParent().getResourceAsStream(name.replace('.','/')+".class")){
                    if(input==null)throw new ClassNotFoundException(name);var bytes=input.readAllBytes();found=defineClass(name,bytes,0,bytes.length);
                }catch(java.io.IOException e){throw new ClassNotFoundException(name,e);}if(resolve)resolveClass(found);return found;
            }
        };ownerClass=loader.loadClass("dev.zyzy.jev.city.CityFoodTransactionService");}return ownerClass;
    }
    private OrderedSaveAdmission.Capture capture(FoodEndpointSaveWitness.Route route,NbtCompound node,int sequence,OrderedSaveAdmission.Kind kind){
        var bytes=kind==OrderedSaveAdmission.Kind.DELETION?new byte[0]:FoodInventoryImage.canonicalBytes(chunk(route,node),FoodTransactionWal.MAX_PAYLOAD_BYTES);
        var gate=new OrderedSaveAdmission(new OrderedSaveAdmission.Owner(UUID.randomUUID(),route.dimension(),route.storageType()),8,4*1024*1024,Runnable::run);
        OrderedSaveAdmission.Capture last=null;
        // Only capture construction: the fixture writer has no disk operation or native save proof.
        for(int number=0;number<sequence;number++)last=gate.submit(new OrderedSaveAdmission.Chunk(route.chunkX(),route.chunkZ()),UUID.randomUUID(),kind,bytes,
                c->java.util.concurrent.CompletableFuture.completedFuture(OrderedSaveAdmission.Permit.forForced(c,1)),
                c->java.util.concurrent.CompletableFuture.completedFuture(null)).capture();
        return last;
    }
    private void validateCapture(OrderedSaveAdmission.Capture capture,FoodResidentMarkerRetirementPlan plan,long cut)throws Exception{
        var method=owner().getDeclaredMethod("validateRetirementCapture",OrderedSaveAdmission.Capture.class,FoodResidentMarkerRetirementPlan.class,long.class);method.setAccessible(true);
        try{method.invoke(null,capture,plan,cut);}catch(InvocationTargetException e){if(e.getCause() instanceof RuntimeException cause)throw cause;throw e;}
    }
    private Object view(FoodTransactionJournalIndex index)throws Exception{
        var type=owner().getClassLoader().loadClass(owner().getName()+"$AuthorizationView");var constructor=type.getDeclaredConstructor(FoodTransactionJournalIndex.class,Map.class,String.class);constructor.setAccessible(true);
        return constructor.newInstance(index,Map.of(migration().rootUuid(),index.routeHead(migration().rootUuid()).route()),"none");
    }
    private Object scope(FoodEndpointSaveWitness.Route route)throws Exception{
        var type=owner().getClassLoader().loadClass(owner().getName()+"$RetirementScope");var constructor=type.getDeclaredConstructor(FoodEndpointSaveWitness.Route.class);constructor.setAccessible(true);return constructor.newInstance(route);
    }
    @SuppressWarnings("unchecked")private java.util.concurrent.CompletableFuture<Object> future(Object scope,String name)throws Exception{
        var field=scope.getClass().getDeclaredField(name);field.setAccessible(true);return(java.util.concurrent.CompletableFuture<Object>)field.get(scope);
    }
    private Object authority(FoodResidentMarkerRetirementPlan plan,FoodTransactionJournalIndex index)throws Exception{
        var type=owner().getClassLoader().loadClass(owner().getName()+"$RetirementAuthority");var constructor=type.getDeclaredConstructor(view(index).getClass(),FoodResidentMarkerRetirementPlan.class);constructor.setAccessible(true);
        return constructor.newInstance(view(index),plan);
    }
    @SuppressWarnings("unchecked")private java.util.concurrent.CompletionStage<OrderedSaveAdmission.Permit> authorize(Object scope,OrderedSaveAdmission.Capture capture)throws Exception{
        var method=scope.getClass().getDeclaredMethod("authorize",OrderedSaveAdmission.Capture.class);method.setAccessible(true);
        return(java.util.concurrent.CompletionStage<OrderedSaveAdmission.Permit>)method.invoke(scope,capture);
    }
    void pendingLoadPreservesOldTagAndMarkerlessNativeStateAndRejectsOtherIdentityOrImage()throws Exception{
        setup();var plan=plan();prepare(plan);var route=plan.routeHead().route();
        for(boolean marked:List.of(false,true)){
            var raw=chunk(route,node(route,plan.currentImage(),marked));var original=raw.copy();var selected=load(route,raw).orElseThrow();
            assertEquals(original,raw);assertEquals(original,selected);assertNotSame(raw,selected);
            assertEquals(marked,selected.getList("Entities",10).getCompound(0).contains(FoodResidentMigrationMarker.TAG));
            var badImage=node(route,FoodInventoryImage.capture(new net.minecraft.inventory.SimpleInventory(8),lookup()),marked);rejectsLoad(route,chunk(route,badImage));
            var badBorn=node(route,plan.currentImage(),marked);badBorn.put(FoodEndpointBirth.TAG,
                    FoodEndpointBirth.create(plan.birth().journalId(),plan.birth().identity(),UUID.randomUUID(),plan.birth().requiredWalSequence()).toNbt());rejectsLoad(route,chunk(route,badBorn));
            var badReceipt=node(route,plan.currentImage(),marked);badReceipt.put(FoodEndpointReceipt.TAG,FoodEndpointReceipt.create(plan.receipt().journalId(),plan.receipt().identity(),
                    plan.receipt().revision()+1,UUID.randomUUID(),UUID.randomUUID(),FoodEndpointReceipt.Phase.APPLIED,plan.receipt().headHash(),plan.currentImage().digest(),index().sequence()+1).toNbt());
            rejectsLoad(route,chunk(route,badReceipt));
        }
    }
    void retiredLoadRejectsCurrentOldTagButSuppressesWrongRouteCopyAndAllowsConsumption()throws Exception{
        setup();var plan=plan();prepare(plan);sealRetirement(plan);var route=plan.routeHead().route();rejectsLoad(route,chunk(route,node(route,plan.currentImage(),true)));
        var empty=FoodInventoryImage.capture(new net.minecraft.inventory.SimpleInventory(8),lookup());
        for(var image:List.of(plan.currentImage(),empty)){var raw=chunk(route,node(route,image,false));var original=raw.copy();assertEquals(original,load(route,raw).orElseThrow());assertEquals(original,raw);}
        var wrong=migration().from();var unrelated=new NbtCompound();unrelated.putUuid("UUID",UUID.randomUUID());unrelated.putString("id","minecraft:boat");
        var child=new NbtCompound();child.putUuid("UUID",UUID.randomUUID());child.putString("id","minecraft:pig");var passengers=new net.minecraft.nbt.NbtList();passengers.add(child);unrelated.put("Passengers",passengers);
        var raw=chunk(wrong,unrelated,node(wrong,plan.currentImage(),true));var original=raw.copy();var selected=load(wrong,raw).orElseThrow();
        assertEquals(original,raw);assertEquals(1,selected.getList("Entities",10).size());assertEquals(unrelated,selected.getList("Entities",10).getCompound(0));
    }
    void ownerRetirementCaptureRequiresExactNativeImageRouteIdentityAndMarkerCut()throws Exception{
        setup();var plan=plan();var route=plan.routeHead().route();var marked=node(route,plan.currentImage(),true);var original=marked.copy();
        validateCapture(capture(route,marked,1,OrderedSaveAdmission.Kind.SNAPSHOT),plan,1);assertEquals(original,marked);
        assertThrows(RuntimeException.class,()->validateCapture(capture(route,marked,2,OrderedSaveAdmission.Kind.SNAPSHOT),plan,1));
        validateCapture(capture(route,node(route,plan.currentImage(),false),2,OrderedSaveAdmission.Kind.SNAPSHOT),plan,1);
        assertThrows(RuntimeException.class,()->validateCapture(capture(route,marked,1,OrderedSaveAdmission.Kind.DELETION),plan,1));
        var wrongRoute=migration().from();assertThrows(RuntimeException.class,()->validateCapture(capture(wrongRoute,node(wrongRoute,plan.currentImage(),false),1,OrderedSaveAdmission.Kind.SNAPSHOT),plan,1));
        var wrongImage=node(route,FoodInventoryImage.capture(new net.minecraft.inventory.SimpleInventory(8),lookup()),false);
        assertThrows(RuntimeException.class,()->validateCapture(capture(route,wrongImage,1,OrderedSaveAdmission.Kind.SNAPSHOT),plan,1));
        var nativeMismatch=marked.copy();nativeMismatch.put("Inventory",new net.minecraft.nbt.NbtList());
        assertThrows(RuntimeException.class,()->validateCapture(capture(route,nativeMismatch,1,OrderedSaveAdmission.Kind.SNAPSHOT),plan,1));
        var mirrorMismatch=marked.copy();mirrorMismatch.putByteArray(FoodEndpointState.INVENTORY_TAG,FoodInventoryImage.capture(new net.minecraft.inventory.SimpleInventory(8),lookup()).bytes());
        assertThrows(RuntimeException.class,()->validateCapture(capture(route,mirrorMismatch,1,OrderedSaveAdmission.Kind.SNAPSHOT),plan,1));
        var unknown=marked.copy();unknown.put(FoodResidentMigrationMarker.TAG,new FoodResidentMigrationMarker(plan.birth(),plan.receipt(),plan.marker().rootUuid(),UUID.randomUUID(),plan.marker().epoch(),plan.marker().planHash()).toNbt());
        assertThrows(RuntimeException.class,()->validateCapture(capture(route,unknown,1,OrderedSaveAdmission.Kind.SNAPSHOT),plan,1));
        var badBorn=marked.copy();badBorn.put(FoodEndpointBirth.TAG,FoodEndpointBirth.create(plan.birth().journalId(),plan.birth().identity(),UUID.randomUUID(),plan.birth().requiredWalSequence()).toNbt());
        assertThrows(RuntimeException.class,()->validateCapture(capture(route,badBorn,1,OrderedSaveAdmission.Kind.SNAPSHOT),plan,1));
        assertEquals(original,marked);
    }
    void finishedRetirementScopeUsesNewAuthorityForLateAndAlreadyQueuedCaptures()throws Exception{
        setup();var plan=plan();prepare(plan);var pending=index();var route=plan.routeHead().route();var old=capture(route,node(route,plan.currentImage(),true),1,OrderedSaveAdmission.Kind.SNAPSHOT);
        var scope=scope(route);future(scope,"prepared").complete(authority(plan,pending));
        var first=authorize(scope,old).toCompletableFuture().get(3,java.util.concurrent.TimeUnit.SECONDS);assertEquals(pending.sequence(),first.forcedJournalSequence());
        var waiting=scope(route);var queued=authorize(waiting,old).toCompletableFuture();assertFalse(queued.isDone());
        sealRetirement(plan);var finished=view(index());future(scope,"finished").complete(finished);future(waiting,"finished").complete(finished);
        future(waiting,"prepared").complete(authority(plan,pending));
        assertThrows(java.util.concurrent.ExecutionException.class,()->queued.get(3,java.util.concurrent.TimeUnit.SECONDS));
        var late=authorize(scope,old).toCompletableFuture();assertThrows(java.util.concurrent.ExecutionException.class,()->late.get(3,java.util.concurrent.TimeUnit.SECONDS));
        var markerless=capture(route,node(route,plan.currentImage(),false),2,OrderedSaveAdmission.Kind.SNAPSHOT);
        var accepted=authorize(scope,markerless).toCompletableFuture().get(3,java.util.concurrent.TimeUnit.SECONDS);assertEquals(index().sequence(),accepted.forcedJournalSequence());
        var count=scope.getClass().getDeclaredField("count");count.setAccessible(true);assertEquals(1,((java.util.concurrent.atomic.AtomicInteger)count.get(scope)).get());
    }
    void sealedMigrationWithoutRetirementIntentCannotLoadPrematureMarkerRemoval()throws Exception{
        setup();var route=index().routeHead(migration().rootUuid()).route();assertTrue(index().retirements().isEmpty());
        for(var image:List.of(migration().image(),FoodInventoryImage.capture(new net.minecraft.inventory.SimpleInventory(8),lookup()))){
            var raw=chunk(route,node(route,image,false));rejectsLoad(route,raw);
            var scope=scope(route);future(scope,"finished").complete(view(index()));
            var unauthorized=authorize(scope,capture(route,raw.getList("Entities",10).getCompound(0),1,OrderedSaveAdmission.Kind.SNAPSHOT)).toCompletableFuture();
            assertThrows(java.util.concurrent.ExecutionException.class,()->unauthorized.get(3,java.util.concurrent.TimeUnit.SECONDS));
        }
        var actual=chunk(route,node(route,migration().image(),true));var original=actual.copy();assertEquals(original,load(route,actual).orElseThrow());assertEquals(original,actual);
    }
    void retiredMigrationAllowsSavedMarkerlessCurrentReceiptAfterAnotherFinancialTransaction()throws Exception{
        setup();var plan=plan();prepare(plan);sealRetirement(plan);var baseline=nextBaseline();append(FoodTransactionWal.Kind.ANCHOR,baseline.receipt().operationId(),baseline.encode());
        var sourceId=(FoodEndpointReceipt.Identity)field("srcId");var source=index().endpoint(sourceId.endpointId());var sr=source.receipt();
        var sourceBaseline=FoodEndpointReceipt.create(sr.journalId(),sr.identity(),sr.revision()+1,UUID.randomUUID(),UUID.randomUUID(),
                FoodEndpointReceipt.Phase.BASELINE,sr.headHash(),source.image().digest(),index().sequence()+1);
        append(FoodTransactionWal.Kind.ANCHOR,sourceBaseline.operationId(),new FoodEndpointAnchorRecord(sourceBaseline,source.image(),index().birth(sourceId.endpointId()).birth()).encode());
        var sourceInventory=new net.minecraft.inventory.SimpleInventory(27);var sourceStacks=source.image().decodeStacks(lookup());
        for(int slot=0;slot<27;slot++)sourceInventory.setStack(slot,sourceStacks.get(slot));
        var targetInventory=new net.minecraft.inventory.SimpleInventory(8);var targetStacks=baseline.image().decodeStacks(lookup());
        for(int slot=0;slot<8;slot++)targetInventory.setStack(slot,targetStacks.get(slot));
        var pickup=FoodPickupRecord.plan(index().journalId(),UUID.randomUUID(),UUID.randomUUID(),sourceBaseline,baseline.receipt(),
                sourceInventory,targetInventory,1,"jev-test",73,lookup()).orElseThrow();append(FoodTransactionWal.Kind.PREPARE,pickup.transactionId(),pickup.encode());
        var transition=FoodTransactionJournalIndex.Transition.applied(pickup,index().sequence()+1);
        for(var kind:List.of(FoodTransactionWal.Kind.COMMIT,FoodTransactionWal.Kind.APPLIED,FoodTransactionWal.Kind.SEALED))append(kind,pickup.transactionId(),transition.encode());
        assertNotEquals(plan.receipt(),transition.target());assertEquals(plan.receipt(),index().routeHead(migration().rootUuid()).receipt());assertTrue(index().markerRetired(plan.marker()));
        var route=plan.routeHead().route();var current=node(route,pickup.targetAfterImage(),false);current.put(FoodEndpointReceipt.TAG,transition.target().toNbt());
        var raw=chunk(route,current);var original=raw.copy();assertEquals(original,load(route,raw).orElseThrow());assertEquals(original,raw);
        var scope=scope(route);future(scope,"finished").complete(view(index()));var saved=authorize(scope,capture(route,current,1,OrderedSaveAdmission.Kind.SNAPSHOT)).toCompletableFuture().get(3,java.util.concurrent.TimeUnit.SECONDS);
        assertEquals(index().sequence(),saved.forcedJournalSequence());assertEquals(original,raw);assertFalse(current.contains(FoodResidentMigrationMarker.TAG));
    }
    void retirementPreservesFinancialAndRouteHistoryAndAllowsLaterBaseline()throws Exception{
        setup();var before=index();var plan=plan();prepare(plan);assertTrue(index().markerRetirementActive(migration().rootUuid()));
        assertFalse(index().markerRetired(migration().marker()));sealRetirement(plan);
        assertTrue(index().markerRetired(migration().marker()));assertFalse(index().markerRetirementActive(migration().rootUuid()));
        assertEquals(before.endpoint(migration().rootUuid()),index().endpoint(migration().rootUuid()));assertEquals(before.routeHeads(),index().routeHeads());
        assertTrue(before.retirements().isEmpty());assertArrayEquals(plan.encode(),index().markerRetirement(migration().operationId()).plan().encode());
        var baseline=nextBaseline();append(FoodTransactionWal.Kind.ANCHOR,baseline.receipt().operationId(),baseline.encode());
        assertEquals(baseline.receipt(),index().endpoint(migration().rootUuid()).receipt());assertTrue(index().markerRetired(migration().marker()));
        assertEquals(before.routeHeads(),index().routeHeads());
    }
    void consumedCurrentImageIsIndependentOfHistoricalMigrationImage()throws Exception{
        setup();var consumed=FoodInventoryImage.capture(new net.minecraft.inventory.SimpleInventory(8),lookup());assertNotEquals(migration().image().digest(),consumed.digest());
        var plan=plan(consumed);prepare(plan);assertArrayEquals(consumed.bytes(),index().markerRetirement(migration().operationId()).plan().currentImage().bytes());
        sealRetirement(plan);assertArrayEquals(migration().image().bytes(),index().routeHead(migration().rootUuid()).image().bytes());
        assertNotEquals(consumed.digest(),index().endpoint(migration().rootUuid()).image().digest());
    }
    void pendingAndCompletedReplaySurviveOwnerOpenAndRemainImmutable()throws Exception{
        setup();var plan=plan();prepare(plan);var pending=index();append(FoodTransactionWal.Kind.OWNER_OPEN,UUID.randomUUID(),FoodTransactionJournalIndex.birthOwnerPayload());
        List<FoodTransactionWal.Frame> frames=field("frames");var replay=FoodTransactionJournalIndex.replay(new FoodTransactionWal.Loaded(index().journalId(),frames),lookup());
        assertTrue(replay.markerRetirementActive(migration().rootUuid()));assertArrayEquals(plan.encode(),replay.markerRetirement(migration().operationId()).plan().encode());
        sealRetirement(plan);var finished=FoodTransactionJournalIndex.replay(new FoodTransactionWal.Loaded(index().journalId(),frames),lookup());
        assertEquals(index().headHash(),finished.headHash());assertTrue(finished.markerRetired(migration().marker()));assertNull(pending.markerRetirement(migration().operationId()).seal());
        assertThrows(UnsupportedOperationException.class,()->finished.retirements().clear());assertEquals(1,finished.retirements().size());
        assertNotEquals(finished.markerRetirement(migration().operationId()).seal().positive().ownerSession(),finished.markerRetirement(migration().operationId()).seal().fence().session());
    }
    void prepareRejectsStaleRouteUnknownMarkerAndReusedOperation()throws Exception{
        setup();var good=plan();var h=good.routeHead();var changed=new FoodEndpointRouteHead(h.birth(),h.receipt(),h.image(),h.rootUuid(),
                new FoodEndpointSaveWitness.Route("minecraft:overworld","entities",7,0),h.epoch(),h.operationId(),h.requiredWalSequence());
        var stale=new FoodResidentMarkerRetirementPlan(changed,good.birth(),good.receipt(),good.currentImage(),good.marker(),good.operationId(),good.requiredWalSequence());
        reject(FoodTransactionWal.Kind.MIGRATION_MARKER_RETIRE_PREPARED,stale.operationId(),stale.encode());
        var unknownMarker=new FoodResidentMigrationMarker(good.birth(),good.receipt(),h.rootUuid(),h.operationId(),h.epoch(),"f".repeat(64));
        var unknown=new FoodResidentMarkerRetirementPlan(h,good.birth(),good.receipt(),good.currentImage(),unknownMarker,good.operationId(),good.requiredWalSequence());
        reject(FoodTransactionWal.Kind.MIGRATION_MARKER_RETIRE_PREPARED,unknown.operationId(),unknown.encode());
        List<FoodTransactionWal.Frame> frames=field("frames");var reused=new FoodResidentMarkerRetirementPlan(h,good.birth(),good.receipt(),good.currentImage(),good.marker(),frames.getFirst().event().transactionId(),good.requiredWalSequence());
        reject(FoodTransactionWal.Kind.MIGRATION_MARKER_RETIRE_PREPARED,reused.operationId(),reused.encode());assertTrue(index().retirements().isEmpty());
    }
    void pendingRetirementBlocksFinancialAndMigrationWork()throws Exception{
        setup();var plan=plan();prepare(plan);var baseline=nextBaseline();reject(FoodTransactionWal.Kind.ANCHOR,baseline.receipt().operationId(),baseline.encode());
        var sourceId=(FoodEndpointReceipt.Identity)field("srcId");var source=index().endpoint(sourceId.endpointId());
        var sourceInventory=new net.minecraft.inventory.SimpleInventory(27);var sourceStacks=source.image().decodeStacks(lookup());
        for(int slot=0;slot<27;slot++)sourceInventory.setStack(slot,sourceStacks.get(slot));
        var targetInventory=new net.minecraft.inventory.SimpleInventory(8);var targetStacks=plan.currentImage().decodeStacks(lookup());
        for(int slot=0;slot<8;slot++)targetInventory.setStack(slot,targetStacks.get(slot));
        var pickup=FoodPickupRecord.plan(index().journalId(),UUID.randomUUID(),UUID.randomUUID(),source.receipt(),plan.receipt(),
                sourceInventory,targetInventory,1,"jev-test",72,lookup()).orElseThrow();
        var financialFailure=assertThrows(IllegalArgumentException.class,()->append(FoodTransactionWal.Kind.PREPARE,pickup.transactionId(),pickup.encode()));
        assertEquals("food-journal-index-prepare-active-marker-retirement",financialFailure.getMessage());
        var routeFailure=assertThrows(IllegalArgumentException.class,()->append(FoodTransactionWal.Kind.ROUTE_BOUND,plan.routeHead().operationId(),plan.routeHead().encode()));
        assertEquals("food-journal-index-route-binding-active-marker-retirement",routeFailure.getMessage());
        var born=index().birth(plan.routeHead().rootUuid());var abandonFailure=assertThrows(IllegalArgumentException.class,
                ()->append(FoodTransactionWal.Kind.BIRTH_ABANDONED,UUID.randomUUID(),born.encode()));
        assertEquals("food-journal-index-birth-abandonment-active-marker-retirement",abandonFailure.getMessage());
        var nextRoute=new FoodEndpointSaveWitness.Route("minecraft:overworld","entities",2,0);
        var n=(NbtCompound)invoke("resident",new Class<?>[]{FoodEndpointSaveWitness.Route.class},nextRoute);
        var next=new FoodResidentMigrationPlan(plan.routeHead(),plan.birth(),plan.receipt(),plan.currentImage(),plan.routeHead().rootUuid(),plan.routeHead().route(),nextRoute,
                plan.routeHead().epoch()+1,UUID.randomUUID(),index().sequence()+1,FoodResidentMigrationPlan.canonicalResidentNbt(n));
        reject(FoodTransactionWal.Kind.MIGRATION_PREPARED,next.operationId(),next.encode());
        var duplicate=plan();reject(FoodTransactionWal.Kind.MIGRATION_MARKER_RETIRE_PREPARED,duplicate.operationId(),duplicate.encode());
    }
    void sealRejectsMissingIntentBadPlanRouteOperationSequenceAndDuplicates()throws Exception{
        setup();var plan=plan();var premature=seal(plan);reject(FoodTransactionWal.Kind.MIGRATION_MARKER_RETIRED,plan.operationId(),premature.encode());prepare(plan);var good=seal(plan);
        reject(FoodTransactionWal.Kind.MIGRATION_MARKER_RETIRED,plan.operationId(),new FoodResidentMarkerRetirementSeal("f".repeat(64),plan.operationId(),good.positive(),good.fence(),good.requiredWalSequence()).encode());
        var wrongRoute=new FoodEndpointSaveWitness.Route("minecraft:overworld","entities",8,0);
        var wrongPositive=new FoodResidentMigrationSaved.SaveProof(good.positive().ownerSession(),good.positive().watchId(),wrongRoute,"a".repeat(64),"a".repeat(64),2,3);
        var wrongFence=new FoodResidentMigrationSeal.FenceProof(good.fence().session(),good.fence().workerGeneration(),wrongRoute,3,19);
        reject(FoodTransactionWal.Kind.MIGRATION_MARKER_RETIRED,plan.operationId(),new FoodResidentMarkerRetirementSeal(plan.headHash(),plan.operationId(),wrongPositive,wrongFence,good.requiredWalSequence()).encode());
        reject(FoodTransactionWal.Kind.MIGRATION_MARKER_RETIRED,UUID.randomUUID(),good.encode());
        reject(FoodTransactionWal.Kind.MIGRATION_MARKER_RETIRED,plan.operationId(),new FoodResidentMarkerRetirementSeal(plan.headHash(),plan.operationId(),good.positive(),good.fence(),good.requiredWalSequence()+1).encode());
        append(FoodTransactionWal.Kind.MIGRATION_MARKER_RETIRED,plan.operationId(),good.encode());reject(FoodTransactionWal.Kind.MIGRATION_MARKER_RETIRED,plan.operationId(),good.encode());
        var again=plan();reject(FoodTransactionWal.Kind.MIGRATION_MARKER_RETIRE_PREPARED,again.operationId(),again.encode());
        assertThrows(IllegalArgumentException.class,()->new FoodResidentMarkerRetirementSeal(plan.headHash(),plan.operationId(),good.positive(),wrongFence,good.requiredWalSequence()));
    }
    void retiredOldMarkerCannotAuthorizeAnotherMigration()throws Exception{
        setup();var retirement=plan();prepare(retirement);sealRetirement(retirement);
        var route=new FoodEndpointSaveWitness.Route("minecraft:overworld","entities",2,0);var n=(NbtCompound)invoke("resident",new Class<?>[]{FoodEndpointSaveWitness.Route.class},route);
        n.put(FoodResidentMigrationMarker.TAG,migration().marker().toNbt());var h=index().routeHead(migration().rootUuid());
        var next=new FoodResidentMigrationPlan(h,migration().birth(),migration().receipt(),migration().image(),migration().rootUuid(),h.route(),route,h.epoch()+1,
                UUID.randomUUID(),index().sequence()+1,FoodResidentMigrationPlan.canonicalResidentNbt(n));reject(FoodTransactionWal.Kind.MIGRATION_PREPARED,next.operationId(),next.encode());
        n.remove(FoodResidentMigrationMarker.TAG);var markerless=new FoodResidentMigrationPlan(h,migration().birth(),migration().receipt(),migration().image(),migration().rootUuid(),h.route(),route,h.epoch()+1,
                UUID.randomUUID(),index().sequence()+1,FoodResidentMigrationPlan.canonicalResidentNbt(n));append(FoodTransactionWal.Kind.MIGRATION_PREPARED,markerless.operationId(),markerless.encode());
        assertTrue(index().migrationActive(migration().rootUuid()));assertTrue(index().markerRetired(migration().marker()));
    }
    void codecsRejectExtraFieldsWrongPrimitivesTrailingBytesAndNestedTampering()throws Exception{
        setup();var plan=plan();byte[] owned=plan.encode();assertEquals(plan.headHash(),FoodResidentMarkerRetirementPlan.decode(owned,lookup()).headHash());
        Arrays.fill(owned,(byte)0);assertEquals(plan.headHash(),FoodResidentMarkerRetirementPlan.decode(plan.encode(),lookup()).headHash());
        var raw=FoodInventoryImage.readCanonical(plan.encode(),FoodTransactionWal.MAX_PAYLOAD_BYTES);raw.putInt("requiredWalSequence",14);
        assertThrows(IllegalArgumentException.class,()->FoodResidentMarkerRetirementPlan.decode(FoodInventoryImage.canonicalBytes(raw,FoodTransactionWal.MAX_PAYLOAD_BYTES),lookup()));
        var extra=FoodInventoryImage.readCanonical(plan.encode(),FoodTransactionWal.MAX_PAYLOAD_BYTES);extra.putBoolean("unlock",true);
        assertThrows(IllegalArgumentException.class,()->FoodResidentMarkerRetirementPlan.decode(FoodInventoryImage.canonicalBytes(extra,FoodTransactionWal.MAX_PAYLOAD_BYTES),lookup()));
        assertThrows(IllegalArgumentException.class,()->FoodResidentMarkerRetirementPlan.decode(Arrays.copyOf(plan.encode(),plan.encode().length+1),lookup()));
        prepare(plan);var seal=seal(plan);assertEquals(seal,FoodResidentMarkerRetirementSeal.decode(seal.encode()));
        var bad=FoodInventoryImage.readCanonical(seal.encode(),FoodTransactionWal.MAX_PAYLOAD_BYTES);bad.getCompound("positive").putString("submittedDigest","f".repeat(64));
        assertThrows(IllegalArgumentException.class,()->FoodResidentMarkerRetirementSeal.decode(FoodInventoryImage.canonicalBytes(bad,FoodTransactionWal.MAX_PAYLOAD_BYTES)));
        assertThrows(IllegalArgumentException.class,()->FoodResidentMarkerRetirementSeal.decode(Arrays.copyOf(seal.encode(),seal.encode().length+1)));
    }
}
