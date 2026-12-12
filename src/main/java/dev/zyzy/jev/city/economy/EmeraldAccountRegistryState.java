package dev.zyzy.jev.city.economy;

import dev.zyzy.jev.city.CityRegistryState;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import net.minecraft.datafixer.DataFixTypes;
import net.minecraft.nbt.*;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.PersistentState;
import net.minecraft.world.PersistentStateManager;
import net.minecraft.world.World;

/** Current-save ownership index only. No balance, inventory, payment authority or save proof. */
public final class EmeraldAccountRegistryState extends PersistentState {
    public static final String ID = "jev_emerald_accounts_v1";
    public static final int SCHEMA = 3;
    public static final int MAX_ACCOUNTS = CityRegistryState.MAX_CITIES * (CityRegistryState.MAX_RESIDENTS * 3 + 1);
    private static final String OVERWORLD = "minecraft:overworld";
    private static final Type<EmeraldAccountRegistryState> TYPE = new Type<>(
            () -> new EmeraldAccountRegistryState(UUID.randomUUID()),
            EmeraldAccountRegistryState::fromNbt, DataFixTypes.SAVED_DATA_COMMAND_STORAGE);
    public enum Kind { PERSONAL, TREASURY, SAVINGS, ENTERPRISE }

    /** Optional observed food incarnation. It neither enrolls nor authorizes a food endpoint. */
    public record FoodIdentity(UUID journalId, UUID endpointId, UUID incarnation, String birthHash) {
        public FoodIdentity {
            if (journalId == null || endpointId == null || incarnation == null
                    || birthHash == null || !birthHash.matches("[a-f0-9]{64}")) throw invalid("food-identity");
        }
        private NbtCompound toNbt() {
            var n = new NbtCompound(); n.putUuid("journalId", journalId); n.putUuid("endpointId", endpointId);
            n.putUuid("incarnation", incarnation); n.putString("birthHash", birthHash); return n;
        }
        private static FoodIdentity fromNbt(NbtElement value) {
            var n = compound(value); fields(n, Set.of("journalId", "endpointId", "incarnation", "birthHash"));
            return new FoodIdentity(uuid(n, "journalId"), uuid(n, "endpointId"), uuid(n, "incarnation"), string(n, "birthHash"));
        }
    }

    /** Physical address, independent of the claimant's account or custody nonce. */
    public record CustodyKey(Kind kind, String dimension, UUID residentId, BlockPos barrelPos) {
        public CustodyKey {
            validateEndpoint(kind, dimension, residentId, barrelPos);
            // Both account roles claim the same actual barrel address.
            if (kind == Kind.SAVINGS || kind == Kind.ENTERPRISE) kind = Kind.TREASURY;
            if (barrelPos != null) barrelPos = barrelPos.toImmutable();
        }
    }

    public record Account(UUID accountId, Kind kind, UUID cityId, UUID ownerId, UUID custodyId,
                          UUID registrationId, String dimension, UUID residentId, BlockPos barrelPos,
                          FoodIdentity foodIdentity) {
        public Account {
            if (accountId == null || cityId == null || ownerId == null || custodyId == null || registrationId == null
                    || accountId.equals(custodyId) || accountId.equals(registrationId) || custodyId.equals(registrationId))
                throw invalid("account-identity");
            validateEndpoint(kind, dimension, residentId, barrelPos);
            if (kind == Kind.PERSONAL && (!ownerId.equals(residentId)
                    || foodIdentity != null && !foodIdentity.endpointId().equals(residentId))
                    || kind == Kind.TREASURY && !ownerId.equals(cityId)) throw invalid("account-owner");
            if (barrelPos != null) barrelPos = barrelPos.toImmutable();
        }
        public static Account personal(UUID city, UUID resident, FoodIdentity food) {
            return new Account(UUID.randomUUID(), Kind.PERSONAL, city, resident, UUID.randomUUID(),
                    UUID.randomUUID(), OVERWORLD, resident, null, food);
        }
        public static Account treasury(UUID city, BlockPos pos, FoodIdentity food) {
            return new Account(UUID.randomUUID(), Kind.TREASURY, city, city, UUID.randomUUID(),
                    UUID.randomUUID(), OVERWORLD, null, pos, food);
        }
        public static Account savings(UUID city, UUID owner, BlockPos pos, FoodIdentity food) {
            return new Account(UUID.randomUUID(), Kind.SAVINGS, city, owner, UUID.randomUUID(),
                    UUID.randomUUID(), OVERWORLD, null, pos, food);
        }
        public static Account enterprise(UUID city, UUID enterprise, BlockPos pos, FoodIdentity food) {
            return new Account(UUID.randomUUID(), Kind.ENTERPRISE, city, enterprise, UUID.randomUUID(),
                    UUID.randomUUID(), OVERWORLD, null, pos, food);
        }
        public CustodyKey custodyKey() { return new CustodyKey(kind, dimension, residentId, barrelPos); }
        public NbtCompound toNbt() {
            var n = new NbtCompound(); n.putUuid("accountId", accountId); n.putString("kind", kind.name());
            n.putUuid("cityId", cityId); n.putUuid("ownerId", ownerId); n.putUuid("custodyId", custodyId);
            n.putUuid("registrationId", registrationId); n.putString("dimension", dimension);
            if (kind == Kind.PERSONAL) n.putUuid("residentId", residentId);
            else n.putLong("barrelPos", barrelPos.asLong());
            if (foodIdentity != null) n.put("foodIdentity", foodIdentity.toNbt());
            return n;
        }
        public static Account fromNbt(NbtElement value) {
            var n = compound(value);
            final Kind kind;
            try { kind = Kind.valueOf(string(n, "kind")); }
            catch (IllegalArgumentException bad) { throw invalid("account-kind"); }
            var expected = new HashSet<>(Set.of("accountId", "kind", "cityId", "ownerId", "custodyId", "registrationId", "dimension"));
            expected.add(kind == Kind.PERSONAL ? "residentId" : "barrelPos");
            if (n.contains("foodIdentity")) expected.add("foodIdentity");
            fields(n, expected);
            BlockPos pos = null;
            if (kind != Kind.PERSONAL) { type(n, "barrelPos", NbtElement.LONG_TYPE); pos = BlockPos.fromLong(n.getLong("barrelPos")); }
            return new Account(uuid(n, "accountId"), kind, uuid(n, "cityId"), uuid(n, "ownerId"),
                    uuid(n, "custodyId"), uuid(n, "registrationId"), string(n, "dimension"),
                    kind == Kind.PERSONAL ? uuid(n, "residentId") : null, pos,
                    n.contains("foodIdentity") ? FoodIdentity.fromNbt(n.get("foodIdentity")) : null);
        }
    }

    private final UUID saveScopeId;
    private final Map<UUID, Account> accounts = new LinkedHashMap<>();
    private final Map<CustodyKey, UUID> custodyIndex = new HashMap<>();
    private final Map<UUID, UUID> personalIndex = new HashMap<>(), treasuryIndex = new HashMap<>(), savingsIndex = new HashMap<>(),
            enterpriseIndex = new HashMap<>();
    private final Set<UUID> issuedIds = new HashSet<>(), loadedIds = new HashSet<>();
    private final Map<UUID, Integer> personalCounts = new HashMap<>();
    private final Set<UUID> cities = new HashSet<>();
    private final NbtCompound rejectedData;
    private final String diagnostic;

    /** Explicit in-memory construction, useful to pure codec tests. Does not initialize a save. */
    public EmeraldAccountRegistryState(UUID scope) { this(Objects.requireNonNull(scope), null, "ok"); }
    private EmeraldAccountRegistryState(UUID scope, NbtCompound rejected, String reason) {
        saveScopeId = scope; rejectedData = rejected == null ? null : rejected.copy(); diagnostic = reason;
    }
    public UUID saveScopeId() { return saveScopeId; }
    public boolean writable() { return rejectedData == null && saveScopeId != null; }
    public String diagnostic() { return diagnostic; }
    public List<Account> all() { return List.copyOf(accounts.values()); }
    public List<Account> forCity(UUID city) { return accounts.values().stream().filter(a -> a.cityId().equals(city)).toList(); }
    public Account account(UUID id) { return accounts.get(id); }
    public Account personal(UUID resident) { return accounts.get(personalIndex.get(resident)); }
    public Account treasury(UUID city) { return accounts.get(treasuryIndex.get(city)); }
    public Account savings(UUID owner) { return accounts.get(savingsIndex.get(owner)); }
    public Account enterprise(UUID enterprise) { return accounts.get(enterpriseIndex.get(enterprise)); }
    public Account atCustody(CustodyKey key) { return accounts.get(custodyIndex.get(key)); }
    /** Registry read provenance only; not a native write/force/atomic registration proof. */
    public boolean loadedRegistration(UUID id) { return loadedIds.contains(id); }

    /** Null only for confirmed file absence. Queries never create a scope or dirty registration. */
    public static EmeraldAccountRegistryState lookup(ServerWorld world) {
        requireWorld(world);
        return lookup(world.getPersistentStateManager(), file(world));
    }
    static EmeraldAccountRegistryState lookup(PersistentStateManager manager, Path file) {
        var state = manager.get(TYPE, ID);
        if (state != null) return state;
        if (Files.notExists(file)) return null;
        state = new EmeraldAccountRegistryState(null, new NbtCompound(), "economy-registry-locked:unreadable-file");
        manager.set(ID, state); return state;
    }
    public static EmeraldAccountRegistryState initialize(ServerWorld world) {
        requireWorld(world); return initialize(world.getPersistentStateManager(), file(world));
    }
    static EmeraldAccountRegistryState initialize(PersistentStateManager manager, Path file) {
        var state = lookup(manager, file);
        if (state != null) { state.requireWritable(); return state; }
        if (!Files.notExists(file)) throw invalid("registry-file-not-confirmed-missing");
        state = new EmeraldAccountRegistryState(UUID.randomUUID());
        manager.set(ID, state); state.markDirty(); return state;
    }
    private static Path file(ServerWorld world) {
        return world.getServer().getSavePath(WorldSavePath.ROOT).resolve("data/" + ID + ".dat");
    }
    private static void requireWorld(ServerWorld world) {
        if (world == null || !world.getServer().isOnThread()) throw new IllegalStateException("economy-server-thread-required");
        if (!world.getRegistryKey().equals(World.OVERWORLD)) throw invalid("overworld-only");
    }
    private void requireWritable() { if (!writable()) throw new IllegalStateException(diagnostic); }

    public Account register(Account candidate) {
        requireWritable(); Objects.requireNonNull(candidate);
        var existing = accounts.get(candidate.accountId());
        if (existing != null) {
            if (existing.equals(candidate)) return existing;
            throw invalid("account-id-conflict");
        }
        addUnique(candidate); markDirty(); return candidate;
    }
    /** Ordinary same-thread registration: a failed native metadata install must not leave a new account. */
    Account register(Account candidate, Runnable install) {
        if (accounts.containsKey(candidate.accountId())) throw invalid("account-already-registered");
        register(candidate);
        try { install.run(); return candidate; }
        catch (RuntimeException failed) {
            accounts.remove(candidate.accountId()); custodyIndex.remove(candidate.custodyKey());
            issuedIds.remove(candidate.accountId()); issuedIds.remove(candidate.custodyId()); issuedIds.remove(candidate.registrationId());
            if (candidate.kind() == Kind.PERSONAL) {
                personalIndex.remove(candidate.residentId());
                personalCounts.computeIfPresent(candidate.cityId(), (id, count) -> count == 1 ? null : count - 1);
            } else if (candidate.kind() == Kind.SAVINGS) savingsIndex.remove(candidate.ownerId());
            else if (candidate.kind() == Kind.ENTERPRISE) enterpriseIndex.remove(candidate.ownerId());
            else treasuryIndex.remove(candidate.cityId());
            if (accounts.values().stream().noneMatch(a -> a.cityId().equals(candidate.cityId()))) cities.remove(candidate.cityId());
            markDirty(); throw failed;
        }
    }
    private void addUnique(Account a) {
        if (accounts.size() >= MAX_ACCOUNTS
                || !cities.contains(a.cityId()) && cities.size() >= CityRegistryState.MAX_CITIES)
            throw invalid("registry-capacity");
        if (issuedIds.contains(a.accountId()) || issuedIds.contains(a.custodyId()) || issuedIds.contains(a.registrationId())
                || custodyIndex.containsKey(a.custodyKey())) throw invalid("custody-or-registration-conflict");
        if (a.kind() == Kind.PERSONAL) {
            if (personalIndex.containsKey(a.residentId())) throw invalid("personal-already-owned");
            if (personalCounts.getOrDefault(a.cityId(), 0) >= CityRegistryState.MAX_RESIDENTS) throw invalid("personal-capacity");
            var savings = savings(a.ownerId());
            if (savings != null && !savings.cityId().equals(a.cityId())) throw invalid("owner-city-conflict");
        } else if (a.kind() == Kind.SAVINGS) {
            if (savingsIndex.containsKey(a.ownerId())) throw invalid("savings-already-owned");
            var personal = personal(a.ownerId());
            if (personal != null && !personal.cityId().equals(a.cityId())) throw invalid("owner-city-conflict");
            long count = accounts.values().stream().filter(value -> value.kind() == Kind.SAVINGS && value.cityId().equals(a.cityId())).count();
            if (count >= CityRegistryState.MAX_RESIDENTS) throw invalid("savings-capacity");
        } else if (a.kind() == Kind.ENTERPRISE) {
            if (enterpriseIndex.containsKey(a.ownerId())) throw invalid("enterprise-already-owned");
            long count = accounts.values().stream().filter(value -> value.kind() == Kind.ENTERPRISE && value.cityId().equals(a.cityId())).count();
            if (count >= CityRegistryState.MAX_RESIDENTS) throw invalid("enterprise-capacity");
        } else if (treasuryIndex.containsKey(a.cityId())) throw invalid("treasury-already-registered");
        accounts.put(a.accountId(), a); custodyIndex.put(a.custodyKey(), a.accountId());
        issuedIds.add(a.accountId()); issuedIds.add(a.custodyId()); issuedIds.add(a.registrationId()); cities.add(a.cityId());
        if (a.kind() == Kind.PERSONAL) {
            personalIndex.put(a.residentId(), a.accountId()); personalCounts.merge(a.cityId(), 1, Integer::sum);
        } else if (a.kind() == Kind.SAVINGS) savingsIndex.put(a.ownerId(), a.accountId());
        else if (a.kind() == Kind.ENTERPRISE) enterpriseIndex.put(a.ownerId(), a.accountId());
        else treasuryIndex.put(a.cityId(), a.accountId());
    }

    public static EmeraldAccountRegistryState fromNbt(NbtCompound data, RegistryWrapper.WrapperLookup ignored) {
        try {
            fields(data, Set.of("schema", "saveScopeId", "accounts")); type(data, "schema", NbtElement.INT_TYPE);
            int schema = data.getInt("schema");
            if (schema < 1 || schema > SCHEMA) throw invalid("registry-schema");
            var state = new EmeraldAccountRegistryState(uuid(data, "saveScopeId"));
            type(data, "accounts", NbtElement.LIST_TYPE);
            var entries = (NbtList)data.get("accounts");
            if (entries.size() > MAX_ACCOUNTS || !entries.isEmpty() && entries.getHeldType() != NbtElement.COMPOUND_TYPE)
                throw invalid("registry-accounts");
            for (var entry : entries) {
                var a = Account.fromNbt(entry);
                if (schema == 1 && a.kind() == Kind.SAVINGS || schema < 3 && a.kind() == Kind.ENTERPRISE)
                    throw invalid("registry-schema-kind");
                if (state.accounts.containsKey(a.accountId())) throw invalid("duplicate-account");
                state.addUnique(a); state.loadedIds.add(a.accountId());
            }
            state.setDirty(false); return state;
        } catch (IllegalArgumentException | ClassCastException malformed) {
            return new EmeraldAccountRegistryState(null, data, "economy-registry-locked:invalid-data");
        }
    }
    @Override public NbtCompound writeNbt(NbtCompound data, RegistryWrapper.WrapperLookup ignored) {
        if (!writable()) return rejectedData.copy();
        data.putInt("schema", SCHEMA); data.putUuid("saveScopeId", saveScopeId);
        var entries = new NbtList(); accounts.values().stream().sorted(Comparator.comparing(Account::accountId))
                .forEach(a -> entries.add(a.toNbt())); data.put("accounts", entries); return data;
    }
    @Override public void save(File file, RegistryWrapper.WrapperLookup lookup) {
        if (writable()) super.save(file, lookup);
    }
    private static void validateEndpoint(Kind kind, String dimension, UUID resident, BlockPos pos) {
        if (kind == null || !OVERWORLD.equals(dimension)
                || kind == Kind.PERSONAL && (resident == null || pos != null)
                || kind != Kind.PERSONAL && (resident != null || pos == null)) throw invalid("custody-endpoint");
    }
    static NbtCompound compound(NbtElement value) {
        if (!(value instanceof NbtCompound n)) throw invalid("nbt-compound"); return n;
    }
    static void fields(NbtCompound n, Set<String> fields) {
        if (n == null || !n.getKeys().equals(fields)) throw invalid("nbt-fields");
    }
    static void type(NbtCompound n, String key, int type) {
        if (!n.contains(key, type)) throw invalid("nbt-type");
    }
    static UUID uuid(NbtCompound n, String key) {
        type(n, key, NbtElement.INT_ARRAY_TYPE);
        if (n.getIntArray(key).length != 4) throw invalid("nbt-uuid"); return n.getUuid(key);
    }
    static String string(NbtCompound n, String key) { type(n, key, NbtElement.STRING_TYPE); return n.getString(key); }
    static IllegalArgumentException invalid(String detail) { return new IllegalArgumentException("economy-" + detail); }
}
