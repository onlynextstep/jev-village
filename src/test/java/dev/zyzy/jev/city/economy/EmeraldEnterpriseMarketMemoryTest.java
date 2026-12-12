package dev.zyzy.jev.city.economy;

import java.util.*;
import net.minecraft.nbt.NbtCompound;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class EmeraldEnterpriseMarketMemoryTest {
    @Test void unselectedAndPartialCounterTermsNeverBecomeFreeOrAlreadyAgreedSales(){
        UUID buyer=UUID.randomUUID();var memory=new EmeraldEnterpriseMarketMemory(true,buyer);
        assertEquals(Arrays.asList(null,null),memory.facts().get("posted"));assertEquals(Arrays.asList(null,"unfinished"),memory.facts().get("end"));
        memory.answer(10,"LOT","LOT_1_64");memory.chosenBuyer(buyer);
        assertEquals(Arrays.asList(null,null),memory.facts().get("posted"));
        memory.answer(11,"PRICE","PRICE_128");memory.posted(64,128);
        memory.answer(12,"BUY","COUNTER_QUANTITY");memory.counter(null,null);
        assertEquals(Arrays.asList(null,null),memory.facts().get("counter"));
        memory.answer(13,"BID_LOT","BID_LOT_32");memory.counter(32,null);
        assertEquals(Arrays.asList(32,null),memory.facts().get("counter"));assertEquals(List.of(64,128),memory.facts().get("posted"));
        assertEquals(List.of(0,0),memory.facts().get("moved"));
        memory.answer(14,"BID","BID_64");memory.counter(32,64);memory.answer(15,"SELL_COUNTER","ACCEPT");
        assertEquals(List.of(0,0),memory.facts().get("moved"),"approval alone is not a physical receipt");
        memory.transferred("duplicate",0,0);memory.ended(16,"duplicate");
        assertEquals(List.of(0,0),memory.facts().get("moved"));var snapshot=memory.encoded();memory.ended(17,"settled");assertEquals(snapshot,memory.encoded());
        assertThrows(IllegalStateException.class,()->memory.answer(18,"LOT","WAIT"));
    }
    @Test void updatingOneMarketRoundPreservesEveryRealStepThroughNormalSaveAndPrivateProjection(){
        UUID enterprise=UUID.randomUUID(),owner=UUID.randomUUID();var brain=new EmeraldEnterpriseBrainState();
        for(var event:MarketMemoryTestFixtures.events(enterprise,owner))brain.marketEvent(event.tick(),enterprise,owner,UUID.fromString(event.choice().substring(7)),event.result());
        var restored=EmeraldEnterpriseBrainState.fromNbt(brain.writeNbt(new NbtCompound(),null),null);
        assertEquals(brain.events(),restored.events());assertEquals(4,restored.events().size());
        var facts=EmeraldEnterpriseService.recentActions(restored.events(),enterprise,owner);assertEquals(4,facts.size());
        var first=facts.getFirst();assertEquals("ASK_QUOTE",first.get("source"));assertEquals(7,((List<?>)first.get("steps")).size());
        assertEquals(List.of(32L,64L),first.get("moved"));assertEquals(List.of(64L,128L),first.get("posted"));assertEquals(List.of(32L,64L),first.get("counter"));
        var steps=(List<List<Object>>)first.get("steps");assertEquals(List.of("LOT:LOT_1_64",200001L),steps.getFirst());
        assertEquals(List.of("SELL_COUNTER:ACCEPT",200007L),steps.getLast());
        assertTrue(EmeraldEnterpriseService.recentActions(restored.events(),enterprise,UUID.randomUUID()).isEmpty());
        assertTrue(EmeraldEnterpriseService.recentActions(restored.events(),UUID.randomUUID(),owner).isEmpty());
        assertThrows(UnsupportedOperationException.class,()->steps.clear());assertThrows(UnsupportedOperationException.class,()->((List<?>)first.get("posted")).clear());
        var id=UUID.randomUUID();var live=new EmeraldEnterpriseMarketMemory(false,null);
        brain.marketEvent(200010,enterprise,owner,id,live.encoded());live.answer(200011,"LOT","WAIT");live.ended(200012,"wait");
        brain.marketEvent(200010,enterprise,owner,id,live.encoded());assertEquals(5,brain.events().size(),"phase updates replace one record");
        assertEquals(4,EmeraldEnterpriseService.recentActions(brain.events(),enterprise,owner).size());assertEquals(7,steps.size(),"earlier async snapshot stays unchanged");
    }
}

final class MarketMemoryTestFixtures {
    static List<EmeraldEnterpriseBrainState.Event> events(UUID enterprise,UUID owner){
        var out=new ArrayList<EmeraldEnterpriseBrainState.Event>();
        for(int i=0;i<4;i++){
            long tick=200000+i*10;UUID buyer=UUID.randomUUID();var memory=new EmeraldEnterpriseMarketMemory(i%2==0,buyer);
            memory.answer(tick+1,"LOT","LOT_1_64");memory.chosenBuyer(buyer);memory.answer(tick+2,"PRICE","PRICE_128");memory.posted(64,128);
            memory.answer(tick+3,"TRAVEL","APPROACH");memory.answer(tick+4,"BUY","COUNTER_QUANTITY");memory.counter(null,null);
            memory.answer(tick+5,"BID_LOT","BID_LOT_32");memory.counter(32,null);memory.answer(tick+6,"BID","BID_64");memory.counter(32,64);
            if(i!=3)memory.answer(tick+7,"SELL_COUNTER",i==1?"DECLINE":"ACCEPT");
            if(i==0)memory.transferred("traded",32,64);
            memory.ended(tick+8,switch(i){case 0->"settled";case 1->"decline";case 2->"economy-enterprise-authority-changed";default->"server-stopping";});
            out.add(new EmeraldEnterpriseBrainState.Event(tick,enterprise,owner,"MARKET:"+UUID.randomUUID(),memory.encoded(),"jev-market-facts"));
        }
        return List.copyOf(out);
    }
}
