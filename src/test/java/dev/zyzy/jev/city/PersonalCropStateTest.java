package dev.zyzy.jev.city;

import java.lang.reflect.InvocationTargetException;
import java.util.UUID;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.*;
import net.minecraft.registry.*;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PersonalCropStateTest {
    @Test void unknownStandingFieldIsPreservedAndLocksNewActions() throws Throwable { run("unknownStanding"); }
    @Test void growingPlanAndWaitNeedNewFactsBeforeAnotherChoice() throws Throwable { run("review"); }
    @Test void explicitCropRightsLoadWithoutInventingAResidentPlan() throws Throwable { run("rights"); }
    @Test void standingCropSurvivesDropRevocationAndHistoryTrimming() throws Throwable { run("standing"); }
    @Test void publicRegistrationCannotClaimAnExplicitPrivateCropCell() throws Throwable { run("publicConflict"); }
    @Test void productionPreferenceAndPrivateResultsReachActualLocalHttp() throws Throwable { run("wire"); }
    private void run(String method) throws Throwable {
        var r=Class.forName("dev.zyzy.jev.city.economy.EmeraldCodecTestRuntime").getDeclaredMethod("run",String.class,String.class);r.setAccessible(true);
        try {r.invoke(null,"dev.zyzy.jev.city.PersonalCropStateChecks",method);} catch(InvocationTargetException e){throw e.getCause();}
    }
}
class PersonalCropStateChecks {
    static RegistryWrapper.WrapperLookup lookup;
    static void initializeRegistries(){SharedConstants.createGameVersion();Bootstrap.initialize();lookup=BuiltinRegistries.createWrapperLookup();}
    void standing(){
        var s=new WoodToolState();var actor=UUID.randomUUID();var id=UUID.randomUUID();
        var site=new WoodToolState.UseSite(id,UUID.randomUUID(),actor,UUID.randomUUID(),"prepare",new BlockPos(2,64,0),new BlockPos(1,64,0),new BlockPos(0,63,0),new BlockPos(0,64,1),1,true);
        s.putSite(site);s.adopt(actor,id,1,CityRegistryState.CropType.POTATO,1);var n=s.writeNbt(new NbtCompound(),lookup);n.putInt("schema",2);
        n.getList("sites",10).getCompound(0).putString("personalCropBasis","private produce");n.getList("purposes",10).getCompound(0).putString("goal","PERSONAL_CROP_ONE");
        var planted=new NbtCompound();planted.putUuid("site",id);planted.putUuid("actor",actor);planted.putString("crop","potato");planted.putLong("siteVersion",1);planted.putLong("tick",2);planted.putBoolean("intact",true);var plants=new NbtList();plants.add(planted);n.put("plantings",plants);
        var loaded=WoodToolState.read(n,lookup);assertTrue(loaded.writable());assertEquals("PERSONAL_CROP_ONE",loaded.purpose(actor).facts().get("goal"));
        loaded.prepared(actor);assertNotNull(loaded.purpose(actor),"Tilling is not permission to plant or deletion of production preference");loaded.drop(actor,3);
        for(int i=0;i<70;i++)loaded.noteWait(actor,id,4+i);
        var saved=loaded.writeNbt(new NbtCompound(),lookup);assertEquals(1,saved.getList("plantings",10).size(),"Standing ownership is not recent-result history");
        var restored=WoodToolState.read(saved,lookup);assertTrue(restored.writable());assertNull(restored.purpose(actor));
        var owned=restored.site(id);restored.putSite(new WoodToolState.UseSite(id,owned.city(),actor,owned.declarer(),owned.basis(),owned.table(),owned.tableFoot(),owned.tile(),owned.tileFoot(),2,false,owned.tablePlacementBasis(),owned.personalCropBasis()));
        assertTrue(restored.protectedPosition(owned.tile().up()),"Revoking operation rights cannot make standing crop public");
        assertEquals(1,restored.writeNbt(new NbtCompound(),lookup).getList("plantings",10).size());
        assertThrows(IllegalArgumentException.class,()->restored.putSite(new WoodToolState.UseSite(id,site.city(),actor,site.declarer(),"changed",site.table(),site.tableFoot(),site.tile().east(),site.tileFoot(),2,true)));
    }
    void review(){
        var actor=UUID.randomUUID();var site=new WoodToolState.UseSite(UUID.randomUUID(),UUID.randomUUID(),actor,UUID.randomUUID(),"prepare",new BlockPos(2,64,0),new BlockPos(1,64,0),new BlockPos(0,63,0),new BlockPos(0,64,1),1,true,null,"private produce");
        var bag=new net.minecraft.inventory.SimpleInventory(8);bag.setStack(0,new net.minecraft.item.ItemStack(net.minecraft.item.Items.POTATO));
        var state=new WoodToolState();state.putSite(site);state.adoptProduction(actor,site.id(),1,CityRegistryState.CropType.POTATO,1);
        var options=java.util.Map.of("WAIT","Wait independently","DROP_USE","Drop only preference");var review=new WoodToolWork.PersonalReview();
        var first=new java.util.LinkedHashMap<>(WoodToolWork.observation(actor,10,java.util.Map.of("pendingMeal",false,"healthHp",20),bag,site,state.purpose(actor),state.recent(actor),"growing"));
        first.put("personalCrop",java.util.Map.of("current",WoodToolWork.observedCropFacts(10,((net.minecraft.block.CropBlock)net.minecraft.block.Blocks.POTATOES).withAge(0),net.minecraft.block.Blocks.FARMLAND.getDefaultState())));
        assertFalse(review.needsReview(first,options,site.city(),1),"A saved growing preference alone does not start an HTTP round");
        state.noteWait(actor,site.id(),20);var later=new java.util.LinkedHashMap<>(WoodToolWork.observation(actor,210,java.util.Map.of("pendingMeal",false,"healthHp",20),bag,site,state.purpose(actor),state.recent(actor),"growing"));
        later.put("personalCrop",java.util.Map.of("current",WoodToolWork.observedCropFacts(210,((net.minecraft.block.CropBlock)net.minecraft.block.Blocks.POTATOES).withAge(6),net.minecraft.block.Blocks.FARMLAND.getDefaultState())));
        assertFalse(review.needsReview(later,options,site.city(),1),"WAIT, time and growing age alone cannot send another request");
        state.drop(actor,211);later.put("purpose",null);later.put("recentOwnResults",state.recent(actor).stream().map(WoodToolState.Result::facts).toList());assertFalse(review.needsReview(later,java.util.Map.of("WAIT","Wait","PLAN_PERSONAL_CROP_ONE_S0_potato","Choose preference"),site.city(),1),"Dropping or choosing the same preference alone is not an external fact");
        later.put("pendingMeal",true);assertTrue(review.needsReview(later,options,site.city(),1),"A real changed food need must still let the resident choose DROP or WAIT");later.put("pendingMeal",false);
        assertTrue(review.needsReview(later,java.util.Map.of("WAIT","Wait","DROP_USE","Drop","HARVEST_ONE","New mature opportunity"),site.city(),1));assertTrue(review.needsReview(later,options,site.city(),2),"Changed real permission knowledge permits review");
        var harvest=java.util.Map.of("WAIT","Wait","DROP_USE","Drop","HARVEST_ONE","New mature opportunity");review.answered(later,harvest,site.city(),1);assertFalse(review.needsReview(later,options,site.city(),1),"Removing a failed harvest candidate alone is not a reason for another request");assertTrue(review.needsReview(later,harvest,site.city(),1),"An independently available action returning after observed unavailability is a new opportunity");
    }
    void unknownStanding(){
        var site=new WoodToolState.UseSite(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),"prepare",new BlockPos(2,64,0),new BlockPos(1,64,0),new BlockPos(0,63,0),new BlockPos(0,64,1),1,true,null,"private produce");
        var state=new WoodToolState();state.putSite(site);state.planted(site,CityRegistryState.CropType.POTATO,1);
        var raw=state.writeNbt(new NbtCompound(),lookup);raw.getList("plantings",10).getCompound(0).putString("futureOwnerRule","retain-me");
        var unknown=WoodToolState.read(raw,lookup);assertFalse(unknown.writable(),"Future standing ownership is unknown, not a disposable label");assertEquals(raw,unknown.writeNbt(new NbtCompound(),lookup));assertTrue(unknown.protectedPosition(site.tile().up()));
    }
    void publicConflict(){
        var registry=new CityRegistryState();var city=registry.create("privatecrop",BlockPos.ORIGIN,32,"plains",false);var s=new WoodToolState();var site=new WoodToolState.UseSite(UUID.randomUUID(),city.id(),UUID.randomUUID(),UUID.randomUUID(),"prepare",new BlockPos(2,64,0),new BlockPos(1,64,0),new BlockPos(0,63,0),new BlockPos(0,64,1),1,true);
        s.putSite(site);var n=s.writeNbt(new NbtCompound(),lookup);n.putInt("schema",2);n.put("plantings",new NbtList());n.getList("sites",10).getCompound(0).putString("personalCropBasis","private crop use");
        var loaded=WoodToolState.read(n,lookup);loaded.retainKnowledge(registry);
        assertThrows(IllegalArgumentException.class,()->registry.registerCarrotPlot(city.name(),site.tile().up()));
        assertTrue(registry.cropPlots(city.id()).isEmpty());
    }
    void wire()throws Exception{
        var actor=UUID.randomUUID();var site=new WoodToolState.UseSite(UUID.randomUUID(),UUID.randomUUID(),actor,UUID.randomUUID(),"权".repeat(256),new BlockPos(2,64,0),new BlockPos(1,64,0),new BlockPos(0,63,0),new BlockPos(0,64,1),1,true,"放".repeat(256),"种".repeat(256));
        var state=new WoodToolState();state.putSite(site);state.adoptProduction(actor,site.id(),1,CityRegistryState.CropType.POTATO,10);
        var bag=new net.minecraft.inventory.SimpleInventory(8);bag.setStack(0,new net.minecraft.item.ItemStack(net.minecraft.item.Items.POTATO));
        for(int i=0;i<4;i++)state.cropResult(actor,site.id(),20+i,"HARVEST_ONE",java.util.Map.of("minecraft:potato",5,"minecraft:poisonous_potato",1));
        state.planted(site,CityRegistryState.CropType.POTATO,24);var observed=new java.util.LinkedHashMap<>(WoodToolWork.observation(actor,100,java.util.Map.of("publicCargo",0,"pendingMeal",true),bag,site,state.purpose(actor),state.recent(actor),"READY_CURRENT_SITE"));
        observed.put("personalCrop",java.util.Map.of("current",WoodToolWork.observedCropFacts(100,((net.minecraft.block.CropBlock)net.minecraft.block.Blocks.POTATOES).withAge(7),net.minecraft.block.Blocks.FARMLAND.getDefaultState()),"standing",state.planting(site.id()).facts()));
        var options=java.util.Map.of("WAIT","Keep real seeds; approve no later action.","DROP_USE","Drop preference, keep property.","PLANT_ONE","Independently plant exactly one private potato.");
        var capture=new java.util.concurrent.atomic.AtomicReference<byte[]>();var server=com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/",exchange->{capture.set(exchange.getRequestBody().readAllBytes());byte[] body="{\"model\":\"jev-1.13.0\",\"answers\":{\"action\":{\"type\":\"choice\",\"choice\":\"WAIT\",\"confidence\":1,\"probabilities\":{\"WAIT\":1,\"DROP_USE\":0,\"PLANT_ONE\":0}}},\"usage\":{\"input_tokens\":10,\"output_tokens\":1}}".getBytes(java.nio.charset.StandardCharsets.UTF_8);exchange.sendResponseHeaders(200,body.length);try(var out=exchange.getResponseBody()){out.write(body);}});server.start();
        try(var client=new dev.zyzy.jev.network.JevHttpClient(java.net.URI.create("http://127.0.0.1:"+server.getAddress().getPort()),"local-test-secret","jev-1.13.0",java.time.Duration.ofSeconds(2))){
            assertEquals("WAIT",client.evaluateChoice(observed,options,WoodToolWork.INSTRUCTIONS).get(3,java.util.concurrent.TimeUnit.SECONDS).choice());
            var actual=com.google.gson.JsonParser.parseString(new String(capture.get(),java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonObject("state");
            assertEquals("personal-one-crop-tile",actual.get("scope").getAsString());assertEquals("PERSONAL_CROP_ONE",actual.getAsJsonObject("purpose").get("goal").getAsString());assertTrue(actual.get("futureHarvest").isJsonNull());
            assertTrue(actual.getAsJsonObject("personalCrop").getAsJsonObject("current").get("mature").getAsBoolean());assertEquals(4,actual.getAsJsonArray("recentOwnResults").size());assertEquals(5,actual.getAsJsonArray("recentOwnResults").get(0).getAsJsonObject().getAsJsonObject("actualCropItems").get("minecraft:potato").getAsInt());assertTrue(capture.get().length<=32768);System.out.println("personal-crop-complete-wire-bytes="+capture.get().length);
        }finally{server.stop(0);}
        var saved=state.writeNbt(new NbtCompound(),lookup);assertEquals(saved,WoodToolState.read(saved,lookup).writeNbt(new NbtCompound(),lookup));
    }
    void rights(){
        var s=new WoodToolState();var site=new WoodToolState.UseSite(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),"one preparation tile",new BlockPos(2,64,0),new BlockPos(1,64,0),new BlockPos(0,63,0),new BlockPos(0,64,1),1,true);
        s.putSite(site);var legacy=s.writeNbt(new NbtCompound(),lookup);
        var old=WoodToolState.read(legacy,lookup);assertTrue(old.writable());assertNull(old.site(site.id()).facts().get("personalCropBasis"));
        var crop=legacy.copy();crop.putInt("schema",2);crop.put("plantings",new NbtList());crop.getList("sites",10).getCompound(0).putString("personalCropBasis","explicit planting harvest and private produce use");
        var loaded=WoodToolState.read(crop,lookup);assertTrue(loaded.writable(),"Explicit new rights must load without rewriting old preparation rights");
        assertEquals("explicit planting harvest and private produce use",loaded.site(site.id()).facts().get("personalCropBasis"));assertNull(loaded.purpose(site.actor()),"Rights are never resident consent");
        assertEquals(crop,loaded.writeNbt(new NbtCompound(),lookup));
        var bad=crop.copy();bad.putInt("schema",99);var unknown=WoodToolState.read(bad,lookup);assertFalse(unknown.writable());assertEquals(bad,unknown.writeNbt(new NbtCompound(),lookup));assertTrue(unknown.protectedPosition(site.tile().up()),"Known raw private cells are not cleared as unowned");
    }
}
