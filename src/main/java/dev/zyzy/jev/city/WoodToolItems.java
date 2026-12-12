package dev.zyzy.jev.city;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import dev.zyzy.jev.city.durability.FoodInventoryGuard;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.*;
import net.minecraft.recipe.ShapedRecipe;
import net.minecraft.recipe.input.CraftingRecipeInput;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameRules;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;

/** Ordinary physical methods. The caller must separately bind current site rights, purpose and one model choice. */
public final class WoodToolItems {
    private WoodToolItems() { }
    enum Kind {
        STICKS("stick",1,2,Items.STICK,4),
        CRAFTING_TABLE("crafting_table",2,2,Items.CRAFTING_TABLE,1),
        WOODEN_HOE("wooden_hoe",2,3,Items.WOODEN_HOE,1),
        OAK_SLABS("oak_slab",3,1,Items.OAK_SLAB,6),
        BARREL("barrel",3,3,Items.BARREL,1);
        final Identifier recipe;
        final int width,height,count;
        final Item output;
        Kind(String id,int width,int height,Item output,int count){
            recipe=Identifier.ofVanilla(id);this.width=width;this.height=height;this.output=output;this.count=count;
        }
    }
    record Plan(String reason,List<ItemStack> before,List<ItemStack> after,ItemStack output) {
        boolean ready(){return reason==null;}
    }
    static List<ItemStack> snapshot(Inventory inventory){
        if(inventory==null)return null;
        var image=new ArrayList<ItemStack>(inventory.size());
        for(int slot=0;slot<inventory.size();slot++){
            var stack=inventory.getStack(slot);
            if(stack==null||!stack.isEmpty()&&(stack.getCount()<1||stack.getCount()>inventory.getMaxCount(stack)))return null;
            image.add(stack.copy());
        }
        return List.copyOf(image);
    }
    static boolean same(Inventory inventory,List<ItemStack> image){
        if(inventory==null||image==null||inventory.size()!=image.size())return false;
        for(int slot=0;slot<image.size();slot++)if(!ItemStack.areEqual(inventory.getStack(slot),image.get(slot)))return false;
        return true;
    }
    private static List<ItemStack> copy(List<ItemStack> image){return new ArrayList<>(image.stream().map(ItemStack::copy).toList());}
    private static ItemStack takeOne(List<ItemStack> image,Item item){
        for(int slot=0;slot<image.size();slot++){
            var stack=image.get(slot);if(!stack.isOf(item))continue;
            var taken=stack.copyWithCount(1);stack.decrement(1);if(stack.isEmpty())image.set(slot,ItemStack.EMPTY);return taken;
        }
        return ItemStack.EMPTY;
    }
    private static boolean insert(Inventory inventory,List<ItemStack> image,ItemStack addition){
        var remaining=addition.copy();
        for(int pass=0;pass<2&&!remaining.isEmpty();pass++)for(int slot=0;slot<image.size()&&!remaining.isEmpty();slot++){
            var existing=image.get(slot);
            if(pass==0?(existing.isEmpty()||!ItemStack.areItemsAndComponentsEqual(existing,remaining)):!existing.isEmpty())continue;
            if(!inventory.isValid(slot,remaining))continue;
            int moved=Math.min(remaining.getCount(),Math.max(0,inventory.getMaxCount(remaining)-existing.getCount()));
            if(moved<1)continue;
            if(existing.isEmpty())image.set(slot,remaining.copyWithCount(moved));else existing.increment(moved);
            remaining.decrement(moved);
        }
        return remaining.isEmpty();
    }
    /** One actual shaped recipe, with no payment, site authorization or automatic next recipe. */
    static Plan plan(Inventory inventory,Kind kind,ShapedRecipe recipe,World world,RegistryWrapper.WrapperLookup registries){
        var before=snapshot(inventory);
        if(before==null)return new Plan("inventory-stack-invalid",null,null,null);
        if(kind==null||recipe==null)return new Plan("loaded-shaped-recipe-required",before,null,null);
        if(recipe.getWidth()!=kind.width||recipe.getHeight()!=kind.height)return new Plan("loaded-recipe-shape-not-supported",before,null,null);
        for(var stack:before)if((stack.isOf(Items.OAK_PLANKS)||stack.isOf(Items.STICK)||kind==Kind.BARREL&&stack.isOf(Items.OAK_SLAB))
                &&!ItemStack.areItemsAndComponentsEqual(stack,new ItemStack(stack.getItem())))
            return new Plan("custom-material-not-supported",before,null,null);
        var after=copy(before);var grid=new ArrayList<ItemStack>();
        for(int slot=0;slot<kind.width*kind.height;slot++){
            Item item=kind==Kind.BARREL?(slot==4?null:slot==1||slot==7?Items.OAK_SLAB:Items.OAK_PLANKS)
                    :kind!=Kind.WOODEN_HOE||slot<2?Items.OAK_PLANKS:(slot==3||slot==5?Items.STICK:null);
            var stack=item==null?ItemStack.EMPTY:takeOne(after,item);
            if(item!=null&&stack.isEmpty())return new Plan("insufficient-materials",before,null,null);
            grid.add(stack);
        }
        var input=CraftingRecipeInput.create(kind.width,kind.height,grid);
        if(!recipe.matches(input,world))return new Plan("loaded-recipe-does-not-match",before,null,null);
        var output=recipe.craft(input,registries);
        if(!ItemStack.areEqual(output,new ItemStack(kind.output,kind.count)))return new Plan("loaded-recipe-output-not-supported",before,null,null);
        var remainders=recipe.getRemainder(input);
        if(remainders.size()!=input.getSize()||remainders.stream().anyMatch(stack->!stack.isEmpty()))
            return new Plan("loaded-recipe-remainder-not-supported",before,null,null);
        if(!insert(inventory,after,output))return new Plan("output-capacity-insufficient",before,null,null);
        return new Plan(null,before,List.copyOf(after),output.copy());
    }
    static boolean apply(Inventory inventory,Plan plan){
        if(plan==null||!plan.ready()||!same(inventory,plan.before())||!FoodInventoryGuard.operationAllowed(inventory))return false;
        try{
            for(int slot=0;slot<inventory.size();slot++)inventory.setStack(slot,plan.after().get(slot).copy());
            inventory.markDirty();
            if(!same(inventory,plan.after()))throw new IllegalStateException("wood-tool-inventory-write-did-not-apply");
            return true;
        }catch(RuntimeException failure){
            for(int slot=0;slot<inventory.size();slot++)try{inventory.setStack(slot,plan.before().get(slot).copy());}catch(RuntimeException restore){failure.addSuppressed(restore);}
            try{inventory.markDirty();}catch(RuntimeException restore){failure.addSuppressed(restore);}throw failure;
        }
    }
    /** This checks support for this executor, never whether the resident needs to buy a tool. */
    public static boolean ordinaryHoe(ItemStack stack){
        if(stack==null||!stack.isOf(Items.WOODEN_HOE)||stack.getCount()!=1||!stack.isDamageable()
                ||stack.getDamage()<0||stack.getDamage()>=stack.getMaxDamage())return false;
        var ordinary=new ItemStack(Items.WOODEN_HOE);ordinary.setDamage(stack.getDamage());
        return ItemStack.areItemsAndComponentsEqual(stack,ordinary);
    }
    public static boolean supportedHoeDamage(int damage){return damage>=0&&damage<new ItemStack(Items.WOODEN_HOE).getMaxDamage();}
    static boolean eligibleSurface(BlockState surface,BlockState above){
        return above.isAir()&&(surface.isOf(Blocks.GRASS_BLOCK)||surface.isOf(Blocks.DIRT));
    }
    record TillResult(boolean tilled,String reason,Integer damageBefore,Integer damageAfter,boolean broken){ }
    private static TillResult rejected(String reason){return new TillResult(false,reason,null,null,false);}
    /** One close native action. authorized rechecks the caller's original purpose/site/version and selected permission. */
    static TillResult till(ServerWorld world,VillagerEntity actor,int slot,BlockPos target,BlockState expected,
            List<ItemStack> approvedImage,BooleanSupplier authorized){
        if(!world.getServer().isOnThread()||world!=world.getServer().getOverworld())return rejected("overworld-server-thread-required");
        if(authorized==null||!authorized.getAsBoolean()||!world.getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING))return rejected("authorization-unavailable");
        if(actor==null||actor.getWorld()!=world||world.getEntity(actor.getUuid())!=actor||!actor.isAlive()||actor.isRemoved()
                ||actor.isBaby()||actor.isAiDisabled()||actor.isSleeping()||actor.hasCustomer())return rejected("resident-unavailable");
        var inventory=actor.getInventory();
        if(slot<0||slot>=inventory.size()||!same(inventory,approvedImage)||!FoodInventoryGuard.operationAllowed(inventory))return rejected("inventory-image-unavailable");
        var original=inventory.getStack(slot).copy();if(!ordinaryHoe(original))return rejected("ordinary-wooden-hoe-required");
        if(target==null||!world.getWorldBorder().contains(target))return rejected("target-outside-world-border");
        var view=new LoadedBlockView(world);var before=view.getBlockState(target);var above=view.getBlockState(target.up());
        if(!view.complete())return rejected("target-unloaded");
        if(!before.equals(expected)||!eligibleSurface(before,above))return rejected("target-image-or-surface-changed");
        var point=Vec3d.ofCenter(target);if(actor.getPos().squaredDistanceTo(point)>9)return rejected("target-out-of-reach");
        var hit=view.raycast(new RaycastContext(actor.getEyePos(),point,RaycastContext.ShapeType.COLLIDER,RaycastContext.FluidHandling.NONE,actor));
        if(!view.complete())return rejected("reach-unloaded");
        if(hit.getType()!=HitResult.Type.BLOCK||!hit.getBlockPos().equals(target)||hit.getSide()!=Direction.UP)return rejected("target-top-not-reachable");
        if(!authorized.getAsBoolean()||!same(inventory,approvedImage)||!FoodInventoryGuard.operationAllowed(inventory)
                ||!world.getBlockState(target).equals(before)||!world.getBlockState(target.up()).isAir())return rejected("authorization-or-image-changed");
        var working=original.copy();int damageBefore=original.getDamage();
        try{
            var action=((HoeItem)Items.WOODEN_HOE).useOnBlock(new NpcContext(world,working,hit));
            if(!action.isAccepted()||!world.getBlockState(target).isOf(Blocks.FARMLAND)){
                restoreBlock(world,target,before);return rejected("vanilla-till-did-not-change-to-farmland");
            }
            // Null-player HoeItem changes the block but does not damage the stack. Apply the real damage once.
            working.damage(1,world,null,item->{ });
            inventory.setStack(slot,working.isEmpty()?ItemStack.EMPTY:working);inventory.markDirty();
            if(!ItemStack.areEqual(inventory.getStack(slot),working))throw new IllegalStateException("wood-tool-damage-write-did-not-apply");
            return new TillResult(true,"tilled",damageBefore,working.isEmpty()?null:working.getDamage(),working.isEmpty());
        }catch(RuntimeException failure){
            try{inventory.setStack(slot,original);inventory.markDirty();}catch(RuntimeException restore){failure.addSuppressed(restore);}
            try{restoreBlock(world,target,before);}catch(RuntimeException restore){failure.addSuppressed(restore);}throw failure;
        }
    }
    private static void restoreBlock(ServerWorld world,BlockPos target,BlockState before){
        if(!world.getBlockState(target).equals(before)&&!world.setBlockState(target,before,11)&&!world.getBlockState(target).equals(before))
            throw new IllegalStateException("wood-tool-block-restore-failed");
    }
    record PlaceResult(boolean placed,String reason,int tablesConsumed,Integer tablesRemaining){ }
    private static PlaceResult placementRejected(String reason){return new PlaceResult(false,reason,0,null);}
    /** The caller binds exact placement/use rights, original site/purpose/foot and one separate PLACE_TABLE choice. */
    static PlaceResult placeTable(ServerWorld world,VillagerEntity actor,int slot,BlockPos table,
            BlockState expectedAir,BlockState expectedSupport,List<ItemStack> approvedImage,BooleanSupplier authorized){
        if(!world.getServer().isOnThread()||world!=world.getServer().getOverworld())return placementRejected("overworld-server-thread-required");
        if(authorized==null||!authorized.getAsBoolean()||!world.getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING))return placementRejected("authorization-unavailable");
        if(actor==null||actor.getWorld()!=world||world.getEntity(actor.getUuid())!=actor||!actor.isAlive()||actor.isRemoved()
                ||actor.isBaby()||actor.isAiDisabled()||actor.isSleeping()||actor.hasCustomer())return placementRejected("resident-unavailable");
        var inventory=actor.getInventory();
        if(slot<0||slot>=inventory.size()||!same(inventory,approvedImage)||!FoodInventoryGuard.operationAllowed(inventory))return placementRejected("inventory-image-unavailable");
        var original=inventory.getStack(slot).copy();
        if(!WoodMaterialItems.plain(original,Items.CRAFTING_TABLE)||original.getCount()<1)return placementRejected("ordinary-crafting-table-required");
        if(table==null||!world.isInBuildLimit(table)||!world.isInBuildLimit(table.down())||!world.getWorldBorder().contains(table))return placementRejected("table-outside-world-bounds");
        var supportPos=table.down();var view=new LoadedBlockView(world);
        var before=view.getBlockState(table);var support=view.getBlockState(supportPos);
        if(!view.complete())return placementRejected("table-or-support-unloaded");
        if(!before.equals(expectedAir)||!before.isAir()||!before.getFluidState().isEmpty()
                ||!support.equals(expectedSupport)||!support.getFluidState().isEmpty()
                ||!support.isSideSolidFullSquare(view,supportPos,Direction.UP)||!view.complete())return placementRejected("table-or-support-image-unavailable");
        if(actor.getPos().squaredDistanceTo(Vec3d.ofCenter(table))>9)return placementRejected("table-out-of-reach");
        var aim=Vec3d.ofCenter(supportPos).add(0,.5-1e-4,0);
        var hit=view.raycast(new RaycastContext(actor.getEyePos(),aim,RaycastContext.ShapeType.COLLIDER,RaycastContext.FluidHandling.NONE,actor));
        if(!view.complete())return placementRejected("reach-unloaded");
        if(hit.getType()!=HitResult.Type.BLOCK||!hit.getBlockPos().equals(supportPos)||hit.getSide()!=Direction.UP)return placementRejected("table-support-top-not-reachable");
        if(!authorized.getAsBoolean()||!same(inventory,approvedImage)||!FoodInventoryGuard.operationAllowed(inventory)
                ||!world.getBlockState(table).equals(before)||!world.getBlockState(supportPos).equals(support))return placementRejected("authorization-or-image-changed");
        var working=original.copy();
        try{
            var context=new AutomaticItemPlacementContext(world,table,actor.getHorizontalFacing(),working,Direction.UP);
            var action=((BlockItem)Items.CRAFTING_TABLE).place(context);
            if(!action.isAccepted()||!world.getBlockState(table).equals(Blocks.CRAFTING_TABLE.getDefaultState())||working.getCount()!=original.getCount()-1){
                restoreBlock(world,table,before);return placementRejected("native-table-placement-did-not-complete");
            }
            // Native BlockItem already consumed the one actual stack copy; never decrement it a second time.
            inventory.setStack(slot,working.isEmpty()?ItemStack.EMPTY:working);inventory.markDirty();
            if(!ItemStack.areEqual(inventory.getStack(slot),working))throw new IllegalStateException("wood-table-inventory-write-did-not-apply");
            return new PlaceResult(true,"placed",1,working.getCount());
        }catch(RuntimeException failure){
            try{inventory.setStack(slot,original);inventory.markDirty();}catch(RuntimeException restore){failure.addSuppressed(restore);}
            try{restoreBlock(world,table,before);}catch(RuntimeException restore){failure.addSuppressed(restore);}throw failure;
        }
    }
    record BarrelPlaceResult(boolean placed,String reason,int consumed,int remaining){}
    static BarrelPlaceResult placeBarrel(ServerWorld world,VillagerEntity actor,int slot,BlockPos target,BlockState expectedAir,BlockState expectedSupport,
            List<ItemStack> approvedImage,BooleanSupplier authorized,Runnable commitOwnership){
        if(!world.getServer().isOnThread()||!world.getServer().getTickManager().shouldTick()||!world.getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING)
                ||actor.getWorld()!=world||world.getEntity(actor.getUuid())!=actor||!actor.isAlive()||actor.isRemoved()||actor.isBaby()||actor.isAiDisabled()
                ||actor.isSleeping()||actor.hasCustomer())return new BarrelPlaceResult(false,"resident-unavailable",0,0);
        var inventory=actor.getInventory();
        if(slot<0||slot>=inventory.size()||!same(inventory,approvedImage)||!FoodInventoryGuard.operationAllowed(inventory))return new BarrelPlaceResult(false,"inventory-image-unavailable",0,0);
        var original=inventory.getStack(slot).copy();
        if(!WoodMaterialItems.plain(original,Items.BARREL)||original.getCount()<1)return new BarrelPlaceResult(false,"ordinary-barrel-required",0,0);
        if(!world.isInBuildLimit(target)||!world.isInBuildLimit(target.down())||!world.getWorldBorder().contains(target))return new BarrelPlaceResult(false,"barrel-outside-world",0,0);
        var view=new LoadedBlockView(world);var before=view.getBlockState(target);var support=view.getBlockState(target.down());
        if(!view.complete()||!before.equals(expectedAir)||!before.isAir()||!before.getFluidState().isEmpty()||!support.equals(expectedSupport)
                ||!support.getFluidState().isEmpty()||!support.isSideSolidFullSquare(view,target.down(),Direction.UP))return new BarrelPlaceResult(false,"barrel-site-changed",0,0);
        if(actor.getPos().squaredDistanceTo(Vec3d.ofCenter(target))>9)return new BarrelPlaceResult(false,"barrel-out-of-reach",0,0);
        var aim=Vec3d.ofCenter(target.down()).add(0,.5-1e-4,0);var hit=view.raycast(new RaycastContext(actor.getEyePos(),aim,RaycastContext.ShapeType.COLLIDER,RaycastContext.FluidHandling.NONE,actor));
        if(!view.complete()||hit.getType()!=HitResult.Type.BLOCK||!hit.getBlockPos().equals(target.down())||hit.getSide()!=Direction.UP||!authorized.getAsBoolean()
                ||!same(inventory,approvedImage)||!FoodInventoryGuard.operationAllowed(inventory)||!world.getBlockState(target).equals(before)||!world.getBlockState(target.down()).equals(support))
            return new BarrelPlaceResult(false,"barrel-authorization-or-reach-changed",0,0);
        var working=original.copy();
        try{
            var context=new AutomaticItemPlacementContext(world,target,actor.getHorizontalFacing(),working,Direction.UP);
            var expected=Blocks.BARREL.getPlacementState(context);var result=((BlockItem)Items.BARREL).place(context);
            if(!result.isAccepted()||expected==null||!world.getBlockState(target).equals(expected)
                    ||!(world.getBlockEntity(target) instanceof net.minecraft.block.entity.BarrelBlockEntity barrel)||barrel.getLootTable()!=null||!barrel.isEmpty()
                    ||working.getCount()!=original.getCount()-1){
                restoreBlock(world,target,before);return new BarrelPlaceResult(false,"native-barrel-placement-incomplete",0,original.getCount());
            }
            inventory.setStack(slot,working.isEmpty()?ItemStack.EMPTY:working);inventory.markDirty();
            if(!ItemStack.areEqual(inventory.getStack(slot),working))throw new IllegalStateException("barrel-inventory-write-not-applied");
            commitOwnership.run();return new BarrelPlaceResult(true,"placed-one-owned-farm-barrel-up",1,working.getCount());
        }catch(RuntimeException failure){
            try{inventory.setStack(slot,original);inventory.markDirty();}catch(RuntimeException restore){failure.addSuppressed(restore);}
            try{restoreBlock(world,target,before);}catch(RuntimeException restore){failure.addSuppressed(restore);}throw failure;
        }
    }
    private static final class NpcContext extends ItemUsageContext {
        NpcContext(ServerWorld world,ItemStack stack,BlockHitResult hit){super(world,null,Hand.MAIN_HAND,stack,hit);}
    }
}
