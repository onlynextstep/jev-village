package dev.zyzy.jev.debug;

import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.text.Text;

/** Keep diagnostic JSON on the console when it cannot safely fit a single chat component. */
public final class CommandReport {
    private CommandReport() { }

    // A UTF-16 unit requires at most three bytes in NBT's modified UTF-8 representation.
    static boolean fitsChat(String json) {
        return json.length() <= 20_000;
    }

    public static void send(ServerCommandSource source, String json) {
        // Command blocks have no entity either. Only the real server output bypasses the limit.
        source.sendFeedback(() -> fitsChat(json) || source.withOutput(source.getServer()) == source ? Text.literal(json)
                : VillageGuide.label("large", "Long report. Use the server console for details or /jev town for a summary."), false);
    }
}
