package dev.zyzy.jev.city.economy;

import dev.zyzy.jev.debug.CommandReport;
import com.google.gson.Gson;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import net.minecraft.command.argument.EntityArgumentType;
import net.minecraft.command.argument.BlockPosArgumentType;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.text.Text;
import static net.minecraft.server.command.CommandManager.*;

/** Explicit labor/public-market opt-in and read-only evidence; no rule-model shortcut. */
public final class EmeraldLaborCommands {
    private EmeraldLaborCommands() { }
    @FunctionalInterface private interface ProbeAction { Object run() throws com.mojang.brigadier.exceptions.CommandSyntaxException; }
    private static int probe(ServerCommandSource source,ProbeAction action) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        try {String result=new Gson().toJson(action.run());CommandReport.send(source, result);return 1;}
        catch(IllegalArgumentException|IllegalStateException e){source.sendError(Text.literal(e.getMessage()==null?"economy-unavailable":e.getMessage()));return 0;}
    }
    public static void register(CommandDispatcher<ServerCommandSource> dispatcher) {
        var labor = literal("labor");
        for (String section : java.util.List.of("contracts", "events")) {
            labor.then(literal(section).then(argument("page", IntegerArgumentType.integer(1, 64))
                    .executes(c -> probe(c.getSource(), () -> LaborReport.read(c.getSource().getWorld(),
                            section, IntegerArgumentType.getInteger(c, "page"))))));
        }
        labor.then(literal("usage").executes(c -> probe(c.getSource(),
                () -> EmeraldDecisionService.inspect(c.getSource().getWorld()))));
        for (String op : new String[]{"on","off"}) labor.then(literal(op).then(argument("city",StringArgumentType.string())
                .executes(c -> {
                    try {
                        String result = new Gson().toJson(EmeraldLaborService.enable(c.getSource().getWorld(),StringArgumentType.getString(c,"city"),op.equals("on")));
                        if (c.getSource().isExecutedByPlayer()) {
                            String city = StringArgumentType.getString(c, "city");
                            c.getSource().sendFeedback(() -> Text.translatableWithFallback(
                                    "jev.guide.hiring_" + op, "%s · Public hiring " + op + " · /jev town", city), false);
                        } else CommandReport.send(c.getSource(), result);
                        return 1;
                    } catch (IllegalArgumentException | IllegalStateException e) {
                        c.getSource().sendError(Text.literal(e.getMessage()==null?"economy-unavailable":e.getMessage())); return 0;
                    }
                })));
        labor.then(literal("status").executes(c -> {
            return probe(c.getSource(), () -> EmeraldLaborService.inspect(c.getSource().getWorld()));
        }));
        for(String op:new String[]{"approach-test","interaction-test"}) labor.then(literal(op).requires(EconomyTools::inDevelopment).then(argument("city",StringArgumentType.string())
                .then(argument("buyer",EntityArgumentType.entity()).executes(c -> probe(c.getSource(),()->{
                    var entity=EntityArgumentType.getEntity(c,"buyer");if(!(entity instanceof VillagerEntity buyer))throw new IllegalArgumentException("economy-villager-required");
                    return EmeraldLaborProbe.approach(c.getSource().getWorld(),StringArgumentType.getString(c,"city"),buyer,op.equals("interaction-test"));
                })))));
        labor.then(literal("production-test").requires(EconomyTools::inDevelopment).then(argument("city",StringArgumentType.string())
                .then(argument("worker",EntityArgumentType.entity()).then(argument("crop",BlockPosArgumentType.blockPos()).executes(c -> probe(c.getSource(),()->{
                    var entity=EntityArgumentType.getEntity(c,"worker");if(!(entity instanceof VillagerEntity worker))throw new IllegalArgumentException("economy-villager-required");
                    return EmeraldLaborProbe.harvest(c.getSource().getWorld(),StringArgumentType.getString(c,"city"),worker,BlockPosArgumentType.getBlockPos(c,"crop"));
                }))))));
        labor.then(literal("delivery-test").requires(EconomyTools::inDevelopment).then(argument("city",StringArgumentType.string())
                .then(argument("worker",EntityArgumentType.entity()).then(argument("cargo",IntegerArgumentType.integer(1,16))
                .then(argument("wage",IntegerArgumentType.integer(1,64)).executes(c->probe(c.getSource(),()->{
                    var entity=EntityArgumentType.getEntity(c,"worker");if(!(entity instanceof VillagerEntity worker))throw new IllegalArgumentException("economy-villager-required");
                    return EmeraldLaborProbe.delivery(c.getSource().getWorld(),StringArgumentType.getString(c,"city"),worker,
                            IntegerArgumentType.getInteger(c,"cargo"),IntegerArgumentType.getInteger(c,"wage"));
                })))))));
        labor.then(literal("sale-test").requires(EconomyTools::inDevelopment).then(argument("city",StringArgumentType.string()).then(argument("buyer",EntityArgumentType.entity())
                .then(argument("carrots",IntegerArgumentType.integer(1,64)).then(argument("price",IntegerArgumentType.integer(1,128))
                .then(argument("request",StringArgumentType.word()).then(argument("tick",LongArgumentType.longArg(0)).executes(c->probe(c.getSource(),()->
                    EmeraldLaborProbe.sale(c.getSource().getWorld(),StringArgumentType.getString(c,"city"),EntityArgumentType.getEntity(c,"buyer").getUuid(),
                            IntegerArgumentType.getInteger(c,"carrots"),IntegerArgumentType.getInteger(c,"price"),java.util.UUID.fromString(StringArgumentType.getString(c,"request")),LongArgumentType.getLong(c,"tick")))))))))));
        dispatcher.register(literal("jevcity").requires(s -> s.hasPermissionLevel(2)).then(literal("economy").then(labor)));
    }
}
