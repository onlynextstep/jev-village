package dev.zyzy.jev.village;

import com.google.gson.*;
import com.sun.net.httpserver.HttpServer;
import dev.zyzy.jev.city.CityFoodDemand;
import dev.zyzy.jev.city.CityRegistryState.CropType;
import org.junit.jupiter.api.Test;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.jupiter.api.Assertions.*;

/** Exercises the public chief HTTP boundary, including incomplete knowledge and every offered choice. */
class ChiefLocalFoodHttpClientTest {
    @Test void abundantPrivateFoodDoesNotBecomeAnAllocatedPublicMeal() {
        var snapshot=new ChiefSnapshot(1200,List.of(),
                List.of(new ChiefSnapshot.StoreWorker("s0","bread",1,3)),
                List.of(ChiefSnapshot.FarmWorker.cityHarvest("f0",CropType.CARROT,4)),List.of(),List.of(),
                new CityFoodDemand(3,0,0,0,1,true,0,0,0,13,1));
        var request=DeepSeekChiefClient.requestJson(snapshot);
        var food=state(request).getAsJsonObject("food_demand");
        assertEquals(13,food.get("personal_food_portions").getAsInt());
        assertEquals(0,food.get("public_food_portions").getAsInt());
        assertEquals(0,food.get("effective_reserve").getAsInt());
        assertEquals(1,food.get("pending_meals").getAsInt());
        assertEquals(1,food.get("pending_residents_without_own_meal").getAsInt());
        assertEquals(1,food.get("minimum_uncovered_meals").getAsInt());
        assertEquals(12,food.get("aggregate_after_pending").getAsInt());
        assertTrue(food.get("allocation_limits").getAsString().contains("not public or assigned"));
        assertEquals(1,state(request).getAsJsonArray("farm_candidates").size());
        assertEquals(1,state(request).getAsJsonArray("store_candidates").size());
    }
    @Test void partialLocalWorkAndSurveyCoexistWithoutInventingGlobalFoodKnowledge() throws Exception {
        var sent = new AtomicReference<String>();
        var response = new AtomicReference<String>();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            sent.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] bytes = response.get().getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, bytes.length);
            try (var out = exchange.getResponseBody()) { out.write(bytes); }
        });
        server.start();
        try {
            var stores = new ArrayList<ChiefSnapshot.StoreWorker>();
            var farms = new ArrayList<ChiefSnapshot.FarmWorker>();
            var baking = new ArrayList<ChiefSnapshot.BakeWorker>();
            var surveys = new ArrayList<ChiefSnapshot.SurveySite>();
            var foods = List.of("carrot", "potato", "beetroot", "bread");
            for (int i = 0; i < 8; i++) {
                stores.add(new ChiefSnapshot.StoreWorker("s" + i, foods.get(i % 4), i + 1, i));
                farms.add(ChiefSnapshot.FarmWorker.cityHarvest("f" + i, CropType.values()[i % 4], i));
                baking.add(new ChiefSnapshot.BakeWorker("k" + i, i + 3, i));
                surveys.add(new ChiefSnapshot.SurveySite("i" + i, "public_store", i, "unvisited"));
            }
            var snapshot = new ChiefSnapshot(1200, List.of(), stores, farms, List.of(), List.of(),
                    new CityFoodDemand(3, 6, 1, 2, 2, false, 2, 700, 4, 5), 2, surveys, baking);
            var client = new DeepSeekChiefClient(URI.create("http://127.0.0.1:" + server.getAddress().getPort()),
                    "local-food-fixture-only");
            var choices = new LinkedHashMap<String, String>();
            choices.put("STORE", "s"); choices.put("FARM", "f"); choices.put("BAKE", "k"); choices.put("SURVEY", "i");
            for (var choice : choices.entrySet()) {
                for (int selected = 0; selected < 8; selected++) {
                    response.set(envelope(choice.getKey(), choice.getValue() + selected));
                    var result = client.decide(snapshot).get(5, TimeUnit.SECONDS);
                    assertEquals(ChiefAnswer.Action.valueOf(choice.getKey()), result.action());
                    assertEquals(selected, result.workerIndex());
                    assertEquals(25, result.promptTokens()); assertEquals(8, result.completionTokens());
                    assertLocalRequest(sent.get(), snapshot);
                }
            }
            response.set(envelope("WAIT", null));
            assertEquals(ChiefAnswer.Action.WAIT, client.decide(snapshot).get(5, TimeUnit.SECONDS).action());
            for (var invalid : List.of(new String[]{"STORE", "s8"}, new String[]{"FARM", "s0"},
                    new String[]{"BAKE", "i0"}, new String[]{"SURVEY", "k0"}, new String[]{"WORK", "w0"},
                    new String[]{"BUILD", "b0"}, new String[]{"TRADE", "t0"}, new String[]{"GIVE", "s0"})) {
                response.set(envelope(invalid[0], invalid[1]));
                assertThrows(ExecutionException.class, () -> client.decide(snapshot).get(5, TimeUnit.SECONDS));
            }
            var onlySurvey = new ChiefSnapshot(1200, List.of(), List.of(), List.of(), List.of(), List.of(),
                    snapshot.foodDemand(), 2, surveys);
            for (var unlisted : List.of(new String[]{"STORE", "s0"}, new String[]{"FARM", "f0"}, new String[]{"BAKE", "k0"})) {
                response.set(envelope(unlisted[0], unlisted[1]));
                assertThrows(ExecutionException.class, () -> client.decide(onlySurvey).get(5, TimeUnit.SECONDS));
            }
            response.set(envelope("SURVEY", "i0"));
            assertEquals(ChiefAnswer.Action.SURVEY, client.decide(onlySurvey).get(5, TimeUnit.SECONDS).action());
            var oldState = state(sent.get());
            assertEquals("city-chief-survey-v1", oldState.get("schema").getAsString());
            assertEquals("not-assessed-incomplete-food", oldState.get("production_assessment").getAsString());
        } finally { server.stop(0); }
    }

    private static void assertLocalRequest(String json, ChiefSnapshot snapshot) {
        var root = JsonParser.parseString(json).getAsJsonObject();
        var state = state(json);
        assertEquals("city-local-food-chief-v1", state.get("schema").getAsString());
        assertEquals("local-candidates-only", state.get("production_assessment").getAsString());
        var food = state.getAsJsonObject("food_demand");
        assertFalse(food.get("complete").getAsBoolean());
        assertEquals(3, food.get("observed_adult_residents").getAsInt());
        assertEquals(6, food.get("unknown_residents").getAsInt());
        assertEquals(2, food.get("unknown_public_stores").getAsInt());
        assertEquals(4, food.get("observed_public_food_portions").getAsInt());
        assertEquals(5, food.get("observed_personal_food_portions").getAsInt());
        assertEquals(2, food.get("observed_pending_meals").getAsInt());
        assertTrue(food.get("observed_pending_residents_without_own_meal").isJsonNull());
        assertTrue(food.get("observed_minimum_uncovered_meals").isJsonNull());
        assertFalse(food.has("pending_residents_without_own_meal"));
        assertEquals(2, food.get("reported_residents").getAsInt());
        assertEquals(700, food.get("oldest_report_age_ticks").getAsInt());
        for (String threshold : List.of("effective_reserve", "warning", "target"))
            assertTrue(food.get(threshold).isJsonNull());
        for (String absent : List.of("adult_residents", "public_food_portions", "personal_food_portions", "pending_meals"))
            assertFalse(food.has(absent));
        for (var group : Map.of("store_candidates", "s", "farm_candidates", "f", "bake_candidates", "k", "survey_candidates", "i").entrySet()) {
            var candidates = state.getAsJsonArray(group.getKey());
            assertEquals(8, candidates.size());
            for (int i = 0; i < 8; i++) assertEquals(group.getValue() + i, candidates.get(i).getAsJsonObject().get("id").getAsString());
        }
        for (int i = 0; i < 8; i++) {
            assertEquals(snapshot.storageWorkers().get(i).item(), state.getAsJsonArray("store_candidates").get(i).getAsJsonObject().get("item").getAsString());
            var harvest = state.getAsJsonArray("farm_candidates").get(i).getAsJsonObject().getAsJsonObject("harvest_terms");
            assertEquals(CropType.values()[i % 4].id(), harvest.get("crop").getAsString());
            assertTrue(harvest.get("gross_yield").isJsonNull()); assertTrue(harvest.get("net_yield").isJsonNull());
            assertEquals("actual_harvest_drops", harvest.get("planting_source").getAsString());
            var recipe = state.getAsJsonArray("bake_candidates").get(i).getAsJsonObject().getAsJsonObject("recipe");
            assertEquals(3, recipe.get("input_units").getAsInt()); assertEquals(1, recipe.get("output_units").getAsInt());
        }
        for (String family : List.of("work_candidates", "build_candidates", "trade_candidates"))
            assertEquals(0, state.getAsJsonArray(family).size());
        var prompt = root.getAsJsonArray("messages").get(0).getAsJsonObject().get("content").getAsString();
        assertTrue(prompt.contains("local food candidates"));
        assertTrue(prompt.contains("SURVEY, FARM, BAKE, STORE or WAIT"));
        assertTrue(prompt.contains("not proof of a village-wide shortfall"));
        assertFalse(prompt.contains("or WAIT. Directions"));
        assertFalse(json.contains("local-food-fixture-only")); assertFalse(json.contains("UUID"));
    }
    private static JsonObject state(String request) {
        return JsonParser.parseString(JsonParser.parseString(request).getAsJsonObject().getAsJsonArray("messages")
                .get(1).getAsJsonObject().get("content").getAsString()).getAsJsonObject();
    }
    private static String envelope(String action, String alias) {
        var proposal = new JsonObject(); proposal.addProperty("action", action); proposal.addProperty("reason", "Optional local task");
        if (alias != null) proposal.addProperty("worker", alias);
        return "{\"model\":\"deepseek-flash\",\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":"
                + new Gson().toJson(proposal.toString()) + "}}],\"usage\":{\"prompt_tokens\":25,\"completion_tokens\":8}}";
    }
}
