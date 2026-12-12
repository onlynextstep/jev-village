package dev.zyzy.jev.city.economy;

import dev.zyzy.jev.debug.CommandReport;
import com.google.gson.Gson;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.*;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.text.Text;
import static net.minecraft.server.command.CommandManager.*;

/** Enable/observe autonomous trading. Explicit admin-test is only a Java execution fixture. */
public final class EmeraldMarketCommands {
    private EmeraldMarketCommands() { }
    private static int report(ServerCommandSource source,Supplier<Object> action) {
        try {String result=new Gson().toJson(action.get());CommandReport.send(source, result);return 1;}
        catch(IllegalArgumentException|IllegalStateException rejected){source.sendError(Text.literal(rejected.getMessage()==null?"economy-unavailable":rejected.getMessage()));return 0;}
    }
    public static void register(CommandDispatcher<ServerCommandSource> dispatcher) {
        var market=literal("market");
        for(String operation:new String[]{"on","off"}) market.then(literal(operation).then(argument("city",StringArgumentType.string())
            .executes(c->report(c.getSource(),()->EmeraldMarketService.enable(c.getSource().getWorld(),StringArgumentType.getString(c,"city"),operation.equals("on"))))));
        market.then(literal("status").executes(c->report(c.getSource(),()->EmeraldMarketService.inspect(c.getSource().getWorld()))));
        for(String view:new String[]{"history","feedback"}) market.then(literal(view).then(argument("city",StringArgumentType.string()).executes(c->report(c.getSource(),()->{
            var state=dev.zyzy.jev.city.CityRegistryState.lookup(c.getSource().getWorld());var city=state==null?null:state.find(StringArgumentType.getString(c,"city"));
            if(city==null) throw new IllegalArgumentException("city-not-found");
            var economy=EmeraldEconomyState.lookup(c.getSource().getWorld());return economy==null?java.util.List.of():view.equals("history")?economy.marketHistory(city.id()):economy.marketFeedback(city.id());
        }))));
        var test=literal("trade-test").requires(EconomyTools::inDevelopment);
        var tick=argument("requestedTick",LongArgumentType.longArg(0)).executes(c->report(c.getSource(),()->{
            var result=new java.util.LinkedHashMap<>(EmeraldTradeService.trade(c.getSource().getWorld(),
                UUID.fromString(StringArgumentType.getString(c,"buyerOwner")),UUID.fromString(StringArgumentType.getString(c,"sellerOwner")),
                UUID.fromString(StringArgumentType.getString(c,"buyerAccount")),UUID.fromString(StringArgumentType.getString(c,"sellerAccount")),
                IntegerArgumentType.getInteger(c,"carrots"),IntegerArgumentType.getInteger(c,"price"),UUID.fromString(StringArgumentType.getString(c,"requestId")),LongArgumentType.getLong(c,"requestedTick")));
            result.put("decisionProvider","admin-test");return result;
        }));
        test.then(argument("requestId",StringArgumentType.word()).then(argument("buyerOwner",StringArgumentType.word())
            .then(argument("sellerOwner",StringArgumentType.word()).then(argument("buyerAccount",StringArgumentType.word())
            .then(argument("sellerAccount",StringArgumentType.word()).then(argument("carrots",IntegerArgumentType.integer(1))
            .then(argument("price",IntegerArgumentType.integer(1)).then(tick))))))));
        dispatcher.register(literal("jevcity").requires(source->source.hasPermissionLevel(2)).then(literal("economy").then(market).then(test)));
    }
}
