package dev.zyzy.jev.city.durability;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

/** Real temporary WAL writes and deterministic queue gates, not game IO. */
class FoodScatterWalReservationTest {
    @TempDir Path directory;
    static <T>T await(CompletionStage<T> stage)throws Exception{return stage.toCompletableFuture().get(5,TimeUnit.SECONDS);}
    static void close(FoodTransactionWal w)throws Exception{w.close();await(w.closed());}
    static FoodTransactionWal.Event event(){return FoodTransactionWal.Event.capture(FoodTransactionWal.Kind.SCATTER_PLAN_PART,UUID.randomUUID(),null,new byte[]{0,1,2,3});}
    @Test void exactForcedWireBytesDebitReservationAndCancellationCannotRefund()throws Exception{
        var file=directory.resolve("debit.wal");var w=new FoodTransactionWal(file);long header,finalBytes;UUID op=UUID.randomUUID();
        try{await(w.ready());header=w.snapshot().bytes();var r=w.reserve(op);assertSame(r,w.reserve(op));var f=await(w.append(event(),r));finalBytes=w.snapshot().bytes();assertEquals(1,f.sequence());assertEquals(FoodTransactionWal.SCATTER_RESERVED_BYTES-(finalBytes-header),w.budgetSnapshot().remainingBytes());assertEquals(511,w.budgetSnapshot().remainingRecords());assertEquals(0,w.budgetSnapshot().pendingBytes());assertEquals(0,w.budgetSnapshot().pendingRecords());w.releaseReservation(r);assertNull(w.budgetSnapshot().operationId());}finally{close(w);}
        assertEquals(finalBytes,Files.size(file));var reopened=new FoodTransactionWal(file);try{var loaded=await(reopened.ready());assertEquals(1,loaded.frames().size());var r=reopened.reserve(op);assertEquals(FoodTransactionWal.SCATTER_RESERVED_BYTES,reopened.budgetSnapshot().remainingBytes());reopened.releaseReservation(r);}finally{close(reopened);}
    }
    @Test void ordinaryAppendDoesNotConsumeClaimAndForeignTokensCannotAppendOrRelease()throws Exception{
        var one=new FoodTransactionWal(directory.resolve("one.wal"));var two=new FoodTransactionWal(directory.resolve("two.wal"));try{await(one.ready());await(two.ready());var r=one.reserve(UUID.randomUUID());await(one.append(event()));assertEquals(FoodTransactionWal.SCATTER_RESERVED_BYTES,one.budgetSnapshot().remainingBytes());assertThrows(IllegalStateException.class,()->one.reserve(UUID.randomUUID()));assertThrows(IllegalArgumentException.class,()->two.releaseReservation(r));assertThrows(ExecutionException.class,()->await(two.append(event(),r)));assertEquals(0,two.snapshot().sequence());one.releaseReservation(r);assertThrows(IllegalArgumentException.class,()->one.releaseReservation(r));assertThrows(ExecutionException.class,()->await(one.append(event(),r)));}finally{close(one);close(two);}
    }
    @Test void pendingClaimCannotBeReleasedBeforeActualForceAndCallerFutureCancellationDoesNotCancelWriter()throws Exception{
        var entered=new CountDownLatch(1);var release=new CountDownLatch(1);var w=new FoodTransactionWal(directory.resolve("pending.wal"),new FoodTransactionWal.IoFaults(){public void beforeAppend(long ordinal)throws IOException{entered.countDown();try{if(!release.await(5,TimeUnit.SECONDS))throw new IOException("test-gate-timeout");}catch(InterruptedException e){throw new IOException(e);}}});
        try{await(w.ready());var r=w.reserve(UUID.randomUUID());var stage=w.append(event(),r);assertTrue(entered.await(5,TimeUnit.SECONDS));assertEquals(1,w.budgetSnapshot().pendingRecords());assertThrows(IllegalStateException.class,()->w.releaseReservation(r));var callerCopy=stage.toCompletableFuture();assertTrue(callerCopy.cancel(false));release.countDown();await(stage);assertEquals(1,w.snapshot().sequence());assertEquals(511,w.budgetSnapshot().remainingRecords());assertEquals(0,w.budgetSnapshot().pendingRecords());w.releaseReservation(r);}finally{release.countDown();close(w);}
    }
    @Test void failedForceRetainsUnknownDurableFailureButDoesNotLeakQueueBudget()throws Exception{
        var w=new FoodTransactionWal(directory.resolve("failed.wal"),new FoodTransactionWal.IoFaults(){public void beforeForce(long ordinal)throws IOException{if(ordinal>0)throw new IOException("actual-force-fault");}});try{await(w.ready());var r=w.reserve(UUID.randomUUID());assertThrows(ExecutionException.class,()->await(w.append(event(),r)));assertEquals("failed",w.snapshot().status());assertEquals(0,w.budgetSnapshot().pendingBytes());assertEquals(0,w.budgetSnapshot().pendingRecords());assertEquals(FoodTransactionWal.SCATTER_RESERVED_BYTES,w.budgetSnapshot().remainingBytes());assertThrows(IllegalStateException.class,()->w.reserve(UUID.randomUUID()));assertThrows(ExecutionException.class,()->await(w.append(event(),r)));}finally{close(w);}
    }
    @Test void reservationProtectsRemainingRecordCapacityFromOrdinaryAppend()throws Exception{
        var w=new FoodTransactionWal(directory.resolve("capacity.wal"));try{await(w.ready());
            // Published durable capacity is the admission input. Alter only this
            // immutable diagnostic in a test to avoid 65k fsyncs; writer remains
            // real and this test makes no reopen/capacity-on-disk claim.
            var field=FoodTransactionWal.class.getDeclaredField("published");field.setAccessible(true);
            @SuppressWarnings("unchecked")var published=(java.util.concurrent.atomic.AtomicReference<FoodTransactionWal.Snapshot>)field.get(w);
            var original=w.snapshot();published.set(new FoodTransactionWal.Snapshot(original.journalId(),FoodTransactionWal.MAX_RECORDS-512,original.headHash(),original.bytes(),0,"ready","none"));
            var r=w.reserve(UUID.randomUUID());assertThrows(ExecutionException.class,()->await(w.append(event())));assertEquals(0,w.budgetSnapshot().pendingRecords());published.set(new FoodTransactionWal.Snapshot(original.journalId(),FoodTransactionWal.MAX_RECORDS-511,original.headHash(),original.bytes(),0,"ready","none"));w.releaseReservation(r);assertThrows(IllegalStateException.class,()->w.reserve(UUID.randomUUID()));published.set(original);
        }finally{close(w);}
    }
}
