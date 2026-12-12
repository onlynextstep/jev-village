package dev.zyzy.jev.city.durability;

import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.*;
import net.minecraft.registry.BuiltinRegistries;
import net.minecraft.registry.RegistryWrapper;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FoodOwnerFaultPublicationTest {
    private void run(String name)throws Throwable {MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodOwnerFaultPublicationChecks",name);}
    @Test void abortedActiveChildDeathPublishesRejectionWithoutRefreshingFailedPolicies()throws Throwable {run("abortedActiveChildDeathPublishesRejectionWithoutRefreshingFailedPolicies");}
    @Test void lifetimeFailureBeforeServiceFaultAlreadyPublishesRejectingAuthority()throws Throwable {run("lifetimeFailureBeforeServiceFaultAlreadyPublishesRejectingAuthority");}
    @Test void healthyPublicationRefreshesBothOwnersAgainstNewForcedIndex()throws Throwable {run("healthyPublicationRefreshesBothOwnersAgainstNewForcedIndex");}
}

/** Production publication, owner policies, immutable MC payloads and ordered
 * admission are exercised together. Controlled writer callbacks are not native
 * disk I/O, durability proofs, or a game-runtime death acceptance. */
class FoodOwnerFaultPublicationChecks {
    private static RegistryWrapper.WrapperLookup lookup;
    private static Class<?> serviceClass,sourceClass,sourceRunClass,childClass,childRunClass,viewClass;
    static void initializeRegistries()throws Exception {
        FoodSourceScatterTestChecks.initializeRegistries();lookup=BuiltinRegistries.createWrapperLookup();
        var loader=new ClassLoader(FoodOwnerFaultPublicationChecks.class.getClassLoader()) {
            @Override protected synchronized Class<?> loadClass(String name,boolean resolve)throws ClassNotFoundException {
                boolean local=List.of("CityFoodTransactionService","CityFoodSourceScatter","CityFoodScatterChildPickup").stream()
                        .anyMatch(c->name.equals("dev.zyzy.jev.city."+c)||name.startsWith("dev.zyzy.jev.city."+c+"$"));
                if(!local)return super.loadClass(name,resolve);
                var found=findLoadedClass(name);
                if(found==null)try(var in=getParent().getResourceAsStream(name.replace('.','/')+".class")) {
                    if(in==null)throw new ClassNotFoundException(name);var bytes=in.readAllBytes();found=defineClass(name,bytes,0,bytes.length);
                }catch(java.io.IOException e){throw new ClassNotFoundException(name,e);}
                if(resolve)resolveClass(found);return found;
            }
        };
        serviceClass=loader.loadClass("dev.zyzy.jev.city.CityFoodTransactionService");
        sourceClass=loader.loadClass("dev.zyzy.jev.city.CityFoodSourceScatter");sourceRunClass=loader.loadClass(sourceClass.getName()+"$Run");
        childClass=loader.loadClass("dev.zyzy.jev.city.CityFoodScatterChildPickup");childRunClass=loader.loadClass(childClass.getName()+"$Run");
        viewClass=loader.loadClass(serviceClass.getName()+"$AuthorizationView");
    }
    private static Object call(Class<?> type,Object instance,String name,Class<?>[] signature,Object...args)throws Exception {
        var method=type.getDeclaredMethod(name,signature);method.setAccessible(true);
        try{return method.invoke(instance,args);}catch(InvocationTargetException e){if(e.getCause() instanceof RuntimeException r)throw r;if(e.getCause() instanceof Error r)throw r;throw e;}
    }
    private static Object get(Object object,String name)throws Exception {var field=object.getClass().getDeclaredField(name);field.setAccessible(true);return field.get(object);}
    private static void set(Object object,String name,Object value)throws Exception {var field=object.getClass().getDeclaredField(name);field.setAccessible(true);field.set(object,value);}
    private static Object construct(Class<?> type,Class<?>[] signature,Object...args)throws Exception {var ctor=type.getDeclaredConstructor(signature);ctor.setAccessible(true);return ctor.newInstance(args);}
    private static Object allocate(Class<?> type)throws Exception {
        // Only construction is bypassed: no server/WAL is opened. All financial
        // state below comes through production codecs and forced-index replay.
        var unsafe=Class.forName("sun.misc.Unsafe");var field=unsafe.getDeclaredField("theUnsafe");field.setAccessible(true);
        return unsafe.getMethod("allocateInstance",Class.class).invoke(field.get(null),type);
    }
    private static final class F {
        final FoodSourceScatterTestChecks.F ledger=new FoodSourceScatterTestChecks.F();
        final FoodSourceRegistrationOwnerLifetime lifetime=new FoodSourceRegistrationOwnerLifetime();
        final CompletableFuture<Void> authorizationReady=new CompletableFuture<>();
        final Object service,source,sourceRun,child,childRun;
        final FoodScatterAdmissionScope sourceScope,childScope;
        final FoodEndpointBirth birth;
        final FoodEndpointReceipt target;
        final FoodInventoryImage empty=FoodInventoryImage.fromStacks(Collections.nCopies(8,ItemStack.EMPTY),lookup);
        final byte[] raw,originalSeal;
        final AtomicInteger writes=new AtomicInteger();
        final List<OrderedSaveAdmission.Permit> permits=new ArrayList<>();
        F()throws Exception {
            ledger.prepared();ledger.normalSeal();originalSeal=ledger.scatter().seal().encode();
            var id=new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.RESIDENT,ledger.city,ledger.id.dimension(),UUID.randomUUID(),UUID.randomUUID(),1,1,1);
            birth=FoodEndpointBirth.create(ledger.journal,id,UUID.randomUUID(),ledger.next());
            ledger.append(FoodTransactionWal.Kind.BIRTH,birth.operationId(),null,new FoodEndpointBirthRecord(birth,empty).encode());
            target=FoodEndpointReceipt.create(ledger.journal,id,0,UUID.randomUUID(),null,FoodEndpointReceipt.Phase.ANCHOR,FoodEndpointReceipt.ZERO_HASH,empty.digest(),ledger.next());
            ledger.append(FoodTransactionWal.Kind.ANCHOR,target.operationId(),null,new FoodEndpointAnchorRecord(target,empty,birth).encode());
            service=allocate(serviceClass);set(service,"sourceRegistrationOwnerLifetime",lifetime);set(service,"sourceRegistrations",new LinkedHashMap<>());
            set(service,"authorizationReady",authorizationReady);set(service,"failure","none");set(service,"index",ledger.index);
            set(service,"routes",Map.of(ledger.id.endpointId(),ledger.sourceRoute,id.endpointId(),ledger.childRoute));
            source=construct(sourceClass,new Class<?>[]{serviceClass},service);set(service,"sourceScatter",source);
            child=construct(childClass,new Class<?>[]{serviceClass},service);set(service,"childPickup",child);
            sourceRun=construct(sourceRunClass,new Class<?>[]{UUID.class,FoodEndpointSaveWitness.Route.class,List.class},ledger.op,ledger.sourceRoute,List.of(ledger.sourceRoute,ledger.childRoute));
            set(sourceRun,"plan",ledger.plan);set(sourceRun,"birth",ledger.birth);set(sourceRun,"original",ledger.before);set(sourceRun,"baseline",ledger.before);set(sourceRun,"before",ledger.source);
            set(sourceRun,"finished",true);set(sourceRun,"stage","SEALED");
            @SuppressWarnings("unchecked") var members=(Map<UUID,FoodScatterGroupProjection.Member>)get(sourceRun,"members");
            for(var c:ledger.plan.children())members.put(c.childUuid(),new FoodScatterGroupProjection.Member(c.provisionalOrigin(),c.finalOrigin(),c.finalReceipt(),c.image()));
            @SuppressWarnings("unchecked") var runs=(Map<UUID,Object>)get(source,"runs");runs.put(ledger.op,sourceRun);set(source,"published",List.of(sourceRun));
            sourceScope=scope(ledger.op,Set.of(ledger.sourceRoute,ledger.childRoute));set(sourceRun,"scope",sourceScope);
            childRun=construct(childRunClass,new Class<?>[]{UUID.class,UUID.class},UUID.randomUUID(),UUID.randomUUID());
            var cargo=ledger.plan.child(1);set(childRun,"origin",cargo.finalOrigin());set(childRun,"sourceBefore",cargo.finalReceipt());set(childRun,"sourceImage",cargo.image());
            set(childRun,"birth",birth);set(childRun,"targetBefore",target);set(childRun,"targetImage",empty);set(childRun,"sourceRoute",ledger.childRoute);set(childRun,"targetRoute",ledger.childRoute);
            // This is the actual unforced HEAD handoff branch that failed in
            // publication after native timeout, not a fabricated death plan.
            set(childRun,"deathHandoff",true);set(childRun,"stage","DEATH_ACK_DRAIN");
            childScope=scope((UUID)get(childRun,"operation"),Set.of(ledger.childRoute));set(childRun,"scope",childScope);set(child,"active",childRun);
            @SuppressWarnings("unchecked") var children=(List<Object>)get(child,"runs");children.add(childRun);
            raw=raw();publish();
        }
        FoodScatterAdmissionScope scope(UUID operation,Set<FoodEndpointSaveWitness.Route> routes){
            var s=new FoodScatterAdmissionScope(operation,UUID.randomUUID(),routes,lifetime,Runnable::run,(task,delay)->{},System::nanoTime);
            var cuts=new LinkedHashMap<FoodEndpointSaveWitness.Route,Long>();routes.forEach(r->cuts.put(r,0L));s.recordInitialCuts(cuts);s.attachInitialFence(CompletableFuture.completedFuture(null));return s;
        }
        void publish()throws Exception {set(service,"index",ledger.index);call(serviceClass,service,"publishAuthority",new Class<?>[]{});}
        OrderedSaveAdmission.Submission submit(FoodScatterAdmissionScope s,byte[] payload){
            var q=new OrderedSaveAdmission(new OrderedSaveAdmission.Owner(UUID.randomUUID(),ledger.childRoute.dimension(),"entities"),2,8*1024*1024,Runnable::run);
            return q.submit(new OrderedSaveAdmission.Chunk(0,0),UUID.randomUUID(),OrderedSaveAdmission.Kind.SNAPSHOT,payload,
                    c->s.authorize(c,ledger.index.sequence()).thenApply(p->{assertTrue(p.matches(c));permits.add(p);return p;}),
                    c->{assertArrayEquals(payload,c.payload());writes.incrementAndGet();return CompletableFuture.completedFuture(null);});
        }
        byte[] raw()throws Exception {
            var root=new NbtCompound();root.putIntArray("Position",new int[]{0,0});var entities=new NbtList();
            for(var c:ledger.plan.children())entities.add(item(c));
            var n=new NbtCompound();n.putString("id","minecraft:villager");n.putUuid("UUID",target.identity().endpointId());position(n,1.5,1,1.5);n.putFloat("Health",20);n.putShort("DeathTime",(short)0);
            n.put(FoodEndpointReceipt.TAG,target.toNbt());n.put(FoodEndpointBirth.TAG,birth.toNbt());n.putByteArray(FoodEndpointState.INVENTORY_TAG,empty.bytes());n.put("Inventory",new NbtList());entities.add(n);root.put("Entities",entities);
            return FoodSaveAdmissionBridge.encodeNative(root);
        }
        void rejection(OrderedSaveAdmission.Capture capture,String expectedFailure)throws Exception {
            var view=get(service,"publishedAuthority");assertEquals(expectedFailure,call(viewClass,view,"failure",new Class<?>[]{}));
            assertSame(ledger.index,call(viewClass,view,"index",new Class<?>[]{}));
            var error=assertThrows(IllegalStateException.class,()->call(serviceClass,null,"authorizeFrozenCapture",new Class<?>[]{OrderedSaveAdmission.Capture.class,viewClass},capture,view));
            assertTrue(error.getMessage().contains("OWNER_UNAVAILABLE"),error.toString());
        }
        void unchanged(long seq,long sourceRevision,long childRevision)throws Exception {
            assertEquals(seq,ledger.index.sequence());assertArrayEquals(originalSeal,ledger.scatter().seal().encode());
            assertEquals(sourceRevision,sourceScope.status().get("revision"));assertEquals(childRevision,childScope.status().get("revision"));
            assertSame(childRun,get(child,"active"));assertFalse((Boolean)get(childRun,"finished"));assertNull(get(childRun,"deathPlan"));assertTrue(((Map<?,?>)get(childRun,"deathIntents")).isEmpty());assertEquals(0,writes.get());assertTrue(permits.isEmpty());
        }
    }
    private static void position(NbtCompound n,double x,double y,double z){var p=new NbtList();p.add(NbtDouble.of(x));p.add(NbtDouble.of(y));p.add(NbtDouble.of(z));n.put("Pos",p);}
    private static NbtCompound item(FoodSourceScatterPlan.Child c){
        var n=new NbtCompound();n.putString("id","minecraft:item");n.putUuid("UUID",c.childUuid());position(n,c.x(),c.y(),c.z());n.putShort("Health",(short)5);n.putShort("PickupDelay",(short)0);
        n.put(FoodScatterItemOrigin.TAG,c.finalOrigin().toNbt());n.put(FoodEndpointReceipt.TAG,c.finalReceipt().toNbt());n.putByteArray(FoodEndpointState.INVENTORY_TAG,c.image().bytes());
        n.put("Item",FoodInventoryImage.readCanonical(c.image().bytes(),FoodInventoryImage.MAX_BYTES).getList("slots",10).getCompound(0).getCompound("stack").copy());return n;
    }
    private static long revision(FoodScatterAdmissionScope scope){return ((Number)scope.status().get("revision")).longValue();}
    private static void rejected(CompletionStage<?> future){assertThrows(CompletionException.class,()->future.toCompletableFuture().join());}
    void abortedActiveChildDeathPublishesRejectionWithoutRefreshingFailedPolicies()throws Exception {
        var f=new F();var held=f.submit(f.childScope,f.raw);assertFalse(held.completion().toCompletableFuture().isDone());assertEquals(1,f.childScope.pendingCaptures().size());
        var cause=new IllegalStateException("NATIVE_SUBMISSION_FAILED");f.lifetime.abort(cause);rejected(held.completion());
        long seq=f.ledger.index.sequence(),sourceRevision=revision(f.sourceScope),childRevision=revision(f.childScope);
        // Confirm the precise pre-fix stack edge is real, rather than relying
        // on a counter callback standing in for owner policy publication.
        var error=assertThrows(IllegalStateException.class,()->call(childClass,f.child,"publishDeathPolicy",new Class<?>[]{childRunClass,boolean.class},f.childRun,true));
        assertTrue(error.getMessage().contains("SCATTER_SCOPE_FAILED"),error.toString());
        call(serviceClass,f.service,"fault",new Class<?>[]{String.class},"NATIVE_SUBMISSION_FAILED");
        f.rejection(held.capture(),"NATIVE_SUBMISSION_FAILED");rejected(f.authorizationReady);
        rejected(f.submit(f.childScope,f.raw).completion());f.publish();f.unchanged(seq,sourceRevision,childRevision);assertSame(cause,f.lifetime.failureCause());
    }
    void lifetimeFailureBeforeServiceFaultAlreadyPublishesRejectingAuthority()throws Exception {
        var f=new F();var held=f.submit(f.childScope,f.raw);assertFalse(held.completion().toCompletableFuture().isDone());
        // Native bridge records the sticky failure before Tick writes the
        // service reason; publication must close this actual interleaving.
        var cause=new IllegalStateException("EPOCH_FENCE_FAILED");f.lifetime.recordFailure(cause);
        long seq=f.ledger.index.sequence(),sourceRevision=revision(f.sourceScope),childRevision=revision(f.childScope);
        f.publish();assertEquals("none",get(f.service,"failure"));f.rejection(held.capture(),"OWNER_LIFETIME_FAILED");
        assertFalse(held.completion().toCompletableFuture().isDone());f.lifetime.abort(cause);rejected(held.completion());
        rejected(f.submit(f.sourceScope,f.raw).completion());f.publish();f.unchanged(seq,sourceRevision,childRevision);assertFalse(f.authorizationReady.isDone());
    }
    void healthyPublicationRefreshesBothOwnersAgainstNewForcedIndex()throws Exception {
        var f=new F();set(f.childRun,"deathStartCuts",Map.of(f.ledger.childRoute,1L));f.publish();
        var first=f.submit(f.childScope,f.raw);first.completion().toCompletableFuture().join();assertEquals(1,f.writes.get());
        long sourceRevision=revision(f.sourceScope),childRevision=revision(f.childScope),oldSequence=f.ledger.index.sequence();
        f.ledger.open();f.publish();assertTrue(f.ledger.index.sequence()>oldSequence);
        assertTrue(revision(f.sourceScope)>sourceRevision);assertTrue(revision(f.childScope)>childRevision);
        f.submit(f.sourceScope,f.raw).completion().toCompletableFuture().join();f.submit(f.childScope,f.raw).completion().toCompletableFuture().join();assertEquals(3,f.writes.get());
        assertEquals(oldSequence,f.permits.getFirst().forcedJournalSequence());
        for(var permit:f.permits.subList(1,3))assertEquals(f.ledger.index.sequence(),permit.forcedJournalSequence());
        for(var scope:List.of(f.sourceScope,f.childScope)) {
            var capture=scope.observedCaptures().getLast();assertArrayEquals(f.raw,capture.capture().payload());assertEquals(f.ledger.index.sequence(),capture.key().forcedJournalSequence());
            assertTrue(scope.pendingCaptures().isEmpty());assertNull(scope.status().get("failure"));
        }
        assertNull(f.lifetime.failureCause());assertEquals("none",get(f.service,"failure"));assertArrayEquals(f.originalSeal,f.ledger.scatter().seal().encode());
        var view=get(f.service,"publishedAuthority");assertSame(f.ledger.index,call(viewClass,view,"index",new Class<?>[]{}));assertEquals("none",call(viewClass,view,"failure",new Class<?>[]{}));
        var malformed=FoodSaveAdmissionBridge.decode(f.raw);malformed.getList("Entities",10).remove(0);
        rejected(f.submit(f.sourceScope,FoodSaveAdmissionBridge.encodeNative(malformed)).completion());assertEquals(3,f.writes.get());
    }
}
