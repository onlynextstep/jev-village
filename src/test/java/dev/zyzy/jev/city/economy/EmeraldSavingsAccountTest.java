package dev.zyzy.jev.city.economy;

import dev.zyzy.jev.city.CityRegistryState;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class EmeraldSavingsAccountTest {
    private void run(String name) throws Throwable { EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldSavingsAccountChecks", name); }
    @Test void savingsReloadKeepsOwnerAndOldRegistryCanUpgrade() throws Throwable { run("savingsReloadKeepsOwnerAndOldRegistryCanUpgrade"); }
    @Test void oneResidentHasOneSavingsAndSameBarrelCannotHaveTwoOwnersOrRoles() throws Throwable { run("oneResidentHasOneSavingsAndSameBarrelCannotHaveTwoOwnersOrRoles"); }
    @Test void savingsCountsActualCoinsOnceAndConflictingTreasuryIsUnknown() throws Throwable { run("savingsCountsActualCoinsOnceAndConflictingTreasuryIsUnknown"); }
    @Test void savingsRequiresLivingCitizenAndPrivatePermittedPosition() throws Throwable { run("savingsRequiresLivingCitizenAndPrivatePermittedPosition"); }
    @Test void failedCustodyInstallationDoesNotClaimSavingsBarrel() throws Throwable { run("failedCustodyInstallationDoesNotClaimSavingsBarrel"); }
}

class EmeraldSavingsAccountChecks {
    static void initializeRegistries() { SharedConstants.createGameVersion(); Bootstrap.initialize(); }
    private static final UUID SCOPE = new UUID(1, 2), CITY = new UUID(3, 4), OWNER = new UUID(5, 6), OTHER = new UUID(7, 8);
    private static final BlockPos POS = new BlockPos(2, -60, 0);
    private EmeraldAccountRegistryState.Account savings() { return EmeraldAccountRegistryState.Account.savings(CITY, OWNER, POS, null); }
    private NbtCompound saved(EmeraldAccountRegistryState state) { return state.writeNbt(new NbtCompound(), null); }
    void failedCustodyInstallationDoesNotClaimSavingsBarrel() {
        var registry = new EmeraldAccountRegistryState(SCOPE);
        var wallet = EmeraldAccountRegistryState.Account.personal(CITY, OWNER, null); registry.register(wallet);
        var before = saved(registry); var rejected = savings();
        assertThrows(IllegalStateException.class, () -> registry.register(rejected, () -> { throw new IllegalStateException("native install rejected"); }));
        assertEquals(before, saved(registry)); assertNull(registry.savings(OWNER));
        var accepted = savings(); registry.register(accepted, () -> {});
        assertEquals(accepted, registry.savings(OWNER)); assertEquals(wallet, registry.personal(OWNER));
    }
    void savingsReloadKeepsOwnerAndOldRegistryCanUpgrade() {
        var registry = new EmeraldAccountRegistryState(SCOPE);
        var personal = EmeraldAccountRegistryState.Account.personal(CITY, OWNER, null);
        registry.register(personal);
        var legacy = saved(registry); legacy.putInt("schema", 1);
        var upgraded = EmeraldAccountRegistryState.fromNbt(legacy, null);
        assertTrue(upgraded.writable()); assertEquals(personal, upgraded.personal(OWNER));
        var savings = savings(); upgraded.register(savings);
        var restored = EmeraldAccountRegistryState.fromNbt(saved(upgraded), null);
        assertEquals(EmeraldAccountRegistryState.SCHEMA, saved(restored).getInt("schema"));
        assertEquals(savings, restored.savings(OWNER)); assertNull(restored.savings(OWNER).residentId());
        assertEquals(OWNER, restored.savings(OWNER).ownerId()); assertEquals(personal, restored.personal(OWNER));
        assertEquals(EmeraldCustodyStamp.forAccount(SCOPE, savings),
                EmeraldCustodyStamp.fromNbt(EmeraldCustodyStamp.forAccount(SCOPE, savings).toNbt()));
        var invalidLegacy = saved(upgraded); invalidLegacy.putInt("schema", 1);
        assertFalse(EmeraldAccountRegistryState.fromNbt(invalidLegacy, null).writable());
    }
    void oneResidentHasOneSavingsAndSameBarrelCannotHaveTwoOwnersOrRoles() {
        var registry = new EmeraldAccountRegistryState(SCOPE); var savings = savings(); registry.register(savings);
        var before = saved(registry);
        assertThrows(IllegalArgumentException.class, () -> registry.register(EmeraldAccountRegistryState.Account.savings(CITY, OWNER, POS.add(1, 0, 0), null)));
        assertThrows(IllegalArgumentException.class, () -> registry.register(EmeraldAccountRegistryState.Account.savings(CITY, OTHER, POS, null)));
        assertThrows(IllegalArgumentException.class, () -> registry.register(EmeraldAccountRegistryState.Account.treasury(CITY, POS, null)));
        assertThrows(IllegalArgumentException.class, () -> registry.register(EmeraldAccountRegistryState.Account.personal(OTHER, OWNER, null)));
        assertEquals(before, saved(registry)); assertEquals(savings, registry.atCustody(EmeraldAccountRegistryState.Account.treasury(CITY, POS, null).custodyKey()));
        var reverse = new EmeraldAccountRegistryState(SCOPE); reverse.register(EmeraldAccountRegistryState.Account.treasury(CITY, POS, null));
        assertThrows(IllegalArgumentException.class, () -> reverse.register(savings));
    }
    void savingsCountsActualCoinsOnceAndConflictingTreasuryIsUnknown() {
        var savings = savings(); var inventory = new SimpleInventory(27);
        inventory.setStack(2, new ItemStack(Items.EMERALD, 9)); inventory.setStack(4, new ItemStack(Items.CARROT, 12));
        var observed = EmeraldAccountService.observeInventory(SCOPE, savings, 40, null, inventory, true, false);
        assertEquals(9L, observed.emeraldCount());
        var repeat = EmeraldAccountService.aggregate(List.of(observed, observed));
        assertEquals(9L, repeat.total()); assertEquals(1, repeat.knownAccounts());
        var treasury = EmeraldAccountService.observeInventory(SCOPE,
                EmeraldAccountRegistryState.Account.treasury(CITY, POS, null), 40, null, inventory, true, false);
        var conflicting = EmeraldAccountService.aggregate(List.of(observed, treasury));
        assertNull(conflicting.total()); assertEquals(0, conflicting.knownSubtotal()); assertEquals(2, conflicting.unknownAccounts());
        assertEquals(9, inventory.getStack(2).getCount());
    }
    void savingsRequiresLivingCitizenAndPrivatePermittedPosition() {
        var cities = new CityRegistryState(); cities.create("home", BlockPos.ORIGIN, 32, "plains", false);
        cities.recruit("home", OWNER, BlockPos.ORIGIN); var city = cities.find("home");
        assertNull(EmeraldAccountService.savingsOwnershipProblem(cities, city, OWNER, POS));
        assertEquals("savings-living-citizen-required", EmeraldAccountService.savingsOwnershipProblem(cities, city, OTHER, POS));
        assertEquals("savings-outside-permission", EmeraldAccountService.savingsOwnershipProblem(cities, city, OWNER, POS.add(100, 0, 0)));
        cities.registerBarrel("home", POS); city = cities.find("home");
        assertEquals("savings-public-asset-conflict", EmeraldAccountService.savingsOwnershipProblem(cities, city, OWNER, POS));
        var protectedPos = POS.add(2, 0, 0); cities.protect("home", new CityRegistryState.Area(4, 0, 4, 0)); city = cities.find("home");
        assertEquals("savings-outside-permission", EmeraldAccountService.savingsOwnershipProblem(cities, city, OWNER, protectedPos));
        var deceased = new CityRegistryState.City(city.id(), city.name(), city.center(), city.radius(), city.style(), false, false,
                null, java.util.Map.of(OWNER, false), city.barrels(), city.exclusions());
        assertEquals("savings-living-citizen-required", EmeraldAccountService.savingsOwnershipProblem(cities, deceased, OWNER, POS.add(3, 0, 0)));
    }
}
