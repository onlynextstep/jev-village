package dev.zyzy.jev.network;

import com.google.gson.*;
import com.sun.net.httpserver.HttpServer;
import dev.zyzy.jev.ai.*;
import org.junit.jupiter.api.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.jupiter.api.Assertions.*;

/** Actual loopback transport, with no remote Jev, ledger reservation or Minecraft world. */
class JevChildApproachHttpClientTest {
    private HttpServer server;
    private JevHttpClient client;
    private ExecutorService executor;
    private final AtomicReference<String> response = new AtomicReference<>();
    private final AtomicReference<String> sent = new AtomicReference<>();

    @BeforeEach void setup() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        executor = Executors.newVirtualThreadPerTaskExecutor(); server.setExecutor(executor);
        server.createContext("/", exchange -> {
            sent.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] bytes = response.get().getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, bytes.length);
            try (var output = exchange.getResponseBody()) { output.write(bytes); }
        });
        server.start();
        client = new JevHttpClient(URI.create("http://127.0.0.1:" + server.getAddress().getPort()),
                "local-approach-test", JevHttpClient.MODEL, Duration.ofSeconds(2));
    }
    @AfterEach void cleanup() { client.close(); server.stop(0); executor.shutdownNow(); }

    private static VillagerChildApproachObservation approach(int slots) {
        var candidates = new ArrayList<VillagerChildApproachObservation.Candidate>();
        for (int slot = 1; slot <= slots; slot++)
            candidates.add(new VillagerChildApproachObservation.Candidate(slot, "minecraft:carrot", slot * 8, slot * 4));
        return new VillagerChildApproachObservation(UUID.randomUUID(), UUID.randomUUID(), 73, 18, 20, 0, 1, candidates);
    }
    private static VillagerChildPickupObservation pickup() {
        return new VillagerChildPickupObservation(UUID.randomUUID(), UUID.randomUUID(), 74, 18, 20, 0, 1,
                List.of(new VillagerChildPickupObservation.Candidate(1, "minecraft:carrot", 8, 1)));
    }
    private static String answer(String choice, String probabilities) {
        return "{\"model\":\"jev-1.13.0\",\"answers\":{\"action\":{\"type\":\"choice\",\"choice\":\""
                + choice + "\",\"confidence\":0.8,\"probabilities\":" + probabilities
                + "}},\"usage\":{\"input_tokens\":31,\"output_tokens\":9}}";
    }
    private JevFailure rejected(VillagerSnapshot observation, String body) {
        response.set(body);
        var failure = assertThrows(ExecutionException.class,
                () -> client.evaluate(observation).get(3, TimeUnit.SECONDS));
        assertInstanceOf(JevFailure.class, failure.getCause());
        assertFalse(failure.getCause().toString().contains("local-approach-test"));
        return (JevFailure) failure.getCause();
    }

    @Test void actualWireContainsOnlyAnonymousBoundedApproachFacts() throws Exception {
        var observation = approach(4);
        response.set(answer("APPROACH_CHILD_4", "{\"IDLE\":0,\"APPROACH_CHILD_1\":0,\"APPROACH_CHILD_2\":0,\"APPROACH_CHILD_3\":0,\"APPROACH_CHILD_4\":1}"));
        var result = client.evaluate((VillagerSnapshot) observation).get(3, TimeUnit.SECONDS);
        assertEquals(Action.APPROACH_CHILD_4, result.action());
        var root = JsonParser.parseString(sent.get()).getAsJsonObject();
        var state = root.getAsJsonObject("state");
        assertEquals("villager-child-approach-v1", state.get("schema").getAsString());
        assertEquals(Set.of("schema", "health_ratio", "carried_carrots", "needed_carrots", "candidates", "allowed_actions"), state.keySet());
        assertEquals(0.9, state.get("health_ratio").getAsDouble(), 0.000001);
        assertEquals(0, state.get("carried_carrots").getAsInt());
        assertEquals(1, state.get("needed_carrots").getAsInt());
        assertEquals(4, state.getAsJsonArray("candidates").size());
        for (int index = 0; index < 4; index++) {
            var item = state.getAsJsonArray("candidates").get(index).getAsJsonObject();
            assertEquals(Set.of("slot", "item_id", "count", "distance"), item.keySet());
            assertEquals(index + 1, item.get("slot").getAsInt());
            assertEquals("minecraft:carrot", item.get("item_id").getAsString());
            assertEquals((index + 1) * 8, item.get("count").getAsInt());
            assertEquals((index + 1) * 4, item.get("distance").getAsDouble());
        }
        assertEquals(Set.of("IDLE", "APPROACH_CHILD_1", "APPROACH_CHILD_2", "APPROACH_CHILD_3", "APPROACH_CHILD_4"),
                root.getAsJsonObject("questions").getAsJsonObject("action").getAsJsonObject("criteria").keySet());
        String instructions = root.getAsJsonObject("questions").getAsJsonObject("action").get("instructions").getAsString();
        assertTrue(instructions.contains("separate model choice"));
        assertTrue(instructions.contains("not pickup"));
        assertFalse(sent.get().contains(observation.entityId().toString()));
        assertFalse(sent.get().contains(observation.cityId().toString()));
        assertFalse(sent.get().contains("PICKUP_CHILD_"));
        assertFalse(sent.get().contains("local-approach-test"));
        assertTrue(sent.get().getBytes(StandardCharsets.UTF_8).length <= 8192);
        assertEquals(31, result.inputTokens()); assertEquals(9, result.outputTokens());
    }

    @Test void modelCanChooseEachOriginalSlotWithoutNearestFallback() throws Exception {
        VillagerSnapshot observation = approach(4);
        for (int selected = 1; selected <= 4; selected++) {
            var probabilities = new JsonObject(); probabilities.addProperty("IDLE", 0);
            for (int slot = 1; slot <= 4; slot++) probabilities.addProperty("APPROACH_CHILD_" + slot, selected == slot ? 1 : 0);
            response.set(answer("APPROACH_CHILD_" + selected, probabilities.toString()));
            assertEquals(VillagerChildApproachObservation.actionForSlot(selected), client.evaluate(observation).get(3, TimeUnit.SECONDS).action());
        }
    }

    @Test void idleIsAnAcceptedExplicitDecision() throws Exception {
        response.set(answer("IDLE", "{\"IDLE\":1,\"APPROACH_CHILD_1\":0}"));
        assertEquals(Action.IDLE, client.evaluate((VillagerSnapshot) approach(1)).get(3, TimeUnit.SECONDS).action());
    }

    @Test void approachAndPickupChoicesCannotAuthorizeEachOther() {
        assertEquals("PROTOCOL", rejected(approach(1), answer("PICKUP_CHILD_1", "{\"IDLE\":0,\"APPROACH_CHILD_1\":1}")).category());
        assertEquals("PROTOCOL", rejected(pickup(), answer("APPROACH_CHILD_1", "{\"IDLE\":0,\"PICKUP_CHILD_1\":1}")).category());
        assertEquals("PROTOCOL", rejected(approach(1), answer("FETCH_FOOD", "{\"IDLE\":0,\"APPROACH_CHILD_1\":1}")).category());
        assertEquals("PROTOCOL", rejected(approach(1), answer("APPROACH_CHILD_2", "{\"IDLE\":0,\"APPROACH_CHILD_1\":1}")).category());
    }

    @Test void strictProbabilityModelAndUsageValidationStillApplies() {
        String valid = answer("APPROACH_CHILD_1", "{\"IDLE\":0,\"APPROACH_CHILD_1\":1}");
        for (String body : List.of(
                answer("APPROACH_CHILD_1", "{\"IDLE\":0,\"PICKUP_CHILD_1\":1}"),
                answer("APPROACH_CHILD_1", "{\"IDLE\":0,\"APPROACH_CHILD_1\":1,\"APPROACH_CHILD_2\":0}"),
                answer("APPROACH_CHILD_1", "{\"APPROACH_CHILD_1\":1}"),
                answer("APPROACH_CHILD_1", "{\"IDLE\":0,\"APPROACH_CHILD_1\":0.4}"),
                valid.replace("\"confidence\":0.8", "\"confidence\":\"0.8\""),
                valid.replace("\"confidence\":0.8", "\"confidence\":1.1"),
                valid.replace("jev-1.13.0", "other"), valid.replace("\"input_tokens\":31", "\"input_tokens\":-1"),
                valid.replace("\"output_tokens\":9", "\"output_tokens\":1.5"), valid + "{}"))
            assertEquals("PROTOCOL", rejected(approach(1), body).category());
    }

    @Test void existingFoodRoutineAndPickupDispatchRetainsOriginalSchemaAndActions() throws Exception {
        List<VillagerSnapshot> observations = List.of(
                new VillagerFoodObservation(UUID.randomUUID(), UUID.randomUUID(), 10, 20, 20, 4, 1, 8),
                new VillagerRoutineObservation(UUID.randomUUID(), 10, 20, 20, Action.IDLE, Action.WORK, 8, Set.of(Action.IDLE, Action.WORK)),
                pickup());
        String[] schemas = {"villager-food-v1", "villager-routine-v1", "villager-child-pickup-v1"};
        String[] choices = {"FETCH_FOOD", "WORK", "PICKUP_CHILD_1"};
        for (int index = 0; index < observations.size(); index++) {
            response.set(answer(choices[index], "{\"IDLE\":0,\"" + choices[index] + "\":1}"));
            assertEquals(Action.valueOf(choices[index]), client.evaluate(observations.get(index)).get(3, TimeUnit.SECONDS).action());
            assertEquals(schemas[index], JsonParser.parseString(sent.get()).getAsJsonObject().getAsJsonObject("state").get("schema").getAsString());
            assertEquals("PROTOCOL", rejected(observations.get(index), answer("APPROACH_CHILD_1", "{\"IDLE\":0,\"" + choices[index] + "\":1}")).category());
        }
    }

    @Test void closedTransportRejectsApproachThroughTheFuture() {
        client.close();
        assertEquals("CANCELLED", rejected(approach(1), answer("IDLE", "{\"IDLE\":1,\"APPROACH_CHILD_1\":0}")).category());
        assertNull(sent.get());
    }
}
