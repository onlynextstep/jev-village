package dev.zyzy.jev.city.economy;

import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.BuiltinRegistries;
import net.minecraft.registry.RegistryWrapper;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class EmeraldPaymentStateTest {
    private void run(String method) throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldPaymentStateChecks", method);
    }
    @Test void normalSaveReloadKeepsDuplicateProtectionAndLifetimeIncomeExpense() throws Throwable {
        run("normalSaveReloadKeepsDuplicateProtectionAndLifetimeIncomeExpense");
    }
    @Test void conflictingOrExpiredRequestsAreRejectedWithoutChangingTotals() throws Throwable {
        run("conflictingOrExpiredRequestsAreRejectedWithoutChangingTotals");
    }
    @Test void fullUnexpiredHistoryPreservesOldDuplicateAndRecoversCapacityAfterExpiry() throws Throwable {
        run("fullUnexpiredHistoryPreservesOldDuplicateAndRecoversCapacityAfterExpiry");
    }
    @Test void privateSavingsMovementIsNotIncomeOrExpense() throws Throwable { run("privateSavingsMovementIsNotIncomeOrExpense"); }
}

class EmeraldPaymentStateChecks {
    private static RegistryWrapper.WrapperLookup lookup;
    static void initializeRegistries() {
        SharedConstants.createGameVersion(); Bootstrap.initialize(); lookup = BuiltinRegistries.createWrapperLookup();
    }
    private EmeraldPaymentState.Payment payment(UUID source, UUID target, int amount, long tick) {
        return new EmeraldPaymentState.Payment(UUID.randomUUID(), source, target, amount, tick);
    }
    void privateSavingsMovementIsNotIncomeOrExpense() {
        UUID wallet = UUID.randomUUID(), savings = UUID.randomUUID();
        var state = new EmeraldPaymentState();
        var deposit = new EmeraldPaymentState.Payment(UUID.randomUUID(), wallet, savings, 6, 100, true);
        assertFalse(state.check(deposit, 100)); state.record(deposit);
        var reloaded = EmeraldPaymentState.fromNbt(state.writeNbt(new NbtCompound(), lookup), lookup);
        assertTrue(reloaded.check(deposit, 100));
        assertEquals(new EmeraldPaymentState.Totals(0, 0), reloaded.totals(wallet));
        assertEquals(new EmeraldPaymentState.Totals(0, 0), reloaded.totals(savings));
    }
    void normalSaveReloadKeepsDuplicateProtectionAndLifetimeIncomeExpense() {
        UUID alice = UUID.randomUUID(), bob = UUID.randomUUID();
        var state = new EmeraldPaymentState();
        var paid = payment(alice, bob, 3, 100); var returned = payment(bob, alice, 1, 110);
        assertFalse(state.check(paid, 101)); state.record(paid);
        assertFalse(state.check(returned, 111)); state.record(returned);
        NbtCompound saved = state.writeNbt(new NbtCompound(), lookup);
        var reloaded = EmeraldPaymentState.fromNbt(saved.copy(), lookup);
        assertTrue(reloaded.check(paid, 112)); assertTrue(reloaded.check(returned, 112));
        assertEquals(new EmeraldPaymentState.Totals(1, 3), reloaded.totals(alice));
        assertEquals(new EmeraldPaymentState.Totals(3, 1), reloaded.totals(bob));
        var followUp = payment(alice, bob, 2, 120);
        assertFalse(reloaded.check(followUp, 120)); reloaded.record(followUp);
        assertEquals(new EmeraldPaymentState.Totals(1, 5), reloaded.totals(alice));
        assertEquals(new EmeraldPaymentState.Totals(5, 1), reloaded.totals(bob));
    }
    void conflictingOrExpiredRequestsAreRejectedWithoutChangingTotals() {
        UUID alice = UUID.randomUUID(), bob = UUID.randomUUID();
        var state = new EmeraldPaymentState(); var paid = payment(alice, bob, 3, 100);
        assertFalse(state.check(paid, 100)); state.record(paid);
        var conflicting = new EmeraldPaymentState.Payment(paid.requestId(), alice, bob, 4, 100);
        assertEquals("economy-request-id-conflict", assertThrows(IllegalArgumentException.class,
                () -> state.check(conflicting, 101)).getMessage());
        var stale = payment(alice, bob, 1, 100);
        assertEquals("economy-request-expired", assertThrows(IllegalArgumentException.class,
                () -> state.check(stale, 301)).getMessage());
        var future = payment(alice, bob, 1, 103);
        assertThrows(IllegalArgumentException.class, () -> state.check(future, 102));
        assertTrue(state.check(paid, 300));
        assertEquals(new EmeraldPaymentState.Totals(0, 3), state.totals(alice));
        assertEquals(new EmeraldPaymentState.Totals(3, 0), state.totals(bob));
    }
    void fullUnexpiredHistoryPreservesOldDuplicateAndRecoversCapacityAfterExpiry() {
        UUID alice = UUID.randomUUID(), bob = UUID.randomUUID();
        var state = new EmeraldPaymentState(); var first = payment(alice, bob, 1, 100);
        assertFalse(state.check(first, 100)); state.record(first);
        for (int index = 1; index < EmeraldPaymentState.MAX_RECENT; index++) {
            var next = payment(alice, bob, 1, 100);
            assertFalse(state.check(next, 100)); state.record(next);
        }
        var blocked = payment(alice, bob, 1, 100);
        assertEquals("economy-payments-busy", assertThrows(IllegalStateException.class,
                () -> state.check(blocked, 300)).getMessage());
        assertTrue(state.check(first, 300));
        assertEquals(EmeraldPaymentState.MAX_RECENT, state.totals(alice).expense());
        var fresh = payment(alice, bob, 2, 301);
        assertFalse(state.check(fresh, 301)); state.record(fresh);
        assertEquals(EmeraldPaymentState.MAX_RECENT + 2L, state.totals(alice).expense());
        assertEquals(EmeraldPaymentState.MAX_RECENT + 2L, state.totals(bob).income());
        assertEquals("economy-request-expired", assertThrows(IllegalArgumentException.class,
                () -> state.check(first, 301)).getMessage());
        var reloaded = EmeraldPaymentState.fromNbt(state.writeNbt(new NbtCompound(), lookup), lookup);
        assertTrue(reloaded.check(fresh, 301));
        assertEquals(state.totals(alice), reloaded.totals(alice));
    }
}
