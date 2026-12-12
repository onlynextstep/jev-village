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

class JevHttpClientTest {
    @Test void nonSuccessHttpStatusHasADiagnosticWithoutRetainingSecretBody() throws Exception {
        reply(402, "{\"error\":\"local-test-secret\"}");
        JevFailure failure = failed();
        assertEquals("PROTOCOL", failure.category());
        assertEquals("http-status", failure.diagnostic());
        assertFalse(failure.usageKnown());
        assertNull(failure.getCause());
        assertEquals(402, failure.responseInfo().status());
        assertEquals(JevFailure.MediaType.MISSING, failure.responseInfo().mediaType());
        assertEquals(29, failure.responseInfo().receivedBytes());
    }

    @Test void rejectedAnswerKeepsUsageInFailedSchedulerResultAndNormalLedgerReload(
            @org.junit.jupiter.api.io.TempDir java.nio.file.Path directory) throws Exception {
        reply(200, VALID.replace("jev-1.13.0", "unexpected-model"));
        JevFailure failure = failed();
        assertEquals("model-mismatch", failure.diagnostic());
        assertEquals(200, failure.responseInfo().status());
        assertTrue(failure.usageKnown());
        var scheduler = new JevScheduler("rejected-usage", 0);
        scheduler.register(UUID.randomUUID()); scheduler.setEnabled(true);
        var dispatch = scheduler.poll(0, 0).orElseThrow();
        assertTrue(scheduler.complete(dispatch, failure.outcome(), 1));
        assertFalse(scheduler.complete(dispatch, failure.outcome(), 2));
        assertEquals(0, scheduler.snapshot().succeeded());
        assertEquals(1, scheduler.snapshot().failed());
        assertEquals(420, scheduler.snapshot().inputTokens());
        assertEquals(49, scheduler.snapshot().outputTokens());
        var path = directory.resolve("usage.log");
        var ledger = new ApiRunLedger(path, 0, "test", true);
        try {
            ledger.ready().get(3, TimeUnit.SECONDS);
            ledger.intent(true).get(3, TimeUnit.SECONDS);
            ledger.reserve(1).get(3, TimeUnit.SECONDS);
            ledger.usage(1, failure.inputTokens(), failure.outputTokens()).get(3, TimeUnit.SECONDS);
        } finally { ledger.close(); ledger.closed().get(3, TimeUnit.SECONDS); }
        var reopened = new ApiRunLedger(path, 0, "test", true);
        try {
            var saved = reopened.ready().get(3, TimeUnit.SECONDS);
            assertEquals(1, saved.usageKnown()); assertEquals(1, saved.total());
            assertEquals(420, saved.inputTokens()); assertEquals(49, saved.outputTokens());
        } finally { reopened.close(); reopened.closed().get(3, TimeUnit.SECONDS); }
    }

    @Test void zeroProviderUsageIsKnownButMissingUsageRemainsUnknown() throws Exception {
        reply(200, VALID.replace("\"action\":", "\"wrong-answer\":").replace("420", "0").replace("49", "0"));
        JevFailure zero = failed();
        assertTrue(zero.usageKnown()); assertEquals(0, zero.inputTokens());
        assertEquals("response-shape", zero.diagnostic());
        reply(200, "{\"model\":\"jev-1.13.0\",\"answers\":{}}");
        JevFailure unknown = failed();
        assertFalse(unknown.usageKnown()); assertEquals("response-shape", unknown.diagnostic());
    }

    @Test void nonSuccessJsonMayStillReportTrustedUsageWithoutAnAcceptedAnswer() throws Exception {
        reply(402, VALID);
        JevFailure failure = failed();
        assertEquals("http-status", failure.diagnostic());
        assertEquals(JevScheduler.Failure.INVALID_RESPONSE, failure.outcome().failure());
        assertTrue(failure.usageKnown());
        assertEquals(420, failure.inputTokens()); assertEquals(49, failure.outputTokens());
        assertEquals(402, failure.responseInfo().status());
    }

    @Test void arbitraryMediaHeaderAndBodyNeverSurviveTheFailureSummary() throws Exception {
        reply(200, "local-test-secret"); HttpHandler response = handler.get();
        handler.set(exchange -> {
            exchange.getResponseHeaders().set("Content-Type", "application/local-test-secret; token=local-test-secret");
            response.handle(exchange);
        });
        JevFailure failure = failed();
        assertEquals("invalid-json", failure.diagnostic());
        assertEquals(JevFailure.MediaType.OTHER, failure.responseInfo().mediaType());
        assertFalse(failure.responseInfo().toString().contains("local-test-secret"));
        assertNull(failure.getCause());
    }

    @Test void invalidSnapshotStillFailsThroughFuture() {
        Observation invalid = new Observation(UUID.randomUUID(), 1, Float.NaN, 20,
                null, Double.POSITIVE_INFINITY, false, Action.IDLE);
        ExecutionException failure = assertThrows(ExecutionException.class,
                () -> client.evaluate(invalid).get(3, TimeUnit.SECONDS));
        assertInstanceOf(JevFailure.class, failure.getCause());
    }
    @Test void villagerChoiceIsSeparateAndAnonymous() throws Exception {
        UUID id = UUID.randomUUID();
        VillagerObservation observation = new VillagerObservation(id, 42, 18, 20,
                true, false, true, 12.5, Action.FLEE, Set.of(Action.FLEE, Action.GO_HOME));
        JsonObject request = JsonParser.parseString(client.requestJson(observation)).getAsJsonObject();
        JsonObject state = request.getAsJsonObject("state");
        assertEquals(JevHttpClient.VILLAGER_QUESTION_VERSION, state.get("schema").getAsString());
        assertEquals(Set.of("FLEE", "GO_HOME"), request.getAsJsonObject("questions")
                .getAsJsonObject("action").getAsJsonObject("criteria").keySet());
        assertFalse(request.toString().contains(id.toString()));
        assertFalse(request.toString().contains("pillager"));
        reply(200, """
                {"model":"jev-1.13.0","answers":{"action":{"type":"choice","choice":"GO_HOME",
                "confidence":0.86,"probabilities":{"FLEE":0.1,"GO_HOME":0.9}}},
                "usage":{"input_tokens":100,"output_tokens":8}}
                """);
        JevAnswer answer = client.evaluate(observation).get(3, TimeUnit.SECONDS);
        assertEquals(Action.GO_HOME, answer.action());
        assertEquals(100, answer.inputTokens());
    }

    @Test void invalidVillagerDangerSnapshotDoesNotDisableOtherResidents() throws Exception {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        var scheduler = new JevScheduler("villager-danger", 0);
        scheduler.register(first);
        scheduler.register(second);
        scheduler.setEnabled(true);
        var rejected = scheduler.poll(0, 0).orElseThrow();
        var noDanger = new VillagerObservation(first, 0, 20, 20,
                false, false, false, Double.NaN, Action.FLEE, Set.of(Action.FLEE));
        var httpCalls = new java.util.concurrent.atomic.AtomicInteger();
        reply(200, tacticalAnswer("FLEE", "{\"FLEE\":1}"));
        var respond = handler.get();
        handler.set(exchange -> {
            httpCalls.incrementAndGet();
            respond.handle(exchange);
        });

        var invalid = assertThrows(ExecutionException.class,
                () -> client.evaluate(noDanger).get(3, TimeUnit.SECONDS));
        var failure = assertInstanceOf(JevFailure.class, invalid.getCause());
        assertEquals(0, httpCalls.get());
        assertTrue(scheduler.complete(rejected, failure.outcome(), 1));
        assertNull(scheduler.snapshot().disabledReason(), "One local observation must not disable the shared lane");
        assertEquals("villager-danger-missing", failure.diagnostic());

        var dispatched = scheduler.poll(JevScheduler.SECOND, 20).orElseThrow();
        assertEquals(second, dispatched.entityId());
        var danger = new VillagerObservation(second, 20, 18, 20,
                true, false, false, Double.NaN, Action.FLEE, Set.of(Action.FLEE));
        var answer = client.evaluate(danger).get(3, TimeUnit.SECONDS);
        assertEquals(Action.FLEE, answer.action());
        assertEquals(1, httpCalls.get());
    }

    @Test void villagerRoutineChoiceHasSeparateSchemaAndRejectsDangerAction() throws Exception {
        UUID id = UUID.randomUUID();
        VillagerSnapshot observation = new VillagerRoutineObservation(id, 44, 20, 20,
                Action.WORK, Action.WORK, 20, Set.of(Action.IDLE, Action.WORK));
        JsonObject request = JsonParser.parseString(client.requestJson((VillagerRoutineObservation) observation)).getAsJsonObject();
        assertEquals(JevHttpClient.VILLAGER_ROUTINE_QUESTION_VERSION,
                request.getAsJsonObject("state").get("schema").getAsString());
        assertEquals(Set.of("IDLE", "WORK"), request.getAsJsonObject("questions")
                .getAsJsonObject("action").getAsJsonObject("criteria").keySet());
        assertFalse(request.toString().contains(id.toString()));
        reply(200, tacticalAnswer("FLEE", "{\"IDLE\":0.1,\"WORK\":0.9}"));
        ExecutionException rejected = assertThrows(ExecutionException.class,
                () -> client.evaluate(observation).get(3, TimeUnit.SECONDS));
        assertInstanceOf(JevFailure.class, rejected.getCause());
        reply(200, tacticalAnswer("WORK", "{\"IDLE\":0.1,\"WORK\":0.9}"));
        assertEquals(Action.WORK, client.evaluate(observation).get(3, TimeUnit.SECONDS).action());
    }
    @Test void foodChoiceIsBoundedAnonymousAndDispatchedBySnapshot() throws Exception {
        UUID id=UUID.randomUUID(), city=UUID.randomUUID();
        VillagerSnapshot food=new VillagerFoodObservation(id,city,42,20,20,11,1,5);
        JsonObject request=JsonParser.parseString(client.requestJson((VillagerFoodObservation)food)).getAsJsonObject();
        assertEquals("villager-food-v1",request.getAsJsonObject("state").get("schema").getAsString());
        assertEquals(Set.of("IDLE","FETCH_FOOD"),request.getAsJsonObject("questions")
            .getAsJsonObject("action").getAsJsonObject("criteria").keySet());
        assertFalse(request.toString().contains(id.toString()));
        assertFalse(request.toString().contains(city.toString()));
        reply(200,tacticalAnswer("FETCH_FOOD","{\"IDLE\":0.1,\"FETCH_FOOD\":0.9}"));
        assertEquals(Action.FETCH_FOOD,client.evaluate(food).get(3,TimeUnit.SECONDS).action());
        reply(200,tacticalAnswer("WORK","{\"IDLE\":0.1,\"FETCH_FOOD\":0.9}"));
        assertThrows(ExecutionException.class,()->client.evaluate(food).get(3,TimeUnit.SECONDS));
    }
    @Test void foodObservationRejectsUnboundedOrInvalidReports() {
        UUID id=UUID.randomUUID(),city=UUID.randomUUID();
        assertThrows(IllegalArgumentException.class,()->new VillagerFoodObservation(id,city,0,20,20,17,1,5));
        assertThrows(IllegalArgumentException.class,()->new VillagerFoodObservation(id,city,0,20,20,1,3,5));
        assertThrows(IllegalArgumentException.class,()->new VillagerFoodObservation(id,city,0,20,20,1,1,0));
        assertThrows(IllegalArgumentException.class,()->new VillagerFoodObservation(id,city,0,Float.NaN,20,1,1,5));
        assertThrows(IllegalArgumentException.class,()->new VillagerFoodObservation(id,city,0,20,20,1,2,0,"minecraft:bread",5));
        assertThrows(IllegalArgumentException.class,()->new VillagerFoodObservation(id,city,0,20,20,1,1,1,"minecraft:potato",5));
        assertThrows(IllegalArgumentException.class,()->new VillagerFoodObservation(id,city,0,20,20,1,1,5,"minecraft:carrot",6));
        assertThrows(IllegalArgumentException.class,()->new VillagerFoodObservation(id,city,0,20,20,1,1,0,"minecraft:poisonous_potato",5));
    }
    @Test void recentAttackStateIsExplicitBooleanWithoutLeakingAttackerIdentity() {
        UUID entityId = UUID.randomUUID(), targetId = UUID.randomUUID();
        for (boolean recent : new boolean[]{false, true}) {
            Observation observation = new Observation(entityId, 100, 24, 24, targetId, 5,
                    true, Action.ATTACK, Action.basicActions(), 0, recent);
            JsonObject request = JsonParser.parseString(client.requestJson(observation)).getAsJsonObject();
            JsonObject state = request.getAsJsonObject("state");
            assertTrue(state.get("recently_attacked").getAsJsonPrimitive().isBoolean());
            assertEquals(recent, state.get("recently_attacked").getAsBoolean());
            assertEquals("pillager-recent-attack-v5", state.get("schema").getAsString());
            JsonObject action = request.getAsJsonObject("questions").getAsJsonObject("action");
            assertEquals(Set.of("IDLE", "CHASE", "ATTACK", "RETREAT"), action.getAsJsonObject("criteria").keySet());
            // Protocol/prompt presence only. Model behavior is tested by the explicit live probe.
            assertTrue(action.get("instructions").getAsString().contains("recently_attacked"));
            assertTrue(action.getAsJsonObject("criteria").get("RETREAT").getAsString().contains("recently_attacked"));
            assertFalse(request.toString().contains(entityId.toString()));
            assertFalse(request.toString().contains(targetId.toString()));
        }
        JsonObject legacy = JsonParser.parseString(client.requestJson(observation())).getAsJsonObject();
        assertFalse(legacy.getAsJsonObject("state").get("recently_attacked").getAsBoolean());
    }
    private HttpServer server;
    private JevHttpClient client;
    private ExecutorService executor;
    private final AtomicReference<HttpHandler> handler = new AtomicReference<>();
    private static final String VALID = """
        {"model":"jev-1.13.0","answers":{"action":{"type":"choice","choice":"RETREAT",
        "confidence":0.86,"probabilities":{"IDLE":0,"CHASE":0.03,"ATTACK":0.07,"RETREAT":0.9}}},
        "usage":{"input_tokens":420,"output_tokens":49},"extra":"ignored"}
        """;
    private static Observation observation() {
        return new Observation(UUID.randomUUID(), 10, 6, 24, null, Double.POSITIVE_INFINITY, false, Action.IDLE);
    }
    @BeforeEach void setup() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        executor = Executors.newVirtualThreadPerTaskExecutor(); server.setExecutor(executor);
        server.createContext("/", exchange -> handler.get().handle(exchange)); server.start();
        client = new JevHttpClient(URI.create("http://127.0.0.1:" + server.getAddress().getPort()),
                "local-test-secret", JevHttpClient.MODEL, Duration.ofMillis(500));
        reply(200, VALID);
    }
    @AfterEach void cleanup() { client.close(); server.stop(0); executor.shutdownNow(); }
    private void reply(int status, String body) {
        handler.set(exchange -> {
            exchange.getRequestBody().readAllBytes();
            exchange.getResponseHeaders().set("Retry-After", "2");
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, bytes.length);
            try (var output = exchange.getResponseBody()) { output.write(bytes); }
        });
    }
    private JevFailure failed() throws Exception {
        return failed(observation());
    }
    private JevFailure failed(Observation observation) throws Exception {
        ExecutionException exception = assertThrows(ExecutionException.class,
                () -> client.evaluate(observation).get(3, TimeUnit.SECONDS));
        assertInstanceOf(JevFailure.class, exception.getCause());
        assertFalse(exception.getCause().toString().contains("local-test-secret"));
        return (JevFailure) exception.getCause();
    }
    private Observation tactical(Set<Action> candidates) {
        return new Observation(UUID.randomUUID(), 10, 24, 24, null, Double.POSITIVE_INFINITY,
                false, Action.IDLE, candidates, 2);
    }
    private String tacticalAnswer(String choice, String probabilities) {
        return "{\"model\":\"jev-1.13.0\",\"answers\":{\"action\":{\"type\":\"choice\",\"choice\":\""
                + choice + "\",\"confidence\":0.8,\"probabilities\":" + probabilities
                + "}},\"usage\":{\"input_tokens\":20,\"output_tokens\":10}}";
    }
    @Test void dynamicCandidatesDetermineWireAndAcceptedProbabilityKeys() throws Exception {
        Set<Action> candidates = Set.of(Action.IDLE, Action.PATROL, Action.REGROUP);
        Observation observation = tactical(candidates);
        JsonObject wire = JsonParser.parseString(client.requestJson(observation)).getAsJsonObject();
        assertEquals(Set.of("IDLE", "PATROL", "REGROUP"), wire.getAsJsonObject("questions")
                .getAsJsonObject("action").getAsJsonObject("criteria").keySet());
        assertEquals(2, wire.getAsJsonObject("state").get("visible_allies").getAsInt());
        Set<String> sent = new HashSet<>();
        wire.getAsJsonObject("state").getAsJsonArray("allowed_actions").forEach(value -> sent.add(value.getAsString()));
        assertEquals(Set.of("IDLE", "PATROL", "REGROUP"), sent);
        reply(200, tacticalAnswer("REGROUP", "{\"IDLE\":0.05,\"PATROL\":0.05,\"REGROUP\":0.9}"));
        JevAnswer answer = client.evaluate(observation).get(3, TimeUnit.SECONDS);
        assertEquals(Action.REGROUP, answer.action()); assertEquals(candidates, answer.probabilities().keySet());
    }
    @Test void rejectsKnownButNotOfferedActionAndProbabilityKeySubstitution() throws Exception {
        Observation observation = tactical(Set.of(Action.IDLE, Action.FLANK_LEFT));
        for (String body : List.of(
                tacticalAnswer("FLANK_RIGHT", "{\"IDLE\":0.1,\"FLANK_LEFT\":0.9}"),
                tacticalAnswer("FLANK_LEFT", "{\"IDLE\":0.1,\"FLANK_RIGHT\":0.9}"),
                tacticalAnswer("FLANK_LEFT", "{\"IDLE\":0.1,\"FLANK_LEFT\":0.9,\"FLANK_RIGHT\":0}"),
                tacticalAnswer("FLANK_LEFT", "{\"FLANK_LEFT\":1}"))) {
            reply(200, body); assertEquals("PROTOCOL", failed(observation).category());
        }
        reply(200, tacticalAnswer("FLANK_LEFT", "{\"IDLE\":0.1,\"FLANK_LEFT\":0.9}"));
        assertEquals(Action.FLANK_LEFT, client.evaluate(observation).get(3, TimeUnit.SECONDS).action());
    }
    @Test void singletonSafeIdleIsAValidCandidateSet() throws Exception {
        reply(200, tacticalAnswer("IDLE", "{\"IDLE\":1}"));
        assertEquals(Map.of(Action.IDLE, 1.0), client.evaluate(tactical(Set.of(Action.IDLE)))
                .get(3, TimeUnit.SECONDS).probabilities());
    }
    @Test void validAnswerAndPrivateBoundedState() throws Exception {
        AtomicReference<String> request = new AtomicReference<>();
        HttpHandler reply = handler.get();
        handler.set(exchange -> {
            assertEquals("Bearer local-test-secret", exchange.getRequestHeaders().getFirst("Authorization"));
            request.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            reply.handle(exchange);
        });
        JevAnswer answer = client.evaluate(observation()).get(3, TimeUnit.SECONDS);
        assertEquals(Action.RETREAT, answer.action()); assertEquals(420, answer.inputTokens());
        assertEquals(49, answer.outputTokens()); assertEquals(0.86, answer.confidence());
        assertThrows(UnsupportedOperationException.class, () -> answer.probabilities().clear());
        JsonObject state = JsonParser.parseString(request.get()).getAsJsonObject().getAsJsonObject("state");
        assertTrue(state.get("target_distance").isJsonNull());
        assertFalse(request.get().contains("entityId")); assertFalse(request.get().contains("Infinity"));
    }
    @Test void allStatusCategoriesAndRetryHeader() throws Exception {
        Map<Integer,String> cases = Map.of(401,"AUTH",403,"AUTH",422,"CONFIG",429,"RATE_LIMIT",529,"OVERLOADED",500,"SERVER",302,"PROTOCOL");
        for (var entry : cases.entrySet()) {
            reply(entry.getKey(), "local-test-secret");
            JevFailure failure = failed(); assertEquals(entry.getValue(), failure.category());
            assertEquals(2000, failure.retryAfterMillis());
            assertEquals(Set.of(429,529,500).contains(entry.getKey()), failure.retryable());
        }
    }
    @Test void rejectsBadSchemasAndNonJsonSyntax() throws Exception {
        for (String body : List.of("{}", "null", VALID.replace("RETREAT\"", "DESTROY\""),
                VALID.replace("\"choice\",", "\"other\","), VALID.replace("0.86", "1.01"),
                VALID.replace("0.86", "\"0.86\""), VALID.replace("0.9", "0.1"),
                VALID.replace("\"IDLE\":0", "\"UNKNOWN\":0"),
                VALID.replace("420", "-1"), VALID.replace("420", "1.1"),
                VALID.replace("jev-1.13.0", "other"), VALID + "{}", VALID.replace("\"model\"", "model"),
                VALID.replace("\"extra\":\"ignored\"", "\"extra\":1,\"extra\":2"),
                "[".repeat(100) + "0" + "]".repeat(100))) {
            reply(200, body); assertEquals("PROTOCOL", failed().category(), body);
        }
    }
    @Test void boundedBody() throws Exception {
        reply(200, "x".repeat(65537)); assertEquals("OVERSIZE", failed().category());
    }
    @Test void rejectsInvalidUtf8EvenInIgnoredMetadata() throws Exception {
        handler.set(exchange -> {
            byte[] prefix = VALID.replace("ignored", "X").getBytes(StandardCharsets.UTF_8);
            for (int index = 0; index < prefix.length; index++) {
                if (prefix[index] == 'X') { prefix[index] = (byte) 0xff; break; }
            }
            exchange.sendResponseHeaders(200, prefix.length);
            try (var output = exchange.getResponseBody()) { output.write(prefix); }
        });
        assertEquals("PROTOCOL", failed().category());
    }
    @Test void deadlineIncludesBodyAfterHeaders() throws Exception {
        handler.set(exchange -> {
            exchange.sendResponseHeaders(200, 0); exchange.getResponseBody().write('{'); exchange.getResponseBody().flush();
            try { Thread.sleep(2000); } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
            exchange.close();
        });
        long before = System.nanoTime(); assertEquals("TIMEOUT", failed().category());
        assertTrue(Duration.ofNanos(System.nanoTime() - before).toMillis() < 1500);
    }
    @Test void cancellationAndCloseRejectFurtherWorkPromptly() throws Exception {
        handler.set(exchange -> {
            try { Thread.sleep(2000); } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
            exchange.close();
        });
        var future = client.evaluate(observation()); assertTrue(future.cancel(true)); assertTrue(future.isCancelled());
        var other = client.evaluate(observation());
        long before = System.nanoTime(); client.close();
        assertTrue(Duration.ofNanos(System.nanoTime() - before).toMillis() < 250);
        assertEquals("CANCELLED", ((JevFailure) assertThrows(ExecutionException.class, other::get).getCause()).category());
        assertEquals("CANCELLED", failed().category());
    }
    @Test void connectionFailureIsSanitizedRetryable() throws Exception {
        server.stop(0); JevFailure failure = failed();
        assertEquals("NETWORK", failure.category()); assertTrue(failure.retryable());
    }
}
