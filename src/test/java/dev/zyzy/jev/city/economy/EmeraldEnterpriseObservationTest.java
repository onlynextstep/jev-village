package dev.zyzy.jev.city.economy;

import com.google.gson.*;
import java.nio.charset.StandardCharsets;
import dev.zyzy.jev.network.JevHttpClient;
import dev.zyzy.jev.network.JevChoiceAnswer;
import dev.zyzy.jev.network.JevAmountDecision;
import dev.zyzy.jev.network.JevBusinessDecision;
import com.sun.net.httpserver.HttpServer;
import java.net.*;
import java.time.Duration;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class EmeraldEnterpriseObservationTest {
    @Test void actualFoundingAndFirstOpeningWireKeepIndependentChoicesAndTruthfulSources() throws Exception {
        UUID id=UUID.randomUUID(),city=UUID.randomUUID(),owner=UUID.randomUUID();
        var crops=java.util.stream.IntStream.range(0,32).mapToObj(i->new net.minecraft.util.math.BlockPos(29999900+i,-60,-29999900)).toList();
        var right=new EmeraldEnterpriseState.FoundingAuthorization(id,city,owner,new net.minecraft.util.math.BlockPos(20,-60,0),new net.minecraft.util.math.BlockPos(22,-60,0),crops,1);
        var own=EmeraldEnterpriseService.personalFacts(0,0,1,true,"farmer",EmeraldFoodObservationFixtures.fullTiming(),EmeraldCashFlowObservationFixtures.full(owner));
        var created=right.candidate();
        var company=EmeraldEnterpriseService.companyOpeningFacts(0,0,0,0,EmeraldEnterpriseState.Stats.empty(),false,false);
        var states=List.of(EmeraldEnterpriseService.foundingObservation(right,own),EmeraldEnterpriseService.firstOpenObservation(created,own,company));
        var choices=List.of(EmeraldEnterpriseService.FOUND_CHOICES,EmeraldEnterpriseService.FIRST_OPEN_CHOICES);
        var instructions=List.of(EmeraldEnterpriseService.FOUND_INSTRUCTIONS,EmeraldEnterpriseService.FIRST_OPEN_INSTRUCTIONS);
        var selected=new AtomicReference<String>();var criteria=new AtomicReference<Map<String,String>>();var captured=new AtomicReference<byte[]>();
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/",exchange->{captured.set(exchange.getRequestBody().readAllBytes());var probabilities=new JsonObject();
            criteria.get().keySet().forEach(k->probabilities.addProperty(k,k.equals(selected.get())?1:0));
            var action=new JsonObject();action.addProperty("type","choice");action.addProperty("choice",selected.get());action.addProperty("confidence",1);action.add("probabilities",probabilities);
            var answers=new JsonObject();answers.add("action",action);var response=new JsonObject();response.addProperty("model",JevHttpClient.MODEL);response.add("answers",answers);
            response.add("usage",JsonParser.parseString("{\"input_tokens\":3,\"output_tokens\":1}"));
            byte[] bytes=response.toString().getBytes(StandardCharsets.UTF_8);exchange.sendResponseHeaders(200,bytes.length);exchange.getResponseBody().write(bytes);exchange.close();});server.start();
        try(var client=new JevHttpClient(URI.create("http://127.0.0.1:"+server.getAddress().getPort()),"founding-local-wire-only",JevHttpClient.MODEL,Duration.ofSeconds(2))){
            int largest=0;
            for(int stage=0;stage<2;stage++)for(var choice:choices.get(stage).keySet()){
                criteria.set(choices.get(stage));selected.set(choice);
                assertEquals(choice,client.evaluateChoice(EmeraldEnterpriseService.stageObservation(states.get(stage)),choices.get(stage),instructions.get(stage)).get(3,TimeUnit.SECONDS).choice());
                var bytes=captured.get();largest=Math.max(largest,bytes.length);assertTrue(bytes.length<=32768);
                var wire=JsonParser.parseString(new String(bytes,StandardCharsets.UTF_8)).getAsJsonObject();var facts=wire.getAsJsonObject("state");
                assertEquals(owner.toString(),facts.get("actor").getAsString());assertEquals("owner",facts.get("role").getAsString());
                assertEquals(32,facts.getAsJsonObject("facilities").getAsJsonArray("crops").size());
                assertEquals(stage==0?Set.of("FOUND","WAIT"):Set.of("OPEN_SELF","OPEN_WITH_EMPLOYMENT","WAIT"),wire.getAsJsonObject("questions").getAsJsonObject("action").getAsJsonObject("criteria").keySet());
                if(stage==0){assertEquals("not-created",facts.get("enterprise").getAsString());assertEquals(id.toString(),facts.getAsJsonObject("foundingAuthorization").get("id").getAsString());}
                else {
                    assertEquals("successful-model-FOUND",facts.getAsJsonObject("firstOpenPermission").get("source").getAsString());assertFalse(facts.getAsJsonObject("enterprise").get("enabled").getAsBoolean());
                    var actualCompany=facts.getAsJsonObject("company");
                    assertEquals(Set.of("emeralds","carrots","availableCarrots","reservedWages","actualBusiness","employmentEnabled","quoteRequestsEnabled"),actualCompany.keySet());
                    assertEquals(0,actualCompany.get("availableCarrots").getAsInt());assertEquals(0,actualCompany.get("reservedWages").getAsInt());
                    var business=actualCompany.getAsJsonObject("actualBusiness");
                    assertEquals(Set.of("capitalIn","capitalReturned","sales","wages","purchases","distributions","seedConsumed","grossProduced","delivered","stockWithdrawn","seedContributed","netCarrotsProduced","netCarrotsToOwner","operatingEmeraldResult"),business.keySet());
                    business.entrySet().forEach(entry->assertEquals(0,entry.getValue().getAsLong()));
                }
                assertFalse(new String(bytes,StandardCharsets.UTF_8).contains("successful-model-owner-STOP"));
                EmeraldFoodObservationFixtures.assertWire(facts,states.get(stage));
            }System.out.println("founding-first-open-complete-wire-bytes="+largest);
        }finally{server.stop(0);}
    }
    @Test void actualOwnerReopenWireRetainsExactStoppedFarmAndIndependentReopenOrWait() throws Exception {
        UUID farm=UUID.randomUUID(),city=UUID.randomUUID(),owner=UUID.randomUUID(),operator=UUID.randomUUID();
        var crops=java.util.stream.IntStream.range(0,32).mapToObj(i->new net.minecraft.util.math.BlockPos(29999900+i,-60,-29999900)).toList();
        var stopped=new EmeraldEnterpriseState.Enterprise(farm,city,owner,operator,new net.minecraft.util.math.BlockPos(20,-60,0),
                new net.minecraft.util.math.BlockPos(22,-60,0),crops,false,2);
        var own=EmeraldEnterpriseService.personalFacts(512,4,1,true,"farmer",EmeraldFoodObservationFixtures.fullTiming(),EmeraldCashFlowObservationFixtures.full(owner));
        var company=Map.<String,Object>of("emeralds",64,"carrots",128,"reservedWages",32,"availableCarrots",127,
                "actualBusiness",EmeraldEnterpriseService.businessResults(new EmeraldEnterpriseState.Stats(6,1,12,3,2,1,4,20,16,2,5L)),
                "employmentEnabled",true,"quoteRequestsEnabled",true);
        var state=EmeraldEnterpriseService.ownerReopenObservation(stopped,own,company,RoundMemoryTestFixtures.hiredRounds(farm,owner));
        var selected=new AtomicReference<String>("REOPEN");var captured=new AtomicReference<byte[]>();
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/",exchange->{captured.set(exchange.getRequestBody().readAllBytes());var probabilities=new JsonObject();
            EmeraldEnterpriseService.REOPEN_CHOICES.keySet().forEach(k->probabilities.addProperty(k,k.equals(selected.get())?1:0));
            var action=new JsonObject();action.addProperty("type","choice");action.addProperty("choice",selected.get());action.addProperty("confidence",1);action.add("probabilities",probabilities);
            var answers=new JsonObject();answers.add("action",action);var body=new JsonObject();body.addProperty("model",JevHttpClient.MODEL);body.add("answers",answers);
            body.add("usage",JsonParser.parseString("{\"input_tokens\":3,\"output_tokens\":1}"));var bytes=body.toString().getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200,bytes.length);try(var out=exchange.getResponseBody()){out.write(bytes);}});server.start();
        try(var client=new JevHttpClient(URI.create("http://127.0.0.1:"+server.getAddress().getPort()),"owner-reopen-local-wire-only",JevHttpClient.MODEL,Duration.ofSeconds(2))){
            int largest=0;
            for(var choice:List.of("REOPEN","WAIT")){
                selected.set(choice);assertEquals(choice,client.evaluateChoice(EmeraldEnterpriseService.stageObservation(state),EmeraldEnterpriseService.REOPEN_CHOICES,EmeraldEnterpriseService.REOPEN_INSTRUCTIONS).get(3,TimeUnit.SECONDS).choice());
                var bytes=captured.get();largest=Math.max(largest,bytes.length);assertTrue(bytes.length<=JevHttpClient.MAX_REQUEST_BYTES);
                var wire=JsonParser.parseString(new String(bytes,StandardCharsets.UTF_8)).getAsJsonObject();var facts=wire.getAsJsonObject("state");
                assertEquals(Set.of("REOPEN","WAIT"),wire.getAsJsonObject("questions").getAsJsonObject("action").getAsJsonObject("criteria").keySet());
                assertEquals("owner",facts.get("role").getAsString());assertEquals(owner.toString(),facts.get("actor").getAsString());
                assertEquals(owner.toString(),facts.getAsJsonObject("enterprise").get("owner").getAsString());assertEquals(operator.toString(),facts.getAsJsonObject("enterprise").get("operator").getAsString());
                assertFalse(facts.getAsJsonObject("enterprise").get("enabled").getAsBoolean());assertEquals(2,facts.getAsJsonObject("enterprise").get("version").getAsLong());
                assertEquals(32,facts.getAsJsonObject("facilities").getAsJsonArray("crops").size());assertEquals(512,facts.get("ownEmeralds").getAsInt());
                assertEquals(64,facts.getAsJsonObject("company").get("emeralds").getAsInt());assertEquals(32,facts.getAsJsonObject("company").get("reservedWages").getAsInt());
                assertEquals(((List<?>)state.get("recentOwnActions")).size(),facts.getAsJsonObject("recentOwnActions").getAsJsonArray("rows").size());
                EmeraldFoodObservationFixtures.assertWire(facts,state);
            }
            System.out.println("owner-reopen-complete-wire-bytes="+largest);
        }finally{server.stop(0);}
        assertFalse(stopped.enabled(),"Wire answers alone do not execute a state change or demonstrate a real owner STOP source");
    }
    @Test void companyBuyerReceivesFullOwnContextAndIndependentlyBuysRefusesOrWaits() throws Exception {
        var selected=new AtomicReference<String>("BUY");var wire=new AtomicReference<byte[]>();var choices=Map.of("BUY","Accept exact company batch","DECLINE","Refuse","WAIT","Wait");
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/",exchange->{wire.set(exchange.getRequestBody().readAllBytes());var probs=new JsonObject();choices.keySet().forEach(k->probs.addProperty(k,k.equals(selected.get())?1:0));
            var a=new JsonObject();a.addProperty("type","choice");a.addProperty("choice",selected.get());a.addProperty("confidence",1);a.add("probabilities",probs);
            var answers=new JsonObject();answers.add("action",a);var body=new JsonObject();body.addProperty("model",JevHttpClient.MODEL);body.add("answers",answers);body.add("usage",JsonParser.parseString("{\"input_tokens\":7,\"output_tokens\":2}"));
            var bytes=body.toString().getBytes(StandardCharsets.UTF_8);exchange.sendResponseHeaders(200,bytes.length);try(var out=exchange.getResponseBody()){out.write(bytes);}});server.start();
        try(var client=new JevHttpClient(URI.create("http://127.0.0.1:"+server.getAddress().getPort()),"company-purchase-http-only",JevHttpClient.MODEL,Duration.ofSeconds(2))){
            var facts=new LinkedHashMap<>(fullFacts());facts.remove("amountTransfer");facts.put("stage","PUBLIC_PROCUREMENT_BUY");facts.put("enterpriseEmeralds",8);facts.put("reservedWages",4);
            var state=EmeraldPublicProcurement.buyerObservation(EmeraldEnterpriseService.stageObservation(facts),3,2,7);
            for(var choice:List.of("BUY","DECLINE","WAIT")){
                selected.set(choice);assertEquals(choice,client.evaluateChoice(state,choices,EmeraldPublicProcurement.BUY_INSTRUCTIONS).get(3,TimeUnit.SECONDS).choice());
                var actual=JsonParser.parseString(new String(wire.get(),StandardCharsets.UTF_8)).getAsJsonObject();var own=actual.getAsJsonObject("state");
                assertEquals(8,own.get("enterpriseEmeralds").getAsInt());assertEquals(4,own.get("reservedWages").getAsInt());
                assertEquals("ENTERPRISE",own.getAsJsonObject("procurement").get("buyerRole").getAsString());
                assertEquals("your-company-barrel",own.getAsJsonObject("procurement").get("goodsDestination").getAsString());
                assertEquals(choices.keySet(),actual.getAsJsonObject("questions").getAsJsonObject("action").getAsJsonObject("criteria").keySet());
                assertTrue(wire.get().length<=32768);System.out.println("company-purchase-full-context-bytes="+wire.get().length);
            }
        }finally{server.stop(0);}
    }
    @Test void wageOfferBindsTheSelectedVisibleResidentWithoutChoosingTheFirstOrAnUnavailableWorker(){
        var first=UUID.randomUUID();var second=UUID.randomUUID();
        var candidates=List.of(new EmeraldEnterpriseService.WorkerCandidate(first,"farmer","ready"),
                new EmeraldEnterpriseService.WorkerCandidate(second,"farmer","ready"));
        var offered=EmeraldEnterpriseService.wageOfferChoices(candidates,64);
        assertEquals(128,offered.size());assertTrue(offered.containsKey("OFFER_1_1"));assertTrue(offered.containsKey("OFFER_2_64"));
        var selected=EmeraldEnterpriseService.selectedWageOffer(candidates,"OFFER_2_64");
        assertEquals(second,selected.worker());assertEquals(64,selected.wage());
        var mixed=List.of(new EmeraldEnterpriseService.WorkerCandidate(first,"farmer","worker-busy"),candidates.get(1));
        assertEquals(Set.of("OFFER_2_1","OFFER_2_2"),EmeraldEnterpriseService.wageOfferChoices(mixed,2).keySet());
        assertEquals(second,EmeraldEnterpriseService.selectedWageOffer(mixed,"OFFER_2_1").worker());
        assertTrue(EmeraldEnterpriseService.wageOfferChoices(candidates,0).isEmpty());
        for(var invalid:List.of("WAIT","WAGE_1","OFFER_1_0","OFFER_3_1","OFFER_2_65"))
            assertThrows(IllegalArgumentException.class,()->EmeraldEnterpriseService.selectedWageOffer(candidates,invalid));
        assertThrows(IllegalArgumentException.class,()->EmeraldEnterpriseService.selectedWageOffer(mixed,"OFFER_1_1"));
    }
    @Test void replanKeepsPreviousPreferenceAsBackgroundWithoutRestoringAuthority(){
        var brain=new EmeraldEnterpriseBrainState();var enterprise=UUID.randomUUID();var actor=UUID.randomUUID();
        var previous=new EmeraldEnterpriseBrainState.Plan(actor,2,EmeraldEnterpriseGoal.OWN_FOOD,30,"jev");
        brain.plan(enterprise,previous);brain.clearPlan(enterprise);
        var facts=new LinkedHashMap<String,Object>();facts.put("goal","unselected");facts.put("stage","PLAN");
        var request=EmeraldEnterpriseService.goalDecisionObservation(facts,previous,true);
        assertEquals("OWN_FOOD",request.get("replanningFrom"));assertEquals("unselected",request.get("goal"));
        assertNull(brain.plan(enterprise));assertTrue(brain.events().isEmpty());
        facts.put("goal","OTHER");assertEquals("unselected",request.get("goal"));
        assertThrows(UnsupportedOperationException.class,()->request.put("goal","OWN_FOOD"));
        assertFalse(EmeraldEnterpriseService.goalDecisionObservation(Map.of("goal","unselected"),null,false).containsKey("replanningFrom"));
        assertEquals("unknown",EmeraldEnterpriseService.goalDecisionObservation(Map.of("goal","unselected"),null,true).get("replanningFrom"));
        assertEquals("goal-retained",EmeraldEnterpriseService.goalOutcome(previous,true,"OWN_FOOD"));
        assertEquals("goal-revised-from:OWN_FOOD",EmeraldEnterpriseService.goalOutcome(previous,true,"MORE_STOCK"));
        assertEquals("goal-selected",EmeraldEnterpriseService.goalOutcome(null,false,"NO_PLAN"));
        assertEquals("goal-selected; previous unknown",EmeraldEnterpriseService.goalOutcome(null,true,"OWN_FOOD"));
        assertThrows(IllegalArgumentException.class,()->EmeraldEnterpriseService.goalOutcome(previous,true,"INVALID"));
        assertTrue(EmeraldEnterpriseService.GOALS.containsKey("OWN_FOOD"),"retaining the preference remains a legal model choice");
    }
    @Test void actualGoalOutcomesPersistWithoutInventingChangesForLegacySelections(){
        var brain=new EmeraldEnterpriseBrainState();var enterprise=UUID.randomUUID();var actor=UUID.randomUUID();
        var previous=new EmeraldEnterpriseBrainState.Plan(actor,2,EmeraldEnterpriseGoal.OWN_FOOD,30,"jev");
        brain.event(30,enterprise,actor,"OWN_FOOD","selected","jev");
        brain.event(40,enterprise,actor,"OWN_FOOD",EmeraldEnterpriseService.goalOutcome(previous,true,"OWN_FOOD"),"jev");
        brain.event(50,enterprise,actor,"MORE_STOCK",EmeraldEnterpriseService.goalOutcome(previous,true,"MORE_STOCK"),"jev");
        brain.event(60,enterprise,UUID.randomUUID(),"PRIVATE","secret","jev");
        var saved=EmeraldEnterpriseBrainState.fromNbt(brain.writeNbt(new net.minecraft.nbt.NbtCompound(),null),null);
        assertEquals(brain.events(),saved.events());var history=EmeraldEnterpriseService.recentActions(saved.events(),enterprise,actor);
        assertEquals(3,history.size());assertEquals(List.of(List.of("OWN_FOOD","selected")),history.getFirst().get("steps"));
        assertEquals(List.of(List.of("OWN_FOOD","goal-retained")),history.get(1).get("steps"));
        assertEquals(List.of(List.of("MORE_STOCK","goal-revised-from:OWN_FOOD")),history.getLast().get("steps"));
        assertFalse(history.toString().contains("secret"));assertTrue(saved.plans().isEmpty());
    }
    @Test void replanContextAndAllSevenGoalsReachTheActualHttpRequest() throws Exception {
        var facts=new LinkedHashMap<>(fullFacts());facts.remove("amountTransfer");facts.put("stage","PLAN");facts.put("selectedOperation","REPLAN");facts.put("goal","unselected");
        var previous=new EmeraldEnterpriseBrainState.Plan(UUID.randomUUID(),2,EmeraldEnterpriseGoal.OWN_FOOD,30,"jev");
        var state=EmeraldEnterpriseService.goalDecisionObservation(facts,previous,true);
        var captured=new AtomicReference<byte[]>();var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        var executor=Executors.newVirtualThreadPerTaskExecutor();server.setExecutor(executor);
        server.createContext("/",exchange->{
            captured.set(exchange.getRequestBody().readAllBytes());var probabilities=new JsonObject();
            EmeraldEnterpriseService.GOALS.keySet().forEach(c->probabilities.addProperty(c,c.equals("OWN_FOOD")?1:0));
            var answer=new JsonObject();answer.addProperty("type","choice");answer.addProperty("choice","OWN_FOOD");answer.addProperty("confidence",1);answer.add("probabilities",probabilities);
            var answers=new JsonObject();answers.add("action",answer);var response=new JsonObject();response.addProperty("model",JevHttpClient.MODEL);response.add("answers",answers);
            var usage=new JsonObject();usage.addProperty("input_tokens",1);usage.addProperty("output_tokens",1);response.add("usage",usage);
            var bytes=response.toString().getBytes(StandardCharsets.UTF_8);exchange.sendResponseHeaders(200,bytes.length);try(var output=exchange.getResponseBody()){output.write(bytes);}
        });server.start();
        try(var client=new JevHttpClient(URI.create("http://127.0.0.1:"+server.getAddress().getPort()),"goal-context-serialization-only",JevHttpClient.MODEL,Duration.ofSeconds(2))){
            assertEquals("OWN_FOOD",client.evaluateChoice(state,EmeraldEnterpriseService.GOALS,EmeraldEnterpriseService.GOAL_INSTRUCTIONS).get(3,TimeUnit.SECONDS).choice());
            var bytes=captured.get();assertTrue(bytes.length<=JevHttpClient.MAX_REQUEST_BYTES);var request=JsonParser.parseString(new String(bytes,StandardCharsets.UTF_8)).getAsJsonObject();
            EmeraldFoodObservationFixtures.assertWire(request.getAsJsonObject("state"),facts);
            assertEquals("OWN_FOOD",request.getAsJsonObject("state").get("replanningFrom").getAsString());
            assertEquals("unselected",request.getAsJsonObject("state").get("goal").getAsString());
            assertEquals(EmeraldEnterpriseService.GOALS.keySet(),request.getAsJsonObject("questions").getAsJsonObject("action").getAsJsonObject("criteria").keySet());
            assertFalse(request.toString().contains("goal-context-serialization-only"));System.out.println("enterprise-replan-context-envelope-bytes="+bytes.length);
        }finally{server.stop(0);executor.shutdownNow();}
    }
    @Test void realRepeatedFoodTransfersAreNotNewProductionOrOperatingProfit(){
        var stats=new EmeraldEnterpriseState.Stats(0,0,0,0,0,0,1,4,4,120,117L);
        var facts=EmeraldEnterpriseService.businessResults(stats);
        assertEquals(117L,facts.get("seedContributed"));assertEquals(120L,facts.get("stockWithdrawn"));
        assertEquals(3L,facts.get("netCarrotsProduced"));assertEquals(3L,facts.get("netCarrotsToOwner"));
        assertEquals(0L,facts.get("operatingEmeraldResult"));
        var roundTrip=stats.add(EmeraldEnterpriseState.Flow.SEED_CONTRIBUTION,5).add(EmeraldEnterpriseState.Flow.STOCK_WITHDRAWAL,5);
        var after=EmeraldEnterpriseService.businessResults(roundTrip);
        assertEquals(122L,after.get("seedContributed"));assertEquals(125L,after.get("stockWithdrawn"));
        assertEquals(facts.get("netCarrotsProduced"),after.get("netCarrotsProduced"));
        assertEquals(facts.get("netCarrotsToOwner"),after.get("netCarrotsToOwner"));
        assertEquals(facts.get("operatingEmeraldResult"),after.get("operatingEmeraldResult"));
        assertThrows(UnsupportedOperationException.class,()->facts.put("sales",100));
        var unknown=EmeraldEnterpriseService.businessResults(new EmeraldEnterpriseState.Stats(0,0,0,0,0,0,1,4,4,120));
        assertEquals("unknown",unknown.get("seedContributed"));assertEquals("unknown",unknown.get("netCarrotsToOwner"));
        assertEquals(3L,unknown.get("netCarrotsProduced"));
    }
    @Test void onlyTheSelectedBusinessActionUsesItsOwnConditionalAmount(){
        var actions=Map.of("WAIT","wait","HOLD","hold","STOP","stop","SEED","seed","INVEST","invest","PRODUCE","produce");
        var quantities=Map.of("SEED",EmeraldEnterpriseService.numericAmounts(4),"INVEST",EmeraldEnterpriseService.numericAmounts(12));
        var answers=Map.of("SEED",choice("3"),"INVEST",choice("12"));
        assertEquals(3,EmeraldEnterpriseService.businessAmount(actions,quantities,new JevBusinessDecision(choice("SEED"),answers)));
        assertEquals(12,EmeraldEnterpriseService.businessAmount(actions,quantities,new JevBusinessDecision(choice("INVEST"),answers)));
        for(var action:List.of("WAIT","HOLD","STOP","PRODUCE"))assertEquals(0,EmeraldEnterpriseService.businessAmount(actions,quantities,new JevBusinessDecision(choice(action),answers)));
        assertThrows(IllegalArgumentException.class,()->EmeraldEnterpriseService.businessAmount(actions,quantities,new JevBusinessDecision(choice("SEED"),Map.of("SEED",choice("3")))));
        assertThrows(IllegalArgumentException.class,()->EmeraldEnterpriseService.businessAmount(actions,quantities,new JevBusinessDecision(choice("SEED"),Map.of("SEED",choice("5"),"INVEST",choice("12")))));
        assertEquals(64,EmeraldEnterpriseService.numericAmounts(64).size());assertThrows(IllegalArgumentException.class,()->EmeraldEnterpriseService.numericAmounts(0));
    }
    @Test void compactHistoryPreservesExplicitNullMissingFieldsAndEveryRow(){
        var first=new LinkedHashMap<String,Object>();first.put("tick",1);first.put("result",null);
        var second=new LinkedHashMap<String,Object>();second.put("tick",2);second.put("choice","HOLD");
        var originals=List.of(first,second);var table=EmeraldEnterpriseService.historyTable(originals);
        var columns=(List<?>)table.get("columns");var rows=(List<?>)table.get("rows");var presence=(List<?>)table.get("present");
        for(int row=0;row<2;row++){var restored=new LinkedHashMap<String,Object>();
            for(int col=0;col<columns.size();col++)if(((List<?>)presence.get(row)).contains(col))restored.put((String)columns.get(col),((List<?>)rows.get(row)).get(col));
            assertEquals(originals.get(row),restored);
        }
        first.put("tick",999);assertEquals(1,((List<?>)rows.getFirst()).get(columns.indexOf("tick")));
        assertThrows(UnsupportedOperationException.class,()->((List<?>)rows.getFirst()).clear());
    }
    private static JevChoiceAnswer choice(String value){return new JevChoiceAnswer(value,1,Map.of(value,1.0),JevHttpClient.MODEL,7,3);}
    @Test void conditionalQuantityCannotAuthorizeATransferOrCrossOperations(){
        var options=EmeraldEnterpriseService.amountChoices("SEED",4);
        var approved=new JevAmountDecision(choice("PROCEED"),choice("SEED_3"));
        assertEquals(3,EmeraldEnterpriseService.approvedAmount("SEED",options,approved));
        assertEquals(0,EmeraldEnterpriseService.approvedAmount("SEED",options,new JevAmountDecision(choice("WAIT"),choice("SEED_3"))));
        assertEquals(7,approved.inputTokens(),"two questions have one global usage, not 14 tokens");
        assertThrows(IllegalArgumentException.class,()->EmeraldEnterpriseService.approvedAmount("SEED",options,new JevAmountDecision(choice("PROCEED"),choice("SEED_5"))));
        assertThrows(IllegalArgumentException.class,()->EmeraldEnterpriseService.approvedAmount("SEED",options,new JevAmountDecision(choice("PROCEED"),choice("INVEST_3"))));
        assertThrows(IllegalArgumentException.class,()->EmeraldEnterpriseService.approvedAmount("SEED",options,new JevAmountDecision(choice("OTHER"),choice("SEED_3"))));
        assertThrows(IllegalArgumentException.class,()->EmeraldEnterpriseService.approvedAmount("SEED",Map.of(),approved));
    }
    @Test void recentActionsDistinguishSelectedFromSettlementAndDoNotLeakOtherActors() {
        var business=UUID.randomUUID();var owner=UUID.randomUUID();var other=UUID.randomUUID();
        var events=new ArrayList<EmeraldEnterpriseBrainState.Event>();
        for(int i=0;i<5;i++)events.add(new EmeraldEnterpriseBrainState.Event(i,business,owner,"INVEST","selected","jev"));
        events.add(new EmeraldEnterpriseBrainState.Event(5,business,owner,"INVEST_2","transferred","jev"));
        events.add(new EmeraldEnterpriseBrainState.Event(6,business,other,"PRIVATE_SECRET","paid","jev"));
        events.add(new EmeraldEnterpriseBrainState.Event(7,other,owner,"OTHER_COMPANY","transferred","jev"));
        var visible=EmeraldEnterpriseService.recentActions(events,business,owner);
        assertEquals(4,visible.size());assertEquals(2L,visible.getFirst().get("tick"));
        assertEquals(List.of(List.of("INVEST_2","transferred")),visible.getLast().get("steps"));
        assertEquals(3,visible.stream().filter(x->List.of(List.of("INVEST","selected")).equals(x.get("steps"))).count());
        assertFalse(visible.toString().contains("SECRET"));assertFalse(visible.toString().contains("OTHER_COMPANY"));
        events.clear();assertEquals(4,visible.size(),"async observations must not alias a changing history");
        assertThrows(UnsupportedOperationException.class,()->visible.getLast().put("result","profit"));
    }
    @Test void fourWholeRoundsPreserveEverySelectionAndPhysicalResult(){
        var enterprise=UUID.randomUUID();var actor=UUID.randomUUID();var events=new ArrayList<EmeraldEnterpriseBrainState.Event>();
        for(int i=0;i<5;i++){events.add(new EmeraldEnterpriseBrainState.Event(i,enterprise,actor,"SEED","selected","jev"));events.add(new EmeraldEnterpriseBrainState.Event(i,enterprise,actor,"SEED_2","selected","jev"));events.add(new EmeraldEnterpriseBrainState.Event(i,enterprise,actor,"SEED_2","transferred","jev"));}
        var facts=EmeraldEnterpriseService.recentActions(events,enterprise,actor);assertEquals(4,facts.size());assertEquals(1L,facts.getFirst().get("tick"));
        var expected=List.of(List.of("SEED","selected"),List.of("SEED_2","selected"),List.of("SEED_2","transferred"));
        for(var round:facts)assertEquals(expected,round.get("steps"));
        events.clear();assertEquals(expected,facts.getLast().get("steps"));
    }
    @Test void staleGoalIsNotCurrentAndGoalsNeverFilterBusinessActions(){
        var actor=UUID.randomUUID();var e=new EmeraldEnterpriseState.Enterprise(UUID.randomUUID(),UUID.randomUUID(),actor,actor,net.minecraft.util.math.BlockPos.ORIGIN,new net.minecraft.util.math.BlockPos(1,0,0),List.of(new net.minecraft.util.math.BlockPos(2,0,0)),true,2);
        var plan=new EmeraldEnterpriseBrainState.Plan(actor,2,EmeraldEnterpriseGoal.WIND_DOWN,30,"jev");
        assertEquals(plan,EmeraldEnterpriseService.currentPlan(plan,e,30));assertNull(EmeraldEnterpriseService.currentPlan(plan,e,29));
        assertNull(EmeraldEnterpriseService.currentPlan(new EmeraldEnterpriseBrainState.Plan(actor,1,plan.goal(),30,"jev"),e,30));
        assertNull(EmeraldEnterpriseService.currentPlan(new EmeraldEnterpriseBrainState.Plan(UUID.randomUUID(),2,plan.goal(),30,"jev"),e,30));
        assertEquals(7,EmeraldEnterpriseService.GOALS.size());for(var goal:EmeraldEnterpriseGoal.values())assertTrue(EmeraldEnterpriseService.GOALS.containsKey(goal.name()));
        var before=new LinkedHashMap<String,Object>();before.put("goal","WIND_DOWN");var quantities=Map.of("INVEST",EmeraldEnterpriseService.numericAmounts(2));
        assertEquals("WIND_DOWN",EmeraldEnterpriseService.businessObservation(before,quantities).get("goal"));
        assertEquals(2,EmeraldEnterpriseService.businessAmount(Map.of("INVEST","invest","WAIT","wait"),quantities,new JevBusinessDecision(choice("INVEST"),Map.of("INVEST",choice("2")))));
    }
    @Test void saleIntentRequiresEnoughRequestsForAnActuallyVisibleCustomer() {
        var near=Map.<String,Object>of("label","buyer_1","nearMarket",true,"privateResources","unknown");
        var far=Map.<String,Object>of("label","buyer_2","nearMarket",false,"privateResources","unknown");
        assertFalse(EmeraldEnterpriseMarket.canCompleteOffer(List.of(),128));
        assertFalse(EmeraldEnterpriseMarket.canCompleteOffer(List.of(far),3));
        assertTrue(EmeraldEnterpriseMarket.canCompleteOffer(List.of(far),4));
        assertTrue(EmeraldEnterpriseMarket.canCompleteOffer(List.of(near,far),3));
        assertFalse(EmeraldEnterpriseMarket.canCompleteOffer(List.of(near),2));
    }
    @Test void quantityDecisionIdentifiesRealOwnershipAndItemWithoutInventingASale() {
        for(var operation:List.of("INVEST","SEED","TAKE_FOOD","RETURN","DISTRIBUTE")) {
            var flow=EmeraldEnterpriseService.amountTransfer(operation,512);
            boolean input=Set.of("INVEST","SEED").contains(operation),food=Set.of("SEED","TAKE_FOOD").contains(operation);
            assertEquals(input?"your-personal-inventory":"your-enterprise-barrel",flow.get("from"));
            assertEquals(input?"your-enterprise-barrel":"your-personal-inventory",flow.get("to"));
            assertEquals(food?"minecraft:carrot":"minecraft:emerald",flow.get("item"));
            assertEquals(64,flow.get("maximum"));assertEquals(0,flow.get("intentionAlreadyMoved"));assertEquals(false,flow.get("sale"));
            assertEquals("cancel-this-transfer",flow.get("waitResult"));assertEquals(64,EmeraldEnterpriseService.amountChoices(operation,512).size());
            assertThrows(UnsupportedOperationException.class,()->flow.put("maximum",999));
        }
        assertEquals(0,EmeraldEnterpriseService.amountTransfer("TAKE_FOOD",0).get("maximum"));
        assertTrue(EmeraldEnterpriseService.amountChoices("TAKE_FOOD",0).isEmpty());
        assertThrows(IllegalArgumentException.class,()->EmeraldEnterpriseService.amountTransfer("WAGE",4));
        assertThrows(IllegalArgumentException.class,()->EmeraldEnterpriseService.amountTransfer("INVEST",-1));
    }
    private static Map<String,Object> fullFacts(){
        var company=UUID.randomUUID();var actor=UUID.randomUUID();
        var state=EmeraldEnterpriseService.personalFacts(512,4,1,true,"farmer",EmeraldFoodObservationFixtures.fullTiming(),EmeraldCashFlowObservationFixtures.full(actor));
        state.put("schema","private-enterprise-v1");state.put("role","operator");state.put("stage","AMOUNT");state.put("selectedOperation","TAKE_FOOD");
        state.put("amountTransfer",EmeraldEnterpriseService.amountTransfer("TAKE_FOOD",512));
        state.put("stockOwnership","Enterprise carrots are business property, not this actor's personal meals.");
        state.put("task","one mature carrot crop, enterprise seed, replant, entire gross to enterprise barrel");
        state.put("enterpriseEmeralds",512);state.put("enterpriseCarrots",512);state.put("reservedWages",64);state.put("availableCompanyCarrots",511);
        var economy=new EmeraldEconomyState();
        for(int i=0;i<8;i++){economy.traded(company,1000+i,64,128);economy.recordFeedback(company,1000+i,64,128,"SELLER_DECLINE");}
        state.put("publicMarket",economy.marketHistory(company));state.put("publicResponses",economy.marketFeedback(company));
        state.put("actualBusiness",EmeraldEnterpriseService.businessResults(new EmeraldEnterpriseState.Stats(512,64,512,128,64,64,16,64,64,16,64L)));
        state.put("visibleBuyers",List.of(Map.of("label","buyer_1","residentId",UUID.randomUUID().toString(),"profession","leatherworker","nearMarket",true,"privateResources","unknown"),Map.of("label","buyer_2","residentId",UUID.randomUUID().toString(),"profession","leatherworker","nearMarket",false,"privateResources","unknown")));
        state.put("ownYieldSeedAvailability","ready");state.put("ownProductionAvailability","crop-growing; age=0..7/7; known=31/32");state.put("nearOwnBarrel",true);state.put("forecast",EmeraldEnterpriseService.FORECAST_MEANING);
        state.put("goal","PRESERVE_ASSETS");
        state.put("employmentEnabled",true);state.put("quoteRequestsEnabled",true);
        state.put("currentCashUses",List.of("separately-approved-real-worker-wages"));state.put("readyWorkerVisible",true);state.put("minimumPositiveWage",1);
        state.put("visibleWorkers",List.of(Map.of("label","worker_1","profession","farmer","availability","worker-controller-busy","privateResources","unknown"),Map.of("label","worker_2","profession","leatherworker","availability","worker-profession","privateResources","unknown")));
        var events=new ArrayList<EmeraldEnterpriseBrainState.Event>();
        for(int i=0;i<4;i++){
            events.add(new EmeraldEnterpriseBrainState.Event(1000+i,company,actor,"HARVEST_RESEED","selected","jev"));
            events.add(new EmeraldEnterpriseBrainState.Event(1000+i,company,actor,"JOB","Result[started=true, reason=started, jobId="+UUID.randomUUID()+"]","jev-authorized"));
        }
        for(int i=0;i<4;i++)events.add(new EmeraldEnterpriseBrainState.Event(1000+i,company,actor,"JOB_COMPLETE",
                "job="+UUID.randomUUID()+";gross=64;seed=1;delivered=63;seedSource=HARVEST_YIELD;net=63","physical-result"));
        state.put("recentOwnActions",EmeraldEnterpriseService.recentActions(events,company,actor));
        return state;
    }
    @Test void businessActionWithAllFive64AmountsAndFullHistoriesFitsTheUnchangedEnvelope() throws Exception {
        var actionChoice=new AtomicReference<String>("ASK_PUBLIC_SEED");
        var amounts=new LinkedHashMap<String,Map<String,String>>();for(var operation:List.of("INVEST","SEED","TAKE_FOOD","RETURN","DISTRIBUTE"))amounts.put(operation,EmeraldEnterpriseService.numericAmounts(64));
        var facts=new LinkedHashMap<>(fullFacts());facts.remove("selectedOperation");facts.remove("amountTransfer");
        var marketFacts=new LinkedHashMap<>(facts);UUID enterprise=UUID.randomUUID(),actor=UUID.fromString(((Map<?,?>)facts.get("ownCashFlow")).get("subjectResidentId").toString());
        marketFacts.put("recentOwnActions",EmeraldEnterpriseService.recentActions(MarketMemoryTestFixtures.events(enterprise,actor),enterprise,actor));
        var actions=new LinkedHashMap<>(EmeraldEnterpriseService.BUSINESS_ACTIONS);
        // Full transfers require being near the barrel, so APPROACH cannot be offered in this same state.
        actions.remove("APPROACH");
        var captured=new AtomicReference<byte[]>();var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        var executor=Executors.newVirtualThreadPerTaskExecutor();server.setExecutor(executor);
        server.createContext("/",exchange->{
            captured.set(exchange.getRequestBody().readAllBytes());var answers=new JsonObject();
            var all=new LinkedHashMap<String,Map<String,String>>();all.put("action",actions);amounts.forEach((op,values)->all.put("amount_"+op,values));
            all.forEach((question,values)->{String selected=question.equals("action")?actionChoice.get():"1";var probabilities=new JsonObject();values.keySet().forEach(k->probabilities.addProperty(k,k.equals(selected)?1:0));
                var answer=new JsonObject();answer.addProperty("type","choice");answer.addProperty("choice",selected);answer.addProperty("confidence",1);answer.add("probabilities",probabilities);answers.add(question,answer);});
            var response=new JsonObject();response.addProperty("model",JevHttpClient.MODEL);response.add("answers",answers);var usage=new JsonObject();usage.addProperty("input_tokens",7);usage.addProperty("output_tokens",3);response.add("usage",usage);
            var bytes=response.toString().getBytes(StandardCharsets.UTF_8);exchange.sendResponseHeaders(200,bytes.length);try(var output=exchange.getResponseBody()){output.write(bytes);}
        });server.start();
        try(var client=new JevHttpClient(URI.create("http://127.0.0.1:"+server.getAddress().getPort()),"local-business-serialization-only",JevHttpClient.MODEL,Duration.ofSeconds(2))){
          var hiredFacts=new LinkedHashMap<>(facts);hiredFacts.put("recentOwnActions",EmeraldEnterpriseService.recentActions(RoundMemoryTestFixtures.hiredRounds(enterprise,actor),enterprise,actor));
          var mixedEvents=new ArrayList<>(RoundMemoryTestFixtures.hiredRounds(enterprise,actor).stream().filter(e->e.roundTick()<=200100).toList());
          var wait=new EmeraldEnterpriseMarketMemory(true,UUID.randomUUID());wait.answer(200202,"LOT","WAIT");wait.ended(200202,"wait");
          mixedEvents.add(new EmeraldEnterpriseBrainState.Event(200200,enterprise,actor,"MARKET:"+UUID.randomUUID(),wait.encoded(),"jev-market-facts"));
          mixedEvents.add(new EmeraldEnterpriseBrainState.Event(210000,enterprise,actor,"HOLD","selected","jev"));
          var mixedFacts=new LinkedHashMap<>(facts);mixedFacts.put("recentOwnActions",EmeraldEnterpriseService.recentActions(mixedEvents,enterprise,actor));
          var unquotedBrain=new EmeraldEnterpriseBrainState();
          for(int i=0;i<4;i++)EmeraldEnterpriseMarket.unquotedRequest(unquotedBrain,230000+i,enterprise,actor,UUID.randomUUID(),UUID.randomUUID(),false);
          var unquotedFacts=new LinkedHashMap<>(facts);unquotedFacts.put("recentOwnActions",EmeraldEnterpriseService.recentActions(unquotedBrain.events(),enterprise,actor));
          for(var currentFacts:List.of(facts,marketFacts,hiredFacts,mixedFacts,unquotedFacts)){
            var state=EmeraldEnterpriseService.businessObservation(currentFacts,amounts);
            var result=client.evaluateBusinessChoice(state,actions,amounts,EmeraldEnterpriseService.BUSINESS_INSTRUCTIONS).get(3,TimeUnit.SECONDS);assertEquals(actionChoice.get(),result.action().choice());actionChoice.set("WAIT");
            var wire=captured.get();assertNotNull(wire);assertTrue(new String(wire,StandardCharsets.UTF_8).contains("HARVEST_RESEED"));assertTrue(wire.length<=JevHttpClient.MAX_REQUEST_BYTES,"full personal clock/history, all four rounds and 5*64 amounts must fit");
            var parsed=JsonParser.parseString(new String(wire,StandardCharsets.UTF_8)).getAsJsonObject();assertEquals(6,parsed.getAsJsonObject("questions").size());
            var actualActions=parsed.getAsJsonObject("questions").getAsJsonObject("action").getAsJsonObject("criteria");
            assertTrue(actualActions.has("HARVEST_RESEED"),"new action must be a real offered HTTP criterion, not only historical text");
            assertEquals(actions.keySet(),actualActions.keySet(),"every existing legitimate offered action remains present");
            EmeraldFoodObservationFixtures.assertWire(parsed.getAsJsonObject("state"),currentFacts);
            assertEquals(currentFacts.get("ownProductionAvailability"),parsed.getAsJsonObject("state").get("ownProductionAvailability").getAsString());
            for(String operation:amounts.keySet())assertEquals(64,parsed.getAsJsonObject("questions").getAsJsonObject("amount_"+operation).getAsJsonObject("criteria").size());
            for(var name:List.of("publicMarket","publicResponses","recentOwnActions")){
                var table=parsed.getAsJsonObject("state").getAsJsonObject(name);var originals=(List<?>)currentFacts.get(name);var columns=table.getAsJsonArray("columns");
                assertEquals(originals.size(),table.getAsJsonArray("rows").size());assertFalse(columns.isEmpty());
                for(int row=0;row<originals.size();row++)for(int col=0;col<columns.size();col++){
                    var original=(Map<?,?>)originals.get(row);String key=columns.get(col).getAsString();
                    if(table.has("present"))assertEquals(original.containsKey(key),table.getAsJsonArray("present").get(row).getAsJsonArray().asList().contains(new com.google.gson.JsonPrimitive(col)));
                    var actual=table.getAsJsonArray("rows").get(row).getAsJsonArray().get(col).deepCopy();
                    if(key.equals("steps")&&actual.isJsonArray())for(var step:actual.getAsJsonArray()){
                        var values=step.getAsJsonArray();if(table.has("stepLabels"))values.set(0,table.getAsJsonArray("stepLabels").get(values.get(0).getAsInt()));
                        if(table.has("resultLabels")&&values.size()==3)values.set(1,table.getAsJsonArray("resultLabels").get(values.get(1).getAsInt()));
                    }
                    assertEquals(JsonParser.parseString(new GsonBuilder().serializeNulls().create().toJson(original.get(key))),actual);
                }
            }
            System.out.println("enterprise-business-all-five-64-envelope-bytes="+wire.length);
          }
        }finally{server.stop(0);executor.shutdownNow();}
    }
    @Test void fullRoundHistoryFitsActualPlanAndLaborStageRequestsWithoutChangingCandidates() throws Exception {
        var captured=new AtomicReference<byte[]>();var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        var executor=Executors.newVirtualThreadPerTaskExecutor();server.setExecutor(executor);
        server.createContext("/",exchange->{
            var bytes=exchange.getRequestBody().readAllBytes();captured.set(bytes);
            var criteria=JsonParser.parseString(new String(bytes,StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonObject("questions").getAsJsonObject("action").getAsJsonObject("criteria");
            String selected=criteria.has("OFFER_2_64")?"OFFER_2_64":criteria.has("WAIT")?"WAIT":"NO_PLAN";var probabilities=new JsonObject();criteria.keySet().forEach(k->probabilities.addProperty(k,k.equals(selected)?1:0));
            var answer=new JsonObject();answer.addProperty("type","choice");answer.addProperty("choice",selected);answer.addProperty("confidence",1);answer.add("probabilities",probabilities);
            var answers=new JsonObject();answers.add("action",answer);var response=new JsonObject();response.addProperty("model",JevHttpClient.MODEL);response.add("answers",answers);
            var usage=new JsonObject();usage.addProperty("input_tokens",1);usage.addProperty("output_tokens",1);response.add("usage",usage);
            var out=response.toString().getBytes(StandardCharsets.UTF_8);exchange.sendResponseHeaders(200,out.length);try(var stream=exchange.getResponseBody()){stream.write(out);}
        });server.start();
        try(var client=new JevHttpClient(URI.create("http://127.0.0.1:"+server.getAddress().getPort()),"stage-serialization-only",JevHttpClient.MODEL,Duration.ofSeconds(2))){
            for(String stage:List.of("PLAN","WAGE","WORKER","CONFIRM")){
                var facts=new LinkedHashMap<>(fullFacts());facts.remove("amountTransfer");facts.put("stage",stage);facts.put("selectedOperation","HIRE");facts.put("offeredWage",32);
                UUID company=UUID.randomUUID(),owner=UUID.randomUUID();var legacyEvents=RoundMemoryTestFixtures.hiredRounds(company,owner);
                facts.put("ownCashFlow",EmeraldCashFlowObservationFixtures.full(owner));
                UUID knownWorker=legacyEvents.stream().filter(e->!e.actor().equals(owner)).findFirst().orElseThrow().actor();
                var events=legacyEvents.stream().map(e->e.choice().equals("WAGE_32")
                        ?new EmeraldEnterpriseBrainState.Event(e.tick(),e.enterprise(),e.actor(),"OFFER_2_32","offer-to:"+knownWorker,e.provider(),e.roundTick()):e).toList();
                facts.put("recentOwnActions",EmeraldEnterpriseService.recentActions(events,company,owner));
                var choices=new LinkedHashMap<String,String>();choices.put("WAIT","Wait without moving items or approving work.");
                String instructions=EmeraldEnterpriseService.LABOR_INSTRUCTIONS;
                if(stage.equals("PLAN")){choices.clear();choices.putAll(EmeraldEnterpriseService.GOALS);instructions=EmeraldEnterpriseService.GOAL_INSTRUCTIONS;facts.put("replanningFrom","OWN_FOOD");}
                else if(stage.equals("WAGE")){
                    var candidates=List.of(
                            new EmeraldEnterpriseService.WorkerCandidate(UUID.randomUUID(),"farmer","ready"),
                            new EmeraldEnterpriseService.WorkerCandidate(knownWorker,"farmer","ready"));
                    choices.putAll(EmeraldEnterpriseService.wageOfferChoices(candidates,64));
                    facts.put("visibleWorkers",EmeraldEnterpriseService.workerOfferFacts(candidates));
                    facts.remove("offeredWage");assertEquals(129,choices.size());
                }
                else if(stage.equals("WORKER")){instructions=EmeraldEnterpriseService.WORKER_INSTRUCTIONS;choices.put("DECLINE","Refuse this job; keep private assets.");choices.put("ACCEPT","Accept exactly 32 Emeralds after complete actual job.");for(int i=1;i<=64;i++)if(i!=32)choices.put("COUNTER_"+i,"Ask operator to approve "+i+" Emeralds for this same job.");}
                else {choices.put("DECLINE","Refuse worker counteroffer, no job or wage.");choices.put("ACCEPT","Approve worker's exact 32 Emerald counteroffer for actual completed job.");}
                if(stage.equals("WORKER")){
                    facts.keySet().retainAll(Set.of("schema","role","stage","selectedOperation","offeredWage","ownEmeralds","ownCarrots","plantingReserve","consumableCarrots","mealPending","mealPendingMeaning","ownFoodHistory","ownMealClock","ownCashFlow","profession","stockOwnership","task","recentOwnActions","forecast"));
                    facts.putAll(EmeraldFoodObservationFixtures.timing(3,1,1,true,20));
                    facts.put("role","worker");UUID worker=events.stream().filter(e->!e.actor().equals(owner)).findFirst().orElseThrow().actor();
                    facts.put("ownCashFlow",EmeraldCashFlowObservationFixtures.full(worker));
                    facts.put("recentOwnActions",EmeraldEnterpriseService.recentActions(events,company,worker));
                }
                if(stage.equals("CONFIRM"))facts.put("offeredWorker",UUID.randomUUID().toString());
                assertEquals(stage.equals("PLAN")?"NO_PLAN":stage.equals("WAGE")?"OFFER_2_64":"WAIT",client.evaluateChoice(EmeraldEnterpriseService.stageObservation(facts),choices,instructions).get(3,TimeUnit.SECONDS).choice());
                var bytes=captured.get();assertTrue(bytes.length<=JevHttpClient.MAX_REQUEST_BYTES);var parsed=JsonParser.parseString(new String(bytes,StandardCharsets.UTF_8)).getAsJsonObject();
                EmeraldFoodObservationFixtures.assertWire(parsed.getAsJsonObject("state"),facts);
                assertEquals((stage.equals("WORKER")?knownWorker:owner).toString(),
                        parsed.getAsJsonObject("state").getAsJsonObject("ownCashFlow").get("subjectResidentId").getAsString());
                if(stage.equals("WORKER")){
                    assertEquals(1,parsed.getAsJsonObject("state").getAsJsonObject("ownFoodHistory").get("meals").getAsInt(),"worker receives its own history, not the operator's fixture");
                    assertEquals(knownWorker.toString(),parsed.getAsJsonObject("state").getAsJsonObject("ownCashFlow").get("subjectResidentId").getAsString());
                    assertFalse(parsed.getAsJsonObject("state").has("actualBusiness"),"worker does not receive company cash flow");
                }
                assertEquals(stage,parsed.getAsJsonObject("state").get("stage").getAsString());
                assertEquals(choices.keySet(),parsed.getAsJsonObject("questions").getAsJsonObject("action").getAsJsonObject("criteria").keySet());
                assertEquals(new Gson().toJsonTree(EmeraldEnterpriseService.historyTable((List<?>)facts.get("recentOwnActions"))),parsed.getAsJsonObject("state").get("recentOwnActions"));
                if(stage.equals("WAGE")){
                    assertEquals(new Gson().toJsonTree(EmeraldEnterpriseService.historyTable((List<?>)facts.get("visibleWorkers"))),parsed.getAsJsonObject("state").get("visibleWorkers"));
                    var table=parsed.getAsJsonObject("state").getAsJsonObject("visibleWorkers");
                    int identity=table.getAsJsonArray("columns").asList().indexOf(new JsonPrimitive("residentId"));
                    assertEquals(knownWorker.toString(),table.getAsJsonArray("rows").get(1).getAsJsonArray().get(identity).getAsString());
                }
                System.out.println("enterprise-round-stage-"+stage+"-bytes="+bytes.length);
            }
        }finally{server.stop(0);executor.shutdownNow();}
    }
    @Test void expandedBusinessFactsFitUnchangedEnvelopeWithAll64InvestmentAmounts() throws Exception {
        var state=fullFacts();
        var choices=EmeraldEnterpriseService.amountChoices("TAKE_FOOD",512);
        var captured=new AtomicReference<byte[]>();var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        var executor=Executors.newVirtualThreadPerTaskExecutor();server.setExecutor(executor);
        server.createContext("/",exchange->{
            captured.set(exchange.getRequestBody().readAllBytes());
            var probabilities=new JsonObject();choices.keySet().forEach(c->probabilities.addProperty(c,c.equals("TAKE_FOOD_2")?1:0));
            var answer=new JsonObject();answer.addProperty("type","choice");answer.addProperty("choice","TAKE_FOOD_2");answer.addProperty("confidence",1);answer.add("probabilities",probabilities);
            var approval=new JsonObject();approval.addProperty("type","choice");approval.addProperty("choice","WAIT");approval.addProperty("confidence",1);var ap=new JsonObject();ap.addProperty("PROCEED",0);ap.addProperty("WAIT",1);approval.add("probabilities",ap);
            var response=new JsonObject();response.addProperty("model",JevHttpClient.MODEL);var answers=new JsonObject();answers.add("approval",approval);answers.add("quantity",answer);response.add("answers",answers);
            var usage=new JsonObject();usage.addProperty("input_tokens",1);usage.addProperty("output_tokens",1);response.add("usage",usage);
            var bytes=response.toString().getBytes(StandardCharsets.UTF_8);exchange.sendResponseHeaders(200,bytes.length);try(var output=exchange.getResponseBody()){output.write(bytes);}
        });server.start();
        try(var client=new JevHttpClient(URI.create("http://127.0.0.1:"+server.getAddress().getPort()),"local-serialization-only",JevHttpClient.MODEL,Duration.ofSeconds(2))) {
            var decision=client.evaluateAmountChoice(state,choices,EmeraldEnterpriseService.AMOUNT_INSTRUCTIONS).get(3,TimeUnit.SECONDS);
            assertEquals("WAIT",decision.approval().choice());assertEquals("TAKE_FOOD_2",decision.quantity().choice());
            var wire=captured.get();assertNotNull(wire);
            assertTrue(new String(wire,StandardCharsets.UTF_8).contains("HARVEST_RESEED"));assertTrue(wire.length<=JevHttpClient.MAX_REQUEST_BYTES,"full personal facts and all 64 amount choices must fit");
            var parsed=JsonParser.parseString(new String(wire,StandardCharsets.UTF_8)).getAsJsonObject();
            EmeraldFoodObservationFixtures.assertWire(parsed.getAsJsonObject("state"),state);
            assertEquals(64,parsed.getAsJsonObject("questions").getAsJsonObject("quantity").getAsJsonObject("criteria").size());
            assertEquals(2,parsed.getAsJsonObject("questions").getAsJsonObject("approval").getAsJsonObject("criteria").size());
            assertTrue(parsed.getAsJsonObject("state").has("recentOwnActions"));
            assertEquals("minecraft:carrot",parsed.getAsJsonObject("state").getAsJsonObject("amountTransfer").get("item").getAsString());
            assertEquals("unknown",parsed.getAsJsonObject("state").getAsJsonArray("visibleBuyers").get(0).getAsJsonObject().get("privateResources").getAsString());
            System.out.println("enterprise-management-envelope-bytes="+wire.length);
        } finally {server.stop(0);executor.shutdownNow();}
    }
}
