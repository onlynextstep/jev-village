package dev.zyzy.jev;

import dev.zyzy.jev.debug.PillagerDebugAccess;
import dev.zyzy.jev.debug.VillagerDebugAccess;
import dev.zyzy.jev.debug.JevHud;
import dev.zyzy.jev.debug.VillageGuide;
import dev.zyzy.jev.ai.Action;
import dev.zyzy.jev.network.JevServerService;
import dev.zyzy.jev.village.VillageChiefService;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.command.argument.EntityArgumentType;
import net.minecraft.command.argument.BlockPosArgumentType;
import net.minecraft.entity.mob.PillagerEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.world.ChunkLevelType;
import net.minecraft.text.Text;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class JevMinecraft implements ModInitializer {
    public static final Logger LOGGER = LoggerFactory.getLogger("jev_minecraft");

    @Override public void onInitialize() {
        JevHud.initialize();
        CommandRegistrationCallback.EVENT.register((dispatcher, access, environment) ->
                dev.zyzy.jev.city.CityCommands.register(dispatcher));
        CommandRegistrationCallback.EVENT.register((dispatcher, access, environment) ->
                dev.zyzy.jev.city.economy.EmeraldAccountCommands.register(dispatcher));
        CommandRegistrationCallback.EVENT.register((dispatcher, access, environment) ->
                dev.zyzy.jev.city.economy.EmeraldSavingsCommands.register(dispatcher));
        CommandRegistrationCallback.EVENT.register((dispatcher, access, environment) ->
                dev.zyzy.jev.city.economy.EmeraldMarketCommands.register(dispatcher));
        CommandRegistrationCallback.EVENT.register((dispatcher, access, environment) ->
                dev.zyzy.jev.city.economy.EmeraldLaborCommands.register(dispatcher));
        CommandRegistrationCallback.EVENT.register((dispatcher, access, environment) ->
                dev.zyzy.jev.city.economy.EmeraldEnterpriseCommands.register(dispatcher));
        if (FabricLoader.getInstance().isDevelopmentEnvironment()) {
            CommandRegistrationCallback.EVENT.register((dispatcher, access, environment) -> {
                dev.zyzy.jev.city.CityFoodSaveProbeCommands.register(dispatcher);
                dev.zyzy.jev.city.CityFoodTransactionCommands.register(dispatcher);
                dev.zyzy.jev.city.CityFoodScatterObservationCommands.register(dispatcher);
            });
        }
        CommandRegistrationCallback.EVENT.register((dispatcher, access, environment) ->
                dev.zyzy.jev.city.WoodToolCommands.register(dispatcher));
        net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.AFTER_DAMAGE.register(
                (entity, source, baseDamage, damage, blocked) -> {
                    if (entity instanceof dev.zyzy.jev.perception.PillagerPerceptionAccess perception
                            && !blocked && damage > 0 && entity.isAlive()
                            && source.getAttacker() != null && source.getAttacker() != entity) {
                        if (entity instanceof dev.zyzy.jev.perception.PillagerMemoryAccess memory)
                            memory.jev$rememberAttack(source.getAttacker().getUuid());
                        perception.jev$recordAttack();
                    }
                });
        net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (entity instanceof VillagerEntity villager && villager.getWorld() instanceof net.minecraft.server.world.ServerWorld world)
                dev.zyzy.jev.city.CityRegistryState.get(world).died(villager.getUuid(),world.getTime());
            if (entity instanceof dev.zyzy.jev.perception.PillagerMemoryAccess memory)
                memory.jev$forgetIndividual();
            if (entity instanceof dev.zyzy.jev.perception.PillagerPerceptionAccess perception)
                perception.jev$clearPerception();
            if (entity instanceof VillagerEntity villager
                    && villager.getCommandTags().contains(VillageChiefService.CHIEF_TAG)
                    && villager.getServer() != null)
                VillageChiefService.get(villager.getServer()).revoke(villager);
        });
        ServerLifecycleEvents.SERVER_STARTING.register(dev.zyzy.jev.city.CityFoodTransactionService::start);
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            if (server.isDedicated() && FabricLoader.getInstance().isDevelopmentEnvironment()
                    && "1".equals(System.getenv("JEV_TEST_START_FROZEN"))) {
                server.getTickManager().setFrozen(true);
                LOGGER.info("Development startup frozen at gameTime={}; resume with /tick unfreeze.",
                        server.getOverworld().getTime());
            }
        });
        ServerLifecycleEvents.SERVER_STARTED.register(JevServerService::get);
        ServerLifecycleEvents.SERVER_STARTED.register(VillageChiefService::get);
        ServerLifecycleEvents.SERVER_STARTED.register(dev.zyzy.jev.city.CityFoodScatterObservation::started);
        ServerLifecycleEvents.SERVER_STARTED.register(dev.zyzy.jev.city.CityFoodSourceScatter::started);
        ServerLifecycleEvents.SERVER_STOPPING.register(JevServerService::shutdown);
        ServerLifecycleEvents.SERVER_STOPPING.register(dev.zyzy.jev.city.WoodMaterialWork::stopping);
        ServerLifecycleEvents.SERVER_STOPPING.register(dev.zyzy.jev.city.WoodToolWork::stopping);
        ServerLifecycleEvents.SERVER_STOPPING.register(dev.zyzy.jev.city.economy.EmeraldWoodMarket::stopping);
        ServerLifecycleEvents.SERVER_STOPPING.register(dev.zyzy.jev.city.economy.EmeraldSavingsService::stopping);
        ServerLifecycleEvents.SERVER_STOPPING.register(dev.zyzy.jev.city.economy.EmeraldTreasuryPurchaseService::stopping);
        ServerLifecycleEvents.SERVER_STOPPING.register(dev.zyzy.jev.city.economy.EmeraldMarketService::stopping);
        ServerLifecycleEvents.SERVER_STOPPING.register(dev.zyzy.jev.city.economy.EmeraldLaborService::stopping);
        ServerLifecycleEvents.SERVER_STOPPING.register(dev.zyzy.jev.city.economy.EmeraldEnterpriseService::stopping);
        ServerLifecycleEvents.SERVER_STOPPING.register(dev.zyzy.jev.city.economy.EmeraldEnterpriseMarket::stopping);
        ServerLifecycleEvents.SERVER_STOPPING.register(dev.zyzy.jev.city.economy.EmeraldEnterpriseInquiry::stopping);
        ServerLifecycleEvents.SERVER_STOPPING.register(dev.zyzy.jev.city.economy.EmeraldDecisionService::stopping);
        ServerLifecycleEvents.SERVER_STOPPING.register(VillageChiefService::shutdown);
        ServerLifecycleEvents.SERVER_STOPPING.register(dev.zyzy.jev.city.CityFoodSaveProbe::close);
        ServerLifecycleEvents.SERVER_STOPPING.register(dev.zyzy.jev.city.CityFoodTransactionService::stopping);
        ServerLifecycleEvents.SERVER_STOPPING.register(dev.zyzy.jev.city.CityFoodScatterObservation::stopping);
        ServerLifecycleEvents.SERVER_STOPPED.register(JevServerService::release);
        ServerLifecycleEvents.SERVER_STOPPED.register(VillageChiefService::release);
        ServerLifecycleEvents.SERVER_STOPPED.register(dev.zyzy.jev.city.CityFoodAudit::release);
        ServerLifecycleEvents.SERVER_STOPPED.register(dev.zyzy.jev.city.CityFoodKnowledge::release);
        ServerLifecycleEvents.SERVER_STOPPED.register(dev.zyzy.jev.city.CityFoodSaveProbe::release);
        ServerLifecycleEvents.SERVER_STOPPED.register(dev.zyzy.jev.city.CityFoodTransactionService::release);
        ServerLifecycleEvents.SERVER_STOPPED.register(dev.zyzy.jev.city.CityFoodScatterObservation::release);
        ServerLifecycleEvents.SERVER_STOPPED.register(dev.zyzy.jev.city.durability.FoodEndpointQuarantine::release);
        ServerTickEvents.END_SERVER_TICK.register(server -> JevServerService.get(server).tick());
        ServerTickEvents.END_SERVER_TICK.register(VillageChiefService::tick);
        ServerTickEvents.END_SERVER_TICK.register(dev.zyzy.jev.city.CityLeaderSuccession::tick);
        ServerLifecycleEvents.SERVER_STOPPED.register(dev.zyzy.jev.city.CityLeaderSuccession::release);
        ServerTickEvents.END_SERVER_TICK.register(dev.zyzy.jev.city.economy.EmeraldWoodMarket::tick);
        ServerTickEvents.END_SERVER_TICK.register(dev.zyzy.jev.city.economy.EmeraldDecisionService::tick);
        ServerTickEvents.END_SERVER_TICK.register(server -> dev.zyzy.jev.city.economy.EmeraldEnterpriseProduction.tick(server.getOverworld()));
        ServerTickEvents.END_SERVER_TICK.register(dev.zyzy.jev.city.economy.EmeraldEnterpriseService::tick);
        ServerTickEvents.END_SERVER_TICK.register(dev.zyzy.jev.city.economy.EmeraldEnterpriseInquiry::tick);
        ServerTickEvents.END_SERVER_TICK.register(dev.zyzy.jev.city.economy.EmeraldEnterpriseMarket::tick);
        ServerTickEvents.END_SERVER_TICK.register(dev.zyzy.jev.city.economy.EmeraldLaborService::tick);
        ServerTickEvents.END_SERVER_TICK.register(dev.zyzy.jev.city.economy.EmeraldTreasuryPurchaseService::tick);
        ServerTickEvents.END_SERVER_TICK.register(dev.zyzy.jev.city.economy.EmeraldSavingsService::tick);
        ServerTickEvents.END_SERVER_TICK.register(dev.zyzy.jev.city.economy.EmeraldMarketService::tick);
        ServerTickEvents.END_SERVER_TICK.register(dev.zyzy.jev.city.CityFoodService::tick);
        ServerTickEvents.END_SERVER_TICK.register(dev.zyzy.jev.city.CityFoodSaveProbe::tick);
        ServerTickEvents.END_SERVER_TICK.register(dev.zyzy.jev.city.CityFoodTransactionService::tick);
        ServerChunkEvents.CHUNK_UNLOAD.register((world, chunk) -> {
            var pos = chunk.getPos();
            world.getServer().execute(() -> VillageChiefService.get(world.getServer()).onChunkUnload(world, pos));
        });
        ServerChunkEvents.CHUNK_LEVEL_TYPE_CHANGE.register((world, chunk, oldType, newType) -> {
            if (newType == ChunkLevelType.INACCESSIBLE) {
                var pos = chunk.getPos();
                world.getServer().execute(() -> VillageChiefService.get(world.getServer()).onChunkUnload(world, pos));
            }
        });
        ServerEntityEvents.ENTITY_UNLOAD.register((entity, world) -> {
            if(entity instanceof VillagerEntity)
                dev.zyzy.jev.city.CityFoodKnowledge.unloaded(world,entity.getUuid());
            if (entity instanceof dev.zyzy.jev.perception.PillagerPerceptionAccess perception)
                perception.jev$clearPerception();
            if (entity instanceof PillagerEntity) JevServerService.get(world.getServer()).unregister(entity.getUuid());
            if (entity instanceof VillagerDebugAccess villager) villager.jev$stopVillage();
            if (entity instanceof VillagerEntity villager) VillageChiefService.get(world.getServer()).unload(villager);
        });
        CommandRegistrationCallback.EVENT.register((dispatcher, access, environment) -> dispatcher.register(
                CommandManager.literal("jev").requires(source -> source.hasPermissionLevel(2))
                        .executes(context -> VillageGuide.guide(context.getSource()))
                        .then(CommandManager.literal("guide").executes(context -> VillageGuide.guide(context.getSource())))
                        .then(VillageGuide.nearbyCommand())
                        .then(CommandManager.literal("town").executes(context -> VillageGuide.town(context.getSource())))
                        .then(CommandManager.literal("status").executes(context -> {
                            String status = JevServerService.get(context.getSource().getServer()).status();
                            context.getSource().sendFeedback(() -> Text.literal(status), false);
                            return 1;
                        }))
                        .then(CommandManager.literal("tactics")
                            .then(CommandManager.literal("on").executes(context -> {
                                JevServerService.get(context.getSource().getServer()).setTacticsEnabled(true);
                                context.getSource().sendFeedback(() -> Text.literal("Jev tactics enabled."), false);
                                return 1;
                            }))
                            .then(CommandManager.literal("off").executes(context -> {
                                JevServerService.get(context.getSource().getServer()).setTacticsEnabled(false);
                                context.getSource().sendFeedback(() -> Text.literal("Jev tactics disabled; four-action baseline."), false);
                                return 1;
                            })))
                        .then(CommandManager.literal("mode")
                            .then(CommandManager.literal("rule").executes(context -> {
                                String status = JevServerService.get(context.getSource().getServer()).mode(false);
                                context.getSource().sendFeedback(() -> Text.literal(status), false);
                                return 1;
                            }))
                            .then(CommandManager.literal("jev").executes(context -> {
                                String status = JevServerService.get(context.getSource().getServer()).mode(true);
                                context.getSource().sendFeedback(() -> Text.literal(status), false);
                                return 1;
                            })))
                        .then(CommandManager.literal("villager-debug")
                            .then(CommandManager.argument("entity", EntityArgumentType.entity()).executes(context -> {
                                var entity = EntityArgumentType.getEntity(context, "entity");
                                if (!(entity instanceof VillagerEntity)) {
                                    context.getSource().sendError(Text.literal("Target must be a villager."));
                                    return 0;
                                }
                                context.getSource().sendFeedback(
                                        () -> Text.literal(((VillagerDebugAccess) entity).jev$villageDebug()), false);
                                return 1;
                            })))
                        .then(CommandManager.literal("chief")
                            .then(CommandManager.literal("status").executes(context -> {
                                context.getSource().sendFeedback(() -> Text.literal(
                                        VillageChiefService.get(context.getSource().getServer()).status()), false);
                                return 1;
                            }))
                            .then(CommandManager.literal("mode")
                                .then(CommandManager.literal("rule").executes(context -> {
                                    String status = VillageChiefService.get(context.getSource().getServer()).mode(false);
                                    context.getSource().sendFeedback(() -> Text.literal(status), false);
                                    return 1;
                                }))
                                .then(CommandManager.literal("deepseek").executes(context -> {
                                    String status = VillageChiefService.get(context.getSource().getServer()).mode(true);
                                    context.getSource().sendFeedback(() -> Text.literal(status), false);
                                    return 1;
                                })))
                            .then(CommandManager.literal("appoint")
                                .then(CommandManager.argument("entity", EntityArgumentType.entity()).executes(context -> {
                                    var entity = EntityArgumentType.getEntity(context, "entity");
                                    if (!(entity instanceof VillagerEntity villager)
                                            || !VillageChiefService.get(context.getSource().getServer()).appoint(villager)) {
                                        context.getSource().sendError(Text.literal("Chief appointment rejected."));
                                        return 0;
                                    }
                                    context.getSource().sendFeedback(() -> Text.literal("Appointed chief " + villager.getUuid()), false);
                                    return 1;
                                })))
                            .then(CommandManager.literal("revoke")
                                .then(CommandManager.argument("entity", EntityArgumentType.entity()).executes(context -> {
                                    var entity = EntityArgumentType.getEntity(context, "entity");
                                    if (!(entity instanceof VillagerEntity villager)) return 0;
                                    VillageChiefService.get(context.getSource().getServer()).revoke(villager);
                                    context.getSource().sendFeedback(() -> Text.literal("Revoked chief " + villager.getUuid()), false);
                                    return 1;
                                })))
                            .then(CommandManager.literal("store")
                                .then(CommandManager.literal("register")
                                    .then(CommandManager.argument("entity", EntityArgumentType.entity())
                                        .then(CommandManager.argument("barrel", BlockPosArgumentType.blockPos())
                                            .executes(context -> {
                                                var entity = EntityArgumentType.getEntity(context, "entity");
                                                var pos = BlockPosArgumentType.getBlockPos(context, "barrel");
                                                if (!(entity instanceof VillagerEntity villager)
                                                        || !VillageChiefService.get(context.getSource().getServer())
                                                            .registerStore(villager, pos)) {
                                                    context.getSource().sendError(Text.literal("Chief store registration rejected."));
                                                    return 0;
                                                }
                                                context.getSource().sendFeedback(() -> Text.literal(
                                                        "Registered chief store " + villager.getUuid() + " at " + pos.toShortString()), false);
                                                return 1;
                                            }))))
                                .then(CommandManager.literal("unregister")
                                    .then(CommandManager.argument("entity", EntityArgumentType.entity())
                                        .executes(context -> {
                                            var entity = EntityArgumentType.getEntity(context, "entity");
                                            if (!(entity instanceof VillagerEntity villager)
                                                    || !VillageChiefService.get(context.getSource().getServer())
                                                        .unregisterStore(villager)) {
                                                context.getSource().sendError(Text.literal("Chief store unregister rejected."));
                                                return 0;
                                            }
                                            context.getSource().sendFeedback(() -> Text.literal(
                                                    "Unregistered chief store " + villager.getUuid()), false);
                                            return 1;
                                        }))))
                            .then(CommandManager.literal("farm")
                                .then(CommandManager.literal("register")
                                    .then(CommandManager.argument("entity", EntityArgumentType.entity())
                                        .then(CommandManager.argument("crop", BlockPosArgumentType.blockPos())
                                            .executes(context -> {
                                                var entity = EntityArgumentType.getEntity(context, "entity");
                                                var pos = BlockPosArgumentType.getBlockPos(context, "crop");
                                                if (!(entity instanceof VillagerEntity villager)
                                                        || !VillageChiefService.get(context.getSource().getServer())
                                                            .registerFarm(villager, pos)) {
                                                    context.getSource().sendError(Text.literal("Chief farm registration rejected."));
                                                    return 0;
                                                }
                                                context.getSource().sendFeedback(() -> Text.literal(
                                                        "Registered chief farm " + villager.getUuid() + " at " + pos.toShortString()), false);
                                                return 1;
                                            }))))
                                .then(CommandManager.literal("unregister")
                                    .then(CommandManager.argument("entity", EntityArgumentType.entity())
                                        .then(CommandManager.argument("crop", BlockPosArgumentType.blockPos())
                                            .executes(context -> {
                                                var entity = EntityArgumentType.getEntity(context, "entity");
                                                var pos = BlockPosArgumentType.getBlockPos(context, "crop");
                                                if (!(entity instanceof VillagerEntity villager)
                                                        || !VillageChiefService.get(context.getSource().getServer())
                                                            .unregisterFarm(villager, pos)) {
                                                    context.getSource().sendError(Text.literal("Chief farm unregister rejected."));
                                                    return 0;
                                                }
                                                context.getSource().sendFeedback(() -> Text.literal(
                                                        "Unregistered chief farm " + villager.getUuid() + " at " + pos.toShortString()), false);
                                                return 1;
                                            })))))
                            .then(CommandManager.literal("build")
                                .then(CommandManager.literal("register")
                                    .then(CommandManager.argument("entity", EntityArgumentType.entity())
                                        .then(CommandManager.argument("anchor", BlockPosArgumentType.blockPos())
                                            .executes(context -> {
                                                var entity = EntityArgumentType.getEntity(context, "entity");
                                                var pos = BlockPosArgumentType.getBlockPos(context, "anchor");
                                                if (!(entity instanceof VillagerEntity villager)
                                                        || !VillageChiefService.get(context.getSource().getServer())
                                                            .registerBuild(villager, pos)) {
                                                    context.getSource().sendError(Text.literal("Chief build registration rejected."));
                                                    return 0;
                                                }
                                                context.getSource().sendFeedback(() -> Text.literal(
                                                        "Registered chief blueprint cobblestone_wall_3 at "
                                                                + pos.toShortString()), false);
                                                return 1;
                                            }))))
                                .then(CommandManager.literal("unregister")
                                    .then(CommandManager.argument("entity", EntityArgumentType.entity())
                                        .executes(context -> {
                                            var entity = EntityArgumentType.getEntity(context, "entity");
                                            if (!(entity instanceof VillagerEntity villager)
                                                    || !VillageChiefService.get(context.getSource().getServer())
                                                        .unregisterBuild(villager)) {
                                                context.getSource().sendError(Text.literal("Chief build unregister rejected."));
                                                return 0;
                                            }
                                            context.getSource().sendFeedback(() -> Text.literal(
                                                    "Unregistered chief blueprint " + villager.getUuid()), false);
                                            return 1;
                                        }))))
                            .then(CommandManager.literal("inspect")
                                .then(CommandManager.argument("entity", EntityArgumentType.entity()).executes(context -> {
                                    var entity = EntityArgumentType.getEntity(context, "entity");
                                    if (!(entity instanceof VillagerEntity villager)) return 0;
                                    context.getSource().sendFeedback(() -> Text.literal(
                                            VillageChiefService.get(context.getSource().getServer()).chiefStatus(villager)), false);
                                    return 1;
                                })))
                            .then(CommandManager.literal("plan")
                                .then(CommandManager.argument("entity", EntityArgumentType.entity()).executes(context -> {
                                    var entity = EntityArgumentType.getEntity(context, "entity");
                                    if (!(entity instanceof VillagerEntity villager)) return 0;
                                    String result = VillageChiefService.get(context.getSource().getServer()).plan(villager, true);
                                    context.getSource().sendFeedback(() -> Text.literal(result), false);
                                    return 1;
                                }))))
                        .then(CommandManager.literal("debug").executes(context -> {
                            var source = context.getSource();
                            var player = source.getPlayerOrThrow();
                            var nearby = source.getWorld().getEntitiesByClass(PillagerEntity.class,
                                    player.getBoundingBox().expand(32), entity -> entity.isAlive());
                            source.sendFeedback(() -> Text.literal("Jev: " + nearby.size()
                                    + " pillagers within 32 blocks; showing at most 10. Confidence=1 is deterministic, not model probability."), false);
                            nearby.stream().sorted(java.util.Comparator.comparingDouble(player::squaredDistanceTo))
                                    .limit(10).forEach(entity -> source.sendFeedback(
                                            () -> Text.literal(((PillagerDebugAccess) entity).jev$debug()), false));
                            return nearby.size();
                        }))));
        CommandRegistrationCallback.EVENT.register((dispatcher, access, environment) -> dispatcher.register(
                CommandManager.literal("jevtrade").requires(source -> source.hasPermissionLevel(2))
                    .then(CommandManager.literal("request").executes(context -> {
                        var player = context.getSource().getPlayerOrThrow();
                        var chief = player.getServerWorld().getEntitiesByClass(VillagerEntity.class,
                                player.getBoundingBox().expand(24), entity -> entity.isAlive()
                                        && entity.getCommandTags().contains(VillageChiefService.CHIEF_TAG))
                                .stream().min(java.util.Comparator.comparingDouble(player::squaredDistanceTo))
                                .orElse(null);
                        if (chief == null) {
                            context.getSource().sendError(Text.literal("No appointed chief nearby."));
                            return 0;
                        }
                        String result = VillageChiefService.get(context.getSource().getServer())
                                .requestTrade(player, chief);
                        context.getSource().sendFeedback(() -> Text.literal(result), false);
                        return result.startsWith("trade-chief-") ? 0 : 1;
                    }))));
        if (FabricLoader.getInstance().isDevelopmentEnvironment()) {
            CommandRegistrationCallback.EVENT.register((dispatcher, access, environment) -> {
                var entityArgument = CommandManager.argument("entity", EntityArgumentType.entity());
                for (Action action : Action.values()) {
                    if (action == Action.FLEE || action == Action.GO_HOME || action == Action.WORK
                            || action == Action.STORE || action == Action.FARM || action == Action.BUILD) continue;
                    entityArgument.then(CommandManager.literal(action.name()).executes(context -> {
                        var entity = EntityArgumentType.getEntity(context, "entity");
                        if (!(entity instanceof PillagerEntity) || !(entity instanceof PillagerDebugAccess debug)) {
                            context.getSource().sendError(Text.literal("Jev force rejected: target must be a Pillager."));
                            return 0;
                        }
                        boolean accepted = debug.jev$force(action);
                        String result = "Jev force " + (accepted ? "accepted" : "rejected")
                                + ": entity=" + entity.getUuid() + " action=" + action;
                        context.getSource().sendFeedback(() -> Text.literal(result), false);
                        return accepted ? 1 : 0;
                    }));
                }
                dispatcher.register(CommandManager.literal("jevforce")
                        .requires(source -> source.hasPermissionLevel(2)).then(entityArgument));
                // Fabric development does not enable SharedConstants.isDevelopment, so the vanilla
                // /raid command may be absent. These fixtures invoke the same public vanilla APIs.
                dispatcher.register(CommandManager.literal("jevfixture")
                        .requires(source -> source.hasPermissionLevel(3))
                        .then(CommandManager.literal("patrol-set")
                            .then(CommandManager.argument("entities", EntityArgumentType.entities())
                                .then(CommandManager.argument("destination", BlockPosArgumentType.blockPos())
                                    .executes(context -> {
                                        var entities = EntityArgumentType.getEntities(context, "entities");
                                        if (entities.stream().anyMatch(entity -> !(entity instanceof PillagerEntity))) {
                                            context.getSource().sendError(Text.literal("Fixture requires only Pillagers."));
                                            return 0;
                                        }
                                        var destination = BlockPosArgumentType.getBlockPos(context, "destination");
                                        boolean leader = true;
                                        for (var entity : entities) {
                                            var pillager = (PillagerEntity) entity;
                                            pillager.setPatrolTarget(destination);
                                            pillager.setPatrolLeader(leader);
                                            pillager.setAiDisabled(false);
                                            leader = false;
                                            context.getSource().sendFeedback(() -> Text.literal("Patrol fixture uuid="
                                                    + pillager.getUuid() + " leader=" + pillager.isPatrolLeader()
                                                    + " target=" + pillager.getPatrolTarget()), false);
                                        }
                                        return entities.size();
                                    }))))
                        .then(CommandManager.literal("raid-start").executes(context -> {
                            var player = context.getSource().getPlayerOrThrow();
                            var world = player.getServerWorld();
                            if (world.hasRaidAt(player.getBlockPos())) {
                                context.getSource().sendError(Text.literal("Fixture refused: an existing raid is nearby."));
                                return 0;
                            }
                            var manager = world.getRaidManager();
                            var raid = manager.startRaid(player, player.getBlockPos());
                            if (raid == null) {
                                context.getSource().sendError(Text.literal("Vanilla RaidManager rejected creation."));
                                return 0;
                            }
                            raid.setBadOmenLevel(1);
                            manager.markDirty();
                            context.getSource().sendFeedback(() -> Text.literal("Created a raid id=" + raid.getRaidId()), false);
                            return 1;
                        }))
                        .then(CommandManager.literal("raid-check").executes(context -> {
                            var player = context.getSource().getPlayerOrThrow();
                            var raid = player.getServerWorld().getRaidAt(player.getBlockPos());
                            if (raid == null) {
                                context.getSource().sendError(Text.literal("No active raid."));
                                return 0;
                            }
                            context.getSource().sendFeedback(() -> Text.literal("Found a started raid id=" + raid.getRaidId()
                                    + " active=" + raid.isActive() + " finished=" + raid.isFinished()
                                    + " groups=" + raid.getGroupsSpawned() + " raiders=" + raid.getRaiderCount()), false);
                            return 1;
                        }))
                        .then(CommandManager.literal("raid-stop").executes(context -> {
                            var player = context.getSource().getPlayerOrThrow();
                            var raid = player.getServerWorld().getRaidAt(player.getBlockPos());
                            if (raid == null) return 0;
                            raid.invalidate();
                            context.getSource().sendFeedback(() -> Text.literal("Stopped raid."), false);
                            return 1;
                        })));
            });
        }
        LOGGER.info("Jev Minecraft initialized. Use /jev for the field guide and /jev status for provider details.");
    }
}
