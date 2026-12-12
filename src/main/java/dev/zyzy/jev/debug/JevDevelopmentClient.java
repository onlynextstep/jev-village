package dev.zyzy.jev.debug;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.server.command.CommandManager;
import net.minecraft.text.Text;
import net.minecraft.util.WorldSavePath;

/** Local development recovery commands, never registered by a production client or dedicated server. */
@Environment(EnvType.CLIENT)
public final class JevDevelopmentClient implements ClientModInitializer {
    private boolean waitingForRespawn;
    private int respawnWaitTicks;
    // Published by the client thread so a server command need not wait on that thread.
    private volatile ClientStatus clientStatus = new ClientStatus("unknown", false, Float.NaN);
    private record ClientStatus(String screen, boolean paused, float health) {}

    @Override
    public void onInitializeClient() {
        if (!FabricLoader.getInstance().isDevelopmentEnvironment()) return;

        MinecraftClient client = MinecraftClient.getInstance();
        CommandRegistrationCallback.EVENT.register((dispatcher, access, environment) -> {
            if (!environment.integrated) return;
            dispatcher.register(CommandManager.literal("jevtest")
                    .requires(source -> source.hasPermissionLevel(2)
                            && source.getServer() == client.getServer())
                    .then(CommandManager.literal("status").executes(context -> {
                        String folder = context.getSource().getServer().getSavePath(WorldSavePath.ROOT)
                                .toAbsolutePath().normalize().getFileName().toString();
                        ClientStatus status = clientStatus;
                        context.getSource().sendFeedback(() -> Text.literal("worldFolder=" + folder
                                + " screen=" + status.screen() + " paused=" + status.paused()
                                + " health=" + status.health() + " " + JevHudClient.developmentStatus()), false);
                        return 1;
                    }))
                    .then(CommandManager.literal("resume").executes(context -> {
                        client.execute(() -> {
                            if (client.world != null && client.player != null && !client.player.isDead()) {
                                client.setScreen(null);
                            }
                        });
                        context.getSource().sendFeedback(() -> Text.literal("Development resume queued; use respawn if dead."), false);
                        return 1;
                    }))
                    .then(CommandManager.literal("respawn").executes(context -> {
                        client.execute(() -> {
                            if (client.world == null || client.player == null) return;
                            if (client.player.isDead()) {
                                waitingForRespawn = true;
                                respawnWaitTicks = 200;
                                client.player.requestRespawn();
                            } else {
                                client.setScreen(null);
                            }
                        });
                        context.getSource().sendFeedback(() -> Text.literal("Development respawn queued."), false);
                        return 1;
                    }))
                    .then(CommandManager.literal("quit").executes(context -> {
                        client.execute(client::scheduleStop);
                        return 1;
                    }))
                    .then(CommandManager.literal("reconnect").executes(context -> {
                        String folder = context.getSource().getServer().getSavePath(WorldSavePath.ROOT)
                                .toAbsolutePath().normalize().getFileName().toString();
                        if (!folder.equals("MCP-AI-Test")) {
                            context.getSource().sendError(Text.literal("Development reconnect is restricted to MCP-AI-Test."));
                            return 0;
                        }
                        context.getSource().sendFeedback(() -> Text.literal("Development disconnect and reopen queued."), false);
                        client.execute(() -> {
                            // Match GameMenuScreen: close the play connection before waiting for
                            // the integrated server to stop; disconnect() alone does not request it.
                            if (client.world != null) client.world.disconnect();
                            client.disconnect();
                            client.createIntegratedServerLoader().start(folder, () -> client.setScreen(null));
                        });
                        return 1;
                    })));
        });

        ClientTickEvents.END_CLIENT_TICK.register(current -> {
            clientStatus = new ClientStatus(current.currentScreen == null ? "none"
                    : current.currentScreen.getClass().getSimpleName(), current.isPaused(),
                    current.player == null ? Float.NaN : current.player.getHealth());
            if (!waitingForRespawn) return;
            if (current.world == null || current.player == null || --respawnWaitTicks <= 0) {
                waitingForRespawn = false;
            } else if (!current.player.isDead()) {
                // setScreen(null) while dead would reopen DeathScreen in 1.21.1 Yarn.
                waitingForRespawn = false;
                current.setScreen(null);
            }
        });
    }
}
