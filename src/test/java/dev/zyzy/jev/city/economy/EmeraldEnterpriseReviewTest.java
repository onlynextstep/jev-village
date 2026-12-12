package dev.zyzy.jev.city.economy;

import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class EmeraldEnterpriseReviewTest {
    @Test void ownerReopenWaitAcknowledgesCapturedFactsButTechnicalCooldownDoesNotSettleAChoice(){
        UUID farm=UUID.randomUUID(),owner=UUID.randomUUID();var review=new EmeraldEnterpriseReview();var brain=new EmeraldEnterpriseBrainState();
        var facts=new LinkedHashMap<String,Object>();facts.put("role","owner");facts.put("actor",owner.toString());facts.put("reopenPermission",Map.of("owner",owner.toString(),"stoppedVersion",2));
        facts.put("company",Map.of("emeralds",4));facts.put("recentOwnActions",List.of());
        brain.defer(farm,1300);assertTrue(review.due(farm,2,1300,facts,EmeraldEnterpriseService.REOPEN_CHOICES),"A deferred technical attempt is not a settled WAIT");
        review.pause(farm,2,1300,facts,EmeraldEnterpriseService.REOPEN_CHOICES);
        var ownWait=new LinkedHashMap<>(facts);ownWait.put("recentOwnActions",List.of(Map.of("choice","WAIT","tick",1301)));
        assertFalse(review.due(farm,2,2500,ownWait,EmeraldEnterpriseService.REOPEN_CHOICES));
        var changed=new LinkedHashMap<>(ownWait);changed.put("company",Map.of("emeralds",5));
        assertTrue(review.due(farm,2,2500,changed,EmeraldEnterpriseService.REOPEN_CHOICES));
        assertTrue(review.due(farm,2,25300,ownWait,EmeraldEnterpriseService.REOPEN_CHOICES));
    }
    @Test void buyerProgressNeitherReasksNorInvalidatesReplyButActualFoodAndScopeStillChangeFacts(){
        var actor=UUID.randomUUID();var context=UUID.randomUUID();var review=new EmeraldEnterpriseReview();
        var choices=Map.of("WAIT","Wait","ASK_1","Ask");
        var sent=new LinkedHashMap<String,Object>();sent.put("role","prospective-buyer");sent.put("ownEmeralds",4);
        sent.put("visibleFarms",List.of(Map.of("farmId","farm-1")));
        sent.put("buyerFood",EmeraldEnterpriseMarket.buyerFood(actor,EmeraldFoodObservationFixtures.timing(3,2,0,true,20)));
        var elapsed=new LinkedHashMap<>(sent);
        elapsed.put("buyerFood",EmeraldEnterpriseMarket.buyerFood(actor,EmeraldFoodObservationFixtures.timing(3,2,0,true,40)));
        review.pause(context,1,100,sent,choices);
        assertFalse(review.due(context,1,1300,elapsed,choices));
        assertTrue(EmeraldEnterpriseInquiry.sameFacts(sent,elapsed),"HTTP may finish after an ordinary food-clock sample");
        var ate=new LinkedHashMap<>(elapsed);
        ate.put("buyerFood",EmeraldEnterpriseMarket.buyerFood(actor,EmeraldFoodObservationFixtures.timing(3,3,0,false,40)));
        assertTrue(review.due(context,1,1300,ate,choices));assertFalse(EmeraldEnterpriseInquiry.sameFacts(sent,ate));
        review.pause(context,1,1300,sent,choices);
        assertTrue(review.due(context,1,2500,ate,choices),"acknowledging the sent snapshot cannot swallow a meal during HTTP");
        var pausedTiming=new LinkedHashMap<>(EmeraldFoodObservationFixtures.timing(3,2,0,true,40));
        var clock=new LinkedHashMap<>((Map<String,Object>)pausedTiming.get("ownMealClock"));
        clock.put("advanceEligibleNow",false);clock.put("currentEligibility",Map.of("foodEnabled",false));
        pausedTiming.put("ownMealClock",clock);
        for(var changed:List.of(Map.<String,Object>of("buyerFood",EmeraldEnterpriseMarket.buyerFood(actor,pausedTiming)),
                Map.<String,Object>of("buyerFood",EmeraldEnterpriseMarket.buyerFood(UUID.randomUUID(),EmeraldFoodObservationFixtures.timing(3,2,0,true,40))),
                Map.<String,Object>of("ownEmeralds",3),Map.<String,Object>of("visibleFarms",List.of(Map.of("farmId","farm-2"))),
                Map.<String,Object>of("buyerFood",Map.of("subjectResidentId",actor.toString(),"ownMealClock",Map.of("status","unknown","reason","city-unavailable"))))){
            var current=new LinkedHashMap<>(elapsed);current.putAll(changed);
            assertFalse(EmeraldEnterpriseInquiry.sameFacts(sent,current));assertTrue(review.due(context,1,2500,current,choices));
        }
        assertEquals(20,((Map<?,?>)((Map<?,?>)sent.get("buyerFood")).get("ownMealClock")).get("progressEligibleTicks"),"comparison never edits the actual sent values");
        assertTrue(review.due(context,1,25300,elapsed,choices),"original daily review remains unchanged");
    }
    @Test void elapsedMealClockDoesNotWakeReviewButActualMealsAndEligibilityStillDo(){
        var review=new EmeraldEnterpriseReview();var farm=UUID.randomUUID();var choices=Map.of("WAIT","Wait","HOLD","Hold");
        var sent=new LinkedHashMap<>(EmeraldFoodObservationFixtures.timing(3,2,0,true,20));
        review.pause(farm,2,100,sent,choices);
        var elapsed=new LinkedHashMap<>(EmeraldFoodObservationFixtures.timing(3,2,0,true,1220));
        assertFalse(review.due(farm,2,1300,elapsed,choices),"only elapsed progress changes, not paid circumstances");
        var ate=new LinkedHashMap<>(EmeraldFoodObservationFixtures.timing(3,3,0,false,1220));
        assertTrue(review.due(farm,2,1300,ate,choices));
        // A WAIT acknowledges its sent snapshot, not an actual meal completed while HTTP was pending.
        review.pause(farm,2,1300,sent,choices);assertTrue(review.due(farm,2,2500,ate,choices));
        var clock=new LinkedHashMap<>((Map<String,Object>)elapsed.get("ownMealClock"));clock.put("advanceEligibleNow",false);
        elapsed.put("ownMealClock",clock);assertTrue(review.due(farm,2,2500,elapsed,choices));
        assertTrue(review.due(farm,2,25300,sent,choices),"the original daily review remains available");
    }
    @Test void pauseIgnoresItsOwnHistoryButReconsidersRealChangedNeedsAndDaily() {
        var review=new EmeraldEnterpriseReview();var id=UUID.randomUUID();
        var choices=Map.of("HOLD","Hold","WAIT","Wait");
        var facts=new LinkedHashMap<String,Object>();facts.put("mealPending",false);
        facts.put("actualBusiness",Map.of("delivered",7));facts.put("recentOwnActions",List.of());
        assertTrue(review.due(id,2,100,facts,choices));review.pause(id,2,100,facts,choices);
        facts.put("recentOwnActions",List.of(Map.of("tick",101,"choice","HOLD")));
        assertFalse(review.due(id,2,1300,facts,choices));
        assertFalse(review.due(id,2,24099,facts,choices));assertTrue(review.due(id,2,24100,facts,choices));
        assertTrue(review.due(id,3,1300,facts,choices));
        assertTrue(review.due(id,2,1300,facts,Map.of("HOLD","Hold","TAKE_FOOD","Food")));
        facts.put("mealPending",true);assertTrue(review.due(id,2,1300,facts,choices));
        facts.put("mealPending",false);facts.put("actualBusiness",Map.of("delivered",8));
        assertTrue(review.due(id,2,1300,facts,choices));
        review.clear(id);assertTrue(review.due(id,2,1300,facts,choices));
    }
    @Test void capturedFactsDoNotAliasMutableListsOrInventActions() {
        var review=new EmeraldEnterpriseReview();var id=UUID.randomUUID();
        var buyers=new ArrayList<Map<String,Object>>();var buyer=new LinkedHashMap<String,Object>();
        buyer.put("nearMarket",false);buyers.add(buyer);
        var facts=Map.<String,Object>of("visibleBuyers",buyers);var choices=Map.of("HOLD","Hold");
        review.pause(id,1,20,facts,choices);assertFalse(review.due(id,1,30,facts,choices));
        buyer.put("nearMarket",true);assertTrue(review.due(id,1,30,facts,choices));
        assertTrue(new EmeraldEnterpriseReview().due(id,1,30,facts,choices),"a normal reload may reconsider but cannot reset a paid budget");
    }
    @Test void changingCropAgesDoesNotChargeAgainButActualReadinessStillReopensReview() {
        var review=new EmeraldEnterpriseReview();var farm=UUID.randomUUID();var choices=Map.of("WAIT","Wait");
        review.pause(farm,1,100,Map.of("ownProductionAvailability","crop-growing; age=0..2/7; known=2/3"),choices);
        assertFalse(review.due(farm,1,1200,Map.of("ownProductionAvailability","crop-growing; age=1..6/7"),choices));
        assertFalse(review.due(farm,1,1200,Map.of("ownProductionAvailability","crop-growing; age=unknown"),choices));
        assertTrue(review.due(farm,1,1200,Map.of("ownProductionAvailability","ready; age=7..7/7"),choices));
        assertTrue(review.due(farm,1,1200,Map.of("ownProductionAvailability","crop-not-loaded; age=unknown"),choices));
    }
    @Test void aRealAskReopensReviewOnceButTheSellersLotWaitDoesNotAskAgain() {
        var review=new EmeraldEnterpriseReview();var farm=UUID.randomUUID();var owner=UUID.randomUUID();
        var round=UUID.randomUUID();var ask=new EmeraldEnterpriseMarketMemory(true,UUID.randomUUID());
        var facts=Map.<String,Object>of("mealPending",false);var choices=Map.of("WAIT","Wait","REPLAN","Review");
        review.pause(farm,1,20,facts,choices,Map.of());
        var requested=external(farm,owner,round,ask);
        assertTrue(review.due(farm,1,1200,facts,choices,requested));
        review.pause(farm,1,1200,facts,choices,requested);
        ask.answer(1210,"LOT","WAIT");ask.ended(1210,"wait");
        assertFalse(review.due(farm,1,2400,facts,choices,external(farm,owner,round,ask)));
        assertTrue(review.due(farm,1,2400,facts,choices,external(farm,owner,UUID.randomUUID(),ask)),"a new actual round remains distinguishable");
        var laterAsk=new EmeraldEnterpriseMarketMemory(true,UUID.randomUUID());
        // WAIT confirms the request's immutable snapshot, not a later lookup while awaiting HTTP.
        review.pause(farm,1,2400,facts,choices,requested);
        assertTrue(review.due(farm,1,3600,facts,choices,external(farm,owner,UUID.randomUUID(),laterAsk)));
        var laterRound=UUID.randomUUID();var sent=external(farm,owner,laterRound,laterAsk);
        laterAsk.answer(3601,"LOT","LOT_1_2");laterAsk.answer(3602,"PRICE","PRICE_2");laterAsk.posted(2,2);
        laterAsk.answer(3603,"BUY","DECLINE");laterAsk.ended(3603,"decline");
        review.pause(farm,1,3600,facts,choices,sent);
        assertTrue(review.due(farm,1,4800,facts,choices,external(farm,owner,laterRound,laterAsk)),
                "the same round's buyer reply arriving during HTTP must remain unseen by the earlier WAIT");
    }
    @Test void theBuyerCounterAndWaitAreExternalButPostingAndSellerDeclineAreNot() {
        var review=new EmeraldEnterpriseReview();var farm=UUID.randomUUID();var owner=UUID.randomUUID();
        var round=UUID.randomUUID();var buyer=UUID.randomUUID();var sale=new EmeraldEnterpriseMarketMemory(false,null);
        var facts=Map.<String,Object>of("companyCarrots",4);var choices=Map.of("WAIT","Wait");
        review.pause(farm,1,20,facts,choices,Map.of());
        sale.answer(100,"LOT","LOT_1_2");sale.chosenBuyer(buyer);sale.answer(101,"PRICE","PRICE_2");sale.posted(2,2);
        assertFalse(review.due(farm,1,1200,facts,choices,external(farm,owner,round,sale)));
        sale.answer(1201,"BUY","COUNTER");sale.counter(2,null);sale.answer(1202,"BID","BID_1");sale.counter(2,1);
        var counter=external(farm,owner,round,sale);assertTrue(review.due(farm,1,2400,facts,choices,counter));
        review.pause(farm,1,2400,facts,choices,counter);
        sale.answer(2401,"SELL_COUNTER","DECLINE");sale.ended(2401,"decline");
        assertFalse(review.due(farm,1,3600,facts,choices,external(farm,owner,round,sale)));
        var buyerWait=new EmeraldEnterpriseMarketMemory(false,buyer);buyerWait.posted(2,2);
        buyerWait.answer(3601,"BUY","WAIT");buyerWait.ended(3601,"wait");
        assertTrue(review.due(farm,1,4800,facts,choices,external(farm,owner,UUID.randomUUID(),buyerWait)));
        var settled=new EmeraldEnterpriseMarketMemory(true,buyer);var receiptRound=UUID.randomUUID();
        var initial=external(farm,owner,receiptRound,settled);review.pause(farm,1,4800,facts,choices,initial);
        settled.transferred("traded",2,1);settled.ended(4801,"settled");
        assertTrue(review.due(farm,1,6000,facts,choices,external(farm,owner,receiptRound,settled)),"only the actual receipt changes moved goods");
    }
    @Test void clippingOwnHistoryAndForeignOrAdministratorFactsDoNotCreateDemand() {
        var review=new EmeraldEnterpriseReview();var farm=UUID.randomUUID();var owner=UUID.randomUUID();var round=UUID.randomUUID();
        var ask=new EmeraldEnterpriseMarketMemory(true,UUID.randomUUID());var event=market(farm,owner,round,ask);
        var facts=Map.<String,Object>of("companyCarrots",4);var choices=Map.of("WAIT","Wait");
        var seen=EmeraldEnterpriseReview.externalFacts(List.of(event),farm,owner);review.pause(farm,1,100,facts,choices,seen);
        var clipped=new ArrayList<EmeraldEnterpriseBrainState.Event>();clipped.add(event);
        for(int i=0;i<5;i++)clipped.add(new EmeraldEnterpriseBrainState.Event(200+i,farm,owner,i%2==0?"SEED":"TAKE_FOOD","transferred","jev"));
        assertTrue(EmeraldEnterpriseReview.externalFacts(clipped,farm,owner).isEmpty(),"demand absent from the model's four rounds must not count as read");
        assertFalse(review.due(farm,1,1200,facts,choices,EmeraldEnterpriseReview.externalFacts(clipped,farm,owner)));
        review.pause(farm,1,1200,facts,choices,Map.of());
        assertFalse(review.due(farm,1,2400,facts,choices,seen),"forgetting a clipped window must not invent a new ASK");
        var excluded=List.of(market(UUID.randomUUID(),owner,round,ask),market(farm,UUID.randomUUID(),round,ask),
                new EmeraldEnterpriseBrainState.Event(100,farm,owner,event.choice(),ask.encoded(),"admin-test"),
                market(farm,owner,UUID.randomUUID(),new EmeraldEnterpriseMarketMemory(false,null)),
                market(farm,owner,UUID.randomUUID(),new EmeraldEnterpriseMarketMemory(true,owner)));
        assertTrue(EmeraldEnterpriseReview.externalFacts(excluded,farm,owner).isEmpty());
        for(String unknown:List.of("\"UNKNOWN\"","null")){
            var legacy=new EmeraldEnterpriseBrainState.Event(100,farm,owner,event.choice(),ask.encoded().replace("\"ASK_QUOTE\"",unknown),"jev-market-facts");
            assertTrue(EmeraldEnterpriseReview.externalFacts(List.of(legacy),farm,owner).isEmpty());
        }
        assertTrue(review.due(farm,1,2400,Map.of("companyCarrots",5),choices,seen),"actual resources still justify review");
    }
    @Test void authorityChangeOrTimeRollbackDoesNotInheritAcknowledgedDemand() {
        var review=new EmeraldEnterpriseReview();var farm=UUID.randomUUID();var owner=UUID.randomUUID();
        var demand=external(farm,owner,UUID.randomUUID(),new EmeraldEnterpriseMarketMemory(true,UUID.randomUUID()));
        var facts=Map.<String,Object>of("companyCarrots",4);var choices=Map.of("WAIT","Wait");
        review.pause(farm,1,100,facts,choices,demand);review.pause(farm,2,200,facts,choices,Map.of());
        assertTrue(review.due(farm,2,1200,facts,choices,demand));
        review.pause(farm,2,1200,facts,choices,demand);review.pause(farm,2,50,facts,choices,Map.of());
        assertTrue(review.due(farm,2,100,facts,choices,demand));
    }
    private static EmeraldEnterpriseBrainState.Event market(UUID farm,UUID owner,UUID round,EmeraldEnterpriseMarketMemory memory) {
        return new EmeraldEnterpriseBrainState.Event(100,farm,owner,"MARKET:"+round,memory.encoded(),"jev-market-facts");
    }
    private static Map<String,Object> external(UUID farm,UUID owner,UUID round,EmeraldEnterpriseMarketMemory memory) {
        return EmeraldEnterpriseReview.externalFacts(List.of(market(farm,owner,round,memory)),farm,owner);
    }
}
