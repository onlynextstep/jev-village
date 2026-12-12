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

/** Tests the actual HTTP boundary; no Minecraft world or remote API credentials. */
class JevPublicWorkHttpClientTest {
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
                "local-public-work-test", JevHttpClient.MODEL, Duration.ofSeconds(2));
    }
    @AfterEach void cleanup() { client.close(); server.stop(0); executor.shutdownNow(); }

    private static VillagerPublicWorkObservation offer(Action action) {
        return new VillagerPublicWorkObservation(UUID.randomUUID(), 73, 18, 20, action,
                0, 6, 1, true, action == Action.STORE ? 4 : 0, Set.of(Action.IDLE, action));
    }
    private static String answer(Action action, Action proposed) { return answer(action,proposed,4); }
    private static String answer(Action action, Action proposed,int maximum) {
        var root=JsonParser.parseString("{\"model\":\"jev-1.13.0\",\"answers\":{\"action\":{\"type\":\"choice\",\"choice\":\""
                + action + "\",\"confidence\":0.8,\"probabilities\":{\"IDLE\":" + (action == Action.IDLE ? 1 : 0)
                + ",\"" + proposed + "\":" + (action == Action.IDLE ? 0 : 1)
                + "}}},\"usage\":{\"input_tokens\":31,\"output_tokens\":9}}").getAsJsonObject();
        if(proposed==Action.STORE){
            var amount=new JsonObject();amount.addProperty("type","choice");amount.addProperty("choice","UNITS_1");amount.addProperty("confidence",0.8);
            var probabilities=new JsonObject();for(int units=1;units<=maximum;units++)probabilities.addProperty("UNITS_"+units,units==1?1:0);
            amount.add("probabilities",probabilities);root.getAsJsonObject("answers").add("amount_STORE",amount);
        }
        return root.toString();
    }

    @Test void storeChoosesDonationAmountIndependentlyOfPermissionInTheSameHttp() throws Exception {
        var observation=new VillagerPublicWorkObservation(UUID.randomUUID(),73,20,20,Action.STORE,
                3,0,0,false,5,Set.of(Action.IDLE,Action.STORE),"minecraft:beetroot",8,8);
        String amounts="\"UNITS_1\":0.1,\"UNITS_2\":0.4,\"UNITS_3\":0.2,\"UNITS_4\":0.2,\"UNITS_5\":0.1";
        for(var selected:List.of(Action.STORE,Action.IDLE)) {
            String action=selected==Action.STORE?"\"STORE\":0.6,\"IDLE\":0.4":"\"STORE\":0.4,\"IDLE\":0.6";
            response.set("{\"model\":\"jev-1.13.0\",\"answers\":{\"action\":{\"type\":\"choice\",\"choice\":\""+selected+"\",\"confidence\":0.2,\"probabilities\":{"+action+"}},\"amount_STORE\":{\"type\":\"choice\",\"choice\":\"UNITS_2\",\"confidence\":0.25,\"probabilities\":{"+amounts+"}}},\"usage\":{\"input_tokens\":31,\"output_tokens\":9}}");
            var answer=client.evaluate((VillagerSnapshot)observation).get(3,TimeUnit.SECONDS);
            assertEquals(selected,answer.action());assertEquals(.2,answer.confidence());
            assertEquals("UNITS_2",answer.storeAmount().choice());assertEquals(.25,answer.storeAmount().confidence());
            assertEquals(Map.of("UNITS_1",.1,"UNITS_2",.4,"UNITS_3",.2,"UNITS_4",.2,"UNITS_5",.1),answer.storeAmount().probabilities());
            assertEquals(31,answer.inputTokens());assertEquals(9,answer.outputTokens());
            var wire=JsonParser.parseString(sent.get()).getAsJsonObject();
            assertEquals("villager-public-store-amount-v1",wire.getAsJsonObject("state").get("schema").getAsString());
            var questions=wire.getAsJsonObject("questions");assertEquals(Set.of("action","amount_STORE"),questions.keySet());
            assertEquals(Set.of("IDLE","STORE"),questions.getAsJsonObject("action").getAsJsonObject("criteria").keySet());
            var choices=questions.getAsJsonObject("amount_STORE").getAsJsonObject("criteria");
            assertEquals(Set.of("UNITS_1","UNITS_2","UNITS_3","UNITS_4","UNITS_5"),choices.keySet());
            assertTrue(choices.get("UNITS_2").getAsString().contains("6 currently usable meal portions")); // 8 current usable portions minus 2 donated.
        }
        String valid=response.get().replace("\"choice\":\"IDLE\"","\"choice\":\"STORE\"")
                .replace("\"STORE\":0.4,\"IDLE\":0.6","\"STORE\":0.6,\"IDLE\":0.4");
        response.set(valid.replace("\"choice\":\"UNITS_2\"","\"choice\":\"UNITS_6\""));
        assertThrows(ExecutionException.class,()->client.evaluate((VillagerSnapshot)observation).get(3,TimeUnit.SECONDS));
        var missing=JsonParser.parseString(valid).getAsJsonObject();missing.getAsJsonObject("answers").remove("amount_STORE");response.set(missing.toString());
        assertThrows(ExecutionException.class,()->client.evaluate((VillagerSnapshot)observation).get(3,TimeUnit.SECONDS));
    }

    @Test void actualDropPlantingOfferUsesEachRealCropWithoutDemandingPrivateSeed() throws Exception {
        var types = dev.zyzy.jev.city.CityRegistryState.CropType.values();
        var produce = List.of("carrot", "potato", "beetroot", "wheat");
        var planting = List.of("carrot", "potato", "beetroot_seeds", "wheat_seeds");
        for (int i = 0; i < types.length; i++) {
            var offer = VillagerPublicWorkObservation.harvest(UUID.randomUUID(), 73, 18, 20, 3,
                    0, false, 0, new VillagerPublicWorkObservation.CropWork(types[i], 0, 0));
            for (var choice : List.of(Action.FARM, Action.IDLE)) {
                response.set(answer(choice, Action.FARM));
                assertEquals(choice, client.evaluate((VillagerSnapshot)offer).get(3, TimeUnit.SECONDS).action());
                var request = JsonParser.parseString(sent.get()).getAsJsonObject();
                var state = request.getAsJsonObject("state");
                var work = state.getAsJsonObject("crop_work");
                assertEquals(types[i].id(), work.get("crop").getAsString());
                assertEquals("minecraft:" + produce.get(i), work.get("produce_item").getAsString());
                assertEquals("minecraft:" + planting.get(i), work.get("planting_item").getAsString());
                assertEquals("actual_harvest_drops", work.get("planting_source").getAsString());
                assertEquals(1, work.get("planting_units").getAsInt());
                assertEquals(0, work.get("carried_produce_items").getAsInt());
                assertEquals(0, work.get("carried_planting_items").getAsInt());
                assertTrue(work.get("gross_yield").isJsonNull());
                assertTrue(work.get("net_yield").isJsonNull());
                assertTrue(state.get("food_item").isJsonNull());
                assertEquals(0, state.get("personal_food_portions").getAsInt());
                var criteria = request.getAsJsonObject("questions").getAsJsonObject("action").getAsJsonObject("criteria");
                assertEquals(Set.of("FARM", "IDLE"), criteria.keySet());
                assertTrue(criteria.get("FARM").getAsString().contains("not authorize STORE"));
                assertFalse(criteria.get("FARM").getAsString().contains("One carried carrot is needed"));
            }
        }
    }

    @Test void pendingPersonalHarvestExplainsUsableFoodWithoutPredictingYieldOrChangingChoice() throws Exception {
        for (var crop : dev.zyzy.jev.city.CityRegistryState.CropType.values()) {
            var observation = VillagerPublicWorkObservation.harvest(UUID.randomUUID(), 73, 18, 20, 3,
                    0, true, 0, new VillagerPublicWorkObservation.CropWork(crop, 0, 0));
            for (var selected : List.of(Action.IDLE, Action.FARM)) {
                response.set(answer(selected, Action.FARM).replace("\"confidence\":0.8", "\"confidence\":0.16"));
                var result = client.evaluate((VillagerSnapshot) observation).get(3, TimeUnit.SECONDS);
                assertEquals(selected, result.action());
                assertEquals(0.16, result.confidence());
                assertEquals(Map.of(Action.IDLE, selected == Action.IDLE ? 1.0 : 0.0,
                        Action.FARM, selected == Action.FARM ? 1.0 : 0.0), result.probabilities());
                var state = JsonParser.parseString(sent.get()).getAsJsonObject().getAsJsonObject("state");
                assertEquals("villager-public-work-v3", state.get("schema").getAsString());
                assertEquals(1, state.get("meal_portions_due_now").getAsInt());
                assertEquals(0, state.get("personal_food_portions").getAsInt());
                assertTrue(state.get("offered_units").isJsonNull());
                assertTrue(state.get("transferable_units").isJsonNull());
                assertTrue(state.get("meal_rules").getAsString().contains("already due"));
                var work = state.getAsJsonObject("crop_work");
                assertEquals("worker_inventory", work.get("net_destination").getAsString());
                String use = work.get("food_use").getAsString();
                if (crop == dev.zyzy.jev.city.CityRegistryState.CropType.WHEAT) {
                    assertTrue(use.contains("3 wheat"));
                    assertTrue(use.contains("separate BAKE"));
                } else assertTrue(use.contains("one meal portion"));
                if (crop == dev.zyzy.jev.city.CityRegistryState.CropType.CARROT
                        || crop == dev.zyzy.jev.city.CityRegistryState.CropType.POTATO)
                    assertTrue(use.contains("private planting reserve"));
                if (crop == dev.zyzy.jev.city.CityRegistryState.CropType.BEETROOT)
                    assertTrue(use.contains("seeds are not food"));
            }
        }
    }

    @Test void storeExplainsVoluntaryDonationAndAlreadyProtectedMealWithoutPromisingReturn() throws Exception {
        response.set(answer(Action.IDLE, Action.STORE));
        var result = client.evaluate((VillagerSnapshot) offer(Action.STORE)).get(3, TimeUnit.SECONDS);
        assertEquals(Action.IDLE, result.action());
        var root = JsonParser.parseString(sent.get()).getAsJsonObject();
        var state = root.getAsJsonObject("state");
        assertEquals(1, state.get("meal_portions_due_now").getAsInt());
        assertEquals(5, state.get("personal_food_portions").getAsInt());
        assertEquals(4, state.get("transferable_units").getAsInt());
        String terms = root.getAsJsonObject("questions").getAsJsonObject("action")
                .getAsJsonObject("criteria").get("STORE").getAsString()
                +state.getAsJsonObject("execution_checks").get("STORE").getAsString();
        assertTrue(terms.contains("donation"));
        assertTrue(terms.contains("no wage or guaranteed repayment"));
        assertTrue(terms.contains("do not subtract that meal again"));
        assertTrue(terms.contains("does not itself feed another resident"));
    }

    @Test void nonCarrotStoreAndFetchKeepPreciseFoodFactsThroughActualWire() throws Exception {
        for (String item : List.of("minecraft:potato", "minecraft:beetroot", "minecraft:bread")) {
            int seed = item.equals("minecraft:potato") ? 1 : 0;
            var store = new VillagerPublicWorkObservation(UUID.randomUUID(), 73, 18, 20, Action.STORE,
                    3, 1, seed, true, 2, Set.of(Action.IDLE, Action.STORE), item, 3, 2);
            response.set(answer(Action.STORE, Action.STORE,2));
            assertEquals(Action.STORE, client.evaluate((VillagerSnapshot)store).get(3, TimeUnit.SECONDS).action());
            var state = JsonParser.parseString(sent.get()).getAsJsonObject().getAsJsonObject("state");
            assertEquals(item, state.get("food_item").getAsString());
            assertEquals(1, state.get("personal_carrots").getAsInt());
            assertEquals(3, state.get("personal_food_portions").getAsInt());
            assertEquals(2, state.get("transferable_units").getAsInt());
            assertEquals(seed, state.get("planting_reserve").getAsInt());
            var food = new VillagerFoodObservation(UUID.randomUUID(), UUID.randomUUID(), 74, 20, 20,
                    3, seed + 1, 0, item, 5);
            response.set(answer(Action.FETCH_FOOD, Action.FETCH_FOOD));
            assertEquals(Action.FETCH_FOOD, client.evaluate((VillagerSnapshot)food).get(3, TimeUnit.SECONDS).action());
            state = JsonParser.parseString(sent.get()).getAsJsonObject().getAsJsonObject("state");
            assertEquals(item, state.get("food_item").getAsString());
            assertEquals(seed + 1, state.get("needed_food_items").getAsInt());
            assertEquals(5, state.get("visible_registered_food_items").getAsInt());
            assertEquals(0, state.get("needed_carrots").getAsInt());
            assertEquals(0, state.get("visible_registered_carrots").getAsInt());
            response.set(answer(Action.IDLE, Action.STORE,2));
            assertEquals(Action.IDLE, client.evaluate((VillagerSnapshot)store).get(3, TimeUnit.SECONDS).action());
            response.set(answer(Action.IDLE, Action.FETCH_FOOD));
            assertEquals(Action.IDLE, client.evaluate((VillagerSnapshot)food).get(3, TimeUnit.SECONDS).action());
        }
    }

    @Test void concreteFarmAndStoreCanEachBeAcceptedOrDeclinedThroughActualWire() throws Exception {
        for (Action proposed : List.of(Action.FARM, Action.STORE)) {
            for (Action decision : List.of(Action.IDLE, proposed)) {
                response.set(answer(decision, proposed));
                var result = client.evaluate((VillagerSnapshot) offer(proposed)).get(3, TimeUnit.SECONDS);
                assertEquals(decision, result.action());
                assertEquals(31, result.inputTokens()); assertEquals(9, result.outputTokens());
            }
        }
    }

    @Test void actualOfferWireContainsOnlyPersonalFactsAndConcreteTerms() throws Exception {
        for (Action proposed : List.of(Action.FARM, Action.STORE)) {
            var observation = offer(proposed);
            response.set(answer(proposed, proposed));
            client.evaluate((VillagerSnapshot) observation).get(3, TimeUnit.SECONDS);
            var root = JsonParser.parseString(sent.get()).getAsJsonObject();
            var state = root.getAsJsonObject("state");
            assertEquals(Set.of("schema", "health_ratio", "proposed_action", "site_distance",
                    "personal_carrots", "food_item", "personal_food_portions", "transferable_units",
                    "planting_reserve", "current_meal_pending", "meal_portions_due_now", "hunger","meal_rules",
                    "offered_units", "allowed_actions", "heard_chief_request", "personal_food_plan", "execution_checks"), state.keySet());
            assertEquals(proposed==Action.STORE?"villager-public-store-amount-v1":"villager-public-work-v3", state.get("schema").getAsString());
            assertEquals(proposed.name(), state.get("proposed_action").getAsString());
            assertEquals(0.9, state.get("health_ratio").getAsDouble(), 0.000001);
            assertEquals(0, state.get("site_distance").getAsDouble());
            assertEquals(6, state.get("personal_carrots").getAsInt());
            assertEquals("minecraft:carrot", state.get("food_item").getAsString());
            assertEquals(5, state.get("personal_food_portions").getAsInt());
            assertEquals(proposed == Action.FARM ? 0 : 4, state.get("transferable_units").getAsInt());
            assertEquals(1, state.get("planting_reserve").getAsInt());
            assertTrue(state.get("current_meal_pending").getAsBoolean());
            assertEquals(proposed == Action.FARM ? 0 : 4, state.get("offered_units").getAsInt());
            assertEquals(Set.of("IDLE", proposed.name()),
                    root.getAsJsonObject("questions").getAsJsonObject("action").getAsJsonObject("criteria").keySet());
            assertFalse(sent.get().contains(observation.entityId().toString()));
            assertFalse(sent.get().contains("local-public-work-test"));
            assertFalse(state.has("tick")); assertFalse(state.has("public_reserve"));
            assertTrue(sent.get().getBytes(StandardCharsets.UTF_8).length <= 8192);
        }
    }

    @Test void otherActionsAndMissingProbabilityBranchesCannotAuthorizeConcreteOffer() {
        for (Action offered : List.of(Action.FARM, Action.STORE)) {
            Action other = offered == Action.FARM ? Action.STORE : Action.FARM;
            for (String body : List.of(answer(other, offered), answer(Action.FETCH_FOOD, offered),
                    answer(offered, offered).replace("\"IDLE\":0,", ""))) {
                response.set(body);
                var failure = assertThrows(ExecutionException.class,
                        () -> client.evaluate((VillagerSnapshot) offer(offered)).get(3, TimeUnit.SECONDS));
                assertInstanceOf(JevFailure.class, failure.getCause());
                assertEquals("PROTOCOL", ((JevFailure) failure.getCause()).category());
            }
        }
    }

    @Test void validObservationCopiesActionsAndProtectsPersonalReserves() {
        var mutable = EnumSet.of(Action.IDLE, Action.STORE);
        var observation = new VillagerPublicWorkObservation(UUID.randomUUID(), 0, 20, 20, Action.STORE,
                0, 3, 1, true, 1, mutable);
        mutable.clear();
        assertEquals(Set.of(Action.IDLE, Action.STORE), observation.allowedActions());
        assertThrows(UnsupportedOperationException.class, () -> observation.allowedActions().clear());
        assertEquals(Action.IDLE, observation.currentAction());
        assertThrows(IllegalArgumentException.class, () -> new VillagerPublicWorkObservation(UUID.randomUUID(), 0,
                20, 20, Action.STORE, 0, 3, 1, true, 2, Set.of(Action.IDLE, Action.STORE)));
        assertThrows(IllegalArgumentException.class, () -> new VillagerPublicWorkObservation(UUID.randomUUID(), 0,
                20, 20, Action.FARM, 0, 0, 1, false, 0, Set.of(Action.IDLE, Action.FARM)));
        assertThrows(IllegalArgumentException.class, () -> new VillagerPublicWorkObservation(UUID.randomUUID(), 0,
                20, 20, Action.FARM, 0, 1, 1, false, 1, Set.of(Action.IDLE, Action.FARM)));
        assertThrows(IllegalArgumentException.class, () -> new VillagerPublicWorkObservation(UUID.randomUUID(), 0,
                20, 20, Action.WORK, 0, 1, 1, false, 0, Set.of(Action.IDLE, Action.WORK)));
        assertThrows(IllegalArgumentException.class, () -> new VillagerPublicWorkObservation(UUID.randomUUID(), 0,
                20, 20, Action.STORE, 0, 1, 0, true, 2, Set.of(Action.IDLE, Action.STORE), "minecraft:bread", 2, 2));
        assertThrows(IllegalArgumentException.class, () -> new VillagerPublicWorkObservation(UUID.randomUUID(), 0,
                20, 20, Action.STORE, 0, 1, 0, false, 2, Set.of(Action.IDLE, Action.STORE), "minecraft:bread", 3, 1));
        assertThrows(IllegalArgumentException.class, () -> new VillagerPublicWorkObservation(UUID.randomUUID(), 0,
                20, 20, Action.STORE, 0, 1, 1, false, 1, Set.of(Action.IDLE, Action.STORE), "minecraft:bread", 3, 2));
        assertThrows(IllegalArgumentException.class, () -> new VillagerPublicWorkObservation(UUID.randomUUID(), 0,
                20, 20, Action.STORE, 0, 1, 0, false, 1, Set.of(Action.IDLE, Action.STORE), "minecraft:wheat", 3, 2));
    }

    @Test void malformedPhysicalObservationsAndExpandedActionsAreRejected() {
        for (double distance : new double[]{-1, Double.NaN, Double.POSITIVE_INFINITY})
            assertThrows(IllegalArgumentException.class, () -> new VillagerPublicWorkObservation(UUID.randomUUID(), 0,
                    20, 20, Action.FARM, distance, 1, 1, false, 0, Set.of(Action.IDLE, Action.FARM)));
        assertThrows(IllegalArgumentException.class, () -> new VillagerPublicWorkObservation(UUID.randomUUID(), -1,
                20, 20, Action.FARM, 0, 1, 1, false, 0, Set.of(Action.IDLE, Action.FARM)));
        assertThrows(IllegalArgumentException.class, () -> new VillagerPublicWorkObservation(UUID.randomUUID(), 0,
                0, 20, Action.FARM, 0, 1, 1, false, 0, Set.of(Action.IDLE, Action.FARM)));
        assertThrows(IllegalArgumentException.class, () -> new VillagerPublicWorkObservation(UUID.randomUUID(), 0,
                21, 20, Action.FARM, 0, 1, 1, false, 0, Set.of(Action.IDLE, Action.FARM)));
        assertThrows(IllegalArgumentException.class, () -> new VillagerPublicWorkObservation(UUID.randomUUID(), 0,
                20, 20, Action.STORE, 0, 512, 0, false, 17, Set.of(Action.IDLE, Action.STORE)));
        assertThrows(IllegalArgumentException.class, () -> new VillagerPublicWorkObservation(UUID.randomUUID(), 0,
                20, 20, Action.FARM, 0, 1, 1, false, 0, Set.of(Action.IDLE, Action.FARM, Action.STORE)));
    }

    @Test void closedClientDeclinesNewWorkThroughFutureWithoutSending() {
        client.close(); response.set(answer(Action.IDLE, Action.FARM));
        var failure = assertThrows(ExecutionException.class,
                () -> client.evaluate((VillagerSnapshot) offer(Action.FARM)).get(3, TimeUnit.SECONDS));
        assertEquals("CANCELLED", ((JevFailure) failure.getCause()).category());
        assertNull(sent.get());
    }
}
