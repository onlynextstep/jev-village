package dev.zyzy.jev.village;

import net.minecraft.datafixer.DataFixTypes;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.PersistentState;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Administrator-registered crop blocks, at most eight plots per chief and 64 per dimension. */
public final class VillageFarmState extends PersistentState {
    private static final String ID = "jev_village_farms_v1";
    private static final Type<VillageFarmState> TYPE = new Type<>(VillageFarmState::new,
            VillageFarmState::fromNbt, DataFixTypes.SAVED_DATA_COMMAND_STORAGE);
    private final Map<UUID, List<BlockPos>> farms = new LinkedHashMap<>();

    public static VillageFarmState get(ServerWorld world) {
        return world.getPersistentStateManager().getOrCreate(TYPE, ID);
    }

    private static VillageFarmState fromNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup) {
        VillageFarmState state = new VillageFarmState();
        if (nbt.getInt("schema") != 1) return state;
        NbtList entries = nbt.getList("farms", 10);
        for (int i = 0; i < entries.size() && state.count() < 64; i++) {
            NbtCompound entry = entries.getCompound(i);
            try {
                UUID chief = UUID.fromString(entry.getString("chief"));
                if (entry.contains("pos", 4)) state.register(chief, BlockPos.fromLong(entry.getLong("pos")));
            } catch (IllegalArgumentException ignored) { }
        }
        return state;
    }

    @Override public NbtCompound writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup) {
        nbt.putInt("schema", 1);
        NbtList entries = new NbtList();
        farms.forEach((chief, plots) -> {
            for (BlockPos pos : plots) {
                NbtCompound entry = new NbtCompound();
                entry.putString("chief", chief.toString());
                entry.putLong("pos", pos.asLong());
                entries.add(entry);
            }
        });
        nbt.put("farms", entries);
        return nbt;
    }

    public List<BlockPos> forChief(UUID chief) {
        return List.copyOf(farms.getOrDefault(chief, List.of()));
    }

    public UUID ownerOf(BlockPos plot) {
        for (var entry : farms.entrySet())
            if (entry.getValue().contains(plot)) return entry.getKey();
        return null;
    }

    public boolean register(UUID chief, BlockPos plot) {
        UUID owner = ownerOf(plot);
        if (owner != null) return owner.equals(chief);
        if (count() >= 64) return false;
        List<BlockPos> plots = farms.computeIfAbsent(chief, ignored -> new ArrayList<>());
        if (plots.size() >= 8) return false;
        plots.add(plot.toImmutable());
        markDirty();
        return true;
    }

    public boolean unregister(UUID chief, BlockPos plot) {
        List<BlockPos> plots = farms.get(chief);
        if (plots == null || !plots.remove(plot)) return false;
        if (plots.isEmpty()) farms.remove(chief);
        markDirty();
        return true;
    }

    public boolean removeChief(UUID chief) {
        if (farms.remove(chief) == null) return false;
        markDirty();
        return true;
    }

    private int count() {
        return farms.values().stream().mapToInt(List::size).sum();
    }
}
