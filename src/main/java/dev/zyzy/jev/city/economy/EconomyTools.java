package dev.zyzy.jev.city.economy;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.command.ServerCommandSource;

/** Manual test transactions are for Loom runs only, never a player's production command tree. */
final class EconomyTools {
    private EconomyTools() { }

    static boolean inDevelopment(ServerCommandSource source) {
        return source.hasPermissionLevel(2) && FabricLoader.getInstance().isDevelopmentEnvironment();
    }
}
