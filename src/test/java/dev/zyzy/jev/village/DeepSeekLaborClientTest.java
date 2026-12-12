package dev.zyzy.jev.village;

import com.google.gson.*;
import com.sun.net.httpserver.HttpServer;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DeepSeekLaborClientTest {
    @Test void actualPlanningHttpListsEveryCapturedDirectLaborModeWithoutChoosingOne() throws Exception {
        var examples=List.of(
                List.of(new LaborSnapshot.Candidate("f0",6,null,false,true)),
                List.of(new LaborSnapshot.Candidate("f0",6,null,true,false)),
                List.of(new LaborSnapshot.Candidate("f0",6,null,true,true)),
                List.of(new LaborSnapshot.Candidate("f0",6,null,true,false),new LaborSnapshot.Candidate("f1",9,null,false,true),new LaborSnapshot.Candidate("f2",12,null,true,true)),
                List.<LaborSnapshot.Candidate>of());
        var expected=List.of("{OFFER:[],OFFER_YIELD:[f0]}","{OFFER:[f0],OFFER_YIELD:[]}",
                "{OFFER:[f0],OFFER_YIELD:[f0]}","{OFFER:[f0,f2],OFFER_YIELD:[f1,f2]}","{OFFER:[],OFFER_YIELD:[]}");
        var body=new AtomicReference<byte[]>();var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/",exchange->{body.set(exchange.getRequestBody().readAllBytes());byte[] response=envelope("{\"action\":\"WAIT\",\"reason\":\"No action chosen\"}").getBytes(StandardCharsets.UTF_8);exchange.sendResponseHeaders(200,response.length);try(var out=exchange.getResponseBody()){out.write(response);}});server.start();
        try{
            var client=new DeepSeekChiefClient(URI.create("http://127.0.0.1:"+server.getAddress().getPort()),"local-direct-modes");
            for(int i=0;i<examples.size();i++){
                assertEquals(LaborAnswer.Action.WAIT,client.decideLabor(new LaborSnapshot(Map.of(),examples.get(i),List.of())).get(5,TimeUnit.SECONDS).action());
                var messages=JsonParser.parseString(new String(body.get(),StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("messages");
                var sent=JsonParser.parseString(messages.get(1).getAsJsonObject().get("content").getAsString()).getAsJsonObject();
                assertEquals(JsonParser.parseString(expected.get(i)),sent.get("capturedDirectLaborProposalAliases"));
                assertEquals(examples.get(i).size(),sent.getAsJsonArray("workers").size());
                for(int j=0;j<examples.get(i).size();j++){
                    var captured=examples.get(i).get(j);var worker=sent.getAsJsonArray("workers").get(j).getAsJsonObject();
                    assertEquals(captured.alias(),worker.get("id").getAsString());assertEquals(captured.wageLimit(),worker.get("wageLimit").getAsInt());
                    assertEquals(captured.privateSeed(),worker.get("privateSeed").getAsBoolean());assertEquals(captured.harvestYield(),worker.get("harvestYield").getAsBoolean());
                }
                var prompt=messages.get(0).getAsJsonObject().get("content").getAsString();
                assertTrue(prompt.contains("capturedDirectLaborProposalAliases"));
                assertFalse(prompt.contains("\"worker\":\"b0\""));
                assertFalse(prompt.contains("\"worker\":\"g0\""));
                assertFalse(prompt.contains("\"worker\":\"i0\""));
                assertEquals(examples.get(i).stream().anyMatch(LaborSnapshot.Candidate::privateSeed),
                        prompt.contains("\"action\":\"OFFER\""));
                assertEquals(examples.get(i).stream().anyMatch(LaborSnapshot.Candidate::harvestYield),
                        prompt.contains("\"action\":\"OFFER_YIELD\""));
                assertTrue(prompt.contains("no pre-existing private seed"));
                assertTrue(prompt.contains("not current execution permission"));
                assertTrue(prompt.contains("noticeOptions"));
                assertTrue(body.get().length<=32768);
            }
        }finally{server.stop(0);}
    }

    @Test void chiefCanChooseExactPublicNoticeTermsWithoutACurrentWorker() throws Exception {
        var snapshot=new LaborSnapshot(Map.of("noticeOptions",List.of(Map.of("id","n0","wageLimit",24,"seedSource","HARVEST_YIELD")),
                "noticeAtPoint",true),List.of(),List.of());
        var body=new AtomicReference<byte[]>();var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/",exchange->{body.set(exchange.getRequestBody().readAllBytes());byte[] response=envelope("{\"action\":\"PUBLISH_JOB\",\"field\":\"n0\",\"wage\":2,\"reason\":\"Offer work for food production\"}").getBytes(StandardCharsets.UTF_8);exchange.sendResponseHeaders(200,response.length);try(var out=exchange.getResponseBody()){out.write(response);}});server.start();
        try{
            var answer=new DeepSeekChiefClient(URI.create("http://127.0.0.1:"+server.getAddress().getPort()),"local-public-notice").decideLabor(snapshot).get(5,TimeUnit.SECONDS);
            assertEquals("PUBLISH_JOB",answer.action().name());assertEquals(0,answer.workerIndex());assertEquals(2,answer.wage());
            var messages=JsonParser.parseString(new String(body.get(),StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("messages");
            assertTrue(messages.get(0).getAsJsonObject().get("content").getAsString().contains("PUBLISH_JOB"));
            var sent=JsonParser.parseString(messages.get(1).getAsJsonObject().get("content").getAsString()).getAsJsonObject();
            assertTrue(sent.getAsJsonArray("workers").isEmpty());assertTrue(sent.getAsJsonObject("observation").get("noticeAtPoint").getAsBoolean());
            assertEquals(JsonParser.parseString("{OFFER:[],OFFER_YIELD:[]}"),sent.get("capturedDirectLaborProposalAliases"));
        }finally{server.stop(0);}
    }
    @Test void undeliveredOwnProposalReachesActualHttpWithoutInventingWorkerRefusalOrPayment() throws Exception {
        var result=new LinkedHashMap<String,Object>();result.put("localResultId",UUID.randomUUID().toString());result.put("resident","r0123456789abcdef");
        result.put("action","OFFER_YIELD");result.put("seedSource","HARVEST_YIELD");result.put("wage",2);result.put("captureTick",100L);result.put("resultTick",145L);
        result.put("result","NOT_DELIVERED");result.put("reason","proposal-conditions-changed");result.put("workerReply","not-requested");
        result.put("contractCreated",false);result.put("workPerformed",0);result.put("deliveredCarrots",0);result.put("paidEmeralds",0);
        var snapshot=new LaborSnapshot(Map.of("treasuryEmeralds",24,"publicCarrots",0,"recentUndeliveredProposals",List.of(result)),
                List.of(new LaborSnapshot.Candidate("f0",24,null,false,true)),List.of());
        var body=new AtomicReference<byte[]>();var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/",exchange->{body.set(exchange.getRequestBody().readAllBytes());byte[] response=envelope("{\"action\":\"WAIT\",\"reason\":\"Consider a fresh opportunity later\"}").getBytes(StandardCharsets.UTF_8);exchange.sendResponseHeaders(200,response.length);try(var out=exchange.getResponseBody()){out.write(response);}});server.start();
        try{
            var client=new DeepSeekChiefClient(URI.create("http://127.0.0.1:"+server.getAddress().getPort()),"local-own-proposal-feedback");
            assertEquals(LaborAnswer.Action.WAIT,client.decideLabor(snapshot).get(5,TimeUnit.SECONDS).action());
            var messages=JsonParser.parseString(new String(body.get(),StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("messages");
            var prompt=messages.get(0).getAsJsonObject().get("content").getAsString();
            var request=JsonParser.parseString(messages.get(1).getAsJsonObject().get("content").getAsString()).getAsJsonObject();
            var observation=request.getAsJsonObject("observation");var history=observation.getAsJsonObject("recentUndeliveredProposals");var sent=history.getAsJsonObject("shared");
            assertEquals("NOT_DELIVERED",sent.get("result").getAsString());assertEquals("not-requested",sent.get("workerReply").getAsString());
            assertEquals(0,sent.get("paidEmeralds").getAsInt());assertEquals(24,observation.get("treasuryEmeralds").getAsInt());
            var columns=history.getAsJsonArray("columns");var names=new ArrayList<String>();columns.forEach(c->names.add(c.getAsString()));
            var first=history.getAsJsonArray("rows").get(0).getAsJsonArray();assertEquals(145,first.get(names.indexOf("resultTick")).getAsInt());
            assertEquals("r0123456789abcdef",first.get(names.indexOf("resident")).getAsString());
            assertEquals(1,request.getAsJsonArray("workers").size());assertTrue(prompt.contains("NOT_DELIVERED"));
            assertTrue(prompt.contains("not a worker refusal"));assertTrue(prompt.contains("WAIT"));
            assertTrue(body.get().length<=32768);System.out.println("undelivered-proposal-http bytes="+body.get().length);
        }finally{server.stop(0);}
    }
    @Test void commonVantageRequestKeepsObservedFarmSeparateFromUnknownStoreAndOptionalMovement() throws Exception {
        var sites=List.of(new ChiefSnapshot.SurveySite("i0","public_farm_store_geometry",18,"unvisited",0,
                "public-asset-register-current-read","carrots",600L));
        var facts=new LinkedHashMap<String,Object>();facts.put("stockObserved",false);facts.put("publicCarrots",null);facts.put("treasuryEmeralds",null);
        facts.put("farmReport",Map.of("registeredPlots",19,"observedMature",1,"unknown",18,"source","chief-visible-nearby-world","observationTick",600));
        var snapshot=new LaborSnapshot(facts,List.of(),List.of(),null,List.of(),sites);
        var body=new AtomicReference<byte[]>();var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/",exchange->{body.set(exchange.getRequestBody().readAllBytes());byte[] reply=envelope("{\"action\":\"SURVEY\",\"worker\":\"i0\",\"reason\":\"Inspect the possible common viewpoint\"}").getBytes(StandardCharsets.UTF_8);exchange.sendResponseHeaders(200,reply.length);try(var out=exchange.getResponseBody()){out.write(reply);}});server.start();
        try{
            var client=new DeepSeekChiefClient(URI.create("http://127.0.0.1:"+server.getAddress().getPort()),"local-common-geometry-only");
            assertEquals(LaborAnswer.Action.SURVEY,client.decideLabor(snapshot).get(5,TimeUnit.SECONDS).action());
            var messages=JsonParser.parseString(new String(body.get(),StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("messages");
            var prompt=messages.get(0).getAsJsonObject().get("content").getAsString();
            var state=JsonParser.parseString(messages.get(1).getAsJsonObject().get("content").getAsString()).getAsJsonObject();
            var observation=state.getAsJsonObject("observation");assertFalse(observation.get("stockObserved").getAsBoolean());
            assertTrue(observation.get("treasuryEmeralds").isJsonNull());assertTrue(observation.get("publicCarrots").isJsonNull());
            assertEquals(1,observation.getAsJsonObject("farmReport").get("observedMature").getAsInt());assertEquals(18,observation.getAsJsonObject("farmReport").get("unknown").getAsInt());
            var site=state.getAsJsonArray("surveys").get(0).getAsJsonObject();assertEquals("public_farm_store_geometry",site.get("purpose").getAsString());assertFalse(site.has("position"));assertFalse(site.has("age"));assertFalse(site.has("stock"));
            assertTrue(prompt.contains("\"worker\":\"i0\""));
            assertFalse(prompt.contains("\"worker\":\"f0\""));
            assertEquals("i0",state.getAsJsonObject("aliasChoices").getAsJsonArray("SURVEY").get(0).getAsString());
            assertTrue(state.getAsJsonObject("aliasChoices").getAsJsonArray("GRANT").isEmpty());
            assertTrue(prompt.contains("predicted distance/path/ray geometry"));assertTrue(state.getAsJsonArray("workers").isEmpty());
            assertEquals(LaborAnswer.Action.WAIT,DeepSeekChiefClient.parseLabor(envelope("{\"action\":\"WAIT\",\"reason\":\"Remain here\"}"),snapshot).action());
            assertThrows(IllegalArgumentException.class,()->DeepSeekChiefClient.parseLabor(envelope("{\"action\":\"OFFER_YIELD\",\"worker\":\"f0\",\"wage\":1,\"reason\":\"Not authorized by geometry\"}"),snapshot));
            assertTrue(body.get().length<=32768);System.out.println("common-vantage-labor-wire bytes="+body.get().length);
            var partial=new ChiefSnapshot(600,List.of(),List.of(),List.of(),List.of(),List.of(),new dev.zyzy.jev.city.CityFoodDemand(1,6,0,0,0,false),1,sites);
            assertTrue(DeepSeekChiefClient.requestJson(partial).contains("public_farm_store_geometry"));assertEquals(ChiefAnswer.Action.WAIT,partial.ruleAction());
        }finally{server.stop(0);}
    }
    @Test void publicFarmSurveyHasCurrentRegisterSourceWithoutInventingFoodKnowledge() throws Exception {
        var farm=new ChiefSnapshot.SurveySite("i0","public_farm",17,"unvisited",0,
                "public-asset-register-current-read","carrots",600L);
        var observation=new LinkedHashMap<String,Object>();observation.put("stockObserved",false);observation.put("farmReport",null);
        observation.put("surveyWindow",new ChiefSnapshot.SurveyWindow(600,19,12,1,7,1,0,1).publicView());
        var snapshot=new LaborSnapshot(observation,List.of(new LaborSnapshot.Candidate("f0",2)),
                List.of(new LaborSnapshot.BuyerCandidate("b0",3)),null,List.of(new LaborSnapshot.GrantCandidate("g0",1,null,false)),List.of(farm));
        var request=JsonParser.parseString(DeepSeekChiefClient.requestJson(snapshot)).getAsJsonObject();
        var state=JsonParser.parseString(request.getAsJsonArray("messages").get(1).getAsJsonObject().get("content").getAsString()).getAsJsonObject();
        var site=state.getAsJsonArray("surveys").get(0).getAsJsonObject();
        assertEquals("public-asset-register-current-read",site.get("source").getAsString());assertEquals(600,site.get("captureTick").getAsLong());
        assertTrue(state.getAsJsonObject("observation").get("farmReport").isJsonNull());
        assertFalse(site.has("age"));assertFalse(site.has("yield"));assertFalse(site.has("position"));
        assertEquals(1,state.getAsJsonArray("workers").size());assertEquals(1,state.getAsJsonArray("buyers").size());assertEquals(1,state.getAsJsonArray("recipients").size());
        assertEquals(LaborAnswer.Action.SURVEY,DeepSeekChiefClient.parseLabor(envelope("{\"action\":\"SURVEY\",\"worker\":\"i0\",\"reason\":\"Inspect registered geometry\"}"),snapshot).action());
        assertEquals(LaborAnswer.Action.WAIT,DeepSeekChiefClient.parseLabor(envelope("{\"action\":\"WAIT\",\"reason\":\"Stay here\"}"),snapshot).action());
        assertThrows(IllegalArgumentException.class,()->DeepSeekChiefClient.parseLabor(envelope("{\"action\":\"SURVEY\",\"worker\":\"i1\",\"reason\":\"not listed\"}"),snapshot));
        assertTrue(DeepSeekChiefClient.requestJson(snapshot).getBytes(StandardCharsets.UTF_8).length<=32768);
        var sent=new AtomicReference<byte[]>();var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/",exchange->{sent.set(exchange.getRequestBody().readAllBytes());byte[] response=envelope("{\"action\":\"SURVEY\",\"worker\":\"i0\",\"reason\":\"Inspect registered boundary\"}").getBytes(StandardCharsets.UTF_8);exchange.sendResponseHeaders(200,response.length);try(var out=exchange.getResponseBody()){out.write(response);}});server.start();
        try{var client=new DeepSeekChiefClient(URI.create("http://127.0.0.1:"+server.getAddress().getPort()),"local-register-fixture");
            assertEquals(LaborAnswer.Action.SURVEY,client.decideLabor(snapshot).get(5,TimeUnit.SECONDS).action());
            assertTrue(new String(sent.get(),StandardCharsets.UTF_8).contains("farmsOutsideWindow"));System.out.println("public-register-labor-wire bytes="+sent.get().length);
        }finally{server.stop(0);}
    }
    @Test void companyInquiryUsesActualPublicHttpWithIndependentRefusalAndExactQuote() throws Exception {
        var snapshot=LaborSnapshot.procurement(Map.of("publicCarrots",7,"buyerRole","ENTERPRISE","company","c0123456789abcdef"),7);
        var response=new AtomicReference<String>(envelope("{\"action\":\"DECLINE\",\"reason\":\"Keep public food\"}"));var sent=new AtomicReference<byte[]>();
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/",exchange->{sent.set(exchange.getRequestBody().readAllBytes());var body=response.get().getBytes(StandardCharsets.UTF_8);exchange.sendResponseHeaders(200,body.length);try(var out=exchange.getResponseBody()){out.write(body);}});server.start();
        try{
            var client=new DeepSeekChiefClient(URI.create("http://127.0.0.1:"+server.getAddress().getPort()),"local-procurement");
            assertEquals(LaborAnswer.Action.DECLINE,client.decideLabor(snapshot).get(5,TimeUnit.SECONDS).action());
            response.set(envelope("{\"action\":\"SELL\",\"worker\":\"b0\",\"carrots\":3,\"price\":2,\"reason\":\"Offer this batch\"}"));
            var quote=client.decideLabor(snapshot).get(5,TimeUnit.SECONDS);assertEquals(3,quote.carrots());assertEquals(2,quote.price());
            var prompt=JsonParser.parseString(new String(sent.get(),StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("messages").get(0).getAsJsonObject().get("content").getAsString();
            assertTrue(prompt.contains("DECLINE"));assertTrue(prompt.contains("company cash is unknown"));assertFalse(prompt.contains("OFFER_YIELD"));
            var messages=JsonParser.parseString(new String(sent.get(),StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("messages");
            assertFalse(JsonParser.parseString(messages.get(1).getAsJsonObject().get("content").getAsString()).getAsJsonObject().has("capturedDirectLaborProposalAliases"));
            assertTrue(sent.get().length<=32768);System.out.println("company-public-quote-wire bytes="+sent.get().length);
        }finally{server.stop(0);}
    }
    @Test void publicYieldOfferUsesActualHttpAndKeepsTheAgreedSeedTerms() throws Exception {
        var snapshot=new LaborSnapshot(Map.of("publicCarrots",0),List.of(new LaborSnapshot.Candidate("f0",6,null,true,true)),List.of());
        var response=new AtomicReference<String>(envelope("{\"action\":\"OFFER_YIELD\",\"worker\":\"f0\",\"wage\":2,\"reason\":\"Harvest using this crop yield\"}"));
        var body=new AtomicReference<byte[]>();var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/",exchange->{body.set(exchange.getRequestBody().readAllBytes());
            byte[] reply=response.get().getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200,reply.length);try(var out=exchange.getResponseBody()){out.write(reply);}});server.start();
        try {
            var client=new DeepSeekChiefClient(URI.create("http://127.0.0.1:"+server.getAddress().getPort()+"/"),"local-fixture-only");
            var answer=client.decideLabor(snapshot).get(5,TimeUnit.SECONDS);
            assertEquals("OFFER_YIELD",answer.action().name());assertEquals(2,answer.wage());assertEquals(0,answer.workerIndex());
            var messages=JsonParser.parseString(new String(body.get(),StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("messages");
            var prompt=messages.get(0).getAsJsonObject().get("content").getAsString();
            assertTrue(prompt.contains("HARVEST_YIELD"));
            assertTrue(prompt.contains("{\"action\":\"OFFER_YIELD\",\"worker\":\"f0\",\"wage\":1,\"reason\":\"short explanation\"}"),
                    "A yield-only worker needs the complete legal JSON syntax, not just a prose action name");
            assertTrue(prompt.contains("OFFER requires privateSeed=true; OFFER_YIELD requires harvestYield=true."));
            var onlyYield=new LaborSnapshot(Map.of(),List.of(new LaborSnapshot.Candidate("f0",6,null,false,true)),List.of());
            assertEquals(LaborAnswer.Action.OFFER_YIELD,client.decideLabor(onlyYield).get(5,TimeUnit.SECONDS).action());
            assertThrows(IllegalArgumentException.class,()->DeepSeekChiefClient.parseLabor(envelope("{\"action\":\"OFFER\",\"worker\":\"f0\",\"wage\":2,\"reason\":\"Cannot use private seed\"}"),onlyYield));
            assertEquals("OFFER",DeepSeekChiefClient.parseLabor(envelope("{\"action\":\"OFFER\",\"worker\":\"f0\",\"wage\":2,\"reason\":\"Old mode remains optional\"}"),snapshot).action().name());
            response.set(envelope("{\"action\":\"ACCEPT\",\"reason\":\"Same yield work and wage\"}"));
            var review=new LaborSnapshot(Map.of(),List.of(),List.of(),new LaborSnapshot.Review(LaborSnapshot.Kind.WAGE,3,0,0,LaborSnapshot.SeedSource.HARVEST_YIELD));
            assertEquals("ACCEPT",client.decideLabor(review).get(5,TimeUnit.SECONDS).action().name());
            var reviewMessages=JsonParser.parseString(new String(body.get(),StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("messages");
            var terms=JsonParser.parseString(reviewMessages.get(1).getAsJsonObject().get("content").getAsString()).getAsJsonObject().getAsJsonObject("counterTerms");
            assertEquals("HARVEST_YIELD",terms.get("seedSource").getAsString());assertEquals(3,terms.get("wage").getAsInt());
            assertTrue(terms.get("workTerms").getAsString().contains("G=1/net0"));
        } finally {server.stop(0);}
    }
    @Test void paidSurveyUsesSharedActualHttpWithUnknownStockAndExactOptionalAlias() throws Exception {
        var observation=new LinkedHashMap<String,Object>();
        for(var field:List.of("treasuryEmeralds","publicCarrots","earnedWagesOwed","foodReports","farmReport"))observation.put(field,null);
        observation.put("stockObserved",false);
        var snapshot=new LaborSnapshot(observation,List.of(),List.of(),null,List.of(),
                List.of(new ChiefSnapshot.SurveySite("i0","public_store",12,"unvisited")));
        var body=new AtomicReference<byte[]>();var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/",exchange->{body.set(exchange.getRequestBody().readAllBytes());
            byte[] reply=envelope("{\"action\":\"SURVEY\",\"worker\":\"i0\",\"reason\":\"Inspect registered public point\"}").getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200,reply.length);try(var out=exchange.getResponseBody()){out.write(reply);}});server.start();
        try {
            var client=new DeepSeekChiefClient(URI.create("http://127.0.0.1:"+server.getAddress().getPort()+"/"),"local-fixture-only");
            var answer=client.decideLabor(snapshot).get(5,TimeUnit.SECONDS);
            assertEquals("SURVEY",answer.action().name());assertEquals(0,answer.workerIndex());
            assertEquals(0,answer.wage()+answer.carrots()+answer.price());assertEquals(17,answer.promptTokens());
            var messages=JsonParser.parseString(new String(body.get(),StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("messages");
            var state=JsonParser.parseString(messages.get(1).getAsJsonObject().get("content").getAsString()).getAsJsonObject();
            assertEquals(1,state.getAsJsonArray("surveys").size());
            var obs=state.getAsJsonObject("observation");for(var field:List.of("treasuryEmeralds","publicCarrots","earnedWagesOwed","foodReports","farmReport"))assertTrue(obs.get(field).isJsonNull(),field);
            assertEquals(0,state.getAsJsonArray("workers").size());assertEquals(0,state.getAsJsonArray("buyers").size());assertEquals(0,state.getAsJsonArray("recipients").size());
            for(var invalid:List.of("{\"action\":\"SURVEY\",\"worker\":\"i1\",\"reason\":\"changed alias\"}","{\"action\":\"SURVEY\",\"worker\":\"i0\",\"wage\":1,\"reason\":\"not work\"}"))
                assertThrows(IllegalArgumentException.class,()->DeepSeekChiefClient.parseLabor(envelope(invalid),snapshot));
            assertEquals(LaborAnswer.Action.WAIT,DeepSeekChiefClient.parseLabor(envelope("{\"action\":\"WAIT\",\"reason\":\"Wait freely\"}"),snapshot).action());
            var review=new LaborSnapshot(Map.of(),List.of(),List.of(),new LaborSnapshot.Review(LaborSnapshot.Kind.WAGE,1,0,0));
            var reviewPrompt=JsonParser.parseString(DeepSeekChiefClient.requestJson(review)).getAsJsonObject().getAsJsonArray("messages").get(0).getAsJsonObject().get("content").getAsString();
            assertFalse(reviewPrompt.contains("SURVEY"),"A counteroffer must not invite escaping into a survey");
            var legacyPrompt=JsonParser.parseString(DeepSeekChiefClient.requestJson(new ChiefSnapshot(1,List.of(new ChiefSnapshot.Worker("w0","farmer",1,1F))))).getAsJsonObject().getAsJsonArray("messages").get(0).getAsJsonObject().get("content").getAsString();
            assertFalse(legacyPrompt.contains("SURVEY"),"Legacy no-survey prompt stays unchanged");
            assertThrows(IllegalArgumentException.class,()->DeepSeekChiefClient.parseLabor(envelope("{\"action\":\"SURVEY\",\"worker\":\"i0\",\"reason\":\"cannot escape counteroffer\"}"),review));
            assertFalse(state.toString().contains("BlockPos"));assertFalse(state.toString().contains("position"));
        }finally{server.stop(0);}
    }
    @Test void actualTransportSupportsVoluntaryGrantWithoutDeletingWagesSalesOrWait() throws Exception {
        var recipients=java.util.stream.IntStream.range(0,8).mapToObj(i->new LaborSnapshot.GrantCandidate("g"+i,64,
                new LaborSnapshot.Resident("r0123456789abcde"+i,new LaborSnapshot.FoodReport(0,true),9F),i==7)).toList();
        var snapshot=new LaborSnapshot(Map.of("publicCarrots",64,"candidateWindow",LaborSnapshot.CANDIDATE_WINDOW_MEANING),List.of(new LaborSnapshot.Candidate("f0",6)),
                List.of(new LaborSnapshot.BuyerCandidate("b0",64)),null,recipients);
        var body=new AtomicReference<byte[]>();var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/",exchange->{body.set(exchange.getRequestBody().readAllBytes());
            byte[] reply=envelope("{\"action\":\"GRANT\",\"worker\":\"g7\",\"carrots\":64,\"reason\":\"Share public food\"}").getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200,reply.length);try(var out=exchange.getResponseBody()){out.write(reply);}});server.start();
        try {
            var client=new DeepSeekChiefClient(URI.create("http://127.0.0.1:"+server.getAddress().getPort()+"/"),"local-fixture-only");
            var answer=client.decideLabor(snapshot).get(5,TimeUnit.SECONDS);
            assertEquals("GRANT",answer.action().name());assertEquals(7,answer.workerIndex());assertEquals(64,answer.carrots());
            assertEquals(0,answer.price());assertEquals(0,answer.wage());assertTrue(body.get().length<=16384);
            var messages=JsonParser.parseString(new String(body.get(),StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("messages");
            var state=JsonParser.parseString(messages.get(1).getAsJsonObject().get("content").getAsString()).getAsJsonObject();
            assertTrue(state.getAsJsonObject("observation").get("candidateWindow").getAsString().contains("Unlisted is not absent or unwilling"));
            assertEquals(8,state.getAsJsonArray("recipients").size());assertEquals(64,state.getAsJsonArray("recipients").get(7).getAsJsonObject().get("maxCarrots").getAsInt());
            assertEquals(1,state.getAsJsonArray("workers").size());assertEquals(1,state.getAsJsonArray("buyers").size());
            var system=messages.get(0).getAsJsonObject().get("content").getAsString();assertTrue(system.contains("WAIT"));assertTrue(system.contains("no Emerald"));
            assertThrows(DeepSeekChiefClient.Failure.class,()->DeepSeekChiefClient.parseLabor(envelope("{\"action\":\"GRANT\",\"worker\":\"g7\",\"carrots\":65,\"reason\":\"too much\"}"),snapshot));
            assertEquals(LaborAnswer.Action.WAIT,DeepSeekChiefClient.parseLabor(envelope("{\"action\":\"WAIT\",\"reason\":\"wait freely\"}"),snapshot).action());
        }finally{server.stop(0);}
    }
    @Test void publicWorkerIdentityAndFoodReachChiefEvenWithoutASaleCandidate() {
        var resident = new LaborSnapshot.Resident("r0123456789abcdef",
                new LaborSnapshot.FoodReport(0,true),9F);
        var snapshot = new LaborSnapshot(Map.of("publicCarrots",0,
                "recentCompletedContracts",List.of(Map.of("resident",resident.id(),"wage",2))),
                List.of(new LaborSnapshot.Candidate("f0",6,resident)),List.of());
        var messages=JsonParser.parseString(DeepSeekChiefClient.requestJson(snapshot))
                .getAsJsonObject().getAsJsonArray("messages");
        var state=JsonParser.parseString(messages.get(1).getAsJsonObject().get("content").getAsString()).getAsJsonObject();
        var worker=state.getAsJsonArray("workers").get(0).getAsJsonObject();
        var observed=worker.getAsJsonObject("resident");
        assertEquals("r0123456789abcdef",observed.get("id").getAsString());
        assertEquals(9F,observed.get("healthHp").getAsFloat());
        assertEquals(0,observed.getAsJsonObject("food").get("consumableCarrots").getAsInt());
        assertTrue(observed.getAsJsonObject("food").get("pendingMeal").getAsBoolean());
        assertEquals(0,state.getAsJsonArray("buyers").size());
        assertEquals(observed.get("id"),state.getAsJsonObject("observation")
                .getAsJsonArray("recentCompletedContracts").get(0).getAsJsonObject().get("resident"));
        assertFalse(observed.has("walletEmeralds"));assertFalse(observed.has("income"));
        var unreported=new LaborSnapshot(Map.of(),List.of(new LaborSnapshot.Candidate("f0",6,
                new LaborSnapshot.Resident(resident.id(),null,9F))),List.of());
        var unreportedMessages=JsonParser.parseString(DeepSeekChiefClient.requestJson(unreported)).getAsJsonObject().getAsJsonArray("messages");
        var unreportedState=JsonParser.parseString(unreportedMessages.get(1).getAsJsonObject().get("content").getAsString()).getAsJsonObject();
        var unreportedResident=unreportedState.getAsJsonArray("workers").get(0).getAsJsonObject().getAsJsonObject("resident");
        assertTrue(unreportedResident.has("food"));assertTrue(unreportedResident.get("food").isJsonNull());
        var unknown=new LaborSnapshot(Map.of(),List.of(new LaborSnapshot.Candidate("f0",6)),List.of());
        var unknownMessages=JsonParser.parseString(DeepSeekChiefClient.requestJson(unknown)).getAsJsonObject().getAsJsonArray("messages");
        var unknownState=JsonParser.parseString(unknownMessages.get(1).getAsJsonObject().get("content").getAsString()).getAsJsonObject();
        assertTrue(unknownState.getAsJsonArray("workers").get(0).getAsJsonObject().get("resident").isJsonNull());
    }
    private static LaborSnapshot snapshot() {
        return new LaborSnapshot(Map.of("treasuryEmeralds", 6, "publicCarrots", 12, "growthForecast", "unknown"),
                List.of(new LaborSnapshot.Candidate("f0", 6)), List.of(new LaborSnapshot.BuyerCandidate("b0", 12)));
    }
    private static String envelope(String proposal) {
        var root = new JsonObject(); root.addProperty("model", DeepSeekChiefClient.MODEL);
        var message = new JsonObject(); message.addProperty("content", proposal);
        var choice = new JsonObject(); choice.addProperty("finish_reason", "stop"); choice.add("message", message);
        var choices = new JsonArray(); choices.add(choice); root.add("choices", choices);
        var usage = new JsonObject(); usage.addProperty("prompt_tokens", 17); usage.addProperty("completion_tokens", 4); root.add("usage", usage);
        return root.toString();
    }
    @Test void actualSharedTransportSendsFrozenPublicFactsAndReturnsConcreteSale() throws Exception {
        var mutableReport = new LinkedHashMap<String, Object>(); mutableReport.put("knownPublicCarrots", 12);
        var observation = new LinkedHashMap<String, Object>(); observation.put("publicReport", mutableReport);
        var snapshot = new LaborSnapshot(observation, List.of(new LaborSnapshot.Candidate("f0", 6)),
                List.of(new LaborSnapshot.BuyerCandidate("b0",12,new LaborSnapshot.FoodReport(0,true),"f0",false),
                        new LaborSnapshot.BuyerCandidate("b1",12,null,null,true)));
        mutableReport.put("knownPublicCarrots", 999); observation.put("afterCapture", true);
        var body = new AtomicReference<byte[]>(); var auth = new AtomicReference<String>();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/chat/completions", exchange -> {
            body.set(exchange.getRequestBody().readAllBytes()); auth.set(exchange.getRequestHeaders().getFirst("Authorization"));
            byte[] reply = envelope("{\"action\":\"SELL\",\"worker\":\"b0\",\"carrots\":3,\"price\":4,\"reason\":\"Sell public surplus\"}").getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, reply.length);
            try (var stream = exchange.getResponseBody()) { stream.write(reply); }
        });
        server.start();
        try {
            var client = new DeepSeekChiefClient(URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/chat/completions"), "local-fixture-only");
            var answer = client.decideLabor(snapshot).get(5, TimeUnit.SECONDS);
            assertEquals(LaborAnswer.Action.SELL, answer.action()); assertEquals(0, answer.workerIndex());
            assertEquals(3, answer.carrots()); assertEquals(4, answer.price()); assertEquals(0, answer.wage());
            assertEquals(17, answer.promptTokens()); assertEquals(4, answer.completionTokens());
            assertEquals("Bearer local-fixture-only", auth.get()); assertTrue(body.get().length <= 8192);
            var messages = JsonParser.parseString(new String(body.get(), StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("messages");
            var state = JsonParser.parseString(messages.get(1).getAsJsonObject().get("content").getAsString()).getAsJsonObject();
            assertEquals("economy-chief-production-sales-v1", state.get("schema").getAsString());
            assertEquals(12, state.getAsJsonObject("observation").getAsJsonObject("publicReport").get("knownPublicCarrots").getAsInt());
            assertFalse(state.getAsJsonObject("observation").has("afterCapture"));
            assertEquals(6, state.getAsJsonArray("workers").get(0).getAsJsonObject().get("wageLimit").getAsInt());
            var buyer=state.getAsJsonArray("buyers").get(0).getAsJsonObject();
            assertEquals("f0",buyer.get("worker").getAsString());assertFalse(buyer.get("self").getAsBoolean());
            assertEquals(0,buyer.getAsJsonObject("food").get("consumableCarrots").getAsInt());
            assertTrue(buyer.getAsJsonObject("food").get("pendingMeal").getAsBoolean());
            var unknown=state.getAsJsonArray("buyers").get(1).getAsJsonObject();
            assertTrue(unknown.get("self").getAsBoolean());assertTrue(unknown.get("food").isJsonNull());
            assertTrue(unknown.get("worker").isJsonNull());
            assertFalse(buyer.has("walletEmeralds"));assertFalse(unknown.has("walletEmeralds"));
        } finally { server.stop(0); }
    }
    @Test void concreteTermsMustMatchOfferedWorkerAndIntegerBudgetWithoutChangingLegacyProtocol() {
        var original = snapshot();
        var snapshot = new LaborSnapshot(original.observation(),original.workers(),original.buyers(),null,
                List.of(new LaborSnapshot.GrantCandidate("g0",1,null,false)));
        var onlyYield = new LaborSnapshot(Map.of(),List.of(new LaborSnapshot.Candidate("f0",24,null,false,true)),List.of());
        var unsupported = assertThrows(DeepSeekChiefClient.Failure.class,()->DeepSeekChiefClient.parseLabor(
                envelope("{\"action\":\"OFFER\",\"worker\":\"f0\",\"wage\":1,\"reason\":\"private-remote-reason\"}"),onlyYield));
        assertEquals(DeepSeekChiefClient.FailureClass.PROTOCOL_ANSWER,DeepSeekChiefClient.failureClass(unsupported));
        assertEquals("chief-protocol-answer-seed-mode",DeepSeekChiefClient.failureCode(unsupported));
        assertEquals(DeepSeekChiefClient.failureCode(unsupported),unsupported.getMessage());assertNull(unsupported.getCause());
        var offer = DeepSeekChiefClient.parseLabor(envelope("{\"action\":\"OFFER\",\"worker\":\"f0\",\"wage\":6,\"reason\":\"Pay for delivery\"}"), snapshot);
        assertEquals(6, offer.wage()); assertEquals(0, offer.carrots());
        var wait = DeepSeekChiefClient.parseLabor(envelope("{\"action\":\"WAIT\",\"reason\":\"Observe first\"}"), snapshot);
        assertEquals(-1, wait.workerIndex());
        var invalid = Map.ofEntries(
                Map.entry("{\"action\":\"OFFER\",\"worker\":\"f1\",\"wage\":1,\"reason\":\"Unknown\"}","worker"),
                Map.entry("{\"action\":\"OFFER\",\"worker\":\"f0\",\"wage\":7,\"reason\":\"Over budget\"}","answer-wage-range"),
                Map.entry("{\"action\":\"OFFER\",\"worker\":\"f0\",\"wage\":1.5,\"reason\":\"Fraction\"}","answer-wage-type"),
                Map.entry("{\"action\":\"OFFER\",\"worker\":\"f0\",\"wage\":\"1\",\"reason\":\"private-remote-reason\"}","answer-wage-type"),
                Map.entry("{\"action\":\"SELL\",\"worker\":\"b0\",\"carrots\":13,\"price\":1,\"reason\":\"Missing stock\"}","answer-sale-carrots-range"),
                Map.entry("{\"action\":\"SELL\",\"worker\":\"b0\",\"carrots\":\"1\",\"price\":1,\"reason\":\"private-remote-reason\"}","answer-sale-carrots-type"),
                Map.entry("{\"action\":\"SELL\",\"worker\":\"b0\",\"carrots\":1,\"price\":129,\"reason\":\"Out of range\"}","answer-sale-price-range"),
                Map.entry("{\"action\":\"SELL\",\"worker\":\"b0\",\"carrots\":1,\"price\":\"1\",\"reason\":\"private-remote-reason\"}","answer-sale-price-type"),
                Map.entry("{\"action\":\"GRANT\",\"worker\":\"g0\",\"carrots\":2,\"reason\":\"Out of range\"}","answer-grant-carrots-range"),
                Map.entry("{\"action\":\"GRANT\",\"worker\":\"g0\",\"carrots\":\"1\",\"reason\":\"private-remote-reason\"}","answer-grant-carrots-type"),
                Map.entry("{\"action\":\"WAIT\",\"worker\":\"f0\",\"reason\":\"Ambiguous\"}","action"));
        for (var entry : invalid.entrySet()) {
            var failure = assertThrows(DeepSeekChiefClient.Failure.class, () -> DeepSeekChiefClient.parseLabor(envelope(entry.getKey()), snapshot));
            assertEquals("chief-protocol-"+entry.getValue(),DeepSeekChiefClient.failureCode(failure));
            assertEquals(entry.getValue().startsWith("answer-")?DeepSeekChiefClient.FailureClass.PROTOCOL_ANSWER:
                    entry.getValue().equals("worker")?DeepSeekChiefClient.FailureClass.PROTOCOL_WORKER:DeepSeekChiefClient.FailureClass.PROTOCOL_ACTION,
                    DeepSeekChiefClient.failureClass(failure));
            assertEquals(DeepSeekChiefClient.failureCode(failure),failure.getMessage());assertNull(failure.getCause());
            assertFalse(failure.getMessage().contains("private-remote-reason"));
        }
        assertEquals(1,DeepSeekChiefClient.parseLabor(envelope("{\"action\":\"OFFER\",\"worker\":\"f0\",\"wage\":1.0,\"reason\":\"Existing exact integer representation\"}"),snapshot).wage());
        String badUsage = envelope("{\"action\":\"WAIT\",\"reason\":\"Observe first\"}").replace("\"prompt_tokens\":17", "\"prompt_tokens\":1.5");
        assertThrows(IllegalArgumentException.class, () -> DeepSeekChiefClient.parseLabor(badUsage, snapshot));
        assertEquals(ChiefAnswer.Action.WORK, DeepSeekChiefClient.parse(envelope("{\"action\":\"WORK\",\"worker\":\"w0\",\"reason\":\"Legacy work\"}"), 1).action());
    }

    @Test void reasonAndModelFailuresHaveFixedFieldDiagnosticsWithoutRetainingRemoteText() {
        for(var entry:Map.of(" ","blank","x".repeat(513),"length","secret-remote-text\nsecond-line","control").entrySet()) {
            var proposal=new JsonObject();proposal.addProperty("action","WAIT");proposal.addProperty("reason",entry.getKey());
            var failure=assertThrows(IllegalArgumentException.class,()->DeepSeekChiefClient.parseLabor(envelope(proposal.toString()),snapshot()));
            assertEquals(DeepSeekChiefClient.FailureClass.PROTOCOL_REASON,DeepSeekChiefClient.failureClass(failure));
            assertEquals("chief-protocol-reason-"+entry.getValue(),DeepSeekChiefClient.failureCode(failure));
            assertFalse(failure.getMessage().contains("secret-remote-text"));assertNull(failure.getCause());
        }
        String boundary="😀".repeat(512);var proposal=new JsonObject();proposal.addProperty("action","WAIT");proposal.addProperty("reason",boundary);
        assertEquals(boundary,DeepSeekChiefClient.parseLabor(envelope(proposal.toString()),snapshot()).reason());
        var body=JsonParser.parseString(envelope("{\"action\":\"WAIT\",\"reason\":\"Observe\"}")).getAsJsonObject();body.addProperty("model","remote model text");
        var failure=assertThrows(IllegalArgumentException.class,()->DeepSeekChiefClient.parseLabor(body.toString(),snapshot()));
        assertEquals(DeepSeekChiefClient.FailureClass.PROTOCOL_MODEL,DeepSeekChiefClient.failureClass(failure));assertEquals("chief-protocol-model",DeepSeekChiefClient.failureCode(failure));
    }

    /** Bounded protocol fixture, not an economic acceptance run or an arbitrary 64-contract maximum. */
    @Test void eightCandidatesAndRecentWindowsFitProductionRequestWithSettlementEvidence() {
        var residents=java.util.stream.IntStream.range(0,8).mapToObj(i->new LaborSnapshot.Resident(
                "r0123456789abcde"+i,new LaborSnapshot.FoodReport(512,true),19F)).toList();
        var workers = java.util.stream.IntStream.range(0,8).mapToObj(i -> new LaborSnapshot.Candidate("f"+i,64,residents.get(i),true,true)).toList();
        var buyers = java.util.stream.IntStream.range(0,8).mapToObj(i -> new LaborSnapshot.BuyerCandidate("b"+i,64,
                new LaborSnapshot.FoodReport(512,true),"f"+i,false,residents.get(i))).toList();
        var completed = new ArrayList<Map<String,Object>>(); var replies = new ArrayList<Map<String,Object>>();
        var trades = new ArrayList<Map<String,Object>>(); var feedback = new ArrayList<Map<String,Object>>();
        var farms = new ArrayList<Map<String,Object>>();
        for(int i=0;i<8;i++) {
            completed.add(Map.of("resident",residents.get(i).id(),"wage",64,"grossHarvest",64,"seedCost",1,"netDelivered",63,"seedSource","HARVEST_YIELD"));
            replies.add(Map.of("resident",residents.get(i).id(),"wage",64,"stage","CANCELLED","actuallyDelivered",62,"outcome","delivery-expired","seedSource","HARVEST_YIELD"));
            trades.add(Map.of("tick",144000L+i,"carrots",64,"emeralds",128));
            feedback.add(Map.of("tick",144000L+i,"carrots",64,"emeralds",128,"outcome","NAVIGATION_UNAVAILABLE","termsOrigin","BUYER_COUNTER"));
            farms.add(Map.of("id","f"+i,"distance",23.123456));
        }
        var observation = new LinkedHashMap<String,Object>();
        observation.put("schema","emerald-labor-production-sales-v1");observation.put("candidateWindow",LaborSnapshot.CANDIDATE_WINDOW_MEANING);
        observation.put("treasuryEmeralds",128); observation.put("publicCarrots",64); observation.put("registeredLivingResidents",20L);
        observation.put("earnedWagesOwed",0L);observation.put("stockObserved",true); observation.put("currentCandidates",Map.of("laborOffer",true,"publicSale",true,"publicGrant",true,"survey",true));
        observation.put("recentPublicRequests",java.util.Collections.nCopies(8,Map.of("id",UUID.randomUUID().toString(),"resident","r0123456789abcdef","kind","ASK_PUBLIC","tick",144000L,"response","UNOBSERVED","responseTick",-1L)));
        observation.put("publicRequestMeaning","Voluntary requests to hear terms only; not consent, jobs, stock, priority, or permission. PLANNED means a general chief proposal was observed, not that this resident was served.");
        observation.put("publicSaleCashFlow","SELL: public carrots to consenting buyer; buyer Emeralds to treasury only at settlement. Needs public stock/buyer, not treasury cash/job.");
        observation.put("dayTicks",24000); observation.put("carrotsPerAdultMeal",1);
        observation.put("chiefOwnHunger",Map.of("pendingTicks",25200L,"damageInTicks",1200L,"difficulty","NORMAL"));
        observation.put("chiefOwnHealthHp",19F);
        observation.put("publicFoodAccess","Separate voluntary paid purchase or explicit GRANT with recipient consent; WAIT feeds nobody.");
        observation.put("foodReports",Map.of("complete",true,"adultResidents",20,"unknownResidents",0,"reportedConsumableCarrots",20,
                "pendingMeals",8,"oldestReportAgeTicks",1200L,"publicPortions",64,"privatePortionsNotAllocated",20,"pendingWithoutOwnMeal",1,"minimumUncoveredMeals",0));
        observation.put("unfinishedContracts",List.of());
        observation.put("recentCompletedContracts",completed); observation.put("recentContractReplies",replies);
        observation.put("recentUndeliveredProposals",java.util.stream.IntStream.range(0,8).mapToObj(i->Map.<String,Object>ofEntries(
                Map.entry("localResultId",UUID.randomUUID().toString()),Map.entry("resident",residents.get(i).id()),Map.entry("action","OFFER_YIELD"),
                Map.entry("seedSource","HARVEST_YIELD"),Map.entry("wage",64),Map.entry("captureTick",144000L+i),Map.entry("resultTick",144145L+i),
                Map.entry("result","NOT_DELIVERED"),Map.entry("reason","proposal-conditions-changed"),Map.entry("workerReply","not-requested"),
                Map.entry("contractCreated",false),Map.entry("workPerformed",0),Map.entry("deliveredCarrots",0),Map.entry("paidEmeralds",0))).toList());
        observation.put("treasuryIncome",1024L); observation.put("treasuryExpense",512L);
        observation.put("recentPublicQuoteResponses",feedback);
        observation.put("farmReport",Map.of("registeredPlots",8,"observedMature",8,"observedGrowing",0,"observedEmpty",0,
                "observedDamagedSoil",0,"unknown",0,"source","chief-visible-nearby-world"));
        observation.put("futureHarvestForecast","Unknown forecast/yield. Each observed mature plot yields once with one seed cost; damaged soil needs repair.");
        observation.put("farmCandidates",farms);
        observation.put("farmJob",Map.of("job","harvest and replant one mature carrot plot; deposit only its net new carrots","seedCost",1));
        observation.put("farmCandidateMeaning","Executable jobs only; empty means unavailable now (growing/busy/blocked), not no farmers.");
        for(boolean settled:List.of(true,false)) {
            observation.put("recentFoodTrades",settled?trades:List.of());
            var evidence = new LinkedHashMap<String,Object>();
            evidence.put("scope","latest-up-to-8-retained-settlements"); evidence.put("settledTradeCount",settled?8:0);
            evidence.put("lastSettledBatch",settled?trades.getLast():null);
            evidence.put("priceEvidence",settled?"ACTUAL_SETTLED_BATCHES":"NO_RETAINED_SETTLEMENT");
            observation.put("marketSettlementEvidence",evidence);
            observation.put("recentPublicFoodGrants",java.util.Collections.nCopies(8,Map.of("id",UUID.randomUUID().toString(),"resident","r0123456789abcdef","carrots",64,"tick",Long.MAX_VALUE,"outcome","DELIVERED","operation","GRANT")));
            var recipients=java.util.stream.IntStream.range(0,8).mapToObj(i->new LaborSnapshot.GrantCandidate("g"+i,64,workers.get(i).resident(),i==7)).toList();
            var surveys=java.util.stream.IntStream.range(0,8).mapToObj(i->new ChiefSnapshot.SurveySite("i"+i,"public_square",48,"food-priority",1)).toList();
            var snapshot = new LaborSnapshot(observation,workers,buyers,null,recipients,surveys);
            System.out.println("paid-survey-complete-wire settled="+settled+" bytes="+DeepSeekChiefClient.laborPayloadBytes(snapshot));
            String request = assertDoesNotThrow(() -> DeepSeekChiefClient.requestJson(snapshot),
                    "8 workers / 8 buyers / 8 completed / 8 replies / "+(settled?8:0)+" trades / 8 feedback");
            int bytes = request.getBytes(StandardCharsets.UTF_8).length;
            System.out.println("buyer-demand-wire settled="+settled+" bytes="+bytes);
            assertTrue(bytes<=32768,()->"Production request UTF-8 bytes="+bytes);
            var messages = JsonParser.parseString(request).getAsJsonObject().getAsJsonArray("messages");
            var state = JsonParser.parseString(messages.get(1).getAsJsonObject().get("content").getAsString()).getAsJsonObject();
            var wireObservation = state.getAsJsonObject("observation");
            assertEquals(8,state.getAsJsonArray("workers").size()); assertEquals(8,state.getAsJsonArray("buyers").size());assertEquals(8,state.getAsJsonArray("recipients").size());assertEquals(8,state.getAsJsonArray("surveys").size());
            for(int i=0;i<8;i++) {
                var buyer=state.getAsJsonArray("buyers").get(i).getAsJsonObject();
                assertEquals("f"+i,buyer.get("worker").getAsString());
                assertEquals(512,buyer.getAsJsonObject("food").get("consumableCarrots").getAsInt());
                assertTrue(buyer.getAsJsonObject("food").get("pendingMeal").getAsBoolean());
                assertFalse(buyer.has("walletEmeralds"));
                var worker=state.getAsJsonArray("workers").get(i).getAsJsonObject();
                assertEquals(worker.get("resident"),buyer.get("resident"));
            }
            assertEquals(8,wireObservation.getAsJsonArray("recentCompletedContracts").size());
            assertEquals(8,wireObservation.getAsJsonArray("recentContractReplies").size());
            assertEquals(8,wireObservation.getAsJsonArray("recentPublicQuoteResponses").size());
            assertEquals(settled?8:0,wireObservation.getAsJsonArray("recentFoodTrades").size());
            var wireEvidence = wireObservation.getAsJsonObject("marketSettlementEvidence");
            assertEquals(settled?8:0,wireEvidence.get("settledTradeCount").getAsInt());
            assertEquals("latest-up-to-8-retained-settlements",wireEvidence.get("scope").getAsString());
            if(settled) assertEquals(128,wireEvidence.getAsJsonObject("lastSettledBatch").get("emeralds").getAsInt());
            else assertTrue(!wireEvidence.has("lastSettledBatch") || wireEvidence.get("lastSettledBatch").isJsonNull());
        }
    }

    @Test void actualHttpReviewBindsFrozenWageAndSaleTermsWithoutPrivateBuyerFacts() throws Exception {
        var report = new LinkedHashMap<String, Object>(); report.put("publicCarrots", 12);
        var observation = new LinkedHashMap<String, Object>(); observation.put("publicReport", report);
        var wage = new LaborSnapshot(observation, List.of(), List.of(),
                new LaborSnapshot.Review(LaborSnapshot.Kind.WAGE, 7, 0, 0));
        report.put("publicCarrots", 999); observation.put("afterCapture", true);
        var bodies = new java.util.concurrent.ConcurrentLinkedQueue<byte[]>();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/chat/completions", exchange -> {
            bodies.add(exchange.getRequestBody().readAllBytes());
            byte[] reply = envelope("{\"action\":\"ACCEPT\",\"reason\":\"Accept these exact terms\"}").getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, reply.length);
            try (var stream = exchange.getResponseBody()) { stream.write(reply); }
        });
        server.start();
        try {
            var client = new DeepSeekChiefClient(URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/chat/completions"), "local-fixture-only");
            var wageAnswer = client.decideLabor(wage).get(5, TimeUnit.SECONDS);
            var sale = new LaborSnapshot(Map.of("publicCarrots", 12, "treasuryEmeralds", 0), List.of(), List.of(),
                    new LaborSnapshot.Review(LaborSnapshot.Kind.SALE, 0, 3, 4));
            var saleAnswer = client.decideLabor(sale).get(5, TimeUnit.SECONDS);
            for (var answer : List.of(wageAnswer, saleAnswer)) {
                assertEquals(LaborAnswer.Action.ACCEPT, answer.action()); assertEquals(-1, answer.workerIndex());
                assertEquals(0, answer.wage()); assertEquals(0, answer.carrots()); assertEquals(0, answer.price());
                assertEquals(17, answer.promptTokens()); assertEquals(4, answer.completionTokens());
            }
            byte[] wageBody = bodies.remove(); byte[] saleBody = bodies.remove(); assertTrue(bodies.isEmpty());
            assertTrue(wageBody.length <= 8192); assertTrue(saleBody.length <= 8192);
            var wageMessages = JsonParser.parseString(new String(wageBody, StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("messages");
            var wageState = JsonParser.parseString(wageMessages.get(1).getAsJsonObject().get("content").getAsString()).getAsJsonObject();
            assertFalse(wageState.has("capturedDirectLaborProposalAliases"));
            assertEquals(12, wageState.getAsJsonObject("observation").getAsJsonObject("publicReport").get("publicCarrots").getAsInt());
            assertFalse(wageState.getAsJsonObject("observation").has("afterCapture"));
            assertEquals(Set.of("kind", "wage"), wageState.getAsJsonObject("counterTerms").keySet());
            assertEquals("WAGE", wageState.getAsJsonObject("counterTerms").get("kind").getAsString());
            assertEquals(7, wageState.getAsJsonObject("counterTerms").get("wage").getAsInt());
            assertEquals(0, wageState.getAsJsonArray("workers").size()); assertEquals(0, wageState.getAsJsonArray("buyers").size());
            String prompt = wageMessages.get(0).getAsJsonObject().get("content").getAsString();
            assertTrue(prompt.contains("ACCEPT binds exactly")); assertTrue(prompt.contains("private wallet is unknown"));
            assertTrue(prompt.contains("EMPLOYER")); assertTrue(prompt.contains("WORKER"));
            assertTrue(prompt.contains("treasury pays counterTerms.wage existing Emeralds to the worker"));
            assertTrue(prompt.contains("delivers its net new carrots into the public barrel"));
            assertFalse(prompt.contains("treasury receives that exact total batch price"));
            var saleMessages = JsonParser.parseString(new String(saleBody, StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("messages");
            var saleState = JsonParser.parseString(saleMessages.get(1).getAsJsonObject().get("content").getAsString()).getAsJsonObject();
            assertFalse(saleState.has("capturedDirectLaborProposalAliases"));
            var terms = saleState.getAsJsonObject("counterTerms");
            assertEquals(Set.of("kind", "carrots", "price"), terms.keySet());
            assertEquals("SALE", terms.get("kind").getAsString()); assertEquals(3, terms.get("carrots").getAsInt()); assertEquals(4, terms.get("price").getAsInt());
            assertEquals(0, saleState.getAsJsonObject("observation").get("treasuryEmeralds").getAsInt());
            String salePrompt = saleMessages.get(0).getAsJsonObject().get("content").getAsString();
            assertTrue(salePrompt.contains("SELLER")); assertTrue(salePrompt.contains("BUYER"));
            assertTrue(salePrompt.contains("public barrel sends counterTerms.carrots to the buyer"));
            assertTrue(salePrompt.contains("buyer pays counterTerms.price existing Emeralds into the treasury"));
            assertTrue(salePrompt.contains("Current treasury cash is not an upper limit on the sale price"));
            assertTrue(salePrompt.contains("zero treasury cash alone does not prevent a sale"));
            assertTrue(salePrompt.contains("Approval creates no revenue yet"));
            assertFalse(salePrompt.contains("treasury pays counterTerms.wage"));
            assertFalse(saleState.toString().contains("walletEmeralds"));
        } finally { server.stop(0); }
    }

    @Test void reviewRejectsCrossDomainActionsExtraTermsAndInvalidReviewShape() {
        var review = new LaborSnapshot(Map.of("treasuryEmeralds", 6), List.of(), List.of(),
                new LaborSnapshot.Review(LaborSnapshot.Kind.WAGE, 6, 0, 0));
        for (String action : List.of("ACCEPT", "DECLINE", "WAIT")) {
            var answer = DeepSeekChiefClient.parseLabor(envelope("{\"action\":\"" + action + "\",\"reason\":\"Terms considered\"}"), review);
            assertEquals(LaborAnswer.Action.valueOf(action), answer.action()); assertEquals(-1, answer.workerIndex());
            assertEquals(0, answer.wage()); assertEquals(0, answer.carrots()); assertEquals(0, answer.price());
        }
        for (String proposal : List.of(
                "{\"action\":\"OFFER\",\"worker\":\"f0\",\"wage\":6,\"reason\":\"Change domain\"}",
                "{\"action\":\"SELL\",\"worker\":\"b0\",\"carrots\":1,\"price\":2,\"reason\":\"Change domain\"}",
                "{\"action\":\"ACCEPT\",\"wage\":5,\"reason\":\"Secretly revise\"}",
                "{\"action\":\"ACCEPT\",\"worker\":\"f0\",\"reason\":\"Invent worker\"}",
                "{\"action\":\"WAIT\",\"price\":1,\"reason\":\"Ambiguous\"}"))
            assertEquals("chief-protocol-action", DeepSeekChiefClient.failureCode(assertThrows(IllegalArgumentException.class,
                    () -> DeepSeekChiefClient.parseLabor(envelope(proposal), review))));
        for (String action : List.of("ACCEPT", "DECLINE"))
            assertThrows(IllegalArgumentException.class, () -> DeepSeekChiefClient.parseLabor(
                    envelope("{\"action\":\"" + action + "\",\"reason\":\"Review only\"}"), snapshot()));
        for (int wage : new int[]{0, 65})
            assertThrows(IllegalArgumentException.class, () -> new LaborSnapshot.Review(LaborSnapshot.Kind.WAGE, wage, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> new LaborSnapshot.Review(LaborSnapshot.Kind.WAGE, 1, 1, 0));
        assertThrows(IllegalArgumentException.class, () -> new LaborSnapshot.Review(LaborSnapshot.Kind.SALE, 1, 1, 1));
        assertThrows(IllegalArgumentException.class, () -> new LaborSnapshot.Review(LaborSnapshot.Kind.SALE, 0, 65, 1));
        assertThrows(IllegalArgumentException.class, () -> new LaborSnapshot.Review(LaborSnapshot.Kind.SALE, 0, 1, 129));
        assertThrows(IllegalArgumentException.class, () -> new LaborSnapshot(Map.of(), snapshot().workers(), List.of(), review.review()));
        assertThrows(IllegalArgumentException.class, () -> new LaborSnapshot(Map.of(), List.of(), snapshot().buyers(), review.review()));
        assertThrows(IllegalArgumentException.class, () -> new LaborAnswer(LaborAnswer.Action.ACCEPT, -1, 1, 0, 0,
                "Unauthorized revised wage", DeepSeekChiefClient.MODEL, 1, 1));
    }
}
