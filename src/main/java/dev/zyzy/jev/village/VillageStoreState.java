package dev.zyzy.jev.village;

import net.minecraft.datafixer.DataFixTypes;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtElement;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.PersistentState;
import net.minecraft.world.World;
import net.minecraft.util.WorldSavePath;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.Set;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** One opt-in barrel per chief, persisted per dimension. No inventory contents are duplicated here. */
public final class VillageStoreState extends PersistentState {
    private static final String ID = "jev_village_stores_v1";
    private static final String ECONOMIC_TAINT_TAG = "jev_emerald_ownership_taint_v1";
    private static final int CAPACITY = 16;
    private static final Type<VillageStoreState> TYPE = new Type<>(VillageStoreState::new,
            VillageStoreState::fromNbt, DataFixTypes.SAVED_DATA_COMMAND_STORAGE);
    private final Map<UUID, BlockPos> stores = new LinkedHashMap<>();
    private boolean economicOwnershipKnown = true, economicLoaded, economicCreatedTrusted;
    private String economicDiagnostic = "ok";
    private NbtElement economicTaint;
    public record EconomicLookup(boolean known, String reason, VillageStoreState state) { }

    /** E0 diagnostics never create a private-store registry or turn a bad file into an empty store. */
    public static EconomicLookup economicLookup(ServerWorld world) {
        if (!world.getRegistryKey().equals(World.OVERWORLD))
            return new EconomicLookup(false, "private-store-overworld-only", null);
        var state = lookup(world);
        var file = world.getServer().getSavePath(WorldSavePath.ROOT).resolve("data/" + ID + ".dat");
        if (state == null) return Files.notExists(file)
                ? new EconomicLookup(true, "private-store-not-initialized", null)
                : new EconomicLookup(false, "private-store-unreadable", null);
        if (!state.economicLoaded && !state.economicCreatedTrusted && !Files.notExists(file))
            return new EconomicLookup(false, "private-store-unverified-origin", state);
        return new EconomicLookup(state.economicOwnershipKnown, state.economicDiagnostic, state);
    }
    public static VillageStoreState lookup(ServerWorld world) {
        return world.getPersistentStateManager().get(TYPE, ID);
    }
    public boolean economicOwnershipKnown() { return economicOwnershipKnown; }
    public String economicDiagnostic() { return economicDiagnostic; }

    public static VillageStoreState get(ServerWorld world) {
        var state = world.getPersistentStateManager().getOrCreate(TYPE, ID);
        // Preserve the old C result and permissions. Only the economic diagnostic remembers whether
        // this constructor-backed empty result came from a genuinely absent file.
        if (!state.economicLoaded && !state.economicCreatedTrusted && world.getRegistryKey().equals(World.OVERWORLD)) {
            var file = world.getServer().getSavePath(WorldSavePath.ROOT).resolve("data/" + ID + ".dat");
            if (Files.notExists(file)) state.economicCreatedTrusted = true;
            else { state.economicOwnershipKnown = false; state.economicDiagnostic = "private-store-unreadable"; }
        }
        return state;
    }

    private static VillageStoreState fromNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup) {
        VillageStoreState state = new VillageStoreState();
        state.economicLoaded = true;
        state.economicOwnershipKnown = strictEconomicMetadata(nbt);
        if (!state.economicOwnershipKnown) state.economicDiagnostic = "private-store-metadata-invalid";
        var taint = nbt.get(ECONOMIC_TAINT_TAG);
        if (taint != null) {
            // Never remove a previous uncertainty by normalizing the legacy C entries below.
            state.economicTaint = taint.copy();
            if (taint instanceof NbtCompound note && note.getKeys().equals(Set.of("schema", "reason"))
                    && note.contains("schema", NbtElement.INT_TYPE) && note.getInt("schema") == 1
                    && note.contains("reason", NbtElement.STRING_TYPE)
                    && Set.of("private-store-metadata-invalid", "private-store-unreadable").contains(note.getString("reason")))
                state.economicDiagnostic = note.getString("reason");
        }
        if (nbt.getInt("schema") != 1) return state;
        NbtList entries = nbt.getList("stores", 10);
        for (int i = 0; i < entries.size() && state.stores.size() < CAPACITY; i++) {
            NbtCompound entry = entries.getCompound(i);
            try {
                UUID chief = UUID.fromString(entry.getString("chief"));
                if (entry.contains("pos", 4)) state.stores.put(chief, BlockPos.fromLong(entry.getLong("pos")));
            } catch (IllegalArgumentException ignored) { }
        }
        return state;
    }

    /** A stricter E0 interpretation does not change the legacy parser or its retained entries. */
    private static boolean strictEconomicMetadata(NbtCompound nbt) {
        if (!nbt.getKeys().equals(Set.of("schema", "stores")) || !nbt.contains("schema", 3)
                || nbt.getInt("schema") != 1 || !(nbt.get("stores") instanceof NbtList entries)
                || entries.size() > CAPACITY || !entries.isEmpty() && entries.getHeldType() != NbtElement.COMPOUND_TYPE)
            return false;
        var chiefs = new HashSet<UUID>(); var positions = new HashSet<BlockPos>();
        for (NbtElement raw : entries) {
            if (!(raw instanceof NbtCompound entry) || !entry.getKeys().equals(Set.of("chief", "pos"))
                    || !entry.contains("chief", 8) || !entry.contains("pos", 4)) return false;
            try {
                UUID chief = UUID.fromString(entry.getString("chief"));
                if (!chief.toString().equals(entry.getString("chief")) || !chiefs.add(chief)
                        || !positions.add(BlockPos.fromLong(entry.getLong("pos")))) return false;
            } catch (IllegalArgumentException malformed) { return false; }
        }
        return true;
    }

    @Override public NbtCompound writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup) {
        nbt.putInt("schema", 1);
        NbtList entries = new NbtList();
        for (var entry : stores.entrySet()) {
            NbtCompound tag = new NbtCompound();
            tag.putString("chief", entry.getKey().toString());
            tag.putLong("pos", entry.getValue().asLong());
            entries.add(tag);
        }
        nbt.put("stores", entries);
        if (!economicOwnershipKnown) {
            if (economicTaint != null) nbt.put(ECONOMIC_TAINT_TAG, economicTaint.copy());
            else {
                var note = new NbtCompound(); note.putInt("schema", 1); note.putString("reason", economicDiagnostic);
                nbt.put(ECONOMIC_TAINT_TAG, note);
            }
        }
        return nbt;
    }

    public BlockPos forChief(UUID chief) { return stores.get(chief); }

    public UUID ownerOf(BlockPos position) {
        for (var entry : stores.entrySet())
            if (entry.getValue().equals(position)) return entry.getKey();
        return null;
    }

    public boolean register(UUID chief, BlockPos position) {
        if (stores.containsValue(position) && !position.equals(stores.get(chief))) return false;
        if (!stores.containsKey(chief) && stores.size() >= CAPACITY) return false;
        stores.put(chief, position.toImmutable());
        markDirty();
        return true;
    }

    public boolean unregister(UUID chief) {
        if (stores.remove(chief) == null) return false;
        markDirty();
        return true;
    }
}
