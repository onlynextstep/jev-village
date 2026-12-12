package dev.zyzy.jev.city;

import dev.zyzy.jev.city.durability.FoodSaveObserver;
import dev.zyzy.jev.city.durability.ProbeReceipt;
import net.minecraft.block.entity.BarrelBlockEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.util.ArrayDeque;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Opt-in development owner; this service never changes stock, food, orders or API intent. */
public final class CityFoodSaveProbe {
    private static final Map<MinecraftServer, CityFoodSaveProbe> ACTIVE = new IdentityHashMap<>();
    private static final int MAX_ENDPOINTS = 128, MAX_WITNESSES = 64;
    private final MinecraftServer owner;
    private final UUID cityId, probeId;
    private final FoodSaveObserver.Session session;
    // Only immutable endpoint metadata and receipts are retained; never entities, inventories or NBT.
    private final Map<UUID, CityFoodSaveProbeState.Metadata> endpoints = new LinkedHashMap<>();
    private final ArrayDeque<Object> witnesses = new ArrayDeque<>();
    private long witnessesEvicted;
    private boolean closed;

    private CityFoodSaveProbe(MinecraftServer owner, UUID cityId, UUID probeId) {
        this.owner = owner; this.cityId = cityId; this.probeId = probeId;
        session = FoodSaveObserver.open(owner, owner.getSavePath(WorldSavePath.ROOT).toAbsolutePath().normalize());
        if (session.status().workers() == 0) {
            session.close();
            throw new IllegalStateException("probe-storage-unavailable-restart-required");
        }
    }

    public static Object start(ServerWorld world, CityRegistryState.City city, UUID requestedProbe) {
        requireOverworld(world);
        if (!FoodSaveObserver.enabled()) throw new IllegalStateException("probe-disabled-development-env-required");
        if (city == null) throw new IllegalArgumentException("city-not-found");
        if (ACTIVE.containsKey(world.getServer())) throw new IllegalStateException("probe-already-active");
        CityFoodSaveProbe probe = new CityFoodSaveProbe(world.getServer(), city.id(),
                requestedProbe == null ? UUID.randomUUID() : requestedProbe);
        ACTIVE.put(world.getServer(), probe);
        return probe.inspect();
    }

    public static Object status(MinecraftServer server) {
        CityFoodSaveProbe probe = ACTIVE.get(server);
        return probe == null ? Map.of("active",false,"developmentEnabled",FoodSaveObserver.enabled(),
                "economicReceipt",false,"defaultEnabled",false) : probe.inspect();
    }

    private Object inspect() {
        Map<String,Object> answer = new LinkedHashMap<>();
        answer.put("active",!closed); answer.put("scope","development-save-probe-not-economic-transaction");
        answer.put("economicReceipt",false); answer.put("city",cityId); answer.put("probe",probeId);
        answer.put("saveRoot",owner.getSavePath(WorldSavePath.ROOT).toAbsolutePath().normalize().toString());
        answer.put("map",owner.getSavePath(WorldSavePath.ROOT).toAbsolutePath().normalize().getFileName().toString());
        answer.put("observer",session.status()); answer.put("endpoints",Map.copyOf(endpoints));
        answer.put("recentWitnesses",List.copyOf(witnesses)); answer.put("witnessesEvicted",witnessesEvicted);
        answer.put("confirmationScope","actual-storage-write-and-sync-only; serializer-preview-is-not-durable");
        return answer;
    }

    public static Object sync(MinecraftServer server) {
        CityFoodSaveProbe probe = active(server);
        int queued = probe.session.requestSync();
        return Map.of("queuedWorkers",queued,"confirmed",false,"blocking",false,
                "scope","request-is-not-save-confirmation");
    }

    public static void tick(MinecraftServer server) {
        CityFoodSaveProbe probe = ACTIVE.get(server);
        if (probe == null || probe.closed) return;
        for (Object witness : probe.session.drain(16)) {
            if (probe.witnesses.size() == MAX_WITNESSES) { probe.witnesses.removeFirst(); probe.witnessesEvicted++; }
            probe.witnesses.addLast(witness);
        }
    }

    public static Object stop(MinecraftServer server) {
        CityFoodSaveProbe probe = ACTIVE.get(server);
        if (probe == null) return status(server);
        probe.closed = true; probe.session.close();
        Object answer = probe.inspect(); ACTIVE.remove(server); return answer;
    }

    public static void close(MinecraftServer server) { stop(server); }
    public static void release(MinecraftServer server) {
        CityFoodSaveProbe probe = ACTIVE.remove(server);
        if (probe != null) { probe.closed = true; probe.session.close(); }
    }

    public static Object resident(ServerWorld world, CityRegistryState.City city, VillagerEntity resident,
                                  boolean stamp, boolean watch) {
        requireOverworld(world);
        if (city == null || resident.getWorld() != world || !resident.isAlive() || resident.isRemoved()
                || !Boolean.TRUE.equals(city.residents().get(resident.getUuid())) || !city.contains(resident.getBlockPos()))
            throw new IllegalArgumentException("probe-original-loaded-city-resident-required");
        CityFoodSaveProbeState state = ((CityFoodSaveProbeAccess)resident).jev$saveProbeState();
        var metadata = new CityFoodSaveProbeState.Metadata("resident",city.id(),
                world.getRegistryKey().getValue().toString(),resident.getUuid(),null,null,null);
        if (stamp || watch) active(world.getServer()).watchEndpoint(city.id(),state,resident.getUuid(),metadata,stamp);
        NbtCompound serialized = resident.writeNbt(new NbtCompound());
        Map<String,Object> answer = endpoint(world,state,serialized);
        answer.put("residentUUID",resident.getUuid().toString()); answer.put("entityBlockPos",pos(resident.getBlockPos()));
        answer.put("entityChunk",Map.of("x",resident.getBlockPos().getX()>>4,"z",resident.getBlockPos().getZ()>>4));
        return answer;
    }

    public static Object barrel(ServerWorld world, CityRegistryState.City city, BlockPos position,
                                boolean stamp, boolean watch) {
        requireOverworld(world);
        if (city == null || !city.barrels().contains(position) || !city.allowsEdit(position))
            throw new IllegalArgumentException("probe-registered-city-barrel-required");
        var view = new LoadedBlockView(world);
        if (!(view.getBlockEntity(position) instanceof BarrelBlockEntity barrel) || !view.complete()
                || barrel.isRemoved() || barrel.getLootTable() != null)
            throw new IllegalArgumentException("probe-real-loaded-explicit-barrel-required");
        CityFoodSaveProbeState state = ((CityFoodSaveProbeAccess)barrel).jev$saveProbeState();
        UUID endpoint = state.receipt() == null ? UUID.randomUUID() : state.receipt().endpointId();
        var metadata = new CityFoodSaveProbeState.Metadata("barrel",city.id(),world.getRegistryKey().getValue().toString(),
                null,position.getX(),position.getY(),position.getZ());
        if (stamp || watch) {
            active(world.getServer()).watchEndpoint(city.id(),state,endpoint,metadata,stamp);
            if (stamp) barrel.markDirty();
        }
        NbtCompound serialized = barrel.createNbtWithIdentifyingData(world.getRegistryManager());
        Map<String,Object> answer = endpoint(world,state,serialized);
        answer.put("blockPos",pos(position)); answer.put("blockChunk",Map.of("x",position.getX()>>4,"z",position.getZ()>>4));
        return answer;
    }

    private void watchEndpoint(UUID requestedCity, CityFoodSaveProbeState state, UUID endpoint,
                               CityFoodSaveProbeState.Metadata metadata, boolean stamp) {
        if (!cityId.equals(requestedCity)) throw new IllegalArgumentException("probe-city-scope-changed");
        if (!state.writable()) throw new IllegalStateException(state.diagnostic());
        var old = endpoints.get(endpoint);
        if (old != null && !old.equals(metadata)) throw new IllegalStateException("probe-duplicate-endpoint-identity");
        if (old == null && endpoints.size() == MAX_ENDPOINTS) throw new IllegalStateException("probe-endpoint-capacity");
        ProbeReceipt receipt = stamp ? state.preview(probeId,endpoint,metadata) : state.receipt();
        if (receipt == null || !receipt.probeId().equals(probeId) || !receipt.endpointId().equals(endpoint)
                || !stamp && !metadata.equals(state.metadata())) throw new IllegalStateException("probe-receipt-scope-changed");
        if (!session.watch(receipt)) throw new IllegalStateException("probe-observer-watch-rejected");
        if (stamp) state.apply(receipt,metadata);
        endpoints.put(endpoint,metadata);
    }

    private static Map<String,Object> endpoint(ServerWorld world, CityFoodSaveProbeState state, NbtCompound serialized) {
        Map<String,Object> answer = new LinkedHashMap<>();
        answer.put("scope","development-receipt-not-economic"); answer.put("economicReceipt",false);
        answer.put("worldTick",world.getTime()); answer.put("dimension",world.getRegistryKey().getValue().toString());
        answer.put("saveRoot",world.getServer().getSavePath(WorldSavePath.ROOT).toAbsolutePath().normalize().toString());
        answer.put("map",world.getServer().getSavePath(WorldSavePath.ROOT).toAbsolutePath().normalize().getFileName().toString());
        answer.put("diagnostic",state.diagnostic()); answer.put("receipt",state.receipt()); answer.put("metadata",state.metadata());
        answer.put("serializerPreview",serialized.get(ProbeReceipt.TAG)==null?"absent":serialized.get(ProbeReceipt.TAG).toString());
        answer.put("previewIsDurable",false); return answer;
    }

    private static CityFoodSaveProbe active(MinecraftServer server) {
        CityFoodSaveProbe probe = ACTIVE.get(server);
        if (probe == null || probe.closed) throw new IllegalStateException("probe-not-explicitly-started");
        return probe;
    }
    private static void requireOverworld(ServerWorld world) {
        if (!world.getRegistryKey().equals(World.OVERWORLD)) throw new IllegalArgumentException("probe-overworld-only");
    }
    private static Map<String,Integer> pos(BlockPos p) { return Map.of("x",p.getX(),"y",p.getY(),"z",p.getZ()); }
}
