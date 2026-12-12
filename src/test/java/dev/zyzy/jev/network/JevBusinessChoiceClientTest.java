package dev.zyzy.jev.network;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;

/** Ordinary local protocol checks only; never sends a paid request. */
class JevBusinessChoiceClientTest {
    private static final String INSTRUCTIONS="Independently choose one private business action using actual resources and your own needs. WAIT or HOLD keeps all assets; STOP disables future business. Each feasible transfer has a separate hypothetical integer amount over the same state. Only the selected action's amount is applied after Java checks; other answers cannot authorize execution or see one another. No action, quantity, investment ratio, price or profit is mandated; wages require a separate accepted contract and real delivery.";
    private static final Map<String,String> ACTIONS=Map.of("WAIT","Wait.","HOLD","Hold.","STOP","Stop.","INVEST","Contribute cash.","SEED","Contribute seed.");
    private static final Map<String,Map<String,String>> AMOUNTS=Map.of("INVEST",Map.of("1","1","2","2"),"SEED",Map.of("1","1","4","4"));
    private HttpServer server;
    private JevHttpClient client;
    private ExecutorService executor;
    private final AtomicReference<String> response=new AtomicReference<>();
    private final AtomicReference<byte[]> wire=new AtomicReference<>();
    private final AtomicInteger requests=new AtomicInteger();
    @BeforeEach void setup() throws Exception {
        server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);executor=Executors.newVirtualThreadPerTaskExecutor();server.setExecutor(executor);
        server.createContext("/",exchange->{requests.incrementAndGet();wire.set(exchange.getRequestBody().readAllBytes());
            byte[] bytes=response.get().getBytes(StandardCharsets.UTF_8);exchange.sendResponseHeaders(200,bytes.length);
            try(var output=exchange.getResponseBody()){output.write(bytes);}});server.start();
        client=new JevHttpClient(URI.create("http://127.0.0.1:"+server.getAddress().getPort()),"business-loopback-secret",JevHttpClient.MODEL,Duration.ofSeconds(2));
        response.set(answer("SEED",ACTIONS,AMOUNTS));
    }
    @AfterEach void cleanup(){client.close();server.stop(0);executor.shutdownNow();}

    @Test void actionAndIndependentAmountsUseOneRequestAndImmutableSnapshotAndOneUsage() throws Exception {
        var state=new LinkedHashMap<String,Object>();state.put("privateCarrots",4);state.put("transfers",transfers(AMOUNTS.keySet()));
        var actions=new LinkedHashMap<>(ACTIONS);var quantities=new LinkedHashMap<String,Map<String,String>>();
        AMOUNTS.forEach((key,value)->quantities.put(key,new LinkedHashMap<>(value)));
        var pending=client.evaluateBusinessChoice(state,actions,quantities,INSTRUCTIONS);
        state.put("privateCarrots",999);actions.put("NEW_ACTION","new");quantities.get("SEED").put("3","3");
        var result=pending.get(3,TimeUnit.SECONDS);
        assertEquals("SEED",result.action().choice());assertEquals("4",result.quantities().get("SEED").choice());
        assertEquals("2",result.quantities().get("INVEST").choice());assertEquals(61,result.inputTokens());assertEquals(17,result.outputTokens());
        assertEquals(JevHttpClient.MODEL,result.model());assertEquals(1,requests.get());
        assertThrows(UnsupportedOperationException.class,()->result.quantities().clear());
        assertThrows(UnsupportedOperationException.class,()->result.quantities().get("SEED").probabilities().clear());
        var root=JsonParser.parseString(new String(wire.get(),StandardCharsets.UTF_8)).getAsJsonObject();
        assertEquals(4,root.getAsJsonObject("state").get("privateCarrots").getAsInt());
        var questions=root.getAsJsonObject("questions");assertEquals(Set.of("action","amount_INVEST","amount_SEED"),questions.keySet());
        assertEquals(ACTIONS.keySet(),questions.getAsJsonObject("action").getAsJsonObject("criteria").keySet());
        assertEquals(AMOUNTS.get("SEED").keySet(),questions.getAsJsonObject("amount_SEED").getAsJsonObject("criteria").keySet());
        for(String operation:AMOUNTS.keySet()){
            String text=questions.getAsJsonObject("amount_"+operation).get("instructions").getAsString();
            assertTrue(text.contains("If "+operation));assertTrue(text.contains("transfers."+operation));
            assertTrue(text.length()<=130);
        }
        assertFalse(new String(wire.get(),StandardCharsets.UTF_8).contains("business-loopback-secret"));
    }
    @Test void woodMaterialActionsKeepFourIndependentBoundedAmountsAndWaitInActualProductionHttp()throws Exception{
        // Complete synthetic legal inputs shaped from VillagerController.woodFacts and WoodMaterialWork.tick.
        // No ServerWorld/real resident or field observation is claimed by this local HTTP fixture.
        var kinds=List.of("HARVEST","PICKUP","PLANT","PLANKS");var items=List.of("minecraft:oak_log","minecraft:oak_sapling","minecraft:oak_sapling","minecraft:oak_planks");
        var actions=new LinkedHashMap<String,String>();actions.put("WAIT","Keep food/survival and ordinary choices available; no material action.");
        var amounts=new LinkedHashMap<String,Map<String,String>>();var candidates=new LinkedHashMap<String,Object>();
        for(int i=0;i<4;i++){
            String key="M"+i;int maximum=i==1?8:1;actions.put(key,kinds.get(i)+" one explicitly authorized material action, not an order to repeat.");
            var count=new LinkedHashMap<String,String>();for(int n=1;n<=maximum;n++)count.put(""+n,""+n);amounts.put(key,count);
            var candidate=new LinkedHashMap<String,Object>();candidate.put("candidate",key);candidate.put("action",kinds.get(i));candidate.put("item",items.get(i));
            candidate.put("source",i==3?"own-inventory":"current-authorized-resource-and-nearby-world-read");candidate.put("distance",i==3?0:24);if(i==3){candidate.put("input",Map.of("minecraft:oak_log",1));candidate.put("output",Map.of("minecraft:oak_planks",4));}candidate.put("maximum",maximum);candidate.put("handWorkTicks",i==0?60:0);
            if(i==0)candidate.put("access",dev.zyzy.jev.city.WoodMaterialWork.harvestAccessFacts(new net.minecraft.util.math.BlockPos(-401,73,1188),new net.minecraft.util.math.BlockPos(-401,70,1188),new net.minecraft.util.math.Vec3d(-400.5,73.0001,1188.5)));
            candidates.put(key,candidate);
        }
        var state=new LinkedHashMap<String,Object>();state.put("healthHp",19.0F);state.put("pendingMeal",true);
        // Four food stacks, three material stacks and one Emerald stack fit the real eight-slot inventory.
        // The portable option is one batch; old retained resource-bound 1..8-batch history stays historical.
        state.put("ownFoodMaterials",Map.of("minecraft:carrot",1,"minecraft:potato",1,"minecraft:beetroot",1,"minecraft:bread",1,"minecraft:wheat",0,"minecraft:wheat_seeds",0,"minecraft:beetroot_seeds",0));
        state.put("ownFoodPlan",Map.of("goal","FEED_SELF","revision",1024L));state.put("ownEmeralds",64L);
        state.put("ownHunger",new dev.zyzy.jev.city.ResidentHungerObservation(true,12000,12000,net.minecraft.world.Difficulty.HARD).facts());
        long captureTick=123456000L;state.put("role","personal-wood-materials");state.put("captureTick",captureTick);
        state.put("ownMaterials",Map.of("oak_log",8,"oak_sapling",1,"oak_planks",32));state.put("materialCandidates",candidates);state.put("outsideWindow",8);
        // All 64 retained rows are producible outcomes, not arbitrary schema-max strings or invented yields.
        var history=new ArrayList<Map<String,Object>>();var resource=UUID.randomUUID();var actor=UUID.randomUUID();
        for(int i=0;i<64;i++){
            String action,outcome;Map<String,Integer> moved=Map.of(),ground=Map.of();
            switch(i%8){
                case 0->{action="HARVEST";outcome="one-log-broken-native-drops-on-ground";moved=Map.of("minecraft:oak_log",1);ground=moved;}
                case 1->{action="PICKUP";outcome="actual-pickup-remainder-on-ground";moved=Map.of("minecraft:oak_sapling",8);ground=Map.of("minecraft:oak_sapling",56);}
                case 2->{action="PLANT";outcome="one-existing-sapling-consumed-stage0-planted";moved=Map.of("minecraft:oak_sapling",1);}
                case 3->{action="PLANKS";outcome="actual-shapeless-batch";moved=Map.of("minecraft:oak_log",8,"minecraft:oak_planks",32);}
                case 4->{action="WAIT";outcome="model-wait";}
                case 5->{action="CHOICE";outcome="choice-or-install-rejected";}
                case 6->{action="HARVEST";outcome="changed-expired-or-route-replaced";}
                default->{action="PICKUP";outcome="native-recalculation-unavailable";}
            }
            var result=new dev.zyzy.jev.city.WoodMaterialState.Result(actor,resource,captureTick-64000+i*1000L,action,outcome,moved,ground);
            history.add(Map.of("tick",result.tick(),"action",result.action(),"outcome",result.outcome(),"items",result.items(),"groundRemaining",result.groundRemaining()));
        }
        state.put("recentResults",history);int largestWireBytes=0;
        for(String action:List.of("M3","WAIT")){
            response.set(answer(action,actions,amounts));var result=client.evaluateMaterialChoice(state,actions,amounts,dev.zyzy.jev.city.WoodMaterialWork.INSTRUCTIONS).get(3,TimeUnit.SECONDS);
            assertEquals(action,result.action().choice());assertEquals(4,result.quantities().size());assertEquals("1",result.quantities().get("M3").choice());assertEquals(61,result.inputTokens());
            var root=JsonParser.parseString(new String(wire.get(),StandardCharsets.UTF_8)).getAsJsonObject();var captured=root.getAsJsonObject("state");
            assertEquals(new com.google.gson.GsonBuilder().serializeNulls().create().toJsonTree(state),captured,"Full personal facts, all candidate facts and every actual-shaped retained result must remain lossless");
            assertEquals(64,captured.getAsJsonArray("recentResults").size());assertEquals(4,captured.getAsJsonObject("materialCandidates").size());
            for(int i=0;i<4;i++){
                String key="M"+i;var row=captured.getAsJsonObject("materialCandidates").getAsJsonObject(key);
                assertEquals(kinds.get(i),row.get("action").getAsString());assertEquals(items.get(i),row.get("item").getAsString());
                assertEquals(amounts.get(key).keySet(),root.getAsJsonObject("questions").getAsJsonObject("amount_"+key).getAsJsonObject("criteria").keySet());
            }
            var access=captured.getAsJsonObject("materialCandidates").getAsJsonObject("M0").getAsJsonObject("access");
            assertEquals(-401,access.getAsJsonArray("target").get(0).getAsInt());assertEquals(70,access.getAsJsonArray("workFoot").get(1).getAsInt());assertEquals(73.0001,access.getAsJsonArray("aimPoint").get(1).getAsDouble());
            assertEquals(5,root.getAsJsonObject("questions").size());assertEquals(actions.keySet(),root.getAsJsonObject("questions").getAsJsonObject("action").getAsJsonObject("criteria").keySet());
            assertTrue(wire.get().length<=JevHttpClient.MAX_REQUEST_BYTES);largestWireBytes=Math.max(largestWireBytes,wire.get().length);
            if(action.equals("M3")){assertEquals("FEED_SELF",captured.getAsJsonObject("ownFoodPlan").get("goal").getAsString());assertEquals("own-inventory",captured.getAsJsonObject("materialCandidates").getAsJsonObject("M3").get("source").getAsString());assertEquals(Set.of("1"),amounts.get("M3").keySet());}
            else assertTrue(captured.get("ownFoodPlan").isJsonNull(),"Unknown plan remains null, not a newly bound UNPLANNED goal");
            state.put("ownFoodPlan",null);
        }
        assertEquals(2,requests.get());System.out.println("wood-material-complete-wire maxBytes="+largestWireBytes+" candidates=4 histories=64 personalFacts=complete synthetic=true");
    }
    @Test void waitAndHoldRetainRealHypotheticalAmountsWithoutMakingThemExecutionApproval() throws Exception {
        for(String action:List.of("WAIT","HOLD","STOP")){
            response.set(answer(action,ACTIONS,AMOUNTS));var result=client.evaluateBusinessChoice(Map.of("transfers",transfers(AMOUNTS.keySet())),ACTIONS,AMOUNTS,INSTRUCTIONS).get(3,TimeUnit.SECONDS);
            assertEquals(action,result.action().choice());assertEquals("4",result.quantities().get("SEED").choice());assertEquals("2",result.quantities().get("INVEST").choice());
            assertEquals(61,result.inputTokens());assertEquals(17,result.outputTokens());
        }
    }
    @Test void zeroFeasibleTransfersStillReturnsAGenuineActionOnly() throws Exception {
        var actions=Map.of("WAIT","Wait.","HOLD","Hold.","STOP","Stop.");response.set(answer("HOLD",actions,Map.of()));
        var result=client.evaluateBusinessChoice(Map.of("transfers",Map.of()),actions,Map.of(),INSTRUCTIONS).get(3,TimeUnit.SECONDS);
        assertEquals("HOLD",result.action().choice());assertTrue(result.quantities().isEmpty());assertEquals(61,result.inputTokens());
        assertEquals(Set.of("action"),JsonParser.parseString(new String(wire.get(),StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonObject("questions").keySet());
    }
    @Test void missingAnyQuestionOrInventedOrCrossQuestionCandidateRejectsWholeResponseEvenForWait() throws Exception {
        var valid=JsonParser.parseString(answer("WAIT",ACTIONS,AMOUNTS)).getAsJsonObject();
        var missing=valid.deepCopy();missing.getAsJsonObject("answers").remove("amount_SEED");
        var action=valid.deepCopy();action.getAsJsonObject("answers").getAsJsonObject("action").addProperty("choice","4");
        var amount=valid.deepCopy();amount.getAsJsonObject("answers").getAsJsonObject("amount_INVEST").addProperty("choice","4");
        var keys=valid.deepCopy();keys.getAsJsonObject("answers").getAsJsonObject("amount_SEED").getAsJsonObject("probabilities").addProperty("WAIT",0);
        var extra=valid.deepCopy();extra.getAsJsonObject("answers").add("amount_RETURN",new JsonObject());
        for(var body:List.of(missing,action,amount,keys,extra)){
            response.set(body.toString());var error=rejected(client.evaluateBusinessChoice(Map.of(),ACTIONS,AMOUNTS,INSTRUCTIONS));
            assertEquals("PROTOCOL",error.category());assertTrue(error.usageKnown());assertEquals(61,error.inputTokens());assertEquals(17,error.outputTokens());
        }
    }
    @Test void modelProbabilityConfidenceAndUsageValidationApplyToEveryRealAnswer() throws Exception {
        for(String question:List.of("action","amount_INVEST","amount_SEED")){
            var body=JsonParser.parseString(answer("SEED",ACTIONS,AMOUNTS)).getAsJsonObject();body.getAsJsonObject("answers").getAsJsonObject(question).addProperty("confidence",-0.1);
            response.set(body.toString());assertEquals("confidence",rejected(client.evaluateBusinessChoice(Map.of(),ACTIONS,AMOUNTS,INSTRUCTIONS)).diagnostic());
            body=JsonParser.parseString(answer("SEED",ACTIONS,AMOUNTS)).getAsJsonObject();
            var questionAnswer=body.getAsJsonObject("answers").getAsJsonObject(question);
            questionAnswer.getAsJsonObject("probabilities").addProperty(questionAnswer.get("choice").getAsString(),0.5);
            response.set(body.toString());var error=rejected(client.evaluateBusinessChoice(Map.of(),ACTIONS,AMOUNTS,INSTRUCTIONS));
            assertEquals("probability-total",error.diagnostic());assertTrue(error.usageKnown());assertEquals(0.5,error.probabilityTotal());
        }
        var body=JsonParser.parseString(answer("SEED",ACTIONS,AMOUNTS)).getAsJsonObject();body.addProperty("model","wrong-model");response.set(body.toString());
        assertEquals("model-mismatch",rejected(client.evaluateBusinessChoice(Map.of(),ACTIONS,AMOUNTS,INSTRUCTIONS)).diagnostic());
        body=JsonParser.parseString(answer("SEED",ACTIONS,AMOUNTS)).getAsJsonObject();body.getAsJsonObject("usage").addProperty("input_tokens",1.5);response.set(body.toString());
        var error=rejected(client.evaluateBusinessChoice(Map.of(),ACTIONS,AMOUNTS,INSTRUCTIONS));assertEquals("usage",error.diagnostic());assertFalse(error.usageKnown());
    }
    @Test void invalidTransferTablesOrOutOfRangeAmountsAndOversizeNeverSend() throws Exception {
        for(var table:List.of(Map.<String,Map<String,String>>of(),Map.of("SEED",Map.of("1","1")),
                Map.of("INVEST",Map.of("1","1"),"SEED",Map.of("WAIT","Wait.")),
                Map.of("INVEST",Map.of("65","65"),"SEED",Map.of("1","1")),
                Map.of("INVEST",Map.of("1","1"),"SEED",Map.of("01","01")),
                Map.of("INVEST",Map.of("1","1"),"SEED",Map.of("0","0"))))
            assertEquals("CONFIG",rejected(client.evaluateBusinessChoice(Map.of(),ACTIONS,table,INSTRUCTIONS)).category());
        assertEquals("OVERSIZE",rejected(client.evaluateBusinessChoice(Map.of("excess","x".repeat(JevHttpClient.MAX_REQUEST_BYTES + 1)),ACTIONS,AMOUNTS,INSTRUCTIONS)).category());
        assertEquals(0,requests.get());client.close();
        assertEquals("CANCELLED",rejected(client.evaluateBusinessChoice(Map.of(),ACTIONS,AMOUNTS,INSTRUCTIONS)).category());
    }
    @Test void allFiveTransfersKeepEvery1To64CandidateAndFullHistoryWithin8192Bytes() throws Exception {
        var operations=List.of("INVEST","SEED","TAKE_FOOD","RETURN","DISTRIBUTE");
        var actions=new LinkedHashMap<String,String>();actions.put("WAIT","Wait without moving assets.");actions.put("HOLD","Hold assets.");actions.put("STOP","Disable business.");
        var amounts=new LinkedHashMap<String,Map<String,String>>();
        for(String operation:operations){actions.put(operation,"Consider "+operation+" using actual assets.");var options=new LinkedHashMap<String,String>();for(int i=1;i<=64;i++)options.put(""+i,""+i);amounts.put(operation,options);}
        var state=new LinkedHashMap<String,Object>();state.put("schema","emerald-enterprise-business-v1");state.put("role","private-operator");state.put("transfers",transfers(amounts.keySet()));
        state.put("privateEmeralds",1728);state.put("privateCarrots",64);state.put("enterpriseEmeralds",1728);state.put("enterpriseCarrots",1728);state.put("availableCompanyCarrots",1727);
        state.put("mealPending",true);state.put("employmentEnabled",true);state.put("quoteRequestsEnabled",true);
        state.put("stats",Map.of("capitalIn",Long.MAX_VALUE,"sales",Long.MAX_VALUE,"wages",Long.MAX_VALUE,"purchases",Long.MAX_VALUE,"stockWithdrawn",Long.MAX_VALUE));
        state.put("recentTrades",Collections.nCopies(8,Map.of("tick",200000,"carrots",64,"emeralds",128)));
        state.put("publicResponses",Collections.nCopies(8,Map.of("tick",200000,"carrots",64,"emeralds",128,"response","SELLER_DECLINE")));
        state.put("recentOwnActions",Collections.nCopies(8,Map.of("tick",200000,"choice","TAKE_FOOD_64","result","moved","provider","jev-1.13.0")));
        response.set(answer("WAIT",actions,amounts));var result=client.evaluateBusinessChoice(state,actions,amounts,INSTRUCTIONS).get(3,TimeUnit.SECONDS);
        assertEquals(5,result.quantities().size());assertEquals(61,result.inputTokens());assertEquals(1,requests.get());
        var questions=JsonParser.parseString(new String(wire.get(),StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonObject("questions");assertEquals(6,questions.size());
        for(String operation:operations){var quantity=questions.getAsJsonObject("amount_"+operation);assertEquals(64,quantity.getAsJsonObject("criteria").size());assertTrue(quantity.getAsJsonObject("criteria").has("1"));assertTrue(quantity.getAsJsonObject("criteria").has("64"));assertEquals("64",result.quantities().get(operation).choice());assertTrue(quantity.get("instructions").getAsString().length()<=130);}
        assertTrue(wire.get().length<=8192);System.out.println("business-six-choice-five-times-64-envelope-bytes="+wire.get().length);
    }
    @Test void dedicatedPricePermissionAndAll128PricesShareOneRequestAndOriginalUsage() throws Exception {
        var prices=priceOptions();response.set(priceAnswer("WAIT",prices));
        var result=client.evaluatePriceChoice(Map.of("batchCarrots",1,"role","enterprise-seller"),prices,"Independently approve or refuse quoting.").get(3,TimeUnit.SECONDS);
        assertEquals("WAIT",result.action().choice());assertEquals("PRICE_128",result.quantities().get("PROCEED").choice());
        assertEquals(61,result.inputTokens());assertEquals(17,result.outputTokens());assertEquals(1,requests.get());
        var root=JsonParser.parseString(new String(wire.get(),StandardCharsets.UTF_8)).getAsJsonObject();var questions=root.getAsJsonObject("questions");
        assertEquals(Set.of("action","amount_PROCEED"),questions.keySet());
        assertEquals(Set.of("PROCEED","WAIT"),questions.getAsJsonObject("action").getAsJsonObject("criteria").keySet());
        assertEquals(prices.keySet(),questions.getAsJsonObject("amount_PROCEED").getAsJsonObject("criteria").keySet());
        assertTrue(questions.getAsJsonObject("amount_PROCEED").get("instructions").getAsString().contains("WAIT ignores it"));
        response.set(priceAnswer("PROCEED",prices));result=client.evaluatePriceChoice(Map.of(),prices,"Quote independently.").get(3,TimeUnit.SECONDS);
        assertEquals("PROCEED",result.action().choice());assertEquals("PRICE_128",result.quantities().get("PROCEED").choice());assertEquals(2,requests.get());
    }
    @Test void dedicatedPriceRejectsIncompleteCandidatesAndMalformedConditionalEvenForWait() throws Exception {
        var prices=priceOptions();var missing=new LinkedHashMap<>(prices);missing.remove("PRICE_128");
        var invalid=new LinkedHashMap<>(prices);invalid.remove("PRICE_128");invalid.put("PRICE_129","129");
        for(var options:List.of(missing,invalid))assertEquals("CONFIG",rejected(client.evaluatePriceChoice(Map.of(),options,"Quote.")).category());
        assertEquals(0,requests.get());
        for(String field:List.of("choice","probabilities","confidence")){
            var body=JsonParser.parseString(priceAnswer("WAIT",prices)).getAsJsonObject();var conditional=body.getAsJsonObject("answers").getAsJsonObject("amount_PROCEED");
            if(field.equals("choice"))conditional.addProperty(field,"PRICE_129");
            else if(field.equals("probabilities"))conditional.getAsJsonObject(field).remove("PRICE_128");
            else conditional.addProperty(field,-1);
            response.set(body.toString());var failure=rejected(client.evaluatePriceChoice(Map.of(),prices,"Quote."));
            assertEquals("PROTOCOL",failure.category());assertTrue(failure.usageKnown());assertEquals(61,failure.inputTokens());
        }
    }
    @Test void dedicatedLotKeepsEveryBuyerBatchAndImmutablePermissionWithOneUsage() throws Exception {
        var lots=lotOptions(2,64);var original=Map.copyOf(lots);var state=new LinkedHashMap<String,Object>();state.put("availableCompanyCarrots",64);
        response.set(conditionalAnswer("WAIT","LOT_2_64",lots));
        var pending=client.evaluateLotChoice(state,lots,"Independently approve or refuse quoting.");
        state.put("availableCompanyCarrots",0);lots.remove("LOT_2_64");
        var result=pending.get(3,TimeUnit.SECONDS);
        assertEquals("WAIT",result.action().choice());assertEquals("LOT_2_64",result.quantities().get("PROCEED").choice());
        assertEquals(61,result.inputTokens());assertEquals(17,result.outputTokens());assertEquals(1,requests.get());
        var root=JsonParser.parseString(new String(wire.get(),StandardCharsets.UTF_8)).getAsJsonObject();var questions=root.getAsJsonObject("questions");
        assertEquals(64,root.getAsJsonObject("state").get("availableCompanyCarrots").getAsInt());
        assertEquals(Set.of("action","amount_PROCEED"),questions.keySet());
        assertEquals(Set.of("PROCEED","WAIT"),questions.getAsJsonObject("action").getAsJsonObject("criteria").keySet());
        assertEquals(original.keySet(),questions.getAsJsonObject("amount_PROCEED").getAsJsonObject("criteria").keySet());
        assertEquals(128,questions.getAsJsonObject("amount_PROCEED").getAsJsonObject("criteria").size());
        assertTrue(questions.getAsJsonObject("amount_PROCEED").get("instructions").getAsString().contains("WAIT ignores it"));
        // Original distance/budget filtering may leave only buyer_2; the protocol must keep that alias.
        var secondOnly=Map.of("LOT_2_1","buyer_2: 1");response.set(conditionalAnswer("PROCEED","LOT_2_1",secondOnly));
        result=client.evaluateLotChoice(Map.of(),secondOnly,"Quote independently.").get(3,TimeUnit.SECONDS);
        assertEquals("PROCEED",result.action().choice());assertEquals("LOT_2_1",result.quantities().get("PROCEED").choice());assertEquals(2,requests.get());
    }
    @Test void dedicatedLotRejectsInvalidTablesAndMissingOrInventedConditionalWithoutDefaults() throws Exception {
        for(var lots:List.of(Map.<String,String>of(),Map.of("WAIT","wait"),Map.of("LOT_3_1","third"),
                Map.of("LOT_1_0","zero"),Map.of("LOT_1_65","too much"),Map.of("LOT_1_01","leading zero"),
                Map.of("LOT_1_2","missing one")))
            assertEquals("CONFIG",rejected(client.evaluateLotChoice(Map.of(),lots,"Quote.")).category());
        var lots=lotOptions(2,64);
        assertEquals("CONFIG",rejected(client.evaluateAmountChoice(Map.of(),lots,"Ordinary transfer.")).category(),"LOT never broadens the generic 64-item amount guard");
        assertEquals("OVERSIZE",rejected(client.evaluateLotChoice(Map.of("excess","x".repeat(JevHttpClient.MAX_REQUEST_BYTES+1)),lots,"Quote.")).category());
        assertEquals(0,requests.get());
        var valid=JsonParser.parseString(conditionalAnswer("WAIT","LOT_2_64",lots)).getAsJsonObject();
        var missing=valid.deepCopy();missing.getAsJsonObject("answers").remove("amount_PROCEED");
        var invented=valid.deepCopy();invented.getAsJsonObject("answers").getAsJsonObject("amount_PROCEED").addProperty("choice","LOT_3_64");
        var incomplete=valid.deepCopy();incomplete.getAsJsonObject("answers").getAsJsonObject("amount_PROCEED").getAsJsonObject("probabilities").remove("LOT_2_64");
        for(var body:List.of(missing,invented,incomplete)){
            response.set(body.toString());var error=rejected(client.evaluateLotChoice(Map.of(),lots,"Quote."));
            assertEquals("PROTOCOL",error.category());assertTrue(error.usageKnown());assertEquals(61,error.inputTokens());assertEquals(17,error.outputTokens());
        }
        int sent=requests.get();client.close();assertEquals("CANCELLED",rejected(client.evaluateLotChoice(Map.of(),lots,"Quote.")).category());assertEquals(sent,requests.get());
    }
    private static Map<String,String> lotOptions(int buyers,int quantity){
        var lots=new LinkedHashMap<String,String>();for(int buyer=1;buyer<=buyers;buyer++)for(int amount=1;amount<=quantity;amount++)lots.put("LOT_"+buyer+"_"+amount,"buyer_"+buyer+": "+amount);return lots;
    }
    private static Map<String,String> priceOptions(){var prices=new LinkedHashMap<String,String>();for(int i=1;i<=128;i++)prices.put("PRICE_"+i,""+i);return prices;}
    private static String priceAnswer(String action,Map<String,String> prices){
        return conditionalAnswer(action,"PRICE_128",prices);
    }
    private static String conditionalAnswer(String action,String selected,Map<String,String> choices){
        var root=new JsonObject();root.addProperty("model",JevHttpClient.MODEL);var answers=new JsonObject();
        answers.add("action",choice(action,Set.of("PROCEED","WAIT")));answers.add("amount_PROCEED",choice(selected,choices.keySet()));root.add("answers",answers);
        var usage=new JsonObject();usage.addProperty("input_tokens",61);usage.addProperty("output_tokens",17);root.add("usage",usage);return root.toString();
    }
    private static Map<String,Object> transfers(Set<String> operations){
        var result=new LinkedHashMap<String,Object>();for(String op:operations)result.put(op,Map.of("from",op.equals("INVEST")||op.equals("SEED")?"private inventory":"enterprise barrel","to",op.equals("INVEST")||op.equals("SEED")?"enterprise barrel":"private inventory","item",op.equals("SEED")||op.equals("TAKE_FOOD")?"carrot":"emerald","maximum",64));return result;
    }
    private static String answer(String action,Map<String,String> actions,Map<String,Map<String,String>> amounts){
        var root=new JsonObject();root.addProperty("model",JevHttpClient.MODEL);var answers=new JsonObject();answers.add("action",choice(action,actions.keySet()));
        for(var entry:amounts.entrySet()){String amount=entry.getValue().keySet().stream().max(Comparator.comparingInt(Integer::parseInt)).orElseThrow();answers.add("amount_"+entry.getKey(),choice(amount,entry.getValue().keySet()));}root.add("answers",answers);
        var usage=new JsonObject();usage.addProperty("input_tokens",61);usage.addProperty("output_tokens",17);root.add("usage",usage);return root.toString();
    }
    private static JsonObject choice(String choice,Set<String> candidates){var result=new JsonObject();result.addProperty("type","choice");result.addProperty("choice",choice);result.addProperty("confidence",0.8);var probabilities=new JsonObject();for(String candidate:candidates)probabilities.addProperty(candidate,candidate.equals(choice)?1:0);result.add("probabilities",probabilities);return result;}
    private static JevFailure rejected(CompletableFuture<?> pending) throws Exception {var error=assertThrows(ExecutionException.class,()->pending.get(3,TimeUnit.SECONDS));var failure=assertInstanceOf(JevFailure.class,error.getCause());assertFalse(failure.toString().contains("business-loopback-secret"));return failure;}
}
