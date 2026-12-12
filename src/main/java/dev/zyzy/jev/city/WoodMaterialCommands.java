package dev.zyzy.jev.city;

import com.google.gson.GsonBuilder;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.command.argument.BlockPosArgumentType;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.text.Text;
import java.util.*;
import static net.minecraft.server.command.CommandManager.*;

/** Explicit resource use declaration, never a work order, spawn or a model answer. */
public final class WoodMaterialCommands {
    private WoodMaterialCommands(){}
    public static void register(CommandDispatcher<ServerCommandSource> dispatcher){
        dispatcher.register(literal("jevcity").requires(s->s.hasPermissionLevel(2)).then(literal("wood-address-publish").then(argument("city",StringArgumentType.string()).then(argument("resource",StringArgumentType.word()).then(argument("publicationBasis",StringArgumentType.string()).executes(c->{try{
            var r=WoodMaterialState.publishAddress(c.getSource().getWorld(),StringArgumentType.getString(c,"city"),UUID.fromString(StringArgumentType.getString(c,"resource")),StringArgumentType.getString(c,"publicationBasis"));
            c.getSource().sendFeedback(()->Text.literal("wood-address="+r.id()+" noticeVersion="+r.addressNotice().version()+" explicit initial-charter address publication only; no current resource facts or action permission"),false);return 1;
        }catch(IllegalArgumentException|IllegalStateException rejected){c.getSource().sendError(Text.literal(rejected.getMessage()));return 0;}}))))));
        dispatcher.register(literal("jevcity").requires(s->s.hasPermissionLevel(2)).then(literal("wood-address-withdraw").then(argument("city",StringArgumentType.string()).then(argument("resource",StringArgumentType.word()).executes(c->{try{
            var r=WoodMaterialState.withdrawAddress(c.getSource().getWorld(),StringArgumentType.getString(c,"city"),UUID.fromString(StringArgumentType.getString(c,"resource")));
            c.getSource().sendFeedback(()->Text.literal("wood-address="+r.id()+" inactive; no old visit permission is restored"),false);return 1;
        }catch(IllegalArgumentException|IllegalStateException rejected){c.getSource().sendError(Text.literal(rejected.getMessage()));return 0;}})))));
        dispatcher.register(literal("jevcity").requires(s->s.hasPermissionLevel(2)).then(literal("wood-inspect").then(argument("city",StringArgumentType.string()).executes(c->{try{
            var world=c.getSource().getWorld();var registry=CityRegistryState.lookup(world);var city=registry==null?null:registry.find(StringArgumentType.getString(c,"city"));if(city==null)throw new IllegalArgumentException("wood-city-unavailable");var state=WoodMaterialState.lookup(world);
            var view=state==null?Map.of("resources",List.of(),"results",List.of()):state.inspect(city.id());c.getSource().sendFeedback(()->Text.literal(new GsonBuilder().create().toJson(view)),false);return 1;
        }catch(IllegalArgumentException|IllegalStateException rejected){c.getSource().sendError(Text.literal(rejected.getMessage()));return 0;}}))));
        dispatcher.register(literal("jevcity").requires(s->s.hasPermissionLevel(2)).then(literal("wood-renewal").then(argument("city",StringArgumentType.string()).then(argument("resource",StringArgumentType.word()).then(argument("basis",StringArgumentType.string()).executes(c->{try{
            var r=WoodMaterialState.enableRenewal(c.getSource().getWorld(),StringArgumentType.getString(c,"city"),UUID.fromString(StringArgumentType.getString(c,"resource")),StringArgumentType.getString(c,"basis"));
            c.getSource().sendFeedback(()->Text.literal("wood-renewal="+r.id()+" version="+r.version()+" explicit limited plant-column use; no planting, growth origin proof or work order"),false);return 1;
        }catch(IllegalArgumentException|IllegalStateException rejected){c.getSource().sendError(Text.literal(rejected.getMessage()));return 0;}}))))));
        dispatcher.register(literal("jevcity").requires(s->s.hasPermissionLevel(2)).then(literal("wood-add-log").then(argument("city",StringArgumentType.string()).then(argument("resource",StringArgumentType.word()).then(argument("log",BlockPosArgumentType.blockPos()).executes(c->{try{
            var r=WoodMaterialState.addLog(c.getSource().getWorld(),StringArgumentType.getString(c,"city"),UUID.fromString(StringArgumentType.getString(c,"resource")),BlockPosArgumentType.getBlockPos(c,"log"));c.getSource().sendFeedback(()->Text.literal("wood-resource="+r.id()+" registeredLogs="+r.logs().size()+" version="+r.version()),false);return 1;
        }catch(IllegalArgumentException|IllegalStateException rejected){c.getSource().sendError(Text.literal(rejected.getMessage()));return 0;}}))))));
        dispatcher.register(literal("jevcity").requires(s->s.hasPermissionLevel(2)).then(literal("wood-declare").then(argument("city",StringArgumentType.string())
                .then(argument("center",BlockPosArgumentType.blockPos()).then(argument("work",BlockPosArgumentType.blockPos()).then(argument("plant",BlockPosArgumentType.blockPos()).then(argument("log",BlockPosArgumentType.blockPos())
                        .then(argument("basis",StringArgumentType.string()).executes(c->{try{
                            var source=c.getSource();var entity=source.getEntity();var declarer=entity==null?UUID.nameUUIDFromBytes("explicit-server-console-declaration".getBytes(java.nio.charset.StandardCharsets.UTF_8)):entity.getUuid();
                            var r=WoodMaterialState.declare(source.getWorld(),StringArgumentType.getString(c,"city"),declarer,StringArgumentType.getString(c,"basis"),BlockPosArgumentType.getBlockPos(c,"center"),BlockPosArgumentType.getBlockPos(c,"work"),BlockPosArgumentType.getBlockPos(c,"plant"),BlockPosArgumentType.getBlockPos(c,"log"));
                            source.sendFeedback(()->Text.literal(new GsonBuilder().create().toJson(Map.of("resource",r.id().toString(),"city",r.city().toString(),"basis",r.basis(),"meaning","Existing declared resource use only; no spawned materials, model choice or work order."))),false);return 1;
                        }catch(IllegalArgumentException|IllegalStateException rejected){c.getSource().sendError(Text.literal(rejected.getMessage()));return 0;}})))))))));
    }
}
