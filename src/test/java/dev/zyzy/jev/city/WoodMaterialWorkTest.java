package dev.zyzy.jev.city;

import java.util.*;
import java.lang.reflect.InvocationTargetException;
import net.minecraft.*;
import net.minecraft.item.*;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.recipe.*;
import net.minecraft.recipe.book.CraftingRecipeCategory;
import net.minecraft.registry.*;
import net.minecraft.util.collection.DefaultedList;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class WoodMaterialWorkTest {
    @Test void renewalKeepsFiniteRightsVersionAndActualPlantPrerequisite()throws Throwable{run("renewalChanges");}
    @Test void renewalOptionalNbtKeepsOldDefaultOffAndRejectsMalformedPlantFacts()throws Throwable{run("renewalSaved");}
    @Test void currentHarvestGeometryKeepsOneLogBoundToFiniteFeetAndAims()throws Throwable{run("harvestGeometry");}
    @Test void actualPartialPickupPreservesGroundRemainderAndUnchangedInputs()throws Throwable{run("pickup");}
    @Test void nativeShapelessBatchKeepsUnusedLogsAndRejectsChangedRecipeOrFullInventory()throws Throwable{run("planks");}
    @Test void knownDropOriginRoundTripsAndUnknownOrOutOfScopeDeclarationsReject()throws Throwable{run("saved");}
    private void run(String method)throws Throwable{var runtime=Class.forName("dev.zyzy.jev.city.economy.EmeraldCodecTestRuntime");var invoke=runtime.getDeclaredMethod("run",String.class,String.class);invoke.setAccessible(true);try{invoke.invoke(null,"dev.zyzy.jev.city.WoodMaterialChecks",method);}catch(InvocationTargetException e){throw e.getCause();}}
}
class WoodMaterialChecks {
    private static RegistryWrapper.WrapperLookup lookup;
    static void initializeRegistries(){SharedConstants.createGameVersion();Bootstrap.initialize();lookup=BuiltinRegistries.createWrapperLookup();}
    void pickup(){
        var inventory=new SimpleInventory(8);for(int i=0;i<7;i++)inventory.setStack(i,new ItemStack(Items.STONE,64));inventory.setStack(7,new ItemStack(Items.OAK_LOG,63));
        var ground=new ItemStack(Items.OAK_LOG,5);var p=WoodMaterialItems.pickup(inventory,ground,5);assertNotNull(p);assertEquals(1,p.moved());assertEquals(4,p.remaining().getCount());assertEquals(64,p.after().getStack(7).getCount());assertEquals(63,inventory.getStack(7).getCount());assertEquals(5,ground.getCount());
        inventory.setStack(7,new ItemStack(Items.OAK_LOG,64));assertNull(WoodMaterialItems.pickup(inventory,ground,5));assertNull(WoodMaterialItems.pickup(inventory,new ItemStack(Items.CARROT),1));
        var special=new ItemStack(Items.OAK_SAPLING);special.set(net.minecraft.component.DataComponentTypes.CUSTOM_NAME,net.minecraft.text.Text.literal("private"));assertNull(WoodMaterialItems.pickup(new SimpleInventory(8),special,1));
    }
    void planks(){
        var recipe=new ShapelessRecipe("",CraftingRecipeCategory.BUILDING,new ItemStack(Items.OAK_PLANKS,4),DefaultedList.copyOf(Ingredient.EMPTY,Ingredient.ofItems(Items.OAK_LOG)));
        var inventory=new SimpleInventory(8);inventory.setStack(0,new ItemStack(Items.OAK_LOG,3));var result=WoodMaterialItems.planks(inventory,2,recipe,lookup,null);
        assertNotNull(result);assertEquals(1,WoodMaterialItems.count(result,Items.OAK_LOG));assertEquals(8,WoodMaterialItems.count(result,Items.OAK_PLANKS));assertEquals(3,inventory.getStack(0).getCount());
        var changed=new ShapelessRecipe("",CraftingRecipeCategory.BUILDING,new ItemStack(Items.OAK_PLANKS,5),DefaultedList.copyOf(Ingredient.EMPTY,Ingredient.ofItems(Items.OAK_LOG)));assertNull(WoodMaterialItems.planks(inventory,1,changed,lookup,null));
        for(int i=1;i<8;i++)inventory.setStack(i,new ItemStack(Items.STONE,64));assertNull(WoodMaterialItems.planks(inventory,1,recipe,lookup,null));
        inventory.setStack(0,new ItemStack(Items.OAK_LOG,2));var whole=WoodMaterialItems.planks(inventory,2,recipe,lookup,null);
        assertNotNull(whole,"The whole selected batch frees its input slot before all outputs are inserted");assertEquals(8,WoodMaterialItems.count(whole,Items.OAK_PLANKS));
    }
    void harvestGeometry(){
        var target=new BlockPos(-401,73,1188);var original=new BlockPos(-401,69,1187);var cleared=new BlockPos(-401,70,1188);
        var resource=new WoodMaterialState.Resource(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),"public-natural:explicit current tree use",
                new BlockPos(-401,71,1188),original,original.west(),Map.of(cleared,net.minecraft.block.Blocks.OAK_LOG.getDefaultState().toString(),target,net.minecraft.block.Blocks.OAK_LOG.getDefaultState().toString()),1);
        var feet=WoodMaterialWork.harvestWorkFeet(resource);assertEquals(original,feet.getFirst());assertEquals(3,feet.size());
        assertEquals(Set.of(original,cleared,target),new HashSet<>(feet),"Only declared log positions supplement the original foot; this list grants no current standing permission");
        var duplicate=new WoodMaterialState.Resource(resource.id(),resource.city(),resource.declarer(),resource.basis(),resource.center(),cleared,resource.plant(),resource.logs(),1);
        assertEquals(2,WoodMaterialWork.harvestWorkFeet(duplicate).size(),"The original point also present among logs has only one entry");
        var aims=WoodMaterialWork.harvestAimPoints(target);assertEquals(7,aims.size());assertEquals(7,new HashSet<>(aims).size());
        assertEquals(net.minecraft.util.math.Vec3d.ofCenter(target),aims.getFirst());
        for(var aim:aims)assertTrue(aim.x>target.getX()&&aim.x<target.getX()+1&&aim.y>target.getY()&&aim.y<target.getY()+1&&aim.z>target.getZ()&&aim.z<target.getZ()+1);
        var eye=net.minecraft.util.math.Vec3d.ofBottomCenter(original).add(0,1.62,0);
        assertFalse(WoodMaterialWork.harvestReach(eye,aims.getFirst()));assertTrue(WoodMaterialWork.harvestReach(eye,aims.get(1)),"A near lower face can be in range; this does not prove a native ray hit or a path");
        assertTrue(WoodMaterialWork.harvestReach(eye,eye.add(3,0,0)));assertFalse(WoodMaterialWork.harvestReach(eye,eye.add(3.0001,0,0)));
        assertTrue(WoodMaterialWork.harvestTargetHit(new net.minecraft.util.hit.BlockHitResult(aims.get(1),net.minecraft.util.math.Direction.DOWN,target,false),target));
        assertFalse(WoodMaterialWork.harvestTargetHit(net.minecraft.util.hit.BlockHitResult.createMissed(aims.get(1),net.minecraft.util.math.Direction.DOWN,target),target),"MISS carrying the same block position is not proof of a hit");
        assertFalse(WoodMaterialWork.harvestTargetHit(new net.minecraft.util.hit.BlockHitResult(aims.get(1),net.minecraft.util.math.Direction.DOWN,target.down(),false),target),"Another declared log or leaf in front is still not this authorized target");
        var facts=WoodMaterialWork.harvestAccessFacts(target,original,aims.get(1));assertEquals(List.of(-401,69,1187),facts.get("workFoot"));
        assertEquals(List.of(-401,73,1188),facts.get("target"));assertEquals(List.of(aims.get(1).x,aims.get(1).y,aims.get(1).z),facts.get("aimPoint"));
    }
    void renewalChanges(){
        var base=new BlockPos(0,70,0);var log=base.north();String oak=net.minecraft.block.Blocks.OAK_LOG.getDefaultState().toString();
        var old=new WoodMaterialState.Resource(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),"public-natural:first tree only",base,base.east(),base,Map.of(log,oak),1);
        var actor=UUID.randomUUID();assertSame(old,old.retired(log));assertSame(old,old.planted(actor,100));assertSame(old,old.observed(Set.of(log),Map.of(base,oak),101));
        var enabled=old.enableRenewal("public-natural:limited planted column use");assertEquals(2,enabled.version());assertSame(enabled,enabled.enableRenewal(enabled.renewal().basis()));
        assertNull(enabled.renewal().lastPlantActor());assertSame(enabled,enabled.observed(Set.of(),Map.of(base,oak),101));
        var planted=enabled.planted(actor,100);assertEquals(3,planted.version());assertSame(planted,planted.observed(Set.of(),Map.of(base,oak),99));
        assertThrows(IllegalArgumentException.class,()->planted.planted(actor,99));
        var empty=planted.retired(log);assertTrue(empty.logs().isEmpty());assertEquals(old.id(),empty.id());assertEquals(4,empty.version());
        assertTrue(WoodMaterialWork.harvestWorkFeet(empty).contains(base),"Only the actual planted base supplements retired log feet");
        var column=new LinkedHashMap<BlockPos,String>();column.put(base,oak);column.put(base.up(),oak);
        var seen=empty.observed(Set.of(),column,101);assertEquals(2,seen.logs().size());assertEquals(5,seen.version());assertSame(seen,seen.observed(Set.of(),column,102));
        assertFalse(empty.equals(seen),"Existing exact resource binding sees a changed version, never a new target through an old alias");
        String rotated=net.minecraft.block.Blocks.OAK_LOG.getDefaultState().with(net.minecraft.block.PillarBlock.AXIS,net.minecraft.util.math.Direction.Axis.X).toString();
        assertNotEquals(oak,rotated);
        assertSame(seen,seen.observed(Set.of(),Map.of(base,rotated),103),"A still-registered y log observed as x remains mismatched, without refreshing its authority or version");
        var withNew=seen.observed(Set.of(),Map.of(base,rotated,base.up(2),oak),103);
        assertEquals(oak,withNew.logs().get(base));assertEquals(oak,withNew.logs().get(base.up(2)));assertEquals(seen.version()+1,withNew.version());
        assertThrows(IllegalArgumentException.class,()->seen.observed(Set.of(),Map.of(base.east(),oak),102));
        assertThrows(IllegalArgumentException.class,()->seen.observed(Set.of(),Map.of(base.up(8),oak),102));
        var full=new LinkedHashMap<BlockPos,String>();for(int i=0;i<8;i++)full.put(base.add(i%4-2,0,i/4-3),oak);
        var crowded=new WoodMaterialState.Resource(old.id(),old.city(),old.declarer(),old.basis(),base,old.work(),base,full,10,planted.renewal());
        assertSame(crowded,crowded.observed(Set.of(),column,101),"New column facts never evict unobserved existing logs to make capacity");
        var removed=full.keySet().iterator().next();var partial=crowded.observed(Set.of(removed),column,101);
        assertEquals(8,partial.logs().size());assertFalse(partial.logs().containsKey(removed));assertTrue(partial.logs().containsKey(base));assertFalse(partial.logs().containsKey(base.up()));
    }
    void renewalSaved(){
        var root=new net.minecraft.nbt.NbtCompound();root.putInt("schema",1);root.put("results",new net.minecraft.nbt.NbtList());
        var rows=new net.minecraft.nbt.NbtList();var r=new net.minecraft.nbt.NbtCompound();var actor=UUID.randomUUID();var city=UUID.randomUUID();var id=UUID.randomUUID();var base=new BlockPos(0,70,0);
        r.putUuid("id",id);r.putUuid("city",city);r.putUuid("declarer",actor);r.putString("basis","public-natural:original finite tree");r.putLong("center",base.asLong());r.putLong("work",base.east().asLong());r.putLong("plant",base.asLong());r.putLong("version",1);
        var logs=new net.minecraft.nbt.NbtList();var log=new net.minecraft.nbt.NbtCompound();log.putLong("pos",base.north().asLong());log.putString("state",net.minecraft.block.Blocks.OAK_LOG.getDefaultState().toString());logs.add(log);r.put("logs",logs);rows.add(r);root.put("resources",rows);
        var legacy=WoodMaterialState.read(root,lookup);assertTrue(legacy.writable());assertNull(legacy.resource(id).renewal());assertFalse(legacy.writeNbt(new net.minecraft.nbt.NbtCompound(),lookup).getList("resources",10).getCompound(0).contains("renewal"));
        var enabled=root.copy();var renewal=new net.minecraft.nbt.NbtCompound();renewal.putString("basis","owner-consent:limited planted column reuse");renewal.putUuid("actor",actor);renewal.putLong("tick",100);var resource=enabled.getList("resources",10).getCompound(0);resource.put("renewal",renewal);resource.put("logs",new net.minecraft.nbt.NbtList());resource.putLong("version",4);
        var loaded=WoodMaterialState.read(enabled,lookup);assertTrue(loaded.writable());assertTrue(loaded.resource(id).logs().isEmpty());assertEquals(actor,loaded.resource(id).renewal().lastPlantActor());
        var reload=WoodMaterialState.read(loaded.writeNbt(new net.minecraft.nbt.NbtCompound(),lookup),lookup);assertEquals(loaded.resource(id),reload.resource(id));
        var malformed=enabled.copy();malformed.getList("resources",10).getCompound(0).getCompound("renewal").putString("tick","not-an-actual-plant-clock");assertFalse(WoodMaterialState.read(malformed,lookup).writable());
        var unpaired=enabled.copy();unpaired.getList("resources",10).getCompound(0).getCompound("renewal").remove("actor");assertFalse(WoodMaterialState.read(unpaired,lookup).writable());
        var emptyLegacy=enabled.copy();emptyLegacy.getList("resources",10).getCompound(0).remove("renewal");assertFalse(WoodMaterialState.read(emptyLegacy,lookup).writable());
        var replanted=reload.resource(id).enableRenewal("owner-consent:changed explicit grant");assertNull(replanted.renewal().lastPlantActor());assertEquals(5,replanted.version());
    }
    void saved(){
        var city=UUID.randomUUID();var resource=UUID.randomUUID();var actor=UUID.randomUUID();var log=new BlockPos(0,70,0);
        var origin=new WoodMaterialDrops.Origin(city,resource,actor,log,"minecraft:oak_log");assertEquals(origin,WoodMaterialDrops.Origin.read(origin.nbt()));
        var r=new WoodMaterialState.Resource(resource,city,actor,"public-natural:explicit tree use",log,log.east(),log.south(),Map.of(log,net.minecraft.block.Blocks.OAK_LOG.getDefaultState().toString()),1);assertEquals(1,r.logs().size());
        assertThrows(IllegalArgumentException.class,()->new WoodMaterialState.Resource(resource,city,actor,r.basis(),log,log.east(5),log.south(),r.logs(),1));
        assertThrows(IllegalArgumentException.class,()->new WoodMaterialState.Resource(resource,city,actor,"unknown",log,log.east(),log.south(),r.logs(),1));
        var n=new net.minecraft.nbt.NbtCompound();n.putInt("schema",99);assertFalse(WoodMaterialState.read(n,lookup).writable());
    }
}
