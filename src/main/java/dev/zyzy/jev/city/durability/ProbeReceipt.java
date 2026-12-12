package dev.zyzy.jev.city.durability;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;

/** Development save marker only: never an economic transaction or inventory. */
public record ProbeReceipt(UUID probeId, UUID endpointId, long sequence, UUID marker,
                           List<Ancestor> ancestors) {
    public static final String TAG = "jev_food_save_probe_v1";
    public static final int MAX_ANCESTORS = 16;
    public record Ancestor(long sequence, UUID marker) {}

    public ProbeReceipt {
        if (probeId == null || endpointId == null || marker == null || ancestors == null
                || sequence < 1 || sequence > MAX_ANCESTORS + 1 || ancestors.size() != sequence - 1)
            throw new IllegalArgumentException("save-probe-invalid");
        ancestors = List.copyOf(ancestors);
        var markers = new HashSet<UUID>();
        markers.add(marker);
        for (int i = 0; i < ancestors.size(); i++) {
            var prior = ancestors.get(i);
            if (prior == null || prior.sequence() != i + 1 || prior.marker() == null || !markers.add(prior.marker()))
                throw new IllegalArgumentException("save-probe-chain-invalid");
        }
    }

    public ProbeReceipt(UUID probeId, UUID endpointId, long sequence, UUID marker) {
        this(probeId, endpointId, sequence, marker, List.of());
    }

    public ProbeReceipt append(UUID nextMarker) {
        if (ancestors.size() >= MAX_ANCESTORS) throw new IllegalArgumentException("save-probe-chain-full");
        var history = new ArrayList<>(ancestors);
        history.add(new Ancestor(sequence, marker));
        return new ProbeReceipt(probeId, endpointId, sequence + 1, nextMarker, history);
    }

    public boolean covers(ProbeReceipt prior) {
        if (!probeId.equals(prior.probeId) || !endpointId.equals(prior.endpointId) || sequence < prior.sequence)
            return false;
        if (!ancestors.subList(0, prior.ancestors.size()).equals(prior.ancestors)) return false;
        return sequence == prior.sequence ? marker.equals(prior.marker)
                : ancestors.get((int) prior.sequence - 1).marker().equals(prior.marker);
    }

    public NbtCompound toNbt() {
        var nbt = new NbtCompound();
        nbt.putInt("schema", 1); nbt.putUuid("probe", probeId); nbt.putUuid("endpoint", endpointId);
        nbt.putLong("sequence", sequence); nbt.putUuid("marker", marker);
        var history = new NbtList();
        for (var prior : ancestors) {
            var entry = new NbtCompound(); entry.putLong("sequence", prior.sequence());
            entry.putUuid("marker", prior.marker()); history.add(entry);
        }
        nbt.put("ancestors", history);
        return nbt;
    }

    public static ProbeReceipt fromNbt(NbtCompound nbt) {
        if (!nbt.contains("schema", 3) || nbt.getInt("schema") != 1 || !nbt.containsUuid("probe")
                || !nbt.containsUuid("endpoint") || !nbt.containsUuid("marker")
                || !nbt.contains("sequence", 4) || !nbt.contains("ancestors", 9))
            throw new IllegalArgumentException("save-probe-schema-invalid");
        NbtList entries = (NbtList) nbt.get("ancestors");
        if (!entries.isEmpty() && entries.getHeldType() != 10) throw new IllegalArgumentException("save-probe-chain-invalid");
        if (entries.size() > MAX_ANCESTORS) throw new IllegalArgumentException("save-probe-chain-full");
        var history = new ArrayList<Ancestor>();
        for (int i = 0; i < entries.size(); i++) {
            var entry = entries.getCompound(i);
            if (!entry.contains("sequence", 4) || !entry.containsUuid("marker"))
                throw new IllegalArgumentException("save-probe-chain-invalid");
            history.add(new Ancestor(entry.getLong("sequence"), entry.getUuid("marker")));
        }
        return new ProbeReceipt(nbt.getUuid("probe"), nbt.getUuid("endpoint"), nbt.getLong("sequence"),
                nbt.getUuid("marker"), history);
    }
}
