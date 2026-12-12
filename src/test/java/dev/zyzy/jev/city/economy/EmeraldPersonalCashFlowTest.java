package dev.zyzy.jev.city.economy;

import java.util.*;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class EmeraldPersonalCashFlowTest {
    private void run(String method) throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldPersonalCashFlowChecks",method);
    }
    @Test void ownSettledTotalsRemainImmutableReadOnlyAndSurviveNormalNbt() throws Throwable {
        run("ownSettledTotalsRemainImmutableReadOnlyAndSurviveNormalNbt");
    }
    @Test void onlyTheActualPersonalSubjectGetsItsTotalsAndConfirmedNoHistoryIsZero() throws Throwable {
        run("onlyTheActualPersonalSubjectGetsItsTotalsAndConfirmedNoHistoryIsZero");
    }
    @Test void actualCashFlowChangesMatterButElapsedClockAloneDoesNot() throws Throwable {
        run("actualCashFlowChangesMatterButElapsedClockAloneDoesNot");
    }
    @Test void unreadableHistoryRejectionCannotBecomeZeroCashFlow() throws Throwable {
        run("unreadableHistoryRejectionCannotBecomeZeroCashFlow");
    }
}

class EmeraldPersonalCashFlowChecks {
    static void initializeRegistries(){SharedConstants.createGameVersion();Bootstrap.initialize();}
    private static void paid(EmeraldPaymentState state,UUID from,UUID to,int amount,long tick,boolean internal) {
        var payment=new EmeraldPaymentState.Payment(UUID.randomUUID(),from,to,amount,tick,internal);
        assertFalse(state.check(payment,tick));state.record(payment);
    }
    void ownSettledTotalsRemainImmutableReadOnlyAndSurviveNormalNbt() {
        var resident=UUID.randomUUID();var city=UUID.randomUUID();
        var account=EmeraldAccountRegistryState.Account.personal(city,resident,null);
        var worker=EmeraldAccountRegistryState.Account.personal(city,UUID.randomUUID(),null);
        var company=UUID.randomUUID();var state=new EmeraldPaymentState();
        paid(state,account.accountId(),company,4,100,false); // Real capital cash is an expense.
        paid(state,company,worker.accountId(),2,101,false); // Actual earned wage, worker's history only.
        paid(state,worker.accountId(),account.accountId(),3,102,false); // Settled purchase/sale cash.
        paid(state,account.accountId(),company,5,103,true); // Internal resource moves do not create income.
        var saved=state.writeNbt(new NbtCompound(),null);
        var restored=EmeraldPaymentState.fromNbt(saved.copy(),null);assertFalse(restored.isDirty());
        var flow=EmeraldPersonalCashFlow.facts(account,resident,()->restored);
        assertEquals(resident.toString(),flow.get("subjectResidentId"));assertEquals(account.accountId().toString(),flow.get("accountId"));
        assertEquals(3L,flow.get("income"));assertEquals(4L,flow.get("expense"));
        assertEquals("ordinary-payments-only",flow.get("history"));
        assertTrue(((String)flow.get("meaning")).contains("not profit, balance or future income"));
        var employee=EmeraldPersonalCashFlow.facts(worker,worker.residentId(),()->restored);
        assertEquals(2L,employee.get("income"));assertEquals(3L,employee.get("expense"));
        assertEquals(saved,restored.writeNbt(new NbtCompound(),null));assertFalse(restored.isDirty());
        assertThrows(UnsupportedOperationException.class,()->flow.put("income",9L));
        paid(restored,company,account.accountId(),1,104,false);
        assertEquals(4L,EmeraldPersonalCashFlow.facts(account,resident,()->restored).get("income"));
        assertEquals(3L,flow.get("income"),"the already sent snapshot cannot change after a later receipt");
    }
    void onlyTheActualPersonalSubjectGetsItsTotalsAndConfirmedNoHistoryIsZero() {
        var resident=UUID.randomUUID();var city=UUID.randomUUID();var account=EmeraldAccountRegistryState.Account.personal(city,resident,null);
        var absent=EmeraldPersonalCashFlow.facts(account,resident,()->null);
        assertEquals(0L,absent.get("income"));assertEquals(0L,absent.get("expense"));
        var history=new EmeraldPaymentState();paid(history,UUID.randomUUID(),UUID.randomUUID(),6,20,false);
        var saved=history.writeNbt(new NbtCompound(),null);
        assertEquals(absent,EmeraldPersonalCashFlow.facts(account,resident,()->history),"other accounts are not this person's history");
        assertEquals(saved,history.writeNbt(new NbtCompound(),null));
        for(var denied:List.of(EmeraldAccountRegistryState.Account.personal(city,UUID.randomUUID(),null),
                EmeraldAccountRegistryState.Account.enterprise(city,UUID.randomUUID(),new BlockPos(0,64,0),null))){
            assertEquals("enterprise-cash-flow-personal-subject",assertThrows(IllegalArgumentException.class,
                    ()->EmeraldPersonalCashFlow.facts(denied,resident,()->history)).getMessage());
            assertThrows(IllegalArgumentException.class,()->EmeraldPersonalCashFlow.observe(null,denied,resident),
                    "deny wrong ownership before world/history access");
        }
        assertThrows(IllegalArgumentException.class,()->EmeraldPersonalCashFlow.facts(null,resident,()->history));
    }
    void actualCashFlowChangesMatterButElapsedClockAloneDoesNot() {
        var resident=UUID.randomUUID();var account=EmeraldAccountRegistryState.Account.personal(UUID.randomUUID(),resident,null);
        var history=new EmeraldPaymentState();var initial=new LinkedHashMap<String,Object>();
        initial.putAll(EmeraldFoodObservationFixtures.timing(3,1,1,true,20));
        initial.put("ownCashFlow",EmeraldPersonalCashFlow.facts(account,resident,()->history));
        var inquiry=new LinkedHashMap<String,Object>();inquiry.put("ownCashFlow",initial.get("ownCashFlow"));
        inquiry.put("buyerFood",EmeraldEnterpriseMarket.buyerFood(resident,initial));
        var review=new EmeraldEnterpriseReview();var id=UUID.randomUUID();var choices=Map.of("WAIT","Wait");
        review.pause(id,1,100,initial,choices);
        var elapsed=new LinkedHashMap<>(initial);elapsed.putAll(EmeraldFoodObservationFixtures.timing(3,1,1,true,240));
        var elapsedInquiry=new LinkedHashMap<>(inquiry);elapsedInquiry.put("buyerFood",EmeraldEnterpriseMarket.buyerFood(resident,elapsed));
        assertFalse(review.due(id,1,1300,elapsed,choices));assertTrue(EmeraldEnterpriseInquiry.sameFacts(inquiry,elapsedInquiry));
        paid(history,UUID.randomUUID(),account.accountId(),2,1400,false);
        elapsed.put("ownCashFlow",EmeraldPersonalCashFlow.facts(account,resident,()->history));
        elapsedInquiry.put("ownCashFlow",elapsed.get("ownCashFlow"));
        assertTrue(review.due(id,1,1400,elapsed,choices));assertFalse(EmeraldEnterpriseInquiry.sameFacts(inquiry,elapsedInquiry));
        assertEquals(0L,((Map<?,?>)inquiry.get("ownCashFlow")).get("income"),"keep the original sent baseline");
    }
    void unreadableHistoryRejectionCannotBecomeZeroCashFlow() {
        var resident=UUID.randomUUID();var account=EmeraldAccountRegistryState.Account.personal(UUID.randomUUID(),resident,null);
        var failure=new IllegalStateException("economy-payment-history-unreadable");
        assertSame(failure,assertThrows(IllegalStateException.class,
                ()->EmeraldPersonalCashFlow.facts(account,resident,()->{throw failure;})));
        var reads=new java.util.concurrent.atomic.AtomicInteger();
        assertThrows(IllegalArgumentException.class,()->EmeraldPersonalCashFlow.facts(account,UUID.randomUUID(),()->{reads.incrementAndGet();throw failure;}));
        assertEquals(0,reads.get(),"wrong actor must be rejected before the existing history lookup");
    }
}
