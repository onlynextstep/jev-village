package dev.zyzy.jev.village;

import com.google.gson.JsonParser;
import dev.zyzy.jev.city.CityFoodDemand;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** The existing chief snapshot/HTTP seam; real inventory consumption is verified in Fabric. */
class ChiefNaturalFoodTest {
    @Test void fourActualDropFarmOffersReachActualChiefHttpWithoutInventingYieldOrConsent() throws Exception {
        var farms = java.util.stream.IntStream.range(0, 4)
                .mapToObj(i -> ChiefSnapshot.FarmWorker.cityHarvest("f" + i,
                        dev.zyzy.jev.city.CityRegistryState.CropType.values()[i], 3)).toList();
        var snapshot = new ChiefSnapshot(1200, List.of(), List.of(), farms, List.of(), List.of(),
                new CityFoodDemand(2, 0, 0, 0, 1, true, 0, 0, 0, 0));
        var sent = new java.util.concurrent.atomic.AtomicReference<String>();
        var choice = new java.util.concurrent.atomic.AtomicReference<String>("{\"action\":\"WAIT\",\"reason\":\"Optional\"}");
        var server = com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            sent.set(new String(exchange.getRequestBody().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
            String body = "{\"model\":\"deepseek-fixture\",\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":"
                    + new com.google.gson.Gson().toJson(choice.get()) + "}}],\"usage\":{\"prompt_tokens\":1,\"completion_tokens\":1}}";
            byte[] bytes = body.getBytes(java.nio.charset.StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, bytes.length);
            try (var output = exchange.getResponseBody()) { output.write(bytes); }
        });
        server.start();
        try {
            var client = new DeepSeekChiefClient(java.net.URI.create("http://127.0.0.1:" + server.getAddress().getPort()), "local-crop-test");
            for (int selected = -1; selected < 4; selected++) {
                choice.set(selected < 0 ? "{\"action\":\"WAIT\",\"reason\":\"Optional\"}"
                        : "{\"action\":\"FARM\",\"worker\":\"f" + selected + "\",\"reason\":\"Optional harvest\"}");
                var result = client.decide(snapshot).get(5, java.util.concurrent.TimeUnit.SECONDS);
                assertEquals(selected < 0 ? ChiefAnswer.Action.WAIT : ChiefAnswer.Action.FARM, result.action());
                assertEquals(selected, result.workerIndex());
                var request = JsonParser.parseString(sent.get()).getAsJsonObject();
                var state = JsonParser.parseString(request.getAsJsonArray("messages").get(1).getAsJsonObject()
                        .get("content").getAsString()).getAsJsonObject();
                var candidates = state.getAsJsonArray("farm_candidates");
                assertEquals(4, candidates.size());
                for (int i = 0; i < 4; i++) {
                    var candidate = candidates.get(i).getAsJsonObject();
                    assertEquals("f" + i, candidate.get("id").getAsString());
                    var terms = candidate.getAsJsonObject("harvest_terms");
                    assertEquals(dev.zyzy.jev.city.CityRegistryState.CropType.values()[i].id(), terms.get("crop").getAsString());
                    assertEquals("actual_harvest_drops", terms.get("planting_source").getAsString());
                    assertEquals(1, terms.get("planting_units").getAsInt());
                    assertTrue(terms.get("gross_yield").isJsonNull());
                    assertTrue(terms.get("net_yield").isJsonNull());
                    assertEquals("worker_inventory", terms.get("remainder_destination").getAsString());
                    assertTrue(terms.get("store_requires_new_consent").getAsBoolean());
                }
            }
        } finally { server.stop(0); }
    }

    @Test void chiefCanProposeEachConcreteMealFoodWithoutInventingAWorkerConsent() {
        var names=List.of("carrot","potato","beetroot","bread");
        var stores=java.util.stream.IntStream.range(0,4)
                .mapToObj(i->new ChiefSnapshot.StoreWorker("s"+i,names.get(i),2,3)).toList();
        var snapshot=new ChiefSnapshot(1200,List.of(),stores,List.of(),List.of(),List.of(),
                new CityFoodDemand(2,0,1,2,0,true,0,0,5,6));
        var request=JsonParser.parseString(DeepSeekChiefClient.requestJson(snapshot)).getAsJsonObject();
        var state=JsonParser.parseString(request.getAsJsonArray("messages").get(1).getAsJsonObject()
                .get("content").getAsString()).getAsJsonObject();
        var candidates=state.getAsJsonArray("store_candidates");
        assertEquals(4,candidates.size());
        for(int i=0;i<4;i++) {
            var candidate=candidates.get(i).getAsJsonObject();
            assertEquals(names.get(i),candidate.get("item").getAsString());
            assertEquals("s"+i,candidate.get("id").getAsString());
        }
        assertTrue(request.getAsJsonArray("messages").get(0).getAsJsonObject().get("content")
                .getAsString().contains("A resident independently accepts or declines"));
    }

    @Test void partialDiverseFoodObservationDoesNotInventVillageTotals() {
        var demand = new CityFoodDemand(1, 6, 1, 2, 1, false, 0, 0, 3, 4);
        var snapshot = new ChiefSnapshot(1200, List.of(), List.of(), List.of(), List.of(), List.of(), demand, 1, List.of());
        var request = JsonParser.parseString(DeepSeekChiefClient.requestJson(snapshot)).getAsJsonObject();
        var state = JsonParser.parseString(request.getAsJsonArray("messages").get(1).getAsJsonObject()
                .get("content").getAsString()).getAsJsonObject();
        var food = state.getAsJsonObject("food_demand");
        assertEquals(3, food.get("observed_public_food_portions").getAsInt());
        assertEquals(4, food.get("observed_personal_food_portions").getAsInt());
        assertFalse(food.has("public_food_portions"));
        assertFalse(food.has("personal_food_portions"));
        assertTrue(food.get("effective_reserve").isJsonNull());
        assertTrue(food.get("warning").isJsonNull());
        assertTrue(food.get("target").isJsonNull());
    }

    @Test void diverseFoodPortionsReachTheChiefWithoutChangingCarrotCounts() {
        var demand = new CityFoodDemand(2, 0, 1, 2, 1, true, 0, 0, 5, 6);
        var snapshot = new ChiefSnapshot(1200, List.of(), List.of(), List.of(), List.of(), List.of(), demand);
        var request = JsonParser.parseString(DeepSeekChiefClient.requestJson(snapshot)).getAsJsonObject();
        var messages = request.getAsJsonArray("messages");
        var state = JsonParser.parseString(messages.get(1).getAsJsonObject().get("content").getAsString()).getAsJsonObject();
        var food = state.getAsJsonObject("food_demand");
        assertEquals(1, food.get("public_carrots").getAsInt());
        assertEquals(2, food.get("personal_consumable").getAsInt());
        assertEquals(5, food.get("public_food_portions").getAsInt());
        assertEquals(6, food.get("personal_food_portions").getAsInt());
        assertEquals(5, food.get("effective_reserve").getAsInt());
        assertTrue(messages.get(0).getAsJsonObject().get("content").getAsString().contains("Wheat, seeds and poisonous potatoes are not food portions"));
    }
}
