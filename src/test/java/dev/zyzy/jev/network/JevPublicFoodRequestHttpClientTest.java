package dev.zyzy.jev.network;

import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;
import dev.zyzy.jev.ai.*;
import dev.zyzy.jev.city.ResidentFoodPlanState;
import org.junit.jupiter.api.Test;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.jupiter.api.Assertions.*;

class JevPublicFoodRequestHttpClientTest {
    @Test void explicitKnownNoticeReachesOrdinaryHttpAsIndependentGoOrWaitWithCompleteOwnContext() throws Exception {
        var registry=new dev.zyzy.jev.city.CityRegistryState();var actor=UUID.randomUUID();
        var city=registry.create("Contact",new net.minecraft.util.math.BlockPos(0,64,0),32,"plains",false);
        registry.recruit("Contact",actor,city.center());
        var history=java.util.stream.IntStream.range(0,4).mapToObj(i->new ResidentFoodPlanState.Result(i+1,"EAT",String.valueOf((char)0).repeat(200))).toList();
        var own=new LinkedHashMap<String,Object>();
        own.put("ownEmeralds",Long.MAX_VALUE);own.put("personalFoodPortions",512);own.put("plantingReserve",1);own.put("publicCargo",64);
        own.put("pendingMeal",true);own.put("mealsConsumed",90L);own.put("healthHp",9F);own.put("maxHealthHp",20F);
        own.put("materials",Map.of("minecraft:carrot",64,"minecraft:potato",64,"minecraft:beetroot",64,"minecraft:bread",64,"minecraft:wheat",64,"minecraft:wheat_seeds",64,"minecraft:beetroot_seeds",64));
        own.put("hunger",Map.of("pending_eligible_ticks",25200L,"eligible_ticks_until_damage",1200L,"difficulty","HARD"));
        own.put("income",4096L);own.put("expense",2048L);own.put("futureIncomeForecast","unknown");
        var labor=new dev.zyzy.jev.city.economy.EmeraldLaborState();
        for(int i=0;i<10;i++)labor.put(new dev.zyzy.jev.city.economy.EmeraldLaborState.Contract(UUID.randomUUID(),city.id(),UUID.randomUUID(),actor,UUID.randomUUID(),UUID.randomUUID(),
                city.center(),city.center(),64,i,dev.zyzy.jev.city.economy.EmeraldLaborState.Stage.OWED,1,0,"harvested-zero-net",dev.zyzy.jev.village.LaborSnapshot.SeedSource.HARVEST_YIELD));
        own.put("earnedUnpaidPublicWages",labor.ownEarnedWages(city.id(),actor));
        assertNull(VillagerPublicContactObservation.known(registry,actor,100,new ResidentFoodPlanState.View("REST",1,history),own,48));
        registry.publishPublicPoint("Contact",100,true);
        var sent=new AtomicReference<String>();var selected=new AtomicReference<>("GO_PUBLIC_POINT");
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/",exchange->{sent.set(new String(exchange.getRequestBody().readAllBytes(),StandardCharsets.UTF_8));
            var bytes=("{\"model\":\"jev-1.13.0\",\"answers\":{\"action\":{\"type\":\"choice\",\"choice\":\""+selected.get()+"\",\"confidence\":0.2,\"probabilities\":{\"GO_PUBLIC_POINT\":0.5,\"IDLE\":0.5}}},\"usage\":{\"input_tokens\":7,\"output_tokens\":2}}").getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200,bytes.length);try(var out=exchange.getResponseBody()){out.write(bytes);}});server.start();
        try(var client=new JevHttpClient(URI.create("http://127.0.0.1:"+server.getAddress().getPort()),"local-contact",JevHttpClient.MODEL,Duration.ofSeconds(2))){
            for(var goal:List.of("REST","FEED_SELF"))for(var choice:List.of("GO_PUBLIC_POINT","IDLE")){
                selected.set(choice);var observation=VillagerPublicContactObservation.known(registry,actor,101,new ResidentFoodPlanState.View(goal,3,history),own,48);
                var answer=client.evaluate((VillagerSnapshot)observation).get(3,TimeUnit.SECONDS);assertEquals(choice,answer.action().name());
                var root=JsonParser.parseString(sent.get()).getAsJsonObject();var facts=root.getAsJsonObject("state");
                assertEquals("villager-public-contact-v1",facts.get("schema").getAsString());
                assertEquals(Set.of("GO_PUBLIC_POINT","IDLE"),root.getAsJsonObject("questions").getAsJsonObject("action").getAsJsonObject("criteria").keySet());
                assertEquals(goal,facts.getAsJsonObject("personal_food_plan").get("goal").getAsString());
                assertEquals(4,facts.getAsJsonObject("personal_food_plan").getAsJsonArray("recent_results").size());
                assertEquals(history.getFirst().result(),facts.getAsJsonObject("personal_food_plan").getAsJsonArray("recent_results").get(0).getAsJsonObject().get("result").getAsString());
                var point=facts.getAsJsonObject("known_public_point");assertEquals("p0",point.get("id").getAsString());
                assertEquals("membership-address-notice-v1",point.get("source").getAsString());assertEquals(1,point.get("noticeVersion").getAsInt());
                assertEquals(48,point.get("distance").getAsInt());assertFalse(sent.get().contains(actor.toString()));assertFalse(sent.get().contains(city.id().toString()));
                for(var forbidden:List.of("publicCarrots","chiefPosition","residents","coordinates"))assertFalse(sent.get().contains(forbidden));
                assertEquals(512,facts.get("personalFoodPortions").getAsInt());
                var earned=facts.getAsJsonObject("earnedUnpaidPublicWages");assertEquals(640,earned.get("totalEmeralds").getAsInt());
                assertEquals(10,earned.get("contractCount").getAsInt());assertFalse(earned.get("spendable").getAsBoolean());
                assertEquals(8,earned.getAsJsonArray("records").size());assertTrue(earned.getAsJsonArray("records").get(0).getAsJsonObject().get("completionTick").isJsonNull());
                assertEquals(Long.MAX_VALUE,facts.get("ownEmeralds").getAsLong());assertEquals(4096,facts.get("income").getAsInt());
                System.out.println("complete-public-contact-wire bytes="+sent.get().getBytes(StandardCharsets.UTF_8).length);
                assertTrue(sent.get().getBytes(StandardCharsets.UTF_8).length<=32768);
            }
        }finally{server.stop(0);}
    }
    @Test void hungryResidentCanAskOrWaitWithoutConsentingToATradeOrRevealingIdentity() throws Exception {
        var sent=new AtomicReference<String>();var selected=new AtomicReference<>("ASK_PUBLIC");
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/",exchange->{
            sent.set(new String(exchange.getRequestBody().readAllBytes(),StandardCharsets.UTF_8));
            var probabilities=selected.get().equals("ASK_PUBLIC")?"\"ASK_PUBLIC\":0.5,\"SEEK_WORK\":0.3,\"IDLE\":0.2":"\"ASK_PUBLIC\":0.2,\"SEEK_WORK\":0.3,\"IDLE\":0.5";
            var bytes=("{\"model\":\"jev-1.13.0\",\"answers\":{\"action\":{\"type\":\"choice\",\"choice\":\""+selected.get()+"\",\"confidence\":0.15,\"probabilities\":{"+probabilities+"}}},\"usage\":{\"input_tokens\":7,\"output_tokens\":2}}").getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200,bytes.length);try(var out=exchange.getResponseBody()){out.write(bytes);}
        });server.start();
        var actor=UUID.randomUUID();var city=UUID.randomUUID();
        var observation=new VillagerFoodRequestObservation(actor,city,73,
                new ResidentFoodPlanState.View("FEED_SELF",3,List.of()),
                Map.of("ownEmeralds",2,"consumableFoodPortions",0,"publicCarrots",0,"pendingMeal",true));
        try(var client=new JevHttpClient(URI.create("http://127.0.0.1:"+server.getAddress().getPort()),"local-request",JevHttpClient.MODEL,Duration.ofSeconds(2))){
            for(String choice:List.of("ASK_PUBLIC","IDLE")){
                selected.set(choice);var answer=client.evaluate((VillagerSnapshot)observation).get(3,TimeUnit.SECONDS);
                assertEquals(choice,answer.action().name());assertEquals(.15,answer.confidence(),.0001);
                var root=JsonParser.parseString(sent.get()).getAsJsonObject();var state=root.getAsJsonObject("state");
                assertEquals(0,state.get("publicCarrots").getAsInt());assertEquals(2,state.get("ownEmeralds").getAsInt());
                assertEquals("FEED_SELF",state.getAsJsonObject("personal_food_plan").get("goal").getAsString());
                var question=root.getAsJsonObject("questions").getAsJsonObject("action");
                assertEquals(Set.of("ASK_PUBLIC","SEEK_WORK","IDLE"),question.getAsJsonObject("criteria").keySet());
                assertTrue(question.get("instructions").getAsString().contains("not consent"));
                assertFalse(sent.get().contains(actor.toString()));assertFalse(sent.get().contains(city.toString()));
            }
        }finally{server.stop(0);}
    }
}
