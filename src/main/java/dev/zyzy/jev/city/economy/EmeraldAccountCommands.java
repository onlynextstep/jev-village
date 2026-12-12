package dev.zyzy.jev.city.economy;

import dev.zyzy.jev.debug.CommandReport;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.command.argument.BlockPosArgumentType;
import net.minecraft.command.argument.EntityArgumentType;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.world.World;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static net.minecraft.server.command.CommandManager.argument;
import static net.minecraft.server.command.CommandManager.literal;

/** Account queries and an explicitly administrative Java payment check; this command is not an AI decision. */
public final class EmeraldAccountCommands {
    private static final Gson JSON = new GsonBuilder().serializeNulls().create();
    private EmeraldAccountCommands() { }
    @FunctionalInterface private interface Action {
        Object apply(CommandContext<ServerCommandSource> context, ServerWorld world) throws CommandSyntaxException;
    }
    private static int execute(CommandContext<ServerCommandSource> context, Action action) throws CommandSyntaxException {
        var source = context.getSource(); var world = source.getWorld();
        if (!world.getRegistryKey().equals(World.OVERWORLD)) {
            source.sendError(Text.literal(JSON.toJson(Map.of("error", "economy-overworld-only")))); return 0;
        }
        try {
            Object result = action.apply(context, world);
            CommandReport.send(source, JSON.toJson(result)); return 1;
        } catch (IllegalArgumentException | IllegalStateException rejected) {
            source.sendError(Text.literal(JSON.toJson(Map.of("error", rejected.getMessage() == null
                    ? "economy-request-rejected" : rejected.getMessage())))); return 0;
        } catch (ArithmeticException overflow) {
            source.sendError(Text.literal(JSON.toJson(Map.of("error", "economy-amount-overflow")))); return 0;
        }
    }
    private static String city(CommandContext<ServerCommandSource> context) { return StringArgumentType.getString(context, "city"); }
    private static UUID id(String value) {
        try { var id = UUID.fromString(value); if (id.toString().equals(value)) return id; }
        catch (IllegalArgumentException invalid) { }
        throw new IllegalArgumentException("economy-invalid-account-id");
    }
    private static List<UUID> groupIds(String value) {
        if (value.length() > EmeraldAccountService.MAX_GROUP * 37 || value.isBlank())
            throw new IllegalArgumentException("economy-group-capacity");
        String[] entries = value.split(",", -1);
        if (entries.length > EmeraldAccountService.MAX_GROUP) throw new IllegalArgumentException("economy-group-capacity");
        return Arrays.stream(entries).map(String::trim).map(EmeraldAccountCommands::id).toList();
    }
    private static Object transferTest(CommandContext<ServerCommandSource> context, ServerWorld world) {
        String[] parts = StringArgumentType.getString(context, "payment").trim().split("\\s+");
        if (parts.length != 6) throw new IllegalArgumentException(
                "economy-usage:transfer-test requestId actorOwner sourceAccount targetAccount amount requestedTick");
        try {
            var result = new java.util.LinkedHashMap<String, Object>(EmeraldPaymentService.transfer(world,
                    id(parts[1]), id(parts[2]), id(parts[3]), Integer.parseInt(parts[4]), id(parts[0]), Long.parseLong(parts[5])));
            result.put("decisionProvider", "admin-test"); return result;
        } catch (NumberFormatException malformed) { throw new IllegalArgumentException("economy-invalid-amount-or-tick"); }
    }
    public static void register(CommandDispatcher<ServerCommandSource> dispatcher) {
        dispatcher.register(literal("jevcity").requires(source -> source.hasPermissionLevel(2))
                .then(literal("economy")
                    .then(literal("transfer-test").requires(EconomyTools::inDevelopment).then(argument("payment", StringArgumentType.greedyString())
                        .executes(c -> execute(c, EmeraldAccountCommands::transferTest))))
                    .then(literal("register")
                        .then(literal("personal").then(argument("city", StringArgumentType.string())
                            .then(argument("resident", EntityArgumentType.entity()).executes(c -> execute(c, (context, world) -> {
                                var entity = EntityArgumentType.getEntity(context, "resident");
                                if (!(entity instanceof VillagerEntity resident)) throw new IllegalArgumentException("economy-villager-required");
                                return EmeraldAccountService.registerPersonal(world, city(context), resident);
                            })))))
                        .then(literal("treasury").then(argument("city", StringArgumentType.string())
                            .then(argument("pos", BlockPosArgumentType.blockPos()).executes(c -> execute(c, (context, world) ->
                                EmeraldAccountService.registerTreasury(world, city(context), BlockPosArgumentType.getBlockPos(context, "pos")))))))
                        .then(literal("savings").then(argument("city", StringArgumentType.string())
                            .then(argument("resident", EntityArgumentType.entity())
                                .then(argument("pos", BlockPosArgumentType.blockPos()).executes(c -> execute(c, (context, world) -> {
                                    var entity = EntityArgumentType.getEntity(context, "resident");
                                    if (!(entity instanceof VillagerEntity resident)) throw new IllegalArgumentException("economy-villager-required");
                                    return EmeraldAccountService.registerSavings(world, city(context), resident, BlockPosArgumentType.getBlockPos(context, "pos"));
                                })))))))
                    .then(literal("inspect").then(argument("accountId", StringArgumentType.word())
                        .executes(c -> execute(c, (context, world) -> EmeraldAccountService.inspect(world,
                                id(StringArgumentType.getString(context, "accountId")))))))
                    .then(literal("list").then(argument("city", StringArgumentType.string())
                        .executes(c -> execute(c, (context, world) -> EmeraldAccountService.list(world, city(context))))
                        .then(argument("offset", IntegerArgumentType.integer(0, EmeraldAccountRegistryState.MAX_ACCOUNTS)).executes(c -> execute(c, (context, world) ->
                                EmeraldAccountService.list(world, city(context), IntegerArgumentType.getInteger(context, "offset")))))))
                    .then(literal("wealth").then(argument("city", StringArgumentType.string())
                        .executes(c -> execute(c, (context, world) -> EmeraldAccountService.wealth(world, city(context))))))
                    .then(literal("group").then(argument("city", StringArgumentType.string())
                        .then(argument("accountIdsCSV", StringArgumentType.greedyString()).executes(c -> execute(c, (context, world) ->
                                EmeraldAccountService.group(world, city(context), groupIds(StringArgumentType.getString(context, "accountIdsCSV"))))))))));
    }
}
