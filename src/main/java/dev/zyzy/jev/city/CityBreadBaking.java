package dev.zyzy.jev.city;

import dev.zyzy.jev.city.durability.FoodInventoryGuard;
import dev.zyzy.jev.city.economy.EmeraldEnterpriseState;
import dev.zyzy.jev.city.economy.EmeraldLaborService;
import dev.zyzy.jev.village.VillageFarmState;
import java.util.List;
import java.util.UUID;
import net.minecraft.block.Blocks;
import net.minecraft.block.BlockState;
import net.minecraft.entity.ai.brain.MemoryModuleType;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.GlobalPos;
import net.minecraft.village.VillagerProfession;
import net.minecraft.world.World;

/** Exactly one separately authorized recipe. No drop, delivery, payment, or vanilla work-task invocation. */
public final class CityBreadBaking {
    private CityBreadBaking() { }

    /** Internal item copies never escape: a permission is tied to the original complete carried inventory. */
    public static final class Candidate {
        private final ServerWorld world;
        private final UUID city, resident;
        private final long epoch;
        private final GlobalPos workstation;
        private final BlockState workstationState;
        private final List<ItemStack> inventory;
        private final int wheatUnits;
        private Candidate(ServerWorld world, UUID city, long epoch, VillagerEntity farmer, GlobalPos workstation) {
            this.world = world; this.city = city; this.epoch = epoch; this.resident = farmer.getUuid();
            this.workstation = GlobalPos.create(workstation.dimension(), workstation.pos().toImmutable());
            this.workstationState = new LoadedBlockView(world).getBlockState(workstation.pos());
            var image = new java.util.ArrayList<ItemStack>(8);
            int count = 0;
            for (int slot = 0; slot < 8; slot++) {
                var stack = farmer.getInventory().getStack(slot).copy(); image.add(stack);
                if (stack.isOf(Items.WHEAT)) count += stack.getCount();
            }
            this.inventory = List.copyOf(image); this.wheatUnits = count;
        }
        public UUID city() { return city; }
        public UUID resident() { return resident; }
        public GlobalPos workstation() { return workstation; }
        public int wheatUnits() { return wheatUnits; }
    }
    public record Result(boolean baked, String diagnostic, int wheatConsumed, int breadProduced) { }
    private static Result refused(String reason) { return new Result(false, reason, 0, 0); }

    private static boolean validInventory(SimpleInventory inventory) {
        if (inventory.size() != 8) return false;
        for (int slot = 0; slot < 8; slot++) {
            var stack = inventory.getStack(slot);
            if (stack == null || stack.getCount() < 0
                    || !stack.isEmpty() && stack.getCount() > inventory.getMaxCount(stack)) return false;
        }
        return true;
    }
    private static GlobalPos site(ServerWorld world, VillagerEntity farmer) {
        if (world == null || farmer == null || !world.getServer().isOnThread()
                || world.getRegistryKey() != World.OVERWORLD || farmer.getWorld() != world
                || !farmer.isAlive() || farmer.isRemoved() || farmer.isBaby() || farmer.isAiDisabled()
                || farmer.isSleeping() || farmer.hasCustomer()
                || farmer.getVillagerData().getProfession() != VillagerProfession.FARMER
                || !((CityBreadBakingAccess)farmer).jev$cityBreadBakingHistory().writable()
                || !FoodInventoryGuard.operationAllowed(farmer.getInventory()) || !validInventory(farmer.getInventory())) return null;
        var registry = CityRegistryState.lookup(world);
        if (registry == null || !registry.writable()) return null;
        var city = registry.residentOwner(farmer.getUuid());
        if (city == null || !city.foodEnabled() || !Boolean.TRUE.equals(city.residents().get(farmer.getUuid()))
                || !city.contains(farmer.getBlockPos()) || EmeraldLaborService.enabled(world, city.id())) return null;
        var food = ((ResidentFoodAccess)farmer).jev$foodState();
        if (!food.writable() || !city.id().equals(food.city())) return null;
        var job = farmer.getBrain().getOptionalRegisteredMemory(MemoryModuleType.JOB_SITE).orElse(null);
        if (job == null || job.dimension() != world.getRegistryKey() || !city.allowsEdit(job.pos())) return null;
        var view = new LoadedBlockView(world);
        if (!view.getBlockState(job.pos()).isOf(Blocks.COMPOSTER) || !view.complete()
                || VillageFarmState.get(world).ownerOf(job.pos()) != null) return null;
        var property = EmeraldEnterpriseState.lookup(world);
        if (property != null && (!property.writable() || property.facilityOwner(job.pos()) != null)) return null;
        return job;
    }
    public static Candidate capture(ServerWorld world, VillagerEntity farmer) {
        var job = site(world, farmer); if (job == null) return null;
        var registry = CityRegistryState.lookup(world);
        var city = registry.residentOwner(farmer.getUuid());
        var candidate = new Candidate(world, city.id(), registry.knowledgeEpoch(city.id()), farmer, job);
        return candidate.wheatUnits >= 3 && recipe(farmer.getInventory(), candidate) != null ? candidate : null;
    }
    public static boolean eligible(ServerWorld world, VillagerEntity farmer) { return capture(world, farmer) != null; }
    public static boolean matches(ServerWorld world, VillagerEntity farmer, Candidate candidate) {
        if (candidate == null || candidate.world != world || farmer == null || !candidate.resident.equals(farmer.getUuid())) return false;
        var job = site(world, farmer);
        if (job == null || !candidate.workstation.equals(job)
                || !candidate.workstationState.equals(new LoadedBlockView(world).getBlockState(job.pos()))) return false;
        var registry = CityRegistryState.lookup(world);
        var city = registry.residentOwner(farmer.getUuid());
        if (!candidate.city.equals(city.id()) || candidate.epoch != registry.knowledgeEpoch(city.id())) return false;
        for (int slot = 0; slot < 8; slot++)
            if (!ItemStack.areEqual(candidate.inventory.get(slot), farmer.getInventory().getStack(slot))) return false;
        return recipe(farmer.getInventory(), candidate) != null;
    }
    private static SimpleInventory recipe(SimpleInventory source, Candidate candidate) {
        var after = new SimpleInventory(8);
        int remaining = 3;
        for (int slot = 0; slot < 8; slot++) {
            var stack = candidate.inventory.get(slot).copy();
            if (stack.isOf(Items.WHEAT) && remaining > 0) {
                int take = Math.min(remaining, stack.getCount()); stack.decrement(take); remaining -= take;
            }
            after.setStack(slot, stack);
        }
        // One normal bread must fit as a whole after the exact authorized input slots are reduced.
        if (remaining != 0 || source.getMaxCount(new ItemStack(Items.BREAD)) < 1
                || !after.addStack(new ItemStack(Items.BREAD)).isEmpty()) return null;
        return after;
    }
    /** Caller owns schedule, danger, task exclusivity, navigation, and the independently accepted AI permission. */
    public static Result execute(ServerWorld world, VillagerEntity farmer, Candidate candidate) {
        if (!matches(world, farmer, candidate)) return refused("baking-candidate-changed-or-ineligible");
        if (!candidate.workstation.pos().isWithinDistance(farmer.getPos(), 1.73)) return refused("workstation-not-reached");
        var source = farmer.getInventory(); var after = recipe(source, candidate);
        if (after == null) return refused("inventory-full-or-wheat-missing");
        var history = ((CityBreadBakingAccess)farmer).jev$cityBreadBakingHistory();
        var receipt = new CityBreadBakingHistory.Receipt(candidate.city, candidate.workstation.pos(), world.getTime(), 3, 1);
        try {
            for (int slot = 0; slot < 8; slot++) source.setStack(slot, after.getStack(slot).copy());
            source.markDirty();
            if (!history.record(receipt)) throw new IllegalStateException("baking-history-unavailable");
        } catch (RuntimeException failed) {
            for (int slot = 0; slot < 8; slot++) source.setStack(slot, candidate.inventory.get(slot).copy());
            source.markDirty(); return refused("inventory-write-failed");
        }
        CityFoodAudit.javaCityBread(world, farmer, candidate.workstation.pos());
        return new Result(true, "baked", 3, 1);
    }
}
