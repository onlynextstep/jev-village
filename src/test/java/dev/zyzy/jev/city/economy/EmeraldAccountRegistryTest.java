package dev.zyzy.jev.city.economy;

import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.*;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class EmeraldAccountRegistryTest {
    private void run(String name) throws Throwable { EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldAccountRegistryChecks", name); }
    @Test void registrationAndReloadKeepOriginalIdentityAndContainNoIndependentMoney() throws Throwable { run("registrationAndReloadKeepOriginalIdentityAndContainNoIndependentMoney"); }
    @Test void repeatRegistrationAndChiefChangesCannotCreateAnotherTreasury() throws Throwable { run("repeatRegistrationAndChiefChangesCannotCreateAnotherTreasury"); }
    @Test void anotherOwnerCannotReuseAnAlreadyClaimedActualEndpoint() throws Throwable { run("anotherOwnerCannotReuseAnAlreadyClaimedActualEndpoint"); }
    @Test void oneCustodyOrRegistrationIdentityCannotBeClaimedAtAnotherAddress() throws Throwable { run("oneCustodyOrRegistrationIdentityCannotBeClaimedAtAnotherAddress"); }
    @Test void malformedAndDuplicateRecordsLockAndPreserveOriginalData() throws Throwable { run("malformedAndDuplicateRecordsLockAndPreserveOriginalData"); }
    @Test void twoMapsHaveIndependentScopeAndCannotMatchEachOthersStamp() throws Throwable { run("twoMapsHaveIndependentScopeAndCannotMatchEachOthersStamp"); }
    @Test void custodyStampRoundTripRequiresExactOwnerAddressAndGeneration() throws Throwable { run("custodyStampRoundTripRequiresExactOwnerAddressAndGeneration"); }
    @Test void readOnlyMissingRegistryDoesNotCreateAScopeOrFile() throws Throwable { run("readOnlyMissingRegistryDoesNotCreateAScopeOrFile"); }
    @Test void unreadableRegistryRemainsLockedAndIsNeverReinitializedOrOverwritten() throws Throwable { run("unreadableRegistryRemainsLockedAndIsNeverReinitializedOrOverwritten"); }
}

class EmeraldAccountRegistryChecks {
    static void initializeRegistries() { SharedConstants.createGameVersion(); Bootstrap.initialize(); }
    private static final UUID CITY = new UUID(40,41), RESIDENT = new UUID(50,51), OTHER = new UUID(60,61);
    private static final BlockPos POS = new BlockPos(2,-60,0);
    private EmeraldAccountRegistryState.Account personal() { return EmeraldAccountRegistryState.Account.personal(CITY, RESIDENT, null); }
    private EmeraldAccountRegistryState.Account treasury() { return EmeraldAccountRegistryState.Account.treasury(CITY, POS, null); }
    private NbtCompound saved(EmeraldAccountRegistryState s) { return s.writeNbt(new NbtCompound(), null); }
    private void locked(NbtCompound raw) {
        var original = raw.copy(); var s = EmeraldAccountRegistryState.fromNbt(raw, null);
        assertFalse(s.writable()); assertFalse(s.diagnostic().isBlank()); assertEquals(original, saved(s));
        assertThrows(IllegalStateException.class, () -> s.register(personal())); assertEquals(original, saved(s));
    }
    private boolean hasMoneyField(NbtElement element) {
        if (element instanceof NbtCompound compound) {
            for (var key : compound.getKeys()) {
                if (java.util.Set.of("balance","emeraldCount","income","expense","available","reserved").contains(key)) return true;
                if (hasMoneyField(compound.get(key))) return true;
            }
        } else if (element instanceof NbtList list) { for (var item : list) if (hasMoneyField(item)) return true; }
        return false;
    }
    void registrationAndReloadKeepOriginalIdentityAndContainNoIndependentMoney() {
        var s = new EmeraldAccountRegistryState(new UUID(1,2)); var p = personal(); var t = treasury();
        s.register(p); s.register(t); var raw = saved(s); assertFalse(hasMoneyField(raw));
        var restored = EmeraldAccountRegistryState.fromNbt(raw, null);
        assertTrue(restored.writable()); assertEquals(s.saveScopeId(), restored.saveScopeId());
        assertEquals(p, restored.account(p.accountId())); assertEquals(t, restored.account(t.accountId()));
        assertEquals(2, restored.all().size()); assertEquals(raw, saved(restored));
        assertEquals(RESIDENT, restored.personal(RESIDENT).ownerId());
        assertEquals(CITY, restored.treasury(CITY).ownerId());
        restored.register(p); restored.register(t); assertEquals(raw, saved(restored));
    }
    void repeatRegistrationAndChiefChangesCannotCreateAnotherTreasury() {
        var s = new EmeraldAccountRegistryState(new UUID(1,2)); var p = personal(); var t = treasury();
        s.register(p); s.register(t); s.register(p); s.register(t); var before = saved(s);
        assertEquals(2, s.all().size()); assertEquals(CITY, t.ownerId());
        assertThrows(IllegalArgumentException.class, () -> s.register(EmeraldAccountRegistryState.Account.treasury(CITY, POS.add(1,0,0), null)));
        assertEquals(before, saved(s)); assertEquals(t, s.treasury(CITY));
    }
    void anotherOwnerCannotReuseAnAlreadyClaimedActualEndpoint() {
        var s = new EmeraldAccountRegistryState(new UUID(1,2)); var p = personal(); var t = treasury(); s.register(p); s.register(t);
        var before = saved(s);
        assertThrows(IllegalArgumentException.class, () -> s.register(EmeraldAccountRegistryState.Account.personal(OTHER, RESIDENT, null)));
        assertThrows(IllegalArgumentException.class, () -> s.register(EmeraldAccountRegistryState.Account.treasury(OTHER, POS, null)));
        assertEquals(before, saved(s));
    }
    void oneCustodyOrRegistrationIdentityCannotBeClaimedAtAnotherAddress() {
        var s = new EmeraldAccountRegistryState(new UUID(1,2)); var original = personal(); s.register(original); var before = saved(s);
        var another = EmeraldAccountRegistryState.Account.personal(CITY, OTHER, null);
        var sharedCustody = new EmeraldAccountRegistryState.Account(another.accountId(), another.kind(), another.cityId(), another.ownerId(), original.custodyId(), another.registrationId(), another.dimension(), another.residentId(), null, null);
        var sharedRegistration = new EmeraldAccountRegistryState.Account(another.accountId(), another.kind(), another.cityId(), another.ownerId(), another.custodyId(), original.registrationId(), another.dimension(), another.residentId(), null, null);
        assertThrows(IllegalArgumentException.class, () -> s.register(sharedCustody));
        assertThrows(IllegalArgumentException.class, () -> s.register(sharedRegistration)); assertEquals(before, saved(s));
    }
    void malformedAndDuplicateRecordsLockAndPreserveOriginalData() {
        var s = new EmeraldAccountRegistryState(new UUID(1,2)); s.register(personal()); s.register(treasury()); var valid = saved(s);
        var schema = valid.copy(); schema.putInt("schema", EmeraldAccountRegistryState.SCHEMA + 1); locked(schema);
        var extra = valid.copy(); extra.putLong("balance", 18); locked(extra);
        var duplicate = valid.copy(); var list = duplicate.getList("accounts",10); list.add(list.getCompound(0).copy()); locked(duplicate);
        var wrongKind = valid.copy(); wrongKind.getList("accounts",10).getCompound(0).putString("kind","UNRECOGNIZED"); locked(wrongKind);
        var wrongScope = valid.copy(); wrongScope.putString("saveScopeId","not-UUID-int-array"); locked(wrongScope);
        var wrongOwner = valid.copy(); var row = wrongOwner.getList("accounts",10).getCompound(0); row.putUuid("ownerId", new UUID(77,78)); locked(wrongOwner);
        var changedCustody = valid.copy(); var rows = changedCustody.getList("accounts",10); rows.getCompound(1).putUuid("custodyId", rows.getCompound(0).getUuid("custodyId")); locked(changedCustody);
    }
    void twoMapsHaveIndependentScopeAndCannotMatchEachOthersStamp() {
        var p = personal(); var a = new EmeraldAccountRegistryState(new UUID(1,2)); var b = new EmeraldAccountRegistryState(new UUID(3,4));
        a.register(p); assertTrue(b.all().isEmpty()); b.register(p);
        var stamp = EmeraldCustodyStamp.forAccount(a.saveScopeId(), p);
        assertTrue(stamp.matches(a.saveScopeId(), p)); assertFalse(stamp.matches(b.saveScopeId(), p));
        assertNotEquals(saved(a), saved(b));
    }
    void custodyStampRoundTripRequiresExactOwnerAddressAndGeneration() {
        var p = personal(); var scope = new UUID(1,2); var stamp = EmeraldCustodyStamp.forAccount(scope, p);
        var raw = stamp.toNbt(); assertFalse(hasMoneyField(raw));
        assertEquals(stamp, EmeraldCustodyStamp.fromNbt(raw)); assertTrue(stamp.matches(scope,p));
        assertFalse(stamp.matches(scope, personal()));
        var newScope = raw.copy(); newScope.putInt("schema",2);
        assertThrows(IllegalArgumentException.class, () -> EmeraldCustodyStamp.fromNbt(newScope));
        var added = raw.copy(); added.putLong("balance",100);
        assertThrows(IllegalArgumentException.class, () -> EmeraldCustodyStamp.fromNbt(added));
        var broken = raw.copy(); broken.getCompound("account").remove("custodyId");
        assertThrows(IllegalArgumentException.class, () -> EmeraldCustodyStamp.fromNbt(broken));
    }
    void readOnlyMissingRegistryDoesNotCreateAScopeOrFile() throws java.io.IOException {
        var directory = java.nio.file.Files.createTempDirectory("jev-e0-missing-");
        var file = directory.resolve(EmeraldAccountRegistryState.ID + ".dat");
        try {
            var manager = new net.minecraft.world.PersistentStateManager(directory.toFile(), null, null);
            assertNull(EmeraldAccountRegistryState.lookup(manager,file));
            assertNull(EmeraldAccountRegistryState.lookup(manager,file)); manager.save();
            assertFalse(java.nio.file.Files.exists(file));
        } finally { java.nio.file.Files.deleteIfExists(file); java.nio.file.Files.delete(directory); }
    }
    void unreadableRegistryRemainsLockedAndIsNeverReinitializedOrOverwritten() throws java.io.IOException {
        var directory = java.nio.file.Files.createTempDirectory("jev-e0-corrupt-");
        var file = directory.resolve(EmeraldAccountRegistryState.ID + ".dat"); byte[] corrupt = {31,-117,0,0,1};
        try {
            java.nio.file.Files.write(file,corrupt);
            var manager = new net.minecraft.world.PersistentStateManager(directory.toFile(), null, null);
            var state = EmeraldAccountRegistryState.lookup(manager,file);
            assertFalse(state.writable()); assertSame(state,EmeraldAccountRegistryState.lookup(manager,file));
            assertThrows(IllegalStateException.class,()->EmeraldAccountRegistryState.initialize(manager,file));
            state.markDirty(); manager.save(); assertArrayEquals(corrupt,java.nio.file.Files.readAllBytes(file));
        } finally { java.nio.file.Files.deleteIfExists(file); java.nio.file.Files.delete(directory); }
    }
}
