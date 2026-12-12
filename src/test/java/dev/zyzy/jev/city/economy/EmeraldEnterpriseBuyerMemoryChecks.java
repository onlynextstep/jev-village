package dev.zyzy.jev.city.economy;

import com.google.gson.*;
import com.sun.net.httpserver.HttpServer;
import dev.zyzy.jev.network.JevHttpClient;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import static org.junit.jupiter.api.Assertions.*;

class EmeraldEnterpriseBuyerMemoryChecks {
    static void initializeRegistries(){SharedConstants.createGameVersion();Bootstrap.initialize();}
    void fullBuyerHistoryFitsActualInquiryAndMarketHttpRequests() throws Exception {
        UUID farm=UUID.randomUUID(),owner=UUID.randomUUID(),buyer=UUID.randomUUID(),city=UUID.randomUUID();
        var brain=new EmeraldEnterpriseBrainState();
        for(var event:MarketMemoryTestFixtures.events(farm,owner)){
            // Four actual-shaped complete rounds for the same buyer, with all public quote/counter facts.
            var m=new EmeraldEnterpriseMarketMemory(true,buyer);long t=event.tick();
            m.answer(t+1,"LOT","LOT_1_64");m.answer(t+2,"PRICE","PRICE_128");m.posted(64,128);
            m.answer(t+3,"TRAVEL","APPROACH");m.answer(t+4,"BUY","COUNTER_QUANTITY");m.counter(null,null);
            m.answer(t+5,"BID_LOT","BID_LOT_32");m.counter(32,null);m.answer(t+6,"BID","BID_64");m.counter(32,64);
            m.answer(t+7,"SELL_COUNTER","ACCEPT");m.transferred("traded",32,64);m.ended(t+8,"settled");
            EmeraldEnterpriseBuyerMemory.market(brain,t,farm,owner,UUID.randomUUID(),m);
        }
        var economy=new EmeraldEconomyState();for(int i=0;i<8;i++){economy.traded(city,200000+i,64,128);economy.recordFeedback(city,200000+i,64,128,"SELLER_DECLINE",EmeraldEconomyState.TermsOrigin.BUYER_COUNTER);}
        var own=new LinkedHashMap<String,Object>();own.put("schema","emerald-enterprise-market-v1");own.put("role","independent-buyer");
        own.put("farmId",farm.toString());own.putAll(EmeraldEnterpriseMarket.quoteFacts(64,128,64,128));
        own.put("walletEmeralds",128);own.put("privateCarrots",384);own.put("plantingReserve",1);own.put("protectedCargoCarrots",64);own.put("consumableCarrots",319);
        own.put("mealPending",true);own.put("carrotsPerMeal",1);own.put("mealPendingMeaning","true means one own meal is already due; WAIT receives no food");
        own.put("buyerFood",EmeraldEnterpriseMarket.buyerFood(buyer,EmeraldFoodObservationFixtures.fullTiming()));
        own.put("ownCashFlow",EmeraldCashFlowObservationFixtures.full(buyer));
        own.put("distanceToMarket",123.456789);own.put("income",Long.MAX_VALUE);own.put("expense",Long.MAX_VALUE);own.put("futureIncomeForecast","unknown");
        own.put("recentTrades",economy.marketHistory(city));own.put("publicResponses",economy.marketFeedback(city));
        own.put("recentOwnPurchases",EmeraldEnterpriseBuyerMemory.facts(brain.events(),buyer,farm));
        var wallet=new SimpleInventory(8);wallet.setStack(0,new ItemStack(Items.EMERALD,64));wallet.setStack(1,new ItemStack(Items.EMERALD,64));
        var stock=new SimpleInventory(27);stock.setStack(0,new ItemStack(Items.CARROT,64));
        var options=EmeraldMarketService.buyerOptions(wallet,stock,64,128,64);
        var cases=List.of(Map.of("APPROACH","Walk to this private farm's market; then independently buy, counter or refuse on arrival. No payment now.","DECLINE","Refuse the market visit; keep your own money and food."),options.choices(),options.smallerLots(),EmeraldMarketService.counterPriceChoices(wallet,stock,32,128,true));
        var phases=List.of("TRAVEL","BUY","BID_LOT","BID");
        var instructions=List.of(EmeraldEnterpriseMarket.TRAVEL_INSTRUCTIONS,EmeraldEnterpriseMarket.BUY_INSTRUCTIONS,EmeraldEnterpriseMarket.BID_LOT_INSTRUCTIONS,EmeraldEnterpriseMarket.BID_INSTRUCTIONS);
        var wire=new AtomicReference<byte[]>();var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);var executor=Executors.newVirtualThreadPerTaskExecutor();server.setExecutor(executor);
        server.createContext("/",exchange->{
            var bytes=exchange.getRequestBody().readAllBytes();wire.set(bytes);var root=JsonParser.parseString(new String(bytes,StandardCharsets.UTF_8)).getAsJsonObject();
            var probabilities=new JsonObject();root.getAsJsonObject("questions").getAsJsonObject("action").getAsJsonObject("criteria").keySet().forEach(k->probabilities.addProperty(k,k.equals("WAIT")?1:0));
            var answer=new JsonObject();answer.addProperty("type","choice");answer.addProperty("choice","WAIT");answer.addProperty("confidence",1);answer.add("probabilities",probabilities);
            var answers=new JsonObject();answers.add("action",answer);var response=new JsonObject();response.addProperty("model",JevHttpClient.MODEL);response.add("answers",answers);
            var usage=new JsonObject();usage.addProperty("input_tokens",1);usage.addProperty("output_tokens",1);response.add("usage",usage);
            var bytesOut=response.toString().getBytes(StandardCharsets.UTF_8);exchange.sendResponseHeaders(200,bytesOut.length);try(var out=exchange.getResponseBody()){out.write(bytesOut);}
        });server.start();
        try(var client=new JevHttpClient(URI.create("http://127.0.0.1:"+server.getAddress().getPort()),"buyer-memory-serialization-only",JevHttpClient.MODEL,Duration.ofSeconds(2))){
            for(int i=0;i<4;i++){
                var facts=new LinkedHashMap<>(own);facts.put("phase",phases.get(i));if(i==2)facts.putAll(EmeraldEnterpriseMarket.quoteFacts(0,0,64,128));if(i==3)facts.putAll(EmeraldEnterpriseMarket.quoteFacts(32,0,64,128));
                var choices=new LinkedHashMap<>(cases.get(i));choices.putIfAbsent("WAIT","Cancel this negotiation without moving money or food.");
                if(i==3)assertEquals(129,choices.size());if(i==2)assertEquals(64,choices.size());
                assertEquals("WAIT",client.evaluateChoice(EmeraldEnterpriseMarket.marketObservation(facts),choices,instructions.get(i)).get(3,TimeUnit.SECONDS).choice());
                assertWire(wire.get(),facts,choices);System.out.println("enterprise-buyer-memory-"+phases.get(i)+"-bytes="+wire.get().length);
            }
            var inquiry=new LinkedHashMap<String,Object>();inquiry.put("schema","private-enterprise-inquiry-v1");inquiry.put("role","prospective-buyer");
            inquiry.put("ownEmeralds",128);inquiry.put("privateCarrots",384);inquiry.put("plantingReserve",1);inquiry.put("consumableCarrots",383);inquiry.put("mealPending",true);inquiry.put("price","unknown-until-farm-quotes");
            inquiry.put("buyerFood",own.get("buyerFood"));
            inquiry.put("ownCashFlow",own.get("ownCashFlow"));
            inquiry.put("visibleFarms",List.of(Map.of("label","farm_1","farmId",farm.toString(),"product","carrot","nearMarket",true,"privateResources","unknown"),Map.of("label","farm_2","farmId",UUID.randomUUID().toString(),"product","carrot","nearMarket",false,"privateResources","unknown")));
            inquiry.put("publicResponses",economy.marketFeedback(city));inquiry.put("recentOwnPurchases",own.get("recentOwnPurchases"));
            var choices=Map.of("WAIT","Do not request a quote or spend money.","ASK_1","Ask visible farm_1 for a carrot quote; no purchase or payment yet.","ASK_2","Ask visible farm_2 for a carrot quote; no purchase or payment yet.");
            assertEquals("WAIT",client.evaluateChoice(EmeraldEnterpriseService.stageObservation(inquiry),choices,EmeraldEnterpriseInquiry.INSTRUCTIONS).get(3,TimeUnit.SECONDS).choice());
            assertWire(wire.get(),inquiry,choices);System.out.println("enterprise-buyer-memory-INQUIRY-bytes="+wire.get().length);
            var unbound=new dev.zyzy.jev.city.ResidentFoodState();
            inquiry.put("buyerFood",EmeraldEnterpriseMarket.buyerFood(buyer,dev.zyzy.jev.city.ResidentFoodObservation.facts(unbound,city,
                    new dev.zyzy.jev.city.ResidentFoodObservation.Eligibility(true,true,true,true,true))));
            assertEquals("WAIT",client.evaluateChoice(EmeraldEnterpriseService.stageObservation(inquiry),choices,EmeraldEnterpriseInquiry.INSTRUCTIONS).get(3,TimeUnit.SECONDS).choice());
            assertWire(wire.get(),inquiry,choices);assertFalse(unbound.hasState());
            var unquotedBrain=new EmeraldEnterpriseBrainState();
            for(int i=0;i<4;i++)EmeraldEnterpriseMarket.unquotedRequest(unquotedBrain,240000+i,farm,owner,buyer,UUID.randomUUID(),false);
            inquiry.put("buyerFood",own.get("buyerFood"));
            inquiry.put("recentOwnPurchases",EmeraldEnterpriseBuyerMemory.facts(unquotedBrain.events(),buyer,null));
            assertEquals("WAIT",client.evaluateChoice(EmeraldEnterpriseService.stageObservation(inquiry),choices,EmeraldEnterpriseInquiry.INSTRUCTIONS).get(3,TimeUnit.SECONDS).choice());
            assertWire(wire.get(),inquiry,choices);System.out.println("enterprise-outstock-INQUIRY-bytes="+wire.get().length);
        }finally{server.stop(0);executor.shutdownNow();}
    }
    private static void assertWire(byte[] wire,Map<String,Object> original,Map<String,String> choices){
        assertTrue(wire.length<=JevHttpClient.MAX_REQUEST_BYTES);var root=JsonParser.parseString(new String(wire,StandardCharsets.UTF_8)).getAsJsonObject();
        assertEquals(choices.keySet(),root.getAsJsonObject("questions").getAsJsonObject("action").getAsJsonObject("criteria").keySet());
        var state=root.getAsJsonObject("state");for(String field:List.of("goal","ownNeeds","ownFoodHistory","ownMealClock","actualBusiness","recentOwnActions","enterpriseEmeralds","enterpriseCarrots"))assertFalse(state.has(field));
        assertEquals(new Gson().toJsonTree(original.get("buyerFood")),state.get("buyerFood"));
        assertEquals(new Gson().toJsonTree(original.get("ownCashFlow")),state.get("ownCashFlow"));
        assertEquals(state.getAsJsonObject("buyerFood").get("subjectResidentId"),state.getAsJsonObject("ownCashFlow").get("subjectResidentId"));
        if("independent-buyer".equals(original.get("role"))){
            assertEquals(state.get("income"),state.getAsJsonObject("ownCashFlow").get("income"));
            assertEquals(state.get("expense"),state.getAsJsonObject("ownCashFlow").get("expense"));
        }
        var table=state.getAsJsonObject("recentOwnPurchases");var rows=(List<?>)original.get("recentOwnPurchases");assertEquals(4,table.getAsJsonArray("rows").size());
        for(int row=0;row<4;row++)for(int col=0;col<table.getAsJsonArray("columns").size();col++){
            String field=table.getAsJsonArray("columns").get(col).getAsString();var value=table.getAsJsonArray("rows").get(row).getAsJsonArray().get(col).deepCopy();
            if(field.equals("steps")&&table.has("stepLabels"))for(var step:value.getAsJsonArray()){
                var pair=step.getAsJsonArray();pair.set(0,table.getAsJsonArray("stepLabels").get(pair.get(0).getAsInt()));
            }
            assertEquals(new GsonBuilder().serializeNulls().create().toJsonTree(((Map<?,?>)rows.get(row)).get(field)),value);
        }
    }
}
