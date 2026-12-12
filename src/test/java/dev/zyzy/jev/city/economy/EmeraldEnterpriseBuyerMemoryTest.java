package dev.zyzy.jev.city.economy;

import java.util.*;
import net.minecraft.nbt.NbtCompound;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class EmeraldEnterpriseBuyerMemoryTest {
    @Test void buyerFoodIdentifiesOnlyItsSubjectAndKeepsUnboundHistoryUnknownWithoutBinding(){
        var buyer=UUID.randomUUID();var state=new dev.zyzy.jev.city.ResidentFoodState();
        var before=List.of(state.progress(),state.due(),state.meals(),state.missed(),state.pending(),state.writable());
        var timing=dev.zyzy.jev.city.ResidentFoodObservation.facts(state,UUID.randomUUID(),
                new dev.zyzy.jev.city.ResidentFoodObservation.Eligibility(true,true,true,true,true));
        var facts=EmeraldEnterpriseMarket.buyerFood(buyer,timing);
        assertEquals(Set.of("subjectResidentId","ownFoodHistory","ownMealClock"),facts.keySet());
        assertEquals(buyer.toString(),facts.get("subjectResidentId"));
        assertEquals(Map.of("status","unknown","reason","unbound"),facts.get("ownFoodHistory"));
        assertEquals(facts.get("ownFoodHistory"),facts.get("ownMealClock"));
        assertEquals(before,List.of(state.progress(),state.due(),state.meals(),state.missed(),state.pending(),state.writable()));
        assertFalse(state.hasState());assertNull(state.city());
        assertEquals("food-unbound",assertThrows(IllegalStateException.class,state::toNbt).getMessage());
        assertThrows(UnsupportedOperationException.class,()->facts.put("subjectResidentId",UUID.randomUUID().toString()));
    }
    @Test void onlyActualRecipientsGetSharedTermsAndOwnRepliesWithoutInternalSellerSelections(){
        var brain=new EmeraldEnterpriseBrainState();UUID farm=UUID.randomUUID(),owner=UUID.randomUUID(),buyer=UUID.randomUUID(),round=UUID.randomUUID();
        var memory=new EmeraldEnterpriseMarketMemory(false,null);
        EmeraldEnterpriseBuyerMemory.market(brain,100,farm,owner,round,memory);
        memory.answer(102,"LOT","LOT_1_64");memory.chosenBuyer(buyer);
        EmeraldEnterpriseBuyerMemory.market(brain,100,farm,owner,round,memory);
        assertTrue(EmeraldEnterpriseBuyerMemory.facts(brain.events(),buyer,null).isEmpty(),"internal buyer selection is not a published offer");
        memory.answer(104,"PRICE","PRICE_128");memory.posted(64,128);
        EmeraldEnterpriseBuyerMemory.market(brain,100,farm,owner,round,memory);
        var offered=EmeraldEnterpriseBuyerMemory.facts(brain.events(),buyer,farm).getFirst();
        assertEquals(List.of(64L,128L),offered.get("posted"));assertEquals(List.of(),offered.get("steps"));
        memory.answer(106,"BUY","ACCEPT");EmeraldEnterpriseBuyerMemory.market(brain,100,farm,owner,round,memory);
        var approved=EmeraldEnterpriseBuyerMemory.facts(brain.events(),buyer,farm).getFirst();
        assertEquals(List.of(0L,0L),approved.get("moved"));
        assertEquals(List.of(List.of("BUY:ACCEPT",106L)),approved.get("steps"));
        memory.transferred("traded",64,128);memory.ended(108,"settled");
        EmeraldEnterpriseBuyerMemory.market(brain,100,farm,owner,round,memory);
        assertEquals(2,brain.events().size(),"each participant has one updated round");
        var restored=EmeraldEnterpriseBrainState.fromNbt(brain.writeNbt(new NbtCompound(),null),null);
        assertEquals(brain.events(),restored.events());var completed=EmeraldEnterpriseBuyerMemory.facts(restored.events(),buyer,farm);
        assertEquals(List.of(64L,128L),completed.getFirst().get("moved"));assertEquals(List.of(108L,"settled"),completed.getFirst().get("end"));
        assertFalse(completed.toString().contains("LOT_1"));assertFalse(completed.toString().contains("PRICE_128"));
        assertTrue(EmeraldEnterpriseBuyerMemory.facts(restored.events(),owner,farm).isEmpty(),"seller history cannot be inferred as its own buying");
        assertTrue(EmeraldEnterpriseBuyerMemory.facts(restored.events(),UUID.randomUUID(),farm).isEmpty());
        assertThrows(UnsupportedOperationException.class,()->((List<?>)completed.getFirst().get("steps")).clear());
    }
    @Test void ownHistoryKeepsFarmIdentityAndNeverBackfillsOldSellerOnlyRecords(){
        UUID farm=UUID.randomUUID(),otherFarm=UUID.randomUUID(),owner=UUID.randomUUID(),buyer=UUID.randomUUID();var brain=new EmeraldEnterpriseBrainState();
        for(var e:MarketMemoryTestFixtures.events(farm,owner))brain.marketEvent(e.tick(),farm,owner,UUID.fromString(e.choice().substring(7)),e.result());
        assertTrue(EmeraldEnterpriseBuyerMemory.facts(brain.events(),buyer,null).isEmpty());
        for(int i=0;i<5;i++){
            long tick=300000+i*10;UUID target=i%2==0?farm:otherFarm;var m=new EmeraldEnterpriseMarketMemory(true,buyer);
            m.answer(tick+1,"LOT","WAIT");m.ended(tick+1,"wait");
            EmeraldEnterpriseBuyerMemory.market(brain,tick,target,owner,UUID.randomUUID(),m);
        }
        assertEquals(4,EmeraldEnterpriseBuyerMemory.facts(brain.events(),buyer,null).size());
        var specific=EmeraldEnterpriseBuyerMemory.facts(brain.events(),buyer,farm);assertEquals(3,specific.size());
        assertTrue(specific.stream().allMatch(r->r.get("farm").equals(farm.toString())&&r.get("posted").equals(Arrays.asList(null,null))));
        assertTrue(specific.stream().allMatch(r->((List<?>)r.get("steps")).isEmpty()),"seller internal WAIT is represented by actual end, not private steps");
    }
    @Test void ownWaitBaselineDoesNotCauseRepeatedRequestsButNewNegotiationOutcomeDoes(){
        var brain=new EmeraldEnterpriseBrainState();UUID buyer=UUID.randomUUID(),farm=UUID.randomUUID(),context=UUID.randomUUID();
        var before=Map.<String,Object>of("role","prospective-buyer","mealPending",true,"recentOwnPurchases",List.of());
        EmeraldEnterpriseBuyerMemory.inquiry(brain,100,buyer,context,null,"WAIT","wait");
        var baseline=EmeraldEnterpriseBuyerMemory.observation(before,brain.events(),buyer);var choices=Map.of("WAIT","Wait","ASK_1","Ask");
        var review=new EmeraldEnterpriseReview();review.pause(context,2,100,baseline,choices);
        assertFalse(review.due(context,2,1300,EmeraldEnterpriseBuyerMemory.observation(before,brain.events(),buyer),choices));
        EmeraldEnterpriseBuyerMemory.inquiry(brain,1400,buyer,context,farm,"ASK_QUOTE","rejected:enterprise-inquiry-opportunities-changed:buyer-walking");
        var changed=EmeraldEnterpriseBuyerMemory.observation(before,brain.events(),buyer);assertTrue(review.due(context,2,1400,changed,choices));
        var restored=EmeraldEnterpriseBrainState.fromNbt(brain.writeNbt(new NbtCompound(),null),null);
        assertEquals(changed,EmeraldEnterpriseBuyerMemory.observation(before,restored.events(),buyer));
        var rows=EmeraldEnterpriseBuyerMemory.facts(restored.events(),buyer,null);assertNull(rows.getFirst().get("farm"));
        assertEquals(farm.toString(),rows.getLast().get("farm"));assertEquals(List.of(0,0),rows.getLast().get("moved"));
        assertTrue(rows.getLast().toString().contains("buyer-walking"));assertEquals(List.of(),before.get("recentOwnPurchases"));
        assertThrows(IllegalArgumentException.class,()->EmeraldEnterpriseBuyerMemory.inquiry(brain,1500,buyer,context,null,"ASK_QUOTE","failed"));
    }
    @Test void fullBuyerHistoryFitsActualInquiryAndMarketHttpRequests() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldEnterpriseBuyerMemoryChecks","fullBuyerHistoryFitsActualInquiryAndMarketHttpRequests");
    }
}
