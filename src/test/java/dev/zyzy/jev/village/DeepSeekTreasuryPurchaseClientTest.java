package dev.zyzy.jev.village;

import com.google.gson.*;
import com.sun.net.httpserver.HttpServer;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DeepSeekTreasuryPurchaseClientTest {
    @Test void fiscalBuyerReceivesExactPublicOfferAndCanBuyOrWaitWithoutSellerPrivateFacts() throws Exception {
        var sent=new AtomicReference<String>();var action=new AtomicReference<>("BUY");
        var http=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        http.createContext("/",e->{sent.set(new String(e.getRequestBody().readAllBytes(),StandardCharsets.UTF_8));
            var payload=new JsonObject();payload.addProperty("action",action.get());payload.addProperty("reason","Use existing public funds");
            var message=new JsonObject();message.addProperty("content",payload.toString());
            var choice=new JsonObject();choice.addProperty("finish_reason","stop");choice.add("message",message);
            var choices=new JsonArray();choices.add(choice);var response=new JsonObject();response.addProperty("model","local");response.add("choices",choices);
            response.add("usage",JsonParser.parseString("{\"prompt_tokens\":12,\"completion_tokens\":5}"));
            var bytes=response.toString().getBytes(StandardCharsets.UTF_8);e.sendResponseHeaders(200,bytes.length);try(var out=e.getResponseBody()){out.write(bytes);}});http.start();
        try {
            UUID terms=UUID.randomUUID();var snapshot=new TreasuryPurchaseSnapshot(terms,"r7",64,128,100,
                    Map.of("treasuryEmeralds",140,"earnedWagesOwed",12,"availableEmeralds",128,"reportedPendingMeals",3,
                            "recentPublicPurchases",java.util.List.of(Map.of("tick",97,"carrots",2,"emeralds",1,
                                    "seller","historic-seller","receipt","historic-trade"))),true);
            var client=new DeepSeekChiefClient(URI.create("http://127.0.0.1:"+http.getAddress().getPort()),"local");
            assertEquals(TreasuryPurchaseAnswer.Action.BUY,client.decideTreasuryPurchase(snapshot).get(3,TimeUnit.SECONDS).action());
            var messages=JsonParser.parseString(sent.get()).getAsJsonObject().getAsJsonArray("messages");
            var facts=JsonParser.parseString(messages.get(1).getAsJsonObject().get("content").getAsString()).getAsJsonObject();
            assertEquals(64,facts.get("carrots").getAsInt());assertEquals(128,facts.get("totalEmeralds").getAsInt());
            assertEquals(terms.toString(),facts.get("termsId").getAsString());
            assertTrue(messages.get(0).getAsJsonObject().get("content").getAsString().contains("TREASURY"));
            assertFalse(facts.toString().contains("historic-"));
            var receipt=facts.getAsJsonObject("fiscalFacts").getAsJsonArray("recentPublicPurchases").get(0).getAsJsonObject();
            assertEquals(3,receipt.size());
            assertEquals(97,receipt.get("tick").getAsInt());
            assertFalse(facts.has("sellerInventory"));assertFalse(facts.has("sellerHunger"));
            action.set("WAIT");assertEquals(TreasuryPurchaseAnswer.Action.WAIT,client.decideTreasuryPurchase(snapshot).get(3,TimeUnit.SECONDS).action());
            action.set("BUY");var unavailable=new TreasuryPurchaseSnapshot(terms,"r7",64,128,100,Map.of("availableEmeralds",127),false);
            assertThrows(ExecutionException.class,()->client.decideTreasuryPurchase(unavailable).get(3,TimeUnit.SECONDS));
            var noBuy=JsonParser.parseString(sent.get()).getAsJsonObject().getAsJsonArray("messages").get(0).getAsJsonObject().get("content").getAsString();
            assertTrue(noBuy.contains("DECLINE, WAIT"));assertFalse(noBuy.contains("BUY, DECLINE"));
        } finally {http.stop(0);}
    }
}
