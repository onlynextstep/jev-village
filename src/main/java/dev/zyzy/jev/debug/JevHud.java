package dev.zyzy.jev.debug;

import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.entity.mob.PillagerEntity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.fabricmc.loader.api.FabricLoader;

import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Server-thread-only subscriptions. No client classes or remote calls. */
public final class JevHud {
    private static final Map<MinecraftServer, Map<UUID, Subscription>> SUBSCRIPTIONS = new HashMap<>();
    private record Subscription(UUID lockedEntity, boolean village) { }
    private JevHud() { }

    public static void initialize() {
        PayloadTypeRegistry.playS2C().register(JevDebugPayload.ID, JevDebugPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(VillageHudPayload.ID, VillageHudPayload.CODEC);
        CommandRegistrationCallback.EVENT.register((dispatcher, access, environment) -> dispatcher.register(
                CommandManager.literal("jev").requires(source -> source.hasPermissionLevel(2))
                        .then(CommandManager.literal("hud")
                                .executes(context -> toggle(context.getSource().getPlayerOrThrow()))
                                .then(CommandManager.literal("village").executes(context ->
                                        watchVillage(context.getSource().getPlayerOrThrow())))
                                .then(CommandManager.literal("nearest").executes(context ->
                                        lockNearest(context.getSource().getPlayerOrThrow())))
                                .then(CommandManager.literal("off").executes(context ->
                                        disable(context.getSource().getPlayerOrThrow()))))));
        ServerTickEvents.END_SERVER_TICK.register(JevHud::tick);
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            var subscriptions = SUBSCRIPTIONS.get(server);
            if (subscriptions != null) subscriptions.remove(handler.player.getUuid());
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> SUBSCRIPTIONS.remove(server));
        if (FabricLoader.getInstance().isDevelopmentEnvironment()) {
            CommandRegistrationCallback.EVENT.register((dispatcher, access, environment) -> dispatcher.register(
                    CommandManager.literal("jev").requires(source -> source.hasPermissionLevel(2))
                            .then(CommandManager.literal("hud").then(CommandManager.literal("status").executes(context -> {
                                var player = context.getSource().getPlayerOrThrow();
                                var registered = SUBSCRIPTIONS.get(player.getServer());
                                String status = "hudCanSend=" + ServerPlayNetworking.canSend(player, JevDebugPayload.ID)
                                        + " hudSubscribed=" + (registered != null && registered.containsKey(player.getUuid()));
                                context.getSource().sendFeedback(() -> Text.literal(status), false);
                                return 1;
                            })))));
        }
    }

    private static Map<UUID, Subscription> subscriptions(ServerPlayerEntity player) {
        return SUBSCRIPTIONS.computeIfAbsent(player.getServer(), ignored -> new HashMap<>());
    }

    private static boolean supported(ServerPlayerEntity player) {
        if (ServerPlayNetworking.canSend(player, JevDebugPayload.ID)) return true;
        player.sendMessage(Text.literal("Jev HUD requires the Jev client mod."), false);
        return false;
    }

    private static int toggle(ServerPlayerEntity player) {
        if (subscriptions(player).containsKey(player.getUuid())) return disable(player);
        if (!supported(player)) return 0;
        subscriptions(player).put(player.getUuid(), new Subscription(null, false));
        player.sendMessage(Text.literal("Jev HUD: look at a Pillager within 32 blocks; /jev hud to disable."), false);
        return 1;
    }

    private static int lockNearest(ServerPlayerEntity player) {
        if (!supported(player)) return 0;
        var target = player.getServerWorld().getEntitiesByClass(PillagerEntity.class,
                        player.getBoundingBox().expand(32), entity -> entity.isAlive()
                                && player.squaredDistanceTo(entity) <= 1024).stream()
                .min(Comparator.comparingDouble(player::squaredDistanceTo)).orElse(null);
        if (target == null) {
            disable(player);
            player.sendMessage(Text.literal("Jev HUD: no living Pillager within 32 blocks."), false);
            return 0;
        }
        subscriptions(player).put(player.getUuid(), new Subscription(target.getUuid(), false));
        player.sendMessage(Text.literal("Jev HUD locked: " + target.getUuid()), false);
        return 1;
    }

    private static int watchVillage(ServerPlayerEntity player) {
        if (!ServerPlayNetworking.canSend(player, VillageHudPayload.ID)) {
            player.sendMessage(VillageGuide.label("client",
                    "Install Jev Village 0.2.0+ on the client or use /jev nearby."), false);
            return 0;
        }
        subscriptions(player).put(player.getUuid(), new Subscription(null, true));
        ServerPlayNetworking.send(player, VillageHudPayload.capture(player));
        return 1;
    }

    private static int disable(ServerPlayerEntity player) {
        subscriptions(player).remove(player.getUuid());
        send(player, "");
        return 1;
    }

    private static void tick(MinecraftServer server) {
        if (server.getTicks() % 10 != 0) return;
        var subscriptions = SUBSCRIPTIONS.get(server);
        if (subscriptions == null) return;
        subscriptions.entrySet().removeIf(entry -> {
            var player = server.getPlayerManager().getPlayer(entry.getKey());
            if (player == null) return true;
            if (!player.hasPermissionLevel(2) || !player.isAlive()) {
                send(player, "");
                return true;
            }
            var subscription = entry.getValue();
            if (subscription.village()) {
                if (!ServerPlayNetworking.canSend(player, VillageHudPayload.ID)) return true;
                ServerPlayNetworking.send(player, VillageHudPayload.capture(player));
                return false;
            }
            if (!ServerPlayNetworking.canSend(player, JevDebugPayload.ID)) return true;
            PillagerEntity target;
            if (subscription.lockedEntity() == null) {
                var start = player.getEyePos();
                var end = start.add(player.getRotationVec(1.0F).multiply(32));
                target = player.getServerWorld().getEntitiesByClass(PillagerEntity.class,
                                player.getBoundingBox().expand(32), entity -> entity.isAlive()
                                        && player.squaredDistanceTo(entity) <= 1024 && player.canSee(entity)
                                        && entity.getBoundingBox().expand(0.2).raycast(start, end).isPresent())
                        .stream().min(Comparator.comparingDouble(player::squaredDistanceTo)).orElse(null);
            } else {
                var entity = player.getServerWorld().getEntity(subscription.lockedEntity());
                target = entity instanceof PillagerEntity pillager && pillager.isAlive()
                        && player.squaredDistanceTo(pillager) <= 1024 ? pillager : null;
            }
            if (target == null) {
                send(player, "");
                return subscription.lockedEntity() != null;
            }
            String name = target.getName().getString().replaceAll("[\\p{Cntrl}§]", "");
            if (name.length() > 80) name = name.substring(0, 80);
            String snapshot = "name=" + name + "\n" + ((PillagerDebugAccess) target).jev$debug();
            send(player, snapshot.substring(0, Math.min(snapshot.length(), JevDebugPayload.MAX_LENGTH)));
            return false;
        });
    }

    private static void send(ServerPlayerEntity player, String snapshot) {
        if (ServerPlayNetworking.canSend(player, JevDebugPayload.ID)) {
            ServerPlayNetworking.send(player, new JevDebugPayload(snapshot));
        }
    }
}
