package dev.zyzy.jev.city.economy;

import java.util.*;
import dev.zyzy.jev.network.ApiRunLedger;
import net.minecraft.nbt.NbtCompound;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class EmeraldOutOfStockInquiryTest {
    @Test void emptyInquiryNeedsOnlyItsAskAndStockedInquiryRetainsTheCompleteQuoteBudget(){
        assertTrue(EmeraldEnterpriseInquiry.canAsk(0,true,1,0));
        assertTrue(EmeraldEnterpriseInquiry.canAsk(0,false,1,0));
        assertFalse(EmeraldEnterpriseInquiry.canAsk(0,true,0,0));
        assertTrue(EmeraldEnterpriseInquiry.canAsk(0,false,0,1),"the already used ASK needs no extra model phase");
        assertFalse(EmeraldEnterpriseInquiry.canAsk(1,true,3,0));
        assertTrue(EmeraldEnterpriseInquiry.canAsk(1,true,3,1));
        assertFalse(EmeraldEnterpriseInquiry.canAsk(1,false,3,1));
        assertTrue(EmeraldEnterpriseInquiry.canAsk(1,false,4,1));
        var unlimited=new ApiRunLedger.Snapshot(UUID.randomUUID(),0,900,0,0,0,true,false,null);
        assertTrue(EmeraldEnterpriseInquiry.canAsk(0,false,unlimited.remaining(),1));
        assertTrue(EmeraldEnterpriseInquiry.canAsk(1,false,Integer.MAX_VALUE,1),"no overflow in the reply's allowance");
        assertFalse(EmeraldEnterpriseInquiry.canAsk(-1,true,1,0));
    }
    @Test void actualUnquotedRequestKeepsOneCommonRoundAndZeroTermsThroughNormalNbt(){
        UUID farm=UUID.randomUUID(),owner=UUID.randomUUID(),buyer=UUID.randomUUID(),round=UUID.randomUUID();
        var brain=new EmeraldEnterpriseBrainState();
        var result=EmeraldEnterpriseMarket.unquotedRequest(brain,100,farm,owner,buyer,round,false);
        assertEquals(EmeraldEnterpriseMarket.UNQUOTED_NO_STOCK,result.get("status"));assertEquals(true,result.get("requestRecorded"));
        for(var field:List.of("quotePosted","marketPending","economicReceipt","economicAcceptance"))assertEquals(false,result.get(field));
        assertEquals("jev-authorized",result.get("decisionProvider"));
        EmeraldEnterpriseMarket.unquotedRequest(brain,100,farm,owner,buyer,round,false);
        assertEquals(2,brain.events().size(),"one existing upserted record for each participant, not a second ASK");
        assertTrue(brain.events().stream().allMatch(e->e.choice().equals("MARKET:"+round)&&e.provider().equals("jev-market-facts")));
        var restored=EmeraldEnterpriseBrainState.fromNbt(brain.writeNbt(new NbtCompound(),null),null);
        assertEquals(brain.events(),restored.events());
        var seller=EmeraldEnterpriseService.recentActions(restored.events(),farm,owner).getFirst();
        var personal=EmeraldEnterpriseBuyerMemory.facts(restored.events(),buyer,farm).getFirst();
        for(var facts:List.of(seller,personal)){
            assertEquals("ASK_QUOTE",facts.get("source"));assertEquals(buyer.toString(),facts.get("buyer"));
            assertEquals(Arrays.asList(null,null),facts.get("posted"));assertEquals(Arrays.asList(null,null),facts.get("counter"));
            assertEquals(List.of(0L,0L),facts.get("moved"));assertEquals(List.of(),facts.get("steps"));
            assertEquals(List.of(100L,EmeraldEnterpriseMarket.UNQUOTED_NO_STOCK),facts.get("end"));
        }
        assertTrue(EmeraldEnterpriseBuyerMemory.facts(restored.events(),UUID.randomUUID(),farm).isEmpty());
        assertThrows(UnsupportedOperationException.class,()->result.put("quotePosted",true));
    }
    @Test void onlyRealNewDemandReopensReviewAndAnAdministratorProbeWritesNoMemory(){
        UUID farm=UUID.randomUUID(),owner=UUID.randomUUID(),buyer=UUID.randomUUID(),round=UUID.randomUUID();
        var brain=EmeraldEnterpriseBrainState.fromNbt(new EmeraldEnterpriseBrainState().writeNbt(new NbtCompound(),null),null);
        var before=brain.writeNbt(new NbtCompound(),null);var facts=Map.<String,Object>of("enterpriseCarrots",0);
        var choices=Map.of("WAIT","Wait","HOLD","Hold");var review=new EmeraldEnterpriseReview();
        review.pause(farm,1,100,facts,choices,Map.of());
        var probe=EmeraldEnterpriseMarket.unquotedRequest(brain,101,farm,owner,buyer,round,true);
        assertEquals("admin-test",probe.get("decisionProvider"));assertEquals(false,probe.get("requestRecorded"));
        assertEquals(before,brain.writeNbt(new NbtCompound(),null));assertFalse(brain.isDirty());
        assertFalse(review.due(farm,1,1300,facts,choices,EmeraldEnterpriseReview.externalFacts(brain.events(),farm,owner)));
        EmeraldEnterpriseMarket.unquotedRequest(brain,1400,farm,owner,buyer,round,false);
        var demand=EmeraldEnterpriseReview.externalFacts(brain.events(),farm,owner);
        assertEquals(buyer.toString(),((Map<?,?>)demand.get("MARKET:"+round)).get("requestedBy"));
        assertTrue(review.due(farm,1,1400,facts,choices,demand));
        review.pause(farm,1,1400,facts,choices,demand);
        brain.event(1401,farm,owner,"WAIT","paused","jev");
        assertFalse(review.due(farm,1,2600,facts,choices,EmeraldEnterpriseReview.externalFacts(brain.events(),farm,owner)));
        assertFalse(review.due(farm,1,2600,facts,choices,Map.of()),"window disappearance is not another request");
        EmeraldEnterpriseMarket.unquotedRequest(brain,2700,farm,owner,buyer,UUID.randomUUID(),false);
        assertTrue(review.due(farm,1,2700,facts,choices,EmeraldEnterpriseReview.externalFacts(brain.events(),farm,owner)));
    }
}
