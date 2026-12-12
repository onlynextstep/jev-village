package dev.zyzy.jev.village;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.CropBlock;
import net.minecraft.block.entity.BarrelBlockEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.village.VillagerProfession;
import net.minecraft.world.GameRules;
import dev.zyzy.jev.city.LoadedBlockView;

import java.util.List;

/** Registered vanilla crops: real drops, one planting item consumed, no output on a failed precheck. */
public final class VillageFarmHarvest {
    private VillageFarmHarvest() { }

    private record Crop(Block block, Item produce, Item planting, String name) { }

    private static Crop crop(BlockState state) {
        if (state.isOf(Blocks.WHEAT)) return new Crop(Blocks.WHEAT, Items.WHEAT, Items.WHEAT_SEEDS, "wheat");
        if (state.isOf(Blocks.CARROTS)) return new Crop(Blocks.CARROTS, Items.CARROT, Items.CARROT, "carrots");
        if (state.isOf(Blocks.POTATOES)) return new Crop(Blocks.POTATOES, Items.POTATO, Items.POTATO, "potatoes");
        if (state.isOf(Blocks.BEETROOTS)) return new Crop(Blocks.BEETROOTS, Items.BEETROOT, Items.BEETROOT_SEEDS, "beetroots");
        return null;
    }

    public static boolean supported(BlockState state) { return crop(state) != null; }

    public static String cropName(BlockState state) {
        Crop crop = crop(state);
        return crop == null ? "unknown" : crop.name();
    }

    /** Separate city production: no private seed or store-capacity requirement and no automatic delivery. */
    public static boolean eligibleCityYield(ServerWorld world, VillagerEntity farmer, BlockPos cropPos) {
        return dev.zyzy.jev.city.CityCropHarvest.eligible(world, farmer, cropPos);
    }

    public static dev.zyzy.jev.city.CityCropHarvest.Result harvestCityYield(
            ServerWorld world, VillagerEntity farmer, BlockPos cropPos, BlockState expectedMature) {
        return dev.zyzy.jev.city.CityCropHarvest.harvest(world, farmer, cropPos, expectedMature);
    }

    public static boolean eligible(ServerWorld world, VillagerEntity farmer, BlockPos cropPos, BlockPos storePos) {
        if (farmer.getVillagerData().getProfession() != VillagerProfession.FARMER
                || !world.getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING)
                || !world.isChunkLoaded(cropPos) || !world.isChunkLoaded(storePos)
                || !world.getBlockState(cropPos.down()).isOf(Blocks.FARMLAND)) return false;
        BlockState crop = world.getBlockState(cropPos);
        Crop kind = crop(crop);
        if (kind == null || !((CropBlock) crop.getBlock()).isMature(crop)
                || !(world.getBlockEntity(storePos) instanceof BarrelBlockEntity barrel)
                || barrel.getLootTable() != null
                || !dev.zyzy.jev.city.durability.FoodInventoryGuard.operationAllowed(farmer.getInventory(), barrel)
                || !VillageStoreTransfer.hasRoom(barrel, new ItemStack(kind.produce(), 1))) return false;
        int seedSlot = seedSlot(farmer.getInventory(), kind.planting());
        return seedSlot >= 0 && emptySlots(farmer.getInventory()) >= 1;
    }

    private static int seedSlot(SimpleInventory inventory, Item planting) {
        for (int i = 0; i < inventory.size(); i++)
            if (inventory.getStack(i).isOf(planting)) return i;
        return -1;
    }

    /** City observation must not create chunks or refresh UNKNOWN tickets. Legacy C keeps eligible(). */
    public static boolean eligibleCity(ServerWorld world, VillagerEntity farmer, BlockPos cropPos, BlockPos storePos) {
        return farmer.getVillagerData().getProfession()==VillagerProfession.FARMER
                &&eligibleCityPhysical(world,farmer,cropPos,storePos);
    }

    private static boolean eligibleCityPhysical(ServerWorld world,VillagerEntity farmer,BlockPos cropPos,BlockPos storePos) {
        if(!world.getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING))return false;
        var view = new LoadedBlockView(world);
        if (!view.getBlockState(cropPos.down()).isOf(Blocks.FARMLAND)) return false;
        BlockState state = view.getBlockState(cropPos);
        Crop kind = crop(state);
        if (kind == null || !((CropBlock) state.getBlock()).isMature(state)
                || !(view.getBlockEntity(storePos) instanceof BarrelBlockEntity barrel)
                || !view.complete() || barrel.getLootTable() != null
                || !dev.zyzy.jev.city.durability.FoodInventoryGuard.operationAllowed(farmer.getInventory(), barrel)
                || !VillageStoreTransfer.hasRoom(barrel, new ItemStack(kind.produce(), 1))) return false;
        return seedSlot(farmer.getInventory(), kind.planting()) >= 0 && emptySlots(farmer.getInventory()) >= 1;
    }

    /** Seed-free eligibility only for the explicitly approved enterprise yield-seed operation. */
    public static boolean eligibleYieldSeed(ServerWorld world,VillagerEntity farmer,BlockPos cropPos,BlockPos storePos) {
        return farmer.getVillagerData().getProfession()==VillagerProfession.FARMER
                &&eligibleYieldPhysical(world,farmer,cropPos,storePos);
    }
    private static boolean eligibleYieldPhysical(ServerWorld world,VillagerEntity farmer,BlockPos cropPos,BlockPos storePos) {
        if(!world.getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING))return false;
        var view=new LoadedBlockView(world);var mature=view.getBlockState(cropPos);
        var soil=view.getBlockState(cropPos.down());var store=view.getBlockEntity(storePos);
        return view.complete()&&mature.isOf(Blocks.CARROTS)&&((CropBlock)mature.getBlock()).isMature(mature)
                &&soil.isOf(Blocks.FARMLAND)&&store instanceof BarrelBlockEntity barrel&&barrel.getLootTable()==null
                &&dev.zyzy.jev.city.durability.FoodInventoryGuard.operationAllowed(farmer.getInventory(),barrel)
                &&dev.zyzy.jev.city.economy.EmeraldLaborCargo.defaultCarrots(farmer.getInventory())>=0;
    }
    public record YieldSeedPlan(int gross,SimpleInventory after) { public int net(){return gross-1;} }
    /** Uses actual drops exactly once; private inventory is copied, never used as the planting source. */
    public static YieldSeedPlan planYieldSeed(net.minecraft.inventory.Inventory source,net.minecraft.inventory.Inventory store,List<ItemStack> drops) {
        if(dev.zyzy.jev.city.economy.EmeraldLaborCargo.defaultCarrots(source)<0)return null;
        long gross=0;var ordinary=new ItemStack(Items.CARROT);
        for(var drop:drops) {
            if(drop.isEmpty())continue;
            if(!ItemStack.areItemsAndComponentsEqual(drop,ordinary)||drop.getCount()<1||drop.getCount()>64)return null;
            gross+=drop.getCount();if(gross>64)return null;
        }
        if(gross<1)return null;
        int net=(int)gross-1;
        // Validate full company capacity, rather than only the first free slot.
        int remaining=net;
        for(int slot=0;slot<store.size()&&remaining>0;slot++) {
            var current=store.getStack(slot);
            if(!store.isValid(slot,ordinary))continue;
            if(current.isEmpty())remaining-=Math.min(remaining,store.getMaxCount(ordinary));
            else if(ItemStack.areItemsAndComponentsEqual(current,ordinary))remaining-=Math.min(remaining,Math.max(0,store.getMaxCount(current)-current.getCount()));
        }
        if(remaining>0)return null;
        var simulated=new SimpleInventory(source.size());
        for(int slot=0;slot<source.size();slot++)simulated.setStack(slot,source.getStack(slot).copy());
        if(net>0&&!simulated.addStack(new ItemStack(Items.CARROT,net)).isEmpty())return null;
        return new YieldSeedPlan((int)gross,simulated);
    }
    /** A real mature carrot's drops fund its own one-item replant; return gross, not net delivered cargo. */
    public static int harvestYieldSeed(ServerWorld world,VillagerEntity farmer,BlockPos cropPos,BlockPos storePos) {
        if(!eligibleYieldSeed(world,farmer,cropPos,storePos))return 0;
        return harvestYieldPhysical(world,farmer,cropPos,storePos);
    }
    private static int harvestYieldPhysical(ServerWorld world,VillagerEntity farmer,BlockPos cropPos,BlockPos storePos) {
        var mature=new LoadedBlockView(world).getBlockState(cropPos);
        var store=(BarrelBlockEntity)new LoadedBlockView(world).getBlockEntity(storePos);
        var drops=Block.getDroppedStacks(mature,world,cropPos,null,farmer,ItemStack.EMPTY);
        var plan=planYieldSeed(farmer.getInventory(),store,drops);if(plan==null)return 0;
        if(!world.setBlockState(cropPos,Blocks.CARROTS.getDefaultState(),3))return 0;
        for(int slot=0;slot<farmer.getInventory().size();slot++)farmer.getInventory().setStack(slot,plan.after().getStack(slot).copy());
        farmer.getInventory().markDirty();
        dev.zyzy.jev.city.CityFoodAudit.javaHarvest(world,farmer,cropPos,plan.gross());
        return plan.gross();
    }

    private static int emptySlots(SimpleInventory inventory) {
        int count = 0;
        for (int i = 0; i < inventory.size(); i++)
            if (inventory.getStack(i).isEmpty()) count++;
        return count;
    }

    /** Returns harvested produce items; zero means no crop/inventory change. Server thread only. */
    public static int harvest(ServerWorld world, VillagerEntity farmer, BlockPos cropPos, BlockPos storePos) {
        return harvest(world, farmer, cropPos, storePos, false);
    }

    public static int harvestCity(ServerWorld world, VillagerEntity farmer, BlockPos cropPos, BlockPos storePos) {
        return harvest(world, farmer, cropPos, storePos, true);
    }

    /** The economic contract supports vanilla carrots and preserves customized personal food. */
    public static boolean eligibleLabor(ServerWorld world, VillagerEntity farmer, BlockPos cropPos, BlockPos storePos) {
        return new LoadedBlockView(world).getBlockState(cropPos).isOf(Blocks.CARROTS)
                && eligibleCity(world, farmer, cropPos, storePos)
                && dev.zyzy.jev.city.economy.EmeraldLaborCargo.seedSlot(farmer.getInventory()) >= 0;
    }

    public static int harvestLabor(ServerWorld world, VillagerEntity farmer, BlockPos cropPos, BlockPos storePos) {
        return harvest(world, farmer, cropPos, storePos, true, true);
    }

    /** Only an actual accepted public contract can use the profession-independent physical implementation. */
    public static boolean eligiblePublicLabor(ServerWorld world,VillagerEntity worker,java.util.UUID contractId) {
        var c=dev.zyzy.jev.city.economy.PublicManualLabor.acceptedHarvest(world,worker,contractId);
        return c!=null&&eligiblePublicLaborPhysical(world,worker,c);
    }
    private static boolean eligiblePublicLaborPhysical(ServerWorld world,VillagerEntity worker,
            dev.zyzy.jev.city.economy.EmeraldLaborState.Contract c) {
        return c.seedSource()==LaborSnapshot.SeedSource.HARVEST_YIELD
                ?eligibleYieldPhysical(world,worker,c.crop(),c.store())
                :new LoadedBlockView(world).getBlockState(c.crop()).isOf(Blocks.CARROTS)
                    &&eligibleCityPhysical(world,worker,c.crop(),c.store())
                    &&dev.zyzy.jev.city.economy.EmeraldLaborCargo.seedSlot(worker.getInventory())>=0;
    }
    /** The controller retains its original route/deadline and records the actual gross through harvestFinished. */
    public static int harvestPublicLabor(ServerWorld world,VillagerEntity worker,java.util.UUID contractId) {
        var c=dev.zyzy.jev.city.economy.PublicManualLabor.acceptedHarvest(world,worker,contractId);
        if(c==null||!eligiblePublicLaborPhysical(world,worker,c))return 0;
        return c.seedSource()==LaborSnapshot.SeedSource.HARVEST_YIELD
                ?harvestYieldPhysical(world,worker,c.crop(),c.store())
                :harvestPhysical(world,worker,c.crop(),c.store(),true,true);
    }

    private static int harvest(ServerWorld world, VillagerEntity farmer, BlockPos cropPos, BlockPos storePos, boolean city) {
        return harvest(world, farmer, cropPos, storePos, city, false);
    }

    private static int harvest(ServerWorld world, VillagerEntity farmer, BlockPos cropPos, BlockPos storePos, boolean city, boolean labor) {
        if (!(labor ? eligibleLabor(world, farmer, cropPos, storePos)
                : city ? eligibleCity(world, farmer, cropPos, storePos) : eligible(world, farmer, cropPos, storePos))) return 0;
        return harvestPhysical(world,farmer,cropPos,storePos,city,labor);
    }
    private static int harvestPhysical(ServerWorld world,VillagerEntity farmer,BlockPos cropPos,BlockPos storePos,boolean city,boolean labor) {
        BlockState mature = city ? new LoadedBlockView(world).getBlockState(cropPos) : world.getBlockState(cropPos);
        Crop kind = crop(mature);
        if (kind == null) return 0;
        List<ItemStack> drops = Block.getDroppedStacks(mature, world, cropPos, null, farmer, ItemStack.EMPTY);
        if (drops.stream().noneMatch(stack -> stack.isOf(kind.produce()))) return 0;
        SimpleInventory source = farmer.getInventory();
        SimpleInventory simulated = new SimpleInventory(source.size());
        for (int i = 0; i < source.size(); i++) simulated.setStack(i, source.getStack(i).copy());
        int seedSlot = labor ? dev.zyzy.jev.city.economy.EmeraldLaborCargo.seedSlot(simulated)
                : seedSlot(simulated, kind.planting());
        if (seedSlot < 0) return 0;
        simulated.getStack(seedSlot).decrement(1);
        if (simulated.getStack(seedSlot).isEmpty()) simulated.setStack(seedSlot, ItemStack.EMPTY);
        for (ItemStack drop : drops)
            if (!simulated.addStack(drop.copy()).isEmpty()) return 0;
        if (!world.setBlockState(cropPos, kind.block().getDefaultState(), 3)) return 0;
        for (int i = 0; i < source.size(); i++) source.setStack(i, simulated.getStack(i).copy());
        source.markDirty();
        int produced = drops.stream().filter(stack -> stack.isOf(kind.produce())).mapToInt(ItemStack::getCount).sum();
        if (city && kind.produce() == Items.CARROT)
            dev.zyzy.jev.city.CityFoodAudit.javaHarvest(world, farmer, cropPos, produced);
        return produced;
    }
}
