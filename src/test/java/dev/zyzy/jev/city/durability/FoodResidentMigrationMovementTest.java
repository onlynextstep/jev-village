package dev.zyzy.jev.city.durability;

import java.lang.ref.WeakReference;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import net.minecraft.entity.Entity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.dedicated.MinecraftDedicatedServer;
import net.minecraft.server.world.ServerEntityManager;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.World;
import net.minecraft.world.entity.EntityIndex;
import net.minecraft.world.entity.SimpleEntityLookup;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FoodResidentMigrationMovementTest {
    private void run(String name)throws Throwable{MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodResidentMigrationMovementChecks",name);}
    @Test void publishedUnforcedRunHoldsOnlyOriginalRegisteredActor()throws Throwable{run("publishedUnforcedRunHoldsOnlyOriginalRegisteredActor");}
    @Test void forcedRecoveryHoldsBeforeWeakReferenceBindingAndAfterOwnerOpen()throws Throwable{run("forcedRecoveryHoldsBeforeWeakReferenceBindingAndAfterOwnerOpen");}
    @Test void nativeUnregisteredDecodingInstanceIsNotHeld()throws Throwable{run("nativeUnregisteredDecodingInstanceIsNotHeld");}
    @Test void wrongDimensionForeignUuidAndNonServerThreadAreNotHeld()throws Throwable{run("wrongDimensionForeignUuidAndNonServerThreadAreNotHeld");}
    @Test void sealedRouteRemainsHeldThroughForcedMarkerRetirement()throws Throwable{run("sealedRouteRemainsHeldThroughForcedMarkerRetirement");}
    @Test void forcedTerminalDoesNotReleaseStillPublishedOriginalOwner()throws Throwable{run("forcedTerminalDoesNotReleaseStillPublishedOriginalOwner");}
}

/** Actual fixed-version EntityIndex/ServerWorld lookup and immutable WAL replay.
 * Constructor-free server/world instances supply only native identity fields.
 * No world tick, game Mixins or physical-save proof is simulated here. */
class FoodResidentMigrationMovementChecks {
    private static Class<?> ownerClass;
    static void initializeRegistries()throws Exception{
        FoodResidentMigrationTestChecks.initializeRegistries();
        var loader=new ClassLoader(FoodResidentMigrationMovementChecks.class.getClassLoader()){
            @Override protected synchronized Class<?> loadClass(String name,boolean resolve)throws ClassNotFoundException{
                if(!name.equals("dev.zyzy.jev.city.CityFoodTransactionService")&&!name.startsWith("dev.zyzy.jev.city.CityFoodTransactionService$"))return super.loadClass(name,resolve);
                var found=findLoadedClass(name);
                if(found==null)try(var input=getParent().getResourceAsStream(name.replace('.','/')+".class")){
                    if(input==null)throw new ClassNotFoundException(name);var bytes=input.readAllBytes();found=defineClass(name,bytes,0,bytes.length);
                }catch(java.io.IOException failure){throw new ClassNotFoundException(name,failure);}
                if(resolve)resolveClass(found);return found;
            }
        };
        ownerClass=loader.loadClass("dev.zyzy.jev.city.CityFoodTransactionService");
    }
    private static Field field(Class<?> type,String name)throws Exception{var f=type.getDeclaredField(name);f.setAccessible(true);return f;}
    private static Object allocate(Class<?> type)throws Exception{var u=Class.forName("sun.misc.Unsafe");return u.getMethod("allocateInstance",Class.class).invoke(field(u,"theUnsafe").get(null),type);}
    private static Object call(Object object,String name,Class<?>[] types,Object...args)throws Exception{
        var m=object.getClass().getDeclaredMethod(name,types);m.setAccessible(true);
        try{return m.invoke(object,args);}catch(InvocationTargetException e){if(e.getCause() instanceof RuntimeException r)throw r;if(e.getCause() instanceof Error r)throw r;throw e;}
    }
    private static final class F implements AutoCloseable {
        final FoodResidentMigrationTestChecks ledger=new FoodResidentMigrationTestChecks();
        final MinecraftServer server;
        final Object service;
        final ServerWorld world;
        final EntityIndex<Entity> tracked=new EntityIndex<>();
        final VillagerEntity actor;
        final FoodResidentMigrationPlan plan;
        @SuppressWarnings("unchecked") F()throws Exception{
            call(ledger,"setup",new Class<?>[0]);plan=(FoodResidentMigrationPlan)field(ledger.getClass(),"plan").get(ledger);
            server=(MinecraftServer)allocate(MinecraftDedicatedServer.class);field(MinecraftServer.class,"serverThread").set(server,Thread.currentThread());
            world=world(World.OVERWORLD,tracked);actor=actor(world,plan.rootUuid(),1);tracked.add(actor);
            assertSame(actor,world.getEntity(plan.rootUuid()),"actual native UUID lookup, not a mocked world result");
            service=allocate(ownerClass);field(ownerClass,"server").set(service,server);publish();
            ((Map<MinecraftServer,Object>)field(ownerClass,"SERVICES").get(null)).put(server,service);
        }
        ServerWorld world(net.minecraft.registry.RegistryKey<World> key,EntityIndex<Entity> index)throws Exception{
            var w=(ServerWorld)allocate(ServerWorld.class);field(ServerWorld.class,"server").set(w,server);field(World.class,"registryKey").set(w,key);
            var manager=allocate(ServerEntityManager.class);field(ServerEntityManager.class,"lookup").set(manager,new SimpleEntityLookup<>(index,null));
            field(ServerWorld.class,"entityManager").set(w,manager);return w;
        }
        VillagerEntity actor(ServerWorld w,UUID uuid,int id)throws Exception{
            var v=(VillagerEntity)allocate(VillagerEntity.class);field(Entity.class,"world").set(v,w);v.setUuid(uuid);v.setId(id);return v;
        }
        FoodTransactionJournalIndex index()throws Exception{return(FoodTransactionJournalIndex)field(ledger.getClass(),"index").get(ledger);}
        void publish()throws Exception{field(ownerClass,"loadIndex").set(service,CompletableFuture.completedFuture(index()));}
        void append(FoodTransactionWal.Kind kind,UUID op,byte[] bytes)throws Exception{call(ledger,"append",new Class<?>[]{FoodTransactionWal.Kind.class,UUID.class,byte[].class},kind,op,bytes);publish();}
        void prepare()throws Exception{call(ledger,"prepare",new Class<?>[0]);publish();}
        void sealMigration()throws Exception{
            prepare();call(ledger,"destination",new Class<?>[0]);
            var s=(FoodResidentMigrationSeal)call(ledger,"seal",new Class<?>[0]);append(FoodTransactionWal.Kind.MIGRATION_SEALED,s.operationId(),s.encode());
        }
        FoodResidentMarkerRetirementPlan retirement()throws Exception{return new FoodResidentMarkerRetirementPlan(index().routeHead(plan.rootUuid()),plan.birth(),plan.receipt(),plan.image(),plan.marker(),UUID.randomUUID(),index().sequence()+1);}
        void retire(FoodResidentMarkerRetirementPlan p)throws Exception{
            var route=p.routeHead().route();var positive=new FoodResidentMigrationSaved.SaveProof(UUID.randomUUID(),UUID.randomUUID(),route,"a".repeat(64),"a".repeat(64),2,3);
            var fence=new FoodResidentMigrationSeal.FenceProof(UUID.randomUUID(),UUID.randomUUID(),route,3,19);
            var s=new FoodResidentMarkerRetirementSeal(p.headHash(),p.operationId(),positive,fence,index().sequence()+1);
            append(FoodTransactionWal.Kind.MIGRATION_MARKER_RETIRED,s.operationId(),s.encode());
        }
        Object run()throws Exception{
            var scopeType=ownerClass.getClassLoader().loadClass(ownerClass.getName()+"$MigrationScope");
            var sc=scopeType.getDeclaredConstructor(UUID.class,FoodEndpointSaveWitness.Route.class,FoodEndpointSaveWitness.Route.class,FoodScatterGroupProjection.Scope.class);sc.setAccessible(true);
            var scope=sc.newInstance(plan.rootUuid(),plan.from(),plan.to(),FoodScatterGroupProjection.Scope.EMPTY);
            var runType=ownerClass.getClassLoader().loadClass(ownerClass.getName()+"$MigrationRun");var c=runType.getDeclaredConstructor(UUID.class,UUID.class,scopeType);c.setAccessible(true);
            var run=c.newInstance(plan.rootUuid(),plan.operationId(),scope);field(runType,"plan").set(run,plan);field(runType,"original").set(run,new WeakReference<>(actor));
            field(ownerClass,"migration").set(service,run);return run;
        }
        boolean held(VillagerEntity v)throws Exception{
            try{return(boolean)ownerClass.getMethod("residentMigrationMovementHeld",VillagerEntity.class).invoke(null,v);}
            catch(InvocationTargetException e){if(e.getCause() instanceof RuntimeException r)throw r;if(e.getCause() instanceof Error r)throw r;throw e;}
        }
        @SuppressWarnings("unchecked") public void close()throws Exception{((Map<MinecraftServer,Object>)field(ownerClass,"SERVICES").get(null)).remove(server);}
    }
    void publishedUnforcedRunHoldsOnlyOriginalRegisteredActor()throws Exception{
        try(var f=new F()){
            assertFalse(f.held(f.actor));assertNull(f.index().migration(f.plan.rootUuid()));
            f.run();assertTrue(f.held(f.actor),"already-published run must pin before PREPARED force");
            var peer=f.actor(f.world,UUID.randomUUID(),2);f.tracked.add(peer);assertFalse(f.held(peer));
            var decoder=f.actor(f.world,f.actor.getUuid(),3);assertFalse(f.held(decoder));
            field(ownerClass,"migration").set(f.service,null);assertFalse(f.held(f.actor));
        }
    }
    void forcedRecoveryHoldsBeforeWeakReferenceBindingAndAfterOwnerOpen()throws Exception{
        try(var f=new F()){
            f.prepare();assertNull(field(ownerClass,"migration").get(f.service));assertTrue(f.held(f.actor));
            f.append(FoodTransactionWal.Kind.OWNER_OPEN,UUID.randomUUID(),FoodTransactionJournalIndex.birthOwnerPayload());
            assertTrue(f.held(f.actor),"new boot's OPEN must not release original forced UUID");
            assertEquals(FoodTransactionJournalIndex.MigrationStage.PREPARED,f.index().migration(f.actor.getUuid()).stage());
        }
    }
    void nativeUnregisteredDecodingInstanceIsNotHeld()throws Exception{
        try(var f=new F()){
            f.prepare();var decoding=f.actor(f.world,f.actor.getUuid(),3);
            assertSame(f.actor,f.world.getEntity(decoding.getUuid()));assertFalse(f.held(decoding));
            assertTrue(f.held(f.actor));assertFalse(f.held(null));
        }
    }
    void wrongDimensionForeignUuidAndNonServerThreadAreNotHeld()throws Exception{
        try(var f=new F()){
            f.prepare();var entities=new EntityIndex<Entity>();var otherWorld=f.world(World.NETHER,entities);
            var other=f.actor(otherWorld,f.actor.getUuid(),3);entities.add(other);assertSame(other,otherWorld.getEntity(other.getUuid()));assertFalse(f.held(other));
            var peer=f.actor(f.world,UUID.randomUUID(),2);f.tracked.add(peer);assertFalse(f.held(peer));
            var answer=new CompletableFuture<Boolean>();var worker=new Thread(()->{try{answer.complete(f.held(f.actor));}catch(Exception e){answer.completeExceptionally(e);}});
            worker.start();worker.join(5000);assertFalse(worker.isAlive());assertFalse(answer.join());assertTrue(f.held(f.actor));
        }
    }
    void sealedRouteRemainsHeldThroughForcedMarkerRetirement()throws Exception{
        try(var f=new F()){
            f.sealMigration();assertTrue(f.held(f.actor),"route published, retirement not yet begun");
            var p=f.retirement();f.append(FoodTransactionWal.Kind.MIGRATION_MARKER_RETIRE_PREPARED,p.operationId(),p.encode());assertTrue(f.held(f.actor));
            f.retire(p);assertFalse(f.held(f.actor));
            assertEquals(FoodTransactionJournalIndex.MigrationStage.SEALED,f.index().migration(f.actor.getUuid()).stage());
            assertFalse(f.index().markerRetirement(f.plan.operationId()).active());
        }
    }
    void forcedTerminalDoesNotReleaseStillPublishedOriginalOwner()throws Exception{
        try(var f=new F()){
            f.sealMigration();var p=f.retirement();f.append(FoodTransactionWal.Kind.MIGRATION_MARKER_RETIRE_PREPARED,p.operationId(),p.encode());f.retire(p);
            assertFalse(f.held(f.actor));f.run();assertTrue(f.held(f.actor),"forced frame precedes final current-object recheck and owner release");
            field(ownerClass,"migration").set(f.service,null);assertFalse(f.held(f.actor));
            var type=ownerClass.getClassLoader().loadClass(ownerClass.getName()+"$MarkerRetirement");var c=type.getDeclaredConstructor(FoodResidentMarkerRetirementPlan.class);c.setAccessible(true);var run=c.newInstance(p);
            field(type,"original").set(run,new WeakReference<>(f.actor));field(ownerClass,"retirement").set(f.service,run);assertTrue(f.held(f.actor));
            field(ownerClass,"retirement").set(f.service,null);assertFalse(f.held(f.actor));
        }
    }
}
