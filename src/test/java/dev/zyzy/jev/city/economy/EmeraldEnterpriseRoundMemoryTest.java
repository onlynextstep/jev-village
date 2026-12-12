package dev.zyzy.jev.city.economy;

import java.util.*;
import net.minecraft.nbt.NbtCompound;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class EmeraldEnterpriseRoundMemoryTest {
    @Test void differentActualTicksRemainOneDecisionRoundAndDoNotMergeWithUnknownLegacyHistory(){
        var s=new EmeraldEnterpriseBrainState();var enterprise=UUID.randomUUID();var owner=UUID.randomUUID();var worker=UUID.randomUUID();
        s.event(100,enterprise,owner,"LEGACY","selected","jev");
        for(int i=0;i<4;i++){long start=100+i*100;
            s.roundEvent(start,start+2,enterprise,owner,"REPLAN","selected","jev");
            s.roundEvent(start,start+18,enterprise,owner,"OWN_FOOD","goal-retained","jev");
            s.roundEvent(start,start+19,enterprise,worker,"PRIVATE","private-worker-state","jev");
        }
        var restored=EmeraldEnterpriseBrainState.fromNbt(s.writeNbt(new NbtCompound(),null),null);
        assertEquals(s.events(),restored.events());assertNull(restored.events().getFirst().roundTick());
        var facts=EmeraldEnterpriseService.recentActions(restored.events(),enterprise,owner);
        assertEquals(4,facts.size());assertEquals(100L,facts.getFirst().get("tick"));
        for(int i=0;i<4;i++){long start=100+i*100;
            assertEquals(List.of(List.of("REPLAN","selected",start+2),List.of("OWN_FOOD","goal-retained",start+18)),facts.get(i).get("steps"));
        }
        assertFalse(facts.toString().contains("PRIVATE"));assertFalse(facts.toString().contains("LEGACY"));
        assertEquals(List.of(List.of("LEGACY","selected")),EmeraldEnterpriseService.recentActions(restored.events().subList(0,3),enterprise,owner).getFirst().get("steps"));
        assertEquals(2,EmeraldEnterpriseService.recentActions(restored.events().subList(0,3),enterprise,owner).size(),"legacy and known start at the same tick are separate");
        assertThrows(UnsupportedOperationException.class,()->((List<?>)facts.getFirst().get("steps")).clear());
    }
    @Test void eventCapacityEvictsAnOldKnownRoundTogetherAndKeepsOtherActorsAndWageReceipts(){
        var s=new EmeraldEnterpriseBrainState();var enterprise=UUID.randomUUID();var owner=UUID.randomUUID();var other=UUID.randomUUID();var job=UUID.randomUUID();s.paidJob(job);
        for(int i=0;i<6;i++)s.roundEvent(100,100+i,enterprise,owner,"STEP_"+i,"selected","jev");
        s.roundEvent(100,110,enterprise,other,"OTHER_ACTOR","selected","jev");
        for(int i=0;i<58;i++)s.event(200+i,enterprise,owner,"WAIT","selected","jev");
        assertEquals(59,s.events().size());assertTrue(s.events().stream().noneMatch(e->e.actor().equals(owner)&&Objects.equals(e.roundTick(),100L)));
        assertTrue(s.events().stream().anyMatch(e->e.actor().equals(other)));assertTrue(s.paid(job));
        s.roundEvent(100,300,enterprise,owner,"LATE_JOB","started","jev-authorized");
        assertEquals(59,s.events().size(),"a clipped live round must not reappear as only its late tail");
        assertTrue(s.events().stream().noneMatch(e->e.choice().equals("LATE_JOB")));
        var saved=s.writeNbt(new NbtCompound(),null);assertEquals(saved,EmeraldEnterpriseBrainState.fromNbt(saved,null).writeNbt(new NbtCompound(),null));
        assertThrows(IllegalArgumentException.class,()->s.roundEvent(100,99,enterprise,owner,"WAIT","selected","jev"));
    }
}

final class RoundMemoryTestFixtures {
    static List<EmeraldEnterpriseBrainState.Event> hiredRounds(UUID enterprise,UUID owner){
        var s=new EmeraldEnterpriseBrainState();var worker=UUID.randomUUID();
        for(int i=0;i<4;i++){long start=200000+i*100;
            s.roundEvent(start,start+2,enterprise,owner,"EMPLOY_RESIDENT","goal-selected","jev");
            s.roundEvent(start,start+6,enterprise,owner,"HIRE","selected","jev");
            s.roundEvent(start,start+12,enterprise,owner,"WAGE_32","selected","jev");
            s.roundEvent(start,start+18,enterprise,worker,"COUNTER_64","selected","jev");
            s.roundEvent(start,start+18,enterprise,owner,"WORKER:COUNTER_64","selected-by:"+worker,"jev");
            s.roundEvent(start,start+24,enterprise,owner,"ACCEPT","selected","jev");
            String job="Result[started=true, reason=started, jobId="+UUID.randomUUID()+"]";
            s.roundEvent(start,start+24,enterprise,owner,"JOB",job,"jev-authorized");
            s.roundEvent(start,start+24,enterprise,worker,"JOB",job,"jev-authorized");
        }
        return s.events();
    }
}
