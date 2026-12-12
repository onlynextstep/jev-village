package dev.zyzy.jev.city;

import dev.zyzy.jev.city.durability.ProbeReceipt;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;

import java.util.Objects;
import java.util.UUID;

/** Small opt-in diagnostic tag, serialized beside the real endpoint's original inventory. */
public final class CityFoodSaveProbeState {
    public record Metadata(String kind, UUID city, String dimension, UUID resident,
                           Integer x, Integer y, Integer z) {
        public Metadata {
            Objects.requireNonNull(city); Objects.requireNonNull(dimension);
            if (!dimension.matches("[a-z0-9_.-]{1,64}:[a-z0-9_/.-]{1,128}"))
                throw new IllegalArgumentException("probe-dimension");
            boolean entity = "resident".equals(kind) && resident != null && x == null && y == null && z == null;
            boolean barrel = "barrel".equals(kind) && resident == null && x != null && y != null && z != null
                    && Math.abs((long)x) <= 30_000_000 && Math.abs((long)z) <= 30_000_000
                    && y >= -2048 && y <= 2048;
            if (!entity && !barrel) throw new IllegalArgumentException("probe-metadata");
        }
    }

    private ProbeReceipt receipt;
    private Metadata metadata;
    private NbtElement rejected;
    private String diagnostic = "absent";
    public ProbeReceipt receipt() { return receipt; }
    public Metadata metadata() { return metadata; }
    public boolean writable() { return rejected == null; }
    public boolean present() { return receipt != null || rejected != null; }
    public String diagnostic() { return diagnostic; }

    /** Calculate a bounded successor without changing state, inventory, food or the original tag. */
    public ProbeReceipt preview(UUID probe, UUID endpoint, Metadata nextMetadata) {
        if (!writable()) throw new IllegalStateException(diagnostic);
        if (nextMetadata.resident() != null && !nextMetadata.resident().equals(endpoint))
            throw new IllegalArgumentException("probe-resident-identity");
        if (receipt == null) return new ProbeReceipt(probe, endpoint, 1, UUID.randomUUID());
        if (!receipt.probeId().equals(probe) || !receipt.endpointId().equals(endpoint)
                || !metadata.equals(nextMetadata)) throw new IllegalStateException("probe-endpoint-scope-changed");
        return receipt.append(UUID.randomUUID());
    }

    public void apply(ProbeReceipt next, Metadata nextMetadata) {
        if (!writable()) throw new IllegalStateException(diagnostic);
        Objects.requireNonNull(next); Objects.requireNonNull(nextMetadata);
        if (nextMetadata.resident() != null && !nextMetadata.resident().equals(next.endpointId()))
            throw new IllegalArgumentException("probe-resident-identity");
        if (receipt != null && (!metadata.equals(nextMetadata)
                || !receipt.probeId().equals(next.probeId()) || !receipt.endpointId().equals(next.endpointId())
                || next.sequence() != receipt.sequence() + 1 || !next.covers(receipt)))
            throw new IllegalStateException("probe-endpoint-scope-or-chain-changed");
        receipt = next; metadata = nextMetadata; diagnostic = "development-receipt-not-economic";
    }

    public NbtElement toNbt() {
        if (rejected != null) return rejected.copy();
        if (receipt == null) throw new IllegalStateException("probe-absent");
        NbtCompound result = receipt.toNbt(), meta = new NbtCompound();
        meta.putString("kind", metadata.kind()); meta.putString("city", metadata.city().toString());
        meta.putString("dimension", metadata.dimension());
        if (metadata.resident() != null) meta.putString("resident", metadata.resident().toString());
        else { meta.putInt("x", metadata.x()); meta.putInt("y", metadata.y()); meta.putInt("z", metadata.z()); }
        result.put("metadata", meta); return result;
    }

    public static CityFoodSaveProbeState fromNbt(NbtElement element) {
        CityFoodSaveProbeState state = new CityFoodSaveProbeState();
        if (element == null) return state;
        try {
            if (!(element instanceof NbtCompound nbt) || !nbt.contains("metadata", 10))
                throw new IllegalArgumentException("probe-tag");
            ProbeReceipt receipt = ProbeReceipt.fromNbt(nbt);
            NbtCompound meta = nbt.getCompound("metadata");
            for (String field : new String[]{"kind", "city", "dimension"})
                if (!meta.contains(field, 8)) throw new IllegalArgumentException("probe-metadata-field");
            String kind = meta.getString("kind");
            Metadata metadata;
            if (kind.equals("resident")) {
                if (!meta.contains("resident",8)) throw new IllegalArgumentException("probe-resident-field");
                metadata = new Metadata(kind, uuid(meta.getString("city")), meta.getString("dimension"),
                        uuid(meta.getString("resident")), null, null, null);
            } else {
                for (String field : new String[]{"x", "y", "z"})
                    if (!meta.contains(field, 3)) throw new IllegalArgumentException("probe-position-field");
                metadata = new Metadata(kind, uuid(meta.getString("city")), meta.getString("dimension"), null,
                        meta.getInt("x"), meta.getInt("y"), meta.getInt("z"));
            }
            state.apply(receipt, metadata);
        } catch (IllegalArgumentException | IllegalStateException invalid) {
            // Preserve an unknown/corrupt diagnostic tag instead of silently repairing or replacing it.
            state.rejected = element.copy(); state.diagnostic = "probe-invalid-preserved";
        }
        return state;
    }

    private static UUID uuid(String value) {
        UUID result = UUID.fromString(value);
        if (!result.toString().equals(value)) throw new IllegalArgumentException("probe-uuid");
        return result;
    }
}
