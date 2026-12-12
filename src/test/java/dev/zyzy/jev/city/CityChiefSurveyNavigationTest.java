package dev.zyzy.jev.city;

import com.mojang.serialization.Dynamic;
import dev.zyzy.jev.village.ChiefSnapshot;
import java.lang.reflect.*;
import java.util.*;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.brain.Brain;
import net.minecraft.entity.ai.brain.MemoryModuleType;
import net.minecraft.entity.ai.brain.WalkTarget;
import net.minecraft.entity.ai.pathing.*;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.nbt.*;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CityChiefSurveyNavigationTest {
    @Test void nativeWaterSurvivalYieldsBothBrainPhasesAndReleasesOnlyOwnedNavigation() throws Throwable {
        var runtime=Class.forName("dev.zyzy.jev.city.economy.EmeraldCodecTestRuntime");var method=runtime.getDeclaredMethod("run",String.class,String.class);method.setAccessible(true);
        try{method.invoke(null,"dev.zyzy.jev.city.CityChiefSurveyNavigationChecks","nativeWaterSurvival");}catch(InvocationTargetException failure){throw failure.getCause();}
    }

    @Test void ownedNativeRecalculationContinuesOnlyItsActualResultAndKeepsForeignSameEndpoint() throws Throwable {
        var runtime=Class.forName("dev.zyzy.jev.city.economy.EmeraldCodecTestRuntime");var method=runtime.getDeclaredMethod("run",String.class,String.class);method.setAccessible(true);
        try{method.invoke(null,"dev.zyzy.jev.city.CityChiefSurveyNavigationChecks","ownedNativeRecalculation");}catch(InvocationTargetException failure){throw failure.getCause();}
    }
    @Test void commonRegisterSitesKeepBothPagesAndUseRealCollisionRaysWithoutObservation() throws Throwable {
        var runtime=Class.forName("dev.zyzy.jev.city.economy.EmeraldCodecTestRuntime");var method=runtime.getDeclaredMethod("run",String.class,String.class);method.setAccessible(true);
        try{method.invoke(null,"dev.zyzy.jev.city.CityChiefSurveyNavigationChecks","commonRegisterGeometry");}catch(InvocationTargetException failure){throw failure.getCause();}
    }

    @Test void farmEvaluationKeepsOriginalPriorityAndBindingWhenGroundHeightIsNeeded() throws Throwable {
        var runtime=Class.forName("dev.zyzy.jev.city.economy.EmeraldCodecTestRuntime");var method=runtime.getDeclaredMethod("run",String.class,String.class);method.setAccessible(true);
        try{method.invoke(null,"dev.zyzy.jev.city.CityChiefSurveyNavigationChecks","farmGroundPriority");}catch(InvocationTargetException failure){throw failure.getCause();}
    }
    @Test void publicRegisterWindowKeepsOldSitesAndCanLeaveAnEmptyPageWithoutRepeatedPreviewAdvancing() throws Throwable {
        var runtime=Class.forName("dev.zyzy.jev.city.economy.EmeraldCodecTestRuntime");var method=runtime.getDeclaredMethod("run",String.class,String.class);method.setAccessible(true);
        try{method.invoke(null,"dev.zyzy.jev.city.CityChiefSurveyNavigationChecks","publicRegisterWindow");}catch(InvocationTargetException failure){throw failure.getCause();}
    }
    @Test void registerBoundaryFeetRequireActualNativeEmptyHeadAndSolidSafeSupport() throws Throwable {
        var runtime=Class.forName("dev.zyzy.jev.city.economy.EmeraldCodecTestRuntime");var method=runtime.getDeclaredMethod("run",String.class,String.class);method.setAccessible(true);
        try{method.invoke(null,"dev.zyzy.jev.city.CityChiefSurveyNavigationChecks","registerBoundaryStanding");}catch(InvocationTargetException failure){throw failure.getCause();}
    }
    @Test void publicLaborRetiresOnlyItsOwnCommuteAfterNativeInstallationSucceeds() throws Throwable {
        var runtime=Class.forName("dev.zyzy.jev.city.economy.EmeraldCodecTestRuntime");
        var method=runtime.getDeclaredMethod("run",String.class,String.class);method.setAccessible(true);
        try{method.invoke(null,"dev.zyzy.jev.city.CityChiefSurveyNavigationChecks","publicLaborSuccessfulHandoff");}
        catch(InvocationTargetException failure){throw failure.getCause();}
    }
    @Test void publicLaborFailedInstallOrForeignWalkKeepsTheOriginalCommute() throws Throwable {
        var runtime=Class.forName("dev.zyzy.jev.city.economy.EmeraldCodecTestRuntime");
        var method=runtime.getDeclaredMethod("run",String.class,String.class);method.setAccessible(true);
        try{method.invoke(null,"dev.zyzy.jev.city.CityChiefSurveyNavigationChecks","publicLaborFailedHandoff");}
        catch(InvocationTargetException failure){throw failure.getCause();}
    }
    @Test void ownedInstallationKeepsQueryPreparationDuringNativeStart() throws Throwable {
        var runtime=Class.forName("dev.zyzy.jev.city.economy.EmeraldCodecTestRuntime");
        var method=runtime.getDeclaredMethod("run",String.class,String.class);method.setAccessible(true);
        try{method.invoke(null,"dev.zyzy.jev.city.CityChiefSurveyNavigationChecks","ownedInstallationKeepsNativeTarget");}
        catch(InvocationTargetException failure){throw failure.getCause();}
    }
    @Test void ownedInstallationDoesNotBorrowOldPathAndRestoresItAfterNativeTruncation() throws Throwable {
        var runtime=Class.forName("dev.zyzy.jev.city.economy.EmeraldCodecTestRuntime");
        var method=runtime.getDeclaredMethod("run",String.class,String.class);method.setAccessible(true);
        try{method.invoke(null,"dev.zyzy.jev.city.CityChiefSurveyNavigationChecks","ownedInstallationRestoresAfterTruncation");}
        catch(InvocationTargetException failure){throw failure.getCause();}
    }
    @Test void exactTokenCancellationPreservesForeignNavigationAndDoesNotReplayOnNewController() throws Throwable {
        var runtime=Class.forName("dev.zyzy.jev.city.economy.EmeraldCodecTestRuntime");
        var method=runtime.getDeclaredMethod("run",String.class,String.class);method.setAccessible(true);
        try{method.invoke(null,"dev.zyzy.jev.city.CityChiefSurveyNavigationChecks","exactTokenCancellation");}
        catch(InvocationTargetException failure){throw failure.getCause();}
    }
}
/** Native Brain/path and production installation/cancellation; controlled queries are not world pathfinding or model acceptance. */
class CityChiefSurveyNavigationChecks {
    void nativeWaterSurvival()throws Exception{
        var actor=allocate(VillagerEntity.class);var navigation=navigation(new BlockPos(8,-60,0));var brain=brain();
        field(MobEntity.class,"navigation").set(actor,navigation);field(LivingEntity.class,"brain").set(actor,brain);
        var entityType=net.minecraft.entity.Entity.class;
        var heights=new it.unimi.dsi.fastutil.objects.Object2DoubleArrayMap<net.minecraft.registry.tag.TagKey<net.minecraft.fluid.Fluid>>();
        field(entityType,"fluidHeight").set(actor,heights);
        field(entityType,"dimensions").set(actor,net.minecraft.entity.EntityDimensions.fixed(.6f,1.95f));
        var point=new BlockPos(8,-60,0);var walk=new WalkTarget(point,.5f,1);var own=navigation.getCurrentPath();
        brain.remember(MemoryModuleType.WALK_TARGET,walk);brain.remember(MemoryModuleType.PATH,own);
        assertFalse(NativeWaterSurvival.yieldBrain(actor,()->{throw new AssertionError("Dry route must remain owned");}));
        field(entityType,"touchingWater").setBoolean(actor,true);heights.put(net.minecraft.registry.tag.FluidTags.WATER,1.0);
        for(int phase=0;phase<2;phase++){
            brain.remember(MemoryModuleType.WALK_TARGET,walk);brain.remember(MemoryModuleType.PATH,own);
            assertTrue(NativeWaterSurvival.yieldBrain(actor,()->NativeWaterSurvival.releaseExact(actor,walk,own)),"Both Brain phases must yield");
            assertFalse(brain.hasMemoryModule(MemoryModuleType.WALK_TARGET));assertFalse(brain.hasMemoryModule(MemoryModuleType.PATH));assertNull(navigation.getCurrentPath());
        }
        // Exercise the existing native scheduler and task, not a copied floating implementation.
        var world=allocate(net.minecraft.server.world.ServerWorld.class);
        var properties=java.lang.reflect.Proxy.newProxyInstance(getClass().getClassLoader(),new Class[]{net.minecraft.world.MutableWorldProperties.class},
                (proxy,method,args)->method.getName().equals("getTime")?100L:null);
        field(net.minecraft.world.World.class,"properties").set(world,properties);
        field(net.minecraft.world.World.class,"random").set(world,net.minecraft.util.math.random.Random.create(2));
        field(entityType,"world").set(actor,world);field(entityType,"random").set(actor,net.minecraft.util.math.random.Random.create(1));
        var jump=new net.minecraft.entity.ai.control.JumpControl(actor);field(MobEntity.class,"jumpControl").set(actor,jump);
        var floating=new net.minecraft.entity.ai.brain.task.StayAboveWaterTask(.8f);
        brain.setTaskList(net.minecraft.entity.ai.brain.Activity.CORE,com.google.common.collect.ImmutableList.of(com.mojang.datafixers.util.Pair.of(0,floating)));
        brain.setCoreActivities(Set.of(net.minecraft.entity.ai.brain.Activity.CORE));brain.setDefaultActivity(net.minecraft.entity.ai.brain.Activity.CORE);brain.resetPossibleActivities();
        var starts=Brain.class.getDeclaredMethod("startTasks",net.minecraft.server.world.ServerWorld.class,LivingEntity.class);starts.setAccessible(true);
        var updates=Brain.class.getDeclaredMethod("updateTasks",net.minecraft.server.world.ServerWorld.class,LivingEntity.class);updates.setAccessible(true);
        assertTrue(NativeWaterSurvival.yieldBrain(actor,()->NativeWaterSurvival.releaseExact(actor,walk,own)));starts.invoke(brain,world,actor);
        assertTrue(brain.getRunningTasks().contains(floating));assertFalse(field(net.minecraft.entity.ai.control.JumpControl.class,"active").getBoolean(jump));
        assertTrue(NativeWaterSurvival.yieldBrain(actor,()->NativeWaterSurvival.releaseExact(actor,walk,own)));updates.invoke(brain,world,actor);
        assertTrue(field(net.minecraft.entity.ai.control.JumpControl.class,"active").getBoolean(jump),"Original native task, normal probability and random source activate the real JumpControl");
        field(net.minecraft.entity.ai.control.JumpControl.class,"active").setBoolean(jump,false);
        updates.invoke(brain,world,actor);assertTrue(field(net.minecraft.entity.ai.control.JumpControl.class,"active").getBoolean(jump),"An already running task must keep advancing");
        var foreign=path(point);var foreignWalk=new WalkTarget(point,.5f,1);
        brain.remember(MemoryModuleType.WALK_TARGET,foreignWalk);brain.remember(MemoryModuleType.PATH,foreign);
        field(EntityNavigation.class,"currentPath").set(navigation,foreign);
        assertTrue(NativeWaterSurvival.yieldBrain(actor,()->NativeWaterSurvival.releaseExact(actor,walk,own)));
        assertSame(foreign,navigation.getCurrentPath());assertSame(foreignWalk,brain.getOptionalRegisteredMemory(MemoryModuleType.WALK_TARGET).orElseThrow());assertSame(foreign,brain.getOptionalRegisteredMemory(MemoryModuleType.PATH).orElseThrow());
        heights.clear();field(entityType,"touchingWater").setBoolean(actor,false);heights.put(net.minecraft.registry.tag.FluidTags.LAVA,.1);
        assertTrue(NativeWaterSurvival.yieldBrain(actor,()->NativeWaterSurvival.releaseExact(actor,walk,own)),"Native lava condition also yields");
        // A foreign WALK does not authorize retaining this cancelled route's remaining exact PATH objects.
        var survey=new CityChiefSurvey(actor);var token=UUID.randomUUID();
        field(CityChiefSurvey.class,"target").set(survey,new CityChiefSurvey.Target(point,"public_square",new ChiefSnapshot.SurveySite("i0","public_square",8,"unvisited")));
        field(CityChiefSurvey.class,"token").set(survey,token);field(CityChiefSurvey.class,"walk").set(survey,walk);field(CityChiefSurvey.class,"path").set(survey,own);
        brain.remember(MemoryModuleType.WALK_TARGET,foreignWalk);brain.remember(MemoryModuleType.PATH,own);field(EntityNavigation.class,"currentPath").set(navigation,own);
        survey.cancel(token,"water-survival");assertFalse(survey.active());assertSame(foreignWalk,brain.getOptionalRegisteredMemory(MemoryModuleType.WALK_TARGET).orElseThrow());assertFalse(brain.hasMemoryModule(MemoryModuleType.PATH));assertNull(navigation.getCurrentPath());
        var contact=new ResidentPublicContact(actor);var contactToken=UUID.randomUUID();
        field(ResidentPublicContact.class,"target").set(contact,new ResidentPublicContact.Target(world,UUID.randomUUID(),null,0,1,1,point,contactToken));
        field(ResidentPublicContact.class,"walk").set(contact,walk);field(ResidentPublicContact.class,"path").set(contact,own);
        brain.remember(MemoryModuleType.WALK_TARGET,foreignWalk);brain.remember(MemoryModuleType.PATH,own);field(EntityNavigation.class,"currentPath").set(navigation,own);
        contact.cancel(contactToken,"water-survival");assertFalse(contact.active());assertSame(foreignWalk,brain.getOptionalRegisteredMemory(MemoryModuleType.WALK_TARGET).orElseThrow());assertFalse(brain.hasMemoryModule(MemoryModuleType.PATH));assertNull(navigation.getCurrentPath());
        var wood=new WoodMaterialWork(actor,()->true,(target,legal)->null);
        var resource=new WoodMaterialState.Resource(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),"public-natural:existing-authorized-timber",point,point,point,Map.of(point,net.minecraft.block.Blocks.OAK_LOG.getDefaultState().toString()),1);
        var candidate=Class.forName("dev.zyzy.jev.city.WoodMaterialWork$Candidate").getDeclaredConstructor(WoodMaterialState.Resource.class,WoodMaterialWork.Kind.class,BlockPos.class,UUID.class,net.minecraft.block.BlockState.class,int.class,BlockPos.class,net.minecraft.util.math.Vec3d.class);candidate.setAccessible(true);
        field(WoodMaterialWork.class,"selected").set(wood,candidate.newInstance(resource,WoodMaterialWork.Kind.HARVEST,point,null,net.minecraft.block.Blocks.OAK_LOG.getDefaultState(),1,point,net.minecraft.util.math.Vec3d.ofCenter(point)));
        field(WoodMaterialWork.class,"walk").set(wood,walk);field(WoodMaterialWork.class,"path").set(wood,own);
        brain.remember(MemoryModuleType.WALK_TARGET,foreignWalk);brain.remember(MemoryModuleType.PATH,own);field(EntityNavigation.class,"currentPath").set(navigation,own);
        wood.cancel("water-survival");assertFalse(wood.active());assertSame(foreignWalk,brain.getOptionalRegisteredMemory(MemoryModuleType.WALK_TARGET).orElseThrow());assertFalse(brain.hasMemoryModule(MemoryModuleType.PATH));assertNull(navigation.getCurrentPath());
        heights.clear();assertFalse(NativeWaterSurvival.yieldBrain(actor,()->{throw new AssertionError("Dry again must not replay cancellation");}));
    }
    void commonRegisterGeometry(){
        var store=new BlockPos(0,64,0);var crop=new CityRegistryState.CropPlot(new BlockPos(36,70,0),CityRegistryState.CropType.CARROT);
        var window=new PublicAssetSurveyWindow();var allFeet=new HashSet<BlockPos>();
        for(int round=0;round<40;round++){
            var page=window.page(List.of(),List.of(crop),store);assertEquals(page,window.page(List.of(),List.of(crop),store));
            var anchor=page.selected().getFirst();assertEquals(0,page.oldCount());assertEquals(1,page.farmCount());assertTrue(anchor.feet().size()<=4);
            assertEquals(round%2==1,anchor.common());
            if(anchor.common())for(var foot:anchor.feet()){
                assertEquals(crop,anchor.pairs().get(foot));allFeet.add(foot);
                assertTrue(net.minecraft.util.math.Vec3d.ofBottomCenter(foot).squaredDistanceTo(net.minecraft.util.math.Vec3d.ofCenter(store))<=24*24);
                assertTrue(net.minecraft.util.math.Vec3d.ofBottomCenter(foot).squaredDistanceTo(net.minecraft.util.math.Vec3d.ofCenter(crop.pos()))<=24*24);
            }
            assertTrue(window.commit(page));assertFalse(window.commit(page));
        }
        assertEquals(75,allFeet.size(),"Three fixed heights times the 5x5 horizontal table, no world-height search");
        var far=new PublicAssetSurveyWindow();var distant=List.of(new CityRegistryState.CropPlot(new BlockPos(49,64,0),CityRegistryState.CropType.CARROT));
        assertFalse(far.page(List.of(),distant,store).selected().getFirst().feet().isEmpty());far.commit(far.page(List.of(),distant,store));
        var farPage=far.page(List.of(),distant,store);assertTrue(farPage.selected().getFirst().common());assertTrue(farPage.selected().getFirst().feet().isEmpty());
        var blocks=new HashMap<BlockPos,net.minecraft.block.BlockState>();blocks.put(store,net.minecraft.block.Blocks.BARREL.getDefaultState());
        var view=new net.minecraft.world.BlockView(){public net.minecraft.block.BlockState getBlockState(BlockPos p){return blocks.getOrDefault(p,net.minecraft.block.Blocks.AIR.getDefaultState());}
            public net.minecraft.block.entity.BlockEntity getBlockEntity(BlockPos p){throw new AssertionError("Geometry must never inspect container NBT");}public net.minecraft.fluid.FluidState getFluidState(BlockPos p){return getBlockState(p).getFluidState();}public int getHeight(){return 384;}public int getBottomY(){return -64;}};
        var eye=new net.minecraft.util.math.Vec3d(18.5,68.62,.5);var shape=net.minecraft.block.ShapeContext.absent();
        assertTrue(CityChiefSurvey.predictedVisible(view,eye,store,shape));assertTrue(CityChiefSurvey.predictedVisible(view,eye,crop.pos(),shape));
        for(int y=64;y<=74;y++)for(int z=-2;z<=2;z++)blocks.put(new BlockPos(20,y,z),net.minecraft.block.Blocks.STONE.getDefaultState());
        assertFalse(CityChiefSurvey.predictedVisible(view,eye,crop.pos(),shape));assertTrue(CityChiefSurvey.predictedVisible(view,eye,store,shape));
        assertEquals(56,blocks.size(),"Read-only collision work neither clears the wall nor alters the barrel");
    }
    void farmGroundPriority(){
        var store=new BlockPos(0,64,0);var crop=new CityRegistryState.CropPlot(new BlockPos(36,66,0),CityRegistryState.CropType.CARROT);
        var treasury=dev.zyzy.jev.city.economy.EmeraldAccountRegistryState.Account.treasury(UUID.randomUUID(),store,null);
        var window=new PublicAssetSurveyWindow();var plots=List.of(crop);
        assertTrue(window.commit(window.page(List.of(),plots,store)));
        var page=window.page(List.of(),plots,store);var entry=page.selected().getFirst();assertTrue(entry.common());
        var first=entry.feet().getFirst();var later=entry.feet().get(1);
        assertEquals(first.up(),later,"The existing page exposes two original heights in the same column");
        var blocks=new HashMap<BlockPos,net.minecraft.block.BlockState>();blocks.put(store,net.minecraft.block.Blocks.BARREL.getDefaultState());
        var view=new net.minecraft.world.BlockView(){public net.minecraft.block.BlockState getBlockState(BlockPos p){return blocks.getOrDefault(p,net.minecraft.block.Blocks.AIR.getDefaultState());}
            public net.minecraft.block.entity.BlockEntity getBlockEntity(BlockPos p){throw new AssertionError("Survey geometry must not inspect inventories");}public net.minecraft.fluid.FluidState getFluidState(BlockPos p){return getBlockState(p).getFluidState();}public int getHeight(){return 384;}public int getBottomY(){return -64;}};
        java.util.function.Function<CityChiefSurvey.FarmFoot,String> geometry=foot->{
            if(!CityChiefSurvey.standingSpace(view,foot.position()))return "standing-space";
            var eye=net.minecraft.util.math.Vec3d.ofBottomCenter(foot.position()).add(0,1.62,0);var shape=net.minecraft.block.ShapeContext.absent();
            return CityChiefSurvey.predictedVisible(view,eye,foot.common().treasury().barrelPos(),shape)
                    &&CityChiefSurvey.predictedVisible(view,eye,foot.common().crop().pos(),shape)?null:"predicted-sight-blocked";
        };
        blocks.put(first,net.minecraft.block.Blocks.STONE.getDefaultState());
        var original=CityChiefSurvey.evaluateFarmFeet(entry,treasury,foot->{throw new AssertionError("A later legal original foot must precede every ground fallback");},geometry,(foot,reason)->{});
        assertNotNull(original);assertEquals(later,original.position());assertFalse(original.normalized());assertEquals(crop,original.common().crop());
        blocks.remove(first);
        for(var foot:entry.feet())blocks.put(new BlockPos(foot.getX(),68,foot.getZ()),net.minecraft.block.Blocks.STONE.getDefaultState());
        java.util.function.Function<BlockPos,BlockPos> ground=foot->new BlockPos(foot.getX(),69,foot.getZ());
        var selected=CityChiefSurvey.evaluateFarmFeet(entry,treasury,ground,geometry,(foot,reason)->{});
        assertNotNull(selected);assertTrue(selected.normalized());assertEquals(new BlockPos(first.getX(),69,first.getZ()),selected.position());
        assertEquals(first,selected.registeredPosition());assertEquals(entry.pairs().get(first),selected.common().crop());assertSame(treasury,selected.common().treasury());
        assertFalse(entry.pairs().containsKey(selected.position()),"The actual height is not a key in the original binding table");
        assertEquals(selected,CityChiefSurvey.evaluateFarmFeet(entry,treasury,ground,geometry,(foot,reason)->{}));
        assertEquals(page,window.page(List.of(),plots,store),"Repeated production evaluation never commits the geometric page");
        for(var foot:entry.feet())blocks.put(new BlockPos(foot.getX(),70,foot.getZ()),net.minecraft.block.Blocks.STONE.getDefaultState());
        var normalizedChecks=new HashMap<BlockPos,Integer>();
        assertNull(CityChiefSurvey.evaluateFarmFeet(entry,treasury,ground,foot->{if(foot.normalized())normalizedChecks.merge(foot.position(),1,Integer::sum);return geometry.apply(foot);},(foot,reason)->{}));
        assertFalse(normalizedChecks.isEmpty());assertTrue(normalizedChecks.values().stream().allMatch(count->count==1),"Repeated same-column ground feet with the same binding are evaluated once");
        assertEquals(page,window.page(List.of(),plots,store));
    }
    void publicRegisterWindow(){
        var plots=new ArrayList<CityRegistryState.CropPlot>();for(int i=0;i<19;i++)plots.add(new CityRegistryState.CropPlot(new BlockPos(i,70,0),CityRegistryState.CropType.CARROT));
        var old=new ArrayList<PublicAssetSurveyWindow.Anchor>();for(int i=0;i<12;i++)old.add(new PublicAssetSurveyWindow.Anchor(new BlockPos(i,64,20),i==0?"public_store":"north",false));
        var one=new PublicAssetSurveyWindow();var first=one.page(old,plots);
        assertEquals(1,first.farmTotal());assertEquals(8,first.selected().size());assertEquals(7,first.oldCount());assertEquals(1,first.farmCount());
        assertEquals(first,one.page(old,plots),"Repeated preview never consumes the page");
        var farm=first.selected().stream().filter(PublicAssetSurveyWindow.Anchor::farm).findFirst().orElseThrow();assertEquals(19,farm.group().size());assertEquals(4,farm.feet().size());
        assertTrue(farm.feet().stream().allMatch(p->p.getY()==70&&plots.stream().noneMatch(q->q.pos().equals(p))));
        assertTrue(one.commit(first),"The real planner may commit this empty observed page without a model selection");assertFalse(one.commit(first),"One capture must not commit both no-candidate and pending");
        var next=one.page(old,plots);assertNotEquals(farm.feet(),next.selected().stream().filter(PublicAssetSurveyWindow.Anchor::farm).findFirst().orElseThrow().feet());
        assertTrue(next.selected().contains(old.get(8)),"An unavailable first page does not permanently hide later legacy sites");
        for(int i=0;i<6;i++)plots.add(new CityRegistryState.CropPlot(new BlockPos(40+i*3,70,8),CityRegistryState.CropType.CARROT));
        var many=new PublicAssetSurveyWindow();var selected=new HashSet<BlockPos>();var legacy=new HashSet<BlockPos>();
        for(int i=0;i<3;i++){var page=many.page(old,plots);assertEquals(4,page.farmCount());assertEquals(4,page.oldCount());assertEquals(8,page.selected().size());
            assertFalse(page.excluded().isEmpty());for(var a:page.selected())if(a.farm())selected.add(a.position());else legacy.add(a.position());assertTrue(many.commit(page));}
        assertEquals(7,selected.size());assertEquals(12,legacy.size());
        var different=List.of(new CityRegistryState.CropPlot(new BlockPos(0,70,0),CityRegistryState.CropType.CARROT),new CityRegistryState.CropPlot(new BlockPos(1,70,0),CityRegistryState.CropType.WHEAT),new CityRegistryState.CropPlot(new BlockPos(0,71,0),CityRegistryState.CropType.CARROT));
        assertEquals(3,new PublicAssetSurveyWindow().page(List.of(),different).farmTotal());
    }
    void registerBoundaryStanding(){
        var foot=new BlockPos(0,70,0);var blocks=new HashMap<BlockPos,net.minecraft.block.BlockState>();blocks.put(foot.down(),net.minecraft.block.Blocks.STONE.getDefaultState());
        var view=new net.minecraft.world.BlockView(){public net.minecraft.block.BlockState getBlockState(BlockPos p){return blocks.getOrDefault(p,net.minecraft.block.Blocks.AIR.getDefaultState());}
            public net.minecraft.block.entity.BlockEntity getBlockEntity(BlockPos p){return null;}public net.minecraft.fluid.FluidState getFluidState(BlockPos p){return getBlockState(p).getFluidState();}public int getHeight(){return 384;}public int getBottomY(){return -64;}};
        assertTrue(CityChiefSurvey.standingSpace(view,foot));
        blocks.put(foot.up(),net.minecraft.block.Blocks.STONE.getDefaultState());assertFalse(CityChiefSurvey.standingSpace(view,foot));blocks.remove(foot.up());
        for(var support:List.of(net.minecraft.block.Blocks.AIR,net.minecraft.block.Blocks.WATER,net.minecraft.block.Blocks.MAGMA_BLOCK,net.minecraft.block.Blocks.CHEST)){
            blocks.put(foot.down(),support.getDefaultState());assertFalse(CityChiefSurvey.standingSpace(view,foot));}
        blocks.put(foot.down(),net.minecraft.block.Blocks.STONE.getDefaultState());blocks.put(foot,net.minecraft.block.Blocks.CARROTS.getDefaultState());assertFalse(CityChiefSurvey.standingSpace(view,foot));
    }
    static void initializeRegistries(){SharedConstants.createGameVersion();Bootstrap.initialize();}
    private static Field field(Class<?> type,String name)throws Exception{var f=type.getDeclaredField(name);f.setAccessible(true);return f;}
    private static <T>T allocate(Class<T> type)throws Exception{
        var unsafe=Class.forName("sun.misc.Unsafe");return type.cast(unsafe.getMethod("allocateInstance",Class.class)
                .invoke(field(unsafe,"theUnsafe").get(null),type));
    }
    /** Controlled query result, real native stop/startMovingAlong/Path. This is not a world pathfinding fixture. */
    private static final class Navigation extends EntityNavigation implements OwnedRouteInstallation.Access {
        Path next;boolean truncate,sawDetached,queryThrows;OwnedRouteRecalculation.Call recalculation;
        Navigation(){super(null,null);}
        protected PathNodeNavigator createPathNodeNavigator(int range){return null;}
        protected boolean isAtValidPosition(){return true;}
        protected net.minecraft.util.math.Vec3d getPos(){return net.minecraft.util.math.Vec3d.ZERO;}
        protected void adjustPath(){if(truncate)currentPath.setLength(1);}
        @Override public Path findPathTo(BlockPos target,int distance){
            sawDetached=currentPath==null;
            if(queryThrows)throw new IllegalStateException("native-query-fixture-failure");
            if(currentPath!=null&&!currentPath.isFinished()&&target.equals(getTargetPos()))return currentPath;
            try{field(EntityNavigation.class,"currentTarget").set(this,target);field(EntityNavigation.class,"currentDistance").setInt(this,distance);
                lastNodePosition=net.minecraft.util.math.Vec3i.ZERO;currentNodeMs=0;currentNodeTimeout=0;
                field(EntityNavigation.class,"nearPathStartPos").setBoolean(this,false);
                if(recalculation!=null)recalculation.produced(next);return next;
            }catch(Exception failure){throw new AssertionError(failure);}
        }
        public OwnedRouteInstallation.State jev$ownedRouteState(){
            try{return new OwnedRouteInstallation.State(currentPath,speed,pathStartTime,pathStartPos,getTargetPos(),field(EntityNavigation.class,"currentDistance").getInt(this),lastNodePosition,currentNodeMs,currentNodeTimeout,field(EntityNavigation.class,"nearPathStartPos").getBoolean(this));}
            catch(Exception failure){throw new AssertionError(failure);}
        }
        public void jev$restoreOwnedRouteState(OwnedRouteInstallation.State before){
            currentPath=before.path();speed=before.speed();pathStartTime=before.startTick();pathStartPos=before.startPosition();
            lastNodePosition=before.lastNode();currentNodeMs=before.nodeTicks();currentNodeTimeout=before.nodeTimeout();
            try{field(EntityNavigation.class,"currentTarget").set(this,before.target());field(EntityNavigation.class,"currentDistance").setInt(this,before.distance());field(EntityNavigation.class,"nearPathStartPos").setBoolean(this,before.nearStart());}
            catch(Exception failure){throw new AssertionError(failure);}
        }
    }
    private static Path path(BlockPos end){return new Path(new ArrayList<>(List.of(new PathNode(1,-60,0),new PathNode(end.getX(),end.getY(),end.getZ()))),end,true);}
    private Navigation navigation(BlockPos target)throws Exception{
        var navigation=allocate(Navigation.class);navigation.next=path(new BlockPos(8,-60,0));
        navigation.jev$restoreOwnedRouteState(new OwnedRouteInstallation.State(path(target),.7,17,new net.minecraft.util.math.Vec3d(1,2,3),target,2,new net.minecraft.util.math.Vec3i(5,6,7),11,13,true));
        return navigation;
    }
    private Brain<VillagerEntity> brain() {
        var nbt=new NbtCompound();nbt.put("memories",new NbtCompound());
        return Brain.<VillagerEntity>createProfile(List.of(MemoryModuleType.WALK_TARGET,MemoryModuleType.PATH),List.of())
                .deserialize(new Dynamic<>(NbtOps.INSTANCE,nbt));
    }
    void ownedNativeRecalculation()throws Exception{
        var actor=allocate(VillagerEntity.class);var navigation=navigation(new BlockPos(8,-60,0));var brain=brain();
        var world=allocate(net.minecraft.server.world.ServerWorld.class);
        var properties=java.lang.reflect.Proxy.newProxyInstance(getClass().getClassLoader(),new Class[]{net.minecraft.world.MutableWorldProperties.class},
                (proxy,method,args)->method.getName().equals("getTime")?100L:null);
        field(net.minecraft.world.World.class,"properties").set(world,properties);field(EntityNavigation.class,"world").set(navigation,world);
        field(MobEntity.class,"navigation").set(actor,navigation);field(LivingEntity.class,"brain").set(actor,brain);
        field(net.minecraft.entity.Entity.class,"world").set(actor,world);
        var point=new BlockPos(8,-60,0);var walk=new WalkTarget(point,.5F,1);var old=navigation.getCurrentPath();
        navigation.jev$restoreOwnedRouteState(new OwnedRouteInstallation.State(old,.5,17,net.minecraft.util.math.Vec3d.ZERO,point,0,net.minecraft.util.math.Vec3i.ZERO,0,0,false));
        brain.remember(MemoryModuleType.WALK_TARGET,walk);brain.remember(MemoryModuleType.PATH,old);
        final var initialPath=old;var owned=new Path[]{old};var cancelled=new boolean[1];var diagnostic=new OwnedRouteRecalculation.Diagnostic();
        var permit=new OwnedRouteRecalculation.Permit(actor,walk,old,point,()->owned[0]==initialPath,()->true,p->p.reachesTarget(),p->owned[0]=p,()->cancelled[0]=true,diagnostic);
        navigation.recalculation=OwnedRouteRecalculation.begin(navigation,permit);
        try{navigation.recalculatePath();navigation.recalculation.finish();}finally{navigation.recalculation.close();navigation.recalculation=null;}
        assertSame(navigation.next,owned[0]);assertSame(navigation.next,brain.getOptionalRegisteredMemory(MemoryModuleType.PATH).orElseThrow());
        assertSame(walk,brain.getOptionalRegisteredMemory(MemoryModuleType.WALK_TARGET).orElseThrow());assertFalse(cancelled[0]);assertEquals(1,diagnostic.accepted());
        var actualEvent=diagnostic.debug("route");assertTrue(actualEvent.contains("RecalculationBefore=true/true/true")&&actualEvent.contains("RecalculationResultIsQuery=true")&&actualEvent.contains("RecalculationPhase=return")&&actualEvent.contains("RecalculationSelected="+point),actualEvent);
        // A same-endpoint foreign write after the actual query is not that query's result.
        old=owned[0];final var beforeForeign=old;var foreign=path(point);navigation.next=path(point);cancelled[0]=false;
        permit=new OwnedRouteRecalculation.Permit(actor,walk,old,point,()->owned[0]==beforeForeign,()->true,p->true,p->owned[0]=p,()->cancelled[0]=true,diagnostic);
        field(EntityNavigation.class,"lastRecalculateTime").setLong(navigation,0);
        navigation.recalculation=OwnedRouteRecalculation.begin(navigation,permit);
        try{navigation.recalculatePath();field(EntityNavigation.class,"currentPath").set(navigation,foreign);navigation.recalculation.finish();}
        finally{navigation.recalculation.close();navigation.recalculation=null;}
        assertTrue(cancelled[0]);assertSame(foreign,navigation.getCurrentPath());assertSame(beforeForeign,owned[0]);assertEquals(1,diagnostic.accepted());
        assertTrue(diagnostic.debug("route").contains("RecalculationResultIsQuery=false"),"An equal-endpoint foreign Path is actually recorded as non-native");
        // The real native cooldown does not query or renew this intent; a null result is not a retry.
        field(EntityNavigation.class,"currentPath").set(navigation,beforeForeign);cancelled[0]=false;
        field(EntityNavigation.class,"lastRecalculateTime").setLong(navigation,100);
        navigation.recalculation=OwnedRouteRecalculation.begin(navigation,permit);
        try{navigation.recalculatePath();navigation.recalculation.finish();}finally{navigation.recalculation.close();navigation.recalculation=null;}
        assertSame(beforeForeign,navigation.getCurrentPath());assertFalse(cancelled[0]);assertEquals(1,diagnostic.accepted());
        navigation.next=null;field(EntityNavigation.class,"lastRecalculateTime").setLong(navigation,0);
        navigation.recalculation=OwnedRouteRecalculation.begin(navigation,permit);
        try{navigation.recalculatePath();navigation.recalculation.finish();}finally{navigation.recalculation.close();navigation.recalculation=null;}
        assertNull(navigation.getCurrentPath());assertSame(beforeForeign,owned[0]);assertTrue(cancelled[0]);
        // Exception cleanup closes the same call and cannot later consume a returned path.
        field(EntityNavigation.class,"currentPath").set(navigation,beforeForeign);field(EntityNavigation.class,"lastRecalculateTime").setLong(navigation,0);
        navigation.queryThrows=true;cancelled[0]=false;var failed=OwnedRouteRecalculation.begin(navigation,permit);navigation.recalculation=failed;
        try{assertThrows(IllegalStateException.class,navigation::recalculatePath);}finally{failed.close();navigation.recalculation=null;}
        assertTrue(cancelled[0]);failed.produced(path(point));failed.finish();assertEquals(1,diagnostic.accepted());
        field(EntityNavigation.class,"currentPath").set(navigation,beforeForeign);navigation.queryThrows=false;navigation.next=path(point);
        navigation.recalculation=OwnedRouteRecalculation.begin(navigation,permit);navigation.recalculation.invalidate();
        try{navigation.recalculatePath();navigation.recalculation.finish();}finally{navigation.recalculation.close();navigation.recalculation=null;}
        assertNull(navigation.getCurrentPath());assertEquals(1,diagnostic.accepted());
    }
    void publicLaborSuccessfulHandoff()throws Exception{
        var actor=allocate(VillagerEntity.class);var navigation=navigation(new BlockPos(5,-60,0));var brain=brain();
        field(MobEntity.class,"navigation").set(actor,navigation);field(LivingEntity.class,"brain").set(actor,brain);
        var oldPath=navigation.getCurrentPath();var oldWalk=new WalkTarget(new BlockPos(5,-60,0),.5F,1);
        brain.remember(MemoryModuleType.WALK_TARGET,oldWalk);brain.remember(MemoryModuleType.PATH,oldPath);
        var retired=new boolean[1];
        var installed=PublicLaborRoutineHandoff.install(actor,new BlockPos(8,-60,0),p->true,oldWalk,()->{
            retired[0]=true;
            // The original lifecycle stops navigation only while its own WALK is still installed.
            if(brain.getOptionalRegisteredMemory(MemoryModuleType.WALK_TARGET).orElse(null)==oldWalk){
                brain.forget(MemoryModuleType.WALK_TARGET);navigation.stop();
            }
        });
        assertNotNull(installed);assertTrue(retired[0]);assertSame(installed.path(),navigation.getCurrentPath());
        assertSame(installed.walk(),brain.getOptionalRegisteredMemory(MemoryModuleType.WALK_TARGET).orElseThrow());
        assertSame(installed.path(),brain.getOptionalRegisteredMemory(MemoryModuleType.PATH).orElseThrow());
        assertEquals(new BlockPos(8,-60,0),navigation.getTargetPos());assertEquals(2,oldPath.getLength());
        var priorWalk=installed.walk();navigation.next=path(new BlockPos(8,-60,0));var retirementCount=new int[1];
        var diagnostic=new java.util.concurrent.atomic.AtomicReference<OwnedRouteInstallation.Result>();
        var replacement=PublicLaborRoutineHandoff.install(actor,new BlockPos(8,-60,0),p->true,priorWalk,()->{
            retirementCount[0]++;assertNotSame(priorWalk,brain.getOptionalRegisteredMemory(MemoryModuleType.WALK_TARGET).orElse(null));
        },result->{assertEquals(0,retirementCount[0]);assertSame(priorWalk,brain.getOptionalRegisteredMemory(MemoryModuleType.WALK_TARGET).orElseThrow());diagnostic.set(result);});
        assertNotNull(replacement);assertEquals(1,retirementCount[0]);assertEquals("installed",diagnostic.get().diagnostic());
        assertSame(diagnostic.get().installed(),replacement.path());assertSame(replacement.path(),navigation.getCurrentPath());
        assertSame(replacement.walk(),brain.getOptionalRegisteredMemory(MemoryModuleType.WALK_TARGET).orElseThrow());assertSame(replacement.path(),brain.getOptionalRegisteredMemory(MemoryModuleType.PATH).orElseThrow());
        assertNotSame(priorWalk,replacement.walk());
    }
    void publicLaborFailedHandoff()throws Exception{
        var actor=allocate(VillagerEntity.class);var navigation=navigation(new BlockPos(5,-60,0));var brain=brain();
        field(MobEntity.class,"navigation").set(actor,navigation);field(LivingEntity.class,"brain").set(actor,brain);
        var before=navigation.jev$ownedRouteState();var oldWalk=new WalkTarget(new BlockPos(5,-60,0),.5F,1);
        brain.remember(MemoryModuleType.WALK_TARGET,oldWalk);brain.remember(MemoryModuleType.PATH,before.path());
        var retired=new boolean[1];navigation.truncate=true;
        assertNull(PublicLaborRoutineHandoff.install(actor,new BlockPos(8,-60,0),p->true,oldWalk,()->retired[0]=true));
        assertFalse(retired[0]);assertEquals(before,navigation.jev$ownedRouteState());
        assertSame(oldWalk,brain.getOptionalRegisteredMemory(MemoryModuleType.WALK_TARGET).orElseThrow());
        assertSame(before.path(),brain.getOptionalRegisteredMemory(MemoryModuleType.PATH).orElseThrow());
        // The previous native truncation changed its actual query Path; use a fresh query for this independent attempt.
        navigation.next=path(new BlockPos(8,-60,0));
        var diagnostic=new java.util.concurrent.atomic.AtomicReference<OwnedRouteInstallation.Result>();var attempts=new int[1];
        assertNull(PublicLaborRoutineHandoff.install(actor,new BlockPos(8,-60,0),p->true,oldWalk,()->retired[0]=true,result->{attempts[0]++;diagnostic.set(result);}));
        assertEquals(1,attempts[0]);assertFalse(retired[0]);assertEquals("installed-route-rejected",diagnostic.get().diagnostic());
        assertEquals(new BlockPos(8,-60,0),diagnostic.get().nativeTarget());assertEquals(new BlockPos(8,-60,0),diagnostic.get().pathTarget());
        assertEquals(navigation.next.getEnd().getBlockPos(),diagnostic.get().pathEnd());assertNotEquals(before.path().getEnd().getBlockPos(),diagnostic.get().pathEnd());
        assertEquals(before,navigation.jev$ownedRouteState());assertSame(oldWalk,brain.getOptionalRegisteredMemory(MemoryModuleType.WALK_TARGET).orElseThrow());
        var foreign=new WalkTarget(new BlockPos(9,-60,0),.5F,1);brain.remember(MemoryModuleType.WALK_TARGET,foreign);
        navigation.truncate=false;navigation.sawDetached=false;
        assertNull(PublicLaborRoutineHandoff.install(actor,new BlockPos(8,-60,0),p->true,oldWalk,()->retired[0]=true,result->attempts[0]++));
        assertEquals(1,attempts[0],"Foreign WALK refuses before a native attempt, not a fake diagnostic");
        assertFalse(navigation.sawDetached);assertFalse(retired[0]);assertEquals(before,navigation.jev$ownedRouteState());
        assertSame(foreign,brain.getOptionalRegisteredMemory(MemoryModuleType.WALK_TARGET).orElseThrow());
        brain.remember(MemoryModuleType.WALK_TARGET,oldWalk);
        var foreignPath=path(new BlockPos(9,-60,0));brain.remember(MemoryModuleType.PATH,foreignPath);
        assertNull(PublicLaborRoutineHandoff.install(actor,new BlockPos(8,-60,0),p->true,oldWalk,()->retired[0]=true,result->attempts[0]++));
        assertEquals(1,attempts[0],"Foreign remembered PATH refuses without inventing a native result");
        assertFalse(navigation.sawDetached);assertFalse(retired[0]);assertEquals(before,navigation.jev$ownedRouteState());
        assertSame(foreignPath,brain.getOptionalRegisteredMemory(MemoryModuleType.PATH).orElseThrow());
    }
    void ownedInstallationKeepsNativeTarget()throws Exception{
        var selected=new BlockPos(8,-60,0);var navigation=navigation(new BlockPos(5,-60,0));
        var installed=OwnedRouteInstallation.install(navigation,selected,.5,p->p.reachesTarget()&&p.getEnd().getBlockPos().equals(selected));
        assertNotNull(installed.installed());assertEquals(selected,navigation.getTargetPos(),"Installing a preview Path must not retain the previous native target");
        assertSame(navigation.next,navigation.getCurrentPath());assertEquals(selected,navigation.getCurrentPath().getEnd().getBlockPos());assertTrue(navigation.sawDetached);
    }
    void ownedInstallationRestoresAfterTruncation()throws Exception{
        var selected=new BlockPos(8,-60,0);var navigation=navigation(selected);var before=navigation.jev$ownedRouteState();
        var installed=OwnedRouteInstallation.install(navigation,selected,.5,p->true);
        assertNotNull(installed.installed());assertTrue(navigation.sawDetached);assertNotSame(before.path(),installed.installed(),"Equal destination is not permission to borrow a foreign Path");
        navigation=navigation(new BlockPos(5,-60,0));navigation.truncate=true;before=navigation.jev$ownedRouteState();
        var rejected=OwnedRouteInstallation.install(navigation,selected,.5,p->true);
        assertNull(rejected.installed());assertEquals("installed-route-rejected",rejected.diagnostic());
        assertTrue(navigation.next.reachesTarget(),"Vanilla Path retains reachesTarget even when its length is truncated");
        assertEquals(before,navigation.jev$ownedRouteState());assertSame(before.path(),navigation.getCurrentPath());assertEquals(2,before.path().getLength());
        var doorPath=new Path(new ArrayList<>(List.of(new PathNode(0,-60,0),new PathNode(1,-60,0),new PathNode(2,-60,0))),new BlockPos(2,-60,0),true);
        var body=new net.minecraft.util.math.Vec3d(1.5,-60,.5);assertFalse(OwnedRouteDoors.allowedReads(doorPath,Set.of(),net.minecraft.world.World.OVERWORLD,body,p->true));
        doorPath.next();assertTrue(OwnedRouteDoors.allowedReads(doorPath,Set.of(),net.minecraft.world.World.OVERWORLD,body,p->true));
        var oldDoor=new BlockPos(2,-60,1);var remembered=Set.of(net.minecraft.util.math.GlobalPos.create(net.minecraft.world.World.OVERWORLD,oldDoor));
        assertFalse(OwnedRouteDoors.allowedReads(doorPath,remembered,net.minecraft.world.World.OVERWORLD,body,p->!p.equals(oldDoor.up())),"A remembered closing door's protected or unloaded other half prevents native door-task entry");
    }
    void exactTokenCancellation() throws Exception {
        var actor=allocate(VillagerEntity.class);var navigation=allocate(MobNavigation.class);
        field(MobEntity.class,"navigation").set(actor,navigation);
        var nbt=new NbtCompound();nbt.put("memories",new NbtCompound());
        var brain=Brain.<VillagerEntity>createProfile(List.of(MemoryModuleType.WALK_TARGET,MemoryModuleType.PATH),List.of())
                .deserialize(new Dynamic<>(NbtOps.INSTANCE,nbt));field(LivingEntity.class,"brain").set(actor,brain);
        var position=new BlockPos(8,-60,0);var ownWalk=new WalkTarget(position,.5F,1);
        var ownPath=new Path(List.of(new PathNode(8,-60,0)),position,true);
        var foreignPath=new Path(List.of(new PathNode(9,-60,1)),new BlockPos(9,-60,1),true);
        var foreignWalk=new WalkTarget(new BlockPos(9,-60,1),.5F,1);
        var survey=new CityChiefSurvey(actor);var token=UUID.randomUUID();var stranger=UUID.randomUUID();
        // Install the already-approved route state; actual source start/600Tick/world validation is a separate runtime gate.
        field(CityChiefSurvey.class,"target").set(survey,new CityChiefSurvey.Target(position,"public_square",new ChiefSnapshot.SurveySite("i0","public_square",8,"unvisited")));
        field(CityChiefSurvey.class,"token").set(survey,token);field(CityChiefSurvey.class,"path").set(survey,ownPath);
        field(CityChiefSurvey.class,"walk").set(survey,ownWalk);brain.remember(MemoryModuleType.WALK_TARGET,ownWalk);
        brain.remember(MemoryModuleType.PATH,ownPath);field(EntityNavigation.class,"currentPath").set(navigation,ownPath);
        survey.cancel(stranger,"stopped");assertTrue(survey.active());assertNull(survey.completion(stranger));
        assertSame(ownPath,navigation.getCurrentPath());
        // A later native task now owns both memories/path. Cancelling this token must leave them intact.
        brain.remember(MemoryModuleType.WALK_TARGET,foreignWalk);brain.remember(MemoryModuleType.PATH,foreignPath);
        field(EntityNavigation.class,"currentPath").set(navigation,foreignPath);
        survey.cancel(token,"stopped");assertFalse(survey.active());assertEquals("stopped",survey.completion(token).result());
        assertEquals(token,survey.completion(token).token());assertNull(survey.completion(stranger));
        assertSame(foreignPath,navigation.getCurrentPath());assertSame(foreignWalk,brain.getOptionalRegisteredMemory(MemoryModuleType.WALK_TARGET).orElseThrow());
        assertSame(foreignPath,brain.getOptionalRegisteredMemory(MemoryModuleType.PATH).orElseThrow());
        var fresh=new CityChiefSurvey(actor);assertFalse(fresh.active());assertNull(fresh.completion(token));
        var contact=new ResidentPublicContact(actor);var contactToken=UUID.randomUUID();
        field(ResidentPublicContact.class,"target").set(contact,new ResidentPublicContact.Target(allocate(net.minecraft.server.world.ServerWorld.class),UUID.randomUUID(),null,0,1,1,position,contactToken));
        field(ResidentPublicContact.class,"walk").set(contact,ownWalk);field(ResidentPublicContact.class,"path").set(contact,ownPath);
        brain.remember(MemoryModuleType.WALK_TARGET,ownWalk);brain.remember(MemoryModuleType.PATH,ownPath);field(EntityNavigation.class,"currentPath").set(navigation,ownPath);
        contact.cancel(stranger,"stopped");assertTrue(contact.active());assertNull(contact.completion(stranger));assertSame(ownPath,navigation.getCurrentPath());
        brain.remember(MemoryModuleType.WALK_TARGET,foreignWalk);brain.remember(MemoryModuleType.PATH,foreignPath);field(EntityNavigation.class,"currentPath").set(navigation,foreignPath);
        contact.cancel(contactToken,"stopped");assertFalse(contact.active());assertEquals("stopped",contact.completion(contactToken).result());
        assertNull(contact.completion(stranger));assertSame(foreignPath,navigation.getCurrentPath());
        assertSame(foreignWalk,brain.getOptionalRegisteredMemory(MemoryModuleType.WALK_TARGET).orElseThrow());
        assertSame(foreignPath,brain.getOptionalRegisteredMemory(MemoryModuleType.PATH).orElseThrow());
        assertFalse(new ResidentPublicContact(actor).active());assertNull(new ResidentPublicContact(actor).completion(contactToken));
    }
}
