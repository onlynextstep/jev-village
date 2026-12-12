package dev.zyzy.jev.village;

import com.google.gson.*;
import com.sun.net.httpserver.HttpServer;
import dev.zyzy.jev.city.CityFoodDemand;
import org.junit.jupiter.api.Test;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.jupiter.api.Assertions.*;

class DeepSeekBreadHttpClientTest {
    @Test void bakingCandidatesCannotEscapeTheirCityFoodDomainOrMutateAfterCapture() {
        var candidate = new ChiefSnapshot.BakeWorker("k0", 3, 0);
        var candidates = new ArrayList<>(List.of(candidate));
        var demand = new CityFoodDemand(1, 0, 0, 0, 1, true);
        var snapshot = new ChiefSnapshot(1, List.of(), List.of(), List.of(), List.of(), List.of(),
                demand, 0, List.of(), candidates);
        candidates.clear();
        assertEquals(List.of(candidate), snapshot.bakingWorkers());
        assertThrows(UnsupportedOperationException.class, () -> snapshot.bakingWorkers().clear());
        assertThrows(IllegalArgumentException.class, () -> new ChiefSnapshot(1, List.of(), List.of(),
                List.of(), List.of(), List.of(), null, 0, List.of(), List.of(candidate)));
        var partial = new ChiefSnapshot(1, List.of(), List.of(),
                List.of(), List.of(), List.of(), new CityFoodDemand(1, 1, 0, 0, 1, false),
                0, List.of(), List.of(candidate));
        assertEquals(List.of(candidate), partial.bakingWorkers());
        assertEquals(ChiefAnswer.Action.WAIT, partial.ruleAction());
        assertTrue(new ChiefSnapshot(1, List.of(), List.of(), List.of(), List.of(), List.of(),
                demand, 0, List.of()).bakingWorkers().isEmpty());
    }

    @Test void allEightConcreteBatchesAndWaitRemainAvailableThroughActualHttp() throws Exception {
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
        try {
            var candidates = new ArrayList<ChiefSnapshot.BakeWorker>();
            for (int i = 0; i < 8; i++) candidates.add(new ChiefSnapshot.BakeWorker("k" + i, 3 + i, i));
            var snapshot = new ChiefSnapshot(100, List.of(), List.of(), List.of(), List.of(), List.of(),
                    new CityFoodDemand(8, 0, 0, 0, 3, true), 0, List.of(), candidates);
            var client = new DeepSeekChiefClient(URI.create("http://127.0.0.1:" + server.getAddress().getPort()), "local-bread-secret");
            for (int i = 0; i < 9; i++) {
                String proposal = i == 8 ? "{\"action\":\"WAIT\",\"reason\":\"No work now\"}"
                        : "{\"action\":\"BAKE\",\"worker\":\"k" + i + "\",\"reason\":\"One batch\"}";
                response.set(envelope(proposal));
                var result = client.decide(snapshot).get(5, TimeUnit.SECONDS);
                assertEquals(i == 8 ? ChiefAnswer.Action.WAIT : ChiefAnswer.Action.BAKE, result.action());
                assertEquals(i == 8 ? -1 : i, result.workerIndex());
                var root = JsonParser.parseString(sent.get()).getAsJsonObject();
                var state = JsonParser.parseString(root.getAsJsonArray("messages").get(1).getAsJsonObject()
                        .get("content").getAsString()).getAsJsonObject();
                var offered = state.getAsJsonArray("bake_candidates");
                assertEquals(8, offered.size());
                for (int j = 0; j < 8; j++) {
                    var entry = offered.get(j).getAsJsonObject();
                    assertEquals(Set.of("id", "carried_wheat", "distance", "recipe"), entry.keySet());
                    assertEquals("k" + j, entry.get("id").getAsString());
                    assertEquals(3 + j, entry.get("carried_wheat").getAsInt());
                    assertEquals(j, entry.get("distance").getAsInt());
                    assertEquals(3, entry.getAsJsonObject("recipe").get("input_units").getAsInt());
                    assertEquals(1, entry.getAsJsonObject("recipe").get("output_units").getAsInt());
                }
                assertFalse(sent.get().contains("local-bread-secret"));
            }
            for (String worker : List.of("k8", "f0", "k-1")) {
                response.set(envelope("{\"action\":\"BAKE\",\"worker\":\"" + worker + "\",\"reason\":\"Invalid\"}"));
                assertThrows(ExecutionException.class, () -> client.decide(snapshot).get(5, TimeUnit.SECONDS));
            }
            response.set(envelope("{\"action\":\"BAKE\",\"worker\":\"k0\",\"reason\":\"Not offered\"}"));
            var empty = new ChiefSnapshot(100, List.of(), List.of(), List.of(), List.of(), List.of(), snapshot.foodDemand());
            assertThrows(ExecutionException.class, () -> client.decide(empty).get(5, TimeUnit.SECONDS));
        } finally { server.stop(0); }
    }
    private static String envelope(String proposal) {
        return "{\"model\":\"deepseek-flash\",\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":"
                + new Gson().toJson(proposal) + "}}],\"usage\":{\"prompt_tokens\":25,\"completion_tokens\":8}}";
    }
}
