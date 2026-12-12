package dev.zyzy.jev.city.durability;

import java.lang.reflect.*;
import java.util.*;
import net.minecraft.item.*;
import net.minecraft.nbt.*;
import net.minecraft.registry.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FoodScatterSourceBaselinePreflightTest {
    private void run(String name)throws Throwable{MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodScatterSourceBaselinePreflightTestChecks",name);}
    @Test void beforeForceOnlyExactHeldImageIsAccepted()throws Throwable{run("beforeForceOnlyExactHeldImageIsAccepted");}
    @Test void forceAckKeepsOldCaptureKeyAndBoundsOldHeadBySecondCut()throws Throwable{run("forceAckKeepsOldCaptureKeyAndBoundsOldHeadBySecondCut");}
    @Test void nativeMirrorComponentsAndBirthCannotBeReplaced()throws Throwable{run("nativeMirrorComponentsAndBirthCannotBeReplaced");}
    @Test void currentHeadBootAndRouteCannotBorrowOldTransition()throws Throwable{run("currentHeadBootAndRouteCannotBorrowOldTransition");}
    @Test void snapshotRequiresDirectBarrelHeadAndImmutableSingleRouteCut()throws Throwable{run("snapshotRequiresDirectBarrelHeadAndImmutableSingleRouteCut");}
    @Test void unsealedAndRemovedParentsNeverAuthorizePreflight()throws Throwable{run("unsealedAndRemovedParentsNeverAuthorizePreflight");}
    @Test void serviceRecognizesOnlyExactUnretiredRetainedSourceRegistration()throws Throwable{run("serviceRecognizesOnlyExactUnretiredRetainedSourceRegistration");}
    @Test void sourceOnlyPrefixStillRejectsIncorrectForeignBarrel()throws Throwable{run("sourceOnlyPrefixStillRejectsIncorrectForeignBarrel");}
    @Test void actualChunkScopeWaitsForInitialFenceThenUsesBaselineTraffic()throws Throwable{run("actualChunkScopeWaitsForInitialFenceThenUsesBaselineTraffic");}
}

/** Real item/native NBT codecs and immutable forced WAL replay. No native IO,
 * save completion or economic choice is inferred from these tests. */
class FoodScatterSourceBaselinePreflightTestChecks {
    private static RegistryWrapper.WrapperLookup lookup;
    private static Class<?> service,view;
    static void initializeRegistries()throws Exception{
        FoodScatterRetainedSourceAuthorityTestChecks.initializeRegistries();lookup=BuiltinRegistries.createWrapperLookup();
        var loader=new ClassLoader(FoodScatterSourceBaselinePreflightTestChecks.class.getClassLoader()){
            @Override protected synchronized Class<?> loadClass(String name,boolean resolve)throws ClassNotFoundException{
                if(!name.equals("dev.zyzy.jev.city.CityFoodTransactionService")&&!name.startsWith("dev.zyzy.jev.city.CityFoodTransactionService$"))return super.loadClass(name,resolve);
                var found=findLoadedClass(name);if(found==null)try(var in=getParent().getResourceAsStream(name.replace('.','/')+".class")){
                    if(in==null)throw new ClassNotFoundException(name);var bytes=in.readAllBytes();found=defineClass(name,bytes,0,bytes.length);
                }catch(java.io.IOException error){throw new ClassNotFoundException(name,error);}if(resolve)resolveClass(found);return found;
            }
        };
        service=loader.loadClass("dev.zyzy.jev.city.CityFoodTransactionService");view=loader.loadClass(service.getName()+"$AuthorizationView");
    }
    static final class F {
        final FoodSourceScatterTestChecks.F f=FoodScatterRetainedSourceAuthorityTestChecks.retained();
        final FoodEndpointReceipt held=f.index.endpoint(f.id.endpointId()).receipt();
        final FoodInventoryImage image=change(f.scatter().sourceImage(),4);
        final UUID operation=UUID.randomUUID();
        final FoodEndpointAnchorRecord proposed=new FoodEndpointAnchorRecord(FoodEndpointReceipt.create(f.journal,f.id,held.revision()+1,operation,operation,FoodEndpointReceipt.Phase.BASELINE,held.headHash(),image.digest(),f.next()),image,f.birth);
        FoodScatterSourceBaselinePreflight.Snapshot snapshot(long cut){return new FoodScatterSourceBaselinePreflight.Snapshot(f.op,held,proposed,f.sourceRoute,Map.of(f.sourceRoute,cut));}
        void force(){f.append(FoodTransactionWal.Kind.ANCHOR,operation,null,proposed.encode());}
        FoodScatterSaveEvidence.CaptureKey key(long seq,long watermark){return new FoodScatterSaveEvidence.CaptureKey(f.admission,f.sourceWorker,f.sourceRoute,seq,OrderedSaveAdmission.Kind.SNAPSHOT,500,FoodSourceScatterTestChecks.HASH,FoodSourceScatterTestChecks.HASH,watermark);}
        FoodEndpointSnapshot.Projection project(FoodEndpointReceipt receipt,FoodInventoryImage actual,FoodEndpointBirth birth){return projectRaw(raw(f.id,receipt,actual,birth));}
        FoodEndpointSnapshot.Projection projectRaw(byte[] raw){return FoodEndpointSnapshot.capture(f.id.dimension(),"chunk",0,0,raw,false);}
    }
    static FoodInventoryImage change(FoodInventoryImage image,int carrots){var items=image.decodeStacks(lookup);items.set(0,new ItemStack(Items.CARROT,carrots));return FoodInventoryImage.fromStacks(items,lookup);}
    static NbtCompound block(FoodEndpointReceipt.Identity id,FoodEndpointReceipt receipt,FoodInventoryImage image,FoodEndpointBirth birth){
        var n=new NbtCompound();n.putString("id","minecraft:barrel");n.putInt("x",id.x());n.putInt("y",id.y());n.putInt("z",id.z());n.put(FoodEndpointReceipt.TAG,receipt.toNbt());n.put(FoodEndpointBirth.TAG,birth.toNbt());n.putByteArray(FoodEndpointState.INVENTORY_TAG,image.bytes());
        var slots=FoodInventoryImage.readCanonical(image.bytes(),FoodInventoryImage.MAX_BYTES).getList("slots",10);var items=new NbtList();
        for(int i=0;i<27;i++)if(slots.getCompound(i).contains("stack",10)){var item=slots.getCompound(i).getCompound("stack").copy();item.putByte("Slot",(byte)i);items.add(item);}n.put("Items",items);return n;
    }
    static byte[] raw(FoodEndpointReceipt.Identity id,FoodEndpointReceipt receipt,FoodInventoryImage image,FoodEndpointBirth birth){var chunk=new NbtCompound();chunk.putInt("xPos",0);chunk.putInt("zPos",0);var blocks=new NbtList();blocks.add(block(id,receipt,image,birth));chunk.put("block_entities",blocks);return encode(chunk);}
    static byte[] encode(NbtCompound root){try{return FoodSaveAdmissionBridge.encodeNative(root);}catch(java.io.IOException error){throw new AssertionError(error);}}
    static Object call(String name,Class<?>[] signature,Object...arguments)throws Exception{
        var method=service.getDeclaredMethod(name,signature);method.setAccessible(true);try{return method.invoke(null,arguments);}catch(InvocationTargetException error){if(error.getCause() instanceof RuntimeException e)throw e;if(error.getCause() instanceof Error e)throw e;throw error;}
    }
    @SuppressWarnings("unchecked") static Optional<FoodSourceBaselineRecoveryPolicy.Registration> registration(F f)throws Exception{return (Optional<FoodSourceBaselineRecoveryPolicy.Registration>)call("sourceBaselineRegistration",new Class<?>[]{FoodTransactionJournalIndex.class,UUID.class},f.f.index,f.f.id.endpointId());}
    void beforeForceOnlyExactHeldImageIsAccepted(){var x=new F();var key=x.key(4,x.f.index.sequence());var snapshot=x.snapshot(4);
        assertEquals(FoodScatterSourceBaselinePreflight.Match.HELD_BEFORE,snapshot.validate(x.f.index,x.project(x.held,x.image,x.f.birth),key));
        assertThrows(IllegalStateException.class,()->snapshot.validate(x.f.index,x.project(x.proposed.receipt(),x.image,x.f.birth),key));
        assertThrows(IllegalStateException.class,()->snapshot.validate(x.f.index,x.project(x.held,change(x.image,3),x.f.birth),key));
    }
    void forceAckKeepsOldCaptureKeyAndBoundsOldHeadBySecondCut(){var x=new F();var oldKey=x.key(5,x.f.index.sequence());var original=oldKey.toNbt();x.force();var old=x.project(x.held,x.image,x.f.birth);
        assertEquals(FoodScatterSourceBaselinePreflight.Match.WAIT,x.snapshot(4).validate(x.f.index,old,oldKey));
        assertEquals(FoodScatterSourceBaselinePreflight.Match.HELD_BEFORE,x.snapshot(5).validate(x.f.index,old,oldKey));
        assertEquals(original,oldKey.toNbt());assertTrue(oldKey.forcedJournalSequence()<x.proposed.receipt().requiredWalSequence());
        assertEquals(FoodScatterSourceBaselinePreflight.Match.BASELINE,x.snapshot(5).validate(x.f.index,x.project(x.proposed.receipt(),x.image,x.f.birth),x.key(6,x.f.index.sequence())));
        assertArrayEquals(x.f.scatter().reconcile().encode(),FoodTransactionJournalIndex.replay(new FoodTransactionWal.Loaded(x.f.journal,x.f.frames),lookup).scatter(x.f.op).reconcile().encode());
    }
    void nativeMirrorComponentsAndBirthCannotBeReplaced(){var x=new F();var snapshot=x.snapshot(8);var key=x.key(5,x.f.index.sequence());
        var wrongBirth=FoodEndpointBirth.create(x.f.journal,x.f.id,UUID.randomUUID(),x.f.birth.requiredWalSequence());
        assertThrows(IllegalStateException.class,()->snapshot.validate(x.f.index,x.project(x.held,x.image,wrongBirth),key));
        var slots=x.image.decodeStacks(lookup);slots.set(4,new ItemStack(Items.IRON_INGOT,slots.get(4).getCount()));var wrong=FoodInventoryImage.fromStacks(slots,lookup);
        assertNotEquals(x.image.digest(),wrong.digest());assertThrows(IllegalStateException.class,()->snapshot.validate(x.f.index,x.project(x.held,wrong,x.f.birth),key));
        try{var n=FoodSaveAdmissionBridge.decode(raw(x.f.id,x.held,x.image,x.f.birth));n.getList("block_entities",10).getCompound(0).getList("Items",10).getCompound(0).putInt("count",3);
            assertThrows(IllegalArgumentException.class,()->x.projectRaw(encode(n)));}catch(java.io.IOException error){throw new AssertionError(error);}
    }
    void currentHeadBootAndRouteCannotBorrowOldTransition(){var x=new F();var snapshot=x.snapshot(8);var key=x.key(5,x.f.index.sequence());x.force();x.f.open();
        assertThrows(IllegalStateException.class,()->snapshot.validate(x.f.index,x.project(x.held,x.image,x.f.birth),key));
        var other=x.f.key(x.f.childRoute,x.f.index.sequence());assertThrows(IllegalStateException.class,()->snapshot.validate(x.f.index,x.project(x.proposed.receipt(),x.image,x.f.birth),other));
        x.f.append(FoodTransactionWal.Kind.ANCHOR_RETIRED,UUID.randomUUID(),null,x.proposed.encode());
        var next=FoodEndpointReceipt.create(x.f.journal,x.f.id,x.proposed.receipt().revision()+1,UUID.randomUUID(),UUID.randomUUID(),FoodEndpointReceipt.Phase.BASELINE,x.proposed.receipt().headHash(),x.image.digest(),x.f.next());
        x.f.append(FoodTransactionWal.Kind.ANCHOR,next.operationId(),null,new FoodEndpointAnchorRecord(next,x.image,x.f.birth).encode());
        assertThrows(IllegalStateException.class,()->snapshot.validate(x.f.index,x.project(x.proposed.receipt(),x.image,x.f.birth),x.key(9,x.f.index.sequence())));
    }
    void snapshotRequiresDirectBarrelHeadAndImmutableSingleRouteCut(){var x=new F();var cuts=new HashMap<FoodEndpointSaveWitness.Route,Long>();cuts.put(x.f.sourceRoute,8L);var snapshot=new FoodScatterSourceBaselinePreflight.Snapshot(x.f.op,x.held,x.proposed,x.f.sourceRoute,cuts);cuts.put(x.f.sourceRoute,0L);assertEquals(8L,snapshot.installCuts().get(x.f.sourceRoute));assertThrows(UnsupportedOperationException.class,()->snapshot.installCuts().clear());
        assertThrows(IllegalStateException.class,()->new FoodScatterSourceBaselinePreflight.Snapshot(x.f.op,x.held,x.proposed,x.f.sourceRoute,Map.of(x.f.childRoute,8L)));
        assertThrows(IllegalStateException.class,()->new FoodScatterSourceBaselinePreflight.Snapshot(x.f.op,x.held,x.proposed,x.f.sourceRoute,Map.of(x.f.sourceRoute,-1L)));
        var wrong=FoodEndpointReceipt.create(x.f.journal,x.f.id,x.held.revision()+1,UUID.randomUUID(),UUID.randomUUID(),FoodEndpointReceipt.Phase.BASELINE,"f".repeat(64),x.image.digest(),x.f.next());
        assertThrows(IllegalStateException.class,()->new FoodScatterSourceBaselinePreflight.Snapshot(x.f.op,x.held,new FoodEndpointAnchorRecord(wrong,x.image,x.f.birth),x.f.sourceRoute,Map.of(x.f.sourceRoute,8L)));
    }
    void unsealedAndRemovedParentsNeverAuthorizePreflight(){var x=new F();var other=new FoodSourceScatterTestChecks.F();other.prepared();other.put(FoodTransactionWal.Kind.SCATTER_RECONCILE,other.reconcile(Set.of(2)));
        assertThrows(RuntimeException.class,()->x.snapshot(8).validate(other.index,x.project(x.held,x.image,x.f.birth),x.key(5,other.index.sequence())));
        var removed=new FoodSourceScatterTestChecks.F();removed.prepared();removed.normalSeal();
        assertThrows(IllegalArgumentException.class,()->FoodScatterRetainedSourceAuthority.resolve(removed.index,removed.op));
    }
    void serviceRecognizesOnlyExactUnretiredRetainedSourceRegistration()throws Exception{var x=new F();assertTrue(registration(x).isEmpty());x.force();var r=registration(x).orElseThrow();assertEquals(x.held,r.parent());assertEquals(x.proposed.receipt(),r.plan().receipt());assertArrayEquals(x.image.bytes(),r.plan().image().bytes());
        assertEquals(x.f.scatter().seal().requiredWalSequence(),r.sealedSequence());
        assertTrue(FoodSourceBaselineRecoveryPolicy.pending(x.f.index,x.f.id.endpointId()).isEmpty());
        x.f.append(FoodTransactionWal.Kind.ANCHOR_RETIRED,UUID.randomUUID(),null,x.proposed.encode());assertTrue(registration(x).isEmpty());
    }
    void sourceOnlyPrefixStillRejectsIncorrectForeignBarrel()throws Exception{var x=new F();x.force();var r=registration(x).orElseThrow();
        var identity=new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.BARREL,x.f.city,x.f.id.dimension(),UUID.randomUUID(),UUID.randomUUID(),10,1,8);var empty=FoodInventoryImage.fromStacks(Collections.nCopies(27,ItemStack.EMPTY),lookup);
        var birth=FoodEndpointBirth.create(x.f.journal,identity,UUID.randomUUID(),x.f.next());x.f.append(FoodTransactionWal.Kind.BIRTH,birth.operationId(),null,new FoodEndpointBirthRecord(birth,empty).encode());
        var receipt=FoodEndpointReceipt.create(x.f.journal,identity,0,UUID.randomUUID(),null,FoodEndpointReceipt.Phase.ANCHOR,FoodEndpointReceipt.ZERO_HASH,empty.digest(),x.f.next());x.f.append(FoodTransactionWal.Kind.ANCHOR,receipt.operationId(),null,new FoodEndpointAnchorRecord(receipt,empty,birth).encode());
        var constructor=view.getDeclaredConstructor(FoodTransactionJournalIndex.class,Map.class,String.class);constructor.setAccessible(true);var authority=constructor.newInstance(x.f.index,Map.of(x.f.id.endpointId(),x.f.sourceRoute,identity.endpointId(),x.f.sourceRoute),"none");
        var root=FoodSaveAdmissionBridge.decode(raw(x.f.id,x.held,x.image,x.f.birth));root.getList("block_entities",10).add(block(identity,receipt,empty,birth));
        var owner=new OrderedSaveAdmission.Owner(x.f.admission,x.f.id.dimension(),"chunk");
        // The exact source prefix is validated by the actual service financial
        // guard, rather than a test-local reimplementation of peer checks.
        var valid=capture(owner,encode(root),x.f.index.sequence());
        call("authorizeFrozenCapture",new Class<?>[]{OrderedSaveAdmission.Capture.class,view,FoodSourceBaselineRecoveryPolicy.Registration.class,FoodScatterGroupProjection.Scope.class,Set.class},valid,authority,r,FoodScatterGroupProjection.Scope.EMPTY,Set.of());
        root.getList("block_entities",10).getCompound(1).remove(FoodEndpointBirth.TAG);
        var invalid=capture(owner,encode(root),x.f.index.sequence());
        assertThrows(RuntimeException.class,()->call("authorizeFrozenCapture",new Class<?>[]{OrderedSaveAdmission.Capture.class,view,FoodSourceBaselineRecoveryPolicy.Registration.class,FoodScatterGroupProjection.Scope.class,Set.class},invalid,authority,r,FoodScatterGroupProjection.Scope.EMPTY,Set.of()));
    }
    void actualChunkScopeWaitsForInitialFenceThenUsesBaselineTraffic(){var x=new F();x.force();var original=capture(new OrderedSaveAdmission.Owner(x.f.sourceWorker,x.f.id.dimension(),"chunk"),raw(x.f.id,x.held,x.image,x.f.birth),x.f.index.sequence());
        var scope=new FoodScatterAdmissionScope(UUID.randomUUID(),x.f.admission,Set.of(x.f.sourceRoute),new FoodSourceRegistrationOwnerLifetime(),Runnable::run,(r,n)->{},System::nanoTime);
        scope.recordInitialCuts(Map.of(x.f.sourceRoute,0L));var fence=new java.util.concurrent.CompletableFuture<Void>();scope.attachInitialFence(fence);
        scope.publishPolicy(new FoodScatterAdmissionScope.Policy(0,false,(capture,key,boundary)->{
            assertEquals(FoodScatterSourceBaselinePreflight.Match.HELD_BEFORE,x.snapshot(1).validate(x.f.index,x.projectRaw(capture.payload()),key));
            try{return (FoodScatterAdmissionScope.Decision)call("sourceBaselineTrafficDecision",new Class<?>[]{FoodScatterSaveEvidence.CaptureKey.class,FoodScatterAdmissionScope.Boundary.class,long.class},key,boundary,x.f.index.sequence());}catch(Exception error){throw new AssertionError(error);}
        }));
        var result=scope.authorize(original,x.f.index.sequence()).toCompletableFuture();assertFalse(result.isDone());fence.complete(null);var permit=result.join();
        assertEquals(original.sequence(),permit.sequence());assertEquals(original.digest(),permit.digest());assertEquals(x.f.index.sequence(),permit.forcedJournalSequence());assertNull(scope.failureCause());
        assertEquals(OrderedSaveAdmission.Kind.SNAPSHOT,permit.kind());assertEquals(0,scope.pendingCaptures().size());
    }
    static OrderedSaveAdmission.Capture capture(OrderedSaveAdmission.Owner owner,byte[] raw,long watermark){var gate=new OrderedSaveAdmission(owner,2,8L*1024*1024,Runnable::run);return gate.submit(new OrderedSaveAdmission.Chunk(0,0),UUID.randomUUID(),OrderedSaveAdmission.Kind.SNAPSHOT,raw,c->new java.util.concurrent.CompletableFuture<>(),c->java.util.concurrent.CompletableFuture.completedFuture(null)).capture();}
}
