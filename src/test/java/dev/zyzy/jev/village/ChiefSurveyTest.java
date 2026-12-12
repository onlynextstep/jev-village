package dev.zyzy.jev.village;

import com.google.gson.JsonParser;
import dev.zyzy.jev.city.CityFoodDemand;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ChiefSurveyTest {
    @Test void registeredFarmSourceAndWindowDoNotConvertUnknownFoodToKnown() {
        var site=new ChiefSnapshot.SurveySite("i0","public_farm",17,"unvisited",0,"public-asset-register-current-read","wheat",600L);
        var snapshot=new ChiefSnapshot(600,List.of(),List.of(),List.of(),List.of(),List.of(),new CityFoodDemand(1,6,0,0,0,false),1,List.of(site),List.of(),List.of(),List.of(),
                new ChiefSnapshot.SurveyWindow(600,19,12,1,7,1,0,1));
        var request=JsonParser.parseString(DeepSeekChiefClient.requestJson(snapshot)).getAsJsonObject();
        var state=JsonParser.parseString(request.getAsJsonArray("messages").get(1).getAsJsonObject().get("content").getAsString()).getAsJsonObject();
        assertEquals("public-asset-register-current-read",state.getAsJsonArray("survey_candidates").get(0).getAsJsonObject().get("source").getAsString());
        assertEquals(5,state.getAsJsonObject("survey_window").get("oldOutsideWindow").getAsInt());
        assertFalse(snapshot.foodDemand().complete());assertEquals(6,snapshot.foodDemand().unknownResidents());assertEquals(1,snapshot.unknownStores());
        assertEquals(ChiefAnswer.Action.WAIT,snapshot.ruleAction());assertTrue(snapshot.farmWorkers().isEmpty());
        assertThrows(IllegalArgumentException.class,()->new ChiefSnapshot.SurveySite("i0","public_farm",17,"unvisited"),"Register knowledge requires an explicit source/capture, never inferred for old records");
    }
    @Test void nearbySurveyDirectionsReachTheModelAsAnonymousOptionalDestinations() {
        var purposes = List.of("near_north", "near_east", "near_south", "near_west");
        var sites = List.of(new ChiefSnapshot.SurveySite("i0", purposes.get(0), 8, "unvisited"),
                new ChiefSnapshot.SurveySite("i1", purposes.get(1), 8, "unvisited"),
                new ChiefSnapshot.SurveySite("i2", purposes.get(2), 8, "unvisited"),
                new ChiefSnapshot.SurveySite("i3", purposes.get(3), 8, "unvisited"));
        var snapshot = new ChiefSnapshot(1200, List.of(), List.of(), List.of(), List.of(), List.of(),
                new CityFoodDemand(1, 6, 0, 0, 0, false), 1, sites);
        var request = JsonParser.parseString(DeepSeekChiefClient.requestJson(snapshot)).getAsJsonObject();
        var state = JsonParser.parseString(request.getAsJsonArray("messages").get(1).getAsJsonObject()
                .get("content").getAsString()).getAsJsonObject();
        var supplied = state.getAsJsonArray("survey_candidates");
        assertEquals(4, supplied.size());
        for (int i = 0; i < 4; i++) {
            var site = supplied.get(i).getAsJsonObject();
            assertEquals(purposes.get(i), site.get("purpose").getAsString());
            assertEquals(5, site.size());
        }
        assertEquals(3, DeepSeekChiefClient.parse(envelope(
                "{\"action\":\"SURVEY\",\"worker\":\"i3\",\"reason\":\"Investigate nearby area\"}"),
                0, 0, 0, 0, 0, 4).workerIndex());
        assertEquals(ChiefAnswer.Action.WAIT, snapshot.ruleAction());
    }

    private static String envelope(String action) {
        var root = new com.google.gson.JsonObject();
        root.addProperty("model", "deepseek-flash");
        root.add("usage", JsonParser.parseString("{\"prompt_tokens\":12,\"completion_tokens\":8}"));
        var message = new com.google.gson.JsonObject(); message.addProperty("content", action);
        var choice = new com.google.gson.JsonObject(); choice.addProperty("finish_reason", "stop"); choice.add("message", message);
        var choices = new com.google.gson.JsonArray(); choices.add(choice); root.add("choices", choices);
        return root.toString();
    }
    @Test void surveyProtocolAcceptsOnlyTheExactListedAliasAndLegacyCannotSurvey() {
        String reply = envelope("{\"action\":\"SURVEY\",\"worker\":\"i0\",\"reason\":\"Inspect public square\"}");
        var answer = DeepSeekChiefClient.parse(reply, 0, 0, 0, 0, 0, 1);
        assertEquals(ChiefAnswer.Action.SURVEY, answer.action());
        assertEquals(0, answer.workerIndex()); assertEquals(12, answer.promptTokens());
        assertThrows(IllegalArgumentException.class, () -> DeepSeekChiefClient.parse(reply, 0, 0, 0, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> DeepSeekChiefClient.parse(reply.replace("i0", "i1"), 0, 0, 0, 0, 0, 1));
        assertThrows(IllegalArgumentException.class, () -> DeepSeekChiefClient.parse(reply.replace("i0", "w0"), 0, 0, 0, 0, 0, 1));
        assertEquals(ChiefAnswer.Action.WAIT, DeepSeekChiefClient.parse(envelope("{\"action\":\"WAIT\",\"reason\":\"No safe route\"}"), 0, 0, 0, 0, 0, 0).action());
    }
    @Test void surveySnapshotCarriesOnlyPublicPurposeAndActualPreviousOutcome() {
        var snapshot = new ChiefSnapshot(1200, List.of(), List.of(), List.of(), List.of(), List.of(),
                new CityFoodDemand(1, 6, 0, 0, 0, false), 1,
                List.of(new ChiefSnapshot.SurveySite("i0", "public_store", 12, "replaced", 1)));
        var request = JsonParser.parseString(DeepSeekChiefClient.requestJson(snapshot)).getAsJsonObject();
        var state = JsonParser.parseString(request.getAsJsonArray("messages").get(1).getAsJsonObject().get("content").getAsString()).getAsJsonObject();
        assertEquals(1, state.getAsJsonObject("food_demand").get("unknown_public_stores").getAsInt());
        var candidate = state.getAsJsonArray("survey_candidates").get(0).getAsJsonObject();
        assertEquals("public_store", candidate.get("purpose").getAsString());
        assertEquals("replaced", candidate.get("previous_result").getAsString());
        assertEquals(1, candidate.get("previous_movement_count").getAsInt());
        assertEquals(5, candidate.size()); assertFalse(state.toString().contains("UUID"));
        assertEquals(0, state.getAsJsonArray("farm_candidates").size());
        assertEquals(0, state.getAsJsonArray("store_candidates").size());
    }
    @Test void incompleteSnapshotsKeepLocalFoodOptionalAndCompleteLegacyCannotOfferSurvey() {
        var partial = new ChiefSnapshot(1, List.of(),
                List.of(new ChiefSnapshot.StoreWorker("s0", "carrot", 1, 1)), List.of(), List.of(), List.of(),
                new CityFoodDemand(1, 6, 0, 0, 0, false), 1, List.of());
        assertEquals(1, partial.storageWorkers().size());
        assertEquals(ChiefAnswer.Action.WAIT, partial.ruleAction());
        assertThrows(IllegalArgumentException.class, () -> new ChiefSnapshot(1, List.of(), List.of(), List.of(), List.of(), List.of(),
                new CityFoodDemand(7, 0, 0, 0, 0, true), 0, List.of(new ChiefSnapshot.SurveySite("i0", "north", 5, "unvisited"))));
    }
    @Test void realHttpClientDeliversSurveyWithoutConfusingItWithAWorkerOrder() throws Exception {
        var server = com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        var received = new java.util.concurrent.atomic.AtomicReference<String>();
        server.createContext("/chat/completions", exchange -> {
            received.set(new String(exchange.getRequestBody().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
            byte[] body = envelope("{\"action\":\"SURVEY\",\"worker\":\"i0\",\"reason\":\"Inspect public square\"}")
                    .getBytes(java.nio.charset.StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            try(var output = exchange.getResponseBody()) { output.write(body); }
        });
        server.start();
        try {
            var snapshot = new ChiefSnapshot(1, List.of(), List.of(), List.of(), List.of(), List.of(),
                    new CityFoodDemand(1, 6, 0, 0, 0, false), 1,
                    List.of(new ChiefSnapshot.SurveySite("i0", "public_square", 12, "unvisited")));
            var client = new DeepSeekChiefClient(java.net.URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/chat/completions"), "local-fixture-only");
            var answer = client.decide(snapshot).get(5, java.util.concurrent.TimeUnit.SECONDS);
            assertEquals(ChiefAnswer.Action.SURVEY, answer.action()); assertEquals(8, answer.completionTokens());
            assertTrue(received.get().contains("survey_candidates"));
        } finally { server.stop(0); }
    }
    @Test void surveyIsAnExplicitChiefActionWithASelectedCandidate() {
        var action = ChiefAnswer.Action.valueOf("SURVEY");
        assertEquals("SURVEY", new ChiefAnswer(action, 0, "Inspect public square", "deepseek-flash", 3, 4).action().name());
        assertThrows(IllegalArgumentException.class, () -> new ChiefAnswer(action, -1, "Inspect", "deepseek-flash", 3, 4));
    }
    @Test void partialKnowledgeCanReachTheModelWithoutInventingVillageTotals() {
        var snapshot = new ChiefSnapshot(1200, List.of(), List.of(), List.of(), List.of(), List.of(),
                new CityFoodDemand(1, 6, 2, 3, 1, false));
        var request = JsonParser.parseString(DeepSeekChiefClient.requestJson(snapshot)).getAsJsonObject();
        var messages = request.getAsJsonArray("messages");
        var state = JsonParser.parseString(messages.get(1).getAsJsonObject().get("content").getAsString()).getAsJsonObject();
        var food = state.getAsJsonObject("food_demand");
        assertFalse(food.get("complete").getAsBoolean());
        assertEquals(1, food.get("observed_adult_residents").getAsInt());
        assertEquals(6, food.get("unknown_residents").getAsInt());
        assertEquals(2, food.get("observed_public_carrots").getAsInt());
        assertTrue(food.get("effective_reserve").isJsonNull());
        assertTrue(food.get("warning").isJsonNull());
        assertTrue(food.get("target").isJsonNull());
        assertEquals("not-assessed-incomplete-food", state.get("production_assessment").getAsString());
        assertEquals(ChiefAnswer.Action.WAIT, snapshot.ruleAction());
    }
}
