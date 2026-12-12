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
class JevPersonalFoodPlanHttpClientTest {
 @Test void privateSeedMealIsASeparateCompleteChoiceIncludingBothCropsAndKeepingOrWaiting() throws Exception {
  var sent=new AtomicReference<String>();var selected=new AtomicReference<>("EAT_PRIVATE_CARROT_RESERVE");
  var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
  server.createContext("/",exchange->{sent.set(new String(exchange.getRequestBody().readAllBytes(),StandardCharsets.UTF_8));
   var bytes=("{\"model\":\"jev-1.13.0\",\"answers\":{\"action\":{\"type\":\"choice\",\"choice\":\""+selected.get()+"\",\"confidence\":0.2,\"probabilities\":{\"EAT_PRIVATE_CARROT_RESERVE\":0.25,\"EAT_PRIVATE_POTATO_RESERVE\":0.25,\"KEEP_PRIVATE_RESERVE\":0.25,\"IDLE\":0.25}}},\"usage\":{\"input_tokens\":7,\"output_tokens\":2}}").getBytes(StandardCharsets.UTF_8);
   exchange.sendResponseHeaders(200,bytes.length);try(var out=exchange.getResponseBody()){out.write(bytes);}
  });server.start();
  var observation=new VillagerPrivateSeedObservation(UUID.randomUUID(),73,1,20,Map.of("minecraft:carrot",1,"minecraft:potato",1),
    new ResidentFoodPlanState.View("FEED_SELF",3,List.of(new ResidentFoodPlanState.Result(40,"PUBLIC_REQUEST","WAIT"))),
    new dev.zyzy.jev.city.ResidentHungerObservation(true,25200,1200,net.minecraft.world.Difficulty.NORMAL));
  var working=new VillagerPrivateSeedObservation(observation.entityId(),observation.tick(),observation.health(),observation.maxHealth(),
    observation.privateReserves(),observation.foodPlan(),observation.hunger(),true);
  assertEquals(Action.IDLE,observation.currentAction());assertEquals(Action.WORK,working.currentAction());
  try(var client=new JevHttpClient(URI.create("http://127.0.0.1:"+server.getAddress().getPort()),"local-private-seed",JevHttpClient.MODEL,Duration.ofSeconds(2))){
   for(var current:List.of(observation,working)){
   for(String choice:List.of("EAT_PRIVATE_CARROT_RESERVE","EAT_PRIVATE_POTATO_RESERVE","KEEP_PRIVATE_RESERVE","IDLE")){
    selected.set(choice);assertEquals(choice,client.evaluate((VillagerSnapshot)current).get(3,TimeUnit.SECONDS).action().name());
    var root=JsonParser.parseString(sent.get()).getAsJsonObject();var state=root.getAsJsonObject("state");
    assertEquals("villager-private-seed-meal-v1",state.get("schema").getAsString());assertEquals(0,state.get("ordinary_consumable_portions").getAsInt());
    assertEquals(current.currentAction().name(),state.get("current_action").getAsString());
    if(current.currentAction()==Action.WORK)assertTrue(state.get("rules").getAsString().contains("original WORK deadline"));
    assertEquals(1,state.getAsJsonObject("private_reserves").get("minecraft:carrot").getAsInt());assertEquals(1,state.getAsJsonObject("private_reserves").get("minecraft:potato").getAsInt());
    assertEquals(Set.of("EAT_PRIVATE_CARROT_RESERVE","EAT_PRIVATE_POTATO_RESERVE","KEEP_PRIVATE_RESERVE","IDLE"),root.getAsJsonObject("questions").getAsJsonObject("action").getAsJsonObject("criteria").keySet());
    assertTrue(root.getAsJsonObject("questions").getAsJsonObject("action").get("instructions").getAsString().contains("does not authorize"));
    assertFalse(sent.get().contains(observation.entityId().toString()));assertFalse(sent.get().contains("public_stock"));
   }
   }
   assertEquals(Set.of(Action.EAT_PRIVATE_POTATO_RESERVE,Action.KEEP_PRIVATE_RESERVE,Action.IDLE),
    new VillagerPrivateSeedObservation(UUID.randomUUID(),74,1,20,Map.of("minecraft:potato",1),observation.foodPlan(),observation.hunger()).allowedActions());
  }finally{server.stop(0);}
 }
 @Test void realHttpSelectsRestOrPersonalFoodAsPreferencesWithoutAuthorizingWork() throws Exception {
  var selected=new AtomicReference<>("REST");var sent=new AtomicReference<String>();
  var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
  server.createContext("/",exchange->{
   sent.set(new String(exchange.getRequestBody().readAllBytes(),StandardCharsets.UTF_8));
   double rest=selected.get().equals("REST")?.4:.3; double feed=selected.get().equals("FEED_SELF")?.4:.3;
   var bytes=("{\"model\":\"jev-1.13.0\",\"answers\":{\"action\":{\"type\":\"choice\",\"choice\":\""+selected.get()+"\",\"confidence\":0.2,\"probabilities\":{\"REST\":"+rest+",\"FEED_SELF\":"+feed+",\"BUILD_RESERVE\":0.2,\"CONTRIBUTE\":0.1}}},\"usage\":{\"input_tokens\":7,\"output_tokens\":2}}").getBytes(StandardCharsets.UTF_8);
   exchange.sendResponseHeaders(200,bytes.length);try(var out=exchange.getResponseBody()){out.write(bytes);}
  });server.start();
  var own=new ResidentFoodPlanState.View("REST",1,List.of(new ResidentFoodPlanState.Result(20,"STORE","declined")));
  var observation=new VillagerFoodPlanObservation(UUID.randomUUID(),73,20,20,true,0,Map.of("minecraft:wheat",3),own,null)
      .withHunger(new dev.zyzy.jev.city.ResidentHungerObservation(true,25200,1200,net.minecraft.world.Difficulty.HARD));
  try(var client=new JevHttpClient(URI.create("http://127.0.0.1:"+server.getAddress().getPort()),"local-plan",JevHttpClient.MODEL,Duration.ofSeconds(2))){
   for(String choice:List.of("REST","FEED_SELF")){
    selected.set(choice);var answer=client.evaluate((VillagerSnapshot)observation).get(3,TimeUnit.SECONDS);
    assertEquals(choice,answer.action().name());assertEquals(.2,answer.confidence(),.0001);
    var root=JsonParser.parseString(sent.get()).getAsJsonObject();var state=root.getAsJsonObject("state");
    assertEquals("villager-food-plan-v1",state.get("schema").getAsString());assertTrue(state.get("current_meal_pending").getAsBoolean());
    assertEquals(25200,state.getAsJsonObject("hunger").get("pending_eligible_ticks").getAsLong());
    assertTrue(state.getAsJsonObject("hunger").get("starvation_can_kill").getAsBoolean());
    assertEquals("REST",state.getAsJsonObject("personal_food_plan").get("goal").getAsString());
    assertEquals("declined",state.getAsJsonObject("personal_food_plan").getAsJsonArray("recent_results").get(0).getAsJsonObject().get("result").getAsString());
    assertEquals(Set.of("REST","FEED_SELF","BUILD_RESERVE","CONTRIBUTE"),root.getAsJsonObject("questions").getAsJsonObject("action").getAsJsonObject("criteria").keySet());
    assertFalse(sent.get().contains(observation.entityId().toString()));
    assertTrue(root.getAsJsonObject("questions").getAsJsonObject("action").get("instructions").getAsString().contains("does not authorize"));
   }
  }finally{server.stop(0);}
 }
 @Test void concreteWorkReadsPersistentPreferenceButStillUsesItsOwnChoice() throws Exception {
  var sent=new AtomicReference<String>();var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
  server.createContext("/",exchange->{sent.set(new String(exchange.getRequestBody().readAllBytes(),StandardCharsets.UTF_8));
   var bytes="{\"model\":\"jev-1.13.0\",\"answers\":{\"action\":{\"type\":\"choice\",\"choice\":\"IDLE\",\"confidence\":0.2,\"probabilities\":{\"IDLE\":0.6,\"BAKE\":0.4}}},\"usage\":{\"input_tokens\":7,\"output_tokens\":2}}".getBytes(StandardCharsets.UTF_8);
   exchange.sendResponseHeaders(200,bytes.length);try(var out=exchange.getResponseBody()){out.write(bytes);}
  });server.start();
  try(var client=new JevHttpClient(URI.create("http://127.0.0.1:"+server.getAddress().getPort()),"local-plan",JevHttpClient.MODEL,Duration.ofSeconds(2))){
   var saved=new ResidentFoodPlanState.View("FEED_SELF",3,List.of(new ResidentFoodPlanState.Result(40,"FARM","harvested:wheat:3")));
   var observation=new VillagerBreadObservation(UUID.randomUUID(),73,20,20,3,3,true).withFoodPlan(saved);
   var answer=client.evaluate((VillagerSnapshot)observation).get(3,TimeUnit.SECONDS);assertEquals(Action.IDLE,answer.action());
   var state=JsonParser.parseString(sent.get()).getAsJsonObject().getAsJsonObject("state");var plan=state.getAsJsonObject("personal_food_plan");
   assertEquals("FEED_SELF",plan.get("goal").getAsString());assertEquals(3,plan.get("revision").getAsLong());assertEquals("harvested:wheat:3",plan.getAsJsonArray("recent_results").get(0).getAsJsonObject().get("result").getAsString());
   assertEquals(3,state.getAsJsonObject("recipe").get("input_units").getAsInt());
  }finally{server.stop(0);}
 }
}
