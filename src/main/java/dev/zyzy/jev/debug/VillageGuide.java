package dev.zyzy.jev.debug;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.zyzy.jev.city.ResidentFoodAccess;
import dev.zyzy.jev.city.CityRegistryState;
import dev.zyzy.jev.city.economy.EmeraldAccountRegistryState;
import dev.zyzy.jev.city.economy.EmeraldAccountService;
import dev.zyzy.jev.city.economy.EmeraldLaborState;
import dev.zyzy.jev.village.VillageChiefService;
import net.minecraft.command.argument.UuidArgumentType;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.registry.Registries;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.text.ClickEvent;
import net.minecraft.text.HoverEvent;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import net.minecraft.server.world.ServerWorld;

import java.util.Comparator;
import java.util.Locale;
import java.util.UUID;

import static net.minecraft.server.command.CommandManager.argument;
import static net.minecraft.server.command.CommandManager.literal;

/** On-demand, server-side observations. No subscriptions, AI requests or chunk loads. */
public final class VillageGuide {
    private static final int RADIUS = 32;
    private static final int PAGE_SIZE = 6;

    private VillageGuide() {}

    public static LiteralArgumentBuilder<ServerCommandSource> nearbyCommand() {
        return literal("nearby")
                .executes(context -> nearby(context.getSource()))
                .then(argument("resident", UuidArgumentType.uuid()).executes(context ->
                        inspect(context.getSource(), UuidArgumentType.getUuid(context, "resident"))));
    }

    public static int guide(ServerCommandSource source) {
        send(source, heading(label("title", "Village field guide")));
        send(source, label("start", "Stand near villagers. Select a command in chat.").formatted(Formatting.GRAY));
        send(source, link(Text.literal("/jev nearby"), "/jev nearby")
                .append(label("nearby", "   Villagers, health and actions").formatted(Formatting.WHITE)));
        send(source, link(Text.literal("/jev town"), "/jev town")
                .append(label("town", "   Local treasury, meals and jobs").formatted(Formatting.WHITE)));
        send(source, link(Text.literal("/jev hud village"), "/jev hud village")
                .append(label("watch", "   Watch live · /jev hud off to hide").formatted(Formatting.WHITE)));
        send(source, Text.literal("/function jev_lab:setup").styled(style -> style.withColor(Formatting.YELLOW)
                .withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, "/function jev_lab:setup")))
                .append(label("lab", "   Builds a lab · new flat test world only").formatted(Formatting.GRAY)));
        send(source, link(Text.literal("/jev status"), "/jev status")
                .append(label("status", "   Decision provider and usage").formatted(Formatting.WHITE)));
        send(source, link(Text.literal("/jev chief status"), "/jev chief status")
                .append(label("chief_status", "   Village leadership").formatted(Formatting.WHITE)));
        return 1;
    }

    static java.util.List<VillagerEntity> residents(net.minecraft.server.world.ServerWorld world, Vec3d origin) {
        var villagers = world.getEntitiesByClass(VillagerEntity.class,
                Box.of(origin, RADIUS * 2, RADIUS * 2, RADIUS * 2), villager -> inRange(villager, origin));
        villagers.sort(Comparator.comparingDouble((VillagerEntity v) -> v.getPos().squaredDistanceTo(origin))
                .thenComparing(VillagerEntity::getUuid));
        return villagers;
    }

    private static int nearby(ServerCommandSource source) {
        Vec3d origin = source.getPosition();
        var villagers = residents(source.getWorld(), origin);
        if (villagers.isEmpty()) {
            send(source, heading(label("none", "No villagers within %s blocks", RADIUS)));
            send(source, label("tip", "Find a village or use a villager spawn egg in Creative.").formatted(Formatting.GRAY));
            return 0;
        }
        String chiefs = Long.toString(villagers.stream().filter(VillageGuide::isChief).count());
        int shown = Math.min(villagers.size(), PAGE_SIZE);
        send(source, heading(label("count", "Nearby %s/%s   Chiefs %s", shown, villagers.size(), chiefs)));
        for (var villager : villagers.subList(0, shown)) {
            var activity = ((VillagerDebugAccess) villager).jev$activitySnapshot();
            int distance = (int) Math.round(villager.getPos().distanceTo(origin));
            var row = Text.literal(distance + "m  ").formatted(Formatting.GRAY)
                    .append(role(villager)).append("  ").append(health(villager))
                    .append("  ").append(visibleActivity(villager, activity)).append(" · ").append(provider(activity));
            send(source, link(row, "/jev nearby " + villager.getUuid()));
        }
        send(source, link(label("refresh", "Refresh"), "/jev nearby")
                .append(label("select", "   Select a villager for details").formatted(Formatting.GRAY)));
        return shown;
    }

    private static int inspect(ServerCommandSource source, UUID id) {
        if (!(source.getWorld().getEntity(id) instanceof VillagerEntity villager)
                || !inRange(villager, source.getPosition())) {
            send(source, label("gone", "Villager out of range. ").formatted(Formatting.GRAY)
                    .append(link(label("refresh", "Refresh"), "/jev nearby")));
            return 0;
        }
        var activity = ((VillagerDebugAccess) villager).jev$activitySnapshot();
        send(source, heading(role(villager)).append("  ").append(health(villager)));
        send(source, label("location", "Position  %s", villager.getBlockPos().toShortString()).formatted(Formatting.GRAY));
        send(source, label("action", "Jev action  %s", action(activity))
                .append("   ").append(label("source", "Source  %s", provider(activity))));
        send(source, label("phase", "Vanilla activity  %s", vanillaActivity(villager)));
        var food = ((ResidentFoodAccess) villager).jev$foodState();
        if (food.city() != null && food.writable()) {
            send(source, label("meals", "Meals %s   Missed %s   %s", Long.toString(food.meals()), Long.toString(food.missed()),
                    label("food." + food.hungerPhase(), food.hungerPhase())));
        }
        send(source, link(label("back", "Nearby villagers"), "/jev nearby").append("    ")
                .append(link(label("refresh", "Refresh"), "/jev nearby " + id)));
        return 1;
    }

    /** Registered citizens and loaded entities are different populations. Never load a chunk to fill a gap. */
    public static int town(ServerCommandSource source) {
        var world = source.getWorld();
        var registry = world.getRegistryKey().equals(World.OVERWORLD) ? CityRegistryState.lookup(world) : null;
        if (registry != null && !registry.writable()) {
            send(source, label("locked", "Village records unavailable").formatted(Formatting.RED));
            return 0;
        }
        var city = registry == null ? null : registry.all().stream()
                .filter(c -> c.contains(BlockPos.ofFloored(source.getPosition())))
                .findFirst().orElse(null);
        if (city == null) {
            send(source, label("no_town", "Outside a registered village. Try /jev nearby or visit the lab.").formatted(Formatting.GRAY));
            return 0;
        }
        send(source, heading(Text.literal(city.name())));
        int loaded = 0, observed = 0, hungry = 0;
        long meals = 0, missed = 0;
        for (var entry : city.residents().entrySet()) {
            if (!entry.getValue() || !(world.getEntity(entry.getKey()) instanceof VillagerEntity v) || !v.isAlive()) continue;
            loaded++;
            var food = ((ResidentFoodAccess) v).jev$foodState();
            if (!food.writable() || !city.id().equals(food.city())) continue;
            observed++;
            meals += food.meals();
            missed += food.missed();
            if (food.pending()) hungry++;
        }
        send(source, label("population", "Loaded %s/%s registered living   Farm plots %s",
                loaded, Long.toString(city.living()), registry.cropPlots(city.id()).size()));
        send(source, label("treasury", "Treasury   %s emeralds", treasury(world, city)).formatted(Formatting.GREEN));
        if (!city.foodEnabled()) send(source, label("food_off", "Meal clock off").formatted(Formatting.GRAY));
        else if (observed == 0) send(source, label("food_unknown", "No loaded meal records").formatted(Formatting.GRAY));
        else send(source, label("food_seen", "%s tracked   Meals %s   Missed %s   Waiting %s",
                observed, Long.toString(meals), Long.toString(missed), hungry));
        var labor = EmeraldLaborState.lookup(world);
        if (labor == null || !labor.enabled(city.id())) {
            send(source, label("labor_off", "Public hiring inactive").formatted(Formatting.GRAY));
        } else send(source, label("labor_on", "Public hiring enabled").formatted(Formatting.GREEN));
        if (labor != null) {
            var contracts = labor.contracts().stream().filter(c -> city.id().equals(c.city())).toList();
            if (!contracts.isEmpty()) {
                long paid = contracts.stream().filter(c -> c.stage() == EmeraldLaborState.Stage.PAID).count();
                send(source, label("contracts", "Public contracts on file %s   Paid %s", contracts.size(), Long.toString(paid)));
                var last = contracts.getLast();
                String stage = last.stage().name().toLowerCase(Locale.ROOT);
                var stageName = label("contract." + stage, stage);
                send(source, label("last", "Latest   %s   Harvest %s   Delivered %s   Wage offer %s",
                        stageName, last.produced(), last.delivered(), last.wage()));
            }
        }
        send(source, link(label("refresh", "Refresh"), "/jev town").append("    ")
                .append(link(label("back", "Nearby villagers"), "/jev nearby")));
        return 1;
    }

    private static Text treasury(ServerWorld world, CityRegistryState.City city) {
        var accounts = EmeraldAccountRegistryState.lookup(world);
        if (accounts != null && accounts.writable()) {
            var treasury = accounts.treasury(city.id());
            if (treasury != null) {
                try {
                    var amount = EmeraldAccountService.inspect(world, treasury.accountId()).get("emeraldCount");
                    if (amount instanceof Number count) return Text.literal(count.toString());
                } catch (IllegalArgumentException | IllegalStateException unavailable) {
                    // Do not substitute a zero balance for an unavailable account or history.
                }
            }
        }
        return label("unknown", "Unknown").formatted(Formatting.GRAY);
    }

    private static boolean inRange(VillagerEntity villager, Vec3d origin) {
        return villager.isAlive() && !villager.isRemoved() && villager.getPos().squaredDistanceTo(origin) <= RADIUS * RADIUS;
    }

    private static boolean isChief(VillagerEntity villager) {
        return villager.getCommandTags().contains(VillageChiefService.CHIEF_TAG);
    }

    static MutableText role(VillagerEntity villager) {
        var profession = Registries.VILLAGER_PROFESSION.getId(villager.getVillagerData().getProfession());
        MutableText role;
        if (villager.isBaby()) role = label("child", "Child");
        else if (villager.getVillagerData().getProfession() == net.minecraft.village.VillagerProfession.NONE)
            role = label("unemployed", "Unemployed");
        else role = Text.translatableWithFallback("entity.minecraft.villager." + profession.getPath(), profession.getPath());
        var name = villager.getCustomName();
        if (name != null) {
            // Copy plain, bounded text only. Never inherit a world-supplied click event.
            String plain = name.asTruncatedString(12).replaceAll("[\\p{Cntrl}§]", "").strip();
            if (!plain.isEmpty()) role = Text.literal(plain + " · ").append(role);
        }
        if (isChief(villager)) return label("chief", "Chief · %s", role).formatted(Formatting.GOLD);
        return role.formatted(Formatting.WHITE);
    }

    static MutableText health(VillagerEntity villager) {
        float hp = villager.getHealth();
        String value = hp == (int) hp ? Integer.toString((int) hp) : String.format(Locale.ROOT, "%.1f", hp);
        return Text.literal(value + " HP").formatted(hp <= villager.getMaxHealth() / 4 ? Formatting.RED : Formatting.GREEN);
    }

    static MutableText action(VillagerActivitySnapshot activity) {
        if (!activity.initialized()) return label("unknown", "Unknown").formatted(Formatting.GRAY);
        String key = activity.action().name().toLowerCase(Locale.ROOT);
        String fallback = key.replace('_', ' ');
        return label("action." + key, fallback).formatted(Formatting.AQUA);
    }

    /** Vanilla can be working or sleeping while the Jev controller has nothing to execute. */
    static MutableText visibleActivity(VillagerEntity villager, VillagerActivitySnapshot snapshot) {
        if ("vanilla".equals(snapshot.provider()) && snapshot.initialized()
                && snapshot.action() == dev.zyzy.jev.ai.Action.IDLE) return vanillaActivity(villager);
        return action(snapshot);
    }

    private static MutableText vanillaActivity(VillagerEntity villager) {
        if (villager.isSleeping()) return label("sleep", "sleeping").formatted(Formatting.AQUA);
        var phase = villager.getBrain().getFirstPossibleNonCoreActivity();
        if (phase.isEmpty()) return label("unknown", "Unknown").formatted(Formatting.GRAY);
        String id = phase.get().getId();
        return label("phase." + id, id.replace('_', ' ')).formatted(Formatting.AQUA);
    }

    static MutableText provider(VillagerActivitySnapshot activity) {
        if (!activity.initialized()) return label("unknown", "Unknown");
        String name = activity.provider();
        if (name.startsWith("waiting-jev")) return label("waiting", "Waiting");
        return switch (name) {
            case "vanilla" -> label("vanilla", "Vanilla");
            case "rule-based" -> label("rules", "Local");
            case "rule-fallback" -> label("fallback", "Fallback");
            case "jev" -> Text.literal("Jev");
            default -> Text.literal(name);
        };
    }

    private static MutableText heading(MutableText title) {
        return Text.literal("Jev  ").formatted(Formatting.DARK_GREEN, Formatting.BOLD)
                .append(title.formatted(Formatting.GOLD));
    }

    private static MutableText link(MutableText text, String command) {
        return text.styled(style -> style.withColor(Formatting.AQUA)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Text.literal(command))));
    }

    static MutableText label(String key, String fallback, Object... args) {
        return Text.translatableWithFallback("jev.guide." + key, fallback, args);
    }

    private static void send(ServerCommandSource source, Text line) {
        source.sendFeedback(() -> line, false);
    }
}
