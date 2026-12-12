package dev.zyzy.jev.city;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.util.math.BlockPos;

/** At most the last actual successful city harvest, saved beside the same resident's inventory. */
public final class CityCropHarvestHistory {
    public static final String TAG = "jev_city_crop_yield_v1";
    private Receipt latest;
    private NbtElement rejected;
    public boolean present() { return latest != null || rejected != null; }
    public boolean writable() { return rejected == null; }
    public Receipt latest() { return latest; }
    public String diagnostic() { return rejected == null ? latest == null ? "absent" : "known" : "unknown-invalid-harvest-history"; }

    public record Receipt(UUID city, BlockPos pos, long tick, String crop, Map<String, Integer> gross,
                          Map<String, Integer> replanted, Map<String, Integer> net) {
        public Receipt {
            Objects.requireNonNull(city); pos = Objects.requireNonNull(pos).toImmutable();
            String seed = seedId(crop);
            if (tick < 0 || seed == null) throw invalid();
            gross = checkedCounts(gross, 513); replanted = checkedCounts(replanted, 1); net = checkedCounts(net, 512);
            if (!replanted.equals(Map.of(seed, 1))) throw invalid();
            var items = new HashSet<>(gross.keySet()); items.addAll(replanted.keySet()); items.addAll(net.keySet());
            for (String item : items)
                if (gross.getOrDefault(item, 0) != replanted.getOrDefault(item, 0) + net.getOrDefault(item, 0)) throw invalid();
        }
    }

    private static String seedId(String crop) {
        if (crop == null) return null;
        return switch (crop) {
            case "carrots" -> "minecraft:carrot";
            case "potatoes" -> "minecraft:potato";
            case "beetroots" -> "minecraft:beetroot_seeds";
            case "wheat" -> "minecraft:wheat_seeds";
            default -> null;
        };
    }
    private static IllegalArgumentException invalid() { return new IllegalArgumentException("invalid-city-harvest-history"); }
    private static Map<String, Integer> checkedCounts(Map<String, Integer> counts, int maxTotal) {
        if (counts == null || counts.size() > 9) throw invalid();
        int total = 0;
        for (var entry : counts.entrySet()) {
            if (entry.getKey() == null || entry.getKey().length() > 256
                    || !entry.getKey().matches("[a-z0-9_.-]+:[a-z0-9_./-]+")
                    || entry.getValue() == null || entry.getValue() < 1 || entry.getValue() > maxTotal) throw invalid();
            total += entry.getValue(); if (total > maxTotal) throw invalid();
        }
        return Map.copyOf(counts);
    }
    public boolean record(Receipt receipt) {
        Objects.requireNonNull(receipt);
        if (!writable()) return false;
        latest = receipt; return true;
    }
    public static CityCropHarvestHistory fromNbt(NbtElement element) {
        var history = new CityCropHarvestHistory();
        if (element == null) return history;
        try {
            if (!(element instanceof NbtCompound nbt) || !nbt.getKeys().equals(Set.of("schema", "city", "pos", "tick", "crop", "gross", "replanted", "net"))
                    || !nbt.contains("schema", NbtElement.INT_TYPE) || nbt.getInt("schema") != 1
                    || !nbt.contains("city", NbtElement.STRING_TYPE) || !nbt.contains("pos", NbtElement.LONG_TYPE)
                    || !nbt.contains("tick", NbtElement.LONG_TYPE) || !nbt.contains("crop", NbtElement.STRING_TYPE)) throw invalid();
            history.latest = new Receipt(UUID.fromString(nbt.getString("city")), BlockPos.fromLong(nbt.getLong("pos")),
                    nbt.getLong("tick"), nbt.getString("crop"), readCounts(nbt, "gross"), readCounts(nbt, "replanted"), readCounts(nbt, "net"));
        } catch (IllegalArgumentException invalid) { history.rejected = element.copy(); }
        return history;
    }
    private static Map<String, Integer> readCounts(NbtCompound nbt, String key) {
        if (!nbt.contains(key, NbtElement.COMPOUND_TYPE)) throw invalid();
        var data = nbt.getCompound(key); if (data.getSize() > 9) throw invalid();
        var counts = new LinkedHashMap<String, Integer>();
        for (String item : data.getKeys()) {
            if (!data.contains(item, NbtElement.INT_TYPE)) throw invalid();
            counts.put(item, data.getInt(item));
        }
        return counts;
    }
    private static NbtCompound writeCounts(Map<String, Integer> counts) {
        var nbt = new NbtCompound(); counts.forEach(nbt::putInt); return nbt;
    }
    public NbtElement toNbt() {
        if (rejected != null) return rejected.copy();
        if (latest == null) return null;
        var nbt = new NbtCompound(); nbt.putInt("schema", 1); nbt.putString("city", latest.city().toString());
        nbt.putLong("pos", latest.pos().asLong()); nbt.putLong("tick", latest.tick()); nbt.putString("crop", latest.crop());
        nbt.put("gross", writeCounts(latest.gross())); nbt.put("replanted", writeCounts(latest.replanted())); nbt.put("net", writeCounts(latest.net()));
        return nbt;
    }
}
