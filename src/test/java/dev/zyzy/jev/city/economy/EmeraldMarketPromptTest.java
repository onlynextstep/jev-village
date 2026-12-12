package dev.zyzy.jev.city.economy;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;
import dev.zyzy.jev.network.JevHttpClient;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class EmeraldMarketPromptTest {
    @Test void maximumProductionChoicesFitActualHttpEnvelopeAndKeepIntegerTerms() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldMarketPromptChecks",
                "maximumProductionChoicesFitActualHttpEnvelopeAndKeepIntegerTerms");
    }
}

/** Production criteria and instruction fields; actual loopback HTTP, never the paid provider. */
class EmeraldMarketPromptChecks {
    static void initializeRegistries() { SharedConstants.createGameVersion(); Bootstrap.initialize(); }

    void maximumProductionChoicesFitActualHttpEnvelopeAndKeepIntegerTerms() throws Exception {
        var city = new UUID(1, 2);
        var economy = new EmeraldEconomyState();
        for (int index = 0; index < 8; index++) {
            economy.traded(city, 200000L + index, 64, 128);
            economy.recordFeedback(city, 200100L + index, 64, 128, "SELLER_DECLINE");
        }
        var own = new LinkedHashMap<String, Object>();
        own.put("schema", "emerald-carrot-market-v2");
        // Eight real inventory stacks can carry these 512 carrots, with no extra fictitious cash.
        own.put("walletEmeralds", 0); own.put("carrots", 512); own.put("mealPending", false);
        own.put("profession", "minecraft:farmer"); own.put("carrotsPerMeal", 1); own.put("plantingReserve", 1);
        own.put("recentLocalTrades", economy.marketHistory(city));
        own.put("recentPublicQuoteResponses", economy.marketFeedback(city));
        own.put("futureIncomeForecast", "unknown");
        assertEquals(8, economy.marketHistory(city).size()); assertEquals(8, economy.marketFeedback(city).size());

        var lot = EmeraldMarketService.lotChoices(512, 2);
        var priceOne = EmeraldMarketService.priceChoices(1);
        var priceSixtyFour = EmeraldMarketService.priceChoices(64);
        assertEquals(128, lot.size()); assertFalse(lot.containsKey("LOT_2_65"));
        assertTrue(lot.get("LOT_2_64").contains("448"), "selling 64 from 512 leaves 448 carrots");
        assertEquals(128, priceOne.size()); assertEquals(priceOne.keySet(), priceSixtyFour.keySet());
        assertTrue(priceOne.containsKey("PRICE_1")); assertTrue(priceOne.containsKey("PRICE_128"));
        assertTrue(priceOne.get("PRICE_1").contains("1.000"));
        assertTrue(priceSixtyFour.get("PRICE_1").contains("0.016"));
        assertTrue(priceSixtyFour.get("PRICE_128").contains("2.000"));

        var lotState = new LinkedHashMap<>(own); lotState.put("role", "seller-lot");
        lotState.put("visibleBuyers", List.of(
                Map.of("label", "buyer_1", "profession", "minecraft:leatherworker", "privateResources", "unknown"),
                Map.of("label", "buyer_2", "profession", "minecraft:leatherworker", "privateResources", "unknown")));
        var priceOneState = new LinkedHashMap<>(own); priceOneState.put("role", "seller-price"); priceOneState.put("batchCarrots", 1);
        var priceSixtyFourState = new LinkedHashMap<>(own); priceSixtyFourState.put("role", "seller-price"); priceSixtyFourState.put("batchCarrots", 64);

        var capture = new AtomicReference<byte[]>(); var selected = new AtomicReference<String>();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var executor = Executors.newVirtualThreadPerTaskExecutor(); server.setExecutor(executor);
        server.createContext("/", exchange -> {
            byte[] bytes = exchange.getRequestBody().readAllBytes(); capture.set(bytes);
            var incoming = JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8)).getAsJsonObject();
            var probabilities = new JsonObject();
            for (String key : incoming.getAsJsonObject("questions").getAsJsonObject("action").getAsJsonObject("criteria").keySet())
                probabilities.addProperty(key, key.equals(selected.get()) ? 1 : 0);
            var answer = new JsonObject(); answer.addProperty("type", "choice"); answer.addProperty("choice", selected.get());
            answer.addProperty("confidence", 1); answer.add("probabilities", probabilities);
            var answers = new JsonObject(); answers.add("action", answer);
            var usage = new JsonObject(); usage.addProperty("input_tokens", 1); usage.addProperty("output_tokens", 1);
            var response = new JsonObject(); response.addProperty("model", JevHttpClient.MODEL); response.add("answers", answers); response.add("usage", usage);
            byte[] reply = response.toString().getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, reply.length);
            try (var output = exchange.getResponseBody()) { output.write(reply); }
        });
        server.start();
        try (var client = new JevHttpClient(URI.create("http://127.0.0.1:" + server.getAddress().getPort()),
                "local-market-envelope-fixture", JevHttpClient.MODEL, Duration.ofSeconds(2))) {
            var states = List.of(lotState, priceOneState, priceSixtyFourState);
            var criteria = List.of(lot, priceOne, priceSixtyFour);
            var instructions = List.of(instructions("LOT_INSTRUCTIONS"), instructions("PRICE_INSTRUCTIONS"), instructions("PRICE_INSTRUCTIONS"));
            var choices = List.of("LOT_2_64", "PRICE_128", "PRICE_1");
            var observedSizes = new ArrayList<Integer>();
            for (int index = 0; index < states.size(); index++) {
                selected.set(choices.get(index)); capture.set(null);
                var answer = client.evaluateChoice(states.get(index), criteria.get(index), instructions.get(index)).get(3, TimeUnit.SECONDS);
                assertEquals(choices.get(index), answer.choice());
                byte[] body = capture.get(); assertNotNull(body, "must capture a real HTTP POST");
                assertTrue(body.length <= 8192, "actual request exceeds 8 KiB: " + body.length); observedSizes.add(body.length);
                var root = JsonParser.parseString(new String(body, StandardCharsets.UTF_8)).getAsJsonObject();
                assertEquals(criteria.get(index).keySet(), root.getAsJsonObject("questions").getAsJsonObject("action").getAsJsonObject("criteria").keySet());
                assertEquals(instructions.get(index), root.getAsJsonObject("questions").getAsJsonObject("action").get("instructions").getAsString());
                assertFalse(root.toString().contains("local-market-envelope-fixture"));
            }
            assertEquals(3, observedSizes.size());
        } finally { server.stop(0); executor.shutdownNow(); }
    }

    private static String instructions(String name) throws ReflectiveOperationException {
        var field = EmeraldMarketService.class.getDeclaredField(name); field.setAccessible(true);
        return (String)field.get(null);
    }
}
