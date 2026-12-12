package dev.zyzy.jev.network;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/** Local HTTP protocol checks; this fixture never contacts the paid provider. */
class JevChoiceClientTest {
    private static final Map<String, String> CRITERIA = Map.of(
            "WAIT", "Keep all existing emeralds where they are.",
            "DEPOSIT_5", "Move five carried emeralds to your private savings store.",
            "WITHDRAW_3", "Move three saved emeralds to your carried inventory.");
    private static final String INSTRUCTIONS = "Choose one offered saving action or WAIT. Java owns execution.";
    private static final Map<String, Object> STATE = Map.of("schema", "emerald-saving-v1",
            "carried_emeralds", 12, "saved_emeralds", 2,
            "allowed_actions", List.of("WAIT", "DEPOSIT_5", "WITHDRAW_3"));
    private HttpServer server;
    private JevHttpClient client;
    private ExecutorService executor;
    private final AtomicReference<HttpHandler> handler = new AtomicReference<>();

    @BeforeEach void setup() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        executor = Executors.newVirtualThreadPerTaskExecutor(); server.setExecutor(executor);
        server.createContext("/", exchange -> handler.get().handle(exchange)); server.start();
        client = new JevHttpClient(URI.create("http://127.0.0.1:" + server.getAddress().getPort()),
                "choice-local-test-secret", JevHttpClient.MODEL, Duration.ofSeconds(2));
        reply(answer("DEPOSIT_5", "{\"WAIT\":0.1,\"DEPOSIT_5\":0.8,\"WITHDRAW_3\":0.1}", "25"));
    }

    @AfterEach void cleanup() { client.close(); server.stop(0); executor.shutdownNow(); }

    @Test void treasurySellerIndependentlyChoosesIntentAll64LotsAll128TotalsOrWaitOverFullHttp() throws Exception {
        var sent=new AtomicReference<String>();
        for(String stage:List.of("INTENT","LOT","PRICE")){
            var criteria=switch(stage){case "INTENT"->dev.zyzy.jev.city.economy.EmeraldTreasuryPurchaseChoices.intent();case "LOT"->dev.zyzy.jev.city.economy.EmeraldTreasuryPurchaseChoices.lots(64);default->dev.zyzy.jev.city.economy.EmeraldTreasuryPurchaseChoices.prices();};
            String selected=switch(stage){case "INTENT"->"OFFER_TO_TREASURY";case "LOT"->"LOT_64";default->"PRICE_128";};
            var probabilities=new JsonObject();for(String key:criteria.keySet())probabilities.addProperty(key,key.equals(selected)?1:0);
            reply(answer(selected,probabilities.toString(),"25"));HttpHandler response=handler.get();
            handler.set(exchange->{sent.set(new String(exchange.getRequestBody().readAllBytes(),StandardCharsets.UTF_8));response.handle(exchange);});
            assertEquals(selected,client.evaluateChoice(Map.of("role","PERSONAL_SELLER_TO_TREASURY","phase",stage,"ordinaryDisposableCarrots",64),criteria,
                    dev.zyzy.jev.city.economy.EmeraldTreasuryPurchaseChoices.instructions(stage)).get(3,TimeUnit.SECONDS).choice());
            var wire=JsonParser.parseString(sent.get()).getAsJsonObject();
            assertEquals(stage.equals("PRICE")?129:stage.equals("LOT")?65:2,wire.getAsJsonObject("questions").getAsJsonObject("action").getAsJsonObject("criteria").size());
            assertTrue(wire.getAsJsonObject("questions").getAsJsonObject("action").getAsJsonObject("criteria").has("WAIT"));assertTrue(wire.getAsJsonObject("questions").getAsJsonObject("action").getAsJsonObject("criteria").has(selected));
            assertTrue(sent.get().getBytes(StandardCharsets.UTF_8).length<=8192);
            probabilities=new JsonObject();for(String key:criteria.keySet())probabilities.addProperty(key,key.equals("WAIT")?1:0);
            reply(answer("WAIT",probabilities.toString(),"25"));
            assertEquals("WAIT",client.evaluateChoice(Map.of("role","PERSONAL_SELLER_TO_TREASURY","phase",stage),criteria,
                    dev.zyzy.jev.city.economy.EmeraldTreasuryPurchaseChoices.instructions(stage)).get(3,TimeUnit.SECONDS).choice());
        }
    }

    @Test void publicYieldWorkerReceivesTheProductionSeedTermsOverActualHttp() throws Exception {
        var source=dev.zyzy.jev.village.LaborSnapshot.SeedSource.HARVEST_YIELD;
        var choices=Map.of("ACCEPT","Accept the exact work", "DECLINE","Refuse", "WAIT","Wait");
        var wire=new AtomicReference<String>();reply(answer("ACCEPT","{\"ACCEPT\":0.8,\"DECLINE\":0.1,\"WAIT\":0.1}","25"));
        HttpHandler response=handler.get();handler.set(exchange->{wire.set(new String(exchange.getRequestBody().readAllBytes(),StandardCharsets.UTF_8));response.handle(exchange);});
        var terms=dev.zyzy.jev.city.economy.EmeraldLaborChoices.laborTerms(2,5.5,source);
        var labor=new dev.zyzy.jev.city.economy.EmeraldLaborState();var city=java.util.UUID.randomUUID();var worker=java.util.UUID.randomUUID();
        var position=new net.minecraft.util.math.BlockPos(0,64,0);
        labor.put(new dev.zyzy.jev.city.economy.EmeraldLaborState.Contract(java.util.UUID.randomUUID(),city,java.util.UUID.randomUUID(),worker,java.util.UUID.randomUUID(),java.util.UUID.randomUUID(),
                position,position,2,1,dev.zyzy.jev.city.economy.EmeraldLaborState.Stage.OWED,1,0,"harvested-zero-net",source));
        assertEquals("ACCEPT",client.evaluateChoice(Map.of("laborTerms",terms,"walletEmeralds",0,"income",0,
                        "earnedUnpaidPublicWages",labor.ownEarnedWages(city,worker),"recentOwnLabor",labor.recentOwnLabor(city,worker)),choices,
                dev.zyzy.jev.city.economy.EmeraldLaborChoices.laborInstruction(source)).get(3,TimeUnit.SECONDS).choice());
        var actual=JsonParser.parseString(wire.get()).getAsJsonObject().getAsJsonObject("state").getAsJsonObject("laborTerms");
        assertEquals(0,actual.get("seedInputCarrots").getAsInt());assertEquals("HARVEST_YIELD",actual.get("seedSource").getAsString());
        assertTrue(actual.get("workTerms").getAsString().contains("G=1/net0"));assertTrue(actual.get("workTerms").getAsString().contains("private old food"));
        var state=JsonParser.parseString(wire.get()).getAsJsonObject().getAsJsonObject("state");
        assertEquals(0,state.get("walletEmeralds").getAsInt());assertEquals(0,state.get("income").getAsInt());
        assertFalse(state.getAsJsonObject("earnedUnpaidPublicWages").get("spendable").getAsBoolean());
        assertEquals("OWED",state.getAsJsonArray("recentOwnLabor").get(0).getAsJsonObject().get("stage").getAsString());
    }
    @Test void publicGrantTravelAndReceivingAreSeparateRealHttpChoicesWithWait() throws Exception {
        AtomicReference<String> wire=new AtomicReference<>();
        var city=java.util.UUID.randomUUID();var plan=new dev.zyzy.jev.city.ResidentFoodPlanState();
        assertTrue(plan.bind(city));plan.selected(dev.zyzy.jev.ai.Action.FEED_SELF,"private need",100);
        plan.result(110,"SEEK_WORK","expressed-only",true);plan.result(120,"EAT","consumed-meals:1",true);
        for(boolean remote:List.of(true,false)){
            String selected=remote?"APPROACH":"ACCEPT";
            var choices=dev.zyzy.jev.city.economy.EmeraldLaborChoices.grantOptions(remote,true);
            assertEquals(java.util.Set.of("WAIT","DECLINE",selected),choices.keySet());
            reply(answer(selected,"{\"WAIT\":0.1,\"DECLINE\":0.1,\""+selected+"\":0.8}","25"));
            HttpHandler response=handler.get();handler.set(exchange->{wire.set(new String(exchange.getRequestBody().readAllBytes(),StandardCharsets.UTF_8));response.handle(exchange);});
            var observation=dev.zyzy.jev.city.economy.EmeraldPublicFoodGrant.observation(
                    new dev.zyzy.jev.city.economy.EmeraldPublicFoodGrant.Observation(city,remote,4,12,2L,
                            0,1,0,true,2,Map.of("pending_eligible_ticks",200L,"difficulty","NORMAL"),18F,remote?12.5:2.0,plan));
            var answer=client.evaluateChoice(observation,choices,"Independent voluntary grant choice; not payment or automatic eating.").get(3,TimeUnit.SECONDS);
            assertEquals(selected,answer.choice());
            var actual=JsonParser.parseString(wire.get()).getAsJsonObject();
            assertEquals(choices.keySet(),actual.getAsJsonObject("questions").getAsJsonObject("action").getAsJsonObject("criteria").keySet());
            var actualState=actual.getAsJsonObject("state");var actualPlan=actualState.getAsJsonObject("personalFoodPlan");
            assertEquals(remote?"TRAVEL_CHOICE":"REPLY",actualState.get("phase").getAsString());
            assertEquals("FEED_SELF",actualPlan.get("goal").getAsString());assertEquals(1L,actualPlan.get("revision").getAsLong());
            assertEquals(2,actualPlan.getAsJsonArray("recentResults").size());
            assertEquals("EAT",actualPlan.getAsJsonArray("recentResults").get(1).getAsJsonObject().get("action").getAsString());
            assertEquals("consumed-meals:1",actualPlan.getAsJsonArray("recentResults").get(1).getAsJsonObject().get("result").getAsString());
            assertEquals(0,actualState.get("consumableFoodPortions").getAsInt());assertEquals(1,actualState.get("plantingReserve").getAsInt());
            assertEquals(0,actualState.get("publicCargo").getAsInt());assertTrue(actualState.get("mealPending").getAsBoolean());
            assertEquals(2L,actualState.get("mealsConsumed").getAsLong());assertEquals(18F,actualState.get("healthHp").getAsFloat());
            assertEquals(200L,actualState.getAsJsonObject("ownHunger").get("pending_eligible_ticks").getAsLong());
            assertFalse(wire.get().contains(city.toString()));assertFalse(wire.get().contains("private need"));
            System.out.println("grant-recipient-wire phase="+(remote?"TRAVEL_CHOICE":"REPLY")+" bytes="+wire.get().getBytes(StandardCharsets.UTF_8).length);
            assertFalse(wire.get().contains("BUY"));assertTrue(wire.get().getBytes(StandardCharsets.UTF_8).length<=JevHttpClient.MAX_REQUEST_BYTES);
        }
        var otherCity=dev.zyzy.jev.city.economy.EmeraldPublicFoodGrant.observation(
                new dev.zyzy.jev.city.economy.EmeraldPublicFoodGrant.Observation(java.util.UUID.randomUUID(),false,4,12,2L,
                        null,1,0,true,2,null,18F,2.0,plan));
        assertFalse(otherCity.containsKey("personalFoodPlan"),"A private preference from another city is not sent");
        assertEquals(java.util.Set.of("WAIT","DECLINE"),dev.zyzy.jev.city.economy.EmeraldLaborChoices.grantOptions(true,false).keySet());
    }
    @Test void dynamicIntegerChoiceUsesSharedTransportAndSnapshot() throws Exception {
        AtomicReference<String> wire = new AtomicReference<>();
        HttpHandler response = handler.get();
        handler.set(exchange -> {
            assertEquals("Bearer choice-local-test-secret", exchange.getRequestHeaders().getFirst("Authorization"));
            wire.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            response.handle(exchange);
        });
        Map<String, Object> state = new LinkedHashMap<>(STATE);
        CompletableFuture<JevChoiceAnswer> pending = client.evaluateChoice(state, CRITERIA, INSTRUCTIONS);
        state.put("carried_emeralds", 999); // The async transport must already own its JSON snapshot.
        JevChoiceAnswer selected = pending.get(3, TimeUnit.SECONDS);
        assertEquals("DEPOSIT_5", selected.choice()); assertEquals(25, selected.inputTokens());
        assertEquals(9, selected.outputTokens()); assertEquals(0.8, selected.confidence());
        assertEquals(CRITERIA.keySet(), selected.probabilities().keySet());
        assertThrows(UnsupportedOperationException.class, () -> selected.probabilities().clear());
        JsonObject root = JsonParser.parseString(wire.get()).getAsJsonObject();
        assertEquals(12, root.getAsJsonObject("state").get("carried_emeralds").getAsInt());
        assertEquals(CRITERIA.keySet(), root.getAsJsonObject("questions").getAsJsonObject("action")
                .getAsJsonObject("criteria").keySet());
        assertFalse(wire.get().contains("choice-local-test-secret"));
        assertFalse(wire.get().contains("residentId")); assertFalse(wire.get().contains("barrelPos"));
    }

    @Test void rejectsInventedChoiceProbabilityKeysUsageAndInvalidInputs() throws Exception {
        for (String body : List.of(
                answer("DEPOSIT_6", "{\"WAIT\":0.1,\"DEPOSIT_5\":0.8,\"WITHDRAW_3\":0.1}", "25"),
                answer("DEPOSIT_5", "{\"WAIT\":0.1,\"DEPOSIT_5\":0.8,\"WITHDRAW_4\":0.1}", "25"),
                answer("DEPOSIT_5", "{\"WAIT\":0.1,\"DEPOSIT_5\":0.8,\"WITHDRAW_3\":0.1}", "-1"),
                answer("DEPOSIT_5", "{\"WAIT\":0.1,\"DEPOSIT_5\":0.8,\"WITHDRAW_3\":0.1}", "1.5"))) {
            reply(body);
            assertEquals("PROTOCOL", rejected(client.evaluateChoice(STATE, CRITERIA, INSTRUCTIONS)).category());
        }
        Map<String, String> tooMany = new LinkedHashMap<>();
        for (int index = 0; index < 256; index++) tooMany.put("OPTION_" + index, "Wait.");
        assertEquals("CONFIG", rejected(client.evaluateChoice(STATE, tooMany, INSTRUCTIONS)).category());
        assertEquals("CONFIG", rejected(client.evaluateChoice(Map.of("balance", Double.NaN), CRITERIA, INSTRUCTIONS)).category());
        assertEquals("OVERSIZE", rejected(client.evaluateChoice(Map.of("schema", "x".repeat(JevHttpClient.MAX_REQUEST_BYTES + 1)), CRITERIA, INSTRUCTIONS)).category());
    }

    @Test void closeCancelsGenericChoiceAndRejectsFurtherCalls() throws Exception {
        CountDownLatch received = new CountDownLatch(1), release = new CountDownLatch(1);
        handler.set(exchange -> {
            exchange.getRequestBody().readAllBytes(); received.countDown();
            try { release.await(3, TimeUnit.SECONDS); }
            catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
            finally { exchange.close(); }
        });
        CompletableFuture<JevChoiceAnswer> pending = client.evaluateChoice(STATE, CRITERIA, INSTRUCTIONS);
        try {
            assertTrue(received.await(1, TimeUnit.SECONDS)); client.close();
            assertEquals("CANCELLED", rejected(pending).category());
            assertEquals("CANCELLED", rejected(client.evaluateChoice(STATE, CRITERIA, INSTRUCTIONS)).category());
        } finally { release.countDown(); }
    }

    @Test void protocolDiagnosticsKeepOnlyFixedCodesSafeTotalsAndValidatedUsage() throws Exception {
        reply(answer("DEPOSIT_5", "{\"WAIT\":0.1,\"DEPOSIT_5\":0.5,\"WITHDRAW_3\":0.1}", "25"));
        JevFailure total = rejected(client.evaluateChoice(STATE, CRITERIA, INSTRUCTIONS));
        assertEquals("PROTOCOL", total.category()); assertEquals("probability-total", total.diagnostic());
        assertEquals(0.7, total.probabilityTotal(), 0.000001); assertEquals(3, total.probabilityCount());
        assertTrue(total.usageKnown()); assertEquals(25, total.inputTokens()); assertEquals(9, total.outputTokens());
        String privateResponseText = "raw-secret-response-choice-local-test-secret";
        reply(answer(privateResponseText, "{\"WAIT\":0.1,\"DEPOSIT_5\":0.8,\"WITHDRAW_3\":0.1}", "25"));
        JevFailure unknown = rejected(client.evaluateChoice(STATE, CRITERIA, INSTRUCTIONS));
        assertEquals("unoffered-choice", unknown.diagnostic()); assertTrue(unknown.usageKnown());
        assertNull(unknown.probabilityTotal()); assertNull(unknown.probabilityCount()); assertNull(unknown.getCause());
        assertFalse(unknown.toString().contains(privateResponseText));
        reply(answer("DEPOSIT_5", "{\"WAIT\":0.1,\"DEPOSIT_5\":0.8,\"WITHDRAW_3\":0.1}", "1.5"));
        JevFailure usage = rejected(client.evaluateChoice(STATE, CRITERIA, INSTRUCTIONS));
        assertEquals("usage", usage.diagnostic()); assertFalse(usage.usageKnown());
        reply("{invalid-json:" + privateResponseText + "}");
        JevFailure syntax = rejected(client.evaluateChoice(STATE, CRITERIA, INSTRUCTIONS));
        assertEquals("invalid-json", syntax.diagnostic()); assertFalse(syntax.usageKnown()); assertNull(syntax.getCause());
        assertFalse(syntax.toString().contains(privateResponseText));
    }

    @Test void smallSerializedProbabilityDriftPreservesProviderChoiceAndRawValues() throws Exception {
        for (double total : List.of(0.98, 0.99, 1.02)) {
            double middle = total - 0.2;
            reply(answer("DEPOSIT_5", "{\"WAIT\":0.1,\"DEPOSIT_5\":" + middle + ",\"WITHDRAW_3\":0.1}", "25"));
            var accepted = client.evaluateChoice(STATE, CRITERIA, INSTRUCTIONS).get(3, TimeUnit.SECONDS);
            assertEquals("DEPOSIT_5", accepted.choice());
            assertEquals(total, accepted.probabilities().values().stream().mapToDouble(Double::doubleValue).sum(), 1e-9);
        }
        for (double total : List.of(0.979, 1.021)) {
            reply(answer("DEPOSIT_5", "{\"WAIT\":0.1,\"DEPOSIT_5\":" + (total - 0.2) + ",\"WITHDRAW_3\":0.1}", "25"));
            assertEquals("probability-total", rejected(client.evaluateChoice(STATE, CRITERIA, INSTRUCTIONS)).diagnostic());
        }
    }

    private void reply(String body) {
        handler.set(exchange -> {
            exchange.getRequestBody().readAllBytes();
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, bytes.length);
            try (var output = exchange.getResponseBody()) { output.write(bytes); }
        });
    }

    private static String answer(String choice, String probabilities, String inputTokens) {
        return "{\"model\":\"jev-1.13.0\",\"answers\":{\"action\":{\"type\":\"choice\",\"choice\":\""
                + choice + "\",\"confidence\":0.8,\"probabilities\":" + probabilities
                + "}},\"usage\":{\"input_tokens\":" + inputTokens + ",\"output_tokens\":9}}";
    }

    private static JevFailure rejected(CompletableFuture<?> result) throws Exception {
        ExecutionException error = assertThrows(ExecutionException.class, () -> result.get(3, TimeUnit.SECONDS));
        JevFailure failure = assertInstanceOf(JevFailure.class, error.getCause());
        assertFalse(failure.toString().contains("choice-local-test-secret")); return failure;
    }
}
