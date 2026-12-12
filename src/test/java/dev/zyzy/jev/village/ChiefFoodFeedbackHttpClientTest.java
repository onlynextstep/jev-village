package dev.zyzy.jev.village;

import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;
import dev.zyzy.jev.ai.Action;
import dev.zyzy.jev.city.CityFoodDemand;
import dev.zyzy.jev.city.CityFoodWorkFeedback;
import org.junit.jupiter.api.Test;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.jupiter.api.Assertions.*;

class ChiefFoodFeedbackHttpClientTest {
    @Test void sameResidentAndPublicPlanRemainRecognizableWhenCandidateAliasChanges() throws Exception {
        var sent=new AtomicReference<String>();
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/",exchange->{
            sent.set(new String(exchange.getRequestBody().readAllBytes(),StandardCharsets.UTF_8));
            byte[] reply="{\"model\":\"deepseek-flash\",\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":\"{\\\"action\\\":\\\"WAIT\\\",\\\"reason\\\":\\\"Resident may decline\\\"}\"}}],\"usage\":{\"prompt_tokens\":10,\"completion_tokens\":5}}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200,reply.length);try(var out=exchange.getResponseBody()){out.write(reply);}
        });
        server.start();
        try {
            var city=UUID.randomUUID();var actor=UUID.randomUUID();
            String resident=CityFoodWorkFeedback.residentAlias(city,actor);
            assertEquals(resident,CityFoodWorkFeedback.residentAlias(city,actor));
            assertNotEquals(resident,CityFoodWorkFeedback.residentAlias(UUID.randomUUID(),actor));
            var feedback=new CityFoodWorkFeedback();feedback.bind(city,UUID.randomUUID(),0);
            feedback.record(90,Action.FARM,CityFoodWorkFeedback.Status.DECLINED,"declined",resident);
            for(String alias:List.of("f0","f1")) {
                var farm=ChiefSnapshot.FarmWorker.cityHarvest(alias,dev.zyzy.jev.city.CityRegistryState.CropType.WHEAT,2);
                var snapshot=new ChiefSnapshot(100,List.of(),List.of(),List.of(farm),List.of(),List.of(),
                        new CityFoodDemand(3,1,0,0,2,false),1,List.of(),List.of(),feedback.recent(100),
                        List.of(new ChiefSnapshot.FoodParticipant(alias,resident,"REST",2)));
                var client=new DeepSeekChiefClient(URI.create("http://127.0.0.1:"+server.getAddress().getPort()),"fixture-only");
                assertEquals(ChiefAnswer.Action.WAIT,client.decide(snapshot).get(5,TimeUnit.SECONDS).action());
                var state=JsonParser.parseString(JsonParser.parseString(sent.get()).getAsJsonObject().getAsJsonArray("messages")
                        .get(1).getAsJsonObject().get("content").getAsString()).getAsJsonObject();
                var participant=state.getAsJsonArray("food_participants").get(0).getAsJsonObject();
                assertEquals(alias,participant.get("candidate").getAsString());
                assertEquals(resident,participant.get("resident").getAsString());
                assertEquals("REST",participant.get("goal").getAsString());assertEquals(2,participant.get("revision").getAsLong());
                assertEquals(resident,state.getAsJsonObject("public_work_feedback").getAsJsonArray("recent")
                        .get(0).getAsJsonObject().get("resident").getAsString());
                assertFalse(sent.get().contains(actor.toString()));assertFalse(sent.get().contains(city.toString()));
            }
        } finally {server.stop(0);}
    }

    @Test void actualCancelledOfferReachesNextChiefChoiceWithoutPretendingFoodWasDelivered() throws Exception {
        var sent=new AtomicReference<String>();
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/",exchange->{
            sent.set(new String(exchange.getRequestBody().readAllBytes(),StandardCharsets.UTF_8));
            byte[] reply="{\"model\":\"deepseek-flash\",\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":\"{\\\"action\\\":\\\"WAIT\\\",\\\"reason\\\":\\\"Independent choice\\\"}\"}}],\"usage\":{\"prompt_tokens\":10,\"completion_tokens\":5}}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200,reply.length);try(var out=exchange.getResponseBody()){out.write(reply);}
        });
        server.start();
        try {
            var cancelled=new CityFoodWorkFeedback.Entry(90,Action.FARM,
                    CityFoodWorkFeedback.Status.CANCELLED,"reply-low-confidence");
            var demand=new CityFoodDemand(3,1,0,0,2,false,0,0,0,1);
            var snapshot=new ChiefSnapshot(100,List.of(),List.of(),List.of(),List.of(),List.of(),
                    demand,1,List.of(),List.of(),List.of(cancelled));
            var client=new DeepSeekChiefClient(URI.create("http://127.0.0.1:"+server.getAddress().getPort()),"fixture-only");
            assertEquals(ChiefAnswer.Action.WAIT,client.decide(snapshot).get(5,TimeUnit.SECONDS).action());
            var root=JsonParser.parseString(sent.get()).getAsJsonObject();
            var state=JsonParser.parseString(root.getAsJsonArray("messages").get(1).getAsJsonObject().get("content").getAsString()).getAsJsonObject();
            var history=state.getAsJsonObject("public_work_feedback");
            assertEquals("this-boot-not-complete-history",history.get("scope").getAsString());
            var event=history.getAsJsonArray("recent").get(0).getAsJsonObject();
            assertEquals("FARM",event.get("action").getAsString());
            assertEquals("CANCELLED",event.get("status").getAsString());
            assertEquals("reply-low-confidence",event.get("diagnostic").getAsString());
            assertEquals(10,event.get("age_ticks").getAsLong());
            assertTrue(event.get("resident").isJsonNull());
            assertTrue(state.getAsJsonArray("food_participants").isEmpty());
            assertFalse(event.has("worker"));assertFalse(event.has("uuid"));
            var food=state.getAsJsonObject("food_demand");
            assertEquals(1,food.get("observed_pooled_meal_gap").getAsInt());
            assertTrue(food.get("effective_reserve").isJsonNull());
            assertTrue(food.get("warning").isJsonNull());assertTrue(food.get("target").isJsonNull());
            assertTrue(root.getAsJsonArray("messages").get(0).getAsJsonObject().get("content").getAsString().contains("proposal is not completed work"));
        } finally {server.stop(0);}
    }
}
