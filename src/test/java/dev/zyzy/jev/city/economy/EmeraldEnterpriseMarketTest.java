package dev.zyzy.jev.city.economy;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;
import dev.zyzy.jev.network.JevHttpClient;
import dev.zyzy.jev.city.ResidentFoodState;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.BuiltinRegistries;
import net.minecraft.registry.RegistryWrapper;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class EmeraldEnterpriseMarketTest {
    @Test void largeEnterpriseQuotesFitRealHttpEnvelopeWithoutBuyerWallets() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldEnterpriseMarketChecks","largeEnterpriseQuotesFitRealHttpEnvelopeWithoutBuyerWallets");
    }
    @Test void batchPreviewsNeverMoveEnterpriseStockOrBuyerCoins() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldEnterpriseMarketChecks","batchPreviewsNeverMoveEnterpriseStockOrBuyerCoins");
    }
    @Test void remainingBudgetPreservesFeasibleBuyerChoiceAndFiniteAnswerDeadline() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldEnterpriseMarketChecks","remainingBudgetPreservesFeasibleBuyerChoiceAndFiniteAnswerDeadline");
    }
    @Test void unselectedPricesAreUnknownAndCounterKeepsOriginalPostedTerms() {
        var unopened=EmeraldEnterpriseMarket.quoteFacts(0,0,0,0);
        assertTrue(unopened.containsKey("totalEmeralds"));assertNull(unopened.get("totalEmeralds"));assertNull(unopened.get("batchCarrots"));
        var beforePrice=EmeraldEnterpriseMarket.quoteFacts(4,0,0,0);
        assertEquals(4,beforePrice.get("batchCarrots"));assertNull(beforePrice.get("totalEmeralds"));
        var counter=EmeraldEnterpriseMarket.quoteFacts(2,0,4,3);
        assertNull(counter.get("totalEmeralds"));assertEquals(3,counter.get("originalPrice"));assertEquals(4,counter.get("originalCarrots"));
        var priced=EmeraldEnterpriseMarket.quoteFacts(2,1,4,3);
        assertEquals(1,priced.get("totalEmeralds"));assertEquals(2,priced.get("batchCarrots"));
    }
    @Test void conditionalPriceCannotOverrideWaitAndProceedNeverDefaultsPrice(){
        var wait=new dev.zyzy.jev.network.JevChoiceAnswer("WAIT",0.7,Map.of("WAIT",0.7,"PROCEED",0.3),"jev",12,3);
        var proceed=new dev.zyzy.jev.network.JevChoiceAnswer("PROCEED",0.7,Map.of("WAIT",0.3,"PROCEED",0.7),"jev",12,3);
        var conditional=new dev.zyzy.jev.network.JevChoiceAnswer("PRICE_128",1,Map.of("PRICE_128",1.0),"jev",12,3);
        var prices=EmeraldEnterpriseMarket.priceChoices(1);
        assertEquals(0,EmeraldEnterpriseMarket.approvedPrice(new dev.zyzy.jev.network.JevBusinessDecision(wait,Map.of("PROCEED",conditional)),prices));
        assertEquals(0,EmeraldEnterpriseMarket.approvedPrice(new dev.zyzy.jev.network.JevBusinessDecision(wait,Map.of()),prices));
        assertEquals(128,EmeraldEnterpriseMarket.approvedPrice(new dev.zyzy.jev.network.JevBusinessDecision(proceed,Map.of("PROCEED",conditional)),prices));
        assertThrows(IllegalArgumentException.class,()->EmeraldEnterpriseMarket.approvedPrice(new dev.zyzy.jev.network.JevBusinessDecision(proceed,Map.of()),prices));
        assertThrows(IllegalArgumentException.class,()->EmeraldEnterpriseMarket.approvedPrice(new dev.zyzy.jev.network.JevBusinessDecision(proceed,Map.of("PROCEED",conditional)),Map.of("PRICE_1","1")));
    }
    @Test void conditionalLotCannotOverrideWaitOrSelectADefaultBuyerOrBatch(){
        var wait=new dev.zyzy.jev.network.JevChoiceAnswer("WAIT",0.7,Map.of("WAIT",0.7,"PROCEED",0.3),"jev",12,3);
        var proceed=new dev.zyzy.jev.network.JevChoiceAnswer("PROCEED",0.7,Map.of("WAIT",0.3,"PROCEED",0.7),"jev",12,3);
        var conditional=new dev.zyzy.jev.network.JevChoiceAnswer("LOT_2_64",1,Map.of("LOT_2_64",1.0),"jev",12,3);
        var lots=EmeraldEnterpriseMarket.lotChoices(64,2);
        assertNull(EmeraldEnterpriseMarket.approvedLot(new dev.zyzy.jev.network.JevBusinessDecision(wait,Map.of("PROCEED",conditional)),lots));
        assertNull(EmeraldEnterpriseMarket.approvedLot(new dev.zyzy.jev.network.JevBusinessDecision(wait,Map.of()),lots));
        assertEquals(new EmeraldEnterpriseMarket.LotSelection(1,64),EmeraldEnterpriseMarket.approvedLot(new dev.zyzy.jev.network.JevBusinessDecision(proceed,Map.of("PROCEED",conditional)),lots));
        assertThrows(IllegalArgumentException.class,()->EmeraldEnterpriseMarket.approvedLot(new dev.zyzy.jev.network.JevBusinessDecision(proceed,Map.of()),lots));
        assertThrows(IllegalArgumentException.class,()->EmeraldEnterpriseMarket.approvedLot(new dev.zyzy.jev.network.JevBusinessDecision(proceed,Map.of("PROCEED",conditional)),EmeraldEnterpriseMarket.lotChoices(64,1)),"an ASK cannot quote to a second resident");
    }
    @Test void independentBuyerCannotReceiveOperatorPrivateContextEvenWhenTheValueIsUnknown(){
        for(var field:List.of("goal","ownNeeds","ownFoodHistory","ownMealClock","actualBusiness","recentOwnActions","enterpriseEmeralds",
                "enterpriseCarrots","availableCompanyCarrots","cashOperatingSales","cashOperatingWages","cashOperatingPurchases",
                "reservedWages","employmentEnabled","currentCashUses","ownProductionAvailability","ownYieldSeedAvailability")){
            var facts=new LinkedHashMap<String,Object>();facts.put("role","independent-buyer");facts.put(field,null);
            assertThrows(IllegalArgumentException.class,()->EmeraldEnterpriseMarket.marketObservation(facts));
        }
        var buyer=EmeraldEnterpriseMarket.marketObservation(Map.of("role","independent-buyer","walletEmeralds",6,
                "privateCarrots",1,"plantingReserve",1,"consumableCarrots",0,"mealPending",true));
        assertEquals(6,buyer.get("walletEmeralds"));assertTrue((boolean)buyer.get("mealPending"));
        assertThrows(UnsupportedOperationException.class,()->buyer.put("goal","OWN_FOOD"));
        var buyerFood=EmeraldEnterpriseMarket.buyerFood(UUID.randomUUID(),EmeraldFoodObservationFixtures.fullTiming());
        assertEquals(buyerFood,EmeraldEnterpriseMarket.marketObservation(Map.of("role","independent-buyer","buyerFood",buyerFood)).get("buyerFood"));
        for(Object value:List.of(buyerFood,"unknown"))assertThrows(IllegalArgumentException.class,
                ()->EmeraldEnterpriseMarket.marketObservation(Map.of("role","enterprise-seller","buyerFood",value)));
    }
    @Test void sellerContextKeepsOnlyCurrentGoalAndPreservesUnknownSeedAccounting(){
        var actor=UUID.randomUUID();var e=new EmeraldEnterpriseState.Enterprise(UUID.randomUUID(),UUID.randomUUID(),actor,actor,
                new net.minecraft.util.math.BlockPos(0,64,2),new net.minecraft.util.math.BlockPos(1,64,2),
                List.of(new net.minecraft.util.math.BlockPos(3,64,2)),true,2);
        var needs=new LinkedHashMap<String,Object>();needs.put("ownEmeralds",4);needs.put("mealPending",true);
        var stats=new EmeraldEnterpriseState.Stats(4,0,2,1,1,0,1,4,4,3);
        var current=new EmeraldEnterpriseBrainState.Plan(actor,2,EmeraldEnterpriseGoal.OWN_FOOD,10,"jev");
        var context=EmeraldEnterpriseService.operatorMarketContext(e,current,20,needs,stats,List.of(),false,0,"crop-growing");
        assertEquals("OWN_FOOD",context.get("goal"));var business=(Map<?,?>)context.get("actualBusiness");
        assertEquals("unknown",business.get("seedContributed"));assertEquals("unknown",business.get("netCarrotsToOwner"));
        assertEquals(3L,business.get("netCarrotsProduced"));assertEquals(0L,business.get("operatingEmeraldResult"));
        needs.put("ownEmeralds",999);assertEquals(4,((Map<?,?>)context.get("ownNeeds")).get("ownEmeralds"));
        for(var plan:List.of(new EmeraldEnterpriseBrainState.Plan(actor,1,current.goal(),10,"jev"),
                new EmeraldEnterpriseBrainState.Plan(UUID.randomUUID(),2,current.goal(),10,"jev"),
                new EmeraldEnterpriseBrainState.Plan(actor,2,current.goal(),21,"jev")))
            assertEquals("unselected",EmeraldEnterpriseService.operatorMarketContext(e,plan,20,needs,stats,List.of(),false,0,"crop-growing").get("goal"));
    }
    @Test void buyerCashFlowMustBelongToItsFoodSubjectAndSellerKeepsItInsideOwnNeeds(){
        var buyer=UUID.randomUUID();var owner=UUID.randomUUID();
        var buyerFlow=EmeraldCashFlowObservationFixtures.full(buyer);var ownerFlow=EmeraldCashFlowObservationFixtures.full(owner);
        var facts=new LinkedHashMap<String,Object>();facts.put("role","independent-buyer");
        facts.put("buyerFood",EmeraldEnterpriseMarket.buyerFood(buyer,EmeraldFoodObservationFixtures.fullTiming()));
        facts.put("ownCashFlow",buyerFlow);facts.put("income",buyerFlow.get("income"));facts.put("expense",buyerFlow.get("expense"));
        var observation=EmeraldEnterpriseMarket.marketObservation(facts);
        assertEquals(buyerFlow,observation.get("ownCashFlow"));assertEquals(buyerFlow.get("income"),observation.get("income"));
        facts.put("ownCashFlow",ownerFlow);assertThrows(IllegalArgumentException.class,()->EmeraldEnterpriseMarket.marketObservation(facts));
        facts.put("ownCashFlow",null);assertThrows(IllegalArgumentException.class,()->EmeraldEnterpriseMarket.marketObservation(facts));
        facts.put("ownCashFlow",buyerFlow);facts.remove("buyerFood");assertThrows(IllegalArgumentException.class,()->EmeraldEnterpriseMarket.marketObservation(facts));
        for(Object value:List.of(buyerFlow,"unknown"))
            assertThrows(IllegalArgumentException.class,()->EmeraldEnterpriseMarket.marketObservation(Map.of("role","enterprise-seller","ownCashFlow",value)));
        var ownNeeds=Map.of("ownCashFlow",ownerFlow);
        var seller=EmeraldEnterpriseMarket.marketObservation(Map.of("role","enterprise-seller","ownNeeds",ownNeeds));
        assertEquals(ownNeeds,seller.get("ownNeeds"));assertFalse(seller.containsKey("ownCashFlow"));
        assertThrows(IllegalArgumentException.class,()->EmeraldEnterpriseMarket.marketObservation(Map.of("role","independent-buyer","ownNeeds",ownNeeds)));
    }
}

class EmeraldEnterpriseMarketChecks {
    private static RegistryWrapper.WrapperLookup lookup;
    static void initializeRegistries() {SharedConstants.createGameVersion();Bootstrap.initialize();lookup=BuiltinRegistries.createWrapperLookup();}
    void remainingBudgetPreservesFeasibleBuyerChoiceAndFiniteAnswerDeadline() {
        var three=EmeraldEnterpriseMarket.lotChoices(4,List.of(true,false),3);
        assertEquals(Set.of("LOT_1_1","LOT_1_2","LOT_1_3","LOT_1_4"),three.keySet());
        var reversed=EmeraldEnterpriseMarket.lotChoices(4,List.of(false,true),3);
        assertEquals(Set.of("LOT_2_1","LOT_2_2","LOT_2_3","LOT_2_4"),reversed.keySet(),"budget filtering preserves each public buyer alias");
        var four=EmeraldEnterpriseMarket.lotChoices(4,List.of(true,false),4);
        assertEquals(8,four.size());assertTrue(four.containsKey("LOT_1_1"));assertTrue(four.containsKey("LOT_2_4"));
        assertTrue(EmeraldEnterpriseMarket.lotChoices(4,List.of(true,false),2).isEmpty());
        assertTrue(EmeraldEnterpriseMarket.lotChoices(4,List.of(false,false),3).isEmpty());
        assertTrue(EmeraldEnterpriseMarket.lotChoices(0,List.of(true,false),4).isEmpty(),"budget never creates sale goods");
        long started=8_000_000_000L;
        assertTrue(EmeraldEnterpriseMarket.answerCurrent(100,140,started,started+2_000_000_000L));
        assertFalse(EmeraldEnterpriseMarket.answerCurrent(100,141,started,started+1_000_000_000L),"already completed future still needs a fresh application tick");
        assertFalse(EmeraldEnterpriseMarket.answerCurrent(100,101,started,started+2_000_000_001L),"a frozen game clock cannot extend the wall-clock answer deadline");
        assertFalse(EmeraldEnterpriseMarket.answerCurrent(100,99,started,started));
        assertFalse(EmeraldEnterpriseMarket.answerCurrent(100,100,started,started-1));
        assertFalse(EmeraldEnterpriseMarket.answerCurrent(-1,100,started,started));
    }
    void batchPreviewsNeverMoveEnterpriseStockOrBuyerCoins() {
        var stock=new SimpleInventory(27);var wallet=new SimpleInventory(8);
        stock.setStack(0,new ItemStack(Items.CARROT,64));wallet.setStack(0,new ItemStack(Items.EMERALD,1));
        var beforeStock=stock.toNbtList(lookup).copy();var beforeWallet=wallet.toNbtList(lookup).copy();
        assertTrue(EmeraldEnterpriseMarket.executable(wallet,stock,64,1),"whole batch can have a fractional unit price without fractional coin balances");
        assertFalse(EmeraldEnterpriseMarket.executable(wallet,stock,64,2));
        assertFalse(EmeraldEnterpriseMarket.executable(wallet,stock,65,1));
        assertEquals(beforeStock,stock.toNbtList(lookup));assertEquals(beforeWallet,wallet.toNbtList(lookup));
        var result=EmeraldInventoryTrade.trade(wallet,stock,64,1);
        assertTrue(result.traded());assertEquals(0,ResidentFoodState.carrots(stock));
        assertEquals(64,ResidentFoodState.carrots(wallet));
        assertEquals(1,EmeraldAccountService.countEmeralds(stock).emeraldCount());
        assertEquals(0,EmeraldAccountService.countEmeralds(wallet).emeraldCount());
        assertFalse(EmeraldEnterpriseMarket.executable(wallet,stock,64,1),"a second purchase cannot repeat the physical sale");
    }
    void largeEnterpriseQuotesFitRealHttpEnvelopeWithoutBuyerWallets() throws Exception {
        var city=UUID.randomUUID();var economy=new EmeraldEconomyState();
        for(int i=0;i<8;i++){economy.traded(city,200000L+i,64,128);economy.recordFeedback(city,200100L+i,64,128,"NAVIGATION_UNAVAILABLE",EmeraldEconomyState.TermsOrigin.BUYER_COUNTER);}
        var own=new LinkedHashMap<String,Object>();own.put("schema","emerald-enterprise-market-v1");
        own.put("role","enterprise-seller");own.put("phase","LOT");own.putAll(EmeraldEnterpriseMarket.quoteFacts(0,0,0,0));
        own.put("recentTrades",economy.marketHistory(city));
        own.put("publicResponses",economy.marketFeedback(city));own.put("futureIncomeForecast","unknown");
        own.put("enterpriseEmeralds",1728);own.put("enterpriseCarrots",1728);own.put("availableCompanyCarrots",1728);
        own.put("enterpriseInventoryValueEmeralds","unknown until actual sale; seed has physical cost");
        own.put("cashOperatingSales",Long.MAX_VALUE);own.put("cashOperatingWages",Long.MAX_VALUE);
        own.put("cashOperatingPurchases",Long.MAX_VALUE);own.put("capitalIsNotSales",true);
        var actor=UUID.randomUUID();var enterprise=new EmeraldEnterpriseState.Enterprise(UUID.randomUUID(),city,actor,actor,
                new net.minecraft.util.math.BlockPos(0,64,2),new net.minecraft.util.math.BlockPos(1,64,2),
                List.of(new net.minecraft.util.math.BlockPos(3,64,2)),true,2);
        var plan=new EmeraldEnterpriseBrainState.Plan(actor,2,EmeraldEnterpriseGoal.PRESERVE_ASSETS,200000,"jev");
        var needs=EmeraldEnterpriseService.personalFacts(512,512,1,true,"minecraft:leatherworker",EmeraldFoodObservationFixtures.fullTiming(),EmeraldCashFlowObservationFixtures.full(actor));
        var business=new EmeraldEnterpriseState.Stats(Long.MAX_VALUE,Long.MAX_VALUE,Long.MAX_VALUE,Long.MAX_VALUE,Long.MAX_VALUE,
                Long.MAX_VALUE,Long.MAX_VALUE,Long.MAX_VALUE,Long.MAX_VALUE,Long.MAX_VALUE,0L);
        var events=new ArrayList<EmeraldEnterpriseBrainState.Event>();
        for(int i=0;i<4;i++){
            events.add(new EmeraldEnterpriseBrainState.Event(200000+i,enterprise.id(),actor,"PRODUCE","selected","jev"));
            events.add(new EmeraldEnterpriseBrainState.Event(200000+i,enterprise.id(),actor,"JOB",
                    "Result[started=true, reason=started, jobId="+UUID.randomUUID()+"]","jev-authorized"));
        }
        own.putAll(EmeraldEnterpriseService.operatorMarketContext(enterprise,plan,200010,needs,business,events,true,64,"worker-controller-busy; age=0..7/7; known=31/32"));
        own.put("visibleBuyers",List.of(Map.of("label","buyer_1","residentId",UUID.randomUUID().toString(),"profession","minecraft:leatherworker","privateResources","unknown"),
                Map.of("label","buyer_2","residentId",UUID.randomUUID().toString(),"profession","minecraft:leatherworker","privateResources","unknown")));
        var priceState=new LinkedHashMap<>(own);priceState.put("phase","PRICE");
        priceState.putAll(EmeraldEnterpriseMarket.quoteFacts(64,0,0,0));priceState.remove("visibleBuyers");
        var inquiryState=new LinkedHashMap<>(own);
        inquiryState.put("visibleBuyers",List.of(Map.of("label","buyer_1","residentId",UUID.randomUUID().toString(),"profession","minecraft:leatherworker","privateResources","unknown")));
        inquiryState.put("buyerRequest",Map.of("buyer","buyer_1","expressedChoice","ASK_QUOTE","purchaseAccepted",false));
        var inquiryPriceState=new LinkedHashMap<>(priceState);inquiryPriceState.put("buyerRequest",inquiryState.get("buyerRequest"));
        var onePriceState=new LinkedHashMap<>(priceState);onePriceState.putAll(EmeraldEnterpriseMarket.quoteFacts(1,0,0,0));
        var inquiryPriceOneState=new LinkedHashMap<>(onePriceState);inquiryPriceOneState.put("buyerRequest",inquiryState.get("buyerRequest"));
        var counterState=new LinkedHashMap<>(priceState);counterState.put("phase","SELL_COUNTER");counterState.putAll(EmeraldEnterpriseMarket.quoteFacts(32,64,64,128));
        var lots=new LinkedHashMap<>(EmeraldEnterpriseMarket.lotChoices(1728,2));lots.put("WAIT","Cancel this negotiation without moving money or food.");
        assertEquals(129,lots.size());
        assertFalse(lots.containsKey("LOT_3_1"));assertFalse(lots.containsKey("LOT_2_65"));
        var prices=new LinkedHashMap<>(EmeraldEnterpriseMarket.priceChoices(64));prices.put("WAIT","Cancel this negotiation without moving money or food.");
        var onePrices=new LinkedHashMap<>(EmeraldEnterpriseMarket.priceChoices(1));onePrices.put("WAIT","Cancel this negotiation without moving money or food.");
        assertEquals(EmeraldMarketService.priceChoices(1).keySet(),EmeraldEnterpriseMarket.priceChoices(1).keySet());
        var wire=new AtomicReference<byte[]>();var choice=new AtomicReference<String>();
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);var executor=Executors.newVirtualThreadPerTaskExecutor();server.setExecutor(executor);
        server.createContext("/",exchange->{
            var bytes=exchange.getRequestBody().readAllBytes();wire.set(bytes);
            var request=JsonParser.parseString(new String(bytes,StandardCharsets.UTF_8)).getAsJsonObject();
            var probabilities=new JsonObject();for(var key:request.getAsJsonObject("questions").getAsJsonObject("action").getAsJsonObject("criteria").keySet()) probabilities.addProperty(key,key.equals(choice.get())?1:0);
            var answer=new JsonObject();answer.addProperty("type","choice");answer.addProperty("choice",choice.get());answer.addProperty("confidence",1);answer.add("probabilities",probabilities);
            var answers=new JsonObject();answers.add("action",answer);
            if(request.getAsJsonObject("questions").has("amount_PROCEED")){
                boolean refused=choice.get().equals("WAIT");String conditional=refused?"LOT_1_64":choice.get();
                var approval=new JsonObject();approval.addProperty("type","choice");approval.addProperty("choice",refused?"WAIT":"PROCEED");approval.addProperty("confidence",1);
                var approvalProbabilities=new JsonObject();approvalProbabilities.addProperty("PROCEED",refused?0:1);approvalProbabilities.addProperty("WAIT",refused?1:0);approval.add("probabilities",approvalProbabilities);answers.add("action",approval);
                var conditionalProbabilities=new JsonObject();for(var key:request.getAsJsonObject("questions").getAsJsonObject("amount_PROCEED").getAsJsonObject("criteria").keySet())conditionalProbabilities.addProperty(key,key.equals(conditional)?1:0);
                answer.addProperty("choice",conditional);answer.add("probabilities",conditionalProbabilities);answers.add("amount_PROCEED",answer);
            }
            var response=new JsonObject();response.addProperty("model",JevHttpClient.MODEL);response.add("answers",answers);
            var usage=new JsonObject();usage.addProperty("input_tokens",1);usage.addProperty("output_tokens",1);response.add("usage",usage);
            var reply=response.toString().getBytes(StandardCharsets.UTF_8);exchange.sendResponseHeaders(200,reply.length);try(var output=exchange.getResponseBody()){output.write(reply);}
        });server.start();
        try(var client=new JevHttpClient(URI.create("http://127.0.0.1:"+server.getAddress().getPort()),"enterprise-local-envelope",JevHttpClient.MODEL,Duration.ofSeconds(2))) {
            var inquiryLots=new LinkedHashMap<>(EmeraldEnterpriseMarket.lotChoices(1728,1));
            inquiryLots.put("WAIT","Cancel this negotiation without moving money or food.");
            assertEquals(65,inquiryLots.size());
            assertFalse(inquiryLots.containsKey("LOT_2_1"),"a requested quote must not be redirected to a second buyer");
            var counters=Map.of("ACCEPT","Sell 32 enterprise carrots for 64 total Emeralds.","DECLINE","Refuse; keep enterprise assets.","WAIT","Cancel this negotiation without moving money or food.");
            var originals=List.of(lots,prices,inquiryLots,prices,onePrices,counters,onePrices);var cases=new ArrayList<>(originals);cases.addAll(originals);
            var selected=List.of("LOT_2_64","PRICE_1","WAIT","PRICE_128","PRICE_128","DECLINE","PRICE_128");
            var states=new ArrayList<Map<String,Object>>(List.of(own,priceState,inquiryState,inquiryPriceState,onePriceState,counterState,inquiryPriceOneState));
            var marketRounds=EmeraldEnterpriseService.recentActions(MarketMemoryTestFixtures.events(enterprise.id(),actor),enterprise.id(),actor);
            for(var original:List.copyOf(states)){var withMemory=new LinkedHashMap<>(original);withMemory.put("recentOwnActions",marketRounds);states.add(withMemory);}
            var fields=List.of("LOT_INSTRUCTIONS","PRICE_INSTRUCTIONS","INQUIRY_LOT_INSTRUCTIONS","PRICE_INSTRUCTIONS","PRICE_INSTRUCTIONS","COUNTER_INSTRUCTIONS","PRICE_INSTRUCTIONS");
            for(int index=0;index<cases.size();index++) {
                int phaseIndex=index%7;choice.set(selected.get(phaseIndex));wire.set(null);
                var field=EmeraldEnterpriseMarket.class.getDeclaredField(fields.get(phaseIndex));field.setAccessible(true);
                var observation=EmeraldEnterpriseMarket.marketObservation(states.get(index));
                boolean pricePhase=phaseIndex==1||phaseIndex==3||phaseIndex==4||phaseIndex==6;
                boolean lotPhase=phaseIndex==0||phaseIndex==2;
                if(pricePhase){
                    var priceOptions=new LinkedHashMap<>(cases.get(index));priceOptions.remove("WAIT");
                    var decision=client.evaluatePriceChoice(observation,priceOptions,(String)field.get(null)).get(3,TimeUnit.SECONDS);
                    assertEquals("PROCEED",decision.action().choice());assertEquals(selected.get(phaseIndex),decision.quantities().get("PROCEED").choice());
                }else if(lotPhase){
                    var lotOptions=new LinkedHashMap<>(cases.get(index));lotOptions.remove("WAIT");
                    var decision=client.evaluateLotChoice(observation,lotOptions,(String)field.get(null)).get(3,TimeUnit.SECONDS);
                    assertEquals(phaseIndex==2?"WAIT":"PROCEED",decision.action().choice());
                    var approved=EmeraldEnterpriseMarket.approvedLot(decision,lotOptions);
                    if(phaseIndex==2)assertNull(approved);else assertEquals(new EmeraldEnterpriseMarket.LotSelection(1,64),approved);
                }else assertEquals(selected.get(phaseIndex),client.evaluateChoice(observation,cases.get(index),(String)field.get(null)).get(3,TimeUnit.SECONDS).choice());
                assertNotNull(wire.get());assertTrue(wire.get().length<=JevHttpClient.MAX_REQUEST_BYTES,"complete personal history and enterprise candidates must fit the request bound: "+wire.get().length);
                System.out.println("enterprise-http-"+fields.get(phaseIndex)+(index>=7?"-market-memory":"")+"-bytes="+wire.get().length);
                var json=JsonParser.parseString(new String(wire.get(),StandardCharsets.UTF_8)).getAsJsonObject();
                var state=json.getAsJsonObject("state");assertFalse(state.has("walletEmeralds"));
                assertEquals(states.get(index).get("ownProductionAvailability"),state.get("ownProductionAvailability").getAsString());
                assertEquals(1728,state.get("availableCompanyCarrots").getAsInt());
                assertEquals("PRESERVE_ASSETS",state.get("goal").getAsString());assertEquals(needs.size(),state.getAsJsonObject("ownNeeds").size());
                EmeraldFoodObservationFixtures.assertWire(state.getAsJsonObject("ownNeeds"),needs);
                assertEquals(14,state.getAsJsonObject("actualBusiness").size());
                for(var name:List.of("recentTrades","publicResponses","recentOwnActions")){
                    var table=state.getAsJsonObject(name);assertEquals(name.equals("recentOwnActions")?4:8,table.getAsJsonArray("rows").size());
                    var raw=(List<?>)states.get(index).get(name);var columns=table.getAsJsonArray("columns");var actualKeys=new HashSet<String>();
                    columns.forEach(v->actualKeys.add(v.getAsString()));var expectedKeys=new HashSet<String>();
                    raw.forEach(row->((Map<?,?>)row).keySet().forEach(k->expectedKeys.add(k.toString())));assertEquals(expectedKeys,actualKeys);
                    for(int row=0;row<raw.size();row++)for(int column=0;column<columns.size();column++){
                        Object value=((Map<?,?>)raw.get(row)).get(columns.get(column).getAsString());
                        var expectedValue=JsonParser.parseString(new com.google.gson.GsonBuilder().serializeNulls().create().toJson(value));
                        var actualValue=table.getAsJsonArray("rows").get(row).getAsJsonArray().get(column).deepCopy();
                        if(columns.get(column).getAsString().equals("steps")&&table.has("stepLabels"))for(var step:actualValue.getAsJsonArray()){
                            var pair=step.getAsJsonArray();pair.set(0,table.getAsJsonArray("stepLabels").get(pair.get(0).getAsInt()));
                        }
                        assertEquals(expectedValue,actualValue);
                    }
                }
                if(pricePhase){
                    var questions=json.getAsJsonObject("questions");assertEquals(Set.of("PROCEED","WAIT"),questions.getAsJsonObject("action").getAsJsonObject("criteria").keySet());
                    assertEquals(EmeraldEnterpriseMarket.priceChoices(1).keySet(),questions.getAsJsonObject("amount_PROCEED").getAsJsonObject("criteria").keySet());
                }else if(lotPhase){
                    var questions=json.getAsJsonObject("questions");assertEquals(Set.of("PROCEED","WAIT"),questions.getAsJsonObject("action").getAsJsonObject("criteria").keySet());
                    var expected=new HashSet<>(cases.get(index).keySet());expected.remove("WAIT");
                    assertEquals(expected,questions.getAsJsonObject("amount_PROCEED").getAsJsonObject("criteria").keySet());
                    assertEquals(phaseIndex==0?128:64,questions.getAsJsonObject("amount_PROCEED").getAsJsonObject("criteria").size());
                }else assertEquals(cases.get(index).keySet(),json.getAsJsonObject("questions").getAsJsonObject("action").getAsJsonObject("criteria").keySet());
                if(phaseIndex==2||phaseIndex==3||phaseIndex==6)assertFalse(state.getAsJsonObject("buyerRequest").get("purchaseAccepted").getAsBoolean());
                else assertFalse(state.has("buyerRequest"));
                if(phaseIndex==0||phaseIndex==2) {
                    assertEquals(phaseIndex==0?2:1,state.getAsJsonArray("visibleBuyers").size());
                    assertEquals("unknown",state.getAsJsonArray("visibleBuyers").get(0).getAsJsonObject().get("privateResources").getAsString());
                } else {
                    assertFalse(state.has("visibleBuyers"));assertEquals(phaseIndex==5?"SELL_COUNTER":"PRICE",state.get("phase").getAsString());
                    assertEquals(phaseIndex==4||phaseIndex==6?1:phaseIndex==5?32:64,state.get("batchCarrots").getAsInt());
                    if(phaseIndex==5){assertEquals(64,state.get("totalEmeralds").getAsInt());assertEquals(128,state.get("originalPrice").getAsInt());}
                    else assertTrue(state.get("totalEmeralds").isJsonNull());
                }
            }
        } finally {server.stop(0);executor.shutdownNow();}
    }
}
