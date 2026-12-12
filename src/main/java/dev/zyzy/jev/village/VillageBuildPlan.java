package dev.zyzy.jev.village;

import net.minecraft.block.Blocks;
import net.minecraft.block.entity.BarrelBlockEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;

/** A fixed three-block wall; one place per validated step, paid for by a registered barrel. */
public final class VillageBuildPlan {
    public static final String BLUEPRINT = "cobblestone_wall_3";
    private VillageBuildPlan() { }

    public static boolean areaRegistrable(ServerWorld world, BlockPos anchor) {
        for (int i = 0; i < 3; i++) {
            BlockPos pos = anchor.east(i);
            if (!world.isChunkLoaded(pos)) return false;
            var state = world.getBlockState(pos);
            if (!state.isAir() && !state.isOf(Blocks.COBBLESTONE)) return false;
        }
        return true;
    }

    public static int remaining(ServerWorld world, BlockPos anchor, BlockPos store) {
        if (anchor == null || store == null || !world.isChunkLoaded(store)
                || !(world.getBlockEntity(store) instanceof BarrelBlockEntity barrel)
                || barrel.getLootTable() != null) return -1;
        int remaining = 0;
        for (int i = 0; i < 3; i++) {
            BlockPos pos = anchor.east(i);
            if (!world.isChunkLoaded(pos)) return -1;
            var state = world.getBlockState(pos);
            if (state.isOf(Blocks.COBBLESTONE)) continue;
            if (!state.isAir() || !world.getOtherEntities(null, new Box(pos),
                    entity -> entity.isAlive()).isEmpty()) return -1;
            remaining++;
        }
        return available(barrel) >= remaining ? remaining : -1;
    }

    private static int available(BarrelBlockEntity barrel) {
        int count = 0;
        for (int i = 0; i < barrel.size(); i++)
            if (barrel.getStack(i).isOf(Items.COBBLESTONE)) count += barrel.getStack(i).getCount();
        return count;
    }

    public static String diagnostic(ServerWorld world, BlockPos anchor, BlockPos store) {
        if (!world.isChunkLoaded(store)) return "store-unloaded";
        if (!(world.getBlockEntity(store) instanceof BarrelBlockEntity barrel)) return "no-barrel";
        if (barrel.getLootTable() != null) return "loot-table";
        int remaining = 0;
        for (int i = 0; i < 3; i++) {
            BlockPos pos = anchor.east(i);
            if (!world.isChunkLoaded(pos)) return "area-unloaded";
            var state = world.getBlockState(pos);
            if (state.isOf(Blocks.COBBLESTONE)) continue;
            if (!state.isAir()) return "obstructed-" + i;
            if (!world.getOtherEntities(null, new Box(pos), entity -> entity.isAlive()).isEmpty())
                return "entity-" + i;
            remaining++;
        }
        return "remaining-" + remaining + "-stock-" + available(barrel);
    }

    /** Returns 1 if placed, 0 if complete, -1 if invalid. Caller rechecks chief and worker first. */
    public static int placeNext(ServerWorld world, BlockPos anchor, BlockPos store) {
        int remaining = remaining(world, anchor, store);
        if (remaining < 0) return -1;
        if (remaining == 0) return 0;
        BarrelBlockEntity barrel = (BarrelBlockEntity) world.getBlockEntity(store);
        if (!dev.zyzy.jev.city.durability.FoodInventoryGuard.operationAllowed(barrel)) return -1;
        for (int i = 0; i < 3; i++) {
            BlockPos pos = anchor.east(i);
            if (!world.getBlockState(pos).isAir()) continue;
            int slot = firstMaterialSlot(barrel);
            if (slot < 0 || !world.setBlockState(pos, Blocks.COBBLESTONE.getDefaultState(), 3)) return -1;
            ItemStack material = barrel.getStack(slot);
            material.decrement(1);
            if (material.isEmpty()) barrel.setStack(slot, ItemStack.EMPTY);
            barrel.markDirty();
            return 1;
        }
        return 0;
    }

    private static int firstMaterialSlot(BarrelBlockEntity barrel) {
        for (int i = 0; i < barrel.size(); i++)
            if (barrel.getStack(i).isOf(Items.COBBLESTONE)) return i;
        return -1;
    }
}
