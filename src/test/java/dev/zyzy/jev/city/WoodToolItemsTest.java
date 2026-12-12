package dev.zyzy.jev.city;

import java.lang.reflect.InvocationTargetException;
import java.util.Map;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.recipe.Ingredient;
import net.minecraft.recipe.RawShapedRecipe;
import net.minecraft.recipe.ShapedRecipe;
import net.minecraft.recipe.book.CraftingRecipeCategory;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class WoodToolItemsTest {
    @Test void separateOakSlabAndBarrelBatchesConsumeOnlyTheirRealInputs() throws Throwable { run("barrelBatches"); }
    @Test void fourRealBoardsMakeOnePortableTableWithoutExistingTableOrCash() throws Throwable { run("fourRealBoardsMakeOnePortableTableWithoutExistingTableOrCash"); }
    @Test void twoActualRecipesConsumeFourBoardsAndKeepTwoSticksWithoutCash() throws Throwable { run("twoActualRecipesConsumeFourBoardsAndKeepTwoSticksWithoutCash"); }
    @Test void missingCapacityOrChangedRecipeNeverConsumesMaterials() throws Throwable { run("missingCapacityOrChangedRecipeNeverConsumesMaterials"); }
    private void run(String method) throws Throwable {
        var runtime=Class.forName("dev.zyzy.jev.city.economy.EmeraldCodecTestRuntime");
        var invoke=runtime.getDeclaredMethod("run",String.class,String.class);invoke.setAccessible(true);
        try{invoke.invoke(null,"dev.zyzy.jev.city.WoodToolItemsChecks",method);}catch(InvocationTargetException e){throw e.getCause();}
    }
}
class WoodToolItemsChecks {
    static void initializeRegistries(){SharedConstants.createGameVersion();Bootstrap.initialize();}
    private ShapedRecipe sticks(int output){return new ShapedRecipe("",CraftingRecipeCategory.MISC,
            RawShapedRecipe.create(Map.of('#',Ingredient.ofItems(Items.OAK_PLANKS)),"#","#"),new ItemStack(Items.STICK,output));}
    private ShapedRecipe hoe(){return new ShapedRecipe("",CraftingRecipeCategory.EQUIPMENT,
            RawShapedRecipe.create(Map.of('X',Ingredient.ofItems(Items.OAK_PLANKS),'#',Ingredient.ofItems(Items.STICK)),"XX"," #"," #"),new ItemStack(Items.WOODEN_HOE));}
    void barrelBatches(){
        var slabs=new ShapedRecipe("",CraftingRecipeCategory.BUILDING,RawShapedRecipe.create(Map.of('P',Ingredient.ofItems(Items.OAK_PLANKS)),"PPP"),new ItemStack(Items.OAK_SLAB,6));
        var barrel=new ShapedRecipe("",CraftingRecipeCategory.BUILDING,RawShapedRecipe.create(Map.of('P',Ingredient.ofItems(Items.OAK_PLANKS),'S',Ingredient.ofItems(Items.OAK_SLAB)),"PSP","P P","PSP"),new ItemStack(Items.BARREL));
        var bag=new SimpleInventory(8);bag.setStack(0,new ItemStack(Items.OAK_PLANKS,12));bag.setStack(7,new ItemStack(Items.CARROT));
        var first=WoodToolItems.plan(bag,WoodToolItems.Kind.OAK_SLABS,slabs,null,null);assertTrue(first.ready(),first.reason());assertTrue(WoodToolItems.apply(bag,first));
        assertEquals(9,bag.count(Items.OAK_PLANKS));assertEquals(6,bag.count(Items.OAK_SLAB));assertEquals(0,bag.count(Items.BARREL));
        var custom=new ItemStack(Items.OAK_SLAB,6);custom.set(net.minecraft.component.DataComponentTypes.CUSTOM_NAME,net.minecraft.text.Text.literal("custom material"));bag.setStack(1,custom);
        assertEquals("custom-material-not-supported",WoodToolItems.plan(bag,WoodToolItems.Kind.BARREL,barrel,null,null).reason());bag.setStack(1,new ItemStack(Items.OAK_SLAB,6));
        var second=WoodToolItems.plan(bag,WoodToolItems.Kind.BARREL,barrel,null,null);assertTrue(second.ready(),second.reason());assertTrue(WoodToolItems.apply(bag,second));
        assertEquals(3,bag.count(Items.OAK_PLANKS));assertEquals(4,bag.count(Items.OAK_SLAB));assertEquals(1,bag.count(Items.BARREL));assertEquals(1,bag.count(Items.CARROT));
        assertFalse(WoodToolItems.apply(bag,second));assertEquals(0,bag.count(Items.EMERALD));
    }
    void fourRealBoardsMakeOnePortableTableWithoutExistingTableOrCash(){
        var recipe=new ShapedRecipe("",CraftingRecipeCategory.BUILDING,
                RawShapedRecipe.create(Map.of('#',Ingredient.ofItems(Items.OAK_PLANKS)),"##","##"),new ItemStack(Items.CRAFTING_TABLE));
        var inventory=new SimpleInventory(8);inventory.setStack(0,new ItemStack(Items.OAK_PLANKS,4));
        inventory.setStack(7,new ItemStack(Items.CARROT,2));var before=WoodToolItems.snapshot(inventory);
        var plan=WoodToolItems.plan(inventory,WoodToolItems.Kind.CRAFTING_TABLE,recipe,null,null);
        assertTrue(plan.ready(),plan.reason());assertTrue(WoodToolItems.same(inventory,before));
        assertTrue(WoodToolItems.apply(inventory,plan));assertEquals(0,inventory.count(Items.OAK_PLANKS));
        assertEquals(1,inventory.count(Items.CRAFTING_TABLE));assertEquals(2,inventory.count(Items.CARROT));
        assertEquals(0,inventory.count(Items.EMERALD));assertFalse(WoodToolItems.apply(inventory,plan));
    }
    void twoActualRecipesConsumeFourBoardsAndKeepTwoSticksWithoutCash(){
        var inventory=new SimpleInventory(8);inventory.setStack(0,new ItemStack(Items.OAK_PLANKS,4));
        var first=WoodToolItems.plan(inventory,WoodToolItems.Kind.STICKS,sticks(4),null,null);
        assertTrue(first.ready(),first.reason());assertEquals(4,inventory.count(Items.OAK_PLANKS));
        assertTrue(WoodToolItems.apply(inventory,first));assertEquals(2,inventory.count(Items.OAK_PLANKS));assertEquals(4,inventory.count(Items.STICK));
        var second=WoodToolItems.plan(inventory,WoodToolItems.Kind.WOODEN_HOE,hoe(),null,null);
        assertTrue(second.ready(),second.reason());assertTrue(WoodToolItems.apply(inventory,second));
        assertEquals(0,inventory.count(Items.OAK_PLANKS));assertEquals(2,inventory.count(Items.STICK));
        assertEquals(1,inventory.count(Items.WOODEN_HOE));assertEquals(0,inventory.count(Items.EMERALD));
        assertFalse(WoodToolItems.apply(inventory,second),"A consumed input image cannot apply again; this is not a durable receipt.");
    }
    void missingCapacityOrChangedRecipeNeverConsumesMaterials(){
        var inventory=new SimpleInventory(8);inventory.setStack(0,new ItemStack(Items.OAK_PLANKS,4));
        var before=WoodToolItems.snapshot(inventory);
        assertFalse(WoodToolItems.plan(inventory,WoodToolItems.Kind.STICKS,sticks(5),null,null).ready());
        assertTrue(WoodToolItems.same(inventory,before));
        for(int slot=0;slot<8;slot++)inventory.setStack(slot,new ItemStack(Items.OAK_PLANKS,64));
        before=WoodToolItems.snapshot(inventory);var full=WoodToolItems.plan(inventory,WoodToolItems.Kind.STICKS,sticks(4),null,null);
        assertEquals("output-capacity-insufficient",full.reason());assertFalse(WoodToolItems.apply(inventory,full));assertTrue(WoodToolItems.same(inventory,before));
        inventory.clear();inventory.setStack(0,new ItemStack(Items.OAK_PLANKS));before=WoodToolItems.snapshot(inventory);
        assertEquals("insufficient-materials",WoodToolItems.plan(inventory,WoodToolItems.Kind.STICKS,sticks(4),null,null).reason());
        assertTrue(WoodToolItems.same(inventory,before));
    }
}
