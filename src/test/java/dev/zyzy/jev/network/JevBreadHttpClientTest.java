package dev.zyzy.jev.network;

import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;
import dev.zyzy.jev.ai.*;
import org.junit.jupiter.api.Test;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.jupiter.api.Assertions.*;

class JevBreadHttpClientTest {
    @Test void personalBreadObservationRejectsMissingMaterialsAndNonPhysicalFacts() {
        UUID actor = UUID.randomUUID();
        for (int wheat : new int[]{-1, 0, 2, 513})
            assertThrows(IllegalArgumentException.class,
                    () -> new VillagerBreadObservation(actor, 1, 20, 20, 1, wheat, false));
        for (double distance : new double[]{-1, Double.NaN, Double.POSITIVE_INFINITY})
            assertThrows(IllegalArgumentException.class,
                    () -> new VillagerBreadObservation(actor, 1, 20, 20, distance, 3, false));
        assertThrows(IllegalArgumentException.class,
                () -> new VillagerBreadObservation(actor, -1, 20, 20, 0, 3, false));
        assertThrows(IllegalArgumentException.class,
                () -> new VillagerBreadObservation(actor, 1, 0, 20, 0, 3, false));
        assertThrows(IllegalArgumentException.class,
                () -> new VillagerBreadObservation(actor, 1, 21, 20, 0, 3, false));
        assertThrows(IllegalArgumentException.class,
                () -> new VillagerBreadObservation(actor, 1, Float.NaN, 20, 0, 3, false));
    }

    @Test void actualHttpOffersOnlyOnePersonalThreeWheatBatchAndIndependentDecline() throws Exception {
        var response = new AtomicReference<String>();
        var sent = new AtomicReference<String>();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            sent.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] bytes = response.get().getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, bytes.length);
            try (var out = exchange.getResponseBody()) { out.write(bytes); }
        });
        server.start();
        try (var client = new JevHttpClient(URI.create("http://127.0.0.1:" + server.getAddress().getPort()),
                "local-bread-secret", JevHttpClient.MODEL, Duration.ofSeconds(2))) {
            var observation = new VillagerBreadObservation(UUID.randomUUID(), 73, 18, 20, 4, 7, true);
            for (String selected : List.of("BAKE", "IDLE", "FARM", "STORE")) {
                response.set("{\"model\":\"jev-1.13.0\",\"answers\":{\"action\":{\"type\":\"choice\",\"choice\":\""
                        + selected + "\",\"confidence\":0.8,\"probabilities\":{\"IDLE\":0.2,\"BAKE\":0.8}}},"
                        + "\"usage\":{\"input_tokens\":31,\"output_tokens\":9}}");
                if (selected.equals("BAKE") || selected.equals("IDLE")) {
                    var result = client.evaluate((VillagerSnapshot)observation).get(3, TimeUnit.SECONDS);
                    assertEquals(Action.valueOf(selected), result.action());
                    assertEquals(31, result.inputTokens());
                } else assertThrows(ExecutionException.class,
                        () -> client.evaluate((VillagerSnapshot)observation).get(3, TimeUnit.SECONDS));
                var root = JsonParser.parseString(sent.get()).getAsJsonObject();
                var state = root.getAsJsonObject("state");
                assertEquals(Set.of("schema", "health_ratio", "site_distance", "carried_wheat",
                        "current_meal_pending", "meal_portions_due_now", "personal_food_portions",
                        "hunger","meal_rules", "recipe", "allowed_actions", "heard_chief_request", "personal_food_plan", "execution_checks"), state.keySet());
                assertEquals("villager-bread-v3", state.get("schema").getAsString());
                assertEquals(0.9, state.get("health_ratio").getAsDouble(), 0.000001);
                assertEquals(4, state.get("site_distance").getAsInt());
                assertEquals(7, state.get("carried_wheat").getAsInt());
                assertTrue(state.get("current_meal_pending").getAsBoolean());
                assertEquals(1, state.get("meal_portions_due_now").getAsInt());
                assertTrue(state.get("personal_food_portions").isJsonNull());
                assertTrue(state.get("meal_rules").getAsString().contains("already due"));
                assertTrue(state.get("meal_rules").getAsString().contains("not provided"));
                var recipe = state.getAsJsonObject("recipe");
                assertEquals("minecraft:wheat", recipe.get("input_item").getAsString());
                assertEquals(3, recipe.get("input_units").getAsInt());
                assertEquals("minecraft:bread", recipe.get("output_item").getAsString());
                assertEquals(1, recipe.get("output_units").getAsInt());
                assertEquals("carried_inventory", recipe.get("input_source").getAsString());
                assertEquals("worker_inventory", recipe.get("output_destination").getAsString());
                var question = root.getAsJsonObject("questions").getAsJsonObject("action");
                assertEquals(Set.of("BAKE", "IDLE"), question.getAsJsonObject("criteria").keySet());
                assertTrue(question.getAsJsonObject("criteria").get("BAKE").getAsString().contains("not authorize STORE"));
                assertFalse(sent.get().contains(observation.entityId().toString()));
                assertFalse(sent.get().contains("local-bread-secret"));
                assertTrue(sent.get().getBytes(StandardCharsets.UTF_8).length < 8192);
            }
        } finally { server.stop(0); }
    }
}
