package dev.zyzy.jev.city.economy;

import dev.zyzy.jev.debug.CommandReport;
import com.google.gson.Gson;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.text.Text;
import java.util.function.Supplier;
import static net.minecraft.server.command.CommandManager.*;

/** Opt-in autonomous observation; no command specifies a model's direction or amount. */
public final class EmeraldSavingsCommands {
    private EmeraldSavingsCommands() { }
    private static int report(ServerCommandSource source, Supplier<Object> action) {
        try {
            String result = new Gson().toJson(action.get()); CommandReport.send(source, result); return 1;
        } catch (IllegalArgumentException | IllegalStateException rejected) {
            source.sendError(Text.literal(rejected.getMessage() == null ? "economy-unavailable" : rejected.getMessage())); return 0;
        }
    }
    public static void register(CommandDispatcher<ServerCommandSource> dispatcher) {
        var root = literal("jevcity").requires(source -> source.hasPermissionLevel(2));
        var savings = literal("savings");
        for (String operation : new String[] {"on", "off"}) savings.then(literal(operation)
                .then(argument("city", StringArgumentType.string()).executes(context -> report(context.getSource(), () ->
                    EmeraldSavingsService.enable(context.getSource().getWorld(), StringArgumentType.getString(context, "city"), operation.equals("on"))))));
        savings.then(literal("status").executes(context -> report(context.getSource(), () -> EmeraldSavingsService.inspect(context.getSource().getWorld()))));
        dispatcher.register(root.then(literal("economy").then(savings)));
    }
}
