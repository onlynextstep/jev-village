package dev.zyzy.jev.city.economy;

import com.google.gson.*;
import com.sun.net.httpserver.HttpServer;
import dev.zyzy.jev.city.*;
import dev.zyzy.jev.network.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.*;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.*;
import net.minecraft.registry.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class EmeraldWoodMarketTest {
    @Test void allRealToolGroupsReachHttpAndBuyerStillIndependentlyDeclines() throws Throwable { EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldWoodMarketChecks","toolsWire"); }
    @Test void realBoardTermsKeepWaitAndIndependentPricePermission() throws Throwable { EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldWoodMarketChecks","terms"); }
    @Test void fullOwnMarketFactsAndAllOriginalPriceOptionsReachLocalHttp() throws Throwable { EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldWoodMarketChecks","wire"); }
}
class EmeraldWoodMarketChecks {
    void toolsWire()throws Exception{
        var bag=new SimpleInventory(8);for(int i=0;i<8;i++){var hoe=new ItemStack(Items.WOODEN_HOE);hoe.setDamage(i);bag.setStack(i,hoe);}
        var groups=EmeraldWoodMarket.hoeGroups(bag);assertEquals(List.of(0,1,2,3,4,5,6,7),groups);
        var offers=new ArrayList<EmeraldWoodMarket.Offer>();for(int i=0;i<4;i++)offers.add(new EmeraldWoodMarket.Offer(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),10,0,i));
        var choices=WoodToolWork.marketChoices(Map.of("WAIT","No sale"),false,offers,groups);assertEquals(41,choices.size());
        for(int i=0;i<8;i++)assertTrue(choices.containsKey("PUBLISH_HOE_"+i));
        var actor=UUID.randomUUID();var own=new LinkedHashMap<>(WoodToolWork.observation(actor,100,Map.of("ownEmeralds",0),bag,null,null,List.of(),"not-required-to-sell"));
        var publicOffers=new LinkedHashMap<String,Object>();for(int i=0;i<4;i++)publicOffers.put("O"+i,offers.get(i).facts());own.put("publicToolOffers",publicOffers);
        var body=new AtomicReference<byte[]>();var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/",e->{body.set(e.getRequestBody().readAllBytes());var request=JsonParser.parseString(new String(body.get(),StandardCharsets.UTF_8)).getAsJsonObject();var criteria=request.getAsJsonObject("questions").getAsJsonObject("action").getAsJsonObject("criteria");var choice=criteria.has("DECLINE")?"DECLINE":"WAIT";var probabilities=new JsonObject();criteria.keySet().forEach(k->probabilities.addProperty(k,k.equals(choice)?1:0));var answer="{\"model\":\"jev-1.13.0\",\"answers\":{\"action\":{\"type\":\"choice\",\"choice\":\""+choice+"\",\"confidence\":0.1,\"probabilities\":"+probabilities+"}},\"usage\":{\"input_tokens\":10,\"output_tokens\":1}}";var bytes=answer.getBytes(StandardCharsets.UTF_8);e.sendResponseHeaders(200,bytes.length);try(var out=e.getResponseBody()){out.write(bytes);}});server.start();
        try(var client=new JevHttpClient(URI.create("http://127.0.0.1:"+server.getAddress().getPort()),"local-test-secret","jev-1.13.0",Duration.ofSeconds(2))){
            assertEquals("WAIT",client.evaluateChoice(own,choices,WoodToolWork.INSTRUCTIONS).get(3,TimeUnit.SECONDS).choice());assertTrue(body.get().length<=32768);System.out.println("finished-tool-all-groups-wire-bytes="+body.get().length);
            var sent=JsonParser.parseString(new String(body.get(),StandardCharsets.UTF_8)).getAsJsonObject();assertEquals(41,sent.getAsJsonObject("questions").getAsJsonObject("action").getAsJsonObject("criteria").size());var sentState=sent.getAsJsonObject("state");for(var entry:sentState.getAsJsonArray("ownHoes")){var tool=entry.getAsJsonObject();int slot=tool.get("inventorySlot").getAsInt();var row=sentState.getAsJsonArray("ownInventory").get(slot).getAsJsonObject();assertEquals(bag.getStack(slot).getComponents().toString(),row.get("components").getAsString());assertEquals(slot,tool.get("damage").getAsInt());}
            var buyer=new SimpleInventory(8);buyer.setStack(0,new ItemStack(Items.EMERALD,3));var seller=new SimpleInventory(8);var hoe=new ItemStack(Items.WOODEN_HOE);hoe.setDamage(7);seller.setStack(0,hoe);
            var accept=EmeraldWoodMarket.buyerChoices(buyer,seller,1,3,7);assertEquals(Set.of("ACCEPT","DECLINE","WAIT"),accept.keySet());
            var terms=EmeraldWoodMarket.marketObservation(own,"BUY",UUID.randomUUID(),1,1,3,7);
            assertEquals("DECLINE",client.evaluateChoice(terms,accept,EmeraldWoodMarket.BUY_INSTRUCTIONS).get(3,TimeUnit.SECONDS).choice());
            var actualBuy=JsonParser.parseString(new String(body.get(),StandardCharsets.UTF_8)).getAsJsonObject();var instructions=actualBuy.getAsJsonObject("questions").getAsJsonObject("action").get("instructions").getAsString();assertTrue(instructions.contains("shown exact personal-goods batch"));assertFalse(instructions.contains("ordinary oak-board quantity"));assertFalse(instructions.contains("exact boards and coins"));var received=actualBuy.getAsJsonObject("state").getAsJsonObject("publicTerms");assertEquals("minecraft:wooden_hoe",received.get("item").getAsString());assertEquals(7,received.get("hoeDamage").getAsInt());assertEquals(3,buyer.count(Items.EMERALD));assertEquals(1,seller.count(Items.WOODEN_HOE));
        }finally{server.stop(0);}
    }
    static void initializeRegistries(){SharedConstants.createGameVersion();Bootstrap.initialize();BuiltinRegistries.createWrapperLookup();}
    private JevChoiceAnswer answer(String choice){return new JevChoiceAnswer(choice,.1,Map.of(choice,1d),"jev-1.13.0",10,1);}
    void terms(){
        var lots=EmeraldWoodMarket.lotChoices(8);assertEquals(9,lots.size());for(int i=1;i<=8;i++)assertTrue(lots.containsKey("SELL_"+i));assertTrue(lots.containsKey("WAIT"));
        var prices=EmeraldWoodMarket.priceChoices();assertEquals(128,prices.size());for(int i=1;i<=128;i++)assertTrue(prices.containsKey("PRICE_"+i));
        assertEquals(0,EmeraldWoodMarket.approvedPrice(new JevBusinessDecision(answer("WAIT"),Map.of("PROCEED",answer("PRICE_128"))),prices));
        assertEquals(128,EmeraldWoodMarket.approvedPrice(new JevBusinessDecision(answer("PROCEED"),Map.of("PROCEED",answer("PRICE_128"))),prices),"No extra confidence threshold may veto a valid selected price");
        var buyer=new SimpleInventory(8);var seller=new SimpleInventory(8);buyer.setStack(0,new ItemStack(Items.EMERALD,1));seller.setStack(0,new ItemStack(Items.OAK_PLANKS,4));
        assertEquals(Set.of("ACCEPT","DECLINE","WAIT"),EmeraldWoodMarket.buyerChoices(buyer,seller,4,1).keySet());assertEquals(1,buyer.count(Items.EMERALD));assertEquals(4,seller.count(Items.OAK_PLANKS));
        assertEquals(Set.of("DECLINE","WAIT"),EmeraldWoodMarket.buyerChoices(buyer,seller,4,2).keySet());
        var city=UUID.randomUUID();var account=UUID.randomUUID();var facts=new LinkedHashMap<String,Object>();facts.put("healthHp",20);facts.put("pendingMeal",true);facts.put("ownFoodPlan",Map.of("goal","FEED_SELF","revision",1));facts.put("ownHunger",Map.of("difficulty","NORMAL","pending_eligible_ticks",1));facts.put("captureTick",100);
        var review=new EmeraldWoodMarket.SupplyReview();var baseline=EmeraldWoodMarket.supplyFacts(seller,city,account,0,facts);assertTrue(review.needsReview(baseline));review.offered(baseline);
        // Expiring/removing an Offer never clears this boot-local baseline. Clock and own outcomes are not new needs.
        facts.put("captureTick",10000);facts.put("ownHunger",Map.of("difficulty","NORMAL","pending_eligible_ticks",10000));facts.put("recentOwnResults",List.of("PUBLISH_OAK","WAIT"));assertFalse(review.needsReview(EmeraldWoodMarket.supplyFacts(seller,city,account,0,facts)));
        assertTrue(review.needsReview(EmeraldWoodMarket.supplyFacts(seller,city,account,1,facts)),"An actual known permission change permits a fresh review");facts.put("pendingMeal",false);assertTrue(review.needsReview(EmeraldWoodMarket.supplyFacts(seller,city,account,0,facts)));facts.put("pendingMeal",true);seller.setStack(1,new ItemStack(Items.STICK));assertTrue(review.needsReview(EmeraldWoodMarket.supplyFacts(seller,city,account,0,facts)),"Real personal inventory changes are new facts");
        assertEquals("resident-unknown",EmeraldWoodMarket.residentOutcome(true,false,false,false,false),"Missing entity is not death evidence");assertEquals("resident-removed-unknown",EmeraldWoodMarket.residentOutcome(true,true,true,true,false));assertEquals("resident-dead",EmeraldWoodMarket.residentOutcome(false,false,false,false,false),"Registry died() is explicit evidence");
        assertEquals("protocol-failure",EmeraldWoodMarket.failureOutcome(new CompletionException(new JevFailure("PROTOCOL",0,false)),false));assertEquals("api-failure",EmeraldWoodMarket.failureOutcome(new CompletionException(new JevFailure("NETWORK",0,true)),false));assertEquals("api-timeout",EmeraldWoodMarket.failureOutcome(new JevFailure("TIMEOUT",0,true),false));assertEquals("request-cancelled",EmeraldWoodMarket.failureOutcome(new CancellationException(),false));assertEquals("technical-failure-unknown",EmeraldWoodMarket.failureOutcome(new IllegalStateException("private remote text must never enter history"),false));
    }
    void wire()throws Exception{
        var bag=new SimpleInventory(8);bag.setStack(0,new ItemStack(Items.EMERALD,1));bag.setStack(1,new ItemStack(Items.OAK_PLANKS,8));bag.setStack(2,new ItemStack(Items.WHEAT_SEEDS));bag.setStack(3,new ItemStack(Items.BREAD,4));bag.setStack(4,new ItemStack(Items.IRON_HOE));bag.setStack(5,new ItemStack(Items.STICK,2));bag.setStack(6,new ItemStack(Items.OAK_LOG));bag.setStack(7,new ItemStack(Items.OAK_SAPLING));
        var food=new TreeMap<String,Integer>();for(var item:List.of(Items.CARROT,Items.POTATO,Items.BEETROOT,Items.BREAD,Items.WHEAT,Items.WHEAT_SEEDS,Items.BEETROOT_SEEDS))food.put(Registries.ITEM.getId(item).toString(),bag.count(item));
        var personal=Map.<String,Object>of("healthHp",18,"maxHealthHp",20,"pendingMeal",true,"publicCargo",0,"ownFoodMaterials",food,"ownFoodPlan",Map.of("goal","FEED_SELF","revision",1),"ownHunger",new ResidentHungerObservation(true,600,100,net.minecraft.world.Difficulty.HARD).facts(),"ownEmeralds",1);
        var actor=UUID.randomUUID();var history=new ArrayList<WoodToolState.Result>();for(int i=0;i<4;i++){var id=UUID.randomUUID();var steps=List.of(new WoodToolState.MarketStep(10+i*10,"ASK_RECEIVED","ASK_8",id),new WoodToolState.MarketStep(11+i*10,"LOT","SELL_8",id),new WoodToolState.MarketStep(12+i*10,"PRICE_PERMISSION","PROCEED",id),new WoodToolState.MarketStep(12+i*10,"PRICE_CONDITIONAL","PRICE_128",id),new WoodToolState.MarketStep(13+i*10,"BUYER_RESPONSE","WAIT",id));history.add(new WoodToolState.Result(actor,null,14+i*10,"WOOD_MARKET","buyer-wait",new WoodToolState.MarketRound(id,UUID.randomUUID(),"seller",8,8,128,steps,0,0)));}
        var own=WoodToolWork.observation(actor,100,personal,bag,null,null,history,"NOTREADY:no-site");
        var observed=EmeraldWoodMarket.marketObservation(own,"PRICE",UUID.randomUUID(),8,8,null);
        var capture=new AtomicReference<byte[]>();var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/",exchange->{capture.set(exchange.getRequestBody().readAllBytes());var priceProbabilities=new JsonObject();for(int i=1;i<=128;i++)priceProbabilities.addProperty("PRICE_"+i,i==128?1:0);String body="{\"model\":\"jev-1.13.0\",\"answers\":{\"action\":{\"type\":\"choice\",\"choice\":\"WAIT\",\"confidence\":0.1,\"probabilities\":{\"WAIT\":1,\"PROCEED\":0}},\"amount_PROCEED\":{\"type\":\"choice\",\"choice\":\"PRICE_128\",\"confidence\":0.1,\"probabilities\":"+priceProbabilities+"}},\"usage\":{\"input_tokens\":10,\"output_tokens\":1}}";var bytes=body.getBytes(StandardCharsets.UTF_8);exchange.sendResponseHeaders(200,bytes.length);try(var out=exchange.getResponseBody()){out.write(bytes);}});server.start();
        try(var client=new JevHttpClient(URI.create("http://127.0.0.1:"+server.getAddress().getPort()),"local-test-secret","jev-1.13.0",Duration.ofSeconds(2))){
            var prices=EmeraldWoodMarket.priceChoices();var result=client.evaluatePriceChoice(observed,prices,EmeraldWoodMarket.PRICE_INSTRUCTIONS).get(3,TimeUnit.SECONDS);assertEquals(0,EmeraldWoodMarket.approvedPrice(result,prices));
            var json=JsonParser.parseString(new String(capture.get(),StandardCharsets.UTF_8)).getAsJsonObject();assertEquals(128,json.getAsJsonObject("questions").getAsJsonObject("amount_PROCEED").getAsJsonObject("criteria").size());assertEquals(8,json.getAsJsonObject("state").getAsJsonArray("ownInventory").size());assertTrue(json.getAsJsonObject("state").getAsJsonObject("publicTerms").get("price").isJsonNull());assertTrue(json.getAsJsonObject("state").get("site").isJsonNull());assertTrue(capture.get().length<=32768);System.out.println("wood-market-complete-price-wire-bytes="+capture.get().length);
        }finally{server.stop(0);}
    }
}
