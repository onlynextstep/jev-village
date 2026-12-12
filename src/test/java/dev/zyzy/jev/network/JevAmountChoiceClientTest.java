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

/** Local loopback only: the paid provider is never contacted. */
class JevAmountChoiceClientTest {
    private static final String INSTRUCTIONS="Independently decide whether to contribute actual private seed to your company, then choose its exact feasible amount. No mandatory ratio or invented items.";
    private static final Map<String,String> QUANTITIES=Map.of("SEED_1","Actually seed one carrot.","SEED_4","Actually seed four carrots.");
    private HttpServer server;
    private JevHttpClient client;
    private ExecutorService executor;
    private final AtomicReference<String> response=new AtomicReference<>();
    private final AtomicReference<byte[]> wire=new AtomicReference<>();
    private final AtomicInteger requests=new AtomicInteger();
    @BeforeEach void setup() throws Exception {
        server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        executor=Executors.newVirtualThreadPerTaskExecutor();server.setExecutor(executor);
        server.createContext("/",exchange->{
            requests.incrementAndGet();wire.set(exchange.getRequestBody().readAllBytes());
            byte[] bytes=response.get().getBytes(StandardCharsets.UTF_8);exchange.sendResponseHeaders(200,bytes.length);
            try(var output=exchange.getResponseBody()){output.write(bytes);}
        });server.start();
        client=new JevHttpClient(URI.create("http://127.0.0.1:"+server.getAddress().getPort()),"amount-local-secret",JevHttpClient.MODEL,Duration.ofSeconds(2));
        response.set(answer("PROCEED","SEED_4",QUANTITIES));
    }
    @AfterEach void cleanup(){client.close();server.stop(0);executor.shutdownNow();}

    @Test void oneRequestCarriesTwoIndependentChoicesAndOneUsageWithAnImmutableSnapshot() throws Exception {
        var state=new LinkedHashMap<String,Object>();state.put("privateCarrots",4);state.put("operation","SEED");
        var criteria=new LinkedHashMap<>(QUANTITIES);
        var future=client.evaluateAmountChoice(state,criteria,INSTRUCTIONS);
        state.put("privateCarrots",999);criteria.put("SEED_5","invented later");
        var result=future.get(3,TimeUnit.SECONDS);
        assertEquals("PROCEED",result.approval().choice());assertEquals("SEED_4",result.quantity().choice());
        assertEquals(47,result.inputTokens());assertEquals(9,result.outputTokens());assertEquals(JevHttpClient.MODEL,result.model());
        assertEquals(result.approval().inputTokens(),result.quantity().inputTokens());assertEquals(1,requests.get());
        assertEquals(QUANTITIES.keySet(),result.quantity().probabilities().keySet());
        assertThrows(UnsupportedOperationException.class,()->result.quantity().probabilities().clear());
        var root=JsonParser.parseString(new String(wire.get(),StandardCharsets.UTF_8)).getAsJsonObject();
        assertEquals(4,root.getAsJsonObject("state").get("privateCarrots").getAsInt());
        var questions=root.getAsJsonObject("questions");assertEquals(Set.of("approval","quantity"),questions.keySet());
        assertEquals(Set.of("PROCEED","WAIT"),questions.getAsJsonObject("approval").getAsJsonObject("criteria").keySet());
        assertEquals(QUANTITIES.keySet(),questions.getAsJsonObject("quantity").getAsJsonObject("criteria").keySet());
        assertFalse(new String(wire.get(),StandardCharsets.UTF_8).contains("amount-local-secret"));
    }
    @Test void waitPreservesTheRealConditionalQuantityWithoutManufacturingAZeroAnswer() throws Exception {
        response.set(answer("WAIT","SEED_4",QUANTITIES));
        var result=client.evaluateAmountChoice(Map.of("operation","SEED"),QUANTITIES,INSTRUCTIONS).get(3,TimeUnit.SECONDS);
        assertEquals("WAIT",result.approval().choice());assertEquals("SEED_4",result.quantity().choice());
        assertEquals(1.0,result.quantity().probabilities().get("SEED_4"));assertEquals(47,result.inputTokens());
        assertThrows(IllegalArgumentException.class,()->new JevAmountDecision(result.approval(),
                new JevChoiceAnswer("SEED_4",1,Map.of("SEED_4",1.0),result.model(),48,9)));
    }
    @Test void bothAnswersMustActuallyExistAndRespectTheirOwnCandidateSetsEvenOnWait() throws Exception {
        var valid=JsonParser.parseString(answer("WAIT","SEED_4",QUANTITIES)).getAsJsonObject();
        var missing=valid.deepCopy();missing.getAsJsonObject("answers").remove("quantity");
        var approval=valid.deepCopy();approval.getAsJsonObject("answers").getAsJsonObject("approval").addProperty("choice","SEED_4");
        var quantity=valid.deepCopy();quantity.getAsJsonObject("answers").getAsJsonObject("quantity").addProperty("choice","SEED_2");
        var keys=valid.deepCopy();keys.getAsJsonObject("answers").getAsJsonObject("quantity").getAsJsonObject("probabilities").addProperty("WAIT",0);
        var extra=valid.deepCopy();extra.getAsJsonObject("answers").add("action",new JsonObject());
        for(var body:List.of(missing,approval,quantity,keys,extra)){
            response.set(body.toString());var error=rejected(client.evaluateAmountChoice(Map.of(),QUANTITIES,INSTRUCTIONS));
            assertEquals("PROTOCOL",error.category());assertTrue(error.usageKnown());assertEquals(47,error.inputTokens());assertEquals(9,error.outputTokens());
        }
    }
    @Test void validatesEachProbabilityConfidenceAndModelWithoutLosingValidRequestUsage() throws Exception {
        for(String question:List.of("approval","quantity")){
            var root=JsonParser.parseString(answer("PROCEED","SEED_4",QUANTITIES)).getAsJsonObject();
            root.getAsJsonObject("answers").getAsJsonObject(question).addProperty("confidence",1.1);
            response.set(root.toString());assertEquals("confidence",rejected(client.evaluateAmountChoice(Map.of(),QUANTITIES,INSTRUCTIONS)).diagnostic());
            root=JsonParser.parseString(answer("PROCEED","SEED_4",QUANTITIES)).getAsJsonObject();
            root.getAsJsonObject("answers").getAsJsonObject(question).getAsJsonObject("probabilities").addProperty(question.equals("approval")?"PROCEED":"SEED_4",0.5);
            response.set(root.toString());var error=rejected(client.evaluateAmountChoice(Map.of(),QUANTITIES,INSTRUCTIONS));
            assertEquals("probability-total",error.diagnostic());assertEquals(0.5,error.probabilityTotal());assertTrue(error.usageKnown());
        }
        var root=JsonParser.parseString(answer("PROCEED","SEED_4",QUANTITIES)).getAsJsonObject();root.addProperty("model","another-model");
        response.set(root.toString());assertEquals("model-mismatch",rejected(client.evaluateAmountChoice(Map.of(),QUANTITIES,INSTRUCTIONS)).diagnostic());
        root=JsonParser.parseString(answer("PROCEED","SEED_4",QUANTITIES)).getAsJsonObject();root.getAsJsonObject("usage").addProperty("input_tokens",1.5);
        response.set(root.toString());var usage=rejected(client.evaluateAmountChoice(Map.of(),QUANTITIES,INSTRUCTIONS));assertEquals("usage",usage.diagnostic());assertFalse(usage.usageKnown());
    }
    @Test void invalidOrOutOfRangeQuantitiesAndOversizeStateNeverSendARequest() throws Exception {
        for(var criteria:List.of(Map.<String,String>of(),Map.of("WAIT","defer"),Map.of("SEED_0","zero"),Map.of("SEED_65","too many"),
                Map.of("SEED_01","noncanonical"),Map.of("SEED_-1","negative"),Map.of("SEED_1"," ")))
            assertEquals("CONFIG",rejected(client.evaluateAmountChoice(Map.of(),criteria,INSTRUCTIONS)).category());
        assertEquals("CONFIG",rejected(client.evaluateAmountChoice(Map.of("amount",Double.NaN),QUANTITIES,INSTRUCTIONS)).category());
        assertEquals("OVERSIZE",rejected(client.evaluateAmountChoice(Map.of("state","x".repeat(JevHttpClient.MAX_REQUEST_BYTES + 1)),QUANTITIES,INSTRUCTIONS)).category());
        assertEquals(0,requests.get());
    }
    @Test void maximum64ActualQuantitiesWithBusinessFactsFitTheUnchangedEnvelope() throws Exception {
        var amounts=new LinkedHashMap<String,String>();for(int i=1;i<=64;i++)amounts.put("TAKE_FOOD_"+i,"Actually take_food "+i+" carrots.");
        var state=new LinkedHashMap<String,Object>();state.put("schema","emerald-enterprise-business-v1");state.put("role","private-operator");
        state.put("operation","TAKE_FOOD");state.put("privateEmeralds",1728);state.put("privateCarrots",64);state.put("enterpriseEmeralds",1728);state.put("enterpriseCarrots",1728);
        state.put("availableCompanyCarrots",1727);state.put("mealPending",true);state.put("employmentEnabled",true);state.put("quoteRequestsEnabled",true);
        state.put("stats",Map.of("capitalIn",Long.MAX_VALUE,"sales",Long.MAX_VALUE,"wages",Long.MAX_VALUE,"purchases",Long.MAX_VALUE,"stockWithdrawn",Long.MAX_VALUE));
        state.put("recentTrades",Collections.nCopies(8,Map.of("tick",200000,"carrots",64,"emeralds",128)));
        state.put("publicResponses",Collections.nCopies(8,Map.of("tick",200000,"carrots",64,"emeralds",128,"response","SELLER_DECLINE")));
        response.set(answer("PROCEED","TAKE_FOOD_64",amounts));
        assertEquals("TAKE_FOOD_64",client.evaluateAmountChoice(state,amounts,INSTRUCTIONS).get(3,TimeUnit.SECONDS).quantity().choice());
        assertTrue(wire.get().length<=8192);System.out.println("amount-two-choice-64-envelope-bytes="+wire.get().length);
    }
    @Test void closedClientRejectsFurtherDualChoiceRequests() throws Exception {
        client.close();assertEquals("CANCELLED",rejected(client.evaluateAmountChoice(Map.of(),QUANTITIES,INSTRUCTIONS)).category());assertEquals(0,requests.get());
    }
    private static String answer(String approval,String quantity,Map<String,String> candidates){
        var root=new JsonObject();root.addProperty("model",JevHttpClient.MODEL);var answers=new JsonObject();
        answers.add("approval",choice(approval,Set.of("PROCEED","WAIT")));answers.add("quantity",choice(quantity,candidates.keySet()));root.add("answers",answers);
        var usage=new JsonObject();usage.addProperty("input_tokens",47);usage.addProperty("output_tokens",9);root.add("usage",usage);return root.toString();
    }
    private static JsonObject choice(String choice,Set<String> candidates){
        var answer=new JsonObject();answer.addProperty("type","choice");answer.addProperty("choice",choice);answer.addProperty("confidence",0.8);
        var probabilities=new JsonObject();for(String candidate:candidates)probabilities.addProperty(candidate,candidate.equals(choice)?1:0);
        answer.add("probabilities",probabilities);return answer;
    }
    private static JevFailure rejected(CompletableFuture<?> future) throws Exception {
        var error=assertThrows(ExecutionException.class,()->future.get(3,TimeUnit.SECONDS));var failure=assertInstanceOf(JevFailure.class,error.getCause());
        assertFalse(failure.toString().contains("amount-local-secret"));return failure;
    }
}
