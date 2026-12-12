package dev.zyzy.jev.memory;

import net.minecraft.nbt.*;
import java.util.*;

/** Strict schema codec. Parent belongs to vanilla; only our namespaced subtree changes. */
public final class IndividualStateNbt {
    public static final String KEY = "jev_minecraft";
    private IndividualStateNbt() {}
    public static IndividualState read(NbtCompound parent, UUID owner, long now) {
        IndividualState state = IndividualState.defaults(owner);
        if (!parent.contains(KEY)) return state;
        if (!parent.contains(KEY, NbtElement.COMPOUND_TYPE)) { state.note("invalid-root"); return state; }
        NbtCompound nbt = parent.getCompound(KEY);
        if (!nbt.contains("schema", NbtElement.INT_TYPE)) { state.note("invalid-schema-reset"); return state; }
        int schema = nbt.getInt("schema");
        if (schema != 0 && schema != 1) { state.note("unsupported-schema-reset"); return state; }
        if (!nbt.containsUuid("owner") || !owner.equals(nbt.getUuid("owner"))) { state.note("owner-mismatch-reset"); return state; }
        if (nbt.contains("personality", NbtElement.STRING_TYPE)) {
            try { state.personality = IndividualState.Personality.valueOf(nbt.getString("personality")); }
            catch (IllegalArgumentException invalid) { state.note("invalid-personality"); }
        } else state.note("invalid-personality");
        state.bravery = scalar(nbt, schema == 0 ? "courage" : "bravery", state.bravery, state);
        state.aggression = scalar(nbt, "aggression", state.aggression, state);
        if (schema == 0) state.note("migrated-v0");
        else {
            if (!nbt.contains("savedAt", NbtElement.LONG_TYPE) || nbt.getLong("savedAt") < 0) {
                state.note("invalid-saved-at"); return state;
            }
            if (nbt.getLong("savedAt") > now) {
                state.note("clock-rollback"); return state;
            }
            readSocial(nbt, "relationships", state.relationships, -100, 100, state, now);
            readSocial(nbt, "reputations", state.reputations, 0, 100, state, now);
            NbtList memories = list(nbt, "memories", state);
            if (memories.size() > IndividualState.MEMORY_CAPACITY) state.note("capacity-truncated");
            for (int i = 0; i < Math.min(memories.size(), IndividualState.MEMORY_CAPACITY); i++) {
                NbtCompound entry = memories.getCompound(i);
                if (!identityAndTime(entry, owner, now, IndividualState.MEMORY_TTL)
                        || !entry.contains("event", NbtElement.STRING_TYPE) || !"ATTACKED".equals(entry.getString("event"))
                        || !entry.contains("source", NbtElement.STRING_TYPE) || !"DIRECT_DAMAGE".equals(entry.getString("source"))
                        || !validScalar(entry, "strength")) { state.note("invalid-memory"); continue; }
                UUID subject = entry.getUuid("subject");
                var value = new IndividualState.Memory(subject, entry.getDouble("strength"), entry.getLong("occurred"), entry.getLong("expires"));
                var old = state.memories.get(subject);
                if (old == null || value.occurred() >= old.occurred()) state.memories.put(subject, value);
            }
        }
        state.prune(now); return state;
    }
    private static double scalar(NbtCompound nbt, String key, double fallback, IndividualState state) {
        if (validScalar(nbt, key)) return nbt.getDouble(key);
        state.note("invalid-scalar"); return fallback;
    }
    private static boolean validScalar(NbtCompound nbt, String key) {
        if (!nbt.contains(key, NbtElement.DOUBLE_TYPE)) return false;
        double value = nbt.getDouble(key);
        return Double.isFinite(value) && value >= 0 && value <= 1;
    }
    private static NbtList list(NbtCompound parent, String key, IndividualState state) {
        if (!parent.contains(key, NbtElement.LIST_TYPE)) { state.note("invalid-list"); return new NbtList(); }
        NbtElement raw = parent.get(key);
        if (!(raw instanceof NbtList list) || !list.isEmpty() && list.getHeldType() != NbtElement.COMPOUND_TYPE) {
            state.note("invalid-list"); return new NbtList();
        }
        return list;
    }
    private static boolean identityAndTime(NbtCompound nbt, UUID owner, long now, long ttl) {
        return nbt.containsUuid("subject") && !owner.equals(nbt.getUuid("subject"))
                && nbt.contains("occurred", NbtElement.LONG_TYPE) && nbt.contains("expires", NbtElement.LONG_TYPE)
                && IndividualState.validTime(nbt.getLong("occurred"), nbt.getLong("expires"), now, ttl);
    }
    private static void readSocial(NbtCompound nbt, String key, Map<UUID, IndividualState.Social> values,
                                   int min, int max, IndividualState state, long now) {
        NbtList list = list(nbt, key, state);
        if (list.size() > IndividualState.SOCIAL_CAPACITY) state.note("capacity-truncated");
        for (int i = 0; i < Math.min(list.size(), IndividualState.SOCIAL_CAPACITY); i++) {
            NbtCompound entry = list.getCompound(i);
            if (!identityAndTime(entry, state.owner(), now, IndividualState.SOCIAL_TTL)
                    || !entry.contains("score", NbtElement.INT_TYPE)
                    || entry.getInt("score") < min || entry.getInt("score") > max) { state.note("invalid-social"); continue; }
            UUID subject = entry.getUuid("subject");
            var value = new IndividualState.Social(subject, entry.getInt("score"), entry.getLong("occurred"), entry.getLong("expires"));
            var old = values.get(subject);
            if (old == null || value.occurred() >= old.occurred()) values.put(subject, value);
        }
    }
    public static void write(NbtCompound parent, IndividualState state, long now) {
        state.prune(now);
        NbtCompound nbt = new NbtCompound();
        nbt.putInt("schema", 1); nbt.putUuid("owner", state.owner()); nbt.putLong("savedAt", now);
        nbt.putString("personality", state.personality.name());
        nbt.putDouble("bravery", state.bravery); nbt.putDouble("aggression", state.aggression);
        nbt.put("relationships", socialList(state.relationships)); nbt.put("reputations", socialList(state.reputations));
        NbtList memories = new NbtList();
        state.memories.values().stream().sorted(Comparator.comparing(e -> e.subject().toString())).forEach(value -> {
            NbtCompound entry = identity(value.subject(), value.occurred(), value.expires());
            entry.putString("event", "ATTACKED"); entry.putString("source", "DIRECT_DAMAGE");
            entry.putDouble("strength", value.strength()); memories.add(entry);
        });
        nbt.put("memories", memories); parent.put(KEY, nbt);
    }
    private static NbtList socialList(Map<UUID, IndividualState.Social> values) {
        NbtList list = new NbtList();
        values.values().stream().sorted(Comparator.comparing(e -> e.subject().toString())).forEach(value -> {
            NbtCompound entry = identity(value.subject(), value.occurred(), value.expires());
            entry.putInt("score", value.score()); list.add(entry);
        });
        return list;
    }
    private static NbtCompound identity(UUID subject, long occurred, long expires) {
        NbtCompound nbt = new NbtCompound(); nbt.putUuid("subject", subject);
        nbt.putLong("occurred", occurred); nbt.putLong("expires", expires); return nbt;
    }
}
