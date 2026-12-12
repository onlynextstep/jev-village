package dev.zyzy.jev.city.durability;

import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.item.*;
import net.minecraft.nbt.*;
import net.minecraft.registry.BuiltinRegistries;
import net.minecraft.registry.RegistryWrapper;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FoodScatterPriorOwnerAdmissionTest {
    private void run(String name)throws Throwable { MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodScatterPriorOwnerAdmissionChecks",name); }
    @Test void forcedPriorOwnerCanDrainBeforeAndAfterWithoutParentBootProof()throws Throwable {run("forcedPriorOwnerCanDrainBeforeAndAfterWithoutParentBootProof");}
    @Test void originalFinalComponentsAndRetainedPresenceRemainRequired()throws Throwable {run("originalFinalComponentsAndRetainedPresenceRemainRequired");}
    @Test void cancelledUuidIsRejectedEvenInsideAnUnrelatedPassengerTree()throws Throwable {run("cancelledUuidIsRejectedEvenInsideAnUnrelatedPassengerTree");}
    @Test void ordinaryTargetAndForeignEndpointStayStrictAndUnownedBootStillWaits()throws Throwable {run("ordinaryTargetAndForeignEndpointStayStrictAndUnownedBootStillWaits");}
}

/** Calls production publishPolicy and the real admission scope. No server is
 * constructed: only immutable forced-index fields used by that method are
 * initialized. A permit here is not a native write/fence or a boot proof. */
class FoodScatterPriorOwnerAdmissionChecks {
    private static RegistryWrapper.WrapperLookup lookup;
    private static Class<?> serviceClass,scatterClass,runClass,viewClass;
    static void initializeRegistries()throws Exception {
        FoodSourceScatterTestChecks.initializeRegistries();lookup=BuiltinRegistries.createWrapperLookup();
        var loader=new ClassLoader(FoodScatterPriorOwnerAdmissionChecks.class.getClassLoader()) {
            @Override protected synchronized Class<?> loadClass(String name,boolean resolve)throws ClassNotFoundException {
                boolean local=name.equals("dev.zyzy.jev.city.CityFoodTransactionService")||name.startsWith("dev.zyzy.jev.city.CityFoodTransactionService$")
                        ||name.equals("dev.zyzy.jev.city.CityFoodSourceScatter")||name.startsWith("dev.zyzy.jev.city.CityFoodSourceScatter$");
                if(!local)return super.loadClass(name,resolve);
                var found=findLoadedClass(name);
                if(found==null)try(var in=getParent().getResourceAsStream(name.replace('.','/')+".class")) {
                    if(in==null)throw new ClassNotFoundException(name);byte[] bytes=in.readAllBytes();found=defineClass(name,bytes,0,bytes.length);
                }catch(java.io.IOException error){throw new ClassNotFoundException(name,error);}
                if(resolve)resolveClass(found);return found;
            }
        };
        serviceClass=loader.loadClass("dev.zyzy.jev.city.CityFoodTransactionService");scatterClass=loader.loadClass("dev.zyzy.jev.city.CityFoodSourceScatter");
        runClass=loader.loadClass(scatterClass.getName()+"$Run");viewClass=loader.loadClass(serviceClass.getName()+"$AuthorizationView");
    }
    private static Object call(Class<?> type,Object instance,String method,Class<?>[] signature,Object...args)throws Exception {
        var m=type.getDeclaredMethod(method,signature);m.setAccessible(true);
        try{return m.invoke(instance,args);}catch(InvocationTargetException error){if(error.getCause() instanceof RuntimeException e)throw e;if(error.getCause() instanceof Error e)throw e;throw error;}
    }
    private static Object get(Object object,String name)throws Exception {var f=object.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(object);}
    private static void set(Object object,String name,Object value)throws Exception {var f=object.getClass().getDeclaredField(name);f.setAccessible(true);f.set(object,value);}
    private static Object allocate(Class<?> type)throws Exception {
        // The real service constructor opens WAL/native IO and needs a running
        // MinecraftServer. Bypass only construction, never index validation.
        var unsafe=Class.forName("sun.misc.Unsafe");var field=unsafe.getDeclaredField("theUnsafe");field.setAccessible(true);
        return unsafe.getMethod("allocateInstance",Class.class).invoke(field.get(null),type);
    }
    private static FoodInventoryImage image(int size,int carrots){var stacks=new ArrayList<ItemStack>(Collections.nCopies(size,ItemStack.EMPTY));stacks.set(0,carrots==0?ItemStack.EMPTY:new ItemStack(Items.CARROT,carrots));return FoodInventoryImage.fromStacks(stacks,lookup);}
    private static final class F {
        final FoodSourceScatterTestChecks.F f=new FoodSourceScatterTestChecks.F();
        final FoodEndpointBirth targetBirth;
        final FoodPickupRecord record;
        final FoodTransactionJournalIndex.Transition commit;
        final Object service,owner,run;
        final FoodScatterAdmissionScope scope;
        final byte[] originalSeal,originalR;
        final CompletableFuture<Void> fence=new CompletableFuture<>();
        final Map<UUID,FoodEndpointSaveWitness.Route> routes=new LinkedHashMap<>();
        F()throws Exception {
            f.prepared();f.put(FoodTransactionWal.Kind.SCATTER_RECONCILE,f.reconcile(Set.of(2,271)));f.saved(Set.of(2));f.cancelLoot();
            f.put(FoodTransactionWal.Kind.SCATTER_CAPTURE,f.sourceCapture());f.put(FoodTransactionWal.Kind.SCATTER_SEALED,f.seal());
            originalSeal=f.scatter().seal().encode();originalR=f.scatter().reconcile().encode();
            var source=f.index.endpoint(f.id.endpointId());var fresh=UUID.randomUUID();
            var baseline=FoodEndpointReceipt.create(f.journal,f.id,source.receipt().revision()+1,fresh,fresh,FoodEndpointReceipt.Phase.BASELINE,source.receipt().headHash(),source.image().digest(),f.next());
            f.append(FoodTransactionWal.Kind.ANCHOR,fresh,null,new FoodEndpointAnchorRecord(baseline,source.image(),f.birth).encode());
            var id=new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.RESIDENT,f.city,f.id.dimension(),UUID.randomUUID(),UUID.randomUUID(),0,1,1);
            targetBirth=FoodEndpointBirth.create(f.journal,id,UUID.randomUUID(),f.next());var born=new FoodEndpointBirthRecord(targetBirth,image(8,0));
            f.append(FoodTransactionWal.Kind.BIRTH,targetBirth.operationId(),null,born.encode());f.append(FoodTransactionWal.Kind.BIRTH_RETIRED,UUID.randomUUID(),null,born.encode());
            var target=FoodEndpointReceipt.create(f.journal,id,0,UUID.randomUUID(),null,FoodEndpointReceipt.Phase.ANCHOR,FoodEndpointReceipt.ZERO_HASH,image(8,0).digest(),f.next());
            var anchor=new FoodEndpointAnchorRecord(target,image(8,0),targetBirth);f.append(FoodTransactionWal.Kind.ANCHOR,target.operationId(),null,anchor.encode());
            f.append(FoodTransactionWal.Kind.ANCHOR_RETIRED,UUID.randomUUID(),null,anchor.encode());
            // Retirement makes ANCHOR historical: new work must force a fresh,
            // exact BASELINE, just as the production preflight does.
            var targetBaselineOp=UUID.randomUUID();
            target=FoodEndpointReceipt.create(f.journal,id,target.revision()+1,targetBaselineOp,targetBaselineOp,FoodEndpointReceipt.Phase.BASELINE,target.headHash(),image(8,0).digest(),f.next());
            f.append(FoodTransactionWal.Kind.ANCHOR,targetBaselineOp,null,new FoodEndpointAnchorRecord(target,image(8,0),targetBirth).encode());
            assertFalse(f.index.endpoint(id.endpointId()).historical());
            assertFalse(f.index.endpoint(f.id.endpointId()).historical());
            var sourceAfter=source.image().decodeStacks(lookup);sourceAfter.set(0,new ItemStack(Items.CARROT,3));
            record=FoodPickupRecord.create(f.journal,UUID.randomUUID(),UUID.randomUUID(),baseline,target,source.image(),FoodInventoryImage.fromStacks(sourceAfter,lookup),image(8,0),image(8,2),0,0,2,"jev-test",0,lookup);
            f.append(FoodTransactionWal.Kind.PREPARE,record.transactionId(),null,record.encode());commit=FoodTransactionJournalIndex.Transition.applied(record,f.next());
            f.append(FoodTransactionWal.Kind.COMMIT,record.transactionId(),null,commit.encode());f.open();
            assertTrue(FoodScatterRetainedSourceAuthority.priorOwnerPending(f.index,f.op));
            routes.put(f.id.endpointId(),f.sourceRoute);routes.put(id.endpointId(),f.childRoute);
            service=allocate(serviceClass);set(service,"sourceRegistrations",new LinkedHashMap<>());set(service,"failure","none");
            var ctor=scatterClass.getDeclaredConstructor(serviceClass);ctor.setAccessible(true);owner=ctor.newInstance(service);
            var rc=runClass.getDeclaredConstructor(UUID.class,FoodEndpointSaveWitness.Route.class,List.class);rc.setAccessible(true);
            run=rc.newInstance(f.op,f.sourceRoute,List.of(f.sourceRoute,f.childRoute));
            set(run,"plan",f.plan);set(run,"reconcile",f.scatter().reconcile());set(run,"birth",f.birth);set(run,"original",f.before);set(run,"baseline",f.before);set(run,"before",f.source);
            set(run,"finished",true);set(run,"recovery",true);set(run,"bootVerification",true);set(run,"stage","BOOT_WAIT_INITIAL");
            @SuppressWarnings("unchecked") var members=(Map<UUID,FoodScatterGroupProjection.Member>)get(run,"members");
            for(var child:f.plan.children())members.put(child.childUuid(),new FoodScatterGroupProjection.Member(child.provisionalOrigin(),child.finalOrigin(),child.finalReceipt(),child.image()));
            @SuppressWarnings("unchecked") var runs=(Map<UUID,Object>)get(owner,"runs");runs.put(f.op,run);set(owner,"published",List.of(run));set(owner,"active",run);
            scope=new FoodScatterAdmissionScope(f.op,UUID.randomUUID(),Set.of(f.sourceRoute,f.childRoute),new FoodSourceRegistrationOwnerLifetime(),Runnable::run,(task,delay)->{},System::nanoTime);
            scope.recordInitialCuts(Map.of(f.sourceRoute,0L,f.childRoute,0L));scope.attachInitialFence(fence);set(run,"scope",scope);publish();
        }
        void publish()throws Exception {
            set(service,"index",f.index);set(service,"routes",Map.copyOf(routes));
            var ctor=viewClass.getDeclaredConstructor(FoodTransactionJournalIndex.class,Map.class,String.class);ctor.setAccessible(true);set(service,"publishedAuthority",ctor.newInstance(f.index,Map.copyOf(routes),"none"));
            call(scatterClass,owner,"publishPolicy",new Class<?>[]{runClass,boolean.class},run,false);
        }
        CompletionStage<OrderedSaveAdmission.Permit> authorize(byte[] raw) {
            var queue=new OrderedSaveAdmission(new OrderedSaveAdmission.Owner(UUID.randomUUID(),f.childRoute.dimension(),"entities"),2,8*1024*1024,Runnable::run);
            var c=queue.submit(new OrderedSaveAdmission.Chunk(0,0),UUID.randomUUID(),OrderedSaveAdmission.Kind.SNAPSHOT,raw,
                    ignored->new CompletableFuture<>(),ignored->CompletableFuture.completedFuture(null)).capture();
            return scope.authorize(c,f.index.sequence());
        }
        NbtCompound raw(boolean after)throws Exception {
            var root=new NbtCompound();root.putIntArray("Position",new int[]{0,0});var nodes=new NbtList();nodes.add(item(f.plan.child(2)));nodes.add(resident(after?commit.target():record.targetBefore(),after?record.targetAfterImage():record.targetBeforeImage(),targetBirth));root.put("Entities",nodes);return root;
        }
        void unchanged()throws Exception {
            assertFalse((Boolean)get(run,"bootVerified"));assertFalse((Boolean)get(run,"childrenCovered"));assertNull(get(run,"currentSourceProof"));assertNull(get(run,"reservation"));assertNull(get(run,"reads"));
            assertArrayEquals(originalSeal,f.scatter().seal().encode());assertArrayEquals(originalR,f.scatter().reconcile().encode());
            assertFalse(f.index.scatterChildrenCovered(f.scatter(),f.index.ownerOpenSequence()));assertTrue(((Map<?,?>)get(run,"intents")).isEmpty());
        }
    }
    private static void position(NbtCompound node,double x,double y,double z){var p=new NbtList();p.add(NbtDouble.of(x));p.add(NbtDouble.of(y));p.add(NbtDouble.of(z));node.put("Pos",p);}
    private static NbtCompound item(FoodSourceScatterPlan.Child child){
        var n=new NbtCompound();n.putString("id","minecraft:item");n.putUuid("UUID",child.childUuid());position(n,child.x(),child.y(),child.z());n.putShort("Health",(short)5);n.putShort("PickupDelay",(short)0);
        n.put(FoodScatterItemOrigin.TAG,child.finalOrigin().toNbt());n.put(FoodEndpointReceipt.TAG,child.finalReceipt().toNbt());n.putByteArray(FoodEndpointState.INVENTORY_TAG,child.image().bytes());
        n.put("Item",FoodInventoryImage.readCanonical(child.image().bytes(),FoodInventoryImage.MAX_BYTES).getList("slots",10).getCompound(0).getCompound("stack").copy());return n;
    }
    private static NbtCompound resident(FoodEndpointReceipt receipt,FoodInventoryImage image,FoodEndpointBirth birth){
        var n=new NbtCompound();n.putString("id","minecraft:villager");n.putUuid("UUID",receipt.identity().endpointId());position(n,1.5,1,1.5);n.putFloat("Health",20);n.putShort("DeathTime",(short)0);
        n.put(FoodEndpointReceipt.TAG,receipt.toNbt());n.put(FoodEndpointBirth.TAG,birth.toNbt());n.putByteArray(FoodEndpointState.INVENTORY_TAG,image.bytes());
        var inv=new NbtList();for(var slot:FoodInventoryImage.readCanonical(image.bytes(),FoodInventoryImage.MAX_BYTES).getList("slots",10)){var s=(NbtCompound)slot;if(s.contains("stack",10))inv.add(s.getCompound("stack").copy());}n.put("Inventory",inv);return n;
    }
    private static byte[] bytes(NbtCompound raw)throws Exception{return FoodSaveAdmissionBridge.encodeNative(raw);}
    private static void rejected(CompletionStage<?> stage){assertThrows(CompletionException.class,()->stage.toCompletableFuture().join());}
    void forcedPriorOwnerCanDrainBeforeAndAfterWithoutParentBootProof()throws Exception {
        var f=new F();long sequence=f.f.index.sequence();int frames=f.f.frames.size();var before=f.authorize(bytes(f.raw(false)));
        rejected(before); // Post-initial-cut FINAL must not bypass its initial fence.
        var ready=new F();ready.fence.complete(null);for(boolean after:List.of(false,true)){
            var raw=bytes(ready.raw(after));var permit=ready.authorize(raw).toCompletableFuture().join();assertEquals(ready.f.index.sequence(),permit.forcedJournalSequence());
            var original=ready.scope.observedCaptures().getLast();assertArrayEquals(raw,original.capture().payload());assertEquals(ready.f.index.sequence(),original.key().forcedJournalSequence());
        }
        assertEquals(sequence,f.f.index.sequence());assertEquals(frames,f.f.frames.size());f.unchanged();ready.unchanged();assertTrue(ready.scope.pendingCaptures().isEmpty());
    }
    void originalFinalComponentsAndRetainedPresenceRemainRequired()throws Exception {
        for(int scenario=0;scenario<3;scenario++){
            var f=new F();f.fence.complete(null);var raw=f.raw(true);var nodes=raw.getList("Entities",10);var child=nodes.getCompound(0);
            if(scenario==0)child.getCompound("Item").putString("id","minecraft:gold_ingot");
            else if(scenario==1)nodes.remove(0);
            else {child.put(FoodScatterItemOrigin.TAG,f.f.plan.child(2).provisionalOrigin().toNbt());child.remove(FoodEndpointReceipt.TAG);}
            rejected(f.authorize(bytes(raw)));f.unchanged();
        }
    }
    void cancelledUuidIsRejectedEvenInsideAnUnrelatedPassengerTree()throws Exception {
        for(boolean passenger:List.of(false,true)){
            var f=new F();f.fence.complete(null);var raw=f.raw(true);var nodes=raw.getList("Entities",10);var cancelled=item(f.f.plan.child(271));
            if(!passenger)nodes.add(cancelled);else {var carrier=new NbtCompound();carrier.putString("id","minecraft:pig");carrier.putUuid("UUID",UUID.randomUUID());position(carrier,8.5,1,8.5);var passengers=new NbtList();passengers.add(cancelled);carrier.put("Passengers",passengers);nodes.add(carrier);}
            rejected(f.authorize(bytes(raw)));f.unchanged();
        }
    }
    void ordinaryTargetAndForeignEndpointStayStrictAndUnownedBootStillWaits()throws Exception {
        for(int scenario=0;scenario<3;scenario++){
            var f=new F();f.fence.complete(null);var raw=f.raw(true);var nodes=raw.getList("Entities",10);
            if(scenario==0)nodes.remove(1);
            else if(scenario==1){var actor=nodes.getCompound(1);actor.putByteArray(FoodEndpointState.INVENTORY_TAG,image(8,3).bytes());var inv=new NbtList();var stack=new NbtCompound();stack.putString("id","minecraft:carrot");stack.putInt("count",3);inv.add(stack);actor.put("Inventory",inv);}
            else {
                var id=new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.RESIDENT,f.f.city,f.f.id.dimension(),UUID.randomUUID(),UUID.randomUUID(),0,1,2);
                var birth=FoodEndpointBirth.create(f.f.journal,id,UUID.randomUUID(),f.f.next());var born=new FoodEndpointBirthRecord(birth,image(8,1));f.f.append(FoodTransactionWal.Kind.BIRTH,birth.operationId(),null,born.encode());
                var receipt=FoodEndpointReceipt.create(f.f.journal,id,0,UUID.randomUUID(),null,FoodEndpointReceipt.Phase.ANCHOR,FoodEndpointReceipt.ZERO_HASH,image(8,1).digest(),f.f.next());f.f.append(FoodTransactionWal.Kind.ANCHOR,receipt.operationId(),null,new FoodEndpointAnchorRecord(receipt,image(8,1),birth).encode());
                f.routes.put(id.endpointId(),f.f.childRoute);f.publish();nodes.add(resident(receipt,image(8,2),birth));
            }
            rejected(f.authorize(bytes(raw)));f.unchanged();
        }
        var unowned=new F();unowned.fence.complete(null);set(unowned.run,"stage","BOOT_WAIT_READ");unowned.publish();
        var pending=unowned.authorize(bytes(unowned.raw(true)));assertFalse(pending.toCompletableFuture().isDone());unowned.unchanged();
        unowned.scope.abort(new IllegalStateException("test-finished"));rejected(pending);
    }
}
