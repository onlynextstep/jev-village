package dev.zyzy.jev.city;

import com.google.gson.Gson;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.block.entity.BarrelBlockEntity;
import net.minecraft.command.argument.BlockPosArgumentType;
import net.minecraft.command.argument.EntityArgumentType;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.WorldSavePath;

import java.util.Map;
import java.util.UUID;

import static net.minecraft.server.command.CommandManager.argument;
import static net.minecraft.server.command.CommandManager.literal;

/** Development commands use the production owner; they never manufacture receipts or save permits. */
public final class CityFoodTransactionCommands {
    private static final Gson JSON = new Gson();
    private CityFoodTransactionCommands() { }

    @FunctionalInterface private interface Operation {
        Object run(CommandContext<ServerCommandSource> context, CityFoodTransactionService service)
                throws CommandSyntaxException;
    }

    public static void register(CommandDispatcher<ServerCommandSource> dispatcher) {
        var branch = literal("food-transaction")
                .then(literal("scatter-status").executes(c -> execute(c,(x,service)->service.scatterStatus())))
                .then(literal("child-pickup-status").executes(c -> execute(c,(x,service)->service.childPickupStatus())))
                .then(literal("child-pickup").then(argument("resident",EntityArgumentType.entity())
                        .then(argument("item",EntityArgumentType.entity()).executes(c->execute(c,(x,service)->{
                            var entity=EntityArgumentType.getEntity(x,"item");if(!(entity instanceof ItemEntity item))throw new IllegalArgumentException("child-pickup-item-required");
                            return service.requestChildPickupProbe(world(x),resident(x),item);
                        })))))
                .then(literal("scatter-sync-provisional").executes(c -> execute(c,(x,service)->service.scatterSyncProvisional())))
                .then(literal("scatter-capture-after").then(argument("ordinal",IntegerArgumentType.integer(0,270)).executes(c -> execute(c,(x,service)->service.scatterCaptureAfter(IntegerArgumentType.getInteger(x,"ordinal"))))))
                .then(literal("scatter").then(argument("barrel",BlockPosArgumentType.blockPos()).executes(c -> execute(c,(x,service)->service.requestScatter(world(x),barrel(x))))))
                .then(literal("status").executes(c -> execute(c, (x, service) -> service.status())))
                .then(literal("bind-route").then(argument("endpoint",StringArgumentType.word()).executes(c -> execute(c,
                        (x,service)->service.bindRoute(canonicalUuid(StringArgumentType.getString(x,"endpoint")))))))
                .then(literal("abandon").then(argument("endpoint",StringArgumentType.word()).executes(c -> execute(c,
                        (x,service)->service.abandonBirth(canonicalUuid(StringArgumentType.getString(x,"endpoint")))))))
                .then(literal("clean").then(argument("endpoint",StringArgumentType.word()).executes(c -> execute(c,
                        (x,service)->service.cleanBirth(canonicalUuid(StringArgumentType.getString(x,"endpoint")))))))
                .then(literal("release").then(argument("endpoint",StringArgumentType.word()).executes(c -> execute(c,
                        (x,service)->service.releaseBirth(canonicalUuid(StringArgumentType.getString(x,"endpoint")))))))
                .then(literal("hold-save").then(argument("endpoint",StringArgumentType.word())
                        .then(argument("stage",StringArgumentType.word()).executes(c -> execute(c,
                                (x,service)->service.holdSave(canonicalUuid(StringArgumentType.getString(x,"endpoint")),StringArgumentType.getString(x,"stage")))))))
                .then(literal("resume-save").executes(c -> execute(c,(x,service)->service.resumeSave())))
                .then(transfer("transfer", 2))
                .then(transfer("transfer-one", 1))
                .then(literal("save-one").then(argument("side",StringArgumentType.word())
                        .executes(c -> execute(c,(x,service) -> service.saveOne(StringArgumentType.getString(x,"side"))))))
                .then(literal("inspect").then(argument("resident", EntityArgumentType.entity())
                        .then(argument("barrel", BlockPosArgumentType.blockPos()).executes(c -> execute(c,
                                (x, service) -> service.inspect(world(x), resident(x), barrel(x)))))))
                .then(literal("pause").then(argument("point", StringArgumentType.word()).executes(c -> execute(c,
                        (x, service) -> {
                            String point = StringArgumentType.getString(x, "point");
                            service.pause(point);
                            return Map.of("pauseRequested", point, "blocking", false, "faultReached", false);
                        }))))
                .then(literal("resume").executes(c -> execute(c, (x, service) -> {
                    service.resume();
                    return Map.of("resumed", true, "scope", "owner-processing-not-world-clock");
                })));
        dispatcher.register(literal("jevcity").requires(source -> source.hasPermissionLevel(2)).then(branch));
    }

    private static int execute(CommandContext<ServerCommandSource> context, Operation operation)
            throws CommandSyntaxException {
        try {
            ServerWorld world = world(context);
            if (!world.getServer().isOnThread()) throw new IllegalStateException("fixture-server-thread-required");
            if (!"1".equals(System.getenv("JEV_FOOD_TRANSACTIONS")))
                throw new IllegalStateException("fixture-development-env-required");
            String map = world.getServer().getSavePath(WorldSavePath.ROOT).toAbsolutePath().normalize()
                    .getFileName().toString();
            if (!map.startsWith("FoodTransaction-") || map.length() == "FoodTransaction-".length())
                throw new IllegalStateException("fixture-map-required");
            CityFoodTransactionService service = CityFoodTransactionService.get(world.getServer());
            if (service == null) throw new IllegalStateException("fixture-production-owner-not-active");
            Object answer = operation.run(context, service);
            context.getSource().sendFeedback(() -> Text.literal(JSON.toJson(answer)), false);
            return 1;
        } catch (IllegalArgumentException | IllegalStateException rejected) {
            // Service exceptions may contain third-party text: never expose arbitrary messages or NBT here.
            context.getSource().sendError(Text.literal("food-transaction-command-rejected"));
            return 0;
        }
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<ServerCommandSource> transfer(String name, int quantity) {
        return literal(name).then(argument("city", StringArgumentType.word())
                .then(argument("resident", EntityArgumentType.entity())
                        .then(argument("barrel", BlockPosArgumentType.blockPos()).executes(c -> execute(c,
                                (x, service) -> {
                                    UUID city = canonicalUuid(StringArgumentType.getString(x, "city"));
                                    UUID transaction = service.request(world(x), city, resident(x), barrel(x),
                                            quantity, "jev-test", 0, true);
                                    return Map.of("transaction", transaction.toString(), "fixture", true,
                                            "provider", "jev-test", "realApi", false, "quantity", quantity,
                                            "scope", "production-owner-request-not-save-confirmation");
                                })))));
    }

    private static ServerWorld world(CommandContext<ServerCommandSource> context) {
        return context.getSource().getWorld();
    }
    private static VillagerEntity resident(CommandContext<ServerCommandSource> context) throws CommandSyntaxException {
        var entity = EntityArgumentType.getEntity(context, "resident");
        if (!(entity instanceof VillagerEntity resident) || resident.getWorld() != world(context))
            throw new IllegalArgumentException("fixture-current-world-villager-required");
        return resident;
    }
    private static BarrelBlockEntity barrel(CommandContext<ServerCommandSource> context) throws CommandSyntaxException {
        var view = new LoadedBlockView(world(context));
        var block = view.getBlockEntity(BlockPosArgumentType.getBlockPos(context, "barrel"));
        if (!(block instanceof BarrelBlockEntity barrel) || !view.complete() || barrel.isRemoved())
            throw new IllegalArgumentException("fixture-loaded-barrel-required");
        return barrel;
    }
    private static UUID canonicalUuid(String text) {
        UUID value = UUID.fromString(text);
        if (!value.toString().equals(text)) throw new IllegalArgumentException("fixture-canonical-city-uuid-required");
        return value;
    }
}
