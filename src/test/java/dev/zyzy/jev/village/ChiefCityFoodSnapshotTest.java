package dev.zyzy.jev.village;

import com.google.gson.JsonParser;
import dev.zyzy.jev.city.CityFoodDemand;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class ChiefCityFoodSnapshotTest {
    private static CityFoodDemand demand() {return new CityFoodDemand(5,0,2,3,2,true);}
    private static ChiefSnapshot city(List<ChiefSnapshot.StoreWorker> stores,List<ChiefSnapshot.FarmWorker> farms) {
        return new ChiefSnapshot(1200,List.of(),stores,farms,List.of(),List.of(),demand());
    }
    @Test void citySurplusReturnsBeforeFarmingWhileLegacyKeepsFarmPriority() {
        var stores=List.of(new ChiefSnapshot.StoreWorker("s0","carrot",2,4));
        var farms=List.of(new ChiefSnapshot.FarmWorker("f0","carrots",6));
        assertEquals(ChiefAnswer.Action.STORE,city(stores,farms).ruleAction());
        assertEquals(ChiefAnswer.Action.FARM,city(List.of(),farms).ruleAction());
        assertEquals(ChiefAnswer.Action.WAIT,city(List.of(),List.of()).ruleAction());
        assertEquals(ChiefAnswer.Action.FARM,new ChiefSnapshot(1200,List.of(),stores,farms,List.of(),List.of()).ruleAction());
        assertThrows(IllegalArgumentException.class,()->new ChiefSnapshot(1200,List.of()));
    }
    @Test void unknownFactsCannotTriggerRuleProductionAndOtherCityActionsStayExcluded() {
        var partial = new ChiefSnapshot(1,List.of(),
                List.of(new ChiefSnapshot.StoreWorker("s0","carrot",1,2)),List.of(),List.of(),List.of(),
                new CityFoodDemand(4,1,0,0,0,false));
        assertEquals(1, partial.storageWorkers().size());
        assertEquals(ChiefAnswer.Action.WAIT, partial.ruleAction());
        assertThrows(IllegalArgumentException.class,()->city(List.of(new ChiefSnapshot.StoreWorker("s0","wheat",1,2)),List.of()));
        assertThrows(IllegalArgumentException.class,()->city(List.of(),List.of(new ChiefSnapshot.FarmWorker("f0","wheat",2))));
        assertThrows(IllegalArgumentException.class,()->new ChiefSnapshot(1,
                List.of(new ChiefSnapshot.Worker("w0","farmer",2,1)),List.of(),List.of(),List.of(),List.of(),demand()));
    }
    @Test void cityWireCarriesAnonymousDemandIntegersAndItsOwnPriorityPrompt() {
        String request=DeepSeekChiefClient.requestJson(city(List.of(new ChiefSnapshot.StoreWorker("s0","carrot",2,4)),
                List.of(new ChiefSnapshot.FarmWorker("f0","carrots",6))));
        var messages=JsonParser.parseString(request).getAsJsonObject().getAsJsonArray("messages");
        String prompt=messages.get(0).getAsJsonObject().get("content").getAsString();
        var state=JsonParser.parseString(messages.get(1).getAsJsonObject().get("content").getAsString()).getAsJsonObject();
        assertEquals("city-food-chief-v1",state.get("schema").getAsString());
        var facts=state.getAsJsonObject("food_demand");
        assertEquals(5,facts.get("adult_residents").getAsInt());
        assertEquals(0,facts.get("unknown_residents").getAsInt());
        assertEquals(2,facts.get("public_carrots").getAsInt());
        assertEquals(3,facts.get("personal_consumable").getAsInt());
        assertEquals(2,facts.get("pending_meals").getAsInt());
        assertEquals(2,facts.get("effective_reserve").getAsInt());
        assertEquals(10,facts.get("warning").getAsInt());
        assertEquals(20,facts.get("target").getAsInt());
        assertTrue(prompt.contains("economic reasoning"));
        assertFalse(prompt.contains("Prefer STORE"));assertFalse(prompt.contains("Prefer FARM"));
        assertFalse(state.toString().contains("UUID"));assertFalse(state.has("cityId"));assertFalse(state.has("leader"));
        assertEquals(0,state.getAsJsonArray("work_candidates").size());
        assertEquals(0,state.getAsJsonArray("trade_candidates").size());
        assertEquals(0,state.getAsJsonArray("build_candidates").size());
    }
    @Test void cityProtocolRejectsLegacyOrUnlistedActions() {
        var envelope=new com.google.gson.JsonObject();envelope.addProperty("model","deepseek-flash");
        var message=new com.google.gson.JsonObject();
        var choice=new com.google.gson.JsonObject();choice.addProperty("finish_reason","stop");choice.add("message",message);
        var choices=new com.google.gson.JsonArray();choices.add(choice);envelope.add("choices",choices);
        message.addProperty("content","{\"action\":\"WORK\",\"worker\":\"w0\",\"reason\":\"Work\"}");
        assertThrows(IllegalArgumentException.class,()->DeepSeekChiefClient.parse(envelope.toString(),0,1,1,0,0));
        message.addProperty("content","{\"action\":\"STORE\",\"worker\":\"s1\",\"reason\":\"Return surplus\"}");
        assertThrows(IllegalArgumentException.class,()->DeepSeekChiefClient.parse(envelope.toString(),0,1,1,0,0));
        message.addProperty("content","{\"action\":\"STORE\",\"worker\":\"s0\",\"reason\":\"Return surplus\"}");
        assertEquals(ChiefAnswer.Action.STORE,DeepSeekChiefClient.parse(envelope.toString(),0,1,1,0,0).action());
        message.addProperty("content","{\"action\":\"WAIT\",\"reason\":\"No eligible production\"}");
        assertEquals(ChiefAnswer.Action.WAIT,DeepSeekChiefClient.parse(envelope.toString(),0,0,0,0,0).action());
    }
}
