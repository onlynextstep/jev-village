package dev.zyzy.jev.city.economy;

import dev.zyzy.jev.network.JevHttpClient;
import com.google.gson.*;
import com.sun.net.httpserver.HttpServer;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.*;
import net.minecraft.util.math.BlockPos;
import static org.junit.jupiter.api.Assertions.*;
import static dev.zyzy.jev.city.economy.EmeraldEnterpriseProductionState.*;

class EmeraldEnterpriseWorkerYieldTest {
    @Test void hiredNetCompletionEarnsOnlyItsExactSavedPositiveWage() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldEnterpriseWorkerYieldChecks","hiredNetCompletionEarnsOnlyItsExactSavedPositiveWage");
    }
    @Test void zeroNetEmployeeReturnsToBarrelBeforeEarningAndSelfRemainsZeroWage() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldEnterpriseWorkerYieldChecks","zeroNetEmployeeReturnsToBarrelBeforeEarningAndSelfRemainsZeroWage");
    }
    @Test void selectedEmployeeDoesNotBecomeAnotherRowAfterOpportunityChanges() {
        var first=UUID.randomUUID();var selected=UUID.randomUUID();
        var offered=List.of(new EmeraldEnterpriseService.WorkerCandidate(first,"farmer","ready"),new EmeraldEnterpriseService.WorkerCandidate(selected,"farmer","ready"));
        var chosen=EmeraldEnterpriseService.selectedWageOffer(offered,"OFFER_2_3");assertEquals(selected,chosen.worker());
        var reordered=List.of(offered.get(1),offered.get(0));
        assertDoesNotThrow(()->EmeraldEnterpriseService.validateCurrentWorkerOffer(chosen.worker(),chosen.wage(),reordered,4));
        assertThrows(IllegalStateException.class,()->EmeraldEnterpriseService.validateCurrentWorkerOffer(chosen.worker(),chosen.wage(),List.of(offered.get(0)),4));
        assertThrows(IllegalStateException.class,()->EmeraldEnterpriseService.validateCurrentWorkerOffer(chosen.worker(),chosen.wage(),List.of(new EmeraldEnterpriseService.WorkerCandidate(selected,"farmer","worker-controller-busy"),offered.get(0)),4));
        assertThrows(IllegalStateException.class,()->EmeraldEnterpriseService.validateCurrentWorkerOffer(chosen.worker(),chosen.wage(),reordered,2));
        assertEquals(SeedSource.COMPANY_STOCK,EmeraldEnterpriseService.hiringMode("HIRE"));assertEquals(SeedSource.HIRED_HARVEST_YIELD,EmeraldEnterpriseService.hiringMode("HIRE_YIELD"));
        assertThrows(IllegalArgumentException.class,()->EmeraldEnterpriseService.hiringMode("HARVEST_RESEED"));
    }
    @Test void actualWageWorkerAndCounterApprovalWireKeepsSamePublicMethodAndAllChoices() throws Exception {
        var captured=new ArrayList<JsonObject>();var pool=Executors.newSingleThreadExecutor();var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);server.setExecutor(pool);
        server.createContext("/",exchange->{
            var request=JsonParser.parseString(new String(exchange.getRequestBody().readAllBytes(),StandardCharsets.UTF_8)).getAsJsonObject();captured.add(request);
            String stage=request.getAsJsonObject("state").get("stage").getAsString();String selected=switch(stage){case "WAGE"->"OFFER_2_5";case "WORKER"->"COUNTER_3";default->"ACCEPT";};
            var probabilities=new JsonObject();request.getAsJsonObject("questions").getAsJsonObject("action").getAsJsonObject("criteria").keySet().forEach(c->probabilities.addProperty(c,c.equals(selected)?1:0));
            var answer=new JsonObject();answer.addProperty("type","choice");answer.addProperty("choice",selected);answer.addProperty("confidence",1);answer.add("probabilities",probabilities);
            var answers=new JsonObject();answers.add("action",answer);var response=new JsonObject();response.addProperty("model",JevHttpClient.MODEL);response.add("answers",answers);
            var usage=new JsonObject();usage.addProperty("input_tokens",1);usage.addProperty("output_tokens",1);response.add("usage",usage);
            var bytes=response.toString().getBytes(StandardCharsets.UTF_8);exchange.sendResponseHeaders(200,bytes.length);try(var output=exchange.getResponseBody()){output.write(bytes);}
        });server.start();
        var employee=UUID.randomUUID();var candidates=List.of(new EmeraldEnterpriseService.WorkerCandidate(UUID.randomUUID(),"farmer","ready"),new EmeraldEnterpriseService.WorkerCandidate(employee,"farmer","ready"));
        try(var client=new JevHttpClient(URI.create("http://127.0.0.1:"+server.getAddress().getPort()),"serialization-only",JevHttpClient.MODEL,Duration.ofSeconds(2))){
            for(String stage:List.of("WAGE","WORKER","CONFIRM")) {
                var facts=new LinkedHashMap<String,Object>();facts.put("stage",stage);facts.put("role",stage.equals("WORKER")?"worker":"operator");facts.put("selectedOperation","HIRE_YIELD");if(!stage.equals("WORKER"))facts.put("offeredWorker",employee.toString());else facts.put("ownCashFlow",Map.of("subjectResidentId",employee.toString(),"accountId",UUID.randomUUID().toString(),"income",0,"expense",0,"history","ordinary-payments-only"));facts.put("offeredWage",stage.equals("CONFIRM")?3:5);EmeraldEnterpriseService.publicWorkTask(facts,SeedSource.HIRED_HARVEST_YIELD);
                var choices=new LinkedHashMap<String,String>();choices.put("WAIT","Wait without approval.");
                if(stage.equals("WAGE")){choices.putAll(EmeraldEnterpriseService.wageOfferChoices(candidates,64));facts.put("visibleWorkers",EmeraldEnterpriseService.workerOfferFacts(candidates));}
                else if(stage.equals("WORKER")){choices.put("ACCEPT","Accept exact public work");choices.put("DECLINE","Refuse");for(int w=1;w<=64;w++)if(w!=5)choices.put("COUNTER_"+w,"Counter "+w);}
                else{choices.put("ACCEPT","Approve exact worker counteroffer");choices.put("DECLINE","Refuse");}
                String instructions=stage.equals("WORKER")?EmeraldEnterpriseService.YIELD_WORKER_INSTRUCTIONS:EmeraldEnterpriseService.YIELD_LABOR_INSTRUCTIONS;
                var response=client.evaluateChoice(EmeraldEnterpriseService.stageObservation(facts),choices,instructions).get(3,TimeUnit.SECONDS);
                assertEquals(stage.equals("WAGE")?"OFFER_2_5":stage.equals("WORKER")?"COUNTER_3":"ACCEPT",response.choice());
                var request=captured.getLast();assertEquals(choices.keySet(),request.getAsJsonObject("questions").getAsJsonObject("action").getAsJsonObject("criteria").keySet());
                var state=request.getAsJsonObject("state");assertEquals("HIRED_HARVEST_YIELD",state.get("workMethod").getAsString());assertEquals("HIRED_HARVEST_YIELD",state.get("seedSource").getAsString());assertEquals(employee.toString(),stage.equals("WORKER")?state.getAsJsonObject("ownCashFlow").get("subjectResidentId").getAsString():state.get("offeredWorker").getAsString());assertEquals(instructions,request.getAsJsonObject("questions").getAsJsonObject("action").get("instructions").getAsString());assertTrue(state.get("task").getAsString().contains("private seed untouched"));assertFalse(instructions.contains("company supplies seed"));assertFalse(instructions.contains("Enterprise supplies the seed"));assertTrue(request.toString().getBytes(StandardCharsets.UTF_8).length<=JevHttpClient.MAX_REQUEST_BYTES);
                System.out.println("enterprise-hired-yield-"+stage+"-wire-bytes="+request.toString().getBytes(StandardCharsets.UTF_8).length);
            }
        }finally{server.stop(0);pool.shutdownNow();}
        assertThrows(IllegalArgumentException.class,()->EmeraldEnterpriseMarket.marketObservation(Map.of("role","independent-buyer","readyYieldWorkerVisible",true)));
    }
}
class EmeraldEnterpriseWorkerYieldChecks {
    static void initializeRegistries(){SharedConstants.createGameVersion();Bootstrap.initialize();}
    Job approved() {return new Job(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),1,new BlockPos(2,64,2),new BlockPos(3,64,2),3,40,Stage.HARVEST,0,0,0,0,0,"approved",SeedSource.HIRED_HARVEST_YIELD);}
    void hiredNetCompletionEarnsOnlyItsExactSavedPositiveWage() {
        var j=approved();var state=new EmeraldEnterpriseProductionState();state.add(j);assertFalse(EmeraldEnterpriseService.wageEarned(j));
        var carried=j.progress(Stage.DELIVERY,0,1,5,0,0,"harvested");state.update(carried);assertEquals(4,carried.cargo());assertFalse(EmeraldEnterpriseService.wageEarned(carried));
        var partial=carried.progress(Stage.DELIVERY,0,1,5,2,0,"partial-delivery");state.update(partial);assertFalse(EmeraldEnterpriseService.wageEarned(partial));
        var completed=partial.progress(Stage.COMPLETE,0,1,5,4,0,"completed");state.update(completed);assertTrue(EmeraldEnterpriseService.wageEarned(completed));assertEquals(0,completed.cargo());assertFalse(retireable(completed,false));assertTrue(retireable(completed,true));
        var saved=state.writeNbt(new NbtCompound(),null);assertEquals(3,saved.getInt("schema"));assertEquals(completed,EmeraldEnterpriseProductionState.fromNbt(saved,null).job(j.id()));
        var row=saved.getList("jobs",NbtElement.COMPOUND_TYPE).getCompound(0);row.putInt("netOutput",5);assertThrows(IllegalArgumentException.class,()->EmeraldEnterpriseProductionState.fromNbt(saved,null));row.putInt("netOutput",4);saved.putInt("schema",2);assertThrows(IllegalArgumentException.class,()->EmeraldEnterpriseProductionState.fromNbt(saved,null));
        assertThrows(IllegalArgumentException.class,()->j.progress(Stage.COMPLETE,0,1,5,5,0,"completed"));
        var old=new Job(UUID.randomUUID(),j.enterprise(),j.city(),j.operator(),j.worker(),1,j.crop(),j.store(),3,40,Stage.COMPLETE,1,1,5,5,0,"completed");assertTrue(EmeraldEnterpriseService.wageEarned(old));
        assertThrows(IllegalStateException.class,()->state.update(carried));
    }
    void zeroNetEmployeeReturnsToBarrelBeforeEarningAndSelfRemainsZeroWage() {
        var j=approved();var returning=j.progress(Stage.DELIVERY,0,1,1,0,0,"harvested");assertEquals(0,returning.cargo());assertEquals(j.store(),EmeraldEnterpriseProduction.target(returning));assertFalse(EmeraldEnterpriseService.wageEarned(returning));
        var completed=returning.progress(Stage.COMPLETE,0,1,1,0,0,"completed");assertTrue(EmeraldEnterpriseService.wageEarned(completed));
        var self=new Job(UUID.randomUUID(),j.enterprise(),j.city(),j.operator(),j.operator(),1,j.crop(),j.store(),0,40,Stage.COMPLETE,0,1,1,0,0,"harvested",SeedSource.HARVEST_YIELD);assertFalse(EmeraldEnterpriseService.wageEarned(self));
        assertThrows(IllegalArgumentException.class,()->new Job(j.id(),j.enterprise(),j.city(),j.operator(),j.worker(),1,j.crop(),j.store(),0,40,Stage.HARVEST,0,0,0,0,0,"approved",SeedSource.HIRED_HARVEST_YIELD));
        assertThrows(IllegalArgumentException.class,()->new Job(j.id(),j.enterprise(),j.city(),j.operator(),j.operator(),1,j.crop(),j.store(),3,40,Stage.HARVEST,0,0,0,0,0,"approved",SeedSource.HIRED_HARVEST_YIELD));
        var state=new EmeraldEnterpriseProductionState();state.add(j);var changed=new Job(j.id(),j.enterprise(),j.city(),j.operator(),j.worker(),1,j.crop(),j.store(),3,40,Stage.FETCH_SEED,0,0,0,0,0,"approved");assertThrows(IllegalStateException.class,()->state.update(changed));
    }
}
