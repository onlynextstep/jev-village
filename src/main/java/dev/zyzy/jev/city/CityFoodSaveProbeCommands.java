package dev.zyzy.jev.city;

import com.google.gson.Gson;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.command.argument.BlockPosArgumentType;
import net.minecraft.command.argument.EntityArgumentType;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;

import java.util.UUID;
import static net.minecraft.server.command.CommandManager.argument;
import static net.minecraft.server.command.CommandManager.literal;

/** Separate development branch, merged with the existing administrative /jevcity command. */
public final class CityFoodSaveProbeCommands {
    private CityFoodSaveProbeCommands() {}
    @FunctionalInterface private interface Operation {
        Object run(CommandContext<ServerCommandSource> context) throws CommandSyntaxException;
    }
    private static int execute(CommandContext<ServerCommandSource> context, Operation operation)
            throws CommandSyntaxException {
        try {
            Object answer = operation.run(context);
            context.getSource().sendFeedback(() -> Text.literal(new Gson().toJson(answer)), false);
            return 1;
        } catch (IllegalArgumentException | IllegalStateException rejected) {
            context.getSource().sendError(Text.literal(rejected.getMessage())); return 0;
        }
    }

    public static void register(CommandDispatcher<ServerCommandSource> dispatcher) {
        var branch = literal("save-probe")
                .then(literal("status").executes(c -> execute(c,x -> CityFoodSaveProbe.status(x.getSource().getServer()))))
                .then(literal("stop").executes(c -> execute(c,x -> CityFoodSaveProbe.stop(x.getSource().getServer()))))
                .then(literal("sync").executes(c -> execute(c,x -> CityFoodSaveProbe.sync(x.getSource().getServer()))))
                .then(literal("start").then(argument("city",StringArgumentType.string())
                        .executes(c -> execute(c,x -> CityFoodSaveProbe.start(world(x),city(x),null)))
                        .then(argument("probe",StringArgumentType.word()).executes(c -> execute(c,x ->
                                CityFoodSaveProbe.start(world(x),city(x),canonicalUuid(StringArgumentType.getString(x,"probe"))))))));
        branch.then(residentCommand("stamp-resident",true,false));
        branch.then(residentCommand("watch-resident",false,true));
        branch.then(residentCommand("inspect-resident",false,false));
        branch.then(barrelCommand("stamp-barrel",true,false));
        branch.then(barrelCommand("watch-barrel",false,true));
        branch.then(barrelCommand("inspect-barrel",false,false));
        dispatcher.register(literal("jevcity").requires(source -> source.hasPermissionLevel(2)).then(branch));
    }

    private static LiteralArgumentBuilder<ServerCommandSource> residentCommand(String name,boolean stamp,boolean watch) {
        return literal(name).then(argument("city",StringArgumentType.string())
                .then(argument("resident",EntityArgumentType.entity()).executes(c -> execute(c,x -> {
                    var entity=EntityArgumentType.getEntity(x,"resident");
                    if(!(entity instanceof VillagerEntity resident)) throw new IllegalArgumentException("probe-villager-required");
                    return CityFoodSaveProbe.resident(world(x),city(x),resident,stamp,watch);
                }))));
    }
    private static LiteralArgumentBuilder<ServerCommandSource> barrelCommand(String name,boolean stamp,boolean watch) {
        return literal(name).then(argument("city",StringArgumentType.string())
                .then(argument("position",BlockPosArgumentType.blockPos()).executes(c -> execute(c,x ->
                        CityFoodSaveProbe.barrel(world(x),city(x),BlockPosArgumentType.getBlockPos(x,"position"),stamp,watch)))));
    }
    private static ServerWorld world(CommandContext<ServerCommandSource> context) { return context.getSource().getWorld(); }
    private static CityRegistryState.City city(CommandContext<ServerCommandSource> context) {
        CityRegistryState state=CityRegistryState.get(world(context));
        if(!state.writable())throw new IllegalStateException(state.diagnostic());
        var city=state.find(StringArgumentType.getString(context,"city"));
        if(city==null)throw new IllegalArgumentException("city-not-found");return city;
    }
    private static UUID canonicalUuid(String value) {
        UUID uuid=UUID.fromString(value);
        if(!uuid.toString().equals(value))throw new IllegalArgumentException("probe-canonical-uuid-required");
        return uuid;
    }
}
