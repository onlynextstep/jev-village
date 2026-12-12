package dev.zyzy.jev.network;

import com.google.gson.*;
import com.sun.net.httpserver.HttpServer;
import dev.zyzy.jev.ai.*;
import dev.zyzy.jev.city.CityRegistryState.CropType;
import org.junit.jupiter.api.Test;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.jupiter.api.Assertions.*;

/** Exercises the real public evaluate/HTTP boundary, not a separate policy helper. */
class JevChiefFoodContextHttpClientTest {
    @Test void heardPublicFactsRetainTheirOriginAgeAndActualChoiceWithoutPrivateAssets() throws Exception {
        var sent = new AtomicReference<String>();
        var selected = new AtomicReference<>(Action.FARM);
        var executor = Executors.newVirtualThreadPerTaskExecutor();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setExecutor(executor);
        server.createContext("/", exchange -> {
            sent.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            var action = selected.get();
            var other = action == Action.IDLE ? "FARM" : "IDLE";
            var bytes = ("{\"model\":\"jev-1.13.0\",\"answers\":{\"action\":{\"type\":\"choice\",\"choice\":\""
                    + action + "\",\"confidence\":0.16,\"probabilities\":{\"" + action
                    + "\":0.58,\"" + other + "\":0.42}}},\"usage\":{\"input_tokens\":7,\"output_tokens\":2}}")
                    .getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, bytes.length);
            try (var out = exchange.getResponseBody()) { out.write(bytes); }
        });
        server.start();
        var id = UUID.randomUUID();
        var context = new VillagerChiefFoodContext(70, false, 2, 0, 1, 1, 1, 120);
        var observation = VillagerPublicWorkObservation.harvest(id, 73, 20, 20, 3, 0, true, 0,
                new VillagerPublicWorkObservation.CropWork(CropType.CARROT, 0, 0))
                .withHeardChiefRequest(context);
        try (var client = new JevHttpClient(URI.create("http://127.0.0.1:" + server.getAddress().getPort()),
                "local-context-test", JevHttpClient.MODEL, Duration.ofSeconds(2))) {
            for (var action : List.of(Action.FARM, Action.IDLE)) {
                selected.set(action);
                var answer = client.evaluate((VillagerSnapshot) observation).get(3, TimeUnit.SECONDS);
                assertEquals(action, answer.action());
                assertEquals(.16, answer.confidence(), .00001);
                var state = JsonParser.parseString(sent.get()).getAsJsonObject().getAsJsonObject("state");
                var heard = state.getAsJsonObject("heard_chief_request");
                assertEquals("nearby_city_chief", heard.get("source").getAsString());
                assertTrue(heard.get("available").getAsBoolean());
                assertFalse(heard.get("knowledge_complete").getAsBoolean());
                assertEquals(3, heard.get("age_ticks").getAsLong());
                assertEquals(123, heard.get("oldest_report_age_ticks").getAsLong());
                assertEquals(2, heard.get("observed_pending_meals").getAsInt());
                assertEquals(0, heard.get("observed_public_food_portions").getAsInt());
                assertEquals(1, heard.get("unknown_residents").getAsInt());
                assertEquals(1, heard.get("unknown_public_stores").getAsInt());
                assertFalse(sent.get().contains(id.toString()));
                assertFalse(heard.has("personal_food_portions"));
                assertFalse(heard.has("wallet"));
                assertFalse(heard.has("reason"));
            }
        } finally { server.stop(0); executor.shutdownNow(); }
    }
    @Test void breadCarriesTheSamePastAnonymousRequestWithoutChangingTheSelectedBatch() throws Exception {
        var sent = new AtomicReference<String>();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            sent.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            var bytes = "{\"model\":\"jev-1.13.0\",\"answers\":{\"action\":{\"type\":\"choice\",\"choice\":\"BAKE\",\"confidence\":0.16,\"probabilities\":{\"BAKE\":0.58,\"IDLE\":0.42}}},\"usage\":{\"input_tokens\":7,\"output_tokens\":2}}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, bytes.length);
            try (var out = exchange.getResponseBody()) { out.write(bytes); }
        });
        server.start();
        try (var client = new JevHttpClient(URI.create("http://127.0.0.1:" + server.getAddress().getPort()),
                "local-context-test", JevHttpClient.MODEL, Duration.ofSeconds(2))) {
            var context = new VillagerChiefFoodContext(70, false, 2, 0, 1, 1, 1, 120);
            var observation = new VillagerBreadObservation(UUID.randomUUID(), 73, 20, 20, 3, 3, true)
                    .withHeardChiefRequest(context);
            var answer = client.evaluate((VillagerSnapshot) observation).get(3, TimeUnit.SECONDS);
            assertEquals(Action.BAKE, answer.action());
            assertEquals(.16, answer.confidence(), .00001);
            var state = JsonParser.parseString(sent.get()).getAsJsonObject().getAsJsonObject("state");
            assertEquals("villager-bread-v3", state.get("schema").getAsString());
            var heard = state.getAsJsonObject("heard_chief_request");
            assertEquals(3, heard.get("age_ticks").getAsLong());
            assertEquals(123, heard.get("oldest_report_age_ticks").getAsLong());
            assertEquals(2, heard.get("observed_pending_meals").getAsInt());
            assertTrue(heard.get("purpose").getAsString().contains("own inventory"));
            assertFalse(heard.has("personal_food_portions"));
            assertFalse(heard.has("reason"));
        } finally { server.stop(0); }
    }
    @Test void absentFutureAndExpiredReportsRemainUnknownOnActualHttp() throws Exception {
        var sent = new AtomicReference<String>();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            sent.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            var bytes = "{\"model\":\"jev-1.13.0\",\"answers\":{\"action\":{\"type\":\"choice\",\"choice\":\"IDLE\",\"confidence\":0.16,\"probabilities\":{\"IDLE\":0.58,\"BAKE\":0.42}}},\"usage\":{\"input_tokens\":7,\"output_tokens\":2}}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, bytes.length);
            try (var out = exchange.getResponseBody()) { out.write(bytes); }
        });
        server.start();
        try (var client = new JevHttpClient(URI.create("http://127.0.0.1:" + server.getAddress().getPort()),
                "local-context-test", JevHttpClient.MODEL, Duration.ofSeconds(2))) {
            var base = new VillagerBreadObservation(UUID.randomUUID(), 1270, 20, 20, 3, 3, true);
            var absent = base;
            var future = base.withHeardChiefRequest(new VillagerChiefFoodContext(1271, false, 2, 0, 1, 1, 1, 120));
            var expiredMessage = base.withHeardChiefRequest(new VillagerChiefFoodContext(70, false, 2, 0, 1, 1, 0, 0));
            var expiredReport = base.withHeardChiefRequest(new VillagerChiefFoodContext(1267, false, 2, 0, 1, 1, 1, 1197));
            for (var observation : List.of(absent, future, expiredMessage, expiredReport)) {
                var answer = client.evaluate((VillagerSnapshot) observation).get(3, TimeUnit.SECONDS);
                assertEquals(Action.IDLE, answer.action());
                assertEquals(.16, answer.confidence(), .00001);
                var state = JsonParser.parseString(sent.get()).getAsJsonObject().getAsJsonObject("state");
                assertTrue(state.get("heard_chief_request").isJsonNull());
                assertEquals(3, state.get("carried_wheat").getAsInt());
                assertTrue(state.get("current_meal_pending").getAsBoolean());
            }
            var original = new VillagerChiefFoodContext(1267, false, 2, 0, 1, 1, 1, 120);
            client.evaluate((VillagerSnapshot) base.withHeardChiefRequest(original)).get(3, TimeUnit.SECONDS);
            var heard = JsonParser.parseString(sent.get()).getAsJsonObject().getAsJsonObject("state")
                    .getAsJsonObject("heard_chief_request");
            assertEquals(3, heard.get("age_ticks").getAsLong());
            assertEquals(120, original.oldestReportAgeTicks());
            assertEquals(1267, original.capturedTick());
        } finally { server.stop(0); }
    }
}
