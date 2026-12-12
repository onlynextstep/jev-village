package dev.zyzy.jev.city;

import dev.zyzy.jev.city.durability.FoodInventoryGuard;
import dev.zyzy.jev.city.economy.EmeraldEnterpriseState;
import dev.zyzy.jev.city.economy.EmeraldLaborService;
import dev.zyzy.jev.village.VillageFarmHarvest;
import dev.zyzy.jev.village.VillageFarmState;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.CropBlock;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.village.VillagerProfession;
import net.minecraft.world.GameRules;
import net.minecraft.world.World;

/** One authorized city harvest. It never supplies a seed from private stock or delivers to a store. */
public final class CityCropHarvest {
    private CityCropHarvest() { }

    /** Item counts describe completed production only, not a forecast or a rejected loot sample. */
    public record Result(boolean harvested, String diagnostic, String crop, Map<String, Integer> gross,
                         Map<String, Integer> replanted, Map<String, Integer> net) {
        public Result {
            gross = Map.copyOf(gross); replanted = Map.copyOf(replanted); net = Map.copyOf(net);
        }
        public int grossProduce() {
            return gross.getOrDefault(switch (crop) {
                case "carrots" -> "minecraft:carrot";
                case "potatoes" -> "minecraft:potato";
                case "beetroots" -> "minecraft:beetroot";
                case "wheat" -> "minecraft:wheat";
                default -> "unknown";
            }, 0);
        }
    }

    private static Result rejected(String reason, BlockState state) {
        return new Result(false, reason, state == null ? "unknown" : VillageFarmHarvest.cropName(state),
                Map.of(), Map.of(), Map.of());
    }

    /** No loot evaluation here: a model candidate must not reroll or predict the actual yield. */
    public static boolean eligible(ServerWorld world, VillagerEntity farmer, BlockPos pos) {
        if (world == null || farmer == null || pos == null || !world.getServer().isOnThread()
                || world.getRegistryKey() != World.OVERWORLD || farmer.getWorld() != world
                || !farmer.isAlive() || farmer.isRemoved() || farmer.isBaby() || farmer.isAiDisabled()
                || farmer.isSleeping() || farmer.hasCustomer()
                || farmer.getVillagerData().getProfession() != VillagerProfession.FARMER
                || !world.getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING)
                || !world.getGameRules().getBoolean(GameRules.DO_TILE_DROPS)
                || !((CityCropHarvestAccess)farmer).jev$cityCropHarvestHistory().writable()
                || !FoodInventoryGuard.operationAllowed(farmer.getInventory())
                || !validInventory(farmer.getInventory())) return false;
        var registry = CityRegistryState.lookup(world);
        if (registry == null || !registry.writable()) return false;
        var city = registry.residentOwner(farmer.getUuid());
        if (city == null || !city.foodEnabled() || !Boolean.TRUE.equals(city.residents().get(farmer.getUuid()))
                || !city.contains(farmer.getBlockPos()) || !city.allowsEdit(pos)
                || EmeraldLaborService.enabled(world, city.id())) return false;
        var food = ((ResidentFoodAccess)farmer).jev$foodState();
        if (!food.writable() || !city.id().equals(food.city())) return false;
        var plot = registry.cropPlot(city.id(), pos);
        var view = new LoadedBlockView(world);
        var state = view.getBlockState(pos);
        var soil = view.getBlockState(pos.down());
        var actual = CityRegistryState.CropType.fromLegacyCropName(VillageFarmHarvest.cropName(state));
        if (!view.complete() || plot == null || actual == null || plot.type() != actual
                || !soil.isOf(Blocks.FARMLAND) || !(state.getBlock() instanceof CropBlock crop)
                || !crop.isMature(state) || !crop.withAge(0).canPlaceAt(world, pos)
                || VillageFarmState.get(world).ownerOf(pos) != null) return false;
        var property = EmeraldEnterpriseState.lookup(world);
        return property == null || property.writable() && property.facilityOwner(pos) == null;
    }

    private static boolean validInventory(SimpleInventory inventory) {
        if (inventory.size() != 8) return false;
        for (int slot = 0; slot < inventory.size(); slot++) {
            var stack = inventory.getStack(slot);
            if (stack == null || stack.getCount() < 0
                    || !stack.isEmpty() && stack.getCount() > inventory.getMaxCount(stack)) return false;
        }
        return true;
    }

    private static Item planting(BlockState state) {
        if (state.isOf(Blocks.CARROTS)) return Items.CARROT;
        if (state.isOf(Blocks.POTATOES)) return Items.POTATO;
        if (state.isOf(Blocks.BEETROOTS)) return Items.BEETROOT_SEEDS;
        return Items.WHEAT_SEEDS;
    }

    private static void count(Map<String, Integer> counts, ItemStack stack) {
        if (!stack.isEmpty()) counts.merge(Registries.ITEM.getId(stack.getItem()).toString(), stack.getCount(), Math::addExact);
    }

    private static boolean insertAll(SimpleInventory inventory, ItemStack drop) {
        // SimpleInventory.addStack caps a new slot and empties its input even when the inventory
        // limit is smaller than a customized stack's item limit. Split first so no units disappear.
        int remaining = drop.getCount();
        int limit = inventory.getMaxCount(drop);
        if (limit < 1) return false;
        while (remaining > 0) {
            int amount = Math.min(remaining, limit);
            if (!inventory.addStack(drop.copyWithCount(amount)).isEmpty()) return false;
            remaining -= amount;
        }
        return true;
    }

    /** Call once per approved task, including failures; callers must end rather than retry the same permission. */
    public static Result harvest(ServerWorld world, VillagerEntity farmer, BlockPos pos, BlockState expectedMature) {
        if (expectedMature == null || !eligible(world, farmer, pos)) return rejected("ineligible", expectedMature);
        var mature = new LoadedBlockView(world).getBlockState(pos);
        if (!mature.equals(expectedMature)) return rejected("mature-crop-changed", expectedMature);
        var source = farmer.getInventory();
        var before = new SimpleInventory(source.size());
        var after = new SimpleInventory(source.size());
        for (int slot = 0; slot < source.size(); slot++) {
            before.setStack(slot, source.getStack(slot).copy());
            after.setStack(slot, source.getStack(slot).copy());
        }
        // 1.21.1 Block.getDroppedStacks evaluates loot only; it does not spawn or break the crop.
        List<ItemStack> drops = Block.getDroppedStacks(mature, world, pos, null, farmer, ItemStack.EMPTY);
        var gross = new LinkedHashMap<String, Integer>();
        var net = new LinkedHashMap<String, Integer>();
        var seedItem = planting(mature);
        boolean seedTaken = false;
        int total = 0;
        for (var original : drops) {
            if (original == null || original.getCount() < 0) return rejected("invalid-loot", mature);
            if (original.isEmpty()) continue;
            if (original.getCount() > original.getMaxCount()) return rejected("invalid-loot", mature);
            total += original.getCount();
            if (total > 8 * 64 + 1) return rejected("inventory-full", mature);
            count(gross, original);
            var drop = original.copy();
            if (!seedTaken && drop.isOf(seedItem)) { drop.decrement(1); seedTaken = true; }
            count(net, drop);
            // The full remainder, including seeds and poisonous potatoes, must fit without dropping it.
            if (!drop.isEmpty() && !insertAll(after, drop)) return rejected("inventory-full", mature);
        }
        if (!seedTaken) return rejected("no-yield-planting-item", mature);
        if (!eligible(world, farmer, pos) || !new LoadedBlockView(world).getBlockState(pos).equals(mature))
            return rejected("crop-or-permission-changed", mature);
        for (int slot = 0; slot < source.size(); slot++)
            if (!ItemStack.areEqual(source.getStack(slot), before.getStack(slot)))
                return rejected("inventory-changed", mature);
        var replanted = Map.of(Registries.ITEM.getId(seedItem).toString(), 1);
        var result = new Result(true, "harvested", VillageFarmHarvest.cropName(mature), gross, replanted, net);
        var city = CityRegistryState.get(world).residentOwner(farmer.getUuid());
        var history = ((CityCropHarvestAccess)farmer).jev$cityCropHarvestHistory();
        var receipt = new CityCropHarvestHistory.Receipt(city.id(), pos, world.getTime(), result.crop(), gross, replanted, net);
        var planted = ((CropBlock)mature.getBlock()).withAge(0);
        if (!world.setBlockState(pos, planted, 3)) return rejected("replant-failed", mature);
        try {
            for (int slot = 0; slot < source.size(); slot++) source.setStack(slot, after.getStack(slot).copy());
            source.markDirty();
            if (!history.record(receipt)) throw new IllegalStateException("harvest-history-unavailable");
        } catch (RuntimeException failure) {
            for (int slot = 0; slot < source.size(); slot++) source.setStack(slot, before.getStack(slot).copy());
            source.markDirty();
            world.setBlockState(pos, mature, 3);
            return rejected("inventory-write-failed", mature);
        }
        CityFoodAudit.javaCityYield(world, farmer, pos, result);
        return result;
    }
}
