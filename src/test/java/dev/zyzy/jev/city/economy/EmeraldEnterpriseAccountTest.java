package dev.zyzy.jev.city.economy;

import java.util.*;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class EmeraldEnterpriseAccountTest {
    private void run(String name) throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldEnterpriseAccountChecks",name);
    }
    @Test void foundingRightClaimsNothingUntilSuccessfulRegistrationAndIsConsumedOnce() throws Throwable { run("foundingRightClaimsNothingUntilSuccessfulRegistrationAndIsConsumedOnce"); }
    @Test void firstOpeningSurvivesSaveAndAdministrativeOffRevokesWithoutInventingStop() throws Throwable { run("firstOpeningSurvivesSaveAndAdministrativeOffRevokesWithoutInventingStop"); }
    @Test void revokedFoundingRightsReleaseCooldownButLateRevokeKeepsRealEnterpriseState() throws Throwable { run("revokedFoundingRightsReleaseCooldownButLateRevokeKeepsRealEnterpriseState"); }
    @Test void enterprisePrincipalAndFacilitySurviveNormalNbtAndOldAccountsRemain() throws Throwable { run("enterprisePrincipalAndFacilitySurviveNormalNbtAndOldAccountsRemain"); }
    @Test void actualBarrelHasOneCashCustodyAcrossAllThreeRoles() throws Throwable { run("actualBarrelHasOneCashCustodyAcrossAllThreeRoles"); }
    @Test void failedEnterpriseInstallLeavesNoClaimAndNoTreasuryCorruption() throws Throwable { run("failedEnterpriseInstallLeavesNoClaimAndNoTreasuryCorruption"); }
    @Test void capitalDoesNotBecomeOperatingProfitAndSettledEventsDeduplicate() throws Throwable { run("capitalDoesNotBecomeOperatingProfitAndSettledEventsDeduplicate"); }
    @Test void facilityClaimsAndAuthorityVersionsCannotBeOverwritten() throws Throwable { run("facilityClaimsAndAuthorityVersionsCannotBeOverwritten"); }
    @Test void voluntaryOwnerStopCanReopenButAdministrativeOffRevokesEvenWhenAlreadyStopped() throws Throwable { run("voluntaryOwnerStopCanReopenButAdministrativeOffRevokesEvenWhenAlreadyStopped"); }
    @Test void malformedEnterpriseDataIsPreservedAndCannotBecomeEmptyBusiness() throws Throwable { run("malformedEnterpriseDataIsPreservedAndCannotBecomeEmptyBusiness"); }
    @Test void publicRegistrationCannotTakeAlreadyRegisteredEnterpriseFacilities() throws Throwable { run("publicRegistrationCannotTakeAlreadyRegisteredEnterpriseFacilities"); }
    @Test void stockWithdrawalIsPhysicalOnlyAndNormalReloadKeepsItsDeduplication() throws Throwable { run("stockWithdrawalIsPhysicalOnlyAndNormalReloadKeepsItsDeduplication"); }
    @Test void schemaOneBusinessUpgradesWithoutChangingOldStatisticsOrReceipts() throws Throwable { run("schemaOneBusinessUpgradesWithoutChangingOldStatisticsOrReceipts"); }
    @Test void seedContributionAndOwnerWithdrawalNetOnlyRealFoodAndDeduplicateOnReload() throws Throwable { run("seedContributionAndOwnerWithdrawalNetOnlyRealFoodAndDeduplicateOnReload"); }
    @Test void schemaTwoContributionHistoryStaysUnknownAndMalformedNewCounterIsPreserved() throws Throwable { run("schemaTwoContributionHistoryStaysUnknownAndMalformedNewCounterIsPreserved"); }
    @Test void fieldRectangleKeepsCanonicalImmutableOrderForReversedEndpoints() throws Throwable { run("fieldRectangleKeepsCanonicalImmutableOrderForReversedEndpoints"); }
    @Test void fieldSizeHeightAndAbnormalCoordinatesAreRejectedBeforeEnumeration() throws Throwable { run("fieldSizeHeightAndAbnormalCoordinatesAreRejectedBeforeEnumeration"); }
    @Test void explicitFieldRequiresEachActualCarrotAndItsFarmland() throws Throwable { run("explicitFieldRequiresEachActualCarrotAndItsFarmland"); }
    @Test void newFieldAccountRefusalPreservesOldClaimsAndNormalMultiPlotNbt() throws Throwable { run("newFieldAccountRefusalPreservesOldClaimsAndNormalMultiPlotNbt"); }
}

class EmeraldEnterpriseAccountChecks {
    static void initializeRegistries() { SharedConstants.createGameVersion(); Bootstrap.initialize(); }
    private static final UUID SCOPE=new UUID(1,2), CITY=new UUID(3,4), OWNER=new UUID(5,6), ENTERPRISE=new UUID(7,8);
    private static final BlockPos BARREL=new BlockPos(2,-60,0), STATION=new BlockPos(4,-60,0), CROP=new BlockPos(6,-60,0);
    void revokedFoundingRightsReleaseCooldownButLateRevokeKeepsRealEnterpriseState(){
        var state=new EmeraldEnterpriseState(SCOPE);var brain=new EmeraldEnterpriseBrainState();var review=new EmeraldEnterpriseReview();
        var facts=Map.<String,Object>of("enterprise","not-created");
        for(int i=0;i<129;i++){
            var right=new EmeraldEnterpriseState.FoundingAuthorization(UUID.randomUUID(),CITY,OWNER,BARREL,STATION,List.of(CROP),1);
            state.authorizeFounding(right);brain.defer(right.id(),1200);review.pause(right.id(),1,100,facts,EmeraldEnterpriseService.FOUND_CHOICES);
            assertTrue(EmeraldEnterpriseService.revokeFounding(state,brain,review,right.id()));
            assertEquals(0,brain.next(right.id()));assertTrue(review.due(right.id(),1,200,facts,EmeraldEnterpriseService.FOUND_CHOICES));
        }
        brain=EmeraldEnterpriseBrainState.fromNbt(brain.writeNbt(new NbtCompound(),null),null);
        brain.defer(ENTERPRISE,1200);for(int i=0;i<127;i++)assertTrue(brain.deferIfCapacity(UUID.randomUUID(),1200));
        assertFalse(brain.deferIfCapacity(UUID.randomUUID(),1200));
        assertTrue(brain.deferIfCapacity(ENTERPRISE,2400));
        var right=new EmeraldEnterpriseState.FoundingAuthorization(ENTERPRISE,CITY,OWNER,BARREL,STATION,List.of(CROP),1);
        state.authorizeFounding(right);state.found(right,brain,()->"installed");
        review.pause(ENTERPRISE,1,100,facts,EmeraldEnterpriseService.FIRST_OPEN_CHOICES);
        assertFalse(EmeraldEnterpriseService.revokeFounding(state,brain,review,ENTERPRISE));
        assertEquals(2400,brain.next(ENTERPRISE));
        assertTrue(brain.mayFirstOpen(state.get(ENTERPRISE),OWNER));assertFalse(review.due(ENTERPRISE,1,200,facts,EmeraldEnterpriseService.FIRST_OPEN_CHOICES));
    }
    void foundingRightClaimsNothingUntilSuccessfulRegistrationAndIsConsumedOnce(){
        var state=new EmeraldEnterpriseState(SCOPE);var brain=new EmeraldEnterpriseBrainState();
        var right=new EmeraldEnterpriseState.FoundingAuthorization(ENTERPRISE,CITY,OWNER,BARREL,STATION,List.of(CROP),1);
        state.authorizeFounding(right);
        assertTrue(state.all().isEmpty());assertNull(state.facilityOwner(BARREL));
        assertThrows(IllegalStateException.class,()->state.found(right,brain,()->{throw new IllegalStateException("account-refused");}));
        assertTrue(state.all().isEmpty());assertNull(state.facilityOwner(CROP));assertEquals(List.of(right),state.foundingAuthorizations());
        var accounts=new EmeraldAccountRegistryState(SCOPE);
        var account=EmeraldAccountRegistryState.Account.enterprise(CITY,ENTERPRISE,BARREL,null);
        state.found(right,brain,()->accounts.register(account));
        var created=state.get(ENTERPRISE);assertFalse(created.enabled());assertEquals(1,created.version());
        assertEquals(OWNER,created.ownerId());assertEquals(OWNER,created.operatorId());assertEquals(account,accounts.enterprise(ENTERPRISE));
        assertEquals(EmeraldEnterpriseState.Stats.empty(),state.stats(ENTERPRISE));
        assertTrue(state.foundingAuthorizations().isEmpty());assertTrue(brain.mayFirstOpen(created,OWNER));assertFalse(brain.mayOwnerReopen(created,OWNER));
        assertThrows(IllegalArgumentException.class,()->state.found(right,brain,()->accounts.register(account)));
        assertEquals(1,state.all().size());
    }
    void firstOpeningSurvivesSaveAndAdministrativeOffRevokesWithoutInventingStop(){
        var state=new EmeraldEnterpriseState(SCOPE);var brain=new EmeraldEnterpriseBrainState();
        var right=new EmeraldEnterpriseState.FoundingAuthorization(ENTERPRISE,CITY,OWNER,BARREL,STATION,List.of(CROP),1);
        state.authorizeFounding(right);state=EmeraldEnterpriseState.fromNbt(save(state),null);
        assertEquals(List.of(right),state.foundingAuthorizations());assertTrue(state.all().isEmpty());
        state.found(right,brain,()->"account-installed");
        state=EmeraldEnterpriseState.fromNbt(save(state),null);brain=EmeraldEnterpriseBrainState.fromNbt(brain.writeNbt(new NbtCompound(),null),null);
        var created=state.get(ENTERPRISE);assertTrue(brain.mayFirstOpen(created,OWNER));assertFalse(brain.mayOwnerReopen(created,OWNER));
        var opened=EmeraldEnterpriseService.openFounded(state,brain,created,OWNER,true);
        assertTrue(opened.enabled());assertEquals(2,opened.version());assertTrue(brain.employment(ENTERPRISE));assertFalse(brain.inquiries(ENTERPRISE));
        assertFalse(brain.mayFirstOpen(created,OWNER));assertNull(brain.plan(ENTERPRISE));assertEquals(EmeraldEnterpriseState.Stats.empty(),state.stats(ENTERPRISE));
        var stopped=EmeraldEnterpriseService.stopVoluntarily(state,brain,opened,OWNER);
        assertTrue(brain.mayOwnerReopen(stopped,OWNER));assertFalse(brain.mayFirstOpen(stopped,OWNER));
        EmeraldEnterpriseService.administrativeEnabled(state,brain,stopped,false);assertFalse(brain.mayOwnerReopen(stopped,OWNER));
        var another=new EmeraldEnterpriseState(SCOPE);var freshBrain=new EmeraldEnterpriseBrainState();
        another.authorizeFounding(right);another.found(right,freshBrain,()->"account-installed");
        var fresh=another.get(ENTERPRISE);EmeraldEnterpriseService.administrativeEnabled(another,freshBrain,fresh,false);
        assertEquals(1,fresh.version());assertFalse(freshBrain.mayFirstOpen(fresh,OWNER));
        assertThrows(IllegalArgumentException.class,()->EmeraldEnterpriseService.openFounded(another,freshBrain,fresh,OWNER,false));
        var legacy=save(another);legacy.putInt("schema",3);legacy.remove("founding");
        assertTrue(EmeraldEnterpriseState.fromNbt(legacy,null).writable());
        var invalid=save(another);invalid.getList("enterprises",10).getCompound(0).getLongArray("stats")[10]=-2;
        assertFalse(EmeraldEnterpriseState.fromNbt(invalid,null).writable());
    }
    private EmeraldEnterpriseState.Enterprise enterprise() {
        return new EmeraldEnterpriseState.Enterprise(ENTERPRISE,CITY,OWNER,OWNER,BARREL,STATION,List.of(CROP),true,1);
    }
    void voluntaryOwnerStopCanReopenButAdministrativeOffRevokesEvenWhenAlreadyStopped(){
        var state=new EmeraldEnterpriseState(SCOPE);state.register(enterprise());var brain=new EmeraldEnterpriseBrainState();var job=UUID.randomUUID();
        brain.employment(ENTERPRISE,true);brain.inquiries(ENTERPRISE,true);brain.paidJob(job);
        state.recordBusiness(ENTERPRISE,UUID.randomUUID(),EmeraldEnterpriseState.Flow.CAPITAL_IN,6);
        var stats=state.stats(ENTERPRISE);assertFalse(brain.mayOwnerReopen(enterprise(),OWNER));
        assertThrows(IllegalArgumentException.class,()->EmeraldEnterpriseService.reopenStopped(state,brain,enterprise(),OWNER));
        var stopped=EmeraldEnterpriseService.stopVoluntarily(state,brain,enterprise(),OWNER);
        assertFalse(stopped.enabled());assertEquals(2,stopped.version());assertTrue(brain.mayOwnerReopen(stopped,OWNER));
        assertFalse(brain.mayOwnerReopen(stopped,UUID.randomUUID()));
        var saved=save(state);var restored=EmeraldEnterpriseState.fromNbt(saved,null);
        var restoredBrain=EmeraldEnterpriseBrainState.fromNbt(brain.writeNbt(new NbtCompound(),null),null);
        assertTrue(restoredBrain.mayOwnerReopen(restored.get(ENTERPRISE),OWNER));
        var sameStopped=EmeraldEnterpriseService.administrativeEnabled(restored,restoredBrain,stopped,false);
        assertEquals(stopped,sameStopped);assertEquals(saved,save(restored));assertFalse(restoredBrain.mayOwnerReopen(stopped,OWNER));
        assertThrows(IllegalArgumentException.class,()->EmeraldEnterpriseService.reopenStopped(restored,restoredBrain,stopped,OWNER),"A reply captured before idempotent admin off has no remaining permission");
        var explicitlyOpened=EmeraldEnterpriseService.administrativeEnabled(restored,restoredBrain,stopped,true);
        assertTrue(explicitlyOpened.enabled());assertEquals(3,explicitlyOpened.version());assertFalse(restoredBrain.mayOwnerReopen(explicitlyOpened,OWNER));
        var nextStop=EmeraldEnterpriseService.stopVoluntarily(restored,restoredBrain,explicitlyOpened,OWNER);
        assertEquals(4,nextStop.version());
        var reopened=EmeraldEnterpriseService.reopenStopped(restored,restoredBrain,nextStop,OWNER);
        assertTrue(reopened.enabled());assertEquals(5,reopened.version());assertFalse(restoredBrain.mayOwnerReopen(nextStop,OWNER));
        assertThrows(IllegalArgumentException.class,()->EmeraldEnterpriseService.reopenStopped(restored,restoredBrain,nextStop,OWNER));
        assertEquals(stats,restored.stats(ENTERPRISE));assertEquals(ENTERPRISE,restored.facilityOwner(BARREL));assertEquals(ENTERPRISE,restored.facilityOwner(CROP));
        assertTrue(restoredBrain.employment(ENTERPRISE));assertTrue(restoredBrain.inquiries(ENTERPRISE));assertTrue(restoredBrain.paid(job));
        var finalState=EmeraldEnterpriseState.fromNbt(save(restored),null);var finalBrain=EmeraldEnterpriseBrainState.fromNbt(restoredBrain.writeNbt(new NbtCompound(),null),null);
        assertEquals(reopened,finalState.get(ENTERPRISE));assertFalse(finalBrain.mayOwnerReopen(nextStop,OWNER));
    }
    void fieldRectangleKeepsCanonicalImmutableOrderForReversedEndpoints(){
        var from=new BlockPos(3,64,5);var to=new BlockPos(4,64,7);
        var expected=List.of(new BlockPos(3,64,5),new BlockPos(3,64,6),new BlockPos(3,64,7),
                new BlockPos(4,64,5),new BlockPos(4,64,6),new BlockPos(4,64,7));
        assertEquals(expected,EmeraldEnterpriseState.fieldCrops(from,to));
        assertEquals(expected,EmeraldEnterpriseState.fieldCrops(to,from));
        assertEquals(List.of(from),EmeraldEnterpriseState.fieldCrops(from,from));
        var mutable=from.mutableCopy();var crops=EmeraldEnterpriseState.fieldCrops(mutable,to);mutable.set(99,65,99);
        assertEquals(expected,crops);assertThrows(UnsupportedOperationException.class,()->crops.clear());
    }
    void fieldSizeHeightAndAbnormalCoordinatesAreRejectedBeforeEnumeration(){
        assertEquals(32,EmeraldEnterpriseState.fieldCrops(new BlockPos(0,64,0),new BlockPos(31,64,0)).size());
        assertEquals(32,EmeraldEnterpriseState.fieldCrops(new BlockPos(3,64,7),new BlockPos(0,64,0)).size());
        assertThrows(IllegalArgumentException.class,()->EmeraldEnterpriseState.fieldCrops(new BlockPos(0,64,0),new BlockPos(32,64,0)));
        assertThrows(IllegalArgumentException.class,()->EmeraldEnterpriseState.fieldCrops(new BlockPos(0,64,0),new BlockPos(5,64,5)));
        assertThrows(IllegalArgumentException.class,()->EmeraldEnterpriseState.fieldCrops(BlockPos.ORIGIN,new BlockPos(0,1,0)));
        assertThrows(IllegalArgumentException.class,()->EmeraldEnterpriseState.fieldCrops(new BlockPos(Integer.MIN_VALUE,64,Integer.MIN_VALUE),new BlockPos(Integer.MAX_VALUE,64,Integer.MAX_VALUE)));
        for(var bad:List.of(new BlockPos(Integer.MAX_VALUE,64,0),new BlockPos(0,Integer.MIN_VALUE,0),new BlockPos(30_000_000,64,0),new BlockPos(0,20_000_000,0)))
            assertThrows(IllegalArgumentException.class,()->EmeraldEnterpriseState.fieldCrops(bad,bad));
        assertEquals(List.of(new BlockPos(-30_000_000,64,-30_000_000)),EmeraldEnterpriseState.fieldCrops(new BlockPos(-30_000_000,64,-30_000_000),new BlockPos(-30_000_000,64,-30_000_000)));
    }
    void explicitFieldRequiresEachActualCarrotAndItsFarmland(){
        var crops=EmeraldEnterpriseState.fieldCrops(new BlockPos(0,64,0),new BlockPos(1,64,0));
        var blocks=new HashMap<BlockPos,net.minecraft.block.BlockState>();
        for(var crop:crops){blocks.put(crop,net.minecraft.block.Blocks.CARROTS.getDefaultState());blocks.put(crop.down(),net.minecraft.block.Blocks.FARMLAND.getDefaultState());}
        var view=new net.minecraft.world.BlockView(){
            public net.minecraft.block.entity.BlockEntity getBlockEntity(BlockPos pos){return null;}
            public net.minecraft.block.BlockState getBlockState(BlockPos pos){return blocks.getOrDefault(pos,net.minecraft.block.Blocks.AIR.getDefaultState());}
            public net.minecraft.fluid.FluidState getFluidState(BlockPos pos){return getBlockState(pos).getFluidState();}
            public int getHeight(){return 384;}public int getBottomY(){return -64;}
        };
        assertNull(EmeraldEnterpriseState.fieldCropProblem(view,crops));
        blocks.put(crops.getLast(),net.minecraft.block.Blocks.AIR.getDefaultState());
        assertEquals("enterprise-carrot-field-required",EmeraldEnterpriseState.fieldCropProblem(view,crops));
        blocks.put(crops.getLast(),net.minecraft.block.Blocks.CARROTS.getDefaultState());blocks.remove(crops.getLast().down());
        assertEquals("enterprise-carrot-field-required",EmeraldEnterpriseState.fieldCropProblem(view,crops));
    }
    void newFieldAccountRefusalPreservesOldClaimsAndNormalMultiPlotNbt(){
        var state=new EmeraldEnterpriseState(SCOPE);var single=enterprise();state.register(single);
        var crops=EmeraldEnterpriseState.fieldCrops(new BlockPos(10,-60,0),new BlockPos(11,-60,1));
        var field=new EmeraldEnterpriseState.Enterprise(UUID.randomUUID(),CITY,OWNER,OWNER,new BlockPos(14,-60,0),new BlockPos(15,-60,0),crops,false,1);
        var before=save(state);
        assertThrows(IllegalStateException.class,()->state.register(field,()->{throw new IllegalStateException("economy-custody-locked");}));
        assertEquals(before,save(state));assertNull(state.get(field.id()));
        field.facilities().forEach(pos->assertNull(state.facilityOwner(pos)));
        assertThrows(IllegalArgumentException.class,()->state.register(single,()->{fail("old registration cannot invoke a new account install");return null;}));
        assertEquals(before,save(state));assertEquals(single,state.get(single.id()));
        assertEquals("installed",state.register(field,()->"installed"));
        field.facilities().forEach(pos->assertEquals(field.id(),state.facilityOwner(pos)));
        var snapshot=save(state);var conflict=new EmeraldEnterpriseState.Enterprise(UUID.randomUUID(),CITY,OWNER,OWNER,new BlockPos(16,-60,0),new BlockPos(17,-60,0),crops,false,1);
        assertThrows(IllegalArgumentException.class,()->state.register(conflict,()->{fail("claimed crop cannot install an account");return null;}));
        assertEquals(snapshot,save(state));
        var reload=EmeraldEnterpriseState.fromNbt(snapshot,null);
        assertEquals(snapshot,save(reload));assertEquals(single,reload.get(single.id()));assertEquals(field,reload.get(field.id()));
        assertEquals(1,reload.get(single.id()).crops().size());assertEquals(4,reload.get(field.id()).crops().size());
    }
    private NbtCompound save(EmeraldAccountRegistryState s) { return s.writeNbt(new NbtCompound(),null); }
    private NbtCompound save(EmeraldEnterpriseState s) { return s.writeNbt(new NbtCompound(),null); }
    void enterprisePrincipalAndFacilitySurviveNormalNbtAndOldAccountsRemain() {
        var registry=new EmeraldAccountRegistryState(SCOPE);
        var personal=EmeraldAccountRegistryState.Account.personal(CITY,OWNER,null); registry.register(personal);
        var savings=EmeraldAccountRegistryState.Account.savings(CITY,OWNER,BARREL.add(-1,0,0),null); registry.register(savings);
        var old=save(registry); old.putInt("schema",2);
        var restored=EmeraldAccountRegistryState.fromNbt(old,null); assertTrue(restored.writable());
        var account=EmeraldAccountRegistryState.Account.enterprise(CITY,ENTERPRISE,BARREL,null); restored.register(account);
        var next=EmeraldAccountRegistryState.fromNbt(save(restored),null);
        assertEquals(account,next.enterprise(ENTERPRISE)); assertEquals(ENTERPRISE,next.enterprise(ENTERPRISE).ownerId());
        assertEquals(personal,next.personal(OWNER)); assertEquals(savings,next.savings(OWNER)); assertNull(next.treasury(CITY));
        assertEquals(EmeraldCustodyStamp.forAccount(SCOPE,account),EmeraldCustodyStamp.fromNbt(EmeraldCustodyStamp.forAccount(SCOPE,account).toNbt()));
        var unsupported=save(next); unsupported.putInt("schema",2);
        assertFalse(EmeraldAccountRegistryState.fromNbt(unsupported,null).writable());
        var state=new EmeraldEnterpriseState(SCOPE); state.register(enterprise());
        var saved=save(state); var reload=EmeraldEnterpriseState.fromNbt(saved,null);
        assertTrue(reload.writable()); assertEquals(SCOPE,reload.scopeId()); assertEquals(enterprise(),reload.get(ENTERPRISE));
        assertEquals(ENTERPRISE,reload.facilityOwner(CROP)); assertEquals(saved,save(reload));
    }
    void actualBarrelHasOneCashCustodyAcrossAllThreeRoles() {
        var a=EmeraldAccountRegistryState.Account.enterprise(CITY,ENTERPRISE,BARREL,null);
        var savings=EmeraldAccountRegistryState.Account.savings(CITY,OWNER,BARREL,null);
        var treasury=EmeraldAccountRegistryState.Account.treasury(CITY,BARREL,null);
        var claims=List.of(a,savings,treasury);
        for(var first:claims) for(var second:claims) if(first!=second) {
            var registry=new EmeraldAccountRegistryState(SCOPE); registry.register(first); var before=save(registry);
            assertThrows(IllegalArgumentException.class,()->registry.register(second)); assertEquals(before,save(registry));
            assertEquals(first,registry.atCustody(second.custodyKey()));
        }
        var registry=new EmeraldAccountRegistryState(SCOPE); registry.register(a);
        assertThrows(IllegalArgumentException.class,()->registry.register(EmeraldAccountRegistryState.Account.enterprise(CITY,ENTERPRISE,BARREL.add(1,0,0),null)));
    }
    void failedEnterpriseInstallLeavesNoClaimAndNoTreasuryCorruption() {
        var registry=new EmeraldAccountRegistryState(SCOPE);
        var treasury=EmeraldAccountRegistryState.Account.treasury(CITY,BARREL.add(-1,0,0),null);registry.register(treasury);
        var candidate=EmeraldAccountRegistryState.Account.enterprise(CITY,ENTERPRISE,BARREL,null);var before=save(registry);
        assertThrows(IllegalStateException.class,()->registry.register(candidate,()->{throw new IllegalStateException("native failed");}));
        assertEquals(before,save(registry));assertNull(registry.enterprise(ENTERPRISE));assertEquals(treasury,registry.treasury(CITY));
        registry.register(candidate,()->{});assertEquals(candidate,registry.enterprise(ENTERPRISE));
    }
    void capitalDoesNotBecomeOperatingProfitAndSettledEventsDeduplicate() {
        var state=new EmeraldEnterpriseState(SCOPE);state.register(enterprise());var event=UUID.randomUUID();
        assertTrue(state.checkBusiness(ENTERPRISE,event,EmeraldEnterpriseState.Flow.CAPITAL_IN,100));
        assertEquals(EmeraldEnterpriseState.Stats.empty(),state.stats(ENTERPRISE));
        assertTrue(state.recordBusiness(ENTERPRISE,event,EmeraldEnterpriseState.Flow.CAPITAL_IN,100));
        assertFalse(state.recordBusiness(ENTERPRISE,event,EmeraldEnterpriseState.Flow.CAPITAL_IN,100));
        var before=save(state);
        assertThrows(IllegalArgumentException.class,()->state.recordBusiness(ENTERPRISE,event,EmeraldEnterpriseState.Flow.SALE,100));
        assertThrows(IllegalArgumentException.class,()->state.recordBusiness(ENTERPRISE,UUID.randomUUID(),EmeraldEnterpriseState.Flow.SALE,-1));
        assertEquals(before,save(state)); assertEquals(0,state.stats(ENTERPRISE).operatingCashResult());
        state.recordBusiness(ENTERPRISE,UUID.randomUUID(),EmeraldEnterpriseState.Flow.SALE,7);
        state.recordBusiness(ENTERPRISE,UUID.randomUUID(),EmeraldEnterpriseState.Flow.WAGE,2);
        state.recordBusiness(ENTERPRISE,UUID.randomUUID(),EmeraldEnterpriseState.Flow.CAPITAL_RETURN,10);
        state.recordBusiness(ENTERPRISE,UUID.randomUUID(),EmeraldEnterpriseState.Flow.SEED,1);
        state.recordBusiness(ENTERPRISE,UUID.randomUUID(),EmeraldEnterpriseState.Flow.GROSS,4);
        state.recordBusiness(ENTERPRISE,UUID.randomUUID(),EmeraldEnterpriseState.Flow.DELIVERY,4);
        assertEquals(5,state.stats(ENTERPRISE).operatingCashResult()); assertEquals(100,state.stats(ENTERPRISE).capitalIn());
        assertEquals(4,state.stats(ENTERPRISE).delivered());
        var reload=EmeraldEnterpriseState.fromNbt(save(state),null);
        assertEquals(state.stats(ENTERPRISE),reload.stats(ENTERPRISE));
        assertFalse(reload.recordBusiness(ENTERPRISE,event,EmeraldEnterpriseState.Flow.CAPITAL_IN,100));
        var maximum=new EmeraldEnterpriseState(SCOPE);maximum.register(enterprise());
        maximum.recordBusiness(ENTERPRISE,UUID.randomUUID(),EmeraldEnterpriseState.Flow.SALE,Long.MAX_VALUE);
        assertThrows(ArithmeticException.class,()->maximum.checkBusiness(ENTERPRISE,UUID.randomUUID(),EmeraldEnterpriseState.Flow.SALE,1));
        assertEquals(Long.MAX_VALUE,maximum.stats(ENTERPRISE).sales());
    }
    void facilityClaimsAndAuthorityVersionsCannotBeOverwritten() {
        var state=new EmeraldEnterpriseState(SCOPE);state.register(enterprise());var before=save(state);
        var other=new EmeraldEnterpriseState.Enterprise(UUID.randomUUID(),CITY,OWNER,OWNER,BARREL.add(8,0,0),STATION.add(8,0,0),List.of(CROP),true,1);
        assertThrows(IllegalArgumentException.class,()->state.register(other));assertEquals(before,save(state));
        assertThrows(IllegalArgumentException.class,()->state.setEnabled(ENTERPRISE,UUID.randomUUID(),1,false));
        assertThrows(IllegalArgumentException.class,()->state.setEnabled(ENTERPRISE,OWNER,2,false));
        var stopped=state.setEnabled(ENTERPRISE,OWNER,1,false);assertFalse(stopped.enabled());assertEquals(2,stopped.version());
        assertEquals(stopped,state.setEnabled(ENTERPRISE,OWNER,2,false));
        assertThrows(IllegalArgumentException.class,()->new EmeraldEnterpriseState.Enterprise(ENTERPRISE,CITY,OWNER,OWNER,BARREL,STATION,List.of(CROP,CROP),true,1));
    }
    void malformedEnterpriseDataIsPreservedAndCannotBecomeEmptyBusiness() {
        var state=new EmeraldEnterpriseState(SCOPE);state.register(enterprise());var saved=save(state);
        var damaged=saved.copy();damaged.getList("enterprises",10).getCompound(0).putLongArray("stats",new long[]{-1,0,0,0,0,0,0,0,0,0,0});
        var rejected=EmeraldEnterpriseState.fromNbt(damaged,null);assertFalse(rejected.writable());assertEquals(damaged,save(rejected));
        assertThrows(IllegalStateException.class,()->rejected.register(enterprise()));
        var duplicate=saved.copy();var entries=duplicate.getList("enterprises",10);entries.add(entries.getCompound(0).copy());
        assertFalse(EmeraldEnterpriseState.fromNbt(duplicate,null).writable());
    }
    void publicRegistrationCannotTakeAlreadyRegisteredEnterpriseFacilities() {
        var state=new EmeraldEnterpriseState(SCOPE);state.register(enterprise());
        var cities=new dev.zyzy.jev.city.CityRegistryState();cities.create("home",BlockPos.ORIGIN,32,"plains",false);
        var before=cities.writeNbt(new NbtCompound(),null);
        for(var pos:enterprise().facilities()) {
            assertThrows(IllegalArgumentException.class,()->cities.registerBarrel("home",pos,state));
            assertThrows(IllegalArgumentException.class,()->cities.registerCarrotPlot("home",pos,state));
        }
        assertEquals(before,cities.writeNbt(new NbtCompound(),null));
        cities.registerBarrel("home",BARREL.add(12,0,0),state);
        cities.registerCarrotPlot("home",CROP.add(12,0,0),state);
        assertEquals(1,cities.find("home").barrels().size());assertEquals(1,cities.find("home").carrotPlots().size());
        var old=new dev.zyzy.jev.city.CityRegistryState();old.create("home",BlockPos.ORIGIN,32,"plains",false);
        old.registerBarrel("home",BARREL,null);old.registerCarrotPlot("home",CROP,null);
        assertEquals(1,old.find("home").barrels().size());assertEquals(1,old.find("home").carrotPlots().size());
    }
    void stockWithdrawalIsPhysicalOnlyAndNormalReloadKeepsItsDeduplication() {
        var state=new EmeraldEnterpriseState(SCOPE);state.register(enterprise());
        state.recordBusiness(ENTERPRISE,UUID.randomUUID(),EmeraldEnterpriseState.Flow.CAPITAL_IN,20);
        state.recordBusiness(ENTERPRISE,UUID.randomUUID(),EmeraldEnterpriseState.Flow.SALE,8);
        state.recordBusiness(ENTERPRISE,UUID.randomUUID(),EmeraldEnterpriseState.Flow.WAGE,3);
        var before=state.stats(ENTERPRISE);var event=UUID.randomUUID();
        assertTrue(state.checkBusiness(ENTERPRISE,event,EmeraldEnterpriseState.Flow.STOCK_WITHDRAWAL,4));
        assertEquals(before,state.stats(ENTERPRISE));
        assertTrue(state.recordBusiness(ENTERPRISE,event,EmeraldEnterpriseState.Flow.STOCK_WITHDRAWAL,4));
        var after=state.stats(ENTERPRISE);assertEquals(4,after.stockWithdrawn());
        assertEquals(before.sales(),after.sales());assertEquals(before.wages(),after.wages());
        assertEquals(before.capitalIn(),after.capitalIn());assertEquals(before.distributions(),after.distributions());
        assertEquals(5,after.operatingCashResult());
        var saved=save(state);var reload=EmeraldEnterpriseState.fromNbt(saved,null);
        assertTrue(reload.writable());assertEquals(after,reload.stats(ENTERPRISE));assertEquals(saved,save(reload));
        assertFalse(reload.recordBusiness(ENTERPRISE,event,EmeraldEnterpriseState.Flow.STOCK_WITHDRAWAL,4));
        assertThrows(IllegalArgumentException.class,()->reload.checkBusiness(ENTERPRISE,event,EmeraldEnterpriseState.Flow.STOCK_WITHDRAWAL,5));
        assertThrows(IllegalArgumentException.class,()->reload.checkBusiness(ENTERPRISE,UUID.randomUUID(),EmeraldEnterpriseState.Flow.STOCK_WITHDRAWAL,0));
        assertThrows(IllegalArgumentException.class,()->reload.checkBusiness(ENTERPRISE,UUID.randomUUID(),EmeraldEnterpriseState.Flow.STOCK_WITHDRAWAL,-1));
        assertEquals(saved,save(reload));
    }
    void schemaOneBusinessUpgradesWithoutChangingOldStatisticsOrReceipts() {
        var state=new EmeraldEnterpriseState(SCOPE);state.register(enterprise());
        var oldEvent=UUID.randomUUID();state.recordBusiness(ENTERPRISE,oldEvent,EmeraldEnterpriseState.Flow.SALE,11);
        state.recordBusiness(ENTERPRISE,UUID.randomUUID(),EmeraldEnterpriseState.Flow.CAPITAL_IN,30);
        state.recordBusiness(ENTERPRISE,UUID.randomUUID(),EmeraldEnterpriseState.Flow.WAGE,4);
        state.recordBusiness(ENTERPRISE,UUID.randomUUID(),EmeraldEnterpriseState.Flow.DELIVERY,7);
        var legacy=save(state);legacy.putInt("schema",1);var row=legacy.getList("enterprises",10).getCompound(0);
        row.putLongArray("stats",Arrays.copyOf(row.getLongArray("stats"),9));
        var upgraded=EmeraldEnterpriseState.fromNbt(legacy,null);
        assertTrue(upgraded.writable());assertEquals(SCOPE,upgraded.scopeId());assertEquals(enterprise(),upgraded.get(ENTERPRISE));
        assertArrayEquals(Arrays.copyOf(save(state).getList("enterprises",10).getCompound(0).getLongArray("stats"),9),
                Arrays.copyOf(save(upgraded).getList("enterprises",10).getCompound(0).getLongArray("stats"),9));
        assertEquals(0,upgraded.stats(ENTERPRISE).stockWithdrawn());assertNull(upgraded.stats(ENTERPRISE).seedContributed());
        assertNull(upgraded.stats(ENTERPRISE).ownerFoodNet());
        assertFalse(upgraded.recordBusiness(ENTERPRISE,oldEvent,EmeraldEnterpriseState.Flow.SALE,11));
        var stats=upgraded.stats(ENTERPRISE);assertEquals(7,stats.operatingCashResult());
        assertEquals(stats,new EmeraldEnterpriseState.Stats(stats.capitalIn(),stats.capitalReturned(),stats.sales(),stats.wages(),stats.purchases(),stats.distributions(),stats.seedConsumed(),stats.grossProduced(),stats.delivered()));
        var upgradedNbt=save(upgraded);assertEquals(3,upgradedNbt.getInt("schema"));
        assertEquals(11,upgradedNbt.getList("enterprises",10).getCompound(0).getLongArray("stats").length);
        assertEquals(-1,upgradedNbt.getList("enterprises",10).getCompound(0).getLongArray("stats")[10]);
        assertEquals(legacy.get("events"),upgradedNbt.get("events"));
        upgraded.recordBusiness(ENTERPRISE,UUID.randomUUID(),EmeraldEnterpriseState.Flow.STOCK_WITHDRAWAL,2);
        var reload=EmeraldEnterpriseState.fromNbt(save(upgraded),null);
        assertEquals(2,reload.stats(ENTERPRISE).stockWithdrawn());assertEquals(7,reload.stats(ENTERPRISE).operatingCashResult());
        var newInput=UUID.randomUUID();assertTrue(reload.recordBusiness(ENTERPRISE,newInput,EmeraldEnterpriseState.Flow.SEED_CONTRIBUTION,2));
        assertNull(reload.stats(ENTERPRISE).seedContributed());assertNull(reload.stats(ENTERPRISE).ownerFoodNet());
        assertFalse(reload.recordBusiness(ENTERPRISE,newInput,EmeraldEnterpriseState.Flow.SEED_CONTRIBUTION,2));
        assertFalse(reload.recordBusiness(ENTERPRISE,oldEvent,EmeraldEnterpriseState.Flow.SALE,11));
    }
    void seedContributionAndOwnerWithdrawalNetOnlyRealFoodAndDeduplicateOnReload() {
        var state=new EmeraldEnterpriseState(SCOPE);state.register(enterprise());
        assertEquals(Long.valueOf(0),state.stats(ENTERPRISE).seedContributed());
        state.recordBusiness(ENTERPRISE,UUID.randomUUID(),EmeraldEnterpriseState.Flow.CAPITAL_IN,8);
        state.recordBusiness(ENTERPRISE,UUID.randomUUID(),EmeraldEnterpriseState.Flow.SALE,7);
        state.recordBusiness(ENTERPRISE,UUID.randomUUID(),EmeraldEnterpriseState.Flow.WAGE,2);
        var cashBefore=state.stats(ENTERPRISE);var input=UUID.randomUUID();
        assertTrue(state.checkBusiness(ENTERPRISE,input,EmeraldEnterpriseState.Flow.SEED_CONTRIBUTION,4));
        assertEquals(cashBefore,state.stats(ENTERPRISE));
        assertTrue(state.recordBusiness(ENTERPRISE,input,EmeraldEnterpriseState.Flow.SEED_CONTRIBUTION,4));
        assertEquals(Long.valueOf(-4),state.stats(ENTERPRISE).ownerFoodNet());
        state.recordBusiness(ENTERPRISE,UUID.randomUUID(),EmeraldEnterpriseState.Flow.STOCK_WITHDRAWAL,4);
        assertEquals(Long.valueOf(0),state.stats(ENTERPRISE).ownerFoodNet());
        state.recordBusiness(ENTERPRISE,UUID.randomUUID(),EmeraldEnterpriseState.Flow.SEED,1);
        state.recordBusiness(ENTERPRISE,UUID.randomUUID(),EmeraldEnterpriseState.Flow.GROSS,4);
        state.recordBusiness(ENTERPRISE,UUID.randomUUID(),EmeraldEnterpriseState.Flow.STOCK_WITHDRAWAL,3);
        var stats=state.stats(ENTERPRISE);assertEquals(3,stats.netProducedCarrots());assertEquals(Long.valueOf(3),stats.ownerFoodNet());
        assertEquals(cashBefore.capitalIn(),stats.capitalIn());assertEquals(cashBefore.sales(),stats.sales());
        assertEquals(cashBefore.wages(),stats.wages());assertEquals(cashBefore.purchases(),stats.purchases());
        assertEquals(cashBefore.distributions(),stats.distributions());assertEquals(5,stats.operatingCashResult());
        var saved=save(state);var reload=EmeraldEnterpriseState.fromNbt(saved,null);
        assertTrue(reload.writable());assertEquals(stats,reload.stats(ENTERPRISE));assertEquals(saved,save(reload));
        assertFalse(reload.recordBusiness(ENTERPRISE,input,EmeraldEnterpriseState.Flow.SEED_CONTRIBUTION,4));
        assertThrows(IllegalArgumentException.class,()->reload.checkBusiness(ENTERPRISE,input,EmeraldEnterpriseState.Flow.SEED_CONTRIBUTION,5));
        assertThrows(IllegalArgumentException.class,()->reload.checkBusiness(ENTERPRISE,UUID.randomUUID(),EmeraldEnterpriseState.Flow.SEED_CONTRIBUTION,0));
        assertThrows(IllegalArgumentException.class,()->reload.checkBusiness(ENTERPRISE,UUID.randomUUID(),EmeraldEnterpriseState.Flow.SEED_CONTRIBUTION,-1));
        assertEquals(saved,save(reload));
    }
    void schemaTwoContributionHistoryStaysUnknownAndMalformedNewCounterIsPreserved() {
        var state=new EmeraldEnterpriseState(SCOPE);state.register(enterprise());
        var oldEvent=UUID.randomUUID();state.recordBusiness(ENTERPRISE,oldEvent,EmeraldEnterpriseState.Flow.STOCK_WITHDRAWAL,120);
        state.recordBusiness(ENTERPRISE,UUID.randomUUID(),EmeraldEnterpriseState.Flow.CAPITAL_IN,6);
        state.recordBusiness(ENTERPRISE,UUID.randomUUID(),EmeraldEnterpriseState.Flow.GROSS,9);
        state.recordBusiness(ENTERPRISE,UUID.randomUUID(),EmeraldEnterpriseState.Flow.SEED,3);
        var legacy=save(state);legacy.putInt("schema",2);var row=legacy.getList("enterprises",10).getCompound(0);
        var oldCounters=Arrays.copyOf(row.getLongArray("stats"),10);row.putLongArray("stats",oldCounters);
        var upgraded=EmeraldEnterpriseState.fromNbt(legacy,null);assertTrue(upgraded.writable());
        assertEquals(SCOPE,upgraded.scopeId());assertEquals(enterprise(),upgraded.get(ENTERPRISE));
        assertNull(upgraded.stats(ENTERPRISE).seedContributed());assertNull(upgraded.stats(ENTERPRISE).ownerFoodNet());
        assertEquals(6,upgraded.stats(ENTERPRISE).netProducedCarrots());
        var upgradedNbt=save(upgraded);var newCounters=upgradedNbt.getList("enterprises",10).getCompound(0).getLongArray("stats");
        assertArrayEquals(oldCounters,Arrays.copyOf(newCounters,10));assertEquals(-1,newCounters[10]);
        assertEquals(legacy.get("events"),upgradedNbt.get("events"));
        assertFalse(upgraded.recordBusiness(ENTERPRISE,oldEvent,EmeraldEnterpriseState.Flow.STOCK_WITHDRAWAL,120));
        var newInput=UUID.randomUUID();assertTrue(upgraded.recordBusiness(ENTERPRISE,newInput,EmeraldEnterpriseState.Flow.SEED_CONTRIBUTION,2));
        var reload=EmeraldEnterpriseState.fromNbt(save(upgraded),null);assertNull(reload.stats(ENTERPRISE).seedContributed());assertNull(reload.stats(ENTERPRISE).ownerFoodNet());
        assertFalse(reload.recordBusiness(ENTERPRISE,newInput,EmeraldEnterpriseState.Flow.SEED_CONTRIBUTION,2));
        var damaged=save(reload);var invalid=damaged.getList("enterprises",10).getCompound(0).getLongArray("stats");invalid[10]=-2;
        damaged.getList("enterprises",10).getCompound(0).putLongArray("stats",invalid);
        var rejected=EmeraldEnterpriseState.fromNbt(damaged,null);assertFalse(rejected.writable());assertEquals(damaged,save(rejected));
        assertThrows(IllegalStateException.class,()->rejected.recordBusiness(ENTERPRISE,UUID.randomUUID(),EmeraldEnterpriseState.Flow.SEED_CONTRIBUTION,1));
        var stats=reload.stats(ENTERPRISE);
        assertNull(new EmeraldEnterpriseState.Stats(stats.capitalIn(),stats.capitalReturned(),stats.sales(),stats.wages(),stats.purchases(),stats.distributions(),stats.seedConsumed(),stats.grossProduced(),stats.delivered(),stats.stockWithdrawn()).seedContributed());
        assertThrows(IllegalArgumentException.class,()->new EmeraldEnterpriseState.Stats(0,0,0,0,0,0,0,0,0,0,-1L));
    }
}
