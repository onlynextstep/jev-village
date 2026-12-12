package dev.zyzy.jev.city.economy;

import dev.zyzy.jev.debug.CommandReport;
import com.google.gson.Gson;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.*;
import java.util.*;
import net.minecraft.command.argument.*;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.entity.Entity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import static net.minecraft.server.command.CommandManager.*;

/** Explicit private facility opt-in. Probe actions are administrator Java checks, never autonomous evidence. */
public final class EmeraldEnterpriseCommands {
    private EmeraldEnterpriseCommands(){}
    @FunctionalInterface private interface Action{Object run()throws com.mojang.brigadier.exceptions.CommandSyntaxException;}
    private static int run(ServerCommandSource source,Action action)throws com.mojang.brigadier.exceptions.CommandSyntaxException{
        try{String json=new Gson().toJson(action.run());CommandReport.send(source, json);return 1;}
        catch(IllegalArgumentException|IllegalStateException failure){source.sendError(Text.literal(failure.getMessage()==null?"enterprise-unavailable":failure.getMessage()));return 0;}
    }
    public static void register(CommandDispatcher<ServerCommandSource> d){
        var root=literal("enterprise");
        root.then(literal("authorize-founding").then(argument("city",StringArgumentType.word()).then(argument("owner",EntityArgumentType.entity())
                .then(argument("barrel",BlockPosArgumentType.blockPos()).then(argument("workstation",BlockPosArgumentType.blockPos())
                .then(argument("from",BlockPosArgumentType.blockPos()).then(argument("to",BlockPosArgumentType.blockPos()).executes(c->run(c.getSource(),()->{
                    var w=c.getSource().getWorld();var cities=dev.zyzy.jev.city.CityRegistryState.lookup(w);var city=cities==null?null:cities.find(StringArgumentType.getString(c,"city"));
                    if(city==null)throw new IllegalArgumentException("city-not-found");
                    return EmeraldEnterpriseService.authorizeFounding(w,city.id(),EntityArgumentType.getEntity(c,"owner").getUuid(),
                            BlockPosArgumentType.getBlockPos(c,"barrel"),BlockPosArgumentType.getBlockPos(c,"workstation"),
                            EmeraldEnterpriseState.fieldCrops(BlockPosArgumentType.getBlockPos(c,"from"),BlockPosArgumentType.getBlockPos(c,"to")));
                })))))))));
        root.then(literal("revoke-founding").then(argument("authorization",StringArgumentType.word()).executes(c->run(c.getSource(),()->
                EmeraldEnterpriseService.revokeFounding(c.getSource().getWorld(),UUID.fromString(StringArgumentType.getString(c,"authorization")))))));
        root.then(literal("status").executes(c->run(c.getSource(),()->EmeraldEnterpriseService.inspect(c.getSource().getWorld()))));
        root.then(literal("observe").then(argument("id",StringArgumentType.word()).executes(c->run(c.getSource(),()->{
            var w=c.getSource().getWorld();var state=EmeraldEnterpriseState.lookup(w);var e=state==null?null:state.get(UUID.fromString(StringArgumentType.getString(c,"id")));
            if(e==null)throw new IllegalArgumentException("enterprise-not-found");return EmeraldEnterpriseService.observe(w,e.id(),e.operatorId());
        }))));
        root.then(literal("account").then(argument("id",StringArgumentType.word()).executes(c->run(c.getSource(),()->
                EmeraldAccountService.registerEnterprise(c.getSource().getWorld(),UUID.fromString(StringArgumentType.getString(c,"id")))))));
        root.then(literal("business-preview").then(argument("id",StringArgumentType.word()).executes(c->run(c.getSource(),()->
                EmeraldEnterpriseService.businessPreview(c.getSource().getWorld(),UUID.fromString(StringArgumentType.getString(c,"id")))))));
        root.then(literal("wage-preview").then(argument("id",StringArgumentType.word()).executes(c->run(c.getSource(),()->
                EmeraldEnterpriseService.wagePreview(c.getSource().getWorld(),UUID.fromString(StringArgumentType.getString(c,"id")))))));
        root.then(literal("goal-preview").then(argument("id",StringArgumentType.word()).executes(c->run(c.getSource(),()->
                EmeraldEnterpriseService.goalPreview(c.getSource().getWorld(),UUID.fromString(StringArgumentType.getString(c,"id")))))));
        root.then(literal("goal-test").requires(EconomyTools::inDevelopment).then(argument("id",StringArgumentType.word()).then(argument("actor",EntityArgumentType.entity()).then(argument("goal",StringArgumentType.word()).executes(c->run(c.getSource(),()->
                EmeraldEnterpriseService.goalProbe(c.getSource().getWorld(),UUID.fromString(StringArgumentType.getString(c,"id")),EntityArgumentType.getEntity(c,"actor").getUuid(),StringArgumentType.getString(c,"goal"))))))));
        root.then(literal("replan-test").requires(EconomyTools::inDevelopment).then(argument("id",StringArgumentType.word()).then(argument("actor",EntityArgumentType.entity()).executes(c->run(c.getSource(),()->
                EmeraldEnterpriseService.replanProbe(c.getSource().getWorld(),UUID.fromString(StringArgumentType.getString(c,"id")),EntityArgumentType.getEntity(c,"actor").getUuid()))))));
        root.then(literal("amount-preview").then(argument("id",StringArgumentType.word()).then(argument("operation",StringArgumentType.word()).executes(c->run(c.getSource(),()->
                EmeraldEnterpriseService.amountPreview(c.getSource().getWorld(),UUID.fromString(StringArgumentType.getString(c,"id")),StringArgumentType.getString(c,"operation")))))));
        root.then(literal("navigation-test").requires(EconomyTools::inDevelopment).then(argument("id",StringArgumentType.word()).then(argument("buyer",EntityArgumentType.entity()).executes(c->run(c.getSource(),()->
                EmeraldEnterpriseMarket.navigationProbe(c.getSource().getWorld(),UUID.fromString(StringArgumentType.getString(c,"id")),EntityArgumentType.getEntity(c,"buyer").getUuid()))))));
        root.then(literal("register").then(argument("city",StringArgumentType.word()).then(argument("owner",EntityArgumentType.entity())
                .then(argument("barrel",BlockPosArgumentType.blockPos()).then(argument("workstation",BlockPosArgumentType.blockPos())
                .then(argument("crop",BlockPosArgumentType.blockPos()).executes(c->run(c.getSource(),()->
                    registerFarm(c.getSource().getWorld(),StringArgumentType.getString(c,"city"),EntityArgumentType.getEntity(c,"owner"),
                            BlockPosArgumentType.getBlockPos(c,"barrel"),BlockPosArgumentType.getBlockPos(c,"workstation"),
                            List.of(BlockPosArgumentType.getBlockPos(c,"crop")),false)))))))));
        root.then(literal("register-field").then(argument("city",StringArgumentType.word()).then(argument("owner",EntityArgumentType.entity())
                .then(argument("barrel",BlockPosArgumentType.blockPos()).then(argument("workstation",BlockPosArgumentType.blockPos())
                .then(argument("from",BlockPosArgumentType.blockPos()).then(argument("to",BlockPosArgumentType.blockPos()).executes(c->run(c.getSource(),()->
                    registerFarm(c.getSource().getWorld(),StringArgumentType.getString(c,"city"),EntityArgumentType.getEntity(c,"owner"),
                            BlockPosArgumentType.getBlockPos(c,"barrel"),BlockPosArgumentType.getBlockPos(c,"workstation"),
                            EmeraldEnterpriseState.fieldCrops(BlockPosArgumentType.getBlockPos(c,"from"),BlockPosArgumentType.getBlockPos(c,"to")),true))))))))));
        root.then(literal("quote-opportunities").then(argument("buyer",EntityArgumentType.entity()).executes(c->run(c.getSource(),()->
                EmeraldEnterpriseInquiry.observe(c.getSource().getWorld(),EntityArgumentType.getEntity(c,"buyer").getUuid())))));
        root.then(literal("inquiry-navigation").then(argument("buyer",EntityArgumentType.entity()).executes(c->run(c.getSource(),()->
                EmeraldEnterpriseInquiry.navigation(c.getSource().getWorld(),EntityArgumentType.getEntity(c,"buyer").getUuid())))));
        for(String op:new String[]{"inquiry-wait-test","inquiry-wait-cancel-test"})root.then(literal(op).requires(EconomyTools::inDevelopment).then(argument("buyer",EntityArgumentType.entity()).executes(c->run(c.getSource(),()->
                EmeraldEnterpriseInquiry.navigationProbe(c.getSource().getWorld(),EntityArgumentType.getEntity(c,"buyer").getUuid(),op.equals("inquiry-wait-test"))))));
        root.then(literal("quote-request-test").requires(EconomyTools::inDevelopment).then(argument("id",StringArgumentType.word()).then(argument("buyer",EntityArgumentType.entity()).executes(c->run(c.getSource(),()->
                EmeraldEnterpriseMarket.requestQuoteProbe(c.getSource().getWorld(),UUID.fromString(StringArgumentType.getString(c,"id")),EntityArgumentType.getEntity(c,"buyer").getUuid()))))));
        for(String op:new String[]{"on","off","employment-on","employment-off","inquiry-on","inquiry-off"})root.then(literal(op).then(argument("id",StringArgumentType.word()).executes(c->run(c.getSource(),()->{
            var w=c.getSource().getWorld();UUID id=UUID.fromString(StringArgumentType.getString(c,"id"));var state=EmeraldEnterpriseState.lookup(w);var e=state==null?null:state.get(id);if(e==null)throw new IllegalArgumentException("enterprise-not-found");
            if(op.startsWith("employment"))EmeraldEnterpriseBrainState.get(w).employment(id,op.endsWith("-on"));else if(op.startsWith("inquiry"))EmeraldEnterpriseBrainState.get(w).inquiries(id,op.endsWith("-on"));else EmeraldEnterpriseService.administrativeEnabled(state,EmeraldEnterpriseBrainState.lookup(w),e,op.equals("on"));return EmeraldEnterpriseService.inspect(w);
        }))));
        root.then(literal("flow-test").requires(EconomyTools::inDevelopment).then(argument("id",StringArgumentType.word()).then(argument("actor",EntityArgumentType.entity()).then(argument("operation",StringArgumentType.word()).then(argument("amount",IntegerArgumentType.integer()).then(argument("request",StringArgumentType.word()).then(argument("tick",LongArgumentType.longArg(0)).executes(c->run(c.getSource(),()->{
            var w=c.getSource().getWorld();var state=EmeraldEnterpriseState.lookup(w);var e=state==null?null:state.get(UUID.fromString(StringArgumentType.getString(c,"id")));if(e==null)throw new IllegalArgumentException("enterprise-not-found");
            var result=EmeraldEnterpriseService.flow(w,e,EntityArgumentType.getEntity(c,"actor").getUuid(),StringArgumentType.getString(c,"operation"),IntegerArgumentType.getInteger(c,"amount"),UUID.fromString(StringArgumentType.getString(c,"request")),LongArgumentType.getLong(c,"tick"));
            var evidence=new LinkedHashMap<>(result);evidence.put("decisionProvider","admin-test");evidence.put("economicAcceptance",false);return evidence;
        })))))))));
        root.then(literal("production-test").requires(EconomyTools::inDevelopment).then(argument("id",StringArgumentType.word()).then(argument("worker",EntityArgumentType.entity()).then(argument("wage",IntegerArgumentType.integer(0,64)).executes(c->run(c.getSource(),()->{
            var w=c.getSource().getWorld();UUID id=UUID.fromString(StringArgumentType.getString(c,"id"));var e=EmeraldEnterpriseState.lookup(w).get(id);if(e==null)throw new IllegalArgumentException("enterprise-not-found");
            return Map.of("result",EmeraldEnterpriseProduction.start(w,id,e.operatorId(),EntityArgumentType.getEntity(c,"worker").getUuid(),UUID.randomUUID(),IntegerArgumentType.getInteger(c,"wage")),"decisionProvider","admin-test","economicAcceptance",false);
        }))))));
        root.then(literal("hired-yield-seed-test").requires(EconomyTools::inDevelopment).then(argument("id",StringArgumentType.word()).then(argument("worker",EntityArgumentType.entity()).then(argument("wage",IntegerArgumentType.integer(1,64)).executes(c->run(c.getSource(),()->{
            var w=c.getSource().getWorld();UUID id=UUID.fromString(StringArgumentType.getString(c,"id"));var state=EmeraldEnterpriseState.lookup(w);var e=state==null?null:state.get(id);if(e==null)throw new IllegalArgumentException("enterprise-not-found");
            return Map.of("result",EmeraldEnterpriseProduction.startHiredYieldSeed(w,id,e.operatorId(),EntityArgumentType.getEntity(c,"worker").getUuid(),UUID.randomUUID(),IntegerArgumentType.getInteger(c,"wage")),
                    "decisionProvider","admin-test","economicAcceptance",false);
        }))))));
        root.then(literal("yield-wage-preview").then(argument("id",StringArgumentType.word()).executes(c->run(c.getSource(),()->EmeraldEnterpriseService.yieldWagePreview(c.getSource().getWorld(),UUID.fromString(StringArgumentType.getString(c,"id")))))));
        root.then(literal("yield-seed-test").requires(EconomyTools::inDevelopment).then(argument("id",StringArgumentType.word()).then(argument("actor",EntityArgumentType.entity()).executes(c->run(c.getSource(),()->{
            var w=c.getSource().getWorld();var id=UUID.fromString(StringArgumentType.getString(c,"id"));
            return Map.of("result",EmeraldEnterpriseProduction.startYieldSeed(w,id,EntityArgumentType.getEntity(c,"actor").getUuid(),UUID.randomUUID()),
                    "decisionProvider","admin-test","economicAcceptance",false);
        })))));
        root.then(literal("trade-test").requires(EconomyTools::inDevelopment).then(argument("id",StringArgumentType.word()).then(argument("buyer",EntityArgumentType.entity()).then(argument("carrots",IntegerArgumentType.integer()).then(argument("price",IntegerArgumentType.integer()).then(argument("request",StringArgumentType.word()).then(argument("tick",LongArgumentType.longArg(0)).executes(c->run(c.getSource(),()->{
            var w=c.getSource().getWorld();UUID id=UUID.fromString(StringArgumentType.getString(c,"id"));var state=EmeraldEnterpriseState.lookup(w);var e=state==null?null:state.get(id);if(e==null)throw new IllegalArgumentException("enterprise-not-found");
            var result=EmeraldEnterpriseTradeService.trade(w,id,e.operatorId(),e.version(),EntityArgumentType.getEntity(c,"buyer").getUuid(),IntegerArgumentType.getInteger(c,"carrots"),IntegerArgumentType.getInteger(c,"price"),UUID.fromString(StringArgumentType.getString(c,"request")),LongArgumentType.getLong(c,"tick"));
            var evidence=new LinkedHashMap<>(result);evidence.put("decisionProvider","admin-test");evidence.put("economicAcceptance",false);return evidence;
        })))))))));
        d.register(literal("jevcity").requires(s->s.hasPermissionLevel(2)).then(literal("economy").then(root)));
    }
    private static Object registerFarm(ServerWorld world,String name,Entity owner,BlockPos barrel,BlockPos workstation,
                                      List<BlockPos> crops,boolean field){
        if(!(owner instanceof VillagerEntity))throw new IllegalArgumentException("enterprise-villager-required");
        var cities=dev.zyzy.jev.city.CityRegistryState.lookup(world);var city=cities==null?null:cities.find(name);
        if(city==null)throw new IllegalArgumentException("city-not-found");
        var candidate=new EmeraldEnterpriseState.Enterprise(UUID.randomUUID(),city.id(),owner.getUuid(),owner.getUuid(),barrel,workstation,crops,false,1);
        if(field){
            var view=new dev.zyzy.jev.city.LoadedBlockView(world);var problem=EmeraldEnterpriseState.fieldCropProblem(view,crops);
            if(!view.complete())throw new IllegalArgumentException("enterprise-facility-unloaded");
            if(problem!=null)throw new IllegalArgumentException(problem);
        }
        var state=EmeraldEnterpriseState.initialize(world);
        return state.register(world,candidate,()->{
            var account=EmeraldAccountService.registerEnterprise(world,candidate.id());
            return Map.of("enterprise",candidate,"account",account,"persistence","normal-game-save","currencyCreated",0);
        });
    }
}
