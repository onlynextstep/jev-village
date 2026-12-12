package dev.zyzy.jev.city.economy;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.inventory.Inventory;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.text.Text;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class EmeraldLaborChoicesTest {
    @Test void publicSaleRequiresBidCapacityButOneWageStillAllowsNegotiation() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldLaborChoicesChecks", "publicSaleRequiresBidCapacityButOneWageStillAllowsNegotiation");
    }
    @Test void laborTimeUsesNativeDefaultScheduleWithoutIndividualReadiness() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldLaborChoicesChecks","laborTimeUsesNativeDefaultScheduleWithoutIndividualReadiness");
    }
    @Test void observedWorkKeepsAllEightDoubleSeedJobsAndFullPersonalTermsOnActualHttp() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldLaborChoicesChecks","observedWorkKeepsAllEightDoubleSeedJobsAndFullPersonalTermsOnActualHttp");
    }
    @Test void publicYieldParcelDeliversTheLastNetCarrotAndLeavesOldPrivateFood() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldLaborChoicesChecks","publicYieldParcelDeliversTheLastNetCarrotAndLeavesOldPrivateFood");
    }
    @Test void wageBidsAreBoundedAndExcludeUnchangedTerms() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldLaborChoicesChecks", "wageBidsAreBoundedAndExcludeUnchangedTerms");
    }
    @Test void affordableCountersPreserveActualInventoryAndComponents() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldLaborChoicesChecks", "affordableCountersPreserveActualInventoryAndComponents");
    }
    @Test void budgetsDoNotOpenAnUnfinishableNegotiation() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldLaborChoicesChecks", "budgetsDoNotOpenAnUnfinishableNegotiation");
    }
    @Test void fullInventoriesAndOneEmeraldQuotesUseExecutableChoices() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldLaborChoicesChecks", "fullInventoriesAndOneEmeraldQuotesUseExecutableChoices");
    }
    @Test void oneCoinCanNegotiateMoreFoodWithoutCreatingMoneyOrMovingUnapprovedInventory() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldLaborChoicesChecks", "oneCoinCanNegotiateMoreFoodWithoutCreatingMoneyOrMovingUnapprovedInventory");
    }
    @Test void approachingNeedsAnExecutableArrivalChoiceAndEnoughBudget() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldLaborChoicesChecks", "approachingNeedsAnExecutableArrivalChoiceAndEnoughBudget");
    }
    @Test void approachingForNegotiationPreservesInventoryAndRequiresReachability() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldLaborChoicesChecks", "approachingForNegotiationPreservesInventoryAndRequiresReachability");
    }
    @Test void remoteCountersReserveTheirEntireTravelAndPurchaseProtocol() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldLaborChoicesChecks", "remoteCountersReserveTheirEntireTravelAndPurchaseProtocol");
    }
    @Test void remoteProposalsPublishOnlyExecutableTermsWithoutMovingInventory() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldLaborChoicesChecks", "remoteProposalsPublishOnlyExecutableTermsWithoutMovingInventory");
    }
    @Test void allDirectPricesFitTheRealClientEnvelopeWithRecentHistory() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldLaborChoicesChecks", "allDirectPricesFitTheRealClientEnvelopeWithRecentHistory");
    }
    @Test void exactWageProposalsNeedOnlyThisPersonalDecisionAndEmployerConsent() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldLaborChoicesChecks", "exactWageProposalsNeedOnlyThisPersonalDecisionAndEmployerConsent");
    }
}
class EmeraldLaborChoicesChecks {
    static void initializeRegistries() { SharedConstants.createGameVersion(); Bootstrap.initialize(); }

    void laborTimeUsesNativeDefaultScheduleWithoutIndividualReadiness() throws Exception {
        var factory=EmeraldLaborService.class.getDeclaredMethod("laborTimeContext",long.class);factory.setAccessible(true);
        long[] times={9,10,1999,2000,8999,9000,10999,11000,11999,12000,23999,24000,24010,-1};
        String[] phases={"rest","idle","idle","work","work","meet","meet","idle","idle","rest","rest","rest","idle","rest"};
        for(int i=0;i<times.length;i++){
            var time=(java.util.Map<String,Object>)factory.invoke(null,times[i]);int daytime=(int)Math.floorMod(times[i],24000L);
            assertEquals(java.util.Set.of("daytime","defaultAdultPhase","meaning"),time.keySet());assertEquals(daytime,time.get("daytime"));assertEquals(phases[i],time.get("defaultAdultPhase"));
            assertEquals(net.minecraft.entity.ai.brain.Schedule.VILLAGER_DEFAULT.getActivityForTime(daytime).getId(),time.get("defaultAdultPhase"));
            assertEquals("Default adult schedule only; not individual readiness, a rejection cause or future work. Empty workers are not refusal.",time.get("meaning"));
        }
    }
    void observedWorkKeepsAllEightDoubleSeedJobsAndFullPersonalTermsOnActualHttp() throws Exception {
        var city=java.util.UUID.randomUUID();var chief=java.util.UUID.randomUUID();long tick=Long.MAX_VALUE/2;long now=Long.MAX_VALUE;
        var funds=new EmeraldLaborState.AssetObservation(city,chief,EmeraldLaborState.AssetKind.TREASURY,
                new net.minecraft.util.math.BlockPos(-29999999,64,29999999),new net.minecraft.util.math.BlockPos(-29999998,64,29999999),
                tick,"charter","minecraft:barrel",-1,false,java.util.UUID.randomUUID(),1728,1728,Long.MAX_VALUE,Long.MAX_VALUE);
        var field=new EmeraldLaborState.AssetObservation(city,chief,EmeraldLaborState.AssetKind.FIELD,
                new net.minecraft.util.math.BlockPos(-29999930,65,29999999),new net.minecraft.util.math.BlockPos(-29999931,65,29999999),
                tick,"charter","minecraft:carrots",7,true,null,0,0,0,0);
        var second=new EmeraldLaborState.AssetObservation(city,chief,EmeraldLaborState.AssetKind.FIELD,field.site().north(),field.observer(),
                tick,"charter","minecraft:carrots",7,true,null,0,0,0,0);
        var workerPosition=net.minecraft.util.math.Vec3d.ofCenter(field.site().east());
        var residents=java.util.stream.IntStream.range(0,8).mapToObj(i->new dev.zyzy.jev.village.LaborSnapshot.Resident("r0123456789abcde"+i,
                new dev.zyzy.jev.village.LaborSnapshot.FoodReport(512,true),19.99999F)).toList();
        var offerTerms=EmeraldLaborChoices.observedOfferTerms(workerPosition,field,second,funds,now);
        var workers=java.util.stream.IntStream.range(0,8).mapToObj(i->{
            var one=new EmeraldLaborState.AssetObservation(city,chief,EmeraldLaborState.AssetKind.FIELD,field.site().add(-i*2,0,0),field.observer().add(-i*2,0,0),tick,"charter","minecraft:carrots",7,true,null,0,0,0,0);
            var two=new EmeraldLaborState.AssetObservation(city,chief,EmeraldLaborState.AssetKind.FIELD,second.site().add(-i*2,0,0),second.observer().add(-i*2,0,0),tick,"charter","minecraft:carrots",7,true,null,0,0,0,0);
            return new dev.zyzy.jev.village.LaborSnapshot.Candidate("f"+i,64,residents.get(i),true,true,EmeraldLaborChoices.observedOfferTerms(workerPosition,one,two,funds,now));
        }).toList();
        var buyers=java.util.stream.IntStream.range(0,8).mapToObj(i->new dev.zyzy.jev.village.LaborSnapshot.BuyerCandidate("b"+i,64,
                new dev.zyzy.jev.village.LaborSnapshot.FoodReport(512,true),"f"+i,false,residents.get(i))).toList();
        var grants=java.util.stream.IntStream.range(0,8).mapToObj(i->new dev.zyzy.jev.village.LaborSnapshot.GrantCandidate("g"+i,64,residents.get(i),i==7)).toList();
        var surveys=java.util.stream.IntStream.range(0,8).mapToObj(i->new dev.zyzy.jev.village.ChiefSnapshot.SurveySite("i"+i,"public_farm_store_geometry",48,"food-priority",1,
                "public-asset-register-current-read","carrots",now)).toList();
        var observation=new java.util.LinkedHashMap<String,Object>();
        observation.put("schema",EmeraldLaborService.SCHEMA);observation.put("candidateWindow",dev.zyzy.jev.village.LaborSnapshot.CANDIDATE_WINDOW_MEANING);
        observation.put("lastObservedTreasury",funds.view(now));observation.put("conditionalLaborPolicy",EmeraldLaborChoices.observedLaborPolicy());
        observation.put("stockObserved",true);observation.put("treasuryEmeralds",1728);observation.put("publicCarrots",1728);observation.put("registeredLivingResidents",128);
        observation.put("earnedWagesOwed",1568);observation.put("currentCandidates",java.util.Map.of("laborOffer",true,"publicSale",true,"publicGrant",true,"survey",true));
        observation.put("surveyWindow",new dev.zyzy.jev.village.ChiefSnapshot.SurveyWindow(now,32,17,32,4,4,4,4).publicView());
        var completed=java.util.Collections.nCopies(8,java.util.Map.of("resident","r0123456789abcdef","wage",64,"grossHarvest",64,"seedCost",1,"netDelivered",63,"seedSource","HARVEST_YIELD"));
        observation.put("recentCompletedContracts",completed);observation.put("recentContractReplies",java.util.Collections.nCopies(8,java.util.Map.of("resident","r0123456789abcdef","wage",64,"stage","PAID","actuallyDelivered",63,"outcome","harvested-zero-net","seedSource","HARVEST_YIELD")));
        var proposalHistory=new EmeraldLaborState();for(int i=0;i<8;i++)proposalHistory.recordUndeliveredProposal(new EmeraldLaborState.UndeliveredProposal(
                java.util.UUID.randomUUID(),city,chief,java.util.UUID.randomUUID(),dev.zyzy.jev.village.LaborSnapshot.SeedSource.HARVEST_YIELD,64,tick,now));
        observation.put("recentUndeliveredProposals",proposalHistory.recentUndeliveredProposals(city,chief,now));
        var noticeOptions=new java.util.ArrayList<java.util.Map<String,Object>>();
        for(int i=0;i<32;i++){
            var seen=new EmeraldLaborState.AssetObservation(city,chief,EmeraldLaborState.AssetKind.FIELD,field.site().add(-(i/2)*2,0,-(i%2)),field.observer().add(-(i/2)*2,0,0),tick,"charter","minecraft:carrots",7,true,null,0,0,0,0);
            for(var source:dev.zyzy.jev.village.LaborSnapshot.SeedSource.values())noticeOptions.add(java.util.Map.of("id","n"+noticeOptions.size(),"wageLimit",64,"seedSource",source.name(),"fieldObservation",seen.view(now)));
        }
        observation.put("noticeAtPoint",true);observation.put("noticeOptions",noticeOptions);
        var posting=new PublicLaborNotice(java.util.UUID.randomUUID(),city,chief,funds.account(),field.site(),1,tick,field.site(),funds.site(),dev.zyzy.jev.village.LaborSnapshot.SeedSource.HARVEST_YIELD,64,Long.MAX_VALUE,now-6000,now,"charter",PublicLaborNotice.Status.OPEN);
        observation.put("publicLaborNotice",posting.view());
        observation.put("recentPublicNoticeResults",java.util.stream.IntStream.range(0,8).mapToObj(i->new PublicLaborNotice.Receipt(city,chief,java.util.UUID.randomUUID(),java.util.UUID.randomUUID(),Long.MAX_VALUE,now,"APPLY","NOT_ESTABLISHED").view()).toList());
        var unfinished=new java.util.ArrayList<java.util.Map<String,Object>>();for(int i=0;i<56;i++)unfinished.add(java.util.Map.of("stage","OWED","wage",i<24?64:1,"remainingDelivery",0));observation.put("unfinishedContracts",unfinished);
        observation.put("recentPublicRequests",java.util.Collections.nCopies(8,java.util.Map.of("id",java.util.UUID.randomUUID().toString(),"resident","r0123456789abcdef","kind","ASK_PUBLIC","tick",tick,"response","UNOBSERVED","responseTick",-1L)));
        observation.put("recentPublicFoodGrants",java.util.Collections.nCopies(8,java.util.Map.of("id",java.util.UUID.randomUUID().toString(),"resident","r0123456789abcdef","carrots",64,"tick",tick,"outcome","DELIVERED","operation","GRANT")));
        var trades=java.util.Collections.nCopies(8,java.util.Map.of("tick",tick,"carrots",64,"emeralds",128));observation.put("recentFoodTrades",trades);
        observation.put("recentPublicQuoteResponses",java.util.Collections.nCopies(8,java.util.Map.of("tick",tick,"carrots",64,"emeralds",128,"outcome","NAVIGATION_UNAVAILABLE","termsOrigin","BUYER_COUNTER")));
        observation.put("marketSettlementEvidence",java.util.Map.of("scope","latest-up-to-8-retained-settlements","settledTradeCount",8,"lastSettledBatch",trades.getLast(),"priceEvidence","ACTUAL_SETTLED_BATCHES"));
        observation.put("treasuryIncome",Long.MAX_VALUE);observation.put("treasuryExpense",Long.MAX_VALUE);
        observation.put("foodReports",java.util.Map.of("complete",true,"adultResidents",128,"unknownResidents",0,"reportedConsumableCarrots",65536,"pendingMeals",128,
                "oldestReportAgeTicks",1199,"publicPortions",1728,"privatePortionsNotAllocated",65536,"pendingWithoutOwnMeal",128,"minimumUncoveredMeals",128));
        observation.put("farmReport",java.util.Map.of("registeredPlots",32,"observedMature",16,"observedGrowing",16,"observedEmpty",0,"observedDamagedSoil",0,"unknown",0,"source","chief-visible-nearby-world","observationTick",now,"meaning","Current per-plot 24-block sight only; independent of store visibility, unknown is not empty or a forecast."));
        observation.put("farmCandidates",java.util.stream.IntStream.range(0,8).mapToObj(i->java.util.Map.of("id","f"+i,"distance",23.999999)).toList());
        observation.put("dayTicks",24000);observation.put("laborTime",EmeraldLaborService.laborTimeContext(23999));observation.put("carrotsPerAdultMeal",1);observation.put("chiefOwnHealthHp",19.999999);
        observation.put("chiefOwnHunger",java.util.Map.of("pendingTicks",Long.MAX_VALUE,"damageInTicks",1199,"difficulty","HARD"));
        observation.put("publicRequestMeaning","Voluntary requests to hear terms only; not consent, jobs, stock, priority, or permission. PLANNED means a general chief proposal was observed, not that this resident was served.");
        observation.put("publicSaleCashFlow","SELL: public carrots to consenting buyer; buyer Emeralds to treasury only at settlement. Needs public stock/buyer, not treasury cash/job.");
        observation.put("publicFoodAccess","Separate voluntary paid purchase or explicit GRANT with recipient consent; WAIT feeds nobody.");
        observation.put("futureHarvestForecast","Unknown forecast/yield. Each observed mature plot yields once with one seed cost; damaged soil needs repair.");
        observation.put("farmJob",java.util.Map.of("job","harvest and replant one mature carrot plot; deposit only its net new carrots","seedCost",1));
        observation.put("farmCandidateMeaning","Conditional two-leg proposals based on actual past local sight. Current resources unknown; recheck on arrival. Empty is not absent farmers or refusal.");
        var recentAccess = java.util.stream.IntStream.range(0, 4).mapToObj(i -> java.util.Map.of(
                "resident", residents.get(i).id(), "askedAt", tick + i, "tick", now - i,
                "stage", "FAILED", "result", "economy-grant-candidate-changed", "carrots", 64 - i, "price", 128 - i,
                "mealTick", now-i)).toList();
        observation.put("hasOwnMeal",java.util.stream.IntStream.range(0,24).boxed().collect(
                java.util.stream.Collectors.toMap(i->"r0123456789abcd"+String.format("%02d",i),i->i%2==0)));
        observation.put("lastFieldVisit",java.util.Map.of("purpose","public_farm_store_geometry","tick",now-1,"result","unavailable"));
        observation.put("foodAccess", java.util.Map.of("activeFoodRequests", 64, "deferredResidents", 8,
                "seenDueWithoutFood", 128, "servableFromSeenStock", 128, "publicMeals", 1728, "uncoveredToday", 128, "nextMealShortfall", 128, "adultsPerDay", 128, "recent", recentAccess));
        var purchases = new EmeraldEconomyState();
        for (int i = 0; i < 8; i++) {
            purchases.recordPublicPurchase(new EmeraldEconomyState.PublicCarrotPurchase(city,
                    java.util.UUID.randomUUID(), java.util.UUID.randomUUID(), java.util.UUID.randomUUID(),
                    chief, tick + i, 64 - i, 128 - i, java.util.List.of(java.util.UUID.randomUUID(),
                    java.util.UUID.randomUUID(), java.util.UUID.randomUUID()), i + 1));
        }
        observation.put("recentPublicCarrotPurchases", purchases.publicPurchases(city));
        var snapshot=new dev.zyzy.jev.village.LaborSnapshot(observation,workers,buyers,null,grants,surveys);
        var chiefWire=new java.util.concurrent.atomic.AtomicReference<byte[]>();var workerWire=new java.util.concurrent.atomic.AtomicReference<byte[]>();
        var server=com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/",exchange->{
            var bytes=exchange.getRequestBody().readAllBytes();var json=com.google.gson.JsonParser.parseString(new String(bytes,java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();String reply;
            if(json.has("messages")){
                chiefWire.set(bytes);reply="{\"model\":\""+dev.zyzy.jev.village.DeepSeekChiefClient.MODEL+"\",\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":\"{\\\"action\\\":\\\"WAIT\\\",\\\"reason\\\":\\\"Keep this optional\\\"}\"}}],\"usage\":{\"prompt_tokens\":1,\"completion_tokens\":1}}";
            }else{
                workerWire.set(bytes);var probabilities=new com.google.gson.JsonObject();for(var k:json.getAsJsonObject("questions").getAsJsonObject("action").getAsJsonObject("criteria").keySet())probabilities.addProperty(k,k.equals("DECLINE")?1:0);
                reply="{\"model\":"+json.get("model")+",\"answers\":{\"action\":{\"type\":\"choice\",\"choice\":\"DECLINE\",\"confidence\":1,\"probabilities\":"+probabilities+"}},\"usage\":{\"input_tokens\":1,\"output_tokens\":1}}";
            }
            byte[] response=reply.getBytes(java.nio.charset.StandardCharsets.UTF_8);exchange.sendResponseHeaders(200,response.length);try(var out=exchange.getResponseBody()){out.write(response);}
        });server.start();
        var endpoint=java.net.URI.create("http://127.0.0.1:"+server.getAddress().getPort()+"/");
        try{
            var payloadBytes=dev.zyzy.jev.village.DeepSeekChiefClient.class.getDeclaredMethod("laborPayloadBytes",dev.zyzy.jev.village.LaborSnapshot.class);
            payloadBytes.setAccessible(true);System.out.println("observed-labor-full-chief-preflight bytes="+payloadBytes.invoke(null,snapshot));
            var chiefClient=new dev.zyzy.jev.village.DeepSeekChiefClient(endpoint,"local-observed-terms");
            assertEquals(dev.zyzy.jev.village.LaborAnswer.Action.WAIT,chiefClient.decideLabor(snapshot).get(5,java.util.concurrent.TimeUnit.SECONDS).action());
            int fullChiefBytes=chiefWire.get().length;
            assertTrue(fullChiefBytes<=32768);var outer=com.google.gson.JsonParser.parseString(new String(chiefWire.get(),java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
            var state=com.google.gson.JsonParser.parseString(outer.getAsJsonArray("messages").get(1).getAsJsonObject().get("content").getAsString()).getAsJsonObject();
            var planning = outer.getAsJsonArray("messages").get(0).getAsJsonObject().get("content").getAsString();
            assertTrue(planning.contains("foodAccess"));
            assertTrue(planning.contains("positive bid"));
            assertTrue(planning.contains("seenDueWithoutFood"));
            assertTrue(planning.contains("servableFromSeenStock"));
            var access = state.getAsJsonObject("observation").getAsJsonObject("foodAccess");
            assertEquals(64, access.get("activeFoodRequests").getAsInt());
            assertEquals(128, access.get("uncoveredToday").getAsInt());
            assertEquals(new com.google.gson.Gson().toJsonTree(recentAccess), access.get("recent"));
            assertFalse(state.toString().contains(chief.toString()));
            var publicPurchases = state.getAsJsonObject("observation").getAsJsonArray("recentPublicCarrotPurchases");
            assertEquals(8, publicPurchases.size());
            for (int i = 0; i < publicPurchases.size(); i++) {
                var receipt = publicPurchases.get(i).getAsJsonObject();
                assertEquals(Set.of("tick", "carrots", "emeralds"), receipt.keySet());
                assertEquals(tick + i, receipt.get("tick").getAsLong());
                assertEquals(64 - i, receipt.get("carrots").getAsInt());
                assertEquals(128 - i, receipt.get("emeralds").getAsInt());
            }
            var directAliases=com.google.gson.JsonParser.parseString("{OFFER:[f0,f1,f2,f3,f4,f5,f6,f7],OFFER_YIELD:[f0,f1,f2,f3,f4,f5,f6,f7]}");
            assertEquals(directAliases,state.get("capturedDirectLaborProposalAliases"));
            for(var name:java.util.List.of("recentUndeliveredProposals","unfinishedContracts")){
                var table=state.getAsJsonObject("observation").getAsJsonObject(name);var columns=table.getAsJsonArray("columns");var decoded=new com.google.gson.JsonArray();
                for(var row:table.getAsJsonArray("rows")){
                    var original=table.getAsJsonObject("shared").deepCopy();for(int i=0;i<columns.size();i++)original.add(columns.get(i).getAsString(),row.getAsJsonArray().get(i));decoded.add(original);
                }
                assertEquals(new com.google.gson.Gson().toJsonTree(observation.get(name)),decoded,"Every original history row and value survives the actual HTTP");
            }
            assertTrue(outer.getAsJsonArray("messages").get(0).getAsJsonObject().get("content").getAsString().contains("withinTimeWindow is recency only"),"Both recent and old sight must be disclosed as history, not current authority");
            for(var list:java.util.List.of("workers","buyers","recipients","surveys"))assertEquals(8,state.getAsJsonArray(list).size());
            assertEquals(new com.google.gson.Gson().toJsonTree(observation.get("laborTime")),state.getAsJsonObject("observation").get("laborTime"));
            var shared=state.getAsJsonObject("laborTermsShared");assertTrue(shared.get("conditional").getAsBoolean());
            assertEquals("observation.lastObservedTreasury",shared.get("fundingRef").getAsString());assertEquals(-29999999,shared.getAsJsonObject("store").get("x").getAsInt());
            for(var candidate:state.getAsJsonArray("workers")){
                var modes=candidate.getAsJsonObject().getAsJsonObject("laborTerms").getAsJsonObject("fieldOptions");assertEquals(java.util.Set.of("PRIVATE_SEED","HARVEST_YIELD"),modes.keySet());
                var table=state.getAsJsonObject("laborFieldObservations");var columns=table.getAsJsonArray("columns");
                var names=new java.util.ArrayList<String>();columns.forEach(c->names.add(c.getAsString()));
                int privateRow=Integer.parseInt(modes.getAsJsonObject("PRIVATE_SEED").get("fieldRef").getAsString().substring(1));
                int yieldRow=Integer.parseInt(modes.getAsJsonObject("HARVEST_YIELD").get("fieldRef").getAsString().substring(1));
                int workerIndex=Integer.parseInt(candidate.getAsJsonObject().get("id").getAsString().substring(1));
                assertEquals(-29999930-workerIndex*2,table.getAsJsonArray("rows").get(privateRow).getAsJsonArray().get(names.indexOf("position")).getAsJsonObject().get("x").getAsInt());
                assertEquals(29999998,table.getAsJsonArray("rows").get(yieldRow).getAsJsonArray().get(names.indexOf("position")).getAsJsonObject().get("z").getAsInt());
                assertEquals("chief-visible-nearby-world",table.getAsJsonObject("shared").get("source").getAsString());
                assertEquals("unknown",table.getAsJsonObject("shared").get("currentState").getAsString());
                assertEquals(tick,table.getAsJsonObject("shared").get("observedTick").getAsLong());
                assertEquals(4611686018427387904L,table.getAsJsonObject("shared").get("ageTicks").getAsLong());
                assertFalse(table.getAsJsonObject("shared").get("withinTimeWindow").getAsBoolean());
            }
            var postingTable=state.getAsJsonObject("observation").getAsJsonObject("noticeOptions");
            assertEquals(64,postingTable.getAsJsonArray("rows").size());
            var sightTable=state.getAsJsonObject("laborFieldObservations");assertEquals(32,sightTable.getAsJsonArray("rows").size());
            for(int i=0;i<64;i++){
                var decoded=postingTable.getAsJsonObject("shared").deepCopy();var values=postingTable.getAsJsonArray("rows").get(i).getAsJsonArray();
                var columns=postingTable.getAsJsonArray("columns");for(int j=0;j<columns.size();j++)decoded.add(columns.get(j).getAsString(),values.get(j));
                int fieldIndex=Integer.parseInt(decoded.remove("fieldRef").getAsString().substring(1));
                var sight=sightTable.getAsJsonObject("shared").deepCopy();var sightValues=sightTable.getAsJsonArray("rows").get(fieldIndex).getAsJsonArray();var sightColumns=sightTable.getAsJsonArray("columns");
                for(int j=0;j<sightColumns.size();j++)sight.add(sightColumns.get(j).getAsString(),sightValues.get(j));decoded.add("fieldObservation",sight);
                assertEquals(new com.google.gson.Gson().toJsonTree(noticeOptions.get(i)),decoded,"Every exact field, mode and wage range survives actual HTTP");
            }
            // A crowded village has distinct requests, grant IDs and outcomes. Repeated fixtures alone overstate compression.
            var diverse = new java.util.LinkedHashMap<String,Object>(observation);
            diverse.put("recentPublicRequests", java.util.stream.IntStream.range(0, 8).mapToObj(i -> java.util.Map.of(
                    "id", java.util.UUID.randomUUID().toString(), "resident", residents.get(i).id(), "tick", tick + i,
                    "kind", i%2 == 0 ? "ASK_PUBLIC" : "SEEK_WORK", "response", i%2 == 0 ? "GRANT_OFFER" : "UNOBSERVED",
                    "responseTick", i%2 == 0 ? now - i : -1L)).toList());
            diverse.put("recentPublicFoodGrants", java.util.stream.IntStream.range(0, 8).mapToObj(i -> java.util.Map.of(
                    "id", java.util.UUID.randomUUID().toString(), "resident", residents.get(i).id(), "tick", tick + i,
                    "carrots", 64 - i, "outcome", i%2 == 0 ? "DELIVERED" : "DECLINED", "operation", "GRANT")).toList());
            diverse.put("recentFoodTrades", java.util.stream.IntStream.range(0, 8).mapToObj(i -> java.util.Map.of(
                    "tick", tick + i, "carrots", 64 - i, "emeralds", 128 - i)).toList());
            diverse.put("recentPublicQuoteResponses", java.util.stream.IntStream.range(0, 8).mapToObj(i -> java.util.Map.of(
                    "tick", tick + i, "carrots", 64 - i, "emeralds", 128 - i, "termsOrigin", i%2 == 0 ? "BUYER_COUNTER" : "SELLER_QUOTE",
                    "outcome", i%2 == 0 ? "NAVIGATION_UNAVAILABLE" : "TRAVEL_UNAVAILABLE")).toList());
            diverse.put("recentCompletedContracts", java.util.stream.IntStream.range(0, 8).mapToObj(i -> java.util.Map.of(
                    "resident", residents.get(i).id(), "wage", 64 - i, "grossHarvest", 64 - i, "seedCost", 1, "netDelivered", 63 - i,
                    "seedSource", i%2 == 0 ? "HARVEST_YIELD" : "PRIVATE_SEED")).toList());
            diverse.put("recentContractReplies", java.util.stream.IntStream.range(0, 8).mapToObj(i -> java.util.Map.of(
                    "resident", residents.get(i).id(), "wage", 64 - i, "actuallyDelivered", 63 - i, "seedSource", i%2 == 0 ? "HARVEST_YIELD" : "PRIVATE_SEED",
                    "stage", i%2 == 0 ? "PAID" : "CANCELLED", "outcome", i%2 == 0 ? "paid" : "delivery-expired")).toList());
            var diverseSnapshot = new dev.zyzy.jev.village.LaborSnapshot(diverse,workers,buyers,null,grants,surveys);
            System.out.println("diverse-labor-full-chief-preflight bytes=" + payloadBytes.invoke(null, diverseSnapshot));
            assertEquals(dev.zyzy.jev.village.LaborAnswer.Action.WAIT, chiefClient.decideLabor(diverseSnapshot).get(5,java.util.concurrent.TimeUnit.SECONDS).action());
            assertTrue(chiefWire.get().length <= 32768);
            var denseWire = com.google.gson.JsonParser.parseString(new String(chiefWire.get(), java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
            var dense = com.google.gson.JsonParser.parseString(denseWire.getAsJsonArray("messages").get(1).getAsJsonObject().get("content").getAsString()).getAsJsonObject();
            for (var key : List.of("surveys", "buyers", "recipients", "workers")) {
                assertEquals(state.getAsJsonArray(key), expandTable(dense.get(key)), key);
            }
            for(var key:List.of("foodAccess","lastFieldVisit","hasOwnMeal"))
                assertEquals(new com.google.gson.Gson().toJsonTree(diverse.get(key)),dense.getAsJsonObject("observation").get(key));
            assertEquals(publicPurchases, expandTable(dense.getAsJsonObject("observation").get("recentPublicCarrotPurchases")));
            for (var key : List.of("farmCandidates", "recentPublicRequests", "recentPublicFoodGrants", "recentPublicQuoteResponses",
                    "recentCompletedContracts", "recentContractReplies")) {
                assertEquals(new com.google.gson.Gson().toJsonTree(diverse.get(key)),
                        expandTable(dense.getAsJsonObject("observation").get(key)), key);
            }
            var away=new java.util.LinkedHashMap<String,Object>(observation);away.remove("noticeOptions");away.remove("noticeAtPoint");
            var awayResults=new java.util.ArrayList<java.util.Map<String,Object>>();
            for(int i=0;i<8;i++)awayResults.add(new PublicLaborNotice.Receipt(city,chief,i<6?java.util.UUID.randomUUID():null,java.util.UUID.randomUUID(),Long.MAX_VALUE,now,
                    i<6?"APPLY":i==6?"REPLACE":"PUBLISH","NOT_ESTABLISHED").view());
            away.put("recentPublicNoticeResults",awayResults);
            var awaySnapshot=new dev.zyzy.jev.village.LaborSnapshot(away,workers,buyers,null,grants,surveys);
            System.out.println("observed-labor-away-chief-preflight bytes="+payloadBytes.invoke(null,awaySnapshot));
            assertEquals(dev.zyzy.jev.village.LaborAnswer.Action.WAIT,chiefClient.decideLabor(awaySnapshot).get(5,java.util.concurrent.TimeUnit.SECONDS).action());
            assertTrue(chiefWire.get().length<=32768);
            var awayOuter=com.google.gson.JsonParser.parseString(new String(chiefWire.get(),java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
            var awayState=com.google.gson.JsonParser.parseString(awayOuter.getAsJsonArray("messages").get(1).getAsJsonObject().get("content").getAsString()).getAsJsonObject();
            assertEquals(directAliases,awayState.get("capturedDirectLaborProposalAliases"));
            var awayObservation=awayState.getAsJsonObject("observation");assertFalse(awayObservation.has("noticeOptions"));assertFalse(awayObservation.has("noticeAtPoint"));
            assertEquals(new com.google.gson.GsonBuilder().serializeNulls().create().toJsonTree(posting.view()),awayObservation.get("publicLaborNotice"));
            var history=awayObservation.getAsJsonObject("recentPublicNoticeResults");var decodedHistory=new com.google.gson.JsonArray();
            for(var row:history.getAsJsonArray("rows")){
                var record=history.getAsJsonObject("shared").deepCopy();var columns=history.getAsJsonArray("columns");
                for(int i=0;i<columns.size();i++)record.add(columns.get(i).getAsString(),row.getAsJsonArray().get(i));decodedHistory.add(record);
            }
            assertEquals(new com.google.gson.GsonBuilder().serializeNulls().create().toJsonTree(awayResults),decodedHistory,"Away from the point, all actual and uncreated proposal identities/values survive");
            for(var list:java.util.List.of("workers","buyers","recipients","surveys"))assertEquals(8,awayState.getAsJsonArray(list).size());
            var awayPrompt=awayOuter.getAsJsonArray("messages").get(0).getAsJsonObject().get("content").getAsString();
            assertTrue(awayPrompt.contains("localProposalId"));assertTrue(awayPrompt.contains("no notice was created"));assertTrue(awayPrompt.contains("not later contract totals"));
            var pastOnly=new java.util.LinkedHashMap<String,Object>(observation);
            pastOnly.put("stockObserved",false);pastOnly.put("treasuryEmeralds",null);pastOnly.put("publicCarrots",null);pastOnly.put("foodReports",null);
            pastOnly.put("currentCandidates",java.util.Map.of("laborOffer",true,"publicSale",false,"publicGrant",false,"survey",true));
            var noCurrentStock=new dev.zyzy.jev.village.LaborSnapshot(pastOnly,workers,java.util.List.of(),null,java.util.List.of(),surveys);
            assertEquals(dev.zyzy.jev.village.LaborAnswer.Action.WAIT,chiefClient.decideLabor(noCurrentStock).get(5,java.util.concurrent.TimeUnit.SECONDS).action());
            var unknownOuter=com.google.gson.JsonParser.parseString(new String(chiefWire.get(),java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
            var unknownState=com.google.gson.JsonParser.parseString(unknownOuter.getAsJsonArray("messages").get(1).getAsJsonObject().get("content").getAsString()).getAsJsonObject();
            var unknownObservation=unknownState.getAsJsonObject("observation");
            assertFalse(unknownObservation.get("stockObserved").getAsBoolean());
            for(var key:java.util.List.of("treasuryEmeralds","publicCarrots","foodReports"))assertTrue(unknownObservation.get(key).isJsonNull());
            assertEquals(4611686018427387904L,unknownObservation.getAsJsonObject("lastObservedTreasury").get("ageTicks").getAsLong());
            assertEquals("unknown",unknownObservation.getAsJsonObject("lastObservedTreasury").get("currentState").getAsString());
            assertFalse(unknownObservation.getAsJsonObject("lastObservedTreasury").get("withinTimeWindow").getAsBoolean());
            assertEquals(8,unknownState.getAsJsonArray("workers").size());assertEquals(0,unknownState.getAsJsonArray("buyers").size());assertEquals(0,unknownState.getAsJsonArray("recipients").size());
            int pastOnlyChiefBytes=chiefWire.get().length;assertTrue(pastOnlyChiefBytes<=32768);
            var terms=EmeraldLaborChoices.observedLaborTerms(64,workerPosition,field,funds,dev.zyzy.jev.village.LaborSnapshot.SeedSource.HARVEST_YIELD,now);
            var reviewObservation=new java.util.LinkedHashMap<String,Object>();reviewObservation.put("schema",EmeraldLaborService.SCHEMA);reviewObservation.put("treasuryEmeralds",null);reviewObservation.put("publicCarrots",null);
            reviewObservation.put("laborTerms",terms);reviewObservation.put("originalWage",64);reviewObservation.put("laborTime",EmeraldLaborService.laborTimeContext(9000));
            reviewObservation.put("transactionRole","PUBLIC_EMPLOYER");reviewObservation.put("goodsFlow","NET_HARVEST_TO_PUBLIC_BARREL");reviewObservation.put("emeraldFlow","TREASURY_TO_WORKER");reviewObservation.put("originalCarrots",0);reviewObservation.put("originalPrice",0);
            reviewObservation.put("recentCompletedContracts",java.util.Collections.nCopies(8,java.util.Map.of("wage",64,"actualNetDelivered",63,"seedSource","HARVEST_YIELD")));
            reviewObservation.put("reportedPendingMeals",128);reviewObservation.put("reportedConsumableCarrots",65536);reviewObservation.put("foodReportsComplete",true);
            for(var key:java.util.List.of("recentFoodTrades","recentPublicQuoteResponses","marketSettlementEvidence"))reviewObservation.put(key,observation.get(key));
            var wageReview=new dev.zyzy.jev.village.LaborSnapshot(reviewObservation,java.util.List.of(),java.util.List.of(),new dev.zyzy.jev.village.LaborSnapshot.Review(dev.zyzy.jev.village.LaborSnapshot.Kind.WAGE,7,0,0,dev.zyzy.jev.village.LaborSnapshot.SeedSource.HARVEST_YIELD));
            assertEquals(dev.zyzy.jev.village.LaborAnswer.Action.WAIT,chiefClient.decideLabor(wageReview).get(5,java.util.concurrent.TimeUnit.SECONDS).action());
            int reviewBytes=chiefWire.get().length;assertTrue(reviewBytes<=32768);
            var reviewOuter=com.google.gson.JsonParser.parseString(new String(chiefWire.get(),java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
            var reviewState=com.google.gson.JsonParser.parseString(reviewOuter.getAsJsonArray("messages").get(1).getAsJsonObject().get("content").getAsString()).getAsJsonObject();
            assertEquals(new com.google.gson.GsonBuilder().serializeNulls().create().toJsonTree(reviewObservation),reviewState.get("observation"));assertEquals(7,reviewState.getAsJsonObject("counterTerms").get("wage").getAsInt());
            assertEquals("meet",reviewState.getAsJsonObject("observation").getAsJsonObject("laborTime").get("defaultAdultPhase").getAsString());
            var own=new java.util.LinkedHashMap<String,Object>();own.put("schema",EmeraldLaborService.SCHEMA);own.put("laborTerms",terms);own.put("publicFood",null);own.put("wage",64);
            own.put("publicManualLabor",java.util.Map.of("profession","minecraft:leatherworker","role","temporary-public-manual-job"));
            own.put("recentOwnLabor",java.util.Collections.nCopies(8,java.util.Map.of("contract",java.util.UUID.randomUUID().toString(),"wage",64,"stage","CANCELLED","grossHarvest",64,"plantingConsumed",1,"netNewCarrots",63,"delivered",62,"outcome","delivery-expired","seedSource","HARVEST_YIELD","completionTick",-1)));
            own.put("recentFoodTrades",trades);own.put("earnedUnpaidPublicWages",java.util.Map.of("totalEmeralds",4096,"contractCount",64,"spendable",false,"records",completed));
            own.put("personalFoodPlan",java.util.Map.of("goal","FEED_SELF","revision",Long.MAX_VALUE,"recentResults",java.util.Collections.nCopies(4,java.util.Map.of("tick",tick,"action","PUBLIC_REQUEST","result","SEEK_WORK:UNOBSERVED")),"meaning","Private revisable preference, not permission; choose independently on these concrete terms."));
            for(var key:java.util.List.of("walletEmeralds","carriedCarrots","consumableCarrots","income","expense","mealsConsumed","missedMeals","publicCargoCarrots","ticksUntilNextMeal"))own.put(key,Long.MAX_VALUE);
            own.put("ownHunger",java.util.Map.of("pendingTicks",Long.MAX_VALUE,"damageInTicks",1199,"difficulty","HARD"));own.put("healthHp",19.99999);own.put("maxHealthHp",20);
            own.put("carrotsPerMeal",1);own.put("plantingReserve",1);own.put("counterAccepted",false);own.put("futureIncomeForecast","unknown");own.put("batchCarrots",0);own.put("batchPrice",0);own.put("originalCarrots",0);own.put("originalPrice",0);
            own.put("mealPending",true);own.put("distanceToMarket",60000000.123456);own.put("phase","REPLY");own.put("mealPendingMeaning","a meal already due; waiting does not buy or distribute public food");
            try(var jev=new dev.zyzy.jev.network.JevHttpClient(endpoint,"local-observed-terms",dev.zyzy.jev.network.JevHttpClient.MODEL,java.time.Duration.ofSeconds(3))){
                var options=EmeraldLaborChoices.wageOptions(64,64,1,1);
                var mixed=new SimpleInventory(8);mixed.setStack(0,new ItemStack(Items.CARROT,3));
                var named=new ItemStack(Items.CARROT,2);named.set(DataComponentTypes.CUSTOM_NAME,Text.literal("private food"));mixed.setStack(1,named);
                mixed.setStack(2,new ItemStack(Items.POTATO,4));mixed.setStack(3,new ItemStack(Items.BEETROOT,5));mixed.setStack(4,new ItemStack(Items.BREAD,6));
                mixed.setStack(5,new ItemStack(Items.WHEAT,7));mixed.setStack(6,new ItemStack(Items.POISONOUS_POTATO,8));
                var noCarrots=new SimpleInventory(8);noCarrots.setStack(0,new ItemStack(Items.POTATO,2));noCarrots.setStack(1,new ItemStack(Items.BEETROOT));noCarrots.setStack(2,new ItemStack(Items.BREAD,3));
                var clock=new dev.zyzy.jev.city.ResidentFoodState();assertTrue(clock.bind(city));clock.advance();
                var clockBefore=clock.toNbt();var eligibility=new dev.zyzy.jev.city.ResidentFoodObservation.Eligibility(true,true,true,true,true);
                var inventoryImages=new java.util.ArrayList<java.util.List<ItemStack>>();
                for(var inventory:List.of(mixed,noCarrots)){
                    var image=new java.util.ArrayList<ItemStack>();for(int slot=0;slot<8;slot++)image.add(inventory.getStack(slot).copy());inventoryImages.add(image);
                }
                own.put("ownFoodInventory",EmeraldLaborChoices.ownFoodInventory(mixed,1,2));
                own.putAll(dev.zyzy.jev.city.ResidentFoodObservation.facts(clock,city,eligibility));
                own.put("laborTime",EmeraldLaborService.laborTimeContext(23999));
                assertEquals("DECLINE",jev.evaluateChoice(own,options.choices(),EmeraldLaborChoices.observedLaborInstruction(dev.zyzy.jev.village.LaborSnapshot.SeedSource.HARVEST_YIELD)).get(4,java.util.concurrent.TimeUnit.SECONDS).choice());
                assertTrue(workerWire.get().length<=32768);var personalEnvelope=com.google.gson.JsonParser.parseString(new String(workerWire.get(),java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();var personal=personalEnvelope.getAsJsonObject("state");
                assertTrue(personal.get("publicFood").isJsonNull());assertEquals(-29999999,personal.getAsJsonObject("laborTerms").getAsJsonObject("store").get("x").getAsInt());
                assertEquals("minecraft:leatherworker",personal.getAsJsonObject("publicManualLabor").get("profession").getAsString());
                assertEquals(4611686018427387904L,personal.getAsJsonObject("laborTerms").getAsJsonObject("fundingObservation").get("ageTicks").getAsLong());
                assertFalse(personal.getAsJsonObject("laborTerms").getAsJsonObject("fundingObservation").get("withinTimeWindow").getAsBoolean());
                assertEquals(tick,personal.getAsJsonObject("laborTerms").getAsJsonObject("fundingObservation").get("observedTick").getAsLong());
                assertEquals("unknown",personal.getAsJsonObject("laborTerms").getAsJsonObject("fieldObservation").get("currentState").getAsString());
                assertTrue(personalEnvelope.getAsJsonObject("questions").getAsJsonObject("action").get("instructions").getAsString().contains("withinTimeWindow is recency only"));
                assertTrue(personalEnvelope.getAsJsonObject("questions").getAsJsonObject("action").get("instructions").getAsString().contains("temporary public manual job"),"A voluntary paid crop task must not imply becoming a farmer");
                var foods=personal.getAsJsonObject("ownFoodInventory");assertEquals("known",foods.get("status").getAsString());
                assertEquals(com.google.gson.JsonParser.parseString("{\"minecraft:carrot\":5,\"minecraft:potato\":4,\"minecraft:beetroot\":5,\"minecraft:bread\":6}"),foods.get("raw"));
                assertEquals(com.google.gson.JsonParser.parseString("{\"minecraft:carrot\":2,\"minecraft:potato\":3,\"minecraft:beetroot\":5,\"minecraft:bread\":6}"),foods.get("consumable"));
                assertEquals(16,foods.get("consumablePortions").getAsInt());assertEquals(dev.zyzy.jev.city.CityFoodItems.PORTION_RULE,foods.get("portionRule").getAsString());
                assertEquals(20,personal.getAsJsonObject("ownMealClock").get("progressEligibleTicks").getAsInt());
                assertEquals("known",personal.getAsJsonObject("ownFoodHistory").get("status").getAsString());assertEquals("rest",personal.getAsJsonObject("laborTime").get("defaultAdultPhase").getAsString());
                assertEquals(options.choices().keySet(),com.google.gson.JsonParser.parseString(new String(workerWire.get(),java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonObject("questions").getAsJsonObject("action").getAsJsonObject("criteria").keySet());
                int maximumWorkerBytes=workerWire.get().length;
                var purchase=new java.util.LinkedHashMap<String,Object>(own);purchase.remove("laborTime");purchase.remove("laborTerms");purchase.remove("publicManualLabor");purchase.put("phase","SALE_PRICE");
                var buyer=new SimpleInventory(8);buyer.setStack(0,new ItemStack(Items.EMERALD,64));var store=new SimpleInventory(27);store.setStack(0,new ItemStack(Items.CARROT,64));
                var saleOptions=new java.util.LinkedHashMap<String,String>(EmeraldLaborChoices.saleBids(buyer,store,1,1,false));saleOptions.put("DECLINE","Decline without moving money or goods.");saleOptions.put("WAIT","Wait without moving money or goods.");
                for(int sample=0;sample<7;sample++){
                    Inventory inventory=switch(sample){case 0,2,6->mixed;case 1->noCarrots;case 3->new SimpleInventory(8);case 4->null;default->new SimpleInventory(9);};
                    int reserve=sample==2?0:1;int cargo=sample==0?2:sample==6?4:0;
                    purchase.put("ownFoodInventory",EmeraldLaborChoices.ownFoodInventory(inventory,reserve,cargo));
                    if(sample==6)purchase.putAll(dev.zyzy.jev.city.ResidentFoodObservation.facts(new dev.zyzy.jev.city.ResidentFoodState(),city,eligibility));
                    assertEquals("DECLINE",jev.evaluateChoice(purchase,saleOptions,EmeraldLaborChoices.purchaseInstruction(false)).get(4,java.util.concurrent.TimeUnit.SECONDS).choice());
                    var request=com.google.gson.JsonParser.parseString(new String(workerWire.get(),java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();var actual=request.getAsJsonObject("state");
                    assertFalse(actual.has("laborTime"));assertFalse(actual.has("laborTerms"));assertFalse(actual.has("publicManualLabor"));assertEquals(saleOptions.keySet(),request.getAsJsonObject("questions").getAsJsonObject("action").getAsJsonObject("criteria").keySet());
                    var food=actual.getAsJsonObject("ownFoodInventory");assertEquals(sample<4?"known":"unknown",food.get("status").getAsString());
                    if(sample<4){assertEquals(new int[]{16,5,20,0}[sample],food.get("consumablePortions").getAsInt());assertEquals(4,food.getAsJsonObject("raw").size());assertEquals(4,food.getAsJsonObject("consumable").size());}
                    else {assertTrue(food.get("consumable").isJsonNull());assertTrue(food.get("consumablePortions").isJsonNull());assertEquals(sample!=6,food.get("raw").isJsonNull());}
                    if(sample==1)assertEquals(0,food.getAsJsonObject("raw").get("minecraft:carrot").getAsInt());
                    if(sample==6)for(var fieldName:List.of("ownFoodHistory","ownMealClock")){assertEquals("unknown",actual.getAsJsonObject(fieldName).get("status").getAsString());assertEquals("unbound",actual.getAsJsonObject(fieldName).get("reason").getAsString());}
                    assertTrue(workerWire.get().length<=32768);maximumWorkerBytes=Math.max(maximumWorkerBytes,workerWire.get().length);
                }
                for(int i=0;i<2;i++)for(int slot=0;slot<8;slot++)assertTrue(ItemStack.areEqual(inventoryImages.get(i).get(slot),List.of(mixed,noCarrots).get(i).getStack(slot)));
                assertEquals(clockBefore,clock.toNbt());
                System.out.println("public-own-food actual-http maxBytes="+maximumWorkerBytes+" laborOptions="+options.choices().size()+" saleOptions="+saleOptions.size()+" inventoryCases=7");
            }
            System.out.println("observed-labor-full-http chief="+fullChiefBytes+" pastOnlyChief="+pastOnlyChiefBytes+" wageReview="+reviewBytes+" worker="+workerWire.get().length+" jobs=8 seedModes=16 buyers=8 grants=8 surveys=8 unfinished=56");
        }finally{server.stop(0);}
    }
    void publicYieldParcelDeliversTheLastNetCarrotAndLeavesOldPrivateFood() {
        var empty=new SimpleInventory(8);var store=new SimpleInventory(3);
        var plan=dev.zyzy.jev.village.VillageFarmHarvest.planYieldSeed(empty,store,List.of(new ItemStack(Items.CARROT,2)));
        assertNotNull(plan);assertEquals(1,plan.net());
        int reserve=EmeraldLaborCargo.deliveryReserve(plan.after(),1);assertEquals(0,reserve);
        int slot=EmeraldLaborCargo.slot(plan.after(),reserve);
        assertEquals(1,dev.zyzy.jev.village.VillageStoreTransfer.move(plan.after(),slot,store,reserve,1));
        assertTrue(plan.after().isEmpty());assertEquals(1,store.getStack(0).getCount());
        var privateFood=new SimpleInventory(8);privateFood.setStack(0,new ItemStack(Items.CARROT,5));
        var named=new ItemStack(Items.CARROT,2);named.set(DataComponentTypes.CUSTOM_NAME,Text.literal("private"));privateFood.setStack(1,named);
        var withPrivate=dev.zyzy.jev.village.VillageFarmHarvest.planYieldSeed(privateFood,store,List.of(new ItemStack(Items.CARROT,3)));
        int keep=EmeraldLaborCargo.deliveryReserve(withPrivate.after(),2);assertEquals(5,keep);
        slot=EmeraldLaborCargo.slot(withPrivate.after(),keep);
        assertEquals(2,dev.zyzy.jev.village.VillageStoreTransfer.move(withPrivate.after(),slot,store,EmeraldLaborCargo.slotReserve(withPrivate.after(),slot,keep),2));
        assertEquals(5,EmeraldLaborCargo.defaultCarrots(withPrivate.after()));assertTrue(ItemStack.areEqual(named,withPrivate.after().getStack(1)));
        assertNull(dev.zyzy.jev.village.VillageFarmHarvest.planYieldSeed(empty,store,List.of()));
        var zero=dev.zyzy.jev.village.VillageFarmHarvest.planYieldSeed(empty,store,List.of(new ItemStack(Items.CARROT,1)));
        assertNotNull(zero);assertEquals(0,zero.net());assertTrue(zero.after().isEmpty());
    }
    void wageBidsAreBoundedAndExcludeUnchangedTerms() {
        var bids = EmeraldLaborChoices.wageBids(32, Integer.MAX_VALUE);
        assertEquals(63, bids.size()); assertTrue(bids.containsKey("WAGE_1")); assertTrue(bids.containsKey("WAGE_64"));
        assertFalse(bids.containsKey("WAGE_32")); assertFalse(bids.containsKey("WAGE_65"));
        assertEquals(Set.of("WAGE_1", "WAGE_3"), EmeraldLaborChoices.wageBids(2, 3).keySet());
        assertTrue(EmeraldLaborChoices.wageBids(1, 1).isEmpty()); assertTrue(EmeraldLaborChoices.wageBids(32, 0).isEmpty());
        assertThrows(IllegalArgumentException.class, () -> EmeraldLaborChoices.wageBids(0, 64));
        assertThrows(IllegalArgumentException.class, () -> EmeraldLaborChoices.wageBids(65, 64));
        assertThrows(IllegalArgumentException.class, () -> EmeraldLaborChoices.wageBids(1, -1));
        assertThrows(UnsupportedOperationException.class, () -> bids.put("WAGE_2", "changed"));
    }

    void exactWageProposalsNeedOnlyThisPersonalDecisionAndEmployerConsent() throws Exception {
        var offered=EmeraldLaborChoices.wageOptions(1,64,1,1);
        assertEquals(63,offered.bids().size());assertEquals(66,offered.choices().size());
        assertFalse(offered.choices().containsKey("COUNTER_WAGE"));assertFalse(offered.bids().containsKey("WAGE_1"));
        assertTrue(offered.choices().keySet().containsAll(offered.bids().keySet()));
        for(var budget:List.of(new int[]{0,1},new int[]{1,0})) {
            var unavailable=EmeraldLaborChoices.wageOptions(1,64,budget[0],budget[1]);
            assertEquals(Set.of("WAIT","DECLINE","ACCEPT"),unavailable.choices().keySet());
        }
        assertEquals(Set.of("WAGE_1","WAGE_3"),EmeraldLaborChoices.wageOptions(2,3,1,1).bids().keySet());
        assertThrows(UnsupportedOperationException.class,()->offered.choices().clear());
        var state=new java.util.LinkedHashMap<String,Object>();state.put("schema",EmeraldLaborService.SCHEMA);
        state.put("walletEmeralds",0);state.put("carriedCarrots",1);state.put("consumableCarrots",0);state.put("mealPending",true);
        state.put("phase","REPLY");state.put("mealsConsumed",Long.MAX_VALUE);state.put("missedMeals",Long.MAX_VALUE);
        state.put("distanceToMarket",23.999999);state.put("ticksUntilNextMeal",0);state.put("carrotsPerMeal",1);state.put("plantingReserve",1);
        state.put("publicCargoCarrots",0);state.put("mealPendingMeaning","a meal already due; waiting does not buy or distribute public food");
        state.put("counterAccepted",false);state.put("futureIncomeForecast","unknown");state.put("income",Long.MAX_VALUE);state.put("expense",Long.MAX_VALUE);
        state.put("publicFood",64);state.put("wage",1);state.put("batchCarrots",0);state.put("batchPrice",0);state.put("originalCarrots",0);state.put("originalPrice",0);
        state.put("recentOwnLabor",java.util.Collections.nCopies(8,java.util.Map.of("wage",64,"stage","CANCELLED","grossHarvest",8,"delivered",6,"outcome","delivery-expired")));
        state.put("recentFoodTrades",java.util.Collections.nCopies(8,java.util.Map.of("tick",Long.MAX_VALUE,"carrots",64,"emeralds",128)));
        state.put("laborTerms",EmeraldLaborChoices.laborTerms(1,23.99999));
        var wire=new java.util.concurrent.atomic.AtomicReference<byte[]>();
        var server=com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/",exchange->{
            var bytes=exchange.getRequestBody().readAllBytes();wire.set(bytes);
            var request=com.google.gson.JsonParser.parseString(new String(bytes,java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
            var probabilities=new com.google.gson.JsonObject();
            for(var key:request.getAsJsonObject("questions").getAsJsonObject("action").getAsJsonObject("criteria").keySet())probabilities.addProperty(key,key.equals("WAGE_7")?1:0);
            byte[] reply=("{\"model\":"+request.get("model")+",\"answers\":{\"action\":{\"type\":\"choice\",\"choice\":\"WAGE_7\",\"confidence\":1,\"probabilities\":"+probabilities+"}},\"usage\":{\"input_tokens\":1,\"output_tokens\":1}}").getBytes(java.nio.charset.StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200,reply.length);try(var out=exchange.getResponseBody()){out.write(reply);}
        });server.start();
        try(var client=new dev.zyzy.jev.network.JevHttpClient(java.net.URI.create("http://127.0.0.1:"+server.getAddress().getPort()+"/"),"test-only",dev.zyzy.jev.network.JevHttpClient.MODEL,java.time.Duration.ofSeconds(3))) {
            assertEquals("WAGE_7",client.evaluateChoice(state,offered.choices(),EmeraldLaborChoices.laborInstruction()).get(4,java.util.concurrent.TimeUnit.SECONDS).choice());
            assertTrue(wire.get().length<=8192);
            System.out.println("direct-wage-wire options="+offered.choices().size()+" bytes="+wire.get().length);
            var request=com.google.gson.JsonParser.parseString(new String(wire.get(),java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
            assertEquals(offered.choices().keySet(),request.getAsJsonObject("questions").getAsJsonObject("action").getAsJsonObject("criteria").keySet());
            var terms=request.getAsJsonObject("state").getAsJsonObject("laborTerms");
            assertEquals(0,terms.get("privateCarrotNetChangeOnFullDeliveryExcludingMeals").getAsInt());assertEquals(1,terms.get("seedInputCarrots").getAsInt());
            assertEquals("unknown until actual harvest",terms.get("grossHarvest").getAsString());
        }finally{server.stop(0);}
    }

    private static com.google.gson.JsonArray expandTable(com.google.gson.JsonElement value) {
        if (value.isJsonArray()) return value.getAsJsonArray();
        var table = value.getAsJsonObject();
        var columns = table.getAsJsonArray("columns");
        var records = new com.google.gson.JsonArray();
        for (var row : table.getAsJsonArray("rows")) {
            var record = table.getAsJsonObject("shared").deepCopy();
            for (int i = 0; i < columns.size(); i++)
                record.add(columns.get(i).getAsString(), row.getAsJsonArray().get(i));
            records.add(record);
        }
        return records;
    }

    void publicSaleRequiresBidCapacityButOneWageStillAllowsNegotiation() {
        var buyer = new SimpleInventory(8);
        var treasury = new SimpleInventory(27);
        treasury.setStack(0, new ItemStack(Items.EMERALD, 23));
        treasury.setStack(1, new ItemStack(Items.CARROT, 2));
        assertFalse(EmeraldLaborChoices.canBid(buyer));
        assertFalse(EmeraldLaborChoices.canBid(null));
        assertFalse(EmeraldLaborChoices.canBid(treasury));
        buyer.setStack(0, new ItemStack(Items.EMERALD, 1));
        var original = image(buyer);
        var stock = image(treasury);
        assertTrue(EmeraldLaborChoices.canBid(buyer));
        var options = EmeraldLaborChoices.saleOptions(buyer, treasury, 2, 2, 3, 1);
        assertEquals(Set.of("BID_1", "COUNTER_QUANTITY", "WAIT", "DECLINE"), options.choices().keySet());
        unchanged(buyer, original);
        unchanged(treasury, stock);
    }

    void affordableCountersPreserveActualInventoryAndComponents() {
        var buyer = new SimpleInventory(8); var treasury = new SimpleInventory(27);
        var coins = new ItemStack(Items.EMERALD, 3); coins.set(DataComponentTypes.CUSTOM_NAME, Text.literal("Savings"));
        var food = new ItemStack(Items.CARROT, 10); food.set(DataComponentTypes.CUSTOM_NAME, Text.literal("Harvest"));
        buyer.setStack(0, coins); treasury.setStack(0, food);
        var buyerBefore = image(buyer); var treasuryBefore = image(treasury);
        var options = EmeraldLaborChoices.saleOptions(buyer, treasury, 10, 8, 3, 1);
        assertFalse(options.choices().containsKey("BUY"));
        assertTrue(options.choices().keySet().containsAll(Set.of("BID_1", "BID_2", "BID_3"))); assertTrue(options.choices().containsKey("COUNTER_QUANTITY"));
        assertFalse(options.choices().containsKey("COUNTER"), "The resident sees exact terms in this request");
        assertEquals(Set.of("BID_1", "BID_2", "BID_3"), options.bids().keySet());
        assertEquals(9, options.lots().size()); assertFalse(options.lots().containsKey("BID_LOT_10"));
        unchanged(buyer, buyerBefore); unchanged(treasury, treasuryBefore);
        assertThrows(UnsupportedOperationException.class, () -> options.choices().put("BUY", "forced"));
        assertThrows(UnsupportedOperationException.class, () -> options.bids().clear());
        assertThrows(UnsupportedOperationException.class, () -> options.lots().clear());
        buyer.setStack(0, new ItemStack(Items.EMERALD, 64)); buyer.setStack(1, new ItemStack(Items.EMERALD, 64));
        treasury.setStack(0, new ItemStack(Items.CARROT, 64));
        var maximal = EmeraldLaborChoices.saleOptions(buyer, treasury, 64, 128, 3, 1);
        assertTrue(maximal.choices().containsKey("BUY")); assertEquals(127, maximal.bids().size()); assertEquals(63, maximal.lots().size());
        assertFalse(maximal.bids().containsKey("BID_128"));
        assertTrue(maximal.choices().size() <= 255 && maximal.bids().size() <= 255 && maximal.lots().size() <= 255);
    }

    void budgetsDoNotOpenAnUnfinishableNegotiation() {
        var buyer = new SimpleInventory(8); var treasury = new SimpleInventory(27);
        buyer.setStack(0, new ItemStack(Items.EMERALD, 2)); treasury.setStack(0, new ItemStack(Items.CARROT, 8));
        for (var budget : List.of(new int[]{0, 1}, new int[]{3, 0})) {
            var options = EmeraldLaborChoices.saleOptions(buyer, treasury, 8, 8, budget[0], budget[1]);
            assertEquals(Set.of("WAIT", "DECLINE"), options.choices().keySet());
            assertTrue(options.bids().isEmpty()); assertTrue(options.lots().isEmpty());
        }
        var two = EmeraldLaborChoices.saleOptions(buyer, treasury, 8, 8, 2, 1);
        assertTrue(two.choices().containsKey("BID_2")); assertFalse(two.choices().containsKey("COUNTER_QUANTITY"));
        var one = EmeraldLaborChoices.saleOptions(buyer, treasury, 8, 8, 1, 1);
        assertTrue(one.choices().keySet().containsAll(Set.of("BID_1", "BID_2")),
                "One exact near-market bid binds consent; only chief review remains");
        assertTrue(two.lots().isEmpty());
        var three = EmeraldLaborChoices.saleOptions(buyer, treasury, 8, 8, 3, 1);
        assertTrue(three.choices().containsKey("COUNTER_QUANTITY"));
        assertTrue(EmeraldLaborChoices.saleOptions(buyer, treasury, 8, 1, 1, 0).choices().containsKey("BUY"),
                "An immediately executable purchase needs no follow-up API requests");
    }

    void fullInventoriesAndOneEmeraldQuotesUseExecutableChoices() {
        var buyer = new SimpleInventory(8); var treasury = new SimpleInventory(27);
        buyer.setStack(0, new ItemStack(Items.EMERALD, 64)); buyer.setStack(1, new ItemStack(Items.IRON_INGOT, 64));
        for(int slot=2;slot<buyer.size();slot++)buyer.setStack(slot,new ItemStack(Items.IRON_INGOT,64));
        treasury.setStack(0, new ItemStack(Items.CARROT, 4));
        var blocked = EmeraldLaborChoices.saleOptions(buyer, treasury, 4, 1, 3, 1);
        assertEquals(Set.of("WAIT", "DECLINE"), blocked.choices().keySet());
        assertTrue(blocked.bids().isEmpty()); assertTrue(blocked.lots().isEmpty());
        buyer.setStack(0, new ItemStack(Items.EMERALD, 1));
        var possible = EmeraldLaborChoices.saleOptions(buyer, treasury, 4, 1, 3, 1);
        assertTrue(possible.choices().containsKey("BUY"), "Paying the last coin frees a real incoming slot");
        assertFalse(possible.choices().containsKey("COUNTER")); assertTrue(possible.choices().containsKey("COUNTER_QUANTITY"));
        assertTrue(EmeraldLaborChoices.saleBids(buyer, treasury, 4, 1, false).isEmpty());
        assertEquals(Set.of("BID_1"), EmeraldLaborChoices.saleBids(buyer, treasury, 1, 1, true).keySet());
        assertEquals(1, buyer.count(Items.EMERALD)); assertEquals(4, treasury.count(Items.CARROT));
        assertThrows(IllegalArgumentException.class, () -> EmeraldLaborChoices.saleBids(buyer, treasury, 4, 0, false));
    }

    void oneCoinCanNegotiateMoreFoodWithoutCreatingMoneyOrMovingUnapprovedInventory() {
        var buyer=new SimpleInventory(8);var treasury=new SimpleInventory(27);
        buyer.setStack(0,new ItemStack(Items.EMERALD,1));treasury.setStack(0,new ItemStack(Items.CARROT,8));
        var beforeBuyer=image(buyer);var beforeTreasury=image(treasury);
        var offer=EmeraldLaborChoices.saleOptions(buyer,treasury,1,1,3,1);
        assertTrue(offer.choices().containsKey("BUY"));assertFalse(offer.choices().containsKey("COUNTER"));
        assertTrue(offer.choices().containsKey("COUNTER_QUANTITY"));
        assertEquals(7,offer.lots().size());assertTrue(offer.lots().containsKey("BID_LOT_2"));assertTrue(offer.lots().containsKey("BID_LOT_8"));
        assertFalse(offer.lots().containsKey("BID_LOT_1"));assertFalse(offer.lots().containsKey("BID_LOT_9"));
        assertEquals(Set.of("BID_1"),EmeraldLaborChoices.saleBids(buyer,treasury,8,1,true).keySet());
        unchanged(buyer,beforeBuyer);unchanged(treasury,beforeTreasury);
        assertFalse(EmeraldLaborChoices.saleOptions(buyer,treasury,1,1,2,1).choices().containsKey("COUNTER_QUANTITY"));
        assertFalse(EmeraldLaborChoices.saleOptions(buyer,treasury,1,1,3,0).choices().containsKey("COUNTER_QUANTITY"));
        assertTrue(EmeraldInventoryTrade.trade(buyer,treasury,8,1).traded());
        assertEquals(8,buyer.count(Items.CARROT));assertEquals(0,buyer.count(Items.EMERALD));
        assertEquals(0,treasury.count(Items.CARROT));assertEquals(1,treasury.count(Items.EMERALD));
    }

    void approachingNeedsAnExecutableArrivalChoiceAndEnoughBudget() {
        var buyer = new SimpleInventory(8); var treasury = new SimpleInventory(27);
        buyer.setStack(0, new ItemStack(Items.EMERALD, 2)); treasury.setStack(0, new ItemStack(Items.CARROT, 8));
        var beforeBuyer = image(buyer); var beforeTreasury = image(treasury);
        assertEquals(Set.of("WAIT", "DECLINE"), EmeraldLaborChoices.approachOptions(buyer, treasury, 8, 2, 1, 1, true).keySet());
        assertEquals(Set.of("WAIT", "DECLINE", "APPROACH"), EmeraldLaborChoices.approachOptions(buyer, treasury, 8, 2, 2, 0, true).keySet(),
                "One walking choice and one direct purchase need no chief review");
        assertEquals(Set.of("WAIT", "DECLINE", "APPROACH"), EmeraldLaborChoices.approachOptions(buyer, treasury, 8, 8, 2, 1, true).keySet(),
                "The remaining arrival request can propose exact affordable terms for chief review");
        assertEquals(Set.of("WAIT", "DECLINE"), EmeraldLaborChoices.approachOptions(buyer, treasury, 8, 8, 4, 0, true).keySet(),
                "An unaffordable counteroffer also needs actual chief review budget");
        unchanged(buyer, beforeBuyer); unchanged(treasury, beforeTreasury);
    }

    void approachingForNegotiationPreservesInventoryAndRequiresReachability() {
        var buyer = new SimpleInventory(8); var treasury = new SimpleInventory(27);
        var coins = new ItemStack(Items.EMERALD, 2); coins.set(DataComponentTypes.CUSTOM_NAME, Text.literal("Private savings"));
        var carrots = new ItemStack(Items.CARROT, 8); carrots.set(DataComponentTypes.CUSTOM_NAME, Text.literal("Public harvest"));
        buyer.setStack(0, coins); treasury.setStack(0, carrots);
        var beforeBuyer = image(buyer); var beforeTreasury = image(treasury);
        var approach = EmeraldLaborChoices.approachOptions(buyer, treasury, 8, 8, 3, 1, true);
        assertEquals(Set.of("WAIT", "DECLINE", "APPROACH"), approach.keySet(),
                "Walking may lead to a fresh lower-price negotiation, without accepting it");
        assertFalse(approach.containsKey("BUY")); assertFalse(approach.containsKey("COUNTER"));
        assertFalse(EmeraldLaborChoices.approachOptions(buyer, treasury, 8, 8, 3, 1, false).containsKey("APPROACH"));
        assertFalse(EmeraldLaborChoices.approachOptions(buyer, treasury, 8, 2, 2, 0, false).containsKey("APPROACH"));
        assertThrows(UnsupportedOperationException.class, () -> approach.put("BUY", "forced"));
        unchanged(buyer, beforeBuyer); unchanged(treasury, beforeTreasury);
    }

    void remoteCountersReserveTheirEntireTravelAndPurchaseProtocol() {
        var buyer = new SimpleInventory(8); var treasury = new SimpleInventory(27);
        buyer.setStack(0, new ItemStack(Items.EMERALD, 2)); treasury.setStack(0, new ItemStack(Items.CARROT, 8));
        var three = EmeraldLaborChoices.remoteSaleOptions(buyer, treasury, 8, 8, 3, 1, true);
        assertTrue(three.choices().containsKey("APPROACH"));
        assertTrue(three.choices().keySet().containsAll(Set.of("BID_1", "BID_2"))); assertFalse(three.choices().containsKey("COUNTER_QUANTITY"));
        var two = EmeraldLaborChoices.remoteSaleOptions(buyer, treasury, 8, 8, 2, 1, true);
        assertFalse(two.choices().containsKey("BID_1"), "A remote bid still needs separate travel and fresh BUY");
        var four = EmeraldLaborChoices.remoteSaleOptions(buyer, treasury, 8, 8, 4, 1, true);
        assertTrue(four.choices().containsKey("BID_2")); assertFalse(four.choices().containsKey("COUNTER_QUANTITY"));
        var five = EmeraldLaborChoices.remoteSaleOptions(buyer, treasury, 8, 8, 5, 1, true);
        assertTrue(five.choices().containsKey("BID_2")); assertTrue(five.choices().containsKey("COUNTER_QUANTITY"));
        assertEquals(Set.of("WAIT", "DECLINE"), EmeraldLaborChoices.remoteSaleOptions(buyer, treasury, 8, 8, 5, 1, false).choices().keySet());
        var direct = EmeraldLaborChoices.remoteSaleOptions(buyer, treasury, 8, 2, 2, 0, true);
        assertEquals(Set.of("WAIT", "DECLINE", "APPROACH"), direct.choices().keySet(),
                "Direct walking and arrival purchase need neither counteroffer budget nor chief review");
        assertEquals(Set.of("WAIT", "DECLINE"), EmeraldLaborChoices.remoteSaleOptions(buyer, treasury, 8, 8, 5, 0, true).choices().keySet());
    }

    void remoteProposalsPublishOnlyExecutableTermsWithoutMovingInventory() {
        var buyer = new SimpleInventory(8); var treasury = new SimpleInventory(27);
        var coins = new ItemStack(Items.EMERALD, 2); coins.set(DataComponentTypes.CUSTOM_NAME, Text.literal("Private savings"));
        var carrots = new ItemStack(Items.CARROT, 8); carrots.set(DataComponentTypes.CUSTOM_NAME, Text.literal("Public harvest"));
        buyer.setStack(0, coins); treasury.setStack(0, carrots);
        var beforeBuyer = image(buyer); var beforeTreasury = image(treasury);
        var options = EmeraldLaborChoices.remoteSaleOptions(buyer, treasury, 1, 8, 5, 1, true);
        assertFalse(options.choices().containsKey("BUY"), "Remote proposal selection cannot perform a purchase");
        assertEquals(Set.of("BID_1", "BID_2"), options.bids().keySet());
        assertEquals(7, options.lots().size()); assertFalse(options.lots().containsKey("BID_LOT_1"));
        assertTrue(options.lots().containsKey("BID_LOT_8"), "A real larger batch can be negotiated at a lower unit price");
        unchanged(buyer, beforeBuyer); unchanged(treasury, beforeTreasury);
        assertThrows(UnsupportedOperationException.class, () -> options.choices().put("BUY", "forced"));
        assertThrows(UnsupportedOperationException.class, () -> options.bids().clear());
        assertThrows(UnsupportedOperationException.class, () -> options.lots().clear());
        for (int slot = 1; slot < buyer.size(); slot++) buyer.setStack(slot, new ItemStack(Items.IRON_INGOT, 64));
        var full = EmeraldLaborChoices.remoteSaleOptions(buyer, treasury, 1, 8, 5, 1, true);
        assertTrue(full.bids().containsKey("BID_2"), "Spending the last coins frees an actual incoming food slot");
        assertFalse(full.bids().containsKey("BID_1"));
        assertEquals(2, buyer.count(Items.EMERALD)); assertEquals(8, treasury.count(Items.CARROT));
    }

    void allDirectPricesFitTheRealClientEnvelopeWithRecentHistory() throws Exception {
        var buyer=new SimpleInventory(8);var treasury=new SimpleInventory(27);
        for(int slot=0;slot<7;slot++)buyer.setStack(slot,new ItemStack(Items.EMERALD,64));
        treasury.setStack(0,new ItemStack(Items.CARROT,64));
        var state=new java.util.LinkedHashMap<String,Object>();
        state.put("schema","emerald-labor-production-sales-v1");state.put("phase","TRAVEL_CHOICE");
        state.put("walletEmeralds",448);state.put("carriedCarrots",0);state.put("mealPending",true);
        state.put("mealsConsumed",Long.MAX_VALUE);state.put("missedMeals",Long.MAX_VALUE);
        state.put("distanceToMarket",23.999999999999);state.put("ticksUntilNextMeal",0);state.put("carrotsPerMeal",1);
        state.put("plantingReserve",1);state.put("consumableCarrots",0);state.put("counterAccepted",false);
        state.put("mealPendingMeaning","a meal already due; waiting does not buy or distribute public food");
        state.put("futureIncomeForecast","unknown");state.put("income",Long.MAX_VALUE);state.put("expense",Long.MAX_VALUE);
        state.put("publicFood",64);state.put("wage",0);state.put("batchCarrots",64);state.put("batchPrice",128);
        state.put("originalCarrots",64);state.put("originalPrice",128);
        state.put("recentOwnLabor",java.util.Collections.nCopies(8,java.util.Map.of("wage",64,"stage","CANCELLED",
                "grossHarvest",8,"delivered",6,"outcome","delivery-expired")));
        state.put("recentFoodTrades",java.util.Collections.nCopies(8,java.util.Map.of("tick",Long.MAX_VALUE,"carrots",64,"emeralds",128)));
        var body=new java.util.concurrent.atomic.AtomicReference<byte[]>();
        var server=com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/",exchange->{
            var bytes=exchange.getRequestBody().readAllBytes();body.set(bytes);
            var request=com.google.gson.JsonParser.parseString(new String(bytes,java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
            var probabilities=new com.google.gson.JsonObject();
            for(var key:request.getAsJsonObject("questions").getAsJsonObject("action").getAsJsonObject("criteria").keySet())
                probabilities.addProperty(key,key.equals("BID_7")?1:0);
            var reply=("{\"model\":"+request.get("model")+",\"answers\":{\"action\":{\"type\":\"choice\",\"choice\":\"BID_7\",\"confidence\":1,\"probabilities\":"
                    +probabilities+"}},\"usage\":{\"input_tokens\":1,\"output_tokens\":1}}").getBytes(java.nio.charset.StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200,reply.length);try(var out=exchange.getResponseBody()){out.write(reply);}
        });server.start();
        try(var client=new dev.zyzy.jev.network.JevHttpClient(java.net.URI.create("http://127.0.0.1:"+server.getAddress().getPort()+"/"),
                "test-only",dev.zyzy.jev.network.JevHttpClient.MODEL,java.time.Duration.ofSeconds(3))){
            for(boolean remote:new boolean[]{false,true}){
                var options=remote?EmeraldLaborChoices.remoteSaleOptions(buyer,treasury,64,128,5,1,true)
                        :EmeraldLaborChoices.saleOptions(buyer,treasury,64,128,3,1);
                assertEquals(127,options.bids().size());assertTrue(options.choices().keySet().containsAll(options.bids().keySet()));
                assertEquals("BID_7",client.evaluateChoice(state,options.choices(),EmeraldLaborChoices.purchaseInstruction(remote))
                        .get(4,java.util.concurrent.TimeUnit.SECONDS).choice());
                assertTrue(body.get().length<=8192);
                System.out.println("direct-bid-wire remote="+remote+" options="+options.choices().size()+" bytes="+body.get().length);
                var request=com.google.gson.JsonParser.parseString(new String(body.get(),java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
                assertEquals(options.choices().keySet(),request.getAsJsonObject("questions").getAsJsonObject("action").getAsJsonObject("criteria").keySet());
            }
        }finally{server.stop(0);}
        assertEquals(448,buyer.count(Items.EMERALD));assertEquals(64,treasury.count(Items.CARROT));
    }

    private static List<ItemStack> image(Inventory inventory) {
        var result = new ArrayList<ItemStack>();
        for (int slot = 0; slot < inventory.size(); slot++) result.add(inventory.getStack(slot).copy());
        return List.copyOf(result);
    }
    private static void unchanged(Inventory inventory, List<ItemStack> before) {
        for (int slot = 0; slot < inventory.size(); slot++) assertTrue(ItemStack.areEqual(before.get(slot), inventory.getStack(slot)));
    }
}
