package dev.zyzy.jev.city;

import net.minecraft.nbt.*;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class CityRegistryStateTest {
    @Test void keptPrivateSeedsSurviveReloadWhileTechnicalDeferralIsNotAChoice(){
        var plan=new ResidentFoodPlanState();plan.bind(new UUID(1,2));String facts="carrot1-potato1|pendingtrue|due2|hp1|starving";
        assertTrue(plan.needsPrivateSeedChoice(facts,10));plan.privateSeedChosen(facts,10);
        plan.result(10,"PRIVATE_SEED","KEEP_PRIVATE_RESERVE",false);
        assertFalse(plan.needsPrivateSeedChoice(facts,10000));
        var saved=ResidentFoodPlanState.fromNbt(plan.toNbt());assertFalse(saved.needsPrivateSeedChoice(facts,10001));
        assertTrue(saved.needsPrivateSeedChoice("potato1|pendingtrue|due2|hp1|starving",10001));
        saved.deferPrivateSeedChoice(10001);assertFalse(saved.needsPrivateSeedChoice("potato1|pendingtrue|due2|hp1|starving",10002));
        assertTrue(ResidentFoodPlanState.fromNbt(saved.toNbt()).needsPrivateSeedChoice("potato1|pendingtrue|due2|hp1|starving",10201));
        var legacy=plan.toNbt();legacy.remove("privateSeedFacts");legacy.remove("nextPrivateSeed");
        assertTrue(ResidentFoodPlanState.fromNbt(legacy).needsPrivateSeedChoice(facts,10001));
    }
    @Test void publicAddressMustBePublishedAndOwnWaitSurvivesOrdinaryReloadWithoutReplayingTravel(){
        var state=CityRegistryState.fromNbt(save(fixture()),null);var city=state.all().getFirst();
        assertNull(state.knownPublicPoint(resident));long epoch=state.knowledgeEpoch(city.id());
        var notice=state.publishPublicPoint(city.name(),100,true);assertEquals(1,notice.version());
        assertEquals(notice,state.knownPublicPoint(resident));assertNull(state.knownPublicPoint(UUID.randomUUID()));
        var before=save(state);assertEquals(notice,state.publishPublicPoint(city.name(),200,true));assertEquals(before,save(state));
        var joined=UUID.randomUUID();state.recruit(city.name(),joined,origin);assertEquals(notice,state.knownPublicPoint(joined));
        assertEquals(epoch,state.knowledgeEpoch(city.id()),"Address notice does not invalidate unrelated permissions");
        var restored=CityRegistryState.fromNbt(save(state),null);assertEquals(notice,restored.knownPublicPoint(resident));
        var withdrawn=restored.publishPublicPoint(city.name(),300,false);assertEquals(2,withdrawn.version());assertNull(restored.knownPublicPoint(resident));
        restored=CityRegistryState.fromNbt(save(restored),null);assertEquals(withdrawn,restored.publicPointNotice(city.id()));
        assertEquals(3,restored.publishPublicPoint(city.name(),400,true).version());
        var plan=new ResidentFoodPlanState();plan.bind(city.id());plan.selected(dev.zyzy.jev.ai.Action.REST,"food-original",1);
        assertTrue(plan.needsPublicContact("own-money-food-notice1",10));plan.contacted("own-money-food-notice1",10);
        plan.result(11,"PUBLIC_CONTACT","WAIT",false);assertEquals(0,plan.resultRevision());
        assertFalse(plan.needsPublicContact("own-money-food-notice1",10000));
        plan=ResidentFoodPlanState.fromNbt(plan.toNbt());assertEquals("REST",plan.view().goal());assertEquals(1,plan.view().revision());
        assertFalse(plan.needsPublicContact("own-money-food-notice1",10001));assertFalse(plan.needsReview("food-original",10001));
        assertTrue(plan.needsPublicContact("own-money-food-notice3",10001));plan.deferPublicContact(10001);
        assertFalse(plan.needsPublicContact("own-money-food-notice3",10002));assertTrue(plan.needsPublicContact("own-money-food-notice3",10202),"Technical defer is not a valid WAIT or a permanent refusal");
        plan.contacted("own-money-food-notice3",10202);plan.result(10204,"PUBLIC_CONTACT","arrived",false);
        assertFalse(ResidentFoodPlanState.fromNbt(plan.toNbt()).needsPublicContact("own-money-food-notice3",11000));
    }
    @Test void mixedCropPlotsShareThirtyTwoSlotsAndCannotBeReplacedByOtherPublicFacilities() {
        var s=fixture();var city=s.find("城邦");var types=CityRegistryState.CropType.values();
        for(int i=0;i<32;i++)s.registerCropPlot("城邦",origin.add(i-16,0,1),types[i%4],null);
        assertEquals(32,s.cropPlots(city.id()).size());assertEquals(8,s.find("城邦").carrotPlots().size());
        var potato=origin.add(-15,0,1);assertNull(s.carrotPlotOwner(potato));
        assertEquals(s.find("城邦"),s.cropPlotOwner(potato));
        var before=save(s);
        assertThrows(IllegalArgumentException.class,()->s.registerCropPlot("城邦",origin.add(0,0,2),CityRegistryState.CropType.WHEAT,null));
        assertThrows(IllegalArgumentException.class,()->s.registerCarrotPlot("城邦",potato));
        assertThrows(IllegalArgumentException.class,()->s.registerBarrel("城邦",potato));
        assertThrows(IllegalArgumentException.class,()->s.protect("城邦",new CityRegistryState.Area(-15,1,-15,1)));
        assertEquals(before,save(s));
        var restored=CityRegistryState.fromNbt(before,null);assertTrue(restored.writable());
        assertEquals(s.cropPlots(city.id()),restored.cropPlots(city.id()));assertEquals(before,save(restored));
        var mismatch=save(s);mismatch.getList("cities",10).getCompound(0).getList("carrotPlots",10).clear();
        assertLockedAndPreserved(mismatch);
    }
    @Test void malformedTypedMapKeepsRawSaveAndExposesNoPartialOwnershipOrEpoch() {
        var s=fixture();var city=s.find("城邦");s.registerCarrotPlot("城邦",origin.add(3,0,1));
        s.registerCropPlot("城邦",origin.add(4,0,1),CityRegistryState.CropType.POTATO,null);
        var broken=save(s);broken.getList("cities",10).getCompound(0).getList("cropPlots",10)
                .getCompound(1).putString("crop","rice");
        var loaded=CityRegistryState.fromNbt(broken,null);
        assertFalse(loaded.writable());assertEquals(broken,save(loaded));
        assertTrue(loaded.all().isEmpty());assertTrue(loaded.cropPlots(city.id()).isEmpty());
        assertNull(loaded.cropPlotOwner(origin.add(3,0,1)));assertNull(loaded.carrotPlotOwner(origin.add(3,0,1)));
        assertEquals(0,loaded.knowledgeEpoch(city.id()),"failed decode must not expose partially registered generation");
    }
    @Test void fourTypedPlotsRemainOwnedAcrossCivilChangesAndNormalCurrentMapReload() {
        var s=fixture();var city=s.find("城邦");long epoch=s.knowledgeEpoch(city.id());
        var carrot=origin.add(3,0,1);var potato=origin.add(4,0,1);
        var beetroot=origin.add(5,0,1);var wheat=origin.add(6,0,1);
        s.registerCarrotPlot("城邦",carrot);
        s.registerCropPlot("城邦",potato,CityRegistryState.CropType.POTATO,null);
        s.registerCropPlot("城邦",beetroot,CityRegistryState.CropType.BEETROOT,null);
        s.registerCropPlot("城邦",wheat,CityRegistryState.CropType.WHEAT,null);
        assertEquals(epoch+4,s.knowledgeEpoch(city.id()));
        assertEquals(java.util.List.of(carrot),s.find("城邦").carrotPlots());
        assertNull(s.carrotPlotOwner(potato));assertEquals(s.find("城邦"),s.cropPlotOwner(potato));
        assertEquals(CityRegistryState.CropType.WHEAT,s.cropPlot(city.id(),wheat).type());
        var before=s.cropPlots(city.id());
        assertThrows(UnsupportedOperationException.class,()->before.clear());
        var other=new UUID(40,41);s.recruit("城邦",other,origin);s.leader("城邦",other);
        s.foodEnabled("城邦",true);s.setFoodReplenishing("城邦",true);
        s.protect("城邦",new CityRegistryState.Area(-10,-10,-9,-9));s.died(other);
        assertEquals(before,s.cropPlots(city.id()));
        var restored=CityRegistryState.fromNbt(save(s),null);
        assertTrue(restored.writable());assertFalse(restored.isDirty());
        assertEquals(before,restored.cropPlots(city.id()));
        assertEquals(s.find("城邦"),restored.find("城邦"));
        assertEquals(0,restored.knowledgeEpoch(city.id()),"ephemeral knowledge epochs start at this boot");
        var independent=fixture();assertTrue(independent.cropPlots(independent.find("城邦").id()).isEmpty());
    }
    @Test void oldCurrentMapCarrotPlotsMigrateToTypedRegistryWithoutChangingLegacyMeaning() {
        var original=fixture();var carrot=origin.add(3,0,1);original.registerCarrotPlot("城邦",carrot);
        var old=save(original);old.putInt("schema",4);
        old.getList("cities",10).getCompound(0).remove("cropPlots");
        var migrated=CityRegistryState.fromNbt(old,null);
        assertTrue(migrated.writable());assertTrue(migrated.isDirty());
        assertEquals(original.find("城邦"),migrated.find("城邦"));
        assertEquals(java.util.List.of(carrot),migrated.find("城邦").carrotPlots());
        var saved=save(migrated);assertEquals(5,saved.getInt("schema"));
        var plots=saved.getList("cities",10).getCompound(0).getList("cropPlots",10);
        assertEquals(1,plots.size());assertEquals("carrot",plots.getCompound(0).getString("crop"));
        assertEquals(carrot.asLong(),plots.getCompound(0).getLong("pos"));
        var restored=CityRegistryState.fromNbt(saved,null);
        assertTrue(restored.writable());assertFalse(restored.isDirty());assertEquals(saved,save(restored));
    }
    @Test void offOnAndLeaderRoundTripsInvalidateKnowledgeWithoutResettingFoodAssets() {
        var s=fixture();var city=s.find("城邦");long initial=s.knowledgeEpoch(city.id());
        s.foodEnabled("城邦",true);s.foodEnabled("城邦",false);
        assertEquals(initial+2,s.knowledgeEpoch(city.id()));
        var before=s.find("城邦");var other=new UUID(700,701);s.recruit("城邦",other,origin);
        var leader=s.find("城邦").leader();
        s.leader("城邦",other);s.leader("城邦",leader);
        assertEquals(initial+4,s.knowledgeEpoch(city.id()));
        assertEquals(before.barrels(),s.find("城邦").barrels());
        s.setFoodReplenishing("城邦",true);
        assertEquals(initial+4,s.knowledgeEpoch(city.id()));
        var restored=CityRegistryState.fromNbt(save(s),null);
        assertEquals(0,restored.knowledgeEpoch(city.id()));
        assertEquals(s.find("城邦"),restored.find("城邦"));
    }
    @Test void schemaTwoMigrationPreservesIdentityAndFoodEnabledButAddsNoInventedAssets() {
        var before=fixture();before.foodEnabled("城邦",true);
        var n=save(before);n.putInt("schema",2);
        var city=n.getList("cities",10).getCompound(0);city.remove("carrotPlots");city.remove("foodReplenishing");
        var migrated=CityRegistryState.fromNbt(n,null);
        assertTrue(migrated.writable());assertTrue(migrated.isDirty());
        assertEquals(before.find("城邦"),migrated.find("城邦"));
        assertTrue(migrated.find("城邦").carrotPlots().isEmpty());assertFalse(migrated.find("城邦").foodReplenishing());
        assertEquals(5,save(migrated).getInt("schema"));
        var restored=CityRegistryState.fromNbt(save(migrated),null);
        assertFalse(restored.isDirty());assertEquals(migrated.find("城邦"),restored.find("城邦"));
    }
    @Test void plotsAndReplenishingSurviveAllExistingCityUpdatesAndRoundTrip() {
        var s=fixture();var mutable=new BlockPos.Mutable(3,100,1);var plot=mutable.toImmutable();
        s.registerCarrotPlot("城邦",mutable);mutable.set(20,100,20);
        s.setFoodReplenishing("城邦",true);s.foodEnabled("城邦",true);
        s.registerBarrel("城邦",origin.add(4,0,0));
        var other=new UUID(10,11);s.recruit("城邦",other,origin);s.leader("城邦",other);
        s.protect("城邦",new CityRegistryState.Area(-10,-10,-9,-9));s.died(other);
        assertEquals(java.util.List.of(plot),s.find("城邦").carrotPlots());
        assertTrue(s.find("城邦").foodReplenishing());assertTrue(s.find("城邦").foodEnabled());
        assertThrows(UnsupportedOperationException.class,()->s.find("城邦").carrotPlots().clear());
        var restored=CityRegistryState.fromNbt(save(s),null);
        assertTrue(restored.writable());assertFalse(restored.isDirty());assertEquals(s.find("城邦"),restored.find("城邦"));
        assertEquals(restored.find("城邦"),restored.carrotPlotOwner(plot));
        s.setDirty(false);s.setFoodReplenishing("城邦",true);assertFalse(s.isDirty());
        s.setFoodReplenishing("城邦",false);assertTrue(s.isDirty());
    }
    @Test void plotOwnershipProtectionAndCapacityRejectWithoutEviction() {
        var s=fixture();var plot=origin.add(1,0,1);s.registerCarrotPlot("城邦",plot);
        s.create("other",origin.add(100,0,0),32,"plains",false);
        var before=save(s);
        assertThrows(IllegalArgumentException.class,()->s.registerCarrotPlot("城邦",plot));
        assertThrows(IllegalArgumentException.class,()->s.registerCarrotPlot("other",plot));
        assertThrows(IllegalArgumentException.class,()->s.registerCarrotPlot("城邦",origin.add(33,0,0)));
        assertThrows(IllegalArgumentException.class,()->s.registerCarrotPlot("城邦",new BlockPos(11,100,11)));
        assertThrows(IllegalArgumentException.class,()->s.registerCarrotPlot("城邦",barrel));
        assertThrows(IllegalArgumentException.class,()->s.registerBarrel("城邦",plot));
        assertThrows(IllegalArgumentException.class,()->s.protect("城邦",new CityRegistryState.Area(1,1,1,1)));
        assertEquals(before,save(s));
        for(int i=2;i<=CityRegistryState.MAX_CARROT_PLOTS;i++)s.registerCarrotPlot("城邦",origin.add(i,0,1));
        before=save(s);assertThrows(IllegalArgumentException.class,()->s.registerCarrotPlot("城邦",origin.add(0,0,2)));
        assertEquals(before,save(s));assertEquals(CityRegistryState.MAX_CARROT_PLOTS,s.find("城邦").carrotPlots().size());
        var restored=CityRegistryState.fromNbt(before,null);
        assertTrue(restored.writable());assertEquals(s.find("城邦"),restored.find("城邦"));
    }
    @Test void schemaThreeMigrationPreservesPlotsFlagsAndItsOriginalEightPlotLimit() {
        var s=fixture();s.foodEnabled("城邦",true);s.setFoodReplenishing("城邦",true);
        for(int i=1;i<=8;i++)s.registerCarrotPlot("城邦",origin.add(i,0,1));
        var n=save(s);n.putInt("schema",3);
        var migrated=CityRegistryState.fromNbt(n,null);
        assertTrue(migrated.writable());assertTrue(migrated.isDirty());
        assertEquals(s.find("城邦"),migrated.find("城邦"));assertEquals(5,save(migrated).getInt("schema"));
        var extra=new NbtCompound();extra.putLong("pos",origin.add(9,0,1).asLong());
        n.getList("cities",10).getCompound(0).getList("carrotPlots",10).add(extra);
        assertLockedAndPreserved(n);
    }
    @Test void malformedSchemaThreeAssetsAndFlagsLockAndPreserveRawData() {
        var s=fixture();s.registerCarrotPlot("城邦",origin.add(3,0,1));
        var data=save(s);data.getList("cities",10).getCompound(0).remove("carrotPlots");assertLockedAndPreserved(data);
        data=save(s);data.getList("cities",10).getCompound(0).putByte("foodReplenishing",(byte)2);assertLockedAndPreserved(data);
        data=save(s);var plots=data.getList("cities",10).getCompound(0).getList("carrotPlots",10);
        plots.add(plots.getCompound(0).copy());assertLockedAndPreserved(data);
        data=save(s);data.getList("cities",10).getCompound(0).getList("carrotPlots",10).getCompound(0)
                .putLong("pos",barrel.asLong());assertLockedAndPreserved(data);
        data=save(s);data.getList("cities",10).getCompound(0).getList("carrotPlots",10).getCompound(0)
                .putLong("pos",new BlockPos(11,100,11).asLong());assertLockedAndPreserved(data);
        var locked=CityRegistryState.fromNbt(data,null);
        assertThrows(IllegalStateException.class,()->locked.registerCarrotPlot("城邦",origin));
        assertThrows(IllegalStateException.class,()->locked.setFoodReplenishing("城邦",true));
    }
    @Test void foodPathBudgetIsSharedWithinMapTickAndIndependentAcrossMaps() {
        var a=new CityRegistryState();var b=new CityRegistryState();
        for(int i=0;i<16;i++)assertTrue(a.claimFoodPathTest(100));
        assertFalse(a.claimFoodPathTest(100));assertTrue(b.claimFoodPathTest(100));assertTrue(a.claimFoodPathTest(101));
    }
    @Test void repeatedWorldTickCannotAdvanceFoodTwiceAndIndependentMapsKeepOwnClock() {
        var a=new CityRegistryState();var b=new CityRegistryState();
        assertTrue(a.claimFoodTick(24000));assertFalse(a.claimFoodTick(24000));
        assertTrue(b.claimFoodTick(24000));assertTrue(a.claimFoodTick(24020));assertFalse(a.claimFoodTick(24020));
    }
    @Test void schemaOneMigrationPreservesAssetsAndDefaultsFoodToOff() {
        var before=fixture();var n=save(before);n.putInt("schema",1);
        n.getList("cities",10).getCompound(0).remove("foodEnabled");
        var migrated=CityRegistryState.fromNbt(n,null);assertTrue(migrated.writable());assertTrue(migrated.isDirty());
        assertEquals(before.find("城邦"),migrated.find("城邦"));assertFalse(migrated.find("城邦").foodEnabled());
        migrated.foodEnabled("城邦",true);var restored=CityRegistryState.fromNbt(save(migrated),null);
        assertTrue(restored.find("城邦").foodEnabled());assertEquals(before.find("城邦").id(),restored.find("城邦").id());
        assertEquals(before.find("城邦").barrels(),restored.find("城邦").barrels());
    }
    @Test void unreadableFileIsLockedAndNeverOverwritten(@org.junit.jupiter.api.io.TempDir java.nio.file.Path directory)
            throws java.io.IOException {
        var file = directory.resolve("jev_cities_v1.dat");
        byte[] corrupt = {31, -117, 0, 0, 1}; java.nio.file.Files.write(file, corrupt);
        var manager = new net.minecraft.world.PersistentStateManager(directory.toFile(), null, null);
        var state = CityRegistryState.get(manager, file);
        assertFalse(state.writable()); assertEquals("registry-locked:unreadable-file", state.diagnostic());
        assertSame(state, CityRegistryState.get(manager, file));
        assertThrows(IllegalStateException.class, () -> state.create("replacement", new BlockPos(0,100,0),32,"plains",false));
        state.markDirty(); manager.save(); assertArrayEquals(corrupt, java.nio.file.Files.readAllBytes(file));
        var otherDirectory = directory.resolve("other"); java.nio.file.Files.createDirectories(otherDirectory);
        var other = new net.minecraft.world.PersistentStateManager(otherDirectory.toFile(), null, null);
        assertTrue(CityRegistryState.get(other, otherDirectory.resolve("jev_cities_v1.dat")).writable());
    }
    private final UUID resident = new UUID(1, 2);
    private final BlockPos origin = new BlockPos(0, 100, 0), barrel = origin.add(2, 0, 0);
    private CityRegistryState fixture() {
        var s = new CityRegistryState(); s.create("城邦", origin, 32, "taiga", false);
        s.recruit("城邦", resident, origin); s.leader("城邦", resident); s.registerBarrel("城邦", barrel);
        s.protect("城邦", new CityRegistryState.Area(10, 10, 12, 12)); return s;
    }
    private NbtCompound save(CityRegistryState s) { return s.writeNbt(new NbtCompound(), null); }
    @Test void roundTripPreservesCivilIdentityAndAllPermissions() {
        var before = fixture(); var restored = CityRegistryState.fromNbt(save(before), null);
        assertTrue(restored.writable()); assertFalse(restored.isDirty());
        assertEquals(before.find("城邦"), restored.find("城邦"));
        assertFalse(restored.find("城邦").allowsEdit(new BlockPos(11, 20, 11)));
        assertTrue(restored.find("城邦").allowsEdit(new BlockPos(-32, 20, -32)));
        assertFalse(restored.find("城邦").allowsEdit(new BlockPos(-33, 20, -32)));
        assertThrows(UnsupportedOperationException.class, () -> restored.find("城邦").residents().clear());
    }
    @Test void deathDoesNotDestroyPublicAssetsOrCivilIdentity() {
        var s = fixture(); UUID cityId = s.find("城邦").id(); s.died(resident);
        assertEquals(cityId, s.find("城邦").id()); assertNull(s.find("城邦").leader());
        assertEquals(0, s.find("城邦").living()); assertEquals(1, s.find("城邦").residents().size());
        assertEquals(java.util.List.of(barrel), s.find("城邦").barrels());
        s.setDirty(false); s.died(resident); assertFalse(s.isDirty());
        var restored = CityRegistryState.fromNbt(save(s), null);
        assertEquals(s.find("城邦"), restored.find("城邦"));
        assertThrows(IllegalArgumentException.class, () -> restored.leader("城邦", resident));
    }
    @Test void noSharedMutableStateBetweenIndependentMapInstances() {
        var a = fixture(); var b = new CityRegistryState();
        assertNull(b.find("城邦")); assertNull(b.residentOwner(resident));
        b.create("城邦", origin, 32, "desert", false); b.recruit("城邦", resident, origin);
        a.died(resident);
        assertEquals(1, b.find("城邦").living()); assertEquals("desert", b.find("城邦").style());
        assertNotEquals(a.find("城邦").id(), b.find("城邦").id());
    }
    @Test void ownershipAndPermissionRejectWithoutMutating() {
        var s = fixture(); var before = save(s);
        assertThrows(IllegalArgumentException.class, () -> s.recruit("城邦", resident, origin));
        assertThrows(IllegalArgumentException.class, () -> s.recruit("城邦", UUID.randomUUID(), origin.add(33, 0, 0)));
        assertThrows(IllegalArgumentException.class, () -> s.registerBarrel("城邦", barrel));
        assertThrows(IllegalArgumentException.class, () -> s.registerBarrel("城邦", new BlockPos(11, 100, 11)));
        assertThrows(IllegalArgumentException.class, () -> s.protect("城邦", new CityRegistryState.Area(0, 0, 3, 3)));
        assertThrows(IllegalArgumentException.class, () -> s.create("other", origin.add(64, 0, 0), 32, "plains", false));
        assertEquals(before, save(s));
        s.create("other", origin.add(65, 0, 0), 32, "plains", false);
        assertThrows(IllegalArgumentException.class, () -> s.recruit("other", resident, origin.add(65, 0, 0)));
    }
    @Test void capacitiesDoNotEvictExistingAssets() {
        var s = new CityRegistryState();
        for (int i = 0; i < CityRegistryState.MAX_CITIES; i++) s.create("c"+i, origin.add(i*300,0,0), 32, "plains", false);
        assertThrows(IllegalArgumentException.class, () -> s.create("overflow", origin.add(5000,0,0),32,"plains",false));
        for (int i = 0; i < CityRegistryState.MAX_RESIDENTS; i++) s.recruit("c0", new UUID(0,i), origin);
        assertThrows(IllegalArgumentException.class, () -> s.recruit("c0",resident,origin));
        for (int i = 0; i < CityRegistryState.MAX_BARRELS; i++) s.registerBarrel("c0",origin.add(i,0,0));
        assertThrows(IllegalArgumentException.class, () -> s.registerBarrel("c0",origin.add(9,0,0)));
        assertEquals(128, s.find("c0").living()); assertEquals(8, s.find("c0").barrels().size());
    }
    private void assertLockedAndPreserved(NbtCompound data) {
        var s = CityRegistryState.fromNbt(data, null);
        assertFalse(s.writable()); assertFalse(s.isDirty()); assertTrue(s.diagnostic().startsWith("registry-locked:"));
        assertThrows(IllegalStateException.class, () -> s.create("replacement",origin,32,"plains",false));
        assertEquals(data, save(s));
    }
    @Test void unsupportedSchemaAndWrongTypesPreserveTheOriginalRatherThanReset() {
        NbtCompound data=save(fixture()); data.putInt("schema",99); assertLockedAndPreserved(data);
        data=save(fixture()); data.putLong("schema",1); assertLockedAndPreserved(data);
        data=save(fixture()); data.remove("schema"); assertLockedAndPreserved(data);
        data=save(fixture()); data.putString("cities","invalid"); assertLockedAndPreserved(data);
        data=save(fixture()); var wrong=new NbtList(); wrong.add(NbtString.of("not-a-city"));
        data.put("cities",wrong); assertLockedAndPreserved(data);
    }
    @Test void duplicateOrBrokenNestedAssetsAreNotSilentlyDropped() {
        NbtCompound data=save(fixture()); var city=data.getList("cities",10).getCompound(0);
        var residents=city.getList("residents",10); residents.add(residents.getCompound(0).copy()); assertLockedAndPreserved(data);
        data=save(fixture()); city=data.getList("cities",10).getCompound(0);
        city.getList("residents",10).getCompound(0).putByte("alive",(byte)2); assertLockedAndPreserved(data);
        data=save(fixture()); city=data.getList("cities",10).getCompound(0);
        var barrels=city.getList("barrels",10); barrels.add(barrels.getCompound(0).copy()); assertLockedAndPreserved(data);
        data=save(fixture()); data.getList("cities",10).getCompound(0).putString("id","private-invalid-value");
        var s=CityRegistryState.fromNbt(data,null); assertLockedAndPreserved(data);
        assertFalse(s.diagnostic().contains("private-invalid-value"));
    }
}
