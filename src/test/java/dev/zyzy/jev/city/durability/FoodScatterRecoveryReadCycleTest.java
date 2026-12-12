package dev.zyzy.jev.city.durability;

import java.lang.reflect.*;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.IntConsumer;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;
import net.minecraft.util.math.ChunkPos;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FoodScatterRecoveryReadCycleTest {
    private void run(String name)throws Throwable{MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodScatterRecoveryReadCycleChecks",name);}
    @Test void initialCutCompetitionRereadsBothWorkersAndUsesNewBytes()throws Throwable{run("initialCutCompetitionRereadsBothWorkersAndUsesNewBytes");}
    @Test void pendingWriteCompetitionUsesBoundedFreshRead()throws Throwable{run("pendingWriteCompetitionUsesBoundedFreshRead");}
    @Test void headerChangeRediscoversAndReadsAdditionalAllocatedChunk()throws Throwable{run("headerChangeRediscoversAndReadsAdditionalAllocatedChunk");}
    @Test void lateVerificationDiscardsOldResultAndRereadsWholeStorage()throws Throwable{run("lateVerificationDiscardsOldResultAndRereadsWholeStorage");}
    @Test void initialAndLateCompetitionSpendOneSharedBudget()throws Throwable{run("initialAndLateCompetitionSpendOneSharedBudget");}
    @Test void repeatedCompetitionFailsAfterExactlyThreeAttempts()throws Throwable{run("repeatedCompetitionFailsAfterExactlyThreeAttempts");}
    @Test void changedOriginalWorkerSessionCannotRetryIntoNewAuthority()throws Throwable{run("changedOriginalWorkerSessionCannotRetryIntoNewAuthority");}
    @Test void simultaneousIoFailureIsNotHiddenByOtherWorkersTransientFailure()throws Throwable{run("simultaneousIoFailureIsNotHiddenByOtherWorkersTransientFailure");}
    @Test void lateVerifyIoFailureIsNotHiddenByOtherWorkersChangedCut()throws Throwable{run("lateVerifyIoFailureIsNotHiddenByOtherWorkersChangedCut");}
    @Test void freshlyRereadIllegalChildImageIsRejectedWithoutFurtherRetry()throws Throwable{run("freshlyRereadIllegalChildImageIsRejectedWithoutFurtherRetry");}
}

/** Reuses actual MC/NBT/header fixture, with controlled original-worker futures.
 * Read/cut races are interface-contract tests, never native write/force evidence. */
class FoodScatterRecoveryReadCycleChecks {
    static void initializeRegistries(){FoodScatterRecoveryReadsChecks.initializeRegistries();}
    private static Field field(Class<?> type,String name)throws Exception{var f=type.getDeclaredField(name);f.setAccessible(true);return f;}
    private static Object call(Object object,String name,Class<?>[] types,Object...args)throws Exception{
        var m=object.getClass().getDeclaredMethod(name,types);m.setAccessible(true);
        try{return m.invoke(object,args);}catch(InvocationTargetException e){if(e.getCause() instanceof RuntimeException r)throw r;if(e.getCause() instanceof Error r)throw r;throw e;}
    }
    private static Throwable failure(CompletionStage<?> stage){var e=assertThrows(CompletionException.class,()->stage.toCompletableFuture().join());Throwable cause=e;while(cause.getCause()!=null)cause=cause.getCause();return cause;}
    private static final class Worker implements FoodScatterNativeReadAccess {
        final FoodScatterNativeReadAccess original;
        int reads,verifies;
        boolean pendingFirst,ioFirst,newSessionOnRetry,ioVerifyNext;
        final UUID changedSession=UUID.randomUUID();
        IntConsumer afterRead=ignored->{};
        Worker(FoodScatterNativeReadAccess original){this.original=original;}
        public String jev$legacyDimension(){return original.jev$legacyDimension();}
        public String jev$legacyStorageType(){return original.jev$legacyStorageType();}
        public CompletableFuture<Batch> jev$legacyReadPersisted(List<ChunkPos> positions){throw new AssertionError("must use scatter's original-worker codec");}
        public CompletableFuture<Batch> jev$scatterReadPersisted(List<ChunkPos> positions){
            int number=++reads;
            if(pendingFirst&&number==1)return CompletableFuture.failedFuture(new IllegalStateException("legacy-native-pending-writes"));
            if(ioFirst&&number==1)return CompletableFuture.failedFuture(new java.io.IOException("actual-controlled-io-failure"));
            return original.jev$scatterReadPersisted(positions).thenApply(batch->{
                afterRead.accept(number);
                return newSessionOnRetry&&number>1?new Batch(changedSession,batch.writeGeneration(),batch.chunks()):batch;
            });
        }
        public CompletableFuture<Void> jev$legacyVerifyCut(UUID session,long generation){
            verifies++;
            if(ioVerifyNext){ioVerifyNext=false;return CompletableFuture.failedFuture(new java.io.IOException("actual-controlled-late-io-failure"));}
            // The shared fixture enforces real session/generation equality but
            // labels its controlled failure differently from the native Mixin.
            return original.jev$legacyVerifyCut(session,generation).handle((value,error)->{
                if(error!=null){Throwable cause=error;while(cause.getCause()!=null)cause=cause.getCause();
                    if("controlled-original-worker-cut-changed".equals(cause.getMessage()))throw new CompletionException(new IllegalStateException("legacy-native-read-cut-changed"));
                    throw new CompletionException(cause);
                }return value;
            });
        }
        void writeGeneration()throws Exception{var f=field(original.getClass(),"generation");f.setLong(original,f.getLong(original)+1);}
        @SuppressWarnings("unchecked") Map<ChunkPos,byte[]> disk()throws Exception{return(Map<ChunkPos,byte[]>)field(original.getClass(),"disk").get(original);}
    }
    private static final class F implements AutoCloseable {
        final Object fixture;final Path region,entities;final FoodSourceScatterPlan plan;final FoodScatterGroupProjection.Scope scope;
        final Worker chunks,items;
        F()throws Exception{
            var type=Class.forName("dev.zyzy.jev.city.durability.FoodScatterRecoveryReadsChecks$Fixture");var c=type.getDeclaredConstructor();c.setAccessible(true);fixture=c.newInstance();
            region=(Path)field(type,"region").get(fixture);entities=(Path)field(type,"entities").get(fixture);
            plan=(FoodSourceScatterPlan)field(type,"plan").get(fixture);scope=(FoodScatterGroupProjection.Scope)field(type,"scope").get(fixture);
            chunks=new Worker((FoodScatterNativeReadAccess)field(type,"chunks").get(fixture));items=new Worker((FoodScatterNativeReadAccess)field(type,"items").get(fixture));
        }
        FoodScatterRecoveryReads.ReadCycle cycle(){return FoodScatterRecoveryReads.beginCycle(region,entities,plan,scope,chunks,items);}
        void newItemOuterBytes()throws Exception{
            var pos=new ChunkPos(0,0);var raw=FoodSaveAdmissionBridge.decode(items.disk().get(pos));raw.putString("native-outer-save","fresh-legitimate-write");items.disk().put(pos,FoodSaveAdmissionBridge.encodeNative(raw));items.writeGeneration();
        }
        void extraHeader()throws Exception{
            call(fixture,"allocateEntityHeaders",new Class<?>[]{int[].class},(Object)new int[]{1});
            var raw=new NbtCompound();raw.putIntArray("Position",new int[]{1,0});raw.put("Entities",new NbtList());items.disk().put(new ChunkPos(1,0),FoodSaveAdmissionBridge.encodeNative(raw));
        }
        void corruptChild()throws Exception{
            var pos=new ChunkPos(0,0);var raw=FoodSaveAdmissionBridge.decode(items.disk().get(pos));raw.getList("Entities",10).getCompound(0).getCompound("Item").putInt("count",6);
            items.disk().put(pos,FoodSaveAdmissionBridge.encodeNative(raw));items.writeGeneration();
        }
        void action(RunnableWithException task){try{task.run();}catch(Exception e){throw new CompletionException(e);}}
        public void close()throws Exception{call(fixture,"close",new Class<?>[0]);}
    }
    @FunctionalInterface private interface RunnableWithException{void run()throws Exception;}
    void initialCutCompetitionRereadsBothWorkersAndUsesNewBytes()throws Exception{
        try(var f=new F()){
            var old=f.items.disk().get(new ChunkPos(0,0)).clone();f.chunks.afterRead=n->{if(n==1)f.action(()->{f.chunks.writeGeneration();f.newItemOuterBytes();});};
            var cycle=f.cycle();var result=cycle.read().toCompletableFuture().join();
            assertEquals(2,cycle.attempts());assertEquals(2,f.chunks.reads);assertEquals(2,f.items.reads);
            var actual=result.snapshots().get(f.plan.child(1).route()).raw();assertFalse(Arrays.equals(old,actual));assertArrayEquals(f.items.disk().get(new ChunkPos(0,0)),actual);
            assertEquals("fresh-legitimate-write",FoodSaveAdmissionBridge.decode(actual).getString("native-outer-save"));
            assertSame(result,cycle.verify(result).toCompletableFuture().join());
        }
    }
    void pendingWriteCompetitionUsesBoundedFreshRead()throws Exception{
        try(var f=new F()){f.chunks.pendingFirst=true;var cycle=f.cycle();var result=cycle.read().toCompletableFuture().join();assertEquals(2,cycle.attempts());assertEquals(2,f.chunks.reads);assertEquals(2,f.items.reads);assertEquals(Set.of(1),result.persistedOrdinals());}
    }
    void headerChangeRediscoversAndReadsAdditionalAllocatedChunk()throws Exception{
        try(var f=new F()){
            f.chunks.afterRead=n->{if(n==1)f.action(f::extraHeader);};var cycle=f.cycle();var result=cycle.read().toCompletableFuture().join();
            assertEquals(2,cycle.attempts());assertEquals(2,f.chunks.reads);assertEquals(2,f.items.reads);
            assertTrue(((List<?>)field(f.items.original.getClass(),"requested").get(f.items.original)).contains(new ChunkPos(1,0)));
            assertEquals(Set.of(1),result.persistedOrdinals());
        }
    }
    void lateVerificationDiscardsOldResultAndRereadsWholeStorage()throws Exception{
        try(var f=new F()){
            var cycle=f.cycle();var old=cycle.read().toCompletableFuture().join();byte[] prior=old.snapshots().get(f.plan.child(1).route()).raw();f.newItemOuterBytes();
            var fresh=cycle.verify(old).toCompletableFuture().join();assertNotSame(old,fresh);assertEquals(2,cycle.attempts());assertEquals(2,f.chunks.reads);assertEquals(2,f.items.reads);
            assertArrayEquals(prior,old.snapshots().get(f.plan.child(1).route()).raw(),"old rejected result remains immutable");
            assertArrayEquals(f.items.disk().get(new ChunkPos(0,0)),fresh.snapshots().get(f.plan.child(1).route()).raw());
            assertFalse(Arrays.equals(prior,fresh.snapshots().get(f.plan.child(1).route()).raw()));
        }
    }
    void initialAndLateCompetitionSpendOneSharedBudget()throws Exception{
        try(var f=new F()){
            f.chunks.afterRead=n->{if(n==1||n==3)f.action(f.chunks::writeGeneration);};var cycle=f.cycle();var old=cycle.read().toCompletableFuture().join();assertEquals(2,cycle.attempts());
            f.items.writeGeneration();assertEquals("legacy-native-read-cut-changed",failure(cycle.verify(old)).getMessage());
            assertEquals(3,cycle.attempts());assertEquals(3,f.chunks.reads);assertEquals(3,f.items.reads);
        }
    }
    void repeatedCompetitionFailsAfterExactlyThreeAttempts()throws Exception{
        try(var f=new F()){f.chunks.afterRead=n->f.action(f.chunks::writeGeneration);var cycle=f.cycle();assertEquals("legacy-native-read-cut-changed",failure(cycle.read()).getMessage());assertEquals(3,cycle.attempts());assertEquals(3,f.chunks.reads);assertEquals(3,f.items.reads);}
    }
    void changedOriginalWorkerSessionCannotRetryIntoNewAuthority()throws Exception{
        try(var f=new F()){f.items.newSessionOnRetry=true;f.chunks.afterRead=n->{if(n==1)f.action(f.chunks::writeGeneration);};var cycle=f.cycle();assertEquals("SCATTER_NATIVE_READ_worker-session-changed",failure(cycle.read()).getMessage());assertEquals(2,cycle.attempts());}
    }
    void simultaneousIoFailureIsNotHiddenByOtherWorkersTransientFailure()throws Exception{
        try(var f=new F()){f.chunks.pendingFirst=true;f.items.ioFirst=true;var cycle=f.cycle();assertInstanceOf(java.io.IOException.class,failure(cycle.read()));assertEquals(1,cycle.attempts());assertEquals(1,f.chunks.reads);assertEquals(1,f.items.reads);}
    }
    void freshlyRereadIllegalChildImageIsRejectedWithoutFurtherRetry()throws Exception{
        try(var f=new F()){f.chunks.afterRead=n->{if(n==1)f.action(()->{f.chunks.writeGeneration();f.corruptChild();});};var cycle=f.cycle();var cause=failure(cycle.read());assertFalse("legacy-native-read-cut-changed".equals(cause.getMessage()));assertEquals(2,cycle.attempts());assertEquals(2,f.chunks.reads);assertEquals(2,f.items.reads);}
    }
    void lateVerifyIoFailureIsNotHiddenByOtherWorkersChangedCut()throws Exception{
        try(var f=new F()){var cycle=f.cycle();var old=cycle.read().toCompletableFuture().join();f.chunks.writeGeneration();f.items.ioVerifyNext=true;
            assertInstanceOf(java.io.IOException.class,failure(cycle.verify(old)));assertEquals(1,cycle.attempts());assertEquals(1,f.chunks.reads);assertEquals(1,f.items.reads);
        }
    }
}
