package dev.zyzy.jev.city;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.command.argument.BlockPosArgumentType;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.text.Text;
import java.util.*;
import static net.minecraft.server.command.CommandManager.*;

/** Positive rights declaration only; no administrator plan, item supply or execution entry. */
public final class WoodToolCommands {
    private WoodToolCommands(){}
    public static void register(CommandDispatcher<ServerCommandSource> dispatcher){
        dispatcher.register(literal("jevcity").requires(s->s.hasPermissionLevel(2)).then(literal("tool-barrel-declare").then(argument("city",StringArgumentType.string()).then(argument("actor",StringArgumentType.word())
            .then(argument("target",BlockPosArgumentType.blockPos()).then(argument("foot",BlockPosArgumentType.blockPos()).then(argument("basis",StringArgumentType.string()).executes(c->{try{
                var source=c.getSource();var entity=source.getEntity();var declarer=entity==null?UUID.nameUUIDFromBytes("explicit-server-console-declaration".getBytes(java.nio.charset.StandardCharsets.UTF_8)):entity.getUuid();
                output(source,WoodToolState.declareBarrel(source.getWorld(),StringArgumentType.getString(c,"city"),UUID.fromString(StringArgumentType.getString(c,"actor")),declarer,StringArgumentType.getString(c,"basis"),BlockPosArgumentType.getBlockPos(c,"target"),BlockPosArgumentType.getBlockPos(c,"foot")).facts());return 1;
            }catch(IllegalArgumentException|IllegalStateException e){c.getSource().sendError(Text.literal(e.getMessage()));return 0;}}))))))));
        dispatcher.register(literal("jevcity").requires(s->s.hasPermissionLevel(2)).then(literal("tool-barrel-revoke").then(argument("actor",StringArgumentType.word()).executes(c->{try{
            output(c.getSource(),Map.of("revoked",WoodToolState.revokeBarrel(c.getSource().getWorld(),UUID.fromString(StringArgumentType.getString(c,"actor")))));return 1;
        }catch(IllegalArgumentException|IllegalStateException e){c.getSource().sendError(Text.literal(e.getMessage()));return 0;}}))));
        dispatcher.register(literal("jevcity").requires(s->s.hasPermissionLevel(2)).then(literal("tool-site-inspect").then(argument("city",StringArgumentType.string()).executes(c->{try{
            var w=c.getSource().getWorld();var registry=CityRegistryState.lookup(w);var city=registry==null?null:registry.find(StringArgumentType.getString(c,"city"));if(city==null)throw new IllegalArgumentException("wood-tool-city");var state=WoodToolState.lookup(w);
            output(c.getSource(),state==null?Map.of("sites",List.of(),"purposes",List.of(),"results",List.of()):state.inspect(city.id()));return 1;
        }catch(IllegalArgumentException|IllegalStateException e){c.getSource().sendError(Text.literal(e.getMessage()));return 0;}}))));
        dispatcher.register(literal("jevcity").requires(s->s.hasPermissionLevel(2)).then(literal("tool-site-personal-crop").then(argument("city",StringArgumentType.string()).then(argument("id",StringArgumentType.word()).then(argument("basis",StringArgumentType.string()).executes(c->{try{
            var entity=c.getSource().getEntity();var declarer=entity==null?UUID.nameUUIDFromBytes("explicit-server-console-declaration".getBytes(java.nio.charset.StandardCharsets.UTF_8)):entity.getUuid();
            output(c.getSource(),WoodToolState.grantPersonalCrop(c.getSource().getWorld(),StringArgumentType.getString(c,"city"),UUID.fromString(StringArgumentType.getString(c,"id")),StringArgumentType.getString(c,"basis"),declarer).facts());return 1;
        }catch(IllegalArgumentException|IllegalStateException e){c.getSource().sendError(Text.literal(e.getMessage()));return 0;}}))))));
        dispatcher.register(literal("jevcity").requires(s->s.hasPermissionLevel(2)).then(literal("tool-site-revoke").then(argument("city",StringArgumentType.string()).then(argument("id",StringArgumentType.word()).executes(c->{try{
            output(c.getSource(),WoodToolState.revoke(c.getSource().getWorld(),StringArgumentType.getString(c,"city"),UUID.fromString(StringArgumentType.getString(c,"id"))).facts());return 1;
        }catch(IllegalArgumentException|IllegalStateException e){c.getSource().sendError(Text.literal(e.getMessage()));return 0;}})))));
        dispatcher.register(literal("jevcity").requires(s->s.hasPermissionLevel(2)).then(literal("tool-site-declare").then(argument("city",StringArgumentType.string()).then(argument("actor",StringArgumentType.word())
            .then(argument("table",BlockPosArgumentType.blockPos()).then(argument("tableFoot",BlockPosArgumentType.blockPos()).then(argument("tile",BlockPosArgumentType.blockPos()).then(argument("tileFoot",BlockPosArgumentType.blockPos()).then(argument("basis",StringArgumentType.string()).executes(c->{try{
                var source=c.getSource();var entity=source.getEntity();var declarer=entity==null?UUID.nameUUIDFromBytes("explicit-server-console-declaration".getBytes(java.nio.charset.StandardCharsets.UTF_8)):entity.getUuid();
                output(source,WoodToolState.declare(source.getWorld(),StringArgumentType.getString(c,"city"),UUID.fromString(StringArgumentType.getString(c,"actor")),declarer,StringArgumentType.getString(c,"basis"),BlockPosArgumentType.getBlockPos(c,"table"),BlockPosArgumentType.getBlockPos(c,"tableFoot"),BlockPosArgumentType.getBlockPos(c,"tile"),BlockPosArgumentType.getBlockPos(c,"tileFoot")).facts());return 1;
            }catch(IllegalArgumentException|IllegalStateException e){c.getSource().sendError(Text.literal(e.getMessage()));return 0;}}))))))))));
        dispatcher.register(literal("jevcity").requires(s->s.hasPermissionLevel(2)).then(literal("tool-site-declare-placement").then(argument("city",StringArgumentType.string()).then(argument("actor",StringArgumentType.word())
            .then(argument("table",BlockPosArgumentType.blockPos()).then(argument("tableFoot",BlockPosArgumentType.blockPos()).then(argument("tile",BlockPosArgumentType.blockPos()).then(argument("tileFoot",BlockPosArgumentType.blockPos()).then(argument("basis",StringArgumentType.string()).then(argument("placementBasis",StringArgumentType.string()).executes(c->{try{
                var source=c.getSource();var entity=source.getEntity();var declarer=entity==null?UUID.nameUUIDFromBytes("explicit-server-console-declaration".getBytes(java.nio.charset.StandardCharsets.UTF_8)):entity.getUuid();
                output(source,WoodToolState.declarePlacement(source.getWorld(),StringArgumentType.getString(c,"city"),UUID.fromString(StringArgumentType.getString(c,"actor")),declarer,StringArgumentType.getString(c,"basis"),BlockPosArgumentType.getBlockPos(c,"table"),BlockPosArgumentType.getBlockPos(c,"tableFoot"),BlockPosArgumentType.getBlockPos(c,"tile"),BlockPosArgumentType.getBlockPos(c,"tileFoot"),StringArgumentType.getString(c,"placementBasis")).facts());return 1;
            }catch(IllegalArgumentException|IllegalStateException e){c.getSource().sendError(Text.literal(e.getMessage()));return 0;}})))))))))));
    }
    private static void output(ServerCommandSource s,Object value){var json=new com.google.gson.GsonBuilder().serializeNulls().create().toJson(value);s.sendFeedback(()->Text.literal(json),false);}
}
