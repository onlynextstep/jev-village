package dev.zyzy.jev.city;

import java.util.*;
import java.lang.reflect.InvocationTargetException;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import com.sun.net.httpserver.HttpServer;
import com.google.gson.*;
import net.minecraft.*;
import net.minecraft.item.*;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.*;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class WoodToolPlanTest {
    @Test void barrelPlacementFinishesOnlyItsPurposeAndKeepsNarrowOwnershipAfterReload()throws Throwable{run("barrelOwnership");}
    @Test void completeBarrelPreparationAndEachSeparateActionReachRealHttp()throws Throwable{run("barrelWire");}
    @Test void unansweredManufactureAttemptsRemainReviewableButValidWaitSettlesCapture()throws Throwable{run("manufactureReview");}
    @Test void savedFinishedToolRoundDoesNotBecomeBoardMovement()throws Throwable{run("toolRound");}
    @Test void saleManufacturePreferenceSavesWithoutInventingCropOrOverwritingAPlan()throws Throwable{run("saleSaved");}
    @Test void ordinaryRightsAndResidentPreferenceRoundTripWithoutExecutingOrReviving()throws Throwable{run("saved");}
    @Test void actualPersonalStacksKeepSeedsComponentsToolsAndMoneyStagesSeparate()throws Throwable{run("materials");}
    @Test void completeProductionB1ObservationAndAllChoicesReachRealLocalHttp()throws Throwable{run("wire");}
    private void run(String method)throws Throwable{var runtime=Class.forName("dev.zyzy.jev.city.economy.EmeraldCodecTestRuntime");var invoke=runtime.getDeclaredMethod("run",String.class,String.class);invoke.setAccessible(true);try{invoke.invoke(null,"dev.zyzy.jev.city.WoodToolPlanChecks",method);}catch(InvocationTargetException e){throw e.getCause();}}
}
class WoodToolPlanChecks {
    private static RegistryWrapper.WrapperLookup lookup;
    static void initializeRegistries(){SharedConstants.createGameVersion();Bootstrap.initialize();lookup=BuiltinRegistries.createWrapperLookup();}
    private WoodToolState.UseSite site(){return new WoodToolState.UseSite(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),"owner consent: existing table and one native soil tile",new BlockPos(2,64,0),new BlockPos(1,64,0),new BlockPos(0,63,0),new BlockPos(0,64,1),1,true);}
    void barrelOwnership(){
        var s=new WoodToolState();var site=site();s.putSite(site);var pos=new BlockPos(4,64,0);
        var right=new WoodToolState.BarrelRight(UUID.randomUUID(),site.city(),site.actor(),site.id(),site.version(),site.declarer(),"owner lawful empty farm barrel cell",pos,new BlockPos(3,64,0),1);
        s.putBarrelRight(right);s.adoptForBarrel(site.actor(),site.id(),1,20);
        assertTrue(s.protectedPosition(pos));assertTrue(s.placedBarrels().isEmpty());
        assertThrows(IllegalArgumentException.class,()->s.requireEnterpriseUnclaimed(pos,site.city(),site.actor(),site.actor(),pos));
        s.checkBarrelPlacement(right,30);s.barrelPlaced(right,30);
        assertNull(s.purpose(site.actor()));assertNull(s.barrelRight(site.actor()));assertTrue(s.protectedPosition(pos));
        s.drop(site.actor(),31);s.revokeBarrelRight(site.actor());assertTrue(s.protectedPosition(pos));
        var saved=s.writeNbt(new NbtCompound(),lookup);var reload=WoodToolState.read(saved,lookup);assertTrue(reload.writable());assertEquals(saved,reload.writeNbt(new NbtCompound(),lookup));
        assertDoesNotThrow(()->reload.requireEnterpriseUnclaimed(pos,site.city(),site.actor(),site.actor(),pos));
        assertThrows(IllegalArgumentException.class,()->reload.requireEnterpriseUnclaimed(pos,site.city(),UUID.randomUUID(),site.actor(),pos));
        assertThrows(IllegalArgumentException.class,()->reload.requireEnterpriseUnclaimed(pos,site.city(),site.actor(),site.actor(),site.table()));
        assertThrows(IllegalArgumentException.class,()->reload.checkBarrelPlacement(right,32));
        var registry=new CityRegistryState();reload.retainKnowledge(registry);
        assertThrows(IllegalArgumentException.class,()->WoodToolState.requireUnclaimed(registry,pos));
        registry.create("farm",BlockPos.ORIGIN,32,"plains",false);assertThrows(IllegalArgumentException.class,()->registry.registerBarrel("farm",pos));
        var privateCrop=new WoodToolState.UseSite(UUID.randomUUID(),site.city(),UUID.randomUUID(),site.declarer(),"lawful private crop",new BlockPos(12,64,0),new BlockPos(11,64,0),new BlockPos(10,63,0),new BlockPos(10,64,1),1,true,null,"private carrot ownership");
        reload.putSite(privateCrop);assertThrows(IllegalArgumentException.class,()->reload.requireEnterpriseUnclaimed(privateCrop.tile().up(),site.city(),privateCrop.actor(),privateCrop.actor(),privateCrop.tile().up()));
    }
    void barrelWire()throws Exception{
        var s=new WoodToolState();var site=site();s.putSite(site);
        var right=new WoodToolState.BarrelRight(UUID.randomUUID(),site.city(),site.actor(),site.id(),1,site.declarer(),"lawful own farm-barrel cell, not public or another private site",new BlockPos(4,64,0),new BlockPos(3,64,0),1);s.putBarrelRight(right);
        var selected=new AtomicReference<String>();var offered=new AtomicReference<Map<String,String>>();var captured=new AtomicReference<byte[]>();var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/",exchange->{captured.set(exchange.getRequestBody().readAllBytes());var probs=new JsonObject();offered.get().keySet().forEach(k->probs.addProperty(k,k.equals(selected.get())?1:0));
            var body=("{\"model\":\"jev-1.13.0\",\"answers\":{\"action\":{\"type\":\"choice\",\"choice\":\""+selected.get()+"\",\"confidence\":1,\"probabilities\":"+probs+"}},\"usage\":{\"input_tokens\":3,\"output_tokens\":1}}").getBytes(StandardCharsets.UTF_8);exchange.sendResponseHeaders(200,body.length);try(var out=exchange.getResponseBody()){out.write(body);}});server.start();
        try(var client=new dev.zyzy.jev.network.JevHttpClient(URI.create("http://127.0.0.1:"+server.getAddress().getPort()),"barrel-local-only","jev-1.13.0",java.time.Duration.ofSeconds(2))){
            int largest=0;var actions=List.of("PREPARE_FARM_BARREL","CRAFT_OAK_SLABS","CRAFT_BARREL","PLACE_BARREL");
            for(int stage=0;stage<4;stage++){
                if(stage==1)s.adoptForBarrel(site.actor(),site.id(),1,20);
                var bag=new SimpleInventory(8);if(stage<2)bag.setStack(0,new ItemStack(Items.OAK_PLANKS,9));
                if(stage==2){bag.setStack(0,new ItemStack(Items.OAK_PLANKS,6));bag.setStack(1,new ItemStack(Items.OAK_SLAB,6));}
                if(stage==3){bag.setStack(1,new ItemStack(Items.OAK_SLAB,4));bag.setStack(2,new ItemStack(Items.BARREL));}
                var purpose=s.purpose(site.actor());var facts=new LinkedHashMap<>(WoodToolWork.observation(site.actor(),30,Map.of("healthHp",20),bag,site,purpose,s.recent(site.actor()),"fixture-executable-separate-action"));
                WoodToolWork.observedExecutionFacts(bag,site,true,true,false,false,false,facts);
                facts.put("physicalActions",stage==0?Map.of():Map.of(actions.get(stage),WoodToolWork.actionFacts(stage==3?right.foot():site.tableFoot(),stage==3?right.target():site.table(),stage==3?net.minecraft.block.Blocks.AIR.getDefaultState():net.minecraft.block.Blocks.CRAFTING_TABLE.getDefaultState(),stage==3?2:-1)));
                WoodToolWork.barrelFacts(facts,site.actor(),purpose,s);var choices=new LinkedHashMap<>(WoodToolWork.choices(site,purpose,WoodToolWork.seeds(bag)));choices.put(actions.get(stage),WoodToolWork.BARREL_CHOICES.get(actions.get(stage)));offered.set(choices);
                for(var choice:choices.keySet()){
                    selected.set(choice);assertEquals(choice,client.evaluateChoice(facts,choices,WoodToolWork.INSTRUCTIONS+WoodToolWork.BARREL_INSTRUCTIONS).get(3,TimeUnit.SECONDS).choice());
                    largest=Math.max(largest,captured.get().length);assertTrue(captured.get().length<=32768);var wire=JsonParser.parseString(new String(captured.get(),StandardCharsets.UTF_8)).getAsJsonObject();
                    assertEquals(choices.keySet(),wire.getAsJsonObject("questions").getAsJsonObject("action").getAsJsonObject("criteria").keySet());
                    var own=wire.getAsJsonObject("state");assertEquals(site.actor().toString(),own.get("actor").getAsString());assertEquals(8,own.getAsJsonArray("ownInventory").size());
                    assertEquals(right.id().toString(),own.getAsJsonObject("farmBarrel").getAsJsonObject("placementRight").get("id").getAsString());assertEquals("UP",own.getAsJsonObject("farmBarrel").get("opening").getAsString());
                    assertFalse(choices.containsKey("CRAFT_HOE"));assertFalse(choices.containsKey("TILL_ONE"));
                }
            }System.out.println("farm-barrel-full-wire-sample-bytes="+largest);
        }finally{server.stop(0);}
    }
    void manufactureReview(){
        var site=site();var facts=WoodToolWork.observation(site.actor(),100,Map.of("healthHp",20),new SimpleInventory(8),site,null,List.of(),"separate routes");
        var options=Map.of("WAIT","No work","PLAN_MAKE_FOR_SALE","Choose your own manufacture preference");var review=new WoodToolWork.PersonalReview();
        assertTrue(review.needsReview(facts,options,site.city(),0));
        assertTrue(review.needsReview(facts,options,site.city(),0),"An unanswered/failed attempt does not confirm a stable decision; caller still owns the 200Tick cooldown");
        review.answered(facts,options,site.city(),0);assertFalse(review.needsReview(facts,options,site.city(),0),"A valid WAIT confirms the original captured facts");
        var later=new LinkedHashMap<>(facts);later.put("captureTick",10000);later.put("recentOwnResults",List.of("WAIT"));assertFalse(review.needsReview(later,options,site.city(),0));
        later.put("pendingMeal",true);assertTrue(review.needsReview(later,options,site.city(),0),"New actual needs remain independently reviewable");
    }
    void saleSaved(){
        var s=new WoodToolState();var site=site();s.putSite(site);s.adoptForSale(site.actor(),site.id(),1,20);
        assertEquals(WoodToolState.Goal.MAKE_FOR_SALE,s.purpose(site.actor()).goal());assertNull(s.purpose(site.actor()).crop());
        var observed=WoodToolWork.ownPreparation(site.actor(),site.city(),20,new SimpleInventory(8),s);
        assertNull(((Map<?,?>)observed.get("purpose")).get("crop"),"A sale preference carries no invented crop in the actual personal material context");
        var saved=s.writeNbt(new NbtCompound(),lookup);assertFalse(saved.getList("purposes",10).getCompound(0).contains("crop"));
        var reload=WoodToolState.read(saved,lookup);assertTrue(reload.writable());assertEquals(s.purpose(site.actor()),reload.purpose(site.actor()));
        assertThrows(IllegalArgumentException.class,()->reload.adoptForSale(site.actor(),site.id(),1,21));
        reload.drop(site.actor(),22);reload.adopt(site.actor(),site.id(),1,CityRegistryState.CropType.CARROT,23);
        assertThrows(IllegalArgumentException.class,()->reload.adoptForSale(site.actor(),site.id(),1,24));
        assertEquals(CityRegistryState.CropType.CARROT,reload.purpose(site.actor()).crop());
    }
    void toolRound(){
        var s=new WoodToolState();var actor=UUID.randomUUID();var id=UUID.randomUUID();
        var round=new WoodToolState.MarketRound(id,UUID.randomUUID(),"buyer",2,2,3,List.of(new WoodToolState.MarketStep(20,"BUY","ACCEPT",UUID.randomUUID())),0,-3,7,2);
        s.marketResult(actor,null,21,"traded",round);var n=s.writeNbt(new NbtCompound(),lookup);var read=WoodToolState.read(n,lookup);
        assertTrue(read.writable());assertEquals(n,read.writeNbt(new NbtCompound(),lookup));
        var saved=read.recent(actor).getFirst().market();assertEquals(7,saved.hoeDamage());assertEquals(2,saved.movedWoodenHoes());
        assertEquals(0,saved.movedOakPlanks());assertEquals("minecraft:wooden_hoe",saved.facts().get("item"));
    }
    void saved(){
        var s=new WoodToolState();var site=site();s.putSite(site);assertNull(s.purpose(site.actor()),"Rights never create a plan");s.adopt(site.actor(),site.id(),1,CityRegistryState.CropType.WHEAT,20);
        var n=s.writeNbt(new NbtCompound(),lookup);var read=WoodToolState.read(n,lookup);assertTrue(read.writable());assertEquals(site,read.site(site.id()));assertEquals(s.purpose(site.actor()),read.purpose(site.actor()));assertEquals(n,read.writeNbt(new NbtCompound(),lookup));
        var changed=new WoodToolState.UseSite(site.id(),site.city(),site.actor(),site.declarer(),site.basis(),site.table(),site.tableFoot(),site.tile(),site.tileFoot(),2,false);read.putSite(changed);assertNull(read.purpose(site.actor()));
        var restored=new WoodToolState.UseSite(site.id(),site.city(),site.actor(),site.declarer(),site.basis(),site.table(),site.tableFoot(),site.tile(),site.tileFoot(),3,true);read.putSite(restored);assertNull(read.purpose(site.actor()),"Regranting the same coordinates never restores consent");
        var bad=n.copy();bad.getList("purposes",10).getCompound(0).putLong("siteVersion",2);var locked=WoodToolState.read(bad,lookup);assertFalse(locked.writable());assertEquals(bad,locked.writeNbt(new NbtCompound(),lookup));
        var duplicate=n.copy();duplicate.getList("sites",10).add(duplicate.getList("sites",10).getCompound(0).copy());assertFalse(WoodToolState.read(duplicate,lookup).writable());
        read.adopt(site.actor(),site.id(),3,CityRegistryState.CropType.CARROT,21);read.drop(site.actor(),22);assertNull(read.purpose(site.actor()));
        var registry=new CityRegistryState();var city=registry.create("tools",BlockPos.ORIGIN,32,"plains",false);var scoped=new WoodToolState.UseSite(site.id(),city.id(),site.actor(),site.declarer(),site.basis(),site.table(),site.tableFoot(),site.tile(),site.tileFoot(),1,true);
        var original=new WoodToolState();original.putSite(scoped);original.adopt(scoped.actor(),scoped.id(),1,CityRegistryState.CropType.WHEAT,30);var saved=original.writeNbt(new NbtCompound(),lookup);
        var ordinary=WoodToolState.read(saved,lookup);ordinary.retainKnowledge(registry);assertNotNull(ordinary.purpose(scoped.actor()),"Ordinary reload has boot epoch zero");
        var separate=CityRegistryState.fromNbt(registry.writeNbt(new NbtCompound(),lookup),lookup);separate.foodEnabled("tools",true);assertNotNull(ordinary.purpose(scoped.actor()),"Another registry instance cannot revoke this world's plan");
        registry.foodEnabled("tools",true);assertNull(ordinary.purpose(scoped.actor()),"A loaded plan sees actual known changes");registry.foodEnabled("tools",false);
        var late=WoodToolState.read(saved,lookup);late.retainKnowledge(registry);assertNull(late.purpose(scoped.actor()),"First lookup after a change-back cannot revive an old plan");
        var supply=new WoodToolState();supply.published(site.actor(),40);var request=UUID.randomUUID();var round=new WoodToolState.MarketRound(UUID.randomUUID(),UUID.randomUUID(),"seller",8,4,null,List.of(new WoodToolState.MarketStep(41,"ASK_RECEIVED","ASK_8",request),new WoodToolState.MarketStep(42,"LOT","SELL_4",request),new WoodToolState.MarketStep(43,"PRICE_PERMISSION","WAIT",request),new WoodToolState.MarketStep(43,"PRICE_CONDITIONAL","PRICE_128",request)),0,0);supply.marketResult(site.actor(),null,44,"seller-wait",round);
        var supplyNbt=supply.writeNbt(new NbtCompound(),lookup);var supplyRead=WoodToolState.read(supplyNbt,lookup);assertTrue(supplyRead.writable());assertEquals(supplyNbt,supplyRead.writeNbt(new NbtCompound(),lookup));assertNull(supplyRead.forActor(site.actor()),"Seller history needs no crop site or plan");assertNull(supplyRead.recent(site.actor()).getLast().market().price(),"A conditional price after WAIT is not a public quote");
        assertNull(site.tablePlacementBasis(),"Old declarations never grant placement rights");var placing=new WoodToolState.UseSite(site.id(),site.city(),site.actor(),site.declarer(),site.basis(),site.table(),site.tableFoot(),site.tile(),site.tileFoot(),1,true,"owner permits this exact empty cell and support, and subsequent personal use");var placement=new WoodToolState();placement.putSite(placing);var placementNbt=placement.writeNbt(new NbtCompound(),lookup);assertEquals(placing,WoodToolState.read(placementNbt,lookup).site(site.id()));var malformed=placementNbt.copy();malformed.getList("sites",10).getCompound(0).putInt("tablePlacementBasis",1);assertFalse(WoodToolState.read(malformed,lookup).writable());
    }
    private SimpleInventory inventory(){var bag=new SimpleInventory(8);bag.setStack(0,new ItemStack(Items.CARROT));bag.setStack(1,new ItemStack(Items.POTATO));bag.setStack(2,new ItemStack(Items.BEETROOT_SEEDS));bag.setStack(3,new ItemStack(Items.WHEAT_SEEDS));bag.setStack(4,new ItemStack(Items.OAK_PLANKS,3));bag.setStack(5,new ItemStack(Items.STICK));bag.setStack(6,new ItemStack(Items.IRON_HOE));var named=new ItemStack(Items.BREAD,2);named.set(net.minecraft.component.DataComponentTypes.CUSTOM_NAME,net.minecraft.text.Text.literal("private food stays private"));bag.setStack(7,named);return bag;}
    private Map<String,Object> personalFacts(SimpleInventory bag){var foods=new TreeMap<String,Integer>();for(var item:List.of(Items.CARROT,Items.POTATO,Items.BEETROOT,Items.BREAD,Items.WHEAT,Items.WHEAT_SEEDS,Items.BEETROOT_SEEDS))foods.put(Registries.ITEM.getId(item).toString(),bag.count(item));return Map.of("healthHp",20,"maxHealthHp",20,"publicCargo",0,"pendingMeal",true,"ownFoodMaterials",foods,"ownFoodPlan",Map.of("goal","FEED_SELF","revision",3),"ownHunger",new ResidentHungerObservation(true,600,100,net.minecraft.world.Difficulty.HARD).facts(),"ownEmeralds",0);}
    void materials(){
        var site=site();var bag=inventory();var seeds=WoodToolWork.seeds(bag);assertEquals(4,seeds.size());var choices=WoodToolWork.choices(site,null,seeds);assertEquals(Set.of("WAIT"),choices.keySet(),"Pure inventory facts never stand in for current native route/site eligibility");
        var observed=WoodToolWork.observation(site.actor(),100,personalFacts(bag),bag,site,null,List.of(),"READY_CURRENT_SITE");
        assertEquals(0,observed.get("ownEmeralds"));assertEquals(8,((List<?>)observed.get("ownInventory")).size());assertEquals(true,observed.get("hasUsableHoe"));assertTrue(observed.toString().contains("private food stays private"));assertTrue(observed.containsKey("futureHarvest"));assertNull(observed.get("futureHarvest"));
        assertEquals(0,bag.count(Items.EMERALD));assertEquals(3,bag.count(Items.OAK_PLANKS));
        assertEquals(0,WoodToolWork.seeds(bag,1).get(CityRegistryState.CropType.CARROT));assertEquals(-1,WoodToolWork.seeds(bag,2).get(CityRegistryState.CropType.CARROT));
        var purpose=new WoodToolState.Purpose(site.actor(),site.id(),1,CityRegistryState.CropType.CARROT,100);assertEquals(Set.of("WAIT","DROP_USE"),WoodToolWork.choices(site,purpose,seeds).keySet());
        assertEquals(Set.of("WAIT"),WoodToolWork.choices(null,null,seeds).keySet());assertEquals(Set.of("WAIT"),WoodToolWork.choices(site,null,WoodToolWork.seeds(new SimpleInventory(8))).keySet());
        var empty=new SimpleInventory(8);assertEquals(8,WoodToolWork.referenceNeed(empty,false,true));empty.setStack(0,new ItemStack(Items.CRAFTING_TABLE));assertEquals(4,WoodToolWork.referenceNeed(empty,false,true));empty.setStack(1,new ItemStack(Items.STICK,2));assertEquals(2,WoodToolWork.referenceNeed(empty,false,true));empty.setStack(2,new ItemStack(Items.IRON_HOE));assertEquals(0,WoodToolWork.referenceNeed(empty,false,true),"Other usable hoes never manufacture a material deficit");
        empty.setStack(0,ItemStack.EMPTY);empty.setStack(2,new ItemStack(Items.WOODEN_HOE));empty.setStack(3,new ItemStack(Items.OAK_PLANKS,4));assertEquals(0,WoodToolWork.referenceNeed(empty,false,true),"A current usable wooden hoe needs no table even with four boards and an authorized empty site");empty.getStack(2).setDamage(1);assertEquals(0,WoodToolWork.referenceNeed(empty,false,true));empty.getStack(2).setDamage(empty.getStack(2).getMaxDamage());assertEquals(6,WoodToolWork.referenceNeed(empty,false,true),"An exhausted hoe cannot prepare the tile");
    }
    void wire()throws Exception{
        var prior=site();var site=new WoodToolState.UseSite(prior.id(),prior.city(),prior.actor(),prior.declarer(),"权".repeat(256),prior.table(),prior.tableFoot(),prior.tile(),prior.tileFoot(),1,true,"放".repeat(256));var bag=new SimpleInventory(8);bag.setStack(0,new ItemStack(Items.WHEAT_SEEDS));bag.setStack(1,new ItemStack(Items.OAK_PLANKS,2));bag.setStack(2,new ItemStack(Items.EMERALD));bag.setStack(3,new ItemStack(Items.OAK_LOG));bag.setStack(4,new ItemStack(Items.OAK_SAPLING));var named=new ItemStack(Items.BREAD,4);named.set(net.minecraft.component.DataComponentTypes.CUSTOM_NAME,net.minecraft.text.Text.literal("private food stays private"));bag.setStack(5,named);bag.setStack(6,new ItemStack(Items.DIRT,64));bag.setStack(7,new ItemStack(Items.POTATO));
        var s=new WoodToolState();s.putSite(site);s.adopt(site.actor(),site.id(),1,CityRegistryState.CropType.WHEAT,10);for(int i=0;i<4;i++){var id=UUID.randomUUID();var steps=List.of(new WoodToolState.MarketStep(20+i*10,"ASK_RECEIVED","ASK_8",id),new WoodToolState.MarketStep(21+i*10,"LOT","SELL_8",id),new WoodToolState.MarketStep(22+i*10,"PRICE_PERMISSION","PROCEED",id),new WoodToolState.MarketStep(22+i*10,"PRICE_CONDITIONAL","PRICE_128",id),new WoodToolState.MarketStep(23+i*10,"BUYER_RESPONSE","WAIT",id));s.marketResult(site.actor(),null,24+i*10,"buyer-wait",new WoodToolState.MarketRound(id,UUID.randomUUID(),"seller",8,8,128,steps,0,0));}
        var personal=new LinkedHashMap<>(personalFacts(bag));personal.put("ownEmeralds",bag.count(Items.EMERALD));var state=new LinkedHashMap<>(WoodToolWork.observation(site.actor(),100,personal,bag,site,s.purpose(site.actor()),s.recent(site.actor()),"NOTREADY_or_unknown:preparation-route-or-site"));WoodToolWork.observedExecutionFacts(bag,site,true,true,false,false,true,state);
        var offers=new ArrayList<dev.zyzy.jev.city.economy.EmeraldWoodMarket.Offer>();var offerFacts=new LinkedHashMap<String,Object>();for(int i=0;i<4;i++){var offer=new dev.zyzy.jev.city.economy.EmeraldWoodMarket.Offer(UUID.randomUUID(),site.city(),UUID.randomUUID(),UUID.randomUUID(),90,0);offers.add(offer);offerFacts.put("O"+i,offer.facts());}state.put("publicBoardOffers",offerFacts);state.put("physicalActions",Map.of("CRAFT_STICKS",WoodToolWork.actionFacts(site.tableFoot(),site.table(),net.minecraft.block.Blocks.CRAFTING_TABLE.getDefaultState(),-1)));
        var base=new LinkedHashMap<>(WoodToolWork.choices(site,s.purpose(site.actor()),WoodToolWork.seeds(bag)));base.put("CRAFT_STICKS","Independently approve one CRAFT_STICKS only at its original authorized site and foot, with actual current items; no next action or income is approved.");var choices=WoodToolWork.marketChoices(base,true,offers);assertEquals(36,choices.size());assertFalse(choices.containsKey("CRAFT_HOE"));assertFalse(choices.containsKey("TILL_ONE"));var captured=new AtomicReference<byte[]>();var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/",exchange->{captured.set(exchange.getRequestBody().readAllBytes());var probabilities=new JsonObject();choices.keySet().forEach(k->probabilities.addProperty(k,k.equals("WAIT")?1:0));var body=("{\"model\":\"jev-1.13.0\",\"answers\":{\"action\":{\"type\":\"choice\",\"choice\":\"WAIT\",\"confidence\":1,\"probabilities\":"+probabilities+"}},\"usage\":{\"input_tokens\":10,\"output_tokens\":1}}").getBytes(StandardCharsets.UTF_8);exchange.getResponseHeaders().set("Content-Type","application/json");exchange.sendResponseHeaders(200,body.length);try(var out=exchange.getResponseBody()){out.write(body);}});server.start();
        try(var client=new dev.zyzy.jev.network.JevHttpClient(URI.create("http://127.0.0.1:"+server.getAddress().getPort()),"local-test-secret","jev-1.13.0",java.time.Duration.ofSeconds(2))){
            assertEquals("WAIT",client.evaluateChoice(state,choices,WoodToolWork.INSTRUCTIONS).get(3,TimeUnit.SECONDS).choice());assertTrue(captured.get().length<=32768);var json=JsonParser.parseString(new String(captured.get(),StandardCharsets.UTF_8)).getAsJsonObject();assertEquals(choices.keySet(),json.getAsJsonObject("questions").getAsJsonObject("action").getAsJsonObject("criteria").keySet());assertEquals(8,json.getAsJsonObject("state").getAsJsonArray("ownInventory").size());assertEquals(4,json.getAsJsonObject("state").getAsJsonArray("recentOwnResults").size());assertEquals(4,json.getAsJsonObject("state").getAsJsonObject("publicBoardOffers").size());assertTrue(json.getAsJsonObject("state").get("futureHarvest").isJsonNull());var readiness=json.getAsJsonObject("state").getAsJsonObject("siteReadiness");assertFalse(readiness.get("preparationRoute").getAsBoolean());assertTrue(readiness.get("saleManufactureRoute").getAsBoolean());assertTrue(json.getAsJsonObject("state").get("currentManufactureRoute").getAsBoolean());System.out.println("wood-tool-b3-complete-wire-bytes="+captured.get().length);
        }finally{server.stop(0);}
    }
}
