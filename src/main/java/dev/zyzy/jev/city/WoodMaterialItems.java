package dev.zyzy.jev.city;

import java.util.*;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.*;
import net.minecraft.recipe.*;
import net.minecraft.recipe.input.CraftingRecipeInput;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.registry.RegistryWrapper;

/** Ordinary eight-slot before/after checks, no virtual cargo and no food accounting. */
public final class WoodMaterialItems {
    private WoodMaterialItems(){}
    public static boolean plain(ItemStack s,Item item){return s.isOf(item)&&ItemStack.areItemsAndComponentsEqual(s,new ItemStack(item));}
    public static SimpleInventory copy(SimpleInventory source){var out=new SimpleInventory(source.size());for(int i=0;i<source.size();i++)out.setStack(i,source.getStack(i).copy());return out;}
    public static boolean equal(SimpleInventory a,SimpleInventory b){if(a.size()!=b.size())return false;for(int i=0;i<a.size();i++)if(!ItemStack.areEqual(a.getStack(i),b.getStack(i)))return false;return true;}
    public static void write(SimpleInventory target,SimpleInventory after){if(target.size()!=8||after.size()!=8)throw new IllegalArgumentException("wood-inventory-size");for(int i=0;i<8;i++)target.setStack(i,after.getStack(i).copy());target.markDirty();}
    public static int count(SimpleInventory source,Item item){int n=0;for(int i=0;i<source.size();i++){var s=source.getStack(i);if(s.isOf(item)){if(!plain(s,item))return -1;n+=s.getCount();}}return n;}
    public static SimpleInventory consume(SimpleInventory source,Item item,int count){var out=copy(source);for(int i=0;i<out.size()&&count>0;i++){var s=out.getStack(i);if(plain(s,item)){int take=Math.min(count,s.getCount());s.decrement(take);count-=take;}}return count==0?out:null;}
    public record Pickup(SimpleInventory after,int moved,ItemStack remaining){}
    public static Pickup pickup(SimpleInventory source,ItemStack ground,int limit){
        if(source.size()!=8||limit<1||limit>8||(!plain(ground,Items.OAK_LOG)&&!plain(ground,Items.OAK_SAPLING)))return null;
        var after=copy(source);int attempted=Math.min(limit,ground.getCount());var rest=after.addStack(ground.copyWithCount(attempted));int moved=attempted-rest.getCount();
        return moved<1?null:new Pickup(after,moved,ground.copyWithCount(ground.getCount()-moved));
    }
    /** A single accepted portable recipe image, never a queue or a reusable manufacturing permission. */
    public static final class PortablePlan {
        private final SimpleInventory before,after;private final ShapelessRecipe recipe;private boolean consumed;
        private PortablePlan(SimpleInventory before,SimpleInventory after,ShapelessRecipe recipe){this.before=copy(before);this.after=copy(after);this.recipe=recipe;}
        boolean sameOffer(PortablePlan next){return next!=null&&recipe==next.recipe&&equal(before,next.before)&&equal(after,next.after);}
        public Map<String,Object> facts(){var inventory=new ArrayList<Map<String,Object>>();for(int i=0;i<before.size();i++){var item=before.getStack(i);inventory.add(Map.of("slot",i,"item",net.minecraft.registry.Registries.ITEM.getId(item.getItem()).toString(),"count",item.getCount(),"components",item.getComponents().toString()));}return Map.of("source","own-inventory","input",Map.of("minecraft:oak_log",1),"output",Map.of("minecraft:oak_planks",4),"maximum",1,"ownInventory",List.copyOf(inventory));}
    }
    public static PortablePlan portable(ServerWorld world,SimpleInventory source){var entry=world.getRecipeManager().get(Identifier.ofVanilla("oak_planks")).orElse(null);return entry!=null&&entry.value() instanceof ShapelessRecipe recipe?portable(source,recipe,world.getRegistryManager(),world):null;}
    static PortablePlan portable(SimpleInventory source,ShapelessRecipe recipe,RegistryWrapper.WrapperLookup lookup,net.minecraft.world.World world){if(!dev.zyzy.jev.city.durability.FoodInventoryGuard.operationAllowed(source))return null;var after=planks(source,1,recipe,lookup,world);return after==null?null:new PortablePlan(source,after,recipe);}
    public static boolean portableCurrent(ServerWorld world,SimpleInventory bag,PortablePlan plan){if(plan==null||plan.consumed||!equal(bag,plan.before))return false;var entry=world.getRecipeManager().get(Identifier.ofVanilla("oak_planks")).orElse(null);if(entry==null||entry.value()!=plan.recipe)return false;var after=planks(bag,1,plan.recipe,world.getRegistryManager(),world);return after!=null&&equal(after,plan.after);}
    public static boolean applyPortable(SimpleInventory bag,PortablePlan plan){
        if(plan==null||plan.consumed)return false;plan.consumed=true;if(!dev.zyzy.jev.city.durability.FoodInventoryGuard.operationAllowed(bag)||!equal(bag,plan.before))return false;
        try{write(bag,plan.after);return true;}catch(RuntimeException failed){write(bag,plan.before);throw failed;}
    }
    public static SimpleInventory planks(ServerWorld world,SimpleInventory source,int batches){
        var entry=world.getRecipeManager().get(Identifier.ofVanilla("oak_planks")).orElse(null);
        return entry!=null&&entry.value() instanceof ShapelessRecipe recipe?planks(source,batches,recipe,world.getRegistryManager(),world):null;
    }
    static SimpleInventory planks(SimpleInventory source,int batches,ShapelessRecipe recipe,RegistryWrapper.WrapperLookup lookup,net.minecraft.world.World world){
        if(source.size()!=8||batches<1||batches>8||count(source,Items.OAK_LOG)<batches||recipe.getIngredients().size()!=1)return null;
        var after=consume(source,Items.OAK_LOG,batches);if(after==null)return null;
        for(int i=0;i<batches;i++){
            var input=CraftingRecipeInput.create(1,1,List.of(new ItemStack(Items.OAK_LOG)));
            if(!recipe.matches(input,world))return null;var output=recipe.craft(input,lookup);var remainders=recipe.getRemainder(input);
            if(!plain(output,Items.OAK_PLANKS)||output.getCount()!=4||remainders.size()!=1||!remainders.getFirst().isEmpty())return null;
            if(!after.addStack(output).isEmpty())return null;
        }
        return after;
    }
}
