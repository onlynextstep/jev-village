package dev.zyzy.jev.city.economy;

import org.junit.jupiter.api.Test;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.util.math.BlockPos;
import java.util.List;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class EmeraldWealthTest {
    private void run(String name) throws Throwable { EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldWealthChecks", name); }
    @Test void knownFiveZeroThirteenAreEighteenAndReferenceGroupIsNotAdditionalCash() throws Throwable { run("knownFiveZeroThirteenAreEighteenAndReferenceGroupIsNotAdditionalCash"); }
    @Test void unknownIsNotZeroAndDoesNotEnterCashRanking() throws Throwable { run("unknownIsNotZeroAndDoesNotEnterCashRanking"); }
    @Test void duplicatePhysicalOwnerClaimsAreBothConflictsRegardlessOfInputOrder() throws Throwable { run("duplicatePhysicalOwnerClaimsAreBothConflictsRegardlessOfInputOrder"); }
    @Test void oneCustodyAtTwoPhysicalAddressesCannotDoubleCount() throws Throwable { run("oneCustodyAtTwoPhysicalAddressesCannotDoubleCount"); }
    @Test void repeatedAccountWithContradictingObservationsCannotChooseAConvenientBalance() throws Throwable { run("repeatedAccountWithContradictingObservationsCannotChooseAConvenientBalance"); }
    @Test void differentTicksOrScopesCannotPretendToBeOneSynchronousWealthObservation() throws Throwable { run("differentTicksOrScopesCannotPretendToBeOneSynchronousWealthObservation"); }
}

class EmeraldWealthChecks {
    static void initializeRegistries() { SharedConstants.createGameVersion(); Bootstrap.initialize(); }
    private static final UUID SCOPE = new UUID(1,2), CITY = new UUID(3,4);
    private EmeraldAccountRegistryState.Account personal(long id) {
        var resident = new UUID(id,id+1);
        return new EmeraldAccountRegistryState.Account(new UUID(100,id), EmeraldAccountRegistryState.Kind.PERSONAL, CITY, resident,
                new UUID(200,id), new UUID(300,id), "minecraft:overworld", resident, null, null);
    }
    private EmeraldAccountRegistryState.Account treasury() {
        return new EmeraldAccountRegistryState.Account(new UUID(100,3), EmeraldAccountRegistryState.Kind.TREASURY, CITY, CITY,
                new UUID(200,3), new UUID(300,3), "minecraft:overworld", null, new BlockPos(2,-60,0), null);
    }
    private EmeraldAccountService.Observation observed(EmeraldAccountRegistryState.Account account, Long amount) {
        return new EmeraldAccountService.Observation(SCOPE, account, amount==null?"unknown":"known", amount==null?"unloaded":"none",
                amount, 40, "unverified", false, "nitwit", List.of());
    }
    void knownFiveZeroThirteenAreEighteenAndReferenceGroupIsNotAdditionalCash() {
        var a=observed(personal(1),5L); var b=observed(personal(2),0L); var t=observed(treasury(),13L);
        var city=EmeraldAccountService.aggregate(List.of(a,b,t));
        assertEquals(18L,city.total()); assertEquals(18,city.knownSubtotal()); assertTrue(city.complete());
        assertEquals(3,city.knownAccounts()); assertEquals(0,city.unknownAccounts()); assertEquals(List.of(t,a,b),city.ranking());
        var group=EmeraldAccountService.aggregate(List.of(a,a,b));
        assertEquals(5L,group.total()); assertEquals(2,group.knownAccounts()); assertEquals(18L,city.total());
    }
    void unknownIsNotZeroAndDoesNotEnterCashRanking() {
        var a=observed(personal(1),5L); var unknown=observed(treasury(),null); var zero=observed(personal(2),0L);
        var wealth=EmeraldAccountService.aggregate(List.of(a,unknown,zero));
        assertNull(wealth.total()); assertEquals(5,wealth.knownSubtotal()); assertFalse(wealth.complete());
        assertEquals(2,wealth.knownAccounts()); assertEquals(1,wealth.unknownAccounts());
        assertEquals(List.of(a,zero),wealth.ranking()); assertEquals(List.of(unknown),wealth.unknown());
    }
    void duplicatePhysicalOwnerClaimsAreBothConflictsRegardlessOfInputOrder() {
        var first=personal(1); var second=new EmeraldAccountRegistryState.Account(new UUID(999,1),first.kind(),first.cityId(),first.ownerId(),
                new UUID(999,2),new UUID(999,3),first.dimension(),first.residentId(),null,null);
        var a=observed(first,5L); var b=observed(second,5L);
        for(var observations:List.of(List.of(a,b),List.of(b,a))) {
            var wealth=EmeraldAccountService.aggregate(observations); assertNull(wealth.total());
            assertEquals(0,wealth.knownSubtotal()); assertEquals(0,wealth.knownAccounts()); assertEquals(2,wealth.unknownAccounts());
            assertTrue(wealth.unknown().stream().allMatch(o->o.emeraldCount()==null&&o.reason().equals("ownership-conflict")));
        }
    }
    void oneCustodyAtTwoPhysicalAddressesCannotDoubleCount() {
        var first=personal(1); var another=personal(2);
        var second=new EmeraldAccountRegistryState.Account(another.accountId(),another.kind(),another.cityId(),another.ownerId(),
                first.custodyId(),another.registrationId(),another.dimension(),another.residentId(),null,null);
        var wealth=EmeraldAccountService.aggregate(List.of(observed(first,5L),observed(second,13L)));
        assertNull(wealth.total()); assertEquals(0,wealth.knownSubtotal()); assertEquals(2,wealth.unknownAccounts());
    }
    void repeatedAccountWithContradictingObservationsCannotChooseAConvenientBalance() {
        var account=personal(1); var known=observed(account,5L); var unknown=observed(account,null);
        for(var observations:List.of(List.of(known,unknown),List.of(unknown,known))) {
            var wealth=EmeraldAccountService.aggregate(observations);
            assertNull(wealth.total()); assertEquals(0,wealth.knownAccounts()); assertEquals(1,wealth.unknownAccounts());
        }
    }
    void differentTicksOrScopesCannotPretendToBeOneSynchronousWealthObservation() {
        var a=observed(personal(1),5L); var b=observed(personal(2),0L);
        var future=new EmeraldAccountService.Observation(SCOPE,b.account(),"known","none",0L,41,"unverified",false,"nitwit",List.of());
        var otherMap=new EmeraldAccountService.Observation(new UUID(7,8),b.account(),"known","none",0L,40,"unverified",false,"nitwit",List.of());
        for(var incompatible:List.of(future,otherMap)) {
            assertThrows(IllegalArgumentException.class,()->EmeraldAccountService.aggregate(List.of(a,incompatible)));
        }
    }
}
