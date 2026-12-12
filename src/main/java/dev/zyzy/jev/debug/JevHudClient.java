package dev.zyzy.jev.debug;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;
import net.fabricmc.loader.api.FabricLoader;

import java.util.List;

/** Rendering consumes only the last immutable server payload, never integrated-server entities. */
@Environment(EnvType.CLIENT)
public final class JevHudClient implements ClientModInitializer {
    private List<String> lines = List.of();
    private List<Text> village = List.of();
    private long receivedNanos;
    private long receivedPackets;
    private int disconnects;
    private int linesAtLastDisconnect;
    private static volatile String developmentStatus = "hudClient=uninitialized";

    /** Immutable diagnostic publication; callers must not access client mutable state from the server. */
    public static String developmentStatus() { return developmentStatus; }

    private void publishDevelopmentStatus() {
        if (FabricLoader.getInstance().isDevelopmentEnvironment()) {
            developmentStatus = "hudClient=enabled hudLines=" + lines.size() + " hudPackets=" + receivedPackets
                    + " hudDisconnects=" + disconnects + " hudLinesBeforeDisconnect=" + linesAtLastDisconnect;
        }
    }

    @Override public void onInitializeClient() {
        if (FabricLoader.getInstance().isDevelopmentEnvironment()
                && "1".equals(System.getenv("JEV_TEST_NO_HUD"))) {
            developmentStatus = "hudClient=disabled-by-test hudLines=0 hudPackets=0 hudDisconnects=0";
            return;
        }
        publishDevelopmentStatus();
        ClientPlayNetworking.registerGlobalReceiver(VillageHudPayload.ID, (payload, context) ->
                context.client().execute(() -> {
                    village = payload.lines();
                    lines = List.of();
                    receivedNanos = System.nanoTime();
                }));
        ClientPlayNetworking.registerGlobalReceiver(JevDebugPayload.ID, (payload, context) ->
                context.client().execute(() -> {
                    village = List.of();
                    lines = HudSnapshotFormatter.format(payload.snapshot());
                    receivedNanos = System.nanoTime();
                    receivedPackets++;
                    publishDevelopmentStatus();
                }));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            linesAtLastDisconnect = lines.size();
            lines = List.of();
            village = List.of();
            receivedNanos = 0;
            disconnects++;
            publishDevelopmentStatus();
        });
        HudRenderCallback.EVENT.register((drawContext, tickCounter) -> {
            var client = MinecraftClient.getInstance();
            if (client.player == null || client.world == null || client.options.hudHidden
                    || System.nanoTime() - receivedNanos > 3_000_000_000L) return;
            if (!village.isEmpty()) {
                drawVillage(drawContext, client);
                return;
            }
            if (lines.isEmpty()) return;
            int width = Math.max(0, Math.min(client.getWindow().getScaledWidth() - 16, 660));
            if (width < 80) return;
            int y = 8;
            drawContext.fill(5, 5, width + 11, 11 + lines.size() * 11, 0xB0000000);
            for (String line : lines) {
                drawContext.drawTextWithShadow(client.textRenderer,
                        client.textRenderer.trimToWidth(line, width), 8, y, 0xFFFFFF);
                y += 11;
            }
        });
    }

    private void drawVillage(DrawContext draw, MinecraftClient client) {
        var font = client.textRenderer;
        int width = Math.min(client.getWindow().getScaledWidth() - 32,
                Math.max(152, village.stream().mapToInt(font::getWidth).max().orElse(0)));
        if (width < 72) return;
        int right = 20 + width;
        int bottom = 24 + 13 * (village.size() - 1);
        draw.fill(6, 6, right, bottom, 0xDC102523);
        draw.fill(6, 6, right, 22, 0xED15433D);
        draw.fill(6, 6, 8, bottom, 0xFF63E5AE);
        for (int i = 0; i < village.size(); i++) {
            int y = i == 0 ? 10 : 25 + (i - 1) * 13;
            var wrapped = font.wrapLines(village.get(i), width);
            if (!wrapped.isEmpty()) draw.drawTextWithShadow(font, wrapped.getFirst(), 13, y,
                    i == 0 ? 0xFFAAF6CD : 0xFFEBF4EF);
        }
    }
}
