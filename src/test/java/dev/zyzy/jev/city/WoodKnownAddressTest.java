package dev.zyzy.jev.city;

import java.lang.reflect.InvocationTargetException;
import java.util.*;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.block.Blocks;
import net.minecraft.nbt.*;
import net.minecraft.registry.*;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class WoodKnownAddressTest {
    @Test void legacyResourceRemainsUnpublished() throws Throwable { run("legacy"); }
    @Test void explicitlyPublishedAddressSurvivesNormalCodec() throws Throwable { run("noticeSaved"); }
    @Test void malformedNoticeLocksAndPreservesOriginalData() throws Throwable { run("malformedNotice"); }
    @Test void publicationLifecycleIsIndependentOfObservedResourceFacts() throws Throwable { run("publicationLifecycle"); }
    @Test void reviewUsesRealOwnItemsAndPurposeButNotClockOrHiddenRenewal() throws Throwable { run("review"); }
    @Test void completeOrdinaryObservationAndAllGoOptionsReachLocalHttp() throws Throwable { run("wire"); }
    private void run(String method) throws Throwable {
        var runtime=Class.forName("dev.zyzy.jev.city.economy.EmeraldCodecTestRuntime");
        var invoke=runtime.getDeclaredMethod("run",String.class,String.class);invoke.setAccessible(true);
        try{invoke.invoke(null,"dev.zyzy.jev.city.WoodKnownAddressChecks",method);}catch(InvocationTargetException e){throw e.getCause();}
    }
}
class WoodKnownAddressChecks {
    private static RegistryWrapper.WrapperLookup lookup;
    static void initializeRegistries(){SharedConstants.createGameVersion();Bootstrap.initialize();lookup=BuiltinRegistries.createWrapperLookup();}
    private NbtCompound saved(){
        var root=new NbtCompound();root.putInt("schema",1);root.put("results",new NbtList());
        var row=new NbtCompound();row.putUuid("id",UUID.fromString("00000000-0000-0000-0000-000000000074"));row.putUuid("city",UUID.randomUUID());row.putUuid("declarer",UUID.randomUUID());
        row.putString("basis","public-natural:original finite tree use");var base=new BlockPos(0,70,0);row.putLong("center",base.asLong());row.putLong("work",base.east().asLong());row.putLong("plant",base.asLong());row.putLong("version",1);
        var log=new NbtCompound();log.putLong("pos",base.asLong());log.putString("state",Blocks.OAK_LOG.getDefaultState().toString());var logs=new NbtList();logs.add(log);row.put("logs",logs);
        var rows=new NbtList();rows.add(row);root.put("resources",rows);return root;
    }
    private NbtCompound notice(){var n=new NbtCompound();n.putLong("point",new BlockPos(1,70,0).asLong());n.putString("basis","Initial charter explicitly publishes this work address to current city members");n.putLong("version",1);n.putLong("publishedTick",30);n.putBoolean("active",true);return n;}
    void legacy(){var n=saved();var state=WoodMaterialState.read(n,lookup);assertTrue(state.writable());assertEquals(n,state.writeNbt(new NbtCompound(),lookup));}
    void noticeSaved(){var n=saved();n.getList("resources",10).getCompound(0).put("addressNotice",notice());var state=WoodMaterialState.read(n,lookup);assertTrue(state.writable());assertEquals(n,state.writeNbt(new NbtCompound(),lookup),"A real explicitly published notice must survive the ordinary schema1 codec");}
    void malformedNotice(){
        var broken=new ArrayList<NbtElement>();broken.add(NbtString.of("not-a-notice"));
        var wrongTick=notice();wrongTick.putString("publishedTick","unknown");broken.add(wrongTick);
        var extra=notice();extra.putInt("stock",1);broken.add(extra);
        var wrongPoint=notice();wrongPoint.putLong("point",BlockPos.ORIGIN.asLong());broken.add(wrongPoint);
        var wrongBoolean=notice();wrongBoolean.putByte("active",(byte)2);broken.add(wrongBoolean);
        for(var bad:broken){var n=saved();n.getList("resources",10).getCompound(0).put("addressNotice",bad);var state=WoodMaterialState.read(n,lookup);assertFalse(state.writable(),"Malformed publication must not turn into absent/default authorized state");assertEquals(n,state.writeNbt(new NbtCompound(),lookup));}
    }
    private WoodMaterialState.Resource resource(){var state=WoodMaterialState.read(saved(),lookup);return state.forCity(state.resource(UUID.fromString("00000000-0000-0000-0000-000000000074")).city()).getFirst();}
    void publicationLifecycle(){
        var old=resource();assertNull(old.addressNotice());var published=old.publishAddress("initial charter openly announces the original work address",30);var notice=published.addressNotice();assertEquals(1,notice.version());assertTrue(notice.active());assertSame(published,published.publishAddress(notice.basis(),1000));
        var renewal=published.enableRenewal("public-natural:explicit limited planted column").planted(UUID.randomUUID(),31).retired(old.center());var observed=renewal.observed(Set.of(),Map.of(old.plant(),Blocks.OAK_LOG.getDefaultState().toString()),32);
        assertEquals(notice,renewal.addressNotice());assertEquals(notice,observed.addressNotice());assertNotEquals(published,observed,"An old execution permit cannot rebase across actual facts");
        assertEquals(WoodMaterialWork.addressFacts(published,Vec3d.ZERO),WoodMaterialWork.addressFacts(observed,Vec3d.ZERO),"Those hidden fact changes cannot become remote address knowledge");
        var withdrawn=observed.withdrawAddress();assertFalse(withdrawn.addressNotice().active());assertEquals(2,withdrawn.addressNotice().version());assertEquals(30,withdrawn.addressNotice().publishedTick());assertSame(withdrawn,withdrawn.withdrawAddress());
        var republished=withdrawn.publishAddress(notice.basis(),90);assertEquals(3,republished.addressNotice().version());assertNotEquals(notice,republished.addressNotice());assertEquals(90,republished.addressNotice().publishedTick());
        assertThrows(IllegalArgumentException.class,()->old.publishAddress(" ",1));assertThrows(IllegalArgumentException.class,()->old.publishAddress("x".repeat(257),1));
    }
    private WoodToolState.UseSite site(UUID actor,UUID city){return new WoodToolState.UseSite(UUID.randomUUID(),city,actor,UUID.randomUUID(),"explicit original one-tile rights",new BlockPos(5,70,0),new BlockPos(6,70,0),new BlockPos(5,69,2),new BlockPos(6,70,2),1,true,"separate actual empty table cell use consent");}
    private Map<String,Object> personal(){return new LinkedHashMap<>(Map.of("healthHp",20F,"pendingMeal",false,"ownFoodPlan",Map.of("goal","FEED_SELF","revision",1),"ownHunger",Map.of("difficulty","NORMAL","progress",0.5),"ownEmeralds",2,"ownFoodMaterials",Map.of("carrot",1)));}
    void review(){
        var state=WoodMaterialState.read(saved(),lookup);var r=resource().publishAddress("initial charter publishes this address",30);var actor=UUID.randomUUID();var bag=new SimpleInventory(8);bag.setStack(0,new ItemStack(Items.EMERALD,2));var facts=personal();var own=new WoodToolState();var site=site(actor,r.city());own.putSite(site);
        var prep=WoodToolWork.ownPreparation(actor,r.city(),40,bag,own);assertTrue((Boolean)prep.get("known"));assertNull(prep.get("purpose"));assertNull(((Map<?,?>)prep.get("materialNeed")).get("referenceMissingPlanks"),"Explicit placement rights do not make a remote table observed");
        var first=WoodMaterialWork.addressReview(actor,r.city(),0,r,bag,facts,prep);assertTrue(state.addressNeedsReview(first));state.reviewedAddresses(List.of(first));assertFalse(state.addressNeedsReview(first));
        facts.put("captureTick",9000);facts.put("recentResults",List.of("WAIT","arrived-no-resource-facts-read"));facts.put("ownFoodPlan",Map.of("goal","FEED_SELF","revision",99));facts.put("ownHunger",Map.of("difficulty","NORMAL","progress",0.99));
        var changed=r.enableRenewal("public-natural:later local column rights");assertFalse(state.addressNeedsReview(WoodMaterialWork.addressReview(actor,r.city(),0,changed,bag,facts,prep)));
        own.adopt(actor,site.id(),1,CityRegistryState.CropType.CARROT,41);prep=WoodToolWork.ownPreparation(actor,r.city(),42,bag,own);assertEquals(site.id().toString(),((Map<?,?>)prep.get("purpose")).get("site"));var adopted=WoodMaterialWork.addressReview(actor,r.city(),0,changed,bag,facts,prep);assertTrue(state.addressNeedsReview(adopted));state.reviewedAddresses(List.of(adopted));
        own.adopt(actor,site.id(),1,CityRegistryState.CropType.CARROT,43);assertFalse(state.addressNeedsReview(WoodMaterialWork.addressReview(actor,r.city(),0,changed,bag,facts,WoodToolWork.ownPreparation(actor,r.city(),44,bag,own))));
        own.drop(actor,45);assertTrue(state.addressNeedsReview(WoodMaterialWork.addressReview(actor,r.city(),0,r,bag,facts,WoodToolWork.ownPreparation(actor,r.city(),46,bag,own))));
        bag.setStack(1,new ItemStack(Items.IRON_HOE));var withHoe=WoodToolWork.ownPreparation(actor,r.city(),46,bag,own);assertEquals(0,((Map<?,?>)withHoe.get("materialNeed")).get("referencePlanksNeeded"));assertTrue(state.addressNeedsReview(WoodMaterialWork.addressReview(actor,r.city(),0,r,bag,facts,withHoe)));
        var untouched=new WoodMaterialState.Resource(UUID.randomUUID(),r.city(),r.declarer(),r.basis(),r.center(),r.work(),r.plant(),r.logs(),1).publishAddress("another actually published address",30);assertTrue(state.addressNeedsReview(WoodMaterialWork.addressReview(actor,r.city(),0,untouched,bag,facts,withHoe)),"Only displayed addresses are marked, not the rest of the public window");
        assertTrue(WoodMaterialState.read(state.writeNbt(new NbtCompound(),lookup),lookup).addressNeedsReview(first),"Boot baseline is not persistent personal memory");
    }
    void wire()throws Exception{
        var original=resource();var actor=UUID.randomUUID();var bag=new SimpleInventory(8);bag.setStack(0,new ItemStack(Items.EMERALD,2));bag.setStack(1,new ItemStack(Items.CARROT));var tools=new WoodToolState();var site=site(actor,original.city());tools.putSite(site);tools.adopt(actor,site.id(),1,CityRegistryState.CropType.CARROT,40);
        var shown=new ArrayList<WoodMaterialState.Resource>();for(int i=0;i<4;i++)shown.add(new WoodMaterialState.Resource(UUID.randomUUID(),original.city(),original.declarer(),original.basis(),original.center(),original.work(),original.plant(),original.logs(),1).publishAddress("公".repeat(256),30));
        var history=new ArrayList<WoodMaterialState.Result>();for(int i=0;i<64;i++)history.add(new WoodMaterialState.Result(actor,original.id(),i,"HARVEST","x".repeat(100),Map.of("minecraft:oak_log",512),Map.of("minecraft:oak_log",512)));
        var state=WoodMaterialWork.addressObservation(actor,50,personal(),bag,WoodToolWork.ownPreparation(actor,original.city(),50,bag,tools),shown,Vec3d.ZERO,history);var options=WoodMaterialWork.addressOptions(shown.size());
        var captured=new java.util.concurrent.atomic.AtomicReference<byte[]>();var server=com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/",exchange->{captured.set(exchange.getRequestBody().readAllBytes());var probabilities=new com.google.gson.JsonObject();options.keySet().forEach(k->probabilities.addProperty(k,k.equals("WAIT")?1:0));var body=("{\"model\":\"jev-1.13.0\",\"answers\":{\"action\":{\"type\":\"choice\",\"choice\":\"WAIT\",\"confidence\":1,\"probabilities\":"+probabilities+"}},\"usage\":{\"input_tokens\":10,\"output_tokens\":1}}").getBytes(java.nio.charset.StandardCharsets.UTF_8);exchange.getResponseHeaders().set("Content-Type","application/json");exchange.sendResponseHeaders(200,body.length);try(var out=exchange.getResponseBody()){out.write(body);}});server.start();
        try(var client=new dev.zyzy.jev.network.JevHttpClient(java.net.URI.create("http://127.0.0.1:"+server.getAddress().getPort()),"local-test-secret","jev-1.13.0",java.time.Duration.ofSeconds(2))){
            assertEquals("WAIT",client.evaluateChoice(state,options,WoodMaterialWork.ADDRESS_INSTRUCTIONS).get(3,java.util.concurrent.TimeUnit.SECONDS).choice());assertTrue(captured.get().length<=32768);var json=com.google.gson.JsonParser.parseString(new String(captured.get(),java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();var sent=json.getAsJsonObject("state");assertEquals(options.keySet(),json.getAsJsonObject("questions").getAsJsonObject("action").getAsJsonObject("criteria").keySet());assertEquals(64,sent.getAsJsonArray("recentResults").size());assertEquals(4,sent.getAsJsonObject("knownWoodAddresses").size());assertEquals(site.id().toString(),sent.getAsJsonObject("ownPreparation").getAsJsonObject("purpose").get("site").getAsString());assertTrue(sent.getAsJsonObject("ownPreparation").getAsJsonObject("materialNeed").get("referenceMissingPlanks").isJsonNull());
            for(var row:sent.getAsJsonObject("knownWoodAddresses").entrySet()){var address=row.getValue().getAsJsonObject();assertTrue(address.get("currentResourceState").isJsonNull());assertEquals(Set.of("resourceId","source","point","basis","version","publishedTick","audience","distance","currentResourceState","observationNotGuaranteed"),address.keySet());}System.out.println("wood-known-address-complete-wire-bytes="+captured.get().length);
        }finally{server.stop(0);}
    }
}
