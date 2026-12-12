package dev.zyzy.jev.city;

import java.util.*;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.*;
import net.minecraft.block.*;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.registry.Registries;
import net.minecraft.util.math.*;
import net.minecraft.world.GameRules;
import java.util.function.BooleanSupplier;
import dev.zyzy.jev.city.durability.FoodInventoryGuard;

/** A complete private inventory image of actual harvest loot; never removes a planting item. */
public final class PersonalCropItems {
    private PersonalCropItems(){}
    public record Result(boolean completed,String reason,Map<String,Integer> items){public Result{items=Map.copyOf(items);}}
    record HarvestLoot(List<ItemStack> drops,SimpleInventory image){}
    /** The resident's single current harvest attempt; no leases, reservations or world-wide observer. */
    static final class HarvestReview {
        private WoodToolState.UseSite attemptedSite;private BlockState attemptedCrop,attemptedSupport;private long attemptedEpoch;private List<ItemStack> attemptedInventory;
        boolean available(WoodToolState.UseSite site,BlockState state,BlockState support,SimpleInventory bag,long epoch){
            if(attemptedSite!=null&&attemptedSite.equals(site)&&attemptedCrop.equals(state)&&attemptedSupport.getBlock()==support.getBlock()&&attemptedEpoch==epoch&&WoodToolItems.same(bag,attemptedInventory))return false;
            completed();return true;
        }
        HarvestLoot prepare(WoodToolState.UseSite site,BlockState state,BlockState support,SimpleInventory bag,long epoch,java.util.function.Supplier<List<ItemStack>> loot){
            if(!available(site,state,support,bag,epoch))return null;
            attemptedSite=site;attemptedCrop=state;attemptedSupport=support;attemptedEpoch=epoch;attemptedInventory=WoodToolItems.snapshot(bag);
            var drops=loot.get();return new HarvestLoot(List.copyOf(drops),harvestImage(bag,drops));
        }
        void completed(){attemptedSite=null;attemptedCrop=null;attemptedSupport=null;attemptedInventory=null;}
    }
    private static Result rejected(String reason){return new Result(false,reason,Map.of());}
    static CropBlock crop(CityRegistryState.CropType crop){return crop==CityRegistryState.CropType.CARROT?(CropBlock)Blocks.CARROTS:crop==CityRegistryState.CropType.POTATO?(CropBlock)Blocks.POTATOES:null;}
    static int seedSlot(SimpleInventory bag,CityRegistryState.CropType crop,int cargo){
        if(!WoodToolState.cropSupported(crop)||WoodToolWork.seeds(bag,cargo).getOrDefault(crop,-1)<1)return -1;
        for(int i=0;i<bag.size();i++)if(WoodMaterialItems.plain(bag.getStack(i),WoodToolWork.seed(crop)))return i;return -1;
    }
    static boolean ready(ServerWorld w,VillagerEntity actor,CityRegistryState.City city,WoodToolState.UseSite site,WoodToolState.Purpose purpose,boolean harvest){
        if(purpose==null||purpose.goal()!=WoodToolState.Goal.PERSONAL_CROP_ONE||!WoodToolState.cropLandCurrent(w,city,site)||!site.actor().equals(actor.getUuid())||!purpose.actor().equals(actor.getUuid())||!purpose.site().equals(site.id())||purpose.siteVersion()!=site.version()||purpose.tick()>w.getTime()||!WoodToolState.cropSupported(purpose.crop()))return false;
        if(!w.getServer().isOnThread()||!w.getTickManager().shouldTick()||!actor.isAlive()||actor.isRemoved()||actor.isBaby()||actor.isAiDisabled()||actor.isSleeping()||actor.hasCustomer()||!FoodInventoryGuard.operationAllowed(actor.getInventory())||!w.getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING))return false;
        var pos=site.tile().up();var view=new LoadedBlockView(w);var state=view.getBlockState(pos);var soil=view.getBlockState(site.tile());var block=crop(purpose.crop());
        if(!view.complete()||!soil.isOf(Blocks.FARMLAND)||!CityFoodScope.visible(w,actor,pos))return false;
        if(!harvest)return state.isAir()&&block.withAge(0).canPlaceAt(w,pos)&&seedSlot(actor.getInventory(),purpose.crop(),dev.zyzy.jev.city.economy.EmeraldLaborState.publicCargo(w,city.id(),actor.getUuid()))>=0;
        var tools=WoodToolState.lookup(w);var planted=tools==null?null:tools.planting(site.id());
        if(planted!=null&&planted.intact()&&!state.isOf(crop(planted.crop())))tools.cropLost(site.id());
        return w.getGameRules().getBoolean(GameRules.DO_TILE_DROPS)&&planted!=null&&planted.intact()&&planted.tick()<=w.getTime()&&planted.actor().equals(actor.getUuid())&&planted.crop()==purpose.crop()&&state.isOf(block)&&block.isMature(state);
    }
    static Result execute(ServerWorld w,VillagerEntity actor,WoodToolState.UseSite site,WoodToolState.Purpose purpose,boolean harvest,List<ItemStack> approved,BlockState expected,HarvestReview review,long epoch,BooleanSupplier authorized){
        if(!authorized.getAsBoolean()||!WoodToolItems.same(actor.getInventory(),approved)||!FoodInventoryGuard.operationAllowed(actor.getInventory())||!w.getBlockState(site.tile().up()).equals(expected))return rejected("changed-permission-or-inventory");
        var pos=site.tile().up();var bag=actor.getInventory();var before=WoodToolItems.snapshot(bag);
        try{
            Map<String,Integer> moved;
            if(harvest){
                var drawn=review.prepare(site,expected,w.getBlockState(site.tile()),bag,epoch,()->Block.getDroppedStacks(expected,w,pos,null,actor,ItemStack.EMPTY));if(drawn==null)return rejected("same-facts-harvest-already-attempted");var drops=drawn.drops();var image=drawn.image();if(image==null)return rejected("all-loot-capacity-unavailable");
                var counts=new LinkedHashMap<String,Integer>();for(var drop:drops)if(!drop.isEmpty())counts.merge(Registries.ITEM.getId(drop.getItem()).toString(),drop.getCount(),Math::addExact);moved=Map.copyOf(counts);
                if(!authorized.getAsBoolean()||!WoodToolItems.same(bag,before)||!w.getBlockState(pos).equals(expected))return rejected("changed-before-removal");
                if(!w.breakBlock(pos,false,actor)||!w.getBlockState(pos).isAir())throw new IllegalStateException("native-crop-removal-failed");
                for(int i=0;i<8;i++)bag.setStack(i,image.getStack(i).copy());bag.markDirty();
                WoodToolState.get(w).harvested(site.id());review.completed();
            }else{
                var city=CityRegistryState.lookup(w).residentOwner(actor.getUuid());int slot=seedSlot(bag,purpose.crop(),dev.zyzy.jev.city.economy.EmeraldLaborState.publicCargo(w,city.id(),actor.getUuid()));if(slot<0)return rejected("private-seed-unavailable");
                var original=bag.getStack(slot);var working=original.copy();var result=((BlockItem)WoodToolWork.seed(purpose.crop())).place(new AutomaticItemPlacementContext(w,pos,actor.getHorizontalFacing(),working,Direction.UP));
                if(!result.isAccepted()||!w.getBlockState(pos).equals(crop(purpose.crop()).withAge(0))||working.getCount()!=original.getCount()-1)throw new IllegalStateException("native-crop-placement-failed");
                bag.setStack(slot,working.isEmpty()?ItemStack.EMPTY:working);bag.markDirty();moved=Map.of(Registries.ITEM.getId(WoodToolWork.seed(purpose.crop())).toString(),1);WoodToolState.get(w).planted(site,purpose.crop(),w.getTime());
            }
            return new Result(true,harvest?"harvested-private-no-replant":"planted-private-one",moved);
        }catch(RuntimeException failure){
            for(int i=0;i<before.size();i++)bag.setStack(i,before.get(i).copy());bag.markDirty();
            if(!w.getBlockState(pos).equals(expected)&&!w.setBlockState(pos,expected,3)&&!w.getBlockState(pos).equals(expected))throw new IllegalStateException("personal-crop-restore-unknown",failure);
            return rejected("operation-restored:"+failure.getClass().getSimpleName());
        }
    }

    public static SimpleInventory harvestImage(SimpleInventory source,List<ItemStack> drops){
        if(source==null||source.size()!=8||drops==null)return null;
        var after=new SimpleInventory(8);
        for(int i=0;i<8;i++){var stack=source.getStack(i);if(stack.getCount()<0||stack.getCount()>source.getMaxCount(stack))return null;after.setStack(i,stack.copy());}
        for(var drop:drops){if(drop==null||drop.getCount()<0||drop.getCount()>drop.getMaxCount())return null;int left=drop.getCount();int max=after.getMaxCount(drop);if(max<1)return null;while(left>0){int n=Math.min(left,max);if(!after.addStack(drop.copyWithCount(n)).isEmpty())return null;left-=n;}}
        return after;
    }
}
