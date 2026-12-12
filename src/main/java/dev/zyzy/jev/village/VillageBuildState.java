package dev.zyzy.jev.village;

import net.minecraft.datafixer.DataFixTypes;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.PersistentState;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** One administrator-approved three-block cobblestone blueprint per chief. */
public final class VillageBuildState extends PersistentState {
    private static final String ID = "jev_village_builds_v1";
    private static final Type<VillageBuildState> TYPE = new Type<>(VillageBuildState::new,
            VillageBuildState::fromNbt, DataFixTypes.SAVED_DATA_COMMAND_STORAGE);
    private final Map<UUID, BlockPos> anchors = new LinkedHashMap<>();

    public static VillageBuildState get(ServerWorld world) {
        return world.getPersistentStateManager().getOrCreate(TYPE, ID);
    }

    private static VillageBuildState fromNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup) {
        VillageBuildState state = new VillageBuildState();
        if (nbt.getInt("schema") != 1) return state;
        NbtList entries = nbt.getList("builds", 10);
        for (int i = 0; i < entries.size() && state.anchors.size() < 16; i++) {
            NbtCompound entry = entries.getCompound(i);
            try {
                UUID chief = UUID.fromString(entry.getString("chief"));
                if (entry.contains("anchor", 4))
                    state.anchors.put(chief, BlockPos.fromLong(entry.getLong("anchor")));
            } catch (IllegalArgumentException ignored) { }
        }
        return state;
    }

    @Override public NbtCompound writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup) {
        nbt.putInt("schema", 1);
        NbtList entries = new NbtList();
        for (var entry : anchors.entrySet()) {
            NbtCompound tag = new NbtCompound();
            tag.putString("chief", entry.getKey().toString());
            tag.putLong("anchor", entry.getValue().asLong());
            entries.add(tag);
        }
        nbt.put("builds", entries);
        return nbt;
    }

    public BlockPos forChief(UUID chief) { return anchors.get(chief); }

    public UUID ownerOf(BlockPos anchor) {
        for (var entry : anchors.entrySet())
            if (entry.getValue().equals(anchor)) return entry.getKey();
        return null;
    }

    public boolean register(UUID chief, BlockPos anchor) {
        UUID owner = ownerOf(anchor);
        if (owner != null && !owner.equals(chief)) return false;
        if (!anchors.containsKey(chief) && anchors.size() >= 16) return false;
        anchors.put(chief, anchor.toImmutable());
        markDirty();
        return true;
    }

    public boolean unregister(UUID chief) {
        if (anchors.remove(chief) == null) return false;
        markDirty();
        return true;
    }
}
