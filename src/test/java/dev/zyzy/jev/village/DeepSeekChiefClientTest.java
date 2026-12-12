package dev.zyzy.jev.village;

import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class DeepSeekChiefClientTest {
    @Test void failureClassificationUsesTypesAndNeverExceptionMessages() {
        var spoof = new IllegalArgumentException("chief-http-401 secret-key response-body") {
            @Override public String getMessage() { throw new AssertionError("untrusted message read"); }
        };
        assertEquals(DeepSeekChiefClient.FailureClass.UNKNOWN, DeepSeekChiefClient.failureClass(spoof));
        assertEquals("chief-unknown", DeepSeekChiefClient.failureCode(spoof));
        var connect = new java.net.ConnectException("private host");
        connect.initCause(new java.net.UnknownHostException("private hostname"));
        assertEquals(DeepSeekChiefClient.FailureClass.DNS,
                DeepSeekChiefClient.failureClass(new java.util.concurrent.CompletionException(connect)));
        assertEquals(DeepSeekChiefClient.FailureClass.DNS,
                DeepSeekChiefClient.failureClass(new java.nio.channels.UnresolvedAddressException()));
        assertEquals(DeepSeekChiefClient.FailureClass.CONNECTION,
                DeepSeekChiefClient.failureClass(new java.net.ConnectException("secret")));
        assertEquals(DeepSeekChiefClient.FailureClass.NETWORK,
                DeepSeekChiefClient.failureClass(new java.io.IOException("private transport detail")));
        assertEquals(DeepSeekChiefClient.FailureClass.TLS,
                DeepSeekChiefClient.failureClass(new javax.net.ssl.SSLHandshakeException("private certificate")));
        assertEquals(DeepSeekChiefClient.FailureClass.CANCELLED,
                DeepSeekChiefClient.failureClass(new java.util.concurrent.CancellationException("private reason")));
        assertEquals(DeepSeekChiefClient.FailureClass.NONE, DeepSeekChiefClient.failureClass(null));
        assertEquals("none", DeepSeekChiefClient.failureCode(null));
    }

    @Test void connectionRequestAndOuterDeadlineTimeoutsRemainDistinct() {
        assertEquals(DeepSeekChiefClient.FailureClass.CONNECT_TIMEOUT,
                DeepSeekChiefClient.failureClass(new java.net.http.HttpConnectTimeoutException("private")));
        assertEquals(DeepSeekChiefClient.FailureClass.REQUEST_TIMEOUT,
                DeepSeekChiefClient.failureClass(new java.net.http.HttpTimeoutException("private")));
        assertEquals(DeepSeekChiefClient.FailureClass.REQUEST_DEADLINE,
                DeepSeekChiefClient.failureClass(new java.util.concurrent.ExecutionException(
                        new java.util.concurrent.TimeoutException("private"))));
    }

    @Test void diagnosticTraversalIsBoundedAndCycleSafe() {
        Throwable deep = DeepSeekChiefClient.httpFailure(401);
        for (int i = 0; i < 16; i++) deep = new RuntimeException(deep);
        assertEquals(DeepSeekChiefClient.FailureClass.UNKNOWN, DeepSeekChiefClient.failureClass(deep));
        assertEquals("chief-unknown", DeepSeekChiefClient.failureCode(deep));
        RuntimeException first = new RuntimeException(), second = new RuntimeException();
        first.initCause(second); second.initCause(first);
        assertEquals(DeepSeekChiefClient.FailureClass.UNKNOWN, DeepSeekChiefClient.failureClass(first));
        assertEquals("chief-unknown", DeepSeekChiefClient.failureCode(first));
    }

    @Test void actualHttpFailureReturnsOnlyTypedStatusAndCategory() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            exchange.getRequestBody().readAllBytes();
            String path = exchange.getRequestURI().getPath();
            byte[] body = (path.equals("/oversized") ? "secret-key".repeat(2000)
                    : "private upstream response: secret-key").getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(path.equals("/http") ? 503 : 200, body.length);
            try (var stream = exchange.getResponseBody()) { stream.write(body); }
        });
        server.start();
        try {
            String[] paths = {"/http", "/oversized", "/protocol"};
            var categories = new DeepSeekChiefClient.FailureClass[]{DeepSeekChiefClient.FailureClass.HTTP_SERVER,
                    DeepSeekChiefClient.FailureClass.RESPONSE_OVERSIZED, DeepSeekChiefClient.FailureClass.PROTOCOL_ENVELOPE};
            String[] codes = {"chief-http-503", "chief-response-oversized", "chief-protocol-envelope"};
            for (int i = 0; i < paths.length; i++) {
                var client = new DeepSeekChiefClient(URI.create("http://127.0.0.1:" + server.getAddress().getPort()
                        + paths[i]), "fixture-secret");
                var error = assertThrows(java.util.concurrent.ExecutionException.class,
                        () -> client.decide(snapshot()).get(5, TimeUnit.SECONDS));
                assertEquals(categories[i], DeepSeekChiefClient.failureClass(error));
                assertEquals(codes[i], DeepSeekChiefClient.failureCode(error));
                assertFalse(DeepSeekChiefClient.failureCode(error).contains("secret"));
            }
        } finally { server.stop(0); }
    }

    @Test void typedHttpAndMalformedEnvelopeCannotImpersonateValidWait() {
        assertEquals(DeepSeekChiefClient.FailureClass.HTTP_AUTH,
                DeepSeekChiefClient.failureClass(DeepSeekChiefClient.httpFailure(401)));
        assertEquals("chief-http-403", DeepSeekChiefClient.failureCode(DeepSeekChiefClient.httpFailure(403)));
        for (int code : new int[]{400, 404, 422})
            assertEquals(DeepSeekChiefClient.FailureClass.HTTP_CONFIG,
                    DeepSeekChiefClient.failureClass(DeepSeekChiefClient.httpFailure(code)));
        assertEquals(DeepSeekChiefClient.FailureClass.HTTP_RATE_LIMIT,
                DeepSeekChiefClient.failureClass(DeepSeekChiefClient.httpFailure(429)));
        var invalid = assertThrows(IllegalArgumentException.class,
                () -> DeepSeekChiefClient.parse("private invalid response", 0));
        assertEquals(DeepSeekChiefClient.FailureClass.PROTOCOL_ENVELOPE, DeepSeekChiefClient.failureClass(invalid));
        assertEquals("chief-protocol-envelope", DeepSeekChiefClient.failureCode(invalid));
        String proposal = "{\"action\":\"WAIT\",\"reason\":\"Nothing justified\"}";
        String body = "{\"model\":\"deepseek-flash\",\"choices\":[{\"finish_reason\":\"stop\","
                + "\"message\":{\"content\":" + new com.google.gson.Gson().toJson(proposal) + "}}]}";
        assertEquals(ChiefAnswer.Action.WAIT, DeepSeekChiefClient.parse(body, 0).action());
        assertEquals(DeepSeekChiefClient.FailureClass.NONE, DeepSeekChiefClient.failureClass(null));
    }

    private static ChiefSnapshot snapshot() {
        return new ChiefSnapshot(1200, List.of(
                new ChiefSnapshot.Worker("w0", "farmer", 8, 1f),
                new ChiefSnapshot.Worker("w1", "librarian", 12, 0.8f)));
    }

    @Test void requestContainsOnlyAnonymousBoundedCandidates() {
        String json = DeepSeekChiefClient.requestJson(snapshot());
        var root = JsonParser.parseString(json).getAsJsonObject();
        assertEquals("deepseek-flash", root.get("model").getAsString());
        assertEquals("json_object", root.getAsJsonObject("response_format").get("type").getAsString());
        assertTrue(json.contains("w0"));
        assertFalse(json.contains("UUID"));
        assertFalse(json.contains("DEEPSEEK_API_KEY"));
    }

    @Test void responseMustChooseOneOfferedWorkerAndFinishNormally() {
        String body = """
                {"model":"deepseek-flash","choices":[{"finish_reason":"stop",
                  "message":{"content":"{\\"action\\":\\"WORK\\",\\"worker\\":\\"w1\\",\\"reason\\":\\"Valid work site\\"}"}}],
                  "usage":{"prompt_tokens":64,"completion_tokens":11}}
                """;
        ChiefAnswer answer = DeepSeekChiefClient.parse(body, 2);
        assertEquals(ChiefAnswer.Action.WORK, answer.action());
        assertEquals(1, answer.workerIndex());
        assertEquals("Valid work site", answer.reason());
        assertEquals(64, answer.promptTokens());
        assertThrows(IllegalArgumentException.class, () -> DeepSeekChiefClient.parse(body, 1));
        assertThrows(IllegalArgumentException.class, () -> DeepSeekChiefClient.parse(
                body.replace("\"finish_reason\":\"stop\"", "\"finish_reason\":\"length\""), 2));
        ChiefAnswer wait = DeepSeekChiefClient.parse(body.replace(
                "{\\\"action\\\":\\\"WORK\\\",\\\"worker\\\":\\\"w1\\\",\\\"reason\\\":\\\"Valid work site\\\"}",
                "{\\\"action\\\":\\\"WAIT\\\",\\\"reason\\\":\\\"No safe task\\\"}"), 2);
        assertEquals(ChiefAnswer.Action.WAIT, wait.action());
        assertEquals(-1, wait.workerIndex());
        assertThrows(IllegalArgumentException.class, () -> DeepSeekChiefClient.parse(
                body.replace(",\\\"reason\\\":\\\"Valid work site\\\"", ""), 2));
        assertThrows(IllegalArgumentException.class, () -> DeepSeekChiefClient.parse(
                body.replace("Valid work site", ""), 2));
        assertThrows(IllegalArgumentException.class, () -> DeepSeekChiefClient.parse(
                body.replace("Valid work site", "x".repeat(121)), 2));
        assertThrows(IllegalArgumentException.class, () -> new ChiefAnswer(
                ChiefAnswer.Action.WORK, 0, "first line\nsecond line", "deepseek-flash", 1, 1));
    }

    @Test void storageChoiceRequiresAnOfferedStorageAlias() {
        ChiefSnapshot storage = new ChiefSnapshot(10000, List.of(), List.of(
                new ChiefSnapshot.StoreWorker("s0", "wheat", 6, 5)));
        String request = DeepSeekChiefClient.requestJson(storage);
        assertTrue(request.contains("store_candidates"));
        assertTrue(request.contains("wheat"));
        assertFalse(request.contains("BlockPos"));
        String proposal = "{\"action\":\"STORE\",\"worker\":\"s0\",\"reason\":\"Food needs storage\"}";
        String body = "{\"model\":\"deepseek-flash\",\"choices\":[{\"finish_reason\":\"stop\","
                + "\"message\":{\"content\":" + new com.google.gson.Gson().toJson(proposal) + "}}]}";
        ChiefAnswer answer = DeepSeekChiefClient.parse(body, 0, 1);
        assertEquals(ChiefAnswer.Action.STORE, answer.action());
        assertEquals(0, answer.workerIndex());
        assertThrows(IllegalArgumentException.class, () -> DeepSeekChiefClient.parse(body, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> DeepSeekChiefClient.parse(
                body.replace("s0", "w0"), 0, 1));
    }

    @Test void farmChoiceRequiresARegisteredFarmAlias() {
        ChiefSnapshot farms = new ChiefSnapshot(3000, List.of(), List.of(), List.of(
                new ChiefSnapshot.FarmWorker("f0", "wheat", 12)));
        String request = DeepSeekChiefClient.requestJson(farms);
        assertTrue(request.contains("farm_candidates"));
        assertTrue(request.contains("f0"));
        assertFalse(request.contains("205,"));
        String proposal = "{\"action\":\"FARM\",\"worker\":\"f0\",\"reason\":\"Crop is mature\"}";
        String body = "{\"model\":\"deepseek-flash\",\"choices\":[{\"finish_reason\":\"stop\","
                + "\"message\":{\"content\":" + new com.google.gson.Gson().toJson(proposal) + "}}]}";
        ChiefAnswer answer = DeepSeekChiefClient.parse(body, 0, 0, 1);
        assertEquals(ChiefAnswer.Action.FARM, answer.action());
        assertThrows(IllegalArgumentException.class, () -> DeepSeekChiefClient.parse(body, 0, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> DeepSeekChiefClient.parse(
                body.replace("f0", "s0"), 0, 0, 1));
    }

    @Test void buildChoiceRequiresAFundedRegisteredBlueprintAlias() {
        ChiefSnapshot builds = new ChiefSnapshot(3000, List.of(), List.of(), List.of(), List.of(
                new ChiefSnapshot.BuildWorker("b0", "cobblestone_wall_3", 3, 12)));
        String request = DeepSeekChiefClient.requestJson(builds);
        assertTrue(request.contains("build_candidates"));
        assertTrue(request.contains("cobblestone_wall_3"));
        assertFalse(request.contains("205,"));
        String proposal = "{\"action\":\"BUILD\",\"worker\":\"b0\",\"reason\":\"Blueprint is funded\"}";
        String body = "{\"model\":\"deepseek-flash\",\"choices\":[{\"finish_reason\":\"stop\","
                + "\"message\":{\"content\":" + new com.google.gson.Gson().toJson(proposal) + "}}]}";
        ChiefAnswer answer = DeepSeekChiefClient.parse(body, 0, 0, 0, 1);
        assertEquals(ChiefAnswer.Action.BUILD, answer.action());
        assertThrows(IllegalArgumentException.class, () -> DeepSeekChiefClient.parse(body, 0, 0, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> DeepSeekChiefClient.parse(
                body.replace("b0", "f0"), 0, 0, 0, 1));
    }

    @Test void tradeChoiceRequiresAnOptedInVanillaOfferAlias() {
        ChiefSnapshot trades = new ChiefSnapshot(3000, List.of(), List.of(), List.of(), List.of(),
                List.of(new ChiefSnapshot.TradeWorker("t0", "wheat", 20, "emerald", 1, 40, 5)));
        String request = DeepSeekChiefClient.requestJson(trades);
        assertTrue(request.contains("trade_candidates"));
        assertTrue(request.contains("registered_stock"));
        assertFalse(request.contains("player_uuid"));
        String proposal = "{\"action\":\"TRADE\",\"worker\":\"t0\",\"reason\":\"Player requested trade\"}";
        String body = "{\"model\":\"deepseek-flash\",\"choices\":[{\"finish_reason\":\"stop\","
                + "\"message\":{\"content\":" + new com.google.gson.Gson().toJson(proposal) + "}}]}";
        ChiefAnswer answer = DeepSeekChiefClient.parse(body, 0, 0, 0, 0, 1);
        assertEquals(ChiefAnswer.Action.TRADE, answer.action());
        assertThrows(IllegalArgumentException.class, () -> DeepSeekChiefClient.parse(body, 0, 0, 0, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> DeepSeekChiefClient.parse(
                body.replace("t0", "b0"), 0, 0, 0, 0, 1));
        assertThrows(IllegalArgumentException.class, () -> new ChiefSnapshot.TradeWorker(
                "t0", "wheat", 20, "emerald", 1, 19, 5));
        ChiefSnapshot complex = new ChiefSnapshot(3000, List.of(), List.of(), List.of(), List.of(),
                List.of(new ChiefSnapshot.TradeWorker("t0", "wheat", 22, "carrot", 5,
                        "emerald", 1, 40, 10, 5)));
        String complexRequest = DeepSeekChiefClient.requestJson(complex);
        String tradeState = com.google.gson.JsonParser.parseString(complexRequest).getAsJsonObject()
                .getAsJsonArray("messages").get(1).getAsJsonObject().get("content").getAsString();
        assertTrue(tradeState.contains("\"buy_count\":22"));
        assertTrue(tradeState.contains("\"second_buy_item\":\"carrot\""));
        assertTrue(tradeState.contains("\"second_buy_count\":5"));
        assertTrue(tradeState.contains("\"second_registered_stock\":10"));
        assertThrows(IllegalArgumentException.class, () -> new ChiefSnapshot.TradeWorker(
                "t0", "wheat", 22, "carrot", 5, "emerald", 1, 40, 4, 5));
    }

    @Test void asyncTransportSendsBearerAndParsesResponse() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var auth = new AtomicReference<String>();
        server.createContext("/chat/completions", exchange -> {
            auth.set(exchange.getRequestHeaders().getFirst("Authorization"));
            byte[] response = ("{\"model\":\"deepseek-flash\",\"choices\":[{\"finish_reason\":\"stop\","
                    + "\"message\":{\"content\":\"{\\\"action\\\":\\\"WORK\\\",\\\"worker\\\":\\\"w0\\\",\\\"reason\\\":\\\"Valid work site\\\"}\"}}],"
                    + "\"usage\":{\"prompt_tokens\":7,\"completion_tokens\":3}}").getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, response.length);
            try (var stream = exchange.getResponseBody()) { stream.write(response); }
        });
        server.start();
        try {
            var client = new DeepSeekChiefClient(
                    URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/chat/completions"),
                    "fixture-secret");
            ChiefAnswer answer = client.decide(snapshot()).get(5, TimeUnit.SECONDS);
            assertEquals(ChiefAnswer.Action.WORK, answer.action());
            assertEquals(0, answer.workerIndex());
            assertEquals("Bearer fixture-secret", auth.get());
        } finally { server.stop(0); }
    }

    @Test void requestTimesOutWithoutAReply() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var release = new CountDownLatch(1);
        server.createContext("/chat/completions", exchange -> {
            try {
                exchange.getRequestBody().readAllBytes();
                release.await(15, TimeUnit.SECONDS);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            } finally { exchange.close(); }
        });
        server.start();
        try {
            var client = new DeepSeekChiefClient(
                    URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/chat/completions"),
                    "fixture-secret");
            var error = assertThrows(java.util.concurrent.ExecutionException.class,
                    () -> client.decide(snapshot()).get(12, TimeUnit.SECONDS));
            assertTrue(java.util.Set.of(DeepSeekChiefClient.FailureClass.REQUEST_TIMEOUT,
                    DeepSeekChiefClient.FailureClass.REQUEST_DEADLINE).contains(DeepSeekChiefClient.failureClass(error)));
        } finally {
            release.countDown();
            server.stop(0);
        }
    }
}
