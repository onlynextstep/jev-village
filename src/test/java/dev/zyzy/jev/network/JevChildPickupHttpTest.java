package dev.zyzy.jev.network;

import com.google.gson.*;
import com.sun.net.httpserver.*;
import dev.zyzy.jev.ai.*;
import org.junit.jupiter.api.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.jupiter.api.Assertions.*;

/** Actual local HTTP transport; never a remote inference or Minecraft execution claim. */
class JevChildPickupHttpTest {
    private HttpServer server;
    private ExecutorService executor;
    private JevHttpClient client;
    private final AtomicReference<HttpHandler> handler = new AtomicReference<>();
    private final AtomicReference<String> request = new AtomicReference<>();
    private static final UUID ENTITY = UUID.randomUUID(), CITY = UUID.randomUUID();

    @BeforeEach void setup() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        executor = Executors.newVirtualThreadPerTaskExecutor(); server.setExecutor(executor);
        server.createContext("/", exchange -> {
            request.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            handler.get().handle(exchange);
        }); server.start();
        client = new JevHttpClient(URI.create("http://127.0.0.1:" + server.getAddress().getPort()),
                "child-local-test-secret", JevHttpClient.MODEL, Duration.ofMillis(500));
        reply(answer("IDLE", "{\"IDLE\":1}"));
    }
    @AfterEach void close() { client.close(); server.stop(0); executor.shutdownNow(); }
    private void reply(String body) { handler.set(exchange -> {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8); exchange.sendResponseHeaders(200, bytes.length);
        try (var out = exchange.getResponseBody()) { out.write(bytes); }
    }); }
    private static String answer(String choice, String probabilities) {
        return "{\"model\":\"jev-1.13.0\",\"answers\":{\"action\":{\"type\":\"choice\",\"choice\":\""
                + choice + "\",\"confidence\":0.8,\"probabilities\":" + probabilities
                + "}},\"usage\":{\"input_tokens\":123,\"output_tokens\":11}}";
    }
    private static VillagerChildPickupObservation observation(int size) {
        var candidates = new ArrayList<VillagerChildPickupObservation.Candidate>();
        for (int slot = 1; slot <= size; slot++)
            candidates.add(new VillagerChildPickupObservation.Candidate(slot, "minecraft:carrot", slot * 7, slot - 0.5));
        return new VillagerChildPickupObservation(ENTITY, CITY, 424242, 17, 20, 0, 2, candidates);
    }
    private JevFailure failed(VillagerSnapshot observation) {
        ExecutionException error = assertThrows(ExecutionException.class,
                () -> client.evaluate(observation).get(3, TimeUnit.SECONDS));
        assertInstanceOf(JevFailure.class, error.getCause());
        assertFalse(error.getCause().toString().contains("child-local-test-secret"));
        return (JevFailure) error.getCause();
    }

    @Test void snapshotDispatchPreservesModelSlotTwoRatherThanNearestSlotOne() throws Exception {
        VillagerSnapshot report = observation(3);
        reply(answer("PICKUP_CHILD_2", "{\"IDLE\":0.1,\"PICKUP_CHILD_1\":0.1,\"PICKUP_CHILD_2\":0.7,\"PICKUP_CHILD_3\":0.1}"));
        var result = client.evaluate(report).get(3, TimeUnit.SECONDS);
        assertEquals(Action.PICKUP_CHILD_2, result.action());
        assertEquals(2, VillagerChildPickupObservation.slotForAction(result.action()));
        assertEquals(report.allowedActions(), result.probabilities().keySet());
        assertEquals(123, result.inputTokens()); assertEquals(11, result.outputTokens());
        var state = JsonParser.parseString(request.get()).getAsJsonObject().getAsJsonObject("state");
        assertEquals(JevHttpClient.VILLAGER_CHILD_PICKUP_QUESTION_VERSION, state.get("schema").getAsString());
        var rows = state.getAsJsonArray("candidates");
        for (int i = 0; i < 3; i++) {
            assertEquals(i + 1, rows.get(i).getAsJsonObject().get("slot").getAsInt());
            assertEquals((i + 1) * 7, rows.get(i).getAsJsonObject().get("count").getAsInt());
            assertEquals(i + 0.5, rows.get(i).getAsJsonObject().get("distance").getAsDouble());
        }
    }

    @Test void wireContainsOnlyAnonymousBoundedFactsAndOfferedActions() {
        String raw = client.requestJson(observation(4));
        var root = JsonParser.parseString(raw).getAsJsonObject(); var state = root.getAsJsonObject("state");
        assertEquals(Set.of("model", "state", "questions"), root.keySet());
        assertEquals(Set.of("schema", "health_ratio", "carried_carrots", "needed_carrots", "candidates", "allowed_actions"), state.keySet());
        for (var row : state.getAsJsonArray("candidates"))
            assertEquals(Set.of("slot", "item_id", "count", "distance"), row.getAsJsonObject().keySet());
        assertEquals(5, state.getAsJsonArray("allowed_actions").size());
        assertEquals(Set.of("IDLE", "PICKUP_CHILD_1", "PICKUP_CHILD_2", "PICKUP_CHILD_3", "PICKUP_CHILD_4"),
                root.getAsJsonObject("questions").getAsJsonObject("action").getAsJsonObject("criteria").keySet());
        assertFalse(raw.contains(ENTITY.toString())); assertFalse(raw.contains(CITY.toString()));
        assertFalse(raw.contains("424242")); assertFalse(raw.contains("headHash"));
        assertFalse(raw.contains("incarnation")); assertFalse(raw.contains("coordinates\":"));
        assertTrue(raw.getBytes(StandardCharsets.UTF_8).length <= 8192);
    }

    @Test void idleIsAnExplicitSuccessfulModelDecisionNotAutomaticPickup() throws Exception {
        reply(answer("IDLE", "{\"IDLE\":0.9,\"PICKUP_CHILD_1\":0.1}"));
        var result = client.evaluate((VillagerSnapshot) observation(1)).get(3, TimeUnit.SECONDS);
        assertEquals(Action.IDLE, result.action());
        assertEquals(0, VillagerChildPickupObservation.slotForAction(result.action()));
    }

    @Test void missingSlotWrongFamilyAndSubstitutedProbabilityKeysAreRejected() {
        var report = observation(1);
        for (String body : List.of(
                answer("PICKUP_CHILD_2", "{\"IDLE\":0.1,\"PICKUP_CHILD_1\":0.9}"),
                answer("FETCH_FOOD", "{\"IDLE\":0.1,\"PICKUP_CHILD_1\":0.9}"),
                answer("PICKUP_CHILD_1", "{\"IDLE\":0.1,\"PICKUP_CHILD_2\":0.9}"),
                answer("PICKUP_CHILD_1", "{\"PICKUP_CHILD_1\":1}"),
                answer("PICKUP_CHILD_1", "{\"IDLE\":0.1,\"PICKUP_CHILD_1\":0.9,\"PICKUP_CHILD_4\":0}"))) {
            reply(body); assertEquals("PROTOCOL", failed(report).category());
        }
    }

    @Test void childReplyRetainsStrictProbabilityModelAndJsonContract() {
        String valid = answer("PICKUP_CHILD_1", "{\"IDLE\":0.1,\"PICKUP_CHILD_1\":0.9}");
        for (String body : List.of("null", "{}", valid + "{}", valid.replace("jev-1.13.0", "other"),
                valid.replace("0.8", "\"0.8\""), valid.replace("0.8", "1.1"),
                valid.replace("0.9", "0.7"), valid.replace("0.9", "-0.1"),
                valid.replace("\"IDLE\":0.1", "\"IDLE\":0.1,\"IDLE\":0.1"),
                valid.replace("123", "1.5"), valid.replace("\"choice\",", "\"command\","))) {
            reply(body); assertEquals("PROTOCOL", failed(observation(1)).category());
        }
    }

    @Test void newSnapshotDoesNotChangeFoodOrRoutineDispatch() throws Exception {
        VillagerSnapshot food = new VillagerFoodObservation(ENTITY, CITY, 4, 20, 20, 1, 1, 2);
        reply(answer("FETCH_FOOD", "{\"IDLE\":0.1,\"FETCH_FOOD\":0.9}"));
        assertEquals(Action.FETCH_FOOD, client.evaluate(food).get(3, TimeUnit.SECONDS).action());
        assertEquals("villager-food-v1", JsonParser.parseString(request.get()).getAsJsonObject()
                .getAsJsonObject("state").get("schema").getAsString());
        VillagerSnapshot routine = new VillagerRoutineObservation(ENTITY, 4, 20, 20,
                Action.IDLE, Action.WORK, 5, Set.of(Action.IDLE, Action.WORK));
        reply(answer("WORK", "{\"IDLE\":0.1,\"WORK\":0.9}"));
        assertEquals(Action.WORK, client.evaluate(routine).get(3, TimeUnit.SECONDS).action());
        assertEquals(JevHttpClient.VILLAGER_ROUTINE_QUESTION_VERSION, JsonParser.parseString(request.get()).getAsJsonObject()
                .getAsJsonObject("state").get("schema").getAsString());
    }

    @Test void childTransportKeepsBodyDeadlineAndCloseFailureRatherThanSelecting() throws Exception {
        handler.set(exchange -> {
            exchange.sendResponseHeaders(200, 0); exchange.getResponseBody().write('{'); exchange.getResponseBody().flush();
            try { Thread.sleep(2000); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            exchange.close();
        });
        long started = System.nanoTime();
        assertEquals("TIMEOUT", failed(observation(1)).category());
        assertTrue(Duration.ofNanos(System.nanoTime() - started).toMillis() < 1500);
        client.close(); assertEquals("CANCELLED", failed(observation(1)).category());
    }
}
