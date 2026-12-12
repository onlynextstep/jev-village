package dev.zyzy.jev.city.economy;

import java.util.List;
import java.util.UUID;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.NbtCompound;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FoodAccessTest {
    @Test void visibleHungerIsUsefulEvenWhenTownTotalsAreUnknown() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.FoodAccessChecks","visibleHungerIsUsefulEvenWhenTownTotalsAreUnknown");
    }
    @Test void aBriefQuestionCannotClaimAWaitingOrTravellingActor() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.FoodAccessChecks","aBriefQuestionCannotClaimAWaitingOrTravellingActor");
    }
    @Test void turningDownWorkReopensPlanningWithoutAssigningAnything() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.FoodAccessChecks","turningDownWorkReopensPlanningWithoutAssigningAnything");
    }
    @Test void oneRoundEstimateDoesNotReassignPersonalSurplus() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.FoodAccessChecks","oneRoundEstimateDoesNotReassignPersonalSurplus");
    }
    @Test void grantPreviewAndRevalidationRequireBothLinesOfSight() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.FoodAccessChecks","grantPreviewAndRevalidationRequireBothLinesOfSight");
    }
    @Test void sellerKnowsOwnFoodAcrossCropsAndSeedReserve() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.FoodAccessChecks","sellerKnowsOwnFoodAcrossCropsAndSeedReserve");
    }
    @Test void chiefReconsidersRecentSurveyFailuresButRetiresOldResults() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.FoodAccessChecks","chiefReconsidersRecentSurveyFailuresButRetiresOldResults");
    }
    @Test void noExecutablePurchaseIsNotARefusal() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.FoodAccessChecks","noExecutablePurchaseIsNotARefusal");
    }
    @Test void visibleFoodWindowKeepsAnAskAlongsideAnIndependentJobInquiry() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.FoodAccessChecks","visibleFoodWindowKeepsAnAskAlongsideAnIndependentJobInquiry");
    }
    @Test void capturePinsAskEvenWhenAnotherOneArrivesOnTheSameTick() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.FoodAccessChecks","capturePinsAskEvenWhenAnotherOneArrivesOnTheSameTick");
    }
    @Test void workInterestAndMealsDoNotEraseFoodTerms() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.FoodAccessChecks","workInterestAndMealsDoNotEraseFoodTerms");
    }
    @Test void arrivalsAndBlockedGrantsRevisitWithoutForcingAnyone() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.FoodAccessChecks","arrivalsAndBlockedGrantsRevisitWithoutForcingAnyone");
    }
    @Test void onlyCurrentRequestCanRecordAQuoteAndRealFood() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.FoodAccessChecks","onlyCurrentRequestCanRecordAQuoteAndRealFood");
    }
    @Test void anotherPersonsPlanCannotResolveMyRequest() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.FoodAccessChecks","anotherPersonsPlanCannotResolveMyRequest");
    }
}

class FoodAccessChecks {
    void visibleHungerIsUsefulEvenWhenTownTotalsAreUnknown(){
        var partial=new dev.zyzy.jev.city.CityFoodDemand(4,9,33,5,3,false,1,50,33,5,null);
        var evidence=new dev.zyzy.jev.city.CityFoodObservation.Evidence(partial,200,1,0,null,2);
        var facts=evidence.localFoodAccess();
        assertEquals(2,facts.get("seenDueWithoutFood"));
        assertEquals(2,facts.get("servableFromSeenStock"));
        assertNull(evidence.nextMealShortfall());
        assertFalse(facts.containsKey("uncoveredToday"));
        var poor=new dev.zyzy.jev.city.CityFoodDemand(4,9,1,12,3,false,0,0,1,12,3);
        assertEquals(1,new dev.zyzy.jev.city.CityFoodObservation.Evidence(poor,200,0,1,null,3)
                .localFoodAccess().get("servableFromSeenStock"));
        assertTrue(new dev.zyzy.jev.city.CityFoodObservation.Evidence(partial,0,1,0,null).localFoodAccess().isEmpty());
    }
    void aBriefQuestionCannotClaimAWaitingOrTravellingActor(){
        var inFlight=new java.util.concurrent.CompletableFuture<Void>();
        assertTrue(EmeraldLaborService.briefFoodQuestion(inFlight,100,120,10,999999999));
        assertFalse(EmeraldLaborService.briefFoodQuestion(inFlight,100,141,10,999999999));
        assertFalse(EmeraldLaborService.briefFoodQuestion(inFlight,100,101,10,2000000011L));
        assertFalse(EmeraldLaborService.briefFoodQuestion(inFlight,100,99,10,200));
        assertFalse(EmeraldLaborService.briefFoodQuestion(null,100,101,10,200));
        inFlight.complete(null);
        assertFalse(EmeraldLaborService.briefFoodQuestion(inFlight,100,102,10,300));
    }
    void turningDownWorkReopensPlanningWithoutAssigningAnything() {
        state.enable(town,true);
        state.defer(town,8200);
        var offered=new EmeraldLaborState.Contract(UUID.randomUUID(),town,sage,bram,UUID.randomUUID(),UUID.randomUUID(),
                net.minecraft.util.math.BlockPos.ORIGIN,net.minecraft.util.math.BlockPos.ORIGIN.east(),
                1,2200,EmeraldLaborState.Stage.OFFERED,0,0,"offered");
        state.put(offered);
        state.finishUnservedWork(offered,"wait",2235);
        assertEquals(2835,state.next(town));
        assertEquals(1,state.contracts().size());
        assertEquals(EmeraldLaborState.Stage.DECLINED,state.contract(offered.id()).stage());
        assertEquals("wait",state.contract(offered.id()).outcome());
        assertEquals(0,state.contract(offered.id()).delivered());
        state.finishUnservedWork(offered,"declined",2400);
        assertEquals("wait",state.contract(offered.id()).outcome());
    }
    void oneRoundEstimateDoesNotReassignPersonalSurplus() {
        var complete=new dev.zyzy.jev.city.CityFoodDemand(3,0,1,8,0,true,0,0,1,8,0);
        var direct=new dev.zyzy.jev.city.CityFoodObservation.Evidence(complete,300,0,0,2);
        assertEquals(0,complete.minimumUncoveredMeals());
        assertEquals(1,direct.nextMealShortfall());
        var partial=new dev.zyzy.jev.city.CityFoodDemand(3,1,1,8,0,false,0,0,1,8,0);
        assertNull(new dev.zyzy.jev.city.CityFoodObservation.Evidence(partial,300,0,0,2).nextMealShortfall());
        assertNull(new dev.zyzy.jev.city.CityFoodObservation.Evidence(complete,300,1,0,null).nextMealShortfall());
    }
    void grantPreviewAndRevalidationRequireBothLinesOfSight() {
        assertEquals("recipient-store-sight",EmeraldLaborService.grantSightBlocker(true,false));
        assertEquals("recipient-chief-sight",EmeraldLaborService.grantSightBlocker(false,true));
        assertEquals("recipient-chief-sight",EmeraldLaborService.grantSightBlocker(false,false));
        assertNull(EmeraldLaborService.grantSightBlocker(true,true));
    }
    void sellerKnowsOwnFoodAcrossCropsAndSeedReserve() {
        var bag=new net.minecraft.inventory.SimpleInventory(8);
        bag.setStack(0,new net.minecraft.item.ItemStack(net.minecraft.item.Items.CARROT,1));
        assertEquals(0,EmeraldTreasuryPurchaseService.ownMealCount(bag,true));
        bag.setStack(1,new net.minecraft.item.ItemStack(net.minecraft.item.Items.POTATO,2));
        bag.setStack(2,new net.minecraft.item.ItemStack(net.minecraft.item.Items.BREAD,1));
        assertEquals(2,EmeraldTreasuryPurchaseService.ownMealCount(bag,true));
        assertEquals(4,EmeraldTreasuryPurchaseService.ownMealCount(bag,false));
    }
    void chiefReconsidersRecentSurveyFailuresButRetiresOldResults() {
        var live=new EmeraldLaborService.LiveObservation(sage,3,"charter");
        assertTrue(live.recentFieldVisit(50).isEmpty());
        live.fieldVisit(100,"public_farm","unavailable");
        assertTrue(live.recentFieldVisit(99).isEmpty());
        assertEquals("unavailable",live.recentFieldVisit(110).get("result"));
        live.fieldVisit(200,"public_store","arrived");
        assertEquals("public_store",live.recentFieldVisit(201).get("purpose"));
        assertTrue(live.recentFieldVisit(24200).isEmpty());
        assertFalse(live.matches(bram,3,"charter"));
    }
    void noExecutablePurchaseIsNotARefusal() {
        var buyer=new net.minecraft.inventory.SimpleInventory(8);
        var store=new net.minecraft.inventory.SimpleInventory(27);
        buyer.setStack(0,new net.minecraft.item.ItemStack(net.minecraft.item.Items.EMERALD,2));
        for(int i=1;i<8;i++)buyer.setStack(i,new net.minecraft.item.ItemStack(net.minecraft.item.Items.STONE,64));
        store.setStack(0,new net.minecraft.item.ItemStack(net.minecraft.item.Items.CARROT,2));
        var blocked=EmeraldLaborChoices.saleOptions(buyer,store,1,1,3,1);
        assertFalse(EmeraldLaborChoices.executableSale(blocked.choices()));
        buyer.removeStack(1);
        assertTrue(EmeraldLaborChoices.executableSale(EmeraldLaborChoices.saleOptions(buyer,store,2,3,3,1).choices()));
        assertFalse(EmeraldLaborChoices.executableSale(EmeraldLaborChoices.remoteSaleOptions(buyer,store,1,1,5,1,false).choices()));
        assertTrue(EmeraldLaborChoices.executableSale(EmeraldLaborChoices.remoteSaleOptions(buyer,store,1,1,5,1,true).choices()));
    }
    void visibleFoodWindowKeepsAnAskAlongsideAnIndependentJobInquiry() {
        state.enable(town,true);
        var ask=state.express(town,bram,"ASK_PUBLIC",10);
        state.express(town,bram,"SEEK_WORK",11);
        var work=state.latestRequests(town,List.of(bram));
        var seen=state.capturedPage(town,work,12);
        assertEquals(ask.id(),EmeraldLaborState.capturedAsk(seen,bram,12));
        assertEquals(2,seen.size());
        for(int i=0;i<4;i++)state.express(town,UUID.randomUUID(),"ASK_PUBLIC",13+i);
        assertNull(EmeraldLaborState.capturedAsk(state.capturedPage(town,work,18),bram,18));
        assertEquals(ask.id(),EmeraldLaborState.capturedAsk(seen,bram,12));
    }
    void capturePinsAskEvenWhenAnotherOneArrivesOnTheSameTick() {
        state.enable(town,true);
        var ask=state.express(town,bram,"ASK_PUBLIC",20);
        var window=state.latestRequests(town,List.of(bram));
        var later=state.express(town,bram,"ASK_PUBLIC",20);
        assertEquals(ask.id(),EmeraldLaborState.capturedAsk(window,bram,20));
        assertNull(EmeraldLaborState.capturedAsk(window,sage,20));
        assertFalse(state.foodOutcome(ask.id(),town,bram,25,"QUOTED",2,2,"buyer-replied"));
        assertEquals("UNOBSERVED",state.publicRequest(later.id()).response());
        assertTrue(state.foodOutcome(later.id(),town,bram,30,"QUOTED",1,1,"buyer-replied"));
        var restored=EmeraldLaborState.fromNbt(state.writeNbt(new NbtCompound(),null),null);
        restored.resumed();
        var request=restored.publicRequest(later.id());
        assertEquals("FAILED",request.response());
        assertEquals("interrupted",request.result());
        assertEquals(1,request.price());
        assertTrue(request.open());
    }
    void workInterestAndMealsDoNotEraseFoodTerms() {
        state.enable(town,true);
        var ask=state.express(town,bram,"ASK_PUBLIC",20);
        state.express(town,bram,"SEEK_WORK",30);
        assertEquals(ask,state.foodRequest(town,bram,31));
        assertTrue(state.foodOutcome(ask.id(),town,bram,41,"DECLINED",1,1,"seller-counter-response"));
        assertEquals(1,state.foodAccess(town,42,0,null).get("activeFoodRequests"));
        assertTrue(state.foodOutcome(ask.id(),town,bram,43,"ATE",0,0,"meal-observed"));
        var r=EmeraldLaborState.fromNbt(state.writeNbt(new NbtCompound(),null),null);
        assertEquals("DECLINED",r.publicRequest(ask.id()).response());
        assertEquals(41L,r.publicRequest(ask.id()).responseTick());
        assertEquals(43L,r.publicRequest(ask.id()).publicView().get("mealTick"));
        assertEquals(0,r.foodAccess(town,44,0,null).get("activeFoodRequests"));
        assertFalse(r.foodOutcome(ask.id(),town,bram,45,"ATE",0,0,"meal-observed"));
    }
    void arrivalsAndBlockedGrantsRevisitWithoutForcingAnyone() {
        state.enable(town,true);
        state.defer(town,31125);
        state.reviewFood(town,25134,EmeraldLaborState.FoodTrigger.UNAVAILABLE);
        assertEquals(25234,state.next(town));
        state.reviewFood(town,25151,EmeraldLaborState.FoodTrigger.ARRIVED);
        assertEquals(25171,state.next(town));
        assertTrue(state.publicRequests(town).isEmpty());
        assertTrue(state.grants(town).isEmpty());
        assertNull(state.foodRequest(town,bram,25171));
        state.express(town,bram,"ASK_PUBLIC",25172);
        assertNotNull(state.foodRequest(town,bram,25172));
        assertNull(state.foodRequest(town,bram,49172));
        assertEquals(1,state.foodAccess(town,25173,1,null).get("deferredResidents"));
        assertTrue(EmeraldLaborService.quotePreviewAllowed("choice.foodRequestOffer"));
        assertTrue(EmeraldLaborService.quotePreviewAllowed("choice.contactOffer"));
        assertFalse(EmeraldLaborService.quotePreviewAllowed("choice.successionOffer"));
        assertFalse(EmeraldLaborService.quotePreviewAllowed("choice.privateSeedOffer"));
    }
    void onlyCurrentRequestCanRecordAQuoteAndRealFood() {
        state.enable(town,true);
        var old=state.express(town,bram,"ASK_PUBLIC",20);
        var ask=state.express(town,bram,"ASK_PUBLIC",30);
        var other=state.express(town,sage,"ASK_PUBLIC",31);
        assertFalse(state.foodOutcome(old.id(),town,bram,32,"TRADED",1,1,"settled"));
        assertFalse(state.foodOutcome(ask.id(),town,sage,32,"GRANTED",1,0,"delivered"));
        assertTrue(state.foodOutcome(ask.id(),town,bram,40,"QUOTED",2,2,"buyer-replied"));
        assertEquals(2,state.foodAccess(town,41,0,null).get("activeFoodRequests"));
        assertTrue(state.foodOutcome(ask.id(),town,bram,42,"TRADED",1,1,"settled"));
        var restored=EmeraldLaborState.fromNbt(state.writeNbt(new NbtCompound(),null),null);
        assertEquals(1,restored.foodAccess(town,43,0,null).get("activeFoodRequests"));
        assertEquals("TRADED",restored.publicRequest(ask.id()).response());
        assertEquals("UNOBSERVED",restored.publicRequest(other.id()).response());
        assertFalse(restored.foodOutcome(ask.id(),town,bram,44,"FAILED",1,1,"stale"));
        assertTrue(restored.foodOutcome(ask.id(),town,bram,45,"ATE",0,0,"meal-observed"));
        assertEquals("TRADED",restored.publicRequest(ask.id()).response());
        assertEquals(45L,restored.publicRequest(ask.id()).mealTick());
        assertFalse(restored.foodAccess(town,46,0,null).containsKey("uncoveredToday"));
    }
    static void initializeRegistries() { SharedConstants.createGameVersion(); Bootstrap.initialize(); }
    private final UUID town=UUID.randomUUID(), bram=UUID.randomUUID(), sage=UUID.randomUUID();
    private final EmeraldLaborState state=new EmeraldLaborState();
    void anotherPersonsPlanCannotResolveMyRequest() {
        state.enable(town,true);
        var first=state.express(town,sage,"ASK_PUBLIC",25053);
        var second=state.express(town,bram,"ASK_PUBLIC",25095);
        state.observedRequests(List.of(first.id(),second.id()),"PLANNED",25134);
        assertEquals("UNOBSERVED",state.publicRequest(second.id()).response());
    }
}
