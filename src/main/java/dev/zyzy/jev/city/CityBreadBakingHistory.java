package dev.zyzy.jev.city;

import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.util.math.BlockPos;

/** Last actual successful recipe only, saved beside its resident's real inventory. */
public final class CityBreadBakingHistory {
    public static final String TAG = "jev_city_bread_baking_v1";
    private Receipt latest;
    private NbtElement rejected;
    public boolean present() { return latest != null || rejected != null; }
    public boolean writable() { return rejected == null; }
    public Receipt latest() { return latest; }
    public String diagnostic() { return rejected == null ? latest == null ? "absent" : "known" : "unknown-invalid-baking-history"; }
    public record Receipt(UUID city, BlockPos workstation, long tick, int wheatConsumed, int breadProduced) {
        public Receipt {
            Objects.requireNonNull(city); workstation = Objects.requireNonNull(workstation).toImmutable();
            if (tick < 0 || wheatConsumed != 3 || breadProduced != 1) throw invalid();
        }
    }
    private static IllegalArgumentException invalid() { return new IllegalArgumentException("invalid-city-baking-history"); }
    public boolean record(Receipt receipt) {
        Objects.requireNonNull(receipt);
        if (!writable()) return false;
        latest = receipt; return true;
    }
    public static CityBreadBakingHistory fromNbt(NbtElement element) {
        var history = new CityBreadBakingHistory();
        if (element == null) return history;
        try {
            if (!(element instanceof NbtCompound nbt)
                    || !nbt.getKeys().equals(Set.of("schema", "city", "workstation", "tick", "wheatConsumed", "breadProduced"))
                    || !nbt.contains("schema", NbtElement.INT_TYPE) || nbt.getInt("schema") != 1
                    || !nbt.contains("city", NbtElement.STRING_TYPE) || !nbt.contains("workstation", NbtElement.LONG_TYPE)
                    || !nbt.contains("tick", NbtElement.LONG_TYPE)
                    || !nbt.contains("wheatConsumed", NbtElement.INT_TYPE) || !nbt.contains("breadProduced", NbtElement.INT_TYPE)) throw invalid();
            history.latest = new Receipt(UUID.fromString(nbt.getString("city")), BlockPos.fromLong(nbt.getLong("workstation")),
                    nbt.getLong("tick"), nbt.getInt("wheatConsumed"), nbt.getInt("breadProduced"));
        } catch (IllegalArgumentException invalid) { history.rejected = element.copy(); }
        return history;
    }
    public NbtElement toNbt() {
        if (rejected != null) return rejected.copy();
        if (latest == null) return null;
        var nbt = new NbtCompound(); nbt.putInt("schema", 1); nbt.putString("city", latest.city().toString());
        nbt.putLong("workstation", latest.workstation().asLong()); nbt.putLong("tick", latest.tick());
        nbt.putInt("wheatConsumed", latest.wheatConsumed()); nbt.putInt("breadProduced", latest.breadProduced());
        return nbt;
    }
}
