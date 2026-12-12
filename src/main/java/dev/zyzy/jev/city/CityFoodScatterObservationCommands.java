package dev.zyzy.jev.city;

import com.google.gson.Gson;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.command.argument.BlockPosArgumentType;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.text.Text;
import static net.minecraft.server.command.CommandManager.*;

public final class CityFoodScatterObservationCommands {
    private static final Gson JSON=new Gson();
    private CityFoodScatterObservationCommands() { }
    public static void register(CommandDispatcher<ServerCommandSource> dispatcher){
        dispatcher.register(literal("jevcity").requires(s->s.hasPermissionLevel(2)).then(literal("food-scatter-observation")
            .then(literal("status").executes(c->reply(c.getSource(),()->CityFoodScatterObservation.status(c.getSource().getServer()))))
            .then(literal("arm").then(argument("barrel",BlockPosArgumentType.blockPos()).executes(c->reply(c.getSource(),
                ()->CityFoodScatterObservation.arm(c.getSource().getWorld(),BlockPosArgumentType.getBlockPos(c,"barrel"))))))));
    }
    private static int reply(ServerCommandSource source,java.util.function.Supplier<Object> operation){
        try{var result=operation.get();source.sendFeedback(()->Text.literal(JSON.toJson(result)),false);return 1;}
        catch(RuntimeException invalid){source.sendError(Text.literal(invalid.getMessage()==null?invalid.getClass().getSimpleName():invalid.getMessage()));return 0;}
    }
}
