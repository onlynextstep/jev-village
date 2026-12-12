package dev.zyzy.jev.debug;

import dev.zyzy.jev.city.ResidentFoodAccess;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.text.TextCodecs;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.List;

/** A short list of translated lines, produced only for subscribed operators. */
public record VillageHudPayload(List<Text> lines) implements CustomPayload {
    private static final int MAX_RESIDENTS = 5;
    public static final Id<VillageHudPayload> ID = new Id<>(Identifier.of("jev_minecraft", "village_hud"));
    public static final PacketCodec<RegistryByteBuf, VillageHudPayload> CODEC = PacketCodec.tuple(
            TextCodecs.REGISTRY_PACKET_CODEC.collect(PacketCodecs.toList(MAX_RESIDENTS + 1)),
            VillageHudPayload::lines, VillageHudPayload::new);

    public VillageHudPayload {
        lines = List.copyOf(lines);
    }

    @Override public Id<VillageHudPayload> getId() { return ID; }

    static VillageHudPayload capture(ServerPlayerEntity player) {
        var residents = VillageGuide.residents(player.getServerWorld(), player.getPos());
        var rows = new ArrayList<Text>();
        int shown = Math.min(MAX_RESIDENTS, residents.size());
        rows.add(VillageGuide.label("watch_title", "JEV  /  VILLAGE    %s of %s", shown, residents.size()));
        if (residents.isEmpty()) rows.add(VillageGuide.label("none", "No villagers within %s blocks", 32));
        for (var resident : residents.subList(0, shown)) {
            var activity = ((VillagerDebugAccess) resident).jev$activitySnapshot();
            var row = Text.empty().append(VillageGuide.role(resident)).append("  ")
                    .append(VillageGuide.health(resident)).append("  ")
                    .append(VillageGuide.visibleActivity(resident, activity)).append("  ")
                    .append(VillageGuide.provider(activity).formatted(Formatting.GRAY));
            var food = ((ResidentFoodAccess) resident).jev$foodState();
            if (food.writable() && food.city() != null && food.pending()) {
                row.append("  ").append(VillageGuide.label("food." + food.hungerPhase(), food.hungerPhase())
                        .formatted(Formatting.GOLD));
            }
            rows.add(row);
        }
        return new VillageHudPayload(rows);
    }
}
