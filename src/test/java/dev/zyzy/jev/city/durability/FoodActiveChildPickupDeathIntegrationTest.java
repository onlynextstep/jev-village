package dev.zyzy.jev.city.durability;

import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.nbt.*;
import net.minecraft.util.math.ChunkPos;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FoodActiveChildPickupDeathIntegrationTest {
    private void run(String name)throws Throwable{MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodActiveChildPickupDeathIntegrationChecks",name);}
    @Test void activeDeathDelegatesOnlyItsOwnLegAndDoesNotAuthorizeLivingCopy()throws Throwable{run("activeDeathDelegatesOnlyItsOwnLegAndDoesNotAuthorizeLivingCopy");}
    @Test void activeDeathStillRejectsMissingAndChangedForeignSibling()throws Throwable{run("activeDeathStillRejectsMissingAndChangedForeignSibling");}
    @Test void originalBeforeAndCommittedAfterAreSuppressedWithoutRecreatingTarget()throws Throwable{run("originalBeforeAndCommittedAfterAreSuppressedWithoutRecreatingTarget");}
    @Test void wrongBirthMirrorAndPassengerCannotBeSuppressedAsLegitimateDeath()throws Throwable{run("wrongBirthMirrorAndPassengerCannotBeSuppressedAsLegitimateDeath");}
    @Test void sealedCancellationKeepsActualFinalAndTargetTombstone()throws Throwable{run("sealedCancellationKeepsActualFinalAndTargetTombstone");}
    @Test void sealedDeliveryDropsOldFinalAndRejectsFullTreeResurrection()throws Throwable{run("sealedDeliveryDropsOldFinalAndRejectsFullTreeResurrection");}
    @Test void retainedSharedSourceRequestsNativeSaveWithoutEmptyCapability()throws Throwable{run("retainedSharedSourceRequestsNativeSaveWithoutEmptyCapability");}
    @Test void retainedCrossRouteSourceAndTargetUseDifferentNativeRequests()throws Throwable{run("retainedCrossRouteSourceAndTargetUseDifferentNativeRequests");}
    @Test void deliveredEmptyRequestIsExactThreadLocalAndClearsOnException()throws Throwable{run("deliveredEmptyRequestIsExactThreadLocalAndClearsOnException");}
    @Test void sealedOwnerDelegatesOnlyExactDeadTargetPrefix()throws Throwable{run("sealedOwnerDelegatesOnlyExactDeadTargetPrefix");}
}

/** Production projection/load/capability seams with actual MC NBT and forced
 * replay. Controlled proof metadata is not native disk IO or a runtime receipt. */
class FoodActiveChildPickupDeathIntegrationChecks {
    private static Class<?> fixture;
    static void initializeRegistries()throws Exception{
        FoodActiveChildPickupDeathProtocolChecks.initializeRegistries();
        fixture=Class.forName("dev.zyzy.jev.city.durability.FoodActiveChildPickupDeathProtocolChecks$DeathFixture");
    }
    private static Object invoke(Object f,String name,Class<?>[] types,Object... args)throws Exception{
        Method m=null;for(var c=f.getClass();c!=null;c=c.getSuperclass())try{m=c.getDeclaredMethod(name,types);break;}catch(NoSuchMethodException ignored){}
        if(m==null)throw new NoSuchMethodException(name);m.setAccessible(true);
        try{return m.invoke(f,args);}catch(InvocationTargetException e){if(e.getCause() instanceof RuntimeException r)throw r;if(e.getCause() instanceof Error r)throw r;throw e;}
    }
    private static <T>T field(Object f,String name,Class<T> type)throws Exception{
        for(var c=f.getClass();c!=null;c=c.getSuperclass())try{var p=c.getDeclaredField(name);p.setAccessible(true);return type.cast(p.get(f));}catch(NoSuchFieldException ignored){}
        throw new NoSuchFieldException(name);
    }
    private static Object fresh(boolean delivered)throws Exception{
        var constructor=fixture.getDeclaredConstructor();constructor.setAccessible(true);var f=constructor.newInstance();
        if(delivered)invoke(f,"commit",new Class<?>[0]);
        invoke(f,"takeover",new Class<?>[]{boolean.class,boolean.class},delivered,true);return f;
    }
    private static FoodSourceScatterTestChecks.F original(Object f)throws Exception{return field(f,"f",FoodSourceScatterTestChecks.F.class);}
    private static FoodScatterChildPickupPlan plan(Object f)throws Exception{return field(f,"plan",FoodScatterChildPickupPlan.class);}
    private static FoodActiveChildPickupDeathPlan death(Object f)throws Exception{return field(f,"deathPlan",FoodActiveChildPickupDeathPlan.class);}
    private static FoodTransactionJournalIndex index(Object f)throws Exception{return original(f).index;}
    private static byte[] raw(Object f,boolean after,boolean source)throws Exception{
        var p=plan(f);var pickup=index(f).childPickup(p.transactionId());
        return (byte[])invoke(f,"raw",new Class<?>[]{FoodEndpointSaveWitness.Route.class,FoodEndpointReceipt.class,FoodInventoryImage.class,boolean.class},p.targetRoute(),after?pickup.committed().targetAfter():p.targetBefore(),after?p.targetAfterImage():p.targetBeforeImage(),source);
    }
    private static NbtCompound decode(byte[] raw)throws Exception{return FoodSaveAdmissionBridge.decode(raw);}
    private static byte[] encode(NbtCompound n)throws Exception{return FoodSaveAdmissionBridge.encodeNative(n);}
    private static FoodEndpointSnapshot.Projection project(Object f,byte[] raw)throws Exception{
        var p=plan(f);var scope=field(f,"scope",FoodScatterGroupProjection.Scope.class);
        return FoodEndpointSnapshot.capture(p.targetRoute().dimension(),"entities",p.targetRoute().chunkX(),p.targetRoute().chunkZ(),raw,false,scope);
    }
    private static NbtCompound node(NbtCompound n,UUID uuid){for(var v:n.getList("Entities",10)){var c=(NbtCompound)v;if(c.getUuid("UUID").equals(uuid))return c;}throw new IllegalArgumentException("missing-test-node");}
    private static void remove(NbtCompound n,UUID uuid){var roots=new NbtList();for(var v:n.getList("Entities",10))if(!((NbtCompound)v).getUuid("UUID").equals(uuid))roots.add(v.copy());n.put("Entities",roots);}
    private static void finish(Object f)throws Exception{invoke(f,"pair",new Class<?>[0]);invoke(f,"sealDeath",new Class<?>[0]);}
    private static byte[] terminal(Object f)throws Exception{return (byte[])invoke(f,"terminalRaw",new Class<?>[0]);}
    private static Optional<NbtCompound> select(Object f,byte[] raw)throws Exception{return FoodResidentRouteLoadSelection.select(plan(f).targetRoute(),Optional.of(decode(raw)),Map.of(),index(f));}

    void activeDeathDelegatesOnlyItsOwnLegAndDoesNotAuthorizeLivingCopy()throws Exception{
        var f=fresh(false);var bytes=raw(f,false,true);var p=project(f,bytes);var ix=index(f);var view=FoodScatterChildAuthorityProjection.freeze(ix);
        view.requireDeathRoute(ix,plan(f).targetRoute(),p,plan(f).transactionId());
        assertThrows(IllegalArgumentException.class,()->view.requireSealedRoute(ix,plan(f).targetRoute(),p));
        assertThrows(IllegalStateException.class,()->FoodActiveChildPickupDeathRuntimeFacts.target(death(f).context(),p,bytes,true));
        assertThrows(IllegalArgumentException.class,()->view.requireDeathRoute(ix,plan(f).targetRoute(),p,UUID.randomUUID()));
        assertNull(ix.childPickupDeath(plan(f).transactionId()).latestSourceSaved());assertFalse(ix.childDeathVerifiedCurrent(plan(f).transactionId()));
    }
    void activeDeathStillRejectsMissingAndChangedForeignSibling()throws Exception{
        var f=fresh(false);var sibling=original(f).plan.child(2);var missing=decode(raw(f,false,true));remove(missing,sibling.childUuid());
        var ix=index(f);var view=FoodScatterChildAuthorityProjection.freeze(ix);var mp=project(f,encode(missing));
        assertThrows(IllegalArgumentException.class,()->view.requireDeathRoute(ix,plan(f).targetRoute(),mp,plan(f).transactionId()));
        var changed=decode(raw(f,false,true));node(changed,sibling.childUuid()).getCompound("Item").putInt("count",1);
        assertThrows(IllegalArgumentException.class,()->project(f,encode(changed)));
    }
    void originalBeforeAndCommittedAfterAreSuppressedWithoutRecreatingTarget()throws Exception{
        for(boolean delivered:new boolean[]{false,true}){
            var f=fresh(delivered);var bytes=raw(f,delivered,true);var old=decode(bytes);var callerBefore=encode(old);
            var selected=FoodResidentRouteLoadSelection.select(plan(f).targetRoute(),Optional.of(old),Map.of(),index(f)).orElseThrow();
            assertNotSame(old,selected);
            assertFalse(FoodEndpointSnapshot.capture(plan(f).targetRoute().dimension(),"entities",0,0,encode(selected),false,field(f,"scope",FoodScatterGroupProjection.Scope.class)).entities().contains(plan(f).targetUuid()));
            assertEquals(old.getList("Entities",10).size()-1,selected.getList("Entities",10).size());
            assertNotNull(node(selected,plan(f).sourceUuid()));assertNotNull(node(old,plan(f).targetUuid()));assertArrayEquals(callerBefore,encode(old));
        }
    }
    void wrongBirthMirrorAndPassengerCannotBeSuppressedAsLegitimateDeath()throws Exception{
        var f=fresh(false);var p=plan(f);
        var mirror=decode(raw(f,false,true));node(mirror,p.targetUuid()).putByteArray(FoodEndpointState.INVENTORY_TAG,p.targetAfterImage().bytes());
        assertThrows(IllegalArgumentException.class,()->select(f,encode(mirror)));
        var birth=decode(raw(f,false,true));node(birth,p.targetUuid()).remove(FoodEndpointBirth.TAG);assertThrows(IllegalArgumentException.class,()->select(f,encode(birth)));
        var passenger=decode(raw(f,false,true));var originalTarget=node(passenger,p.targetUuid()).copy();remove(passenger,p.targetUuid());
        var carrier=new NbtCompound();carrier.putUuid("UUID",UUID.randomUUID());carrier.putString("id","minecraft:pig");var list=new NbtList();list.add(originalTarget);carrier.put("Passengers",list);passenger.getList("Entities",10).add(carrier);
        assertThrows(IllegalArgumentException.class,()->select(f,encode(passenger)));
    }
    void sealedCancellationKeepsActualFinalAndTargetTombstone()throws Exception{
        var f=fresh(false);finish(f);var ix=index(f);var raw=terminal(f);var view=FoodScatterChildAuthorityProjection.freeze(ix);
        view.requireSealedRoute(ix,plan(f).targetRoute(),project(f,raw));assertEquals(FoodTransactionJournalIndex.ChildAuthorityState.ORIGINAL,ix.effectiveChildHead(plan(f).sourceUuid()).state());
        assertFalse(FoodScatterChildLoadGuard.isTerminalChild(ix,plan(f).sourceUuid()));assertTrue(view.terminalAbsent().contains(plan(f).targetUuid()));
        var missing=decode(raw);remove(missing,plan(f).sourceUuid());var projection=project(f,encode(missing));assertThrows(IllegalArgumentException.class,()->view.requireSealedRoute(ix,plan(f).targetRoute(),projection));
    }
    void sealedOwnerDelegatesOnlyExactDeadTargetPrefix()throws Exception{
        var f=fresh(false);finish(f);var ix=index(f);var bytes=decode(raw(f,false,true));
        var target=node(bytes,plan(f).targetUuid());target.putFloat("Health",0);target.putShort("DeathTime",(short)1);
        var encoded=encode(bytes);var projection=project(f,encoded);var view=FoodScatterChildAuthorityProjection.freeze(ix);
        FoodActiveChildPickupDeathRuntimeFacts.target(death(f).context(),projection,encoded,true);
        view.requireDeathRoute(ix,plan(f).targetRoute(),projection,plan(f).transactionId());
        assertThrows(IllegalArgumentException.class,()->view.requireSealedRoute(ix,plan(f).targetRoute(),projection));
        assertThrows(IllegalArgumentException.class,()->view.requireDeathRoute(ix,plan(f).targetRoute(),projection,UUID.randomUUID()));
        var alive=decode(encoded);node(alive,plan(f).targetUuid()).putFloat("Health",20);var a=encode(alive);
        assertThrows(IllegalStateException.class,()->FoodActiveChildPickupDeathRuntimeFacts.target(death(f).context(),project(f,a),a,true));
        // Delegation is a foreign projection check, never a permit or proof.
        assertNotNull(ix.childPickupDeath(plan(f).transactionId()).seal());
    }
    void sealedDeliveryDropsOldFinalAndRejectsFullTreeResurrection()throws Exception{
        var f=fresh(true);finish(f);var ix=index(f);var bytes=terminal(f);var view=FoodScatterChildAuthorityProjection.freeze(ix);
        view.requireSealedRoute(ix,plan(f).targetRoute(),project(f,bytes));assertTrue(FoodScatterChildLoadGuard.isTerminalChild(ix,plan(f).sourceUuid()));
        assertEquals(FoodTransactionJournalIndex.ChildAuthorityState.DESTROYED,ix.effectiveChildHead(plan(f).sourceUuid()).state());
        var oldPrefix=raw(f,true,true);var prefixProjection=project(f,oldPrefix);
        FoodActiveChildPickupDeathRuntimeFacts.source(plan(f),prefixProjection,oldPrefix);
        view.requireDeathRoute(ix,plan(f).sourceRoute(),prefixProjection,plan(f).transactionId());
        assertThrows(IllegalArgumentException.class,()->view.requireSealedRoute(ix,plan(f).sourceRoute(),prefixProjection));
        assertThrows(IllegalArgumentException.class,()->FoodScatterChildLoadGuard.validate(plan(f).sourceRoute(),Optional.of(decode(raw(f,true,true))),ix));
        var copied=decode(bytes);var old=decode(raw(f,true,true));var carrier=new NbtCompound();carrier.putUuid("UUID",UUID.randomUUID());carrier.putString("id","minecraft:pig");carrier.put("Pos",node(old,plan(f).targetUuid()).get("Pos").copy());var passengers=new NbtList();passengers.add(node(old,plan(f).targetUuid()).copy());carrier.put("Passengers",passengers);copied.getList("Entities",10).add(carrier);
        var projection=project(f,encode(copied));assertThrows(IllegalArgumentException.class,()->view.requireSealedRoute(ix,plan(f).targetRoute(),projection));
    }
    void retainedSharedSourceRequestsNativeSaveWithoutEmptyCapability()throws Exception{
        var f=fresh(false);var plan=death(f);var ix=index(f);var world=new Object();var r=plan.sourceRoute();var count=new AtomicInteger();
        assertTrue(FoodSealedDeathEmptySave.withChildDeathRequest(world,r.dimension(),ix,plan,r,()->{
            count.incrementAndGet();assertFalse(FoodSealedDeathEmptySave.forcesOriginalEmptyWrite(world,r.dimension(),new ChunkPos(r.chunkX(),r.chunkZ()).toLong()));return true;}));
        assertEquals(1,count.get());assertThrows(IllegalArgumentException.class,()->FoodSealedDeathEmptySave.withValidatedRequest(world,r.dimension(),ix,plan,r,()->true));
    }
    void retainedCrossRouteSourceAndTargetUseDifferentNativeRequests()throws Exception{
        // Derive a new actual forced cross-route death from the protocol's real
        // crossChunk fixture, rather than altering an already-forced plan.
        var cross=Class.forName("dev.zyzy.jev.city.durability.FoodActiveChildPickupDeathProtocolChecks$Fixture");var ctor=cross.getDeclaredConstructor(boolean.class);ctor.setAccessible(true);var f=ctor.newInstance(true);invoke(f,"prepared",new Class<?>[0]);
        var contextMethod=FoodActiveChildPickupDeathProtocolChecks.class.getDeclaredMethod("context",cross,boolean.class);contextMethod.setAccessible(true);var context=(FoodActiveChildPickupDeathContext)contextMethod.invoke(null,f,false);
        var sourceMethod=FoodActiveChildPickupDeathProtocolChecks.class.getDeclaredMethod("sourceObservation",cross,boolean.class);sourceMethod.setAccessible(true);var source=(FoodEndpointSnapshot.Projection)sourceMethod.invoke(null,f,true);
        var lookup=net.minecraft.registry.BuiltinRegistries.createWrapperLookup();var original=original(f);var d=FoodActiveChildPickupDeathPlan.create(original.index,UUID.randomUUID(),context,source,original.next(),lookup);var event=FoodActiveChildPickupDeathRecords.event(d,FoodTransactionWal.Kind.CHILD_PICKUP_DEATH_PREPARED,d.encode());original.append(event.kind(),event.transactionId(),event.parentId(),event.payloadBytes());
        var world=new Object();assertNotEquals(d.sourceRoute(),d.targetRoute());
        for(var r:List.of(d.sourceRoute(),d.targetRoute()))assertTrue(FoodSealedDeathEmptySave.withChildDeathRequest(world,r.dimension(),original.index,d,r,()->{assertEquals(r.equals(d.targetRoute()),FoodSealedDeathEmptySave.forcesOriginalEmptyWrite(world,r.dimension(),new ChunkPos(r.chunkX(),r.chunkZ()).toLong()));return true;}));
    }
    void deliveredEmptyRequestIsExactThreadLocalAndClearsOnException()throws Exception{
        var f=fresh(true);var plan=death(f);var ix=index(f);var world=new Object();var r=plan.targetRoute();long packed=new ChunkPos(r.chunkX(),r.chunkZ()).toLong();
        assertThrows(IllegalStateException.class,()->FoodSealedDeathEmptySave.withChildDeathRequest(world,r.dimension(),ix,plan,r,()->{
            assertTrue(FoodSealedDeathEmptySave.forcesOriginalEmptyWrite(world,r.dimension(),packed));assertFalse(FoodSealedDeathEmptySave.forcesOriginalEmptyWrite(new Object(),r.dimension(),packed));
            assertFalse(CompletableFuture.supplyAsync(()->FoodSealedDeathEmptySave.forcesOriginalEmptyWrite(world,r.dimension(),packed)).join());throw new IllegalStateException("original-callback");}));
        assertFalse(FoodSealedDeathEmptySave.forcesOriginalEmptyWrite(world,r.dimension(),packed));
        assertThrows(IllegalArgumentException.class,()->FoodSealedDeathEmptySave.withChildDeathRequest(world,"minecraft:the_nether",ix,plan,r,()->true));
    }
}
