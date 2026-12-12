package dev.zyzy.jev.city.economy;

import dev.zyzy.jev.city.CityRegistryState;
import java.util.UUID;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.BuiltinRegistries;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static dev.zyzy.jev.city.economy.EmeraldLaborState.*;

class EmeraldLaborStateTest {
    @Test void publicNoticeRequiresExactTermsAndSurvivesNormalSaveWithoutReplayingConsent() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldLaborStateChecks","publicNoticeRequiresExactTermsAndSurvivesNormalSaveWithoutReplayingConsent");
    }
    @Test void undeliveredLaborProposalSurvivesNormalSaveWithoutBecomingAContract() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldLaborStateChecks","undeliveredLaborProposalSurvivesNormalSaveWithoutBecomingAContract");
    }
    @Test void undeliveredProposalHistoryIsPersonalFiniteAndNeverAdvancesPlanning() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldLaborStateChecks","undeliveredProposalHistoryIsPersonalFiniteAndNeverAdvancesPlanning");
    }
    @Test void badOptionalProposalHistoryDoesNotEraseEarnedWork() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldLaborStateChecks","badOptionalProposalHistoryDoesNotEraseEarnedWork");
    }
    @Test void pastAssetSightKeepsOriginalAgeAcrossOrdinarySaveWithoutAWorkPermit() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldLaborStateChecks","pastAssetSightKeepsOriginalAgeAcrossOrdinarySaveWithoutAWorkPermit");
    }
    @Test void damagedOptionalSightIsUnknownWithoutErasingEarnedWork() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldLaborStateChecks","damagedOptionalSightIsUnknownWithoutErasingEarnedWork");
    }
    @Test void realConversationParticipantsDoNotReserveTheCandidateList() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldActorCoordinationChecks","realConversationParticipantsDoNotReserveTheCandidateList");
    }
    @Test void oppositeServicesRejectOccupiedActorsButTheirOwnPendingContinues() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldActorCoordinationChecks","oppositeServicesRejectOccupiedActorsButTheirOwnPendingContinues");
    }
    @Test void earnedButUnpaidWorkIsPrivateNotCashAndSurvivesNormalReload() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldLaborStateChecks","earnedButUnpaidWorkIsPrivateNotCashAndSurvivesNormalReload");
    }
    @Test void publicYieldContractKeepsExplicitModeAndZeroNetWagesAcrossNormalReload() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldLaborStateChecks","publicYieldContractKeepsExplicitModeAndZeroNetWagesAcrossNormalReload");
    }
    @Test void rotatingPublicWindowsCoverResidentsAndRetainLatestExpressionsAcrossReload() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldLaborStateChecks","rotatingPublicWindowsCoverResidentsAndRetainLatestExpressionsAcrossReload");
    }
    @Test void normalReloadPreservesDebtAndPaidResultsWithoutReplayingUnfinishedHarvest() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldLaborStateChecks","normalReloadPreservesDebtAndPaidResultsWithoutReplayingUnfinishedHarvest");
    }
    @Test void unearnedAndExcessDeliveryCannotCreateWages() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldLaborStateChecks","unearnedAndExcessDeliveryCannotCreateWages");
    }
}
class EmeraldLaborStateChecks {
    private static RegistryWrapper.WrapperLookup lookup;
    static void initializeRegistries() { SharedConstants.createGameVersion(); Bootstrap.initialize(); lookup=BuiltinRegistries.createWrapperLookup(); }
    void publicNoticeRequiresExactTermsAndSurvivesNormalSaveWithoutReplayingConsent() {
        var city=UUID.randomUUID();var chief=UUID.randomUUID();var treasury=UUID.randomUUID();var state=new EmeraldLaborState();state.enable(city,true);
        var notice=new PublicLaborNotice(UUID.randomUUID(),city,chief,treasury,new BlockPos(2,64,2),1,10,
                new BlockPos(4,64,4),new BlockPos(3,64,3),dev.zyzy.jev.village.LaborSnapshot.SeedSource.HARVEST_YIELD,
                2,1,100,6100,"charter",PublicLaborNotice.Status.OPEN);
        state.publishNotice(notice,null);
        var restored=EmeraldLaborState.fromNbt(state.writeNbt(new NbtCompound(),lookup),lookup);restored.resumed();
        assertEquals(notice,restored.notice(city));assertTrue(restored.contracts().isEmpty());
        assertEquals(6100,restored.notice(city).expiresTick(),"Reload never renews a posting");
        var contract=new Contract(UUID.randomUUID(),city,chief,UUID.randomUUID(),treasury,UUID.randomUUID(),notice.crop(),notice.store(),2,200,Stage.OFFERED,0,0,"offered",notice.seedSource());
        var changed=new Contract(UUID.randomUUID(),city,chief,UUID.randomUUID(),treasury,UUID.randomUUID(),notice.crop(),notice.store(),3,200,Stage.OFFERED,0,0,"offered",notice.seedSource());
        assertThrows(IllegalArgumentException.class,()->restored.claimNotice(notice,changed,200));
        assertTrue(restored.contracts().isEmpty());assertEquals(PublicLaborNotice.Status.OPEN,restored.notice(city).status());
        restored.claimNotice(notice,contract,200);
        assertEquals(PublicLaborNotice.Status.CLAIMED,restored.notice(city).status());assertTrue(restored.noticeContract(contract.id()));
        assertThrows(IllegalStateException.class,()->restored.claimNotice(notice,contract,200));
        var reloaded=EmeraldLaborState.fromNbt(restored.writeNbt(new NbtCompound(),lookup),lookup);reloaded.resumed();
        assertTrue(reloaded.noticeContract(contract.id()));assertEquals(Stage.CANCELLED,reloaded.contract(contract.id()).stage());
        assertEquals(PublicLaborNotice.Status.CLAIMED,reloaded.notice(city).status());
        var plan=new dev.zyzy.jev.city.ResidentFoodPlanState();plan.bind(city);plan.selected(dev.zyzy.jev.ai.Action.FEED_SELF,"hungry",1);
        plan.deferPublicNotice(100);
        var attempted=dev.zyzy.jev.city.ResidentFoodPlanState.fromNbt(plan.toNbt());
        assertFalse(attempted.needsPublicNotice("read-notice-version-1",299),"A transport attempt uses the normal cooldown");
        assertTrue(attempted.needsPublicNotice("read-notice-version-1",300),"A timeout or cancellation is not a settled WAIT, including after reload");
        plan.readPublicNotice("read-notice-version-1",100);plan.result(101,"PUBLIC_NOTICE","WAIT",false);
        var personalReload=dev.zyzy.jev.city.ResidentFoodPlanState.fromNbt(plan.toNbt());
        assertFalse(personalReload.needsPublicNotice("read-notice-version-1",1000),"Own WAIT and reload must not re-ask unchanged physical reading");
        assertTrue(personalReload.needsPublicNotice("read-notice-version-2",1000),"A physically read new version is a new opportunity");
        restored.recordNoticeReceipt(new PublicLaborNotice.Receipt(city,chief,contract.worker(),notice.id(),1,201,"WAIT","WAIT"));
        assertTrue(restored.recentNoticeReceipts(city,chief,null,201).stream().noneMatch(r->r.get("action").equals("WAIT")),"Private non-application is not employer knowledge");
        assertTrue(restored.recentNoticeReceipts(city,chief,contract.worker(),201).stream().anyMatch(r->r.get("action").equals("WAIT")));
        restored.recordNoticeReceipt(new PublicLaborNotice.Receipt(city,chief,null,UUID.randomUUID(),2,202,"REPLACE","NOT_ESTABLISHED"));
        var outcome=EmeraldLaborState.fromNbt(restored.writeNbt(new NbtCompound(),lookup),lookup).recentNoticeReceipts(city,chief,null,202).getLast();
        assertNull(outcome.get("noticeId"));assertEquals(false,outcome.get("created"));assertNotNull(outcome.get("localProposalId"));assertEquals(2L,outcome.get("proposedVersion"));
        assertEquals(PublicLaborNotice.Status.CLAIMED,restored.notice(city).status(),"Failed publication cannot replace or create a posting");
    }
    void undeliveredLaborProposalSurvivesNormalSaveWithoutBecomingAContract() {
        var city=UUID.randomUUID();var state=new EmeraldLaborState();var earned=contract(city,Stage.OWED,4,3);state.put(earned);
        state.defer(city,6000);
        var saved=state.writeNbt(new NbtCompound(),lookup);
        var row=new NbtCompound();row.putUuid("id",UUID.randomUUID());row.putUuid("city",city);row.putUuid("chief",earned.chief());row.putUuid("worker",UUID.randomUUID());
        row.putString("seedSource","HARVEST_YIELD");row.putInt("wage",2);row.putLong("captureTick",100);row.putLong("resultTick",145);
        var rows=new net.minecraft.nbt.NbtList();rows.add(row);saved.put("undeliveredProposals",rows);
        var restored=EmeraldLaborState.fromNbt(saved,lookup);restored.resumed();
        var retained=restored.writeNbt(new NbtCompound(),lookup).getList("undeliveredProposals",10);
        assertEquals(1,retained.size(),"An actual undelivered proposal remains historical knowledge across normal save");
        assertEquals(row,retained.getCompound(0));assertEquals(earned,restored.contract(earned.id()));
        assertEquals(1,restored.contracts().size(),"No phantom contract or worker consent is reconstructed");
        assertEquals(6000,restored.next(city),"Remembering failure must not advance the normal planning clock");
    }
    void undeliveredProposalHistoryIsPersonalFiniteAndNeverAdvancesPlanning() {
        var state=new EmeraldLaborState();var city=UUID.randomUUID();var chief=UUID.randomUUID();var worker=UUID.randomUUID();state.defer(city,6000);
        for(int i=0;i<10;i++)state.recordUndeliveredProposal(new UndeliveredProposal(UUID.randomUUID(),city,chief,worker,
                dev.zyzy.jev.village.LaborSnapshot.SeedSource.HARVEST_YIELD,2,100+i,145+i));
        var restored=EmeraldLaborState.fromNbt(state.writeNbt(new NbtCompound(),lookup),lookup);
        var rows=restored.recentUndeliveredProposals(city,chief,154);assertEquals(8,rows.size());
        assertEquals(102L,rows.getFirst().get("captureTick"));assertEquals(154L,rows.getLast().get("resultTick"));
        assertEquals(7,restored.recentUndeliveredProposals(city,chief,153).size());
        assertTrue(restored.recentUndeliveredProposals(city,UUID.randomUUID(),154).isEmpty());
        assertTrue(restored.recentUndeliveredProposals(UUID.randomUUID(),chief,154).isEmpty());
        var last=rows.getLast();assertEquals("NOT_DELIVERED",last.get("result"));assertEquals("not-requested",last.get("workerReply"));
        assertEquals(false,last.get("contractCreated"));assertEquals(0,last.get("workPerformed"));assertEquals(0,last.get("deliveredCarrots"));assertEquals(0,last.get("paidEmeralds"));
        assertFalse(last.containsKey("wallet"));assertFalse(last.containsKey("failedGuard"));assertEquals("proposal-conditions-changed",last.get("reason"));
        assertEquals(6000,restored.next(city));assertTrue(restored.contracts().isEmpty());
    }
    void badOptionalProposalHistoryDoesNotEraseEarnedWork() {
        var city=UUID.randomUUID();var state=new EmeraldLaborState();var earned=contract(city,Stage.OWED,4,3);state.put(earned);
        var result=new UndeliveredProposal(UUID.randomUUID(),city,earned.chief(),UUID.randomUUID(),
                dev.zyzy.jev.village.LaborSnapshot.SeedSource.PRIVATE_SEED,2,100,145);state.recordUndeliveredProposal(result);
        var saved=state.writeNbt(new NbtCompound(),lookup);saved.getList("undeliveredProposals",10).getCompound(0).putString("wage","2");
        var restored=EmeraldLaborState.fromNbt(saved,lookup);
        assertEquals(earned,restored.contract(earned.id()));assertTrue(restored.recentUndeliveredProposals(city,earned.chief(),200).isEmpty());
        saved.remove("undeliveredProposals");var old=EmeraldLaborState.fromNbt(saved,lookup);
        assertEquals(earned,old.contract(earned.id()));assertTrue(old.recentUndeliveredProposals(city,earned.chief(),200).isEmpty());
    }
    void pastAssetSightKeepsOriginalAgeAcrossOrdinarySaveWithoutAWorkPermit() {
        var registry=new CityRegistryState();
        var city=registry.create("sight",new BlockPos(0,64,0),16,"plains",false).id();
        var chief=new UUID(0,1);var resident=new UUID(0,2);
        var field=new BlockPos(1,64,3);var eye=new BlockPos(2,64,3);var barrel=new BlockPos(3,64,3);
        registry.recruit("sight",chief,eye);registry.leader("sight",chief);registry.foodEnabled("sight",true);
        registry.recruit("sight",resident,eye);registry.registerCarrotPlot("sight",field);registry.registerBarrel("sight",barrel);
        registry=CityRegistryState.fromNbt(registry.writeNbt(new NbtCompound(),lookup),lookup);
        var charter=registry.find("sight");
        assertEquals(0,registry.knowledgeEpoch(city));
        String scope=assetObservationScope(charter);
        var o=new AssetObservation(city,chief,AssetKind.FIELD,field,eye,100,scope,"minecraft:carrots",7,true,null,0,0,0,0);
        var treasury=new AssetObservation(city,chief,AssetKind.TREASURY,barrel,eye,105,scope,"minecraft:barrel",-1,
                false,UUID.randomUUID(),24,0,0,0);
        var state=new EmeraldLaborState();state.remember(o);state.remember(treasury);
        var loaded=EmeraldLaborState.fromNbt(state.writeNbt(new NbtCompound(),lookup),lookup);
        assertEquals(o,loaded.observation(city,AssetKind.FIELD,field));assertTrue(loaded.contracts().isEmpty());
        assertFalse(o.fresh(99));assertTrue(o.fresh(1299));assertFalse(o.fresh(1300));
        assertEquals(100L,loaded.observation(city,AssetKind.FIELD,field).tick());
        var historical=loaded.observation(city,AssetKind.FIELD,field);
        assertFalse(historical.fresh(107999));
        assertTrue(historical.canProposeAt(107999),"Original sight remains a conditional proposal basis after normal save, without becoming recent or a work permit");
        assertFalse(historical.canProposeAt(99),"Future sight cannot propose work");
        assertEquals(false,historical.view(107999).get("withinTimeWindow"));
        assertEquals(100L,historical.view(107999).get("observedTick"));
        assertEquals(107899L,historical.view(107999).get("ageTicks"));
        assertEquals("unknown",historical.view(107999).get("currentState"));
        loaded.remember(new AssetObservation(city,chief,AssetKind.FIELD,field,eye,99,scope,"minecraft:air",-1,true,null,0,0,0,0));
        assertEquals(o,loaded.observation(city,AssetKind.FIELD,field),"An old message cannot replace/refresh real sight");
        var legacy=new EmeraldLaborState();
        String legacyScope="BlockPos{x=0, y=64, z=0}:16:true:"+chief+":["+chief+"=true, "+resident
                +"=true]:[BlockPos{x=3, y=64, z=3}]:[BlockPos{x=1, y=64, z=3}]:[]";
        assertEquals(legacyScope,noticeScope(charter),"Announcement binding retains the old serialized scope");
        legacy.remember(new AssetObservation(city,chief,AssetKind.FIELD,field,eye,100,legacyScope,
                "minecraft:carrots",7,true,null,0,0,0,0));
        var legacyNbt=legacy.writeNbt(new NbtCompound(),lookup);
        var legacyReloaded=EmeraldLaborState.fromNbt(legacyNbt,lookup);
        legacyReloaded.retainAssetObservationScope(charter,0);
        assertEquals(o,legacyReloaded.observation(city,AssetKind.FIELD,field),"Matching legacy scope migrates with the original Tick");

        loaded.retainAssetObservationScope(charter,0);
        registry.died(resident,150);
        var newcomer=UUID.randomUUID();registry.recruit("sight",newcomer,eye);
        var changedRoster=registry.find("sight");
        assertNotEquals(noticeScope(charter),noticeScope(changedRoster));
        assertEquals(scope,loaded.retainAssetObservationScope(changedRoster,registry.knowledgeEpoch(city)));
        assertEquals(o,loaded.observation(city,AssetKind.FIELD,field));
        assertEquals(treasury,loaded.observation(city,AssetKind.TREASURY,barrel));
        assertTrue(loaded.contracts().isEmpty());
        var incompatibleLegacy=EmeraldLaborState.fromNbt(legacyNbt,lookup);
        incompatibleLegacy.retainAssetObservationScope(changedRoster,0);
        assertTrue(incompatibleLegacy.observations().isEmpty(),"Only the complete matching legacy binding can migrate");

        var firstBindAfterChange=EmeraldLaborState.fromNbt(state.writeNbt(new NbtCompound(),lookup),lookup);
        firstBindAfterChange.retainAssetObservationScope(changedRoster,2);
        assertTrue(firstBindAfterChange.observations().isEmpty(),"First binding after reload must notice this boot's known registry change even when chief and charter returned to identical values");
        firstBindAfterChange.remember(o);firstBindAfterChange.retainAssetObservationScope(changedRoster,2);
        assertEquals(o,firstBindAfterChange.observation(city,AssetKind.FIELD,field),"Fresh sight within the same known revision is not repeatedly discarded");
        loaded.retainAssetObservationScope(changedRoster,2);
        assertTrue(loaded.observations().isEmpty(),"A known registry change invalidates old sight even if the same charter values returned");
        loaded.remember(o);
        registry.protect("sight",new CityRegistryState.Area(4,4,5,5));
        loaded.retainAssetObservationScope(registry.find("sight"),2);
        assertTrue(loaded.observations().isEmpty(),"Protection changes invalidate historical sight");
        legacyReloaded.remember(o);
        registry.leader("sight",newcomer);
        legacyReloaded.retainAssetObservationScope(registry.find("sight"),registry.knowledgeEpoch(city));
        assertTrue(legacyReloaded.observations().isEmpty(),"A new chief cannot use the previous chief's observations");
        var old=state.writeNbt(new NbtCompound(),lookup);old.remove("assetObservations");
        assertTrue(EmeraldLaborState.fromNbt(old,lookup).observations().isEmpty());
    }
    void damagedOptionalSightIsUnknownWithoutErasingEarnedWork() {
        var city=UUID.randomUUID();var state=new EmeraldLaborState();var earned=contract(city,Stage.OWED,4,3);state.put(earned);
        state.remember(new AssetObservation(city,earned.chief(),AssetKind.TREASURY,earned.store(),earned.store().east(),100,
                "charter","minecraft:barrel",-1,false,earned.treasury(),12,2,0,0));
        var n=state.writeNbt(new NbtCompound(),lookup);n.getList("assetObservations",10).getCompound(0).putString("tick","invalid-clock");
        var loaded=EmeraldLaborState.fromNbt(n,lookup);
        assertTrue(loaded.observations().isEmpty(),"Malformed optional observation must be unknown, not an invented Tick 0 fact");
        assertEquals(earned,loaded.contract(earned.id()));
    }
    void earnedButUnpaidWorkIsPrivateNotCashAndSurvivesNormalReload() throws Exception {
        var state=new EmeraldLaborState();var city=UUID.randomUUID();var worker=UUID.randomUUID();
        for(int i=0;i<10;i++)state.put(new Contract(UUID.randomUUID(),city,UUID.randomUUID(),worker,UUID.randomUUID(),UUID.randomUUID(),
                new BlockPos(1,64,1),new BlockPos(9,64,1),3,i,Stage.OWED,1,0,"harvested-zero-net",dev.zyzy.jev.village.LaborSnapshot.SeedSource.HARVEST_YIELD));
        state.put(contract(UUID.randomUUID(),Stage.OWED,3,2));state.put(contract(city,Stage.OWED,3,2));
        var view=state.ownEarnedWages(city,worker);
        assertEquals(30L,view.get("totalEmeralds"));assertEquals(10,view.get("contractCount"));assertEquals(false,view.get("spendable"));
        assertTrue(view.get("meaning").toString().contains("not cash"));
        var rows=(java.util.List<java.util.Map<String,Object>>)view.get("records");assertEquals(8,rows.size());
        assertTrue(rows.stream().allMatch(r->r.get("stage").equals("OWED")&&r.containsKey("completionTick")&&r.get("completionTick")==null));
        var saved=state.writeNbt(new NbtCompound(),lookup);var restored=EmeraldLaborState.fromNbt(saved,lookup);restored.resumed();
        assertEquals(view,restored.ownEarnedWages(city,worker));
        var paid=restored.contracts().stream().filter(c->c.worker().equals(worker)).findFirst().orElseThrow();
        restored.put(paid.phase(Stage.PAID,1,0,"paid"));assertEquals(27L,restored.ownEarnedWages(city,worker).get("totalEmeralds"));
        assertEquals(8,restored.recentOwnLabor(city,worker).size());
        assertTrue(restored.recentOwnLabor(city,worker).stream().anyMatch(r->r.get("stage").equals("OWED")));
        var plan=new dev.zyzy.jev.city.ResidentFoodPlanState();plan.bind(city);
        plan.selected(dev.zyzy.jev.ai.Action.FEED_SELF,"needs-food",1);
        var harvesting=paid.phase(Stage.HARVESTING,0,0,"working");
        EmeraldLaborService.recordEarnedWork(plan,harvesting,paid,50);
        assertEquals(1,plan.resultRevision());assertEquals("EARNED_WORK",plan.view().recentResults().getLast().action());
        assertTrue(plan.view().recentResults().getLast().result().contains("awaiting-payment"));
        EmeraldLaborService.recordEarnedWork(plan,paid,paid,51);assertEquals(1,plan.resultRevision());
        var after=dev.zyzy.jev.city.ResidentFoodPlanState.fromNbt(plan.toNbt());
        restored.ownEarnedWages(city,worker);restored.recentOwnLabor(city,worker);
        assertEquals(plan.view(),after.view());assertEquals(1,after.resultRevision(),"Read/probe/normal reload do not backfill completion events");

    }
    void publicYieldContractKeepsExplicitModeAndZeroNetWagesAcrossNormalReload() {
        var state=new EmeraldLaborState();var city=UUID.randomUUID();state.enable(city,true);
        var c=contract(city,Stage.OFFERED,0,0);state.put(c);
        var n=state.writeNbt(new NbtCompound(),lookup);
        n.getList("contracts",10).getCompound(0).putString("seedSource","HARVEST_YIELD");
        var restored=EmeraldLaborState.fromNbt(n,lookup);
        var yield=restored.contract(c.id());assertEquals("HARVEST_YIELD",yield.view().get("seedSource"));
        var earned=yield.phase(Stage.OWED,1,0,"harvested-zero-net");restored.put(earned);
        var reloaded=EmeraldLaborState.fromNbt(restored.writeNbt(new NbtCompound(),lookup),lookup);reloaded.resumed();
        assertEquals(earned,reloaded.contract(c.id()));assertEquals(0,earned.netProduced());assertEquals(1,earned.view().get("plantingConsumed"));
        assertThrows(IllegalArgumentException.class,()->c.phase(Stage.OWED,1,0,"old-cannot-earn"));
        assertThrows(IllegalArgumentException.class,()->yield.phase(Stage.OWED,0,0,"no-harvest"));
        var legacyNbt=state.writeNbt(new NbtCompound(),lookup);legacyNbt.getList("contracts",10).getCompound(0).remove("seedSource");
        var legacy=EmeraldLaborState.fromNbt(legacyNbt,lookup).contract(c.id());
        assertEquals("PRIVATE_SEED",legacy.view().get("seedSource"));
    }
    void rotatingPublicWindowsCoverResidentsAndRetainLatestExpressionsAcrossReload() {
        for(int population:new int[]{20,50}){
            var state=new EmeraldLaborState();var city=UUID.randomUUID();state.enable(city,true);
            var owners=java.util.stream.IntStream.range(1,population+1).mapToObj(i->new UUID(0,i)).toList();
            for(int i=0;i<owners.size();i++)state.express(city,owners.get(i),"ASK_PUBLIC",i+1);
            state.defer(city,6000);var initial=state.candidateOrder(city,owners);
            assertEquals(owners.subList(0,8),initial.subList(0,8));assertEquals(initial,state.candidateOrder(city,owners),"Read/probe does not consume a window");
            state.candidateWindowReserved(city,initial);
            state=EmeraldLaborState.fromNbt(state.writeNbt(new NbtCompound(),lookup),lookup);state.resumed();
            assertEquals(owners.get(8),state.candidateOrder(city,owners).getFirst(),"Next public capture includes later registered residents after normal reload");
            assertEquals(6000,state.next(city),"Changing pages does not open another paid observation");
            var covered=new java.util.HashSet<UUID>(initial.subList(0,8));
            for(int page=1;page<(population+7)/8;page++){
                var order=state.candidateOrder(city,owners);covered.addAll(order.subList(0,8));
                assertEquals(order.subList(0,8),state.latestRequests(city,order).stream().map(PublicRequest::resident).toList());
                state.candidateWindowReserved(city,order);
            }
            assertEquals(new java.util.HashSet<>(owners),covered,"Stable local cohort is exposed across bounded windows, not served automatically");
            for(int i=0;i<80;i++)state.express(city,owners.getFirst(),"SEEK_WORK",100+i);
            assertEquals(64,state.publicRequests(city).size());
            for(var owner:owners)assertTrue(state.publicRequests(city).stream().anyMatch(r->r.resident().equals(owner)),"Repeated expressions must not evict another retained resident's only latest request");
            var latest=state.latestRequests(city,owners);assertEquals(8,latest.size());assertEquals(owners.subList(0,8),latest.stream().map(PublicRequest::resident).toList());
            assertEquals("SEEK_WORK",latest.getFirst().kind());assertEquals(179,latest.getFirst().tick());
            assertTrue(latest.stream().allMatch(r->r.response().equals("UNOBSERVED")&&r.responseTick()==-1));
            var restored=EmeraldLaborState.fromNbt(state.writeNbt(new NbtCompound(),lookup),lookup);restored.resumed();
            assertEquals(latest,restored.latestRequests(city,owners));assertTrue(restored.contracts().isEmpty());assertTrue(restored.grants(city).isEmpty());
            restored.observedRequests(restored.publicRequests(city).stream().map(PublicRequest::id).toList(),"WAIT",200);
            var distantRequest=restored.express(city,owners.getLast(),"SEEK_WORK",201);
            var uncaptured=java.util.Set.of(distantRequest.id());
            assertFalse(restored.latestRequests(city,owners).stream().anyMatch(r->r.id().equals(distantRequest.id())),"A newer real expression may sit beyond this wire page");
            assertTrue(restored.hasUncapturedLatestRequest(city,owners,uncaptured),"A real uncaptured latest request on a later page must keep the original planning opportunity reachable");
            restored.express(city,owners.getLast(),"ASK_PUBLIC",202);
            assertFalse(restored.hasUncapturedLatestRequest(city,owners,uncaptured),"Superseded old UNOBSERVED IDs cannot keep creating observations");
        }
    }
    private Contract contract(UUID city, Stage stage,int produced,int delivered) {
        return new Contract(UUID.randomUUID(),city,UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),
                new BlockPos(1,64,1),new BlockPos(2,64,1),3,40,stage,produced,delivered,"test");
    }
    void normalReloadPreservesDebtAndPaidResultsWithoutReplayingUnfinishedHarvest() {
        var state=new EmeraldLaborState(); var city=UUID.randomUUID(); state.enable(city,true);state.defer(city,1200);
        state.reviewAfterSettlement(city,60);
        assertEquals(80,state.next(city));
        state.reviewAfterSettlement(city,70);
        assertEquals(80,state.next(city),"Coalesced settlement reviews must not delay an already due observation");
        var disabled=UUID.randomUUID();state.defer(disabled,1200);state.reviewAfterSettlement(disabled,60);
        assertEquals(1200,state.next(disabled));
        var harvesting=contract(city,Stage.HARVESTING,0,0);var delivery=contract(city,Stage.DELIVERY,5,2);
        var owed=contract(city,Stage.OWED,4,3);var paid=contract(city,Stage.PAID,6,5);
        for(var c:new Contract[]{harvesting,delivery,owed,paid})state.put(c);
        var reload=EmeraldLaborState.fromNbt(state.writeNbt(new NbtCompound(),lookup),lookup);reload.resumed();
        assertTrue(reload.enabled(city));assertEquals(80,reload.next(city));
        assertEquals(Stage.CANCELLED,reload.contract(harvesting.id()).stage());
        assertEquals(delivery,reload.contract(delivery.id()));assertEquals(2,reload.contract(delivery.id()).remaining());
        assertEquals(owed,reload.contract(owed.id()));assertEquals(paid,reload.contract(paid.id()));
        var second=EmeraldLaborState.fromNbt(reload.writeNbt(new NbtCompound(),lookup),lookup);second.resumed();
        assertEquals(reload.contracts(),second.contracts());
        assertEquals(2,second.publicCargo(city,delivery.worker()));
        assertEquals(0,second.publicCargo(UUID.randomUUID(),delivery.worker()));
        assertEquals(0,second.publicCargo(city,paid.worker()));
        second.put(delivery.phase(Stage.OWED,5,4,"stored"));
        assertEquals(0,second.publicCargo(city,delivery.worker()));
        var admin=delivery.phase(Stage.DELIVERY,5,2,"admin-delivery-test").phase(Stage.PAID,5,4,"paid");
        second.put(admin);
        var adminReload=EmeraldLaborState.fromNbt(second.writeNbt(new NbtCompound(),lookup),lookup).contract(admin.id());
        assertEquals("admin-test",adminReload.view().get("decisionProvider"));
        assertEquals(false,adminReload.view().get("economicReceipt"));
        var request=state.express(city,paid.worker(),"ASK_PUBLIC",100);
        assertEquals(80,state.next(city),"A request only opens an earlier observation, never delays it");
        assertEquals(4,state.contracts().size(),"Expressing demand cannot create a job");
        state.observedRequests(java.util.List.of(request.id()),"WAIT",120);
        var withRequests=EmeraldLaborState.fromNbt(state.writeNbt(new NbtCompound(),lookup),lookup);
        assertEquals("WAIT",withRequests.publicRequests(city).get(0).response());
        assertEquals(120,withRequests.publicRequests(city).get(0).responseTick());
        assertEquals(java.util.Set.of("id","resident","kind","tick","response","responseTick"),
                withRequests.publicRequests(city).get(0).publicView().keySet());
        var personal=new dev.zyzy.jev.city.ResidentFoodPlanState();personal.bind(city);
        personal.selected(dev.zyzy.jev.ai.Action.FEED_SELF,"hungry",1);
        assertTrue(personal.needsPublicRequest("same-food-facts",201));
        personal.requested("same-food-facts",201);
        personal.result(202,"PUBLIC_REQUEST","WAIT",false);
        var ownReload=dev.zyzy.jev.city.ResidentFoodPlanState.fromNbt(personal.toNbt());
        assertFalse(ownReload.needsPublicRequest("same-food-facts",1000),"Normal reload and own WAIT must not re-ask unchanged facts");
        assertTrue(ownReload.needsPublicRequest("earned-wage",1000));
    }
    void unearnedAndExcessDeliveryCannotCreateWages() {
        var city=UUID.randomUUID();
        assertThrows(IllegalArgumentException.class,()->contract(city,Stage.OWED,5,3));
        assertThrows(IllegalArgumentException.class,()->contract(city,Stage.PAID,5,5));
        assertThrows(IllegalArgumentException.class,()->contract(city,Stage.DELIVERY,1,0));
        assertEquals(4,contract(city,Stage.DELIVERY,5,0).netProduced());
    }
}
