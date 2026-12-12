package dev.zyzy.jev.city;

import dev.zyzy.jev.debug.CommandReport;
import com.google.gson.GsonBuilder;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.zyzy.jev.village.VillageStoreState;
import dev.zyzy.jev.village.VillageFarmState;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.BarrelBlockEntity;
import net.minecraft.command.argument.BlockPosArgumentType;
import net.minecraft.command.argument.EntityArgumentType;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.registry.tag.BiomeTags;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.util.*;

import static net.minecraft.server.command.CommandManager.*;

/** Explicit administrative registration; does not grant a model unrestricted world writes. */
public final class CityCommands {
    private CityCommands() { }
    @FunctionalInterface private interface Action {
        Object apply(CommandContext<ServerCommandSource> context, ServerWorld world, CityRegistryState state)
                throws CommandSyntaxException;
    }
    private static int execute(CommandContext<ServerCommandSource> context, Action action)
            throws CommandSyntaxException {
        ServerWorld world = context.getSource().getWorld();
        if (!world.getRegistryKey().equals(World.OVERWORLD)) {
            context.getSource().sendError(Text.literal("city-overworld-only")); return 0;
        }
        try {
            Object answer = action.apply(context, world, CityRegistryState.get(world));
            CommandReport.send(context.getSource(), new GsonBuilder().serializeNulls().create().toJson(answer));
            return 1;
        } catch (IllegalArgumentException | IllegalStateException exception) {
            context.getSource().sendError(Text.literal(exception.getMessage())); return 0;
        }
    }
    private static String cityName(CommandContext<ServerCommandSource> context) {
        return StringArgumentType.getString(context, "city");
    }
    private static VillagerEntity resident(CommandContext<ServerCommandSource> context, ServerWorld world)
            throws CommandSyntaxException {
        return adultResident(EntityArgumentType.getEntity(context, "resident"), world);
    }
    static VillagerEntity adultResident(net.minecraft.entity.Entity entity, ServerWorld world) {
        if (!(entity instanceof VillagerEntity villager) || !villager.isAlive()
                || villager.isBaby() || villager.getWorld() != world)
            throw new IllegalArgumentException("city-adult-villager-required");
        return villager;
    }
    static VillagerEntity recruitable(net.minecraft.entity.Entity entity, ServerWorld world) {
        if (!(entity instanceof VillagerEntity villager) || !villager.isAlive()
                || villager.getWorld() != world)
            throw new IllegalArgumentException("city-living-villager-required");
        return villager;
    }
    private static List<Integer> coordinates(BlockPos pos) { return List.of(pos.getX(), pos.getY(), pos.getZ()); }
    private static String barrelAvailability(ServerWorld world, BlockPos pos) {
        if (!world.isChunkLoaded(pos)) return "unloaded";
        // This nonblocking lookup does not create or refresh UNKNOWN chunk tickets.
        // world.getBlockEntity uses getWorldChunk(create=true), even for diagnostics.
        var chunk = world.getChunkManager().getWorldChunk(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null) return "unloaded";
        return chunk.getBlockEntity(pos) instanceof BarrelBlockEntity ? "present" : "missing";
    }
    private static Map<String, Object> inspect(CityRegistryState.City city, ServerWorld world) {
        if (city == null) throw new IllegalArgumentException("city-not-found");
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", city.id().toString()); result.put("name", city.name());
        var notice=CityRegistryState.get(world).publicPointNotice(city.id());result.put("publicPointNotice",notice==null?null:notice.publicView());
        result.put("center", coordinates(city.center())); result.put("radius", city.radius());
        result.put("style", city.style()); result.put("styleFallback", city.styleFallback());
        result.put("foodEnabled", city.foodEnabled());
        result.put("foodReplenishing", city.foodReplenishing());
        result.put("carrotPlots", city.carrotPlots().stream().map(CityCommands::coordinates).toList());
        result.put("cropPlots",CityRegistryState.get(world).cropPlots(city.id()).stream()
                .map(p -> Map.of("pos",coordinates(p.pos()),"crop",p.type().id())).toList());
        result.put("leader", city.leader() == null ? "none" : city.leader().toString());
        result.put("residentRecords", city.residents().size()); result.put("livingResidents", city.living());
        result.put("loadedLiving", city.residents().entrySet().stream().filter(entry -> entry.getValue()
                && world.getEntity(entry.getKey()) instanceof VillagerEntity villager && villager.isAlive()).count());
        result.put("residents", city.residents().entrySet().stream().sorted(Map.Entry.comparingByKey()).map(entry -> Map.of(
                "uuid", entry.getKey().toString(), "alive", entry.getValue(),
                "loaded", world.getEntity(entry.getKey()) != null)).toList());
        result.put("barrels", city.barrels().stream().map(pos -> Map.of("pos", coordinates(pos),
                "availability", barrelAvailability(world, pos))).toList());
        result.put("exclusions", city.exclusions()); result.put("simulation", "registry-only"); return result;
    }
    private static Object publicPointCommand(CommandContext<ServerCommandSource> context,ServerWorld world,CityRegistryState state,boolean publish)throws CommandSyntaxException{
        var city=state.find(cityName(context));if(city==null)throw new IllegalArgumentException("city-not-found");
        var player=context.getSource().getPlayerOrThrow();
        if(player.getWorld()!=world||!city.contains(player.getBlockPos())||player.getPos().squaredDistanceTo(net.minecraft.util.math.Vec3d.ofBottomCenter(city.center()))>64
                ||!world.isChunkLoaded(city.center())||!world.getWorldBorder().contains(city.center())||!city.allowsEdit(city.center()))
            throw new IllegalArgumentException("public-point-local-player-required");
        var old=state.publicPointNotice(city.id());var notice=state.publishPublicPoint(city.name(),world.getTime(),publish);
        boolean changed=!Objects.equals(old,notice);
        var result=new LinkedHashMap<String,Object>();result.put("operation",publish?"publish":"withdraw");result.put("city",city.name());
        result.put("changed",changed);result.put("operationTick",world.getTime());result.put("notice",notice==null?null:notice.publicView());
        result.put("meaning","Current members are institutionally informed; future recruitment informs at enrollment. Not a model travel decision or proof of meeting.");
        if (changed) {
            Text message = publish
                    ? Text.translatableWithFallback("jev.town.published", "%s · Meeting point published", city.name())
                    : Text.translatableWithFallback("jev.town.withdrawn", "%s · Meeting point withdrawn", city.name());
            world.getServer().getPlayerManager().broadcast(message, false);
        }
        return result;
    }
    public static void register(CommandDispatcher<ServerCommandSource> dispatcher) {
        WoodMaterialCommands.register(dispatcher);
        dispatcher.register(literal("jevcity").requires(source -> source.hasPermissionLevel(2))
                .then(literal("house-preview").then(argument("city",StringArgumentType.string())
                    .then(argument("anchor",BlockPosArgumentType.blockPos()).then(argument("rotation",StringArgumentType.word())
                        .executes(context->{
                            try {
                                var result=dev.zyzy.jev.city.build.VanillaHousePreview.inspect(context.getSource().getWorld(),cityName(context),
                                        BlockPosArgumentType.getBlockPos(context,"anchor"),StringArgumentType.getString(context,"rotation"));
                                CommandReport.send(context.getSource(), new GsonBuilder().serializeNulls().create().toJson(result));return 1;
                            }catch(IllegalArgumentException|IllegalStateException failure){context.getSource().sendError(Text.literal(failure.getMessage()));return 0;}
                        })))))
                .then(literal("charter").then(literal("public-point").then(argument("city",StringArgumentType.string())
                    .then(literal("publish").executes(context->execute(context,(c,w,s)->publicPointCommand(c,w,s,true))))
                    .then(literal("withdraw").executes(context->execute(context,(c,w,s)->publicPointCommand(c,w,s,false)))))))
                .then(literal("succession")
                    .then(literal("on").then(argument("city",StringArgumentType.string()).executes(context->execute(context,(c,w,state)->CityLeaderSuccession.configure(w,cityName(c),true)))))
                    .then(literal("off").then(argument("city",StringArgumentType.string()).executes(context->execute(context,(c,w,state)->CityLeaderSuccession.configure(w,cityName(c),false)))))
                    .then(literal("inspect").then(argument("city",StringArgumentType.string()).executes(context->execute(context,(c,w,state)->{
                        var city=state.find(cityName(c));if(city==null)throw new IllegalArgumentException("city-not-found");return state.succession(city.id()).view();
                    })))))
                .then(literal("food")
                    .then(literal("on").then(argument("city", StringArgumentType.string())
                        .executes(context -> execute(context, (c,world,state)->{
                            state.foodEnabled(cityName(c),true); return foodInspect(state.find(cityName(c)),world);
                        }))))
                    .then(literal("off").then(argument("city", StringArgumentType.string())
                        .executes(context -> execute(context, (c,world,state)->{
                            state.foodEnabled(cityName(c),false); return foodInspect(state.find(cityName(c)),world);
                        }))))
                    .then(literal("inspect").then(argument("city", StringArgumentType.string())
                        .executes(context -> execute(context, (c,world,state)->{
                            if(!state.writable()) throw new IllegalStateException(state.diagnostic());
                            return foodInspect(state.find(cityName(c)),world);
                        })))))
                .then(literal("list").executes(context -> execute(context, (c, world, state) ->
                        Map.of("writable", state.writable(), "diagnostic", state.diagnostic(), "cities",
                                state.all().stream().map(city -> inspect(city, world)).toList()))))
                .then(literal("inspect").then(argument("city", StringArgumentType.string())
                        .executes(context -> execute(context, (c, world, state) -> {
                            if (!state.writable()) throw new IllegalStateException(state.diagnostic());
                            return inspect(state.find(cityName(c)), world);
                        }))))
                .then(literal("audit")
                    .then(literal("start").then(argument("city", StringArgumentType.string())
                        .executes(context -> execute(context, (c, world, state) ->
                            CityFoodAudit.start(world, state.find(cityName(c)))))))
                    .then(literal("inspect").then(argument("city", StringArgumentType.string())
                        .executes(context -> execute(context, (c, world, state) ->
                            CityFoodAudit.inspect(world, state.find(cityName(c)))))))
                    .then(literal("stop").then(argument("city", StringArgumentType.string())
                        .executes(context -> execute(context, (c, world, state) ->
                            CityFoodAudit.stop(world, state.find(cityName(c))))))))
                .then(literal("create").then(argument("city", StringArgumentType.string())
                        .then(argument("center", BlockPosArgumentType.blockPos())
                        .then(argument("radius", IntegerArgumentType.integer(16, 128))
                        .executes(context -> execute(context, (c, world, state) -> {
                            BlockPos pos = BlockPosArgumentType.getLoadedBlockPos(c, "center");
                            var biome = world.getBiome(pos);
                            String style = biome.isIn(BiomeTags.VILLAGE_DESERT_HAS_STRUCTURE) ? "desert"
                                    : biome.isIn(BiomeTags.VILLAGE_SAVANNA_HAS_STRUCTURE) ? "savanna"
                                    : biome.isIn(BiomeTags.VILLAGE_TAIGA_HAS_STRUCTURE) ? "taiga"
                                    : biome.isIn(BiomeTags.VILLAGE_SNOWY_HAS_STRUCTURE) ? "snowy" : "plains";
                            boolean fallback = style.equals("plains")
                                    && !biome.isIn(BiomeTags.VILLAGE_PLAINS_HAS_STRUCTURE);
                            return inspect(state.create(cityName(c), pos,
                                    IntegerArgumentType.getInteger(c, "radius"), style, fallback), world);
                        }))))))
                .then(literal("recruit").then(argument("city", StringArgumentType.string())
                        .then(argument("resident", EntityArgumentType.entity())
                        .executes(context -> execute(context, (c, world, state) -> {
                            VillagerEntity villager = recruitable(EntityArgumentType.getEntity(c, "resident"), world);
                            state.recruit(cityName(c), villager.getUuid(), villager.getBlockPos());
                            var answer=new LinkedHashMap<String,Object>(inspect(state.find(cityName(c)),world));var notice=state.knownPublicPoint(villager.getUuid());
                            answer.put("recruitedResident",villager.getUuid().toString());answer.put("addressNotice",notice==null?null:notice.publicView());
                            if(notice!=null)answer.put("noticeInformedAtRecruitTick",world.getTime());return answer;
                        })))))
                .then(literal("leader").then(argument("city", StringArgumentType.string())
                        .then(argument("resident", EntityArgumentType.entity())
                        .executes(context -> execute(context, (c, world, state) -> {
                            VillagerEntity villager = resident(c, world);
                            var city = state.find(cityName(c));
                            if (city == null || !city.contains(villager.getBlockPos()))
                                throw new IllegalArgumentException("leader-outside-charter");
                            state.leader(cityName(c), villager.getUuid());
                            return inspect(state.find(cityName(c)), world);
                        })))))
                .then(literal("store").then(argument("city", StringArgumentType.string())
                        .then(argument("pos", BlockPosArgumentType.blockPos())
                        .executes(context -> execute(context, (c, world, state) -> {
                            BlockPos pos = BlockPosArgumentType.getLoadedBlockPos(c, "pos");
                            if (!(world.getBlockEntity(pos) instanceof BarrelBlockEntity barrel)
                                    || barrel.getLootTable() != null)
                                throw new IllegalArgumentException("city-explicit-barrel-required");
                            if (VillageStoreState.get(world).ownerOf(pos) != null)
                                throw new IllegalArgumentException("city-legacy-store-owned");
                            WoodToolState.requireUnclaimed(c.getSource().getWorld(),pos);
                            state.registerBarrel(cityName(c), pos, dev.zyzy.jev.city.economy.EmeraldEnterpriseState.lookup(c.getSource().getWorld()));
                            return inspect(state.find(cityName(c)), world);
                        })))))
                .then(literal("farm").then(argument("city", StringArgumentType.string())
                        .then(argument("pos", BlockPosArgumentType.blockPos())
                        .executes(context -> execute(context, (c, world, state) -> {
                            BlockPos pos = BlockPosArgumentType.getLoadedBlockPos(c, "pos");
                            var view = new LoadedBlockView(world);
                            var crop=CityRegistryState.CropType.fromLegacyCropName(
                                    dev.zyzy.jev.village.VillageFarmHarvest.cropName(view.getBlockState(pos)));
                            if (crop==null || !view.getBlockState(pos.down()).isOf(Blocks.FARMLAND) || !view.complete())
                                throw new IllegalArgumentException("city-explicit-supported-crop-plot-required");
                            if (VillageFarmState.get(world).ownerOf(pos) != null)
                                throw new IllegalArgumentException("city-legacy-farm-owned");
                            WoodToolState.requireUnclaimed(c.getSource().getWorld(),pos);
                            state.registerCropPlot(cityName(c), pos, crop, dev.zyzy.jev.city.economy.EmeraldEnterpriseState.lookup(c.getSource().getWorld()));
                            return inspect(state.find(cityName(c)), world);
                        })))))
                .then(literal("protect").then(argument("city", StringArgumentType.string())
                        .then(argument("from", BlockPosArgumentType.blockPos())
                        .then(argument("to", BlockPosArgumentType.blockPos())
                        .executes(context -> execute(context, (c, world, state) -> {
                            BlockPos a = BlockPosArgumentType.getBlockPos(c, "from"),
                                    b = BlockPosArgumentType.getBlockPos(c, "to");
                            state.protect(cityName(c), new CityRegistryState.Area(Math.min(a.getX(), b.getX()),
                                    Math.min(a.getZ(), b.getZ()), Math.max(a.getX(), b.getX()), Math.max(a.getZ(), b.getZ())));
                            return inspect(state.find(cityName(c)), world);
                        })))))));
    }
    private static Map<String,Object> foodInspect(CityRegistryState.City city, ServerWorld world) {
        if(city==null) throw new IllegalArgumentException("city-not-found");
        var residents=new ArrayList<Map<String,Object>>();
        city.residents().entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry->{
            var row=new LinkedHashMap<String,Object>(); row.put("uuid",entry.getKey().toString());
            row.put("alive",entry.getValue());
            var entity=world.getEntity(entry.getKey()); row.put("loaded",entity instanceof VillagerEntity);
            if(entity instanceof VillagerEntity resident) {
                var food=((ResidentFoodAccess)resident).jev$foodState();
                row.put("diagnostic",food.diagnostic()); row.put("writable",food.writable());
                row.put("cityMatches",city.id().equals(food.city()));
                row.put("progressTicks",food.progress()); row.put("daysDue",food.due());
                row.put("meals",food.meals()); row.put("missedMeals",food.missed()); row.put("pendingMeal",food.pending());
                row.put("carrots",ResidentFoodState.carrots(resident.getInventory()));
                int seedReserve=resident.getVillagerData().getProfession()
                        ==net.minecraft.village.VillagerProfession.FARMER?1:0;
                var rawFood=CityFoodItems.raw(resident.getInventory(),8);
                var consumableFood=CityFoodItems.consumable(resident.getInventory(),seedReserve,
                        dev.zyzy.jev.city.economy.EmeraldLaborState.publicCargo(world,city.id(),resident.getUuid()));
                row.put("rawFoodItems",rawFood==null?Map.of("status","unknown"):foodItems(rawFood));
                row.put("rawFoodPortions",rawFood==null?-1:rawFood.total());
                row.put("consumableFoodItems",consumableFood==null?Map.of("status","unknown"):foodItems(consumableFood));
                row.put("consumableFoodPortions",consumableFood==null?-1:consumableFood.total());
                row.put("plantingReserve",resident.getVillagerData().getProfession()
                        ==net.minecraft.village.VillagerProfession.FARMER?1:0);
                row.put("inCharter",city.contains(resident.getBlockPos())); row.put("adult",!resident.isBaby());
            }
            residents.add(row);
        });
        return Map.of("city",city.name(),"enabled",city.foodEnabled(),"dayTicks",ResidentFoodState.DAY_TICKS,
                "source","admin-loaded-entity-audit","residents",residents);
    }
    private static Map<String,Object> foodItems(CityFoodItems.Counts counts) {
        return Map.of("status","known","carrots",counts.carrots(),"potatoes",counts.potatoes(),
                "beetroots",counts.beetroots(),"bread",counts.bread());
    }
}
