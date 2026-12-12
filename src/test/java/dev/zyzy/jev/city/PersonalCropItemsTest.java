package dev.zyzy.jev.city;
import java.lang.reflect.InvocationTargetException;
import java.util.List;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class PersonalCropItemsTest {
 @Test void failedHarvestDoesNotDrawLootAgainWithoutNewFacts()throws Throwable{var r=Class.forName("dev.zyzy.jev.city.economy.EmeraldCodecTestRuntime").getDeclaredMethod("run",String.class,String.class);r.setAccessible(true);try{r.invoke(null,"dev.zyzy.jev.city.PersonalCropItemsChecks","retry");}catch(InvocationTargetException e){throw e.getCause();}}
 @Test void harvestKeepsAllRealLootWithoutTakingAnAutomaticSeed()throws Throwable{var r=Class.forName("dev.zyzy.jev.city.economy.EmeraldCodecTestRuntime").getDeclaredMethod("run",String.class,String.class);r.setAccessible(true);try{r.invoke(null,"dev.zyzy.jev.city.PersonalCropItemsChecks","loot");}catch(InvocationTargetException e){throw e.getCause();}}
}
class PersonalCropItemsChecks {
 static void initializeRegistries(){SharedConstants.createGameVersion();Bootstrap.initialize();}
 void retry(){
 var pos=net.minecraft.util.math.BlockPos.ORIGIN;var site=new WoodToolState.UseSite(java.util.UUID.randomUUID(),java.util.UUID.randomUUID(),java.util.UUID.randomUUID(),java.util.UUID.randomUUID(),"prepare",pos.east(),pos.south(),pos.down(),pos,1,true,null,"private produce");
 var block=((net.minecraft.block.CropBlock)net.minecraft.block.Blocks.POTATOES).withAge(7);var soil=net.minecraft.block.Blocks.FARMLAND.getDefaultState();var bag=new SimpleInventory(8);for(int i=0;i<8;i++)bag.setStack(i,new ItemStack(Items.STONE,64));
 var draws=new java.util.concurrent.atomic.AtomicInteger();java.util.function.Supplier<List<ItemStack>> loot=()->{draws.incrementAndGet();return List.of(new ItemStack(Items.POTATO,5),new ItemStack(Items.POISONOUS_POTATO));};
 var review=new PersonalCropItems.HarvestReview();assertNull(review.prepare(site,block,soil,bag,1,loot).image());assertNull(review.prepare(site,block,soil,bag,1,loot),"The same failed capacity facts cannot redraw random loot");assertEquals(1,draws.get());
 bag.setStack(0,ItemStack.EMPTY);bag.setStack(1,ItemStack.EMPTY);assertNotNull(review.prepare(site,block,soil,bag,1,loot).image());assertEquals(2,draws.get(),"Real inventory change permits a fresh independent attempt");
 assertTrue(review.available(site,block,soil,bag,2),"Actual permission change permits reconsideration");assertTrue(review.available(site,net.minecraft.block.Blocks.AIR.getDefaultState(),soil,bag,1),"A related block change is real new evidence");
 }
 void loot(){var bag=new SimpleInventory(8);bag.setStack(0,new ItemStack(Items.POTATO));var before=WoodToolItems.snapshot(bag);
 var image=PersonalCropItems.harvestImage(bag,List.of(new ItemStack(Items.POTATO,5),new ItemStack(Items.POISONOUS_POTATO)));
 assertNotNull(image);assertEquals(6,image.count(Items.POTATO));assertEquals(1,image.count(Items.POISONOUS_POTATO));assertTrue(WoodToolItems.same(bag,before));
 for(int i=0;i<8;i++)bag.setStack(i,new ItemStack(Items.STONE,64));var full=WoodToolItems.snapshot(bag);assertNull(PersonalCropItems.harvestImage(bag,List.of(new ItemStack(Items.CARROT,3))));assertTrue(WoodToolItems.same(bag,full));
 }
}
