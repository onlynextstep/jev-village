package dev.zyzy.jev.city.economy;

import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import static dev.zyzy.jev.city.economy.EmeraldAccountRegistryState.*;

/** Passive same-NBT ownership metadata. Never a balance, payment permit or native save proof. */
public record EmeraldCustodyStamp(UUID saveScopeId, Account account) {
    public static final String TAG = "jev_emerald_custody_v1";
    public static final int SCHEMA = 1;
    public EmeraldCustodyStamp { Objects.requireNonNull(saveScopeId); Objects.requireNonNull(account); }
    public static EmeraldCustodyStamp forAccount(UUID scope, Account account) { return new EmeraldCustodyStamp(scope, account); }
    public boolean matches(UUID scope, Account expected) { return saveScopeId.equals(scope) && account.equals(expected); }
    public NbtCompound toNbt() {
        var n = new NbtCompound(); n.putInt("schema", SCHEMA); n.putUuid("saveScopeId", saveScopeId);
        n.put("account", account.toNbt()); return n;
    }
    public static EmeraldCustodyStamp fromNbt(NbtElement value) {
        var n = compound(value); fields(n, Set.of("schema", "saveScopeId", "account"));
        type(n, "schema", NbtElement.INT_TYPE);
        if (n.getInt("schema") != SCHEMA) throw invalid("custody-schema");
        return new EmeraldCustodyStamp(uuid(n, "saveScopeId"), Account.fromNbt(n.get("account")));
    }
}
